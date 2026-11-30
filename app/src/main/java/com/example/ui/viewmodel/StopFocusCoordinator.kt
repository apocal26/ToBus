package com.example.ui.viewmodel

import com.example.data.model.BusVehicle
import com.example.data.model.CameraState
import com.example.data.model.FavoriteStop
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.StopArrival
import com.example.data.model.StopSearchEntry
import com.example.data.model.TransitStop
import com.example.data.model.isGenericDirectionLabel
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.data.network.GttRealtimeRepository
import com.example.data.network.GttStaticRouteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
) {
    private var stopArrivalsJob: Job? = null
    private var focusArrivalJob: Job? = null
    private var stopSearchJob: Job? = null

    fun cancelFocusJob() {
        focusArrivalJob?.cancel()
        focusArrivalJob = null
    }

    fun cancelSelectionJobs() {
        stopArrivalsJob?.cancel()
        focusArrivalJob?.cancel()
    }

    fun selectStop(stop: TransitStop?) {
        stopArrivalsJob?.cancel()
        focusArrivalJob?.cancel()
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
                        val key = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
                        val prev = byCanon[key]
                        if (prev == null || v.fetchedAtMillis >= prev.fetchedAtMillis) byCanon[key] = v
                    }
                    for (v in state.lineVehicles) {
                        val key = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId }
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
                val clockStr = SimpleDateFormat("HH:mm", Locale.ITALY)
                    .format(Date(arrival.arrivalEpochSeconds * 1000L))
                uiState.update {
                    it.copy(
                        statusToast = if (arrival.isRealtime) {
                            tr(
                                "Orario live AVM confermato (linea $targetLine, $clockStr) · GPS del mezzo non trasmesso da GTT",
                                "Live AVM time confirmed (line $targetLine, $clockStr) · Bus GPS not broadcast by GTT",
                            )
                        } else {
                            tr(
                                "Corsa programmata linea $targetLine ($clockStr) · mezzo non ancora tracciato dal vivo",
                                "Scheduled trip line $targetLine ($clockStr) · bus not tracked live yet",
                            )
                        },
                    )
                }
                return@launch
            }

            stopArrivalsJob?.cancel()
            val currentState = uiState.value
            val matchedCanonId = GtfsRtProtobufParser.canonicalFleetId(matched.vehicleId).ifBlank { matched.vehicleId }
            val matchedTrackedBus = currentState.lineVehicles.firstOrNull {
                val cid = GtfsRtProtobufParser.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId }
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
                    statusToast = tr(
                        "Linea ${matched.lineCode} · Vettura #${matched.label}",
                        "Line ${matched.lineCode} · Bus #${matched.label}",
                    ),
                )
            }
            resolveMissingVehicleStopNames(listOf(matched))
        }
    }

    fun searchStops(query: String) {
        stopSearchJob?.cancel()
        stopSearchJob = scope.launch {
            if (query.isNotBlank()) {
                delay(90L)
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
            val matches = withContext(Dispatchers.Default) {
                GttStaticRouteStore.searchStops(
                    index = index,
                    query = query,
                    preferredLine = current.settings.selectedLine,
                    userLat = current.userLocation?.lat,
                    userLon = current.userLocation?.lon,
                )
            }
            uiState.update {
                it.copy(
                    stopSearchResults = matches,
                    isLoadingStopIndex = false,
                )
            }
            syncLinePickerState()
        }
    }

    fun openSearchedStop(entry: StopSearchEntry) {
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

    fun refreshSelectedStopArrivals(silent: Boolean = false) {
        val stop = uiState.value.selectedStop ?: return
        val line = uiState.value.settings.selectedLine
        val liveVehicles = uiState.value.lineVehicles
        val routePatterns = uiState.value.routePatterns
        stopArrivalsJob?.cancel()
        stopArrivalsJob = scope.launch {
            if (!silent) {
                uiState.update { it.copy(isLoadingStopArrivals = true) }
            }
            val arrivals = repository.fetchStopArrivals(
                stop = stop,
                preferredLine = line,
                liveVehicles = liveVehicles,
                routePatterns = routePatterns,
                forceRefresh = !silent,
            )
            if (uiState.value.selectedStop?.stopId == stop.stopId) {
                uiState.update {
                    it.copy(
                        stopArrivals = arrivals,
                        isLoadingStopArrivals = false,
                        nowMillis = System.currentTimeMillis(),
                    )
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

    fun openFavoriteStop(fav: FavoriteStop) {
        val currentLine = uiState.value.settings.selectedLine
        val needsLineSwitch = fav.lineCode.isNotBlank() && !currentLine.equals(fav.lineCode, ignoreCase = true)
        if (needsLineSwitch) {
            onSelectLine(fav.lineCode)
        }
        val stop = fav.toTransitStop()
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
