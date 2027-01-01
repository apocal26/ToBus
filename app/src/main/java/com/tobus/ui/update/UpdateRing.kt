package com.tobus.ui.update

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.ui.foundation.LocalToBusReducedMotion
import kotlinx.coroutines.flow.StateFlow

/** How far the wait for the next automatic update is, 0 to 1, once a second. Null in previews and tests. */
internal val LocalUpdateProgress = staticCompositionLocalOf<StateFlow<Float>?> { null }

internal val UpdateRingSize: Dp = 13.dp

/**
 * The status dot with a thin ring that fills until the next update, and a small beat when the new data are in. It took the
 * place of the refresh button (31/12/2026): it says the map is not stuck, to who looks for it, and asks for no tap.
 *
 * Not said by screen readers: it would talk every second. It is only drawn once a second, and nothing is laid out again.
 */
@Composable
internal fun UpdateRingDot(
    color: Color,
    dotSize: Dp,
    isRefreshing: Boolean,
    /** A refresh that failed ends too, but brings nothing: no beat. */
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress: State<Float> = LocalUpdateProgress.current?.collectAsStateWithLifecycle()
        ?: remember { mutableFloatStateOf(0f) }
    val beat = remember { Animatable(1f) }
    val isReducedMotion = LocalToBusReducedMotion.current
    var wasRefreshing by remember { mutableStateOf(isRefreshing) }
    LaunchedEffect(isRefreshing) {
        val hasJustUpdated = wasRefreshing && !isRefreshing && !hasError
        wasRefreshing = isRefreshing
        if (hasJustUpdated && !isReducedMotion) {
            beat.animateTo(1.4f, tween(110))
            beat.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 320f))
        }
    }
    Spacer(
        modifier = modifier
            .testTag("update_ring")
            .size(UpdateRingSize)
            .drawBehind {
                val stroke = 1.4.dp.toPx()
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(stroke / 2f, stroke / 2f)
                drawArc(color.copy(alpha = 0.20f), 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                val sweep = progress.value.coerceIn(0f, 1f) * 360f
                if (sweep > 0f) {
                    drawArc(color.copy(alpha = 0.80f), -90f, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                drawCircle(color, radius = dotSize.toPx() / 2f * beat.value)
            },
    )
}
