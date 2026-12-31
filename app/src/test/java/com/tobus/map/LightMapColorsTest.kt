package com.tobus.map

import androidx.core.graphics.ColorUtils
import com.tobus.data.model.settings.RouteColorPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LightMapColorsTest {
    private val lightMap = 0xFFF2F3F0.toInt()

    @Test
    fun `dark maps keep the colours of 1_1_0`() {
        RouteColorPalette.entries.forEach {
            assertEquals(it.id, it.primaryArgb, it.lineArgb(0, isDarkBasemap = true))
            assertEquals(it.id, it.secondaryArgb, it.lineArgb(1, isDarkBasemap = true))
        }
    }

    @Test
    fun `on light maps every colour stands out more than before`() {
        RouteColorPalette.entries.forEach { palette ->
            listOf(0 to palette.primaryArgb, 1 to palette.secondaryArgb).forEach { (direction, before) ->
                val now = ColorUtils.calculateContrast(palette.lineArgb(direction, isDarkBasemap = false), lightMap)
                assertTrue("${palette.id} $direction: $now", now > ColorUtils.calculateContrast(before, lightMap) && now >= 1.9)
            }
        }
    }

    @Test
    fun `the arrow is readable on every marker`() {
        RouteColorPalette.entries.forEach { palette ->
            for (direction in 0..1) for (isDark in listOf(true, false)) {
                val fill = palette.lineArgb(direction, isDark)
                val contrast = ColorUtils.calculateContrast(readableInkOn(fill), fill)
                assertTrue("${palette.id} $direction $isDark: $contrast", contrast >= 4.0)
            }
        }
    }
}
