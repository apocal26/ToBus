package com.tobus

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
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

class StopArrivalsCalendarAndDedupTest {

    @Test
    fun staticGtfsScheduleStrictlyFiltersByCalendarAndExceptionsForSunday() {
        // Sunday 2026-11-22 at 09:04 Europe/Rome
        val rome = TimeZone.getTimeZone("Europe/Rome")
        val nowMillis = Calendar.getInstance(rome).apply {
            set(2026, Calendar.NOVEMBER, 22, 9, 4, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val zipFile = File.createTempFile("gtt_calendar_test_", ".zip")
        try {
            ZipOutputStream(zipFile.outputStream()).use { zos ->
                fun putEntry(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }

                putEntry(
                    "calendar.txt",
                    """
                    service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                    WEEKDAY,1,1,1,1,1,0,0,20260101,20261231
                    SAT,0,0,0,0,0,1,0,20260101,20261231
                    SUN,0,0,0,0,0,0,1,20260101,20261231
                    SUN_CANCELLED,0,0,0,0,0,0,1,20260101,20261231
                    """.trimIndent(),
                )
                putEntry(
                    "calendar_dates.txt",
                    """
                    service_id,date,exception_type
                    SUN_CANCELLED,20261122,2
                    EXTRA_EVENT,20261122,1
                    """.trimIndent(),
                )
                putEntry(
                    "routes.txt",
                    """
                    route_id,route_short_name,route_long_name
                    12U,12,Linea 12
                    """.trimIndent(),
                )
                putEntry(
                    "trips.txt",
                    """
                    route_id,service_id,trip_id,trip_headsign,direction_id
                    12U,WEEKDAY,T_WD_1,Porta Nuova,1
                    12U,WEEKDAY,T_WD_2,Porta Nuova,1
                    12U,SAT,T_SAT_1,Porta Nuova,1
                    12U,SUN,T_SUN_1,Porta Nuova,1
                    12U,SUN,T_SUN_DROPOFF,Porta Nuova,1
                    12U,SUN_CANCELLED,T_CANC_1,Porta Nuova,1
                    12U,EXTRA_EVENT,T_EVT_1,Porta Nuova,1
                    """.trimIndent(),
                )
                putEntry(
                    "stop_times.txt",
                    """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    T_WD_1,09:08:00,09:08:00,317,10,0
                    T_WD_2,09:14:00,09:14:00,317,10,0
                    T_SAT_1,09:18:00,09:18:00,317,10,0
                    T_SUN_1,09:28:00,09:28:00,317,10,0
                    T_SUN_DROPOFF,09:32:00,09:32:00,317,20,1
                    T_CANC_1,09:22:00,09:22:00,317,10,0
                    T_EVT_1,09:42:00,09:42:00,317,10,0
                    """.trimIndent(),
                )
            }

            val arrivals = GttStaticRouteStore.extractScheduledArrivalsFromZip(
                zipFile = zipFile,
                stopId = "317",
                preferredLine = "12",
                nowMillis = nowMillis,
            )

            val tripIds = arrivals.map { it.tripId }
            assertEquals(listOf("T_SUN_1", "T_EVT_1"), tripIds)
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun deduplicateArrivalsCollapsesDelayedRealtimeAndScheduledSameTrip() {
        val baseEpoch = 1_795_334_400L

        val scheduledMato = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = baseEpoch + 600L, // 09:10 scheduled
            isRealtime = false,
            tripId = "gtt:TRIP_1234",
            sourceLabel = "Orario MATO",
        )
        val delayedRt = StopArrival(
            lineCode = "12",
            headsign = "Linea 12",
            arrivalEpochSeconds = baseEpoch + 840L, // 09:14 realtime (+4 min delay!)
            isRealtime = true,
            delaySeconds = 240,
            vehicleId = "9037",
            tripId = "TRIP_1234",
            sourceLabel = "GTT RT",
        )
        val nextScheduled = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = baseEpoch + 1_800L, // 09:30 distinct later trip
            isRealtime = false,
            tripId = "gtt:TRIP_5678",
            sourceLabel = "Orario MATO",
        )

        val deduped = GttRealtimeRepository.deduplicateArrivals(
            listOf(scheduledMato, delayedRt, nextScheduled),
        )
        assertEquals(2, deduped.size)
        val merged = deduped.first()
        assertTrue(merged.isRealtime)
        assertEquals("9037", merged.vehicleId)
        assertEquals("Porta Nuova", merged.headsign)
        assertEquals(baseEpoch + 840L, merged.arrivalEpochSeconds)
        assertEquals("gtt:TRIP_5678", deduped[1].tripId)
    }

    @Test
    fun deduplicateArrivalsCollapsesSameVehicleWithinFifteenMinutes() {
        val baseEpoch = 1_795_334_400L

        val rtEntry = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = baseEpoch + 120L,
            isRealtime = true,
            vehicleId = "9037",
            sourceLabel = "MATO Live",
        )
        val gpsEstimateSameVehicle = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = baseEpoch + 360L,
            isRealtime = true,
            vehicleId = "9037",
            sourceLabel = "GPS Live",
        )

        val deduped = GttRealtimeRepository.deduplicateArrivals(listOf(rtEntry, gpsEstimateSameVehicle))
        assertEquals(1, deduped.size)
        assertEquals("MATO Live", deduped.first().sourceLabel)
    }

