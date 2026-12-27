package com.tobus.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LineSummary
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.ServiceAlertOrganizer
import com.tobus.data.model.tr
import com.tobus.data.network.DiagCategory
import com.tobus.data.network.DiagSeverity
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.network.GttRepositoryDiskCache
import com.tobus.data.network.GttRouteGeometryService
import com.tobus.data.network.ToBusDiagnosticsLog
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.StopArrivalAlertEngine
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Feeds that cover the whole city, the only ones that can tell how many vehicles each line has. */
private val CITYWIDE_FEED_IDS = setOf("gtt_official", "busone_proxy")

/** True when the vehicles-per-line counts are too old (or never read) to be shown as current. */
internal fun areLineCountsExpired(countsAtMillis: Long, nowMillis: Long): Boolean =
    countsAtMillis <= 0L || nowMillis - countsAtMillis > GttRepositoryDiskCache.ACTIVE_LINES_CACHE_TTL_MS

/**
 * Keeps the list of lines but drops the counts once expired, so "5 trams" read before losing the
 * network is not still there an hour later.
 */
internal fun withoutExpiredCounts(
    lines: List<LineSummary>,
    countsAtMillis: Long,
    nowMillis: Long,
): List<LineSummary> {
    if (!areLineCountsExpired(countsAtMillis, nowMillis) || lines.none { it.activeVehicleCount > 0 }) return lines
    return lines.map { if (it.activeVehicleCount > 0) it.copy(activeVehicleCount = 0) else it }
}

/**
 * Line counts when only MaTO answers. Its snapshot knows the followed line and lists every other one
 * with 0 vehicles: taking it as it is turned "42 active lines" into "2" one minute after losing the
 * network (24/12). So its zeros are ignored and the last citywide counts stay until they expire.
 */
internal fun keepCountsWithoutCitywideFeed(
    shown: List<LineSummary>,
    fromSnapshot: List<LineSummary>,
    countsAtMillis: Long,
    nowMillis: Long,
): List<LineSummary> = GttRealtimeRepository.mergeLineSummariesWithCatalog(
    liveSummaries = fromSnapshot.filter { it.activeVehicleCount > 0 },
    catalogSummaries = withoutExpiredCounts(shown, countsAtMillis, nowMillis),
)

/**
 * True while the MaTO stream has no vehicle for the line and the first complete refresh has not answered yet. The stream starts
 * empty and fills as vehicles report: its silence proves nothing. Taking it as an answer, the app opened on "No active trams now"
 * for about a second, with 5 trams of line 9 on the road (25/12).
 */
internal fun isStreamStillSilent(lineVehicles: List<BusVehicle>, lastUpdatedMillis: Long?): Boolean =
    lineVehicles.isEmpty() && lastUpdatedMillis == null

/**
 * When the line was last updated, after a push from the MaTO stream. Null while the first complete refresh is on its way: the few
 * vehicles already heard are shown on the map, but counting them told "1 active tram" where there were 6. If that refresh fails
 * [isLoadingFeed] turns false, and the stream alone counts.
 */
internal fun updatedAtAfterStreamPush(isLoadingFeed: Boolean, lastUpdatedMillis: Long?, streamMillis: Long): Long? =
    if (isLoadingFeed && lastUpdatedMillis == null) null else streamMillis

