package com.tobus.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.settings.MapStylePreviews
import com.tobus.ui.settings.previewRoute
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MapStylePreviewsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun tapEach(look: AppVisualStyle) {
        val chosen = mutableListOf<MapStyle>()
        compose.setContent {
            ToBusTheme(visualStyle = look) { MapStylePreviews(MapStyle.DARK, RouteColorPalette.TURIN_GOLD, { chosen += it }) }
        }
        // Touching the picture, not its name
        for (i in MapStyle.entries.indices) {
            compose.onNodeWithTag("map_style_$i").performTouchInput { click(Offset(width / 2f, height * 0.4f)) }
        }
        compose.waitForIdle()
        assertEquals(MapStyle.entries.toList(), chosen)
    }

    @Test
    fun eachPictureChoosesItsStyle_glass() = tapEach(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun eachPictureChoosesItsStyle_expressive() = tapEach(AppVisualStyle.MATERIAL_EXPRESSIVE)

    /** On phone and tablet the line enters from one side of the box and leaves from the other, over its own street. */
    @Test
    fun theLineCrossesTheWholePreview() {
        for (box in listOf(Size(220f, 168f), Size(480f, 168f), Size(700f, 128f))) {
            val line = previewRoute(box).getBounds()
            assertTrue("$box $line", line.left <= 0f && line.right >= box.width)
        }
    }
}
