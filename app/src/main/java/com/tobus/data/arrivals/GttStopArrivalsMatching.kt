// Stop-direction resolution and vehicle-to-arrival matching helpers for stop boards.
package com.tobus.data.arrivals

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.core.initialBearingDeg
import com.tobus.core.haversineMeters
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.GTT_TIMETABLE_LABEL
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.core.GttIdentifiers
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
                val d = haversineMeters(stop.lat, stop.lon, st.lat, st.lon)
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
        .mapNotNull { arrival -> GttIdentifiers.normalizeTripId(arrival.tripId)?.let(tripDirections::get) }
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
            .mapNotNull { GttIdentifiers.normalizeTripId(it.tripId)?.let(tripDirections::get) }
            .distinct()
            .singleOrNull()
    }

    /** The GTFS stop_id reuses the numbers of the public codes of other stops: never compare one with the other. */
    internal fun isSamePole(a: TransitStop, b: TransitStop): Boolean {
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
        val vid = GttIdentifiers.canonicalFleetId(arrival.vehicleId).ifBlank { null }
        if (vid != null) {
            val exactVeh = allLivePool.firstOrNull {
                (GttIdentifiers.canonicalFleetId(it.vehicleId).equals(vid, ignoreCase = true) ||
                    GttIdentifiers.canonicalFleetId(it.label).equals(vid, ignoreCase = true)) &&
                    (it.lineCode.equals(targetLine, ignoreCase = true) ||
                        GttIdentifiers.normalizeGttLineCode(it.rawRouteId).equals(targetLine, ignoreCase = true))
            }
            if (exactVeh != null && isValidMatchedBus(exactVeh)) return exactVeh
        }

        // 2. Normalized tripId match
        val cleanTrip = GttIdentifiers.normalizeTripId(arrival.tripId)
        if (cleanTrip != null) {
            val exactTripBus = allLivePool.firstOrNull { bus ->
                val busTrip = GttIdentifiers.normalizeTripId(bus.tripId)
                busTrip != null && busTrip.equals(cleanTrip, ignoreCase = true) &&
                    (bus.lineCode.equals(targetLine, ignoreCase = true) ||
                        GttIdentifiers.normalizeGttLineCode(bus.rawRouteId).equals(targetLine, ignoreCase = true))
            }
            if (exactTripBus != null && isValidMatchedBus(exactTripBus)) return exactTripBus
        }

        // 3. Strict polyline-verified same-direction ETA match ONLY for realtime arrivals
        if (!arrival.isRealtime || stopOnTargetLine == null || targetLinePatterns.isEmpty()) {
            return null
        }

        val targetEtaSec = (arrival.arrivalEpochSeconds - nowSec).coerceAtLeast(0L)

        val canonicalClaimedIds = claimedVehicleIds
            .map { GttIdentifiers.canonicalFleetId(it).ifBlank { it.trim() } }
            .toSet()

        val candidates = allLivePool.mapNotNull { bus ->
            if (!bus.lineCode.equals(targetLine, ignoreCase = true) &&
                !GttIdentifiers.normalizeGttLineCode(bus.rawRouteId).equals(targetLine, ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            val canonBusId = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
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
            GttIdentifiers.normalizeGttLineCode(bus.rawRouteId).equals(expectedLine, ignoreCase = true)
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
            haversineMeters(bus.latitude, bus.longitude, originPoint.lat, originPoint.lon) <= 320.0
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
            if (b != null && GttFleetGeometry.angleDiffDeg(b.toDouble(), busProj.tangentBearingDeg) >= 135.0) {
                return LinkedVehicleVerdict.DEFINITELY_INVALID
            }
        } else {
            val b = bus.bearing
            val dist = haversineMeters(bus.latitude, bus.longitude, stop.lat, stop.lon)
            if (b != null && dist > 180.0) {
                val toStop = initialBearingDeg(bus.latitude, bus.longitude, stop.lat, stop.lon)
                if (GttFleetGeometry.angleDiffDeg(b.toDouble(), toStop) >= 135.0) {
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
}
