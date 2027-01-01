package com.tobus.ui.expressive

import com.tobus.ui.foundation.ExpressiveMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.foundation.LocalToBusReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val ORGANIC_LUT_SIZE = 64

private val OrganicCosLut = FloatArray(ORGANIC_LUT_SIZE) { i ->
    cos(i * (2.0 * PI / ORGANIC_LUT_SIZE)).toFloat()
}

private val OrganicSinLut = FloatArray(ORGANIC_LUT_SIZE) { i ->
    sin(i * (2.0 * PI / ORGANIC_LUT_SIZE)).toFloat()
}

/**
 * Material 3 Expressive organic shape descriptors (Cookie, Clover, SoftBurst, Sunny, Squircle, Pill).
 *
 * Each descriptor precomputes a static 64-entry polar radius LUT so morphing [Path] generation
 * performs zero `sin`/`cos`/`pow` calls per vertex at runtime.
 */
enum class ExpressiveOrganicShapeKind {
    CIRCLE,
    SQUIRCLE,
    CLOVER_4,
    COOKIE_7,
    COOKIE_9,
    SOFT_BURST_10,
    SUNNY_12,
    PILL_DIAMOND,
    ;

    internal val radiusLut: FloatArray by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FloatArray(ORGANIC_LUT_SIZE) { i ->
            radiusAt(i * (2.0 * PI / ORGANIC_LUT_SIZE))
        }
    }

    fun radiusAt(thetaRad: Double): Float = when (this) {
        CIRCLE -> 0.92f
        SQUIRCLE -> {
            // Superellipse n = 3.2
            val c = abs(cos(thetaRad))
            val s = abs(sin(thetaRad))
            val denom = (c.pow(3.2) + s.pow(3.2)).pow(1.0 / 3.2)
            (0.92 / denom.coerceAtLeast(0.5)).toFloat()
        }
        CLOVER_4 -> {
            val wave = cos(4.0 * (thetaRad - PI / 4.0))
            (0.80 + 0.17 * wave).toFloat()
        }
        COOKIE_7 -> {
            val wave = cos(7.0 * thetaRad)
            (0.855 + 0.115 * wave).toFloat()
        }
        COOKIE_9 -> {
            val wave = cos(9.0 * thetaRad)
            (0.875 + 0.095 * wave).toFloat()
        }
        SOFT_BURST_10 -> {
            val wave = cos(10.0 * thetaRad)
            val sharp = wave * abs(wave)
            (0.83 + 0.15 * sharp).toFloat()
        }
        SUNNY_12 -> {
            val wave = cos(12.0 * thetaRad)
            (0.86 + 0.11 * wave).toFloat()
        }
        PILL_DIAMOND -> {
            val wave = cos(2.0 * thetaRad)
            (0.82 + 0.16 * wave).toFloat()
        }
    }
}

/**
 * Composable-ready [Shape] for any [ExpressiveOrganicShapeKind] (e.g., Cookie, Clover, Squircle).
 */
class ExpressiveOrganicShape(
    private val kind: ExpressiveOrganicShapeKind,
    private val rotationDegrees: Float = 0f,
    private val samples: Int = ORGANIC_LUT_SIZE,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path()
        buildOrganicPath(
            path = path,
            size = size,
            from = kind,
            to = kind,
            morphProgress = 0f,
            rotationRad = Math.toRadians(rotationDegrees.toDouble()),
            samples = samples,
        )
        return Outline.Generic(path)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExpressiveOrganicShape) return false
        return kind == other.kind && rotationDegrees == other.rotationDegrees && samples == other.samples
    }

    override fun hashCode(): Int {
        var result = kind.hashCode()
        result = 31 * result + rotationDegrees.hashCode()
        result = 31 * result + samples
        return result
    }
}

val ExpressiveCookie7Shape: Shape = ExpressiveOrganicShape(ExpressiveOrganicShapeKind.COOKIE_7)
val ExpressiveCookie9Shape: Shape = ExpressiveOrganicShape(ExpressiveOrganicShapeKind.COOKIE_9)
val ExpressiveCloverShape: Shape = ExpressiveOrganicShape(ExpressiveOrganicShapeKind.CLOVER_4)
val ExpressiveSoftBurstShape: Shape = ExpressiveOrganicShape(ExpressiveOrganicShapeKind.SOFT_BURST_10)
val ExpressiveSquircleShape: Shape = ExpressiveOrganicShape(ExpressiveOrganicShapeKind.SQUIRCLE)

