package com.tobus.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TurinBoardingPassMathTest {

    @Test
    fun normalizeSignedAngle180_isContinuousAcrossMultiplesOf360() {
        for (k in -3..3) {
            val base = k * 360f
            assertEquals(0f, normalizeSignedAngle180(base), 0.001f)
            assertEquals(-0.1f, normalizeSignedAngle180(base - 0.1f), 0.001f)
            assertEquals(0.1f, normalizeSignedAngle180(base + 0.1f), 0.001f)
        }
    }

    @Test
    fun computeTicketParallaxX_frontFaceDoesNotSnapAcross360Boundary() {
        val justBelow = computeTicketParallaxX(359.9f, isBackFace = false)
        val exact = computeTicketParallaxX(360.0f, isBackFace = false)
        val justAbove = computeTicketParallaxX(360.1f, isBackFace = false)

        assertTrue("Expected smooth near-zero parallax just below 360°, got $justBelow", abs(justBelow) < 0.05f)
        assertEquals(0f, exact, 0.001f)
        assertTrue("Expected smooth near-zero parallax just above 360°, got $justAbove", abs(justAbove) < 0.05f)
    }

    @Test
    fun computeTicketParallaxX_backFaceCenteredAt180And540() {
        assertEquals(0f, computeTicketParallaxX(180f, isBackFace = true), 0.001f)
        assertEquals(0f, computeTicketParallaxX(540f, isBackFace = true), 0.001f)
        assertTrue(abs(computeTicketParallaxX(179.9f, isBackFace = true)) < 0.05f)
        assertTrue(abs(computeTicketParallaxX(180.1f, isBackFace = true)) < 0.05f)
    }

    @Test
    fun computeValidatorStressStep_breaksOnceAtThresholdAndClamps() {
        var abuse = 0
        var brokenEvents = 0
        repeat(4) {
            val (next, justBroke) = computeValidatorStressStep(abuse, 1)
            abuse = next
            if (justBroke) brokenEvents += 1
        }
        assertEquals(4, abuse)
        assertEquals(0, brokenEvents)

        val (atBreak, brokeNow) = computeValidatorStressStep(abuse, 1)
        assertEquals(VALIDATOR_ABUSE_BREAK_THRESHOLD, atBreak)
        assertTrue(brokeNow)

        val (afterBreak, brokeAgain) = computeValidatorStressStep(atBreak, 2)
        assertEquals(VALIDATOR_ABUSE_BREAK_THRESHOLD, afterBreak)
        assertTrue(!brokeAgain)
    }

    @Test
    fun computeValidatorStressStep_hardYankBreaksFasterAndIgnoresNegativeDelta() {
        val (clampedZero, brokeNeg) = computeValidatorStressStep(0, -3)
        assertEquals(0, clampedZero)
        assertTrue(!brokeNeg)

        val (step1, broke1) = computeValidatorStressStep(0, 2)
        val (step2, broke2) = computeValidatorStressStep(step1, 2)
        val (step3, broke3) = computeValidatorStressStep(step2, 2)
        assertEquals(4, step2)
        assertTrue(!broke1 && !broke2)
        assertEquals(VALIDATOR_ABUSE_BREAK_THRESHOLD, step3)
        assertTrue(broke3)
    }
}
