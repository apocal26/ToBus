package com.tobus.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An empty stop card must not claim "no arrivals" when nothing could be read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class StopCardOfflineMessageTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun emptyCardTellsNoDeparturesFromNoDataInBothStyles() {
        var unreachable by mutableStateOf(false)
        var style by mutableStateOf(AppVisualStyle.LIQUID_GLASS)
        composeRule.setContent {
            CompositionLocalProvider(LocalToBusReducedMotion provides true) {
                ToBusTheme(visualStyle = style, darkThemeOverride = true) {
                    SelectedStopArrivalsCard(
                        stop = TransitStop("1041", "1949", "D'Azeglio", 45.05958, 7.68749, directionId = 0),
                        terminusName = "D'Azeglio Cap",
                        selectedLine = "9",
                        arrivals = emptyList(),
                        isLoading = false,
                        isFavorite = true,
                        isLightBasemap = false,
                        nowMillis = 1_798_185_600_000L,
                        colorByDirection = true,
                        onToggleFavorite = {},
                        onRefresh = {},
                        onArrivalTap = { _, _ -> },
                        onClose = {},
                        areFeedsUnreachable = unreachable,
                    )
                }
            }
        }
        val none = "Nessun passaggio imminente rilevato per questa fermata."
        val unknown = "Dati in tempo reale non raggiungibili: potrebbero esserci passaggi non mostrati."
        for (s in listOf(AppVisualStyle.LIQUID_GLASS, AppVisualStyle.MATERIAL_EXPRESSIVE)) {
            style = s
            unreachable = false
            composeRule.waitForIdle()
            composeRule.onNodeWithText(none).assertIsDisplayed()
            unreachable = true
            composeRule.waitForIdle()
            composeRule.onNodeWithText(none).assertDoesNotExist()
            composeRule.onNodeWithText(unknown).assertIsDisplayed()
        }
    }

    /** The shelter beside the message leaves its place to the timetables on a short card, and never stands at a metro station. */
    @Test
    fun theShelterStandsOnlyWhereItBelongs() {
        var height by mutableStateOf(320.dp)
        var stop by mutableStateOf(TransitStop("1041", "1949", "D'Azeglio", 45.05958, 7.68749, directionId = 0))
        composeRule.setContent {
            ToBusTheme(visualStyle = AppVisualStyle.LIQUID_GLASS, darkThemeOverride = true) {
                SelectedStopArrivalsCard(
                    stop = stop,
                    terminusName = "",
                    selectedLine = "9",
                    arrivals = emptyList(),
                    isLoading = false,
                    isFavorite = false,
                    isLightBasemap = false,
                    nowMillis = 1_798_185_600_000L,
                    colorByDirection = true,
                    onToggleFavorite = {},
                    onRefresh = {},
                    onArrivalTap = { _, _ -> },
                    onClose = {},
                    maxScrollHeight = height,
                )
            }
        }
        composeRule.onNodeWithTag("empty_stop_shelter").assertIsDisplayed().performTouchInput { click() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Nessun passaggio", substring = true).assertIsDisplayed()

        height = 150.dp
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("empty_stop_shelter").assertDoesNotExist()

        height = 320.dp
        stop = TransitStop("8210", "8210", "Porta Nuova", 45.0622, 7.6785, directionId = 0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("empty_stop_shelter").assertDoesNotExist()
    }
}
