package com.tobus.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.illustration.leadRoadPull
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PAPER = Color(0xFFF6F1E4)
private val INK = Color(0xFF2B2620)
private val INK_SOFT = Color(0xFF6B6254)

/** Finger travel that tears the slip off, and distance between two teeth of the perforation. */
private val TEAR_AT = 76.dp
private val TOOTH = 7.dp

/** Part of the slip hidden under the pass: it comes out of there, and shows no gap while it is being pulled. */
private val UNDER_THE_PASS = 26.dp

/**
 * Paper slip that comes out from under the hidden pass with one of the [curiosities]. Pulled down it gives way one tooth at a time,
 * from the side of the finger, each tooth felt a little stronger than the last; past [TEAR_AT] it comes off and the next one is
 * printed. Let go before, it springs back. A tap tears it too, also for TalkBack.
 */
@Composable
internal fun PassCuriositySlip(curiosities: List<PassCuriosity>, haptics: OnboardingHaptics?, modifier: Modifier = Modifier) {
    if (curiosities.isEmpty()) return
    val isReducedMotion = LocalToBusReducedMotion.current
    val scope = rememberCoroutineScope()
    var index by rememberSaveable { mutableIntStateOf(0) }
    var isTearing by remember { mutableStateOf(false) }
    /** -1 the finger pulls at the left edge, 1 at the right one: the slip opens from there. */
    var side by remember { mutableFloatStateOf(0.6f) }
    val pull = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    val printed = remember { Animatable(if (isReducedMotion) 1f else 0f) }

    LaunchedEffect(Unit) {
        if (isReducedMotion) return@LaunchedEffect
        delay(620) // after the pass has landed
        haptics?.playTicketDispense()
        printed.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 170f))
    }

    fun tear() {
        if (isTearing) return
        isTearing = true
        scope.launch {
            haptics?.playPerforationZip()
            if (!isReducedMotion) {
                fall.animateTo(1f, tween(380, easing = FastOutLinearInEasing))
                printed.snapTo(0f)
            }
            index = (index + 1) % curiosities.size
            pull.snapTo(0f)
            fall.snapTo(0f)
            isTearing = false
            if (!isReducedMotion) {
                delay(90)
                haptics?.playTicketDispense()
                printed.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 170f))
            }
        }
    }

    val curiosity = curiosities[index % curiosities.size]
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier
            .semantics(mergeDescendants = true) {
                testTag = "secret_pass_slip"
                liveRegion = LiveRegionMode.Polite
                onClick(tr("Strappa e leggi un'altra curiosità", "Tear off and read another one")) { tear(); true }
            }
            .pointerInput(isReducedMotion) {
                val tearAt = TEAR_AT.toPx()
                val tooth = TOOTH.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (isTearing) return@awaitEachGesture
                    side = (down.position.x / size.width * 2f - 1f).coerceIn(-1f, 1f)
                    var pulled = 0f
                    var teeth = 0
                    fun pullBy(by: Float) {
                        pulled = (pulled + by).coerceAtLeast(0f)
                        scope.launch { pull.snapTo((pulled / tearAt).coerceAtMost(1f)) }
                        val reached = (pulled / tooth).toInt()
                        if (reached > teeth) haptics?.playEmbossedMicroRidge(0.22f + 0.66f * (pulled / tearAt).coerceAtMost(1f))
                        teeth = reached
                    }
                    val first = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        pullBy(over)
                    }
                    if (first == null) {
                        // Lifted without moving: a tap. Moved sideways: nothing
                        if (currentEvent.changes.none { it.pressed }) tear()
                        return@awaitEachGesture
                    }
                    verticalDrag(first.id) { change ->
                        val by = change.position.y - change.previousPosition.y
                        change.consume()
                        if (!isTearing) {
                            pullBy(by)
                            if (pulled >= tearAt) tear()
                        }
                    }
                    if (!isTearing && pulled > 0f) {
                        val tension = (pulled / tearAt).coerceAtMost(1f)
                        if (tension > 0.2f) haptics?.playRubberSnapBack(tension)
                        scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.36f, stiffness = 420f)) }
                    }
                }
            }
            .graphicsLayer {
                val stretch = leadRoadPull(pull.value)
                // Hinged on the teeth still whole, at the end away from the finger
                transformOrigin = TransformOrigin(if (side >= 0f) 0.08f else 0.92f, 0f)
                rotationZ = (if (side >= 0f) 1f else -1f) * (stretch * 5.5f + fall.value * 13f)
                translationY = -(size.height) * (1f - printed.value) + stretch * 9.dp.toPx() + fall.value * 330.dp.toPx()
                alpha = 1f - fall.value * fall.value
            }
            .background(PAPER, SlipShape)
            .drawBehind {
                val y = UNDER_THE_PASS.toPx() + 5.dp.toPx()
                drawLine(
                    INK_SOFT.copy(alpha = 0.45f),
                    Offset(10.dp.toPx(), y),
                    Offset(size.width - 10.dp.toPx(), y),
                    1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())),
                )
            }
            .fillMaxWidth()
            .heightIn(min = 132.dp)
            .padding(start = 18.dp, end = 18.dp, top = UNDER_THE_PASS + 16.dp, bottom = 20.dp),
    ) {
        Text(
            text = curiosity.title,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp),
            color = INK_SOFT,
        )
        Text(
            text = curiosity.text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, lineHeight = 20.sp),
            color = INK,
        )
    }
}

/** Paper cut by a saw at the bottom. */
private object SlipShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val depth = with(density) { 4.dp.toPx() }
        val count = (size.width / with(density) { TOOTH.toPx() }).roundToInt().coerceAtLeast(4)
        val step = size.width / count
        return Outline.Generic(
            Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height - depth)
                for (i in count - 1 downTo 0) {
                    lineTo((i + 0.5f) * step, size.height)
                    lineTo(i * step, size.height - depth)
                }
                close()
            },
        )
    }
}
