package com.tobus.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.timetable.StopLineTimetableContent
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With the phone on its side the header took half of the window and one row of times was left (seen on 25/12, line 38). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class TimetableLandscapeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun show() {
        val now = 1_798_200_000L
        val runs = List(8) { ScheduledStopDeparture(now + it * 3600L, 13 + it, 0) }
        composeRule.setContent {
            ToBusTheme {
                StopLineTimetableContent(
                    request = StopLineTimetableRequest(TransitStop("1142", "1142", "Morandi", 45.02, 7.63, 0), "38"),
                    nowMillis = now * 1000,
                    existingOneShotRule = null,
                    isExistingOneShotLive = false,
                    getFastCachedTimetable = { StopLineDayTimetable("1142", "38", it, 20261225 + it, 6 + it, 25 + it, 11, runs) },
                    loadDayTimetable = { StopLineDayTimetable("1142", "38", it, 20261225 + it, 6 + it, 25 + it, 11, runs) },
                    onOpenQuickAlertForDeparture = {},
                    onClosePanel = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun topOf(tag: String) = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot().top

    @Test
    fun theHeaderLeavesRoomForTheTimes() {
        show()
        val firstTime = topOf("timetable_time_13:00")
        assertTrue("times start at $firstTime", firstTime < 150.dp)
        // Still said, whatever the space: these are not live times
        composeRule.onNodeWithTag("timetable_theoretical_notice").assertIsDisplayed()
        composeRule.onNodeWithTag("timetable_day_1").assertIsDisplayed()
    }

    /** A small phone held upright and a split screen keep the switcher below the header. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun aSmallPhoneIsUnchanged() {
        show()
        assertTrue(topOf("timetable_day_1") > topOf("timetable_theoretical_notice"))
    }

    @Test
    @Config(qualifiers = "w411dp-h400dp-xhdpi")
    fun aSplitScreenIsUnchanged() {
        show()
        assertTrue(topOf("timetable_day_1") > topOf("timetable_theoretical_notice"))
    }
}
