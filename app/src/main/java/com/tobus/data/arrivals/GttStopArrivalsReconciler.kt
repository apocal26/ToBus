package com.tobus.data.arrivals

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.eitherDestination
import com.tobus.data.model.transit.isGenericDirectionLabel
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import kotlin.math.abs

/**
 * Pure physics-consistent reconciliation engine matching stop arrival predictions against live
 * GPS positions and route polylines across both the focused line and crossing Turin lines.
 *
 * Responsibilities:
 * - Resolves the true `directionId` of a physical stop on any line's route patterns.
 * - Matches tapped arrival rows strictly to their exact physical [BusVehicle] without guessing.
 * - Overrides wildly wrong feed ETAs when a tracked bus is physically right upstream.
 * - Eliminates post-passage ghosts, depot buses, and physically impossible phantom arrivals.
 */
internal object GttStopArrivalsReconciler {
    /** Same limit after which the app stops showing vehicle counts and live arrivals not refreshed. */
    private const val POSITIONS_MAX_AGE_MS = 5L * 60_000L

    private const val GPS_INJECT_MAX_METERS = 6_500.0

    /**
     * A vehicle GTT does not announce gets a row of its own only while it is still short of the pole. GTT takes the row away as the vehicle
     * goes by, and in the next 75 m, where it does not count as passed yet, the app wrote it again as "Ora": on 28 and 29/12/2026 a
     * quarter of the rows added here (121 of 439) were buses that had just left. With 5 m of margin none of the 126 still to come is lost.
     */
    private const val GPS_INJECT_MIN_METERS = -5.0

    /** Beyond this the prediction may be the vehicle's next lap. */
    private const val ONLY_VEHICLE_MAX_GAP_SEC = 600L

    /** Same bus: 5.5 to 8.4 minutes between the two times. Different buses: from 16 up (25/12/2026). */
    private const val EARLY_PREDICTION_MAX_GAP_SEC = 600L

    fun resolveStopDirectionOnLinePatterns(
        stop: TransitStop,
        linePatterns: List<RoutePattern>,
        arrivalHeadsigns: List<String> = emptyList(),
    ): Int? = GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(
        stop = stop,
        linePatterns = linePatterns,
        arrivalHeadsigns = arrivalHeadsigns,
    )

    fun findExactBusForArrival(
        arrival: StopArrival,
        stop: TransitStop,
        allLivePool: List<BusVehicle>,
        targetLinePatterns: List<RoutePattern>,
        claimedVehicleIds: Set<String> = emptySet(),
        nowMillis: Long,
    ): BusVehicle? = GttStopArrivalsMatching.findExactBusForArrival(
        arrival = arrival,
        stop = stop,
        allLivePool = allLivePool,
        targetLinePatterns = targetLinePatterns,
        claimedVehicleIds = claimedVehicleIds,
        nowMillis = nowMillis,
    )

    /**
     * True for a vehicle still parked at the first stop of its line. Its distance says nothing about when it will
     * leave: on 24/12/2026 one stood at Carlo Felice for over 15 minutes while stop 39, 120 m ahead, said "arriving".
     * Until it moves, only the board, MaTO or the timetable can tell the time. Same rule as the arrival alerts.
     */
    private fun isWaitingAtOrigin(
        approach: GttFleetAnalyzer.BusStopApproach,
        stop: TransitStop,
        patterns: List<RoutePattern>,
        nowMillis: Long,
    ): Boolean = GttFleetAnalyzer.estimateBusApproachToStop(
        bus = approach.bus,
        stop = stop,
        routePatterns = patterns,
        nowMillis = nowMillis,
        allowTrafficPaused = true,
        requireDepartedFromOrigin = true,
    ) == null

    /** The vehicle that agrees best with a live time of the board; among those that agree, the one whose estimate is closest. */
    private fun closestTo(feedEtaSec: Long) =
        compareBy<GttFleetAnalyzer.BusStopApproach>({ it.gapSeconds(feedEtaSec) }, { abs(it.estimatedEtaSeconds - feedEtaSec) })

