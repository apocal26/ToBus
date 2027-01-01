package com.tobus.widget

import com.tobus.data.preferences.clearMapWidgetPrefs
import com.tobus.data.preferences.clearNextWidgetPeriodicAlarmAtMillis
import com.tobus.data.preferences.clearPendingPinWidgetLine
import com.tobus.data.preferences.consumePendingPinWidgetConfigIfFresh
import com.tobus.data.preferences.getMapWidgetConfig
import com.tobus.data.preferences.getMapWidgetLine
import com.tobus.data.preferences.getMapWidgetRenderedLine
import com.tobus.data.preferences.getNextWidgetPeriodicAlarmAtMillis
import com.tobus.data.preferences.setMapWidgetConfig
import com.tobus.data.preferences.setMapWidgetLine
import com.tobus.data.preferences.setNextWidgetPeriodicAlarmAtMillis
import com.tobus.data.preferences.setPendingPinWidgetConfig
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.widget.RemoteViews
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

open class BusMapWidgetProvider : AppWidgetProvider() {

    protected open val isSquareVariant: Boolean = false

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
        schedulePeriodicUpdates(appContext, interval)

        // Null when the update does not come from a broadcast
        val pendingResult: PendingResult? = goAsync()
        val square = isSquareVariant
        widgetScope.launch {
            try {
                withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                    widgetRefreshMutex.withLock {
                        val prefs = ToBusPreferences.getInstance(appContext)
                        val lineByWidget = appWidgetIds.associateWith { id ->
                            resolveLineForWidget(prefs, id)
                        }
                        val targetLines = lineByWidget.values.filter { it.isNotEmpty() }.toSet()
                        val allAlreadyRendered = lineByWidget.isNotEmpty() && lineByWidget.all { (id, line) ->
                            line.isNotEmpty() && prefs.getMapWidgetRenderedLine(id).equals(line, ignoreCase = true)
                        }
                        if (!isNetworkReadyForWidget(appContext) && allAlreadyRendered) {
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.WIDGET,
                                message = "Map onUpdate skip standby/offline (${targetLines.joinToString(",")})",
                                detail = "netReady=false alreadyRendered=true -> JobScheduler retry",
                                severity = DiagSeverity.INFO,
                            )
                            WidgetRefreshJobScheduler.scheduleNetworkRetry(appContext)
                            appWidgetIds.forEach { BusMapWidgetUpdater.markIfOutdated(appContext, appWidgetManager, it, square) }
                            return@withLock
                        }
                        val bundle = BusMapWidgetUpdater.fetchMultiLineWidgetDataFast(
                            context = appContext,
                            targetLines = targetLines,
                            useCachedOnly = false,
                        )
                        for (widgetId in appWidgetIds) {
                            val line = lineByWidget[widgetId].orEmpty()
                            val alreadyRendered = line.isNotEmpty() &&
                                prefs.getMapWidgetRenderedLine(widgetId).equals(line, ignoreCase = true)
                            BusMapWidgetUpdater.updateSingleWidget(
                                context = appContext,
                                appWidgetManager = appWidgetManager,
                                appWidgetId = widgetId,
                                isSquare = square,
                                configuredLine = line,
                                preloadedSnapshot = bundle.snapshot,
                                preloadedPatterns = bundle.patternsByLine[line],
                                fetchFailed = bundle.fetchFailed,
                                isManualOrInitial = !alreadyRendered,
                                useCachedOnly = false,
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Map widget onUpdate failed: ${e.message}")
            } finally {
                pendingResult?.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val interval = prefs.currentSettings().refreshInterval
        schedulePeriodicUpdates(appContext, interval)

        // Null when the update does not come from a broadcast
        val pendingResult: PendingResult? = goAsync()
        val square = isSquareVariant
        widgetScope.launch {
            try {
                withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                    widgetRefreshMutex.withLock {
                        val line = resolveLineForWidget(prefs, appWidgetId)
                        val useCached = !isNetworkReadyForWidget(appContext)
                        val bundle = BusMapWidgetUpdater.fetchMultiLineWidgetDataFast(
                            context = appContext,
                            targetLines = if (line.isNotEmpty()) setOf(line) else emptySet(),
                            useCachedOnly = useCached,
                        )
                        BusMapWidgetUpdater.updateSingleWidget(
                            context = appContext,
                            appWidgetManager = appWidgetManager,
                            appWidgetId = appWidgetId,
                            providedOptions = newOptions,
                            isSquare = square,
                            configuredLine = line,
                            preloadedSnapshot = bundle.snapshot,
                            preloadedPatterns = bundle.patternsByLine[line],
                            fetchFailed = bundle.fetchFailed,
                            isManualOrInitial = true,
                            useCachedOnly = useCached,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Map widget options changed failed: ${e.message}")
            } finally {
                pendingResult?.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val prefs = ToBusPreferences.getInstance(context.applicationContext)
        for (id in appWidgetIds) {
            prefs.clearMapWidgetPrefs(id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appContext = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
                schedulePeriodicUpdates(appContext, interval)
                val isPackageReplaced = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
                val pendingResult: PendingResult? = goAsync()
                widgetScope.launch {
                    try {
                        withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            if (isPackageReplaced) {
                                com.tobus.data.update.AppUpdateDownloader.cleanupOldUpdates(appContext)
                            }
                            BusMapWidgetUpdater.refreshAllInstalledWidgets(
                                context = appContext,
                                showLoadingFeedback = false,
                                useCachedOnly = false,
                                timeoutMs = RECEIVER_GO_ASYNC_TIMEOUT_MS,
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Widget boot/upgrade refresh failed: ${e.message}")
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val interval = ToBusPreferences.getInstance(context).currentSettings().refreshInterval
        schedulePeriodicUpdates(context, interval)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val manager = AppWidgetManager.getInstance(context)
        val wideIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetProvider::class.java))
        val squareIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetSquareProvider::class.java))
        val stopIds = manager.getAppWidgetIds(ComponentName(context, StopArrivalsWidgetProvider::class.java))
        val alertIds = manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java))
        if (wideIds.isEmpty() && squareIds.isEmpty() && stopIds.isEmpty() && alertIds.isEmpty()) {
            cancelPeriodicUpdates(context)
        }
    }

    companion object {
        internal const val TAG = "BusMapWidgetProvider"
        const val ACTION_WIDGET_REFRESH = "com.tobus.ACTION_WIDGET_REFRESH"
        const val ACTION_WIDGET_PINNED = "com.tobus.ACTION_WIDGET_PINNED"
        const val ACTION_OPEN_WIDGET_LINE = "com.tobus.ACTION_OPEN_WIDGET_LINE"
        const val EXTRA_PINNED_LINE = "extra_pinned_line"
        const val EXTRA_PINNED_DIRECTION = "extra_pinned_direction"
        const val EXTRA_PINNED_CAMERA_MODE = "extra_pinned_camera_mode"
        const val EXTRA_PINNED_RADIUS = "extra_pinned_radius"
        const val EXTRA_PINNED_ANCHOR_STOP = "extra_pinned_anchor_stop"
        const val EXTRA_PINNED_THEME = "extra_pinned_theme"
        const val EXTRA_IS_SQUARE = "extra_is_square"
        internal const val EXTRA_MANUAL_TAP = "extra_manual_tap"
        private const val PERIODIC_REQUEST_CODE = 4041
        private const val PIN_CALLBACK_REQUEST_CODE_BASE = 5100
        private const val RECEIVER_GO_ASYNC_TIMEOUT_MS = 7_500L
        private const val ALARM_STALE_GRACE_MS = 5L * 60L * 1_000L
        internal const val WIDGET_NETWORK_TIMEOUT_MS = 6_500L
        internal const val WIDGET_RENDER_TIMEOUT_MS = 4_500L

        internal val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        internal val widgetRefreshMutex = Mutex()
        @Volatile
        internal var hasCompletedAutoRefresh: Boolean = false
        @Volatile
        internal var lastAutoRefreshCompletedElapsedMs: Long = 0L

        /**
         * Resolves the fixed line permanently assigned to [appWidgetId]:
         * 1. Explicit per-widget binding stored in [ToBusPreferences.getMapWidgetConfig] / [ToBusPreferences.getMapWidgetLine]
         * 2. Fresh in-app pin selection (when user just picked a line/view inside SettingsScreen)
         * 3. One-time legacy migration from `settings.selectedLine` for pre-existing widgets,
         *    immediately persisted so the widget stops shifting when the user changes lines in-app.
         */
        internal fun resolveLineForWidget(
            prefs: ToBusPreferences,
            appWidgetId: Int,
            nowMillis: Long = System.currentTimeMillis(),
        ): String = resolveConfigForWidget(prefs, appWidgetId, nowMillis).lineCode

        internal fun resolveConfigForWidget(
            prefs: ToBusPreferences,
            appWidgetId: Int,
            nowMillis: Long = System.currentTimeMillis(),
        ): WidgetMapConfig {
            prefs.getMapWidgetConfig(appWidgetId)?.let { return it }
            val pending = prefs.consumePendingPinWidgetConfigIfFresh(nowMillis)
            if (pending != null && pending.lineCode.isNotEmpty()) {
                prefs.setMapWidgetConfig(appWidgetId, pending)
                return pending
            }
            val legacyFallback = prefs.currentSettings().selectedLine.trim().uppercase()
            if (legacyFallback.isNotEmpty() && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                prefs.setMapWidgetLine(appWidgetId, legacyFallback)
            }
            return WidgetMapConfig(lineCode = legacyFallback)
        }

        /**
         * Returns `true` only when the OS reports an active, validated internet connection
         * and the device is not actively blocking background sockets in deep Doze idle mode.
         */
        fun isNetworkReadyForWidget(context: Context): Boolean {
            val appContext = context.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm?.isDeviceIdleMode == true) return false
            }
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val active = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(active) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        }


        fun hasAnyInstalledWidgets(context: Context): Boolean {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            return manager.getAppWidgetIds(ComponentName(appContext, BusMapWidgetProvider::class.java)).isNotEmpty() ||
                manager.getAppWidgetIds(ComponentName(appContext, BusMapWidgetSquareProvider::class.java)).isNotEmpty() ||
                manager.getAppWidgetIds(ComponentName(appContext, StopArrivalsWidgetProvider::class.java)).isNotEmpty() ||
                manager.getAppWidgetIds(ComponentName(appContext, FavoriteAlertsWidgetProvider::class.java)).isNotEmpty()
        }

        suspend fun refreshAllWidgetsSynchronously(
            context: Context,
            showLoadingFeedback: Boolean,
            useCachedOnly: Boolean,
            timeoutMs: Long = 7_500L,
        ) {
            BusMapWidgetUpdater.refreshAllInstalledWidgets(
                context = context.applicationContext,
                showLoadingFeedback = showLoadingFeedback,
                useCachedOnly = useCachedOnly,
                timeoutMs = timeoutMs,
            )
        }

        fun requestUpdateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                BusMapWidgetUpdater.refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = false)
            }
        }

        /**
         * Zero-network fast widget sync triggered when the foreground app just downloaded fresh live data.
         */
        fun syncWidgetsWithCachedSnapshot(context: Context) {
            val appContext = context.applicationContext
            val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
            ensurePeriodicAlarmScheduled(appContext, interval)
            widgetScope.launch {
                BusMapWidgetUpdater.refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = true)
            }
        }

        /**
         * Immediate theme/palette re-render across all installed widgets (Map, Stops, Alerts)
         * using cached data so visual style switches never wait or get dropped while offline.
         */
        fun syncAllWidgetsThemeFromCache(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                BusMapWidgetUpdater.refreshAllInstalledWidgets(
                    context = appContext,
                    showLoadingFeedback = false,
                    useCachedOnly = true,
                    forceThemeSync = true,
                )
            }
        }

