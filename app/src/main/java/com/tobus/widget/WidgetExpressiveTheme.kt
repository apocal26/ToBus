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

/**
 * Unified Home Screen widget styling engine supporting both:
 * 1. **Material 3 Expressive / Material You** (`apply*`):
 *    On Android 12+ (API 31+), binds `@android:color/system_*` resources via
 *    [RemoteViews.setColorStateList] so placed widgets dynamically track the user's wallpaper
 *    palette and OS Light/Dark theme directly inside the launcher. Uses concentric system widget
 *    radii and expressive rounded-squircle controls.
 * 2. **Liquid Glass** (`restoreLiquidGlass*`):
 *    Frosted Alabaster Glass in Light mode and Smoked Obsidian Glass in Dark mode, backed by
 *    day/night-qualified `@color/widget_glass_*` resources so Liquid Glass widgets also adapt
 *    automatically to OS Light/Dark switches and per-widget Map theme overrides.
 *
 * Every mutated view property (background, text color, image resource, image tint) is explicitly
 * applied in both paths so `AppWidgetHostView.reapply()` round-trips cleanly when toggling style
 * or theme without stale attributes leaking across modes.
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
        context: Context,
        views: RemoteViews,
        palette: RouteColorPalette,
        useSecondaryBadge: Boolean,
        themeMode: WidgetThemeMode = WidgetThemeMode.AUTO,
    ) {
        val forceLight = themeMode == WidgetThemeMode.LIGHT || themeMode == WidgetThemeMode.CLASSIC
        val forceDark = themeMode == WidgetThemeMode.DARK || themeMode == WidgetThemeMode.SATELLITE

        val rootBgRes = when {
            forceLight -> R.drawable.widget_glass_light_bg_rounded
            forceDark -> R.drawable.widget_glass_dark_bg_rounded
            else -> R.drawable.widget_bg_rounded
        }
        val pillBgRes = when {
            forceLight -> R.drawable.widget_glass_light_map_pill
            forceDark -> R.drawable.widget_glass_dark_map_pill
            else -> R.drawable.widget_pill_dark
        }
        val liveDotRes = when {
            forceLight -> R.drawable.widget_glass_light_live_dot
            forceDark -> R.drawable.widget_glass_dark_live_dot
            else -> R.drawable.widget_live_dot
        }
        val statusInkRes = when {
            forceLight -> R.color.widget_glass_light_on_surface
            forceDark -> R.color.widget_glass_dark_on_surface
            else -> R.color.widget_glass_on_surface
        }
        val refreshBgRes = when {
            forceLight -> R.drawable.widget_glass_light_refresh_btn
            forceDark -> R.drawable.widget_glass_dark_refresh_btn
            else -> R.drawable.widget_refresh_btn_dark
        }
        val refreshInkRes = when {
            forceLight -> R.color.widget_glass_light_refresh_tint
            forceDark -> R.color.widget_glass_dark_refresh_tint
            else -> R.color.widget_glass_refresh_tint
        }
        val timeInkRes = when {
            forceLight -> R.color.widget_glass_light_on_surface_variant
            forceDark -> R.color.widget_glass_dark_on_surface_variant
            else -> R.color.widget_glass_on_surface_variant
        }

        views.setInt(R.id.widget_root, "setBackgroundResource", rootBgRes)
        views.setInt(R.id.widget_header_pill, "setBackgroundResource", pillBgRes)
        views.setInt(
            R.id.widget_line_badge,
            "setBackgroundResource",
            if (useSecondaryBadge) palette.widgetSecondaryBadgeRes else palette.widgetPrimaryBadgeRes,
        )
        views.setTextColor(
            R.id.widget_line_badge,
            if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb,
        )
        views.setImageViewResource(R.id.widget_live_dot, liveDotRes)
        applyTextColor(context, views, R.id.widget_status_text, statusInkRes)
        views.setInt(R.id.widget_refresh_btn, "setBackgroundResource", refreshBgRes)
        applyImageTint(context, views, R.id.widget_refresh_btn, refreshInkRes)
        views.setInt(R.id.widget_time_pill, "setBackgroundResource", pillBgRes)
        applyTextColor(context, views, R.id.widget_time_pill, timeInkRes)
    }

    fun applyStopWidgetChrome(
        context: Context,
        views: RemoteViews,
    ) {
        views.setInt(R.id.stop_widget_root, "setBackgroundResource", R.drawable.widget_exp_bg_rounded)
        views.setInt(R.id.stop_widget_star, "setBackgroundResource", R.drawable.widget_exp_alert_pill)
        applyImageTint(context, views, R.id.stop_widget_star, R.color.widget_exp_on_primary_container)
        applyTextColor(context, views, R.id.stop_widget_title, R.color.widget_exp_on_surface)
        applyTextColor(context, views, R.id.stop_widget_subtitle, R.color.widget_exp_on_surface_variant)
        views.setInt(R.id.stop_widget_switch_btn, "setBackgroundResource", R.drawable.widget_exp_switcher_pill)
        applyTextColor(context, views, R.id.stop_widget_switch_btn, R.color.widget_exp_on_secondary_container)
        views.setInt(R.id.stop_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_exp_refresh_btn)
        applyImageTint(context, views, R.id.stop_widget_refresh_btn, R.color.widget_exp_on_primary_container)
        views.setInt(R.id.stop_widget_empty_text, "setBackgroundResource", R.drawable.widget_exp_row_bg)
        applyTextColor(context, views, R.id.stop_widget_empty_text, R.color.widget_exp_on_surface_variant)
    }

    fun restoreLiquidGlassStopChrome(
        context: Context,
        views: RemoteViews,
        palette: RouteColorPalette,
    ) {
        views.setInt(R.id.stop_widget_root, "setBackgroundResource", R.drawable.widget_bg_rounded)
        views.setInt(R.id.stop_widget_star, "setBackgroundResource", palette.widgetAlertCountPillRes)
        applyImageTint(context, views, R.id.stop_widget_star, palette.widgetGlassAccentInkColorRes)
        applyTextColor(context, views, R.id.stop_widget_title, R.color.widget_glass_on_surface)
        applyTextColor(context, views, R.id.stop_widget_subtitle, R.color.widget_glass_on_surface_variant)
        views.setInt(R.id.stop_widget_switch_btn, "setBackgroundResource", R.drawable.widget_pill_dark)
        applyTextColor(context, views, R.id.stop_widget_switch_btn, R.color.widget_glass_on_surface)
        views.setInt(R.id.stop_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_refresh_btn_dark)
        applyImageTint(context, views, R.id.stop_widget_refresh_btn, R.color.widget_glass_refresh_tint)
        views.setInt(R.id.stop_widget_empty_text, "setBackgroundResource", R.drawable.widget_stop_row_bg)
        applyTextColor(context, views, R.id.stop_widget_empty_text, R.color.widget_glass_on_surface_secondary)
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
        context: Context,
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
        views.setInt(R.id.widget_line_badge, "setBackgroundResource", badgeBg)
        if (isPrimaryLine) {
            views.setTextColor(
                R.id.widget_line_badge,
                if (useSecondaryBadge) palette.onSecondaryArgb else palette.onPrimaryArgb,
            )
        } else {
            applyTextColor(context, views, R.id.widget_line_badge, R.color.widget_glass_badge_neutral_ink)
        }
        applyTextColor(context, views, R.id.widget_line_headsign, R.color.widget_glass_on_surface)
        applyTextColor(
            context = context,
            views = views,
            viewId = R.id.widget_line_status,
            colorRes = if (hasAnyLive) R.color.widget_glass_eta_live_ink else R.color.widget_glass_on_surface_variant,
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
            if (useLiveChip) R.drawable.widget_eta_chip_live else R.drawable.widget_eta_chip_sched,
        )
        val inkRes = when {
            useLiveChip -> R.color.widget_glass_eta_live_ink
            isRealtime -> R.color.widget_glass_eta_sched_ink_rt
            else -> R.color.widget_glass_eta_sched_ink
        }
        applyTextColor(context, views, viewId, inkRes)
    }

    fun applyAlertsWidgetChrome(
        context: Context,
        views: RemoteViews,
        state: AlertsHeaderState,
        hasCriticalAlert: Boolean = false,
        topAlertCategory: ServiceAlertCategory? = null,
    ) {
        views.setInt(R.id.alerts_widget_root, "setBackgroundResource", R.drawable.widget_exp_bg_rounded)
        applyTextColor(context, views, R.id.alerts_widget_title, R.color.widget_exp_on_surface)
        applyTextColor(context, views, R.id.alerts_widget_subtitle, R.color.widget_exp_on_surface_variant)
        views.setInt(R.id.alerts_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_exp_refresh_btn)
        applyImageTint(context, views, R.id.alerts_widget_refresh_btn, R.color.widget_exp_on_primary_container)
        views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", R.drawable.widget_exp_count_chip)
        applyTextColor(context, views, R.id.alerts_widget_count_pill, R.color.widget_exp_on_secondary_container)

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
                val effectiveTop = when {
                    topAlertCategory != null -> topAlertCategory
                    hasCriticalAlert -> ServiceAlertCategory.CRITICAL
                    else -> ServiceAlertCategory.NOTICE
                }
                val (iconBg, iconInk) = expressiveHeaderBadgeFor(effectiveTop)
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", iconBg)
                applyTextColor(context, views, R.id.alerts_widget_icon, iconInk)
                if (effectiveTop == ServiceAlertCategory.CRITICAL) {
                    views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", R.drawable.widget_exp_alert_critical_pill)
                    applyTextColor(context, views, R.id.alerts_widget_count_pill, R.color.widget_exp_alert_critical_ink)
                }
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
        context: Context,
        views: RemoteViews,
        state: AlertsHeaderState,
        palette: RouteColorPalette,
        topAlertCategory: ServiceAlertCategory? = null,
    ) {
        views.setInt(R.id.alerts_widget_root, "setBackgroundResource", R.drawable.widget_bg_rounded)
        applyTextColor(context, views, R.id.alerts_widget_title, R.color.widget_glass_on_surface)
        applyTextColor(context, views, R.id.alerts_widget_subtitle, R.color.widget_glass_on_surface_variant)
        views.setInt(R.id.alerts_widget_refresh_btn, "setBackgroundResource", R.drawable.widget_refresh_btn_dark)
        applyImageTint(context, views, R.id.alerts_widget_refresh_btn, R.color.widget_glass_refresh_tint)
        views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", R.drawable.widget_pill_dark)
        applyTextColor(context, views, R.id.alerts_widget_count_pill, R.color.widget_glass_on_surface)

        when (state) {
            AlertsHeaderState.EMPTY_FAVORITES -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", palette.widgetAlertCountPillRes)
                applyTextColor(context, views, R.id.alerts_widget_icon, palette.widgetGlassAccentInkColorRes)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_stop_row_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, palette.widgetGlassAccentInkColorRes)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_glass_on_surface_secondary)
            }

            AlertsHeaderState.OFFLINE_ERROR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_pill_dark)
                applyTextColor(context, views, R.id.alerts_widget_icon, R.color.widget_glass_on_surface_secondary)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_stop_row_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, R.color.widget_glass_on_surface)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_glass_on_surface_secondary)
            }

            AlertsHeaderState.HAS_ALERTS -> {
                val effectiveTop = topAlertCategory ?: ServiceAlertCategory.NOTICE
                val (iconBg, iconInk) = glassHeaderBadgeFor(effectiveTop)
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", iconBg)
                applyTextColor(context, views, R.id.alerts_widget_icon, iconInk)
                if (effectiveTop == ServiceAlertCategory.CRITICAL) {
                    views.setInt(R.id.alerts_widget_count_pill, "setBackgroundResource", R.drawable.widget_glass_alert_critical_pill)
                    applyTextColor(context, views, R.id.alerts_widget_count_pill, R.color.widget_glass_alert_critical_ink)
                }
            }

            AlertsHeaderState.ALL_CLEAR -> {
                views.setInt(R.id.alerts_widget_icon, "setBackgroundResource", R.drawable.widget_alert_ok_pill)
                applyTextColor(context, views, R.id.alerts_widget_icon, R.color.widget_glass_alert_positive_ink)
                views.setInt(R.id.alerts_widget_empty_container, "setBackgroundResource", R.drawable.widget_alert_ok_bg)
                applyTextColor(context, views, R.id.alerts_widget_empty_title, R.color.widget_glass_alert_positive_ink)
                applyTextColor(context, views, R.id.alerts_widget_empty_body, R.color.widget_glass_on_surface_secondary)
            }
        }
    }

    private fun expressiveHeaderBadgeFor(category: ServiceAlertCategory): Pair<Int, Int> = when (category) {
        ServiceAlertCategory.CRITICAL -> R.drawable.widget_exp_alert_critical_pill to R.color.widget_exp_alert_critical_ink
        ServiceAlertCategory.DISRUPTION -> R.drawable.widget_exp_alert_disruption_pill to R.color.widget_exp_alert_disruption_ink
        ServiceAlertCategory.NOTICE -> R.drawable.widget_exp_alert_notice_pill to R.color.widget_exp_alert_notice_ink
        ServiceAlertCategory.POSITIVE -> R.drawable.widget_exp_alert_ok_pill to R.color.widget_exp_alert_positive_ink
        ServiceAlertCategory.INFO -> R.drawable.widget_exp_alert_info_pill to R.color.widget_exp_alert_info_ink
    }

    private fun glassHeaderBadgeFor(category: ServiceAlertCategory): Pair<Int, Int> = when (category) {
        ServiceAlertCategory.CRITICAL -> R.drawable.widget_glass_alert_critical_pill to R.color.widget_glass_alert_critical_ink
        ServiceAlertCategory.DISRUPTION -> R.drawable.widget_glass_alert_disruption_pill to R.color.widget_glass_alert_disruption_ink
        ServiceAlertCategory.NOTICE -> R.drawable.widget_glass_alert_notice_pill to R.color.widget_glass_alert_notice_ink
        ServiceAlertCategory.POSITIVE -> R.drawable.widget_alert_ok_pill to R.color.widget_glass_alert_positive_ink
        ServiceAlertCategory.INFO -> R.drawable.widget_glass_alert_info_pill to R.color.widget_glass_alert_info_ink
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

    @ColorRes
    fun glassAlertStatusInkColorRes(category: ServiceAlertCategory): Int = when (category) {
        ServiceAlertCategory.CRITICAL -> R.color.widget_glass_alert_critical_ink
        ServiceAlertCategory.DISRUPTION -> R.color.widget_glass_alert_disruption_ink
        ServiceAlertCategory.NOTICE -> R.color.widget_glass_alert_notice_ink
        ServiceAlertCategory.POSITIVE -> R.color.widget_glass_alert_positive_ink
        ServiceAlertCategory.INFO -> R.color.widget_glass_alert_info_ink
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
        context: Context,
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
            applyTextColor(context, views, R.id.widget_alert_line_more, R.color.widget_glass_badge_neutral_ink)
        }
        applyTextColor(context, views, R.id.widget_alert_status, glassAlertStatusInkColorRes(category))
        applyTextColor(context, views, R.id.widget_alert_title, R.color.widget_glass_on_surface)
        applyTextColor(context, views, R.id.widget_alert_body, R.color.widget_glass_on_surface_secondary)
    }
}
