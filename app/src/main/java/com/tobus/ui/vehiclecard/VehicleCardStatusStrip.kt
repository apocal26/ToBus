// Contextual health warning, terminus status, and nearby stop strip for SelectedBusInspectorCard.
package com.tobus.ui.vehiclecard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

@Composable
@NonRestartableComposable
internal fun VehicleCardStatusStrip(
    health: VehicleHealthAssessment,
    terminusDeparture: TerminusDepartureInfo?,
    nowMillis: Long,
    values: VehicleCardValues,
) {
    val isExpressive = values.isExpressive
    val isDarkSurface = values.isDarkSurface
    val colorScheme = values.colorScheme
    val amberInk = values.amberInk
    val warningText = values.warningText
    val badgeAccent = values.badgeAccent
    val shortTerminus = values.shortTerminus
    val shortCurrentStop = values.shortCurrentStop
    val shortTerminusStop = values.shortTerminusStop
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric
    val effectiveWarningRedInk = values.effectiveWarningRedInk
    val historicAccent = values.historic.accent
    val historicTitleInk = values.historic.titleInk
    val historicBodyInk = values.historic.bodyInk
    val historicSubtitleInk = values.historic.subtitleInk
    val historicPillBg = values.historic.pillBg

    // 2. Single Contextual Location / Health Strip (borderless tonal block in Expressive)
    val detourText = if (health.isOnDetour && !health.isAtTerminus) {
        tr("In deviazione, sulla strada disegnata sulla mappa.", "On detour, along the road drawn on the map.")
    } else {
        null
    }
    val stripText = warningText ?: detourText
    if (stripText != null) {
        val warnColor = if (health.showBlockedWarningOnMap) effectiveWarningRedInk else amberInk
        val warnShape = RoundedCornerShape(if (isExpressive) 18.dp else 12.dp)
        val warnGlassRim = remember(warnColor) {
            liquidGlassTintedRimBrush(
                accent = warnColor,
                topWhiteAlpha = 0.52f,
                midAccentAlpha = 0.30f,
                bottomAccentAlpha = 0.48f,
            )
        }
        val warnBgExpressive = when {
            isHistoricCard && health.showBlockedWarningOnMap ->
                if (isLightHistoric) colorScheme.errorContainer else HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.88f)
            isHistoricCard ->
                if (isLightHistoric) lerp(HistoricTramPalette.LightParchmentBottom, amberInk, 0.14f) else HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.78f)
            health.showBlockedWarningOnMap -> colorScheme.errorContainer
            else -> lerp(colorScheme.surfaceContainerHighest, amberInk, if (isDarkSurface) 0.22f else 0.16f)
        }
        val warnBorderExpressive = when {
            isHistoricCard && health.showBlockedWarningOnMap ->
                if (isLightHistoric) Color.Transparent else effectiveWarningRedInk.copy(alpha = 0.56f)
            isHistoricCard ->
                (if (isLightHistoric) HistoricTramPalette.LightBorderGold else HistoricTramPalette.AntiqueGold).copy(alpha = 0.48f)
            health.showBlockedWarningOnMap -> Color.Transparent
            else -> amberInk.copy(alpha = if (isDarkSurface) 0.34f else 0.38f)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(color = warnBgExpressive, shape = warnShape)
                            .then(
                                if (warnBorderExpressive != Color.Transparent) {
                                    Modifier.border(0.9.dp, warnBorderExpressive, warnShape)
                                } else {
                                    Modifier
                                },
                            )
                    } else {
                        Modifier
                            .background(
                                if (isHistoricCard && !health.showBlockedWarningOnMap) {
                                    HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.74f)
                                } else {
                                    warnColor.copy(alpha = 0.14f)
                                },
                                warnShape,
                            )
                            .background(LiquidGlassBrushes.CardTopSheenBrush, warnShape)
                            .border(0.85.dp, warnGlassRim, warnShape)
                    },
                )
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .testTag("bus_health_warning"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = ToBusIcons.WarningAmber,
                contentDescription = null,
                tint = when {
                    isExpressive && isHistoricCard && !isLightHistoric && health.showBlockedWarningOnMap -> effectiveWarningRedInk
                    isExpressive && health.showBlockedWarningOnMap -> colorScheme.onErrorContainer
                    isExpressive -> amberInk
                    else -> warnColor
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stripText,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    isHistoricCard -> if (isLightHistoric && health.showBlockedWarningOnMap) colorScheme.onErrorContainer else historicBodyInk
                    isExpressive && health.showBlockedWarningOnMap -> colorScheme.onErrorContainer
                    else -> TextPrimary
                },
                modifier = Modifier.weight(1f),
            )
        }
    } else if (health.isAtTerminus) {
        val showStopInTerminusLabel = shortTerminusStop != null &&
            (!isHistoricCard || !shortTerminusStop.equals(shortTerminus, ignoreCase = true))
        val terminusLabel = if (showStopInTerminusLabel) {
            tr("Al capolinea · $shortTerminusStop", "At terminus · $shortTerminusStop")
        } else {
            tr("Al capolinea", "At terminus")
        }
        val departureHint = remember(terminusDeparture, nowMillis / 15_000L) {
            terminusDeparture?.let { formatTerminusDepartureHint(it, nowMillis) }
        }
        val terminusShape = RoundedCornerShape(if (isExpressive) 16.dp else 11.dp)
        val terminusGlassRim = remember(badgeAccent) {
            liquidGlassTintedRimBrush(
                accent = badgeAccent,
                topWhiteAlpha = 0.44f,
                midAccentAlpha = 0.22f,
                bottomAccentAlpha = 0.36f,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .then(
                    when {
                        isHistoricCard -> Modifier.background(color = historicPillBg, shape = terminusShape)
                        isExpressive -> Modifier.background(color = colorScheme.secondaryContainer, shape = terminusShape)
                        else -> Modifier
                            .background(color = badgeAccent.copy(alpha = 0.12f), shape = terminusShape)
                            .background(LiquidGlassBrushes.CardTopSheenBrush, terminusShape)
                            .border(0.8.dp, terminusGlassRim, terminusShape)
                    },
                )
                .padding(horizontal = 12.dp, vertical = 9.dp)
                .testTag("bus_terminus_info"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = null,
                tint = when {
                    isHistoricCard -> historicAccent.copy(alpha = 0.84f)
                    isExpressive -> colorScheme.onSecondaryContainer
                    else -> badgeAccent
                },
                modifier = Modifier.size(17.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = terminusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        isHistoricCard -> historicTitleInk
                        isExpressive -> colorScheme.onSecondaryContainer
                        else -> TextPrimary
                    },
                    maxLines = if (isExpressive) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (departureHint != null) {
                    Text(
                        text = departureHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            isHistoricCard -> historicSubtitleInk
                            isExpressive -> colorScheme.onSecondaryContainer.copy(alpha = 0.80f)
                            else -> TextSubtitle
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("bus_terminus_departure_hint"),
                    )
                }
            }
        }
    } else if (shortCurrentStop != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(
                                if (isHistoricCard) historicPillBg else colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    } else {
                        Modifier
                    },
                )
                .testTag("bus_current_stop_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Place,
                contentDescription = null,
                tint = when {
                    isHistoricCard -> historicAccent
                    isExpressive -> colorScheme.primary
                    else -> badgeAccent
                },
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = tr("Presso $shortCurrentStop", "Near $shortCurrentStop"),
                style = if (isExpressive) {
                    MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                } else {
                    MaterialTheme.typography.bodyMedium
                },
                color = when {
                    isHistoricCard -> historicTitleInk
                    isExpressive -> colorScheme.onSurface
                    else -> TextPrimary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
