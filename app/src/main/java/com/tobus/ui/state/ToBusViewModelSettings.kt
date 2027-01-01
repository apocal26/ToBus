package com.tobus.ui.state

import com.tobus.data.preferences.exportConfigBackupJson
import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.data.preferences.importConfigBackup
import com.tobus.data.preferences.recordCommuterHistoricTramSpot
import com.tobus.data.preferences.setMapHintPending
import com.tobus.data.preferences.updateSettings
import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.core.GttIdentifiers
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.launcher.AppShortcutsManager
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.notifications.StopArrivalAlertEngine
import com.tobus.notifications.StopArrivalAlertScheduler
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        if (GttHistoricTrams.resolveHistoricTramInfo(vehicle.lineCode, vehicle.label) != null) {
            preferences.recordCommuterHistoricTramSpot(vehicle.label.ifBlank { vehicle.vehicleId })
        }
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
    val evalNow = System.currentTimeMillis()
    val currentSnapshot = _uiState.value
    val instantDeparture = if (vehicle != null) {
        val isExternal = currentSnapshot.focusedExternalVehicle?.vehicleId == vehicle.vehicleId &&
            currentSnapshot.lineVehicles.none { it.vehicleId == vehicle.vehicleId }
        val activePatterns = if (isExternal) {
            currentSnapshot.focusedExternalRoutePatterns
        } else {
            currentSnapshot.routePatterns
        }
        if (activePatterns.isNotEmpty()) {
            val health = GttFleetAnalyzer.assess(
                bus = vehicle,
                routePatterns = activePatterns,
                nowMillis = evalNow,
                wasAtTerminus = !isExternal && vehicle.vehicleId in currentSnapshot.terminusHeldVehicleIds,
            )
            if (health.isAtTerminus && !health.isInactiveOrSuspicious) {
                val resolvedDir = GttFleetAnalyzer.resolveDirectionId(vehicle, activePatterns) ?: vehicle.directionId
                val departingStop = GttFleetAnalyzer.findDepartingTerminusStop(vehicle, activePatterns, resolvedDir)
                departingStop?.let { stop ->
                    val fleetPool = if (isExternal) emptyList() else currentSnapshot.lineVehicles
                    val allowGenericOverdueGrace = !GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
                        bus = vehicle,
                        departingStop = stop,
                        fleetVehicles = fleetPool,
                        routePatterns = activePatterns,
                        nowMillis = evalNow,
                    )
                    repository.resolveTerminusDepartureFast(
                        bus = vehicle,
                        departingStopId = stop.stopId,
                        nowMillis = evalNow,
                        allowGenericOverdueGrace = allowGenericOverdueGrace,
                    )
                }
            } else {
                null
            }
        } else {
            null
        }
    } else {
        null
    }
    _uiState.update { state ->
        val keepExternal = vehicle != null && state.focusedExternalVehicle?.vehicleId == vehicle.vehicleId
        val keepDeparture = vehicle != null && state.selectedBusTerminusDeparture?.vehicleId == vehicle.vehicleId
        state.copy(
            selectedVehicleId = vehicle?.vehicleId,
            selectedBusTerminusDeparture = instantDeparture ?: if (keepDeparture) state.selectedBusTerminusDeparture else null,
            focusedExternalVehicle = if (keepExternal) state.focusedExternalVehicle else null,
            focusedExternalTerminus = if (keepExternal) state.focusedExternalTerminus else null,
            focusedExternalRoutePatterns = if (keepExternal) state.focusedExternalRoutePatterns else emptyList(),
            selectedStop = if (vehicle != null) null else state.selectedStop,
            stopArrivals = if (vehicle != null) emptyList() else state.stopArrivals,
            isLoadingStopArrivals = if (vehicle != null) false else state.isLoadingStopArrivals,
            cameraFlyRequest = flyReq ?: state.cameraFlyRequest,
            nowMillis = evalNow,
        )
    }
    syncSelectedBusTerminusDepartureImpl()
}

