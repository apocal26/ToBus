package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsCoordinator
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import com.tobus.data.routes.GttRouteGeometryService
import com.tobus.data.timetable.GttStaticRouteStore
import com.tobus.ui.state.ToBusUiState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Stop 1001 opened on 25/12/2026 at 18:37 just after the network went away: the card said "no upcoming arrivals", as if
 * somebody had answered. An empty list must tell "nothing is coming" from "nobody answered".
 */
@RunWith(RobolectricTestRunner::class)
class UnansweredStopBoardTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val stop = TransitStop("876", "1001", "Induno", 45.0266, 7.6277, directionId = 0)

    /** MaTO's pauses are shared by the whole process. */
    @Before
    @After
    fun forgetPauses() {
        MatoEndpointHealth.reset()
        SourceSwitch.resetForTest()
        File(RuntimeEnvironment.getApplication().filesDir, "gtt_gtfs").deleteRecursively()
    }

    /** Body of each server; null = no connection. */
    private var palina: String? = null
    private var mato: String? = null

    private val coordinator by lazy {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            val body = when {
                "getTransitiOld" in url -> palina
                "graphql" in url -> mato
                else -> null
            } ?: throw IOException("no network")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("Mock")
                .body(body.toResponseBody(null)).build()
        }.build()
        val cache = folder.newFolder()
        val store = GttStaticRouteStore(RuntimeEnvironment.getApplication(), client)
        val depots = GttDepotGeometryService({ File(cache, "depots.json") }, { client }, "Test", emptyList())
        GttStopArrivalsCoordinator(
            matoFastHttpClient = client,
            userAgent = "Test",
            routeGeometryService = GttRouteGeometryService({ cache }, { client }, { store }, ConcurrentHashMap(), "Test", emptyList()),
            staticRouteStore = store,
            movementTracker = GttMovementTracker(GttRepositoryDiskCache(cache), depots),
            httpFeeds = GttRealtimeHttpFeeds(client, "Test"),
            matoGraphQlClient = GttMatoGraphQlClient({ client }, "Test", emptyList()),
            tripUpdatesProvider = { emptyList() },
            tripUpdatesFetchMillisProvider = { System.currentTimeMillis() },
            onTripUpdatesRefreshed = { _, _ -> },
            lastPoolVehiclesProvider = { emptyList() },
            onLastSummaryUpdated = {},
            liveTrackedLines = LiveTrackedLines(File(cache, "tracked")),
        )
    }

    private fun isUnansweredAfterReading(palina: String?, mato: String?): Boolean {
        this.palina = palina
        this.mato = mato
        MatoEndpointHealth.reset()
        val arrivals = runBlocking {
            coordinator.fetchStopArrivals(stop, preferredLine = "9", liveVehicles = emptyList(), forceRefresh = true)
        }
        assertEquals("no case here has departures", 0, arrivals.size)
        return coordinator.isStopBoardUnanswered(stop)
    }

    @Test
    fun `nobody answered is not no departures`() {
        val matoEmpty = """{"data":{"stop":{"stoptimesForPatterns":[]}}}"""
        assertTrue("offline", isUnansweredAfterReading(palina = null, mato = null))
        assertFalse("GTT says there are none", isUnansweredAfterReading(palina = "[]", mato = null))
        assertTrue("GTT error page, MaTO down", isUnansweredAfterReading(palina = "<html>", mato = null))
        assertFalse("MaTO says there are none", isUnansweredAfterReading(palina = null, mato = matoEmpty))
    }

    @Test
    fun `MaTO paused after a failure has not answered either`() {
        palina = null
        mato = null
        MatoEndpointHealth.stopBoardsDownUntilMillis.set(System.currentTimeMillis() + 60_000L)
        runBlocking { coordinator.fetchStopArrivals(stop, preferredLine = "9", liveVehicles = emptyList()) }
        assertTrue(coordinator.isStopBoardUnanswered(stop))
    }

    @Test
    fun `empty nighttime board is answered when palina and MaTO are switched off and GTFS timetable is cached`() {
        val gtfsFile = File(RuntimeEnvironment.getApplication().filesDir, "gtt_gtfs/gtt_gtfs.zip")
        gtfsFile.parentFile!!.mkdirs()
        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zip ->
                fun put(name: String, bytes: ByteArray) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(bytes)
                    zip.closeEntry()
                }
                put("routes.txt", "route_id,route_short_name\n9U,9\n".toByteArray())
                put("trips.txt", "route_id,service_id,trip_id,trip_headsign\n".toByteArray())
                put("stops.txt", "stop_id,stop_code,stop_name,stop_lat,stop_lon\n876,1001,Induno,45.0266,7.6277\n".toByteArray())
                put("stop_times.txt", "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n".toByteArray())
                put("filler.bin", Random(7).nextBytes(20_000))
            }
        }.toByteArray()
        gtfsFile.writeBytes(zipBytes)

        // Normal network outage (sources still ON): remains unanswered even with cached GTFS
        assertTrue("Offline with sources ON must stay unanswered", isUnansweredAfterReading(palina = null, mato = null))

        // Both board sources intentionally switched off via SourceSwitch + GTFS timetable cached: answered (0 runs)
        SourceSwitch.resetForTest(setOf(RemoteSource.PALINA, RemoteSource.MATO))
        assertFalse(
            "Intentionally switched-off board sources with cached GTFS must not stay unanswered",
            isUnansweredAfterReading(palina = null, mato = null),
        )
    }

    @Test
    fun `the card believes the board of the stop and not only the vehicle feed`() {
        assertFalse(ToBusUiState().areStopArrivalsUnknown)
        assertTrue(ToBusUiState(isStopBoardUnanswered = true).areStopArrivalsUnknown)
        assertTrue(ToBusUiState(errorMessage = "offline").areStopArrivalsUnknown)
    }
}
