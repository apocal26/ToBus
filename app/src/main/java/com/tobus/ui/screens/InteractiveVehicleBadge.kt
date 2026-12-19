package com.tobus.ui.screens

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.ui.expressive.ExpressiveCookie7Shape
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class VehicleBadgeMotionState {
    WARNING,
    IN_DEPOT,
    AT_TERMINUS,
    MOVING,
    STATIONARY,
}

internal data class VehicleBadgePhysicsSpec(
    val motionState: VehicleBadgeMotionState,
    val speedFactor: Float,
    val suspensionAmplitudeDp: Float,
    val rollAmplitudeDeg: Float,
    val suspensionHalfPeriodMs: Int,
    val allowPlayfulIdleCue: Boolean,
    val showCrowdedAccent: Boolean,
)

internal const val VEHICLE_BADGE_MAX_TILT_DEG = 16f

// 29-degree top-down 3/4 isometric projection cosines/sines (cos 29° ≈ 0.8746, sin 29° ≈ 0.4848)
private const val ISO_COS = 0.8746197f
private const val ISO_SIN = 0.4848096f

/**
 * Pure 3/4 top-down isometric projection helper:
 * - `x`: vehicle length axis (`0` = front nose, `+x` = toward rear, up-right)
 * - `y`: vehicle width axis (`0` = near/visible right flank, `+y` = toward far left side, up-left)
 * - `z`: vertical elevation (`0` = ground plane, `+z` = upward)
 *
 * Orienting `x=0` at front-bottom-left and `y=0` at near-bottom-right exposes all three
 * hardware faces clearly: roof (`z=H`), front nose (`x=0`), and long right flank (`y=0`).
 */
internal fun projectIsoPoint(
    x: Float,
    y: Float,
    z: Float,
    originX: Float,
    originY: Float,
    scale: Float,
): Offset {
    if (!x.isFinite() || !y.isFinite() || !z.isFinite() || !scale.isFinite()) {
        return Offset(originX, originY)
    }
    val sx = originX + (x - y) * ISO_COS * scale
    val sy = originY - (x + y) * ISO_SIN * scale - z * scale
    return Offset(sx, sy)
}

/**
 * Wraps any angle in degrees continuously into `[-180f, 180f)` so reflection & 2.5D math
 * never experience a discontinuous jump across `0°` or `±360°`.
 */
internal fun normalizeBadgeSignedAngle180(angleDeg: Float): Float {
    if (!angleDeg.isFinite()) return 0f
    return ((angleDeg + 180f) % 360f + 360f) % 360f - 180f
}

/**
 * Pure state-to-physics mapper for [InteractiveVehicleBadge].
 * Guarantees zero NaNs, strictly bounded suspension/pitch amplitudes, and calm warning/idle states.
 */
internal fun resolveVehicleBadgePhysicsSpec(
    isMoving: Boolean,
    speedKmh: Float?,
    isAtTerminus: Boolean,
    isInDepot: Boolean,
    hasWarning: Boolean,
    isCrowded: Boolean,
): VehicleBadgePhysicsSpec {
    val motionState = when {
        hasWarning -> VehicleBadgeMotionState.WARNING
        isInDepot -> VehicleBadgeMotionState.IN_DEPOT
        isAtTerminus -> VehicleBadgeMotionState.AT_TERMINUS
        isMoving -> VehicleBadgeMotionState.MOVING
        else -> VehicleBadgeMotionState.STATIONARY
    }

    val safeSpeed = speedKmh?.takeIf { it.isFinite() && it >= 0f } ?: 22f
    val clampedSpeed = safeSpeed.coerceIn(10f, 45f)
    val speedFactor = if (motionState == VehicleBadgeMotionState.MOVING) {
        val normalized = (clampedSpeed - 10f) / 35f
        (0.35f + 0.65f * normalized).coerceIn(0.35f, 1f)
    } else {
        0f
    }

    val suspensionAmplitudeDp = if (motionState == VehicleBadgeMotionState.MOVING) {
        (0.70f + 0.50f * speedFactor).coerceIn(0.70f, 1.20f)
    } else {
        0f
    }

    val rollAmplitudeDeg = if (motionState == VehicleBadgeMotionState.MOVING) {
        (0.45f + 0.45f * speedFactor).coerceIn(0.45f, 0.90f)
    } else {
        0f
    }

    val suspensionHalfPeriodMs = if (motionState == VehicleBadgeMotionState.MOVING) {
        (430f - 150f * speedFactor).roundToInt().coerceIn(260, 440)
    } else {
        0
    }

    val allowPlayfulIdleCue = motionState == VehicleBadgeMotionState.STATIONARY ||
        motionState == VehicleBadgeMotionState.AT_TERMINUS ||
        motionState == VehicleBadgeMotionState.IN_DEPOT

    return VehicleBadgePhysicsSpec(
        motionState = motionState,
        speedFactor = speedFactor,
        suspensionAmplitudeDp = suspensionAmplitudeDp,
        rollAmplitudeDeg = rollAmplitudeDeg,
        suspensionHalfPeriodMs = suspensionHalfPeriodMs,
        allowPlayfulIdleCue = allowPlayfulIdleCue,
        showCrowdedAccent = isCrowded && motionState != VehicleBadgeMotionState.WARNING,
    )
}

/**
 * Maps a finger drag delta on the badge into clamped 2.5D tilt angles `(rotXDeg, rotYDeg)`
 * in `[-maxTiltDeg, maxTiltDeg]`.
 */
internal fun computeBadgeDragTilt(
    deltaX: Float,
    deltaY: Float,
    sizePx: Float,
    maxTiltDeg: Float = VEHICLE_BADGE_MAX_TILT_DEG,
): Offset {
    if (!deltaX.isFinite() || !deltaY.isFinite() || !sizePx.isFinite() || sizePx <= 1f) {
        return Offset.Zero
    }
    val safeMax = maxTiltDeg.takeIf { it.isFinite() && it > 0f } ?: VEHICLE_BADGE_MAX_TILT_DEG
    val normX = (deltaX / (sizePx * 0.72f)).coerceIn(-1f, 1f)
    val normY = (deltaY / (sizePx * 0.72f)).coerceIn(-1f, 1f)
    val rotY = (normX * safeMax).coerceIn(-safeMax, safeMax)
    val rotX = (-normY * safeMax).coerceIn(-safeMax, safeMax)
    return Offset(x = rotX, y = rotY)
}

