package com.tobus.data.arrivals

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import kotlin.math.abs

internal object GttStopArrivalsMatching {

    const val UPSTREAM_MATCH_MAX_METERS = 22_000.0
    private const val ACROSS_STREET_TOLERANCE_METERS = 1.0
    private val HEADSIGN_STOPWORDS = setOf(
        "LINEA", "TORINO", "CORSO", "PIAZZA", "VIALE", "STRADA", "LARGO", "BORGO",
        "CENTRO", "FERMATA", "STAZIONE", "PORTA", "CAPOLINEA", "DIREZIONE",
        "ANDATA", "RITORNO", "CIRCOLARE", "NORD", "SUD", "EST", "OVEST",
    )

    fun isPlausibleRealtimeEtaMatch(feedEtaSec: Long, gpsEtaSec: Long): Boolean {
        val clampedFeed = feedEtaSec.coerceAtLeast(0L)
        if (clampedFeed <= 180L && gpsEtaSec >= 480L) return false
        val maxGap = maxOf(300L, (gpsEtaSec * 0.65).toLong())
        return abs(gpsEtaSec - clampedFeed) <= maxGap
    }

    /** The same for a vehicle on its path: a time between its fastest and its city estimate is as good as either. */
    fun isPlausibleRealtimeEtaMatch(feedEtaSec: Long, approach: GttFleetAnalyzer.BusStopApproach): Boolean =
        approach.gapSeconds(feedEtaSec) == 0L ||
            isPlausibleRealtimeEtaMatch(feedEtaSec, approach.estimatedEtaSeconds) ||
            isPlausibleRealtimeEtaMatch(feedEtaSec, approach.fastestEtaSeconds)

    private fun extractDistinctiveHeadsignTokens(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.uppercase()
            .replace(Regex("[^A-Z0-9]+"), " ")
            .trim()
            .split(' ')
            .filter { it.length >= 4 && it !in HEADSIGN_STOPWORDS }
            .toSet()
    }

    /**
     * Determines the exact `directionId` (0 or 1) that [linePatterns] uses when serving [stop].
     *
     * Crucial for Turin transit: physical stop #317 may be `directionId = 1` on Line 12,
     * while being `directionId = 0` on Line 55. Returns `null` when ambiguous on a two-way street
     * (never guesses direction).
     */
    fun resolveStopDirectionOnLinePatterns(
        stop: TransitStop,
        linePatterns: List<RoutePattern>,
        arrivalHeadsigns: List<String> = emptyList(),
    ): Int? {
        if (linePatterns.isEmpty()) return null

        // 1. Authoritative exact match of the same pole inside pattern.stops
        val exactDirs = linePatterns
            .filter { pat -> pat.stops.any { isSamePole(it, stop) } }
            .map { it.directionId }
            .distinct()
        if (exactDirs.size == 1) return exactDirs.first()

        // Both directions call here and go on, so nothing below can tell them apart. Least of all the headsigns: the board
        // lists the same times under both destinations and only one is left after removing the duplicates. Line 43 at San
        // Luigi on 25/12/2026: "Rivalta" was taken as proof and the bus for Moncalieri, 2 minutes earlier, was dropped.
        if (directionsCallingAt(stop, linePatterns).size > 1) return null

        // 2. Same physical pole match by coordinates (<= 35m)
        val bestStopDistByDir = HashMap<Int, Double>()
        for (pat in linePatterns) {
            for (st in pat.stops) {
                val d = GttFleetAnalyzer.haversineMeters(stop.lat, stop.lon, st.lat, st.lon)
                if (d <= 35.0) {
                    val prev = bestStopDistByDir[pat.directionId]
                    if (prev == null || d < prev) bestStopDistByDir[pat.directionId] = d
                }
            }
        }
        if (bestStopDistByDir.size == 1) {
            val dir = bestStopDistByDir.keys.first()
            // A lone pole close by is usually the opposite one, across the street
            if (!isAcrossTheStreet(stop, linePatterns, dir)) return dir
        }
        if (bestStopDistByDir.size >= 2) {
            val sorted = bestStopDistByDir.entries.sortedBy { it.value }
            if (sorted[0].value <= 15.0 && sorted[1].value - sorted[0].value >= 12.0) {
                return sorted[0].key
            }
        }

        // 3. Single-direction (circular) line or physically separated one-way branches
        val distinctDirs = linePatterns.map { it.directionId }.distinct()
        if (distinctDirs.size == 1) return distinctDirs.first()

        val bestPolyDistByDir = HashMap<Int, Double>()
        for (pat in linePatterns) {
            if (pat.points.size < 2) continue
            val proj = GttFleetAnalyzer.projectAlongPolyline(stop.lat, stop.lon, pat.points) ?: continue
            val prev = bestPolyDistByDir[pat.directionId]
            if (prev == null || proj.perpMeters < prev) bestPolyDistByDir[pat.directionId] = proj.perpMeters
        }
        if (bestPolyDistByDir.size == 1) return bestPolyDistByDir.keys.first()
        if (bestPolyDistByDir.size >= 2) {
            val sorted = bestPolyDistByDir.entries.sortedBy { it.value }
            if (sorted[0].value <= 40.0 && sorted[1].value - sorted[0].value >= 30.0 &&
                !isAcrossTheStreet(stop, linePatterns, sorted[0].key)
            ) {
                return sorted[0].key
            }
        }

        // 4. Unambiguous arrival headsign match against pattern terminus/name when a variant stop
        //    was omitted from the representative GTFS trip on a shared two-way street.
        if (arrivalHeadsigns.isNotEmpty() && bestPolyDistByDir.values.any { it <= 120.0 }) {
            val headsignTokens = arrivalHeadsigns
                .flatMap { extractDistinctiveHeadsignTokens(it) }
                .toSet()
            if (headsignTokens.isNotEmpty()) {
                val matchingDirs = linePatterns
                    .groupBy { it.directionId }
                    .mapNotNull { (dir, pats) ->
                        val dirTokens = pats.flatMap { p ->
                            extractDistinctiveHeadsignTokens(p.terminusName()) +
                                extractDistinctiveHeadsignTokens(p.name)
                        }.toSet()
                        val overlap = headsignTokens.intersect(dirTokens).size
                        if (overlap > 0) dir to overlap else null
                    }
                if (matchingDirs.size == 1) {
                    return matchingDirs.first().first
                }
            }
        }
        return null
    }

