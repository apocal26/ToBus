package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.mato.MatoEndpointHealth
import java.io.IOException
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Endpoint states observed on 24/12/2026: `mato.*` answers 403, only `plan.*` serves GraphQL. */
@RunWith(RobolectricTestRunner::class)
class MatoEndpointFailoverTest {

    private val capturedAtMillis = 1_798_120_200_000L
    private val stop40 = TransitStop(stopId = "40", stopCode = "40", name = "PORTA NUOVA", lat = 45.06285, lon = 7.67887, directionId = 0)
    private val requestedUrls = mutableListOf<String>()

    @Before
    fun setUp() = MatoEndpointHealth.reset()

    @After
    fun tearDown() = MatoEndpointHealth.reset()

    private fun client(answer: (host: String) -> Pair<Int, String>): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requestedUrls += request.url.toString()
            val (code, body) = answer(request.url.host)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body(body.toResponseBody(null))
                .build()
        }.build()

    private suspend fun arrivals(client: OkHttpClient, nowMillis: Long) =
        GttStopArrivalsParser.queryMatoStopArrivals(
            httpClient = client,
            userAgent = "ToBusTest/1.0",
            endpoints = GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS,
            stop = stop40,
            nowMillis = nowMillis,
        ).orEmpty()

    @Test
    fun stopBoardUsesTheLiveEndpointAndRefusedOnesAreNotRetried() = runBlocking {
        val live = client { host -> if (host.startsWith("plan.")) 200 to STOP_40 else 403 to "Forbidden" }

        val board = arrivals(live, capturedAtMillis)

        assertEquals(listOf("33", "33"), board.map { it.lineCode })
        assertEquals(listOf(true, false), board.map { it.isRealtime })
        assertEquals("The live endpoint must be asked first", 1, requestedUrls.size)

        // Everything down: each refused endpoint is contacted once, not once per query shape.
        requestedUrls.clear()
        val down = client { host -> if (host.startsWith("plan.")) 503 to "" else 403 to "Forbidden" }
        assertTrue(arrivals(down, capturedAtMillis + 60_000L).isEmpty())
        assertEquals(GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS.size, requestedUrls.size)

        // Ten minutes later only the overloaded endpoint is worth another try.
        requestedUrls.clear()
        assertTrue(arrivals(live, capturedAtMillis + 11L * 60_000L).isNotEmpty())
        assertEquals(1, requestedUrls.size)
    }

    @Test
    fun theDebugMenuTellsWhyTheStopBoardFailed() = runBlocking {
        val live = client { host -> if (host.startsWith("plan.")) 200 to STOP_40 else 403 to "Forbidden" }
        arrivals(live, capturedAtMillis)
        assertEquals("2 arrivi · 5 s fa", MatoEndpointHealth.lastArrivals?.describe(capturedAtMillis + 5_000L))

        val failedAt = capturedAtMillis + 60_000L
        arrivals(client { host -> if (host.startsWith("plan.")) 503 to "" else 403 to "Forbidden" }, failedAt)
        assertEquals(false, MatoEndpointHealth.lastArrivals?.answered)
        assertEquals("Guasto · 0 s fa (plan HTTP 503)", MatoEndpointHealth.lastArrivals?.describe(failedAt))

        // A success ends the pause of the boards, which the other tests share
        assertTrue(arrivals(live, capturedAtMillis + 11L * 60_000L).isNotEmpty())
    }

    @Test
    fun lineCatalogIsLoadedFromTheLiveEndpoint() = runBlocking {
        val client = client { host -> if (host.startsWith("plan.")) 200 to CATALOG else 403 to "Forbidden" }
        val catalog = GttMatoGraphQlClient({ client }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
            .fetchLineCatalog()

        assertEquals("Lines of other operators must be left out", listOf("4", "68"), catalog.map { it.lineCode })
        assertEquals(1, requestedUrls.size)
    }

    @Test
    fun vehiclePositionsAskRefusedEndpointsOnlyOnce() = runBlocking {
        val client = client { 403 to "Forbidden" }
        GttMatoGraphQlClient({ client }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
            .fetchVehiclePositions("4", capturedAtMillis)

        assertEquals(requestedUrls.distinct(), requestedUrls)
    }

    /**
     * Ten readings of a line without vehicles, with the answers of 25/12/2026. `mato.*` is only a web page: it refuses
     * every question. OTP on `plan.*` does not know `vehiclePositions` (500) and its GTFS service is down (503).
     */
    @Test
    fun aLineWithoutVehiclesDoesNotKeepAskingServersThatCannotAnswer() = runBlocking {
        val today = client { host -> if (host.startsWith("plan.")) (if (requestedUrls.last().endsWith("/gtfs/v1")) 503 else 500) to "" else 403 to "" }
        val positions = GttMatoGraphQlClient({ today }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
        repeat(10) { reading ->
            positions.resetPreferredEndpoints() // the app does it when a reading finds no vehicle
            positions.fetchVehiclePositions("4", capturedAtMillis + reading * 25_000L)
        }
        assertEquals(listOf("https://plan.muoversiatorino.it/otp/gtfs/v1"), requestedUrls)
    }

    @Test
    fun onlyExplicitRefusalsPauseAnEndpoint() {
        val url = "https://example.test/graphql"
        MatoEndpointHealth.recordHttpFailure(url, 500, 0L)
        assertTrue("OTP answers 500 to unsupported queries", MatoEndpointHealth.isAvailable(url, 0L))

        MatoEndpointHealth.recordHttpFailure(url, 403, 0L)
        assertFalse(MatoEndpointHealth.isAvailable(url, MatoEndpointHealth.REFUSED_COOLDOWN_MS - 1L))
        assertTrue(MatoEndpointHealth.isAvailable(url, MatoEndpointHealth.REFUSED_COOLDOWN_MS))
    }

    /** Only plan.* answers (checked again on 25/12/2026): half an hour off for one 404 left the app without MaTO. */
    @Test
    fun stopBoardComesBackSoonAfterAPassing404() = runBlocking {
        val restarting = client { host -> if (host.startsWith("plan.")) 404 to "Not Found" else 403 to "Forbidden" }
        assertTrue(arrivals(restarting, capturedAtMillis).isEmpty())
        val plan = requestedUrls.first { "plan." in it }
        assertFalse("Not asked again at once", MatoEndpointHealth.isAvailable(plan, capturedAtMillis + 4L * 60_000L))
        requestedUrls.clear()

        val live = client { host -> if (host.startsWith("plan.")) 200 to STOP_40 else 403 to "Forbidden" }
        assertTrue(arrivals(live, capturedAtMillis + 6L * 60_000L).isNotEmpty())
        assertTrue("Hosts that refuse stay paused", requestedUrls.none { "mato.muoversiatorino" in it })
    }

    /** The open stop asks again every few seconds: asking during the pause of the only endpoint must not make it longer. */
    @Test
    fun askingDuringThePauseDoesNotMakeItLonger() = runBlocking {
        val live = client { 200 to STOP_40 }
        assertTrue(arrivals(client { 503 to "" }, capturedAtMillis).isEmpty())

        requestedUrls.clear()
        for (seconds in listOf(60L, 185L, 290L)) assertTrue(arrivals(live, capturedAtMillis + seconds * 1_000L).isEmpty())
        assertEquals("Nobody is contacted during the 5 minutes of pause", 0, requestedUrls.size)

        assertTrue("MaTO is back as soon as they are over", arrivals(live, capturedAtMillis + 301_000L).isNotEmpty())
    }

    @Test
    fun losingConnectivityDoesNotPauseEndpoints() = runBlocking {
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        GttMatoGraphQlClient({ offline }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
            .fetchLineCatalog()

        assertTrue(
            GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS.all { MatoEndpointHealth.isAvailable(it, System.currentTimeMillis()) },
        )
    }

    @Test
    fun stopBoardRecoversSoonAfterAMomentWithoutNetwork() = runBlocking {
        val lostAtMillis = capturedAtMillis + 60_000L
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        assertTrue(arrivals(offline, lostAtMillis).isEmpty())

        val online = client { host -> if (host.startsWith("plan.")) 200 to STOP_40 else 403 to "Forbidden" }

        assertTrue(arrivals(online, lostAtMillis + 25_000L).isNotEmpty())
    }

    @Test
    fun boardsAreAskedByPublicStopCodeNeverByGtfsId() = runBlocking {
        // Pastrengo is GTFS id 253 / code 1220, but number 253 on both boards is Porta Nuova.
        val pastrengo = TransitStop("253", "1220", "PASTRENGO", 45.05808, 7.67406, directionId = 0)
        val asked = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val palina = request.url.queryParameter("palina")
            val stopNumber = palina ?: okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                .substringAfter("stop(id: \\\"").substringBefore("\\\"").substringAfterLast(":")
            asked += stopNumber
            val body = when {
                stopNumber != "253" && palina != null -> "[]"
                stopNumber != "253" -> """{"data":{"stop":{"stoptimesWithoutPatterns":[]}}}"""
                palina != null ->
                    """[{"Linea":"58B","LineaAlias":"58/","PassaggiRT":["15:56"],"PassaggiPR":["16:02"],"Direzione":"CENTRO, VIA BERTOLA"}]"""
                else -> STOP_40
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("Mock")
                .body(body.toResponseBody(null)).build()
        }.build()

        val palina = GttStopArrivalsParser.queryGttPalinaStopArrivals(client, "ToBusTest/1.0", pastrengo, capturedAtMillis)
        val mato = GttStopArrivalsParser.queryMatoStopArrivals(
            client, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS, pastrengo, capturedAtMillis + 3_600_000L,
        )

        assertEquals("An empty stop must stay empty", emptyList<StopArrival>(), palina!! + mato!!)
        assertEquals(setOf("1220"), asked.toSet())
    }

    @Test
    fun matoDoesNotAddGhostArrivalsToLinesThePalinaTracksLive() {
        // Stop 40, line 33, both boards read at 14:50 on 24/12/2026.
        val palina = GttStopArrivalsParser.parseGttPalinaJson(
            """[{"Linea":"33","PassaggiRT":["14:56","15:09","15:39"],"PassaggiPR":["14:53","15:09","15:24","15:39"],"Direzione":"COLLEGNO, STAZIONE"}]""",
            capturedAtMillis,
        )
        fun mato(clockSec: Long, trip: String) = StopArrival(
            lineCode = "33",
            headsign = "COLLEGNO, STAZIONE",
            arrivalEpochSeconds = 1_798_066_800L + clockSec,
            isRealtime = true,
            tripId = trip,
            sourceLabel = "MATO Live",
        )
        val mato = listOf(mato(53_912L, "28720504U"), mato(54_924L, "28720474U"), mato(55_440L, "28720531U"))

        val board = GttStopArrivalsParser.deduplicateArrivals(GttStopArrivalsParser.combinePalinaAndMato(palina, mato))

        assertEquals(palina.filter { it.isRealtime }, board.filter { it.isRealtime })
        assertEquals("Without a Palina board MaTO is used in full", mato, GttStopArrivalsParser.combinePalinaAndMato(emptyList(), mato))
    }

    /**
     * Stop 200, 25/12/2026 14:06, service starting again after the Christmas break. GTT's board had only line 19, MaTO was
     * already following the 11 that called at 14:28. Of its timetable rows, the 4 of 14:31 came and the 27 of 14:37 did not.
     */
    @Test
    fun liveRunsOfLinesMissingFromThePalinaComeFromMato() {
        val nowMillis = 1_798_204_006_000L
        val midnight = 1_798_153_200L
        val palina = GttStopArrivalsParser.parseGttPalinaJson(
            """[{"Linea":"19","PassaggiRT":[],"PassaggiPR":["14:39"],"Direzione":"STAZIONE BORGARO"}]""", nowMillis,
        )
        fun run(line: String, sec: Int, state: String) =
            """{"scheduledArrival":$sec,"realtimeArrival":$sec,"realtime":${state == "UPDATED"},"realtimeState":"$state",
                "serviceDay":$midnight,"trip":{"gtfsId":"gtt:$sec","route":{"shortName":"$line"}}}"""
        val mato = GttStopArrivalsParser.parseMatoStopTimes(
            org.json.JSONObject(
                """{"stoptimesWithoutPatterns":[${run("11", 52_035, "UPDATED")},${run("4", 52_260, "SCHEDULED")},
                ${run("27", 52_640, "SCHEDULED")},${run("19", 52_740, "SCHEDULED")}]}""",
            ),
            nowMillis / 1000, midnight,
        )

        val board = GttStopArrivalsParser.combinePalinaAndMato(palina, mato).sortedBy { it.arrivalEpochSeconds }

        assertEquals("Timetable rows of absent lines stay out: too many never come", listOf("11", "19"), board.map { it.lineCode })
        assertEquals("Only the vehicle MaTO follows is live", listOf("11"), board.filter { it.isRealtime }.map { it.lineCode })
    }

    @Test
    fun vehiclePositionsTryAlternateShortNamesForTwoNameLines() = runBlocking {
        val nowSec = capturedAtMillis / 1000L
        val askedNames = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val bodyText = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val name = bodyText.substringAfter("routes(name: \\\"").substringBefore("\\\"")
            askedNames += name
            val json = when (name) {
                "13+" -> """{"data":{"routes":[{"gtfsId":"gtt:13BU","shortName":"13+","patterns":[{"directionId":0,"vehiclePositions":[{"vehicleId":"gtt:9320","label":"9320","lat":45.0710,"lon":7.6850,"heading":90.0,"speed":5.0,"lastUpdated":$nowSec,"trip":{"gtfsId":"gtt:T1"}}]}]}]}}"""
                "STAR 1" -> """{"data":{"routes":[{"gtfsId":"gtt:ST1U","shortName":"STAR 1","patterns":[{"directionId":0,"vehiclePositions":[{"vehicleId":"gtt:71","label":"71","lat":45.0680,"lon":7.6810,"heading":180.0,"speed":4.0,"lastUpdated":$nowSec,"trip":{"gtfsId":"gtt:T2"}}]}]}]}}"""
                else -> """{"data":{"routes":[]}}"""
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(json.toResponseBody(null))
                .build()
        }.build()

        val gql = GttMatoGraphQlClient({ client }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
        val buses13B = gql.fetchVehiclePositions("13B", capturedAtMillis)
        val busesSt1 = gql.fetchVehiclePositions("ST1", capturedAtMillis)

        assertEquals(listOf("9320"), buses13B.map { it.vehicleId })
        assertEquals(listOf("13B"), buses13B.map { it.lineCode })
        assertEquals(listOf("71"), busesSt1.map { it.vehicleId })
        assertEquals(listOf("ST1"), busesSt1.map { it.lineCode })
        assertTrue("Expected shortName queries, got $askedNames", "13+" in askedNames && "STAR 1" in askedNames)
    }

    @Test
    fun stopBoardAndVehiclePositionsAbortImmediatelyOn401_410_429() = runBlocking {
        for (code in listOf(401, 410, 429)) {
            MatoEndpointHealth.reset()
            requestedUrls.clear()
            val c = client { code to "Rejected" }
            assertTrue(arrivals(c, capturedAtMillis).isEmpty())
            assertEquals(
                "HTTP $code on stop board must contact each endpoint once, got $requestedUrls",
                GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS.size,
                requestedUrls.size,
            )

            MatoEndpointHealth.reset()
            requestedUrls.clear()
            val vp = GttMatoGraphQlClient({ c }, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS)
            assertTrue(vp.fetchVehiclePositions("4", capturedAtMillis).isEmpty())
            assertEquals(
                "HTTP $code on vehiclePositions must contact each endpoint once, got $requestedUrls",
                1,
                requestedUrls.size,
            )
        }
    }

    private companion object {
        // plan.muoversiatorino.it, stop 40, 24/12/2026 14:50, reduced to two trips of line 33.
        const val STOP_40 = """{"data":{"stop":{"stoptimesForPatterns":[{"pattern":{"headsign":"COLLEGNO, STAZIONE","route":{"shortName":"33"}},"stoptimes":[
{"scheduledArrival":53639,"realtimeArrival":53912,"scheduledDeparture":53639,"realtimeDeparture":53912,"arrivalDelay":273,"realtime":true,"realtimeState":"UPDATED","pickupType":"SCHEDULED","serviceDay":1798066800,"headsign":"COLLEGNO, STAZIONE","trip":{"gtfsId":"gtt:28720504U","route":{"shortName":"33"}}},
{"scheduledArrival":56340,"realtimeArrival":56340,"scheduledDeparture":56340,"realtimeDeparture":56340,"arrivalDelay":0,"realtime":false,"realtimeState":"SCHEDULED","pickupType":"SCHEDULED","serviceDay":1798066800,"headsign":"COLLEGNO, STAZIONE","trip":{"gtfsId":"gtt:28720495U","route":{"shortName":"33"}}}
]}]}}}"""

        // Same source, routes of GTT and of operator 4 sharing the number 4.
        const val CATALOG = """{"data":{"routes":[{"gtfsId":"gtt:4U","shortName":"4"},{"gtfsId":"4:B706","shortName":"4"},{"gtfsId":"4:154CN","shortName":"154"},{"gtfsId":"gtt:68U","shortName":"68"}]}}"""
    }
}
