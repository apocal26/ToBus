package com.tobus.data.arrivals

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Targeted branch coverage for [GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals]
 * covering pool precedence, linked passed/override/classification paths on preferred and other
 * lines, geometry-less fallback, Step 6 fallthrough cases, preferred-vs-other injection rules,
 * shared-stop direction metadata, and HashMap iteration order on `otherLineContexts`.
 */
class GttStopArrivalsReconcilerTest {

    private val nowMillis = 1_796_048_798_000L
    private val nowSec = nowMillis / 1000L

    private val stop317 = TransitStop("317", "317", "SANTA RITA", 45.0400, 7.6500, directionId = 0, sequence = 12)

    private fun northCorridorPattern(
        lineCode: String,
        originName: String = "ALLAMANO CAP",
        terminusName: String = "PORTA NUOVA CAP",
        directionId: Int = 0,
    ): RoutePattern {
        val stops = listOf(
            TransitStop("${lineCode}_0", "${lineCode}_0", originName, 45.0100, 7.6500, directionId = directionId, sequence = 1),
            stop317.copy(directionId = directionId),
            TransitStop("${lineCode}_9", "${lineCode}_9", terminusName, 45.0600, 7.6500, directionId = directionId, sequence = 20),
        )
        return RoutePattern(
            id = "${lineCode}_dir$directionId",
            name = "$lineCode to $terminusName",
            directionId = directionId,
            segments = listOf(stops.map { GeoPoint(it.lat, it.lon) }),
            stops = stops,
        )
    }

    private fun bus(
        id: String,
        lineCode: String = "12",
        rawRouteId: String = "${lineCode}U",
        lat: Double,
        lon: Double = 7.6500,
        bearing: Float? = 0f,
        speedKmh: Float? = 18f,
        directionId: Int? = 0,
        timestampSeconds: Long = nowSec - 5L,
        fetchedAtMillis: Long = nowMillis,
    ): BusVehicle = BusVehicle(
        entityId = "e_$id",
        vehicleId = id,
        label = id,
        lineCode = lineCode,
        rawRouteId = rawRouteId,
        tripId = "T_${lineCode}_$id",
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speedKmh,
        directionId = directionId,
        timestampSeconds = timestampSeconds,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = "GTT Ufficiale",
        fetchedAtMillis = fetchedAtMillis,
    )

