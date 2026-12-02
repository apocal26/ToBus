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
import com.example.data.model.StopArrival
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.data.network.DiagCategory
import com.example.data.network.DiagSeverity
import com.example.data.network.GttRealtimeRepository
import com.example.data.network.ToBusDiagnosticsLog
import com.example.data.preferences.ToBusPreferences
import com.example.util.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Dormant-first AlarmManager scheduler for scheduled bus arrival alerts.
 * - Zero background wakeups outside configured time windows.
 * - Uses `setExactAndAllowWhileIdle` when the user grants `SCHEDULE_EXACT_ALARM`, giving both
 *   exact window wakeups AND Android's official Foreground Service launch exemption so
 *   [StopArrivalLiveTrackingService] streams live 3-5s MaTO MQTT updates on the lock screen.
 */
object StopArrivalAlertScheduler {

    private const val TAG = "ArrivalAlertSched"
    private const val ALARM_REQUEST_CODE = 54_901
    private const val SERVICE_WATCHDOG_TICK_MS = 50_000L
    private const val FALLBACK_LIVE_TICK_MS = 18_000L
    private const val ACTIVE_WINDOW_WAIT_TICK_MS = 45_000L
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
            hasActiveTracks && StopArrivalLiveTrackingService.isServiceRunning ->
                nowMillis + SERVICE_WATCHDOG_TICK_MS
            hasActiveTracks ->
                nowMillis + FALLBACK_LIVE_TICK_MS
            hasOpenUncompletedWindow ->
                nowMillis + ACTIVE_WINDOW_WAIT_TICK_MS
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

        val canExact = StopArrivalLiveNotifier.canScheduleExactAlarms(appContext)
        runCatching {
            when {
                canExact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
                canExact ->
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
                else ->
                    alarmManager.set(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to schedule arrival alert alarm: ${err.message}")
            // Fallback to inexact alarm if exact alarm privilege was revoked mid-flight
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, nextWakeMillis, pi)
                }
            }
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
 * - Strictly tracks LIVE GPS-verified vehicles along the real GTFS route polyline.
 * - Fuses 2-5s real-time MaTO MQTT GPS coordinates on top of GTT/BusOne metadata.
 * - Enforces monotonic timestamp & anti-regression guards so stale/lagged feeds never move
 *   remaining distance or ETA backward.
 * - Deduplicates overlapping Alarm + Fallback HTTP ticks so feeds are never double-polled.
 */
object StopArrivalAlertEngine {

    private const val TAG = "ArrivalAlertEngine"
    private const val MISSING_GPS_GRACE_MS = 110_000L
    private const val NEAR_STOP_MISSING_GPS_GRACE_MS = 35_000L
    private const val NEAR_STOP_MISSING_THRESHOLD_METERS = 380.0
    private const val RECOVERABLE_GPS_LOST_MIN_REMAINING_METERS = 650.0
    private const val NETWORK_TIMEOUT_MS = 10_000L
    private const val TRACK_POST_WINDOW_GRACE_MS = 20L * 60L * 1000L
    private const val FALLBACK_POLL_MS = 12_000L
    private const val FALLBACK_FINAL_APPROACH_MS = 8_000L
    private const val BASELINE_MAX_AGE_MS = 90_000L
    private const val MIN_HTTP_TICK_DEDUP_MS = 7_500L
    private const val ARRIVAL_BOARD_POLL_INTERVAL_MS = 22_000L
    private const val PRE_DEPARTURE_OVERDUE_GRACE_SEC = 180L

    private val evalMutex = Mutex()
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fallbackLoopJob: Job? = null
    private val lastArrivalBoardByRuleId = ConcurrentHashMap<String, Pair<Long, List<StopArrival>>>()
    private val oppositeDirStrikeByRuleId = ConcurrentHashMap<String, Pair<String, Int>>()

    @Volatile
    private var lastBaselineVehicles: List<BusVehicle> = emptyList()

    @Volatile
    private var lastBaselineAtMillis: Long = 0L

    @Volatile
    private var lastHttpTickCompletedAtMillis: Long = 0L

