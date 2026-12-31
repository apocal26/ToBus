package com.tobus

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.QuickOneShotAlertDialog
import com.tobus.ui.theme.ToBusTheme
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * GTT times are Turin times. With the phone set to New York the stop board already showed 19:41, but the alert for
 * that same bus showed 13:xx and a weekly 18:00-19:00 alert would have run at midnight in Turin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "it-w412dp-h915dp-xxhdpi")
class PhoneInAnotherTimeZoneTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val phoneZone = TimeZone.getDefault()
    private val nowMillis = 1_798_126_860_000L // Thursday 24/12/2026, 16:41 in Turin, 10:41 in New York

    @Before
    fun phoneInNewYork() = TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))

    @After
    fun restoreZone() = TimeZone.setDefault(phoneZone)

    @Test
    fun weeklyWindowFollowsTurinTime() {
        val rule = StopArrivalAlertRule(
            id = "r4", lineCode = "4", stopId = "1", stopCode = "1", stopName = "Porta Nuova",
            directionId = 0, lat = 45.06, lon = 7.67,
            daysOfWeek = setOf(4), defaultWindow = TimeWindow(16 * 60, 17 * 60),
        )
        assertNotNull(ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis))
        assertNull(ArrivalScheduleCalculator.findActiveWindow(rule, nowMillis + 6 * 3_600_000L))
    }

    @Test
    fun pickedStartTimeIsATurinTime() {
        val start = ArrivalScheduleCalculator.computeOneShotStartEpochMillis(18 * 60, nowMillis)
        assertEquals(79L, (start - nowMillis) / 60_000L)
    }

    @Test
    fun quickAlertShowsTheSameClockAsTheStopBoard() {
        composeRule.setContent {
            ToBusTheme {
                QuickOneShotAlertDialog(
                    stop = TransitStop("1", "1", "Porta Nuova", 45.06, 7.67, directionId = 0),
                    lineCode = "4",
                    headsign = "Falchera",
                    lineArrivals = emptyList(),
                    existingOneShotRule = null,
                    isLiveActive = false,
                    nowMillis = nowMillis,
                    preselectedArrivalEpochSeconds = nowMillis / 1000L + 3 * 3600L,
                    onStartOneShot = { _, _, _, _ -> },
                    onCancelExisting = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("19:", substring = true).onFirst().assertExists()
        composeRule.onAllNodesWithText("13:", substring = true).assertCountEquals(0)
    }

    @Test
    fun noticeEndDateIsTheTurinDate() {
        val endOfNotice = 1_798_326_300L // 27/12/2026 00:05 in Turin, still 26/12 in New York
        val notice = ServiceAlertInfo(
            id = "a", headerText = "Linea 4 deviata", descriptionText = "", affectedLines = setOf("4"),
            activePeriods = listOf(AlertTimeRange(nowMillis / 1000L - 3600L, endOfNotice)),
        )
        assertEquals("Attivo · fino al 27/12", notice.validityLabel(nowMillis / 1000L))
    }
}
