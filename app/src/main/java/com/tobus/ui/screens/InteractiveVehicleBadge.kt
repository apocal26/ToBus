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
import androidx.compose.ui.geometry.Size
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

/**
 * Tactile 3D pop-out isometric miniature of a Turin bus or articulated 2-module tram
 * for [SelectedBusInspectorCard].
 *
 * - Pedestal stays compact (`42–44.dp` centered inside a `48.dp` touch slot) with ZERO clip on
 *   the outer container so the sculpted vehicle, pantograph, and fading headlight cones intentionally
 *   pop out beyond the frame without ever overlapping the adjacent title.
 * - Pure hardware industrial craft: rounded Bézier silhouettes, mirrored steel-blue glass,
 *   articulated Turin tram bellows + clean half-diamond pantograph with micro-spark, sculpted bus
 *   roof climate pods + side mirrors, and true 0-FPS rest discipline.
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

    // Outer touch & layout slot stays 48.dp (cleanly aligned with header & 6..11dp title gap);
    // visual pedestal is inset at 42–44.dp so the unclipped 3D miniature truly pops out!
    val outerSlotSize = 48.dp
    val pedestalSize = if (isExpressive) 44.dp else 42.dp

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

    // Animatable channels — read strictly in graphicsLayer / draw phase (zero recompositions per frame)
    val dragRotX = remember { Animatable(0f) }
    val dragRotY = remember { Animatable(0f) }
    val tapRotX = remember { Animatable(0f) }
    val tapRotY = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val arrivalSlide = remember { Animatable(0f) } // +1 = approaching from up-right along track, 0 = centered
    val brakePitchDeg = remember { Animatable(0f) }
    val suspensionYDp = remember { Animatable(0f) }
    val rollDeg = remember { Animatable(0f) }
    val trackScroll = remember { Animatable(0f) }
    val headlightFlash = remember { Animatable(0f) }
    val pantographLift = remember { Animatable(0f) }
    val pantographSpark = remember { Animatable(0f) }
    val glintSweep = remember { Animatable(0f) }

    // Vehicle-switch arrival: quick isometric slide along track + gentle nose-dive braking settle
    var lastVehicleKey by remember { mutableStateOf(vehicleKey) }
    LaunchedEffect(vehicleKey, isReducedMotion) {
        if (isReducedMotion) {
            lastVehicleKey = vehicleKey
            arrivalSlide.snapTo(0f)
            brakePitchDeg.snapTo(0f)
            popScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (vehicleKey != lastVehicleKey) {
            lastVehicleKey = vehicleKey
            arrivalSlide.snapTo(1f)
            popScale.snapTo(0.92f)
            launch {
                arrivalSlide.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(250, easing = FastOutSlowInEasing),
                )
                // Tactile nose-dive braking settle once centered on pedestal
                launch {
                    brakePitchDeg.animateTo(-2.6f, tween(95, easing = FastOutSlowInEasing))
                    brakePitchDeg.animateTo(
                        0f,
                        spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMedium),
                    )
                }
                launch {
                    suspensionYDp.animateTo(1.5f, tween(95, easing = FastOutSlowInEasing))
                    suspensionYDp.animateTo(
                        0f,
                        spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
                    )
                }
            }
            launch {
                popScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.60f, stiffness = Spring.StiffnessMedium),
                )
            }
        }
    }

    // Moving choreography: expressive short rolling bursts followed by true 0-FPS calm rests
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
            // 1. Short, clearly legible rolling burst (~850ms): 2 suspension beats + crisp track glide
            val glideMs = (halfMs * 3.2f).roundToInt()
            launch {
                trackScroll.snapTo(0f)
                trackScroll.animateTo(1f, tween(glideMs, easing = LinearEasing))
            }
            // Beat 1: forward lean + elastic bounce
            launch {
                rollDeg.animateTo(-pitchAmp, tween(halfMs, easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(-amp, tween(halfMs, easing = FastOutSlowInEasing))
            launch {
                rollDeg.animateTo(pitchAmp * 0.55f, tween((halfMs * 0.85f).roundToInt(), easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(amp * 0.36f, tween((halfMs * 0.85f).roundToInt(), easing = FastOutSlowInEasing))
            // Beat 2: lighter follow-up cadence then crisp level settle
            suspensionYDp.animateTo(-amp * 0.52f, tween((halfMs * 0.72f).roundToInt(), easing = FastOutSlowInEasing))
            launch {
                rollDeg.animateTo(0f, tween((halfMs * 0.80f).roundToInt(), easing = FastOutSlowInEasing))
            }
            suspensionYDp.animateTo(0f, tween((halfMs * 0.80f).roundToInt(), easing = FastOutSlowInEasing))

            // 2. True 0-FPS rest pause between rolling bursts (prevents continuous 90-120Hz GPU burn)
            delay(restMs + if (burstIdx % 2 == 0) 0L else 420L)
            burstIdx++
        }
    }

    // Rare mechanical "charm moments" (0 FPS between events):
    // - Moving (every 4.5-6.8s): tram electric pantograph micro-spark OR bus pneumatic settle / glint+headlights
    // - Stationary/Terminus/Depot (every 7.2-9.6s): rare soft double headlight flash or suspension sigh
    LaunchedEffect(
        physics.motionState,
        physics.allowPlayfulIdleCue,
        isTram,
        isReducedMotion,
        isResumed,
        vehicleKey,
    ) {
        if (isReducedMotion || !isResumed || physics.motionState == VehicleBadgeMotionState.WARNING) {
            if (headlightFlash.value != 0f) headlightFlash.snapTo(0f)
            if (pantographLift.value != 0f) pantographLift.snapTo(0f)
            if (pantographSpark.value != 0f) pantographSpark.snapTo(0f)
            return@LaunchedEffect
        }
        val isMovingLoop = physics.motionState == VehicleBadgeMotionState.MOVING
        if (!isMovingLoop && !physics.allowPlayfulIdleCue) return@LaunchedEffect

        var cueIndex = abs(vehicleKey.hashCode()) % 3
        while (true) {
            val waitMs = if (isMovingLoop) {
                when (cueIndex % 3) {
                    0 -> 4_600L
                    1 -> 5_800L
                    else -> 6_700L
                }
            } else {
                when (cueIndex % 3) {
                    0 -> 7_400L
                    1 -> 8_600L
                    else -> 9_800L
                }
            }
            delay(waitMs)

            if (isTram) {
                if (isMovingLoop || cueIndex % 2 == 0) {
                    // Electric micro-spark at pantograph collector shoe + subtle elastic recoil
                    launch {
                        pantographSpark.snapTo(0f)
                        pantographSpark.animateTo(1f, tween(70, easing = FastOutSlowInEasing))
                        pantographSpark.animateTo(0.18f, tween(65, easing = FastOutSlowInEasing))
                        pantographSpark.animateTo(0.85f, tween(60, easing = FastOutSlowInEasing))
                        pantographSpark.animateTo(0f, tween(170, easing = FastOutSlowInEasing))
                    }
                    pantographLift.animateTo(0.9f, tween(95, easing = FastOutSlowInEasing))
                    pantographLift.animateTo(
                        0f,
                        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                    )
                } else {
                    // Discreet double headlight flash when parked
                    headlightFlash.animateTo(0.92f, tween(100, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0.12f, tween(90, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0.86f, tween(105, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
                }
            } else {
                if (cueIndex % 2 == 0) {
                    // Pneumatic suspension kneeling / sigh (~1.5dp dip then soft rise)
                    val dipDp = if (isMovingLoop) 1.55f else 1.15f
                    suspensionYDp.animateTo(dipDp, tween(210, easing = FastOutSlowInEasing))
                    suspensionYDp.animateTo(
                        0f,
                        spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessLow),
                    )
                } else {
                    // Playful quick double headlight blink + specular glint sweep across windows
                    launch {
                        glintSweep.snapTo(-1.1f)
                        glintSweep.animateTo(1.1f, tween(380, easing = FastOutSlowInEasing))
                        glintSweep.snapTo(0f)
                    }
                    headlightFlash.animateTo(0.96f, tween(90, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0.10f, tween(80, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0.90f, tween(95, easing = FastOutSlowInEasing))
                    headlightFlash.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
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
        )
    }

    val pedestalShape = if (isExpressive) ExpressiveCookie7Shape else RoundedCornerShape(13.dp)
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
                        dragRotX.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        dragRotY.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = Spring.StiffnessMediumLow))
                    }
                }
            } else {
                performLightHaptic(view, LightHapticKind.SELECT_BUS)
                if (!isReducedMotion) {
                    val sideKick = if (startPos.x >= badgeSizePx * 0.5f) 15f else -15f
                    scope.launch {
                        popScale.animateTo(1.12f, tween(85, easing = FastOutSlowInEasing))
                        popScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        tapRotY.animateTo(sideKick, tween(85, easing = FastOutSlowInEasing))
                        tapRotY.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        tapRotX.animateTo(-10f, tween(85, easing = FastOutSlowInEasing))
                        tapRotX.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMediumLow))
                    }
                    scope.launch {
                        glintSweep.snapTo(-1.1f)
                        glintSweep.animateTo(1.1f, tween(340, easing = FastOutSlowInEasing))
                        glintSweep.snapTo(0f)
                    }
                    if (!hasWarning) {
                        scope.launch {
                            headlightFlash.animateTo(1f, tween(85, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.12f, tween(75, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0.96f, tween(90, easing = FastOutSlowInEasing))
                            headlightFlash.animateTo(0f, tween(175, easing = FastOutSlowInEasing))
                        }
                        if (isTram) {
                            scope.launch {
                                pantographSpark.snapTo(0f)
                                pantographSpark.animateTo(1f, tween(70, easing = FastOutSlowInEasing))
                                pantographSpark.animateTo(0f, tween(210, easing = FastOutSlowInEasing))
                            }
                            scope.launch {
                                pantographLift.animateTo(1f, tween(100, easing = FastOutSlowInEasing))
                                pantographLift.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.44f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        } else {
                            scope.launch {
                                suspensionYDp.animateTo(1.35f, tween(90, easing = FastOutSlowInEasing))
                                suspensionYDp.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMedium),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val cameraDist = 11f * density.density

    // Outer container: ZERO .clip(...) so the sculpted miniature & light cones truly pop out!
    Box(
        modifier = modifier
            .size(outerSlotSize)
            .then(touchModifier),
        contentAlignment = Alignment.Center,
    ) {
        // Layer 1: Compact clipped pedestal base (42dp Glass squircle / 44dp Expressive Cookie7)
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

        // Layer 2: Unclipped 3D pop-out miniature extending ~54-56dp diagonally over the pedestal
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = false
                    val totalRotX = normalizeBadgeSignedAngle180(dragRotX.value + tapRotX.value)
                        .coerceIn(-22f, 22f)
                    val totalRotY = normalizeBadgeSignedAngle180(dragRotY.value + tapRotY.value)
                        .coerceIn(-24f, 24f)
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

                    // Pop-out visual footprint (~112% of 48dp slot = ~54dp diagonal presence),
                    // intentionally biased slightly left/up so the pantograph & nose pop cleanly
                    // without ever colliding with the adjacent title on the right!
                    val len = if (isTram) 1.82f else 1.54f
                    val wid = if (isTram) 0.62f else 0.72f
                    val zBase = if (isTram) 0.14f else 0.16f
                    val bodyH = if (isTram) 0.68f else 0.74f
                    val zTop = zBase + bodyH
                    val maxVisualZ = if (isTram) zTop + 0.36f else zTop + 0.13f

                    val minIsoX = -wid * ISO_COS
                    val maxIsoX = len * ISO_COS
                    val minIsoY = -(len + wid) * ISO_SIN - maxVisualZ
                    val maxIsoY = 0.08f
                    val spanX = maxIsoX - minIsoX
                    val spanY = maxIsoY - minIsoY

                    // Generous pop-out scale: ~4-6dp intentionally extends past the 42-44dp pedestal!
                    val targetSpanW = w * if (isTram) 1.12f else 1.07f
                    val targetSpanH = h * if (isTram) 1.14f else 1.08f
                    val isoScale = minOf(targetSpanW / spanX, targetSpanH / spanY)

                    // Subtle -1.8dp left bias protects right-side title clearance while letting nose+headlights shine
                    val leftBiasPx = w * 0.035f
                    val originX = w * 0.5f - leftBiasPx - ((minIsoX + maxIsoX) * 0.5f) * isoScale
                    val originY = h * 0.5f + h * 0.015f - ((minIsoY + maxIsoY) * 0.5f) * isoScale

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
                        val pRoofRR: Offset,
                        val pBotFR: Offset,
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
                        val winZBot = zBase + bodyH * 0.39f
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

                        val stripeZTop = winZBot - 0.04f
                        val stripeZBot = stripeZTop - 0.09f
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
                                    iso(x0 + rake * 0.25f, 0.02f, stripeZBot),
                                    iso(x0 + rake * 0.25f, wid - 0.02f, stripeZBot),
                                    iso(x0 + rake * 0.35f, wid - 0.02f, stripeZTop),
                                    iso(x0 + rake * 0.35f, 0.02f, stripeZTop),
                                ),
                                cornerRadiusPx = windowCornerR * 0.4f,
                            )
                        } else {
                            null
                        }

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
                            pRoofRR = pRoofRR,
                            pBotFR = pBotFR,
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

                    // --- Bus-only sculpted roof HVAC pods + protruding bumper + side wing mirrors ---
                    data class RoofPodPaths(val side: Path, val front: Path, val top: Path)
                    val busRoofPods: List<RoofPodPaths> = if (!isTram) {
                        listOf(0.32f to 0.76f, 0.92f to 1.32f).map { (px0, px1) ->
                            val py0 = 0.14f
                            val py1 = wid - 0.14f
                            val pz1 = zTop + 0.09f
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

                    // Mini wing mirrors for Bus (far-left protruding mirror + near A-pillar mirror)
                    val mirrorFarStem = iso(0.06f, wid, zBase + bodyH * 0.62f) to iso(0.02f, wid + 0.12f, zBase + bodyH * 0.66f)
                    val mirrorFarHead = iso(0.02f, wid + 0.12f, zBase + bodyH * 0.69f) to iso(0.02f, wid + 0.12f, zBase + bodyH * 0.54f)
                    val mirrorNearStem = iso(0.06f, 0f, zBase + bodyH * 0.62f) to iso(0.02f, -0.10f, zBase + bodyH * 0.66f)
                    val mirrorNearHead = iso(0.02f, -0.10f, zBase + bodyH * 0.69f) to iso(0.02f, -0.10f, zBase + bodyH * 0.54f)

                    // --- Front Nose: Bright LED line display + Rounded Panoramic Windshield ---
                    val frontRake = if (isTram) 0.11f else 0.09f
                    val ledZTop = zTop - 0.055f
                    val ledZBot = zTop - 0.145f
                    val ledPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(frontRake * 0.80f, wid * 0.15f, ledZBot),
                            iso(frontRake * 0.80f, wid * 0.85f, ledZBot),
                            iso(frontRake * 0.93f, wid * 0.85f, ledZTop),
                            iso(frontRake * 0.93f, wid * 0.15f, ledZTop),
                        ),
                        cornerRadiusPx = windowCornerR * 0.6f,
                    )

                    val windZTop = ledZBot - 0.035f
                    val windZBot = zBase + bodyH * 0.34f
                    val windshieldPath = buildRoundedIsoPolyPath(
                        listOf(
                            iso(frontRake * 0.34f, wid * 0.085f, windZBot),
                            iso(frontRake * 0.34f, wid * 0.915f, windZBot),
                            iso(frontRake * 0.72f, wid * 0.915f, windZTop),
                            iso(frontRake * 0.72f, wid * 0.085f, windZTop),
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

                    // --- Soft Warm Oval Headlights + Unclipped Smoothly Fading Light Cones ---
                    val lampZ = zBase + bodyH * 0.17f
                    val leftLampPos = iso(0.01f, wid * 0.78f, lampZ)
                    val rightLampPos = iso(0.01f, wid * 0.22f, lampZ)
                    val lampRx = (isoScale * 0.072f).coerceIn(1.5f, 3.3f)
                    val lampRy = (isoScale * 0.052f).coerceIn(1.2f, 2.5f)

                    val leftBeamPath = Path().apply {
                        val b0 = leftLampPos
                        val b1 = iso(-0.56f, wid * 1.06f, 0.01f)
                        val b2 = iso(-0.56f, wid * 0.50f, 0.01f)
                        moveTo(b0.x, b0.y)
                        lineTo(b1.x, b1.y)
                        lineTo(b2.x, b2.y)
                        close()
                    }
                    val rightBeamPath = Path().apply {
                        val b0 = rightLampPos
                        val b1 = iso(-0.56f, wid * 0.48f, 0.01f)
                        val b2 = iso(-0.56f, -wid * 0.08f, 0.01f)
                        moveTo(b0.x, b0.y)
                        lineTo(b1.x, b1.y)
                        lineTo(b2.x, b2.y)
                        close()
                    }
                    // Fades smoothly to 0 alpha well before reaching any card edge — ZERO clipping!
                    val beamBrush = Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to palette.headlightBeam.copy(alpha = 0.44f),
                            0.55f to palette.headlightBeam.copy(alpha = 0.16f),
                            1.0f to palette.headlightBeam.copy(alpha = 0f),
                        ),
                        start = iso(0f, wid * 0.5f, lampZ),
                        end = iso(-0.56f, wid * 0.5f, 0f),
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
                    val mirrorStrokeWidth = (w * 0.018f).coerceIn(1.0f, 2.0f)
                    val trackStrokeWidth = (w * 0.015f).coerceIn(0.85f, 1.5f)
                    val ribStrokeWidth = (w * 0.011f).coerceIn(0.7f, 1.2f)

                    // Subtle steel rails beneath tram
                    val rail1Start = iso(-0.24f, wid * 0.22f, 0f)
                    val rail1End = iso(len + 0.18f, wid * 0.22f, 0f)
                    val rail2Start = iso(-0.24f, wid * 0.78f, 0f)
                    val rail2End = iso(len + 0.18f, wid * 0.78f, 0f)

                    // Arrival slide vector along isometric track (+x direction = up-right)
                    val arrivalVecX = ISO_COS * isoScale * 0.55f
                    val arrivalVecY = -ISO_SIN * isoScale * 0.55f

                    onDrawBehind {
                        val bouncePx = suspensionYDp.value * this.density
                        val flash = headlightFlash.value.coerceIn(0f, 1f)
                        val pantoExtraZ = pantographLift.value.coerceIn(0f, 1f) * 0.095f
                        val spark = pantographSpark.value.coerceIn(0f, 1f)
                        val slide = arrivalSlide.value.coerceIn(0f, 1.2f)
                        val slideDx = arrivalVecX * slide
                        val slideDy = arrivalVecY * slide
                        val glintNorm = computeWindshieldGlintShift(
                            rotXDeg = dragRotX.value + tapRotX.value,
                            rotYDeg = dragRotY.value + tapRotY.value,
                            tapSweep = glintSweep.value,
                        )
                        val glintShiftPx = glintNorm * (wid * 0.42f * isoScale)
                        val scrollFrac = trackScroll.value.coerceIn(0f, 1f)

                        // 1. Soft radial backlight glow behind miniature in dark themes
                        if (ambientGlowBrush != null) {
                            drawRect(brush = ambientGlowBrush)
                        }

                        // 2. Ground plane: minimal tram rails + subtle moving dashes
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
                        if (physics.motionState == VehicleBadgeMotionState.MOVING && scrollFrac > 0.001f && scrollFrac < 0.999f) {
                            val dashCount = 3
                            for (i in 0 until dashCount) {
                                val t = (i.toFloat() / dashCount + scrollFrac) % 1f
                                val x0 = -0.14f + t * (len + 0.24f)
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

                        // 3. Vehicle + shadows (translated together during arrival slide)
                        translate(left = slideDx, top = slideDy) {
                            // Double pop-out shadow: elevated pedestal drop shadow + dark contact shadow
                            drawPath(path = dropShadowPath, brush = dropShadowBrush)
                            drawPath(path = contactShadowPath, brush = contactShadowBrush)

                            // Soft unclipped headlight cones smoothly fading to 0 alpha
                            val beamAlpha = (palette.headlightBaseAlpha * 0.80f + flash * 0.45f).coerceIn(0f, 1f)
                            drawPath(path = leftBeamPath, brush = beamBrush, alpha = beamAlpha)
                            drawPath(path = rightBeamPath, brush = beamBrush, alpha = beamAlpha)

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

                            // Main sculpted 3D pop-out chassis riding on mechanical suspension
                            translate(top = bouncePx) {
                                // Far-side bus mirror drawn behind nose so it protrudes cleanly to the left
                                if (!isTram) {
                                    drawLine(
                                        color = palette.bumperColor,
                                        start = mirrorFarStem.first,
                                        end = mirrorFarStem.second,
                                        strokeWidth = mirrorStrokeWidth * 0.8f,
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = palette.roofFront,
                                        start = mirrorFarHead.first,
                                        end = mirrorFarHead.second,
                                        strokeWidth = mirrorStrokeWidth * 1.35f,
                                        cap = StrokeCap.Round,
                                    )
                                }

                                // A. Rear tram module + dark central articulated accordion bellows (back-to-front painter's order!)
                                if (rearTramModule != null && bellowsSidePath != null && bellowsRoofPath != null) {
                                    drawPath(path = rearTramModule.flankPath, brush = flankBrush)
                                    drawPath(path = rearTramModule.roofPath, brush = roofBrush)
                                    drawPath(path = rearTramModule.flankStripe, color = palette.accentStripe)
                                    for (win in rearTramModule.sideWindows) {
                                        drawPath(path = win, brush = glassBrush)
                                    }
                                    drawPath(path = rearTramModule.outerOutline, color = palette.silhouetteOutline, style = outlineStroke)
                                    drawLine(
                                        color = palette.ridgeCatchlight,
                                        start = rearTramModule.pRoofFR,
                                        end = rearTramModule.pRoofRR,
                                        strokeWidth = ridgeStrokeWidth,
                                        cap = StrokeCap.Round,
                                    )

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

                                // B. Front module (or full sculpted bus body)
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
                                clipPath(allSideWindowsClip) {
                                    translate(left = glintShiftPx * 1.15f) {
                                        drawPath(path = sideGlintPath, color = palette.glintColor.copy(alpha = palette.glintColor.alpha * 0.72f))
                                    }
                                }

                                // Bright LED line display + rounded panoramic windshield with reactive reflection
                                drawPath(path = ledPath, color = palette.ledDisplay)
                                drawPath(path = windshieldPath, brush = glassBrush)
                                clipPath(windshieldPath) {
                                    translate(left = glintShiftPx) {
                                        drawPath(path = windshieldGlintPath, color = palette.glintColor)
                                    }
                                }

                                // Bus rounded dual climate pods on roof
                                for (pod in busRoofPods) {
                                    drawPath(path = pod.side, color = palette.roofUnitSide)
                                    drawPath(path = pod.front, color = palette.noseTop)
                                    drawPath(path = pod.top, color = palette.roofUnitTop)
                                }

                                // Clean silhouette outline + continuous specular catchlight ridges
                                drawPath(path = frontModule.outerOutline, color = palette.silhouetteOutline, style = outlineStroke)
                                drawLine(
                                    color = palette.ridgeCatchlight,
                                    start = frontModule.pRoofFL,
                                    end = frontModule.pRoofFR,
                                    strokeWidth = ridgeStrokeWidth,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.ridgeCatchlight,
                                    start = frontModule.pRoofFR,
                                    end = frontModule.pRoofRR,
                                    strokeWidth = ridgeStrokeWidth,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.ridgeCatchlight.copy(alpha = palette.ridgeCatchlight.alpha * 0.78f),
                                    start = frontModule.pRoofFR,
                                    end = frontModule.pBotFR,
                                    strokeWidth = ridgeStrokeWidth * 0.88f,
                                    cap = StrokeCap.Round,
                                )

                                // Near-side bus mirror drawn cleanly in front of A-pillar
                                if (!isTram) {
                                    drawLine(
                                        color = palette.bumperColor,
                                        start = mirrorNearStem.first,
                                        end = mirrorNearStem.second,
                                        strokeWidth = mirrorStrokeWidth * 0.8f,
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = palette.roofFront,
                                        start = mirrorNearHead.first,
                                        end = mirrorNearHead.second,
                                        strokeWidth = mirrorStrokeWidth * 1.35f,
                                        cap = StrokeCap.Round,
                                    )
                                }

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

                                // Clean geometric Turin single-arm pantograph (< knee opening left,
                                // collector shoe perched cleanly on top with ZERO crossing!)
                                // + electric blue-gold micro-spark at contact shoe!
                                if (isTram) {
                                    val pMidY = wid * 0.5f
                                    val pTopZ = zTop + 0.38f + pantoExtraZ
                                    val pMidZ = zTop + 0.16f + pantoExtraZ * 0.45f
                                    val baseAnchor = iso(0.56f, pMidY, zTop)
                                    val elbow = iso(0.24f, pMidY, pMidZ)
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

                                    // Electric blue-gold micro-spark star at collector contact point
                                    if (spark > 0.02f) {
                                        val sparkR = (isoScale * 0.16f) * (0.65f + spark * 0.55f)
                                        drawCircle(
                                            color = palette.sparkHaloColor,
                                            radius = sparkR * 1.45f,
                                            center = apex,
                                            alpha = (spark * 0.62f).coerceIn(0f, 0.7f),
                                        )
                                        drawLine(
                                            color = palette.sparkCoreColor,
                                            start = Offset(apex.x - sparkR, apex.y),
                                            end = Offset(apex.x + sparkR, apex.y),
                                            strokeWidth = pantoStrokeWidth * 0.75f,
                                            cap = StrokeCap.Round,
                                            alpha = spark,
                                        )
                                        drawLine(
                                            color = palette.sparkCoreColor,
                                            start = Offset(apex.x, apex.y - sparkR),
                                            end = Offset(apex.x, apex.y + sparkR),
                                            strokeWidth = pantoStrokeWidth * 0.75f,
                                            cap = StrokeCap.Round,
                                            alpha = spark,
                                        )
                                        drawCircle(
                                            color = palette.sparkCoreColor,
                                            radius = sparkR * 0.34f,
                                            center = apex,
                                            alpha = spark,
                                        )
                                    }
                                }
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
        size = Size(rx * 2f, ry * 2f),
    )
    drawOval(
        color = hubColor,
        topLeft = Offset(center.x - rx * 0.42f, center.y - ry * 0.42f),
        size = Size(rx * 0.84f, ry * 0.84f),
    )
}
