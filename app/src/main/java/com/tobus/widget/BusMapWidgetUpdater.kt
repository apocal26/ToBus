package com.tobus.widget

import com.tobus.data.preferences.getMapWidgetRenderedLine
import com.tobus.data.preferences.getMapWidgetShownDataMillis
import com.tobus.data.preferences.setLastWidgetRefreshAttemptMillis
import com.tobus.data.preferences.setLastWidgetSuccessMillis
import com.tobus.data.preferences.setMapWidgetRenderedLine
import com.tobus.data.preferences.setMapWidgetShownDataMillis
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.EXTRA_OPEN_WIDGET_LINE
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.transit.RoutePattern
import com.tobus.core.isTurinTramLine
import com.tobus.data.model.transit.officialFeedsUnreachable
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.core.GttIdentifiers
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.map.TransitMapBitmapRenderer
import com.tobus.map.WidgetMapCameraAndScale
import java.util.Date
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

    internal data class MultiLineWidgetFetchBundle(
        val snapshot: LiveFeedSnapshot?,
        val fetchFailed: Boolean,
        val patternsByLine: Map<String, List<RoutePattern>>,
    )

internal object BusMapWidgetUpdater {

    internal suspend fun updateConfiguredWidgetInternal(
        context: Context,
        appWidgetId: Int,
        isSquare: Boolean,
        lineCode: String,
    ) = BusMapWidgetProvider.widgetRefreshMutex.withLock {
        val manager = AppWidgetManager.getInstance(context)
        val useCached = !BusMapWidgetProvider.isNetworkReadyForWidget(context)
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

    internal suspend fun fetchMultiLineWidgetDataFast(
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
            } else if (!BusMapWidgetProvider.isNetworkReadyForWidget(context)) {
                val patternsByLine = fetchPatternsForLines(repo, cleanLines, null)
                return MultiLineWidgetFetchBundle(
                    snapshot = null,
                    fetchFailed = true,
                    patternsByLine = patternsByLine,
                )
            }
        }

        val primaryFocusLine = cleanLines.first()
        return coroutineScope {
            val feedDeferred = async {
                val t0 = SystemClock.elapsedRealtime()
                val first = withTimeoutOrNull(BusMapWidgetProvider.WIDGET_NETWORK_TIMEOUT_MS) {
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
                    val remaining = (BusMapWidgetProvider.WIDGET_NETWORK_TIMEOUT_MS - elapsed - 600L)
                    if (remaining >= 2_500L && BusMapWidgetProvider.isNetworkReadyForWidget(context)) {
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

    /** Two missed refreshes at the usual 5 minutes: a single hiccup must not change the widget. */
    private const val OUTDATED_AFTER_MS = 10L * 60_000L

    internal fun isMapOutdated(shownDataMillis: Long, nowMillis: Long): Boolean =
        shownDataMillis > 0L && nowMillis - shownDataMillis > OUTDATED_AFTER_MS

    /** The green dot means "live": not next to "Offline", as after a restart without network, nor next to old data. */
    /** Green only with a vehicle in service: it was lit beside "2 fuori linea", "Nessun tram" and the metro's "Orari stimati". */
    internal fun liveDotVisibility(isOffline: Boolean, isOutdated: Boolean, activeCount: Int): Int =
        if (isOffline || isOutdated || activeCount == 0) View.GONE else View.VISIBLE

    private fun outdatedLabel(numberOnly: Boolean): String =
        if (numberOnly) tr("N/D", "N/A") else tr("Non aggiornato", "Not updated")

    /**
     * When a refresh gets nothing the map stays as it is, with the time of its data. After a while its green dot and
     * "6 tram" are no longer true though: offline, or all night while the GTT feed is empty, they stayed for hours.
     * The next successful refresh draws the whole widget again and brings them back.
     */
    internal fun markIfOutdated(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        isSquare: Boolean,
    ) {
        val views = outdatedViews(context, manager, appWidgetId, isSquare, System.currentTimeMillis()) ?: return
        runCatching { manager.partiallyUpdateAppWidget(appWidgetId, views) }
    }

    /** The changes for [markIfOutdated], or null when the widget can stay as it is. */
    internal fun outdatedViews(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        isSquare: Boolean,
        nowMillis: Long,
    ): RemoteViews? {
        val prefs = ToBusPreferences.getInstance(context)
        if (!isMapOutdated(prefs.getMapWidgetShownDataMillis(appWidgetId), nowMillis)) return null
        // The metro shows timetable data, which does not age like positions do
        if (GttIdentifiers.isNonLiveTrackedLine(prefs.getMapWidgetRenderedLine(appWidgetId))) return null
        val (widthDp, _, compactVisual) = resolveWidgetTargetDpAndCompact(
            options = manager.getAppWidgetOptions(appWidgetId),
            isSquare = isSquare,
            isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
        )
        // Same layout as the widget on screen, or Android refuses the partial update
        val views = RemoteViews(
            context.packageName,
            if (compactVisual) R.layout.widget_bus_map_square else R.layout.widget_bus_map,
        )
        views.setViewVisibility(R.id.widget_live_dot, View.GONE)
        views.setTextViewText(
            R.id.widget_status_text,
            outdatedLabel(numberOnly = compactVisual || widthDp < WidgetMapCameraAndScale.MIN_WIDTH_FOR_STATUS_TEXT_DP),
        )
        return views
    }

    private fun resolveWidgetTargetDpAndCompact(
        options: android.os.Bundle,
        isSquare: Boolean,
        isLandscape: Boolean,
    ): Triple<Int, Int, Boolean> {
        val defaultW = if (isSquare) 160 else 300
        val defaultH = if (isSquare) 160 else 170
        val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, defaultW).coerceAtLeast(110)
        val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW).coerceAtLeast(minW)
        val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, defaultH).coerceAtLeast(110)
        val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH).coerceAtLeast(minH)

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

        val clampedW = targetDpW.coerceIn(120, 560)
        val clampedH = targetDpH.coerceIn(120, 480)
        val compactVisual = isSquare || (clampedW <= 200 && clampedH <= 210)
        return Triple(clampedW, clampedH, compactVisual)
    }

