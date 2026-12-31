package com.tobus.ui.screens

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tobus.ui.expressive.ExpressiveOrganicShapeKind
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.illustration.VEHICLE_BADGE_MAX_TILT_DEG
import com.tobus.ui.illustration.VehicleBadgeMotionState
import com.tobus.ui.illustration.computeBadgeDragTilt
import com.tobus.ui.illustration.computeDepotPortalMetrics
import com.tobus.ui.illustration.computeVehiclePortalFraming
import com.tobus.ui.illustration.computeWindshieldGlintShift
import com.tobus.ui.illustration.insetSegment
import com.tobus.ui.illustration.normalizeBadgeSignedAngle180
import com.tobus.ui.illustration.projectIsoPoint
import com.tobus.ui.illustration.resolveDepotShutterDropFraction
import com.tobus.ui.illustration.resolveIsoVehiclePalette
import com.tobus.ui.illustration.resolveVehicleBadgePhysicsSpec
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractiveVehicleBadgeMathTest {

    @Test
    fun resolvePhysics_mapsMovingStationaryTerminusDepotWarningAndCrowdedStates() {
        val movingFast = resolveVehicleBadgePhysicsSpec(
            isMoving = true,
            speedKmh = 45f,
            isAtTerminus = false,
            isInDepot = false,
            hasWarning = false,
            isCrowded = false,
        )
        assertEquals(VehicleBadgeMotionState.MOVING, movingFast.motionState)
        assertTrue(movingFast.suspensionAmplitudeDp in 1.45f..2.25f)
        assertTrue(movingFast.rollAmplitudeDeg in 1.20f..2.15f)
        assertTrue("Moving bursts must include genuine 0-FPS rest pauses", movingFast.burstPauseMs >= 2_550L)
        assertFalse(movingFast.allowPlayfulIdleCue)
        assertFalse(movingFast.showCrowdedAccent)

        val movingSlow = resolveVehicleBadgePhysicsSpec(
            isMoving = true,
            speedKmh = 10f,
            isAtTerminus = false,
            isInDepot = false,
            hasWarning = false,
            isCrowded = true,
        )
        assertEquals(VehicleBadgeMotionState.MOVING, movingSlow.motionState)
        assertTrue(movingSlow.suspensionAmplitudeDp < movingFast.suspensionAmplitudeDp)
        assertTrue(movingSlow.rollAmplitudeDeg < movingFast.rollAmplitudeDeg)
        assertTrue(movingSlow.suspensionHalfPeriodMs > movingFast.suspensionHalfPeriodMs)
        assertTrue(movingSlow.burstPauseMs > movingFast.burstPauseMs)
        assertTrue(movingSlow.showCrowdedAccent)

        val stationary = resolveVehicleBadgePhysicsSpec(
            isMoving = false,
            speedKmh = 0f,
            isAtTerminus = false,
            isInDepot = false,
            hasWarning = false,
            isCrowded = false,
        )
        assertEquals(VehicleBadgeMotionState.STATIONARY, stationary.motionState)
        assertEquals(0f, stationary.suspensionAmplitudeDp, 0.0001f)
        assertEquals(0f, stationary.rollAmplitudeDeg, 0.0001f)
        assertEquals(0L, stationary.burstPauseMs)
        assertTrue(stationary.allowPlayfulIdleCue)

        val terminus = resolveVehicleBadgePhysicsSpec(
            isMoving = false,
            speedKmh = null,
            isAtTerminus = true,
            isInDepot = false,
            hasWarning = false,
            isCrowded = true,
        )
        assertEquals(VehicleBadgeMotionState.AT_TERMINUS, terminus.motionState)
        assertEquals(0f, terminus.suspensionAmplitudeDp, 0.0001f)
        assertTrue(terminus.allowPlayfulIdleCue)
        assertTrue(terminus.showCrowdedAccent)

        val depot = resolveVehicleBadgePhysicsSpec(
            isMoving = false,
            speedKmh = null,
            isAtTerminus = false,
            isInDepot = true,
            hasWarning = false,
            isCrowded = false,
        )
        assertEquals(VehicleBadgeMotionState.IN_DEPOT, depot.motionState)
        assertEquals(0f, depot.suspensionAmplitudeDp, 0.0001f)
        assertTrue(depot.allowPlayfulIdleCue)

        val warning = resolveVehicleBadgePhysicsSpec(
            isMoving = true,
            speedKmh = 30f,
            isAtTerminus = false,
            isInDepot = false,
            hasWarning = true,
            isCrowded = true,
        )
        assertEquals(VehicleBadgeMotionState.WARNING, warning.motionState)
        assertEquals(0f, warning.suspensionAmplitudeDp, 0.0001f)
        assertEquals(0f, warning.rollAmplitudeDeg, 0.0001f)
        assertFalse(warning.allowPlayfulIdleCue)
        assertFalse(warning.showCrowdedAccent)
    }

    @Test
    fun resolvePhysics_handlesNullNegativeExtremeAndNanSpeedsSafely() {
        val cases = listOf(null, -20f, 0f, 5f, 180f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (speed in cases) {
            val spec = resolveVehicleBadgePhysicsSpec(
                isMoving = true,
                speedKmh = speed,
                isAtTerminus = false,
                isInDepot = false,
                hasWarning = false,
                isCrowded = false,
            )
            assertTrue("speed=$speed produced non-finite speedFactor", spec.speedFactor.isFinite())
            assertTrue("speed=$speed out of suspension bounds", spec.suspensionAmplitudeDp in 1.45f..2.25f)
            assertTrue("speed=$speed out of roll bounds", spec.rollAmplitudeDeg in 1.20f..2.15f)
            assertTrue("speed=$speed out of halfPeriod bounds", spec.suspensionHalfPeriodMs in 205..300)
            assertTrue("speed=$speed out of burstPause bounds", spec.burstPauseMs in 2_550L..3_500L)
        }
    }

    @Test
    fun projectIsoPoint_exposesThreeFacesAndHandlesInvalidInputsSafely() {
        val frontBottom = projectIsoPoint(x = 0f, y = 0f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val rearRight = projectIsoPoint(x = 1.5f, y = 0f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val frontLeft = projectIsoPoint(x = 0f, y = 0.7f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val frontRoof = projectIsoPoint(x = 0f, y = 0f, z = 0.8f, originX = 50f, originY = 80f, scale = 20f)

        assertTrue("Rear flank corner should be to the right and above front corner", rearRight.x > frontBottom.x && rearRight.y < frontBottom.y)
        assertTrue("Front-left nose corner should be to the left and above front corner", frontLeft.x < frontBottom.x && frontLeft.y < frontBottom.y)
        assertEquals(frontBottom.x, frontRoof.x, 0.001f)
        assertTrue("Roof must project above ground", frontRoof.y < frontBottom.y)

        val nanProj = projectIsoPoint(Float.NaN, 0f, Float.POSITIVE_INFINITY, 50f, 80f, 20f)
        assertEquals(50f, nanProj.x, 0.001f)
        assertEquals(80f, nanProj.y, 0.001f)
    }

    @Test
    fun paletteResolution_ensuresHighFigureGroundContrastInDarkThemes() {
        val goldAccent = Color(0xFFFFB703)
        val darkScheme = darkColorScheme()
        val darkDir = expressiveDirectionColors(goldAccent, darkScheme.surfaceContainerLow, isDarkSurface = true)
        val expressiveDark = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = darkDir,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFFB703),
            orangeInk = Color(0xFFFF7A00),
            redInk = Color(0xFFEF4444),
            isInDepot = false,
        )
        // Expressive Dark chassis must pop brightly against the dark tonal cookie (never muddy!)
        assertTrue(
            "Expressive Dark roof (${expressiveDark.roofFront.luminance()}) must clearly stand out from pedestal (${expressiveDark.pedestalContainer.luminance()})",
            expressiveDark.roofFront.luminance() - expressiveDark.pedestalContainer.luminance() >= 0.40f,
        )

        val liquidGlass = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = Color(0xFF38BDF8),
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFFB703),
            orangeInk = Color(0xFFFF7A00),
            redInk = Color(0xFFEF4444),
            isInDepot = false,
        )
        assertTrue(
            "Liquid Glass roof must clearly separate from dark obsidian pedestal",
            liquidGlass.roofFront.luminance() - liquidGlass.pedestalContainer.luminance() >= 0.36f,
        )

        val liquidGlassDarkBlue = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = Color(0xFF1D4ED8),
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFFB703),
            orangeInk = Color(0xFFFF7A00),
            redInk = Color(0xFFEF4444),
            isInDepot = false,
        )
        assertTrue(
            "Liquid Glass roof (${liquidGlassDarkBlue.roofFront.luminance()}) must stay brightly legible even with dark blue accents",
            liquidGlassDarkBlue.roofFront.luminance() - liquidGlassDarkBlue.pedestalContainer.luminance() >= 0.32f,
        )
        assertTrue(
            "Liquid Glass nose (${liquidGlassDarkBlue.noseTop.luminance()}) must clearly separate from dark pedestal",
            liquidGlassDarkBlue.noseTop.luminance() - liquidGlassDarkBlue.pedestalContainer.luminance() >= 0.16f,
        )

        val lightScheme = lightColorScheme()
        val lightDir = expressiveDirectionColors(goldAccent, lightScheme.surfaceContainerLow, isDarkSurface = false)
        val expressiveLight = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = false,
            badgeAccent = goldAccent,
            dirColors = lightDir,
            colorScheme = lightScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFD97706),
            orangeInk = Color(0xFFEA580C),
            redInk = Color(0xFFDC2626),
            isInDepot = false,
        )
        // Expressive Light glass must contrast clearly against light roof
        assertTrue(
            "Expressive Light mirrored windows must contrast clearly with roof",
            expressiveLight.roofFront.luminance() - expressiveLight.glassBottom.luminance() >= 0.55f,
        )
    }

    @Test
    fun dragTiltAndWindshieldGlint_areContinuousClampedAndNanSafe() {
        val extremeRightDown = computeBadgeDragTilt(deltaX = 5000f, deltaY = 5000f, sizePx = 120f)
        assertEquals(-VEHICLE_BADGE_MAX_TILT_DEG, extremeRightDown.x, 0.001f)
        assertEquals(VEHICLE_BADGE_MAX_TILT_DEG, extremeRightDown.y, 0.001f)

        val extremeLeftUp = computeBadgeDragTilt(deltaX = -5000f, deltaY = -5000f, sizePx = 120f)
        assertEquals(VEHICLE_BADGE_MAX_TILT_DEG, extremeLeftUp.x, 0.001f)
        assertEquals(-VEHICLE_BADGE_MAX_TILT_DEG, extremeLeftUp.y, 0.001f)

        val invalidSize = computeBadgeDragTilt(deltaX = 10f, deltaY = 10f, sizePx = 0f)
        assertEquals(0f, invalidSize.x, 0.0001f)
        assertEquals(0f, invalidSize.y, 0.0001f)

        val nanInput = computeBadgeDragTilt(deltaX = Float.NaN, deltaY = Float.POSITIVE_INFINITY, sizePx = 120f)
        assertEquals(0f, nanInput.x, 0.0001f)
        assertEquals(0f, nanInput.y, 0.0001f)

        assertEquals(-0.5f, normalizeBadgeSignedAngle180(-0.5f), 0.001f)
        assertEquals(0.5f, normalizeBadgeSignedAngle180(360.5f), 0.001f)
        assertEquals(-0.5f, normalizeBadgeSignedAngle180(-360.5f), 0.001f)
        assertEquals(0f, normalizeBadgeSignedAngle180(Float.NaN), 0.001f)

        val leftOfZero = computeWindshieldGlintShift(rotXDeg = 0f, rotYDeg = -0.1f)
        val rightOfZero = computeWindshieldGlintShift(rotXDeg = 0f, rotYDeg = 0.1f)
        assertTrue(
            "Glint shift must be continuous across 0°, delta=${kotlin.math.abs(rightOfZero - leftOfZero)}",
            kotlin.math.abs(rightOfZero - leftOfZero) < 0.05f,
        )

        val safeNanGlint = computeWindshieldGlintShift(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN)
        assertTrue(safeNanGlint.isFinite())
        assertEquals(0f, safeNanGlint, 0.0001f)
    }

    @Test
    fun optionAPortalFraming_keepsRearInsideBothPedestalsWhileFrontNoseEmerges() {
        val w = 48f
        val h = 48f
        val glassInnerMin = 4.2f
        val glassInnerMax = 43.8f
        val cookieHalf = 22.5f

        for (isTram in listOf(true, false)) {
            val len = if (isTram) 1.82f else 1.54f
            val wid = if (isTram) 0.62f else 0.72f
            val zBase = if (isTram) 0.14f else 0.16f
            val bodyH = if (isTram) 0.68f else 0.74f
            val zTop = zBase + bodyH
            val maxVisualZ = if (isTram) zTop + 0.38f else zTop + 0.11f

            val framing = computeVehiclePortalFraming(w, h, isTram, len, wid, maxVisualZ)
            assertTrue(framing.isoScale > 0f && framing.isoScale.isFinite())

            fun iso(x: Float, y: Float, z: Float): Offset =
                projectIsoPoint(x, y, z, framing.originX, framing.originY, framing.isoScale)

            // Rear and top features must stay cleanly INSIDE both Glass squircle and Expressive Cookie7
            val rearPoints = listOf(
                iso(len, 0f, zBase),
                iso(len, 0f, zTop),
                iso(len, wid, zTop),
                if (isTram) iso(0.48f, wid * 0.5f, zTop + 0.38f) else iso(0.92f, wid * 0.5f, zTop + 0.09f),
            )
            for (pt in rearPoints) {
                assertTrue(
                    "isTram=$isTram rear point $pt must stay inside Glass pedestal [$glassInnerMin..$glassInnerMax]",
                    pt.x in glassInnerMin..glassInnerMax && pt.y in glassInnerMin..glassInnerMax,
                )
                val dx = pt.x - w * 0.5f
                val dy = pt.y - h * 0.5f
                val r = hypot(dx, dy)
                val cookieR = cookieHalf * ExpressiveOrganicShapeKind.COOKIE_7.radiusAt(atan2(dy.toDouble(), dx.toDouble()))
                assertTrue(
                    "isTram=$isTram rear point $pt (r=$r) must stay inside Cookie7 (r=$cookieR)",
                    r < cookieR - 0.5f,
                )
            }

            // Front nose corners must emerge past the bottom-left pedestal lip (Option-A 3D pop-out)
            val frontBotLeft = iso(0f, wid, zBase)
            val frontBotRight = iso(0f, 0f, zBase)
            assertTrue("isTram=$isTram front-left must emerge past left Glass border", frontBotLeft.x < 3f)
            assertTrue("isTram=$isTram front-right must emerge past bottom Glass border", frontBotRight.y > 44.5f)
        }

        val invalid = computeVehiclePortalFraming(0f, Float.NaN, isTram = true, len = 1.8f, wid = 0.6f, maxVisualZ = 1.2f)
        assertEquals(0f, invalid.isoScale, 0.0001f)
    }

    @Test
    fun insetSegment_shortensEndpointsSafelyWithoutInvertingOrProducingNaNs() {
        val (s, e) = insetSegment(Offset(0f, 0f), Offset(10f, 0f), insetPx = 2f)
        assertEquals(2f, s.x, 0.001f)
        assertEquals(8f, e.x, 0.001f)
        assertEquals(0f, s.y, 0.001f)

        // Short segment caps inset at 35% of length so endpoints never invert
        val (sShort, eShort) = insetSegment(Offset(0f, 0f), Offset(4f, 0f), insetPx = 10f)
        assertTrue(sShort.x < eShort.x)
        assertEquals(1.4f, sShort.x, 0.001f)
        assertEquals(2.6f, eShort.x, 0.001f)

        // Degenerate / NaN inputs return cleanly without NaN propagation
        val (sZero, eZero) = insetSegment(Offset(5f, 5f), Offset(5f, 5f), insetPx = 2f)
        assertEquals(5f, sZero.x, 0.001f)
        assertEquals(5f, eZero.x, 0.001f)

        val (sNan, _) = insetSegment(Offset(0f, 0f), Offset(10f, 0f), insetPx = Float.NaN)
        assertEquals(0f, sNan.x, 0.001f)
    }

    @Test
    fun depotShutterDropFraction_behavesPredictablyAndStaysNanSafe() {
        // Out of depot: shutter stays completely retracted
        assertEquals(0f, resolveDepotShutterDropFraction(isInDepot = false, shutterProgress = 1f, peekLift = 0f), 0.0001f)
        assertEquals(0f, resolveDepotShutterDropFraction(isInDepot = false, shutterProgress = 1f, peekLift = 0.5f), 0.0001f)

        // Resting in depot: covers ~24% of pedestal top
        val rested = resolveDepotShutterDropFraction(isInDepot = true, shutterProgress = 1f, peekLift = 0f)
        assertTrue("Rested shutter drop ($rested) should be around 0.24f", rested in 0.20f..0.28f)

        // Tap peek lifts shutter noticeably (~12%)
        val peeked = resolveDepotShutterDropFraction(isInDepot = true, shutterProgress = 1f, peekLift = 1f)
        assertTrue("Peeked shutter ($peeked) must be clearly smaller than rested ($rested)", peeked < rested - 0.08f)
        assertTrue("Peeked shutter ($peeked) should sit around 0.12f", peeked in 0.09f..0.15f)

        // Extreme & non-finite inputs remain clamped within [0f..0.34f]
        val extreme = resolveDepotShutterDropFraction(isInDepot = true, shutterProgress = 99f, peekLift = -5f)
        assertTrue("Extreme input must stay clamped <= 0.34f, got $extreme", extreme in 0f..0.34f)
        val nanProg = resolveDepotShutterDropFraction(isInDepot = true, shutterProgress = Float.NaN, peekLift = Float.POSITIVE_INFINITY)
        assertTrue("NaN input must be finite and safe", nanProg.isFinite() && nanProg in 0f..0.34f)
    }

    @Test
    fun depotPalettes_preserveClearContrastAndAttenuatedLightsAcrossAllThemes() {
        val goldAccent = Color(0xFFF5C542)
        val cyanAccent = Color(0xFF38BDF8)
        val amberInk = Color(0xFFFFB703)
        val orangeInk = Color(0xFFFF7A00)
        val redInk = Color(0xFFEF4444)

        val darkScheme = darkColorScheme()
        val darkDir = expressiveDirectionColors(goldAccent, darkScheme.surfaceContainerLow, isDarkSurface = true)
        val expressiveDarkDepot = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = darkDir,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.IN_DEPOT,
            showCrowdedAccent = false,
            amberInk = amberInk,
            orangeInk = orangeInk,
            redInk = redInk,
            isInDepot = true,
        )
        assertTrue(
            "Expressive Dark depot headlights must stay softly dimmed (<= 0.35f), got ${expressiveDarkDepot.headlightBaseAlpha}",
            expressiveDarkDepot.headlightBaseAlpha <= 0.35f,
        )
        assertTrue(
            "Expressive Dark depot roof (${expressiveDarkDepot.roofFront.luminance()}) must stand out from pedestal (${expressiveDarkDepot.pedestalContainer.luminance()})",
            expressiveDarkDepot.roofFront.luminance() - expressiveDarkDepot.pedestalContainer.luminance() >= 0.32f,
        )
        assertTrue(
            "Expressive Dark depot roof (${expressiveDarkDepot.roofFront.luminance()}) must contrast sharply against shutter (${expressiveDarkDepot.depotShutterFill.luminance()})",
            expressiveDarkDepot.roofFront.luminance() - expressiveDarkDepot.depotShutterFill.luminance() >= 0.35f,
        )
        assertTrue(
            "Expressive Dark depot LED display should be dimmed vs vivid accent",
            expressiveDarkDepot.ledDisplay != goldAccent,
        )

        val liquidGlassDepot = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = cyanAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.IN_DEPOT,
            showCrowdedAccent = false,
            amberInk = amberInk,
            orangeInk = orangeInk,
            redInk = redInk,
            isInDepot = true,
        )
        assertTrue(
            "Liquid Glass depot headlights must stay softly dimmed (<= 0.35f)",
            liquidGlassDepot.headlightBaseAlpha <= 0.35f,
        )
        assertEquals(
            "Liquid Glass depot pedestal rim must use warm amber accent",
            amberInk,
            liquidGlassDepot.pedestalBorder,
        )
        assertTrue(
            "Liquid Glass depot roof (${liquidGlassDepot.roofFront.luminance()}) must contrast clearly against shutter (${liquidGlassDepot.depotShutterFill.luminance()})",
            liquidGlassDepot.roofFront.luminance() - liquidGlassDepot.depotShutterFill.luminance() >= 0.22f,
        )

        val lightScheme = lightColorScheme()
        val lightDir = expressiveDirectionColors(goldAccent, lightScheme.surfaceContainerLow, isDarkSurface = false)
        val expressiveLightDepot = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = false,
            badgeAccent = goldAccent,
            dirColors = lightDir,
            colorScheme = lightScheme,
            motionState = VehicleBadgeMotionState.IN_DEPOT,
            showCrowdedAccent = false,
            amberInk = Color(0xFFD97706),
            orangeInk = Color(0xFFEA580C),
            redInk = Color(0xFFDC2626),
            isInDepot = true,
        )
        assertTrue(
            "Expressive Light depot headlights must stay softly dimmed (<= 0.35f)",
            expressiveLightDepot.headlightBaseAlpha <= 0.35f,
        )
        assertTrue(
            "Expressive Light depot shutter (${expressiveLightDepot.depotShutterFill.luminance()}) must contrast cleanly against light roof (${expressiveLightDepot.roofFront.luminance()})",
            expressiveLightDepot.roofFront.luminance() - expressiveLightDepot.depotShutterFill.luminance() >= 0.50f,
        )
    }

    @Test
    fun depotPortalMetrics_alignsIsometricBayCleanlyForTramAndBus() {
        for (isTram in listOf(true, false)) {
            val len = if (isTram) 1.82f else 1.54f
            val wid = if (isTram) 0.62f else 0.72f
            val zBase = if (isTram) 0.14f else 0.16f
            val bodyH = if (isTram) 0.68f else 0.74f
            val zTop = zBase + bodyH

            val metrics = computeDepotPortalMetrics(isTram = isTram, len = len, wid = wid, zTop = zTop)
            assertTrue(metrics.parkShiftX > 0f && metrics.parkShiftX < 0.4f)
            assertTrue("isTram=$isTram portalX must frame vehicle midsection", metrics.portalX in 0.4f..len)
            assertTrue("isTram=$isTram rearX must enclose vehicle tail", metrics.rearX > len)
            assertTrue("isTram=$isTram rightY must clear vehicle right flank", metrics.rightY < 0f)
            assertTrue("isTram=$isTram leftY must clear vehicle left flank", metrics.leftY > wid)
            assertTrue("isTram=$isTram roofZ must exceed lintelZ", metrics.roofZ > metrics.lintelZ)
            assertTrue("isTram=$isTram canopy overhang must clear vehicle roof", metrics.lintelZ - zTop >= 0.14f)
            assertTrue("isTram=$isTram lintelZ must exceed shutterRestBotZ", metrics.lintelZ > metrics.shutterRestBotZ)
            assertTrue("isTram=$isTram shutter must frame doorway upper opening", metrics.shutterRestBotZ > zBase)
        }
    }

    @Test
    fun historicTramPalette_appliesSubtleVintageLiveryOnlyOutsideDepotAndWarning() {
        val goldAccent = Color(0xFFFFD166)
        val darkScheme = darkColorScheme()
        val darkDir = expressiveDirectionColors(goldAccent, darkScheme.surfaceContainerLow, isDarkSurface = true)
        val lightScheme = lightColorScheme()
        val lightDir = expressiveDirectionColors(goldAccent, lightScheme.surfaceContainerLow, isDarkSurface = false)

        val modernGlass = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = false,
            isHistoricTram = false,
        )
        val vintageGlass = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = false,
            isHistoricTram = true,
        )
        assertTrue(vintageGlass.roofFront != modernGlass.roofFront)
        assertTrue(vintageGlass.flankBottom != modernGlass.flankBottom)
        assertTrue(vintageGlass.bellWaveColor != modernGlass.bellWaveColor)

        val vintageDark = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = darkDir,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = false,
            isHistoricTram = true,
        )
        assertTrue(vintageDark.roofFront.luminance() > vintageDark.flankBottom.luminance())

        val vintageLight = resolveIsoVehiclePalette(
            isExpressive = true,
            isDarkSurface = false,
            badgeAccent = goldAccent,
            dirColors = lightDir,
            colorScheme = lightScheme,
            motionState = VehicleBadgeMotionState.MOVING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFD97706),
            orangeInk = Color(0xFFEA580C),
            redInk = Color(0xFFDC2626),
            isInDepot = false,
            isHistoricTram = true,
        )
        assertTrue(vintageLight.roofFront.luminance() > vintageLight.flankBottom.luminance())
        assertEquals(HistoricTramPalette.BurgundyDeep, vintageLight.pedestalContainer)
        assertTrue(
            "Expressive Light historic pedestal must strongly contrast with cream roof",
            vintageLight.roofFront.luminance() - vintageLight.pedestalContainer.luminance() >= 0.45f,
        )

        val vintageDepot = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.IN_DEPOT,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = true,
            isHistoricTram = true,
        )
        val regularDepot = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.IN_DEPOT,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = true,
            isHistoricTram = false,
        )
        assertTrue(vintageDepot.roofFront != regularDepot.roofFront)
        assertTrue(vintageDepot.roofFront.luminance() < vintageGlass.roofFront.luminance())

        val vintageWarning = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.WARNING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = false,
            isHistoricTram = true,
        )
        val regularWarning = resolveIsoVehiclePalette(
            isExpressive = false,
            isDarkSurface = true,
            badgeAccent = goldAccent,
            dirColors = null,
            colorScheme = darkScheme,
            motionState = VehicleBadgeMotionState.WARNING,
            showCrowdedAccent = false,
            amberInk = Color(0xFFFBBF24),
            orangeInk = Color(0xFFFB923C),
            redInk = Color(0xFFF87171),
            isInDepot = false,
            isHistoricTram = false,
        )
        assertEquals(regularWarning.roofFront, vintageWarning.roofFront)
    }
}
