package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.BusVehicle
import com.example.data.model.CameraState
import com.example.data.model.DataSourceMode
import com.example.data.model.FavoriteStop
import com.example.data.model.GttDataOutageReport
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.GttOutageKind
import com.example.data.model.StopArrival
import com.example.data.model.TransitStop
import com.example.data.model.highestAlertCategory
import com.example.data.model.isTurinTramLine
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.ui.components.InteractiveTurinMap
import com.example.ui.glass.DynamicIslandMorphContainer
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.HeroEntranceText
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.LiquidGlassOverlaySurface
import com.example.ui.glass.MapOverlayGlassPill
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.glass.glassTactileSpring
import com.example.ui.glass.liquidGlassRimBrush
import com.example.ui.glass.performLightHaptic
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentRed
import com.example.ui.theme.LightMapScrimBottom
import com.example.ui.theme.LightMapScrimTop
import com.example.ui.theme.OverlayPillFill
import com.example.ui.theme.OverlayPillLightMapFill
import com.example.ui.theme.ScrimBottomEnd
import com.example.ui.theme.ScrimTopStart
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextHero
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.flow.StateFlow

@Composable
fun MapScreen(
    uiState: ToBusUiState,
    pollProgressFlow: StateFlow<Float>,
    isForegroundActive: Boolean,
    isWideScreen: Boolean = false,
    maxViewportHeight: Dp = 760.dp,
    showStartupOverlay: Boolean = false,
    isMapReady: Boolean = true,
    bottomNavClearance: Dp,
    onCameraChange: (CameraState) -> Unit,
    onViewportSizeChange: (Int, Int) -> Unit,
    onCameraFlyConsumed: (Long) -> Unit = {},
    onMapReadyChanged: (Boolean) -> Unit = {},
    onOpenLinePicker: () -> Unit,
    onRefresh: () -> Unit,
    onUserLocationClick: () -> Unit,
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
    onBusFollowStateChange: (Boolean) -> Unit = {},
    onOpenQuickAlert: (QuickOneShotAlertRequest) -> Unit = {},
    topToastSlot: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = LocalView.current
    var showAlertsDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openAlertsRequestSeq) {
        if (openAlertsRequestSeq > 0L) {
            showAlertsDialog = true
        }
    }

    LaunchedEffect(showAlertsDialog) {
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
    val latestOnUserLocationClick by rememberUpdatedState(onUserLocationClick)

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

    BackHandler(enabled = uiState.selectedVehicle != null || uiState.selectedStop != null) {
        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
        if (onNavigateBackFromInspector != null) {
            onNavigateBackFromInspector()
        } else {
            if (uiState.selectedVehicle != null) onSelectVehicle(null)
            if (uiState.selectedStop != null) onSelectStop(null)
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        onLocationPermissionResult(granted)
    }

    val handleUserLocationTap = remember(context, locationPermissionLauncher) {
        {
            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            if (hasFine || hasCoarse) {
                latestOnUserLocationClick()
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

    val spatialByVehicleId = remember(uiState.lineVehicles, uiState.routePatterns, uiState.depotZones) {
        uiState.lineVehicles.associate { bus ->
            bus.vehicleId to GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
        }
    }
    val healthByVehicleId = remember(uiState.lineVehicles, spatialByVehicleId, uiState.nowMillis) {
        uiState.lineVehicles.associate { bus ->
            val spatial = spatialByVehicleId[bus.vehicleId]
                ?: GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
            bus.vehicleId to GttFleetAnalyzer.assessWithSpatial(bus, spatial, uiState.nowMillis)
        }
    }
    val stickyDirectionByVehicleId = remember {
        mutableMapOf<String, Triple<String, String?, Int>>()
    }
    val resolvedDirectionById = remember(uiState.lineVehicles, uiState.routePatterns) {
        val activeIds = uiState.lineVehicles.mapTo(HashSet(uiState.lineVehicles.size)) { it.vehicleId }
        stickyDirectionByVehicleId.keys.retainAll(activeIds)
        uiState.lineVehicles.associate { bus ->
            val tripKey = bus.tripId?.trim()?.takeIf { it.isNotEmpty() }
            val prevEntry = stickyDirectionByVehicleId[bus.vehicleId]
            val prevDir = if (
                prevEntry != null &&
                prevEntry.first.equals(bus.lineCode, ignoreCase = true) &&
                (tripKey == null || prevEntry.second == null || prevEntry.second == tripKey)
            ) {
                prevEntry.third
            } else {
                null
            }
            val resolved = GttFleetAnalyzer.resolveDirectionId(
                bus = bus,
                routePatterns = uiState.routePatterns,
                previousDirectionId = prevDir,
            )
            if (resolved != null) {
                stickyDirectionByVehicleId[bus.vehicleId] = Triple(bus.lineCode, tripKey, resolved)
            }
            bus.vehicleId to resolved
        }
    }
    val activeReliableCount = remember(healthByVehicleId) {
        healthByVehicleId.values.count { it.isReliableLive }
    }
    val depotCount = remember(healthByVehicleId) {
        healthByVehicleId.values.count { it.isInDepot }
    }
    val offRouteCount = remember(healthByVehicleId) {
        healthByVehicleId.values.count { !it.isInDepot && !it.showBlockedWarningOnMap && it.isOffRoute }
    }
    val staleOrStuckCount = remember(healthByVehicleId) {
        healthByVehicleId.values.count { !it.isInDepot && it.showBlockedWarningOnMap }
    }
    var focusedDirectionFilter by remember(uiState.settings.selectedLine) { mutableStateOf<Int?>(null) }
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
            com.example.data.network.GttRealtimeRepository.getInstance(context).recordMapUiHideState(
                lineCode = line,
                hideInactiveOnMap = uiState.settings.hideInactiveOnMap,
                hiddenEntries = hiddenEntries,
            )
        }
    }
    val sortedVehicles = remember(
        visibleMapVehicles,
        healthByVehicleId,
        resolvedDirectionById,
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
                    .thenBy { it.vehicleId },
            )
    }

    val startupBlurDp by animateDpAsState(
        targetValue = if (showStartupOverlay) 14.dp else 0.dp,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "startup_map_blur",
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Full-bleed interactive Torino slippy map (clean street tiles, smooth bus motion & optional GPS dot)
        InteractiveTurinMap(
            camera = uiState.camera,
            mapStyle = uiState.settings.mapStyle,
            vehicles = visibleMapVehicles,
            focusedExternalVehicle = uiState.focusedExternalVehicle,
            focusedExternalRoutePatterns = uiState.focusedExternalRoutePatterns,
            userLocation = uiState.userLocation,
            cameraFlyRequest = uiState.cameraFlyRequest,
            routePatterns = uiState.routePatterns,
            depotZones = uiState.depotZones,
            selectedVehicleId = uiState.selectedVehicleId,
            selectedStop = uiState.selectedStop,
            selectedStopId = uiState.selectedStop?.stopId,
            favoriteStopIds = uiState.favoriteStopIds,
            nowMillis = uiState.nowMillis,
            isForegroundActive = isForegroundActive,
            showVehicleLabels = uiState.settings.showVehicleLabels,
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
            modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && startupBlurDp > 0.5.dp) {
                Modifier.blur(startupBlurDp)
            } else {
                Modifier
            },
        )

        val isLightBasemap = !uiState.settings.mapStyle.isDark

        // 2. Calibrated Top & Bottom Scrims (lighter & airy on Positron/Voyager, deeper on Dark/Satellite)
        val topScrimBrush = remember(isLightBasemap) {
            Brush.verticalGradient(
                listOf(
                    if (isLightBasemap) LightMapScrimTop else ScrimTopStart,
                    Color.Transparent,
                ),
            )
        }
        val bottomScrimBrush = remember(isLightBasemap) {
            Brush.verticalGradient(
                listOf(
                    Color.Transparent,
                    if (isLightBasemap) LightMapScrimBottom else ScrimBottomEnd,
                ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isWideScreen) 104.dp else 124.dp)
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

        // 3. Top Floating Liquid Glass Bar + Adaptive Direction & Favorite Stops Row
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // High-contrast Liquid Glass Line Selector Pill
                MapOverlayGlassPill(
                    onClick = {
                        performLightHaptic(view, LightHapticKind.SHEET_OPEN)
                        onOpenLinePicker()
                    },
                    isLightBasemap = isLightBasemap,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(max = 360.dp)
                        .testTag("open_line_picker_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, top = 5.dp, end = 12.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val primaryAccent = ToBusThemeTokens.primaryAccent
                        val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
                        val isSelectedNonLiveLine = com.example.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(
                            uiState.settings.selectedLine,
                        )
                        val animatedStatusDotColor by animateColorAsState(
                            targetValue = when {
                                uiState.errorMessage != null -> AccentRed
                                !uiState.settings.hasSelectedLine -> primaryAccent
                                isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() -> ToBusThemeTokens.secondaryAccent
                                activeReliableCount == 0 -> AccentGold
                                else -> AccentEmerald
                            },
                            animationSpec = tween(durationMillis = 220),
                            label = "top_pill_status_dot",
                        )
                        Box(
                            modifier = Modifier
                                .background(primaryAccent, RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(
                                targetState = uiState.settings.selectedLine.ifBlank { "—" },
                                transitionSpec = {
                                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.88f, animationSpec = tween(170)))
                                        .togetherWith(fadeOut(tween(100)))
                                        .using(SizeTransform(clip = false))
                                },
                                label = "top_pill_line_code",
                            ) { lineLabel ->
                                Text(
                                    text = lineLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onPrimaryAccent,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(
                                            color = animatedStatusDotColor,
                                            shape = CircleShape,
                                        ),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
                                HeroEntranceText(
                                    text = when {
                                        !uiState.settings.hasSelectedLine -> tr("Scegli una linea", "Select a line")
                                        uiState.isLoadingFeed -> tr("Connessione…", "Connecting…")
                                        isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                            tr("Orari stimati", "Scheduled")
                                        uiState.lineVehicles.isEmpty() ->
                                            if (isSelectedTramLine) tr("Nessun tram", "No trams") else tr("Nessun mezzo", "No buses")
                                        activeReliableCount == 0 && depotCount > 0 -> tr("$depotCount in deposito", "$depotCount in depot")
                                        activeReliableCount == 0 && offRouteCount > 0 -> tr("$offRouteCount fuori linea", "$offRouteCount off-route")
                                        activeReliableCount == 1 ->
                                            if (isSelectedTramLine) tr("1 tram attivo", "1 active tram") else tr("1 pullman attivo", "1 active bus")
                                        else ->
                                            if (isSelectedTramLine) {
                                                tr("$activeReliableCount tram attivi", "$activeReliableCount active trams")
                                            } else {
                                                tr("$activeReliableCount pullman attivi", "$activeReliableCount active buses")
                                            }
                                    },
                                    key = "${uiState.settings.selectedLine}_${activeReliableCount}_${depotCount}_$offRouteCount",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                )
                            }
                            Text(
                                text = when {
                                    !uiState.settings.hasSelectedLine ->
                                        tr("Tocca per scegliere", "Tap to choose line")
                                    isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                        tr("Stazioni e orari", "Stations & schedule")
                                    uiState.settings.dataSourceMode.isFixed ->
                                        tr("Solo ${uiState.settings.dataSourceMode.labelIt}", "${uiState.settings.dataSourceMode.labelIt} only")
                                    depotCount > 0 && staleOrStuckCount > 0 ->
                                        tr("$depotCount dep. · $staleOrStuckCount fermi", "$depotCount depot · $staleOrStuckCount stalled")
                                    depotCount > 0 && activeReliableCount > 0 ->
                                        tr("+$depotCount in deposito", "+$depotCount in depot")
                                    offRouteCount > 0 && activeReliableCount > 0 ->
                                        tr("+$offRouteCount fuori linea", "+$offRouteCount off-route")
                                    staleOrStuckCount == 1 ->
                                        tr("1 non aggiornato", "1 outdated")
                                    staleOrStuckCount > 1 ->
                                        tr("$staleOrStuckCount non aggiornati", "$staleOrStuckCount outdated")
                                    uiState.onlineSourcesCount > 0 ->
                                        tr("${uiState.onlineSourcesCount} fonti live", "${uiState.onlineSourcesCount} live feeds")
                                    else -> tr("Linee e fermate", "Lines & stops")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.settings.dataSourceMode.isFixed) primaryAccent else TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_select_line),
                            tint = TextSubtitle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Glowing Glass GTT Alerts Button (optional via Settings)
                    if (uiState.settings.showServiceAlerts) {
                        val highestLineAlertCategory = remember(uiState.lineAlerts) {
                            uiState.lineAlerts.highestAlertCategory()
                        }
                        GttAlertsGlassButton(
                            lineAlertCategory = highestLineAlertCategory,
                            hasGeneralAlerts = uiState.allAlerts.isNotEmpty(),
                            badgeCount = if (uiState.lineAlerts.isNotEmpty()) {
                                uiState.lineAlerts.size
                            } else {
                                uiState.allAlerts.size
                            },
                            isLightBasemap = isLightBasemap,
                            onClick = {
                                performLightHaptic(view, LightHapticKind.SHEET_OPEN)
                                showAlertsDialog = true
                            },
                        )
                    }

                    // Discreet optional GPS Location button right beside Refresh
                    UserLocationGlassButton(
                        isEnabled = uiState.isUserLocationEnabled,
                        isLocating = uiState.isLocatingUser && isForegroundActive,
                        isLightBasemap = isLightBasemap,
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            handleUserLocationTap()
                        },
                    )

                    // Refresh button with integrated circular live-countdown progress ring
                    RefreshProgressGlassButton(
                        pollProgressFlow = pollProgressFlow,
                        isRefreshing = uiState.isRefreshing && isForegroundActive,
                        isLightBasemap = isLightBasemap,
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onRefresh()
                        },
                        modifier = Modifier.testTag("refresh_map_button"),
                    )
                }
            }

            // Unobtrusive Direction Filter + Favorite Stops micro-pills bar
            val hasTwoDirections = directionTermini.size >= 2 && uiState.settings.showRouteLine
            if (hasTwoDirections || uiState.favoriteStops.isNotEmpty()) {
                val neutralPillRim = remember {
                    liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.14f, bottomAlpha = 0.24f)
                }
                val neutralPillFillBrush = remember {
                    Brush.verticalGradient(listOf(Color(0x16FFFFFF), Color.Transparent))
                }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("favorite_stops_bar"),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (hasTwoDirections) {
                        item(key = "direction_filter_chip") {
                            val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
                            val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
                            val dir0Name = directionTermini[0] ?: tr("Andata", "Outbound")
                            val dir1Name = directionTermini[1] ?: tr("Ritorno", "Inbound")
                            val activeAccent = when (focusedDirectionFilter) {
                                0 -> palettePrimary
                                1 -> if (uiState.settings.colorByDirection) paletteSecondary else palettePrimary
                                else -> TextPrimary
                            }
                            val isFiltered = focusedDirectionFilter != null
                            val dirInteraction = remember { MutableInteractionSource() }
                            val pillBaseFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
                            val dirBorderBrush = remember(isFiltered, activeAccent) {
                                if (isFiltered) {
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.56f),
                                            activeAccent.copy(alpha = 0.80f),
                                        ),
                                    )
                                } else {
                                    neutralPillRim
                                }
                            }
                            val dirFillBrush = remember(isFiltered, activeAccent) {
                                if (isFiltered) {
                                    Brush.verticalGradient(
                                        listOf(activeAccent.copy(alpha = 0.22f), activeAccent.copy(alpha = 0.05f)),
                                    )
                                } else {
                                    neutralPillFillBrush
                                }
                            }
                            Surface(
                                modifier = Modifier
                                    .glassInteractive(
                                        interactionSource = dirInteraction,
                                        hapticKind = LightHapticKind.TAP_SOFT,
                                    ) {
                                        focusedDirectionFilter = when (focusedDirectionFilter) {
                                            null -> 0
                                            0 -> 1
                                            else -> null
                                        }
                                    }
                                    .testTag("direction_focus_chip"),
                                shape = RoundedCornerShape(999.dp),
                                color = pillBaseFill,
                                border = BorderStroke(
                                    width = if (isFiltered) 1.3.dp else 1.dp,
                                    brush = dirBorderBrush,
                                ),
                            ) {
                                Box(modifier = Modifier.background(dirFillBrush)) {
                                    AnimatedContent(
                                        targetState = focusedDirectionFilter,
                                        transitionSpec = {
                                            (fadeIn(tween(150)) + slideInVertically(tween(170)) { -it / 4 })
                                                .togetherWith(fadeOut(tween(100)))
                                                .using(SizeTransform(clip = false))
                                        },
                                        label = "direction_chip_transition",
                                    ) { dirFilter ->
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (dirFilter == null) {
                                                // Dual palette dots indicating both directions active
                                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .background(palettePrimary, CircleShape),
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .size(7.dp)
                                                            .background(
                                                                color = if (uiState.settings.colorByDirection) {
                                                                    paletteSecondary
                                                                } else {
                                                                    palettePrimary
                                                                },
                                                                shape = CircleShape,
                                                            ),
                                                    )
                                                }
                                                Text(
                                                    text = tr("2 direzioni", "2 directions"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextPrimary,
                                                    maxLines = 1,
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .background(activeAccent, CircleShape),
                                                )
                                                Text(
                                                    text = "→ ${if (dirFilter == 0) dir0Name else dir1Name}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = activeAccent,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 280.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(uiState.favoriteStops, key = { it.stopId }) { fav ->
                        val favPrimary = ToBusThemeTokens.primaryAccent
                        val isSelectedFav = uiState.selectedStop?.stopId.equals(fav.stopId, ignoreCase = true)
                        val favInteraction = remember { MutableInteractionSource() }
                        val favLabel = remember(fav.name) { shortTurinPlaceName(fav.name) }
                        val favBorderBrush = remember(isSelectedFav, favPrimary) {
                            if (isSelectedFav) {
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = 0.60f), favPrimary.copy(alpha = 0.85f)),
                                )
                            } else {
                                neutralPillRim
                            }
                        }
                        val favFillBrush = remember(isSelectedFav, favPrimary) {
                            if (isSelectedFav) {
                                Brush.verticalGradient(
                                    listOf(favPrimary.copy(alpha = 0.24f), favPrimary.copy(alpha = 0.06f)),
                                )
                            } else {
                                neutralPillFillBrush
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .animateItem()
                                .glassInteractive(favInteraction) { handleOpenFavoriteStop(fav) }
                                .testTag("favorite_stop_chip_${fav.stopId}"),
                            shape = RoundedCornerShape(999.dp),
                            color = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                            border = BorderStroke(
                                width = if (isSelectedFav) 1.25.dp else 1.dp,
                                brush = favBorderBrush,
                            ),
                        ) {
                            Box(modifier = Modifier.background(favFillBrush)) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Star,
                                        contentDescription = null,
                                        tint = favPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = favLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 128.dp),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .background(favPrimary.copy(alpha = 0.20f), RoundedCornerShape(999.dp))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = fav.lineCode,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = favPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (topToastSlot != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    topToastSlot()
                }
            }
        }

        val visibleOutage: GttDataOutageReport? = uiState.gttDataOutage?.takeUnless { uiState.isGttOutageDismissed }

        val outageBannerContent: @Composable (Modifier) -> Unit = { cardModifier ->
            AnimatedVisibility(
                visible = visibleOutage != null,
                enter = if (isWideScreen) {
                    fadeIn() + slideInHorizontally(animationSpec = glassSpring()) { it / 2 }
                } else {
                    fadeIn() + slideInVertically { it / 2 }
                },
                exit = if (isWideScreen) {
                    fadeOut() + slideOutHorizontally { it / 2 }
                } else {
                    fadeOut() + slideOutVertically { it / 2 }
                },
            ) {
                val report = visibleOutage ?: return@AnimatedVisibility
                val accent = when (report.kind) {
                    GttOutageKind.SERVERS_UNREACHABLE -> AccentRed
                    GttOutageKind.CITYWIDE_FROZEN_FLEET -> AccentOrange
                    GttOutageKind.CITYWIDE_STALE_FEED -> AccentGold
                }
                LiquidGlassOverlaySurface(
                    isLightBasemap = isLightBasemap,
                    accentTint = accent,
                    shape = RoundedCornerShape(20.dp),
                    modifier = cardModifier.testTag("gtt_outage_banner"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.WarningAmber,
                                contentDescription = tr("Avviso disservizio dati GTT", "GTT data outage warning"),
                                tint = accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = report.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextHero,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (report.isSimulated) {
                                Box(
                                    modifier = Modifier
                                        .background(AccentGold.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = "TEST",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AccentGold,
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            GlassCircleIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = tr("Nascondi avviso disservizio GTT", "Dismiss GTT outage alert"),
                                onClick = onDismissGttOutage,
                                modifier = Modifier.testTag("dismiss_gtt_outage_button"),
                            )
                        }
                        Text(
                            text = report.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr(
                                    "Rete dispositivo verificata · problema lato server GTT",
                                    "Device network verified · GTT server-side issue",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onRefresh,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("retry_gtt_outage_button"),
                            ) {
                                Text(tr("Riprova", "Retry"), color = ToBusThemeTokens.secondaryAccent)
                            }
                        }
                    }
                }
            }
        }

        val errorCardContent: @Composable (Modifier) -> Unit = { cardModifier ->
            AnimatedVisibility(
                visible = uiState.errorMessage != null && visibleOutage == null,
                enter = if (isWideScreen) {
                    fadeIn() + slideInHorizontally(animationSpec = glassSpring()) { it / 2 }
                } else {
                    fadeIn() + slideInVertically { it / 2 }
                },
                exit = if (isWideScreen) {
                    fadeOut() + slideOutHorizontally { it / 2 }
                } else {
                    fadeOut() + slideOutVertically { it / 2 }
                },
            ) {
                LiquidGlassOverlaySurface(
                    isLightBasemap = isLightBasemap,
                    accentTint = AccentRed,
                    shape = RoundedCornerShape(20.dp),
                    modifier = cardModifier,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.WarningAmber,
                            contentDescription = null,
                            tint = AccentRed,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRefresh) {
                            Text(tr("Riprova", "Retry"), color = ToBusThemeTokens.secondaryAccent)
                        }
                    }
                }
            }
        }

        val selBus = uiState.selectedVehicle
        val selStop = uiState.selectedStop
        val wideInspectorTarget: MapInspectorTarget = if (!isWideScreen) {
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
                    val health = if (isExternal) {
                        GttFleetAnalyzer.assess(selBus, activePatterns, uiState.nowMillis)
                    } else {
                        healthByVehicleId[selBus.vehicleId]
                            ?: GttFleetAnalyzer.assess(selBus, activePatterns, uiState.nowMillis)
                    }
                    val terminusName = if (isExternal) {
                        uiState.focusedExternalTerminus
                            ?: activePatterns.firstOrNull { it.directionId == resolvedDirectionId }?.terminusName()
                    } else {
                        uiState.terminusForDirection(resolvedDirectionId)
                    }
                    MapInspectorTarget.Bus(
                        vehicle = selBus,
                        isExternal = isExternal,
                        resolvedDirectionId = resolvedDirectionId,
                        health = health,
                        terminusName = terminusName,
                        currentStopName = currentStop?.name,
                    )
                }

                selStop != null -> {
                    val isStopOnTrackedLine = remember(selStop.stopId, selStop.stopCode, uiState.routePatterns) {
                        uiState.routePatterns.any { pat ->
                            pat.stops.any {
                                it.stopId.equals(selStop.stopId, ignoreCase = true) ||
                                    it.stopCode.equals(selStop.stopCode, ignoreCase = true)
                            }
                        }
                    }
                    val stopTerminusName = if (isStopOnTrackedLine) {
                        uiState.terminusForDirection(selStop.directionId)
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
                    )
                }

                else -> MapInspectorTarget.None
            }
        }

        val wideInspectorCardSlot: @Composable () -> Unit = {
            var wideRenderedTarget by remember { mutableStateOf<MapInspectorTarget>(MapInspectorTarget.None) }
            if (wideInspectorTarget !is MapInspectorTarget.None) {
                wideRenderedTarget = wideInspectorTarget
            }
            val isWideExpanded = wideInspectorTarget !is MapInspectorTarget.None

            if (wideRenderedTarget !is MapInspectorTarget.None) {
                val palette = uiState.settings.routeColorPalette
                val colorByDir = uiState.settings.colorByDirection
                val wideAccent: Color? = when (val t = wideRenderedTarget) {
                    MapInspectorTarget.None -> null
                    is MapInspectorTarget.Bus -> when {
                        t.isExternal -> AccentEmerald
                        colorByDir && t.resolvedDirectionId == 1 -> Color(palette.secondaryArgb)
                        else -> Color(palette.primaryArgb)
                    }
                    is MapInspectorTarget.Stop -> {
                        if (colorByDir && t.stop.directionId == 1) {
                            Color(palette.secondaryArgb)
                        } else {
                            Color(palette.primaryArgb)
                        }
                    }
                }
                val wideScrollMax = (maxViewportHeight * 0.45f).coerceIn(220.dp, 356.dp)

                DynamicIslandMorphContainer(
                    isExpanded = isWideExpanded,
                    keepExpandedContentMounted = true,
                    accentTint = wideAccent,
                    isLightBasemap = isLightBasemap,
                    maxAvailableHeight = maxViewportHeight,
                    onCollapseSettled = {
                        if (wideInspectorTarget is MapInspectorTarget.None) {
                            wideRenderedTarget = MapInspectorTarget.None
                        }
                    },
                    dockWidth = 136.dp,
                    dockHeight = 46.dp,
                    dockCornerRadius = 26.dp,
                    expandedCornerRadius = 24.dp,
                    expandedHorizontalPadding = 0.dp,
                    expandedMaxWidth = 408.dp,
                    horizontalAnchor = Alignment.End,
                    hideShellWhenCollapsed = true,
                    animateInitialExpand = true,
                    dockContent = null,
                    expandedContent = {
                        AnimatedContent(
                            targetState = wideRenderedTarget,
                            contentAlignment = Alignment.TopCenter,
                            contentKey = { target ->
                                when (target) {
                                    MapInspectorTarget.None -> "none"
                                    is MapInspectorTarget.Bus -> "bus_${target.vehicle.vehicleId}"
                                    is MapInspectorTarget.Stop -> "stop_${target.stop.stopId}"
                                }
                            },
                            transitionSpec = {
                                if (initialState is MapInspectorTarget.None || targetState is MapInspectorTarget.None) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val enterAnim = fadeIn(tween(170, delayMillis = 25, easing = FastOutSlowInEasing)) +
                                        scaleIn(initialScale = 0.965f, animationSpec = tween(190, easing = FastOutSlowInEasing))
                                    val exitAnim = fadeOut(tween(95))
                                    enterAnim.togetherWith(exitAnim).using(
                                        SizeTransform(clip = false) { _, _ -> snap() },
                                    )
                                }
                            },
                            label = "wide_inspector_card_transition",
                        ) { target ->
                            when (target) {
                                MapInspectorTarget.None -> Unit

                                is MapInspectorTarget.Bus -> {
                                    val bus = target.vehicle
                                    SelectedBusInspectorCard(
                                        bus = bus,
                                        isExternal = target.isExternal,
                                        isLightBasemap = isLightBasemap,
                                        resolvedDirectionId = target.resolvedDirectionId,
                                        health = target.health,
                                        terminusName = target.terminusName,
                                        currentStopName = target.currentStopName,
                                        nowMillis = uiState.nowMillis,
                                        colorByDirection = colorByDir,
                                        routeColorPalette = palette,
                                        onSwitchToLine = if (target.isExternal) {
                                            { onSelectLine(bus.lineCode) }
                                        } else {
                                            null
                                        },
                                        isFollowingBus = isFollowingSelectedBus,
                                        onRecenterBus = { handleSelectVehicle(bus) },
                                        onClose = {
                                            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                            onSelectVehicle(null)
                                        },
                                        drawContainerSurface = false,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }

                                is MapInspectorTarget.Stop -> {
                                    val stop = target.stop
                                    val oneShotRules = remember(uiState.stopArrivalAlertRules) {
                                        uiState.stopArrivalAlertRules.filter { it.isOneShot }
                                    }
                                    SelectedStopArrivalsCard(
                                        stop = stop,
                                        terminusName = target.terminusName,
                                        selectedLine = uiState.settings.selectedLine,
                                        arrivals = target.arrivals,
                                        isLoading = target.isLoading,
                                        isFavorite = target.isFavorite,
                                        isLightBasemap = isLightBasemap,
                                        nowMillis = uiState.nowMillis,
                                        colorByDirection = colorByDir,
                                        routeColorPalette = palette,
                                        maxScrollHeight = wideScrollMax,
                                        oneShotRules = oneShotRules,
                                        activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
                                        onQuickAlertLineClick = { lineCode, headsign, lineArrivals ->
                                            onOpenQuickAlert(
                                                QuickOneShotAlertRequest(
                                                    stop = stop,
                                                    lineCode = lineCode,
                                                    headsign = headsign,
                                                    lineArrivals = lineArrivals,
                                                ),
                                            )
                                        },
                                        onToggleFavorite = {
                                            val willBeFav = !target.isFavorite
                                            performLightHaptic(
                                                view,
                                                if (willBeFav) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                                            )
                                            onToggleFavoriteStop(stop)
                                        },
                                        onRefresh = {
                                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                            onRefreshStopArrivals()
                                        },
                                        onArrivalTap = handleFocusArrivalBus,
                                        onClose = {
                                            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                            onSelectStop(null)
                                        },
                                        drawContainerSurface = false,
                                        animateBodySize = false,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        val activeBusChipsBar: @Composable () -> Unit = {
            if (sortedVehicles.isNotEmpty()) {
                val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
                val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sortedVehicles, key = { "${it.vehicleId}_${it.lineCode}" }) { bus ->
                        val isSelected = bus.vehicleId == uiState.selectedVehicleId
                        val health = healthByVehicleId[bus.vehicleId]
                            ?: GttFleetAnalyzer.assess(bus, uiState.routePatterns, uiState.nowMillis)
                        val resolvedDir = resolvedDirectionById[bus.vehicleId]
                        val directionAccent = when {
                            health.isInDepot || health.isOffRoute -> null
                            uiState.settings.colorByDirection && resolvedDir == 1 -> paletteSecondary
                            else -> palettePrimary
                        }
                        ActiveBusDirectionGlassPill(
                            bus = bus,
                            health = health,
                            nowMillis = uiState.nowMillis,
                            directionAccent = directionAccent,
                            isSelected = isSelected,
                            isLightBasemap = isLightBasemap,
                            onClick = { handleSelectVehicle(bus) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            } else if (uiState.settings.hasSelectedLine && !uiState.isLoadingFeed && uiState.errorMessage == null) {
                val isNonLiveLine = com.example.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(
                    uiState.settings.selectedLine,
                )
                val isFixedMato = !isNonLiveLine && uiState.settings.dataSourceMode == DataSourceMode.MATO_LIVE
                val matoStatusDetail = if (isFixedMato) {
                    uiState.sourceStatuses.firstOrNull { it.id == "mato_live" }?.detail
                } else {
                    null
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
                ) {
                    MapOverlayGlassPill(
                        isLightBasemap = isLightBasemap,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .widthIn(max = if (isWideScreen) 420.dp else 360.dp),
                    ) {
                        val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.vehicleForLine(uiState.settings.selectedLine),
                                contentDescription = null,
                                tint = if (isNonLiveLine) ToBusThemeTokens.secondaryAccent else ToBusThemeTokens.primaryAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = when {
                                        isNonLiveLine ->
                                            tr(
                                                "Linea ${uiState.settings.selectedLine} non tracciata dal vivo",
                                                "Line ${uiState.settings.selectedLine} has no live tracking",
                                            )
                                        uiState.settings.hideInactiveOnMap && uiState.lineVehicles.isNotEmpty() ->
                                            if (isSelectedTramLine) {
                                                tr(
                                                    "${uiState.lineVehicles.size} tram in deposito o fermi nascosti",
                                                    "${uiState.lineVehicles.size} depot or stalled trams hidden",
                                                )
                                            } else {
                                                tr(
                                                    "${uiState.lineVehicles.size} mezzi in deposito o fermi nascosti",
                                                    "${uiState.lineVehicles.size} depot or stalled buses hidden",
                                                )
                                            }
                                        isFixedMato ->
                                            if (isSelectedTramLine) {
                                                tr(
                                                    "MaTO Live · 0 tram sulla linea ${uiState.settings.selectedLine}",
                                                    "MaTO Live · 0 trams on line ${uiState.settings.selectedLine}",
                                                )
                                            } else {
                                                tr(
                                                    "MaTO Live · 0 mezzi sulla linea ${uiState.settings.selectedLine}",
                                                    "MaTO Live · 0 buses on line ${uiState.settings.selectedLine}",
                                                )
                                            }
                                        else ->
                                            if (isSelectedTramLine) {
                                                tr(
                                                    "Nessun tram attivo ora sulla linea ${uiState.settings.selectedLine}",
                                                    "No active trams right now on line ${uiState.settings.selectedLine}",
                                                )
                                            } else {
                                                tr(
                                                    "Nessun mezzo attivo ora sulla linea ${uiState.settings.selectedLine}",
                                                    "No active buses right now on line ${uiState.settings.selectedLine}",
                                                )
                                            }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextBody,
                                )
                                val secondaryLine = when {
                                    isNonLiveLine -> tr(
                                        "Fermate, arrivi stimati e avvisi GTT disponibili",
                                        "Stops, scheduled arrivals & GTT alerts",
                                    )
                                    !matoStatusDetail.isNullOrBlank() -> matoStatusDetail
                                    else -> null
                                }
                                if (secondaryLine != null) {
                                    Text(
                                        text = secondaryLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextBody.copy(alpha = 0.72f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isFixedMato) {
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(
                                    onClick = { onSelectDataSourceMode(DataSourceMode.AUTO) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .testTag("switch_to_auto_source_button"),
                                ) {
                                    Text(
                                        text = tr("Usa Auto", "Use Auto"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ToBusThemeTokens.secondaryAccent,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val isInspectingCard = uiState.selectedVehicle != null || uiState.selectedStop != null

        if (isWideScreen) {
            // Tablet / Foldable Layout:
            // - Inspector & stop arrivals bloom with Dynamic Island bouncy spring in the bottom-end panel
            // - Active bus pills float neatly above the system gesture bar along the bottom edge
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 74.dp)
                    .widthIn(max = 408.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                outageBannerContent(Modifier.fillMaxWidth())
                errorCardContent(Modifier.fillMaxWidth())
                wideInspectorCardSlot()
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
            ) {
                activeBusChipsBar()
            }
        } else {
            // Smartphone Compact Layout:
            // - Inspector cards morph directly out of FloatingGlassBottomBar (in MainActivity / CompactDynamicIslandDockAndInspector).
            // - Active bus chips float above the dock bar and tuck cleanly down out of the way as the Dynamic Island expands.
            AnimatedVisibility(
                visible = !isInspectingCard,
                enter = fadeIn(tween(180, delayMillis = 105)) +
                    slideInVertically(tween(200, delayMillis = 105, easing = FastOutSlowInEasing)) { it / 3 },
                exit = fadeOut(tween(100)) +
                    slideOutVertically(tween(130, easing = FastOutSlowInEasing)) { it / 3 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            ) {
                activeBusChipsBar()
            }

            AnimatedVisibility(
                visible = !isInspectingCard,
                enter = fadeIn(tween(180, delayMillis = 90)),
                exit = fadeOut(tween(110)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 148.dp),
            ) {
                val compactCardModifier = Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    outageBannerContent(compactCardModifier)
                    errorCardContent(compactCardModifier)
                }
            }
        }

        AnimatedVisibility(
            visible = showStartupOverlay,
            enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.97f, animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 1.02f, animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)),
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
        GttAlertsDialog(
            selectedLine = uiState.settings.selectedLine,
            favoriteLines = uiState.favoriteLines,
            lineAlerts = uiState.lineAlerts,
            allAlerts = uiState.allAlerts,
            isRefreshing = uiState.isRefreshingAlerts,
            onRefresh = onRefreshAlerts,
            onDismiss = { showAlertsDialog = false },
        )
    }
}
