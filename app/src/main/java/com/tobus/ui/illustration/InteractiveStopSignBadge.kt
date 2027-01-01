package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tactile 2.5D/3D isometric Turin GTT bus stop totem ("palina") miniature for
 * [SelectedStopArrivalsCard].
 *
 * - **Vertical Option-A Portal Illusion:** The sidewalk plinth and cylindrical steel post sit
 *   firmly planted INSIDE the pedestal (`40.dp` Liquid Glass squircle or `42.dp` Material
 *   Expressive squircle inside the `44.dp` slot), while ONLY the beveled upper crown emerges
 *   gracefully `~2.4–3.4.dp` above the top pedestal rim without encroaching on the title.
 * - Pure industrial craft: 4-LED electronic GTT visor (loading wave / imminent emerald pulse /
 *   warm Turin amber), direction accent band wrapping cleanly onto the 3D flank, satin lower
 *   route-pill card, reactive protective glass glint, and strict 0-FPS rest discipline.
 */
@Composable
internal fun InteractiveStopSignBadge(
    badgeAccent: Color,
    isFavorite: Boolean,
    isLoading: Boolean,
    hasImminentArrival: Boolean,
    stopKey: String,
    isMetro: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val outerSlotSize = 44.dp
    val pedestalSize = if (isExpressive) 42.dp else 40.dp

    val mode = remember(isLoading, hasImminentArrival) {
        resolveStopSignBadgeMode(
            isLoading = isLoading,
            hasImminentArrival = hasImminentArrival,
        )
    }

    // Track foreground RESUMED state so coroutines pause at 0 FPS when backgrounded
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Animatable channels — read strictly in graphicsLayer / draw phase (zero recompositions)
    val dragRotX = remember { Animatable(0f) }
    val dragRotY = remember { Animatable(0f) }
    val swayDeg = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val arrivalRise = remember { Animatable(0f) } // +1 = rising from bottom of pedestal, 0 = planted
    val glintSweep = remember { Animatable(0f) }
    val ledWavePos = remember { Animatable(-1f) } // -1 = inactive; 0..3 = active sweep position
    val ledPulse = remember { Animatable(0f) } // 0..1 micro-pulse for imminent arrivals
    val favoriteCrownGlow = remember { Animatable(0f) }
    val metroTapBoost = remember { Animatable(0f) }

    // Stop-switch arrival: rises elastically out of the pedestal floor
    var lastStopKey by remember { mutableStateOf(stopKey) }
    LaunchedEffect(stopKey, isReducedMotion) {
        if (isReducedMotion) {
            lastStopKey = stopKey
            arrivalRise.snapTo(0f)
            popScale.snapTo(1f)
            swayDeg.snapTo(0f)
            return@LaunchedEffect
        }
        if (stopKey != lastStopKey) {
            lastStopKey = stopKey
            arrivalRise.snapTo(1f)
            popScale.snapTo(0.94f)
            launch {
                arrivalRise.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                )
            }
            launch {
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMedium),
                )
            }
        }
    }

    // Favorite toggle polish: sleek specular glass sweep + warm gold crown gleam
    var prevFavorite by remember(stopKey) { mutableStateOf(isFavorite) }
    LaunchedEffect(stopKey, isFavorite, isReducedMotion) {
        if (!prevFavorite && isFavorite && !isReducedMotion) {
            launch {
                glintSweep.snapTo(-1.15f)
                glintSweep.animateTo(1.15f, tween(340, easing = FastOutSlowInEasing))
                glintSweep.snapTo(0f)
            }
            launch {
                favoriteCrownGlow.snapTo(0f)
                favoriteCrownGlow.animateTo(1f, tween(130, easing = FastOutSlowInEasing))
                favoriteCrownGlow.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
            }
        } else if (!isFavorite) {
            favoriteCrownGlow.snapTo(0f)
        }
        prevFavorite = isFavorite
    }

    // Live mode loop:
    // - LOADING: crisp left-to-right 4-LED scan wave until loading finishes (then 0 FPS)
    // - IMMINENT: discreet emerald double micro-pulse every ~5.8s (true 0 FPS in between)
    // - IDLE: absolute 0 FPS
    LaunchedEffect(mode, isReducedMotion, isResumed) {
        if (isReducedMotion || !isResumed) {
            ledWavePos.snapTo(-1f)
            ledPulse.snapTo(0f)
            return@LaunchedEffect
        }
        when (mode) {
            StopSignBadgeMode.LOADING -> {
                ledPulse.snapTo(0f)
                try {
                    while (true) {
                        ledWavePos.snapTo(-0.55f)
                        ledWavePos.animateTo(
                            targetValue = 3.55f,
                            animationSpec = tween(durationMillis = 720, easing = LinearEasing),
                        )
                        delay(140L)
                    }
                } finally {
                    ledWavePos.snapTo(-1f)
                }
            }
            StopSignBadgeMode.IMMINENT -> {
                ledWavePos.snapTo(-1f)
                try {
                    while (true) {
                        delay(5_800L)
                        ledPulse.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                        ledPulse.animateTo(0.18f, tween(95, easing = FastOutSlowInEasing))
                        ledPulse.animateTo(0.92f, tween(105, easing = FastOutSlowInEasing))
                        ledPulse.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
                    }
                } finally {
                    ledPulse.snapTo(0f)
                }
            }
            StopSignBadgeMode.IDLE -> {
                ledWavePos.snapTo(-1f)
                ledPulse.snapTo(0f)
            }
        }
    }

    val dirColors = remember(isExpressive, badgeAccent, colorScheme.surfaceContainerLow, isDarkSurface) {
        if (isExpressive) {
            expressiveDirectionColors(
                accent = badgeAccent,
                surfaceBase = colorScheme.surfaceContainerLow,
                isDarkSurface = isDarkSurface,
            )
        } else {
            null
        }
    }

    val palette = remember(
        isExpressive,
        isDarkSurface,
        badgeAccent,
        dirColors,
        colorScheme,
        isFavorite,
        hasImminentArrival,
        liveEmerald,
        amberInk,
        isMetro,
    ) {
        resolveStopSignPalette(
            isExpressive = isExpressive,
            isDarkSurface = isDarkSurface,
            badgeAccent = badgeAccent,
            dirColors = dirColors,
            colorScheme = colorScheme,
            isFavorite = isFavorite,
            hasImminentArrival = hasImminentArrival,
            liveEmerald = liveEmerald,
            amberInk = amberInk,
            isMetro = isMetro,
        )
    }

    val pedestalShape = if (isExpressive) ExpressiveSquircleShape else RoundedCornerShape(13.dp)
    val glassFillBrush = remember(isExpressive) {
        if (isExpressive) {
            null
        } else {
            Brush.verticalGradient(
                colors = listOf(Color(0xFF101726), Color(0xFF080C16)),
            )
        }
    }
    val glassRimBrush = remember(palette.pedestalBorder, isExpressive) {
        if (isExpressive) {
            null
        } else {
            liquidGlassTintedRimBrush(
                accent = palette.pedestalBorder,
                topWhiteAlpha = 0.62f,
                midAccentAlpha = 0.36f,
                bottomAccentAlpha = 0.54f,
            )
        }
    }

    val latestIsReducedMotion by rememberUpdatedState(isReducedMotion)
    val latestMode by rememberUpdatedState(mode)
    val latestIsMetro by rememberUpdatedState(isMetro)

    // 2.5D drag & tap interaction: consumes pointer events cleanly without triggering sheet drag
    val touchModifier = Modifier.pointerInput(Unit) {
        val touchSlopPx = viewConfiguration.touchSlop.coerceAtMost(14f)
        val badgeSizePx = size.width.coerceAtLeast(1).toFloat()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val startPos = down.position
            var isDragging = false

            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    val dx = change.position.x - startPos.x
                    val dy = change.position.y - startPos.y
                    if (!isDragging && hypot(dx, dy) > touchSlopPx) {
                        isDragging = true
                    }
                    if (isDragging) {
                        change.consume()
                        if (!latestIsReducedMotion) {
                            val tilt = computeBadgeDragTilt(
                                deltaX = dx,
                                deltaY = dy,
                                sizePx = badgeSizePx,
                                maxTiltDeg = STOP_SIGN_MAX_TILT_DEG,
                            )
                            scope.launch {
                                dragRotX.snapTo(tilt.x)
                                dragRotY.snapTo(tilt.y)
                            }
                        }
                    }
                }
            } finally {
                if (isDragging && !latestIsReducedMotion) {
                    scope.launch {
                        dragRotX.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        dragRotY.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            }

            if (!isDragging) {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                if (!latestIsReducedMotion) {
                    val kickDir = if (startPos.x >= badgeSizePx * 0.5f) -1f else 1f
                    // Street-post elastic sway anchored at the bottom of the pole (0.5f, 0.88f)
                    scope.launch {
                        swayDeg.animateTo(
                            targetValue = kickDir * 8.5f,
                            animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                        )
                        swayDeg.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.34f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                    scope.launch {
                        popScale.animateTo(1.09f, tween(80, easing = FastOutSlowInEasing))
                        popScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        glintSweep.snapTo(-1.15f)
                        glintSweep.animateTo(1.15f, tween(340, easing = FastOutSlowInEasing))
                        glintSweep.snapTo(0f)
                    }
                    if (latestMode != StopSignBadgeMode.LOADING) {
                        scope.launch {
                            ledWavePos.snapTo(-0.55f)
                            ledWavePos.animateTo(3.65f, tween(360, easing = FastOutSlowInEasing))
                            ledWavePos.snapTo(-1f)
                        }
                    }
                    if (latestIsMetro) {
                        scope.launch {
                            metroTapBoost.snapTo(0f)
                            metroTapBoost.animateTo(1f, tween(90, easing = FastOutSlowInEasing))
                            metroTapBoost.animateTo(0f, tween(250, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }
        }
    }

    val cameraDist = 11f * density.density
    val ledPulseAnim = ledPulse // inside the object the plain names are its own
    val glintSweepAnim = glintSweep
    val pose = remember {
        object : StopSignPose {
            override val rise get() = arrivalRise.value
            override val ledWave get() = ledWavePos.value
            override val ledPulse get() = ledPulseAnim.value
            override val favoriteGlow get() = favoriteCrownGlow.value
            override val turnX get() = dragRotX.value
            override val turnY get() = dragRotY.value
            override val sway get() = swayDeg.value
            override val glintSweep get() = glintSweepAnim.value
            override val metroBoost get() = metroTapBoost.value
        }
    }

    // Outer container: ZERO .clip(...) so the beveled upper crown emerges cleanly past the top rim
    Box(
        modifier = modifier
            .size(outerSlotSize)
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        // Layer 1: Stationary clipped pedestal + recessed alcove vignette & ambient glow
        Box(
            modifier = Modifier
                .size(pedestalSize)
                .clip(pedestalShape)
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(palette.pedestalContainer, pedestalShape)
                            .then(
                                if (palette.pedestalBorder.alpha > 0f) {
                                    Modifier.border(1.1.dp, palette.pedestalBorder, pedestalShape)
                                } else {
                                    Modifier
                                },
                            )
                    } else {
                        Modifier
                            .then(if (glassFillBrush != null) Modifier.background(glassFillBrush, pedestalShape) else Modifier)
                            .background(LiquidGlassBrushes.CardTopSheenBrush, pedestalShape)
                            .then(if (glassRimBrush != null) Modifier.border(1.dp, glassRimBrush, pedestalShape) else Modifier)
                    },
                )
                .drawWithCache {
                    val depthBrush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = if (isDarkSurface) 0.30f else 0.10f),
                        ),
                        startY = size.height * 0.25f,
                        endY = size.height,
                    )
                    val glowBrush = if (palette.ambientGlowColor.alpha > 0.01f) {
                        Brush.radialGradient(
                            colors = listOf(palette.ambientGlowColor, Color.Transparent),
                            center = Offset(size.width * 0.50f, size.height * 0.42f),
                            radius = size.width * 0.62f,
                        )
                    } else {
                        null
                    }
                    onDrawBehind {
                        drawRect(brush = depthBrush)
                        if (glowBrush != null) {
                            drawRect(brush = glowBrush)
                        }
                    }
                },
        )

        // Layer 2: Vertical Option-A Portal Miniature — plinth & post firmly inside pedestal,
        // ONLY the beveled top crown emerges ~2.4–3.4dp above the top rim!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = false
                    val totalRotX = normalizeBadgeSignedAngle180(dragRotX.value).coerceIn(-20f, 20f)
                    val totalRotY = normalizeBadgeSignedAngle180(dragRotY.value).coerceIn(-20f, 20f)
                    rotationX = totalRotX
                    rotationY = totalRotY
                    rotationZ = swayDeg.value
                    scaleX = popScale.value
                    scaleY = popScale.value
                    transformOrigin = TransformOrigin(0.5f, 0.88f)
                    cameraDistance = cameraDist
                }
                .drawWithCache {
                    val w = size.width
                    val h = size.height

                    // Build Option-A vertical portal clip paths (cached once per size/theme):
                    // 1) innerPedestalPath: exact interior of Glass squircle or Expressive Squircle
                    // 2) portalClipPath: Union(innerPedestalPath, topCrownOpening) so base/post stay
                    //    strictly behind bottom/side rims while ONLY the top crown pops upward!
                    val pedestalPx = pedestalSize.toPx()
                    val pedestalInsetPx = (w - pedestalPx) * 0.5f
                    val rimInsetPx = if (isExpressive) 0.65.dp.toPx() else 1.2.dp.toPx()
                    val innerSizePx = (pedestalPx - rimInsetPx * 2f).coerceAtLeast(1f)
                    val innerLeft = pedestalInsetPx + rimInsetPx
                    val innerTop = pedestalInsetPx + rimInsetPx

                    val innerPedestalPath = if (isExpressive) {
                        val outline = ExpressiveSquircleShape.createOutline(
                            size = Size(innerSizePx, innerSizePx),
                            layoutDirection = layoutDirection,
                            density = this,
                        )
                        Path().apply {
                            when (outline) {
                                is Outline.Generic -> addPath(outline.path, Offset(innerLeft, innerTop))
                                is Outline.Rounded -> addRoundRect(
                                    RoundRect(
                                        left = innerLeft,
                                        top = innerTop,
                                        right = innerLeft + innerSizePx,
                                        bottom = innerTop + innerSizePx,
                                        cornerRadius = outline.roundRect.topLeftCornerRadius,
                                    ),
                                )
                                is Outline.Rectangle -> addRect(
                                    Rect(
                                        left = innerLeft,
                                        top = innerTop,
                                        right = innerLeft + innerSizePx,
                                        bottom = innerTop + innerSizePx,
                                    ),
                                )
                            }
                        }
                    } else {
                        val cornerPx = (13.dp.toPx() - rimInsetPx).coerceAtLeast(1f)
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = innerLeft,
                                    top = innerTop,
                                    right = innerLeft + innerSizePx,
                                    bottom = innerTop + innerSizePx,
                                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                                ),
                            )
                        }
                    }

                    val topCrownOpening = Path().apply {
                        addRect(
                            Rect(
                                left = w * 0.08f,
                                top = -h * 0.28f,
                                right = w * 0.92f,
                                bottom = h * 0.42f,
                            ),
                        )
                    }
                    val portalClipPath = Path.combine(
                        operation = PathOperation.Union,
                        path1 = innerPedestalPath,
                        path2 = topCrownOpening,
                    )

                    val drawSign = stopSignDrawing(size, this, palette, isFavorite, hasImminentArrival, isMetro, portalClipPath, pose)
                    onDrawBehind { drawSign() }
                },
        )
    }
}