internal fun ToBusViewModel.syncSelectedBusTerminusDepartureImpl() {
    val state = _uiState.value
    val bus = state.selectedVehicle
    if (bus == null) {
        terminusDepartureJob?.cancel()
        terminusDepartureJob = null
        lastTerminusDepartureQueryKey = null
        if (state.selectedBusTerminusDeparture != null) {
            _uiState.update { it.copy(selectedBusTerminusDeparture = null) }
        }
        return
    }
    val isExternal = state.focusedExternalVehicle?.vehicleId == bus.vehicleId &&
        state.lineVehicles.none { it.vehicleId == bus.vehicleId }
    val activePatterns = if (isExternal) state.focusedExternalRoutePatterns else state.routePatterns
    if (activePatterns.isEmpty()) {
        if (state.selectedBusTerminusDeparture != null) {
            _uiState.update { it.copy(selectedBusTerminusDeparture = null) }
        }
        return
    }
    val evalNow = System.currentTimeMillis()
    val health = GttFleetAnalyzer.assess(
        bus = bus,
        routePatterns = activePatterns,
        nowMillis = evalNow,
        wasAtTerminus = !isExternal && bus.vehicleId in state.terminusHeldVehicleIds,
    )
    if (!health.isAtTerminus || health.isInactiveOrSuspicious) {
        terminusDepartureJob?.cancel()
        terminusDepartureJob = null
        lastTerminusDepartureQueryKey = null
        if (state.selectedBusTerminusDeparture != null) {
            _uiState.update { it.copy(selectedBusTerminusDeparture = null) }
        }
        return
    }
    val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, activePatterns) ?: bus.directionId
    val departingStop = GttFleetAnalyzer.findDepartingTerminusStop(bus, activePatterns, resolvedDir)
    if (departingStop == null) {
        terminusDepartureJob?.cancel()
        terminusDepartureJob = null
        lastTerminusDepartureQueryKey = null
        if (state.selectedBusTerminusDeparture != null) {
            _uiState.update { it.copy(selectedBusTerminusDeparture = null) }
        }
        return
    }
    val fleetPool = if (isExternal) emptyList() else state.lineVehicles
    val allowGenericOverdueGrace = !GttFleetAnalyzer.hasOtherBusRecentlyDepartedFromTerminus(
        bus = bus,
        departingStop = departingStop,
        fleetVehicles = fleetPool,
        routePatterns = activePatterns,
        nowMillis = evalNow,
    )
    val minuteBucket = evalNow / 60_000L
    val queryKey = "${bus.vehicleId}|${bus.lineCode}|${bus.tripId.orEmpty()}|${departingStop.stopId}|$allowGenericOverdueGrace|$minuteBucket"
    if (queryKey == lastTerminusDepartureQueryKey &&
        (terminusDepartureJob?.isActive == true || state.selectedBusTerminusDeparture?.vehicleId == bus.vehicleId)
    ) {
        return
    }
    // Check instant RAM/live cache before spawning any IO coroutine
    val fastResolved = repository.resolveTerminusDepartureFast(
        bus = bus,
        departingStopId = departingStop.stopId,
        nowMillis = evalNow,
        allowGenericOverdueGrace = allowGenericOverdueGrace,
    )
    if (fastResolved != null) {
        lastTerminusDepartureQueryKey = queryKey
        terminusDepartureJob?.cancel()
        terminusDepartureJob = null
        if (state.selectedBusTerminusDeparture != fastResolved) {
            _uiState.update { current ->
                if (current.selectedVehicleId != bus.vehicleId) current else current.copy(selectedBusTerminusDeparture = fastResolved)
            }
        }
        return
    }
    lastTerminusDepartureQueryKey = queryKey
    terminusDepartureJob?.cancel()
    terminusDepartureJob = viewModelScope.launch(Dispatchers.IO) {
        val resolved = runSuspendCatching {
            repository.resolveTerminusDeparture(
                bus = bus,
                departingStopId = departingStop.stopId,
                nowMillis = evalNow,
                allowGenericOverdueGrace = allowGenericOverdueGrace,
            )
        }.getOrNull()
        _uiState.update { current ->
            if (current.selectedVehicleId != bus.vehicleId) {
                current
            } else {
                current.copy(selectedBusTerminusDeparture = resolved)
            }
        }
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
    val updated = preferences.updateSettings { it.copy(mapStyle = style, autoMapStyle = false) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setAutoMapStyleImpl(enabled: Boolean) {
    if (_uiState.value.settings.autoMapStyle == enabled) return
    val updated = preferences.updateSettings { it.copy(autoMapStyle = enabled) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setShowVehicleLabelsImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showVehicleLabels = show) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true)
}

internal fun ToBusViewModel.setShowNearbyVehiclesImpl(show: Boolean) {
    val updated = preferences.updateSettings { it.copy(showNearbyVehicles = show) }
    _uiState.update { it.copy(settings = updated) }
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
    requestWidgetUpdatesAsync(includeMap = true, includeStops = true, immediateThemeSync = true)
}

internal fun ToBusViewModel.setRouteColorPaletteImpl(palette: RouteColorPalette) {
    if (_uiState.value.settings.routeColorPalette == palette) return
    val updated = preferences.updateSettings { it.copy(routeColorPalette = palette) }
    _uiState.update { it.copy(settings = updated) }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true, includeStops = true, includeAlerts = true, immediateThemeSync = true)
}

