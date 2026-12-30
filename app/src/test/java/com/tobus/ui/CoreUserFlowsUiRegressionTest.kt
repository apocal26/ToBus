package com.tobus.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.ui.glass.DynamicIslandMorphContainer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tobus.data.model.AppLocale
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.LineSummary
import com.tobus.data.model.ScheduledStopDeparture
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.TransitStop
import com.tobus.ui.components.LinePickerSheet
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.onboarding.ToBusOnboardingScreen
import com.tobus.ui.screens.GlassToggleRow
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.screens.StopLineTimetableDialog
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * UI/UX regression tests covering core user flows across BOTH [AppVisualStyle.LIQUID_GLASS]
 * and [AppVisualStyle.MATERIAL_EXPRESSIVE]: stop card live+Stimato rows & favorite toggle,
 * timetable dialog empty/populated states & dismiss, and line/stop picker selection.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class CoreUserFlowsUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val stop1216 = TransitStop("248", "1216", "Emilia", 45.08175, 7.68682, directionId = 0)
    private val nowMillis = 1_798_443_521_000L // 2026-12-28 08:38 CET

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun stopCard_showsLiveAndScheduledArrivalsAndTogglesFavorite_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var favClicks = 0
        val nowSec = nowMillis / 1000L
        val arrivals = listOf(
            StopArrival("4", "Falchera", nowSec + 180L, isRealtime = true, vehicleId = "6022", sourceLabel = "GTT Palina"),
            StopArrival("4", "Falchera", nowSec + 660L, isRealtime = false, sourceLabel = "Orario GTT"),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    SelectedStopArrivalsCard(
                        stop = stop1216,
                        terminusName = "Falchera",
                        selectedLine = "4",
                        arrivals = arrivals,
                        isLoading = false,
                        isFavorite = false,
                        isLightBasemap = false,
                        nowMillis = nowMillis,
                        colorByDirection = true,
                        onToggleFavorite = { favClicks++ },
                        onRefresh = {},
                        onArrivalTap = { _, _ -> },
                        onClose = {},
                    )
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            favClicks = 0
            style = s
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Emilia", substring = true).assertIsDisplayed()
            composeRule.onNodeWithTag("arrival_chip_4_0").assertIsDisplayed()
            composeRule.onNodeWithText("Live · #6022", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("arrival_chip_4_1").assertIsDisplayed()
            composeRule.onNodeWithText("Stimato", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("favorite_stop_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Favorite toggle must fire once ($s)", 1, favClicks)
            composeRule.onNodeWithTag("close_stop_card_button").assertIsDisplayed()
        }
    }

    @Test
    fun timetableDialog_showsEmptyStateAndDismissesCleanly_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var dismissed = false
        val emptyDay = StopLineDayTimetable(
            stopId = stop1216.stopId,
            lineCode = "4",
            dayOffset = 0,
            dateYyyymmdd = 20261228,
            dayOfWeekCalendar = Calendar.MONDAY,
            dayOfMonth = 28,
            monthZeroBased = Calendar.DECEMBER,
            departures = emptyList(),
            sourceAvailable = true,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    key(style) {
                        StopLineTimetableDialog(
                            request = StopLineTimetableRequest(stop1216, "4", "Falchera"),
                            nowMillis = nowMillis,
                            existingOneShotRule = null,
                            isExistingOneShotLive = false,
                            getFastCachedTimetable = { emptyDay },
                            loadDayTimetable = { emptyDay },
                            onOpenQuickAlertForDeparture = {},
                            onDismiss = { dismissed = true },
                        )
                    }
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            dismissed = false
            style = s
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("stop_line_timetable_dialog", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("close_timetable_dialog_button").performClick()
            composeRule.mainClock.advanceTimeBy(450L)
            composeRule.waitForIdle()
            assertTrue("Timetable dialog must call onDismiss ($s)", dismissed)
        }
    }

    @Test
    fun timetableDialog_rendersScheduledDeparture_inExpressive() {
        val dep = ScheduledStopDeparture(
            epochSeconds = nowMillis / 1000L + 600L,
            hourOfDay = 8,
            minuteOfHour = 48,
        )
        val day = StopLineDayTimetable(
            stopId = stop1216.stopId,
            lineCode = "4",
            dayOffset = 0,
            dateYyyymmdd = 20261228,
            dayOfWeekCalendar = Calendar.MONDAY,
            dayOfMonth = 28,
            monthZeroBased = Calendar.DECEMBER,
            departures = listOf(dep),
            primaryHeadsign = "Falchera",
            sourceAvailable = true,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE, darkThemeOverride = true) {
                    StopLineTimetableDialog(
                        request = StopLineTimetableRequest(stop1216, "4", "Falchera"),
                        nowMillis = nowMillis,
                        existingOneShotRule = null,
                        isExistingOneShotLive = false,
                        getFastCachedTimetable = { day },
                        loadDayTimetable = { day },
                        onOpenQuickAlertForDeparture = {},
                        onDismiss = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("08:48").assertIsDisplayed()
    }

    @Test
    fun linePicker_selectsLineAndClosesCleanly_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var pickedLine: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    LinePickerSheet(
                        selectedLine = "4",
                        activeLines = listOf(
                            LineSummary("4", setOf("4U"), 12),
                            LineSummary("18", setOf("18U"), 8),
                            LineSummary("55", setOf("55U"), 6),
                        ),
                        favoriteLines = listOf("4"),
                        favoriteStops = emptyList(),
                        favoriteStopIds = emptySet(),
                        stopSearchResults = emptyList(),
                        isLoadingStopIndex = false,
                        userLocation = null,
                        onSelectLine = { pickedLine = it },
                        onSearchStops = {},
                        onSelectStop = {},
                        onToggleFavoriteStop = {},
                        onRequestUserLocation = {},
                        onDismiss = {},
                    )
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            pickedLine = null
            style = s
            composeRule.waitForIdle()
            composeRule.onNodeWithText("18", useUnmergedTree = true).assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals("Line selection callback must fire with 18 ($s)", "18", pickedLine)
        }
    }

    @Test
    fun linePicker_embeddedInDynamicIsland_opensOnTargetTabAndCollapsesCleanly_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var expanded by mutableStateOf(true)
        var startsOnStops by mutableStateOf(false)
        var collapseSettledCount = 0

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides false) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    DynamicIslandMorphContainer(
                        isExpanded = expanded,
                        keepExpandedContentMounted = true,
                        accentTint = null,
                        isLightBasemap = false,
                        maxAvailableHeight = 800.dp,
                        maxExpandedHeightFraction = 0.88f,
                        onCollapseSettled = { collapseSettledCount++ },
                        onSwipeDismiss = { expanded = false },
                        dockContent = {},
                    ) {
                        LinePickerSheet(
                            selectedLine = "4",
                            activeLines = listOf(
                                LineSummary("4", setOf("4U"), 12),
                                LineSummary("68B", setOf("68BU"), 7),
                            ),
                            favoriteLines = listOf("4", "68B"),
                            favoriteStops = emptyList(),
                            favoriteStopIds = emptySet(),
                            stopSearchResults = emptyList(),
                            isLoadingStopIndex = false,
                            userLocation = null,
                            onSelectLine = {},
                            onSearchStops = {},
                            onSelectStop = {},
                            onDismiss = { expanded = false },
                            startsOnStops = startsOnStops,
                            embeddedInDynamicIsland = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(560.dp),
                        )
                    }
                }
            }
        }

        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            style = s
            startsOnStops = s == AppVisualStyle.MATERIAL_EXPRESSIVE
            expanded = true
            composeRule.waitForIdle()
            if (startsOnStops) {
                composeRule.onNodeWithTag("stop_search_input").assertIsDisplayed()
            } else {
                composeRule.onNodeWithTag("line_search_input").assertIsDisplayed()
            }

            composeRule.onNodeWithTag("close_line_picker_button").performClick()
            composeRule.waitForIdle()
            assertEquals("Dynamic Island must collapse cleanly ($s)", false, expanded)
        }
        assertTrue("Collapse settled callback must fire on close", collapseSettledCount >= 1)
    }

    @Test
    fun linePicker_embeddedInDynamicIslandReducedMotion_collapsesImmediately() {
        var expanded by mutableStateOf(true)
        var collapseSettled = false

        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS, darkThemeOverride = true) {
                    DynamicIslandMorphContainer(
                        isExpanded = expanded,
                        keepExpandedContentMounted = true,
                        accentTint = null,
                        isLightBasemap = false,
                        maxAvailableHeight = 800.dp,
                        maxExpandedHeightFraction = 0.88f,
                        onCollapseSettled = { collapseSettled = true },
                        onSwipeDismiss = { expanded = false },
                        dockContent = {},
                    ) {
                        LinePickerSheet(
                            selectedLine = "4",
                            activeLines = listOf(LineSummary("4", setOf("4U"), 8)),
                            stopSearchResults = emptyList(),
                            isLoadingStopIndex = false,
                            userLocation = null,
                            onSelectLine = {},
                            onSearchStops = {},
                            onSelectStop = {},
                            onDismiss = { expanded = false },
                            embeddedInDynamicIsland = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(560.dp),
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("close_line_picker_button").performClick()
        composeRule.waitForIdle()
        assertEquals(false, expanded)
        assertTrue("Reduced motion must still settle collapse", collapseSettled)
    }

    @Test
    fun onboarding_rendersAndSkipWorks_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var skipped = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    key(style) {
                        ToBusOnboardingScreen(
                            uiState = ToBusUiState(),
                            onSelectAppVisualStyle = {},
                            onSelectMapStyle = {},
                            onToggleAutoMapStyle = {},
                            onSelectRouteColorPalette = {},
                            onToggleFavoriteLine = {},
                            onEnsureLineCatalogLoaded = {},
                            onFinishOnboarding = {},
                            onSkipOnboarding = { skipped++ },
                        )
                    }
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            skipped = 0
            style = s
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("onboarding_skip_button").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals("Onboarding skip must fire once ($s)", 1, skipped)
        }
    }

    @Test
    fun settingsToggleRow_firesCallback_inBothStyles() {
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        var checked by mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    GlassToggleRow(
                        title = "Mostra fermate",
                        subtitle = "Visibili sulla mappa",
                        icon = ToBusIcons.Schedule,
                        iconAccent = Color(0xFF3B82F6),
                        checked = checked,
                        onCheckedChange = { checked = it },
                        testTag = "test_settings_toggle",
                    )
                }
            }
        }
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            val expected = !checked
            style = s
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("test_settings_toggle").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals("Settings toggle must flip state ($s)", expected, checked)
        }
    }
}
