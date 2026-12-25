package com.tobus.ui

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tobus.data.model.AppLocale
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.ui.components.HiddenDebugMenuDialog
import com.tobus.ui.components.HistoricTramDebugPreviewDialog
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.viewmodel.ToBusUiState
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Close buttons in the hidden debug dialogs had Italian-only content descriptions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class DebugDialogAccessibilityTest {

    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun resetLocale() {
        AppLocale.setTestLocaleOverride(null)
    }

    @Test
    fun hiddenDebugMenuCloseButton_englishInLiquidGlass() {
        AppLocale.setTestLocaleOverride(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                HiddenDebugMenuDialog(uiState = ToBusUiState(), onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("close_debug_dialog")
            .assertContentDescriptionEquals("Close debug menu")
    }

    @Test
    fun hiddenDebugMenuCloseButton_italianInExpressive() {
        AppLocale.setTestLocaleOverride(true)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                HiddenDebugMenuDialog(uiState = ToBusUiState(), onDismiss = {})
            }
        }
        composeRule.onNodeWithTag("close_debug_dialog")
            .assertContentDescriptionEquals("Chiudi menu debug")
    }

    @Test
    fun historicTramPreviewCloseButton_englishInLiquidGlass() {
        AppLocale.setTestLocaleOverride(false)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS) {
                HistoricTramDebugPreviewDialog(
                    routeColorPalette = RouteColorPalette.TURIN_GOLD,
                    colorByDirection = true,
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("close_historic_preview_dialog")
            .assertContentDescriptionEquals("Close historic tram preview")
    }

    @Test
    fun historicTramPreviewCloseButton_italianInExpressive() {
        AppLocale.setTestLocaleOverride(true)
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE) {
                HistoricTramDebugPreviewDialog(
                    routeColorPalette = RouteColorPalette.TURIN_GOLD,
                    colorByDirection = true,
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("close_historic_preview_dialog")
            .assertContentDescriptionEquals("Chiudi anteprima tram storico")
    }
}
