package com.tobus.ui.components

import org.maplibre.android.geometry.LatLngBounds
import com.tobus.map.ServiceArea
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.util.Log
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.DrawnDetours
import com.tobus.data.model.GttDepot
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.map.MapTileManager
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.viewmodel.CameraFlyRequest
import com.tobus.ui.viewmodel.UserLocationState
import com.tobus.util.CrashDiagnosticsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun InteractiveTurinMap(
    camera: CameraState,
    mapStyle: MapStyle,
    vehicles: List<BusVehicle>,
    focusedExternalVehicle: BusVehicle? = null,
    focusedExternalRoutePatterns: List<RoutePattern> = emptyList(),
    userLocation: UserLocationState? = null,
    cameraFlyRequest: CameraFlyRequest? = null,
    routePatterns: List<RoutePattern>,
    selectedLine: String = "",
    depotZones: List<GttDepot> = emptyList(),
    favoriteStopIds: Set<String>,
    selectedVehicleId: String?,
    selectedStop: TransitStop? = null,
    selectedStopId: String?,
    nowMillis: Long,
    isForegroundActive: Boolean,
    showStartupOverlay: Boolean = false,
    showVehicleLabels: Boolean,
    crowdedVehicleIds: Set<String> = emptySet(),
    showRouteLine: Boolean,
    showStopsOnMap: Boolean = true,
    showDepotsOnMap: Boolean = true,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    focusedDirectionFilter: Int? = null,
    shiftCameraForBottomSheet: Boolean = true,
    precomputedHealthById: Map<String, VehicleHealthAssessment>? = null,
    precomputedDirectionById: Map<String, Int?>? = null,
    onCameraChange: (CameraState) -> Unit,
    onViewportSizeChange: (Int, Int) -> Unit,
    onCameraFlyConsumed: (Long) -> Unit = {},
    onMapReadyChanged: (Boolean) -> Unit = {},
    onBusFollowStateChange: (Boolean) -> Unit = {},
    onVehicleTap: (BusVehicle?) -> Unit,
    onStopTap: (TransitStop?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    val isReducedMotion = LocalToBusReducedMotion.current

    // Initialize MapLibre native library once before creating MapView
    remember(context) {
        MapLibre.getInstance(context.applicationContext)
    }

    val activeExternalBus = remember(vehicles, focusedExternalVehicle) {
        focusedExternalVehicle?.takeIf { ext ->
            vehicles.none { it.vehicleId == ext.vehicleId }
        }
    }

    val allAnimatableVehicles = remember(vehicles, activeExternalBus) {
        if (activeExternalBus != null) vehicles + activeExternalBus else vehicles
    }

    val selectedVehicle = remember(selectedVehicleId, allAnimatableVehicles) {
        selectedVehicleId?.let { id -> allAnimatableVehicles.firstOrNull { it.vehicleId == id } }
    }

    val baseVisibleStops = remember(routePatterns, focusedDirectionFilter, showStopsOnMap) {
        if (!showStopsOnMap) {
            emptyList()
        } else {
            routePatterns
                .flatMap { it.stops }
                .filter { focusedDirectionFilter == null || it.directionId == focusedDirectionFilter }
                .distinctBy { "${it.stopId}_${it.directionId}" }
        }
    }
    val drawnDetours = LocalDrawnDetours.current
    val mapDetours = remember(drawnDetours, routePatterns, selectedLine, showRouteLine) {
        if (showRouteLine) DrawnDetours.fitting(drawnDetours, selectedLine, routePatterns) else emptyList()
    }
    val visibleStops = remember(baseVisibleStops, selectedStop) {
        if (selectedStop != null && baseVisibleStops.none { it.stopId == selectedStop.stopId }) {
            baseVisibleStops + selectedStop
        } else {
            baseVisibleStops
        }
    }
    val terminusStopIds = remember(routePatterns) {
        routePatterns
            .flatMap { pattern ->
                listOfNotNull(
                    pattern.stops.firstOrNull()?.stopId,
                    pattern.stops.lastOrNull()?.stopId,
                )
            }
            .toSet()
    }

    val spatialById = remember(vehicles, routePatterns, precomputedHealthById) {
        if (precomputedHealthById != null) {
            emptyMap()
        } else {
            vehicles.associate { bus ->
                bus.vehicleId to GttFleetAnalyzer.assessSpatial(bus, routePatterns)
            }
        }
    }

    val busHealthById = remember(vehicles, spatialById, nowMillis, precomputedHealthById) {
        precomputedHealthById ?: vehicles.associate { bus ->
            val spatial = spatialById[bus.vehicleId] ?: GttFleetAnalyzer.assessSpatial(bus, routePatterns)
            bus.vehicleId to GttFleetAnalyzer.assessWithSpatial(
                bus = bus,
                spatial = spatial,
                nowMillis = nowMillis,
            )
        }
    }

    val busVisualHealthById = remember(busHealthById) {
        busHealthById.mapValues { (_, h) ->
            BusMapVisualHealth(
                isInDepot = h.isInDepot,
                isStaleGps = h.isStaleGps,
                isStuck = h.isStuck,
                showBlockedWarningOnMap = h.showBlockedWarningOnMap,
                isOffRoute = h.isOffRoute,
                isAtTerminus = h.isAtTerminus,
            )
        }
    }

    val stickyDirectionById = remember {
        mutableMapOf<String, Triple<String, String?, Int>>()
    }
    val resolvedDirectionById = remember(vehicles, routePatterns, precomputedDirectionById) {
        if (precomputedDirectionById != null) {
            precomputedDirectionById
        } else {
            val activeIds = vehicles.mapTo(HashSet(vehicles.size)) { it.vehicleId }
            stickyDirectionById.keys.retainAll(activeIds)
            vehicles.associate { bus ->
                val tripKey = bus.tripId?.trim()?.takeIf { it.isNotEmpty() }
                val prevEntry = stickyDirectionById[bus.vehicleId]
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
                    routePatterns = routePatterns,
                    previousDirectionId = prevDir,
                )
                if (resolved != null) {
                    stickyDirectionById[bus.vehicleId] = Triple(bus.lineCode, tripKey, resolved)
                }
                bus.vehicleId to resolved
            }
        }
    }

    val displayBearingById = remember(
        vehicles,
        routePatterns,
        resolvedDirectionById,
        activeExternalBus,
        focusedExternalRoutePatterns,
    ) {
        val out = HashMap<String, Float?>(vehicles.size + 1)
        for (bus in vehicles) {
            val dir = resolvedDirectionById[bus.vehicleId] ?: bus.directionId
            out[bus.vehicleId] = GttFleetAnalyzer.resolveDisplayBearing(
                bus = bus,
                routePatterns = routePatterns,
                resolvedDirectionId = dir,
                rawBearing = bus.bearing,
            )
        }
        if (activeExternalBus != null) {
            val extDir = if (focusedExternalRoutePatterns.isNotEmpty()) {
                GttFleetAnalyzer.resolveDirectionId(activeExternalBus, focusedExternalRoutePatterns)
                    ?: activeExternalBus.directionId
            } else {
                activeExternalBus.directionId
            }
            out[activeExternalBus.vehicleId] = GttFleetAnalyzer.resolveDisplayBearing(
                bus = activeExternalBus,
                routePatterns = focusedExternalRoutePatterns,
                resolvedDirectionId = extDir,
                rawBearing = activeExternalBus.bearing,
            )
        }
        out
    }

    val hasExternalRouteFocus = activeExternalBus != null && focusedExternalRoutePatterns.isNotEmpty()
    val highlightedMainDirectionId = remember(
        selectedVehicleId,
        activeExternalBus,
        resolvedDirectionById,
        vehicles,
        focusedDirectionFilter,
    ) {
        when {
            activeExternalBus != null -> null
            selectedVehicleId != null -> {
                resolvedDirectionById[selectedVehicleId]
                    ?: vehicles.firstOrNull { it.vehicleId == selectedVehicleId }?.directionId
            }
            else -> focusedDirectionFilter
        }
    }

    val fromPoseById = remember { mutableMapOf<String, AnimatedBusPose>() }
    val toPoseById = remember { mutableMapOf<String, AnimatedBusPose>() }
    val busMotionProgress = remember { Animatable(1f) }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var activeStyle by remember { mutableStateOf<Style?>(null) }
    var styleReadyTick by remember { mutableIntStateOf(0) }
    val styleLoadRequestSeq = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    val styleHydrationRef = remember { StyleInitialHydrationRef() }
    var hasViewportLayout by remember { mutableStateOf(false) }

    // Stable unkeyed follow-camera states so long-lived MapLibre listeners always mutate the active instances
    var isFollowingSelectedBus by remember { mutableStateOf(selectedVehicleId != null) }
    var isUserGestureActive by remember { mutableStateOf(false) }
    var isInitialFlyInProgress by remember { mutableStateOf(false) }
    var isFollowAnimationInProgress by remember { mutableStateOf(false) }
    var lastTrackedSelectionId by remember { mutableStateOf<String?>(null) }
    val cameraFollowRefs = remember { CameraFollowRefs() }

    val latestRoutePatterns by rememberUpdatedState(routePatterns)
    val latestDepotZones by rememberUpdatedState(depotZones)
    val latestFavoriteStopIds by rememberUpdatedState(favoriteStopIds)
    val latestSelectedStopId by rememberUpdatedState(selectedStopId)
    val latestHighlightedMainDirectionId by rememberUpdatedState(highlightedMainDirectionId)
    val latestHasExternalRouteFocus by rememberUpdatedState(hasExternalRouteFocus)
    val latestFocusedExternalRoutePatterns by rememberUpdatedState(focusedExternalRoutePatterns)
    val latestUserLocation by rememberUpdatedState(userLocation)
    val latestVehicles by rememberUpdatedState(vehicles)
    val latestExternalBus by rememberUpdatedState(activeExternalBus)
    val latestSelectedVehicleId by rememberUpdatedState(selectedVehicleId)
    val latestSelectedVehicle by rememberUpdatedState(selectedVehicle)
    val latestShiftCameraForBottomSheet by rememberUpdatedState(shiftCameraForBottomSheet)
    val latestBusHealthById by rememberUpdatedState(busHealthById)
    val latestResolvedDirectionById by rememberUpdatedState(resolvedDirectionById)
    val latestDisplayBearingById by rememberUpdatedState(displayBearingById)
    val latestColorByDirection by rememberUpdatedState(colorByDirection)
    val latestRouteColorPalette by rememberUpdatedState(routeColorPalette)
    val latestShowVehicleLabels by rememberUpdatedState(showVehicleLabels)
    val latestCrowdedVehicleIds by rememberUpdatedState(crowdedVehicleIds)
    val latestShowRouteLine by rememberUpdatedState(showRouteLine)
    val latestShowStopsOnMap by rememberUpdatedState(showStopsOnMap)
    val latestShowDepotsOnMap by rememberUpdatedState(showDepotsOnMap)
    val latestFocusedDirectionFilter by rememberUpdatedState(focusedDirectionFilter)
    val latestVisibleStops by rememberUpdatedState(visibleStops)
    val latestTerminusStopIds by rememberUpdatedState(terminusStopIds)
    val latestOnCameraChange by rememberUpdatedState(onCameraChange)
    val latestOnCameraFlyConsumed by rememberUpdatedState(onCameraFlyConsumed)
    val latestOnMapReadyChanged by rememberUpdatedState(onMapReadyChanged)
    val latestOnBusFollowStateChange by rememberUpdatedState(onBusFollowStateChange)
    val latestOnVehicleTap by rememberUpdatedState(onVehicleTap)
    val latestOnStopTap by rememberUpdatedState(onStopTap)
    val latestDetourStops by rememberUpdatedState(
        remember(mapDetours, showStopsOnMap) { if (showStopsOnMap) mapDetours.flatMap { d -> d.extraStops.map { it.stop } } else emptyList() },
    )

    fun currentPoseForBus(bus: BusVehicle, t: Float = busMotionProgress.value): Triple<Double, Double, Float?> {
        val from = fromPoseById[bus.vehicleId]
        val to = toPoseById[bus.vehicleId]
        return if (from != null && to != null && t < 0.999f) {
            Triple(
                from.lat + (to.lat - from.lat) * t.toDouble(),
                from.lon + (to.lon - from.lon) * t.toDouble(),
                lerpAngleDeg(from.bearing, to.bearing, t),
            )
        } else {
            val resolvedBearing = if (latestDisplayBearingById.containsKey(bus.vehicleId)) {
                latestDisplayBearingById[bus.vehicleId]
            } else {
                bus.bearing
            }
            Triple(bus.latitude, bus.longitude, resolvedBearing)
        }
    }

    val containerBg = when (mapStyle) {
        MapStyle.DARK -> Color(0xFF0F141E)
        MapStyle.POSITRON -> Color(0xFFECEFF5)
        MapStyle.VOYAGER -> Color(0xFFF3EFE7)
        MapStyle.SATELLITE -> Color(0xFF0B1218)
    }

    // Create MapView with TextureView mode so smoked-glass Compose layers blend flawlessly above it
    val mapView = remember(context) {
        createTurinMapView(context = context, camera = camera, loadColor = containerBg.toArgb())
    }

    val latestIsForegroundActive by rememberUpdatedState(isForegroundActive)
    var isMapResumed by remember(mapView) { mutableStateOf(false) }

    val failListener = remember(mapView) {
        MapView.OnDidFailLoadingMapListener { err ->
            Log.w(MAP_LOG_TAG, "MapLibre load warning: $err")
            CrashDiagnosticsStore.recordBreadcrumb("MAP_FAIL", err.take(120))
        }
    }

    val lifecycleController = remember(mapView) {
        MapViewLifecycleController(
            delegate = object : MapViewLifecycleDelegate {
                override fun onCreate() {
                    if (!mapView.isDestroyed) {
                        CrashDiagnosticsStore.recordBreadcrumb("MAP_CREATE", "style=${mapStyle.id}")
                        mapView.onCreate(null)
                    }
                }

                override fun onStart() {
                    if (!mapView.isDestroyed) mapView.onStart()
                }

                override fun onResume() {
                    if (!mapView.isDestroyed) {
                        CrashDiagnosticsStore.recordBreadcrumb("MAP_RESUME")
                        mapView.onResume()
                    }
                }

                override fun onPause() {
                    if (!mapView.isDestroyed) {
                        CrashDiagnosticsStore.recordBreadcrumb("MAP_PAUSE", flushSoon = true)
                        mapView.onPause()
                    }
                }

                override fun onStop() {
                    if (!mapView.isDestroyed) mapView.onStop()
                }

                override fun onBeforeDestroy() {
                    activeStyle = null
                    mapLibreMap = null
                    latestOnMapReadyChanged(false)
                    CrashDiagnosticsStore.updateRuntimeState(mapReady = false)
                    CrashDiagnosticsStore.recordBreadcrumb("MAP_DESTROY", flushSoon = true)
                    runCatching { mapView.removeOnDidFailLoadingMapListener(failListener) }
                }

                override fun onDestroy() {
                    if (!mapView.isDestroyed) mapView.onDestroy()
                }
            },
            onResumedStateChanged = { resumed -> isMapResumed = resumed },
        )
    }

    val isMapAlive: () -> Boolean = remember(mapView, lifecycleController) {
        { !lifecycleController.isDestroyed && !mapView.isDestroyed }
    }

    val drawnLineBuses = remember { LastDrawn() }
    val drawnExternalBus = remember { LastDrawn() }

    fun pushLineBusesToStyle(style: Style, t: Float = busMotionProgress.value) {
        if (!isMapAlive() || !style.isFullyLoaded) return
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.BUSES_SOURCE) ?: return
            val dirFilter = latestFocusedDirectionFilter
            val filteredVehicles = if (dirFilter == null) {
                latestVehicles
            } else {
                latestVehicles.filter { bus ->
                    bus.vehicleId == latestSelectedVehicleId ||
                        (latestResolvedDirectionById[bus.vehicleId] ?: bus.directionId) == dirFilter
                }
            }
            val fc = buildBusesFeatureCollection(
                vehicles = filteredVehicles,
                poseForBus = { bus -> currentPoseForBus(bus, t) },
                selectedVehicleId = latestSelectedVehicleId,
                busHealthById = latestBusHealthById,
                resolvedDirectionById = latestResolvedDirectionById,
                colorByDirection = latestColorByDirection,
                showVehicleLabels = latestShowVehicleLabels,
                crowdedVehicleIds = latestCrowdedVehicleIds,
            )
            if (drawnLineBuses.isNew(source, fc)) source.setGeoJson(fc)
        }
    }

    fun pushExternalBusToStyle(style: Style, t: Float = busMotionProgress.value) {
        if (!isMapAlive() || !style.isFullyLoaded) return
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.EXTERNAL_BUS_SOURCE) ?: return
            val ext = latestExternalBus
            val pose = ext?.let { currentPoseForBus(it, t) }
            val isExtCrowded = ext != null &&
                (latestCrowdedVehicleIds.contains(ext.vehicleId) || latestCrowdedVehicleIds.contains(ext.label))
            val fc = buildExternalBusFeatureCollection(ext, pose, isCrowded = isExtCrowded)
            if (drawnExternalBus.isNew(source, fc)) source.setGeoJson(fc)
        }
    }

    // Strict lifecycle sync (handles rapid open/close, Activity launch, tab switching, and pausing GL behind overlays)
    DisposableEffect(lifecycleOwner, mapView, lifecycleController) {
        mapView.addOnDidFailLoadingMapListener(failListener)
        lifecycleController.syncTo(
            state = lifecycleOwner.lifecycle.currentState,
            foreground = latestIsForegroundActive,
        )

        val observer = LifecycleEventObserver { _, event ->
            lifecycleController.onLifecycleEvent(event)
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val appCtx = context.applicationContext
        val memoryCallbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                if (isMapAlive()) {
                    runCatching { mapView.onLowMemory() }
                }
                clearMapLibreSpriteCaches()
                MapTileManager.clearMemoryCacheIfInitialized()
            }

            @Suppress("DEPRECATION")
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && isMapAlive()) {
                    runCatching { mapView.onLowMemory() }
                }
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                    level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
                ) {
                    clearMapLibreSpriteCaches()
                }
                MapTileManager.onTrimMemoryIfInitialized(level)
            }
        }
        appCtx.registerComponentCallbacks(memoryCallbacks)

        onDispose {
            runCatching { appCtx.unregisterComponentCallbacks(memoryCallbacks) }
            lifecycleOwner.lifecycle.removeObserver(observer)
            lifecycleController.destroy()
        }
    }

    // Synchronously pause/resume MapLibre OpenGL RenderThread and update accessibility when covered
    DisposableEffect(lifecycleOwner, mapView, lifecycleController, isForegroundActive) {
        if (isMapAlive()) {
            mapView.importantForAccessibility = if (isForegroundActive) {
                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            lifecycleController.setForegroundActive(
                active = isForegroundActive,
                currentLifecycleState = lifecycleOwner.lifecycle.currentState,
            )
        }
        onDispose { }
    }

    // Bind MapLibreMap once ready
    LaunchedEffect(mapView) {
        if (!isMapAlive()) return@LaunchedEffect
        mapView.getMapAsync { map ->
            if (!isMapAlive()) return@getMapAsync
            runCatching {
                map.setMinZoomPreference(MIN_ML_ZOOM)
                map.setMaxZoomPreference(MAX_ML_ZOOM)
                map.setLatLngBoundsForCameraTarget(
                    LatLngBounds.from(ServiceArea.NORTH, ServiceArea.EAST, ServiceArea.SOUTH, ServiceArea.WEST),
                )
                map.uiSettings.apply {
                    isCompassEnabled = false
                    isRotateGesturesEnabled = false
                    isTiltGesturesEnabled = false
                    isLogoEnabled = false
                    isAttributionEnabled = false
                    isZoomGesturesEnabled = true
                    isScrollGesturesEnabled = true
                    isDoubleTapGesturesEnabled = true
                    isQuickZoomGesturesEnabled = true
                }

                map.addOnCameraMoveStartedListener { reason ->
                    if (!isMapAlive()) return@addOnCameraMoveStartedListener
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        val startPos = runCatching { map.cameraPosition }.getOrNull() ?: return@addOnCameraMoveStartedListener
                        val startTarget = startPos.target
                        cameraFollowRefs.gestureStartLat = startTarget?.latitude ?: Double.NaN
                        cameraFollowRefs.gestureStartLon = startTarget?.longitude ?: Double.NaN
                        cameraFollowRefs.gestureStartMlZoom = startPos.zoom
                        isUserGestureActive = true
                        isInitialFlyInProgress = false
                        isFollowAnimationInProgress = false
                    }
                }

                map.addOnCameraIdleListener {
                    if (!isMapAlive()) return@addOnCameraIdleListener
                    val pos = runCatching { map.cameraPosition }.getOrNull() ?: return@addOnCameraIdleListener
                    val target = pos.target ?: return@addOnCameraIdleListener
                    if (isUserGestureActive) {
                        isUserGestureActive = false
                        val followedBus = latestSelectedVehicle
                        if (isFollowingSelectedBus && followedBus != null) {
                            val shouldDetach = shouldDetachBusFollowAfterGesture(
                                gestureStartLat = cameraFollowRefs.gestureStartLat,
                                gestureStartLon = cameraFollowRefs.gestureStartLon,
                                gestureStartMlZoom = cameraFollowRefs.gestureStartMlZoom,
                                endLat = target.latitude,
                                endLon = target.longitude,
                                endMlZoom = pos.zoom,
                                busLat = followedBus.latitude,
                                busLon = followedBus.longitude,
                                shiftForBottomSheet = latestShiftCameraForBottomSheet,
                            )
                            if (shouldDetach) {
                                isFollowingSelectedBus = false
                            }
                        }
                        cameraFollowRefs.gestureStartLat = Double.NaN
                        cameraFollowRefs.gestureStartLon = Double.NaN
                        cameraFollowRefs.gestureStartMlZoom = Double.NaN
                    }
                    latestOnCameraChange(
                        CameraState(
                            centerLat = target.latitude,
                            centerLon = target.longitude,
                            zoom = (pos.zoom + ML_ZOOM_OFFSET).coerceIn(10.5, 19.5),
                        ),
                    )
                }

                map.addOnMapClickListener { tapLatLng ->
                    if (!isMapAlive()) return@addOnMapClickListener false
                    val tapScreen = runCatching { map.projection.toScreenLocation(tapLatLng) }.getOrNull()
                        ?: return@addOnMapClickListener false
                    val busHitPx = 44f * density

                    // 1. Prioritize focused external bus tap first, then tracked line buses (44dp touch target)
                    var closestBus: BusVehicle? = null
                    var closestBusDist = Float.MAX_VALUE
                    latestExternalBus?.let { ext ->
                        val (lat, lon, _) = currentPoseForBus(ext)
                        val pt = map.projection.toScreenLocation(LatLng(lat, lon))
                        val d = hypot(pt.x - tapScreen.x, pt.y - tapScreen.y)
                        if (d <= busHitPx) {
                            closestBus = ext
                            closestBusDist = d
                        }
                    }
                    val dirFilter = latestFocusedDirectionFilter
                    for (bus in latestVehicles) {
                        if (dirFilter != null &&
                            bus.vehicleId != latestSelectedVehicleId &&
                            (latestResolvedDirectionById[bus.vehicleId] ?: bus.directionId) != dirFilter
                        ) {
                            continue
                        }
                        val (lat, lon, _) = currentPoseForBus(bus)
                        val pt = map.projection.toScreenLocation(LatLng(lat, lon))
                        val d = hypot(pt.x - tapScreen.x, pt.y - tapScreen.y)
                        if (d <= busHitPx && d < closestBusDist) {
                            closestBusDist = d
                            closestBus = bus
                        }
                    }
                    if (closestBus != null) {
                        latestOnVehicleTap(closestBus)
                        return@addOnMapClickListener true
                    }

                    // 2. Adaptive stop hit-test: favorites, selected stop, and termini are always tappable;
                    //    intermediate stops become tappable from mlZoom >= 10.4 with a tighter radius when zoomed out.
                    if (latestVisibleStops.isNotEmpty() || latestDetourStops.isNotEmpty()) {
                        val currentZoom = map.cameraPosition.zoom
                        val intermediateEligible = currentZoom >= 10.4
                        val normalStopHitPx = (if (currentZoom < 12.0) 24f else 36f) * density
                        val priorityStopHitPx = 36f * density
                        val favPriorityBonusPx = 10f * density

                        var closestStop: TransitStop? = null
                        var bestEffectiveScore = Float.MAX_VALUE
                        var bestRawDist = Float.MAX_VALUE
                        for (stop in latestVisibleStops + latestDetourStops) {
                            val isFav = latestFavoriteStopIds.contains(stop.stopId)
                            val isSelected = stop.stopId == latestSelectedStopId
                            val isTerminus = latestTerminusStopIds.contains(stop.stopId)
                            val isPriorityStop = isFav || isSelected || isTerminus
                            if (!isPriorityStop && !intermediateEligible) continue

                            val hitRadiusPx = if (isPriorityStop) priorityStopHitPx else normalStopHitPx
                            val pt = map.projection.toScreenLocation(LatLng(stop.lat, stop.lon))
                            val d = hypot(pt.x - tapScreen.x, pt.y - tapScreen.y)
                            if (d <= hitRadiusPx) {
                                val effectiveScore = if (isFav) d - favPriorityBonusPx else d
                                if (
                                    effectiveScore < bestEffectiveScore ||
                                    (effectiveScore == bestEffectiveScore && d < bestRawDist)
                                ) {
                                    bestEffectiveScore = effectiveScore
                                    bestRawDist = d
                                    closestStop = stop
                                }
                            }
                        }
                        if (closestStop != null) {
                            latestOnStopTap(closestStop)
                            return@addOnMapClickListener true
                        }
                    }

                    // 3. Empty map tap closes any open inspector/stop sheet
                    latestOnVehicleTap(null)
                    latestOnStopTap(null)
                    true
                }

                if (isMapAlive()) {
                    mapLibreMap = map
                }
            }.onFailure { err ->
                Log.w(MAP_LOG_TAG, "MapLibre init skipped during teardown", err)
            }
        }
    }

    // Load our deterministic, rich Turin vector style with sprites pre-rendered off the main thread
    LaunchedEffect(mapLibreMap, mapStyle) {
        val map = mapLibreMap ?: return@LaunchedEffect
        if (!isMapAlive()) return@LaunchedEffect
        val reqSeq = styleLoadRequestSeq.incrementAndGet()
        activeStyle = null
        latestOnMapReadyChanged(false)
        val paletteAtLoad = latestRouteColorPalette
        val (styleJson, preRenderedLandmarks, preRenderedTransit) = withContext(Dispatchers.Default) {
            Triple(
                TurinVectorStyleBuilder.buildStyleJson(mapStyle),
                getOrCreateLandmarkDotSprites(isDark = mapStyle.isDark, density = density),
                getOrCreateTransitSprites(density = density, palette = paletteAtLoad, isDarkBasemap = mapStyle.isDark),
            )
        }
        val clouds = if (mapStyle == MapStyle.SATELLITE) {
            withContext(Dispatchers.Default) { SatelliteClouds.decode(context.resources) }
        } else {
            null
        }
        if (reqSeq != styleLoadRequestSeq.get() || !isMapAlive()) return@LaunchedEffect
        runCatching {
            map.setStyle(Style.Builder().fromJson(styleJson)) { style ->
                if (reqSeq != styleLoadRequestSeq.get() || !isMapAlive() || !style.isFullyLoaded) return@setStyle
                // On its own: were the clouds to fail, lines and stops must still appear
                clouds?.let { runCatching { SatelliteClouds.install(style, it) } }
                runCatching {
                    val depotsAtLoad = latestDepotZones
                    val showDepotsAtLoad = latestShowDepotsOnMap
                    val patternsAtLoad = latestRoutePatterns
                    val colorByDirAtLoad = latestColorByDirection
                    val showRouteAtLoad = latestShowRouteLine
                    val highlightedDirAtLoad = latestHighlightedMainDirectionId
                    val hasExtFocusAtLoad = latestHasExternalRouteFocus
                    val extBusAtLoad = latestExternalBus
                    val extPatternsAtLoad = latestFocusedExternalRoutePatterns
                    val stopsAtLoad = latestVisibleStops
                    val favStopIdsAtLoad = latestFavoriteStopIds
                    val selStopIdAtLoad = latestSelectedStopId
                    val showStopsAtLoad = latestShowStopsOnMap
                    val userLocAtLoad = latestUserLocation
                    val hasActiveFocusNow = (showRouteAtLoad && patternsAtLoad.isNotEmpty()) ||
                        latestSelectedVehicleId != null ||
                        hasExtFocusAtLoad

                    installGttDepotsLayer(
                        style = style,
                        isDarkBasemap = mapStyle.isDark,
                        density = density,
                        depots = depotsAtLoad,
                    )
                    setGttDepotsVisibility(style, visible = showDepotsAtLoad)
                    installMajorLandmarksLayer(style, mapStyle, density, preRenderedLandmarks = preRenderedLandmarks)
                    setMapDecorationsFocusMode(style = style, isFocused = hasActiveFocusNow)
                    registerTransitSprites(
                        style = style,
                        density = density,
                        palette = paletteAtLoad,
                        isDarkBasemap = mapStyle.isDark,
                        preRendered = preRenderedTransit,
                    )
                    installTransitLayers(style, isDarkBasemap = mapStyle.isDark, palette = paletteAtLoad)

                    // Synchronously hydrate all sources & visibilities BEFORE exposing the ready map
                    val routeVis = if (showRouteAtLoad) Property.VISIBLE else Property.NONE
                    style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.ROUTE_SOURCE)?.setGeoJson(
                        buildRoutesFeatureCollection(
                            routePatterns = patternsAtLoad,
                            colorByDirection = colorByDirAtLoad,
                            highlightedDirectionId = highlightedDirAtLoad,
                            dimAll = hasExtFocusAtLoad,
                        ),
                    )
                    style.getLayer(MapLibreTransitIds.ROUTE_CASING_LAYER)?.setProperties(PropertyFactory.visibility(routeVis))
                    style.getLayer(MapLibreTransitIds.ROUTE_GLOW_LAYER)?.setProperties(PropertyFactory.visibility(routeVis))
                    style.getLayer(MapLibreTransitIds.ROUTE_CORE_LAYER)?.setProperties(PropertyFactory.visibility(routeVis))
                    style.getLayer(MapLibreTransitIds.ROUTE_ARROWS_LAYER)?.setProperties(PropertyFactory.visibility(routeVis))

                    style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE)?.setGeoJson(
                        buildExternalRouteFeatureCollection(extBusAtLoad, extPatternsAtLoad),
                    )
                    val extVis = if (extBusAtLoad != null && extPatternsAtLoad.isNotEmpty()) Property.VISIBLE else Property.NONE
                    style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CASING_LAYER)?.setProperties(PropertyFactory.visibility(extVis))
                    style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_GLOW_LAYER)?.setProperties(PropertyFactory.visibility(extVis))
                    style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CORE_LAYER)?.setProperties(PropertyFactory.visibility(extVis))

                    style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.STOPS_SOURCE)?.setGeoJson(
                        buildStopsFeatureCollection(
                            stops = stopsAtLoad,
                            routePatterns = patternsAtLoad,
                            favoriteStopIds = favStopIdsAtLoad,
                            selectedStopId = selStopIdAtLoad,
                            colorByDirection = colorByDirAtLoad,
                            highlightedDirectionId = highlightedDirAtLoad,
                            dimAll = hasExtFocusAtLoad,
                        ),
                    )
                    val stopsVis = if (showStopsAtLoad || selStopIdAtLoad != null) {
                        Property.VISIBLE
                    } else {
                        Property.NONE
                    }
                    style.getLayer(MapLibreTransitIds.STOPS_HALO_LAYER)?.setProperties(PropertyFactory.visibility(stopsVis))
                    style.getLayer(MapLibreTransitIds.STOPS_DOT_LAYER)?.setProperties(PropertyFactory.visibility(stopsVis))
                    style.getLayer(MapLibreTransitIds.STOPS_FAV_STAR_LAYER)?.setProperties(PropertyFactory.visibility(stopsVis))
                    style.getLayer(MapLibreTransitIds.STOPS_SELECTED_LABEL_LAYER)?.setProperties(PropertyFactory.visibility(stopsVis))

                    style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.USER_SOURCE)?.setGeoJson(
                        if (userLocAtLoad != null) {
                            FeatureCollection.fromFeature(
                                Feature.fromGeometry(Point.fromLngLat(userLocAtLoad.lon, userLocAtLoad.lat)),
                            )
                        } else {
                            FeatureCollection.fromFeatures(emptyArray())
                        },
                    )

                    pushLineBusesToStyle(style, busMotionProgress.value)
                    pushExternalBusToStyle(style, busMotionProgress.value)

                    styleHydrationRef.snapshot = StyleInitialHydration(
                        style = style,
                        depots = depotsAtLoad,
                        showDepotsOnMap = showDepotsAtLoad,
                        hasActiveFocus = hasActiveFocusNow,
                        routeColorPalette = paletteAtLoad,
                        isDarkBasemap = mapStyle.isDark,
                        routePatterns = patternsAtLoad,
                        colorByDirection = colorByDirAtLoad,
                        showRouteLine = showRouteAtLoad,
                        highlightedMainDirectionId = highlightedDirAtLoad,
                        hasExternalRouteFocus = hasExtFocusAtLoad,
                        activeExternalBus = extBusAtLoad,
                        focusedExternalRoutePatterns = extPatternsAtLoad,
                        visibleStops = stopsAtLoad,
                        favoriteStopIds = favStopIdsAtLoad,
                        selectedStopId = selStopIdAtLoad,
                        showStopsOnMap = showStopsAtLoad,
                        userLocation = userLocAtLoad,
                    )
                }.onFailure { err ->
                    Log.e(MAP_LOG_TAG, "Failed setting up transit layers", err)
                    CrashDiagnosticsStore.recordBreadcrumb("MAP_STYLE_ERR", "${err.javaClass.simpleName}: ${err.message}", flushSoon = true)
                }
                if (reqSeq != styleLoadRequestSeq.get() || !isMapAlive() || !style.isFullyLoaded) return@setStyle
                activeStyle = style
                styleReadyTick++
                CrashDiagnosticsStore.updateRuntimeState(mapReady = true)
                CrashDiagnosticsStore.recordBreadcrumb("MAP_STYLE_OK", "style=${mapStyle.id} pat=${latestRoutePatterns.size} bus=${latestVehicles.size}")
            }
        }.onFailure { err ->
            Log.w(MAP_LOG_TAG, "MapLibre setStyle skipped during teardown", err)
        }
    }

    // Ready means seen: a loaded style still has no streets, and the loading card used to leave on an empty map. Without network the
    // tiles never come, so the wait is short.
    LaunchedEffect(activeStyle) {
        if (activeStyle == null) return@LaunchedEffect
        withTimeoutOrNull(MAX_WAIT_FOR_DRAWN_MAP_MS) { mapView.awaitDrawnMap() }
        latestOnMapReadyChanged(true)
    }

    // Arm camera-follow when a bus is selected and detach cleanly as soon as the popup closes
    LaunchedEffect(selectedVehicleId) {
        if (selectedVehicleId != lastTrackedSelectionId) {
            lastTrackedSelectionId = selectedVehicleId
            isFollowingSelectedBus = selectedVehicleId != null
            cameraFollowRefs.lastFollowedVehicleId = selectedVehicleId
            cameraFollowRefs.lastFollowedLat = Double.NaN
            cameraFollowRefs.lastFollowedLon = Double.NaN
            if (selectedVehicleId == null && isFollowAnimationInProgress) {
                if (isMapAlive()) {
                    runCatching { mapLibreMap?.cancelTransitions() }
                }
                isFollowAnimationInProgress = false
            }
        }
    }

    LaunchedEffect(isFollowingSelectedBus) {
        latestOnBusFollowStateChange(isFollowingSelectedBus)
    }

    // Clear transient gesture/flight flags if the map pauses (e.g. backgrounding or overlay sheet)
    LaunchedEffect(isMapResumed) {
        if (!isMapResumed) {
            isUserGestureActive = false
            isInitialFlyInProgress = false
            isFollowAnimationInProgress = false
        }
    }

    // Smooth GPU camera flight when centering on GPS, a bus, a favorite stop, or a newly selected line
    LaunchedEffect(mapLibreMap, hasViewportLayout, isMapResumed, cameraFlyRequest?.id) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val req = cameraFlyRequest ?: return@LaunchedEffect
        if (!isMapAlive()) return@LaunchedEffect
        if (!hasViewportLayout) return@LaunchedEffect
        if (!req.instant && !isMapResumed) return@LaunchedEffect

        // Re-arm follow when explicitly flying to the selected bus; detach if flying elsewhere (GPS / Fit Route)
        val selBus = latestSelectedVehicle
        if (selBus != null) {
            val targetsBus = isCameraFlyTargetingVehicle(
                targetLat = req.target.centerLat,
                targetLon = req.target.centerLon,
                busLat = selBus.latitude,
                busLon = selBus.longitude,
            )
            isFollowingSelectedBus = targetsBus
            if (targetsBus) {
                cameraFollowRefs.lastFollowedVehicleId = selBus.vehicleId
                cameraFollowRefs.lastFollowedLat = selBus.latitude
                cameraFollowRefs.lastFollowedLon = selBus.longitude
            }
        }

        val mlZoom = (req.target.zoom - ML_ZOOM_OFFSET).coerceIn(MIN_ML_ZOOM, MAX_ML_ZOOM)
        val hasBottomCard = shiftCameraForBottomSheet && (selectedVehicleId != null || selectedStopId != null)
        val adjustedLat = computeBottomSheetAdjustedLat(
            lat = req.target.centerLat,
            mlZoom = mlZoom,
            shiftForBottomSheet = hasBottomCard,
        )
        val targetPos = CameraPosition.Builder()
            .target(LatLng(adjustedLat, req.target.centerLon))
            .zoom(mlZoom)
            .tilt(0.0)
            .bearing(0.0)
            .build()
        val current = runCatching { map.cameraPosition }.getOrNull() ?: return@LaunchedEffect
        val currentTarget = current.target
        if (currentTarget != null &&
            abs(currentTarget.latitude - adjustedLat) < 1e-6 &&
            abs(currentTarget.longitude - req.target.centerLon) < 1e-6 &&
            abs(current.zoom - targetPos.zoom) < 0.02
        ) {
            isInitialFlyInProgress = false
            isFollowAnimationInProgress = false
            latestOnCameraFlyConsumed(req.id)
            return@LaunchedEffect
        }
        if (!isMapAlive()) return@LaunchedEffect
        runCatching {
            map.cancelTransitions()
            isFollowAnimationInProgress = false
            if (req.instant) {
                isInitialFlyInProgress = false
                map.moveCamera(CameraUpdateFactory.newCameraPosition(targetPos))
            } else {
                val flyToken = ++cameraFollowRefs.activeInitialFlyToken
                isInitialFlyInProgress = true
                val durationMs = if (selectedVehicleId != null || selectedStopId != null) 540 else 820
                map.animateCamera(
                    CameraUpdateFactory.newCameraPosition(targetPos),
                    durationMs,
                    object : MapLibreMap.CancelableCallback {
                        override fun onCancel() {
                            if (cameraFollowRefs.activeInitialFlyToken == flyToken) {
                                isInitialFlyInProgress = false
                            }
                        }

                        override fun onFinish() {
                            if (cameraFollowRefs.activeInitialFlyToken == flyToken) {
                                isInitialFlyInProgress = false
                            }
                        }
                    },
                )
            }
        }.onFailure {
            isInitialFlyInProgress = false
            isFollowAnimationInProgress = false
        }
        latestOnCameraFlyConsumed(req.id)
    }

    MapFollowSelectedBusEffect(
        mapLibreMap = mapLibreMap,
        hasViewportLayout = hasViewportLayout,
        isMapResumed = isMapResumed,
        selectedVehicle = selectedVehicle,
        isFollowingSelectedBus = isFollowingSelectedBus,
        isUserGestureActive = isUserGestureActive,
        isInitialFlyInProgress = isInitialFlyInProgress,
        shiftCameraForBottomSheet = shiftCameraForBottomSheet,
        cameraFollowRefs = cameraFollowRefs,
        isMapAlive = isMapAlive,
        onFollowAnimationChanged = { isFollowAnimationInProgress = it },
    )

    DetourLayerEffect(
        activeStyle = activeStyle,
        styleReadyTick = styleReadyTick,
        detours = mapDetours,
        bothDirections = routePatterns.distinctBy { it.directionId }.size > 1,
        highlightedDirectionId = highlightedMainDirectionId,
        dimAll = hasExternalRouteFocus,
        showStops = showStopsOnMap,
        colorByDirection = colorByDirection,
        selectedStopId = selectedStopId,
        isMapAlive = isMapAlive,
    )

    MapLayerAndBusMotionEffects(
        activeStyle = activeStyle,
        styleReadyTick = styleReadyTick,
        styleHydrationRef = styleHydrationRef,
        density = density,
        depotZones = depotZones,
        showDepotsOnMap = showDepotsOnMap,
        routeColorPalette = routeColorPalette,
        isDarkBasemap = mapStyle.isDark,
        routePatterns = routePatterns,
        colorByDirection = colorByDirection,
        showRouteLine = showRouteLine,
        highlightedMainDirectionId = highlightedMainDirectionId,
        hasExternalRouteFocus = hasExternalRouteFocus,
        activeExternalBus = activeExternalBus,
        focusedExternalRoutePatterns = focusedExternalRoutePatterns,
        visibleStops = visibleStops,
        favoriteStopIds = favoriteStopIds,
        selectedStop = selectedStop,
        selectedStopId = selectedStopId,
        showStopsOnMap = showStopsOnMap,
        userLocation = userLocation,
        isForegroundActive = isForegroundActive,
        showStartupOverlay = showStartupOverlay,
        isReducedMotion = isReducedMotion,
        allAnimatableVehicles = allAnimatableVehicles,
        vehicles = vehicles,
        selectedVehicleId = selectedVehicleId,
        busVisualHealthById = busVisualHealthById,
        resolvedDirectionById = resolvedDirectionById,
        displayBearingById = displayBearingById,
        showVehicleLabels = showVehicleLabels,
        crowdedVehicleIds = crowdedVehicleIds,
        focusedDirectionFilter = focusedDirectionFilter,
        latestExternalBus = latestExternalBus,
        fromPoseById = fromPoseById,
        toPoseById = toPoseById,
        busMotionProgress = busMotionProgress,
        isMapAlive = isMapAlive,
        currentPoseForBus = { bus -> currentPoseForBus(bus) },
        pushLineBuses = { style, t -> pushLineBusesToStyle(style, t) },
        pushExternalBus = { style, t -> pushExternalBusToStyle(style, t) },
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(containerBg)
            .testTag("interactive_turin_map")
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    hasViewportLayout = true
                    val safeDensity = density.coerceAtLeast(1f)
                    val widthDp = (size.width / safeDensity).roundToInt().coerceAtLeast(1)
                    val heightDp = (size.height / safeDensity).roundToInt().coerceAtLeast(1)
                    onViewportSizeChange(widthDp, heightDp)
                }
            },
    ) {
        AndroidView(
            factory = { mapView },
            onRelease = { lifecycleController.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
