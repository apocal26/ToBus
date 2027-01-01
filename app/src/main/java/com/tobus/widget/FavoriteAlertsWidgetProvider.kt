package com.tobus.widget

import com.tobus.data.preferences.setLastFavoriteAlertCheckMillis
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
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.notifications.FavoriteAlertNotifier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Scalable Home Screen Widget ("ToBus · Avvisi Preferite"):
 * - Shows active & upcoming GTT service alerts strictly filtered to the user's favorite lines (★).
 * - Adapts automatically across 4×1 strips, 2×2 squares, standard 4×2, and tall/tablet 4×3+ sizes
 *   via [onAppWidgetOptionsChanged] — expanding single-alert details naturally so no dead space remains.
 * - Supports both Material 3 Expressive (Material You) and Light/Dark Liquid Glass seamlessly.
 */
class FavoriteAlertsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val interval = ToBusPreferences.getInstance(appContext).currentSettings().refreshInterval
        BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)

        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                withTimeoutOrNull(WidgetInternalActionReceiver.RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                    refreshAllAlertWidgets(appContext, showLoading = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Alerts widget onUpdate failed: ${e.message}")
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
                    val cachedAlerts = GttRealtimeRepository.getInstance(appContext).lastKnownAlertsOrNull()
                    refreshAllAlertWidgets(
                        context = appContext,
                        showLoading = false,
                        onlyWidgetId = appWidgetId,
                        preloadedAlerts = cachedAlerts,
                        useCachedOnly = cachedAlerts == null,
                        providedOptions = newOptions,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Alerts widget options changed failed: ${e.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val appContext = context.applicationContext
        for (id in appWidgetIds) {
            FavoriteAlertsWidgetCache.clearWidget(appContext, id)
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
        if (!hasWide && !hasSquare && !hasStops && !hasAlerts) {
            BusMapWidgetProvider.cancelPeriodicUpdates(context)
        }
    }

    companion object {
        private const val TAG = "FavoriteAlertsWidget"
        const val ACTION_ALERTS_WIDGET_REFRESH = "com.tobus.ACTION_ALERTS_WIDGET_REFRESH"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun hasInstalledWidgets(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java)).isNotEmpty()
        }

        fun requestUpdateAll(context: Context) {
            val appContext = context.applicationContext
            if (!hasInstalledWidgets(appContext)) return
            widgetScope.launch {
                refreshAllAlertWidgets(appContext, showLoading = false)
            }
        }

        fun syncWithAlerts(context: Context, alerts: List<ServiceAlertInfo>?) {
            val appContext = context.applicationContext
            if (!hasInstalledWidgets(appContext)) return
            widgetScope.launch {
                refreshAllAlertWidgets(
                    context = appContext,
                    showLoading = false,
                    preloadedAlerts = alerts,
                )
            }
        }

        internal fun formatConciseValidity(rawValidity: String?, isActiveNow: Boolean): String {
            val cleaned = rawValidity
                ?.trim()
                ?.replace(Regex("^(Attivo|Active)\\s*·\\s*", RegexOption.IGNORE_CASE), "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            return when {
                isActiveNow && cleaned != null &&
                    !cleaned.equals("Attivo ora", ignoreCase = true) &&
                    !cleaned.equals("Active now", ignoreCase = true) &&
                    !cleaned.equals("Attivo", ignoreCase = true) &&
                    !cleaned.equals("Active", ignoreCase = true) -> cleaned
                isActiveNow -> tr("In corso", "Active")
                cleaned != null -> cleaned
                else -> tr("In programma", "Scheduled")
            }
        }

        /** "22:03", or "23/12 22:03" when the last read is not of today: the time alone would look fresh. */
        /**
         * The shelter only where the words still fit under it, measured on the real layout: below 200 dp it cut "Servizio regolare"
         * itself. A narrow widget with several lines says which ones only in the body ("3 linee" in the header), so there the
         * list comes before the picture.
         */
        internal fun showAlertsShelter(heightDp: Int, isNarrow: Boolean, lineCount: Int): Boolean =
            heightDp >= if (isNarrow && lineCount > 1) 240 else 200

        /** On one line only: in a two-cell widget the long form wrapped, and "Servizio" was all that could be read. */
        internal fun allClearTitle(widthDp: Int): String =
            if (widthDp < 180) tr("Regolare", "All clear") else tr("Servizio regolare", "Regular service")

        /** Between 200 and 239 dp the body would show only the top of its letters, and the header already names the lines. */
        internal fun showAlertsEmptyBody(hasShelter: Boolean, heightDp: Int): Boolean =
            !hasShelter || heightDp >= 240

        internal fun formatReadTime(readAtMillis: Long, nowMillis: Long): String {
            fun format(pattern: String, millis: Long) = SimpleDateFormat(pattern, Locale.ITALY).apply {
                timeZone = TimeZone.getTimeZone("Europe/Rome")
            }.format(Date(millis))
            val sameDay = format("yyyyMMdd", readAtMillis) == format("yyyyMMdd", nowMillis)
            return format(if (sameDay) "HH:mm" else "dd/MM HH:mm", readAtMillis)
        }

        internal fun formatMonitoredLinesSubtitle(
            favorites: List<String>,
            timeStr: String,
            isNarrow: Boolean,
        ): String {
            if (favorites.isEmpty()) return timeStr
            // The codes of two lines and the time do not fit in a narrow widget: the time was the part cut
            if (isNarrow && favorites.size > 1) return "${favorites.size} ${tr("linee", "lines")} · $timeStr"
            val preview = favorites.take(4).joinToString(", ") { lineDisplayName(it) } + if (favorites.size > 4) "…" else ""
            val prefix = when {
                isNarrow -> "L. "
                favorites.size == 1 -> tr("Linea ", "Line ")
                else -> tr("Linee ", "Lines ")
            }
            return "$prefix$preview · $timeStr"
        }

        internal fun buildAlertRows(
            alerts: List<ServiceAlertInfo>,
            favoriteLines: List<String>,
            nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        ): List<WidgetFavoriteAlertRow> {
            val favOrdered = favoriteLines
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct()
            if (favOrdered.isEmpty() || alerts.isEmpty()) return emptyList()
            val favSet = favOrdered.toSet()

            val seenContent = HashSet<String>()
            val out = mutableListOf<WidgetFavoriteAlertRow>()

            for (alert in alerts) {
                if (alert.isSingleVehicleCapacityNotice()) {
                    continue
                }
                if (!alert.isCurrentOrUpcoming(nowEpochSeconds = nowEpochSeconds, maxHorizonDays = 7)) {
                    continue
                }
                val affectedUpper = alert.affectedLines
                    .map { it.trim().uppercase(Locale.ROOT) }
                    .filter { it.isNotEmpty() && it != "?" }
                    .toSet()
                val matched = when {
                    affectedUpper.isNotEmpty() -> favOrdered.filter { it in affectedUpper && it in favSet }
                    else -> favOrdered.filter { ServiceAlertOrganizer.matchesLineText(alert, it) }
                }
                if (matched.isEmpty()) continue

                val contentFp = FavoriteAlertNotifier.computeContentFingerprint(alert)
                if (!seenContent.add(contentFp)) continue

                val isActiveNow = alert.isActiveNow(nowEpochSeconds)
                val category = alert.classifyCategory()
                val timePart = formatConciseValidity(alert.validityLabel(nowEpochSeconds), isActiveNow)
                val dot = if (isActiveNow) "●" else "○"
                val statusLabel = "$dot ${category.label} · $timePart"

                val cleanHeader = alert.headerText.trim().replace(Regex("\\s+"), " ")
                val cleanBody = alert.descriptionText.trim().replace(Regex("\\s+"), " ")
                val title = cleanHeader.ifBlank { cleanBody.ifBlank { tr("Avviso GTT", "GTT Alert") } }
                val periodEnds = alert.activePeriods.map { it.endEpochSeconds?.takeIf { end -> end > 0L } }
                val body = if (cleanBody.equals(title, ignoreCase = true)) "" else cleanBody

                out.add(
                    WidgetFavoriteAlertRow(
                        id = contentFp,
                        primaryLine = matched.first(),
                        matchedLines = matched,
                        title = title,
                        body = body,
                        statusLabel = statusLabel,
                        isActiveNow = isActiveNow,
                        category = category,
                        // One open-ended period is enough to never expire.
                        endsAtEpochSeconds = if (null in periodEnds) null else periodEnds.filterNotNull().maxOrNull(),
                    ),
                )
            }

            return out.sortedWith(
                compareByDescending<WidgetFavoriteAlertRow> { it.isActiveNow }
                    .thenByDescending { it.category.priority }
                    .thenBy { favOrdered.indexOf(it.primaryLine).let { idx -> if (idx < 0) Int.MAX_VALUE else idx } },
            )
        }

        private fun resolveWidgetDimensionsDp(context: Context, options: Bundle): Pair<Int, Int> {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(110)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW).coerceAtLeast(minW)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 130).coerceAtLeast(65)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH).coerceAtLeast(minH)
            var widthDp = if (isLandscape) maxW else minW
            var heightDp = if (isLandscape) minH else maxH
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                if (!sizes.isNullOrEmpty()) {
                    val chosen = if (isLandscape) sizes.maxByOrNull { it.width } else sizes.minByOrNull { it.width }
                    if (chosen != null && chosen.width >= 90f && chosen.height >= 50f) {
                        widthDp = chosen.width.toInt()
                        heightDp = chosen.height.toInt()
                    }
                }
            }
            return widthDp to heightDp
        }

        internal fun resolveLayoutProfile(widthDp: Int, heightDp: Int): FavoriteAlertsWidgetCache.LayoutProfile {
            val isShortStrip = heightDp < 105
            val isNarrowWidth = widthDp < 215
            val density = when {
                isShortStrip || isNarrowWidth -> FavoriteAlertsWidgetCache.DensityMode.COMPACT
                heightDp >= 216 -> FavoriteAlertsWidgetCache.DensityMode.EXPANDED
                else -> FavoriteAlertsWidgetCache.DensityMode.STANDARD
            }
            return FavoriteAlertsWidgetCache.LayoutProfile(
                density = density,
                isShortStrip = isShortStrip,
                isNarrowWidth = isNarrowWidth,
                heightDp = heightDp,
            )
        }

        suspend fun refreshAllAlertWidgets(
            context: Context,
            showLoading: Boolean,
            onlyWidgetId: Int? = null,
            preloadedAlerts: List<ServiceAlertInfo>? = null,
            useCachedOnly: Boolean = false,
            forceThemeSync: Boolean = false,
            providedOptions: Bundle? = null,
        ) {
            @Suppress("NAME_SHADOWING")
            var useCachedOnly = useCachedOnly
            val manager = AppWidgetManager.getInstance(context)
            val allIds = manager.getAppWidgetIds(ComponentName(context, FavoriteAlertsWidgetProvider::class.java))
            if (allIds.isEmpty()) return
            val targetIds = if (onlyWidgetId != null && allIds.contains(onlyWidgetId)) {
                intArrayOf(onlyWidgetId)
            } else {
                allIds
            }

            val prefs = ToBusPreferences.getInstance(context)
            val settings = prefs.currentSettings()
            val favorites = prefs.currentFavoriteLines()
            val isExpressive = WidgetExpressiveTheme.isExpressive(settings)

            if (showLoading) {
                val cachedLoadingRows = FavoriteAlertsWidgetCache.loadRows(context)
                val loadingTopCategory = cachedLoadingRows.maxByOrNull { it.category.priority }?.category
                val loadingHeaderState = when {
                    favorites.isEmpty() -> WidgetExpressiveTheme.AlertsHeaderState.EMPTY_FAVORITES
                    cachedLoadingRows.isNotEmpty() -> WidgetExpressiveTheme.AlertsHeaderState.HAS_ALERTS
                    else -> WidgetExpressiveTheme.AlertsHeaderState.ALL_CLEAR
                }
                for (id in targetIds) {
                    val loading = RemoteViews(context.packageName, R.layout.widget_favorite_alerts)
                    if (isExpressive) {
                        WidgetExpressiveTheme.applyAlertsWidgetChrome(
                            context = context,
                            views = loading,
                            state = loadingHeaderState,
                            hasCriticalAlert = loadingTopCategory == com.tobus.data.model.servicealerts.ServiceAlertCategory.CRITICAL,
                            topAlertCategory = loadingTopCategory,
                        )
                    } else {
                        WidgetExpressiveTheme.restoreLiquidGlassAlertsChrome(
                            context = context,
                            views = loading,
                            state = loadingHeaderState,
                            palette = settings.routeColorPalette,
                            topAlertCategory = loadingTopCategory,
                        )
                    }
                    loading.setTextViewText(R.id.alerts_widget_subtitle, tr("Aggiorno avvisi GTT…", "Updating GTT alerts…"))
                    manager.partiallyUpdateAppWidget(id, loading)
                }
            }

            val netReady = BusMapWidgetProvider.isNetworkReadyForWidget(context)
            if (!showLoading && !useCachedOnly && !forceThemeSync && preloadedAlerts == null && favorites.isNotEmpty() && !netReady) {
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.WIDGET,
                    message = "Alerts widget rinviato (standby/rete non pronta)",
                    detail = "netReady=false favs=${favorites.size} -> JobScheduler retry",
                    severity = DiagSeverity.INFO,
                )
                WidgetRefreshJobScheduler.scheduleNetworkRetry(context)
                // Go on with what is known, so detours that have ended meanwhile disappear.
                useCachedOnly = true
            }

            val repo = GttRealtimeRepository.getInstance(context)
            val ramCachedAlerts = repo.lastKnownAlertsOrNull()
            val hasDiskRowsCache = useCachedOnly &&
                preloadedAlerts == null &&
                ramCachedAlerts == null &&
                favorites.isNotEmpty() &&
                FavoriteAlertsWidgetCache.hasSavedRows(context)

            val nowMillis: Long
            val rows: List<WidgetFavoriteAlertRow>
            val isOfflineError: Boolean
            if (hasDiskRowsCache) {
                rows = FavoriteAlertsWidgetCache.loadRows(context)
                nowMillis = FavoriteAlertsWidgetCache.loadUpdatedAtMillis(context).takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                isOfflineError = false
            } else {
                val fetchedAlerts: List<ServiceAlertInfo>? = when {
                    favorites.isEmpty() -> emptyList()
                    preloadedAlerts != null -> preloadedAlerts
                    useCachedOnly && ramCachedAlerts != null -> ramCachedAlerts
                    useCachedOnly && !netReady -> null
                    else -> withTimeoutOrNull(4_500L) {
                        runSuspendCatching { repo.fetchServiceAlertsNow() }.getOrNull()
                    } ?: ramCachedAlerts
                }

                if (!showLoading && !forceThemeSync && fetchedAlerts == null && favorites.isNotEmpty()) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Alerts widget preserva righe precedenti (rete/cache assenti)",
                        detail = "favs=${favorites.size}",
                        severity = DiagSeverity.WARN,
                    )
                    return
                }

                if (fetchedAlerts == null && favorites.isNotEmpty() && FavoriteAlertsWidgetCache.hasSavedRows(context)) {
                    rows = FavoriteAlertsWidgetCache.loadRows(context)
                    nowMillis = FavoriteAlertsWidgetCache.loadUpdatedAtMillis(context).takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                    isOfflineError = false
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Alerts widget riusa cache disco (${targetIds.size}w) → ${rows.size} avvisi preferite",
                        detail = "favs=${favorites.size} src=disk_fallback",
                        severity = DiagSeverity.INFO,
                        timestampMillis = nowMillis,
                    )
                } else {
                    val redrawMillis = System.currentTimeMillis()
                    // The widget shows when GTT last answered: known alerts may be redrawn long after.
                    nowMillis = repo.lastAlertsFetchMillis
                        .takeIf { it > 0L && fetchedAlerts != null && favorites.isNotEmpty() }
                        ?: redrawMillis
                    if (preloadedAlerts == null && !useCachedOnly && fetchedAlerts != null && settings.notifyFavoriteLineAlerts) {
                        prefs.setLastFavoriteAlertCheckMillis(nowMillis)
                        FavoriteAlertNotifier.processFetchedAlerts(
                            context = context,
                            alerts = fetchedAlerts,
                            postNotifications = true,
                            nowMillis = redrawMillis,
                        )
                    }
                    rows = if (favorites.isEmpty()) {
                        emptyList()
                    } else {
                        buildAlertRows(
                            alerts = fetchedAlerts.orEmpty(),
                            favoriteLines = favorites,
                            nowEpochSeconds = redrawMillis / 1000L,
                        )
                    }
                    isOfflineError = fetchedAlerts == null && favorites.isNotEmpty()

                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.WIDGET,
                        message = "Alerts widget aggiornato (${targetIds.size}w) → ${rows.size} avvisi preferite",
                        detail = "favs=${favorites.size} rawAlerts=${fetchedAlerts?.size ?: -1} src=${if (preloadedAlerts != null || useCachedOnly) "sync" else "net/cache"}",
                        severity = if (isOfflineError) DiagSeverity.WARN else DiagSeverity.OK,
                        timestampMillis = redrawMillis,
                    )

                    // Saving the empty rows of a failed read would show "all clear" on the next redraw.
                    if (!isOfflineError) {
                        FavoriteAlertsWidgetCache.saveRows(context, rows, updatedAtMillis = nowMillis)
                    }
                }
            }

            val timeStr = formatReadTime(readAtMillis = nowMillis, nowMillis = System.currentTimeMillis())
            val primaryOpenLine = rows.firstOrNull()?.primaryLine ?: favorites.firstOrNull().orEmpty()

            for (id in targetIds) {
                val options = if (providedOptions != null && id == onlyWidgetId) {
                    providedOptions
                } else {
                    manager.getAppWidgetOptions(id)
                }
                val (widthDp, heightDp) = resolveWidgetDimensionsDp(context, options)
                val profile = resolveLayoutProfile(widthDp, heightDp)
                FavoriteAlertsWidgetCache.saveLayoutProfile(context, id, profile)

                val views = buildWidgetRemoteViews(
                    context = context,
                    appWidgetId = id,
                    favorites = favorites,
                    rows = rows,
                    primaryOpenLine = primaryOpenLine,
                    timeStr = timeStr,
                    widthDp = widthDp,
                    profile = profile,
                    isOfflineError = isOfflineError,
                )
                try {
                    manager.updateAppWidget(id, views)
                    manager.notifyAppWidgetViewDataChanged(id, R.id.alerts_widget_list)
                } catch (e: Exception) {
                    Log.e(TAG, "Errore update widget avvisi $id: ${e.message}")
                }
            }
        }

        private fun buildWidgetRemoteViews(
            context: Context,
            appWidgetId: Int,
            favorites: List<String>,
            rows: List<WidgetFavoriteAlertRow>,
            primaryOpenLine: String,
            timeStr: String,
            widthDp: Int,
            profile: FavoriteAlertsWidgetCache.LayoutProfile,
            isOfflineError: Boolean,
        ): RemoteViews {
            val settings = ToBusPreferences.getInstance(context).currentSettings()
            val palette = settings.routeColorPalette
            val isExpressive = WidgetExpressiveTheme.isExpressive(settings)
            val views = RemoteViews(context.packageName, R.layout.widget_favorite_alerts)
            val densityPx = context.resources.displayMetrics.density
            val padPx = ((if (profile.isNarrowWidth || profile.isShortStrip) 10f else 12f) * densityPx).toInt()

            views.setTextViewText(
                R.id.alerts_widget_title,
                if (profile.isNarrowWidth) tr("Avvisi", "Alerts") else tr("Avvisi Preferite", "Favorite Alerts"),
            )

            val subtitleLines = formatMonitoredLinesSubtitle(
                favorites = favorites,
                timeStr = timeStr,
                isNarrow = profile.isNarrowWidth,
            )
            // Beside the barrier there is a little less room for the time
            views.setTextViewTextSize(R.id.alerts_widget_subtitle, TypedValue.COMPLEX_UNIT_SP, if (profile.isNarrowWidth) 10.5f else 12f)
            val favFullList = favorites.take(4).joinToString(", ") { lineDisplayName(it) } + if (favorites.size > 4) "…" else ""

            val hasAlerts = rows.isNotEmpty()
            val topCategory = rows.maxByOrNull { it.category.priority }?.category
            val headerState: WidgetExpressiveTheme.AlertsHeaderState
            when {
                favorites.isEmpty() -> {
                    headerState = WidgetExpressiveTheme.AlertsHeaderState.EMPTY_FAVORITES
                    views.setTextViewText(R.id.alerts_widget_icon, "★")
                    views.setTextViewText(R.id.alerts_widget_subtitle, tr("Nessuna linea preferita", "No favorite lines"))
                    views.setViewVisibility(R.id.alerts_widget_count_pill, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_list, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_empty_container, View.VISIBLE)
                    views.setTextViewText(
                        R.id.alerts_widget_empty_title,
                        tr("Aggiungi le tue linee ★", "Add your lines ★"),
                    )
                    views.setTextViewText(
                        R.id.alerts_widget_empty_body,
                        tr(
                            "Apri ToBus e tocca ★ sulle linee che usi per vedere qui deviazioni e avvisi GTT.",
                            "Open ToBus and tap ★ on the lines you use to see GTT detours and alerts here.",
                        ),
                    )
                }

                isOfflineError -> {
                    headerState = WidgetExpressiveTheme.AlertsHeaderState.OFFLINE_ERROR
                    views.setTextViewText(R.id.alerts_widget_icon, "!")
                    views.setTextViewText(R.id.alerts_widget_subtitle, "Offline · $timeStr")
                    views.setViewVisibility(R.id.alerts_widget_count_pill, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_list, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_empty_container, View.VISIBLE)
                    views.setTextViewText(
                        R.id.alerts_widget_empty_title,
                        tr("Feed GTT non raggiungibile", "GTT feed unreachable"),
                    )
                    views.setTextViewText(
                        R.id.alerts_widget_empty_body,
                        tr(
                            "Tocca aggiorna appena torna la connessione.",
                            "Tap refresh as soon as your connection is back.",
                        ),
                    )
                }

                hasAlerts -> {
                    headerState = WidgetExpressiveTheme.AlertsHeaderState.HAS_ALERTS
                    val iconGlyph = when (topCategory) {
                        com.tobus.data.model.servicealerts.ServiceAlertCategory.POSITIVE -> "✓"
                        com.tobus.data.model.servicealerts.ServiceAlertCategory.INFO -> "i"
                        else -> "!"
                    }
                    views.setTextViewText(R.id.alerts_widget_icon, iconGlyph)
                    views.setTextViewText(R.id.alerts_widget_subtitle, subtitleLines)
                    if (widthDp >= 185) {
                        views.setViewVisibility(R.id.alerts_widget_count_pill, View.VISIBLE)
                        val countLabel = when {
                            widthDp >= 280 -> if (rows.size == 1) tr("1 avviso", "1 alert") else "${rows.size} ${tr("avvisi", "alerts")}"
                            else -> "${rows.size}"
                        }
                        views.setTextViewText(R.id.alerts_widget_count_pill, countLabel)
                    } else {
                        views.setViewVisibility(R.id.alerts_widget_count_pill, View.GONE)
                    }
                    views.setViewVisibility(R.id.alerts_widget_list, View.VISIBLE)
                    views.setViewVisibility(R.id.alerts_widget_empty_container, View.GONE)

                    val serviceIntent = Intent(context, FavoriteAlertsWidgetService::class.java).apply {
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        data = Uri.parse("tobus://alerts-widget/$appWidgetId")
                    }
                    @Suppress("DEPRECATION")
                    views.setRemoteAdapter(R.id.alerts_widget_list, serviceIntent)
                    views.setEmptyView(R.id.alerts_widget_list, R.id.alerts_widget_empty_container)

                    val rowTemplateIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    val templateFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    } else {
                        PendingIntent.FLAG_UPDATE_CURRENT
                    }
                    val rowTemplatePending = PendingIntent.getActivity(
                        context,
                        appWidgetId + 8000,
                        rowTemplateIntent,
                        templateFlags,
                    )
                    views.setPendingIntentTemplate(R.id.alerts_widget_list, rowTemplatePending)
                }

                else -> {
                    headerState = WidgetExpressiveTheme.AlertsHeaderState.ALL_CLEAR
                    views.setTextViewText(R.id.alerts_widget_icon, "✓")
                    views.setTextViewText(R.id.alerts_widget_subtitle, subtitleLines)
                    views.setViewVisibility(R.id.alerts_widget_count_pill, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_list, View.GONE)
                    views.setViewVisibility(R.id.alerts_widget_empty_container, View.VISIBLE)
                    views.setTextViewText(
                        R.id.alerts_widget_empty_title,
                        allClearTitle(widthDp),
                    )
                    views.setTextViewText(
                        R.id.alerts_widget_empty_body,
                        // Under the shelter of a narrow widget there are two short lines of room
                        if (profile.isNarrowWidth) {
                            if (favorites.size == 1) tr("sulla linea $favFullList", "on line $favFullList")
                            else tr("sulle linee $favFullList", "on lines $favFullList")
                        } else if (favorites.size == 1) {
                            tr(
                                "Nessun avviso o deviazione attiva sulla linea $favFullList.",
                                "No active alerts or detours on line $favFullList.",
                            )
                        } else {
                            tr(
                                "Nessun avviso o deviazione attiva sulle linee $favFullList.",
                                "No active alerts or detours on lines $favFullList.",
                            )
                        },
                    )
                }
            }

            if (isExpressive) {
                WidgetExpressiveTheme.applyAlertsWidgetChrome(
                    context = context,
                    views = views,
                    state = headerState,
                    hasCriticalAlert = topCategory == com.tobus.data.model.servicealerts.ServiceAlertCategory.CRITICAL,
                    topAlertCategory = topCategory,
                )
            } else {
                WidgetExpressiveTheme.restoreLiquidGlassAlertsChrome(
                    context = context,
                    views = views,
                    state = headerState,
                    palette = palette,
                    topAlertCategory = topCategory,
                )
            }
            // The barrier of the app's notices takes the place of the "!" while a detour is in force on a favourite line
            val hasBarrier = topCategory == com.tobus.data.model.servicealerts.ServiceAlertCategory.DISRUPTION &&
                rows.any { it.category == topCategory && it.isActiveNow }
            if (hasBarrier) WidgetMiniatures.showDetourBarrier(context, views, R.id.alerts_widget_barrier, settings)
            views.setViewVisibility(R.id.alerts_widget_barrier, if (hasBarrier) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.alerts_widget_icon, if (hasBarrier) View.GONE else View.VISIBLE)
            // All regular: the quiet shelter of the empty lists, where there is room for it
            val hasShelter = headerState == WidgetExpressiveTheme.AlertsHeaderState.ALL_CLEAR &&
                showAlertsShelter(profile.heightDp, profile.isNarrowWidth, favorites.size)
            if (hasShelter) WidgetMiniatures.showShelter(context, views, R.id.alerts_widget_shelter, settings)
            views.setViewVisibility(R.id.alerts_widget_shelter, if (hasShelter) View.VISIBLE else View.GONE)
            views.setViewVisibility(
                R.id.alerts_widget_empty_body,
                if (showAlertsEmptyBody(hasShelter, profile.heightDp)) View.VISIBLE else View.GONE,
            )
            views.setViewPadding(R.id.alerts_widget_root, padPx, padPx, padPx, padPx)

            // Header & empty container open ToBus directly on the Alerts dialog
            val openAlertsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (favorites.isNotEmpty()) {
                    putExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG, true)
                    if (primaryOpenLine.isNotEmpty()) {
                        putExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE, primaryOpenLine)
                    }
                }
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId + 7000,
                openAlertsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.alerts_widget_header, openPending)
            views.setOnClickPendingIntent(R.id.alerts_widget_empty_container, openPending)

            // Refresh button
            val refreshIntent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
                action = ACTION_ALERTS_WIDGET_REFRESH
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                appWidgetId + 9000,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.alerts_widget_refresh_btn, refreshPending)

            return views
        }

        fun requestPinWidget(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, FavoriteAlertsWidgetProvider::class.java)
            return manager.requestPinAppWidget(provider, null, null)
        }
    }
}