internal fun buildOrganicPath(
    path: Path,
    size: Size,
    from: ExpressiveOrganicShapeKind,
    to: ExpressiveOrganicShapeKind,
    morphProgress: Float,
    rotationRad: Double = 0.0,
    samples: Int = ORGANIC_LUT_SIZE,
) {
    path.reset()
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val maxRadius = min(size.width, size.height) * 0.5f
    if (maxRadius <= 0f) return

    val t = morphProgress.coerceIn(0f, 1f)
    val singleShape = from == to || t <= 0f
    val fromLut = from.radiusLut
    val toLut = to.radiusLut
    val invT = 1f - t
    val stride = if ((maxRadius < 24f || samples <= 32) && !(singleShape && from == ExpressiveOrganicShapeKind.SQUIRCLE)) 2 else 1

    if (rotationRad == 0.0) {
        var i = 0
        while (i < ORGANIC_LUT_SIZE) {
            val rNorm = if (singleShape) fromLut[i] else (fromLut[i] * invT + toLut[i] * t)
            val r = maxRadius * rNorm
            val x = cx + r * OrganicCosLut[i]
            val y = cy + r * OrganicSinLut[i]
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            i += stride
        }
    } else {
        val cosR = cos(rotationRad).toFloat()
        val sinR = sin(rotationRad).toFloat()
        var i = 0
        while (i < ORGANIC_LUT_SIZE) {
            val rNorm = if (singleShape) fromLut[i] else (fromLut[i] * invT + toLut[i] * t)
            val r = maxRadius * rNorm
            val ux = OrganicCosLut[i]
            val uy = OrganicSinLut[i]
            val x = cx + r * (ux * cosR - uy * sinR)
            val y = cy + r * (ux * sinR + uy * cosR)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            i += stride
        }
    }
    path.close()
}

private val LoaderMorphSequence = listOf(
    ExpressiveOrganicShapeKind.SOFT_BURST_10,
    ExpressiveOrganicShapeKind.CLOVER_4,
    ExpressiveOrganicShapeKind.COOKIE_7,
    ExpressiveOrganicShapeKind.PILL_DIAMOND,
    ExpressiveOrganicShapeKind.SUNNY_12,
    ExpressiveOrganicShapeKind.SQUIRCLE,
)

/**
 * Signature Material 3 Expressive Loading Indicator:
 * A tonal circular container holding a vibrant organic polygon that continuously morphs
 * across shapes (SoftBurst → Clover → Cookie → Pill → Sunny → Squircle) with fluid rotation.
 * Animation states are read exclusively inside [Canvas] draw phase (zero recompositions per frame).
 */
@Composable
fun ExpressiveMorphingLoader(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.primary,
    showContainer: Boolean = true,
) {
    val reducedMotion = LocalToBusReducedMotion.current
    val phaseState: State<Float>?
    val rotState: State<Float>?

    if (reducedMotion) {
        phaseState = null
        rotState = null
    } else {
        val transition = rememberInfiniteTransition(label = "expressive_morph_loader")
        val seqSize = LoaderMorphSequence.size.toFloat()
        phaseState = transition.animateFloat(
            initialValue = 0f,
            targetValue = seqSize,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 3_900,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "morph_phase",
        )
        rotState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 5_200,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "morph_rotation",
        )
    }

    val reusablePath = remember { Path() }

    Box(
        modifier = modifier
            .size(size)
            .then(
                if (showContainer) {
                    Modifier.background(containerColor, CircleShape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * (if (showContainer) 0.66f else 0.92f))) {
            val morphPhase = phaseState?.value ?: 2f
            val rotationDeg = rotState?.value ?: 0f
            val count = LoaderMorphSequence.size
            val rawIdx = floor(morphPhase).toInt()
            val fromIdx = ((rawIdx % count) + count) % count
            val toIdx = (fromIdx + 1) % count
            val localFrac = (morphPhase - rawIdx).coerceIn(0f, 1f)
            // Snappy expressive morph burst in the middle of each step with brief hold on each silhouette
            val easedFrac = FastOutSlowInEasing.transform(
                ((localFrac - 0.14f) / 0.72f).coerceIn(0f, 1f),
            )

            buildOrganicPath(
                path = reusablePath,
                size = this.size,
                from = LoaderMorphSequence[fromIdx],
                to = LoaderMorphSequence[toIdx],
                morphProgress = easedFrac,
                rotationRad = 0.0,
                samples = ORGANIC_LUT_SIZE,
            )
            rotate(degrees = rotationDeg + easedFrac * 24f) {
                drawPath(path = reusablePath, color = indicatorColor)
            }
        }
    }
}

