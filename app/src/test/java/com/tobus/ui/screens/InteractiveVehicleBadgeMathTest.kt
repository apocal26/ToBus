package com.tobus.ui.screens

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tobus.ui.theme.expressiveDirectionColors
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
        assertTrue(movingFast.suspensionAmplitudeDp in 0.85f..1.40f)
        assertTrue(movingFast.rollAmplitudeDeg in 0.55f..1.10f)
        assertTrue("Moving bursts must include genuine 0-FPS rest pauses", movingFast.burstPauseMs >= 1_750L)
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
            assertTrue("speed=$speed out of suspension bounds", spec.suspensionAmplitudeDp in 0.85f..1.40f)
            assertTrue("speed=$speed out of roll bounds", spec.rollAmplitudeDeg in 0.55f..1.10f)
            assertTrue("speed=$speed out of halfPeriod bounds", spec.suspensionHalfPeriodMs in 210..330)
            assertTrue("speed=$speed out of burstPause bounds", spec.burstPauseMs in 1_750L..2_500L)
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
            liquidGlass.roofFront.luminance() - liquidGlass.pedestalContainer.luminance() >= 0.18f,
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
}
