package com.tobus.data.realtime.mato

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Pure MQTT 3.1 / 3.1.1 packet encoders, 5T/MaTO topic group builders, and kinematic/timestamp
 * anti-teleport helpers used by [MatoMqttLiveClient].
 */
internal object MatoMqttCodec {

    data class HandshakeProfile(
        val label: String,
        val url: String,
        val subProtocol: String?,
        val useMqtt31: Boolean = false,
    )

    val HANDSHAKE_PROFILES = listOf(
        HandshakeProfile("scre-443-mqtt", "wss://mapi.5t.torino.it:443/scre", "mqtt", useMqtt31 = false),
        HandshakeProfile("scre-443-mqttv31", "wss://mapi.5t.torino.it:443/scre", "mqttv3.1", useMqtt31 = false),
        HandshakeProfile("scre-both", "wss://mapi.5t.torino.it/scre", "mqtt, mqttv3.1", useMqtt31 = false),
        HandshakeProfile("scre-mqisdp", "wss://mapi.5t.torino.it:443/scre", "mqttv3.1", useMqtt31 = true),
        HandshakeProfile("scre-nosub", "wss://mapi.5t.torino.it/scre", null, useMqtt31 = false),
    )

    val BROAD_FALLBACK_TOPICS = listOf(
        "/ALL",
        "ALL",
        "/map/v1/eta/#",
        "/gtfsrt/vp/#",
        "/hfp/v2/journey/ongoing/vp/#",
        "/+/#",
        "+/#",
    )

    val ROOT_WILDCARD_TOPICS = listOf("/#", "#")

    /**
     * Underground Turin Metro (`METRO` / `M1`) has no surface GPS feed on 5T MaTO, so
     * escalating to citywide `/ALL` or `/#` only wastes mobile bandwidth and CPU parsing
     * ~170 unrelated buses per second. Surface Metro replacement (`M1S`) and all regular
     * bus/tram lines keep normal staged escalation.
     */
    fun shouldAllowBroadFallbackForLine(lineCode: String): Boolean {
        val norm = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (norm.isEmpty() || norm == "?") return false
        return !GtfsRtProtobufParser.isNonLiveTrackedLine(norm)
    }

    fun buildLineSubscriptionGroups(lineCode: String): List<List<String>> {
        val base = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (base.isEmpty() || base == "?") return emptyList()
        val primaryVariants = linkedSetOf<String>().apply {
            if (!base.endsWith("U")) add("${base}U")
            add(base)
            for (alt in GtfsRtProtobufParser.alternateFeedQueryCodes(base)) {
                if (!alt.contains(' ') && !alt.contains('+')) { // "+" is a wildcard in MQTT topics
                    if (!alt.endsWith("U") && !alt.endsWith("/")) add("${alt}U")
                    add(alt)
                }
            }
        }
        val allVariants = linkedSetOf<String>().apply {
            addAll(primaryVariants)
            if (base.all { it.isDigit() } ||
                (base.length >= 2 && base.endsWith("B") && base.dropLast(1).all { it.isDigit() })
            ) {
                add("${base}F")
                add("${base}E")
            }
        }

        val exactPrimary = mutableListOf<String>()
        val wildcardGroup = mutableListOf<String>()
        val prefixedGroup = mutableListOf<String>()
        val gtfsRtGroup = mutableListOf<String>()

        // Group 0: Minimal, non-overlapping primary 5T topics (avoids 40-topic duplicate delivery bursts!)
        for (v in primaryVariants) {
            exactPrimary.add("/$v/+")
            exactPrimary.add("/$v")
            exactPrimary.add("$v/+")
            exactPrimary.add(v)
        }

        // Group 1: Secondary prefixed/wildcard topics (sent ONLY if Group 0 stays silent)
        for (v in primaryVariants) {
            wildcardGroup.add("/gtt:$v")
            wildcardGroup.add("gtt:$v")
            wildcardGroup.add("/map/v1/eta/$v")
            wildcardGroup.add("/map/v1/eta/$v/+")
            wildcardGroup.add("/map/v1/eta/gtt:$v")
            wildcardGroup.add("/gtt/$v")
        }
        for (v in allVariants) {
            wildcardGroup.add("/$v/#")
            wildcardGroup.add("$v/#")
            wildcardGroup.add("/map/v1/eta/$v/#")
            wildcardGroup.add("/map/v1/eta/gtt:$v/#")
            if (v !in primaryVariants) {
                wildcardGroup.add("/$v")
                wildcardGroup.add(v)
            }
        }

        // Group 2: Prefixed GTT / 5T topics
        for (v in allVariants) {
            prefixedGroup.add("/gtt/$v/#")
            prefixedGroup.add("gtt/$v/#")
            prefixedGroup.add("/+/$v/#")
            prefixedGroup.add("+/$v/#")
            prefixedGroup.add("/gtt:$v/#")
            prefixedGroup.add("gtt:$v/#")
        }

        // Group 3: Digitransit GTFS-RT & HFP topics across 1, 2, and 3 intermediate hierarchy levels
        for (v in primaryVariants) {
            gtfsRtGroup.add("/gtfsrt/vp/+/$v/#")
            gtfsRtGroup.add("/gtfsrt/vp/+/+/$v/#")
            gtfsRtGroup.add("/gtfsrt/vp/+/+/+/$v/#")
            gtfsRtGroup.add("/gtfsrt/vp/+/+/+/gtt:$v/#")
            gtfsRtGroup.add("/hfp/v2/journey/ongoing/vp/+/+/+/$v/#")
        }

        return listOf(
            exactPrimary.distinct(),
            wildcardGroup.distinct(),
            prefixedGroup.distinct(),
            gtfsRtGroup.distinct(),
        )
    }

