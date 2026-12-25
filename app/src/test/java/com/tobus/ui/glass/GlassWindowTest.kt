package com.tobus.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassWindowTest {
    @Test
    fun `a closed window blurs nothing and an open one all it can`() {
        assertEquals(0, windowBlurRadius(0f))
        assertEquals(60, windowBlurRadius(1f))
        // The spring of the entrance goes past its end
        assertEquals(60, windowBlurRadius(1.2f))
        assertEquals(0, windowBlurRadius(-0.1f))
    }

    @Test
    fun `the blur changes a few times, not at every frame`() {
        val radii = (0..200).map { windowBlurRadius(it / 200f) }.distinct()
        assertEquals(radii.sorted(), radii)
        assertTrue(radii.size <= 7)
    }
}
