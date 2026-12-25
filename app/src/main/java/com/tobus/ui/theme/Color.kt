package com.tobus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

// Raw Dark Translucent Glass constants (used in non-composable contexts & Glass theme)
internal val GlassRootBlackRaw = Color(0xFF000000)

internal val GlassBandFillRaw = Color(0x14FFFFFF)          // White 8%
internal val GlassBandBorderRaw = Color(0x22FFFFFF)        // White 13%

internal val GlassPillFillRaw = Color(0x1AFFFFFF)          // White 10%
internal val GlassPillBorderRaw = Color(0x2EFFFFFF)        // White 18%
internal val GlassPillActiveFillRaw = Color(0x38FFFFFF)    // Active pill fill
internal val GlassPillActiveBorderRaw = Color(0x88FFFFFF)  // Active pill border
val GlassSliderBorder = Color(0x52FFFFFF)                  // Subtle specular glass rim
val GlassSliderTop = Color(0x28FFFFFF)
val GlassSliderMid = Color(0x18FFFFFF)
val GlassSliderBottom = Color(0x14FFFFFF)

internal val GlassCardFillRaw = Color(0xFF1C1C22)          // Opaque dark card
internal val GlassCardBorderRaw = Color(0x22FFFFFF)

internal val GlassRowFillRaw = Color(0x16FFFFFF)
internal val GlassRowBorderRaw = Color(0x26FFFFFF)
internal val GlassRowActiveFillRaw = Color(0x33FFFFFF)
internal val GlassRowActiveBorderRaw = Color(0x55FFFFFF)

internal val SmokedGlassFillRaw = Color(0xF514161F)        // Deep smoked obsidian glass
internal val SmokedGlassBorderRaw = Color(0x3DFFFFFF)

val OverlayPillFill = Color(0xEE141824)        // High-legibility Smoked Liquid Glass over dark/satellite map
val OverlayPillLightMapFill = Color(0xEC161E2B) // Deep calibrated Liquid Glass for light maps
val OverlayPillBorder = Color(0x56FFFFFF)
val OverlayPillPressedFill = Color(0xF7222738)
val OverlayPillPressedBorder = Color(0x99FFFFFF)

// Pop-up / bottom sheet Liquid Glass gradients (coherent across pills & inspector cards)
val OverlayCardDarkTop = Color(0xF5171C28)
val OverlayCardDarkBottom = Color(0xF20D1018)
val OverlayCardLightTop = Color(0xF2171F2E)
val OverlayCardLightBottom = Color(0xEE0F1520)
val OverlayBusPillLightTop = Color(0xE818202E)
val OverlayBusPillLightBottom = Color(0xE0111824)
val OverlayShimmerBase = Color(0x16FFFFFF)
val OverlayShimmerHighlight = Color(0x36FFFFFF)

val LiquidGlassSpecularTop = Color(0x70FFFFFF)
val LiquidGlassSpecularMid = Color(0x22FFFFFF)
val LiquidGlassSpecularBottom = Color(0x3EFFFFFF)

val ScrimTopStart = Color(0xB8000000)
val ScrimBottomEnd = Color(0xD2000000)
val LightMapScrimTop = Color(0x1F0F172A)
val LightMapScrimBottom = Color(0x300F172A)

// Raw Typography Ink Hierarchy (Liquid Glass)
internal val GlassTextPrimary = Color(0xFFFFFFFF)
internal val GlassTextHero = Color(0xF5FFFFFF)
internal val GlassTextBody = Color(0xEBFFFFFF)
internal val GlassTextSubtitle = Color(0xC7FFFFFF)
internal val GlassTextTertiary = Color(0xA3FFFFFF)

// Theme-adaptive surface & ink tokens:
// - In LIQUID_GLASS mode: returns the exact original obsidian translucent colors bit-for-bit.
// - In MATERIAL_EXPRESSIVE mode: seamlessly adapts to Material You Dark & Light tonal surfaces.
val GlassRootBlack: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.background else GlassRootBlackRaw

val GlassBandFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerLow else GlassBandFillRaw

val GlassBandBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    } else {
        GlassBandBorderRaw
    }

val GlassPillFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else GlassPillFillRaw

val GlassPillBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    } else {
        GlassPillBorderRaw
    }

val GlassPillActiveFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.primaryContainer else GlassPillActiveFillRaw

val GlassPillActiveBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.primary else GlassPillActiveBorderRaw

val GlassCardFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else GlassCardFillRaw

val GlassCardBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    } else {
        GlassCardBorderRaw
    }

val GlassRowFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else GlassRowFillRaw

val GlassRowBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)
    } else {
        GlassRowBorderRaw
    }

val GlassRowActiveFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.secondaryContainer else GlassRowActiveFillRaw

val GlassRowActiveBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        GlassRowActiveBorderRaw
    }

val SmokedGlassFill: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else SmokedGlassFillRaw

val SmokedGlassBorder: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant else SmokedGlassBorderRaw

val TextPrimary: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.onSurface else GlassTextPrimary

val TextHero: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.onSurface else GlassTextHero

val TextBody: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    } else {
        GlassTextBody
    }

val TextSubtitle: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.onSurfaceVariant else GlassTextSubtitle

val TextTertiary: Color
    @Composable
    @ReadOnlyComposable
    get() = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.76f)
    } else {
        GlassTextTertiary
    }

// Semantic Accents
val AccentCyan = Color(0xFF38BDF8)
val AccentCyanLightMode = Color(0xFF0369A1)
val AccentRed = Color(0xFFDC2626)
val AccentRedOnDark = Color(0xFFFF8A8A)
val AccentRedLightMode = Color(0xFFB91C1C)
val AccentOrange = Color(0xFFF97316)
val AccentOrangeLightMode = Color(0xFF9A3412)
val AccentGold = Color(0xFFFBBF24)
val AccentAmberLightMode = Color(0xFF92400E)
val AccentEmerald = Color(0xFF10B981)
val AccentEmeraldLightMode = Color(0xFF065F46)
val DarkInkOnAccent = Color(0xFF0B0D12)
