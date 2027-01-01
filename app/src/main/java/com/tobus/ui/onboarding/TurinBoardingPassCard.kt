package com.tobus.ui.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Expressive, living 3D Turin GTT digital boarding pass that stays alive throughout onboarding:
 * - Floats subtly with real-time device gyro/accelerometer parallax + iridescent holographic foil
 * - Exaggerated 3D touch-drag tilt (±19°), depth parallax, tactile foil-scrub ticks, & tap-to-spin 360°!
 * - Dramatic 3D swivel-kick + holographic sweep when switching Liquid Glass <-> Material Expressive
 * - Expanding color shockwave + roll kick when changing route palette
 * - Mechanical thermal-printer recoil + glowing laser scanline every time a favorite line is printed
 * - High-impact mechanical ink validation stamp slam + emerald shockwave on Step 4 finale
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TurinBoardingPassCard(
    visualStyle: AppVisualStyle,
    routePalette: RouteColorPalette,
    favoriteLines: List<String>,
    nowMillis: Long,
    stepIndex: Int = 0,
    isCompact: Boolean = false,
    showInsertCue: Boolean = false,
    isValidated: Boolean = false,
    isStampRuined: Boolean = false,
    enableTouchTilt: Boolean = true,
    freeFlipAndSpin: Boolean = false,
    insertProgressProvider: () -> Float = { 0f },
    pulseAccent: Color? = null,
    pulseSeq: Int = 0,
    haptics: OnboardingHaptics? = null,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val primaryAccent by animateColorAsState(
        targetValue = ToBusThemeTokens.primaryAccent,
        animationSpec = if (isReducedMotion) snap() else tween(260),
        label = "ticket_primary_accent",
    )
    val secondaryAccent by animateColorAsState(
        targetValue = ToBusThemeTokens.secondaryAccent,
        animationSpec = if (isReducedMotion) snap() else tween(260),
        label = "ticket_secondary_accent",
    )
    val liveEmerald = ToBusThemeTokens.liveEmerald

    val ticketBgTop by animateColorAsState(
        targetValue = when {
            !isExpressive -> Color(0xFF161F33)
            isDarkSurface -> colorScheme.surfaceContainerHigh
            else -> colorScheme.surfaceContainerLowest
        },
        animationSpec = if (isReducedMotion) snap() else tween(300),
        label = "ticket_bg_top",
    )
    val ticketBgBottom by animateColorAsState(
        targetValue = when {
            !isExpressive -> Color(0xFF0A0E18)
            isDarkSurface -> colorScheme.surfaceContainerLow
            else -> colorScheme.surfaceContainerLow
        },
        animationSpec = if (isReducedMotion) snap() else tween(300),
        label = "ticket_bg_bottom",
    )
    val ticketTextPrimary by animateColorAsState(
        targetValue = if (isExpressive) colorScheme.onSurface else Color(0xFFF6F8FC),
        animationSpec = if (isReducedMotion) snap() else tween(240),
        label = "ticket_text_primary",
    )
    val ticketTextSecondary by animateColorAsState(
        targetValue = if (isExpressive) colorScheme.onSurfaceVariant else Color(0xFFA7B3C8),
        animationSpec = if (isReducedMotion) snap() else tween(240),
        label = "ticket_text_secondary",
    )

    // Real-time hardware tilt parallax (active on Steps 0..1 & 4 when motion is enabled)
    val deviceTiltState = rememberDeviceTiltOffset(enabled = enableTouchTilt && !isReducedMotion)

    // Interactive 3D touch-tilt, drag float, spin-360° & expressive choreography Animatables
    val touchTiltX = remember { Animatable(0f) }
    val touchTiltY = remember { Animatable(0f) }
    val touchDragX = remember { Animatable(0f) }
    val touchDragY = remember { Animatable(0f) }
    val touchScale = remember { Animatable(1f) }
    val spinRotationY = remember { Animatable(0f) }

    LaunchedEffect(enableTouchTilt) {
        if (!enableTouchTilt) {
            touchTiltX.snapTo(0f)
            touchTiltY.snapTo(0f)
            touchDragX.snapTo(0f)
            touchDragY.snapTo(0f)
            touchScale.snapTo(1f)
        }
    }

    // Reactive impulse choreography (dispense entrance, theme whip, step bank, print recoil, stamp impact)
    val entranceProgress = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val kickRotX = remember { Animatable(0f) }
    val kickRotY = remember { Animatable(0f) }
    val kickRotZ = remember { Animatable(0f) }
    val kickTranslateY = remember { Animatable(0f) }
    val kickScale = remember { Animatable(1f) }

    // Surface visual bursts: laser printhead scanline, holographic sweep flash, radial shockwave
    val printScanProgress = remember { Animatable(0f) }
    val flashSweepProgress = remember { Animatable(0f) }
    val shockwaveProgress = remember { Animatable(0f) }
    var shockwaveColor by remember { mutableStateOf(primaryAccent) }

    val isPointerDownState = remember { mutableStateOf(false) }
    val sheenBiasXState = remember { mutableFloatStateOf(0.32f) }
    val sheenBiasYState = remember { mutableFloatStateOf(0.24f) }

    // 1. Theatrical entrance dispense when boarding pass first appears
    LaunchedEffect(Unit) {
        if (!isReducedMotion && enableTouchTilt) {
            haptics?.playTicketDispense()
            launch {
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.54f, stiffness = 260f),
                )
            }
            launch {
                flashSweepProgress.snapTo(0f)
                flashSweepProgress.animateTo(1f, tween(680, easing = FastOutSlowInEasing))
                flashSweepProgress.snapTo(0f)
            }
        } else {
            entranceProgress.snapTo(1f)
        }
    }

    // 2. Exaggerated step transition bank & lift choreography
    var prevStep by remember { mutableIntStateOf(stepIndex) }
    LaunchedEffect(stepIndex) {
        if (stepIndex != prevStep) {
            val forward = stepIndex > prevStep
            prevStep = stepIndex
            if (!isReducedMotion) {
                val dir = if (forward) 1f else -1f
                launch {
                    kickRotY.snapTo(dir * 20f)
                    kickRotY.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 260f))
                }
                launch {
                    kickRotZ.snapTo(-dir * 3.2f)
                    kickRotZ.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 280f))
                }
                launch {
                    kickTranslateY.snapTo(-14f)
                    kickTranslateY.animateTo(0f, spring(dampingRatio = 0.52f, stiffness = 300f))
                }
                launch {
                    kickScale.snapTo(1.055f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = 320f))
                }
                launch {
                    flashSweepProgress.snapTo(0f)
                    flashSweepProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                    flashSweepProgress.snapTo(0f)
                }
            }
        }
    }

    // 3. Dramatic 3D swivel-whip + holographic flash when morphing Liquid Glass <-> Material Expressive
    var prevVisualStyle by remember { mutableStateOf(visualStyle) }
    LaunchedEffect(visualStyle) {
        if (visualStyle != prevVisualStyle) {
            val dir = if (visualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE) 1f else -1f
            prevVisualStyle = visualStyle
            if (!isReducedMotion) {
                shockwaveColor = primaryAccent
                launch {
                    kickRotY.snapTo(dir * 30f)
                    kickRotY.animateTo(0f, spring(dampingRatio = 0.40f, stiffness = 230f))
                }
                launch {
                    kickRotX.snapTo(-10f)
                    kickRotX.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 260f))
                }
                launch {
                    kickScale.snapTo(1.08f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = 280f))
                }
                launch {
                    flashSweepProgress.snapTo(0f)
                    flashSweepProgress.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
                    flashSweepProgress.snapTo(0f)
                }
                launch {
                    shockwaveProgress.snapTo(0f)
                    shockwaveProgress.animateTo(1f, tween(540, easing = FastOutSlowInEasing))
                    shockwaveProgress.snapTo(0f)
                }
            }
        }
    }

    // 4. Route palette change -> snappy roll kick + expanding color shockwave
    var prevPalette by remember { mutableStateOf(routePalette) }
    LaunchedEffect(routePalette) {
        if (routePalette != prevPalette) {
            prevPalette = routePalette
            if (!isReducedMotion) {
                shockwaveColor = Color(routePalette.primaryArgb)
                launch {
                    kickRotZ.snapTo(4.2f)
                    kickRotZ.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 320f))
                }
                launch {
                    kickRotY.snapTo(-15f)
                    kickRotY.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 280f))
                }
                launch {
                    kickScale.snapTo(1.055f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 320f))
                }
                launch {
                    shockwaveProgress.snapTo(0f)
                    shockwaveProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                    shockwaveProgress.snapTo(0f)
                }
            }
        }
    }

    // 5. Mechanical thermal-printer punch recoil + laser scanline whenever a favorite line is added/removed
    var prevFavoriteSignature by remember { mutableStateOf(favoriteLines) }
    LaunchedEffect(favoriteLines) {
        if (favoriteLines != prevFavoriteSignature) {
            val added = favoriteLines.size >= prevFavoriteSignature.size
            prevFavoriteSignature = favoriteLines
            if (!isReducedMotion) {
                launch {
                    kickTranslateY.snapTo(if (added) 22f else -12f)
                    kickTranslateY.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 380f))
                }
                launch {
                    kickRotX.snapTo(if (added) -12f else 7f)
                    kickRotX.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 360f))
                }
                launch {
                    kickScale.snapTo(if (added) 1.045f else 0.97f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 360f))
                }
                if (added) {
                    launch {
                        printScanProgress.snapTo(0f)
                        printScanProgress.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
                        printScanProgress.snapTo(0f)
                    }
                }
            }
        }
    }

    // 6. External pulse reaction (e.g. tapping a Step 0 feature card makes the pass playfully nod & glow!)
    var lastHandledPulseSeq by remember { mutableIntStateOf(pulseSeq) }
    LaunchedEffect(pulseSeq) {
        if (pulseSeq != lastHandledPulseSeq) {
            lastHandledPulseSeq = pulseSeq
            if (!isReducedMotion) {
                shockwaveColor = pulseAccent ?: primaryAccent
                val dir = if (pulseSeq % 2 == 0) 1f else -1f
                launch {
                    kickRotX.snapTo(11f)
                    kickRotX.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 320f))
                }
                launch {
                    kickRotY.snapTo(dir * 13f)
                    kickRotY.animateTo(0f, spring(dampingRatio = 0.46f, stiffness = 300f))
                }
                launch {
                    kickScale.snapTo(1.05f)
                    kickScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = 320f))
                }
                launch {
                    shockwaveProgress.snapTo(0f)
                    shockwaveProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                    shockwaveProgress.snapTo(0f)
                }
            }
        }
    }

    // 7. Animated validation stamp slam + ticket impact jolt + emerald shockwave
    val stampProgress = remember { Animatable(if (isValidated) 1f else 0f) }
    LaunchedEffect(isValidated, isReducedMotion) {
        if (isValidated) {
            if (isReducedMotion) {
                stampProgress.snapTo(1f)
            } else {
                shockwaveColor = if (isStampRuined) ValidatorBreakdownPalette.RuinedInkDark else liveEmerald
                stampProgress.snapTo(0f)
                launch {
                    stampProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = if (isStampRuined) 0.30f else 0.40f,
                            stiffness = if (isStampRuined) 360f else 420f,
                        ),
                    )
                }
                launch {
                    kickRotZ.snapTo(if (isStampRuined) -9.5f else -4.8f)
                    kickRotZ.animateTo(
                        targetValue = if (isStampRuined) -2.4f else 0f,
                        animationSpec = spring(dampingRatio = if (isStampRuined) 0.30f else 0.38f, stiffness = 360f),
                    )
                }
                launch {
                    kickScale.snapTo(if (isStampRuined) 0.89f else 0.93f)
                    kickScale.animateTo(1.045f, tween(90, easing = FastOutSlowInEasing))
                    kickScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = 340f))
                }
                launch {
                    shockwaveProgress.snapTo(0f)
                    shockwaveProgress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                    shockwaveProgress.snapTo(0f)
                }
                launch {
                    flashSweepProgress.snapTo(0f)
                    flashSweepProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                    flashSweepProgress.snapTo(0f)
                }
            }
        } else {
            stampProgress.snapTo(0f)
        }
    }

    // Living levitation & iridescent ambient phase — strictly gated so idle Steps 2/3/5 do zero work
    val ambientPhaseState: State<Float> = if (!isReducedMotion && enableTouchTilt) {
        val infinite = rememberInfiniteTransition(label = "ticket_ambient")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6_400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ticket_levitation_phase",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val insertPulseState: State<Float> = if (!isReducedMotion && showInsertCue && !isValidated) {
        val infinite = rememberInfiniteTransition(label = "ticket_insert_cue")
        infinite.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "ticket_insert_pulse",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    val cornerRadius = if (isExpressive) 26.dp else 22.dp
    // Taller with large text: the lines would end up on the vehicles
    val cardHeight = (if (isCompact) 182.dp else 220.dp) + 52.dp * (LocalDensity.current.fontScale - 1f).coerceIn(0f, 1f)
    // The shape of a ticket: a notch on each side and a dashed line above the road. They were taken away on 27/12/2026, when
    // someone asked whether the app sells tickets, and without them the card was only a rectangle (31/12). What misled were the
    // barcode, the "VALID" stamp and the words, which stay out: see IntroductionWordingTest.
    val notchRadius = 10.dp
    val perforationFraction = 1f - cardRoadHeight(isCompact) / cardHeight
    val ticketShape = remember(cornerRadius, notchRadius, perforationFraction) {
        TurinTicketShape(
            cornerRadius = cornerRadius,
            notchRadius = notchRadius,
            perforationFraction = perforationFraction,
        )
    }

    val formattedTime = remember(nowMillis / 30_000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Europe/Rome")
        }.format(Date(nowMillis))
    }
    val formattedDate = remember(nowMillis / 600_000L) {
        SimpleDateFormat("dd MMM", Locale.getDefault()).apply {
            timeZone = TimeZone.getTimeZone("Europe/Rome")
        }.format(Date(nowMillis)).uppercase(Locale.getDefault())
    }

    val tiltModifier = if (enableTouchTilt && !isReducedMotion) {
        Modifier.pointerInput(haptics, freeFlipAndSpin) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downTimeMs = System.currentTimeMillis()
                val startPos = down.position
                var lastPos = down.position
                var maxTravelPx = 0f
                var lastScrubBucketX = Int.MIN_VALUE
                var lastScrubBucketY = Int.MIN_VALUE
                var wasConsumedByParent = false

                isPointerDownState.value = true
                haptics?.playTicketPickup()
                val pickupScale = if (freeFlipAndSpin) 1.06f else 1.045f
                val maxTiltY = if (freeFlipAndSpin) 23f else 19.5f
                val maxTiltX = if (freeFlipAndSpin) 17.5f else 15.5f
                val scrubScaleX = if (freeFlipAndSpin) 3.4f else 2.6f
                val scrubScaleY = if (freeFlipAndSpin) 2.8f else 2.2f
                scope.launch {
                    touchScale.animateTo(pickupScale, spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMedium))
                }

                fun applyPointer(pos: Offset, emitScrub: Boolean) {
                    val nx = ((pos.x / size.width.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                    val ny = ((pos.y / size.height.coerceAtLeast(1)) - 0.5f).coerceIn(-0.5f, 0.5f) * 2f
                    sheenBiasXState.floatValue = (0.5f + nx * 0.44f).coerceIn(0.06f, 0.94f)
                    sheenBiasYState.floatValue = (0.5f + ny * 0.44f).coerceIn(0.06f, 0.94f)
                    val bx = (nx * scrubScaleX).toInt()
                    val by = (ny * scrubScaleY).toInt()
                    if (emitScrub && (bx != lastScrubBucketX || by != lastScrubBucketY)) {
                        lastScrubBucketX = bx
                        lastScrubBucketY = by
                        val radialIntensity = hypot(nx, ny).coerceIn(0.32f, 1f)
                        haptics?.playTicketFoilScrub(radialIntensity)
                    } else if (!emitScrub) {
                        lastScrubBucketX = bx
                        lastScrubBucketY = by
                    }
                    scope.launch {
                        touchTiltY.snapTo(nx * maxTiltY)
                        touchTiltX.snapTo(-ny * maxTiltX)
                        touchDragX.snapTo(nx * 14f)
                        touchDragY.snapTo(ny * 11f)
                    }
                }

                applyPointer(down.position, emitScrub = false)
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
                    applyPointer(change.position, emitScrub = dist > 14f)
                }

                isPointerDownState.value = false
                val elapsedMs = System.currentTimeMillis() - downTimeMs
                val tapSlop = (viewConfiguration.touchSlop * 1.4f).coerceAtLeast(36f)
                val isQuickTap = !wasConsumedByParent && elapsedMs < 360L && maxTravelPx < tapSlop
                val dx = lastPos.x - startPos.x
                val dy = lastPos.y - startPos.y
                val flipMinPx = (size.width * 0.19f).coerceAtLeast(52f)
                val isHorizontalFlip = freeFlipAndSpin &&
                    !wasConsumedByParent &&
                    !isQuickTap &&
                    abs(dx) >= flipMinPx &&
                    abs(dx) > abs(dy) * 1.35f

                scope.launch {
                    launch { touchTiltX.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 280f)) }
                    launch { touchTiltY.animateTo(0f, spring(dampingRatio = 0.44f, stiffness = 280f)) }
                    launch { touchDragX.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 300f)) }
                    launch { touchDragY.animateTo(0f, spring(dampingRatio = 0.48f, stiffness = 300f)) }
                    launch { touchScale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 320f)) }
                    if (isHorizontalFlip) {
                        val dir = if (dx >= 0f) 1f else -1f
                        haptics?.playTicketSpinPop()
                        shockwaveColor = primaryAccent
                        launch {
                            val currentHalfTurn = kotlin.math.round(spinRotationY.value / 180f)
                            val targetAngle = (currentHalfTurn + dir) * 180f
                            spinRotationY.animateTo(
                                targetValue = targetAngle,
                                animationSpec = spring(dampingRatio = 0.60f, stiffness = 170f),
                            )
                        }
                        launch {
                            kickScale.snapTo(1.09f)
                            kickScale.animateTo(1f, spring(dampingRatio = 0.46f, stiffness = 260f))
                        }
                        launch {
                            flashSweepProgress.snapTo(0f)
                            flashSweepProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                            flashSweepProgress.snapTo(0f)
                        }
                        launch {
                            shockwaveProgress.snapTo(0f)
                            shockwaveProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                            shockwaveProgress.snapTo(0f)
                        }
                    } else if (isQuickTap) {
                        // Playful 360° barrel-spin + pop + prismatic flash!
                        haptics?.playTicketSpinPop()
                        shockwaveColor = primaryAccent
                        launch {
                            val targetSpin = if (freeFlipAndSpin) {
                                spinRotationY.value + 360f
                            } else {
                                ((spinRotationY.value / 360f).toInt() + 1) * 360f
                            }
                            spinRotationY.animateTo(
                                targetValue = targetSpin,
                                animationSpec = spring(dampingRatio = 0.54f, stiffness = 170f),
                            )
                        }
                        launch {
                            kickScale.snapTo(if (freeFlipAndSpin) 1.11f else 1.08f)
                            kickScale.animateTo(1f, spring(dampingRatio = 0.44f, stiffness = 280f))
                        }
                        launch {
                            flashSweepProgress.snapTo(0f)
                            flashSweepProgress.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
                            flashSweepProgress.snapTo(0f)
                        }
                        launch {
                            shockwaveProgress.snapTo(0f)
                            shockwaveProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                            shockwaveProgress.snapTo(0f)
                        }
                    }
                }
            }
        }
    } else {
        Modifier
    }

    val routeDir0Color = Color(routePalette.primaryArgb)
    val routeDir1Color = Color(routePalette.secondaryArgb)
    val ticketBgBrush = remember(ticketBgTop, ticketBgBottom) {
        Brush.linearGradient(
            colors = listOf(ticketBgTop, ticketBgBottom),
            start = Offset(0f, 0f),
            end = Offset(900f, 700f),
        )
    }

    fun computeRotX(): Float {
        if (isReducedMotion) return 0f
        val e = entranceProgress.value
        val insertProg = insertProgressProvider()
        val pointerDown = isPointerDownState.value
        val phase = ambientPhaseState.value
        val idleTiltX = if (!enableTouchTilt) 0f else cos(phase * 0.85f) * 2.2f
        val tilt = deviceTiltState.value
        return (1f - e) * 26f +
            touchTiltX.value +
            kickRotX.value +
            (if (!pointerDown) idleTiltX + tilt.y * 8.5f else 0f) +
            insertProg * 15f
    }

    fun computeRotY(): Float {
        if (isReducedMotion) return 0f
        val pointerDown = isPointerDownState.value
        val phase = ambientPhaseState.value
        val idleTiltY = if (!enableTouchTilt) 0f else sin(phase) * 3.4f
        val tilt = deviceTiltState.value
        return touchTiltY.value +
            kickRotY.value +
            spinRotationY.value +
            (if (!pointerDown) idleTiltY + tilt.x * 11.5f else 0f)
    }

    val isBackFace by remember(isReducedMotion, enableTouchTilt) {
        derivedStateOf {
            if (isReducedMotion) {
                false
            } else {
                val norm = ((computeRotY() % 360f) + 360f) % 360f
                norm in 90f..270f
            }
        }
    }
    val showStampOverlay by remember {
        derivedStateOf { stampProgress.value > 0.01f }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight)
            .then(tiltModifier)
            .graphicsLayer {
                if (!isReducedMotion) {
                    val e = entranceProgress.value
                    val insertProg = insertProgressProvider()
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val idleFloatY = if (!enableTouchTilt) 0f else sin(phase) * 9.5f
                    val tilt = deviceTiltState.value
                    alpha = e.coerceIn(0f, 1f)
                    rotationX = computeRotX()
                    rotationY = computeRotY()
                    rotationZ = kickRotZ.value
                    val baseScale = (0.84f + 0.16f * e) * touchScale.value * kickScale.value
                    scaleX = baseScale * (1f - insertProg * 0.045f)
                    scaleY = baseScale
                    translationX = touchDragX.value + (if (!pointerDown) tilt.x * 7f else 0f)
                    translationY = (1f - e) * -52f + idleFloatY + touchDragY.value + kickTranslateY.value +
                        (if (!pointerDown) tilt.y * 5f else 0f)
                    cameraDistance = 15f * density.density
                }
            }
            .shadow(
                elevation = if (isExpressive && !isDarkSurface) 12.dp else 22.dp,
                shape = ticketShape,
                ambientColor = when {
                    isValidated && isStampRuined -> ValidatorBreakdownPalette.RuinedInkDark.copy(alpha = 0.46f)
                    isValidated -> liveEmerald.copy(alpha = 0.48f)
                    else -> primaryAccent.copy(alpha = 0.36f)
                },
                spotColor = when {
                    isValidated && isStampRuined -> ValidatorBreakdownPalette.FaultCrimson.copy(alpha = 0.50f)
                    isValidated -> liveEmerald.copy(alpha = 0.55f)
                    else -> Color.Black.copy(alpha = 0.65f)
                },
            )
            .clip(ticketShape)
            .background(brush = ticketBgBrush)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val glow1Radius = w * 0.68f
                val glow2Radius = w * 0.56f
                val glareRadius = w * 0.34f
                val glowPrimary = when {
                    isValidated && isStampRuined -> ValidatorBreakdownPalette.RuinedInkDark
                    isValidated -> liveEmerald
                    else -> primaryAccent
                }
                val glow1Brush = Brush.radialGradient(
                    colors = listOf(glowPrimary, Color.Transparent),
                    center = Offset.Zero,
                    radius = glow1Radius.coerceAtLeast(1f),
                )
                val glow2Brush = Brush.radialGradient(
                    colors = listOf(secondaryAccent, Color.Transparent),
                    center = Offset.Zero,
                    radius = glow2Radius.coerceAtLeast(1f),
                )
                val foilBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.32f to primaryAccent.copy(alpha = 0.55f),
                        0.48f to Color.White,
                        0.62f to secondaryAccent.copy(alpha = 0.65f),
                        0.76f to Color(0xFFE879F9).copy(alpha = 0.38f),
                        1.0f to Color.Transparent,
                    ),
                    start = Offset(-w * 0.46f, -h * 0.58f),
                    end = Offset(w * 0.46f, h * 0.58f),
                )
                val glareBrush = Brush.radialGradient(
                    colors = listOf(Color.White, Color.Transparent),
                    center = Offset.Zero,
                    radius = glareRadius.coerceAtLeast(1f),
                )
                onDrawBehind {
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val ambientWave = if (isReducedMotion) 0.35f else (sin(phase) + 1f) * 0.5f
                    val tilt = deviceTiltState.value
                    val activeSheenX = if (pointerDown) {
                        sheenBiasXState.floatValue
                    } else {
                        (0.5f + tilt.x * 0.42f + (ambientWave - 0.5f) * 0.34f).coerceIn(0.05f, 0.95f)
                    }
                    val activeSheenY = if (pointerDown) {
                        sheenBiasYState.floatValue
                    } else {
                        (0.45f + tilt.y * 0.38f + (cos(phase) * 0.16f)).coerceIn(0.08f, 0.92f)
                    }
                    drawTicketSurfaceDetails(
                        isExpressive = isExpressive,
                        isDarkSurface = isDarkSurface,
                        primaryAccent = primaryAccent,
                        glow1Brush = glow1Brush,
                        glow2Brush = glow2Brush,
                        foilBrush = foilBrush,
                        glareBrush = glareBrush,
                        glow1Radius = glow1Radius,
                        glow2Radius = glow2Radius,
                        glareRadius = glareRadius,
                        insertProgress = insertProgressProvider(),
                        sheenBiasX = activeSheenX,
                        sheenBiasY = activeSheenY,
                        isTouching = pointerDown,
                        flashSweepProgress = flashSweepProgress.value,
                        shockwaveProgress = shockwaveProgress.value,
                        shockwaveColor = shockwaveColor,
                        printScanProgress = printScanProgress.value,
                        perforationFraction = perforationFraction,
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
                val borderStroke = Stroke(
                    width = if (isValidated) 1.85.dp.toPx() else 1.25.dp.toPx(),
                )
                val activeStroke = Stroke(width = 1.85.dp.toPx())
                val stampRimAccent = if (isStampRuined) ValidatorBreakdownPalette.RuinedInkDark else liveEmerald
                val validatedRimBrush = Brush.linearGradient(
                    colors = listOf(
                        stampRimAccent.copy(alpha = 0.95f),
                        Color.White.copy(alpha = if (isStampRuined) 0.48f else 0.72f),
                        stampRimAccent.copy(alpha = 0.82f),
                    ),
                    start = Offset(-size.width * 0.35f, 0f),
                    end = Offset(size.width * 1.35f, size.height),
                )
                val expressiveRimBrush = Brush.linearGradient(
                    colors = listOf(
                        colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.78f else 0.92f),
                        colorScheme.primary.copy(alpha = 0.56f),
                        colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.55f else 0.80f),
                    ),
                    start = Offset(-size.width * 0.35f, 0f),
                    end = Offset(size.width * 1.35f, size.height),
                )
                val glassRimBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.58f),
                        primaryAccent.copy(alpha = 0.46f),
                        secondaryAccent.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.24f),
                    ),
                    start = Offset(-size.width * 0.35f, 0f),
                    end = Offset(size.width * 1.35f, size.height),
                )
                onDrawWithContent {
                    drawContent()
                    val pointerDown = isPointerDownState.value
                    val phase = ambientPhaseState.value
                    val ambientWave = if (isReducedMotion) 0.35f else (sin(phase) + 1f) * 0.5f
                    val borderBrush = when {
                        isValidated -> validatedRimBrush
                        isExpressive -> expressiveRimBrush
                        else -> glassRimBrush
                    }
                    val rimAlpha = when {
                        isValidated || pointerDown -> 1f
                        isReducedMotion -> 0.88f
                        else -> 0.72f + 0.28f * ambientWave
                    }
                    drawPath(
                        path = outlinePath,
                        brush = borderBrush,
                        alpha = rimAlpha,
                        style = if (isValidated || pointerDown) activeStroke else borderStroke,
                    )
                }
            },
    ) {
        if (!isBackFace) {
            TurinTicketFrontFace(
                favoriteLines = favoriteLines,
                primaryAccent = primaryAccent,
                secondaryAccent = secondaryAccent,
                liveEmerald = liveEmerald,
                ticketTextPrimary = ticketTextPrimary,
                ticketTextSecondary = ticketTextSecondary,
                isExpressive = isExpressive,
                isDarkSurface = isDarkSurface,
                isValidated = isValidated,
                isStampRuined = isStampRuined,
                isCompact = isCompact,
                showInsertCue = showInsertCue,
                isReducedMotion = isReducedMotion,
                formattedTime = formattedTime,
                formattedDate = formattedDate,
                insertPulseState = insertPulseState,
                showStampOverlay = showStampOverlay,
                stampProgressProvider = { stampProgress.value },
                parallaxXProvider = { computeTicketParallaxX(computeRotY(), isBackFace = false) },
                parallaxYProvider = { -normalizeSignedAngle180(computeRotX()).coerceIn(-20f, 20f) * 0.22f },
            )
        } else {
            TurinTicketBackFace(
                isExpressive = isExpressive,
                isDarkSurface = isDarkSurface,
                primaryAccent = primaryAccent,
                liveEmerald = liveEmerald,
                ticketTextPrimary = ticketTextPrimary,
                ticketTextSecondary = ticketTextSecondary,
                isValidated = isValidated,
                isStampRuined = isStampRuined,
                isCompact = isCompact,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = 180f
                        if (!isReducedMotion) {
                            translationX = computeTicketParallaxX(computeRotY(), isBackFace = true)
                            translationY = -normalizeSignedAngle180(computeRotX()).coerceIn(-20f, 20f) * 0.22f
                        }
                    },
            )
        }
    }
}
