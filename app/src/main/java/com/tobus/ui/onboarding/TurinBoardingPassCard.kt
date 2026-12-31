package com.tobus.ui.onboarding

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.BuildConfig
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.components.rememberLineTileStyle
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.screens.LeadVehicle
import com.tobus.ui.screens.LeadVehicleModel
import com.tobus.ui.screens.drawStopSign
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
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Wraps any angle in degrees continuously into `[-180f, 180f)` so inner-face parallax
 * never snaps by ±24° (±5.76 px) when a spring crosses `0°`, `±360°`, `±720°`, ...
 */
internal fun normalizeSignedAngle180(angleDeg: Float): Float =
    ((angleDeg + 180f) % 360f + 360f) % 360f - 180f

/**
 * Computes front/back inner-face horizontal parallax offset in pixels continuously across
 * full 360° revolutions.
 */
internal fun computeTicketParallaxX(
    rotYDeg: Float,
    isBackFace: Boolean = false,
): Float {
    val reference = if (isBackFace) rotYDeg - 180f else rotYDeg
    val signed = normalizeSignedAngle180(reference).coerceIn(-24f, 24f)
    return (if (isBackFace) -signed else signed) * 0.24f
}

/**
 * Custom boarding-pass ticket outline with crisp rounded corners and authentic
 * semicircular tear-notches along both vertical sides at [perforationFraction].
 */
internal class TurinTicketShape(
    private val cornerRadius: Dp = 24.dp,
    private val notchRadius: Dp = 11.dp,
    private val perforationFraction: Float = 0.70f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val cornerPx = with(density) { cornerRadius.toPx() }.coerceAtMost(size.minDimension * 0.25f)
        val notchPx = with(density) { notchRadius.toPx() }.coerceAtMost(size.height * 0.14f)
        if (notchPx <= 0.5f) {
            return Outline.Rounded(
                RoundRect(0f, 0f, size.width, size.height, CornerRadius(cornerPx, cornerPx)),
            )
        }
        val path = buildTurinTicketPath(
            size = size,
            cornerRadiusPx = cornerPx,
            notchRadiusPx = notchPx,
            perforationFraction = perforationFraction,
        )
        return Outline.Generic(path)
    }
}

internal fun buildTurinTicketPath(
    size: Size,
    cornerRadiusPx: Float,
    notchRadiusPx: Float,
    perforationFraction: Float,
): Path {
    val w = size.width
    val h = size.height
    val r = cornerRadiusPx
    val n = notchRadiusPx
    if (n <= 0.5f) {
        return Path().apply {
            addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r, r)))
        }
    }
    val notchY = (h * perforationFraction).coerceIn(r + n + 8f, h - r - n - 8f)

    return Path().apply {
        moveTo(r, 0f)
        lineTo(w - r, 0f)
        arcTo(Rect(w - 2f * r, 0f, w, 2f * r), -90f, 90f, false)

        // Right edge down to right semicircular cutout
        lineTo(w, notchY - n)
        arcTo(
            rect = Rect(w - n, notchY - n, w + n, notchY + n),
            startAngleDegrees = -90f,
            sweepAngleDegrees = -180f,
            forceMoveTo = false,
        )
        lineTo(w, h - r)
        arcTo(Rect(w - 2f * r, h - 2f * r, w, h), 0f, 90f, false)

        // Bottom edge
        lineTo(r, h)
        arcTo(Rect(0f, h - 2f * r, 2f * r, h), 90f, 90f, false)

        // Left edge up to left semicircular cutout
        lineTo(0f, notchY + n)
        arcTo(
            rect = Rect(-n, notchY - n, n, notchY + n),
            startAngleDegrees = 90f,
            sweepAngleDegrees = -180f,
            forceMoveTo = false,
        )
        lineTo(0f, r)
        arcTo(Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
        close()
    }
}

/**
 * Zero-permission hardware orientation parallax tracker (`TYPE_GAME_ROTATION_VECTOR` with
 * fallback to `TYPE_ACCELEROMETER`) that returns smoothed normalized tilt `(x, y)` in `-1f..1f`.
 */