/**
 * Computes the normalized shift (`-1.4f..1.4f`) of the diagonal specular glass reflection
 * from continuous signed 2.5D tilt angles and optional tap glint sweep.
 */
internal fun computeWindshieldGlintShift(
    rotXDeg: Float,
    rotYDeg: Float,
    tapSweep: Float = 0f,
): Float {
    val safeX = normalizeBadgeSignedAngle180(rotXDeg).coerceIn(-24f, 24f)
    val safeY = normalizeBadgeSignedAngle180(rotYDeg).coerceIn(-24f, 24f)
    val safeSweep = if (tapSweep.isFinite()) tapSweep.coerceIn(-1.2f, 1.2f) else 0f
    return ((safeY / 18f) * 0.65f + (safeX / 24f) * 0.25f + safeSweep * 0.85f).coerceIn(-1.4f, 1.4f)
}

private data class IsoVehiclePalette(
    val roofFront: Color,
    val roofRear: Color,
    val noseTop: Color,
    val noseBottom: Color,
    val flankTop: Color,
    val flankBottom: Color,
    val roofUnitTop: Color,
    val roofUnitSide: Color,
    val accentStripe: Color,
    val ledDisplay: Color,
    val glassDark: Color,
    val glassEdgeTint: Color,
    val glintColor: Color,
    val ridgeCatchlight: Color,
    val silhouetteOutline: Color,
    val wheelDark: Color,
    val wheelHub: Color,
    val shadowColor: Color,
    val trackLineColor: Color,
    val pantographColor: Color,
    val headlightCore: Color,
    val headlightBeam: Color,
    val headlightBaseAlpha: Float,
    val ambientGlowColor: Color,
)

private fun buildQuadPath(p0: Offset, p1: Offset, p2: Offset, p3: Offset): Path = Path().apply {
    moveTo(p0.x, p0.y)
    lineTo(p1.x, p1.y)
    lineTo(p2.x, p2.y)
    lineTo(p3.x, p3.y)
    close()
}

