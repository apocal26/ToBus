package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.LastPalinaBoards
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Stop 1949 on 25/12/2026: one missed answer from GTT must not change the minutes on the board. */
@RunWith(RobolectricTestRunner::class)
class LastPalinaBoardsTest {
    private val stop = TransitStop("1041", "1949", "D'AZEGLIO", 45.05958, 7.68749, directionId = 0)
    private val readAt = 1_798_184_590_000L // 08:43:10
    private val board = """[{"Linea":"33","PassaggiRT":["08:45","09:00"],"PassaggiPR":["08:50","09:14","09:38"],"Direzione":"VAL SALICE, PIAZZALE ADUA"},{"Linea":"9","PassaggiRT":["08:53","09:07"],"PassaggiPR":["08:39","09:03","09:19","09:38"],"Direzione":"SAN SALVARIO, CORSO D'AZEGLIO (TO EXPO)"}]"""
    private val boards = LastPalinaBoards()

    /** Reads the board through the real client; [body] null = connection lost. */
    private fun read(nowMillis: Long, code: Int = 200, body: String?): List<StopArrival> = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            if (body == null) throw IOException("timeout")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("Mock")
                .body(body.toResponseBody(null)).build()
        }.build()
        val answer = GttStopArrivalsParser.queryGttPalinaStopArrivals(client, "ToBusTest/1.0", stop, nowMillis)
        boards.resolve("1949", answer, nowMillis)
    }

    @Test
    fun `a missed answer keeps the board read just before`() {
        val first = read(readAt, body = board)
        assertEquals(4, first.count { it.isRealtime })
        assertEquals("connection lost", first, read(readAt + 20_000L, body = null))
        assertEquals("server error", first, read(readAt + 40_000L, code = 503, body = ""))
        assertEquals("error page", first, read(readAt + 60_000L, body = "<html>"))
    }

    @Test
    fun `an old board is dropped and a missed answer does not make it younger`() {
        read(readAt, body = board)
        assertTrue(read(readAt + 100_000L, body = null).isNotEmpty())
        assertTrue(read(readAt + 121_000L, body = null).isEmpty())
        assertTrue("clock moved back", read(readAt - 60_000L, body = null).isEmpty())
    }

    @Test
    fun `an empty answer is an answer`() {
        read(readAt, body = board)
        assertTrue(read(readAt + 20_000L, body = "[]").isEmpty())
        assertTrue(read(readAt + 40_000L, body = null).isEmpty())
    }
}
