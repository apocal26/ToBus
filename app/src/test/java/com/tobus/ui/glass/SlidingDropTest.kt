package com.tobus.ui.glass

import com.tobus.ui.foundation.LocalToBusReducedMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The drop of the selectors can be taken and dragged, and a tap still does what it did. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SlidingDropTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var chosen by mutableIntStateOf(0)
    private val choices = mutableListOf<Int>()
    private var scrolled = 0

    private fun show(style: AppVisualStyle = AppVisualStyle.LIQUID_GLASS, still: Boolean = false) = composeRule.setContent {
        CompositionLocalProvider(LocalToBusReducedMotion provides still) {
            ToBusTheme(visualStyle = style) {
                val scroll = rememberScrollState()
                scrolled = scroll.value
                Column(Modifier.width(320.dp).height(200.dp).verticalScroll(scroll)) {
                    SlidingGlassSegmentedControl(
                        items = listOf("A", "B", "C", "D"),
                        selectedIndex = chosen,
                        labelProvider = { it },
                        onSelect = { index, _ -> choices += index; chosen = index },
                        modifier = Modifier.testTag("track"),
                    )
                    Spacer(Modifier.height(900.dp))
                }
            }
        }
    }

    private fun drag(from: Float, to: Float) = composeRule.onNodeWithTag("track").performTouchInput {
        down(Offset(width * from, height / 2f))
        for (i in 1..12) moveTo(Offset(width * (from + (to - from) * i / 12f), height / 2f), 40)
        // Still before lifting: no flick
        repeat(4) { moveBy(Offset(0f, 0f), 60) }
        up()
    }

    @Test
    fun `a tap still chooses once`() {
        show()
        composeRule.onNodeWithTag("segment_2").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(2), choices)
        composeRule.onNodeWithTag("segment_2").assertIsSelected()
    }

    @Test
    fun `the drop is chosen once, where it is let go`() {
        show()
        drag(from = 0.12f, to = 0.68f)
        composeRule.waitForIdle()
        assertEquals(listOf(2), choices)
        composeRule.onNodeWithTag("segment_2").assertIsSelected()
    }

    @Test
    fun `it works in Material Expressive and without animations too`() {
        show(AppVisualStyle.MATERIAL_EXPRESSIVE, still = true)
        drag(from = 0.12f, to = 0.40f)
        composeRule.waitForIdle()
        assertEquals(listOf(1), choices)
    }

    @Test
    fun `pulled past the end and brought back it chooses nothing new`() {
        show()
        drag(from = 0.5f, to = 0.02f)
        composeRule.waitForIdle()
        assertEquals(emptyList<Int>(), choices)
    }

    @Test
    fun `scrolling the page from a selector chooses nothing`() {
        show()
        composeRule.onNodeWithTag("track").performTouchInput {
            down(Offset(width * 0.6f, height * 0.9f))
            for (i in 1..10) moveBy(Offset(0f, -12f), 20)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<Int>(), choices)
        assertTrue("$scrolled", scrolled > 0)
    }

    private fun switches(style: AppVisualStyle, isAccepted: Boolean) {
        composeRule.setContent {
            ToBusTheme(visualStyle = style) {
                LiquidGlassSwitch(
                    checked = chosen == 1,
                    onCheckedChange = { choices += if (it) 1 else 0; if (isAccepted) chosen = choices.last() },
                    modifier = Modifier.testTag("switch"),
                )
            }
        }
        composeRule.onNodeWithTag("switch").performTouchInput {
            down(Offset(width * 0.3f, height / 2f))
            for (i in 1..10) moveTo(Offset(width * (0.3f + 0.06f * i), height / 2f), 20)
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    fun `a switch can be dragged across and still tapped`() {
        switches(AppVisualStyle.LIQUID_GLASS, isAccepted = true)
        assertEquals(listOf(1), choices)
        composeRule.onNodeWithTag("switch").assertIsOn()
        composeRule.onNodeWithTag("switch").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1, 0), choices)
    }

    @Test
    fun `a switch whose change is refused stays off`() {
        switches(AppVisualStyle.MATERIAL_EXPRESSIVE, isAccepted = false)
        assertEquals(listOf(1), choices)
        composeRule.onNodeWithTag("switch").assertIsOff()
    }

    @Test
    fun `the drop never leaves the track and is squeezed at its ends`() {
        val atRest = dropSpan(3f, 3f, 4)
        assertEquals(3f, atRest.start, 0f)
        assertEquals(4f, atRest.endInclusive, 0f)
        for (raw in listOf(-9f, -0.4f, 3.4f, 40f)) {
            val at = tamedDropPosition(raw, 4)
            val span = dropSpan(at, at, 4)
            assertTrue("$raw: $span", span.start >= 0f && span.endInclusive <= 4f)
            assertTrue("$raw: $span", span.endInclusive - span.start in 0.69f..0.95f)
        }
        // On the way it is longer than one option
        assertEquals(1.7f, dropSpan(2f, 1.3f, 4).let { it.endInclusive - it.start }, 0.001f)
    }

    @Test
    fun `a flick reaches the next option, never two`() {
        assertEquals(0, dropLanding(0.2f, speed = 0f, count = 4))
        assertEquals(1, dropLanding(0.2f, speed = 8f, count = 4))
        assertEquals(1, dropLanding(0.2f, speed = 80f, count = 4))
        assertEquals(0, dropLanding(0.1f, speed = -30f, count = 4))
        assertEquals(3, dropLanding(3.2f, speed = 30f, count = 4))
    }
}
