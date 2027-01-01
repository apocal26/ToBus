// Expandable wheelchair accessibility note, vintage tram ticket stub, and data sources footer for SelectedBusInspectorCard.
package com.tobus.ui.vehiclecard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.GttIdentifiers
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAccessibility
import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.preferences.isVehicleSourcesShown
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.illustration.VintageTramTicketStub
import com.tobus.ui.theme.TextSubtitle

@Composable
@NonRestartableComposable
internal fun VehicleCardWheelchairNote(
    bus: BusVehicle,
    wheelchairAccess: GttFleetAccessibility.VehicleWheelchairAccess,
    values: VehicleCardValues,
    isReducedMotion: Boolean,
    drawContainerSurface: Boolean,
    showWheelchairNote: Boolean,
) {
    val isExpressive = values.isExpressive
    val colorScheme = values.colorScheme
    val isHistoricCard = values.isHistoricCard
    val historicPillBg = values.historic.pillBg
    val historicActionBorderActive = values.historic.actionBorderActive
    val historicSubtitleInk = values.historic.subtitleInk

    val isAccessible = wheelchairAccess == GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE
    val isTramVehicle = bus.isTram()
    val accessExplanation = if (isAccessible) {
        if (isTramVehicle) {
            tr(
                "Tram a pianale ribassato, accessibile in sedia a rotelle (soggetto a funzionalità pedana)",
                "Low-floor tram, wheelchair accessible (subject to ramp availability)",
            )
        } else {
            tr(
                "Bus a pianale ribassato, accessibile in sedia a rotelle (soggetto a funzionalità pedana)",
                "Low-floor bus, wheelchair accessible (subject to ramp availability)",
            )
        }
    } else {
        tr(
            "Tram a pianale alto con gradini, non accessibile in sedia a rotelle",
            "High-floor tram with steps, not wheelchair accessible",
        )
    }
    val noteCaptionBg = when {
        isHistoricCard -> historicPillBg
        isExpressive -> colorScheme.surfaceContainerHigh
        else -> Color(0x14FFFFFF)
    }
    val noteCaptionBorder = when {
        isHistoricCard -> historicActionBorderActive.copy(alpha = 0.42f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.45f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val noteCaptionTextColor = when {
        isHistoricCard -> historicSubtitleInk
        isExpressive -> colorScheme.onSurfaceVariant
        else -> TextSubtitle
    }
    AnimatedVisibility(
        visible = showWheelchairNote,
        enter = when {
            isReducedMotion -> fadeIn(tween(80))
            !drawContainerSurface -> fadeIn(tween(190, delayMillis = 55, easing = FastOutSlowInEasing)) +
                slideInVertically(
                    animationSpec = if (isExpressive) {
                        ExpressiveMotion.fastSpatial()
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 420f)
                    },
                    initialOffsetY = { -it / 4 },
                )
            else -> fadeIn(tween(180, delayMillis = 40, easing = FastOutSlowInEasing)) +
                expandVertically(
                    animationSpec = if (isExpressive) {
                        ExpressiveMotion.fastSpatial()
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 400f)
                    },
                )
        },
        exit = when {
            isReducedMotion -> fadeOut(tween(80))
            !drawContainerSurface -> fadeOut(tween(95, easing = FastOutSlowInEasing))
            else -> fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                shrinkVertically(animationSpec = tween(150, easing = FastOutSlowInEasing))
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(noteCaptionBg, RoundedCornerShape(12.dp))
                .border(0.8.dp, noteCaptionBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Text(
                text = accessExplanation,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 15.sp),
                color = noteCaptionTextColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bus_wheelchair_detail_text"),
            )
        }
    }
}

@Composable
@NonRestartableComposable
internal fun VehicleCardHistoricTicket(
    bus: BusVehicle,
    historicTramInfo: GttHistoricTrams.HistoricTramInfo,
    values: VehicleCardValues,
    isReducedMotion: Boolean,
    drawContainerSurface: Boolean,
    showHistoricNote: Boolean,
    onToggleHistoricNote: () -> Unit,
) {
    val isExpressive = values.isExpressive
    val historicSubtitleInk = values.historic.subtitleInk

    val fleetDigits = bus.label.trim().filter { it.isDigit() }
    val normalizedLine = GttIdentifiers.normalizeGttLineCode(bus.lineCode)
    val stubCode = if (fleetDigits.isNotEmpty()) fleetDigits else "L.${normalizedLine.ifBlank { "7" }}"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        VintageTramTicketStub(
            stubCode = stubCode,
            title = historicTramInfo.ticketTitle,
            subtitle = historicTramInfo.ticketSubtitle,
            stampText = historicTramInfo.stampText,
            onClick = onToggleHistoricNote,
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(
            visible = showHistoricNote,
            enter = when {
                isReducedMotion -> fadeIn(tween(80))
                !drawContainerSurface -> fadeIn(tween(190, delayMillis = 55, easing = FastOutSlowInEasing)) +
                    slideInVertically(
                        animationSpec = if (isExpressive) {
                            ExpressiveMotion.fastSpatial()
                        } else {
                            spring(dampingRatio = 0.84f, stiffness = 420f)
                        },
                        initialOffsetY = { -it / 4 },
                    )
                else -> fadeIn(tween(180, delayMillis = 40, easing = FastOutSlowInEasing)) +
                    expandVertically(
                        animationSpec = if (isExpressive) {
                            ExpressiveMotion.fastSpatial()
                        } else {
                            spring(dampingRatio = 0.84f, stiffness = 400f)
                        },
                    )
            },
            exit = when {
                isReducedMotion -> fadeOut(tween(80))
                !drawContainerSurface -> fadeOut(tween(95, easing = FastOutSlowInEasing))
                else -> fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                    shrinkVertically(animationSpec = tween(150, easing = FastOutSlowInEasing))
            },
        ) {
            Text(
                text = historicTramInfo.detailText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Serif,
                ),
                color = historicSubtitleInk,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 4.dp, top = 7.dp, bottom = 2.dp)
                    .testTag("historic_tram_detail_text"),
            )
        }
    }
}

@Composable
@NonRestartableComposable
internal fun VehicleCardSourcesFooter(
    bus: BusVehicle,
    values: VehicleCardValues,
) {
    val isExpressive = values.isExpressive
    val colorScheme = values.colorScheme
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric
    val historicSubtitleInk = values.historic.subtitleInk

    // Only for who checks the data: names like "MaTO Live" say nothing to a passenger, and "GTT" made ToBus look official
    val context = LocalContext.current
    val showSources = remember(bus.vehicleId) { ToBusPreferences.getInstance(context).isVehicleSourcesShown() }
    if (showSources && bus.contributingSources.isNotEmpty()) {
        Text(
            // The Italian name is also the key the merge of the sources works with: translated only here
            text = bus.contributingSources.joinToString(" · ") {
                if (it == "GTT Ufficiale") tr("GTT Ufficiale", "GTT Official") else it
            },
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
            ),
            color = when {
                isHistoricCard -> historicSubtitleInk.copy(alpha = if (isLightHistoric) 0.84f else 0.78f)
                isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                else -> TextSubtitle.copy(alpha = 0.68f)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (isHistoricCard) TextAlign.Center else TextAlign.Start,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("bus_sources_footer"),
        )
    }
}
