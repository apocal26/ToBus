package com.tobus.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.RouteColorPalette

val LocalRoutePalette = staticCompositionLocalOf { RouteColorPalette.TURIN_GOLD }
val LocalAppVisualStyle = staticCompositionLocalOf { AppVisualStyle.LIQUID_GLASS }
val LocalIsExpressiveDark = staticCompositionLocalOf { true }

object ToBusThemeTokens {
    val visualStyle: AppVisualStyle
        @Composable
        @ReadOnlyComposable
        get() = LocalAppVisualStyle.current

    val isExpressive: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalAppVisualStyle.current == AppVisualStyle.MATERIAL_EXPRESSIVE

    val isDarkSurface: Boolean
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive) LocalIsExpressiveDark.current else true

    val palette: RouteColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalRoutePalette.current

    val primaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive) {
            MaterialTheme.colorScheme.primary
        } else {
            Color(LocalRoutePalette.current.primaryArgb)
        }

    val secondaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive) {
            MaterialTheme.colorScheme.tertiary
        } else {
            Color(LocalRoutePalette.current.secondaryArgb)
        }

    val onPrimaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            Color(LocalRoutePalette.current.onPrimaryArgb)
        }

    val onSecondaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive) {
            MaterialTheme.colorScheme.onTertiary
        } else {
            Color(LocalRoutePalette.current.onSecondaryArgb)
        }

    val liveEmerald: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive && !isDarkSurface) AccentEmeraldLightMode else AccentEmerald

    val amberInk: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive && !isDarkSurface) AccentAmberLightMode else AccentGold

    val orangeInk: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive && !isDarkSurface) AccentOrangeLightMode else AccentOrange

    val cyanInk: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive && !isDarkSurface) AccentCyanLightMode else AccentCyan

    val redInk: Color
        @Composable
        @ReadOnlyComposable
        get() = if (isExpressive && !isDarkSurface) AccentRedLightMode else AccentRed
}

private fun buildDarkTranslucentGlassScheme(palette: RouteColorPalette): ColorScheme = darkColorScheme(
    primary = Color(palette.primaryArgb),
    onPrimary = Color(palette.onPrimaryArgb),
    primaryContainer = GlassPillActiveFillRaw,
    onPrimaryContainer = GlassTextPrimary,
    secondary = Color(palette.secondaryArgb),
    onSecondary = Color(palette.onSecondaryArgb),
    secondaryContainer = GlassCardFillRaw,
    onSecondaryContainer = GlassTextHero,
    tertiary = AccentEmerald,
    onTertiary = DarkInkOnAccent,
    error = AccentRed,
    onError = GlassTextPrimary,
    background = GlassRootBlackRaw,
    onBackground = GlassTextPrimary,
    surface = GlassCardFillRaw,
    onSurface = GlassTextPrimary,
    surfaceVariant = SmokedGlassFillRaw,
    onSurfaceVariant = GlassTextSubtitle,
    outline = GlassPillBorderRaw,
    outlineVariant = GlassBandBorderRaw,
)

private fun fallbackLightPrimary(palette: RouteColorPalette): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> Color(0xFF7E5600)
    RouteColorPalette.EMERALD_VIOLET -> Color(0xFF0A6644)
    RouteColorPalette.CORAL_TEAL -> Color(0xFF9E3443)
    RouteColorPalette.COBALT_MAGENTA -> Color(0xFF1A46C4)
}

private fun fallbackLightSecondary(palette: RouteColorPalette): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> Color(0xFF5D533C)
    RouteColorPalette.EMERALD_VIOLET -> Color(0xFF425D52)
    RouteColorPalette.CORAL_TEAL -> Color(0xFF6B4B50)
    RouteColorPalette.COBALT_MAGENTA -> Color(0xFF475569)
}

private fun fallbackLightTertiary(palette: RouteColorPalette): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> Color(0xFF0C648C)
    RouteColorPalette.EMERALD_VIOLET -> Color(0xFF5B3FA8)
    RouteColorPalette.CORAL_TEAL -> Color(0xFF0C645F)
    RouteColorPalette.COBALT_MAGENTA -> Color(0xFF9D174D)
}

/**
 * Rich, vibrant Material 3 Expressive tonal fallback scheme for Android < 12 (pre-Material You).
 * Derives harmonized surface containers and WCAG AA-calibrated primary/secondary/tertiary containers
 * directly from the active [RouteColorPalette].
 */
