package com.tobus.ui.linepicker

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import kotlin.math.abs
import kotlinx.coroutines.launch

/** A finger scrolling the list always drifts a little: sideways has to be clearly what it is doing. */
private const val SIDEWAYS_RATIO = 2f
private const val SWIPE_SHARE = 0.28f

/** True when [dx] is a sideways movement and not a crooked scroll. */
internal fun isSideways(dx: Float, dy: Float, startPx: Float): Boolean = abs(dx) > startPx && abs(dx) > abs(dy) * SIDEWAYS_RATIO

/** The tab a swipe of [dx] leads to, or null where there is none on that side. To the left comes what is on the right, as with pages. */
internal fun tabBeside(tab: PickerTab, dx: Float): PickerTab? = when {
    dx < 0f && tab == PickerTab.LINES -> PickerTab.STOPS
    dx > 0f && tab == PickerTab.STOPS -> PickerTab.LINES
    else -> null
}

/**
 * Lines and stops changed by swiping the list, without reaching for the top of the pop-up (asked on 01/01/2027: "it must be
 * deliberate"). So: clearly sideways, for over a quarter of the width, and decided only when the finger leaves, so that going back
 * undoes it. The list follows a little and a tick says when it is enough. Rows that scroll sideways on their own come first, and a
 * finger starting at the edge is Android's "back".
 */
@Composable
internal fun Modifier.swipeBetweenTabs(tab: PickerTab, isEnabled: Boolean, onSwipe: (PickerTab) -> Unit): Modifier {
    if (!isEnabled) return this
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
    val latestTab by rememberUpdatedState(tab)
    val latestOnSwipe by rememberUpdatedState(onSwipe)
    val pull = remember { Animatable(0f) }
    return this
        .graphicsLayer { translationX = pull.value }
        .pointerInput(isReducedMotion) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val edge = 24.dp.toPx()
                if (down.position.x < edge || down.position.x > size.width - edge) return@awaitEachGesture
                val needed = minOf(size.width * SWIPE_SHARE, 130.dp.toPx())
                var isOurs = false
                var isEnough = false
                var dx = 0f
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!isOurs && (change.isConsumed || event.changes.size > 1)) return@awaitEachGesture
                    dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (!isOurs) {
                        // Once it has gone up or down it is a scroll, even if it turns sideways later
                        if (abs(dy) > viewConfiguration.touchSlop && !isSideways(dx, dy, 0f)) return@awaitEachGesture
                        isOurs = isSideways(dx, dy, viewConfiguration.touchSlop * 1.5f)
                    }
                    if (!change.pressed) break
                    if (!isOurs) continue
                    change.consume()
                    val next = tabBeside(latestTab, dx)
                    val nowEnough = next != null && abs(dx) >= needed
                    if (nowEnough != isEnough) {
                        isEnough = nowEnough
                        performLightHaptic(view, LightHapticKind.WHEEL_TICK)
                    }
                    if (!isReducedMotion) scope.launch { pull.snapTo(dx * if (next == null) 0.06f else 0.3f) }
                }
                if (!isOurs) return@awaitEachGesture
                if (isEnough) tabBeside(latestTab, dx)?.let(latestOnSwipe)
                scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 420f)) }
            }
        }
}
