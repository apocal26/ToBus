package com.tobus.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.transit.LineSummary
import com.tobus.ui.linepicker.FavoriteLineCard
import com.tobus.ui.linepicker.FavoriteLineCardMinWidth
import com.tobus.ui.linepicker.LineTileGap
import com.tobus.ui.linepicker.LineTileSize
import com.tobus.ui.linepicker.LineTilesRow
import com.tobus.ui.linepicker.lineTileRows
import com.tobus.ui.linepicker.lineTileUi
import com.tobus.ui.linepicker.rememberLineTileStyle
import com.tobus.ui.linepicker.rememberLineTileWidth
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
 * At 344 dp width (foldable cover / compact phone), the 3-column grid showed "Orari stim…" under METRO. The metro now takes
 * two of the four columns, or a card among the favourites: its words must fit in both.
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
        val metro = lineTileUi(LineSummary("METRO", setOf("METRO"), 0), areCountsUnavailable = false)
        val trams = listOf("4", "9").map { lineTileUi(LineSummary(it, setOf(it), 8), areCountsUnavailable = false) }
        val suburban = lineTileUi(LineSummary("3432", setOf("3432"), 1), areCountsUnavailable = false)
        var showsCard by mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = dark) {
                // 16 dp from the edge of the screen to the pop-up, and 16 dp inside it
                Box(Modifier.width(344.dp).padding(horizontal = 32.dp)) {
                    val tileStyle = rememberLineTileStyle()
                    if (showsCard) {
                        // The narrowest card the grid ever makes, for the line on the map too
                        Column {
                            listOf(metro, suburban).forEach { tile ->
                                FavoriteLineCard(
                                    tile = tile,
                                    isSelected = true,
                                    isFavorite = true,
                                    isEditing = false,
                                    isBeingMoved = false,
                                    orderNumber = null,
                                    style = tileStyle,
                                    onClick = {},
                                    onLongClick = null,
                                    onToggleFavorite = {},
                                    modifier = Modifier.width(FavoriteLineCardMinWidth),
                                )
                            }
                        }
                    } else {
                        val density = LocalDensity.current
                        val rowWidth = with(density) { 280.dp.roundToPx() }
                        val gap = with(density) { LineTileGap.roundToPx() }
                        val widthOf = rememberLineTileWidth(LineTileSize.MEDIUM, tileStyle)
                        LineTilesRow(
                            row = lineTileRows("rail", listOf(metro) + trams, rowWidth, gap, widthOf).first(),
                            size = LineTileSize.MEDIUM,
                            selectedLine = "",
                            favoriteCodes = emptySet(),
                            isEditing = false,
                            isResting = false,
                            style = tileStyle,
                            onSelectLine = {},
                            onToggleFavorite = {},
                        )
                    }
                }
            }
        }
        assertFits("Metro", "tile, $style, dark=$dark")
        showsCard = true
        composeRule.waitForIdle()
        assertFits("Metro", "card, $style, dark=$dark")
        assertFits(expected, "card, $style, dark=$dark")
        assertFits("3432", "card, $style, dark=$dark")
    }

    private fun assertFits(text: String, where: String) {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val layout = results.single()
        val diag = "'$text' ($where): size=${layout.size}, mpW=${layout.multiParagraph.maxIntrinsicWidth}, " +
            "ellipsized=${layout.isLineEllipsized(0)}"
        assertFalse(diag, layout.isLineEllipsized(0))
        assertFalse(diag, layout.didOverflowHeight)
        assertTrue(diag, layout.size.width + 1f >= layout.multiParagraph.maxIntrinsicWidth)
    }
}
