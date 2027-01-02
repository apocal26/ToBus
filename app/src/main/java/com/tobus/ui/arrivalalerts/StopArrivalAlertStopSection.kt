package com.tobus.ui.arrivalalerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

/** Chosen-stop summary, stop filter, and bounded stop list of [StopArrivalAlertEditorSheet]. */
@NonRestartableComposable
@Composable
internal fun AlertEditorStopSelector(
    readSelectedStop: () -> TransitStop?,
    isStopListReopened: Boolean,
    stopSearchQuery: String,
    filteredStops: List<TransitStop>,
    stopListState: LazyListState,
    contentScroll: ScrollState,
    noticesAtStop: (String) -> List<ServiceAlertInfo>,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    secondaryAccent: Color,
    primaryRimBrush: Brush,
    onToggleStopList: () -> Unit,
    onStopSearchQueryChange: (String) -> Unit,
    onSelectStop: (TransitStop) -> Unit,
) {
    Text(
        text = tr("Fermata da monitorare", "Stop to monitor"),
        style = MaterialTheme.typography.labelMedium,
        color = TextSubtitle,
    )
    Spacer(modifier = Modifier.height(8.dp))

    val selectedStop = readSelectedStop()
    selectedStop?.let { chosen ->
        val selectedStopShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
        val stopToggleInt = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(selectedStopShape)
                .glassInteractive(stopToggleInt, onClick = onToggleStopList)
                .testTag("editor_chosen_stop")
                .background(
                    if (isExpressive) cs.primaryContainer else primaryAccent.copy(alpha = 0.14f),
                    selectedStopShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.CardTopSheenBrush, selectedStopShape)
                            .border(1.dp, primaryRimBrush, selectedStopShape)
                            .liquidGlassSpecularPress(stopToggleInt, tint = primaryAccent)
                    },
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = null,
                tint = if (isExpressive) cs.onPrimaryContainer else primaryAccent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stopNameLabel(chosen.name),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isExpressive) cs.onPrimaryContainer else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "#${chosen.displayCode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isExpressive) cs.onPrimaryContainer.copy(alpha = 0.85f) else primaryAccent,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isStopListReopened) tr("Chiudi", "Close") else tr("Cambia", "Change"),
                style = MaterialTheme.typography.labelMedium,
                color = if (isExpressive) cs.onPrimaryContainer else secondaryAccent,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Suspended or moved: told before saving, never forbidden, as buses may call metres away
        TimetableServiceNotice(
            notices = noticesAtStop(chosen.displayCode),
            nowSec = System.currentTimeMillis() / 1000L,
            isShortWindow = false,
            modifier = Modifier.padding(bottom = 8.dp),
            showsFirstWords = true,
        )
    }

    AnimatedVisibility(
        visible = selectedStop == null || isStopListReopened,
        enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
        exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
    ) {
        Column(modifier = Modifier.keepAboveKeyboard(contentScroll)) {
            GlassSearchField(
                value = stopSearchQuery,
                onValueChange = onStopSearchQueryChange,
                placeholder = tr("Filtra fermate (nome o codice…)", "Filter stops (name or code…)"),
                cursorColor = if (isExpressive) cs.primary else secondaryAccent,
                testTag = "editor_stop_search",
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (filteredStops.isEmpty()) {
                val emptyShape = RoundedCornerShape(if (isExpressive) 18.dp else 12.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isExpressive) {
                                Modifier.background(cs.surfaceContainerLowest, emptyShape)
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyShape)
                                    .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyShape)
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .testTag("editor_stops_empty"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (stopSearchQuery.isNotBlank()) {
                            tr(
                                "Nessuna fermata trovata per \"${stopSearchQuery.trim()}\".",
                                "No stops matching \"${stopSearchQuery.trim()}\".",
                            )
                        } else {
                            tr(
                                "Nessuna fermata disponibile per questa direzione.",
                                "No stops available for this direction.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
            } else {
                // Compact bounded LazyColumn of stops along this direction
                LazyColumn(
                    state = stopListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filteredStops, key = { it.stopId }) { st ->
                        val isChosen = readSelectedStop()?.stopId.equals(st.stopId, ignoreCase = true)
                        val stInt = remember(st.stopId) { MutableInteractionSource() }
                        val rowShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = if (isExpressive) 48.dp else 40.dp)
                                .clip(rowShape)
                                .glassInteractive(stInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                                    onSelectStop(st)
                                }
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(
                                            color = if (isChosen) cs.primaryContainer else cs.surfaceContainerLowest,
                                            shape = rowShape,
                                        )
                                    } else {
                                        Modifier
                                            .then(
                                                if (isChosen) {
                                                    Modifier
                                                        .background(GlassRowActiveFill, rowShape)
                                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, rowShape)
                                                } else {
                                                    Modifier.background(LiquidGlassBrushes.SubtleRowSurfaceBrush, rowShape)
                                                },
                                            )
                                            .border(
                                                width = if (isChosen) 1.05.dp else 0.9.dp,
                                                brush = if (isChosen) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                                                shape = rowShape,
                                            )
                                            .liquidGlassSpecularPress(stInt, tint = primaryAccent)
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .selectedForAccessibility(isChosen, longList = true)
                                .testTag("editor_stop_row_${st.stopCode}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stopNameLabel(st.name),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isExpressive && isChosen) cs.onPrimaryContainer else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "#${st.displayCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isExpressive) {
                                    if (isChosen) cs.onPrimaryContainer else cs.onSurfaceVariant
                                } else {
                                    if (isChosen) primaryAccent else TextSubtitle
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
