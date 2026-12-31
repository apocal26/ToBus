package com.tobus.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The ticket on a 360 dp phone with 1.3x text (seen on 25/12): the subtitle took the whole row and the time was
 * written one digit per line. NATIVE graphics because the test needs real text widths.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TurinBoardingPassCardTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun `printed texts stay whole on a narrow ticket in Expressive`() =
        assertTextsAreWhole(AppVisualStyle.MATERIAL_EXPRESSIVE)

    @Test
    fun `printed texts stay whole on a narrow ticket in Liquid Glass`() =
        assertTextsAreWhole(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `zero notch shape returns native Outline Rounded and nonzero keeps Generic`() {
        val density = Density(2f)
        val size = androidx.compose.ui.geometry.Size(600f, 340f)
        val flat = TurinTicketShape(cornerRadius = 22.dp, notchRadius = 0.dp)
            .createOutline(size, androidx.compose.ui.unit.LayoutDirection.Ltr, density)
        assertTrue("Expected Outline.Rounded when notchRadius is 0.dp, got $flat", flat is androidx.compose.ui.graphics.Outline.Rounded)

        val notched = TurinTicketShape(cornerRadius = 22.dp, notchRadius = 10.dp)
            .createOutline(size, androidx.compose.ui.unit.LayoutDirection.Ltr, density)
        assertTrue("Expected Outline.Generic when notchRadius > 0.dp, got $notched", notched is androidx.compose.ui.graphics.Outline.Generic)

        val flatBounds = buildTurinTicketPath(size, cornerRadiusPx = 44f, notchRadiusPx = 0f, perforationFraction = 0.7f).getBounds()
        assertEquals(0f, flatBounds.left, 0.5f)
        assertEquals(0f, flatBounds.top, 0.5f)
        assertEquals(600f, flatBounds.right, 0.5f)
        assertEquals(340f, flatBounds.bottom, 0.5f)
    }

    @Test
    fun `on the road the last line chosen is nearest to the edge and they keep their distance`() {
        assertEquals(emptyList<Float>(), cardRoadStops(emptyList(), gap = 26f))
        assertEquals(listOf(57f), cardRoadStops(listOf(57f), gap = 26f))
        // A bus chosen first, then a tram: the bus is ahead, its tail 26 before the front of the tram
        assertEquals(listOf(57f + 26f + 47f, 57f), cardRoadStops(listOf(47f, 57f), gap = 26f))
    }

    private fun assertTextsAreWhole(style: AppVisualStyle) {
        composeRule.setContent {
            ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.3f)) {
                    Box(Modifier.width(284.dp)) {
                        TurinBoardingPassCard(
                            visualStyle = style,
                            routePalette = RouteColorPalette.entries.first(),
                            favoriteLines = listOf("35"),
                            nowMillis = 1_798_160_040_000L, // 25/12/2026 01:54 in Turin
                            showInsertCue = true,
                            enableTouchTilt = false,
                        )
                    }
                }
            }
        }
        listOf("01:54", "▲ INSERISCI", "ToBus").forEach { text ->
            val layout = layoutOf(text)
            assertEquals("lines of $text", 1, layout.lineCount)
            assertFalse("$text ends with dots", layout.isLineEllipsized(0))
            assertTrue("$text is cut", layout.getLineRight(0) <= layout.size.width)
        }
        composeRule.onNodeWithText("TORINO", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }
}
