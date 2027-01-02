package com.tobus.data.realtime

import android.content.Context
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceMotionStatus
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.remote.SourceSwitch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Fake-network regression suite covering [GttRealtimeRepository.fetchLiveVehicles] across all
 * [DataSourceMode] values, `widgetFastMode`, frozen-source cross-fallback retries, total feed
 * failures, source-status ordering, exact error propagation, and early-exit state writes.
 */
@RunWith(RobolectricTestRunner::class)
class GttRealtimeRepositoryFetchLiveTest {

    private data class FakeVehicle(
        val id: String,
        val line: String,
        val lat: Double,
        val lon: Double,
        val direction: Int = 0,
    )

    private class ExactFeedException(val tag: String, msg: String) : Exception(msg)

    private class ExactIoException(val tag: String, msg: String) : IOException(msg)

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val createdRepos = mutableListOf<GttRealtimeRepository>()

    @Before
    fun setUp() {
        MatoEndpointHealth.reset()
        SourceSwitch.resetForTest()
    }

    @After
    fun tearDown() {
        createdRepos.forEach { it.stopMatoLiveStream() }
        createdRepos.clear()
        MatoEndpointHealth.reset()
        SourceSwitch.resetForTest()
    }

    private fun newRepository(
        onNewCall: (Request) -> Unit = {},
        handler: (Request) -> Response,
    ): GttRealtimeRepository {
        val ctor = GttRealtimeRepository::class.java
            .getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }
        val repo = ctor.newInstance(context)
        val baseClient = OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
        val fakeClient = object : OkHttpClient() {
            override fun newCall(request: Request): okhttp3.Call {
                onNewCall(request)
                return baseClient.newCall(request)
            }

            override fun newBuilder(): Builder = baseClient.newBuilder()
        }
        GttRealtimeRepository::class.java
            .getDeclaredField("httpClient\$delegate")
            .apply { isAccessible = true }
            .set(repo, lazyOf(fakeClient))
        createdRepos += repo
        return repo
    }

    private fun okBytes(request: Request, body: ByteArray): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(body.toResponseBody("application/x-protobuf".toMediaType()))
        .build()

    private fun okJson(request: Request, json: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
        .build()

    private fun httpError(request: Request, code: Int): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("Error $code")
        .body(ByteArray(0).toResponseBody(null))
        .build()

    private fun matoGraphQlJson(line: String, vehicles: List<FakeVehicle>, nowSec: Long): String {
        if (vehicles.isEmpty()) return """{"data":{"routes":[]}}"""
        val vps = vehicles.joinToString(",") { v ->
            """
            {
              "vehicleId": "gtt:${v.id}",
              "label": "${v.id}",
              "lat": ${v.lat},
              "lon": ${v.lon},
              "heading": 45.0,
              "speed": 7.0,
              "lastUpdated": ${nowSec - 4},
              "trip": { "gtfsId": "gtt:T${v.id}" }
            }
            """.trimIndent()
        }
        return """
            {
              "data": {
                "routes": [
                  {
                    "gtfsId": "gtt:${line}U",
                    "shortName": "$line",
                    "patterns": [
                      {
                        "directionId": 0,
                        "vehiclePositions": [$vps]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
    }

    private fun liveBus(
        id: String,
        line: String,
        lat: Double,
        lon: Double,
        source: String,
        nowMillis: Long,
    ): BusVehicle = BusVehicle(
        entityId = id,
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = "T$id",
        directionId = 0,
        latitude = lat,
        longitude = lon,
        bearing = 45f,
        speedKmh = 20f,
        timestampSeconds = nowMillis / 1000L - 5L,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = setOf(source),
        fetchedAtMillis = nowMillis,
        hasExplicitTimestamp = true,
    )

    @Test
    fun `AUTO mode full poll merges all sources in deterministic status order and caches metadata`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val requestedUrls = CopyOnWriteArrayList<String>()
        val repo = newRepository { req ->
            val url = req.url.toString()
            requestedUrls += url
            when {
                "vehicle_position.aspx" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("1001", "4", 45.0705, 7.6868))),
                )
                "vehicle-positions.pb" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("1002", "4", 45.0725, 7.6870))),
                )
                "/otp/gtfs/v1" in url -> okJson(
                    req,
                    matoGraphQlJson("4", listOf(FakeVehicle("1003", "4", 45.0745, 7.6872)), nowSec),
                )
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T1001", vehicleId = "1001", routeId = "4U", delaySec = 120),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_line_4", routeId = "4U", header = "Deviazione linea 4"),
                )
                else -> httpError(req, 404)
            }
        }

        val first = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = " 4 ",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = true,
        )

        assertTrue("Expected AUTO poll to succeed", first.isSuccess)
        val snap = first.getOrThrow()
        assertEquals(setOf("1001", "1002", "1003"), snap.allVehicles.map { it.vehicleId }.toSet())
        assertTrue(snap.healthyOfficialGtfsOnline)
        assertEquals(1, snap.alerts.size)
        assertEquals("alert_line_4", snap.alerts.single().id)
        assertEquals(
            listOf("mato_live", "gtt_official", "busone_proxy", "gtt_trip_updates", "gtt_alerts"),
            snap.sourceStatuses.map { it.id },
        )
        assertTrue(snap.sourceStatuses[0].isOnline)
        assertTrue(snap.sourceStatuses[0].detail.contains("GraphQL Live"))
        assertTrue(snap.sourceStatuses[1].isOnline)
        assertTrue(snap.sourceStatuses[2].isOnline)
        assertTrue(snap.sourceStatuses[3].isOnline)
        assertTrue(snap.sourceStatuses[4].isOnline)

        assertEquals("4", repo.lastFocusLine)
        assertEquals(DataSourceMode.AUTO, repo.lastDataSourceMode)
        assertEquals(1, repo.lastTripUpdates.size)
        assertTrue(repo.lastTripUpdatesFetchMillis > 0L)
        assertEquals(1, repo.cachedAlerts.size)
        assertTrue(repo.lastAlertsFetchMillis > 0L)
        assertEquals(setOf("GTT Ufficiale", "BusOne Proxy", "MaTO Live"), repo.lastSourceReports.keys)
        assertEquals(1, repo.lastGttRawVehicles.size)
        assertEquals(1, repo.lastBusOneRawVehicles.size)
        assertEquals(1, repo.lastMatoGqlRawVehicles.size)
        assertSame(snap, repo.lastSnapshot)

        // Immediate second poll within ALERTS_TTL_MS must report "Cache locale" without refetching alerts
        val alertsCallsBefore = requestedUrls.count { "alerts" in it }
        val second = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = true,
        )
        assertTrue(second.isSuccess)
        val secondSnap = second.getOrThrow()
        assertEquals(alertsCallsBefore, requestedUrls.count { "alerts" in it })
        assertEquals(
            listOf("mato_live", "gtt_official", "busone_proxy", "gtt_trip_updates", "gtt_alerts"),
            secondSnap.sourceStatuses.map { it.id },
        )
        assertEquals("Cache locale", secondSnap.sourceStatuses.last().detail)
    }

    /** 02/01/2027: GTT wrote "72" on the buses of the 72/, whose map stayed almost empty. See GttLineFromRun. */
    @Test
    fun `a bus on a run of the 72 barred is on its map and not on the one of the 72`() = runBlocking {
        val zipFile = File(context.filesDir, "gtt_gtfs/gtt_gtfs.zip").apply { parentFile!!.mkdirs() }
        ZipOutputStream(zipFile.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("routes.txt"))
            zip.write("route_id,agency_id,route_short_name,route_long_name,route_type\n72U,1,72,,3\n72BU,1,72/,,3\n".toByteArray())
            zip.putNextEntry(ZipEntry("trips.txt"))
            zip.write("route_id,service_id,trip_id,trip_headsign,direction_id\n72U,S,T1387,VENARIA,0\n72BU,S,T1381,PORTA SUSA,1\n".toByteArray())
            zip.putNextEntry(ZipEntry("padding.bin"))
            zip.write(Random(1).nextBytes(20_000)) // below 10 kB the app takes the file for a broken download
        }
        val nowSec = System.currentTimeMillis() / 1000L
        val rome = TimeZone.getTimeZone("Europe/Rome")
        fun rome(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = rome }.format(Date((nowSec - 60) * 1000L))
        fun run(id: String) = "tu_$id" to (
            3 to message {
                bytes(1, message { text(1, "T$id"); text(2, rome("HH:mm:ss")); text(3, rome("yyyyMMdd")) })
                bytes(3, message { text(1, id); text(2, id) })
                number(4, nowSec)
            }
            )
        val repo = newRepository { req ->
            val url = req.url.toString()
            when {
                "vehicle_position.aspx" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("1381", "72", 45.1003, 7.6451), FakeVehicle("1387", "72", 45.1100, 7.6407))),
                )
                "trip_update" in url -> okBytes(req, feed(nowSec, listOf(run("1381"), run("1387"))))
                else -> httpError(req, 404)
            }
        }
        for (focus in listOf("72B", "72")) {
            val snap = repo.fetchLiveVehicles(
                includeSecondaryFeeds = true,
                widgetFastMode = false,
                focusLine = focus,
                dataSourceMode = DataSourceMode.AUTO,
                includeAlerts = false,
            ).getOrThrow()
            assertEquals("map of $focus", mapOf("1381" to "72B", "1387" to "72"), snap.allVehicles.associate { it.vehicleId to it.lineCode })
        }
        assertEquals("the live overlay starts from these", setOf("72", "72B"), repo.lastGttRawVehicles.map { it.lineCode }.toSet())
    }

    @Test
    fun `GTT_OFFICIAL mode queries only GTT plus secondary feeds and labels fixed source`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val requestedUrls = CopyOnWriteArrayList<String>()
        val repo = newRepository { req ->
            val url = req.url.toString()
            requestedUrls += url
            when {
                "vehicle_position.aspx" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("2001", "15", 45.0680, 7.6840))),
                )
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T2001", vehicleId = "2001", routeId = "15U", delaySec = 60),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_15", routeId = "15U", header = "Avviso linea 15"),
                )
                else -> throw AssertionError("Unexpected URL in GTT_OFFICIAL mode: $url")
            }
        }

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "15",
            dataSourceMode = DataSourceMode.GTT_OFFICIAL,
            includeAlerts = true,
        )

        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()
        assertEquals(listOf("2001"), snap.allVehicles.map { it.vehicleId })
        assertEquals(
            listOf("gtt_official", "gtt_trip_updates", "gtt_alerts"),
            snap.sourceStatuses.map { it.id },
        )
        assertEquals("1 mezzi · Fonte fissa", snap.sourceStatuses[0].detail)
        assertEquals(DataSourceMode.GTT_OFFICIAL, repo.lastDataSourceMode)
        assertFalse(requestedUrls.any { "vehicle-positions.pb" in it || "/otp/gtfs/v1" in it })
    }

    @Test
    fun `BUSONE_PROXY mode queries only BusOne plus secondary feeds and labels fixed source`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val requestedUrls = CopyOnWriteArrayList<String>()
        val repo = newRepository { req ->
            val url = req.url.toString()
            requestedUrls += url
            when {
                "vehicle-positions.pb" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("3001", "10", 45.0640, 7.6720))),
                )
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T3001", vehicleId = "3001", routeId = "10U", delaySec = 30),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_10", routeId = "10U", header = "Avviso linea 10"),
                )
                else -> throw AssertionError("Unexpected URL in BUSONE_PROXY mode: $url")
            }
        }

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "10",
            dataSourceMode = DataSourceMode.BUSONE_PROXY,
            includeAlerts = true,
        )

        assertTrue(result.isSuccess)
        val snap = result.getOrThrow()
        assertEquals(listOf("3001"), snap.allVehicles.map { it.vehicleId })
        assertEquals(
            listOf("busone_proxy", "gtt_trip_updates", "gtt_alerts"),
            snap.sourceStatuses.map { it.id },
        )
        assertEquals("1 mezzi · Fonte fissa", snap.sourceStatuses[0].detail)
        assertEquals(DataSourceMode.BUSONE_PROXY, repo.lastDataSourceMode)
        assertFalse(requestedUrls.any { "vehicle_position.aspx" in it || "/otp/gtfs/v1" in it })
    }

    @Test
    fun `MATO_LIVE mode uses MQTT live vehicles with focusLine and falls back to AUTO when focusLine is null`() = runBlocking {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val requestedUrls = CopyOnWriteArrayList<String>()
        val repo = newRepository { req ->
            val url = req.url.toString()
            requestedUrls += url
            when {
                "vehicle_position.aspx" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("4100", "4", 45.0700, 7.6850))),
                )
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T4001", vehicleId = "4001", routeId = "4U", delaySec = 45),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_mato", routeId = "4U", header = "Avviso MaTO"),
                )
                else -> httpError(req, 404)
            }
        }
        repo.matoMqttClient.isMqttConnected.set(true)
        repo.matoMqttClient.vehiclesById["4001"] = liveBus("4001", "4", 45.0710, 7.6860, "MaTO Live", nowMillis)

        val fixedRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.MATO_LIVE,
            includeAlerts = true,
        )

        assertTrue(fixedRes.isSuccess)
        val fixedSnap = fixedRes.getOrThrow()
        assertEquals(listOf("4001"), fixedSnap.allVehicles.map { it.vehicleId })
        assertEquals(
            listOf("mato_live", "gtt_trip_updates", "gtt_alerts"),
            fixedSnap.sourceStatuses.map { it.id },
        )
        assertEquals("1 mezzi · Fonte fissa", fixedSnap.sourceStatuses[0].detail)
        assertEquals(DataSourceMode.MATO_LIVE, repo.lastDataSourceMode)
        assertFalse(requestedUrls.any { "vehicle_position.aspx" in it || "vehicle-positions.pb" in it })

        // Without focusLine, MATO_LIVE degrades to effectiveMode = AUTO and queries GTT
        val autoFallbackRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = false,
            focusLine = null,
            dataSourceMode = DataSourceMode.MATO_LIVE,
            includeAlerts = false,
        )
        assertTrue(autoFallbackRes.isSuccess)
        assertEquals(DataSourceMode.AUTO, repo.lastDataSourceMode)
        assertTrue(requestedUrls.any { "vehicle_position.aspx" in it })
        assertEquals(
            listOf("mato_live", "gtt_official"),
            autoFallbackRes.getOrThrow().sourceStatuses.map { it.id },
        )
    }

    @Test
    fun `widgetFastMode queries BusOne without secondary feeds and preserves app focus and fresh snapshot`() = runBlocking {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val requestedUrls = CopyOnWriteArrayList<String>()
        var matoVehicles: List<FakeVehicle> = emptyList()
        val repo = newRepository { req ->
            val url = req.url.toString()
            requestedUrls += url
            when {
                "vehicle_position.aspx" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("5001", "4", 45.0705, 7.6865))),
                )
                "vehicle-positions.pb" in url -> okBytes(
                    req,
                    vehicleFeed(nowSec, listOf(FakeVehicle("5002", "4", 45.0725, 7.6875))),
                )
                "/otp/gtfs/v1" in url -> okJson(req, matoGraphQlJson("4", matoVehicles, nowSec))
                else -> throw AssertionError("Secondary feeds must not be called in widgetFastMode: $url")
            }
        }
        repo.lastFocusLine = "15"
        repo.lastDataSourceMode = DataSourceMode.GTT_OFFICIAL

        val widgetRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = true,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = false,
        )

        assertTrue(widgetRes.isSuccess)
        val widgetSnap = widgetRes.getOrThrow()
        assertEquals(setOf("5001", "5002"), widgetSnap.allVehicles.map { it.vehicleId }.toSet())
        // In widgetFastMode AUTO with no MaTO GQL vehicles, mato_live status is omitted
        assertEquals(listOf("gtt_official", "busone_proxy"), widgetSnap.sourceStatuses.map { it.id })
        assertEquals("15", repo.lastFocusLine)
        assertEquals(DataSourceMode.GTT_OFFICIAL, repo.lastDataSourceMode)
        // Because lastSnapshot was null, widget read becomes lastSnapshot and records official inputs
        assertSame(widgetSnap, repo.lastSnapshot)
        assertEquals(listOf("5001"), repo.lastGttRawVehicles.map { it.vehicleId })
        assertEquals(listOf("5002"), repo.lastBusOneRawVehicles.map { it.vehicleId })
        assertEquals(setOf("GTT Ufficiale", "BusOne Proxy"), repo.lastSourceReports.keys)
        assertFalse(requestedUrls.any { "trip_update" in it || "alerts" in it })

        // Second widget poll with MaTO GQL vehicle present adds mato_live first, but does not
        // overwrite an already-populated lastSourceReports or a fresh lastSnapshot (< 120s)
        matoVehicles = listOf(FakeVehicle("5003", "4", 45.0750, 7.6880))
        val secondWidgetRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = true,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = false,
        )
        assertTrue(secondWidgetRes.isSuccess)
        val secondSnap = secondWidgetRes.getOrThrow()
        assertEquals(
            listOf("mato_live", "gtt_official", "busone_proxy"),
            secondSnap.sourceStatuses.map { it.id },
        )
        assertTrue("Fresh lastSnapshot (<120s) must stay intact", repo.lastSnapshot === widgetSnap)
        assertEquals(setOf("GTT Ufficiale", "BusOne Proxy"), repo.lastSourceReports.keys)
    }

    @Test
    fun `widgetFastMode in MATO_LIVE succeeds with GraphQL vehicle and fails when empty`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        var matoVehicles: List<FakeVehicle> = listOf(FakeVehicle("5101", "4", 45.0715, 7.6865))
        val repo = newRepository { req ->
            val url = req.url.toString()
            when {
                "/otp/gtfs/v1" in url -> okJson(req, matoGraphQlJson("4", matoVehicles, nowSec))
                else -> throw AssertionError("Unexpected URL in widgetFastMode MATO_LIVE: $url")
            }
        }

        val okRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = true,
            focusLine = "4",
            dataSourceMode = DataSourceMode.MATO_LIVE,
            includeAlerts = false,
        )
        assertTrue(okRes.isSuccess)
        val snap = okRes.getOrThrow()
        assertEquals(listOf("5101"), snap.allVehicles.map { it.vehicleId })
        assertEquals(listOf("mato_live"), snap.sourceStatuses.map { it.id })
        assertEquals("1 mezzi · Fonte fissa", snap.sourceStatuses.single().detail)

        matoVehicles = emptyList()
        val failRes = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = true,
            focusLine = "4",
            dataSourceMode = DataSourceMode.MATO_LIVE,
            includeAlerts = false,
        )
        assertTrue(failRes.isFailure)
        assertTrue(failRes.exceptionOrNull() is IOException)
        assertEquals("Feed MaTO Live non raggiungibile", failRes.exceptionOrNull()?.message)
    }

    @Test
    fun `frozen GTT triggers cross-source MaTO retry and BusOne fallback and uses updated results`() = runBlocking {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val frozenGttVehicles = listOf(
            FakeVehicle("6001", "4", 45.0701, 7.6861),
            FakeVehicle("6002", "4", 45.0711, 7.6862),
            FakeVehicle("6003", "4", 45.0721, 7.6863),
            FakeVehicle("6004", "4", 45.0731, 7.6864),
        )
        val matoGqlCalls = AtomicInteger(0)
        val busOneCalls = AtomicInteger(0)
        val repo = newRepository { req ->
            val url = req.url.toString()
            when {
                "vehicle_position.aspx" in url -> okBytes(req, vehicleFeed(nowSec, frozenGttVehicles))
                "/otp/gtfs/v1" in url -> {
                    val call = matoGqlCalls.incrementAndGet()
                    if (call == 1) {
                        okJson(req, matoGraphQlJson("4", emptyList(), nowSec))
                    } else {
                        okJson(
                            req,
                            matoGraphQlJson("4", listOf(FakeVehicle("6010", "4", 45.0755, 7.6875)), nowSec),
                        )
                    }
                }
                "vehicle-positions.pb" in url -> {
                    busOneCalls.incrementAndGet()
                    okBytes(
                        req,
                        vehicleFeed(nowSec, listOf(FakeVehicle("6020", "4", 45.0765, 7.6885))),
                    )
                }
                else -> httpError(req, 404)
            }
        }

        // Pre-seed two earlier polls at identical coordinates (>105s span) so the 3rd poll marks GTT frozen
        val seedVehicles = frozenGttVehicles.map {
            liveBus(it.id, it.line, it.lat, it.lon, "GTT Ufficiale", nowMillis - 120_000L)
        }
        repo.sourceHealthTracker.recordAndEvaluate("GTT Ufficiale", seedVehicles, "4", nowMillis - 120_000L)
        repo.sourceHealthTracker.recordAndEvaluate("GTT Ufficiale", seedVehicles, "4", nowMillis - 60_000L)

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = false,
        )

        assertTrue(result.isSuccess)
        assertEquals("Initial + retry MaTO GraphQL calls expected", 2, matoGqlCalls.get())
        assertEquals("BusOne fallback must run when GTT is frozen", 1, busOneCalls.get())

        val snap = result.getOrThrow()
        val ids = snap.allVehicles.map { it.vehicleId }.toSet()
        assertTrue("Retried MaTO vehicle must be present", "6010" in ids)
        assertTrue("Fallback BusOne vehicle must be present", "6020" in ids)
        assertEquals(
            listOf("mato_live", "gtt_official", "busone_proxy"),
            snap.sourceStatuses.map { it.id },
        )
        assertTrue(
            "Expected MaTO status to signal active priority, got: ${snap.sourceStatuses[0].detail}",
            snap.sourceStatuses[0].detail.contains("Priorità attiva"),
        )
        assertEquals("GPS fermi · fallback attivo", snap.sourceStatuses[1].detail)
        assertTrue(
            "Expected BusOne status to signal active fallback, got: ${snap.sourceStatuses[2].detail}",
            snap.sourceStatuses[2].detail.contains("Fallback attivo"),
        )
        assertTrue(repo.lastSourceReports["GTT Ufficiale"]?.isFrozenForLine("4", "4") == true)
        assertNotNull(repo.lastSourceReports["MaTO Live"])
        assertNotNull(repo.lastSourceReports["BusOne Proxy"])
        assertEquals(listOf("6010"), repo.lastMatoGqlRawVehicles.map { it.vehicleId })
        assertEquals(listOf("6020"), repo.lastBusOneRawVehicles.map { it.vehicleId })
    }

    @Test
    fun `total failure in GTT_OFFICIAL returns exact exception after persisting trip updates alerts and source reports`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val exactGttErr = ExactFeedException("gtt", "gtt_exact_failure_instance")
        val repo = newRepository(
            onNewCall = { req ->
                if ("vehicle_position.aspx" in req.url.toString()) throw exactGttErr
            },
        ) { req ->
            val url = req.url.toString()
            when {
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T7001", vehicleId = "7001", routeId = "4U", delaySec = 90),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_before_gtt_fail", routeId = "4U", header = "Avviso prima del guasto GTT"),
                )
                else -> httpError(req, 503)
            }
        }
        repo.lastSourceReports = mapOf("Stale" to dummyReport("Stale"))

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.GTT_OFFICIAL,
            includeAlerts = true,
        )

        assertTrue(result.isFailure)
        assertSame(exactGttErr, result.exceptionOrNull())
        assertEquals(1, repo.lastTripUpdates.size)
        assertEquals("T7001", repo.lastTripUpdates.single().tripId)
        assertTrue(repo.lastTripUpdatesFetchMillis > 0L)
        assertEquals(1, repo.cachedAlerts.size)
        assertEquals("alert_before_gtt_fail", repo.cachedAlerts.single().id)
        assertTrue(repo.lastAlertsFetchMillis > 0L)
        assertTrue("lastSourceReports must be written before early return", repo.lastSourceReports.isEmpty())
    }

    @Test
    fun `total failure in BUSONE_PROXY returns exact exception after persisting trip updates alerts and source reports`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val exactBusOneErr = ExactFeedException("busone", "busone_exact_failure_instance")
        val repo = newRepository(
            onNewCall = { req ->
                if ("vehicle-positions.pb" in req.url.toString()) throw exactBusOneErr
            },
        ) { req ->
            val url = req.url.toString()
            when {
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T7002", vehicleId = "7002", routeId = "10U", delaySec = 15),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_before_busone_fail", routeId = "10U", header = "Avviso prima del guasto BusOne"),
                )
                else -> httpError(req, 503)
            }
        }
        repo.lastSourceReports = mapOf("Stale" to dummyReport("Stale"))

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "10",
            dataSourceMode = DataSourceMode.BUSONE_PROXY,
            includeAlerts = true,
        )

        assertTrue(result.isFailure)
        assertSame(exactBusOneErr, result.exceptionOrNull())
        assertEquals(1, repo.lastTripUpdates.size)
        assertEquals("T7002", repo.lastTripUpdates.single().tripId)
        assertEquals(1, repo.cachedAlerts.size)
        assertEquals("alert_before_busone_fail", repo.cachedAlerts.single().id)
        assertTrue(repo.lastSourceReports.isEmpty())
    }

    @Test
    fun `total failure in MATO_LIVE returns IOException after persisting trip updates alerts and source reports`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val repo = newRepository { req ->
            val url = req.url.toString()
            when {
                "/otp/gtfs/v1" in url -> okJson(req, matoGraphQlJson("4", emptyList(), nowSec))
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T7003", vehicleId = "7003", routeId = "4U", delaySec = 40),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_before_mato_fail", routeId = "4U", header = "Avviso prima del guasto MaTO"),
                )
                else -> httpError(req, 503)
            }
        }
        repo.lastSourceReports = mapOf("Stale" to dummyReport("Stale"))

        val result = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.MATO_LIVE,
            includeAlerts = true,
        )

        assertTrue(result.isFailure)
        val err = result.exceptionOrNull()
        assertTrue("Expected IOException, got $err", err is IOException)
        assertEquals("Feed MaTO Live non raggiungibile", err?.message)
        assertEquals(1, repo.lastTripUpdates.size)
        assertEquals("T7003", repo.lastTripUpdates.single().tripId)
        assertEquals(1, repo.cachedAlerts.size)
        assertEquals("alert_before_mato_fail", repo.cachedAlerts.single().id)
        assertTrue(repo.lastSourceReports.isEmpty())
    }

    @Test
    fun `total failure in AUTO prioritizes GTT error writes metadata and preserves reports in widgetFastMode`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val exactGttErr = ExactIoException("gtt", "auto_gtt_primary_error")
        val exactBusOneErr = ExactIoException("busone", "auto_busone_secondary_error")
        val repo = newRepository(
            onNewCall = { req ->
                val url = req.url.toString()
                if ("vehicle_position.aspx" in url) throw exactGttErr
                if ("vehicle-positions.pb" in url) throw exactBusOneErr
            },
        ) { req ->
            val url = req.url.toString()
            when {
                "/otp/gtfs/v1" in url -> okJson(req, matoGraphQlJson("4", emptyList(), nowSec))
                "trip_update" in url -> okBytes(
                    req,
                    tripUpdatesFeed(nowSec, tripId = "T7004", vehicleId = "7004", routeId = "4U", delaySec = 75),
                )
                "alerts.aspx" in url -> okBytes(
                    req,
                    alertsFeed(nowSec, id = "alert_before_auto_fail", routeId = "4U", header = "Avviso prima del guasto AUTO"),
                )
                else -> httpError(req, 503)
            }
        }
        repo.lastSourceReports = mapOf("Stale" to dummyReport("Stale"))

        val fullFail = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = true,
        )

        assertTrue(fullFail.isFailure)
        assertSame(exactGttErr, fullFail.exceptionOrNull())
        assertEquals(1, repo.lastTripUpdates.size)
        assertEquals("T7004", repo.lastTripUpdates.single().tripId)
        assertEquals(1, repo.cachedAlerts.size)
        assertEquals("alert_before_auto_fail", repo.cachedAlerts.single().id)
        assertTrue(repo.lastSourceReports.isEmpty())

        // In widgetFastMode with pre-existing lastSourceReports and only off-focus MaTO vehicles,
        // AUTO fails with the same GTT error and does not wipe lastSourceReports.
        val existingReports = mapOf("Preserved" to dummyReport("Preserved"))
        repo.lastSourceReports = existingReports
        val widgetFail = repo.fetchLiveVehicles(
            includeSecondaryFeeds = false,
            widgetFastMode = true,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = false,
        )
        assertTrue(widgetFail.isFailure)
        assertSame(exactGttErr, widgetFail.exceptionOrNull())
        assertEquals(existingReports, repo.lastSourceReports)
    }

    @Test
    fun `AUTO mode succeeds in MaTO-only fallback when GTT and BusOne fail but focused MQTT stream is connected`() = runBlocking {
        val nowSec = System.currentTimeMillis() / 1000L
        val repo = newRepository { req ->
            val url = req.url.toString()
            when {
                "vehicle_position.aspx" in url -> throw IOException("gtt offline")
                "vehicle-positions.pb" in url -> throw IOException("busone offline")
                "/otp/gtfs/v1" in url -> okJson(req, matoGraphQlJson("4", emptyList(), nowSec))
                else -> httpError(req, 503)
            }
        }
        repo.matoMqttClient.isMqttConnected.set(true)

        val res = repo.fetchLiveVehicles(
            includeSecondaryFeeds = true,
            widgetFastMode = false,
            focusLine = "4",
            dataSourceMode = DataSourceMode.AUTO,
            includeAlerts = false,
        )

        assertTrue("Connected focused MQTT stream should prevent total AUTO failure", res.isSuccess)
        val snap = res.getOrThrow()
        assertTrue(snap.allVehicles.isEmpty())
        assertFalse(snap.healthyOfficialGtfsOnline)
        assertTrue(repo.matoMqttClient.isMatoOnlyFallbackActive())
        assertEquals(
            listOf("mato_live", "gtt_official", "busone_proxy", "gtt_trip_updates"),
            snap.sourceStatuses.map { it.id },
        )
        assertTrue(snap.sourceStatuses[0].isOnline)
        assertFalse(snap.sourceStatuses[1].isOnline)
        assertFalse(snap.sourceStatuses[2].isOnline)
    }

    private fun dummyReport(name: String) = SourceHealthReport(
        sourceName = name,
        status = SourceMotionStatus.WARMING_UP,
        fleetFrozen = false,
        focusLineFrozen = false,
        observedNonDepotCount = 1,
        movingCount = 0,
        frozenDurationSeconds = 0L,
        confirmedMovingVehicleIds = emptySet(),
        stuckVehicleIds = emptySet(),
        latestPositions = emptyMap(),
    )

    // Minimal GTFS-RT protobuf builders matching GtfsRtProtobufParser wire format
    private fun ByteArrayOutputStream.varint(value: Long) {
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            write((v.toInt() and 0x7F) or 0x80)
            v = v ushr 7
        }
        write(v.toInt())
    }

    private fun message(build: ByteArrayOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().apply(build).toByteArray()

    private fun ByteArrayOutputStream.number(field: Int, value: Long) {
        varint((field shl 3).toLong())
        varint(value)
    }

    private fun ByteArrayOutputStream.float(field: Int, value: Float) {
        varint((field shl 3 or 5).toLong())
        val bits = value.toRawBits()
        repeat(4) { write(bits ushr (8 * it) and 0xFF) }
    }

    private fun ByteArrayOutputStream.bytes(field: Int, value: ByteArray) {
        varint((field shl 3 or 2).toLong())
        varint(value.size.toLong())
        write(value)
    }

    private fun ByteArrayOutputStream.text(field: Int, value: String) = bytes(field, value.toByteArray())

    private fun feed(nowSec: Long, entities: List<Pair<String, Pair<Int, ByteArray>>>): ByteArray = message {
        bytes(1, message { text(1, "2.0"); number(3, nowSec) })
        for ((id, payload) in entities) {
            bytes(2, message { text(1, id); bytes(payload.first, payload.second) })
        }
    }

    private fun vehicleFeed(nowSec: Long, vehicles: List<FakeVehicle>): ByteArray =
        feed(
            nowSec,
            vehicles.map { v ->
                v.id to (
                    4 to message {
                        bytes(1, message { text(1, "T${v.id}"); text(5, "${v.line}U"); number(6, v.direction.toLong()) })
                        bytes(2, message { float(1, v.lat.toFloat()); float(2, v.lon.toFloat()); float(3, 45f); float(5, 6f) })
                        number(4, 2)
                        number(5, nowSec - 5)
                        bytes(8, message { text(1, v.id); text(2, v.id) })
                    }
                    )
            },
        )

    private fun tripUpdatesFeed(
        nowSec: Long,
        tripId: String,
        vehicleId: String,
        routeId: String,
        delaySec: Int,
    ): ByteArray = feed(
        nowSec,
        listOf(
            "tu_$tripId" to (
                3 to message {
                    bytes(1, message { text(1, tripId); text(5, routeId) })
                    bytes(3, message { text(1, vehicleId); text(2, vehicleId) })
                    number(4, nowSec)
                    number(5, delaySec.toLong())
                }
                ),
        ),
    )

    private fun alertsFeed(
        nowSec: Long,
        id: String,
        routeId: String,
        header: String,
    ): ByteArray = feed(
        nowSec,
        listOf(
            id to (
                5 to message {
                    bytes(1, message { number(1, nowSec - 300); number(2, nowSec + 3_600) })
                    bytes(5, message { text(2, routeId) })
                    bytes(10, message { bytes(1, message { text(1, header); text(2, "it") }) })
                    bytes(11, message { bytes(1, message { text(1, "$header — dettaglio"); text(2, "it") }) })
                }
                ),
        ),
    )
}
