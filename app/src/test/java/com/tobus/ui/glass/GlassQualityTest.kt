package com.tobus.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Real glass is for the phones that can afford it; the others keep the light one. */
class GlassQualityTest {
    @Test
    fun `old, small and power saving phones keep the drawn glass`() {
        assertEquals(GlassQuality.DRAWN, bestGlassQuality(sdk = 24, isLowRam = false, isPowerSaving = false))
        assertEquals(GlassQuality.DRAWN, bestGlassQuality(sdk = 30, isLowRam = false, isPowerSaving = false))
        assertEquals(GlassQuality.BLUR, bestGlassQuality(sdk = 31, isLowRam = false, isPowerSaving = false))
        assertEquals(GlassQuality.BLUR, bestGlassQuality(sdk = 32, isLowRam = false, isPowerSaving = false))
        assertEquals(GlassQuality.LENS, bestGlassQuality(sdk = 33, isLowRam = false, isPowerSaving = false))
        assertEquals(GlassQuality.DRAWN, bestGlassQuality(sdk = 36, isLowRam = true, isPowerSaving = false))
        assertEquals(GlassQuality.DRAWN, bestGlassQuality(sdk = 36, isLowRam = false, isPowerSaving = true))
    }

    private val budget = 16_600_000L
    private fun GlassLoadMeter.feed(frames: Int, gpuMs: (Int) -> Long) =
        (0 until frames).any { isTooHeavy(gpuMs(it) * 1_000_000L, budget) }

    @Test
    fun `a GPU often late is told, a few slow frames are not`() {
        assertTrue(GlassLoadMeter().feed(300) { 24 })
        assertTrue(GlassLoadMeter().feed(300) { if (it % 4 == 0) 24 else 5 })
        assertFalse(GlassLoadMeter().feed(900) { if (it % 10 == 0) 60 else 5 })
    }

    /** Measured on the emulator on 25/12/2026: 14 ms a frame with the old glass too, because an idle GPU slows its clock down. */
    @Test
    fun `a GPU that takes its time but makes it keeps the real glass`() {
        assertFalse(GlassLoadMeter().feed(900) { if (it % 10 == 0) 18 else 14 })
    }

    @Test
    fun `a slow start or one bad moment does not take the glass away`() {
        assertFalse(GlassLoadMeter().feed(900) { if (it < 120) 200 else 10 })
        assertFalse(GlassLoadMeter().feed(900) { if (it in 300..380) 40 else 10 })
    }

    @Test
    fun `a phone that does not measure its GPU is not punished`() {
        assertFalse(GlassLoadMeter().feed(900) { 0 })
        assertFalse(GlassLoadMeter().feed(900) { -1 })
    }
}