internal fun buildFallbackExpressiveScheme(
    palette: RouteColorPalette,
    isDark: Boolean,
): ColorScheme {
    val seedPrimary = Color(palette.primaryArgb)
    val seedTertiary = Color(palette.secondaryArgb)
    val lightPrimary = fallbackLightPrimary(palette)
    val darkPrimaryLift = if (palette == RouteColorPalette.COBALT_MAGENTA) 0.44f else 0.26f
    val darkTertiaryLift = if (palette == RouteColorPalette.COBALT_MAGENTA) 0.44f else 0.24f
    val darkPrimary = lerp(seedPrimary, Color.White, darkPrimaryLift)

    return if (isDark) {
        val surface = lerp(Color(0xFF101218), seedPrimary, 0.045f)
        val containerLowest = lerp(Color(0xFF0A0C10), seedPrimary, 0.03f)
        val containerLow = lerp(Color(0xFF171A23), seedPrimary, 0.06f)
        val container = lerp(Color(0xFF1D212D), seedPrimary, 0.08f)
        val containerHigh = lerp(Color(0xFF262B3A), seedPrimary, 0.10f)
        val containerHighest = lerp(Color(0xFF313749), seedPrimary, 0.13f)
        val primaryContainer = lerp(seedPrimary, Color(0xFF141620), 0.64f)
        val secondary = lerp(seedPrimary, Color(0xFFDDE2F2), 0.56f)
        val secondaryContainer = lerp(seedPrimary, Color(0xFF1E2230), 0.72f)
        val tertiary = lerp(seedTertiary, Color.White, darkTertiaryLift)
        val tertiaryContainer = lerp(seedTertiary, Color(0xFF131A26), 0.64f)

        darkColorScheme(
            primary = darkPrimary,
            onPrimary = Color(0xFF13110A),
            primaryContainer = primaryContainer,
            onPrimaryContainer = lerp(seedPrimary, Color.White, 0.84f),
            secondary = secondary,
            onSecondary = Color(0xFF1A1D26),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = lerp(seedPrimary, Color.White, 0.88f),
            tertiary = tertiary,
            onTertiary = Color(0xFF071B26),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = lerp(seedTertiary, Color.White, 0.86f),
            background = surface,
            onBackground = Color(0xFFEAE8F0),
            surface = surface,
            onSurface = Color(0xFFECEAF2),
            surfaceVariant = containerHigh,
            onSurfaceVariant = Color(0xFFC5C4D2),
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = containerLow,
            surfaceContainer = container,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            inverseSurface = Color(0xFFE6E4EE),
            inverseOnSurface = Color(0xFF1C1D24),
            inversePrimary = lightPrimary,
            scrim = Color(0xFF000000),
            outline = Color(0xFF8E8D9B),
            outlineVariant = Color(0xFF454654),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
        )
    } else {
        val surface = lerp(Color(0xFFFAF8FF), seedPrimary, 0.03f)
        val containerLowest = Color(0xFFFFFFFF)
        val containerLow = lerp(Color(0xFFF4F1FA), seedPrimary, 0.05f)
        val container = lerp(Color(0xFFEEEAF6), seedPrimary, 0.07f)
        val containerHigh = lerp(Color(0xFFEAE6F3), seedPrimary, 0.09f)
        val containerHighest = lerp(Color(0xFFE3DEEE), seedPrimary, 0.11f)
        val primaryContainer = lerp(seedPrimary, Color.White, 0.78f)
        val secondary = fallbackLightSecondary(palette)
        val secondaryContainer = lerp(seedPrimary, Color(0xFFECEEF8), 0.80f)
        val tertiary = fallbackLightTertiary(palette)
        val tertiaryContainer = lerp(seedTertiary, Color.White, 0.78f)

        lightColorScheme(
            primary = lightPrimary,
            onPrimary = Color.White,
            primaryContainer = primaryContainer,
            onPrimaryContainer = lerp(seedPrimary, Color(0xFF120E04), 0.78f),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = Color(0xFF1A1D29),
            tertiary = tertiary,
            onTertiary = Color.White,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = lerp(seedTertiary, Color(0xFF041926), 0.78f),
            background = surface,
            onBackground = Color(0xFF1A1B22),
            surface = surface,
            onSurface = Color(0xFF1A1B22),
            surfaceVariant = containerHigh,
            onSurfaceVariant = Color(0xFF474857),
            surfaceContainerLowest = containerLowest,
            surfaceContainerLow = containerLow,
            surfaceContainer = container,
            surfaceContainerHigh = containerHigh,
            surfaceContainerHighest = containerHighest,
            inverseSurface = Color(0xFF2E2F38),
            inverseOnSurface = Color(0xFFF3F1FA),
            inversePrimary = darkPrimary,
            scrim = Color(0xFF000000),
            outline = Color(0xFF777685),
            outlineVariant = Color(0xFFC8C6D6),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
        )
    }
}

@Composable
fun ToBusTheme(
    palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    visualStyle: AppVisualStyle = AppVisualStyle.LIQUID_GLASS,
    darkThemeOverride: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val systemDark = isSystemInDarkTheme()
    val isExpressive = visualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE
    val isDark = if (isExpressive) (darkThemeOverride ?: systemDark) else true

    val scheme = when {
        !isExpressive -> remember(palette) { buildDarkTranslucentGlassScheme(palette) }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> remember(context, isDark, configuration) {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> remember(palette, isDark) { buildFallbackExpressiveScheme(palette, isDark) }
    }
    val typography = if (isExpressive) ExpressiveTypography else AppTypography

    CompositionLocalProvider(
        LocalRoutePalette provides palette,
        LocalAppVisualStyle provides visualStyle,
        LocalIsExpressiveDark provides isDark,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content,
        )
    }
}
