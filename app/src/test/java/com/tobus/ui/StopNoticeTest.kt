package com.tobus.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.tobus.data.model.ServiceAlertOrganizer
import com.tobus.data.model.TransitStop
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.screens.SelectedStopArrivalsCard
import com.tobus.ui.screens.stopNotices
import com.tobus.ui.screens.timetableNotices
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
}
