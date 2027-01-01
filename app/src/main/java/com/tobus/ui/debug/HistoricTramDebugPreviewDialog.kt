package com.tobus.ui.debug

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.vehiclecard.SelectedBusInspectorCard

private enum class HistoricPreviewPreset(
    val chipLabel: String,
    val fleetLabel: String,
    val lineCode: String,
    val terminusName: String,
    val currentStopName: String,
    val tag: String,
) {
    SERIES_2800(
        chipLabel = "2800 · L.13",
        fleetLabel = "2815",
        lineCode = "13",
        terminusName = "Gran Madre",
        currentStopName = "Piazza Castello",
        tag = "debug_historic_preset_2800",
    ),
    LINE_7(
        chipLabel = "Linea 7",
        fleetLabel = "2592",
        lineCode = "7",
        terminusName = "Piazza Castello",
        currentStopName = "Piazza Vittorio Veneto",
        tag = "debug_historic_preset_line7",
    ),
    BOTH(
        chipLabel = "7 + 2800",
        fleetLabel = "2840",
        lineCode = "7",
        terminusName = "Piazza Castello",
        currentStopName = "Via Po",
        tag = "debug_historic_preset_both",
    ),
}

/**
 * Zero-side-effect preview dialog opened from the hidden debug console so the developer can
 * inspect the vintage Turin tram livery, tap the tram miniature for the light brass-bell haptic,
 * and expand the heritage detail pill without waiting for a live 2800 or Line 7 run.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoricTramDebugPreviewDialog(
    routeColorPalette: RouteColorPalette,
    colorByDirection: Boolean,
    onDismiss: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val vintageAccent = if (isExpressive && !isDarkSurface) Color(0xFF8A6118) else Color(0xFFF3D78C)
    var selectedPreset by remember { mutableStateOf(HistoricPreviewPreset.SERIES_2800) }
    var simulateDepot by remember { mutableStateOf(false) }

    val nowMillis = remember(selectedPreset, simulateDepot) { System.currentTimeMillis() }
    val previewBus = remember(selectedPreset, simulateDepot, nowMillis) {
        BusVehicle(
            entityId = "debug_historic_${selectedPreset.name}",
            vehicleId = "debug_historic_${selectedPreset.fleetLabel}_${selectedPreset.lineCode}",
            label = selectedPreset.fleetLabel,
            rawRouteId = "${selectedPreset.lineCode}U",
            lineCode = selectedPreset.lineCode,
            tripId = "debug_historic_trip",
            directionId = 0,
            latitude = 45.0691,
            longitude = 7.6889,
            bearing = 78f,
            speedKmh = if (simulateDepot) 0f else 21f,
            timestampSeconds = (nowMillis / 1000L) - 4L,
            stopId = "DEBUG_STOP",
            status = if (simulateDepot) VehicleStopStatus.STOPPED_AT else VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "Anteprima Debug",
            contributingSources = setOf("Anteprima Debug"),
            lastMovedAtMillis = if (simulateDepot) null else nowMillis - 3_000L,
            stationarySinceMillis = if (simulateDepot) nowMillis - 60_000L else null,
            fetchedAtMillis = nowMillis,
        )
    }
    val previewHealth = remember(simulateDepot) {
        VehicleHealthAssessment(
            depotName = if (simulateDepot) "Deposito GTT Tortona" else null,
            isStaleGps = false,
            isStuck = false,
            isOffRoute = false,
            gpsAgeSeconds = 4L,
            stationarySeconds = if (simulateDepot) 60L else null,
            isAtTerminus = false,
            terminusStopName = null,
        )
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = vintageAccent,
        maxWidth = 520.dp,
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag("historic_tram_preview_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Anteprima tram storico",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextHero,
                    )
                    Text(
                        text = "Tocca il tram per sentire il campanello e il tagliando perforato per aprire la nota.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                    )
                }
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi anteprima tram storico", "Close historic tram preview"),
                    onClick = dismissModal,
                    modifier = Modifier.testTag("close_historic_preview_dialog"),
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HistoricPreviewPreset.entries.forEach { preset ->
                    val selected = preset == selectedPreset
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .glassInteractive(
                                interactionSource = interaction,
                                hapticKind = LightHapticKind.TAP_SOFT,
                                enableHoverScale = false,
                                onClick = { selectedPreset = preset },
                            )
                            .testTag(preset.tag),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    if (selected) vintageAccent.copy(alpha = 0.22f) else GlassPillFill,
                                    RoundedCornerShape(999.dp),
                                )
                                .border(
                                    1.dp,
                                    if (selected) vintageAccent.copy(alpha = 0.72f) else GlassPillBorder,
                                    RoundedCornerShape(999.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = preset.chipLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) vintageAccent else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                val depotInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .glassInteractive(
                            interactionSource = depotInteraction,
                            hapticKind = LightHapticKind.TAP_SOFT,
                            enableHoverScale = false,
                            onClick = { simulateDepot = !simulateDepot },
                        )
                        .testTag("debug_historic_toggle_depot"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (simulateDepot) ToBusThemeTokens.amberInk.copy(alpha = 0.20f) else GlassPillFill,
                                RoundedCornerShape(999.dp),
                            )
                            .border(
                                1.dp,
                                if (simulateDepot) ToBusThemeTokens.amberInk.copy(alpha = 0.65f) else GlassPillBorder,
                                RoundedCornerShape(999.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (simulateDepot) "Deposito: ON" else "Deposito",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (simulateDepot) ToBusThemeTokens.amberInk else TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }

            SelectedBusInspectorCard(
                bus = previewBus,
                isExternal = false,
                isLightBasemap = !isDarkSurface,
                resolvedDirectionId = 0,
                health = previewHealth,
                terminusName = selectedPreset.terminusName,
                currentStopName = selectedPreset.currentStopName,
                nowMillis = nowMillis,
                colorByDirection = colorByDirection,
                routeColorPalette = routeColorPalette,
                onSwitchToLine = null,
                onRecenterBus = null,
                onClose = dismissModal,
                drawContainerSurface = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
