package com.tobus.ui.map.maplibre

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Surface
import android.view.View
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import com.tobus.ui.state.UserLocationState
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

private const val CONE_IMAGE = "tobus-user-heading-cone"
private const val PULSES = 3
private const val PULSE_MS = 1_900L
private const val HEADING_EVERY_MS = 100L
private const val HEADING_STEP_DEG = 3f

/** The phone's own estimate of its compass error: past this the cone would point at the wrong street, and it is not drawn. */
private const val MAX_HEADING_ERROR_RAD = 0.61f

/** Where the phone looks, as a cone under the blue dot. Born hidden: only [UserHaloAndHeading] shows it, once the compass is sure. */
internal fun installUserHeadingLayer(style: Style, density: Float, isDarkBasemap: Boolean) {
    if (style.getLayer(MapLibreTransitIds.USER_HEADING_LAYER) != null) return
    style.addImage(CONE_IMAGE, coneBitmap(density, if (isDarkBasemap) 0x7DD3FC else 0x0284C7))
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.USER_HEADING_LAYER, MapLibreTransitIds.USER_SOURCE).withProperties(
            PropertyFactory.iconImage(CONE_IMAGE),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconOpacity(0f),
        ),
    )
}

/** 60 degrees wide, pointing up, its tip in the middle of the image so that it turns around the dot. */
private fun coneBitmap(density: Float, rgb: Int): Bitmap {
    val size = (88 * density).toInt().coerceAtLeast(1)
    val middle = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(middle, middle, middle, intArrayOf(rgb or 0xD9000000.toInt(), rgb), floatArrayOf(0.15f, 1f), Shader.TileMode.CLAMP)
    }
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawArc(0f, 0f, size.toFloat(), size.toFloat(), -120f, 60f, true, paint)
    }
}

/**
 * The halo around the user's dot, and where the phone looks. The halo beats a few times, to be found, and then rests: it used to
 * redraw the whole map 24 times a second for as long as the position was on. The compass is read only while the map is in front with
 * the position on, and the map is touched only when the phone has really turned.
 */
@Composable
internal fun UserHaloAndHeading(
    style: Style?,
    styleReadyTick: Int,
    userLocation: UserLocationState?,
    isForegroundActive: Boolean,
    isReducedMotion: Boolean,
    isMapAlive: () -> Boolean,
) {
    val isShown = userLocation != null && isForegroundActive
    fun canDraw() = style != null && isMapAlive() && style.isFullyLoaded

    LaunchedEffect(style, styleReadyTick, isShown, isReducedMotion) {
        if (!isShown || !canDraw()) return@LaunchedEffect
        val halo = runCatching { style?.getLayerAs<CircleLayer>(MapLibreTransitIds.USER_PULSE_LAYER) }.getOrNull() ?: return@LaunchedEffect
        fun draw(radius: Float, alpha: Float) = runCatching {
            halo.setProperties(PropertyFactory.circleRadius(radius), PropertyFactory.circleOpacity(alpha))
        }
        val startMs = SystemClock.uptimeMillis()
        while (!isReducedMotion && isActive && canDraw()) {
            val elapsed = SystemClock.uptimeMillis() - startMs
            if (elapsed >= PULSES * PULSE_MS) break
            val eased = LinearOutSlowInEasing.transform((elapsed % PULSE_MS).toFloat() / PULSE_MS)
            draw(10f + eased * 16f, (1f - eased) * 0.34f)
            delay(42L)
        }
        if (canDraw()) draw(14f, 0.22f)
    }

    val view = LocalView.current
    DisposableEffect(style, styleReadyTick, isShown) {
        val sensors = view.context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val compass = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (!isShown || style == null || userLocation == null || sensors == null || compass == null) return@DisposableEffect onDispose {}
        fun show(heading: Float?) {
            if (!canDraw()) return
            runCatching {
                style.getLayerAs<SymbolLayer>(MapLibreTransitIds.USER_HEADING_LAYER)?.setProperties(
                    PropertyFactory.iconOpacity(if (heading == null) 0f else 1f),
                    PropertyFactory.iconRotate(heading ?: 0f),
                )
            }
        }
        // The compass points at the magnetic north, about 4 degrees away from the map's in Turin
        val declination = GeomagneticField(userLocation.lat.toFloat(), userLocation.lon.toFloat(), 240f, System.currentTimeMillis()).declination
        val listener = HeadingListener(view, declination, ::show)
        sensors.registerListener(listener, compass, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            sensors.unregisterListener(listener)
            show(null)
        }
    }
}

private class HeadingListener(
    private val view: View,
    private val declination: Float,
    private val onHeading: (Float?) -> Unit,
) : SensorEventListener {
    private val matrix = FloatArray(9)
    private var isTrusted = true
    private var smooth: Float? = null
    private var shown: Float? = null
    private var shownAtMs = 0L

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        isTrusted = accuracy != SensorManager.SENSOR_STATUS_UNRELIABLE && accuracy != SensorManager.SENSOR_STATUS_ACCURACY_LOW
    }

    override fun onSensorChanged(event: SensorEvent) {
        val error = event.values.getOrNull(4) ?: -1f
        if (!isTrusted || error > MAX_HEADING_ERROR_RAD) {
            if (shown != null) onHeading(null)
            shown = null
            smooth = null
            return
        }
        SensorManager.getRotationMatrixFromVector(matrix, event.values.copyOf(4))
        val seen = headingOf(matrix, view.display?.rotation ?: Surface.ROTATION_0) ?: return
        val next = smooth?.let { turnedTowards(it, seen + declination, 0.25f) } ?: ((seen + declination + 360f) % 360f)
        smooth = next
        val now = SystemClock.uptimeMillis()
        val last = shown
        if (last != null && (now - shownAtMs < HEADING_EVERY_MS || abs(turnBetween(last, next)) < HEADING_STEP_DEG)) return
        shown = next
        shownAtMs = now
        onHeading(next)
    }
}

/**
 * Degrees from north of where the user looks, or null when the phone gives no direction. The top of the screen and the back of the
 * phone are added together: lying flat only the first is horizontal, held upright only the second, and in between they agree.
 * [matrix] is the 3x3 one of [SensorManager.getRotationMatrixFromVector], device to world (east, north, up).
 */
internal fun headingOf(matrix: FloatArray, displayRotation: Int): Float? {
    // The side of the phone that is now at the top of the screen
    val (column, sign) = when (displayRotation) {
        Surface.ROTATION_90 -> 0 to 1f
        Surface.ROTATION_180 -> 1 to -1f
        Surface.ROTATION_270 -> 0 to -1f
        else -> 1 to 1f
    }
    val east = sign * matrix[column] - matrix[2]
    val north = sign * matrix[3 + column] - matrix[5]
    if (hypot(east, north) < 0.2f) return null
    return ((Math.toDegrees(atan2(east, north).toDouble()).toFloat()) + 360f) % 360f
}

/** From [from] to [to] by the shorter way, between -180 and 180. */
internal fun turnBetween(from: Float, to: Float): Float = (((to - from) % 360f) + 540f) % 360f - 180f

internal fun turnedTowards(from: Float, to: Float, share: Float): Float = (from + turnBetween(from, to) * share + 360f) % 360f
