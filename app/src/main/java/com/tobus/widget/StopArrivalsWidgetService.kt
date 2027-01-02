package com.tobus.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.tobus.R
import com.tobus.core.EXTRA_OPEN_STOP_ID
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.preferences.ToBusPreferences
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject

internal data class WidgetEtaChip(
    val arrivalEpochSeconds: Long,
    val isRealtime: Boolean,
)

internal data class WidgetStopLineRow(
    val stopId: String,
    val lineCode: String,
    val headsign: String,
    /** Highlighted and listed first: one of the favourite lines. */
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
 * Sorted again, favourite lines first: once its first bus is gone a line may come after the others.
 */
internal fun StopWidgetCachedSnapshot.rowsStillValid(nowMillis: Long): List<WidgetStopLineRow> {
    val oldestValidSec = nowMillis / 1000L - PASSED_GRACE_SEC
    val canBeLive = nowMillis - updatedAtMillis <= LIVE_ROWS_MAX_AGE_MS
    return rows.mapNotNull { row ->
        val upcoming = row.arrivals
            .filter { it.arrivalEpochSeconds >= oldestValidSec }
            .map { if (canBeLive) it else it.copy(isRealtime = false) }
        if (upcoming.isEmpty()) null else row.copy(arrivals = upcoming)
    }.sortedWith(
        compareByDescending<WidgetStopLineRow> { it.isPrimaryLine }.thenBy { it.arrivals.first().arrivalEpochSeconds },
    )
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
        val isNarrow = density == StopWidgetRowCache.DensityMode.NARROW
        val views = RemoteViews(
            context.packageName,
            if (isNarrow) R.layout.widget_stop_line_item_narrow else R.layout.widget_stop_line_item,
        )
        val texts = stopRowTexts(row, System.currentTimeMillis() / 1000L, density) { epochSeconds ->
            synchronized(clockFormat) { clockFormat.format(Date(epochSeconds * 1000L)) }
        } ?: return views

        views.setTextViewText(R.id.widget_line_badge, lineDisplayName(row.lineCode))
        views.setTextViewText(
            R.id.widget_line_headsign,
            row.headsign.ifBlank { "${tr("Linea", "Line")} ${lineDisplayName(row.lineCode)}" },
        )
        views.setTextViewText(R.id.widget_line_eta, largeMinutes(texts, withMark = isNarrow))
        if (!isNarrow) views.setTextViewText(R.id.widget_line_status, texts.status)
        views.setViewVisibility(R.id.widget_line_next, if (texts.next == null) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.widget_line_next, texts.next.orEmpty())
        views.setContentDescription(R.id.widget_line_item_root, texts.spoken)

        if (isExpressive) {
            WidgetExpressiveTheme.applyStopRowChrome(context, views, row.isPrimaryLine, row.useCyanBadge, texts.isLive)
        } else {
            WidgetExpressiveTheme.restoreLiquidGlassStopRowChrome(
                context, views, palette, row.isPrimaryLine, row.useCyanBadge, texts.isLive,
            )
        }

        // Fill-in intent so tapping any line row opens ToBus directly on this favorite stop
        val fillIn = Intent().apply {
            putExtra(EXTRA_OPEN_STOP_ID, row.stopId)
        }
        views.setOnClickFillInIntent(R.id.widget_line_item_root, fillIn)

        return views
    }

    /** "3" large and "min" small on the same line. Without the status under it ([withMark]) the live mark goes before the number. */
    private fun largeMinutes(texts: StopRowTexts, withMark: Boolean): CharSequence = SpannableStringBuilder().apply {
        fun small(text: String) =
            append(text, RelativeSizeSpan(0.52f), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (withMark) small(if (texts.isLive) "● " else "○ ")
        append(texts.minutes)
        texts.unit?.let { small(" $it") }
    }

    override fun getLoadingView(): RemoteViews? = null

    /** The wide and the narrow row: a launcher keeps the old ones for a moment while the widget is resized. */
    override fun getViewTypeCount(): Int = 2

    override fun getItemId(position: Int): Long {
        val r = rows.getOrNull(position) ?: return position.toLong()
        return "${r.stopId}_${r.lineCode}_${r.headsign}".hashCode().toLong()
    }

    override fun hasStableIds(): Boolean = true
}

/** Beyond an hour the minutes are a sum to do in one's head: the clock says it better. */
private const val MAX_MINUTES_SHOWN = 59L

/**
 * What a row of the board says. [minutes] is the large text and [unit] the small word after it, null for "now" and for a clock.
 * A time from the timetable is never passed off as live: it always carries the hollow mark ○.
 */
internal data class StopRowTexts(
    val minutes: String,
    val unit: String?,
    val isLive: Boolean,
    /** Under the minutes: launchers keep a row as it was drawn, and the clock stays true while the minutes grow old. */
    val status: String,
    /** The departures after the first; null when there are none. */
    val next: String?,
    /** The whole row for a screen reader. */
    val spoken: String,
)

internal fun stopRowTexts(
    row: WidgetStopLineRow,
    nowSeconds: Long,
    density: StopWidgetRowCache.DensityMode,
    clockOf: (epochSeconds: Long) -> String,
): StopRowTexts? {
    val first = row.arrivals.firstOrNull() ?: return null
    fun minutesTo(arrival: WidgetEtaChip) = ((arrival.arrivalEpochSeconds - nowSeconds) / 60L).coerceAtLeast(0L)
    val clock = clockOf(first.arrivalEpochSeconds)
    val mins = minutesTo(first)
    val nowWord = tr("Ora", "Now")
    val isClock = mins > MAX_MINUTES_SHOWN
    val big = if (isClock) clock else if (mins == 0L) nowWord else "$mins"
    val mark = if (first.isRealtime) "●" else "○"
    val kind = if (first.isRealtime) "Live" else tr("Orario", "Sched.")
    val status = when {
        // The clock is already the large text
        isClock -> "$mark $kind"
        density == StopWidgetRowCache.DensityMode.WIDE -> "$mark $kind · $clock"
        else -> "$mark $clock"
    }
    val later = row.arrivals.drop(1).take(if (density == StopWidgetRowCache.DensityMode.NARROW) 1 else 2)
    val next = later.takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = tr("poi ", "then ")) { arrival ->
        val wait = minutesTo(arrival)
        (if (arrival.isRealtime) "" else "○ ") + if (wait > MAX_MINUTES_SHOWN) clockOf(arrival.arrivalEpochSeconds) else "$wait'"
    }
    val spoken = listOfNotNull(
        "${tr("Linea", "Line")} ${lineDisplayName(row.lineCode)}",
        row.headsign.ifBlank { null },
        if (isClock) clock else if (mins == 0L) "$nowWord, $clock" else "$mins ${tr("minuti", "minutes")}, $clock",
        if (first.isRealtime) tr("dal vivo", "live") else tr("da orario", "from the timetable"),
        later.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = tr("poi ", "then ")) { clockOf(it.arrivalEpochSeconds) },
    ).joinToString(", ")
    return StopRowTexts(big, if (isClock || mins == 0L) null else "min", first.isRealtime, status, next, spoken)
}
