package com.tobus.ui.viewmodel

import androidx.lifecycle.viewModelScope
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
import com.tobus.data.model.tr
import com.tobus.data.network.GttRealtimeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun ToBusViewModel.updateCameraImpl(camera: CameraState) {
    _uiState.update { it.copy(camera = camera) }
}

internal fun ToBusViewModel.updateViewportSizeImpl(widthDp: Int, heightDp: Int) {
    if (widthDp > 0 && heightDp > 0) {
        val sizeChangedSignificantly = kotlin.math.abs(lastViewportDp.first - widthDp) > 16 ||
            kotlin.math.abs(lastViewportDp.second - heightDp) > 16
        val firstReal = !hasRealViewportSize
        hasRealViewportSize = true
        lastViewportDp = widthDp to heightDp
        val state = _uiState.value
        if ((firstReal || (pendingViewportRouteRefit && sizeChangedSignificantly)) &&
            state.routePatterns.isNotEmpty() &&
            state.selectedStop == null &&
            state.selectedVehicleId == null
        ) {
            pendingViewportRouteRefit = false
            hasAutoCenteredCurrentLine = true
            val fitted = computeInteractiveRouteCamera(state.lineVehicles, state.routePatterns)
            val flyReq = CameraFlyRequest(target = fitted, id = ++cameraFlySeq, instant = false)
            _uiState.update { current ->
                if (current.routePatterns.isEmpty() || current.selectedStop != null || current.selectedVehicleId != null) {
                    current
                } else {
                    current.copy(camera = fitted, cameraFlyRequest = flyReq)
                }
            }
        }
    }
}

internal fun ToBusViewModel.consumeCameraFlyRequestImpl(flyId: Long) {
    _uiState.update { state ->
        if (state.cameraFlyRequest?.id == flyId) {
            state.copy(cameraFlyRequest = null)
        } else {
            state
        }
    }
}

internal fun ToBusViewModel.fitLineInViewImpl() {
    val state = _uiState.value
    val next = computeInteractiveRouteCamera(state.lineVehicles, state.routePatterns)
    val fly = CameraFlyRequest(target = next, id = ++cameraFlySeq, instant = false)
    _uiState.update { it.copy(camera = next, cameraFlyRequest = fly) }
}

internal fun ToBusViewModel.zoomByImpl(delta: Double) {
    _uiState.update { state ->
        val nextZoom = (state.camera.zoom + delta).coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM)
        state.copy(camera = state.camera.copy(zoom = nextZoom))
    }
}

internal fun ToBusViewModel.selectVehicleImpl(vehicle: BusVehicle?) {
    if (vehicle == null || vehicle.vehicleId != _uiState.value.selectedVehicleId) {
        stopFocusCoordinator.clearReturnOriginStop()
    }
    if (vehicle != null) {
        stopFocusCoordinator.cancelSelectionJobs()
    }
    val flyReq = if (vehicle != null) {
        cameraFlySeq++
        val currentCam = _uiState.value.camera
        CameraFlyRequest(
            target = currentCam.copy(
                centerLat = vehicle.latitude,
                centerLon = vehicle.longitude,
                zoom = currentCam.zoom.coerceAtLeast(15.2),
            ),
            id = cameraFlySeq,
        )
    } else {
        null
    }
    _uiState.update { state ->
        val keepExternal = vehicle != null && state.focusedExternalVehicle?.vehicleId == vehicle.vehicleId
        state.copy(
            selectedVehicleId = vehicle?.vehicleId,
            focusedExternalVehicle = if (keepExternal) state.focusedExternalVehicle else null,
            focusedExternalTerminus = if (keepExternal) state.focusedExternalTerminus else null,
            focusedExternalRoutePatterns = if (keepExternal) state.focusedExternalRoutePatterns else emptyList(),
            selectedStop = if (vehicle != null) null else state.selectedStop,
            stopArrivals = if (vehicle != null) emptyList() else state.stopArrivals,
            isLoadingStopArrivals = if (vehicle != null) false else state.isLoadingStopArrivals,
            cameraFlyRequest = flyReq ?: state.cameraFlyRequest,
            nowMillis = System.currentTimeMillis(),
        )
    }
}

