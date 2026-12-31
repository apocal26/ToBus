package com.tobus.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.tobus.core.AppLocale
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.QuickOneShotAlertDialog
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The last run of tomorrow's timetable (38 at 00:44) leaves the day after tomorrow: the alert said "Tomorrow 00:31",
 * which is one night too early.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AlertDayNameTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val now = 1_798_173_000_000L // Friday 25/12/2026 05:30 in Turin
    private val hour = 3_600_000L
    private val sunday0031 = now + 43 * hour + 60_000L

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun savedAlertNamesItsRealDay() {
        fun summary(start: Long) = ArrivalScheduleCalculator.formatOneShotSummary(start, start + 45 * 60_000L, now)
        assertEquals("Una volta · Oggi 07:30 – 08:15", summary(now + 2 * hour))
        assertEquals("Una volta · Domani 00:31 – 01:16", summary(sunday0031 - 24 * hour))
        assertEquals("Una volta · Dom 27 00:31 – 01:16", summary(sunday0031))
    }

    @Test
    fun dialogDoesNotCallTomorrowTheDayAfter() {
        composeRule.setContent {
            ToBusTheme {
                QuickOneShotAlertDialog(
                    stop = TransitStop("1142", "1142", "Morandi", 45.01, 7.62, directionId = 0),
                    lineCode = "38",
                    headsign = "Millefonti",
                    lineArrivals = emptyList(),
                    existingOneShotRule = null,
                    isLiveActive = false,
                    nowMillis = now,
                    preselectedArrivalEpochSeconds = (sunday0031 + 13 * 60_000L) / 1000L,
                    preselectedArrivalClockLabel = "00:44",
                    onStartOneShot = { _, _, _, _ -> },
                    onCancelExisting = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onAllNodesWithText("dalle 00:31 (Dom 27)", substring = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("Domani", substring = true).assertCountEquals(0)
    }
}
