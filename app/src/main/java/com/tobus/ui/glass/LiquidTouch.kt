package com.tobus.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * How Liquid Glass answers a finger: the body swells and leans towards it like a drop ([LiquidBodyElement]), a light under the
 * fingertip follows it and runs outwards when it lifts ([LiquidGlowElement]). Both only move a layer or paint one gradient, nothing is
 * composed or measured again, so an old phone pays the same as for the plain scale used until 1.1.0.
 * Neither consumes the finger: scrolling, long presses and swipes keep working as if these were not there.
 */

/** What a finger does to a drop of glass: where it is pulled to and how much it is stretched. */
internal data class LiquidPull(val shiftX: Float, val shiftY: Float, val scaleX: Float, val scaleY: Float)

/**
 * [pull] is the finger's distance from the middle in half sizes, tamed so that it never reaches 1. Big surfaces barely move: a card
 * leaning like a button would drag its text under the reader's eyes.
 */
internal fun liquidPull(size: Size, density: Float, press: Float, hover: Float, pull: Offset): LiquidPull {
    val longest = maxOf(size.width, size.height).coerceAtLeast(1f)
    val small = (SMALL_CONTROL_DP * density / longest).coerceIn(0f, 1f)
    // A small control swells under the finger, which would hide a shrinking one; a wide row or card sinks a little
    val swell = if (longest < WIDE_DP * density) 0.035f + 0.055f * small else -0.018f
    val stretch = 0.10f * (0.25f + 0.75f * small)
    val shift = 5f * density * (0.35f + 0.65f * small)
    val body = 1f + swell * press + 0.022f * hover * (1f - press.coerceIn(0f, 1f))
    return LiquidPull(
        shiftX = pull.x * shift,
        shiftY = pull.y * shift,
        // Longer along the pull and thinner across it: a drop keeps its volume
        scaleX = body + stretch * (abs(pull.x) - 0.5f * abs(pull.y)),
        scaleY = body + stretch * (abs(pull.y) - 0.5f * abs(pull.x)),
    )
}

/** Rubber band: half way when the finger is on the edge, never past 1 however far it goes. */
internal fun tamedPull(finger: Offset, size: Size): Offset {
    fun tame(d: Float, half: Float): Float = if (half <= 0f) 0f else d / (abs(d) + half)
    return Offset(tame(finger.x - size.width / 2f, size.width / 2f), tame(finger.y - size.height / 2f, size.height / 2f))
}

private const val SMALL_CONTROL_DP = 64f
private const val WIDE_DP = 260f

/** A quick tap sends press and release together: without this pause it would show nothing. */
private const val MIN_PRESS_MS = 90L

/** Common part: follows presses, hovers and the finger without consuming anything. */
internal abstract class FingerFollowingNode(var interactionSource: InteractionSource) :
    Modifier.Node(), PointerInputModifierNode {
    protected var isPressed = false
        private set
    private var listening: Job? = null
    private var pressedAt = 0L

    abstract fun onPress(at: Offset)
    abstract fun onFinger(at: Offset)
    abstract fun onLift()
    abstract fun onHover(isHovered: Boolean)

    override fun onAttach() = listen()

    override fun onDetach() {
        isPressed = false
    }

    fun listenTo(source: InteractionSource) {
        if (source == interactionSource) return
        interactionSource = source
        if (isAttached) {
            if (isPressed) {
                isPressed = false
                onLift()
            }
            listen()
        }
    }

    private fun listen() {
        listening?.cancel()
        listening = coroutineScope.launch {
            var lifting: Job? = null
            var hovers = 0
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        lifting?.cancel()
                        isPressed = true
                        pressedAt = System.nanoTime()
                        onPress(interaction.pressPosition)
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        lifting?.cancel()
                        lifting = launch {
                            delay(MIN_PRESS_MS - (System.nanoTime() - pressedAt) / 1_000_000)
                            isPressed = false
                            onLift()
                        }
                    }
                    is HoverInteraction.Enter -> onHover(++hovers > 0)
                    is HoverInteraction.Exit -> {
                        hovers = (hovers - 1).coerceAtLeast(0)
                        onHover(hovers > 0)
                    }
                }
            }
        }
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial || !isPressed) return
        pointerEvent.changes.firstOrNull { it.pressed }?.let { onFinger(it.position) }
    }

    override fun onCancelPointerInput() = Unit
}

/** The body of a glass control: swells when pressed, leans towards the finger, settles back with a small wobble. */
internal data class LiquidBodyElement(
    val interactionSource: InteractionSource,
    val isMoving: Boolean,
    val hasHover: Boolean,
) : ModifierNodeElement<LiquidBodyNode>() {
    override fun create() = LiquidBodyNode(interactionSource, isMoving, hasHover)
    override fun update(node: LiquidBodyNode) = node.update(this)
    override fun InspectorInfo.inspectableProperties() {
        name = "liquidBody"
    }
}

