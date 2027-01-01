package com.tobus.ui.arrivalalerts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import com.tobus.ui.illustration.leadRoadPull
import com.tobus.ui.illustration.rememberMiniaturePalette
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

private const val DAY_MINUTES = 1440

/** The hand jumps from mark to mark, like in a station. */
internal const val CLOCK_STEP_MINUTES = 5

/**
 * [window] moved so that it starts at the mark nearest to [rawStart], the minute under the finger. It keeps its length
 * and stays inside the day; until the finger is nearer to another mark it is not touched, even if it starts at 12:47.
 */
internal fun windowTurnedTo(window: TimeWindow, rawStart: Float): TimeWindow {
    if (abs(rawStart - window.startMinuteOfDay) < CLOCK_STEP_MINUTES / 2f) return window
    val length = window.durationMinutes()
    val mark = (rawStart / CLOCK_STEP_MINUTES).roundToInt() * CLOCK_STEP_MINUTES
    val start = mark.coerceIn(0, (DAY_MINUTES - length).coerceAtLeast(0))
    return TimeWindow(start, start + length)
}

/** Degrees from [from] to [to] (radians) by the shorter way round. */
internal fun turnDegrees(from: Double, to: Double): Float {
    val delta = Math.toDegrees(to - from)
    return ((delta + 540.0) % 360.0 - 180.0).toFloat()
}

/**
 * A station clock with the chosen time window in colour: the hands mark its start and the slice is what the minute hand
 * will cover. A window longer than an hour also shows the slice of the hour hand, inside.
 *
 * Turning the minute hand moves the window, five minutes at a time. It answers only to a finger that starts sideways, so
 * scrolling the editor over it never changes an alert. The two fields beside it stay the plain way to choose, also for
 * TalkBack: this drawing says nothing to it. At rest it costs no frames.
 */
