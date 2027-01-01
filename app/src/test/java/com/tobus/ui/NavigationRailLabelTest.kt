package com.tobus.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import com.tobus.ui.map.AppDestination
import com.tobus.app.GlassNavigationRail
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real text metrics are needed here, hence the native graphics mode. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "it-w1280dp-h800dp-xhdpi")
class NavigationRailLabelTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tabletRailShowsItsLabelsInFullInBothStyles() {
        val style = mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        composeRule.setContent {
            ToBusTheme(visualStyle = style.value) {
                GlassNavigationRail(selected = AppDestination.MAP, onSelect = {})
            }
        }
        AppVisualStyle.entries.forEach { current ->
            style.value = current
            composeRule.waitForIdle()
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText("Impostazioni", useUnmergedTree = true)
                .fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertTrue(layouts.isNotEmpty())
            assertFalse("Label cut in $current", layouts.first().isLineEllipsized(0))
        }
    }
}
