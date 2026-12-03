package com.tobus.ui.theme

import android.os.Build
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tobus.R

@OptIn(ExperimentalTextApi::class)
private fun outfitVariableFont(varWeight: Int, weight: FontWeight): Font {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Font(
            resId = R.font.outfit,
            weight = weight,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(varWeight),
            ),
        )
    } else {
        Font(R.font.outfit, weight)
    }
}

val OutfitFontFamily: FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
        outfitVariableFont(120, FontWeight.Thin),
        outfitVariableFont(250, FontWeight.ExtraLight),
        outfitVariableFont(300, FontWeight.Light),
        outfitVariableFont(400, FontWeight.Normal),
        outfitVariableFont(500, FontWeight.Medium),
        outfitVariableFont(600, FontWeight.SemiBold),
        outfitVariableFont(700, FontWeight.Bold),
    )
} else {
    FontFamily(Font(R.font.outfit, FontWeight.Normal))
}

private val CompactPlatformStyle = PlatformTextStyle(includeFontPadding = false)

val AppTypography = Typography(
    // Display / Giant KPIs / Clocks — Outfit 120
    displayLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 48.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.0).sp,
        color = TextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    displayMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp,
        color = TextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    displaySmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
        color = TextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    // Hero Titles / Screen Headers (28sp-38sp) — Outfit 250
    headlineLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.4).sp,
        color = TextHero,
        platformStyle = CompactPlatformStyle,
    ),
    headlineMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        color = TextHero,
        platformStyle = CompactPlatformStyle,
    ),
    headlineSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        color = TextHero,
        platformStyle = CompactPlatformStyle,
    ),
    // Subtitles & Metadata (15sp-18sp) — Outfit 300
    titleLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 19.sp,
        lineHeight = 23.sp,
        color = TextHero,
        platformStyle = CompactPlatformStyle,
    ),
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = TextBody,
        platformStyle = CompactPlatformStyle,
    ),
    titleSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = TextBody,
        platformStyle = CompactPlatformStyle,
    ),
    // Body / Labels / Chips / Buttons (12sp-15sp) — Outfit 400
    bodyLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = TextBody,
    ),
    bodyMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = TextSubtitle,
    ),
    bodySmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TextSubtitle,
    ),
    // Micro-badges & High-contrast CTAs — Outfit 500-600
    labelLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = TextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    labelMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = TextBody,
        platformStyle = CompactPlatformStyle,
    ),
    labelSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
        color = TextSubtitle,
        platformStyle = CompactPlatformStyle,
    ),
)
