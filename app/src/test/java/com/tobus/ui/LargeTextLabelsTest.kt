package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tobus.AppDestination
import com.tobus.DetachedSettingsIslandGap
import com.tobus.SettingsReturnToMapPillContent
import com.tobus.computeCompactDockHeight
import com.tobus.computeMapLineDockWidth
import com.tobus.computeSettingsReturnPillWidth
import com.tobus.data.model.AppLocale
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.UserWidgetSettings
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.screens.AppVisualStylePickerSection
import com.tobus.ui.screens.CompactDynamicIslandDockAndInspector
import com.tobus.ui.screens.LineFleetSummary
import com.tobus.ui.screens.MapFleetSnapshot
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Labels on a 360 dp phone with 1.3x text (seen on 25/12). NATIVE graphics because it needs real text widths. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeTextLabelsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun `bottom bar label does not touch its pill in Liquid Glass`() =
        assertSettingsReturnLabelHasRoom(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `bottom bar label does not touch its pill in Expressive`() =
        assertSettingsReturnLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE)

    /** Seen on 26/12/2026: the last letter was cut on a 411 dp phone. */
    @Test
    @Config(qualifiers = "w411dp-h914dp-xxhdpi")
    fun `bottom bar label fits its pill with very large text`() =
        assertSettingsReturnLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.5f, screenWidthDp = 411)

    @Test
    fun `bottom bar label fits its pill with very large text on a narrow phone`() =
        assertSettingsReturnLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.5f, screenWidthDp = 360)

    @Test
    fun `dock width formulas never throw on ultra-narrow foldable cover screens`() {
        for (widthDp in listOf(0, 180, 240, 280, 320, 360, 411, 640)) {
            for (scale in listOf(0.85f, 1.0f, 1.3f, 1.4f, 1.5f)) {
                val mapW = computeMapLineDockWidth(widthDp.dp, scale)
                val settingsW = computeSettingsReturnPillWidth(scale, widthDp.dp)
                val height = computeCompactDockHeight(scale)
                assertTrue("mapW positive for $widthDp/$scale", mapW >= 140.dp)
                assertTrue("settingsW positive for $widthDp/$scale", settingsW >= 112.dp)
                assertTrue("dock height >= 52dp for $scale", height >= 52.dp)
                if (widthDp >= 320) {
                    assertTrue(
                        "Map dock pair ($mapW + $height + $DetachedSettingsIslandGap) must fit inside $widthDp dp",
                        mapW + height + DetachedSettingsIslandGap <= widthDp.dp - 24.dp,
                    )
                }
            }
        }
    }

    @Test
    fun `map two-island dock fits cleanly at 360dp with 1_3x text in Liquid Glass`() =
        assertMapTwoIslandDockFits(AppVisualStyle.LIQUID_GLASS, fontScale = 1.3f)

    @Test
    fun `map two-island dock fits cleanly at 360dp with 1_3x text in Expressive`() =
        assertMapTwoIslandDockFits(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.3f)

    @Test
    fun `map two-island dock fits cleanly at 360dp with 1_4x text in Liquid Glass`() =
        assertMapTwoIslandDockFits(AppVisualStyle.LIQUID_GLASS, fontScale = 1.4f)

    @Test
    fun `map two-island dock fits cleanly at 360dp with 1_4x text in Expressive`() =
        assertMapTwoIslandDockFits(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.4f)

    private fun assertMapTwoIslandDockFits(style: AppVisualStyle, fontScale: Float) {
        setLargeTextContent(style, fontScale) {
            Box(Modifier.width(360.dp)) {
                CompactDynamicIslandDockAndInspector(
                    uiState = ToBusUiState(
                        settings = UserWidgetSettings(selectedLine = "68B"),
                        favoriteLines = listOf("68B", "4", "15"),
                        isLoadingFeed = false,
                    ),
                    fleetSnapshot = MapFleetSnapshot(summary = LineFleetSummary(activeReliableCount = 12)),
                    isMapTabActive = true,
                    isLightBasemap = false,
                    isFollowingSelectedBus = false,
                    showSourceCount = false,
                    maxAvailableHeight = 640.dp,
                    onSelectDestination = {},
                    onOpenLinePicker = {},
                    onOpenStopSearch = {},
                    onRecenterBus = {},
                    onCloseBus = {},
                    onSwitchToLine = {},
                    onToggleFavoriteStop = {},
                    onRefreshStopArrivals = {},
                    onFocusArrivalBus = { _, _ -> },
                    onQuickAlertLineClick = {},
                    onCloseStop = {},
                )
            }
        }
        val linePill = composeRule.onNodeWithTag("open_line_picker_pill", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val searchBtn = composeRule.onNodeWithTag("dock_stop_search_button", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val settingsBtn = composeRule.onNodeWithTag("nav_${AppDestination.WIDGET.route}", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("Search button must sit to the right of line zone", searchBtn.left >= linePill.right - 2.dp)
        assertTrue("Detached settings circle must be physically separated from search button", settingsBtn.left > searchBtn.right)
        assertTrue("Settings circle must fit within 360dp screen", settingsBtn.right <= 360.dp)
    }

    private fun assertSettingsReturnLabelHasRoom(
        style: AppVisualStyle,
        fontScale: Float = 1.3f,
        screenWidthDp: Int = 360,
    ) {
        setLargeTextContent(style, fontScale) {
            val pillWidth = computeSettingsReturnPillWidth(fontScale, screenWidthDp.dp)
            Box(Modifier.width(pillWidth).height(60.dp)) {
                SettingsReturnToMapPillContent(onReturnToMap = {})
            }
        }
        val pill = composeRule.onNodeWithTag("nav_${AppDestination.MAP.route}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val label = composeRule.onNodeWithText("Mappa", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val room = pill.right - label.right
        assertTrue("room after the label: $room", room >= 6.dp)
        assertNotEllipsized("Mappa")
    }

    @Test
    fun `action card title wraps instead of ending with dots`() {
        val title = "Avvisi di arrivo alla fermata"
        setLargeTextContent(AppVisualStyle.MATERIAL_EXPRESSIVE) {
            Box(Modifier.width(300.dp)) {
                ExpressiveActionCard(title = title, subtitle = "", icon = ToBusIcons.NotificationsActive, onClick = {})
            }
        }
        assertNotEllipsized(title)
    }

    @Test
    fun `app style names are readable in full in Liquid Glass`() = assertStyleNamesFit(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `app style names are readable in full in Expressive`() =
        assertStyleNamesFit(AppVisualStyle.MATERIAL_EXPRESSIVE)

    /** Seen on a portrait tablet: "Material Expressi…" in the settings card. */
    private fun assertStyleNamesFit(style: AppVisualStyle) {
        setLargeTextContent(style) {
            Box(Modifier.width(300.dp)) {
                AppVisualStylePickerSection(selected = style, onSelect = {}, isDarkTheme = true)
            }
        }
        listOf("Liquid Glass", "Material Expressive").forEach { assertNotEllipsized(it) }
    }

    private fun assertNotEllipsized(text: String) {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val layout = results.single()
        assertFalse("\"$text\" ends with dots", layout.isLineEllipsized(layout.lineCount - 1))
    }

    private fun setLargeTextContent(style: AppVisualStyle, fontScale: Float = 1.3f, content: @Composable () -> Unit) {
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = fontScale), content = content)
            }
        }
    }
}