    /**
     * The live prediction that belongs to [approach] when it is the only vehicle in service on its line, even if the
     * two times are too far apart for [GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch]. Returns its index in [rows].
     *
     * Real case of 24/12/2026, line VEX at stop 1411: one bus (9243), GPS said 5.8 minutes and the board 13.4, so it was
     * shown twice. It passed after 10, and the board's row followed it all the way. With more vehicles on the line the
     * prediction could be another bus, so nothing is merged; nor is a run that MaTO ties to a different trip.
     */
    private fun livePredictionOfOnlyVehicle(
        approach: GttFleetAnalyzer.BusStopApproach,
        lineKey: String,
        lineVehicles: List<BusVehicle>?,
        rows: List<StopArrival>,
        nowSec: Long,
    ): Int? {
        if (lineVehicles?.size != 1) return null
        // Only later than the GPS estimate: a much earlier one would announce a vehicle that is still far away.
        fun gapSec(row: StopArrival) = (row.arrivalEpochSeconds - nowSec) - approach.estimatedEtaSeconds
        return rows.withIndex()
            .filter { (_, row) ->
                row.lineCode.equals(lineKey, ignoreCase = true) && row.isRealtime && row.vehicleId == null &&
                    (row.tripId == null || row.tripId == approach.bus.tripId) &&
                    gapSec(row) in 0L..ONLY_VEHICLE_MAX_GAP_SEC
            }
            .minByOrNull { (_, row) -> gapSec(row) }
            ?.index
    }

