package com.tobus.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The alert rows showed "Fermata 39 - PORTA NUOVA" next to "#39": number twice, name in capitals and cut. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class AlertStopNamesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stops = listOf(
        TransitStop("437", "39", "Fermata 39 - PORTA NUOVA", 45.062, 7.678, 0, 1),
        TransitStop("438", "40", "Fermata 40 - CARLO FELICE", 45.065, 7.68, 0, 2),
    )
    private val saved = StopArrivalAlertRule(
        id = "rule_1", lineCode = "4", stopId = "437", stopCode = "39", stopName = "Fermata 39 - PORTA NUOVA",
        directionId = 0, terminusName = "Falchera", lat = 45.062, lon = 7.678,
    )

    @Test
    fun rowsShowTheNameOnceAndTheNumberOnce() {
        composeRule.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = listOf(saved),
                    activeLiveRuleIds = emptySet(),
                    allLines = listOf(LineSummary("4", setOf("4"), 6)),
                    favoriteLines = listOf("4"),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = {
                        val path = listOf(GeoPoint(45.062, 7.678), GeoPoint(45.065, 7.68))
                        listOf(RoutePattern("p", "Falchera", 0, listOf(path), stops))
                    },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Porta Nuova").assertIsDisplayed()

        composeRule.onNodeWithTag("arrival_rule_edit_rule_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_chosen_stop").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_stop_row_40").performScrollTo().assertTextContains("Carlo Felice")
        composeRule.onNodeWithTag("editor_stop_row_40").assertTextContains("#40")
        composeRule.onAllNodesWithText("Fermata 39", substring = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }

    /** A name made only of its number has nothing else to show, so it stays. */
    @Test
    fun aNameIsNeverLeftEmpty() {
        assertEquals("Fermata 39", stopNameLabel("Fermata 39"))
        assertEquals("Fermata 39 -", stopNameLabel("Fermata 39 -"))
        assertEquals("Metro Fermi", stopNameLabel("METRO FERMI"))
        assertEquals("Caio Mario Cap", stopNameLabel("Fermata 1083 - CAIO MARIO CAP"))
    }
}
