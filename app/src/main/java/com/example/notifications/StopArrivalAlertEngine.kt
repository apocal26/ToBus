package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.data.model.ActiveLiveTrackState
import com.example.data.model.ArrivalScheduleCalculator
import com.example.data.model.BusVehicle
import com.example.data.model.LiveBusMatchResult
import com.example.data.model.RoutePattern
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.tr
import com.example.data.network.DiagCategory
import com.example.data.network.DiagSeverity
import com.example.data.network.GttRealtimeRepository
import com.example.data.network.ToBusDiagnosticsLog
import com.example.data.preferences.ToBusPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Dormant-first AlarmManager scheduler for scheduled bus arrival alerts.
 * - Zero background wakeups outside configured time windows.
 * - ~28s cadence while an active Live Update bus is approaching a stop.
 * - ~65s cadence while waiting inside an active window for a live GPS bus to enter lead time.
 */
object StopArrivalAlertScheduler {

    private const val TAG = "ArrivalAlertSched"
    private const val ALARM_REQUEST_CODE = 54_901
    private const val ACTIVE_LIVE_TICK_MS = 28_000L
    private const val ACTIVE_WINDOW_WAIT_TICK_MS = 65_000L
    private const val MIN_SCHEDULE_LEAD_MS = 2_000L

    fun syncSchedule(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val rules = prefs.currentStopArrivalAlertRules()
        val activeTracks = prefs.getActiveLiveTrackStates()
        val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)

