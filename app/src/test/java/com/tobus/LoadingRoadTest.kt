package com.tobus

import com.tobus.ui.screens.loadingRoadCreep
import com.tobus.ui.screens.loadingRoadTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingRoadTest {
    @Test
    fun `arrives only when everything is loaded`() {
        assertEquals(1f, loadingRoadTarget(3, 3), 0f)
        for (ready in 0..2) assertTrue(loadingRoadCreep(ready, 3) < 1f)
    }

    @Test
    fun `waiting never takes it as far as the next step`() {
        for (ready in 0..2) {
            assertTrue(loadingRoadTarget(ready, 3) < loadingRoadCreep(ready, 3))
            assertTrue(loadingRoadCreep(ready, 3) < loadingRoadTarget(ready + 1, 3))
        }
    }
}
