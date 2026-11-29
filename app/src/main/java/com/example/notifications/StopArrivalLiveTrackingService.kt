package com.example.notifications

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.tr
import com.example.data.preferences.ToBusPreferences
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
 * Uses the exact same promoted Android 16/17 Live Update notification (zero duplicate cards)
 * to deliver smooth ~8-12 second real-time GPS & Palina updates even when the app is
 * backgrounded or the screen is locked — bypassing Doze/AlarmManager batching.
 * Stops itself immediately once the bus arrives, passes, or the user taps "Ferma".
 */
class StopArrivalLiveTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private var foregroundNotifId: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP_SERVICE) {
            detachAndStop()
            return START_NOT_STICKY
        }

        val prefs = ToBusPreferences.getInstance(applicationContext)
        val activeTracks = prefs.getActiveLiveTrackStates()
        val rulesById = prefs.currentStopArrivalAlertRules().associateBy { it.id }
        val primaryEntry = activeTracks.values.firstNotNullOfOrNull { track ->
            rulesById[track.ruleId]?.let { rule -> rule to track }
        }

        if (primaryEntry == null || !StopArrivalLiveNotifier.hasNotificationPermission(applicationContext)) {
            // Must satisfy startForeground contract before stopping if started via startForegroundService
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
            isServiceRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        val (rule, track) = primaryEntry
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
            foregroundNotifId = notifId
            isServiceRunning = true
        }.onFailure { err ->
            Log.w(TAG, "Unable to enter foreground for Live Update: ${err.message}")
            isServiceRunning = false
            stopSelf()
            return START_NOT_STICKY
        }

        ensurePollingLoop()
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "dataSync FGS timeout reached; detaching cleanly to AlarmManager")
        StopArrivalAlertScheduler.syncSchedule(applicationContext)
        detachAndStop()
    }

    override fun onDestroy() {
        isServiceRunning = false
        pollingJob?.cancel()
        pollingJob = null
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

                // Adapt cadence: every 8s on final approach (<= 450m), every 12s otherwise
                val minRemainingMeters = activeTracks.values.minOfOrNull { it.lastRemainingMeters } ?: 999.0
                val delayMs = if (minRemainingMeters <= FINAL_APPROACH_METERS) {
                    FINAL_APPROACH_POLL_MS
                } else {
                    ACTIVE_TRACK_POLL_MS
                }
                delay(delayMs)

                if (!isActive) return@launch
                val stillActive = prefs.getActiveLiveTrackStates()
                if (stillActive.isEmpty()) {
                    detachAndStop()
                    return@launch
                }

                try {
                    StopArrivalAlertEngine.evaluateTick(applicationContext)
                } catch (e: Exception) {
                    Log.w(TAG, "Live tracking loop tick failed: ${e.message}")
                }

                // If the tick completed the last active track (e.g. bus arrived), detach immediately
                if (prefs.getActiveLiveTrackStates().isEmpty()) {
                    detachAndStop()
                    return@launch
                }
            }
        }
    }

    private fun detachAndStop() {
        isServiceRunning = false
        pollingJob?.cancel()
        pollingJob = null
        // DETACH keeps any final "In arrivo" notification alive (auto-clears after 90s);
        // user-cancelled notifications are explicitly cancelled via NotificationManager.cancel().
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        }
        stopSelf()
    }

    companion object {
        private const val TAG = "LiveTrackService"
        private const val ACTION_SYNC_TRACKING = "com.example.tobus.ACTION_SYNC_LIVE_TRACKING"
        private const val ACTION_STOP_SERVICE = "com.example.tobus.ACTION_STOP_LIVE_TRACKING_SERVICE"
        private const val FALLBACK_TEMP_NOTIF_ID = 54_998
        private const val ACTIVE_TRACK_POLL_MS = 12_000L
        private const val FINAL_APPROACH_POLL_MS = 8_000L
        private const val FINAL_APPROACH_METERS = 450.0

        @Volatile
        var isServiceRunning: Boolean = false
            private set

        /**
         * Starts or syncs the short-lived Live Update foreground service when allowed by Android.
         * Safely catches `ForegroundServiceStartNotAllowedException` if invoked from deep background
         * so callers fall back seamlessly to the in-process coroutine loop + AlarmManager.
         */
        fun ensureRunning(context: Context): Boolean {
            val appContext = context.applicationContext
            if (!StopArrivalLiveNotifier.hasNotificationPermission(appContext)) return false
            if (ToBusPreferences.getInstance(appContext).getActiveLiveTrackStates().isEmpty()) {
                stopIfRunning(appContext)
                return false
            }
            if (isServiceRunning) return true
            return runCatching {
                val intent = Intent(appContext, StopArrivalLiveTrackingService::class.java).apply {
                    action = ACTION_SYNC_TRACKING
                }
                ContextCompat.startForegroundService(appContext, intent)
                true
            }.onFailure { err ->
                Log.w(TAG, "Background FGS start restricted (${err.javaClass.simpleName}); using fallback loop")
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
