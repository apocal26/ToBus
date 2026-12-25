package com.tobus.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.tobus.R
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.data.model.turinClockFormat
import com.tobus.data.preferences.ToBusPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

internal data class WidgetEtaChip(
    val arrivalEpochSeconds: Long,
    val isRealtime: Boolean,
)

internal data class WidgetStopLineRow(
    val stopId: String,
    val lineCode: String,
    val headsign: String,
    val isPrimaryLine: Boolean,
    val useCyanBadge: Boolean,
    val arrivals: List<WidgetEtaChip>,
)

internal data class StopWidgetCachedSnapshot(
    val stopId: String,
    val updatedAtMillis: Long,
    val rows: List<WidgetStopLineRow>,
    /** Line filter of the widget when the board was read; null = saved by v1.1.0, which did not store it. */
    val selectedLines: Set<String>? = null,
) {
    /** A widget keeps one board only: after changing stop or lines the saved one is about something else. */
    fun isFor(wantedStopId: String, wantedLines: Set<String>): Boolean =
        stopId.equals(wantedStopId, ignoreCase = true) &&
            (selectedLines == null || selectedLines == lineFilterKey(wantedLines))
}

internal fun lineFilterKey(lines: Set<String>): Set<String> =
    lines.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()

/** Same limit the app uses to accept vehicles from the disk cache. */
private const val LIVE_ROWS_MAX_AGE_MS = 5L * 60_000L

/** A departure stays on the board this long after its time. */
private const val PASSED_GRACE_SEC = 60L

/** When the first departure now on the board has to leave it; null when the board has none. */
internal fun StopWidgetCachedSnapshot.nextDepartureGoneAtMillis(nowMillis: Long): Long? =
    rowsStillValid(nowMillis).flatMap { it.arrivals }.minOfOrNull { it.arrivalEpochSeconds }
        ?.let { (it + PASSED_GRACE_SEC + 1L) * 1_000L }

/**
 * What a saved board can still honestly show at [nowMillis]. The widget is redrawn from saved rows
 * when there is no network, on resize and on theme change, even hours later: buses that already
 * passed must go, and an old forecast is no longer "Live" (24/12, stop 1949 offline for 40 minutes:
 * the widget kept saying "● 16 min" for a bus gone 23 minutes before).
 * The 60 seconds of grace are the ones used for the arrivals in the app.
 */
internal fun StopWidgetCachedSnapshot.rowsStillValid(nowMillis: Long): List<WidgetStopLineRow> {
    val oldestValidSec = nowMillis / 1000L - PASSED_GRACE_SEC
    val canBeLive = nowMillis - updatedAtMillis <= LIVE_ROWS_MAX_AGE_MS
    return rows.mapNotNull { row ->
        val upcoming = row.arrivals
            .filter { it.arrivalEpochSeconds >= oldestValidSec }
            .map { if (canBeLive) it else it.copy(isRealtime = false) }
        if (upcoming.isEmpty()) null else row.copy(arrivals = upcoming)
    }
}

/**
 * Lightweight synchronized persistence for rendered stop widget lines and per-widget responsive
 * width tiers so [StopArrivalsWidgetService] renders rows in <2ms without blocking binder threads.
 */
internal object StopWidgetRowCache {
    private const val PREFS_NAME = "tobus_stop_widget_rows_v1"

    enum class DensityMode(val id: Int) {
        NARROW(0),
        STANDARD(1),
        WIDE(2);

        companion object {
            fun fromId(id: Int): DensityMode = entries.firstOrNull { it.id == id } ?: STANDARD
        }
    }

    fun saveRows(
        context: Context,
        appWidgetId: Int,
        stopId: String,
        rows: List<WidgetStopLineRow>,
        selectedLines: Set<String>,
        updatedAtMillis: Long = System.currentTimeMillis(),
    ) {
        val arr = JSONArray()
        for (row in rows) {
            val etaArr = JSONArray()
            for (eta in row.arrivals) {
                etaArr.put(
                    JSONObject()
                        .put("t", eta.arrivalEpochSeconds)
                        .put("rt", eta.isRealtime),
                )
            }
            arr.put(
                JSONObject()
                    .put("sid", row.stopId)
                    .put("line", row.lineCode)
                    .put("head", row.headsign)
                    .put("pri", row.isPrimaryLine)
                    .put("cyan", row.useCyanBadge)
                    .put("etas", etaArr),
            )
        }
        val payload = JSONObject()
            .put("stopId", stopId)
            .put("ts", updatedAtMillis)
            .put("rows", arr)
            .put("lines", JSONArray(lineFilterKey(selectedLines)))
            .toString()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(keyForWidget(appWidgetId), payload)
            .apply()
    }

    fun saveDensity(context: Context, appWidgetId: Int, mode: DensityMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(densityKey(appWidgetId), mode.id)
            .apply()
    }

