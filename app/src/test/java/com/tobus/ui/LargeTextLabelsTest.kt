package com.tobus.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tobus.AppDestination
import com.tobus.FloatingGlassBottomBarContent
import com.tobus.data.model.AppLocale
import com.tobus.data.model.AppVisualStyle
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.screens.AppVisualStylePickerSection
import com.tobus.ui.theme.ToBusTheme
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
        assertSettingsLabelHasRoom(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `bottom bar label does not touch its pill in Expressive`() =
        assertSettingsLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE)

    /** Seen on 26/12/2026: the last letter was cut on a 411 dp phone. */
    @Test
    @Config(qualifiers = "w411dp-h914dp-xxhdpi")
    fun `bottom bar label fits its pill with very large text`() =
        assertSettingsLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.5f)

    @Test
    fun `bottom bar label fits its pill with very large text on a narrow phone`() =
        assertSettingsLabelHasRoom(AppVisualStyle.MATERIAL_EXPRESSIVE, fontScale = 1.5f)

    private fun assertSettingsLabelHasRoom(style: AppVisualStyle, fontScale: Float = 1.3f) {
        setLargeTextContent(style, fontScale) {
            FloatingGlassBottomBarContent(selected = AppDestination.WIDGET, onSelect = {})
        }
        val pill = composeRule.onNodeWithTag("nav_${AppDestination.WIDGET.route}", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val label = composeRule.onNodeWithText("Impostazioni", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val room = pill.right - label.right
        assertTrue("room after the label: $room", room >= 6.dp)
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
