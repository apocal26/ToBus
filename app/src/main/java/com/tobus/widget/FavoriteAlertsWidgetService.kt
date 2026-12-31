package com.tobus.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.notifications.FavoriteAlertNotifier
import org.json.JSONArray
import org.json.JSONObject

internal data class WidgetFavoriteAlertRow(
    val id: String,
    val primaryLine: String,
    val matchedLines: List<String>,
    val title: String,
    val body: String,
    val statusLabel: String,
    val isActiveNow: Boolean,
    val category: ServiceAlertCategory = ServiceAlertCategory.INFO,
    /** End declared by GTT; null when open-ended, or when saved by v1.1.0. */
    val endsAtEpochSeconds: Long? = null,
)

/**
 * Lightweight synchronized persistence for rendered Favorite Alerts widget rows and per-widget
 * layout metrics so [FavoriteAlertsWidgetService] loads items in <2ms without network I/O.
 */
internal object FavoriteAlertsWidgetCache {
    private const val PREFS_NAME = "tobus_alerts_widget_rows_v1"

    enum class DensityMode(val id: Int) {
        COMPACT(0),
        STANDARD(1),
        EXPANDED(2);

        companion object {
            fun fromId(id: Int): DensityMode = entries.firstOrNull { it.id == id } ?: STANDARD
        }
    }

    data class LayoutProfile(
        val density: DensityMode = DensityMode.STANDARD,
        val isShortStrip: Boolean = false,
        val isNarrowWidth: Boolean = false,
        /** 0 when not known yet (widgets placed by an older version, until their next update). */
        val heightDp: Int = 0,
    )

    fun saveRows(
        context: Context,
        rows: List<WidgetFavoriteAlertRow>,
        updatedAtMillis: Long = System.currentTimeMillis(),
    ) {
        val arr = JSONArray()
        for (row in rows) {
            val linesArr = JSONArray()
            row.matchedLines.forEach { linesArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", row.id)
                    .put("pri", row.primaryLine)
                    .put("lines", linesArr)
                    .put("title", row.title)
                    .put("body", row.body)
                    .put("status", row.statusLabel)
                    .put("active", row.isActiveNow)
                    .put("cat", row.category.id)
                    .put("until", row.endsAtEpochSeconds ?: 0L),
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ROWS, arr.toString())
            .putLong(KEY_ROWS_UPDATED_AT, updatedAtMillis)
            .apply()
    }

    fun hasSavedRows(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .contains(KEY_ROWS)

    fun loadUpdatedAtMillis(context: Context): Long =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_ROWS_UPDATED_AT, 0L)

    /** Saved rows, without the alerts that have ended since: offline nobody else would remove them. */
    fun loadRows(context: Context, nowMillis: Long = System.currentTimeMillis()): List<WidgetFavoriteAlertRow> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ROWS, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<WidgetFavoriteAlertRow>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val endsAt = obj.optLong("until", 0L).takeIf { it > 0L }
                if (endsAt != null && endsAt < nowMillis / 1000L) continue
                val linesJson = obj.optJSONArray("lines")
                val lines = ArrayList<String>(linesJson?.length() ?: 0)
                if (linesJson != null) {
                    for (j in 0 until linesJson.length()) {
                        val line = linesJson.optString(j, "").trim()
                        if (line.isNotEmpty()) lines.add(line)
                    }
                }
                out.add(
                    WidgetFavoriteAlertRow(
                        id = obj.optString("id", "alert_$i"),
                        primaryLine = obj.optString("pri", lines.firstOrNull().orEmpty()),
                        matchedLines = lines,
                        title = obj.optString("title", ""),
                        body = obj.optString("body", ""),
                        statusLabel = obj.optString("status", ""),
                        isActiveNow = obj.optBoolean("active", true),
                        category = ServiceAlertCategory.fromId(
                            if (obj.isNull("cat")) null else obj.optString("cat", ""),
                        ),
                        endsAtEpochSeconds = endsAt,
                    ),
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun saveLayoutProfile(context: Context, appWidgetId: Int, profile: LayoutProfile) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(densityKey(appWidgetId), profile.density.id)
            .putBoolean(shortKey(appWidgetId), profile.isShortStrip)
            .putBoolean(narrowKey(appWidgetId), profile.isNarrowWidth)
            .putInt(heightKey(appWidgetId), profile.heightDp)
            .apply()
    }

    fun loadLayoutProfile(context: Context, appWidgetId: Int): LayoutProfile {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val id = prefs.getInt(densityKey(appWidgetId), DensityMode.STANDARD.id)
        return LayoutProfile(
            density = DensityMode.fromId(id),
            isShortStrip = prefs.getBoolean(shortKey(appWidgetId), false),
            isNarrowWidth = prefs.getBoolean(narrowKey(appWidgetId), false),
            heightDp = prefs.getInt(heightKey(appWidgetId), 0),
        )
    }

    fun clearWidget(context: Context, appWidgetId: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(densityKey(appWidgetId))
            .remove(shortKey(appWidgetId))
            .remove(narrowKey(appWidgetId))
            .remove(heightKey(appWidgetId))
            .apply()
    }

    private const val KEY_ROWS = "shared_alert_rows_v1"
    private const val KEY_ROWS_UPDATED_AT = "shared_alert_rows_ts_v1"
    private fun densityKey(appWidgetId: Int): String = "density_$appWidgetId"
    private fun shortKey(appWidgetId: Int): String = "short_$appWidgetId"
    private fun narrowKey(appWidgetId: Int): String = "narrow_$appWidgetId"
    private fun heightKey(appWidgetId: Int): String = "height_$appWidgetId"
}

/**
 * Scrollable [RemoteViewsService] backing [FavoriteAlertsWidgetProvider]'s ListView so active
 * GTT alerts on favorite lines stay crisp, scannable, and well-proportioned across every size.
 */
class FavoriteAlertsWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        return FavoriteAlertsRemoteViewsFactory(applicationContext, appWidgetId)
    }
}

