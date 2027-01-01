// Selected line and favorite stops management section in settings.
package com.tobus.ui.settings

import com.tobus.core.GttIdentifiers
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun LineFavoritesSettingsSection(
    uiState: ToBusUiState,
    onOpenLinePicker: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onRemoveFavoriteStop: (String) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 3. LINEA E PREFERITI
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("LINEA E PREFERITI", "LINE & FAVORITES"),
        icon = ToBusIcons.vehicleForLine(settings.selectedLine),
    ) {
            val lineInt = remember { MutableInteractionSource() }
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassInteractive(lineInt, onClick = onOpenLinePicker)
                    .testTag("studio_change_line_row"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentIconBadge(
                        icon = ToBusIcons.vehicleForLine(settings.selectedLine),
                        accent = primaryAccent,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.hasSelectedLine) {
                                tr("Linea ${lineDisplayName(settings.selectedLine)}", "Line ${lineDisplayName(settings.selectedLine)}")
                            } else {
                                tr("Nessuna linea selezionata", "No line selected")
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        val spatialById = remember(uiState.lineVehicles, uiState.routePatterns) {
                            uiState.lineVehicles.associate { bus ->
                                bus.vehicleId to GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                            }
                        }
                        val nowBucket = uiState.nowMillis / 5_000L
                        val activeReliableCount = remember(uiState.lineVehicles, spatialById, nowBucket) {
                            val evalNow = nowBucket * 5_000L
                            uiState.lineVehicles.count { bus ->
                                val spatial = spatialById[bus.vehicleId]
                                    ?: GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                                GttFleetAnalyzer.assessWithSpatial(bus, spatial, evalNow).isReliableLive
                            }
                        }
                        val isSelectedTram = isTurinTramLine(settings.selectedLine)
                        Text(
                            text = when {
                                !settings.hasSelectedLine -> tr("Scegli una linea per iniziare", "Choose a line to get started")
                                GttIdentifiers.isNonLiveTrackedLine(settings.selectedLine) &&
                                    uiState.lineVehicles.isEmpty() ->
                                    tr(
                                        "La linea ${lineDisplayName(settings.selectedLine)} non viene tracciata in tempo reale",
                                        "Line ${lineDisplayName(settings.selectedLine)} is not tracked in real time",
                                    )
                                uiState.isVehicleDataMissing && activeReliableCount == 0 ->
                                    tr("Dati in tempo reale non raggiungibili", "Real-time data unreachable")
                                uiState.lineVehicles.isEmpty() ->
                                    if (isSelectedTram) tr("Nessun tram in giro ora", "No trams running now") else tr("Nessun mezzo in giro ora", "No buses running now")
                                activeReliableCount == 0 -> "${uiState.lineVehicles.size} ${tr("in deposito o fermi", "in depot or stopped")}"
                                activeReliableCount == 1 ->
                                    "${if (isSelectedTram) tr("1 tram in giro", "1 tram running") else tr("1 bus in giro", "1 bus running")}"
                                else ->
                                    "$activeReliableCount ${if (isSelectedTram) tr("tram in giro", "trams running") else tr("bus in giro", "buses running")}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                color = if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                                shape = RoundedCornerShape(999.dp),
                            )
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (settings.hasSelectedLine) tr("Cambia", "Change") else tr("Scegli", "Choose"),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tr("Fermate preferite", "Favorite stops"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                if (uiState.favoriteStops.isNotEmpty()) {
                    Text(
                        text = "${uiState.favoriteStops.size}/6",
                        style = MaterialTheme.typography.labelMedium,
                        color = primaryAccent,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (uiState.favoriteStops.isEmpty()) {
                Text(
                    text = tr(
                        "Tocca una fermata sulla mappa e premi ★ per salvarla e usarla nel widget Fermate Live.",
                        "Tap a stop on the map and press ★ to save it and use it in the Live Stops widget.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 8.dp)) {
                    uiState.favoriteStops.forEachIndexed { favIdx, fav ->
                        val openInt = remember(fav.stopId) { MutableInteractionSource() }
                        val shape = if (isExpressive) {
                            expressiveGroupedShape(favIdx, uiState.favoriteStops.size, outerRadius = 24.dp, innerRadius = 6.dp)
                        } else {
                            RoundedCornerShape(14.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .glassInteractive(openInt, enableHoverScale = false) { onOpenFavoriteStop(fav) }
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(colorScheme.surfaceContainerLowest, shape)
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, shape)
                                            .liquidGlassSpecularPress(openInt, tint = primaryAccent, pressAlpha = 0.15f)
                                            .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, shape)
                                    },
                                )
                                .padding(start = 10.dp, top = 8.dp, end = 6.dp, bottom = 8.dp)
                                .testTag("studio_fav_stop_${fav.stopId}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBadge(
                                icon = Icons.Rounded.Place,
                                accent = primaryAccent,
                                size = 34.dp,
                                iconSize = 17.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = shortTurinPlaceName(fav.name),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val favAccent = if (settings.colorByDirection && fav.directionId == 1) {
                                    Color(settings.routeColorPalette.secondaryArgb)
                                } else {
                                    Color(settings.routeColorPalette.primaryArgb)
                                }
                                val favTerminus = fav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = tr("Linea ${lineDisplayName(fav.lineCode)}", "Line ${lineDisplayName(fav.lineCode)}"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSubtitle,
                                    )
                                    if (favTerminus != null) {
                                        DirectionColorBadge(
                                            label = favTerminus,
                                            accent = favAccent,
                                            prefix = "→",
                                        )
                                    }
                                }
                            }
                            GlassCircleIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = tr("Rimuovi fermata preferita", "Remove favorite stop"),
                                onClick = { onRemoveFavoriteStop(fav.stopId) },
                                modifier = Modifier.testTag("remove_fav_stop_${fav.stopId}"),
                            )
                        }
                    }
                }
            }
        }
}
