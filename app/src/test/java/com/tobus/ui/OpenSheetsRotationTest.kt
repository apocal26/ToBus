package com.tobus.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.tobus.data.model.LineSummary
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.TransitStop
import com.tobus.ui.components.LinePickerSheet
import com.tobus.ui.screens.QuickOneShotAlertRequest
import com.tobus.ui.screens.StopLineTimetableContent
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Turning the phone sent the stop search back to the empty list of lines and tomorrow's timetable back to today's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class OpenSheetsRotationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stop = TransitStop("317", "317", "SANTA RITA", 45.0435, 7.6382, 0)

    @Test
    fun theStopSearchKeepsItsTabAndText() {
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4"), 8)),
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.onNodeWithTag("stop_search_input").performTextInput("santa")

        tester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithTag("stop_search_input").assertTextContains("santa")
    }

    @Test
    fun theTimetableKeepsTheChosenDay() {
        // Without its dialog, which keeps its state in the activity, out of reach of the tester.
        // The day on screen is always the first one loaded
        val loadedDays = mutableListOf<Int>()
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopLineTimetableContent(
                    request = StopLineTimetableRequest(stop, "4"),
                    nowMillis = 1_798_200_000_000L,
                    existingOneShotRule = null,
                    isExistingOneShotLive = false,
                    getFastCachedTimetable = { null },
                    loadDayTimetable = { loadedDays += it; StopLineDayTimetable("317", "4", it, 20261225 + it, 6 + it, 25 + it, 11, emptyList()) },
                    onOpenQuickAlertForDeparture = {},
                    onClosePanel = {},
                )
            }
        }
        composeRule.onNodeWithTag("timetable_day_1").performClick()
        composeRule.waitForIdle()
        loadedDays.clear()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(1, loadedDays.first())
    }

    /** What opens the two sheets; the arrivals seen before are not kept, they could be old. */
    @Test
    fun theOpenTimetableAndQuickAlertAreKept() {
        val timetable = StopLineTimetableRequest(stop, "4", "Falchera")
        val alert = QuickOneShotAlertRequest(stop, "4", null, emptyList(), 1_798_200_600L, "13:10")
        var seen: List<Any?> = emptyList()
        var opened = false
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            val first = rememberSaveable(stateSaver = TimetableRequestSaver) { mutableStateOf(null) }
            val second = rememberSaveable(stateSaver = QuickAlertRequestSaver) { mutableStateOf(null) }
            LaunchedEffect(Unit) {
                if (!opened) {
                    opened = true
                    first.value = timetable
                    second.value = alert
                }
            }
            seen = listOf(first.value, second.value)
        }
        composeRule.waitForIdle()

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()

        assertEquals(listOf(timetable, alert), seen)
    }
}
