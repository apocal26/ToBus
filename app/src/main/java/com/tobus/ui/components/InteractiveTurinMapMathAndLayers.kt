package com.tobus.ui.components

import android.os.SystemClock
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.GttDepot
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import com.tobus.ui.viewmodel.UserLocationState
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import android.content.Context
import androidx.compose.animation.core.AnimationVector1D

/**
 * MapLibre GL uses 512px vector tiles, whereas WebMercator/CameraState uses 256px scale:
 * MapLibre zoom == WebMercator zoom - 1.0.
 */
internal const val ML_ZOOM_OFFSET = 1.0
internal const val MIN_ML_ZOOM = 9.5
internal const val MAX_ML_ZOOM = 18.5
internal const val MAP_LOG_TAG = "ToBusMapLibre"

private const val BOTTOM_SHEET_CAMERA_OFFSET_DP = 88.0
private const val FOLLOW_DETACH_PAN_THRESHOLD_DP = 84.0
private const val FOLLOW_ZOOM_KEEP_MAX_PAN_DP = 140.0
private const val FOLLOW_SIGNIFICANT_ZOOM_DELTA = 0.20
private const val FOLLOW_FLY_MATCH_RADIUS_METERS = 120.0

internal data class AnimatedBusPose(
    val lat: Double,
    val lon: Double,
    val bearing: Float?,
)

/**
 * What a map source is showing, to leave the map alone when an update changes nothing: a new position every couple of
 * seconds, often of a stopped bus, reaches the map from two effects, and each time MapLibre draws about 20 frames.
 */
internal class LastDrawn {
    private var source: Any? = null
    private var data: Any? = null

    /** True, and remembers [newData], unless [target] already shows it. A reloaded style has new, empty sources. */
    fun isNew(target: Any, newData: Any): Boolean {
        if (source === target && data == newData) return false
        source = target
        data = newData
        return true
    }
}

internal class CameraFollowRefs {
    var activeInitialFlyToken: Long = 0L
    var activeFollowAnimToken: Long = 0L
    var gestureStartLat: Double = Double.NaN
    var gestureStartLon: Double = Double.NaN
    var gestureStartMlZoom: Double = Double.NaN
    var lastFollowedVehicleId: String? = null
    var lastFollowedLat: Double = Double.NaN
    var lastFollowedLon: Double = Double.NaN
}

@Immutable
internal data class BusMapVisualHealth(
    val isInDepot: Boolean,
    val isStaleGps: Boolean,
    val isStuck: Boolean,
    val showBlockedWarningOnMap: Boolean,
    val isOffRoute: Boolean,
    val isAtTerminus: Boolean,
)

internal fun lerpAngleDeg(from: Float?, to: Float?, t: Float): Float? {
    if (to == null) return from
    if (from == null) return to
    val delta = (((to - from + 540f) % 360f) - 180f)
    return (from + delta * t + 360f) % 360f
}

/**
 * When a bottom glass inspector/stop sheet is open on compact screens, shifts the camera target
 * gently south so the focused bus/stop stays centered in the visible map viewport above the card.
 */
internal fun computeBottomSheetAdjustedLat(
    lat: Double,
    mlZoom: Double,
    shiftForBottomSheet: Boolean,
): Double {
    if (!shiftForBottomSheet) return lat
    val worldDp = 512.0 * 2.0.pow(mlZoom)
    val degLatPerDp = (360.0 / worldDp) * cos(Math.toRadians(lat))
    return (lat - BOTTOM_SHEET_CAMERA_OFFSET_DP * degLatPerDp).coerceIn(-85.0, 85.0)
}

internal fun computeScreenDisplacementDp(
    lat1: Double,
    lon1: Double,
    lat2: Double,
    lon2: Double,
    mlZoom: Double,
): Double {
    val worldDp = 512.0 * 2.0.pow(mlZoom)
    val cosLat = cos(Math.toRadians((lat1 + lat2) * 0.5)).coerceAtLeast(0.01)
    val dLonDp = (lon2 - lon1) * (worldDp / 360.0)
    val dLatDp = (lat2 - lat1) * (worldDp / (360.0 * cosLat))
    return hypot(dLonDp, dLatDp)
}

