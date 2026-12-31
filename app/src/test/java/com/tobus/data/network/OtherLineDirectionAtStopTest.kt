package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsCoordinator
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Pole 421 with line 9 open on the map, 25/12/2026 at 11:44: tram 1355 of line 11 was leaving, turned sideways, and the
 * card tied it to the live arrival of the tram behind it. Real case with the two paths of line 11 reduced to a straight one.
 */
@RunWith(RobolectricTestRunner::class)
class OtherLineDirectionAtStopTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val now = System.currentTimeMillis()
    private val stop = TransitStop("2966", "421", "Fermata 421 - LARGO GIACHINO SUD", 45.09586, 7.67, 1)

    /** The fake 503 pauses MaTO for the whole process: the other tests must not inherit it. */
    @After
    fun tearDown() = MatoEndpointHealth.reset()

    @Before
    fun saveTimetable() {
        val zip = File(File(RuntimeEnvironment.getApplication().filesDir, "gtt_gtfs").apply { mkdirs() }, "gtt_gtfs.zip")
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Rome") }.format(Date(now))
        val stops = listOf("N" to 45.1400, "M" to 45.1200, "2966" to 45.09586, "S" to 45.0500)
        ZipOutputStream(zip.outputStream()).use { out ->
            fun entry(name: String, text: String) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.trimIndent().toByteArray())
                out.closeEntry()
            }
            entry("routes.txt", "route_id,route_short_name,route_long_name,route_type\n11U,11,Venaria - Crocetta,0")
            entry(
                "trips.txt",
                "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n" +
                    "11U,F,NORD1,Venaria,0,north\n11U,F,SUD1,Crocetta,1,south",
            )
            entry("calendar_dates.txt", "service_id,date,exception_type\nF,$today,1")
            entry("stops.txt", "stop_id,stop_code,stop_name,stop_lat,stop_lon\n" + stops.joinToString("\n") { (id, lat) -> "$id,${if (id == "2966") "421" else id},$id,$lat,7.67" })
            entry(
                "shapes.txt",
                "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\n" +
                    "south,45.1400,7.67,1\nsouth,45.0500,7.67,2\nnorth,45.0500,7.6701,1\nnorth,45.1400,7.6701,2",
            )
            // Northbound trams call at the pole across the road
            entry(
                "stop_times.txt",
                "trip_id,arrival_time,departure_time,stop_id,stop_sequence\n" +
                    "SUD1,10:00:00,10:00:00,N,1\nSUD1,10:05:00,10:05:00,M,2\nSUD1,10:12:00,10:12:00,2966,3\nSUD1,10:25:00,10:25:00,S,4\n" +
                    "NORD1,10:00:00,10:00:00,S,1\nNORD1,10:20:00,10:20:00,M,2\nNORD1,10:25:00,10:25:00,N,3",
            )
            out.putNextEntry(ZipEntry("filler.bin")) // smaller files are taken for a broken download
            out.write(Random(1).nextBytes(12_000))
            out.closeEntry()
        }
    }

    private fun arrivalOfLine11(runOfTheTram: String?): StopArrival = runBlocking {
        val time = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Rome") }.format(Date(now + 6 * 60_000L))
        val board = """[{"Linea":"11","Direzione":"CROCETTA","PassaggiRT":["$time"],"PassaggiPR":[]}]"""
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val isBoard = "getTransitiOld" in chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (isBoard) 200 else 503).message("")
                .body((if (isBoard) board else "").toResponseBody("application/json".toMediaType())).build()
        }.build()
        val tram = BusVehicle(
            entityId = "1355", vehicleId = "1355", label = "1355", rawRouteId = "11U", lineCode = "11", tripId = null, directionId = null,
            latitude = 45.1110, longitude = 7.67, bearing = 80f, speedKmh = null, timestampSeconds = now / 1000L - 10L,
            stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO, fetchedAtMillis = now,
        )
        val updates = listOfNotNull(runOfTheTram).map {
            TripDelayInfo(
                tripId = it, vehicleId = "1355", routeId = null, delaySeconds = null, nextStopId = null,
                timestampSeconds = now / 1000L - 20L, startEpochSeconds = now / 1000L - 20L * 60L,
            )
        }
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
            tripUpdatesProvider = { updates },
            tripUpdatesFetchMillisProvider = { now },
            onTripUpdatesRefreshed = { _, _ -> },
            lastPoolVehiclesProvider = { listOf(tram) },
            onLastSummaryUpdated = {},
            liveTrackedLines = LiveTrackedLines(File(cache, "tracked")),
        ).fetchStopArrivals(stop, preferredLine = "9", liveVehicles = emptyList()).first { it.lineCode == "11" && it.isRealtime }
    }

    @Test
    fun tramLeavingTheStopIsNotTiedToTheArrival() {
        assertNull(arrivalOfLine11(runOfTheTram = "NORD1").vehicleId)
    }

    @Test
    fun tramOnTheWayToTheStopStillIs() {
        assertEquals("1355", arrivalOfLine11(runOfTheTram = "SUD1").vehicleId)
        assertEquals("Unknown run: as before", "1355", arrivalOfLine11(runOfTheTram = null).vehicleId)
    }
}
