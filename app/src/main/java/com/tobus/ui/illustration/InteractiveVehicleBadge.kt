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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.ui.expressive.ExpressiveCookie7Shape
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Lamps of the passenger area, the same whatever colour the headlights take. */
private val CABIN_LIGHT = Color(0xFFFFB648)

/**
 * Tactile 3D "portal" front-only pop-out isometric miniature of a Turin bus or articulated
 * 2-module tram for [SelectedBusInspectorCard].
 *
 * - **Option-A Portal Illusion:** The rear and top-right of the vehicle sit cleanly INSIDE the
 *   pedestal frame (`42.dp` Liquid Glass squircle or `45.dp` Material Expressive Cookie7) and are
 *   masked by the upper-right rim, while ONLY the front nose, bumper, headlights, and fading
 *   light cones intentionally emerge forward past the lower-left edge.
 * - Pure non-anthropomorphic industrial craft: rounded Bézier silhouettes, mirrored steel-blue
 *   glass, articulated Turin tram bellows + pantograph 3-ray micro-spark + subtle bell ripple arc,
 *   sculpted bus roof pods + discrete amber terminus hazard blink +
 *   pneumatic brake-air puff, and true 0-FPS rest discipline.
 */
@Composable
internal fun InteractiveVehicleBadge(
    isTram: Boolean,
    badgeAccent: Color,
    isMoving: Boolean,
    speedKmh: Float?,
    isAtTerminus: Boolean,
    isInDepot: Boolean,
    hasWarning: Boolean,
    isCrowded: Boolean,
    vehicleKey: String,
    isHistoricTram: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val amberInk = ToBusThemeTokens.amberInk
    val orangeInk = ToBusThemeTokens.orangeInk
    val redInk = ToBusThemeTokens.redInk
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // Outer touch & layout slot stays 48.dp (cleanly aligned with header & title gap);
    // visual pedestal is 42.dp Glass squircle / 45.dp Expressive Cookie7 so all 7 lobes shine
    // behind the rear while the front nose emerges cleanly past the bottom-left lip.
    val outerSlotSize = 48.dp
    val pedestalSize = if (isExpressive) 45.dp else 42.dp

    val physics = remember(isMoving, speedKmh, isAtTerminus, isInDepot, hasWarning, isCrowded) {
        resolveVehicleBadgePhysicsSpec(
            isMoving = isMoving,
            speedKmh = speedKmh,
            isAtTerminus = isAtTerminus,
            isInDepot = isInDepot,
            hasWarning = hasWarning,
            isCrowded = isCrowded,
        )
    }

    // Track foreground RESUMED state so every coroutine pauses at 0 FPS when backgrounded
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

    val isDepotMode = physics.motionState == VehicleBadgeMotionState.IN_DEPOT

    // Animatable channels — read strictly in graphicsLayer / draw phase (zero recompositions per frame)
    val dragRotX = remember { Animatable(0f) }
    val dragRotY = remember { Animatable(0f) }
    val tapRotX = remember { Animatable(0f) }
    val tapRotY = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val arrivalSlide = remember {
        Animatable(if (!isReducedMotion && !isDepotMode) 1f else 0f)
    } // +1 = emerging from inside upper-right portal, 0 = docked
    val brakePitchDeg = remember { Animatable(0f) }
    val suspensionYDp = remember { Animatable(0f) }
    val rollDeg = remember { Animatable(0f) }
    val trackScroll = remember { Animatable(0f) }
    val headlightFlash = remember { Animatable(0f) }
    val pantographLift = remember { Animatable(0f) }
    val pantographSpark = remember { Animatable(0f) }
    val bellWave = remember { Animatable(0f) }
    val hazardBlink = remember { Animatable(0f) }
    val airPuff = remember { Animatable(0f) }
    val glintSweep = remember { Animatable(0f) }
    val depotShutterProgress = remember {
        Animatable(if (isDepotMode && isReducedMotion) 1f else if (isDepotMode) 0.18f else 0f)
    }
    val depotShutterPeek = remember { Animatable(0f) }
    val depotLampGlow = remember {
        Animatable(if (isDepotMode && isReducedMotion) 1f else if (isDepotMode) 0.2f else 0f)
    }

    // Vehicle open / switch arrival on road: starts tucked inside the upper-right portal
    // (including when AnimatedContent recreates the badge per vehicleId) and surges forward
    // with a crisp braking nose-dive + suspension settle.
    var lastVehicleKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vehicleKey, isReducedMotion, isTram, isDepotMode) {
        if (isReducedMotion) {
            lastVehicleKey = vehicleKey
            arrivalSlide.snapTo(0f)
            brakePitchDeg.snapTo(0f)
            popScale.snapTo(1f)
            airPuff.snapTo(0f)
            bellWave.snapTo(0f)
            return@LaunchedEffect
        }
        if (isDepotMode) {
            lastVehicleKey = vehicleKey
            return@LaunchedEffect
        }
        val isFirstMount = lastVehicleKey == null
        if (vehicleKey != lastVehicleKey) {
            lastVehicleKey = vehicleKey
            arrivalSlide.snapTo(1f)
            popScale.snapTo(0.92f)
            if (isFirstMount) {
                // Wait a beat for the popup/island container to bloom in so the surge forward is clearly seen.
                delay(75L)
            }
            if (!hasWarning) {
                launch {
                    headlightFlash.snapTo(0.84f)
                    headlightFlash.animateTo(0f, tween(340, easing = FastOutSlowInEasing))
                }
            }
            launch {
                arrivalSlide.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(340, easing = FastOutSlowInEasing),
                )
                // Tactile nose-dive braking settle once front nose clears the portal lip
                launch {
                    brakePitchDeg.animateTo(-5.4f, tween(95, easing = FastOutSlowInEasing))
                    brakePitchDeg.animateTo(
                        0f,
                        spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
                    )
                }
                launch {
                    suspensionYDp.animateTo(2.5f, tween(95, easing = FastOutSlowInEasing))
                    suspensionYDp.animateTo(
                        0f,
                        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                    )
                }
                if (isTram) {
                    launch {
                        pantographLift.animateTo(0.8f, tween(90, easing = FastOutSlowInEasing))
                        pantographLift.animateTo(
                            0f,
                            spring(dampingRatio = 0.44f, stiffness = Spring.StiffnessMedium),
                        )
                    }
                    launch {
                        pantographSpark.snapTo(0f)
                        pantographSpark.animateTo(0.9f, tween(65, easing = FastOutSlowInEasing))
                        pantographSpark.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                    }
                } else {
                    launch {
                        airPuff.snapTo(0f)
                        airPuff.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                        airPuff.snapTo(0f)
                    }
                }
            }
            launch {
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMedium),
                )
            }
        }
    }

    // Depot garage entry: vehicle backs smoothly into the sheltered bay while the shutter closes
    // and the warm overhead bay lamp flickers on, then settles at 0 FPS
    var lastDepotStateKey by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(vehicleKey, isDepotMode, isReducedMotion) {
        if (!isDepotMode) {
            val exitedDepot = lastDepotStateKey?.first == vehicleKey && lastDepotStateKey?.second == true
            lastDepotStateKey = vehicleKey to false
            if (exitedDepot) {
                arrivalSlide.snapTo(0f)
                popScale.snapTo(1f)
            }
            depotShutterProgress.snapTo(0f)
            depotShutterPeek.snapTo(0f)
            depotLampGlow.snapTo(0f)
            return@LaunchedEffect
        }
        val entryKey = vehicleKey to true
        val isTransition = lastDepotStateKey != entryKey
        lastDepotStateKey = entryKey
        if (isReducedMotion) {
            arrivalSlide.snapTo(0f)
            depotShutterProgress.snapTo(1f)
            depotShutterPeek.snapTo(0f)
            depotLampGlow.snapTo(1f)
            return@LaunchedEffect
        }
        if (isTransition) {
            depotShutterPeek.snapTo(0f)
            arrivalSlide.snapTo(-0.24f)
            depotShutterProgress.snapTo(0.18f)
            depotLampGlow.snapTo(0.2f)
            launch {
                arrivalSlide.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
            }
            launch {
                depotShutterProgress.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                depotShutterProgress.animateTo(0.94f, tween(50, easing = FastOutSlowInEasing))
                depotShutterProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
                )
            }
            launch {
                depotLampGlow.animateTo(1f, tween(80, easing = FastOutSlowInEasing))
                depotLampGlow.animateTo(0.58f, tween(65, easing = FastOutSlowInEasing))
                depotLampGlow.animateTo(1f, tween(115, easing = FastOutSlowInEasing))
            }
        } else {
            depotShutterProgress.snapTo(1f)
            depotLampGlow.snapTo(1f)
        }
    }

    // Moving choreography: lively, clearly legible rolling bursts followed by true 0-FPS calm rests
    LaunchedEffect(
        physics.motionState,
        physics.suspensionAmplitudeDp,
        physics.rollAmplitudeDeg,
        physics.suspensionHalfPeriodMs,
        physics.burstPauseMs,
        isReducedMotion,
        isResumed,
    ) {
        if (isReducedMotion || !isResumed || physics.motionState != VehicleBadgeMotionState.MOVING) {
            if (suspensionYDp.value != 0f) {
                suspensionYDp.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
            }
            if (rollDeg.value != 0f) {
                rollDeg.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
            }
            return@LaunchedEffect
        }

        val amp = physics.suspensionAmplitudeDp
        val pitchAmp = physics.rollAmplitudeDeg
        val halfMs = physics.suspensionHalfPeriodMs
        val restMs = physics.burstPauseMs
        var burstIdx = 0
        while (true) {
            // 1. Short, clearly readable rolling burst (~800ms): 2 springy suspension beats + crisp track glide
            val glideMs = (halfMs * 3.1f).roundToInt()
            launch {
                trackScroll.snapTo(0f)
                trackScroll.animateTo(1f, tween(glideMs, easing = LinearEasing))
            }
            // Beat 1: forward lean + springy suspension rise/rebound
            launch {
                rollDeg.animateTo(-pitchAmp, tween(halfMs, easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(-amp, tween(halfMs, easing = FastOutSlowInEasing))
            launch {
                rollDeg.animateTo(pitchAmp * 0.62f, tween((halfMs * 0.84f).roundToInt(), easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(amp * 0.44f, tween((halfMs * 0.84f).roundToInt(), easing = FastOutSlowInEasing))
            // Beat 2: crisp follow-up beat then clean level settle
            suspensionYDp.animateTo(-amp * 0.58f, tween((halfMs * 0.72f).roundToInt(), easing = FastOutSlowInEasing))
            launch {
                rollDeg.animateTo(0f, tween((halfMs * 0.78f).roundToInt(), easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(0f, tween((halfMs * 0.78f).roundToInt(), easing = FastOutSlowInEasing))

            // 2. True 0-FPS rest pause between rolling bursts (prevents continuous 90-120Hz GPU burn)
            delay(restMs + if (burstIdx % 2 == 0) 0L else 480L)
            burstIdx++
        }
    }

    // Rare mechanical "charm moments" (0 FPS between events):
    // - In depot: calm warm garage lamp breath or discreet amber position-light blink every ~8.5–10s
    // - Tram: 3-ray electric pantograph spark + collector bounce, or subtle concentric front bell wave
    // - Bus: pneumatic kneeling sigh + brake-air puff, or discrete amber terminus hazard blinks / glint+headlights
    LaunchedEffect(
        physics.motionState,
        physics.allowPlayfulIdleCue,
        isDepotMode,
        isTram,
        isReducedMotion,
        isResumed,
        vehicleKey,
    ) {
        if (isReducedMotion || !isResumed || physics.motionState == VehicleBadgeMotionState.WARNING) {
            if (headlightFlash.value != 0f) headlightFlash.snapTo(0f)
            if (pantographLift.value != 0f) pantographLift.snapTo(0f)
            if (pantographSpark.value != 0f) pantographSpark.snapTo(0f)
            if (bellWave.value != 0f) bellWave.snapTo(0f)
            if (hazardBlink.value != 0f) hazardBlink.snapTo(0f)
            if (airPuff.value != 0f) airPuff.snapTo(0f)
            return@LaunchedEffect
        }
        val isMovingLoop = physics.motionState == VehicleBadgeMotionState.MOVING
        val isParkedOrTerminus = physics.motionState == VehicleBadgeMotionState.AT_TERMINUS ||
            physics.motionState == VehicleBadgeMotionState.STATIONARY
        if (!isMovingLoop && !physics.allowPlayfulIdleCue) return@LaunchedEffect

        var cueIndex = abs(vehicleKey.hashCode()) % 3
        while (true) {
            if (isDepotMode) {
                delay(if (cueIndex % 2 == 0) 8_500L else 9_800L)
                if (cueIndex % 2 == 0) {
                    // Calm warm overhead garage lamp breath
                    depotLampGlow.animateTo(1.28f, tween(325, easing = FastOutSlowInEasing))
                    depotLampGlow.animateTo(1f, tween(325, easing = FastOutSlowInEasing))
                } else {
                    // Discreet single warm position-light pulse
                    headlightFlash.animateTo(0.56f, tween(150, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
                }
                cueIndex++
                continue
            }

            val waitMs = if (isMovingLoop) {
                when (cueIndex % 3) {
                    0 -> 4_400L
                    1 -> 5_600L
                    else -> 6_500L
                }
            } else {
                when (cueIndex % 3) {
                    0 -> 6_200L
                    1 -> 7_600L
                    else -> 8_800L
                }
            }
            delay(waitMs)

            if (isTram) {
                when {
                    isMovingLoop && cueIndex % 3 == 1 -> {
                        // Subtle concentric Torino tram bell acoustic wave + bright headlight blink
                        launch {
                            bellWave.snapTo(0f)
                            bellWave.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
                            bellWave.snapTo(0f)
                        }
                        headlightFlash.animateTo(0.95f, tween(90, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
                    }
                    isMovingLoop || cueIndex % 2 == 0 -> {
                        // 3-ray electric micro-spark at pantograph collector shoe + springy collector recoil
                        launch {
                            pantographSpark.snapTo(0f)
                            pantographSpark.animateTo(1f, tween(65, easing = FastOutSlowInEasing))
                            pantographSpark.animateTo(0.20f, tween(60, easing = FastOutSlowInEasing))
                            pantographSpark.animateTo(0.92f, tween(60, easing = FastOutSlowInEasing))
                            pantographSpark.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                        }
                        pantographLift.animateTo(1f, tween(95, easing = FastOutSlowInEasing))
                        pantographLift.animateTo(
                            0f,
                            spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
                        )
                    }
                    else -> {
                        // Discreet double headlight flash when parked
                        headlightFlash.animateTo(0.94f, tween(95, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0.12f, tween(85, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0.88f, tween(100, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
                    }
                }
            } else {
                when {
                    isParkedOrTerminus && cueIndex % 3 == 0 -> {
                        // Calm rhythmic amber hazard / turn-signal double blink at terminus or stop
                        repeat(2) {
                            hazardBlink.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
                            delay(130L)
                            hazardBlink.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
                            delay(160L)
                        }
                    }
                    cueIndex % 2 == 0 -> {
                        // Clearly legible pneumatic suspension kneeling sigh (~2.2dp dip + brake-air puff)
                        val dipDp = if (isMovingLoop) 2.15f else 2.25f
                        launch {
                            airPuff.snapTo(0f)
                            airPuff.animateTo(1f, tween(460, easing = FastOutSlowInEasing))
                            airPuff.snapTo(0f)
                        }
                        suspensionYDp.animateTo(dipDp, tween(220, easing = FastOutSlowInEasing))
                        suspensionYDp.animateTo(
                            0f,
                            spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessLow),
                        )
                    }
                    else -> {
                        // Quick double headlight blink + diagonal specular glint sweep across windows
                        launch {
                            glintSweep.snapTo(-1.15f)
                            glintSweep.animateTo(1.15f, tween(360, easing = FastOutSlowInEasing))
                            glintSweep.snapTo(0f)
                        }
                        headlightFlash.animateTo(0.96f, tween(85, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0.10f, tween(75, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0.92f, tween(90, easing = FastOutSlowInEasing))
                        headlightFlash.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                    }
                }
            }
            cueIndex++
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
        physics.motionState,
        physics.showCrowdedAccent,
        amberInk,
        orangeInk,
        redInk,
        isInDepot,
        isHistoricTram,
    ) {
        resolveIsoVehiclePalette(
            isExpressive = isExpressive,
            isDarkSurface = isDarkSurface,
            badgeAccent = badgeAccent,
            dirColors = dirColors,
            colorScheme = colorScheme,
            motionState = physics.motionState,
            showCrowdedAccent = physics.showCrowdedAccent,
            amberInk = amberInk,
            orangeInk = orangeInk,
            redInk = redInk,
            isInDepot = isInDepot,
            isHistoricTram = isHistoricTram,
        )
    }

    val pedestalShape = if (isExpressive) ExpressiveCookie7Shape else RoundedCornerShape(13.dp)
    val useVintageGlassPedestal = isHistoricTram && !hasWarning
    val glassFillBrush = remember(isExpressive, useVintageGlassPedestal) {
        if (isExpressive) {
            null
        } else if (useVintageGlassPedestal) {
            Brush.verticalGradient(
                colors = listOf(HistoricTramPalette.BurgundyTop, HistoricTramPalette.BurgundyBottom),
            )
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
    val latestHasWarning by rememberUpdatedState(hasWarning)
    val latestIsTram by rememberUpdatedState(isTram)
    val latestIsDepotMode by rememberUpdatedState(isDepotMode)

    // 2.5D touch interaction: consumes events cleanly without triggering popup drag/dismiss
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
                            val tilt = computeBadgeDragTilt(dx, dy, badgeSizePx)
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
                val curReducedMotion = latestIsReducedMotion
                val curHasWarning = latestHasWarning
                val curIsTram = latestIsTram
                val curIsDepotMode = latestIsDepotMode
                val tapHaptic = if (curIsTram && !curIsDepotMode && !curHasWarning) {
                    LightHapticKind.TRAM_BELL
                } else {
                    LightHapticKind.SELECT_BUS
                }
                performLightHaptic(view, tapHaptic)
                if (!curReducedMotion) {
                    if (curIsDepotMode) {
                        // Depot tap: shutter peek upward + warm lamp boost + double position-light check
                        val sideKick = if (startPos.x >= badgeSizePx * 0.5f) 12f else -12f
                        scope.launch {
                            popScale.animateTo(1.08f, tween(85, easing = FastOutSlowInEasing))
                            popScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium))
                        }
                        scope.launch {
                            tapRotY.animateTo(sideKick, tween(85, easing = FastOutSlowInEasing))
                            tapRotY.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow))
                        }
                        scope.launch {
                            tapRotX.animateTo(-8f, tween(85, easing = FastOutSlowInEasing))
                            tapRotX.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMediumLow))
                        }
                        scope.launch {
                            glintSweep.snapTo(-1.15f)
                            glintSweep.animateTo(1.15f, tween(340, easing = FastOutSlowInEasing))
                            glintSweep.snapTo(0f)
                        }
                        scope.launch {
                            depotShutterPeek.animateTo(1f, tween(150, easing = FastOutSlowInEasing))
                            delay(220L)
                            depotShutterPeek.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow),
                            )
                        }
                        scope.launch {
                            depotLampGlow.animateTo(1.35f, tween(130, easing = FastOutSlowInEasing))
                            delay(220L)
                            depotLampGlow.animateTo(1f, tween(260, easing = FastOutSlowInEasing))
                        }
                        scope.launch {
                            headlightFlash.animateTo(0.72f, tween(85, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.12f, tween(70, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.68f, tween(85, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0f, tween(175, easing = FastOutSlowInEasing))
                        }
                        if (curIsTram) {
                            scope.launch {
                                pantographLift.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
                                delay(140L)
                                pantographLift.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        } else {
                            scope.launch {
                                suspensionYDp.animateTo(1.35f, tween(90, easing = FastOutSlowInEasing))
                                suspensionYDp.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                            scope.launch {
                                airPuff.snapTo(0f)
                                airPuff.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
                                airPuff.snapTo(0f)
                            }
                        }
                    } else {
                        val sideKick = if (startPos.x >= badgeSizePx * 0.5f) 20f else -20f
                        scope.launch {
                            popScale.animateTo(1.16f, tween(85, easing = FastOutSlowInEasing))
                            popScale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium))
                        }
                        scope.launch {
                            tapRotY.animateTo(sideKick, tween(85, easing = FastOutSlowInEasing))
                            tapRotY.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = Spring.StiffnessMediumLow))
                        }
                        scope.launch {
                            tapRotX.animateTo(-14f, tween(85, easing = FastOutSlowInEasing))
                            tapRotX.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = Spring.StiffnessMediumLow))
                        }
                        scope.launch {
                            glintSweep.snapTo(-1.15f)
                            glintSweep.animateTo(1.15f, tween(340, easing = FastOutSlowInEasing))
                            glintSweep.snapTo(0f)
                        }
                        if (!curHasWarning) {
                            scope.launch {
                                headlightFlash.animateTo(1f, tween(80, easing = FastOutSlowInEasing))
                                headlightFlash.animateTo(0.12f, tween(70, easing = FastOutSlowInEasing))
                                headlightFlash.animateTo(0.96f, tween(85, easing = FastOutSlowInEasing))
                                headlightFlash.animateTo(0f, tween(175, easing = FastOutSlowInEasing))
                            }
                            if (curIsTram) {
                                scope.launch {
                                    pantographSpark.snapTo(0f)
                                    pantographSpark.animateTo(1f, tween(65, easing = FastOutSlowInEasing))
                                    pantographSpark.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
                                }
                                scope.launch {
                                    pantographLift.animateTo(1f, tween(95, easing = FastOutSlowInEasing))
                                    pantographLift.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
                                    )
                                }
                                scope.launch {
                                    bellWave.snapTo(0f)
                                    bellWave.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                                    bellWave.snapTo(0f)
                                }
                            } else {
                                scope.launch {
                                    suspensionYDp.animateTo(2.15f, tween(90, easing = FastOutSlowInEasing))
                                    suspensionYDp.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.44f, stiffness = Spring.StiffnessMedium),
                                    )
                                }
                                scope.launch {
                                    airPuff.snapTo(0f)
                                    airPuff.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                                    airPuff.snapTo(0f)
                                }
                                scope.launch {
                                    hazardBlink.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                                    delay(95L)
                                    hazardBlink.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val cameraDist = 11f * density.density

    // Outer container: ZERO .clip(...) so the emerging front nose, headlights & bell wave pop out!
    Box(
        modifier = modifier
            .size(outerSlotSize)
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        // Layer 1: Compact clipped portal pedestal (42dp Glass squircle / 45dp Expressive Cookie7)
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
                                    Modifier.border(1.15.dp, palette.pedestalBorder, pedestalShape)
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
                ),
        )

        // Layer 2: Option-A Portal Miniature — rear/top-right cleanly nested & masked inside pedestal,
        // ONLY front nose, bumper, headlights & light cones emerge boldly past the bottom-left edge!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = false
                    val totalRotX = normalizeBadgeSignedAngle180(dragRotX.value + tapRotX.value)
                        .coerceIn(-24f, 24f)
                    val totalRotY = normalizeBadgeSignedAngle180(dragRotY.value + tapRotY.value)
                        .coerceIn(-26f, 26f)
                    rotationX = totalRotX
                    rotationY = totalRotY
                    rotationZ = rollDeg.value + brakePitchDeg.value
                    scaleX = popScale.value
                    scaleY = popScale.value
                    cameraDistance = cameraDist
                }
                .drawWithCache {
                    val w = size.width
                    val h = size.height

                    // Build Option-A portal clip paths (cached once per size/theme — zero per-frame allocs):
                    // 1) innerPedestalPath: exact interior of Glass squircle or Expressive Cookie7
                    // 2) portalClipPath: Union(innerPedestalPath, frontExitOpening) so top/right/rear
                    //    stay strictly behind the pedestal rim while the front-left emerges unclipped!
                    val pedestalPx = pedestalSize.toPx()
                    val pedestalInsetPx = (w - pedestalPx) * 0.5f
                    val rimInsetPx = if (isExpressive) 0.65.dp.toPx() else 1.25.dp.toPx()
                    val innerSizePx = (pedestalPx - rimInsetPx * 2f).coerceAtLeast(1f)
                    val innerLeft = pedestalInsetPx + rimInsetPx
                    val innerTop = pedestalInsetPx + rimInsetPx
                    val innerPedestalPath = if (isExpressive) {
                        val outline = ExpressiveCookie7Shape.createOutline(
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
                    val frontExitOpening = Path().apply {
                        moveTo(-w * 0.68f, h * 0.28f)
                        lineTo(w * 0.08f, h * 0.28f)
                        lineTo(w * 0.58f, h * 0.90f)
                        lineTo(w * 0.58f, h * 1.68f)
                        lineTo(-w * 0.68f, h * 1.68f)
                        close()
                    }
                    val portalClipPath = Path.combine(
                        operation = PathOperation.Union,
                        path1 = innerPedestalPath,
                        path2 = frontExitOpening,
                    )

                    // Subtle recessed alcove vignette inside pedestal (top-right dark depth -> bottom-left floor)
                    val portalDepthBrush = Brush.linearGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (isDarkSurface) 0.26f else 0.10f),
                            Color.Transparent,
                        ),
                        start = Offset(innerLeft + innerSizePx, innerTop),
                        end = Offset(innerLeft + innerSizePx * 0.25f, innerTop + innerSizePx * 0.85f),
                    )

                    // Option-A isometric framing: rear stays 100% nested inside both Glass & Cookie7,
                    // while front nose + bumper + headlights emerge 4-5dp out the bottom-left portal!
                    val len = if (isTram) 1.82f else 1.54f
                    val wid = if (isTram) 0.62f else 0.72f
                    val zBase = if (isTram) 0.14f else 0.16f
                    val bodyH = if (isTram) 0.68f else 0.74f
                    val zTop = zBase + bodyH
                    val maxVisualZ = if (isTram) zTop + 0.38f else zTop + 0.11f

                    val framing = computeVehiclePortalFraming(
                        canvasWidthPx = w,
                        canvasHeightPx = h,
                        isTram = isTram,
                        len = len,
                        wid = wid,
                        maxVisualZ = maxVisualZ,
                    )
                    val isoScale = framing.isoScale
                    val originX = framing.originX
                    val originY = framing.originY

                    fun iso(x: Float, y: Float, z: Float): Offset =
                        projectIsoPoint(x, y, z, originX, originY, isoScale)

                    val bodyCornerR = (isoScale * 0.11f).coerceIn(2.0f, 5.2f)
                    val windowCornerR = (isoScale * 0.065f).coerceIn(1.2f, 3.0f)
                    val podCornerR = (isoScale * 0.075f).coerceIn(1.4f, 3.4f)

                    // Double soft shadow (wider elevated pedestal drop shadow + tight ground contact shadow)
                    val dropShadowPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(-0.16f, -0.18f, -0.05f),
                            iso(len + 0.14f, -0.18f, -0.05f),
                            iso(len + 0.14f, wid + 0.12f, -0.05f),
                            iso(-0.16f, wid + 0.12f, -0.05f),
                        ),
                        cornerRadiusPx = bodyCornerR * 1.4f,
                    )
                    val dropShadowBrush = Brush.radialGradient(
                        colors = listOf(palette.dropShadowColor, Color.Transparent),
                        center = iso(len * 0.48f, wid * 0.36f, -0.05f),
                        radius = len * 0.88f * isoScale,
                    )

                    val contactShadowPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(-0.05f, -0.05f, 0f),
                            iso(len + 0.05f, -0.05f, 0f),
                            iso(len + 0.05f, wid + 0.05f, 0f),
                            iso(-0.05f, wid + 0.05f, 0f),
                        ),
                        cornerRadiusPx = bodyCornerR,
                    )
                    val contactShadowBrush = Brush.radialGradient(
                        colors = listOf(palette.contactShadowColor, Color.Transparent),
                        center = iso(len * 0.50f, wid * 0.48f, 0f),
                        radius = len * 0.68f * isoScale,
                    )

                    val ambientGlowBrush = if (palette.ambientGlowColor.alpha > 0f) {
                        Brush.radialGradient(
                            colors = listOf(palette.ambientGlowColor, Color.Transparent),
                            center = iso(len * 0.48f, wid * 0.42f, zBase + bodyH * 0.45f),
                            radius = w * 0.48f,
                        )
                    } else {
                        null
                    }

                    // Helper to build one softly rounded isometric module (`[x0..x1]`)
                    data class SculptedModuleGeometry(
                        val flankPath: Path,
                        val nosePath: Path?,
                        val roofPath: Path,
                        val outerOutline: Path,
                        val flankStripe: Path,
                        val noseStripe: Path?,
                        val sideWindows: List<Path>,
                        val pRoofFL: Offset,
                        val pRoofFR: Offset,
                        val pBotFR: Offset,
                        val ridgeFront: Pair<Offset, Offset>,
                        val ridgeFlank: Pair<Offset, Offset>,
                        val ridgeVertical: Pair<Offset, Offset>,
                    )

                    fun buildModule(
                        x0: Float,
                        x1: Float,
                        rakeFront: Boolean,
                        windowSpans: List<Pair<Float, Float>>,
                    ): SculptedModuleGeometry {
                        val rake = if (rakeFront) (if (isTram) 0.11f else 0.09f) else 0f
                        val pRoofFL = iso(x0 + rake, wid, zTop)
                        val pRoofFR = iso(x0 + rake, 0f, zTop)
                        val pRoofRR = iso(x1, 0f, zTop)
                        val pRoofRL = iso(x1, wid, zTop)
                        val pBotFL = iso(x0, wid, zBase)
                        val pBotFR = iso(x0, 0f, zBase)
                        val pBotRR = iso(x1, 0f, zBase)

                        val roof = buildRoundedIsoPolyPath(listOf(pRoofFR, pRoofRR, pRoofRL, pRoofFL), bodyCornerR)
                        val nose = if (rakeFront) {
                            buildRoundedIsoPolyPath(listOf(pBotFR, pBotFL, pRoofFL, pRoofFR), bodyCornerR * 0.85f)
                        } else {
                            null
                        }
                        val flank = buildRoundedIsoPolyPath(listOf(pBotFR, pBotRR, pRoofRR, pRoofFR), bodyCornerR * 0.85f)
                        val silhouette = buildRoundedIsoPolyPath(
                            listOf(pBotFR, pBotFL, pRoofFL, pRoofRL, pRoofRR, pBotRR),
                            bodyCornerR * 0.92f,
                        )

                        val winZTop = zTop - 0.12f
                        val winZBot = zBase + bodyH * 0.32f
                        val wins = windowSpans.map { (wx0, wx1) ->
                            buildRoundedIsoPolyPath(
                                listOf(
                                    iso(wx0, 0f, winZBot),
                                    iso(wx1, 0f, winZBot),
                                    iso(wx1, 0f, winZTop),
                                    iso(wx0, 0f, winZTop),
                                ),
                                cornerRadiusPx = windowCornerR,
                            )
                        }

                        val stripeZTop = winZBot - 0.045f
                        val stripeZBot = stripeZTop - 0.08f
                        val fStripe = buildRoundedIsoPolyPath(
                            listOf(
                                iso(x0 + 0.02f, 0f, stripeZBot),
                                iso(x1 - 0.02f, 0f, stripeZBot),
                                iso(x1 - 0.02f, 0f, stripeZTop),
                                iso(x0 + 0.02f, 0f, stripeZTop),
                            ),
                            cornerRadiusPx = windowCornerR * 0.4f,
                        )
                        val nStripe = if (rakeFront) {
                            buildRoundedIsoPolyPath(
                                listOf(
                                    iso(x0 + rake * 0.16f, 0.02f, stripeZBot),
                                    iso(x0 + rake * 0.16f, wid - 0.02f, stripeZBot),
                                    iso(x0 + rake * 0.26f, wid - 0.02f, stripeZTop),
                                    iso(x0 + rake * 0.26f, 0.02f, stripeZTop),
                                ),
                                cornerRadiusPx = windowCornerR * 0.4f,
                            )
                        } else {
                            null
                        }

                        val ridgeInset = bodyCornerR * 1.32f
                        return SculptedModuleGeometry(
                            flankPath = flank,
                            nosePath = nose,
                            roofPath = roof,
                            outerOutline = silhouette,
                            flankStripe = fStripe,
                            noseStripe = nStripe,
                            sideWindows = wins,
                            pRoofFL = pRoofFL,
                            pRoofFR = pRoofFR,
                            pBotFR = pBotFR,
                            ridgeFront = insetSegment(pRoofFL, pRoofFR, ridgeInset),
                            ridgeFlank = insetSegment(pRoofFR, pRoofRR, ridgeInset),
                            ridgeVertical = insetSegment(pRoofFR, pBotFR, ridgeInset),
                        )
                    }

                    // Articulated 2-module Torino tram vs Sculpted single-body urban bus
                    val rearTramModule: SculptedModuleGeometry?
                    val frontModule: SculptedModuleGeometry
                    val bellowsSidePath: Path?
                    val bellowsRoofPath: Path?
                    val bellowsRibLines: List<Pair<Offset, Offset>>

                    if (isTram) {
                        rearTramModule = buildModule(
                            x0 = 1.00f,
                            x1 = len,
                            rakeFront = false,
                            windowSpans = listOf(1.09f to 1.38f, 1.44f to 1.73f),
                        )
                        frontModule = buildModule(
                            x0 = 0f,
                            x1 = 0.84f,
                            rakeFront = true,
                            windowSpans = listOf(0.14f to 0.45f, 0.51f to 0.78f),
                        )
                        // Recessed dark central accordion bellows linking the two tram modules
                        val bx0 = 0.80f
                        val bx1 = 1.03f
                        val byNear = 0.045f
                        val byFar = wid - 0.045f
                        val bzBot = zBase + 0.03f
                        val bzTop = zTop - 0.03f
                        bellowsSidePath = buildRoundedIsoPolyPath(
                            listOf(
                                iso(bx0, byNear, bzBot),
                                iso(bx1, byNear, bzBot),
                                iso(bx1, byNear, bzTop),
                                iso(bx0, byNear, bzTop),
                            ),
                            cornerRadiusPx = 1.2f,
                        )
                        bellowsRoofPath = buildRoundedIsoPolyPath(
                            listOf(
                                iso(bx0, byNear, bzTop),
                                iso(bx1, byNear, bzTop),
                                iso(bx1, byFar, bzTop),
                                iso(bx0, byFar, bzTop),
                            ),
                            cornerRadiusPx = 1.2f,
                        )
                        bellowsRibLines = listOf(0.86f, 0.92f, 0.98f).map { rx ->
                            iso(rx, byNear, bzBot + 0.02f) to iso(rx, byNear, bzTop - 0.01f)
                        }
                    } else {
                        rearTramModule = null
                        frontModule = buildModule(
                            x0 = 0f,
                            x1 = len,
                            rakeFront = true,
                            windowSpans = listOf(
                                0.13f to 0.36f, // front door glass
                                0.44f to 0.91f,
                                0.99f to 1.43f,
                            ),
                        )
                        bellowsSidePath = null
                        bellowsRoofPath = null
                        bellowsRibLines = emptyList()
                    }

                    // --- Bus-only sleek sculpted roof HVAC pods + protruding bumper ---
                    data class RoofPodPaths(val side: Path, val front: Path, val top: Path)
                    val busRoofPods: List<RoofPodPaths> = if (!isTram) {
                        listOf(0.32f to 0.76f, 0.92f to 1.32f).map { (px0, px1) ->
                            val py0 = 0.17f
                            val py1 = wid - 0.17f
                            val pz1 = zTop + 0.06f
                            RoofPodPaths(
                                side = buildRoundedIsoPolyPath(
                                    listOf(iso(px0, py0, zTop), iso(px1, py0, zTop), iso(px1, py0, pz1), iso(px0, py0, pz1)),
                                    podCornerR * 0.7f,
                                ),
                                front = buildRoundedIsoPolyPath(
                                    listOf(iso(px0, py0, zTop), iso(px0, py1, zTop), iso(px0, py1, pz1), iso(px0, py0, pz1)),
                                    podCornerR * 0.7f,
                                ),
                                top = buildRoundedIsoPolyPath(
                                    listOf(iso(px0, py0, pz1), iso(px1, py0, pz1), iso(px1, py1, pz1), iso(px0, py1, pz1)),
                                    podCornerR,
                                ),
                            )
                        }
                    } else {
                        emptyList()
                    }

                    val frontBumperPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(-0.04f, 0.02f, zBase - 0.01f),
                            iso(-0.04f, wid - 0.02f, zBase - 0.01f),
                            iso(0.01f, wid - 0.02f, zBase + 0.075f),
                            iso(0.01f, 0.02f, zBase + 0.075f),
                        ),
                        cornerRadiusPx = windowCornerR * 0.75f,
                    )

                    // --- Front Nose: Slim LED line display + Larger Rounded Panoramic Windshield ---
                    val frontRake = if (isTram) 0.11f else 0.09f
                    val ledZTop = zTop - 0.05f
                    val ledZBot = zTop - 0.125f
                    val ledPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(frontRake * 0.80f, wid * 0.15f, ledZBot),
                            iso(frontRake * 0.80f, wid * 0.85f, ledZBot),
                            iso(frontRake * 0.93f, wid * 0.85f, ledZTop),
                            iso(frontRake * 0.93f, wid * 0.15f, ledZTop),
                        ),
                        cornerRadiusPx = windowCornerR * 0.6f,
                    )

                    val windZTop = ledZBot - 0.028f
                    val windZBot = zBase + bodyH * 0.28f
                    val windshieldPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(frontRake * 0.28f, wid * 0.085f, windZBot),
                            iso(frontRake * 0.28f, wid * 0.915f, windZBot),
                            iso(frontRake * 0.74f, wid * 0.915f, windZTop),
                            iso(frontRake * 0.74f, wid * 0.085f, windZTop),
                        ),
                        cornerRadiusPx = windowCornerR,
                    )

                    // Diagonal specular glass reflection bands clipped cleanly to windshield & side windows
                    val wFrontCenter = iso(frontRake * 0.5f, wid * 0.5f, (windZTop + windZBot) * 0.5f)
                    val glintBandW = wid * 0.24f * isoScale
                    val glintH = (windZTop - windZBot + wid * ISO_SIN) * 1.4f * isoScale
                    val windshieldGlintPath = Path().apply {
                        val skew = glintH * 0.35f
                        moveTo(wFrontCenter.x - glintBandW * 0.5f + skew, wFrontCenter.y - glintH * 0.65f)
                        lineTo(wFrontCenter.x + glintBandW * 0.5f + skew, wFrontCenter.y - glintH * 0.65f)
                        lineTo(wFrontCenter.x + glintBandW * 0.5f - skew, wFrontCenter.y + glintH * 0.65f)
                        lineTo(wFrontCenter.x - glintBandW * 0.5f - skew, wFrontCenter.y + glintH * 0.65f)
                        close()
                    }

                    val windshieldGlintBrush =
                        glassStreakBrush(palette.glintColor, wFrontCenter, glintBandW, lean = 0.70f / 1.3f)

                    val allSideWindows = buildList {
                        rearTramModule?.sideWindows?.let { addAll(it) }
                        addAll(frontModule.sideWindows)
                    }
                    val allSideWindowsClip = Path().apply {
                        for (win in allSideWindows) addPath(win)
                    }
                    val flankCenter = iso(len * 0.48f, 0f, zBase + bodyH * 0.62f)
                    val sideGlintPath = Path().apply {
                        val bw = len * 0.16f * isoScale
                        val bh = bodyH * 1.55f * isoScale
                        val skew = bh * 0.30f
                        moveTo(flankCenter.x - bw * 0.5f + skew, flankCenter.y - bh * 0.65f)
                        lineTo(flankCenter.x + bw * 0.5f + skew, flankCenter.y - bh * 0.65f)
                        lineTo(flankCenter.x + bw * 0.5f - skew, flankCenter.y + bh * 0.65f)
                        lineTo(flankCenter.x - bw * 0.5f - skew, flankCenter.y + bh * 0.65f)
                        close()
                    }

                    val sideGlintBrush =
                        glassStreakBrush(palette.glintColor, flankCenter, len * 0.16f * isoScale, lean = 0.60f / 1.3f)

                    // Lights on inside: warm at the bottom of the side windows, gone at the top. The gradient is at a right
                    // angle to the slanted window line, so every window gets the same light.
                    val cabinLow = iso(0f, 0f, zBase + bodyH * 0.32f)
                    val cabinHigh = iso(0f, 0f, zTop - 0.12f)
                    val windowLine = iso(len, 0f, zBase + bodyH * 0.32f) - cabinLow
                    val upwards = Offset(windowLine.y, -windowLine.x) / hypot(windowLine.x, windowLine.y)
                    val cabinHeight = (cabinHigh - cabinLow).let { it.x * upwards.x + it.y * upwards.y }
                    val cabinLightBrush = Brush.linearGradient(
                        colors = listOf(CABIN_LIGHT, CABIN_LIGHT.copy(alpha = 0f)),
                        start = cabinLow,
                        end = cabinLow + upwards * cabinHeight,
                    )

                    // --- Soft Warm Oval Headlights + Unclipped Smoothly Fading Light Cones ---
                    val lampZ = zBase + bodyH * 0.17f
                    val leftLampPos = iso(0.01f, wid * 0.78f, lampZ)
                    val rightLampPos = iso(0.01f, wid * 0.22f, lampZ)
                    val lampRx = (isoScale * 0.072f).coerceIn(1.5f, 3.3f)
                    val lampRy = (isoScale * 0.052f).coerceIn(1.2f, 2.5f)

                    // Three cones one inside the other: the light is stronger in the middle and its sides have no hard edge
                    fun beamCones(lamp: Offset, centerY: Float, halfWidth: Float): List<Path> =
                        listOf(1.18f, 0.80f, 0.42f).map { spread ->
                            Path().apply {
                                val b1 = iso(-0.40f, centerY + halfWidth * spread, 0.01f)
                                val b2 = iso(-0.40f, centerY - halfWidth * spread, 0.01f)
                                moveTo(lamp.x, lamp.y)
                                lineTo(b1.x, b1.y)
                                lineTo(b2.x, b2.y)
                                close()
                            }
                        }
                    val beamPaths = beamCones(leftLampPos, wid * 0.73f, wid * 0.23f) +
                        beamCones(rightLampPos, wid * 0.23f, wid * 0.25f)
                    // Fades smoothly to 0 alpha well before reaching any card edge — ZERO clipping!
                    val beamBrush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to palette.headlightBeam.copy(alpha = 0.22f),
                            0.55f to palette.headlightBeam.copy(alpha = 0.09f),
                            1.0f to palette.headlightBeam.copy(alpha = 0f),
                        ),
                        start = iso(0f, wid * 0.5f, lampZ),
                        end = iso(-0.40f, wid * 0.5f, 0f),
                    )

                    // Wheels / rail bogies
                    val wheelPositionsX = if (isTram) listOf(0.36f, 1.44f) else listOf(0.36f, 1.18f)
                    val wheelCenters = wheelPositionsX.map { wx -> iso(wx, 0.02f, zBase * 0.72f) }
                    val wheelRx = (if (isTram) 0.125f else 0.145f) * isoScale
                    val wheelRy = (if (isTram) 0.10f else 0.125f) * isoScale

                    // Cached brushes & strokes (zero per-frame allocations)
                    val roofBrush = Brush.linearGradient(
                        colors = listOf(palette.roofFront, palette.roofRear),
                        start = frontModule.pRoofFR,
                        end = iso(len, wid, zTop),
                    )
                    val noseBrush = Brush.verticalGradient(
                        colors = listOf(palette.noseTop, palette.noseBottom),
                        startY = frontModule.pRoofFL.y,
                        endY = frontModule.pBotFR.y,
                    )
                    val flankBrush = Brush.linearGradient(
                        colors = listOf(palette.flankTop, palette.flankBottom),
                        start = frontModule.pRoofFR,
                        end = iso(len, 0f, zBase),
                    )
                    val glassBrush = Brush.linearGradient(
                        colors = listOf(palette.glassTop, palette.glassBottom),
                        start = frontModule.pRoofFR,
                        end = iso(0f, wid, zBase),
                    )

                    val ridgeStrokeWidth = (w * 0.017f).coerceIn(0.95f, 1.9f)
                    val outlineStroke = Stroke(width = (w * 0.015f).coerceIn(0.85f, 1.6f), join = StrokeJoin.Round)
                    val pantoStrokeWidth = (w * 0.020f).coerceIn(1.1f, 2.2f)
                    val trackStrokeWidth = (w * 0.015f).coerceIn(0.85f, 1.5f)
                    val ribStrokeWidth = (w * 0.011f).coerceIn(0.7f, 1.2f)
                    val bellOuterStroke = Stroke(width = (w * 0.016f).coerceIn(0.9f, 1.8f), cap = StrokeCap.Round)
                    val bellInnerStroke = Stroke(width = (w * 0.012f).coerceIn(0.7f, 1.4f), cap = StrokeCap.Round)

                    // Bus discrete amber turn-signal / hazard corners + rear brake-air puff anchor
                    val hazardLeftPos = iso(0.005f, wid * 0.90f, lampZ + 0.015f)
                    val hazardRightPos = iso(0.005f, wid * 0.10f, lampZ + 0.015f)
                    val hazardR = (isoScale * 0.044f).coerceIn(1.0f, 2.2f)
                    val puffOrigin = iso(1.06f, -0.02f, zBase * 0.65f)

                    // Tram concentric acoustic bell ripple anchor just ahead of front nose
                    val bellOrigin = iso(-0.07f, wid * 0.50f, zBase + bodyH * 0.34f)

                    // Subtle steel rails beneath tram (clipped strictly inside pedestal bay)
                    val rail1Start = iso(-0.24f, wid * 0.22f, 0f)
                    val rail1End = iso(len + 0.32f, wid * 0.22f, 0f)
                    val rail2Start = iso(-0.24f, wid * 0.78f, 0f)
                    val rail2End = iso(len + 0.32f, wid * 0.78f, 0f)

                    // Arrival slide vector along isometric track (+x direction = emerging out of upper-right portal)
                    val arrivalVecX = ISO_COS * isoScale * 0.94f
                    val arrivalVecY = -ISO_SIN * isoScale * 0.94f

                    // True 3/4 isometric open cantilevered GTT depot canopy sharing the exact 29° frame
                    // (ZERO per-frame Path/Brush/Stroke allocations inside onDrawBehind!)
                    val depotMetrics = computeDepotPortalMetrics(
                        isTram = isTram,
                        len = len,
                        wid = wid,
                        zTop = zTop,
                    )
                    val depotParkDx = if (isDepotMode) ISO_COS * isoScale * depotMetrics.parkShiftX else 0f
                    val depotParkDy = if (isDepotMode) -ISO_SIN * isoScale * depotMetrics.parkShiftX else 0f
                    val depotBusRestBouncePx = if (isDepotMode && !isTram) 0.65.dp.toPx() else 0f

                    fun depotIso(x: Float, y: Float, z: Float): Offset =
                        projectIsoPoint(x + depotMetrics.parkShiftX, y, z, originX, originY, isoScale)

                    fun isoQuadPath(pts: List<Offset>): Path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        close()
                    }

                    val dXp = depotMetrics.portalX
                    val dXr = depotMetrics.rearX
                    val dYr = depotMetrics.rightY
                    val dYl = depotMetrics.leftY
                    val dZBot = depotMetrics.lintelZ
                    val dZTop = depotMetrics.roofZ
                    val dPillarW = 0.078f

                    // Architectural brushed steel-graphite GTT depot canopy with warm amber eave stripe & bay glow
                    val canopyTopA = when {
                        isExpressive && !isDarkSurface -> Color(0xFF8B9BB2)
                        isExpressive -> Color(0xFF5E6F88)
                        else -> Color(0xFF51627C)
                    }
                    val canopyTopB = when {
                        isExpressive && !isDarkSurface -> Color(0xFF66768E)
                        isExpressive -> Color(0xFF3E4C63)
                        else -> Color(0xFF344259)
                    }
                    val canopyFasciaA = when {
                        isExpressive && !isDarkSurface -> Color(0xFF4F5E74)
                        isExpressive -> Color(0xFF354257)
                        else -> Color(0xFF2D394D)
                    }
                    val canopyFasciaB = when {
                        isExpressive && !isDarkSurface -> Color(0xFF39465A)
                        isExpressive -> Color(0xFF242E3F)
                        else -> Color(0xFF1E2738)
                    }
                    val canopySideA = when {
                        isExpressive && !isDarkSurface -> Color(0xFF3D4A5E)
                        isExpressive -> Color(0xFF283244)
                        else -> Color(0xFF212B3B)
                    }
                    val canopySideB = when {
                        isExpressive && !isDarkSurface -> Color(0xFF293344)
                        isExpressive -> Color(0xFF19212E)
                        else -> Color(0xFF151C28)
                    }
                    val canopySoffitColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFF1D2533)
                        isExpressive -> Color(0xFF121822)
                        else -> Color(0xFF0E131D)
                    }
                    val canopyPillarFrontColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFF58677C)
                        isExpressive -> Color(0xFF526176)
                        else -> Color(0xFF49576C)
                    }
                    val canopyPillarSideColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFF364152)
                        isExpressive -> Color(0xFF313C4E)
                        else -> Color(0xFF2A3445)
                    }
                    val canopyApronColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFF3A4659).copy(alpha = 0.16f)
                        isExpressive -> Color(0xFF0E131D).copy(alpha = 0.56f)
                        else -> Color(0xFF0A0D14).copy(alpha = 0.58f)
                    }
                    val canopyEaveStripeColor = if (isExpressive && !isDarkSurface) Color(0xFFF5B72E) else amberInk
                    val canopyRidgeColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFFF2F7FF).copy(alpha = 0.76f)
                        isExpressive -> Color(0xFFE2ECFA).copy(alpha = 0.64f)
                        else -> Color(0xFFDCE8F8).copy(alpha = 0.58f)
                    }
                    val canopyOutlineColor = when {
                        isExpressive && !isDarkSurface -> Color(0xFF1B2433).copy(alpha = 0.46f)
                        isExpressive -> Color(0xFF0A0E16).copy(alpha = 0.68f)
                        else -> Color(0xFF070A10).copy(alpha = 0.70f)
                    }
                    val canopyBayLightColor = if (isExpressive && !isDarkSurface) Color(0xFFFFCF6E) else palette.depotBayLight
                    val canopySkylightColor = (if (isExpressive && !isDarkSurface) Color.White else Color(0xFFFFE5B0))
                        .copy(alpha = if (isDarkSurface) 0.22f else 0.40f)
                    val canopySafetySideColor = lerp(amberInk, Color.Black, 0.18f).copy(alpha = 0.94f)
                    val canopySafetyFrontColor = amberInk.copy(alpha = 0.98f)
                    val canopyFloorStripeColor = if (isExpressive && !isDarkSurface) canopyEaveStripeColor else palette.depotFloorStripe

                    fun buildPillar(px: Float, py: Float): CanopyPillarPaths {
                        val sz0 = 0.07f
                        val sz1 = 0.22f
                        val side = isoQuadPath(
                            listOf(
                                depotIso(px, py, 0f),
                                depotIso(px + dPillarW, py, 0f),
                                depotIso(px + dPillarW, py, dZBot),
                                depotIso(px, py, dZBot),
                            ),
                        )
                        val front = isoQuadPath(
                            listOf(
                                depotIso(px, py, 0f),
                                depotIso(px, py + dPillarW, 0f),
                                depotIso(px, py + dPillarW, dZBot),
                                depotIso(px, py, dZBot),
                            ),
                        )
                        val sSide = isoQuadPath(
                            listOf(
                                depotIso(px, py, sz0),
                                depotIso(px + dPillarW, py, sz0),
                                depotIso(px + dPillarW, py, sz1),
                                depotIso(px, py, sz1),
                            ),
                        )
                        val sFront = isoQuadPath(
                            listOf(
                                depotIso(px, py, sz0),
                                depotIso(px, py + dPillarW, sz0),
                                depotIso(px, py + dPillarW, sz1),
                                depotIso(px, py, sz1),
                            ),
                        )
                        val out = isoQuadPath(
                            listOf(
                                depotIso(px, py + dPillarW, 0f),
                                depotIso(px, py, 0f),
                                depotIso(px + dPillarW, py, 0f),
                                depotIso(px + dPillarW, py, dZBot),
                                depotIso(px, py, dZBot),
                                depotIso(px, py + dPillarW, dZBot),
                            ),
                        )
                        return CanopyPillarPaths(side, front, sSide, sFront, out)
                    }

                    // Background bay apron, warm stall lines, ambient warm wash & far-side steel columns
                    val depotApronPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp - 0.14f, dYr, 0f),
                                depotIso(dXr + 0.06f, dYr, 0f),
                                depotIso(dXr + 0.06f, dYl, 0f),
                                depotIso(dXp - 0.14f, dYl, 0f),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotStallLines = if (isDepotMode) {
                        listOf(
                            Triple(depotIso(dXp - 0.10f, dYr + 0.04f, 0f), depotIso(dXp - 0.10f, dYl - 0.04f, 0f), 0.78f),
                            Triple(depotIso(dXp - 0.10f, dYr + 0.04f, 0f), depotIso(dXr - 0.02f, dYr + 0.04f, 0f), 0.56f),
                            Triple(depotIso(dXp - 0.10f, dYl - 0.04f, 0f), depotIso(dXr - 0.02f, dYl - 0.04f, 0f), 0.44f),
                        )
                    } else {
                        emptyList()
                    }
                    val depotFloorStrokeWidth = (trackStrokeWidth * 1.15f).coerceIn(1.0f, 1.8f)
                    val depotWarmPoolBrush = if (isDepotMode) {
                        Brush.radialGradient(
                            colors = listOf(
                                canopyBayLightColor.copy(alpha = if (isDarkSurface) 0.24f else 0.18f),
                                Color.Transparent,
                            ),
                            center = Offset(innerLeft + innerSizePx * 0.62f, innerTop + innerSizePx * 0.28f),
                            radius = (innerSizePx * 0.65f).coerceAtLeast(1f),
                        )
                    } else {
                        null
                    }
                    val bayLightWashPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp + 0.04f, dYr + 0.06f, 0f),
                                depotIso(dXp + 0.04f, dYl - 0.06f, 0f),
                                depotIso(dXp + 0.04f, dYl - 0.04f, dZBot),
                                depotIso(dXp + 0.04f, dYr + 0.04f, dZBot),
                            ),
                        )
                    } else {
                        null
                    }
                    val bayLightWashBrush = if (isDepotMode) {
                        Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to canopyBayLightColor.copy(alpha = if (isDarkSurface) 0.26f else 0.18f),
                                0.65f to canopyBayLightColor.copy(alpha = 0.08f),
                                1.0f to Color.Transparent,
                            ),
                            start = depotIso(dXp + 0.04f, (dYr + dYl) * 0.5f, dZBot),
                            end = depotIso(dXp + 0.04f, (dYr + dYl) * 0.5f, 0f),
                        )
                    } else {
                        null
                    }
                    val depotBackLeftPillar = if (isDepotMode) buildPillar(dXr - dPillarW - 0.04f, dYl - dPillarW - 0.03f) else null
                    val depotFrontLeftPillar = if (isDepotMode) buildPillar(dXp + 0.05f, dYl - dPillarW - 0.03f) else null

                    // Foreground open cantilevered canopy: right steel columns, footing plate, soffit, fascia, roof & skylight
                    val depotFrontRightFootingPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp - 0.01f, dYr - 0.04f, 0f),
                                depotIso(dXp + dPillarW + 0.08f, dYr - 0.04f, 0f),
                                depotIso(dXp + dPillarW + 0.08f, dYr + dPillarW + 0.04f, 0f),
                                depotIso(dXp - 0.01f, dYr + dPillarW + 0.04f, 0f),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotFrontRightPillar = if (isDepotMode) buildPillar(dXp + 0.04f, dYr) else null
                    val depotBackRightPillar = if (isDepotMode) buildPillar(dXr - dPillarW - 0.04f, dYr) else null
                    val depotSoffitPath = if (isDepotMode) {
                        val soffitH = 0.028f
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYr, dZBot - soffitH),
                                depotIso(dXp, dYl, dZBot - soffitH),
                                depotIso(dXp, dYl, dZBot),
                                depotIso(dXp, dYr, dZBot),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotRightFasciaPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYr, dZBot),
                                depotIso(dXr, dYr, dZBot),
                                depotIso(dXr, dYr, dZTop),
                                depotIso(dXp, dYr, dZTop),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotRightFasciaBrush = if (isDepotMode) {
                        Brush.verticalGradient(
                            colors = listOf(canopySideA, canopySideB),
                            startY = depotIso(dXp, dYr, dZTop).y,
                            endY = depotIso(dXp, dYr, dZBot).y,
                        )
                    } else {
                        null
                    }
                    val depotFasciaPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYr, dZBot),
                                depotIso(dXp, dYl, dZBot),
                                depotIso(dXp, dYl, dZTop),
                                depotIso(dXp, dYr, dZTop),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotFasciaBrush = if (isDepotMode) {
                        Brush.linearGradient(
                            colors = listOf(canopyFasciaA, canopyFasciaB),
                            start = depotIso(dXp, dYl, dZTop),
                            end = depotIso(dXp, dYr, dZBot),
                        )
                    } else {
                        null
                    }
                    val depotEaveStripePath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYr + 0.015f, dZBot + 0.018f),
                                depotIso(dXp, dYl - 0.015f, dZBot + 0.018f),
                                depotIso(dXp, dYl - 0.015f, dZBot + 0.048f),
                                depotIso(dXp, dYr + 0.015f, dZBot + 0.048f),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotRoofPath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYr, dZTop),
                                depotIso(dXr, dYr, dZTop),
                                depotIso(dXr, dYl, dZTop),
                                depotIso(dXp, dYl, dZTop),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotRoofBrush = if (isDepotMode) {
                        Brush.linearGradient(
                            colors = listOf(canopyTopA, canopyTopB),
                            start = depotIso(dXp, dYl, dZTop),
                            end = depotIso(dXr, dYr, dZTop),
                        )
                    } else {
                        null
                    }
                    val depotRoofSeams = if (isDepotMode) {
                        listOf(0.34f, 0.68f).map { frac ->
                            val sx = dXp + (dXr - dXp) * frac
                            depotIso(sx, dYr + 0.04f, dZTop) to depotIso(sx, dYl - 0.04f, dZTop)
                        }
                    } else {
                        emptyList()
                    }
                    val depotSkylightPath = if (isDepotMode) {
                        val skyX0 = dXp + (dXr - dXp) * 0.38f
                        val skyX1 = dXp + (dXr - dXp) * 0.64f
                        isoQuadPath(
                            listOf(
                                depotIso(skyX0, dYr + 0.14f, dZTop),
                                depotIso(skyX1, dYr + 0.14f, dZTop),
                                depotIso(skyX1, dYl - 0.14f, dZTop),
                                depotIso(skyX0, dYl - 0.14f, dZTop),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotCanopyOutlinePath = if (isDepotMode) {
                        isoQuadPath(
                            listOf(
                                depotIso(dXp, dYl, dZBot),
                                depotIso(dXp, dYr, dZBot),
                                depotIso(dXr, dYr, dZBot),
                                depotIso(dXr, dYr, dZTop),
                                depotIso(dXr, dYl, dZTop),
                                depotIso(dXp, dYl, dZTop),
                            ),
                        )
                    } else {
                        null
                    }
                    val depotFrontEaveRidge = if (isDepotMode) {
                        insetSegment(depotIso(dXp, dYl, dZTop), depotIso(dXp, dYr, dZTop), bodyCornerR * 0.45f)
                    } else {
                        null
                    }
                    val depotRightEaveRidge = if (isDepotMode) {
                        insetSegment(depotIso(dXp, dYr, dZTop), depotIso(dXr, dYr, dZTop), bodyCornerR * 0.45f)
                    } else {
                        null
                    }
                    val depotBayLampPos = if (isDepotMode) {
                        depotIso(dXp - 0.008f, (dYr + dYl) * 0.5f, (dZBot + dZTop) * 0.54f)
                    } else {
                        null
                    }
                    val depotBayLampRx = (isoScale * 0.072f).coerceIn(1.4f, 3.2f)
                    val depotBayLampRy = (isoScale * 0.036f).coerceIn(0.8f, 1.6f)
                    val depotSeamStrokeWidth = (w * 0.010f).coerceIn(0.75f, 1.15f)
                    val depotPillarStroke = Stroke(width = (outlineStroke.width * 0.88f).coerceAtLeast(0.55f), join = StrokeJoin.Round)

                    onDrawBehind {
                        val bouncePx = suspensionYDp.value * this.density + depotBusRestBouncePx
                        val flash = headlightFlash.value.coerceIn(0f, 1f)
                        val pantoExtraZ = pantographLift.value.coerceIn(0f, 1f) * 0.105f
                        val spark = pantographSpark.value.coerceIn(0f, 1f)
                        val bellT = bellWave.value.coerceIn(0f, 1f)
                        val hazard = hazardBlink.value.coerceIn(0f, 1f)
                        val puffT = airPuff.value.coerceIn(0f, 1f)
                        val slide = arrivalSlide.value.coerceIn(-0.6f, 1.2f)
                        val slideDx = arrivalVecX * slide
                        val slideDy = arrivalVecY * slide
                        val glintNorm = computeWindshieldGlintShift(
                            rotXDeg = dragRotX.value + tapRotX.value,
                            rotYDeg = dragRotY.value + tapRotY.value,
                            tapSweep = glintSweep.value,
                        )
                        val glintShiftPx = glintNorm * (wid * 0.42f * isoScale)
                        val scrollFrac = trackScroll.value.coerceIn(0f, 1f)

                        // 1. Interior pedestal bay: recessed depth shading + backlight glow + rails/dashes
                        //    Strictly clipped to innerPedestalPath so tracks & glow never spill outside!
                        clipPath(innerPedestalPath) {
                            drawRect(brush = portalDepthBrush)
                            if (ambientGlowBrush != null) {
                                drawRect(brush = ambientGlowBrush)
                            }
                            if (isDepotMode) {
                                depotWarmPoolBrush?.let { drawRect(brush = it) }
                                depotApronPath?.let { drawPath(path = it, color = canopyApronColor) }
                                for ((sStart, sEnd, sAlpha) in depotStallLines) {
                                    drawLine(
                                        color = canopyFloorStripeColor,
                                        start = sStart,
                                        end = sEnd,
                                        strokeWidth = depotFloorStrokeWidth,
                                        cap = StrokeCap.Round,
                                        alpha = sAlpha,
                                    )
                                }
                            }
                            if (isTram) {
                                drawLine(
                                    color = palette.trackLineColor,
                                    start = rail1Start,
                                    end = rail1End,
                                    strokeWidth = trackStrokeWidth,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.trackLineColor.copy(alpha = palette.trackLineColor.alpha * 0.72f),
                                    start = rail2Start,
                                    end = rail2End,
                                    strokeWidth = trackStrokeWidth,
                                    cap = StrokeCap.Round,
                                )
                            }
                            if (isDepotMode) {
                                val lampGlowBg = depotLampGlow.value.coerceIn(0f, 1.5f)
                                if (lampGlowBg > 0.02f && bayLightWashPath != null && bayLightWashBrush != null) {
                                    drawPath(
                                        path = bayLightWashPath,
                                        brush = bayLightWashBrush,
                                        alpha = (0.85f * lampGlowBg).coerceIn(0f, 1f),
                                    )
                                }
                                depotBackLeftPillar?.let {
                                    drawCanopyPillar(
                                        sideFace = it.sideFace,
                                        frontFace = it.frontFace,
                                        safetySide = it.safetySide,
                                        safetyFront = it.safetyFront,
                                        outline = it.outline,
                                        frontColor = canopyPillarFrontColor,
                                        sideColor = canopyPillarSideColor,
                                        safetySideColor = canopySafetySideColor,
                                        safetyFrontColor = canopySafetyFrontColor,
                                        outlineColor = canopyOutlineColor,
                                        outlineStroke = depotPillarStroke,
                                    )
                                }
                                depotFrontLeftPillar?.let {
                                    drawCanopyPillar(
                                        sideFace = it.sideFace,
                                        frontFace = it.frontFace,
                                        safetySide = it.safetySide,
                                        safetyFront = it.safetyFront,
                                        outline = it.outline,
                                        frontColor = canopyPillarFrontColor,
                                        sideColor = canopyPillarSideColor,
                                        safetySideColor = canopySafetySideColor,
                                        safetyFrontColor = canopySafetyFrontColor,
                                        outlineColor = canopyOutlineColor,
                                        outlineStroke = depotPillarStroke,
                                    )
                                }
                            }
                            if (physics.motionState == VehicleBadgeMotionState.MOVING && scrollFrac > 0.001f && scrollFrac < 0.999f) {
                                val dashCount = 3
                                for (i in 0 until dashCount) {
                                    val t = (i.toFloat() / dashCount + scrollFrac) % 1f
                                    val x0 = -0.10f + t * (len + 0.24f)
                                    val x1 = x0 + 0.17f
                                    val edgeFade = (1f - abs(t - 0.5f) * 2f).coerceIn(0f, 1f)
                                    drawLine(
                                        color = palette.trackLineColor.copy(alpha = palette.trackLineColor.alpha * edgeFade),
                                        start = iso(x0, -0.14f, 0f),
                                        end = iso(x1, -0.14f, 0f),
                                        strokeWidth = trackStrokeWidth,
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }

                        // 2. Vehicle Layer:
                        //    ALWAYS use Option-A portalClipPath (including in depot!) so the front nose
                        //    emerges completely unclipped in true 3D across both Liquid Glass & Expressive Cookie7!
                        clipPath(portalClipPath) {
                            translate(left = slideDx + depotParkDx, top = slideDy + depotParkDy) {
                                // Double pop-out shadow: elevated drop shadow across lower-left lip + contact shadow
                                drawPath(path = dropShadowPath, brush = dropShadowBrush)
                                drawPath(path = contactShadowPath, brush = contactShadowBrush)

                                // Headlight cones: active on road; OFF in depot except subtle check-lamp pulse on tap
                                if (!isDepotMode) {
                                    val beamAlpha = (palette.headlightBaseAlpha * 0.80f + flash * 0.45f).coerceIn(0f, 1f)
                                    for (beam in beamPaths) drawPath(path = beam, brush = beamBrush, alpha = beamAlpha)
                                } else if (flash > 0.05f) {
                                    val checkBeamAlpha = (flash * 0.24f).coerceIn(0f, 0.26f)
                                    for (beam in beamPaths) drawPath(path = beam, brush = beamBrush, alpha = checkBeamAlpha)
                                }

                                // Bus pneumatic brake-air condensation puff near rear axle
                                if (!isTram && puffT > 0.01f && puffT < 0.99f) {
                                    val puffAlpha = ((1f - puffT) * (1f - puffT)).coerceIn(0f, 1f)
                                    val baseR = isoScale * 0.065f
                                    for (idx in 0..2) {
                                        val stagger = (puffT * 1.25f - idx * 0.14f).coerceIn(0f, 1f)
                                        if (stagger > 0.01f) {
                                            val driftX = puffOrigin.x + (0.08f + idx * 0.07f + stagger * 0.24f) * isoScale
                                            val driftY = puffOrigin.y - (0.02f + idx * 0.05f + stagger * 0.16f) * isoScale
                                            val r = baseR * (0.72f + stagger * 0.85f + idx * 0.15f)
                                            drawCircle(
                                                color = palette.airPuffColor,
                                                radius = r,
                                                center = Offset(driftX, driftY),
                                                alpha = (puffAlpha * (1f - idx * 0.20f)).coerceIn(0f, 1f),
                                            )
                                        }
                                    }
                                }

                                // Wheels / rail bogies (subtle 28% suspension travel)
                                translate(top = bouncePx * 0.28f) {
                                    for (center in wheelCenters) {
                                        drawIsoWheel(
                                            center = center,
                                            rx = wheelRx,
                                            ry = wheelRy,
                                            tireColor = palette.wheelDark,
                                            hubColor = palette.wheelHub,
                                        )
                                    }
                                }

                                // Main sculpted 3D chassis riding on mechanical suspension
                                translate(top = bouncePx) {
                                    // A. Rear tram module + dark central articulated accordion bellows (back-to-front painter's order!)
                                    if (rearTramModule != null && bellowsSidePath != null && bellowsRoofPath != null) {
                                        drawPath(path = rearTramModule.outerOutline, color = palette.flankTop)
                                        drawPath(path = rearTramModule.flankPath, brush = flankBrush)
                                        drawPath(path = rearTramModule.roofPath, brush = roofBrush)
                                        drawPath(path = rearTramModule.flankStripe, color = palette.accentStripe)
                                        for (win in rearTramModule.sideWindows) {
                                            drawPath(path = win, brush = glassBrush)
                                        }
                                        clipPath(rearTramModule.outerOutline) {
                                            drawLine(
                                                color = palette.ridgeCatchlight,
                                                start = rearTramModule.ridgeFlank.first,
                                                end = rearTramModule.ridgeFlank.second,
                                                strokeWidth = ridgeStrokeWidth,
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                        drawPath(path = rearTramModule.outerOutline, color = palette.silhouetteOutline, style = outlineStroke)

                                        // Articulated central bellows joint with subtle accordion pleats
                                        drawPath(path = bellowsSidePath, color = palette.bellowsDark)
                                        drawPath(path = bellowsRoofPath, color = palette.bellowsDark)
                                        for ((rStart, rEnd) in bellowsRibLines) {
                                            drawLine(
                                                color = palette.bellowsRib,
                                                start = rStart,
                                                end = rEnd,
                                                strokeWidth = ribStrokeWidth,
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                    }

                                    // B. Front module (or full sculpted bus body) — seam seal prevents 1px corner pinhole
                                    drawPath(path = frontModule.outerOutline, color = palette.flankTop)
                                    drawPath(path = frontModule.flankPath, brush = flankBrush)
                                    frontModule.nosePath?.let { drawPath(path = it, brush = noseBrush) }
                                    drawPath(path = frontModule.roofPath, brush = roofBrush)

                                    // Torino livery accent stripe wrapping cleanly around front nose & flank
                                    drawPath(path = frontModule.flankStripe, color = palette.accentStripe)
                                    frontModule.noseStripe?.let {
                                        drawPath(path = it, color = palette.accentStripe.copy(alpha = 0.94f))
                                    }

                                    // Sculpted front bumper accent
                                    drawPath(path = frontBumperPath, color = palette.bumperColor)

                                    // Rounded panoramic side windows + moving diagonal sky reflection
                                    for (win in frontModule.sideWindows) {
                                        drawPath(path = win, brush = glassBrush)
                                    }
                                    if (!isDepotMode) {
                                        drawPath(
                                            path = allSideWindowsClip,
                                            brush = cabinLightBrush,
                                            alpha = if (isDarkSurface) 0.62f else 0.40f,
                                        )
                                    }
                                    clipPath(allSideWindowsClip) {
                                        translate(left = glintShiftPx * 1.15f) {
                                            drawPath(path = sideGlintPath, brush = sideGlintBrush, alpha = palette.glintColor.alpha * 0.72f)
                                        }
                                    }

                                    // Bright LED line display + rounded panoramic windshield with reactive reflection
                                    drawPath(path = ledPath, color = palette.ledDisplay)
                                    drawPath(path = windshieldPath, brush = glassBrush)
                                    clipPath(windshieldPath) {
                                        translate(left = glintShiftPx) {
                                            drawPath(path = windshieldGlintPath, brush = windshieldGlintBrush, alpha = palette.glintColor.alpha)
                                        }
                                    }

                                    // Bus rounded dual climate pods on roof
                                    for (pod in busRoofPods) {
                                        drawPath(path = pod.side, color = palette.roofUnitSide)
                                        drawPath(path = pod.front, color = palette.noseTop)
                                        drawPath(path = pod.top, color = palette.roofUnitTop)
                                    }

                                    // Clipped & inset specular catchlight ridges (zero protruding corner whiskers!) + silhouette outline
                                    clipPath(frontModule.outerOutline) {
                                        drawLine(
                                            color = palette.ridgeCatchlight,
                                            start = frontModule.ridgeFront.first,
                                            end = frontModule.ridgeFront.second,
                                            strokeWidth = ridgeStrokeWidth,
                                            cap = StrokeCap.Round,
                                        )
                                        drawLine(
                                            color = palette.ridgeCatchlight,
                                            start = frontModule.ridgeFlank.first,
                                            end = frontModule.ridgeFlank.second,
                                            strokeWidth = ridgeStrokeWidth,
                                            cap = StrokeCap.Round,
                                        )
                                        drawLine(
                                            color = palette.ridgeCatchlight.copy(alpha = palette.ridgeCatchlight.alpha * 0.78f),
                                            start = frontModule.ridgeVertical.first,
                                            end = frontModule.ridgeVertical.second,
                                            strokeWidth = ridgeStrokeWidth * 0.88f,
                                            cap = StrokeCap.Round,
                                        )
                                    }
                                    drawPath(path = frontModule.outerOutline, color = palette.silhouetteOutline, style = outlineStroke)

                                    // Soft warm oval LED headlights
                                    val coreColor = lerp(palette.headlightCore, Color.White, (flash * 0.65f).coerceIn(0f, 0.65f))
                                    val coreAlpha = (palette.headlightBaseAlpha + flash * 0.30f).coerceIn(0f, 1f)
                                    val haloAlpha = (0.34f * palette.headlightBaseAlpha + flash * 0.38f).coerceIn(0f, 0.88f)
                                    drawOval(
                                        color = palette.headlightBeam,
                                        topLeft = Offset(leftLampPos.x - lampRx * 1.75f, leftLampPos.y - lampRy * 1.75f),
                                        size = Size(lampRx * 3.5f, lampRy * 3.5f),
                                        alpha = haloAlpha,
                                    )
                                    drawOval(
                                        color = palette.headlightBeam,
                                        topLeft = Offset(rightLampPos.x - lampRx * 1.75f, rightLampPos.y - lampRy * 1.75f),
                                        size = Size(lampRx * 3.5f, lampRy * 3.5f),
                                        alpha = haloAlpha,
                                    )
                                    drawOval(
                                        color = coreColor,
                                        topLeft = Offset(leftLampPos.x - lampRx, leftLampPos.y - lampRy),
                                        size = Size(lampRx * 2f, lampRy * 2f),
                                        alpha = coreAlpha,
                                    )
                                    drawOval(
                                        color = coreColor,
                                        topLeft = Offset(rightLampPos.x - lampRx, rightLampPos.y - lampRy),
                                        size = Size(lampRx * 2f, lampRy * 2f),
                                        alpha = coreAlpha,
                                    )

                                    // Bus discrete amber turn-signal / hazard micro-blinks at outer front corners
                                    if (!isTram && hazard > 0.02f) {
                                        drawCircle(
                                            color = palette.hazardAmber,
                                            radius = hazardR * 2.15f,
                                            center = hazardLeftPos,
                                            alpha = (hazard * 0.42f).coerceIn(0f, 0.50f),
                                        )
                                        drawCircle(
                                            color = palette.hazardAmber,
                                            radius = hazardR * 2.15f,
                                            center = hazardRightPos,
                                            alpha = (hazard * 0.42f).coerceIn(0f, 0.50f),
                                        )
                                        drawCircle(
                                            color = palette.hazardAmber,
                                            radius = hazardR,
                                            center = hazardLeftPos,
                                            alpha = hazard,
                                        )
                                        drawCircle(
                                            color = palette.hazardAmber,
                                            radius = hazardR,
                                            center = hazardRightPos,
                                            alpha = hazard,
                                        )
                                    }

                                    // Tram single-arm pantograph (stowed neatly onto roof in depot, raised in service)
                                    if (isTram) {
                                        val pMidY = wid * 0.5f
                                        val pantoFold = if (isDepotMode) {
                                            (0.28f + pantographLift.value.coerceIn(0f, 1f) * 0.24f).coerceIn(0.28f, 0.52f)
                                        } else {
                                            1f
                                        }
                                        val pTopZ = if (isDepotMode) {
                                            zTop + 0.38f * pantoFold
                                        } else {
                                            zTop + 0.38f + pantoExtraZ
                                        }
                                        val pMidZ = if (isDepotMode) {
                                            zTop + 0.16f * pantoFold
                                        } else {
                                            zTop + 0.16f + pantoExtraZ * 0.45f
                                        }
                                        val elbowX = if (isDepotMode) 0.18f + (pantoFold - 0.28f) * 0.16f else 0.24f
                                        val baseAnchor = iso(0.56f, pMidY, zTop)
                                        val elbow = iso(elbowX, pMidY, pMidZ)
                                        val apex = iso(0.48f, pMidY, pTopZ)
                                        val shoeLeft = iso(0.48f, pMidY + 0.24f, pTopZ)
                                        val shoeRight = iso(0.48f, pMidY - 0.24f, pTopZ)

                                        // Compact roof insulator base
                                        drawCircle(
                                            color = palette.bellowsDark,
                                            radius = pantoStrokeWidth * 1.15f,
                                            center = baseAnchor,
                                        )
                                        // Crisp open V-arm (base -> forward knee -> apex): zero line crossing!
                                        drawLine(
                                            color = palette.pantographColor,
                                            start = baseAnchor,
                                            end = elbow,
                                            strokeWidth = pantoStrokeWidth * 0.90f,
                                            cap = StrokeCap.Round,
                                        )
                                        drawLine(
                                            color = palette.pantographColor,
                                            start = elbow,
                                            end = apex,
                                            strokeWidth = pantoStrokeWidth * 0.88f,
                                            cap = StrokeCap.Round,
                                        )
                                        // Clean collector contact bar perched cleanly on the apex
                                        drawLine(
                                            color = palette.pantographColor,
                                            start = shoeLeft,
                                            end = shoeRight,
                                            strokeWidth = pantoStrokeWidth * 1.10f,
                                            cap = StrokeCap.Round,
                                        )

                                        // Crisp electric micro-spark star at collector contact point (soft transparent double halo, zero allocations)
                                        if (spark > 0.02f) {
                                            val sparkR = (isoScale * 0.145f) * (0.65f + spark * 0.50f)
                                            val diagR = sparkR * 0.68f
                                            drawCircle(
                                                color = palette.sparkHaloColor,
                                                radius = sparkR * 1.15f,
                                                center = apex,
                                                alpha = (spark * 0.14f).coerceIn(0f, 0.16f),
                                            )
                                            drawCircle(
                                                color = palette.sparkHaloColor,
                                                radius = sparkR * 0.68f,
                                                center = apex,
                                                alpha = (spark * 0.28f).coerceIn(0f, 0.30f),
                                            )
                                            drawLine(
                                                color = palette.sparkCoreColor,
                                                start = Offset(apex.x - sparkR, apex.y),
                                                end = Offset(apex.x + sparkR, apex.y),
                                                strokeWidth = pantoStrokeWidth * 0.58f,
                                                cap = StrokeCap.Round,
                                                alpha = spark,
                                            )
                                            drawLine(
                                                color = palette.sparkCoreColor,
                                                start = Offset(apex.x, apex.y - sparkR),
                                                end = Offset(apex.x, apex.y + sparkR),
                                                strokeWidth = pantoStrokeWidth * 0.58f,
                                                cap = StrokeCap.Round,
                                                alpha = spark,
                                            )
                                            drawLine(
                                                color = palette.sparkHaloColor,
                                                start = Offset(apex.x - diagR, apex.y - diagR),
                                                end = Offset(apex.x + diagR, apex.y + diagR),
                                                strokeWidth = pantoStrokeWidth * 0.45f,
                                                cap = StrokeCap.Round,
                                                alpha = (spark * 0.90f).coerceIn(0f, 1f),
                                            )
                                            drawLine(
                                                color = palette.sparkHaloColor,
                                                start = Offset(apex.x - diagR, apex.y + diagR),
                                                end = Offset(apex.x + diagR, apex.y - diagR),
                                                strokeWidth = pantoStrokeWidth * 0.45f,
                                                cap = StrokeCap.Round,
                                                alpha = (spark * 0.90f).coerceIn(0f, 1f),
                                            )
                                            drawCircle(
                                                color = palette.sparkCoreColor,
                                                radius = sparkR * 0.26f,
                                                center = apex,
                                                alpha = spark,
                                            )
                                        }

                                        // Subtle concentric Torino "tram bell" ripple arcs expanding forward-left from nose
                                        if (bellT > 0.01f && bellT < 0.99f) {
                                            val r1 = isoScale * (0.14f + bellT * 0.46f)
                                            val a1 = ((1f - bellT) * 0.80f).coerceIn(0f, 0.80f)
                                            drawArc(
                                                color = palette.bellWaveColor,
                                                startAngle = 114f,
                                                sweepAngle = 74f,
                                                useCenter = false,
                                                topLeft = Offset(bellOrigin.x - r1, bellOrigin.y - r1),
                                                size = Size(r1 * 2f, r1 * 2f),
                                                alpha = a1,
                                                style = bellOuterStroke,
                                            )
                                            val t2 = ((bellT - 0.22f) / 0.78f).coerceIn(0f, 1f)
                                            if (t2 > 0.01f) {
                                                val r2 = isoScale * (0.10f + t2 * 0.38f)
                                                val a2 = ((1f - t2) * 0.60f).coerceIn(0f, 0.60f)
                                                drawArc(
                                                    color = palette.bellWaveColor,
                                                    startAngle = 118f,
                                                    sweepAngle = 66f,
                                                    useCenter = false,
                                                    topLeft = Offset(bellOrigin.x - r2, bellOrigin.y - r2),
                                                    size = Size(r2 * 2f, r2 * 2f),
                                                    alpha = a2,
                                                    style = bellInnerStroke,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Open Cantilevered 3/4 Isometric GTT Depot Canopy (strictly inside innerPedestalPath,
                        //    framing the rear half of the parked vehicle with airy open sides & warm overhead bay light)
                        val dropFrac = resolveDepotShutterDropFraction(
                            isInDepot = isDepotMode,
                            shutterProgress = depotShutterProgress.value,
                            peekLift = depotShutterPeek.value,
                        )
                        if (isDepotMode && depotFasciaPath != null && depotRoofPath != null) {
                            val peekBoost = (1f - (dropFrac / 0.24f)).coerceIn(0f, 0.55f)
                            val lampGlow = (depotLampGlow.value + peekBoost * 0.45f).coerceIn(0f, 1.55f)
                            clipPath(innerPedestalPath) {
                                // A. Anchoring concrete footing plate + front-right & rear-right slender steel pillars
                                depotFrontRightFootingPath?.let {
                                    drawPath(path = it, color = canopyPillarSideColor, alpha = 0.88f)
                                }
                                depotFrontRightPillar?.let {
                                    drawCanopyPillar(
                                        sideFace = it.sideFace,
                                        frontFace = it.frontFace,
                                        safetySide = it.safetySide,
                                        safetyFront = it.safetyFront,
                                        outline = it.outline,
                                        frontColor = canopyPillarFrontColor,
                                        sideColor = canopyPillarSideColor,
                                        safetySideColor = canopySafetySideColor,
                                        safetyFrontColor = canopySafetyFrontColor,
                                        outlineColor = canopyOutlineColor,
                                        outlineStroke = depotPillarStroke,
                                    )
                                }
                                depotBackRightPillar?.let {
                                    drawCanopyPillar(
                                        sideFace = it.sideFace,
                                        frontFace = it.frontFace,
                                        safetySide = it.safetySide,
                                        safetyFront = it.safetyFront,
                                        outline = it.outline,
                                        frontColor = canopyPillarFrontColor,
                                        sideColor = canopyPillarSideColor,
                                        safetySideColor = canopySafetySideColor,
                                        safetyFrontColor = canopySafetyFrontColor,
                                        outlineColor = canopyOutlineColor,
                                        outlineStroke = depotPillarStroke,
                                    )
                                }

                                // B. Thin underside soffit lip & thin industrial fascia beams
                                depotSoffitPath?.let { drawPath(path = it, color = canopySoffitColor) }
                                if (depotRightFasciaPath != null && depotRightFasciaBrush != null) {
                                    drawPath(path = depotRightFasciaPath, brush = depotRightFasciaBrush)
                                }
                                depotFasciaBrush?.let { drawPath(path = depotFasciaPath, brush = it) }
                                depotEaveStripePath?.let {
                                    drawPath(path = it, color = canopyEaveStripeColor, alpha = 0.92f)
                                }

                                // C. Sunlit cantilevered roof slab with transverse industrial bays & skylight strip
                                depotRoofBrush?.let { drawPath(path = depotRoofPath, brush = it) }
                                for ((rs0, rs1) in depotRoofSeams) {
                                    drawLine(
                                        color = canopyOutlineColor.copy(alpha = 0.30f),
                                        start = rs0,
                                        end = rs1,
                                        strokeWidth = depotSeamStrokeWidth,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                depotSkylightPath?.let { drawPath(path = it, color = canopySkylightColor) }
                                depotFrontEaveRidge?.let { (e0, e1) ->
                                    drawLine(
                                        color = canopyRidgeColor,
                                        start = e0,
                                        end = e1,
                                        strokeWidth = ridgeStrokeWidth * 0.88f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                depotRightEaveRidge?.let { (e0, e1) ->
                                    drawLine(
                                        color = canopyRidgeColor.copy(alpha = canopyRidgeColor.alpha * 0.72f),
                                        start = e0,
                                        end = e1,
                                        strokeWidth = ridgeStrokeWidth * 0.82f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                depotCanopyOutlinePath?.let {
                                    drawPath(
                                        path = it,
                                        color = canopyOutlineColor,
                                        style = outlineStroke,
                                    )
                                }

                                // D. Warm overhead bay indicator lamp pill mounted on front fascia eave
                                depotBayLampPos?.let { lampPos ->
                                    if (lampGlow > 0.05f) {
                                        drawOval(
                                            color = canopyBayLightColor,
                                            topLeft = Offset(
                                                lampPos.x - depotBayLampRx * 2.1f,
                                                lampPos.y - depotBayLampRy * 2.3f,
                                            ),
                                            size = Size(depotBayLampRx * 4.2f, depotBayLampRy * 4.6f),
                                            alpha = (0.32f * lampGlow).coerceIn(0f, 0.44f),
                                        )
                                    }
                                    drawOval(
                                        color = lerp(
                                            canopyBayLightColor,
                                            Color.White,
                                            ((lampGlow - 0.70f) * 0.48f).coerceIn(0f, 0.45f),
                                        ),
                                        topLeft = Offset(lampPos.x - depotBayLampRx, lampPos.y - depotBayLampRy),
                                        size = Size(depotBayLampRx * 2f, depotBayLampRy * 2f),
                                        alpha = (0.90f * lampGlow).coerceIn(0.35f, 1f),
                                    )
                                }
                            }
                        }
                    }
                },
        )
    }
}

private data class CanopyPillarPaths(
    val sideFace: Path,
    val frontFace: Path,
    val safetySide: Path,
    val safetyFront: Path,
    val outline: Path,
)

private fun DrawScope.drawCanopyPillar(
    sideFace: Path,
    frontFace: Path,
    safetySide: Path,
    safetyFront: Path,
    outline: Path,
    frontColor: Color,
    sideColor: Color,
    safetySideColor: Color,
    safetyFrontColor: Color,
    outlineColor: Color,
    outlineStroke: Stroke,
) {
    drawPath(path = sideFace, color = sideColor)
    drawPath(path = frontFace, color = frontColor)
    drawPath(path = safetySide, color = safetySideColor)
    drawPath(path = safetyFront, color = safetyFrontColor)
    drawPath(path = outline, color = outlineColor, style = outlineStroke)
}

private fun DrawScope.drawIsoWheel(
    center: Offset,
    rx: Float,
    ry: Float,
    tireColor: Color,
    hubColor: Color,
) {
    drawOval(
        color = tireColor,
        topLeft = Offset(center.x - rx, center.y - ry),
        size = Size(rx * 2f, ry * 2f),
    )
    drawOval(
        color = hubColor,
        topLeft = Offset(center.x - rx * 0.42f, center.y - ry * 0.42f),
        size = Size(rx * 0.84f, ry * 0.84f),
    )
}
