package com.tobus.ui.state

import com.tobus.data.preferences.clearRecentSearchedStops
import com.tobus.data.preferences.currentRecentSearchedStops
import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.getGithubRepo
import com.tobus.data.preferences.getReadAlertFingerprints
import com.tobus.data.preferences.recordCommuterAppOpen
import com.tobus.data.preferences.recordCommuterStopView
import com.tobus.data.preferences.recordRecentSearchedStop
import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.reorderFavoriteLines
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import com.tobus.data.timetable.GtfsStaticStopSearch
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.fleet.TerminusHysteresisTracker
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.remote.NetworkReturnWatcher
import com.tobus.launcher.AppShortcutsManager
import com.tobus.map.WebMercator
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.notifications.StopArrivalAlertScheduler
import com.tobus.widget.BusMapWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A network that has just come back often fails its first requests: names are not resolved yet. */
private const val NETWORK_SETTLE_MS = 700L

class ToBusViewModel(application: Application) : AndroidViewModel(application) {

    internal val appContext = application.applicationContext
    internal val preferences = ToBusPreferences.getInstance(appContext)
    internal val repository = GttRealtimeRepository.getInstance(appContext)

    private val initialSettings = preferences.currentSettings()
    private val initialFavoriteStops = preferences.currentFavoriteStops()
    private val initialRecentSearchedStops = preferences.currentRecentSearchedStops()
    internal val _uiState = MutableStateFlow(
        ToBusUiState(
            settings = initialSettings,
            camera = initialSettings.fixedCamera,
            readAlertFingerprints = preferences.getReadAlertFingerprints().keys,
            recentSearchedStops = initialRecentSearchedStops,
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
    internal val _linePickerState = MutableStateFlow(
        LinePickerUiState(
            selectedLine = initialSettings.selectedLine,
            activeLines = emptyList(),
            favoriteLines = _uiState.value.favoriteLines,
            favoriteStops = initialFavoriteStops,
            favoriteStopIds = initialFavoriteStops.map { it.stopId }.toSet(),
            recentSearchedStops = initialRecentSearchedStops,
            stopSearchResults = emptyList(),
            stopSearchUnfilteredCount = 0,
            isLoadingStopIndex = false,
            userLocation = null,
        ),
    )
    val linePickerState: StateFlow<LinePickerUiState> = _linePickerState.asStateFlow()

    val longRunningAlerts: StateFlow<List<com.tobus.data.model.servicealerts.ServiceAlertInfo>> =
        repository.longRunningAlertsFlow.asStateFlow()

    internal val _drawnDetours = MutableStateFlow<List<com.tobus.data.model.detours.DrawnDetour>>(emptyList())
    /** Of every line, not only the one on the map: a stop card also speaks of the others. */
    val drawnDetours: StateFlow<List<com.tobus.data.model.detours.DrawnDetour>> = _drawnDetours.asStateFlow()

    // Apart from the state, or the whole map would recompose every second for a ring of a few dp
    private val _updateProgress = MutableStateFlow(0f)
    val updateProgress: StateFlow<Float> = _updateProgress.asStateFlow()

    internal var hasAutoCenteredCurrentLine = false
    internal var needsRouteRefit = true
    internal var loadedRouteDateYyyyMmDd: String? = null
    internal var verifiedLiveRouteKey: String? = null
    internal var verifiedLiveRouteDirsMask: Int = 0
    internal var lastAutoRouteHealMillis: Long = 0L
    internal var lastAutoRouteHealTripSignature: String = ""
    internal var hasRealViewportSize = false

    internal fun resetLiveRouteVerificationState() {
        loadedRouteDateYyyyMmDd = null
        verifiedLiveRouteKey = null
        verifiedLiveRouteDirsMask = 0
        lastAutoRouteHealMillis = 0L
        lastAutoRouteHealTripSignature = ""
    }
    internal var pendingViewportRouteRefit = false
    @Volatile
    internal var isLinePickerOpen = false
    @Volatile
    internal var isStudioTabActiveFlag = false
    @Volatile
    internal var isOnboardingVisibleFlag = false
    @Volatile
    internal var pendingMatoSyncOnPickerClose = false
    @Volatile
    internal var consecutivePollFailures = 0
    internal var lastViewportDp: Pair<Int, Int> = 390 to 820
    internal var routeLoadJob: Job? = null
    internal var favoriteRoutesJob: Job? = null

    /** Day and lines already prepared by [prepareFavoriteRoutes]. */
    internal var favoriteRoutesPreparedKey: String? = null
    internal var routeLoadSeq: Long = 0L
    @Volatile
    internal var lineSwitchEpoch: Long = 0L
    @Volatile
    internal var isForegroundActive: Boolean = false
    @Volatile
    internal var hasObservedLifecycleStop: Boolean = false
    internal val canRunMatoLiveStream: Boolean
        get() = isForegroundActive || !hasObservedLifecycleStop

    internal fun shouldStartMatoLiveStream(dataSourceMode: DataSourceMode): Boolean =
        canRunMatoLiveStream && GttRealtimeRepository.shouldRunMatoStream(dataSourceMode)
    internal var refreshLiveJob: Job? = null
    internal var liveRefreshSeq: Long = 0L
    @Volatile
    private var lineCatalogJob: Job? = null
    private var foregroundPollingJob: Job? = null
    private val networkReturnWatcher by lazy {
        NetworkReturnWatcher(appContext) { viewModelScope.launch { onNetworkReturned() } }
    }
    private var clockTickerJob: Job? = null
    internal var depotLoadJob: Job? = null
    @Volatile
    internal var terminusDepartureJob: Job? = null
    @Volatile
    internal var lastTerminusDepartureQueryKey: String? = null
    internal val terminusHysteresis = TerminusHysteresisTracker()
    internal var lastDepotAttemptMillis: Long = 0L
    internal var lastWidgetSyncMillis: Long = 0L
    @Volatile
    internal var lastMatoLiveAlertSyncMillis: Long = 0L
    internal var cameraFlySeq: Long = 0L
    internal var dismissedOutageStableKey: String? = null
    private var shouldReopenOutageOnForeground: Boolean = false
    internal val mqttStreamOwner = Any()
    internal val matoPushSignals = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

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
        suppressAutoPromptThisSession = !initialSettings.hasCompletedOnboarding,
    )
    internal val widgetCoordinator = WidgetPreviewCoordinator(
        appContext = appContext,
        repository = repository,
        scope = viewModelScope,
        uiState = _uiState,
    )
    internal val stopFocusCoordinator = StopFocusCoordinator(
        repository = repository,
        scope = viewModelScope,
        uiState = _uiState,
        syncLinePickerState = ::syncLinePickerState,
        nextCameraFlyId = { ++cameraFlySeq },
        resolveMissingVehicleStopNames = ::resolveMissingVehicleStopNames,
        onSelectLine = ::selectLine,
        onRecordRecentStop = ::recordRecentSearchedStop,
        onRecordStopView = { stop -> preferences.recordCommuterStopView(stop.stopId, stop.name) },
    )
    internal val alertCoordinator = AlertNotificationsCoordinator(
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
            preferences.recordCommuterAppOpen()
            val cachedLines = repository.getCachedActiveLinesFast()
            if (cachedLines.isNotEmpty()) {
                if (cachedLines.any { it.activeVehicleCount > 0 }) {
                    // Their real age, not "now": counts saved 4 minutes ago stayed up to 9 when opening offline.
                    // maxOf: the first live reading may already have arrived
                    lineCountsAtMillis = maxOf(lineCountsAtMillis, repository.cachedActiveLinesSavedAtMillis())
                }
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
            // On its own: it may scan the timetable and must not delay the line catalogue
            launch {
                runSuspendCatching { alertCoordinator.correctSavedAlertDirections() }
                runSuspendCatching { alertCoordinator.correctSavedFavoriteDirections() }
            }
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
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = preferences.currentFavoriteStops(),
                favoriteLines = preferences.currentFavoriteLines(),
            )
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
        viewModelScope.launch(Dispatchers.Default) {
            matoPushSignals.collect {
                processMatoLivePushImpl()
            }
        }
        viewModelScope.launch(Dispatchers.Default) { stopFocusCoordinator.followSelectedStopLines() }
        updateCoordinator.scheduleStartupCheck()
    }

    /** Last time the citywide feeds (GTT or BusOne) gave the vehicles per line; 0 = never. */
    @Volatile
    internal var lineCountsAtMillis: Long = 0L

    internal fun syncLinePickerState() {
        val s = _uiState.value
        val next = LinePickerUiState(
            selectedLine = s.settings.selectedLine,
            activeLines = s.allActiveLines,
            favoriteLines = s.favoriteLines,
            favoriteStops = s.favoriteStops,
            favoriteStopIds = s.favoriteStopIds,
            recentSearchedStops = s.recentSearchedStops,
            stopSearchResults = s.stopSearchResults,
            stopSearchUnfilteredCount = s.stopSearchUnfilteredCount,
            isLoadingStopIndex = s.isLoadingStopIndex,
            isLoadingLines = s.isLoadingLines,
            lineCatalogError = s.lineCatalogError,
            userLocation = s.userLocation,
            isGlobalLineCountsUpstreamEmpty = com.tobus.data.realtime.merge.GttLineCatalogBuilder.isGlobalLineCountsUpstreamEmpty(
                sourceStatuses = s.sourceStatuses,
                dataSourceMode = s.settings.dataSourceMode,
            ),
            areLineCountsUnknown = areLineCountsExpired(lineCountsAtMillis, System.currentTimeMillis()),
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
    fun setForegroundActive(active: Boolean, isConfigChange: Boolean = false) {
        if (active) {
            isForegroundActive = true
            hasObservedLifecycleStop = false
            if (shouldReopenOutageOnForeground) {
                shouldReopenOutageOnForeground = false
                if (dismissedOutageStableKey != null || _uiState.value.isGttOutageDismissed) {
                    dismissedOutageStableKey = null
                    _uiState.update { state ->
                        if (state.isGttOutageDismissed) state.copy(isGttOutageDismissed = false) else state
                    }
                }
            }
            val currentSettings = _uiState.value.settings
            val interval = currentSettings.refreshInterval
            viewModelScope.launch(Dispatchers.IO) {
                BusMapWidgetProvider.ensurePeriodicAlarmScheduled(appContext, interval)
            }
            if (currentSettings.hasSelectedLine && GttRealtimeRepository.shouldRunMatoStream(currentSettings.dataSourceMode)) {
                repository.startMatoLiveStream(currentSettings.selectedLine, owner = mqttStreamOwner) { onMatoLivePush() }
            } else {
                repository.stopMatoLiveStream(owner = mqttStreamOwner)
            }
            startForegroundJobs()
            networkReturnWatcher.start()
            locationController.resumeIfEnabled()
        } else {
            isForegroundActive = false
            hasObservedLifecycleStop = true
            if (!isConfigChange) {
                shouldReopenOutageOnForeground = true
            }
            repository.stopMatoLiveStream(owner = mqttStreamOwner)
            networkReturnWatcher.stop()
            refreshLiveJob?.cancel()
            refreshLiveJob = null
            terminusDepartureJob?.cancel()
            terminusDepartureJob = null
            foregroundPollingJob?.cancel()
            foregroundPollingJob = null
            clockTickerJob?.cancel()
            clockTickerJob = null
            stopFocusCoordinator.cancelFocusJob()
            locationController.stopLocationUpdates()
        }
    }

    fun setStudioTabActive(active: Boolean) {
        isStudioTabActiveFlag = active
        widgetCoordinator.setStudioTabActive(active)
        if (!active && !isLinePickerOpen && !isOnboardingVisibleFlag) {
            _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
        }
    }

    fun setOnboardingVisible(visible: Boolean) {
        isOnboardingVisibleFlag = visible
        if (!visible && !isLinePickerOpen && !isStudioTabActiveFlag) {
            _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
        }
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
                        onFailure = {
                            state.copy(
                                isLoadingLines = false,
                                lineCatalogError = if (state.allActiveLines.isEmpty()) {
                                    tr("Impossibile caricare la lista linee", "Unable to load line list")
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
        repository.stopMatoLiveStream(owner = mqttStreamOwner)
        networkReturnWatcher.stop()
        locationController.stopLocationUpdates()
        super.onCleared()
    }

    fun hasLocationPermission(): Boolean = locationController.hasLocationPermission()

    fun onLocationPermissionResult(granted: Boolean) = locationController.onLocationPermissionResult(granted)

    fun onUserLocationButtonClicked() = locationController.onUserLocationButtonClicked()

    /** Starts the polling again from a refresh made now, which also reconnects the MaTO stream. */
    private suspend fun onNetworkReturned() {
        delay(NETWORK_SETTLE_MS)
        if (!isForegroundActive || foregroundPollingJob?.isActive != true) return
        MatoEndpointHealth.forgetOfflinePause(System.currentTimeMillis())
        foregroundPollingJob?.cancel()
        foregroundPollingJob = null
        startForegroundJobs()
        if (_uiState.value.selectedStop != null) refreshSelectedStopArrivals(silent = true)
    }

    private fun startForegroundJobs() {
        if (foregroundPollingJob?.isActive != true) {
            foregroundPollingJob = viewModelScope.launch {
                while (isActive) {
                    refreshLiveData(isInitial = _uiState.value.lastUpdatedMillis == null)
                    val startMs = System.currentTimeMillis()
                    while (isActive) {
                        val pollIntervalMs = _uiState.value.settings.livePollInterval.millis
                        val elapsed = System.currentTimeMillis() - startMs
                        _updateProgress.value = (elapsed.toFloat() / pollIntervalMs).coerceIn(0f, 1f)
                        if (elapsed >= pollIntervalMs) break
                        delay(1000L)
                    }
                }
            }
        }
        if (clockTickerJob?.isActive != true) {
            clockTickerJob = viewModelScope.launch {
                while (isActive) {
                    val isPausedOverlay = isLinePickerOpen || isStudioTabActiveFlag || isOnboardingVisibleFlag
                    if (!isPausedOverlay) {
                        _uiState.update { it.copy(nowMillis = System.currentTimeMillis()) }
                    }
                    // Tick every 1s when inspecting a bus or stop on the active map, 5s idle, 2s paused
                    val interval = when {
                        isPausedOverlay -> 2000L
                        _uiState.value.selectedVehicleId != null || _uiState.value.selectedStop != null -> 1000L
                        else -> 5000L
                    }
                    delay(interval)
                }
            }
        }
    }

    internal fun computeInteractiveRouteCamera(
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

    fun refreshLiveData(isInitial: Boolean = false) = refreshLiveDataImpl(isInitial)

    internal fun onMatoLivePush() = onMatoLivePushImpl()

    fun selectLine(lineCode: String) = selectLineImpl(lineCode)

    internal fun resolveMissingVehicleStopNames(vehicles: List<BusVehicle>) {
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

    internal fun loadRouteGeometry(
        lineCode: String,
        activeTripIds: Set<String> = emptySet(),
        forceRefresh: Boolean = false,
        isInitialRouteLoad: Boolean = false,
    ) = loadRouteGeometryImpl(lineCode, activeTripIds, forceRefresh, isInitialRouteLoad)

    fun updateCamera(camera: CameraState) = updateCameraImpl(camera)

    fun updateViewportSize(widthDp: Int, heightDp: Int) = updateViewportSizeImpl(widthDp, heightDp)

    fun consumeCameraFlyRequest(flyId: Long) = consumeCameraFlyRequestImpl(flyId)

    fun fitLineInView() = fitLineInViewImpl()

    fun zoomBy(delta: Double) = zoomByImpl(delta)

    fun selectVehicle(vehicle: BusVehicle?) = selectVehicleImpl(vehicle)

    fun navigateBackFromInspector() = navigateBackFromInspectorImpl()

    fun focusBusForArrival(arrival: StopArrival, @Suppress("UNUSED_PARAMETER") indexInLine: Int) =
        stopFocusCoordinator.focusBusForArrival(arrival)

    fun selectStop(stop: TransitStop?) = stopFocusCoordinator.selectStop(stop)

    fun searchStops(
        query: String,
        filterMode: com.tobus.data.timetable.GtfsStaticStopSearch.StopSearchFilterMode =
            com.tobus.data.timetable.GtfsStaticStopSearch.StopSearchFilterMode.ALL,
    ) = stopFocusCoordinator.searchStops(query, filterMode)

    fun openSearchedStop(entry: StopSearchEntry) = stopFocusCoordinator.openSearchedStop(entry)

    private fun recordRecentSearchedStop(entry: StopSearchEntry) {
        val updated = preferences.recordRecentSearchedStop(entry)
        _uiState.update { it.copy(recentSearchedStops = updated) }
        syncLinePickerState()
    }

    fun clearRecentSearchedStops() {
        val updated = preferences.clearRecentSearchedStops()
        _uiState.update { it.copy(recentSearchedStops = updated) }
        syncLinePickerState()
    }

    fun refreshSelectedStopArrivals(silent: Boolean = false) =
        stopFocusCoordinator.refreshSelectedStopArrivals(silent)

    fun getStopLineDayTimetableFast(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): com.tobus.data.model.transit.StopLineDayTimetable? =
        repository.getStopLineDayTimetableFastIfInRam(stop, lineCode, dayOffset, nowMillis)

    suspend fun loadStopLineDayTimetable(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): com.tobus.data.model.transit.StopLineDayTimetable =
        repository.loadStopLineDayTimetable(stop, lineCode, dayOffset, nowMillis)

    internal fun requestWidgetUpdatesAsync(
        includeMap: Boolean = true,
        includeStops: Boolean = false,
        includeAlerts: Boolean = false,
        rescheduleInterval: RefreshInterval? = null,
        immediateThemeSync: Boolean = false,
    ) {
        widgetCoordinator.requestWidgetUpdatesAsync(
            includeMap = includeMap,
            includeStops = includeStops,
            includeAlerts = includeAlerts,
            rescheduleInterval = rescheduleInterval,
            immediateThemeSync = immediateThemeSync,
        )
    }

    fun toggleFavoriteStop(stop: TransitStop) = alertCoordinator.toggleFavoriteStop(stop)

    fun removeFavoriteStop(stopId: String) = alertCoordinator.removeFavoriteStop(stopId)

    fun toggleFavoriteLine(lineCode: String, showToast: Boolean = true, atEnd: Boolean = false) =
        alertCoordinator.toggleFavoriteLine(lineCode, showToast = showToast, atEnd = atEnd)

    fun reorderFavoriteLines(orderedLines: List<String>) = alertCoordinator.reorderFavoriteLines(orderedLines)

    fun openFavoriteStop(fav: FavoriteStop) = stopFocusCoordinator.openFavoriteStop(fav)

    fun openFavoriteStopById(stopId: String) = stopFocusCoordinator.openFavoriteStopById(stopId)

    fun setMapStyle(style: MapStyle) = setMapStyleImpl(style)

    fun setAutoMapStyle(enabled: Boolean) = setAutoMapStyleImpl(enabled)

    fun setAppVisualStyle(style: AppVisualStyle, showToast: Boolean = false) =
        setAppVisualStyleImpl(style, showToast = showToast)

    fun markOnboardingCompleted() = markOnboardingCompletedImpl()

    fun completeOnboarding(preferredInitialLine: String? = null) =
        completeOnboardingImpl(preferredInitialLine)

    fun setShowVehicleLabels(show: Boolean) = setShowVehicleLabelsImpl(show)

    fun setShowNearbyVehicles(show: Boolean) = setShowNearbyVehiclesImpl(show)

    fun setShowRouteLine(show: Boolean) = setShowRouteLineImpl(show)

    fun setShowStopsOnMap(show: Boolean) = setShowStopsOnMapImpl(show)

    fun setShowDepotsOnMap(show: Boolean) = setShowDepotsOnMapImpl(show)

    internal fun ensureDepotsLoadedIfMissing(forceImmediate: Boolean) =
        ensureDepotsLoadedIfMissingImpl(forceImmediate)

    fun setColorByDirection(enabled: Boolean) = setColorByDirectionImpl(enabled)

    fun setRouteColorPalette(palette: RouteColorPalette) = setRouteColorPaletteImpl(palette)

    fun setShowRouteInWidget(show: Boolean) = setShowRouteInWidgetImpl(show)

    fun setShowFavoriteStopsInWidget(show: Boolean) = setShowFavoriteStopsInWidgetImpl(show)

    fun setHideInactiveInWidget(hide: Boolean) = setHideInactiveInWidgetImpl(hide)

    fun setRefreshInterval(interval: RefreshInterval) = setRefreshIntervalImpl(interval)

    fun setDataSourceMode(mode: DataSourceMode) = setDataSourceModeImpl(mode)

    fun setLivePollInterval(interval: LivePollInterval) = setLivePollIntervalImpl(interval)

    fun setKeepScreenOn(enabled: Boolean) = setKeepScreenOnImpl(enabled)

    fun setShowServiceAlerts(enabled: Boolean) = setShowServiceAlertsImpl(enabled)

    fun setNotifyFavoriteLineAlerts(enabled: Boolean) =
        alertCoordinator.setNotifyFavoriteLineAlerts(enabled)

    fun onNotificationPermissionDenied() = alertCoordinator.onNotificationPermissionDenied()

    fun toggleNotifyAlertCategory(category: ServiceAlertCategory) =
        alertCoordinator.toggleNotifyAlertCategory(category)

    fun toggleAllNotifyAlertCategories(selectAll: Boolean) =
        alertCoordinator.toggleAllNotifyAlertCategories(selectAll)

    fun refreshServiceAlerts() = alertCoordinator.refreshServiceAlerts()

    fun markVisibleAlertsAsSeen() = alertCoordinator.markVisibleAlertsAsSeen()

    fun setHideInactiveOnMap(hide: Boolean) = setHideInactiveOnMapImpl(hide)

    fun dismissGttOutageBanner() = dismissGttOutageBannerImpl()

    fun syncOutageStateFromRepository(resetDismissal: Boolean = true) =
        syncOutageStateFromRepositoryImpl(resetDismissal)

    fun clearAppCaches() = clearAppCachesImpl()

    fun exportConfigurationToUri(uri: Uri) = exportConfigurationToUriImpl(uri)

    fun inspectConfigurationBackupUri(uri: Uri, onParsed: (ToBusConfigBackup) -> Unit) =
        inspectConfigurationBackupUriImpl(uri, onParsed)

    /** [onApplied] runs on the main thread once the backup is saved, and only if it was. */
    fun applyImportedConfigurationBackup(backup: ToBusConfigBackup, onApplied: () -> Unit = {}) =
        applyImportedConfigurationBackupImpl(backup, onApplied)

    fun setPreviewSize(size: WidgetPreviewSize) = widgetCoordinator.setPreviewSize(size)

    fun clearToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun triggerHomeWidgetSync() = widgetCoordinator.triggerHomeWidgetSync()

    fun refreshStopWidgetPreview() = widgetCoordinator.refreshStopWidgetPreview()

    fun regenerateWidgetPreview(force: Boolean = false) = widgetCoordinator.regenerateWidgetPreview(force)

    fun checkForUpdatesManually() = updateCoordinator.checkForUpdatesManually()

    fun openUpdateDialog() = updateCoordinator.openUpdateDialog()

    fun startInAppUpdateDownload() = updateCoordinator.startInAppUpdateDownload()

    fun cancelUpdateDownload() = updateCoordinator.cancelUpdateDownload()

    fun onInstallPermissionReturned() = updateCoordinator.onInstallPermissionReturned()

    fun retriggerReadyApkInstall() = updateCoordinator.retriggerReadyApkInstall()

    fun reportUpdateInstallLaunchError(message: String) = updateCoordinator.reportInstallLaunchError(message)

    fun dismissUpdateDialog() = updateCoordinator.dismissUpdateDialog()

    fun ignoreCurrentUpdateVersion() = updateCoordinator.ignoreCurrentUpdateVersion()

    fun saveGithubRepoSlug(slug: String) = updateCoordinator.saveGithubRepoSlug(slug)

    suspend fun loadRoutePatternsForAlertEditor(lineCode: String): List<RoutePattern> =
        alertCoordinator.loadRoutePatternsForAlertEditor(lineCode)

    suspend fun loadLineStopsByDirection(lineCode: String): Map<Int, List<TransitStop>> =
        repository.getLineStopsByDirection(lineCode)

    suspend fun looksWithoutLivePositions(lineCode: String): Boolean =
        repository.looksWithoutLivePositions(lineCode)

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
        explicitStartEpochMillis: Long? = null,
    ) = alertCoordinator.createQuickOneShotAlert(
        stop = stop,
        lineCode = lineCode,
        headsign = headsign,
        startNow = startNow,
        startMinuteOfDay = startMinuteOfDay,
        leadMinutes = leadMinutes,
        explicitStartEpochMillis = explicitStartEpochMillis,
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
