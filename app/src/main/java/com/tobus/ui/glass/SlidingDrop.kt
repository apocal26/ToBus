package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The drop that marks the chosen option in the bottom bar, in the rail of tablets and in every selector. A tap sends it there; a
 * finger can also take it and drag it: it stretches with the speed, ticks over each option, is squeezed against the ends and is
 * chosen where it is let go. Everything happens while drawing: nothing is composed again until the option under the finger changes.
 */

/** Start and end of the drop along the track, in options: 0..1 is the first. Never outside the track, so at the ends it is squeezed. */
internal fun dropSpan(front: Float, back: Float, count: Int): ClosedFloatingPointRange<Float> {
    val start = minOf(front, back).coerceIn(0f, count - MIN_DROP)
    return start..(maxOf(front, back) + 1f).coerceIn(start + MIN_DROP, count.toFloat())
}

/** Where a finger at [raw] takes the drop: with it between the options, harder and harder past the first and the last. */
internal fun tamedDropPosition(raw: Float, count: Int): Float {
    val last = (count - 1).toFloat()
    fun tame(over: Float) = MAX_SQUEEZE * over / (over + 0.6f)
    return when {
        raw < 0f -> -tame(-raw)
        raw > last -> last + tame(raw - last)
        else -> raw
    }
}

/** The option chosen on release: a quick flick reaches the next one even if the finger did not get there. */
internal fun dropLanding(position: Float, speed: Float, count: Int): Int =
    (position + (speed * 0.10f).coerceIn(-0.6f, 0.6f)).roundToInt().coerceIn(0, count - 1)

private const val MIN_DROP = 0.5f
private const val MAX_SQUEEZE = 0.30f

internal class SlidingDropState(initial: Int, private val scope: CoroutineScope) {
    private val front = Animatable(initial.toFloat())
    private val back = Animatable(initial.toFloat())
    private val lift = Animatable(0f)
    private var raw = initial.toFloat()
    private var chosen by mutableIntStateOf(initial)

    /** Option under the finger, -1 when nobody holds the drop. */
    var heldIndex by mutableIntStateOf(-1)
        private set

    /** Let go here, and the owner of the choice has not answered yet. */
    private var landedIndex by mutableIntStateOf(-1)

    var isStill = false
    var count = 1

    /** The option to draw as chosen: labels change colour as the drop passes under them. */
    val shownIndex: Int
        get() = when {
            heldIndex >= 0 -> heldIndex
            landedIndex >= 0 -> landedIndex
            else -> chosen
        }

    val frontPosition get() = front.value
    val backPosition get() = back.value
    val liftNow get() = lift.value

    /** For the thumb of a switch, which has no width of its own to change: middle of the drop (0 off, 1 on) and how wide it is. */
    val thumbPosition get() = ((front.value + back.value) / 2f).coerceIn(0f, (count - 1).toFloat())
    val thumbWidth: Float
        get() {
            val past = maxOf(-front.value, front.value - (count - 1), 0f)
            return 1f + 0.30f * abs(front.value - back.value).coerceAtMost(1f) - 0.6f * past
        }

    suspend fun onChosen(index: Int) {
        chosen = index
        if (heldIndex >= 0) return
        // The choice may come back a few frames later through the view model: do not run back and forth meanwhile
        if (landedIndex >= 0 && landedIndex != index) delay(400)
        landedIndex = -1
        settle(index)
    }

    // Launched apart from the caller: a new movement takes over the speed of the one under way
    private fun move(to: Float, frontSpec: FiniteAnimationSpec<Float>, backSpec: FiniteAnimationSpec<Float>) {
        scope.launch { if (isStill) front.snapTo(to) else front.animateTo(to, frontSpec) }
        scope.launch { if (isStill) back.snapTo(to) else back.animateTo(to, backSpec) }
    }

    private fun settle(index: Int) = move(index.toFloat(), LEAD, TRAIL)

    fun take(view: View) {
        raw = front.value.coerceIn(0f, (count - 1).toFloat())
        heldIndex = raw.roundToInt()
        landedIndex = -1
        performLightHaptic(view, LightHapticKind.WHEEL_TICK)
        if (!isStill) scope.launch { lift.animateTo(1f, LEAD) }
    }

    fun drag(bySlots: Float, view: View) {
        if (heldIndex < 0) return
        val last = (count - 1).toFloat()
        val wasInside = raw in 0f..last
        raw += bySlots
        move(tamedDropPosition(raw, count), HELD_LEAD, HELD_TRAIL)
        val under = raw.roundToInt().coerceIn(0, count - 1)
        if (under != heldIndex) {
            heldIndex = under
            performLightHaptic(view, LightHapticKind.SWITCH_STOP)
        } else if (wasInside && raw !in 0f..last) {
            // Felt once, when it touches the end of the track
            performLightHaptic(view, LightHapticKind.TAP_SOFT)
        }
    }

