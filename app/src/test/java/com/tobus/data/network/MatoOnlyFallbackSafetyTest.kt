package com.tobus.data.network

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopTimePrediction
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Safety & regression verification for the strictly-gated MaTO-only evening fallback:
 * 1. Daytime behavior (whenever GTT Ufficiale or BusOne Proxy has vehicles) is 100% unchanged.
 * 2. Stationary live promotion in MaTO-only fallback requires either an advancing fresh explicit
 *    GPS timestamp or two live non-retained frames >= 8s apart, and NEVER promotes depot/stale frames.
 * 3. TripUpdates retained corroboration fires ONLY when both GTT and BusOne return 0 vehicles,
 *    and strictly blocks stale TripUpdates, finished trips, depot buses, line/trip mismatches,
 *    timestamp-less/trip-less ghosts, and any duplicate with live MaTO vehicles.
 * 4. Adaptive live TTL expands to 210s ONLY in MaTO-only fallback and reverts immediately to 120s.
 */
class MatoOnlyFallbackSafetyTest {

    private val baseNowMillis = 1_760_000_000_000L
    private val baseNowSec = baseNowMillis / 1000L

    // Central Turin coordinate far from all GTT depots (Piazza Castello area)
    private val centralLat = 45.0709
    private val centralLon = 7.6857

    // Inside GTT Gerbido depot (Via Paolo Gorini 26)
    private val gerbidoLat = 45.0393
    private val gerbidoLon = 7.5882

    @Before
    fun setUp() {
        ToBusDiagnosticsLog.clear()
    }

    private fun makeBus(
        id: String,
        line: String = "4",
        lat: Double = centralLat,
        lon: Double = centralLon,
        tsSec: Long = baseNowSec - 10L,
        fetchedAtMillis: Long = baseNowMillis,
        tripId: String? = "trip_4_evening_1",
        speedKmh: Float? = null,
        sourceName: String = "MaTO Live",
        isRetained: Boolean = false,
        hasExplicitTimestamp: Boolean = false,
    ): BusVehicle = BusVehicle(
        entityId = "${sourceName}_${id}_$line",
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = tripId,
        directionId = 0,
        latitude = lat,
        longitude = lon,
        bearing = 90f,
        speedKmh = speedKmh,
        timestampSeconds = tsSec,
        stopId = "100",
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = sourceName,
        contributingSources = setOf(sourceName),
        fetchedAtMillis = fetchedAtMillis,
        isMqttRetained = isRetained,
        hasExplicitTimestamp = hasExplicitTimestamp,
    )

    private fun makeActiveTripUpdate(
        tripId: String? = "trip_4_evening_1",
        vehicleId: String? = "8014",
        routeId: String? = "4U",
        tsSec: Long = baseNowSec - 25L,
        upcomingEpochSec: Long = baseNowSec + 180L,
    ): TripDelayInfo = TripDelayInfo(
        tripId = tripId,
        vehicleId = vehicleId,
        routeId = routeId,
        delaySeconds = 60,
        nextStopId = "3366",
        timestampSeconds = tsSec,
        stopPredictions = listOf(
            StopTimePrediction(
                stopId = "3366",
                arrivalEpochSeconds = upcomingEpochSec,
                departureEpochSeconds = upcomingEpochSec,
                delaySeconds = 60,
            ),
        ),
        directionId = 0,
    )

    // -------------------------------------------------------------------------
    // 1. Daytime invariants (matoOnlyFallbackActive = false / official online)
    // -------------------------------------------------------------------------

    @Test
    fun daytime_stationaryLiveFrame_remainsStrictlyBlockedEvenAcrossMultiplePublishes() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        client.focusedLine = "4"
        assertFalse("Default fallback flag must be false", client.isMatoOnlyFallbackActive())

        val retained = makeBus(id = "8014", isRetained = true, fetchedAtMillis = baseNowMillis)
        client.upsertMqttVehicle(retained, isRetained = true)