/**
 * Distinguishes pinch/double-tap zooming (keep following at the new zoom level) from deliberate
 * manual panning away from the followed bus (detach follow so the camera never fights the user).
 */
internal fun shouldDetachBusFollowAfterGesture(
    gestureStartLat: Double,
    gestureStartLon: Double,
    gestureStartMlZoom: Double,
    endLat: Double,
    endLon: Double,
    endMlZoom: Double,
    busLat: Double,
    busLon: Double,
    shiftForBottomSheet: Boolean,
): Boolean {
    if (!gestureStartLat.isNaN() && !gestureStartLon.isNaN() && !gestureStartMlZoom.isNaN()) {
        val zoomDelta = abs(endMlZoom - gestureStartMlZoom)
        val panFromStartDp = computeScreenDisplacementDp(
            lat1 = gestureStartLat,
            lon1 = gestureStartLon,
            lat2 = endLat,
            lon2 = endLon,
            mlZoom = minOf(gestureStartMlZoom, endMlZoom),
        )
        if (zoomDelta >= FOLLOW_SIGNIFICANT_ZOOM_DELTA && panFromStartDp < FOLLOW_ZOOM_KEEP_MAX_PAN_DP) {
            return false
        }
    }
    val expectedBusAnchorLat = computeBottomSheetAdjustedLat(busLat, endMlZoom, shiftForBottomSheet)
    val offsetFromBusAnchorDp = computeScreenDisplacementDp(
        lat1 = expectedBusAnchorLat,
        lon1 = busLon,
        lat2 = endLat,
        lon2 = endLon,
        mlZoom = endMlZoom,
    )
    return offsetFromBusAnchorDp > FOLLOW_DETACH_PAN_THRESHOLD_DP
}

internal fun isCameraFlyTargetingVehicle(
    targetLat: Double,
    targetLon: Double,
    busLat: Double,
    busLon: Double,
): Boolean = GttFleetAnalyzer.haversineMeters(targetLat, targetLon, busLat, busLon) <= FOLLOW_FLY_MATCH_RADIUS_METERS

internal interface MapViewLifecycleDelegate {
    fun onCreate()
    fun onStart()
    fun onResume()
    fun onPause()
    fun onStop()
    fun onDestroy()
    fun onBeforeDestroy() {}
}

/**
 * Strictly-ordered, idempotent lifecycle state machine for [MapView].
 *
 * Prevents out-of-order native OpenGL/TextureView calls during rapid open/close sequences:
 * - Never invokes `onResume()` while stopped or destroyed.
 * - Always unwinds `onPause()` before `onStop()`, and `onPause()` -> `onStop()` before `onDestroy()`.
 * - Makes `destroy()` terminal and idempotent across `ON_DESTROY`, `DisposableEffect.onDispose`,
 *   and `AndroidView.onRelease`.
 */