    internal suspend fun refreshAllInstalledWidgets(
        context: Context,
        showLoadingFeedback: Boolean,
        useCachedOnly: Boolean,
        timeoutMs: Long = 7_500L,
        forceThemeSync: Boolean = false,
    ) = BusMapWidgetProvider.widgetRefreshMutex.withLock {
        val manager = AppWidgetManager.getInstance(context)
        val wideIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetProvider::class.java))
        val squareIds = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetSquareProvider::class.java))
        val stopIds = manager.getAppWidgetIds(ComponentName(context, StopArrivalsWidgetProvider::class.java))
        val alertIds = manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java))
        if (wideIds.isEmpty() && squareIds.isEmpty() && stopIds.isEmpty() && alertIds.isEmpty()) return@withLock

        val prefs = ToBusPreferences.getInstance(context)
        val wideLines = wideIds.associateWith { BusMapWidgetProvider.resolveLineForWidget(prefs, it) }
        val squareLines = squareIds.associateWith { BusMapWidgetProvider.resolveLineForWidget(prefs, it) }
        val allMapLines = wideLines + squareLines
        val distinctMapLines = allMapLines.values.filter { it.isNotEmpty() }.toSet()
        val allMapAlreadyRendered = allMapLines.isNotEmpty() && allMapLines.all { (id, line) ->
            line.isNotEmpty() && prefs.getMapWidgetRenderedLine(id).equals(line, ignoreCase = true)
        }

        // Coalesce back-to-back automatic ticks (e.g. AlarmManager + JobScheduler firing within seconds)
        // when all map widgets already have a rendered line and no manual tap/explicit refresh occurred.
        if (!useCachedOnly && !showLoadingFeedback && BusMapWidgetProvider.hasCompletedAutoRefresh) {
            val sinceLastAutoMs = SystemClock.elapsedRealtime() - BusMapWidgetProvider.lastAutoRefreshCompletedElapsedMs
            if (sinceLastAutoMs in 0L..7_999L && (allMapAlreadyRendered || allMapLines.isEmpty())) {
                return@withLock
            }
        }

        // Standby / Doze guard: when an automatic background tick fires while offline or in deep Doze,
        // NEVER overwrite healthy Home Screen widgets with "Offline" or 0 buses — schedule a network-aware
        // one-shot retry job so widgets refresh the instant Wi-Fi/5G reconnects.
        if (!useCachedOnly && !showLoadingFeedback && !BusMapWidgetProvider.isNetworkReadyForWidget(context)) {
            WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
            if (allMapAlreadyRendered || allMapLines.isEmpty()) {
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.WIDGET,
                    message = "Map refresh skip standby/offline (${distinctMapLines.joinToString(",")})",
                    detail = "netReady=false alreadyRendered=true -> JobScheduler retry",
                    severity = DiagSeverity.INFO,
                )
                // The map can stay as it is (it shows its own time) but not look live; minutes on stop boards cannot.
                wideIds.forEach { markIfOutdated(context, manager, it, isSquare = false) }
                squareIds.forEach { markIfOutdated(context, manager, it, isSquare = true) }
                if (stopIds.isNotEmpty()) StopArrivalsWidgetProvider.redrawSavedBoards(context)
                // Without network this only drops the alerts that have ended.
                if (alertIds.isNotEmpty()) FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(context, showLoading = false)
                return@withLock
            }
        }

        if (!useCachedOnly) {
            prefs.setLastWidgetRefreshAttemptMillis(System.currentTimeMillis())
        }

        if (showLoadingFeedback) {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            wideIds.forEach { id ->
                val (_, _, compactVisual) = resolveWidgetTargetDpAndCompact(
                    options = manager.getAppWidgetOptions(id),
                    isSquare = false,
                    isLandscape = isLandscape,
                )
                val loading = RemoteViews(
                    context.packageName,
                    if (compactVisual) R.layout.widget_bus_map_square else R.layout.widget_bus_map,
                )
                loading.setTextViewText(
                    R.id.widget_status_text,
                    if (compactVisual) "…" else tr("Aggiorno…", "Updating…"),
                )
                manager.partiallyUpdateAppWidget(id, loading)
            }
            squareIds.forEach { id ->
                val loading = RemoteViews(context.packageName, R.layout.widget_bus_map_square)
                loading.setTextViewText(R.id.widget_status_text, "…")
                manager.partiallyUpdateAppWidget(id, loading)
            }
        }

        // Refresh Map, Stop Arrivals, and Favorite Alerts widgets IN PARALLEL inside the caller's
        // timeout budget so a slow endpoint on one widget never starves the others or triggers ANR.
        val hasMapWidgets = wideIds.isNotEmpty() || squareIds.isNotEmpty()
        withTimeoutOrNull(timeoutMs) {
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
                                forceThemeSync = forceThemeSync,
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
                                forceThemeSync = forceThemeSync,
                            )
                        }
                    }
                } else {
                    null
                }
                val stopsJob = if (stopIds.isNotEmpty()) {
                    async {
                        StopArrivalsWidgetProvider.refreshAllStopWidgets(
                            context = context,
                            showLoading = showLoadingFeedback,
                            useCachedOnly = useCachedOnly,
                            forceThemeSync = forceThemeSync,
                        )
                    }
                } else {
                    null
                }
                val alertsJob = if (alertIds.isNotEmpty()) {
                    async {
                        val cachedAlerts = if (useCachedOnly) {
                            GttRealtimeRepository.getInstance(context).lastKnownAlertsOrNull()
                        } else {
                            null
                        }
                        FavoriteAlertsWidgetProvider.refreshAllAlertWidgets(
                            context = context,
                            showLoading = showLoadingFeedback,
                            preloadedAlerts = cachedAlerts,
                            useCachedOnly = useCachedOnly,
                            forceThemeSync = forceThemeSync,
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
            BusMapWidgetProvider.lastAutoRefreshCompletedElapsedMs = SystemClock.elapsedRealtime()
            BusMapWidgetProvider.hasCompletedAutoRefresh = true
        }
    }

    internal suspend fun updateSingleWidget(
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
        forceThemeSync: Boolean = false,
    ) {
        val prefs = ToBusPreferences.getInstance(context)
        val settings = prefs.currentSettings()
        val repo = GttRealtimeRepository.getInstance(context)

        val options = providedOptions ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
        val density = context.resources.displayMetrics.density.coerceIn(2.0f, 3.0f)
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        val (targetDpW, targetDpH, compactVisual) = resolveWidgetTargetDpAndCompact(
            options = options,
            isSquare = isSquare,
            isLandscape = isLandscape,
        )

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

        val resolvedConfig = BusMapWidgetProvider.resolveConfigForWidget(prefs, appWidgetId)
        val lineCode = configuredLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            ?: resolvedConfig.lineCode
        val effectiveWidgetConfig = if (resolvedConfig.lineCode.equals(lineCode, ignoreCase = true)) {
            resolvedConfig
        } else {
            WidgetMapConfig(lineCode = lineCode)
        }
        val effectiveDirection = effectiveWidgetConfig.directionFilter
        val effectiveCameraMode = effectiveWidgetConfig.cameraMode ?: WidgetCameraMode.AUTO_FIT_BUSES
        val effectiveSettings = settings.copy(selectedLine = lineCode)
        val snapshot: LiveFeedSnapshot?
        val failed: Boolean
        var patterns: List<RoutePattern>
        if (lineCode.isEmpty()) {
            snapshot = null
            failed = false
            patterns = emptyList()
        } else if (preloadedSnapshot != null || fetchFailed) {
            snapshot = preloadedSnapshot ?: repo.getLastCachedSnapshot()
            failed = fetchFailed
            val preloadedTrips = snapshot?.allVehicles
                ?.asSequence()
                ?.filter {
                    it.lineCode.equals(lineCode, ignoreCase = true) ||
                        it.rawRouteId.equals(lineCode, ignoreCase = true)
                }
                ?.mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
                ?.toSet()
                .orEmpty()
            patterns = preloadedPatterns ?: withTimeoutOrNull(2_500L) {
                runSuspendCatching { repo.fetchRoutePatterns(lineCode, activeTripIds = preloadedTrips) }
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
        if (lineCode.isNotEmpty() && patterns.isNotEmpty() && vehicles.isNotEmpty()) {
            val widgetLiveTrips = vehicles
                .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .toSet()
            if (widgetLiveTrips.isNotEmpty() &&
                GttFleetAnalyzer.detectCachedRouteMismatch(vehicles, patterns, System.currentTimeMillis()) != null
            ) {
                val healed = withTimeoutOrNull(2_500L) {
                    runSuspendCatching {
                        repo.fetchRoutePatterns(lineCode, activeTripIds = widgetLiveTrips, forceRefresh = true)
                    }.getOrNull()
                }.orEmpty()
                if (healed.isNotEmpty()) {
                    patterns = healed
                }
            }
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
        val diskMaxAgeMillis = if (forceThemeSync || useCachedOnly) 2L * 60L * 60_000L else 5L * 60_000L
        if (vehicles.isEmpty() && (failed || snapshot == null || onlineSourceCount == 0 || partialOfficialTimeoutPre)) {
            val diskCached = repo.loadFreshWidgetLineVehicles(lineCode, maxAgeMillis = diskMaxAgeMillis)
            // During a citywide official-GPS 0-vehicle outage (partialOfficialTimeoutPre), never accept
            // an empty disk cache entry as a valid fallback — let standby protection preserve the last
            // rendered widget UI rather than clobbering it with "0 mezzi".
            val acceptDiskCache = diskCached != null && (!partialOfficialTimeoutPre || diskCached.second.isNotEmpty())
            if (acceptDiskCache && diskCached != null) {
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
            if (!forceThemeSync && !isManualOrInitial && alreadyRenderedThisLine) {
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.WIDGET,
                    message = "Map #$appWidgetId preserva UI precedente (L.$lineCode)",
                    detail = "totalFail=$totalBackgroundFailure partialOfficialZero=$partialOfficialTimeoutZero onlineSrc=$onlineSourceCount officialOk=${snapshot?.healthyOfficialGtfsOnline ?: false} -> JobScheduler retry",
                    severity = DiagSeverity.WARN,
                )
                markIfOutdated(context, appWidgetManager, appWidgetId, isSquare)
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
        // Without them the widget shows the normal route: a slow GitHub must not cost the map
        val detours = withTimeoutOrNull(4_000L) { runSuspendCatching { repo.drawnDetours(nowMillis) }.getOrNull() }.orEmpty()
        val detoursOnMap = DrawnDetours.fitting(detours, lineCode, patterns)
        val activeVehiclesCount = WidgetMapCameraAndScale.countActiveVehicles(displayedVehicles, patterns, nowMillis, detoursOnMap)
        val (depotCount, offRouteCount) = WidgetMapCameraAndScale.countIdleVehicles(displayedVehicles, patterns, nowMillis, detoursOnMap)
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
            detail = "raw=$rawLineCount kept=${vehicles.size} shown=$displayedVehiclesCount active=$activeVehiclesCount onlineSrc=$onlineSourceCount officialOk=${snapshot?.healthyOfficialGtfsOnline ?: false} fail=$failed diskCache=$usedDiskCacheFallback pat=${patterns.size}$dropDetail$uiHideDetail",
            severity = if (failed && !usedDiskCacheFallback) DiagSeverity.WARN else DiagSeverity.OK,
            timestampMillis = nowMillis,
        )

        val mapBitmap = withTimeoutOrNull(BusMapWidgetProvider.WIDGET_RENDER_TIMEOUT_MS) {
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
                    cornerRadiusDp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0f else 24f,
                    widgetConfig = effectiveWidgetConfig,
                    userLocation = widgetUserLocation,
                    detours = detours,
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
        views.setTextViewText(R.id.widget_line_badge, lineDisplayName(lineCode).ifEmpty { "—" })
        if (WidgetExpressiveTheme.isExpressive(settings)) {
            WidgetExpressiveTheme.applyMapWidgetChrome(
                context = context,
                views = views,
                useSecondaryBadge = useSecondaryBadge,
                themeMode = effectiveWidgetConfig.themeMode,
            )
        } else {
            WidgetExpressiveTheme.restoreLiquidGlassMapChrome(
                context = context,
                views = views,
                palette = palette,
                useSecondaryBadge = useSecondaryBadge,
                themeMode = effectiveWidgetConfig.themeMode,
            )
        }

        val isNonLiveLine = GttIdentifiers.isNonLiveTrackedLine(lineCode)
        val isTramLine = isTurinTramLine(lineCode)
        val terminusCharBudget = when {
            compactVisual || targetDpW < 235 -> 0
            targetDpW < 330 -> 15
            else -> 26
        }
        val filteredTerminusShort = if (terminusCharBudget > 0) {
            effectiveDirection.directionId?.let { dirId ->
                patterns.firstOrNull { it.directionId == dirId }
                    ?.terminusName()
                    ?.let(::shortTurinPlaceName)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { name ->
                        if (name.length > terminusCharBudget) {
                            name.take(terminusCharBudget - 1).trimEnd() + "…"
                        } else {
                            name
                        }
                    }
            }
        } else {
            null
        }
        val numberOnly = compactVisual || targetDpW < WidgetMapCameraAndScale.MIN_WIDTH_FOR_STATUS_TEXT_DP
        val isOutdated = lineCode.isNotEmpty() &&
            !isNonLiveLine &&
            isMapOutdated(effectiveTimestampMillis ?: 0L, nowMillis)
        val isOffline = lineCode.isNotEmpty() && failed && snapshot == null && !usedDiskCacheFallback
        val isDataMissing = !isNonLiveLine && vehicles.isEmpty() && !usedDiskCacheFallback &&
            snapshot?.sourceStatuses?.officialFeedsUnreachable() == true
        // No clock either: it would vouch for a reading that did not happen
        if (isDataMissing) effectiveTimestampMillis = null
        val baseStatusLabel = when {
            lineCode.isEmpty() -> if (numberOnly) "—" else tr("Scegli linea", "Choose line")
            isOffline -> tr("Offline", "Offline")
            isDataMissing -> if (numberOnly) tr("N/D", "N/A") else tr("Dati assenti", "No data")
            isOutdated -> outdatedLabel(numberOnly)
            else -> WidgetMapCameraAndScale.vehicleStatusLabel(
                activeCount = activeVehiclesCount,
                shownCount = displayedVehiclesCount,
                depotCount = depotCount,
                offRouteCount = offRouteCount,
                isTram = isTramLine,
                isNonLiveLine = isNonLiveLine,
                numberOnly = numberOnly,
                hasRoomForShortWords = targetDpW >= WidgetMapCameraAndScale.MIN_WIDTH_FOR_SHORT_WORDS_DP,
            )
        }
        val statusLabel = if (!compactVisual && filteredTerminusShort != null && lineCode.isNotEmpty() && !isOffline) {
            "$baseStatusLabel · → $filteredTerminusShort"
        } else {
            baseStatusLabel
        }
        views.setTextViewText(R.id.widget_status_text, statusLabel)
        // Always set: the launcher reuses the views, so a hidden dot would never come back by itself
        views.setViewVisibility(R.id.widget_live_dot, liveDotVisibility(isOffline || isDataMissing, isOutdated, activeVehiclesCount))

        val timeFormat = turinClockFormat()
        val formattedClock = if (effectiveTimestampMillis != null) {
            timeFormat.format(Date(effectiveTimestampMillis))
        } else {
            "--:--"
        }
        val timestampText = if (usedDiskCacheFallback && !compactVisual && formattedClock != "--:--") {
            "Cache · $formattedClock"
        } else {
            formattedClock
        }
        views.setTextViewText(R.id.widget_time_pill, timestampText)

        val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WidgetMapCredit.apply(views, effectiveSettings.resolvedWidgetMapStyle(isSystemDark, effectiveWidgetConfig.themeMode))

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            action = BusMapWidgetProvider.ACTION_OPEN_WIDGET_LINE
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

        val refreshIntent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
            action = BusMapWidgetProvider.ACTION_WIDGET_REFRESH
            putExtra(BusMapWidgetProvider.EXTRA_MANUAL_TAP, true)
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
            prefs.setMapWidgetShownDataMillis(appWidgetId, effectiveTimestampMillis ?: 0L)
        } catch (e: Exception) {
            Log.e(BusMapWidgetProvider.TAG, "Errore aggiornamento widget $appWidgetId: ${e.message}")
        }
    }
}
