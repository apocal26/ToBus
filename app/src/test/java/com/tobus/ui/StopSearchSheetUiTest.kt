package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.ui.linepicker.PickerTab
import com.tobus.ui.linepicker.swipeBetweenTabs
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class StopSearchSheetUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleStops(): List<StopSearchEntry> = listOf(
        StopSearchEntry(
            stopId = "40",
            stopCode = "40",
            name = "PORTA NUOVA",
            lat = 45.0622,
            lon = 7.6786,
            lines = listOf("4", "12", "55"),
            headsigns = listOf("Falchera", "Allason Cap"),
            lineHeadsigns = mapOf("4" to "Falchera", "12" to "Allason Cap", "55" to "Vanchiglia"),
        ),
        StopSearchEntry(
            stopId = "41",
            stopCode = "41",
            name = "PORTA NUOVA",
            lat = 45.0616,
            lon = 7.6789,
            lines = listOf("12", "68"),
            headsigns = listOf("Allamano", "Cafasso"),
            lineHeadsigns = mapOf("12" to "Allamano", "68" to "Cafasso"),
        ),
        StopSearchEntry(
            stopId = "42",
            stopCode = "42",
            name = "PORTA NUOVA",
            lat = 45.0619,
            lon = 7.6791,
            lines = listOf("55", "68"),
            headsigns = listOf("Gerbido", "Cafasso"),
            lineHeadsigns = mapOf("55" to "Gerbido", "68" to "Cafasso"),
        ),
    )

    @Test
    fun phoneStopsTab_showsLocationEnableChip_horizontalFavorites_andInHubLineFilter() {
        var locationRequestedCount = 0
        var toggledFavStop: TransitStop? = null
        var selectedStop: StopSearchEntry? = null
        var dismissed = false

        val favStop = FavoriteStop(
            stopId = "317",
            stopCode = "317",
            name = "SANTA RITA",
            lat = 45.0435,
            lon = 7.6382,
            lineCode = "12",
            directionId = 0,
            terminusName = "Allason Cap",
        )

        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteLines = listOf("4", "12"),
                    favoriteStops = listOf(favStop),
                    favoriteStopIds = setOf("317"),
                    stopSearchResults = sampleStops(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = { selectedStop = it },
                    onToggleFavoriteStop = { toggledFavStop = it },
                    onRequestUserLocation = { locationRequestedCount += 1 },
                    onDismiss = { dismissed = true },
                )
            }
        }

        // Switch to Stops tab
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.waitForIdle()

        // 0. "Near me" comes before the line filters: as the last chip it was cut off on a phone (seen on 25/12)
        assertTrue(
            composeRule.onNodeWithTag("stop_filter_enable_location").getUnclippedBoundsInRoot().right <
                composeRule.onNodeWithTag("stop_filter_active_line").getUnclippedBoundsInRoot().left,
        )

        // 1. GPS-off discoverability chip is displayed and triggers location request
        composeRule.onNodeWithTag("stop_filter_enable_location").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, locationRequestedCount)

        // 2. Horizontal favorite stop card is displayed with direct star unfavorite button
        composeRule.onNodeWithTag("favorite_stop_search_row_317", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_stop_remove_317", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals("317", toggledFavStop?.stopId)

        // 3. Expand multi-pole Porta Nuova hub and filter poles by line 55 inside the card
        val hubTag = "stop_hub_hub_porta nuova_40"
        composeRule.onNodeWithTag(hubTag).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_search_item_41").assertIsDisplayed()

        // Filter hub by line 55 -> pole 41 (lines 12, 68) disappears, poles 40 and 42 remain
        composeRule.onNodeWithTag("hub_line_filter_hub_porta nuova_40_55").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_search_item_41").assertDoesNotExist()
        composeRule.onNodeWithTag("stop_search_item_42").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("42", selectedStop?.stopId)
        assertTrue(dismissed)
    }

    /** A message from the map opens behind this pop-up: the picker has to say it, and not ask for the change. */
    @Test
    fun seventhFavoriteStop_isRefusedInsideThePicker() {
        AppLocale.setTestLocaleOverride(true)
        val saved = (1..6).map { FavoriteStop("90$it", "90$it", "FERMATA $it", 45.04, 7.63, "4", 0) }
        var toggled: TransitStop? = null
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteLines = listOf("4"),
                    favoriteStops = saved,
                    favoriteStopIds = saved.map { it.stopId }.toSet(),
                    stopSearchResults = sampleStops(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    startsOnStops = true,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onToggleFavoriteStop = { toggled = it },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("stop_hub_hub_porta nuova_40").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_fav_toggle_41", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals(null, toggled)
        composeRule.onNodeWithTag("favorite_editing_message").assertTextContains("il massimo", substring = true)
        AppLocale.setTestLocaleOverride(null)
    }

    /** Recents and favorites, stacked, left no room for the poles on a tablet held in landscape (seen on 25/12). */
    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-xhdpi")
    fun landscapeTablet_showsThePolesBelowRecentsAndFavorites() {
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteStops = listOf(
                        FavoriteStop(
                            stopId = "317",
                            stopCode = "317",
                            name = "SANTA RITA",
                            lat = 45.0435,
                            lon = 7.6382,
                            lineCode = "12",
                            directionId = 0,
                            terminusName = "Allason Cap",
                        ),
                    ),
                    recentSearchedStops = sampleStops(),
                    stopSearchResults = sampleStops(),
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
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("favorite_stop_search_row_317", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_40").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_41").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1024dp-h768dp-xxhdpi")
    fun tabletStopsTab_displaysTwoPaneMasterDetailInspectorAndFiltersPolesLive() {
        var selectedStop: StopSearchEntry? = null
        var dismissed = false

        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteLines = listOf("4"),
                    stopSearchResults = sampleStops(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = { selectedStop = it },
                    onDismiss = { dismissed = true },
                )
            }
        }

        // Switch to Stops tab on 1024dp tablet
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.waitForIdle()

        // Right-pane live Hub Inspector is auto-populated with Porta Nuova's 3 poles immediately
        val inspectorNode = composeRule.onNodeWithTag("tablet_stop_hub_inspector", useUnmergedTree = true)
        inspectorNode.assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_40").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_41").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_42").assertIsDisplayed()

        // Tap line 68 in-inspector filter -> pole 40 (lines 4, 12, 55) is hidden; tap pole 41 opens immediately
        composeRule.onNodeWithTag("hub_line_filter_hub_porta nuova_40_inspector_68").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("stop_search_item_40").assertDoesNotExist()
        composeRule.onNodeWithTag("stop_search_item_41").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("41", selectedStop?.stopId)
        assertTrue(dismissed)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1024dp-h800dp-xxhdpi")
    fun tabletStopsTab_twoPoleSingleLineHub_usesSingularLabelAndHugsContentWithoutEmptyVoid() {
        val twoPoleSingleLine = listOf(
            StopSearchEntry(
                stopId = "3280",
                stopCode = "3280",
                name = "BRACCINI",
                lat = 45.0580,
                lon = 7.6480,
                lines = listOf("12"),
                headsigns = listOf("Allason Cap"),
                lineHeadsigns = mapOf("12" to "Allason Cap"),
            ),
            StopSearchEntry(
                stopId = "3550",
                stopCode = "3550",
                name = "BRACCINI",
                lat = 45.0582,
                lon = 7.6482,
                lines = listOf("12"),
                headsigns = listOf("Vittorio Emanuele II Cap"),
                lineHeadsigns = mapOf("12" to "Vittorio Emanuele II Cap"),
            ),
        )

        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "12",
                    activeLines = listOf(LineSummary("12", setOf("12U"), 4)),
                    stopSearchResults = twoPoleSingleLine,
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
        composeRule.waitForIdle()

        // Must never show plural "1 linee" / "1 lines"
        composeRule.onNodeWithText("1 linee", substring = true, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("1 lines", substring = true, useUnmergedTree = true).assertDoesNotExist()

        // Inspector card hugs its 2 poles instead of stretching across the entire 800dp screen height
        val inspectorBounds = composeRule
            .onNodeWithTag("tablet_stop_hub_inspector", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val inspectorHeight = inspectorBounds.bottom - inspectorBounds.top
        assertTrue(
            "2-pole inspector card must hug content instead of leaving giant empty box (height=$inspectorHeight)",
            inspectorHeight < 420.dp,
        )
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1024dp-h430dp-xxhdpi")
    fun tabletLandscapeLowHeight_collapsesHeaderAndKeepsPolesVisibleAboveKeyboard() {
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    stopSearchResults = sampleStops(),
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
        composeRule.waitForIdle()

        // Even with only 430dp vertical height (simulating open tablet keyboard in landscape),
        // close button, hub list, and poles inside the right inspector remain visible & usable!
        composeRule.onNodeWithTag("close_line_picker_button").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_40").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_search_item_41").assertIsDisplayed()
    }

    /** The title turned into "Near you" above the stops of line 9, 2 to 5 km away, and stayed so (seen on 25/12). */
    @Test
    fun positionArrivingWhileTheListIsOpen_searchesAgain() {
        val location = mutableStateOf<UserLocationState?>(null)
        var searches = 0
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteLines = emptyList(),
                    stopSearchResults = sampleStops(),
                    isLoadingStopIndex = false,
                    userLocation = location.value,
                    onSelectLine = {},
                    onSearchStops = { searches += 1 },
                    onSelectStop = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.waitForIdle()
        val before = searches

        location.value = UserLocationState(lat = 45.0628, lon = 7.6788, accuracyMeters = 5f, updatedAtMillis = 1L)
        composeRule.waitForIdle()
        assertEquals(before + 1, searches)

        // Later fixes come every few seconds: they must not restart the search under the finger
        location.value = UserLocationState(lat = 45.0629, lon = 7.6788, accuracyMeters = 5f, updatedAtMillis = 2L)
        composeRule.waitForIdle()
        assertEquals(before + 1, searches)
    }

    /** Huawei with Android 8, 640 dp tall: in the pop-up the tabs went away with the stops, and only closing it led back to the lines. */
    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h500dp-xhdpi")
    fun shortPhonePopUp_keepsTheWayBackToTheLines() {
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "4",
                    activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                    favoriteLines = listOf("4", "12"),
                    favoriteStops = emptyList(),
                    favoriteStopIds = emptySet(),
                    stopSearchResults = sampleStops(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onToggleFavoriteStop = {},
                    onDismiss = {},
                    embeddedInDynamicIsland = true,
                )
            }
        }
        composeRule.onNodeWithTag("picker_tab_stops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("picker_tab_lines").assertIsDisplayed().performClick()
    }

    /** Asked on 01/01/2027: lines and stops also by swiping the list, but "it must be deliberate and never go off by mistake". */
    @Test
    fun swipingTheListChangesTab_onlyWhenItIsMeant() {
        composeRule.setContent {
            ToBusTheme {
                Box(Modifier.size(400.dp, 600.dp)) {
                    var tab by remember { mutableStateOf(PickerTab.LINES) }
                    Box(Modifier.fillMaxSize().testTag(tab.name).swipeBetweenTabs(tab, isEnabled = true) { tab = it })
                }
            }
        }
        fun swipe(on: PickerTab, steps: List<Offset>) {
            composeRule.onNodeWithTag(on.name).performTouchInput {
                down(center)
                steps.forEach { moveBy(it) }
                up()
            }
            composeRule.waitForIdle()
        }
        fun left(px: Float) = Offset(-px, 0f)
        val step = 20f * composeRule.density.density
        swipe(PickerTab.LINES, List(2) { left(step) })
        composeRule.onNodeWithTag("LINES").assertIsDisplayed()
        swipe(PickerTab.LINES, List(8) { Offset(-step, step * 0.8f) })
        composeRule.onNodeWithTag("LINES").assertIsDisplayed()
        // There and back: a change of mind
        swipe(PickerTab.LINES, List(8) { left(step) } + List(7) { left(-step) })
        composeRule.onNodeWithTag("LINES").assertIsDisplayed()
        // No tab on that side
        swipe(PickerTab.LINES, List(8) { left(-step) })
        composeRule.onNodeWithTag("LINES").assertIsDisplayed()
        swipe(PickerTab.LINES, List(8) { left(step) })
        composeRule.onNodeWithTag("STOPS").assertIsDisplayed()
        swipe(PickerTab.STOPS, List(8) { left(-step) })
        composeRule.onNodeWithTag("LINES").assertIsDisplayed()
    }
}
