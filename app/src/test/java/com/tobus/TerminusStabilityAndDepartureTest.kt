package com.tobus

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.TerminusHysteresisTracker
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopTimePrediction
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminusStabilityAndDepartureTest {

    // Line 4 Falchera Cap (#3219) -> Southward along Corso Giulio Cesare -> Lepanto (#1105)
    private val falcheraLat = 45.12862
    private val falcheraLon = 7.70785
    private val lepantoLat = 45.01550
    private val lepantoLon = 7.62850

    private fun offsetNorthSouth(baseLat: Double, baseLon: Double, northMeters: Double, eastMeters: Double = 0.0): Pair<Double, Double> {
        val dLat = northMeters / 111_320.0
        val dLon = eastMeters / (111_320.0 * cos(Math.toRadians(baseLat)))
        return (baseLat + dLat) to (baseLon + dLon)
    }

    private fun buildLine4Patterns(): List<RoutePattern> {
        val falcheraStop = TransitStop(
            stopId = "3219",
            stopCode = "3219",
            name = "Falchera Cap",
            lat = falcheraLat,
            lon = falcheraLon,
            directionId = 0,
        )
        val lepantoStop = TransitStop(
            stopId = "1105",
            stopCode = "1105",
            name = "Lepanto",
            lat = lepantoLat,
            lon = lepantoLon,
            directionId = 1,
        )
        // Build straight south polyline from Falchera (0m -> 2200m) + straight north return
        val southboundPoints = (0..22).map { i ->
            val (lat, lon) = offsetNorthSouth(falcheraLat, falcheraLon, northMeters = -i * 100.0)
            GeoPoint(lat, lon)
        }
        val northboundPoints = southboundPoints.reversed()
        val midStop = TransitStop(
            stopId = "3220",
            stopCode = "3220",
            name = "Corso Giulio Cesare",
            lat = southboundPoints[10].lat,
            lon = southboundPoints[10].lon,
            directionId = 0,
        )
        return listOf(
            RoutePattern(
                id = "4_0",
                name = "Strada del Drosso / Lepanto",
                directionId = 0,
                segments = listOf(southboundPoints),
                stops = listOf(falcheraStop, midStop, lepantoStop),
            ),
            RoutePattern(
                id = "4_1",
                name = "Falchera Cap",
                directionId = 1,
                segments = listOf(northboundPoints),
                stops = listOf(lepantoStop, midStop.copy(directionId = 1), falcheraStop.copy(directionId = 1)),
            ),
        )
    }

    private fun makeBus(
        id: String,
        lat: Double,
        lon: Double,
        nowMillis: Long,
        lineCode: String = "4",
        speedKmh: Float? = null,
        bearing: Float? = 180f,
        stationaryAgoSec: Long? = null,
        movedAgoSec: Long? = null,
        gpsAgeSec: Long = 2L,
        directionId: Int? = 0,
        tripId: String? = "T4_OUT",
    ): BusVehicle {
        val nowSec = nowMillis / 1000L
        return BusVehicle(
            entityId = "e_$id",
            vehicleId = id,
            label = id,
            lineCode = lineCode,
            rawRouteId = "${lineCode}U",
            directionId = directionId,
            latitude = lat,
            longitude = lon,
            bearing = bearing,
            speedKmh = speedKmh,
            timestampSeconds = nowSec - gpsAgeSec,
            tripId = tripId,
            stopId = "3219",
            status = VehicleStopStatus.STOPPED_AT,
            stationarySinceMillis = stationaryAgoSec?.let { nowMillis - it * 1000L },
            lastMovedAtMillis = movedAgoSec?.let { nowMillis - it * 1000L },
        )
    }

    @Test
    fun staleSpeedWhilePhysicallyStationaryAtTerminus_doesNotTriggerFalseExit() {
        // Replays real Line 4 #8051 log (10:56:24): dTerm=60m, stat=36s, movAgo=36s, stale onboard speed=15 km/h
        val patterns = buildLine4Patterns()
        val nowMillis = 1_765_099_000_000L
        val (lat60, lon60) = offsetNorthSouth(falcheraLat, falcheraLon, northMeters = -60.0)

        val parkedWithStaleSpeed = makeBus(
            id = "8051",
            lat = lat60,
            lon = lon60,
            nowMillis = nowMillis,
            speedKmh = 15f,
            stationaryAgoSec = 36L,
            movedAgoSec = 36L,
        )
        val stateless = GttFleetAnalyzer.assess(parkedWithStaleSpeed, patterns, nowMillis)
        assertTrue("Physically stationary tram (36s) with stale speedKmh=15 must stay at terminus", stateless.isAtTerminus)

        // The moment physical displacement occurs (stat=null, movedAgo=2s) with speed=15 km/h -> exits immediately!
        val genuinelyMoving = parkedWithStaleSpeed.copy(
            stationarySinceMillis = null,
            lastMovedAtMillis = nowMillis - 2_000L,
        )
        val movingHealth = GttFleetAnalyzer.assess(genuinelyMoving, patterns, nowMillis)
        assertFalse("Actively moving tram at 15 km/h must exit terminus immediately", movingHealth.isAtTerminus)
    }

    @Test
    fun falcheraTurnaroundLoopCrawl_hasZeroSpuriousFlipsAndExitsImmediatelyOnDeparture() {
        // Replays real Line 4 #8003 log: 24m -> 60m -> 63m -> 86m -> 89m -> 93m -> 95m -> 44m -> genuine departure
        val patterns = buildLine4Patterns()
        val tracker = TerminusHysteresisTracker()
        val t0 = 1_765_098_300_000L

        data class CrawlStep(
            val label: String,
            val offsetSouthMeters: Double,
            val offsetEastMeters: Double,
            val elapsedSec: Long,
            val speedKmh: Float?,
            val statSec: Long?,
            val movedAgoSec: Long?,
            val expectedAtTerminus: Boolean,
        )

        val steps = listOf(
            CrawlStep("parked_bay_24m", -24.0, 0.0, 0L, 0f, 40L, 45L, true),
            CrawlStep("creep_60m_moved", -60.0, 4.0, 20L, 2f, null, 2L, true),
            CrawlStep("pause_63m_20s", -63.0, 4.0, 40L, 0f, 20L, 20L, true),
            CrawlStep("creep_86m_moved", -86.0, 8.0, 120L, null, null, 1L, true),
            CrawlStep("pause_89m_20s", -89.0, 8.0, 200L, 0f, 20L, 20L, true),
            CrawlStep("creep_93m_moved", -93.0, 10.0, 220L, 6f, null, 3L, true),
            CrawlStep("pause_95m_20s", -95.0, 10.0, 240L, 0f, 20L, 20L, true),
            CrawlStep("return_bay_44m", -44.0, 2.0, 300L, 4f, null, 4L, true),
            // Genuine pull-out onto Corso Giulio Cesare at 16 km/h at 55m -> immediate EXIT!
            CrawlStep("depart_fast_55m", -55.0, 0.0, 360L, 16f, null, 1L, false),
        )

        for (step in steps) {
            val now = t0 + step.elapsedSec * 1000L
            val (lat, lon) = offsetNorthSouth(falcheraLat, falcheraLon, step.offsetSouthMeters, step.offsetEastMeters)
            val bus = makeBus(
                id = "8003",
                lat = lat,
                lon = lon,
                nowMillis = now,
                speedKmh = step.speedKmh,
                stationaryAgoSec = step.statSec,
                movedAgoSec = step.movedAgoSec,
            )
            val heldIds = tracker.updateFleet(listOf(bus), patterns, now)
            assertEquals(
                "Step ${step.label} expected isAtTerminus=${step.expectedAtTerminus}",
                step.expectedAtTerminus,
                "8003" in heldIds,
            )
        }
    }

    @Test
    fun slowDepartureWithoutSpeedField_exitsImmediatelyPast115mHysteresisBoundary() {
        val patterns = buildLine4Patterns()
        val tracker = TerminusHysteresisTracker()
        val t0 = 1_765_098_300_000L

        // 1. Confirmed parked at bay (15m)
        val (lat15, lon15) = offsetNorthSouth(falcheraLat, falcheraLon, -15.0)
        val parked = makeBus("8040", lat15, lon15, t0, speedKmh = null, stationaryAgoSec = 30L, movedAgoSec = 30L)
        assertTrue("8040" in tracker.updateFleet(listOf(parked), patterns, t0))

        // 2. Slow bay shuffle to 43m with speed=null -> stays held in pause
        val (lat43, lon43) = offsetNorthSouth(falcheraLat, falcheraLon, -43.0)
        val shuffle43 = makeBus("8040", lat43, lon43, t0 + 20_000L, speedKmh = null, stationaryAgoSec = null, movedAgoSec = 2L)
        assertTrue("8040" in tracker.updateFleet(listOf(shuffle43), patterns, t0 + 20_000L))

        // 3. Continues pulling out past 115m (to 122m) with speed=null and recent motion -> EXITS immediately!
        val (lat122, lon122) = offsetNorthSouth(falcheraLat, falcheraLon, -122.0)
        val departed122 = makeBus("8040", lat122, lon122, t0 + 45_000L, speedKmh = null, stationaryAgoSec = null, movedAgoSec = 2L)
        val afterExit = tracker.updateFleet(listOf(departed122), patterns, t0 + 45_000L)
        assertFalse("Bus moving past 115m with speed=null must immediately release terminus hysteresis", "8040" in afterExit)
    }

    @Test
    fun hysteresisSafetyInvariants_staleOppositeTerminusLineSwitchAndExpiry() {
        val patterns = buildLine4Patterns()
        val tracker = TerminusHysteresisTracker()
        val t0 = 1_765_098_300_000L

        val (lat20, lon20) = offsetNorthSouth(falcheraLat, falcheraLon, -20.0)
        val parked = makeBus("8020", lat20, lon20, t0, speedKmh = 0f, stationaryAgoSec = 30L, movedAgoSec = 30L)
        assertTrue("8020" in tracker.updateFleet(listOf(parked), patterns, t0))

        // 1. Opposite terminus (Lepanto, >10km away) at 80m slow arrival must NOT inherit Falchera hysteresis!
        val (lep80Lat, lep80Lon) = offsetNorthSouth(lepantoLat, lepantoLon, 80.0)
        val arrivedLepanto = makeBus("8020", lep80Lat, lep80Lon, t0 + 30_000L, speedKmh = 6f, stationaryAgoSec = null, movedAgoSec = 3L)
        assertFalse(tracker.isHeldAtTerminus(arrivedLepanto, t0 + 30_000L))

        // 2. Different lineCode must NOT inherit hysteresis!
        val switchedLine = parked.copy(lineCode = "51")
        assertFalse(tracker.isHeldAtTerminus(switchedLine, t0 + 10_000L))

        // 3. Stale GPS (>= 360s) must immediately break terminus pause and expose stale state!
        val staleAtBay = makeBus("8020", lat20, lon20, t0 + 10_000L, speedKmh = 0f, gpsAgeSec = 400L, stationaryAgoSec = 400L, movedAgoSec = 400L)
        val staleHealth = tracker.updateAndAssess(staleAtBay, GttFleetAnalyzer.assessSpatial(staleAtBay, patterns), t0 + 10_000L)
        assertTrue(staleHealth.isStaleGps)
        assertFalse("Stale GPS must never stay masked by terminus hysteresis", staleHealth.isAtTerminus)

        // 4. Re-park and verify 5-minute expiry clears stale hysteresis automatically
        assertTrue("8020" in tracker.updateFleet(listOf(parked), patterns, t0 + 20_000L))
        assertTrue(tracker.isHeldAtTerminus(parked, t0 + 20_000L + 60_000L))
        assertFalse(tracker.isHeldAtTerminus(parked, t0 + 20_000L + TerminusHysteresisTracker.TERMINUS_HYSTERESIS_EXPIRY_MS + 1_000L))

        // 5. Empty routePatterns returns emptySet without throwing
        assertTrue(tracker.updateFleet(listOf(parked), emptyList(), t0 + 25_000L).isEmpty())
    }

    @Test
    fun hasOtherBusRecentlyDepartedFromTerminus_respectsHighFrequencyLine4Window() {
        val patterns = buildLine4Patterns()
        val departingStop = patterns.first().stops.first()
        val nowMillis = 1_765_099_000_000L

        val waitingTram = makeBus("8003", falcheraLat, falcheraLon, nowMillis, speedKmh = 0f, stationaryAgoSec = 60L, movedAgoSec = 60L)

        // 1. Previous Line 4 run 1350m down-route (~4.5 min ago) must NOT suppress overdue grace!
        val (lat1350, lon1350) = offsetNorthSouth(falcheraLat, falcheraLon, -1350.0)
        val previousRunFar = makeBus("8008", lat1350, lon1350, nowMillis, speedKmh = 28f, bearing = 180f, directionId = 0, movedAgoSec = 1L)
        assertFalse(
            "Previous Line 4 run 1350m away must NOT suppress overdue grace for current slot",
            GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
                bus = waitingTram,
                departingStop = departingStop,
                fleetVehicles = listOf(waitingTram, previousRunFar),
                routePatterns = patterns,
                nowMillis = nowMillis,
            ),
        )

        // 2. Just-departed tram 560m down-route (~1.5 min ago) MUST still suppress overdue grace!
        val (lat560, lon560) = offsetNorthSouth(falcheraLat, falcheraLon, -560.0)
        val justDeparted = makeBus("8011", lat560, lon560, nowMillis, speedKmh = 24f, bearing = 180f, directionId = 0, movedAgoSec = 1L)
        assertTrue(
            "Tram 560m outbound must still be recognized as recently departed",
            GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
                bus = waitingTram,
                departingStop = departingStop,
                fleetVehicles = listOf(waitingTram, justDeparted),
                routePatterns = patterns,
                nowMillis = nowMillis,
            ),
        )
    }

    @Test
    fun resolveRealtimeTerminusDeparture_ignoresInboundFinalArrivalAtSharedTerminusStop() {
        val nowMillis = 1_765_099_000_000L
        val nowSec = nowMillis / 1000L
        val tram = makeBus(
            id = "8003",
            lat = falcheraLat,
            lon = falcheraLon,
            nowMillis = nowMillis,
            speedKmh = 0f,
            stationaryAgoSec = 45L,
            movedAgoSec = 45L,
            tripId = "TRIP_INBOUND_END",
        )

        // 1. Multi-stop arriving trip ENDING at shared terminus #3219 -> must NOT be reported as live departure!
        val arrivingTripUpdate = TripDelayInfo(
            tripId = "TRIP_INBOUND_END",
            vehicleId = "8003",
            routeId = "4U",
            delaySeconds = 120,
            nextStopId = "3219",
            timestampSeconds = nowSec,
            stopPredictions = listOf(
                StopTimePrediction("3220", nowSec - 180L, nowSec - 170L, 120),
                StopTimePrediction("3219", nowSec - 60L, nowSec - 60L, 120),
            ),
        )
        assertNull(
            "Final stop of an arriving TripUpdate must never be reported as next live departure",
            GttRealtimeRepository.resolveRealtimeTerminusDeparture(
                bus = tram,
                departingStopId = "3219",
                tripUpdates = listOf(arrivingTripUpdate),
                nowMillis = nowMillis,
            ),
        )

        // 2. Single-stop arrival-only prediction (departureEpochSeconds == null) -> must also be ignored!
        val arrivalOnlySingle = TripDelayInfo(
            tripId = "TRIP_INBOUND_END",
            vehicleId = "8003",
            routeId = "4U",
            delaySeconds = 60,
            nextStopId = "3219",
            timestampSeconds = nowSec,
            stopPredictions = listOf(
                StopTimePrediction("3219", nowSec - 30L, departureEpochSeconds = null, delaySeconds = 60),
            ),
        )
        assertNull(
            "Single-stop arrival-only prediction without departure time must be ignored",
            GttRealtimeRepository.resolveRealtimeTerminusDeparture(
                bus = tram,
                departingStopId = "3219",
                tripUpdates = listOf(arrivalOnlySingle),
                nowMillis = nowMillis,
            ),
        )

        // 3. Genuine outbound trip STARTING at #3219 -> MUST resolve cleanly!
        val outboundTripUpdate = TripDelayInfo(
            tripId = "TRIP_OUTBOUND_NEXT",
            vehicleId = "8003",
            routeId = "4U",
            delaySeconds = 0,
            nextStopId = "3219",
            timestampSeconds = nowSec,
            stopPredictions = listOf(
                StopTimePrediction("3219", nowSec + 240L, nowSec + 240L, 0),
                StopTimePrediction("3220", nowSec + 420L, nowSec + 420L, 0),
            ),
        )
        val resolved = GttRealtimeRepository.resolveRealtimeTerminusDeparture(
            bus = tram.copy(tripId = "TRIP_OUTBOUND_NEXT"),
            departingStopId = "3219",
            tripUpdates = listOf(arrivingTripUpdate, outboundTripUpdate),
            nowMillis = nowMillis,
        )
        assertNotNull(resolved)
        assertEquals(nowSec + 240L, resolved!!.departureEpochSeconds)
        assertTrue(resolved.isRealtime)
        assertTrue(resolved.isExactVehicleTrip)
    }
}