internal fun ToBusViewModel.refreshLiveDataImpl(isInitial: Boolean = false) {
    val refreshSeq = ++liveRefreshSeq
    val epochAtStart = lineSwitchEpoch
    refreshLiveJob?.cancel()
    refreshLiveJob = viewModelScope.launch {
        try {
            _pollProgress.value = 0f
            _uiState.update {
                it.copy(
                    isLoadingFeed = isInitial && it.lastUpdatedMillis == null,
                    isRefreshing = true,
                )
            }

            // Ensure route geometry retries automatically if initial fetch hadn't completed yet
            val settingsBeforeFetch = _uiState.value.settings
            val currentLine = settingsBeforeFetch.selectedLine.trim().uppercase()
            // The OpenStreetMap route counts as missing: it has no stops. The service itself decides how often to ask GTT again
            val isRouteMissing = _uiState.value.routePatterns.let { it.isEmpty() || GttRouteGeometryService.isFallbackRoute(it) }
            if (currentLine.isNotEmpty() && isRouteMissing && routeLoadJob?.isActive != true) {
                loadRouteGeometry(currentLine)
            }
            if (settingsBeforeFetch.showDepotsOnMap && _uiState.value.depotZones.isEmpty()) {
                ensureDepotsLoadedIfMissing(forceImmediate = false)
            }

            val result = repository.fetchLiveVehicles(
                includeSecondaryFeeds = true,
                focusLine = currentLine.takeIf { it.isNotEmpty() },
                dataSourceMode = settingsBeforeFetch.dataSourceMode,
                includeAlerts = settingsBeforeFetch.showServiceAlerts ||
                    settingsBeforeFetch.notifyFavoriteLineAlerts ||
                    settingsBeforeFetch.hasSelectedLine,
            )
            if (liveRefreshSeq != refreshSeq || lineSwitchEpoch != epochAtStart) {
                return@launch
            }
            result.fold(
                onSuccess = { snapshot ->
                    val currentSettings = _uiState.value.settings
                    val line = currentSettings.selectedLine.trim().uppercase()
                    val evalNowMillis = System.currentTimeMillis()
                    val currentPatterns = _uiState.value.routePatterns
                    val filtered = if (line.isEmpty()) {
                        emptyList()
                    } else {
                        val rawLineVehicles = snapshot.allVehicles
                            .filter {
                                it.lineCode.equals(line, ignoreCase = true) ||
                                    it.rawRouteId.equals(line, ignoreCase = true)
                            }
                            .sortedBy { it.vehicleId }
                        GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
                            vehicles = rawLineVehicles,
                            routePatterns = currentPatterns,
                            nowMillis = evalNowMillis,
                            healthyOfficialGtfsOnline = snapshot.healthyOfficialGtfsOnline,
                        )
                    }

                    val rawCrowdedVehicleAlerts = ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(
                        alerts = snapshot.alerts,
                        nowEpochSeconds = evalNowMillis / 1000L,
                    )
                    val crowdedVehicleAlerts = repository.applySimulatedVehicleCrowdingIfEnabled(
                        vehicles = filtered,
                        baseCrowded = rawCrowdedVehicleAlerts,
                        nowEpochSeconds = evalNowMillis / 1000L,
                    )
                    val generalAlerts = ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(snapshot.alerts)
                    val effectiveAlerts = if (currentSettings.showServiceAlerts) generalAlerts else emptyList()
                    val lineAlerts = if (line.isEmpty() || !currentSettings.showServiceAlerts) {
                        emptyList()
                    } else {
                        alertCoordinator.filterAlertsForLine(effectiveAlerts, line)
                    }

                    var pollFlyReq: CameraFlyRequest? = null
                    val stateForCamera = _uiState.value
                    val nextCamera = if (!hasAutoCenteredCurrentLine &&
                        stateForCamera.selectedStop == null &&
                        stateForCamera.selectedVehicleId == null &&
                        (filtered.isNotEmpty() || currentPatterns.isNotEmpty())
                    ) {
                        if (currentPatterns.isNotEmpty()) {
                            hasAutoCenteredCurrentLine = true
                        }
                        pendingViewportRouteRefit = !hasRealViewportSize
                        val fitted = computeInteractiveRouteCamera(filtered, currentPatterns)
                        pollFlyReq = CameraFlyRequest(target = fitted, id = ++cameraFlySeq, instant = false)
                        fitted
                    } else {
                        stateForCamera.camera
                    }

                    // Vehicles per line come only from the citywide feeds: MaTO alone knows the selected line
                    val hasCitywideCounts = snapshot.sourceStatuses.any { it.isOnline && it.id in CITYWIDE_FEED_IDS }
                    if (hasCitywideCounts) lineCountsAtMillis = evalNowMillis
                    val isDeviceOnline = repository.isDeviceOnline()
                    _uiState.update { state ->
                        if (state.lineSelectionEpoch != epochAtStart) return@update state
                        val updatedExternal = state.focusedExternalVehicle?.let { ext ->
                            snapshot.allVehicles.firstOrNull { it.vehicleId == ext.vehicleId } ?: ext
                        }
                        val keepSelected = state.selectedVehicleId?.takeIf { id ->
                            filtered.any { it.vehicleId == id } || updatedExternal?.vehicleId == id
                        }
                        val nextActiveLines = when {
                            (snapshot.availableLines.size <= 1 || !hasCitywideCounts) && state.allActiveLines.size > 1 ->
                                keepCountsWithoutCitywideFeed(
                                    shown = state.allActiveLines,
                                    fromSnapshot = snapshot.availableLines,
                                    countsAtMillis = lineCountsAtMillis,
                                    nowMillis = evalNowMillis,
                                )
                            snapshot.availableLines.none { it.activeVehicleCount == 0 } &&
                                state.allActiveLines.any { it.activeVehicleCount == 0 } ->
                                GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(
                                    liveSummaries = snapshot.availableLines,
                                    staticCatalog = state.allActiveLines,
                                )
                            else -> snapshot.availableLines
                        }
                        val nextOutage = snapshot.outageReport
                        if (nextOutage == null) {
                            dismissedOutageStableKey = null
                        }
                        val nextOutageDismissed = nextOutage != null && nextOutage.stableKey == dismissedOutageStableKey
                        val nextHeldTerminusIds = terminusHysteresis.updateFleet(
                            vehicles = filtered,
                            routePatterns = state.routePatterns,
                            nowMillis = evalNowMillis,
                        )
                        state.copy(
                            lineVehicles = filtered,
                            terminusHeldVehicleIds = nextHeldTerminusIds,
                            allActiveLines = nextActiveLines,
                            isLoadingLines = if (nextActiveLines.size > 1) false else state.isLoadingLines,
                            lineCatalogError = if (nextActiveLines.isNotEmpty()) null else state.lineCatalogError,
                            sourceStatuses = snapshot.sourceStatuses,
                            allAlerts = effectiveAlerts,
                            lineAlerts = lineAlerts,
                            alertsKnown = currentSettings.showServiceAlerts && repository.lastKnownAlertsOrNull() != null,
                            crowdedVehicleAlerts = crowdedVehicleAlerts,
                            camera = nextCamera,
                            cameraFlyRequest = pollFlyReq ?: state.cameraFlyRequest,
                            selectedVehicleId = keepSelected,
                            focusedExternalVehicle = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) updatedExternal else null,
                            focusedExternalTerminus = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) state.focusedExternalTerminus else null,
                            isLoadingFeed = false,
                            isRefreshing = false,
                            lastUpdatedMillis = snapshot.fetchedAtMillis,
                            feedTimestampSeconds = snapshot.feedTimestampSeconds,
                            nowMillis = evalNowMillis,
                            totalCityVehicles = snapshot.allVehicles.size,
                            errorMessage = if (isOfflineWithOldPositions(isDeviceOnline, filtered, evalNowMillis)) {
                                liveDataErrorMessage(isDeviceOnline = false)
                            } else {
                                null
                            },
                            gttDataOutage = nextOutage,
                            isGttOutageDismissed = nextOutageDismissed,
                        )
                    }
                    syncLinePickerState()
                    // On its own: a slow GitHub must not hold back the vehicles
                    viewModelScope.launch { _drawnDetours.value = repository.drawnDetours(evalNowMillis) }
                    resolveMissingVehicleStopNames(filtered)
                    if (_uiState.value.selectedVehicleId != null) {
                        syncSelectedBusTerminusDepartureImpl()
                    }
                    // Verify route geometry against today's service date, both directions' live tripIds,
                    // and real-time spatial alignment so holiday/ponte variants or detours self-heal automatically.
                    maybeAutoRefreshRouteGeometryIfNeeded(
                        line = line,
                        liveVehicles = filtered,
                        currentPatterns = _uiState.value.routePatterns,
                        evalNowMillis = evalNowMillis,
                    )
                    regenerateWidgetPreview()
                    consecutivePollFailures = 0
                    val nowSync = System.currentTimeMillis()
                    if (nowSync - lastWidgetSyncMillis >= 60_000L) {
                        lastWidgetSyncMillis = nowSync
                        viewModelScope.launch(Dispatchers.IO) {
                            BusMapWidgetProvider.syncWidgetsWithCachedSnapshot(appContext)
                        }
                    }
                    if (currentSettings.notifyFavoriteLineAlerts && generalAlerts.isNotEmpty()) {
                        viewModelScope.launch(Dispatchers.IO) {
                            preferences.setLastFavoriteAlertCheckMillis(evalNowMillis)
                            FavoriteAlertNotifier.processFetchedAlerts(
                                context = appContext,
                                alerts = generalAlerts,
                                postNotifications = true,
                                nowMillis = evalNowMillis,
                            )
                        }
                    }
                    // An empty list clears the widget only if GTT really answered "no alerts".
                    if (generalAlerts.isNotEmpty() ||
                        (currentSettings.showServiceAlerts && repository.lastKnownAlertsOrNull() != null)
                    ) {
                        FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, generalAlerts)
                    }
                    if (_uiState.value.activeLiveAlertRuleIds.isNotEmpty() && snapshot.allVehicles.isNotEmpty()) {
                        viewModelScope.launch(Dispatchers.IO) {
                            StopArrivalAlertEngine.refreshActiveFromForegroundSnapshot(
                                context = appContext,
                                liveVehicles = snapshot.allVehicles,
                                triggerTag = "FG-POLL",
                                nowMillis = evalNowMillis,
                            )
                        }
                    }
                    if (_uiState.value.selectedStop != null) {
                        refreshSelectedStopArrivals(silent = true)
                    }
                },
                onFailure = {
                    consecutivePollFailures++
                    val now = System.currentTimeMillis()
                    val outageReport = repository.getCurrentOutageReport()
                    val isDeviceOnline = repository.isDeviceOnline()
                    if (outageReport == null) {
                        dismissedOutageStableKey = null
                    }
                    val outageDismissed = outageReport != null && outageReport.stableKey == dismissedOutageStableKey
                    _uiState.update { state ->
                        if (state.lineSelectionEpoch != epochAtStart) return@update state
                        val hasRecentLiveData = state.lastUpdatedMillis != null &&
                            (now - state.lastUpdatedMillis) < 95_000L &&
                            (state.lineVehicles.isNotEmpty() || state.totalCityVehicles > 0)
                        val showOfflineBanner = !hasRecentLiveData || consecutivePollFailures >= 2
                        state.copy(
                            isLoadingFeed = false,
                            isRefreshing = false,
                            errorMessage = if (showOfflineBanner) {
                                // The technical reason is in the app's own log (debug menu), never on screen
                                liveDataErrorMessage(isDeviceOnline)
                            } else {
                                state.errorMessage
                            },
                            allActiveLines = withoutExpiredCounts(state.allActiveLines, lineCountsAtMillis, now),
                            gttDataOutage = outageReport,
                            isGttOutageDismissed = outageDismissed,
                        )
                    }
                    syncLinePickerState()
                    // Vehicle positions and stop boards are different services: the open stop is still
                    // read again, otherwise its minutes stay frozen and marked "Live" while offline.
                    if (_uiState.value.errorMessage != null && _uiState.value.selectedStop != null) {
                        refreshSelectedStopArrivals(silent = true)
                    }
                    regenerateWidgetPreview()
                },
            )
        } finally {
            if (liveRefreshSeq == refreshSeq) {
                _uiState.update { it.copy(isRefreshing = false, isLoadingFeed = false) }
            }
        }
    }
}

