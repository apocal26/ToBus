package com.tobus.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.ui.glass.PressScale
import com.tobus.ui.glass.pressSquish
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PressSquishTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Until 25/12/2026 the line tiles and the stop rows did not move at all under the finger. */
    @Test
    fun `a held row shrinks and comes back even if the finger slides away`() {
        lateinit var root: android.view.View
        composeRule.setContent {
            root = LocalView.current
            ToBusTheme {
                Box(
                    Modifier
                        .size(100.dp)
                        .testTag("tile")
                        .clickable(interactionSource = null, indication = pressSquish(PressScale.TILE)) {}
                        .background(Color.Red),
                )
            }
        }
        // Colour of the tile's left edge: background shows through only while it is smaller
        fun edge(): Int {
            val tile = composeRule.onNodeWithTag("tile").fetchSemanticsNode().boundsInRoot
            return composeRule.runOnIdle {
                val picture = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                root.draw(Canvas(picture))
                picture.getPixel(tile.left.toInt(), tile.center.y.toInt())
            }
        }
        val red = android.graphics.Color.RED

        assertEquals(red, edge())
        composeRule.onNodeWithTag("tile").performTouchInput { down(center) }
        composeRule.waitForIdle()
        assertNotEquals("held", red, edge())
        composeRule.onNodeWithTag("tile").performTouchInput { cancel() }
        composeRule.waitForIdle()
        assertEquals("released", red, edge())
    }
}
