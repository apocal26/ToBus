package com.tobus.data.network

import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.mato.MatoMqttCodec
import com.tobus.data.remote.AppNotice
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SourceSwitchTest {
    @get:Rule val folder = TemporaryFolder()

    @After fun allOn() = SourceSwitch.resetForTest()

    /** Answers one request, then closes. */
    private fun serve(status: String, body: String): String {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            server.use { s ->
                s.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    socket.getOutputStream().write(
                        "HTTP/1.1 $status\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray(),
                    )
                }
            }
        }
        return "http://127.0.0.1:${server.localPort}/sources.json"
    }

    @Test fun `every address the app reads belongs to the right source`() {
        fun of(url: String) = RemoteSource.of(url.toHttpUrl())
        GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS.forEach { assertEquals(RemoteSource.MATO, of(it)) }
        // OkHttp turns wss:// into https:// before the interceptors see it
        MatoMqttCodec.HANDSHAKE_PROFILES.forEach { assertEquals(RemoteSource.MATO, of(it.url.replace("wss://", "https://"))) }
        assertEquals(RemoteSource.PALINA, of("https://www.gtt.to.it/cms/index.php?option=com_gtt&task=palina.getTransitiOld&palina=39"))
        assertEquals(RemoteSource.GTT_TIMETABLES, of("https://www.gtt.to.it/open_data/gtt_gtfs.zip"))
        assertEquals(RemoteSource.GTT_LIVE, of("https://percorsieorari.gtt.to.it/das_gtfsrt/alerts.aspx"))
        assertEquals(RemoteSource.BUSONE, of("https://proxy.busone.app/gtt/gtfs.zip"))
        assertEquals(RemoteSource.OSM_TILES, of("https://a.tile.openstreetmap.fr/osmfr/1/1/1.png"))
        assertNull(of("https://tiles.openfreemap.org/planet"))
    }

    @Test fun `a source that is off fails like one that does not answer, the others go on`() {
        SourceSwitch.resetForTest(setOf(RemoteSource.MATO))
        val client = OkHttpClient.Builder().addInterceptor(SourceSwitch).build()
        val refused = assertThrows(IOException::class.java) {
            client.newCall(Request.Builder().url("https://plan.muoversiatorino.it/otp/routers/mato/index/graphql").build()).execute()
        }
        assertTrue(refused.message.orEmpty().contains("mato"))
        client.newCall(Request.Builder().url(serve("200 OK", "x")).build()).execute().use { assertEquals("x", it.body?.string()) }
    }

    @Test fun `the list is kept for the next start`() = runBlocking {
        val stored = File(folder.root, "sources.json")
        SourceSwitch.refresh(stored, serve("200 OK", """{"off": ["palina", "mato", "unknown"]}"""))
        SourceSwitch.resetForTest()
        SourceSwitch.attach(folder.root)
        assertTrue(SourceSwitch.isOff(RemoteSource.PALINA) && SourceSwitch.isOff(RemoteSource.MATO))
        assertEquals(false, SourceSwitch.isOff(RemoteSource.GTT_LIVE))
    }

    @Test fun `a missing or broken list does not turn a source on again`() = runBlocking {
        val stored = File(folder.root, "sources.json").apply { writeText("""{"off": ["mato"]}""") }
        SourceSwitch.attach(folder.root)
        SourceSwitch.refresh(stored, serve("404 Not Found", "no"))
        SourceSwitch.refresh(stored, serve("200 OK", "<html>"))
        assertTrue(SourceSwitch.isOff(RemoteSource.MATO))
        SourceSwitch.refresh(stored, serve("200 OK", """{"off": []}"""))
        assertEquals(false, SourceSwitch.isOff(RemoteSource.MATO))
    }

    @Test fun `the file in the repository is valid`() {
        val file = listOf(File("config/sources.json"), File("../config/sources.json")).first { it.exists() }
        val text = file.readText()
        assertNotNull(SourceSwitch.parse(text))
        // A notice that is wrong or too long is dropped in silence on the phones: here it is told before it is published
        if ("notice" in text) assertNotNull("The notice in config/sources.json is not valid", AppNotice.parse(text))
    }
}
