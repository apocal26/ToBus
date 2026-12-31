package com.tobus.ui.glass

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.theme.DarkScrims
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** White status bar icons while a dialog darkens a light map, and the usual ones as soon as it is gone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DarkScrimsTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `glass dialogs count until the last one closes`() {
        var alerts by mutableStateOf(false)
        var timetable by mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                if (alerts) GlassModalDialog(onDismissRequest = {}) { Text("Avvisi") }
                if (timetable) GlassBottomSheetDialog(onDismissRequest = {}) { Text("Orari") }
            }
        }
        assertFalse(DarkScrims.anyOpen)

        alerts = true
        timetable = true
        composeRule.waitForIdle()
        assertTrue(DarkScrims.anyOpen)

        alerts = false
        composeRule.waitForIdle()
        assertTrue(DarkScrims.anyOpen)

        timetable = false
        composeRule.waitForIdle()
        assertFalse(DarkScrims.anyOpen)
    }

    @Test
    fun `the light Expressive scrim keeps the dark icons`() {
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE, darkThemeOverride = false) {
                GlassModalDialog(onDismissRequest = {}) { Text("Avvisi") }
            }
        }
        composeRule.waitForIdle()
        assertFalse(DarkScrims.anyOpen)
    }
}