internal class MapViewLifecycleController(
    private val delegate: MapViewLifecycleDelegate,
    private val onResumedStateChanged: (Boolean) -> Unit = {},
) {
    private var created = false
    private var started = false
    private var resumed = false
    private var lifecycleResumed = false
    private var foregroundActive = false

    @Volatile
    var isDestroyed: Boolean = false
        private set

    fun syncTo(state: Lifecycle.State, foreground: Boolean) {
        if (isDestroyed) return
        foregroundActive = foreground
        if (state == Lifecycle.State.DESTROYED) {
            destroy()
            return
        }
        if (state.isAtLeast(Lifecycle.State.CREATED) && !created) {
            delegate.onCreate()
            created = true
        }
        if (state.isAtLeast(Lifecycle.State.STARTED) && !started) {
            delegate.onStart()
            started = true
        }
        lifecycleResumed = state.isAtLeast(Lifecycle.State.RESUMED)
        reconcileResumed()
    }

    fun onLifecycleEvent(event: Lifecycle.Event) {
        if (isDestroyed) return
        when (event) {
            Lifecycle.Event.ON_CREATE -> {
                if (!created) {
                    delegate.onCreate()
                    created = true
                }
            }
            Lifecycle.Event.ON_START -> {
                if (!created) {
                    delegate.onCreate()
                    created = true
                }
                if (!started) {
                    delegate.onStart()
                    started = true
                }
            }
            Lifecycle.Event.ON_RESUME -> {
                if (!created) {
                    delegate.onCreate()
                    created = true
                }
                if (!started) {
                    delegate.onStart()
                    started = true
                }
                lifecycleResumed = true
                reconcileResumed()
            }
            Lifecycle.Event.ON_PAUSE -> {
                lifecycleResumed = false
                reconcileResumed()
            }
            Lifecycle.Event.ON_STOP -> {
                lifecycleResumed = false
                reconcileResumed()
                if (started) {
                    delegate.onStop()
                    started = false
                }
            }
            Lifecycle.Event.ON_DESTROY -> {
                destroy()
            }
            else -> Unit
        }
    }

    fun setForegroundActive(active: Boolean, currentLifecycleState: Lifecycle.State? = null) {
        if (isDestroyed) return
        if (currentLifecycleState == Lifecycle.State.DESTROYED) {
            destroy()
            return
        }
        foregroundActive = active
        if (currentLifecycleState != null) {
            lifecycleResumed = currentLifecycleState.isAtLeast(Lifecycle.State.RESUMED)
        }
        reconcileResumed()
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        lifecycleResumed = false
        foregroundActive = false
        runCatching { delegate.onBeforeDestroy() }
        if (resumed) {
            resumed = false
            onResumedStateChanged(false)
            runCatching { delegate.onPause() }
        }
        if (started) {
            started = false
            runCatching { delegate.onStop() }
        }
        created = false
        runCatching { delegate.onDestroy() }
    }

    private fun reconcileResumed() {
        if (isDestroyed) return
        val shouldBeResumed = created && started && lifecycleResumed && foregroundActive
        if (shouldBeResumed && !resumed) {
            delegate.onResume()
            resumed = true
            onResumedStateChanged(true)
        } else if (!shouldBeResumed && resumed) {
            resumed = false
            onResumedStateChanged(false)
            delegate.onPause()
        }
    }
}

internal const val MAX_WAIT_FOR_DRAWN_MAP_MS = 1_200L

/** Returns once MapLibre has drawn the map with all its tiles. */
internal suspend fun MapView.awaitDrawnMap() = suspendCancellableCoroutine { waiting ->
    val listener = object : MapView.OnDidFinishRenderingMapListener {
        override fun onDidFinishRenderingMap(fully: Boolean) {
            if (!fully || !waiting.isActive) return
            removeOnDidFinishRenderingMapListener(this)
            waiting.resume(Unit)
        }
    }
    addOnDidFinishRenderingMapListener(listener)
    waiting.invokeOnCancellation { post { if (!isDestroyed) removeOnDidFinishRenderingMapListener(listener) } }
}

internal fun createTurinMapView(
    context: Context,
    camera: CameraState,
    loadColor: Int,
): MapView {
    val initialCameraPos = CameraPosition.Builder()
        .target(LatLng(camera.centerLat, camera.centerLon))
        .zoom((camera.zoom - ML_ZOOM_OFFSET).coerceIn(MIN_ML_ZOOM, MAX_ML_ZOOM))
        .tilt(0.0)
        .bearing(0.0)
        .build()
    val options = MapLibreMapOptions.createFromAttributes(context, null)
        .textureMode(true)
        // MapLibre covers the map with cream until its first frame: with the dark map it was a flash at every start
        .foregroundLoadColor(loadColor)
        .camera(initialCameraPos)
        .compassEnabled(false)
        .rotateGesturesEnabled(false)
        .tiltGesturesEnabled(false)
        .logoEnabled(false)
        .attributionEnabled(false)

    return MapView(context, options).apply {
        id = View.generateViewId()
    }
}