internal fun ToBusViewModel.onMatoLivePushImpl() {
    val currentSettingsBefore = _uiState.value.settings
    if (!currentSettingsBefore.hasSelectedLine ||
        !GttRealtimeRepository.shouldRunMatoStream(currentSettingsBefore.dataSourceMode)
    ) {
        return
    }
    if (isLinePickerOpen) {
        pendingMatoSyncOnPickerClose = true
        return
    }
    matoPushSignals.tryEmit(Unit)
}

internal fun ToBusViewModel.processMatoLivePushImpl() {
    if (isLinePickerOpen) {
        pendingMatoSyncOnPickerClose = true
        return
    }
    val epochAtStart = lineSwitchEpoch
    val currentSettings = _uiState.value.settings
    val modeAtStart = currentSettings.dataSourceMode
    if (!currentSettings.hasSelectedLine || !GttRealtimeRepository.shouldRunMatoStream(modeAtStart)) return
    val snapshot = repository.getLiveMatoOverlaySnapshot(modeAtStart) ?: return
    if (lineSwitchEpoch != epochAtStart) return
    val line = currentSettings.selectedLine.trim().uppercase()
    if (line.isEmpty()) return
    val evalNowMillis = System.currentTimeMillis()
    val currentPatterns = _uiState.value.routePatterns
    val rawLineVehicles = snapshot.allVehicles
        .filter {
            it.lineCode.equals(line, ignoreCase = true) ||
                it.rawRouteId.equals(line, ignoreCase = true)
        }
        .sortedBy { it.vehicleId }
    val filtered = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles = rawLineVehicles,
        routePatterns = currentPatterns,
        nowMillis = evalNowMillis,
        healthyOfficialGtfsOnline = snapshot.healthyOfficialGtfsOnline,
    )

    if (snapshot.allVehicles.isNotEmpty()) {
        consecutivePollFailures = 0
    }
    val isDeviceOnline = repository.isDeviceOnline()
    _uiState.update { state ->
        if (state.lineSelectionEpoch != epochAtStart || state.settings.dataSourceMode != modeAtStart) {
            return@update state
        }
        if (isStreamStillSilent(filtered, state.lastUpdatedMillis)) return@update state
        val updatedAt = updatedAtAfterStreamPush(state.isLoadingFeed, state.lastUpdatedMillis, snapshot.fetchedAtMillis)
        val updatedExternal = state.focusedExternalVehicle?.let { ext ->
            snapshot.allVehicles.firstOrNull { it.vehicleId == ext.vehicleId } ?: ext
        }
        val keepSelected = state.selectedVehicleId?.takeIf { id ->
            filtered.any { it.vehicleId == id } || updatedExternal?.vehicleId == id
        }
        val nextActiveLines = when {
            snapshot.availableLines.size <= 1 && state.allActiveLines.size > 1 ->
                state.allActiveLines
            snapshot.sourceStatuses.none { it.isOnline && it.id in CITYWIDE_FEED_IDS } && state.allActiveLines.size > 1 ->
                keepCountsWithoutCitywideFeed(
                    shown = state.allActiveLines,
                    fromSnapshot = snapshot.availableLines,
                    countsAtMillis = lineCountsAtMillis,
                    nowMillis = evalNowMillis,
                )
            snapshot.availableLines.none { it.activeVehicleCount == 0 } &&
                state.allActiveLines.any { it.activeVehicleCount == 0 } ->
                GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(
                    liveSummaries = snapshot.availableLines,
                    staticCatalog = state.allActiveLines,
                )
            else -> snapshot.availableLines
        }
        val nextHeldTerminusIds = terminusHysteresis.updateFleet(
            vehicles = filtered,
            routePatterns = state.routePatterns,
            nowMillis = evalNowMillis,
        )
        state.copy(
            lineVehicles = filtered,
            terminusHeldVehicleIds = nextHeldTerminusIds,
            allActiveLines = nextActiveLines,
            sourceStatuses = snapshot.sourceStatuses,
            selectedVehicleId = keepSelected,
            focusedExternalVehicle = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) updatedExternal else null,
            focusedExternalTerminus = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) state.focusedExternalTerminus else null,
            isLoadingFeed = updatedAt == null,
            lastUpdatedMillis = updatedAt,
            feedTimestampSeconds = snapshot.feedTimestampSeconds,
            nowMillis = evalNowMillis,
            totalCityVehicles = snapshot.allVehicles.size,
            errorMessage = errorAfterStreamPush(
                shown = state.errorMessage,
                hasVehicles = snapshot.allVehicles.isNotEmpty(),
                isOffline = isOfflineWithOldPositions(isDeviceOnline, filtered, evalNowMillis),
            ),
        )
    }
    if (_uiState.value.activeLiveAlertRuleIds.isNotEmpty() &&
        snapshot.allVehicles.isNotEmpty() &&
        (evalNowMillis - lastMatoLiveAlertSyncMillis) >= 3_000L
    ) {
        lastMatoLiveAlertSyncMillis = evalNowMillis
        viewModelScope.launch(Dispatchers.IO) {
            StopArrivalAlertEngine.refreshActiveFromForegroundSnapshot(
                context = appContext,
                liveVehicles = snapshot.allVehicles,
                triggerTag = "FG-MQTT",
                nowMillis = evalNowMillis,
            )
        }
    }
    syncLinePickerState()
    resolveMissingVehicleStopNames(filtered)
    if (_uiState.value.selectedVehicleId != null) {
        syncSelectedBusTerminusDepartureImpl()
    }
    if (_uiState.value.selectedStop != null) {
        stopFocusCoordinator.reconcileSelectedStopArrivalsFromLiveVehicles(evalNowMillis)
    }
}

