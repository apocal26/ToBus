package com.tobus.notifications

import com.tobus.data.preferences.clearOneShotEmptySince
import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.forgetVehicleLostByAlert
import com.tobus.data.preferences.getCompletedScheduledEpochsForWindow
import com.tobus.data.preferences.getCompletedVehiclesForWindow
import com.tobus.data.preferences.getOneShotEmptySinceMillis
import com.tobus.data.preferences.markArrivalWindowCompleted
import com.tobus.data.preferences.markWindowVehicleCompleted
import com.tobus.data.preferences.removeActiveLiveTrackState
import com.tobus.data.preferences.setOneShotEmptySinceMillis
import com.tobus.data.preferences.upsertActiveLiveTrackState
import com.tobus.data.preferences.vehicleLostByAlert
import android.content.Context
import com.tobus.core.runSuspendCatching
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.LiveBusMatchResult
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

private const val ARRIVAL_BOARD_POLL_INTERVAL_MS = 22_000L
private const val PRE_DEPARTURE_OVERDUE_GRACE_SEC = 180L

internal suspend fun StopArrivalAlertEngine.tryAcquireNewAlertTrack(
    appContext: Context,
    repo: GttRealtimeRepository,
    prefs: ToBusPreferences,
    rule: StopArrivalAlertRule,
    liveVehicles: List<BusVehicle>,
    routePatterns: List<RoutePattern>,
    completedKeys: Set<String>,
    stopShort: String,
    triggerTag: String,
    allowArrivalBoardHttp: Boolean,
    nowMillis: Long,
    revocationGen: Long = currentRuleRevocationGen(rule.id),
) {
    if (isRuleRevokedSince(rule.id, revocationGen)) return
    // Case B: Waiting inside an active, uncompleted scheduled or one-shot window for a live GPS bus
    val activeWindow = ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis) ?: return
    if (activeWindow.windowKey in completedKeys) return
    val excludedVehicles = prefs.getCompletedVehiclesForWindow(activeWindow.windowKey, nowMillis)
    val excludedEpochs = prefs.getCompletedScheduledEpochsForWindow(activeWindow.windowKey, nowMillis)

    val originMetrics = if (rule.isOneShot || allowArrivalBoardHttp) {
        ArrivalScheduleCalculator.estimateOriginToStopMetrics(
            stop = rule.toTransitStop(),
            routePatterns = routePatterns,
        )
    } else {
        null
    }
    val minInitialEtaSec = if (rule.isOneShot) {
        ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(
            leadMinutes = rule.leadMinutes,
            originMetrics = originMetrics,
        )
    } else {
        0L
    }

    fun search(vehicles: List<BusVehicle>, minEtaSec: Long) = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
        rule = rule,
        liveVehicles = vehicles,
        routePatterns = routePatterns,
        lockedVehicleId = null,
        nowMillis = nowMillis,
        excludedVehicleIds = excludedVehicles,
        minInitialEtaSeconds = minEtaSec,
    )

    // The vehicle followed until its signal went missing comes first, and however close it is: the user already had the
    // notice they asked for. The minimum would refuse it and wait for the next one, with this one arriving unannounced
    val lostVehicleId = prefs.vehicleLostByAlert(rule.id, nowMillis)
    val match = lostVehicleId
        ?.let { id -> search(liveVehicles.filter { it.vehicleId.equals(id, ignoreCase = true) }, minEtaSec = 0L) }
        ?.takeIf { it is LiveBusMatchResult.Approaching }
        ?: search(liveVehicles, minInitialEtaSec)

    if (match is LiveBusMatchResult.Approaching) {
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        val approach = match.approach
        if (match.isArrivingNow && !rule.isOneShot) {
            prefs.markWindowVehicleCompleted(
                activeWindow.windowKey,
                approach.bus.vehicleId,
                approach.bus.label,
                nowMillis = nowMillis,
            )
            if (!rule.notifyAllBusesInWindow) {
                prefs.markArrivalWindowCompleted(activeWindow.windowKey, nowMillis)
            }
            StopArrivalLiveNotifier.postArrivedNotification(appContext, rule, approach.bus.label)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "LIVE ARRIVED(immediate) L.${rule.lineCode} #${approach.bus.label} @ $stopShort",
                detail = "trig=$triggerTag dist=${approach.remainingMeters.toInt()}m allBuses=${rule.notifyAllBusesInWindow}",
                severity = DiagSeverity.OK,
            )
            return
        }

        if (rule.isOneShot) {
            prefs.clearOneShotEmptySince(rule.id)
        }
        prefs.forgetVehicleLostByAlert(rule.id)
        val initMeters = approach.remainingMeters
            .coerceAtLeast(ArrivalScheduleCalculator.MIN_REFERENCE_DISTANCE_METERS)
        val initProgress = ArrivalScheduleCalculator.computeMonotonicProgressPermille(
            initialRemainingMeters = initMeters,
            currentRemainingMeters = approach.remainingMeters,
            previousMaxPermille = 0,
        )
        val newTrack = ActiveLiveTrackState(
            ruleId = rule.id,
            windowInstanceKey = activeWindow.windowKey,
            lockedVehicleId = approach.bus.vehicleId,
            vehicleLabel = approach.bus.label,
            initialRemainingMeters = initMeters,
            maxProgressPermille = initProgress,
            hasAlertedOnce = true,
            lastSeenAtMillis = nowMillis,
            lastRemainingMeters = approach.remainingMeters.coerceAtLeast(0.0),
            lastEtaSeconds = approach.estimatedEtaSeconds,
            lastIntermediateStops = approach.intermediateStops,
            isManualTest = false,
            windowEndEpochMillis = activeWindow.endEpochMillis,
            lastBusTimestampSeconds = approach.bus.timestampSeconds,
        )
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        prefs.upsertActiveLiveTrackState(newTrack)
        StopArrivalLiveNotifier.postTrackingLiveUpdate(
            context = appContext,
            rule = rule,
            trackState = newTrack,
            isArrivingNow = false,
            isTrafficPaused = approach.isTrafficPaused,
            alertSoundNow = true,
            nowMillis = nowMillis,
        )
        val gpsAgeSec = ((nowMillis / 1000L) - approach.bus.timestampSeconds).coerceAtLeast(0L)
        val spdTag = approach.bus.speedKmh?.let { "${it.roundToInt()}kmh" } ?: "-"
        val brgTag = approach.bus.bearing?.let { "${it.roundToInt()}°" } ?: "-"
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE START(${if (rule.isOneShot) "oneshot" else "sched"}) L.${rule.lineCode} #${approach.bus.label} @ $stopShort · ${approach.remainingMeters.toInt()}m · ${approach.intermediateStops} ferm · ${approach.estimatedEtaSeconds}s",
            detail = "trig=$triggerTag src=${approach.bus.sourceName} gpsAge=${gpsAgeSec}s dir=${approach.bus.directionId} brg=$brgTag spd=$spdTag stop=${approach.bus.stopId ?: "-"} next=${approach.bus.nextStopId ?: "-"} win=${activeWindow.windowKey} allBuses=${rule.notifyAllBusesInWindow} minEta=${minInitialEtaSec}s",
            severity = DiagSeverity.OK,
        )
        return
    }

    // Case B fallback: if stop is close to the origin capolinea (or a bus rests at terminus),
    // GPS-only tracking cannot start `leadMinutes` ahead because driving time is shorter than
    // lead time. Anchor onto Palina/MaTO dispatch ETA and promote onto GPS/MQTT upon departure.
    if (!allowArrivalBoardHttp) return
    val maxLeadSec = rule.leadMinutes.coerceIn(1, 45) * 60L +
        ArrivalScheduleCalculator.LEAD_TIME_GRACE_SECONDS
    val busAtOrigin = ArrivalScheduleCalculator.hasBusAtOriginTerminus(
        lineCode = rule.lineCode,
        originPoint = originMetrics?.originPoint,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        targetDirectionId = rule.directionId,
    )
    val nearOriginWithinLead = originMetrics != null &&
        originMetrics.distanceMeters <= ArrivalScheduleCalculator.NEAR_CAPOLINEA_DISTANCE_METERS &&
        originMetrics.travelSeconds <= maxLeadSec
    val reachableFromOrigin = originMetrics == null || originMetrics.travelSeconds <= maxLeadSec

    var preDepArrival: StopArrival? = null
    var fetchedArrivals: List<StopArrival>? = null
    if (nearOriginWithinLead || (busAtOrigin && reachableFromOrigin)) {
        fetchedArrivals = fetchStopArrivalsRateLimited(
            repo = repo,
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
        )
        preDepArrival = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = rule,
            arrivals = fetchedArrivals.orEmpty(),
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            excludedVehicleIds = excludedVehicles,
            excludedScheduledEpochs = excludedEpochs,
            minInitialEtaSeconds = minInitialEtaSec,
        )
    }

    if (preDepArrival != null) {
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        if (rule.isOneShot) {
            prefs.clearOneShotEmptySince(rule.id)
        }
        val nowSec = nowMillis / 1000L
        val etaSec = (preDepArrival.arrivalEpochSeconds - nowSec).coerceAtLeast(45L)
        val approxDistMeters = (originMetrics?.distanceMeters ?: ArrivalScheduleCalculator.MIN_REFERENCE_DISTANCE_METERS)
            .coerceAtLeast(0.0)
        val initMeters = approxDistMeters.coerceAtLeast(ArrivalScheduleCalculator.MIN_REFERENCE_DISTANCE_METERS)
        val initProg = ArrivalScheduleCalculator.computePreDepartureProgressPermille(
            previousMaxPermille = 0,
            etaSeconds = etaSec,
            leadMinutes = rule.leadMinutes,
        )
        val linkedVid = preDepArrival.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
        val newTrack = ActiveLiveTrackState(
            ruleId = rule.id,
            windowInstanceKey = activeWindow.windowKey,
            lockedVehicleId = "${ArrivalScheduleCalculator.PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX}${rule.lineCode}",
            vehicleLabel = linkedVid ?: ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL,
            initialRemainingMeters = initMeters,
            maxProgressPermille = initProg,
            hasAlertedOnce = true,
            lastSeenAtMillis = nowMillis,
            lastRemainingMeters = approxDistMeters,
            lastEtaSeconds = etaSec,
            lastIntermediateStops = originMetrics?.intermediateStops ?: 0,
            isManualTest = false,
            windowEndEpochMillis = activeWindow.endEpochMillis,
            lastBusTimestampSeconds = 0L,
            isPreDepartureCapolinea = true,
            scheduledArrivalEpochSeconds = preDepArrival.arrivalEpochSeconds,
        )
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        prefs.upsertActiveLiveTrackState(newTrack)
        StopArrivalLiveNotifier.postTrackingLiveUpdate(
            context = appContext,
            rule = rule,
            trackState = newTrack,
            isArrivingNow = false,
            isTrafficPaused = false,
            alertSoundNow = true,
            nowMillis = nowMillis,
        )
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE START(capolinea) L.${rule.lineCode} #${newTrack.vehicleLabel} @ $stopShort · eta=${etaSec}s · originDist=${approxDistMeters.toInt()}m",
            detail = "trig=$triggerTag src=${preDepArrival.sourceLabel} rt=${preDepArrival.isRealtime} win=${activeWindow.windowKey} oneShot=${rule.isOneShot}",
            severity = DiagSeverity.OK,
        )
        return
    }

    // Empty-line battery guard for one-shot alerts:
    // If citywide live telemetry is clearly online, this line has 0 active non-depot vehicles
    // across Turin for 15+ consecutive minutes, and the stop board shows no imminent realtime
    // arrival nor a scheduled run within the remaining window, stop & auto-delete to avoid draining battery.
    if (rule.isOneShot) {
        evaluateOneShotEmptyLineGuard(
            appContext = appContext,
            repo = repo,
            prefs = prefs,
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            cachedArrivals = fetchedArrivals,
            stopShort = stopShort,
            nowMillis = nowMillis,
        )
    }
}

