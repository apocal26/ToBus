package com.tobus.data.realtime.merge

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Branch-coverage, rule-boundary, pose-fidelity, BusOne-gap, and callback-order tests for
 * [GttVehicleMergeKinematics.evaluateKinematicAnomalies].
 */
class GttVehicleMergeKinematicsTest {

    private val baseLat = 45.0600
    private val baseLon = 7.6600
    private val nowSec = 1_798_620_000L
    private val nowMillis = nowSec * 1000L
    private val metersPerLatDeg = 6_371_000.0 * Math.PI / 180.0

    private fun latNorth(meters: Double): Double = baseLat + meters / metersPerLatDeg

    private fun bus(
        id: String = "6035",
        line: String = "4",
        lat: Double = baseLat,
        lon: Double = baseLon,
        tsSec: Long = nowSec - 5L,
        source: String = "GTT Ufficiale",
        sources: Set<String> = setOf(source),
        fetchedAtMillis: Long = nowMillis,
        hasExplicitTimestamp: Boolean = true,
    ) = BusVehicle(
        entityId = "${source}_${id}_$line",
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = null,
        directionId = null,
        latitude = lat,
        longitude = lon,
        bearing = null,
        speedKmh = null,
        timestampSeconds = tsSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = sources,
        fetchedAtMillis = fetchedAtMillis,
        hasExplicitTimestamp = hasExplicitTimestamp,
    )

    private class RecordingPoseMap(
        private val events: MutableList<String>,
        private val delegate: LinkedHashMap<String, GttVehicleMergeEngine.VehicleKinematicPose> = LinkedHashMap(),
    ) : MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose> by delegate {
        override fun put(
            key: String,
            value: GttVehicleMergeEngine.VehicleKinematicPose,
        ): GttVehicleMergeEngine.VehicleKinematicPose? {
            events.add("POSE_WRITE:$key")
            return delegate.put(key, value)
        }
    }

