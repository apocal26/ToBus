package com.tobus.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tobus.core.AppLocale
import com.tobus.data.model.transit.LineSummary
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.widgetconfig.WidgetLinePickerSheet
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * First start without a connection: the only line known is the metro, which the app adds by itself. The pickers must
 * say that the list could not be loaded and offer a retry, not present the metro as the whole network.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class LinePickerOfflineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val metro = LineSummary("METRO", setOf("METRO", "M1", "M1U"), 0)

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun `line picker offers a retry, then fills when the lines arrive`() {
        var lines by mutableStateOf(listOf(metro))
        var retries = 0
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "",
                    activeLines = lines,
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onRetryLoadLines = { retries += 1 },
                    onDismiss = {},
                    isInitialSetup = true,
                )
            }
        }
        composeRule.onNodeWithText("1 linee GTT disponibili", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Elenco linee non disponibile").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_load_lines_button").performClick()
        assertEquals(1, retries)

        lines = listOf(metro, LineSummary("4", setOf("4U"), 0), LineSummary("10", setOf("10U"), 0))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("line_tile_4").assertIsDisplayed()
        composeRule.onNodeWithTag("line_tile_METRO").assertIsDisplayed()
        composeRule.onNodeWithTag("retry_load_lines_button").assertDoesNotExist()
    }

    /** At night only the metro can be left: it is always counted, because it has no live vehicles to count. */
    @Test
    fun `one active line is written in the singular`() {
        val lines = listOf(metro, LineSummary("4", setOf("4U"), 0), LineSummary("10", setOf("10U"), 0))
        var firstSetup by mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme {
                LinePickerSheet(
                    selectedLine = "",
                    activeLines = lines,
                    stopSearchResults = emptyList(),
                    isLoadingStopIndex = false,
                    userLocation = null,
                    onSelectLine = {},
                    onSearchStops = {},
                    onSelectStop = {},
                    onDismiss = {},
                    isInitialSetup = firstSetup,
                )
            }
        }
        composeRule.onNodeWithText("1 linea attiva ora su Torino").assertIsDisplayed()
        firstSetup = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1 linea attiva ora").assertIsDisplayed()
    }

    @Test
    fun `widget line picker offers a retry too`() {
        composeRule.setContent {
            ToBusTheme {
                WidgetLinePickerSheet(
                    widgetSizeBadge = "Widget Mappa",
                    appSelectedLine = "",
                    activeLines = listOf(metro),
                    favoriteLines = emptyList(),
                    isLoadingLines = false,
                    onConfirmConfig = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Impossibile caricare l'elenco linee.").assertIsDisplayed()
    }
}
