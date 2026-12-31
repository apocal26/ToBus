package com.tobus.data.network

import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Captive portals, WAFs and broken ASPX pages often reply HTTP 200 with an empty body or HTML.
 * GTFS-RT fetchers must reject non-protobuf HTTP 200 payloads so fallback mirrors are tried and
 * cached alerts are never wiped by a bogus empty response.
 */
@RunWith(RobolectricTestRunner::class)
class GtfsRtHttpFeedValidationTest {

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
    }

    private fun validEmptyFeedMessage(timestampSec: Long = 1_798_120_200L): ByteArray {
        val header = ByteArrayOutputStream().apply {
            // field 1 (gtfs_realtime_version): "2.0"
            write(0x0A)
            write(3)
            write("2.0".toByteArray())
            // field 3 (timestamp): varint
            write(0x18)
            writeVarint(this, timestampSec)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            // FeedMessage.header (field 1, length-delimited)
            write(0x0A)
            writeVarint(this, header.size.toLong())
            write(header)
        }.toByteArray()
    }

    private fun clientReturning(answer: (url: String) -> Pair<Int, ByteArray>): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val (code, bytes) = answer(chain.request().url.toString())
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("Mock")
                .body(bytes.toResponseBody(null))
                .build()
        }.build()

    @Test
    fun `alerts feed rejects empty or HTML HTTP 200 instead of wiping cached alerts`() = runBlocking {
        val seenUrls = mutableListOf<String>()
        val emptyClient = clientReturning { url ->
            seenUrls += url
            if ("busone.app" in url) 404 to ByteArray(0) else 200 to ByteArray(0)
        }
        val emptyRes = GttRealtimeHttpFeeds(emptyClient, "Test").fetchAlertsSource(cachedAlertsCount = 5)
        assertNull("Empty 200 must not overwrite cached alerts with emptyList()", emptyRes.alerts)
        assertFalse(emptyRes.status.isOnline)
        assertTrue("Fallback mirror should be tried", seenUrls.any { "busone.app" in it })

        seenUrls.clear()
        val htmlClient = clientReturning { url ->
            seenUrls += url
            if ("busone.app" in url) 404 to ByteArray(0) else 200 to "\n<html><body>Portal</body></html>".toByteArray()
        }
        val htmlRes = GttRealtimeHttpFeeds(htmlClient, "Test").fetchAlertsSource(cachedAlertsCount = 5)
        assertNull("HTML 200 must not overwrite cached alerts", htmlRes.alerts)
        assertFalse(htmlRes.status.isOnline)
        assertTrue("Fallback mirror should be tried after HTML 200", seenUrls.any { "busone.app" in it })
    }

    @Test
    fun `vehicle and trip updates reject HTML HTTP 200 and fail over to next URL`() = runBlocking {
        val validBytes = validEmptyFeedMessage()
        val vehicleUrls = mutableListOf<String>()
        val vehicleClient = clientReturning { url ->
            vehicleUrls += url
            if ("primary" in url) 200 to "<html>captive portal</html>".toByteArray() else 200 to validBytes
        }
        val vpRes = GttRealtimeHttpFeeds(vehicleClient, "Test").fetchVehicleSource(
            id = "gtt",
            name = "GTT Ufficiale",
            urls = listOf("https://primary.test/vp", "https://fallback.test/vp"),
            nowMillis = 1_798_120_200_000L,
        )
        assertTrue("Valid fallback feed should succeed", vpRes.status.isOnline)
        assertNotNull(vpRes.snapshot)
        assertEquals(2, vehicleUrls.size)

        val tuUrls = mutableListOf<String>()
        val tuClient = clientReturning { url ->
            tuUrls += url
            if ("busone.app" in url) 200 to validBytes else 200 to "<!DOCTYPE html><html>err</html>".toByteArray()
        }
        val tuRes = GttRealtimeHttpFeeds(tuClient, "Test").fetchTripUpdatesSource()
        assertTrue("Valid BusOne fallback TripUpdates should succeed", tuRes.status.isOnline)
        assertTrue("Must try BusOne after HTML 200 on GTT", tuUrls.any { "busone.app" in it })
    }

    @Test
    fun `valid empty GTFS-RT feed with FeedHeader is accepted as online`() = runBlocking {
        val validBytes = validEmptyFeedMessage()
        val client = clientReturning { 200 to validBytes }
        val alertsRes = GttRealtimeHttpFeeds(client, "Test").fetchAlertsSource(cachedAlertsCount = 3)
        assertTrue(alertsRes.status.isOnline)
        assertEquals(emptyList<Any>(), alertsRes.alerts)
    }
}
