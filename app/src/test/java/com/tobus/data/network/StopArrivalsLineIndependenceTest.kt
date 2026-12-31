package com.tobus.data.network

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopArrivalsLineIndependenceTest {

    private val nowMillis = 1_774_782_000_000L // fixed epoch
    private val nowSec = nowMillis / 1000L

    private fun buildStraightEastPattern(
        lineCode: String,
        directionId: Int,
        headsign: String,
        lat: Double,
        startLon: Double,
        endLon: Double,
        stop: TransitStop? = null,
    ): RoutePattern {
        val steps = 20
        val points = (0..steps).map { i ->
            val t = i.toDouble() / steps.toDouble()
            GeoPoint(lat, startLon + (endLon - startLon) * t)
        }
        return RoutePattern(
            id = "pat_${lineCode}_$directionId",
            name = "$lineCode - $headsign",
            directionId = directionId,
            segments = listOf(points),
            stops = listOfNotNull(stop),
        )
    }

    private fun makeBus(
        id: String,
        lineCode: String,
        rawRouteId: String,
        directionId: Int,
        lat: Double,
        lon: Double,
        bearing: Float,
        speedKmh: Float,
        ageSec: Long,
        sourceName: String = "GTT Ufficiale",
    ): BusVehicle = BusVehicle(
        entityId = "e_$id",
        vehicleId = id,
        label = id,
        rawRouteId = rawRouteId,
        lineCode = lineCode,
        tripId = "T_${lineCode}_$id",
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        timestampSeconds = nowSec - ageSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = sourceName,
        contributingSources = setOf(sourceName),
        lastMovedAtMillis = nowMillis - ageSec * 1_000L,
        fetchedAtMillis = nowMillis - ageSec * 1_000L,
    )

    @Test
    fun switchingActiveLinePreservesExactGpsLinksAndLiveArrivalsAtSameStop() {
        // Stop #317 Santa Rita served by both Line 5 (dir 0 -> Piazza Arbarello) and Line 12 (dir 1 -> Allamano)
        val stop317 = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "SANTA RITA",
            lat = 45.0430,
            lon = 7.6400,
            directionId = 0,
        )

        val line5Patterns = listOf(
            buildStraightEastPattern("5", 0, "PIAZZA ARBARELLO", 45.0430, 7.6000, 7.6800, stop317.copy(directionId = 0)),
            buildStraightEastPattern("5", 1, "ORBASSANO", 45.0430, 7.6800, 7.6000, null),
        )
        val line12Patterns = listOf(
            buildStraightEastPattern("12", 0, "BORGO VITTORIA", 45.0430, 7.6800, 7.6000, null),
            buildStraightEastPattern("12", 1, "ALLAMANO", 45.0430, 7.6000, 7.6800, stop317.copy(directionId = 1)),
        )

        // Line 5 bus #9317 is ~1.5 km upstream heading east (90 deg) -> ETA ~5 min
        val busLine5 = makeBus(
            id = "9317",
            lineCode = "5",
            rawRouteId = "5U",
            directionId = 0,
            lat = 45.0430,
            lon = 7.6200,
            bearing = 90f,
            speedKmh = 22f,
            ageSec = 4L,
        )
        // Line 12 bus #9042 is ~1.2 km upstream heading east (90 deg) -> ETA ~4 min
        val busLine12Matched = makeBus(
            id = "9042",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            lat = 45.0430,
            lon = 7.6240,
            bearing = 90f,
            speedKmh = 20f,
            ageSec = 5L,
        )
        // Line 12 second bus #9065 is ~2.8 km upstream heading east, missed by Palina -> should be GPS-injected regardless of active line!
        val busLine12Unreported = makeBus(
            id = "9065",
            lineCode = "12",
            rawRouteId = "12U",
            directionId = 1,
            lat = 45.0430,
            lon = 7.6040,
            bearing = 90f,
            speedKmh = 25f,
            ageSec = 6L,
        )

        val allPool = listOf(busLine5, busLine12Matched, busLine12Unreported)
        val rawPalina = listOf(
            StopArrival(
                lineCode = "5",
                headsign = "PIAZZA ARBARELLO",
                arrivalEpochSeconds = nowSec + 300L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
            StopArrival(
                lineCode = "12",
                headsign = "ALLAMANO",
                arrivalEpochSeconds = nowSec + 240L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
        )

        // Case A: Line 5 is active on the map (Line 12 is a crossing line)
        val whenLine5Active = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317.copy(directionId = 0),
            preferredLine = "5",
            liveVehicles = listOf(busLine5),
            allLivePool = allPool,
            routePatterns = line5Patterns,
            rawArrivals = rawPalina,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("12" to line12Patterns),
        )

        // Case B: User switches to Line 12 (Line 5 becomes a crossing line)
        val whenLine12Active = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317.copy(directionId = 1),
            preferredLine = "12",
            liveVehicles = listOf(busLine12Matched, busLine12Unreported),
            allLivePool = allPool,
            routePatterns = line12Patterns,
            rawArrivals = rawPalina,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("5" to line5Patterns),
        )

        fun signature(list: List<StopArrival>) = list
            .map { Triple(it.lineCode, it.vehicleId, it.isRealtime) }
            .toSet()

        assertEquals(
            "GPS-linked vehicles and live arrivals must be identical regardless of active line",
            signature(whenLine5Active),
            signature(whenLine12Active),
        )
        assertTrue(whenLine5Active.any { it.lineCode == "5" && it.vehicleId == "9317" })
        assertTrue(whenLine5Active.any { it.lineCode == "12" && it.vehicleId == "9042" })
        assertTrue(whenLine5Active.any { it.lineCode == "12" && it.vehicleId == "9065" })
    }

    @Test
    fun linksUpstreamLiveBusOver10KmAwayOnLongSuburbanRoute() {
        // Real Turin scenario: Line 5 bus #9325 coming from Orbassano (~11.8 km upstream) toward Santa Rita #317
        val stop317 = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "SANTA RITA",
            lat = 45.0430,
            lon = 7.6400,
            directionId = 0,
        )
        // ~15 km corridor from lon 7.4800 to 7.6800 at lat 45.0430 (~78.6 km per degree lon)
        val line5Patterns = listOf(
            buildStraightEastPattern("5", 0, "PIAZZA ARBARELLO", 45.0430, 7.4800, 7.6800, stop317),
            buildStraightEastPattern("5", 1, "ORBASSANO", 45.0430, 7.6800, 7.4800, null),
        )
        // Bus at lon 7.4900 -> 0.15 deg * 78.6 km ~= 11.8 km upstream of stop317 (at 7.6400)
        val bus9325 = makeBus(
            id = "9325",
            lineCode = "5",
            rawRouteId = "5U",
            directionId = 0,
            lat = 45.0430,
            lon = 7.4900,
            bearing = 90f,
            speedKmh = 31f,
            ageSec = 3L,
        )
        // Palina predicts arrival in ~35 min (2100s)
        val palinaArr = StopArrival(
            lineCode = "5",
            headsign = "PIAZZA ARBARELLO",
            arrivalEpochSeconds = nowSec + 2_100L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )

        val result = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "5",
            liveVehicles = listOf(bus9325),
            allLivePool = listOf(bus9325),
            routePatterns = line5Patterns,
            rawArrivals = listOf(palinaArr),
            nowMillis = nowMillis,
        )

        val matched = result.firstOrNull { it.lineCode == "5" && it.isRealtime }
        assertNotNull("Expected realtime Line 5 arrival to be kept", matched)
        assertEquals("Long-route upstream bus >10km away should link its GPS crosshair", "9325", matched?.vehicleId)
    }

    @Test
    fun headsignDisambiguatesMissingVariantStopOnTwoWayStreetWithoutWeakeningEmptyHeadsignSafety() {
        val variantStop = TransitStop(
            stopId = "9999",
            stopCode = "9999",
            name = "CORSO ORBASSANO VARIANT",
            lat = 45.0430,
            lon = 7.6400,
            directionId = 0,
        )
        // Both directions run along the exact same street polyline, and neither pattern.stops contains stop 9999
        val twoWayPatterns = listOf(
            buildStraightEastPattern("5", 0, "PIAZZA ARBARELLO", 45.0430, 7.6000, 7.6800, stop = null),
            buildStraightEastPattern("5", 1, "ORBASSANO", 45.0430, 7.6800, 7.6000, stop = null),
        )

        // Safety invariant: without headsigns, ambiguous two-way street MUST still return null
        val withoutHeadsign = GttRealtimeRepository.resolveStopDirectionOnLinePatterns(
            stop = variantStop,
            linePatterns = twoWayPatterns,
            arrivalHeadsigns = emptyList(),
        )
        assertNull("Ambiguous two-way street without headsign must stay null", withoutHeadsign)

        // With an unambiguous Palina headsign, direction resolves accurately
        val dirArbarello = GttRealtimeRepository.resolveStopDirectionOnLinePatterns(
            stop = variantStop,
            linePatterns = twoWayPatterns,
            arrivalHeadsigns = listOf("PIAZZA ARBARELLO"),
        )
        assertEquals(0, dirArbarello)

        val dirOrbassano = GttRealtimeRepository.resolveStopDirectionOnLinePatterns(
            stop = variantStop,
            linePatterns = twoWayPatterns,
            arrivalHeadsigns = listOf("ORBASSANO"),
        )
        assertEquals(1, dirOrbassano)
    }

    @Test
    fun singlePassBatchGtfsZipExtractionMatchesSingleLineExtraction() {
        val tempZip = File.createTempFile("gtt_batch_test_", ".zip")
        try {
            ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
                fun writeEntry(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                writeEntry(
                    "routes.txt",
                    """
                    route_id,route_short_name,route_long_name
                    5U,5,ORBASSANO - PIAZZA ARBARELLO
                    12U,12,ALLAMANO - BORGO VITTORIA
                    58U,58,BERTOLINI - SOLFERINO
                    """.trimIndent(),
                )
                writeEntry(
                    "trips.txt",
                    """
                    route_id,service_id,trip_id,trip_headsign,direction_id,shape_id
                    5U,SVC1,T5_0,PIAZZA ARBARELLO,0,SH_5_0
                    5U,SVC1,T5_1,ORBASSANO,1,SH_5_1
                    12U,SVC1,T12_0,BORGO VITTORIA,0,SH_12_0
                    12U,SVC1,T12_1,ALLAMANO,1,SH_12_1
                    58U,SVC1,T58_0,SOLFERINO,0,SH_58_0
                    """.trimIndent(),
                )
                writeEntry(
                    "stops.txt",
                    """
                    stop_id,stop_code,stop_name,stop_lat,stop_lon
                    317,317,SANTA RITA,45.0430,7.6400
                    318,318,SANTA RITA OPP,45.0432,7.6401
                    100,100,ORBASSANO CAP,45.0100,7.5500
                    200,200,ARBARELLO CAP,45.0700,7.6750
                    300,300,SOLFERINO CAP,45.0680,7.6800
                    """.trimIndent(),
                )
                writeEntry(
                    "stop_times.txt",
                    """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence
                    T5_0,10:00:00,10:00:00,100,1
                    T5_0,10:15:00,10:15:00,317,2
                    T5_0,10:30:00,10:30:00,200,3
                    T5_1,11:00:00,11:00:00,200,1
                    T5_1,11:15:00,11:15:00,318,2
                    T5_1,11:30:00,11:30:00,100,3
                    T12_0,10:00:00,10:00:00,318,1
                    T12_0,10:20:00,10:20:00,200,2
                    T12_1,10:00:00,10:00:00,200,1
                    T12_1,10:15:00,10:15:00,317,2
                    T58_0,10:00:00,10:00:00,317,1
                    T58_0,10:15:00,10:15:00,300,2
                    """.trimIndent(),
                )
                writeEntry(
                    "shapes.txt",
                    """
                    shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence
                    SH_5_0,45.0100,7.5500,1
                    SH_5_0,45.0430,7.6400,2
                    SH_5_0,45.0700,7.6750,3
                    SH_5_1,45.0700,7.6750,1
                    SH_5_1,45.0432,7.6401,2
                    SH_5_1,45.0100,7.5500,3
                    SH_12_0,45.0432,7.6401,1
                    SH_12_0,45.0700,7.6750,2
                    SH_12_1,45.0700,7.6750,1
                    SH_12_1,45.0430,7.6400,2
                    SH_58_0,45.0430,7.6400,1
                    SH_58_0,45.0680,7.6800,2
                    """.trimIndent(),
                )
            }

            val batch = GttStaticRouteStore.extractPatternsBatchFromZip(
                zipFile = tempZip,
                targetLines = setOf("5", "12", "58"),
                nowMillis = nowMillis,
            )

            assertEquals(setOf("5", "12", "58"), batch.keys)
            assertEquals(2, batch["5"]?.size)
            assertEquals(2, batch["12"]?.size)
            assertEquals(1, batch["58"]?.size)

            for (line in listOf("5", "12", "58")) {
                val single = GttStaticRouteStore.extractPatternsFromZip(tempZip, line, nowMillis)
                assertEquals("Batch output must match single-line extraction for line $line", single, batch[line])
            }

            // Confirm stop #317 resolves to exact distinct directions on each line
            val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0430, 7.6400, 0)
            assertEquals(0, GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stop317, batch["5"].orEmpty()))
            assertEquals(1, GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stop317, batch["12"].orEmpty()))
            assertEquals(0, GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stop317, batch["58"].orEmpty()))
        } finally {
            tempZip.delete()
        }
    }

    /** Real GTT stops and paths (GTFS of 24/12/2026), cut around the pole. */
    @Test
    fun poleAcrossTheStreetNeverGivesTheOppositeDirection() {
        // Line 34, pole 294: served only toward direction 0 by a variant missing from the loaded path
        val pole294 = TransitStop("2132", "294", "FORNACI", 45.02727, 7.59799, directionId = 0)
        val line34 = listOf(
            RoutePattern("34_0", "34 A", 0, listOf(listOf(GeoPoint(45.0400, 7.6200), GeoPoint(45.0420, 7.6250))), emptyList()),
            RoutePattern(
                "34_1",
                "34 B",
                1,
                listOf(
                    listOf(
                        GeoPoint(45.02766, 7.59890),
                        GeoPoint(45.02763, 7.59869),
                        GeoPoint(45.02766, 7.59852),
                        GeoPoint(45.02753, 7.59832),
                        GeoPoint(45.02707, 7.59688),
                    ),
                ),
                listOf(TransitStop("2143", "295", "FORNACI", 45.02725, 7.59721, directionId = 1)),
            ),
        )
        assertNull(GttRealtimeRepository.resolveStopDirectionOnLinePatterns(pole294, line34))
        val pole295 = TransitStop("other", "", "FORNACI", 45.02725, 7.59721, directionId = 0)
        assertEquals(1, GttRealtimeRepository.resolveStopDirectionOnLinePatterns(pole295, line34))
    }

    @Test
    fun gtfsIdOfOneStopIsNotThePublicCodeOfAnother() {
        // Line 54: id 1474 is pole 2330, while pole 1474 is another stop, 3 km away in the other direction
        val pole2330 = TransitStop("1474", "2330", "", 45.07613, 7.73927, directionId = 1)
        val line54 = listOf(
            RoutePattern(
                "54_0", "54 A", 0, emptyList(),
                listOf(TransitStop("534", "1474", "SAN MARTINO N.155", 45.05302, 7.72104, directionId = 0)),
            ),
            RoutePattern("54_1", "54 B", 1, emptyList(), emptyList()),
        )
        assertNull(GttRealtimeRepository.resolveStopDirectionOnLinePatterns(pole2330, line54))
    }

    @Test
    fun liveArrivalAtAVariantStopIsNotDroppedAsOppositeDirection() {
        // Eastbound variant street: the loaded eastbound path runs 150 m south, the westbound one right here
        val stop = TransitStop("9001", "9101", "VARIANTE", 45.04294, 7.6400, directionId = 0)
        val patterns = listOf(
            buildStraightEastPattern("34", 0, "EST", 45.0416, 7.6000, 7.6800),
            buildStraightEastPattern("34", 1, "OVEST", 45.0430, 7.6800, 7.6000),
        )
        val bus = makeBus("2801", "34", "34U", 0, 45.0429, 7.6250, bearing = 90f, speedKmh = 25f, ageSec = 5L)
        val arrival = StopArrival(
            lineCode = "34",
            headsign = "EST",
            arrivalEpochSeconds = nowSec + 200L,
            isRealtime = true,
            vehicleId = "2801",
            sourceLabel = "GTT Palina",
        )
        val result = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(bus),
            routePatterns = emptyList(),
            rawArrivals = listOf(arrival),
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("34" to patterns),
        )
        assertEquals("2801", result.singleOrNull { it.lineCode == "34" }?.vehicleId)
    }
}
