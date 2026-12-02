package com.tobus.widget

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
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
import com.tobus.data.model.WidgetMapConfig
import com.tobus.data.model.tr
import com.tobus.data.network.DiagCategory
import com.tobus.data.network.DiagSeverity
import com.tobus.data.network.ToBusDiagnosticsLog
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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

        val pendingResult = goAsync()
        val square = isSquareVariant
        widgetScope.launch {
            try {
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
            } finally {
                pendingResult.finish()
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

        val pendingResult = goAsync()
        val square = isSquareVariant
        widgetScope.launch {
            try {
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
            } finally {
                pendingResult.finish()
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
                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        if (isPackageReplaced) {
                            com.tobus.data.network.AppUpdateDownloader.cleanupOldUpdates(appContext)
                        }
                        BusMapWidgetUpdater.refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = false)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_WIDGET_PINNED -> {
                val appWidgetId = intent.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID,
                )
                val pinnedLine = intent.getStringExtra(EXTRA_PINNED_LINE)?.trim()?.uppercase().orEmpty()
                val square = intent.getBooleanExtra(EXTRA_IS_SQUARE, isSquareVariant)
                val prefs = ToBusPreferences.getInstance(appContext)
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && pinnedLine.isNotEmpty()) {
                    val pendingConfig = prefs.consumePendingPinWidgetConfigIfFresh()
                    val configToSave = if (pendingConfig != null && pendingConfig.lineCode.equals(pinnedLine, ignoreCase = true)) {
                        pendingConfig
                    } else {
                        val dirExtra = intent.getStringExtra(EXTRA_PINNED_DIRECTION)
                        val camExtra = intent.getStringExtra(EXTRA_PINNED_CAMERA_MODE)
                        val radExtra = intent.getStringExtra(EXTRA_PINNED_RADIUS)
                        val stopExtra = intent.getStringExtra(EXTRA_PINNED_ANCHOR_STOP)
                        WidgetMapConfig(
                            lineCode = pinnedLine,
                            directionFilter = WidgetDirectionFilter.fromId(dirExtra),
                            cameraMode = camExtra?.takeIf { it.isNotBlank() }?.let { WidgetCameraMode.fromId(it) },
                            framingRadius = radExtra?.takeIf { it.isNotBlank() }?.let { WidgetFramingRadius.fromId(it) },
                            anchorStopId = stopExtra?.takeIf { it.isNotBlank() },
                        )
                    }
                    prefs.setMapWidgetConfig(appWidgetId, configToSave)
                    prefs.clearPendingPinWidgetLine()
                    schedulePeriodicUpdates(appContext, prefs.currentSettings().refreshInterval)
                    val pendingResult = goAsync()
                    widgetScope.launch {
                        try {
                            BusMapWidgetUpdater.updateConfiguredWidgetInternal(
                                context = appContext,
                                appWidgetId = appWidgetId,
                                isSquare = square,
                                lineCode = configToSave.lineCode,
                            )
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }

            ACTION_WIDGET_REFRESH -> {
                val manual = intent.getBooleanExtra(EXTRA_MANUAL_TAP, false)
                val prefs = ToBusPreferences.getInstance(appContext)
                // Always re-arm the next self-rescheduling alarm + JobScheduler backup first
                val interval = prefs.currentSettings().refreshInterval
                schedulePeriodicUpdates(appContext, interval)

                // Battery Saver: throttle automatic background refreshes conservatively (>= max(2x, 15m))
                // rather than starving widgets indefinitely.
                if (!manual) {
                    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm?.isPowerSaveMode == true) {
                        val minPowerSaveGapMs = maxOf(interval.minutes * 2L, 15L) * 60_000L
                        val elapsed = System.currentTimeMillis() - prefs.getLastWidgetRefreshAttemptMillis()
                        if (elapsed < minPowerSaveGapMs) return
                    }
                }

                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        BusMapWidgetUpdater.refreshAllInstalledWidgets(appContext, showLoadingFeedback = manual, useCachedOnly = false)
                    } finally {
                        pendingResult.finish()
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
        const val EXTRA_OPEN_WIDGET_LINE = "extra_open_widget_line"
        const val EXTRA_PINNED_LINE = "extra_pinned_line"
        const val EXTRA_PINNED_DIRECTION = "extra_pinned_direction"
        const val EXTRA_PINNED_CAMERA_MODE = "extra_pinned_camera_mode"
        const val EXTRA_PINNED_RADIUS = "extra_pinned_radius"
        const val EXTRA_PINNED_ANCHOR_STOP = "extra_pinned_anchor_stop"
        const val EXTRA_IS_SQUARE = "extra_is_square"
        internal const val EXTRA_MANUAL_TAP = "extra_manual_tap"
        private const val PERIODIC_REQUEST_CODE = 4041
        private const val PIN_CALLBACK_REQUEST_CODE_BASE = 5100
        internal const val WIDGET_NETWORK_TIMEOUT_MS = 7_500L
        internal const val WIDGET_RENDER_TIMEOUT_MS = 3_000L

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        internal val widgetRefreshMutex = Mutex()
        @Volatile
        internal var hasCompletedAutoRefresh: Boolean = false
        @Volatile
        internal var lastAutoRefreshCompletedElapsedMs: Long = 0L

        /**
         * Resolves the fixed line permanently assigned to [appWidgetId]:
         * 1. Explicit per-widget binding stored in [ToBusPreferences.getMapWidgetConfig] / [ToBusPreferences.getMapWidgetLine]
         * 2. Fresh in-app pin selection (when user just picked a line/view inside WidgetStudioScreen)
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
        ) {
            BusMapWidgetUpdater.refreshAllInstalledWidgets(
                context = context.applicationContext,
                showLoadingFeedback = showLoadingFeedback,
                useCachedOnly = useCachedOnly,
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
            schedulePeriodicUpdates(appContext, interval)
            widgetScope.launch {
                BusMapWidgetUpdater.refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = true)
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

            // Instant lightweight badge update while live map bitmap renders
            val palette = currentSettings.routeColorPalette
            val effectiveDir = config?.directionFilter ?: WidgetDirectionFilter.BOTH
            val useSecondaryBadge = currentSettings.colorByDirection && effectiveDir == WidgetDirectionFilter.DIR_1
            val manager = AppWidgetManager.getInstance(appContext)
            val layoutRes = if (isSquare) R.layout.widget_bus_map_square else R.layout.widget_bus_map
            val initialViews = RemoteViews(appContext.packageName, layoutRes).apply {
                setTextViewText(R.id.widget_line_badge, cleanLine)
                setInt(
                    R.id.widget_line_badge,
                    "setBackgroundResource",
                    if (useSecondaryBadge) palette.widgetSecondaryBadgeRes else palette.widgetPrimaryBadgeRes,
                )
                setTextColor(
                    R.id.widget_line_badge,
                    if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb,
                )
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
                Intent(appContext, BusMapWidgetProvider::class.java).apply { action = ACTION_WIDGET_REFRESH },
                flags,
            )
            if (existing == null) {
                schedulePeriodicUpdates(appContext, interval)
            }
        }

        fun schedulePeriodicUpdates(context: Context, interval: RefreshInterval) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val pi = buildPeriodicPendingIntent(appContext)
            alarmManager?.cancel(pi)

            val hasWidgets = hasAnyInstalledWidgets(appContext)
            if (interval == RefreshInterval.MANUAL || !hasWidgets) {
                WidgetRefreshJobScheduler.syncSchedule(appContext, interval, hasInstalledWidgets = hasWidgets)
                return
            }

            if (alarmManager != null) {
                val intervalMillis = interval.minutes * 60_000L
                val triggerAtMillis = SystemClock.elapsedRealtime() + intervalMillis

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
                } catch (e: Exception) {
                    Log.w(TAG, "Fallback AlarmManager.set: ${e.message}")
                    alarmManager.set(AlarmManager.ELAPSED_REALTIME, triggerAtMillis, pi)
                }
            }

            WidgetRefreshJobScheduler.syncSchedule(appContext, interval, hasInstalledWidgets = true)
        }

        fun cancelPeriodicUpdates(context: Context) {
            val appContext = context.applicationContext
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            alarmManager?.cancel(buildPeriodicPendingIntent(appContext))
            WidgetRefreshJobScheduler.cancel(appContext)
        }

        private fun buildPeriodicPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, BusMapWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
                putExtra(EXTRA_MANUAL_TAP, false)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            return PendingIntent.getBroadcast(context, PERIODIC_REQUEST_CODE, intent, flags)
        }


        fun isPinWidgetSupported(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val manager = AppWidgetManager.getInstance(context.applicationContext)
            return manager.isRequestPinAppWidgetSupported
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
                val callbackIntent = Intent(appContext, targetClass).apply {
                    action = ACTION_WIDGET_PINNED
                    putExtra(EXTRA_PINNED_LINE, effectiveConfig.lineCode)
                    putExtra(EXTRA_PINNED_DIRECTION, effectiveConfig.directionFilter.id)
                    effectiveConfig.cameraMode?.let { putExtra(EXTRA_PINNED_CAMERA_MODE, it.id) }
                    effectiveConfig.framingRadius?.let { putExtra(EXTRA_PINNED_RADIUS, it.id) }
                    effectiveConfig.anchorStopId?.let { putExtra(EXTRA_PINNED_ANCHOR_STOP, it) }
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
