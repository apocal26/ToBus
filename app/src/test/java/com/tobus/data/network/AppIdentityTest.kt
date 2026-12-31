package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.realtime.mato.MatoMqttCodec
import com.tobus.data.realtime.mato.matoSocketRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The transport services must see ToBus, not a browser on their own website: they answer the same (25/12/2026). */
@RunWith(RobolectricTestRunner::class)
class AppIdentityTest {
    private val stop = TransitStop("1041", "1949", "D'AZEGLIO", 45.05958, 7.68749, directionId = 0)
    private val requests = mutableListOf<Request>()
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(403).message("Mock")
            .body("".toResponseBody(null)).build()
    }.build()

    @Before
    fun setUp() = MatoEndpointHealth.reset()

    @After
    fun tearDown() = MatoEndpointHealth.reset()

    private fun assertHonest(request: Request) {
        assertNull("${request.url}", request.header("Origin"))
        assertNull("${request.url}", request.header("Referer"))
        assertFalse("${request.url}", request.header("User-Agent").orEmpty().contains("Mozilla"))
    }

    @Test
    fun `stop boards do not pretend to come from the website`() {
        runBlocking {
            GttStopArrivalsParser.queryGttPalinaStopArrivals(client, "ToBusTest/1.0", stop, 1_798_184_590_000L)
            GttStopArrivalsParser.queryMatoStopArrivals(
                client, "ToBusTest/1.0", GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS, stop, 1_798_184_590_000L,
            )
        }
        assertEquals("palina and every MaTO endpoint", 1 + GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS.size, requests.size)
        requests.forEach(::assertHonest)
    }

    @Test
    fun `live positions are asked as ToBus`() {
        for (profile in MatoMqttCodec.HANDSHAKE_PROFILES) {
            val request = matoSocketRequest(profile)
            assertHonest(request)
            assertEquals(profile.subProtocol, request.header("Sec-WebSocket-Protocol"))
        }
    }
}
