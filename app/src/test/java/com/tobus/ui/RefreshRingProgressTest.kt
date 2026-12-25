package com.tobus.ui

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import com.tobus.ui.screens.rememberRefreshRingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The ring around "refresh" moves all the time the map is open: every value it takes is a redraw of the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RefreshRingProgressTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var target by mutableStateOf(0.20f)
    private var smooth by mutableStateOf(true)
    private val seen = mutableListOf<Float>()
    private lateinit var ring: State<Float>

    private fun show() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ring = rememberRefreshRingProgress(target, smooth)
        }
        watch(100)
    }

    /** Lets [millis] pass and keeps the values that would have been drawn, frame by frame. */
    private fun watch(millis: Int) {
        seen.clear()
        var last = ring.value
        repeat(millis / 16) {
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.runOnUiThread { if (ring.value != last) seen += ring.value.also { last = it } }
        }
    }

    /** One second of a 15 second countdown. It was one redraw for each frame of the screen, 60 or 120. */
    @Test
    fun aSecondOfCountdownTakesFewRedrawsAndArrives() {
        show()
        target = 0.20f + 1f / 15f
        watch(1_100)
        assertTrue("redraws ${seen.size}", seen.size in 10..20)
        assertEquals(seen.sorted(), seen)
        assertEquals(target, seen.last(), 0f)
        assertTrue("jump", seen.zipWithNext { a, b -> b - a }.max() < 0.006f)
        watch(3_000)
        assertEquals("nothing to draw when it stands still", emptyList<Float>(), seen)
    }

    @Test
    fun aNewCountdownAndReducedMotionJump() {
        show()
        target = 0f
        watch(200)
        assertEquals(listOf(0f), seen)
        smooth = false
        target = 0.4f
        watch(200)
        assertEquals(listOf(0.4f), seen)
    }
}
