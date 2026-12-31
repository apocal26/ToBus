package com.tobus.data.network

import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.data.realtime.mato.startKeepAliveLoop
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MatoMqttLifecycleTest {

    @After
    fun restoreSourceSwitch() = SourceSwitch.resetForTest()

    private fun dummyWebSocket(): WebSocket = object : WebSocket {
        override fun request(): Request = Request.Builder().url("https://mapi.5t.torino.it/scre").build()
        override fun queueSize(): Long = 0L
        override fun send(text: String): Boolean = true
        override fun send(bytes: ByteString): Boolean = true
        override fun close(code: Int, reason: String?): Boolean = true
        override fun cancel() = Unit
    }

    @Test
    fun `startKeepAliveLoop does not spawn or store a job after stop or superseded generation`() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        client.stop()
        val staleGen = client.connectionGen.get() - 1L

        client.startKeepAliveLoop(dummyWebSocket(), staleGen)
        assertNull("keepAliveJob must remain null when client is stopped / generation superseded", client.keepAliveJob)
    }

    @Test
    fun `mqtt client does not dial or loop reconnects when MATO source is switched off`() = runBlocking {
        SourceSwitch.resetForTest(setOf(RemoteSource.MATO))
        val dialAttempts = AtomicInteger(0)
        val focusedCallbacks = AtomicInteger(0)
        val httpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                dialAttempts.incrementAndGet()
                SourceSwitch.intercept(chain)
            }
            .build()

        val client = MatoMqttLiveClient { httpClient }
        try {
            client.start("4") { focusedCallbacks.incrementAndGet() }
            delay(200L)
            client.ensureHealthyConnection(System.currentTimeMillis() + 5_000L)
            delay(200L)

            assertEquals("Must not attempt WebSocket dial while MATO is switched off", 0, dialAttempts.get())
            assertNull("Must not schedule reconnect loop while MATO is switched off", client.reconnectJob)
            assertEquals("Must not fire error-driven focused update callbacks while MATO is off", 0, focusedCallbacks.get())
        } finally {
            client.stop()
        }
    }
}
