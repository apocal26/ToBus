package com.tobus.data.arrivals

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.eitherDestination
import com.tobus.data.model.transit.isGenericDirectionLabel

internal class UnifiedVehiclePool(
    val byId: LinkedHashMap<String, BusVehicle>,
    val vehicles: List<BusVehicle>,
)

internal class PreferredLineGeometry(
    val provenPrefDir: Int?,
    val resolvedPrefDir: Int,
    val stopForPref: TransitStop,
    val dirTerminus: String?,
    val terminusFloorSec: Long?,
    val prefOriginPoint: GeoPoint?,
)

internal class PreferredLineApproaches(
    val prefLineVehicles: List<BusVehicle>,
    val servedDirections: List<Int>,
    val approachByVehicleId: LinkedHashMap<String, GttFleetAnalyzer.BusStopApproach>,
    val directionByVehicleId: HashMap<String, Int>,
    val approachingUpstream: List<GttFleetAnalyzer.BusStopApproach>,
    val prefRecentlyPassed: List<GttFleetAnalyzer.BusStopApproach>,
)

internal class CityAndOtherLineContexts(
    val reliableLiveByLine: HashMap<String, MutableList<BusVehicle>>,
    val hasCityWideLiveFeed: Boolean,
    val otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
)

/**
 * Pure physics-consistent reconciliation engine matching stop arrival predictions against live
 * GPS positions and route polylines across both the focused line and crossing Turin lines.
 *
 * Responsibilities:
 * - Resolves the true `directionId` of a physical stop on any line's route patterns.
 * - Matches tapped arrival rows strictly to their exact physical [BusVehicle] without guessing.
 * - Overrides wildly wrong feed ETAs when a tracked bus is physically right upstream.
 * - Eliminates post-passage ghosts, depot buses, and physically impossible phantom arrivals.
 */
internal object GttStopArrivalsReconciler {
    /** Same limit after which the app stops showing vehicle counts and live arrivals not refreshed. */
    private const val POSITIONS_MAX_AGE_MS = 5L * 60_000L

    fun resolveStopDirectionOnLinePatterns(
        stop: TransitStop,
        linePatterns: List<RoutePattern>,
        arrivalHeadsigns: List<String> = emptyList(),
    ): Int? = GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(
        stop = stop,
        linePatterns = linePatterns,
        arrivalHeadsigns = arrivalHeadsigns,
    )

    fun findExactBusForArrival(
        arrival: StopArrival,
        stop: TransitStop,
        allLivePool: List<BusVehicle>,
        targetLinePatterns: List<RoutePattern>,
        claimedVehicleIds: Set<String> = emptySet(),
        nowMillis: Long,
    ): BusVehicle? = GttStopArrivalsMatching.findExactBusForArrival(
        arrival = arrival,
        stop = stop,
        allLivePool = allLivePool,
        targetLinePatterns = targetLinePatterns,
        claimedVehicleIds = claimedVehicleIds,
        nowMillis = nowMillis,
    )

