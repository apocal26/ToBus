package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.model.DataSourceMode
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LiveFeedSnapshot
import com.example.data.model.RefreshInterval
import com.example.data.model.RoutePattern
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetFramingRadius
import com.example.data.model.WidgetMapConfig
import com.example.data.model.isTurinTramLine
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.data.network.DiagCategory
import com.example.data.network.DiagSeverity
import com.example.data.network.GtfsRtProtobufParser
import com.example.data.network.GttRealtimeRepository
import com.example.data.network.ToBusDiagnosticsLog
import com.example.data.preferences.ToBusPreferences
import com.example.map.TransitMapBitmapRenderer
import com.example.map.WidgetMapCameraAndScale
import com.example.util.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                    val bundle = fetchMultiLineWidgetDataFast(
                        context = appContext,
                        targetLines = targetLines,
                        useCachedOnly = false,
                    )
                    for (widgetId in appWidgetIds) {
                        val line = lineByWidget[widgetId].orEmpty()
                        val alreadyRendered = line.isNotEmpty() &&
                            prefs.getMapWidgetRenderedLine(widgetId).equals(line, ignoreCase = true)
                        updateSingleWidget(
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
                    val bundle = fetchMultiLineWidgetDataFast(
                        context = appContext,
                        targetLines = if (line.isNotEmpty()) setOf(line) else emptySet(),
                        useCachedOnly = useCached,
                    )
                    updateSingleWidget(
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
                            com.example.data.network.AppUpdateDownloader.cleanupOldUpdates(appContext)
                        }
                        refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = false)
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
                            updateConfiguredWidgetInternal(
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
                        refreshAllInstalledWidgets(appContext, showLoadingFeedback = manual, useCachedOnly = false)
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
        private const val TAG = "BusMapWidgetProvider"
        const val ACTION_WIDGET_REFRESH = "com.example.tobus.ACTION_WIDGET_REFRESH"
        const val ACTION_WIDGET_PINNED = "com.example.tobus.ACTION_WIDGET_PINNED"
        const val ACTION_OPEN_WIDGET_LINE = "com.example.tobus.ACTION_OPEN_WIDGET_LINE"
        const val EXTRA_OPEN_WIDGET_LINE = "extra_open_widget_line"
        const val EXTRA_PINNED_LINE = "extra_pinned_line"
        const val EXTRA_PINNED_DIRECTION = "extra_pinned_direction"
        const val EXTRA_PINNED_CAMERA_MODE = "extra_pinned_camera_mode"
        const val EXTRA_PINNED_RADIUS = "extra_pinned_radius"
        const val EXTRA_PINNED_ANCHOR_STOP = "extra_pinned_anchor_stop"
        const val EXTRA_IS_SQUARE = "extra_is_square"
        private const val EXTRA_MANUAL_TAP = "extra_manual_tap"
        private const val PERIODIC_REQUEST_CODE = 4041
        private const val PIN_CALLBACK_REQUEST_CODE_BASE = 5100
        private const val WIDGET_NETWORK_TIMEOUT_MS = 7_500L
        private const val WIDGET_RENDER_TIMEOUT_MS = 3_000L

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val widgetRefreshMutex = Mutex()
        @Volatile
        private var hasCompletedAutoRefresh: Boolean = false
        @Volatile
        private var lastAutoRefreshCompletedElapsedMs: Long = 0L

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

        private data class MultiLineWidgetFetchBundle(
            val snapshot: LiveFeedSnapshot?,
            val fetchFailed: Boolean,
            val patternsByLine: Map<String, List<RoutePattern>>,
        )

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
            refreshAllInstalledWidgets(
                context = context.applicationContext,
                showLoadingFeedback = showLoadingFeedback,
                useCachedOnly = useCachedOnly,
            )
        }

        fun requestUpdateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = false)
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
                refreshAllInstalledWidgets(appContext, showLoadingFeedback = false, useCachedOnly = true)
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
                updateConfiguredWidgetInternal(
                    context = appContext,
                    appWidgetId = appWidgetId,
                    isSquare = isSquare,
                    lineCode = cleanLine,
                )
            }
        }

        private suspend fun updateConfiguredWidgetInternal(
            context: Context,
            appWidgetId: Int,
            isSquare: Boolean,
            lineCode: String,
        ) = widgetRefreshMutex.withLock {
            val manager = AppWidgetManager.getInstance(context)
            val useCached = !isNetworkReadyForWidget(context)
            val bundle = fetchMultiLineWidgetDataFast(
                context = context,
                targetLines = setOf(lineCode),
                useCachedOnly = useCached,
            )
            updateSingleWidget(
                context = context,
                appWidgetManager = manager,
                appWidgetId = appWidgetId,
                isSquare = isSquare,
                configuredLine = lineCode,
                preloadedSnapshot = bundle.snapshot,
                preloadedPatterns = bundle.patternsByLine[lineCode],
                fetchFailed = bundle.fetchFailed,
                isManualOrInitial = true,
                useCachedOnly = useCached,
            )
        }

        private suspend fun fetchPatternsForLines(
            repo: GttRealtimeRepository,
            lines: Set<String>,
            snapshot: LiveFeedSnapshot?,
        ): Map<String, List<RoutePattern>> {
            if (lines.isEmpty()) return emptyMap()
            val activeTripsByLine = if (snapshot != null) {
                lines.associateWith { code ->
                    snapshot.allVehicles
                        .asSequence()
                        .filter {
                            it.lineCode.equals(code, ignoreCase = true) ||
                                it.rawRouteId.equals(code, ignoreCase = true)
                        }
                        .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
                        .toSet()
                }
            } else {
                emptyMap()
            }
            val loaded = withTimeoutOrNull(3_200L) {
                runSuspendCatching { repo.getFastRoutePatternsBatch(lines, activeTripsByLine) }.getOrDefault(emptyMap())
            }.orEmpty().toMutableMap()

            val missing = lines.filter { loaded[it].isNullOrEmpty() }
            if (missing.isNotEmpty()) {
                withTimeoutOrNull(2_500L) {
                    coroutineScope {
                        missing.map { code ->
                            async {
                                code to runSuspendCatching { repo.fetchRoutePatterns(code) }.getOrDefault(emptyList())
                            }
                        }.forEach { deferred ->
                            val (code, pats) = deferred.await()
                            if (pats.isNotEmpty()) loaded[code] = pats
                        }
                    }
                }
            }
            return loaded
        }

        private suspend fun fetchMultiLineWidgetDataFast(
            context: Context,
            targetLines: Set<String>,
            useCachedOnly: Boolean,
        ): MultiLineWidgetFetchBundle {
            val cleanLines = targetLines.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
            if (cleanLines.isEmpty()) {
                return MultiLineWidgetFetchBundle(
                    snapshot = null,
                    fetchFailed = false,
                    patternsByLine = emptyMap(),
                )
            }
            val settings = ToBusPreferences.getInstance(context).currentSettings()
            val repo = GttRealtimeRepository.getInstance(context)

            if (useCachedOnly) {
                val cached = repo.getLastCachedSnapshot()
                if (cached != null) {
                    val patternsByLine = fetchPatternsForLines(repo, cleanLines, cached)
                    return MultiLineWidgetFetchBundle(
                        snapshot = cached,
                        fetchFailed = false,
                        patternsByLine = patternsByLine,
                    )
                }
            }

            val primaryFocusLine = cleanLines.first()
            return coroutineScope {
                val feedDeferred = async {
                    val t0 = SystemClock.elapsedRealtime()
                    val first = withTimeoutOrNull(WIDGET_NETWORK_TIMEOUT_MS) {
                        repo.fetchLiveVehicles(
                            includeSecondaryFeeds = false,
                            widgetFastMode = true,
                            focusLine = primaryFocusLine,
                            dataSourceMode = settings.dataSourceMode,
                            includeAlerts = false,
                        )
                    }
                    if (first != null && first.isSuccess) {
                        first
                    } else {
                        // One fast cold-wake retry when connectivity just resumed and the first TLS socket dropped fast
                        val elapsed = SystemClock.elapsedRealtime() - t0
                        val remaining = (WIDGET_NETWORK_TIMEOUT_MS - elapsed - 600L)
                        if (remaining >= 2_500L && isNetworkReadyForWidget(context)) {
                            delay(600L)
                            withTimeoutOrNull(remaining) {
                                repo.fetchLiveVehicles(
                                    includeSecondaryFeeds = false,
                                    widgetFastMode = true,
                                    focusLine = primaryFocusLine,
                                    dataSourceMode = settings.dataSourceMode,
                                    includeAlerts = false,
                                )
                            } ?: first
                        } else {
                            first
                        }
                    }
                }
                // In MATO_LIVE-only mode, MaTO GraphQL is line-scoped; fetch additional pinned lines in parallel.
                val extraMatoDeferred = if (settings.dataSourceMode == DataSourceMode.MATO_LIVE && cleanLines.size > 1) {
                    cleanLines.drop(1).map { extraLine ->
                        async {
                            withTimeoutOrNull(4_000L) {
                                runSuspendCatching { repo.fetchLiveVehiclesForSingleLine(extraLine) }.getOrDefault(emptyList())
                            }.orEmpty()
                        }
                    }
                } else {
                    emptyList()
                }
                val patternsDeferred = async {
                    fetchPatternsForLines(repo, cleanLines, repo.getLastCachedSnapshot())
                }
                val feedRes = feedDeferred.await()
                val extraMatoVehicles = extraMatoDeferred.flatMap { it.await() }
                val patternsByLine = patternsDeferred.await()
                val baseSnapshot = feedRes?.getOrNull() ?: repo.getLastCachedSnapshot()
                val mergedSnapshot = if (baseSnapshot != null && extraMatoVehicles.isNotEmpty()) {
                    val mergedAll = GttRealtimeRepository.mergeMultiSourceVehicles(
                        matoVehicles = extraMatoVehicles,
                        gttVehicles = baseSnapshot.allVehicles,
                        busOneVehicles = emptyList(),
                        nowMillis = System.currentTimeMillis(),
                    )
                    baseSnapshot.copy(allVehicles = mergedAll)
                } else {
                    baseSnapshot
                }
                val failed = feedRes == null || feedRes.isFailure
                MultiLineWidgetFetchBundle(
                    snapshot = mergedSnapshot,
                    fetchFailed = failed,
                    patternsByLine = patternsByLine,
                )
            }
        }

        private suspend fun refreshAllInstalledWidgets(
            context: Context,
            showLoadingFeedback: Boolean,
            useCachedOnly: Boolean,
        ) = widgetRefreshMutex.withLock {
            val manager = AppWidgetManager.getInstance(context)
            val wideIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetProvider::class.java))
            val squareIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetSquareProvider::class.java))
            val stopIds = manager.getAppWidgetIds(ComponentName(context, StopArrivalsWidgetProvider::class.java))
            val alertIds = manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java))
            if (wideIds.isEmpty() && squareIds.isEmpty() && stopIds.isEmpty() && alertIds.isEmpty()) return@withLock

            val prefs = ToBusPreferences.getInstance(context)
            val wideLines = wideIds.associateWith { resolveLineForWidget(prefs, it) }
            val squareLines = squareIds.associateWith { resolveLineForWidget(prefs, it) }
            val allMapLines = wideLines + squareLines
            val distinctMapLines = allMapLines.values.filter { it.isNotEmpty() }.toSet()
            val allMapAlreadyRendered = allMapLines.isNotEmpty() && allMapLines.all { (id, line) ->
                line.isNotEmpty() && prefs.getMapWidgetRenderedLine(id).equals(line, ignoreCase = true)
            }

            // Coalesce back-to-back automatic ticks (e.g. AlarmManager + JobScheduler firing within seconds)
            // when all map widgets already have a rendered line and no manual tap/explicit refresh occurred.
            if (!useCachedOnly && !showLoadingFeedback && hasCompletedAutoRefresh) {
                val sinceLastAutoMs = SystemClock.elapsedRealtime() - lastAutoRefreshCompletedElapsedMs
                if (sinceLastAutoMs in 0L..7_999L && (allMapAlreadyRendered || allMapLines.isEmpty())) {
                    return@withLock
                }
            }

            // Standby / Doze guard: when an automatic background tick fires while offline or in deep Doze,
            // NEVER overwrite healthy Home Screen widgets with "Offline" or 0 buses — schedule a network-aware
            // one-shot retry job so widgets refresh the instant Wi-Fi/5G reconnects.
            if (!useCachedOnly && !showLoadingFeedback && !isNetworkReadyForWidget(context)) {
                WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
                if (allMapAlreadyRendered || allMapLines.isEmpty()) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Map refresh skip standby/offline (${distinctMapLines.joinToString(",")})",
                        detail = "netReady=false alreadyRendered=true -> JobScheduler retry",
                        severity = DiagSeverity.INFO,
                    )
                    return@withLock
                }
            }

            if (!useCachedOnly) {
                prefs.setLastWidgetRefreshAttemptMillis(System.currentTimeMillis())
            }

            if (showLoadingFeedback) {
                wideIds.forEach { id ->
                    val loading = RemoteViews(context.packageName, R.layout.widget_bus_map)
                    loading.setTextViewText(R.id.widget_status_text, tr("Aggiorno…", "Updating…"))
                    manager.partiallyUpdateAppWidget(id, loading)
                }
                squareIds.forEach { id ->
                    val loading = RemoteViews(context.packageName, R.layout.widget_bus_map_square)
                    loading.setTextViewText(R.id.widget_status_text, "…")
                    manager.partiallyUpdateAppWidget(id, loading)
                }
            }

            // Refresh Map, Stop Arrivals, and Favorite Alerts widgets IN PARALLEL inside Android's
            // 10s BroadcastReceiver budget so a slow endpoint on one widget never starves the others.
            val hasMapWidgets = wideIds.isNotEmpty() || squareIds.isNotEmpty()
            withTimeoutOrNull(9_000L) {
                coroutineScope {
                    val mapJob = if (hasMapWidgets) {
                        async {
                            val bundle = fetchMultiLineWidgetDataFast(
                                context = context,
                                targetLines = distinctMapLines,
                                useCachedOnly = useCachedOnly,
                            )
                            for (id in wideIds) {
                                val line = wideLines[id].orEmpty()
                                val alreadyRendered = line.isNotEmpty() &&
                                    prefs.getMapWidgetRenderedLine(id).equals(line, ignoreCase = true)
                                updateSingleWidget(
                                    context = context,
                                    appWidgetManager = manager,
                                    appWidgetId = id,
                                    isSquare = false,
                                    configuredLine = line,
                                    preloadedSnapshot = bundle.snapshot,
                                    preloadedPatterns = bundle.patternsByLine[line],
                                    fetchFailed = bundle.fetchFailed,
                                    isManualOrInitial = showLoadingFeedback || !alreadyRendered,
                                    useCachedOnly = useCachedOnly,
                                )
                            }
                            for (id in squareIds) {
                                val line = squareLines[id].orEmpty()
                                val alreadyRendered = line.isNotEmpty() &&
                                    prefs.getMapWidgetRenderedLine(id).equals(line, ignoreCase = true)
                                updateSingleWidget(
                                    context = context,
                                    appWidgetManager = manager,
                                    appWidgetId = id,
                                    isSquare = true,
                                    configuredLine = line,
                                    preloadedSnapshot = bundle.snapshot,
                                    preloadedPatterns = bundle.patternsByLine[line],
                                    fetchFailed = bundle.fetchFailed,
                                    isManualOrInitial = showLoadingFeedback || !alreadyRendered,
                                    useCachedOnly = useCachedOnly,
                                )
                            }
                        }
                    } else {
                        null
                    }
                    val stopsJob = if (stopIds.isNotEmpty()) {
                        async {
                            StopArrivalsWidgetProvider.refreshAllStopWidgets(
                                context,
                                showLoading = showLoadingFeedback,
                            )
                        }
                    } else {
                        null
                    }
                    val alertsJob = if (alertIds.isNotEmpty()) {
                        async {
                            val cachedAlerts = if (useCachedOnly) {
                                GttRealtimeRepository.getInstance(context).getLastCachedSnapshot()?.alerts
                            } else {
                                null
                            }
                            FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(
                                context = context,
                                showLoading = showLoadingFeedback,
                                preloadedAlerts = cachedAlerts,
                            )
                        }
                    } else {
                        null
                    }
                    mapJob?.await()
                    stopsJob?.await()
                    alertsJob?.await()
                }
            }
            if (!useCachedOnly) {
                lastAutoRefreshCompletedElapsedMs = SystemClock.elapsedRealtime()
                hasCompletedAutoRefresh = true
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

        private suspend fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            providedOptions: Bundle? = null,
            isSquare: Boolean = false,
            configuredLine: String? = null,
            preloadedSnapshot: LiveFeedSnapshot? = null,
            preloadedPatterns: List<RoutePattern>? = null,
            fetchFailed: Boolean = false,
            isManualOrInitial: Boolean = false,
            useCachedOnly: Boolean = false,
        ) {
            val prefs = ToBusPreferences.getInstance(context)
            val settings = prefs.currentSettings()
            val repo = GttRealtimeRepository.getInstance(context)

            val options = providedOptions ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
            val density = context.resources.displayMetrics.density.coerceIn(2.0f, 3.0f)
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            val defaultW = if (isSquare) 160 else 300
            val defaultH = if (isSquare) 160 else 170
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defaultW).coerceAtLeast(110)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW).coerceAtLeast(minW)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defaultH).coerceAtLeast(110)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH).coerceAtLeast(minH)

            // Match the REAL displayed aspect ratio for the current orientation so ImageView centerCrop NEVER slices off the route!
            var targetDpW = if (isLandscape) maxW else minW
            var targetDpH = if (isLandscape) minH else maxH

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                if (!sizes.isNullOrEmpty()) {
                    val chosen = if (isLandscape) {
                        sizes.maxByOrNull { it.width }
                    } else {
                        sizes.minByOrNull { it.width }
                    }
                    if (chosen != null && chosen.width >= 90f && chosen.height >= 90f) {
                        targetDpW = chosen.width.toInt()
                        targetDpH = chosen.height.toInt()
                    }
                }
            }

            targetDpW = targetDpW.coerceIn(120, 560)
            targetDpH = targetDpH.coerceIn(120, 480)
            val compactVisual = isSquare || (targetDpW <= 200 && targetDpH <= 210)

            // Render at crisp HiDPI (2.5x–3x) while respecting RemoteViews Binder IPC pixel budget (~850k px = ~3.4MB)
            val desiredScale = if (compactVisual) {
                maxOf(density, 580f / minOf(targetDpW, targetDpH).toFloat()).coerceAtMost(3.5f)
            } else {
                density.coerceIn(2.25f, 3.0f)
            }
            var bitmapW = (targetDpW * desiredScale).toInt().coerceAtLeast(360)
            var bitmapH = (targetDpH * desiredScale).toInt().coerceAtLeast(320)
            val maxPixels = 850_000.0
            val totalPixels = bitmapW.toDouble() * bitmapH.toDouble()
            val effectiveDensity = if (totalPixels > maxPixels) {
                val factor = kotlin.math.sqrt(maxPixels / totalPixels)
                bitmapW = (bitmapW * factor).toInt().coerceAtLeast(320)
                bitmapH = (bitmapH * factor).toInt().coerceAtLeast(280)
                (desiredScale * factor).toFloat()
            } else {
                desiredScale
            }
            val renderDensity = effectiveDensity.coerceIn(1.75f, 3.0f)

            val resolvedConfig = resolveConfigForWidget(prefs, appWidgetId)
            val lineCode = configuredLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                ?: resolvedConfig.lineCode
            val effectiveWidgetConfig = if (resolvedConfig.lineCode.equals(lineCode, ignoreCase = true)) {
                resolvedConfig
            } else {
                WidgetMapConfig(lineCode = lineCode)
            }
            val effectiveDirection = effectiveWidgetConfig.directionFilter
            val effectiveCameraMode = effectiveWidgetConfig.cameraMode ?: settings.cameraMode
            val effectiveSettings = settings.copy(selectedLine = lineCode)
            val snapshot: LiveFeedSnapshot?
            val failed: Boolean
            val patterns: List<RoutePattern>
            if (lineCode.isEmpty()) {
                snapshot = null
                failed = false
                patterns = emptyList()
            } else if (preloadedSnapshot != null || fetchFailed) {
                snapshot = preloadedSnapshot ?: repo.getLastCachedSnapshot()
                failed = fetchFailed
                patterns = preloadedPatterns ?: withTimeoutOrNull(2_500L) {
                    runSuspendCatching { repo.fetchRoutePatterns(lineCode) }
                        .getOrDefault(emptyList())
                }.orEmpty()
            } else {
                val bundle = fetchMultiLineWidgetDataFast(
                    context = context,
                    targetLines = setOf(lineCode),
                    useCachedOnly = false,
                )
                snapshot = bundle.snapshot
                failed = bundle.fetchFailed
                patterns = bundle.patternsByLine[lineCode].orEmpty()
            }

            var vehicles = if (lineCode.isEmpty()) {
                emptyList()
            } else {
                snapshot?.allVehicles?.filter {
                    it.lineCode.equals(lineCode, ignoreCase = true) ||
                        it.rawRouteId.equals(lineCode, ignoreCase = true)
                }.orEmpty()
            }
            var effectiveTimestampMillis: Long? = snapshot?.fetchedAtMillis
            var usedDiskCacheFallback = false

            // Fall back to fresh (<5 min) disk cache when all live feeds failed/timed out OR when
            // AUTO mode got 0 vehicles while both official GTFS-RT feeds timed out (e.g. MQTT only
            // held another line). Never resurrect cached buses when healthy official feeds confirmed 0!
            val onlineSourceCount = snapshot?.sourceStatuses?.count { it.isOnline } ?: 0
            val alreadyRenderedThisLine = lineCode.isNotEmpty() &&
                prefs.getMapWidgetRenderedLine(appWidgetId).equals(lineCode, ignoreCase = true)
            val partialOfficialTimeoutPre = lineCode.isNotEmpty() &&
                settings.dataSourceMode == DataSourceMode.AUTO &&
                snapshot != null &&
                !snapshot.healthyOfficialGtfsOnline
            if (vehicles.isEmpty() && (failed || snapshot == null || onlineSourceCount == 0 || partialOfficialTimeoutPre)) {
                val diskCached = repo.loadFreshWidgetLineVehicles(lineCode)
                if (diskCached != null) {
                    effectiveTimestampMillis = diskCached.first
                    vehicles = diskCached.second
                    usedDiskCacheFallback = true
                }
            }

            // Standby/partial-timeout protection:
            // If an automatic background tick failed completely OR in AUTO mode both official GTFS-RT feeds
            // timed out leaving 0 buses, NEVER clobber a healthy rendered widget with "Offline" or "Nessun mezzo".
            // Schedule a network-constrained one-shot retry job so the widget updates cleanly once stable.
            val totalBackgroundFailure = lineCode.isNotEmpty() &&
                (failed || snapshot == null || onlineSourceCount == 0) &&
                !usedDiskCacheFallback
            val partialOfficialTimeoutZero = partialOfficialTimeoutPre &&
                vehicles.isEmpty() &&
                !usedDiskCacheFallback
            if (totalBackgroundFailure || partialOfficialTimeoutZero) {
                WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
                if (!isManualOrInitial && alreadyRenderedThisLine) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Map #$appWidgetId preserva UI precedente (L.$lineCode)",
                        detail = "totalFail=$totalBackgroundFailure partialOfficialZero=$partialOfficialTimeoutZero onlineSrc=$onlineSourceCount officialOk=${snapshot?.healthyOfficialGtfsOnline ?: false} -> JobScheduler retry",
                        severity = DiagSeverity.WARN,
                    )
                    return
                }
            }

            val favorites = prefs.currentFavoriteStops()
            val nowMillis = System.currentTimeMillis()
            val rawLineCount = vehicles.size
            val ghostAudit = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
                vehicles = vehicles,
                routePatterns = patterns,
                nowMillis = nowMillis,
                healthyOfficialGtfsOnline = snapshot?.healthyOfficialGtfsOnline ?: false,
            )
            vehicles = ghostAudit.kept
            // Persist the pattern-filtered live result back to widget disk cache (fixes race where
            // repository saved before patterns hydrated RAM after process death) and clear retry job.
            if (lineCode.isNotEmpty() && !useCachedOnly && !failed && snapshot != null && onlineSourceCount > 0 && !usedDiskCacheFallback) {
                val confirmedEmpty = vehicles.isEmpty() &&
                    (snapshot.healthyOfficialGtfsOnline || settings.dataSourceMode == DataSourceMode.MATO_LIVE)
                if (vehicles.isNotEmpty() || confirmedEmpty) {
                    repo.saveWidgetLineVehiclesCache(
                        lineCode = lineCode,
                        fetchedAtMillis = snapshot.fetchedAtMillis.takeIf { it > 0L } ?: nowMillis,
                        vehicles = vehicles,
                        confirmedEmpty = confirmedEmpty,
                    )
                    prefs.setMapWidgetRenderedLine(appWidgetId, lineCode)
                    prefs.setLastWidgetSuccessMillis(nowMillis)
                    WidgetRefreshJobScheduler.cancelNetworkRetry(context)
                }
            } else if (lineCode.isNotEmpty() && useCachedOnly && snapshot != null) {
                prefs.setMapWidgetRenderedLine(appWidgetId, lineCode)
            }
            val uiHiddenDetails = ArrayList<String>()
            if (settings.hideInactiveInWidget) {
                vehicles.forEach { bus ->
                    val health = GttFleetAnalyzer.assess(bus, patterns, nowMillis)
                    if (health.isInDepot || health.showBlockedWarningOnMap) {
                        val why = if (health.isInDepot) "depot" else "blockedWarn"
                        uiHiddenDetails.add("#${bus.vehicleId}:$why")
                    }
                }
            }
            val displayedVehicles = WidgetMapCameraAndScale.filterVehiclesForWidget(
                vehicles = vehicles,
                routePatterns = patterns,
                hideInactive = settings.hideInactiveInWidget,
                directionFilter = effectiveDirection,
                nowMillis = nowMillis,
            )
            val displayedVehiclesCount = displayedVehicles.size
            val widgetUserLocation = if (effectiveCameraMode == WidgetCameraMode.AROUND_ME) {
                WidgetMapCameraAndScale.resolveBestLastKnownTurinLocation(context, prefs, nowMillis)
            } else {
                null
            }
            val triggerTag = when {
                useCachedOnly -> "app_sync"
                isManualOrInitial -> "manual/init"
                else -> "auto"
            }
            val dropDetail = if (ghostAudit.dropped.isNotEmpty()) {
                " ghostDrop=[${ghostAudit.dropped.joinToString(",") { (b, r) -> "#${b.vehicleId}:$r" }}]"
            } else {
                ""
            }
            val uiHideDetail = if (uiHiddenDetails.isNotEmpty()) {
                " uiHide=[${uiHiddenDetails.joinToString(",")}]"
            } else {
                ""
            }
            ToBusDiagnosticsLog.record(
                category = DiagCategory.WIDGET,
                message = "Map #$appWidgetId L.${lineCode.ifEmpty { "-" }} [$triggerTag${if (compactVisual) ",sq" else ",wide"},${effectiveDirection.id},${effectiveCameraMode.id}] → $displayedVehiclesCount mezzi",
                detail = "raw=$rawLineCount kept=${vehicles.size} shown=$displayedVehiclesCount onlineSrc=$onlineSourceCount officialOk=${snapshot?.healthyOfficialGtfsOnline ?: false} fail=$failed diskCache=$usedDiskCacheFallback pat=${patterns.size}$dropDetail$uiHideDetail",
                severity = if (failed && !usedDiskCacheFallback) DiagSeverity.WARN else DiagSeverity.OK,
                timestampMillis = nowMillis,
            )

            val mapBitmap = withTimeoutOrNull(WIDGET_RENDER_TIMEOUT_MS) {
                runSuspendCatching {
                    TransitMapBitmapRenderer.renderWidgetMap(
                        context = context,
                        widthPx = bitmapW,
                        heightPx = bitmapH,
                        density = renderDensity,
                        settings = effectiveSettings,
                        vehicles = vehicles,
                        routePatterns = patterns,
                        favoriteStops = favorites,
                        isCompactSquare = compactVisual,
                        widgetConfig = effectiveWidgetConfig,
                        userLocation = widgetUserLocation,
                    )
                }.getOrNull()
            }

            val layoutRes = if (compactVisual) R.layout.widget_bus_map_square else R.layout.widget_bus_map
            val views = RemoteViews(context.packageName, layoutRes)

            if (mapBitmap != null) {
                views.setImageViewBitmap(R.id.widget_map_image, mapBitmap)
            }

            val palette = settings.routeColorPalette
            val useSecondaryBadge = settings.colorByDirection && effectiveDirection == WidgetDirectionFilter.DIR_1
            views.setTextViewText(R.id.widget_line_badge, lineCode.ifEmpty { "—" })
            views.setInt(
                R.id.widget_line_badge,
                "setBackgroundResource",
                if (useSecondaryBadge) palette.widgetSecondaryBadgeRes else palette.widgetPrimaryBadgeRes,
            )
            views.setTextColor(
                R.id.widget_line_badge,
                if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb,
            )

            val isNonLiveLine = GtfsRtProtobufParser.isNonLiveTrackedLine(lineCode)
            val isTramLine = isTurinTramLine(lineCode)
            val filteredTerminusShort = effectiveDirection.directionId?.let { dirId ->
                patterns.firstOrNull { it.directionId == dirId }
                    ?.terminusName()
                    ?.let(::shortTurinPlaceName)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { name -> if (name.length > 16) name.take(15).trimEnd() + "…" else name }
            }
            val baseStatusLabel = when {
                lineCode.isEmpty() -> if (compactVisual) "—" else tr("Scegli linea", "Choose line")
                failed && snapshot == null && !usedDiskCacheFallback -> tr("Offline", "Offline")
                compactVisual -> if (isNonLiveLine && displayedVehiclesCount == 0) "M1" else "$displayedVehiclesCount"
                isNonLiveLine && displayedVehiclesCount == 0 -> tr("Orari stimati", "Scheduled")
                isTramLine && displayedVehiclesCount == 0 -> tr("Nessun tram", "No trams")
                isTramLine && displayedVehiclesCount == 1 -> tr("1 tram", "1 tram")
                isTramLine -> "$displayedVehiclesCount ${tr("tram", "trams")}"
                displayedVehiclesCount == 0 -> tr("Nessun mezzo", "No buses")
                displayedVehiclesCount == 1 -> tr("1 mezzo", "1 bus")
                else -> "$displayedVehiclesCount ${tr("mezzi", "buses")}"
            }
            val statusLabel = if (!compactVisual && filteredTerminusShort != null && lineCode.isNotEmpty() && !(failed && snapshot == null && !usedDiskCacheFallback)) {
                "$baseStatusLabel · → $filteredTerminusShort"
            } else {
                baseStatusLabel
            }
            views.setTextViewText(R.id.widget_status_text, statusLabel)

            val timeFormat = SimpleDateFormat("HH:mm", Locale.ITALY)
            val timestampText = if (effectiveTimestampMillis != null) {
                timeFormat.format(Date(effectiveTimestampMillis))
            } else {
                "--:--"
            }
            views.setTextViewText(R.id.widget_time_pill, timestampText)

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_WIDGET_LINE
                data = Uri.parse("tobus://widget/$appWidgetId/${Uri.encode(lineCode)}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (lineCode.isNotEmpty()) {
                    putExtra(EXTRA_OPEN_WIDGET_LINE, lineCode)
                }
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_map_image, openPending)
            views.setOnClickPendingIntent(R.id.widget_header_pill, openPending)

            val refreshIntent = Intent(context, BusMapWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_REFRESH
                putExtra(EXTRA_MANUAL_TAP, true)
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                appWidgetId + 1000,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            try {
                appWidgetManager.updateAppWidget(appWidgetId, views)
            } catch (e: Exception) {
                Log.e(TAG, "Errore aggiornamento widget $appWidgetId: ${e.message}")
            }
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
