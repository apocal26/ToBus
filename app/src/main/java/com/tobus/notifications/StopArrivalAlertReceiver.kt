package com.tobus.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
                        val completed = withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            StopArrivalAlertEngine.evaluateTick(appContext)
                            true
                        } == true
                        if (!completed) {
                            Log.w(TAG, "Arrival alert tick timed out after ${RECEIVER_GO_ASYNC_TIMEOUT_MS}ms; rescheduling")
                            StopArrivalAlertScheduler.syncSchedule(appContext)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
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
        private const val RECEIVER_GO_ASYNC_TIMEOUT_MS = 7_500L
        const val ACTION_ARRIVAL_ALERT_TICK = "com.tobus.ACTION_ARRIVAL_ALERT_TICK"
        const val ACTION_STOP_LIVE_ALERT = "com.tobus.ACTION_STOP_LIVE_ALERT"
        const val ACTION_DISMISS_LIVE_ALERT = "com.tobus.ACTION_DISMISS_LIVE_ALERT"
        const val EXTRA_RULE_ID = "extra_arrival_alert_rule_id"

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
