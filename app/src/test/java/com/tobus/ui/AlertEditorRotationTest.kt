package com.tobus.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.tobus.core.AppLocale
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Turning the phone while an alert is being written closed the editor and lost everything. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AlertEditorRotationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stops = listOf(
        TransitStop("1", "1001", "Porta Nuova", 45.062, 7.678, 0, 1),
        TransitStop("2", "1002", "Vittorio Emanuele", 45.065, 7.68, 0, 2),
    )
    private val saturday = TimeWindow(600, 640)
    private val saved = StopArrivalAlertRule(
        id = "rule_1", lineCode = "4", stopId = "1", stopCode = "1001", stopName = "Porta Nuova", directionId = 0,
        terminusName = "Falchera", lat = 45.062, lon = 7.678, daysOfWeek = setOf(1, 6), usePerDayWindows = true,
        perDayWindows = mapOf(1 to TimeWindow(480, 500), 6 to saturday), leadMinutes = 15, notifyAllBusesInWindow = true,
    )
    private var result: StopArrivalAlertRule? = null

    private fun show(): StateRestorationTester {
        val tester = StateRestorationTester(composeRule)
        tester.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = listOf(saved),
                    activeLiveRuleIds = emptySet(),
                    allLines = listOf(LineSummary("4", setOf("4"), 6), LineSummary("9", setOf("9"), 3)),
                    favoriteLines = listOf("4", "9"),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = {
                        val path = listOf(GeoPoint(45.062, 7.678), GeoPoint(45.065, 7.68))
                        listOf(RoutePattern("p", "Falchera", 0, listOf(path), stops))
                    },
                    onSaveRule = { result = it },
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        return tester
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun anAlertBeingChangedSurvives() {
        val tester = show()
        tap("arrival_rule_edit_rule_1")
        tap("editor_chosen_stop")
        composeRule.onNodeWithTag("editor_stop_search").performScrollTo().performTextInput("vitt")
        tap("editor_stop_row_1002")

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        tap("editor_save_rule_button")

        val expected = saved.copy(stopId = "2", stopCode = "1002", stopName = "Vittorio Emanuele", lat = 45.065, lon = 7.68)
        assertEquals(expected, result?.copy(terminusName = saved.terminusName))
    }

    /** The stop of the old line must not come back: it would be saved with the new one. */
    @Test
    fun aStopNotChosenYetStaysNotChosen() {
        val tester = show()
        tap("arrival_rule_edit_rule_1")
        tap("editor_line_selector")
        tap("editor_line_chip_9")

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        tap("editor_save_rule_button")

        assertEquals(null, result)
    }

    @Test
    fun aNewAlertSurvives() {
        val tester = show()
        tap("arrival_alerts_add_button")
        tap("editor_line_chip_4")
        composeRule.onNodeWithTag("editor_stop_row_1001").performScrollTo()
        tap("editor_stop_row_1001")

        tester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        tap("editor_save_rule_button")

        assertEquals("4" to "1001", result?.let { it.lineCode to it.stopCode })
    }

    /** "Save" stays in sight at the bottom: the message must name what is missing and bring it back on the screen. */
    @Test
    fun savingWithoutAStopGoesBackToIt() {
        AppLocale.setTestLocaleOverride(true)
        try {
            show()
            tap("arrival_alerts_add_button")
            tap("editor_save_rule_button")
            composeRule.onNodeWithTag("editor_validation_error").assertTextEquals("Seleziona prima una linea e una fermata.")

            tap("editor_line_chip_4")
            composeRule.onNodeWithText("Tutti i tram nella fascia oraria").performScrollTo()
            composeRule.onNodeWithTag("editor_line_selector").assertIsNotDisplayed()
            tap("editor_save_rule_button")

            composeRule.onNodeWithTag("editor_validation_error").assertTextEquals("Scegli anche la fermata da seguire.")
            composeRule.onNodeWithTag("editor_line_selector").assertIsDisplayed()
            assertEquals(null, result)
        } finally {
            AppLocale.setTestLocaleOverride(null)
        }
    }

    /** Without a limit the seven days became circles as large as the title, the shortcuts and the hours together. */
    @Test
    @Config(qualifiers = "w1680dp-h1050dp-xhdpi")
    fun onATabletThePageKeepsAReadableWidth() {
        show()
        fun size(tag: String) = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        val back = size("arrival_alerts_back_button")
        val add = size("arrival_alerts_add_button")
        assertTrue("list from ${back.left} to ${add.right}", add.right - back.left <= 640.dp)
        assertEquals("in the middle", 840f, ((back.left + add.right) / 2).value, 1f)

        tap("arrival_alerts_add_button")
        assertTrue("save button ${size("editor_save_rule_button").width}", size("editor_save_rule_button").width <= 640.dp)
        for (day in 1..7) assertTrue("day ${size("editor_day_$day").height}", size("editor_day_$day").height <= 48.dp)
    }
}
