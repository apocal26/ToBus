package com.tobus.data.network

import com.tobus.data.model.transit.RoutePattern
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * With GTT unreachable and no saved timetable a line is drawn from OpenStreetMap, without stops (seen with line 35 on
 * 25/12/2026). That route was kept like the real one, so the line stayed without stops all day even after GTT was back.
 */
@RunWith(RobolectricTestRunner::class)
class FallbackRouteLifeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val cache by lazy { folder.newFolder() }
    private var overpassCalls = 0
    private var allCalls = 0

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val isOverpass = "overpass" in chain.request().url.host
        allCalls++
        if (isOverpass) overpassCalls++
        val route = """{"elements":[{"type":"relation","id":1583536,"tags":{"operator":"GTT"},"members":[{"type":"way","role":"",
            "geometry":[{"lat":45.02,"lon":7.63},{"lat":45.03,"lon":7.64}]}]}]}"""
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (isOverpass) 200 else 503).message("")
            .body((if (isOverpass) route else "").toResponseBody("application/json".toMediaType())).build()
    }.build()

    /** A new one each time, as when the app is opened again: only the files stay. */
    private fun service(): GttRouteGeometryService {
        val store = GttStaticRouteStore(RuntimeEnvironment.getApplication(), client)
        return GttRouteGeometryService({ cache }, { client }, { store }, ConcurrentHashMap(), "Test", listOf("https://overpass.test/api"))
    }

    private fun minutesPass(minutes: Long) =
        cache.listFiles()!!.forEach { it.setLastModified(System.currentTimeMillis() - minutes * 60_000L) }

    private fun gttAnswersAgain() {
        val zip = File(File(RuntimeEnvironment.getApplication().filesDir, "gtt_gtfs").apply { mkdirs() }, "gtt_gtfs.zip")
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Rome") }.format(Date())
        ZipOutputStream(zip.outputStream()).use { out ->
            fun entry(name: String, bytes: ByteArray) {
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
                out.closeEntry()
            }
            fun entry(name: String, text: String) = entry(name, text.toByteArray())
            entry("routes.txt", "route_id,route_short_name,route_long_name,route_type\n35U,35,Artom - Amendola,3")
            entry("trips.txt", "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n35U,F,T1,Nichelino,0,s")
            entry("calendar_dates.txt", "service_id,date,exception_type\nF,$today,1")
            entry("stops.txt", "stop_id,stop_code,stop_name,stop_lat,stop_lon\nA,1,Artom,45.02,7.63\nB,2,Amendola,45.03,7.64")
            entry("shapes.txt", "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\ns,45.02,7.63,1\ns,45.03,7.64,2")
            entry("stop_times.txt", "trip_id,arrival_time,departure_time,stop_id,stop_sequence\nT1,10:00:00,10:00:00,A,1\nT1,10:09:00,10:09:00,B,2")
            entry("filler.bin", Random(1).nextBytes(12_000)) // smaller files are taken for a broken download
        }
    }

    private fun stopsOf(route: List<RoutePattern>) = route.sumOf { it.stops.size }

    @Test
    fun theLineGetsItsStopsWhenGttIsBack() = runBlocking {
        assertTrue(GttRouteGeometryService.isFallbackRoute(service().fetchRoutePatterns("35")))
        minutesPass(6)
        gttAnswersAgain()

        assertEquals("line on the map", 2, stopsOf(service().fetchRoutePatterns("35")))
    }

    @Test
    fun theOtherLinesOfAStopGetTheirStopsToo() = runBlocking {
        service().fetchRoutePatterns("35")
        minutesPass(6)
        gttAnswersAgain()

        assertEquals(2, stopsOf(service().getFastRoutePatternsBatch(listOf("35"))["35"].orEmpty()))
    }

    @Test
    fun whileGttIsSilentTheRouteStaysWithoutAskingOpenStreetMapAgain() = runBlocking {
        service().fetchRoutePatterns("35")
        val inTheFirstMinutes = service().fetchRoutePatterns("35")
        minutesPass(6)
        val later = service().fetchRoutePatterns("35")
        minutesPass(6)
        val fromAStop = service().getFastRoutePatternsForLine("35")

        assertTrue(listOf(inTheFirstMinutes, later, fromAStop).all { GttRouteGeometryService.isFallbackRoute(it) })
        assertEquals(1, overpassCalls)
    }

    @Test
    fun theFavouritesArePreparedFromTheSavedTimetableAndNeverFromTheNetwork() = runBlocking {
        assertFalse(service().prepareFromSavedTimetable(listOf("35"), emptyMap()))
        assertEquals("without a timetable nothing is asked", 0, allCalls)

        gttAnswersAgain()
        assertTrue(service().prepareFromSavedTimetable(listOf("35"), emptyMap()))
        val opened = service()
        assertEquals(2, stopsOf(opened.fetchRoutePatterns("35")))
        assertTrue(opened.lastRouteLoadSummary, "Cache Disco" in opened.lastRouteLoadSummary)
        assertEquals(0, allCalls)
    }
}
