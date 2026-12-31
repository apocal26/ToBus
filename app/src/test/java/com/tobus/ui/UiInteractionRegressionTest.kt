package com.tobus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.ui.onboarding.ToBusOnboardingScreen
import com.tobus.ui.settings.WidgetStudioScreen
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.widgetconfig.WidgetLinePickerSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class UiInteractionRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingsOverlay_scrollsSmoothlyAndBlocksMapTouchLeakage() {
        var mapClicks = 0
        var mapPointerEvents = 0

        composeRule.setContent {
            ToBusTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Simulated MapView underneath Settings overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitPointerEvent()
                                        mapPointerEvents++
                                    }
                                }
                            }
                            .clickable { mapClicks++ }
                            .testTag("underlying_map"),
                    )

                    // Exact MainActivity.kt Settings overlay structure
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                },
                        )
                        WidgetStudioScreen(
                            uiState = ToBusUiState(),
                            bottomNavClearance = 86.dp,
                            onOpenLinePicker = {},
                            onSelectMapStyle = {},
                            onToggleVehicleLabels = {},
                            onToggleRouteLine = {},
                            onToggleColorByDirection = {},
                            onToggleHideInactiveInWidget = {},
                            onSelectRefreshInterval = {},
                            onSelectPreviewSize = {},
                            onSyncWidgetNow = {},
                            onEnsurePreviewRendered = {},
                            onOpenFavoriteStop = {},
                            onRemoveFavoriteStop = {},
                            modifier = Modifier.testTag("settings_root"),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val beforeTop = composeRule.onNodeWithTag("toggle_route_line").getUnclippedBoundsInRoot().top

        // Drag smoothly upward on Settings so LazyColumn scrolls past 40dp while keeping the row visible
        composeRule.onNodeWithTag("settings_root").performTouchInput {
            swipeUp(startY = bottom * 0.65f, endY = bottom * 0.48f, durationMillis = 450)
        }
        composeRule.waitForIdle()
        val afterTop = composeRule.onNodeWithTag("toggle_route_line").getUnclippedBoundsInRoot().top

        assertTrue(
            "Settings must scroll upward on swipeUp (beforeTop=$beforeTop, afterTop=$afterTop)",
            afterTop < beforeTop - 40.dp,
        )
        assertEquals("Underlying map must never receive clicks through Settings", 0, mapClicks)
        assertEquals("Underlying map must never receive pointer events through Settings", 0, mapPointerEvents)
    }

    /** Line, favourite stops and alerts were below a whole page of appearance options. */
    @Test
    fun settings_startWithWhatTheUserFollows() {
        AppLocale.setTestLocaleOverride(true)
        try {
            composeRule.setContent {
                ToBusTheme {
                    WidgetStudioScreen(
                        uiState = ToBusUiState(),
                        bottomNavClearance = 86.dp,
                        onOpenLinePicker = {},
                        onSelectMapStyle = {},
                        onToggleVehicleLabels = {},
                        onToggleRouteLine = {},
                        onToggleColorByDirection = {},
                        onToggleHideInactiveInWidget = {},
                        onSelectRefreshInterval = {},
                        onSelectPreviewSize = {},
                        onSyncWidgetNow = {},
                        onEnsurePreviewRendered = {},
                        onOpenFavoriteStop = {},
                        onRemoveFavoriteStop = {},
                    )
                }
            }
            fun top(title: String) = composeRule.onNodeWithText(title, ignoreCase = true).getUnclippedBoundsInRoot().top
            val tops = listOf("Linea e preferiti", "Notifiche e avvisi", "Aspetto", "Mappa").map(::top)
            assertEquals(tops.sorted(), tops)
        } finally {
            AppLocale.setTestLocaleOverride(null)
        }
    }

    @Test
    fun linePickerSheet_tilesCentered_tapSelectsLine_editingTogglesFavorite_andGridScrolls() {
        val lines = (1..45).map { idx ->
            LineSummary(
                lineCode = idx.toString(),
                rawRouteIds = setOf(idx.toString()),
                activeVehicleCount = (idx % 6) + 1,
            )
        }
        var selectedLine: String? = null
        var toggledFavorite: String? = null
        var dismissed = false

        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "12",
                    activeLines = lines,
                    favoriteLines = listOf("4"),
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = { selectedLine = it },
                    onToggleFavoriteLine = { toggledFavorite = it },
                    onSearchStops = {},
                    onSelectStop = {},
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule.waitForIdle()

        // 1. Tile layout: big enough for a finger, with the line number inside it and not jammed at the top edge
        val tileBounds = composeRule.onNodeWithTag("line_tile_1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val titleBounds = composeRule.onNode(
            androidx.compose.ui.test.hasText("1") and
                androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("line_tile_1")),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot()
        val tileHeight = tileBounds.bottom - tileBounds.top
        val tileWidth = tileBounds.right - tileBounds.left
        assertTrue("Line tile must be at least 48dp each way (was $tileWidth x $tileHeight)", tileHeight >= 48.dp && tileWidth >= 48.dp)
        val topMargin = titleBounds.top - tileBounds.top
        assertTrue("Line title pinned to the top edge (topMargin=$topMargin)", topMargin >= 5.dp)

        // 2. No stars at rest. While editing a tap on the tile toggles the favorite ONLY (must NOT select the line)
        composeRule.onNodeWithTag("favorite_line_toggle_1", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("edit_lines_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("favorite_line_toggle_1", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("line_tile_1").performClick()
        composeRule.waitForIdle()
        assertEquals("1", toggledFavorite)
        assertNull("Adding a favorite must not select the line", selectedLine)
        composeRule.onNodeWithTag("done_reorder_favorites_button").performClick()
        composeRule.waitForIdle()

        // A long press does the same without entering the editing
        toggledFavorite = null
        composeRule.onNodeWithTag("line_tile_2").performTouchInput { longClick(durationMillis = 800L) }
        composeRule.waitForIdle()
        assertEquals("2", toggledFavorite)
        assertNull(selectedLine)

        // 3. Scrolling active_lines_grid must smoothly advance to bottom lines
        composeRule.onNodeWithTag("active_lines_grid", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + 60f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_lines_grid", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + 60f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("line_tile_40", useUnmergedTree = true).assertExists()

        // 4. Tapping center of tile selects line (NOT favorite!)
        toggledFavorite = null
        composeRule.onNodeWithTag("line_tile_40", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        assertEquals("40", selectedLine)
        assertNull("Tapping center of line tile must not toggle favorite", toggledFavorite)
        assertTrue("Selecting a line should dismiss picker", dismissed)
    }

    @Test
    fun glassModalDialog_andWidgetLinePicker_scrollSmoothly() {
        var modalFirstVisible = 0
        val modalItems = (1..30).map { "Alert #$it" }

        composeRule.setContent {
            ToBusTheme {
                GlassModalDialog(
                    onDismissRequest = {},
                    fillMaxHeight = true,
                ) {
                    val listState = rememberLazyListState()
                    modalFirstVisible = listState.firstVisibleItemIndex
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("modal_lazy_list"),
                    ) {
                        items(modalItems) { label ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp),
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("modal_lazy_list", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom * 0.8f, endY = top + 40f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        assertTrue(
            "LazyColumn inside GlassModalDialog must scroll (firstVisible=$modalFirstVisible)",
            modalFirstVisible > 0,
        )
    }

    @Test
    fun widgetLinePickerSheet_scrollsAndSelectsLine() {
        val lines = (1..48).map { idx ->
            LineSummary(
                lineCode = idx.toString(),
                rawRouteIds = setOf(idx.toString()),
                activeVehicleCount = 2,
            )
        }

        composeRule.setContent {
            ToBusTheme {
                WidgetLinePickerSheet(
                    widgetSizeBadge = "Widget Mappa",
                    appSelectedLine = "12",
                    activeLines = lines,
                    favoriteLines = listOf("4"),
                    isLoadingLines = false,
                    onConfirmConfig = {},
                    onDismiss = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_line_picker_sheet", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + 120f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_line_picker_sheet", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom * 0.85f, endY = top + 120f, durationMillis = 200)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("widget_picker_line_44", useUnmergedTree = true).assertExists()
    }

    @Test
    fun onboardingReader_draggingTicketUpIntoValidatorSlot_validatesAndFinishes() {
        var finished = false
        var skipped = false

        composeRule.setContent {
            ToBusTheme {
                ToBusOnboardingScreen(
                    uiState = ToBusUiState(),
                    onToggleFavoriteLine = {},
                    onEnsureLineCatalogLoaded = {},
                    onFinishOnboarding = { finished = true },
                    onSkipOnboarding = { skipped = true },
                )
            }
        }

        repeat(2) {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_next_button", useUnmergedTree = true).performClick()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_draggable_ticket", useUnmergedTree = true)
            .assertExists()
            .performTouchInput {
                swipeUp(startY = centerY + 60f, endY = centerY - 260f, durationMillis = 180)
            }

        composeRule.waitUntil(timeoutMillis = 3_000L) { finished }
        assertTrue("Dragging ticket up into validator slot must validate and finish onboarding", finished)
        assertTrue("Skip must not be triggered", !skipped)
    }

    /** The lines of the introduction are the buttons of the line list: a tap on the whole button adds the line, once. */
    @Test
    fun onboardingLines_tapOnALineAddsItToTheFavourites() {
        val toggled = mutableListOf<String>()
        composeRule.setContent {
            ToBusTheme {
                ToBusOnboardingScreen(
                    uiState = ToBusUiState(favoriteLines = emptyList()),
                    onToggleFavoriteLine = { toggled += it },
                    onEnsureLineCatalogLoaded = {},
                    onFinishOnboarding = {},
                    onSkipOnboarding = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_next_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("line_tile_10").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("10"), toggled)
    }

    /** 31/12/2026: "INSERISCI" on the card looks like a button, and nothing happened when it was tapped. */
    @Test
    fun onboardingReader_tappingTheCardOpensTheMapToo() {
        var finished = false
        composeRule.setContent {
            ToBusTheme {
                ToBusOnboardingScreen(
                    uiState = ToBusUiState(),
                    onToggleFavoriteLine = {},
                    onEnsureLineCatalogLoaded = {},
                    onFinishOnboarding = { finished = true },
                    onSkipOnboarding = {},
                )
            }
        }
        repeat(2) {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_next_button", useUnmergedTree = true).performClick()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_draggable_ticket", useUnmergedTree = true).performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) { finished }
    }

    @Test
    fun onboardingReader_navigatingBack_doesNotCrashWithNegativePadding() {
        composeRule.setContent {
            ToBusTheme {
                ToBusOnboardingScreen(
                    uiState = ToBusUiState(),
                    onToggleFavoriteLine = {},
                    onEnsureLineCatalogLoaded = {},
                    onFinishOnboarding = {},
                    onSkipOnboarding = {},
                )
            }
        }

        repeat(2) {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_next_button", useUnmergedTree = true).performClick()
        }
        composeRule.waitForIdle()

        // Navigate back from the reader to the lines and let spring settle cleanly
        composeRule.onNodeWithTag("onboarding_back_button", useUnmergedTree = true).performClick()
        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_draggable_ticket", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("onboarding_next_button", useUnmergedTree = true).assertExists()
    }

    /** The only way to save a line used to be a long press, found by chance (30/12). */
    @Test
    fun linePicker_addLineIsVisible_fillsTheStarAndRefusesOverTheLimitOutLoud() {
        AppLocale.setTestLocaleOverride(true)
        val limit = ToBusPreferences.MAX_FAVORITE_LINES
        val codes = (1..20).map { it.toString() }
        var favorites by mutableStateOf(codes.take(limit - 1))
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme {
                    LinePickerSheet(
                        selectedLine = "1",
                        activeLines = codes.map { LineSummary(it, setOf(it), 3) },
                        favoriteLines = favorites,
                        stopSearchResults = emptyList(),
                        isLoadingStopIndex = false,
                        userLocation = null,
                        onSelectLine = {},
                        onToggleFavoriteLine = { favorites = if (it in favorites) favorites - it else listOf(it) + favorites },
                        onSearchStops = {},
                        onSelectStop = {},
                        onDismiss = {},
                    )
                }
            }
        }
        // With favourites there is one button only: "Aggiungi linea" and "Modifica" did the same thing
        composeRule.onNodeWithTag("add_favorite_line_button").assertDoesNotExist()
        composeRule.onNodeWithTag("edit_lines_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("done_reorder_favorites_button").assertIsDisplayed()

        fun tapInList(code: String) {
            composeRule.onNodeWithTag("active_lines_grid").performScrollToNode(hasTestTag("line_tile_$code"))
            composeRule.onNodeWithTag("line_tile_$code").performClick()
            composeRule.waitForIdle()
        }
        tapInList("19")
        assertEquals(limit, favorites.size)
        // Still under the finger, now offering the opposite
        composeRule.onNodeWithTag("listed_favorite_19").assertIsDisplayed().assertContentDescriptionEquals("Rimuovi linea 19 dalle preferite")

        val full = favorites
        tapInList("20")
        assertEquals("Over the limit nothing is added and nothing pushed out", full, favorites)
        composeRule.onNodeWithTag("favorite_editing_message").assertTextContains("il massimo", substring = true)

        composeRule.onNodeWithTag("done_reorder_favorites_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("done_reorder_favorites_button").assertDoesNotExist()
        // Back among the favourites: the list used to stay down where the lines were picked
        composeRule.onNodeWithTag("line_tile_${favorites.first()}").assertIsDisplayed()
        AppLocale.setTestLocaleOverride(null)
    }
}