/**
 * Tactile 3/4 top-down isometric miniature of a Turin bus or tram for [SelectedBusInspectorCard].
 *
 * - Pure hardware industrial design (no anthropomorphic features, no flat white emoji styling).
 * - True 3-face isometric shading (roof, front nose, shadowed long flank) with hairline specular
 *   ridge catchlights, Torino accent livery stripe, panoramic tinted glass with tilt-reactive
 *   diagonal reflection, and subtle road/rail cues.
 * - Zero external assets, zero `rememberInfiniteTransition`, 0 FPS at rest, respects
 *   [LocalToBusReducedMotion] and foreground lifecycle.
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

    val badgeSize = 48.dp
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

    // Track foreground RESUMED state so all motion pauses cleanly in background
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

    // Animatable channels — read strictly in graphicsLayer / draw phase (zero recompositions per frame)
    val dragRotX = remember { Animatable(0f) }
    val dragRotY = remember { Animatable(0f) }
    val tapRotX = remember { Animatable(0f) }
    val tapRotY = remember { Animatable(0f) }
    val entryRotY = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val suspensionYDp = remember { Animatable(0f) }
    val rollDeg = remember { Animatable(0f) }
    val trackScroll = remember { Animatable(0f) }
    val headlightFlash = remember { Animatable(0f) }
    val pantographLift = remember { Animatable(0f) }
    val glintSweep = remember { Animatable(0f) }

    // Elastic vehicle-switch settle (skipped when reducedMotion is active)
    var lastVehicleKey by remember { mutableStateOf(vehicleKey) }
    LaunchedEffect(vehicleKey, isReducedMotion) {
        if (isReducedMotion) {
            lastVehicleKey = vehicleKey
            entryRotY.snapTo(0f)
            popScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (vehicleKey != lastVehicleKey) {
            val direction = if (vehicleKey.hashCode() % 2 == 0) 1f else -1f
            lastVehicleKey = vehicleKey
            entryRotY.snapTo(14f * direction)
            popScale.snapTo(0.89f)
            launch {
                entryRotY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow),
                )
            }
            launch {
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
                )
            }
        }
    }

    // Moving mechanical suspension, subtle isometric pitch, and road/rail dash glide (0 FPS when stopped)
    LaunchedEffect(
        physics.motionState,
        physics.suspensionAmplitudeDp,
        physics.rollAmplitudeDeg,
        physics.suspensionHalfPeriodMs,
        isReducedMotion,
        isResumed,
    ) {
        if (isReducedMotion || !isResumed || physics.motionState != VehicleBadgeMotionState.MOVING) {
            if (suspensionYDp.value != 0f) {
                suspensionYDp.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
            }
            if (rollDeg.value != 0f) {
                rollDeg.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
            }
            return@LaunchedEffect
        }

        val amp = physics.suspensionAmplitudeDp
        val pitchAmp = physics.rollAmplitudeDeg
        val halfMs = physics.suspensionHalfPeriodMs
        var step = 0
        while (true) {
            val dir = if (step % 2 == 0) 1f else -1f
            val bounce = if (step % 3 == 0) amp else amp * 0.74f
            val cycleMs = (halfMs * 2.4f).roundToInt()
            launch {
                trackScroll.snapTo(0f)
                trackScroll.animateTo(1f, tween(cycleMs, easing = LinearEasing))
            }
            launch {
                rollDeg.animateTo(pitchAmp * dir * 0.88f, tween(halfMs, easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(-bounce, tween(halfMs, easing = FastOutSlowInEasing))
            launch {
                rollDeg.animateTo(-pitchAmp * dir * 0.36f, tween((halfMs * 0.9f).roundToInt(), easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(amp * 0.24f, tween((halfMs * 0.9f).roundToInt(), easing = FastOutSlowInEasing))
            suspensionYDp.animateTo(0f, tween((halfMs * 0.65f).roundToInt(), easing = FastOutSlowInEasing))
            delay(if (step % 2 == 0) 150L else 280L)
            step++
        }
    }

    // Rare, discreet idle mechanical cues when parked/stopped (0 FPS during 6–9s rest intervals)
    LaunchedEffect(physics.allowPlayfulIdleCue, isTram, isReducedMotion, isResumed, vehicleKey) {
        if (isReducedMotion || !isResumed || !physics.allowPlayfulIdleCue) {
            if (headlightFlash.value != 0f) headlightFlash.snapTo(0f)
            if (pantographLift.value != 0f) pantographLift.snapTo(0f)
            return@LaunchedEffect
        }
        var cueIndex = abs(vehicleKey.hashCode()) % 2
        while (true) {
            val pauseMs = when (cueIndex % 3) {
                0 -> 6_200L
                1 -> 7_600L
                else -> 8_800L
            }
            delay(pauseMs)
            if (isTram && cueIndex % 2 == 1) {
                pantographLift.animateTo(1f, tween(135, easing = FastOutSlowInEasing))
                pantographLift.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium),
                )
            } else {
                headlightFlash.animateTo(0.92f, tween(105, easing = FastOutSlowInEasing))
                headlightFlash.animateTo(0.10f, tween(95, easing = FastOutSlowInEasing))
                headlightFlash.animateTo(0.85f, tween(110, easing = FastOutSlowInEasing))
                headlightFlash.animateTo(0f, tween(195, easing = FastOutSlowInEasing))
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

    val warningLampColor = if (hasWarning) {
        if (isInDepot) amberInk else redInk
    } else {
        Color.Unspecified
    }

    val effectiveRimAccent = when {
        hasWarning -> warningLampColor
        physics.showCrowdedAccent -> orangeInk
        else -> badgeAccent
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
    ) {
        val isMovingState = physics.motionState == VehicleBadgeMotionState.MOVING
        val isWarningState = physics.motionState == VehicleBadgeMotionState.WARNING
        val isDepotState = physics.motionState == VehicleBadgeMotionState.IN_DEPOT

        val lampCore = when {
            isWarningState -> warningLampColor
            isDepotState -> Color(0xFFD6C596)
            else -> Color(0xFFFFF3C4)
        }
        val lampBeam = when {
            isWarningState -> warningLampColor
            else -> Color(0xFFFFE7A0)
        }
        val lampAlpha = when {
            isDepotState -> 0.42f
            isWarningState -> 0.85f
            isMovingState -> 0.96f
            else -> 0.72f
        }

        if (isExpressive && dirColors != null) {
            val expressiveAccent = when {
                isWarningState -> warningLampColor
                physics.showCrowdedAccent -> orangeInk
                !isDarkSurface && badgeAccent.luminance() > 0.36f ->
                    lerp(badgeAccent, dirColors.onContainer, 0.30f)
                else -> badgeAccent
            }
            if (isDarkSurface) {
                val roofBase = lerp(colorScheme.surfaceContainerHighest, badgeAccent, 0.25f)
                val noseBase = lerp(colorScheme.surfaceContainerHigh, badgeAccent, 0.16f)
                val flankBase = lerp(colorScheme.surfaceContainer, badgeAccent, 0.10f)
                IsoVehiclePalette(
                    roofFront = lerp(roofBase, Color.White, 0.10f),
                    roofRear = lerp(roofBase, colorScheme.surfaceContainerHigh, 0.24f),
                    noseTop = noseBase,
                    noseBottom = lerp(noseBase, colorScheme.surfaceContainerLowest, 0.24f),
                    flankTop = flankBase,
                    flankBottom = lerp(flankBase, colorScheme.surfaceContainerLowest, 0.35f),
                    roofUnitTop = lerp(roofBase, Color.White, 0.16f),
                    roofUnitSide = lerp(flankBase, Color.Black, 0.22f),
                    accentStripe = expressiveAccent,
                    ledDisplay = expressiveAccent,
                    glassDark = Color(0xFF0E131F),
                    glassEdgeTint = lerp(Color(0xFF1A2538), badgeAccent, 0.12f),
                    glintColor = Color.White.copy(alpha = 0.28f),
                    ridgeCatchlight = Color.White.copy(alpha = 0.20f),
                    silhouetteOutline = Color.Black.copy(alpha = 0.38f),
                    wheelDark = Color(0xFF090C14),
                    wheelHub = dirColors.onContainer.copy(alpha = 0.36f),
                    shadowColor = Color.Black.copy(alpha = 0.40f),
                    trackLineColor = dirColors.onContainer.copy(alpha = 0.22f),
                    pantographColor = lerp(dirColors.onContainer, Color.White, 0.22f),
                    headlightCore = lampCore,
                    headlightBeam = lampBeam,
                    headlightBaseAlpha = lampAlpha,
                    ambientGlowColor = Color.Transparent,
                )
            } else {
                // Material Expressive Light: crisp tonal hardware with rich 3-face shading (NO heavy black!)
                val roofBase = lerp(colorScheme.surfaceContainerLowest, badgeAccent, 0.20f)
                val noseBase = lerp(colorScheme.surfaceContainerHigh, badgeAccent, 0.16f)
                val flankBase = lerp(colorScheme.surfaceContainerHighest, dirColors.onContainer, 0.16f)
                IsoVehiclePalette(
                    roofFront = lerp(roofBase, Color.White, 0.24f),
                    roofRear = lerp(roofBase, noseBase, 0.32f),
                    noseTop = noseBase,
                    noseBottom = lerp(noseBase, dirColors.onContainer, 0.12f),
                    flankTop = flankBase,
                    flankBottom = lerp(flankBase, dirColors.onContainer, 0.18f),
                    roofUnitTop = lerp(roofBase, Color.White, 0.35f),
                    roofUnitSide = lerp(flankBase, dirColors.onContainer, 0.22f),
                    accentStripe = expressiveAccent,
                    ledDisplay = expressiveAccent,
                    glassDark = colorScheme.onSurface.copy(alpha = 0.74f),
                    glassEdgeTint = lerp(dirColors.onContainer, colorScheme.surfaceContainerHigh, 0.25f),
                    glintColor = Color.White.copy(alpha = 0.38f),
                    ridgeCatchlight = Color.White.copy(alpha = 0.56f),
                    silhouetteOutline = dirColors.onContainer.copy(alpha = 0.34f),
                    wheelDark = colorScheme.onSurface.copy(alpha = 0.80f),
                    wheelHub = colorScheme.surfaceContainerLowest.copy(alpha = 0.55f),
                    shadowColor = dirColors.onContainer.copy(alpha = 0.22f),
                    trackLineColor = dirColors.onContainer.copy(alpha = 0.26f),
                    pantographColor = dirColors.onContainer.copy(alpha = 0.86f),
                    headlightCore = if (isWarningState) warningLampColor else Color(0xFFFFD86E),
                    headlightBeam = if (isWarningState) warningLampColor else Color(0xFFFFBC38),
                    headlightBaseAlpha = lampAlpha,
                    ambientGlowColor = Color.Transparent,
                )
            }
        } else {
            // Liquid Glass dark satin hardware — directly harmonized with TurinBoardingPassCard
            val roofBase = lerp(Color(0xFF2B354A), badgeAccent, 0.22f)
            val noseBase = lerp(Color(0xFF1E2638), badgeAccent, 0.14f)
            val flankBase = lerp(Color(0xFF131A29), badgeAccent, 0.08f)
            val displayAccent = when {
                isWarningState -> warningLampColor
                physics.showCrowdedAccent -> orangeInk
                else -> badgeAccent
            }
            IsoVehiclePalette(
                roofFront = lerp(roofBase, Color.White, 0.12f),
                roofRear = lerp(roofBase, Color(0xFF171E2E), 0.24f),
                noseTop = noseBase,
                noseBottom = lerp(noseBase, Color(0xFF0D121E), 0.28f),
                flankTop = flankBase,
                flankBottom = lerp(flankBase, Color(0xFF080C15), 0.36f),
                roofUnitTop = lerp(roofBase, Color.White, 0.16f),
                roofUnitSide = lerp(flankBase, Color(0xFF090D16), 0.25f),
                accentStripe = badgeAccent,
                ledDisplay = displayAccent,
                glassDark = Color(0xFF090D16),
                glassEdgeTint = Color(0xFF151F33),
                glintColor = Color.White.copy(alpha = 0.28f),
                ridgeCatchlight = Color.White.copy(alpha = 0.20f),
                silhouetteOutline = Color.Black.copy(alpha = 0.46f),
                wheelDark = Color(0xFF060910),
                wheelHub = Color(0xFF6B7B96).copy(alpha = 0.55f),
                shadowColor = Color.Black.copy(alpha = 0.54f),
                trackLineColor = Color.White.copy(alpha = 0.18f),
                pantographColor = lerp(Color(0xFFD5DFEF), badgeAccent, 0.16f),
                headlightCore = lampCore,
                headlightBeam = lampBeam,
                headlightBaseAlpha = lampAlpha,
                ambientGlowColor = effectiveRimAccent.copy(alpha = 0.22f),
            )
        }
    }

    val containerShape = if (isExpressive) ExpressiveCookie7Shape else RoundedCornerShape(14.dp)
    val glassFillBrush = remember(isExpressive) {
        if (isExpressive) {
            null
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF101624),
                    Color(0xFF0A0E18),
                ),
            )
        }
    }
    val glassRimBrush = remember(effectiveRimAccent, isExpressive) {
        if (isExpressive) {
            null
        } else {
            liquidGlassTintedRimBrush(
                accent = effectiveRimAccent,
                topWhiteAlpha = 0.58f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.50f,
            )
        }
    }

    // 2.5D touch interaction: consumes events cleanly without triggering popup drag/dismiss
    val touchModifier = Modifier.pointerInput(isReducedMotion, hasWarning, isTram) {
        val touchSlopPx = viewConfiguration.touchSlop.coerceAtMost(14f)
        val badgeSizePx = size.width.coerceAtLeast(1).toFloat()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val startPos = down.position
            var isDragging = false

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
                    if (!isReducedMotion) {
                        val tilt = computeBadgeDragTilt(dx, dy, badgeSizePx)
                        scope.launch {
                            dragRotX.snapTo(tilt.x)
                            dragRotY.snapTo(tilt.y)
                        }
                    }
                }
            }

            if (isDragging) {
                if (!isReducedMotion) {
                    scope.launch {
                        dragRotX.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        dragRotY.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            } else {
                performLightHaptic(view, LightHapticKind.SELECT_BUS)
                if (!isReducedMotion) {
                    val sideKick = if (startPos.x >= badgeSizePx * 0.5f) 15f else -15f
                    scope.launch {
                        popScale.animateTo(1.09f, tween(85, easing = FastOutSlowInEasing))
                        popScale.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        tapRotY.animateTo(sideKick, tween(85, easing = FastOutSlowInEasing))
                        tapRotY.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        tapRotX.animateTo(-9f, tween(85, easing = FastOutSlowInEasing))
                        tapRotX.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        glintSweep.snapTo(-1.1f)
                        glintSweep.animateTo(1.1f, tween(340, easing = FastOutSlowInEasing))
                        glintSweep.snapTo(0f)
                    }
                    if (!hasWarning) {
                        scope.launch {
                            headlightFlash.animateTo(1f, tween(90, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.12f, tween(80, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.94f, tween(95, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                        }
                        if (isTram) {
                            scope.launch {
                                pantographLift.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                                pantographLift.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.46f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val containerModifier = if (isExpressive && dirColors != null) {
        val accentRing = when {
            hasWarning -> warningLampColor.copy(alpha = 0.72f)
            physics.showCrowdedAccent -> orangeInk.copy(alpha = 0.76f)
            else -> null
        }
        Modifier
            .size(badgeSize)
            .clip(containerShape)
            .background(dirColors.container, containerShape)
            .then(
                if (accentRing != null) Modifier.border(1.25.dp, accentRing, containerShape) else Modifier,
            )
    } else {
        Modifier
            .size(badgeSize)
            .clip(containerShape)
            .then(
                if (glassFillBrush != null) Modifier.background(glassFillBrush, containerShape) else Modifier,
            )
            .background(LiquidGlassBrushes.CardTopSheenBrush, containerShape)
            .then(
                if (glassRimBrush != null) Modifier.border(1.dp, glassRimBrush, containerShape) else Modifier,
            )
    }

    val cameraDist = 11f * density.density

    Box(
        modifier = modifier
            .then(containerModifier)
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val totalRotX = normalizeBadgeSignedAngle180(dragRotX.value + tapRotX.value)
                        .coerceIn(-22f, 22f)
                    val totalRotY = normalizeBadgeSignedAngle180(
                        dragRotY.value + tapRotY.value + entryRotY.value,
                    ).coerceIn(-24f, 24f)
                    rotationX = totalRotX
                    rotationY = totalRotY
                    rotationZ = rollDeg.value
                    scaleX = popScale.value
                    scaleY = popScale.value
                    cameraDistance = cameraDist
                }
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    // Clean 4.5dp breathing inset so tilt & suspension never clip the container edge
                    val insetPx = (4.5.dp.toPx()).coerceAtMost(w * 0.14f)
                    val usableW = (w - insetPx * 2f).coerceAtLeast(1f)
                    val usableH = (h - insetPx * 2f).coerceAtLeast(1f)

                    // Vehicle proportions in normalized 3D units (length X, width Y, height Z)
                    val len = if (isTram) 1.72f else 1.50f
                    val wid = if (isTram) 0.62f else 0.70f
                    val zBase = if (isTram) 0.13f else 0.15f
                    val bodyH = if (isTram) 0.68f else 0.74f
                    val zTop = zBase + bodyH
                    val maxVisualZ = if (isTram) zTop + 0.34f else zTop + 0.12f

                    // Compute exact projected bounds so the miniature centers cleanly inside usable rect
                    val minIsoX = -wid * ISO_COS
                    val maxIsoX = len * ISO_COS
                    val minIsoY = -(len + wid) * ISO_SIN - maxVisualZ
                    val maxIsoY = 0.08f // room for contact shadow beneath front corner
                    val spanX = maxIsoX - minIsoX
                    val spanY = maxIsoY - minIsoY
                    val isoScale = minOf(usableW / spanX, usableH / spanY)

                    val originX = w * 0.5f - ((minIsoX + maxIsoX) * 0.5f) * isoScale
                    val originY = h * 0.5f - ((minIsoY + maxIsoY) * 0.5f) * isoScale

                    fun iso(x: Float, y: Float, z: Float): Offset =
                        projectIsoPoint(x, y, z, originX, originY, isoScale)

                    // Ground contact shadow (isometric footprint slightly expanded beneath vehicle)
                    val shadowPath = buildQuadPath(
                        iso(-0.08f, -0.06f, 0f),
                        iso(len + 0.08f, -0.06f, 0f),
                        iso(len + 0.08f, wid + 0.06f, 0f),
                        iso(-0.08f, wid + 0.06f, 0f),
                    )
                    val shadowCenter = iso(len * 0.5f, wid * 0.5f, 0f)
                    val shadowBrush = Brush.radialGradient(
                        colors = listOf(palette.shadowColor, palette.shadowColor.copy(alpha = 0f)),
                        center = shadowCenter,
                        radius = len * 0.78f * isoScale,
                    )

                    // Ambient backlight glow behind the miniature in Liquid Glass
                    val ambientGlowBrush = if (palette.ambientGlowColor.alpha > 0f) {
                        Brush.radialGradient(
                            colors = listOf(palette.ambientGlowColor, Color.Transparent),
                            center = iso(len * 0.48f, wid * 0.45f, zBase + bodyH * 0.48f),
                            radius = w * 0.46f,
                        )
                    } else {
                        null
                    }

                    // --- 3 Primary Isometric Hardware Faces ---
                    // Subtle aerodynamic nose rake: front roof edge set slightly back (`x = 0.06`)
                    val noseRake = if (isTram) 0.07f else 0.06f
                    val pRoofFL = iso(noseRake, wid, zTop)
                    val pRoofFR = iso(noseRake, 0f, zTop)
                    val pRoofRR = iso(len, 0f, zTop)
                    val pRoofRL = iso(len, wid, zTop)

                    val pBotFL = iso(0f, wid, zBase)
                    val pBotFR = iso(0f, 0f, zBase)
                    val pBotRR = iso(len, 0f, zBase)

                    val roofPath = buildQuadPath(pRoofFR, pRoofRR, pRoofRL, pRoofFL)
                    val nosePath = buildQuadPath(pBotFR, pBotFL, pRoofFL, pRoofFR)
                    val flankPath = buildQuadPath(pBotFR, pBotRR, pRoofRR, pRoofFR)
                    val outerSilhouettePath = Path().apply {
                        moveTo(pBotFR.x, pBotFR.y)
                        lineTo(pBotFL.x, pBotFL.y)
                        lineTo(pRoofFL.x, pRoofFL.y)
                        lineTo(pRoofRL.x, pRoofRL.y)
                        lineTo(pRoofRR.x, pRoofRR.y)
                        lineTo(pBotRR.x, pBotRR.y)
                        close()
                    }

                    // --- Roof Details: Bus HVAC pod vs Tram roof center rail ---
                    val roofPodTopPath: Path?
                    val roofPodFrontPath: Path?
                    val roofPodSidePath: Path?
                    val tramRoofStripPath: Path?
                    if (!isTram) {
                        val px0 = 0.42f
                        val px1 = 1.08f
                        val py0 = 0.14f
                        val py1 = wid - 0.14f
                        val pz1 = zTop + 0.095f
                        roofPodTopPath = buildQuadPath(
                            iso(px0, py0, pz1),
                            iso(px1, py0, pz1),
                            iso(px1, py1, pz1),
                            iso(px0, py1, pz1),
                        )
                        roofPodFrontPath = buildQuadPath(
                            iso(px0, py0, zTop),
                            iso(px0, py1, zTop),
                            iso(px0, py1, pz1),
                            iso(px0, py0, pz1),
                        )
                        roofPodSidePath = buildQuadPath(
                            iso(px0, py0, zTop),
                            iso(px1, py0, zTop),
                            iso(px1, py0, pz1),
                            iso(px0, py0, pz1),
                        )
                        tramRoofStripPath = null
                    } else {
                        roofPodTopPath = null
                        roofPodFrontPath = null
                        roofPodSidePath = null
                        val sy0 = wid * 0.36f
                        val sy1 = wid * 0.64f
                        tramRoofStripPath = buildQuadPath(
                            iso(0.24f, sy0, zTop),
                            iso(len - 0.16f, sy0, zTop),
                            iso(len - 0.16f, sy1, zTop),
                            iso(0.24f, sy1, zTop),
                        )
                    }

                    // --- Front Nose: LED destination bar + Panoramic windshield + Micro-headlights ---
                    val ledZTop = zTop - 0.055f
                    val ledZBot = zTop - 0.135f
                    val ledPath = buildQuadPath(
                        iso(noseRake * 0.82f, wid * 0.16f, ledZBot),
                        iso(noseRake * 0.82f, wid * 0.84f, ledZBot),
                        iso(noseRake * 0.94f, wid * 0.84f, ledZTop),
                        iso(noseRake * 0.94f, wid * 0.16f, ledZTop),
                    )

                    val windZTop = ledZBot - 0.04f
                    val windZBot = zBase + bodyH * 0.34f
                    val windXTop = noseRake * 0.72f
                    val windXBot = noseRake * 0.34f
                    val windshieldPath = buildQuadPath(
                        iso(windXBot, wid * 0.09f, windZBot),
                        iso(windXBot, wid * 0.91f, windZBot),
                        iso(windXTop, wid * 0.91f, windZTop),
                        iso(windXTop, wid * 0.09f, windZTop),
                    )
                    // Diagonal ticket-style specular reflection band clipped to windshield
                    val wFrontCenter = iso(windXTop * 0.5f, wid * 0.5f, (windZTop + windZBot) * 0.5f)
                    val glintBandW = wid * 0.24f * isoScale
                    val glintH = (windZTop - windZBot + wid * ISO_SIN) * 1.35f * isoScale
                    val windshieldGlintPath = Path().apply {
                        val skew = glintH * 0.36f
                        moveTo(wFrontCenter.x - glintBandW * 0.5f + skew, wFrontCenter.y - glintH * 0.65f)
                        lineTo(wFrontCenter.x + glintBandW * 0.5f + skew, wFrontCenter.y - glintH * 0.65f)
                        lineTo(wFrontCenter.x + glintBandW * 0.5f - skew, wFrontCenter.y + glintH * 0.65f)
                        lineTo(wFrontCenter.x - glintBandW * 0.5f - skew, wFrontCenter.y + glintH * 0.65f)
                        close()
                    }

                    // --- Long Side Flank (y = 0): Panoramic side windows + Turin livery stripe ---
                    val sideWinZTop = zTop - 0.13f
                    val sideWinZBot = zBase + bodyH * 0.40f
                    val sideWindows = if (isTram) {
                        listOf(
                            0.14f to 0.56f,
                            0.64f to 1.08f,
                            1.16f to 1.58f,
                        )
                    } else {
                        listOf(
                            0.12f to 0.34f, // front entry door glass
                            0.42f to 0.88f,
                            0.96f to 1.38f,
                        )
                    }.map { (x0, x1) ->
                        buildQuadPath(
                            iso(x0, 0f, sideWinZBot),
                            iso(x1, 0f, sideWinZBot),
                            iso(x1, 0f, sideWinZTop),
                            iso(x0, 0f, sideWinZTop),
                        )
                    }
                    val allSideWindowsClipPath = Path().apply {
                        for (win in sideWindows) addPath(win)
                    }
                    val flankCenter = iso(len * 0.5f, 0f, (sideWinZTop + sideWinZBot) * 0.5f)
                    val sideGlintPath = Path().apply {
                        val bw = len * 0.16f * isoScale
                        val bh = bodyH * 1.45f * isoScale
                        val skew = bh * 0.32f
                        moveTo(flankCenter.x - bw * 0.5f + skew, flankCenter.y - bh * 0.65f)
                        lineTo(flankCenter.x + bw * 0.5f + skew, flankCenter.y - bh * 0.65f)
                        lineTo(flankCenter.x + bw * 0.5f - skew, flankCenter.y + bh * 0.65f)
                        lineTo(flankCenter.x - bw * 0.5f - skew, flankCenter.y + bh * 0.65f)
                        close()
                    }

                    // Signature Torino horizontal livery accent band along the flank + wrapping front corner
                    val stripeZTop = sideWinZBot - 0.045f
                    val stripeZBot = stripeZTop - 0.085f
                    val flankStripePath = buildQuadPath(
                        iso(0.01f, 0f, stripeZBot),
                        iso(len - 0.02f, 0f, stripeZBot),
                        iso(len - 0.02f, 0f, stripeZTop),
                        iso(0.01f, 0f, stripeZTop),
                    )
                    val noseStripePath = buildQuadPath(
                        iso(0.01f, 0f, stripeZBot),
                        iso(0.01f, wid, stripeZBot),
                        iso(0.01f, wid, stripeZTop),
                        iso(0.01f, 0f, stripeZTop),
                    )

                    // Twin understated micro-headlights on lower nose + subtle road light cones
                    val lampZ = zBase + bodyH * 0.16f
                    val leftLampPos = iso(0.01f, wid * 0.78f, lampZ)
                    val rightLampPos = iso(0.01f, wid * 0.22f, lampZ)
                    val lampRadius = (w * 0.024f).coerceIn(1.2f, 2.8f)

                    val leftBeamPath = Path().apply {
                        val b0 = leftLampPos
                        val b1 = iso(-0.42f, wid * 0.98f, 0.01f)
                        val b2 = iso(-0.42f, wid * 0.54f, 0.01f)
                        moveTo(b0.x, b0.y)
                        lineTo(b1.x, b1.y)
                        lineTo(b2.x, b2.y)
                        close()
                    }
                    val rightBeamPath = Path().apply {
                        val b0 = rightLampPos
                        val b1 = iso(-0.42f, wid * 0.44f, 0.01f)
                        val b2 = iso(-0.42f, wid * 0.00f, 0.01f)
                        moveTo(b0.x, b0.y)
                        lineTo(b1.x, b1.y)
                        lineTo(b2.x, b2.y)
                        close()
                    }
                    val beamBrush = Brush.linearGradient(
                        colors = listOf(
                            palette.headlightBeam.copy(alpha = 0.42f),
                            palette.headlightBeam.copy(alpha = 0f),
                        ),
                        start = iso(0f, wid * 0.5f, lampZ),
                        end = iso(-0.42f, wid * 0.5f, 0f),
                    )

                    // Wheels (bus) or recessed rail bogies (tram) along the visible flank (`y = 0`)
                    val wheelPositionsX = if (isTram) listOf(0.40f, 1.32f) else listOf(0.35f, 1.15f)
                    val wheelCenters = wheelPositionsX.map { wx -> iso(wx, 0.02f, zBase * 0.78f) }
                    val wheelRx = (if (isTram) 0.13f else 0.145f) * isoScale
                    val wheelRy = (if (isTram) 0.105f else 0.13f) * isoScale

                    // Cached face gradients & hairline strokes (zero per-frame allocations!)
                    val roofBrush = Brush.linearGradient(
                        colors = listOf(palette.roofFront, palette.roofRear),
                        start = pRoofFR,
                        end = pRoofRL,
                    )
                    val noseBrush = Brush.verticalGradient(
                        colors = listOf(palette.noseTop, palette.noseBottom),
                        startY = pRoofFL.y,
                        endY = pBotFR.y,
                    )
                    val flankBrush = Brush.linearGradient(
                        colors = listOf(palette.flankTop, palette.flankBottom),
                        start = pRoofFR,
                        end = pBotRR,
                    )
                    val glassBrush = Brush.linearGradient(
                        colors = listOf(palette.glassDark, palette.glassEdgeTint),
                        start = pRoofFR,
                        end = pBotFL,
                    )
                    val ridgeStroke = Stroke(
                        width = (w * 0.016f).coerceIn(0.85f, 1.8f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val outlineStroke = Stroke(
                        width = (w * 0.015f).coerceIn(0.8f, 1.6f),
                        join = StrokeJoin.Round,
                    )
                    val pantoStroke = Stroke(
                        width = (w * 0.022f).coerceIn(1.0f, 2.2f),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val trackStrokeWidth = (w * 0.015f).coerceIn(0.8f, 1.5f)

                    // Subtle ground track / tram rail reference endpoints
                    val rail1Start = iso(-0.22f, wid * 0.22f, 0f)
                    val rail1End = iso(len + 0.24f, wid * 0.22f, 0f)
                    val rail2Start = iso(-0.22f, wid * 0.78f, 0f)
                    val rail2End = iso(len + 0.24f, wid * 0.78f, 0f)

                    onDrawBehind {
                        val bouncePx = suspensionYDp.value * this.density
                        val flash = headlightFlash.value.coerceIn(0f, 1f)
                        val pantoExtraZ = pantographLift.value.coerceIn(0f, 1f) * 0.11f
                        val glintNorm = computeWindshieldGlintShift(
                            rotXDeg = dragRotX.value + tapRotX.value,
                            rotYDeg = dragRotY.value + tapRotY.value + entryRotY.value,
                            tapSweep = glintSweep.value,
                        )
                        val glintShiftPx = glintNorm * (wid * 0.42f * isoScale)
                        val scrollFrac = trackScroll.value.coerceIn(0f, 1f)

                        // 1. Subtle radial ambient backlight in Liquid Glass
                        if (ambientGlowBrush != null) {
                            drawRect(brush = ambientGlowBrush)
                        }

                        // 2. Ground plane: minimal rail lines (tram) or subtle road tick marks + contact shadow
                        if (isTram) {
                            drawLine(
                                color = palette.trackLineColor,
                                start = rail1Start,
                                end = rail1End,
                                strokeWidth = trackStrokeWidth,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = palette.trackLineColor.copy(alpha = palette.trackLineColor.alpha * 0.7f),
                                start = rail2Start,
                                end = rail2End,
                                strokeWidth = trackStrokeWidth,
                                cap = StrokeCap.Round,
                            )
                        }
                        if (physics.motionState == VehicleBadgeMotionState.MOVING) {
                            // Subtle isometric road/sleeper ticks gliding backward as the vehicle moves forward
                            val dashCount = 3
                            for (i in 0 until dashCount) {
                                val t = (i.toFloat() / dashCount + scrollFrac) % 1f
                                val x0 = -0.15f + t * (len + 0.28f)
                                val x1 = x0 + 0.18f
                                val p0 = iso(x0, -0.12f, 0f)
                                val p1 = iso(x1, -0.12f, 0f)
                                val edgeFade = (1f - abs(t - 0.5f) * 2f).coerceIn(0f, 1f)
                                drawLine(
                                    color = palette.trackLineColor.copy(alpha = palette.trackLineColor.alpha * edgeFade),
                                    start = p0,
                                    end = p1,
                                    strokeWidth = trackStrokeWidth,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }

                        // Soft isometric contact shadow anchored on the ground
                        drawPath(path = shadowPath, brush = shadowBrush)

                        // Soft diffused headlight ground cones (brighten slightly when moving / flashing)
                        val beamAlpha = (palette.headlightBaseAlpha * 0.78f + flash * 0.45f).coerceIn(0f, 1f)
                        drawPath(path = leftBeamPath, brush = beamBrush, alpha = beamAlpha)
                        drawPath(path = rightBeamPath, brush = beamBrush, alpha = beamAlpha)

                        // 3. Wheels / rail bogies (subtle 30% suspension travel)
                        translate(top = bouncePx * 0.30f) {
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

                        // 4. Main isometric 3-face chassis riding on mechanical suspension
                        translate(top = bouncePx) {
                            // Draw 3 distinct shaded faces: flank (darkest), nose (medium), roof (brightest)
                            drawPath(path = flankPath, brush = flankBrush)
                            drawPath(path = nosePath, brush = noseBrush)
                            drawPath(path = roofPath, brush = roofBrush)

                            // Torino livery accent band along flank and wrapping across front fascia
                            drawPath(path = flankStripePath, color = palette.accentStripe)
                            drawPath(path = noseStripePath, color = palette.accentStripe.copy(alpha = 0.92f))

                            // Panoramic side windows with moving diagonal glass reflection
                            for (winPath in sideWindows) {
                                drawPath(path = winPath, brush = glassBrush)
                            }
                            clipPath(allSideWindowsClipPath) {
                                translate(left = glintShiftPx * 1.15f) {
                                    drawPath(path = sideGlintPath, color = palette.glintColor.copy(alpha = palette.glintColor.alpha * 0.75f))
                                }
                            }

                            // Front LED line display bar + panoramic angled windshield with diagonal reflection
                            drawPath(path = ledPath, color = palette.ledDisplay)
                            drawPath(path = windshieldPath, brush = glassBrush)
                            clipPath(windshieldPath) {
                                translate(left = glintShiftPx) {
                                    drawPath(path = windshieldGlintPath, color = palette.glintColor)
                                }
                            }

                            // Roof hardware: bus HVAC unit OR tram center roof strip + isometric diamond pantograph
                            if (roofPodTopPath != null && roofPodFrontPath != null && roofPodSidePath != null) {
                                drawPath(path = roofPodSidePath, color = palette.roofUnitSide)
                                drawPath(path = roofPodFrontPath, color = palette.noseTop)
                                drawPath(path = roofPodTopPath, color = palette.roofUnitTop)
                            }
                            if (tramRoofStripPath != null) {
                                drawPath(path = tramRoofStripPath, color = palette.accentStripe.copy(alpha = 0.42f))
                            }

                            // Subtle silhouette grounding stroke + crisp specular jewel ridge catchlights
                            drawPath(path = outerSilhouettePath, color = palette.silhouetteOutline, style = outlineStroke)
                            drawLine(
                                color = palette.ridgeCatchlight,
                                start = pRoofFL,
                                end = pRoofFR,
                                strokeWidth = ridgeStroke.width,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = palette.ridgeCatchlight,
                                start = pRoofFR,
                                end = pRoofRR,
                                strokeWidth = ridgeStroke.width,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = palette.ridgeCatchlight.copy(alpha = palette.ridgeCatchlight.alpha * 0.78f),
                                start = pRoofFR,
                                end = pBotFR,
                                strokeWidth = ridgeStroke.width * 0.9f,
                                cap = StrokeCap.Round,
                            )

                            // Twin subtle warm micro-headlights (never oversized globes)
                            val coreColor = lerp(palette.headlightCore, Color.White, (flash * 0.62f).coerceIn(0f, 0.62f))
                            val coreAlpha = (palette.headlightBaseAlpha + flash * 0.28f).coerceIn(0f, 1f)
                            drawCircle(
                                color = palette.headlightBeam,
                                radius = lampRadius * (1.85f + flash * 0.55f),
                                center = leftLampPos,
                                alpha = (0.34f * palette.headlightBaseAlpha + flash * 0.36f).coerceIn(0f, 0.85f),
                            )
                            drawCircle(
                                color = palette.headlightBeam,
                                radius = lampRadius * (1.85f + flash * 0.55f),
                                center = rightLampPos,
                                alpha = (0.34f * palette.headlightBaseAlpha + flash * 0.36f).coerceIn(0f, 0.85f),
                            )
                            drawCircle(
                                color = coreColor,
                                radius = lampRadius,
                                center = leftLampPos,
                                alpha = coreAlpha,
                            )
                            drawCircle(
                                color = coreColor,
                                radius = lampRadius,
                                center = rightLampPos,
                                alpha = coreAlpha,
                            )

                            // Isometric articulated diamond pantograph for Turin trams
                            if (isTram) {
                                val pBaseX = len * 0.52f
                                val pMidY = wid * 0.5f
                                val pTopZ = zTop + 0.29f + pantoExtraZ
                                val pMidZ = (zTop + pTopZ) * 0.52f
                                val baseAnchor = iso(pBaseX, pMidY, zTop)
                                val elbowFront = iso(pBaseX - 0.24f, pMidY, pMidZ)
                                val elbowRear = iso(pBaseX + 0.24f, pMidY, pMidZ)
                                val topCenter = iso(pBaseX, pMidY, pTopZ)
                                val shoeLeft = iso(pBaseX, pMidY + 0.26f, pTopZ)
                                val shoeRight = iso(pBaseX, pMidY - 0.26f, pTopZ)

                                drawLine(
                                    color = palette.pantographColor,
                                    start = baseAnchor,
                                    end = elbowFront,
                                    strokeWidth = pantoStroke.width * 0.82f,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.pantographColor,
                                    start = elbowFront,
                                    end = topCenter,
                                    strokeWidth = pantoStroke.width * 0.82f,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.pantographColor,
                                    start = baseAnchor,
                                    end = elbowRear,
                                    strokeWidth = pantoStroke.width * 0.82f,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.pantographColor,
                                    start = elbowRear,
                                    end = topCenter,
                                    strokeWidth = pantoStroke.width * 0.82f,
                                    cap = StrokeCap.Round,
                                )
                                // Overhead pantograph collector shoe bar aligned across width axis
                                drawLine(
                                    color = palette.pantographColor,
                                    start = shoeLeft,
                                    end = shoeRight,
                                    strokeWidth = pantoStroke.width,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                },
        )
    }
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
        size = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f),
    )
    drawOval(
        color = hubColor,
        topLeft = Offset(center.x - rx * 0.42f, center.y - ry * 0.42f),
        size = androidx.compose.ui.geometry.Size(rx * 0.84f, ry * 0.84f),
    )
}
