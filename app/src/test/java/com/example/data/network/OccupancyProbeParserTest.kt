package com.example.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class OccupancyProbeParserTest {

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

    private fun writeTag(out: ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
        writeVarint(out, ((fieldNumber shl 3) or wireType).toLong())
    }

    private fun writeString(out: ByteArrayOutputStream, fieldNumber: Int, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        writeTag(out, fieldNumber, 2)
        writeVarint(out, bytes.size.toLong())
        out.write(bytes)
    }

    private fun writeBytesField(out: ByteArrayOutputStream, fieldNumber: Int, payload: ByteArray) {
        writeTag(out, fieldNumber, 2)
        writeVarint(out, payload.size.toLong())
        out.write(payload)
    }

    private fun writeFloat(out: ByteArrayOutputStream, fieldNumber: Int, value: Float) {
        writeTag(out, fieldNumber, 5)
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value)
        out.write(buf.array())
    }

    private fun buildVehicleFeedMessage(
        vehicleId: String,
        routeId: String,
        occupancyStatus: Int? = null,
        occupancyPercentage: Int? = null,
    ): ByteArray {
        val trip = ByteArrayOutputStream().apply {
            writeString(this, 1, "trip_123")
            writeString(this, 5, routeId)
        }.toByteArray()

        val pos = ByteArrayOutputStream().apply {
            writeFloat(this, 1, 45.0703f)
            writeFloat(this, 2, 7.6869f)
        }.toByteArray()

        val vehDesc = ByteArrayOutputStream().apply {
            writeString(this, 1, vehicleId)
            writeString(this, 2, vehicleId)
        }.toByteArray()

        val vp = ByteArrayOutputStream().apply {
            writeBytesField(this, 1, trip)
            writeBytesField(this, 2, pos)
            writeTag(this, 5, 0)
            writeVarint(this, 1_760_000_000L)
            writeBytesField(this, 8, vehDesc)
            if (occupancyStatus != null) {
                writeTag(this, 9, 0)
                writeVarint(this, occupancyStatus.toLong())
            }
            if (occupancyPercentage != null) {
                writeTag(this, 10, 0)
                writeVarint(this, occupancyPercentage.toLong())
            }
        }.toByteArray()

        val entity = ByteArrayOutputStream().apply {
            writeString(this, 1, "ent_$vehicleId")
            writeBytesField(this, 4, vp)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            writeBytesField(this, 2, entity)
        }.toByteArray()
    }

    @Test
    fun gtfsRtParser_decodesOccupancyStatusAndPercentage() {
        val bytes = buildVehicleFeedMessage(
            vehicleId = "9700",
            routeId = "2U",
            occupancyStatus = 5, // FULL
            occupancyPercentage = 94,
        )
        val snap = GtfsRtProtobufParser.parseFeedMessage(bytes, "GTT Ufficiale", 1_760_000_005_000L)
        assertEquals(1, snap.allVehicles.size)
        val bus = snap.allVehicles.first()
        assertEquals(5, bus.occupancyStatus)
        assertEquals(94, bus.occupancyPercentage)
        assertEquals("FULL(5)/94%", bus.rawOccupancyTag)

        val summary = GtfsRtProtobufParser.summarizeGtfsOccupancyProbe(snap.allVehicles)
        assertTrue(summary.contains("1/1"))
        assertTrue(summary.contains("FULL(5)=1"))
        assertTrue(summary.contains("pct=1(94..94%)"))
        assertTrue(summary.contains("#9700(L.2)=FULL(5)/94%"))
    }

    @Test
    fun gtfsRtParser_handlesAbsentOccupancyFieldsGracefully() {
        val bytes = buildVehicleFeedMessage(vehicleId = "9606", routeId = "2U")
        val snap = GtfsRtProtobufParser.parseFeedMessage(bytes, "GTT Ufficiale", 1_760_000_005_000L)
        val bus = snap.allVehicles.first()
        assertNull(bus.occupancyStatus)
        assertNull(bus.occupancyPercentage)
        assertNull(bus.rawOccupancyTag)

        val summary = GtfsRtProtobufParser.summarizeGtfsOccupancyProbe(snap.allVehicles)
        assertEquals("0/1 (nessun campo occupancy)", summary)
    }

    @Test
    fun matoPositionalParser_probesField7FullValuesAndLength() {
        val now = 1_760_000_005_000L
        val fullTrue = MatoMqttLiveClient.parseMatoMessage(
            topic = "/2/9700",
            payload = "[7.6869, 45.0703, 180, 22, \"12345\", 0, 1234, true]".toByteArray(),
            nowMillis = now,
        ).first()
        assertEquals("f7=bool:true", fullTrue.rawOccupancyTag)
        assertTrue(MatoMqttLiveClient.isInterestingMatoOccupancyTag(fullTrue.rawOccupancyTag!!))

        val fullFalse = MatoMqttLiveClient.parseMatoMessage(
            topic = "/2/9701",
            payload = "[7.6869, 45.0703, 180, 22, \"12346\", 0, 1234, false]".toByteArray(),
            nowMillis = now,
        ).first()
        assertEquals("f7=bool:false", fullFalse.rawOccupancyTag)
        assertFalse(MatoMqttLiveClient.isInterestingMatoOccupancyTag(fullFalse.rawOccupancyTag!!))

        val fullCode = MatoMqttLiveClient.parseMatoMessage(
            topic = "/2/9702",
            payload = "[7.6869, 45.0703, 180, 22, \"12347\", 0, 1234, 2]".toByteArray(),
            nowMillis = now,
        ).first()
        assertEquals("f7=num:2", fullCode.rawOccupancyTag)
        assertTrue(MatoMqttLiveClient.isInterestingMatoOccupancyTag(fullCode.rawOccupancyTag!!))

        val noField7 = MatoMqttLiveClient.parseMatoMessage(
            topic = "/2/9703",
            payload = "[7.6869, 45.0703, 180, 22, \"12348\", 0, 1234]".toByteArray(),
            nowMillis = now,
        ).first()
        assertEquals("len=7(no_f7)", noField7.rawOccupancyTag)
        assertFalse(MatoMqttLiveClient.isInterestingMatoOccupancyTag(noField7.rawOccupancyTag!!))
    }
}
