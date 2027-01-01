package com.tobus.notifications

import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.core.hasNotificationPermission

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tobus.R
import com.tobus.core.tr
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Short-lived, self-stopping foreground service (`dataSync`) that runs ONLY while a bus
 * is actively locked and approaching a stop in a Live Update notification.
 *
 * Key real-time & lock-screen guarantees:
 * 1. Holds a strictly bounded `PARTIAL_WAKE_LOCK` (max 25 min, released immediately on stop)
 *    so Android does NOT suspend the CPU on the lock screen during an active countdown.
 * 2. Maintains a dedicated lightweight [MatoMqttLiveClient] WebSocket subscribed to the
 *    tracked line so real 2-5s GPS coordinates stream directly to the Live Update notification
 *    even when the app is closed/backgrounded or the phone is locked.
 * 3. Runs an 18s (12s if MQTT idle) GTT/BusOne baseline refresh merging fresh MQTT coords on top
 *    so vehicles without MQTT still advance smoothly and `directionId`/`tripId` stay verified.
 * 4. Uses the exact same promoted Android 16/17 Live Update notification (zero duplicate cards)
 *    and detaches/stops itself immediately once the bus arrives, passes, or the user taps "Ferma".
 */
class StopArrivalLiveTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var liveMatoClient: MatoMqttLiveClient? = null
    private var currentMqttLine: String = ""
    private val lastMqttPushHandledAtMs = AtomicLong(0L)

    @Volatile
    private var foregroundRuleId: String? = null

    @Volatile
    private var foregroundNotificationId: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_SERVICE) {
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "LIVE SVC: stop richiesto",
                severity = DiagSeverity.INFO,
            )
            detachAndStop(preserveRemainingTracks = false)
            return START_NOT_STICKY
        }

        val prefs = ToBusPreferences.getInstance(applicationContext)
        val activeTracks = prefs.getActiveLiveTrackStates()
        val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
        val primaryEntry = activeTracks.values.firstNotNullOfOrNull { track ->
            rulesById[track.ruleId]?.let { rule -> rule to track }
        }

        if (primaryEntry == null || !hasNotificationPermission(applicationContext)) {
            val prevRuleId = foregroundRuleId
            val tempNotif = NotificationCompat.Builder(applicationContext, StopArrivalLiveNotifier.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tobus_alert)
                .setContentTitle(tr("Arrivi bus Live", "Live bus arrivals"))
                .setSilent(true)
                .build()
            StopArrivalLiveNotifier.ensureChannel(applicationContext)
            runCatching {
                startForegroundCompat(FALLBACK_TEMP_NOTIF_ID, tempNotif)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            if (!prevRuleId.isNullOrBlank()) {
                val arrived = StopArrivalLiveNotifier.consumeArrivedEntry(prevRuleId)
                if (arrived != null) {
                    StopArrivalLiveNotifier.postArrivedNotification(
                        context = applicationContext,
                        rule = arrived.rule,
                        vehicleLabel = arrived.vehicleLabel,
                        recordRecentMarker = false,
                    )
                } else {
                    StopArrivalLiveNotifier.cancelNotification(applicationContext, prevRuleId)
                }
            }
            StopArrivalLiveNotifier.flushPendingCancellations(applicationContext)
            foregroundRuleId = null
            foregroundNotificationId = 0
            activeForegroundRuleId = null
            cleanupResources()
            stopSelf()
            return START_NOT_STICKY
        }

        val (rule, track) = primaryEntry
        val prevFgRuleId = foregroundRuleId
        val notifId = StopArrivalLiveNotifier.notificationIdForRule(rule.id)
        val notif = StopArrivalLiveNotifier.buildTrackingLiveNotification(
            context = applicationContext,
            rule = rule,
            trackState = track,
            isArrivingNow = false,
            isTrafficPaused = false,
            alertSoundNow = false,
            nowMillis = System.currentTimeMillis(),
        )
        runCatching {
            startForegroundCompat(notifId, notif)
            foregroundRuleId = rule.id
            foregroundNotificationId = notifId
            activeForegroundRuleId = rule.id
            isServiceRunning = true
        }.onFailure { err ->
            bgStartBlockedUntilChange = true
            Log.w(TAG, "Unable to enter foreground for Live Update: ${err.message}")
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "LIVE SVC: startForeground fallito",
                detail = err.message ?: err.javaClass.simpleName,
                severity = DiagSeverity.WARN,
            )
            StopArrivalAlertScheduler.syncSchedule(applicationContext)
            cleanupResources()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!prevFgRuleId.isNullOrBlank() && prevFgRuleId != rule.id && !activeTracks.containsKey(prevFgRuleId)) {
            val arrived = StopArrivalLiveNotifier.consumeArrivedEntry(prevFgRuleId)
            if (arrived != null) {
                StopArrivalLiveNotifier.postArrivedNotification(
                    context = applicationContext,
                    rule = arrived.rule,
                    vehicleLabel = arrived.vehicleLabel,
                    recordRecentMarker = false,
                )
            } else {
                StopArrivalLiveNotifier.cancelNotification(applicationContext, prevFgRuleId)
            }
        }
        StopArrivalLiveNotifier.flushPendingCancellations(applicationContext)

        acquireBoundedWakeLock()
        ensureDedicatedMatoMqtt(rule.lineCode)
        ensurePollingLoop()

        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE SVC: attivo L.${rule.lineCode} #${track.vehicleLabel}",
            detail = "wake=${isWakeLockHeld} mqttLine=$currentMqttLine tracks=${activeTracks.size}",
            severity = DiagSeverity.OK,
        )
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        fgsTimeoutBackoffActive = true
        Log.w(TAG, "dataSync FGS timeout reached; detaching cleanly to AlarmManager")
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE SVC: timeout FGS dataSync, passo ad AlarmManager",
            severity = DiagSeverity.WARN,
        )
        val hasRemaining = ToBusPreferences.getInstance(applicationContext).getActiveLiveTrackStates().isNotEmpty()
        detachAndStop(preserveRemainingTracks = hasRemaining)
        StopArrivalAlertScheduler.syncSchedule(applicationContext)
    }

    override fun onDestroy() {
        cleanupResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notificationId: Int, notification: android.app.Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, notificationId, notification, fgsType)
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireBoundedWakeLock() {
        runCatching {
            val existing = wakeLock
            if (existing != null && existing.isHeld) {
                isWakeLockHeld = true
                return
            }
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKELOCK_TAG).apply {
                setReferenceCounted(false)
                acquire(MAX_WAKELOCK_MS)
            }
            wakeLock = wl
            isWakeLockHeld = wl.isHeld
        }.onFailure { err ->
            Log.w(TAG, "Unable to acquire partial WakeLock: ${err.message}")
            isWakeLockHeld = false
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
        wakeLock = null
        isWakeLockHeld = false
    }

    private fun ensureDedicatedMatoMqtt(lineCode: String) {
        val normLine = lineCode.trim().uppercase()
        if (normLine.isEmpty()) return
        val prefs = ToBusPreferences.getInstance(applicationContext)
        val mode = prefs.currentSettings().dataSourceMode
        if (!GttRealtimeRepository.shouldRunMatoStream(mode)) {
            stopDedicatedMatoMqtt()
            return
        }

        val existing = liveMatoClient
        if (existing != null) {
            if (currentMqttLine != normLine) {
                currentMqttLine = normLine
                existing.setFocusedLine(normLine)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.ALERTS,
                    message = "LIVE SVC MQTT: cambio linea → L.$normLine",
                    severity = DiagSeverity.INFO,
                )
            } else {
                existing.ensureHealthyConnection(System.currentTimeMillis())
            }
            activeMqttClientRef = existing
            return
        }

        val client = GttRealtimeRepository.getInstance(applicationContext).createDedicatedMatoMqttClient()
        liveMatoClient = client
        activeMqttClientRef = client
        currentMqttLine = normLine
        client.start(normLine) { onDedicatedMqttPush() }
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "LIVE SVC MQTT: avvio stream dedicato L.$normLine",
            severity = DiagSeverity.INFO,
        )
    }

    private fun stopDedicatedMatoMqtt() {
        runCatching { liveMatoClient?.destroy() }
        liveMatoClient = null
        activeMqttClientRef = null
        currentMqttLine = ""
    }

    private fun onDedicatedMqttPush() {
        val now = System.currentTimeMillis()
        val prev = lastMqttPushHandledAtMs.get()
        if (now - prev < MQTT_PUSH_MIN_INTERVAL_MS) return
        if (!lastMqttPushHandledAtMs.compareAndSet(prev, now)) return

        val client = liveMatoClient ?: return
        val freshMato = client.snapshotFreshVehicles(now)
        val retainedMato = client.snapshotRetainedCandidates(now)
        if (freshMato.isEmpty() && retainedMato.isEmpty()) return

        serviceScope.launch {
            try {
                StopArrivalAlertEngine.processLiveMatoPush(
                    context = applicationContext,
                    matoVehicles = freshMato,
                    matoRetainedCandidates = retainedMato,
                    triggerTag = "SVC-MQTT",
                    nowMillis = System.currentTimeMillis(),
                )
                if (ToBusPreferences.getInstance(applicationContext).getActiveLiveTrackStates().isEmpty()) {
                    detachAndStop()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Dedicated MQTT push handling failed: ${e.message}")
            }
        }
    }

    private fun ensurePollingLoop() {
        if (pollingJob?.isActive == true) return
        pollingJob = serviceScope.launch {
            while (isActive) {
                val prefs = ToBusPreferences.getInstance(applicationContext)
                val activeTracks = prefs.getActiveLiveTrackStates()
                if (activeTracks.isEmpty()) {
                    detachAndStop()
                    return@launch
                }

                // Keep MQTT subscribed to the currently tracked line
                val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
                val primaryLine = activeTracks.values.firstNotNullOfOrNull { rulesById[it.ruleId]?.lineCode }
                if (!primaryLine.isNullOrBlank()) {
                    ensureDedicatedMatoMqtt(primaryLine)
                }

                val nowBeforeWait = System.currentTimeMillis()
                val mqttRecent = liveMatoClient?.let { c ->
                    c.isConnected() && (nowBeforeWait - c.lastParsedVehicleMillis()) <= 15_000L
                } == true
                val minRemainingMeters = activeTracks.values.minOfOrNull { it.lastRemainingMeters } ?: 999.0

                // When MQTT is actively streaming every 3-5s, HTTP baseline only needs to refresh
                // every 18s (12s on final approach). If MQTT is not connected/silent, poll every 10s.
                val delayMs = when {
                    !mqttRecent && minRemainingMeters <= FINAL_APPROACH_METERS -> 8_000L
                    !mqttRecent -> 11_000L
                    minRemainingMeters <= FINAL_APPROACH_METERS -> 12_000L
                    else -> HTTP_BASELINE_POLL_MS
                }
                delay(delayMs)

                if (!isActive) return@launch
                if (prefs.getActiveLiveTrackStates().isEmpty()) {
                    detachAndStop()
                    return@launch
                }

                try {
                    val snapNow = System.currentTimeMillis()
                    val extraMato = liveMatoClient?.snapshotFreshVehicles(snapNow).orEmpty()
                    val extraRetained = liveMatoClient?.snapshotRetainedCandidates(snapNow).orEmpty()
                    StopArrivalAlertEngine.evaluateTick(
                        context = applicationContext,
                        extraMatoVehicles = extraMato,
                        extraMatoRetained = extraRetained,
                        triggerTag = "SVC-POLL",
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.w(TAG, "Live tracking loop tick failed: ${e.message}")
                }

                if (prefs.getActiveLiveTrackStates().isEmpty()) {
                    detachAndStop()
                    return@launch
                }
            }
        }
    }

    private fun cleanupResources() {
        isServiceRunning = false
        activeForegroundRuleId = null
        pollingJob?.cancel()
        pollingJob = null
        stopDedicatedMatoMqtt()
        releaseWakeLock()
    }

    private fun detachAndStop(preserveRemainingTracks: Boolean = false) {
        cleanupResources()
        val fgRuleId = foregroundRuleId
        val fgNotifId = foregroundNotificationId
        val arrivedEntry = fgRuleId?.let { StopArrivalLiveNotifier.consumeArrivedEntry(it) }
        foregroundRuleId = null
        foregroundNotificationId = 0

        if (arrivedEntry != null || preserveRemainingTracks) {
            // Detach ONLY when keeping an active handover notification OR a just-posted "In arrivo" summary
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            }
            if (arrivedEntry != null) {
                // Re-post after FGS detach so Android clears FLAG_ONGOING_EVENT and runs the 90s auto-timeout
                StopArrivalLiveNotifier.postArrivedNotification(
                    context = applicationContext,
                    rule = arrivedEntry.rule,
                    vehicleLabel = arrivedEntry.vehicleLabel,
                    recordRecentMarker = false,
                )
            }
        } else {
            // Silent close (gps_lost / window expired) or explicit user stop ("Ferma" / swipe):
            // ALWAYS remove the foreground notification so an old ETA can never stay frozen on screen.
            runCatching {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
            if (!fgRuleId.isNullOrBlank()) {
                StopArrivalLiveNotifier.cancelNotification(applicationContext, fgRuleId)
            } else if (fgNotifId != 0) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
                nm?.cancel(fgNotifId)
            }
        }
        StopArrivalLiveNotifier.flushPendingCancellations(applicationContext)
        stopSelf()
    }

    companion object {
        private const val TAG = "LiveTrackService"
        private const val WAKELOCK_TAG = "ToBus:LiveArrivalTracking"
        private const val ACTION_SYNC_TRACKING = "com.tobus.ACTION_SYNC_LIVE_TRACKING"
        private const val ACTION_STOP_SERVICE = "com.tobus.ACTION_STOP_LIVE_TRACKING_SERVICE"
        private const val FALLBACK_TEMP_NOTIF_ID = 54_998
        private const val MAX_WAKELOCK_MS = 25L * 60L * 1000L
        private const val MQTT_PUSH_MIN_INTERVAL_MS = 3_000L
        private const val HTTP_BASELINE_POLL_MS = 18_000L
        private const val FINAL_APPROACH_METERS = 450.0

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        @Volatile
        var isWakeLockHeld: Boolean = false
            private set

        @Volatile
        private var activeForegroundRuleId: String? = null

        @Volatile
        private var activeMqttClientRef: MatoMqttLiveClient? = null

        @Volatile
        private var bgStartBlockedUntilChange: Boolean = false

        @Volatile
        private var fgsTimeoutBackoffActive: Boolean = false

        fun resetBackgroundStartThrottle() {
            bgStartBlockedUntilChange = false
            fgsTimeoutBackoffActive = false
        }

        fun syncForegroundRuleIfNeeded(context: Context) {
            if (!isServiceRunning) return
            val appContext = context.applicationContext
            val activeTracks = ToBusPreferences.getInstance(appContext).getActiveLiveTrackStates()
            if (activeTracks.isEmpty()) {
                stopIfRunning(appContext)
                return
            }
            val currentFgRule = activeForegroundRuleId
            if (!currentFgRule.isNullOrBlank() && !activeTracks.containsKey(currentFgRule)) {
                runCatching {
                    val intent = Intent(appContext, StopArrivalLiveTrackingService::class.java).apply {
                        action = ACTION_SYNC_TRACKING
                    }
                    appContext.startService(intent)
                }
            } else {
                StopArrivalLiveNotifier.flushPendingCancellations(appContext)
            }
        }

        fun currentServiceMatoVehicles(nowMillis: Long = System.currentTimeMillis()): List<com.tobus.data.model.transit.BusVehicle> =
            activeMqttClientRef?.snapshotFreshVehicles(nowMillis).orEmpty()

        fun currentServiceMatoRetained(nowMillis: Long = System.currentTimeMillis()): List<com.tobus.data.model.transit.BusVehicle> =
            activeMqttClientRef?.snapshotRetainedCandidates(nowMillis).orEmpty()

        fun diagnosticStatusSummary(): String {
            val mqtt = activeMqttClientRef
            val mqttPart = if (mqtt != null) {
                "svcMqtt=conn:${mqtt.isConnected()}/L.${mqtt.focusedLineCode()}/live:${mqtt.livePublishCount()}/parsed:${mqtt.parsedVehicleCount()}/cache:${mqtt.totalCachedVehicles()}"
            } else {
                "svcMqtt=off"
            }
            return "svc=${if (isServiceRunning) "ON" else "OFF"} wake=${if (isWakeLockHeld) "ON" else "OFF"} $mqttPart"
        }

        fun ensureRunning(context: Context, forceRetry: Boolean = false): Boolean {
            val appContext = context.applicationContext
            if (!hasNotificationPermission(appContext)) return false
            if (ToBusPreferences.getInstance(appContext).getActiveLiveTrackStates().isEmpty()) {
                bgStartBlockedUntilChange = false
                fgsTimeoutBackoffActive = false
                stopIfRunning(appContext)
                return false
            }
            if (isServiceRunning) return true
            if (fgsTimeoutBackoffActive) return false
            if (forceRetry) {
                bgStartBlockedUntilChange = false
            } else if (bgStartBlockedUntilChange && !StopArrivalLiveNotifier.canScheduleExactAlarms(appContext)) {
                return false
            }
            return runCatching {
                val intent = Intent(appContext, StopArrivalLiveTrackingService::class.java).apply {
                    action = ACTION_SYNC_TRACKING
                }
                ContextCompat.startForegroundService(appContext, intent)
                bgStartBlockedUntilChange = false
                true
            }.onFailure { err ->
                bgStartBlockedUntilChange = true
                Log.w(TAG, "Background FGS start restricted (${err.javaClass.simpleName}); using fallback loop")
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.ALERTS,
                    message = "LIVE SVC: avvio FGS bloccato da Android (${err.javaClass.simpleName})",
                    detail = if (StopArrivalLiveNotifier.canScheduleExactAlarms(appContext)) {
                        "uso fallback loop + AlarmManager"
                    } else {
                        "attiva 'Sveglie esatte' negli Avvisi per le notifiche live a schermo spento"
                    },
                    severity = DiagSeverity.WARN,
                )
            }.getOrDefault(false)
        }

        fun stopIfRunning(context: Context) {
            if (!isServiceRunning) return
            val appContext = context.applicationContext
            runCatching {
                val intent = Intent(appContext, StopArrivalLiveTrackingService::class.java).apply {
                    action = ACTION_STOP_SERVICE
                }
                appContext.startService(intent)
            }.onFailure {
                runCatching {
                    appContext.stopService(Intent(appContext, StopArrivalLiveTrackingService::class.java))
                }
            }
        }
    }
}