internal fun ToBusViewModel.setAppVisualStyleImpl(
    style: AppVisualStyle,
    showToast: Boolean = false,
) {
    val current = _uiState.value.settings
    if (current.appVisualStyle == style) return
    val updated = preferences.updateSettings {
        it.copy(appVisualStyle = style)
    }
    _uiState.update {
        it.copy(
            settings = updated,
            statusToast = if (showToast) {
                if (style == AppVisualStyle.MATERIAL_EXPRESSIVE) {
                    tr("Stile Material Expressive attivo", "Material Expressive style enabled")
                } else {
                    tr("Stile Liquid Glass attivo", "Liquid Glass style enabled")
                }
            } else {
                it.statusToast
            },
        )
    }
    regenerateWidgetPreview()
    requestWidgetUpdatesAsync(includeMap = true, includeStops = true, includeAlerts = true, immediateThemeSync = true)
}

internal fun ToBusViewModel.markOnboardingCompletedImpl() {
    val currentSettings = _uiState.value.settings
    if (currentSettings.hasCompletedOnboarding) return
    val updated = preferences.updateSettings { it.copy(hasCompletedOnboarding = true) }
    _uiState.update { it.copy(settings = updated) }
}

internal fun ToBusViewModel.completeOnboardingImpl(preferredInitialLine: String? = null) {
    preferences.setMapHintPending(true)
    val currentSettings = _uiState.value.settings
    val updated = if (!currentSettings.hasCompletedOnboarding) {
        preferences.updateSettings { it.copy(hasCompletedOnboarding = true) }
    } else {
        currentSettings
    }
    if (updated != currentSettings) {
        _uiState.update { it.copy(settings = updated) }
    }
    val favs = _uiState.value.favoriteLines
    val candidateLine = preferredInitialLine?.trim()?.uppercase()
        ?.takeIf { it.isNotEmpty() }
        ?: favs.firstOrNull { line ->
            val cleaned = line.trim().uppercase()
            cleaned.isNotEmpty() && !GttIdentifiers.isNonLiveTrackedLine(cleaned)
        }?.trim()?.uppercase()
        ?: favs.firstOrNull()?.trim()?.uppercase()
            ?.takeIf { it.isNotEmpty() }
    if (!updated.hasSelectedLine && candidateLine != null) {
        selectLine(candidateLine)
    }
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
    if (updated.hasSelectedLine && shouldStartMatoLiveStream(mode)) {
        repository.startMatoLiveStream(updated.selectedLine, owner = mqttStreamOwner) { onMatoLivePush() }
    } else {
        repository.stopMatoLiveStream(owner = mqttStreamOwner)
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
            alertsKnown = enabled && state.alertsKnown,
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
            crowdedVehicleAlerts = repository.applySimulatedVehicleCrowdingIfEnabled(
                vehicles = it.lineVehicles,
                baseCrowded = it.crowdedVehicleAlerts,
                nowEpochSeconds = it.nowMillis / 1000L,
            ),
        )
    }
}

internal fun ToBusViewModel.clearAppCachesImpl() {
    viewModelScope.launch {
        repository.clearLocalCaches()
        resetLiveRouteVerificationState()
        val currentLine = _uiState.value.settings.selectedLine.trim().uppercase()
        _uiState.update {
            it.copy(
                depotZones = emptyList(),
                statusToast = tr("Cache svuotata · percorsi ricaricati", "Cache cleared · routes reloaded"),
            )
        }
        ensureDepotsLoadedIfMissing(forceImmediate = true)
        if (currentLine.isNotEmpty()) {
            loadRouteGeometry(currentLine, forceRefresh = true)
        }
        refreshLiveData(isInitial = false)
    }
}