    /** Returns the option to choose, null if it is the one chosen already. */
    fun release(speed: Float): Int? {
        if (heldIndex < 0) return null
        val landing = dropLanding(raw, speed, count)
        heldIndex = -1
        scope.launch { if (isStill) lift.snapTo(0f) else lift.animateTo(0f, LANDING) }
        settle(landing)
        if (landing == chosen) return null
        landedIndex = landing
        return landing
    }

    private companion object {
        // The front leaves first and the back catches up: the drop stretches on the way and closes on arrival
        val LEAD = spring<Float>(dampingRatio = 0.74f, stiffness = 620f)
        val TRAIL = spring<Float>(dampingRatio = 0.80f, stiffness = 290f)
        val HELD_LEAD = spring<Float>(dampingRatio = 1f, stiffness = 6000f)
        val HELD_TRAIL = spring<Float>(dampingRatio = 0.9f, stiffness = 420f)
        val LANDING = spring<Float>(dampingRatio = 0.45f, stiffness = 420f)
    }
}

@Composable
internal fun rememberSlidingDrop(selectedIndex: Int, count: Int): SlidingDropState {
    val scope = rememberCoroutineScope()
    val state = remember { SlidingDropState(selectedIndex, scope) }
    state.isStill = LocalToBusReducedMotion.current
    state.count = count
    LaunchedEffect(selectedIndex, state.heldIndex >= 0) { state.onChosen(selectedIndex) }
    return state
}

/** Lets a finger drag the drop along the track. Taps, and scrolling the page the other way, work as if this were not here. */
@Composable
internal fun Modifier.dragsTheDrop(
    state: SlidingDropState,
    stepPx: Float,
    orientation: Orientation = Orientation.Horizontal,
    enabled: Boolean = true,
    landingHaptic: (Int) -> LightHapticKind = { LightHapticKind.TAP_SOFT },
    onLand: (Int) -> Unit,
): Modifier {
    val view = LocalView.current
    val isMirrored = orientation == Orientation.Horizontal && LocalLayoutDirection.current == LayoutDirection.Rtl
    val step by rememberUpdatedState(stepPx.coerceAtLeast(1f))
    val land by rememberUpdatedState(onLand)
    return draggable(
        state = rememberDraggableState { delta -> state.drag(delta / step, view) },
        orientation = orientation,
        enabled = enabled && state.count > 1,
        reverseDirection = isMirrored,
        onDragStarted = { state.take(view) },
        onDragStopped = { velocity ->
            state.release(velocity / step)?.let {
                performLightHaptic(view, landingHaptic(it))
                land(it)
            }
        },
    )
}

/**
 * Draws the drop behind the options. [stepPx] is the distance between two options and [gapPx] the empty part of it.
 * [isLiquid] gives it a waist when it is long, like a drop about to split; without, it stays a pill.
 */
internal fun Modifier.slidingDrop(
    state: SlidingDropState,
    fills: List<Brush>,
    rim: Brush? = null,
    rimWidth: Dp = 1.dp,
    corner: Dp = 999.dp,
    stepPx: Float,
    gapPx: Float = 0f,
    orientation: Orientation = Orientation.Horizontal,
    isLiquid: Boolean = true,
): Modifier {
    val path = Path()
    return drawBehind {
        val isAcross = orientation == Orientation.Horizontal
        val span = dropSpan(state.frontPosition, state.backPosition, state.count)
        val stretch = abs(state.frontPosition - state.backPosition).coerceAtMost(1.5f)
        val lift = state.liftNow * 1.5.dp.toPx()
        // Longer means thinner: a drop keeps its volume
        val thin = (if (isLiquid) 0.09f else 0.04f) * stretch * (if (isAcross) size.height else size.width) / 2f
        val start = span.start * stepPx - lift
        val end = span.endInclusive * stepPx - gapPx + lift
        val across = thin - lift
        val left: Float
        val top: Float
        val right: Float
        val bottom: Float
        if (isAcross) {
            val isMirrored = layoutDirection == LayoutDirection.Rtl
            left = if (isMirrored) size.width - end else start
            right = if (isMirrored) start else size.width - end
            top = across
            bottom = across
        } else {
            left = across
            right = across
            top = start
            bottom = size.height - end
        }
        inset(left, top, right, bottom) {
            val radius = corner.toPx().coerceAtMost(size.minDimension / 2f)
            path.rewind()
            val waist = if (isLiquid && isAcross) size.height * 0.16f * ((stretch - 0.2f) / 0.8f).coerceIn(0f, 1f) else 0f
            if (waist < 0.5f) {
                path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius)))
            } else {
                val w = size.width
                val h = size.height
                path.moveTo(radius, 0f)
                path.quadraticTo(w / 2f, 2f * waist, w - radius, 0f)
                path.arcTo(androidx.compose.ui.geometry.Rect(w - 2f * radius, 0f, w, h), -90f, 180f, false)
                path.quadraticTo(w / 2f, h - 2f * waist, radius, h)
                path.arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, 2f * radius, h), 90f, 180f, false)
                path.close()
            }
            fills.forEach { drawPath(path, it) }
            if (rim != null) drawPath(path, rim, style = Stroke(rimWidth.toPx()))
        }
    }
}
