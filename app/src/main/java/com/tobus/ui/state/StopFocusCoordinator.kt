package com.tobus.ui.state

import com.tobus.data.timetable.GtfsStaticStopSearch
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.isGenericDirectionLabel
import com.tobus.data.model.transit.linesCallingAt
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.core.GttIdentifiers
import com.tobus.data.timetable.GttStaticRouteStore
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Same limit as the stop widget: after this time an unrefreshed forecast is no longer "Live". */
private const val LIVE_ARRIVALS_MAX_AGE_MS = 5L * 60_000L

/**
 * True for a live row that some source has just predicted. A "GPS Live" row is computed here from the last
 * known position as if it were current: without new positions it only moves the same bus later and later.
 */
private fun StopArrival.isFreshLive(): Boolean = isRealtime && sourceLabel != "GPS Live"

/**
 * What the open stop card shows after a refresh.
 *
 * With the feeds unreachable a refresh can only return the timetable (or nothing). The live forecasts
 * read a moment earlier are still the better answer, so they stay for a few minutes; after that the
 * card falls back to the timetable and nothing is called "Live" any more.
 * The 60 seconds of grace for buses just gone are the ones used everywhere else for arrivals.
 */
internal fun arrivalsToShow(
    previous: List<StopArrival>,
    fetched: List<StopArrival>,
    feedsUnreachable: Boolean,
    lastLiveAtMillis: Long,
    nowMillis: Long,
): List<StopArrival> {
    if (!feedsUnreachable || fetched.any { it.isFreshLive() }) return fetched
    val upcoming = previous.filter { it.arrivalEpochSeconds >= nowMillis / 1000L - 60L }
    val liveStillRecent = nowMillis - lastLiveAtMillis in 0L..LIVE_ARRIVALS_MAX_AGE_MS
    if (liveStillRecent && upcoming.any { it.isRealtime }) return upcoming
    return fetched.ifEmpty { upcoming.map { it.copy(isRealtime = false) } }
}

/**
 * Coordinates stop search, stop selection, real-time stop arrivals loading,
 * and arrival-chip-to-live-bus focus resolution for [ToBusViewModel].
 */
