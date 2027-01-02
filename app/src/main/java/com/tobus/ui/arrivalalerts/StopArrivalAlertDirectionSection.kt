package com.tobus.ui.arrivalalerts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

/** Direction picker and route-pattern error banner of [StopArrivalAlertEditorSheet]. */
@NonRestartableComposable
@Composable
internal fun AlertEditorDirectionSelector(
    directionOptions: List<Pair<Int, RoutePattern>>,
    selectedDirectionId: Int,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    cs: ColorScheme,
    secondaryAccent: Color,
    secondaryRimBrush: Brush,
    onSelectDirection: (Int, RoutePattern) -> Unit,
) {
    Text(
        text = tr("Direzione (capolinea)", "Direction (terminus)"),
        style = MaterialTheme.typography.labelMedium,
        color = TextSubtitle,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        directionOptions.forEach { (dirId, pat) ->
            val isChosen = selectedDirectionId == dirId
            val dirInt = remember(dirId) { MutableInteractionSource() }
            val dirCorner by animateDpAsState(
                targetValue = if (isExpressive) (if (isChosen) 20.dp else 14.dp) else 14.dp,
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "dir_corner_$dirId",
            )
            val dirBg by animateColorAsState(
                targetValue = if (isExpressive) {
                    if (isChosen) cs.secondaryContainer else cs.surfaceContainerLowest
                } else {
                    if (isChosen) secondaryAccent.copy(alpha = 0.22f) else GlassRowFill
                },
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveDefaultEffects()
                    else -> LiquidGlassMotion.silkyEffects(200)
                },
                label = "dir_bg_$dirId",
            )
            val terminusLabel = shortTurinPlaceName(
                pat.terminusName()
                    ?: pat.name.ifBlank { tr("Direzione ${dirId + 1}", "Direction ${dirId + 1}") },
            )
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .glassInteractive(dirInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                        onSelectDirection(dirId, pat)
                    }
                    .selectedForAccessibility(isChosen)
                    .testTag("editor_direction_$dirId"),
                shape = RoundedCornerShape(dirCorner),
                color = dirBg,
                border = if (isExpressive) {
                    null
                } else {
                    BorderStroke(
                        width = if (isChosen) 1.15.dp else 0.95.dp,
                        brush = if (isChosen) secondaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                    )
                },
            ) {
                Box(
                    modifier = Modifier
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .then(if (isChosen) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                    .liquidGlassSpecularPress(dirInt, tint = secondaryAccent)
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "→ $terminusLabel",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (isExpressive) {
                            if (isChosen) cs.onSecondaryContainer else cs.onSurfaceVariant
                        } else {
                            if (isChosen) TextPrimary else TextSubtitle
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@NonRestartableComposable
@Composable
internal fun AlertEditorPatternsErrorBanner(
    patternsLoadError: Boolean,
    isExpressive: Boolean,
    cs: ColorScheme,
    secondaryAccent: Color,
    secondaryRimBrush: Brush,
    onRetry: () -> Unit,
) {
    val errShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isExpressive) {
                    Modifier.background(cs.surfaceContainerLowest, errShape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, errShape)
                        .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, errShape)
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("editor_patterns_error"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = if (patternsLoadError) {
                tr(
                    "Impossibile caricare direzioni e fermate. Controlla la connessione.",
                    "Unable to load directions and stops. Check your connection.",
                )
            } else {
                tr(
                    "Nessun percorso disponibile al momento per questa linea.",
                    "No routes currently available for this line.",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
        )
        val retryInt = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .heightIn(min = if (isExpressive) 48.dp else 38.dp)
                .glassInteractive(retryInt, hapticKind = LightHapticKind.TAP_SOFT, onClick = onRetry)
                .testTag("editor_patterns_retry"),
            shape = RoundedCornerShape(999.dp),
            color = if (isExpressive) cs.secondaryContainer else secondaryAccent.copy(alpha = 0.20f),
            border = if (isExpressive) null else BorderStroke(1.dp, secondaryRimBrush),
        ) {
            Row(
                modifier = Modifier
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(retryInt, tint = secondaryAccent)
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (isExpressive) cs.onSecondaryContainer else secondaryAccent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = tr("Riprova", "Retry"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isExpressive) cs.onSecondaryContainer else TextPrimary,
                )
            }
        }
    }
}