@Composable
internal fun MapFollowSelectedBusEffect(
    mapLibreMap: MapLibreMap?,
    hasViewportLayout: Boolean,
    isMapResumed: Boolean,
    selectedVehicle: BusVehicle?,
    isFollowingSelectedBus: Boolean,
    isUserGestureActive: Boolean,
    isInitialFlyInProgress: Boolean,
    shiftCameraForBottomSheet: Boolean,
    cameraFollowRefs: CameraFollowRefs,
    isMapAlive: () -> Boolean = { true },
    onFollowAnimationChanged: (Boolean) -> Unit,
) {
    // Automatically follow the selected bus smoothly as its live coordinates update,
    // preserving the user's current zoom level and keeping the bus framed above the bottom card.
    LaunchedEffect(
        mapLibreMap,
        hasViewportLayout,
        isMapResumed,
        selectedVehicle?.vehicleId,
        selectedVehicle?.latitude,
        selectedVehicle?.longitude,
        isFollowingSelectedBus,
        isUserGestureActive,
        isInitialFlyInProgress,
        shiftCameraForBottomSheet,
    ) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val bus = selectedVehicle ?: return@LaunchedEffect
        if (!isMapAlive()) return@LaunchedEffect
        if (!isFollowingSelectedBus || isUserGestureActive || isInitialFlyInProgress) return@LaunchedEffect
        if (!hasViewportLayout || !isMapResumed) return@LaunchedEffect

        val currentCam = runCatching { map.cameraPosition }.getOrNull() ?: return@LaunchedEffect
        val currentTarget = currentCam.target ?: return@LaunchedEffect
        val targetLat = computeBottomSheetAdjustedLat(
            lat = bus.latitude,
            mlZoom = currentCam.zoom,
            shiftForBottomSheet = shiftCameraForBottomSheet,
        )
        val targetLon = bus.longitude
        val deltaM = GttFleetAnalyzer.haversineMeters(
            currentTarget.latitude,
            currentTarget.longitude,
            targetLat,
            targetLon,
        )
        val busPositionChanged = cameraFollowRefs.lastFollowedVehicleId != bus.vehicleId ||
            cameraFollowRefs.lastFollowedLat.isNaN() ||
            GttFleetAnalyzer.haversineMeters(
                cameraFollowRefs.lastFollowedLat,
                cameraFollowRefs.lastFollowedLon,
                bus.latitude,
                bus.longitude,
            ) >= 1.5

        cameraFollowRefs.lastFollowedVehicleId = bus.vehicleId
        cameraFollowRefs.lastFollowedLat = bus.latitude
        cameraFollowRefs.lastFollowedLon = bus.longitude

        if (deltaM < 1.5) return@LaunchedEffect

        val followToken = ++cameraFollowRefs.activeFollowAnimToken
        onFollowAnimationChanged(true)
        // Synchronize camera glide with the 1000ms bus-marker interpolation when the bus moves;
        // use a snappier re-center after a pinch-zoom adjustment.
        val durationMs = when {
            !busPositionChanged -> 420
            deltaM <= 650.0 -> 950
            else -> 600
        }
        if (!isMapAlive()) return@LaunchedEffect
        runCatching {
            map.animateCamera(
                CameraUpdateFactory.newLatLng(LatLng(targetLat, targetLon)),
                durationMs,
                object : MapLibreMap.CancelableCallback {
                    override fun onCancel() {
                        if (cameraFollowRefs.activeFollowAnimToken == followToken) {
                            onFollowAnimationChanged(false)
                        }
                    }

                    override fun onFinish() {
                        if (cameraFollowRefs.activeFollowAnimToken == followToken) {
                            onFollowAnimationChanged(false)
                        }
                    }
                },
            )
        }.onFailure {
            if (cameraFollowRefs.activeFollowAnimToken == followToken) {
                onFollowAnimationChanged(false)
            }
        }
    }
}

internal class StyleInitialHydration(
    val style: Style,
    val depots: List<GttDepot>,
    val showDepotsOnMap: Boolean,
    val hasActiveFocus: Boolean,
    val routeColorPalette: RouteColorPalette,
    val isDarkBasemap: Boolean,
    val routePatterns: List<RoutePattern>,
    val colorByDirection: Boolean,
    val showRouteLine: Boolean,
    val highlightedMainDirectionId: Int?,
    val hasExternalRouteFocus: Boolean,
    val activeExternalBus: BusVehicle?,
    val focusedExternalRoutePatterns: List<RoutePattern>,
    val visibleStops: List<TransitStop>,
    val favoriteStopIds: Set<String>,
    val selectedStopId: String?,
    val showStopsOnMap: Boolean,
    val userLocation: UserLocationState?,
) {
    var depotsConsumed = false
    var focusConsumed = false
    var paletteConsumed = false
    var routesConsumed = false
    var externalRouteConsumed = false
    var stopsConsumed = false
    var userLocConsumed = false
}

