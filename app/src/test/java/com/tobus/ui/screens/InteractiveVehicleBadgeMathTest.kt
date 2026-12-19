package com.tobus.ui.screens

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
        assertTrue(movingFast.suspensionAmplitudeDp in 0.70f..1.20f)
        assertTrue(movingFast.rollAmplitudeDeg in 0.45f..0.90f)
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
            assertTrue("speed=$speed out of suspension bounds", spec.suspensionAmplitudeDp in 0.70f..1.20f)
            assertTrue("speed=$speed out of roll bounds", spec.rollAmplitudeDeg in 0.45f..0.90f)
            assertTrue("speed=$speed out of halfPeriod bounds", spec.suspensionHalfPeriodMs in 260..440)
        }
    }

    @Test
    fun projectIsoPoint_exposesThreeFacesAndHandlesInvalidInputsSafely() {
        val frontBottom = projectIsoPoint(x = 0f, y = 0f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val rearRight = projectIsoPoint(x = 1.5f, y = 0f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val frontLeft = projectIsoPoint(x = 0f, y = 0.7f, z = 0f, originX = 50f, originY = 80f, scale = 20f)
        val frontRoof = projectIsoPoint(x = 0f, y = 0f, z = 0.8f, originX = 50f, originY = 80f, scale = 20f)

        // +x goes up-right (long flank), +y goes up-left (front nose), +z goes straight up (roof elevation)
        assertTrue("Rear flank corner should be to the right and above front corner", rearRight.x > frontBottom.x && rearRight.y < frontBottom.y)
        assertTrue("Front-left nose corner should be to the left and above front corner", frontLeft.x < frontBottom.x && frontLeft.y < frontBottom.y)
        assertEquals(frontBottom.x, frontRoof.x, 0.001f)
        assertTrue("Roof must project above ground", frontRoof.y < frontBottom.y)

        // NaN safety
        val nanProj = projectIsoPoint(Float.NaN, 0f, Float.POSITIVE_INFINITY, 50f, 80f, 20f)
        assertEquals(50f, nanProj.x, 0.001f)
        assertEquals(80f, nanProj.y, 0.001f)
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
