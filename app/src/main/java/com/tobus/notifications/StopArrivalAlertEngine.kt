package com.tobus.notifications

import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.getActiveLiveTrackState
import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.data.preferences.getCompletedArrivalWindowKeys
import com.tobus.data.preferences.markArrivalWindowCompleted
import com.tobus.data.preferences.markWindowVehicleCompleted
import com.tobus.data.preferences.rememberVehicleLostByAlert
import com.tobus.data.preferences.removeActiveLiveTrackState
import com.tobus.data.preferences.upsertActiveLiveTrackState
import com.tobus.core.hasNotificationPermission

import android.content.Context
import android.util.Log
import com.tobus.core.runSuspendCatching
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.LiveBusMatchResult
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    private const val LOST_VEHICLE_MARGIN_MS = 10 * 60_000L
    private const val NEAR_STOP_MISSING_GPS_GRACE_MS = 35_000L
    private const val NEAR_STOP_MISSING_THRESHOLD_METERS = 380.0
    private const val NETWORK_TIMEOUT_MS = 10_000L
    private const val TRACK_POST_WINDOW_GRACE_MS = 20L * 60L * 1000L
    private const val FALLBACK_POLL_MS = 12_000L
    private const val FALLBACK_FINAL_APPROACH_MS = 8_000L
    private const val BASELINE_MAX_AGE_MS = 90_000L

    /** With the network up some vehicle of the feed is always more recent than this. */
    private const val OFFLINE_WHEN_NEWEST_OLDER_THAN_MS = 60_000L
    private const val SILENT_REFRESH_INTERVAL_MS = 5_000L
    private const val SIGNAL_LOST_LABEL_AFTER_MS = 60_000L
    private const val MIN_HTTP_TICK_DEDUP_MS = 7_500L

    private val evalMutex = Mutex()
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fallbackLoopJob: Job? = null
    internal val lastArrivalBoardByRuleId = ConcurrentHashMap<String, Pair<Long, List<StopArrival>>>()
    internal val oppositeDirStrikeByRuleId = ConcurrentHashMap<String, Pair<String, Int>>()
    private val lastSilentRefreshByRuleId = ConcurrentHashMap<String, Long>()
    internal val ruleRevocationGen = ConcurrentHashMap<String, AtomicLong>()

    internal fun currentRuleRevocationGen(ruleId: String): Long =
        ruleRevocationGen[ruleId]?.get() ?: 0L

    internal fun isRuleRevokedSince(ruleId: String, snapshotGen: Long): Boolean =
        currentRuleRevocationGen(ruleId) != snapshotGen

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

            if (!hasNotificationPermission(appContext)) {
                for (ruleId in activeTracks.keys) {
                    prefs.removeActiveLiveTrackState(ruleId)
                    StopArrivalLiveNotifier.cancelNotification(appContext, ruleId)
                }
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
            val revocationSnapshot = candidateRules.associate { it.id to currentRuleRevocationGen(it.id) }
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
                coroutineScope {
                    launch { StopNoticeStore.refreshIfOld(appContext, candidateRules.map { it.stopCode }) }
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
            }
            val fetchedBaseline = snapResult?.getOrNull()?.allVehicles
                ?: repo.getLastCachedSnapshot()?.takeIf { nowMillis - it.fetchedAtMillis <= BASELINE_MAX_AGE_MS }?.allVehicles
                ?: lastBaselineVehicles.takeIf { it.isNotEmpty() && (nowMillis - lastBaselineAtMillis) <= BASELINE_MAX_AGE_MS }
                ?: emptyList()

            if (snapResult?.getOrNull() != null && fetchedBaseline.isNotEmpty()) {
                lastBaselineVehicles = fetchedBaseline
                lastBaselineAtMillis = System.currentTimeMillis()
            }

            val extraLineMatoVehicles = if (!reuseFreshBaseline &&
                targetLines.size > 1 &&
                (settings.dataSourceMode == DataSourceMode.MATO_LIVE ||
                    snapResult?.getOrNull()?.healthyOfficialGtfsOnline != true)
            ) {
                coroutineScope {
                    targetLines.drop(1).map { extraLine ->
                        async {
                            withTimeoutOrNull(4_500L) {
                                runSuspendCatching {
                                    repo.fetchLiveVehiclesForSingleLine(extraLine)
                                }.getOrDefault(emptyList())
                            }.orEmpty()
                        }
                    }.flatMap { it.await() }
                }
            } else {
                emptyList()
            }

            val svcNow = System.currentTimeMillis()
            val svcMato = (extraMatoVehicles.ifEmpty {
                StopArrivalLiveTrackingService.currentServiceMatoVehicles(svcNow)
            } + extraLineMatoVehicles).distinctBy { "${it.lineCode}:${it.vehicleId}" }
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
                val revGen = revocationSnapshot[rule.id] ?: currentRuleRevocationGen(rule.id)
                if (isRuleRevokedSince(rule.id, revGen)) continue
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
                    revocationGen = revGen,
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
            val revocationSnapshot = activeRules.associate { it.id to currentRuleRevocationGen(it.id) }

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
                val revGen = revocationSnapshot[rule.id] ?: currentRuleRevocationGen(rule.id)
                if (isRuleRevokedSince(rule.id, revGen)) continue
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
                    revocationGen = revGen,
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
            val revocationSnapshot = activeRules.associate { it.id to currentRuleRevocationGen(it.id) }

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
                val revGen = revocationSnapshot[rule.id] ?: currentRuleRevocationGen(rule.id)
                if (isRuleRevokedSince(rule.id, revGen)) continue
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
                    revocationGen = revGen,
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
        ruleRevocationGen.computeIfAbsent(ruleId) { AtomicLong(0L) }.incrementAndGet()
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

    /**
     * A silent vehicle beyond [NEAR_STOP_MISSING_THRESHOLD_METERS] has usually not reached the stop yet: in 110-150 s
     * 60% of moving vehicles cover less than 500 m (GTT feed, 24/12/2026). So the alert goes on until its window ends,
     * instead of vanishing without a word; the same vehicle, or the next one, can still be followed.
     */
    internal fun canSearchAgainAfterGpsLoss(track: ActiveLiveTrackState, nowMillis: Long): Boolean =
        !track.isManualTest &&
            track.lastRemainingMeters > NEAR_STOP_MISSING_THRESHOLD_METERS &&
            nowMillis < track.windowEndEpochMillis

    /**
     * How long a followed vehicle may stay silent. Near the stop, silence ends with the "arriving" notice, so it must
     * come when the vehicle would have triggered it anyway: when its last live ETA drops to the arrival threshold.
     * A fixed 35 s was too early from 380 m (GTT feed, 24/12/2026: in 35-50 s 36% of moving vehicles cover 200 m, 14%
     * cover 300 m) and 96 of 121 gaps over 35 s ended within a minute.
     */
    internal fun missingGpsGraceMs(track: ActiveLiveTrackState): Long {
        if (track.lastRemainingMeters > NEAR_STOP_MISSING_THRESHOLD_METERS) return MISSING_GPS_GRACE_MS
        val secondsToArrivingNotice = track.lastEtaSeconds - ArrivalScheduleCalculator.ARRIVAL_THRESHOLD_SECONDS
        return (secondsToArrivingNotice * 1_000L).coerceIn(NEAR_STOP_MISSING_GPS_GRACE_MS, MISSING_GPS_GRACE_MS)
    }

    /** The same position read again, e.g. from the last snapshot while the phone is offline: it says nothing new. */
    internal fun isRepeatedPosition(track: ActiveLiveTrackState, timestampSeconds: Long, remainingMeters: Double): Boolean =
        track.lastBusTimestampSeconds > 0L &&
            timestampSeconds == track.lastBusTimestampSeconds &&
            abs(remainingMeters - track.lastRemainingMeters) <= 5.0

    /**
     * A silent vehicle looks stopped in traffic, because its last position never changes. One that really stands still
     * renews the time of its position every 28 s, 99% within 50 s (GTT feed of 25/12/2026, 15,340 readings).
     */
    private fun isTooOldForAStoppedBus(timestampSeconds: Long, nowMillis: Long): Boolean =
        nowMillis - timestampSeconds * 1_000L >= SIGNAL_LOST_LABEL_AFTER_MS

    /**
     * Seconds left while the vehicle is silent: the last live estimate minus the time gone by since.
     * Holding it still promised more time than there was. On the GTT feed of 24/12/2026, for vehicles that were moving
     * before a 45-75 s gap, the median error is about 50 s with a still countdown and 25 s with a running one.
     */
    internal fun etaWhileSilent(track: ActiveLiveTrackState, nowMillis: Long): Long =
        (track.lastEtaSeconds - (nowMillis - track.lastSeenAtMillis).coerceAtLeast(0L) / 1_000L)
            .coerceAtLeast(minOf(25L, track.lastEtaSeconds))

    /**
     * Lets the notification count down without a new position. The saved track is left alone on purpose: it keeps the
     * last real sighting, from which the silence and the next live estimate are measured.
     */
    private fun refreshSilentTrack(
        appContext: Context,
        rule: StopArrivalAlertRule,
        track: ActiveLiveTrackState,
        nowMillis: Long,
    ) {
        val lastRefresh = lastSilentRefreshByRuleId[rule.id]
        if (lastRefresh != null && nowMillis - lastRefresh in 0 until SILENT_REFRESH_INTERVAL_MS) return
        lastSilentRefreshByRuleId[rule.id] = nowMillis
        StopArrivalLiveNotifier.postTrackingLiveUpdate(
            context = appContext,
            rule = rule,
            trackState = track.copy(lastEtaSeconds = etaWhileSilent(track, nowMillis)),
            isArrivingNow = false,
            isTrafficPaused = false,
            alertSoundNow = false,
            nowMillis = nowMillis,
            isSignalLost = nowMillis - track.lastSeenAtMillis >= SIGNAL_LOST_LABEL_AFTER_MS,
        )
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
        revocationGen: Long = currentRuleRevocationGen(rule.id),
    ) {
        if (isRuleRevokedSince(rule.id, revocationGen)) return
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
                    revocationGen = revocationGen,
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
            if (isRuleRevokedSince(rule.id, revocationGen)) return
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
                    } else if (
                        (!approach.isTrafficPaused || isTooOldForAStoppedBus(approach.bus.timestampSeconds, nowMillis)) &&
                        isRepeatedPosition(existingTrack, approach.bus.timestampSeconds, approach.remainingMeters)
                    ) {
                        // Silent all the same: the feed keeps sending the last position of a silent vehicle, accepted
                        // until it is 4 minutes old. Near the stop that was too late, the bus had gone by the time of the notice.
                        val silentForMs = nowMillis - existingTrack.lastSeenAtMillis
                        if (existingTrack.lastRemainingMeters <= NEAR_STOP_MISSING_THRESHOLD_METERS &&
                            silentForMs >= missingGpsGraceMs(existingTrack)
                        ) {
                            completeArrivalAndCloseWindow(
                                appContext = appContext,
                                prefs = prefs,
                                rule = rule,
                                track = existingTrack,
                                vehicleLabel = existingTrack.vehicleLabel,
                                reason = "gps_silent_near_stop(${existingTrack.lastRemainingMeters.toInt()}m,silent=${silentForMs / 1000}s)",
                                triggerTag = triggerTag,
                                nowMillis = nowMillis,
                            )
                        } else {
                            refreshSilentTrack(appContext, rule, existingTrack, nowMillis)
                        }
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
                        if (isRuleRevokedSince(rule.id, revocationGen)) return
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

                    // When even the newest position of all is old the phone is offline, it is not this vehicle that went
                    // silent: wait longer. Asking for an empty list was not enough, because MaTO's last positions stay in
                    // memory for two minutes and more
                    val newestPositionMillis = (liveVehicles.maxOfOrNull { it.timestampSeconds } ?: 0L) * 1_000L
                    val offlineExtraMs = if (nowMillis - newestPositionMillis > OFFLINE_WHEN_NEWEST_OLDER_THAN_MS &&
                        existingTrack.lastRemainingMeters > NEAR_STOP_MISSING_THRESHOLD_METERS
                    ) {
                        BASELINE_MAX_AGE_MS
                    } else {
                        0L
                    }
                    val graceMs = missingGpsGraceMs(existingTrack) + offlineExtraMs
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
                            // Clear the stalled card, but keep the window open so the next tick can re-lock.
                            val canSearchAgain = canSearchAgainAfterGpsLoss(existingTrack, nowMillis)
                            finishTrackingSilently(
                                appContext = appContext,
                                prefs = prefs,
                                track = existingTrack,
                                nowMillis = nowMillis,
                                reason = "gps_lost(${existingTrack.lastRemainingMeters.toInt()}m,miss=${missingForMs / 1000}s)",
                                markWindowCompleted = !canSearchAgain,
                            )
                            if (canSearchAgain) {
                                prefs.rememberVehicleLostByAlert(
                                    ruleId = rule.id,
                                    vehicleId = existingTrack.lockedVehicleId,
                                    // When it was due, plus the delay it may have picked up
                                    validUntilMillis = nowMillis + existingTrack.lastEtaSeconds * 1_000L + LOST_VEHICLE_MARGIN_MS,
                                )
                            }
                        }
                    } else {
                        // Still in the feed with a newer position but not matched (terminus, detour): do not guess
                        if (rawMatch == null || rawMatch.timestampSeconds <= existingTrack.lastBusTimestampSeconds) {
                            if (isRuleRevokedSince(rule.id, revocationGen)) return
                            refreshSilentTrack(appContext, rule, existingTrack, nowMillis)
                        }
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


        tryAcquireNewAlertTrack(
            appContext = appContext,
            repo = repo,
            prefs = prefs,
            rule = rule,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            completedKeys = completedKeys,
            stopShort = stopShort,
            triggerTag = triggerTag,
            allowArrivalBoardHttp = allowArrivalBoardHttp,
            nowMillis = nowMillis,
            revocationGen = revocationGen,
        )
    }
}
