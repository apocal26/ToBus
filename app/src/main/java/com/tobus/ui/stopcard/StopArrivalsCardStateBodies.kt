// Loading and empty-state bodies rendered inside SelectedStopArrivalsCard.
package com.tobus.ui.stopcard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.GttIdentifiers
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.StopArrival
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.EmptyStopShelter
import com.tobus.ui.theme.TextPrimary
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
@NonRestartableComposable
internal fun StopArrivalsEmptyBody(
    stopId: String,
    selectedLine: String,
    shortTerminus: String?,
    badgeAccent: Color,
    bodyMaxHeight: Dp,
    isMetroStop: Boolean,
    isStopOnTrackedLine: Boolean,
    areFeedsUnreachable: Boolean,
    stopLines: List<String>,
    playHeaderButtonHaptics: Boolean,
    onOpenLineTimetableClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit,
) {
    val isExpressiveEmpty = ToBusThemeTokens.isExpressive
    val isDarkEmpty = ToBusThemeTokens.isDarkSurface
    val cs = MaterialTheme.colorScheme
    val emptyShape = RoundedCornerShape(if (isExpressiveEmpty) 22.dp else 14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 5.dp)
            .then(
                if (isExpressiveEmpty) {
                    Modifier
                        .background(
                            color = if (isDarkEmpty) cs.surfaceContainerHigh else cs.surfaceContainerLow,
                            shape = emptyShape,
                        )
                        .border(
                            width = 0.85.dp,
                            color = cs.outlineVariant.copy(alpha = if (isDarkEmpty) 0.36f else 0.40f),
                            shape = emptyShape,
                        )
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyShape)
                        .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyShape)
                },
            )
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Not at metro stations, nor where it would push the timetables off a short card
            if (!isMetroStop && bodyMaxHeight >= 200.dp) EmptyStopShelter(isLit = !areFeedsUnreachable)
            Text(
                text = if (areFeedsUnreachable) {
                    // Real case: offline without the GTT timetable downloaded yet, the card said
                    // "no upcoming arrivals" with a run due in 3 minutes.
                    tr(
                        "Dati in tempo reale non raggiungibili: potrebbero esserci passaggi non mostrati.",
                        "Live data unavailable: some departures may not be shown.",
                    )
                } else {
                    tr(
                        "Nessun passaggio imminente rilevato per questa fermata.",
                        "No upcoming arrivals found for this stop.",
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                modifier = Modifier.weight(1f),
            )
        }
        val fallbackLine = when {
            isMetroStop -> GttIdentifiers.LINE_CODE_METRO
            isStopOnTrackedLine -> selectedLine.trim().uppercase()
            else -> ""
        }
        val timetableLines = remember(fallbackLine, stopLines) {
            timetableLinesForEmptyStop(fallbackLine, stopLines)
        }
        if (timetableLines.size > 1) {
            // Real case: stop 1142 at night, away from the drawn path of the 38, gave no way to
            // know when the first bus would come
            Text(
                text = tr("Orari programmati", "Scheduled timetables"),
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
            )
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = bodyMaxHeight)
                    .verticalScroll(rememberScrollState())
                    .testTag("empty_stop_timetable_lines"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                timetableLines.forEach { line ->
                    key(line) {
                        StopLineTimetableEntryChip(
                            lineCode = line,
                            accent = badgeAccent,
                            isTrackedLine = line == fallbackLine,
                            playHaptics = playHeaderButtonHaptics,
                            lineLabel = lineDisplayName(line),
                            onClick = {
                                val headsign = shortTerminus.takeIf { line == fallbackLine }
                                onOpenLineTimetableClick(line, headsign, emptyList())
                            },
                        )
                    }
                }
            }
        } else if (timetableLines.isNotEmpty()) {
            val onlyLine = timetableLines.first()
            val emptyTimetableInt = remember(stopId, onlyLine) {
                MutableInteractionSource()
            }
            val btnShape = RoundedCornerShape(if (isExpressiveEmpty) 16.dp else 12.dp)
            val emptyBtnRim = remember(badgeAccent) {
                liquidGlassTintedRimBrush(
                    accent = badgeAccent,
                    topWhiteAlpha = 0.56f,
                    midAccentAlpha = 0.30f,
                    bottomAccentAlpha = 0.48f,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(
                        emptyTimetableInt,
                        hapticKind = if (playHeaderButtonHaptics) LightHapticKind.SELECT_BUS else null,
                    ) {
                        onOpenLineTimetableClick(onlyLine, shortTerminus.takeIf { onlyLine == fallbackLine }, emptyList())
                    }
                    .then(
                        if (isExpressiveEmpty) {
                            Modifier.background(cs.primaryContainer, btnShape)
                        } else {
                            Modifier
                                .clip(btnShape)
                                .background(badgeAccent.copy(alpha = 0.16f), btnShape)
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, btnShape)
                                .liquidGlassSpecularPress(emptyTimetableInt, tint = badgeAccent)
                                .border(1.dp, emptyBtnRim, btnShape)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("empty_stop_open_timetable_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.Schedule,
                    contentDescription = null,
                    tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = tr(
                        "Orari programmati · Linea ${lineDisplayName(onlyLine)}",
                        "Scheduled timetable · Line ${lineDisplayName(onlyLine)}",
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isExpressiveEmpty) cs.onPrimaryContainer else TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}
