package com.tobus.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.data.model.servicealerts.stopNotices
import com.tobus.ui.servicealerts.timetableNotices
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Suspended and moved stops, from the GTT alerts feed of 25/12/2026 14:08 cut down to a few notices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopNoticeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowSec = 1_798_204_100L // 25/12/2026 14:08 in Turin
    private val raw = GtfsRtProtobufParser.parseServiceAlerts(
        checkNotNull(javaClass.getResourceAsStream("/gtt_alerts/stop_notices_20261225.pb")).readBytes(),
    )
    private val fresh = ServiceAlertOrganizer.cleanAndDeduplicate(raw, nowSec)
    private val older = ServiceAlertOrganizer.longRunning(raw, nowSec)

    private fun at(stop: String) = stopNotices(fresh, older, stop, nowSec * 1000).map { it.headerText }

    @Test
    fun aNoticeIsToldOnlyAtItsOwnStop() {
        assertEquals(listOf("Fermata n. 1276 \"Vercelli\" temporaneamente sospesa"), at("1276"))
        // No line in the feed and open since June: it was dropped before reaching any screen
        assertEquals(listOf("Fermata n. 3244 \"CAMPUS EINAUDI\" sospesa."), at("3244"))
        assertEquals(1, at("2686").size)
        assertEquals("Another stop of line 46", emptyList<String>(), at("1949"))
        // 320 is the GTFS id of 1276: as a number on the pole it is another stop
        assertEquals(emptyList<String>(), at("320"))
        assertEquals(emptyList<String>(), at("276"))
    }

    /** The notice about a new stop of line 2014 comes with the 269 stops of the line. */
    @Test
    fun aNoticeListingAWholeRouteIsNotAboutAStop() {
        val newStop = raw.single { it.headerText.startsWith("Linea 2014") }
        assertTrue(newStop.affectedStopIds.isEmpty())
        assertTrue(raw.single { it.headerText.startsWith("Linea 68") }.affectedStopIds.isEmpty())
    }

    @Test
    fun theTimetableOfALineTellsItOnlyAtThatStop() {
        fun told(stop: String?) = timetableNotices(fresh, "46", 0, nowSec * 1000, older, stop).size
        assertEquals(1, told("1276"))
        assertEquals(0, told("1949"))
        assertEquals("The triangle on the stop card", 0, told(null))
    }

    @Test
    fun theStopCardTellsItAlsoWithoutArrivals() {
        composeRule.setContent {
            ToBusTheme {
                SelectedStopArrivalsCard(
                    stop = TransitStop("2462", "3244", "Campus Einaudi", 45.07, 7.70, directionId = 0),
                    terminusName = null, selectedLine = "9", arrivals = emptyList(), isLoading = false,
                    isFavorite = false, isLightBasemap = false, nowMillis = nowSec * 1000, colorByDirection = false,
                    serviceAlerts = fresh, olderAlerts = older, onOpenLineTimetableClick = { _, _, _ -> },
                    onToggleFavorite = {}, onRefresh = {}, onArrivalTap = { _, _ -> }, onClose = {},
                )
            }
        }
        composeRule.onNodeWithTag("timetable_service_notice").assertIsDisplayed()
        composeRule.onNodeWithText("21/06/2026", substring = true, useUnmergedTree = true).assertExists()
    }

    /** An alert could be saved on a suspended stop without a word. It is told, and saving stays possible. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi")
    fun theAlertEditorTellsItForTheChosenStop() {
        val stops = listOf(
            TransitStop("320", "1276", "Vercelli", 45.1115, 7.7060, 0, 1),
            TransitStop("2", "1949", "D'Azeglio", 45.0500, 7.6800, 0, 2),
        )
        val rule = StopArrivalAlertRule(
            id = "r", lineCode = "46", stopId = "2", stopCode = "1949", stopName = "D'Azeglio", directionId = 0,
            terminusName = "Porta Susa", lat = 45.05, lon = 7.68, daysOfWeek = setOf(1),
        )
        var saved: StopArrivalAlertRule? = null
        composeRule.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = listOf(rule),
                    activeLiveRuleIds = emptySet(),
                    allLines = listOf(LineSummary("46", setOf("46"), 3)),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = {
                        listOf(RoutePattern("p", "Porta Susa", 0, listOf(stops.map { GeoPoint(it.lat, it.lon) }), stops))
                    },
                    noticesAtStop = { stopNotices(fresh, older, it, nowSec * 1000) },
                    onSaveRule = { saved = it },
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("arrival_rule_edit_r").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timetable_service_notice").assertDoesNotExist()

        // A rule being edited has its stop already: the list opens on request and closes once a stop is picked
        composeRule.onNodeWithTag("editor_stop_search").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_chosen_stop").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_stop_search").performScrollTo().performTextInput("vercelli")
        composeRule.onNodeWithTag("editor_stop_row_1276").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_stop_search").assertDoesNotExist()
        composeRule.onNodeWithText("temporaneamente sospesa", substring = true).assertExists()

        composeRule.onNodeWithTag("editor_save_rule_button").performClick()
        composeRule.waitForIdle()
        assertEquals("1276", saved?.stopCode)
    }

    /** Alerts saved before the notice came out: told on their card, unless they are switched off. */
    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi")
    fun theListTellsItForTheAlertsAlreadySaved() {
        fun rule(stop: String, enabled: Boolean) = StopArrivalAlertRule(
            id = "$stop$enabled", lineCode = "46", stopId = stop, stopCode = stop, stopName = "Stop $stop", directionId = 0,
            terminusName = "Porta Susa", lat = 45.05, lon = 7.68, daysOfWeek = setOf(1), enabled = enabled,
        )
        var rules by mutableStateOf(listOf(rule("1949", true), rule("1276", false)))
        composeRule.setContent {
            ToBusTheme {
                StopArrivalAlertsScreen(
                    rules = rules,
                    activeLiveRuleIds = emptySet(),
                    allLines = emptyList(),
                    favoriteStops = emptyList(),
                    isLoadingLines = false,
                    onEnsureLinesLoaded = {},
                    onLoadRoutePatternsForLine = { emptyList() },
                    noticesAtStop = { stopNotices(fresh, older, it, nowSec * 1000) },
                    onSaveRule = {},
                    onToggleRule = { _, _ -> },
                    onDeleteRule = {},
                    onStopLiveTracking = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("timetable_service_notice").assertDoesNotExist()

        rules = listOf(rule("1949", true), rule("1276", true))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timetable_service_notice").assertExists()
        composeRule.onNodeWithText("temporaneamente sospesa", substring = true).assertExists()
    }
}