internal suspend fun StopArrivalAlertEngine.evaluateOneShotEmptyLineGuard(
    appContext: Context,
    repo: GttRealtimeRepository,
    prefs: ToBusPreferences,
    rule: StopArrivalAlertRule,
    liveVehicles: List<BusVehicle>,
    routePatterns: List<RoutePattern>,
    cachedArrivals: List<StopArrival>?,
    stopShort: String,
    nowMillis: Long,
    scheduledRunSeconds: suspend () -> List<Long> = {
        repo.scheduledRunSeconds(rule.toTransitStop(), rule.lineCode, nowMillis)
    },
) {
    if (liveVehicles.size < ArrivalScheduleCalculator.ONE_SHOT_CITY_ONLINE_MIN_VEHICLES) {
        // Citywide feed unavailable/outage — never prematurely cancel user's alert
        return
    }
    val activeLineVehicles = liveVehicles.count { v ->
        (v.lineCode.equals(rule.lineCode, ignoreCase = true) ||
            v.rawRouteId.equals(rule.lineCode, ignoreCase = true)) &&
            !com.tobus.data.model.fleet.GttFleetAnalyzer.assess(v, routePatterns, nowMillis).isInDepot
    }
    if (activeLineVehicles > 0) {
        prefs.clearOneShotEmptySince(rule.id)
        return
    }
    val emptySince = prefs.getOneShotEmptySinceMillis(rule.id) ?: nowMillis.also {
        prefs.setOneShotEmptySinceMillis(rule.id, it)
    }
    val emptyForMs = (nowMillis - emptySince).coerceAtLeast(0L)
    if (emptyForMs < ArrivalScheduleCalculator.ONE_SHOT_EMPTY_LINE_TIMEOUT_MS) {
        return
    }

    val arrivals = cachedArrivals ?: fetchStopArrivalsRateLimited(
        repo = repo,
        rule = rule,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
    ).orEmpty()
    val nowSec = nowMillis / 1000L
    val endSec = (rule.oneShotEndEpochMillis / 1000L).coerceAtLeast(nowSec)
    val hasImminentRealtimeBoard = arrivals.any { arr ->
        arr.lineCode.equals(rule.lineCode, ignoreCase = true) &&
            arr.isRealtime &&
            arr.arrivalEpochSeconds in (nowSec + 60L)..endSec
    }
    if (hasImminentRealtimeBoard) {
        return
    }
    val lineWithoutLivePositions = repo.looksWithoutLivePositions(rule.lineCode)
    // The first run of the day has no vehicle out until it leaves: 15 minutes later the alert had deleted itself, with
    // the bus still due. The timetable only keeps the search going, and the count restarts from that run so a late bus
    // is not lost either. Not for lines that never send positions: there would be nothing to follow.
    val nextScheduledRunSec = if (lineWithoutLivePositions) {
        null
    } else {
        runSuspendCatching { scheduledRunSeconds() }.getOrDefault(emptyList())
            .filter { it in nowSec..endSec }
            .minOrNull()
    }
    if (nextScheduledRunSec != null) {
        prefs.setOneShotEmptySinceMillis(rule.id, nextScheduledRunSec * 1000L)
        return
    }

    prefs.deleteStopArrivalAlertRule(rule.id)
    lastArrivalBoardByRuleId.remove(rule.id)
    oppositeDirStrikeByRuleId.remove(rule.id)
    StopArrivalLiveNotifier.postOneShotAutoEndedNotification(
        context = appContext,
        rule = rule,
        reasonEmptyLine = true,
        lineWithoutLivePositions = lineWithoutLivePositions,
    )
    ToBusDiagnosticsLog.record(
        category = DiagCategory.ALERTS,
        message = "ONE-SHOT EMPTY_LINE_STOP L.${rule.lineCode} @ $stopShort",
        detail = "emptyFor=${emptyForMs / 1000}s cityFleet=${liveVehicles.size} rule=${rule.id}",
        severity = DiagSeverity.INFO,
    )
}

