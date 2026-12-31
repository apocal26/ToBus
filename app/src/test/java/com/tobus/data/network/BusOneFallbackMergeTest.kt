package com.tobus.data.network

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.health.SourceMotionStatus
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real daytime cases from 30/12/2026 (09:07-10:37, lines 2, 4, 15, 55):
 * BusOne Proxy sets vehicle.timestamp == header.timestamp on 94.3% of vehicles and extrapolates
 * positions along the route even when the real vehicle is stationary on GTT and MaTO (or repeats
 * old coordinates with a fresh timestamp during GPS gaps).
 *
 * BusOne must remain a fallback when real GPS sources (MaTO Live / GTT Ufficiale) are missing or
 * frozen, but must never override healthy real GPS positions.
 */
class BusOneFallbackMergeTest {

    private val nowSec = 1_798_618_746L // 2026-12-30 09:19:06 CET
    private val nowMillis = nowSec * 1000L

    private fun bus(
        id: String,
        line: String,
        lat: Double,
        lon: Double,
        ageSec: Long,
        source: String,
        bearing: Float? = 310f,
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
        bearing = bearing,
        speedKmh = null,
        timestampSeconds = nowSec - ageSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = setOf(source),
        fetchedAtMillis = nowMillis,
    )

    private fun report(
        source: String,
        moving: Set<String> = emptySet(),
        stuck: Set<String> = emptySet(),
        fleetFrozen: Boolean = false,
        positions: Map<String, Pair<Double, Double>> = emptyMap(),
    ) = SourceHealthReport(
        sourceName = source,
        status = if (fleetFrozen) SourceMotionStatus.FROZEN else SourceMotionStatus.MOVING,
        fleetFrozen = fleetFrozen,
        focusLineFrozen = false,
        observedNonDepotCount = 40,
        movingCount = if (fleetFrozen) 0 else 30,
        frozenDurationSeconds = if (fleetFrozen) 180L else 0L,
        confirmedMovingVehicleIds = moving,
        stuckVehicleIds = stuck,
        latestPositions = positions,
    )

    @Test
    fun stationaryBusOnMatoAndGtt_isNotHijackedBySyntheticMovingBusOne_line55Bus9251() {
        // Real case 30/12/2026 09:19:06: bus 9251 stood in Via Po on both MaTO and GTT while
        // BusOne extrapolated it 460 m ahead with a fresh header.timestamp.
        val mato = bus("9251", "55", 45.06675, 7.69233, ageSec = 1L, source = "MaTO Live")
        val gtt = bus("9251", "55", 45.06681, 7.69240, ageSec = 99L, source = "GTT Ufficiale")
        val busOne = bus("9251", "55", 45.06960, 7.68802, ageSec = 1L, source = "BusOne Proxy")

        val reports = mapOf(
            "MaTO Live" to report("MaTO Live", stuck = setOf("9251")),
            "GTT Ufficiale" to report("GTT Ufficiale", stuck = setOf("9251")),
            "BusOne Proxy" to report("BusOne Proxy", moving = setOf("9251")),
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato),
            gttVehicles = listOf(gtt),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
            focusLine = "55",
            sourceReports = reports,
        ).single()