internal fun ToBusViewModel.selectLineImpl(lineCode: String) {
    val raw = lineCode.trim().uppercase().ifBlank { return }
    val cleaned = GtfsRtProtobufParser.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
    val updated = preferences.updateSettings { it.copy(selectedLine = cleaned) }
    preferences.recordCommuterLineView(cleaned)
    stopFocusCoordinator.clearReturnOriginStop()
    repository.notifyFocusLineSwitched(cleaned)
    if (GttRealtimeRepository.shouldRunMatoStream(updated.dataSourceMode)) {
        repository.startMatoLiveStream(cleaned, owner = mqttStreamOwner) { onMatoLivePush() }
        repository.updateMatoLiveLine(cleaned)
    } else {
        repository.stopMatoLiveStream(owner = mqttStreamOwner)
    }
    val nextEpoch = ++lineSwitchEpoch
    hasAutoCenteredCurrentLine = false
    needsRouteRefit = true
    resetLiveRouteVerificationState()
    pendingViewportRouteRefit = !hasRealViewportSize

    val cachedSnapshot = repository.getLastCachedSnapshot()
    val previousState = _uiState.value
    val isSameLoadedLine = previousState.settings.selectedLine.equals(cleaned, ignoreCase = true) &&
        previousState.routePatterns.isNotEmpty()
    val rawFiltered = cachedSnapshot?.allVehicles
        ?.filter {
            it.lineCode.equals(cleaned, ignoreCase = true) ||
                it.rawRouteId.equals(cleaned, ignoreCase = true)
        }
        ?.sortedBy { it.vehicleId }
        .orEmpty()
    val filtered = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles = rawFiltered,
        routePatterns = if (isSameLoadedLine) previousState.routePatterns else emptyList(),
        nowMillis = System.currentTimeMillis(),
        healthyOfficialGtfsOnline = cachedSnapshot?.healthyOfficialGtfsOnline ?: false,
    )

    // Not from the snapshot: one read for a widget carries no alerts and would empty the list.
    val rawCachedAlerts = repository.lastKnownAlertsOrNull().orEmpty()
    val generalCachedAlerts = ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(rawCachedAlerts)
    val allAlerts = if (updated.showServiceAlerts) generalCachedAlerts else emptyList()
    val lineAlerts = if (updated.showServiceAlerts) {
        alertCoordinator.filterAlertsForLine(allAlerts, cleaned)
    } else {
        emptyList()
    }

    var selectFlyReq: CameraFlyRequest? = null
    val nextCamera = when {
        isSameLoadedLine -> {
            hasAutoCenteredCurrentLine = true
            needsRouteRefit = false
            val fitted = computeInteractiveRouteCamera(filtered, previousState.routePatterns)
            selectFlyReq = CameraFlyRequest(target = fitted, id = ++cameraFlySeq, instant = false)
            fitted
        }
        filtered.isNotEmpty() -> computeInteractiveRouteCamera(filtered, emptyList())
        else -> previousState.camera
    }

    if (!isSameLoadedLine) {
        terminusHysteresis.clear()
    }
    val selectNowMillis = System.currentTimeMillis()
    val nextHeldTerminusIds = if (isSameLoadedLine) {
        terminusHysteresis.updateFleet(
            vehicles = filtered,
            routePatterns = previousState.routePatterns,
            nowMillis = selectNowMillis,
        )
    } else {
        emptySet()
    }
    val rawCrowdedOnSelect = if (rawCachedAlerts.isNotEmpty()) {
        ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(
            alerts = rawCachedAlerts,
            nowEpochSeconds = selectNowMillis / 1000L,
        )
    } else {
        previousState.crowdedVehicleAlerts
    }
    val crowdedOnSelect = repository.applySimulatedVehicleCrowdingIfEnabled(
        vehicles = filtered,
        baseCrowded = rawCrowdedOnSelect,
        nowEpochSeconds = selectNowMillis / 1000L,
    )
    _uiState.update {
        it.copy(
            settings = updated,
            lineSelectionEpoch = nextEpoch,
            lineVehicles = filtered,
            terminusHeldVehicleIds = nextHeldTerminusIds,
            allAlerts = allAlerts,
            lineAlerts = lineAlerts,
            crowdedVehicleAlerts = crowdedOnSelect,
            routePatterns = if (isSameLoadedLine) it.routePatterns else emptyList(),
            isLoadingInitialRoute = !isSameLoadedLine,
            selectedVehicleId = null,
            selectedBusTerminusDeparture = null,
            focusedExternalVehicle = null,
            focusedExternalTerminus = null,
            focusedExternalRoutePatterns = emptyList(),
            selectedStop = null,
            stopArrivals = emptyList(),
            isLoadingStopArrivals = false,
            camera = nextCamera,
            cameraFlyRequest = selectFlyReq ?: it.cameraFlyRequest,
        )
    }
    syncLinePickerState()

    if (!isSameLoadedLine) {
        val initialLiveTripIds = filtered
            .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .toSet()
        // Do NOT mark the line as live-verified here because loadRouteGeometry runs with
        // forceRefresh = false (it may return a disk cache written earlier without activeTripIds).
        // Live verification & mismatch self-healing run automatically once geometry & live buses are ready.
        loadRouteGeometry(
            lineCode = cleaned,
            activeTripIds = initialLiveTripIds,
            isInitialRouteLoad = true,
        )
    }
    resolveMissingVehicleStopNames(filtered)
    if (filtered.isEmpty() || updated.dataSourceMode == DataSourceMode.MATO_LIVE) {
        refreshLiveData(isInitial = cachedSnapshot == null)
    }
    regenerateWidgetPreview()
}

