package com.tobus.data.network

import com.tobus.data.realtime.mato.MatoMqttLiveClient
import java.nio.charset.StandardCharsets
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatoMqttBroadFallbackTest {

    private class RecordingWebSocket : WebSocket {
        val sentFrames = mutableListOf<ByteArray>()

        override fun request(): Request = Request.Builder().url("https://mapi.5t.torino.it/scre").build()
        override fun queueSize(): Long = 0L
        override fun send(text: String): Boolean = true
        override fun send(bytes: ByteString): Boolean {
            sentFrames.add(bytes.toByteArray())
            return true
        }
        override fun close(code: Int, reason: String?): Boolean = true
        override fun cancel() = Unit
    }

    private fun decodeTopicsFromControlPacket(packet: ByteArray, expectedFirstByte: Int): List<String> {
        assertTrue("Packet too short", packet.size >= 4)
        assertEquals(expectedFirstByte, packet[0].toInt() and 0xFF)
        var idx = 1
        while (idx < packet.size && (packet[idx].toInt() and 0x80) != 0) {
            idx++
        }
        idx++ // past last remaining-length byte
        idx += 2 // skip 2-byte packetId
        val topics = mutableListOf<String>()
        val isSubscribe = expectedFirstByte == 0x82
        while (idx + 2 <= packet.size) {
            val len = ((packet[idx].toInt() and 0xFF) shl 8) or (packet[idx + 1].toInt() and 0xFF)
            idx += 2
            topics.add(String(packet, idx, len, StandardCharsets.UTF_8))
            idx += len
            if (isSubscribe) {
                idx += 1 // skip QoS byte
            }
        }
        return topics
    }

    @Test
    fun shouldAllowBroadFallback_blocksUndergroundMetroButAllowsSurfaceLinesAndM1S() {
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("METRO"))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("M1"))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("M1U"))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("M1F"))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("Metropolitana"))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine(""))
        assertFalse(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("?"))

        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("M1S"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("11"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("12"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("55"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("68"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("STAR1"))
        assertTrue(MatoMqttLiveClient.shouldAllowBroadFallbackForLine("4N"))
    }

    @Test
    fun broadAndRootWildcardFallbacks_areTrackedAndCleanlyUnsubscribed() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        val ws = RecordingWebSocket()

        // No-op when no broad fallback is active
        assertTrue(client.unsubscribeBroadFallbacks(ws, "no-op").isEmpty())
        assertTrue(ws.sentFrames.isEmpty())

        // Escalate broad + root wildcards
        client.sendBroadFallbackSubscriptions(ws)
        client.sendRootWildcardSubscriptions(ws)

        val expectedAll = (MatoMqttLiveClient.BROAD_FALLBACK_TOPICS + MatoMqttLiveClient.ROOT_WILDCARD_TOPICS).toSet()
        assertEquals(expectedAll, client.activeBroadFallbackTopics())

        val subscribedTopics = ws.sentFrames.flatMap { decodeTopicsFromControlPacket(it, 0x82) }.toSet()
        assertEquals(expectedAll, subscribedTopics)

        // Calling again while already subscribed does not duplicate SUBSCRIBE packets
        val countAfterFirst = ws.sentFrames.size
        client.sendBroadFallbackSubscriptions(ws)
        client.sendRootWildcardSubscriptions(ws)
        assertEquals(countAfterFirst, ws.sentFrames.size)

        // Unsubscribe all broad fallbacks on line switch
        ws.sentFrames.clear()
        val removed = client.unsubscribeBroadFallbacks(ws, "cambio linea → L.68").toSet()
        assertEquals(expectedAll, removed)
        assertTrue(client.activeBroadFallbackTopics().isEmpty())

        val unsubscribedTopics = ws.sentFrames.flatMap { decodeTopicsFromControlPacket(it, 0xA2) }.toSet()
        assertEquals(expectedAll, unsubscribedTopics)

        // Subsequent broad escalation on a future silent line can subscribe again cleanly
        ws.sentFrames.clear()
        client.sendBroadFallbackSubscriptions(ws)
        assertEquals(MatoMqttLiveClient.BROAD_FALLBACK_TOPICS.toSet(), client.activeBroadFallbackTopics())
        val resubscribedTopics = ws.sentFrames.flatMap { decodeTopicsFromControlPacket(it, 0x82) }.toSet()
        assertEquals(MatoMqttLiveClient.BROAD_FALLBACK_TOPICS.toSet(), resubscribedTopics)
    }
}