    @Test
    fun emptyInputAndBlankId_andPruneOver900Boundary() {
        val ttlMs = 20 * 60_000L
        val emptyRunPoses = LinkedHashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
        for (i in 1..905) {
            emptyRunPoses["V$i"] = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 1_500L,
                observedAtMillis = nowMillis - ttlMs - 1_000L,
                sourceName = "GTT Ufficiale",
            )
        }
        val emptyOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = emptyList(),
            kinematicPoses = emptyRunPoses,
            nowMillis = nowMillis,
        )
        assertTrue(emptyOut.isEmpty())
        assertEquals(905, emptyRunPoses.size)

        // Blank vehicleId is skipped, but non-empty input still reaches the >900 prune step.
        val blankOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(bus(id = "   ")),
            kinematicPoses = emptyRunPoses,
            nowMillis = nowMillis,
        )
        assertTrue(blankOut.isEmpty())
        assertEquals(0, emptyRunPoses.size)

        // Boundary 900 vs 901, plus strict '<' on observedAtMillis < nowMillis - 20 min.
        val boundaryPoses = LinkedHashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
        boundaryPoses["EXPIRED"] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 1_500L,
            observedAtMillis = nowMillis - ttlMs - 1L,
            sourceName = "GTT Ufficiale",
        )
        boundaryPoses["EXACT_TTL"] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 1_200L,
            observedAtMillis = nowMillis - ttlMs,
            sourceName = "GTT Ufficiale",
        )
        for (i in 1..898) {
            boundaryPoses["LIVE_$i"] = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "GTT Ufficiale",
            )
        }
        assertEquals(900, boundaryPoses.size)

        // Updating an existing key keeps size == 900 -> no pruning occurs.
        val at900 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(bus(id = "LIVE_1", tsSec = nowSec - 5L)),
            kinematicPoses = boundaryPoses,
            nowMillis = nowMillis,
        )
        assertEquals(1, at900.size)
        assertEquals(900, boundaryPoses.size)
        assertTrue("EXPIRED" in boundaryPoses)
        assertTrue("EXACT_TTL" in boundaryPoses)

        // Adding a 901st key triggers pruning: EXPIRED (< cutoff) removed, EXACT_TTL (== cutoff) kept.
        val at901 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(bus(id = "NEW_901", tsSec = nowSec - 5L)),
            kinematicPoses = boundaryPoses,
            nowMillis = nowMillis,
        )
        assertEquals(1, at901.size)
        assertFalse("EXPIRED" in boundaryPoses)
        assertTrue("EXACT_TTL" in boundaryPoses)
        assertTrue("NEW_901" in boundaryPoses)
        assertEquals(900, boundaryPoses.size)
    }

    @Test
    fun firstSightingAndLineChange_resetsPoseAndBypassesQuarantine() {
        val events = mutableListOf<String>()
        val poses = RecordingPoseMap(events)
        val decisions = mutableListOf<PipelineBusDecision>()
        val quarantines = mutableListOf<Pair<String, String>>()

        // First sighting (prev == null): creates clean new pose, no callbacks.
        val first = bus(id = "6035U", line = "4", lat = latNorth(10.0), tsSec = nowSec - 8L, fetchedAtMillis = nowMillis - 1_000L)
        val firstOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(first),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            onQuarantine = { b, r -> quarantines.add(b.vehicleId to r); events.add("QUARANTINE:$r") },
        )
        assertEquals(listOf(first), firstOut)
        assertTrue(decisions.isEmpty())
        assertTrue(quarantines.isEmpty())
        assertEquals(listOf("POSE_WRITE:6035"), events)
        assertEquals(
            GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(10.0),
                lon = baseLon,
                timestampSeconds = nowSec - 8L,
                observedAtMillis = nowMillis,
                sourceName = "GTT Ufficiale",
                lastPacketFetchedAtMillis = nowMillis - 1_000L,
            ),
            poses["6035"],
        )

        // Line change on a previously quarantined BusOne pose: Rule 1 precedes Rule 2 (quarantine),
        // creates a completely reset pose, and post-loop applies busOneGap computed before the reset.
        val oldGap = GttVehicleMergeEngine.BusOneGap(
            lastRealLat = baseLat,
            lastRealLon = baseLon,
            lastRealTimestampSeconds = nowSec - 60L,
        )
        poses["6035"] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = latNorth(600.0),
            lon = baseLon,
            timestampSeconds = nowSec - 20L,
            observedAtMillis = nowMillis - 20_000L,
            sourceName = "BusOne Proxy",
            strikeCount = 3,
            lastOutlierAtMillis = nowMillis - 15_000L,
            lastOutlierLat = latNorth(1_200.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 15L,
            lastOutlierSourceName = "BusOne Proxy",
            quarantinedUntilMillis = nowMillis + 60_000L,
            lastPacketFetchedAtMillis = nowMillis - 15_000L,
            calmConfirmCount = 1,
            busOneGap = oldGap,
        )
        events.clear()

        val lineChanged = bus(
            id = "6035",
            line = "10",
            lat = latNorth(20.0),
            tsSec = nowSec - 3L,
            source = "MaTO Live",
            fetchedAtMillis = nowMillis,
        )
        val lineChangedOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(lineChanged),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            onQuarantine = { b, r -> quarantines.add(b.vehicleId to r); events.add("QUARANTINE:$r") },
        )
        assertEquals(listOf(lineChanged), lineChangedOut)
        assertTrue(decisions.isEmpty())
        assertTrue(quarantines.isEmpty())
        // First write is Rule 1 new pose; second write is post-loop busOneGap application.
        assertEquals(listOf("POSE_WRITE:6035", "POSE_WRITE:6035"), events)
        assertEquals(
            GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "10",
                lat = latNorth(20.0),
                lon = baseLon,
                timestampSeconds = nowSec - 3L,
                observedAtMillis = nowMillis,
                sourceName = "MaTO Live",
                strikeCount = 0,
                lastOutlierAtMillis = 0L,
                lastOutlierLat = null,
                lastOutlierLon = null,
                lastOutlierTimestampSeconds = 0L,
                lastOutlierSourceName = "",
                quarantinedUntilMillis = 0L,
                lastPacketFetchedAtMillis = nowMillis,
                calmConfirmCount = 0,
                busOneGap = GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = nowMillis + 60 * 60_000L),
            ),
            poses["6035"],
        )

        // Case-insensitive lineCode ("16cs" vs "16CS") is NOT a line change -> enters Rule 2 (quarantine).
        poses["7001"] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "16CS",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 30L,
            observedAtMillis = nowMillis - 30_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 2,
            lastOutlierAtMillis = nowMillis - 10_000L,
            lastOutlierLat = latNorth(500.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 10L,
            lastOutlierSourceName = "GTT Ufficiale",
            quarantinedUntilMillis = nowMillis + 50_000L,
            lastPacketFetchedAtMillis = nowMillis - 10_000L,
        )
        events.clear()
        val sameLineLowercase = bus(
            id = "7001",
            line = "16cs",
            lat = latNorth(500.0),
            tsSec = nowSec - 10L,
            source = "GTT Ufficiale",
            fetchedAtMillis = nowMillis - 10_000L,
        )
        val sameLineOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(sameLineLowercase),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
        )
        assertTrue(sameLineOut.isEmpty())
        assertEquals(listOf("DECISION:QUARANTINE:quarantine_active(50s_left)"), events)
    }

    @Test
    fun quarantine_allFiveSubBranches_andExpiredNeverFallsThrough() {
        // 2a. Independent corroboration lifts quarantine: onDecision BEFORE POSE_WRITE, reset pose.
        // Also verify TripUpdates/Cache do NOT count as independent GPS corroboration.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            val quarantines = mutableListOf<String>()
            val qPose = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "2",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 40L,
                observedAtMillis = nowMillis - 40_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 3,
                lastOutlierAtMillis = nowMillis - 10_000L,
                lastOutlierLat = latNorth(900.0),
                lastOutlierLon = baseLon,
                lastOutlierTimestampSeconds = nowSec - 10L,
                lastOutlierSourceName = "GTT Ufficiale",
                quarantinedUntilMillis = nowMillis + 60_000L,
                lastPacketFetchedAtMillis = nowMillis - 10_000L,
                calmConfirmCount = 1,
            )
            poses["9715"] = qPose
            events.clear()

            // Non-GPS enrichers (TripUpdates, Cache) must NOT corroborate.
            val fakeMulti = bus(
                id = "9715",
                line = "2",
                lat = latNorth(900.0),
                tsSec = nowSec - 10L,
                source = "GTT Ufficiale",
                sources = setOf("GTT Ufficiale", "TripUpdates", "Cache"),
                fetchedAtMillis = nowMillis - 10_000L,
            )
            val blocked = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(fakeMulti),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { _, r -> quarantines.add(r); events.add("QUARANTINE:$r") },
            )
            assertTrue(blocked.isEmpty())
            assertEquals(qPose, poses["9715"])
            assertEquals(listOf("DECISION:QUARANTINE:quarantine_active(60s_left)"), events)

            // Real independent corroboration (MaTO Live + GTT Ufficiale) lifts immediately.
            events.clear()
            decisions.clear()
            val corroborated = bus(
                id = "9715",
                line = "2",
                lat = latNorth(950.0),
                tsSec = nowSec - 2L,
                source = "MaTO Live",
                sources = setOf("MaTO Live", "GTT Ufficiale"),
                fetchedAtMillis = nowMillis,
            )
            val lifted = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(corroborated),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { _, r -> quarantines.add(r); events.add("QUARANTINE:$r") },
            )
            assertEquals(listOf(corroborated), lifted)
            assertTrue(quarantines.isEmpty())
            assertEquals(
                listOf("DECISION:QUARANTINE_LIFT:multi_source_corroborated", "POSE_WRITE:9715"),
                events,
            )
            assertEquals("src=MaTO", decisions.single().detail)
            assertEquals(
                GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = "2",
                    lat = latNorth(950.0),
                    lon = baseLon,
                    timestampSeconds = nowSec - 2L,
                    observedAtMillis = nowMillis,
                    sourceName = "MaTO Live",
                    lastPacketFetchedAtMillis = nowMillis,
                ),
                poses["9715"],
            )
        }

        // 2b. Unchanged cached packet in quarantine (both fetchedAt match and timestamp+<25s match),
        // even after quarantine timer expired -> NO pose write, stays hidden, never falls through to Rule 5!
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            // Fallback lastRef* when lastOutlierLat == null and lastOutlierAtMillis == 0L.
            val expiredPoseNoOutlier = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "2",
                lat = latNorth(200.0),
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 2,
                quarantinedUntilMillis = nowMillis - 5_000L, // expired!
                lastPacketFetchedAtMillis = nowMillis - 10_000L,
            )
            poses["9715"] = expiredPoseNoOutlier
            events.clear()

            // Trigger 1: fetchedAtMillis match
            val sameFetched = bus(
                id = "9715",
                line = "2",
                lat = latNorth(201.0), // < 1.5 m from lastRefLat (prev.lat)
                tsSec = nowSec - 2L,
                fetchedAtMillis = nowMillis - 10_000L,
            )
            val out1 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(sameFetched),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            )
            assertTrue(out1.isEmpty())
            assertEquals(expiredPoseNoOutlier, poses["9715"])
            assertEquals(listOf("DECISION:QUARANTINE:quarantine_active(0s_left)"), events)
            assertEquals("src=GTT strikes=2", decisions.single().detail)

            // Trigger 2: different fetchedAtMillis, same timestampSeconds == lastRefTs and elapsed < 25s
            events.clear()
            decisions.clear()
            val sameTsRecent = bus(
                id = "9715",
                line = "2",
                lat = latNorth(200.5),
                tsSec = nowSec - 10L,
                fetchedAtMillis = nowMillis,
            )
            val out2 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(sameTsRecent),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            )
            assertTrue(out2.isEmpty())
            assertEquals(expiredPoseNoOutlier, poses["9715"])
            assertEquals(listOf("DECISION:QUARANTINE:quarantine_active(0s_left)"), events)
        }

        // 2c. Step runaway in quarantine: onDecision -> prev.copy, backoff up to 4x, strike cap 20, NO onQuarantine.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            val quarantines = mutableListOf<String>()
            val qPose = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "2",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 50L,
                observedAtMillis = nowMillis - 50_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 20, // stays capped at 20, backoffFactor = 4 -> 300s
                lastOutlierAtMillis = nowMillis - 10_000L,
                lastOutlierLat = latNorth(1_000.0),
                lastOutlierLon = baseLon,
                lastOutlierTimestampSeconds = nowSec - 10L,
                lastOutlierSourceName = "GTT Ufficiale",
                quarantinedUntilMillis = nowMillis + 20_000L,
                lastPacketFetchedAtMillis = nowMillis - 10_000L,
                calmConfirmCount = 1,
            )
            poses["9715"] = qPose
            events.clear()

            // stepDistM = 400 m in 10 s -> 144 km/h > 110 and 400 > minRunawayDistM (235 m)
            val runaway = bus(
                id = "9715",
                line = "2",
                lat = latNorth(1_400.0),
                tsSec = nowSec,
                source = "GTT Ufficiale",
                fetchedAtMillis = nowMillis,
            )
            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(runaway),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { _, r -> quarantines.add(r); events.add("QUARANTINE:$r") },
            )
            assertTrue(out.isEmpty())
            assertTrue(quarantines.isEmpty())
            assertEquals(
                listOf("DECISION:QUARANTINE:quarantine_active(300s_left)", "POSE_WRITE:9715"),
                events,
            )
            assertEquals("src=GTT strikes=20 step=400m/10s(144kmh)", decisions.single().detail)
            assertEquals(
                qPose.copy(
                    strikeCount = 20,
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = latNorth(1_400.0),
                    lastOutlierLon = baseLon,
                    lastOutlierTimestampSeconds = nowSec,
                    lastOutlierSourceName = "GTT Ufficiale",
                    quarantinedUntilMillis = nowMillis + 75_000L * 4L,
                    lastPacketFetchedAtMillis = nowMillis,
                    calmConfirmCount = 0,
                ),
                poses["9715"],
            )
        }

        // 2e + 2d. Waiting calm even when timer expired (elapsed < 2.5s, speed 95..110 km/h, or strikes >= 3 with 1 calm),
        // then calm lift (quarantine_expired_calm AND coherent_with_outlier).
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            // Expired timer, elapsed = 2_000 ms (< 2_500 ms -> isCalmStep == false) -> stays quarantined, never falls through.
            val expiredFastPoll = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "2",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 90L,
                observedAtMillis = nowMillis - 90_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 2,
                lastOutlierAtMillis = nowMillis - 2_000L,
                lastOutlierLat = latNorth(500.0),
                lastOutlierLon = baseLon,
                lastOutlierTimestampSeconds = nowSec - 2L,
                lastOutlierSourceName = "GTT Ufficiale",
                quarantinedUntilMillis = nowMillis - 1_000L,
                lastPacketFetchedAtMillis = nowMillis - 2_000L,
                calmConfirmCount = 0,
            )
            poses["9715"] = expiredFastPoll
            events.clear()

            val shortStep = bus(
                id = "9715",
                line = "2",
                lat = latNorth(510.0),
                tsSec = nowSec,
                fetchedAtMillis = nowMillis,
            )
            val wait1 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(shortStep),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            )
            assertTrue(wait1.isEmpty())
            assertEquals(
                listOf("DECISION:QUARANTINE:quarantine_active(0s_left)", "POSE_WRITE:9715"),
                events,
            )
            assertEquals("src=GTT strikes=2 calm=0", decisions.single().detail)
            assertEquals(
                expiredFastPoll.copy(
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = latNorth(510.0),
                    lastOutlierLon = baseLon,
                    lastOutlierTimestampSeconds = nowSec,
                    lastOutlierSourceName = "GTT Ufficiale",
                    lastPacketFetchedAtMillis = nowMillis,
                    calmConfirmCount = 0,
                ),
                poses["9715"],
            )

            // Expired timer, strikes >= 3: 1st calm step stays quarantined (calm=1), 2nd calm step lifts (quarantine_expired_calm).
            val t1 = nowMillis + 10_000L
            val s3Pose = expiredFastPoll.copy(
                strikeCount = 3,
                lastOutlierAtMillis = nowMillis,
                lastOutlierLat = latNorth(510.0),
                lastOutlierTimestampSeconds = nowSec,
                quarantinedUntilMillis = nowMillis, // expired at t1
                calmConfirmCount = 0,
            )
            poses["9716"] = s3Pose
            events.clear()
            decisions.clear()
            // 100.8 km/h (280 m in 10 s): neither runaway (<= 110) nor calm (> 95) -> calm stays 0.
            val mediumFast = bus(
                id = "9716",
                line = "2",
                lat = latNorth(790.0),
                tsSec = nowSec + 10L,
                fetchedAtMillis = t1,
            )
            assertTrue(
                GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                    vehicles = listOf(mediumFast),
                    kinematicPoses = poses,
                    nowMillis = t1,
                    onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                ).isEmpty(),
            )
            assertEquals("src=GTT strikes=3 calm=0", decisions.single().detail)

            val t2 = t1 + 10_000L
            events.clear()
            decisions.clear()
            val calm1 = bus(id = "9716", line = "2", lat = latNorth(820.0), tsSec = nowSec + 20L, fetchedAtMillis = t2)
            assertTrue(
                GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                    vehicles = listOf(calm1),
                    kinematicPoses = poses,
                    nowMillis = t2,
                    onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                ).isEmpty(),
            )
            assertEquals("src=GTT strikes=3 calm=1", decisions.single().detail)

            val t3 = t2 + 10_000L
            events.clear()
            decisions.clear()
            val calm2 = bus(id = "9716", line = "2", lat = latNorth(850.0), tsSec = nowSec + 30L, fetchedAtMillis = t3)
            val liftedExpired = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(calm2),
                kinematicPoses = poses,
                nowMillis = t3,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            )
            assertEquals(listOf(calm2), liftedExpired)
            assertEquals(
                listOf("DECISION:QUARANTINE_LIFT:quarantine_expired_calm", "POSE_WRITE:9716"),
                events,
            )
            assertEquals("src=GTT calm=2", decisions.single().detail)
            // Probation pose is a brand-new pose with strikeCount=1, lastOutlierAtMillis=t3, outlier coords cleared.
            assertEquals(
                GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = "2",
                    lat = latNorth(850.0),
                    lon = baseLon,
                    timestampSeconds = nowSec + 30L,
                    observedAtMillis = t3,
                    sourceName = "GTT Ufficiale",
                    strikeCount = 1,
                    lastOutlierAtMillis = t3,
                    lastPacketFetchedAtMillis = t3,
                    calmConfirmCount = 0,
                ),
                poses["9716"],
            )

            // Early lift before expiry: strikeCount < 3, nextCalmCount >= 2, stepDistM <= 90 m -> coherent_with_outlier.
            poses["9717"] = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "2",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 30L,
                observedAtMillis = nowMillis - 30_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 2,
                lastOutlierAtMillis = nowMillis - 5_000L,
                lastOutlierLat = latNorth(600.0),
                lastOutlierLon = baseLon,
                lastOutlierTimestampSeconds = nowSec - 5L,
                lastOutlierSourceName = "GTT Ufficiale",
                quarantinedUntilMillis = nowMillis + 60_000L, // NOT expired
                lastPacketFetchedAtMillis = nowMillis - 5_000L,
                calmConfirmCount = 1,
            )
            events.clear()
            decisions.clear()
            val coherent = bus(id = "9717", line = "2", lat = latNorth(680.0), tsSec = nowSec, fetchedAtMillis = nowMillis)
            val liftedEarly = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(coherent),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
            )
            assertEquals(listOf(coherent), liftedEarly)
            assertEquals(
                listOf("DECISION:QUARANTINE_LIFT:coherent_with_outlier", "POSE_WRITE:9717"),
                events,
            )
            assertEquals("src=GTT calm=2", decisions.single().detail)
        }
    }

    @Test
    fun stuckBusOne_holdsPrevTimestamp_preservesBusOneGap_andBoundaries() {
        val prevGap = GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = nowMillis + 10_000L)
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = latNorth(805.0),
            lon = baseLon,
            timestampSeconds = nowSec - 120L,
            observedAtMillis = nowMillis - 120_000L,
            sourceName = "MaTO Live",
            busOneGap = prevGap,
        )

        // Positive case: stuck BusOne >300 m behind real GPS -> held with prev.timestampSeconds,
        // NO pose write, busOneGap replaced with prev.busOneGap (does NOT record lastRealLat/Lon).
        val events = mutableListOf<String>()
        val poses = RecordingPoseMap(events)
        poses["8020"] = prevPose
        events.clear()

        val stuckBus = bus(
            id = "8020",
            line = "4",
            lat = baseLat,
            tsSec = nowSec - 5L, // newer than prev.timestampSeconds -> must still output prev.timestampSeconds!
            source = "BusOne Proxy",
            fetchedAtMillis = nowMillis,
        )
        val heldOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(stuckBus),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            stuckBusOneIds = setOf("8020"),
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(
            listOf(
                stuckBus.copy(
                    latitude = prevPose.lat,
                    longitude = prevPose.lon,
                    timestampSeconds = prevPose.timestampSeconds,
                ),
            ),
            heldOut,
        )
        assertEquals(prevPose, poses["8020"])
        assertTrue(events.isEmpty())

        // Boundary 1: distM <= 300 m -> Rule 3 declines, falls through to Rule 6 (plausible), records lastReal in busOneGap.
        val posesDist = linkedMapOf("8020" to prevPose)
        val closeBus = stuckBus.copy(latitude = latNorth(506.0)) // 299 m <= 300 m
        val closeOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(closeBus),
            kinematicPoses = posesDist,
            nowMillis = nowMillis,
            stuckBusOneIds = setOf("8020"),
        )
        assertEquals(listOf(closeBus), closeOut)
        assertEquals(prevPose.lat, posesDist["8020"]!!.busOneGap.lastRealLat)
        assertEquals(prevPose.timestampSeconds, posesDist["8020"]!!.busOneGap.lastRealTimestampSeconds)

        // Boundary 2: prev age == 361 s (> MAX_VEHICLE_ZOMBIE_AGE_SECONDS) -> Rule 3 declines.
        val stalePrev = prevPose.copy(timestampSeconds = nowSec - 361L, observedAtMillis = nowMillis - 361_000L)
        val posesAge = linkedMapOf("8020" to stalePrev)
        val ageOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(stuckBus),
            kinematicPoses = posesAge,
            nowMillis = nowMillis,
            stuckBusOneIds = setOf("8020"),
        )
        assertEquals(listOf(stuckBus), ageOut)
        assertEquals(stalePrev.lat, posesAge["8020"]!!.busOneGap.lastRealLat)

        // Boundary 3: independent corroboration -> Rule 3 declines.
        val posesCorr = linkedMapOf("8020" to prevPose)
        val corrBus = stuckBus.copy(contributingSources = setOf("BusOne Proxy", "GTT Ufficiale"))
        val corrOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(corrBus),
            kinematicPoses = posesCorr,
            nowMillis = nowMillis,
            stuckBusOneIds = setOf("8020"),
        )
        assertEquals(listOf(corrBus), corrOut)
        assertEquals(prevPose.lat, posesCorr["8020"]!!.busOneGap.lastRealLat)

        // Boundary 4: not in stuckBusOneIds -> Rule 3 declines.
        val posesNotStuck = linkedMapOf("8020" to prevPose)
        val notStuckOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(stuckBus),
            kinematicPoses = posesNotStuck,
            nowMillis = nowMillis,
            stuckBusOneIds = emptySet(),
        )
        assertEquals(listOf(stuckBus), notStuckOut)
        assertEquals(prevPose.lat, posesNotStuck["8020"]!!.busOneGap.lastRealLat)
    }

    @Test
    fun busOneSnapback_bothTriggers_minOfFallback_andBoundaries() {
        val gap = GttVehicleMergeEngine.BusOneGap(
            lastRealLat = baseLat,
            lastRealLon = baseLon,
            lastRealTimestampSeconds = nowSec - 200L,
        )
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = latNorth(1_275.0),
            lon = baseLon,
            timestampSeconds = nowSec - 15L,
            observedAtMillis = nowMillis - 15_000L,
            sourceName = "BusOne Proxy",
            busOneGap = gap,
        )

        // Trigger 1a (snappedBackToLastReal): bus.ts > 0 and < prev.ts -> minOf picks bus.ts, NO pose write.
        val events = mutableListOf<String>()
        val poses = RecordingPoseMap(events)
        poses["8033"] = prevPose
        events.clear()

        val snapWithTs = bus(
            id = "8033",
            line = "4",
            lat = latNorth(100.0), // <= 150 m from lastReal, 1175 m from prev
            tsSec = nowSec - 200L,
            source = "BusOne Proxy",
            fetchedAtMillis = nowMillis,
        )
        val out1 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(snapWithTs),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(
            listOf(
                snapWithTs.copy(
                    latitude = prevPose.lat,
                    longitude = prevPose.lon,
                    timestampSeconds = snapWithTs.timestampSeconds, // minOf(prev, bus) = bus
                ),
            ),
            out1,
        )
        assertEquals(prevPose, poses["8033"])
        assertTrue(events.isEmpty())

        // Trigger 1b (snappedBackToLastReal) with bus.ts == 0L -> fallback ?: prev.timestampSeconds!
        val snapZeroTs = snapWithTs.copy(timestampSeconds = 0L, hasExplicitTimestamp = false)
        val outZero = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(snapZeroTs),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(
            listOf(
                snapZeroTs.copy(
                    latitude = prevPose.lat,
                    longitude = prevPose.lon,
                    timestampSeconds = prevPose.timestampSeconds,
                ),
            ),
            outZero,
        )
        assertEquals(prevPose, poses["8033"])
        assertTrue(events.isEmpty())

        // Trigger 2 (staleTimestampRegression) without lastRealLat: bus.ts < prev.ts - 60 and 75 < age <= 360.
        val noLastRealPose = prevPose.copy(busOneGap = GttVehicleMergeEngine.BusOneGap())
        val regPoses = RecordingPoseMap(events)
        regPoses["8051"] = noLastRealPose
        events.clear()
        val regBus = bus(
            id = "8051",
            line = "4",
            lat = latNorth(500.0), // 775 m from prev
            tsSec = nowSec - 120L, // prev.ts - 105 (< prev.ts - 60), age = 120 in (75..360]
            source = "BusOne Proxy",
            fetchedAtMillis = nowMillis,
        )
        val regOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(regBus),
            kinematicPoses = regPoses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(
            listOf(
                regBus.copy(
                    latitude = noLastRealPose.lat,
                    longitude = noLastRealPose.lon,
                    timestampSeconds = regBus.timestampSeconds,
                ),
            ),
            regOut,
        )
        assertEquals(noLastRealPose, regPoses["8051"])
        assertTrue(events.isEmpty())

        // Boundaries where Rule 4 declines:
        // (a) bus.ts == prev.ts - 60 (not strictly '<') -> falls through to Rule 6 (lagSec=60, 775m -> 46.5 km/h plausible)
        val boundaryEq60Poses = linkedMapOf("8051" to noLastRealPose)
        val eq60Bus = regBus.copy(timestampSeconds = noLastRealPose.timestampSeconds - 60L) // age = 75, drop = 60
        val eq60Out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(eq60Bus),
            kinematicPoses = boundaryEq60Poses,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(eq60Bus), eq60Out)
        assertEquals(eq60Bus.latitude, boundaryEq60Poses["8051"]!!.lat, 1e-9)

        // (b) age == 75 s (not strictly '> 75') -> falls through even with drop > 60
        val prevFreshTs = noLastRealPose.copy(timestampSeconds = nowSec - 10L)
        val boundaryAge75Poses = linkedMapOf("8051" to prevFreshTs)
        val age75Bus = regBus.copy(timestampSeconds = nowSec - 75L) // drop = 65 > 60, age = 75 (not > 75)
        val age75Out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(age75Bus),
            kinematicPoses = boundaryAge75Poses,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(age75Bus), age75Out)
        assertEquals(age75Bus.latitude, boundaryAge75Poses["8051"]!!.lat, 1e-9)

        // (c) age == 361 s (> 360) -> falls through
        val boundaryAge361Poses = linkedMapOf("8051" to noLastRealPose)
        val age361Bus = regBus.copy(timestampSeconds = nowSec - 361L)
        val age361Out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(age361Bus),
            kinematicPoses = boundaryAge361Poses,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(age361Bus), age361Out)
        assertEquals(age361Bus.latitude, boundaryAge361Poses["8051"]!!.lat, 1e-9)

        // (d) distToLastReal == 160 m (> 150 m) with fresh synthetic ts -> snappedBackToLastReal false, falls through to HOLD
        val boundaryDistPoses = linkedMapOf("8033" to prevPose)
        val farFromLastReal = snapWithTs.copy(latitude = latNorth(160.0), timestampSeconds = nowSec - 5L)
        val farDecisions = mutableListOf<PipelineBusDecision>()
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(farFromLastReal),
            kinematicPoses = boundaryDistPoses,
            nowMillis = nowMillis,
            onDecision = { farDecisions.add(it) },
        )
        assertEquals(1, farDecisions.size)
        assertEquals("HOLD", farDecisions.single().action)
    }

    @Test
    fun unchangedNormalPacket_doesNotUpdatePose_andBoundaryToPlausible() {
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 30L,
            observedAtMillis = nowMillis - 30_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 0,
            lastPacketFetchedAtMillis = nowMillis - 30_000L,
        )
        val events = mutableListOf<String>()
        val poses = RecordingPoseMap(events)
        poses["6035"] = prevPose
        events.clear()

        // Positive case: dist < 1.5 m, strikeCount == 0, same source (case-insensitive), matching fetchedAtMillis > 0.
        val unchanged = bus(
            id = "6035",
            line = "4",
            lat = latNorth(1.0),
            tsSec = nowSec - 30L,
            source = "gtt ufficiale",
            fetchedAtMillis = nowMillis - 30_000L,
        )
        val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(unchanged),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(listOf(unchanged), out)
        assertEquals(prevPose, poses["6035"])
        assertTrue(events.isEmpty())

        // Boundary 1: strikeCount == 1 -> Rule 5 declines, Rule 6 updates pose and decays strike after >90s.
        val strikePoses = linkedMapOf(
            "6035" to prevPose.copy(
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 90_001L,
            ),
        )
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(unchanged),
            kinematicPoses = strikePoses,
            nowMillis = nowMillis,
        )
        assertEquals(nowMillis, strikePoses["6035"]!!.observedAtMillis)
        assertEquals(0, strikePoses["6035"]!!.strikeCount)

        // Boundary 2: different fetchedAtMillis -> Rule 5 declines, Rule 6 updates observedAtMillis.
        val freshFetchedPoses = linkedMapOf("6035" to prevPose)
        val newFetched = unchanged.copy(fetchedAtMillis = nowMillis)
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(newFetched),
            kinematicPoses = freshFetchedPoses,
            nowMillis = nowMillis,
        )
        assertEquals(nowMillis, freshFetchedPoses["6035"]!!.observedAtMillis)
        assertEquals(nowMillis, freshFetchedPoses["6035"]!!.lastPacketFetchedAtMillis)

        // Boundary 3: different sourceName at 0 m -> Rule 5 declines, Rule 6 updates sourceName.
        val diffSrcPoses = linkedMapOf("6035" to prevPose)
        val matoSameSpot = unchanged.copy(sourceName = "MaTO Live", contributingSources = setOf("MaTO Live"))
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(matoSameSpot),
            kinematicPoses = diffSrcPoses,
            nowMillis = nowMillis,
        )
        assertEquals("MaTO Live", diffSrcPoses["6035"]!!.sourceName)
        assertEquals(nowMillis, diffSrcPoses["6035"]!!.observedAtMillis)
    }

    @Test
    fun plausibleMovement_decaysStrikesAt90sBoundary_andJumpBoundary() {
        // Exact 90_000 ms keeps strikeCount (strict '>'); 90_001 ms decays strikeCount to 0.
        // Also verifies new pose resets lastOutlierLat/Lon/Ts/SourceName and calmConfirmCount.
        val basePrev = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 10L,
            observedAtMillis = nowMillis - 10_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 1,
            lastOutlierAtMillis = nowMillis - 90_000L,
            lastOutlierLat = latNorth(900.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 90L,
            lastOutlierSourceName = "GTT Ufficiale",
            calmConfirmCount = 2,
            lastPacketFetchedAtMillis = nowMillis - 10_000L,
        )
        val move = bus(id = "6035", line = "4", lat = latNorth(50.0), tsSec = nowSec, fetchedAtMillis = nowMillis)

        val posesAt90s = linkedMapOf("6035" to basePrev)
        val out90s = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(move),
            kinematicPoses = posesAt90s,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(move), out90s)
        assertEquals(
            GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(50.0),
                lon = baseLon,
                timestampSeconds = nowSec,
                observedAtMillis = nowMillis,
                sourceName = "GTT Ufficiale",
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 90_000L,
                lastPacketFetchedAtMillis = nowMillis,
            ),
            posesAt90s["6035"],
        )

        val posesAfter90s = linkedMapOf("6035" to basePrev.copy(lastOutlierAtMillis = nowMillis - 90_001L))
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(move),
            kinematicPoses = posesAfter90s,
            nowMillis = nowMillis,
        )
        assertEquals(0, posesAfter90s["6035"]!!.strikeCount)
        assertEquals(nowMillis - 90_001L, posesAfter90s["6035"]!!.lastOutlierAtMillis)

        // Jump boundary: dtSec == 121 (outside 1..120) accepts even a huge jump; dtSec == 10 triggers impossible jump.
        val posesDt121 = linkedMapOf(
            "6035" to basePrev.copy(
                strikeCount = 0,
                timestampSeconds = nowSec - 121L,
                observedAtMillis = nowMillis - 121_000L,
            ),
        )
        val hugeJump = bus(id = "6035", line = "4", lat = latNorth(8_000.0), tsSec = nowSec, fetchedAtMillis = nowMillis)
        val decisions121 = mutableListOf<PipelineBusDecision>()
        val out121 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(hugeJump),
            kinematicPoses = posesDt121,
            nowMillis = nowMillis,
            onDecision = { decisions121.add(it) },
        )
        assertEquals(listOf(hugeJump), out121)
        assertTrue(decisions121.isEmpty())

        val posesDt10 = linkedMapOf(
            "6035" to basePrev.copy(
                strikeCount = 0,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
            ),
        )
        // 400 m in 10 s -> 144 km/h > 135 and 400 > (85 + 150 = 235) -> impossible jump -> HOLD.
        val fastJump = bus(id = "6035", line = "4", lat = latNorth(400.0), tsSec = nowSec, fetchedAtMillis = nowMillis)
        val decisions10 = mutableListOf<PipelineBusDecision>()
        GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(fastJump),
            kinematicPoses = posesDt10,
            nowMillis = nowMillis,
            onDecision = { decisions10.add(it) },
        )
        assertEquals(1, decisions10.size)
        assertEquals("HOLD", decisions10.single().action)
    }

    @Test
    fun duplicateCachedOutlier_holdsMaxOfTs_noPoseWrite_andBeatsCorroboration() {
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 10L,
            observedAtMillis = nowMillis - 10_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 1,
            lastOutlierAtMillis = nowMillis - 5_000L,
            lastOutlierLat = latNorth(600.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 5L,
            lastOutlierSourceName = "GTT Ufficiale",
            lastPacketFetchedAtMillis = nowMillis - 5_000L,
        )

        // Sub-trigger 1 (fetchedAt match) + Rule 7 beats Rule 8 even when independently corroborated!
        val events = mutableListOf<String>()
        val poses = RecordingPoseMap(events)
        poses["6035"] = prevPose
        events.clear()

        val dupCorroborated = bus(
            id = "6035",
            line = "4",
            lat = latNorth(602.0), // 2 m < 5 m from lastOutlierLat
            tsSec = nowSec - 2L, // > prev.ts -> maxOf selects bus.ts
            source = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale", "MaTO Live"),
            fetchedAtMillis = nowMillis - 5_000L,
        )
        val out1 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(dupCorroborated),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(
            listOf(
                dupCorroborated.copy(
                    latitude = prevPose.lat,
                    longitude = prevPose.lon,
                    timestampSeconds = dupCorroborated.timestampSeconds, // maxOf(nowSec-10, nowSec-2)
                ),
            ),
            out1,
        )
        assertEquals(prevPose, poses["6035"])
        assertTrue(events.isEmpty())

        // Sub-trigger 2 (same timestampSeconds == lastOutlierTimestampSeconds, different fetchedAt)
        val dupByTs = dupCorroborated.copy(
            timestampSeconds = nowSec - 5L,
            fetchedAtMillis = nowMillis,
            contributingSources = setOf("GTT Ufficiale"),
        )
        val out2 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(dupByTs),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(prevPose.lat, out2.single().latitude, 1e-9)
        assertEquals(nowSec - 5L, out2.single().timestampSeconds)
        assertEquals(prevPose, poses["6035"])
        assertTrue(events.isEmpty())

        // Sub-trigger 3 (elapsed < 4_000 ms, different fetchedAt & ts)
        val recentOutlierPose = prevPose.copy(lastOutlierAtMillis = nowMillis - 3_999L)
        poses["6035"] = recentOutlierPose
        events.clear()
        val dupByTime = dupByTs.copy(timestampSeconds = nowSec - 15L) // < prev.ts -> maxOf selects prev.ts!
        val out3 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(dupByTime),
            kinematicPoses = poses,
            nowMillis = nowMillis,
            onDecision = { events.add("DECISION:${it.action}") },
        )
        assertEquals(recentOutlierPose.timestampSeconds, out3.single().timestampSeconds)
        assertEquals(recentOutlierPose, poses["6035"])
        assertTrue(events.isEmpty())

        // Boundary Rule 7 -> Rule 9: elapsed == 4_000 ms (not < 4_000) with distinct fetchedAt & ts -> Rule 7 declines,
        // Rule 9 (coherent catch-up, 4_000 ms in 4_000..65_000) accepts!
        val at4sPoses = linkedMapOf("6035" to prevPose.copy(lastOutlierAtMillis = nowMillis - 4_000L))
        val after4s = dupByTs.copy(timestampSeconds = nowSec - 1L, fetchedAtMillis = nowMillis)
        val out4s = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(after4s),
            kinematicPoses = at4sPoses,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(after4s), out4s)
        assertEquals(after4s.latitude, at4sPoses["6035"]!!.lat, 1e-9)
        assertEquals(0, at4sPoses["6035"]!!.strikeCount)
    }

    @Test
    fun corroboratedJump_acceptsUpTo350Kmh_andFallsThroughAbove350Kmh() {
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 10L,
            observedAtMillis = nowMillis - 10_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 1,
            lastOutlierAtMillis = nowMillis - 20_000L,
            lastOutlierLat = latNorth(100.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 20L,
            lastOutlierSourceName = "GTT Ufficiale",
        )

        // Positive case 1: MaTO + GTT, 800 m in 10 s -> 288 km/h (<= 350) -> accepted with reset new pose.
        val poses1 = linkedMapOf("6035" to prevPose)
        val corrMatoGtt = bus(
            id = "6035",
            line = "4",
            lat = latNorth(800.0),
            tsSec = nowSec,
            source = "MaTO Live",
            sources = setOf("MaTO Live", "GTT Ufficiale"),
            fetchedAtMillis = nowMillis,
        )
        val decisions1 = mutableListOf<PipelineBusDecision>()
        val out1 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(corrMatoGtt),
            kinematicPoses = poses1,
            nowMillis = nowMillis,
            onDecision = { decisions1.add(it) },
        )
        assertEquals(listOf(corrMatoGtt), out1)
        assertTrue(decisions1.isEmpty())
        assertEquals(
            GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(800.0),
                lon = baseLon,
                timestampSeconds = nowSec,
                observedAtMillis = nowMillis,
                sourceName = "MaTO Live",
                lastPacketFetchedAtMillis = nowMillis,
            ),
            poses1["6035"],
        )

        // Positive case 2: GTT + BusOne (no MaTO), 800 m in 10 s -> also independently corroborated.
        val poses2 = linkedMapOf("6035" to prevPose)
        val corrGttBusOne = corrMatoGtt.copy(
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale", "BusOne Proxy"),
        )
        val out2 = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(corrGttBusOne),
            kinematicPoses = poses2,
            nowMillis = nowMillis,
        )
        assertEquals(listOf(corrGttBusOne), out2)
        assertEquals(0, poses2["6035"]!!.strikeCount)

        // Boundary > 350 km/h (1200 m in 10 s = 432 km/h):
        // (a) With strikeCount == 0 -> skips Rule 8, skips Rule 9, skips Rule 10 (!isExtremeSoloWarp), hits Rule 11 HOLD!
        val posesHold = linkedMapOf("6035" to prevPose.copy(strikeCount = 0, lastOutlierAtMillis = 0L, lastOutlierLat = null))
        val superFast = corrMatoGtt.copy(latitude = latNorth(1_200.0))
        val holdDecisions = mutableListOf<PipelineBusDecision>()
        val holdOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(superFast),
            kinematicPoses = posesHold,
            nowMillis = nowMillis,
            onDecision = { holdDecisions.add(it) },
        )
        assertEquals(1, holdDecisions.size)
        assertEquals("HOLD", holdDecisions.single().action)
        assertEquals(prevPose.lat, holdOut.single().latitude, 1e-9)

        // (b) With strikeCount == 1 and nearPrevOutlier == true -> skips Rule 8 (> 350 km/h), accepted by Rule 9!
        val posesCatchUp = linkedMapOf(
            "6035" to prevPose.copy(
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 5_000L,
                lastOutlierLat = latNorth(1_150.0),
                lastOutlierLon = baseLon,
            ),
        )
        val catchUpDecisions = mutableListOf<PipelineBusDecision>()
        val catchUpOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(superFast),
            kinematicPoses = posesCatchUp,
            nowMillis = nowMillis,
            onDecision = { catchUpDecisions.add(it) },
        )
        assertEquals(listOf(superFast), catchUpOut)
        assertTrue(catchUpDecisions.isEmpty())
        assertEquals(0, posesCatchUp["6035"]!!.strikeCount)
    }

    @Test
    fun coherentCatchUp_acceptsWithinWindow_andBoundariesToQuarantine() {
        val basePrev = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = baseLat,
            lon = baseLon,
            timestampSeconds = nowSec - 10L,
            observedAtMillis = nowMillis - 10_000L,
            sourceName = "GTT Ufficiale",
            strikeCount = 1,
            lastOutlierAtMillis = nowMillis - 10_000L,
            lastOutlierLat = latNorth(600.0),
            lastOutlierLon = baseLon,
            lastOutlierTimestampSeconds = nowSec - 10L,
            lastOutlierSourceName = "GTT Ufficiale",
            lastPacketFetchedAtMillis = nowMillis - 10_000L,
        )

        // Positive case: 80 m from lastOutlier in 10 s (28.8 km/h <= 95), not extreme solo warp -> accepted with reset pose.
        val okPoses = linkedMapOf("6035" to basePrev)
        val okBus = bus(id = "6035", line = "4", lat = latNorth(680.0), tsSec = nowSec, fetchedAtMillis = nowMillis)
        val okDecisions = mutableListOf<PipelineBusDecision>()
        val okOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(okBus),
            kinematicPoses = okPoses,
            nowMillis = nowMillis,
            onDecision = { okDecisions.add(it) },
        )
        assertEquals(listOf(okBus), okOut)
        assertTrue(okDecisions.isEmpty())
        assertEquals(
            GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(680.0),
                lon = baseLon,
                timestampSeconds = nowSec,
                observedAtMillis = nowMillis,
                sourceName = "GTT Ufficiale",
                lastPacketFetchedAtMillis = nowMillis,
            ),
            okPoses["6035"],
        )

        // Boundary 1: nearPrevOutlier == true AND strikeCount == 1, BUT isExtremeSoloWarp == true
        // (2050 m in 10 s = 738 km/h, same source) -> Rule 9 declines, Rule 10 quarantines with extreme_solo_warp!
        val warpPoses = linkedMapOf(
            "6035" to basePrev.copy(
                lastOutlierAtMillis = nowMillis - 5_000L,
                lastOutlierLat = latNorth(2_000.0),
            ),
        )
        val warpBus = bus(id = "6035", line = "4", lat = latNorth(2_050.0), tsSec = nowSec, fetchedAtMillis = nowMillis)
        val warpDecisions = mutableListOf<PipelineBusDecision>()
        val warpOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(warpBus),
            kinematicPoses = warpPoses,
            nowMillis = nowMillis,
            onDecision = { warpDecisions.add(it) },
        )
        assertTrue(warpOut.isEmpty())
        assertEquals("QUARANTINE", warpDecisions.single().action)
        assertEquals("extreme_solo_warp", warpDecisions.single().reason)

        // Boundary 2: outlierElapsedMs == 65_001 ms (outside 4_000..65_000, still <= 90_000) -> Rule 10 (kinematic_2_strikes).
        val latePoses = linkedMapOf("6035" to basePrev.copy(lastOutlierAtMillis = nowMillis - 65_001L))
        val lateDecisions = mutableListOf<PipelineBusDecision>()
        val lateOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(okBus),
            kinematicPoses = latePoses,
            nowMillis = nowMillis,
            onDecision = { lateDecisions.add(it) },
        )
        assertTrue(lateOut.isEmpty())
        assertEquals("QUARANTINE", lateDecisions.single().action)
        assertEquals("kinematic_2_strikes", lateDecisions.single().reason)

        // Boundary 3: strikeCount == 2 (not == 1) even with nearPrevOutlier == true -> Rule 10 (kinematic_2_strikes).
        val twoStrikePoses = linkedMapOf("6035" to basePrev.copy(strikeCount = 2))
        val twoStrikeDecisions = mutableListOf<PipelineBusDecision>()
        val twoStrikeOut = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
            vehicles = listOf(okBus),
            kinematicPoses = twoStrikePoses,
            nowMillis = nowMillis,
            onDecision = { twoStrikeDecisions.add(it) },
        )
        assertTrue(twoStrikeOut.isEmpty())
        assertEquals("QUARANTINE", twoStrikeDecisions.single().action)
        assertEquals("kinematic_2_strikes", twoStrikeDecisions.single().reason)
        assertEquals(3, twoStrikePoses["6035"]!!.strikeCount)
    }

    @Test
    fun newQuarantineAndHoldOneTick_callOrder_exactTexts_andBoundaries() {
        // Rule 10 (kinematic_2_strikes at exact 90_000 ms boundary):
        // Exact order: POSE_WRITE -> onDecision -> onQuarantine.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            val quarantines = mutableListOf<Pair<BusVehicle, String>>()
            val prev = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 90_000L, // exact 90s -> recentWindow == true -> nextStrikes = 2
                calmConfirmCount = 2,
            )
            poses["6035"] = prev
            events.clear()

            // 600.5 m in 10 s -> 216.18 km/h (truncates cleanly to 600m / 216 km/h)
            val jump = bus(id = "6035", line = "4", lat = latNorth(600.5), tsSec = nowSec, fetchedAtMillis = nowMillis)
            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(jump),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { b, r -> quarantines.add(b to r); events.add("QUARANTINE:$r") },
            )
            assertTrue(out.isEmpty())
            val expectedReason = "600m in 10s (216 km/h, strikes=2)"
            assertEquals(
                listOf(
                    "POSE_WRITE:6035",
                    "DECISION:QUARANTINE:kinematic_2_strikes",
                    "QUARANTINE:$expectedReason",
                ),
                events,
            )
            assertEquals(
                PipelineBusDecision(
                    vehicleId = "6035",
                    lineCode = "4",
                    stage = "KINEMATIC",
                    action = "QUARANTINE",
                    reason = "kinematic_2_strikes",
                    detail = "$expectedReason src=GTT prevSrc=GTT",
                ),
                decisions.single(),
            )
            assertEquals(jump to expectedReason, quarantines.single())
            assertEquals(
                prev.copy(
                    strikeCount = 2,
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = latNorth(600.5),
                    lastOutlierLon = baseLon,
                    lastOutlierTimestampSeconds = nowSec,
                    lastOutlierSourceName = "GTT Ufficiale",
                    quarantinedUntilMillis = nowMillis + 75_000L,
                    lastPacketFetchedAtMillis = nowMillis,
                    calmConfirmCount = 0,
                ),
                poses["6035"],
            )
        }

        // Rule 10 (extreme_solo_warp on strike 1): POSE_WRITE -> onDecision -> onQuarantine, backoffFactor=1.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            val quarantines = mutableListOf<String>()
            val prev = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "MaTO Live",
                strikeCount = 0,
            )
            poses["6035"] = prev
            events.clear()

            // 2000.5 m in 10 s -> 720.18 km/h (> 350, > 1800 m, dt 1..15, same source)
            val warp = bus(id = "6035", line = "4", lat = latNorth(2_000.5), tsSec = nowSec, source = "MaTO Live", fetchedAtMillis = nowMillis)
            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(warp),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { _, r -> quarantines.add(r); events.add("QUARANTINE:$r") },
            )
            assertTrue(out.isEmpty())
            val expectedReason = "2000m in 10s (720 km/h, strikes=1)"
            assertEquals(
                listOf(
                    "POSE_WRITE:6035",
                    "DECISION:QUARANTINE:extreme_solo_warp",
                    "QUARANTINE:$expectedReason",
                ),
                events,
            )
            assertEquals("$expectedReason src=MaTO prevSrc=MaTO", decisions.single().detail)
            assertEquals(nowMillis + 75_000L, poses["6035"]!!.quarantinedUntilMillis)
        }

        // Boundary Rule 10 -> Rule 11 (HOLD):
        // (a) 90_001 ms since last outlier -> recentWindow == false -> nextStrikes == 1 -> HOLD.
        // Exact order: onDecision -> POSE_WRITE, NO onQuarantine, timestamp = maxOf, calmConfirmCount preserved via prev.copy.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val decisions = mutableListOf<PipelineBusDecision>()
            val quarantines = mutableListOf<String>()
            val prev = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 90_001L,
                calmConfirmCount = 2,
            )
            poses["6035"] = prev
            events.clear()

            val jump = bus(id = "6035", line = "4", lat = latNorth(600.5), tsSec = nowSec - 20L, fetchedAtMillis = nowMillis)
            // tsSec = nowSec-20 < prev.ts = nowSec-10 -> lagSec = 10, wallDtSec = 10 -> dtSec = 10, maxOf picks prev.ts!
            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(jump),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it); events.add("DECISION:${it.action}:${it.reason}") },
                onQuarantine = { _, r -> quarantines.add(r); events.add("QUARANTINE:$r") },
            )
            assertEquals(
                listOf(
                    jump.copy(
                        latitude = prev.lat,
                        longitude = prev.lon,
                        timestampSeconds = prev.timestampSeconds, // maxOf(nowSec-10, nowSec-20)
                    ),
                ),
                out,
            )
            assertTrue(quarantines.isEmpty())
            assertEquals(
                listOf("DECISION:HOLD:hold_1tick_jump(600m/10s=216kmh)", "POSE_WRITE:6035"),
                events,
            )
            assertEquals(
                PipelineBusDecision(
                    vehicleId = "6035",
                    lineCode = "4",
                    stage = "KINEMATIC",
                    action = "HOLD",
                    reason = "hold_1tick_jump(600m/10s=216kmh)",
                    detail = "src=GTT prevSrc=GTT",
                ),
                decisions.single(),
            )
            assertEquals(
                prev.copy(
                    strikeCount = 1,
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = latNorth(600.5),
                    lastOutlierLon = baseLon,
                    lastOutlierTimestampSeconds = nowSec - 20L,
                    lastOutlierSourceName = "GTT Ufficiale",
                    lastPacketFetchedAtMillis = nowMillis,
                ),
                poses["6035"],
            )
        }

        // (b) Cross-source warp > 1800 m in 10 s (> 350 km/h): sourceChanged == true -> !isExtremeSoloWarp -> HOLD!
        run {
            val prev = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = baseLat,
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "GTT Ufficiale",
                strikeCount = 0,
            )
            val poses = linkedMapOf("6035" to prev)
            val crossSourceWarp = bus(
                id = "6035",
                line = "4",
                lat = latNorth(2_000.0),
                tsSec = nowSec,
                source = "MaTO Live",
                fetchedAtMillis = nowMillis,
            )
            val decisions = mutableListOf<PipelineBusDecision>()
            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(crossSourceWarp),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it) },
            )
            assertEquals(1, out.size)
            assertEquals(nowSec, out.single().timestampSeconds) // maxOf(nowSec-10, nowSec)
            assertEquals("HOLD", decisions.single().action)
            assertEquals("src=MaTO prevSrc=GTT", decisions.single().detail)
        }
    }

    @Test
    fun busOneGapWrittenAfterLoop_andDuplicateVehicleInSameBatch() {
        // Part 1: busOneGap is computed before pose mutation and written ONLY AFTER the entire loop.
        // Vehicle A triggers Rule 10 (QUARANTINE) returning from an invented BusOne extrapolation (>300 m);
        // Vehicle B is processed after A -> A's gap write MUST occur after B's pose write!
        // Vehicle C (tram 8018 case: BusOne moved <=300 m from lastReal) must NOT distrust BusOne.
        run {
            val events = mutableListOf<String>()
            val poses = RecordingPoseMap(events)
            val gapA = GttVehicleMergeEngine.BusOneGap(
                lastRealLat = baseLat,
                lastRealLon = baseLon,
                lastRealTimestampSeconds = nowSec - 50L,
            )
            poses["6035"] = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(754.0),
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "BusOne Proxy",
                strikeCount = 1,
                lastOutlierAtMillis = nowMillis - 20_000L,
                busOneGap = gapA,
            )
            val gapC = GttVehicleMergeEngine.BusOneGap(
                lastRealLat = baseLat,
                lastRealLon = baseLon,
                lastRealTimestampSeconds = nowSec - 50L,
            )
            poses["8018"] = GttVehicleMergeEngine.VehicleKinematicPose(
                lineCode = "4",
                lat = latNorth(62.0), // <= 300 m from lastReal -> not invented
                lon = baseLon,
                timestampSeconds = nowSec - 10L,
                observedAtMillis = nowMillis - 10_000L,
                sourceName = "BusOne Proxy",
                busOneGap = gapC,
            )
            events.clear()

            var gapDuringDecision: GttVehicleMergeEngine.BusOneGap? = null
            var gapDuringQuarantine: GttVehicleMergeEngine.BusOneGap? = null
            val busA = bus(id = "6035", line = "4", lat = latNorth(10.0), tsSec = nowSec, source = "MaTO Live", fetchedAtMillis = nowMillis)
            val busB = bus(id = "9001", line = "10", lat = baseLat, tsSec = nowSec, source = "MaTO Live", fetchedAtMillis = nowMillis)
            val busC = bus(id = "8018", line = "4", lat = latNorth(10.0), tsSec = nowSec, source = "MaTO Live", fetchedAtMillis = nowMillis)

            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(busA, busB, busC),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { d ->
                    if (d.vehicleId == "6035") gapDuringDecision = poses["6035"]?.busOneGap
                    events.add("DECISION:${d.vehicleId}:${d.action}")
                },
                onQuarantine = { b, _ ->
                    if (b.vehicleId == "6035") gapDuringQuarantine = poses["6035"]?.busOneGap
                    events.add("QUARANTINE:${b.vehicleId}")
                },
            )
            assertEquals(listOf(busB, busC), out)
            // During A's callbacks, the post-loop busOneGap write has NOT happened yet!
            assertEquals(gapA, gapDuringDecision)
            assertEquals(gapA, gapDuringQuarantine)

            // After the loop, A's pose has distrustedUntilMillis = now + 1h, written AFTER B and C's loop writes.
            assertEquals(
                GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = nowMillis + 60 * 60_000L),
                poses["6035"]!!.busOneGap,
            )
            assertEquals(
                GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = 0L),
                poses["8018"]!!.busOneGap,
            )
            val idxB = events.indexOf("POSE_WRITE:9001")
            val idxC = events.indexOf("POSE_WRITE:8018")
            val lastWriteA = events.lastIndexOf("POSE_WRITE:6035")
            assertTrue("Expected A's post-loop busOneGap write after B and C: $events", lastWriteA > idxB && lastWriteA > idxC)
        }

        // Part 2: Same vehicle appearing twice in the same `vehicles` list ("6035" and "6035U").
        // Record 1 creates a brand-new pose (with empty busOneGap, because busOneGaps is written only after the loop);
        // Record 2 evaluates against Record 1's pose, computes busOneGapAfter on that empty busOneGap,
        // and overwrites busOneGaps["6035"] -> the pre-existing distrustedUntilMillis is lost after the loop.
        run {
            val existingDistrust = GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = nowMillis + 1_800_000L)
            val poses = linkedMapOf(
                "6035" to GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = "4",
                    lat = baseLat,
                    lon = baseLon,
                    timestampSeconds = nowSec - 10L,
                    observedAtMillis = nowMillis - 10_000L,
                    sourceName = "MaTO Live",
                    busOneGap = existingDistrust,
                ),
            )
            val rec1 = bus(id = "6035", line = "4", lat = latNorth(30.0), tsSec = nowSec - 5L, source = "MaTO Live", fetchedAtMillis = nowMillis - 5_000L)
            // Record 2 jumps 500 m from Record 1 in 5 s (360 km/h) -> evaluated against rec1's pose -> HOLD at rec1 coords!
            val rec2 = bus(id = "6035U", line = "4", lat = latNorth(530.0), tsSec = nowSec, source = "MaTO Live", fetchedAtMillis = nowMillis)
            val decisions = mutableListOf<PipelineBusDecision>()

            val out = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
                vehicles = listOf(rec1, rec2),
                kinematicPoses = poses,
                nowMillis = nowMillis,
                onDecision = { decisions.add(it) },
            )
            assertEquals(2, out.size)
            assertEquals(rec1, out[0])
            assertEquals(
                rec2.copy(
                    latitude = rec1.latitude,
                    longitude = rec1.longitude,
                    timestampSeconds = maxOf(rec1.timestampSeconds, rec2.timestampSeconds),
                ),
                out[1],
            )
            assertEquals(1, decisions.size)
            assertEquals("HOLD", decisions.single().action)
            // Pre-existing busOneGap.distrustedUntilMillis is lost because rec1 wrote a fresh pose with empty busOneGap
            // and rec2 computed busOneGapAfter against it before the post-loop apply.
            assertEquals(GttVehicleMergeEngine.BusOneGap(), poses["6035"]!!.busOneGap)
        }
    }
}
