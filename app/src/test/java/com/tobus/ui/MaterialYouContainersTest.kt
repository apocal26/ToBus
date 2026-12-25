package com.tobus.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentEmeraldLightMode
import com.tobus.ui.theme.withContainersOnThemeSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Colours read from Android 16 (`cmd overlay lookup android android:color/system_*`) with the grey and the green palette. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaterialYouContainersTest {

    private val greyLight = lightColorScheme(
        primary = Color(0xFF000000), primaryContainer = Color(0xFF3B3B3B), onPrimaryContainer = Color.White,
        tertiary = Color(0xFF3B3B3B), tertiaryContainer = Color(0xFF747474), onTertiaryContainer = Color.White,
        secondary = Color(0xFF5E5E5E), secondaryContainer = Color(0xFFD4D4D4), onSecondaryContainer = Color(0xFF1B1B1B),
    )
    private val greyDark = darkColorScheme(
        primary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFD4D4D4), onPrimaryContainer = Color.Black,
        tertiary = Color(0xFFE2E2E2), tertiaryContainer = Color(0xFF919191), onTertiaryContainer = Color.Black,
        secondary = Color(0xFFC6C6C6), secondaryContainer = Color(0xFF474747), onSecondaryContainer = Color(0xFFE2E2E2),
    )

    private fun contrast(ink: Color, ground: Color) = ColorUtils.calculateContrast(ink.toArgb(), ground.toArgb())

    private fun assertReadable(scheme: ColorScheme, liveGreen: Color) {
        assertTrue("refresh ring", contrast(scheme.primary, scheme.primaryContainer) >= 4.5)
        assertTrue("text on primary", contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
        assertTrue("text on tertiary", contrast(scheme.onTertiaryContainer, scheme.tertiaryContainer) >= 4.5)
        assertTrue("live dot on favourite line", contrast(liveGreen, scheme.tertiaryContainer) >= 3.0)
    }

    @Test
    fun `grey palette stays readable in both themes`() {
        assertReadable(greyLight.withContainersOnThemeSide(isDark = false), AccentEmeraldLightMode)
        assertReadable(greyDark.withContainersOnThemeSide(isDark = true), AccentEmerald)
    }

    @Test
    fun `containers already on the right side are not touched`() {
        assertEquals(greyLight.secondaryContainer, greyLight.withContainersOnThemeSide(isDark = false).secondaryContainer)
        val green = lightColorScheme(
            primary = Color(0xFF3C6939), primaryContainer = Color(0xFFBDF0B4),
            secondaryContainer = Color(0xFFD7E8CF), tertiaryContainer = Color(0xFFBCEBF1),
        )
        assertEquals(green.toString(), green.withContainersOnThemeSide(isDark = false).toString())
    }
}
