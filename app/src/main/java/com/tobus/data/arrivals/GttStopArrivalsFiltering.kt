// Post-reconciliation filtering and deduplication of live and scheduled stop arrivals.
package com.tobus.data.arrivals

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.core.GttIdentifiers
import com.tobus.core.haversineMeters
import com.tobus.core.initialBearingDeg
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GTT_TIMETABLE_LABEL
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import kotlin.math.abs

internal object GttStopArrivalsFiltering {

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
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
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
            val cid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            if (cid in coveredVehicleIds) return@count false
            haversineMeters(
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
        val cid = GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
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
                val cid = GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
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
                    val dist = haversineMeters(
                        bus.latitude,
                        bus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    if (dist > maxReachableMeters) return@any false
                    if (dist <= 300.0) return@any true
                    val b = bus.bearing ?: return@any true
                    val toStop = initialBearingDeg(
                        bus.latitude,
                        bus.longitude,
                        stop.lat,
                        stop.lon,
                    )
                    GttFleetGeometry.angleDiffDeg(b.toDouble(), toStop) <= 130.0
                }
                if (!anyReachable) return@filter false
            } else if (otherBuses.isEmpty() && hasCityWideLiveFeed && feedEtaSec <= 15L * 60L) {
                // No vehicle of this line in the whole city: a phantom on a tracked line, but meaningless on a
                // line that never publishes positions (see LiveTrackedLines). Only GTT's own timetable for
                // today is trusted here; the arrival stays an estimate and is never shown as live.
                val isRunOfUntrackedLine = !arr.isRealtime &&
                    arr.sourceLabel == GTT_TIMETABLE_LABEL &&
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
                val cid = GttIdentifiers.canonicalFleetId(it.bus.vehicleId).ifBlank { it.bus.vehicleId }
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
        val arrTrip = GttIdentifiers.normalizeTripId(arr.tripId)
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
            val liveTrip = GttIdentifiers.normalizeTripId(live.tripId)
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