private class FavoriteAlertsRemoteViewsFactory(
    private val context: Context,
    private val appWidgetId: Int,
) : RemoteViewsService.RemoteViewsFactory {

    @Volatile
    private var rows: List<WidgetFavoriteAlertRow> = emptyList()

    @Volatile
    private var profile: FavoriteAlertsWidgetCache.LayoutProfile = FavoriteAlertsWidgetCache.LayoutProfile()

    @Volatile
    private var palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD

    @Volatile
    private var isExpressive: Boolean = false

    override fun onCreate() {
        reloadState()
    }

    override fun onDataSetChanged() {
        reloadState()
    }

    private fun reloadState() {
        rows = FavoriteAlertsWidgetCache.loadRows(context)
        profile = FavoriteAlertsWidgetCache.loadLayoutProfile(context, appWidgetId)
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
            ?: return RemoteViews(context.packageName, R.layout.widget_favorite_alert_item)
        val views = RemoteViews(context.packageName, R.layout.widget_favorite_alert_item)
        val activePalette = palette
        val expressive = isExpressive
        val activeProfile = profile
        val isSingleAlert = rows.size == 1

        // Show up to 2 line pills in narrow widths, or up to 3 pills + "+N" badge in wider widgets
        val maxPills = if (activeProfile.isNarrowWidth) 2 else 3
        val pillIds = intArrayOf(R.id.widget_alert_line1, R.id.widget_alert_line2, R.id.widget_alert_line3)
        val visiblePillIds = ArrayList<Int>(3)
        for (i in pillIds.indices) {
            val line = if (i < maxPills) row.matchedLines.getOrNull(i) else null
            if (line == null) {
                views.setViewVisibility(pillIds[i], View.GONE)
            } else {
                views.setViewVisibility(pillIds[i], View.VISIBLE)
                views.setTextViewText(pillIds[i], lineDisplayName(line))
                visiblePillIds.add(pillIds[i])
            }
        }
        val extraCount = (row.matchedLines.size - maxPills).coerceAtLeast(0)
        if (extraCount > 0) {
            views.setViewVisibility(R.id.widget_alert_line_more, View.VISIBLE)
            views.setTextViewText(R.id.widget_alert_line_more, "+$extraCount")
        } else {
            views.setViewVisibility(R.id.widget_alert_line_more, View.GONE)
        }

        val effectiveStatus = if (activeProfile.isNarrowWidth) {
            val dot = if (row.isActiveNow) "●" else "○"
            "$dot ${row.category.label}"
        } else {
            row.statusLabel
        }
        views.setTextViewText(R.id.widget_alert_status, effectiveStatus)

        if (expressive) {
            WidgetExpressiveTheme.applyAlertRowChrome(
                context = context,
                views = views,
                category = row.category,
                isActiveNow = row.isActiveNow,
                visibleLinePillIds = visiblePillIds.toIntArray(),
                hasExtraMoreBadge = extraCount > 0,
            )
        } else {
            WidgetExpressiveTheme.restoreLiquidGlassAlertRowChrome(
                context = context,
                views = views,
                palette = activePalette,
                category = row.category,
                isActiveNow = row.isActiveNow,
                visibleLinePillIds = visiblePillIds.toIntArray(),
                hasExtraMoreBadge = extraCount > 0,
            )
        }

        val (titleMaxLines, bodyMaxLines) = resolveAlertLineLimits(
            profile = activeProfile,
            isSingleAlert = isSingleAlert,
            fontScale = context.resources.configuration.fontScale,
        )
        views.setTextViewText(R.id.widget_alert_title, row.title)
        views.setInt(R.id.widget_alert_title, "setMaxLines", titleMaxLines)

        val hasDistinctBody = row.body.isNotBlank() && !row.body.equals(row.title, ignoreCase = true)
        if (hasDistinctBody && bodyMaxLines > 0) {
            views.setViewVisibility(R.id.widget_alert_body, View.VISIBLE)
            views.setTextViewText(R.id.widget_alert_body, row.body)
            views.setInt(R.id.widget_alert_body, "setMaxLines", bodyMaxLines)
        } else {
            views.setViewVisibility(R.id.widget_alert_body, View.GONE)
        }

        // Fill-in intent opens ToBus directly on the Alerts dialog for the primary affected line
        val fillIn = Intent().apply {
            putExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG, true)
            putExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE, row.primaryLine)
        }
        views.setOnClickFillInIntent(R.id.widget_alert_item_root, fillIn)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long {
        val row = rows.getOrNull(position) ?: return position.toLong()
        return row.id.hashCode().toLong()
    }

    override fun hasStableIds(): Boolean = true
}

