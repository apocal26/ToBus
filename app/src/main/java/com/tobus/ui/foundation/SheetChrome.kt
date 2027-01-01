package com.tobus.ui.foundation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared bottom-sheet surface, sink, veil, and vertical drag-dismiss physics helpers.
 */

/** More than the corners (28) and than the stretch of a sheet pulled upwards (22), which shows what is below the screen. */
internal val SheetGlassSink = 56.dp

/** Smoke of the sheet where it is real glass: dense, because lists scroll on it. */
internal val SheetGlassVeil = Color(0xC80E111A)

/** Ground and rim of a sheet that is not glass. As [realGlass] does, it goes on below the screen, so no edge shows when pulled upwards. */
internal fun Modifier.sheetBody(color: Color, rim: Brush, corner: Dp): Modifier = drawBehind {
    val body = Size(size.width, size.height + SheetGlassSink.toPx())
    drawRoundRect(color, size = body, cornerRadius = CornerRadius(corner.toPx()))
    val stroke = 1.dp.toPx()
    drawRoundRect(
        brush = rim,
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size(body.width - stroke, body.height - stroke),
        cornerRadius = CornerRadius(corner.toPx() - stroke / 2f),
        style = Stroke(stroke),
    )
}

/** More than a sheet can be pulled upwards (22 dp). */
internal val SheetListSink = 24.dp

/**
 * Lets a list at the bottom of a sheet go on below the screen. Pulled upwards, the whole sheet moves: a list ending at the edge of the
 * screen showed its cards cut in a straight line there (seen by the user on 26/12/2026). Add [SheetListSink] to its bottom padding.
 */
internal fun Modifier.sinkBelowSheet(): Modifier = layout { measurable, constraints ->
    val sink = SheetListSink.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + sink, maxHeight = constraints.maxHeight + sink),
    )
    layout(placeable.width, placeable.height - sink) { placeable.place(0, 0) }
}

/** Room to leave at the end of a list that goes on behind the system bar. */
@Composable
internal fun navigationBarHeight(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * Pure velocity + distance physics gate for dismissing LinePickerSheet on vertical drag release:
 * - Fast downward flick dismisses once the user has pulled down past [minFlickDistancePx].
 * - Pulling past [dismissDistancePx] dismisses UNLESS the user actively flicks back upward faster
 *   than [cancelUpwardVelocityPxPerSec] (allowing intuitive mid-drag cancellation).
 * - Moderate downward toss dismisses when momentum projection clears the threshold comfortably.
 */
internal fun shouldDismissLinePickerSheet(
    currentOffsetPx: Float,
    velocityYPxPerSec: Float,
    dismissDistancePx: Float,
    dismissVelocityPxPerSec: Float,
    minFlickDistancePx: Float,
    cancelUpwardVelocityPxPerSec: Float,
): Boolean {
    if (currentOffsetPx <= 0f) return false
    if (velocityYPxPerSec <= -cancelUpwardVelocityPxPerSec) return false
    if (velocityYPxPerSec >= dismissVelocityPxPerSec && currentOffsetPx >= minFlickDistancePx) return true
    if (currentOffsetPx >= dismissDistancePx) return true
    val projectedY = currentOffsetPx + (velocityYPxPerSec * 0.14f)
    return projectedY >= dismissDistancePx * 1.15f &&
        currentOffsetPx >= minFlickDistancePx * 3f &&
        velocityYPxPerSec > dismissVelocityPxPerSec * 0.36f
}