internal fun ToBusViewModel.navigateBackFromInspectorImpl() {
    val state = _uiState.value
    if (state.selectedVehicle != null) {
        if (stopFocusCoordinator.returnToOriginStopFromBus()) {
            return
        }
        selectVehicle(null)
        return
    }
    if (state.selectedStop != null) {
        selectStop(null)
    }
}

internal fun ToBusViewModel.setMapStyleImpl(style: MapStyle) {
    val updated = preferences.updateSettings { it.copy(mapStyle = style) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setCameraModeImpl(mode: WidgetCameraMode) {
    val updated = preferences.updateSettings { it.copy(cameraMode = mode) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setWidgetFramingRadiusImpl(radius: WidgetFramingRadius) {
    if (_uiState.value.settings.widgetFramingRadius == radius) return
    val updated = preferences.updateSettings { it.copy(widgetFramingRadius = radius) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setWidgetDirectionFilterImpl(filter: WidgetDirectionFilter) {
    if (_uiState.value.settings.widgetDirectionFilter == filter) return
    val updated = preferences.updateSettings { it.copy(widgetDirectionFilter = filter) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setWidgetAnchorStopIdImpl(stopId: String?) {
    val normalized = stopId?.trim()?.takeIf { it.isNotEmpty() }
    if (_uiState.value.settings.widgetAnchorStopId == normalized) return
    val updated = preferences.updateSettings { it.copy(widgetAnchorStopId = normalized) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.saveCurrentMapAsWidgetAreaImpl() {
    val currentCam = _uiState.value.camera
    val updated = preferences.updateSettings {
        it.copy(
            cameraMode = WidgetCameraMode.FIXED_AREA,
            fixedCamera = currentCam,
        )
    }
    _uiState.update {
        it.copy(
            settings = updated,
            statusToast = tr("Inquadratura salvata per il widget", "Map framing saved for widget"),
        )
    }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setShowVehicleLabelsImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showVehicleLabels = show) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setShowRouteLineImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showRouteLine = show) }
    _uiState.update { it.copy(settings = updated) }
}

internal fun ToBusViewModel.setShowStopsOnMapImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showStopsOnMap = show) }
    _uiState.update { it.copy(settings = updated) }
}

internal fun ToBusViewModel.setShowDepotsOnMapImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showDepotsOnMap = show) }
    _uiState.update { it.copy(settings = updated) }
    if (show && _uiState.value.depotZones.isEmpty()) {
        ensureDepotsLoadedIfMissing(forceImmediate = true)
    }
}

internal fun ToBusViewModel.ensureDepotsLoadedIfMissingImpl(forceImmediate: Boolean) {
    if (_uiState.value.depotZones.isNotEmpty()) return
    if (depotLoadJob?.isActive == true) return
    val now = System.currentTimeMillis()
    if (!forceImmediate && lastDepotAttemptMillis > 0L && (now - lastDepotAttemptMillis) < 40_000L) {
        return
    }
    lastDepotAttemptMillis = now
    depotLoadJob = viewModelScope.launch(Dispatchers.IO) {
        val cachedDepots = repository.getCachedVerifiedDepotsFast()
        if (cachedDepots.isNotEmpty()) {
            _uiState.update { it.copy(depotZones = cachedDepots) }
        }
        val loadedDepots = repository.ensureDepotPolygonsLoaded()
        if (loadedDepots.isNotEmpty() && loadedDepots != _uiState.value.depotZones) {
            _uiState.update { it.copy(depotZones = loadedDepots) }
        }
    }
}

internal fun ToBusViewModel.setColorByDirectionImpl(enabled: Boolean) {
    val updated = preferences.updateSettings { it.copy(colorByDirection = enabled) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
}

internal fun ToBusViewModel.setRouteColorPaletteImpl(palette: RouteColorPalette) {
    if (_uiState.value.settings.routeColorPalette == palette) return
    val updated = preferences.updateSettings { it.copy(routeColorPalette = palette) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true, includeStops = true, includeAlerts = true)
}

internal fun ToBusViewModel.setShowRouteInWidgetImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showRouteInWidget = show) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setShowFavoriteStopsInWidgetImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showFavoriteStopsInWidget = show) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setHideInactiveInWidgetImpl(hide: Boolean) {
    val updated = preferences.updateSettings { it.copy(hideInactiveInWidget = hide) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setRefreshIntervalImpl(interval: RefreshInterval) {
    val updated = preferences.updateSettings { it.copy(refreshInterval = interval) }
    _uiState.update { it.copy(settings = updated) }
    requestWidgetUpdatesAsync(includeMap = true, rescheduleInterval = interval)
}

internal fun ToBusViewModel.setDataSourceModeImpl(mode: DataSourceMode) {
    val previous = _uiState.value.settings.dataSourceMode
    if (previous == mode) return
    val updated = preferences.updateSettings { it.copy(dataSourceMode = mode) }
    if (updated.hasSelectedLine && GttRealtimeRepository.shouldRunMatoStream(mode)) {
        repository.startMatoLiveStream(updated.selectedLine) { onMatoLivePush() }
    } else {
        repository.stopMatoLiveStream()
    }
    consecutivePollFailures = 0
    _uiState.update {
        it.copy(
            settings = updated,
            errorMessage = null,
            statusToast = if (mode == DataSourceMode.AUTO) {
                tr("Fonte dati: Automatico (multi-fonte)", "Data source: Automatic (multi-source)")
            } else {
                tr("Fonte fissa: ${mode.labelIt}", "Fixed source: ${mode.labelIt}")
            },
        )
    }
    refreshLiveData(isInitial = false)
    requestWidgetUpdatesAsync(includeMap = true, includeStops = false)
}

internal fun ToBusViewModel.setLivePollIntervalImpl(interval: LivePollInterval) {
    val updated = preferences.updateSettings { it.copy(livePollInterval = interval) }
    _uiState.update {
        it.copy(
            settings = updated,
            statusToast = tr(
                "Aggiornamento mappa ogni ${interval.labelIt}",
                "Map refresh every ${interval.labelIt}",
            ),
        )
    }
}

internal fun ToBusViewModel.setKeepScreenOnImpl(enabled: Boolean) {
    val updated = preferences.updateSettings { it.copy(keepScreenOn = enabled) }
    _uiState.update { it.copy(settings = updated) }
}

internal fun ToBusViewModel.setShowServiceAlertsImpl(enabled: Boolean) {
    val updated = preferences.updateSettings { it.copy(showServiceAlerts = enabled) }
    _uiState.update { state ->
        state.copy(
            settings = updated,
            allAlerts = if (enabled) state.allAlerts else emptyList(),
            lineAlerts = if (enabled) state.lineAlerts else emptyList(),
        )
    }
    if (enabled) {
        refreshLiveData(isInitial = false)
    }
}

internal fun ToBusViewModel.setHideInactiveOnMapImpl(hide: Boolean) {
    val updated = preferences.updateSettings { it.copy(hideInactiveOnMap = hide) }
    _uiState.update { it.copy(settings = updated) }
}

internal fun ToBusViewModel.dismissGttOutageBannerImpl() {
    val current = _uiState.value.gttDataOutage ?: return
    dismissedOutageStableKey = current.stableKey
    _uiState.update { it.copy(isGttOutageDismissed = true) }
}

internal fun ToBusViewModel.syncOutageStateFromRepositoryImpl(resetDismissal: Boolean = true) {
    val report = repository.getCurrentOutageReport()
    if (resetDismissal || report == null) {
        dismissedOutageStableKey = null
    }
    _uiState.update {
        it.copy(
            gttDataOutage = report,
            isGttOutageDismissed = report != null && report.stableKey == dismissedOutageStableKey,
        )
    }
}

internal fun ToBusViewModel.clearAppCachesImpl() {
    viewModelScope.launch {
        repository.clearLocalCaches()
        hasVerifiedLiveRouteForLine = null
        val currentLine = _uiState.value.settings.selectedLine.trim().uppercase()
        _uiState.update {
            it.copy(
                statusToast = tr("Cache svuotata · percorsi ricaricati", "Cache cleared · routes reloaded"),
            )
        }
        if (currentLine.isNotEmpty()) {
            loadRouteGeometry(currentLine, forceRefresh = true)
        }
        refreshLiveData(isInitial = false)
    }
}
