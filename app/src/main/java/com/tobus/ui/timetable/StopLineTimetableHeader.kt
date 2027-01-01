// Header and theoretical-timetable notice banner for the stop-line timetable panel.
package com.tobus.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary

@NonRestartableComposable
@Composable
internal fun TimetableTheoreticalNotice(
    lineAccent: Color,
    isInlineWidePanel: Boolean,
    isExpressive: Boolean,
    expressiveSurface: Color,
) {
    // Crisp, legible inline theoretical timetable notice
    Row(
        modifier = Modifier
            .padding(start = if (isInlineWidePanel) 10.dp else 0.dp, end = 10.dp)
            .then(
                if (isExpressive) {
                    Modifier.background(expressiveSurface, RoundedCornerShape(999.dp))
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                        .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                },
            )
            .padding(horizontal = 9.dp, vertical = 4.dp)
            .testTag("timetable_theoretical_notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = ToBusIcons.Schedule,
            contentDescription = null,
            tint = lineAccent.copy(alpha = 0.80f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = if (isInlineWidePanel) {
                tr(
                    "Tabellone teorico GTT · non in tempo reale",
                    "Theoretical GTT timetable · not live-tracked",
                )
            } else {
                tr(
                    "Tabellone teorico GTT · non in tempo reale, possibili ritardi",
                    "Theoretical GTT timetable · not live-tracked, delays possible",
                )
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = TextPrimary.copy(alpha = 0.68f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
