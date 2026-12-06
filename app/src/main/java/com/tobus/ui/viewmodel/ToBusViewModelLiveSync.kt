package com.tobus.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.tr
import com.tobus.data.network.DiagCategory
import com.tobus.data.network.DiagSeverity
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.network.ToBusDiagnosticsLog
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.StopArrivalAlertEngine
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
            if (currentLine.isNotEmpty() && _uiState.value.routePatterns.isEmpty() && routeLoadJob?.isActive != true) {
                loadRouteGeometry(currentLine)
            }
            if (settingsBeforeFetch.showDepotsOnMap && _uiState.value.depotZones.isEmpty()) {
                ensureDepotsLoadedIfMissing(forceImmediate = false)
            }

            val result = repository.fetchLiveVehicles(
                includeSecondaryFeeds = true,
                focusLine = currentLine.takeIf { it.isNotEmpty() },
                dataSourceMode = settingsBeforeFetch.dataSourceMode,
                includeAlerts = settingsBeforeFetch.showServiceAlerts || settingsBeforeFetch.notifyFavoriteLineAlerts,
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

                    val effectiveAlerts = if (currentSettings.showServiceAlerts) snapshot.alerts else emptyList()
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

                    _uiState.update { state ->
                        if (state.lineSelectionEpoch != epochAtStart) return@update state
                        val updatedExternal = state.focusedExternalVehicle?.let { ext ->
                            snapshot.allVehicles.firstOrNull { it.vehicleId == ext.vehicleId } ?: ext
                        }
                        val keepSelected = state.selectedVehicleId?.takeIf { id ->
                            filtered.any { it.vehicleId == id } || updatedExternal?.vehicleId == id
                        }
                        val nextActiveLines = when {
                            snapshot.availableLines.size <= 1 && state.allActiveLines.size > 1 ->
                                GttRealtimeRepository.mergeLineSummariesWithCatalog(
                                    liveSummaries = snapshot.availableLines,
                                    catalogSummaries = state.allActiveLines,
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
                        state.copy(
                            lineVehicles = filtered,
                            allActiveLines = nextActiveLines,
                            isLoadingLines = if (nextActiveLines.size > 1) false else state.isLoadingLines,
                            lineCatalogError = if (nextActiveLines.isNotEmpty()) null else state.lineCatalogError,
                            sourceStatuses = snapshot.sourceStatuses,
                            allAlerts = effectiveAlerts,
                            lineAlerts = lineAlerts,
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
                            errorMessage = null,
                            gttDataOutage = nextOutage,
                            isGttOutageDismissed = nextOutageDismissed,
                        )
                    }
                    syncLinePickerState()
                    resolveMissingVehicleStopNames(filtered)
                    if (_uiState.value.selectedVehicleId != null) {
                        syncSelectedBusTerminusDepartureImpl()
                    }
                    // Once live vehicles with tripIds arrive on this line, verify route geometry against
                    // the live tripIds so active Sunday/holiday detours match the street immediately!
                    val liveTripIds = filtered.mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }.toSet()
                    if (line.isNotEmpty() && liveTripIds.isNotEmpty() && hasVerifiedLiveRouteForLine != line && routeLoadJob?.isActive != true) {
                        hasVerifiedLiveRouteForLine = line
                        loadRouteGeometry(line, activeTripIds = liveTripIds, forceRefresh = true)
                    }
                    regenerateWidgetPreview()
                    consecutivePollFailures = 0
                    val nowSync = System.currentTimeMillis()
                    if (nowSync - lastWidgetSyncMillis >= 60_000L) {
                        lastWidgetSyncMillis = nowSync
                        viewModelScope.launch(Dispatchers.IO) {
                            BusMapWidgetProvider.syncWidgetsWithCachedSnapshot(appContext)
                        }
                    }
                    if (currentSettings.notifyFavoriteLineAlerts && snapshot.alerts.isNotEmpty()) {
                        viewModelScope.launch(Dispatchers.IO) {
                            preferences.setLastFavoriteAlertCheckMillis(evalNowMillis)
                            FavoriteAlertNotifier.processFetchedAlerts(
                                context = appContext,
                                alerts = snapshot.alerts,
                                postNotifications = true,
                                nowMillis = evalNowMillis,
                            )
                        }
                    }
                    if (snapshot.alerts.isNotEmpty() || currentSettings.showServiceAlerts) {
                        FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, snapshot.alerts)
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
                onFailure = { err ->
                    consecutivePollFailures++
                    val now = System.currentTimeMillis()
                    val outageReport = repository.getCurrentOutageReport()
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
                                err.message ?: tr("Errore di connessione ai feed GTT", "Connection error to GTT feeds")
                            } else {
                                state.errorMessage
                            },
                            gttDataOutage = outageReport,
                            isGttOutageDismissed = outageDismissed,
                        )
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
    _uiState.update { state ->
        if (state.lineSelectionEpoch != epochAtStart || state.settings.dataSourceMode != modeAtStart) {
            return@update state
        }
        val updatedExternal = state.focusedExternalVehicle?.let { ext ->
            snapshot.allVehicles.firstOrNull { it.vehicleId == ext.vehicleId } ?: ext
        }
        val keepSelected = state.selectedVehicleId?.takeIf { id ->
            filtered.any { it.vehicleId == id } || updatedExternal?.vehicleId == id
        }
        val nextActiveLines = when {
            snapshot.availableLines.size <= 1 && state.allActiveLines.size > 1 ->
                state.allActiveLines
            snapshot.availableLines.none { it.activeVehicleCount == 0 } &&
                state.allActiveLines.any { it.activeVehicleCount == 0 } ->
                GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(
                    liveSummaries = snapshot.availableLines,
                    staticCatalog = state.allActiveLines,
                )
            else -> snapshot.availableLines
        }
        state.copy(
            lineVehicles = filtered,
            allActiveLines = nextActiveLines,
            sourceStatuses = snapshot.sourceStatuses,
            selectedVehicleId = keepSelected,
            focusedExternalVehicle = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) updatedExternal else null,
            focusedExternalTerminus = if (keepSelected != null && updatedExternal?.vehicleId == keepSelected) state.focusedExternalTerminus else null,
            isLoadingFeed = false,
            lastUpdatedMillis = snapshot.fetchedAtMillis,
            feedTimestampSeconds = snapshot.feedTimestampSeconds,
            nowMillis = evalNowMillis,
            totalCityVehicles = snapshot.allVehicles.size,
            errorMessage = if (snapshot.allVehicles.isNotEmpty()) null else state.errorMessage,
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
    hasVerifiedLiveRouteForLine = null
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

    val allAlerts = if (updated.showServiceAlerts) cachedSnapshot?.alerts.orEmpty() else emptyList()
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

    _uiState.update {
        it.copy(
            settings = updated,
            lineSelectionEpoch = nextEpoch,
            lineVehicles = filtered,
            allAlerts = allAlerts,
            lineAlerts = lineAlerts,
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
            statusToast = tr("Linea $cleaned attiva", "Line $cleaned active"),
        )
    }
    syncLinePickerState()

    if (!isSameLoadedLine) {
        val initialLiveTripIds = filtered
            .mapNotNull { it.tripId?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .toSet()
        if (initialLiveTripIds.isNotEmpty()) {
            hasVerifiedLiveRouteForLine = cleaned
        }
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
                    state.copy(
                        routePatterns = patterns,
                        lineVehicles = cleanedVehicles,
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
