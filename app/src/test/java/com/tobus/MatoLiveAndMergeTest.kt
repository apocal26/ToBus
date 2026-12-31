package com.tobus

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.health.SourceMotionStatus
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.data.timetable.GttStaticRouteStore
import com.tobus.data.update.AppUpdateChecker
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatoLiveAndMergeTest {

    private val nowMillis = 1_760_000_000_000L
    private val nowSec = nowMillis / 1000L

    @Test
    fun mqttEncoderAndFrameAccumulatorHandleCoalescedAndFragmentedPackets() {
        val connect = MatoMqttLiveClient.encodeConnectPacket("tobus_test123", keepAliveSec = 45)
        assertEquals(0x10, connect[0].toInt() and 0xFF)
        assertTrue(String(connect, StandardCharsets.UTF_8).contains("MQTT"))
        assertTrue(String(connect, StandardCharsets.UTF_8).contains("tobus_test123"))

        val subscribe = MatoMqttLiveClient.encodeSubscribePacket(7, listOf("#", "/12U/#"))
        assertEquals(0x82, subscribe[0].toInt() and 0xFF)

        // Build coalesced CONNACK + PUBLISH(QoS 0) and split across two chunks mid-payload
        val connAck = byteArrayOf(0x20, 0x02, 0x00, 0x00)
        val publish = buildPublishPacket(
            topic = "/12U/1/9037",
            payload = """{"latitude":45.0361,"longitude":7.6285,"heading":78,"speed":24}""",
        )
        val combined = connAck + publish
        val chunk1 = combined.copyOfRange(0, 12)
        val chunk2 = combined.copyOfRange(12, combined.size)

        val acc = MatoMqttLiveClient.MqttFrameAccumulator()
        val firstBatch = acc.appendAndDecode(chunk1)
        assertEquals(1, firstBatch.size)
        assertEquals(MatoMqttLiveClient.MqttPacket.ConnAck(0), firstBatch[0])

        val secondBatch = acc.appendAndDecode(chunk2)
        assertEquals(1, secondBatch.size)
        val pub = secondBatch[0] as MatoMqttLiveClient.MqttPacket.Publish
        assertEquals("/12U/1/9037", pub.topic)

        val vehicles = MatoMqttLiveClient.parseMatoMessage(pub.topic, pub.payload, nowMillis)
        assertEquals(1, vehicles.size)
        val bus = vehicles[0]
        assertEquals("9037", bus.vehicleId)
        assertEquals("12", bus.lineCode)
        assertEquals(1, bus.directionId)
        assertEquals("MaTO Live", bus.sourceName)
        assertEquals(45.0361, bus.latitude, 0.0001)
        assertEquals(7.6285, bus.longitude, 0.0001)
        assertEquals(78f, bus.bearing ?: -1f, 0.01f)
    }

    @Test
    fun parseMatoMessageSupports5tFlatJsonAndDigitransitNestedVp() {
        val flatJson = """
            {
              "line": "12U",
              "veh": "9042",
              "latitude": 45.0332,
              "longitude": 7.6194,
              "heading": 112.5,
              "speed": 31.0,
              "direct": 0,
              "tripId": "gtt:123456",
              "nextStop": "gtt:2514",
              "timestamp": $nowSec
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val flatParsed = MatoMqttLiveClient.parseMatoMessage("/12U/0/9042", flatJson, nowMillis)
        assertEquals(1, flatParsed.size)
        assertEquals("9042", flatParsed[0].vehicleId)
        assertEquals("12", flatParsed[0].lineCode)
        assertEquals(0, flatParsed[0].directionId)
        assertEquals("123456", flatParsed[0].tripId)
        assertEquals("2514", flatParsed[0].stopId)

        val hfpJson = """
            {
              "VP": {
                "lat": 45.0610,
                "long": 7.6690,
                "hdg": 215,
                "spd": 10.0,
                "tsi": $nowSec
              }
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val hfpTopic = "/gtfsrt/vp/torino/gtt/bus/12U/1/Allamano/T99/317/09:00/9088"
        val hfpParsed = MatoMqttLiveClient.parseMatoMessage(hfpTopic, hfpJson, nowMillis)
        assertEquals(1, hfpParsed.size)
        assertEquals("9088", hfpParsed[0].vehicleId)
        assertEquals("12", hfpParsed[0].lineCode)
        assertEquals(1, hfpParsed[0].directionId)
        assertEquals("T99", hfpParsed[0].tripId)
        assertEquals("317", hfpParsed[0].stopId)
        assertEquals(36.0f, hfpParsed[0].speedKmh ?: -1f, 0.05f)
    }

    @Test
    fun mergeMultiSourceVehiclesEliminatesCrossLineGhostAndPreservesMatoBus() {
        // #9523 switched from Line 12 to Line 14: GTT still reports stale Line 12, MaTO reports fresh Line 14
        val gttGhost12 = sampleBus(
            vehicleId = "9523",
            lineCode = "12",
            lat = 45.0338,
            lon = 7.6512,
            tsSec = nowSec - 45,
            source = "GTT Ufficiale",
            tripId = "OLD_12_TRIP",
            stopId = "OLD_12_STOP",
            directionId = 0,
        )
        val matoReal14 = sampleBus(
            vehicleId = "9523",
            lineCode = "14",
            lat = 45.0355,
            lon = 7.6520,
            tsSec = nowSec - 5,
            source = "MaTO Live",
            tripId = null,
            stopId = null,
            directionId = null,
        )
        // Active Mirafiori Nord Line 12 bus present ONLY in MaTO Live (missed by GTT GTFS-RT)
        val matoMirafiori12 = sampleBus(
            vehicleId = "9088",
            lineCode = "12",
            lat = 45.0345,
            lon = 7.6240,
            tsSec = nowSec - 3,
            source = "MaTO Live",
            directionId = 0,
        )
        // Zombie GTT bus with 8-minute-old GPS should be dropped
        val zombieBus = sampleBus(
            vehicleId = "9999",
            lineCode = "12",
            lat = 45.0400,
            lon = 7.6400,
            tsSec = nowSec - 480,
            source = "GTT Ufficiale",
        )

        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoReal14, matoMirafiori12),
            gttVehicles = listOf(gttGhost12, zombieBus),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )

        // #9523 must appear ONLY ONCE, on Line 14, with NO leaked tripId/stopId/directionId from Line 12
        val bus9523Matches = merged.filter { it.vehicleId == "9523" }
        assertEquals(1, bus9523Matches.size)
        val bus9523 = bus9523Matches[0]
        assertEquals("14", bus9523.lineCode)
        assertNull(bus9523.tripId)
        assertNull(bus9523.stopId)
        assertNull(bus9523.directionId)

        // Active Mirafiori Nord Line 12 bus must be present
        val mirafiori = merged.firstOrNull { it.vehicleId == "9088" }
        assertNotNull(mirafiori)
        assertEquals("12", mirafiori?.lineCode)

        // Zombie 8-min-old GTT vehicle must be dropped
        assertNull(merged.firstOrNull { it.vehicleId == "9999" })
    }

    @Test
    fun mergeMultiSourceVehiclesPrioritizesMatoWithin20sAndMergesSameLineMetadata() {
        val matoBus = sampleBus(
            vehicleId = "9037",
            lineCode = "12",
            lat = 45.0601,
            lon = 7.6682,
            tsSec = nowSec - 12,
            source = "MaTO Live",
            tripId = null,
            directionId = null,
        )
        val gttBus = sampleBus(
            vehicleId = "9037",
            lineCode = "12",
            lat = 45.0590,
            lon = 7.6675,
            tsSec = nowSec - 5, // Only 7s newer than MaTO -> within 20s MaTO precedence window
            source = "GTT Ufficiale",
            tripId = "TRIP_12_A",
            directionId = 1,
        )

        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoBus),
            gttVehicles = listOf(gttBus),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )

        assertEquals(1, merged.size)
        val winner = merged[0]
        assertEquals("MaTO Live", winner.sourceName)
        assertEquals(45.0601, winner.latitude, 0.0001)
        // Same line -> safely enriched with GTT tripId & directionId
        assertEquals("TRIP_12_A", winner.tripId)
        assertEquals(1, winner.directionId)
        assertTrue(winner.contributingSources.contains("MaTO Live"))
        assertTrue(winner.contributingSources.contains("GTT Ufficiale"))
    }

    @Test
    fun fleetAnalyzerFlagsOffRouteBusInFiladelfiaAsNotReliableLive() {
        val line12Pattern = RoutePattern(
            id = "12_0",
            name = "12 → Porta Nuova",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.0330, 7.6190), // Allamano
                    GeoPoint(45.0320, 7.6380), // Mirafiori Nord / Corso Orbassano
                    GeoPoint(45.0480, 7.6510), // Santa Rita
                    GeoPoint(45.0620, 7.6760), // Porta Nuova
                ),
            ),
            stops = emptyList(),
        )

        // Bus ~1.3 km east of Corso Orbassano in Filadelfia (deadheading / wrong route)
        val offRouteFiladelfia = sampleBus(
            vehicleId = "9523",
            lineCode = "12",
            lat = 45.0315,
            lon = 7.6555,
            tsSec = nowSec - 10,
            source = "GTT Ufficiale",
        )
        val onRouteMirafiori = sampleBus(
            vehicleId = "9042",
            lineCode = "12",
            lat = 45.0322,
            lon = 7.6375,
            tsSec = nowSec - 4,
            source = "MaTO Live",
        )

        val offHealth = GttFleetAnalyzer.assess(offRouteFiladelfia, listOf(line12Pattern), nowMillis)
        assertTrue(offHealth.isOffRoute)
        assertFalse(offHealth.isReliableLive)
        assertTrue(offHealth.isInactiveOrSuspicious)

        val onHealth = GttFleetAnalyzer.assess(onRouteMirafiori, listOf(line12Pattern), nowMillis)
        assertFalse(onHealth.isOffRoute)
        assertTrue(onHealth.isReliableLive)
    }

    @Test
    fun normalizeGttLineCodeStripsFestivoAndUrbanSuffixesWithoutBreakingNamedLines() {
        assertEquals("12", GtfsRtProtobufParser.normalizeGttLineCode("gtt:12U"))
        assertEquals("12", GtfsRtProtobufParser.normalizeGttLineCode("12F"))
        assertEquals("12", GtfsRtProtobufParser.normalizeGttLineCode("12UF"))
        assertEquals("12", GtfsRtProtobufParser.normalizeGttLineCode("gtt:12F"))
        assertEquals("BLU", GtfsRtProtobufParser.normalizeGttLineCode("BLU"))
        assertEquals("5B", GtfsRtProtobufParser.normalizeGttLineCode("5B"))
        assertEquals("10N", GtfsRtProtobufParser.normalizeGttLineCode("10N"))
        assertEquals("16CS", GtfsRtProtobufParser.normalizeGttLineCode("16CS"))
    }

    @Test
    fun mqtt31ConnectAndAclSafeSubscriptionGroupsAndMultiFormatPayloads() {
        val connect31 = MatoMqttLiveClient.encodeConnectPacket("tobus_v31", keepAliveSec = 45, useMqtt31 = true)
        assertEquals(0x10, connect31[0].toInt() and 0xFF)
        val connect31Str = String(connect31, StandardCharsets.UTF_8)
        assertTrue(connect31Str.contains("MQIsdp"))
        val protoIdx = connect31Str.indexOf("MQIsdp") + "MQIsdp".length
        assertEquals(0x03, connect31[protoIdx].toInt() and 0xFF)

        val groups = MatoMqttLiveClient.buildLineSubscriptionGroups("12")
        val allTopics = groups.flatten()
        assertFalse("Must never send raw root # initially", allTopics.contains("#"))
        assertFalse("Must never send raw /# initially", allTopics.contains("/#"))
        assertTrue(allTopics.contains("/12U/#"))
        assertTrue(allTopics.contains("12U/#"))
        assertTrue(allTopics.contains("/12F/#"))
        assertTrue(allTopics.contains("12F/#"))

        // 1. JSON array payload
        val arrayPayload = """
            [
              {"veh":"9037","line":"12F","latitude":45.0510,"longitude":7.6560,"direct":0,"timestamp":$nowSec},
              {"veh":"9040","line":"12U","latitude":45.0420,"longitude":7.6440,"direct":1,"timestamp":$nowSec}
            ]
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val arrayParsed = MatoMqttLiveClient.parseMatoMessage("/12U", arrayPayload, nowMillis)
        assertEquals(2, arrayParsed.size)
        assertEquals(setOf("9037", "9040"), arrayParsed.map { it.vehicleId }.toSet())
        assertTrue(arrayParsed.all { it.lineCode == "12" })

        // 2. GeoJSON FeatureCollection
        val geoJsonPayload = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "geometry": {"type": "Point", "coordinates": [7.6520, 45.0485]},
                  "properties": {"veh": "9099", "line": "12U", "heading": 180, "direct": 1, "timestamp": $nowSec}
                }
              ]
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val geoParsed = MatoMqttLiveClient.parseMatoMessage("/12U/1/9099", geoJsonPayload, nowMillis)
        assertEquals(1, geoParsed.size)
        assertEquals("9099", geoParsed[0].vehicleId)
        assertEquals(45.0485, geoParsed[0].latitude, 0.0001)
        assertEquals(7.6520, geoParsed[0].longitude, 0.0001)

        // 3. Keyed vehicle map + prefixed 5T topic
        val keyedMapPayload = """
            {
              "9101": {"lat": 45.0580, "lon": 7.6640, "heading": 45, "timestamp": $nowSec}
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val keyedParsed = MatoMqttLiveClient.parseMatoMessage("/gtt/12U/0/9101", keyedMapPayload, nowMillis)
        assertEquals(1, keyedParsed.size)
        assertEquals("9101", keyedParsed[0].vehicleId)
        assertEquals("12", keyedParsed[0].lineCode)
        assertEquals(0, keyedParsed[0].directionId)

        // 4. Verify exact 5T direct + prefixed topics are included while keeping initial subscriptions ACL-safe
        assertTrue(allTopics.contains("/12U"))
        assertTrue(allTopics.contains("12U"))
        assertTrue(allTopics.contains("/gtt/12U/#"))
        assertTrue(allTopics.contains("/+/12U/#"))
        assertTrue(allTopics.contains("/gtfsrt/vp/+/12U/#"))
        assertTrue(allTopics.contains("/gtfsrt/vp/+/+/12U/#"))
    }

    @Test
    fun parseMatoMessageHandles5tPositionUpdateWithoutVehVersionedTopicsNestedAllMapsGzipAndQos1() {
        // 1. 5T MQTTPositionUpdate JSON with tripId but NO veh/id field on exact `/12U` topic
        val posUpdateNoVeh = """
            {
              "latitude": 45.0512,
              "longitude": 7.6584,
              "heading": 140,
              "speed": 28,
              "tripId": "gtt:T88421",
              "direct": 0,
              "nextStop": 1245
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val noVehParsed = MatoMqttLiveClient.parseMatoMessage("/12U", posUpdateNoVeh, nowMillis)
        assertEquals(1, noVehParsed.size)
        assertEquals("T88421", noVehParsed[0].vehicleId)
        assertEquals("12", noVehParsed[0].lineCode)
        assertEquals("1245", noVehParsed[0].stopId)

        // 2. Versioned topic `/map/v1/eta/12U/9055` must NOT mistake `v1` for the bus line!
        val versionedParsed = MatoMqttLiveClient.parseMatoMessage(
            "/map/v1/eta/12U/9055",
            """{"Latitude":45.0490,"Longitude":7.6530,"Heading":90}""".toByteArray(StandardCharsets.UTF_8),
            nowMillis,
        )
        assertEquals(1, versionedParsed.size)
        assertEquals("12", versionedParsed[0].lineCode)
        assertEquals("9055", versionedParsed[0].vehicleId)

        // 3. 2-level nested map on `/ALL` (route -> vehicleId -> position)
        val allMapPayload = """
            {
              "12U": {
                "9037": {"latitude": 45.0410, "longitude": 7.6410, "direct": 1, "nextStop": 470}
              },
              "4U": {
                "6012": {"position": {"lat": 45.0705, "lon": 7.6865}, "heading": 12}
              }
            }
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val allParsed = MatoMqttLiveClient.parseMatoMessage("/ALL", allMapPayload, nowMillis)
        assertEquals(2, allParsed.size)
        val b12 = allParsed.first { it.vehicleId == "9037" }
        val b4 = allParsed.first { it.vehicleId == "6012" }
        assertEquals("12", b12.lineCode)
        assertEquals(1, b12.directionId)
        assertEquals("4", b4.lineCode)
        assertEquals(45.0705, b4.latitude, 0.0001)

        // 4. GZIP-compressed payload auto-decompression
        val gzipBytes = ByteArrayOutputStream().apply {
            java.util.zip.GZIPOutputStream(this).use { gz ->
                gz.write("""{"veh":"9077","line":"12U","lat":45.055,"lon":7.661}""".toByteArray(StandardCharsets.UTF_8))
            }
        }.toByteArray()
        val gzipParsed = MatoMqttLiveClient.parseMatoMessage("/12U/9077", gzipBytes, nowMillis)
        assertEquals(1, gzipParsed.size)
        assertEquals("9077", gzipParsed[0].vehicleId)
        assertEquals("12", gzipParsed[0].lineCode)

        // 5. QoS 1 PUBLISH packet decoding + PUBACK packet encoding
        val topicBytes = "/12U/9037".toByteArray(StandardCharsets.UTF_8)
        val payBytes = """{"latitude":45.060,"longitude":7.670}""".toByteArray(StandardCharsets.UTF_8)
        val qos1Body = ByteArrayOutputStream().apply {
            write((topicBytes.size ushr 8) and 0xFF)
            write(topicBytes.size and 0xFF)
            write(topicBytes)
            write(0x00)
            write(0x2A) // packetId = 42
            write(payBytes)
        }.toByteArray()
        val qos1Pkt = byteArrayOf(0x32, qos1Body.size.toByte()) + qos1Body
        val decoded = MatoMqttLiveClient.MqttFrameAccumulator().appendAndDecode(qos1Pkt)
        assertEquals(1, decoded.size)
        val pub1 = decoded[0] as MatoMqttLiveClient.MqttPacket.Publish
        assertEquals(1, pub1.qos)
        assertEquals(42, pub1.packetId)
        val pubAck = MatoMqttLiveClient.encodePubAckPacket(42)
        assertEquals(listOf(0x40, 0x02, 0x00, 0x2A), pubAck.map { it.toInt() and 0xFF })

        // 6. Primary subscription group stays minimal (zero '#' wildcards) to avoid duplicate retained dumps,
        // while secondary fallback groups retain /gtt:12U and /map/v1/eta/12U
        val allGroups = MatoMqttLiveClient.buildLineSubscriptionGroups("12")
        val exactGroup = allGroups.first()
        val allTopics = allGroups.flatten()
        assertTrue(exactGroup.contains("/12U"))
        assertTrue(exactGroup.contains("/12/+"))
        assertFalse(exactGroup.any { it.contains("#") })
        assertTrue(allTopics.contains("/gtt:12U"))
        assertTrue(allTopics.contains("/map/v1/eta/12U"))

        // 7. Bare GTFS-RT VehiclePosition protobuf (no FeedMessage wrapper, route/veh inferred from topic)
        fun writeFixed32LE(out: ByteArrayOutputStream, bits: Int) {
            out.write(bits and 0xFF)
            out.write((bits ushr 8) and 0xFF)
            out.write((bits ushr 16) and 0xFF)
            out.write((bits ushr 24) and 0xFF)
        }
        val posBytes = ByteArrayOutputStream().apply {
            write(0x0D) // field 1 (lat), wire 5 (32-bit float)
            writeFixed32LE(this, java.lang.Float.floatToRawIntBits(45.0612f))
            write(0x15) // field 2 (lon), wire 5 (32-bit float)
            writeFixed32LE(this, java.lang.Float.floatToRawIntBits(7.6725f))
        }.toByteArray()
        val bareVpBytes = ByteArrayOutputStream().apply {
            write(0x12) // field 2 (position), wire 2 (length-delimited)
            write(posBytes.size)
            write(posBytes)
        }.toByteArray()
        val bareProtoParsed = MatoMqttLiveClient.parseMatoMessage("/map/v1/eta/12U/9088", bareVpBytes, nowMillis)
        assertEquals(1, bareProtoParsed.size)
        assertEquals("12", bareProtoParsed[0].lineCode)
        assertEquals("9088", bareProtoParsed[0].vehicleId)
        assertEquals(45.0612, bareProtoParsed[0].latitude, 0.001)
        assertEquals(7.6725, bareProtoParsed[0].longitude, 0.001)
    }

    @Test
    fun parseMatoMessageDecodes5tScreFlatPositionalJsonArrays() {
        // 1. Real 5T /scre positional JSONArray (lon, lat, heading, speed, tripId, direct, nextStop, full)
        val lonLatArray = """[7.6584, 45.0512, 140, 28, "gtt:T88421", 0, 1245, false]"""
            .toByteArray(StandardCharsets.UTF_8)
        val p1 = MatoMqttLiveClient.parseMatoMessage("/12U/9037", lonLatArray, nowMillis)
        assertEquals(1, p1.size)
        assertEquals("9037", p1[0].vehicleId)
        assertEquals("12", p1[0].lineCode)
        assertEquals(45.0512, p1[0].latitude, 0.0001)
        assertEquals(7.6584, p1[0].longitude, 0.0001)
        assertEquals(140f, p1[0].bearing ?: -1f, 0.01f)
        assertEquals(28f, p1[0].speedKmh ?: -1f, 0.01f)
        assertEquals("T88421", p1[0].tripId)
        assertEquals(0, p1[0].directionId)
        assertEquals("1245", p1[0].stopId)

        // 2. Lat-first positional JSONArray + direct=1 + boolean full=true
        val latLonArray = """[45.0425, 7.6410, 275, 19, "T99100", 1, 2514, true]"""
            .toByteArray(StandardCharsets.UTF_8)
        val p2 = MatoMqttLiveClient.parseMatoMessage("/12U/9042", latLonArray, nowMillis)
        assertEquals(1, p2.size)
        assertEquals("9042", p2[0].vehicleId)
        assertEquals("12", p2[0].lineCode)
        assertEquals(45.0425, p2[0].latitude, 0.0001)
        assertEquals(7.6410, p2[0].longitude, 0.0001)
        assertEquals(275f, p2[0].bearing ?: -1f, 0.01f)
        assertEquals(1, p2[0].directionId)
        assertEquals("2514", p2[0].stopId)

        // 3. Sparse positional JSONArray with null optional fields on topic without vehicleId (falls back to tripId)
        val sparseArray = """[7.6690, 45.0610, null, null, "gtt:TR1234", null, null]"""
            .toByteArray(StandardCharsets.UTF_8)
        val p3 = MatoMqttLiveClient.parseMatoMessage("/12U", sparseArray, nowMillis)
        assertEquals(1, p3.size)
        assertEquals("TR1234", p3[0].vehicleId)
        assertEquals("12", p3[0].lineCode)
        assertNull(p3[0].bearing)
        assertNull(p3[0].speedKmh)
        assertNull(p3[0].directionId)
        assertNull(p3[0].stopId)

        // 4. Keyed map of vehicleId -> positional JSONArray on line topic
        val keyedPosMap = """{"9051": [7.6510, 45.0480, 90, 22, "T51", 1, 470]}"""
            .toByteArray(StandardCharsets.UTF_8)
        val p4 = MatoMqttLiveClient.parseMatoMessage("/12U", keyedPosMap, nowMillis)
        assertEquals(1, p4.size)
        assertEquals("9051", p4[0].vehicleId)
        assertEquals("12", p4[0].lineCode)
        assertEquals(45.0480, p4[0].latitude, 0.0001)

        // 5. 2-level map route -> vehicleId -> positional JSONArray on /ALL
        val twoLevelPosMap = """{"12U": {"9060": [7.6550, 45.0500, 120, 30, "T60", 0, 317]}}"""
            .toByteArray(StandardCharsets.UTF_8)
        val p5 = MatoMqttLiveClient.parseMatoMessage("/ALL", twoLevelPosMap, nowMillis)
        assertEquals(1, p5.size)
        assertEquals("9060", p5[0].vehicleId)
        assertEquals("12", p5[0].lineCode)

        // 6. 4-digit suburban GTT route topic + positional JSONArray
        val subArray = """[7.6584, 45.0512, 90, 35, "T55", 1, 882]"""
            .toByteArray(StandardCharsets.UTF_8)
        val p6 = MatoMqttLiveClient.parseMatoMessage("/1085/3301", subArray, nowMillis)
        assertEquals(1, p6.size)
        assertEquals("3301", p6[0].vehicleId)
        assertEquals("1085", p6[0].lineCode)
    }

    @Test
    fun staticRouteStoreSelectsSundayShapeAndLiveDetourTripOverWeekdayShape() {
        val tempZip = File.createTempFile("gtt_sunday_detour_", ".zip")
        try {
            val routesTxt = """
                route_id,route_short_name,route_long_name
                12U,12,Allamano - Porta Nuova
            """.trimIndent()
            val calendarTxt = """
                service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                WEEKDAY,1,1,1,1,1,0,0,20260101,20261231
                SUNDAY,0,0,0,0,0,0,1,20260101,20261231
            """.trimIndent()
            val tripsBuilder = StringBuilder("route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n")
            // 10 weekday trips on Corso Orbassano (SHAPE_WEEKDAY)
            for (i in 1..10) {
                tripsBuilder.append("12U,WEEKDAY,WD_$i,Allamano Feriale,1,SHAPE_WEEKDAY\n")
            }
            // 2 Sunday trips on Corso Galileo Ferraris (SHAPE_SUNDAY)
            tripsBuilder.append("12U,SUNDAY,SUN_1,Allamano Festivo,1,SHAPE_SUNDAY\n")
            tripsBuilder.append("12U,SUNDAY,SUN_2,Allamano Festivo,1,SHAPE_SUNDAY\n")
            // 1 special live detour trip (SHAPE_LIVE_DETOUR)
            tripsBuilder.append("12U,SUNDAY,LIVE_DETOUR_TRIP,Allamano Deviata,1,SHAPE_LIVE_DETOUR\n")

            val shapesTxt = """
                shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence
                SHAPE_WEEKDAY,45.0600,7.6700,1
                SHAPE_WEEKDAY,45.0480,7.6480,2
                SHAPE_WEEKDAY,45.0330,7.6200,3
                SHAPE_SUNDAY,45.0600,7.6700,1
                SHAPE_SUNDAY,45.0490,7.6575,2
                SHAPE_SUNDAY,45.0330,7.6200,3
                SHAPE_LIVE_DETOUR,45.0600,7.6700,1
                SHAPE_LIVE_DETOUR,45.0515,7.6625,2
                SHAPE_LIVE_DETOUR,45.0330,7.6200,3
            """.trimIndent()

            val stopsTxt = """
                stop_id,stop_code,stop_name,stop_lat,stop_lon
                S1,1001,Porta Nuova,45.0600,7.6700
                S_WD,1002,Corso Orbassano,45.0480,7.6480
                S_SUN,1003,Corso Galileo Ferraris,45.0490,7.6575
                S_DET,1004,Deviazione Live,45.0515,7.6625
            """.trimIndent()

            val stopTimesTxt = """
                trip_id,arrival_time,departure_time,stop_id,stop_sequence
                WD_1,08:00:00,08:00:00,S1,1
                WD_1,08:10:00,08:10:00,S_WD,2
                SUN_1,10:00:00,10:00:00,S1,1
                SUN_1,10:10:00,10:10:00,S_SUN,2
                LIVE_DETOUR_TRIP,10:30:00,10:30:00,S1,1
                LIVE_DETOUR_TRIP,10:40:00,10:40:00,S_DET,2
            """.trimIndent()

            ZipOutputStream(tempZip.outputStream()).use { zos ->
                fun addEntry(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(StandardCharsets.UTF_8))
                    zos.closeEntry()
                }
                addEntry("routes.txt", routesTxt)
                addEntry("calendar.txt", calendarTxt)
                addEntry("trips.txt", tripsBuilder.toString())
                addEntry("shapes.txt", shapesTxt)
                addEntry("stops.txt", stopsTxt)
                addEntry("stop_times.txt", stopTimesTxt)
            }

            // Sunday 22 November 2026 10:50 Europe/Rome
            val sundayMillis = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
                set(2026, Calendar.NOVEMBER, 22, 10, 50, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            // 1. On Sunday with no live trips, SUNDAY shape (Corso Galileo Ferraris) beats 10x WEEKDAY trips
            val sundayPatterns = GttStaticRouteStore.extractPatternsFromZip(
                zipFile = tempZip,
                targetLine = "12",
                nowMillis = sundayMillis,
                activeTripIds = emptySet(),
            )
            assertEquals(1, sundayPatterns.size)
            assertEquals(7.6575, sundayPatterns[0].segments[0][1].lon, 0.0001)
            assertTrue(sundayPatterns[0].stops.any { it.name == "Corso Galileo Ferraris" })

            // 2. With a live active detour tripId, LIVE_DETOUR_TRIP overrides even the regular Sunday shape
            val detourPatterns = GttStaticRouteStore.extractPatternsFromZip(
                zipFile = tempZip,
                targetLine = "12",
                nowMillis = sundayMillis,
                activeTripIds = setOf("gtt:LIVE_DETOUR_TRIP"),
            )
            assertEquals(1, detourPatterns.size)
            assertEquals(7.6625, detourPatterns[0].segments[0][1].lon, 0.0001)
            assertTrue(detourPatterns[0].stops.any { it.name == "Deviazione Live" })
        } finally {
            tempZip.delete()
        }
    }

    @Test
    fun frozenGtfsFeedWithFakeFreshTimestampsLosesToMovingMatoWithoutDroppingUniqueBuses() {
        val tracker = SourceHealthTracker()
        val t0 = nowMillis
        val t1 = t0 + 40_000L
        val t2 = t0 + 80_000L
        val t3 = t0 + 120_000L

        // 4 non-depot buses frozen at identical coordinates in GTT Ufficiale even though timestamps keep advancing!
        fun frozenGttBatch(atMillis: Long): List<BusVehicle> {
            val sec = atMillis / 1000L
            return listOf(
                sampleBus("9001", "12", 45.0500, 7.6600, sec - 1, "GTT Ufficiale", stopId = "OLD_STOP_1"),
                sampleBus("9002", "12", 45.0550, 7.6650, sec - 1, "GTT Ufficiale", stopId = "OLD_STOP_2"),
                sampleBus("9003", "4", 45.0650, 7.6750, sec - 1, "GTT Ufficiale"),
                sampleBus("9004", "15", 45.0700, 7.6800, sec - 1, "GTT Ufficiale"),
                sampleBus("9005", "12", 45.0480, 7.6580, sec - 1, "GTT Ufficiale"), // Only in GTT (must NOT disappear!)
            )
        }

        // MaTO Live reports #9001 and #9002 genuinely moving along Line 12, even with 45s older real GPS timestamps!
        val matoT0 = listOf(
            sampleBus("9001", "12", 45.0500, 7.6600, (t0 / 1000L) - 35, "MaTO Live", stopId = null),
            sampleBus("9002", "12", 45.0550, 7.6650, (t0 / 1000L) - 35, "MaTO Live", stopId = null),
        )
        val matoT3 = listOf(
            sampleBus("9001", "12", 45.0545, 7.6645, (t3 / 1000L) - 45, "MaTO Live", stopId = null),
            sampleBus("9002", "12", 45.0595, 7.6695, (t3 / 1000L) - 45, "MaTO Live", stopId = null),
        )

        tracker.recordAndEvaluate("GTT Ufficiale", frozenGttBatch(t0), "12", t0)
        tracker.recordAndEvaluate("MaTO Live", matoT0, "12", t0)
        tracker.recordAndEvaluate("GTT Ufficiale", frozenGttBatch(t1), "12", t1)
        tracker.recordAndEvaluate("GTT Ufficiale", frozenGttBatch(t2), "12", t2)

        val gttReport = tracker.recordAndEvaluate("GTT Ufficiale", frozenGttBatch(t3), "12", t3)
        val matoReport = tracker.recordAndEvaluate("MaTO Live", matoT3, "12", t3)

        assertTrue("GTT fleet must be flagged frozen after 120s without movement", gttReport.fleetFrozen)
        assertEquals(SourceMotionStatus.FROZEN, gttReport.status)
        assertFalse("Moving MaTO must NOT be flagged frozen", matoReport.isFrozenOverall)
        assertEquals(SourceMotionStatus.MOVING, matoReport.status)

        val reports = SourceHealthTracker.refineWithCrossSourceComparison(
            mapOf("GTT Ufficiale" to gttReport, "MaTO Live" to matoReport),
        )
        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = matoT3,
            gttVehicles = frozenGttBatch(t3),
            busOneVehicles = emptyList(),
            nowMillis = t3,
            focusLine = "12",
            sourceReports = reports,
        )

        // All 5 unique vehicles must still be present (zero bus loss!)
        assertEquals(5, merged.size)

        // #9001 & #9002 must use MaTO's moving coordinates even though GTT's fake timestamp was 44s newer!
        val bus9001 = merged.first { it.vehicleId == "9001" }
        assertEquals("MaTO Live", bus9001.sourceName)
        assertEquals(45.0545, bus9001.latitude, 0.0001)
        // Must NOT copy stale stopId from frozen GTT ~600m behind
        assertNull(bus9001.stopId)

        // #9005 (only in GTT) must STILL be preserved so buses never vanish
        assertNotNull(merged.firstOrNull { it.vehicleId == "9005" })

        // Instant auto-recovery as soon as GTT vehicles move again
        val t4 = t3 + 25_000L
        val recoveredGtt = listOf(
            sampleBus("9001", "12", 45.0560, 7.6660, (t4 / 1000L) - 2, "GTT Ufficiale"),
            sampleBus("9002", "12", 45.0610, 7.6710, (t4 / 1000L) - 2, "GTT Ufficiale"),
            sampleBus("9003", "4", 45.0680, 7.6780, (t4 / 1000L) - 2, "GTT Ufficiale"),
            sampleBus("9004", "15", 45.0730, 7.6830, (t4 / 1000L) - 2, "GTT Ufficiale"),
        )
        val recoveredReport = tracker.recordAndEvaluate("GTT Ufficiale", recoveredGtt, "12", t4)
        assertFalse("GTT must immediately unfreeze once buses move again", recoveredReport.fleetFrozen)
        assertEquals(SourceMotionStatus.MOVING, recoveredReport.status)
    }

    @Test
    fun crossSourceDivergenceDetectsFrozenFeedWithin50Seconds() {
        val tracker = SourceHealthTracker()
        val t0 = nowMillis
        val t1 = t0 + 50_000L

        val gttFrozen = listOf(
            sampleBus("9101", "12", 45.0400, 7.6400, (t1 / 1000L) - 1, "GTT Ufficiale"),
            sampleBus("9102", "12", 45.0450, 7.6450, (t1 / 1000L) - 1, "GTT Ufficiale"),
        )
        val matoT0 = listOf(
            sampleBus("9101", "12", 45.0400, 7.6400, (t0 / 1000L) - 15, "MaTO Live"),
            sampleBus("9102", "12", 45.0450, 7.6450, (t0 / 1000L) - 15, "MaTO Live"),
        )
        val matoT1 = listOf(
            sampleBus("9101", "12", 45.0425, 7.6425, (t1 / 1000L) - 35, "MaTO Live"),
            sampleBus("9102", "12", 45.0475, 7.6475, (t1 / 1000L) - 35, "MaTO Live"),
        )

        tracker.recordAndEvaluate("GTT Ufficiale", gttFrozen, "12", t0)
        tracker.recordAndEvaluate("MaTO Live", matoT0, "12", t0)

        val gttRep = tracker.recordAndEvaluate("GTT Ufficiale", gttFrozen, "12", t1)
        val matoRep = tracker.recordAndEvaluate("MaTO Live", matoT1, "12", t1)
        val refined = SourceHealthTracker.refineWithCrossSourceComparison(
            mapOf("GTT Ufficiale" to gttRep, "MaTO Live" to matoRep),
        )

        assertTrue(refined["GTT Ufficiale"]!!.crossSourceFrozen)
        assertFalse(refined["MaTO Live"]!!.isFrozenOverall)
    }

    @Test
    fun appUpdateCheckerNormalizesReposComparesSemverAndValidatesGithubUrls() {
        assertEquals("mario/ToBus", AppUpdateChecker.normalizeRepoSlug("mario/ToBus"))
        assertEquals("mario/ToBus", AppUpdateChecker.normalizeRepoSlug("https://github.com/mario/ToBus/"))
        assertEquals("mario/ToBus", AppUpdateChecker.normalizeRepoSlug("github.com/mario/ToBus.git"))
        assertNull(AppUpdateChecker.normalizeRepoSlug("not-a-repo"))
        assertNull(AppUpdateChecker.normalizeRepoSlug("https://github.com/bad repo/name"))

        assertTrue(AppUpdateChecker.isRemoteNewer("1.0", "v1.0.1"))
        assertTrue(AppUpdateChecker.isRemoteNewer("1.9.0", "v1.10.0"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.2.0", "v1.2.0"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.2.0", "v1.1.9"))
        assertFalse(AppUpdateChecker.isRemoteNewer("1.0", "v1.0.0"))

        assertTrue(AppUpdateChecker.isTrustedGithubUrl("https://github.com/mario/ToBus/releases/download/v1.1.0/ToBus-v1.1.0.apk"))
        assertFalse(AppUpdateChecker.isTrustedGithubUrl("http://github.com/mario/ToBus/releases"))
        assertFalse(AppUpdateChecker.isTrustedGithubUrl("https://evil.example.com/ToBus.apk"))

        assertTrue(com.tobus.data.update.AppUpdateDownloader.isAllowedDownloadHost("github.com"))
        assertTrue(com.tobus.data.update.AppUpdateDownloader.isAllowedDownloadHost("objects.githubusercontent.com"))
        assertTrue(com.tobus.data.update.AppUpdateDownloader.isAllowedDownloadHost("release-assets.githubusercontent.com"))
        assertFalse(com.tobus.data.update.AppUpdateDownloader.isAllowedDownloadHost("evil-github.com"))
        assertEquals("ToBus-v1.2.0.apk", com.tobus.data.update.AppUpdateDownloader.sanitizeApkFileName("v1.2.0"))
        assertEquals("ToBus-v1.2_beta.apk", com.tobus.data.update.AppUpdateDownloader.sanitizeApkFileName("v1.2/beta"))

        val validApk = File.createTempFile("valid_apk_", ".apk")
        val badApk = File.createTempFile("bad_apk_", ".apk")
        try {
            validApk.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
            badApk.writeBytes("<html>not an apk</html>".toByteArray(StandardCharsets.UTF_8))
            assertTrue(com.tobus.data.update.AppUpdateDownloader.hasValidApkHeader(validApk))
            assertFalse(com.tobus.data.update.AppUpdateDownloader.hasValidApkHeader(badApk))
        } finally {
            validApk.delete()
            badApk.delete()
        }
    }

    @Test
    fun canonicalFleetIdStripsGttPrefixesAndSuffixesSafely() {
        assertEquals("9320", GtfsRtProtobufParser.canonicalFleetId("9320U"))
        assertEquals("9320", GtfsRtProtobufParser.canonicalFleetId("gtt:9320U"))
        assertEquals("9320", GtfsRtProtobufParser.canonicalFleetId("9320F"))
        assertEquals("9320", GtfsRtProtobufParser.canonicalFleetId("9320E"))
        assertEquals("9320", GtfsRtProtobufParser.canonicalFleetId("9320UF"))
        assertEquals("30E", GtfsRtProtobufParser.canonicalFleetId("30E"))
        assertEquals("42E", GtfsRtProtobufParser.canonicalFleetId("42E"))
        assertEquals("57E", GtfsRtProtobufParser.canonicalFleetId("57E"))
        assertEquals("42E", GtfsRtProtobufParser.canonicalFleetId("gtt:42E"))
        assertEquals("805", GtfsRtProtobufParser.canonicalFleetId("0805U"))
        assertEquals("T88421", GtfsRtProtobufParser.canonicalFleetId("gtt:T88421"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("9320U"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("30E"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("42E"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("57E"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("gtt:42E"))
        assertTrue(GtfsRtProtobufParser.isPhysicalFleetId("790"))
        assertFalse(GtfsRtProtobufParser.isPhysicalFleetId("T88421"))
        assertFalse(GtfsRtProtobufParser.isPhysicalFleetId("TR1234"))
    }

    @Test
    fun mergeMultiSourceVehiclesUnifiesMato9320AndGtt9320UWithTripUpdatesDelay() {
        // Reproduces exact screenshot bug on Line 5 Via Filadelfia:
        // MaTO Live emits "9320" while GTT Ufficiale / BusOne Proxy emit "9320U" and TripUpdates reports delay on "9320U".
        val mato9320 = sampleBus(
            vehicleId = "9320",
            lineCode = "5",
            lat = 45.0398,
            lon = 7.6412,
            tsSec = nowSec - 2,
            source = "MaTO Live",
            tripId = null,
            directionId = 0,
        )
        val gtt9320U = sampleBus(
            vehicleId = "9320U",
            lineCode = "5",
            lat = 45.0389,
            lon = 7.6401,
            tsSec = nowSec - 19,
            source = "GTT Ufficiale",
            tripId = "gtt:TRIP_5_9320",
            stopId = "2514",
            directionId = 0,
        )
        val busOne9320U = sampleBus(
            vehicleId = "gtt:9320U",
            lineCode = "5",
            lat = 45.0390,
            lon = 7.6402,
            tsSec = nowSec - 19,
            source = "BusOne Proxy",
            tripId = "TRIP_5_9320",
            directionId = 0,
        )

        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato9320),
            gttVehicles = listOf(gtt9320U),
            busOneVehicles = listOf(busOne9320U),
            nowMillis = nowMillis,
        )

        // Must merge into ONE physical bus #9320 (never duplicate #9320 and #9320U!)
        assertEquals(1, merged.size)
        val unified = merged[0]
        assertEquals("9320", unified.vehicleId)
        assertEquals("9320", unified.label)
        assertEquals("MaTO Live", unified.sourceName)
        assertEquals("TRIP_5_9320", unified.tripId)
        assertTrue(unified.contributingSources.contains("MaTO Live"))
        assertTrue(unified.contributingSources.contains("GTT Ufficiale"))
        assertTrue(unified.contributingSources.contains("BusOne Proxy"))

        // Enrich with TripUpdates keyed by raw GTT matricola "9320U" -> must preserve delay on MaTO #9320!
        val tripUpdate = com.tobus.data.model.transit.TripDelayInfo(
            tripId = "TRIP_5_9320",
            vehicleId = "9320U",
            routeId = "5U",
            delaySeconds = 12,
            nextStopId = "2515",
            timestampSeconds = nowSec - 5,
        )
        val enriched = GttRealtimeRepository.enrichWithTripUpdates(merged, listOf(tripUpdate))
        assertEquals(1, enriched.size)
        assertEquals(12, enriched[0].delaySeconds)
        assertEquals("2515", enriched[0].nextStopId)
        assertTrue(enriched[0].contributingSources.contains("TripUpdates"))
    }

    @Test
    fun mergeAndMqttUpsertCollapseTripIdFallbackWithPhysicalFleetIdWithoutCollapsingTwoPhysicalBuses() {
        // Case 1: MQTT packet initially lacks `veh` (stored under tripId "T88421"), then GTT has physical "9320U" on same trip
        val matoFallback = sampleBus(
            vehicleId = "T88421",
            lineCode = "5",
            lat = 45.0410,
            lon = 7.6420,
            tsSec = nowSec - 2,
            source = "MaTO Live",
            tripId = "gtt:T88421",
        )
        val gttPhysical = sampleBus(
            vehicleId = "9320U",
            lineCode = "5",
            lat = 45.0402,
            lon = 7.6411,
            tsSec = nowSec - 15,
            source = "GTT Ufficiale",
            tripId = "T88421",
        )
        // Two genuinely different physical buses (#9320 and #9321) that must NEVER collapse even if tripId matches
        val otherPhysical = sampleBus(
            vehicleId = "9321U",
            lineCode = "5",
            lat = 45.0500,
            lon = 7.6500,
            tsSec = nowSec - 8,
            source = "GTT Ufficiale",
            tripId = "T88421",
        )

        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoFallback),
            gttVehicles = listOf(gttPhysical, otherPhysical),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(2, merged.size)
        assertEquals(setOf("9320", "9321"), merged.map { it.vehicleId }.toSet())
        val bus9320 = merged.first { it.vehicleId == "9320" }
        assertEquals("MaTO Live", bus9320.sourceName)
        assertEquals(45.0410, bus9320.latitude, 0.0001)

        // Case 2: Internal MatoMqttLiveClient cache collapses tripId fallback -> physical ID seamlessly
        val mqttClient = MatoMqttLiveClient { okhttp3.OkHttpClient() }
        mqttClient.upsertMqttVehicle(matoFallback)
        assertEquals(1, mqttClient.totalCachedVehicles())
        mqttClient.upsertMqttVehicle(
            sampleBus(
                vehicleId = "9320U",
                lineCode = "5",
                lat = 45.0415,
                lon = 7.6425,
                tsSec = nowSec - 1,
                source = "MaTO Live",
                tripId = "T88421",
            ),
        )
        val fresh = mqttClient.snapshotFreshVehicles(nowMillis)
        assertEquals(1, fresh.size)
        assertEquals("9320", fresh[0].vehicleId)
        assertEquals(45.0415, fresh[0].latitude, 0.0001)
    }

    @Test
    fun crossSourceFreezeZombieMatoAndOverlayTtlWorkTogether() {
        // 1. Cross-source freeze detection must match GTT "9101U" with MaTO "9101"
        val tracker = SourceHealthTracker()
        val t0 = nowMillis
        val t1 = t0 + 50_000L
        val gttFrozen = listOf(
            sampleBus("9101U", "5", 45.0400, 7.6400, (t1 / 1000L) - 1, "GTT Ufficiale"),
            sampleBus("9102U", "5", 45.0450, 7.6450, (t1 / 1000L) - 1, "GTT Ufficiale"),
        )
        val matoT0 = listOf(
            sampleBus("9101", "5", 45.0400, 7.6400, (t0 / 1000L) - 15, "MaTO Live"),
            sampleBus("9102", "5", 45.0450, 7.6450, (t0 / 1000L) - 15, "MaTO Live"),
        )
        val matoT1 = listOf(
            sampleBus("9101", "5", 45.0430, 7.6430, (t1 / 1000L) - 10, "MaTO Live"),
            sampleBus("9102", "5", 45.0480, 7.6480, (t1 / 1000L) - 10, "MaTO Live"),
        )
        tracker.recordAndEvaluate("GTT Ufficiale", gttFrozen, "5", t0)
        tracker.recordAndEvaluate("MaTO Live", matoT0, "5", t0)
        val gttRep = tracker.recordAndEvaluate("GTT Ufficiale", gttFrozen, "5", t1)
        val matoRep = tracker.recordAndEvaluate("MaTO Live", matoT1, "5", t1)
        val refined = SourceHealthTracker.refineWithCrossSourceComparison(
            mapOf("GTT Ufficiale" to gttRep, "MaTO Live" to matoRep),
        )
        assertTrue(refined["GTT Ufficiale"]!!.crossSourceFrozen)

        // 2. Zombie MaTO GraphQL record (> 6 min old) must be dropped when fresh telemetry is active,
        //    and future-skewed timestamps (> +120s) must clamp to nowSec.
        val freshMato = sampleBus("9320", "5", 45.0400, 7.6400, nowSec - 5, "MaTO Live")
        val zombieMatoGql = sampleBus("9888", "5", 45.0410, 7.6410, nowSec - 600, "MaTO Live")
        val futureSkewed = sampleBus("9321", "5", 45.0420, 7.6420, nowSec + 7200, "GTT Ufficiale")
        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = listOf(freshMato, zombieMatoGql),
            gttVehicles = listOf(futureSkewed),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(2, merged.size)
        assertNull(merged.firstOrNull { it.vehicleId == "9888" })
        val clamped9321 = merged.first { it.vehicleId == "9321" }
        assertTrue(clamped9321.timestampSeconds <= nowSec)

        // 3. Stale GTT/BusOne overlay HTTP cache (> 120s) must NOT resurrect ghost buses during MQTT ticks
        val staleOverlay = GttRealtimeRepository.filterFreshOverlayVehicles(
            rawVehicles = listOf(freshMato),
            fetchedAtMillis = nowMillis - 150_000L,
            nowMillis = nowMillis,
        )
        assertTrue(staleOverlay.isEmpty())
        val validOverlay = GttRealtimeRepository.filterFreshOverlayVehicles(
            rawVehicles = listOf(freshMato),
            fetchedAtMillis = nowMillis - 30_000L,
            nowMillis = nowMillis,
        )
        assertEquals(1, validOverlay.size)
    }

    @Test
    fun mqttFrameAccumulator_resetsOnMalformedVarintAndOversizedChunk_thenDecodesValidFrame() {
        val acc = MatoMqttLiveClient.MqttFrameAccumulator()

        // 1) Malformed 4-byte remaining length varint (all 4 bytes with continuation bit 0x80 set)
        val malformed = byteArrayOf(0x30, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x01)
        val malformedResult = acc.appendAndDecode(malformed)
        assertTrue("Malformed varint must not emit packets", malformedResult.isEmpty())

        // Buffer must have been cleared so a subsequent valid CONNACK decodes cleanly
        val connAck = byteArrayOf(0x20, 0x02, 0x00, 0x00)
        val afterMalformed = acc.appendAndDecode(connAck)
        assertEquals(1, afterMalformed.size)
        val decodedConnAck = afterMalformed.first() as? MatoMqttLiveClient.MqttPacket.ConnAck
        assertNotNull(decodedConnAck)
        assertEquals(0, decodedConnAck?.returnCode)

        // 2) Oversized chunk exceeding 256 KB cap must reset buffer cleanly
        val oversized = ByteArray(MatoMqttLiveClient.MAX_ACCUMULATOR_BUFFER_BYTES + 64) { 0x30 }
        val oversizedResult = acc.appendAndDecode(oversized)
        assertTrue("Oversized chunk must reset buffer without emitting packets", oversizedResult.isEmpty())

        // Subsequent valid PUBLISH packet must decode cleanly
        val validPublish = buildPublishPacket("/gtt/55/1234", """{"lat":45.07,"lon":7.68}""")
        val afterOversized = acc.appendAndDecode(validPublish)
        assertEquals(1, afterOversized.size)
        val publish = afterOversized.first() as? MatoMqttLiveClient.MqttPacket.Publish
        assertNotNull(publish)
        assertEquals("/gtt/55/1234", publish?.topic)
        assertEquals("""{"lat":45.07,"lon":7.68}""", publish?.payload?.toString(StandardCharsets.UTF_8))
    }

    @Test
    fun merge_neverBorrowsBearingFromStaleOrDivergedLaggingFeed() {
        val nowSec = nowMillis / 1000L

        // Case 1: Fresh GTT stationary packet (age=29s, bearing=null) merged with 4m55s-old BusOne
        // even at the same intersection (<40m): must NOT borrow 4m55s-old inverted bearing.
        val gttFreshStationary = sampleBus(
            vehicleId = "9317",
            lineCode = "5",
            lat = 45.03624,
            lon = 7.62637,
            tsSec = nowSec - 29L,
            source = "GTT Ufficiale",
        ).copy(bearing = null, speedKmh = 0f)
        val busOneStale = sampleBus(
            vehicleId = "9317",
            lineCode = "5",
            lat = 45.03620,
            lon = 7.62630,
            tsSec = nowSec - 295L,
            source = "BusOne Proxy",
        ).copy(bearing = 210f, speedKmh = 18f)

        val mergedStale = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttFreshStationary),
            busOneVehicles = listOf(busOneStale),
            nowMillis = nowMillis,
        ).single()
        assertNull("Must not borrow bearing from a 4m55s lagging feed", mergedStale.bearing)

        // Case 2: Diverged coordinates (~85m) and 75s older loser (e.g. roundabout/detour loop) -> must NOT borrow
        val busOneDiverged = sampleBus(
            vehicleId = "9317",
            lineCode = "5",
            lat = 45.03555,
            lon = 7.62580,
            tsSec = nowSec - 104L,
            source = "BusOne Proxy",
        ).copy(bearing = 210f, speedKmh = 20f)
        val mergedDiverged = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttFreshStationary),
            busOneVehicles = listOf(busOneDiverged),
            nowMillis = nowMillis,
        ).single()
        assertNull("Must not borrow bearing when coords diverged >=40m and ageDelta >=60s", mergedDiverged.bearing)

        // Case 3: Fresh secondary feed (20s older, <40m) -> STILL borrows bearing normally
        val busOneFresh = sampleBus(
            vehicleId = "9317",
            lineCode = "5",
            lat = 45.03622,
            lon = 7.62635,
            tsSec = nowSec - 49L,
            source = "BusOne Proxy",
        ).copy(bearing = 58f, speedKmh = 16f)
        val mergedFresh = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttFreshStationary),
            busOneVehicles = listOf(busOneFresh),
            nowMillis = nowMillis,
        ).single()
        assertEquals(58f, mergedFresh.bearing ?: -1f, 0.01f)
    }

    private fun sampleBus(
        vehicleId: String,
        lineCode: String,
        lat: Double,
        lon: Double,
        tsSec: Long,
        source: String,
        tripId: String? = null,
        stopId: String? = null,
        directionId: Int? = null,
    ): BusVehicle = BusVehicle(
        entityId = "${source}_${vehicleId}_$lineCode",
        vehicleId = vehicleId,
        label = vehicleId,
        rawRouteId = "${lineCode}U",
        lineCode = lineCode,
        tripId = tripId,
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = 90f,
        speedKmh = 22f,
        timestampSeconds = tsSec,
        stopId = stopId,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = setOf(source),
        fetchedAtMillis = nowMillis,
    )

    private fun buildPublishPacket(topic: String, payload: String): ByteArray {
        val topicBytes = topic.toByteArray(StandardCharsets.UTF_8)
        val payloadBytes = payload.toByteArray(StandardCharsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(payloadBytes)
        val bodyBytes = body.toByteArray()

        val out = ByteArrayOutputStream()
        out.write(0x30) // PUBLISH QoS 0
        var x = bodyBytes.size
        do {
            var encoded = x and 0x7F
            x = x ushr 7
            if (x > 0) encoded = encoded or 0x80
            out.write(encoded)
        } while (x > 0)
        out.write(bodyBytes)
        return out.toByteArray()
    }
}
