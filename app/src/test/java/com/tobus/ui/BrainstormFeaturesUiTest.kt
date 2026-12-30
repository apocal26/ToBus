package com.tobus.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.tobus.AppDestination
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.LineSummary
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TerminusDepartureInfo
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.model.WidgetStopConfig
import com.tobus.ui.components.LinePickerSheet
import com.tobus.ui.components.WidgetStopConfigurator
import com.tobus.ui.screens.CompactDynamicIslandDockAndInspector
import com.tobus.ui.screens.LineFleetSummary
import com.tobus.ui.screens.MapFleetSnapshot
import com.tobus.ui.screens.MapScreenTopBar
import com.tobus.ui.screens.SelectedBusInspectorCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class BrainstormFeaturesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    // -------------------------------------------------------------------------
    // Idea 1.1: Horizontal swipe on top pill switches favorite lines cleanly
    // -------------------------------------------------------------------------

    @Test
    fun mapScreenTopBar_horizontalSwipeCyclesFavoriteLinesWithoutOpeningPicker() {
        val selectedLines = mutableListOf<String>()
        var pickerOpenedCount = 0

        val state = ToBusUiState(
            settings = com.tobus.data.model.UserWidgetSettings(selectedLine = "12"),
            favoriteLines = listOf("12", "55", "5B"),
        )

        val pollFlow = MutableStateFlow(0.2f)
        composeRule.setContent {
            ToBusTheme {
                MapScreenTopBar(
                    uiState = state,
                    pollProgressFlow = pollFlow,
                    isForegroundActive = true,
                    isLightBasemap = false,
                    isWideScreen = true,
                    activeReliableCount = 3,
                    depotCount = 0,
                    offRouteCount = 0,
                    staleOrStuckCount = 0,
                    directionTermini = emptyMap(),
                    focusedDirectionFilter = null,
                    onCycleDirectionFilter = {},
                    onOpenLinePicker = { pickerOpenedCount += 1 },
                    onSelectLine = { selectedLines += it },
                    onOpenAlertsDialog = {},
                    onUserLocationTap = {},
                    onRefresh = {},
                    onOpenFavoriteStop = {},
                )
            }
        }

        // Discrete pager dots are shown inside the clickable pill when >= 2 favorite lines exist
        composeRule.onNodeWithTag("favorite_lines_swipe_dots", useUnmergedTree = true).assertIsDisplayed()

        // Swipe left -> next favorite ("55") without triggering picker
        composeRule.onNodeWithTag("open_line_picker_pill").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf("55"), selectedLines)
        assertEquals(0, pickerOpenedCount)

        // Swipe right -> previous favorite ("5B") without triggering picker
        composeRule.onNodeWithTag("open_line_picker_pill").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(listOf("55", "5B"), selectedLines)
        assertEquals(0, pickerOpenedCount)

        // Normal click still opens the Line Picker
        composeRule.onNodeWithTag("open_line_picker_pill").performClick()
        composeRule.waitForIdle()
        assertEquals(1, pickerOpenedCount)
    }

    @Test
    fun compactBottomDock_horizontalSwipeCyclesFavoritesWithoutOpeningPickerOrSettings() {
        val selectedLines = mutableListOf<String>()
        var pickerOpenedCount = 0
        var stopSearchOpenedCount = 0
        var settingsOpenedCount = 0

        val state = ToBusUiState(
            settings = com.tobus.data.model.UserWidgetSettings(selectedLine = "12"),
            favoriteLines = listOf("12", "55", "5B"),
        )

        composeRule.setContent {
            ToBusTheme {
                CompactDynamicIslandDockAndInspector(
                    uiState = state,
                    fleetSnapshot = MapFleetSnapshot(summary = LineFleetSummary(activeReliableCount = 3)),
                    isMapTabActive = true,
                    isLightBasemap = false,
                    isFollowingSelectedBus = false,
                    showSourceCount = false,
                    maxAvailableHeight = 800.dp,
                    onSelectDestination = { if (it == AppDestination.WIDGET) settingsOpenedCount++ },
                    onOpenLinePicker = { pickerOpenedCount++ },
                    onOpenStopSearch = { stopSearchOpenedCount++ },
                    onRecenterBus = {},
                    onCloseBus = {},
                    onSwitchToLine = { selectedLines += it },
                    onToggleFavoriteStop = {},
                    onRefreshStopArrivals = {},
                    onFocusArrivalBus = { _, _ -> },
                    onQuickAlertLineClick = {},
                    onCloseStop = {},
                )
            }
        }

        composeRule.onNodeWithTag("favorite_lines_swipe_dots", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("open_line_picker_pill").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        assertEquals(listOf("55"), selectedLines)
        assertEquals(0, pickerOpenedCount)
        assertEquals(0, settingsOpenedCount)

        composeRule.onNodeWithTag("open_line_picker_pill").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        assertEquals(listOf("55", "5B"), selectedLines)

        composeRule.onNodeWithTag("dock_stop_search_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, stopSearchOpenedCount)

        composeRule.onNodeWithTag("open_line_picker_pill").performClick()
        composeRule.waitForIdle()
        assertEquals(1, pickerOpenedCount)

        composeRule.onNodeWithTag("nav_${AppDestination.WIDGET.route}").performClick()
        composeRule.waitForIdle()
        assertEquals(1, settingsOpenedCount)
    }

    @Test
    fun linePickerSheet_longPressFavoriteEntersReorderModeAndMovesLineSafely() {
        var favorites by mutableStateOf(listOf("12", "55", "5B"))
        var selectedCount = 0
        var dismissedCount = 0
        val lines = listOf(
            LineSummary("12", setOf("12U"), 4),
            LineSummary("55", setOf("55U"), 3),
            LineSummary("5B", setOf("5BU"), 2),
            LineSummary("4", setOf("4U"), 8),
        )

        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "12",
                    activeLines = lines,
                    favoriteLines = favorites,
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = { selectedCount += 1 },
                    onToggleFavoriteLine = {},
                    onReorderFavoriteLines = { favorites = it },
                    onSearchStops = {},
                    onSelectStop = {},
                    onDismiss = { dismissedCount += 1 },
                )
            }
        }

        // Before long-press, reorder bar is absent
        composeRule.onNodeWithTag("favorite_reorder_bar", useUnmergedTree = true).assertDoesNotExist()

        // Long-press on favorite line 5B enters reorder mode without selecting or dismissing
        composeRule.onNodeWithTag("line_tile_5B").performTouchInput { longClick(durationMillis = 800L) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_reorder_bar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_order_badge_5B", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_line_toggle_5B", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(0, selectedCount)
        assertEquals(0, dismissedCount)

        // Move 5B left -> [12, 5B, 55]
        composeRule.onNodeWithTag("move_favorite_left_button").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("12", "5B", "55"), favorites)

        // Tapping another favorite while reordering selects it without switching/dismissing
        composeRule.onNodeWithTag("line_tile_12").performClick()
        composeRule.waitForIdle()
        assertEquals(0, selectedCount)
        assertEquals(0, dismissedCount)

        // Exit reorder mode cleanly via Done button
        composeRule.onNodeWithTag("done_reorder_favorites_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_reorder_bar", useUnmergedTree = true).assertDoesNotExist()
        assertEquals(0, dismissedCount)
    }

    // -------------------------------------------------------------------------
    // Idea 3.2: Subtle terminus departure hint inside SelectedBusInspectorCard
    // -------------------------------------------------------------------------

    @Test
    fun selectedBusInspectorCard_showsDepartureHintOnlyWhenAvailableAtTerminus() {
        val nowMillis = 1_764_000_000_000L
        val bus = BusVehicle(
            entityId = "e1",
            vehicleId = "9007",
            label = "9007",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 0,
            latitude = 45.0385,
            longitude = 7.6158,
            bearing = 175f,
            speedKmh = 0f,
            timestampSeconds = nowMillis / 1000L,
            tripId = "T1",
            stopId = "3428",
            status = VehicleStopStatus.STOPPED_AT,
        )
        val healthAtTerminus = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 5L,
            stationarySeconds = 90L,
            isAtTerminus = true,
            terminusStopName = "Allamano Cap",
        )
        val departure = TerminusDepartureInfo(
            vehicleId = "9007",
            stopId = "3428",
            departureEpochSeconds = (nowMillis / 1000L) + 420L, // +7 min
            isRealtime = true,
            isExactVehicleTrip = true,
        )

        composeRule.setContent {
            ToBusTheme {
                SelectedBusInspectorCard(
                    bus = bus,
                    isExternal = false,
                    isLightBasemap = false,
                    resolvedDirectionId = 0,
                    health = healthAtTerminus,
                    terminusName = "Vittorio Emanuele II",
                    currentStopName = "Allamano Cap",
                    terminusDeparture = departure,
                    nowMillis = nowMillis,
                    colorByDirection = true,
                    onSwitchToLine = null,
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithTag("bus_terminus_info").assertIsDisplayed()
        composeRule.onNodeWithTag("bus_terminus_departure_hint")
            .assertIsDisplayed()
            .assertTextContains("7 min", substring = true)
    }

    @Test
    fun selectedBusInspectorCard_omitsDepartureHintWhenUnavailable() {
        val nowMillis = 1_764_000_000_000L
        val bus = BusVehicle(
            entityId = "e1",
            vehicleId = "9007",
            label = "9007",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 0,
            latitude = 45.0385,
            longitude = 7.6158,
            bearing = 175f,
            speedKmh = 0f,
            timestampSeconds = nowMillis / 1000L,
            tripId = null,
            stopId = "3428",
            status = VehicleStopStatus.STOPPED_AT,
        )
        val healthAtTerminus = VehicleHealthAssessment(
            depotName = null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 5L,
            stationarySeconds = 90L,
            isAtTerminus = true,
            terminusStopName = "Allamano Cap",
        )

        composeRule.setContent {
            ToBusTheme {
                SelectedBusInspectorCard(
                    bus = bus,
                    isExternal = false,
                    isLightBasemap = false,
                    resolvedDirectionId = 0,
                    health = healthAtTerminus,
                    terminusName = "Vittorio Emanuele II",
                    currentStopName = "Allamano Cap",
                    terminusDeparture = null,
                    nowMillis = nowMillis,
                    colorByDirection = true,
                    onSwitchToLine = null,
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithTag("bus_terminus_info").assertIsDisplayed()
        composeRule.onNodeWithTag("bus_terminus_departure_hint").assertDoesNotExist()
    }

    // -------------------------------------------------------------------------
    // Idea 4.1: Guided Stops Widget Configurator UI
    // -------------------------------------------------------------------------

    @Test
    fun widgetStopConfigurator_selectsStopAndCustomLinesWithZeroLineGuardrail() {
        val favStops = listOf(
            FavoriteStop("317", "317", "Santa Rita", 45.04, 7.64, "12", 0),
            FavoriteStop("400", "400", "Politecnico", 45.06, 7.66, "55", 1),
        )
        val linesByStop = mapOf(
            "317" to listOf("5B", "12", "55", "58"),
            "400" to listOf("10", "33", "55"),
        )
        var confirmed: WidgetStopConfig? = null

        composeRule.setContent {
            ToBusTheme {
                WidgetStopConfigurator(
                    favoriteStops = favStops,
                    favoriteLines = listOf("12", "55"),
                    availableLinesByStopId = linesByStop,
                    isLoadingStopLines = false,
                    onConfirm = { confirmed = it },
                    onClose = {},
                    applyStatusBarPadding = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // Switch to "Solo linee scelte" -> auto-preselects favorite lines at stop 317 (12, 55)
        composeRule.onNodeWithTag("widget_stop_line_mode_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_stop_line_chip_12").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_stop_line_chip_55").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_stop_line_chip_58").assertIsDisplayed()

        // Deselect 12 and 55 -> triggers guardrail warning and blocks confirm
        composeRule.onNodeWithTag("widget_stop_line_chip_12").performClick()
        composeRule.onNodeWithTag("widget_stop_line_chip_55").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_stop_empty_selection_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("widget_stop_config_confirm_button").performClick()
        composeRule.waitForIdle()
        assertNull(confirmed)

        // Pick 5B and 12 -> confirms cleanly with stopId = "317" and selectedLines = {5B, 12}
        composeRule.onNodeWithTag("widget_stop_line_chip_5B").performClick()
        composeRule.onNodeWithTag("widget_stop_line_chip_12").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_stop_config_confirm_button").performClick()
        composeRule.waitForIdle()

        assertEquals(
            WidgetStopConfig(stopId = "317", selectedLines = setOf("5B", "12")),
            confirmed,
        )
    }

    @Test
    fun widgetStopConfigurator_supportsCycleAllStopsAndQuickSearchWhenEmpty() {
        val added = mutableListOf<FavoriteStop>()
        val candidates = listOf(
            StopSearchEntry(
                stopId = "317",
                stopCode = "317",
                name = "Santa Rita",
                lat = 45.04,
                lon = 7.64,
                lines = listOf("12", "55"),
            ),
        )
        composeRule.setContent {
            ToBusTheme {
                WidgetStopConfigurator(
                    favoriteStops = emptyList(),
                    favoriteLines = emptyList(),
                    availableLinesByStopId = emptyMap(),
                    isLoadingStopLines = false,
                    stopSearchCandidates = candidates,
                    onAddFavoriteStop = { added += it },
                    onConfirm = {},
                    onClose = {},
                    applyStatusBarPadding = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.onNodeWithTag("widget_stop_quick_search_input").performTextInput("Santa")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_stop_quick_add_317").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(1, added.size)
        assertEquals("317", added.first().stopId)
    }
}
