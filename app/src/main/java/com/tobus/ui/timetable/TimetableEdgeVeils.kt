// Top and bottom gradient edge veils for the scrollable stop-line timetable list.
package com.tobus.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@NonRestartableComposable
@Composable
internal fun TimetableTopEdgeVeil(
    isExpressive: Boolean,
    expressiveSurface: Color,
    modifier: Modifier = Modifier,
) {
    // Lightweight top edge feather (replaces heavy Offscreen DstIn compositing pass)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        if (isExpressive) expressiveSurface.copy(alpha = 0.90f) else Color(0xD80A0F1A),
                        Color.Transparent,
                    ),
                ),
            ),
    )
}

@NonRestartableComposable
@Composable
internal fun TimetableBottomEdgeVeil(
    isExpressive: Boolean,
    expressiveSurface: Color,
    isInlineWidePanel: Boolean,
    dockSafeBottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    // Deep, smooth bottom veil so scrolled hours dissolve completely before reaching the floating dock
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height((if (isInlineWidePanel) 74.dp else 94.dp) + dockSafeBottomPadding)
            .background(
                Brush.verticalGradient(
                    colors = if (isExpressive) {
                        listOf(
                            Color.Transparent,
                            expressiveSurface.copy(alpha = 0.78f),
                            expressiveSurface.copy(alpha = 0.94f),
                            expressiveSurface,
                        )
                    } else {
                        listOf(
                            Color.Transparent,
                            Color(0xBC080B13),
                            Color(0xEE070A11),
                            Color(0xFC060910),
                        )
                    },
                ),
            ),
    )
}