internal suspend fun StopArrivalAlertEngine.processPreDepartureCapolineaTrack(
    appContext: Context,
    repo: GttRealtimeRepository,
    prefs: ToBusPreferences,
    rule: StopArrivalAlertRule,
    existingTrack: ActiveLiveTrackState,
    liveVehicles: List<BusVehicle>,
    routePatterns: List<RoutePattern>,
    stopShort: String,
    triggerTag: String,
    allowArrivalBoardHttp: Boolean,
    nowMillis: Long,
    revocationGen: Long = currentRuleRevocationGen(rule.id),
) {
    if (isRuleRevokedSince(rule.id, revocationGen)) return
    val excludedVehicles = prefs.getCompletedVehiclesForWindow(existingTrack.windowInstanceKey, nowMillis)
    val excludedEpochs = prefs.getCompletedScheduledEpochsForWindow(existingTrack.windowInstanceKey, nowMillis)
    val maxPromoteLeadSec = maxOf(
        rule.leadMinutes.coerceIn(1, 45) * 60L + 180L,
        existingTrack.lastEtaSeconds + 240L,
    )
    val departMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
        rule = rule,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        lockedVehicleId = null,
        nowMillis = nowMillis,
        maxLeadSecondsOverride = maxPromoteLeadSec,
        excludedVehicleIds = excludedVehicles,
    )
    if (departMatch is LiveBusMatchResult.Approaching) {
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        val approach = departMatch.approach
        if (departMatch.isArrivingNow) {
            completeArrivalAndCloseWindow(
                appContext = appContext,
                prefs = prefs,
                rule = rule,
                track = existingTrack,
                vehicleLabel = approach.bus.label,
                reason = "capolinea_promoted_arriving(${approach.remainingMeters.toInt()}m)",
                triggerTag = triggerTag,
                nowMillis = nowMillis,
            )
            return
        }
        val initMeters = maxOf(
            existingTrack.initialRemainingMeters,
            approach.remainingMeters,
            ArrivalScheduleCalculator.MIN_REFERENCE_DISTANCE_METERS,
        )
        val nextProgress = ArrivalScheduleCalculator.computeMonotonicProgressPermille(
            initialRemainingMeters = initMeters,
            currentRemainingMeters = approach.remainingMeters,
            previousMaxPermille = existingTrack.maxProgressPermille,
        )
        val promotedEtaSec = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = approach.remainingMeters,
            intermediateStops = approach.intermediateStops,
            speedKmh = null,
            averageStopGapMeters = approach.averageStopGapMeters,
        )
        val promoted = existingTrack.copy(
            lockedVehicleId = approach.bus.vehicleId,
            vehicleLabel = approach.bus.label,
            initialRemainingMeters = initMeters,
            maxProgressPermille = nextProgress,
            hasAlertedOnce = true,
            lastSeenAtMillis = nowMillis,
            lastRemainingMeters = approach.remainingMeters.coerceAtLeast(0.0),
            lastEtaSeconds = promotedEtaSec,
            lastIntermediateStops = approach.intermediateStops,
            lastBusTimestampSeconds = approach.bus.timestampSeconds,
            isPreDepartureCapolinea = false,
            scheduledArrivalEpochSeconds = 0L,
        )
        if (isRuleRevokedSince(rule.id, revocationGen)) return
        prefs.upsertActiveLiveTrackState(promoted)
        StopArrivalLiveNotifier.postTrackingLiveUpdate(
            context = appContext,
            rule = rule,
            trackState = promoted,
            isArrivingNow = false,
            isTrafficPaused = approach.isTrafficPaused,
            alertSoundNow = false,
            nowMillis = nowMillis,
        )
        val gpsAgeSec = ((nowMillis / 1000L) - approach.bus.timestampSeconds).coerceAtLeast(0L)
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE PROMOTED(capolinea->GPS) L.${rule.lineCode} #${approach.bus.label} @ $stopShort · ${approach.remainingMeters.toInt()}m · ${promotedEtaSec}s",
            detail = "trig=$triggerTag src=${approach.bus.sourceName} gpsAge=${gpsAgeSec}s",
            severity = DiagSeverity.OK,
        )
        return
    }

    val nowSec = nowMillis / 1000L
    var targetEpoch = existingTrack.scheduledArrivalEpochSeconds
    var linkedLabel = existingTrack.vehicleLabel
    var boardGonePastSchedule = false

    val existingPhysicalLabel = existingTrack.vehicleLabel.trim()
        .takeIf { it.isNotEmpty() && !it.equals(ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL, ignoreCase = true) }
    val existingLinkedBus = if (existingPhysicalLabel != null) {
        liveVehicles.firstOrNull {
            it.vehicleId.equals(existingPhysicalLabel, ignoreCase = true) ||
                it.label.equals(existingPhysicalLabel, ignoreCase = true)
        }
    } else {
        null
    }
    if (existingLinkedBus != null &&
        !ArrivalScheduleCalculator.isPreDepartureLinkedVehicleValid(
            bus = existingLinkedBus,
            rule = rule,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
        )
    ) {
        val canRetryInWindow = !existingTrack.isManualTest && nowMillis < existingTrack.windowEndEpochMillis
        finishTrackingSilently(
            appContext = appContext,
            prefs = prefs,
            track = existingTrack,
            nowMillis = nowMillis,
            reason = "capolinea_vehicle_invalid(#${existingLinkedBus.label})",
            markWindowCompleted = !canRetryInWindow,
        )
        return
    }

    val preDepRefreshLeadSec = maxOf(
        rule.leadMinutes.coerceIn(1, 45) * 60L + ArrivalScheduleCalculator.LEAD_TIME_GRACE_SECONDS,
        existingTrack.lastEtaSeconds + 60L,
    )
    if (allowArrivalBoardHttp) {
        val arrivals = fetchStopArrivalsRateLimited(
            repo = repo,
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
        )
        if (arrivals != null) {
            val refreshed = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
                rule = rule,
                arrivals = arrivals,
                liveVehicles = liveVehicles,
                routePatterns = routePatterns,
                nowMillis = nowMillis,
                maxLeadSecondsOverride = preDepRefreshLeadSec,
                anchorEpochSeconds = targetEpoch.takeIf { it > 0L },
                anchorVehicleId = existingPhysicalLabel,
                excludedVehicleIds = excludedVehicles,
                excludedScheduledEpochs = excludedEpochs,
            )
            if (refreshed != null) {
                targetEpoch = refreshed.arrivalEpochSeconds
                val vid = refreshed.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
                if (vid != null) linkedLabel = vid
            } else if (arrivals.isNotEmpty() && targetEpoch > 0L && nowSec > targetEpoch + 90L) {
                boardGonePastSchedule = true
            }
        }
    }

    if (boardGonePastSchedule || (targetEpoch > 0L && nowSec > targetEpoch + PRE_DEPARTURE_OVERDUE_GRACE_SEC)) {
        val canRetryInWindow = !existingTrack.isManualTest && nowMillis < existingTrack.windowEndEpochMillis
        if (canRetryInWindow && existingTrack.windowInstanceKey.isNotBlank()) {
            prefs.markWindowVehicleCompleted(
                existingTrack.windowInstanceKey,
                existingTrack.vehicleLabel,
                linkedLabel,
                scheduledEpochSec = targetEpoch,
                nowMillis = nowMillis,
            )
        }
        finishTrackingSilently(
            appContext = appContext,
            prefs = prefs,
            track = existingTrack,
            nowMillis = nowMillis,
            reason = if (boardGonePastSchedule) "capolinea_trip_gone" else "capolinea_overdue_no_gps",
            markWindowCompleted = !canRetryInWindow,
        )
        return
    }

    val remainingEta = if (targetEpoch > 0L) {
        (targetEpoch - nowSec).coerceAtLeast(35L)
    } else {
        existingTrack.lastEtaSeconds.coerceAtLeast(35L)
    }
    val nextProgress = ArrivalScheduleCalculator.computePreDepartureProgressPermille(
        previousMaxPermille = existingTrack.maxProgressPermille,
        etaSeconds = remainingEta,
        leadMinutes = rule.leadMinutes,
    )
    val etaChangedMaterially = abs(remainingEta - existingTrack.lastEtaSeconds) >= 25L ||
        targetEpoch != existingTrack.scheduledArrivalEpochSeconds ||
        linkedLabel != existingTrack.vehicleLabel

    val updated = existingTrack.copy(
        vehicleLabel = linkedLabel,
        maxProgressPermille = nextProgress,
        lastSeenAtMillis = nowMillis,
        lastEtaSeconds = remainingEta,
        scheduledArrivalEpochSeconds = targetEpoch,
    )
    if (isRuleRevokedSince(rule.id, revocationGen)) return
    prefs.upsertActiveLiveTrackState(updated)
    StopArrivalLiveNotifier.postTrackingLiveUpdate(
        context = appContext,
        rule = rule,
        trackState = updated,
        isArrivingNow = false,
        isTrafficPaused = false,
        alertSoundNow = false,
        nowMillis = nowMillis,
    )
    if (etaChangedMaterially || triggerTag == "ALARM" || triggerTag == "SVC-POLL") {
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE WAIT(capolinea) L.${rule.lineCode} #$linkedLabel @ $stopShort · ${remainingEta}s · prog=${(nextProgress / 10.0).roundToInt()}%",
            detail = "trig=$triggerTag targetEpoch=$targetEpoch",
            severity = DiagSeverity.INFO,
        )
    }
}

