package com.tobus.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tobus.ui.map.DetachedLocationIslandButton
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.theme.ToBusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The island beside the line says whether the location is on, also to a screen reader, in both styles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationIslandTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `turns on and off in Liquid Glass`() = turnsOnAndOff(AppVisualStyle.LIQUID_GLASS)

    @Test
    fun `turns on and off in Expressive`() = turnsOnAndOff(AppVisualStyle.MATERIAL_EXPRESSIVE)

    private fun turnsOnAndOff(style: AppVisualStyle) {
        var isOn by mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = style) {
                DetachedLocationIslandButton(isOn = isOn, isLocating = false, isLightBasemap = false, onClick = { isOn = !isOn })
            }
        }
        val island = composeRule.onNodeWithTag("user_location_button")
        island.assertHeightIsAtLeast(48.dp).assertIsOff().performClick()
        composeRule.waitForIdle()
        island.assertIsOn().performClick()
        composeRule.waitForIdle()
        island.assertIsOff()
    }
}
