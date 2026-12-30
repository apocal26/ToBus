package com.tobus.data.network

import com.tobus.data.model.BusVehicle
import com.tobus.data.model.VehicleStopStatus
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

    @Test
    fun matoCorroboratedByGttAt80Seconds_stillBeatsSyntheticBusOne_line4Tram6017() {
        // Real case 30/12/2026 09:13:34: MaTO (age=80s) merged first with GTT (age=80s, same spot),
        // keeping sourceName="MaTO Live" with "GTT Ufficiale" in contributingSources. Synthetic BusOne
        // (age=1s, 443 m ahead) must NOT beat the GTT-corroborated real GPS position.
        val mato = bus("6017", "4", 45.05000, 7.66000, ageSec = 80L, source = "MaTO Live")
        val gtt = bus("6017", "4", 45.05001, 7.66001, ageSec = 80L, source = "GTT Ufficiale")
        val busOne = bus("6017", "4", 45.05400, 7.66000, ageSec = 1L, source = "BusOne Proxy")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato),
            gttVehicles = listOf(gtt),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
            focusLine = "4",
        ).single()

        assertTrue(merged.sourceName == "MaTO Live" || merged.sourceName == "GTT Ufficiale")
        assertEquals(45.05000, merged.latitude, 0.0002)
    }
}
