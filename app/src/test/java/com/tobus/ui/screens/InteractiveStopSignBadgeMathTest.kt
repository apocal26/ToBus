package com.tobus.ui.screens

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tobus.ui.illustration.STOP_SIGN_BOARD_DEPTH
import com.tobus.ui.illustration.STOP_SIGN_BOARD_WIDTH
import com.tobus.ui.illustration.STOP_SIGN_BOARD_Z_BOT
import com.tobus.ui.illustration.STOP_SIGN_BOARD_Z_TOP
import com.tobus.ui.illustration.STOP_SIGN_MAX_TILT_DEG
import com.tobus.ui.illustration.StopSignBadgeMode
import com.tobus.ui.illustration.computeBadgeDragTilt
import com.tobus.ui.illustration.computeStopSignFraming
import com.tobus.ui.illustration.computeWindshieldGlintShift
import com.tobus.ui.illustration.projectIsoPoint
import com.tobus.ui.illustration.resolveStopSignBadgeMode
import com.tobus.ui.illustration.resolveStopSignPalette
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractiveStopSignBadgeMathTest {

    @Test
    fun badgeModeResolution_prioritizesLoadingOverImminentAndDefaultsToIdle() {
        assertEquals(
            StopSignBadgeMode.LOADING,
            resolveStopSignBadgeMode(isLoading = true, hasImminentArrival = true),
        )
        assertEquals(
            StopSignBadgeMode.LOADING,
            resolveStopSignBadgeMode(isLoading = true, hasImminentArrival = false),
        )
        assertEquals(
            StopSignBadgeMode.IMMINENT,
            resolveStopSignBadgeMode(isLoading = false, hasImminentArrival = true),
        )
        assertEquals(
            StopSignBadgeMode.IDLE,
            resolveStopSignBadgeMode(isLoading = false, hasImminentArrival = false),
        )
    }

    @Test
    fun palettes_maintainHighContrastAcrossExpressiveDarkLightAndLiquidGlass() {
        val goldAccent = Color(0xFFF5C542)
        val cyanAccent = Color(0xFF38BDF8)
        val darkBlueAccent = Color(0xFF1D4ED8)
        val liveEmerald = Color(0xFF22C55E)
        val amberInk = Color(0xFFFFB703)

        val darkScheme = darkColorScheme()
        val darkDir = expressiveDirectionColors(goldAccent, darkScheme.surfaceContainerLow, isDarkSurface = true)
        val expressiveDark = resolveStopSignPalette(
            isExpressive = true,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = darkDir,
            colorScheme = darkScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
        )
        assertTrue(
            "Expressive Dark crown (${expressiveDark.crownFront.luminance()}) must clearly pop from pedestal (${expressiveDark.pedestalContainer.luminance()})",
            expressiveDark.crownFront.luminance() - expressiveDark.pedestalContainer.luminance() >= 0.40f,
        )
        assertTrue(
            "Expressive Dark front face (${expressiveDark.faceTop.luminance()}) must maintain >= 0.40 luminance contrast vs pedestal (${expressiveDark.pedestalContainer.luminance()})",
            expressiveDark.faceTop.luminance() - expressiveDark.pedestalContainer.luminance() >= 0.40f,
        )

        val liquidGlassCyan = resolveStopSignPalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = cyanAccent,
            dirColors = null,
            colorScheme = darkScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
        )
        assertTrue(
            "Liquid Glass crown must clearly separate from obsidian pedestal (>= 0.20)",
            liquidGlassCyan.crownFront.luminance() - liquidGlassCyan.pedestalContainer.luminance() >= 0.20f,
        )
        assertTrue(
            "Liquid Glass front face must clearly separate from obsidian pedestal (>= 0.20)",
            liquidGlassCyan.faceTop.luminance() - liquidGlassCyan.pedestalContainer.luminance() >= 0.20f,
        )

        val liquidGlassDarkBlue = resolveStopSignPalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = darkBlueAccent,
            dirColors = null,
            colorScheme = darkScheme,
            isFavorite = true,
            hasImminentArrival = true,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
        )
        assertTrue(
            "Liquid Glass crown (${liquidGlassDarkBlue.crownFront.luminance()}) must stay bright even with dark blue accents",
            liquidGlassDarkBlue.crownFront.luminance() - liquidGlassDarkBlue.pedestalContainer.luminance() >= 0.30f,
        )
        assertEquals(
            "Imminent arrival must switch LED active color to liveEmerald",
            liveEmerald,
            liquidGlassDarkBlue.ledActiveColor,
        )
        assertNotEquals(
            "Normal LED color should differ from liveEmerald",
            liveEmerald,
            liquidGlassCyan.ledActiveColor,
        )
        assertNotEquals(
            "Favorite stop in Liquid Glass should warm-tint pedestal rim toward gold",
            darkBlueAccent,
            liquidGlassDarkBlue.pedestalBorder,
        )

        val lightScheme = lightColorScheme()
        val lightDir = expressiveDirectionColors(goldAccent, lightScheme.surfaceContainerLow, isDarkSurface = false)
        val expressiveLight = resolveStopSignPalette(
            isExpressive = true,
            isDarkSurface = false,
            badgeAccent = goldAccent,
            dirColors = lightDir,
            colorScheme = lightScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = Color(0xFF15803D),
            amberInk = Color(0xFFD97706),
        )
        assertTrue(
            "Expressive Light face (${expressiveLight.faceTop.luminance()}) must strongly contrast with dark LED visor (${expressiveLight.ledPanelFill.luminance()})",
            expressiveLight.faceTop.luminance() - expressiveLight.ledPanelFill.luminance() >= 0.55f,
        )
    }

    @Test
    fun verticalPortalFraming_anchorsBaseInsidePedestalAndEmergesCrownAboveTopRim() {
        // Test at 44dp slot with density = 3f (132px) so 1dp = 3px
        val density = 3f
        val slotPx = 44f * density
        val glassPedestalPx = 40f * density
        val expressivePedestalPx = 42f * density
        val glassTopRimY = (slotPx - glassPedestalPx) * 0.5f // 6px (2dp)
        val glassBottomRimY = slotPx - glassTopRimY // 126px (42dp)
        val expressiveTopRimY = (slotPx - expressivePedestalPx) * 0.5f // 3px (1dp)
        val expressiveBottomRimY = slotPx - expressiveTopRimY // 129px (43dp)

        val framing = computeStopSignFraming(canvasWidthPx = slotPx, canvasHeightPx = slotPx)
        assertTrue("isoScale must be positive", framing.isoScale > 0f)

        fun iso(x: Float, y: Float, z: Float) =
            projectIsoPoint(x, y, z, framing.originX, framing.originY, framing.isoScale)

        val halfW = STOP_SIGN_BOARD_WIDTH * 0.5f
        val depth = STOP_SIGN_BOARD_DEPTH
        val zBot = STOP_SIGN_BOARD_Z_BOT
        val zTop = STOP_SIGN_BOARD_Z_TOP

        // 1. Pole shaft is centered horizontally and seated strictly inside both pedestals
        val poleBase = iso(depth * 0.5f, 0f, 0.02f)
        val plinthBottomY = poleBase.y + framing.isoScale * 0.125f
        assertTrue(
            "Pole should be centered horizontally (got ${poleBase.x} vs ${slotPx * 0.5f})",
            abs(poleBase.x - slotPx * 0.5f) <= slotPx * 0.02f,
        )
        assertTrue(
            "Plinth bottom ($plinthBottomY) must stay strictly inside Liquid Glass bottom rim ($glassBottomRimY)",
            plinthBottomY < glassBottomRimY - 1.2f * density,
        )
        assertTrue(
            "Plinth bottom ($plinthBottomY) must stay strictly inside Expressive bottom rim ($expressiveBottomRimY)",
            plinthBottomY < expressiveBottomRimY - 0.65f * density,
        )

        // 2. Sign head stays cleanly within horizontal bounds [0.08w .. 0.92w] — never invades right title!
        val leftMost = iso(0f, halfW, zTop)
        val rightMost = iso(depth, -halfW, zBot)
        assertTrue(
            "Sign left edge (${leftMost.x}) must stay inside topCrownOpening left (${slotPx * 0.08f})",
            leftMost.x >= slotPx * 0.14f,
        )
        assertTrue(
            "Sign right edge (${rightMost.x}) must stay inside topCrownOpening right (${slotPx * 0.92f}) without invading title",
            rightMost.x <= slotPx * 0.86f,
        )

        // 3. Top beveled crown emerges gracefully ~2.0..4.0dp above the pedestal top rim
        val crownPeak = iso(depth, halfW, zTop)
        val glassEmergenceDp = (glassTopRimY - crownPeak.y) / density
        val expressiveEmergenceDp = (expressiveTopRimY - crownPeak.y) / density
        assertTrue(
            "Crown should emerge ~2.0..4.0dp above Glass pedestal top rim, got ${glassEmergenceDp}dp",
            glassEmergenceDp in 2.0f..4.0f,
        )
        assertTrue(
            "Crown should emerge ~1.5..3.5dp above Expressive pedestal top rim, got ${expressiveEmergenceDp}dp",
            expressiveEmergenceDp in 1.5f..3.6f,
        )
    }

    @Test
    fun framingAndInteractionMath_areSafeOnZeroAndNonFiniteInputs() {
        val zero = computeStopSignFraming(0f, 0f)
        assertEquals(0f, zero.isoScale, 0.0001f)
        assertEquals(0f, zero.originX, 0.0001f)
        assertEquals(0f, zero.originY, 0.0001f)

        val nan = computeStopSignFraming(Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0f, nan.isoScale, 0.0001f)
        assertEquals(0f, nan.originX, 0.0001f)
        assertEquals(0f, nan.originY, 0.0001f)

        val clampedTilt = computeBadgeDragTilt(
            deltaX = 999f,
            deltaY = -999f,
            sizePx = 132f,
            maxTiltDeg = STOP_SIGN_MAX_TILT_DEG,
        )
        assertEquals(STOP_SIGN_MAX_TILT_DEG, clampedTilt.x, 0.001f)
        assertEquals(STOP_SIGN_MAX_TILT_DEG, clampedTilt.y, 0.001f)

        val nanGlint = computeWindshieldGlintShift(Float.NaN, Float.NEGATIVE_INFINITY, Float.NaN)
        assertEquals(0f, nanGlint, 0.0001f)
    }

    @Test
    fun metroStopPalette_exposesHighContrastMetroRedAndCoherentRimAcrossAllThemes() {
        val goldAccent = Color(0xFFF5C542)
        val liveEmerald = Color(0xFF22C55E)
        val amberInk = Color(0xFFFFB703)
        val darkScheme = darkColorScheme()
        val lightScheme = lightColorScheme()

        val glassMetro = resolveStopSignPalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
            isMetro = true,
        )
        assertEquals(
            "Liquid Glass Metro emblem plate must use official Metro red background",
            glassMetro.metroRed,
            glassMetro.lowerPanelFill,
        )
        assertEquals(
            "Liquid Glass Metro M glyph must be pure white",
            Color.White,
            glassMetro.metroLetterColor,
        )
        assertTrue(
            "Liquid Glass white M (${glassMetro.metroLetterColor.luminance()}) must strongly contrast with Metro red (${glassMetro.metroRed.luminance()})",
            glassMetro.metroLetterColor.luminance() - glassMetro.metroRed.luminance() >= 0.70f,
        )
        assertEquals(
            "Liquid Glass Metro pedestal rim should use Metro red at 70% alpha",
            glassMetro.metroRed.copy(alpha = 0.70f),
            glassMetro.pedestalBorder,
        )
        assertEquals(glassMetro.metroRed, glassMetro.accentBand)
        assertTrue(
            "Metro highlight red must be brighter than base Metro red",
            glassMetro.metroRedHighlight.luminance() > glassMetro.metroRed.luminance(),
        )

        val darkDir = expressiveDirectionColors(goldAccent, darkScheme.surfaceContainerLow, isDarkSurface = true)
        val expressiveDarkMetro = resolveStopSignPalette(
            isExpressive = true,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = darkDir,
            colorScheme = darkScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
            isMetro = true,
        )
        assertEquals(expressiveDarkMetro.metroRed, expressiveDarkMetro.lowerPanelFill)
        assertEquals(Color.White, expressiveDarkMetro.metroLetterColor)
        assertTrue(
            "Expressive Dark white M (${expressiveDarkMetro.metroLetterColor.luminance()}) must strongly contrast with Metro red (${expressiveDarkMetro.metroRed.luminance()})",
            expressiveDarkMetro.metroLetterColor.luminance() - expressiveDarkMetro.metroRed.luminance() >= 0.70f,
        )
        assertEquals(
            "Expressive Dark Metro pedestal rim should use Metro red at 55% alpha",
            expressiveDarkMetro.metroRed.copy(alpha = 0.55f),
            expressiveDarkMetro.pedestalBorder,
        )
        assertEquals(expressiveDarkMetro.metroRed, expressiveDarkMetro.accentBand)

        val lightDir = expressiveDirectionColors(goldAccent, lightScheme.surfaceContainerLow, isDarkSurface = false)
        val expressiveLightMetro = resolveStopSignPalette(
            isExpressive = true,
            isDarkSurface = false,
            badgeAccent = goldAccent,
            dirColors = lightDir,
            colorScheme = lightScheme,
            isFavorite = false,
            hasImminentArrival = false,
            liveEmerald = Color(0xFF15803D),
            amberInk = Color(0xFFD97706),
            isMetro = true,
        )
        assertEquals(expressiveLightMetro.metroRed, expressiveLightMetro.lowerPanelFill)
        assertEquals(Color.White, expressiveLightMetro.metroLetterColor)
        assertTrue(
            "Expressive Light white M (${expressiveLightMetro.metroLetterColor.luminance()}) must strongly contrast with Metro red (${expressiveLightMetro.metroRed.luminance()})",
            expressiveLightMetro.metroLetterColor.luminance() - expressiveLightMetro.metroRed.luminance() >= 0.75f,
        )
        assertEquals(
            "Expressive Light Metro pedestal rim should use Metro red at 48% alpha",
            expressiveLightMetro.metroRed.copy(alpha = 0.48f),
            expressiveLightMetro.pedestalBorder,
        )
        assertEquals(expressiveLightMetro.metroRed, expressiveLightMetro.accentBand)
        assertTrue(
            "Expressive Light Metro highlight red must be brighter than base Metro red",
            expressiveLightMetro.metroRedHighlight.luminance() > expressiveLightMetro.metroRed.luminance(),
        )
    }
}