@Composable
internal fun rememberDeviceTiltOffset(enabled: Boolean): State<Offset> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val tiltState = remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            tiltState.value = Offset.Zero
            return@DisposableEffect onDispose {}
        }
        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        var baselineX: Float? = null
        var baselineY: Float? = null
        var smoothX = 0f
        var smoothY = 0f
        var isRegistered = false
        val rotMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientation = FloatArray(3)

        @Suppress("DEPRECATION")
        fun currentDisplayRotation(): Int = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation
            } else {
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                    ?.defaultDisplay
                    ?.rotation
            }
        }.getOrNull() ?: Surface.ROTATION_0

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                runCatching {
                    val rot = currentDisplayRotation()
                    val rawX: Float
                    val rawY: Float
                    if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        val mappedOk = when (rot) {
                            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                SensorManager.AXIS_Y,
                                SensorManager.AXIS_MINUS_X,
                                remappedMatrix,
                            )
                            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                SensorManager.AXIS_MINUS_X,
                                SensorManager.AXIS_MINUS_Y,
                                remappedMatrix,
                            )
                            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                                rotMatrix,
                                SensorManager.AXIS_MINUS_Y,
                                SensorManager.AXIS_X,
                                remappedMatrix,
                            )
                            else -> false
                        }
                        SensorManager.getOrientation(
                            if (mappedOk) remappedMatrix else rotMatrix,
                            orientation,
                        )
                        // orientation[2] = roll, orientation[1] = pitch (radians)
                        rawX = (orientation[2] / 0.55f).coerceIn(-1.5f, 1.5f)
                        rawY = (orientation[1] / 0.55f).coerceIn(-1.5f, 1.5f)
                    } else {
                        if (event.values.size < 3) return
                        val ax = event.values[0]
                        val ay = event.values[1]
                        val az = event.values[2]
                        val len = sqrt(ax * ax + ay * ay + az * az)
                        if (!len.isFinite() || len <= 0.01f) return
                        val nx = ax / len
                        val ny = ay / len
                        val (rx, ry) = when (rot) {
                            Surface.ROTATION_90 -> ny to nx
                            Surface.ROTATION_180 -> nx to -ny
                            Surface.ROTATION_270 -> -ny to -nx
                            else -> -nx to ny
                        }
                        rawX = (rx * 1.65f).coerceIn(-1.5f, 1.5f)
                        rawY = (ry * 1.65f).coerceIn(-1.5f, 1.5f)
                    }
                    if (!rawX.isFinite() || !rawY.isFinite()) return
                    if (baselineX == null || baselineY == null) {
                        baselineX = rawX
                        baselineY = rawY
                    }
                    val relX = (rawX - (baselineX ?: 0f)).coerceIn(-1f, 1f)
                    val relY = (rawY - (baselineY ?: 0f)).coerceIn(-1f, 1f)
                    // Gently adapt baseline so holding the device at any angle re-centers over time
                    baselineX = (baselineX ?: rawX) * 0.996f + rawX * 0.004f
                    baselineY = (baselineY ?: rawY) * 0.996f + rawY * 0.004f

                    smoothX += (relX - smoothX) * 0.16f
                    smoothY += (relY - smoothY) * 0.16f
                    if (abs(smoothX - tiltState.value.x) > 0.008f || abs(smoothY - tiltState.value.y) > 0.008f) {
                        tiltState.value = Offset(smoothX, smoothY)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun registerSensor() {
            if (!isRegistered) {
                baselineX = null
                baselineY = null
                isRegistered = runCatching {
                    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                }.getOrDefault(false)
            }
        }

        fun unregisterSensor() {
            if (isRegistered) {
                runCatching { sensorManager.unregisterListener(listener) }
                isRegistered = false
                tiltState.value = Offset.Zero
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> registerSensor()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregisterSensor()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            registerSensor()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregisterSensor()
        }
    }

    return tiltState
}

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoxScope.TurinTicketFrontFace(
    favoriteLines: List<String>,
    primaryAccent: Color,
    secondaryAccent: Color,
    liveEmerald: Color,
    ticketTextPrimary: Color,
    ticketTextSecondary: Color,
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    isValidated: Boolean,
    isStampRuined: Boolean,
    isCompact: Boolean,
    showInsertCue: Boolean,
    isReducedMotion: Boolean,
    formattedTime: String,
    formattedDate: String,
    insertPulseState: State<Float>,
    showStampOverlay: Boolean,
    stampProgressProvider: () -> Float,
    parallaxXProvider: () -> Float,
    parallaxYProvider: () -> Float,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                if (!isReducedMotion) {
                    translationX = parallaxXProvider()
                    translationY = parallaxYProvider()
                }
            }
            .padding(horizontal = 20.dp, vertical = if (isCompact) 13.dp else 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // ── UPPER TICKET BODY (above the perforation tear line) ──
        Column(
            modifier = Modifier
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 12.dp else 18.dp),
        ) {
            // Header Row: TOBUS TORINO emblem + Live time & status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // weight(1f): the time is measured first and stays whole, it is the subtitle that gives way
                Row(
                    modifier = Modifier.weight(1f).padding(end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "TOBUS",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.2.sp,
                                ),
                                color = ticketTextPrimary,
                            )
                            val headerPillAccent = when {
                                isValidated && isStampRuined -> if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                                isValidated -> liveEmerald
                                else -> primaryAccent
                            }
                            // With very large text there is no room for it beside the time, and it is the least useful word here
                            if (isValidated || LocalDensity.current.fontScale < 1.5f) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = headerPillAccent.copy(alpha = if (isValidated) 0.20f else 0.18f),
                                            shape = RoundedCornerShape(999.dp),
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = when {
                                            isValidated && isStampRuined -> tr("PRONTA?", "READY?")
                                            isValidated -> tr("PRONTA", "READY")
                                            else -> "TORINO"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.8.sp,
                                        ),
                                        color = headerPillAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = ticketTextPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                        ),
                        color = ticketTextSecondary,
                        maxLines = 1,
                    )
                }
            }

            // Middle Live Printed Content: Style badge + Printed favorite lines
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isCompact) 5.dp else 7.dp),
            ) {
                Text(
                    text = tr("LE TUE LINEE", "YOUR LINES"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                    ),
                    color = ticketTextSecondary,
                )

                AnimatedContent(
                    targetState = favoriteLines,
                    transitionSpec = {
                        (fadeIn(tween(170)) + scaleIn(
                            initialScale = 0.78f,
                            animationSpec = spring(dampingRatio = 0.48f, stiffness = 420f),
                        )).togetherWith(fadeOut(tween(110)))
                    },
                    label = "ticket_printed_lines",
                ) { lines ->
                    if (lines.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (isExpressive) {
                                        colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                                    } else {
                                        Color.White.copy(alpha = 0.06f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 10.dp, vertical = if (isCompact) 6.dp else 8.dp),
                        ) {
                            Icon(
                                imageVector = ToBusIcons.MapRounded,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = tr(
                                    "Tutte le linee di Torino",
                                    "Every line in Turin",
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = ticketTextPrimary.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            maxLines = 1,
                        ) {
                            val visibleCount = if (isCompact) 4 else 5
                            lines.take(visibleCount).forEach { code ->
                                TicketPrintedLineBadge(
                                    lineCode = code,
                                    primaryAccent = primaryAccent,
                                    isExpressive = isExpressive,
                                )
                            }
                            if (favoriteLines.size > visibleCount) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = if (isExpressive) {
                                                colorScheme.tertiaryContainer
                                            } else {
                                                secondaryAccent.copy(alpha = 0.24f)
                                            },
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "+${favoriteLines.size - visibleCount}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = if (isExpressive) {
                                            colorScheme.onTertiaryContainer
                                        } else {
                                            secondaryAccent
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // The foot: the road, with the vehicles of the lines chosen so far
    CardLineScene(
        lines = favoriteLines,
        // Room for "INSERISCI", which grows with the text
        startInset = if (isValidated || showInsertCue) 94.dp * LocalDensity.current.fontScale else 0.dp,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(cardRoadHeight(isCompact)),
    )
    val cueActive = showInsertCue && !isValidated && !isReducedMotion
    val stubValidatedAccent = if (isStampRuined) {
        if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
    } else {
        liveEmerald
    }
    if (isValidated || showInsertCue) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, bottom = 22.dp)
                .graphicsLayer { alpha = if (cueActive) insertPulseState.value else 1f }
                .background(
                    color = when {
                        isValidated -> stubValidatedAccent.copy(alpha = 0.18f)
                        showInsertCue -> primaryAccent.copy(alpha = 0.20f)
                        isExpressive -> colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
                        else -> Color.White.copy(alpha = 0.07f)
                    },
                    shape = RoundedCornerShape(999.dp),
                )
                .border(
                    width = 1.dp,
                    color = when {
                        isValidated -> stubValidatedAccent.copy(alpha = 0.58f)
                        showInsertCue -> primaryAccent.copy(alpha = 0.54f)
                        else -> Color.Transparent
                    },
                    shape = RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text(
                text = when {
                    isValidated && isStampRuined -> tr("SALVATA?", "SAVED?")
                    isValidated -> tr("SALVATA", "SAVED")
                    else -> tr("▲ INSERISCI", "▲ INSERT")
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                ),
                color = when {
                    isValidated -> stubValidatedAccent
                    showInsertCue -> primaryAccent
                    else -> ticketTextSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    // ── ANIMATED HIGH-IMPACT INK VALIDATION STAMP SEAL ──
    if (showStampOverlay) {
        if (isStampRuined) {
            RuinedValidationStampSeal(
                isExpressive = isExpressive,
                isDarkSurface = isDarkSurface,
                isCompact = isCompact,
                formattedTime = formattedTime,
                stampProgressProvider = stampProgressProvider,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        } else {
            val sealBg = when {
                isExpressive && !isDarkSurface -> Color(0xF0EAFBF3)
                else -> Color(0xE60B1D17)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isCompact) 48.dp else 54.dp)
                    .graphicsLayer {
                        val p = stampProgressProvider()
                        val stampScale = (2.35f - (1.35f * p)).coerceAtLeast(0.88f)
                        alpha = (p * 1.4f).coerceIn(0f, 1f)
                        scaleX = stampScale
                        scaleY = stampScale
                        rotationZ = -7f + (1f - p) * 12f
                    }
                    .background(
                        color = sealBg,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .background(
                        color = liveEmerald.copy(alpha = if (isExpressive && !isDarkSurface) 0.16f else 0.18f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .border(
                        width = 2.2.dp,
                        color = liveEmerald.copy(alpha = 0.96f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .padding(3.dp)
                    .border(
                        width = 1.dp,
                        color = liveEmerald.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(9.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = tr("★ TUTTO PRONTO ★", "★ ALL SET ★"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.1.sp,
                            fontSize = 10.sp,
                        ),
                        color = liveEmerald,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "TORINO · $formattedTime",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.sp,
                            letterSpacing = 0.8.sp,
                        ),
                        color = liveEmerald.copy(alpha = 0.94f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TurinTicketBackFace(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    primaryAccent: Color,
    liveEmerald: Color,
    ticketTextPrimary: Color,
    ticketTextSecondary: Color,
    isValidated: Boolean,
    isStampRuined: Boolean = false,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (isCompact) 13.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TOBUS · TORINO",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                    ),
                    color = ticketTextPrimary,
                )
                val compactPillAccent = when {
                    isValidated && isStampRuined -> if (isExpressive && !isDarkSurface) ValidatorBreakdownPalette.RuinedInkLight else ValidatorBreakdownPalette.FaultCrimson
                    isValidated -> liveEmerald
                    else -> primaryAccent
                }
                Text(
                    text = when {
                        isValidated && isStampRuined -> tr("PRONTA?", "READY?")
                        isValidated -> tr("PRONTA", "READY")
                        else -> "v${BuildConfig.VERSION_NAME}"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    ),
                    color = compactPillAccent,
                )
            }
            Text(
                text = tr(
                    "App indipendente, non affiliata a GTT. Non è un titolo di viaggio.",
                    "Independent app, not affiliated with GTT. Not a travel ticket.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = ticketTextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Bus and tram are on the front: who turns the card finds the metro
        CardLineScene(
            lines = listOf("METRO"),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(cardRoadHeight(isCompact)),
        )
    }
}

@Composable
private fun TicketPrintedLineBadge(
    lineCode: String,
    primaryAccent: Color,
    isExpressive: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .background(
                color = if (isExpressive) {
                    colorScheme.primaryContainer
                } else {
                    primaryAccent.copy(alpha = 0.22f)
                },
                shape = RoundedCornerShape(9.dp),
            )
            .border(
                width = 1.dp,
                color = if (isExpressive) {
                    colorScheme.primary.copy(alpha = 0.34f)
                } else {
                    primaryAccent.copy(alpha = 0.54f)
                },
                shape = RoundedCornerShape(9.dp),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = ToBusIcons.vehicleForLine(lineCode),
            contentDescription = null,
            tint = if (isExpressive) colorScheme.onPrimaryContainer else primaryAccent,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = lineDisplayName(lineCode),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (isExpressive) colorScheme.onPrimaryContainer else Color(0xFFF7F9FD),
            maxLines = 1,
        )
    }
}

private fun cardRoadHeight(isCompact: Boolean): Dp = if (isCompact) 66.dp else 76.dp

/** Vehicles that stay on the road, and the space between them: closer or more of them read as one long tram. */
private const val ROAD_VEHICLES = 2
internal const val ROAD_GAP = 26f

/** Of the stop sign on the empty road, in units of its drawing. */
private const val SIGN_HEIGHT = 53f

/** One vehicle on the road. Positions are how far its front is from the right edge, in units of the drawing. */
@Stable
internal class CardRoadVehicle(val code: String, start: Float) {
    val kind = LeadVehicleModel.kindOf(code)
    val label = if (kind == LeadVehicle.METRO) "M" else lineDisplayName(code)
    val length = kind.roadLength()
    val wheels = Animatable(start)

    /** Softer than the wheels: what it lags behind them is the lean of the body. */
    val body = Animatable(start)
    var isLeaving = false

    /** While leaving: on along the road, or back where it came from. */
    var leavesAhead = false
    var job: Job? = null

    suspend fun driveTo(target: Float) = coroutineScope {
        launch { body.animateTo(target, spring(dampingRatio = 0.42f, stiffness = 100f)) }
        launch { wheels.animateTo(target, spring(dampingRatio = 0.90f, stiffness = 105f)) }
    }

    suspend fun driveAway(target: Float) = coroutineScope {
        launch { body.animateTo(target, tween(820, delayMillis = 45, easing = LeavingEasing)) }
        launch { wheels.animateTo(target, tween(820, easing = LeavingEasing)) }
    }
}

private val LeavingEasing = CubicBezierEasing(0.35f, 0f, 0.85f, 0.9f)

internal fun LeadVehicle.roadLength(): Float = when (this) {
    LeadVehicle.BUS -> 47f
    LeadVehicle.TRAM -> 57f
    LeadVehicle.METRO -> 61f
}

/** Where the front of each of these vehicles stops, the last one nearest to the right edge. */
internal fun cardRoadStops(lengths: List<Float>, gap: Float): List<Float> {
    var back = 0f
    return lengths.asReversed().map { length -> (back + length).also { back = it + gap } }.asReversed()
}

/**
 * Who is on the road. Outside composition, so that who is leaving finishes its way while the next one comes in.
 *
 * The queue never changes order, because nobody can overtake on one road: who is at the head leaves ahead, who has someone in
 * front backs out where it came from. Until 31/12/2026 the last line, taken away, drove through the two in front of it.
 */
internal class CardRoad(private val scope: CoroutineScope) {
    val vehicles = mutableStateListOf<CardRoadVehicle>()

    fun show(codes: List<String>, roadLength: Float, isReducedMotion: Boolean) {
        val stops = cardRoadStops(codes.map { LeadVehicleModel.kindOf(it).roadLength() }, ROAD_GAP)
        if (isReducedMotion) {
            vehicles.forEach { it.job?.cancel() }
            vehicles.clear()
            codes.forEachIndexed { i, code -> vehicles += CardRoadVehicle(code, stops[i]) }
            return
        }
        // As far as the one in front moves on: they come in and back out together, always at the same distance
        val beyondRight = -ROAD_GAP
        fun beyondLeft(length: Float) = roadLength + length + 30f
        // By place on the road, the head first: the list is in the order they were made
        val before = vehicles.filterNot { it.isLeaving }.sortedByDescending { it.wheels.value }.map { it.code }
        var isRoadBusy = false
        vehicles.filter { it.code !in codes && !it.isLeaving }.forEach { vehicle ->
            val hasSomeoneInFront = before.takeWhile { it != vehicle.code }.any { it in codes }
            vehicle.isLeaving = true
            vehicle.leavesAhead = !hasSomeoneInFront
            isRoadBusy = isRoadBusy || vehicle.leavesAhead
            vehicle.job?.cancel()
            vehicle.job = scope.launch {
                if (hasSomeoneInFront) vehicle.driveTo(beyondRight) else vehicle.driveAway(beyondLeft(vehicle.length))
                vehicles.remove(vehicle)
            }
        }
        val leavingAhead = vehicles.filter { it.isLeaving && it.leavesAhead }
        var arriving = 0
        codes.forEachIndexed { i, code ->
            // Its place is in front of someone who never left
            val isAhead = codes.drop(i + 1).any { it in before }
            // One that is leaving turns back only if its place is on the side where it is going
            val known = vehicles.find { it.code == code && (!it.isLeaving || it.leavesAhead == isAhead) }
            val fromLeft = known == null && isAhead
            val vehicle = known ?: CardRoadVehicle(code, if (isAhead) beyondLeft(LeadVehicleModel.kindOf(code).roadLength()) else beyondRight).also { vehicles += it }
            val wait = (if (isRoadBusy) 200L else 0L) + if (known == null && !fromLeft) 90L + 260L * arriving++ else 0L
            vehicle.isLeaving = false
            vehicle.job?.cancel()
            vehicle.job = scope.launch {
                if (fromLeft) {
                    // Not against who is going out on that side
                    leavingAhead.forEach { it.job?.join() }
                } else {
                    delay(wait)
                }
                vehicle.driveTo(stops[i])
            }
        }
    }
}

/**
 * The road at the foot of the card. Until a line is chosen there is only a stop waiting, because a line there
 * would look like someone's choice; then its vehicle comes in, and with a third one the first goes on along the road and out
 * of sight.
 */
@Composable
private fun CardLineScene(lines: List<String>, modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val style = rememberLineTileStyle()
    val textMeasurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()
    val road = remember(scope) { CardRoad(scope) }
    val colors = if (style.isExpressive) style.scene else style.sceneSelected
    BoxWithConstraints(modifier = modifier.clearAndSetSemantics {}) {
        // Always sized for two trams: they must not shrink while lines are added
        val row = ROAD_VEHICLES * LeadVehicle.TRAM.roadLength() + ROAD_GAP
        val unit = ((maxWidth - 28.dp) / row).coerceAtMost(1.55.dp)
        val end = maxWidth - 14.dp
        val codes = remember(lines, end, unit, startInset) {
            val last = lines.takeLast(ROAD_VEHICLES)
            val front = cardRoadStops(last.map { LeadVehicleModel.kindOf(it).roadLength() }, ROAD_GAP).firstOrNull() ?: 0f
            // "INSERISCI" stands at the left: where there is no room for both, only the last one stays
            if (end - unit * front < startInset) last.takeLast(1) else last
        }
        LaunchedEffect(road, codes, isReducedMotion) { road.show(codes, roadLength = end / unit, isReducedMotion = isReducedMotion) }
        val vehicles = road.vehicles.toList()
        // 1 = under the road, 0 = planted. It comes up a moment after the last vehicle has started to leave
        val signRise = remember { Animatable(1f) }
        val isEmpty = codes.isEmpty()
        LaunchedEffect(isEmpty, isReducedMotion) {
            val target = if (isEmpty) 0f else 1f
            when {
                isReducedMotion -> signRise.snapTo(target)
                isEmpty -> {
                    delay(420)
                    signRise.animateTo(target, spring(dampingRatio = 0.58f, stiffness = 130f))
                }
                else -> signRise.animateTo(target, tween(260, easing = LeavingEasing))
            }
        }
        val signAccent = ToBusThemeTokens.secondaryAccent
        val signInk = if (style.isExpressive) MaterialTheme.colorScheme.onSecondary else Color(0xFF10151F)
        Spacer(
            modifier = Modifier.fillMaxSize().drawWithCache {
                val dp = 1.dp.toPx()
                val u = unit.toPx()
                val ground = size.height - 10f * dp
                val drawn = vehicles.map { vehicle ->
                    // In dp, not sp: it is painted on the vehicle and must not outgrow it
                    fun measured(px: Float) = textMeasurer.measure(
                        text = vehicle.label,
                        style = TextStyle(fontSize = px.toSp(), fontWeight = FontWeight.Bold),
                        softWrap = false,
                        maxLines = 1,
                    )
                    val full = measured(7.5f * u)
                    val room = LeadVehicleModel.NUMBER_ROOM * u
                    val number = if (full.size.width <= room) full else measured(7.5f * u * room / full.size.width)
                    Triple(vehicle, LeadVehicleModel(vehicle.kind, u, style.vehicle), number)
                }
                // The one of the alert road: drawn from the side as the vehicles are, so it stands on the same ground
                val signUnit = minOf(u, (ground - 6f * dp) / SIGN_HEIGHT)
                val signLeft = size.width * 0.68f
                onDrawBehind {
                    val rise = signRise.value
                    if (rise < 1f) {
                        clipRect(top = -size.height, bottom = ground + 1.5f * dp) {
                            // Past the end of the spring it sways, it never leaves the ground
                            translate(left = signLeft, top = rise.coerceAtLeast(0f) * SIGN_HEIGHT * signUnit) {
                                drawStopSign(signUnit, ground, sway = rise * 14f, accent = signAccent, ink = signInk, palette = style.vehicle)
                            }
                        }
                    }
                    drawRect(colors.road, Offset(0f, ground - 3f * dp), Size(size.width, size.height - ground + 3f * dp))
                    drawLine(colors.rail, Offset(0f, ground + 1.2f * dp), Offset(size.width, ground + 1.2f * dp), 1.3f * dp)
                    for ((vehicle, model, number) in drawn) {
                        val at = vehicle.wheels.value
                        val x = end.toPx() - at * u
                        // Still beyond the edge, waiting for its turn
                        if (at < 0f && x >= size.width) continue
                        translate(left = x, top = ground) {
                            drawOval(style.vehicle.contactShadowColor, Offset(-3f * u, -2.2f * u), Size(model.length + 6f * u, 5.4f * u))
                            val lean = ((at - vehicle.body.value) * 0.45f).coerceIn(-model.maxLean, model.maxLean)
                            with(model) { draw(wheelTurn = x, lean = lean, lamps = 0.3f) }
                            rotate(lean, model.pivot) {
                                drawText(number, style.vehicle.headlightCore, model.numberTopLeft(number.size.width, number.size.height))
                            }
                        }
                    }
                }
            },
        )
    }
}

private fun DrawScope.drawTicketSurfaceDetails(
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    primaryAccent: Color,
    glow1Brush: Brush,
    glow2Brush: Brush,
    foilBrush: Brush,
    glareBrush: Brush,
    glow1Radius: Float,
    glow2Radius: Float,
    glareRadius: Float,
    insertProgress: Float,
    sheenBiasX: Float,
    sheenBiasY: Float,
    isTouching: Boolean,
    flashSweepProgress: Float,
    shockwaveProgress: Float,
    shockwaveColor: Color,
    printScanProgress: Float,
    perforationFraction: Float,
) {
    val w = size.width
    val h = size.height

    // 1. Dynamic dual ambient glow using cached unit radial shaders (zero allocations/frame)
    val glowAlpha = when {
        !isExpressive -> 0.24f + insertProgress * 0.14f + (if (isTouching) 0.08f else 0f)
        isDarkSurface -> 0.17f + insertProgress * 0.10f + (if (isTouching) 0.06f else 0f)
        else -> 0.13f + insertProgress * 0.08f + (if (isTouching) 0.05f else 0f)
    }
    val glow1X = w * (0.12f + sheenBiasX * 0.28f)
    val glow1Y = h * (0.12f + sheenBiasY * 0.22f)
    translate(left = glow1X, top = glow1Y) {
        drawCircle(
            brush = glow1Brush,
            radius = glow1Radius,
            center = Offset.Zero,
            alpha = glowAlpha.coerceIn(0f, 1f),
        )
    }
    val glow2X = w * (0.94f - sheenBiasX * 0.24f)
    val glow2Y = h * (0.82f - sheenBiasY * 0.18f)
    translate(left = glow2X, top = glow2Y) {
        drawCircle(
            brush = glow2Brush,
            radius = glow2Radius,
            center = Offset.Zero,
            alpha = (glowAlpha * 0.78f).coerceIn(0f, 1f),
        )
    }

    // 3. Prismatic iridescent holographic foil band using cached linear shader (zero allocations/frame)
    val foilAlpha = when {
        !isExpressive -> if (isTouching) 0.22f else 0.09f
        isDarkSurface -> if (isTouching) 0.18f else 0.11f
        else -> if (isTouching) 0.28f else 0.18f
    }
    val sheenCenterX = w * sheenBiasX
    val sheenCenterY = h * sheenBiasY
    translate(left = sheenCenterX, top = sheenCenterY) {
        drawRect(
            brush = foilBrush,
            topLeft = Offset(-sheenCenterX, -sheenCenterY),
            size = size,
            alpha = foilAlpha,
        )
    }

    // 4. Specular touch glare orb directly beneath pointer / tilt highlight
    if (isTouching || insertProgress > 0.12f) {
        val glareStrength = if (isTouching) 0.19f else insertProgress * 0.18f
        translate(left = sheenCenterX, top = sheenCenterY) {
            drawCircle(
                brush = glareBrush,
                radius = glareRadius,
                center = Offset.Zero,
                alpha = glareStrength.coerceIn(0f, 1f),
            )
        }
    }

    // 5. High-energy holographic sweep flash (on dispense, step transition, theme flip, spin, validation)
    if (flashSweepProgress in 0.01f..0.99f) {
        val sweepX = -w * 0.35f + flashSweepProgress * (w * 1.7f)
        val sweepAlpha = sin(flashSweepProgress * PI).toFloat() * 0.38f
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = sweepAlpha),
                    primaryAccent.copy(alpha = sweepAlpha * 0.6f),
                    Color.Transparent,
                ),
                start = Offset(sweepX - w * 0.24f, 0f),
                end = Offset(sweepX + w * 0.24f, h),
            ),
        )
    }

    // 6. Expanding radial color shockwave ring (on palette change, feature card tap, validation slam)
    if (shockwaveProgress in 0.01f..0.99f) {
        val ringAlpha = (1f - shockwaveProgress) * 0.62f
        val ringRadius = w * (0.08f + shockwaveProgress * 0.95f)
        val origin = Offset(w * 0.22f, h * 0.28f)
        drawCircle(
            color = shockwaveColor.copy(alpha = ringAlpha),
            radius = ringRadius,
            center = origin,
            style = Stroke(width = (1f - shockwaveProgress * 0.6f) * 3.2.dp.toPx()),
        )
    }

    // 7. Thermal printhead laser scanline sweeping across "LINEE A BORDO" when adding a line
    if (printScanProgress in 0.01f..0.99f) {
        val scanX = printScanProgress * w
        val scanTop = h * 0.36f
        val scanBottom = h * (perforationFraction - 0.03f)
        val scanAlpha = sin(printScanProgress * PI).toFloat()
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    primaryAccent.copy(alpha = scanAlpha * 0.48f),
                    Color.White.copy(alpha = scanAlpha * 0.85f),
                    Color.Transparent,
                ),
                startX = scanX - 28.dp.toPx(),
                endX = scanX + 12.dp.toPx(),
            ),
            topLeft = Offset((scanX - 28.dp.toPx()).coerceAtLeast(0f), scanTop),
            size = Size(40.dp.toPx(), (scanBottom - scanTop).coerceAtLeast(8f)),
        )
    }

    // 8. The dashed line from notch to notch
    val tearY = h * perforationFraction
    val inset = 17.dp.toPx()
    val dash = 5.dp.toPx()
    val tearColor = when {
        !isExpressive -> Color.White.copy(alpha = 0.30f)
        isDarkSurface -> Color.White.copy(alpha = 0.26f)
        else -> Color.Black.copy(alpha = 0.22f)
    }
    val dashes = ((w - 2f * inset + dash) / (2f * dash)).toInt().coerceAtLeast(1)
    // Spread so that the row starts and ends with a whole dash
    val pitch = (w - 2f * inset - dash) / (dashes - 1).coerceAtLeast(1)
    for (i in 0 until dashes) {
        val x = inset + i * pitch
        drawLine(tearColor, Offset(x, tearY), Offset(x + dash, tearY), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
    }
}
