package com.tobus.ui.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Hero Entrance animated title (translation + scale bounce in Expressive mode;
 * silky fluid spring settle in Liquid Glass mode).
 */
@Composable
fun HeroEntranceText(
    text: String,
    key: Any,
    style: TextStyle,
    color: Color = TextPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val density = LocalDensity.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val startPx = with(density) { if (isExpressive) 14.dp.toPx() else 10.dp.toPx() }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(key, isReducedMotion, isExpressive) {
        if (isReducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (isExpressive) {
                    ExpressiveMotion.defaultSpatial()
                } else {
                    LiquidGlassMotion.silkySpatial()
                },
            )
        }
    }

    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer {
            val p = progress.value
            if (isExpressive) {
                translationY = startPx * (1f - p)
                val s = 0.96f + 0.04f * p
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            } else {
                translationX = startPx * (1f - p)
                val s = 0.98f + 0.02f * p
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            }
        },
    )
}
