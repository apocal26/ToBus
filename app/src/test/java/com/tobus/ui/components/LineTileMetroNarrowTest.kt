package com.tobus.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.tobus.data.model.AppLocale
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.LineSummary
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * At 344 dp width (foldable cover / compact phone), the 3-column grid showed "Orari stim…" under METRO.
 * NATIVE graphics measures real font glyph widths across both styles and themes, IT and EN.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w344dp-h882dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LineTileMetroNarrowTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun metroScheduledLabelFits_inLiquidGlassDark_IT() =
        assertMetroLabelFits(AppVisualStyle.LIQUID_GLASS, dark = true, isItalian = true, expected = "Orari stimati")

    @Test
    fun metroScheduledLabelFits_inLiquidGlassLight_IT() =
        assertMetroLabelFits(AppVisualStyle.LIQUID_GLASS, dark = false, isItalian = true, expected = "Orari stimati")

    @Test
    fun metroScheduledLabelFits_inExpressiveDark_IT() =
        assertMetroLabelFits(AppVisualStyle.MATERIAL_EXPRESSIVE, dark = true, isItalian = true, expected = "Orari stimati")

    @Test
    fun metroScheduledLabelFits_inExpressiveLight_IT() =
        assertMetroLabelFits(AppVisualStyle.MATERIAL_EXPRESSIVE, dark = false, isItalian = true, expected = "Orari stimati")

    @Test
    fun metroScheduledLabelFits_inLiquidGlassDark_EN() =
        assertMetroLabelFits(AppVisualStyle.LIQUID_GLASS, dark = true, isItalian = false, expected = "Scheduled")

    @Test
    fun metroScheduledLabelFits_inExpressiveLight_EN() =
        assertMetroLabelFits(AppVisualStyle.MATERIAL_EXPRESSIVE, dark = false, isItalian = false, expected = "Scheduled")

    private fun assertMetroLabelFits(
        style: AppVisualStyle,
        dark: Boolean,
        isItalian: Boolean,
        expected: String,
    ) {
        AppLocale.setTestLocaleOverride(isItalian)
        val items = listOf(
            LineSummary(lineCode = "METRO", rawRouteIds = setOf("METRO"), activeVehicleCount = 0),
            LineSummary(lineCode = "4", rawRouteIds = setOf("4"), activeVehicleCount = 8),
            LineSummary(lineCode = "9", rawRouteIds = setOf("9"), activeVehicleCount = 5),
        )
        val row = LineRowItems(
            key = "metro_row",
            items = items,
            countLabels = listOf(expected, "8 tram", "5 tram"),
            isNonLiveFlags = listOf(true, false, false),
        )
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = dark) {
                Box(Modifier.width(344.dp).padding(horizontal = 20.dp)) {
                    LineTileRow(
                        row = row,
                        columnCount = 3,
                        selectedLine = "",
                        isFavoriteRow = false,
                        isInactiveRow = false,
                        starPath = Path(),
                        starOutlineStroke = Stroke(width = 2f),
                        onSelectLine = {},
                        onToggleFavorite = {},
                    )
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(expected, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val titleResults = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("METRO", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(titleResults)
        assertFalse("'METRO' is ellipsized at 344 dp ($style, dark=$dark)", titleResults.single().isLineEllipsized(0))

        val layout = results.single()
        val diag = "'$expected' ($style, dark=$dark): size=${layout.size}, " +
            "mpW=${layout.multiParagraph.maxIntrinsicWidth}, mpH=${layout.multiParagraph.height}, " +
            "overflowW=${layout.didOverflowWidth}, overflowH=${layout.didOverflowHeight}, " +
            "ellipsized=${layout.isLineEllipsized(0)}"
        assertFalse(diag, layout.isLineEllipsized(0))
        assertFalse(diag, layout.didOverflowHeight)
        assertTrue(diag, layout.size.width + 1f >= layout.multiParagraph.maxIntrinsicWidth)
    }
}