    /**
     * Directions whose drawn path calls at [stop] and goes on. More than one only where both run the same way through a
     * loop (line 45 in Santena, 43 at San Luigi). The last stop does not count: nobody boards a bus that ends there.
     */
    fun directionsCallingAt(stop: TransitStop, linePatterns: List<RoutePattern>): List<Int> = linePatterns
        .filter { pat -> pat.stops.dropLast(1).any { isSamePole(it, stop) } }
        .map { it.directionId }
        .distinct()

    /**
     * Direction of the runs of [line] listed on the board, read from the GTFS ([tripDirections]: trip id to direction).
     * For the stops [resolveStopDirectionOnLinePatterns] cannot place: the app then used direction 0 and, where that
     * was wrong, showed as live a vehicle going the other way (96 stop-line pairs with runs on Tuesday 29/12/2026).
     * `null` when no run is known or the runs disagree (a stop served both ways).
     */
    fun directionOfRunsAtStop(
        line: String,
        arrivals: List<StopArrival>,
        tripDirections: Map<String, Int>,
    ): Int? = arrivals
        .filter { it.lineCode.trim().equals(line, ignoreCase = true) }
        .mapNotNull { arrival -> GtfsRtProtobufParser.normalizeTripId(arrival.tripId)?.let(tripDirections::get) }
        .distinct()
        .singleOrNull()

    /**
     * Direction of the scheduled [departures], `null` if they disagree. At a terminus served both ways the runs with
     * the [headsign] the user tapped decide; the palina words it differently, so without a match all runs count.
     */
    fun directionOfScheduledRuns(
        departures: List<ScheduledStopDeparture>,
        headsign: String?,
        tripDirections: Map<String, Int>,
    ): Int? {
        fun destination(raw: String?) = shortTurinPlaceName(raw.orEmpty()).uppercase()
        val sameHeadsign = departures.filter { destination(it.headsign) == destination(headsign) }
        return sameHeadsign.ifEmpty { departures }
            .mapNotNull { GtfsRtProtobufParser.normalizeTripId(it.tripId)?.let(tripDirections::get) }
            .distinct()
            .singleOrNull()
    }

    /** The GTFS stop_id reuses the numbers of the public codes of other stops: never compare one with the other. */
    private fun isSamePole(a: TransitStop, b: TransitStop): Boolean {
        val codeA = a.stopCode.trim().substringAfterLast(":")
        val codeB = b.stopCode.trim().substringAfterLast(":")
        if (codeA.isNotEmpty() && codeB.isNotEmpty()) return codeA.equals(codeB, ignoreCase = true)
        val idA = a.stopId.trim().substringAfterLast(":")
        return idA.isNotEmpty() && idA.equals(b.stopId.trim().substringAfterLast(":"), ignoreCase = true)
    }

    /** Vehicles drive and open their doors on the right: a pole on the left of a path serves the other direction. */
    private fun isAcrossTheStreet(stop: TransitStop, linePatterns: List<RoutePattern>, directionId: Int): Boolean {
        val nearest = linePatterns
            .filter { it.directionId == directionId && it.points.size >= 2 }
            .mapNotNull { GttFleetAnalyzer.projectAlongPolyline(stop.lat, stop.lon, it.points) }
            .minByOrNull { it.perpMeters }
            ?: return false
        return nearest.rightOffsetMeters < -ACROSS_STREET_TOLERANCE_METERS
    }

    /**
     * Strictly resolves the EXACT live [BusVehicle] for a tapped [StopArrival] on ANY line
     * (tracked line or another line like 55/5).
     *
     * NEVER falls back to blind "nearest straight-line bus" guessing. A bus is returned ONLY when:
     * 1. Exact `vehicleId` matches (and is not in depot / opposite direction / already passed), OR
     * 2. Exact `tripId` matches (same safety checks), OR
     * 3. `arrival.isRealtime` AND [targetLinePatterns] resolves the line's exact direction at [stop]
     *    AND an unclaimed upstream bus along that exact polyline has an ETA matching `arrival`'s ETA.
     */
    fun findExactBusForArrival(
        arrival: StopArrival,
        stop: TransitStop,
        allLivePool: List<BusVehicle>,
        targetLinePatterns: List<RoutePattern>,
        claimedVehicleIds: Set<String> = emptySet(),
        nowMillis: Long,
    ): BusVehicle? {
        val nowSec = nowMillis / 1000L
        val targetLine = arrival.lineCode.trim().uppercase()
        val resolvedStopDir = resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = targetLinePatterns,
            arrivalHeadsigns = listOf(arrival.headsign),
        )
        val stopOnTargetLine = resolvedStopDir?.let { stop.copy(directionId = it) }

