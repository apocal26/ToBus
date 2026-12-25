package com.tobus.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RouteColorPalette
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
        // By position: for screen readers, and so for tests, the row is a single picture without options
        for (i in MapStyle.entries.indices) {
            compose.onNodeWithTag("map_style_previews").performTouchInput { click(Offset(width * (i + 0.5f) / 4f, height / 2f)) }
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
