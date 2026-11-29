package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.data.model.RouteColorPalette

val LocalRoutePalette = staticCompositionLocalOf { RouteColorPalette.TURIN_GOLD }

object ToBusThemeTokens {
    val palette: RouteColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalRoutePalette.current

    val primaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = Color(LocalRoutePalette.current.primaryArgb)

    val secondaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = Color(LocalRoutePalette.current.secondaryArgb)

    val onPrimaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = Color(LocalRoutePalette.current.onPrimaryArgb)

    val onSecondaryAccent: Color
        @Composable
        @ReadOnlyComposable
        get() = Color(LocalRoutePalette.current.onSecondaryArgb)
}

private fun buildDarkTranslucentGlassScheme(palette: RouteColorPalette) = darkColorScheme(
    primary = Color(palette.primaryArgb),
    onPrimary = Color(palette.onPrimaryArgb),
    primaryContainer = GlassPillActiveFill,
    onPrimaryContainer = TextPrimary,
    secondary = Color(palette.secondaryArgb),
    onSecondary = Color(palette.onSecondaryArgb),
    secondaryContainer = GlassCardFill,
    onSecondaryContainer = TextHero,
    tertiary = AccentEmerald,
    onTertiary = DarkInkOnAccent,
    error = AccentRed,
    onError = TextPrimary,
    background = GlassRootBlack,
    onBackground = TextPrimary,
    surface = GlassCardFill,
    onSurface = TextPrimary,
    surfaceVariant = SmokedGlassFill,
    onSurfaceVariant = TextSubtitle,
    outline = GlassPillBorder,
    outlineVariant = GlassBandBorder,
)

@Composable
fun ToBusTheme(
    palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    content: @Composable () -> Unit,
) {
    val scheme = remember(palette) { buildDarkTranslucentGlassScheme(palette) }
    CompositionLocalProvider(LocalRoutePalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            content = content,
        )
    }
}
