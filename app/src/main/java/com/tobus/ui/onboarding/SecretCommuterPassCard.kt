package com.tobus.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.BuildConfig
import com.tobus.data.model.tr
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class SecretPassPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val accent: Color,
    val foilHighlight: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val badgeBg: Color,
    val badgeBorder: Color,
    val chipNeutralBg: Color,
    val chipNeutralBorder: Color,
    val divider: Color,
    val rimLight: Color,
    val rimAccent: Color,
    val magStripeBg: Color,
    val magStripeEdge: Color,
    val grainAlpha: Float,
)

@Composable
private fun rememberSecretPassPalette(): SecretPassPalette {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val primary = ToBusThemeTokens.primaryAccent

    return remember(isExpressive, isDarkSurface, colorScheme, primary) {
        if (isExpressive && !isDarkSurface) {
            // Crisp brushed titanium-pearl surface aligned with Material You light theme
            SecretPassPalette(
                bgTop = lerp(colorScheme.surfaceContainerLowest, Color.White, 0.35f),
                bgBottom = lerp(colorScheme.surfaceContainerHigh, colorScheme.primaryContainer, 0.22f),
                accent = primary,
                foilHighlight = Color.White,
                textPrimary = colorScheme.onSurface,
                textSecondary = colorScheme.onSurfaceVariant,
                textMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                badgeBg = primary.copy(alpha = 0.12f),
                badgeBorder = primary.copy(alpha = 0.36f),
                chipNeutralBg = colorScheme.onSurface.copy(alpha = 0.06f),
                chipNeutralBorder = colorScheme.onSurface.copy(alpha = 0.14f),
                divider = colorScheme.onSurface.copy(alpha = 0.11f),
                rimLight = Color.White.copy(alpha = 0.92f),
                rimAccent = primary.copy(alpha = 0.55f),
                magStripeBg = colorScheme.onSurface.copy(alpha = 0.12f),
                magStripeEdge = colorScheme.onSurface.copy(alpha = 0.16f),
                grainAlpha = 0.045f,
            )
        } else if (isExpressive) {
            // Crisp dark anodized Material You card (no muddy complementary cross-tint)
            val baseDark = lerp(colorScheme.surfaceContainerHigh, Color(0xFF0B0D12), 0.38f)
            SecretPassPalette(
                bgTop = lerp(baseDark, Color.White, 0.045f),
                bgBottom = lerp(colorScheme.surfaceContainerLowest, Color(0xFF07090D), 0.50f),
                accent = primary,
                foilHighlight = lerp(primary, Color.White, 0.78f),
                textPrimary = Color(0xFFF4F6FA),
                textSecondary = Color(0xFFA7B0BF),
                textMuted = Color(0xFF7B8596),
                badgeBg = primary.copy(alpha = 0.15f),
                badgeBorder = primary.copy(alpha = 0.44f),
                chipNeutralBg = Color.White.copy(alpha = 0.06f),
                chipNeutralBorder = Color.White.copy(alpha = 0.14f),
                divider = Color.White.copy(alpha = 0.10f),
                rimLight = Color.White.copy(alpha = 0.44f),
                rimAccent = primary.copy(alpha = 0.62f),
                magStripeBg = Color(0xFF06070B),
                magStripeEdge = Color.White.copy(alpha = 0.10f),
                grainAlpha = 0.04f,
            )
        } else {
            // Crisp machined obsidian graphite card with razor-clean accent rim & specular sheen
            SecretPassPalette(
                bgTop = Color(0xFF171B24),
                bgBottom = Color(0xFF0B0E14),
                accent = primary,
                foilHighlight = lerp(primary, Color.White, 0.80f),
                textPrimary = Color(0xFFF5F7FB),
                textSecondary = Color(0xFFA2ACBC),
                textMuted = Color(0xFF717C8F),
                badgeBg = primary.copy(alpha = 0.15f),
                badgeBorder = primary.copy(alpha = 0.46f),
                chipNeutralBg = Color.White.copy(alpha = 0.06f),
                chipNeutralBorder = Color.White.copy(alpha = 0.14f),
                divider = Color.White.copy(alpha = 0.10f),
                rimLight = Color.White.copy(alpha = 0.42f),
                rimAccent = primary.copy(alpha = 0.66f),
                magStripeBg = Color(0xFF06080C),
                magStripeEdge = Color.White.copy(alpha = 0.10f),
                grainAlpha = 0.038f,
            )
        }
    }
}