        /**
         * Immediately updates a freshly configured or reconfigured map widget:
         * first pushes its new line badge synchronously so the Home Screen never looks blank,
         * then loads live positions and renders the full HiDPI map bitmap in the background.
         */
        fun updateConfiguredWidget(
            context: Context,
            appWidgetId: Int,
            isSquare: Boolean,
            lineCode: String,
            config: WidgetMapConfig? = null,
        ) {
            val appContext = context.applicationContext
            val cleanLine = (config?.lineCode ?: lineCode).trim().uppercase()
            if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || cleanLine.isEmpty()) return
            val prefs = ToBusPreferences.getInstance(appContext)
            if (config != null) {
                prefs.setMapWidgetConfig(appWidgetId, config.copy(lineCode = cleanLine))
            } else {
                prefs.setMapWidgetLine(appWidgetId, cleanLine)
            }
            val currentSettings = prefs.currentSettings()
            schedulePeriodicUpdates(appContext, currentSettings.refreshInterval)

            // Instant lightweight badge & chrome update while live map bitmap renders
            val palette = currentSettings.routeColorPalette
            val effectiveDir = config?.directionFilter ?: WidgetDirectionFilter.BOTH
            val useSecondaryBadge = currentSettings.colorByDirection && effectiveDir == WidgetDirectionFilter.DIR_1
            val manager = AppWidgetManager.getInstance(appContext)
            val layoutRes = if (isSquare) R.layout.widget_bus_map_square else R.layout.widget_bus_map
            val initialViews = RemoteViews(appContext.packageName, layoutRes).apply {
                setTextViewText(R.id.widget_line_badge, lineDisplayName(cleanLine))
                if (WidgetExpressiveTheme.isExpressive(currentSettings)) {
                    WidgetExpressiveTheme.applyMapWidgetChrome(
                        context = appContext,
                        views = this,
                        useSecondaryBadge = useSecondaryBadge,
                        themeMode = config?.themeMode ?: WidgetThemeMode.AUTO,
                    )
                } else {
                    WidgetExpressiveTheme.restoreLiquidGlassMapChrome(
                        context = appContext,
                        views = this,
                        palette = palette,
                        useSecondaryBadge = useSecondaryBadge,
                        themeMode = config?.themeMode ?: WidgetThemeMode.AUTO,
                    )
                }
                setTextViewText(R.id.widget_status_text, if (isSquare) "…" else tr("Aggiorno…", "Updating…"))
            }
            runCatching { manager.partiallyUpdateAppWidget(appWidgetId, initialViews) }

