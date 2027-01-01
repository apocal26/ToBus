package com.tobus.data.realtime.merge

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceMotionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Branch-coverage and ordering tests for [GttVehicleMergeEngine.mergeMultiSourceVehicles].
 */
class GttVehicleMergeEngineTest {

    private val nowSec = 1_798_620_000L
    private val nowMillis = nowSec * 1000L

    private fun bus(
        id: String,
        line: String = "4",
        lat: Double = 45.0600,
        lon: Double = 7.6600,
        tsSec: Long = nowSec - 10L,
        source: String = "GTT Ufficiale",
        sources: Set<String> = setOf(source),
        tripId: String? = null,
        directionId: Int? = null,
        bearing: Float? = null,
        speedKmh: Float? = null,
        stopId: String? = null,
        nextStopId: String? = null,
        delaySeconds: Int? = null,
        occupancyStatus: Int? = null,
        isRetained: Boolean = false,
        hasExplicitTimestamp: Boolean = true,
    ) = BusVehicle(
        entityId = "${source}_${id}_$line",
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = tripId,
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        timestampSeconds = tsSec,
        stopId = stopId,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = source,
        contributingSources = sources,
        delaySeconds = delaySeconds,
        nextStopId = nextStopId,
        fetchedAtMillis = nowMillis,
        isMqttRetained = isRetained,
        hasExplicitTimestamp = hasExplicitTimestamp,
        occupancyStatus = occupancyStatus,
    )

    private fun report(
        source: String,
        moving: Set<String> = emptySet(),
        stuck: Set<String> = emptySet(),
        fleetFrozen: Boolean = false,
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
        latestPositions = emptyMap(),
    )

    @Test
    fun outputOrder_preservesLinkedHashMapPositionOnSameKey_andMovesUpgradedKeyToEnd() {
        // Same-key merge updates in-place (preserving insertion order)
        val mato1 = bus(id = "9001", line = "5", tsSec = nowSec - 5L, source = "MaTO Live")
        val mato2 = bus(id = "9002", line = "5", tsSec = nowSec - 5L, source = "MaTO Live")
        val gtt1 = bus(id = "9001U", line = "5", tsSec = nowSec - 15L, source = "GTT Ufficiale", tripId = "T_9001")
        val gtt3 = bus(id = "9003U", line = "5", tsSec = nowSec - 10L, source = "GTT Ufficiale")

        val sameKeyOrder = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato1, mato2),
            gttVehicles = listOf(gtt1, gtt3),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(listOf("9001", "9002", "9003"), sameKeyOrder.map { it.vehicleId })
        assertEquals("T_9001", sameKeyOrder.first().tripId)

        // Key upgrade (existingKey="T88421" != preferredPhysicalId="9320") calls remove + put,
        // moving "9320" after "9002" (and before "9003" processed later)
        val matoFallback = bus(
            id = "T88421",
            line = "5",
            tsSec = nowSec - 2L,
            source = "MaTO Live",
            tripId = "gtt:T88421",
        )
        val matoOther = bus(
            id = "9002",
            line = "5",
            tsSec = nowSec - 3L,
            source = "MaTO Live",
            tripId = "T9002",
        )
        val gttPhysical = bus(
            id = "9320U",
            line = "5",
            tsSec = nowSec - 10L,
            source = "GTT Ufficiale",
            tripId = "T88421",
        )

