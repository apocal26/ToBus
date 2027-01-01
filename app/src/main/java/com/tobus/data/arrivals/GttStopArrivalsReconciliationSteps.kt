// Row-level reconciliation and approaching-vehicle coverage steps for stop arrival boards.
package com.tobus.data.arrivals

import com.tobus.core.GttIdentifiers
import com.tobus.core.haversineMeters
import com.tobus.core.initialBearingDeg
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import kotlin.math.abs

internal class ReconciliationState(
    val coveredVehicleIds: HashSet<String> = HashSet(),
    val detachedValidArrivals: HashSet<StopArrival> = HashSet(),
    val out: MutableList<StopArrival> = mutableListOf(),
)

internal object GttStopArrivalsReconciliationSteps {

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
            .filter { GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId } !in coveredVehicleIds }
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

    // Step 6: reconcile each ordered raw arrival row against live vehicles (preferred vs other lines stay separate).
    fun reconcileRawArrivalRows(
        orderedRawArrivals: List<StopArrival>,
        stop: TransitStop,
        normPref: String,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        nowSec: Long,
        allLiveById: Map<String, BusVehicle>,
        prefGeometry: PreferredLineGeometry,
        prefApproaches: PreferredLineApproaches,
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
    ): ReconciliationState {
        val state = ReconciliationState()
        for (arr in orderedRawArrivals) {
            val lineKey = arr.lineCode.trim().uppercase()
            val isPref = lineKey.equals(normPref, ignoreCase = true)
            val vid = GttIdentifiers.canonicalFleetId(arr.vehicleId).ifBlank { null }
            val feedEtaSec = arr.arrivalEpochSeconds - nowSec

            val handled = when {
                isPref && vid != null -> reconcileLinkedPreferredArrival(
                    arr = arr,
                    vid = vid,
                    feedEtaSec = feedEtaSec,
                    stop = stop,
                    normPref = normPref,
                    routePatterns = routePatterns,
                    nowMillis = nowMillis,
                    nowSec = nowSec,
                    allLiveById = allLiveById,
                    prefGeometry = prefGeometry,
                    prefApproaches = prefApproaches,
                    state = state,
                )
                !isPref -> reconcileOtherLineArrival(
                    arr = arr,
                    lineKey = lineKey,
                    vid = vid,
                    feedEtaSec = feedEtaSec,
                    stop = stop,
                    nowMillis = nowMillis,
                    nowSec = nowSec,
                    allLiveById = allLiveById,
                    otherLineContexts = otherLineContexts,
                    state = state,
                )
                arr.isRealtime && prefApproaches.approachingUpstream.isNotEmpty() -> reconcileUnlinkedPreferredRealtimeArrival(
                    arr = arr,
                    feedEtaSec = feedEtaSec,
                    approachingUpstream = prefApproaches.approachingUpstream,
                    state = state,
                )
                else -> false
            }

            if (!handled) {
                state.out.add(arr)
            }
        }
        return state
    }

    private fun reconcileLinkedPreferredArrival(
        arr: StopArrival,
        vid: String,
        feedEtaSec: Long,
        stop: TransitStop,
        normPref: String,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        nowSec: Long,
        allLiveById: Map<String, BusVehicle>,
        prefGeometry: PreferredLineGeometry,
        prefApproaches: PreferredLineApproaches,
        state: ReconciliationState,
    ): Boolean {
        val approach = prefApproaches.approachByVehicleId[vid]
        if (approach != null) {
            if (approach.alreadyPassed) {
                if (feedEtaSec <= 15L * 60L) {
                    return true
                } else {
                    state.out.add(
                        arr.copy(
                            isRealtime = false,
                            vehicleId = null,
                            sourceLabel = "Orario",
                        ),
                    )
                    return true
                }
            } else {
                val gpsEtaSec = approach.estimatedEtaSeconds
                val maxToleranceSec = maxOf(300L, (gpsEtaSec * 0.65).toLong())
                val wildlyWrongFeed = abs(feedEtaSec - gpsEtaSec) > maxToleranceSec
                val nearStopButFeedHuge = approach.remainingMeters <= 1_400.0 && feedEtaSec > gpsEtaSec + 240L
                state.coveredVehicleIds.add(vid)
                if (wildlyWrongFeed || nearStopButFeedHuge) {
                    state.out.add(
                        arr.copy(
                            arrivalEpochSeconds = nowSec + gpsEtaSec,
                            isRealtime = true,
                            vehicleId = vid,
                            headsign = arr.headsign.takeUnless { it.startsWith("Linea ", true) }
                                ?: prefGeometry.dirTerminus
                                ?: arr.headsign,
                            sourceLabel = "GPS Live",
                        ),
                    )
                } else {
                    state.out.add(arr)
                }
                return true
            }
        } else {
            val knownBus = prefApproaches.prefLineVehicles.firstOrNull {
                GttIdentifiers.canonicalFleetId(it.vehicleId) == vid
            } ?: allLiveById[vid]
            if (knownBus != null) {
                when (
                    GttStopArrivalsMatching.classifyLinkedVehicleForStop(
                        bus = knownBus,
                        expectedLine = normPref,
                        stop = GttStopArrivalsMatching.servedDirectionOf(knownBus, prefApproaches.servedDirections, routePatterns)
                            ?.let { stop.copy(directionId = it) }
                            ?: prefGeometry.stopForPref,
                        patterns = routePatterns,
                        originPoint = prefGeometry.prefOriginPoint,
                        nowMillis = nowMillis,
                    )
                ) {
                    GttStopArrivalsMatching.LinkedVehicleVerdict.DEFINITELY_INVALID -> {
                        if (feedEtaSec <= 12L * 60L) {
                            return true
                        } else {
                            state.out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                            return true
                        }
                    }
                    GttStopArrivalsMatching.LinkedVehicleVerdict.DETACH_VEHICLE_ONLY -> {
                        val detached = arr.copy(vehicleId = null)
                        state.detachedValidArrivals.add(detached)
                        state.out.add(detached)
                        return true
                    }
                    GttStopArrivalsMatching.LinkedVehicleVerdict.VALID -> Unit
                }
            }
        }
        return false
    }

    private fun reconcileOtherLineArrival(
        arr: StopArrival,
        lineKey: String,
        vid: String?,
        feedEtaSec: Long,
        stop: TransitStop,
        nowMillis: Long,
        nowSec: Long,
        allLiveById: Map<String, BusVehicle>,
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
        state: ReconciliationState,
    ): Boolean {
        val otherCtx = otherLineContexts[lineKey]
        if (vid != null) {
            val otherApproach = otherCtx?.approachByVehId?.get(vid)
            if (otherCtx != null && otherApproach != null) {
                if (otherApproach.alreadyPassed) {
                    if (feedEtaSec <= 15L * 60L) {
                        return true
                    } else {
                        state.out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                        return true
                    }
                } else {
                    val gpsEtaSec = otherApproach.estimatedEtaSeconds
                    val maxToleranceSec = maxOf(300L, (gpsEtaSec * 0.65).toLong())
                    val wildlyWrongFeed = abs(feedEtaSec - gpsEtaSec) > maxToleranceSec
                    val nearStopButFeedHuge = otherApproach.remainingMeters <= 1_400.0 && feedEtaSec > gpsEtaSec + 240L
                    state.coveredVehicleIds.add(vid)
                    if (wildlyWrongFeed || nearStopButFeedHuge) {
                        state.out.add(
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
                        state.out.add(arr)
                    }
                    return true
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
                                return true
                            } else {
                                state.out.add(arr.copy(isRealtime = false, vehicleId = null, sourceLabel = "Orario"))
                                return true
                            }
                        }
                        GttStopArrivalsMatching.LinkedVehicleVerdict.DETACH_VEHICLE_ONLY -> {
                            val detached = arr.copy(vehicleId = null)
                            state.detachedValidArrivals.add(detached)
                            state.out.add(detached)
                            return true
                        }
                        GttStopArrivalsMatching.LinkedVehicleVerdict.VALID -> Unit
                    }
                }
            } else if (arr.isRealtime) {
                val otherBus = allLiveById[vid]
                if (otherBus != null) {
                    val distM = haversineMeters(
                        otherBus.latitude,
                        otherBus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    val bearing = otherBus.bearing
                    val toStop = initialBearingDeg(
                        otherBus.latitude,
                        otherBus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    val angleDiff = bearing?.let {
                        GttFleetGeometry.angleDiffDeg(it.toDouble(), toStop)
                    }
                    if (distM <= 260.0 && (angleDiff == null || angleDiff <= 80.0) && feedEtaSec > 8L * 60L) {
                        val fixedSec = ((distM / 4.8).toLong()).coerceIn(20L, 90L)
                        state.out.add(arr.copy(arrivalEpochSeconds = nowSec + fixedSec, sourceLabel = "GPS Live"))
                        return true
                    }
                    if (distM >= 450.0 && angleDiff != null && angleDiff >= 135.0 && feedEtaSec <= 120L) {
                        return true
                    }
                }
            }
        } else if (arr.isRealtime && otherCtx != null && otherCtx.approachingUpstream.isNotEmpty()) {
            val bestMatch = otherCtx.approachingUpstream
                .filter {
                    val cid = GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                    cid !in state.coveredVehicleIds
                }
                .minWithOrNull(closestTo(feedEtaSec))
            if (bestMatch != null && GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(feedEtaSec, bestMatch)) {
                val cid = GttIdentifiers.canonicalFleetId(bestMatch.bus.vehicleId).ifBlank { bestMatch.bus.vehicleId }
                state.coveredVehicleIds.add(cid)
                state.out.add(
                    arr.copy(
                        vehicleId = bestMatch.bus.vehicleId,
                        tripId = arr.tripId ?: bestMatch.bus.tripId,
                    ),
                )
                return true
            }
        }
        return false
    }

    private fun reconcileUnlinkedPreferredRealtimeArrival(
        arr: StopArrival,
        feedEtaSec: Long,
        approachingUpstream: List<GttFleetAnalyzer.BusStopApproach>,
        state: ReconciliationState,
    ): Boolean {
        val bestMatch = approachingUpstream
            .filter {
                val cid = GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
                cid !in state.coveredVehicleIds
            }
            .minWithOrNull(closestTo(feedEtaSec))
        if (bestMatch != null && GttStopArrivalsMatching.isPlausibleRealtimeEtaMatch(feedEtaSec, bestMatch)) {
            val cid = GttIdentifiers.canonicalFleetId(bestMatch.bus.vehicleId).ifBlank { bestMatch.bus.vehicleId }
            state.coveredVehicleIds.add(cid)
            state.out.add(arr.copy(vehicleId = bestMatch.bus.vehicleId, tripId = arr.tripId ?: bestMatch.bus.tripId))
            return true
        }
        return false
    }

    // Step 7: Always ensure EVERY approaching reliable live bus on preferredLine is represented
    fun ensurePreferredApproachingVehiclesCovered(
        stop: TransitStop,
        normPref: String,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        nowSec: Long,
        prefGeometry: PreferredLineGeometry,
        prefApproaches: PreferredLineApproaches,
        reliableLiveByLine: Map<String, List<BusVehicle>>,
        state: ReconciliationState,
    ) {
        val out = state.out
        val coveredVehicleIds = state.coveredVehicleIds
        val approachingUpstream = prefApproaches.approachingUpstream
        for (approach in approachingUpstream) {
            val cid = GttIdentifiers.canonicalFleetId(approach.bus.vehicleId).ifBlank { approach.bus.vehicleId }
            if (cid in coveredVehicleIds) continue
            val vehicleDirection = prefApproaches.directionByVehicleId[cid] ?: prefGeometry.resolvedPrefDir
            if (isWaitingAtOrigin(approach, stop.copy(directionId = vehicleDirection), routePatterns, nowMillis)) continue
            val vehicleTerminus = prefGeometry.dirTerminus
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
    }

    // Step 8: For OTHER lines with resolved route geometry, apply the EXACT SAME absorption & approaching-bus
    // live injection rules so switching active lines NEVER causes GPS icons or live arrivals to vanish.
    fun ensureOtherLinesApproachingVehiclesCovered(
        stop: TransitStop,
        rawArrivals: List<StopArrival>,
        nowMillis: Long,
        nowSec: Long,
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
        reliableLiveByLine: Map<String, List<BusVehicle>>,
        state: ReconciliationState,
    ) {
        val out = state.out
        val coveredVehicleIds = state.coveredVehicleIds
        val rawLinesPresent = rawArrivals.map { it.lineCode.trim().uppercase() }.toHashSet()
        for ((lineKey, otherCtx) in otherLineContexts) {
            val lineServedAtStop = lineKey in rawLinesPresent
            for (approach in otherCtx.approachingUpstream) {
                val cid = GttIdentifiers.canonicalFleetId(approach.bus.vehicleId).ifBlank { approach.bus.vehicleId }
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
    }
}
