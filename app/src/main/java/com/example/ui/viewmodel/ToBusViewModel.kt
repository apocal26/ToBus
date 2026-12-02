package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BusVehicle
import com.example.data.model.CameraState
import com.example.data.model.DataSourceMode
import com.example.data.model.FavoriteStop
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LivePollInterval
import com.example.data.model.MapStyle
import com.example.data.model.RefreshInterval
import com.example.data.model.RouteColorPalette
import com.example.data.model.RoutePattern
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.ServiceAlertInfo
import com.example.data.model.StopArrival
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.StopSearchEntry
import com.example.data.model.TransitStop
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetFramingRadius
import com.example.data.model.tr
import com.example.data.network.DiagCategory
import com.example.data.network.DiagSeverity
import com.example.data.network.GtfsRtProtobufParser
import com.example.data.network.GttRealtimeRepository
import com.example.data.network.ToBusDiagnosticsLog
import com.example.data.preferences.ToBusPreferences
import com.example.map.WebMercator
import com.example.notifications.FavoriteAlertNotifier
import com.example.notifications.FavoriteAlertsScheduler
import com.example.notifications.StopArrivalAlertEngine
import com.example.notifications.StopArrivalAlertScheduler
import com.example.widget.BusMapWidgetProvider
import com.example.widget.FavoriteAlertsWidgetProvider
import com.example.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ToBusViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = ToBusPreferences.getInstance(appContext)
    private val repository = GttRealtimeRepository.getInstance(appContext)

    private val initialSettings = preferences.currentSettings()
    private val initialFavoriteStops = preferences.currentFavoriteStops()
    private val _uiState = MutableStateFlow(
        ToBusUiState(
            settings = initialSettings,
            camera = initialSettings.fixedCamera,
            favoriteStops = initialFavoriteStops,
            favoriteStopIds = initialFavoriteStops.map { it.stopId }.toSet(),
            favoriteLines = preferences.currentFavoriteLines(),
            isLoadingInitialRoute = initialSettings.hasSelectedLine,
            githubRepoSlug = preferences.getGithubRepo(),
        ),
    )
    val uiState: StateFlow<ToBusUiState> = _uiState.asStateFlow()

    // Dedicated slice for LinePickerSheet so background map/clock/telemetry updates never trigger
    // sheet recompositions during list flings on low-end devices.
    private val _linePickerState = MutableStateFlow(
        LinePickerUiState(
            selectedLine = initialSettings.selectedLine,
            activeLines = emptyList(),
            favoriteLines = _uiState.value.favoriteLines,
            stopSearchResults = emptyList(),
            isLoadingStopIndex = false,
            userLocation = null,
        ),
    )
    val linePickerState: StateFlow<LinePickerUiState> = _linePickerState.asStateFlow()

    // Isolated 1Hz poll countdown flow so RefreshProgressGlassButton animates independently
    // without forcing full-screen recompositions on MapScreen / LinePickerSheet every second.
    private val _pollProgress = MutableStateFlow(0f)
    val pollProgress: StateFlow<Float> = _pollProgress.asStateFlow()

    private var hasAutoCenteredCurrentLine = false
    private var needsRouteRefit = true
    private var hasVerifiedLiveRouteForLine: String? = null
    private var hasRealViewportSize = false
    private var pendingViewportRouteRefit = false
    @Volatile
    private var isLinePickerOpen = false
    @Volatile
    private var pendingMatoSyncOnPickerClose = false
    private var consecutivePollFailures = 0
    private var lastViewportDp: Pair<Int, Int> = 390 to 820
    private var routeLoadJob: Job? = null
    private var routeLoadSeq: Long = 0L
    private var lineSwitchEpoch: Long = 0L
    private var refreshLiveJob: Job? = null
    private var liveRefreshSeq: Long = 0L
    private var lineCatalogJob: Job? = null
    private var foregroundPollingJob: Job? = null
    private var clockTickerJob: Job? = null
    private var depotLoadJob: Job? = null
    private var lastDepotAttemptMillis: Long = 0L
    private var lastWidgetSyncMillis: Long = 0L
    private var lastMatoLiveAlertSyncMillis: Long = 0L
    private var cameraFlySeq: Long = 0L
    private var dismissedOutageStableKey: String? = null

    private val locationController = MapLocationController(
        appContext = appContext,
        uiState = _uiState,
        syncLinePickerState = ::syncLinePickerState,
        nextCameraFlyId = { ++cameraFlySeq },
    )
    private val updateCoordinator = AppUpdateCoordinator(
        appContext = appContext,
        preferences = preferences,
        scope = viewModelScope,
        uiState = _uiState,
    )
    private val widgetCoordinator = WidgetPreviewCoordinator(
        appContext = appContext,
        repository = repository,
        scope = viewModelScope,
        uiState = _uiState,
    )
    private val stopFocusCoordinator = StopFocusCoordinator(
        repository = repository,
        scope = viewModelScope,
        uiState = _uiState,
        syncLinePickerState = ::syncLinePickerState,
        nextCameraFlyId = { ++cameraFlySeq },
        resolveMissingVehicleStopNames = ::resolveMissingVehicleStopNames,
        onSelectLine = ::selectLine,
    )
    private val alertCoordinator = AlertNotificationsCoordinator(
        appContext = appContext,
        preferences = preferences,
        repository = repository,
        scope = viewModelScope,
        uiState = _uiState,
        widgetCoordinator = widgetCoordinator,
        syncLinePickerState = ::syncLinePickerState,
        openFavoriteStop = stopFocusCoordinator::openFavoriteStop,
    )

    init {
        if (initialSettings.hasSelectedLine) {
            loadRouteGeometry(initialSettings.selectedLine, isInitialRouteLoad = true)
        }
        // Hydrate verified OSM GTT depot compound polygons (instant from 30-day disk cache, or Overpass fetch).
        ensureDepotsLoadedIfMissing(forceImmediate = true)
        // Hydrate active line list immediately from tiny disk cache or static GTFS routes.txt (~1.5 KB)
        // for instant Line Picker before the first live HTTP poll completes.
        viewModelScope.launch(Dispatchers.IO) {
            val cachedLines = repository.getCachedActiveLinesFast()
            if (cachedLines.isNotEmpty()) {
                _uiState.update { state ->
                    if (state.allActiveLines.size <= 1) state.copy(allActiveLines = cachedLines) else state
                }
                syncLinePickerState()
            } else if (!initialSettings.hasSelectedLine) {
                ensureLineCatalogLoaded()
            }
        }
        // Stagger static GTFS zip & stop index warmup after the initial 2.5s cold-start burst
        // so MapLibre, route polyline, and the first live feed get 100% of CPU & I/O headroom.
        viewModelScope.launch(Dispatchers.IO) {
            delay(2_500L)
            repository.prefetchStaticGtfsInBackground()
            val staticCatalog = runSuspendCatching { repository.getKnownStaticLineCatalog() }.getOrDefault(emptyList())
            if (staticCatalog.isNotEmpty()) {
                _uiState.update { state ->
                    val merged = GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(
                        liveSummaries = state.allActiveLines,
                        staticCatalog = staticCatalog,
                    )
                    if (merged != state.allActiveLines) {
                        state.copy(allActiveLines = merged)
                    } else {
                        state
                    }
                }
                syncLinePickerState()
            }
            runSuspendCatching { repository.getStopSearchIndex() }
            if (_uiState.value.allActiveLines.size <= 1) {
                ensureLineCatalogLoaded()
            }
        }
        // Keep background favorite-line alerts JobScheduler synced with persisted opt-in state.
        viewModelScope.launch(Dispatchers.IO) {
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = initialSettings.notifyFavoriteLineAlerts,
                hasFavoriteLines = preferences.currentFavoriteLines().isNotEmpty(),
            )
            StopArrivalAlertScheduler.syncSchedule(appContext)
        }
        viewModelScope.launch {
            preferences.stopArrivalAlertRules.collect { rules ->
                _uiState.update { it.copy(stopArrivalAlertRules = rules) }
            }
        }
        viewModelScope.launch {
            preferences.activeLiveAlertRuleIds.collect { activeIds ->
                _uiState.update { it.copy(activeLiveAlertRuleIds = activeIds) }
            }
        }
        updateCoordinator.scheduleStartupCheck()
    }

    private fun syncLinePickerState() {
        val s = _uiState.value
        val next = LinePickerUiState(
            selectedLine = s.settings.selectedLine,
            activeLines = s.allActiveLines,
            favoriteLines = s.favoriteLines,
            stopSearchResults = s.stopSearchResults,
            isLoadingStopIndex = s.isLoadingStopIndex,
            isLoadingLines = s.isLoadingLines,
            lineCatalogError = s.lineCatalogError,
            userLocation = s.userLocation,
        )
        if (_linePickerState.value != next) {
            _linePickerState.value = next
        }
    }

    /**
     * Energy-efficient lifecycle controller:
     * Starts polling, freshness clock & optional GPS ONLY while app is visible (ON_START),
     * and cancels them immediately in background (ON_STOP) so battery drain is ~0%.
     */
    fun setForegroundActive(active: Boolean) {
        if (active) {
            val currentSettings = _uiState.value.settings
            val interval = currentSettings.refreshInterval
            viewModelScope.launch(Dispatchers.IO) {
                BusMapWidgetProvider.schedulePeriodicUpdates(appContext, interval)
            }
            if (currentSettings.hasSelectedLine && GttRealtimeRepository.shouldRunMatoStream(currentSettings.dataSourceMode)) {
                repository.startMatoLiveStream(currentSettings.selectedLine) { onMatoLivePush() }
            } else {
                repository.stopMatoLiveStream()
            }
            startForegroundJobs()
            locationController.resumeIfEnabled()
        } else {
            repository.stopMatoLiveStream()
            foregroundPollingJob?.cancel()
            foregroundPollingJob = null
            clockTickerJob?.cancel()
            clockTickerJob = null
            stopFocusCoordinator.cancelFocusJob()
            locationController.stopLocationUpdates()
        }
    }

    fun setStudioTabActive(active: Boolean) {
        widgetCoordinator.setStudioTabActive(active)
    }

    fun setLinePickerOpen(open: Boolean) {
        if (isLinePickerOpen == open) return
        isLinePickerOpen = open
        if (open) {
            if (_uiState.value.allActiveLines.size <= 1) {
                ensureLineCatalogLoaded()
            }
        } else {
            if (pendingMatoSyncOnPickerClose) {
                pendingMatoSyncOnPickerClose = false
                onMatoLivePush()
            } else {
                _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
            }
        }
    }

    fun ensureLineCatalogLoaded(force: Boolean = false) {
        if (!force && _uiState.value.allActiveLines.size > 1) {
            if (_uiState.value.isLoadingLines || _uiState.value.lineCatalogError != null) {
                _uiState.update { it.copy(isLoadingLines = false, lineCatalogError = null) }
                syncLinePickerState()
            }
            return
        }
        if (lineCatalogJob?.isActive == true && !force) return
        lineCatalogJob?.cancel()
        _uiState.update { it.copy(isLoadingLines = true, lineCatalogError = null) }
        syncLinePickerState()

        lineCatalogJob = viewModelScope.launch {
            try {
                val result = repository.fetchCitywideLineCatalog()
                _uiState.update { state ->
                    result.fold(
                        onSuccess = { lines ->
                            val merged = GttRealtimeRepository.mergeLineSummariesWithCatalog(
                                liveSummaries = state.allActiveLines,
                                catalogSummaries = lines,
                            )
                            state.copy(
                                allActiveLines = merged,
                                isLoadingLines = false,
                                lineCatalogError = if (merged.isEmpty()) {
                                    tr("Nessuna linea GTT disponibile al momento", "No GTT lines available right now")
                                } else {
                                    null
                                },
                            )
                        },
                        onFailure = { err ->
                            state.copy(
                                isLoadingLines = false,
                                lineCatalogError = if (state.allActiveLines.isEmpty()) {
                                    err.message ?: tr("Impossibile caricare la lista linee", "Unable to load line list")
                                } else {
                                    null
                                },
                            )
                        },
                    )
                }
            } finally {
                if (_uiState.value.isLoadingLines) {
                    _uiState.update { it.copy(isLoadingLines = false) }
                }
                syncLinePickerState()
            }
        }
    }

    override fun onCleared() {
        repository.stopMatoLiveStream()
        locationController.stopLocationUpdates()
        super.onCleared()
    }

    fun hasLocationPermission(): Boolean = locationController.hasLocationPermission()

    fun onLocationPermissionResult(granted: Boolean) = locationController.onLocationPermissionResult(granted)

    fun onUserLocationButtonClicked() = locationController.onUserLocationButtonClicked()

    private fun startForegroundJobs() {
        if (foregroundPollingJob?.isActive != true) {
            foregroundPollingJob = viewModelScope.launch {
                while (isActive) {
                    refreshLiveData(isInitial = _uiState.value.lastUpdatedMillis == null)
                    val startMs = System.currentTimeMillis()
                    while (isActive) {
                        val pollIntervalMs = _uiState.value.settings.livePollInterval.millis
                        val elapsed = System.currentTimeMillis() - startMs
                        if (!isLinePickerOpen) {
                            val progress = (elapsed.toFloat() / pollIntervalMs.toFloat()).coerceIn(0f, 1f)
                            _pollProgress.value = progress
                        }
                        if (elapsed >= pollIntervalMs) break
                        delay(1000L)
                    }
                }
            }
        }
        if (clockTickerJob?.isActive != true) {
            clockTickerJob = viewModelScope.launch {
                while (isActive) {
                    if (!isLinePickerOpen) {
                        _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
                    }
                    // Tick every 1s when inspecting a bus or stop so ages/countdowns update live, else every 5s
                    val interval = if (isLinePickerOpen) {
                        1000L
                    } else if (_uiState.value.selectedVehicleId != null || _uiState.value.selectedStop != null) {
                        1000L
                    } else {
                        5000L
                    }
                    delay(interval)
                }
            }
        }
    }

    private fun computeInteractiveRouteCamera(
        vehicles: List<BusVehicle>,
        patterns: List<RoutePattern>,
    ): CameraState = WebMercator.computeAutoFitCamera(
        vehicles = vehicles,
        patterns = patterns,
        viewportWidthPx = lastViewportDp.first,
        viewportHeightPx = lastViewportDp.second,
        paddingFraction = 0.09,
        maxZoom = 15.0,
        topPaddingFraction = 0.19,
        bottomPaddingFraction = 0.15,
        includeNearbyVehicles = false,
    )

    fun refreshLiveData(isInitial: Boolean = false) {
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
                        val nextCamera = if (!hasAutoCenteredCurrentLine && (filtered.isNotEmpty() || currentPatterns.isNotEmpty())) {
                            if (currentPatterns.isNotEmpty()) {
                                hasAutoCenteredCurrentLine = true
                            }
                            pendingViewportRouteRefit = !hasRealViewportSize
                            val fitted = computeInteractiveRouteCamera(filtered, currentPatterns)
                            pollFlyReq = CameraFlyRequest(target = fitted, id = ++cameraFlySeq, instant = false)
                            fitted
                        } else {
                            _uiState.value.camera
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

    private fun onMatoLivePush() {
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
        val epochAtStart = lineSwitchEpoch
        val modeAtStart = currentSettingsBefore.dataSourceMode
        viewModelScope.launch(Dispatchers.Default) {
            if (lineSwitchEpoch != epochAtStart) return@launch
            val currentSettings = _uiState.value.settings
            if (!GttRealtimeRepository.shouldRunMatoStream(currentSettings.dataSourceMode)) return@launch
            val snapshot = repository.getLiveMatoOverlaySnapshot(currentSettings.dataSourceMode) ?: return@launch
            if (lineSwitchEpoch != epochAtStart) return@launch
            val line = currentSettings.selectedLine.trim().uppercase()
            if (line.isEmpty()) return@launch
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
        }
    }

    fun selectLine(lineCode: String) {
        val raw = lineCode.trim().uppercase().ifBlank { return }
        val cleaned = GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        val updated = preferences.updateSettings { it.copy(selectedLine = cleaned) }
        stopFocusCoordinator.clearReturnOriginStop()
        repository.notifyFocusLineSwitched(cleaned)
        if (GttRealtimeRepository.shouldRunMatoStream(updated.dataSourceMode)) {
            repository.startMatoLiveStream(cleaned) { onMatoLivePush() }
            repository.updateMatoLiveLine(cleaned)
        } else {
            repository.stopMatoLiveStream()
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

    private fun resolveMissingVehicleStopNames(vehicles: List<BusVehicle>) {
        val state = _uiState.value
        val candidateIds = vehicles
            .flatMap { listOfNotNull(it.stopId?.trim(), it.nextStopId?.trim()) }
            .filter { it.isNotEmpty() && state.stopNameForId(it) == null }
            .toSet()
        if (candidateIds.isEmpty()) return

        viewModelScope.launch {
            val resolved = repository.resolveStopNames(candidateIds)
            if (resolved.isNotEmpty()) {
                _uiState.update { current ->
                    current.copy(stopNames = current.stopNames + resolved)
                }
            }
        }
    }

    private fun loadRouteGeometry(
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

    fun updateCamera(camera: CameraState) {
        _uiState.update { it.copy(camera = camera) }
    }

    fun updateViewportSize(widthDp: Int, heightDp: Int) {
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

    fun consumeCameraFlyRequest(flyId: Long) {
        _uiState.update { state ->
            if (state.cameraFlyRequest?.id == flyId) {
                state.copy(cameraFlyRequest = null)
            } else {
                state
            }
        }
    }

    fun fitLineInView() {
        val state = _uiState.value
        val next = computeInteractiveRouteCamera(state.lineVehicles, state.routePatterns)
        val fly = CameraFlyRequest(target = next, id = ++cameraFlySeq, instant = false)
        _uiState.update { it.copy(camera = next, cameraFlyRequest = fly) }
    }

    fun zoomBy(delta: Double) {
        _uiState.update { state ->
            val nextZoom = (state.camera.zoom + delta).coerceIn(CameraState.MIN_ZOOM, CameraState.MAX_ZOOM)
            state.copy(camera = state.camera.copy(zoom = nextZoom))
        }
    }

    fun selectVehicle(vehicle: BusVehicle?) {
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

    fun navigateBackFromInspector() {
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

    fun focusBusForArrival(arrival: StopArrival, @Suppress("UNUSED_PARAMETER") indexInLine: Int) =
        stopFocusCoordinator.focusBusForArrival(arrival)

    fun selectStop(stop: TransitStop?) = stopFocusCoordinator.selectStop(stop)

    fun searchStops(query: String) = stopFocusCoordinator.searchStops(query)

    fun openSearchedStop(entry: StopSearchEntry) = stopFocusCoordinator.openSearchedStop(entry)

    fun refreshSelectedStopArrivals(silent: Boolean = false) =
        stopFocusCoordinator.refreshSelectedStopArrivals(silent)

    private fun requestWidgetUpdatesAsync(
        includeMap: Boolean = true,
        includeStops: Boolean = false,
        includeAlerts: Boolean = false,
        rescheduleInterval: RefreshInterval? = null,
    ) {
        widgetCoordinator.requestWidgetUpdatesAsync(
            includeMap = includeMap,
            includeStops = includeStops,
            includeAlerts = includeAlerts,
            rescheduleInterval = rescheduleInterval,
        )
    }

    fun toggleFavoriteStop(stop: TransitStop) = alertCoordinator.toggleFavoriteStop(stop)

    fun removeFavoriteStop(stopId: String) = alertCoordinator.removeFavoriteStop(stopId)

    fun toggleFavoriteLine(lineCode: String) = alertCoordinator.toggleFavoriteLine(lineCode)

    fun openFavoriteStop(fav: FavoriteStop) = stopFocusCoordinator.openFavoriteStop(fav)

    fun openFavoriteStopById(stopId: String) = stopFocusCoordinator.openFavoriteStopById(stopId)

    fun setMapStyle(style: MapStyle) {
        val updated = preferences.updateSettings { it.copy(mapStyle = style) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setCameraMode(mode: WidgetCameraMode) {
        val updated = preferences.updateSettings { it.copy(cameraMode = mode) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setWidgetFramingRadius(radius: WidgetFramingRadius) {
        if (_uiState.value.settings.widgetFramingRadius == radius) return
        val updated = preferences.updateSettings { it.copy(widgetFramingRadius = radius) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setWidgetDirectionFilter(filter: WidgetDirectionFilter) {
        if (_uiState.value.settings.widgetDirectionFilter == filter) return
        val updated = preferences.updateSettings { it.copy(widgetDirectionFilter = filter) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setWidgetAnchorStopId(stopId: String?) {
        val normalized = stopId?.trim()?.takeIf { it.isNotEmpty() }
        if (_uiState.value.settings.widgetAnchorStopId == normalized) return
        val updated = preferences.updateSettings { it.copy(widgetAnchorStopId = normalized) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun saveCurrentMapAsWidgetArea() {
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

    fun setShowVehicleLabels(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showVehicleLabels = show) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setShowRouteLine(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showRouteLine = show) }
        _uiState.update { it.copy(settings = updated) }
    }

    fun setShowStopsOnMap(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showStopsOnMap = show) }
        _uiState.update { it.copy(settings = updated) }
    }

    fun setShowDepotsOnMap(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showDepotsOnMap = show) }
        _uiState.update { it.copy(settings = updated) }
        if (show && _uiState.value.depotZones.isEmpty()) {
            ensureDepotsLoadedIfMissing(forceImmediate = true)
        }
    }

    private fun ensureDepotsLoadedIfMissing(forceImmediate: Boolean) {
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

    fun setColorByDirection(enabled: Boolean) {
        val updated = preferences.updateSettings { it.copy(colorByDirection = enabled) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
    }

    fun setRouteColorPalette(palette: RouteColorPalette) {
        if (_uiState.value.settings.routeColorPalette == palette) return
        val updated = preferences.updateSettings { it.copy(routeColorPalette = palette) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true, includeStops = true, includeAlerts = true)
    }

    fun setShowRouteInWidget(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showRouteInWidget = show) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setShowFavoriteStopsInWidget(show: Boolean) {
        val updated = preferences.updateSettings { it.copy(showFavoriteStopsInWidget = show) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setHideInactiveInWidget(hide: Boolean) {
        val updated = preferences.updateSettings { it.copy(hideInactiveInWidget = hide) }
        _uiState.update { it.copy(settings = updated) }
        regenerateWidgetPreview()
        requestWidgetUpdatesAsync(includeMap = true)
    }

    fun setRefreshInterval(interval: RefreshInterval) {
        val updated = preferences.updateSettings { it.copy(refreshInterval = interval) }
        _uiState.update { it.copy(settings = updated) }
        requestWidgetUpdatesAsync(includeMap = true, rescheduleInterval = interval)
    }

    fun setDataSourceMode(mode: DataSourceMode) {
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

    fun setLivePollInterval(interval: LivePollInterval) {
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

    fun setKeepScreenOn(enabled: Boolean) {
        val updated = preferences.updateSettings { it.copy(keepScreenOn = enabled) }
        _uiState.update { it.copy(settings = updated) }
    }

    fun setShowServiceAlerts(enabled: Boolean) {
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

    fun setNotifyFavoriteLineAlerts(enabled: Boolean) =
        alertCoordinator.setNotifyFavoriteLineAlerts(enabled)

    fun onNotificationPermissionDenied() = alertCoordinator.onNotificationPermissionDenied()

    fun toggleNotifyAlertCategory(category: ServiceAlertCategory) =
        alertCoordinator.toggleNotifyAlertCategory(category)

    fun toggleAllNotifyAlertCategories(selectAll: Boolean) =
        alertCoordinator.toggleAllNotifyAlertCategories(selectAll)

    fun refreshServiceAlerts() = alertCoordinator.refreshServiceAlerts()

    fun markVisibleAlertsAsSeen() = alertCoordinator.markVisibleAlertsAsSeen()

    fun setHideInactiveOnMap(hide: Boolean) {
        val updated = preferences.updateSettings { it.copy(hideInactiveOnMap = hide) }
        _uiState.update { it.copy(settings = updated) }
    }

    fun dismissGttOutageBanner() {
        val current = _uiState.value.gttDataOutage ?: return
        dismissedOutageStableKey = current.stableKey
        _uiState.update { it.copy(isGttOutageDismissed = true) }
    }

    fun syncOutageStateFromRepository(resetDismissal: Boolean = true) {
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

    fun clearAppCaches() {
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

    fun setPreviewSize(size: WidgetPreviewSize) = widgetCoordinator.setPreviewSize(size)

    fun clearToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun triggerHomeWidgetSync() = widgetCoordinator.triggerHomeWidgetSync()

    fun refreshStopWidgetPreview() = widgetCoordinator.refreshStopWidgetPreview()

    fun regenerateWidgetPreview(force: Boolean = false) = widgetCoordinator.regenerateWidgetPreview(force)

    fun checkForUpdatesManually() = updateCoordinator.checkForUpdatesManually()

    fun startInAppUpdateDownload() = updateCoordinator.startInAppUpdateDownload()

    fun cancelUpdateDownload() = updateCoordinator.cancelUpdateDownload()

    fun onInstallPermissionReturned() = updateCoordinator.onInstallPermissionReturned()

    fun retriggerReadyApkInstall() = updateCoordinator.retriggerReadyApkInstall()

    fun dismissUpdateDialog() = updateCoordinator.dismissUpdateDialog()

    fun ignoreCurrentUpdateVersion() = updateCoordinator.ignoreCurrentUpdateVersion()

    fun saveGithubRepoSlug(slug: String) = updateCoordinator.saveGithubRepoSlug(slug)

    suspend fun loadRoutePatternsForAlertEditor(lineCode: String): List<RoutePattern> =
        alertCoordinator.loadRoutePatternsForAlertEditor(lineCode)

    fun saveStopArrivalAlertRule(rule: StopArrivalAlertRule) =
        alertCoordinator.saveStopArrivalAlertRule(rule)

    fun toggleStopArrivalAlertRule(ruleId: String, enabled: Boolean) =
        alertCoordinator.toggleStopArrivalAlertRule(ruleId, enabled)

    fun deleteStopArrivalAlertRule(ruleId: String) =
        alertCoordinator.deleteStopArrivalAlertRule(ruleId)

    fun stopLiveAlertTracking(ruleId: String) =
        alertCoordinator.stopLiveAlertTracking(ruleId)

    fun createQuickOneShotAlert(
        stop: TransitStop,
        lineCode: String,
        headsign: String?,
        startNow: Boolean,
        startMinuteOfDay: Int?,
        leadMinutes: Int,
    ) = alertCoordinator.createQuickOneShotAlert(
        stop = stop,
        lineCode = lineCode,
        headsign = headsign,
        startNow = startNow,
        startMinuteOfDay = startMinuteOfDay,
        leadMinutes = leadMinutes,
    )

    fun cancelQuickOneShotAlert(ruleId: String) =
        alertCoordinator.cancelQuickOneShotAlert(ruleId)

    fun openStopArrivalAlertTarget(
        lineCode: String,
        stopId: String,
        stopCode: String,
        stopName: String,
        lat: Double,
        lon: Double,
        directionId: Int,
    ) = alertCoordinator.openStopArrivalAlertTarget(
        lineCode = lineCode,
        stopId = stopId,
        stopCode = stopCode,
        stopName = stopName,
        lat = lat,
        lon = lon,
        directionId = directionId,
    )
}