internal suspend fun StopArrivalAlertEngine.fetchStopArrivalsRateLimited(
    repo: GttRealtimeRepository,
    rule: StopArrivalAlertRule,
    liveVehicles: List<BusVehicle>,
    routePatterns: List<RoutePattern>,
    nowMillis: Long,
): List<StopArrival>? {
    val prev = lastArrivalBoardByRuleId[rule.id]
    if (prev != null && (nowMillis - prev.first) < ARRIVAL_BOARD_POLL_INTERVAL_MS) {
        return prev.second
    }
    val fetched = withTimeoutOrNull(4_500L) {
        runSuspendCatching {
            repo.fetchStopArrivals(
                stop = rule.toTransitStop(),
                preferredLine = rule.lineCode,
                liveVehicles = liveVehicles,
                routePatterns = routePatterns,
            )
        }.getOrNull()
    } ?: return prev?.second
    lastArrivalBoardByRuleId[rule.id] = nowMillis to fetched
    return fetched
}

internal fun StopArrivalAlertEngine.completeArrivalAndCloseWindow(
    appContext: Context,
    prefs: ToBusPreferences,
    rule: StopArrivalAlertRule,
    track: ActiveLiveTrackState,
    vehicleLabel: String,
    reason: String,
    triggerTag: String,
    nowMillis: Long,
) {
    if (!track.isManualTest && track.windowInstanceKey.isNotBlank()) {
        prefs.markWindowVehicleCompleted(
            track.windowInstanceKey,
            track.lockedVehicleId,
            track.vehicleLabel,
            vehicleLabel,
            scheduledEpochSec = track.scheduledArrivalEpochSeconds,
            nowMillis = nowMillis,
        )
        if (!rule.notifyAllBusesInWindow || nowMillis >= track.windowEndEpochMillis) {
            prefs.markArrivalWindowCompleted(track.windowInstanceKey, nowMillis)
        }
    }
    prefs.removeActiveLiveTrackState(rule.id)
    lastArrivalBoardByRuleId.remove(rule.id)
    oppositeDirStrikeByRuleId.remove(rule.id)
    StopArrivalLiveNotifier.postArrivedNotification(appContext, rule, vehicleLabel)
    if (rule.isOneShot) {
        prefs.deleteStopArrivalAlertRule(rule.id)
    }
    val stopShort = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName }
    ToBusDiagnosticsLog.record(
        category = DiagCategory.ALERTS,
        message = "LIVE ARRIVED L.${rule.lineCode} #$vehicleLabel @ $stopShort",
        detail = "reason=$reason trig=$triggerTag win=${track.windowInstanceKey} allBuses=${rule.notifyAllBusesInWindow} oneShot=${rule.isOneShot}",
        severity = DiagSeverity.OK,
    )
}

