package com.tobus

import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.map.WebMercator
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GtfsRtProtobufParserTest {

    @Test
    fun parsesStandardGtfsRtVehiclePositionsMessage() {
        val vehicle1 = buildVehiclePosition(
            tripId = "trip_4_101",
            routeId = "4U",
            directionId = 0,
            lat = 45.0703f,
            lon = 7.6869f,
            bearing = 180.5f,
            speedMs = 8.0f,
            status = 2,
            timestamp = 1732180000L,
            vehicleId = "6012",
            label = "6012",
        )
        val vehicle2 = buildVehiclePosition(
            tripId = "trip_55_202",
            routeId = "55U",
            directionId = 1,
            lat = 45.0642f,
            lon = 7.6615f,
            bearing = 45.0f,
            speedMs = 5.0f,
            status = 1,
            timestamp = 1732180010L,
            vehicleId = "3318",
            label = "3318",
        )
        val entity1 = buildFeedEntity("e1", 4, vehicle1)
        val entity2 = buildFeedEntity("e2", 4, vehicle2)
        val header = buildFeedHeader(1732180020L)

        val out = ByteArrayOutputStream()
        writeLengthDelimited(out, 1, header)
        writeLengthDelimited(out, 2, entity1)
        writeLengthDelimited(out, 2, entity2)

        val snapshot = GtfsRtProtobufParser.parseFeedMessage(
            bytes = out.toByteArray(),
            sourceName = "GTT Ufficiale",
            fetchedAtMillis = 123456L,
        )

        assertEquals(1732180020L, snapshot.feedTimestampSeconds)
        assertEquals(2, snapshot.allVehicles.size)
        assertEquals(listOf("4", "55"), snapshot.availableLines.map { it.lineCode })

        val v1 = snapshot.allVehicles[0]
        assertEquals("4", v1.lineCode)
        assertEquals("GTT Ufficiale", v1.sourceName)
        assertEquals(VehicleStopStatus.IN_TRANSIT_TO, v1.status)

        val v2 = snapshot.allVehicles[1]
        assertEquals("55", v2.lineCode)
        assertEquals(VehicleStopStatus.STOPPED_AT, v2.status)
    }

    /**
     * Tram 8020 of line 4, 24/12/2026: standing in the centre on its way north, it sent exactly 180. Opening the
     * app at that moment showed it going south. A few seconds later, moving again, it sent real headings.
     */
    @Test
    fun ignoresExactQuarterTurnsSentByVehiclesStandingStill() {
        fun headingOf(bearing: Float, speedMs: Float): Float? {
            val position = buildVehiclePosition(
                tripId = "",
                routeId = "4U",
                directionId = 0,
                lat = 45.077381f,
                lon = 7.684030f,
                bearing = bearing,
                speedMs = speedMs,
                status = 2,
                timestamp = 1798134342L,
                vehicleId = "8020",
                label = "8020",
            )
            val out = ByteArrayOutputStream()
            writeLengthDelimited(out, 1, buildFeedHeader(1798134350L))
            writeLengthDelimited(out, 2, buildFeedEntity("e1", 4, position))
            return GtfsRtProtobufParser.parseFeedMessage(
                bytes = out.toByteArray(),
                sourceName = "GTT Ufficiale",
                fetchedAtMillis = 1798134350_000L,
            ).allVehicles.single().bearing
        }

        for (noise in listOf(0f, 90f, 180f, 270f, 360f)) assertEquals(null, headingOf(noise, speedMs = 0f))
        // A real heading is kept, and so is an exact one when the speed says the vehicle is moving.
        assertEquals(181f, headingOf(181f, speedMs = 0f) ?: -1f, 0.01f)
        assertEquals(180f, headingOf(180f, speedMs = 6f) ?: -1f, 0.01f)
    }

    @Test
    fun dropsZeroBearingSentinelWhenStoppedOrNoSpeedButPreservesMovingNorthboundZeroBearing() {
        val stoppedZero = buildVehiclePosition(
            tripId = "trip_12_south",
            routeId = "12U",
            directionId = 0,
            lat = 45.0396f,
            lon = 7.6395f,
            bearing = 0.0f,
            speedMs = 0.0f,
            status = 2,
            timestamp = 1732180000L,
            vehicleId = "9049",
            label = "9049",
        )
        val movingDueNorth = buildVehiclePosition(
            tripId = "trip_12_north",
            routeId = "12U",
            directionId = 1,
            lat = 45.0420f,
            lon = 7.6400f,
            bearing = 0.0f,
            speedMs = 6.0f, // 21.6 km/h moving genuinely due north
            status = 2,
            timestamp = 1732180005L,
            vehicleId = "9046",
            label = "9046",
        )
        val stoppedNonZero = buildVehiclePosition(
            tripId = "trip_12_north2",
            routeId = "12U",
            directionId = 1,
            lat = 45.0430f,
            lon = 7.6402f,
            bearing = 7.0f,
            speedMs = 0.0f,
            status = 1,
            timestamp = 1732180008L,
            vehicleId = "9037",
            label = "9037",
        )

        val out = ByteArrayOutputStream()
        writeLengthDelimited(out, 1, buildFeedHeader(1732180020L))
        writeLengthDelimited(out, 2, buildFeedEntity("e1", 4, stoppedZero))
        writeLengthDelimited(out, 2, buildFeedEntity("e2", 4, movingDueNorth))
        writeLengthDelimited(out, 2, buildFeedEntity("e3", 4, stoppedNonZero))

        val snapshot = GtfsRtProtobufParser.parseFeedMessage(
            bytes = out.toByteArray(),
            sourceName = "GTT Ufficiale",
            fetchedAtMillis = 1732180020_000L,
        )
        val byId = snapshot.allVehicles.associateBy { it.vehicleId }
        assertEquals(null, byId["9049"]?.bearing)
        assertEquals(0.0f, byId["9046"]?.bearing ?: -1f, 0.01f)
        assertEquals(7.0f, byId["9037"]?.bearing ?: -1f, 0.01f)
    }

    @Test
    fun parsesGtfsRtTripUpdatesDelayAndNextStop() {
        val tripOut = ByteArrayOutputStream()
        writeString(tripOut, 1, "trip_4_101")
        writeString(tripOut, 5, "4U")

        val arrivalOut = ByteArrayOutputStream()
        writeVarintField(arrivalOut, 1, 180L) // +3 min delay

        val stuOut = ByteArrayOutputStream()
        writeLengthDelimited(stuOut, 2, arrivalOut.toByteArray())
        writeString(stuOut, 4, "1234")

        val vehOut = ByteArrayOutputStream()
        writeString(vehOut, 1, "6012")

        val tuOut = ByteArrayOutputStream()
        writeLengthDelimited(tuOut, 1, tripOut.toByteArray())
        writeLengthDelimited(tuOut, 2, stuOut.toByteArray())
        writeLengthDelimited(tuOut, 3, vehOut.toByteArray())
        writeVarintField(tuOut, 4, 1732180050L)

        val entity = buildFeedEntity("tu1", 3, tuOut.toByteArray())
        val feed = ByteArrayOutputStream()
        writeLengthDelimited(feed, 2, entity)

        val updates = GtfsRtProtobufParser.parseTripUpdates(feed.toByteArray())
        assertEquals(1, updates.size)
        assertEquals("trip_4_101", updates[0].tripId)
        assertEquals("6012", updates[0].vehicleId)
        assertEquals(180, updates[0].delaySeconds)
        assertEquals("1234", updates[0].nextStopId)
    }

    @Test
    fun evaluatesVehicleFreshnessThresholdsAccurately() {
        val nowSec = 1732180300L
        val nowMs = nowSec * 1000L

        val liveBus = sampleBus(timestampSec = nowSec - 18L)
        val slowBus = sampleBus(timestampSec = nowSec - 90L)
        val slowLaggedBus = sampleBus(timestampSec = nowSec - 210L)
        val staleBus = sampleBus(timestampSec = nowSec - 250L)

        assertEquals(18L, liveBus.gpsAgeSeconds(nowMs))
        assertEquals(VehicleFreshness.LIVE, liveBus.freshness(nowMs))
        assertEquals(VehicleFreshness.SLOW, slowBus.freshness(nowMs))
        assertEquals(VehicleFreshness.SLOW, slowLaggedBus.freshness(nowMs))
        assertEquals(VehicleFreshness.STALE, staleBus.freshness(nowMs))
    }

    @Test
    fun webMercatorRoundTripIsAccurate() {
        val lat = 45.0703
        val lon = 7.6869
        val zoom = 14.0
        val (wx, wy) = WebMercator.latLonToWorldPixel(lat, lon, zoom)
        val back = WebMercator.worldPixelToLatLon(wx, wy, zoom)
        assertEquals(lat, back.lat, 1e-5)
        assertEquals(lon, back.lon, 1e-5)
    }

    @Test
    fun autoFitCameraCentersBetweenVehicles() {
        val vehicles = listOf(
            sampleBus(lat = 45.05, lon = 7.66),
            sampleBus(lat = 45.09, lon = 7.70),
        )
        val cam = WebMercator.computeAutoFitCamera(vehicles, emptyList(), 600, 320)
        assertEquals(45.07, cam.centerLat, 0.001)
        assertEquals(7.68, cam.centerLon, 0.001)
        assertTrue(cam.zoom in 11.3..15.6)
    }

    @Test
    fun parsesRealGttCapacityAlertProtobuf_withCause3TechnicalProblemAndTripRouteId() {
        val nowSec = 1_796_922_600L
        val alertPayload = buildServiceAlertPayload(
            startSec = nowSec - 120L,
            endSec = nowSec + 480L,
            tripId = "28564814U",
            tripRouteId = "68U",
            cause = 3, // GTFS-RT TECHNICAL_PROBLEM
            effect = 2, // GTFS-RT REDUCED_SERVICE
            headerIt = "Capacità posti disponibili non garantita sul mezzo 9499",
            descriptionIt = "La capacità massima dei posti disponibili è stata raggiunta e potrebbe non essere garantita la salita a bordo.",
        )
        val entity = buildFeedEntity("155008701", 5, alertPayload)
        val msgOut = ByteArrayOutputStream()
        writeLengthDelimited(msgOut, 1, buildFeedHeader(nowSec))
        writeLengthDelimited(msgOut, 2, entity)

        val parsed = GtfsRtProtobufParser.parseServiceAlerts(msgOut.toByteArray())
        assertEquals(1, parsed.size)

        val alert = parsed.first()
        assertEquals("155008701", alert.id)
        assertEquals(3, alert.gtfsCause)
        assertEquals(2, alert.gtfsEffect)
        assertEquals(setOf("68"), alert.affectedLines)
        assertEquals(ServiceAlertCategory.INFO, alert.classifyCategory())
        assertTrue(alert.isSingleVehicleCapacityNotice())
        assertEquals(setOf("9499"), alert.extractSingleVehicleCapacityIds())

        val cleaned = ServiceAlertOrganizer.cleanAndDeduplicate(parsed, nowEpochSeconds = nowSec)
        assertTrue(ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(cleaned).isEmpty())

        val crowdedMap = ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(cleaned, nowEpochSeconds = nowSec)
        val bus9499On68 = sampleBus(timestampSec = nowSec).copy(
            entityId = "9499",
            vehicleId = "9499",
            label = "9499",
            rawRouteId = "68U",
            lineCode = "68",
        )
        val bus9499On12 = bus9499On68.copy(rawRouteId = "12U", lineCode = "12")

        assertEquals(
            "155008701",
            ServiceAlertOrganizer.findCrowdingAlertForVehicle(bus9499On68, crowdedMap, nowSec)?.id,
        )
        assertNull(
            ServiceAlertOrganizer.findCrowdingAlertForVehicle(bus9499On12, crowdedMap, nowSec),
        )
    }

    @Test
    fun parsesVehiclePositionOccupancyStatus_andFlagsOnlySevereCrowdingOrFull() {
        val nowSec = 1_796_922_600L
        fun singleVehicleMsg(id: String, occ: Int?): ByteArray {
            val vp = buildVehiclePosition(
                tripId = "trip_15_$id",
                routeId = "15U",
                directionId = 0,
                lat = 45.062f,
                lon = 7.678f,
                bearing = 90f,
                speedMs = 6.0f,
                status = 2,
                timestamp = nowSec - 4L,
                vehicleId = id,
                label = id,
                occupancyStatus = occ,
            )
            val entity = buildFeedEntity(id, 4, vp)
            val out = ByteArrayOutputStream()
            writeLengthDelimited(out, 1, buildFeedHeader(nowSec))
            writeLengthDelimited(out, 2, entity)
            return out.toByteArray()
        }

        val full = GtfsRtProtobufParser.parseFeedMessage(singleVehicleMsg("5026", 5), "GTT Ufficiale", nowSec * 1000L)
            .allVehicles.single()
        assertEquals(5, full.occupancyStatus)
        assertTrue(full.isOccupancyCrowded)

        val crushed = GtfsRtProtobufParser.parseFeedMessage(singleVehicleMsg("5027", 4), "GTT Ufficiale", nowSec * 1000L)
            .allVehicles.single()
        assertEquals(4, crushed.occupancyStatus)
        assertTrue(crushed.isOccupancyCrowded)

        val standing = GtfsRtProtobufParser.parseFeedMessage(singleVehicleMsg("5028", 3), "GTT Ufficiale", nowSec * 1000L)
            .allVehicles.single()
        assertEquals(3, standing.occupancyStatus)
        assertFalse(standing.isOccupancyCrowded)

        val noData = GtfsRtProtobufParser.parseFeedMessage(singleVehicleMsg("5029", 7), "GTT Ufficiale", nowSec * 1000L)
            .allVehicles.single()
        assertEquals(7, noData.occupancyStatus)
        assertFalse(noData.isOccupancyCrowded)

        val omitted = GtfsRtProtobufParser.parseFeedMessage(singleVehicleMsg("5030", null), "GTT Ufficiale", nowSec * 1000L)
            .allVehicles.single()
        assertNull(omitted.occupancyStatus)
        assertFalse(omitted.isOccupancyCrowded)
    }

    @Test
    fun parseFeedMessage_setsHasExplicitTimestampFromEntityTimestamp() {
        val headerTs = 1732180020L
        val missingTsVehicle = buildVehiclePosition(
            tripId = "trip_4_no_ts",
            routeId = "4U",
            directionId = 0,
            lat = 45.0703f,
            lon = 7.6869f,
            bearing = 180.0f,
            speedMs = 6.0f,
            status = 2,
            timestamp = 0L,
            vehicleId = "6012",
            label = "6012",
        )
        val explicitTsVehicle = buildVehiclePosition(
            tripId = "trip_4_with_ts",
            routeId = "4U",
            directionId = 0,
            lat = 45.0710f,
            lon = 7.6875f,
            bearing = 180.0f,
            speedMs = 6.0f,
            status = 2,
            timestamp = 1732180015L,
            vehicleId = "6013",
            label = "6013",
        )

        val out = ByteArrayOutputStream()
        writeLengthDelimited(out, 1, buildFeedHeader(headerTs))
        writeLengthDelimited(out, 2, buildFeedEntity("e1", 4, missingTsVehicle))
        writeLengthDelimited(out, 2, buildFeedEntity("e2", 4, explicitTsVehicle))

        val snapshot = GtfsRtProtobufParser.parseFeedMessage(
            bytes = out.toByteArray(),
            sourceName = "GTT Ufficiale",
            fetchedAtMillis = headerTs * 1000L,
        )
        val byId = snapshot.allVehicles.associateBy { it.vehicleId }
        assertFalse(byId.getValue("6012").hasExplicitTimestamp)
        assertEquals(headerTs, byId.getValue("6012").timestampSeconds)
        assertTrue(byId.getValue("6013").hasExplicitTimestamp)
        assertEquals(1732180015L, byId.getValue("6013").timestampSeconds)
    }

    private fun buildServiceAlertPayload(
        startSec: Long,
        endSec: Long,
        tripId: String,
        tripRouteId: String,
        cause: Int,
        effect: Int,
        headerIt: String,
        descriptionIt: String,
    ): ByteArray {
        val periodOut = ByteArrayOutputStream()
        writeVarintField(periodOut, 1, startSec)
        writeVarintField(periodOut, 2, endSec)

        val tripOut = ByteArrayOutputStream()
        writeString(tripOut, 1, tripId)
        writeString(tripOut, 5, tripRouteId)

        val informedOut = ByteArrayOutputStream()
        writeLengthDelimited(informedOut, 4, tripOut.toByteArray())

        fun translated(text: String): ByteArray {
            val translationOut = ByteArrayOutputStream()
            writeString(translationOut, 1, text)
            writeString(translationOut, 2, "it")
            val tsOut = ByteArrayOutputStream()
            writeLengthDelimited(tsOut, 1, translationOut.toByteArray())
            return tsOut.toByteArray()
        }

        val out = ByteArrayOutputStream()
        writeLengthDelimited(out, 1, periodOut.toByteArray())
        writeLengthDelimited(out, 5, informedOut.toByteArray())
        writeVarintField(out, 6, cause.toLong())
        writeVarintField(out, 7, effect.toLong())
        writeLengthDelimited(out, 10, translated(headerIt))
        writeLengthDelimited(out, 11, translated(descriptionIt))
        return out.toByteArray()
    }

    private fun sampleBus(
        timestampSec: Long = 1732180000L,
        lat: Double = 45.07,
        lon: Double = 7.68,
    ) = BusVehicle(
        entityId = "e",
        vehicleId = "9010",
        label = "9010",
        rawRouteId = "4U",
        lineCode = "4",
        tripId = null,
        directionId = 0,
        latitude = lat,
        longitude = lon,
        bearing = 90f,
        speedKmh = 20f,
        timestampSeconds = timestampSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
    )

    /**
     * 29/12/2026: line 69 had a bus `1237U` with label `16237`. MaTO calls it 16237, so the map had it twice. The other vehicles, where the
     * two numbers say the same thing or have nothing in common, keep the id.
     */
    @Test
    fun aBusWithTwoNumbersIsCalledByTheOneMatoUses() {
        fun vehicle(id: String, label: String): BusVehicle {
            val feed = ByteArrayOutputStream()
            writeLengthDelimited(feed, 1, buildFeedHeader(1_798_560_000L))
            writeLengthDelimited(feed, 2, buildFeedEntity("e", 4, buildVehiclePosition("T1", "69U", 0, 45.07f, 7.68f, 0f, 5f, 2, 1_798_560_000L, id, label)))
            return GtfsRtProtobufParser.parseFeedMessage(feed.toByteArray(), fetchedAtMillis = 1_798_560_010_000L).allVehicles.single()
        }
        assertEquals(
            listOf("16237", "14647", "9320", "16314", "9320", "9320"),
            listOf(
                vehicle("1237U", "16237"), vehicle("1647U", "14647"), vehicle("9320U", "9320"), vehicle("16314U", "16314"),
                vehicle("9320U", ""), vehicle("9320U", "16237"),
            ).map { it.vehicleId },
        )
        val mato = vehicle("16237", "16237").copy(sourceName = "MaTO Live")
        val merged = GttRealtimeRepository.mergeMultiSourceVehicles(listOf(mato), listOf(vehicle("1237U", "16237")), emptyList(), nowMillis = 1_798_560_010_000L)
        assertEquals(listOf("16237"), merged.map { it.vehicleId })
    }

    private fun buildFeedHeader(timestamp: Long): ByteArray {
        val out = ByteArrayOutputStream()
        writeString(out, 1, "2.0")
        writeVarintField(out, 3, timestamp)
        return out.toByteArray()
    }

    private fun buildFeedEntity(id: String, payloadField: Int, payloadBytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        writeString(out, 1, id)
        writeLengthDelimited(out, payloadField, payloadBytes)
        return out.toByteArray()
    }

    private fun buildVehiclePosition(
        tripId: String,
        routeId: String,
        directionId: Int,
        lat: Float,
        lon: Float,
        bearing: Float,
        speedMs: Float,
        status: Int,
        timestamp: Long,
        vehicleId: String,
        label: String,
        occupancyStatus: Int? = null,
    ): ByteArray {
        val tripOut = ByteArrayOutputStream()
        writeString(tripOut, 1, tripId)
        writeString(tripOut, 5, routeId)
        writeVarintField(tripOut, 6, directionId.toLong())

        val posOut = ByteArrayOutputStream()
        writeFloatField(posOut, 1, lat)
        writeFloatField(posOut, 2, lon)
        writeFloatField(posOut, 3, bearing)
        writeFloatField(posOut, 5, speedMs)

        val vehOut = ByteArrayOutputStream()
        writeString(vehOut, 1, vehicleId)
        writeString(vehOut, 2, label)

        val out = ByteArrayOutputStream()
        writeLengthDelimited(out, 1, tripOut.toByteArray())
        writeLengthDelimited(out, 2, posOut.toByteArray())
        writeVarintField(out, 4, status.toLong())
        writeVarintField(out, 5, timestamp)
        writeLengthDelimited(out, 8, vehOut.toByteArray())
        if (occupancyStatus != null) {
            writeVarintField(out, 9, occupancyStatus.toLong())
        }
        return out.toByteArray()
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if ((v and 0x7FL.inv()) == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
    }

    private fun writeVarintField(out: ByteArrayOutputStream, fieldNumber: Int, value: Long) {
        writeVarint(out, ((fieldNumber shl 3) or 0).toLong())
        writeVarint(out, value)
    }

    private fun writeFloatField(out: ByteArrayOutputStream, fieldNumber: Int, value: Float) {
        writeVarint(out, ((fieldNumber shl 3) or 5).toLong())
        val bits = java.lang.Float.floatToRawIntBits(value)
        out.write(bits and 0xFF)
        out.write((bits ushr 8) and 0xFF)
        out.write((bits ushr 16) and 0xFF)
        out.write((bits ushr 24) and 0xFF)
    }

    private fun writeLengthDelimited(out: ByteArrayOutputStream, fieldNumber: Int, payload: ByteArray) {
        writeVarint(out, ((fieldNumber shl 3) or 2).toLong())
        writeVarint(out, payload.size.toLong())
        out.write(payload)
    }

    private fun writeString(out: ByteArrayOutputStream, fieldNumber: Int, text: String) {
        writeLengthDelimited(out, fieldNumber, text.toByteArray(Charsets.UTF_8))
    }
}