        assertEquals("MaTO Live", merged.sourceName)
        assertEquals(45.06675, merged.latitude, 0.0001)
    }

    @Test
    fun healthyGttOfficial_isNotHijackedByFresherHeaderTimestampOfBusOne_line4Tram8007() {
        // Real case 30/12/2026 09:52:40: GTT Official had the real GPS (age=21s) while BusOne
        // extrapolated 400 m ahead with age=1s and same heading.
        val gtt = bus("8007", "4", 45.04708, 7.66245, ageSec = 21L, source = "GTT Ufficiale", bearing = 215f)
        val busOne = bus("8007", "4", 45.04426, 7.65928, ageSec = 1L, source = "BusOne Proxy", bearing = 215f)

        val reports = mapOf(
            "GTT Ufficiale" to report("GTT Ufficiale", stuck = setOf("8007")),
            "BusOne Proxy" to report("BusOne Proxy", moving = setOf("8007")),
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gtt),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = reports,
        ).single()

        assertEquals("GTT Ufficiale", merged.sourceName)
        assertEquals(45.04708, merged.latitude, 0.0001)
    }

    @Test
    fun stuckSoloBusOne_doesNotBlockRealMatoRecoveryAfterGpsGap_line4Tram8049() {
        // Real case 30/12/2026 09:47:05: after a 5-min GPS gap, BusOne kept repeating the old
        // coordinates with fresh timestamps (stuck), while MaTO re-acquired the tram 1.5 km ahead.
        val matoRecovery = bus("8049", "4", 45.08991, 7.69222, ageSec = 1L, source = "MaTO Live")
        val stuckBusOne = bus("8049", "4", 45.07748, 7.68411, ageSec = 1L, source = "BusOne Proxy")
        val prevBusOnePose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = 45.07748,
            lon = 7.68411,
            timestampSeconds = nowSec - 2L,
            observedAtMillis = nowMillis - 2_000L,
            sourceName = "BusOne Proxy",
        )
        val reports = mapOf(
            "MaTO Live" to report("MaTO Live", moving = setOf("8049")),
            "BusOne Proxy" to report("BusOne Proxy", stuck = setOf("8049")),
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoRecovery),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(stuckBusOne),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = reports,
            previousPoses = mapOf("8049" to prevBusOnePose),
        ).single()

        assertEquals("MaTO Live", merged.sourceName)
        assertEquals(45.08991, merged.latitude, 0.0001)
    }

    @Test
    fun syntheticBusOneMotion_cannotMarkRealGpsSourcesCrossSourceFrozen() {
        val reports = mapOf(
            "MaTO Live" to report(
                source = "MaTO Live",
                stuck = setOf("9251", "2447"),
                positions = mapOf(
                    "9251" to (45.06675 to 7.69233),
                    "2447" to (45.06900 to 7.68879),
                ),
            ),
            "GTT Ufficiale" to report(
                source = "GTT Ufficiale",
                stuck = setOf("9251", "2447"),
                positions = mapOf(
                    "9251" to (45.06681 to 7.69240),
                    "2447" to (45.06903 to 7.68880),
                ),
            ),
            "BusOne Proxy" to report(
                source = "BusOne Proxy",
                moving = setOf("9251", "2447"),
                positions = mapOf(
                    "9251" to (45.06960 to 7.68802),
                    "2447" to (45.06456 to 7.69574),
                ),
            ),
        )

        val refined = SourceHealthTracker.refineWithCrossSourceComparison(reports)
        assertFalse("BusOne must never mark MaTO crossSourceFrozen", refined["MaTO Live"]!!.crossSourceFrozen)
        assertFalse("BusOne must never mark GTT crossSourceFrozen", refined["GTT Ufficiale"]!!.crossSourceFrozen)
    }

    @Test
    fun busOneRemainsActiveFallback_whenRealSourcesAreMissingOrFrozen() {
        val busOne = bus("9251", "55", 45.06960, 7.68802, ageSec = 2L, source = "BusOne Proxy")
        val gttFrozen = bus("9251", "55", 45.06681, 7.69240, ageSec = 20L, source = "GTT Ufficiale")

        val solo = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
            focusLine = "55",
        ).single()
        assertEquals("BusOne Proxy", solo.sourceName)

        val failover = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttFrozen),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
            focusLine = "55",
            sourceReports = mapOf(
                "GTT Ufficiale" to report("GTT Ufficiale", fleetFrozen = true),
                "BusOne Proxy" to report("BusOne Proxy", moving = setOf("9251")),
            ),
        ).single()
        assertEquals("BusOne Proxy", failover.sourceName)
        assertTrue(failover.latitude > 45.069)
    }

    @Test
    fun regressiveStaleMatoOlderThanPreviousRealGttPose_doesNotPullBusBackwards_line2Bus9617() {
        // Real case 30/12/2026 09:17:36: GTT saw #9617 at 09:16:53 (45.10732, 7.66245), then dropped
        // it at 09:17:36. BusOne had 09:17:00 ahead (45.10791, 7.66213), while MaTO still held a
        // 119s-old snapshot from 09:15:38 390 m behind. The stale MaTO snapshot must not pull #9617 back.
        val prevGttPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "2",
            lat = 45.10732,
            lon = 7.66245,
            timestampSeconds = nowSec - 43L,
            observedAtMillis = nowMillis - 30_000L,
            sourceName = "GTT Ufficiale",
        )
        val staleMato = bus("9617", "2", 45.10536, 7.66656, ageSec = 118L, source = "MaTO Live")
        val aheadBusOne = bus("9617", "2", 45.10791, 7.66213, ageSec = 36L, source = "BusOne Proxy")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(staleMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(aheadBusOne),
            nowMillis = nowMillis,
            focusLine = "2",
            previousPoses = mapOf("9617" to prevGttPose),
        ).single()

        assertEquals("BusOne Proxy", merged.sourceName)
        assertEquals(45.10791, merged.latitude, 0.0001)

        // Next overlay tick 1s later: previousPose is now BusOne Proxy, yet the 119s-old MaTO must still
        // not yank #9617 backwards by 449 m before expiring at 120 s.
        val prevBusOnePose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "2",
            lat = 45.10791,
            lon = 7.66213,
            timestampSeconds = nowSec - 36L,
            observedAtMillis = nowMillis - 1_000L,
            sourceName = "BusOne Proxy",
        )
        val mergedNextTick = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(staleMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(aheadBusOne),
            nowMillis = nowMillis + 1_000L,
            focusLine = "2",
            previousPoses = mapOf("9617" to prevBusOnePose),
        ).single()

        assertEquals("BusOne Proxy", mergedNextTick.sourceName)
        assertEquals(45.10791, mergedNextTick.latitude, 0.0001)
    }

    /** Tram 6017 of line 4, 30/12/2026 09:12:17: every real GPS silent for 122 s while it covered 705 m. */
    private fun gapOfTram6017(
        gpsAge: Long,
        travelling: Boolean,
        previous: GttVehicleMergeEngine.VehicleKinematicPose? = null,
    ) = GttVehicleMergeEngine.mergeMultiSourceVehicles(
        matoVehicles = listOf(bus("6017", "4", 45.05000, 7.66000, ageSec = gpsAge, source = "MaTO Live")),
        gttVehicles = listOf(bus("6017", "4", 45.05001, 7.66001, ageSec = gpsAge, source = "GTT Ufficiale")),
        busOneVehicles = listOf(bus("6017", "4", 45.05400, 7.66000, ageSec = 1L, source = "BusOne Proxy")),
        nowMillis = nowMillis,
        focusLine = "4",
        sourceReports = listOf("MaTO Live", "GTT Ufficiale").associateWith {
            if (travelling) report(it, moving = setOf("6017")) else report(it, stuck = setOf("6017"))
        } + ("BusOne Proxy" to report("BusOne Proxy", moving = setOf("6017"))),
        previousPoses = previous?.let { mapOf("6017" to it) } ?: emptyMap(),
    ).single()

    private fun pose(source: String, lat: Double, lastRealLat: Double? = null) = GttVehicleMergeEngine.VehicleKinematicPose(
        lineCode = "4",
        lat = lat,
        lon = 7.66000,
        timestampSeconds = nowSec - 1L,
        observedAtMillis = nowMillis - 1_000L,
        sourceName = source,
        busOneGap = GttVehicleMergeEngine.BusOneGap(lastRealLat, lastRealLat?.let { 7.66000 }),
    )

    @Test
    fun travellingVehicleWithEveryRealGpsSilent_followsBusOne_line4Tram6017() {
        // When the GPS came back BusOne was 115 m away, the last fix 705 m
        assertEquals("BusOne Proxy", gapOfTram6017(gpsAge = 80L, travelling = true).sourceName)
        // Not before the silence is longer than the normal pace of the sources
        assertEquals(45.05000, gapOfTram6017(gpsAge = 60L, travelling = true).latitude, 0.0002)
    }

    @Test
    fun standingVehicleWithEveryRealGpsSilent_staysAtItsLastFix_line2Bus9710() {
        // Bus 9710, 30/12/2026 09:20:56: standing for 177 s, BusOne sent it 830 m away
        assertEquals(45.05000, gapOfTram6017(gpsAge = 80L, travelling = false).latitude, 0.0002)
    }

    @Test
    fun gapAlreadyFilledByBusOne_isNotAbandonedHalfway() {
        // After 150 s the real sources no longer count it as moving: going back to the old fix would be a jump
        val merged = gapOfTram6017(gpsAge = 200L, travelling = false, previous = pose("BusOne Proxy", 45.05390))
        assertEquals("BusOne Proxy", merged.sourceName)

        // Same if BusOne reached the terminus and stopped moving (bus 9647 L.18 at Regio Parco, 30/12/2026;
        // bus 9627 L.2, 30/12/2026): becoming stuck while already filling the gap must not yank the bus back.
        val stuckAtTerminus = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(bus("9647", "18", 45.09533, 7.70741, ageSec = 98L, source = "MaTO Live")),
            gttVehicles = listOf(bus("9647", "18", 45.09541, 7.70718, ageSec = 99L, source = "GTT Ufficiale")),
            busOneVehicles = listOf(bus("9647", "18", 45.09393, 7.71442, ageSec = 0L, source = "BusOne Proxy")),
            nowMillis = nowMillis,
            focusLine = "18",
            sourceReports = mapOf(
                "MaTO Live" to report("MaTO Live", stuck = setOf("9647")),
                "GTT Ufficiale" to report("GTT Ufficiale", stuck = setOf("9647")),
                "BusOne Proxy" to report("BusOne Proxy", stuck = setOf("9647")),
            ),
            previousPoses = mapOf(
                "9647" to GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = "18",
                    lat = 45.09393,
                    lon = 7.71442,
                    timestampSeconds = nowSec - 30L,
                    observedAtMillis = nowMillis - 20_000L,
                    sourceName = "BusOne Proxy",
                ),
            ),
        ).single()
        assertEquals("BusOne Proxy", stuckAtTerminus.sourceName)
        assertEquals(45.09393, stuckAtTerminus.latitude, 0.0001)
    }

    @Test
    fun busOneCaughtFarFromTheRealFix_doesNotFillTheNextGapsOfThatVehicle_line4Tram6035() {
        // Tram 6035, 30/12/2026 09:34:13: the GPS came back 754 m behind BusOne, and it was wrong in seven of its nine gaps
        val poses = mutableMapOf("6017" to pose("BusOne Proxy", 45.05680, lastRealLat = 45.04930))
        val back = bus("6017", "4", 45.05000, 7.66000, ageSec = 2L, source = "MaTO Live")
        GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(back), poses, nowMillis)
        val remembered = poses.getValue("6017")
        assertTrue(remembered.busOneGap.distrustedUntilMillis > nowMillis)
        assertEquals(45.05000, gapOfTram6017(gpsAge = 80L, travelling = true, previous = remembered).latitude, 0.0002)

        // The memory survives the following readings
        GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(back.copy(latitude = 45.05050, fetchedAtMillis = nowMillis + 20_000L)), poses, nowMillis + 20_000L)
        assertTrue(poses.getValue("6017").busOneGap.distrustedUntilMillis > nowMillis)

        // Bus 9715: BusOne was 447 m off, but the last fix 761 m. It was still the better of the two
        val better = mutableMapOf("6017" to pose("BusOne Proxy", 45.05402, lastRealLat = 45.04316))
        GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(back), better, nowMillis)
        assertEquals(0L, better.getValue("6017").busOneGap.distrustedUntilMillis)
    }

    @Test
    fun lastRealFixIsRememberedWhileBusOneFillsTheGap() {
        val poses = mutableMapOf("6017" to pose("MaTO Live", 45.05000))
        for ((step, lat) in listOf(45.05100, 45.05200).withIndex()) {
            val at = nowMillis + (step + 1) * 15_000L
            val busOne = bus("6017", "4", lat, 7.66000, ageSec = -15L * (step + 1), source = "BusOne Proxy")
            GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(busOne.copy(fetchedAtMillis = at)), poses, at)
        }
        assertEquals(45.05000, poses.getValue("6017").busOneGap.lastRealLat!!, 0.000001)
    }

    @Test
    fun staleMatoOlderThanDroppedGtt_doesNotPingPongBackAfterBusOneTakesOver_line4Tram8021() {
        // Real case 31/12/2026 15:40:12-15:40:18: GTT had ts=15:39:30, then dropped out while
        // MaTO still held ts=15:39:02 (age 70s <= 75s) 339 m behind BusOne (ts=15:40:07).
        // Poll 1 picked BusOne; 1 s later on the overlay tick prevPose was BusOne Proxy, losing
        // prevRealTs and letting the 71s-old MaTO yank #8021 backwards 339 m before expiring at 75 s.
        val poses = mutableMapOf(
            "8021" to GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = 45.12671,
                lon = 7.71538,
                timestampSeconds = nowSec - 42L,
                observedAtMillis = nowMillis - 4_000L,
                sourceName = "GTT Ufficiale",
            ),
        )
        val staleMato = bus("8021", "4", 45.12671, 7.71538, ageSec = 70L, source = "MaTO Live")
        val aheadBusOne = bus("8021", "4", 45.12812, 7.71156, ageSec = 5L, source = "BusOne Proxy")

        val tick1 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(staleMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(aheadBusOne),
            nowMillis = nowMillis,
            focusLine = "4",
            previousPoses = poses,
        )
        assertEquals("BusOne Proxy", tick1.single().sourceName)
        GttVehicleMergeEngine.evaluateKinematicAnomalies(tick1, poses, nowMillis)

        // Overlay tick 1 s later: MaTO is still 71 s old (<= 75 s), must NOT yank #8021 back
        val tick2 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(staleMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(aheadBusOne),
            nowMillis = nowMillis + 1_000L,
            focusLine = "4",
            previousPoses = poses,
        ).single()
        assertEquals("BusOne Proxy", tick2.sourceName)
        assertEquals(45.12812, tick2.latitude, 0.0001)

        // A genuinely fresh MaTO fix (newer than the dropped GTT fix) still takes over at once
        val freshMato = bus("8021", "4", 45.12830, 7.71110, ageSec = -2L, source = "MaTO Live")
        val tick3 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(freshMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(aheadBusOne),
            nowMillis = nowMillis + 2_000L,
            focusLine = "4",
            previousPoses = poses,
        ).single()
        assertEquals("MaTO Live", tick3.sourceName)
    }

    @Test
    fun stuckBusOne_doesNotYankVehicleBackwardsWhenGttDropsOutOrMatoExpires_line4Tram8020() {
        // Real case 31/12/2026 14:54:39-14:56:10: BusOne stayed frozen at Autostrade Nord (45.11807)
        // for 7 minutes while MaTO+GTT moved 805 m ahead to Stazione Stura (45.12483). When GTT
        // dropped out and MaTO hit 77 s silence (and later expired at 120 s), stuck BusOne must not
        // pull #8020 805 m backwards.
        val lastRealPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = 45.12483,
            lon = 7.71430,
            timestampSeconds = nowSec - 77L,
            observedAtMillis = nowMillis - 26_000L,
            sourceName = "MaTO Live",
        )
        val silentMato = bus("8020", "4", 45.12483, 7.71430, ageSec = 77L, source = "MaTO Live")
        val stuckBusOne = bus("8020", "4", 45.11807, 7.71062, ageSec = 29L, source = "BusOne Proxy")

        // At 77 s with GTT gone: stuck BusOne must not override solo MaTO
        val merged77s = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(silentMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(stuckBusOne),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = mapOf(
                "MaTO Live" to report("MaTO Live", moving = setOf("8020")),
                "BusOne Proxy" to report("BusOne Proxy", stuck = setOf("8020")),
            ),
            previousPoses = mapOf("8020" to lastRealPose),
        ).single()
        assertEquals("MaTO Live", merged77s.sourceName)
        assertEquals(45.12483, merged77s.latitude, 0.0001)

        // At 125 s MaTO expires from MQTT cache, leaving only stuck solo BusOne 805 m behind:
        // evaluateKinematicAnomalies holds the last real position until GPS returns (up to 6 min).
        val poses = mutableMapOf("8020" to lastRealPose)
        val at125s = nowMillis + 48_000L
        val soloBusOne = bus("8020", "4", 45.11807, 7.71062, ageSec = -48L, source = "BusOne Proxy")
            .copy(fetchedAtMillis = at125s)
        val kept = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(soloBusOne),
            kinematicPoses = poses,
            nowMillis = at125s,
            stuckBusOneIds = setOf("8020"),
        ).single()
        assertEquals(45.12483, kept.latitude, 0.0001)
        assertEquals(7.71430, kept.longitude, 0.0001)
        assertEquals("MaTO Live", poses.getValue("8020").sourceName)

        // When MaTO returns 5 min later at Falchera (45.12905), it advances smoothly from 45.12483
        val at306s = nowMillis + 229_000L
        val matoBack = bus("8020", "4", 45.12905, 7.70928, ageSec = -229L, source = "MaTO Live")
            .copy(fetchedAtMillis = at306s)
        val recovered = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(matoBack),
            kinematicPoses = poses,
            nowMillis = at306s,
            stuckBusOneIds = setOf("8020"),
        ).single()
        assertEquals(45.12905, recovered.latitude, 0.0001)
    }

    @Test
    fun stationaryVehicleWithGttDropped_isNotHijackedByBusOneAfter75s_line4Tram9488() {
        // Real case 31/12/2026 15:32:20: tram 9488 stood still at Caio Mario for 3 min, then GTT
        // dropped it while MaTO hit 76 s silence. BusOne must not invent a 434 m departure.
        val silentMato = bus("9488", "4", 45.02411, 7.63692, ageSec = 76L, source = "MaTO Live")
        val syntheticBusOne = bus("9488", "4", 45.02728, 7.64016, ageSec = 8L, source = "BusOne Proxy")
        val prevMatoPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = 45.02411,
            lon = 7.63692,
            timestampSeconds = nowSec - 76L,
            observedAtMillis = nowMillis - 16_000L,
            sourceName = "MaTO Live",
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(silentMato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(syntheticBusOne),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = mapOf(
                "MaTO Live" to report("MaTO Live", stuck = setOf("9488")),
                "BusOne Proxy" to report("BusOne Proxy", moving = setOf("9488")),
            ),
            previousPoses = mapOf("9488" to prevMatoPose),
        ).single()

        assertEquals("MaTO Live", merged.sourceName)
        assertEquals(45.02411, merged.latitude, 0.0001)
    }

    @Test
    fun busOneBarelyMovedFromLastRealFix_isNotFalselyDistrustedForAnHour_line4Tram8018() {
        // Real case 30/12/2026 09:55:22: during a 5-min gap on tram 8018, BusOne stayed 62 m from
        // the last fix while the tram travelled 1,207 m. That is not invented extrapolation, so
        // BusOne must not be distrusted for the next hour when it later tracks 8018 accurately.
        val poses = mutableMapOf("8018" to pose("BusOne Proxy", 45.04944, lastRealLat = 45.05000))
        val realAhead = bus("8018", "4", 45.06085, 7.66000, ageSec = 1L, source = "MaTO Live")
        GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(realAhead), poses, nowMillis)
        assertEquals(0L, poses.getValue("8018").busOneGap.distrustedUntilMillis)
    }

    @Test
    fun busOneSnapbackWithStaleRegressiveTimestamp_isHeldUntilRealGpsReturns_line4Tram8051() {
        // Real case 31/12/2026 15:49:42: during a 5-min GPS blackout, BusOne extrapolated #8051
        // 1.6 km south from Stazione Stura (45.12314, 7.71330, ts=15:44:29) to (45.10986, 7.70524).
        // At 15:49:42 BusOne's extrapolation timed out and snapped back 1,606 m to Stazione Stura
        // with the ancient 294s-old timestamp (ts=15:44:48). 56 s later MaTO returned 207 m ahead.
        val poses = mutableMapOf(
            "8051" to GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = 45.10986,
                lon = 7.70524,
                timestampSeconds = nowSec - 33L,
                observedAtMillis = nowMillis - 30_000L,
                sourceName = "BusOne Proxy",
                busOneGap = GttVehicleMergeEngine.BusOneGap(
                    lastRealLat = 45.12314,
                    lastRealLon = 7.71330,
                    lastRealTimestampSeconds = nowSec - 313L,
                ),
            ),
        )
        val snapbackBusOne = bus("8051", "4", 45.12314, 7.71330, ageSec = 294L, source = "BusOne Proxy")
        val kept = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(snapbackBusOne), poses, nowMillis).single()

        assertEquals(45.10986, kept.latitude, 0.0001)
        assertEquals(7.70524, kept.longitude, 0.0001)

        // 56 s later MaTO returns at (45.10817, 7.70412) — 207 m south of held pose — and takes over smoothly
        val atRecovery = nowMillis + 56_000L
        val matoBack = bus("8051", "4", 45.10817, 7.70412, ageSec = -56L, source = "MaTO Live")
            .copy(fetchedAtMillis = atRecovery)
        val recovered = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(matoBack), poses, atRecovery).single()
        assertEquals("MaTO Live", recovered.sourceName)
        assertEquals(45.10817, recovered.latitude, 0.0001)
    }

    @Test
    fun busOneSnapbackWithFreshSyntheticTimestamp_isHeldAcrossPollsEvenWithStaleGtt_line4Tram8033AndLine68Bus9472() {
        // Real case 31/12/2026 15:12:12-15:14:22 (#8033) and 30/12/2026 11:56:44 (#9472):
        // BusOne extrapolated up to Falchera (45.12899, 7.70739), then snapped back 1,275 m to
        // Autostrade Nord (45.11772, 7.71040) with a fresh synthetic timestamp across polls (on #9472
        // even with a 145 s-old stale GTT entry merged into contributingSources).
        val poses = mutableMapOf(
            "8033" to GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = 45.12899,
                lon = 7.70739,
                timestampSeconds = nowSec - 33L,
                observedAtMillis = nowMillis - 30_000L,
                sourceName = "BusOne Proxy",
                busOneGap = GttVehicleMergeEngine.BusOneGap(
                    lastRealLat = 45.11830,
                    lastRealLon = 7.71083,
                    lastRealTimestampSeconds = nowSec - 197L,
                ),
            ),
        )
        // Poll 1 snapback with stale GTT merged into contributingSources (like #9472)
        val snap1 = bus("8033", "4", 45.11772, 7.71040, ageSec = 0L, source = "BusOne Proxy")
            .copy(contributingSources = setOf("BusOne Proxy", "GTT Ufficiale"))
        val kept1 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(snap1), poses, nowMillis).single()
        assertEquals(45.12899, kept1.latitude, 0.0001)

        // Poll 2 still stuck back near lastRealLat/Lon — must NOT be accepted via nearPrevOutlier
        val atPoll2 = nowMillis + 30_000L
        val snap2 = bus("8033", "4", 45.11766, 7.71036, ageSec = -29L, source = "BusOne Proxy")
            .copy(fetchedAtMillis = atPoll2)
        val kept2 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(snap2), poses, atPoll2).single()
        assertEquals(45.12899, kept2.latitude, 0.0001)

        // MaTO returns at Falchera (39 m from held pose) and takes over immediately on frame 1
        val atRecovery = nowMillis + 130_000L
        val matoBack = bus("8033", "4", 45.12896, 7.70689, ageSec = -130L, source = "MaTO Live")
            .copy(fetchedAtMillis = atRecovery)
        val recovered = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(matoBack), poses, atRecovery).single()
        assertEquals("MaTO Live", recovered.sourceName)
        assertEquals(45.12896, recovered.latitude, 0.0001)

        // Negative check: if BusOne had been WRONG and real MaTO returned back at Autostrade Nord,
        // real GPS wins immediately and distrusts BusOne for 1 hour.
        val wrongPoses = mutableMapOf(
            "8033" to GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = 45.12899,
                lon = 7.70739,
                timestampSeconds = nowSec - 33L,
                observedAtMillis = nowMillis - 30_000L,
                sourceName = "BusOne Proxy",
                busOneGap = GttVehicleMergeEngine.BusOneGap(
                    lastRealLat = 45.11830,
                    lastRealLon = 7.71083,
                    lastRealTimestampSeconds = nowSec - 197L,
                ),
            ),
        )
        val matoAtStart = bus("8033", "4", 45.11830, 7.71083, ageSec = 0L, source = "MaTO Live")
            .copy(contributingSources = setOf("MaTO Live", "BusOne Proxy"))
        val corrected = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(matoAtStart), wrongPoses, nowMillis).single()
        assertEquals(45.11830, corrected.latitude, 0.0001)
        assertTrue(wrongPoses.getValue("8033").busOneGap.distrustedUntilMillis > nowMillis)
    }
}
