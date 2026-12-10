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
private fun variableFont(resId: Int, varWeight: Int, weight: FontWeight): Font {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Font(
            resId = resId,
            weight = weight,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(varWeight),
            ),
        )
    } else {
        Font(resId, weight)
    }
}

val OutfitFontFamily: FontFamily = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    FontFamily(
        variableFont(R.font.outfit, 120, FontWeight.Thin),
        variableFont(R.font.outfit, 250, FontWeight.ExtraLight),
        variableFont(R.font.outfit, 300, FontWeight.Light),
        variableFont(R.font.outfit, 400, FontWeight.Normal),
        variableFont(R.font.outfit, 500, FontWeight.Medium),
        variableFont(R.font.outfit, 600, FontWeight.SemiBold),
        variableFont(R.font.outfit, 700, FontWeight.Bold),
    )
} else {
    FontFamily(Font(R.font.outfit, FontWeight.Normal))
}

// Bricolage Grotesque is bundled as a static Regular (400) TTF; declaring it honestly at Normal
// lets Android Skia synthesize real bold strokes for Display/Headline/TitleLarge rather than
// mapping weight 400 verbatim onto ExtraBold.
val BricolageGrotesqueFontFamily: FontFamily = FontFamily(
    Font(R.font.bricolage_grotesque, FontWeight.Normal),
)

private val CompactPlatformStyle = PlatformTextStyle(includeFontPadding = false)

val AppTypography = Typography(
    // Display / Giant KPIs / Clocks — Outfit 120
    displayLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 48.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.0).sp,
        color = GlassTextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    displayMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 42.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.8).sp,
        color = GlassTextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    displaySmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Thin,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.6).sp,
        color = GlassTextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    // Hero Titles / Screen Headers (28sp-38sp) — Outfit 250
    headlineLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 34.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.4).sp,
        color = GlassTextHero,
        platformStyle = CompactPlatformStyle,
    ),
    headlineMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        color = GlassTextHero,
        platformStyle = CompactPlatformStyle,
    ),
    headlineSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.ExtraLight,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        color = GlassTextHero,
        platformStyle = CompactPlatformStyle,
    ),
    // Subtitles & Metadata (15sp-18sp) — Outfit 300
    titleLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 19.sp,
        lineHeight = 23.sp,
        color = GlassTextHero,
        platformStyle = CompactPlatformStyle,
    ),
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        color = GlassTextBody,
        platformStyle = CompactPlatformStyle,
    ),
    titleSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = GlassTextBody,
        platformStyle = CompactPlatformStyle,
    ),
    // Body / Labels / Chips / Buttons (12sp-15sp) — Outfit 400
    bodyLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = GlassTextBody,
    ),
    bodyMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Light,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        color = GlassTextSubtitle,
    ),
    bodySmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = GlassTextSubtitle,
    ),
    // Micro-badges & High-contrast CTAs — Outfit 500-600
    labelLarge = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = GlassTextPrimary,
        platformStyle = CompactPlatformStyle,
    ),
    labelMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = GlassTextBody,
        platformStyle = CompactPlatformStyle,
    ),
    labelSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp,
        color = GlassTextSubtitle,
        platformStyle = CompactPlatformStyle,
    ),
)

/**
 * Material 3 Expressive Typography Scale:
 * High-contrast editorial display & headlines in [BricolageGrotesqueFontFamily] (ExtraBold/Bold,
 * tight expressive tracking) paired with genuine multi-weight system [FontFamily.SansSerif]
 * (Roboto) for crisp UI copy, labels, and tabular legibility.
 */
val ExpressiveTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 56.sp,
        lineHeight = 58.sp,
        letterSpacing = (-1.9).sp,
        platformStyle = CompactPlatformStyle,
    ),
    displayMedium = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 46.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.5).sp,
        platformStyle = CompactPlatformStyle,
    ),
    displaySmall = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.2).sp,
        platformStyle = CompactPlatformStyle,
    ),
    headlineLarge = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 38.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.2).sp,
        platformStyle = CompactPlatformStyle,
    ),
    headlineMedium = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.8).sp,
        platformStyle = CompactPlatformStyle,
    ),
    headlineSmall = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
        platformStyle = CompactPlatformStyle,
    ),
    titleLarge = TextStyle(
        fontFamily = BricolageGrotesqueFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.4).sp,
        platformStyle = CompactPlatformStyle,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.15).sp,
        platformStyle = CompactPlatformStyle,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.1).sp,
        platformStyle = CompactPlatformStyle,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.05.sp,
        platformStyle = CompactPlatformStyle,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
        platformStyle = CompactPlatformStyle,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.25.sp,
        platformStyle = CompactPlatformStyle,
    ),
)