/**
 * Signature Material 3 Expressive Wavy Linear Progress Bar:
 * Active segment draws a sinusoidal wave with thick rounded caps; remaining track draws a calm
 * rounded pill with an end-stop dot. Supports RTL mirroring and zero-recomposition draw-phase reads.
 */
@Composable
fun ExpressiveWavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    height: Dp = 12.dp,
    wavelength: Dp = 22.dp,
    amplitude: Dp = 3.dp,
    strokeWidth: Dp = 4.dp,
    animateWave: Boolean = true,
) {
    val reducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val clampedProgressState = animateFloatAsState(
        targetValue = progress.coerceIn(0.02f, 1f),
        animationSpec = if (reducedMotion) snap() else expressiveDefaultSpatial(),
        label = "expressive_wavy_progress",
    )
    val wavePhaseState: State<Float>? = if (reducedMotion || !animateWave) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "expressive_wavy_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_150, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wave_phase_rad",
        )
    }
    val wavePath = remember { Path() }
    val waveStroke = remember(density, strokeWidth) {
        Stroke(
            width = with(density) { strokeWidth.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val drawContent: DrawScope.() -> Unit = {
            val clampedProgress = clampedProgressState.value
            val wavePhase = wavePhaseState?.value ?: 0f
            val strokePx = waveStroke.width
            val halfStroke = strokePx * 0.5f
            val centerY = size.height * 0.5f
            val usableWidth = (size.width - strokePx).coerceAtLeast(1f)
            val activeEndX = halfStroke + usableWidth * clampedProgress
            val gapPx = 6.dp.toPx()

            // 1. Calm flat track for remaining portion + signature M3 Expressive end-stop dot
            val trackStartX = (activeEndX + gapPx).coerceAtMost(size.width - halfStroke)
            if (trackStartX < size.width - halfStroke - 2f) {
                drawLine(
                    color = trackColor,
                    start = Offset(trackStartX, centerY),
                    end = Offset(size.width - halfStroke, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = activeColor,
                    radius = strokePx * 0.42f,
                    center = Offset(size.width - halfStroke, centerY),
                )
            }

            // 2. Active sinusoidal wave
            val wavelengthPx = wavelength.toPx().coerceAtLeast(8f)
            val maxAmpPx = min(amplitude.toPx(), (size.height - strokePx) * 0.48f).coerceAtLeast(0f)
            val activeSpan = (activeEndX - halfStroke).coerceAtLeast(0f)
            val ampScale = if (clampedProgress > 0.96f) ((1f - clampedProgress) / 0.04f).coerceIn(0f, 1f) else 1f
            val effectiveAmp = maxAmpPx * ampScale

            if (activeSpan > 1f) {
                wavePath.reset()
                val stepPx = 2.dp.toPx().coerceAtLeast(1.5f)
                var x = 0f
                var first = true
                while (x <= activeSpan) {
                    val edgeTaper = min(1f, min(x / 8f, (activeSpan - x) / 8f)).coerceIn(0f, 1f)
                    val angle = (x / wavelengthPx) * (2.0 * PI) - wavePhase
                    val y = centerY + (sin(angle) * effectiveAmp * edgeTaper).toFloat()
                    if (first) {
                        wavePath.moveTo(halfStroke + x, y)
                        first = false
                    } else {
                        wavePath.lineTo(halfStroke + x, y)
                    }
                    x += stepPx
                }
                wavePath.lineTo(activeEndX, centerY)
                drawPath(
                    path = wavePath,
                    color = activeColor,
                    style = waveStroke,
                )
            }
        }

        if (layoutDirection == LayoutDirection.Rtl) {
            scale(scaleX = -1f, scaleY = 1f) {
                drawContent()
            }
        } else {
            drawContent()
        }
    }
}

/**
 * Signature Material 3 Expressive Grouped List Card Shape:
 * Outer corners of a stacked group are deeply rounded (24dp), while adjoining inner
 * corners nest tightly (6dp) to create the iconic Android 16 segmented list look.
 */
fun expressiveGroupedShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
): RoundedCornerShape {
    if (count <= 1) return RoundedCornerShape(outerRadius)
    val top = if (index == 0) outerRadius else innerRadius
    val bottom = if (index == count - 1) outerRadius else innerRadius
    return RoundedCornerShape(
        topStart = top,
        topEnd = top,
        bottomStart = bottom,
        bottomEnd = bottom,
    )
}

/**
 * Signature Material 3 Expressive Wavy Circular Progress Ring reading progress from a lambda
 * exclusively inside the [Canvas] draw phase (zero recompositions when driven by an Animatable).
 */
@Composable
fun ExpressiveWavyRingProgress(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
    strokeWidth: Dp = 3.dp,
    amplitude: Dp = 1.6.dp,
    waveCycles: Int = 10,
    animateWave: Boolean = true,
) {
    val reducedMotion = LocalToBusReducedMotion.current
    val density = LocalDensity.current
    val wavePhaseState: State<Float>? = if (reducedMotion || !animateWave) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "expressive_wavy_ring_phase")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wavy_ring_phase_rad",
        )
    }
    val wavePath = remember { Path() }
    val activeStroke = remember(density, strokeWidth) {
        Stroke(
            width = with(density) { strokeWidth.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val trackStroke = remember(density, strokeWidth) {
        Stroke(width = with(density) { strokeWidth.toPx() } * 0.78f)
    }

    Canvas(modifier = modifier) {
        val clampedProgress = progressProvider().coerceIn(0f, 1f)
        val wavePhase = wavePhaseState?.value ?: 0f
        val strokePx = activeStroke.width
        val ampPx = amplitude.toPx()
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val baseRadius = (min(size.width, size.height) * 0.5f - strokePx * 0.5f - ampPx).coerceAtLeast(2f)

        // Subtle circular track
        drawCircle(
            color = trackColor,
            radius = baseRadius,
            center = Offset(cx, cy),
            style = trackStroke,
        )

        val sweepRad = (clampedProgress * 2.0 * PI).coerceIn(0.0, 2.0 * PI)
        if (sweepRad > 0.04) {
            wavePath.reset()
            val startAngle = -PI * 0.5
            val segments = (sweepRad * 24.0).toInt().coerceIn(16, 144)
            val step = sweepRad / segments
            for (i in 0..segments) {
                val frac = i.toFloat() / segments.toFloat()
                val theta = startAngle + i * step
                val taper = if (clampedProgress > 0.98f) {
                    1f
                } else {
                    min(1f, min(frac / 0.12f, (1f - frac) / 0.12f)).coerceIn(0f, 1f)
                }
                val r = baseRadius + (sin(theta * waveCycles - wavePhase) * ampPx * taper).toFloat()
                val x = cx + (r * cos(theta)).toFloat()
                val y = cy + (r * sin(theta)).toFloat()
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            drawPath(
                path = wavePath,
                color = activeColor,
                style = activeStroke,
            )
        }
    }
}

/**
 * Convenience overload for static/discrete progress values with smooth spatial spring transitions.
 */
@Composable
fun ExpressiveWavyRingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
    strokeWidth: Dp = 3.dp,
    amplitude: Dp = 1.6.dp,
    waveCycles: Int = 10,
    animateWave: Boolean = true,
) {
    val reducedMotion = LocalToBusReducedMotion.current
    val animatedProgressState = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) snap() else expressiveDefaultSpatial(),
        label = "expressive_wavy_ring_progress",
    )
    ExpressiveWavyRingProgress(
        progressProvider = { animatedProgressState.value },
        modifier = modifier,
        activeColor = activeColor,
        trackColor = trackColor,
        strokeWidth = strokeWidth,
        amplitude = amplitude,
        waveCycles = waveCycles,
        animateWave = animateWave,
    )
}

