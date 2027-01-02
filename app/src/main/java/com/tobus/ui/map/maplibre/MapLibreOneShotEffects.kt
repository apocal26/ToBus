package com.tobus.ui.map.maplibre

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.glass.GlassQuality
import com.tobus.ui.glass.LocalGlassQuality
import kotlinx.coroutines.delay
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val ONE_SHOT_JNI_THROTTLE_NS = 32_000_000L

/** Pause before tracing a line that was covered: lets the loading card fade out (260 ms) or the sheet close first. */
internal const val ROUTE_TRACE_SETTLE_DELAY_MS = 320L

/** Nothing covers the map on a change of line: only enough to skip the lines passed over during rapid swipes. */
internal const val ROUTE_TRACE_SWITCH_DELAY_MS = 80L

internal fun routeTraceDelayMs(wasCovered: Boolean): Long =
    if (wasCovered) ROUTE_TRACE_SETTLE_DELAY_MS else ROUTE_TRACE_SWITCH_DELAY_MS
internal const val ROUTE_TRACE_DURATION_MS = 920
internal const val ROUTE_TRACE_FINISH_MS = 220

/** Symmetric ease-in-out so the stroke launches gently from the first stop and sweeps visibly instead of burning 78% in the first half. */
internal val ROUTE_TRACE_EASING = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)

internal suspend fun runRouteTraceReveal(
    settleDelayMs: Long,
    onRevealStarted: () -> Unit,
    onOpacityFactor: (Float) -> Unit,
    onTraceShare: (Float?) -> Unit,
    animateTrace: suspend (onStep: (Float) -> Unit) -> Unit,
    animateFinish: suspend (onStep: (Float) -> Unit) -> Unit,
) {
    try {
        onOpacityFactor(0f)
        onTraceShare(null)
        if (settleDelayMs > 0L) {
            delay(settleDelayMs)
        }
        onRevealStarted()
        onTraceShare(0f)
        animateTrace(onTraceShare)
        animateFinish(onOpacityFactor)
    } finally {
        // Whatever interrupts it, the line on the map is whole
        onOpacityFactor(1f)
        onTraceShare(null)
    }
}

/**
 * Installs a dedicated zero-idle-cost CircleLayer for one-shot tap feedback ripples.
 * Must be installed above routes/stops and below bus markers inside [installTransitLayers].
 */
internal fun installTapRippleLayer(style: Style) {
    if (style.getSource(MapLibreTransitIds.TAP_RIPPLE_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.TAP_RIPPLE_SOURCE))
    }
    if (style.getLayer(MapLibreTransitIds.TAP_RIPPLE_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.TAP_RIPPLE_LAYER, MapLibreTransitIds.TAP_RIPPLE_SOURCE).withProperties(
                PropertyFactory.circleColor("#FFB300"),
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleOpacity(0f),
                PropertyFactory.circleStrokeColor("#FFB300"),
                PropertyFactory.circleStrokeWidth(1.5f),
                PropertyFactory.circleStrokeOpacity(0f),
            ),
        )
    }
}

internal fun buildMainRouteOpacityExpr(factor: Float): Expression {
    val safeFactor = factor.coerceIn(0f, 1f)
    val isRouteDimmed = Expression.eq(Expression.get("dimmed"), Expression.literal(true))
    return Expression.switchCase(
        isRouteDimmed,
        Expression.literal(0.18f * safeFactor),
        Expression.literal(1.0f * safeFactor),
    )
}

internal fun buildMainRouteGlowOpacityExpr(factor: Float): Expression {
    val safeFactor = factor.coerceIn(0f, 1f)
    val isRouteDimmed = Expression.eq(Expression.get("dimmed"), Expression.literal(true))
    val isRouteHighlighted = Expression.eq(Expression.get("highlighted"), Expression.literal(true))
    return Expression.switchCase(
        isRouteDimmed,
        Expression.literal(0.06f * safeFactor),
        isRouteHighlighted,
        Expression.literal(1.0f * safeFactor),
        Expression.literal(0.75f * safeFactor),
    )
}

