package com.tobus.widget

import android.content.Context
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.tobus.R
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.UserWidgetSettings
import com.tobus.data.model.WidgetThemeMode
import com.tobus.ui.theme.visualStyle

/**
 * Material You / Material 3 Expressive theming helpers for Home Screen [RemoteViews] widgets,
 * plus explicit Liquid Glass restoration helpers for [RemoteViews.reapply] round-trips.
 *
 * Strictly invoked ONLY when [UserWidgetSettings.appVisualStyle] == [AppVisualStyle.MATERIAL_EXPRESSIVE]
 * (for `apply*`) or [AppVisualStyle.LIQUID_GLASS] (for `restoreLiquidGlass*`).
 * On Android 12+ (API 31+), uses [RemoteViews.setColorStateList] backed by `@android:color/system_*`
 * resources in `values-v31` / `values-night-v31` so placed widgets dynamically track both the user's
 * wallpaper palette and Light/Dark system theme switches directly inside the launcher.
 * On Android 7–11 (API 24–30), resolves the calibrated Light/Dark tonal fallback resources cleanly.
 *
 * When switching back from Material Expressive to Liquid Glass, `AppWidgetHostView.reapply()`
 * reuses the existing in-memory View tree instead of re-inflating XML, so every mutated attribute
 * (backgrounds, text colors, drawables, and image tints) must be explicitly restored to XML defaults.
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

    private fun restoreImageTint(
        views: RemoteViews,
        viewId: Int,
        @ColorRes tintColorRes: Int,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorStateList(viewId, "setImageTintList", tintColorRes)
        } else {
            views.setInt(viewId, "setColorFilter", 0)
        }
    }

    fun applyMapWidgetChrome(
        context: Context,
        views: RemoteViews,
        useSecondaryBadge: Boolean,
        themeMode: WidgetThemeMode = WidgetThemeMode.AUTO,
    ) {
        val forceLight = themeMode == WidgetThemeMode.LIGHT || themeMode == WidgetThemeMode.CLASSIC
        val forceDark = themeMode == WidgetThemeMode.DARK || themeMode == WidgetThemeMode.SATELLITE

        val rootBgRes = when {
            forceLight -> R.drawable.widget_exp_light_bg_rounded
            forceDark -> R.drawable.widget_exp_dark_bg_rounded
            else -> R.drawable.widget_exp_bg_rounded
        }
        val pillBgRes = when {
            forceLight -> R.drawable.widget_exp_light_map_pill
            forceDark -> R.drawable.widget_exp_dark_map_pill
            else -> R.drawable.widget_exp_map_pill
        }
        val badgeBgRes = when {
            forceLight && useSecondaryBadge -> R.drawable.widget_exp_light_line_badge_dir1
            forceLight -> R.drawable.widget_exp_light_line_badge
            forceDark && useSecondaryBadge -> R.drawable.widget_exp_dark_line_badge_dir1
            forceDark -> R.drawable.widget_exp_dark_line_badge
            useSecondaryBadge -> R.drawable.widget_exp_line_badge_dir1
            else -> R.drawable.widget_exp_line_badge
        }
        val badgeInkRes = when {
            forceLight && useSecondaryBadge -> R.color.widget_exp_light_on_tertiary
            forceLight -> R.color.widget_exp_light_on_primary
            forceDark && useSecondaryBadge -> R.color.widget_exp_dark_on_tertiary
            forceDark -> R.color.widget_exp_dark_on_primary
            useSecondaryBadge -> R.color.widget_exp_on_tertiary
            else -> R.color.widget_exp_on_primary
        }
        val liveDotRes = when {
            forceLight -> R.drawable.widget_exp_light_live_dot
            forceDark -> R.drawable.widget_exp_dark_live_dot
            else -> R.drawable.widget_exp_live_dot
        }
        val statusInkRes = when {
            forceLight -> R.color.widget_exp_light_on_surface
            forceDark -> R.color.widget_exp_dark_on_surface
            else -> R.color.widget_exp_on_surface
        }
        val refreshBgRes = when {
            forceLight -> R.drawable.widget_exp_light_refresh_btn
            forceDark -> R.drawable.widget_exp_dark_refresh_btn
            else -> R.drawable.widget_exp_refresh_btn
        }
        val refreshInkRes = when {
            forceLight -> R.color.widget_exp_light_on_primary_container
            forceDark -> R.color.widget_exp_dark_on_primary_container
            else -> R.color.widget_exp_on_primary_container
        }
        val timeInkRes = when {
            forceLight -> R.color.widget_exp_light_on_surface_variant
            forceDark -> R.color.widget_exp_dark_on_surface_variant
            else -> R.color.widget_exp_on_surface_variant
        }

        views.setInt(R.id.widget_root, "setBackgroundResource", rootBgRes)
        views.setInt(R.id.widget_header_pill, "setBackgroundResource", pillBgRes)
        views.setInt(R.id.widget_line_badge, "setBackgroundResource", badgeBgRes)
        applyTextColor(context = context, views = views, viewId = R.id.widget_line_badge, colorRes = badgeInkRes)
        views.setImageViewResource(R.id.widget_live_dot, liveDotRes)
        applyTextColor(context, views, R.id.widget_status_text, statusInkRes)
        views.setInt(R.id.widget_refresh_btn, "setBackgroundResource", refreshBgRes)
        applyImageTint(context, views, R.id.widget_refresh_btn, refreshInkRes)
        views.setInt(R.id.widget_time_pill, "setBackgroundResource", pillBgRes)
        applyTextColor(context, views, R.id.widget_time_pill, timeInkRes)
    }

    fun restoreLiquidGlassMapChrome(
        views: RemoteViews,
        palette: RouteColorPalette,
        useSecondaryBadge: Boolean,
    ) {
        views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_bg_rounded)
        views.setInt(R.id.widget_header_pill, "setBackgroundResource", R.drawable.widget_pill_dark)
        views.setInt(
            R.id.widget_line_badge,
            "setBackgroundResource",
            if (useSecondaryBadge) palette.widgetSecondaryBadgeRes else palette.widgetPrimaryBadgeRes,
        )
        views.setTextColor(
            R.id.widget_line_badge,
            if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb,
        )
        views.setImageViewResource(R.id.widget_live_dot, R.drawable.widget_live_dot)
        views.setTextColor(R.id.widget_status_text, 0xF2FFFFFF.toInt())
        views.setInt(R.id.widget_refresh_btn, "setBackgroundResource", R.drawable.widget_refresh_btn_dark)
        restoreImageTint(views, R.id.widget_refresh_btn, R.color.widget_glass_refresh_tint)
        views.setInt(R.id.widget_time_pill, "setBackgroundResource", R.drawable.widget_pill_dark)
        views.setTextColor(R.id.widget_time_pill, 0xB3FFFFFF.toInt())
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

    fun restoreLiquidGlassStopChrome(
        views: RemoteViews,
        starColorArgb: Int,
    ) {
        views.setInt(R.id.stop_widget_root, "setBackgroundResource", R.drawable.widget_bg_rounded)
        views.setTextColor(R.id.stop_widget_star, starColorArgb)
        views.setTextColor(R.id.stop_widget_title, 0xFFFFFFFF.toInt())
        views.setTextColor(R.id.stop_widget_subtitle, 0x99FFFFFF.toInt())
        views.setInt(R.id.stop_widget_switch_btn, "setBackgroundResource", R.drawable.widget_pill_dark)
        views.setTextColor(R.id.stop_widget_switch_btn, 0xF0FFFFFF.toInt())
        views.setInt(R.id.stop_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_refresh_btn_dark)
        restoreImageTint(views, R.id.stop_widget_refresh_btn, R.color.widget_glass_refresh_tint)
        views.setInt(R.id.stop_widget_scroll_hint, "setBackgroundResource", R.drawable.widget_bottom_scroll_fade)
        views.setInt(R.id.stop_widget_scroll_chevron, "setBackgroundResource", R.drawable.widget_scroll_chevron_pill)
        restoreImageTint(views, R.id.stop_widget_scroll_chevron, R.color.widget_glass_chevron_tint)
        views.setInt(R.id.stop_widget_empty_text, "setBackgroundResource", R.drawable.widget_stop_row_bg)
        views.setTextColor(R.id.stop_widget_empty_text, 0xB8FFFFFF.toInt())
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

    fun restoreLiquidGlassStopRowChrome(
        views: RemoteViews,
        palette: RouteColorPalette,
        isPrimaryLine: Boolean,
        useSecondaryBadge: Boolean,
        hasAnyLive: Boolean,
    ) {
        views.setInt(
            R.id.widget_line_card,
            "setBackgroundResource",
            if (isPrimaryLine) palette.widgetStopHighlightBgRes else R.drawable.widget_stop_row_bg,
        )
        val badgeBg = when {
            isPrimaryLine && useSecondaryBadge -> palette.widgetSecondaryBadgeRes
            isPrimaryLine -> palette.widgetPrimaryBadgeRes
            else -> R.drawable.widget_badge_neutral
        }
        val badgeTextColor = when {
            isPrimaryLine && useSecondaryBadge -> palette.onSecondaryArgb
            isPrimaryLine -> palette.onPrimaryArgb
            else -> 0xFFFFFFFF.toInt()
        }
        views.setInt(R.id.widget_line_badge, "setBackgroundResource", badgeBg)
        views.setTextColor(R.id.widget_line_badge, badgeTextColor)
        views.setTextColor(R.id.widget_line_headsign, 0xE6FFFFFF.toInt())
        views.setTextColor(
            R.id.widget_line_status,
            if (hasAnyLive) 0xFF34D399.toInt() else 0x8AFFFFFF.toInt(),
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

    fun restoreLiquidGlassStopEtaChip(
        views: RemoteViews,
        viewId: Int,
        isRealtime: Boolean,
        isFirst: Boolean,
    ) {
        val useLiveChip = isRealtime && isFirst
        views.setInt(
            viewId,
            "setBackgroundResource",
            if (useLiveChip) R.drawable.widget_eta_chip_live else R.drawable.widget_eta_chip_sched,
        )
        val textColor = when {
            useLiveChip -> 0xFF34D399.toInt()
            isRealtime -> 0xFFFFFFFF.toInt()
            else -> 0xB8FFFFFF.toInt()
        }
        views.setTextColor(viewId, textColor)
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

    fun restoreLiquidGlassAlertsChrome(
        views: RemoteViews,
        state: AlertsHeaderState,
        palette: RouteColorPalette,
    ) {
        views.setInt(R.id.alerts_widget_root, "setBackgroundResource", R.drawable.widget_bg_rounded)
        views.setTextColor(R.id.alerts_widget_title, 0xFFFFFFFF.toInt())
        views.setTextColor(R.id.alerts_widget_subtitle, 0x99FFFFFF.toInt())
        views.setInt(R.id.alerts_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_refresh_btn_dark)
        restoreImageTint(views, R.id.alerts_widget_refresh_btn, R.color.widget_glass_refresh_tint)
        views.setInt(R.id.alerts_widget_scroll_hint, "setBackgroundResource", R.drawable.widget_bottom_scroll_fade)
        views.setInt(R.id.alerts_widget_scroll_chevron, "setBackgroundResource", R.drawable.widget_scroll_chevron_pill)
        restoreImageTint(views, R.id.alerts_widget_scroll_chevron, R.color.widget_glass_chevron_tint)

        when (state) {
            AlertsHeaderState.EMPTY_FAVORITES -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", palette.widgetAlertCountPillRes)
                views.setTextColor(R.id.alerts_widget_icon, palette.primaryArgb)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_stop_row_bg)
                views.setTextColor(R.id.alerts_widget_empty_title, palette.primaryArgb)
                views.setTextColor(R.id.alerts_widget_empty_body, 0xC8FFFFFF.toInt())
            }

            AlertsHeaderState.OFFLINE_ERROR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_pill_dark)
                views.setTextColor(R.id.alerts_widget_icon, 0xCCFFFFFF.toInt())
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_stop_row_bg)
                views.setTextColor(R.id.alerts_widget_empty_title, 0xE6FFFFFF.toInt())
                views.setTextColor(R.id.alerts_widget_empty_body, 0xC8FFFFFF.toInt())
            }

            AlertsHeaderState.HAS_ALERTS -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", palette.widgetAlertCountPillRes)
                views.setTextColor(R.id.alerts_widget_icon, palette.primaryArgb)
                views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", palette.widgetAlertCountPillRes)
                views.setTextColor(R.id.alerts_widget_count_pill, palette.primaryArgb)
            }

            AlertsHeaderState.ALL_CLEAR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_alert_ok_pill)
                views.setTextColor(R.id.alerts_widget_icon, 0xFF34D399.toInt())
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_alert_ok_bg)
                views.setTextColor(R.id.alerts_widget_empty_title, 0xFF34D399.toInt())
                views.setTextColor(R.id.alerts_widget_empty_body, 0xC8FFFFFF.toInt())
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

    fun restoreLiquidGlassAlertRowChrome(
        views: RemoteViews,
        palette: RouteColorPalette,
        category: ServiceAlertCategory,
        isActiveNow: Boolean,
        visibleLinePillIds: IntArray,
        hasExtraMoreBadge: Boolean,
    ) {
        val rowBgRes = when (category) {
            ServiceAlertCategory.CRITICAL -> R.drawable.widget_alert_row_critical
            ServiceAlertCategory.DISRUPTION -> R.drawable.widget_alert_row_disruption
            ServiceAlertCategory.NOTICE -> R.drawable.widget_alert_row_notice
            ServiceAlertCategory.POSITIVE -> R.drawable.widget_alert_row_positive
            ServiceAlertCategory.INFO -> R.drawable.widget_alert_row_info
        }
        views.setInt(
            R.id.widget_alert_card,
            "setBackgroundResource",
            if (isActiveNow) rowBgRes else R.drawable.widget_stop_row_bg,
        )
        for (pillId in visibleLinePillIds) {
            views.setInt(pillId, "setBackgroundResource", palette.widgetPrimaryBadgeRes)
            views.setTextColor(pillId, palette.onPrimaryArgb)
        }
        if (hasExtraMoreBadge) {
            views.setInt(R.id.widget_alert_line_more, "setBackgroundResource", R.drawable.widget_badge_neutral)
            views.setTextColor(R.id.widget_alert_line_more, 0xFFFFFFFF.toInt())
        }
        views.setTextColor(
            R.id.widget_alert_status,
            category.visualStyle().widgetStatusColorArgb,
        )
        views.setTextColor(R.id.widget_alert_title, 0xFFFFFFFF.toInt())
        views.setTextColor(R.id.widget_alert_body, 0xCCFFFFFF.toInt())
    }
}
