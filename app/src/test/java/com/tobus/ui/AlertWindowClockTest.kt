package com.tobus.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.ui.arrivalalerts.AlertWindowClock
import com.tobus.ui.arrivalalerts.turnDegrees
import com.tobus.ui.arrivalalerts.windowTurnedTo
import com.tobus.ui.theme.ToBusTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The station clock that shows, and moves, the time window of an arrival alert. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertWindowClockTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var window by mutableStateOf(TimeWindow(765, 785)) // 12:45 - 13:05

    private fun show() {
        composeRule.setContent {
            ToBusTheme { AlertWindowClock(window = window, onMove = { window = it }, accent = Color.Yellow) }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag("editor_window_clock").performTouchInput(block)
        composeRule.waitForIdle()
    }

    /** From the top of the dial, where turning starts sideways, round by [degrees]. */
    private fun TouchInjectionScope.turn(degrees: Int) {
        val center = Offset(width / 2f, height * 63f / 116f)
        fun at(deg: Float) = center + Offset(cos((deg - 90f) * PI.toFloat() / 180f), sin((deg - 90f) * PI.toFloat() / 180f)) * (width * 0.36f)
        val way = if (degrees < 0) -1 else 1
        down(at(0f))
        for (d in 1..(degrees * way) / 5) moveTo(at(d * 5f * way))
        up()
    }

    @Test
    fun turningTheHandMovesTheWindowAndKeepsItsLength() {
        show()
        touch { turn(105) }
        // The first degrees only tell a turn from a scroll
        assertEquals(20, window.durationMinutes())
        assertEquals(780, window.startMinuteOfDay)
        touch { turn(-105) }
        assertEquals(TimeWindow(765, 785), window)
    }

    /** The editor scrolls up and down under the finger: an alert must not change its hours for that. */
    @Test
    fun scrollingOverItAndTappingItChangeNothing() {
        show()
        touch {
            down(Offset(width * 0.85f, height * 0.3f))
            repeat(12) { moveBy(Offset(1f, height / 12f)) }
            up()
        }
        touch { click(center) }
        assertEquals(TimeWindow(765, 785), window)
    }

    @Test
    fun itNeverLeavesTheDay() {
        window = TimeWindow(1410, 1430)
        show()
        touch { turn(720) }
        assertEquals(TimeWindow(1420, 1440), window)
        window = TimeWindow(10, 40)
        composeRule.waitForIdle()
        touch { turn(-720) }
        assertEquals(TimeWindow(0, 30), window)
    }

    @Test
    fun aWindowOffTheMarksIsNotTouchedUntilTheNextMark() {
        val odd = TimeWindow(767, 787)
        assertSame(odd, windowTurnedTo(odd, 768f))
        assertEquals(TimeWindow(770, 790), windowTurnedTo(odd, 770f))
        assertEquals(TimeWindow(0, 1440), windowTurnedTo(TimeWindow(0, 1440), 300f))
    }

    @Test
    fun theTurnTakesTheShortWayAcrossTheLeftOfTheDial() {
        assertEquals(20f, turnDegrees(Math.toRadians(170.0), Math.toRadians(-170.0)), 0.01f)
        assertEquals(-20f, turnDegrees(Math.toRadians(-170.0), Math.toRadians(170.0)), 0.01f)
    }
}