internal fun ToBusViewModel.exportConfigurationToUriImpl(uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
        val result = runSuspendCatching {
            val json = preferences.exportConfigBackupJson()
            val resolver = appContext.contentResolver
            val output = resolver.openOutputStream(uri, "wt")
                ?: resolver.openOutputStream(uri)
                ?: throw IOException("Unable to open output stream")
            output.use { stream ->
                stream.write(json.toByteArray(Charsets.UTF_8))
                stream.flush()
            }
        }
        result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        statusToast = tr(
                            "Configurazione esportata in JSON",
                            "Configuration exported to JSON",
                        ),
                    )
                }
            },
            onFailure = {
                _uiState.update {
                    it.copy(
                        statusToast = tr(
                            "Esportazione configurazione non riuscita",
                            "Configuration export failed",
                        ),
                    )
                }
            },
        )
    }
}

internal fun ToBusViewModel.inspectConfigurationBackupUriImpl(
    uri: Uri,
    onParsed: (ToBusConfigBackup) -> Unit,
) {
    viewModelScope.launch(Dispatchers.IO) {
        val readResult = runSuspendCatching {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: throw IOException(tr("Impossibile aprire il file selezionato.", "Unable to open the selected file."))
            input.use { stream ->
                readBoundedUtf8Text(stream, ToBusConfigBackupCodec.MAX_BACKUP_FILE_BYTES)
            }
        }
        val rawText = readResult.getOrElse { err ->
            _uiState.update {
                it.copy(
                    statusToast = err.message ?: tr(
                        "Impossibile leggere il file selezionato.",
                        "Unable to read the selected file.",
                    ),
                )
            }
            return@launch
        }
        ToBusConfigBackupCodec.parseFromJson(rawText).fold(
            onSuccess = { backup ->
                withContext(Dispatchers.Main.immediate) {
                    onParsed(backup)
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        statusToast = err.message ?: tr(
                            "File di backup non valido.",
                            "Invalid backup file.",
                        ),
                    )
                }
            },
        )
    }
}