        val hasActiveTracks = activeTracks.isNotEmpty()
        val hasOpenUncompletedWindow = rules.any { rule ->
            val win = ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis)
            win != null && win.windowKey !in completedKeys
        }

        val nextWakeMillis: Long? = when {
            hasActiveTracks -> nowMillis + ACTIVE_LIVE_TICK_MS
            hasOpenUncompletedWindow -> nowMillis + ACTIVE_WINDOW_WAIT_TICK_MS
            else -> ArrivalScheduleCalculator.findNextWindowStart(
                rules = rules,
                nowMillis = nowMillis,
                completedWindowKeys = completedKeys,
            )?.startEpochMillis?.coerceAtLeast(nowMillis + MIN_SCHEDULE_LEAD_MS)
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildTickPendingIntent(appContext)
        alarmManager.cancel(pi)

        if (nextWakeMillis == null) {
            return
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to schedule arrival alert alarm: ${err.message}")
        }
    }

    private fun buildTickPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, StopArrivalAlertReceiver::class.java).apply {
            action = StopArrivalAlertReceiver.ACTION_ARRIVAL_ALERT_TICK
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * Core evaluation engine for scheduled bus arrival Live Updates.
 * Strictly tracks LIVE GPS-verified vehicles along the real GTFS route polyline.
 */
object StopArrivalAlertEngine {

    private const val TAG = "ArrivalAlertEngine"
    private const val MISSING_GPS_GRACE_MS = 95_000L
    private const val NETWORK_TIMEOUT_MS = 10_000L
    private const val TRACK_POST_WINDOW_GRACE_MS = 20L * 60L * 1000L
    private val evalMutex = Mutex()

    data class ManualTestResult(
        val started: Boolean,
        val message: String,
    )

    suspend fun evaluateTick(context: Context) = withContext(Dispatchers.IO) {
        evalMutex.withLock {
            val appContext = context.applicationContext
            val nowMillis = System.currentTimeMillis()
            val prefs = ToBusPreferences.getInstance(appContext)
            val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
            val activeTracks = prefs.getActiveLiveTrackStates()
            val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)

            // Clean up any orphaned track states whose rule was deleted or disabled
            val candidateRuleIds = LinkedHashSet<String>()
            for ((ruleId, track) in activeTracks) {
                val rule = rulesById[ruleId]
                if (rule == null || (!track.isManualTest && !rule.enabled)) {
                    prefs.removeActiveLiveTrackState(ruleId)
                    StopArrivalLiveNotifier.cancelNotification(appContext, ruleId)
                } else {
                    candidateRuleIds.add(ruleId)
                }
            }
            for (rule in rulesById.values) {
                if (!rule.enabled) continue
                val activeWindow = ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis) ?: continue
                if (activeWindow.windowKey !in completedKeys) {
                    candidateRuleIds.add(rule.id)
                }
            }

            if (candidateRuleIds.isEmpty()) {
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                return@withLock
            }

            if (!StopArrivalLiveNotifier.hasNotificationPermission(appContext)) {
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                return@withLock
            }

            val candidateRules = candidateRuleIds.mapNotNull { rulesById[it] }
            val targetLines = candidateRules.map { it.lineCode.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
            val repo = GttRealtimeRepository.getInstance(appContext)
            val settings = prefs.currentSettings()

            val snapResult = withTimeoutOrNull(NETWORK_TIMEOUT_MS) {
                repo.fetchLiveVehicles(
                    includeSecondaryFeeds = false,
                    widgetFastMode = true,
                    focusLine = targetLines.firstOrNull(),
                    dataSourceMode = settings.dataSourceMode,
                    includeAlerts = false,
                )
            }
            val liveVehicles = snapResult?.getOrNull()?.allVehicles
                ?: repo.getLastCachedSnapshot()?.takeIf { nowMillis - it.fetchedAtMillis <= 75_000L }?.allVehicles
                ?: emptyList()

            val patternsByLine = loadRoutePatternsForLines(repo, targetLines, liveVehicles)

            for (rule in candidateRules) {
                processSingleRule(
                    appContext = appContext,
                    prefs = prefs,
                    rule = rule,
                    liveVehicles = liveVehicles,
                    routePatterns = patternsByLine[rule.lineCode.trim().uppercase()].orEmpty(),
                    completedKeys = completedKeys,
                    nowMillis = System.currentTimeMillis(),
                )
            }

            StopArrivalAlertScheduler.syncSchedule(appContext, System.currentTimeMillis())
        }
    }

    /**
     * Passive foreground refresh: keeps an already-active Live Update in lockstep with
     * the live map whenever the foreground app polls fresh GPS positions.
     */
    suspend fun refreshActiveFromForegroundSnapshot(
        context: Context,
        liveVehicles: List<BusVehicle>,
        nowMillis: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val activeTracks = prefs.getActiveLiveTrackStates()
        if (activeTracks.isEmpty()) return@withContext

        evalMutex.withLock {
            val latestTracks = prefs.getActiveLiveTrackStates()
            if (latestTracks.isEmpty()) return@withLock
            val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
            val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)
            val activeRules = latestTracks.keys.mapNotNull { rulesById[it] }
            if (activeRules.isEmpty()) return@withLock

            val repo = GttRealtimeRepository.getInstance(appContext)
            val lines = activeRules.map { it.lineCode.trim().uppercase() }.toSet()
            val patternsByLine = loadRoutePatternsForLines(repo, lines, liveVehicles)

            for (rule in activeRules) {
                processSingleRule(
                    appContext = appContext,
                    prefs = prefs,
                    rule = rule,
                    liveVehicles = liveVehicles,
                    routePatterns = patternsByLine[rule.lineCode.trim().uppercase()].orEmpty(),
                    completedKeys = completedKeys,
                    nowMillis = nowMillis,
                )
            }
            StopArrivalAlertScheduler.syncSchedule(appContext, System.currentTimeMillis())
        }
    }

    /**
     * Immediately starts a real Live Update tracking session on the nearest approaching
     * live GPS bus for [rule] so the user can test or trigger Live tracking on demand.
     */
    suspend fun startManualLiveTest(
        context: Context,
        rule: StopArrivalAlertRule,
    ): ManualTestResult = withContext(Dispatchers.IO) {
        evalMutex.withLock {
            val appContext = context.applicationContext
            if (!StopArrivalLiveNotifier.hasNotificationPermission(appContext)) {
                return@withLock ManualTestResult(
                    started = false,
                    message = tr(
                        "Attiva il permesso notifiche per avviare la Live Update",
                        "Enable notification permission to start the Live Update",
                    ),
                )
            }
            val nowMillis = System.currentTimeMillis()
            val prefs = ToBusPreferences.getInstance(appContext)
            val repo = GttRealtimeRepository.getInstance(appContext)
            val settings = prefs.currentSettings()
            val normLine = rule.lineCode.trim().uppercase()

            val snapResult = withTimeoutOrNull(NETWORK_TIMEOUT_MS) {
                repo.fetchLiveVehicles(
                    includeSecondaryFeeds = false,
                    widgetFastMode = true,
                    focusLine = normLine,
                    dataSourceMode = settings.dataSourceMode,
                    includeAlerts = false,
                )
            }
            val liveVehicles = snapResult?.getOrNull()?.allVehicles
                ?: repo.getLastCachedSnapshot()?.takeIf { nowMillis - it.fetchedAtMillis <= 75_000L }?.allVehicles
                ?: emptyList()
            val patterns = loadRoutePatternsForLines(repo, setOf(normLine), liveVehicles)[normLine].orEmpty()

            val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
                rule = rule,
                liveVehicles = liveVehicles,
                routePatterns = patterns,
                lockedVehicleId = null,
                nowMillis = nowMillis,
                maxLeadSecondsOverride = ArrivalScheduleCalculator.MANUAL_TEST_HORIZON_SECONDS,
            )

            when (match) {
                is LiveBusMatchResult.Approaching -> {
                    val approach = match.approach
                    val initMeters = approach.remainingMeters
                        .coerceAtLeast(ArrivalScheduleCalculator.MIN_REFERENCE_DISTANCE_METERS)
                    val initialProgress = if (match.isArrivingNow) {
                        ArrivalScheduleCalculator.PROGRESS_MAX
                    } else {
                        ArrivalScheduleCalculator.computeMonotonicProgressPermille(
                            initialRemainingMeters = initMeters,
                            currentRemainingMeters = approach.remainingMeters,
                            previousMaxPermille = 0,
                        )
                    }
                    val manualKey = "manual_${rule.id}_$nowMillis"
                    val state = ActiveLiveTrackState(
                        ruleId = rule.id,
                        windowInstanceKey = manualKey,
                        lockedVehicleId = approach.bus.vehicleId,
                        vehicleLabel = approach.bus.label,
                        initialRemainingMeters = initMeters,
                        maxProgressPermille = initialProgress,
                        hasAlertedOnce = true,
                        lastSeenAtMillis = nowMillis,
                        lastRemainingMeters = approach.remainingMeters.coerceAtLeast(0.0),
                        lastEtaSeconds = approach.estimatedEtaSeconds,
                        lastIntermediateStops = approach.intermediateStops,
                        isManualTest = true,
                        windowEndEpochMillis = nowMillis + ArrivalScheduleCalculator.MANUAL_TEST_HORIZON_SECONDS * 1000L,
                    )
                    prefs.upsertActiveLiveTrackState(state)
                    StopArrivalLiveNotifier.postTrackingLiveUpdate(
                        context = appContext,
                        rule = rule,
                        trackState = state,
                        isArrivingNow = match.isArrivingNow,
                        isTrafficPaused = approach.isTrafficPaused,
                        alertSoundNow = true,
                        nowMillis = nowMillis,
                    )
                    StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                    val etaMin = ((approach.estimatedEtaSeconds + 29L) / 60L).toInt().coerceAtLeast(1)
                    ManualTestResult(
                        started = true,
                        message = tr(
                            "Live Update avviata · Mezzo #${approach.bus.label} tra $etaMin min",
                            "Live Update started · Bus #${approach.bus.label} in $etaMin min",
                        ),
                    )
                }
                else -> ManualTestResult(
                    started = false,
                    message = tr(
                        "Nessun bus della linea ${rule.lineCode} con GPS Live in avvicinamento ora",
                        "No live GPS bus on line ${rule.lineCode} approaching right now",
                    ),
                )
            }
        }
    }

    fun stopRuleTracking(
        context: Context,
        ruleId: String,
        markWindowCompleted: Boolean,
    ) {
        val appContext = context.applicationContext
        val nowMillis = System.currentTimeMillis()
        val prefs = ToBusPreferences.getInstance(appContext)
        val existing = prefs.getActiveLiveTrackState(ruleId)
        if (markWindowCompleted && existing != null && !existing.isManualTest && existing.windowInstanceKey.isNotBlank()) {
            prefs.markArrivalWindowCompleted(existing.windowInstanceKey, nowMillis)
        }
        prefs.removeActiveLiveTrackState(ruleId)
        StopArrivalLiveNotifier.cancelNotification(appContext, ruleId)
        StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
    }

    private fun processSingleRule(
        appContext: Context,
        prefs: ToBusPreferences,
        rule: StopArrivalAlertRule,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        completedKeys: Set<String>,
        nowMillis: Long,
    ) {
        val existingTrack = prefs.getActiveLiveTrackState(rule.id)

        // Case A: Already tracking a locked live GPS bus
        if (existingTrack != null) {
            if (nowMillis > existingTrack.windowEndEpochMillis + TRACK_POST_WINDOW_GRACE_MS) {
                finishTrackingSilently(appContext, prefs, existingTrack, nowMillis)
                return
            }
            val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
                rule = rule,
                liveVehicles = liveVehicles,
                routePatterns = routePatterns,
                lockedVehicleId = existingTrack.lockedVehicleId,
                nowMillis = nowMillis,
            )
            when (match) {
                is LiveBusMatchResult.ArrivedOrPassed -> {
                    completeArrivalAndCloseWindow(appContext, prefs, rule, existingTrack, match.vehicleLabel, nowMillis)
                }
                is LiveBusMatchResult.Approaching -> {
                    val approach = match.approach
                    if (match.isArrivingNow) {
                        completeArrivalAndCloseWindow(
                            appContext = appContext,
                            prefs = prefs,
                            rule = rule,
                            track = existingTrack,
                            vehicleLabel = approach.bus.label,
                            nowMillis = nowMillis,
                        )
                    } else {
                        val nextProgress = ArrivalScheduleCalculator.computeMonotonicProgressPermille(
                            initialRemainingMeters = existingTrack.initialRemainingMeters,
                            currentRemainingMeters = approach.remainingMeters,
                            previousMaxPermille = existingTrack.maxProgressPermille,
                        )
                        val updated = existingTrack.copy(
                            vehicleLabel = approach.bus.label,
                            maxProgressPermille = nextProgress,
                            lastSeenAtMillis = nowMillis,
                            lastRemainingMeters = approach.remainingMeters.coerceAtLeast(0.0),
                            lastEtaSeconds = approach.estimatedEtaSeconds,
                            lastIntermediateStops = approach.intermediateStops,
                        )
                        prefs.upsertActiveLiveTrackState(updated)
                        StopArrivalLiveNotifier.postTrackingLiveUpdate(
                            context = appContext,
                            rule = rule,
                            trackState = updated,
                            isArrivingNow = false,
                            isTrafficPaused = approach.isTrafficPaused,
                            alertSoundNow = false,
                            nowMillis = nowMillis,
                        )
                    }
                }
                LiveBusMatchResult.NoLiveBusFound -> {
                    // Grace period against brief single-tick GPS dropouts before closing cleanly
                    val missingForMs = nowMillis - existingTrack.lastSeenAtMillis
                    if (missingForMs >= MISSING_GPS_GRACE_MS) {
                        if (existingTrack.lastRemainingMeters <= 220.0) {
                            completeArrivalAndCloseWindow(
                                appContext = appContext,
                                prefs = prefs,
                                rule = rule,
                                track = existingTrack,
                                vehicleLabel = existingTrack.vehicleLabel,
                                nowMillis = nowMillis,
                            )
                        } else {
                            finishTrackingSilently(appContext, prefs, existingTrack, nowMillis)
                        }
                    }
                }
            }
            return
        }

        // Case B: Waiting inside an active, uncompleted scheduled window for a live GPS bus
        val activeWindow = ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis) ?: return
        if (activeWindow.windowKey in completedKeys) return

        val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            lockedVehicleId = null,
            nowMillis = nowMillis,
        )

        if (match is LiveBusMatchResult.Approaching) {
            val approach = match.approach
            if (match.isArrivingNow) {
                prefs.markArrivalWindowCompleted(activeWindow.windowKey, nowMillis)
                StopArrivalLiveNotifier.postArrivedNotification(appContext, rule, approach.bus.label)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.POLL,
                    message = "Avviso arrivo L.${rule.lineCode} @ ${rule.stopName}: in arrivo ora (#${approach.bus.label})",
                    detail = "finestra chiusa subito (d=${approach.remainingMeters.toInt()}m)",
                    severity = DiagSeverity.OK,
                )
                return
            }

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
            )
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
            ToBusDiagnosticsLog.record(
                category = DiagCategory.POLL,
                message = "Live Update avviata L.${rule.lineCode} @ ${rule.stopName} (#${approach.bus.label})",
                detail = "eta=${approach.estimatedEtaSeconds}s dist=${approach.remainingMeters.toInt()}m stops=${approach.intermediateStops}",
                severity = DiagSeverity.OK,
            )
        }
    }

    private fun completeArrivalAndCloseWindow(
        appContext: Context,
        prefs: ToBusPreferences,
        rule: StopArrivalAlertRule,
        track: ActiveLiveTrackState,
        vehicleLabel: String,
        nowMillis: Long,
    ) {
        if (!track.isManualTest && track.windowInstanceKey.isNotBlank()) {
            prefs.markArrivalWindowCompleted(track.windowInstanceKey, nowMillis)
        }
        prefs.removeActiveLiveTrackState(rule.id)
        StopArrivalLiveNotifier.postArrivedNotification(appContext, rule, vehicleLabel)
        ToBusDiagnosticsLog.record(
            category = DiagCategory.POLL,
            message = "Arrivo completato L.${rule.lineCode} @ ${rule.stopName} (#$vehicleLabel)",
            detail = "finestra chiusa (${track.windowInstanceKey})",
            severity = DiagSeverity.OK,
        )
    }

    private fun finishTrackingSilently(
        appContext: Context,
        prefs: ToBusPreferences,
        track: ActiveLiveTrackState,
        nowMillis: Long,
    ) {
        if (!track.isManualTest && track.windowInstanceKey.isNotBlank()) {
            prefs.markArrivalWindowCompleted(track.windowInstanceKey, nowMillis)
        }
        prefs.removeActiveLiveTrackState(track.ruleId)
        StopArrivalLiveNotifier.cancelNotification(appContext, track.ruleId)
    }

    private suspend fun loadRoutePatternsForLines(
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
            runCatching { repo.getFastRoutePatternsBatch(lines, activeTripsByLine) }.getOrDefault(emptyMap())
        }.orEmpty().toMutableMap()

        for (code in lines) {
            if (batch[code].isNullOrEmpty()) {
                val fetched = withTimeoutOrNull(2_500L) {
                    runCatching { repo.fetchRoutePatterns(code) }.getOrDefault(emptyList())
                }.orEmpty()
                if (fetched.isNotEmpty()) batch[code] = fetched
            }
        }
        return batch
    }
}