        // Two stationary non-retained live frames 15s apart -> MUST remain blocked in daytime
        val live1 = retained.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 5_000L)
        val live2 = retained.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 20_000L)
        client.upsertMqttVehicle(live1, isRetained = false)
        client.upsertMqttVehicle(live2, isRetained = false)

        assertTrue(
            "Daytime stationary live frames (<=12m, no speed) must remain staged",
            client.snapshotFreshVehicles(baseNowMillis + 20_000L).isEmpty(),
        )
        assertEquals(1, client.snapshotRetainedCandidates(baseNowMillis + 20_000L).size)
    }

    @Test
    fun daytime_tripUpdatesNeverPromotesRetainedWhenOfficialFeedHasVehicles() {
        val retained8014 = makeBus(id = "8014", isRetained = true, fetchedAtMillis = baseNowMillis)
        val otherOfficialBus = makeBus(
            id = "8099",
            line = "15",
            sourceName = "GTT Ufficiale",
            hasExplicitTimestamp = true,
        )
        val freshTu = makeActiveTripUpdate(tripId = "trip_4_evening_1", vehicleId = "8014", routeId = "4U")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = listOf(otherOfficialBus),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(retained8014),
            activeTripUpdates = listOf(freshTu),
        )

        assertEquals(
            "When GTT Ufficiale is populated (daytime), TripUpdates must NEVER promote uncorroborated retained #8014",
            listOf("8099"),
            merged.map { it.vehicleId },
        )
    }

    // -------------------------------------------------------------------------
    // 2. Evening MaTO-only stationary live promotion
    // -------------------------------------------------------------------------

    @Test
    fun eveningFallback_singleStationaryLiveFrame_doesNotPromote_secondFrameAfter8sDoesPromote() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        client.focusedLine = "4"
        client.setMatoOnlyFallbackActive(true)

        val retained = makeBus(id = "8014", isRetained = true, fetchedAtMillis = baseNowMillis)
        client.upsertMqttVehicle(retained, isRetained = true)

        // 1st stationary live frame: armed only, NOT yet promoted (immune to single glitch)
        val live1 = retained.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 3_000L)
        client.upsertMqttVehicle(live1, isRetained = false)
        assertTrue(client.snapshotFreshVehicles(baseNowMillis + 3_000L).isEmpty())

        // Frame too close in time (+4s after live1 < 8s): still NOT promoted
        val liveTooSoon = retained.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 7_000L)
        client.upsertMqttVehicle(liveTooSoon, isRetained = false)
        assertTrue(client.snapshotFreshVehicles(baseNowMillis + 7_000L).isEmpty())

        // 2nd distinct live frame >= 8s after live1: promoted cleanly with zero duplicates!
        val live2 = retained.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 15_000L)
        client.upsertMqttVehicle(live2, isRetained = false)

        val live = client.snapshotFreshVehicles(baseNowMillis + 15_000L)
        assertEquals(listOf("8014"), live.map { it.vehicleId })
        assertTrue(client.snapshotRetainedCandidates(baseNowMillis + 15_000L).isEmpty())
    }

    @Test
    fun eveningFallback_advancingFreshExplicitTimestamp_promotesStationaryBus_butBlocksStaleAndDepot() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        client.focusedLine = "4"
        client.setMatoOnlyFallbackActive(true)

        // Case A: Advancing fresh explicit GPS timestamp -> promotes immediately
        val retainedFresh = makeBus(
            id = "8014",
            isRetained = true,
            hasExplicitTimestamp = true,
            tsSec = baseNowSec - 30L,
            fetchedAtMillis = baseNowMillis,
        )
        client.upsertMqttVehicle(retainedFresh, isRetained = true)
        client.upsertMqttVehicle(
            retainedFresh.copy(
                isMqttRetained = false,
                timestampSeconds = baseNowSec - 5L,
                fetchedAtMillis = baseNowMillis + 2_000L,
            ),
            isRetained = false,
        )
        assertEquals(listOf("8014"), client.snapshotFreshVehicles(baseNowMillis + 2_000L).map { it.vehicleId })

        // Case B: Stale explicit GPS timestamp (>120s old) -> blocked even with 2 hits
        val retainedStale = makeBus(
            id = "8020",
            isRetained = true,
            hasExplicitTimestamp = true,
            tsSec = baseNowSec - 300L,
            fetchedAtMillis = baseNowMillis,
        )
        client.upsertMqttVehicle(retainedStale, isRetained = true)
        client.upsertMqttVehicle(
            retainedStale.copy(isMqttRetained = false, timestampSeconds = baseNowSec - 250L, fetchedAtMillis = baseNowMillis + 5_000L),
            isRetained = false,
        )
        client.upsertMqttVehicle(
            retainedStale.copy(isMqttRetained = false, timestampSeconds = baseNowSec - 240L, fetchedAtMillis = baseNowMillis + 20_000L),
            isRetained = false,
        )
        assertFalse(client.snapshotFreshVehicles(baseNowMillis + 20_000L).any { it.vehicleId == "8020" })

        // Case C: Parked inside Gerbido depot -> blocked even with 2 hits
        val retainedDepot = makeBus(
            id = "8030",
            lat = gerbidoLat,
            lon = gerbidoLon,
            isRetained = true,
            fetchedAtMillis = baseNowMillis,
        )
        client.upsertMqttVehicle(retainedDepot, isRetained = true)
        client.upsertMqttVehicle(
            retainedDepot.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 3_000L),
            isRetained = false,
        )
        client.upsertMqttVehicle(
            retainedDepot.copy(isMqttRetained = false, fetchedAtMillis = baseNowMillis + 20_000L),
            isRetained = false,
        )
        assertFalse(client.snapshotFreshVehicles(baseNowMillis + 20_000L).any { it.vehicleId == "8030" })
    }

    // -------------------------------------------------------------------------
    // 3. Evening MaTO-only TripUpdates corroboration (zero ghosts / zero duplicates)
    // -------------------------------------------------------------------------

    @Test
    fun eveningFallback_tripUpdatesCorroboratesActiveMatchingTrip_andKeepsNonOfficialSourceSemantics() {
        val retained8014 = makeBus(
            id = "8014",
            line = "4",
            tripId = "trip_4_evening_1",
            isRetained = true,
            hasExplicitTimestamp = false,
            fetchedAtMillis = baseNowMillis - 5_000L,
        )
        val freshTu = makeActiveTripUpdate(
            tripId = "trip_4_evening_1",
            vehicleId = "8014",
            routeId = "4U",
        )
        val decisions = mutableListOf<PipelineBusDecision>()

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(retained8014),
            activeTripUpdates = listOf(freshTu),
            onDecision = { decisions.add(it) },
        )

        assertEquals(listOf("8014"), merged.map { it.vehicleId })
        assertEquals("MaTO Live", merged.first().sourceName)
        assertFalse(
            "TripUpdates-corroborated retained bus must NOT claim official GTFS GPS corroboration",
            merged.first().hasOfficialGtfsCorroboration(),
        )
        assertTrue(decisions.any { it.reason == "retained_corroborated_by_trip_updates_mato_only" })
    }

    @Test
    fun eveningFallback_tripUpdatesRejectsStaleFinishedMismatchDepotAndTimestamplessVehicleOnlyGhosts() {
        // 1. Stale TripUpdate (250s old > 180s)
        val staleTu = makeActiveTripUpdate(tripId = "t_stale", vehicleId = "8011", tsSec = baseNowSec - 250L)
        val candStaleTu = makeBus(id = "8011", tripId = "t_stale", isRetained = true)

        // 2. Finished TripUpdate (last stop was 5 minutes ago)
        val finishedTu = makeActiveTripUpdate(tripId = "t_done", vehicleId = "8012", upcomingEpochSec = baseNowSec - 300L)
        val candFinished = makeBus(id = "8012", tripId = "t_done", isRetained = true)

        // 3. Different line in TripUpdate (route 15 vs retained line 4)
        val wrongLineTu = makeActiveTripUpdate(tripId = "t_line", vehicleId = "8013", routeId = "15U")
        val candWrongLine = makeBus(id = "8013", line = "4", tripId = "t_line", isRetained = true)

        // 4. Timestamp-less AND trip-less retained packet matching vehicleId alone (2-hour-old shift ghost!)
        val vehOnlyTu = makeActiveTripUpdate(tripId = "t_new_shift", vehicleId = "8015", routeId = "4U")
        val candGhostNoTripNoTs = makeBus(
            id = "8015",
            line = "4",
            tripId = null,
            isRetained = true,
            hasExplicitTimestamp = false,
        )

        // 5. Old tripId mismatch on same physical vehicleId (even with fresh explicit ts)
        val tripMismatchTu = makeActiveTripUpdate(tripId = "t_2130", vehicleId = "8016", routeId = "4U")
        val candOldTrip = makeBus(
            id = "8016",
            line = "4",
            tripId = "t_1700",
            isRetained = true,
            hasExplicitTimestamp = true,
            tsSec = baseNowSec - 20L,
        )

        // 6. Bus inside GTT depot
        val depotTu = makeActiveTripUpdate(tripId = "t_depot", vehicleId = "8017", routeId = "4U")
        val candDepot = makeBus(
            id = "8017",
            line = "4",
            lat = gerbidoLat,
            lon = gerbidoLon,
            tripId = "t_depot",
            isRetained = true,
        )

        // 7. TripUpdate points to a DIFFERENT physical bus (#8099) than retained (#8018) on same tripId
        val diffVehTu = makeActiveTripUpdate(tripId = "t_shared", vehicleId = "8099", routeId = "4U")
        val candWrongVeh = makeBus(id = "8018", line = "4", tripId = "t_shared", isRetained = true)

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(
                candStaleTu,
                candFinished,
                candWrongLine,
                candGhostNoTripNoTs,
                candOldTrip,
                candDepot,
                candWrongVeh,
            ),
            activeTripUpdates = listOf(
                staleTu,
                finishedTu,
                wrongLineTu,
                vehOnlyTu,
                tripMismatchTu,
                depotTu,
                diffVehTu,
            ),
        )

        assertTrue(
            "ALL ghost/stale/mismatch/depot retained candidates must be rejected, got: ${merged.map { it.vehicleId }}",
            merged.isEmpty(),
        )
    }

    @Test
    fun eveningFallback_tripUpdatesNeverCreatesDuplicateWhenBusOrTripAlreadyLive() {
        val liveBus = makeBus(
            id = "8014",
            line = "4",
            lat = centralLat + 0.002,
            lon = centralLon + 0.002,
            tripId = "trip_4_evening_1",
            isRetained = false,
            fetchedAtMillis = baseNowMillis,
        )
        val retainedSameId = makeBus(
            id = "8014",
            line = "4",
            tripId = "trip_4_evening_1",
            isRetained = true,
            fetchedAtMillis = baseNowMillis - 10_000L,
        )
        val retainedSyntheticSameTrip = makeBus(
            id = "trip_4_evening_1",
            line = "4",
            tripId = "trip_4_evening_1",
            isRetained = true,
            fetchedAtMillis = baseNowMillis - 10_000L,
        )
        val freshTu = makeActiveTripUpdate(tripId = "trip_4_evening_1", vehicleId = "8014", routeId = "4U")

        val merged = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = listOf(liveBus),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "4",
            matoRetainedCandidates = listOf(retainedSameId, retainedSyntheticSameTrip),
            activeTripUpdates = listOf(freshTu),
        )

        assertEquals(1, merged.size)
        assertEquals("8014", merged.first().vehicleId)
        assertEquals(centralLat + 0.002, merged.first().latitude, 0.00001)
    }

    // -------------------------------------------------------------------------
    // 4. Adaptive TTL (210s in MaTO-only fallback, strictly 120s in daytime)
    // -------------------------------------------------------------------------

    @Test
    fun adaptiveTtl_expandsTo210sOnlyInMatoOnlyFallback_andRevertsImmediatelyTo120s() {
        val client = MatoMqttLiveClient { OkHttpClient() }
        client.focusedLine = "4"
        val liveBus = makeBus(id = "8014", isRetained = false, fetchedAtMillis = baseNowMillis)
        client.upsertMqttVehicle(liveBus, isRetained = false)

        // In MaTO-only fallback: still alive at 180s (3 min), expires at 215s
        client.setMatoOnlyFallbackActive(true)
        assertEquals(1, client.snapshotFreshVehicles(baseNowMillis + 180_000L).size)
        assertTrue(client.snapshotFreshVehicles(baseNowMillis + 215_000L).isEmpty())

        // Re-insert and flip back to daytime mode: strictly expires after 120s
        client.upsertMqttVehicle(liveBus, isRetained = false)
        client.setMatoOnlyFallbackActive(false)
        assertEquals(1, client.snapshotFreshVehicles(baseNowMillis + 115_000L).size)
        assertTrue(client.snapshotFreshVehicles(baseNowMillis + 125_000L).isEmpty())
    }

    // -------------------------------------------------------------------------
    // 5. TripUpdates FeedHeader.timestamp protobuf fallback
    // -------------------------------------------------------------------------

    private fun encodeVarint(out: java.io.ByteArrayOutputStream, value: Long) {
        var v = value
        while ((v and -128L) != 0L) {
            out.write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
        out.write(v.toInt() and 0x7F)
    }

    private fun encodeTag(out: java.io.ByteArrayOutputStream, fieldNumber: Int, wireType: Int) {
        encodeVarint(out, ((fieldNumber shl 3) or wireType).toLong())
    }

    private fun encodeLengthDelimited(out: java.io.ByteArrayOutputStream, fieldNumber: Int, payload: ByteArray) {
        encodeTag(out, fieldNumber, 2)
        encodeVarint(out, payload.size.toLong())
        out.write(payload)
    }

    private fun encodeString(out: java.io.ByteArrayOutputStream, fieldNumber: Int, value: String) {
        encodeLengthDelimited(out, fieldNumber, value.toByteArray(Charsets.UTF_8))
    }

    private fun buildTripUpdateFeedBytes(
        headerTimestampSec: Long?,
        entityTimestampSec: Long?,
        tripId: String,
        routeId: String,
        vehicleId: String,
        upcomingArrivalSec: Long,
        headerAfterEntity: Boolean = false,
    ): ByteArray {
        val headerBytes = headerTimestampSec?.let { ts ->
            java.io.ByteArrayOutputStream().apply {
                encodeString(this, 1, "2.0")
                encodeTag(this, 3, 0)
                encodeVarint(this, ts)
            }.toByteArray()
        }

        val tripDescriptor = java.io.ByteArrayOutputStream().apply {
            encodeString(this, 1, tripId)
            encodeString(this, 5, routeId)
        }.toByteArray()

        val vehicleDescriptor = java.io.ByteArrayOutputStream().apply {
            encodeString(this, 1, vehicleId)
        }.toByteArray()

        val arrivalEvent = java.io.ByteArrayOutputStream().apply {
            encodeTag(this, 2, 0)
            encodeVarint(this, upcomingArrivalSec)
        }.toByteArray()

        val stopTimeUpdate = java.io.ByteArrayOutputStream().apply {
            encodeLengthDelimited(this, 2, arrivalEvent)
            encodeString(this, 4, "3366")
        }.toByteArray()

        val tripUpdateMsg = java.io.ByteArrayOutputStream().apply {
            encodeLengthDelimited(this, 1, tripDescriptor)
            encodeLengthDelimited(this, 2, stopTimeUpdate)
            encodeLengthDelimited(this, 3, vehicleDescriptor)
            if (entityTimestampSec != null) {
                encodeTag(this, 4, 0)
                encodeVarint(this, entityTimestampSec)
            }
        }.toByteArray()

        val feedEntity = java.io.ByteArrayOutputStream().apply {
            encodeString(this, 1, "entity_1")
            encodeLengthDelimited(this, 3, tripUpdateMsg)
        }.toByteArray()

        return java.io.ByteArrayOutputStream().apply {
            if (!headerAfterEntity && headerBytes != null) {
                encodeLengthDelimited(this, 1, headerBytes)
            }
            encodeLengthDelimited(this, 2, feedEntity)
            if (headerAfterEntity && headerBytes != null) {
                encodeLengthDelimited(this, 1, headerBytes)
            }
        }.toByteArray()
    }

    @Test
    fun parseTripUpdates_fallsBackToFeedHeaderTimestamp_andPreservesExplicitEntityTimestamp() {
        val headerTs = baseNowSec - 15L
        val explicitEntityTs = baseNowSec - 42L

        // Header-first, missing per-entity timestamp -> inherits FeedHeader.timestamp
        val bytesHeaderFirst = buildTripUpdateFeedBytes(
            headerTimestampSec = headerTs,
            entityTimestampSec = null,
            tripId = "trip_12_a",
            routeId = "12U",
            vehicleId = "8050",
            upcomingArrivalSec = baseNowSec + 180L,
            headerAfterEntity = false,
        )
        val parsedFirst = GtfsRtProtobufParser.parseTripUpdates(bytesHeaderFirst)
        assertEquals(1, parsedFirst.size)
        assertEquals(headerTs, parsedFirst.first().timestampSeconds)

        // Header-after-entity -> still inherits FeedHeader.timestamp
        val bytesHeaderLast = buildTripUpdateFeedBytes(
            headerTimestampSec = headerTs,
            entityTimestampSec = null,
            tripId = "trip_12_b",
            routeId = "12U",
            vehicleId = "8051",
            upcomingArrivalSec = baseNowSec + 180L,
            headerAfterEntity = true,
        )
        val parsedLast = GtfsRtProtobufParser.parseTripUpdates(bytesHeaderLast)
        assertEquals(1, parsedLast.size)
        assertEquals(headerTs, parsedLast.first().timestampSeconds)

        // Explicit entity timestamp present -> must NOT be overwritten by header timestamp
        val bytesExplicit = buildTripUpdateFeedBytes(
            headerTimestampSec = headerTs,
            entityTimestampSec = explicitEntityTs,
            tripId = "trip_12_c",
            routeId = "12U",
            vehicleId = "8052",
            upcomingArrivalSec = baseNowSec + 180L,
        )
        val parsedExplicit = GtfsRtProtobufParser.parseTripUpdates(bytesExplicit)
        assertEquals(1, parsedExplicit.size)
        assertEquals(explicitEntityTs, parsedExplicit.first().timestampSeconds)
    }

    @Test
    fun eveningFallback_parsedTripUpdatesWithHeaderTimestamp_promotesRealBus_andRejectsStaleHeader() {
        val retained8050 = makeBus(
            id = "8050",
            line = "12",
            tripId = "trip_12_real",
            isRetained = true,
            hasExplicitTimestamp = false,
            fetchedAtMillis = baseNowMillis - 5_000L,
        )

        // Fresh FeedHeader.timestamp (20s ago), no entity timestamp -> corroborates cleanly
        val freshBytes = buildTripUpdateFeedBytes(
            headerTimestampSec = baseNowSec - 20L,
            entityTimestampSec = null,
            tripId = "trip_12_real",
            routeId = "12U",
            vehicleId = "8050",
            upcomingArrivalSec = baseNowSec + 240L,
        )
        val freshTus = GtfsRtProtobufParser.parseTripUpdates(freshBytes)
        val mergedFresh = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "12",
            matoRetainedCandidates = listOf(retained8050),
            activeTripUpdates = freshTus,
        )
        assertEquals(listOf("8050"), mergedFresh.map { it.vehicleId })

        // Stale FeedHeader.timestamp (5 minutes ago) -> MUST remain blocked!
        val staleBytes = buildTripUpdateFeedBytes(
            headerTimestampSec = baseNowSec - 300L,
            entityTimestampSec = null,
            tripId = "trip_12_real",
            routeId = "12U",
            vehicleId = "8050",
            upcomingArrivalSec = baseNowSec + 240L,
        )
        val staleTus = GtfsRtProtobufParser.parseTripUpdates(staleBytes)
        val mergedStale = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = emptyList(),
            gttVehicles = emptyList(),
            busOneVehicles = emptyList(),
            nowMillis = baseNowMillis,
            focusLine = "12",
            matoRetainedCandidates = listOf(retained8050),
            activeTripUpdates = staleTus,
        )
        assertTrue("Stale FeedHeader timestamp must never promote retained buses", mergedStale.isEmpty())
    }
}
