package com.tobus.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.icons.ToBusIcons

/**
 * Calibrated Dark Liquid Glass visual tokens for each [ServiceAlertCategory]:
 * - [ServiceAlertCategory.CRITICAL]   -> Red (strikes, line/station suspensions)
 * - [ServiceAlertCategory.DISRUPTION] -> Orange (detours, roadworks, moved/suppressed stops, delays)
 * - [ServiceAlertCategory.NOTICE]     -> Amber/Gold (elevators, escalators, ticket machines, minor warnings)
 * - [ServiceAlertCategory.POSITIVE]   -> Emerald (extra buses/trains, service boosts, extended hours, reopenings)
 * - [ServiceAlertCategory.INFO]       -> Cyan (general info, timetables, fares, events)
 */
@Immutable
data class AlertVisualStyle(
    val accent: Color,
    val softText: Color,
    val onAccentInk: Color,
    val bellGradientTop: Color,
    val bellGradientBottom: Color,
    val icon: ImageVector,
    val widgetStatusColorArgb: Int,
)

fun ServiceAlertCategory.visualStyle(isDarkSurface: Boolean = true): AlertVisualStyle = if (isDarkSurface) {
    when (this) {
        ServiceAlertCategory.CRITICAL -> AlertVisualStyle(
            accent = AccentRed,
            softText = Color(0xFFFFA3A3),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE5C1420),
            bellGradientBottom = Color(0xEB2F0A11),
            icon = Icons.Rounded.Warning,
            widgetStatusColorArgb = 0xFFFF8A8A.toInt(),
        )
        ServiceAlertCategory.DISRUPTION -> AlertVisualStyle(
            accent = AccentOrange,
            softText = Color(0xFFFDBA74),
            onAccentInk = DarkInkOnAccent,
            bellGradientTop = Color(0xEE5A260C),
            bellGradientBottom = Color(0xEB2E1205),
            icon = ToBusIcons.WarningAmber,
            widgetStatusColorArgb = 0xFFFB923C.toInt(),
        )
        ServiceAlertCategory.NOTICE -> AlertVisualStyle(
            accent = AccentGold,
            softText = Color(0xFFFDE68A),
            onAccentInk = DarkInkOnAccent,
            bellGradientTop = Color(0xEE4A3712),
            bellGradientBottom = Color(0xEB241B08),
            icon = ToBusIcons.WarningAmber,
            widgetStatusColorArgb = 0xFFFBBF24.toInt(),
        )
        ServiceAlertCategory.POSITIVE -> AlertVisualStyle(
            accent = AccentEmerald,
            softText = Color(0xFF6EE7B7),
            onAccentInk = DarkInkOnAccent,
            bellGradientTop = Color(0xEE0D4433),
            bellGradientBottom = Color(0xEB07231A),
            icon = ToBusIcons.AutoAwesome,
            widgetStatusColorArgb = 0xFF34D399.toInt(),
        )
        ServiceAlertCategory.INFO -> AlertVisualStyle(
            accent = AccentCyan,
            softText = Color(0xFF7DD3FC),
            onAccentInk = DarkInkOnAccent,
            bellGradientTop = Color(0xEE0E3A54),
            bellGradientBottom = Color(0xEB071F2E),
            icon = Icons.Rounded.Info,
            widgetStatusColorArgb = 0xFF38BDF8.toInt(),
        )
    }
} else {
    when (this) {
        ServiceAlertCategory.CRITICAL -> AlertVisualStyle(
            accent = AccentRedLightMode,
            softText = Color(0xFF991B1B),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE5C1420),
            bellGradientBottom = Color(0xEB2F0A11),
            icon = Icons.Rounded.Warning,
            widgetStatusColorArgb = 0xFFFF8A8A.toInt(),
        )
        ServiceAlertCategory.DISRUPTION -> AlertVisualStyle(
            accent = AccentOrangeLightMode,
            softText = Color(0xFF9A3412),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE5A260C),
            bellGradientBottom = Color(0xEB2E1205),
            icon = ToBusIcons.WarningAmber,
            widgetStatusColorArgb = 0xFFFB923C.toInt(),
        )
        ServiceAlertCategory.NOTICE -> AlertVisualStyle(
            accent = AccentAmberLightMode,
            softText = Color(0xFF78350F),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE4A3712),
            bellGradientBottom = Color(0xEB241B08),
            icon = ToBusIcons.WarningAmber,
            widgetStatusColorArgb = 0xFFFBBF24.toInt(),
        )
        ServiceAlertCategory.POSITIVE -> AlertVisualStyle(
            accent = AccentEmeraldLightMode,
            softText = Color(0xFF065F46),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE0D4433),
            bellGradientBottom = Color(0xEB07231A),
            icon = ToBusIcons.AutoAwesome,
            widgetStatusColorArgb = 0xFF34D399.toInt(),
        )
        ServiceAlertCategory.INFO -> AlertVisualStyle(
            accent = AccentCyanLightMode,
            softText = Color(0xFF075985),
            onAccentInk = Color.White,
            bellGradientTop = Color(0xEE0E3A54),
            bellGradientBottom = Color(0xEB071F2E),
            icon = Icons.Rounded.Info,
            widgetStatusColorArgb = 0xFF38BDF8.toInt(),
        )
    }
}

