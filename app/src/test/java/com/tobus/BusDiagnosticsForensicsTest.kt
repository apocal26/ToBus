package com.tobus

import com.tobus.data.diagnostics.BusDiagnosticTracker
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BusDiagnosticsForensicsTest {

    private val baseNowMillis = 1_760_000_000_000L
    private val baseNowSec = baseNowMillis / 1000L

    private val sampleRoute = listOf(
        RoutePattern(
            id = "12:0",
            name = "Linea 12 -> Allason Cap",
            directionId = 0,
            segments = listOf(
                listOf(
                    GeoPoint(45.0600, 7.6600),
                    GeoPoint(45.0650, 7.6600),
                    GeoPoint(45.0700, 7.6600),
                ),
            ),
            stops = listOf(
                TransitStop("S1", "1001", "Partenza Cap", 45.0600, 7.6600, 0),
                TransitStop("S2", "1002", "Fermata Media", 45.0650, 7.6600, 0),
                TransitStop("S3", "1003", "Allason Cap", 45.0700, 7.6600, 0),
            ),
        ),
    )

    @Before
    fun setUp() {
        ToBusDiagnosticsLog.clear()
        GttFleetAnalyzer.resetDepotsForTest()
    }

    private fun makeBus(
        id: String,
        line: String = "12",
        lat: Double = 45.0650,
        lon: Double = 7.6600,
        ageSec: Long = 10L,
        stationarySec: Long? = null,
        movedAgoSec: Long? = 15L,
        sourceName: String = "GTT Ufficiale",
        sources: Set<String> = setOf("GTT Ufficiale", "BusOne Proxy"),
        isRetained: Boolean = false,
        speedKmh: Float? = 22f,
    ): BusVehicle {
        return BusVehicle(
            entityId = "e_$id",
            vehicleId = id,
            label = id,
            rawRouteId = "${line}U",
            lineCode = line,
            tripId = "T_$id",
            directionId = 0,
            latitude = lat,
            longitude = lon,
            bearing = 0f,
            speedKmh = speedKmh,
            timestampSeconds = baseNowSec - ageSec,
            stopId = "S2",
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = sourceName,
            contributingSources = sources,
            lastMovedAtMillis = movedAgoSec?.let { baseNowMillis - it * 1000L },
            stationarySinceMillis = stationarySec?.let { baseNowMillis - it * 1000L },
            fetchedAtMillis = baseNowMillis,
            isMqttRetained = isRetained,
        )
    }

    @Test
    fun diagnosticsLog_supports600RingBufferVehicleAndWidgetCategoriesAndLongDetails() {
        val longDetail = "src=GTT+BusOne+MaTO raw=[GTT(12s),BusOne(12s),MaTOmq(age=3s,sil=2s)] " +
            "age=12s stat=n/d movAgo=8s spd=24kmh brg=182° pos=45.06500,7.66000 dRoute=5m dTerm=550m " +
            "officialOk=true routeLoaded=true extra=" + "x".repeat(120)
        ToBusDiagnosticsLog.record(
            category = DiagCategory.VEHICLE,
            message = "#9066 L.12 DROPPED_GHOST: mato_terminus_uncorroborated(stat=140s,officialOnline=true)",
            detail = longDetail,
        )
        ToBusDiagnosticsLog.record(
            category = DiagCategory.WIDGET,
            message = "Map #42 L.12 [auto,wide] → 2 mezzi",
            detail = "raw=3 kept=2 shown=2 ghostDrop=[#9066:mato_terminus_uncorroborated]",
        )
        val busOnly = ToBusDiagnosticsLog.snapshot(categories = setOf(DiagCategory.VEHICLE))
        assertEquals(1, busOnly.size)
        assertTrue(busOnly.first().detail!!.length > 250)

        val widgetOnly = ToBusDiagnosticsLog.snapshot(categories = setOf(DiagCategory.WIDGET))
        assertEquals(1, widgetOnly.size)

        // Fill beyond MAX_ENTRIES (600) and verify bounded ring eviction
        for (i in 1..650) {
            ToBusDiagnosticsLog.record(DiagCategory.POLL, "Poll #$i")
        }
        assertEquals(ToBusDiagnosticsLog.MAX_ENTRIES, ToBusDiagnosticsLog.count())
        val report = ToBusDiagnosticsLog.formatReport(headerLines = listOf("Header"))
        assertTrue(report.contains("--- Event Log (220 eventi) ---"))
    }

    @Test
    fun fleetAnalyzer_explainsExactDropReasonForPhantomsAndDeadGhosts() {
        val movingHealthy = makeBus("3401", ageSec = 10L, stationarySec = null, movedAgoSec = 5L)
        val retainedGhost = makeBus(
            "9001",
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            isRetained = true,
        )
        val matoTerminusGhost = makeBus(
            "9066",
            lat = 45.0700,
            lon = 7.6600,
            ageSec = 40L,
            stationarySec = 150L,
            movedAgoSec = null,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            speedKmh = 0f,
        )
        val overstayTerminus = makeBus(
            "3410",
            lat = 45.0700,
            lon = 7.6600,
            ageSec = 20L,
            stationarySec = 1_900L,
            movedAgoSec = null,
            speedKmh = 0f,
        )
        val midrouteDead = makeBus(
            "3411",
            lat = 45.0650,
            lon = 7.6600,
            ageSec = 20L,
            stationarySec = 500L,
            movedAgoSec = null,
            speedKmh = 0f,
        )

        val audit = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
            vehicles = listOf(movingHealthy, retainedGhost, matoTerminusGhost, overstayTerminus, midrouteDead),
            routePatterns = sampleRoute,
            nowMillis = baseNowMillis,
            healthyOfficialGtfsOnline = true,
        )

        assertEquals(listOf("3401"), audit.kept.map { it.vehicleId })
        val reasons = audit.dropped.associate { (b, r) -> b.vehicleId to r }
        assertEquals("mato_retained_uncorroborated", reasons["9001"])
        assertTrue(reasons["9066"]!!.startsWith("mato_terminus_uncorroborated"))
        assertTrue(reasons["3410"]!!.startsWith("universal_stationary_over_30m"))
        assertTrue(reasons["3411"]!!.startsWith("midroute_stationary_8m"))
    }

    @Test
    fun busDiagnosticTracker_logsOnlyTransitionsAndCapturesDropsAndDisappearances() {
        val tracker = BusDiagnosticTracker()
        val liveBus = makeBus("3429", ageSec = 8L, stationarySec = null, movedAgoSec = 5L)
        val retainedGhost = makeBus(
            "9066",
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            isRetained = true,
        )

        // Cycle 1: #3429 appears live, #9066 is staged retained
        tracker.evaluateCycle(
            focusLine = "12",
            trigger = "POLL",
            rawGtt = listOf(liveBus),
            rawBusOne = listOf(liveBus),
            rawMatoLive = emptyList(),
            rawMatoGql = emptyList(),
            rawMatoRetained = listOf(retainedGhost),
            mergedAndGraceVehicles = listOf(liveBus),
            routePatterns = sampleRoute,
            healthyOfficialGtfsOnline = true,
            pipelineDecisions = listOf(
                PipelineBusDecision(
                    vehicleId = "9066",
                    lineCode = "12",
                    stage = "RETAINED_STAGE",
                    action = "STAGED",
                    reason = "retained_no_official_match",
                    detail = "notInActiveGttOrBusOne",
                ),
            ),
            nowMillis = baseNowMillis,
        )
        val countAfterCycle1 = ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE)).size
        assertEquals(2, countAfterCycle1) // #3429 APPEARED + #9066 STAGED_RETAINED

        val traces1 = tracker.getLatestFocusedBusTraces()
        assertEquals(2, traces1.size)
        assertTrue(traces1.first { it.vehicleId == "3429" }.isKeptByPipeline)
        assertFalse(traces1.first { it.vehicleId == "9066" }.isKeptByPipeline)
        assertEquals("STAGED_RETAINED", traces1.first { it.vehicleId == "9066" }.verdictCode)

        // Cycle 2: identical state -> ZERO new transition log entries!
        tracker.evaluateCycle(
            focusLine = "12",
            trigger = "POLL",
            rawGtt = listOf(liveBus),
            rawBusOne = listOf(liveBus),
            rawMatoLive = emptyList(),
            rawMatoGql = emptyList(),
            rawMatoRetained = listOf(retainedGhost),
            mergedAndGraceVehicles = listOf(liveBus),
            routePatterns = sampleRoute,
            healthyOfficialGtfsOnline = true,
            pipelineDecisions = listOf(
                PipelineBusDecision(
                    vehicleId = "9066",
                    lineCode = "12",
                    stage = "RETAINED_STAGE",
                    action = "STAGED",
                    reason = "retained_no_official_match",
                    detail = "notInActiveGttOrBusOne",
                ),
            ),
            nowMillis = baseNowMillis + 25_000L,
        )
        assertEquals(countAfterCycle1, ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE)).size)

        // Cycle 3: #3429 becomes mid-route stuck (260s -> WARN_ON) and loses BusOne (SRC_SHIFT)
        val stuckBus = makeBus(
            "3429",
            ageSec = 12L,
            stationarySec = 260L,
            movedAgoSec = null,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
            speedKmh = 0f,
        )
        tracker.evaluateCycle(
            focusLine = "12",
            trigger = "POLL",
            rawGtt = listOf(stuckBus),
            rawBusOne = emptyList(),
            rawMatoLive = emptyList(),
            rawMatoGql = emptyList(),
            rawMatoRetained = emptyList(),
            mergedAndGraceVehicles = listOf(stuckBus),
            routePatterns = sampleRoute,
            healthyOfficialGtfsOnline = true,
            pipelineDecisions = emptyList(),
            nowMillis = baseNowMillis + 50_000L,
        )
        val logsAfter3 = ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE)).map { it.message }
        assertTrue(logsAfter3.any { it.contains("#3429") && it.contains("WARN_ON") })
        assertTrue(logsAfter3.any { it.contains("#3429") && it.contains("SRC_SHIFT") })

        val warnTrace = tracker.getLatestFocusedBusTraces().first { it.vehicleId == "3429" }
        assertTrue(warnTrace.formatForensicLine(hideInactiveOnMap = true).contains("UI=HIDDEN(hideInactive:blockedWarn)"))
        assertTrue(warnTrace.formatForensicLine(hideInactiveOnMap = false).contains("UI=SHOW"))

        // Cycle 4: #3429 vanishes from ALL feeds -> DISAPPEARED recorded in log and recentDrops
        tracker.evaluateCycle(
            focusLine = "12",
            trigger = "POLL",
            rawGtt = emptyList(),
            rawBusOne = emptyList(),
            rawMatoLive = emptyList(),
            rawMatoGql = emptyList(),
            rawMatoRetained = emptyList(),
            mergedAndGraceVehicles = emptyList(),
            routePatterns = sampleRoute,
            healthyOfficialGtfsOnline = true,
            pipelineDecisions = emptyList(),
            nowMillis = baseNowMillis + 75_000L,
        )
        val logsAfter4 = ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE)).map { it.message }
        assertTrue(logsAfter4.any { it.contains("#3429") && it.contains("DISAPPEARED") })
        assertTrue(tracker.getRecentDroppedBuses().any { it.vehicleId == "3429" && it.stage == "FEED_GONE" })
    }

    @Test
    fun mergeEngine_emitsForensicDecisionsForRetainedZombieAndGrace() {
        val decisions = mutableListOf<PipelineBusDecision>()
        val freshGtt = makeBus("3401", ageSec = 5L)
        val zombieGtt = makeBus("3402", ageSec = 500L)
        val retainedUnmatched = makeBus(
            "9099",
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            isRetained = true,
        )

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(freshGtt, zombieGtt),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "12",
            matoRetainedCandidates = listOf(retainedUnmatched),
            onDecision = { decisions.add(it) },
        )
        assertEquals(listOf("3401"), merged.map { it.vehicleId })
        assertNotNull(decisions.firstOrNull { it.vehicleId == "9099" && it.stage == "RETAINED_STAGE" && it.action == "STAGED" })
        assertNotNull(decisions.firstOrNull { it.vehicleId == "3402" && it.stage == "MERGE_ZOMBIE" && it.action == "DROPPED" })

        // Verify grace bridge & expiration callbacks
        val graceCache = HashMap<String, GttVehicleMergeEngine.VerifiedBusGraceEntry>()
        GttVehicleMergeEngine.applyVerifiedDropoutGrace(
            freshVehicles = listOf(freshGtt),
            graceCache = graceCache,
            focusLine = "12",
            nowMillis = baseNowMillis,
            onDecision = { decisions.add(it) },
        )
        val bridged = GttVehicleMergeEngine.applyVerifiedDropoutGrace(
            freshVehicles = emptyList(),
            graceCache = graceCache,
            focusLine = "12",
            nowMillis = baseNowMillis + 25_000L,
            onDecision = { decisions.add(it) },
        )
        assertEquals(1, bridged.size)
        assertTrue(bridged.first().isHoldover)
        assertNotNull(decisions.firstOrNull { it.vehicleId == "3401" && it.action == "GRACE_BRIDGE" })

        val afterExpiry = GttVehicleMergeEngine.applyVerifiedDropoutGrace(
            freshVehicles = emptyList(),
            graceCache = graceCache,
            focusLine = "12",
            nowMillis = baseNowMillis + 70_000L,
            onDecision = { decisions.add(it) },
        )
        assertTrue(afterExpiry.isEmpty())
        assertNotNull(decisions.firstOrNull { it.vehicleId == "3401" && it.action == "GRACE_EXPIRED" })
    }

    @Test
    fun movingBeatsStuck_neverTeleportsLiveBusBackwardsToStaleBusOneSnapshot() {
        // Reproduces exact #9624 bug from real Linea 2 log:
        // GTT (age 64s) & MaTO (age 78s, briefly paused -> marked stuck), while BusOne is 197s old & 520m behind
        // (still inside SourceHealthTracker's 150s moving window). Stale BusOne must NEVER teleport #9624 backwards!
        val gtt9624 = makeBus(
            id = "9624",
            line = "2",
            lat = 45.0900,
            lon = 7.6700,
            ageSec = 64L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        )
        val mato9624 = makeBus(
            id = "9624",
            line = "2",
            lat = 45.0901,
            lon = 7.6701,
            ageSec = 78L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        )
        val staleBusOne9624 = makeBus(
            id = "9624",
            line = "2",
            lat = 45.0854, // ~512m behind!
            lon = 7.6700,
            ageSec = 197L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        )
        val reports = mapOf(
            "MaTO Live" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "MaTO Live",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                crossSourceFrozen = false,
                observedNonDepotCount = 10,
                movingCount = 8,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = emptySet(),
                stuckVehicleIds = setOf("9624"),
                latestPositions = mapOf("9624" to (45.0901 to 7.6701)),
            ),
            "BusOne Proxy" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "BusOne Proxy",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                crossSourceFrozen = false,
                observedNonDepotCount = 100,
                movingCount = 80,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = setOf("9624"),
                stuckVehicleIds = emptySet(),
                latestPositions = mapOf("9624" to (45.0854 to 7.6700)),
            ),
        )
        val decisions = mutableListOf<PipelineBusDecision>()
        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato9624),
            gttVehicles = listOf(gtt9624),
            busOneVehicles = listOf(staleBusOne9624),
            nowMillis = baseNowMillis,
            focusLine = "2",
            sourceReports = reports,
            onDecision = { decisions.add(it) },
        )
        assertEquals(1, merged.size)
        val winner = merged.first()
        assertTrue(
            "Stale 197s BusOne must NOT beat fresher 64s/78s GTT/MaTO via moving_beats_stuck",
            winner.sourceName != "BusOne Proxy",
        )
        assertEquals(45.0900, winner.latitude, 0.0005)
        assertFalse(decisions.any { it.reason.contains("moving_beats_stuck") })
    }

    @Test
    fun kinematicEvaluator_survivesOlderSourceFallbackAndDuplicateCachedPacketWithoutFalseQuarantine() {
        val poses = HashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
        val quarantined = mutableListOf<String>()

        // 1. #8008 tracked live on GTT (age 10s)
        val gttLive = makeBus(
            id = "8008",
            line = "4",
            lat = 45.0700,
            lon = 7.6600,
            ageSec = 10L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        )
        val s1 = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(gttLive),
            kinematicPoses = poses,
            nowMillis = baseNowMillis,
        ) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, s1.size)

        // 2. 1 second later, GTT transiently omits #8008 so BusOne (130s older, 550m behind) becomes sole source!
        // Because BusOne timestamp is 120s older than GTT, effective dtSec = 120s (~16 km/h) -> NO quarantine!
        val busOneFallback = makeBus(
            id = "8008",
            line = "4",
            lat = 45.0650,
            lon = 7.6600,
            ageSec = 130L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        )
        val s2 = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(busOneFallback),
            kinematicPoses = poses,
            nowMillis = baseNowMillis + 1_000L,
        ) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, s2.size)
        assertTrue("Older-source fallback must NOT trigger kinematic quarantine", quarantined.isEmpty())

        // 3. Real glitch jump (same source, +1s timestamp, 600m jump) gets HELD on strike 1;
        //    re-evaluating the EXACT SAME cached packet 1s later must NOT double-strike into quarantine!
        val glitchBus = makeBus(
            id = "8009",
            line = "4",
            lat = 45.0700,
            lon = 7.6600,
            ageSec = 10L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        )
        GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(glitchBus),
            kinematicPoses = poses,
            nowMillis = baseNowMillis,
        ) { b, _ -> quarantined.add(b.vehicleId) }

        val jumpedPacket = glitchBus.copy(
            latitude = 45.0755, // ~611m away
            timestampSeconds = baseNowSec - 8L,
        )
        val hold1 = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(jumpedPacket),
            kinematicPoses = poses,
            nowMillis = baseNowMillis + 2_000L,
        ) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, hold1.size)
        assertEquals(45.0700, hold1.first().latitude, 0.0001)

        // Exact same unchanged cached packet evaluated 1s later (e.g. during overlay tick)
        val hold2 = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = listOf(jumpedPacket),
            kinematicPoses = poses,
            nowMillis = baseNowMillis + 3_000L,
        ) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, hold2.size)
        assertEquals(45.0700, hold2.first().latitude, 0.0001)
        assertFalse("Duplicate cached packet must NEVER double-strike into quarantine", "8009" in quarantined)
    }

    @Test
    fun retainedCorroboration_rejectsDistantRetainedGhostAndDeduplicatesPromotedLogs() {
        // Reproduces exact #9710 L.2 bug: official GTT bus is parked 1465m away from stale MaTO retained packet.
        val gtt9710 = makeBus(
            id = "9710",
            line = "2",
            lat = 45.0642,
            lon = 7.6328,
            ageSec = 20L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        )
        val farRetained9710 = makeBus(
            id = "9710",
            line = "2",
            lat = 45.0774, // ~1467m north!
            lon = 7.6328,
            ageSec = 5L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            isRetained = true,
        )
        val decisions = mutableListOf<PipelineBusDecision>()
        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gtt9710),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "2",
            matoRetainedCandidates = listOf(farRetained9710),
            onDecision = { decisions.add(it) },
        )
        assertEquals(1, merged.size)
        assertEquals(setOf("GTT Ufficiale"), merged.first().contributingSources)
        assertTrue(
            "Distant retained packet must be rejected with retained_spatial_mismatch",
            decisions.any { it.vehicleId == "9710" && it.action == "STAGED" && it.reason.startsWith("retained_spatial_mismatch") },
        )
        assertFalse(decisions.any { it.vehicleId == "9710" && it.action == "PROMOTED" })

        // Now verify BusDiagnosticTracker deduplicates repeated PROMOTED logs across rapid 1.5s cycles
        val tracker = BusDiagnosticTracker()
        val promoDecision = PipelineBusDecision(
            vehicleId = "9711",
            lineCode = "2",
            stage = "RETAINED_STAGE",
            action = "PROMOTED",
            reason = "retained_corroborated_by_GTT",
            detail = "dist=45m",
        )
        val bus9711 = makeBus("9711", line = "2")
        for (i in 0 until 5) {
            tracker.evaluateCycle(
                focusLine = "2",
                trigger = "MQTT_OVERLAY",
                rawGtt = listOf(bus9711),
                rawBusOne = emptyList(),
                rawMatoLive = emptyList(),
                rawMatoGql = emptyList(),
                rawMatoRetained = emptyList(),
                mergedAndGraceVehicles = listOf(bus9711),
                routePatterns = sampleRoute,
                healthyOfficialGtfsOnline = true,
                pipelineDecisions = listOf(promoDecision),
                nowMillis = baseNowMillis + i * 2_000L,
            )
        }
        val promoLogs = ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE))
            .count { it.message.contains("#9711") && it.message.contains("PROMOTED") }
        assertEquals("PROMOTED must be logged once per cooldown window, not spammed every tick", 1, promoLogs)
    }

    @Test
    fun peekReport_doesNotFalselyAgeUnpolledHttpSourceIntoStuckBetweenPolls() {
        val tracker = com.tobus.data.realtime.health.SourceHealthTracker()
        val t0 = baseNowMillis
        val t1 = t0 + 25_000L
        val gttBus = makeBus(
            id = "3438",
            line = "56",
            lat = 45.0600,
            lon = 7.6150,
            ageSec = 5L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        )
        tracker.recordAndEvaluate("GTT Ufficiale", listOf(gttBus), "56", t0)
        val repAtPoll = tracker.recordAndEvaluate("GTT Ufficiale", listOf(gttBus), "56", t1)
        assertFalse("After only 25s across 2 polls, bus is NOT stuck", "3438" in repAtPoll.stuckVehicleIds)

        // 22s later (before the next 25s poll!), MQTT_OVERLAY peeks GTT health:
        // must NOT falsely age the unpolled HTTP source into stuckVehicleIds!
        val peekRep = tracker.peekReport("GTT Ufficiale", listOf(gttBus), "56", t1 + 22_000L)
        assertFalse(
            "peekReport must evaluate against lastPollAtMillis, not wall clock between polls",
            "3438" in peekRep.stuckVehicleIds,
        )
    }

    @Test
    fun mergeConflictLog_suppressesRoutineLatencyDriftAndMqttUnsubscribeEncodesValidHeader() {
        // MaTO (age 2s) vs lagging BusOne (age 175s), 600m apart = normal ~12 km/h travel -> NOT a conflict
        val mato = makeBus("3440", line = "56", lat = 45.0600, lon = 7.6450, ageSec = 2L, sourceName = "MaTO Live")
        val laggingBusOne = makeBus("3440", line = "56", lat = 45.0546, lon = 7.6450, ageSec = 175L, sourceName = "BusOne Proxy")
        val routineDecisions = mutableListOf<PipelineBusDecision>()
        GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(laggingBusOne),
            nowMillis = baseNowMillis,
            focusLine = "56",
            onDecision = { routineDecisions.add(it) },
        )
        assertFalse(
            "Routine 173s latency travel drift (600m) must not spam MERGE_CONFLICT logs",
            routineDecisions.any { it.stage == "MERGE" },
        )

        // Genuine same-timestamp spatial disagreement (5s apart, 600m apart) MUST still log!
        val divergentGtt = makeBus("3440", line = "56", lat = 45.0546, lon = 7.6450, ageSec = 7L, sourceName = "GTT Ufficiale")
        val conflictDecisions = mutableListOf<PipelineBusDecision>()
        GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato),
            gttVehicles = listOf(divergentGtt),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "56",
            onDecision = { conflictDecisions.add(it) },
        )
        assertTrue(
            "Genuine same-timestamp 600m spatial conflict must still be logged",
            conflictDecisions.any { it.stage == "MERGE" && it.vehicleId == "3440" },
        )

        // Verify MQTT UNSUBSCRIBE packet encoding (0xA2 header + packetId + length-prefixed topics)
        val pkt = com.tobus.data.realtime.mato.MatoMqttLiveClient.encodeUnsubscribePacket(
            packetId = 0x002A,
            topics = listOf("/12/#", "/56/#"),
        )
        assertEquals(0xA2.toByte(), pkt[0])
        assertEquals(0x00.toByte(), pkt[2])
        assertEquals(0x2A.toByte(), pkt[3])
        assertTrue(pkt.size == 2 + 2 + (2 + 5) + (2 + 5))
    }

    @Test
    fun diagnosticTracker_logsDroppedGhostOnceEvenWhenStationarySecondsTickUp() {
        val tracker = BusDiagnosticTracker()
        // #3402 parked off-route stationary for 14m+, dropped by midroute_stationary_8m(stat=Ns,spd=-1)
        for (tick in 0 until 6) {
            val now = baseNowMillis + tick * 2_000L
            val stuckOffRoute = makeBus(
                id = "3402",
                line = "56",
                lat = 45.07191,
                lon = 7.71380,
                ageSec = 25L,
                stationarySec = 900L,
                movedAgoSec = null,
                speedKmh = null,
                sourceName = "GTT Ufficiale",
                sources = setOf("GTT Ufficiale", "BusOne Proxy"),
            )
            tracker.evaluateCycle(
                focusLine = "56",
                trigger = "MQTT_OVERLAY",
                rawGtt = listOf(stuckOffRoute),
                rawBusOne = listOf(stuckOffRoute),
                rawMatoLive = emptyList(),
                rawMatoGql = emptyList(),
                rawMatoRetained = emptyList(),
                mergedAndGraceVehicles = listOf(stuckOffRoute),
                routePatterns = sampleRoute,
                healthyOfficialGtfsOnline = true,
                pipelineDecisions = emptyList(),
                nowMillis = now,
            )
        }
        val dropEvents = ToBusDiagnosticsLog.snapshot(setOf(DiagCategory.VEHICLE))
            .count { it.message.contains("#3402") && it.message.contains("DROPPED_GHOST") }
        assertEquals("Dropped ghost must be logged once on transition, not every 2s as stat=Ns ticks", 1, dropEvents)
        val recentDropEntries = tracker.getRecentDroppedBuses().count { it.vehicleId == "3402" }
        assertEquals("Recent drops list must not be flooded by the same dropped ghost", 1, recentDropEntries)
    }

    @Test
    fun kinematicQuarantine_suppressesRunawayLoopingVehicleLike9715WithoutPrematureLift() {
        val poses = HashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
        val quarantined = mutableListOf<String>()

        // 1. Initial frame of #9715 L.2 at Sofia Cap
        val t0 = baseNowMillis
        val f0 = makeBus(
            id = "9715",
            line = "2",
            lat = 45.09426,
            lon = 7.71680,
            ageSec = 0L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        ).copy(fetchedAtMillis = t0)
        val s0 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(f0), poses, t0) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, s0.size)

        // 2. 2s later: sub-380m hop (~220m in 2s = ~396 km/h) must be caught and HELD at f0 coordinates
        val t1 = t0 + 2_000L
        val f1 = f0.copy(
            latitude = 45.09624,
            longitude = 7.71680,
            timestampSeconds = (t1 / 1000L),
            fetchedAtMillis = t1,
        )
        val s1 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(f1), poses, t1) { b, _ -> quarantined.add(b.vehicleId) }
        assertEquals(1, s1.size)
        assertEquals("Strike 1 must hold original latitude", 45.09426, s1.first().latitude, 0.00001)

        // 3. 2s later: second 220m hop (~440m from f0 in 4s = ~396 km/h) -> QUARANTINED immediately!
        val t2 = t0 + 4_000L
        val f2 = f0.copy(
            latitude = 45.09822,
            longitude = 7.71680,
            timestampSeconds = (t2 / 1000L),
            fetchedAtMillis = t2,
        )
        val s2 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(f2), poses, t2) { b, _ -> quarantined.add(b.vehicleId) }
        assertTrue("Strike 2 must quarantine runaway vehicle", s2.isEmpty())
        assertTrue("9715" in quarantined)

        // 4. 12s later: an unchanged cached packet (e.g. during 11s MQTT silence/reconnect) must NEVER self-lift quarantine!
        val t3 = t0 + 16_000L
        val s3 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(f2), poses, t3)
        assertTrue("Unchanged cached packet must not lift quarantine via coherent_with_outlier", s3.isEmpty())

        // 5. Even after 80s (>75s initial quarantine timer), if #9715 loops back within 100m of f0 at high speed,
        //    it must remain quarantined instead of being restored!
        val t4 = t0 + 80_000L
        val f4LoopingBackFast = f0.copy(
            latitude = 45.09450,
            longitude = 7.71680,
            timestampSeconds = (t4 / 1000L),
            fetchedAtMillis = t4,
        )
        // Simulate intermediate sprint frame at t0 + 78s 400m away so step from 78s -> 80s is 400m/2s (720 km/h)
        val tPre4 = t0 + 78_000L
        val fPre4 = f0.copy(
            latitude = 45.09810,
            longitude = 7.71680,
            timestampSeconds = (tPre4 / 1000L),
            fetchedAtMillis = tPre4,
        )
        assertTrue(GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(fPre4), poses, tPre4).isEmpty())
        val s4 = GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(f4LoopingBackFast), poses, t4)
        assertTrue("Runaway vehicle still sprinting at >75s mark must remain quarantined", s4.isEmpty())
    }

    @Test
    fun sameLineTripRolloverAtTerminus_preservesOfficialCorroborationWithoutLeakingOldTrip() {
        // Reproduces real Line 4 #8026/#8021 Falchera Capolinea case:
        // MaTO already rolled over to the outbound tripId while GTT Ufficiale still holds the previous inbound tripId.
        val matoTerminus = makeBus(
            id = "8026",
            line = "4",
            lat = 45.0600,
            lon = 7.6600,
            ageSec = 4L,
            stationarySec = 150L,
            movedAgoSec = 150L,
            speedKmh = 0f,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        ).copy(tripId = "TRIP_OUTBOUND_NEW", directionId = null, stopId = null)

        val gttPrevTrip = makeBus(
            id = "8026",
            line = "4",
            lat = 45.0601,
            lon = 7.6601,
            ageSec = 45L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        ).copy(tripId = "TRIP_INBOUND_OLD", directionId = 0, stopId = "OLD_INBOUND_STOP")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoTerminus),
            gttVehicles = listOf(gttPrevTrip),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
        )
        assertEquals(1, merged.size)
        val tram = merged.first()
        assertEquals("MaTO Live", tram.sourceName)
        assertEquals("TRIP_OUTBOUND_NEW", tram.tripId)
        assertNull("Must never bleed old inbound directionId across trip conflict", tram.directionId)
        assertNull("Must never bleed old inbound stopId across trip conflict", tram.stopId)
        assertTrue(
            "Same-line non-frozen GTT must remain in contributingSources across terminus trip rollover",
            "GTT Ufficiale" in tram.contributingSources,
        )
        assertFalse(GttFleetAnalyzer.isMatoOnlySource(tram))
        assertTrue("Tram at (45.0600, 7.6600) must be assessed at terminus", GttFleetAnalyzer.assess(tram, sampleRoute, baseNowMillis).isAtTerminus)
        val audit = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
            vehicles = listOf(tram),
            routePatterns = sampleRoute,
            nowMillis = baseNowMillis,
            healthyOfficialGtfsOnline = true,
        )
        assertEquals("Corroborated tram at capolinea must NOT be dropped after 150s layover", 1, audit.kept.size)

        // Contrast: a genuine uncorroborated MaTO-only ghost at the same terminus MUST still be dropped at 150s
        val uncorroboratedAudit = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
            vehicles = listOf(matoTerminus),
            routePatterns = sampleRoute,
            nowMillis = baseNowMillis,
            healthyOfficialGtfsOnline = true,
        )
        assertTrue("Uncorroborated MaTO-only terminus ghost must still be dropped", uncorroboratedAudit.kept.isEmpty())
        assertTrue(
            "Uncorroborated MaTO-only terminus ghost must report mato_terminus_uncorroborated",
            uncorroboratedAudit.dropped.first().second.startsWith("mato_terminus_uncorroborated"),
        )
    }

    @Test
    fun kinematicPlausibility_doesNotSnapFastTramBackwardsToStaleGttWhileStillBlockingRealTeleports() {
        // Reproduces real Line 4 #8034 (42 km/h): prevPose from MaTO 2s ago, MaTO bursts 130m forward,
        // while stale GTT (51s old) sits 224m behind. Stale GTT must NOT pull #8034 backwards!
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = 45.09960,
            lon = 7.69860,
            timestampSeconds = baseNowSec - 3L,
            observedAtMillis = baseNowMillis - 2_000L,
            sourceName = "MaTO Live",
        )
        val freshMatoFast = makeBus(
            id = "8034",
            line = "4",
            lat = 45.09838, // ~150m south in 2s -> triggers isKinematicJumpImpossible on MaTO
            lon = 7.69774,
            ageSec = 1L,
            speedKmh = 42f,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        )
        val staleGttBehind = makeBus(
            id = "8034",
            line = "4",
            lat = 45.10069, // ~280m north of MaTO, 50s older -> completely normal travel speed (~20 km/h)!
            lon = 7.69926,
            ageSec = 51L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        )
        val mergedFast = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(freshMatoFast),
            gttVehicles = listOf(staleGttBehind),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            previousPoses = mapOf("8034" to prevPose),
        )
        assertEquals(1, mergedFast.size)
        assertEquals(
            "Stale 51s GTT consistent with normal travel must NOT yank fast MaTO tram backwards",
            "MaTO Live",
            mergedFast.first().sourceName,
        )
        assertEquals(45.09838, mergedFast.first().latitude, 0.0001)

        // Contrast: a genuine 3.5 km teleport MUST STILL be blocked even by the 51s-old GTT feed!
        val teleportMato = freshMatoFast.copy(latitude = 45.13200, longitude = 7.69900)
        val mergedTeleport = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(teleportMato),
            gttVehicles = listOf(staleGttBehind),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            previousPoses = mapOf("8034" to prevPose),
        )
        assertEquals(1, mergedTeleport.size)
        assertEquals(
            "Real 3.5 km MaTO teleport must still be blocked by GTT via kinematic_plausibility",
            "GTT Ufficiale",
            mergedTeleport.first().sourceName,
        )
    }

    @Test
    fun movingBeatsStuck_rejectsStale64sBusOneHistoricalJumpAtTerminus() {
        // Reproduces real Line 4 #8019 at Lepanto: parked on fresh MaTO (age 9s) while stale BusOne
        // (age 64s, 55s lag) finally caught up to an older coordinate 88m away.
        val matoParked = makeBus(
            id = "8019",
            line = "4",
            lat = 45.04785,
            lon = 7.66058,
            ageSec = 9L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        )
        val staleBusOneMoving = makeBus(
            id = "8019",
            line = "4",
            lat = 45.04852,
            lon = 7.66005,
            ageSec = 64L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        )
        val reports = mapOf(
            "MaTO Live" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "MaTO Live",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                crossSourceFrozen = false,
                observedNonDepotCount = 15,
                movingCount = 12,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = emptySet(),
                stuckVehicleIds = setOf("8019"),
                latestPositions = mapOf("8019" to (45.04785 to 7.66058)),
            ),
            "BusOne Proxy" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "BusOne Proxy",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                crossSourceFrozen = false,
                observedNonDepotCount = 100,
                movingCount = 80,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = setOf("8019"),
                stuckVehicleIds = emptySet(),
                latestPositions = mapOf("8019" to (45.04852 to 7.66005)),
            ),
        )
        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoParked),
            gttVehicles = emptyList(),
            busOneVehicles = listOf(staleBusOneMoving),
            nowMillis = baseNowMillis,
            focusLine = "4",
            sourceReports = reports,
        )
        assertEquals(1, merged.size)
        assertEquals(
            "Stale 64s BusOne snapshot must NOT beat 9s fresh MaTO via moving_beats_stuck",
            "MaTO Live",
            merged.first().sourceName,
        )
    }

    @Test
    fun offRouteTrafficLightPauseAndOuterTerminusLoop_avoidFlappingWhileKeepingGhostFilters() {
        // 1. Real Line 4 #812 case: off-route MaTO bus observed moving recently, paused 70s at a red light -> KEPT
        val offRouteRedLight = makeBus(
            id = "812",
            line = "4",
            lat = 45.10534,
            lon = 7.66391,
            ageSec = 3L,
            stationarySec = 70L,
            movedAgoSec = 70L,
            speedKmh = 0f,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        )
        assertFalse(
            "Previously moving off-route bus paused 70s at a red light must NOT blink off the map",
            GttFleetAnalyzer.isConfirmedMatoPhantom(offRouteRedLight, sampleRoute, baseNowMillis, healthyOfficialGtfsOnline = true),
        )

        // 2. Same off-route bus genuinely parked >105s (115s) -> DROPPED cleanly
        val offRouteParkedLong = offRouteRedLight.copy(
            stationarySinceMillis = baseNowMillis - 115_000L,
            lastMovedAtMillis = baseNowMillis - 115_000L,
        )
        assertTrue(
            "Off-route uncorroborated MaTO vehicle parked >= 105s must be dropped",
            GttFleetAnalyzer.isConfirmedMatoPhantom(offRouteParkedLong, sampleRoute, baseNowMillis, healthyOfficialGtfsOnline = true),
        )

        // 3. Off-route ghost NEVER observed moving (lastMovedAtMillis == null) sitting 65s -> DROPPED cleanly
        val neverMovedOffRouteGhost = offRouteRedLight.copy(
            stationarySinceMillis = baseNowMillis - 65_000L,
            lastMovedAtMillis = null,
        )
        assertTrue(
            "Never-moved off-route MaTO ghost sitting >= 60s must be dropped",
            GttFleetAnalyzer.isConfirmedMatoPhantom(neverMovedOffRouteGhost, sampleRoute, baseNowMillis, healthyOfficialGtfsOnline = true),
        )

        // 4. Outer terminus loop (~160m from start stop 45.0600,7.6600): brief 22s pause is NOT terminus yet,
        //    while genuine 45s layover IS terminus!
        val outerLoop22s = makeBus(
            id = "8019",
            line = "4",
            lat = 45.06145, // ~161m north along sampleRoute (on-route, >125m & <=190m)
            lon = 7.6600,
            ageSec = 4L,
            stationarySec = 22L,
            movedAgoSec = 22L,
            speedKmh = 0f,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live", "GTT Ufficiale"),
        )
        assertFalse(
            "Brief 22s stop at 161m outer terminus ring must not flicker into At Terminus",
            GttFleetAnalyzer.assess(outerLoop22s, sampleRoute, baseNowMillis).isAtTerminus,
        )
        val outerLoop45s = outerLoop22s.copy(
            stationarySinceMillis = baseNowMillis - 45_000L,
            lastMovedAtMillis = baseNowMillis - 45_000L,
        )
        assertTrue(
            "Sustained 45s wait in outer terminus loop must enter At Terminus",
            GttFleetAnalyzer.assess(outerLoop45s, sampleRoute, baseNowMillis).isAtTerminus,
        )
    }

    @Test
    fun divergingBusOneProxy_cannotHijackGttOrCorruptDirectionAndCapolinea() {
        // Reproduces exact Line 12 #9069 log (2026-12-09 18:38:05..18:39:00):
        // - GTT Official (age=12s) + MaTO retained (dist=0m) agree at 45.06324, 7.65947 brg=30° (dir=0)
        // - BusOne Proxy (age=2s) reports stale/opposite run 533m away at 45.05905, 7.65615 brg=207° (dir=1)
        val gttTrue = makeBus(
            id = "9069",
            line = "12",
            lat = 45.06324,
            lon = 7.65947,
            ageSec = 12L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        ).copy(bearing = 30f, directionId = null, tripId = null)

        val matoRetained = makeBus(
            id = "9069",
            line = "12",
            lat = 45.06324,
            lon = 7.65947,
            ageSec = 75L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
            isRetained = true,
        ).copy(bearing = 30f, directionId = 0, tripId = "TRIP_DIR0")

        val busOneOpposite = makeBus(
            id = "9069",
            line = "12",
            lat = 45.05905,
            lon = 7.65615,
            ageSec = 2L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        ).copy(bearing = 207f, directionId = 1, stopId = "OPP_STOP", tripId = "TRIP_DIR1")

        // Degraded BusOne health vs healthy GTT (from report: BusOne 189 mov / 260 stuck, GTT 402 mov / 44 stuck)
        val gttReport = com.tobus.data.realtime.health.SourceHealthReport(
            sourceName = "GTT Ufficiale",
            status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
            fleetFrozen = false,
            focusLineFrozen = false,
            observedNonDepotCount = 446,
            movingCount = 402,
            frozenDurationSeconds = 0L,
            confirmedMovingVehicleIds = setOf("9069"),
            stuckVehicleIds = emptySet(),
            latestPositions = mapOf("9069" to (45.06324 to 7.65947)),
        )
        val busOneReport = com.tobus.data.realtime.health.SourceHealthReport(
            sourceName = "BusOne Proxy",
            status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
            fleetFrozen = false,
            focusLineFrozen = false,
            observedNonDepotCount = 449,
            movingCount = 189,
            frozenDurationSeconds = 0L,
            confirmedMovingVehicleIds = emptySet(),
            stuckVehicleIds = List(260) { "S$it" }.toSet(),
            latestPositions = mapOf("9069" to (45.05905 to 7.65615)),
        )
        val reports = mapOf("GTT Ufficiale" to gttReport, "BusOne Proxy" to busOneReport)

        val mergedPoll1 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttTrue),
            busOneVehicles = listOf(busOneOpposite),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = reports,
            matoRetainedCandidates = listOf(matoRetained),
        ).single()

        assertEquals("GTT Ufficiale", mergedPoll1.sourceName)
        assertEquals(45.06324, mergedPoll1.latitude, 0.0001)
        assertEquals(30f, mergedPoll1.bearing ?: -1f, 0.01f)
        assertEquals(0, mergedPoll1.directionId)
        assertEquals("TRIP_DIR0", mergedPoll1.tripId)
        assertEquals("S2", mergedPoll1.stopId)

        // Even WITHOUT MaTO retained, GTT (moving, brg=30°, null directionId/stopId) winning over 25s-older
        // diverging BusOne (brg=207°, dir=1, stop=OPP_STOP) must NEVER borrow BusOne's directionId/stopId/tripId!
        val gttAloneFresh = gttTrue.copy(timestampSeconds = (baseNowMillis / 1000L) - 5L, stopId = null)
        val busOneOlder = busOneOpposite.copy(timestampSeconds = (baseNowMillis / 1000L) - 30L)
        val mergedNoMato = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttAloneFresh),
            busOneVehicles = listOf(busOneOlder),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = reports,
        ).single()
        assertEquals("GTT Ufficiale", mergedNoMato.sourceName)
        assertNull("Must NOT bleed opposite-direction directionId across 533m divergence", mergedNoMato.directionId)
        assertNull("Must NOT bleed opposite-direction stopId across 533m divergence", mergedNoMato.stopId)
        assertNull("Must NOT bleed opposite-direction tripId across 533m divergence", mergedNoMato.tripId)

        // Cold-start edge case: even if previousPoses held a solo BusOne pose 2s ago,
        // MaTO-corroborated GTT must NOT be locked out by Priority 0 kinematic_plausibility!
        val badBusOnePose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "12",
            lat = 45.05905,
            lon = 7.65615,
            timestampSeconds = (baseNowMillis / 1000L) - 4L,
            observedAtMillis = baseNowMillis - 2_000L,
            sourceName = "BusOne Proxy",
        )
        val recoveredFromBadPose = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttTrue.copy(timestampSeconds = (baseNowMillis / 1000L) - 14L)),
            busOneVehicles = listOf(busOneOpposite.copy(timestampSeconds = (baseNowMillis / 1000L) - 4L)),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = reports,
            previousPoses = mapOf("9069" to badBusOnePose),
            matoRetainedCandidates = listOf(matoRetained),
        ).single()
        assertEquals("GTT Ufficiale", recoveredFromBadPose.sourceName)
        assertEquals(45.06324, recoveredFromBadPose.latitude, 0.0001)

        // Contrast: when GTT IS frozen and BusOne IS moving, healthy BusOne failover STILL wins!
        val frozenGttReports = mapOf(
            "GTT Ufficiale" to gttReport.copy(
                fleetFrozen = true,
                status = com.tobus.data.realtime.health.SourceMotionStatus.FROZEN,
                confirmedMovingVehicleIds = emptySet(),
            ),
            "BusOne Proxy" to busOneReport.copy(
                confirmedMovingVehicleIds = setOf("9069"),
                stuckVehicleIds = emptySet(),
            ),
        )
        val frozenFailover = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttTrue),
            busOneVehicles = listOf(busOneOpposite),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = frozenGttReports,
        ).single()
        assertEquals("BusOne Proxy", frozenFailover.sourceName)
    }

    @Test
    fun safetyAudit_fastDriftEnrichment_sharpCurveHandover_andMatoGttGuard() {
        // 1. Fast aligned bus: MaTO (age=2s) + GTT (age=22s) ~210m apart along same heading -> STILL enriches trip metadata
        val matoFast = makeBus(
            id = "9014",
            line = "12",
            lat = 45.05190, // ~212m north of GTT
            lon = 7.65156,
            ageSec = 2L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        ).copy(bearing = 5f, directionId = null, tripId = null, stopId = null, nextStopId = null)
        val gttFastLag = makeBus(
            id = "9014",
            line = "12",
            lat = 45.05000,
            lon = 7.65156,
            ageSec = 22L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        ).copy(bearing = 5f, directionId = 0, tripId = "TRIP_FAST_0", stopId = "STOP_A", nextStopId = "STOP_B")

        val mergedFastEnriched = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoFast),
            gttVehicles = listOf(gttFastLag),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "12",
        ).single()
        assertEquals("MaTO Live", mergedFastEnriched.sourceName)
        assertEquals("TRIP_FAST_0", mergedFastEnriched.tripId)
        assertEquals(0, mergedFastEnriched.directionId)
        assertEquals("STOP_A", mergedFastEnriched.stopId)
        assertEquals("STOP_B", mergedFastEnriched.nextStopId)

        // 2. Healthy GTT Official (age=42s) vs BusOne Proxy (age=2s, 206m away):
        //    Measured on 30/12/2026 daytime recording: BusOne synthesizes header.timestamp on 94.3%
        //    of vehicles and extrapolates positions ahead of stopped buses (47 ping-pong jumps in 90 min).
        //    Healthy GTT Official keeps precedence; BusOne only wins if GTT is frozen or absent.
        val gttBeforeCurve = makeBus(
            id = "9022",
            line = "12",
            lat = 45.05000,
            lon = 7.65156,
            ageSec = 42L,
            sourceName = "GTT Ufficiale",
            sources = setOf("GTT Ufficiale"),
        ).copy(bearing = 10f, directionId = 0)
        val busOneAroundHairpin = makeBus(
            id = "9022",
            line = "12",
            lat = 45.05185, // ~206m away
            lon = 7.65156,
            ageSec = 2L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        ).copy(bearing = 185f, directionId = 0)
        val curveReports = mapOf(
            "GTT Ufficiale" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "GTT Ufficiale",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                observedNonDepotCount = 400,
                movingCount = 350,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = emptySet(),
                stuckVehicleIds = emptySet(),
                latestPositions = mapOf("9022" to (45.05000 to 7.65156)),
            ),
            "BusOne Proxy" to com.tobus.data.realtime.health.SourceHealthReport(
                sourceName = "BusOne Proxy",
                status = com.tobus.data.realtime.health.SourceMotionStatus.MOVING,
                fleetFrozen = false,
                focusLineFrozen = false,
                observedNonDepotCount = 400,
                movingCount = 350,
                frozenDurationSeconds = 0L,
                confirmedMovingVehicleIds = setOf("9022"),
                stuckVehicleIds = emptySet(),
                latestPositions = mapOf("9022" to (45.05185 to 7.65156)),
            ),
        )
        val mergedCurve = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttBeforeCurve),
            busOneVehicles = listOf(busOneAroundHairpin),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = curveReports,
        ).single()
        assertEquals("GTT Ufficiale", mergedCurve.sourceName)
        assertEquals(45.05000, mergedCurve.latitude, 0.0001)

        // 3. MaTO (age=28s) + GTT (age=12s) corroborated at exact same spot: Priority 3 puts MaTO(28s) as existing;
        //    diverging opposite BusOne (age=2s, 533m away) has leadSec=26s > 25s over MaTO, yet must STILL be guarded!
        val mato28 = makeBus(
            id = "9069",
            line = "12",
            lat = 45.06324,
            lon = 7.65947,
            ageSec = 28L,
            sourceName = "MaTO Live",
            sources = setOf("MaTO Live"),
        ).copy(bearing = 30f, directionId = 0, tripId = "TRIP_DIR0")
        val gtt12 = mato28.copy(
            timestampSeconds = (baseNowMillis / 1000L) - 12L,
            sourceName = "GTT Ufficiale",
            contributingSources = setOf("GTT Ufficiale"),
        )
        val busOneBogus2 = makeBus(
            id = "9069",
            line = "12",
            lat = 45.05905,
            lon = 7.65615,
            ageSec = 2L,
            sourceName = "BusOne Proxy",
            sources = setOf("BusOne Proxy"),
        ).copy(bearing = 207f, directionId = 1, tripId = "TRIP_DIR1")
        val mergedMatoGttGuard = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato28),
            gttVehicles = listOf(gtt12),
            busOneVehicles = listOf(busOneBogus2),
            nowMillis = baseNowMillis,
            focusLine = "12",
            sourceReports = mapOf(
                "GTT Ufficiale" to curveReports["GTT Ufficiale"]!!.copy(confirmedMovingVehicleIds = setOf("9069")),
                "BusOne Proxy" to curveReports["BusOne Proxy"]!!.copy(confirmedMovingVehicleIds = emptySet()),
            ),
        ).single()
        assertEquals("MaTO Live", mergedMatoGttGuard.sourceName)
        assertEquals(45.06324, mergedMatoGttGuard.latitude, 0.0001)
        assertEquals(0, mergedMatoGttGuard.directionId)
    }

    /**
     * Tram 8008 of line 4, 29/12/2026 from 11:41: BusOne stood still at 45.1159 for two minutes while GTT and MaTO, 241 m apart, had it over
     * a kilometre further on (the recording of GTT's feed says they were right). Each of the two looked impossible next to the last pose, which
     * was BusOne's, so they no longer confirmed each other and BusOne won again at every poll.
     */
    @Test
    fun mergeEngine_twoSourcesThatAgreeBeatTheOneThatStandsStill() {
        val poses = HashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
        fun source(name: String, lat: Double, lon: Double, atMillis: Long, ageSec: Long) =
            makeBus("8008", line = "4", lat = lat, lon = lon, sourceName = name, sources = setOf(name), speedKmh = null)
                .copy(timestampSeconds = atMillis / 1000L - ageSec, fetchedAtMillis = atMillis, bearing = null)
        poses["8008"] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4", lat = 45.11590, lon = 7.70920, timestampSeconds = baseNowSec - 13L, observedAtMillis = baseNowMillis - 10_000L,
            sourceName = "BusOne Proxy", lastPacketFetchedAtMillis = baseNowMillis - 10_000L,
        )
        val quarantined = mutableListOf<String>()
        val shownAt = mutableListOf<Double?>()
        // Four polls, the tram going north; BusOne never moves
        for (tick in 0..3) {
            val now = baseNowMillis + tick * 25_000L
            val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
                matoVehicles = listOf(source("MaTO Live", 45.12700 + tick * 0.0004, 7.71300, now, 1L)),
                gttVehicles = listOf(source("GTT Ufficiale", 45.12490 + tick * 0.0004, 7.71350, now, 22L)),
                busOneVehicles = listOf(source("BusOne Proxy", 45.11590, 7.70920, now, 10L)),
                nowMillis = now,
                focusLine = "4",
                previousPoses = poses,
            ).single()
            assertEquals("poll $tick", "MaTO Live", merged.sourceName)
            assertTrue("poll $tick: GTT confirms MaTO", "GTT Ufficiale" in merged.contributingSources)
            shownAt += GttVehicleMergeEngine.evaluateKinematicAnomalies(listOf(merged), poses, now) { b, _ -> quarantined.add(b.vehicleId) }
                .singleOrNull()?.latitude
        }
        assertTrue("never hidden: $quarantined", quarantined.isEmpty())
        assertTrue("where the tram really is within two polls: $shownAt", shownAt.drop(1).all { it != null && it > 45.125 })
    }

    /** The same two sources far apart from each other prove nothing: one alone must not move the vehicle by a kilometre. */
    @Test
    fun mergeEngine_twoSourcesFarApartDoNotConfirmEachOther() {
        fun source(name: String, lat: Double, ageSec: Long) =
            makeBus("8008", line = "4", lat = lat, lon = 7.70920, ageSec = ageSec, sourceName = name, sources = setOf(name), speedKmh = null).copy(bearing = null)
        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(source("MaTO Live", 45.13100, 1L)),
            gttVehicles = listOf(source("GTT Ufficiale", 45.10100, 22L)),
            busOneVehicles = listOf(source("BusOne Proxy", 45.11590, 10L)),
            nowMillis = baseNowMillis,
            focusLine = "4",
            previousPoses = mapOf(
                "8008" to GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = "4", lat = 45.11590, lon = 7.70920, timestampSeconds = baseNowSec - 13L, observedAtMillis = baseNowMillis - 10_000L,
                    sourceName = "BusOne Proxy", lastPacketFetchedAtMillis = baseNowMillis - 10_000L,
                ),
            ),
        ).single()
        assertEquals("BusOne Proxy", merged.sourceName)
    }
}
