package com.tobus

import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import com.tobus.data.model.TripDelayInfo
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.network.GtfsStaticRouteExtractor
import com.tobus.data.network.GttMovementTracker
import com.tobus.data.network.GttRepositoryDiskCache
import com.tobus.data.network.GttVehicleMergeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BearingAndDirectionStabilityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Straight NNE (~20°) / SSW (~200°) corridor modelling Line 4 along Corso Giulio Cesare.
     */
    private fun line4Patterns(idPrefix: String = "gtfs_4"): List<RoutePattern> {
        val south = GeoPoint(45.0600, 7.6800)
        val mid = GeoPoint(45.0750, 7.6876)
        val north = GeoPoint(45.0900, 7.6952)
        return listOf(
            RoutePattern(
                id = "${idPrefix}_0",
                name = "Linea 4 -> Falchera",
                directionId = 0,
                segments = listOf(listOf(south, mid, north)),
                stops = listOf(
                    TransitStop("400", "400", "Sud", south.lat, south.lon, 0, 0),
                    TransitStop("401", "401", "Centro Nord", mid.lat, mid.lon, 0, 1),
                    TransitStop("402", "402", "Falchera", north.lat, north.lon, 0, 2),
                ),
            ),
            RoutePattern(
                id = "${idPrefix}_1",
                name = "Linea 4 -> Drosso",
                directionId = 1,
                segments = listOf(listOf(north, mid, south)),
                stops = listOf(
                    TransitStop("412", "412", "Falchera", north.lat, north.lon, 1, 0),
                    TransitStop("411", "411", "Centro Sud", mid.lat, mid.lon, 1, 1),
                    TransitStop("410", "410", "Drosso", south.lat, south.lon, 1, 2),
                ),
            ),
        )
    }

    private fun sampleBus(
        vehicleId: String = "8038",
        lineCode: String = "4",
        lat: Double = 45.0750,
        lon: Double = 7.6876,
        bearing: Float? = null,
        speedKmh: Float? = null,
        directionId: Int? = null,
        tripId: String? = "trip_north_1",
        stopId: String? = null,
        nextStopId: String? = null,
    ): BusVehicle = BusVehicle(
        entityId = "e_$vehicleId",
        vehicleId = vehicleId,
        label = vehicleId,
        rawRouteId = "${lineCode}U",
        lineCode = lineCode,
        tripId = tripId,
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        timestampSeconds = 1_750_000_000L,
        stopId = stopId,
        nextStopId = nextStopId,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = "GTT Ufficiale",
        fetchedAtMillis = 1_750_000_000_000L,
    )

    @Test
    fun sidewaysColdStartBearingOnSharedCorridorDoesNotFalselyLockDirectionAndShowsDot() {
        val patterns = line4Patterns()
        val bus = sampleBus(bearing = 270f, directionId = null)

        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, patterns)
        assertNull("Sideways 270° bearing on 20°/200° track should remain unresolved", resolvedDir)

        val displayBearing = GttFleetAnalyzer.resolveDisplayBearing(bus, patterns, resolvedDir)
        assertNull("Unresolved cold-start sideways bearing should return null (NODIR dot)", displayBearing)
    }

    @Test
    fun sidewaysColdStartBearingStillHonorsUniqueStopIdMatch() {
        val patterns = line4Patterns()
        val bus = sampleBus(bearing = 270f, directionId = null, nextStopId = "401")

        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, patterns)
        assertEquals(0, resolvedDir)

        val displayBearing = GttFleetAnalyzer.resolveDisplayBearing(bus, patterns, resolvedDir)
        assertNotNull(displayBearing)
        assertTrue(
            "Expected NNE tangent (~20°), got $displayBearing",
            GttFleetAnalyzer.angleDiffDeg(displayBearing!!.toDouble(), 20.0) < 6.0,
        )
    }

    @Test
    fun knownDirectionSnapsSidewaysAndMissingBearingToRouteTangent() {
        val patterns = line4Patterns()

        val sidewaysNorth = sampleBus(bearing = 275f, directionId = 0)
        val snappedNorth = GttFleetAnalyzer.resolveDisplayBearing(sidewaysNorth, patterns, 0)
        assertNotNull(snappedNorth)
        assertTrue(
            "Expected ~20° tangent for dir 0, got $snappedNorth",
            GttFleetAnalyzer.angleDiffDeg(snappedNorth!!.toDouble(), 20.0) < 6.0,
        )

        val missingSouth = sampleBus(bearing = null, directionId = 1)
        val snappedSouth = GttFleetAnalyzer.resolveDisplayBearing(missingSouth, patterns, 1)
        assertNotNull(snappedSouth)
        assertTrue(
            "Expected ~200° tangent for dir 1, got $snappedSouth",
            GttFleetAnalyzer.angleDiffDeg(snappedSouth!!.toDouble(), 200.0) < 6.0,
        )
    }

    @Test
    fun alignedBearingAndOffRouteAndFastOppositeTravelArePreserved() {
        val patterns = line4Patterns()

        // Already aligned within 25° -> preserve raw bearing
        val aligned = sampleBus(bearing = 28f, directionId = 0)
        assertEquals(28f, GttFleetAnalyzer.resolveDisplayBearing(aligned, patterns, 0))

        // High-speed opposite movement (>= 12 km/h, >= 135° off declared dir) -> never lie
        val fastOpposite = sampleBus(bearing = 200f, speedKmh = 26f, directionId = 0)
        assertEquals(200f, GttFleetAnalyzer.resolveDisplayBearing(fastOpposite, patterns, 0))

        // Off-route (> 45m from polyline, ~150m east) -> preserve raw bearing untouched
        val offRoute = sampleBus(lat = 45.0750, lon = 7.6898, bearing = 270f, directionId = 0)
        assertEquals(270f, GttFleetAnalyzer.resolveDisplayBearing(offRoute, patterns, 0))
    }

    @Test
    fun extractTripDirectionsFromZipOnlyReturnsExplicitDirections() {
        val zipFile = File(tempFolder.root, "test_gtfs.zip")
        ZipOutputStream(zipFile.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("routes.txt"))
            zos.write(
                """
                route_id,route_short_name,route_long_name
                4U,4,Linea 4
                15U,15,Linea 15
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("trips.txt"))
            zos.write(
                """
                route_id,service_id,trip_id,direction_id,shape_id
                4U,S1,gtt:1001,0,SH0
                4U,S1,1002,1,SH1
                4U,S1,1003,,SH0
                15U,S1,2001,1,SH15
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()
        }

        val map = GtfsStaticRouteExtractor.extractTripDirectionsFromZip(zipFile, "4")
        assertEquals(0, map["1001"])
        assertEquals(1, map["1002"])
        assertNull("Blank direction_id must never be fabricated as 0", map["1003"])
        assertNull("Other line's trip must not be included", map["2001"])
    }

    @Test
    fun staticTripEnrichmentFillsMissingDirectionAndSkipsOverpassPatterns() {
        val busMissing = sampleBus(vehicleId = "8001", directionId = null, tripId = "1001")
        val busDeclared = sampleBus(vehicleId = "8002", directionId = 1, tripId = "1001")
        val busOtherLine = sampleBus(vehicleId = "9001", lineCode = "15", directionId = null, tripId = "1001")
        val tripDirs = mapOf("1001" to 0)

        val enrichedGtfs = GttVehicleMergeEngine.enrichMissingDirectionsFromStaticTrips(
            vehicles = listOf(busMissing, busDeclared, busOtherLine),
            targetLine = "4",
            tripDirections = tripDirs,
            routePatterns = line4Patterns(idPrefix = "gtfs_4"),
        )
        assertEquals(0, enrichedGtfs[0].directionId)
        assertEquals(1, enrichedGtfs[1].directionId)
        assertNull(enrichedGtfs[2].directionId)

        // Safety guard: Overpass patterns have synthetic 0/1 ordering, so static GTFS direction_id must NOT be injected
        val skippedOverpass = GttVehicleMergeEngine.enrichMissingDirectionsFromStaticTrips(
            vehicles = listOf(busMissing),
            targetLine = "4",
            tripDirections = tripDirs,
            routePatterns = line4Patterns(idPrefix = "osm_4"),
        )
        assertNull(skippedOverpass[0].directionId)
    }

    @Test
    fun tripUpdatesBorrowDirectionIdWhenVehiclePositionOmitsIt() {
        val bus = sampleBus(vehicleId = "8010", directionId = null, tripId = "5555")
        val tu = TripDelayInfo(
            tripId = "5555",
            vehicleId = "8010",
            routeId = "4U",
            delaySeconds = 60,
            nextStopId = "401",
            timestampSeconds = 1_750_000_000L,
            directionId = 1,
        )
        val enriched = GttVehicleMergeEngine.enrichWithTripUpdates(listOf(bus), listOf(tu))
        assertEquals(1, enriched.single().directionId)
        assertEquals("401", enriched.single().nextStopId)
    }

    @Test
    fun movementTrackerOverridesContradictorySidewaysBearingAfterConfirmedPhysicalMove() {
        val cacheDir = File(tempFolder.root, "cache").apply { mkdirs() }
        val cache = GttRepositoryDiskCache(cacheDir)
        val depotService = com.tobus.data.network.GttDepotGeometryService(
            cacheFileProvider = { File(cacheDir, "depots.json") },
            httpClientProvider = { okhttp3.OkHttpClient() },
            userAgent = "Test",
            overpassEndpoints = emptyList(),
        )
        val tracker = GttMovementTracker(cache, depotService)
        val t0 = 1_750_000_000_000L

        // Poll 1: bus starts with noisy sideways 270° bearing
        val first = sampleBus(
            vehicleId = "8099",
            lat = 45.0700,
            lon = 7.6850,
            bearing = 270f,
            speedKmh = 20f,
        )
        val out1 = tracker.enrichWithTripUpdatesAndMovement(listOf(first), emptyList(), t0)
        assertEquals(270f, out1.single().bearing)

        // Poll 2 (10s later): bus physically moved ~35m due North (~0°), but GPS transponder still emits 270°
        val second = first.copy(
            latitude = 45.07032,
            longitude = 7.6850,
            bearing = 270f,
            fetchedAtMillis = t0 + 10_000L,
        )
        val out2 = tracker.enrichWithTripUpdatesAndMovement(listOf(second), emptyList(), t0 + 10_000L)
        val corrected = out2.single().bearing
        assertNotNull(corrected)
        assertTrue(
            "Expected physical North displacement (~0°) to override stuck 270°, got $corrected",
            GttFleetAnalyzer.angleDiffDeg(corrected!!.toDouble(), 0.0) < 10.0,
        )
    }
}