        val upgradedOrder = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoFallback, matoOther),
            gttVehicles = listOf(gttPhysical, gtt3),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(listOf("9002", "9320", "9003"), upgradedOrder.map { it.vehicleId })
        assertEquals("MaTO Live", upgradedOrder[1].sourceName)
    }

    @Test
    fun rawListOrder_filtersRetainedInMatoVehicles_andEmitsRetainedDecisionBeforeEmptyReturn() {
        val retainedInsideMato = bus(id = "9010", line = "4", source = "MaTO Live", isRetained = true)
        val liveMato = bus(id = "9011", line = "4", source = "MaTO Live")
        val gtt = bus(id = "9012", line = "4", source = "GTT Ufficiale")
        val busOne = bus(id = "9013", line = "4", source = "BusOne Proxy")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(retainedInsideMato, liveMato),
            gttVehicles = listOf(gtt),
            busOneVehicles = listOf(busOne),
            nowMillis = nowMillis,
        )
        assertEquals(listOf("9011", "9012", "9013"), merged.map { it.vehicleId })

        // Empty allRaw early return happens AFTER retained corroboration (so onDecision is already invoked)
        val decisions = mutableListOf<PipelineBusDecision>()
        val emptyResult = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(retainedInsideMato),
            activeTripUpdates = emptyList(),
            onDecision = { decisions.add(it) },
        )
        assertTrue(emptyResult.isEmpty())
        assertEquals(1, decisions.size)
        assertEquals("RETAINED_STAGE", decisions.single().stage)
        assertEquals("retained_waiting_official_feeds", decisions.single().reason)
    }

    @Test
    fun retainedOfficialCorroboration_skipsZombieOfficial_prefersGttOverBusOne_handlesLineMismatchAndBusOneOnly() {
        val zombieGtt = bus(id = "9099", line = "4", tsSec = nowSec - 500L, source = "GTT Ufficiale")
        val freshGtt9001 = bus(id = "9001", line = "4", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        val freshGtt9003Line15 = bus(id = "9003", line = "15", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        // BusOne has #9001 far away (2 km north), but GTT already populated officialById via putIfAbsent
        val farBusOne9001 = bus(id = "9001", line = "4", lat = 45.0780, lon = 7.6600, tsSec = nowSec - 5L, source = "BusOne Proxy")
        // BusOne is the only official source for #9002
        val busOne9002 = bus(id = "9002", line = "4", lat = 45.0610, lon = 7.6610, tsSec = nowSec - 15L, source = "BusOne Proxy")

        val retZombieMatch = bus(id = "9099", line = "4", lat = 45.0600, lon = 7.6600, source = "MaTO Live", isRetained = true)
        val retLineMismatch = bus(id = "9003", line = "4", lat = 45.0600, lon = 7.6600, source = "MaTO Live", isRetained = true)
        val retGttMatch = bus(id = "9001", line = "4", lat = 45.0601, lon = 7.6601, tsSec = nowSec - 1L, source = "MaTO Live", isRetained = true)
        val retBusOneMatch = bus(id = "9002", line = "4", lat = 45.0611, lon = 7.6611, tsSec = nowSec - 1L, source = "MaTO Live", isRetained = true)

        val decisions = mutableListOf<PipelineBusDecision>()
        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(zombieGtt, freshGtt9001, freshGtt9003Line15),
            busOneVehicles = listOf(farBusOne9001, busOne9002),
            nowMillis = nowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(retZombieMatch, retLineMismatch, retGttMatch, retBusOneMatch),
            onDecision = { decisions.add(it) },
        )

        // Zombie GTT #9099 was ignored in officialById and dropped as zombie
        assertNull(merged.firstOrNull { it.vehicleId == "9099" })
        // #9001 promoted via GTT (not BusOne) with timestamp capped below GTT -> GTT wins coordinates
        val b9001 = merged.first { it.vehicleId == "9001" }
        assertEquals("GTT Ufficiale", b9001.sourceName)
        assertTrue("MaTO Live" in b9001.contributingSources)
        // #9002 promoted via BusOne: Priority 3 (real_gps_beats_busone_proxy) keeps the promoted
        // MaTO Live record ahead of solo BusOne while BusOne corroborates (recorded current behavior)
        val b9002 = merged.first { it.vehicleId == "9002" }
        assertEquals("MaTO Live", b9002.sourceName)
        assertTrue("BusOne Proxy" in b9002.contributingSources)

        val retainedDecisions = decisions.filter { it.stage == "RETAINED_STAGE" }
        assertEquals(
            listOf(
                "9099:STAGED:retained_no_official_match",
                "9003:STAGED:retained_line_mismatch(ret=4,off=15)",
                "9001:PROMOTED:retained_corroborated_by_GTT",
                "9002:PROMOTED:retained_corroborated_by_BusOne",
            ),
            retainedDecisions.map { "${it.vehicleId}:${it.action}:${it.reason}" },
        )
        assertTrue(retainedDecisions[2].detail.contains("cappedTs=${nowSec - 10L - 26L}"))

        // Also verify retained_line_mismatch logs when focusLine matches the official match line ("15")
        val focusMatchDecisions = mutableListOf<PipelineBusDecision>()
        GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(freshGtt9003Line15),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "15",
            matoRetainedCandidates = listOf(retLineMismatch),
            onDecision = { focusMatchDecisions.add(it) },
        )
        assertTrue(
            focusMatchDecisions.any {
                it.stage == "RETAINED_STAGE" && it.reason == "retained_line_mismatch(ret=4,off=15)"
            },
        )
    }

    @Test
    fun freshnessThreshold_enforcesThreeOf25Quorum_handlesNoExplicitTs_normalizesMillis_andSkipsBlankVid() {
        // 25 explicit-timestamp vehicles: 2 fresh (< 3) -> zombie filter stays OFF
        val twoFreshAnd23Zombies = (1..2).map { i ->
            bus(id = "800$i", tsSec = nowSec - 10L, source = "GTT Ufficiale", hasExplicitTimestamp = true)
        } + (3..25).map { i ->
            bus(id = "80${10 + i}", tsSec = nowSec - 500L, source = "GTT Ufficiale", hasExplicitTimestamp = true)
        }
        val keptAll25 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = twoFreshAnd23Zombies,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(25, keptAll25.size)

        // 25 explicit-timestamp vehicles: 3 fresh (>= 3) -> zombie filter turns ON
        val threeFreshAnd22Zombies = (1..3).map { i ->
            bus(id = "800$i", tsSec = nowSec - 10L, source = "GTT Ufficiale", hasExplicitTimestamp = true)
        } + (4..25).map { i ->
            bus(id = "80${10 + i}", tsSec = nowSec - 500L, source = "GTT Ufficiale", hasExplicitTimestamp = true)
        }
        val keptOnly3 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = threeFreshAnd22Zombies,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(listOf("8001", "8002", "8003"), keptOnly3.map { it.vehicleId })

        // No explicit-timestamp vehicles (and no MaTO live): fallback branch inspects allRaw timestamps
        val noExplicitFresh = bus(id = "8101", tsSec = (nowSec - 15L) * 1000L, source = "GTT Ufficiale", hasExplicitTimestamp = false)
        val noExplicitZombie = bus(id = "8102", tsSec = (nowSec - 500L) * 1000L, source = "GTT Ufficiale", hasExplicitTimestamp = false)
        val blankVidZombie = bus(id = "   ", tsSec = nowSec - 500L, source = "GTT Ufficiale", hasExplicitTimestamp = false)
        val decisions = mutableListOf<PipelineBusDecision>()

        val noExplicitMerged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(noExplicitFresh, noExplicitZombie, blankVidZombie),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            onDecision = { decisions.add(it) },
        )
        assertEquals(listOf("8101"), noExplicitMerged.map { it.vehicleId })
        assertEquals(nowSec - 15L, noExplicitMerged.single().timestampSeconds)
        // Blank vid must be skipped BEFORE zombie decision logging
        assertEquals(listOf("8102"), decisions.filter { it.stage == "MERGE_ZOMBIE" }.map { it.vehicleId })
    }

    @Test
    fun winnerLadder_coversExistingKinematicWin_movingBeatsStuckPositive_andMatoWindowExceeded() {
        // 1. Priority 0 (existingCanBeatVByKinematics): plausible MaTO existing beats teleporting GTT incoming
        val prevPose = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = "4",
            lat = 45.0600,
            lon = 7.6600,
            timestampSeconds = nowSec - 10L,
            observedAtMillis = nowMillis - 6_000L,
            sourceName = "MaTO Live",
        )
        val matoPlausible = bus(id = "8001", lat = 45.0603, lon = 7.6601, tsSec = nowSec - 4L, source = "MaTO Live")
        val gttTeleport = bus(id = "8001", lat = 45.0950, lon = 7.6700, tsSec = nowSec - 2L, source = "GTT Ufficiale")
        val kinDecisions = mutableListOf<PipelineBusDecision>()

        val kinMerged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoPlausible),
            gttVehicles = listOf(gttTeleport),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            previousPoses = mapOf("8001" to prevPose),
            onDecision = { kinDecisions.add(it) },
        ).single()
        assertEquals("MaTO Live", kinMerged.sourceName)
        assertTrue(kinDecisions.any { it.stage == "MERGE" && it.reason == "MaTO>GTT(kinematic_plausibility)" })

        // 2. Priority 2 (moving_beats_stuck positive): moving GTT (15s lag <= 30s, ~600m away) beats stuck MaTO
        val matoStuck = bus(id = "8002", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 5L, source = "MaTO Live")
        val gttMoving = bus(id = "8002", lat = 45.0654, lon = 7.6600, tsSec = nowSec - 20L, source = "GTT Ufficiale")
        val moveDecisions = mutableListOf<PipelineBusDecision>()

        val moveMerged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoStuck),
            gttVehicles = listOf(gttMoving),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = mapOf(
                "MaTO Live" to report("MaTO Live", stuck = setOf("8002")),
                "GTT Ufficiale" to report("GTT Ufficiale", moving = setOf("8002")),
            ),
            onDecision = { moveDecisions.add(it) },
        ).single()
        assertEquals("GTT Ufficiale", moveMerged.sourceName)
        assertTrue(moveDecisions.any { it.stage == "MERGE" && it.reason == "GTT>MaTO(moving_beats_stuck)" })

        // 3. Priority 4 (mato_precedence_window exceeded): GTT > 25s newer than MaTO wins
        val matoOlder = bus(id = "8003", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 40L, source = "MaTO Live")
        val gttNewer = bus(id = "8003", lat = 45.0602, lon = 7.6600, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        val windowMerged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoOlder),
            gttVehicles = listOf(gttNewer),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
        ).single()
        assertEquals("GTT Ufficiale", windowMerged.sourceName)
    }

    @Test
    fun winnerLadder_symmetricBranchesAndTieBreakers() {
        // 1. Symmetric Priority 3: v is real GPS (GTT) vs existing is solo BusOne (fresh real GPS -> GTT wins)
        val existingBusOne = bus(id = "8010", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 1L, source = "BusOne Proxy")
        val incomingGtt = bus(id = "8010", lat = 45.0630, lon = 7.6600, tsSec = nowSec - 20L, source = "GTT Ufficiale")
        val p3Decisions = mutableListOf<PipelineBusDecision>()

        val p3Win = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(existingBusOne),
            gttVehicles = listOf(incomingGtt),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            onDecision = { p3Decisions.add(it) },
        ).single()
        assertEquals("GTT Ufficiale", p3Win.sourceName)
        assertTrue(p3Decisions.any { it.stage == "MERGE" && it.reason == "GTT>BusOne(real_gps_beats_busone_proxy)" })

        // 2. Symmetric Priority 3 gap-fill: v is silent travelling real GPS (>75s) vs existing BusOne -> BusOne keeps win
        val incomingSilentGtt = bus(id = "8011", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 80L, source = "GTT Ufficiale")
        val existingBusOneAhead = bus(id = "8011", lat = 45.0640, lon = 7.6600, tsSec = nowSec - 1L, source = "BusOne Proxy")
        val p3GapFill = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(existingBusOneAhead),
            gttVehicles = listOf(incomingSilentGtt),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "4",
            sourceReports = mapOf(
                "GTT Ufficiale" to report("GTT Ufficiale", moving = setOf("8011")),
                "BusOne Proxy" to report("BusOne Proxy", moving = setOf("8011")),
            ),
        ).single()
        assertEquals("BusOne Proxy", p3GapFill.sourceName)

        // 3. Symmetric Priority 4: incoming MaTO vs existing non-MaTO (GTT) within 25s, beyond 25s, and with existing ts <= 0
        val existingGtt = bus(id = "8012", lat = 45.0600, lon = 7.6600, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        val incomingMatoWithin = bus(id = "8012", lat = 45.0601, lon = 7.6600, tsSec = nowSec - 30L, source = "MaTO Live")
        val incomingMatoBeyond = bus(id = "8012", lat = 45.0601, lon = 7.6600, tsSec = nowSec - 40L, source = "MaTO Live")

        val matoWithinWins = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(existingGtt),
            gttVehicles = listOf(incomingMatoWithin),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        ).single()
        assertEquals("MaTO Live", matoWithinWins.sourceName)

        val gttBeyondWins = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(existingGtt),
            gttVehicles = listOf(incomingMatoBeyond),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        ).single()
        assertEquals("GTT Ufficiale", gttBeyondWins.sourceName)

        val matoOverZeroTs = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(existingGtt.copy(timestampSeconds = 0L)),
            gttVehicles = listOf(incomingMatoBeyond),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        ).single()
        assertEquals("MaTO Live", matoOverZeroTs.sourceName)

        // 4. Tie-breakers at equal timestamp:
        //    - MaTO vs MaTO -> existing wins
        val matoA = bus(id = "8020", lat = 45.0600, tsSec = nowSec - 10L, source = "MaTO Live")
        val matoB = bus(id = "8020", lat = 45.0602, tsSec = nowSec - 10L, source = "MaTO Live")
        assertEquals(
            45.0600,
            GttVehicleMergeEngine.mergeMultiSourceVehicles(listOf(matoA), listOf(matoB), emptyList(), nowMillis).single().latitude,
            0.00001,
        )
        //    - GTT vs GTT -> existing wins
        val gttA = bus(id = "8021", lat = 45.0600, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        val gttB = bus(id = "8021", lat = 45.0602, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        assertEquals(
            45.0600,
            GttVehicleMergeEngine.mergeMultiSourceVehicles(emptyList(), listOf(gttA, gttB), emptyList(), nowMillis).single().latitude,
            0.00001,
        )
        //    - Non-MaTO/non-GTT/non-BusOne existing vs incoming GTT at equal timestamp -> incoming GTT wins
        val otherSrc = bus(id = "8022", lat = 45.0600, tsSec = nowSec - 10L, source = "GTT GTFS-RT")
        val gttTie = bus(id = "8022", lat = 45.0602, tsSec = nowSec - 10L, source = "GTT Ufficiale")
        assertEquals(
            "GTT Ufficiale",
            GttVehicleMergeEngine.mergeMultiSourceVehicles(listOf(otherSrc), listOf(gttTie), emptyList(), nowMillis).single().sourceName,
        )
        //    - BusOne vs BusOne at equal timestamp -> else branch, existing wins
        val busOneA = bus(id = "8023", lat = 45.0600, tsSec = nowSec - 10L, source = "BusOne Proxy")
        val busOneB = bus(id = "8023", lat = 45.0602, tsSec = nowSec - 10L, source = "BusOne Proxy")
        assertEquals(
            45.0600,
            GttVehicleMergeEngine.mergeMultiSourceVehicles(emptyList(), emptyList(), listOf(busOneA, busOneB), nowMillis).single().latitude,
            0.00001,
        )
    }

    @Test
    fun onDecision_preservesExactStageOrder_andLogsLineSwitchWhenFocusedOnLosingLine() {
        val retainedUnmatched = bus(id = "9099", line = "12", source = "MaTO Live", isRetained = true)
        val zombieGtt = bus(id = "9098", line = "12", tsSec = nowSec - 500L, source = "GTT Ufficiale")
        val matoLine14 = bus(id = "9523", line = "14", tsSec = nowSec - 5L, source = "MaTO Live")
        val gttLine12 = bus(id = "9523", line = "12", tsSec = nowSec - 20L, source = "GTT Ufficiale")
        val decisions = mutableListOf<PipelineBusDecision>()

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoLine14),
            gttVehicles = listOf(zombieGtt, gttLine12),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            focusLine = "12",
            matoRetainedCandidates = listOf(retainedUnmatched),
            onDecision = { decisions.add(it) },
        )

        assertEquals(listOf("9523"), merged.map { it.vehicleId })
        assertEquals("14", merged.single().lineCode)
        assertEquals(listOf("RETAINED_STAGE", "MERGE_ZOMBIE", "MERGE"), decisions.map { it.stage })
        assertEquals("9523", decisions[2].vehicleId)
        assertEquals("14", decisions[2].lineCode)
        assertTrue(decisions[2].detail.contains("lineSwitch=12->14"))
    }

    @Test
    fun fieldBorrowing_distinguishesLoserStaleDivergedTripBorrow_over240mNoBearing_andAlwaysBorrowedDelay() {
        // 1. loserStaleDiverged (real_gps_beats_busone_proxy) with 40m <= dist (~100m) < 180m:
        //    allowTripBorrow = true -> borrows directionId and tripId ONLY, never bearing/stopId/speedKmh/delay/occupancy
        val gttClean = bus(
            id = "8030",
            lat = 45.0600,
            lon = 7.6600,
            tsSec = nowSec - 5L,
            source = "GTT Ufficiale",
            bearing = null,
            directionId = null,
            tripId = null,
            stopId = null,
            speedKmh = null,
            delaySeconds = null,
            occupancyStatus = null,
        )
        val busOneNearDiverged = bus(
            id = "8030",
            lat = 45.0609, // ~100m north
            lon = 7.6600,
            tsSec = nowSec - 10L,
            source = "BusOne Proxy",
            bearing = 90f,
            directionId = 1,
            tripId = "TRIP_BORROW_1",
            stopId = "STOP_1",
            speedKmh = 25f,
            delaySeconds = 45,
            occupancyStatus = 5,
        )
        val divergedBorrowed = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(gttClean),
            busOneVehicles = listOf(busOneNearDiverged),
            nowMillis = nowMillis,
        ).single()
        assertEquals("GTT Ufficiale", divergedBorrowed.sourceName)
        assertEquals(1, divergedBorrowed.directionId)
        assertEquals("TRIP_BORROW_1", divergedBorrowed.tripId)
        assertNull(divergedBorrowed.bearing)
        assertNull(divergedBorrowed.stopId)
        assertNull(divergedBorrowed.speedKmh)
        assertNull(divergedBorrowed.delaySeconds)
        assertNull(divergedBorrowed.occupancyStatus)

        // 2. Normal branch with 240m <= dist (~280m) <= maxExpectedSameTripDriftMeters (140 + 18*12 = 356m):
        //    allowMetadataBorrow = true, allowBearingBorrow = false
        val mato280 = bus(
            id = "8031",
            lat = 45.0625, // ~278m north of GTT
            lon = 7.6600,
            tsSec = nowSec - 2L,
            source = "MaTO Live",
        )
        val gtt280 = bus(
            id = "8031",
            lat = 45.0600,
            lon = 7.6600,
            tsSec = nowSec - 20L,
            source = "GTT Ufficiale",
            bearing = 90f,
            directionId = 0,
            tripId = "TRIP_280",
            stopId = "STOP_280",
            nextStopId = "NEXT_280",
            speedKmh = 30f,
        )
        val noBearing280 = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(mato280),
            gttVehicles = listOf(gtt280),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        ).single()
        assertEquals("MaTO Live", noBearing280.sourceName)
        assertEquals(0, noBearing280.directionId)
        assertEquals("TRIP_280", noBearing280.tripId)
        assertEquals("STOP_280", noBearing280.stopId)
        assertEquals("NEXT_280", noBearing280.nextStopId)
        assertEquals(30f, noBearing280.speedKmh ?: -1f, 0.01f)
        assertNull("Bearing must NOT be borrowed at >= 240m", noBearing280.bearing)

        // 3. Normal branch with allowMetadataBorrow = false (ageDeltaSec = 198 >= 180):
        //    delaySeconds is STILL borrowed while directionId/stopId/tripId/bearing stay null
        val matoFresh = bus(
            id = "8032",
            lat = 45.0600,
            lon = 7.6600,
            tsSec = nowSec - 2L,
            source = "MaTO Live",
        )
        val gttOldSameSpot = bus(
            id = "8032",
            lat = 45.0600,
            lon = 7.6600,
            tsSec = nowSec - 200L,
            source = "GTT Ufficiale",
            bearing = 90f,
            directionId = 1,
            tripId = "TRIP_OLD",
            stopId = "STOP_OLD",
            delaySeconds = 90,
        )
        val delayOnlyBorrowed = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(matoFresh),
            gttVehicles = listOf(gttOldSameSpot),
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        ).single()
        assertEquals("MaTO Live", delayOnlyBorrowed.sourceName)
        assertEquals(90, delayOnlyBorrowed.delaySeconds)
        assertNull(delayOnlyBorrowed.directionId)
        assertNull(delayOnlyBorrowed.tripId)
        assertNull(delayOnlyBorrowed.stopId)
        assertNull(delayOnlyBorrowed.bearing)
    }
}
