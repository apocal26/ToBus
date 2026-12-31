package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsCoordinator
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopTimePrediction
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.routes.GttRouteGeometryService
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Real GTT stop collision: Pastrengo has stop_id=253 / stop_code=1220, while Porta Nuova has stop_id=1687 / stop_code=253.
 * GTFS-RT TripUpdates always carry GTFS stop_id, never stop_code; matching stop_code too leaked Pastrengo arrivals onto Porta Nuova.
 */
@RunWith(RobolectricTestRunner::class)
class TripUpdateStopIdMatchTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    @After
    fun resetMatoHealth() = MatoEndpointHealth.reset()

    private fun buildCoordinator(tripUpdates: List<TripDelayInfo>, nowMillis: Long): GttStopArrivalsCoordinator {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            val body = when {
                "getTransitiOld" in url -> "[]"
                "graphql" in url -> """{"data":{"stop":{"stoptimesForPatterns":[]}}}"""
                else -> ""
            }
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody(null))
                .build()
        }.build()
        val cache = folder.newFolder()
        val store = GttStaticRouteStore(RuntimeEnvironment.getApplication(), client)
        val depots = GttDepotGeometryService({ File(cache, "depots.json") }, { client }, "Test", emptyList())
        return GttStopArrivalsCoordinator(
            matoFastHttpClient = client,
            userAgent = "Test",
            routeGeometryService = GttRouteGeometryService({ cache }, { client }, { store }, ConcurrentHashMap(), "Test", emptyList()),
            staticRouteStore = store,
            movementTracker = GttMovementTracker(GttRepositoryDiskCache(cache), depots),
            httpFeeds = GttRealtimeHttpFeeds(client, "Test"),
            matoGraphQlClient = GttMatoGraphQlClient({ client }, "Test", emptyList()),
            tripUpdatesProvider = { tripUpdates },
            tripUpdatesFetchMillisProvider = { nowMillis },
            onTripUpdatesRefreshed = { _, _ -> },
            lastPoolVehiclesProvider = { emptyList() },
            onLastSummaryUpdated = {},
            liveTrackedLines = LiveTrackedLines(File(cache, "tracked")),
        )
    }

    @Test
    fun `trip updates match GTFS stop_id and never collide with another stop's stop_code`() = runBlocking {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val portaNuova = TransitStop("1687", "253", "PORTA NUOVA", 45.06263, 7.67750, directionId = 0)
        val pastrengo = TransitStop("253", "1220", "PASTRENGO", 45.05808, 7.67406, directionId = 0)
        val bus58 = BusVehicle(
            entityId = "v58",
            vehicleId = "5801",
            label = "5801",
            rawRouteId = "58U",
            lineCode = "58",
            tripId = "TRIP_58",
            directionId = 0,
            latitude = 45.0550,
            longitude = 7.6720,
            bearing = 15f,
            speedKmh = 20f,
            timestampSeconds = nowSec - 10L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            fetchedAtMillis = nowMillis,
        )
        val pastrengoUpdate = TripDelayInfo(
            tripId = "TRIP_58",
            routeId = "58U",
            vehicleId = "5801",
            delaySeconds = 0,
            nextStopId = "253",
            timestampSeconds = nowSec - 10L,
            stopPredictions = listOf(
                StopTimePrediction(
                    stopId = "253",
                    arrivalEpochSeconds = nowSec + 180L,
                    departureEpochSeconds = null,
                    delaySeconds = 0,
                ),
            ),
        )
        val coordinator = buildCoordinator(listOf(pastrengoUpdate), nowMillis)

        val atPortaNuova = coordinator.fetchStopArrivals(
            stop = portaNuova,
            preferredLine = "4",
            liveVehicles = listOf(bus58),
            forceRefresh = true,
        )
        val atPastrengo = coordinator.fetchStopArrivals(
            stop = pastrengo,
            preferredLine = "58",
            liveVehicles = listOf(bus58),
            forceRefresh = true,
        )

        assertTrue(
            "Porta Nuova (stop_id=1687, stop_code=253) must not inherit TripUpdate for stop_id=253, got $atPortaNuova",
            atPortaNuova.none { it.sourceLabel == "GTT RT" && it.lineCode == "58" },
        )
        assertEquals(
            "Pastrengo (stop_id=253) must still receive its GTT RT prediction",
            listOf("58"),
            atPastrengo.filter { it.sourceLabel == "GTT RT" }.map { it.lineCode },
        )
    }
}
