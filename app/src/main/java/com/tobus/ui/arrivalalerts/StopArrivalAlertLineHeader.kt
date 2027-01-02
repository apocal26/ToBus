package com.tobus.ui.arrivalalerts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

/** Favorite stops shortcut strip and line selector header row of [StopArrivalAlertEditorSheet]. */
@NonRestartableComposable
@Composable
internal fun AlertEditorFavoriteStopsStrip(
    nonMetroFavoriteStops: List<FavoriteStop>,
    selectedStop: TransitStop?,
    selectedLine: String,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    primaryRimBrush: Brush,
    onSelectFavoriteStop: (FavoriteStop) -> Unit,
) {
    Text(
        text = tr("Scorciatoia Fermate Preferite ★", "Favorite Stops shortcut ★"),
        style = MaterialTheme.typography.labelMedium,
        color = primaryAccent,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        nonMetroFavoriteStops.forEach { fav ->
            val isChosen = selectedStop?.stopId.equals(fav.stopId, ignoreCase = true) &&
                selectedLine.equals(fav.lineCode, ignoreCase = true)
            val favInt = remember(fav.stopId, fav.lineCode) { MutableInteractionSource() }
            val favBg by animateColorAsState(
                targetValue = if (isExpressive) {
                    if (isChosen) cs.primaryContainer else cs.surfaceContainerLowest
                } else {
                    if (isChosen) primaryAccent.copy(alpha = 0.24f) else GlassRowFill
                },
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveDefaultEffects()
                    else -> LiquidGlassMotion.silkyEffects(200)
                },
                label = "editor_fav_bg_${fav.stopId}",
            )
            Surface(
                modifier = Modifier
                    .heightIn(min = if (isExpressive) 44.dp else 40.dp)
                    .glassInteractive(favInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                        onSelectFavoriteStop(fav)
                    }
                    .testTag("editor_fav_stop_${fav.stopId}"),
                shape = RoundedCornerShape(999.dp),
                color = favBg,
                border = if (isExpressive) {
                    null
                } else {
                    BorderStroke(
                        1.dp,
                        if (isChosen) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                    )
                },
            ) {
                Row(
                    modifier = Modifier
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .then(if (isChosen) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                    .liquidGlassSpecularPress(favInt, tint = primaryAccent)
                            },
                        )
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = if (isExpressive && isChosen) cs.onPrimaryContainer else primaryAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "L.${lineDisplayName(fav.lineCode)} · ${shortTurinPlaceName(fav.name)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isExpressive && isChosen) cs.onPrimaryContainer else TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(14.dp))
}

@NonRestartableComposable
@Composable
internal fun AlertEditorLineSelectorRow(
    selectedLine: String,
    isLineListExpanded: Boolean,
    isExpressive: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    secondaryAccent: Color,
    primaryRimBrush: Brush,
    onToggleExpand: () -> Unit,
) {
    val lineToggleInt = remember { MutableInteractionSource() }
    val lineRowShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lineRowShape)
            .glassInteractive(lineToggleInt, onClick = onToggleExpand)
            .then(
                if (isExpressive) {
                    Modifier.background(cs.surfaceContainerLowest, lineRowShape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, lineRowShape)
                        .border(
                            1.dp,
                            if (selectedLine.isNotEmpty()) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                            lineRowShape,
                        )
                        .liquidGlassSpecularPress(lineToggleInt, tint = primaryAccent)
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("editor_line_selector"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isExpressive) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(cs.primaryContainer, ExpressiveSquircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.vehicleForLine(selectedLine),
                    contentDescription = null,
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Icon(
                imageVector = ToBusIcons.vehicleForLine(selectedLine),
                contentDescription = null,
                tint = primaryAccent,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr("Linea GTT", "GTT Line"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
            )
            Text(
                text = if (selectedLine.isNotEmpty()) {
                    tr("Linea ${lineDisplayName(selectedLine)}", "Line ${lineDisplayName(selectedLine)}")
                } else if (isLineListExpanded) {
                    tr("Scegli una linea", "Choose a line")
                } else {
                    tr("Tocca per cercare o scegliere una linea", "Tap to search or choose a line")
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = if (isLineListExpanded) tr("Chiudi", "Close") else tr("Cambia", "Change"),
            style = MaterialTheme.typography.labelMedium,
            color = if (isExpressive) cs.primary else secondaryAccent,
        )
    }
}
