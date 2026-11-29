package com.example.widget

import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.model.RouteColorPalette

@get:DrawableRes
internal val RouteColorPalette.widgetPrimaryBadgeRes: Int
    get() = when (this) {
        RouteColorPalette.TURIN_GOLD -> R.drawable.widget_badge_amber
        RouteColorPalette.EMERALD_VIOLET -> R.drawable.widget_badge_emerald
        RouteColorPalette.CORAL_TEAL -> R.drawable.widget_badge_coral
        RouteColorPalette.COBALT_MAGENTA -> R.drawable.widget_badge_cobalt
    }

@get:DrawableRes
internal val RouteColorPalette.widgetSecondaryBadgeRes: Int
    get() = when (this) {
        RouteColorPalette.TURIN_GOLD -> R.drawable.widget_badge_cyan
        RouteColorPalette.EMERALD_VIOLET -> R.drawable.widget_badge_violet
        RouteColorPalette.CORAL_TEAL -> R.drawable.widget_badge_teal
        RouteColorPalette.COBALT_MAGENTA -> R.drawable.widget_badge_magenta
    }

@get:DrawableRes
internal val RouteColorPalette.widgetStopHighlightBgRes: Int
    get() = when (this) {
        RouteColorPalette.TURIN_GOLD -> R.drawable.widget_stop_row_highlight_bg
        RouteColorPalette.EMERALD_VIOLET -> R.drawable.widget_stop_row_highlight_emerald
        RouteColorPalette.CORAL_TEAL -> R.drawable.widget_stop_row_highlight_coral
        RouteColorPalette.COBALT_MAGENTA -> R.drawable.widget_stop_row_highlight_cobalt
    }

@get:DrawableRes
internal val RouteColorPalette.widgetAlertCountPillRes: Int
    get() = when (this) {
        RouteColorPalette.TURIN_GOLD -> R.drawable.widget_alert_count_pill
        RouteColorPalette.EMERALD_VIOLET -> R.drawable.widget_alert_count_pill_emerald
        RouteColorPalette.CORAL_TEAL -> R.drawable.widget_alert_count_pill_coral
        RouteColorPalette.COBALT_MAGENTA -> R.drawable.widget_alert_count_pill_cobalt
    }