        fun isValidMatchedBus(bus: BusVehicle): Boolean {
            val health = GttFleetAnalyzer.assess(bus, targetLinePatterns, nowMillis)
            if (health.isInDepot ||
                health.isStaleGps ||
                GttFleetAnalyzer.isConfirmedMatoPhantom(bus, targetLinePatterns, nowMillis)
            ) {
                return false
            }
            if (stopOnTargetLine != null && targetLinePatterns.isNotEmpty()) {
                val busDir = GttFleetAnalyzer.resolveDirectionId(bus, targetLinePatterns)
                if (busDir != null && busDir != stopOnTargetLine.directionId) return false
                val approach = GttFleetAnalyzer.estimateBusApproachToStop(
                    bus = bus,
                    stop = stopOnTargetLine,
                    routePatterns = targetLinePatterns,
                    nowMillis = nowMillis,
                    allowTrafficPaused = true,
                )
                if (approach != null && approach.alreadyPassed) return false
            }
            return true
        }

        // 1. Canonical vehicleId match
        val vid = GtfsRtProtobufParser.canonicalFleetId(arrival.vehicleId).ifBlank { null }
        if (vid != null) {
            val exactVeh = allLivePool.firstOrNull {
                (GtfsRtProtobufParser.canonicalFleetId(it.vehicleId).equals(vid, ignoreCase = true) ||
                    GtfsRtProtobufParser.canonicalFleetId(it.label).equals(vid, ignoreCase = true)) &&
                    (it.lineCode.equals(targetLine, ignoreCase = true) ||
                        GtfsRtProtobufParser.normalizeGttLineCode(it.rawRouteId).equals(targetLine, ignoreCase = true))
            }
            if (exactVeh != null && isValidMatchedBus(exactVeh)) return exactVeh
        }

        // 2. Normalized tripId match
        val cleanTrip = GtfsRtProtobufParser.normalizeTripId(arrival.tripId)
        if (cleanTrip != null) {
            val exactTripBus = allLivePool.firstOrNull { bus ->
                val busTrip = GtfsRtProtobufParser.normalizeTripId(bus.tripId)
                busTrip != null && busTrip.equals(cleanTrip, ignoreCase = true) &&
                    (bus.lineCode.equals(targetLine, ignoreCase = true) ||
                        GtfsRtProtobufParser.normalizeGttLineCode(bus.rawRouteId).equals(targetLine, ignoreCase = true))
            }
            if (exactTripBus != null && isValidMatchedBus(exactTripBus)) return exactTripBus
        }

        // 3. Strict polyline-verified same-direction ETA match ONLY for realtime arrivals
        if (!arrival.isRealtime || stopOnTargetLine == null || targetLinePatterns.isEmpty()) {
            return null
        }

        val targetEtaSec = (arrival.arrivalEpochSeconds - nowSec).coerceAtLeast(0L)

        val canonicalClaimedIds = claimedVehicleIds
            .map { GtfsRtProtobufParser.canonicalFleetId(it).ifBlank { it.trim() } }
            .toSet()

        val candidates = allLivePool.mapNotNull { bus ->
            if (!bus.lineCode.equals(targetLine, ignoreCase = true) &&
                !GtfsRtProtobufParser.normalizeGttLineCode(bus.rawRouteId).equals(targetLine, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            val canonBusId = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            if (canonBusId in canonicalClaimedIds || bus.vehicleId in claimedVehicleIds) return@mapNotNull null
            val candidateHealth = GttFleetAnalyzer.assess(bus, targetLinePatterns, nowMillis)
            if (candidateHealth.isInDepot ||
                candidateHealth.isStaleGps ||
                GttFleetAnalyzer.isConfirmedMatoPhantom(bus, targetLinePatterns, nowMillis)
            ) {
                return@mapNotNull null
            }
            val approach = GttFleetAnalyzer.estimateBusApproachToStop(
                bus = bus,
                stop = stopOnTargetLine,
                routePatterns = targetLinePatterns,
                nowMillis = nowMillis,
                allowTrafficPaused = true,
            ) ?: return@mapNotNull null
            if (approach.alreadyPassed || approach.remainingMeters > UPSTREAM_MATCH_MAX_METERS) return@mapNotNull null
            if (!isPlausibleRealtimeEtaMatch(targetEtaSec, approach.estimatedEtaSeconds)) return@mapNotNull null
            bus to abs(approach.estimatedEtaSeconds - targetEtaSec)
        }

        return candidates.minByOrNull { it.second }?.first
    }

    enum class LinkedVehicleVerdict {
        VALID,
        DETACH_VEHICLE_ONLY,
        DEFINITELY_INVALID,
    }

    fun classifyLinkedVehicleForStop(
        bus: BusVehicle,
        expectedLine: String,
        stop: TransitStop,
        patterns: List<RoutePattern>,
        originPoint: GeoPoint?,
        nowMillis: Long,
    ): LinkedVehicleVerdict {
        val matchesExpectedLine = bus.lineCode.equals(expectedLine, ignoreCase = true) ||
            GtfsRtProtobufParser.normalizeGttLineCode(bus.rawRouteId).equals(expectedLine, ignoreCase = true)
        if (!matchesExpectedLine) return LinkedVehicleVerdict.DEFINITELY_INVALID

        val spatial = GttFleetAnalyzer.assessSpatial(bus, patterns)
        val health = GttFleetAnalyzer.assessWithSpatial(bus, spatial, nowMillis)
        if (health.isInDepot ||
            GttFleetAnalyzer.isConfirmedMatoPhantomWithSpatial(bus, spatial, patterns.isNotEmpty(), nowMillis)
        ) {
            return LinkedVehicleVerdict.DEFINITELY_INVALID
        }
        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, patterns)
        if (resolvedDir != null && resolvedDir != stop.directionId) {
            return LinkedVehicleVerdict.DEFINITELY_INVALID
        }

        val atOriginTerminus = originPoint != null &&
            (bus.speedKmh ?: 0f) < 15f &&
            GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, originPoint.lat, originPoint.lon) <= 320.0
        if (atOriginTerminus) return LinkedVehicleVerdict.VALID

