package com.tobus.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.ui.theme.ToBusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The chosen option was told apart by colour alone: TalkBack read "Lines, Stops" without saying which one was on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class SelectedStateAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun assertChosen(chosen: String, other: String) {
        composeRule.onNodeWithTag(chosen).assertIsSelected()
        composeRule.onNodeWithTag(other).assertIsNotSelected()
    }

    /** In a long list the others say nothing, instead of "not selected" a hundred times. */
    private fun assertOnlyChosenSpeaks(chosen: String, other: String) {
        composeRule.onNodeWithTag(chosen).assertIsSelected()
        composeRule.onNodeWithTag(other).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun linePicker() {
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4"), 8), LineSummary("9", setOf("9"), 3)),
                    favoriteLines = listOf("4", "9"),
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
        assertChosen("picker_tab_lines", "picker_tab_stops")
        assertOnlyChosenSpeaks("line_tile_4", "line_tile_9")

        tap("picker_tab_stops")
        assertChosen("picker_tab_stops", "picker_tab_lines")
        assertChosen("stop_filter_all", "stop_filter_favorite_lines")
    }

    @Test
    fun alertEditor() {
        val stops = listOf(
            TransitStop("1", "1001", "Porta Nuova", 45.062, 7.678, 0, 1),
            TransitStop("2", "1002", "Vittorio Emanuele", 45.065, 7.68, 0, 2),
        )
        val path = listOf(listOf(GeoPoint(45.062, 7.678), GeoPoint(45.065, 7.68)))
        composeRule.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = emptyList(),
                    activeLiveRuleIds = emptySet(),
                    allLines = listOf(LineSummary("4", setOf("4"), 6)),
                    favoriteLines = listOf("4"),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = {
                        listOf(
                            RoutePattern("a", "Falchera", 0, path, stops),
                            RoutePattern("b", "Drosso", 1, path, stops.map { it.copy(directionId = 1) }),
                        )
                    },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        tap("create_first_arrival_alert_button")
        tap("editor_line_chip_4")
        assertChosen("editor_direction_0", "editor_direction_1")
        tap("editor_stop_row_1002")
        composeRule.onNodeWithTag("editor_chosen_stop").performScrollTo()
        tap("editor_chosen_stop")
        assertOnlyChosenSpeaks("editor_stop_row_1002", "editor_stop_row_1001")
        composeRule.onNodeWithTag("editor_lead_15").performScrollTo()
        tap("editor_lead_15")
        assertChosen("editor_lead_15", "editor_lead_10")
    }
}
