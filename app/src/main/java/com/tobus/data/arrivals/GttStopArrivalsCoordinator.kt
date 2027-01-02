package com.tobus.data.arrivals

import com.tobus.data.realtime.merge.GttLineFromRun
import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import com.tobus.data.routes.GttRouteGeometryService
import com.tobus.data.timetable.GttStaticRouteStore
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * Coordinates multi-source real-time arrivals lookup for a tapped stop (`palina`):
 * 1. Official GTT AVM Palina API
 * 2. 5T / MaTO GraphQL stop board
 * 3. GTFS-RT TripUpdates linked to active non-depot buses
 * 4. Calendar-filtered Static GTFS fallback
 * 5. Cross-line geometry & on-demand vehicle reconciliation
 */
internal class GttStopArrivalsCoordinator(
    private val matoFastHttpClient: OkHttpClient,
    private val userAgent: String,
    private val routeGeometryService: GttRouteGeometryService,
    private val staticRouteStore: GttStaticRouteStore,
    private val movementTracker: GttMovementTracker,
    private val httpFeeds: GttRealtimeHttpFeeds,
    private val matoGraphQlClient: GttMatoGraphQlClient,
    private val tripUpdatesProvider: () -> List<TripDelayInfo>,
    private val tripUpdatesFetchMillisProvider: () -> Long,
    private val onTripUpdatesRefreshed: (List<TripDelayInfo>, Long) -> Unit,
    private val lastPoolVehiclesProvider: () -> List<BusVehicle>,
    private val onLastSummaryUpdated: (String) -> Unit,
    private val liveTrackedLines: LiveTrackedLines,
) {
    private data class CachedSingleLineVehicles(
        val fetchedAtMillis: Long,
        val vehicles: List<BusVehicle>,
    )

    private data class CachedStopArrivals(
        val fetchedAtMillis: Long,
        val preArrivals: List<StopArrival>,
        val activePatterns: List<RoutePattern>,
        val otherLinePatterns: Map<String, List<RoutePattern>>,
        val extraSingleLineVehicles: List<BusVehicle>,
        val placement: StopPlacement,
    )

    /**
     * Where the stop stands on the selected line. [runsDirection] is set only when the drawn path does not tell it;
     * without [isProven] no vehicle may be attributed to the stop.
     */
    private data class StopPlacement(val runsDirection: Int?, val isProven: Boolean)

    private val singleLineLiveCache = ConcurrentHashMap<String, CachedSingleLineVehicles>()
    private val stopArrivalsCache = ConcurrentHashMap<String, CachedStopArrivals>()
    private val lastPalinaBoards = LastPalinaBoards()

    /** Pole numbers for which neither GTT nor MaTO answered the last time they were asked. */
    private val unansweredStops: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Whether nobody answered the last reading of this stop: an empty list then means "not known", not "no departures".
     * The vehicle positions do not tell: they are another service, and offline they fail some seconds later.
     */
    fun isStopBoardUnanswered(stop: TransitStop): Boolean = GttStopArrivalsParser.publicStopNumber(stop) in unansweredStops

    fun clearArrivalsCache() {
        stopArrivalsCache.clear()
        lastPalinaBoards.clear()
        unansweredStops.clear()
    }

    fun getCachedSingleLineVehicles(
        lineCode: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<BusVehicle> {
        val clean = GttIdentifiers.normalizeGttLineCode(lineCode).ifBlank { lineCode.trim().uppercase() }
        if (clean.isEmpty() || clean == "?") return emptyList()
        val cached = singleLineLiveCache[clean] ?: return emptyList()
        val ttl = if (cached.vehicles.isNotEmpty()) SINGLE_LINE_LIVE_CACHE_TTL_MS else SINGLE_LINE_EMPTY_CACHE_TTL_MS
        return if ((nowMillis - cached.fetchedAtMillis) <= ttl) cached.vehicles else emptyList()
    }

    suspend fun fetchLiveVehiclesForSingleLine(
        lineCode: String,
        forceRefresh: Boolean = false,
    ): List<BusVehicle> = withContext(Dispatchers.IO) {
        val clean = GttIdentifiers.normalizeGttLineCode(lineCode).ifBlank { lineCode.trim().uppercase() }
        if (clean.isEmpty() || clean == "?") return@withContext emptyList()
        val nowMillis = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = singleLineLiveCache[clean]
            if (cached != null) {
                val ttl = if (cached.vehicles.isNotEmpty()) SINGLE_LINE_LIVE_CACHE_TTL_MS else SINGLE_LINE_EMPTY_CACHE_TTL_MS
                if ((nowMillis - cached.fetchedAtMillis) <= ttl) {
                    return@withContext cached.vehicles
                }
            }
        }
        val fetched = withTimeoutOrNull(3_400L) {
            matoGraphQlClient.fetchVehiclePositions(clean, nowMillis)
        }.orEmpty()
        val enriched = if (fetched.isNotEmpty()) {
            movementTracker.enrichWithTripUpdatesAndMovement(fetched, tripUpdatesProvider(), nowMillis)
        } else {
            emptyList()
        }
        singleLineLiveCache[clean] = CachedSingleLineVehicles(nowMillis, enriched)
        if (singleLineLiveCache.size > 48) {
            val cutoff = nowMillis - 2 * SINGLE_LINE_LIVE_CACHE_TTL_MS
            singleLineLiveCache.entries.removeIf { it.value.fetchedAtMillis < cutoff }
        }
        enriched
    }

    /**
     * Re-reconciles the cached raw stop board against updated [liveVehicles] (e.g. after an MQTT
     * promotion or bearing flip) with zero network I/O. Returns `null` if no recent cache exists.
     */
    fun reconcileCachedStopArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopArrival>? {
        val normPref = preferredLine.trim().uppercase()
        val cacheKey = "${stop.stopId.trim().uppercase()}|$normPref"
        val cached = stopArrivalsCache[cacheKey] ?: return null
        if ((nowMillis - cached.fetchedAtMillis) > STOP_ARRIVALS_RECONCILE_CACHE_TTL_MS) return null
        val allLivePool = mergeLivePool(liveVehicles)
        val resolvedActivePatterns = routePatterns
            .ifEmpty { routeGeometryService.getMemoryCachedPatterns(normPref) }
            .ifEmpty { cached.activePatterns }
        return reconcileAndFinalize(
            stop = stop,
            placement = cached.placement,
            normPref = normPref,
            liveVehicles = liveVehicles,
            allLivePool = allLivePool,
            extraSingleLineVehicles = cached.extraSingleLineVehicles,
            dedupedPre = cached.preArrivals,
            resolvedActivePatterns = resolvedActivePatterns,
            otherLinePatterns = cached.otherLinePatterns,
            nowMillis = nowMillis,
        )
    }

    suspend fun fetchStopArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern> = emptyList(),
        forceRefresh: Boolean = false,
        onDeferredPatternsReady: (() -> Unit)? = null,
    ): List<StopArrival> = withContext(Dispatchers.IO) {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val normPref = preferredLine.trim().uppercase()
        val cacheKey = "${stop.stopId.trim().uppercase()}|$normPref"
        if (!forceRefresh) {
            val cached = stopArrivalsCache[cacheKey]
            if (cached != null && (nowMillis - cached.fetchedAtMillis) <= STOP_ARRIVALS_CACHE_TTL_MS) {
                val allLivePool = mergeLivePool(liveVehicles)
                val resolvedActivePatterns = routePatterns
                    .ifEmpty { routeGeometryService.getMemoryCachedPatterns(normPref) }
                    .ifEmpty { cached.activePatterns }
                return@withContext reconcileAndFinalize(
                    stop = stop,
            placement = cached.placement,
                    normPref = normPref,
                    liveVehicles = liveVehicles,
                    allLivePool = allLivePool,
                    extraSingleLineVehicles = cached.extraSingleLineVehicles,
                    dedupedPre = cached.preArrivals,
                    resolvedActivePatterns = resolvedActivePatterns,
                    otherLinePatterns = cached.otherLinePatterns,
                    nowMillis = nowMillis,
                )
            }
        }

        val activePatterns = routePatterns.ifEmpty { routeGeometryService.getMemoryCachedPatterns(normPref) }
        val combined = mutableListOf<StopArrival>()

        val (palinaAnswer, matoAnswer) = coroutineScope {
            val palinaDeferred = async {
                withTimeoutOrNull(2_600L) {
                    GttStopArrivalsParser.queryGttPalinaStopArrivals(
                        httpClient = matoFastHttpClient,
                        userAgent = userAgent,
                        stop = stop,
                        nowMillis = nowMillis,
                    )
                }
            }
            val matoDeferred = async {
                withTimeoutOrNull(2_600L) {
                    GttStopArrivalsParser.queryMatoStopArrivals(
                        httpClient = matoFastHttpClient,
                        userAgent = userAgent,
                        endpoints = GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS,
                        stop = stop,
                        nowMillis = nowMillis,
                    )
                }
            }
            palinaDeferred.await() to matoDeferred.await()
        }
        val stopNumber = GttStopArrivalsParser.publicStopNumber(stop)
        if (palinaAnswer == null && matoAnswer == null) unansweredStops.add(stopNumber) else unansweredStops.remove(stopNumber)
        val palinaArrivals = lastPalinaBoards.resolve(stopNumber, palinaAnswer, nowMillis)
        val matoArrivals = matoAnswer.orEmpty()

        val cachedUpdates = tripUpdatesProvider()
        val tripUpdates = if (cachedUpdates.isEmpty() || nowMillis - tripUpdatesFetchMillisProvider() > 25_000L) {
            val fresh = withTimeoutOrNull(2_200L) { httpFeeds.fetchTripUpdatesSource().updates }.orEmpty()
            if (fresh.isNotEmpty()) {
                onTripUpdatesRefreshed(fresh, nowMillis)
                fresh
            } else {
                cachedUpdates
            }
        } else {
            cachedUpdates
        }

        val allLivePool: List<BusVehicle> = mergeLivePool(liveVehicles)
        liveTrackedLines.record(allLivePool, nowMillis)
        val vehicleByTrip = allLivePool.mapNotNull { v ->
            GttIdentifiers.normalizeTripId(v.tripId)?.let { it to v }
        }.toMap()
        val vehicleByCanonId = allLivePool.associateBy {
            GttIdentifiers.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId }
        }
        // GTFS-RT TripUpdates carry GTFS stop_id, never stop_code (e.g. Porta Nuova has stop_id=1687 /
        // stop_code=253 while Pastrengo has stop_id=253). Only fall back to stopCode when stopId is blank.
        val rawTripUpdateKey = stop.stopId.trim().ifEmpty { stop.stopCode.trim() }
        val stopKeys = setOf(
            rawTripUpdateKey,
            rawTripUpdateKey.substringAfterLast(":"),
        ).filter { it.isNotEmpty() }.toSet()

        val enrichedMato = matoArrivals.map { arr ->
            val cleanTrip = GttIdentifiers.normalizeTripId(arr.tripId)
            val matchedVeh = cleanTrip?.let { vehicleByTrip[it] }
            if (matchedVeh != null && arr.vehicleId.isNullOrBlank()) {
                arr.copy(vehicleId = matchedVeh.vehicleId)
            } else {
                arr
            }
        }

        combined.addAll(GttStopArrivalsParser.combinePalinaAndMato(palinaArrivals, enrichedMato))

        for (tu in tripUpdates) {
            val pred = tu.stopPredictions.firstOrNull { p ->
                val rawStopId = p.stopId.trim()
                rawStopId in stopKeys || rawStopId.substringAfterLast(":") in stopKeys
            } ?: continue
            val arrSec = pred.arrivalEpochSeconds ?: pred.departureEpochSeconds ?: continue
            if (arrSec < nowSec - 60L || arrSec > nowSec + GttStopArrivalsParser.STOP_ARRIVAL_HORIZON_SEC) continue
            val cleanTrip = GttIdentifiers.normalizeTripId(tu.tripId)
            val cleanTuVeh = GttIdentifiers.canonicalFleetId(tu.vehicleId).ifBlank { null }
            val matchedVeh = cleanTrip?.let { vehicleByTrip[it] }
                ?: cleanTuVeh?.let { vid ->
                    vehicleByCanonId[vid] ?: allLivePool.firstOrNull {
                        GttIdentifiers.canonicalFleetId(it.vehicleId) == vid ||
                            GttIdentifiers.canonicalFleetId(it.label) == vid
                    }
                }

            if (matchedVeh == null) continue
            val patternsForVeh = if (normPref.isNotEmpty() && matchedVeh.lineCode.equals(normPref, ignoreCase = true)) {
                activePatterns
            } else {
                emptyList()
            }
            val vehHealth = GttFleetAnalyzer.assess(matchedVeh, patternsForVeh, nowMillis)
            if (vehHealth.isInDepot || vehHealth.isStaleGps) continue

            val line = when {
                !tu.routeId.isNullOrBlank() -> GttIdentifiers.normalizeGttLineCode(tu.routeId)
                else -> matchedVeh.lineCode
            }
            combined.add(
                StopArrival(
                    lineCode = line,
                    headsign = "Linea $line",
                    arrivalEpochSeconds = arrSec,
                    isRealtime = true,
                    delaySeconds = pred.delaySeconds ?: tu.delaySeconds,
                    vehicleId = matchedVeh.vehicleId,
                    tripId = cleanTrip ?: tu.tripId,
                    sourceLabel = "GTT RT",
                ),
            )
        }

        val preReconciled = GttStopArrivalsParser.deduplicateArrivals(combined)
        val dedupedPre = if (palinaArrivals.isEmpty() && matoArrivals.isEmpty()) {
            val scheduled = staticRouteStore.getScheduledArrivalsForStop(stop, normPref, nowMillis)
            // When both live stop-board sources are intentionally switched off via SourceSwitch and
            // the local GTFS timetable answered (even with 0 nighttime departures), treat the stop as answered.
            if (SourceSwitch.isOff(RemoteSource.PALINA) &&
                SourceSwitch.isOff(RemoteSource.MATO) &&
                staticRouteStore.hasCachedGtfsZip()
            ) {
                unansweredStops.remove(stopNumber)
            }
            preReconciled.addAll(scheduled)
            GttStopArrivalsParser.deduplicateArrivals(preReconciled)
        } else {
            preReconciled
        }
        val otherLineCodes = dedupedPre
            .groupBy { it.lineCode.trim().uppercase() }
            .entries
            .filter { (code, _) -> code.isNotEmpty() && !code.equals(normPref, ignoreCase = true) }
            .sortedWith(
                compareByDescending<Map.Entry<String, List<StopArrival>>> { (_, list) ->
                    list.any { it.isRealtime }
                }.thenBy { (_, list) ->
                    list.minOfOrNull { it.arrivalEpochSeconds } ?: Long.MAX_VALUE
                },
            )
            .map { it.key }
            .take(10)

        val linesNeedingPatterns = buildList {
            if (activePatterns.isEmpty() && normPref.isNotEmpty()) {
                add(normPref)
            }
            addAll(otherLineCodes)
        }.distinct()

        val activeTripIdsByLine: Map<String, Set<String>> = linesNeedingPatterns.associateWith { code ->
            allLivePool
                .asSequence()
                .filter { v ->
                    v.lineCode.equals(code, ignoreCase = true) ||
                        GttIdentifiers.normalizeGttLineCode(v.rawRouteId).equals(code, ignoreCase = true)
                }
                .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
                .toSet()
        }

        val liveCountByLine = HashMap<String, Int>()
        for (v in allLivePool) {
            val code = v.lineCode.trim().uppercase()
            if (code.isNotEmpty()) {
                liveCountByLine[code] = (liveCountByLine[code] ?: 0) + 1
            }
            val rawNorm = GttIdentifiers.normalizeGttLineCode(v.rawRouteId).trim().uppercase()
            if (rawNorm.isNotEmpty() && rawNorm != code) {
                liveCountByLine[rawNorm] = (liveCountByLine[rawNorm] ?: 0) + 1
            }
        }
        val linesNeedingMatoLive = buildList {
            val candidates = buildList {
                if (normPref.isNotEmpty()) add(normPref)
                addAll(otherLineCodes)
            }.distinct()
            for (code in candidates) {
                val rtCount = dedupedPre.count { it.lineCode.equals(code, ignoreCase = true) && it.isRealtime }
                if (rtCount == 0) continue
                val poolCount = liveCountByLine[code] ?: 0
                if (poolCount < rtCount) {
                    add(code to poolCount)
                }
            }
        }
            .sortedBy { it.second }
            .map { it.first }
            .take(4)

        var patternsTimedOut = false
        val (loadedPatterns, extraSingleLineVehicles) = coroutineScope {
            val patternsDeferred = async {
                if (linesNeedingPatterns.isEmpty()) {
                    emptyMap()
                } else {
                    val fetched = withTimeoutOrNull(4_800L) {
                        routeGeometryService.getFastRoutePatternsBatch(
                            lineCodes = linesNeedingPatterns,
                            activeTripIdsByLine = activeTripIdsByLine,
                        )
                    }
                    if (fetched == null) {
                        patternsTimedOut = true
                        routeGeometryService.getMemoryCachedPatternsBatch(linesNeedingPatterns)
                    } else {
                        fetched
                    }
                }
            }
            // Read by withRunDirections below. A few ms per line, once; on a slow phone the lines left out come at the next refresh
            launch {
                withTimeoutOrNull(TRIP_DIRECTIONS_TIMEOUT_MS) {
                    val lines = listOf(normPref) + otherLineCodes
                    val sisters = if (lines.any(GttLineFromRun::concerns)) GttLineFromRun.linesToLoad else emptyList()
                    (lines + sisters).distinct().forEach { staticRouteStore.getTripDirectionsForLineIfZipReady(it) }
                }
            }
            val extraVehiclesDeferred = async {
                if (linesNeedingMatoLive.isEmpty()) {
                    emptyList()
                } else {
                    val partialExtraVehicles = Collections.synchronizedList(mutableListOf<BusVehicle>())
                    withTimeoutOrNull(1_600L) {
                        coroutineScope {
                            linesNeedingMatoLive.forEach { code ->
                                async {
                                    val extra = fetchLiveVehiclesForSingleLine(code)
                                    if (extra.isNotEmpty()) {
                                        partialExtraVehicles.addAll(extra)
                                    }
                                }
                            }
                        }
                    }
                    synchronized(partialExtraVehicles) { partialExtraVehicles.toList() }
                }
            }
            patternsDeferred.await() to extraVehiclesDeferred.await()
        }
        val resolvedActivePatterns = activePatterns.ifEmpty { loadedPatterns[normPref].orEmpty() }
        val otherLinePatterns: Map<String, List<RoutePattern>> = loadedPatterns.filterKeys {
            !it.equals(normPref, ignoreCase = true)
        }
        if (patternsTimedOut && onDeferredPatternsReady != null) {
            routeGeometryService.notifyWhenInFlightComplete(linesNeedingPatterns) {
                stopArrivalsCache.remove(cacheKey)
                onDeferredPatternsReady()
            }
        }

        // matoArrivals too: only MaTO gives trip ids, and dedupedPre drops its rows where the palina answers
        val placement = placeStopOnLine(stop, normPref, matoArrivals + dedupedPre, resolvedActivePatterns)
        val finalArrivals = reconcileAndFinalize(
            stop = stop,
            placement = placement,
            normPref = normPref,
            liveVehicles = liveVehicles,
            allLivePool = allLivePool,
            extraSingleLineVehicles = extraSingleLineVehicles,
            dedupedPre = dedupedPre,
            resolvedActivePatterns = resolvedActivePatterns,
            otherLinePatterns = otherLinePatterns,
            nowMillis = nowMillis,
        )

        val linkedGps = finalArrivals.count { !it.vehicleId.isNullOrBlank() }
        val rtCount = finalArrivals.count { it.isRealtime }
        val summary = "#${stop.displayCode}: ${finalArrivals.size} passaggi (RT=$rtCount, GPS=$linkedGps · Palina=${palinaArrivals.size}, MaTO=${matoArrivals.size})"
        onLastSummaryUpdated(summary)
        ToBusDiagnosticsLog.record(
            category = DiagCategory.STOP,
            message = "Fermata #${stop.displayCode} (${stop.name.take(24)})",
            detail = "out=${finalArrivals.size} (RT=$rtCount GPS=$linkedGps) · Palina=${palinaArrivals.size} MaTO=${matoArrivals.size} extraBus=${extraSingleLineVehicles.size} pat=${otherLinePatterns.size}/${otherLineCodes.size}" +
                when {
                    placement.runsDirection != null -> " · verso ${placement.runsDirection} dalle corse"
                    !placement.isProven -> " · verso ignoto"
                    else -> ""
                },
            severity = if (finalArrivals.isNotEmpty()) DiagSeverity.OK else DiagSeverity.INFO,
        )
        if (dedupedPre.isNotEmpty() && !patternsTimedOut) {
            stopArrivalsCache[cacheKey] = CachedStopArrivals(
                fetchedAtMillis = nowMillis,
                preArrivals = dedupedPre.toList(),
                activePatterns = resolvedActivePatterns,
                otherLinePatterns = otherLinePatterns,
                extraSingleLineVehicles = extraSingleLineVehicles,
                placement = placement,
            )
            if (stopArrivalsCache.size > 40) {
                val cutoff = nowMillis - STOP_ARRIVALS_RECONCILE_CACHE_TTL_MS * 2L
                stopArrivalsCache.entries.removeIf { it.value.fetchedAtMillis < cutoff }
            }
        }
        finalArrivals
    }

    private fun mergeLivePool(liveVehicles: List<BusVehicle>): List<BusVehicle> {
        val base = lastPoolVehiclesProvider()
        if (base.isEmpty()) return liveVehicles
        if (liveVehicles.isEmpty()) return base
        val byCanon = LinkedHashMap<String, BusVehicle>(base.size + liveVehicles.size)
        for (v in base) {
            val key = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
            val prev = byCanon[key]
            if (prev == null || v.fetchedAtMillis >= prev.fetchedAtMillis) {
                byCanon[key] = v
            }
        }
        for (v in liveVehicles) {
            val key = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
            val prev = byCanon[key]
            if (prev == null || v.fetchedAtMillis >= prev.fetchedAtMillis) {
                byCanon[key] = v
            }
        }
        return byCanon.values.toList()
    }

    /**
     * Direction of the vehicles of every line on the card. The fetch gives it only to the line open on the map: on the
     * others it was guessed from the heading, and a vehicle leaving the stop could be announced there as live.
     */
    private fun withRunDirections(
        vehicles: List<BusVehicle>,
        linePatterns: Map<String, List<RoutePattern>>,
        nowMillis: Long,
    ): List<BusVehicle> = linePatterns.entries.fold(
        // The MaTO positions asked for this card did not go through the poll, which corrects the others
        GttLineFromRun.correct(vehicles, tripUpdatesProvider(), nowMillis, staticRouteStore::getTripDirectionsFastIfInRam),
    ) { pool, (line, patterns) ->
        GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
            vehicles = pool,
            targetLine = line,
            tripDirections = staticRouteStore.getTripDirectionsFastIfInRam(line).orEmpty(),
            routePatterns = patterns,
            activeTripUpdates = tripUpdatesProvider(),
            nowMillis = nowMillis,
        )
    }

    /** Reads the runs only for a stop missing from the drawn path of [line]: it costs a scan of trips.txt, then cached. */
    private suspend fun placeStopOnLine(
        stop: TransitStop,
        line: String,
        arrivals: List<StopArrival>,
        patterns: List<RoutePattern>,
    ): StopPlacement {
        if (patterns.distinctBy { it.directionId }.size < 2 ||
            GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(stop, patterns) != null
        ) {
            return StopPlacement(runsDirection = null, isProven = true)
        }
        val direction = GttStopArrivalsMatching.directionOfRunsAtStop(
            line = line,
            arrivals = arrivals,
            tripDirections = staticRouteStore.getTripDirectionsForLineIfZipReady(line),
        )
        return StopPlacement(runsDirection = direction, isProven = direction != null)
    }

    private fun reconcileAndFinalize(
        stop: TransitStop,
        placement: StopPlacement,
        normPref: String,
        liveVehicles: List<BusVehicle>,
        allLivePool: List<BusVehicle>,
        extraSingleLineVehicles: List<BusVehicle>,
        dedupedPre: List<StopArrival>,
        resolvedActivePatterns: List<RoutePattern>,
        otherLinePatterns: Map<String, List<RoutePattern>>,
        nowMillis: Long,
    ): List<StopArrival> {
        val nowSec = nowMillis / 1000L
        val enrichedAllLivePool = if (extraSingleLineVehicles.isNotEmpty()) {
            GttVehicleMergeEngine.mergeMultiSourceVehicles(
                matoVehicles = extraSingleLineVehicles,
                gttVehicles = allLivePool,
                busOneVehicles = emptyList(),
                nowMillis = nowMillis,
            )
        } else {
            allLivePool
        }

        val enrichedPrefVehicles = if (extraSingleLineVehicles.isNotEmpty() && normPref.isNotEmpty()) {
            val extraPref = extraSingleLineVehicles.filter {
                it.lineCode.equals(normPref, ignoreCase = true) ||
                    it.rawRouteId.equals(normPref, ignoreCase = true)
            }
            if (extraPref.isNotEmpty()) {
                GttVehicleMergeEngine.mergeMultiSourceVehicles(
                    matoVehicles = extraPref,
                    gttVehicles = liveVehicles,
                    busOneVehicles = emptyList(),
                    nowMillis = nowMillis,
                )
            } else {
                liveVehicles
            }
        } else {
            liveVehicles
        }

        val enrichedByTrip = if (extraSingleLineVehicles.isNotEmpty()) {
            enrichedAllLivePool.mapNotNull { v ->
                GttIdentifiers.normalizeTripId(v.tripId)?.let { it to v }
            }.toMap()
        } else {
            emptyMap()
        }
        val finalPreArrivals = if (enrichedByTrip.isNotEmpty()) {
            dedupedPre.map { arr ->
                if (!arr.vehicleId.isNullOrBlank()) {
                    arr
                } else {
                    val cleanTrip = GttIdentifiers.normalizeTripId(arr.tripId)
                    val matchedVeh = cleanTrip?.let { enrichedByTrip[it] }
                    if (matchedVeh != null && matchedVeh.lineCode.equals(arr.lineCode, ignoreCase = true)) {
                        arr.copy(vehicleId = matchedVeh.vehicleId)
                    } else {
                        arr
                    }
                }
            }
        } else {
            dedupedPre
        }

        val linePatterns = otherLinePatterns + (normPref to resolvedActivePatterns)
        val reconciled = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop.copy(directionId = placement.runsDirection ?: stop.directionId),
            isStopDirectionProven = placement.isProven,
            preferredLine = normPref,
            liveVehicles = withRunDirections(enrichedPrefVehicles, linePatterns, nowMillis),
            allLivePool = withRunDirections(enrichedAllLivePool, linePatterns, nowMillis),
            routePatterns = resolvedActivePatterns,
            rawArrivals = finalPreArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = otherLinePatterns,
            isLineTracked = { line -> liveTrackedLines.isTracked(line, nowMillis) },
        )

        return GttStopArrivalsParser.deduplicateArrivals(reconciled)
            .filter { it.arrivalEpochSeconds in (nowSec - 60L)..(nowSec + GttStopArrivalsParser.STOP_ARRIVAL_HORIZON_SEC) }
            .groupBy { it.lineCode.trim().uppercase() }
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<StopArrival>>> {
                    it.key.equals(normPref, ignoreCase = true)
                }.thenBy { (_, list) -> list.minOfOrNull { it.arrivalEpochSeconds } ?: Long.MAX_VALUE },
            )
            .flatMap { (lineKey, list) ->
                val cap = if (lineKey.equals(normPref, ignoreCase = true)) 8 else 6
                list.sortedBy { it.arrivalEpochSeconds }.take(cap)
            }
    }

    companion object {
        private const val SINGLE_LINE_LIVE_CACHE_TTL_MS = 25_000L
        private const val SINGLE_LINE_EMPTY_CACHE_TTL_MS = 10_000L
        private const val STOP_ARRIVALS_CACHE_TTL_MS = 12_000L
        private const val TRIP_DIRECTIONS_TIMEOUT_MS = 800L
        private const val STOP_ARRIVALS_RECONCILE_CACHE_TTL_MS = 35_000L
    }
}
