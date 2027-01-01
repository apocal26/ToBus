package com.tobus.ui.glass

import com.tobus.ui.foundation.LocalToBusReducedMotion
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The glass moves with the finger, but must never get in its way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiquidTouchTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var seen: Rect
    private var taps = 0

    private fun showButton(isReducedMotion: Boolean = false) = composeRule.setContent {
        CompositionLocalProvider(LocalToBusReducedMotion provides isReducedMotion) {
            ToBusTheme {
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .size(48.dp)
                        .testTag("button")
                        .glassInteractive(source) { taps++ }
                        .onGloballyPositioned { seen = it.boundsInRoot() }
                        .liquidGlassSpecularPress(source),
                )
            }
        }
    }

    @Test
    fun `a held button leans towards the finger, comes back, and still counts one tap`() {
        showButton()
        composeRule.mainClock.autoAdvance = false
        val rest = seen.center.x
        composeRule.onNodeWithTag("button").performTouchInput {
            down(center)
            moveTo(Offset(width * 0.95f, height / 2f))
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        assertTrue("it did not lean: $rest -> ${seen.center.x}", seen.center.x > rest + 0.5f)
        composeRule.onNodeWithTag("button").performTouchInput { up() }
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
        assertEquals(rest, seen.center.x, 0.2f)
        assertEquals(1, taps)
    }

    @Test
    fun `with reduced motion the button stays still and works`() {
        showButton(isReducedMotion = true)
        val rest = seen
        composeRule.onNodeWithTag("button").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(300)
        assertEquals(rest, seen)
        composeRule.onNodeWithTag("button").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(1, taps)
    }

    @Test
    fun `a list still scrolls when the finger starts on a glass control`() {
        var scrolled = 0
        composeRule.setContent {
            ToBusTheme {
                val scroll = rememberScrollState()
                scrolled = scroll.value
                Column(Modifier.size(200.dp).testTag("list").verticalScroll(scroll)) {
                    repeat(10) {
                        val source = remember { MutableInteractionSource() }
                        Box(Modifier.fillMaxWidth().height(60.dp).glassInteractive(source) { taps++ }.liquidGlassSpecularPress(source))
                    }
                }
            }
        }
        composeRule.onNodeWithTag("list").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -12f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue("it did not scroll", scrolled > 0)
        assertEquals(0, taps)
    }

    @Test
    fun `however far the finger goes a big card barely moves and nothing tears`() {
        val card = Size(1080f, 600f)
        val far = tamedPull(Offset(50_000f, -50_000f), card)
        assertTrue(far.x < 1f && far.y > -1f)
        val moved = liquidPull(card, density = 2.6f, press = 1f, hover = 0f, pull = far)
        assertTrue(moved.scaleX in 0.94f..1.04f && moved.scaleY in 0.94f..1.04f)
        assertTrue(moved.shiftX < 8f * 2.6f)
        assertEquals(LiquidPull(0f, 0f, 1f, 1f), liquidPull(card, 2.6f, 0f, 0f, Offset.Zero))
    }
}
