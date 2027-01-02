package com.tobus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.ui.map.LineFleetSummary
import com.tobus.ui.map.LineSelectorPillContent
import com.tobus.ui.map.MapScreenTopBar
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The line status on a 360 dp phone with 1.3x text (seen on 25/12): "Nessun tram" was cut to "Ness…" in both styles.
 * NATIVE graphics because the test needs real text widths.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapScreenTopBarNarrowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun `large text uses the short status in Expressive`() =
        assertStatus(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.6f, widthDp = 360, expected = "0 tram")

    @Test
    fun `large text uses the short status in Liquid Glass`() =
        assertStatus(AppVisualStyle.LIQUID_GLASS, fontScale = 1.6f, widthDp = 320, expected = "0 tram")

    // At 1.3x it was short too, until the refresh button left its room to the line (31/12/2026)
    @Test
    fun `without the refresh button the full status fits at 1_3x`() =
        assertStatus(AppVisualStyle.LIQUID_GLASS, fontScale = 1.3f, widthDp = 360, expected = "Nessun tram")

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `the full status stays where it fits`() =
        assertStatus(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1f, widthDp = 411, expected = "Nessun tram")

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `no trams is not claimed while GTT and BusOne do not answer`() = assertStatus(
        AppVisualStyle.LIQUID_GLASS, fontScale = 1f, widthDp = 411, expected = "Dati assenti",
        sources = listOf("mato_live" to true, "gtt_official" to false, "busone_proxy" to false),
    )

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `one official feed that answers is enough to claim it`() = assertStatus(
        AppVisualStyle.LIQUID_GLASS, fontScale = 1f, widthDp = 411, expected = "Nessun tram",
        sources = listOf("mato_live" to true, "gtt_official" to true, "busone_proxy" to false),
    )

    @Test
    fun `compact top bar hides line pill and shows inspector line badge only while inspecting`() {
        var inspectorBadgeClicks = 0
        var isInspecting by androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS, darkThemeOverride = true) {
                Box(Modifier.width(360.dp)) {
                    MapScreenTopBar(
                        uiState = ToBusUiState(
                            settings = UserWidgetSettings(selectedLine = "68B"),
                            isLoadingFeed = false,
                        ),
                        isForegroundActive = true,
                        isLightBasemap = false,
                        isWideScreen = false,
                        isInspectingCard = isInspecting,
                        activeReliableCount = 6,
                        depotCount = 0,
                        offRouteCount = 0,
                        staleOrStuckCount = 0,
                        directionTermini = mapOf(0 to "Cafasso", 1 to "Frejus"),
                        focusedDirectionFilter = null,
                        onCycleDirectionFilter = {},
                        onOpenLinePicker = { inspectorBadgeClicks++ },
                        onSelectLine = {},
                        onOpenAlertsDialog = {},
                        onUserLocationTap = {},
                        onOpenFavoriteStop = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("open_line_picker_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("stop_search_chip").assertDoesNotExist()
        composeRule.onNodeWithTag("inspector_active_line_badge").assertDoesNotExist()
        composeRule.onNodeWithTag("direction_focus_chip").assertIsDisplayed()
        composeRule.onNodeWithText("Cafasso", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Frejus", useUnmergedTree = true).assertIsDisplayed()
        // On a phone the settings are up here and the location is the island beside the line
        composeRule.onNodeWithTag("nav_widget_studio_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("user_location_button").assertDoesNotExist()

        composeRule.runOnIdle { isInspecting = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inspector_active_line_badge").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(1, inspectorBadgeClicks)
    }

    @Test
    fun `the update ring is there for a followed line and not before one is chosen`() {
        var line by androidx.compose.runtime.mutableStateOf("9")
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS, darkThemeOverride = true) {
                LineSelectorPillContent(
                    uiState = ToBusUiState(settings = UserWidgetSettings(selectedLine = line), isLoadingFeed = false),
                    fleetSummary = LineFleetSummary(4, 0, 0, 0),
                    showSourceCount = false,
                    onOpenLinePicker = {},
                    onSelectLine = {},
                    modifier = Modifier.width(212.dp).height(52.dp),
                )
            }
        }
        composeRule.onNodeWithTag("update_ring", useUnmergedTree = true).assertIsDisplayed()
        composeRule.runOnIdle { line = "" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("update_ring", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun assertStatus(
        style: AppVisualStyle,
        fontScale: Float,
        widthDp: Int,
        expected: String,
        sources: List<Pair<String, Boolean>> = emptyList(),
    ) {
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                    Box(Modifier.width(widthDp.dp)) {
                        MapScreenTopBar(
                            uiState = ToBusUiState(
                                settings = UserWidgetSettings(selectedLine = "9"),
                                isLoadingFeed = false,
                                sourceStatuses = sources.map { (id, online) -> DataSourceStatus(id, id, online, 0L, 0, "") },
                            ),
                            isForegroundActive = true,
                            isLightBasemap = false,
                            isWideScreen = true,
                            activeReliableCount = 0,
                            depotCount = 0,
                            offRouteCount = 0,
                            staleOrStuckCount = 0,
                            directionTermini = emptyMap(),
                            focusedDirectionFilter = null,
                            onCycleDirectionFilter = {},
                            onOpenLinePicker = {},
                            onSelectLine = {},
                            onOpenAlertsDialog = {},
                            onUserLocationTap = {},
                            onOpenFavoriteStop = {},
                        )
                    }
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(expected, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        assertFalse("$expected ends with dots", results.single().isLineEllipsized(0))
    }
}