@Composable
internal fun AlertWindowClock(
    window: TimeWindow,
    onMove: (TimeWindow) -> Unit,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val redInk = ToBusThemeTokens.redInk
    val palette = rememberMiniaturePalette(accent)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentWindow by rememberUpdatedState(window)
    val currentOnMove by rememberUpdatedState(onMove)

    val start = remember { Animatable(window.startMinuteOfDay.toFloat()) }
    val length = remember { Animatable(window.durationMinutes().toFloat()) }
    val sway = remember { Animatable(0f) }
    val seconds = remember { Animatable(0f) }

    LaunchedEffect(window, isReducedMotion) {
        val toStart = window.startMinuteOfDay.toFloat()
        val toLength = window.durationMinutes().toFloat()
        if (isReducedMotion) {
            start.snapTo(toStart)
            length.snapTo(toLength)
            return@LaunchedEffect
        }
        launch { length.animateTo(toLength, spring(dampingRatio = 0.6f, stiffness = 260f)) }
        if (abs(toStart - start.value) > 45f) {
            // Chosen from the field, hours away: the hands run there instead of jumping
            start.animateTo(toStart, tween(900, easing = FastOutSlowInEasing))
        } else {
            start.animateTo(toStart, spring(dampingRatio = 0.42f, stiffness = 620f))
        }
    }

    val face = if (isExpressive) listOf(cs.surfaceContainerLowest, cs.surfaceContainerLowest) else listOf(Color(0xFF1B2433), Color(0xFF0D131D))
    val ink = if (isExpressive) cs.onSurface else Color(0xFFEFF3F8)

    Spacer(
        modifier = modifier
            .size(116.dp)
            .clearAndSetSemantics { testTag = "editor_window_clock" }
            .pointerInput(isReducedMotion) {
                detectTapGestures {
                    // It is only a clock: it swings and the red hand makes its turn
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    if (isReducedMotion) return@detectTapGestures
                    scope.launch { sway.animateTo(0f, spring(dampingRatio = 0.16f, stiffness = 120f), initialVelocity = 55f) }
                    scope.launch {
                        seconds.snapTo(0f)
                        seconds.animateTo(360f, tween(1300, easing = FastOutSlowInEasing))
                        seconds.snapTo(0f)
                    }
                }
            }
            .pointerInput(isReducedMotion) {
                val center = Offset(size.width / 2f, CENTER_Y.toPx())
                fun angleOf(p: Offset) = atan2((p.y - center.y).toDouble(), (p.x - center.x).toDouble())
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    var angle = angleOf(first.position)
                    var raw = currentWindow.startMinuteOfDay.toFloat()
                    var asked = currentWindow
                    var creak = 0
                    var tension = 0f
                    drag(first.id) { change ->
                        change.consume()
                        val p = change.position - center
                        // Near the centre a hair of movement is half a turn
                        if (hypot(p.x, p.y) < 10.dp.toPx()) {
                            angle = angleOf(change.position)
                            return@drag
                        }
                        val next = angleOf(change.position)
                        raw += turnDegrees(angle, next) / 6f
                        angle = next
                        val latest = (DAY_MINUTES - asked.durationMinutes()).toFloat()
                        val inside = raw.coerceIn(0f, latest)
                        // Past midnight there is no more day: the whole clock is pulled round, and springs back
                        tension = leadRoadPull((raw - inside) / 45f)
                        if (abs(raw - inside) > 60f) raw = inside + (if (raw > inside) 60f else -60f)
                        if (!isReducedMotion) scope.launch { sway.snapTo(tension * 14f) }
                        val bucket = (abs(tension) * 5.5f).toInt()
                        if (bucket > creak && abs(tension) > 0.18f) performResistanceCreakHaptic(view, abs(tension))
                        creak = bucket
                        val moved = windowTurnedTo(asked, inside)
                        if (moved != asked) {
                            asked = moved
                            performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                            currentOnMove(moved)
                        }
                    }
                    if (abs(tension) > 0.14f) performRubberSnapBackHaptic(view, abs(tension))
                    scope.launch {
                        if (isReducedMotion) sway.snapTo(0f) else sway.animateTo(0f, spring(dampingRatio = 0.26f, stiffness = 260f))
                    }
                }
            }
            .drawWithCache {
                val u = 1.dp.toPx()
                val center = Offset(size.width / 2f, CENTER_Y.toPx())
                val radius = 50f * u
                val faceBrush = Brush.verticalGradient(face, startY = center.y - radius, endY = center.y + radius)
                val rimBrush = Brush.linearGradient(
                    listOf(palette.ridgeCatchlight, palette.roofFront, palette.flankBottom),
                    start = center - Offset(radius, radius),
                    end = center + Offset(radius, radius),
                )
                onDrawBehind {
                    val from = start.value
                    val span = length.value
                    val hanger = Offset(center.x, 0f)
                    drawLine(palette.flankBottom, hanger + Offset(-15f * u, 1.6f * u), hanger + Offset(15f * u, 1.6f * u), 3.2f * u, StrokeCap.Round)
                    rotate(sway.value, hanger) {
                        for (x in listOf(-7f, 7f)) {
                            drawLine(palette.flankBottom, hanger + Offset(x * u, 2f * u), hanger + Offset(x * u, 16f * u), 2.4f * u)
                            drawLine(palette.ridgeCatchlight, hanger + Offset((x - 0.5f) * u, 3f * u), hanger + Offset((x - 0.5f) * u, 14f * u), 0.6f * u)
                        }
                        // Case with its thickness on the right, as on the stop sign
                        drawCircle(palette.flankBottom, radius, center + Offset(3f * u, 1.4f * u))
                        drawCircle(rimBrush, radius, center)
                        drawCircle(faceBrush, radius - 3.6f * u, center)

                        val ring = radius - 9f * u
                        val box = Size(ring * 2f, ring * 2f)
                        drawCircle(accent, ring, center, alpha = 0.12f, style = Stroke(7f * u))
                        drawArc(accent, from * 6f - 90f, (span * 6f).coerceIn(0f, 360f), false, center - Offset(ring, ring), box, style = Stroke(7f * u))
                        if (span > 60f) {
                            val inner = 23f * u
                            drawArc(accent, from * 0.5f - 90f, (span * 0.5f).coerceAtMost(360f), true, center - Offset(inner, inner), Size(inner * 2f, inner * 2f), alpha = 0.30f)
                        }
                        for (i in 0 until 12) {
                            val isQuarter = i % 3 == 0
                            hand(center, i * 30f, 31.5f * u, (if (isQuarter) 26f else 28.5f) * u, (if (isQuarter) 2.4f else 1.3f) * u, ink.copy(alpha = if (isQuarter) 0.95f else 0.6f))
                        }
                        hand(center, from * 0.5f, 17f * u, -4f * u, 3.8f * u, ink)
                        hand(center, from * 6f, 35f * u, -6f * u, 2.8f * u, ink)
                        hand(center, seconds.value, 28f * u, -8f * u, 1.1f * u, redInk)
                        drawCircle(redInk, 2.4f * u, center)
                    }
                }
            },
    )
}

/** The clock hangs from its bracket: the centre is a little lower than the middle. */
private val CENTER_Y = 63.dp

private fun DrawScope.hand(center: Offset, degrees: Float, tip: Float, tail: Float, width: Float, color: Color) {
    val a = (degrees - 90f) * PI.toFloat() / 180f
    val way = Offset(cos(a), sin(a))
    drawLine(color, center + way * tail, center + way * tip, width, StrokeCap.Round)
}