internal fun ToBusViewModel.loadRouteGeometryImpl(
    lineCode: String,
    activeTripIds: Set<String> = emptySet(),
    forceRefresh: Boolean = false,
    isInitialRouteLoad: Boolean = false,
) {
    routeLoadJob?.cancel()
    val currentSeq = ++routeLoadSeq
    val epochAtStart = lineSwitchEpoch
    routeLoadJob = viewModelScope.launch {
        try {
            val patterns = repository.fetchRoutePatterns(
                lineCode = lineCode,
                activeTripIds = activeTripIds,
                forceRefresh = forceRefresh,
            )
            if (lineSwitchEpoch != epochAtStart ||
                !_uiState.value.settings.selectedLine.equals(lineCode, ignoreCase = true)
            ) {
                return@launch
            }
            if (patterns.isNotEmpty()) {
                val loadedAtMillis = System.currentTimeMillis()
                loadedRouteDateYyyyMmDd = GttRouteGeometryService.formatRomeYyyyMmDd(loadedAtMillis)
                // Pre-warm compact terminus departure index in RAM (~8 KB) so tapping a bus at terminus is instant
                viewModelScope.launch(Dispatchers.IO) {
                    repository.prefetchTerminusScheduleForLine(lineCode)
                }
                val existingPatterns = _uiState.value.routePatterns
                val isUnchangedRefresh = !isInitialRouteLoad &&
                    !needsRouteRefit &&
                    existingPatterns.size == patterns.size &&
                    existingPatterns.indices.all { i ->
                        val a = existingPatterns[i]
                        val b = patterns[i]
                        a.id == b.id &&
                            a.directionId == b.directionId &&
                            a.stops.size == b.stops.size &&
                            a.points.size == b.points.size
                    }
                if (isUnchangedRefresh) {
                    if (_uiState.value.selectedVehicleId != null) {
                        syncSelectedBusTerminusDepartureImpl()
                    }
                    return@launch
                }
                val shouldRefit = needsRouteRefit &&
                    _uiState.value.selectedStop == null &&
                    _uiState.value.selectedVehicleId == null
                needsRouteRefit = false
                var fittedTarget: CameraState? = null
                val refitFly = if (shouldRefit) {
                    hasAutoCenteredCurrentLine = true
                    pendingViewportRouteRefit = !hasRealViewportSize
                    val target = computeInteractiveRouteCamera(_uiState.value.lineVehicles, patterns)
                    fittedTarget = target
                    cameraFlySeq++
                    CameraFlyRequest(
                        target = target,
                        id = cameraFlySeq,
                        instant = false,
                    )
                } else {
                    null
                }
                val postRouteDrops = mutableListOf<Pair<BusVehicle, String>>()
                _uiState.update { state ->
                    if (state.lineSelectionEpoch != epochAtStart) return@update state
                    val evalNow = System.currentTimeMillis()
                    val audit = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
                        vehicles = state.lineVehicles,
                        routePatterns = patterns,
                        nowMillis = evalNow,
                        healthyOfficialGtfsOnline = repository.getLastCachedSnapshot()?.healthyOfficialGtfsOnline ?: false,
                    )
                    val cleanedVehicles = audit.kept
                    if (audit.dropped.isNotEmpty() && postRouteDrops.isEmpty()) {
                        postRouteDrops.addAll(audit.dropped)
                    }
                    val keepSel = state.selectedVehicleId?.takeIf { selId ->
                        cleanedVehicles.any { it.vehicleId == selId } ||
                            state.focusedExternalVehicle?.vehicleId == selId
                    }
                    val nextHeldTerminusIds = terminusHysteresis.updateFleet(
                        vehicles = cleanedVehicles,
                        routePatterns = patterns,
                        nowMillis = evalNow,
                    )
                    state.copy(
                        routePatterns = patterns,
                        lineVehicles = cleanedVehicles,
                        terminusHeldVehicleIds = nextHeldTerminusIds,
                        selectedVehicleId = keepSel,
                        nowMillis = evalNow,
                        isLoadingInitialRoute = false,
                        camera = fittedTarget ?: state.camera,
                        cameraFlyRequest = refitFly ?: state.cameraFlyRequest,
                    )
                }
                if (postRouteDrops.isNotEmpty()) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.VEHICLE,
                        message = "Percorso L.$lineCode caricato → scartati ${postRouteDrops.size} mezzi",
                        detail = postRouteDrops.joinToString(", ") { (b, r) -> "#${b.vehicleId}:$r" },
                        severity = DiagSeverity.WARN,
                    )
                }
                if (_uiState.value.selectedVehicleId != null) {
                    syncSelectedBusTerminusDepartureImpl()
                }
                regenerateWidgetPreview()

                // If we just hydrated from disk/RAM cache (!forceRefresh) and live vehicles already
                // on screen disagree with this cached route, self-heal immediately without waiting for next poll.
                if (!forceRefresh) {
                    val currentLive = _uiState.value.lineVehicles
                    if (currentLive.isNotEmpty()) {
                        val evalNow = System.currentTimeMillis()
                        val mismatch = GttFleetAnalyzer.detectCachedRouteMismatch(
                            vehicles = currentLive,
                            routePatterns = patterns,
                            nowMillis = evalNow,
                        )
                        if (mismatch != null && evalNow - lastAutoRouteHealMillis >= AUTO_ROUTE_HEAL_NEW_TRIPS_COOLDOWN_MS) {
                            val liveTrips = currentLive
                                .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
                                .toSet()
                            val liveDirsMask = currentLive.fold(0) { acc, v ->
                                if (v.tripId.isNullOrBlank()) acc
                                else when (v.directionId) {
                                    0 -> acc or 1
                                    1 -> acc or 2
                                    else -> acc
                                }
                            }
                            lastAutoRouteHealMillis = evalNow
                            lastAutoRouteHealTripSignature = liveTrips.sorted().joinToString(",")
                            val todayDate = GttRouteGeometryService.formatRomeYyyyMmDd(evalNow)
                            verifiedLiveRouteKey = "${lineCode.trim().uppercase()}|$todayDate"
                            verifiedLiveRouteDirsMask = verifiedLiveRouteDirsMask or liveDirsMask
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.ROUTE,
                                message = "Cache percorso L.$lineCode disallineata · ricarico",
                                detail = "$mismatch liveTrips=${liveTrips.size}",
                                severity = DiagSeverity.WARN,
                            )
                            loadRouteGeometry(lineCode, activeTripIds = liveTrips, forceRefresh = true)
                        }
                    }
                }
            }
        } finally {
            if (routeLoadSeq == currentSeq &&
                lineSwitchEpoch == epochAtStart &&
                (isInitialRouteLoad || _uiState.value.isLoadingInitialRoute)
            ) {
                _uiState.update { it.copy(isLoadingInitialRoute = false) }
            }
        }
    }
}

