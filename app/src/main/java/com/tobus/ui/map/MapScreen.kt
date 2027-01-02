package com.tobus.ui.map

import com.tobus.data.preferences.isMapHintPending
import com.tobus.data.preferences.isVehicleSourcesShown
import com.tobus.data.preferences.setMapHintPending
import com.tobus.core.haversineMeters
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.core.ServiceArea
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.remote.SourceSwitch
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassBackdropSource
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.map.maplibre.InteractiveTurinMap
import com.tobus.ui.map.maplibre.rememberDetoursOnMap
import com.tobus.ui.servicealerts.GttAlertsDialog
import com.tobus.ui.settings.CreditsAndLicensesDialog
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.LightMapScrimBottom
import com.tobus.ui.theme.LightMapScrimTop
import com.tobus.ui.theme.ScrimBottomEnd
import com.tobus.ui.theme.ScrimTopStart
import com.tobus.ui.theme.ToBusThemeTokens

/** What the location button does, wherever it is: asks for the permission the first time, then turns the location on and off. */
@Composable
internal fun rememberUserLocationTap(onClick: () -> Unit, onPermissionResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latestOnClick by rememberUpdatedState(onClick)
    val latestOnPermissionResult by rememberUpdatedState(onPermissionResult)
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        latestOnPermissionResult(granted)
    }

    return remember(context, locationPermissionLauncher) {
        {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (hasFine || hasCoarse) {
                latestOnClick()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun MapScreen(
    uiState: ToBusUiState,
    isForegroundActive: Boolean,
    isWideScreen: Boolean = false,
    maxViewportHeight: Dp = 760.dp,
    showStartupOverlay: Boolean = false,
    isMapReady: Boolean = true,
    bottomNavClearance: Dp,
    isDockPickerOpen: Boolean = false,
    fleetSnapshot: MapFleetSnapshot? = null,
    onCameraChange: (CameraState) -> Unit,
    onViewportSizeChange: (Int, Int) -> Unit,
    onCameraFlyConsumed: (Long) -> Unit = {},
    onMapReadyChanged: (Boolean) -> Unit = {},
    onOpenLinePicker: () -> Unit,
    onOpenStopSearch: () -> Unit = {},
    onRefresh: () -> Unit,
    onUserLocationClick: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onLocationPermissionResult: (Boolean) -> Unit,
    onSelectVehicle: (BusVehicle?) -> Unit,
    onSelectStop: (TransitStop?) -> Unit,
    onNavigateBackFromInspector: (() -> Unit)? = null,
    onRefreshStopArrivals: () -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onFocusArrivalBus: (StopArrival, Int) -> Unit,
    onSelectLine: (String) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit = {},
    onDismissGttOutage: () -> Unit = {},
    openAlertsRequestSeq: Long = 0L,
    onAlertsDialogOpened: () -> Unit = {},
    onRefreshAlerts: () -> Unit = {},
    longRunningAlerts: List<com.tobus.data.model.servicealerts.ServiceAlertInfo> = emptyList(),
    onOpenUpdateDialog: () -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    onBusFollowStateChange: (Boolean) -> Unit = {},
    onOpenQuickAlert: (QuickOneShotAlertRequest) -> Unit = {},
    onOpenLineTimetable: (StopLineTimetableRequest) -> Unit = {},
    activeTimetableRequest: StopLineTimetableRequest? = null,
    onDismissTimetable: () -> Unit = {},
    getFastCachedTimetable: (StopLineTimetableRequest, Int) -> StopLineDayTimetable? = { _, _ -> null },
    loadDayTimetable: suspend (StopLineTimetableRequest, Int) -> StopLineDayTimetable = { req, dayOffset ->
        StopLineDayTimetable(
            stopId = req.stop.stopId,
            lineCode = req.lineCode,
            dayOffset = dayOffset,
            dateYyyymmdd = 0,
            dayOfWeekCalendar = 1,
            dayOfMonth = 1,
            monthZeroBased = 0,
            departures = emptyList(),
            primaryHeadsign = req.headsign,
            sourceAvailable = false,
            isCalendarExpired = false,
        )
    },
    topToastSlot: (@Composable () -> Unit)? = null,
    bottomToastSlot: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var showAlertsDialog by rememberSaveable { mutableStateOf(false) }
    var showCreditsDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openAlertsRequestSeq) {
        if (openAlertsRequestSeq > 0L) {
            showAlertsDialog = true
        }
    }

    LaunchedEffect(showAlertsDialog, uiState.allAlerts, uiState.lineAlerts) {
        if (showAlertsDialog) {
            onAlertsDialogOpened()
        }
    }

    val latestSelectedVehicleId by rememberUpdatedState(uiState.selectedVehicleId)
    val latestSelectedStopId by rememberUpdatedState(uiState.selectedStop?.stopId)
    val latestOnSelectVehicle by rememberUpdatedState(onSelectVehicle)
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)
    val latestOnOpenFavoriteStop by rememberUpdatedState(onOpenFavoriteStop)
    val latestOnFocusArrivalBus by rememberUpdatedState(onFocusArrivalBus)

    val handleSelectVehicle: (BusVehicle?) -> Unit = remember(view) {
        { vehicle ->
            if (vehicle != null && vehicle.vehicleId != latestSelectedVehicleId) {
                performLightHaptic(view, LightHapticKind.SELECT_BUS)
            }
            latestOnSelectVehicle(vehicle)
        }
    }
    val handleSelectStop: (TransitStop?) -> Unit = remember(view) {
        { stop ->
            if (stop != null && !stop.stopId.equals(latestSelectedStopId, ignoreCase = true)) {
                performLightHaptic(view, LightHapticKind.SWITCH_STOP)
            }
            latestOnSelectStop(stop)
        }
    }
    val handleOpenFavoriteStop: (FavoriteStop) -> Unit = remember(view) {
        { fav ->
            if (!fav.stopId.equals(latestSelectedStopId, ignoreCase = true)) {
                performLightHaptic(view, LightHapticKind.SWITCH_STOP)
            }
            latestOnOpenFavoriteStop(fav)
        }
    }
    val handleFocusArrivalBus: (StopArrival, Int) -> Unit = remember(view) {
        { arrival, indexInLine ->
            val hasLiveTarget = arrival.isRealtime &&
                (!arrival.vehicleId.isNullOrBlank() || !arrival.tripId.isNullOrBlank())
            if (hasLiveTarget) {
                performLightHaptic(view, LightHapticKind.SELECT_BUS)
            }
            latestOnFocusArrivalBus(arrival, indexInLine)
        }
    }

    BackHandler(
        enabled = isForegroundActive && (
            uiState.selectedVehicle != null ||
                uiState.selectedStop != null ||
                (isWideScreen && activeTimetableRequest != null)
            ),
    ) {
        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
        if (isWideScreen && activeTimetableRequest != null) {
            onDismissTimetable()
        } else if (onNavigateBackFromInspector != null) {
            onNavigateBackFromInspector()
        } else {
            if (uiState.selectedVehicle != null) onSelectVehicle(null)
            if (uiState.selectedStop != null) onSelectStop(null)
        }
    }

    val handleUserLocationTap = rememberUserLocationTap(onUserLocationClick, onLocationPermissionResult)

    val resolvedSnapshot = fleetSnapshot ?: rememberMapFleetSnapshot(uiState)
    val spatialByVehicleId = resolvedSnapshot.spatialByVehicleId
    val healthByVehicleId = resolvedSnapshot.healthByVehicleId
    val resolvedDirectionById = resolvedSnapshot.resolvedDirectionById
    val activeReliableCount = resolvedSnapshot.summary.activeReliableCount
    val depotCount = resolvedSnapshot.summary.depotCount
    val offRouteCount = resolvedSnapshot.summary.offRouteCount
    val staleOrStuckCount = resolvedSnapshot.summary.staleOrStuckCount
    var focusedDirectionFilter by rememberSaveable(uiState.settings.selectedLine, uiState.settings.showRouteLine) {
        mutableStateOf<Int?>(null)
    }
    var isFollowingSelectedBus by remember { mutableStateOf(false) }
    val directionTermini = remember(uiState.routePatterns) {
        uiState.routePatterns
            .groupBy { it.directionId }
            .mapValues { (_, patterns) ->
                val raw = patterns.firstNotNullOfOrNull { pat ->
                    pat.terminusName()?.takeIf { it.isNotBlank() && !it.startsWith("Linea ") }
                } ?: patterns.firstOrNull()?.terminusName().orEmpty()
                shortTurinPlaceName(raw)
            }
            .filterValues { it.isNotBlank() }
    }
    val visibleMapVehicles = remember(
        uiState.lineVehicles,
        healthByVehicleId,
        uiState.settings.hideInactiveOnMap,
        uiState.selectedVehicleId,
    ) {
        if (!uiState.settings.hideInactiveOnMap) {
            uiState.lineVehicles
        } else {
            uiState.lineVehicles.filter { bus ->
                bus.vehicleId == uiState.selectedVehicleId ||
                    healthByVehicleId[bus.vehicleId]?.let { !it.isInDepot && !it.showBlockedWarningOnMap } != false
            }
        }
    }
    val lastRecordedHideState = remember {
        mutableStateOf<Triple<String, Boolean, List<Pair<String, String>>>?>(null)
    }
    LaunchedEffect(
        uiState.settings.selectedLine,
        uiState.settings.hideInactiveOnMap,
        uiState.lineVehicles,
        healthByVehicleId,
    ) {
        val line = uiState.settings.selectedLine.trim()
        if (line.isNotEmpty()) {
            val hiddenEntries = uiState.lineVehicles.mapNotNull { bus ->
                val h = healthByVehicleId[bus.vehicleId] ?: return@mapNotNull null
                when {
                    h.isInDepot -> bus.vehicleId to "depot:${h.depotName?.removePrefix("Deposito ")?.trim() ?: "?"}"
                    h.showBlockedWarningOnMap -> bus.vehicleId to "blockedWarn(stat=${h.stationarySeconds ?: -1}s,age=${h.gpsAgeSeconds ?: -1}s)"
                    else -> null
                }
            }
            val nextSnapshot = Triple(line, uiState.settings.hideInactiveOnMap, hiddenEntries)
            if (lastRecordedHideState.value != nextSnapshot) {
                lastRecordedHideState.value = nextSnapshot
                com.tobus.data.realtime.GttRealtimeRepository.getInstance(context).recordMapUiHideState(
                    lineCode = line,
                    hideInactiveOnMap = uiState.settings.hideInactiveOnMap,
                    hiddenEntries = hiddenEntries,
                )
            }
        }
    }
    val distanceByVehicleId = remember(visibleMapVehicles, uiState.userLocation) {
        // From another city every vehicle is "795 km" away: a row of numbers of no use (video of 31/12/2026)
        val loc = uiState.userLocation?.takeIf { ServiceArea.contains(it.lat, it.lon) } ?: return@remember emptyMap()
        visibleMapVehicles.associate { bus ->
            bus.vehicleId to kotlin.math.round(
                haversineMeters(
                    loc.lat,
                    loc.lon,
                    bus.latitude,
                    bus.longitude,
                ),
            ).toInt().coerceAtLeast(0)
        }
    }
    val sortedVehicles = remember(
        visibleMapVehicles,
        healthByVehicleId,
        resolvedDirectionById,
        distanceByVehicleId,
        focusedDirectionFilter,
        uiState.selectedVehicleId,
    ) {
        visibleMapVehicles
            .filter { bus ->
                focusedDirectionFilter == null ||
                    bus.vehicleId == uiState.selectedVehicleId ||
                    (resolvedDirectionById[bus.vehicleId] ?: bus.directionId) == focusedDirectionFilter
            }
            .sortedWith(
                compareBy<BusVehicle> { healthByVehicleId[it.vehicleId]?.isInDepot == true }
                    .thenBy { healthByVehicleId[it.vehicleId]?.isOffRoute == true }
                    .thenBy { healthByVehicleId[it.vehicleId]?.showBlockedWarningOnMap == true }
                    .thenBy { distanceByVehicleId[it.vehicleId] ?: Int.MAX_VALUE }
                    .thenBy { it.vehicleId },
            )
    }

    val showsVehicleChips = showsVehicleChips(
        settings = uiState.settings,
        hasDistances = distanceByVehicleId.isNotEmpty(),
        isTouchExplorationOn = rememberIsTouchExplorationOn(),
    )

    val effectiveMapStyle = uiState.settings.resolvedMapStyle(isSystemInDarkTheme())
    val crowdedVehicleIds = remember(
        visibleMapVehicles,
        uiState.focusedExternalVehicle,
        uiState.crowdedVehicleAlerts,
        uiState.nowMillis / 15_000L,
    ) {
        var out: HashSet<String>? = null
        for (bus in visibleMapVehicles) {
            if (uiState.isVehicleCrowded(bus)) {
                (out ?: HashSet<String>(4).also { out = it }).add(bus.vehicleId)
            }
        }
        uiState.focusedExternalVehicle?.let { ext ->
            if (uiState.isVehicleCrowded(ext)) {
                (out ?: HashSet<String>(4).also { out = it }).add(ext.vehicleId)
            }
        }
        out ?: emptySet()
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Full-bleed interactive Torino slippy map (clean street tiles, smooth bus motion & optional GPS dot)
        Box(Modifier.fillMaxSize().glassBackdropSource(isPage = false)) {
        InteractiveTurinMap(
            camera = uiState.camera,
            mapStyle = effectiveMapStyle,
            vehicles = visibleMapVehicles,
            focusedExternalVehicle = uiState.focusedExternalVehicle,
            focusedExternalRoutePatterns = uiState.focusedExternalRoutePatterns,
            userLocation = uiState.userLocation,
            cameraFlyRequest = uiState.cameraFlyRequest,
            routePatterns = uiState.routePatterns,
            selectedLine = uiState.settings.selectedLine,
            depotZones = uiState.depotZones,
            selectedVehicleId = uiState.selectedVehicleId,
            selectedStop = uiState.selectedStop,
            selectedStopId = uiState.selectedStop?.stopId,
            favoriteStopIds = uiState.favoriteStopIds,
            nowMillis = uiState.nowMillis,
            isForegroundActive = isForegroundActive,
            showStartupOverlay = showStartupOverlay,
            showVehicleLabels = uiState.settings.showVehicleLabels,
            crowdedVehicleIds = crowdedVehicleIds,
            showRouteLine = uiState.settings.showRouteLine,
            showStopsOnMap = uiState.settings.showStopsOnMap,
            showDepotsOnMap = uiState.settings.showDepotsOnMap,
            colorByDirection = uiState.settings.colorByDirection,
            routeColorPalette = uiState.settings.routeColorPalette,
            focusedDirectionFilter = focusedDirectionFilter,
            shiftCameraForBottomSheet = !isWideScreen,
            precomputedHealthById = healthByVehicleId,
            precomputedDirectionById = resolvedDirectionById,
            onCameraChange = onCameraChange,
            onViewportSizeChange = onViewportSizeChange,
            onCameraFlyConsumed = onCameraFlyConsumed,
            onMapReadyChanged = onMapReadyChanged,
            onBusFollowStateChange = { following ->
                isFollowingSelectedBus = following
                onBusFollowStateChange(following)
            },
            onVehicleTap = handleSelectVehicle,
            onStopTap = handleSelectStop,
        )
        }

        val isLightBasemap = !effectiveMapStyle.isDark
        val isExpressive = ToBusThemeTokens.isExpressive
        val isExpressiveDarkSurface = ToBusThemeTokens.isDarkSurface
        val isExpressiveLightUi = isExpressive && !isExpressiveDarkSurface
        val mapSurfaceColor = MaterialTheme.colorScheme.surface

        // 2. Calibrated Top & Bottom Scrims (gentle map edge contrast for Expressive HUD pills, Glass untouched)
        val topScrimBrush = remember(isLightBasemap, isExpressive, isExpressiveLightUi, mapSurfaceColor) {
            when {
                isExpressiveLightUi && isLightBasemap -> Brush.verticalGradient(
                    0.0f to mapSurfaceColor.copy(alpha = 0.82f),
                    0.46f to mapSurfaceColor.copy(alpha = 0.36f),
                    1.0f to Color.Transparent,
                )
                isExpressive && isLightBasemap -> Brush.verticalGradient(
                    0.0f to LightMapScrimTop.copy(alpha = 0.16f),
                    0.58f to LightMapScrimTop.copy(alpha = 0.06f),
                    1.0f to Color.Transparent,
                )
                isExpressive -> Brush.verticalGradient(
                    0.0f to Color(0xBA000000),
                    0.56f to Color(0x52000000),
                    1.0f to Color.Transparent,
                )
                else -> Brush.verticalGradient(
                    listOf(
                        if (isLightBasemap) LightMapScrimTop else ScrimTopStart,
                        Color.Transparent,
                    ),
                )
            }
        }
        val bottomScrimBrush = remember(isLightBasemap, isExpressive) {
            if (isExpressive) {
                if (isLightBasemap) {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.55f to Color(0x160F172A),
                        1.0f to LightMapScrimBottom,
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.45f to Color(0x64000000),
                        1.0f to Color(0xCC000000),
                    )
                }
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color.Transparent,
                        if (isLightBasemap) LightMapScrimBottom else ScrimBottomEnd,
                    ),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(
                    when {
                        isExpressive && isWideScreen -> 120.dp
                        isExpressive -> 112.dp
                        isWideScreen -> 104.dp
                        else -> 96.dp
                    },
                )
                .align(Alignment.TopCenter)
                .background(topScrimBrush),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isWideScreen) 104.dp else 150.dp + bottomNavClearance)
                .align(Alignment.BottomCenter)
                .background(bottomScrimBrush),
        )


        // Read again whenever the map comes back to the front: after the introduction, and after the debug menu
        val preferences = remember(context) { ToBusPreferences.getInstance(context) }
        var isMapHintPending by remember(isForegroundActive) { mutableStateOf(preferences.isMapHintPending()) }
        // Only over a map that is ready and has data: for a moment at the start the loading screen is not there yet, and the hint
        // came, went away with it and came back
        val canShowMapHint = isForegroundActive && !showStartupOverlay && isMapReady &&
            uiState.lastUpdatedMillis != null && uiState.settings.hasSelectedLine && uiState.selectedVehicle == null &&
            uiState.selectedStop == null
        var isMapHintDue by remember { mutableStateOf(false) }
        LaunchedEffect(canShowMapHint) {
            isMapHintDue = false
            if (canShowMapHint) {
                kotlinx.coroutines.delay(MAP_HINT_DELAY_MS)
                isMapHintDue = true
            }
        }
        val showSourceCount = remember(isForegroundActive) { preferences.isVehicleSourcesShown() }
        val hasOpenCard = uiState.selectedVehicle != null || uiState.selectedStop != null
        LaunchedEffect(hasOpenCard) {
            if (hasOpenCard && isMapHintPending) {
                preferences.setMapHintPending(false)
                isMapHintPending = false
            }
        }

        // With the keyboard up the pop-up of the dock reaches over these buttons, and their edges stuck out from behind it
        val topBarAlpha by animateFloatAsState(
            targetValue = if (isDockPickerOpen) 0f else 1f,
            animationSpec = if (LocalToBusReducedMotion.current) snap() else tween(if (isDockPickerOpen) 130 else 220),
            label = "top_bar_under_picker",
        )
        Box(modifier = Modifier.graphicsLayer { alpha = topBarAlpha }) {
            MapScreenTopBar(
                uiState = uiState,
                isForegroundActive = isForegroundActive,
                isLightBasemap = isLightBasemap,
                isWideScreen = isWideScreen,
                isInspectingCard = hasOpenCard,
                activeReliableCount = activeReliableCount,
                depotCount = depotCount,
                offRouteCount = offRouteCount,
                staleOrStuckCount = staleOrStuckCount,
                directionTermini = directionTermini,
                focusedDirectionFilter = focusedDirectionFilter,
                onCycleDirectionFilter = {
                    focusedDirectionFilter = when (focusedDirectionFilter) {
                        null -> 0
                        0 -> 1
                        else -> null
                    }
                },
                onOpenLinePicker = onOpenLinePicker,
                onOpenStopSearch = onOpenStopSearch,
                showMapHint = isMapHintPending && canShowMapHint && isMapHintDue,
                onDismissMapHint = {
                    preferences.setMapHintPending(false)
                    isMapHintPending = false
                },
                showSourceCount = showSourceCount,
                onSelectLine = onSelectLine,
                onOpenAlertsDialog = { showAlertsDialog = true },
                onUserLocationTap = handleUserLocationTap,
                onOpenSettings = onOpenSettings,
                onOpenFavoriteStop = handleOpenFavoriteStop,
                onOpenUpdateDialog = onOpenUpdateDialog,
                onDismissUpdateBanner = onDismissUpdateBanner,
                topToastSlot = topToastSlot,
            )
        }

        val visibleOutage: GttDataOutageReport? = uiState.gttDataOutage?.takeUnless { uiState.isGttOutageDismissed }


        val selBus = uiState.selectedVehicle
        val selStop = uiState.selectedStop
        val wideInspectorTarget: MapInspectorTarget = if (!isWideScreen || !isForegroundActive) {
            MapInspectorTarget.None
        } else {
            when {
                selBus != null -> {
                    val isExternal = uiState.focusedExternalVehicle?.vehicleId == selBus.vehicleId &&
                        uiState.lineVehicles.none { it.vehicleId == selBus.vehicleId }
                    val activePatterns = if (isExternal) uiState.focusedExternalRoutePatterns else uiState.routePatterns
                    val resolvedDirectionId = if (isExternal) {
                        GttFleetAnalyzer.resolveDirectionId(selBus, activePatterns) ?: selBus.directionId
                    } else {
                        resolvedDirectionById[selBus.vehicleId]
                            ?: GttFleetAnalyzer.resolveDirectionId(selBus, activePatterns)
                    }
                    val currentStop = remember(selBus, activePatterns, resolvedDirectionId) {
                        GttFleetAnalyzer.findCurrentStop(selBus, activePatterns, resolvedDirectionId)
                    }
                    val rawHealth = if (isExternal) {
                        GttFleetAnalyzer.assess(selBus, activePatterns, uiState.nowMillis)
                    } else {
                        val spatial = spatialByVehicleId[selBus.vehicleId]
                        if (spatial != null) {
                            GttFleetAnalyzer.assessWithSpatial(
                                bus = selBus,
                                spatial = spatial,
                                nowMillis = uiState.nowMillis,
                                wasAtTerminus = selBus.vehicleId in uiState.terminusHeldVehicleIds,
                            )
                        } else {
                            GttFleetAnalyzer.assess(selBus, activePatterns, uiState.nowMillis)
                        }
                    }
                    val health = rawHealth.seenOnDetours(selBus, rememberDetoursOnMap(selBus.lineCode, activePatterns))
                    val terminusName = if (isExternal) {
                        uiState.focusedExternalTerminus
                            ?: activePatterns.firstOrNull { it.directionId == resolvedDirectionId }?.terminusName()
                    } else {
                        uiState.terminusForDirection(resolvedDirectionId)
                    }
                    val hideCrowding = health.isInDepot || health.isOffRoute
                    MapInspectorTarget.Bus(
                        vehicle = selBus,
                        isExternal = isExternal,
                        resolvedDirectionId = resolvedDirectionId,
                        health = health,
                        terminusName = terminusName,
                        currentStopName = currentStop?.name,
                        terminusDeparture = uiState.selectedBusTerminusDeparture
                            ?.takeIf { it.vehicleId == selBus.vehicleId },
                        crowdingAlert = if (hideCrowding) {
                            null
                        } else {
                            uiState.crowdingAlertFor(selBus)
                        },
                        isCrowded = !hideCrowding && uiState.isVehicleCrowded(selBus),
                    )
                }

                selStop != null &&
                    activeTimetableRequest != null &&
                    activeTimetableRequest.stop.stopId.equals(selStop.stopId, ignoreCase = true) -> {
                    MapInspectorTarget.StopTimetable(
                        stop = selStop,
                        request = activeTimetableRequest,
                    )
                }

                selStop != null -> {
                    val matchedPattern = remember(selStop.stopId, selStop.stopCode, uiState.routePatterns) {
                        uiState.routePatterns.firstOrNull { pat ->
                            pat.stops.any {
                                it.stopId.equals(selStop.stopId, ignoreCase = true) ||
                                    it.stopCode.equals(selStop.stopCode, ignoreCase = true)
                            }
                        }
                    }
                    val stopTerminusName = if (matchedPattern != null) {
                        uiState.terminusForDirection(matchedPattern.directionId)
                    } else {
                        uiState.stopArrivals.firstOrNull {
                            it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", ignoreCase = true)
                        }?.headsign
                    }
                    MapInspectorTarget.Stop(
                        stop = selStop,
                        terminusName = stopTerminusName,
                        arrivals = uiState.stopArrivals,
                        isLoading = uiState.isLoadingStopArrivals,
                        isFavorite = uiState.isFavoriteStop(selStop.stopId),
                        isOnTrackedLine = matchedPattern != null,
                    )
                }

                else -> MapInspectorTarget.None
            }
        }

        val isInspectingCard = uiState.selectedVehicle != null || uiState.selectedStop != null

        if (isWideScreen) {
            // Tablet / Foldable Layout:
            // - Inspector, stop arrivals & inline timetable bloom seamlessly inside the single bottom-end panel
            // - Active bus pills float neatly above the system gesture bar along the bottom edge
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(end = 16.dp, bottom = 92.dp)
                    .widthIn(max = 444.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                MapOutageBanner(
                    visibleOutage = visibleOutage,
                    isWideScreen = isWideScreen,
                    isLightBasemap = isLightBasemap,
                    onDismissGttOutage = onDismissGttOutage,
                    isRetrying = uiState.isRefreshing || uiState.isLoadingFeed,
                    onRefresh = onRefresh,
                    modifier = Modifier.widthIn(max = 408.dp).fillMaxWidth(),
                )
                MapErrorBanner(
                    errorMessage = uiState.mapErrorMessage,
                    isRetrying = uiState.isRefreshing || uiState.isLoadingFeed,
                    lastUpdatedMillis = uiState.lastUpdatedMillis,
                    hasVisibleOutage = visibleOutage != null,
                    isWideScreen = isWideScreen,
                    isLightBasemap = isLightBasemap,
                    onRefresh = onRefresh,
                    modifier = Modifier.widthIn(max = 408.dp).fillMaxWidth(),
                )
                WideInspectorCardSlot(
                    wideInspectorTarget = wideInspectorTarget,
                    uiState = uiState,
                    longRunningAlerts = longRunningAlerts,
                    isLightBasemap = isLightBasemap,
                    maxViewportHeight = maxViewportHeight,
                    isFollowingSelectedBus = isFollowingSelectedBus,
                    onSelectLine = onSelectLine,
                    onSelectVehicle = handleSelectVehicle,
                    onSelectStop = handleSelectStop,
                    onToggleFavoriteStop = onToggleFavoriteStop,
                    onRefreshStopArrivals = onRefreshStopArrivals,
                    onFocusArrivalBus = handleFocusArrivalBus,
                    onOpenQuickAlert = onOpenQuickAlert,
                    onOpenLineTimetable = onOpenLineTimetable,
                    onDismissTimetable = onDismissTimetable,
                    getFastCachedTimetable = getFastCachedTimetable,
                    loadDayTimetable = loadDayTimetable,
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(bottom = 30.dp),
            ) {
                ActiveBusChipsBar(
                    sortedVehicles = sortedVehicles,
                    showsChips = showsVehicleChips,
                    uiState = uiState,
                    healthByVehicleId = healthByVehicleId,
                    resolvedDirectionById = resolvedDirectionById,
                    distanceByVehicleId = distanceByVehicleId,
                    directionTermini = directionTermini,
                    focusedDirectionFilter = focusedDirectionFilter,
                    onClearDirectionFilter = { focusedDirectionFilter = null },
                    isWideScreen = isWideScreen,
                    isLightBasemap = isLightBasemap,
                    onSelectVehicle = { handleSelectVehicle(it) },
                    onSelectDataSourceMode = onSelectDataSourceMode,
                )
            }

            val isReducedMotionWide = LocalToBusReducedMotion.current
            AnimatedVisibility(
                visible = isForegroundActive && !showStartupOverlay,
                enter = if (isReducedMotionWide) EnterTransition.None else fadeIn(tween(180)),
                exit = if (isReducedMotionWide) ExitTransition.None else fadeOut(tween(110)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(start = 8.dp, bottom = 7.dp),
            ) {
                MapAttributionBadge(
                    mapStyle = effectiveMapStyle,
                    onClick = { showCreditsDialog = true },
                )
            }
        } else {
            // Smartphone Compact Layout:
            // - Inspector cards morph directly out of FloatingGlassBottomBar (in MainActivity / CompactDynamicIslandDockAndInspector).
            // - Active bus chips float above the dock bar and tuck cleanly down out of the way as the Dynamic Island expands.
            // The dock grows with the text, and so do the chips above it: what stands on them moves up by as much
            val compactFontScale = LocalDensity.current.fontScale
            val dockGrowth = computeCompactDockHeight(compactFontScale) - CompactDockHeight
            val chipGrowth = 16.dp * (compactFontScale - 1f).coerceAtLeast(0f)
            val hasCompactChipsOrStatus = if (sortedVehicles.isNotEmpty()) {
                showsVehicleChips
            } else {
                emptyMapNeedsNote(uiState, focusedDirectionFilter)
            }
            // What stands above the chips comes down onto the dock when they are not there
            val aboveChipsPadding by animateDpAsState(
                targetValue = if (hasCompactChipsOrStatus) 126.dp + chipGrowth else 74.dp,
                animationSpec = if (LocalToBusReducedMotion.current) snap() else tween(180),
                label = "above_chips_padding",
            )
            val isReducedMotionCompact = LocalToBusReducedMotion.current
            AnimatedVisibility(
                visible = !isInspectingCard && !isDockPickerOpen,
                enter = if (isReducedMotionCompact) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(180, delayMillis = 210)) +
                        slideInVertically(tween(200, delayMillis = 210, easing = FastOutSlowInEasing)) { it / 3 }
                },
                exit = if (isReducedMotionCompact) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(100)) +
                        slideOutVertically(tween(130, easing = FastOutSlowInEasing)) { it / 3 }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(bottom = 66.dp + dockGrowth),
            ) {
                ActiveBusChipsBar(
                    sortedVehicles = sortedVehicles,
                    showsChips = showsVehicleChips,
                    uiState = uiState,
                    healthByVehicleId = healthByVehicleId,
                    resolvedDirectionById = resolvedDirectionById,
                    distanceByVehicleId = distanceByVehicleId,
                    directionTermini = directionTermini,
                    focusedDirectionFilter = focusedDirectionFilter,
                    onClearDirectionFilter = { focusedDirectionFilter = null },
                    isWideScreen = isWideScreen,
                    isLightBasemap = isLightBasemap,
                    onSelectVehicle = { handleSelectVehicle(it) },
                    onSelectDataSourceMode = onSelectDataSourceMode,
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(bottom = aboveChipsPadding + dockGrowth),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (bottomToastSlot != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (!isInspectingCard && (visibleOutage != null || uiState.mapErrorMessage != null)) 8.dp else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        bottomToastSlot()
                    }
                }
                AnimatedVisibility(
                    visible = !isInspectingCard && !isDockPickerOpen,
                    enter = if (isReducedMotionCompact) EnterTransition.None else fadeIn(tween(180, delayMillis = 90)),
                    exit = if (isReducedMotionCompact) ExitTransition.None else fadeOut(tween(110)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val compactCardModifier = Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MapOutageBanner(
                            visibleOutage = visibleOutage,
                            isWideScreen = isWideScreen,
                            isLightBasemap = isLightBasemap,
                            onDismissGttOutage = onDismissGttOutage,
                            isRetrying = uiState.isRefreshing || uiState.isLoadingFeed,
                            onRefresh = onRefresh,
                            modifier = compactCardModifier,
                        )
                        MapErrorBanner(
                            errorMessage = uiState.mapErrorMessage,
                            isRetrying = uiState.isRefreshing || uiState.isLoadingFeed,
                            lastUpdatedMillis = uiState.lastUpdatedMillis,
                            hasVisibleOutage = visibleOutage != null,
                            isWideScreen = isWideScreen,
                            isLightBasemap = isLightBasemap,
                            onRefresh = onRefresh,
                            modifier = compactCardModifier,
                        )
                    }
                }
            }

            // Tuck map attribution directly above the bus chips (or above the dock if no chips) so it
            // stays 100% legible and tappable without wasting a 24 dp dead band between dock and chips.
            val attributionBottomPadding = if (hasCompactChipsOrStatus) {
                (bottomNavClearance + 38.dp).coerceAtLeast(108.dp) + dockGrowth + chipGrowth
            } else {
                (bottomNavClearance - 4.dp).coerceAtLeast(64.dp) + dockGrowth
            }
            AnimatedVisibility(
                visible = !isInspectingCard && !isDockPickerOpen && isForegroundActive && !showStartupOverlay,
                enter = if (isReducedMotionCompact) EnterTransition.None else fadeIn(tween(180, delayMillis = 105)),
                exit = if (isReducedMotionCompact) ExitTransition.None else fadeOut(tween(100)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(
                        start = 12.dp,
                        bottom = attributionBottomPadding,
                    ),
            ) {
                MapAttributionBadge(
                    mapStyle = effectiveMapStyle,
                    onClick = { showCreditsDialog = true },
                )
            }
        }

        val isReducedMotionOverlay = LocalToBusReducedMotion.current
        AnimatedVisibility(
            visible = showStartupOverlay,
            enter = if (isReducedMotionOverlay) {
                EnterTransition.None
            } else {
                fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.97f, animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
            },
            exit = if (isReducedMotionOverlay) {
                ExitTransition.None
            } else {
                fadeOut(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 1.02f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            StartupGlassLoadingOverlay(
                selectedLine = uiState.settings.selectedLine,
                isRouteReady = uiState.routePatterns.isNotEmpty() || !uiState.isLoadingInitialRoute,
                isFeedReady = uiState.lastUpdatedMillis != null || !uiState.isLoadingFeed,
                isMapReady = isMapReady,
            )
        }
    }

    if (showAlertsDialog && uiState.settings.showServiceAlerts) {
        val appNotice by SourceSwitch.notice.collectAsStateWithLifecycle()
        GttAlertsDialog(
            selectedLine = uiState.settings.selectedLine,
            favoriteLines = uiState.favoriteLines,
            lineAlerts = uiState.lineAlerts,
            allAlerts = uiState.allAlerts,
            alertsKnown = uiState.alertsKnown,
            appNotice = appNotice?.takeIf { it.isCurrent(uiState.nowMillis) },
            longRunningAlerts = longRunningAlerts,
            isRefreshing = uiState.isRefreshingAlerts,
            onRefresh = onRefreshAlerts,
            onDismiss = { showAlertsDialog = false },
        )
    }

    if (showCreditsDialog) {
        CreditsAndLicensesDialog(
            githubRepoSlug = uiState.githubRepoSlug,
            onDismiss = { showCreditsDialog = false },
        )
    }
}

/** Lets the map arrive before anything is said about it. */
private const val MAP_HINT_DELAY_MS = 600L
