package com.tobus.ui.foundation

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * Fades what a list has beyond its edges, instead of cutting it against the border of the pop-up.
 *
 * The content itself becomes transparent: a fade painted in the colour of the sheet would show on real glass. Each edge
 * fades only while there is something past it, and the extra layer exists only then, so a list at rest that fits costs
 * nothing. Read in the draw phase: scrolling never recomposes.
 */
fun Modifier.scrollEdgeFade(
    state: ScrollableState,
    orientation: Orientation,
    start: Dp = 20.dp,
    end: Dp = 20.dp,
): Modifier = this
    .graphicsLayer {
        val hasMore = (start > 0.dp && state.canScrollBackward) || (end > 0.dp && state.canScrollForward)
        compositingStrategy = if (hasMore) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithCache {
        val isVertical = orientation == Orientation.Vertical
        val length = if (isVertical) size.height else size.width
        val isMirrored = !isVertical && layoutDirection == LayoutDirection.Rtl
        val startPx = start.toPx().coerceAtMost(length / 3f)
        val endPx = end.toPx().coerceAtMost(length / 3f)
        // From the physical first edge (top or left): in a right-to-left row that is where the list ends
        val firstPx = if (isMirrored) endPx else startPx
        val lastPx = if (isMirrored) startPx else endPx
        val firstBrush = edgeBrush(isVertical, from = 0f, to = firstPx)
        val lastBrush = edgeBrush(isVertical, from = length, to = length - lastPx)
        onDrawWithContent {
            drawContent()
            val fadesFirst = if (isMirrored) state.canScrollForward else state.canScrollBackward
            val fadesLast = if (isMirrored) state.canScrollBackward else state.canScrollForward
            if (fadesFirst && firstPx > 0f) {
                drawRect(
                    brush = firstBrush,
                    size = if (isVertical) Size(size.width, firstPx) else Size(firstPx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (fadesLast && lastPx > 0f) {
                drawRect(
                    brush = lastBrush,
                    topLeft = if (isVertical) Offset(0f, length - lastPx) else Offset(length - lastPx, 0f),
                    size = if (isVertical) Size(size.width, lastPx) else Size(lastPx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }

/** Transparent at [from], fully visible at [to]. */
private fun edgeBrush(isVertical: Boolean, from: Float, to: Float): Brush {
    val colors = listOf(Color.Transparent, Color.Black)
    return if (isVertical) {
        Brush.verticalGradient(colors, startY = from, endY = to)
    } else {
        Brush.horizontalGradient(colors, startX = from, endX = to)
    }
}