internal class StyleInitialHydrationRef {
    var snapshot: StyleInitialHydration? = null
}

@Composable
internal fun MapLayerAndBusMotionEffects(
    activeStyle: Style?,
    styleReadyTick: Int,
    styleHydrationRef: StyleInitialHydrationRef? = null,
    density: Float,
    depotZones: List<GttDepot>,
    showDepotsOnMap: Boolean,
    routeColorPalette: RouteColorPalette,
    isDarkBasemap: Boolean,
    routePatterns: List<RoutePattern>,
    colorByDirection: Boolean,
    showRouteLine: Boolean,
    highlightedMainDirectionId: Int?,
    hasExternalRouteFocus: Boolean,
    activeExternalBus: BusVehicle?,
    focusedExternalRoutePatterns: List<RoutePattern>,
    visibleStops: List<TransitStop>,
    favoriteStopIds: Set<String>,
    selectedStop: TransitStop?,
    selectedStopId: String?,
    showStopsOnMap: Boolean,
    userLocation: UserLocationState?,
    isForegroundActive: Boolean,
    showStartupOverlay: Boolean,
    isReducedMotion: Boolean,
    allAnimatableVehicles: List<BusVehicle>,
    vehicles: List<BusVehicle>,
    selectedVehicleId: String?,
    busVisualHealthById: Map<String, BusMapVisualHealth>,
    resolvedDirectionById: Map<String, Int?>,
    displayBearingById: Map<String, Float?>,
    showVehicleLabels: Boolean,
    crowdedVehicleIds: Set<String> = emptySet(),
    focusedDirectionFilter: Int?,
    latestExternalBus: BusVehicle?,
    fromPoseById: MutableMap<String, AnimatedBusPose>,
    toPoseById: MutableMap<String, AnimatedBusPose>,
    busMotionProgress: Animatable<Float, AnimationVector1D>,
    isMapAlive: () -> Boolean = { true },
    currentPoseForBus: (BusVehicle) -> Triple<Double, Double, Float?>,
    pushLineBuses: (Style, Float) -> Unit,
    pushExternalBus: (Style, Float) -> Unit,
) {
    // Update verified OSM GTT depot polygons, labels, and visibility reactively
    LaunchedEffect(activeStyle, styleReadyTick, depotZones, showDepotsOnMap) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.depotsConsumed) {
            hydrated.depotsConsumed = true
            if (hydrated.depots == depotZones && hydrated.showDepotsOnMap == showDepotsOnMap) return@LaunchedEffect
        }
        runCatching {
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DEPOTS_SOURCE)
                ?.setGeoJson(buildGttDepotsPolygonCollection(depotZones))
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DEPOTS_LABELS_SOURCE)
                ?.setGeoJson(buildGttDepotsLabelCollection(depotZones))
            setGttDepotsVisibility(style, visible = showDepotsOnMap)
        }
    }

    // Automatically quiet decorative landmarks while inspecting a line or vehicle
    val hasActiveFocus = (showRouteLine && routePatterns.isNotEmpty()) ||
        selectedVehicleId != null ||
        hasExternalRouteFocus
    LaunchedEffect(activeStyle, styleReadyTick, hasActiveFocus) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.focusConsumed) {
            hydrated.focusConsumed = true
            if (hydrated.hasActiveFocus == hasActiveFocus) return@LaunchedEffect
        }
        runCatching {
            setMapDecorationsFocusMode(
                style = style,
                isFocused = hasActiveFocus,
            )
        }
    }

    // Live route & bus color palette update (zero-flicker, no style reload needed)
    LaunchedEffect(activeStyle, styleReadyTick, routeColorPalette, isDarkBasemap) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.paletteConsumed) {
            hydrated.paletteConsumed = true
            if (hydrated.routeColorPalette == routeColorPalette && hydrated.isDarkBasemap == isDarkBasemap) {
                return@LaunchedEffect
            }
        }
        val sprites = withContext(Dispatchers.Default) {
            getOrCreateTransitSprites(density = density, palette = routeColorPalette, isDarkBasemap = isDarkBasemap)
        }
        if (isMapAlive() && style.isFullyLoaded) {
            runCatching {
                applyTransitPaletteToStyle(
                    style = style,
                    density = density,
                    palette = routeColorPalette,
                    isDarkBasemap = isDarkBasemap,
                    preRenderedSprites = sprites,
                )
            }
        }
    }

    // Update Route Polylines & visibility (highlighting selected bus direction or dimming when inspecting external bus)
    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        routePatterns,
        colorByDirection,
        showRouteLine,
        highlightedMainDirectionId,
        hasExternalRouteFocus,
    ) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.routesConsumed) {
            hydrated.routesConsumed = true
            if (hydrated.routePatterns == routePatterns &&
                hydrated.colorByDirection == colorByDirection &&
                hydrated.showRouteLine == showRouteLine &&
                hydrated.highlightedMainDirectionId == highlightedMainDirectionId &&
                hydrated.hasExternalRouteFocus == hasExternalRouteFocus
            ) {
                return@LaunchedEffect
            }
        }
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.ROUTE_SOURCE)
            source?.setGeoJson(
                buildRoutesFeatureCollection(
                    routePatterns = routePatterns,
                    colorByDirection = colorByDirection,
                    highlightedDirectionId = highlightedMainDirectionId,
                    dimAll = hasExternalRouteFocus,
                ),
            )

            val vis = if (showRouteLine) Property.VISIBLE else Property.NONE
            style.getLayer(MapLibreTransitIds.ROUTE_CASING_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.ROUTE_GLOW_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.ROUTE_CORE_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.ROUTE_ARROWS_LAYER)?.setProperties(PropertyFactory.visibility(vis))
        }
    }

    // Update Focused External Bus Route Overlay (e.g. showing Line 55's exact path when focusing a Line 55 bus)
    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        activeExternalBus,
        focusedExternalRoutePatterns,
    ) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.externalRouteConsumed) {
            hydrated.externalRouteConsumed = true
            if (hydrated.activeExternalBus == activeExternalBus &&
                hydrated.focusedExternalRoutePatterns == focusedExternalRoutePatterns
            ) {
                return@LaunchedEffect
            }
        }
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE)
            val fc = buildExternalRouteFeatureCollection(activeExternalBus, focusedExternalRoutePatterns)
            source?.setGeoJson(fc)

            val vis = if (activeExternalBus != null && focusedExternalRoutePatterns.isNotEmpty()) {
                Property.VISIBLE
            } else {
                Property.NONE
            }
            style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CASING_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_GLOW_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CORE_LAYER)?.setProperties(PropertyFactory.visibility(vis))
        }
    }

    // Update Stops & visibility
    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        visibleStops,
        routePatterns,
        favoriteStopIds,
        selectedStopId,
        colorByDirection,
        showRouteLine,
        showStopsOnMap,
        highlightedMainDirectionId,
        hasExternalRouteFocus,
    ) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.stopsConsumed) {
            hydrated.stopsConsumed = true
            if (hydrated.visibleStops == visibleStops &&
                hydrated.routePatterns == routePatterns &&
                hydrated.favoriteStopIds == favoriteStopIds &&
                hydrated.selectedStopId == selectedStopId &&
                hydrated.colorByDirection == colorByDirection &&
                hydrated.showStopsOnMap == showStopsOnMap &&
                hydrated.highlightedMainDirectionId == highlightedMainDirectionId &&
                hydrated.hasExternalRouteFocus == hasExternalRouteFocus
            ) {
                return@LaunchedEffect
            }
        }
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.STOPS_SOURCE)
            source?.setGeoJson(
                buildStopsFeatureCollection(
                    stops = visibleStops,
                    routePatterns = routePatterns,
                    favoriteStopIds = favoriteStopIds,
                    selectedStopId = selectedStopId,
                    colorByDirection = colorByDirection,
                    highlightedDirectionId = highlightedMainDirectionId,
                    dimAll = hasExternalRouteFocus,
                ),
            )
            val vis = if (showStopsOnMap || selectedStopId != null) {
                Property.VISIBLE
            } else {
                Property.NONE
            }
            style.getLayer(MapLibreTransitIds.STOPS_HALO_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.STOPS_DOT_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.STOPS_FAV_STAR_LAYER)?.setProperties(PropertyFactory.visibility(vis))
            style.getLayer(MapLibreTransitIds.STOPS_SELECTED_LABEL_LAYER)?.setProperties(PropertyFactory.visibility(vis))
        }
    }

    // Update User GPS Location dot
    LaunchedEffect(activeStyle, styleReadyTick, userLocation) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val hydrated = styleHydrationRef?.snapshot
        if (hydrated != null && hydrated.style === style && !hydrated.userLocConsumed) {
            hydrated.userLocConsumed = true
            if (hydrated.userLocation == userLocation) return@LaunchedEffect
        }
        runCatching {
            val source = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.USER_SOURCE) ?: return@runCatching
            if (userLocation != null) {
                source.setGeoJson(
                    FeatureCollection.fromFeature(
                        Feature.fromGeometry(Point.fromLngLat(userLocation.lon, userLocation.lat)),
                    ),
                )
            } else {
                source.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
            }
        }
    }

    // Subtle pulsing GPS halo ONLY while GPS is enabled, app is in foreground, and not in reduced motion
    LaunchedEffect(activeStyle, styleReadyTick, userLocation != null, isForegroundActive, isReducedMotion) {
        val style = activeStyle ?: return@LaunchedEffect
        if (userLocation == null || !isForegroundActive || !isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val pulseLayer = runCatching {
            style.getLayerAs<CircleLayer>(MapLibreTransitIds.USER_PULSE_LAYER)
        }.getOrNull() ?: return@LaunchedEffect
        if (isReducedMotion) {
            if (isMapAlive() && style.isFullyLoaded) {
                runCatching {
                    pulseLayer.setProperties(
                        PropertyFactory.circleRadius(14f),
                        PropertyFactory.circleOpacity(0.22f),
                    )
                }
            }
            return@LaunchedEffect
        }
        // Drive GPS halo at a steady ~24Hz coroutine cadence without waking Compose Choreographer at 120Hz
        val periodMs = 1_900L
        val startMs = SystemClock.uptimeMillis()
        while (isActive && isMapAlive() && style.isFullyLoaded) {
            val linear = ((SystemClock.uptimeMillis() - startMs) % periodMs).toFloat() / periodMs.toFloat()
            val eased = LinearOutSlowInEasing.transform(linear)
            val radius = 10f + eased * 16f
            val alpha = ((1f - eased) * 0.34f).coerceIn(0f, 0.34f)
            runCatching {
                pulseLayer.setProperties(
                    PropertyFactory.circleRadius(radius),
                    PropertyFactory.circleOpacity(alpha),
                )
            }
            delay(42L)
        }
    }

    MapTapRippleEffect(
        activeStyle = activeStyle,
        styleReadyTick = styleReadyTick,
        selectedVehicleId = selectedVehicleId,
        selectedStopId = selectedStopId,
        selectedStop = selectedStop,
        visibleStops = visibleStops,
        allAnimatableVehicles = allAnimatableVehicles,
        activeExternalBus = activeExternalBus,
        resolvedDirectionById = resolvedDirectionById,
        colorByDirection = colorByDirection,
        routeColorPalette = routeColorPalette,
        isForegroundActive = isForegroundActive,
        isReducedMotion = isReducedMotion,
        isMapAlive = isMapAlive,
        currentPoseForBus = currentPoseForBus,
    )

    RouteLightEffect(
        activeStyle = activeStyle,
        styleReadyTick = styleReadyTick,
        isLit = showRouteLine && !ToBusThemeTokens.isExpressive,
        isMapAlive = isMapAlive,
    )

    MapRouteRevealEffect(
        activeStyle = activeStyle,
        styleReadyTick = styleReadyTick,
        routePatterns = routePatterns,
        routeColorOf = { dir -> routeColorPalette.lineHex(dir, isDarkBasemap) },
        showRouteLine = showRouteLine,
        showStartupOverlay = showStartupOverlay,
        isForegroundActive = isForegroundActive,
        isReducedMotion = isReducedMotion,
        isMapAlive = isMapAlive,
    )

    // Smooth 1-second GPU bus glide whenever vehicle positions or cleaned headings update
    LaunchedEffect(allAnimatableVehicles, displayBearingById, isForegroundActive) {
        val prevT = busMotionProgress.value
        val activeIds = HashSet<String>(allAnimatableVehicles.size)
        var anyMoved = false

        for (bus in allAnimatableVehicles) {
            val id = bus.vehicleId
            activeIds.add(id)
            val prevFrom = fromPoseById[id]
            val prevTo = toPoseById[id]
            val currentPose = if (prevFrom != null && prevTo != null) {
                AnimatedBusPose(
                    lat = prevFrom.lat + (prevTo.lat - prevFrom.lat) * prevT.toDouble(),
                    lon = prevFrom.lon + (prevTo.lon - prevFrom.lon) * prevT.toDouble(),
                    bearing = lerpAngleDeg(prevFrom.bearing, prevTo.bearing, prevT),
                )
            } else {
                prevTo
            }

            val targetBearing = if (displayBearingById.containsKey(id)) {
                displayBearingById[id]
            } else {
                bus.bearing
            }
            val nextPose = AnimatedBusPose(bus.latitude, bus.longitude, targetBearing)
            if (currentPose != null) {
                val distM = GttFleetAnalyzer.haversineMeters(
                    currentPose.lat,
                    currentPose.lon,
                    nextPose.lat,
                    nextPose.lon,
                )
                val bearingChanged = currentPose.bearing != null && nextPose.bearing != null &&
                    GttFleetAnalyzer.angleDiffDeg(currentPose.bearing.toDouble(), nextPose.bearing.toDouble()) > 3.0
                if (distM in 2.0..650.0 || (distM < 650.0 && bearingChanged)) {
                    fromPoseById[id] = currentPose
                    toPoseById[id] = nextPose
                    anyMoved = true
                } else {
                    fromPoseById[id] = nextPose
                    toPoseById[id] = nextPose
                }
            } else {
                fromPoseById[id] = nextPose
                toPoseById[id] = nextPose
            }
        }

        fromPoseById.keys.retainAll(activeIds)
        toPoseById.keys.retainAll(activeIds)

        if (anyMoved && isForegroundActive && !isReducedMotion && isMapAlive()) {
            busMotionProgress.snapTo(0f)
            var lastBusPushNs = 0L
            val busPushThrottleNs = if (isReducedMotion) 55_000_000L else 32_000_000L
            busMotionProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            ) {
                if (!isMapAlive()) return@animateTo
                val nowNs = System.nanoTime()
                if (nowNs - lastBusPushNs >= busPushThrottleNs || value >= 0.999f) {
                    lastBusPushNs = nowNs
                    activeStyle?.let { style ->
                        pushLineBuses(style, value)
                        if (latestExternalBus != null) {
                            pushExternalBus(style, value)
                        }
                    }
                }
            }
            if (isMapAlive()) {
                activeStyle?.let { style ->
                    pushLineBuses(style, 1f)
                    if (latestExternalBus != null) {
                        pushExternalBus(style, 1f)
                    }
                }
            }
        } else {
            busMotionProgress.snapTo(1f)
            if (isMapAlive()) {
                activeStyle?.let { style ->
                    pushLineBuses(style, 1f)
                    pushExternalBus(style, 1f)
                }
            }
        }
    }

    // Push tracked line buses immediately when style loads, selection changes, crowding updates, or display settings toggle
    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        vehicles,
        selectedVehicleId,
        busVisualHealthById,
        resolvedDirectionById,
        displayBearingById,
        colorByDirection,
        showVehicleLabels,
        crowdedVehicleIds,
        focusedDirectionFilter,
    ) {
        if (!isMapAlive()) return@LaunchedEffect
        activeStyle?.let { style -> pushLineBuses(style, busMotionProgress.value) }
    }

    // Push focused external bus immediately to its own isolated top-most layer whenever selected or refreshed
    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        activeExternalBus,
        displayBearingById,
        crowdedVehicleIds,
    ) {
        if (!isMapAlive()) return@LaunchedEffect
        activeStyle?.let { style -> pushExternalBus(style, busMotionProgress.value) }
    }
}
