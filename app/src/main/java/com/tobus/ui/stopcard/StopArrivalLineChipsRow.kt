// Horizontally scrollable arrival countdown chips row with edge fade for StopArrivalLineCard.
package com.tobus.ui.stopcard

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.data.model.transit.StopArrival
import java.text.SimpleDateFormat

@Composable
@NonRestartableComposable
internal fun StopArrivalLineChipsRow(
    lineCode: String,
    lineArrivals: List<StopArrival>,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    playHaptics: Boolean,
    onArrivalTap: (StopArrival, Int) -> Unit,
) {
    // Horizontal clickable chips: Minutes + Exact Clock + Live / Stimato -> tap to locate bus!
    val arrivalsScrollState = rememberScrollState()
    val isArrivalsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val canScrollBackState = remember(arrivalsScrollState) {
        derivedStateOf { arrivalsScrollState.canScrollBackward }
    }
    val canScrollFwdState = remember(arrivalsScrollState) {
        derivedStateOf { arrivalsScrollState.canScrollForward }
    }
    val hasArrivalsEdgeFade by remember(canScrollBackState, canScrollFwdState) {
        derivedStateOf { canScrollBackState.value || canScrollFwdState.value }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasArrivalsEdgeFade) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithCache {
                            val leftFadePx = 16.dp.toPx()
                            val rightFadePx = 22.dp.toPx()
                            val leftBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = 0f,
                                endX = leftFadePx,
                            )
                            val rightBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = (size.width - rightFadePx).coerceAtLeast(0f),
                                endX = size.width,
                            )
                            onDrawWithContent {
                                drawContent()
                                val fadeLeft = if (isArrivalsRtl) canScrollFwdState.value else canScrollBackState.value
                                val fadeRight = if (isArrivalsRtl) canScrollBackState.value else canScrollFwdState.value
                                if (fadeLeft && size.width > leftFadePx) {
                                    drawRect(
                                        brush = leftBrush,
                                        topLeft = Offset.Zero,
                                        size = Size(leftFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                if (fadeRight && size.width > rightFadePx) {
                                    drawRect(
                                        brush = rightBrush,
                                        topLeft = Offset(size.width - rightFadePx, 0f),
                                        size = Size(rightFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                },
            )
            .horizontalScroll(arrivalsScrollState)
            .padding(end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        lineArrivals.forEachIndexed { indexInLine, arrival ->
            StopArrivalChipItem(
                lineCode = lineCode,
                indexInLine = indexInLine,
                arrival = arrival,
                nowMillis = nowMillis,
                clockFormat = clockFormat,
                playHaptics = playHaptics,
                onClick = { onArrivalTap(arrival, indexInLine) },
            )
        }
    }
}
