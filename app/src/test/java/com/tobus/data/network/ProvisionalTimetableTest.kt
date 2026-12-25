package com.tobus.data.network

import android.app.Application
import androidx.test.core.app.ApplicationProvider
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
}
