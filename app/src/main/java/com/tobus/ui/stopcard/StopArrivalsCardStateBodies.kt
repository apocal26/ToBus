// Loading and empty-state bodies rendered inside SelectedStopArrivalsCard.
package com.tobus.ui.stopcard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun StopArrivalsLoadingBody() {
    if (ToBusThemeTokens.isExpressive) {
        Box(modifier = Modifier.padding(end = 5.dp)) {
            ExpressiveLoadingCard(
                message = tr("Caricamento arrivi…", "Loading arrivals…"),
            )
        }
    } else {
        val shimmerBrush = rememberGlassShimmerBrush()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 5.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(2) { rowIdx ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(14.dp))
                        .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(34.dp)
                                .height(22.dp),
                            shape = RoundedCornerShape(8.dp),
                            brush = shimmerBrush,
                        )
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(if (rowIdx == 0) 136.dp else 108.dp)
                                .height(14.dp),
                            shape = RoundedCornerShape(7.dp),
                            brush = shimmerBrush,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(64.dp)
                                .height(28.dp),
                            shape = RoundedCornerShape(10.dp),
                            brush = shimmerBrush,
                        )
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(58.dp)
                                .height(28.dp),
                            shape = RoundedCornerShape(10.dp),
                            brush = shimmerBrush,
                        )
                        if (rowIdx == 0) {
                            GlassShimmerBox(
                                modifier = Modifier
                                    .width(54.dp)
                                    .height(28.dp),
                                shape = RoundedCornerShape(10.dp),
                                brush = shimmerBrush,
                            )
                        }
                    }
                }
            }
            Text(
                text = tr("Caricamento arrivi…", "Loading arrivals…"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