    fun encodeConnectPacket(
        clientId: String,
        keepAliveSec: Int = 45,
        useMqtt31: Boolean = false,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        if (useMqtt31) {
            writeMqttString(body, "MQIsdp")
            body.write(0x03) // MQTT 3.1
        } else {
            writeMqttString(body, "MQTT")
            body.write(0x04) // MQTT 3.1.1
        }
        body.write(0x02) // Clean Session
        body.write((keepAliveSec ushr 8) and 0xFF)
        body.write(keepAliveSec and 0xFF)
        writeMqttString(body, clientId)
        return wrapFixedHeader(0x10, body.toByteArray())
    }

    fun encodeSubscribePacket(
        packetId: Int,
        topics: List<String>,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId ushr 8) and 0xFF)
        body.write(packetId and 0xFF)
        for (topic in topics) {
            writeMqttString(body, topic)
            body.write(0x00) // QoS 0
        }
        return wrapFixedHeader(0x82, body.toByteArray())
    }

    fun encodeUnsubscribePacket(
        packetId: Int,
        topics: List<String>,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write((packetId ushr 8) and 0xFF)
        body.write(packetId and 0xFF)
        for (topic in topics) {
            writeMqttString(body, topic)
        }
        return wrapFixedHeader(0xA2, body.toByteArray())
    }

    fun encodePubAckPacket(packetId: Int): ByteArray = byteArrayOf(
        0x40,
        0x02,
        ((packetId ushr 8) and 0xFF).toByte(),
        (packetId and 0xFF).toByte(),
    )

    fun encodePingReqPacket(): ByteArray = byteArrayOf(0xC0.toByte(), 0x00)

    fun encodeDisconnectPacket(): ByteArray = byteArrayOf(0xE0.toByte(), 0x00)

    private fun writeMqttString(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun wrapFixedHeader(firstByte: Int, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(payload.size + 5)
        out.write(firstByte)
        var x = payload.size
        do {
            var encoded = x and 0x7F
            x = x ushr 7
            if (x > 0) encoded = encoded or 0x80
            out.write(encoded)
        } while (x > 0)
        out.write(payload)
        return out.toByteArray()
    }

    fun isRegressiveTimestamp(existingTsSec: Long, incomingTsSec: Long): Boolean {
        return existingTsSec > 0L && incomingTsSec > 0L && incomingTsSec < existingTsSec - 5L
    }

    fun isRegressiveTimestamp(prev: BusVehicle, candidate: BusVehicle): Boolean {
        return isRegressiveTimestamp(prev.timestampSeconds, candidate.timestampSeconds)
    }

    fun isImplausibleKinematicJump(prev: BusVehicle, candidate: BusVehicle): Boolean {
        if (!prev.lineCode.equals(candidate.lineCode, ignoreCase = true)) {
            return false
        }
        val distM = GttVehicleMergeEngine.haversineMeters(
            prev.latitude,
            prev.longitude,
            candidate.latitude,
            candidate.longitude,
        )
        val dtSec = if (prev.timestampSeconds > 0L && candidate.timestampSeconds > prev.timestampSeconds) {
            candidate.timestampSeconds - prev.timestampSeconds
        } else {
            ((candidate.fetchedAtMillis - prev.fetchedAtMillis) / 1000L).coerceAtLeast(1L)
        }
        val minJumpDistM = (85.0 + dtSec * 15.0).coerceAtMost(380.0)
        return dtSec in 1L..45L &&
            distM > minJumpDistM &&
            ((distM / dtSec.toDouble()) * 3.6) > 135.0
    }

    fun acceptsKinematicUpdate(
        prev: BusVehicle,
        candidate: BusVehicle,
        pendingOutlier: BusVehicle?,
    ): Boolean {
        if (!isImplausibleKinematicJump(prev, candidate)) {
            return true
        }
        if (pendingOutlier != null) {
            val pendingDistM = GttVehicleMergeEngine.haversineMeters(
                pendingOutlier.latitude,
                pendingOutlier.longitude,
                candidate.latitude,
                candidate.longitude,
            )
            val ageSincePendingMs = candidate.fetchedAtMillis - pendingOutlier.fetchedAtMillis
            if (pendingDistM <= 180.0 &&
                ageSincePendingMs in 0L..90_000L &&
                !isImplausibleKinematicJump(pendingOutlier, candidate)
            ) {
                return true
            }
        }
        return false
    }
}
