package com.tobus

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.data.realtime.merge.GttTripDelayEnricher
import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import com.tobus.data.timetable.GtfsStaticRouteExtractor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
            GttFleetGeometry.angleDiffDeg(displayBearing!!.toDouble(), 20.0) < 6.0,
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
            GttFleetGeometry.angleDiffDeg(snappedNorth!!.toDouble(), 20.0) < 6.0,
        )

        val missingSouth = sampleBus(bearing = null, directionId = 1)
        val snappedSouth = GttFleetAnalyzer.resolveDisplayBearing(missingSouth, patterns, 1)
        assertNotNull(snappedSouth)
        assertTrue(
            "Expected ~200° tangent for dir 1, got $snappedSouth",
            GttFleetGeometry.angleDiffDeg(snappedSouth!!.toDouble(), 200.0) < 6.0,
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

        val enrichedGtfs = GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
            vehicles = listOf(busMissing, busDeclared, busOtherLine),
            targetLine = "4",
            tripDirections = tripDirs,
            routePatterns = line4Patterns(idPrefix = "gtfs_4"),
        )
        assertEquals(0, enrichedGtfs[0].directionId)
        assertEquals(1, enrichedGtfs[1].directionId)
        assertNull(enrichedGtfs[2].directionId)

        // Safety guard: Overpass patterns have synthetic 0/1 ordering, so static GTFS direction_id must NOT be injected
        val skippedOverpass = GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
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
        val enriched = GttTripDelayEnricher.enrichWithTripUpdates(listOf(bus), listOf(tu))
        assertEquals(1, enriched.single().directionId)
        assertEquals("401", enriched.single().nextStopId)
    }

    @Test
    fun movementTrackerOverridesContradictorySidewaysBearingAfterConfirmedPhysicalMove() {
        val cacheDir = File(tempFolder.root, "cache").apply { mkdirs() }
        val cache = GttRepositoryDiskCache(cacheDir)
        val depotService = com.tobus.data.depots.GttDepotGeometryService(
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
            GttFleetGeometry.angleDiffDeg(corrected!!.toDouble(), 0.0) < 10.0,
        )
    }

    /**
     * Tram 1381 of line 9 on 25/12/2026, raw GTT positions: heading south, it stops and its compass jumps to 324°
     * although it moved 2 metres; then it goes on south. On the map it appeared to turn back and changed direction.
     */
    @Test
    fun compassOfAStoppedVehicleDoesNotReplaceTheHeadingSeenInMotion() {
        val cacheDir = File(tempFolder.root, "cache_rest").apply { mkdirs() }
        val depotService = com.tobus.data.depots.GttDepotGeometryService(
            cacheFileProvider = { File(cacheDir, "depots.json") },
            httpClientProvider = { okhttp3.OkHttpClient() },
            userAgent = "Test",
            overpassEndpoints = emptyList(),
        )
        val tracker = GttMovementTracker(GttRepositoryDiskCache(cacheDir), depotService)
        val t0 = 1_798_225_231L
        fun read(second: Long, lat: Double, lon: Double, bearing: Float): Float? {
            val bus = sampleBus(vehicleId = "1381", lineCode = "9", lat = lat, lon = lon, bearing = bearing, tripId = null)
            return tracker.enrichWithTripUpdatesAndMovement(listOf(bus), emptyList(), second * 1000L).single().bearing
        }

        read(t0, 45.103840, 7.662280, 201f)
        read(t0 + 28, 45.103081, 7.661970, 195f)
        assertEquals(207f, read(t0 + 59, 45.100700, 7.660370, 207f))
        assertEquals("Stopped: the heading seen in motion stays", 207f, read(t0 + 90, 45.100712, 7.660350, 324f))
        assertEquals("Moving again: the compass counts again", 203f, read(t0 + 119, 45.099171, 7.659360, 203f))

        // A real turn back is believed as soon as the vehicle moves
        assertEquals(25f, read(t0 + 149, 45.100712, 7.660350, 25f))
    }

    /** Without having seen the vehicle move there is nothing better than its compass. */
    @Test
    fun compassOfAVehicleNeverSeenMovingIsKept() {
        val cacheDir = File(tempFolder.root, "cache_cold").apply { mkdirs() }
        val depotService = com.tobus.data.depots.GttDepotGeometryService(
            cacheFileProvider = { File(cacheDir, "depots.json") },
            httpClientProvider = { okhttp3.OkHttpClient() },
            userAgent = "Test",
            overpassEndpoints = emptyList(),
        )
        val tracker = GttMovementTracker(GttRepositoryDiskCache(cacheDir), depotService)
        val t0 = 1_798_225_290_000L
        val bus = sampleBus(vehicleId = "1381", lineCode = "9", lat = 45.1007, lon = 7.66037, bearing = 207f, tripId = null)
        tracker.enrichWithTripUpdatesAndMovement(listOf(bus), emptyList(), t0)
        val second = tracker.enrichWithTripUpdatesAndMovement(listOf(bus.copy(bearing = 324f)), emptyList(), t0 + 30_000L)
        assertEquals(324f, second.single().bearing)
    }
}