        // Lagged GPS or wide detour (>500m) does NOT prove a GTT Palina realtime arrival is false:
        // keep the arrival on the board and only detach the unreliable vehicle pin.
        if (health.isStaleGps || health.isOffRoute) {
            return LinkedVehicleVerdict.DETACH_VEHICLE_ONLY
        }

        val dirPat = patterns
            .filter { it.directionId == stop.directionId && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: patterns.firstOrNull { it.directionId == stop.directionId && it.points.size >= 2 }
        if (dirPat != null) {
            val busProj = RoutePassMatcher.projectVehicle(bus, dirPat.points)
                ?: return LinkedVehicleVerdict.DETACH_VEHICLE_ONLY
            // Strict opposite heading (>= 135 deg) rejects wrong-way buses while tolerating sharp
            // 105-134 deg Turin intersections, roundabouts, and short roadworks detours (<500m).
            val b = bus.bearing
            if (b != null && GttFleetAnalyzer.angleDiffDeg(b.toDouble(), busProj.tangentBearingDeg) >= 135.0) {
                return LinkedVehicleVerdict.DEFINITELY_INVALID
            }
        } else {
            val b = bus.bearing
            val dist = GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, stop.lat, stop.lon)
            if (b != null && dist > 180.0) {
                val toStop = GttFleetAnalyzer.initialBearingDeg(bus.latitude, bus.longitude, stop.lat, stop.lon)
                if (GttFleetAnalyzer.angleDiffDeg(b.toDouble(), toStop) >= 135.0) {
                    return LinkedVehicleVerdict.DEFINITELY_INVALID
                }
            }
        }
        return LinkedVehicleVerdict.VALID
    }

    data class OtherLineContext(
        val patterns: List<RoutePattern>,
        /** Direction in which each vehicle of [approachByVehId] calls at the stop. */
        val directionByVehId: Map<String, Int>,
        /** Two when both call at the stop: [terminusName], [terminusFloorSec] and [originPoint] are then unknown. */
        val servedDirections: List<Int>,
        val terminusName: String?,
        val terminusFloorSec: Long?,
        val originPoint: GeoPoint?,
        val activeBuses: List<BusVehicle>,
        val approachByVehId: Map<String, GttFleetAnalyzer.BusStopApproach>,
        val approachingUpstream: List<GttFleetAnalyzer.BusStopApproach>,
        val recentlyPassedDownstream: List<GttFleetAnalyzer.BusStopApproach>,
    )

    /** Approach of [bus] to [stop] in the first of [servedDirections] it is travelling in, with that direction. */
    fun approachInServedDirection(
        bus: BusVehicle,
        stop: TransitStop,
        servedDirections: List<Int>,
        patterns: List<RoutePattern>,
        nowMillis: Long,
    ): Pair<Int, GttFleetAnalyzer.BusStopApproach>? = servedDirections.firstNotNullOfOrNull { direction ->
        GttFleetAnalyzer.estimateBusApproachToStop(
            bus = bus,
            stop = stop.copy(directionId = direction),
            routePatterns = patterns,
            nowMillis = nowMillis,
            allowTrafficPaused = true,
        )?.let { direction to it }
    }

    /** The one of [servedDirections] in which [bus] has to be judged: its own if it is among them. */
    fun servedDirectionOf(bus: BusVehicle, servedDirections: List<Int>, patterns: List<RoutePattern>): Int? =
        servedDirections.singleOrNull()
            ?: GttFleetAnalyzer.resolveDirectionId(bus, patterns)?.takeIf { it in servedDirections }
            ?: servedDirections.firstOrNull()

    /**
     * Destination to show for a vehicle travelling in [directionId], at a stop served both ways. [headsign] comes from the
     * board, which does not say which of its times goes where: it is replaced only when it names the other direction.
     */
    fun headsignOfVehicle(headsign: String, directionId: Int, patterns: List<RoutePattern>): String {
        val named = directionsNamedBy(headsign, patterns)
        if (named.isEmpty() || directionId in named) return headsign
        return patterns.firstOrNull { it.directionId == directionId }?.terminusName() ?: headsign
    }

    /** Directions whose terminus or name shares a distinctive word with [headsign]. */
    fun directionsNamedBy(headsign: String, patterns: List<RoutePattern>): Set<Int> {
        val named = extractDistinctiveHeadsignTokens(headsign)
        return patterns
            .filter { pat ->
                (extractDistinctiveHeadsignTokens(pat.terminusName()) + extractDistinctiveHeadsignTokens(pat.name))
                    .any { it in named }
            }
            .mapTo(HashSet()) { it.directionId }
    }

    fun buildOtherLineContexts(
        stop: TransitStop,
        normPref: String,
        nowMillis: Long,
        otherLinePatterns: Map<String, List<RoutePattern>>,
        headsignsByLine: Map<String, List<String>>,
        reliableLiveByLine: Map<String, List<BusVehicle>>,
    ): Map<String, OtherLineContext> {
    val otherLineContexts = HashMap<String, OtherLineContext>()
    for ((rawKey, patterns) in otherLinePatterns) {
        val lineKey = rawKey.trim().uppercase()
        if (lineKey.isEmpty() || lineKey == normPref || patterns.isEmpty()) continue
        val otherDir = resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = patterns,
            arrivalHeadsigns = headsignsByLine[lineKey].orEmpty(),
        )
        // Served both ways: as for the selected line, each vehicle is judged in its own direction
        val servedDirections = otherDir?.let(::listOf) ?: directionsCallingAt(stop, patterns)
        if (servedDirections.isEmpty()) continue
        val otherDirPat = patterns
            .filter { it.directionId == otherDir && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: patterns.firstOrNull { otherDir != null && it.directionId == otherDir && it.points.size >= 2 }
        val otherAlong = otherDirPat?.let { pat ->
            RoutePassMatcher.projectStop(stop, pat)
                ?.takeIf { it.perpMeters <= 220.0 }
                ?.alongMeters
        }
        val otherFloor = otherAlong?.let { along ->
            if (along < 250.0) 90L else (along / 5.8).toLong().coerceIn(180L, 1_200L)
        }
        val otherOriginPoint = otherDirPat?.stops?.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
            ?: otherDirPat?.points?.firstOrNull()
        val otherBuses = GttFleetAnalyzer.filterOutConfirmedMatoPhantoms(
            vehicles = reliableLiveByLine[lineKey].orEmpty(),
            routePatterns = patterns,
            nowMillis = nowMillis,
        )
        val appMap = LinkedHashMap<String, GttFleetAnalyzer.BusStopApproach>()
        val directionByVehId = HashMap<String, Int>()
        for (bus in otherBuses) {
            val (direction, app) = approachInServedDirection(bus, stop, servedDirections, patterns, nowMillis) ?: continue
            val canonBusId = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            appMap[canonBusId] = app
            directionByVehId[canonBusId] = direction
        }
        val upstream = appMap.values
            .filter { !it.alreadyPassed && it.remainingMeters <= UPSTREAM_MATCH_MAX_METERS }
            .sortedBy { it.remainingMeters }
        val recentlyPassed = appMap.values
            .filter { it.alreadyPassed && it.remainingMeters in -950.0..-75.0 }
        otherLineContexts[lineKey] = OtherLineContext(
            patterns = patterns,
            directionByVehId = directionByVehId,
            servedDirections = servedDirections,
            terminusName = otherDirPat?.terminusName(),
            terminusFloorSec = otherFloor,
            originPoint = otherOriginPoint,
            activeBuses = otherBuses,
            approachByVehId = appMap,
            approachingUpstream = upstream,
            recentlyPassedDownstream = recentlyPassed,
        )
    }
        return otherLineContexts
    }

    fun filterAndDedupReconciledArrivals(
        out: List<StopArrival>,
        normPref: String,
        nowSec: Long,
        stop: TransitStop,
        hasCityWideLiveFeed: Boolean,
        detachedValidArrivals: Set<StopArrival>,
        coveredVehicleIds: Set<String>,
        prefLineVehicles: List<BusVehicle>,
        prefOriginPoint: GeoPoint?,
        terminusFloorSec: Long?,
        approachingUpstream: List<GttFleetAnalyzer.BusStopApproach>,
        prefRecentlyPassed: List<GttFleetAnalyzer.BusStopApproach>,
        otherLineContexts: Map<String, OtherLineContext>,
        reliableLiveByLine: Map<String, List<BusVehicle>>,
        isLineTracked: (String) -> Boolean,
    ): List<StopArrival> {
    val verifiedLiveByLine = out
        .filter { it.isRealtime && !it.vehicleId.isNullOrBlank() }
        .groupBy { it.lineCode.trim().uppercase() }

    fun countOriginTerminusBuses(
        lineBuses: List<BusVehicle>,
        originPoint: GeoPoint?,
    ): Int {
        if (originPoint == null || lineBuses.isEmpty()) return 0
        return lineBuses.count { bus ->
            val cid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            if (cid in coveredVehicleIds) return@count false
            GttFleetAnalyzer.haversineMeters(
                bus.latitude,
                bus.longitude,
                originPoint.lat,
                originPoint.lon,
            ) <= 320.0
        }
    }

    fun hasSecondPhysicalBusForSlot(
        unclaimedUpstream: List<GttFleetAnalyzer.BusStopApproach>,
        originTerminusCount: Int,
        floorSec: Long?,
        slotEtaSec: Long,
    ): Boolean {
        val toleranceSec = maxOf(360L, (slotEtaSec.coerceAtLeast(0L) * 0.55).toLong())
        if (unclaimedUpstream.any { abs(it.estimatedEtaSeconds - slotEtaSec) <= toleranceSec }) {
            return true
        }
        if (originTerminusCount > 0 && floorSec != null && slotEtaSec >= floorSec) {
            return true
        }
        return false
    }

    val prefUnclaimedUpstream = approachingUpstream.filter {
        val cid = GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
        cid !in coveredVehicleIds
    }
    val prefOriginTerminusCount = countOriginTerminusBuses(prefLineVehicles, prefOriginPoint)

    val hasPrefLiveTelemetry = prefLineVehicles.isNotEmpty() && terminusFloorSec != null
    val rawScheduledByLine = out
        .filter { !it.isRealtime }
        .groupBy { it.lineCode.trim().uppercase() }

    fun isDuplicateNearVerifiedLive(
        arr: StopArrival,
        verifiedSameLine: List<StopArrival>,
        sameLineScheduled: List<StopArrival>,
    ): Boolean {
        val hasHighFreqSched = sameLineScheduled.any { other ->
            other !== arr && abs(other.arrivalEpochSeconds - arr.arrivalEpochSeconds) <= 480L
        }
        return verifiedSameLine.any { tracked ->
            val diff = tracked.arrivalEpochSeconds - arr.arrivalEpochSeconds
            val withinWindow = abs(diff) <= 360L || diff in -240L..540L
            if (!withinWindow) return@any false
            // On high-frequency lines (<= 8 min schedule), a scheduled bus 4-6 min AFTER
            // a GPS-linked bus near the start of the route can be the real next run about
            // to turn around at the terminus — never drop it as a duplicate.
            val gapAfterTracked = arr.arrivalEpochSeconds - tracked.arrivalEpochSeconds
            if (hasHighFreqSched && gapAfterTracked in 240L..360L) return@any false
            true
        }
    }

    fun waitingAtOriginCount(lineKey: String): Int = if (lineKey.equals(normPref, ignoreCase = true)) {
        prefOriginTerminusCount
    } else {
        otherLineContexts[lineKey]?.let { countOriginTerminusBuses(it.activeBuses, it.originPoint) } ?: 0
    }

    fun floorSecOf(lineKey: String): Long? =
        if (lineKey.equals(normPref, ignoreCase = true)) terminusFloorSec else otherLineContexts[lineKey]?.terminusFloorSec

    // MaTO predicts a run without saying which vehicle makes it. Alone that proves nothing, but a vehicle parked at the
    // first stop can make it: one departure each, the earliest ones it can physically reach. Real case, 24/12/2026:
    // line 46 at stop 1411, bus 1388 waiting 100 m away left after 8 minutes, and the app hid MaTO's "6 minutes".
    val departuresWithAWaitingVehicle: Set<StopArrival> = out
        .filter { it.isRealtime && it.vehicleId.isNullOrBlank() && it.sourceLabel == "MATO Live" }
        .groupBy { it.lineCode.trim().uppercase() }
        .flatMap { (lineKey, runs) ->
            val waiting = waitingAtOriginCount(lineKey)
            val floorSec = floorSecOf(lineKey) ?: return@flatMap emptyList()
            runs.filter { run ->
                run.arrivalEpochSeconds - nowSec >= floorSec &&
                    verifiedLiveByLine[lineKey].orEmpty()
                        .none { abs(it.arrivalEpochSeconds - run.arrivalEpochSeconds) <= 240L }
            }.sortedBy { it.arrivalEpochSeconds }.take(waiting)
        }
        .toSet()

    // A run due sooner than a bus can come from the terminus is normally a phantom, but not if its vehicle is still
    // standing there: it is late. Recorded on 24/12/2026: 22 of 24 such vehicles left within 11 minutes. Nearly always
    // the board already predicts that bus 14-22 minutes after its timetable minute, so the run is kept only when the
    // line has no live prediction in the next 25 minutes (line 59 at stop 1411: due 18:47, passed 18:53, not listed).
    val lateDepartures: Set<StopArrival> = out
        .filter { it.vehicleId.isNullOrBlank() && (!it.isRealtime || it.sourceLabel == "MATO Live") }
        .groupBy { it.lineCode.trim().uppercase() }
        .flatMap { (lineKey, runs) ->
            val waiting = waitingAtOriginCount(lineKey) - runs.count { it in departuresWithAWaitingVehicle }
            val floorSec = floorSecOf(lineKey)
            if (waiting <= 0 || floorSec == null) return@flatMap emptyList()
            val isPredicted = out.any { live ->
                live.isRealtime && live.lineCode.trim().equals(lineKey, ignoreCase = true) &&
                    (live.sourceLabel != "MATO Live" || !live.vehicleId.isNullOrBlank()) &&
                    live.arrivalEpochSeconds - nowSec <= 25L * 60L
            }
            // The vehicle can still make this one on time: the earlier run is the phantom.
            val canMakeTheNextRun = runs.any { it.arrivalEpochSeconds - nowSec in floorSec..floorSec + 240L }
            if (isPredicted || canMakeTheNextRun) return@flatMap emptyList()
            runs.filter { it.arrivalEpochSeconds - nowSec < floorSec }
                .sortedByDescending { it.arrivalEpochSeconds }
                .take(waiting)
        }
        .toSet()

    val afterPrimaryFilter = out.filter { arr ->
        if (arr in lateDepartures) return@filter true
        val vid = arr.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
        if (vid != null || arr in detachedValidArrivals) return@filter true

        val lineKey = arr.lineCode.trim().uppercase()
        val isPref = lineKey.equals(normPref, ignoreCase = true)
        val feedEtaSec = arr.arrivalEpochSeconds - nowSec
        val verifiedSameLine = verifiedLiveByLine[lineKey].orEmpty()
        val sameLineScheduled = rawScheduledByLine[lineKey].orEmpty()

        val lineHasLiveAndGeo: Boolean
        val lineFloorSec: Long?
        val lineUnclaimedUpstream: List<GttFleetAnalyzer.BusStopApproach>
        val lineRecentlyPassed: List<GttFleetAnalyzer.BusStopApproach>
        val lineOriginCount: Int

        if (isPref) {
            lineHasLiveAndGeo = hasPrefLiveTelemetry
            lineFloorSec = terminusFloorSec
            lineUnclaimedUpstream = prefUnclaimedUpstream
            lineRecentlyPassed = prefRecentlyPassed
            lineOriginCount = prefOriginTerminusCount
        } else {
            val otherCtx = otherLineContexts[lineKey]
            lineFloorSec = otherCtx?.terminusFloorSec
            lineHasLiveAndGeo = otherCtx != null && otherCtx.activeBuses.isNotEmpty() && lineFloorSec != null
            lineUnclaimedUpstream = otherCtx?.approachingUpstream.orEmpty().filter {
                val cid = GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                cid !in coveredVehicleIds
            }
            lineRecentlyPassed = otherCtx?.recentlyPassedDownstream.orEmpty()
            lineOriginCount = if (otherCtx != null) {
                countOriginTerminusBuses(otherCtx.activeBuses, otherCtx.originPoint)
            } else {
                0
            }
        }

        if (arr.sourceLabel == "GTT Palina" && arr.isRealtime) {
            if (lineHasLiveAndGeo) {
                val hasSecondBus = hasSecondPhysicalBusForSlot(
                    unclaimedUpstream = lineUnclaimedUpstream,
                    originTerminusCount = lineOriginCount,
                    floorSec = lineFloorSec,
                    slotEtaSec = feedEtaSec,
                )
                val isDuplicateNearTracked = verifiedSameLine.any { tracked ->
                    abs(tracked.arrivalEpochSeconds - arr.arrivalEpochSeconds) <= 240L
                }
                if (isDuplicateNearTracked && !hasSecondBus) {
                    return@filter false
                }
                val canDepartFromNearbyOrigin = lineOriginCount > 0 &&
                    lineFloorSec != null &&
                    feedEtaSec >= (lineFloorSec - 60L).coerceAtLeast(60L)
                val isPostPassageGhost = feedEtaSec <= 180L &&
                    lineRecentlyPassed.isNotEmpty() &&
                    lineUnclaimedUpstream.isEmpty() &&
                    !canDepartFromNearbyOrigin &&
                    verifiedSameLine.none { abs(it.arrivalEpochSeconds - arr.arrivalEpochSeconds) <= 180L }
                if (isPostPassageGhost) {
                    return@filter false
                }
            }
            return@filter true
        }

        if (isPref && hasPrefLiveTelemetry) {
            if (arr.isRealtime && feedEtaSec <= 25L * 60L) return@filter arr in departuresWithAWaitingVehicle
            if (!arr.isRealtime) {
                if (feedEtaSec < terminusFloorSec) return@filter false
                val nearVerifiedLive = isDuplicateNearVerifiedLive(arr, verifiedSameLine, sameLineScheduled)
                if (nearVerifiedLive && !hasSecondPhysicalBusForSlot(
                        unclaimedUpstream = lineUnclaimedUpstream,
                        originTerminusCount = lineOriginCount,
                        floorSec = terminusFloorSec,
                        slotEtaSec = feedEtaSec,
                    )
                ) {
                    return@filter false
                }
            }
            return@filter true
        }

        if (!isPref) {
            val otherBuses = reliableLiveByLine[lineKey].orEmpty()
            if (lineHasLiveAndGeo && lineFloorSec != null) {
                if (arr.isRealtime && feedEtaSec <= 25L * 60L) return@filter arr in departuresWithAWaitingVehicle
                if (!arr.isRealtime) {
                    if (feedEtaSec < lineFloorSec) return@filter false
                    val nearVerifiedLive = isDuplicateNearVerifiedLive(arr, verifiedSameLine, sameLineScheduled)
                    if (nearVerifiedLive && !hasSecondPhysicalBusForSlot(
                            unclaimedUpstream = lineUnclaimedUpstream,
                            originTerminusCount = lineOriginCount,
                            floorSec = lineFloorSec,
                            slotEtaSec = feedEtaSec,
                        )
                    ) {
                        return@filter false
                    }
                }
            } else if (otherBuses.isNotEmpty() && feedEtaSec <= 12L * 60L) {
                val maxReachableMeters = maxOf(700.0, feedEtaSec * 7.2 + 500.0)
                val anyReachable = otherBuses.any { bus ->
                    val dist = GttFleetAnalyzer.haversineMeters(
                        bus.latitude,
                        bus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    if (dist > maxReachableMeters) return@any false
                    if (dist <= 300.0) return@any true
                    val b = bus.bearing ?: return@any true
                    val toStop = GttFleetAnalyzer.initialBearingDeg(
                        bus.latitude,
                        bus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    GttFleetAnalyzer.angleDiffDeg(b.toDouble(), toStop) <= 130.0
                }
                if (!anyReachable) return@filter false
            } else if (otherBuses.isEmpty() && hasCityWideLiveFeed && feedEtaSec <= 15L * 60L) {
                // No vehicle of this line in the whole city: a phantom on a tracked line, but meaningless on a
                // line that never publishes positions (see LiveTrackedLines). Only GTT's own timetable for
                // today is trusted here; the arrival stays an estimate and is never shown as live.
                val isRunOfUntrackedLine = !arr.isRealtime &&
                    arr.sourceLabel == GttStopArrivalsParser.GTT_TIMETABLE_LABEL &&
                    !isLineTracked(lineKey)
                if (!isRunOfUntrackedLine) return@filter false
            }
        }

        true
    }

    // Second pass: collapse an unlinked scheduled slot sitting 1..6 min AFTER a surviving
    // unlinked realtime arrival (e.g., GTT Palina emitting an early AVM turnaround prediction
    // at 15:41 alongside the same trip's 15:46 scheduled slot) ONLY when both timetable cadence
    // and physical bus supply confirm it is not a real second bus on a frequent/bunched line.
    val survivingLiveByLine = afterPrimaryFilter
        .filter { it.isRealtime }
        .groupBy { it.lineCode.trim().uppercase() }
    val survivingSchedByLine = afterPrimaryFilter
        .filter { !it.isRealtime }
        .groupBy { it.lineCode.trim().uppercase() }

    val dedupedAfterUnlinkedLive = afterPrimaryFilter.filter { arr ->
        if (arr.isRealtime || !arr.vehicleId.isNullOrBlank() || arr in detachedValidArrivals) {
            return@filter true
        }
        val lineKey = arr.lineCode.trim().uppercase()
        val isPref = lineKey.equals(normPref, ignoreCase = true)
        val lineHasLiveAndGeo: Boolean
        val lineFloorSec: Long?
        val lineUnclaimedUpstream: List<GttFleetAnalyzer.BusStopApproach>
        val lineOriginCount: Int
        if (isPref) {
            lineHasLiveAndGeo = hasPrefLiveTelemetry
            lineFloorSec = terminusFloorSec
            lineUnclaimedUpstream = prefUnclaimedUpstream
            lineOriginCount = prefOriginTerminusCount
        } else {
            val otherCtx = otherLineContexts[lineKey]
            lineFloorSec = otherCtx?.terminusFloorSec
            lineHasLiveAndGeo = otherCtx != null && otherCtx.activeBuses.isNotEmpty() && lineFloorSec != null
            lineUnclaimedUpstream = otherCtx?.approachingUpstream.orEmpty().filter {
                val cid = GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                cid !in coveredVehicleIds
            }
            lineOriginCount = if (otherCtx != null) {
                countOriginTerminusBuses(otherCtx.activeBuses, otherCtx.originPoint)
            } else {
                0
            }
        }
        if (!lineHasLiveAndGeo) return@filter true

        val sameLineLive = survivingLiveByLine[lineKey].orEmpty()
        val sameLineSched = survivingSchedByLine[lineKey].orEmpty()
        val arrTrip = GtfsRtProtobufParser.normalizeTripId(arr.tripId)
        val feedEtaSec = arr.arrivalEpochSeconds - nowSec

        // Guard 1: If scheduled entries themselves run on a high-frequency (<= 8 min) cadence, preserve.
        val hasHighFreqSchedule = sameLineSched.any { other ->
            other !== arr && abs(other.arrivalEpochSeconds - arr.arrivalEpochSeconds) <= 480L
        }
        if (hasHighFreqSchedule) return@filter true

        // Guard 2: If >= 2 unclaimed physical buses can serve both the unlinked Live and this slot, preserve.
        val toleranceSec = maxOf(360L, (feedEtaSec.coerceAtLeast(0L) * 0.55).toLong())
        val matchingUnclaimedCount = lineUnclaimedUpstream.count {
            abs(it.estimatedEtaSeconds - feedEtaSec) <= toleranceSec
        }
        val eligibleOriginCount = if (lineFloorSec != null && feedEtaSec >= lineFloorSec) lineOriginCount else 0
        if (matchingUnclaimedCount + eligibleOriginCount >= 2) return@filter true

        val nextSched = sameLineSched
            .filter { it !== arr && it.arrivalEpochSeconds > arr.arrivalEpochSeconds }
            .minByOrNull { it.arrivalEpochSeconds }

        val duplicateOfUnlinkedLive = sameLineLive.any { live ->
            if (!live.vehicleId.isNullOrBlank()) return@any false
            val gapAfterLive = arr.arrivalEpochSeconds - live.arrivalEpochSeconds
            if (gapAfterLive !in 1L..360L) return@any false

            // Guard 3: Never collapse distinct known trips or an explicitly late live bus swallowing the next slot.
            val liveTrip = GtfsRtProtobufParser.normalizeTripId(live.tripId)
            if (arrTrip != null && liveTrip != null && !arrTrip.equals(liveTrip, ignoreCase = true)) {
                return@any false
            }
            if ((live.delaySeconds ?: 0) >= 180) return@any false

            // Guard 4: If live arrivals themselves run on a high-frequency (<= 8 min) cadence, preserve.
            val hasHighFreqLive = sameLineLive.any { other ->
                other !== live && abs(other.arrivalEpochSeconds - live.arrivalEpochSeconds) <= 480L
            }
            if (hasHighFreqLive) return@any false

            // Guard 5: On ~10-11 min scheduled lines, preserve `arr` if `live` looks like a late
            // previous run (or no prior live run proves `live` isn't delayed into the gap before `arr`).
            if (nextSched != null && (nextSched.arrivalEpochSeconds - arr.arrivalEpochSeconds) <= 660L) {
                val prevLive = sameLineLive
                    .filter { it !== live && it.arrivalEpochSeconds < live.arrivalEpochSeconds }
                    .maxByOrNull { it.arrivalEpochSeconds }
                if (prevLive == null || (live.arrivalEpochSeconds - prevLive.arrivalEpochSeconds) >= 780L) {
                    return@any false
                }
            }
            true
        }
        !duplicateOfUnlinkedLive
    }
        // The vehicle has not left yet, so the time is an estimate and must not look live.
        return dedupedAfterUnlinkedLive.map { arr ->
            if (arr in lateDepartures) {
                val earliestPossible = nowSec + (floorSecOf(arr.lineCode.trim().uppercase()) ?: 0L)
                return@map arr.copy(
                    arrivalEpochSeconds = maxOf(arr.arrivalEpochSeconds, earliestPossible),
                    isRealtime = false,
                    sourceLabel = if (arr.isRealtime) "Orario" else arr.sourceLabel,
                )
            }
            val isShortTerm = arr.arrivalEpochSeconds - nowSec <= 25L * 60L
            if (isShortTerm && arr in departuresWithAWaitingVehicle) arr.copy(isRealtime = false, sourceLabel = "Orario") else arr
        }
    }
}