internal class LiquidBodyNode(
    source: InteractionSource,
    private var isMoving: Boolean,
    private var hasHover: Boolean,
) : FingerFollowingNode(source), LayoutModifierNode {
    private val press = Animatable(0f)
    private val hover = Animatable(0f)
    private val pull = Animatable(Offset.Zero, Offset.VectorConverter)
    private var size = Size.Zero

    fun update(element: LiquidBodyElement) {
        isMoving = element.isMoving
        hasHover = element.hasHover
        listenTo(element.interactionSource)
    }

    override fun onPress(at: Offset) {
        if (!isMoving) return
        coroutineScope.launch { press.animateTo(1f, SWELL) }
        lean(tamedPull(at, size), FOLLOW)
    }

    override fun onFinger(at: Offset) {
        if (isMoving) lean(tamedPull(at, size), FOLLOW)
    }

    override fun onLift() {
        coroutineScope.launch { press.animateTo(0f, SETTLE) }
        lean(Offset.Zero, SETTLE_PULL)
    }

    override fun onHover(isHovered: Boolean) {
        if (isMoving && hasHover) coroutineScope.launch { hover.animateTo(if (isHovered) 1f else 0f, SWELL) }
    }

    // Animatable stops the movement under way and keeps its speed, so the drop never jumps
    private fun lean(to: Offset, spec: AnimationSpec<Offset>) {
        coroutineScope.launch { pull.animateTo(to, spec) }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        size = IntSize(placeable.width, placeable.height).toSize()
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val now = liquidPull(this@LiquidBodyNode.size, density, press.value, hover.value, pull.value)
                translationX = now.shiftX
                translationY = now.shiftY
                scaleX = now.scaleX
                scaleY = now.scaleY
            }
        }
    }

    private companion object {
        val SWELL = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
        val FOLLOW = spring<Offset>(dampingRatio = 0.80f, stiffness = 900f)
        // Two small swings: seen, but over in a third of a second
        val SETTLE = spring<Float>(dampingRatio = 0.46f, stiffness = 520f)
        val SETTLE_PULL = spring<Offset>(dampingRatio = 0.42f, stiffness = 480f)
    }
}

/** The light under the fingertip. */
internal data class LiquidGlowElement(
    val interactionSource: InteractionSource,
    val tint: Color,
    val pressAlpha: Float,
    val hoverAlpha: Float,
    val isMoving: Boolean,
) : ModifierNodeElement<LiquidGlowNode>() {
    override fun create() = LiquidGlowNode(this)
    override fun update(node: LiquidGlowNode) = node.update(this)
    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlow"
    }
}

internal class LiquidGlowNode(private var style: LiquidGlowElement) :
    FingerFollowingNode(style.interactionSource), DrawModifierNode {
    private val strength = Animatable(0f)
    private val spread = Animatable(RESTING_SPREAD)
    private val finger = Animatable(Offset.Unspecified, Offset.VectorConverter)
    private var isHovered = false
    private var brush: Brush? = null

    fun update(element: LiquidGlowElement) {
        if (element.tint != style.tint) brush = null
        style = element
        listenTo(element.interactionSource)
    }

    private fun animate(block: suspend () -> Unit) {
        coroutineScope.launch { block() }
    }

    override fun onPress(at: Offset) {
        animate { finger.snapTo(at) }
        if (!style.isMoving) {
            animate { strength.snapTo(style.pressAlpha) }
            return
        }
        animate { strength.animateTo(style.pressAlpha, tween(80, easing = FastOutSlowInEasing)) }
        animate {
            spread.snapTo(0.35f)
            spread.animateTo(RESTING_SPREAD, spring(dampingRatio = 0.75f, stiffness = 420f))
        }
    }

    override fun onFinger(at: Offset) {
        if (style.isMoving) animate { finger.animateTo(at, spring(dampingRatio = 0.9f, stiffness = 1400f)) }
    }

    override fun onLift() {
        val left = if (isHovered) style.hoverAlpha else 0f
        if (!style.isMoving) {
            animate { strength.snapTo(left) }
            return
        }
        // The light runs through the glass to its far end while it fades
        animate { spread.animateTo(2.1f, tween(340, easing = FastOutSlowInEasing)) }
        animate { strength.animateTo(left, tween(340, easing = FastOutSlowInEasing)) }
    }

    override fun onHover(isHovered: Boolean) {
        this.isHovered = isHovered
        if (isPressed) return
        val to = if (isHovered) style.hoverAlpha else 0f
        animate { if (style.isMoving) strength.animateTo(to, tween(220)) else strength.snapTo(to) }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val light = (strength.value * 1.5f).coerceAtMost(0.5f)
        if (light <= 0.005f || size.minDimension <= 0f) return
        val at = finger.value.takeIf { it.isValid() } ?: Offset(size.width * 0.3f, 0f)
        // One gradient of a fixed size, moved and scaled: a new shader per frame would be garbage at every touch
        val paint = brush ?: Brush.radialGradient(
            0f to Color.White,
            0.34f to style.tint.copy(alpha = 0.55f),
            1f to Color.Transparent,
            center = Offset.Zero,
            radius = UNIT,
        ).also { brush = it }
        val reach = (size.minDimension * 0.9f + size.maxDimension * 0.18f) * spread.value / UNIT
        clipRect {
            withTransform({
                translate(at.x, at.y)
                scale(reach, reach, Offset.Zero)
            }) { drawCircle(paint, radius = UNIT, center = Offset.Zero, alpha = light) }
        }
    }

    private companion object {
        const val UNIT = 100f
        const val RESTING_SPREAD = 1f
    }
}
