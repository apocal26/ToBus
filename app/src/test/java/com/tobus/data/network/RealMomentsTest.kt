package com.tobus.data.network

import android.os.SystemClock
import com.tobus.data.arrivals.GttStopArrivalsCoordinator
import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import com.tobus.data.routes.GttRouteGeometryService
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Real moments of 27-29/12/2026 put through the whole chain the stop card uses: GTT's positions of the five minutes before, the merge, the
 * movement tracker, the palina's answer, the reconciliation. What each vehicle did afterwards is known, because the recording went on: it is
 * in the comments. Made by `lib/momenti.py` of the private tools; positions and boards are GTT's bytes, untouched.
 *
 * These protect the heart of the app: if one fails after a change, look at what the vehicles did before touching the expected rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.tobus"]) // so that System.currentTimeMillis() of the app follows Robolectric's clock
class RealMomentsTest {
    private val files = HashMap<String, ByteArray>()

    @Before
    fun setUp() {
        ZipInputStream(javaClass.classLoader!!.getResourceAsStream("real_recordings/real_moments.zip")!!).use { zip ->
            generateSequence { zip.nextEntry }.forEach { files[it.name] = zip.readBytes() }
        }
    }

    /** The rows of the card, as "line minutes kind vehicle", in order of time. */
    private fun card(moment: String): List<String> = runBlocking {
        val board = JSONObject(String(files.getValue("$moment/board.json")))
        val now = (board.getDouble("t") * 1000).toLong()
        val body = board.getString("body")
        val stopRow = board.getJSONArray("stop")
        val readings = board.getJSONArray("readings").let { a -> (0 until a.length()).map { a.getLong(it) } }

        val app = RuntimeEnvironment.getApplication()
        SystemClock.setCurrentTimeMillis(now)
        val zip = File(app.filesDir, "gtt_gtfs/gtt_gtfs.zip").apply { parentFile!!.mkdirs(); writeBytes(files.getValue("gtfs.zip")) }
        zip.setLastModified(now)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val isPalina = "getTransitiOld" in chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (isPalina) 200 else 503).message("recorded")
                .body((if (isPalina) body else "").toResponseBody(null)).build()
        }.build()
        var runs = emptyList<TripDelayInfo>()
        var pool = emptyList<BusVehicle>()
        val cache = app.cacheDir
        val store = GttStaticRouteStore(app, client)
        val depots = GttDepotGeometryService({ File(cache, "depots.json") }, { client }, "Test", emptyList())
        val movement = GttMovementTracker(GttRepositoryDiskCache(cache), depots)
        val routes = GttRouteGeometryService({ cache }, { client }, { store }, ConcurrentHashMap(), "Test", emptyList())
        val coordinator = GttStopArrivalsCoordinator(
            matoFastHttpClient = client, userAgent = "Test", routeGeometryService = routes, staticRouteStore = store, movementTracker = movement,
            httpFeeds = GttRealtimeHttpFeeds(client, "Test"), matoGraphQlClient = GttMatoGraphQlClient({ client }, "Test", emptyList()),
            tripUpdatesProvider = { runs }, tripUpdatesFetchMillisProvider = { now }, onTripUpdatesRefreshed = { _, _ -> },
            lastPoolVehiclesProvider = { pool }, onLastSummaryUpdated = {}, liveTrackedLines = LiveTrackedLines(File(cache, "tracked")),
        )
        val palina = GttStopArrivalsParser.parseGttPalinaJson(body, now)
        val lines = palina.map { it.lineCode }.distinct()
        routes.getFastRoutePatternsBatch(lines)
        lines.forEach { store.getTripDirectionsForLineIfZipReady(it) }
        for (reading in readings) {
            SystemClock.setCurrentTimeMillis(reading * 1000)
            files["$moment/$reading-t.pb"]?.let { runs = GtfsRtProtobufParser.parseTripUpdates(it) }
            val raw = GtfsRtProtobufParser.parseFeedMessage(files.getValue("$moment/$reading-v.pb"), fetchedAtMillis = reading * 1000).allVehicles
            val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(emptyList(), raw, emptyList(), nowMillis = reading * 1000)
            pool = movement.enrichWithTripUpdatesAndMovement(merged, runs, reading * 1000)
        }
        SystemClock.setCurrentTimeMillis(now)
        val selected = lines.maxBy { l -> pool.count { it.lineCode == l } }
        val paths = routes.getMemoryCachedPatterns(selected)
        val code = stopRow.getString(1)
        val stop = TransitStop(
            stopRow.getString(0), code, stopRow.getString(2), stopRow.getString(3).toDouble(), stopRow.getString(4).toDouble(),
            directionId = paths.firstOrNull { p -> p.stops.any { it.stopCode == code } }?.directionId ?: 0,
        )
        coordinator.fetchStopArrivals(stop, selected, pool.filter { it.lineCode == selected }, paths, forceRefresh = true)
            .sortedBy { it.arrivalEpochSeconds }.map { it.row(now) }
    }

    private fun StopArrival.row(now: Long) =
        "$lineCode ${Math.floorDiv(arrivalEpochSeconds - now / 1000, 60L)} ${if (isRealtime) sourceLabel else "Stimato"} ${vehicleId ?: "-"}"

    /**
     * One test on purpose: these classes remember when they last asked for something, and Robolectric's clock must not go back between two
     * moments. A moment that fails is named in the message, with all the others that do.
     */
    @Test
    fun theCardSaysWhatTheVehiclesThenDid() {
        val expected = linkedMapOf(
            // Holiday: the timetable had line 68 in 3 minutes too, but nothing passed from 9:02 to 9:37. The run without a vehicle is not written
            "festivo" to listOf(
                "15 6 GTT Palina 5030", "15 19 GTT Palina 5018", "68 19 GTT Palina -", "15 36 GTT Palina 5020", "68 46 GTT Palina -",
            ),
            // GTT had already taken away 9426 and 8011, which passed 74 and 69 seconds later: the positions keep them. 9092 passed at 9:13
            "in-arrivo-9-e-52" to listOf(
                "52 0 GPS Live 9426", "9 0 GPS Live 8011", "9 5 GTT Palina -", "52 6 GTT Palina 9092", "ST2 10 GTT Palina 77", "52 16 GTT Palina 9405",
                "9 19 GTT Palina 8027", "52 25 GTT Palina -", "9 29 GTT Palina -", "ST2 34 Stimato -", "52 42 GTT Palina -", "9 47 Stimato -",
            ),
            // 9727 stood 320 m after the first point of the line, 200 m before this stop: it passed at 9:32, not "in a minute"
            "sosta-18-mattina" to listOf("18 17 GTT Palina -", "18 24 GTT Palina -", "18 47 Stimato -"),
            // Working day, a line every five minutes: 6007 passed at 10:28, 1386 at 10:31, 851 at 10:52, 8054 at 10:50, each under its number
            "fitta-4" to listOf(
                "4 -1 GTT Palina 8039", "51 -1 GTT Palina 9240", "4 0 GPS Live 6007", "11 2 GTT Palina 1386", "4 10 GTT Palina 6017", "11 11 GTT Palina 851",
                "4 13 GTT Palina 8054", "4 19 GTT Palina -", "51 21 Stimato -", "11 24 GTT Palina 835", "4 25 GTT Palina -", "51 35 GTT Palina -", "11 41 Stimato -",
            ),
            // The same as in the morning: 9630 left later and passed at 15:47, as the board said
            "sosta-18-pomeriggio" to listOf("18 7 GTT Palina -", "18 20 GTT Palina -", "18 31 GTT Palina -", "18 43 Stimato -"),
            // 9660 standing at the terminus is not announced; twelve minutes later it has left, is announced at once and passes at 18:39:32
            "sosta-18-sera" to listOf("18 1 GTT Palina 9630", "18 12 GTT Palina -", "18 23 GTT Palina -", "18 38 Stimato -"),
            "riparte-18" to listOf("18 0 GTT Palina 9660", "18 11 GTT Palina -", "18 25 GTT Palina -", "18 40 Stimato -"),
            // 9626 passed at 20:40; 9630, standing at the terminus next to it, must take neither the row nor one of its own
            "numero-giusto-18" to listOf("18 2 GTT Palina 9626", "18 17 GTT Palina -"),
            // Line 40 has no positions at all: its timetable stays, although the line next to it is followed
            "senza-gps-40" to listOf("62 6 GTT Palina 3423", "62 27 Stimato -", "40 27 Stimato -", "62 47 Stimato -"),
            // 6008 had passed two minutes before, and its last position was just beyond the pole: it was still written "Ora"
            "appena-passato-9" to listOf(
                "3 1 GTT Palina 6041", "9 7 GTT Palina 8038", "3 7 GTT Palina 6038", "9 13 GTT Palina 8034", "3 13 GTT Palina -", "9 26 GTT Palina -",
                "3 28 GTT Palina -", "9 41 Stimato -", "3 42 GTT Palina -",
            ),
        )
        val shown = expected.keys.associateWith { card(it) }
        for ((moment, rows) in expected) println("MOMENT $moment ${shown[moment]} ${if (shown[moment] == rows) "" else "DIFFERENT"}")
        assertEquals(expected.toString().replace("], ", "],\n"), shown.toString().replace("], ", "],\n"))
    }
}