internal fun StopArrivalAlertEngine.finishTrackingSilently(
    appContext: Context,
    prefs: ToBusPreferences,
    track: ActiveLiveTrackState,
    nowMillis: Long,
    reason: String,
    markWindowCompleted: Boolean = true,
) {
    if (markWindowCompleted && !track.isManualTest && track.windowInstanceKey.isNotBlank()) {
        prefs.markArrivalWindowCompleted(track.windowInstanceKey, nowMillis)
    }
    prefs.removeActiveLiveTrackState(track.ruleId)
    if (markWindowCompleted) {
        val matchingRule = prefs.currentStopArrivalAlertRules().firstOrNull { it.id == track.ruleId }
        if (matchingRule?.isOneShot == true) {
            prefs.deleteStopArrivalAlertRule(track.ruleId)
        }
    }
    lastArrivalBoardByRuleId.remove(track.ruleId)
    oppositeDirStrikeByRuleId.remove(track.ruleId)
    StopArrivalLiveNotifier.markRuleCancelled(track.ruleId)
    StopArrivalLiveNotifier.cancelNotification(appContext, track.ruleId)
    ToBusDiagnosticsLog.record(
        category = DiagCategory.ALERTS,
        message = "LIVE CLOSED #${track.vehicleLabel} ($reason)",
        detail = "win=${track.windowInstanceKey} markCompleted=$markWindowCompleted",
        severity = DiagSeverity.WARN,
    )
}

internal suspend fun StopArrivalAlertEngine.loadRoutePatternsForLines(
    repo: GttRealtimeRepository,
    lines: Set<String>,
    liveVehicles: List<BusVehicle>,
): Map<String, List<RoutePattern>> {
    if (lines.isEmpty()) return emptyMap()
    val activeTripsByLine = lines.associateWith { code ->
        liveVehicles.asSequence()
            .filter { it.lineCode.equals(code, ignoreCase = true) || it.rawRouteId.equals(code, ignoreCase = true) }
            .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .toSet()
    }
    val batch = withTimeoutOrNull(3_200L) {
        runSuspendCatching { repo.getFastRoutePatternsBatch(lines, activeTripsByLine) }.getOrDefault(emptyMap())
    }.orEmpty().toMutableMap()

    for (code in lines) {
        if (batch[code].isNullOrEmpty()) {
            val fetched = withTimeoutOrNull(2_500L) {
                runSuspendCatching { repo.fetchRoutePatterns(code) }.getOrDefault(emptyList())
            }.orEmpty()
            if (fetched.isNotEmpty()) batch[code] = fetched
        }
    }
    return batch
}
