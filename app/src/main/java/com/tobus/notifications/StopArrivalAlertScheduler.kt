package com.tobus.notifications

import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.data.preferences.getCompletedArrivalWindowKeys
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.preferences.ToBusPreferences

/**
 * Dormant-first AlarmManager scheduler for scheduled bus arrival alerts.
 * - Zero background wakeups outside configured time windows (without exact alarms, a few just before them).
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
    private const val MAX_INEXACT_DELAY_MS = 3_600_000L
    private const val INEXACT_DIRECT_WAIT_MS = 5 * 60_000L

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

        val canExact = StopArrivalLiveNotifier.canScheduleExactAlarms(appContext)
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
            )?.startEpochMillis
                ?.let { start -> if (canExact) start else inexactTriggerFor(nowMillis, start) }
                ?.coerceAtLeast(nowMillis + MIN_SCHEDULE_LEAD_MS)
        }

        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildTickPendingIntent(appContext)
        alarmManager.cancel(pi)

        if (nextWakeMillis == null) {
            return
        }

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

    /**
     * When to ask for an inexact alarm so that even its latest delivery comes before [startMillis].
     *
     * Without `SCHEDULE_EXACT_ALARM` (denied by default to new installs since Android 14) the system may deliver up to
     * 75% of the wait later, one hour at most: a 12:45-13:05 alert set at night could wake up at 13:45, bus gone.
     * An early wake-up is harmless: no window is open, so the tick makes no request and just gets here again, closer to
     * the start. In the last 5 minutes the possible delay is under 4 minutes and the start itself is used, which keeps
     * the extra wake-ups to 4 and spares the few alarms per hour that Doze allows.
     */
    private fun inexactTriggerFor(nowMillis: Long, startMillis: Long): Long {
        val wait = startMillis - nowMillis
        if (wait <= INEXACT_DIRECT_WAIT_MS) return startMillis
        return nowMillis + maxOf(wait - MAX_INEXACT_DELAY_MS, wait * 4 / 7)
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
