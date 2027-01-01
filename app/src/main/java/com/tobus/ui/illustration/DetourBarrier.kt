package com.tobus.ui.illustration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Degrees the barrier leans when pulled as far as it goes. */
private const val MAX_LEAN = 13f

/**
 * Whether a notice gets the [DetourBarrier]: a detour in force now, on a line the reader follows. On every detour of
 * the network it would be noise, and on an old notice that may be over it would say too much.
 */
internal fun showsDetourBarrier(category: ServiceAlertCategory, isActiveNow: Boolean, isFollowedLine: Boolean, isOldNotice: Boolean): Boolean =
    category == ServiceAlertCategory.DISRUPTION && isActiveNow && isFollowedLine && !isOldNotice

/**
 * Small roadworks barrier with its lamp, on the notices of [showsDetourBarrier]. The lamp flashes when the notice opens
 * and each time [flashKey] changes, then stays lit: at rest it costs no frames. Pulled sideways it leans and springs
 * back. Taps go through to the card, and TalkBack skips it: the card already says "Deviazione".
 */
@Composable
internal fun DetourBarrier(accent: Color, flashKey: Any, modifier: Modifier = Modifier) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val palette = rememberMiniaturePalette(accent)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lamp = remember { Animatable(1f) }
    val lean = remember { Animatable(0f) }

    LaunchedEffect(flashKey, isReducedMotion) {
        if (isReducedMotion) {
            lamp.snapTo(1f)
            return@LaunchedEffect
        }
        launch { lean.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 260f), initialVelocity = 70f) }
        lamp.animateTo(
            1f,
            keyframes {
                durationMillis = 1900
                for (flash in 0 until 3) {
                    0.1f at flash * 600 using FastOutSlowInEasing
                    1f at flash * 600 + 260
                    1f at flash * 600 + 380
                }
            },
        )
    }

    Spacer(
        modifier = modifier
            .size(width = 56.dp, height = 44.dp)
            .clearAndSetSemantics { testTag = "detour_barrier" }
            .pointerInput(isReducedMotion) {
                if (isReducedMotion) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var pulled = 0f
                    var creak = 0
                    fun pull(by: Float) {
                        pulled += by
                        val tension = leadRoadPull(pulled / 60.dp.toPx())
                        scope.launch { lean.snapTo(tension * MAX_LEAN) }
                        val bucket = (abs(tension) * 5f).toInt()
                        if (bucket > creak) performResistanceCreakHaptic(view, abs(tension))
                        creak = bucket
                    }
                    val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        pull(over)
                    } ?: return@awaitEachGesture
                    horizontalDrag(first.id) { change ->
                        val by = change.position.x - change.previousPosition.x
                        change.consume()
                        pull(by)
                    }
                    val tension = abs(leadRoadPull(pulled / 60.dp.toPx()))
                    if (tension > 0.2f) performRubberSnapBackHaptic(view, tension)
                    scope.launch { lean.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 300f)) }
                }
            }
            .drawWithCache {
                val drawBarrier = detourBarrierDrawing(1.dp.toPx(), palette)
                onDrawBehind { drawBarrier(lamp.value, lean.value) }
            },
    )
}

/**
 * The barrier alone, 56 x 44 units of [u] pixels, for a given light of its lamp and lean in degrees. The alerts widget
 * draws the same one, see `WidgetMiniatures`.
 */
internal fun detourBarrierDrawing(u: Float, palette: IsoVehiclePalette): DrawScope.(light: Float, lean: Float) -> Unit {
    val upper = BarrierBoard(u, top = 13f, height = 8.4f)
    val lower = BarrierBoard(u, top = 25f, height = 5.4f)
    val lampAt = Offset(42f * u, 7.2f * u)
    val glow = Brush.radialGradient(
        listOf(LAMP.copy(alpha = 0.60f), LAMP.copy(alpha = 0f)),
        center = lampAt,
        radius = 11f * u,
    )
    return { light, lean ->
        drawOval(palette.contactShadowColor, Offset(4f * u, 38.4f * u), Size(48f * u, 4.6f * u))
        rotate(lean, Offset(27f * u, 41f * u)) {
            for (x in listOf(11f, 42f)) leg(u, x, palette)
            lower.draw(this, palette)
            upper.draw(this, palette)
            // Lamp: foot, glass, and the light around it
            drawLine(palette.flankBottom, lampAt + Offset(0f, 5.4f * u), lampAt + Offset(0f, 3f * u), 4.4f * u)
            drawCircle(palette.flankBottom, 4.4f * u, lampAt)
            drawCircle(LAMP, 3.5f * u, lampAt, alpha = 0.35f + 0.65f * light)
            drawCircle(Color.White, 1.1f * u, lampAt - Offset(1.1f * u, 1.2f * u), alpha = 0.35f + 0.5f * light)
            drawCircle(glow, 11f * u, lampAt, alpha = light)
        }
    }
}

private val LAMP = Color(0xFFFFB300)
private val BOARD = Color(0xFFF6F3EE)

/** Signal orange in every theme: the accent of a light one is dark to be read as text, and made the barrier brown. */
private val STRIPE = Color(0xFFF97316)

/** Front and back leg of the trestle, open like an A seen a little from the side. */
private fun DrawScope.leg(u: Float, x: Float, palette: IsoVehiclePalette) {
    drawLine(palette.flankBottom, Offset((x + 2.8f) * u, 13f * u), Offset((x + 6f) * u, 37.6f * u), 2.2f * u, StrokeCap.Round)
    drawLine(palette.roofFront, Offset(x * u, 14.5f * u), Offset((x - 2.4f) * u, 40f * u), 2.6f * u, StrokeCap.Round)
    drawLine(palette.ridgeCatchlight, Offset((x - 0.8f) * u, 15f * u), Offset((x - 3f) * u, 39f * u), 0.6f * u)
}

/** Striped board with its thickness above and on the right. Shapes are built once for each size, not for each frame. */
private class BarrierBoard(private val u: Float, private val top: Float, private val height: Float) {
    private fun shape(corner: Float, vararg xy: Float): Path =
        buildRoundedIsoPolyPath((xy.indices step 2).map { Offset(xy[it] * u, xy[it + 1] * u) }, corner * u)

    private val bottom = top + height
    private val front = shape(1.1f, 3f, top, 48f, top, 48f, bottom, 3f, bottom)
    private val upperEdge = shape(0.5f, 3.4f, top, 6f, top - 2f, 50.6f, top - 2f, 48f, top)
    private val sideEdge = shape(0.5f, 48f, top + 0.2f, 50.6f, top - 1.8f, 50.6f, bottom - 2f, 48f, bottom)
    private val stripes = Path().apply {
        val slant = height * 0.8f
        var x = -2f
        while (x < 50f) {
            moveTo(x * u, bottom * u)
            lineTo((x + slant) * u, top * u)
            lineTo((x + slant + 6f) * u, top * u)
            lineTo((x + 6f) * u, bottom * u)
            close()
            x += 12f
        }
    }

    fun draw(scope: DrawScope, palette: IsoVehiclePalette) = with(scope) {
        drawPath(sideEdge, palette.flankBottom)
        drawPath(upperEdge, palette.ridgeCatchlight)
        drawPath(front, BOARD)
        clipPath(front) { drawPath(stripes, STRIPE) }
    }
}
