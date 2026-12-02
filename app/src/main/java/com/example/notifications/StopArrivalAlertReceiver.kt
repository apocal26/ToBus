package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles scheduled alarm ticks, Live Update "Ferma" / swipe-dismiss intents,
 * and automatic alarm restoration after reboot or app update.
 */
class StopArrivalAlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                StopArrivalAlertScheduler.syncSchedule(appContext)
            }

            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> {
                StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
                StopArrivalAlertScheduler.syncSchedule(appContext)
            }

            ACTION_STOP_LIVE_ALERT,
            ACTION_DISMISS_LIVE_ALERT,
            -> {
                val ruleId = intent.getStringExtra(EXTRA_RULE_ID)?.trim().orEmpty()
                if (ruleId.isNotEmpty()) {
                    StopArrivalAlertEngine.stopRuleTracking(
                        context = appContext,
                        ruleId = ruleId,
                        markWindowCompleted = true,
                    )
                }
            }

            ACTION_ARRIVAL_ALERT_TICK -> {
                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        StopArrivalAlertEngine.evaluateTick(appContext)
                    } catch (e: Exception) {
                        Log.w(TAG, "Arrival alert tick failed: ${e.message}")
                        StopArrivalAlertScheduler.syncSchedule(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "StopArrivalReceiver"
        const val ACTION_ARRIVAL_ALERT_TICK = "com.example.tobus.ACTION_ARRIVAL_ALERT_TICK"
        const val ACTION_STOP_LIVE_ALERT = "com.example.tobus.ACTION_STOP_LIVE_ALERT"
        const val ACTION_DISMISS_LIVE_ALERT = "com.example.tobus.ACTION_DISMISS_LIVE_ALERT"
        const val EXTRA_RULE_ID = "extra_arrival_alert_rule_id"

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
