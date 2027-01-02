package com.tobus.ui.vehiclecard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.illustration.HistoricGoldDivider
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.illustration.historicTramCardOrnament

/** Where the vehicle goes: an arrow, in the colour its direction has on the map, so the name cannot be taken for where it is. */
@Composable
internal fun VehicleDestinationTitle(destination: String, accent: Color, style: TextStyle, color: Color) {
    val spoken = tr("Verso $destination", "To $destination")
    Row(
        modifier = Modifier
            .testTag("selected_bus_direction_badge")
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Filled as the markers on the map: a bare amber arrow was pale on the white card
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(color = accent, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = if (accent.luminance() > 0.3f) Color(0xFF10141C) else Color.White,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = destination,
            style = style,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Floating Liquid Glass inspector card shown when tapping a vehicle on [MapScreen].
 */
@Composable
internal fun SelectedBusInspectorCard(
    bus: BusVehicle,
    isExternal: Boolean,
    isLightBasemap: Boolean,
    resolvedDirectionId: Int?,
    health: VehicleHealthAssessment,
    terminusName: String?,
    currentStopName: String?,
    terminusDeparture: TerminusDepartureInfo? = null,
    crowdingAlert: ServiceAlertInfo? = null,
    isCrowded: Boolean = crowdingAlert != null || bus.isOccupancyCrowded,
    nowMillis: Long,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    onSwitchToLine: (() -> Unit)?,
    isFollowingBus: Boolean = true,
    onRecenterBus: (() -> Unit)? = null,
    onClose: () -> Unit,
    drawContainerSurface: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val values = rememberVehicleCardValues(
        bus = bus,
        isExternal = isExternal,
        resolvedDirectionId = resolvedDirectionId,
        health = health,
        terminusName = terminusName,
        currentStopName = currentStopName,
        nowMillis = nowMillis,
        colorByDirection = colorByDirection,
        routeColorPalette = routeColorPalette,
    )
    val isExpressive = values.isExpressive
    val badgeAccent = values.badgeAccent
    val shortTerminus = values.shortTerminus
    val isActuallyStationary = values.isActuallyStationary
    val historicTramInfo = values.historicTramInfo
    val wheelchairAccess = values.wheelchairAccess
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric

    val busCardContent: @Composable () -> Unit = {
        val headerDragModifier = LocalDynamicIslandHeaderDragModifier.current
        Column(
            modifier = Modifier
                .then(
                    if (isHistoricCard) {
                        Modifier.historicTramCardOrnament(isLightExpressive = isLightHistoric)
                    } else {
                        Modifier
                    },
                )
                .then(headerDragModifier)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Header. Whoever taps a vehicle wants to know where it goes: the destination is the title, the fleet number
            // stays small beside the line. A historic tram is there for the vehicle itself, and keeps its number first.
            val destinationFirst = shortTerminus != null && !isHistoricCard
            val isTramVehicle = bus.isTram()
            var showHistoricNote by remember(bus.vehicleId) { mutableStateOf(false) }
            var showWheelchairNote by remember(bus.vehicleId) { mutableStateOf(false) }
            val isVehicleMoving = !isActuallyStationary &&
                !health.isAtTerminus &&
                !health.isInDepot &&
                !health.isOffRoute &&
                !health.showBlockedWarningOnMap
            val vehicleTitleText = if (isTramVehicle) {
                tr("Tram #${bus.label}", "Tram #${bus.label}")
            } else {
                tr("Vettura #${bus.label}", "Bus #${bus.label}")
            }
            if (isExpressive) {
                VehicleCardExpressiveHeader(
                    bus = bus,
                    health = health,
                    values = values,
                    destinationFirst = destinationFirst,
                    isTramVehicle = isTramVehicle,
                    isVehicleMoving = isVehicleMoving,
                    isCrowded = isCrowded,
                    vehicleTitleText = vehicleTitleText,
                    onSwitchToLine = onSwitchToLine,
                    isFollowingBus = isFollowingBus,
                    onRecenterBus = onRecenterBus,
                    onClose = onClose,
                )
            } else {
                VehicleCardGlassHeader(
                    bus = bus,
                    health = health,
                    values = values,
                    destinationFirst = destinationFirst,
                    isTramVehicle = isTramVehicle,
                    isVehicleMoving = isVehicleMoving,
                    isCrowded = isCrowded,
                    vehicleTitleText = vehicleTitleText,
                    onSwitchToLine = onSwitchToLine,
                    isFollowingBus = isFollowingBus,
                    onRecenterBus = onRecenterBus,
                    onClose = onClose,
                )
            }

            // Ornamental gold diamond divider for historic trams; subtle specular hairline otherwise
            if (isHistoricCard) {
                HistoricGoldDivider(
                    isLightExpressive = isLightHistoric,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else if (!isExpressive) {
                val dividerBrush = remember {
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, Color(0x2AFFFFFF), Color.Transparent),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(0.75.dp)
                        .background(dividerBrush),
                )
            }

            VehicleCardStatusStrip(
                health = health,
                terminusDeparture = terminusDeparture,
                nowMillis = nowMillis,
                values = values,
            )

            val isReducedMotion = LocalToBusReducedMotion.current
            VehicleCardTelemetryRow(
                bus = bus,
                health = health,
                values = values,
                isReducedMotion = isReducedMotion,
                isCrowded = isCrowded,
                showWheelchairNote = showWheelchairNote,
                onToggleWheelchairNote = { showWheelchairNote = !showWheelchairNote },
            )

            // Optional inline accessibility note toggled by tapping the wheelchair badge
            if (wheelchairAccess != null) {
                VehicleCardWheelchairNote(
                    bus = bus,
                    wheelchairAccess = wheelchairAccess,
                    values = values,
                    isReducedMotion = isReducedMotion,
                    drawContainerSurface = drawContainerSurface,
                    showWheelchairNote = showWheelchairNote,
                )
            }

            // Vintage perforated paper ticket stub for historic Turin trams (ATTS/GTT & series 2800-2902)
            if (historicTramInfo != null) {
                VehicleCardHistoricTicket(
                    bus = bus,
                    historicTramInfo = historicTramInfo,
                    values = values,
                    isReducedMotion = isReducedMotion,
                    drawContainerSurface = drawContainerSurface,
                    showHistoricNote = showHistoricNote,
                    onToggleHistoricNote = { showHistoricNote = !showHistoricNote },
                )
            }

            VehicleCardSourcesFooter(
                bus = bus,
                values = values,
            )
        }
    }
    if (drawContainerSurface) {
        if (isHistoricCard) {
            val cardShape = RoundedCornerShape(24.dp)
            val cardBrush = Brush.verticalGradient(
                colors = if (isLightHistoric) {
                    listOf(HistoricTramPalette.LightParchmentTop, HistoricTramPalette.LightParchmentBottom)
                } else {
                    listOf(HistoricTramPalette.BurgundyTop, HistoricTramPalette.BurgundyBottom)
                },
            )
            Box(
                modifier = modifier
                    .clip(cardShape)
                    .background(cardBrush, cardShape)
                    .border(
                        width = 0.95.dp,
                        color = if (isLightHistoric) {
                            HistoricTramPalette.LightBorderGold.copy(alpha = 0.42f)
                        } else {
                            HistoricTramPalette.AntiqueGold.copy(alpha = 0.46f)
                        },
                        shape = cardShape,
                    )
                    .testTag("selected_bus_card"),
            ) {
                busCardContent()
            }
        } else {
            LiquidGlassOverlaySurface(
                isLightBasemap = isLightBasemap,
                accentTint = badgeAccent,
                shape = RoundedCornerShape(24.dp),
                modifier = modifier.testTag("selected_bus_card"),
            ) {
                busCardContent()
            }
        }
    } else {
        Box(modifier = modifier.testTag("selected_bus_card")) {
            busCardContent()
        }
    }
}

internal fun formatCompactAge(seconds: Long): String {
    return when {
        seconds < 60L -> "${seconds}s"
        seconds < 3600L -> "${seconds / 60}m"
        else -> "${seconds / 3600}h"
    }
}

internal fun formatDetailedAge(seconds: Long): String {
    val suffix = tr("fa", "ago")
    return when {
        seconds < 60L -> "${seconds}s $suffix"
        seconds < 3600L -> {
            val m = seconds / 60L
            val s = seconds % 60L
            "${m}m ${s}s $suffix"
        }
        else -> "${seconds / 3600L}h $suffix"
    }
}

internal fun formatTerminusDepartureHint(
    info: TerminusDepartureInfo,
    nowMillis: Long,
): String? {
    val diffSec = info.departureEpochSeconds - (nowMillis / 1000L)
    val maxOverdueSec = if (info.isExactVehicleTrip) {
        com.tobus.data.timetable.GtfsStaticTerminusDepartures.TERMINUS_EXACT_OVERDUE_GRACE_SECONDS
    } else {
        com.tobus.data.timetable.GtfsStaticTerminusDepartures.TERMINUS_GENERIC_OVERDUE_GRACE_SECONDS
    }
    if (diffSec < -maxOverdueSec || diffSec > 60L * 60L) return null
    val minutes = (diffSec / 60L).toInt()
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ITALY).apply {
        timeZone = java.util.TimeZone.getTimeZone("Europe/Rome")
    }.format(java.util.Date(info.departureEpochSeconds * 1000L))
    val rel = when {
        diffSec >= 60L -> tr("tra $minutes min", "in $minutes min")
        diffSec > -60L -> tr("a breve", "soon")
        else -> tr("in ritardo", "delayed")
    }
    return when {
        info.isExactVehicleTrip && info.isRealtime ->
            tr("Partenza live · $clock ($rel)", "Live departure · $clock ($rel)")
        info.isExactVehicleTrip ->
            tr("Corsa assegnata · $clock ($rel)", "Assigned trip · $clock ($rel)")
        else ->
            tr("Prossima da orario · $clock ($rel)", "Next on timetable · $clock ($rel)")
    }
}