private const val AUTO_ROUTE_HEAL_NEW_TRIPS_COOLDOWN_MS = 90_000L
private const val AUTO_ROUTE_HEAL_SAME_TRIPS_COOLDOWN_MS = 5L * 60L * 1000L

private fun ToBusViewModel.maybeAutoRefreshRouteGeometryIfNeeded(
    line: String,
    liveVehicles: List<BusVehicle>,
    currentPatterns: List<RoutePattern>,
    evalNowMillis: Long,
) {
    if (line.isEmpty() || routeLoadJob?.isActive == true) return
    val todayRomeDate = GttRouteGeometryService.formatRomeYyyyMmDd(evalNowMillis)
    val liveTripIds = liveVehicles
        .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
        .toSet()
    val liveDirsMask = liveVehicles.fold(0) { acc, v ->
        if (v.tripId.isNullOrBlank()) acc
        else when (v.directionId) {
            0 -> acc or 1
            1 -> acc or 2
            else -> acc
        }
    }
    val verifyKey = "$line|$todayRomeDate"

    // 1. Service-day rollover (e.g., Sunday festivo -> Monday feriale across midnight while app stayed alive):
    if (loadedRouteDateYyyyMmDd != null && loadedRouteDateYyyyMmDd != todayRomeDate) {
        resetLiveRouteVerificationState()
        ToBusDiagnosticsLog.record(
            category = DiagCategory.ROUTE,
            message = "Cambio giorno servizio · ricarico percorso L.$line",
            detail = "date=$todayRomeDate liveTrips=${liveTripIds.size}",
            severity = DiagSeverity.INFO,
        )
        if (liveTripIds.isNotEmpty()) {
            verifiedLiveRouteKey = verifyKey
            verifiedLiveRouteDirsMask = liveDirsMask
        }
        loadRouteGeometry(line, activeTripIds = liveTripIds, forceRefresh = true)
        return
    }

    // 2. First live-trip verification for this (line, serviceDate), OR newly observed direction tripId
    //    (e.g., first poll only had direction 0 trips, now direction 1 trips arrived too):
    if (liveTripIds.isNotEmpty()) {
        val needsInitialVerify = verifiedLiveRouteKey != verifyKey
        val newlyCoveredDirection = !needsInitialVerify && (liveDirsMask and verifiedLiveRouteDirsMask.inv()) != 0
        if (needsInitialVerify || newlyCoveredDirection) {
            verifiedLiveRouteKey = verifyKey
            verifiedLiveRouteDirsMask = if (needsInitialVerify) liveDirsMask else (verifiedLiveRouteDirsMask or liveDirsMask)
            loadRouteGeometry(line, activeTripIds = liveTripIds, forceRefresh = true)
            return
        }
    }

    // 3. Spatial route mismatch self-healing (holiday/ponte branch, morning market detour, or temporary
    //    GTT diversion): if an active non-depot bus clearly deviates from its cached direction polyline
    //    or from the whole cached route, automatically refresh the route geometry with live tripIds.
    if (currentPatterns.isNotEmpty() && liveVehicles.isNotEmpty()) {
        val mismatchReason = GttFleetAnalyzer.detectCachedRouteMismatch(
            vehicles = liveVehicles,
            routePatterns = currentPatterns,
            nowMillis = evalNowMillis,
        )
        if (mismatchReason != null) {
            val tripSignature = liveTripIds.sorted().joinToString(",")
            val elapsedSinceHeal = evalNowMillis - lastAutoRouteHealMillis
            val cooldownMs = if (tripSignature.isNotEmpty() && tripSignature != lastAutoRouteHealTripSignature) {
                AUTO_ROUTE_HEAL_NEW_TRIPS_COOLDOWN_MS
            } else {
                AUTO_ROUTE_HEAL_SAME_TRIPS_COOLDOWN_MS
            }
            if (elapsedSinceHeal >= cooldownMs) {
                lastAutoRouteHealMillis = evalNowMillis
                lastAutoRouteHealTripSignature = tripSignature
                verifiedLiveRouteKey = verifyKey
                verifiedLiveRouteDirsMask = verifiedLiveRouteDirsMask or liveDirsMask
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.ROUTE,
                    message = "Percorso L.$line disallineato dai bus · auto-aggiornamento",
                    detail = "$mismatchReason liveTrips=${liveTripIds.size}",
                    severity = DiagSeverity.WARN,
                )
                loadRouteGeometry(line, activeTripIds = liveTripIds, forceRefresh = true)
            }
        }
    }
}

