package com.tobus.widget

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.UserWidgetSettings
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sign and the shelter of the app, drawn as pictures for the widgets: whole, and small enough for an update. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "xxhdpi")
class WidgetMiniaturesTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun Bitmap.inkedShare(xs: IntRange = 0 until width, ys: IntRange = 0 until height): Float {
        val all = ys.flatMap { y -> xs.map { x -> getPixel(x, y) } }
        return all.count { Color.alpha(it) > 60 } / all.size.toFloat()
    }

    @Test
    fun signAndShelter_areDrawnWholeInBothStylesAndThemes() {
        for (style in AppVisualStyle.entries) for (isDark in listOf(true, false)) {
            val settings = UserWidgetSettings(appVisualStyle = style)
            val pictures = listOf(
                "sign" to WidgetMiniatures.stopSign(context, settings, isDark, useSecondaryAccent = true, isMetro = false),
                "metro" to WidgetMiniatures.stopSign(context, settings, isDark, useSecondaryAccent = false, isMetro = true),
                "shelter" to WidgetMiniatures.shelter(context, settings, isDark),
                "barrier" to WidgetMiniatures.detourBarrier(context, settings, isDark),
            )
            for ((name, picture) in pictures) {
                val where = "$style dark=$isDark $name"
                assertTrue("$where is empty", picture.inkedShare() > 0.2f)
                assertTrue("$where is cut on the right", picture.inkedShare(xs = picture.width - 1 until picture.width) < 0.02f)
                assertTrue("$where is cut on the left", picture.inkedShare(xs = 0..0) < 0.02f)
                assertTrue("$where is cut above", picture.inkedShare(ys = 0..0) < 0.02f)
                assertTrue("$where weighs too much", picture.byteCount < 300_000)
            }
        }
    }
}