/**
 * Calibrated Material 3 Expressive tonal colors for the top-bar GTT alerts bell & unread badge.
 * Keeps every [ServiceAlertCategory] visually distinct (red strike vs orange detour vs amber notice
 * vs emerald boost vs sky info) while guaranteeing WCAG AA (>= 4.5:1) contrast in both Light & Dark modes.
 */
@Immutable
data class ExpressiveAlertBellColors(
    val container: Color,
    val onContainer: Color,
    val badgeContainer: Color,
    val onBadge: Color,
)

fun ServiceAlertCategory.expressiveBellColors(
    isDarkSurface: Boolean,
    errorContainer: Color,
    onErrorContainer: Color,
    error: Color,
    onError: Color,
): ExpressiveAlertBellColors = if (isDarkSurface) {
    when (this) {
        ServiceAlertCategory.CRITICAL -> ExpressiveAlertBellColors(
            container = errorContainer,
            onContainer = onErrorContainer,
            badgeContainer = error,
            onBadge = onError,
        )
        ServiceAlertCategory.DISRUPTION -> ExpressiveAlertBellColors(
            container = Color(0xFF53280B),
            onContainer = Color(0xFFFFDCC2),
            badgeContainer = Color(0xFFFB923C),
            onBadge = Color(0xFF1F0C00),
        )
        ServiceAlertCategory.NOTICE -> ExpressiveAlertBellColors(
            container = Color(0xFF47370A),
            onContainer = Color(0xFFFDE68A),
            badgeContainer = Color(0xFFFBBF24),
            onBadge = Color(0xFF1F1600),
        )
        ServiceAlertCategory.POSITIVE -> ExpressiveAlertBellColors(
            container = Color(0xFF0B3B2B),
            onContainer = Color(0xFFA7F3D0),
            badgeContainer = Color(0xFF34D399),
            onBadge = Color(0xFF032117),
        )
        ServiceAlertCategory.INFO -> ExpressiveAlertBellColors(
            container = Color(0xFF0C354D),
            onContainer = Color(0xFFBAE6FD),
            badgeContainer = Color(0xFF38BDF8),
            onBadge = Color(0xFF031C2B),
        )
    }
} else {
    when (this) {
        ServiceAlertCategory.CRITICAL -> ExpressiveAlertBellColors(
            container = errorContainer,
            onContainer = onErrorContainer,
            badgeContainer = error,
            onBadge = onError,
        )
        ServiceAlertCategory.DISRUPTION -> ExpressiveAlertBellColors(
            container = Color(0xFFFFE4CC),
            onContainer = Color(0xFF6B2404),
            badgeContainer = Color(0xFFC2410C),
            onBadge = Color.White,
        )
        ServiceAlertCategory.NOTICE -> ExpressiveAlertBellColors(
            container = Color(0xFFFEF0C7),
            onContainer = Color(0xFF693805),
            badgeContainer = Color(0xFF9A5200),
            onBadge = Color.White,
        )
        ServiceAlertCategory.POSITIVE -> ExpressiveAlertBellColors(
            container = Color(0xFFD1FAE5),
            onContainer = Color(0xFF065F46),
            badgeContainer = Color(0xFF047857),
            onBadge = Color.White,
        )
        ServiceAlertCategory.INFO -> ExpressiveAlertBellColors(
            container = Color(0xFFE0F2FE),
            onContainer = Color(0xFF075985),
            badgeContainer = Color(0xFF0369A1),
            onBadge = Color.White,
        )
    }
}

/**
 * Harmonized Material 3 Expressive semantic direction colors derived from a route's map direction
 * color ([accent]) blended into the active Material You [surfaceBase]. Keeps the popup faithful
 * to Material You while giving Direction A vs Direction B an immediate, unmistakable tonal cue
 * with WCAG AA (>= 4.5:1) contrast in both Light and Dark modes.
 */
@Immutable
data class ExpressiveDirectionColors(
    val container: Color,
    val onContainer: Color,
    val pillContainer: Color,
    val onPillContainer: Color,
    val dot: Color,
)

fun expressiveDirectionColors(
    accent: Color,
    surfaceBase: Color,
    isDarkSurface: Boolean,
): ExpressiveDirectionColors = if (isDarkSurface) {
    val ink = lerp(accent, Color.White, 0.62f)
    ExpressiveDirectionColors(
        container = lerp(surfaceBase, accent, 0.25f),
        onContainer = ink,
        pillContainer = lerp(surfaceBase, accent, 0.20f),
        onPillContainer = ink,
        dot = accent,
    )
} else {
    val ink = lerp(accent, Color(0xFF0B0E14), 0.68f)
    ExpressiveDirectionColors(
        container = lerp(surfaceBase, accent, 0.24f),
        onContainer = ink,
        pillContainer = lerp(surfaceBase, accent, 0.18f),
        onPillContainer = ink,
        dot = accent,
    )
}