/**
 * Unified 3D ToBus Torino pass card with front identity & back personal stats record.
 * Maps direct physical gestures to distinct Android HD haptic compositions:
 * - Glide surface: velvety machined-metal micro-ridges (`PRIMITIVE_LOW_TICK`)
 * - Cross dashed perforation line: cardstock perforation zip + luminous line pulse
 * - Tap tram emblem: Turin 2800 brass tram foot-bell ("din-din") + concentric wave rings
 * - Quick tap card: 360° flywheel spin (`PRIMITIVE_SPIN` + decelerating bearing ticks)
 * - Horizontal swipe: 180° magnetic flip (`PRIMITIVE_QUICK_RISE` -> `CLICK` -> `THUD`)
 * - Press & hold -> release: deep resonant `PRIMITIVE_SLOW_RISE` charge -> 720° super-spin burst
 */
@Composable
internal fun SecretCommuterPassCard(
    topLines: List<String>,
    topStopName: String?,
    daysUsed: Int,
    historicTramLabels: List<String>,
    memberSinceLabel: String,
    flipTriggerSeq: Int,
    haptics: OnboardingHaptics?,
    onFlipSideChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val colors = rememberSecretPassPalette()

    val deviceTiltState = rememberDeviceTiltOffset(enabled = !isReducedMotion)

    // Smooth 3D fidget physics
    val touchTiltX = remember { Animatable(0f) }
    val touchTiltY = remember { Animatable(0f) }
    val touchDragX = remember { Animatable(0f) }
    val touchDragY = remember { Animatable(0f) }
    val touchScale = remember { Animatable(1f) }
    val spinRotationY = remember { Animatable(0f) }
    val kickRotX = remember { Animatable(0f) }
    val kickRotY = remember { Animatable(0f) }
    val kickRotZ = remember { Animatable(0f) }
    val kickScale = remember { Animatable(1f) }
    val flashSweep = remember { Animatable(0f) }
    val shockwave = remember { Animatable(0f) }
    val holdCharge = remember { Animatable(0f) }
    val perforationFlash = remember { Animatable(0f) }
    val bellRipple = remember { Animatable(0f) }
    val bellRecoil = remember { Animatable(1f) }

    val isPointerDownState = remember { mutableStateOf(false) }
    val sheenBiasXState = remember { mutableFloatStateOf(0.32f) }
    val sheenBiasYState = remember { mutableFloatStateOf(0.24f) }
    val shockwaveOriginState = remember { mutableStateOf(Offset(0.5f, 0.42f)) }
    val shockwaveColorState = remember { mutableStateOf(colors.accent) }

    LaunchedEffect(Unit) {
        if (!isReducedMotion) {
            flashSweep.snapTo(0f)
            flashSweep.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
            flashSweep.snapTo(0f)
        }
    }

    /**
     * Turns the pass, each edge, the landing and the last swing felt when they happen. Phones without fine vibration get [whole],
     * the pattern written for that turn. Targets start from where the pass is going, not from where it is: a tap during a turn
     * left it resting crooked.
     */
    suspend fun spinTo(target: Float, spec: SpringSpec<Float>, launchStrength: Float, whole: OnboardingHaptics.() -> Unit) {
        val fine = haptics?.takeIf { it.canFollowMotion && !isReducedMotion }
        if (fine == null) haptics?.whole() else fine.playSpinLaunch(launchStrength)
        if (isReducedMotion) {
            spinRotationY.snapTo(target)
            return
        }
        val track = SpinHapticTrack(spinRotationY.value, target)
        spinRotationY.animateTo(target, spec) {
            val touch = if (fine != null) track.step(value, velocity) else null
            if (touch != null) fine?.playSpinTouch(touch, launchStrength)
        }
    }

    var lastHandledFlipSeq by remember { mutableIntStateOf(flipTriggerSeq) }
    LaunchedEffect(flipTriggerSeq) {
        if (flipTriggerSeq != lastHandledFlipSeq) {
            lastHandledFlipSeq = flipTriggerSeq
            launch {
                spinTo(spinRotationY.targetValue + 180f, spring(dampingRatio = 0.62f, stiffness = 175f), 0.6f) { playMagneticFlip() }
            }
            if (!isReducedMotion) {
                shockwaveOriginState.value = Offset(0.5f, 0.45f)
                shockwaveColorState.value = colors.accent
                launch {
                    kickScale.snapTo(1.06f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 260f))
                }
                launch {
                    flashSweep.snapTo(0f)
                    flashSweep.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
                    flashSweep.snapTo(0f)
                }
            }
        }
    }

    val ambientPhaseState: State<Float> = if (!isReducedMotion) {
        val infinite = rememberInfiniteTransition(label = "secret_pass_ambient")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "secret_pass_phase",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val perforationFraction = 0.72f
    val cornerRadius = 24.dp
    val notchRadius = 10.dp
    val ticketShape = remember {
        TurinTicketShape(
            cornerRadius = cornerRadius,
            notchRadius = notchRadius,
            perforationFraction = perforationFraction,
        )
    }
    val reusableDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f) }

    fun computeRotX(): Float {
        if (isReducedMotion) return 0f
        val pointerDown = isPointerDownState.value
        val phase = ambientPhaseState.value
        val idleTiltX = cos(phase * 0.85f) * 1.8f
        val tilt = deviceTiltState.value
        return touchTiltX.value +
            kickRotX.value +
            (if (!pointerDown) idleTiltX + tilt.y * 8.5f else 0f)
    }

    fun computeRotY(): Float {
        if (isReducedMotion) return spinRotationY.value
        val pointerDown = isPointerDownState.value
        val phase = ambientPhaseState.value
        val idleTiltY = sin(phase) * 2.8f
        val tilt = deviceTiltState.value
        return touchTiltY.value +
            kickRotY.value +
            spinRotationY.value +
            (if (!pointerDown) idleTiltY + tilt.x * 11.5f else 0f)
    }

    val isBackFace by remember(isReducedMotion) {
        derivedStateOf {
            val norm = ((computeRotY() % 360f) + 360f) % 360f
            norm in 90f..270f
        }
    }

    LaunchedEffect(isBackFace) {
        onFlipSideChanged(isBackFace)
    }

    val emblemHitWidthPx = with(density) { 86.dp.toPx() }
    val emblemHitHeightPx = with(density) { 80.dp.toPx() }

    val gestureModifier = Modifier.pointerInput(haptics, isReducedMotion, colors.accent, colors.foilHighlight) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val downTimeMs = System.currentTimeMillis()
            val startPos = down.position
            var lastPos = down.position
            var maxTravelPx = 0f
            var lastScrubBucketX = Int.MIN_VALUE
            var lastScrubBucketY = Int.MIN_VALUE
            var prevNormY = (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
            var lastPerfZipMs = 0L
            var wasConsumedByParent = false
            var isHoldCharged = false
            val tapSlop = (viewConfiguration.touchSlop * 1.35f).coerceAtLeast(34f)
            val startedOnBackFace = isBackFace

            isPointerDownState.value = true
            haptics?.playTicketPickup()
            if (!isReducedMotion) {
                scope.launch {
                    touchScale.animateTo(1.045f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium))
                }
            }

            // Armed press-and-hold charge: stationary hold (~300ms) blooms a deep SLOW_RISE swell
            val holdChargeJob: Job = scope.launch {
                delay(300L)
                if (isPointerDownState.value && maxTravelPx < tapSlop) {
                    isHoldCharged = true
                    haptics?.playHoldChargeBloom()
                    if (!isReducedMotion) {
                        launch {
                            touchScale.animateTo(0.955f, tween(340, easing = FastOutSlowInEasing))
                        }
                        launch {
                            holdCharge.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
                        }
                    }
                }
            }

            fun applyPointer(pos: Offset, emitHaptics: Boolean) {
                val w = size.width.coerceAtLeast(1).toFloat()
                val h = size.height.coerceAtLeast(1).toFloat()
                val normY = (pos.y / h).coerceIn(0f, 1f)
                val nx = ((pos.x / w) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                val ny = (normY - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                sheenBiasXState.floatValue = (0.5f + nx * 0.44f).coerceIn(0.06f, 0.94f)
                sheenBiasYState.floatValue = (0.5f + ny * 0.44f).coerceIn(0.08f, 0.94f)

                // 1. Detect crossing the physical dashed perforation line (y ≈ 0.72)
                if (emitHaptics) {
                    val crossedDown = prevNormY < perforationFraction && normY >= perforationFraction
                    val crossedUp = prevNormY > perforationFraction && normY <= perforationFraction
                    val nowMs = System.currentTimeMillis()
                    if ((crossedDown || crossedUp) && nowMs - lastPerfZipMs >= 150L) {
                        lastPerfZipMs = nowMs
                        haptics?.playPerforationZip()
                        if (!isReducedMotion) {
                            scope.launch {
                                perforationFlash.snapTo(1f)
                                perforationFlash.animateTo(0f, tween(360, easing = FastOutSlowInEasing))
                            }
                        }
                    }
                }
                prevNormY = normY

                // 2. Machined-metal micro-ridge scrubbing
                val bx = (nx * 4.0f).toInt()
                val by = (ny * 3.0f).toInt()
                if (emitHaptics && (bx != lastScrubBucketX || by != lastScrubBucketY)) {
                    lastScrubBucketX = bx
                    lastScrubBucketY = by
                    val radialIntensity = hypot(nx, ny).coerceIn(0.24f, 0.88f)
                    haptics?.playEmbossedMicroRidge(radialIntensity)
                } else if (!emitHaptics) {
                    lastScrubBucketX = bx
                    lastScrubBucketY = by
                }

                if (!isReducedMotion) {
                    scope.launch {
                        touchTiltY.snapTo(nx * 21f)
                        touchTiltX.snapTo(-ny * 16f)
                        touchDragX.snapTo(nx * 11f)
                        touchDragY.snapTo(ny * 8.5f)
                    }
                }
            }

            applyPointer(down.position, emitHaptics = false)
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) {
                    wasConsumedByParent = true
                    break
                }
                if (!change.pressed) {
                    lastPos = change.position
                    break
                }
                lastPos = change.position
                val dist = hypot(change.position.x - startPos.x, change.position.y - startPos.y)
                if (dist > maxTravelPx) maxTravelPx = dist
                if (maxTravelPx >= tapSlop && (holdChargeJob.isActive || isHoldCharged)) {
                    holdChargeJob.cancel()
                    if (isHoldCharged) {
                        isHoldCharged = false
                        scope.launch {
                            holdCharge.animateTo(0f, tween(180))
                            if (!isReducedMotion) {
                                touchScale.animateTo(1.045f, spring(dampingRatio = 0.60f, stiffness = 320f))
                            }
                        }
                    }
                }
                applyPointer(change.position, emitHaptics = dist > 14f)
            }

            holdChargeJob.cancel()
            isPointerDownState.value = false
            val elapsedMs = System.currentTimeMillis() - downTimeMs
            val isQuickTap = !wasConsumedByParent && !isHoldCharged && elapsedMs < 320L && maxTravelPx < tapSlop
            val isEmblemTap = isQuickTap &&
                !startedOnBackFace &&
                startPos.x <= emblemHitWidthPx &&
                startPos.y <= emblemHitHeightPx
            val dx = lastPos.x - startPos.x
            val dy = lastPos.y - startPos.y
            val flipMinPx = (size.width * 0.17f).coerceAtLeast(46f)
            val isHorizontalFlip = !wasConsumedByParent &&
                !isQuickTap &&
                !isHoldCharged &&
                abs(dx) >= flipMinPx &&
                abs(dx) > abs(dy) * 1.25f

            scope.launch {
                if (!isReducedMotion) {
                    launch { touchTiltX.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 270f)) }
                    launch { touchTiltY.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 270f)) }
                    launch { touchDragX.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 290f)) }
                    launch { touchDragY.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 290f)) }
                    launch { touchScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 300f)) }
                    launch { holdCharge.animateTo(0f, tween(220)) }
                }

                when {
                    isHoldCharged && !wasConsumedByParent -> {
                        if (isReducedMotion) {
                            haptics?.playHoldSuperRelease()
                        } else {
                            shockwaveOriginState.value = Offset(
                                (lastPos.x / size.width.coerceAtLeast(1)).coerceIn(0.15f, 0.85f),
                                (lastPos.y / size.height.coerceAtLeast(1)).coerceIn(0.15f, 0.85f),
                            )
                            shockwaveColorState.value = colors.foilHighlight
                            launch {
                                spinTo(
                                    spinRotationY.targetValue + 720f,
                                    spring(dampingRatio = 0.60f, stiffness = 115f),
                                    launchStrength = 1f,
                                ) { playHoldSuperRelease() }
                            }
                            launch {
                                kickScale.snapTo(1.12f)
                                kickScale.animateTo(1f, spring(dampingRatio = 0.44f, stiffness = 240f))
                            }
                            launch {
                                kickRotZ.snapTo(4.0f)
                                kickRotZ.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 240f))
                            }
                            launch {
                                flashSweep.snapTo(0f)
                                flashSweep.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
                                flashSweep.snapTo(0f)
                            }
                            launch {
                                shockwave.snapTo(0f)
                                shockwave.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
                                shockwave.snapTo(0f)
                            }
                        }
                    }

                    isEmblemTap -> {
                        haptics?.playTurinTramBell()
                        if (!isReducedMotion) {
                            launch {
                                bellRecoil.snapTo(0.84f)
                                bellRecoil.animateTo(1.14f, spring(dampingRatio = 0.36f, stiffness = 460f))
                                bellRecoil.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 300f))
                            }
                            launch {
                                bellRipple.snapTo(0f)
                                bellRipple.animateTo(1f, tween(680, easing = FastOutSlowInEasing))
                                bellRipple.snapTo(0f)
                            }
                            launch {
                                kickRotZ.snapTo(-3.2f)
                                kickRotZ.animateTo(2.0f, tween(130, easing = FastOutSlowInEasing))
                                kickRotZ.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 280f))
                            }
                        }
                    }

                    isHorizontalFlip -> {
                        val dir = if (dx >= 0f) 1f else -1f
                        launch {
                            spinTo(
                                spinRotationY.targetValue + dir * 180f,
                                spring(dampingRatio = 0.62f, stiffness = 175f),
                                launchStrength = 0.6f,
                            ) { playMagneticFlip() }
                        }
                        if (!isReducedMotion) {
                            shockwaveOriginState.value = Offset(0.5f, 0.45f)
                            shockwaveColorState.value = colors.accent
                            launch {
                                kickScale.snapTo(1.07f)
                                kickScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 260f))
                            }
                            launch {
                                flashSweep.snapTo(0f)
                                flashSweep.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                                flashSweep.snapTo(0f)
                            }
                            launch {
                                shockwave.snapTo(0f)
                                shockwave.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                                shockwave.snapTo(0f)
                            }
                        }
                    }

                    isQuickTap -> {
                        if (isReducedMotion) {
                            haptics?.playFlywheelSpin()
                        } else {
                            shockwaveOriginState.value = Offset(
                                (startPos.x / size.width.coerceAtLeast(1)).coerceIn(0.15f, 0.85f),
                                (startPos.y / size.height.coerceAtLeast(1)).coerceIn(0.15f, 0.85f),
                            )
                            shockwaveColorState.value = colors.accent
                            launch {
                                spinTo(
                                    spinRotationY.targetValue + 360f,
                                    spring(dampingRatio = 0.56f, stiffness = 168f),
                                    launchStrength = 0.8f,
                                ) { playFlywheelSpin() }
                            }
                            launch {
                                kickScale.snapTo(1.08f)
                                kickScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = 270f))
                            }
                            launch {
                                flashSweep.snapTo(0f)
                                flashSweep.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                                flashSweep.snapTo(0f)
                            }
                            launch {
                                shockwave.snapTo(0f)
                                shockwave.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                                shockwave.snapTo(0f)
                            }
                        }
                    }
                }
            }
        }
    }

    val bgBrush = remember(colors.bgTop, colors.bgBottom) {
        Brush.linearGradient(
            colors = listOf(colors.bgTop, colors.bgBottom),
            start = Offset(0f, 0f),
            end = Offset(860f, 620f),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(236.dp)
            .then(gestureModifier)
            .graphicsLayer {
                if (!isReducedMotion) {
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val idleFloatY = sin(phase) * 6.5f
                    val tilt = deviceTiltState.value
                    rotationX = computeRotX()
                    rotationY = computeRotY()
                    rotationZ = kickRotZ.value
                    val s = touchScale.value * kickScale.value
                    scaleX = s
                    scaleY = s
                    translationX = touchDragX.value + (if (!pointerDown) tilt.x * 6f else 0f)
                    translationY = idleFloatY + touchDragY.value + (if (!pointerDown) tilt.y * 4.5f else 0f)
                    cameraDistance = 15f * density.density
                } else {
                    rotationY = spinRotationY.value
                }
            }
            .shadow(
                elevation = 28.dp,
                shape = ticketShape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = colors.accent.copy(alpha = 0.28f),
            )
            .clip(ticketShape)
            .background(brush = bgBrush)
            .drawWithCache {
                val w = size.width
                val h = size.height
                // Crisp, tight specular foil reflection (zero muddy full-card color wash!)
                val specularBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.38f to Color.Transparent,
                        0.48f to colors.foilHighlight.copy(alpha = 0.24f),
                        0.515f to Color.White.copy(alpha = 0.34f),
                        0.56f to colors.accent.copy(alpha = 0.14f),
                        0.66f to Color.Transparent,
                        1.0f to Color.Transparent,
                    ),
                    start = Offset(-w * 0.55f, -h * 0.65f),
                    end = Offset(w * 0.55f, h * 0.65f),
                )
                val cornerAccentGlow = Brush.radialGradient(
                    colors = listOf(colors.accent.copy(alpha = 0.16f), Color.Transparent),
                    center = Offset(w * 0.12f, h * 0.16f),
                    radius = (w * 0.44f).coerceAtLeast(1f),
                )
                val touchGlareBrush = Brush.radialGradient(
                    colors = listOf(colors.foilHighlight.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset.Zero,
                    radius = (w * 0.32f).coerceAtLeast(1f),
                )
                val perfInsetPx = notchRadius.toPx() + 10.dp.toPx()
                val perfStrokePx = 1.15.dp.toPx()
                val emblemCenter = Offset(41.dp.toPx(), 39.dp.toPx())
                val grainStepPx = 5.dp.toPx()
                val grainStrokePx = 0.55.dp.toPx()
                onDrawBehind {
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val ambientWave = if (isReducedMotion) 0.45f else (sin(phase) + 1f) * 0.5f
                    val tilt = deviceTiltState.value
                    val sx = if (pointerDown) {
                        sheenBiasXState.floatValue
                    } else {
                        (0.5f + tilt.x * 0.44f + (ambientWave - 0.5f) * 0.38f).coerceIn(0.06f, 0.94f)
                    }
                    val sy = if (pointerDown) {
                        sheenBiasYState.floatValue
                    } else {
                        (0.45f + tilt.y * 0.36f + cos(phase) * 0.12f).coerceIn(0.08f, 0.92f)
                    }

                    // 1. Subtle localized corner illumination around the tram emblem
                    drawRect(brush = cornerAccentGlow)

                    // 2. Ultra-fine horizontal brushed-metal micro-grain
                    val grainColor = Color.White.copy(alpha = colors.grainAlpha)
                    var yLine = grainStepPx
                    while (yLine < h) {
                        drawLine(
                            color = grainColor,
                            start = Offset(0f, yLine),
                            end = Offset(w, yLine),
                            strokeWidth = grainStrokePx,
                        )
                        yLine += grainStepPx
                    }

                    // 3. Sharp diagonal metallic light catch tracking tilt/touch
                    val sheenX = w * sx
                    val sheenY = h * sy
                    val charge = holdCharge.value
                    translate(left = sheenX, top = sheenY) {
                        drawRect(
                            brush = specularBrush,
                            topLeft = Offset(-sheenX, -sheenY),
                            size = size,
                            alpha = (if (pointerDown) 0.92f else 0.56f) + charge * 0.25f,
                        )
                    }
                    if (pointerDown) {
                        translate(left = sheenX, top = sheenY) {
                            drawCircle(
                                brush = touchGlareBrush,
                                radius = w * (0.28f + charge * 0.18f),
                                center = Offset.Zero,
                                alpha = 0.65f + charge * 0.35f,
                            )
                        }
                    }

                    // 4. Charged press-and-hold concentric ring
                    if (charge > 0.02f) {
                        drawCircle(
                            color = colors.accent.copy(alpha = charge * 0.55f),
                            radius = w * (0.12f + (1f - charge) * 0.22f),
                            center = Offset(sheenX, sheenY),
                            style = Stroke(width = (1.4f + charge * 1.8f).dp.toPx()),
                        )
                    }

                    // 5. Shimmer sweep on open / spin / flip
                    val sweep = flashSweep.value
                    if (sweep in 0.01f..0.99f) {
                        val cx = -w * 0.35f + sweep * (w * 1.7f)
                        val a = sin(sweep * PI).toFloat() * 0.38f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = a),
                                    colors.accent.copy(alpha = a * 0.45f),
                                    Color.Transparent,
                                ),
                                start = Offset(cx - w * 0.18f, 0f),
                                end = Offset(cx + w * 0.18f, h),
                            ),
                        )
                    }

                    // 6. Radial ripple shockwave
                    val sw = shockwave.value
                    if (sw in 0.01f..0.99f) {
                        val origin = shockwaveOriginState.value
                        drawCircle(
                            color = shockwaveColorState.value.copy(alpha = (1f - sw) * 0.50f),
                            radius = w * (0.06f + sw * 0.92f),
                            center = Offset(w * origin.x, h * origin.y),
                            style = Stroke(width = (1f - sw * 0.6f) * 2.6.dp.toPx()),
                        )
                    }

                    // 7. Twin brass sound waves expanding from the top-left tram emblem ("din-din")
                    val br = bellRipple.value
                    if (br in 0.01f..0.99f) {
                        drawCircle(
                            color = colors.accent.copy(alpha = (1f - br) * 0.72f),
                            radius = 19.dp.toPx() + br * 92.dp.toPx(),
                            center = emblemCenter,
                            style = Stroke(width = (2.2.dp.toPx() * (1f - br * 0.6f)).coerceAtLeast(1f)),
                        )
                        val br2 = ((br - 0.22f) / 0.78f).coerceIn(0f, 1f)
                        if (br2 > 0.01f) {
                            drawCircle(
                                color = colors.foilHighlight.copy(alpha = (1f - br2) * 0.56f),
                                radius = 17.dp.toPx() + br2 * 78.dp.toPx(),
                                center = emblemCenter,
                                style = Stroke(width = (1.6.dp.toPx() * (1f - br2 * 0.6f)).coerceAtLeast(1f)),
                            )
                        }
                    }

                    // 8. Perforation tear line aligned to semicircular cutouts + crisp pulse on zip
                    val perfY = h * perforationFraction
                    val perfPulse = perforationFlash.value
                    if (perfPulse > 0.02f) {
                        drawLine(
                            color = colors.foilHighlight.copy(alpha = perfPulse * 0.55f),
                            start = Offset(perfInsetPx, perfY),
                            end = Offset(w - perfInsetPx, perfY),
                            strokeWidth = perfStrokePx * 3.6f,
                            cap = StrokeCap.Round,
                        )
                    }
                    drawLine(
                        color = lerp(colors.divider.copy(alpha = 0.22f), colors.foilHighlight, perfPulse),
                        start = Offset(perfInsetPx, perfY),
                        end = Offset(w - perfInsetPx, perfY),
                        strokeWidth = perfStrokePx + perfPulse * 1.0.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = reusableDashEffect,
                    )
                }
            }
            .drawWithCache {
                val outlinePath = buildTurinTicketPath(
                    size = size,
                    cornerRadiusPx = cornerRadius.toPx(),
                    notchRadiusPx = notchRadius.toPx(),
                    perforationFraction = perforationFraction,
                )
                val rimBrush = Brush.linearGradient(
                    colors = listOf(
                        colors.rimLight,
                        colors.rimAccent,
                        colors.divider,
                        colors.rimLight.copy(alpha = 0.34f),
                    ),
                    start = Offset(-size.width * 0.15f, 0f),
                    end = Offset(size.width * 1.15f, size.height),
                )
                val idleStroke = Stroke(width = 1.2.dp.toPx())
                val activeStroke = Stroke(width = 1.8.dp.toPx())
                onDrawWithContent {
                    drawContent()
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val wave = if (isReducedMotion) 0.5f else (sin(phase) + 1f) * 0.5f
                    drawPath(
                        path = outlinePath,
                        brush = rimBrush,
                        alpha = if (pointerDown) 1f else 0.72f + 0.28f * wave,
                        style = if (pointerDown) activeStroke else idleStroke,
                    )
                }
            }
            .testTag("secret_commuter_pass_card"),
    ) {
        if (!isBackFace) {
            SecretPassFrontFace(
                colors = colors,
                topLines = topLines,
                memberSinceLabel = memberSinceLabel,
                perforationFraction = perforationFraction,
                bellRecoilProvider = { bellRecoil.value },
                isReducedMotion = isReducedMotion,
                parallaxXProvider = { computeTicketParallaxX(computeRotY(), isBackFace = false) },
                parallaxYProvider = { -normalizeSignedAngle180(computeRotX()).coerceIn(-20f, 20f) * 0.18f },
            )
        } else {
            SecretPassBackFace(
                colors = colors,
                topLines = topLines,
                        topStopName = topStopName,
                daysUsed = daysUsed,
                historicTramLabels = historicTramLabels,
                perforationFraction = perforationFraction,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = 180f
                        if (!isReducedMotion) {
                            translationX = computeTicketParallaxX(computeRotY(), isBackFace = true)
                            translationY = -normalizeSignedAngle180(computeRotX()).coerceIn(-20f, 20f) * 0.18f
                        }
                    },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SecretPassFrontFace(
    colors: SecretPassPalette,
    topLines: List<String>,
    memberSinceLabel: String,
    perforationFraction: Float,
    bellRecoilProvider: () -> Float,
    isReducedMotion: Boolean,
    parallaxXProvider: () -> Float,
    parallaxYProvider: () -> Float,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!isReducedMotion) {
                    translationX = parallaxXProvider()
                    translationY = parallaxYProvider()
                }
            },
    ) {
        // Upper body — generous breathing room above the dashed perforation line
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(perforationFraction)
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Header: Turin Tram emblem + clean TOBUS TORINO wordmark + version
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .graphicsLayer {
                                val s = bellRecoilProvider()
                                scaleX = s
                                scaleY = s
                            }
                            .background(colors.badgeBg, RoundedCornerShape(13.dp))
                            .border(1.dp, colors.badgeBorder, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.Tram,
                            contentDescription = tr("Campanella tram", "Tram bell"),
                            tint = colors.accent,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = "TOBUS",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.6.sp,
                                fontSize = 17.sp,
                            ),
                            color = colors.textPrimary,
                        )
                        Text(
                            text = "TORINO",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.0.sp,
                                fontSize = 9.5.sp,
                            ),
                            color = colors.accent.copy(alpha = 0.88f),
                        )
                    }
                }

                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                    ),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }

            // Balanced lower-mid row: Top lines on the left + member-since stamp on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr("TOP LINEE", "TOP LINES"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        ),
                        color = colors.textMuted,
                    )
                    if (topLines.isEmpty()) {
                        Text(
                            text = tr("Rete urbana", "Urban network"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            maxLines = 1,
                        ) {
                            topLines.take(3).forEachIndexed { idx, code ->
                                val isLead = idx == 0
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .background(
                                            color = if (isLead) colors.badgeBg else colors.chipNeutralBg,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isLead) colors.badgeBorder else colors.chipNeutralBorder,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                ) {
                                    if (isLead) {
                                        Icon(
                                            imageVector = ToBusIcons.vehicleForLine(code),
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isLead) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        ),
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("DAL", "SINCE"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        ),
                        color = colors.textMuted,
                    )
                    Text(
                        text = memberSinceLabel.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.5.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }

        // Lower stub — centered cleanly below the perforation line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f - perforationFraction)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecretCardBarcodeStrip(
                color = colors.textPrimary.copy(alpha = 0.34f),
                modifier = Modifier
                    .width(116.dp)
                    .height(16.dp),
            )
            Text(
                text = "45.07°N · 7.69°E",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    letterSpacing = 0.7.sp,
                ),
                color = colors.textMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SecretPassBackFace(
    colors: SecretPassPalette,
    topLines: List<String>,
    topStopName: String?,
    daysUsed: Int,
    historicTramLabels: List<String>,
    perforationFraction: Float,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // Upper body: sleek dark magnetic strip + engraved 3-column commuter stats
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(perforationFraction)
                .padding(top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Subtle dark magnetic band framed by razor-thin specular lines
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(colors.magStripeEdge),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(colors.magStripeBg),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.75.dp)
                        .background(colors.magStripeEdge),
                )
            }

            // Engraved 3-stat strip directly on the back of the card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 1. Top 3 lines
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (topStopName != null) tr("LA TUA FERMATA", "YOUR STOP") else tr("TOP 3 LINEE", "TOP 3 LINES"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        ),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                    // The lines are already on the front: they come back here only until a stop has been opened
                    if (topStopName != null) {
                        Text(
                            text = topStopName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 18.sp),
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (topLines.isEmpty()) {
                        Text(
                            text = "—",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.textPrimary,
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            topLines.take(3).forEachIndexed { idx, code ->
                                val isLead = idx == 0
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (isLead) colors.badgeBg else colors.chipNeutralBg,
                                            shape = RoundedCornerShape(7.dp),
                                        )
                                        .border(
                                            width = 0.9.dp,
                                            color = if (isLead) colors.badgeBorder else colors.chipNeutralBorder,
                                            shape = RoundedCornerShape(7.dp),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isLead) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                        ),
                                        color = if (isLead) colors.accent else colors.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .fillMaxHeight(0.78f)
                        .background(colors.divider),
                )

                // 2. Days used
                val safeDays = daysUsed.coerceAtLeast(1)
                Column(
                    modifier = Modifier
                        .weight(0.72f)
                        .padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("GIORNI", "DAYS"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                        ),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = "$safeDays",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 21.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.textPrimary,
                            maxLines = 1,
                        )
                        Text(
                            text = if (safeDays == 1) tr("g", "d") else tr("gg", "d"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                            ),
                            color = colors.textSecondary,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(0.8.dp)
                        .fillMaxHeight(0.78f)
                        .background(colors.divider),
                )

                // 3. Historic trams spotted
                Column(
                    modifier = Modifier
                        .weight(1.18f)
                        .padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = tr("TRAM STORICI", "HISTORIC TRAMS"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = colors.textMuted,
                        // Wraps onto two lines at large font scale (e.g. "HISTORIC\nTRAMS" in English at 1.5x)
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${historicTramLabels.size}",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 21.sp,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (historicTramLabels.isNotEmpty()) colors.accent else colors.textPrimary,
                            maxLines = 1,
                        )
                        val firstFleet = historicTramLabels.firstOrNull()
                        if (firstFleet != null) {
                            Text(
                                text = "#$firstFleet",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                ),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 3.dp),
                            )
                        }
                    }
                }
            }
        }

        // Lower stub: barcode + quiet understated colophon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f - perforationFraction)
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecretCardBarcodeStrip(
                color = colors.textPrimary.copy(alpha = 0.32f),
                modifier = Modifier
                    .width(108.dp)
                    .height(15.dp),
            )
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "TOBUS · TORINO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 1.0.sp,
                    ),
                    color = colors.textSecondary,
                    maxLines = 1,
                )
                Text(
                    text = tr("Non è un titolo di viaggio", "Not a travel ticket"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SecretCardBarcodeStrip(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val pattern = remember {
        floatArrayOf(2.2f, 1f, 3.1f, 1.2f, 1.2f, 2.6f, 1f, 1.8f, 3.2f, 1.1f, 2.0f, 1.1f, 2.9f, 1.3f, 1.5f, 2.4f, 1.1f, 2.8f, 1.2f, 1.9f)
    }
    Canvas(modifier = modifier) {
        val totalUnits = pattern.sum() + (pattern.size - 1) * 1.15f
        val unitWidth = size.width / totalUnits
        var x = 0f
        for (i in pattern.indices) {
            val barW = pattern[i] * unitWidth
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(barW.coerceAtLeast(1.2f), size.height),
                cornerRadius = CornerRadius(1.2f, 1.2f),
            )
            x += barW + 1.15f * unitWidth
        }
    }
}
