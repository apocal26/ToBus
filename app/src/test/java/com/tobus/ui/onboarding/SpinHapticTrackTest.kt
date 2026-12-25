package com.tobus.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpinHapticTrackTest {
    private fun touches(from: Float, to: Float, angles: List<Pair<Float, Float>>): List<SpinTouch> {
        val track = SpinHapticTrack(from, to)
        return angles.mapNotNull { (deg, speed) -> track.step(deg, speed) }
    }

    @Test fun `a full turn is felt at its two edges, at the landing and at the end of the swing`() {
        val felt = touches(0f, 360f, listOf(40f to 900f, 95f to 1500f, 200f to 1500f, 275f to 600f, 361f to 200f, 372f to 0f, 360f to -60f, 358f to 10f))
        assertEquals(listOf(SpinTouch.Edge(0.5f), SpinTouch.Edge(0.2f), SpinTouch.Seat, SpinTouch.Settle), felt)
    }

    @Test fun `turning to the left feels the same`() {
        val felt = touches(0f, -180f, listOf(-60f to -900f, -100f to -900f, -181f to -200f, -186f to 1f))
        assertEquals(3, felt.size)
        assertTrue(felt[0] is SpinTouch.Edge)
        assertEquals(listOf(SpinTouch.Seat, SpinTouch.Settle), felt.drop(1))
    }

    @Test fun `a pass that does not turn is silent`() {
        assertEquals(emptyList<SpinTouch>(), touches(180f, 180f, listOf(180f to 0f)))
    }
}
