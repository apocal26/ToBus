package com.tobus.widget

import com.tobus.data.preferences.clearPendingPinStopWidgetConfig
import com.tobus.data.preferences.clearStopWidgetPrefs
import com.tobus.data.preferences.consumePendingPinStopWidgetConfigIfFresh
import com.tobus.data.preferences.getStopWidgetConfig
import com.tobus.data.preferences.getStopWidgetIndex
import com.tobus.data.preferences.setPendingPinStopWidgetConfig
import com.tobus.data.preferences.setStopWidgetConfig
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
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
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.EXTRA_OPEN_STOP_ID
import com.tobus.core.isTurinMetroLine
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.rowHeadsign
import com.tobus.data.model.transit.favoriteLinesFirst
import com.tobus.data.model.transit.isFavoriteLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.notifications.StopNoticeKind
import com.tobus.notifications.StopNoticeStore
import com.tobus.core.sortStopWidgetLineCodes
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Text of a stop widget without rows. "No departures" is a claim about GTT's service, so it is used only when
 * the board was really read: offline with nothing saved the widget said it with a run due (24/12, stop 1949).
 * [savedBoardTime] is the time of a board whose departures have all passed, or will have when this text shows.
 */
internal fun stopWidgetEmptyMessage(
    stopName: String,
    filterLines: List<String>,
    savedBoardTime: String?,
    nothingRead: Boolean,
    notice: StopNoticeKind? = null,
): String = when {
    savedBoardTime != null -> tr(
        "I passaggi delle $savedBoardTime sono superati. Tocca ⟳ quando torna la rete.",
        "The $savedBoardTime departures have passed. Tap ⟳ once you are back online.",
    )
    nothingRead -> tr(
        "Dati non raggiungibili. Tocca ⟳ quando torna la rete.",
        "Data unavailable. Tap ⟳ once you are back online.",
    )
    notice == StopNoticeKind.SUSPENDED ->
        tr("Fermata sospesa secondo GTT. Tocca per i dettagli.", "GTT says this stop is suspended. Tap for details.")
    notice == StopNoticeKind.MOVED ->
        tr("Fermata spostata secondo GTT. Tocca per sapere dove.", "GTT says this stop has moved. Tap to see where.")
    notice == StopNoticeKind.OTHER -> tr(
        "Nessun passaggio imminente. C'è un avviso GTT su questa fermata: tocca per leggerlo.",
        "No upcoming departures. GTT has a notice about this stop: tap to read it.",
    )
    filterLines.isNotEmpty() -> {
        val filterSummary = filterLines.take(4).joinToString(", ") { lineDisplayName(it) }
        tr(
            "Nessun passaggio imminente per L.$filterSummary a $stopName.",
            "No upcoming departures for L.$filterSummary at $stopName.",
        )
    }
    else -> tr(
        "Nessun passaggio imminente rilevato per $stopName.",
        "No upcoming departures detected for $stopName.",
    )
}

/**
 * Stops whose empty board comes from a failed read: too slow, nobody answered, or no positions from the last 5 minutes.
 * Judged one by one: a widget with departures does not vouch for the empty one next to it.
 */
internal fun stopsNotRead(
    fetched: Map<String, List<StopArrival>?>,
    arePositionsOld: Boolean,
    isUnanswered: (stopId: String) -> Boolean,
): Set<String> = fetched.filter { (stopId, arrivals) ->
    arrivals == null || (arrivals.isEmpty() && (arePositionsOld || isUnanswered(stopId)))
}.keys

/** Second line of the widget. In the narrow one the notice takes all the room: the time after it was cut to "·…". */
internal fun stopWidgetSubtitle(stopCode: String, lines: String, time: String, notice: StopNoticeKind?, isNarrow: Boolean): String = when {
    notice != null && isNarrow -> "⚠\uFE0E ${notice.word}"
    notice != null -> "#$stopCode · ⚠\uFE0E ${notice.word} · $time"
    isNarrow -> "#$stopCode · $time"
    else -> "#$stopCode · $lines · $time"
}

/**
 * Full-board Favorite Stop Home Screen Widget ("ToBus · Fermate Live"):
 * - Focuses on ONE favorite stop per widget instance (mirroring the in-app Stop popup) so ALL
 *   incoming lines at that stop are clearly separated in a scrollable adaptive list.
 * - Adapts padding, header metadata, and ETA chip formatting across narrow (2×2 / 3×2), standard
 *   (4×2), and wide/tablet sizes so chips never clip horizontally.
 * - Supports both Material 3 Expressive (Material You) and Light/Dark Liquid Glass seamlessly.
 */
class StopArrivalsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        for (id in appWidgetIds) {
            if (prefs.getStopWidgetConfig(id) == null) {
                val pending = prefs.consumePendingPinStopWidgetConfigIfFresh()
                if (pending != null) {
                    prefs.setStopWidgetConfig(id, pending)
                }
            }
        }
        val interval = prefs.currentSettings().refreshInterval
        BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)

        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                withTimeoutOrNull(WidgetInternalActionReceiver.RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                    refreshAllStopWidgets(appContext, showLoading = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Stop widget onUpdate failed: ${e.message}")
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
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                withTimeoutOrNull(WidgetInternalActionReceiver.RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                    // Immediate zero-network re-layout using cached rows for instant resize responsiveness
                    refreshAllStopWidgets(
                        context = appContext,
                        showLoading = false,
                        onlyWidgetId = appWidgetId,
                        useCachedOnly = true,
                        providedOptions = newOptions,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Stop widget options changed failed: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val prefs = ToBusPreferences.getInstance(context.applicationContext)
        for (id in appWidgetIds) {
            prefs.clearStopWidgetPrefs(id)
            StopWidgetRowCache.clearWidget(context.applicationContext, id)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val interval = ToBusPreferences.getInstance(context).currentSettings().refreshInterval
        BusMapWidgetProvider.schedulePeriodicUpdates(context, interval)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val manager = AppWidgetManager.getInstance(context)
        val hasWide = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetProvider::class.java)).isNotEmpty()
        val hasSquare = manager.getAppWidgetIds(ComponentName(context, BusMapWidgetSquareProvider::class.java)).isNotEmpty()
        val hasStops = manager.getAppWidgetIds(ComponentName(context, StopArrivalsWidgetProvider::class.java)).isNotEmpty()
        val hasAlerts = manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java)).isNotEmpty()
        if (!hasStops) {
            cancelRedrawAlarm(context)
        }
        if (!hasWide && !hasSquare && !hasStops && !hasAlerts) {
            BusMapWidgetProvider.cancelPeriodicUpdates(context)
        }
    }

    companion object {
        private const val TAG = "StopArrivalsWidget"
        const val ACTION_STOP_WIDGET_REFRESH = "com.tobus.ACTION_STOP_WIDGET_REFRESH"
        internal const val ACTION_STOP_WIDGET_REDRAW = "com.tobus.ACTION_STOP_WIDGET_REDRAW"
        const val ACTION_STOP_WIDGET_NEXT_FAV = "com.tobus.ACTION_STOP_WIDGET_NEXT_FAV"
        const val ACTION_STOP_WIDGET_PINNED = "com.tobus.ACTION_STOP_WIDGET_PINNED"
        internal const val EXTRA_PINNED_STOP_ID = "extra_pinned_stop_id"
        internal const val EXTRA_PINNED_STOP_LINES = "extra_pinned_stop_lines"
        private const val STOP_PIN_CALLBACK_REQ_CODE_BASE = 8400
        private const val REDRAW_REQ_CODE = 8399

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun requestUpdateAll(context: Context) {
            val appContext = context.applicationContext
            widgetScope.launch {
                refreshAllStopWidgets(appContext, showLoading = false)
            }
        }

        fun updateConfiguredWidget(
            context: Context,
            appWidgetId: Int,
            config: WidgetStopConfig,
        ) {
            val appContext = context.applicationContext
            val prefs = ToBusPreferences.getInstance(appContext)
            prefs.setStopWidgetConfig(appWidgetId, config)
            BusMapWidgetProvider.schedulePeriodicUpdates(appContext, prefs.currentSettings().refreshInterval)
            widgetScope.launch {
                refreshAllStopWidgets(appContext, showLoading = true, onlyWidgetId = appWidgetId)
            }
        }

        internal fun filterArrivalsForWidgetConfig(
            arrivals: List<StopArrival>,
            selectedLines: Set<String>,
        ): List<StopArrival> {
            if (selectedLines.isEmpty()) return arrivals
            val wanted = selectedLines
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() }
                .toHashSet()
            if (wanted.isEmpty()) return arrivals
            return arrivals.filter { it.lineCode.trim().uppercase() in wanted }
        }

        internal fun resolveWidgetWidthDp(context: Context, options: Bundle): Int {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 260).coerceAtLeast(110)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW).coerceAtLeast(minW)
            var widthDp = if (isLandscape) maxW else minW
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                if (!sizes.isNullOrEmpty()) {
                    val chosen = if (isLandscape) sizes.maxByOrNull { it.width } else sizes.minByOrNull { it.width }
                    if (chosen != null && chosen.width >= 90f) {
                        widthDp = chosen.width.toInt()
                    }
                }
            }
            return widthDp
        }

        /**
         * The shelter needs room above the text, and how much depends on the width: the longest empty message takes two lines in
         * a 4x2 widget and eight in a two-cell one. Heights measured on the real layout, IT and EN (StopArrivalsEmptyBodyTest).
         */
        internal fun isTallEnoughForShelter(context: Context, options: Bundle): Boolean {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val key = if (isLandscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
            val neededDp = when (resolveWidgetWidthDp(context, options)) {
                in 320..Int.MAX_VALUE -> 210
                in 260 until 320 -> 225
                in 200 until 260 -> 240
                in 180 until 200 -> 255
                else -> 290
            }
            return options.getInt(key, 0) >= neededDp
        }

        internal fun resolveDensity(widthDp: Int): StopWidgetRowCache.DensityMode = when {
            widthDp < 225 -> StopWidgetRowCache.DensityMode.NARROW
            widthDp >= 320 -> StopWidgetRowCache.DensityMode.WIDE
            else -> StopWidgetRowCache.DensityMode.STANDARD
        }

        /**
         * [networkAllowed] = false redraws the saved boards and never touches the network: it is how a
         * failed refresh drops passed buses and corrects the minutes instead of leaving them frozen.
         */
        suspend fun refreshAllStopWidgets(
            context: Context,
            showLoading: Boolean,
            onlyWidgetId: Int? = null,
            useCachedOnly: Boolean = false,
            forceThemeSync: Boolean = false,
            providedOptions: Bundle? = null,
            networkAllowed: Boolean = true,
        ) {
            val manager = AppWidgetManager.getInstance(context)
            val allIds = manager.getAppWidgetIds(ComponentName(context, StopArrivalsWidgetProvider::class.java))
            if (allIds.isEmpty()) {
                cancelRedrawAlarm(context)
                return
            }
            val targetIds = if (onlyWidgetId != null && allIds.contains(onlyWidgetId)) {
                intArrayOf(onlyWidgetId)
            } else {
                allIds
            }

            val prefs = ToBusPreferences.getInstance(context)
            val favorites = prefs.currentFavoriteStops()
            val settings = prefs.currentSettings()

            if (favorites.isEmpty()) {
                for (id in targetIds) {
                    StopWidgetRowCache.clearWidget(context, id)
                    manager.updateAppWidget(id, buildEmptyFavoritesViews(context, id))
                }
                cancelRedrawAlarm(context)
                return
            }

            data class ResolvedStopWidgetTarget(
                val favIndex: Int,
                val stop: FavoriteStop,
                val isPinnedStop: Boolean,
                val selectedLines: Set<String>,
            )

            val targetByWidgetId = HashMap<Int, ResolvedStopWidgetTarget>(targetIds.size)
            for (id in targetIds) {
                val config = prefs.getStopWidgetConfig(id)
                val pinnedId = config?.stopId?.trim()?.takeIf { it.isNotEmpty() }
                val pinnedIdx = if (pinnedId != null) {
                    favorites.indexOfFirst { it.stopId.equals(pinnedId, ignoreCase = true) }
                } else {
                    -1
                }
                val (idx, isPinned) = if (pinnedIdx >= 0) {
                    pinnedIdx to true
                } else {
                    (prefs.getStopWidgetIndex(id) % favorites.size) to false
                }
                targetByWidgetId[id] = ResolvedStopWidgetTarget(
                    favIndex = idx,
                    stop = favorites[idx],
                    isPinnedStop = isPinned,
                    selectedLines = config?.selectedLines.orEmpty(),
                )
            }

            val isExpressive = WidgetExpressiveTheme.isExpressive(settings)
            if (showLoading) {
                for (id in targetIds) {
                    val target = targetByWidgetId[id] ?: continue
                    val fav = target.stop
                    val loading = RemoteViews(context.packageName, R.layout.widget_stop_arrivals)
                    if (isExpressive) {
                        WidgetExpressiveTheme.applyStopWidgetChrome(context, loading)
                    } else {
                        WidgetExpressiveTheme.restoreLiquidGlassStopChrome(context, loading)
                    }
                    loading.setTextViewText(R.id.stop_widget_title, shortTurinPlaceName(fav.name))
                    loading.setTextViewText(
                        R.id.stop_widget_subtitle,
                        "#${fav.stopCode} · ${tr("aggiorno…", "updating…")}",
                    )
                    if (!target.isPinnedStop && favorites.size > 1) {
                        loading.setViewVisibility(R.id.stop_widget_switch_btn, View.VISIBLE)
                        loading.setTextViewText(R.id.stop_widget_switch_btn, "${target.favIndex + 1}/${favorites.size} ›")
                    } else {
                        loading.setViewVisibility(R.id.stop_widget_switch_btn, View.GONE)
                    }
                    manager.partiallyUpdateAppWidget(id, loading)
                }
            }

            // Load matching per-widget cached rows for instant zero-network theme/resize sync.
            val cachedRowsByWidgetId = if (useCachedOnly) {
                targetIds.associateWith { id ->
                    val target = targetByWidgetId[id]
                    if (target != null) {
                        StopWidgetRowCache.loadSnapshot(context, id)
                            ?.takeIf { it.isFor(target.stop.stopId, target.selectedLines) }
                    } else {
                        null
                    }
                }
            } else {
                emptyMap()
            }
            val missingCacheWidgetIds = if (useCachedOnly) {
                targetIds.filter { cachedRowsByWidgetId[it] == null }
            } else {
                targetIds.toList()
            }
            val netReady = networkAllowed && BusMapWidgetProvider.isNetworkReadyForWidget(context)

            if (!showLoading && !useCachedOnly && !forceThemeSync && !netReady) {
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.WIDGET,
                    message = "Stops widget skip standby/offline (${targetIds.size}w)",
                    detail = "netReady=false -> ridisegno dai dati salvati + JobScheduler retry",
                    severity = DiagSeverity.INFO,
                )
                WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
                redrawSavedBoards(context, onlyWidgetId)
                return
            }

            val stopsNeedingNetwork = if (missingCacheWidgetIds.isNotEmpty() && (!useCachedOnly || netReady)) {
                missingCacheWidgetIds.mapNotNull { targetByWidgetId[it]?.stop }.distinctBy { it.stopId }
            } else {
                emptyList()
            }
            val fetchNow = System.currentTimeMillis()
            val arrivalsByStopId: Map<String, List<StopArrival>>
            // Their board is empty because of a failed read, not for lack of departures
            var notReadStopIds = emptySet<String>()
            if (stopsNeedingNetwork.isNotEmpty()) {
                val repo = GttRealtimeRepository.getInstance(context)
                val cached = repo.getLastCachedSnapshot()
                val primaryFocusLine = stopsNeedingNetwork.firstOrNull()?.lineCode?.ifBlank { settings.selectedLine }
                    ?: settings.selectedLine
                val snap = if (cached == null || fetchNow - cached.fetchedAtMillis > 50_000L) {
                    withTimeoutOrNull(4_800L) {
                        repo.fetchLiveVehicles(
                            includeSecondaryFeeds = false,
                            widgetFastMode = true,
                            focusLine = primaryFocusLine.takeIf { it.isNotBlank() },
                            dataSourceMode = settings.dataSourceMode,
                            includeAlerts = false,
                        ).getOrNull()
                    } ?: cached
                } else {
                    cached
                }

                val fetchedByStopId = coroutineScope {
                    launch { StopNoticeStore.refreshIfOld(context, favorites.map { it.displayCode }) }
                    stopsNeedingNetwork.map { fav ->
                        async {
                            val lineVehicles = snap?.allVehicles?.filter {
                                it.lineCode.equals(fav.lineCode, ignoreCase = true)
                            }.orEmpty()
                            val fetchedOrNull = withTimeoutOrNull(4_500L) {
                                runSuspendCatching {
                                    repo.fetchStopArrivals(
                                        stop = fav.toTransitStop(),
                                        preferredLine = fav.lineCode.ifBlank { settings.selectedLine },
                                        liveVehicles = lineVehicles,
                                    )
                                }.getOrNull()
                            }
                            fav.stopId to fetchedOrNull
                        }
                    }.awaitAll().toMap()
                }

                arrivalsByStopId = fetchedByStopId.mapValues { it.value.orEmpty() }

                val allEmpty = arrivalsByStopId.values.all { it.isEmpty() }
                val snapStale = snap == null || (fetchNow - snap.fetchedAtMillis > 5 * 60_000L)
                notReadStopIds = stopsNotRead(fetchedByStopId, arePositionsOld = snapStale) { stopId ->
                    stopsNeedingNetwork.any { it.stopId == stopId && repo.isStopBoardUnanswered(it.toTransitStop()) }
                }
                // The saved board wins, on a manual refresh too: without network "nessun arrivo" with the current time
                // would be false. Widgets with nothing saved go on and say that the data cannot be reached: a new one
                // would otherwise stay on "updating…".
                val hasSavedBoards = targetIds.all { id ->
                    val target = targetByWidgetId[id]
                    target != null &&
                        StopWidgetRowCache.loadSnapshot(context, id)?.isFor(target.stop.stopId, target.selectedLines) == true
                }
                if (!forceThemeSync && allEmpty && notReadStopIds.isNotEmpty()) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Stops widget: lettura non riuscita",
                        detail = "stops=${stopsNeedingNetwork.joinToString(",") { it.stopCode }} notRead=${notReadStopIds.size} snapStale=$snapStale saved=$hasSavedBoards -> JobScheduler retry",
                        severity = DiagSeverity.WARN,
                    )
                    WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
                    if (hasSavedBoards) {
                        redrawSavedBoards(context, onlyWidgetId)
                        return
                    }
                }

                val stopsSummary = stopsNeedingNetwork.joinToString(" ") { fav ->
                    val arrs = arrivalsByStopId[fav.stopId].orEmpty()
                    val live = arrs.count { it.isRealtime }
                    "#${fav.stopCode}:${arrs.size}(live=$live)"
                }
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.WIDGET,
                    message = "Stops widget aggiornato (${targetIds.size}w${if (showLoading) ",manual" else ",auto"})",
                    detail = "$stopsSummary · snapVeh=${snap?.allVehicles?.size ?: 0}",
                    severity = if (allEmpty && snap == null) DiagSeverity.WARN else DiagSeverity.OK,
                    timestampMillis = System.currentTimeMillis(),
                )
            } else {
                arrivalsByStopId = emptyMap()
            }

            val nowMillis = System.currentTimeMillis()
            val timeFormat = turinClockFormat()
            val densityPx = context.resources.displayMetrics.density

            for (id in targetIds) {
                val target = targetByWidgetId[id] ?: continue
                val favIdx = target.favIndex
                val fav = target.stop
                val options = if (providedOptions != null && id == onlyWidgetId) {
                    providedOptions
                } else {
                    manager.getAppWidgetOptions(id)
                }
                val widthDp = resolveWidgetWidthDp(context, options)
                val widgetDensity = resolveDensity(widthDp)
                StopWidgetRowCache.saveDensity(context, id, widgetDensity)

                val couldNotRead = fav.stopId in notReadStopIds
                val cachedWidgetSnap = cachedRowsByWidgetId[id] ?: if (couldNotRead) {
                    StopWidgetRowCache.boardAfterFailedRead(context, id, fav.stopId, target.selectedLines)
                } else {
                    null
                }
                // Nothing saved for this stop: keep what is on screen rather than claim "no arrivals".
                if (!networkAllowed && cachedWidgetSnap == null) continue
                val groupedRows = if (cachedWidgetSnap != null) {
                    cachedWidgetSnap.rowsStillValid(nowMillis)
                } else if (stopsNeedingNetwork.any { it.stopId == fav.stopId }) {
                    val rawArrivals = arrivalsByStopId[fav.stopId].orEmpty()
                    val filteredArrivals = filterArrivalsForWidgetConfig(rawArrivals, target.selectedLines)
                    buildGroupedLineRows(
                        fav = fav,
                        arrivals = filteredArrivals,
                        colorByDirection = settings.colorByDirection,
                        favoriteLines = prefs.currentFavoriteLines(),
                    ).also { rows ->
                        // Saved, a failed read would come back later as a true "no departures" of that time
                        if (!couldNotRead) {
                            StopWidgetRowCache.saveRows(
                                context = context,
                                appWidgetId = id,
                                stopId = fav.stopId,
                                rows = rows,
                                selectedLines = target.selectedLines,
                                updatedAtMillis = nowMillis,
                            )
                        }
                    }
                } else {
                    // Saved rows, if any, belong to another stop.
                    emptyList()
                }
                val savedBoardExpired = groupedRows.isEmpty() && cachedWidgetSnap?.rows?.isNotEmpty() == true
                val widgetTimestampMillis = cachedWidgetSnap?.updatedAtMillis?.takeIf { it > 0L } ?: nowMillis
                val nothingRead = couldNotRead && cachedWidgetSnap == null
                val timeStr = if (nothingRead) {
                    tr("N/D", "N/A") // short: longer texts are cut in the narrow widget
                } else {
                    timeFormat.format(Date(widgetTimestampMillis))
                }

                val views = RemoteViews(context.packageName, R.layout.widget_stop_arrivals)
                val padPx = ((if (widgetDensity == StopWidgetRowCache.DensityMode.NARROW) 10f else 12f) * densityPx).toInt()
                views.setViewPadding(R.id.stop_widget_root, padPx, padPx, padPx, padPx)

                if (isExpressive) {
                    WidgetExpressiveTheme.applyStopWidgetChrome(context, views)
                } else {
                    WidgetExpressiveTheme.restoreLiquidGlassStopChrome(context, views)
                }
                views.setTextViewText(R.id.stop_widget_title, shortTurinPlaceName(fav.name))

                val sortedFilterLines = if (target.selectedLines.isNotEmpty()) {
                    sortStopWidgetLineCodes(target.selectedLines)
                } else {
                    emptyList()
                }
                val lineInfoPart = if (sortedFilterLines.isNotEmpty()) {
                    val preview = sortedFilterLines.take(3).joinToString(",") { lineDisplayName(it) }
                    val extra = if (sortedFilterLines.size > 3) "+${sortedFilterLines.size - 3}" else ""
                    "L.$preview$extra"
                } else {
                    val lineCount = groupedRows.distinctBy { it.lineCode }.size
                    when (lineCount) {
                        0 -> if (savedBoardExpired || nothingRead) tr("da aggiornare", "outdated") else tr("nessun arrivo", "no arrivals")
                        1 -> tr("1 linea", "1 line")
                        else -> "$lineCount ${tr("linee", "lines")}"
                    }
                }
                val notice = StopNoticeStore.saved(context, fav.displayCode, nowMillis)
                val subtitleText = stopWidgetSubtitle(
                    stopCode = fav.stopCode,
                    lines = lineInfoPart,
                    time = timeStr,
                    notice = notice,
                    isNarrow = widgetDensity == StopWidgetRowCache.DensityMode.NARROW,
                )
                if (notice != null) {
                    WidgetExpressiveTheme.applyTextColor(
                        context,
                        views,
                        R.id.stop_widget_subtitle,
                        if (isExpressive) R.color.widget_exp_primary else R.color.widget_glass_accent_gold_ink,
                    )
                }
                views.setTextViewText(R.id.stop_widget_subtitle, subtitleText)
                // At 12sp the time of the update was cut in the narrow widget: "#1949 · 21:…"
                val subtitleSp = if (widgetDensity == StopWidgetRowCache.DensityMode.NARROW) 11f else 12f
                views.setTextViewTextSize(R.id.stop_widget_subtitle, TypedValue.COMPLEX_UNIT_SP, subtitleSp)

                // Switcher button between saved favorite stops (1/N ›) — hidden when pinned to a single stop
                if (!target.isPinnedStop && favorites.size > 1) {
                    views.setViewVisibility(R.id.stop_widget_switch_btn, View.VISIBLE)
                    val switchLabel = if (widgetDensity == StopWidgetRowCache.DensityMode.NARROW) {
                        "${favIdx + 1}/${favorites.size}"
                    } else {
                        "${favIdx + 1}/${favorites.size} ›"
                    }
                    views.setTextViewText(R.id.stop_widget_switch_btn, switchLabel)
                    val nextIntent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
                        action = ACTION_STOP_WIDGET_NEXT_FAV
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    }
                    val nextPending = PendingIntent.getBroadcast(
                        context,
                        id + 3000,
                        nextIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(R.id.stop_widget_switch_btn, nextPending)
                } else {
                    views.setViewVisibility(R.id.stop_widget_switch_btn, View.GONE)
                }

                // Bind scrollable ListView adapter (unique data URI per widgetId so multiple widgets never collide)
                val serviceIntent = Intent(context, StopArrivalsWidgetService::class.java).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    data = Uri.parse("tobus://stop-widget/$id")
                }
                @Suppress("DEPRECATION")
                views.setRemoteAdapter(R.id.stop_widget_list, serviceIntent)
                views.setEmptyView(R.id.stop_widget_list, R.id.stop_widget_empty)
                val emptyMessage = stopWidgetEmptyMessage(
                    stopName = shortTurinPlaceName(fav.name),
                    filterLines = sortedFilterLines,
                    // With rows this text is hidden, until the launcher reads the list again by itself (it restarts, for
                    // example) after they have all passed: that is not "no departures" either
                    savedBoardTime = timeStr.takeIf { savedBoardExpired || groupedRows.isNotEmpty() },
                    nothingRead = nothingRead,
                    notice = notice,
                )
                views.setTextViewText(R.id.stop_widget_empty_text, emptyMessage)
                // The same sign and shelter as in the stop card
                WidgetMiniatures.showStopSign(
                    context,
                    views,
                    R.id.stop_widget_sign,
                    settings,
                    useSecondaryAccent = settings.colorByDirection && fav.directionId == 1,
                    isMetro = groupedRows.isNotEmpty() && groupedRows.all { isTurinMetroLine(it.lineCode) },
                )
                if (groupedRows.isEmpty() && isTallEnoughForShelter(context, options)) {
                    WidgetMiniatures.showShelter(context, views, R.id.stop_widget_shelter, settings)
                    views.setViewVisibility(R.id.stop_widget_shelter, View.VISIBLE)
                } else {
                    views.setViewVisibility(R.id.stop_widget_shelter, View.GONE)
                }

                // PendingIntent template for tapping any line row inside the ListView -> opens stop in ToBus
                val rowClickTemplateIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val templateFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val rowClickTemplate = PendingIntent.getActivity(
                    context,
                    id + 5000,
                    rowClickTemplateIntent,
                    templateFlags,
                )
                views.setPendingIntentTemplate(R.id.stop_widget_list, rowClickTemplate)

                // Tapping the widget header also opens ToBus directly on this favorite stop
                val openHeaderIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(EXTRA_OPEN_STOP_ID, fav.stopId)
                }
                val openHeaderPending = PendingIntent.getActivity(
                    context,
                    id + 2000,
                    openHeaderIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.stop_widget_header, openHeaderPending)
                views.setOnClickPendingIntent(R.id.stop_widget_empty, openHeaderPending)

                // Refresh button
                val refreshIntent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
                    action = ACTION_STOP_WIDGET_REFRESH
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                }
                val refreshPending = PendingIntent.getBroadcast(
                    context,
                    id + 4000,
                    refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(R.id.stop_widget_refresh_btn, refreshPending)

                try {
                    manager.updateAppWidget(id, views)
                    manager.notifyAppWidgetViewDataChanged(id, R.id.stop_widget_list)
                } catch (e: Exception) {
                    Log.e(TAG, "Errore update widget fermata $id: ${e.message}")
                }
            }
            scheduleRedrawWhenNextDepartureIsGone(context, allIds)
        }

        internal fun cancelRedrawAlarm(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                REDRAW_REQ_CODE,
                Intent(context, WidgetInternalActionReceiver::class.java).apply { action = ACTION_STOP_WIDGET_REDRAW },
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
            alarmManager.cancel(pending)
            pending.cancel()
        }

        /**
         * Launchers show the rows as they were drawn, so a bus gone at 03:23 was still "● Ora" at 03:25, until the
         * next periodic refresh: up to 9 minutes with the 5-minute setting (the system adds a tolerance of 3:45), for
         * ever with "Manual". A redraw from the saved rows is enough: no network, and the alarm never wakes the
         * phone (it fires when the screen is on). Each redraw arms the next one, until the board has no rows left.
         */
        private fun scheduleRedrawWhenNextDepartureIsGone(context: Context, widgetIds: IntArray) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pending = PendingIntent.getBroadcast(
                context,
                REDRAW_REQ_CODE,
                Intent(context, WidgetInternalActionReceiver::class.java).apply { action = ACTION_STOP_WIDGET_REDRAW },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val now = System.currentTimeMillis()
            val goneAt = widgetIds.asIterable()
                .mapNotNull { StopWidgetRowCache.loadSnapshot(context, it)?.nextDepartureGoneAtMillis(now) }
                .minOrNull()
            if (goneAt == null) {
                alarmManager.cancel(pending)
                return
            }
            // Not under a minute: at a busy stop buses pass every few seconds. Not over two: the system may be late by
            // 3/4 of the delay (7 minutes for a bus due in 9), and the minutes on screen get old meanwhile.
            val delay = (goneAt - now).coerceIn(60_000L, 120_000L)
            alarmManager.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + delay, pending)
        }

        /** Redraws the boards from the saved rows, without network: passed buses go, minutes are right. */
        internal suspend fun redrawSavedBoards(context: Context, onlyWidgetId: Int? = null) = refreshAllStopWidgets(
            context = context,
            showLoading = false,
            onlyWidgetId = onlyWidgetId,
            useCachedOnly = true,
            networkAllowed = false,
        )

        internal fun buildGroupedLineRows(
            fav: FavoriteStop,
            arrivals: List<StopArrival>,
            colorByDirection: Boolean,
            favoriteLines: List<String>,
        ): List<WidgetStopLineRow> {
            if (arrivals.isEmpty()) return emptyList()
            val savedLine = fav.lineCode.trim().uppercase()
            val savedTerminus = fav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)

            return favoriteLinesFirst(com.tobus.data.model.transit.boardRows(arrivals), favoriteLines)
                .map { (lineCode, lineList) ->
                    val sorted = lineList.take(3)
                    val isFavorite = isFavoriteLine(lineCode, favoriteLines)
                    // Terminus and direction saved with the stop are about this line only
                    val isSavedLine = savedLine.isNotEmpty() && lineCode.equals(savedLine, ignoreCase = true)
                    val headsign = rowHeadsign(sorted)
                        ?.let(::shortTurinPlaceName)
                        ?: (if (isSavedLine) savedTerminus else null)
                        ?: sorted
                            .firstOrNull { it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", ignoreCase = true) }
                            ?.headsign
                            ?.let(::shortTurinPlaceName)
                        ?: ""
                    WidgetStopLineRow(
                        stopId = fav.stopId,
                        lineCode = lineCode,
                        headsign = com.tobus.data.model.transit.headsignBesideLineBadge(lineCode, headsign),
                        isPrimaryLine = isFavorite,
                        useCyanBadge = isFavorite && isSavedLine && colorByDirection && fav.directionId == 1,
                        arrivals = sorted.map {
                            WidgetEtaChip(
                                arrivalEpochSeconds = it.arrivalEpochSeconds,
                                isRealtime = it.isRealtime,
                            )
                        },
                    )
                }
        }

        private fun buildEmptyFavoritesViews(context: Context, appWidgetId: Int): RemoteViews {
            val settings = ToBusPreferences.getInstance(context).currentSettings()
            val views = RemoteViews(context.packageName, R.layout.widget_stop_arrivals)
            if (WidgetExpressiveTheme.isExpressive(settings)) {
                WidgetExpressiveTheme.applyStopWidgetChrome(context, views)
            } else {
                WidgetExpressiveTheme.restoreLiquidGlassStopChrome(context, views)
            }
            views.setTextViewText(R.id.stop_widget_title, tr("Fermate Live", "Live Stops"))
            views.setTextViewText(R.id.stop_widget_subtitle, tr("Nessuna fermata preferita", "No favorite stops"))
            views.setViewVisibility(R.id.stop_widget_switch_btn, View.GONE)
            views.setViewVisibility(R.id.stop_widget_list, View.GONE)
            views.setViewVisibility(R.id.stop_widget_empty, View.VISIBLE)
            views.setTextViewText(
                R.id.stop_widget_empty_text,
                tr(
                    "Tocca una fermata nella Mappa di ToBus e premi ★ per vedere qui tutti i mezzi in arrivo.",
                    "Tap a stop on the ToBus Map and press ★ to see all incoming departures here.",
                ),
            )

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId + 2000,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.stop_widget_root, openPending)
            return views
        }

        fun requestPinWidget(
            context: Context,
            config: WidgetStopConfig? = null,
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(appContext, StopArrivalsWidgetProvider::class.java)
            val prefs = ToBusPreferences.getInstance(appContext)
            val successCallback = if (config != null) {
                prefs.setPendingPinStopWidgetConfig(config)
                val callbackIntent = Intent(appContext, WidgetInternalActionReceiver::class.java).apply {
                    action = ACTION_STOP_WIDGET_PINNED
                    config.stopId?.let { putExtra(EXTRA_PINNED_STOP_ID, it) }
                    putStringArrayListExtra(
                        EXTRA_PINNED_STOP_LINES,
                        ArrayList(sortStopWidgetLineCodes(config.selectedLines)),
                    )
                }
                val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }
                val reqCode = STOP_PIN_CALLBACK_REQ_CODE_BASE +
                    ((config.stopId.orEmpty().hashCode() xor config.selectedLines.hashCode()) and 0x7F)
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
            if (!requested && config != null) {
                prefs.clearPendingPinStopWidgetConfig()
            }
            return requested
        }
    }
}
