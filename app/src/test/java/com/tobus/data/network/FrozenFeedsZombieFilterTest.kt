package com.tobus.data.network

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reproduces the simulated-fault rollback seen when GTT Official and BusOne Proxy stay frozen on
 * the same response for > 6 minutes while MaTO MQTT Live keeps streaming real-time vehicles
 * (line 4 #6035 on 30/12/2026 09:46:54, line 2 #9715 in earlier fault runs).
 *
 * MaTO MQTT live frames carry no explicit timestamp in the JSON payload (`hasExplicitTimestamp = false`),
 * so `hasAnyFreshTelemetry` previously dropped to `false` once all HTTP vehicles aged past 360 s,
 * disabling zombie filtering and resurrecting 11-minute-old frozen GTT vehicles 1.8 km behind.
 */
class FrozenFeedsZombieFilterTest {

    private val nowSec = 1_798_620_414L // 2026-12-30 09:46:54 CET
    private val nowMillis = nowSec * 1000L

    private fun vehicle(
        id: String,
        line: String,
        lat: Double,
        lon: Double,
        ageSec: Long,
        source: String,
        hasExplicitTs: Boolean,
        isRetained: Boolean = false,
    ) = BusVehicle(
        entityId = "${source}_$id",
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = "T_$id",
        directionId = 0,
        latitude = lat,
        longitude = lon,
        bearing = 35f,
        speedKmh = null,
        timestampSeconds = nowSec - ageSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = setOf(source),
        fetchedAtMillis = nowMillis,
        isMqttRetained = isRetained,
        hasExplicitTimestamp = hasExplicitTs,
    )

    @Test
    fun freshLiveMatoMqtt_keepsZombieFilterActiveWhenGttAndBusOneStayFrozenPast6Minutes() {
        // 30 frozen GTT vehicles all aged 654 s (10m 54s), including #6035 1.8 km behind its real spot
        val frozenGtt = (1..30).map { i ->
            val id = if (i == 1) "6035" else "80${10 + i}"
            vehicle(
                id = id,
                line = "4",
                lat = 45.03369,
                lon = 7.64730,
                ageSec = 654L,
                source = "GTT Ufficiale",
                hasExplicitTs = true,
            )
        }
        // Live MaTO MQTT stream is actively updating other vehicles on line 4 (hasExplicitTimestamp = false)
        val liveMato = listOf(
            vehicle(
                id = "8026",
                line = "4",
                lat = 45.06000,
                lon = 7.67500,
                ageSec = 2L,
                source = "MaTO Live",
                hasExplicitTs = false,
                isRetained = false,
            ),
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = liveMato,
            gttVehicles = frozenGtt,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
        )

        assertTrue("Active MaTO MQTT vehicle must remain visible", merged.any { it.vehicleId == "8026" })
        assertFalse(
            "11-minute-old frozen GTT vehicle #6035 must be dropped as zombie while MaTO MQTT is live",
            merged.any { it.vehicleId == "6035" },
        )
    }

    @Test
    fun clockSkewedDeviceWithNoLiveMato_stillKeepsOldGttVehiclesWhenNothingIsFresh() {
        val skewedGtt = (1..30).map { i ->
            vehicle(
                id = "80${10 + i}",
                line = "4",
                lat = 45.05000,
                lon = 7.66000,
                ageSec = 654L,
                source = "GTT Ufficiale",
                hasExplicitTs = true,
            )
        }

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = skewedGtt,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
        )

        assertTrue("Without any fresh telemetry (e.g. skewed phone clock), GTT vehicles must not all vanish", merged.size == 30)
    }
}
