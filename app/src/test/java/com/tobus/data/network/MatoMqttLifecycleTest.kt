package com.tobus.data.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.Assert.assertNull
import org.junit.Test

class MatoMqttLifecycleTest {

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
}