    @Volatile
    private var lastHttpTickTrackIds: Set<String> = emptySet()

    suspend fun evaluateTick(
        context: Context,
        extraMatoVehicles: List<BusVehicle> = emptyList(),
        extraMatoRetained: List<BusVehicle> = emptyList(),
        triggerTag: String = "ALARM",
    ) = withContext(Dispatchers.IO) {
        evalMutex.withLock {
            val appContext = context.applicationContext
            val nowMillis = System.currentTimeMillis()
            val prefs = ToBusPreferences.getInstance(appContext)
            val activeTracks = prefs.getActiveLiveTrackStates()
            val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)
            val allRules = prefs.currentStopArrivalAlertRules()

            // Auto-clean expired one-shot rules that are not currently mid-track
            for (rule in allRules) {
                if (rule.isOneShot &&
                    ArrivalScheduleCalculator.isOneShotRuleExpired(rule, nowMillis) &&
                    rule.id !in activeTracks
                ) {
                    val key = ArrivalScheduleCalculator.buildOneShotWindowKey(rule.id, rule.oneShotStartEpochMillis)
                    val wasCompleted = key in completedKeys
                    prefs.deleteStopArrivalAlertRule(rule.id)
                    lastArrivalBoardByRuleId.remove(rule.id)
                    oppositeDirStrikeByRuleId.remove(rule.id)
                    if (rule.enabled && !wasCompleted) {
                        StopArrivalLiveNotifier.postOneShotAutoEndedNotification(
                            context = appContext,
                            rule = rule,
                            reasonEmptyLine = false,
                        )
                        val stopShort = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName }
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.ALERTS,
                            message = "ONE-SHOT EXPIRED L.${rule.lineCode} @ $stopShort",
                            detail = "rule=${rule.id} windowEnded",
                            severity = DiagSeverity.INFO,
                        )
                    }
                }
            }

