// Draw-phase animated glass shimmer placeholder box and static-identity base shimmer brush.
package com.tobus.ui.glass

import com.tobus.ui.foundation.LocalToBusReducedMotion
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.OverlayShimmerBase
import com.tobus.ui.theme.OverlayShimmerHighlight
import com.tobus.ui.theme.ToBusThemeTokens

private val ShimmerGradientColors = listOf(
    OverlayShimmerBase,
    OverlayShimmerHighlight,
    OverlayShimmerBase,
)

private val GlassShimmerBaseBrush: Brush = Brush.linearGradient(
    colors = ShimmerGradientColors,
    start = Offset(-170f, -110f),
    end = Offset(170f, 110f),
)

/**
 * Lightweight static-identity shimmer base brush that adapts to Liquid Glass and Material Expressive
 * without triggering per-frame recomposition in callers. [GlassShimmerBox] animates the sheen band
 * purely inside the draw phase.
 */
@Composable
fun rememberGlassShimmerBrush(): Brush {
    val isExpressive = ToBusThemeTokens.isExpressive
    val base = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else OverlayShimmerBase
    if (LocalToBusReducedMotion.current) {
        return remember(base) { SolidColor(base) }
    }
    if (!isExpressive) {
        return GlassShimmerBaseBrush
    }
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(base, highlight) {
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(-170f, -110f),
            end = Offset(170f, 110f),
        )
    }
}

@Composable
fun GlassShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    brush: Brush? = null,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val base = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else OverlayShimmerBase
    val highlight = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else OverlayShimmerHighlight
    val borderMod = if (isExpressive) {
        Modifier
    } else {
        Modifier.border(1.dp, Color(0x18FFFFFF), shape)
    }
    if (isReducedMotion) {
        val staticBrush = brush ?: rememberGlassShimmerBrush()
        Box(
            modifier = modifier
                .background(staticBrush, shape)
                .then(borderMod),
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "widget_glass_shimmer")
    val shiftState = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "widget_shimmer_shift",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val bandW = (size.width * 0.65f).coerceAtLeast(160f)
                val dy = size.height.coerceAtLeast(40f) * 0.45f
                val slantPad = ((size.height * dy) / bandW).coerceAtLeast(dy) + 4f
                val totalW = bandW + slantPad * 2f
                val sheenColors = listOf(Color.Transparent, highlight, Color.Transparent)
                val sheenBrush = Brush.linearGradient(
                    colors = sheenColors,
                    start = Offset(slantPad, 0f),
                    end = Offset(slantPad + bandW, dy),
                )
                val bandSize = Size(totalW, size.height)
                onDrawBehind {
                    if (brush != null) {
                        drawRect(brush = brush)
                    } else {
                        drawRect(color = base)
                    }
                    val norm = ((shiftState.value + 1f) / 2.6f).coerceIn(0f, 1f)
                    val travelX = norm * (size.width + totalW) - totalW
                    translate(left = travelX, top = 0f) {
                        drawRect(
                            brush = sheenBrush,
                            topLeft = Offset.Zero,
                            size = bandSize,
                        )
                    }
                }
            }
            .then(borderMod),
    )
}