/** Header, margins and the parts of a card that are not text, in dp. */
private const val ALERT_FIXED_HEIGHT_DP = 98f
private const val ALERT_TITLE_LINE_DP = 19f
private const val ALERT_BODY_LINE_DP = 17f

/** Most lines of title and of text for a notice. The only notice of a tall widget takes the height there is: it was left empty. */
internal fun resolveAlertLineLimits(
    profile: FavoriteAlertsWidgetCache.LayoutProfile,
    isSingleAlert: Boolean,
    fontScale: Float = 1f,
): Pair<Int, Int> {
    if (profile.isShortStrip) {
        return if (isSingleAlert) 1 to 1 else 1 to 0
    }
    val isExpanded = profile.density == FavoriteAlertsWidgetCache.DensityMode.EXPANDED
    if (!isSingleAlert) {
        val isTall = isExpanded || profile.heightDp >= 216
        val body = if (isTall) 3 else if (profile.density == FavoriteAlertsWidgetCache.DensityMode.STANDARD) 2 else 1
        return 2 to body
    }
    val title = if (isExpanded || profile.isNarrowWidth) 3 else 2
    val least = when (profile.density) {
        FavoriteAlertsWidgetCache.DensityMode.COMPACT -> 2
        FavoriteAlertsWidgetCache.DensityMode.STANDARD -> 4
        FavoriteAlertsWidgetCache.DensityMode.EXPANDED -> 6
    }
    val fitting = (profile.heightDp - ALERT_FIXED_HEIGHT_DP - title * ALERT_TITLE_LINE_DP * fontScale) / (ALERT_BODY_LINE_DP * fontScale)
    return title to maxOf(least, fitting.toInt())
}