            widgetScope.launch {
                BusMapWidgetUpdater.updateConfiguredWidgetInternal(
                    context = appContext,
                    appWidgetId = appWidgetId,
                    isSquare = isSquare,
                    lineCode = cleanLine,
                )
            }
        }


        fun ensurePeriodicAlarmScheduled(context: Context, interval: RefreshInterval) {
            val appContext = context.applicationContext
            if (interval == RefreshInterval.MANUAL || !hasAnyInstalledWidgets(appContext)) {
                cancelPeriodicUpdates(appContext)
                return
            }
            val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            val existing = PendingIntent.getBroadcast(
                appContext,
                PERIODIC_REQUEST_CODE,
                buildPeriodicIntent(appContext),
                flags,
            )
            val nextAlarmAt = ToBusPreferences.getInstance(appContext).getNextWidgetPeriodicAlarmAtMillis()
            val now = System.currentTimeMillis()
            val maxReasonableFutureMs = maxOf(interval.minutes * 60_000L * 2L, 30L * 60_000L)
            val alarmHealthy = existing != null &&
                nextAlarmAt > now - ALARM_STALE_GRACE_MS &&
                nextAlarmAt <= now + maxReasonableFutureMs
            if (!alarmHealthy) {
                schedulePeriodicUpdates(appContext, interval)
            }
        }

        fun schedulePeriodicUpdates(context: Context, interval: RefreshInterval) {
            val appContext = context.applicationContext
            val hasWidgets = hasAnyInstalledWidgets(appContext)
            if (interval == RefreshInterval.MANUAL || !hasWidgets) {
                cancelPeriodicUpdates(appContext)
                return
            }

            // Clean up any legacy periodic alarm that targeted the exported provider before upgrade
            cancelLegacyPeriodicAlarmIfPresent(appContext)

            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val pi = buildPeriodicPendingIntent(appContext)
            alarmManager?.cancel(pi)

            if (alarmManager != null) {
                val intervalMillis = interval.minutes * 60_000L
                val triggerAtMillis = SystemClock.elapsedRealtime() + intervalMillis
                val triggerAtWallMs = System.currentTimeMillis() + intervalMillis

                // Self-rescheduling non-wakeup alarm: never wakes a sleeping screen, requires no exact-alarm
                // permission, and uses setAndAllowWhileIdle on Android M+ so Doze batching doesn't starve updates.
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.ELAPSED_REALTIME,
                            triggerAtMillis,
                            pi,
                        )
                    } else {
                        val windowMillis = (intervalMillis / 3L).coerceIn(15_000L, 60_000L)
                        alarmManager.setWindow(
                            AlarmManager.ELAPSED_REALTIME,
                            triggerAtMillis,
                            windowMillis,
                            pi,
                        )
                    }
                    ToBusPreferences.getInstance(appContext).setNextWidgetPeriodicAlarmAtMillis(triggerAtWallMs)
                } catch (e: Exception) {
                    Log.w(TAG, "Fallback AlarmManager.set: ${e.message}")
                    runCatching {
                        alarmManager.set(AlarmManager.ELAPSED_REALTIME, triggerAtMillis, pi)
                        ToBusPreferences.getInstance(appContext).setNextWidgetPeriodicAlarmAtMillis(triggerAtWallMs)
                    }
                }
            }

            WidgetRefreshJobScheduler.syncSchedule(appContext, interval, hasInstalledWidgets = true)
        }

        fun cancelPeriodicUpdates(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            val existing = PendingIntent.getBroadcast(
                appContext,
                PERIODIC_REQUEST_CODE,
                buildPeriodicIntent(appContext),
                flags,
            )
            if (existing != null) {
                alarmManager?.cancel(existing)
                existing.cancel()
            }
            cancelLegacyPeriodicAlarmIfPresent(appContext)
            ToBusPreferences.getInstance(appContext).clearNextWidgetPeriodicAlarmAtMillis()
            WidgetRefreshJobScheduler.cancel(appContext)
            val manager = AppWidgetManager.getInstance(appContext)
            if (manager.getAppWidgetIds(ComponentName(appContext, StopArrivalsWidgetProvider::class.java)).isEmpty()) {
                StopArrivalsWidgetProvider.cancelRedrawAlarm(appContext)
            }
        }

        private fun cancelLegacyPeriodicAlarmIfPresent(appContext: Context) {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val legacyIntent = Intent(appContext, BusMapWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
            }
            val legacy = PendingIntent.getBroadcast(
                appContext,
                PERIODIC_REQUEST_CODE,
                legacyIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (legacy != null) {
                alarmManager?.cancel(legacy)
                legacy.cancel()
            }
        }

        private fun buildPeriodicIntent(context: Context): Intent =
            Intent(context, WidgetInternalActionReceiver::class.java).apply {
                action = ACTION_WIDGET_REFRESH
                putExtra(EXTRA_MANUAL_TAP, false)
            }

        private fun buildPeriodicPendingIntent(context: Context): PendingIntent {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, PERIODIC_REQUEST_CODE, buildPeriodicIntent(context), flags)
        }


        fun requestPinWidget(
            context: Context,
            square: Boolean = false,
            lineCode: String? = null,
            config: WidgetMapConfig? = null,
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val targetClass = if (square) BusMapWidgetSquareProvider::class.java else BusMapWidgetProvider::class.java
            val provider = ComponentName(appContext, targetClass)
            val cleanLine = (config?.lineCode ?: lineCode)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            val effectiveConfig = cleanLine?.let { line ->
                config?.copy(lineCode = line) ?: WidgetMapConfig(lineCode = line)
            }
            val prefs = ToBusPreferences.getInstance(appContext)
            val successCallback = if (effectiveConfig != null) {
                prefs.setPendingPinWidgetConfig(effectiveConfig)
                val callbackIntent = Intent(appContext, WidgetInternalActionReceiver::class.java).apply {
                    action = ACTION_WIDGET_PINNED
                    putExtra(EXTRA_PINNED_LINE, effectiveConfig.lineCode)
                    putExtra(EXTRA_PINNED_DIRECTION, effectiveConfig.directionFilter.id)
                    effectiveConfig.cameraMode?.let { putExtra(EXTRA_PINNED_CAMERA_MODE, it.id) }
                    effectiveConfig.framingRadius?.let { putExtra(EXTRA_PINNED_RADIUS, it.id) }
                    effectiveConfig.anchorStopId?.let { putExtra(EXTRA_PINNED_ANCHOR_STOP, it) }
                    putExtra(EXTRA_PINNED_THEME, effectiveConfig.themeMode.id)
                    putExtra(EXTRA_IS_SQUARE, square)
                }
                val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }
                val reqCode = PIN_CALLBACK_REQUEST_CODE_BASE +
                    (if (square) 100 else 0) +
                    (effectiveConfig.lineCode.hashCode() and 0x3F)
                PendingIntent.getBroadcast(
                    appContext,
                    reqCode,
                    callbackIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
                )
            } else {
                null
            }
            val requested = manager.requestPinAppWidget(provider, null, successCallback)
            if (!requested && effectiveConfig != null) {
                prefs.clearPendingPinWidgetLine()
            }
            return requested
        }
    }
}