            val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }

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
                syncActiveTrackingRunners(appContext, hasActiveTracks = false, forceFgsRetry = false)
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                return@withLock
            }

            if (!StopArrivalLiveNotifier.hasNotificationPermission(appContext)) {
                syncActiveTrackingRunners(appContext, hasActiveTracks = false, forceFgsRetry = false)
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                return@withLock
            }

            // Dedup back-to-back ALARM + FALLBACK-LOOP HTTP polls waking at the same instant
            if ((nowMillis - lastHttpTickCompletedAtMillis) < MIN_HTTP_TICK_DEDUP_MS &&
                activeTracks.isNotEmpty() &&
                candidateRuleIds == lastHttpTickTrackIds &&
                extraMatoVehicles.isEmpty()
            ) {
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
                return@withLock
            }

            val candidateRules = candidateRuleIds.mapNotNull { rulesById[it] }
            val targetLines = candidateRules.map { it.lineCode.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
            val repo = GttRealtimeRepository.getInstance(appContext)
            val settings = prefs.currentSettings()

            val reuseFreshBaseline = activeTracks.isNotEmpty() &&
                candidateRuleIds == lastHttpTickTrackIds &&
                (nowMillis - lastHttpTickCompletedAtMillis) < MIN_HTTP_TICK_DEDUP_MS &&
                lastBaselineVehicles.isNotEmpty() &&
                (nowMillis - lastBaselineAtMillis) <= BASELINE_MAX_AGE_MS

            val snapResult = if (reuseFreshBaseline) {
                null
            } else {
                withTimeoutOrNull(NETWORK_TIMEOUT_MS) {
                    repo.fetchLiveVehicles(
                        includeSecondaryFeeds = false,
                        widgetFastMode = true,
                        focusLine = targetLines.firstOrNull(),
                        dataSourceMode = settings.dataSourceMode,
                        includeAlerts = false,
                    )
                }
            }
            val fetchedBaseline = snapResult?.getOrNull()?.allVehicles
                ?: repo.getLastCachedSnapshot()?.takeIf { nowMillis - it.fetchedAtMillis <= BASELINE_MAX_AGE_MS }?.allVehicles
                ?: lastBaselineVehicles.takeIf { it.isNotEmpty() && (nowMillis - lastBaselineAtMillis) <= BASELINE_MAX_AGE_MS }
                ?: emptyList()

            if (snapResult?.getOrNull() != null && fetchedBaseline.isNotEmpty()) {
                lastBaselineVehicles = fetchedBaseline
                lastBaselineAtMillis = System.currentTimeMillis()
            }

            val svcNow = System.currentTimeMillis()
            val svcMato = extraMatoVehicles.ifEmpty {
                StopArrivalLiveTrackingService.currentServiceMatoVehicles(svcNow)
            }
            val svcRetained = extraMatoRetained.ifEmpty {
                StopArrivalLiveTrackingService.currentServiceMatoRetained(svcNow)
            }
            val mergedVehicles = repo.mergeLiveMatoIntoBaseline(
                matoVehicles = svcMato,
                baselineVehicles = fetchedBaseline,
                nowMillis = svcNow,
                matoRetainedCandidates = svcRetained,
            )

            val patternsByLine = loadRoutePatternsForLines(repo, targetLines, mergedVehicles)

            for (rule in candidateRules) {
                val normLine = rule.lineCode.trim().uppercase()
                processSingleRule(
                    appContext = appContext,
                    repo = repo,
                    prefs = prefs,
                    rule = rule,
                    liveVehicles = mergedVehicles,
                    routePatterns = patternsByLine[normLine].orEmpty(),
                    completedKeys = completedKeys,
                    triggerTag = triggerTag,
                    allowArrivalBoardHttp = true,
                    nowMillis = System.currentTimeMillis(),
                )
            }

            lastHttpTickCompletedAtMillis = System.currentTimeMillis()
            lastHttpTickTrackIds = candidateRuleIds.toSet()

            val stillHasActive = prefs.getActiveLiveTrackStates().isNotEmpty()
            syncActiveTrackingRunners(
                appContext = appContext,
                hasActiveTracks = stillHasActive,
                // Retry FGS only when woken by an Alarm (exact alarm exemption) or when exact alarm is permitted
                forceFgsRetry = triggerTag == "ALARM" && StopArrivalLiveNotifier.canScheduleExactAlarms(appContext),
            )
            StopArrivalAlertScheduler.syncSchedule(appContext, System.currentTimeMillis())
        }
    }

    /**
     * Zero-HTTP fast path driven directly by [StopArrivalLiveTrackingService]'s dedicated
     * MaTO MQTT WebSocket (every 3-5s), even on the lock screen.
     */
    suspend fun processLiveMatoPush(
        context: Context,
        matoVehicles: List<BusVehicle>,
        matoRetainedCandidates: List<BusVehicle> = emptyList(),
        triggerTag: String = "SVC-MQTT",
        nowMillis: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        if (matoVehicles.isEmpty() && matoRetainedCandidates.isEmpty()) return@withContext
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        if (prefs.getActiveLiveTrackStates().isEmpty()) return@withContext

        evalMutex.withLock {
            val latestTracks = prefs.getActiveLiveTrackStates()
            if (latestTracks.isEmpty()) return@withLock
            val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
            val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)
            val activeRules = latestTracks.keys.mapNotNull { rulesById[it] }
            if (activeRules.isEmpty()) return@withLock

            val repo = GttRealtimeRepository.getInstance(appContext)
            val baseline = when {
                lastBaselineVehicles.isNotEmpty() && (nowMillis - lastBaselineAtMillis) <= BASELINE_MAX_AGE_MS ->
                    lastBaselineVehicles
                else -> repo.getLastCachedSnapshot()
                    ?.takeIf { nowMillis - it.fetchedAtMillis <= BASELINE_MAX_AGE_MS }
                    ?.allVehicles
                    .orEmpty()
            }
            val merged = repo.mergeLiveMatoIntoBaseline(
                matoVehicles = matoVehicles,
                baselineVehicles = baseline,
                nowMillis = nowMillis,
                matoRetainedCandidates = matoRetainedCandidates,
            )

            val lines = activeRules.map { it.lineCode.trim().uppercase() }.toSet()
            val patternsByLine = loadRoutePatternsForLines(repo, lines, merged)

            for (rule in activeRules) {
                processSingleRule(
                    appContext = appContext,
                    repo = repo,
                    prefs = prefs,
                    rule = rule,
                    liveVehicles = merged,
                    routePatterns = patternsByLine[rule.lineCode.trim().uppercase()].orEmpty(),
                    completedKeys = completedKeys,
                    triggerTag = triggerTag,
                    allowArrivalBoardHttp = false,
                    nowMillis = nowMillis,
                )
            }
            val stillHasActive = prefs.getActiveLiveTrackStates().isNotEmpty()
            syncActiveTrackingRunners(appContext, hasActiveTracks = stillHasActive, forceFgsRetry = false)
            if (!stillHasActive) {
                StopArrivalAlertScheduler.syncSchedule(appContext, System.currentTimeMillis())
            }
        }
    }

    /**
     * Passive foreground refresh: keeps an already-active Live Update in tight real-time lockstep
     * with both the foreground poll AND foreground MaTO MQTT pushes while the app is open.
     * Foreground visibility grants FGS start permission cleanly even without `SCHEDULE_EXACT_ALARM`.
     */
    suspend fun refreshActiveFromForegroundSnapshot(
        context: Context,
        liveVehicles: List<BusVehicle>,
        triggerTag: String = "FG-SYNC",
        nowMillis: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        if (liveVehicles.isEmpty()) return@withContext
        lastBaselineVehicles = liveVehicles
        lastBaselineAtMillis = nowMillis

        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        if (prefs.getActiveLiveTrackStates().isEmpty()) return@withContext

        evalMutex.withLock {
            val latestTracks = prefs.getActiveLiveTrackStates()
            if (latestTracks.isEmpty()) return@withLock
            val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
            val completedKeys = prefs.getCompletedArrivalWindowKeys(nowMillis)
            val activeRules = latestTracks.keys.mapNotNull { rulesById[it] }
            if (activeRules.isEmpty()) return@withLock

            val repo = GttRealtimeRepository.getInstance(appContext)
            val svcMato = StopArrivalLiveTrackingService.currentServiceMatoVehicles(nowMillis)
            val svcRetained = StopArrivalLiveTrackingService.currentServiceMatoRetained(nowMillis)
            val merged = repo.mergeLiveMatoIntoBaseline(
                matoVehicles = svcMato,
                baselineVehicles = liveVehicles,
                nowMillis = nowMillis,
                matoRetainedCandidates = svcRetained,
            )
            val lines = activeRules.map { it.lineCode.trim().uppercase() }.toSet()
            val patternsByLine = loadRoutePatternsForLines(repo, lines, merged)

            for (rule in activeRules) {
                processSingleRule(
                    appContext = appContext,
                    repo = repo,
                    prefs = prefs,
                    rule = rule,
                    liveVehicles = merged,
                    routePatterns = patternsByLine[rule.lineCode.trim().uppercase()].orEmpty(),
                    completedKeys = completedKeys,
                    triggerTag = triggerTag,
                    allowArrivalBoardHttp = false,
                    nowMillis = nowMillis,
                )
            }
            if (triggerTag == "FG-POLL") {
                lastHttpTickCompletedAtMillis = System.currentTimeMillis()
                lastHttpTickTrackIds = activeRules.mapTo(HashSet()) { it.id }
            }
            val stillHasActive = prefs.getActiveLiveTrackStates().isNotEmpty()
            syncActiveTrackingRunners(appContext, hasActiveTracks = stillHasActive, forceFgsRetry = true)
            StopArrivalAlertScheduler.syncSchedule(appContext, System.currentTimeMillis())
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
        val rule = prefs.currentStopArrivalAlertRules().firstOrNull { it.id == ruleId }
        if (existing != null && !existing.isManualTest && existing.windowInstanceKey.isNotBlank()) {
            prefs.markWindowVehicleCompleted(
                existing.windowInstanceKey,
                existing.lockedVehicleId,
                existing.vehicleLabel,
                scheduledEpochSec = existing.scheduledArrivalEpochSeconds,
                nowMillis = nowMillis,
            )
            if (markWindowCompleted && rule?.notifyAllBusesInWindow != true) {
                prefs.markArrivalWindowCompleted(existing.windowInstanceKey, nowMillis)
            }
        }
        prefs.removeActiveLiveTrackState(ruleId)
        if (rule?.isOneShot == true) {
            prefs.deleteStopArrivalAlertRule(ruleId)
        }
        lastArrivalBoardByRuleId.remove(ruleId)
        oppositeDirStrikeByRuleId.remove(ruleId)
        StopArrivalLiveNotifier.markRuleCancelled(ruleId)
        StopArrivalLiveNotifier.cancelNotification(appContext, ruleId)
        if (existing != null) {
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "LIVE STOP #${existing.vehicleLabel} (rule=$ruleId)",
                detail = "markCompleted=$markWindowCompleted oneShot=${rule?.isOneShot == true} lastDist=${existing.lastRemainingMeters.toInt()}m",
                severity = DiagSeverity.INFO,
            )
        }
        val stillHasActive = prefs.getActiveLiveTrackStates().isNotEmpty()
        syncActiveTrackingRunners(appContext, hasActiveTracks = stillHasActive, forceFgsRetry = false)
        StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
    }

    private fun syncActiveTrackingRunners(
        appContext: Context,
        hasActiveTracks: Boolean,
        forceFgsRetry: Boolean,
    ) {
        if (!hasActiveTracks) {
            fallbackLoopJob?.cancel()
            fallbackLoopJob = null
            StopArrivalLiveTrackingService.stopIfRunning(appContext)
            return
        }
        val fgsStarted = StopArrivalLiveTrackingService.ensureRunning(appContext, forceRetry = forceFgsRetry)
        if (fgsStarted) {
            StopArrivalLiveTrackingService.syncForegroundRuleIfNeeded(appContext)
            fallbackLoopJob?.cancel()
            fallbackLoopJob = null
        } else {
            ensureActiveFallbackLoop(appContext)
        }
    }

    private fun ensureActiveFallbackLoop(appContext: Context) {
        if (fallbackLoopJob?.isActive == true) return
        fallbackLoopJob = engineScope.launch {
            while (isActive) {
                if (StopArrivalLiveTrackingService.isServiceRunning) return@launch
                val prefs = ToBusPreferences.getInstance(appContext)
                val tracks = prefs.getActiveLiveTrackStates()
                if (tracks.isEmpty()) return@launch
                val minMeters = tracks.values.minOfOrNull { it.lastRemainingMeters } ?: 999.0
                val delayMs = if (minMeters <= 450.0) FALLBACK_FINAL_APPROACH_MS else FALLBACK_POLL_MS
                delay(delayMs)
                if (!isActive || StopArrivalLiveTrackingService.isServiceRunning) return@launch
                if (prefs.getActiveLiveTrackStates().isEmpty()) return@launch
                try {
                    evaluateTick(appContext, triggerTag = "FALLBACK-LOOP")
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Fallback live tracking tick failed: ${e.message}")
                }
            }
        }
    }

    private suspend fun processSingleRule(
        appContext: Context,
        repo: GttRealtimeRepository,
        prefs: ToBusPreferences,
        rule: StopArrivalAlertRule,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        completedKeys: Set<String>,
        triggerTag: String,
        allowArrivalBoardHttp: Boolean,
        nowMillis: Long,
    ) {
        val existingTrack = prefs.getActiveLiveTrackState(rule.id)
        val stopShort = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName }

        // Case A: Already tracking (either pre-departure at capolinea OR locked onto live GPS bus)
        if (existingTrack != null) {
            if (nowMillis > existingTrack.windowEndEpochMillis + TRACK_POST_WINDOW_GRACE_MS) {
                finishTrackingSilently(appContext, prefs, existingTrack, nowMillis, "window_grace_expired")
                return
            }
            if (existingTrack.isPreDepartureCapolinea) {
                processPreDepartureCapolineaTrack(
                    appContext = appContext,
                    repo = repo,
                    prefs = prefs,
                    rule = rule,
                    existingTrack = existingTrack,
                    liveVehicles = liveVehicles,
                    routePatterns = routePatterns,
                    stopShort = stopShort,
                    triggerTag = triggerTag,
                    allowArrivalBoardHttp = allowArrivalBoardHttp,
                    nowMillis = nowMillis,
                )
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
                    completeArrivalAndCloseWindow(
                        appContext = appContext,
                        prefs = prefs,
                        rule = rule,
                        track = existingTrack,
                        vehicleLabel = match.vehicleLabel,
                        reason = "passed_stop",
                        triggerTag = triggerTag,
                        nowMillis = nowMillis,
                    )
                }
                is LiveBusMatchResult.Approaching -> {
                    oppositeDirStrikeByRuleId.remove(rule.id)
                    val approach = match.approach
                    if (match.isArrivingNow) {
                        completeArrivalAndCloseWindow(
                            appContext = appContext,
                            prefs = prefs,
                            rule = rule,
                            track = existingTrack,
                            vehicleLabel = approach.bus.label,
                            reason = "arriving_now(${approach.remainingMeters.toInt()}m,${approach.estimatedEtaSeconds}s)",
                            triggerTag = triggerTag,
                            nowMillis = nowMillis,
                        )
                    } else if (
                        !ArrivalScheduleCalculator.shouldAcceptLockedSample(
                            existing = existingTrack,
                            newBusTimestampSeconds = approach.bus.timestampSeconds,
                            newRemainingMeters = approach.remainingMeters,
                            nowMillis = nowMillis,
                        )
                    ) {
                        val gpsAgeSec = ((nowMillis / 1000L) - approach.bus.timestampSeconds).coerceAtLeast(0L)
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.ALERTS,
                            message = "LIVE SKIP_STALE L.${rule.lineCode} #${approach.bus.label} @ $stopShort · sample=${approach.remainingMeters.toInt()}m (kept ${existingTrack.lastRemainingMeters.toInt()}m)",
                            detail = "trig=$triggerTag src=${approach.bus.sourceName} gpsAge=${gpsAgeSec}s newTs=${approach.bus.timestampSeconds} prevTs=${existingTrack.lastBusTimestampSeconds}",
                            severity = DiagSeverity.INFO,
                        )
                    } else {
                        val elapsedMs = (nowMillis - existingTrack.lastSeenAtMillis).coerceAtLeast(0L)
                        val clampedMeters = if (elapsedMs < 35_000L) {
                            minOf(approach.remainingMeters.coerceAtLeast(0.0), existingTrack.lastRemainingMeters)
                        } else {
                            approach.remainingMeters.coerceAtLeast(0.0)
                        }
                        val distanceCovered = (existingTrack.lastRemainingMeters - clampedMeters).coerceAtLeast(0.0)
                        val effectiveEta = ArrivalScheduleCalculator.smoothLiveTrackingEtaSeconds(
                            previousEtaSeconds = existingTrack.lastEtaSeconds,
                            rawEtaSeconds = approach.estimatedEtaSeconds,
                            elapsedSeconds = elapsedMs / 1000L,
                            distanceCoveredMeters = distanceCovered,
                            remainingMeters = clampedMeters,
                            speedKmh = approach.bus.speedKmh,
                            isTrafficPaused = approach.isTrafficPaused,
                        )
                        val isDuplicateInstantTick = elapsedMs < 3_500L &&
                            approach.bus.timestampSeconds <= existingTrack.lastBusTimestampSeconds &&
                            distanceCovered < 5.0 &&
                            approach.intermediateStops == existingTrack.lastIntermediateStops
                        if (isDuplicateInstantTick) {
                            return
                        }
                        val nextProgress = ArrivalScheduleCalculator.computeMonotonicProgressPermille(
                            initialRemainingMeters = existingTrack.initialRemainingMeters,
                            currentRemainingMeters = clampedMeters,
                            previousMaxPermille = existingTrack.maxProgressPermille,
                        )
                        val updated = existingTrack.copy(
                            vehicleLabel = approach.bus.label,
                            maxProgressPermille = nextProgress,
                            lastSeenAtMillis = nowMillis,
                            lastRemainingMeters = clampedMeters,
                            lastEtaSeconds = effectiveEta,
                            lastIntermediateStops = approach.intermediateStops,
                            lastBusTimestampSeconds = maxOf(
                                existingTrack.lastBusTimestampSeconds,
                                approach.bus.timestampSeconds,
                            ),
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
                        val gpsAgeSec = ((nowMillis / 1000L) - approach.bus.timestampSeconds).coerceAtLeast(0L)
                        val progPct = (nextProgress / 10.0).roundToInt()
                        val spdTag = approach.bus.speedKmh?.let { "${it.roundToInt()}kmh" } ?: "-"
                        val brgTag = approach.bus.bearing?.let { "${it.roundToInt()}°" } ?: "-"
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.ALERTS,
                            message = "LIVE TICK L.${rule.lineCode} #${approach.bus.label} @ $stopShort · ${clampedMeters.toInt()}m · ${approach.intermediateStops} ferm · ${effectiveEta}s · prog=$progPct%",
                            detail = "trig=$triggerTag src=${approach.bus.sourceName} gpsAge=${gpsAgeSec}s spd=$spdTag brg=$brgTag ${StopArrivalLiveTrackingService.diagnosticStatusSummary()}",
                            severity = DiagSeverity.INFO,
                        )
                    }
                }
                LiveBusMatchResult.NoLiveBusFound -> {
                    val rawMatch = liveVehicles.firstOrNull {
                        (it.lineCode.equals(rule.lineCode, ignoreCase = true) ||
                            it.rawRouteId.equals(rule.lineCode, ignoreCase = true)) &&
                            (it.vehicleId.equals(existingTrack.lockedVehicleId, ignoreCase = true) ||
                                it.label.equals(existingTrack.lockedVehicleId, ignoreCase = true))
                    }
                    val missingForMs = nowMillis - existingTrack.lastSeenAtMillis
                    val oppositeReason = rawMatch?.let {
                        ArrivalScheduleCalculator.detectConfirmedOppositeDirectionLock(
                            rule = rule,
                            lockedBus = it,
                            routePatterns = routePatterns,
                            lastRemainingMeters = existingTrack.lastRemainingMeters,
                            nowMillis = nowMillis,
                        )
                    }
                    if (oppositeReason != null) {
                        val prevStrike = oppositeDirStrikeByRuleId[rule.id]
                        val nextCount = if (prevStrike != null &&
                            prevStrike.first.equals(existingTrack.lockedVehicleId, ignoreCase = true)
                        ) {
                            prevStrike.second + 1
                        } else {
                            1
                        }
                        oppositeDirStrikeByRuleId[rule.id] = existingTrack.lockedVehicleId to nextCount
                        if (nextCount >= 2 || missingForMs >= 6_000L) {
                            finishTrackingSilently(
                                appContext = appContext,
                                prefs = prefs,
                                track = existingTrack,
                                nowMillis = nowMillis,
                                reason = "opposite_direction($oppositeReason)",
                                markWindowCompleted = false,
                            )
                            return
                        }
                    } else {
                        oppositeDirStrikeByRuleId.remove(rule.id)
                    }

                    val graceMs = if (existingTrack.lastRemainingMeters <= NEAR_STOP_MISSING_THRESHOLD_METERS) {
                        NEAR_STOP_MISSING_GPS_GRACE_MS
                    } else {
                        MISSING_GPS_GRACE_MS
                    }
                    if (missingForMs >= graceMs) {
                        if (existingTrack.lastRemainingMeters <= NEAR_STOP_MISSING_THRESHOLD_METERS) {
                            completeArrivalAndCloseWindow(
                                appContext = appContext,
                                prefs = prefs,
                                rule = rule,
                                track = existingTrack,
                                vehicleLabel = existingTrack.vehicleLabel,
                                reason = "gps_gone_near_stop(${existingTrack.lastRemainingMeters.toInt()}m,miss=${missingForMs / 1000}s)",
                                triggerTag = triggerTag,
                                nowMillis = nowMillis,
                            )
                        } else {
                            // If a locked bus loses telemetry while still far from the stop (> 650m)
                            // and the scheduled window is still open, clear this stalled card cleanly
                            // WITHOUT marking the daily window done so the next tick can re-lock!
                            val canRetryInWindow = !existingTrack.isManualTest &&
                                existingTrack.lastRemainingMeters > RECOVERABLE_GPS_LOST_MIN_REMAINING_METERS &&
                                nowMillis < existingTrack.windowEndEpochMillis
                            finishTrackingSilently(
                                appContext = appContext,
                                prefs = prefs,
                                track = existingTrack,
                                nowMillis = nowMillis,
                                reason = "gps_lost(${existingTrack.lastRemainingMeters.toInt()}m,miss=${missingForMs / 1000}s)",
                                markWindowCompleted = !canRetryInWindow,
                            )
                        }
                    } else {
                        val poolInfo = if (rawMatch != null) {
                            val ageSec = rawMatch.gpsAgeSeconds(nowMillis) ?: -1L
                            val spdTag = rawMatch.speedKmh?.let { "${it.roundToInt()}kmh" } ?: "-"
                            val brgTag = rawMatch.bearing?.let { "${it.roundToInt()}°" } ?: "-"
                            "inPool=true(src=${rawMatch.sourceName},dir=${rawMatch.directionId},brg=$brgTag,spd=$spdTag,age=${ageSec}s)"
                        } else {
                            "inPool=false"
                        }
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.ALERTS,
                            message = "LIVE MISS L.${rule.lineCode} #${existingTrack.vehicleLabel} @ $stopShort (attesa ${missingForMs / 1000}s/${graceMs / 1000}s)",
                            detail = "trig=$triggerTag lastDist=${existingTrack.lastRemainingMeters.toInt()}m pool=${liveVehicles.size} $poolInfo",
                            severity = DiagSeverity.WARN,
                        )
                    }
                }
            }
            return
        }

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

        val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            lockedVehicleId = null,
            nowMillis = nowMillis,
            excludedVehicleIds = excludedVehicles,
            minInitialEtaSeconds = minInitialEtaSec,
        )

        if (match is LiveBusMatchResult.Approaching) {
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
        // arrival within the remaining window, stop & auto-delete to avoid draining battery.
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

    private suspend fun evaluateOneShotEmptyLineGuard(
        appContext: Context,
        repo: GttRealtimeRepository,
        prefs: ToBusPreferences,
        rule: StopArrivalAlertRule,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        cachedArrivals: List<StopArrival>?,
        stopShort: String,
        nowMillis: Long,
    ) {
        if (liveVehicles.size < ArrivalScheduleCalculator.ONE_SHOT_CITY_ONLINE_MIN_VEHICLES) {
            // Citywide feed unavailable/outage — never prematurely cancel user's alert
            return
        }
        val activeLineVehicles = liveVehicles.count { v ->
            (v.lineCode.equals(rule.lineCode, ignoreCase = true) ||
                v.rawRouteId.equals(rule.lineCode, ignoreCase = true)) &&
                !com.example.data.model.GttFleetAnalyzer.assess(v, routePatterns, nowMillis).isInDepot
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

        prefs.deleteStopArrivalAlertRule(rule.id)
        lastArrivalBoardByRuleId.remove(rule.id)
        oppositeDirStrikeByRuleId.remove(rule.id)
        StopArrivalLiveNotifier.postOneShotAutoEndedNotification(
            context = appContext,
            rule = rule,
            reasonEmptyLine = true,
        )
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "ONE-SHOT EMPTY_LINE_STOP L.${rule.lineCode} @ $stopShort",
            detail = "emptyFor=${emptyForMs / 1000}s cityFleet=${liveVehicles.size} rule=${rule.id}",
            severity = DiagSeverity.INFO,
        )
    }

    private suspend fun processPreDepartureCapolineaTrack(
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
    ) {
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

    private suspend fun fetchStopArrivalsRateLimited(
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

    private fun completeArrivalAndCloseWindow(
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

    private fun finishTrackingSilently(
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
}