    /**
     * The live time of the board that belongs to [approach] although it is too early for
     * [GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch]. Returns its index in [rows].
     *
     * GTT counts down early while the bus is still far, so for one reading the two times drift apart and the same bus
     * was listed twice. Five cases out of 989 boards on 25/12/2026, such as 33 at stop 622: board 3.3 minutes, GPS 10.7,
     * real passage 8.9. In all five the readings before and after tied that same vehicle to that same time.
     *
     * Only for the nearest vehicle still without a time and the only live time before it. Farther apart than
     * [EARLY_PREDICTION_MAX_GAP_SEC] they are two buses: 43 at 2947, 1.8 minutes without a position and the next at 19.9.
     */
    private fun earlyPredictionOfNearestVehicle(
        approach: GttFleetAnalyzer.BusStopApproach,
        lineKey: String,
        approachingUpstream: List<GttFleetAnalyzer.BusStopApproach>,
        coveredVehicleIds: Set<String>,
        rows: List<StopArrival>,
        nowSec: Long,
    ): Int? {
        // Only where the vehicle would otherwise get a row of its own
        if (approach.isTrafficPaused || approach.remainingMeters > GPS_INJECT_MAX_METERS) return null
        val nearest = approachingUpstream
            .filter { GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId } !in coveredVehicleIds }
            .minByOrNull { it.remainingMeters }
        if (nearest !== approach) return null
        val earlier = rows.withIndex().filter { (_, row) ->
            row.lineCode.equals(lineKey, ignoreCase = true) && row.isRealtime && row.vehicleId == null &&
                row.arrivalEpochSeconds - nowSec < approach.estimatedEtaSeconds
        }
        return earlier.singleOrNull()
            ?.takeIf { (_, row) ->
                (row.tripId == null || row.tripId == approach.bus.tripId) &&
                    approach.estimatedEtaSeconds - (row.arrivalEpochSeconds - nowSec) <= EARLY_PREDICTION_MAX_GAP_SEC
            }
            ?.index
    }

    /**
     * Halfway between the board and the GPS estimate. The bus passed in between: on average (four cases timed) the board
     * was 4.7 minutes early, the GPS 2.1 late (one misses the bus), the middle 1.3 early.
     */
    private fun halfway(boardEpochSec: Long, approach: GttFleetAnalyzer.BusStopApproach, nowSec: Long): Long =
        (boardEpochSec + nowSec + approach.estimatedEtaSeconds) / 2L

    /**
     * Reconciles raw stop arrivals from GTT Palina / MATO / TripUpdates with live GPS vehicle
     * positions across ALL Turin lines:
     * 1. Corrects wildly erroneous feed ETAs when a tracked live bus is physically right upstream.
     * 2. Drops stale ghost predictions for buses that already passed the stop or are heading away.
     * 3. Absorbs delayed-bus timetable slots (-3 min..+8 min) so a delayed bus never shows twice.
     * 4. Links exact verified `vehicleId` onto BOTH [preferredLine] and other-line arrivals using
     *    each line's TRUE direction and polyline at this stop.
     * 5. Drops physically impossible unlinked phantom arrivals on BOTH [preferredLine] and other lines.
     *
     * [isLineTracked] tells whether GTT publishes positions for a line; without that knowledge every line is
     * treated as tracked, so a run with no vehicle around is dropped.
     *
     * [isStopDirectionProven] is false when neither the drawn path nor the runs of the day place [stop] on
     * [preferredLine]: usually the line does not call there today and only drives past, so none of its vehicles is an
     * arrival (179 stop-line pairs on 25/12/2026 could show one as live). The rows of the board stay. A stop drawn on both
     * paths is not one of those: see [GttStopArrivalsMatching.directionsCallingAt].
     */
    fun reconcileLiveVehiclesWithArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        allLivePool: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        rawArrivals: List<StopArrival>,
        nowMillis: Long,
        otherLinePatterns: Map<String, List<RoutePattern>> = emptyMap(),
        isLineTracked: (String) -> Boolean = { true },
        isStopDirectionProven: Boolean = true,
    ): List<StopArrival> {
        val nowSec = nowMillis / 1000L
        val normPref = preferredLine.trim().uppercase()
        val headsignsByLine = rawArrivals
            .groupBy { it.lineCode.trim().uppercase() }
            .mapValues { (_, list) -> list.map { it.headsign }.distinct() }

        // Build a single unified fleet pool merging allLivePool + liveVehicles (keeping freshest entry per canonical ID)
        // so preferredLine and crossing lines ALWAYS reconcile against the exact same live GPS pool.
        val unifiedById = LinkedHashMap<String, BusVehicle>(allLivePool.size + liveVehicles.size)
        for (bus in allLivePool) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            val existing = unifiedById[cid]
            if (existing == null || bus.fetchedAtMillis > existing.fetchedAtMillis) {
                unifiedById[cid] = bus
            }
        }
        for (bus in liveVehicles) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            val existing = unifiedById[cid]
            if (existing == null || bus.fetchedAtMillis >= existing.fetchedAtMillis) {
                unifiedById[cid] = bus
            }
        }
        // Everything below also deduces from the ABSENCE of vehicles ("no line 9 around, so the 23:36 is a phantom").
        // That only holds with a current picture: without network the last positions stayed here for ever and hid real
        // timetable runs (24/12, stop 1949). The age is that of our reading, not of the vehicle's own GPS fix, so a
        // working feed with a few frozen vehicles is judged exactly as before.
        unifiedById.values.removeAll { nowMillis - it.fetchedAtMillis > POSITIONS_MAX_AGE_MS }
        val unifiedPool = unifiedById.values.toList()

        val provenPrefDir = resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = routePatterns,
            arrivalHeadsigns = headsignsByLine[normPref].orEmpty(),
        ) ?: stop.directionId.takeIf { isStopDirectionProven }
        val resolvedPrefDir = provenPrefDir ?: stop.directionId
        val stopForPref = stop.copy(directionId = resolvedPrefDir)

        // No proven direction, no path: its terminus and its distance from the origin would judge the arrivals below
        val dirPattern = routePatterns.takeIf { provenPrefDir != null }.orEmpty()
            .filter { it.directionId == resolvedPrefDir && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: routePatterns.firstOrNull { it.directionId == provenPrefDir && it.points.size >= 2 }
        val dirTerminus = dirPattern?.terminusName()
        val stopAlongMeters = dirPattern?.let { pat ->
            RoutePassMatcher.projectStop(stop, pat)
                ?.takeIf { it.perpMeters <= 220.0 }
                ?.alongMeters
        }
        val terminusFloorSec: Long? = stopAlongMeters?.let { along ->
            if (along < 250.0) 90L else (along / 5.8).toLong().coerceIn(180L, 1_200L)
        }
        val prefOriginPoint = dirPattern?.stops?.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
            ?: dirPattern?.points?.firstOrNull()

        val prefLineVehicles = GttFleetAnalyzer.filterOutConfirmedMatoPhantoms(
            vehicles = unifiedPool.filter {
                it.lineCode.equals(normPref, ignoreCase = true) ||
                    GtfsRtProtobufParser.normalizeGttLineCode(it.rawRouteId).equals(normPref, ignoreCase = true)
            },
            routePatterns = routePatterns,
            nowMillis = nowMillis,
        )
        val approachByVehicleId = LinkedHashMap<String, GttFleetAnalyzer.BusStopApproach>()
        // A pole that both directions serve (a loop through a town) has no single direction: each vehicle has its own
        val servedDirections = provenPrefDir?.let(::listOf)
            ?: GttStopArrivalsMatching.directionsCallingAt(stop, routePatterns)
        val directionByVehicleId = HashMap<String, Int>()
        for (bus in prefLineVehicles) {
            val (direction, approach) = GttStopArrivalsMatching.approachInServedDirection(
                bus = bus,
                stop = stop,
                servedDirections = servedDirections,
                patterns = routePatterns,
                nowMillis = nowMillis,
            ) ?: continue
            val canonVid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            approachByVehicleId[canonVid] = approach
            directionByVehicleId[canonVid] = direction
        }
        val approachingUpstream = approachByVehicleId.values
            .filter { !it.alreadyPassed && it.remainingMeters <= GttStopArrivalsMatching.UPSTREAM_MATCH_MAX_METERS }
            .sortedBy { it.remainingMeters }
        val prefRecentlyPassed = approachByVehicleId.values
            .filter { it.alreadyPassed && it.remainingMeters in -950.0..-75.0 }

        val allLiveById = unifiedById
        val reliableLiveByLine = HashMap<String, MutableList<BusVehicle>>()
        for (bus in unifiedPool) {
            val h = GttFleetAnalyzer.assess(bus, emptyList(), nowMillis)
            if (h.isInDepot || h.isStaleGps) continue
            val primaryKey = bus.lineCode.trim().uppercase()
            if (primaryKey.isNotEmpty()) {
                reliableLiveByLine.getOrPut(primaryKey) { ArrayList() }.add(bus)
            }
            val rawNorm = GtfsRtProtobufParser.normalizeGttLineCode(bus.rawRouteId).trim().uppercase()
            if (rawNorm.isNotEmpty() && rawNorm != "?" && rawNorm != primaryKey) {
                reliableLiveByLine.getOrPut(rawNorm) { ArrayList() }.add(bus)
            }
        }
        val hasCityWideLiveFeed = unifiedPool.size >= 25

        val otherLineContexts = GttStopArrivalsMatching.buildOtherLineContexts(
            stop = stop,
            normPref = normPref,
            nowMillis = nowMillis,
            otherLinePatterns = otherLinePatterns,
            headsignsByLine = headsignsByLine,
            reliableLiveByLine = reliableLiveByLine,
        )

        // Process already-linked arrivals first, then unlinked realtime arrivals, then scheduled slots
        val orderedRawArrivals = rawArrivals.sortedWith(
            compareByDescending<StopArrival> { !it.vehicleId.isNullOrBlank() }
                .thenByDescending { it.isRealtime }
                .thenBy { it.arrivalEpochSeconds },
        )

        val coveredVehicleIds = HashSet<String>()
        val detachedValidArrivals = HashSet<StopArrival>()
        val out = mutableListOf<StopArrival>()

        for (arr in orderedRawArrivals) {
            val lineKey = arr.lineCode.trim().uppercase()
            val isPref = lineKey.equals(normPref, ignoreCase = true)
            val vid = GtfsRtProtobufParser.canonicalFleetId(arr.vehicleId).ifBlank { null }
            val feedEtaSec = arr.arrivalEpochSeconds - nowSec

            if (isPref && vid != null) {
                val approach = approachByVehicleId[vid]
                if (approach != null) {
                    if (approach.alreadyPassed) {
                        if (feedEtaSec <= 15L * 60L) {
                            continue
                        } else {
                            out.add(
                                arr.copy(
                                    isRealtime = false,
                                    vehicleId = null,
                                    sourceLabel = "Orario",
                                ),
                            )
                            continue
                        }
                    } else {
                        val gpsEtaSec = approach.estimatedEtaSeconds
                        val maxToleranceSec = maxOf(300L, (gpsEtaSec * 0.65).toLong())
                        val wildlyWrongFeed = abs(feedEtaSec - gpsEtaSec) > maxToleranceSec
                        val nearStopButFeedHuge = approach.remainingMeters <= 1_400.0 && feedEtaSec > gpsEtaSec + 240L
                        coveredVehicleIds.add(vid)
                        if (wildlyWrongFeed || nearStopButFeedHuge) {
                            out.add(
                                arr.copy(
                                    arrivalEpochSeconds = nowSec + gpsEtaSec,
                                    isRealtime = true,
                                    vehicleId = vid,
                                    headsign = arr.headsign.takeUnless { it.startsWith("Linea ", true) }
                                        ?: dirTerminus
                                        ?: arr.headsign,
                                    sourceLabel = "GPS Live",
                                ),
                            )
                        } else {
                            out.add(arr)
                        }
                        continue
                    }
                } else {
                    val knownBus = prefLineVehicles.firstOrNull {
                        GtfsRtProtobufParser.canonicalFleetId(it.vehicleId) == vid
                    } ?: allLiveById[vid]
                    if (knownBus != null) {
                        when (
                            GttStopArrivalsMatching.classifyLinkedVehicleForStop(
                                bus = knownBus,
                                expectedLine = normPref,
                                stop = GttStopArrivalsMatching.servedDirectionOf(knownBus, servedDirections, routePatterns)
                                    ?.let { stop.copy(directionId = it) }
                                    ?: stopForPref,
                                patterns = routePatterns,
                                originPoint = prefOriginPoint,
                                nowMillis = nowMillis,
                            )
                        ) {
                            GttStopArrivalsMatching.LinkedVehicleVerdict.DEFINITELY_INVALID -> {
                                if (feedEtaSec <= 12L * 60L) {
                                    continue
                                } else {
                                    out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                                    continue
                                }
                            }
                            GttStopArrivalsMatching.LinkedVehicleVerdict.DETACH_VEHICLE_ONLY -> {
                                val detached = arr.copy(vehicleId = null)
                                detachedValidArrivals.add(detached)
                                out.add(detached)
                                continue
                            }
                            GttStopArrivalsMatching.LinkedVehicleVerdict.VALID -> Unit
                        }
                    }
                }
            } else if (!isPref) {
                val otherCtx = otherLineContexts[lineKey]
                if (vid != null) {
                    val otherApproach = otherCtx?.approachByVehId?.get(vid)
                    if (otherCtx != null && otherApproach != null) {
                        if (otherApproach.alreadyPassed) {
                            if (feedEtaSec <= 15L * 60L) {
                                continue
                            } else {
                                out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                                continue
                            }
                        } else {
                            val gpsEtaSec = otherApproach.estimatedEtaSeconds
                            val maxToleranceSec = maxOf(300L, (gpsEtaSec * 0.65).toLong())
                            val wildlyWrongFeed = abs(feedEtaSec - gpsEtaSec) > maxToleranceSec
                            val nearStopButFeedHuge = otherApproach.remainingMeters <= 1_400.0 && feedEtaSec > gpsEtaSec + 240L
                            coveredVehicleIds.add(vid)
                            if (wildlyWrongFeed || nearStopButFeedHuge) {
                                out.add(
                                    arr.copy(
                                        arrivalEpochSeconds = nowSec + gpsEtaSec,
                                        isRealtime = true,
                                        vehicleId = vid,
                                        headsign = arr.headsign.takeUnless { it.startsWith("Linea ", true) }
                                            ?: otherCtx.terminusName
                                            ?: arr.headsign,
                                        sourceLabel = "GPS Live",
                                    ),
                                )
                            } else {
                                out.add(arr)
                            }
                            continue
                        }
                    } else if (otherCtx != null) {
                        val knownOther = allLiveById[vid]
                        if (knownOther != null) {
                            when (
                                GttStopArrivalsMatching.classifyLinkedVehicleForStop(
                                    bus = knownOther,
                                    expectedLine = lineKey,
                                    stop = GttStopArrivalsMatching
                                        .servedDirectionOf(knownOther, otherCtx.servedDirections, otherCtx.patterns)
                                        ?.let { stop.copy(directionId = it) }
                                        ?: stop,
                                    patterns = otherCtx.patterns,
                                    originPoint = otherCtx.originPoint,
                                    nowMillis = nowMillis,
                                )
                            ) {
                                GttStopArrivalsMatching.LinkedVehicleVerdict.DEFINITELY_INVALID -> {
                                    if (feedEtaSec <= 12L * 60L) {
                                        continue
                                    } else {
                                        out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                                        continue
                                    }
                                }
                                GttStopArrivalsMatching.LinkedVehicleVerdict.DETACH_VEHICLE_ONLY -> {
                                    val detached = arr.copy(vehicleId = null)
                                    detachedValidArrivals.add(detached)
                                    out.add(detached)
                                    continue
                                }
                                GttStopArrivalsMatching.LinkedVehicleVerdict.VALID -> Unit
                            }
                        }
                    } else if (arr.isRealtime) {
                        val otherBus = allLiveById[vid]
                        if (otherBus != null) {
                            val distM = GttFleetAnalyzer.haversineMeters(
                                otherBus.latitude,
                                otherBus.longitude,
                                stop.lat,
                                stop.lon,
                            )
                            val bearing = otherBus.bearing
                            val toStop = GttFleetAnalyzer.initialBearingDeg(
                                otherBus.latitude,
                                otherBus.longitude,
                                stop.lat,
                                stop.lon,
                            )
                            val angleDiff = bearing?.let {
                                GttFleetAnalyzer.angleDiffDeg(it.toDouble(), toStop)
                            }
                            if (distM <= 260.0 && (angleDiff == null || angleDiff <= 80.0) && feedEtaSec > 8L * 60L) {
                                val fixedSec = ((distM / 4.8).toLong()).coerceIn(20L, 90L)
                                out.add(arr.copy(arrivalEpochSeconds = nowSec + fixedSec, sourceLabel = "GPS Live"))
                                continue
                            }
                            if (distM >= 450.0 && angleDiff != null && angleDiff >= 135.0 && feedEtaSec <= 120L) {
                                continue
                            }
                        }
                    }
                } else if (arr.isRealtime && otherCtx != null && otherCtx.approachingUpstream.isNotEmpty()) {
                    val bestMatch = otherCtx.approachingUpstream
                        .filter {
                            val cid = GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                            cid !in coveredVehicleIds
                        }
                        .minWithOrNull(closestTo(feedEtaSec))
                    if (bestMatch != null && GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(feedEtaSec, bestMatch)) {
                        val cid = GtfsRtProtobufParser.canonicalFleetId(bestMatch.bus.vehicleId).ifBlank { bestMatch.bus.vehicleId }
                        coveredVehicleIds.add(cid)
                        out.add(
                            arr.copy(
                                vehicleId = bestMatch.bus.vehicleId,
                                tripId = arr.tripId ?: bestMatch.bus.tripId,
                            ),
                        )
                        continue
                    }
                }
            }

            if (isPref && vid == null && arr.isRealtime && approachingUpstream.isNotEmpty()) {
                val bestMatch = approachingUpstream
                    .filter {
                        val cid = GtfsRtProtobufParser.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                        cid !in coveredVehicleIds
                    }
                    .minWithOrNull(closestTo(feedEtaSec))
                if (bestMatch != null && GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(feedEtaSec, bestMatch)) {
                    val cid = GtfsRtProtobufParser.canonicalFleetId(bestMatch.bus.vehicleId).ifBlank { bestMatch.bus.vehicleId }
                    coveredVehicleIds.add(cid)
                    out.add(arr.copy(vehicleId = bestMatch.bus.vehicleId, tripId = arr.tripId ?: bestMatch.bus.tripId))
                    continue
                }
            }

            out.add(arr)
        }

        // Always ensure EVERY approaching reliable live bus on preferredLine is represented
        for (approach in approachingUpstream) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(approach.bus.vehicleId).ifBlank { approach.bus.vehicleId }
            if (cid in coveredVehicleIds) continue
            val vehicleDirection = directionByVehicleId[cid] ?: resolvedPrefDir
            if (isWaitingAtOrigin(approach, stop.copy(directionId = vehicleDirection), routePatterns, nowMillis)) continue
            val vehicleTerminus = dirTerminus
                ?: routePatterns.firstOrNull { it.directionId == vehicleDirection }?.terminusName()
            val existingCloseIdx = out.withIndex()
                .filter { (_, existing) ->
                    if (!existing.lineCode.equals(normPref, ignoreCase = true) || existing.vehicleId != null) {
                        return@filter false
                    }
                    val existingEta = existing.arrivalEpochSeconds - nowSec
                    val delta = approach.estimatedEtaSeconds - existingEta
                    if (existing.isRealtime) {
                        GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(existingEta, approach)
                    } else {
                        delta in -240L..540L
                    }
                }
                .minByOrNull { (_, existing) ->
                    abs((existing.arrivalEpochSeconds - nowSec) - approach.estimatedEtaSeconds)
                }
                ?.index

            // The board follows the same vehicle, so its time is kept and only the vehicle is added.
            val ownPredictionIdx = if (existingCloseIdx == null) {
                livePredictionOfOnlyVehicle(approach, normPref, reliableLiveByLine[normPref], out, nowSec)
            } else {
                null
            }
            val earlyPredictionIdx = if (existingCloseIdx == null && ownPredictionIdx == null) {
                earlyPredictionOfNearestVehicle(approach, normPref, approachingUpstream, coveredVehicleIds, out, nowSec)
            } else {
                null
            }
            if (existingCloseIdx != null) {
                val existing = out[existingCloseIdx]
                val existingEta = existing.arrivalEpochSeconds - nowSec
                val shouldUpdateEta = !existing.isRealtime || approach.gapSeconds(existingEta) > 180L
                out[existingCloseIdx] = existing.copy(
                    arrivalEpochSeconds = if (shouldUpdateEta) nowSec + approach.estimatedEtaSeconds else existing.arrivalEpochSeconds,
                    isRealtime = true,
                    vehicleId = approach.bus.vehicleId,
                    tripId = existing.tripId ?: approach.bus.tripId,
                    headsign = existing.headsign.takeUnless { it.startsWith("Linea ", true) }
                        ?: vehicleTerminus
                        ?: existing.headsign,
                    sourceLabel = if (shouldUpdateEta) "GPS Live" else existing.sourceLabel,
                )
                coveredVehicleIds.add(cid)
            } else if (earlyPredictionIdx != null) {
                val existing = out[earlyPredictionIdx]
                out[earlyPredictionIdx] = existing.copy(
                    arrivalEpochSeconds = halfway(existing.arrivalEpochSeconds, approach, nowSec),
                    vehicleId = approach.bus.vehicleId,
                    tripId = existing.tripId ?: approach.bus.tripId,
                    sourceLabel = "GPS Live",
                )
                coveredVehicleIds.add(cid)
            } else if (ownPredictionIdx != null) {
                val existing = out[ownPredictionIdx]
                out[ownPredictionIdx] = existing.copy(
                    vehicleId = approach.bus.vehicleId,
                    tripId = existing.tripId ?: approach.bus.tripId,
                )
                coveredVehicleIds.add(cid)
            } else if (!approach.isTrafficPaused && approach.remainingMeters in GPS_INJECT_MIN_METERS..GPS_INJECT_MAX_METERS) {
                out.add(
                    StopArrival(
                        lineCode = normPref,
                        headsign = vehicleTerminus ?: "Linea $normPref",
                        arrivalEpochSeconds = nowSec + approach.estimatedEtaSeconds,
                        isRealtime = true,
                        delaySeconds = approach.bus.delaySeconds,
                        vehicleId = approach.bus.vehicleId,
                        tripId = approach.bus.tripId,
                        sourceLabel = "GPS Live",
                    ),
                )
                coveredVehicleIds.add(cid)
            }
        }

        // For OTHER lines with resolved route geometry, apply the EXACT SAME absorption & approaching-bus
        // live injection rules so switching active lines NEVER causes GPS icons or live arrivals to vanish.
        val rawLinesPresent = rawArrivals.map { it.lineCode.trim().uppercase() }.toHashSet()
        for ((lineKey, otherCtx) in otherLineContexts) {
            val lineServedAtStop = lineKey in rawLinesPresent
            for (approach in otherCtx.approachingUpstream) {
                val cid = GtfsRtProtobufParser.canonicalFleetId(approach.bus.vehicleId).ifBlank { approach.bus.vehicleId }
                if (cid in coveredVehicleIds) continue
                val vehicleDirection = otherCtx.directionByVehId[cid] ?: continue
                if (isWaitingAtOrigin(approach, stop.copy(directionId = vehicleDirection), otherCtx.patterns, nowMillis)) continue
                val vehicleTerminus = otherCtx.terminusName
                    ?: otherCtx.patterns.firstOrNull { it.directionId == vehicleDirection }?.terminusName()
                val existingCloseIdx = out.withIndex()
                    .filter { (_, existing) ->
                        if (!existing.lineCode.equals(lineKey, ignoreCase = true) || existing.vehicleId != null) {
                            return@filter false
                        }
                        val existingEta = existing.arrivalEpochSeconds - nowSec
                        val delta = approach.estimatedEtaSeconds - existingEta
                        if (existing.isRealtime) {
                            GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(existingEta, approach)
                        } else {
                            delta in -240L..540L
                        }
                    }
                    .minByOrNull { (_, existing) ->
                        abs((existing.arrivalEpochSeconds - nowSec) - approach.estimatedEtaSeconds)
                    }
                    ?.index
                // The board follows the same vehicle, so its time is kept and only the vehicle is added.
                val ownPredictionIdx = if (existingCloseIdx == null) {
                    livePredictionOfOnlyVehicle(approach, lineKey, reliableLiveByLine[lineKey], out, nowSec)
                } else {
                    null
                }
                val earlyPredictionIdx = if (existingCloseIdx == null && ownPredictionIdx == null) {
                    earlyPredictionOfNearestVehicle(approach, lineKey, otherCtx.approachingUpstream, coveredVehicleIds, out, nowSec)
                } else {
                    null
                }
                if (existingCloseIdx != null) {
                    val existing = out[existingCloseIdx]
                    val existingEta = existing.arrivalEpochSeconds - nowSec
                    val shouldUpdateEta = !existing.isRealtime || approach.gapSeconds(existingEta) > 180L
                    out[existingCloseIdx] = existing.copy(
                        arrivalEpochSeconds = if (shouldUpdateEta) nowSec + approach.estimatedEtaSeconds else existing.arrivalEpochSeconds,
                        isRealtime = true,
                        vehicleId = approach.bus.vehicleId,
                        tripId = existing.tripId ?: approach.bus.tripId,
                        headsign = existing.headsign.takeUnless { it.startsWith("Linea ", true) }
                            ?: vehicleTerminus
                            ?: existing.headsign,
                        sourceLabel = if (shouldUpdateEta) "GPS Live" else existing.sourceLabel,
                    )
                    coveredVehicleIds.add(cid)
                } else if (earlyPredictionIdx != null) {
                    val existing = out[earlyPredictionIdx]
                    out[earlyPredictionIdx] = existing.copy(
                        arrivalEpochSeconds = halfway(existing.arrivalEpochSeconds, approach, nowSec),
                        vehicleId = approach.bus.vehicleId,
                        tripId = existing.tripId ?: approach.bus.tripId,
                        sourceLabel = "GPS Live",
                    )
                    coveredVehicleIds.add(cid)
                } else if (ownPredictionIdx != null) {
                    val existing = out[ownPredictionIdx]
                    out[ownPredictionIdx] = existing.copy(
                        vehicleId = approach.bus.vehicleId,
                        tripId = existing.tripId ?: approach.bus.tripId,
                    )
                    coveredVehicleIds.add(cid)
                } else if (lineServedAtStop && !approach.isTrafficPaused && approach.remainingMeters in GPS_INJECT_MIN_METERS..GPS_INJECT_MAX_METERS) {
                    out.add(
                        StopArrival(
                            lineCode = lineKey,
                            headsign = vehicleTerminus ?: "Linea $lineKey",
                            arrivalEpochSeconds = nowSec + approach.estimatedEtaSeconds,
                            isRealtime = true,
                            delaySeconds = approach.bus.delaySeconds,
                            vehicleId = approach.bus.vehicleId,
                            tripId = approach.bus.tripId,
                            sourceLabel = "GPS Live",
                        ),
                    )
                    coveredVehicleIds.add(cid)
                }
            }
        }

        fun withHeadsignOfItsVehicle(boardRow: StopArrival): StopArrival {
            val otherHeadsign = boardRow.otherPossibleHeadsign
            val row = boardRow.copy(otherPossibleHeadsign = null)
            val lineKey = row.lineCode.trim().uppercase()
            val isPref = lineKey.equals(normPref, ignoreCase = true)
            val otherCtx = otherLineContexts[lineKey]
            val served = if (isPref) servedDirections else otherCtx?.servedDirections.orEmpty()
            if (served.size < 2) return row
            val vehicleId = GtfsRtProtobufParser.canonicalFleetId(row.vehicleId)
            val patterns = if (isPref) routePatterns else otherCtx?.patterns.orEmpty()
            val direction = (if (isPref) directionByVehicleId else otherCtx?.directionByVehId)?.get(vehicleId)
                // No vehicle to follow. A live time GTT gives for both destinations keeps both: every way of choosing one
                // was wrong too often (measured on real passages, see "Fermata servita nei due versi" in DATA_SOURCES.md)
                ?: return if (otherHeadsign != null) {
                    row.copy(headsign = eitherDestination(row.headsign, otherHeadsign), otherPossibleHeadsign = otherHeadsign)
                } else {
                    row.copy(
                        directionAtSharedStop = GttStopArrivalsMatching.directionsNamedBy(row.headsign, patterns).singleOrNull(),
                    )
                }
            // GTT's own name for that way when the board gives it ("Moncalieri"), as on the other rows of the line
            val boardHeadsign = listOfNotNull(row.headsign, otherHeadsign)
                .firstOrNull { direction in GttStopArrivalsMatching.directionsNamedBy(it, patterns) } ?: row.headsign
            return row.copy(
                headsign = GttStopArrivalsMatching.headsignOfVehicle(boardHeadsign, direction, patterns),
                directionAtSharedStop = direction,
            )
        }

        val hasPrefLiveTelemetry = prefLineVehicles.isNotEmpty() && terminusFloorSec != null
        val dedupedAfterUnlinkedLive = GttStopArrivalsMatching.filterAndDedupReconciledArrivals(
            out = out,
            normPref = normPref,
            nowSec = nowSec,
            stop = stop,
            hasCityWideLiveFeed = hasCityWideLiveFeed,
            detachedValidArrivals = detachedValidArrivals,
            coveredVehicleIds = coveredVehicleIds,
            prefLineVehicles = prefLineVehicles,
            prefOriginPoint = prefOriginPoint,
            terminusFloorSec = terminusFloorSec,
            approachingUpstream = approachingUpstream,
            prefRecentlyPassed = prefRecentlyPassed,
            otherLineContexts = otherLineContexts,
            reliableLiveByLine = reliableLiveByLine,
            isLineTracked = isLineTracked,
        )

        return dedupedAfterUnlinkedLive.map { row ->
            val arr = withHeadsignOfItsVehicle(row)
            if (!isGenericDirectionLabel(arr.headsign)) {
                arr
            } else {
                val lineKey = arr.lineCode.trim().uppercase()
                val exactTerminus = if (lineKey.equals(normPref, ignoreCase = true)) {
                    dirTerminus
                } else {
                    otherLineContexts[lineKey]?.terminusName
                }
                if (!exactTerminus.isNullOrBlank() && !isGenericDirectionLabel(exactTerminus)) {
                    arr.copy(headsign = exactTerminus)
                } else {
                    arr
                }
            }
        }
    }
}