    @Test
    fun unifiedPoolDeduplicatesByCanonicalIdKeepingFreshestAndPreferringLiveVehiclesOnTie() {
        val patterns12 = listOf(northCorridorPattern("12"))

        // 1. Within allLivePool, strictly fresher fetchedAtMillis wins for same canonical ID ("GTT:9037" vs "9037")
        val olderFar = bus(id = "9037", lat = 45.0150, fetchedAtMillis = nowMillis - 30_000L)
        val fresherNear = bus(id = "GTT:9037", lat = 45.0350, fetchedAtMillis = nowMillis - 10_000L)
        val fromPool = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = listOf(olderFar, fresherNear),
            routePatterns = patterns12,
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(1, fromPool.size)
        val nearEtaSec = fromPool.single().arrivalEpochSeconds - nowSec
        assertTrue("Expected near fresher bus ETA <= 240s, got ${nearEtaSec}s", nearEtaSec <= 240L)

        // 2. On equal fetchedAtMillis, liveVehicles overrides allLivePool (>= vs >)
        val poolFarTie = bus(id = "GTT:9037", lat = 45.0150, fetchedAtMillis = nowMillis - 10_000L)
        val liveNearTie = bus(id = "9037", lat = 45.0350, fetchedAtMillis = nowMillis - 10_000L)
        val onTie = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(liveNearTie),
            allLivePool = listOf(poolFarTie),
            routePatterns = patterns12,
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(1, onTie.size)
        val tieEtaSec = onTie.single().arrivalEpochSeconds - nowSec
        assertTrue("Expected liveVehicles to win tie (ETA <= 240s), got ${tieEtaSec}s", tieEtaSec <= 240L)

        // 3. When allLivePool is strictly fresher than liveVehicles, allLivePool stays
        val poolFresherNear = bus(id = "GTT:9037", lat = 45.0350, fetchedAtMillis = nowMillis - 5_000L)
        val liveStalerFar = bus(id = "9037", lat = 45.0150, fetchedAtMillis = nowMillis - 20_000L)
        val poolWins = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(liveStalerFar),
            allLivePool = listOf(poolFresherNear),
            routePatterns = patterns12,
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
        )
        assertEquals(1, poolWins.size)
        val poolWinsEtaSec = poolWins.single().arrivalEpochSeconds - nowSec
        assertTrue("Expected strictly fresher allLivePool to win (ETA <= 240s), got ${poolWinsEtaSec}s", poolWinsEtaSec <= 240L)
    }

    @Test
    fun preferredLinkedPassedVehicleDropsShortEtaAndDowngradesFarEtaToOrario() {
        val patterns12 = listOf(northCorridorPattern("12"))
        val passedBus = bus(id = "1202", lineCode = "12", lat = 45.0428) // ~310m past stop317

        val rawArrivals = listOf(
            StopArrival("12", "Porta Nuova Cap", nowSec + 10L * 60L, isRealtime = true, vehicleId = "1202", sourceLabel = "GTT RT"),
            StopArrival("12", "Porta Nuova Cap", nowSec + 20L * 60L, isRealtime = true, vehicleId = "1202", sourceLabel = "GTT RT"),
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(passedBus),
            allLivePool = listOf(passedBus),
            routePatterns = patterns12,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
        )

        assertEquals(1, reconciled.size)
        val row = reconciled.single()
        assertEquals(nowSec + 20L * 60L, row.arrivalEpochSeconds)
        assertFalse(row.isRealtime)
        assertNull(row.vehicleId)
        assertEquals("Orario", row.sourceLabel)
    }

    @Test
    fun otherLineLinkedWithContextHandlesPassedVehicleAndWrongEtaOverride() {
        val patterns55 = listOf(northCorridorPattern("55", originName = "GERBIDO CAP", terminusName = "VANCHIGLIA CAP"))
        val nearBus = bus(id = "5501", lineCode = "55", lat = 45.0384) // ~180m upstream
        val passedBus = bus(id = "5502", lineCode = "55", lat = 45.0428) // ~310m downstream

        val rawArrivals = listOf(
            StopArrival("55", "Linea 55", nowSec + 25L * 60L, isRealtime = true, vehicleId = "5501", sourceLabel = "MATO Live"),
            StopArrival("55", "Vanchiglia Cap", nowSec + 10L * 60L, isRealtime = true, vehicleId = "5502", sourceLabel = "GTT RT"),
            StopArrival("55", "Vanchiglia Cap", nowSec + 22L * 60L, isRealtime = true, vehicleId = "5502", sourceLabel = "GTT RT"),
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = listOf(nearBus, passedBus),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to patterns55),
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(2, reconciled.size)

        val overridden = reconciled[0]
        assertEquals("5501", overridden.vehicleId)
        assertTrue(overridden.isRealtime)
        assertEquals("GPS Live", overridden.sourceLabel)
        assertEquals("Vanchiglia Cap", overridden.headsign)
        assertTrue("Expected overridden ETA <= 120s, got ${overridden.arrivalEpochSeconds - nowSec}s", overridden.arrivalEpochSeconds - nowSec <= 120L)

        val downgraded = reconciled[1]
        assertEquals(nowSec + 22L * 60L, downgraded.arrivalEpochSeconds)
        assertFalse(downgraded.isRealtime)
        assertNull(downgraded.vehicleId)
        assertEquals("Orario", downgraded.sourceLabel)
    }

    @Test
    fun otherLineLinkedClassificationDropsInvalidDowngradesFarAndDetachesStaleGps() {
        val patterns55 = listOf(northCorridorPattern("55", originName = "GERBIDO CAP", terminusName = "VANCHIGLIA CAP"))

        // Opposite-heading bus with null directionId -> approach == null, classifyLinkedVehicleForStop == DEFINITELY_INVALID
        val wrongWayBus = bus(id = "5510", lineCode = "55", lat = 45.0350, bearing = 180f, directionId = null)
        // Stale GPS (5 min old) with fresh fetchedAtMillis -> skipped by reliableLiveByLine (approach == null),
        // found in allLiveById, classified DETACH_VEHICLE_ONLY and recorded in detachedValidArrivals
        val staleGpsBus = bus(id = "5511", lineCode = "55", lat = 45.0300, bearing = 0f, directionId = 0, timestampSeconds = nowSec - 300L)
        // Another active bus far past stop so lineHasLiveAndGeo == true for line 55 (would drop unlinked MATO Live <= 25m if not in detachedValidArrivals)
        val activePassedBus = bus(id = "5512", lineCode = "55", lat = 45.0550, bearing = 0f, directionId = 0)

        val rawArrivals = listOf(
            StopArrival("55", "Vanchiglia Cap", nowSec + 5L * 60L, isRealtime = true, vehicleId = "5510", sourceLabel = "GTT Palina"),
            StopArrival("55", "Vanchiglia Cap", nowSec + 20L * 60L, isRealtime = true, vehicleId = "5510", sourceLabel = "GTT Palina"),
            StopArrival("55", "Vanchiglia Cap", nowSec + 8L * 60L, isRealtime = true, vehicleId = "5511", sourceLabel = "MATO Live"),
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = listOf(wrongWayBus, staleGpsBus, activePassedBus),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to patterns55),
        ).sortedBy { it.arrivalEpochSeconds }

        assertEquals(2, reconciled.size)

        // Detached stale-GPS MATO Live row survives filtering because it is in detachedValidArrivals
        val detached = reconciled[0]
        assertEquals(nowSec + 8L * 60L, detached.arrivalEpochSeconds)
        assertTrue(detached.isRealtime)
        assertNull(detached.vehicleId)
        assertEquals("MATO Live", detached.sourceLabel)

        // > 12 min invalid link downgraded to Orario; <= 12 min dropped
        val downgraded = reconciled[1]
        assertEquals(nowSec + 20L * 60L, downgraded.arrivalEpochSeconds)
        assertFalse(downgraded.isRealtime)
        assertNull(downgraded.vehicleId)
        assertEquals("Orario", downgraded.sourceLabel)
    }

    @Test
    fun otherLineLinkedRealtimeWithoutGeometryOverridesNearbyAndDropsHeadingAway() {
        // otherLinePatterns = emptyMap() -> otherCtx == null
        // ~150m south of stop317 heading north (toward stop, angleDiff = 0 <= 80)
        val nearbyApproaching = bus(id = "6801", lineCode = "68", lat = 45.03865, bearing = 0f)
        // ~600m north of stop317 heading north (away from stop, angleDiff = 180 >= 135)
        val farHeadingAway = bus(id = "6802", lineCode = "68", lat = 45.0454, bearing = 0f)

        val rawArrivals = listOf(
            StopArrival("68", "Cafasso", nowSec + 12L * 60L, isRealtime = true, vehicleId = "6801", sourceLabel = "GTT RT"),
            StopArrival("68", "Cafasso", nowSec + 90L, isRealtime = true, vehicleId = "6802", sourceLabel = "GTT RT"),
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = listOf(nearbyApproaching, farHeadingAway),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = emptyMap(),
        )

        assertEquals(1, reconciled.size)
        val fixed = reconciled.single()
        assertEquals("6801", fixed.vehicleId)
        assertEquals("GPS Live", fixed.sourceLabel)
        val fixedEtaSec = fixed.arrivalEpochSeconds - nowSec
        assertTrue("Expected clamped ETA in 20..90s, got ${fixedEtaSec}s", fixedEtaSec in 20L..90L)
    }

    @Test
    fun preferredLineInjectsWithoutRawArrivalsWhileOtherLineDoesNot() {
        val patterns55 = listOf(northCorridorPattern("55", originName = "GERBIDO CAP", terminusName = "VANCHIGLIA CAP"))
        val approaching55 = bus(id = "5530", lineCode = "55", lat = 45.0310) // ~1 km upstream

        val asPreferred = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "55",
            liveVehicles = listOf(approaching55),
            allLivePool = listOf(approaching55),
            routePatterns = patterns55,
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
            otherLinePatterns = emptyMap(),
        )
        assertEquals(1, asPreferred.size)
        assertEquals("5530", asPreferred.single().vehicleId)
        assertEquals("GPS Live", asPreferred.single().sourceLabel)

        val asOther = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = listOf(approaching55),
            routePatterns = emptyList(),
            rawArrivals = emptyList(),
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to patterns55),
        )
        assertTrue("Other line without rawArrivals must not inject GPS Live, got $asOther", asOther.isEmpty())
    }

    @Test
    fun rawArrivalFallthroughCasesPassThroughOnceAndUnchanged() {
        val patterns12 = listOf(northCorridorPattern("12"))
        val patterns55 = listOf(northCorridorPattern("55", originName = "GERBIDO CAP", terminusName = "VANCHIGLIA CAP"))

        // Buses rounding a 120° urban turn -> approach == null (off heading tolerance), classifyLinkedVehicleForStop == VALID
        val prefValidTurn = bus(id = "1211", lineCode = "12", lat = 45.0250, bearing = 120f, directionId = 0)
        val otherValidTurn = bus(id = "5521", lineCode = "55", lat = 45.0250, bearing = 120f, directionId = 0)
        // Normal upstream buses (~1 km -> ~3 min) that will NOT plausibly match +30m unlinked Palina rows
        val prefUpstream = bus(id = "1212", lineCode = "12", lat = 45.0310, bearing = 0f, directionId = 0)
        val otherUpstream = bus(id = "5522", lineCode = "55", lat = 45.0310, bearing = 0f, directionId = 0)

        val prefValidRow = StopArrival("12", "Porta Nuova Cap", nowSec + 5L * 60L, isRealtime = true, vehicleId = "1211", sourceLabel = "GTT Palina")
        val otherValidRow = StopArrival("55", "Vanchiglia Cap", nowSec + 6L * 60L, isRealtime = true, vehicleId = "5521", sourceLabel = "GTT Palina")
        val prefUnknownBusRow = StopArrival("12", "Porta Nuova Cap", nowSec + 14L * 60L, isRealtime = true, vehicleId = "9991", sourceLabel = "GTT RT")
        val otherUnknownWithCtxRow = StopArrival("55", "Vanchiglia Cap", nowSec + 15L * 60L, isRealtime = true, vehicleId = "9992", sourceLabel = "GTT RT")
        val otherUnknownNoCtxRow = StopArrival("68", "Cafasso", nowSec + 16L * 60L, isRealtime = true, vehicleId = "9993", sourceLabel = "GTT RT")
        val prefUnmatchedLiveRow = StopArrival("12", "Porta Nuova Cap", nowSec + 30L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina")
        val otherUnmatchedLiveRow = StopArrival("55", "Vanchiglia Cap", nowSec + 31L * 60L, isRealtime = true, vehicleId = null, sourceLabel = "GTT Palina")
        val prefScheduledRow = StopArrival("12", "Porta Nuova Cap", nowSec + 40L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT")
        val otherScheduledRow = StopArrival("55", "Vanchiglia Cap", nowSec + 41L * 60L, isRealtime = false, vehicleId = null, sourceLabel = "Orario GTT")

        val expectedUnchanged = listOf(
            prefValidRow,
            otherValidRow,
            prefUnknownBusRow,
            otherUnknownWithCtxRow,
            otherUnknownNoCtxRow,
            prefUnmatchedLiveRow,
            otherUnmatchedLiveRow,
            prefScheduledRow,
            otherScheduledRow,
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = listOf(prefValidTurn, prefUpstream),
            allLivePool = listOf(prefValidTurn, otherValidTurn, prefUpstream, otherUpstream),
            routePatterns = patterns12,
            rawArrivals = expectedUnchanged,
            nowMillis = nowMillis,
            otherLinePatterns = mapOf("55" to patterns55),
        )

        for (expected in expectedUnchanged) {
            val matches = reconciled.filter { it == expected }
            assertEquals("Expected row to pass through once and unchanged: $expected", 1, matches.size)
        }
    }

    @Test
    fun preferredGenericHeadsignIsReplacedAndSharedStopUnlinkedSetsDirection() {
        // 1. Generic "CENTRO" on preferred line is replaced with dirTerminus
        val patterns12 = listOf(northCorridorPattern("12", terminusName = "PORTA NUOVA CAP"))
        val genericRow = StopArrival("12", "CENTRO", nowSec + 10L * 60L, isRealtime = true, sourceLabel = "GTT Palina")
        val fixedPreferred = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "12",
            liveVehicles = emptyList(),
            allLivePool = emptyList(),
            routePatterns = patterns12,
            rawArrivals = listOf(genericRow),
            nowMillis = nowMillis,
        )
        assertEquals(1, fixedPreferred.size)
        assertEquals("Porta Nuova Cap", fixedPreferred.single().headsign)

        // 2. Shared stop served in both directions: unlinked row without otherPossibleHeadsign sets directionAtSharedStop
        val sharedStop = TransitStop("s_mid", "3032", "FOSCOLO", 45.0400, 7.6500, directionId = 0)
        val bothWayPatterns = listOf(
            RoutePattern(
                id = "45:0",
                name = "SANTENA",
                directionId = 0,
                segments = listOf(listOf(GeoPoint(45.0300, 7.6500), GeoPoint(45.0400, 7.6500), GeoPoint(45.0500, 7.6500))),
                stops = listOf(
                    TransitStop("s0", "100", "ORIGINE", 45.0300, 7.6500, 0),
                    sharedStop.copy(directionId = 0),
                    TransitStop("s1", "101", "SANTENA", 45.0500, 7.6500, 0),
                ),
            ),
            RoutePattern(
                id = "45:1",
                name = "MILLEFONTI",
                directionId = 1,
                segments = listOf(listOf(GeoPoint(45.0500, 7.6500), GeoPoint(45.0400, 7.6500), GeoPoint(45.0300, 7.6500))),
                stops = listOf(
                    TransitStop("s2", "102", "SANTENA", 45.0500, 7.6500, 1),
                    sharedStop.copy(directionId = 1),
                    TransitStop("s3", "103", "MILLEFONTI", 45.0300, 7.6500, 1),
                ),
            ),
        )
        val unlinkedDir0 = StopArrival("45", "SANTENA", nowSec + 15L * 60L, isRealtime = false, sourceLabel = "Orario GTT")
        val sharedOut = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = sharedStop,
            preferredLine = "45",
            liveVehicles = emptyList(),
            allLivePool = emptyList(),
            routePatterns = bothWayPatterns,
            rawArrivals = listOf(unlinkedDir0),
            nowMillis = nowMillis,
            isStopDirectionProven = false,
        )
        assertEquals(1, sharedOut.size)
        assertEquals("SANTENA", sharedOut.single().headsign)
        assertEquals(0, sharedOut.single().directionAtSharedStop)
    }

    @Test
    fun otherLineContextsHashMapIterationOrderDecidesSharedVehicleAssignment() {
        // Verify that a HashMap populated in insertion order ["58", "55"] iterates ["55", "58"]
        val mapOrder = HashMap<String, Int>().apply {
            put("58", 1)
            put("55", 2)
        }.keys.toList()
        assertEquals(listOf("55", "58"), mapOrder)

        val patterns58 = listOf(northCorridorPattern("58", originName = "BERTOLINI CAP", terminusName = "SOLFERINO CAP"))
        val patterns55 = listOf(northCorridorPattern("55", originName = "GERBIDO CAP", terminusName = "VANCHIGLIA CAP"))
        // Single bus indexed under both "58" (lineCode) and "55" (normalized rawRouteId)
        val dualLineBus = bus(id = "7701", lineCode = "58", rawRouteId = "55U", lat = 45.0310) // ~1 km upstream

        // Far scheduled rows mark both lines as served at this stop without matching dualLineBus in Step 6
        val rawArrivals = listOf(
            StopArrival("58", "Solferino Cap", nowSec + 45L * 60L, isRealtime = false, sourceLabel = "Orario GTT"),
            StopArrival("55", "Vanchiglia Cap", nowSec + 45L * 60L, isRealtime = false, sourceLabel = "Orario GTT"),
        )

        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop317,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = listOf(dualLineBus),
            routePatterns = emptyList(),
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = linkedMapOf("58" to patterns58, "55" to patterns55),
        )

        val assignedRows = reconciled.filter { it.vehicleId == "7701" }
        assertEquals(1, assignedRows.size)
        assertNotNull(assignedRows.single())
        assertEquals("55", assignedRows.single().lineCode)
        assertEquals("GPS Live", assignedRows.single().sourceLabel)
    }
}