    private fun buildNorthSouthCorridorPatterns(): Pair<TransitStop, List<RoutePattern>> {
        // Straight north-bound corridor in central Turin (Corso Orbassano area, away from depots)
        // ~110.5m per 0.001 deg latitude
        val targetStop = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.0500,
            lon = 7.6500,
            directionId = 1,
            sequence = 5,
        )
        val northboundStops = listOf(
            TransitStop("315", "315", "Mirafiori", 45.0420, 7.6500, directionId = 1, sequence = 1),
            TransitStop("316", "316", "Cosenza", 45.0460, 7.6500, directionId = 1, sequence = 3),
            targetStop,
            TransitStop("318", "318", "Porta Nuova", 45.0600, 7.6500, directionId = 1, sequence = 9),
        )
        val northboundPoly = listOf(
            GeoPoint(45.0400, 7.6500),
            GeoPoint(45.0450, 7.6500),
            GeoPoint(45.0500, 7.6500),
            GeoPoint(45.0550, 7.6500),
            GeoPoint(45.0600, 7.6500),
        )
        val southboundPoly = northboundPoly.reversed()
        val patterns = listOf(
            RoutePattern(
                id = "12_dir1",
                name = "Linea 12 -> Porta Nuova",
                directionId = 1,
                segments = listOf(northboundPoly),
                stops = northboundStops,
            ),
            RoutePattern(
                id = "12_dir0",
                name = "Linea 12 -> Allamano",
                directionId = 0,
                segments = listOf(southboundPoly),
                stops = emptyList(),
            ),
        )
        return targetStop to patterns
    }

    @Test
    fun estimateBusApproachToStopDistinguishesUpstreamPassedAndOppositeDirection() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L
        val (stop, patterns) = buildNorthSouthCorridorPatterns()

        // ~165m south of stop (heading north 0°)
        val busUpstream = BusVehicle(
            entityId = "e1",
            vehicleId = "9037",
            label = "9037",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = null,
            latitude = 45.0485,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 20f,
            directionId = 1,
            timestampSeconds = nowSec - 8L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val upApproach = GttFleetAnalyzer.estimateBusApproachToStop(busUpstream, stop, patterns, nowMillis)
        assertNotNull(upApproach)
        assertFalse(upApproach!!.alreadyPassed)
        assertTrue(upApproach.remainingMeters in 130.0..200.0)
        assertTrue("Expected <= 60s ETA for bus 165m away, got ${upApproach.estimatedEtaSeconds}s", upApproach.estimatedEtaSeconds <= 60L)

        // ~220m north of stop (already passed!)
        val busPassed = busUpstream.copy(
            entityId = "e2",
            vehicleId = "9040",
            label = "9040",
            latitude = 45.0520,
        )
        val passedApproach = GttFleetAnalyzer.estimateBusApproachToStop(busPassed, stop, patterns, nowMillis)
        assertNotNull(passedApproach)
        assertTrue(passedApproach!!.alreadyPassed)

        // Heading south (180°) in opposite direction
        val busOpposite = busUpstream.copy(
            entityId = "e3",
            vehicleId = "9042",
            label = "9042",
            bearing = 180f,
            directionId = 0,
        )
        val oppApproach = GttFleetAnalyzer.estimateBusApproachToStop(busOpposite, stop, patterns, nowMillis)
        assertNull(oppApproach)
    }

    @Test
    fun reconcileLiveVehiclesFixesBrokenLongEtaDropsPassedGhostsInjectsMissedBusAndDowngradesPhantomLive() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L
        val (stop, patterns) = buildNorthSouthCorridorPatterns()

        // Bus #9037 is 165m upstream (right next to stop!), yet feed wrongly reports 28 minutes
        val busRightNextToStop = BusVehicle(
            entityId = "e1",
            vehicleId = "9037",
            label = "9037",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = null,
            latitude = 45.0485,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 20f,
            directionId = 1,
            timestampSeconds = nowSec - 6L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        // Bus #9040 already passed the stop by 220m, yet stale feed still says 2 minutes
        val busAlreadyPassed = busRightNextToStop.copy(
            entityId = "e2",
            vehicleId = "9040",
            label = "9040",
            latitude = 45.0520,
        )
        // Bus #9045 is 660m upstream and completely missed by the feed
        val busMissedByFeed = busRightNextToStop.copy(
            entityId = "e3",
            vehicleId = "9045",
            label = "9045",
            latitude = 45.0440,
        )
        val liveList = listOf(busRightNextToStop, busAlreadyPassed, busMissedByFeed)

        val rawFeed = listOf(
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 28L * 60L, // Broken 28 min prediction!
                isRealtime = true,
                vehicleId = "9037",
                sourceLabel = "MATO Live",
            ),
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 120L, // Stale ghost for already-passed bus
                isRealtime = true,
                vehicleId = "9040",
                sourceLabel = "GTT RT",
            ),
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 12L * 60L, // Phantom unlinked "Live" with no matching bus
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "MATO Live",
            ),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop,
            preferredLine = "12",
            liveVehicles = liveList,
            allLivePool = liveList,
            routePatterns = patterns,
            rawArrivals = rawFeed,
            nowMillis = nowMillis,
        )

        // 1. #9037 must have its bogus 28 min ETA replaced by ~30-60s GPS Live!
        val fixed9037 = reconciled.firstOrNull { it.vehicleId == "9037" }
        assertNotNull(fixed9037)
        assertTrue(fixed9037!!.isRealtime)
        assertEquals("GPS Live", fixed9037.sourceLabel)
        assertTrue("Expected <= 60s ETA for #9037, got ${fixed9037.arrivalEpochSeconds - nowSec}s", (fixed9037.arrivalEpochSeconds - nowSec) <= 60L)

        // 2. #9040 (already passed) must be completely dropped!
        assertNull(reconciled.firstOrNull { it.vehicleId == "9040" })

        // 3. #9045 (missed by feed, 660m upstream) must be injected as GPS Live (~2-3 min)!
        val injected9045 = reconciled.firstOrNull { it.vehicleId == "9045" }
        assertNotNull(injected9045)
        assertTrue(injected9045!!.isRealtime)
        assertEquals("GPS Live", injected9045.sourceLabel)
        val eta9045 = injected9045.arrivalEpochSeconds - nowSec
        assertTrue("Expected 90..240s ETA for #9045, got ${eta9045}s", eta9045 in 90L..240L)

        // 4. Phantom unlinked "Live" 12 min away with NO matching bus must be DROPPED completely!
        val phantom = reconciled.firstOrNull { it.vehicleId == null }
        assertNull("Unlinked phantom Live arrival should be dropped, not kept as Stimato", phantom)
    }

    @Test
    fun parseGttPalinaJsonParsesRealtimeScheduledStarSuffixAndMidnightRollover() {
        // 23:52 Europe/Rome on 2026-11-22
        val rome = TimeZone.getTimeZone("Europe/Rome")
        val nowMillis = Calendar.getInstance(rome).apply {
            set(2026, Calendar.NOVEMBER, 22, 23, 52, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nowSec = nowMillis / 1000L

        val sampleJson = """
            [
              {
                "Linea": "12U",
                "Direzione": "ALLAMANO",
                "PassaggiRT": ["23:56", "00:08"],
                "Passaggi": ["23:56", "00:25"]
              },
              {
                "Linea": "55",
                "DirezioneBreve": "VANCHIGLIA",
                "PassaggiRT": [],
                "Passaggi": ["23:59*", "00:20"]
              }
            ]
        """.trimIndent()

        val parsed = GttRealtimeRepository.parseGttPalinaJson(sampleJson, nowMillis)
        val line12 = parsed.filter { it.lineCode == "12" }.sortedBy { it.arrivalEpochSeconds }
        assertEquals(3, line12.size)
        assertTrue(line12[0].isRealtime)
        assertEquals("GTT Palina", line12[0].sourceLabel)
        assertEquals(4L * 60L, line12[0].arrivalEpochSeconds - nowSec)
        assertTrue(line12[1].isRealtime)
        assertEquals(16L * 60L, line12[1].arrivalEpochSeconds - nowSec)
        assertFalse(line12[2].isRealtime)
        assertEquals(33L * 60L, line12[2].arrivalEpochSeconds - nowSec)

        val line55 = parsed.filter { it.lineCode == "55" }.sortedBy { it.arrivalEpochSeconds }
        assertEquals(2, line55.size)
        assertTrue("Star suffix should be parsed as realtime", line55[0].isRealtime)
        assertEquals("GTT Palina", line55[0].sourceLabel)
        assertFalse(line55[1].isRealtime)
    }

    @Test
    fun reconcileDropsImpossibleScheduledAndOtherLinePhantomsAndAbsorbsDelayedBus() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        // Mid-route stop ~3.3 km north of terminus (terminus floor ~570s = ~9.5 min)
        val stop = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.0500,
            lon = 7.6500,
            directionId = 1,
            sequence = 12,
        )
        val northPoly = listOf(
            GeoPoint(45.0200, 7.6500), // Terminus ~3.3 km south
            GeoPoint(45.0350, 7.6500),
            GeoPoint(45.0500, 7.6500), // Stop
            GeoPoint(45.0700, 7.6500),
        )
        val patterns = listOf(
            RoutePattern("12_1", "Linea 12 -> Porta Nuova", 1, listOf(northPoly), listOf(stop)),
            RoutePattern("12_0", "Linea 12 -> Allamano", 0, listOf(northPoly.reversed()), emptyList()),
        )

        // One real live Line 12 bus ~2.2 km south (~8-9 min away), running 6 min late vs 3-min scheduled slot!
        val delayedBus = BusVehicle(
            entityId = "e1",
            vehicleId = "9037",
            label = "9037",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = null,
            latitude = 45.0300,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 18f,
            directionId = 1,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        // Stationary bus with NO directionId and NO bearing (could be opposite direction!) — must NOT inject GPS Live!
        val ambiguousStationary = BusVehicle(
            entityId = "e2",
            vehicleId = "9099",
            label = "9099",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = null,
            latitude = 45.0480,
            longitude = 7.6500,
            bearing = null,
            speedKmh = 0f,
            directionId = null,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.STOPPED_AT,
        )
        // City-wide live pool (>= 25 buses) including a Line 55 bus 5.5 km away (unreachable in 4 min!)
        // and ZERO buses on Line 99 (not running today!)
        val distantLine55Bus = delayedBus.copy(
            entityId = "e55",
            vehicleId = "5501",
            label = "5501",
            lineCode = "55",
            rawRouteId = "55U",
            latitude = 45.1000, // ~5.5 km north!
            longitude = 7.6500,
            bearing = 180f,
        )
        val cityWidePool = buildList {
            add(delayedBus)
            add(ambiguousStationary)
            add(distantLine55Bus)
            for (i in 1..25) {
                add(
                    delayedBus.copy(
                        entityId = "city_$i",
                        vehicleId = "${3000 + i}",
                        label = "${3000 + i}",
                        lineCode = "4",
                        rawRouteId = "4U",
                        latitude = 45.0700 + i * 0.0005,
                    ),
                )
            }
        }

        val rawFeed = listOf(
            // Scheduled Line 12 in 3 min -> should be ABSORBED by delayedBus (not duplicated!)
            StopArrival("12", "Porta Nuova", nowSec + 3L * 60L, isRealtime = false, sourceLabel = "Orario MATO"),
            // Phantom impossible scheduled Line 12 in 1 min (below terminus floor, no second bus!) -> DROPPED!
            StopArrival("12", "Porta Nuova", nowSec + 60L, isRealtime = false, sourceLabel = "Orario MATO"),
            // Legitimate future scheduled Line 12 in 24 min (can still depart from terminus!) -> KEPT!
            StopArrival("12", "Porta Nuova", nowSec + 24L * 60L, isRealtime = false, sourceLabel = "Orario MATO"),
            // Phantom Line 55 in 4 min (only Line 55 bus is 5.5 km away!) -> DROPPED!
            StopArrival("55", "Vanchiglia", nowSec + 4L * 60L, isRealtime = false, sourceLabel = "Orario MATO"),
            // Phantom Line 99 in 8 min (ZERO Line 99 buses active in Turin!) -> DROPPED!
            StopArrival("99", "Fantasma", nowSec + 8L * 60L, isRealtime = false, sourceLabel = "Orario MATO"),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop,
            preferredLine = "12",
            liveVehicles = listOf(delayedBus, ambiguousStationary),
            allLivePool = cityWidePool,
            routePatterns = patterns,
            rawArrivals = rawFeed,
            nowMillis = nowMillis,
        )

        // Ambiguous stationary bus #9099 must NOT be injected!
        assertNull(reconciled.firstOrNull { it.vehicleId == "9099" })

        // Line 12 must have ONLY 2 entries: the real delayed bus #9037 (absorbed 3-min slot) + the future 24-min scheduled trip!
        val line12 = reconciled.filter { it.lineCode == "12" }.sortedBy { it.arrivalEpochSeconds }
        assertEquals("Expected only live #9037 + 24-min future trip, got $line12", 2, line12.size)
        assertEquals("9037", line12[0].vehicleId)
        assertTrue(line12[0].isRealtime)
        assertEquals(24L * 60L, line12[1].arrivalEpochSeconds - nowSec)
        assertFalse(line12[1].isRealtime)

        // Phantom Line 55 (bus 5.5 km away) and Line 99 (0 buses in Turin) must BOTH be dropped!
        assertTrue(reconciled.none { it.lineCode == "55" })
        assertTrue(reconciled.none { it.lineCode == "99" })
    }

    @Test
    fun resolveStopDirectionOnLinePatternsHandlesInvertedDirectionIdsAndAmbiguousStreets() {
        // Physical stop #317 is directionId = 1 on Line 12,
        // but the SAME physical pole is directionId = 0 on Line 55!
        val stopOnLine12 = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.0500,
            lon = 7.6500,
            directionId = 1,
            sequence = 5,
        )
        val northPoly = listOf(
            GeoPoint(45.0250, 7.6500),
            GeoPoint(45.0500, 7.6500),
            GeoPoint(45.0750, 7.6500),
        )
        val line55Patterns = listOf(
            RoutePattern(
                id = "55_dir0",
                name = "Linea 55 -> Vanchiglia",
                directionId = 0, // Inverted numeric directionId vs Line 12!
                segments = listOf(northPoly),
                stops = listOf(stopOnLine12.copy(directionId = 0)),
            ),
            RoutePattern(
                id = "55_dir1",
                name = "Linea 55 -> Gerbido",
                directionId = 1,
                segments = listOf(northPoly.reversed()),
                stops = listOf(
                    TransitStop("318", "318", "Santa Rita Opp", 45.0505, 7.6506, directionId = 1, sequence = 5),
                ),
            ),
        )

        assertEquals(0, GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stopOnLine12, line55Patterns))

        // On an ambiguous two-way street where neither pattern lists the stop and both overlap at the exact same coords -> null
        val ambiguousPatterns = listOf(
            RoutePattern("99_0", "Dir 0", 0, listOf(northPoly), emptyList()),
            RoutePattern("99_1", "Dir 1", 1, listOf(northPoly.reversed()), emptyList()),
        )
        assertNull(GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stopOnLine12, ambiguousPatterns))
    }

    @Test
    fun crossLineOtherLine55FocusAndReconcileNeverPicksNearestOppositeDirectionBus() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        // User is currently tracking Line 12 and taps stop #317 (directionId = 1 on Line 12)
        val stopOnLine12 = TransitStop(
            stopId = "317",
            stopCode = "317",
            name = "Santa Rita",
            lat = 45.0500,
            lon = 7.6500,
            directionId = 1,
            sequence = 5,
        )
        val line12NorthPoly = listOf(
            GeoPoint(45.0300, 7.6500),
            GeoPoint(45.0500, 7.6500),
            GeoPoint(45.0700, 7.6500),
        )
        val line12Patterns = listOf(
            RoutePattern("12_1", "Linea 12 -> Porta Nuova", 1, listOf(line12NorthPoly), listOf(stopOnLine12)),
            RoutePattern("12_0", "Linea 12 -> Allamano", 0, listOf(line12NorthPoly.reversed()), emptyList()),
        )

        // Line 55 serves the EXACT same stop #317 going NORTH, but its GTFS directionId is 0 (opposite number!)
        val line55Patterns = listOf(
            RoutePattern(
                id = "55_0",
                name = "Linea 55 -> Vanchiglia",
                directionId = 0,
                segments = listOf(line12NorthPoly),
                stops = listOf(stopOnLine12.copy(directionId = 0)),
            ),
            RoutePattern(
                id = "55_1",
                name = "Linea 55 -> Gerbido",
                directionId = 1,
                segments = listOf(line12NorthPoly.reversed()),
                stops = listOf(
                    TransitStop("318", "318", "Santa Rita Opp", 45.0506, 7.6506, directionId = 1, sequence = 5),
                ),
            ),
        )

        // Bus #5501 (Line 55): ONLY ~120m away from stop #317, BUT travelling SOUTH (OPPOSITE directionId = 1)!
        val bus55OppositeNearby = BusVehicle(
            entityId = "e5501",
            vehicleId = "5501",
            label = "5501",
            lineCode = "55",
            rawRouteId = "55U",
            tripId = null,
            latitude = 45.0511,
            longitude = 7.6500,
            bearing = 180f, // Heading South (opposite!)
            speedKmh = 20f,
            directionId = 1, // Line 55's opposite direction!
            timestampSeconds = nowSec - 4L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        // Bus #5502 (Line 55): ~2.0 km upstream heading NORTH (CORRECT directionId = 0, ~7-8 min away)
        val bus55CorrectUpstream = BusVehicle(
            entityId = "e5502",
            vehicleId = "5502",
            label = "5502",
            lineCode = "55",
            rawRouteId = "55U",
            tripId = null,
            latitude = 45.0320,
            longitude = 7.6500,
            bearing = 0f, // Heading North (toward stop!)
            speedKmh = 18f,
            directionId = 0, // Line 55's true direction at stop #317!
            timestampSeconds = nowSec - 4L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )

        val allLivePool = listOf(bus55OppositeNearby, bus55CorrectUpstream)

        // 1. Reconcile stop arrivals with otherLinePatterns["55"] -> links the 8-min arrival to #5502, NEVER #5501
        val rawFeed = listOf(
            StopArrival(
                lineCode = "55",
                headsign = "Vanchiglia",
                arrivalEpochSeconds = nowSec + 8L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
        )
        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stopOnLine12,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = allLivePool,
            routePatterns = line12Patterns,
            rawArrivals = rawFeed,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to line55Patterns),
        )
        val line55Arrivals = reconciled.filter { it.lineCode == "55" }
        assertEquals(1, line55Arrivals.size)
        assertEquals("5502", line55Arrivals.first().vehicleId)

        // 2. Tapping the 8-min arrival focuses #5502 (NEVER the closer opposite-direction #5501!)
        val focusedFor8Min = GttRealtimeRepository.findExactBusForArrival(
            arrival = rawFeed.first(),
            stop = stopOnLine12,
            allLivePool = allLivePool,
            targetLinePatterns = line55Patterns,
            nowMillis = nowMillis,
        )
        assertNotNull(focusedFor8Min)
        assertEquals("5502", focusedFor8Min!!.vehicleId)

        // 3. Tapping an unlinked 2-min arrival where ONLY opposite-direction #5501 is nearby MUST return null (NEVER #5501 or #5502!)
        val unlinked2Min = StopArrival(
            lineCode = "55",
            headsign = "Vanchiglia",
            arrivalEpochSeconds = nowSec + 2L * 60L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )
        val focusedFor2Min = GttRealtimeRepository.findExactBusForArrival(
            arrival = unlinked2Min,
            stop = stopOnLine12,
            allLivePool = allLivePool,
            targetLinePatterns = line55Patterns,
            claimedVehicleIds = setOf("5502"),
            nowMillis = nowMillis,
        )
        assertNull("Must NEVER jump to nearby opposite-direction bus #5501!", focusedFor2Min)
    }

    @Test
    fun stopSearchIndexDisambiguatesHomonymousStopsByLineAndPalinaCode() {
        val zipFile = File.createTempFile("gtt_stop_search_test_", ".zip")
        try {
            ZipOutputStream(zipFile.outputStream()).use { zos ->
                fun putEntry(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                putEntry(
                    "routes.txt",
                    """
                    route_id,route_short_name
                    12U,12
                    55U,55
                    4U,4
                    15U,15
                    """.trimIndent(),
                )
                putEntry(
                    "trips.txt",
                    """
                    route_id,service_id,trip_id,trip_headsign,direction_id,shape_id
                    12U,ALL,T12_0,ALLAMANO,0,S12_0
                    55U,ALL,T55_0,VANCHIGLIA,0,S55_0
                    4U,ALL,T4_0,FALCHERA,0,S4_0
                    15U,ALL,T15_0,SASSI,0,S15_0
                    """.trimIndent(),
                )
                putEntry(
                    "stop_times.txt",
                    """
                    trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                    T12_0,09:00:00,09:00:00,39,1,0
                    T55_0,09:00:00,09:00:00,39,1,0
                    T4_0,09:00:00,09:00:00,40,1,0
                    T15_0,09:00:00,09:00:00,40,1,0
                    """.trimIndent(),
                )
                putEntry(
                    "stops.txt",
                    """
                    stop_id,stop_code,stop_name,stop_lat,stop_lon
                    39,39,PORTA NUOVA,45.0628,7.6788
                    40,40,PORTA NUOVA,45.0632,7.6795
                    """.trimIndent(),
                )
            }

            val index = GttStaticRouteStore.extractStopSearchIndexFromZip(zipFile)
            assertEquals(2, index.size)

            val pole39 = index.first { it.stopCode == "39" }
            assertEquals(listOf("12", "55"), pole39.lines)
            assertTrue(pole39.headsigns.any { it.contains("Allamano", ignoreCase = true) })

            val pole40 = index.first { it.stopCode == "40" }
            assertEquals(listOf("4", "15"), pole40.lines)

            // Multi-token query "porta nuova 12" filters immediately to ONLY pole #39!
            val onlyLine12 = GttStaticRouteStore.searchStops(index, "porta nuova 12", preferredLine = "12")
            assertEquals(1, onlyLine12.size)
            assertEquals("39", onlyLine12.first().stopCode)

            // Searching "#40" puts pole #40 first!
            val byCode = GttStaticRouteStore.searchStops(index, "#40", preferredLine = "12")
            assertEquals(1, byCode.size)
            assertEquals("40", byCode.first().stopCode)
        } finally {
            zipFile.delete()
        }
    }

    @Test
    fun terminusNameAndShortPlaceNamePreserveExactCapolineaInsteadOfGenericCentro() {
        // Line 5: GTFS trip_headsign says generic "CENTRO", while the actual final stop is "SICCARDI CAP"
        val line5Stops = listOf(
            TransitStop("100", "100", "ORBAZZANO CAP", 45.0080, 7.5370, directionId = 0, sequence = 1),
            TransitStop("101", "101", "SANTA RITA", 45.0500, 7.6500, directionId = 0, sequence = 12),
            TransitStop("102", "102", "SICCARDI CAP", 45.0725, 7.6765, directionId = 0, sequence = 25),
        )
        val line5Pattern = RoutePattern(
            id = "5_dir0",
            name = "5 to CENTRO",
            directionId = 0,
            segments = listOf(line5Stops.map { GeoPoint(it.lat, it.lon) }),
            stops = line5Stops,
        )

        // Must resolve exact capolinea "Siccardi Cap", NEVER generic "Centro"!
        assertEquals("Siccardi Cap", line5Pattern.terminusName())
        assertEquals("Siccardi Cap", com.tobus.data.model.transit.shortTurinPlaceName("SICCARDI CAP"))

        // Non-essential boilerplate cleaned, specific street/square ALWAYS preserved:
        assertEquals("Via Siccardi", com.tobus.data.model.transit.shortTurinPlaceName("CENTRO, Via Siccardi"))
        assertEquals("Piazza Arbarello", com.tobus.data.model.transit.shortTurinPlaceName("TORINO, Piazza Arbarello"))
        assertEquals("Mirafiori Nord, Via Allason", com.tobus.data.model.transit.shortTurinPlaceName("MIRAFIORI NORD, Via Allason"))
        assertEquals("Politecnico", com.tobus.data.model.transit.shortTurinPlaceName("Fermata 3284 - POLITECNICO"))
        assertEquals("Porta Nuova", com.tobus.data.model.transit.shortTurinPlaceName("PORTA NUOVA (TO)"))

        // Reconciliation upgrades generic GTT Palina "CENTRO" arrival for Line 5 to "Siccardi Cap"
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L
        val rawFeed = listOf(
            StopArrival(
                lineCode = "5",
                headsign = "CENTRO",
                arrivalEpochSeconds = nowSec + 5L * 60L,
                isRealtime = true,
                sourceLabel = "GTT Palina",
            ),
        )
        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = line5Stops[1],
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = emptyList(),
            routePatterns = emptyList(),
            rawArrivals = rawFeed,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("5" to listOf(line5Pattern)),
        )
        assertEquals(1, reconciled.size)
        assertEquals("Siccardi Cap", reconciled.first().headsign)
    }

    @Test
    fun impossibleNearbyStimatoIsHiddenUnlessSecondPhysicalBusOrTerminusBusExists() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        // Line 55 straight northbound corridor (~5.56 km): origin at 45.0100, stop at 45.0400 (~3.34 km -> floor ~575s)
        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val line55Dir0Stops = listOf(
            TransitStop("550", "550", "GERBIDO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("559", "559", "VANCHIGLIA CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        val line55Dir1Stops = listOf(
            TransitStop("559B", "559B", "VANCHIGLIA CAP", 45.0600, 7.6500, directionId = 1, sequence = 1),
            TransitStop("550B", "550B", "GERBIDO CAP", 45.0100, 7.6500, directionId = 1, sequence = 20),
        )
        val line55Patterns = listOf(
            RoutePattern(
                id = "55_dir0",
                name = "55 to Vanchiglia",
                directionId = 0,
                segments = listOf(line55Dir0Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = line55Dir0Stops,
            ),
            RoutePattern(
                id = "55_dir1",
                name = "55 to Gerbido",
                directionId = 1,
                segments = listOf(line55Dir1Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = line55Dir1Stops,
            ),
        )

        // Only 1 northbound bus (#5501) ~2.0 km upstream (~7 min away), plus 2 buses heading south (opposite direction)
        val bus5501North = BusVehicle(
            entityId = "e5501",
            vehicleId = "5501",
            label = "5501",
            lineCode = "55",
            rawRouteId = "55U",
            tripId = "T55_LIVE",
            latitude = 45.0220,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 18f,
            directionId = 0,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )
        val bus5502Opposite = bus5501North.copy(
            entityId = "e5502",
            vehicleId = "5502",
            label = "5502",
            tripId = null,
            latitude = 45.0480,
            bearing = 180f,
            directionId = 1,
        )
        val bus5503Opposite = bus5502Opposite.copy(
            entityId = "e5503",
            vehicleId = "5503",
            label = "5503",
            latitude = 45.0350,
        )

        val rawArrivals = listOf(
            StopArrival(
                lineCode = "55",
                headsign = "Vanchiglia",
                arrivalEpochSeconds = nowSec + 7L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
            // Impossible Stimato 3 min after Live (above terminusFloorSec ~9.5 min, so old filter kept it!)
            StopArrival(
                lineCode = "55",
                headsign = "Vanchiglia",
                arrivalEpochSeconds = nowSec + 10L * 60L,
                isRealtime = false,
                vehicleId = null,
                sourceLabel = "Orario",
            ),
            // Legitimate future Stimato (+25 min)
            StopArrival(
                lineCode = "55",
                headsign = "Vanchiglia",
                arrivalEpochSeconds = nowSec + 25L * 60L,
                isRealtime = false,
                vehicleId = null,
                sourceLabel = "Orario",
            ),
        )

        // Case A: Only 1 physical bus on direction 0 -> +10m Stimato MUST be hidden, +7m Live linked & +25m Stimato kept!
        val caseA = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(bus5501North, bus5502Opposite, bus5503Opposite),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to line55Patterns),
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(2, caseA.size)
        assertEquals("5501", caseA[0].vehicleId)
        assertTrue(caseA[0].isRealtime)
        assertFalse(caseA[1].isRealtime)
        assertEquals(nowSec + 25L * 60L, caseA[1].arrivalEpochSeconds)

        // Case B: A 2nd real bus (#5504) parked at origin terminus (Gerbido Cap) -> +10m Stimato MUST be preserved!
        val bus5504AtOrigin = bus5501North.copy(
            entityId = "e5504",
            vehicleId = "5504",
            label = "5504",
            tripId = null,
            latitude = 45.0102,
            longitude = 7.6500,
            bearing = 180f, // Still facing south from incoming run, waiting at origin terminus
            speedKmh = 0f,
            directionId = 1, // Waiting at origin terminus before switching trip/direction
        )
        val caseB = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(bus5501North, bus5502Opposite, bus5504AtOrigin),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to line55Patterns),
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(3, caseB.size)
        assertEquals(nowSec + 10L * 60L, caseB[1].arrivalEpochSeconds)

        // Case C: Real bunching — 2nd upstream bus (#5505) physically approaching at ~10 min -> absorbs +10m Stimato into Live!
        val bus5505SecondUpstream = bus5501North.copy(
            entityId = "e5505",
            vehicleId = "5505",
            label = "5505",
            tripId = null,
            latitude = 45.0145,
            longitude = 7.6500,
            speedKmh = 18f,
            directionId = 0,
        )
        val caseC = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(bus5501North, bus5505SecondUpstream),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to line55Patterns),
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(3, caseC.size)
        assertEquals(setOf("5501", "5505"), caseC.mapNotNull { it.vehicleId }.toSet())
    }

    @Test
    fun gttPalinaLiveKeepsStandaloneRunsButDropsDuplicatesAndPostPassageGhosts() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val line12Stops = listOf(
            TransitStop("120", "120", "ALLAMANO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("129", "129", "PORTA NUOVA CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        val line12Patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "12 to Porta Nuova",
                directionId = 0,
                segments = listOf(line12Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = line12Stops,
            ),
        )

        // Bus #1201 ~2.0 km upstream (~7 min away) + Bus #1202 just passed 300m downstream
        val bus1201Upstream = BusVehicle(
            entityId = "e1201",
            vehicleId = "1201",
            label = "1201",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T12_1",
            latitude = 45.0220,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 18f,
            directionId = 0,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val bus1202JustPassed = bus1201Upstream.copy(
            entityId = "e1202",
            vehicleId = "1202",
            label = "1202",
            tripId = "T12_0",
            latitude = 45.0428, // ~310m past stop317
        )

        val rawArrivals = listOf(
            // 1. Imminent post-passage ghost (+2 min) when #1202 just passed downstream and no bus is < 6 min away
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 2L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
            // 2. Real tracked arrival (+7 min, linked to #1201)
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 7L * 60L,
                isRealtime = true,
                vehicleId = "1201",
                sourceLabel = "GTT Palina",
            ),
            // 3. Duplicate unlinked GTT Palina Live (+10 min, 3 min after #1201 with NO 2nd physical bus) -> DROP
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 10L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
            // 4. Standalone unlinked GTT Palina Live (+18 min, e.g. real bus with silent GPS transponder) -> KEEP!
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 18L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus1201Upstream, bus1202JustPassed),
            allLivePool = listOf(bus1201Upstream, bus1202JustPassed),
            routePatterns = line12Patterns,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(2, reconciled.size)
        assertEquals("1201", reconciled[0].vehicleId)
        assertEquals(nowSec + 7L * 60L, reconciled[0].arrivalEpochSeconds)
        assertNull(reconciled[1].vehicleId)
        assertEquals("GTT Palina", reconciled[1].sourceLabel)
        assertEquals(nowSec + 18L * 60L, reconciled[1].arrivalEpochSeconds)
    }

    @Test
    fun trafficPausedBusKeepsCrosshairWhileConfirmed4MinMatoPhantomIsExcluded() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val line12Stops = listOf(
            TransitStop("120", "120", "ALLAMANO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("129", "129", "PORTA NUOVA CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        val line12Patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "12 to Porta Nuova",
                directionId = 0,
                segments = listOf(line12Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = line12Stops,
            ),
        )

        // Bus paused 2.5 minutes mid-route at a red light (should STILL link crosshair, NOT synthesize fake GPS arrival)
        val trafficPausedBus = BusVehicle(
            entityId = "e1210",
            vehicleId = "1210",
            label = "1210",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = null,
            latitude = 45.0250,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 0f,
            directionId = 0,
            timestampSeconds = nowSec - 15L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            stationarySinceMillis = nowMillis - 150_000L, // 2.5 min stationary
        )

        // Confirmed 4.5-minute MaTO-only phantom mid-route (MUST be excluded from crosshair linking!)
        val confirmedMatoPhantom = trafficPausedBus.copy(
            entityId = "e1299",
            vehicleId = "1299",
            label = "1299",
            stationarySinceMillis = nowMillis - 270_000L, // 4.5 min stationary
        )

        val incomingPalina = listOf(
            StopArrival(
                lineCode = "12",
                headsign = "Porta Nuova",
                arrivalEpochSeconds = nowSec + 6L * 60L,
                isRealtime = true,
                vehicleId = null,
                sourceLabel = "GTT Palina",
            ),
        )

        // 1. Traffic-paused bus links to the incoming GTT Palina arrival so the GPS crosshair stays usable
        val withTrafficPaused = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(trafficPausedBus),
            allLivePool = listOf(trafficPausedBus),
            routePatterns = line12Patterns,
            rawArrivals = incomingPalina,
            nowMillis = nowMillis,
        )
        assertEquals(1, withTrafficPaused.size)
        assertEquals("1210", withTrafficPaused.first().vehicleId)

        // 2. Traffic-paused bus alone (with NO feed arrival) does NOT synthesize a fake GPS Live arrival
        val noSyntheticFromPaused = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(trafficPausedBus),
            allLivePool = listOf(trafficPausedBus),
            routePatterns = line12Patterns,
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
        )
        assertTrue(noSyntheticFromPaused.isEmpty())

        // 3. Confirmed 4.5-min MaTO phantom is NEVER linked to the incoming arrival
        val withPhantom = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(confirmedMatoPhantom),
            allLivePool = listOf(confirmedMatoPhantom),
            routePatterns = line12Patterns,
            rawArrivals = incomingPalina,
            nowMillis = nowMillis,
        )
        assertEquals(1, withPhantom.size)
        assertNull("Confirmed 4.5-min MaTO phantom must NOT be linked as GPS crosshair!", withPhantom.first().vehicleId)
    }

    @Test
    fun otherLineMatoOnlyVehicleLinksCrosshairAndAbsorbsDelayedStimatoImmediately() {
        val nowMillis = 1_795_334_400_000L
        val nowSec = nowMillis / 1000L

        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val line58Stops = listOf(
            TransitStop("580", "580", "ALLAMANO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("589", "589", "BERTOLA CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        val line58Patterns = listOf(
            RoutePattern(
                id = "58_dir0",
                name = "58 to Bertola",
                directionId = 0,
                segments = listOf(line58Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = line58Stops,
            ),
        )

        // MaTO-only vehicle fetched in parallel for Line 58 (even while viewing Line 12!)
        val bus58MatoOnly = BusVehicle(
            entityId = "mato_58_3312",
            vehicleId = "3312",
            label = "3312",
            lineCode = "58",
            rawRouteId = "58U",
            tripId = "T58_MATO",
            latitude = 45.0220, // ~2.0 km upstream -> ~7 min ETA
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 18f,
            directionId = 0,
            timestampSeconds = nowSec - 4L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )

        // Feed only has a scheduled slot (+5 min) while bus #3312 is running ~2 min late (~7 min)
        val rawArrivals = listOf(
            StopArrival(
                lineCode = "58",
                headsign = "Bertola",
                arrivalEpochSeconds = nowSec + 5L * 60L,
                isRealtime = false,
                vehicleId = null,
                sourceLabel = "Orario",
            ),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(bus58MatoOnly),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("58" to line58Patterns),
        )

        assertEquals(1, reconciled.size)
        assertTrue(reconciled.first().isRealtime)
        assertEquals("3312", reconciled.first().vehicleId)
        assertEquals("Bertola", reconciled.first().headsign)
    }

    @Test
    fun reconcilerDropsOrStripsVehicleHeadingOppositeWithNullDirectionId() {
        val nowMillis = 1_796_026_922_000L
        val nowSec = nowMillis / 1000L

        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val dir0Stops = listOf(
            TransitStop("120", "120", "ALLAMANO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("129", "129", "GIULIO CESARE CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        // Single-direction pattern loaded (so resolveDirectionId returns null or 0 when bus.directionId == null),
        // yet live bearing = 180f strictly opposes northbound dir0 tangent (0°).
        val line12Patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "12 to Giulio Cesare",
                directionId = 0,
                segments = listOf(dir0Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = dir0Stops,
            ),
        )

        val bus9037Opposite = BusVehicle(
            entityId = "e9037",
            vehicleId = "9037",
            label = "9037",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T12_OPP",
            latitude = 45.0350,
            longitude = 7.6500,
            bearing = 180f, // Heading south away from stop317 (north)
            speedKmh = 24f,
            directionId = null,
            timestampSeconds = nowSec - 4L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )

        val rawArrivals = listOf(
            // Short-ETA bad link (5 min): must be DROPPED
            StopArrival(
                lineCode = "12",
                headsign = "Giulio Cesare",
                arrivalEpochSeconds = nowSec + 5L * 60L,
                isRealtime = true,
                vehicleId = "9037",
                sourceLabel = "GTT Palina",
            ),
            // Future slot (> 12 min) erroneously tagged with #9037: must have vehicleId STRIPPED to null
            StopArrival(
                lineCode = "12",
                headsign = "Giulio Cesare",
                arrivalEpochSeconds = nowSec + 18L * 60L,
                isRealtime = true,
                vehicleId = "9037",
                sourceLabel = "GTT Palina",
            ),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus9037Opposite),
            allLivePool = listOf(bus9037Opposite),
            routePatterns = line12Patterns,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
        )

        assertEquals(1, reconciled.size)
        assertEquals(nowSec + 18L * 60L, reconciled.first().arrivalEpochSeconds)
        assertNull("Wrong-direction vehicleId must be stripped on >12m slots", reconciled.first().vehicleId)
        assertFalse(reconciled.first().isRealtime)
    }

    @Test
    fun reconcilerPreservesValidRealtimeArrivalsAcrossSharpTurnsDetoursAndLaggedGps() {
        val nowMillis = 1_796_026_922_000L
        val nowSec = nowMillis / 1000L

        val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)
        val dir0Stops = listOf(
            TransitStop("120", "120", "ALLAMANO CAP", 45.0100, 7.6500, directionId = 0, sequence = 1),
            stop317,
            TransitStop("129", "129", "GIULIO CESARE CAP", 45.0600, 7.6500, directionId = 0, sequence = 20),
        )
        val line12Patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "12 to Giulio Cesare",
                directionId = 0,
                segments = listOf(dir0Stops.map { GeoPoint(it.lat, it.lon) }),
                stops = dir0Stops,
            ),
        )

        // 1. Bus #9011 rounding a 120° urban intersection on dir 0 -> MUST keep realtime arrival & vehicleId!
        val busSharpCorner = BusVehicle(
            entityId = "e9011",
            vehicleId = "9011",
            label = "9011",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T12_1",
            latitude = 45.0250,
            longitude = 7.6500,
            bearing = 120f, // 120° vs northbound 0°
            speedKmh = 16f,
            directionId = 0,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "GTT Ufficiale",
        )
        // 2. Bus #9012 on a 300m temporary roadworks detour (0.0038° lon ≈ 300m east) -> MUST keep realtime arrival!
        val busRoadworksDetour = busSharpCorner.copy(
            entityId = "e9012",
            vehicleId = "9012",
            label = "9012",
            longitude = 7.6538,
            bearing = 5f,
        )
        // 3. Bus #9013 with briefly stale GPS (5 min old) while GTT Palina still reports it live ->
        //    MUST keep realtime arrival on the stop board, detaching only vehicleId = null!
        val busStaleGps = busSharpCorner.copy(
            entityId = "e9013",
            vehicleId = "9013",
            label = "9013",
            bearing = 0f,
            timestampSeconds = nowSec - 300L,
        )

        val rawArrivals = listOf(
            StopArrival("12", "Giulio Cesare", nowSec + 5L * 60L, isRealtime = true, vehicleId = "9011", sourceLabel = "GTT Palina"),
            StopArrival("12", "Giulio Cesare", nowSec + 8L * 60L, isRealtime = true, vehicleId = "9012", sourceLabel = "GTT Palina"),
            StopArrival("12", "Giulio Cesare", nowSec + 11L * 60L, isRealtime = true, vehicleId = "9013", sourceLabel = "GTT Palina"),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busSharpCorner, busRoadworksDetour, busStaleGps),
            allLivePool = listOf(busSharpCorner, busRoadworksDetour, busStaleGps),
            routePatterns = line12Patterns,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals("All 3 valid GTT Palina realtime arrivals must survive noisy GPS/detour", 3, reconciled.size)
        assertTrue(reconciled.all { it.isRealtime })
        assertEquals("9011", reconciled[0].vehicleId)
        assertEquals("9012", reconciled[1].vehicleId)
        assertNull("Stale GPS vehicle pin should be detached without dropping the Palina arrival", reconciled[2].vehicleId)
    }

    @Test
    fun reconcilerCollapsesDuplicateStimatoFiveMinAfterUnlinkedPalinaLiveOnLine12And55() {
        // Reproduces real Beta 5 Santa Rita #317 capture (15:26):
        // - Line 12: 15:27 Live (#9037), 15:41 Live (unlinked #9049 heading to Allamano), 15:46 Stimato (+5m dup!), 16:08 Stimato
        // - Line 55: 15:31 Live (#3416), 15:42 Live (unlinked), 15:47 Stimato (+5m dup!), 15:55 Live
        // In buildNorthSouthCorridorPatterns(): origin=45.0420, stop317=45.0500, northbound=directionId 1.
        val nowMillis = 1_796_048_798_000L
        val nowSec = nowMillis / 1000L

        val (stop317, line12Patterns) = buildNorthSouthCorridorPatterns()
        val line55StopsDir0 = listOf(
            TransitStop("550", "550", "GERBIDO CAP", 45.0200, 7.6500, directionId = 0, sequence = 1),
            stop317.copy(directionId = 0),
            TransitStop("559", "559", "VANCHIGLIA CAP", 45.0700, 7.6500, directionId = 0, sequence = 20),
        )
        val line55Patterns = listOf(
            RoutePattern(
                id = "55_dir0",
                name = "55 to Vanchiglia",
                directionId = 0,
                segments = listOf(line55StopsDir0.map { GeoPoint(it.lat, it.lon) }),
                stops = line55StopsDir0,
            ),
        )

        val bus9037Approaching = BusVehicle(
            entityId = "e9037",
            vehicleId = "9037",
            label = "9037",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T12_9037",
            latitude = 45.0478, // ~245m south of stop317 (45.0500), heading north (~1 min)
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 15f,
            directionId = 1,
            timestampSeconds = nowSec - 2L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )
        val bus9049Southbound = bus9037Approaching.copy(
            entityId = "e9049",
            vehicleId = "9049",
            label = "9049",
            tripId = "T12_9049",
            latitude = 45.0460,
            bearing = 180f,
            directionId = 0,
        )
        val bus3416Line55 = bus9037Approaching.copy(
            entityId = "e3416",
            vehicleId = "3416",
            label = "3416",
            lineCode = "55",
            rawRouteId = "55U",
            tripId = "T55_3416",
            latitude = 45.0400, // ~1.1 km south of stop317 (45.0500), heading north (~4 min)
            bearing = 0f,
            directionId = 0,
        )

        val rawArrivals = listOf(
            // Line 12
            StopArrival("12", "Porta Nuova", nowSec + 1L * 60L, isRealtime = true, vehicleId = "9037", sourceLabel = "GTT Palina"),
            StopArrival("12", "Porta Nuova", nowSec + 14L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
            StopArrival("12", "Porta Nuova", nowSec + 19L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            StopArrival("12", "Porta Nuova", nowSec + 42L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            // Line 55
            StopArrival("55", "Vanchiglia", nowSec + 4L * 60L, isRealtime = true, vehicleId = "3416", sourceLabel = "GTT Palina"),
            StopArrival("55", "Vanchiglia", nowSec + 15L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
            StopArrival("55", "Vanchiglia", nowSec + 20L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            StopArrival("55", "Vanchiglia", nowSec + 29L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus9037Approaching, bus9049Southbound),
            allLivePool = listOf(bus9037Approaching, bus9049Southbound, bus3416Line55),
            routePatterns = line12Patterns,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to line55Patterns),
        )

        val line12Out = reconciled.filter { it.lineCode == "12" }.sortedBy { it.arrivalEpochSeconds }
        assertEquals("Line 12 +19m duplicate Stimato must be collapsed", 3, line12Out.size)
        assertEquals("9037", line12Out[0].vehicleId)
        assertEquals(nowSec + 14L * 60L, line12Out[1].arrivalEpochSeconds)
        assertTrue(line12Out[1].isRealtime)
        assertEquals(nowSec + 42L * 60L, line12Out[2].arrivalEpochSeconds)
        assertFalse(line12Out[2].isRealtime)

        val line55Out = reconciled.filter { it.lineCode == "55" }.sortedBy { it.arrivalEpochSeconds }
        assertEquals("Line 55 +20m duplicate Stimato must be collapsed", 3, line55Out.size)
        assertEquals("3416", line55Out[0].vehicleId)
        assertEquals(nowSec + 15L * 60L, line55Out[1].arrivalEpochSeconds)
        assertEquals(nowSec + 29L * 60L, line55Out[2].arrivalEpochSeconds)
    }

    @Test
    fun reconcilerPreservesRealCloseStimatoOnHighFrequencyDelayedPreviousOrBunchedLines() {
        val nowMillis = 1_796_048_798_000L
        val nowSec = nowMillis / 1000L
        val (stop317, line12Patterns) = buildNorthSouthCorridorPatterns()

        val busUpstream = BusVehicle(
            entityId = "e1",
            vehicleId = "4001",
            label = "4001",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T1",
            latitude = 45.0478, // ~245m south of stop317 (45.0500), northbound directionId = 1
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 18f,
            directionId = 1,
            timestampSeconds = nowSec - 3L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )

        // Case 1: High-frequency 5-min headway line -> +20m Stimato (5m after +15m unlinked Live) MUST BE KEPT!
        val highFreqOut = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busUpstream),
            allLivePool = listOf(busUpstream),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 1L * 60L, isRealtime = true, vehicleId = "4001", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 10L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 15L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 20L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
                StopArrival("12", "Porta Nuova", nowSec + 25L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            ),
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }
        assertTrue(
            "High-frequency 5m line must keep +20m Stimato",
            highFreqOut.any { !it.isRealtime && it.arrivalEpochSeconds == nowSec + 20L * 60L },
        )

        // Case 2: 10-min scheduled line where Bus 2 (+16m Live) is delayed +5m -> real Bus 3 (+21m Stimato) MUST BE KEPT!
        val delayedPrevOut = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busUpstream),
            allLivePool = listOf(busUpstream),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 1L * 60L, isRealtime = true, vehicleId = "4001", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 16L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 21L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
                StopArrival("12", "Porta Nuova", nowSec + 31L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            ),
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }
        assertTrue(
            "10-min line with delayed previous bus must keep real next +21m Stimato",
            delayedPrevOut.any { !it.isRealtime && it.arrivalEpochSeconds == nowSec + 21L * 60L },
        )

        // Case 3: Two real physical buses parked at origin capolinea (Mirafiori 45.0420) -> +19m Stimato MUST BE KEPT!
        val busAtOriginA = busUpstream.copy(
            entityId = "eOrigA",
            vehicleId = "4010",
            label = "4010",
            tripId = null,
            latitude = 45.0421,
            speedKmh = 0f,
            bearing = 180f,
            directionId = 0,
        )
        val busAtOriginB = busAtOriginA.copy(
            entityId = "eOrigB",
            vehicleId = "4011",
            label = "4011",
            latitude = 45.0422,
        )
        val bunchedOriginOut = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busUpstream, busAtOriginA, busAtOriginB),
            allLivePool = listOf(busUpstream, busAtOriginA, busAtOriginB),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 1L * 60L, isRealtime = true, vehicleId = "4001", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 14L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 19L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
                StopArrival("12", "Porta Nuova", nowSec + 42L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            ),
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }
        assertTrue(
            "Double physical bus supply at origin capolinea must preserve +19m Stimato",
            bunchedOriginOut.any { !it.isRealtime && it.arrivalEpochSeconds == nowSec + 19L * 60L },
        )

        // Case 4: Distinct tripIds OR explicitly delayed unlinked Live (+4 min late) -> +19m Stimato MUST BE KEPT!
        val distinctTripOut = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busUpstream),
            allLivePool = listOf(busUpstream),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 1L * 60L, isRealtime = true, vehicleId = "4001", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 14L * 60L, isRealtime = true, delaySeconds = 240, vehicleId = null, tripId = "TRIP_A", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 19L * 60L, isRealtime = false, vehicleId = null, tripId = "TRIP_B", sourceLabel = "Orario GTT"),
            ),
            nowMillis = nowMillis,
        ).sortedBy { it.arrivalEpochSeconds }
        assertTrue(
            "Distinct tripId / late unlinked Live must keep following +19m Stimato",
            distinctTripOut.any { !it.isRealtime && it.arrivalEpochSeconds == nowSec + 19L * 60L },
        )
    }

    @Test
    fun bunchedBackToBackBusesAndHighFrequencyPipelineEndToEndPreservesAllRealVehicles() {
        val nowMillis = 1_796_048_798_000L // 15:26:38 UTC
        val nowSec = nowMillis / 1000L
        val (stop317, line12Patterns) = buildNorthSouthCorridorPatterns()

        // 1. Parse 3 back-to-back bunched star-RT buses ("15:30*", "15:31*", "15:32*") from GTT Palina
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Rome")).apply {
            timeInMillis = nowMillis + 2L * 60_000L
        }
        fun fmtOffsetMin(addMin: Int): String {
            val c = (cal.clone() as java.util.Calendar).apply { add(java.util.Calendar.MINUTE, addMin) }
            return "%02d:%02d*".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
        }
        val palinaJson = """
            [
              {
                "Linea": "12",
                "Direzione": "Porta Nuova",
                "Passaggi": ["${fmtOffsetMin(0)}", "${fmtOffsetMin(1)}", "${fmtOffsetMin(2)}"]
              }
            ]
        """.trimIndent()
        val parsed = com.tobus.data.arrivals.GttStopArrivalsParser.parseGttPalinaJson(palinaJson, nowMillis)
        assertEquals("Parser must keep all 3 bunched back-to-back star-RT passages", 3, parsed.size)

        // 2. Pre-reconcile deduplicateArrivals must preserve all 3 bunched GTT Palina live rows
        val preDedup = GttRealtimeRepository.deduplicateArrivals(parsed)
        assertEquals("Pre-reconcile dedup must not collapse 3 bunched Palina Live buses", 3, preDedup.size)

        // 3. Reconcile against 3 real physical upstream buses 200m / 500m / 850m upstream
        val bus1 = BusVehicle(
            entityId = "e6001",
            vehicleId = "6001",
            label = "6001",
            lineCode = "12",
            rawRouteId = "12U",
            tripId = "T6001",
            latitude = 45.0482,
            longitude = 7.6500,
            bearing = 0f,
            speedKmh = 16f,
            directionId = 1,
            timestampSeconds = nowSec - 2L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
        )
        val bus2 = bus1.copy(
            entityId = "e6002",
            vehicleId = "6002",
            label = "6002",
            tripId = "T6002",
            latitude = 45.0455,
        )
        val bus3 = bus1.copy(
            entityId = "e6003",
            vehicleId = "6003",
            label = "6003",
            tripId = "T6003",
            latitude = 45.0424,
        )

        val reconciled = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus1, bus2, bus3),
            allLivePool = listOf(bus1, bus2, bus3),
            routePatterns = line12Patterns,
            rawArrivals = preDedup,
            nowMillis = nowMillis,
        )

        // 4. Final post-reconcile deduplicateArrivals must STILL keep all 3 distinct GPS-linked buses!
        val finalBoard = GttRealtimeRepository.deduplicateArrivals(reconciled)
        assertEquals("All 3 bunched GPS-linked buses must survive final deduplication", 3, finalBoard.size)
        assertEquals(setOf("6001", "6002", "6003"), finalBoard.mapNotNull { it.vehicleId }.toSet())

        // 5. Even two bumper-to-bumper buses at the EXACT SAME arrival epoch survive deduplication
        val bumperToBumper = GttRealtimeRepository.deduplicateArrivals(
            listOf(
                StopArrival("12", "Porta Nuova", nowSec + 120L, isRealtime = true, vehicleId = "6001", sourceLabel = "GPS Live"),
                StopArrival("12", "Porta Nuova", nowSec + 120L, isRealtime = true, vehicleId = "6002", sourceLabel = "GPS Live"),
            ),
        )
        assertEquals("Two distinct vehicles at the exact same minute must both survive", 2, bumperToBumper.size)

        // 6. 5-min headway: GPS-linked bus (+10m) followed 5m later by unlinked Palina Live (+15m) -> KEEP +15m!
        val fiveMinLive = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus3),
            allLivePool = listOf(bus3),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 10L * 60L, isRealtime = true, vehicleId = "6003", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 15L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
            ),
            nowMillis = nowMillis,
        )
        assertEquals("5-min headway unlinked Palina Live must not be dropped near tracked bus", 2, fiveMinLive.size)

        // 7. Ultra-frequent 5-min schedule in deduplicateArrivals must not collapse next Stimato 3m after a late Live bus
        val ultraFreqSched = GttRealtimeRepository.deduplicateArrivals(
            listOf(
                StopArrival("4", "Falchera", nowSec + 12L * 60L, isRealtime = true, sourceLabel = "GTT Palina"),
                StopArrival("4", "Falchera", nowSec + 15L * 60L, isRealtime = false, sourceLabel = "Orario GTT"),
                StopArrival("4", "Falchera", nowSec + 20L * 60L, isRealtime = false, sourceLabel = "Orario GTT"),
            ),
        )
        assertEquals("Ultra-frequent 5-min schedule must preserve +15m Stimato", 3, ultraFreqSched.size)

        // 8. findExactBusForArrival normalizes claimedVehicleIds with prefix ("GTT:6001") and selects unclaimed #6002
        val exactSecond = GttRealtimeRepository.findExactBusForArrival(
            arrival = StopArrival("12", "Porta Nuova", nowSec + 120L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
            stop = stop317,
            allLivePool = listOf(bus1, bus2),
            targetLinePatterns = line12Patterns,
            claimedVehicleIds = setOf("GTT:6001"),
            nowMillis = nowMillis,
        )
        assertEquals("6002", exactSecond?.vehicleId)

        // 9. High-frequency 5-min line near start of route: GPS-linked Bus 1 (+9m) followed 5m later by
        //    real Bus 2 (+14m Stimato, with +19m Stimato next) while Bus 2 is still approaching terminus -> KEEP +14m!
        val highFreqNearTracked = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(bus3),
            allLivePool = listOf(bus3),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 9L * 60L, isRealtime = true, vehicleId = "6003", sourceLabel = "GTT Palina"),
                StopArrival("12", "Porta Nuova", nowSec + 14L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
                StopArrival("12", "Porta Nuova", nowSec + 19L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT"),
            ),
            nowMillis = nowMillis,
        )
        assertTrue(
            "High-frequency 5m line must keep +14m Stimato 5m after GPS-linked bus",
            highFreqNearTracked.any { !it.isRealtime && it.arrivalEpochSeconds == nowSec + 14L * 60L },
        )

        // 10. Stop right near origin capolinea: even if one bus just passed downstream, a 2nd bus waiting at
        //     origin capolinea makes an imminent +3m Palina Live departure valid (NOT a post-passage ghost)!
        val busJustPassed = bus1.copy(
            entityId = "ePassed",
            vehicleId = "6090",
            label = "6090",
            tripId = "TPASSED",
            latitude = 45.0525, // ~275m past stop317 (45.0500)
        )
        val busWaitingAtOrigin = bus1.copy(
            entityId = "eOrigin",
            vehicleId = "6091",
            label = "6091",
            tripId = null,
            latitude = 45.0421, // right at Mirafiori origin capolinea (45.0420)
            speedKmh = 0f,
            bearing = 180f,
            directionId = 0,
        )
        val nearOriginDeparture = GttRealtimeRepository.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(busJustPassed, busWaitingAtOrigin),
            allLivePool = listOf(busJustPassed, busWaitingAtOrigin),
            routePatterns = line12Patterns,
            rawArrivals = listOf(
                StopArrival("12", "Porta Nuova", nowSec + 180L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina"),
            ),
            nowMillis = nowMillis,
        )
        assertEquals("Imminent +3m Palina Live with bus ready at nearby origin capolinea must survive", 1, nearOriginDeparture.size)
    }

    @Test
    fun dstSpringForwardAndFallBackPreserveExactArrivalEpochsForPalinaAndStaticGtfs() {
        val rome = TimeZone.getTimeZone("Europe/Rome")
        fun romeEpochSeconds(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(rome).apply {
                set(year, month, day, hour, minute, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis / 1000L

        // Last Sunday of March 2026 (DST starts 02:00 -> 03:00, 23h day) and
        // Last Sunday of October 2026 (DST ends 03:00 -> 02:00, 25h day).
        val dstTestCases = listOf(
            Triple(Calendar.MARCH, 29, "20260329"),
            Triple(Calendar.OCTOBER, 25, "20261025"),
        )
        val hours = listOf(10, 18)

        for ((month, day, gtfsDate) in dstTestCases) {
            val zipFile = File.createTempFile("gtt_dst_${gtfsDate}_", ".zip")
            try {
                ZipOutputStream(zipFile.outputStream()).use { zos ->
                    fun putEntry(name: String, content: String) {
                        zos.putNextEntry(ZipEntry(name))
                        zos.write(content.toByteArray(Charsets.UTF_8))
                        zos.closeEntry()
                    }
                    putEntry(
                        "calendar.txt",
                        """
                        service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date
                        SUN,0,0,0,0,0,0,1,20260101,20261231
                        """.trimIndent(),
                    )
                    putEntry(
                        "routes.txt",
                        """
                        route_id,route_short_name,route_long_name
                        12U,12,Linea 12
                        """.trimIndent(),
                    )
                    putEntry(
                        "trips.txt",
                        """
                        route_id,service_id,trip_id,trip_headsign,direction_id
                        12U,SUN,T_MORNING,Porta Nuova,1
                        12U,SUN,T_EVENING,Porta Nuova,1
                        """.trimIndent(),
                    )
                    putEntry(
                        "stop_times.txt",
                        """
                        trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type
                        T_MORNING,10:15:00,10:15:00,317,10,0
                        T_EVENING,18:15:00,18:15:00,317,10,0
                        """.trimIndent(),
                    )
                }

                for (hour in hours) {
                    val nowMillis = romeEpochSeconds(2026, month, day, hour, 0) * 1000L
                    val expectedEpoch = romeEpochSeconds(2026, month, day, hour, 15)
                    val hhStr = "%02d".format(hour)

                    val palinaJson = """
                        [
                          {
                            "Linea": "12",
                            "Direzione": "Porta Nuova",
                            "PassaggiRT": ["$hhStr:15"],
                            "Passaggi": ["$hhStr:30"]
                          }
                        ]
                    """.trimIndent()
                    val palinaArrivals = com.tobus.data.arrivals.GttStopArrivalsParser.parseGttPalinaJson(
                        jsonText = palinaJson,
                        nowMillis = nowMillis,
                    )
                    assertEquals("Palina must return 2 arrivals at $gtfsDate $hhStr:00", 2, palinaArrivals.size)
                    assertEquals(expectedEpoch, palinaArrivals[0].arrivalEpochSeconds)
                    assertEquals(romeEpochSeconds(2026, month, day, hour, 30), palinaArrivals[1].arrivalEpochSeconds)

                    val staticArrivals = GttStaticRouteStore.extractScheduledArrivalsFromZip(
                        zipFile = zipFile,
                        stopId = "317",
                        preferredLine = "12",
                        nowMillis = nowMillis,
                    )
                    assertEquals("GTFS static must return 1 arrival at $gtfsDate $hhStr:00", 1, staticArrivals.size)
                    assertEquals(expectedEpoch, staticArrivals.single().arrivalEpochSeconds)
                }
            } finally {
                zipFile.delete()
            }
        }
    }

    @Test
    fun parseGttPalinaJsonHandlesDstMidnightAndExtendedHoursRollover() {
        val rome = TimeZone.getTimeZone("Europe/Rome")
        fun romeEpochSeconds(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
            Calendar.getInstance(rome).apply {
                set(year, month, day, hour, minute, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis / 1000L

        data class RolloverCase(
            val label: String,
            val nowSec: Long,
            val rawClock: String,
            val expectedSec: Long,
        )

        val cases = listOf(
            // Spring-forward Sunday (2026-03-29, 23h day: 02:00 -> 03:00 CEST)
            RolloverCase(
                label = "Mar 23:50 -> 00:10 next day",
                nowSec = romeEpochSeconds(2026, Calendar.MARCH, 29, 23, 50),
                rawClock = "00:10",
                expectedSec = romeEpochSeconds(2026, Calendar.MARCH, 30, 0, 10),
            ),
            RolloverCase(
                label = "Mar 00:10 -> 24:10 same night",
                nowSec = romeEpochSeconds(2026, Calendar.MARCH, 29, 0, 10),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.MARCH, 29, 0, 10),
            ),
            RolloverCase(
                label = "Mar 23:50 -> 24:10 next day",
                nowSec = romeEpochSeconds(2026, Calendar.MARCH, 29, 23, 50),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.MARCH, 30, 0, 10),
            ),
            RolloverCase(
                label = "Mar 30 00:10 -> 24:10 same night",
                nowSec = romeEpochSeconds(2026, Calendar.MARCH, 30, 0, 10),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.MARCH, 30, 0, 10),
            ),
            // Fall-back Sunday (2026-10-25, 25h day: 03:00 CEST -> 02:00 CET)
            RolloverCase(
                label = "Oct 23:50 -> 00:10 next day",
                nowSec = romeEpochSeconds(2026, Calendar.OCTOBER, 25, 23, 50),
                rawClock = "00:10",
                expectedSec = romeEpochSeconds(2026, Calendar.OCTOBER, 26, 0, 10),
            ),
            RolloverCase(
                label = "Oct 00:10 -> 24:10 same night",
                nowSec = romeEpochSeconds(2026, Calendar.OCTOBER, 25, 0, 10),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.OCTOBER, 25, 0, 10),
            ),
            RolloverCase(
                label = "Oct 23:50 -> 24:10 next day",
                nowSec = romeEpochSeconds(2026, Calendar.OCTOBER, 25, 23, 50),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.OCTOBER, 26, 0, 10),
            ),
            RolloverCase(
                label = "Oct 26 00:10 -> 24:10 same night",
                nowSec = romeEpochSeconds(2026, Calendar.OCTOBER, 26, 0, 10),
                rawClock = "24:10",
                expectedSec = romeEpochSeconds(2026, Calendar.OCTOBER, 26, 0, 10),
            ),
        )

        for (case in cases) {
            val json = """
                [
                  {
                    "Linea": "4",
                    "Direzione": "Falchera",
                    "PassaggiRT": ["${case.rawClock}"]
                  }
                ]
            """.trimIndent()
            val parsed = com.tobus.data.arrivals.GttStopArrivalsParser.parseGttPalinaJson(
                jsonText = json,
                nowMillis = case.nowSec * 1000L,
            )
            assertEquals("Expected 1 arrival for ${case.label}", 1, parsed.size)
            assertEquals("Wrong epoch for ${case.label}", case.expectedSec, parsed.single().arrivalEpochSeconds)
        }
    }
}
