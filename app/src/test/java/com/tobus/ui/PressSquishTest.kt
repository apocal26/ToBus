package com.tobus.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.settings.NotifyAlertCategoriesChecklist
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** In Material Expressive the boxes of the notification types had no effect: the glass sheen is only for the other style. */
    @Test
    fun `the notification types answer to the finger in both styles`() {
        lateinit var root: android.view.View
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        composeRule.setContent {
            root = LocalView.current
            ToBusTheme(visualStyle = style, darkThemeOverride = false) {
                NotifyAlertCategoriesChecklist(ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES, {}, {})
            }
        }
        fun picture(): Bitmap = composeRule.runOnIdle {
            Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
        }
        for (tried in AppVisualStyle.entries) {
            style = tried
            for (tag in listOf("notify_cat_all", "notify_cat_critical")) {
                val still = picture()
                composeRule.onNodeWithTag(tag).performTouchInput { down(center) }
                composeRule.waitForIdle()
                assertFalse("$tag, $tried", still.sameAs(picture()))
                composeRule.onNodeWithTag(tag).performTouchInput { cancel() }
                composeRule.waitForIdle()
            }
        }
    }
}