/**
 * Fires a single 420ms expanding accent ripple ring under the newly selected vehicle or stop.
 * Leaves `circleOpacity = 0f` upon completion/cancellation so idle rendering cost is zero.
 */
@Composable
internal fun MapTapRippleEffect(
    activeStyle: Style?,
    styleReadyTick: Int,
    selectedVehicleId: String?,
    selectedStopId: String?,
    selectedStop: TransitStop?,
    visibleStops: List<TransitStop>,
    allAnimatableVehicles: List<BusVehicle>,
    activeExternalBus: BusVehicle?,
    resolvedDirectionById: Map<String, Int?>,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette,
    isForegroundActive: Boolean,
    isReducedMotion: Boolean,
    isMapAlive: () -> Boolean = { true },
    currentPoseForBus: (BusVehicle) -> Triple<Double, Double, Float?>,
) {
    val selectionKey = remember(selectedVehicleId, selectedStopId) {
        when {
            selectedVehicleId != null -> "bus:$selectedVehicleId"
            selectedStopId != null -> "stop:$selectedStopId"
            else -> null
        }
    }
    var lastRippledKey by remember { mutableStateOf<String?>(null) }

    val target: Triple<Double, Double, String>? = when {
        selectedVehicleId != null -> {
            val vehicle = allAnimatableVehicles.firstOrNull { it.vehicleId == selectedVehicleId }
            if (vehicle != null) {
                val (lat, lon, _) = currentPoseForBus(vehicle)
                val isExternal = activeExternalBus?.vehicleId == vehicle.vehicleId
                val dirId = resolvedDirectionById[vehicle.vehicleId] ?: vehicle.directionId
                val hex = when {
                    isExternal -> "#10B981"
                    colorByDirection && dirId == 1 -> routeColorPalette.secondaryHex
                    else -> routeColorPalette.primaryHex
                }
                Triple(lat, lon, hex)
            } else {
                null
            }
        }
        selectedStopId != null -> {
            val stop = selectedStop?.takeIf { it.stopId == selectedStopId }
                ?: visibleStops.firstOrNull { it.stopId == selectedStopId }
            if (stop != null) {
                val hex = if (colorByDirection && stop.directionId == 1) {
                    routeColorPalette.secondaryHex
                } else {
                    routeColorPalette.primaryHex
                }
                Triple(stop.lat, stop.lon, hex)
            } else {
                null
            }
        }
        else -> null
    }
    val hasResolvedTarget = target != null

    LaunchedEffect(activeStyle, styleReadyTick, selectionKey, hasResolvedTarget, isForegroundActive, isReducedMotion) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        val rippleLayer = style.getLayerAs<CircleLayer>(MapLibreTransitIds.TAP_RIPPLE_LAYER) ?: return@LaunchedEffect
        val rippleSource = style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.TAP_RIPPLE_SOURCE) ?: return@LaunchedEffect

        if (selectionKey == null) {
            lastRippledKey = null
            if (isMapAlive() && style.isFullyLoaded) {
                rippleLayer.setProperties(
                    PropertyFactory.circleOpacity(0f),
                    PropertyFactory.circleStrokeOpacity(0f),
                )
            }
            return@LaunchedEffect
        }

        if (selectionKey == lastRippledKey) return@LaunchedEffect

        if (isReducedMotion || !isForegroundActive) {
            if (isMapAlive() && style.isFullyLoaded) {
                rippleLayer.setProperties(
                    PropertyFactory.circleOpacity(0f),
                    PropertyFactory.circleStrokeOpacity(0f),
                )
            }
            return@LaunchedEffect
        }

        val resolvedTarget = target ?: return@LaunchedEffect
        val (lat, lon, rippleHex) = resolvedTarget
        lastRippledKey = selectionKey

        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        rippleSource.setGeoJson(
            FeatureCollection.fromFeature(
                Feature.fromGeometry(Point.fromLngLat(lon, lat)),
            ),
        )
        rippleLayer.setProperties(
            PropertyFactory.circleColor(rippleHex),
            PropertyFactory.circleStrokeColor(rippleHex),
            PropertyFactory.circleRadius(8f),
            PropertyFactory.circleOpacity(0.45f),
            PropertyFactory.circleStrokeOpacity(0.55f),
        )

        val progress = Animatable(0f)
        var lastPushNs = 0L
        try {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = LinearOutSlowInEasing),
            ) {
                val nowNs = System.nanoTime()
                if (isMapAlive() && style.isFullyLoaded && (nowNs - lastPushNs >= ONE_SHOT_JNI_THROTTLE_NS || value >= 0.999f)) {
                    lastPushNs = nowNs
                    val radius = 8f + value * 18f
                    val fillAlpha = ((1f - value) * 0.45f).coerceIn(0f, 0.45f)
                    val strokeAlpha = ((1f - value) * 0.55f).coerceIn(0f, 0.55f)
                    rippleLayer.setProperties(
                        PropertyFactory.circleRadius(radius),
                        PropertyFactory.circleOpacity(fillAlpha),
                        PropertyFactory.circleStrokeOpacity(strokeAlpha),
                    )
                }
            }
        } finally {
            if (isMapAlive() && style.isFullyLoaded) {
                runCatching {
                    rippleLayer.setProperties(
                        PropertyFactory.circleOpacity(0f),
                        PropertyFactory.circleStrokeOpacity(0f),
                    )
                }
            }
        }
    }
}

