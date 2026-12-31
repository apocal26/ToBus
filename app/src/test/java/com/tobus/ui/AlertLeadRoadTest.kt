package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.ui.illustration.AlertLeadRoad
import com.tobus.ui.illustration.LeadRoadLayout
import com.tobus.ui.illustration.leadRoadPull
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The miniature in the alert editor that is dragged to choose how early the alert comes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertLeadRoadTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val options = listOf(5, 8, 10, 15)
    private var minutes by mutableIntStateOf(10)
    private var line by mutableStateOf("9")
    private val chosen = mutableListOf<Int>()

    private fun show() {
        composeRule.setContent {
            ToBusTheme {
                Box(Modifier.width(328.dp)) {
                    AlertLeadRoad(
                        options = options,
                        selected = minutes,
                        onSelect = { minutes = it; chosen += it },
                        lineCode = line,
                        isTram = line == "9",
                        accent = Color.Yellow,
                    )
                }
            }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag("editor_lead_road").performTouchInput(block)
        composeRule.waitForIdle()
    }

    private fun TouchInjectionScope.dragBy(stops: Float, steps: Int = 12) {
        val step = LeadRoadLayout(width.toFloat(), options.size, this).step
        down(center)
        moveBy(Offset(if (stops < 0) -viewConfiguration.touchSlop else viewConfiguration.touchSlop, 0f))
        repeat(steps) { moveBy(Offset(stops * step / steps, 0f)) }
        up()
    }

    @Test
    fun draggingTheVehicleChoosesEachTimeItPasses() {
        show()
        touch { dragBy(-2f) }
        assertEquals(listOf(8, 5), chosen)
        touch { dragBy(1f) }
        assertEquals(8, minutes)
    }

    /** Pulled far past both ends it springs back, and the next drag starts from the end and not from the finger. */
    @Test
    fun pullingPastTheEndsStaysOnTheLastChoice() {
        show()
        touch { dragBy(-9f) }
        assertEquals(5, minutes)
        touch { dragBy(1f) }
        assertEquals(8, minutes)
        touch { dragBy(9f) }
        assertEquals(15, minutes)
    }

    @Test
    fun tappingTheRoadSendsTheVehicleThereAndTappingItAgainChangesNothing() {
        show()
        touch { click(Offset(LeadRoadLayout(width.toFloat(), 4, this).centerX(3), centerY)) }
        touch { click(Offset(LeadRoadLayout(width.toFloat(), 4, this).centerX(3), centerY)) }
        assertEquals(listOf(15), chosen)
    }

    /** No line yet, and a name wider than the plate of the vehicle. */
    @Test
    fun drawsWithoutALineAndWithALongName() {
        show()
        for (code in listOf("", "ST1", "35")) {
            line = code
            touch { dragBy(-1f) }
            touch { dragBy(1f) }
            assertEquals(10, minutes)
        }
    }

    @Test
    fun theRubberBandNeverBreaks() {
        assertEquals(0f, leadRoadPull(0f), 0f)
        assertTrue(leadRoadPull(0.5f) > leadRoadPull(0.2f))
        assertTrue(leadRoadPull(50f) <= 1f)
        assertEquals(-leadRoadPull(0.7f), leadRoadPull(-0.7f), 0f)
    }
}
