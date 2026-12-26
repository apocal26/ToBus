package com.tobus.ui.glass

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** In Material 3 Expressive no glass is rendered, so GPU monitoring must not run or downgrade glass_quality. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GlassQualityWatchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun isGlassLoadThreadAlive(): Boolean =
        Thread.getAllStackTraces().keys.any { it.name == "glass-load" && it.isAlive }

    @Test
    fun `gpu watcher does not start while glass style is inactive`() {
        var glassActive by mutableStateOf(false)
        composeRule.setContent {
            rememberGlassQuality(isLowRam = false, isGlassActive = glassActive)
        }
        composeRule.waitForIdle()
        assertFalse(
            "glass-load GPU watcher must not run when Material Expressive is active",
            isGlassLoadThreadAlive(),
        )

        glassActive = true
        composeRule.waitForIdle()
        assertTrue(
            "glass-load GPU watcher should start once Liquid Glass becomes active",
            isGlassLoadThreadAlive(),
        )
    }
}