/**
 * Playful Material 3 Expressive organic container medallion (Cookie, Clover, SoftBurst, Squircle)
 * that performs a joyful elastic spring pop & spin burst whenever [animateKey] changes.
 */
@Composable
fun ExpressiveOrganicBadge(
    shape: Shape,
    containerColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    animateKey: Any? = null,
    restingRotationDegrees: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    val reducedMotion = LocalToBusReducedMotion.current
    val popScale = remember { Animatable(1f) }
    val spinOffset = remember { Animatable(0f) }

    LaunchedEffect(animateKey, reducedMotion) {
        if (animateKey != null && !reducedMotion) {
            popScale.snapTo(0.76f)
            spinOffset.snapTo(-28f)
            launch {
                popScale.animateTo(1f, animationSpec = ExpressiveMotion.fastSpatial())
            }
            launch {
                spinOffset.animateTo(0f, animationSpec = ExpressiveMotion.defaultSpatial())
            }
        } else {
            popScale.snapTo(1f)
            spinOffset.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = popScale.value
                scaleX = s
                scaleY = s
                rotationZ = restingRotationDegrees + spinOffset.value
            }
            .background(containerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        // Counter-rotate inner content so text/icon stays crisp and upright!
        Box(
            modifier = Modifier.graphicsLayer {
                rotationZ = -(restingRotationDegrees + spinOffset.value)
            },
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}
