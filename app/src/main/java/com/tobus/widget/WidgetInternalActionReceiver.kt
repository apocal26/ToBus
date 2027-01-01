package com.tobus.widget

import com.tobus.data.preferences.clearPendingPinStopWidgetConfig
import com.tobus.data.preferences.clearPendingPinWidgetLine
import com.tobus.data.preferences.consumePendingPinWidgetConfigIfFresh
import com.tobus.data.preferences.cycleStopWidgetIndex
import com.tobus.data.preferences.getLastWidgetRefreshAttemptMillis
import com.tobus.data.preferences.setMapWidgetConfig
import com.tobus.data.preferences.setStopWidgetConfig
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Non-exported receiver (`android:exported="false"`) dedicated to internal widget actions:
 * periodic alarms, RemoteViews button taps (refresh / cycle favorite stop), and launcher
 * `requestPinAppWidget` success callbacks.
 *
 * Isolating these custom actions from the exported [android.appwidget.AppWidgetProvider]
 * subclasses prevents third-party apps from spoofing widget configuration or triggering
 * unbounded background refreshes, while still allowing OS-dispatched PendingIntents created
 * by ToBus to deliver reliably.
 */
class WidgetInternalActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext

        when (action) {
            BusMapWidgetProvider.ACTION_WIDGET_PINNED -> {
                val appWidgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                val pinnedLine = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_LINE)
                    ?.trim()
                    ?.uppercase()
                    .orEmpty()
                val square = intent.getBooleanExtra(BusMapWidgetProvider.EXTRA_IS_SQUARE, false)
                val prefs = ToBusPreferences.getInstance(appContext)
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && pinnedLine.isNotEmpty()) {
                    val pendingConfig = prefs.consumePendingPinWidgetConfigIfFresh()
                    val configToSave = if (pendingConfig != null &&
                        pendingConfig.lineCode.equals(pinnedLine, ignoreCase = true)
                    ) {
                        pendingConfig
                    } else {
                        val dirExtra = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_DIRECTION)
                        val camExtra = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_CAMERA_MODE)
                        val radExtra = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_RADIUS)
                        val stopExtra = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_ANCHOR_STOP)
                        val themeExtra = intent.getStringExtra(BusMapWidgetProvider.EXTRA_PINNED_THEME)
                        WidgetMapConfig(
                            lineCode = pinnedLine,
                            directionFilter = WidgetDirectionFilter.fromId(dirExtra),
                            cameraMode = camExtra?.takeIf { it.isNotBlank() }?.let { WidgetCameraMode.fromId(it) },
                            framingRadius = radExtra?.takeIf { it.isNotBlank() }?.let { WidgetFramingRadius.fromId(it) },
                            anchorStopId = stopExtra?.takeIf { it.isNotBlank() },
                            themeMode = WidgetThemeMode.fromId(themeExtra),
                        )
                    }
                    prefs.setMapWidgetConfig(appWidgetId, configToSave)
                    prefs.clearPendingPinWidgetLine()
                    BusMapWidgetProvider.schedulePeriodicUpdates(appContext, prefs.currentSettings().refreshInterval)
                    val pendingResult = goAsync()
                    receiverScope.launch {
                        try {
                            withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                                BusMapWidgetUpdater.updateConfiguredWidgetInternal(
                                    context = appContext,
                                    appWidgetId = appWidgetId,
                                    isSquare = square,
                                    lineCode = configToSave.lineCode,
                                )
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            Log.w(TAG, "Widget pin update failed: ${e.message}")
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }

            BusMapWidgetProvider.ACTION_WIDGET_REFRESH -> {
                val manual = intent.getBooleanExtra(BusMapWidgetProvider.EXTRA_MANUAL_TAP, false)
                val prefs = ToBusPreferences.getInstance(appContext)
                // Always re-arm the next self-rescheduling alarm + JobScheduler backup first
                val interval = prefs.currentSettings().refreshInterval
                BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)

                // Battery Saver: throttle automatic background refreshes conservatively (>= max(2x, 15m))
                // rather than starving widgets indefinitely.
                if (!manual) {
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm?.isPowerSaveMode == true) {
                        val minPowerSaveGapMs = maxOf(interval.minutes * 2L, 15L) * 60_000L
                        val elapsed = System.currentTimeMillis() - prefs.getLastWidgetRefreshAttemptMillis()
                        // Negative = saved while the phone clock was ahead: must not block the refresh
                        if (elapsed in 0L until minPowerSaveGapMs) return
                    }
                }

                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            BusMapWidgetUpdater.refreshAllInstalledWidgets(
                                context = appContext,
                                showLoadingFeedback = manual,
                                useCachedOnly = false,
                                timeoutMs = RECEIVER_GO_ASYNC_TIMEOUT_MS,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Widget refresh failed: ${e.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_REFRESH -> {
                val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
                BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)
                val targetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                ).takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }

                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            StopArrivalsWidgetProvider.refreshAllStopWidgets(
                                context = appContext,
                                showLoading = true,
                                onlyWidgetId = targetId,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Stop widget refresh failed: ${e.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            // A departure on the board has passed: no network, see scheduleRedrawWhenNextDepartureIsGone
            StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_REDRAW -> {
                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            StopArrivalsWidgetProvider.redrawSavedBoards(appContext)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Stop widget redraw failed: ${e.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_NEXT_FAV -> {
                val targetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            val prefs = ToBusPreferences.getInstance(appContext)
                            if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                                prefs.cycleStopWidgetIndex(targetId, +1)
                            } else {
                                prefs.cycleStopWidgetIndex(+1)
                            }
                            StopArrivalsWidgetProvider.refreshAllStopWidgets(
                                context = appContext,
                                showLoading = true,
                                onlyWidgetId = targetId.takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID },
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Stop widget switch favorite failed: ${e.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_PINNED -> {
                val targetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                if (targetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val stopId = intent.getStringExtra(StopArrivalsWidgetProvider.EXTRA_PINNED_STOP_ID)
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val lines = intent.getStringArrayListExtra(StopArrivalsWidgetProvider.EXTRA_PINNED_STOP_LINES)
                        ?.map { it.trim().uppercase() }
                        ?.filter { it.isNotEmpty() }
                        ?.toSet()
                        .orEmpty()
                    val config = WidgetStopConfig(stopId = stopId, selectedLines = lines)
                    val prefs = ToBusPreferences.getInstance(appContext)
                    prefs.setStopWidgetConfig(targetId, config)
                    prefs.clearPendingPinStopWidgetConfig()
                    val pendingResult = goAsync()
                    receiverScope.launch {
                        try {
                            withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                                StopArrivalsWidgetProvider.refreshAllStopWidgets(
                                    context = appContext,
                                    showLoading = true,
                                    onlyWidgetId = targetId,
                                )
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            Log.w(TAG, "Stop widget pin update failed: ${e.message}")
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }

            FavoriteAlertsWidgetProvider.ACTION_ALERTS_WIDGET_REFRESH -> {
                val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
                BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)
                val targetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                ).takeIf { it != AppWidgetManager.INVALID_APPWIDGET_ID }

                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(
                                context = appContext,
                                showLoading = true,
                                onlyWidgetId = targetId,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Alerts widget refresh failed: ${e.message}")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "WidgetInternalReceiver"
        internal const val RECEIVER_GO_ASYNC_TIMEOUT_MS = 7_500L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