    fun loadDensity(context: Context, appWidgetId: Int): DensityMode {
        val id = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(densityKey(appWidgetId), DensityMode.STANDARD.id)
        return DensityMode.fromId(id)
    }

    fun loadSnapshot(context: Context, appWidgetId: Int): StopWidgetCachedSnapshot? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(keyForWidget(appWidgetId), null)
            ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val stopId = obj.optString("stopId", "")
            val updatedAt = obj.optLong("ts", 0L)
            val lines = obj.optJSONArray("lines")?.let { saved ->
                (0 until saved.length()).map { saved.optString(it) }.toSet()
            }
            val arr = obj.optJSONArray("rows") ?: return StopWidgetCachedSnapshot(stopId, updatedAt, emptyList(), lines)
            val out = ArrayList<WidgetStopLineRow>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val etasJson = item.optJSONArray("etas")
                val etas = ArrayList<WidgetEtaChip>(etasJson?.length() ?: 0)
                if (etasJson != null) {
                    for (j in 0 until etasJson.length()) {
                        val e = etasJson.optJSONObject(j) ?: continue
                        etas.add(
                            WidgetEtaChip(
                                arrivalEpochSeconds = e.optLong("t", 0L),
                                isRealtime = e.optBoolean("rt", false),
                            ),
                        )
                    }
                }
                out.add(
                    WidgetStopLineRow(
                        stopId = item.optString("sid", ""),
                        lineCode = item.optString("line", ""),
                        headsign = item.optString("head", ""),
                        isPrimaryLine = item.optBoolean("pri", false),
                        useCyanBadge = item.optBoolean("cyan", false),
                        arrivals = etas,
                    ),
                )
            }
            StopWidgetCachedSnapshot(stopId = stopId, updatedAtMillis = updatedAt, rows = out, selectedLines = lines)
        }.getOrNull()
    }

    /**
     * The board to show when a new read failed: the saved one, if it is about the same stop and lines.
     * Otherwise it is deleted, because the list on screen is always filled from here: after switching
     * from stop A to B without network, the buses of A were listed under the name of B.
     */
    fun boardAfterFailedRead(
        context: Context,
        appWidgetId: Int,
        stopId: String,
        selectedLines: Set<String>,
    ): StopWidgetCachedSnapshot? {
        val saved = loadSnapshot(context, appWidgetId) ?: return null
        if (saved.isFor(stopId, selectedLines)) return saved
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(keyForWidget(appWidgetId))
            .apply()
        return null
    }

    fun clearWidget(context: Context, appWidgetId: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(keyForWidget(appWidgetId))
            .remove(densityKey(appWidgetId))
            .apply()
    }

    private fun keyForWidget(appWidgetId: Int): String = "w_$appWidgetId"
    private fun densityKey(appWidgetId: Int): String = "d_$appWidgetId"
}

/**
 * Scrollable RemoteViewsService backing [StopArrivalsWidgetProvider]'s ListView so a single
 * favorite stop widget clearly displays incoming lines and arrivals across every widget size.
 */
class StopArrivalsWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return StopArrivalsRemoteViewsFactory(applicationContext, appWidgetId)
    }
}

private class StopArrivalsRemoteViewsFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var rows: List<WidgetStopLineRow> = emptyList()
    @Volatile
    private var density: StopWidgetRowCache.DensityMode = StopWidgetRowCache.DensityMode.STANDARD
    @Volatile
    private var palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD
    @Volatile
    private var isExpressive: Boolean = false
    private val clockFormat = turinClockFormat()

    override fun onCreate() {
        reloadState()
    }

    override fun onDataSetChanged() {
        reloadState()
    }

    private fun reloadState() {
        rows = StopWidgetRowCache.loadSnapshot(context, appWidgetId)
            ?.rowsStillValid(System.currentTimeMillis())
            .orEmpty()
        density = StopWidgetRowCache.loadDensity(context, appWidgetId)
        val settings = ToBusPreferences.getInstance(context).currentSettings()
        palette = settings.routeColorPalette
        isExpressive = WidgetExpressiveTheme.isExpressive(settings)
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    override fun getViewAt(position: Int): RemoteViews {
        val row = rows.getOrNull(position)
            ?: return RemoteViews(context.packageName, R.layout.widget_stop_line_item)
        val views = RemoteViews(context.packageName, R.layout.widget_stop_line_item)
        val activePalette = palette
        val expressive = isExpressive
        val activeDensity = density

        views.setTextViewText(R.id.widget_line_badge, lineDisplayName(row.lineCode))

        val headsignLabel = if (row.headsign.isNotBlank()) {
            "→ ${row.headsign}"
        } else {
            "${tr("Linea", "Line")} ${lineDisplayName(row.lineCode)}"
        }
        views.setTextViewText(R.id.widget_line_headsign, headsignLabel)

        val hasAnyLive = row.arrivals.any { it.isRealtime }
        if (activeDensity == StopWidgetRowCache.DensityMode.NARROW) {
            views.setViewVisibility(R.id.widget_line_status, View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_line_status, View.VISIBLE)
            views.setTextViewText(
                R.id.widget_line_status,
                if (hasAnyLive) "● Live" else tr("○ Orario", "○ Sched."),
            )
        }

        if (expressive) {
            WidgetExpressiveTheme.applyStopRowChrome(
                context = context,
                views = views,
                isPrimaryLine = row.isPrimaryLine,
                useSecondaryBadge = row.useCyanBadge,
                hasAnyLive = hasAnyLive,
            )
        } else {
            WidgetExpressiveTheme.restoreLiquidGlassStopRowChrome(
                context = context,
                views = views,
                palette = activePalette,
                isPrimaryLine = row.isPrimaryLine,
                useSecondaryBadge = row.useCyanBadge,
                hasAnyLive = hasAnyLive,
            )
        }

        val nowMillis = System.currentTimeMillis()
        val etaIds = intArrayOf(R.id.widget_line_eta1, R.id.widget_line_eta2, R.id.widget_line_eta3)
        val maxChips = if (activeDensity == StopWidgetRowCache.DensityMode.NARROW) 2 else 3
        val visibleArrivalCount = row.arrivals.size.coerceAtMost(maxChips)
        val nowWord = tr("Ora", "Now")
        for (idx in etaIds.indices) {
            val viewId = etaIds[idx]
            val item = if (idx < maxChips) row.arrivals.getOrNull(idx) else null
            if (item == null) {
                views.setViewVisibility(viewId, View.GONE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                val diffSec = item.arrivalEpochSeconds - (nowMillis / 1000L)
                val mins = (diffSec / 60L).toInt().coerceAtLeast(0)
                val clock = synchronized(clockFormat) {
                    clockFormat.format(Date(item.arrivalEpochSeconds * 1000L))
                }
                val label = formatEtaChipLabel(
                    mins = mins,
                    clock = clock,
                    isRealtime = item.isRealtime,
                    index = idx,
                    visibleArrivalCount = visibleArrivalCount,
                    density = activeDensity,
                    nowWord = nowWord,
                )
                views.setTextViewText(viewId, label)
                if (expressive) {
                    WidgetExpressiveTheme.applyStopEtaChip(
                        context = context,
                        views = views,
                        viewId = viewId,
                        isRealtime = item.isRealtime,
                        isFirst = idx == 0,
                    )
                } else {
                    WidgetExpressiveTheme.restoreLiquidGlassStopEtaChip(
                        context = context,
                        views = views,
                        viewId = viewId,
                        isRealtime = item.isRealtime,
                        isFirst = idx == 0,
                    )
                }
            }
        }

        // Fill-in intent so tapping any line row opens ToBus directly on this favorite stop
        val fillIn = Intent().apply {
            putExtra(StopArrivalsWidgetProvider.EXTRA_OPEN_STOP_ID, row.stopId)
        }
        views.setOnClickFillInIntent(R.id.widget_line_item_root, fillIn)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long {
        val r = rows.getOrNull(position) ?: return position.toLong()
        return "${r.stopId}_${r.lineCode}_${r.headsign}".hashCode().toLong()
    }

    override fun hasStableIds(): Boolean = true
}

internal fun formatEtaChipLabel(
    mins: Int,
    clock: String,
    isRealtime: Boolean,
    index: Int,
    visibleArrivalCount: Int,
    density: StopWidgetRowCache.DensityMode,
    nowWord: String,
): String {
    val dot = if (isRealtime) "● " else "○ "
    return when (density) {
        StopWidgetRowCache.DensityMode.NARROW -> {
            when (index) {
                0 -> {
                    val minText = if (mins <= 0) nowWord else "$mins min"
                    "$dot$minText"
                }
                else -> {
                    val minText = if (mins <= 0) nowWord else "${mins}'"
                    "$dot$minText"
                }
            }
        }
        StopWidgetRowCache.DensityMode.STANDARD -> {
            when (index) {
                0 -> {
                    val minText = if (mins <= 0) nowWord else "$mins min"
                    "$dot$minText · $clock"
                }
                1 -> {
                    val minText = if (mins <= 0) nowWord else "${mins}'"
                    if (visibleArrivalCount <= 2) "$dot$minText · $clock" else "$dot$minText"
                }
                else -> {
                    val minText = if (mins <= 0) nowWord else "${mins}'"
                    "$dot$minText"
                }
            }
        }
        StopWidgetRowCache.DensityMode.WIDE -> {
            when (index) {
                0 -> {
                    val minText = if (mins <= 0) nowWord else "$mins min"
                    "$dot$minText · $clock"
                }
                else -> {
                    val minText = if (mins <= 0) nowWord else "${mins}'"
                    "$dot$minText · $clock"
                }
            }
        }
    }
}
