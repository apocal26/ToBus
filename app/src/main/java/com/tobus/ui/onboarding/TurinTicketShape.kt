// Boarding-pass ticket notch outline, continuous angle parallax math, and zero-permission device tilt sensor tracker.
package com.tobus.ui.onboarding

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.sqrt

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

/** Before Android 10 a layer can be cut, and can cast a shadow, only with a convex outline. */
internal fun canCutNotches(sdk: Int): Boolean = sdk >= Build.VERSION_CODES.Q

/**
 * Cuts along [shape], notches included. With `clip` the whole ticket was missing on a Huawei with Android 8 (01/01/2027): there
 * the cut is made while drawing.
 */
internal fun Modifier.clipNotched(shape: Shape): Modifier = if (canCutNotches(Build.VERSION.SDK_INT)) {
    clip(shape)
} else {
    drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
    }
}

/** The shadow of a ticket: on the phones that cannot cast one with notches it is that of a plain card with the same corners. */
internal fun Modifier.ticketShadow(elevation: Dp, shape: Shape, ambientColor: Color, spotColor: Color): Modifier =
    if (canCutNotches(Build.VERSION.SDK_INT)) {
        shadow(elevation = elevation, shape = shape, ambientColor = ambientColor, spotColor = spotColor)
    } else {
        shadow(elevation = elevation, shape = RoundedCornerShape(24.dp), clip = false, ambientColor = ambientColor, spotColor = spotColor)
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
