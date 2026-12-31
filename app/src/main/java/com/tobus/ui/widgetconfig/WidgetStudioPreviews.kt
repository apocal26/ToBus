package com.tobus.ui.widgetconfig

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.theme.ToBusThemeTokens

// Liquid Glass widget preview tokens aligned with values/colors_widget_glass.xml and values-night/colors_widget_glass.xml.
internal val WidgetGlassLightSurface = Color(0xEDF3F7FC)

internal val WidgetGlassLightBorder = Color(0xC7C3CEDC)

internal val WidgetGlassLightCard = Color(0xD6FFFFFF)

internal val WidgetGlassLightCardStroke = Color(0xB8CBD5E1)

internal val WidgetGlassLightPill = Color(0xEEF8FAFC)

internal val WidgetGlassLightRefreshBg = Color(0xF2FFFFFF)

internal val WidgetGlassLightRefreshTint = Color(0xFF0F172A)

internal val WidgetGlassLightOnSurface = Color(0xFF0F172A)

internal val WidgetGlassLightOnSurfaceSecondary = Color(0xFF334155)

internal val WidgetGlassLightOnSurfaceVariant = Color(0xFF475569)

internal val WidgetGlassLightBadgeNeutralBg = Color(0xFF334155)

internal val WidgetGlassLightBadgeNeutralInk = Color.White

internal val WidgetGlassLightLiveInk = Color(0xFF065F46)

internal val WidgetGlassLightOkBg = Color(0x2E10B981)

internal val WidgetGlassLightOkStroke = Color(0x80059669)

internal val WidgetGlassLightNoticeInk = Color(0xFF92400E)

internal val WidgetGlassDarkSurface = Color(0xE60D1119)

internal val WidgetGlassDarkBorder = Color(0x30FFFFFF)

internal val WidgetGlassDarkCard = Color(0x1AFFFFFF)

internal val WidgetGlassDarkCardStroke = Color(0x2BFFFFFF)

internal val WidgetGlassDarkPill = Color(0xE6131824)

internal val WidgetGlassDarkOnSurface = Color(0xFFF8FAFC)

internal val WidgetGlassDarkOnSurfaceSecondary = Color(0xDDE2E8F0)

internal val WidgetGlassDarkOnSurfaceVariant = Color(0xA8CBD5E1)

internal val WidgetGlassDarkBadgeNeutralBg = Color(0x33FFFFFF)

internal val WidgetGlassDarkLiveInk = Color(0xFF6EE7B7)

internal val WidgetGlassDarkOkBg = Color(0x2610B981)

internal val WidgetGlassDarkOkStroke = Color(0x5C34D399)

internal val WidgetGlassDarkNoticeInk = Color(0xFFFCD34D)

internal val WidgetGlassLightShimmer = Brush.linearGradient(
    colors = listOf(Color(0x180F172A), Color(0x300F172A), Color(0x180F172A)),

)
internal val WidgetGlassDarkShimmer = Brush.linearGradient(
    colors = listOf(Color(0x14FFFFFF), Color(0x28FFFFFF), Color(0x14FFFFFF)),
)

internal fun glassHighlightBg(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0x26FFB300) else Color(0x33F59E0B)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0x2610B981) else Color(0x2910B981)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0x26FB7185) else Color(0x29F43F5E)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0x265294FF) else Color(0x293B82F6)
}

internal fun glassHighlightStroke(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0x66FFB300) else Color(0x99D97706)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0x6610B981) else Color(0x85059669)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0x66FB7185) else Color(0x85E11D48)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0x665294FF) else Color(0x852563EB)
}

internal fun glassAccentInk(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0xFFFDA4AF) else Color(0xFF9F1239)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0xFF93C5FD) else Color(0xFF1E40AF)
}

@Composable
internal fun rememberWidgetPreviewWallpaperBrush(): Brush {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    return remember(isExpressive, isDarkSurface, colorScheme) {
        when {
            isExpressive && !isDarkSurface -> Brush.verticalGradient(
                colors = listOf(
                    colorScheme.surfaceContainerHigh,
                    colorScheme.surfaceContainer,
                ),
            )
            isExpressive -> Brush.linearGradient(
                colors = listOf(
                    colorScheme.surfaceContainerLowest,
                    colorScheme.surfaceContainerLow,
                    colorScheme.surfaceContainer,
                ),
            )
            else -> Brush.linearGradient(
                colors = listOf(Color(0xFF0E1626), Color(0xFF080A10), Color(0xFF142133)),
            )
        }
    }
}