/**
 * A new line traces itself, each direction from its own first stop. Where the glass is only drawn (old phones, power saving) every
 * step would cost too much, and the line fades in as it always did. Direction-dimming opacity ratios (`0.18f` / `0.06f`) are kept.
 */
@Composable
internal fun MapRouteRevealEffect(
    activeStyle: Style?,
    styleReadyTick: Int,
    routePatterns: List<RoutePattern>,
    routeColorOf: (dir: Int) -> String,
    detours: List<DrawnDetour>,
    colorByDirection: Boolean,
    showRouteLine: Boolean,
    showStartupOverlay: Boolean,
    isForegroundActive: Boolean,
    isReducedMotion: Boolean,
    isMapAlive: () -> Boolean = { true },
) {
    val routeSignature = remember(routePatterns) {
        routePatterns.joinToString(separator = "|") { it.id }.takeIf { it.isNotEmpty() }
    }
    var lastRevealedSignature by remember { mutableStateOf<String?>(null) }
    val latestRouteColorOf by rememberUpdatedState(routeColorOf)
    val detourWindows = remember(detours, routePatterns) { detours.map { DrawnDetours.traceWindow(it, routePatterns) } }
    val latestDetourTraces by rememberUpdatedState(
        detours.mapIndexed { i, it -> DetourTrace(detourWindows[i], routeColorOf(if (colorByDirection) it.directionId else 0)) },
    )
    // With one colour for both directions one layer draws them both, and their gaps are in different places
    val latestGaps by rememberUpdatedState(
        remember(detours, routePatterns, colorByDirection) {
            if (colorByDirection) (0..1).associateWith { DrawnDetours.gapShares(it, detours, routePatterns) } else emptyMap()
        },
    )
    val canTrace = LocalGlassQuality.current != GlassQuality.DRAWN
    var isPreZeroed by remember(activeStyle, styleReadyTick) { mutableStateOf(false) }

    LaunchedEffect(
        activeStyle,
        styleReadyTick,
        routeSignature,
        showStartupOverlay,
        isForegroundActive,
        showRouteLine,
        isReducedMotion,
    ) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded || routeSignature == null || !showRouteLine) return@LaunchedEffect

        val coreLayer = style.getLayerAs<LineLayer>(MapLibreTransitIds.ROUTE_CORE_LAYER)
        val casingLayer = style.getLayerAs<LineLayer>(MapLibreTransitIds.ROUTE_CASING_LAYER)
        val glowLayer = style.getLayerAs<LineLayer>(MapLibreTransitIds.ROUTE_GLOW_LAYER)
        val lightLayer = style.getLayerAs<LineLayer>(MapLibreTransitIds.ROUTE_LIGHT_LAYER)
        val arrowsLayer = style.getLayerAs<SymbolLayer>(MapLibreTransitIds.ROUTE_ARROWS_LAYER)

        fun trace(share: Float?) {
            if (!isMapAlive() || !style.isFullyLoaded) return
            runCatching {
                setRouteTrace(style, share, { latestGaps[it].orEmpty() }, latestRouteColorOf)
                setDetourTrace(style, share, latestDetourTraces)
            }
        }

        fun applyOpacityFactor(factor: Float) {
            if (!isMapAlive() || !style.isFullyLoaded) return
            runCatching {
                val mainExpr = buildMainRouteOpacityExpr(factor)
                val glowExpr = buildMainRouteGlowOpacityExpr(factor)
                casingLayer?.setProperties(PropertyFactory.lineOpacity(mainExpr))
                coreLayer?.setProperties(PropertyFactory.lineOpacity(mainExpr))
                glowLayer?.setProperties(PropertyFactory.lineOpacity(glowExpr))
                lightLayer?.setProperties(PropertyFactory.lineOpacity(buildRouteLightOpacityExpr(factor)))
                arrowsLayer?.setProperties(PropertyFactory.iconOpacity(buildRouteArrowsOpacityExpr(factor)))
                setDetourOpacity(style, factor)
            }
        }

        // Cold start: mark initial route without fading it out first.
        if (lastRevealedSignature == null) {
            lastRevealedSignature = routeSignature
            if (isPreZeroed) {
                isPreZeroed = false
                applyOpacityFactor(1f)
            }
            return@LaunchedEffect
        }
        if (routeSignature == lastRevealedSignature) {
            if (isPreZeroed) {
                isPreZeroed = false
                applyOpacityFactor(1f)
            }
            return@LaunchedEffect
        }

        if (coreLayer == null && casingLayer == null && glowLayer == null) return@LaunchedEffect

        if (isReducedMotion) {
            lastRevealedSignature = routeSignature
            isPreZeroed = false
            applyOpacityFactor(1f)
            return@LaunchedEffect
        }

        // Pre-zero newly switched route while covered by startup overlay or modal sheet so
        // it never flashes 1 -> 0 -> 1 before smoothly revealing once visible.
        if (showStartupOverlay || !isForegroundActive) {
            isPreZeroed = true
            applyOpacityFactor(0f)
            return@LaunchedEffect
        }

        if (canTrace) {
            val settleDelayMs = routeTraceDelayMs(wasCovered = isPreZeroed)
            isPreZeroed = true
            var lastPushNs = 0L
            try {
                runRouteTraceReveal(
                    settleDelayMs = settleDelayMs,
                    onRevealStarted = { lastRevealedSignature = routeSignature },
                    onOpacityFactor = ::applyOpacityFactor,
                    onTraceShare = ::trace,
                    animateTrace = { onStep ->
                        val reveal = Animatable(0f)
                        reveal.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = ROUTE_TRACE_DURATION_MS, easing = ROUTE_TRACE_EASING),
                        ) { onStep(value) }
                    },
                    animateFinish = { onStep ->
                        // Edge, glow and light come up under and over the traced line
                        val finish = Animatable(0f)
                        finish.animateTo(1f, tween(durationMillis = ROUTE_TRACE_FINISH_MS)) {
                            val nowNs = System.nanoTime()
                            if (nowNs - lastPushNs >= ONE_SHOT_JNI_THROTTLE_NS || value >= 0.999f) {
                                lastPushNs = nowNs
                                onStep(value)
                            }
                        }
                    },
                )
            } finally {
                isPreZeroed = false
            }
            return@LaunchedEffect
        }
        lastRevealedSignature = routeSignature
        isPreZeroed = true
        val reveal = Animatable(0f)
        var lastPushNs = 0L
        try {
            applyOpacityFactor(0f)
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            ) {
                val nowNs = System.nanoTime()
                if (nowNs - lastPushNs >= ONE_SHOT_JNI_THROTTLE_NS || value >= 0.999f) {
                    lastPushNs = nowNs
                    applyOpacityFactor(value)
                }
            }
        } finally {
            isPreZeroed = false
            applyOpacityFactor(1f)
        }
    }
}