    /**
     * Reconciles raw stop arrivals from GTT Palina / MATO / TripUpdates with live GPS vehicle
     * positions across ALL Turin lines:
     * 1. Corrects wildly erroneous feed ETAs when a tracked live bus is physically right upstream.
     * 2. Drops stale ghost predictions for buses that already passed the stop or are heading away.
     * 3. Absorbs delayed-bus timetable slots (-3 min..+8 min) so a delayed bus never shows twice.
     * 4. Links exact verified `vehicleId` onto BOTH [preferredLine] and other-line arrivals using
     *    each line's TRUE direction and polyline at this stop.
     * 5. Drops physically impossible unlinked phantom arrivals on BOTH [preferredLine] and other lines.
     *
     * [isLineTracked] tells whether GTT publishes positions for a line; without that knowledge every line is
     * treated as tracked, so a run with no vehicle around is dropped.
     *
     * [isStopDirectionProven] is false when neither the drawn path nor the runs of the day place [stop] on
     * [preferredLine]: usually the line does not call there today and only drives past, so none of its vehicles is an
     * arrival (179 stop-line pairs on 25/12/2026 could show one as live). The rows of the board stay. A stop drawn on both
     * paths is not one of those: see [GttStopArrivalsMatching.directionsCallingAt].
     */
    fun reconcileLiveVehiclesWithArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        allLivePool: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        rawArrivals: List<StopArrival>,
        nowMillis: Long,
        otherLinePatterns: Map<String, List<RoutePattern>> = emptyMap(),
        isLineTracked: (String) -> Boolean = { true },
        isStopDirectionProven: Boolean = true,
    ): List<StopArrival> {
        val nowSec = nowMillis / 1000L
        val normPref = preferredLine.trim().uppercase()
        val headsignsByLine = rawArrivals
            .groupBy { it.lineCode.trim().uppercase() }
            .mapValues { (_, list) -> list.map { it.headsign }.distinct() }

        // Step 1: unified vehicle pool across allLivePool and liveVehicles, dropping readings older than POSITIONS_MAX_AGE_MS
        val unifiedPool = buildUnifiedVehiclePool(
            allLivePool = allLivePool,
            liveVehicles = liveVehicles,
            nowMillis = nowMillis,
        )

        // Step 2: preferred line direction, terminus, along-route distance floor and origin point
        val prefGeometry = resolvePreferredLineGeometry(
            stop = stop,
            normPref = normPref,
            routePatterns = routePatterns,
            headsignsByLine = headsignsByLine,
            isStopDirectionProven = isStopDirectionProven,
        )

        // Step 3: preferred line vehicles, served directions and per-vehicle stop approaches
        val prefApproaches = buildPreferredLineApproaches(
            stop = stop,
            normPref = normPref,
            routePatterns = routePatterns,
            unifiedVehicles = unifiedPool.vehicles,
            provenPrefDir = prefGeometry.provenPrefDir,
            nowMillis = nowMillis,
        )

        // Step 4: city-wide reliable live index and HashMap of other-line contexts
        val cityContexts = buildCityAndOtherLineContexts(
            stop = stop,
            normPref = normPref,
            unifiedVehicles = unifiedPool.vehicles,
            otherLinePatterns = otherLinePatterns,
            headsignsByLine = headsignsByLine,
            nowMillis = nowMillis,
        )

        // Step 5: order raw arrivals (linked first, then unlinked realtime, then scheduled)
        val orderedRawArrivals = orderRawArrivals(rawArrivals)

        // Step 6: reconcile each ordered raw arrival row into a single shared mutable state
        val state = GttStopArrivalsReconciliationSteps.reconcileRawArrivalRows(
            orderedRawArrivals = orderedRawArrivals,
            stop = stop,
            normPref = normPref,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            nowSec = nowSec,
            allLiveById = unifiedPool.byId,
            prefGeometry = prefGeometry,
            prefApproaches = prefApproaches,
            otherLineContexts = cityContexts.otherLineContexts,
        )

        // Step 7: absorb or inject approaching reliable live buses on preferredLine
        GttStopArrivalsReconciliationSteps.ensurePreferredApproachingVehiclesCovered(
            stop = stop,
            normPref = normPref,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            nowSec = nowSec,
            prefGeometry = prefGeometry,
            prefApproaches = prefApproaches,
            reliableLiveByLine = cityContexts.reliableLiveByLine,
            state = state,
        )

        // Step 8: absorb or inject approaching reliable live buses on other lines
        GttStopArrivalsReconciliationSteps.ensureOtherLinesApproachingVehiclesCovered(
            stop = stop,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            nowSec = nowSec,
            otherLineContexts = cityContexts.otherLineContexts,
            reliableLiveByLine = cityContexts.reliableLiveByLine,
            state = state,
        )

        // Step 9: filter and deduplicate reconciled arrivals (passing state collections directly, no copies)
        val dedupedAfterUnlinkedLive = GttStopArrivalsFiltering.filterAndDedupReconciledArrivals(
            out = state.out,
            normPref = normPref,
            nowSec = nowSec,
            stop = stop,
            hasCityWideLiveFeed = cityContexts.hasCityWideLiveFeed,
            detachedValidArrivals = state.detachedValidArrivals,
            coveredVehicleIds = state.coveredVehicleIds,
            prefLineVehicles = prefApproaches.prefLineVehicles,
            prefOriginPoint = prefGeometry.prefOriginPoint,
            terminusFloorSec = prefGeometry.terminusFloorSec,
            approachingUpstream = prefApproaches.approachingUpstream,
            prefRecentlyPassed = prefApproaches.prefRecentlyPassed,
            otherLineContexts = cityContexts.otherLineContexts,
            reliableLiveByLine = cityContexts.reliableLiveByLine,
            isLineTracked = isLineTracked,
        )

        // Step 10: resolve shared-stop vehicle headsigns and replace generic direction labels
        return resolveArrivalHeadsigns(
            arrivals = dedupedAfterUnlinkedLive,
            normPref = normPref,
            routePatterns = routePatterns,
            dirTerminus = prefGeometry.dirTerminus,
            servedDirections = prefApproaches.servedDirections,
            directionByVehicleId = prefApproaches.directionByVehicleId,
            otherLineContexts = cityContexts.otherLineContexts,
        )
    }

    private fun buildUnifiedVehiclePool(
        allLivePool: List<BusVehicle>,
        liveVehicles: List<BusVehicle>,
        nowMillis: Long,
    ): UnifiedVehiclePool {
        // Build a single unified fleet pool merging allLivePool + liveVehicles (keeping freshest entry per canonical ID)
        // so preferredLine and crossing lines ALWAYS reconcile against the exact same live GPS pool.
        val unifiedById = LinkedHashMap<String, BusVehicle>(allLivePool.size + liveVehicles.size)
        for (bus in allLivePool) {
            val cid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            val existing = unifiedById[cid]
            if (existing == null || bus.fetchedAtMillis > existing.fetchedAtMillis) {
                unifiedById[cid] = bus
            }
        }
        for (bus in liveVehicles) {
            val cid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            val existing = unifiedById[cid]
            if (existing == null || bus.fetchedAtMillis >= existing.fetchedAtMillis) {
                unifiedById[cid] = bus
            }
        }
        // Everything below also deduces from the ABSENCE of vehicles ("no line 9 around, so the 23:36 is a phantom").
        // That only holds with a current picture: without network the last positions stayed here for ever and hid real
        // timetable runs (24/12, stop 1949). The age is that of our reading, not of the vehicle's own GPS fix, so a
        // working feed with a few frozen vehicles is judged exactly as before.
        unifiedById.values.removeAll { nowMillis - it.fetchedAtMillis > POSITIONS_MAX_AGE_MS }
        return UnifiedVehiclePool(
            byId = unifiedById,
            vehicles = unifiedById.values.toList(),
        )
    }

    private fun resolvePreferredLineGeometry(
        stop: TransitStop,
        normPref: String,
        routePatterns: List<RoutePattern>,
        headsignsByLine: Map<String, List<String>>,
        isStopDirectionProven: Boolean,
    ): PreferredLineGeometry {
        val provenPrefDir = resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = routePatterns,
            arrivalHeadsigns = headsignsByLine[normPref].orEmpty(),
        ) ?: stop.directionId.takeIf { isStopDirectionProven }
        val resolvedPrefDir = provenPrefDir ?: stop.directionId
        val stopForPref = stop.copy(directionId = resolvedPrefDir)

        // No proven direction, no path: its terminus and its distance from the origin would judge the arrivals below
        val dirPattern = routePatterns.takeIf { provenPrefDir != null }.orEmpty()
            .filter { it.directionId == resolvedPrefDir && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: routePatterns.firstOrNull { it.directionId == provenPrefDir && it.points.size >= 2 }
        val dirTerminus = dirPattern?.terminusName()
        val stopAlongMeters = dirPattern?.let { pat ->
            RoutePassMatcher.projectStop(stop, pat)
                ?.takeIf { it.perpMeters <= 220.0 }
                ?.alongMeters
        }
        val terminusFloorSec: Long? = stopAlongMeters?.let { along ->
            if (along < 250.0) 90L else (along / 5.8).toLong().coerceIn(180L, 1_200L)
        }
        val prefOriginPoint = dirPattern?.stops?.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
            ?: dirPattern?.points?.firstOrNull()

        return PreferredLineGeometry(
            provenPrefDir = provenPrefDir,
            resolvedPrefDir = resolvedPrefDir,
            stopForPref = stopForPref,
            dirTerminus = dirTerminus,
            terminusFloorSec = terminusFloorSec,
            prefOriginPoint = prefOriginPoint,
        )
    }

    private fun buildPreferredLineApproaches(
        stop: TransitStop,
        normPref: String,
        routePatterns: List<RoutePattern>,
        unifiedVehicles: List<BusVehicle>,
        provenPrefDir: Int?,
        nowMillis: Long,
    ): PreferredLineApproaches {
        val prefLineVehicles = GttFleetAnalyzer.filterOutConfirmedMatoPhantoms(
            vehicles = unifiedVehicles.filter {
                it.lineCode.equals(normPref, ignoreCase = true) ||
                    GttIdentifiers.normalizeGttLineCode(it.rawRouteId).equals(normPref, ignoreCase = true)
            },
            routePatterns = routePatterns,
            nowMillis = nowMillis,
        )
        val approachByVehicleId = LinkedHashMap<String, GttFleetAnalyzer.BusStopApproach>()
        // A pole that both directions serve (a loop through a town) has no single direction: each vehicle has its own
        val servedDirections = provenPrefDir?.let(::listOf)
            ?: GttStopArrivalsMatching.directionsCallingAt(stop, routePatterns)
        val directionByVehicleId = HashMap<String, Int>()
        for (bus in prefLineVehicles) {
            val (direction, approach) = GttStopArrivalsMatching.approachInServedDirection(
                bus = bus,
                stop = stop,
                servedDirections = servedDirections,
                patterns = routePatterns,
                nowMillis = nowMillis,
            ) ?: continue
            val canonVid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            approachByVehicleId[canonVid] = approach
            directionByVehicleId[canonVid] = direction
        }
        val approachingUpstream = approachByVehicleId.values
            .filter { !it.alreadyPassed && it.remainingMeters <= GttStopArrivalsMatching.UPSTREAM_MATCH_MAX_METERS }
            .sortedBy { it.remainingMeters }
        val prefRecentlyPassed = approachByVehicleId.values
            .filter { it.alreadyPassed && it.remainingMeters in -950.0..-75.0 }

        return PreferredLineApproaches(
            prefLineVehicles = prefLineVehicles,
            servedDirections = servedDirections,
            approachByVehicleId = approachByVehicleId,
            directionByVehicleId = directionByVehicleId,
            approachingUpstream = approachingUpstream,
            prefRecentlyPassed = prefRecentlyPassed,
        )
    }

    private fun buildCityAndOtherLineContexts(
        stop: TransitStop,
        normPref: String,
        unifiedVehicles: List<BusVehicle>,
        otherLinePatterns: Map<String, List<RoutePattern>>,
        headsignsByLine: Map<String, List<String>>,
        nowMillis: Long,
    ): CityAndOtherLineContexts {
        val reliableLiveByLine = HashMap<String, MutableList<BusVehicle>>()
        for (bus in unifiedVehicles) {
            val h = GttFleetAnalyzer.assess(bus, emptyList(), nowMillis)
            if (h.isInDepot || h.isStaleGps) continue
            val primaryKey = bus.lineCode.trim().uppercase()
            if (primaryKey.isNotEmpty()) {
                reliableLiveByLine.getOrPut(primaryKey) { ArrayList() }.add(bus)
            }
            val rawNorm = GttIdentifiers.normalizeGttLineCode(bus.rawRouteId).trim().uppercase()
            if (rawNorm.isNotEmpty() && rawNorm != "?" && rawNorm != primaryKey) {
                reliableLiveByLine.getOrPut(rawNorm) { ArrayList() }.add(bus)
            }
        }
        val hasCityWideLiveFeed = unifiedVehicles.size >= 25
        val otherLineContexts = GttStopArrivalsOtherLineContexts.buildOtherLineContexts(
            stop = stop,
            normPref = normPref,
            nowMillis = nowMillis,
            otherLinePatterns = otherLinePatterns,
            headsignsByLine = headsignsByLine,
            reliableLiveByLine = reliableLiveByLine,
        )
        return CityAndOtherLineContexts(
            reliableLiveByLine = reliableLiveByLine,
            hasCityWideLiveFeed = hasCityWideLiveFeed,
            otherLineContexts = otherLineContexts,
        )
    }

    // Process already-linked arrivals first, then unlinked realtime arrivals, then scheduled slots
    private fun orderRawArrivals(rawArrivals: List<StopArrival>): List<StopArrival> =
        rawArrivals.sortedWith(
            compareByDescending<StopArrival> { !it.vehicleId.isNullOrBlank() }
                .thenByDescending { it.isRealtime }
                .thenBy { it.arrivalEpochSeconds },
        )

    private fun withHeadsignOfItsVehicle(
        boardRow: StopArrival,
        normPref: String,
        routePatterns: List<RoutePattern>,
        servedDirections: List<Int>,
        directionByVehicleId: Map<String, Int>,
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
    ): StopArrival {
        val otherHeadsign = boardRow.otherPossibleHeadsign
        val row = boardRow.copy(otherPossibleHeadsign = null)
        val lineKey = row.lineCode.trim().uppercase()
        val isPref = lineKey.equals(normPref, ignoreCase = true)
        val otherCtx = otherLineContexts[lineKey]
        val served = if (isPref) servedDirections else otherCtx?.servedDirections.orEmpty()
        if (served.size < 2) return row
        val vehicleId = GttIdentifiers.canonicalFleetId(row.vehicleId)
        val patterns = if (isPref) routePatterns else otherCtx?.patterns.orEmpty()
        val direction = (if (isPref) directionByVehicleId else otherCtx?.directionByVehId)?.get(vehicleId)
            // No vehicle to follow. A live time GTT gives for both destinations keeps both: every way of choosing one
            // was wrong too often (measured on real passages, see "Fermata servita nei due versi" in DATA_SOURCES.md)
            ?: return if (otherHeadsign != null) {
                row.copy(headsign = eitherDestination(row.headsign, otherHeadsign), otherPossibleHeadsign = otherHeadsign)
            } else {
                row.copy(
                    directionAtSharedStop = GttStopArrivalsMatching.directionsNamedBy(row.headsign, patterns).singleOrNull(),
                )
            }
        // GTT's own name for that way when the board gives it ("Moncalieri"), as on the other rows of the line
        val boardHeadsign = listOfNotNull(row.headsign, otherHeadsign)
            .firstOrNull { direction in GttStopArrivalsMatching.directionsNamedBy(it, patterns) } ?: row.headsign
        return row.copy(
            headsign = GttStopArrivalsMatching.headsignOfVehicle(boardHeadsign, direction, patterns),
            directionAtSharedStop = direction,
        )
    }

    private fun resolveArrivalHeadsigns(
        arrivals: List<StopArrival>,
        normPref: String,
        routePatterns: List<RoutePattern>,
        dirTerminus: String?,
        servedDirections: List<Int>,
        directionByVehicleId: Map<String, Int>,
        otherLineContexts: Map<String, GttStopArrivalsMatching.OtherLineContext>,
    ): List<StopArrival> = arrivals.map { row ->
        val arr = withHeadsignOfItsVehicle(
            boardRow = row,
            normPref = normPref,
            routePatterns = routePatterns,
            servedDirections = servedDirections,
            directionByVehicleId = directionByVehicleId,
            otherLineContexts = otherLineContexts,
        )
        if (!isGenericDirectionLabel(arr.headsign)) {
            arr
        } else {
            val lineKey = arr.lineCode.trim().uppercase()
            val exactTerminus = if (lineKey.equals(normPref, ignoreCase = true)) {
                dirTerminus
            } else {
                otherLineContexts[lineKey]?.terminusName
            }
            if (!exactTerminus.isNullOrBlank() && !isGenericDirectionLabel(exactTerminus)) {
                arr.copy(headsign = exactTerminus)
            } else {
                arr
            }
        }
    }
}
