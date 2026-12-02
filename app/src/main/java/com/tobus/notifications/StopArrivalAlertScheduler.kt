package com.tobus.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.preferences.ToBusPreferences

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