internal class StopFocusCoordinator(
    private val repository: GttRealtimeRepository,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ToBusUiState>,
    private val syncLinePickerState: () -> Unit,
    private val nextCameraFlyId: () -> Long,
    private val resolveMissingVehicleStopNames: (List<BusVehicle>) -> Unit,
    private val onSelectLine: (String) -> Unit,
    private val onRecordRecentStop: (StopSearchEntry) -> Unit = {},
    private val onRecordStopView: (TransitStop) -> Unit = {},
) {
    private var stopArrivalsJob: Job? = null
    private var reconcileStopJob: Job? = null
    private var focusArrivalJob: Job? = null
    private var stopSearchJob: Job? = null
    private val stopSearchSeq = AtomicLong(0L)
    private val stopArrivalsSeq = AtomicLong(0L)
    private val lastLiveReconcileAtMillis = AtomicLong(0L)
    private var returnStopAfterBus: TransitStop? = null
    private var returnStopArrivalsSnapshot: List<StopArrival> = emptyList()
    private var returnStopZoom: Double = 15.6

    /** Keeps [ToBusUiState.selectedStopLines] in step with the selected stop, whichever way it was selected. */
    suspend fun followSelectedStopLines() {
        uiState.map { it.selectedStop }.distinctUntilChanged().collectLatest { stop ->
            // Never the lines of the previous stop, not even while the index is being read
            uiState.update { if (it.selectedStopLines.isEmpty()) it else it.copy(selectedStopLines = emptyList()) }
            if (stop == null) return@collectLatest
            val lines = runSuspendCatching { repository.getStopSearchIndex() }.getOrDefault(emptyList()).linesCallingAt(stop)
            uiState.update { if (it.selectedStop == stop) it.copy(selectedStopLines = lines) else it }
        }
    }

    fun clearReturnOriginStop() {
        returnStopAfterBus = null
        returnStopArrivalsSnapshot = emptyList()
    }

    fun cancelFocusJob() {
        focusArrivalJob?.cancel()
        focusArrivalJob = null
    }

    fun cancelSelectionJobs() {
        stopArrivalsJob?.cancel()
        reconcileStopJob?.cancel()
        focusArrivalJob?.cancel()
    }

    fun selectStop(stop: TransitStop?) {
        stopArrivalsJob?.cancel()
        reconcileStopJob?.cancel()
        focusArrivalJob?.cancel()
        clearReturnOriginStop()
        if (stop == null) {
            uiState.update {
                it.copy(
                    selectedStop = null,
                    stopArrivals = emptyList(),
                    isLoadingStopArrivals = false,
                )
            }
            return
        }

        uiState.update { state ->
            state.copy(
                selectedVehicleId = null,
                focusedExternalVehicle = null,
                focusedExternalTerminus = null,
                focusedExternalRoutePatterns = emptyList(),
                selectedStop = stop,
                stopArrivals = emptyList(),
                isLoadingStopArrivals = true,
                nowMillis = System.currentTimeMillis(),
            )
        }
        onRecordStopView(stop)
        refreshSelectedStopArrivals(silent = false)
    }

    fun focusBusForArrival(arrival: StopArrival) {
        val state = uiState.value
        val stop = state.selectedStop ?: return
        val targetLine = arrival.lineCode.trim().uppercase()
        val isTrackedLine = targetLine.equals(state.settings.selectedLine, ignoreCase = true)

        val claimedVehicleIds = state.stopArrivals
            .asSequence()
            .filter {
                it !== arrival &&
                    it.lineCode.equals(targetLine, ignoreCase = true) &&
                    !it.vehicleId.isNullOrBlank()
            }
            .mapNotNull { it.vehicleId?.trim()?.takeIf { id -> id.isNotEmpty() } }
            .toSet()

        focusArrivalJob?.cancel()
        focusArrivalJob = scope.launch {
            val nowMillis = System.currentTimeMillis()
            val baseAllLive = run {
                val snapshotAll = repository.getLastCachedSnapshot()?.allVehicles.orEmpty()
                if (snapshotAll.isEmpty()) {
                    state.lineVehicles
                } else if (state.lineVehicles.isEmpty()) {
                    snapshotAll
                } else {
                    val byCanon = LinkedHashMap<String, BusVehicle>(snapshotAll.size + state.lineVehicles.size)
                    for (v in snapshotAll) {
                        val key = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
                        val prev = byCanon[key]
                        if (prev == null || v.fetchedAtMillis >= prev.fetchedAtMillis) byCanon[key] = v
                    }
                    for (v in state.lineVehicles) {
                        val key = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
                        val prev = byCanon[key]
                        if (prev == null || v.fetchedAtMillis >= prev.fetchedAtMillis) byCanon[key] = v
                    }
                    byCanon.values.toList()
                }
            }
            val cachedExtraLine = repository.getCachedSingleLineVehicles(targetLine, nowMillis)
            val allLive = if (cachedExtraLine.isNotEmpty()) {
                GttRealtimeRepository.mergeMultiSourceVehicles(
                    matoVehicles = cachedExtraLine,
                    gttVehicles = baseAllLive,
                    busOneVehicles = emptyList(),
                    nowMillis = nowMillis,
                )
            } else {
                baseAllLive
            }
            val targetLinePatterns = if (isTrackedLine) {
                state.routePatterns
            } else {
                val activeTrips = allLive
                    .asSequence()
                    .filter {
                        it.lineCode.equals(targetLine, ignoreCase = true) ||
                            it.rawRouteId.equals(targetLine, ignoreCase = true)
                    }
                    .mapNotNull { it.tripId?.trim()?.takeIf { tid -> tid.isNotEmpty() } }
                    .toSet()
                withContext(Dispatchers.IO) {
                    repository.getFastRoutePatternsForLine(targetLine, activeTrips)
                }
            }

            if (uiState.value.selectedStop?.stopId != stop.stopId) return@launch

            var matched = GttRealtimeRepository.findExactBusForArrival(
                arrival = arrival,
                stop = stop,
                allLivePool = allLive,
                targetLinePatterns = targetLinePatterns,
                claimedVehicleIds = claimedVehicleIds,
                nowMillis = System.currentTimeMillis(),
            )

            if (matched == null && arrival.isRealtime) {
                val onDemandLineBuses = repository.fetchLiveVehiclesForSingleLine(targetLine, forceRefresh = cachedExtraLine.isNotEmpty())
                if (uiState.value.selectedStop?.stopId != stop.stopId) return@launch
                if (onDemandLineBuses.isNotEmpty()) {
                    val expandedPool = GttRealtimeRepository.mergeMultiSourceVehicles(
                        matoVehicles = onDemandLineBuses,
                        gttVehicles = allLive,
                        busOneVehicles = emptyList(),
                        nowMillis = System.currentTimeMillis(),
                    )
                    matched = GttRealtimeRepository.findExactBusForArrival(
                        arrival = arrival,
                        stop = stop,
                        allLivePool = expandedPool,
                        targetLinePatterns = targetLinePatterns,
                        claimedVehicleIds = claimedVehicleIds,
                        nowMillis = System.currentTimeMillis(),
                    )
                }
            }

            if (matched == null) {
                uiState.update {
                    it.copy(
                        statusToast = if (arrival.isRealtime) {
                            tr("Posizione GPS non disponibile", "GPS position unavailable")
                        } else {
                            tr("Corsa stimata · GPS non attivo", "Scheduled trip · no live GPS")
                        },
                    )
                }
                return@launch
            }

            stopArrivalsJob?.cancel()
            val currentState = uiState.value
            val matchedCanonId = GttIdentifiers.canonicalFleetId(matched.vehicleId).ifBlank { matched.vehicleId }
            val matchedTrackedBus = currentState.lineVehicles.firstOrNull {
                val cid = GttIdentifiers.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId }
                cid.equals(matchedCanonId, ignoreCase = true)
            }
            val isExternal = matchedTrackedBus == null
            val selectedId = matchedTrackedBus?.vehicleId ?: matched.vehicleId
            val resolvedExtDir = if (isExternal && targetLinePatterns.isNotEmpty()) {
                GttFleetAnalyzer.resolveDirectionId(matched, targetLinePatterns)
                    ?: matched.directionId
            } else {
                null
            }
            val patternExtTerminus = if (isExternal && resolvedExtDir != null) {
                targetLinePatterns.firstOrNull { it.directionId == resolvedExtDir }?.terminusName()
            } else {
                null
            }
            val cleanHeadsign = arrival.headsign
                .takeIf { it.isNotBlank() && !isGenericDirectionLabel(it) }
                ?: patternExtTerminus
                ?: arrival.headsign.takeIf { it.isNotBlank() && !it.startsWith("Linea ", ignoreCase = true) }

            returnStopAfterBus = stop
            returnStopArrivalsSnapshot = currentState.stopArrivals
            returnStopZoom = currentState.camera.zoom.coerceIn(15.2, CameraState.MAX_ZOOM)

            val flyId = nextCameraFlyId()
            val targetCam = CameraState(
                centerLat = matched.latitude,
                centerLon = matched.longitude,
                zoom = currentState.camera.zoom.coerceAtLeast(15.6).coerceAtMost(CameraState.MAX_ZOOM),
            )
            uiState.update { current ->
                current.copy(
                    selectedStop = null,
                    stopArrivals = emptyList(),
                    isLoadingStopArrivals = false,
                    selectedVehicleId = selectedId,
                    focusedExternalVehicle = if (isExternal) matched else null,
                    focusedExternalTerminus = if (isExternal) cleanHeadsign else null,
                    focusedExternalRoutePatterns = if (isExternal) targetLinePatterns else emptyList(),
                    cameraFlyRequest = CameraFlyRequest(target = targetCam, id = flyId),
                    nowMillis = nowMillis,
                )
            }
            resolveMissingVehicleStopNames(listOf(matched))
        }
    }

    /**
     * When the currently inspected bus was opened from a stop arrival chip, Back returns cleanly
     * to that origin stop pop-up and animates the camera back onto the stop so the user can
     * immediately inspect other buses or lines.
     */
    fun returnToOriginStopFromBus(): Boolean {
        val origin = returnStopAfterBus ?: return false
        val cachedArrivals = returnStopArrivalsSnapshot
        val targetZoom = returnStopZoom.coerceIn(15.4, CameraState.MAX_ZOOM)
        clearReturnOriginStop()
        stopArrivalsJob?.cancel()
        focusArrivalJob?.cancel()

        val flyId = nextCameraFlyId()
        val targetCam = CameraState(
            centerLat = origin.lat,
            centerLon = origin.lon,
            zoom = targetZoom,
        )
        uiState.update { current ->
            current.copy(
                selectedVehicleId = null,
                focusedExternalVehicle = null,
                focusedExternalTerminus = null,
                focusedExternalRoutePatterns = emptyList(),
                selectedStop = origin,
                stopArrivals = cachedArrivals,
                isLoadingStopArrivals = cachedArrivals.isEmpty(),
                cameraFlyRequest = CameraFlyRequest(target = targetCam, id = flyId),
                nowMillis = System.currentTimeMillis(),
            )
        }
        refreshSelectedStopArrivals(silent = cachedArrivals.isNotEmpty())
        return true
    }

    fun searchStops(
        query: String,
        filterMode: GtfsStaticStopSearch.StopSearchFilterMode =
            GtfsStaticStopSearch.StopSearchFilterMode.ALL,
    ) {
        val seq = stopSearchSeq.incrementAndGet()
        stopSearchJob?.cancel()
        stopSearchJob = scope.launch {
            try {
                if (query.isNotBlank()) {
                    delay(80L)
                }
                val state = uiState.value
                if (state.stopSearchResults.isEmpty()) {
                    uiState.update { it.copy(isLoadingStopIndex = true) }
                    syncLinePickerState()
                }
                val index = withContext(Dispatchers.IO) {
                    repository.getStopSearchIndex()
                }
                val current = uiState.value
                val outcome = withContext(Dispatchers.Default) {
                    GttStaticRouteStore.searchStopsWithFilter(
                        index = index,
                        query = query,
                        preferredLine = current.settings.selectedLine,
                        favoriteLines = current.favoriteLines.toSet(),
                        filterMode = filterMode,
                        userLat = current.userLocation?.lat,
                        userLon = current.userLocation?.lon,
                    )
                }
                uiState.update {
                    it.copy(
                        stopSearchResults = outcome.results,
                        stopSearchUnfilteredCount = outcome.unfilteredMatchCount,
                        isLoadingStopIndex = false,
                    )
                }
                syncLinePickerState()
            } finally {
                if (stopSearchSeq.get() == seq && uiState.value.isLoadingStopIndex) {
                    uiState.update { it.copy(isLoadingStopIndex = false) }
                    syncLinePickerState()
                }
            }
        }
    }

    fun openSearchedStop(entry: StopSearchEntry) {
        onRecordRecentStop(entry)
        if (!uiState.value.settings.hasSelectedLine) {
            val inferredLine = entry.lines.firstOrNull { it.isNotBlank() }
            if (inferredLine != null) {
                onSelectLine(inferredLine)
            }
        }
        val state = uiState.value
        val baseStop = entry.toTransitStop(directionId = 0)
        val resolvedDirOnCurrentLine = GttRealtimeRepository.resolveStopDirectionOnLinePatterns(
            stop = baseStop,
            linePatterns = state.routePatterns,
        )
        val stop = baseStop.copy(directionId = resolvedDirOnCurrentLine ?: 0)
        val flyId = nextCameraFlyId()
        val targetCam = CameraState(
            centerLat = stop.lat,
            centerLon = stop.lon,
            zoom = state.camera.zoom.coerceAtLeast(15.6).coerceAtMost(CameraState.MAX_ZOOM),
        )
        uiState.update { current ->
            current.copy(
                cameraFlyRequest = CameraFlyRequest(target = targetCam, id = flyId),
            )
        }
        selectStop(stop)
    }

    /** Stop id and time of the last board that contained live arrivals. */
    @Volatile
    private var lastLiveArrivals: Pair<String, Long>? = null

    fun refreshSelectedStopArrivals(
        silent: Boolean = false,
        allowDeferredPatternFollowUp: Boolean = true,
    ) {
        val stop = uiState.value.selectedStop ?: return
        val line = uiState.value.settings.selectedLine
        val liveVehicles = uiState.value.lineVehicles
        val routePatterns = uiState.value.routePatterns
        val seq = stopArrivalsSeq.incrementAndGet()
        stopArrivalsJob?.cancel()
        stopArrivalsJob = scope.launch {
            try {
                if (!silent) {
                    uiState.update { it.copy(isLoadingStopArrivals = true) }
                }
                val onDeferredReady: (() -> Unit)? = if (allowDeferredPatternFollowUp) {
                    {
                        scope.launch {
                            if (uiState.value.selectedStop?.stopId == stop.stopId) {
                                refreshSelectedStopArrivals(
                                    silent = true,
                                    allowDeferredPatternFollowUp = false,
                                )
                            }
                        }
                    }
                } else {
                    null
                }
                val arrivals = repository.fetchStopArrivals(
                    stop = stop,
                    preferredLine = line,
                    liveVehicles = liveVehicles,
                    routePatterns = routePatterns,
                    forceRefresh = !silent || !allowDeferredPatternFollowUp,
                    onDeferredPatternsReady = onDeferredReady,
                )
                if (uiState.value.selectedStop?.stopId == stop.stopId) {
                    val shownAt = System.currentTimeMillis()
                    val feedsUnreachable = uiState.value.errorMessage != null
                    val boardUnanswered = repository.isStopBoardUnanswered(stop)
                    if (arrivals.any { if (feedsUnreachable) it.isFreshLive() else it.isRealtime }) {
                        lastLiveArrivals = stop.stopId to shownAt
                    }
                    val lastLiveAt = lastLiveArrivals?.takeIf { it.first == stop.stopId }?.second ?: 0L
                    uiState.update {
                        it.copy(
                            stopArrivals = arrivalsToShow(
                                previous = it.stopArrivals,
                                fetched = arrivals,
                                feedsUnreachable = it.errorMessage != null,
                                lastLiveAtMillis = lastLiveAt,
                                nowMillis = shownAt,
                            ),
                            isLoadingStopArrivals = false,
                            isStopBoardUnanswered = boardUnanswered,
                            nowMillis = System.currentTimeMillis(),
                        )
                    }
                }
            } finally {
                if (stopArrivalsSeq.get() == seq && uiState.value.isLoadingStopArrivals) {
                    uiState.update { it.copy(isLoadingStopArrivals = false) }
                }
            }
        }
    }

    /**
     * Re-reconciles the currently open stop popup in-memory against updated [ToBusUiState.lineVehicles]
     * (e.g. when an MQTT push promotes a vehicle or updates its bearing/direction) with zero network I/O.
     */
    fun reconcileSelectedStopArrivalsFromLiveVehicles(nowMillis: Long = System.currentTimeMillis()) {
        val state = uiState.value
        val stop = state.selectedStop ?: return
        if (state.isLoadingStopArrivals) return
        val prevReconcile = lastLiveReconcileAtMillis.get()
        if ((nowMillis - prevReconcile) < 2_000L) return
        if (!lastLiveReconcileAtMillis.compareAndSet(prevReconcile, nowMillis)) return

        val line = state.settings.selectedLine
        val liveVehicles = state.lineVehicles
        val routePatterns = state.routePatterns
        val seqAtStart = stopArrivalsSeq.get()
        reconcileStopJob?.cancel()
        reconcileStopJob = scope.launch {
            val reconciled = withContext(Dispatchers.Default) {
                repository.reconcileCachedStopArrivals(
                    stop = stop,
                    preferredLine = line,
                    liveVehicles = liveVehicles,
                    routePatterns = routePatterns,
                    nowMillis = nowMillis,
                )
            } ?: return@launch
            if (stopArrivalsSeq.get() == seqAtStart && uiState.value.selectedStop?.stopId == stop.stopId) {
                uiState.update { current ->
                    if (current.selectedStop?.stopId != stop.stopId || current.stopArrivals == reconciled) {
                        current
                    } else {
                        current.copy(
                            stopArrivals = reconciled,
                            nowMillis = System.currentTimeMillis(),
                        )
                    }
                }
            }
        }
    }

    fun openFavoriteStopById(stopId: String) {
        val cleaned = stopId.trim()
        if (cleaned.isEmpty()) return
        val fav = uiState.value.favoriteStops.firstOrNull {
            it.stopId.equals(cleaned, ignoreCase = true)
        } ?: return
        openFavoriteStop(fav)
    }

    /**
     * A favourite is a stop, not a stop of a line: the line being looked at stays, like for a stop opened from the search.
     * The line saved with it only serves when none has been chosen yet.
     */
    fun openFavoriteStop(fav: FavoriteStop) {
        val settings = uiState.value.settings
        if (!settings.hasSelectedLine && fav.lineCode.isNotBlank()) onSelectLine(fav.lineCode)
        val stop = fav.toTransitStop()
        // The saved direction is that of the saved line: on the one being looked at the stop may be on the other side
        val direction = GttRealtimeRepository.resolveStopDirectionOnLinePatterns(stop, uiState.value.routePatterns)
        showStop(stop.copy(directionId = direction ?: 0))
    }

    /** From an arrival alert, which is about one line: that line is shown. */
    fun openStopOnItsLine(fav: FavoriteStop) {
        val currentLine = uiState.value.settings.selectedLine
        val needsLineSwitch = fav.lineCode.isNotBlank() && !currentLine.equals(fav.lineCode, ignoreCase = true)
        if (needsLineSwitch) {
            onSelectLine(fav.lineCode)
        }
        showStop(fav.toTransitStop())
    }

    private fun showStop(stop: TransitStop) {
        val flyId = nextCameraFlyId()
        val targetCam = CameraState(
            centerLat = stop.lat,
            centerLon = stop.lon,
            zoom = uiState.value.camera.zoom.coerceAtLeast(15.4).coerceAtMost(CameraState.MAX_ZOOM),
        )
        uiState.update { state ->
            state.copy(
                cameraFlyRequest = CameraFlyRequest(target = targetCam, id = flyId),
            )
        }
        selectStop(stop)
    }
}
