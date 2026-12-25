package com.tobus.ui.glass

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h600dp-xxhdpi")
class GlassBevelTest {
    /** Seen on a real phone: three nested strokes looked like coloured bands along the edge of every window. */
    @Test
    fun `the light of the edge fades without bands`() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val view = ComposeView(activity).apply {
            setContent {
                // The outer box fills the screen, or the pane itself would be stretched
                Box {
                    Box(Modifier.size(300.dp, 400.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF111622)).glassBevel(28.dp))
                }
            }
        }
        activity.setContentView(view)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        fun grey(x: Int, y: Int) = AndroidColor.green(bitmap.getPixel(x, y))

        // From each edge inwards, and along the diagonal of the first corner
        val paths = mapOf(
            "top" to (2..80).map { grey(450, it) },
            "left" to (2..80).map { grey(it, 600) },
            "right" to (2..80).map { grey(899 - it, 600) },
            "bottom" to (2..80).map { grey(450, 1199 - it) },
            "corner" to (28..90).map { grey(it, it) },
        )
        for ((name, tones) in paths) {
            assertTrue("$name is lit: $tones", tones.first() > tones.last() + 4)
            // The old strokes jumped by up to 9 tones from one pixel to the next
            assertTrue("$name has a band: $tones", tones.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) <= 4 })
        }
        // Sides and corners are painted apart: they must meet
        for (y in 2..60) assertTrue("seam at $y", kotlin.math.abs(grey(83, y) - grey(84, y)) <= 1)
    }
}
