package com.tobus

import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import com.tobus.data.network.GttRouteGeometryService
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteCacheAutoHealTest {

    private val nowMillis = 1_796_632_600_000L // 2026-12-07 ~09:36 Europe/Rome

    // Mirrors Line 12 in Mirafiori Nord:
    // dir 0 (orange) runs along the southern road (~45.0250),
    // cached dir 1 (cyan) erroneously loops ~450m north (~45.0290).
    private val southBranchOrange = RoutePattern(
        id = "gtfs_12_dir0",
        name = "12 -> Allason Cap",
        directionId = 0,
        segments = listOf(
            listOf(
                GeoPoint(45.0250, 7.6000),
                GeoPoint(45.0250, 7.6150),
                GeoPoint(45.0250, 7.6300),
            ),
        ),
        stops = listOf(
            TransitStop("s0", "100", "Start", 45.0250, 7.6000, directionId = 0, sequence = 0),
            TransitStop("s1", "101", "End", 45.0250, 7.6300, directionId = 0, sequence = 1),
        ),
    )

    private val staleNorthLoopCyan = RoutePattern(
        id = "gtfs_12_dir1_stale",
        name = "12 -> Vittorio Emanuele II",
        directionId = 1,
        segments = listOf(
            listOf(
                GeoPoint(45.0290, 7.6000),
                GeoPoint(45.0290, 7.6150),
                GeoPoint(45.0290, 7.6300),
            ),
        ),
        stops = listOf(
            TransitStop("n0", "200", "Start N", 45.0290, 7.6000, directionId = 1, sequence = 0),
            TransitStop("n1", "201", "End N", 45.0290, 7.6300, directionId = 1, sequence = 1),
        ),
    )

    private fun testBus(
        vehicleId: String,
        lat: Double,
        lon: Double,
        bearing: Float,
        speedKmh: Float,
        directionId: Int?,
        tripId: String?,
        ageSec: Long = 4L,
    ) = BusVehicle(
        entityId = "v_$vehicleId",
        vehicleId = vehicleId,
        label = vehicleId,
        rawRouteId = "12U",
        lineCode = "12",
        tripId = tripId,
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        timestampSeconds = nowMillis / 1000L - ageSec,
        stopId = null,
        status = com.tobus.data.model.VehicleStopStatus.IN_TRANSIT_TO,
        lastMovedAtMillis = nowMillis - ageSec * 1000L,
        fetchedAtMillis = nowMillis,
    )

    @Test
    fun detectCachedRouteMismatch_catchesCyanBusRunningOnSouthernBranchWhileCachedCyanIsNorth() {
        val cyanBusOnSouthRoad = testBus(
            vehicleId = "9004",
            lat = 45.0250,
            lon = 7.6150,
            bearing = 90f,
            speedKmh = 26f,
            directionId = 1,
            tripId = "trip_feriale_12_dir1",
        )

        val reason = GttFleetAnalyzer.detectCachedRouteMismatch(
            vehicles = listOf(cyanBusOnSouthRoad),
            routePatterns = listOf(southBranchOrange, staleNorthLoopCyan),
            nowMillis = nowMillis,
        )

        assertNotNull("Expected direction-specific branch mismatch to be detected", reason)
        assertTrue("Expected dir_mismatch reason, got: $reason", reason!!.startsWith("dir_mismatch:#9004"))
    }

    @Test
    fun detectCachedRouteMismatch_returnsNullWhenBusMatchesOwnDirection() {
        val cyanBusAligned = testBus(
            vehicleId = "9004",
            lat = 45.0290,
            lon = 7.6150,
            bearing = 90f,
            speedKmh = 26f,
            directionId = 1,
            tripId = "trip_12_dir1",
        )

        val reason = GttFleetAnalyzer.detectCachedRouteMismatch(
            vehicles = listOf(cyanBusAligned),
            routePatterns = listOf(southBranchOrange, staleNorthLoopCyan),
            nowMillis = nowMillis,
        )

        assertNull("Expected aligned bus to report no mismatch", reason)
    }

    @Test
    fun detectCachedRouteMismatch_ignoresDepotAndTerminusBuses() {
        // Bus parked inside Deposito Nizza (Corso Bramante 68: 45.042111, 7.669171)
        val depotBus = testBus(
            vehicleId = "2401",
            lat = 45.042111,
            lon = 7.669171,
            bearing = 0f,
            speedKmh = 0f,
            directionId = 1,
            tripId = "trip_depot",
            ageSec = 8L,
        )
        // Bus near terminus at (45.0250, 7.6000)
        val terminusBus = testBus(
            vehicleId = "2402",
            lat = 45.0251,
            lon = 7.6001,
            bearing = 270f,
            speedKmh = 12f,
            directionId = 1,
            tripId = "trip_term",
        )

        val reason = GttFleetAnalyzer.detectCachedRouteMismatch(
            vehicles = listOf(depotBus, terminusBus),
            routePatterns = listOf(southBranchOrange, staleNorthLoopCyan),
            nowMillis = nowMillis,
        )

        assertNull("Depot and terminus buses must never trigger route mismatch auto-heal", reason)
    }

    @Test
    fun detectCachedRouteMismatch_catchesDetourOffAllCachedPolylinesForActiveTrip() {
        val detouredBus = testBus(
            vehicleId = "2424",
            lat = 45.0340, // > 500m north of both cached branches, outside depots
            lon = 7.6150,
            bearing = 90f,
            speedKmh = 31f,
            directionId = null,
            tripId = "trip_detour_mercato",
            ageSec = 3L,
        )

        val reason = GttFleetAnalyzer.detectCachedRouteMismatch(
            vehicles = listOf(detouredBus),
            routePatterns = listOf(southBranchOrange, staleNorthLoopCyan),
            nowMillis = nowMillis,
        )

        assertNotNull("Expected overall detour mismatch", reason)
        assertTrue("Expected off_route reason, got: $reason", reason!!.startsWith("off_route:#2424"))
    }

    @Test
    fun pruneStaleDiskRouteCachesIfNeeded_deletesPreviousDaysAndKeepsToday() {
        val tempDir = Files.createTempDirectory("tobus_route_cache_test").toFile()
        try {
            val yesterday = File(tempDir, "route_v5_12_20261206.json").apply { writeText("[]") }
            val legacy = File(tempDir, "route_v4_12_20261205.json").apply { writeText("[]") }
            val today = File(tempDir, "route_v5_12_20261207.json").apply { writeText("[]") }
            val unrelated = File(tempDir, "other_cache.txt").apply { writeText("keep") }

            val service = GttRouteGeometryService(
                cacheDirProvider = { tempDir },
                matoFastHttpClientProvider = { OkHttpClient() },
                routeHttpClientProvider = { OkHttpClient() },
                staticRouteStoreProvider = { error("Not used in prune test") },
                stopNameCache = ConcurrentHashMap(),
                userAgent = "ToBus-Test",
                matoEndpoints = emptyList(),
                overpassEndpoints = emptyList(),
            )

            val deletedFirst = service.pruneStaleDiskRouteCachesIfNeeded("20261207")
            val deletedSecond = service.pruneStaleDiskRouteCachesIfNeeded("20261207")

            assertEquals(2, deletedFirst)
            assertEquals(0, deletedSecond)
            assertFalse(yesterday.exists())
            assertFalse(legacy.exists())
            assertTrue(today.exists())
            assertTrue(unrelated.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