/** From this age on a position is no longer called live. */
internal const val POSITIONS_OLD_AFTER_SECONDS = 60L

/** Age of the newest position of the line; null without vehicles or without a time. */
internal fun newestPositionAgeSeconds(vehicles: List<BusVehicle>, nowMillis: Long): Long? =
    vehicles.mapNotNull { it.gpsAgeSeconds(nowMillis) }.minOrNull()

/**
 * With the network gone the fetch still succeeds, on the vehicles it remembers: a minute later the map said "9 active trams",
 * green, and nothing about the connection (27/12/2026). The age must agree too: where Android does not validate a network
 * that works, the positions are fresh and nobody is offline.
 */
internal fun isOfflineWithOldPositions(isDeviceOnline: Boolean, vehicles: List<BusVehicle>, nowMillis: Long): Boolean =
    !isDeviceOnline && (newestPositionAgeSeconds(vehicles, nowMillis) ?: Long.MAX_VALUE) >= POSITIONS_OLD_AFTER_SECONDS

/**
 * A push of the MaTO stream with vehicles means that data is back. Not with the network gone: the stream then repeats the vehicles
 * it remembers, and the notice about the connection went away by itself after a few seconds (27/12/2026).
 */
internal fun errorAfterStreamPush(shown: String?, hasVehicles: Boolean, isOffline: Boolean): String? =
    if (hasVehicles && !isOffline) null else shown

/** "Check your connection" only when it can be the connection: with the servers down and the network fine it sent people to the wrong place. */
internal fun liveDataErrorMessage(isDeviceOnline: Boolean): String = if (isDeviceOnline) {
    tr(
        "I server GTT non rispondono. Riprovo da solo tra pochi secondi.",
        "GTT servers are not responding. Trying again on its own in a few seconds.",
    )
} else {
    tr(
        "Dati in tempo reale non raggiungibili. Controlla la connessione.",
        "Real-time data unreachable. Check your connection.",
    )
}