internal fun ToBusViewModel.applyImportedConfigurationBackupImpl(
    backup: ToBusConfigBackup,
    onApplied: () -> Unit,
) {
    viewModelScope.launch {
        val previousState = _uiState.value
        val previousLine = previousState.settings.selectedLine.trim()
        val previousDataSourceMode = previousState.settings.dataSourceMode
        val previousShowAlerts = previousState.settings.showServiceAlerts
        val previousActiveRuleIds = withContext(Dispatchers.IO) {
            preferences.getActiveLiveTrackStates().keys.toSet()
        }

        val applyResult = withContext(Dispatchers.IO) {
            runSuspendCatching {
                preferences.importConfigBackup(backup)
            }
        }
        val applied = applyResult.getOrElse {
            _uiState.update {
                it.copy(
                    statusToast = tr(
                        "Ripristino configurazione non riuscito",
                        "Configuration restore failed",
                    ),
                )
            }
            return@launch
        }

        val updated = applied.settings
        val stops = applied.favoriteStops
        val lines = applied.favoriteLines
        val rules = applied.stopArrivalAlertRules
        val lineChanged = !previousLine.equals(updated.selectedLine.trim(), ignoreCase = true)
        val sourceModeChanged = previousDataSourceMode != updated.dataSourceMode

        if (updated.hasSelectedLine && shouldStartMatoLiveStream(updated.dataSourceMode)) {
            if (lineChanged) {
                repository.notifyFocusLineSwitched(updated.selectedLine)
            }
            repository.startMatoLiveStream(updated.selectedLine, owner = mqttStreamOwner) { onMatoLivePush() }
            repository.updateMatoLiveLine(updated.selectedLine)
        } else {
            repository.stopMatoLiveStream(owner = mqttStreamOwner)
        }

        val nextEpoch = if (lineChanged) ++lineSwitchEpoch else previousState.lineSelectionEpoch
        if (lineChanged) {
            stopFocusCoordinator.clearReturnOriginStop()
            hasAutoCenteredCurrentLine = false
            needsRouteRefit = true
            resetLiveRouteVerificationState()
            terminusHysteresis.clear()
            pendingViewportRouteRefit = !hasRealViewportSize
        }

        _uiState.update { state ->
            state.copy(
                settings = updated,
                lineSelectionEpoch = nextEpoch,
                lineVehicles = if (lineChanged) emptyList() else state.lineVehicles,
                routePatterns = if (lineChanged) emptyList() else state.routePatterns,
                isLoadingInitialRoute = if (lineChanged) updated.hasSelectedLine else state.isLoadingInitialRoute,
                selectedVehicleId = if (lineChanged) null else state.selectedVehicleId,
                selectedBusTerminusDeparture = if (lineChanged) null else state.selectedBusTerminusDeparture,
                terminusHeldVehicleIds = if (lineChanged) emptySet() else state.terminusHeldVehicleIds,
                focusedExternalVehicle = if (lineChanged) null else state.focusedExternalVehicle,
                focusedExternalTerminus = if (lineChanged) null else state.focusedExternalTerminus,
                focusedExternalRoutePatterns = if (lineChanged) emptyList() else state.focusedExternalRoutePatterns,
                selectedStop = if (lineChanged) null else state.selectedStop,
                stopArrivals = if (lineChanged) emptyList() else state.stopArrivals,
                isLoadingStopArrivals = if (lineChanged) false else state.isLoadingStopArrivals,
                favoriteStops = stops,
                favoriteStopIds = stops.map { it.stopId }.toSet(),
                favoriteLines = lines,
                stopArrivalAlertRules = rules,
                allAlerts = if (updated.showServiceAlerts) state.allAlerts else emptyList(),
                lineAlerts = if (updated.showServiceAlerts) state.lineAlerts else emptyList(),
                alertsKnown = updated.showServiceAlerts && state.alertsKnown,
                errorMessage = if (sourceModeChanged || lineChanged) null else state.errorMessage,
                statusToast = tr(
                    "Configurazione ripristinata",
                    "Configuration restored",
                ),
            )
        }
        syncLinePickerState()

        if (updated.showDepotsOnMap && _uiState.value.depotZones.isEmpty()) {
            ensureDepotsLoadedIfMissing(forceImmediate = true)
        }
        if (lineChanged) {
            if (updated.hasSelectedLine) {
                loadRouteGeometry(updated.selectedLine, isInitialRouteLoad = true)
            }
            refreshLiveData(isInitial = false)
        } else if (sourceModeChanged || (updated.showServiceAlerts && !previousShowAlerts)) {
            refreshLiveData(isInitial = false)
        }

        regenerateWidgetPreview(force = true)
        if (stops.isNotEmpty()) {
            refreshStopWidgetPreview()
        }

        viewModelScope.launch(Dispatchers.IO) {
            val enabledRuleIds = rules.asSequence().filter { it.enabled }.mapTo(HashSet()) { it.id }
            for (ruleId in previousActiveRuleIds) {
                if (ruleId !in enabledRuleIds) {
                    StopArrivalAlertEngine.stopRuleTracking(
                        context = appContext,
                        ruleId = ruleId,
                        markWindowCompleted = false,
                    )
                }
            }
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = updated.notifyFavoriteLineAlerts,
                hasFavoriteLines = lines.isNotEmpty(),
            )
            StopArrivalAlertScheduler.syncSchedule(appContext)
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = stops,
                favoriteLines = lines,
            )
            // A v1.1.0 backup brings back the directions it had guessed
            runSuspendCatching { alertCoordinator.correctSavedAlertDirections() }
            runSuspendCatching { alertCoordinator.correctSavedFavoriteDirections() }
        }
        requestWidgetUpdatesAsync(
            includeMap = true,
            includeStops = true,
            includeAlerts = true,
            rescheduleInterval = updated.refreshInterval,
        )
        onApplied()
    }
}

private fun readBoundedUtf8Text(input: InputStream, maxBytes: Int): String {
    val buffer = ByteArray(8 * 1024)
    val output = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            throw IOException(
                tr(
                    "Il file selezionato è troppo grande per essere un backup ToBus.",
                    "The selected file is too large to be a ToBus backup.",
                ),
            )
        }
        output.write(buffer, 0, read)
    }
    return output.toString(Charsets.UTF_8.name())
}
