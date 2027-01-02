package com.tobus.ui

import com.tobus.data.preferences.setVehicleSourcesShown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.tobus.core.AppLocale
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.vehiclecard.SelectedBusInspectorCard
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Words of the stop and vehicle cards that were right to look at and wrong to hear, or in the wrong language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class CardWordingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val nowMillis = 1_798_219_000_000L

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    /** TalkBack read "Save stop to favorites" on a stop already saved, where the tap removes it. */
    @Test
    fun `the buttons of a stop say what the tap will do`() {
        AppLocale.setTestLocaleOverride(true)
        var favorite by mutableStateOf(false)
        composeRule.setContent {
            ToBusTheme {
                SelectedStopArrivalsCard(
                    stop = TransitStop(
                        stopId = "1949", stopCode = "1949", name = "D'Azeglio", lat = 45.0545, lon = 7.6845, directionId = 0,
                    ),
                    terminusName = "D'Azeglio Cap", selectedLine = "9", arrivals = emptyList(), isLoading = false,
                    isFavorite = favorite, isLightBasemap = false, nowMillis = nowMillis, colorByDirection = true,
                    routeColorPalette = RouteColorPalette.TURIN_GOLD, onToggleFavorite = {}, onRefresh = {},
                    onArrivalTap = { _, _ -> }, onClose = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Salva fermata nei preferiti").assertExists()
        // It said "Refresh vehicle positions", like the button of the map: this one reads the arrivals again
        composeRule.onNodeWithContentDescription("Aggiorna arrivi").assertExists()

        favorite = true
        composeRule.onNodeWithContentDescription("Rimuovi fermata dai preferiti").assertExists()
    }

    /** "GTT Ufficiale" is also the name the merge of the sources works with, so it is translated only on screen. */
    @Test
    fun `the official source is named in English too`() {
        AppLocale.setTestLocaleOverride(false)
        val preferences = ToBusPreferences.getInstance(ApplicationProvider.getApplicationContext())
        preferences.setVehicleSourcesShown(true)
        showBusCard()
        composeRule.onNodeWithTag("bus_sources_footer").assertTextEquals("GTT Official · BusOne Proxy")
        preferences.setVehicleSourcesShown(false)
    }

    /** "GTT Ufficiale" on the card made ToBus look like GTT's own app: the names are for the debug menu only. */
    @Test
    fun `a passenger does not read the names of the services`() {
        showBusCard()
        composeRule.onNodeWithTag("bus_sources_footer").assertDoesNotExist()
    }

    /** "Moving" was always there and said nothing; a stop or a red light is not worth a word either. */
    @Test
    fun `the card speaks only of a vehicle that stays put`() {
        showBusCard(stoppedForSeconds = 60L)
        composeRule.onNodeWithText("In movimento").assertDoesNotExist()
        composeRule.onNodeWithTag("selected_bus_stopped_pill").assertDoesNotExist()
    }

    @Test
    fun `two minutes in the same place are told`() {
        showBusCard(stoppedForSeconds = 130L)
        composeRule.onNodeWithTag("selected_bus_stopped_pill").assertExists()
    }

    private fun showBusCard(stoppedForSeconds: Long? = null) {
        composeRule.setContent {
            ToBusTheme {
                SelectedBusInspectorCard(
                    bus = BusVehicle(
                        entityId = "e", vehicleId = "9449", label = "9449", rawRouteId = "9U", lineCode = "9", tripId = null,
                        directionId = 0, latitude = 45.05, longitude = 7.68, bearing = null, speedKmh = null,
                        timestampSeconds = nowMillis / 1_000L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
                        contributingSources = linkedSetOf("GTT Ufficiale", "BusOne Proxy"),
                        stationarySinceMillis = stoppedForSeconds?.let { nowMillis - it * 1_000L },
                    ),
                    isExternal = false, isLightBasemap = false, resolvedDirectionId = 0,
                    health = VehicleHealthAssessment(
                        depotName = null, isStaleGps = false, isStuck = false, isOffRoute = false, gpsAgeSeconds = 0L,
                        stationarySeconds = 0L, isAtTerminus = false, terminusStopName = null,
                    ),
                    terminusName = "D'Azeglio", currentStopName = null, terminusDeparture = null, nowMillis = nowMillis,
                    colorByDirection = true, onSwitchToLine = null, onClose = {},
                )
            }
        }
    }
}
