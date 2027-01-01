package com.tobus.ui.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How much [pressSquish] shrinks: the smaller the control, the more it must move to be noticed under a finger. */
object PressScale {
    const val ROW = 0.98f
    const val TILE = 0.95f
    const val ICON = 0.82f
}

/**
 * The press of [glassInteractive] for long lists, where a scale and two states per row would weigh on scrolling.
 * Use it with `interactionSource = null`: Compose then creates the effect at the first touch, so rows only scrolled past cost
 * nothing. It moves what is drawn AFTER the `clickable`: put that before the background, or only the text will shrink.
 */
@Composable
fun pressSquish(pressedScale: Float): Indication? =
    if (LocalToBusReducedMotion.current) null else PressSquish(pressedScale, ToBusThemeTokens.isExpressive)

/** A data class because Compose compares it: an equal one must not restart the effect in the middle of a press. */
internal data class PressSquish(val pressedScale: Float, val isExpressive: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressSquishNode(interactionSource, this)
}

private class PressSquishNode(
    private val interactionSource: InteractionSource,
    private val style: PressSquish,
) : Modifier.Node(), DrawModifierNode {
    private val scale = Animatable(1f)

    override fun onAttach() {
        coroutineScope.launch {
            var press: Job? = null
            var release: Job? = null
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        release?.cancel()
                        press = launch { scale.animateTo(style.pressedScale, pressSpec()) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        val pressing = press
                        release = launch {
                            // In a list a quick tap sends press and release together: without this it would show nothing
                            withTimeoutOrNull(MIN_PRESS_MS) { pressing?.join() }
                            pressing?.cancel()
                            scale.animateTo(1f, releaseSpec())
                        }
                    }
                }
            }
        }
    }

    // Same springs as glassInteractive
    private fun pressSpec(): FiniteAnimationSpec<Float> =
        if (style.isExpressive) ExpressiveMotion.fastSpatial() else spring(dampingRatio = 0.86f, stiffness = 820f)

    private fun releaseSpec(): FiniteAnimationSpec<Float> =
        if (style.isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast()

    override fun ContentDrawScope.draw() {
        val now = scale.value
        if (now == 1f) drawContent() else scale(now) { this@draw.drawContent() }
    }

    private companion object {
        const val MIN_PRESS_MS = 90L
    }
}
