package com.tobus.widget

import android.content.Context
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.tobus.R
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.UserWidgetSettings

/**
 * Material You / Material 3 Expressive theming helpers for Home Screen [RemoteViews] widgets.
 *
 * Strictly invoked ONLY when [UserWidgetSettings.appVisualStyle] == [AppVisualStyle.MATERIAL_EXPRESSIVE].
 * On Android 12+ (API 31+), uses [RemoteViews.setColorStateList] backed by `@android:color/system_*`
 * resources in `values-v31` / `values-night-v31` so placed widgets dynamically track both the user's
 * wallpaper palette and Light/Dark system theme switches directly inside the launcher.
 * On Android 7–11 (API 24–30), resolves the calibrated Light/Dark tonal fallback resources cleanly.
 *
 * Liquid Glass widgets never call these helpers and remain 100% untouched.
 */
internal object WidgetExpressiveTheme {

    enum class AlertsHeaderState {
        EMPTY_FAVORITES,
        OFFLINE_ERROR,
        HAS_ALERTS,
        ALL_CLEAR,
    }

    fun isExpressive(settings: UserWidgetSettings): Boolean =
        settings.appVisualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE

    fun applyTextColor(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        @ColorRes colorRes: Int,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(viewId, "setTextColor", colorRes)
        } else {
            views.setTextColor(viewId, ContextCompat.getColor(context, colorRes))
        }
    }

    fun applyImageTint(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        @ColorRes colorRes: Int,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(viewId, "setImageTintList", colorRes)
        } else {
            views.setInt(viewId, "setColorFilter", ContextCompat.getColor(context, colorRes))
        }
    }

    fun applyMapWidgetChrome(
        context: Context,
        views: RemoteViews,
        useSecondaryBadge: Boolean,
    ) {
        views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_exp_bg_rounded)
        views.setInt(R.id.widget_header_pill, "setBackgroundResource", R.drawable.widget_exp_map_pill)
        views.setInt(
            R.id.widget_line_badge,
            "setBackgroundResource",
            if (useSecondaryBadge) R.drawable.widget_exp_line_badge_dir1 else R.drawable.widget_exp_line_badge,
        )
        applyTextColor(
            context = context,
            views = views,
            viewId = R.id.widget_line_badge,
            colorRes = if (useSecondaryBadge) R.color.widget_exp_on_tertiary else R.color.widget_exp_on_primary,
        )
        views.setImageViewResource(R.id.widget_live_dot, R.drawable.widget_exp_live_dot)
        applyTextColor(context, views, R.id.widget_status_text, R.color.widget_exp_on_surface)
        views.setInt(R.id.widget_refresh_btn, "setBackgroundResource", R.drawable.widget_exp_refresh_btn)
        applyImageTint(context, views, R.id.widget_refresh_btn, R.color.widget_exp_on_primary_container)
        views.setInt(R.id.widget_time_pill, "setBackgroundResource", R.drawable.widget_exp_map_pill)
        applyTextColor(context, views, R.id.widget_time_pill, R.color.widget_exp_on_surface_variant)
    }

    fun applyStopWidgetChrome(
        context: Context,
        views: RemoteViews,
    ) {
        views.setInt(R.id.stop_widget_root, "setBackgroundResource", R.drawable.widget_exp_bg_rounded)
        applyTextColor(context, views, R.id.stop_widget_star, R.color.widget_exp_primary)
        applyTextColor(context, views, R.id.stop_widget_title, R.color.widget_exp_on_surface)
        applyTextColor(context, views, R.id.stop_widget_subtitle, R.color.widget_exp_on_surface_variant)
        views.setInt(R.id.stop_widget_switch_btn, "setBackgroundResource", R.drawable.widget_exp_switcher_pill)
        applyTextColor(context, views, R.id.stop_widget_switch_btn, R.color.widget_exp_on_secondary_container)
        views.setInt(R.id.stop_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_exp_refresh_btn)
        applyImageTint(context, views, R.id.stop_widget_refresh_btn, R.color.widget_exp_on_primary_container)
        views.setInt(R.id.stop_widget_scroll_hint, "setBackgroundResource", R.drawable.widget_exp_bottom_fade)
        views.setInt(R.id.stop_widget_scroll_chevron, "setBackgroundResource", R.drawable.widget_exp_scroll_chevron)
        applyImageTint(context, views, R.id.stop_widget_scroll_chevron, R.color.widget_exp_on_secondary_container)
        views.setInt(R.id.stop_widget_empty_text, "setBackgroundResource", R.drawable.widget_exp_row_bg)
        applyTextColor(context, views, R.id.stop_widget_empty_text, R.color.widget_exp_on_surface_variant)
    }

    fun applyStopRowChrome(
        context: Context,
        views: RemoteViews,
        isPrimaryLine: Boolean,
        useSecondaryBadge: Boolean,
        hasAnyLive: Boolean,
    ) {
        views.setInt(
            R.id.widget_line_card,
            "setBackgroundResource",
            if (isPrimaryLine) R.drawable.widget_exp_row_highlight_bg else R.drawable.widget_exp_row_bg,
        )
        val badgeBg = when {
            isPrimaryLine && useSecondaryBadge -> R.drawable.widget_exp_line_badge_dir1
            isPrimaryLine -> R.drawable.widget_exp_line_badge
            else -> R.drawable.widget_exp_badge_neutral
        }
        val badgeInkRes = when {
            isPrimaryLine && useSecondaryBadge -> R.color.widget_exp_on_tertiary
            isPrimaryLine -> R.color.widget_exp_on_primary
            else -> R.color.widget_exp_on_secondary_container
        }
        views.setInt(R.id.widget_line_badge, "setBackgroundResource", badgeBg)
        applyTextColor(context, views, R.id.widget_line_badge, badgeInkRes)
        applyTextColor(
            context = context,
            views = views,
            viewId = R.id.widget_line_headsign,
            colorRes = if (isPrimaryLine) R.color.widget_exp_on_primary_container else R.color.widget_exp_on_surface,
        )
        applyTextColor(
            context = context,
            views = views,
            viewId = R.id.widget_line_status,
            colorRes = if (hasAnyLive) R.color.widget_exp_live_ink else R.color.widget_exp_on_surface_variant,
        )
    }

    fun applyStopEtaChip(
        context: Context,
        views: RemoteViews,
        viewId: Int,
        isRealtime: Boolean,
        isFirst: Boolean,
    ) {
        val useLiveChip = isRealtime && isFirst
        views.setInt(
            viewId,
            "setBackgroundResource",
            if (useLiveChip) R.drawable.widget_exp_eta_live else R.drawable.widget_exp_eta_sched,
        )
        val inkRes = when {
            useLiveChip -> R.color.widget_exp_live_ink
            isRealtime -> R.color.widget_exp_on_surface
            else -> R.color.widget_exp_on_surface_variant
        }
        applyTextColor(context, views, viewId, inkRes)
    }

    fun applyAlertsWidgetChrome(
        context: Context,
        views: RemoteViews,
        state: AlertsHeaderState,
        hasCriticalAlert: Boolean = false,
    ) {
        views.setInt(R.id.alerts_widget_root, "setBackgroundResource", R.drawable.widget_exp_bg_rounded)
        applyTextColor(context, views, R.id.alerts_widget_title, R.color.widget_exp_on_surface)
        applyTextColor(context, views, R.id.alerts_widget_subtitle, R.color.widget_exp_on_surface_variant)
        views.setInt(R.id.alerts_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_exp_refresh_btn)
        applyImageTint(context, views, R.id.alerts_widget_refresh_btn, R.color.widget_exp_on_primary_container)
        views.setInt(R.id.alerts_widget_scroll_hint, "setBackgroundResource", R.drawable.widget_exp_bottom_fade)
        views.setInt(R.id.alerts_widget_scroll_chevron, "setBackgroundResource", R.drawable.widget_exp_scroll_chevron)
        applyImageTint(context, views, R.id.alerts_widget_scroll_chevron, R.color.widget_exp_on_secondary_container)

        when (state) {
            AlertsHeaderState.EMPTY_FAVORITES -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_exp_alert_pill)
                applyTextColor(context, views, R.id.alerts_widget_icon, R.color.widget_exp_on_primary_container)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_exp_row_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, R.color.widget_exp_primary)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_exp_on_surface_variant)
            }

            AlertsHeaderState.OFFLINE_ERROR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_exp_switcher_pill)
                applyTextColor(context, views, R.id.alerts_widget_icon, R.color.widget_exp_on_secondary_container)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_exp_row_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, R.color.widget_exp_on_surface)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_exp_on_surface_variant)
            }

            AlertsHeaderState.HAS_ALERTS -> {
                val pillBg = if (hasCriticalAlert) R.drawable.widget_exp_alert_critical_pill else R.drawable.widget_exp_alert_pill
                val pillInk = if (hasCriticalAlert) R.color.widget_exp_alert_critical_ink else R.color.widget_exp_on_primary_container
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", pillBg)
                applyTextColor(context, views, R.id.alerts_widget_icon, pillInk)
                views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", pillBg)
                applyTextColor(context, views, R.id.alerts_widget_count_pill, pillInk)
            }

            AlertsHeaderState.ALL_CLEAR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_exp_alert_ok_pill)
                applyTextColor(context, views, R.id.alerts_widget_icon, R.color.widget_exp_live_ink)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_exp_alert_ok_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, R.color.widget_exp_live_ink)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_exp_on_surface)
            }
        }
    }

    @DrawableRes
    fun alertRowBackgroundRes(category: ServiceAlertCategory, isActiveNow: Boolean): Int {
        if (!isActiveNow) return R.drawable.widget_exp_row_bg
        return when (category) {
            ServiceAlertCategory.CRITICAL -> R.drawable.widget_exp_alert_row_critical
            ServiceAlertCategory.DISRUPTION -> R.drawable.widget_exp_alert_row_disruption
            ServiceAlertCategory.NOTICE -> R.drawable.widget_exp_alert_row_notice
            ServiceAlertCategory.POSITIVE -> R.drawable.widget_exp_alert_row_positive
            ServiceAlertCategory.INFO -> R.drawable.widget_exp_alert_row_info
        }
    }

    @ColorRes
    fun alertStatusInkColorRes(category: ServiceAlertCategory): Int = when (category) {
        ServiceAlertCategory.CRITICAL -> R.color.widget_exp_alert_critical_ink
        ServiceAlertCategory.DISRUPTION -> R.color.widget_exp_alert_disruption_ink
        ServiceAlertCategory.NOTICE -> R.color.widget_exp_alert_notice_ink
        ServiceAlertCategory.POSITIVE -> R.color.widget_exp_alert_positive_ink
        ServiceAlertCategory.INFO -> R.color.widget_exp_alert_info_ink
    }

    fun applyAlertRowChrome(
        context: Context,
        views: RemoteViews,
        category: ServiceAlertCategory,
        isActiveNow: Boolean,
        visibleLinePillIds: IntArray,
        hasExtraMoreBadge: Boolean,
    ) {
        views.setInt(R.id.widget_alert_card, "setBackgroundResource", alertRowBackgroundRes(category, isActiveNow))
        for (pillId in visibleLinePillIds) {
            views.setInt(pillId, "setBackgroundResource", R.drawable.widget_exp_line_badge)
            applyTextColor(context, views, pillId, R.color.widget_exp_on_primary)
        }
        if (hasExtraMoreBadge) {
            views.setInt(R.id.widget_alert_line_more, "setBackgroundResource", R.drawable.widget_exp_badge_neutral)
            applyTextColor(context, views, R.id.widget_alert_line_more, R.color.widget_exp_on_secondary_container)
        }
        applyTextColor(context, views, R.id.widget_alert_status, alertStatusInkColorRes(category))
        applyTextColor(context, views, R.id.widget_alert_title, R.color.widget_exp_on_surface)
        applyTextColor(context, views, R.id.widget_alert_body, R.color.widget_exp_on_surface_variant)
    }
}
