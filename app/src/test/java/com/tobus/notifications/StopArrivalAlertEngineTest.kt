package com.tobus.notifications

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.LiveBusMatchResult
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StopArrivalAlertEngineTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Europe/Rome")

    private fun epochAt(year: Int, monthOneBased: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(tz).apply {
            set(year, monthOneBased - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun sampleRule(
        id: String = "rule_12_poli",
        enabled: Boolean = true,
        daysOfWeek: Set<Int> = setOf(5), // Friday
        defaultWindow: TimeWindow = TimeWindow(12 * 60 + 45, 13 * 60 + 5),
        usePerDayWindows: Boolean = false,
        perDayWindows: Map<Int, TimeWindow> = emptyMap(),
        leadMinutes: Int = 10,
    ) = StopArrivalAlertRule(
        id = id,
        enabled = enabled,
        lineCode = "12",
        stopId = "stop_poli",
        stopCode = "1284",
        stopName = "Politecnico",
        directionId = 0,
        terminusName = "Allamano",
        lat = 45.0620,
        lon = 7.6620,
        daysOfWeek = daysOfWeek,
        defaultWindow = defaultWindow,
        usePerDayWindows = usePerDayWindows,
        perDayWindows = perDayWindows,
        leadMinutes = leadMinutes,
    )

    // Straight west-to-east corridor along lat 45.0620 (~78.5 m per 0.001 lon at Turin latitude)
    private fun corridorPatterns(): List<RoutePattern> {
        val points = (0..30).map { i -> GeoPoint(45.0620, 7.6400 + i * 0.0010) }
        val stops = listOf(
            TransitStop("s1", "1001", "Fermata 1", 45.0620, 7.6450, 0),
            TransitStop("s2", "1002", "Fermata 2", 45.0620, 7.6520, 0),
            TransitStop("s3", "1003", "Fermata 3", 45.0620, 7.6570, 0),
            TransitStop("stop_poli", "1284", "Politecnico", 45.0620, 7.6620, 0),
            TransitStop("s5", "1005", "Fermata 5", 45.0620, 7.6680, 0),
        )
        return listOf(
            RoutePattern(
                id = "12_dir0",
                name = "Allamano",
                directionId = 0,
                segments = listOf(points),
                stops = stops,
            ),
        )
    }

    private fun liveBus(
        id: String,
        lon: Double,
        nowMillis: Long,
        directionId: Int = 0,
        bearing: Float = 90f,
        speedKmh: Float = 22f,
        lat: Double = 45.0620,
        stationarySinceMillis: Long? = null,
    ) = BusVehicle(
        entityId = "ent_$id",
        vehicleId = id,
        label = id,
        rawRouteId = "12U",
        lineCode = "12",
        tripId = "trip_$id",
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        timestampSeconds = (nowMillis / 1000L) - 8L,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        stationarySinceMillis = stationarySinceMillis,
    )

    @Test
    fun findActiveWindowMatchesExactWeekdayAndRange() {
        // 2026-11-27 is a Friday (ISO day 5)
        val rule = sampleRule(daysOfWeek = setOf(5))
        val inside = epochAt(2026, 11, 27, 12, 50)
        val before = epochAt(2026, 11, 27, 12, 44)
        val atEnd = epochAt(2026, 11, 27, 13, 5)
        val thursday = epochAt(2026, 11, 26, 12, 50)

        val active = ArrivalScheduleCalculator.findActiveWindow(rule, inside, tz)
        assertNotNull(active)
        assertEquals(5, active!!.isoDay)
        assertEquals("rule_12_poli|2026-11-27|0765", active.windowKey)

        assertNull(ArrivalScheduleCalculator.findActiveWindow(rule, before, tz))
        assertNull(ArrivalScheduleCalculator.findActiveWindow(rule, atEnd, tz))
        assertNull(ArrivalScheduleCalculator.findActiveWindow(rule, thursday, tz))
    }

    @Test
    fun perDayWindowsScheduleDistinctTimesAndSkipCompletedTodayWindow() {
        // Monday 08:10-08:30, Wednesday 14:00-14:25
        val rule = sampleRule(
            daysOfWeek = setOf(1, 3),
            defaultWindow = TimeWindow(8 * 60 + 10, 8 * 60 + 30),
            usePerDayWindows = true,
            perDayWindows = mapOf(
                1 to TimeWindow(8 * 60 + 10, 8 * 60 + 30),
                3 to TimeWindow(14 * 60, 14 * 60 + 25),
            ),
        )

        // Monday 2026-11-23 at 08:15 (inside Monday window)
        val monMorning = epochAt(2026, 11, 23, 8, 15)
        val activeMon = ArrivalScheduleCalculator.findActiveWindow(rule, monMorning, tz)
        assertNotNull(activeMon)
        assertEquals(1, activeMon!!.isoDay)

        // Without completion, next trigger is immediate (now)
        val nextImmediate = ArrivalScheduleCalculator.findNextWindowStart(
            rules = listOf(rule),
            nowMillis = monMorning,
            completedWindowKeys = emptySet(),
            timeZone = tz,
        )
        assertNotNull(nextImmediate)
        assertEquals(monMorning, nextImmediate!!.startEpochMillis)
        assertEquals(1, nextImmediate.isoDay)

        // Once Monday's window is marked completed (bus arrived or user stopped), scheduler jumps to Wednesday 14:00
        val nextAfterDone = ArrivalScheduleCalculator.findNextWindowStart(
            rules = listOf(rule),
            nowMillis = monMorning,
            completedWindowKeys = setOf(activeMon.windowKey),
            timeZone = tz,
        )
        assertNotNull(nextAfterDone)
        assertEquals(3, nextAfterDone!!.isoDay)
        assertEquals(epochAt(2026, 11, 25, 14, 0), nextAfterDone.startEpochMillis)
        assertEquals(TimeWindow(14 * 60, 14 * 60 + 25), nextAfterDone.window)
    }

    @Test
    fun nextWindowWrapsCleanlyToNextWeekWhenTodayAlreadyPassed() {
        // Friday 2026-11-27 at 13:10 (5 min after 12:45-13:05 window)
        val rule = sampleRule(daysOfWeek = setOf(5))
        val afterFridayWindow = epochAt(2026, 11, 27, 13, 10)
        val next = ArrivalScheduleCalculator.findNextWindowStart(
            rules = listOf(rule),
            nowMillis = afterFridayWindow,
            timeZone = tz,
        )
        assertNotNull(next)
        assertEquals(5, next!!.isoDay)
        assertEquals(epochAt(2026, 12, 4, 12, 45), next.startEpochMillis)
    }

    @Test
    fun monotonicProgressAdvancesSmoothlyAndIgnoresSmallGpsJitter() {
        val initial = 2000.0
        val p0 = ArrivalScheduleCalculator.computeMonotonicProgressPermille(initial, 2000.0, 0)
        assertEquals(35, p0) // Minimum visible floor so tracker icon isn't clipped at 0

        val p1 = ArrivalScheduleCalculator.computeMonotonicProgressPermille(initial, 1000.0, p0)
        assertEquals(500, p1)

        // Small backward GPS jitter (1000m -> 1080m) must NEVER move progress backward
        val pJitter = ArrivalScheduleCalculator.computeMonotonicProgressPermille(initial, 1080.0, p1)
        assertEquals(500, pJitter)

        val pNear = ArrivalScheduleCalculator.computeMonotonicProgressPermille(initial, 100.0, pJitter)
        assertEquals(950, pNear)

        // Short initial distance (< 500m) uses MIN_REFERENCE_DISTANCE_METERS cleanly
        val pShort = ArrivalScheduleCalculator.computeMonotonicProgressPermille(250.0, 250.0, 0)
        assertEquals(500, pShort)
    }

    @Test
    fun selectsNearestApproachingLiveBusAndRejectsOppositeOrOutOfRange() {
        val now = epochAt(2026, 11, 27, 12, 50)
        val rule = sampleRule(leadMinutes = 10)
        val patterns = corridorPatterns()

        // ~1.4 km before stop (lon 7.6440 -> ~1410 m -> ~4-5 min ETA)
        val farApproaching = liveBus("9001", lon = 7.6440, nowMillis = now, directionId = 0, bearing = 90f)
        // ~785 m before stop (lon 7.6520 -> ~785 m -> ~2-3 min ETA) -> should win!
        val closerApproaching = liveBus("9002", lon = 7.6520, nowMillis = now, directionId = 0, bearing = 90f)
        // Opposite direction heading west near stop -> must be rejected
        val oppositeDir = liveBus("9003", lon = 7.6600, nowMillis = now, directionId = 1, bearing = 270f)
        // Already passed stop (east of 7.6620) -> must be rejected
        val alreadyPassed = liveBus("9004", lon = 7.6650, nowMillis = now, directionId = 0, bearing = 90f)

        val result = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(farApproaching, closerApproaching, oppositeDir, alreadyPassed),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
        )

        assertTrue("Expected Approaching match, got $result", result is LiveBusMatchResult.Approaching)
        val match = result as LiveBusMatchResult.Approaching
        assertEquals("9002", match.approach.bus.vehicleId)
        assertFalse(match.isArrivingNow)
        assertTrue(match.approach.remainingMeters in 600.0..950.0)
    }

    @Test
    fun lockedBusDetectsArrivingNowAndPassedTransitions() {
        val now = epochAt(2026, 11, 27, 12, 52)
        val rule = sampleRule(leadMinutes = 10)
        val patterns = corridorPatterns()

        // Bus paused briefly at red light ~55 m before stop (lon 7.6613) -> still tracked & flagged arrivingNow
        val arrivingBus = liveBus(
            id = "9002",
            lon = 7.6613,
            nowMillis = now,
            speedKmh = 0f,
            stationarySinceMillis = now - 20_000L,
        )
        val arrivingRes = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(arrivingBus),
            routePatterns = patterns,
            lockedVehicleId = "9002",
            nowMillis = now,
        )
        assertTrue(arrivingRes is LiveBusMatchResult.Approaching)
        assertTrue((arrivingRes as LiveBusMatchResult.Approaching).isArrivingNow)

        // Same locked bus has now passed the stop (lon 7.6635 -> ~118 m past stop) -> ArrivedOrPassed
        val passedBus = liveBus(id = "9002", lon = 7.6635, nowMillis = now + 45_000L)
        val passedRes = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(passedBus),
            routePatterns = patterns,
            lockedVehicleId = "9002",
            nowMillis = now + 45_000L,
        )
        assertTrue(passedRes is LiveBusMatchResult.ArrivedOrPassed)
        assertEquals("9002", (passedRes as LiveBusMatchResult.ArrivedOrPassed).vehicleLabel)
    }

    @Test
    fun calibratedGpsEtaIsSmoothAndDoesNotOverestimateShortApproaches() {
        // ~420 m with 1 intermediate stop at ~22 km/h should be ~1-1.5 min, never 4 min
        val etaShort = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = 420.0,
            intermediateStops = 1,
            speedKmh = 22f,
        )
        assertTrue("Expected realistic ~65-110s ETA, got ${etaShort}s", etaShort in 65L..110L)

        // Momentary high speed burst (45 km/h) vs slow traffic (12 km/h) is damped so ETA stays stable
        val etaFast = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = 800.0,
            intermediateStops = 2,
            speedKmh = 45f,
        )
        val etaSlow = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = 800.0,
            intermediateStops = 2,
            speedKmh = 12f,
        )
        assertTrue("Expected damped fast ETA in 105..145s, got ${etaFast}s", etaFast in 105L..145L)
        assertTrue("Expected damped slow ETA in 155..210s, got ${etaSlow}s", etaSlow in 155L..210L)

        // Within 115 m arrival threshold -> immediate 20s arriving now
        val etaAtStop = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = 105.0,
            intermediateStops = 0,
            speedKmh = 18f,
        )
        assertEquals(20L, etaAtStop)
    }

    @Test
    fun antiRegressionGuardRejectsStaleAndBackwardCrossFeedJumps() {
        val now = epochAt(2026, 11, 27, 16, 9)
        val nowSec = now / 1000L
        val existing = com.tobus.data.model.arrivalalerts.ActiveLiveTrackState(
            ruleId = "r1",
            windowInstanceKey = "r1|2026-11-27|0765",
            lockedVehicleId = "9065",
            vehicleLabel = "9065",
            initialRemainingMeters = 1819.0,
            maxProgressPermille = 790,
            hasAlertedOnce = true,
            lastSeenAtMillis = now - 8_000L,
            lastRemainingMeters = 377.0,
            lastEtaSeconds = 65L,
            lastIntermediateStops = 0,
            isManualTest = false,
            windowEndEpochMillis = now + 600_000L,
            lastBusTimestampSeconds = nowSec - 14L,
        )

        // 1. Fresh forward sample (280m, ts = nowSec - 6s) -> accepted
        assertTrue(
            ArrivalScheduleCalculator.shouldAcceptLockedSample(
                existing = existing,
                newBusTimestampSeconds = nowSec - 6L,
                newRemainingMeters = 280.0,
                nowMillis = now,
            ),
        )

        // 2. Stale BusOne sample (gpsAge=53s, ts = nowSec - 53s < prevTs - 14s) -> rejected
        assertFalse(
            ArrivalScheduleCalculator.shouldAcceptLockedSample(
                existing = existing,
                newBusTimestampSeconds = nowSec - 53L,
                newRemainingMeters = 516.0,
                nowMillis = now,
            ),
        )

        // 3. Lagged cross-feed sample with newer header ts (nowSec - 13s) yet 46m backward (423m vs 377m) -> rejected
        assertFalse(
            ArrivalScheduleCalculator.shouldAcceptLockedSample(
                existing = existing,
                newBusTimestampSeconds = nowSec - 13L,
                newRemainingMeters = 423.0,
                nowMillis = now,
            ),
        )

        // 4. After >= 45s without fresh GPS, allow resync even if distance increased slightly
        assertTrue(
            ArrivalScheduleCalculator.shouldAcceptLockedSample(
                existing = existing,
                newBusTimestampSeconds = nowSec - 5L,
                newRemainingMeters = 423.0,
                nowMillis = now + 46_000L,
            ),
        )
    }

    @Test
    fun lockedBusStaysTrackedAcrossSharpCornerAndNullBearingOnBidirectionalCorridor() {
        val now = epochAt(2026, 11, 29, 20, 51)
        val rule = sampleRule(leadMinutes = 12)
        val dir0 = corridorPatterns().first()
        val dir1Points = dir0.points.reversed()
        val dir1Stops = dir0.stops.reversed().map { it.copy(stopId = "${it.stopId}_opp", directionId = 1) }
        val bidirectionalPatterns = listOf(
            dir0,
            RoutePattern(
                id = "12_dir1",
                name = "Allamano Ritorno",
                directionId = 1,
                segments = listOf(dir1Points),
                stops = dir1Stops,
            ),
        )

        // Bus #9070 rounding a sharp 120° urban intersection (~210° vs 90° eastbound tangent) ->
        // already-locked session must NOT drop into LIVE MISS!
        val turningLockedBus = BusVehicle(
            entityId = "ent_9070",
            vehicleId = "9070",
            label = "9070",
            rawRouteId = "12",
            lineCode = "12",
            tripId = "trip_9070",
            directionId = 0,
            latitude = 45.0620,
            longitude = 7.6480,
            bearing = 210f,
            speedKmh = 14f,
            timestampSeconds = (now / 1000L) - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale"),
        )
        val turningResult = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(turningLockedBus),
            routePatterns = bidirectionalPatterns,
            lockedVehicleId = "9070",
            nowMillis = now,
        )
        assertTrue("Expected Approaching during sharp turn, got $turningResult", turningResult is LiveBusMatchResult.Approaching)

        // Same locked bus stops at traffic light with null bearing and null directionId ->
        // locked continuity keeps it tracked, whereas unlocked initial discovery refuses to guess.
        val stoppedNullHeading = turningLockedBus.copy(
            bearing = null,
            directionId = null,
            speedKmh = 0f,
            timestampSeconds = (now / 1000L) - 3L,
        )
        val lockedNullResult = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(stoppedNullHeading),
            routePatterns = bidirectionalPatterns,
            lockedVehicleId = "9070",
            nowMillis = now,
        )
        assertTrue("Expected locked Approaching with null bearing, got $lockedNullResult", lockedNullResult is LiveBusMatchResult.Approaching)

        val unlockedNullResult = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(stoppedNullHeading),
            routePatterns = bidirectionalPatterns,
            lockedVehicleId = null,
            nowMillis = now,
        )
        assertTrue("Unlocked discovery should still avoid ambiguous null-dir/null-bearing bus", unlockedNullResult is LiveBusMatchResult.NoLiveBusFound)
    }

    @Test
    fun mergeDoesNotBackfillStaleDirectionOrBearingFromDivergingRetainedMqtt() {
        val nowMillis = epochAt(2026, 11, 29, 20, 51)
        val nowSec = nowMillis / 1000L

        val officialGtt = BusVehicle(
            entityId = "ent_9070",
            vehicleId = "9070",
            label = "9070",
            rawRouteId = "12",
            lineCode = "12",
            tripId = "trip_new",
            directionId = null,
            latitude = 45.0635,
            longitude = 7.6745,
            bearing = null,
            speedKmh = 18f,
            timestampSeconds = nowSec - 10L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale"),
        )
        // Stale MQTT RETAINED candidate ~210m away carrying opposite direction and heading
        val staleRetained = BusVehicle(
            entityId = "mato_9070_12",
            vehicleId = "9070",
            label = "9070",
            rawRouteId = "12",
            lineCode = "12",
            tripId = "trip_old_retained",
            directionId = 1,
            latitude = 45.0635,
            longitude = 7.6771,
            bearing = 270f,
            speedKmh = 0f,
            timestampSeconds = nowSec,
            stopId = "old_stop",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            isMqttRetained = true,
            hasExplicitTimestamp = false,
            fetchedAtMillis = nowMillis,
        )

        val merged = com.tobus.data.realtime.merge.GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(officialGtt),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "12",
            matoRetainedCandidates = listOf(staleRetained),
        )
        assertEquals(1, merged.size)
        val result = merged.first()
        assertEquals("GTT Ufficiale", result.sourceName)
        assertNull("Official bus must NOT inherit stale retained directionId", result.directionId)
        assertNull("Official bus must NOT inherit stale retained bearing", result.bearing)
        assertNull("Official bus must NOT inherit stale retained stopId", result.stopId)
    }

    @Test
    fun notifierArrivedMarkerIsClearedOnCancellationAndConsumedOnce() {
        val rule = sampleRule()
        StopArrivalLiveNotifier.markRuleCancelled(rule.id)
        assertFalse(StopArrivalLiveNotifier.hasRecentArrivedNotification(rule.id))
        assertNull(StopArrivalLiveNotifier.consumeArrivedEntry(rule.id))
    }

    @Test
    fun candidateDiscoveryWaitsWhileBusIsParkedAtOriginCapolineaThenLocksOnDeparture() {
        val now = epochAt(2026, 11, 29, 20, 51)
        val rule = sampleRule(leadMinutes = 12)
        val patterns = corridorPatterns() // starts at lon 7.6400 (~1727m before stop at lon 7.6620)

        // 1. Bus sitting stationary at origin capolinea bay (lon 7.6402 -> ~16m from start)
        val parkedAtCapolinea = liveBus(
            id = "9070",
            lon = 7.6402,
            nowMillis = now,
            directionId = 0,
            bearing = 90f,
            speedKmh = 0f,
            stationarySinceMillis = now - 300_000L,
        )
        val parkedMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(parkedAtCapolinea),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
        )
        assertTrue("Must NOT start Live countdown while bus is parked at origin capolinea", parkedMatch is LiveBusMatchResult.NoLiveBusFound)

        // 2. Cold-start observation still inside capolinea loop moving slowly/pivoting (speed 6 km/h, 70m from start) -> still waits
        val maneuveringInBay = liveBus(
            id = "9070",
            lon = 7.6409,
            nowMillis = now + 15_000L,
            directionId = 0,
            bearing = 185f,
            speedKmh = 6f,
            stationarySinceMillis = null,
        )
        val bayMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(maneuveringInBay),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now + 15_000L,
        )
        assertTrue("Must wait while bus maneuvers inside capolinea bay", bayMatch is LiveBusMatchResult.NoLiveBusFound)

        // 3. Bus actively pulls out outbound down corridor (lon 7.6413 -> ~102m, 22 km/h, aligned east 90°) -> locks immediately!
        val departingOutbound = liveBus(
            id = "9070",
            lon = 7.6413,
            nowMillis = now + 30_000L,
            directionId = 0,
            bearing = 90f,
            speedKmh = 22f,
            stationarySinceMillis = null,
        )
        val departMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(departingOutbound),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now + 30_000L,
        )
        assertTrue("Expected Approaching once bus actively departs capolinea, got $departMatch", departMatch is LiveBusMatchResult.Approaching)
    }

    @Test
    fun preDepartureCapolineaActivatesWithinLeadTimeForStopNearTerminusAndRejectsGhosts() {
        val now = epochAt(2026, 11, 29, 20, 45)
        val nowSec = now / 1000L
        val patterns = corridorPatterns() // origin at lon 7.6400; stop s1 is at 7.6450 (~392m, ~1.5 min from capolinea)
        val nearCapolineaRule = sampleRule(leadMinutes = 15).copy(
            stopId = "s1",
            stopCode = "1001",
            stopName = "Fermata 1",
            lat = 45.0620,
            lon = 7.6450,
        )
        val parkedAtCapolinea = liveBus(
            id = "9070",
            lon = 7.6402,
            nowMillis = now,
            directionId = 0,
            bearing = 90f,
            speedKmh = 0f,
            stationarySinceMillis = now - 420_000L,
        )
        val palinaNextRun = StopArrival(
            lineCode = "12",
            headsign = "Allamano",
            arrivalEpochSeconds = nowSec + 13L * 60L,
            isRealtime = false,
            vehicleId = "9070",
            sourceLabel = "GTT Palina",
        )

        // 1. Live GPS selector waits (bus hasn't departed capolinea yet)
        assertTrue(
            ArrivalScheduleCalculator.selectBestApproachingLiveBus(
                rule = nearCapolineaRule,
                liveVehicles = listOf(parkedAtCapolinea),
                routePatterns = patterns,
                lockedVehicleId = null,
                nowMillis = now,
            ) is LiveBusMatchResult.NoLiveBusFound,
        )

        // 2. Pre-departure capolinea selector accepts the Palina dispatch inside 15m lead window
        val selected = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = nearCapolineaRule,
            arrivals = listOf(palinaNextRun),
            liveVehicles = listOf(parkedAtCapolinea),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertNotNull("Expected pre-departure Palina trip to activate near capolinea", selected)
        assertEquals(palinaNextRun.arrivalEpochSeconds, selected!!.arrivalEpochSeconds)

        // 3. Progress stays bounded strictly below 12% while waiting at capolinea
        val progStart = ArrivalScheduleCalculator.computePreDepartureProgressPermille(0, 13L * 60L, 15)
        val progSoon = ArrivalScheduleCalculator.computePreDepartureProgressPermille(progStart, 90L, 15)
        assertTrue(progStart in 35..ArrivalScheduleCalculator.PRE_DEPARTURE_MAX_PROGRESS_PERMILLE)
        assertTrue(progSoon in progStart..ArrivalScheduleCalculator.PRE_DEPARTURE_MAX_PROGRESS_PERMILLE)

        // 4. Rejects uncorroborated offline/static MATO schedule when other city lines run yet line 12 has 0 buses
        val otherLineActiveBus = liveBus("3301", lon = 7.6500, nowMillis = now).copy(
            lineCode = "55",
            rawRouteId = "55U",
        )
        val staticMatoGhost = StopArrival(
            lineCode = "12",
            headsign = "Allamano",
            arrivalEpochSeconds = nowSec + 10L * 60L,
            isRealtime = false,
            vehicleId = null,
            sourceLabel = "Orario MATO",
        )
        val ghostRejected = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = nearCapolineaRule,
            arrivals = listOf(staticMatoGhost),
            liveVehicles = listOf(otherLineActiveBus),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertNull("Uncorroborated schedule must not fire when line has 0 active buses", ghostRejected)

        // 5. The same with no vehicle visible in the whole city: the timetable alone never starts an alert
        fun pickWithoutPositions(arrival: StopArrival) = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = nearCapolineaRule,
            arrivals = listOf(arrival),
            liveVehicles = emptyList(),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertNull(pickWithoutPositions(staticMatoGhost))
        assertNull(pickWithoutPositions(staticMatoGhost.copy(sourceLabel = "Orario GTT")))
        // A live prediction of the stop board still does
        assertNotNull(pickWithoutPositions(staticMatoGhost.copy(isRealtime = true, sourceLabel = "GTT Palina")))
    }

    @Test
    fun parkedBusAtCapolineaSurvivesUpToFifteenMinutesStaleGpsLayover() {
        val now = epochAt(2026, 11, 29, 21, 0)
        val nowSec = now / 1000L
        val patterns = corridorPatterns()

        val layover13Min = liveBus(
            id = "9070",
            lon = 7.6450,
            nowMillis = now,
            directionId = 0,
            speedKmh = 0f,
            stationarySinceMillis = now - 13L * 60_000L,
        ).copy(
            timestampSeconds = nowSec - 13L * 60L,
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale"),
        )
        val dead16Min = layover13Min.copy(
            timestampSeconds = nowSec - 16L * 60L,
            stationarySinceMillis = now - 16L * 60_000L,
        )

        val spatial13 = GttFleetAnalyzer.assessSpatial(layover13Min, patterns)
        val verdict13 = GttFleetAnalyzer.explainDeadGhostWithSpatial(
            bus = layover13Min,
            spatial = spatial13,
            hasKnownRoutePatterns = true,
            nowMillis = now,
            healthyOfficialGtfsOnline = true,
        )
        assertNull("13m corroborated capolinea layover should remain visible, got $verdict13", verdict13)

        val spatial16 = GttFleetAnalyzer.assessSpatial(dead16Min, patterns)
        val verdict16 = GttFleetAnalyzer.explainDeadGhostWithSpatial(
            bus = dead16Min,
            spatial = spatial16,
            hasKnownRoutePatterns = true,
            nowMillis = now,
            healthyOfficialGtfsOnline = true,
        )
        assertNotNull("16m stale capolinea bus should be filtered cleanly", verdict16)
        assertTrue(verdict16!!.startsWith("terminus_stale_gps_15m"))
    }

    @Test
    fun allBusesModeExcludesAlreadyNotifiedVehiclesAndSelectsNextBusInWindow() {
        val now = epochAt(2026, 11, 27, 12, 50)
        val rule = sampleRule(leadMinutes = 12).copy(notifyAllBusesInWindow = true)
        val patterns = corridorPatterns()

        // First bus (#9001) closer to stop (~628m) and second bus (#9002) following behind (~1256m)
        val firstBus = liveBus("9001", lon = 7.6540, nowMillis = now, directionId = 0, bearing = 90f)
        val secondBus = liveBus("9002", lon = 7.6460, nowMillis = now, directionId = 0, bearing = 90f)

        // Initially, without exclusions, #9001 is selected
        val initialMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(firstBus, secondBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            excludedVehicleIds = emptySet(),
        )
        assertTrue(initialMatch is LiveBusMatchResult.Approaching)
        assertEquals("9001", (initialMatch as LiveBusMatchResult.Approaching).approach.bus.vehicleId)

        // Once #9001 completes arrival in notifyAllBusesInWindow mode, it is added to excludedVehicleIds
        // and the engine immediately picks up #9002 in the same time window
        val nextMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(firstBus, secondBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            excludedVehicleIds = setOf("9001"),
        )
        assertTrue(nextMatch is LiveBusMatchResult.Approaching)
        assertEquals("9002", (nextMatch as LiveBusMatchResult.Approaching).approach.bus.vehicleId)

        // Once both #9001 and #9002 have been notified, no duplicate trigger happens for them
        val afterBothMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = rule,
            liveVehicles = listOf(firstBus, secondBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            excludedVehicleIds = setOf("9001", "9002"),
        )
        assertTrue(afterBothMatch is LiveBusMatchResult.NoLiveBusFound)
    }

    @Test
    fun preDepartureSelectorSkipsExcludedEpochsInAllBusesWindowMode() {
        val now = epochAt(2026, 11, 29, 20, 45)
        val nowSec = now / 1000L
        val patterns = corridorPatterns()
        val nearCapolineaRule = sampleRule(leadMinutes = 15).copy(
            stopId = "s1",
            stopCode = "1001",
            stopName = "Fermata 1",
            lat = 45.0620,
            lon = 7.6450,
            notifyAllBusesInWindow = true,
        )
        val parkedAtCapolinea = liveBus(
            id = "9070",
            lon = 7.6402,
            nowMillis = now,
            directionId = 0,
            bearing = 90f,
            speedKmh = 0f,
            stationarySinceMillis = now - 300_000L,
        )
        val firstEpoch = nowSec + 6L * 60L
        val secondEpoch = nowSec + 14L * 60L
        val run1 = StopArrival("12", "Allamano", firstEpoch, isRealtime = false, vehicleId = "9070", sourceLabel = "GTT Palina")
        val run2 = StopArrival("12", "Allamano", secondEpoch, isRealtime = false, vehicleId = "9071", sourceLabel = "GTT Palina")

        val nextRun = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = nearCapolineaRule,
            arrivals = listOf(run1, run2),
            liveVehicles = listOf(parkedAtCapolinea),
            routePatterns = patterns,
            nowMillis = now,
            excludedVehicleIds = setOf("9070"),
            excludedScheduledEpochs = setOf(firstEpoch),
        )
        assertNotNull(nextRun)
        assertEquals(secondEpoch, nextRun!!.arrivalEpochSeconds)
    }

    @Test
    fun metroSearchQueryDetectionIdentifiesMetroQueriesAccurately() {
        assertTrue(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("metro"))
        assertTrue(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("METRO"))
        assertTrue(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("metropolitana"))
        assertTrue(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("M1"))
        assertTrue(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("m1u"))
        assertFalse(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("12"))
        assertFalse(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("55"))
        assertFalse(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery("M2"))
        assertFalse(com.tobus.ui.arrivalalerts.isMetroLineSearchQuery(""))
    }

    @Test
    fun preDepartureRejectsOppositeDirectionAndAnchorJumpAndDistantFalseStart() {
        val now = epochAt(2026, 11, 30, 9, 15)
        val nowSec = now / 1000L

        // 4.0 km west-to-east corridor (~51 points, 0.001 lon ≈ 78.5m each); Santa Rita at ~3.7 km (lon 7.6870)
        val dir0Points = (0..50).map { i -> GeoPoint(45.0620, 7.6400 + i * 0.0010) }
        val dir1Points = dir0Points.reversed()
        val distantStopRule = sampleRule(leadMinutes = 15).copy(
            stopId = "317",
            stopCode = "317",
            stopName = "Fermata 317 - SANTA RITA",
            directionId = 0,
            terminusName = "Giulio Cesare Cap",
            lat = 45.0620,
            lon = 7.6870,
        )
        val patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "Giulio Cesare Cap",
                directionId = 0,
                segments = listOf(dir0Points),
                stops = listOf(
                    TransitStop("allamano_0", "1200", "ALLAMANO CAP", 45.0620, 7.6400, 0),
                    TransitStop("317", "317", "SANTA RITA", 45.0620, 7.6870, 0),
                ),
            ),
            RoutePattern(
                id = "12_dir1",
                name = "Allason Cap",
                directionId = 1,
                segments = listOf(dir1Points),
                stops = listOf(
                    TransitStop("317b", "318", "SANTA RITA OPP", 45.0620, 7.6870, 1),
                    TransitStop("allason_1", "1299", "ALLASON CAP", 45.0620, 7.6400, 1),
                ),
            ),
        )

        val capolineaRun = StopArrival(
            lineCode = "12",
            headsign = "Giulio Cesare Cap",
            arrivalEpochSeconds = nowSec + 839L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )

        // 1. Stop is ~3.7 km from origin capolinea with NO bus sitting at origin -> MUST NOT start "Al capolinea"!
        val emptyCapolineaSelected = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = distantStopRule,
            arrivals = listOf(capolineaRun),
            liveVehicles = emptyList(),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertNull(
            "3.7 km stop with zero buses at origin capolinea must not trigger pre-departure Al capolinea",
            emptyCapolineaSelected,
        )

        // 2. Bus #9037 is mid-route heading WEST (270°) away from Santa Rita with missing directionId (approach == null),
        //    while bus #9070 is parked at origin capolinea waiting to depart.
        val opposite9037 = BusVehicle(
            entityId = "ent_9037",
            vehicleId = "9037",
            label = "9037",
            rawRouteId = "12U",
            lineCode = "12",
            tripId = "trip_9037",
            directionId = null, // Force geometric resolution / null-approach path
            latitude = 45.0620,
            longitude = 7.6650,
            bearing = 270f, // Moving west, opposite to dir 0 east (90°)
            speedKmh = 24f,
            timestampSeconds = nowSec - 5L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
        )
        val parked9070AtOrigin = liveBus(
            id = "9070",
            lon = 7.6403,
            nowMillis = now,
            directionId = 0,
            bearing = 90f,
            speedKmh = 0f,
            stationarySinceMillis = now - 240_000L,
        )

        assertFalse(
            "Opposite-direction #9037 must fail pre-departure linked vehicle validation",
            ArrivalScheduleCalculator.isPreDepartureLinkedVehicleValid(
                bus = opposite9037,
                rule = distantStopRule,
                routePatterns = patterns,
                nowMillis = now,
            ),
        )
        assertTrue(
            "Parked #9070 at origin capolinea must pass pre-departure linked vehicle validation",
            ArrivalScheduleCalculator.isPreDepartureLinkedVehicleValid(
                bus = parked9070AtOrigin,
                rule = distantStopRule,
                routePatterns = patterns,
                nowMillis = now,
            ),
        )
        // Bay-exit pivot (60m from origin, 18 km/h, pivoting 215° out of loop) & 7m layover must BOTH stay valid!
        val pivotingOutOfBay = parked9070AtOrigin.copy(
            longitude = 7.6408,
            bearing = 215f,
            speedKmh = 18f,
            directionId = 0,
            stationarySinceMillis = null,
        )
        assertTrue(
            "Bus pivoting out of capolinea bay at 18 km/h must stay valid until promoted to GPS",
            ArrivalScheduleCalculator.isPreDepartureLinkedVehicleValid(
                bus = pivotingOutOfBay,
                rule = distantStopRule,
                routePatterns = patterns,
                nowMillis = now,
            ),
        )
        val layover7MinAtOrigin = parked9070AtOrigin.copy(
            timestampSeconds = nowSec - 7L * 60L,
            stationarySinceMillis = now - 7L * 60_000L,
        )
        assertTrue(
            "7-min parked layover at origin capolinea must stay valid",
            ArrivalScheduleCalculator.isPreDepartureLinkedVehicleValid(
                bus = layover7MinAtOrigin,
                rule = distantStopRule,
                routePatterns = patterns,
                nowMillis = now,
            ),
        )

        val badOppositeArrival = StopArrival(
            lineCode = "12",
            headsign = "Giulio Cesare Cap",
            arrivalEpochSeconds = nowSec + 275L,
            isRealtime = true,
            vehicleId = "9037",
            sourceLabel = "GTT Palina",
        )
        val pickedWithBusAtOrigin = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = distantStopRule,
            arrivals = listOf(badOppositeArrival, capolineaRun),
            liveVehicles = listOf(opposite9037, parked9070AtOrigin),
            routePatterns = patterns,
            nowMillis = now,
        )
        assertNotNull(pickedWithBusAtOrigin)
        assertEquals(capolineaRun.arrivalEpochSeconds, pickedWithBusAtOrigin!!.arrivalEpochSeconds)
        assertNull(pickedWithBusAtOrigin.vehicleId)

        // 3. Even if #9037 wasn't matched as opposite by telemetry, the 791s -> 275s (-516s) jump & 3.7km floor
        //    MUST be rejected during refresh!
        val unlinkedJumpAttempt = StopArrival(
            lineCode = "12",
            headsign = "Giulio Cesare Cap",
            arrivalEpochSeconds = nowSec + 275L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )
        val refreshRejected = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = distantStopRule,
            arrivals = listOf(unlinkedJumpAttempt),
            liveVehicles = listOf(parked9070AtOrigin),
            routePatterns = patterns,
            nowMillis = now,
            anchorEpochSeconds = nowSec + 791L,
        )
        assertNull("Large backward ETA jump (791s -> 275s) must be rejected", refreshRejected)

        // 4. Once anchored to #9070, a candidate for another vehicle ID within 3m cannot hijack the track
        val otherBus9088 = liveBus("9088", lon = 7.6404, nowMillis = now, directionId = 0, speedKmh = 0f)
        val hijackAttempt = StopArrival(
            lineCode = "12",
            headsign = "Giulio Cesare Cap",
            arrivalEpochSeconds = nowSec + 800L,
            isRealtime = true,
            vehicleId = "9088",
            sourceLabel = "GTT Palina",
        )
        val hijackRejected = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = distantStopRule,
            arrivals = listOf(hijackAttempt),
            liveVehicles = listOf(parked9070AtOrigin, otherBus9088),
            routePatterns = patterns,
            nowMillis = now,
            anchorEpochSeconds = nowSec + 820L,
            anchorVehicleId = "9070",
        )
        assertNull("Anchored vehicle #9070 must not swap to #9088 mid-track", hijackRejected)
    }

    @Test
    fun etaModelIsMonotonicAndSmoothAcrossRedLightsAndTraffic() {
        // 1. Speed monotonicity at 1500m (4 stops): slower speeds must NEVER produce a faster ETA than faster speeds
        val speeds = listOf(0f, 6f, 9f, 12f, 15f, 20f, 25f, 35f, 45f)
        val etas = speeds.map { spd ->
            ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(1500.0, 4, spd)
        }
        for (i in 1 until etas.size) {
            assertTrue(
                "ETA must be non-increasing with speed: ${speeds[i - 1]}kmh=${etas[i - 1]}s vs ${speeds[i]}kmh=${etas[i]}s",
                etas[i] <= etas[i - 1],
            )
        }

        // 2. Active cruising bus moving closer does NOT bounce upward when raw ETA ticks +10s
        val cruiseSmoothed = ArrivalScheduleCalculator.smoothLiveTrackingEtaSeconds(
            previousEtaSeconds = 320L,
            rawEtaSeconds = 330L,
            elapsedSeconds = 6L,
            distanceCoveredMeters = 35.0,
            remainingMeters = 1490.0,
            speedKmh = 20f,
            isTrafficPaused = false,
        )
        assertTrue("Cruising bus must not bounce ETA upward (got ${cruiseSmoothed}s)", cruiseSmoothed <= 320L)

        // 3. Sudden 28 km/h green-wave burst + stop boundary crossing glides smoothly (no -68s cliff in 7s)
        val burstSmoothed = ArrivalScheduleCalculator.smoothLiveTrackingEtaSeconds(
            previousEtaSeconds = 325L,
            rawEtaSeconds = 257L,
            elapsedSeconds = 7L,
            distanceCoveredMeters = 41.0,
            remainingMeters = 1399.0,
            speedKmh = 28f,
            isTrafficPaused = false,
        )
        assertTrue("Burst drop must be damped (expected 300..318s, got ${burstSmoothed}s)", burstSmoothed in 300L..318L)

        // 4. Bus paused at red light (0m covered in 15s, spd=0) holds steady rather than falsely ticking down -15s
        val redLightEta = ArrivalScheduleCalculator.smoothLiveTrackingEtaSeconds(
            previousEtaSeconds = 320L,
            rawEtaSeconds = 322L,
            elapsedSeconds = 15L,
            distanceCoveredMeters = 0.0,
            remainingMeters = 1500.0,
            speedKmh = 0f,
            isTrafficPaused = false,
        )
        assertTrue("Paused bus at red light must hold steady (expected 317..323s, got ${redLightEta}s)", redLightEta in 317L..323L)

        // 5. Sustained traffic jam (isTrafficPaused=true over 20s) gently drifts ETA upward to reflect real delay
        val trafficEta = ArrivalScheduleCalculator.smoothLiveTrackingEtaSeconds(
            previousEtaSeconds = 320L,
            rawEtaSeconds = 355L,
            elapsedSeconds = 20L,
            distanceCoveredMeters = 0.0,
            remainingMeters = 1500.0,
            speedKmh = 0f,
            isTrafficPaused = true,
        )
        assertTrue("Sustained traffic pause must drift ETA upward gradually (expected 322..330s, got ${trafficEta}s)", trafficEta in 322L..330L)
    }

    @Test
    fun beta6OppositeDirection9049AtSantaRitaDoesNotLockAndFastAbortsWhilePreservingValidNorthbound() {
        val now = epochAt(2026, 11, 30, 16, 45)
        val nowSec = now / 1000L

        // North-South corridor (~7° northbound dir=1 -> Santa Rita #317, ~187° southbound dir=0 -> Allason Cap)
        val northPoints = (0..30).map { i -> GeoPoint(45.0320 + i * 0.0008, 7.6386 + i * 0.00012) }
        val southPoints = northPoints.reversed()
        val santaRita = TransitStop("317", "317", "Santa Rita", northPoints[19].lat, northPoints[19].lon, 1)
        val sanMarinoNorth = TransitStop("315", "315", "San Marino N", northPoints[9].lat, northPoints[9].lon, 1)
        val sanMarinoSouth = TransitStop("316", "316", "San Marino S", northPoints[9].lat, northPoints[9].lon, 0)
        val patterns = listOf(
            RoutePattern(
                id = "12_dir1",
                name = "Porta Nuova",
                directionId = 1,
                segments = listOf(northPoints),
                stops = listOf(
                    TransitStop("310", "310", "Allason Cap", northPoints.first().lat, northPoints.first().lon, 1),
                    sanMarinoNorth,
                    santaRita,
                    TransitStop("325", "325", "Porta Nuova", northPoints.last().lat, northPoints.last().lon, 1),
                ),
            ),
            RoutePattern(
                id = "12_dir0",
                name = "Allason Cap",
                directionId = 0,
                segments = listOf(southPoints),
                stops = listOf(
                    TransitStop("326", "326", "Porta Nuova S", southPoints.first().lat, southPoints.first().lon, 0),
                    sanMarinoSouth,
                    TransitStop("311", "311", "Allason Cap Arrivo", southPoints.last().lat, southPoints.last().lon, 0),
                ),
            ),
        )
        val ruleSantaRita = StopArrivalAlertRule(
            id = "rule_12_santarita",
            enabled = true,
            lineCode = "12",
            stopId = "317",
            stopCode = "317",
            stopName = "Santa Rita",
            directionId = 1,
            terminusName = "Porta Nuova",
            lat = santaRita.lat,
            lon = santaRita.lon,
            daysOfWeek = setOf(1),
            defaultWindow = TimeWindow(16 * 60 + 30, 17 * 60),
            leadMinutes = 10,
        )

        // 1. Cross-trip TripUpdates bleed protection: stale northbound TU for #9049 must NOT stamp
        //    nextStopId=#317 onto #9049's new southbound tripId!
        val gtt9049SouthNewTrip = BusVehicle(
            entityId = "ent_9049",
            vehicleId = "9049",
            label = "9049",
            rawRouteId = "12U",
            lineCode = "12",
            tripId = "trip_12_south_new",
            directionId = null,
            latitude = northPoints[9].lat,
            longitude = northPoints[9].lon,
            bearing = null,
            speedKmh = null,
            timestampSeconds = nowSec - 19L,
            stopId = null,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale"),
        )
        val staleNorthTripUpdate = com.tobus.data.model.transit.TripDelayInfo(
            tripId = "trip_12_north_old",
            vehicleId = "9049",
            routeId = "12U",
            delaySeconds = 60,
            nextStopId = "317",
            timestampSeconds = nowSec - 900L,
        )
        val enriched9049 = com.tobus.data.realtime.merge.GttTripDelayEnricher.enrichWithTripUpdates(
            vehicles = listOf(gtt9049SouthNewTrip),
            activeTripUpdates = listOf(staleNorthTripUpdate),
        ).first()
        assertNull("Conflicting-trip TripUpdate must NOT bleed northbound nextStopId onto southbound #9049", enriched9049.nextStopId)

        // 2. Cross-trip merge protection: lagging BusOne on old northbound trip must NOT bleed dir=1 / brg=7°
        //    onto fresher GTT Ufficiale on new southbound trip!
        val laggingNorthBusOne = gtt9049SouthNewTrip.copy(
            tripId = "trip_12_north_old",
            directionId = 1,
            bearing = 7f,
            timestampSeconds = nowSec - 92L,
            sourceName = "BusOne Proxy",
            contributingSources = setOf("BusOne Proxy"),
        )
        val merged9049 = com.tobus.data.realtime.merge.GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(enriched9049),
            busOneVehicles = listOf(laggingNorthBusOne),
            nowMillis = now,
            focusLine = "12",
        ).first()
        assertNull("Cross-trip merge must NOT copy old northbound directionId", merged9049.directionId)
        assertNull("Cross-trip merge must NOT copy old northbound bearing", merged9049.bearing)

        // With unknown direction & unknown bearing on two-way corridor, #9049 MUST NOT falsely trigger LIVE START
        val discoveryRes = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = ruleSantaRita,
            liveVehicles = listOf(merged9049),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
        )
        assertTrue("Ambiguous #9049 must NOT trigger false LIVE START, got $discoveryRes", discoveryRes is LiveBusMatchResult.NoLiveBusFound)

        // 3. Confirmed opposite-direction fast-abort detector (Beta 6 MaTO Live #9049: dir=0, brg=187°, spd=1..19, age=1s)
        val mato9049Opposite = merged9049.copy(
            directionId = 0,
            bearing = 187f,
            speedKmh = 1f,
            timestampSeconds = nowSec - 1L,
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
        )
        val oppReason = ArrivalScheduleCalculator.detectConfirmedOppositeDirectionLock(
            rule = ruleSantaRita,
            lockedBus = mato9049Opposite,
            routePatterns = patterns,
            lastRemainingMeters = 876.0,
            nowMillis = now,
        )
        assertNotNull("Confirmed opposite-direction #9049 (dir=0, brg=187°) must trigger fast abort", oppReason)

        // 4. Symmetric non-regression checks: valid northbound bus #9046 MUST still lock & NEVER false-abort!
        val gtt9046Northbound = gtt9049SouthNewTrip.copy(
            entityId = "ent_9046",
            vehicleId = "9046",
            label = "9046",
            tripId = "trip_12_north_live",
            directionId = null,
            bearing = 7f,
            speedKmh = null,
            timestampSeconds = nowSec - 15L,
        )
        val validMatch = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = ruleSantaRita,
            liveVehicles = listOf(gtt9046Northbound),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
        )
        assertTrue("Valid northbound #9046 from GTT Ufficiale must still lock, got $validMatch", validMatch is LiveBusMatchResult.Approaching)

        // Red-light pause (null bearing, null dir, spd=0) must NEVER trigger opposite-direction abort
        val paused9046 = gtt9046Northbound.copy(bearing = null, directionId = null, speedKmh = 0f)
        assertNull(
            "Paused northbound bus with null bearing must NOT abort",
            ArrivalScheduleCalculator.detectConfirmedOppositeDirectionLock(
                rule = ruleSantaRita,
                lockedBus = paused9046,
                routePatterns = patterns,
                lastRemainingMeters = 876.0,
                nowMillis = now,
            ),
        )

        // Sharp 120° urban intersection turn (127° vs 7° north) on valid dir=1 must NEVER trigger opposite-direction abort
        val turning9046 = gtt9046Northbound.copy(directionId = 1, bearing = 127f, speedKmh = 14f)
        assertNull(
            "Valid bus rounding sharp 120° corner must NOT abort",
            ArrivalScheduleCalculator.detectConfirmedOppositeDirectionLock(
                rule = ruleSantaRita,
                lockedBus = turning9046,
                routePatterns = patterns,
                lastRemainingMeters = 876.0,
                nowMillis = now,
            ),
        )

        // Bus near origin capolinea turning around (even pointing 187°) must NEVER trigger opposite-direction abort
        val nearTerminusTurn = mato9049Opposite.copy(
            latitude = northPoints[0].lat,
            longitude = northPoints[0].lon,
        )
        assertNull(
            "Bus near capolinea turnaround zone must NOT abort",
            ArrivalScheduleCalculator.detectConfirmedOppositeDirectionLock(
                rule = ruleSantaRita,
                lockedBus = nearTerminusTurn,
                routePatterns = patterns,
                lastRemainingMeters = 1700.0,
                nowMillis = now,
            ),
        )
    }

    @Test
    fun movementTrackerClearsStaleHeadingAcrossTripsAndOverridesContradictedZeroBearing() {
        val tmpDir = java.nio.file.Files.createTempDirectory("tobus_mov_test").toFile()
        try {
            val diskCache = com.tobus.data.realtime.cache.GttRepositoryDiskCache(tmpDir)
            val depotService = com.tobus.data.depots.GttDepotGeometryService(
                cacheFileProvider = { java.io.File(tmpDir, "depots.json") },
                httpClientProvider = { okhttp3.OkHttpClient() },
                userAgent = "Test",
                overpassEndpoints = emptyList(),
            )
            val tracker = com.tobus.data.realtime.merge.GttMovementTracker(diskCache, depotService)
            val t0 = epochAt(2026, 11, 30, 16, 40)

            // 1. #9049 moves north (~7°) on trip_north -> infers northbound bearing
            val northStart = BusVehicle(
                entityId = "e_9049",
                vehicleId = "9049",
                label = "9049",
                rawRouteId = "12U",
                lineCode = "12",
                tripId = "trip_north",
                directionId = null,
                latitude = 45.0390,
                longitude = 7.6395,
                bearing = null,
                speedKmh = null,
                timestampSeconds = t0 / 1000L,
                stopId = null,
                status = VehicleStopStatus.IN_TRANSIT_TO,
            )
            tracker.enrichWithTripUpdatesAndMovement(listOf(northStart), emptyList(), t0)
            val northMoved = tracker.enrichWithTripUpdatesAndMovement(
                listOf(northStart.copy(latitude = 45.0410, longitude = 7.6398, timestampSeconds = (t0 + 25_000L) / 1000L)),
                emptyList(),
                t0 + 25_000L,
            ).first()
            assertNotNull(northMoved.bearing)
            assertTrue("Expected northbound inferred bearing (~7°), got ${northMoved.bearing}", GttFleetGeometry.angleDiffDeg(northMoved.bearing!!.toDouble(), 7.0) < 15.0)

            // 2. #9049 switches to new southbound trip with bearing=null -> MUST NOT carry old northbound bearing!
            val newSouthTripFirst = northStart.copy(
                tripId = "trip_south",
                latitude = 45.04232,
                longitude = 7.64005,
                bearing = null,
                timestampSeconds = (t0 + 180_000L) / 1000L,
            )
            val afterTripChange = tracker.enrichWithTripUpdatesAndMovement(
                listOf(newSouthTripFirst),
                emptyList(),
                t0 + 180_000L,
            ).first()
            assertNull("New tripId must reset stale northbound inferredBearing", afterTripChange.bearing)

            // 3. #9049 physically moves 285m SOUTH while GTT sends fake bearing=0.0f -> MUST override 0f with ~187°!
            val southMovedWithFakeZero = newSouthTripFirst.copy(
                latitude = 45.03978,
                longitude = 7.63961,
                bearing = 0.0f,
                speedKmh = 18f,
                timestampSeconds = (t0 + 240_000L) / 1000L,
            )
            val overridden = tracker.enrichWithTripUpdatesAndMovement(
                listOf(southMovedWithFakeZero),
                emptyList(),
                t0 + 240_000L,
            ).first()
            assertNotNull(overridden.bearing)
            assertTrue("Expected contradicted 0f bearing overridden to ~187° south, got ${overridden.bearing}", GttFleetGeometry.angleDiffDeg(overridden.bearing!!.toDouble(), 187.0) < 15.0)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun oneShotSkipsUncatchableImminentBusAndLocksNextCatchableBus() {
        val now = epochAt(2026, 11, 30, 10, 30)

        // 1. Verify catchable-bus floor calculation across lead times and near-capolinea adaptation
        assertEquals(150L, ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(5))
        assertEquals(240L, ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(8))
        assertEquals(300L, ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(10))
        assertEquals(450L, ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(15))
        val nearOrigin = com.tobus.data.model.arrivalalerts.OriginStopMetrics(
            distanceMeters = 520.0,
            intermediateStops = 1,
            travelSeconds = 210L,
            originPoint = GeoPoint(45.0620, 7.6400),
        )
        assertEquals(136L, ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(10, nearOrigin))
        val veryCloseOrigin = nearOrigin.copy(travelSeconds = 110L)
        assertEquals(
            ArrivalScheduleCalculator.ONE_SHOT_MIN_CATCHABLE_FLOOR_SECONDS,
            ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(10, veryCloseOrigin),
        )

        // 2. 4.0 km west-to-east corridor (0.001 lon ≈ 78.5 m), target stop at lon 7.6900
        val points = (0..55).map { i -> GeoPoint(45.0620, 7.6400 + i * 0.0010) }
        val targetStop = TransitStop("stop_target", "317", "Santa Rita", 45.0620, 7.6900, 0)
        val patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "Porta Nuova",
                directionId = 0,
                segments = listOf(points),
                // A stop every ~310 m, as in the city: the minutes below are those of a city line
                stops = (0..11).map { TransitStop("s$it", "${100 + it}", "Fermata $it", 45.0620, 7.6400 + it * 0.0040, 0) } +
                    listOf(targetStop, TransitStop("s13", "113", "Porta Nuova", 45.0620, 7.6950, 0)),
            ),
        )
        val oneShotRule = sampleRule(leadMinutes = 10).copy(
            stopId = targetStop.stopId,
            stopCode = targetStop.stopCode,
            stopName = targetStop.name,
            lat = targetStop.lat,
            lon = targetStop.lon,
            directionId = 0,
            isOneShot = true,
            oneShotStartEpochMillis = now,
            oneShotEndEpochMillis = now + ArrivalScheduleCalculator.ONE_SHOT_SEARCH_DURATION_MS,
        )

        // Bus #100 is ~550m away (~1.5–2 min -> uncatchable for 10 min lead!)
        val tooCloseBus = liveBus(id = "100", lon = 7.6830, nowMillis = now, directionId = 0, bearing = 90f, speedKmh = 22f)
        // Bus #200 is ~2200m away (~6.5–8 min -> catchable inside [5..10] min!)
        val catchableBus = liveBus(id = "200", lon = 7.6620, nowMillis = now, directionId = 0, bearing = 90f, speedKmh = 20f)
        // Bus #050 is ~80m away (already at stop -> must NEVER consume one-shot as isArrivingNow!)
        val rightAtStopBus = liveBus(id = "050", lon = 7.6890, nowMillis = now, directionId = 0, bearing = 90f, speedKmh = 18f)

        val minFloor = ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(oneShotRule.leadMinutes)

        // With both #100 (2m) and #200 (7.5m), one-shot skips #100 and locks #200
        val pickBoth = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = oneShotRule,
            liveVehicles = listOf(rightAtStopBus, tooCloseBus, catchableBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            minInitialEtaSeconds = minFloor,
        )
        assertTrue("Expected Approaching on #200, got $pickBoth", pickBoth is LiveBusMatchResult.Approaching)
        assertEquals("200", (pickBoth as LiveBusMatchResult.Approaching).approach.bus.vehicleId)
        assertFalse("Catchable #200 must not be flagged arrivingNow", pickBoth.isArrivingNow)

        // With ONLY uncatchable #050 & #100 present, one-shot waits instead of consuming alert
        val onlyTooClose = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = oneShotRule,
            liveVehicles = listOf(rightAtStopBus, tooCloseBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            minInitialEtaSeconds = minFloor,
        )
        assertTrue(
            "One-shot must wait when only uncatchable imminent buses are present, got $onlyTooClose",
            onlyTooClose is LiveBusMatchResult.NoLiveBusFound,
        )

        // Once #200 IS locked, tracking continues seamlessly as it gets down to 2 min away!
        val lockedBusNowClose = tooCloseBus.copy(vehicleId = "200", label = "200", entityId = "ent_200")
        val continueLocked = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = oneShotRule,
            liveVehicles = listOf(lockedBusNowClose),
            routePatterns = patterns,
            lockedVehicleId = "200",
            nowMillis = now,
            minInitialEtaSeconds = minFloor,
        )
        assertTrue("Already locked #200 must continue tracking when < 5 min away, got $continueLocked", continueLocked is LiveBusMatchResult.Approaching)
        assertEquals("200", (continueLocked as LiveBusMatchResult.Approaching).approach.bus.vehicleId)

        // Non-regression: recurring rule (minInitialEtaSeconds = 0L) still locks #100 immediately
        val recurringPick = ArrivalScheduleCalculator.selectBestApproachingLiveBus(
            rule = oneShotRule.copy(isOneShot = false),
            liveVehicles = listOf(tooCloseBus, catchableBus),
            routePatterns = patterns,
            lockedVehicleId = null,
            nowMillis = now,
            minInitialEtaSeconds = 0L,
        )
        assertTrue("Recurring rule must still lock nearest approaching bus #100", recurringPick is LiveBusMatchResult.Approaching)
        assertEquals("100", (recurringPick as LiveBusMatchResult.Approaching).approach.bus.vehicleId)
    }

    @Test
    fun oneShotWindowScheduleAndMidnightCrossover() {
        val tz = TimeZone.getTimeZone("Europe/Rome")
        val now1030 = epochAt(2026, 11, 30, 10, 30)

        // Future time today (11:00) resolves to today; past time (10:15) rolls to tomorrow
        val startToday1100 = ArrivalScheduleCalculator.computeOneShotStartEpochMillis(11 * 60, now1030, tz)
        assertEquals(epochAt(2026, 11, 30, 11, 0), startToday1100)
        val startTomorrow1015 = ArrivalScheduleCalculator.computeOneShotStartEpochMillis(10 * 60 + 15, now1030, tz)
        assertEquals(epochAt(2026, 12, 1, 10, 15), startTomorrow1015)

        // Midnight crossover: 23:40 -> 00:25 next day
        val start2340 = epochAt(2026, 11, 30, 23, 40)
        val end0025 = start2340 + ArrivalScheduleCalculator.ONE_SHOT_SEARCH_DURATION_MS
        val midnightRule = sampleRule(leadMinutes = 10).copy(
            id = "oneshot_midnight",
            daysOfWeek = emptySet(),
            isOneShot = true,
            oneShotStartEpochMillis = start2340,
            oneShotEndEpochMillis = end0025,
        )

        // Before start (23:35): inactive, scheduled as next trigger at 23:40
        val at2335 = epochAt(2026, 11, 30, 23, 35)
        assertNull(ArrivalScheduleCalculator.findActiveWindow(midnightRule, at2335, tz))
        val nextTrigger = ArrivalScheduleCalculator.findNextWindowStart(listOf(midnightRule), at2335, emptySet(), tz)
        assertNotNull(nextTrigger)
        assertEquals(start2340, nextTrigger!!.startEpochMillis)
        assertFalse(ArrivalScheduleCalculator.isOneShotRuleExpired(midnightRule, at2335))

        // Inside window before midnight (23:45) and after midnight (00:15): active with identical windowKey
        val winBeforeMid = ArrivalScheduleCalculator.findActiveWindow(midnightRule, epochAt(2026, 11, 30, 23, 45), tz)
        val winAfterMid = ArrivalScheduleCalculator.findActiveWindow(midnightRule, epochAt(2026, 12, 1, 0, 15), tz)
        assertNotNull(winBeforeMid)
        assertNotNull(winAfterMid)
        assertEquals(winBeforeMid!!.windowKey, winAfterMid!!.windowKey)

        // After expiry (00:25): expired, inactive, no next trigger
        val at0025 = epochAt(2026, 12, 1, 0, 25)
        assertTrue(ArrivalScheduleCalculator.isOneShotRuleExpired(midnightRule, at0025))
        assertNull(ArrivalScheduleCalculator.findActiveWindow(midnightRule, at0025, tz))
        assertNull(ArrivalScheduleCalculator.findNextWindowStart(listOf(midnightRule), at0025, emptySet(), tz))
    }

    @Test
    fun oneShotPreDepartureCapolineaRespectsCatchableMinEtaFloor() {
        val now = epochAt(2026, 11, 30, 10, 30)
        val nowSec = now / 1000L
        val points = (0..18).map { i -> GeoPoint(45.0620, 7.6400 + i * 0.0010) }
        val nearStop = TransitStop("s_near", "200", "Fermata Vicina", 45.0620, 7.6490, 0)
        val patterns = listOf(
            RoutePattern(
                id = "12_dir0",
                name = "Porta Nuova",
                directionId = 0,
                segments = listOf(points),
                stops = listOf(
                    TransitStop("cap0", "100", "Capolinea", 45.0620, 7.6400, 0),
                    nearStop,
                    TransitStop("end0", "300", "Porta Nuova", 45.0620, 7.6580, 0),
                ),
            ),
        )
        val rule = sampleRule(leadMinutes = 10).copy(
            stopId = nearStop.stopId,
            stopCode = nearStop.stopCode,
            stopName = nearStop.name,
            lat = nearStop.lat,
            lon = nearStop.lon,
            directionId = 0,
            isOneShot = true,
            oneShotStartEpochMillis = now,
            oneShotEndEpochMillis = now + ArrivalScheduleCalculator.ONE_SHOT_SEARCH_DURATION_MS,
        )
        val parkedAtOrigin = liveBus(
            id = "9070",
            lon = 7.6403,
            nowMillis = now,
            directionId = 0,
            bearing = 90f,
            speedKmh = 0f,
            stationarySinceMillis = now - 180_000L,
        )
        val tooSoonDeparture = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = nowSec + 100L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )
        val catchableDeparture = StopArrival(
            lineCode = "12",
            headsign = "Porta Nuova",
            arrivalEpochSeconds = nowSec + 420L,
            isRealtime = true,
            vehicleId = null,
            sourceLabel = "GTT Palina",
        )

        // Initial one-shot lock skips 100s departure (< 300s) and selects 420s departure
        val initialPick = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = rule,
            arrivals = listOf(tooSoonDeparture, catchableDeparture),
            liveVehicles = listOf(parkedAtOrigin),
            routePatterns = patterns,
            nowMillis = now,
            minInitialEtaSeconds = 300L,
        )
        assertNotNull(initialPick)
        assertEquals(catchableDeparture.arrivalEpochSeconds, initialPick!!.arrivalEpochSeconds)

        // Once anchored, refreshing as ETA counts down below 300s (e.g. 100s) stays locked
        val anchoredRefresh = ArrivalScheduleCalculator.selectPreDepartureCapolineaArrival(
            rule = rule,
            arrivals = listOf(tooSoonDeparture),
            liveVehicles = listOf(parkedAtOrigin),
            routePatterns = patterns,
            nowMillis = now,
            anchorEpochSeconds = nowSec + 120L,
            minInitialEtaSeconds = 300L,
        )
        assertNotNull("Anchored pre-departure track must continue below minInitialEtaSeconds", anchoredRefresh)
        assertEquals(tooSoonDeparture.arrivalEpochSeconds, anchoredRefresh!!.arrivalEpochSeconds)
    }
}



