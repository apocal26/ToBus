package com.tobus.data.network

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 25/12/2026: BusOne's copy of the GTT timetable had 14,318 runs for Christmas, GTT and MaTO 3,285. */
@RunWith(RobolectricTestRunner::class)
class ProvisionalTimetableTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val saved = File(app.filesDir, "gtt_gtfs/gtt_gtfs.zip")

    @After
    fun tearDown() {
        saved.parentFile?.deleteRecursively()
    }

    private fun timetable(feedVersion: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            entry("feed_info.txt", "feed_publisher_name,feed_version\nGruppo Torinese Trasporti S.p.A,$feedVersion\n".toByteArray())
            entry("routes.txt", "route_id\n".toByteArray())
            entry("trips.txt", "trip_id\n".toByteArray())
            entry("stops.txt", "stop_id\n".toByteArray())
            entry("filler.bin", Random(1).nextBytes(20_000)) // files under 10 KB are refused as broken
        }
        return out.toByteArray()
    }

    /** GTT's site is down, so only the BusOne copy can be downloaded. */
    private fun storeWithBusOneCopy(feedVersion: String) = GttStaticRouteStore(
        app,
        OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.host != "proxy.busone.app") throw IOException("GTT down")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(timetable(feedVersion).toResponseBody(null)).build()
        }.build(),
    )

    @Test
    fun `a copy with a provisional calendar is refused`() = runBlocking {
        val store = storeWithBusOneCopy("20261224+busone-provisional-20261225")
        store.prefetchGtfsZip()
        assertFalse(store.hasCachedGtfsZip())
    }

    /** The copy is 29 MB: with GTT down every stop opened downloaded it again, only to refuse it. */
    @Test
    fun `a refused copy is downloaded once, until BusOne publishes another`() = runBlocking {
        var published = "20261224+busone-provisional-20261225"
        var downloads = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.host != "proxy.busone.app") throw IOException("GTT down")
            val etag = "\"$published\""
            val isKnown = chain.request().header("If-None-Match") == etag
            if (!isKnown) downloads++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).header("ETag", etag)
                .code(if (isKnown) 304 else 200).message("")
                .body((if (isKnown) ByteArray(0) else timetable(published)).toResponseBody(null)).build()
        }.build()

        repeat(2) { GttStaticRouteStore(app, client).prefetchGtfsZip() } // Also after the app restarts
        assertEquals(1, downloads)
        assertFalse(GttStaticRouteStore(app, client).hasCachedGtfsZip())

        published = "20261226"
        GttStaticRouteStore(app, client).prefetchGtfsZip()
        assertTrue(GttStaticRouteStore(app, client).hasCachedGtfsZip())
    }

    @Test
    fun `a faithful copy is still a fallback`() = runBlocking {
        val store = storeWithBusOneCopy("20261224")
        store.prefetchGtfsZip()
        assertTrue(store.hasCachedGtfsZip())
    }

    @Test
    fun `one saved by an older version is dropped`() {
        saved.parentFile!!.mkdirs()
        saved.writeBytes(timetable("20261224+busone-provisional-20261225"))
        assertFalse(GttStaticRouteStore(app).hasCachedGtfsZip())
        saved.writeBytes(timetable("20261224"))
        assertTrue(GttStaticRouteStore(app).hasCachedGtfsZip())
    }

    private val eightDaysAgo get() = System.currentTimeMillis() - 8L * 24L * 60L * 60L * 1000L

    /** The mark of the refused copy stayed after a good one: the weekly check downloaded that good one again. */
    @Test
    fun `an accepted copy is not downloaded again at the next check`() = runBlocking {
        var published = "20261224+busone-provisional-20261225"
        var downloads = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (chain.request().url.host != "proxy.busone.app") throw IOException("GTT down")
            val etag = "\"$published\""
            val isKnown = chain.request().header("If-None-Match") == etag
            if (!isKnown) downloads++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).header("ETag", etag)
                .code(if (isKnown) 304 else 200).message("")
                .body((if (isKnown) ByteArray(0) else timetable(published)).toResponseBody(null)).build()
        }.build()
        GttStaticRouteStore(app, client).prefetchGtfsZip()
        published = "20261226"
        GttStaticRouteStore(app, client).prefetchGtfsZip()
        assertEquals(2, downloads)

        // A week later
        saved.setLastModified(eightDaysAgo)
        val meta = File(saved.parentFile, "gtt_gtfs.meta")
        meta.writeText(meta.readLines().take(2).joinToString("\n") + "\n$eightDaysAgo")
        GttStaticRouteStore(app, client).prefetchGtfsZip()
        assertEquals(2, downloads)
    }

    /** Each attempt can take 15 seconds, and stop cards, timetables and paths wait for it one after the other. */
    @Test
    fun `an old timetable is used at once while GTT does not answer`() = runBlocking {
        saved.parentFile!!.mkdirs()
        saved.writeBytes(timetable("20261216"))
        saved.setLastModified(eightDaysAgo)
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor { _ ->
            attempts++
            throw IOException("nobody answers")
        }.build()
        val store = GttStaticRouteStore(app, client)
        repeat(3) { store.prefetchGtfsZip() }
        assertEquals("GTT and BusOne asked once each", 2, attempts)
        assertTrue(store.hasCachedGtfsZip())
    }

    @Test
    fun `a timetable saved with the clock ahead is refreshed once the clock is corrected`() = runBlocking {
        saved.parentFile!!.mkdirs()
        saved.writeBytes(timetable("20261216"))
        saved.setLastModified(System.currentTimeMillis() + 30L * 24L * 60L * 60L * 1000L)
        var attempts = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            attempts++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(timetable("20261226").toResponseBody(null)).build()
        }.build()
        GttStaticRouteStore(app, client).prefetchGtfsZip()
        assertEquals("A file stamped in the future must be refreshed", 1, attempts)
    }
}
