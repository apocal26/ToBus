// Line number badge (Expressive squircle/pill or Liquid Glass pill) shown in StopArrivalLineCard header.
package com.tobus.ui.stopcard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.theme.TextPrimary

@Composable
@NonRestartableComposable
internal fun StopArrivalLineBadge(
    lineCode: String,
    isTrackedLine: Boolean,
    isExpressive: Boolean,
    colorScheme: ColorScheme,
    badgeAccent: Color,
    onBadgeAccent: Color,
    isLarge: Boolean = false,
) {
    val useExpressiveSquircleLine = isExpressive && lineCode.length <= 2
    Box(
        modifier = if (useExpressiveSquircleLine) {
            Modifier
                .size(if (isLarge) 42.dp else 28.dp)
                .background(
                    color = if (isTrackedLine) colorScheme.primary else colorScheme.secondaryContainer,
                    shape = ExpressiveSquircleShape,
                )
        } else {
            Modifier
                .background(
                    color = when {
                        isExpressive && isTrackedLine -> colorScheme.primary
                        isExpressive -> colorScheme.secondaryContainer
                        isTrackedLine -> badgeAccent
                        else -> Color(0x28FFFFFF)
                    },
                    shape = RoundedCornerShape(999.dp),
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(
                                width = 0.75.dp,
                                color = Color.White.copy(alpha = if (isTrackedLine) 0.34f else 0.18f),
                                shape = RoundedCornerShape(999.dp),
                            )
                    },
                )
                .padding(horizontal = if (isLarge) 14.dp else 10.dp, vertical = if (isLarge) 8.dp else 3.dp)
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = lineDisplayName(lineCode),
            style = if (isLarge) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
            color = when {
                isExpressive && isTrackedLine -> colorScheme.onPrimary
                isExpressive -> colorScheme.onSecondaryContainer
                isTrackedLine -> onBadgeAccent
                else -> TextPrimary
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}
