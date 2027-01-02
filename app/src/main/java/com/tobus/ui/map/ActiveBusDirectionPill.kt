// Fleet vehicle chip pill colored by direction and live vehicle health status.
package com.tobus.ui.map

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.core.isTurinMetroLine
import com.tobus.core.isTurinTramLine
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassFastSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.realGlass
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.stopsearch.StopSearchGrouping
import com.tobus.ui.theme.OverlayBusPillLightBottom
import com.tobus.ui.theme.OverlayBusPillLightTop
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.vehiclecard.formatCompactAge

@Composable
internal fun ActiveBusDirectionGlassPill(
    bus: BusVehicle,
    health: VehicleHealthAssessment,
    nowMillis: Long,
    directionAccent: Color?,
    isSelected: Boolean,
    isLightBasemap: Boolean = false,
    distanceMeters: Int? = null,
    directionLabel: String? = null,
    showFleetLabelWithDistance: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val freshness = bus.freshness(nowMillis)
    val indicatorColor = when {
        health.isInDepot -> amberInk
        health.isOffRoute -> amberInk
        health.showBlockedWarningOnMap -> ToBusThemeTokens.redTextInk
        health.isAtTerminus -> directionAccent ?: ToBusThemeTokens.secondaryAccent
        freshness == VehicleFreshness.LIVE -> liveEmerald
        else -> amberInk
    }
    val statusTag: String? = when {
        health.isInDepot -> tr("Deposito", "Depot")
        health.isOffRoute -> tr("Fuori linea", "Off-route")
        health.isStuck -> health.stationarySeconds?.let {
            tr("Fermo ${formatCompactAge(it)}", "Stalled ${formatCompactAge(it)}")
        } ?: tr("Fermo", "Stalled")
        health.showBlockedWarningOnMap -> bus.gpsAgeSeconds(nowMillis)?.let {
            tr("GPS ${formatCompactAge(it)}", "GPS ${formatCompactAge(it)}")
        } ?: tr("GPS fermo", "GPS frozen")
        health.isAtTerminus -> tr("Capolinea", "Terminus")
        health.isOnDetour -> tr("In deviazione", "On detour")
        freshness != VehicleFreshness.LIVE -> bus.gpsAgeSeconds(nowMillis)?.let {
            formatCompactAge(it)
        }
        else -> null
    }

    val safeDistanceMeters = distanceMeters?.coerceAtLeast(0)
    val formattedDistance = remember(safeDistanceMeters) {
        safeDistanceMeters?.let(StopSearchGrouping::formatDistanceMeters)
    }
    val primaryText = formattedDistance ?: "#${bus.label}"
    val secondaryTag: String? = when {
        statusTag != null -> statusTag
        formattedDistance != null && showFleetLabelWithDistance && bus.label.isNotBlank() -> "#${bus.label}"
        else -> null
    }
    val secondaryIsStatus = statusTag != null
    val vehicleIcon = remember(bus.lineCode) { ToBusIcons.vehicleForLine(bus.lineCode) }
    val vehicleTypeWord = when {
        isTurinMetroLine(bus.lineCode) -> tr("Metro", "Metro")
        isTurinTramLine(bus.lineCode) -> tr("Tram", "Tram")
        else -> tr("Bus", "Bus")
    }
    val distanceA11y = formattedDistance?.let {
        tr("a $it da te", "$it away")
    }
    val directionA11y = directionLabel?.takeIf { it.isNotBlank() }?.let {
        tr("direzione $it", "towards $it")
    }
    val pillContentDescription = buildString {
        append(vehicleTypeWord)
        if (bus.label.isNotBlank()) {
            append(' ')
            append(bus.label)
        }
        if (distanceA11y != null) {
            append(", ")
            append(distanceA11y)
        }
        if (directionA11y != null) {
            append(", ")
            append(directionA11y)
        }
        if (statusTag != null) {
            append(", ")
            append(statusTag)
        }
    }
    val labelLargeStyle = MaterialTheme.typography.labelLarge
    val primaryTextStyle = remember(labelLargeStyle, formattedDistance != null) {
        if (formattedDistance != null) {
            labelLargeStyle.copy(fontFeatureSettings = "tnum")
        } else {
            labelLargeStyle
        }
    }

    val isDimmed = health.isInDepot || health.showBlockedWarningOnMap || health.isOffRoute
    val pillShape = RoundedCornerShape(999.dp)
    val interaction = remember { MutableInteractionSource() }

    if (isExpressive) {
        val busCorner by animateDpAsState(
            targetValue = if (isSelected) 12.dp else 22.dp,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_bus_chip_corner_${bus.vehicleId}",
        )
        val expShape = RoundedCornerShape(busCorner)
        val chrome = expressiveMapControlChrome(
            tone = when {
                isSelected -> ExpressiveMapChromeTone.PRIMARY_SOLID
                isDimmed -> ExpressiveMapChromeTone.MUTED_NEUTRAL
                else -> ExpressiveMapChromeTone.NEUTRAL
            },
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = when {
                isSelected -> 9.dp
                isDimmed -> 5.dp
                else -> 7.dp
            },
        )
        val labelColor = when {
            isSelected -> colorScheme.onPrimary
            isDimmed -> colorScheme.onSurfaceVariant
            else -> colorScheme.onSurface
        }
        val targetBorderColor = when {
            !isSelected && !isDimmed && directionAccent != null ->
                lerp(chrome.borderColor, directionAccent, 0.58f)
            else -> chrome.borderColor
        }
        val targetBorderWidth = if (!isSelected && !isDimmed && directionAccent != null) {
            maxOf(chrome.borderWidth, 1.35.dp)
        } else {
            chrome.borderWidth
        }
        val animatedBg by animateColorAsState(
            targetValue = chrome.containerColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_bg_${bus.vehicleId}",
        )
        val animatedBorder by animateColorAsState(
            targetValue = targetBorderColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_border_${bus.vehicleId}",
        )
        val animatedLabel by animateColorAsState(
            targetValue = labelColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_label_${bus.vehicleId}",
        )
        Box(
            modifier = modifier
                .testTag("bus_chip_${bus.vehicleId}")
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = pillContentDescription
                    role = Role.Button
                    selected = isSelected
                }
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.SELECT_BUS,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .shadow(elevation = chrome.shadowElevation, shape = expShape, clip = false)
                    .background(animatedBg, expShape)
                    .border(targetBorderWidth, animatedBorder, expShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .graphicsLayer { alpha = if (isDimmed && !isSelected) 0.84f else 1f },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val dotFill = directionAccent ?: indicatorColor
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(
                            color = dotFill,
                            shape = CircleShape,
                        )
                        .then(
                            if (isSelected) {
                                Modifier.border(1.25.dp, colorScheme.onPrimary, CircleShape)
                            } else if (!ToBusThemeTokens.isDarkSurface) {
                                Modifier.border(0.75.dp, colorScheme.outline.copy(alpha = 0.55f), CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
                Icon(
                    imageVector = vehicleIcon,
                    contentDescription = null,
                    tint = animatedLabel,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = primaryText,
                    style = primaryTextStyle,
                    color = animatedLabel,
                    maxLines = 1,
                )
                if (secondaryTag != null) {
                    val secondaryColor = when {
                        isSelected -> colorScheme.onPrimary.copy(alpha = 0.88f)
                        !secondaryIsStatus -> colorScheme.onSurfaceVariant
                        health.isAtTerminus -> colorScheme.onSurfaceVariant
                        else -> indicatorColor
                    }
                    Text(
                        text = "· $secondaryTag",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryColor,
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }

    val smokedBaseBrush = remember(isSelected, isLightBasemap) {
        when {
            isSelected && isLightBasemap -> Brush.verticalGradient(
                colors = listOf(Color(0xE0212A3B), Color(0xD8151C29)),
            )
            isSelected -> Brush.verticalGradient(
                colors = listOf(Color(0xEB1D2230), Color(0xE811141E)),
            )
            isLightBasemap -> Brush.verticalGradient(
                colors = listOf(OverlayBusPillLightTop, OverlayBusPillLightBottom),
            )
            else -> Brush.verticalGradient(
                colors = listOf(Color(0xDD171B26), Color(0xD80E1119)),
            )
        }
    }

    val glassTintBrush = remember(directionAccent, isSelected, isDimmed, isLightBasemap) {
        if (directionAccent == null) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(if (isSelected || isLightBasemap) 0x1EFFFFFF else 0x12FFFFFF),
                    Color.Transparent,
                ),
            )
        } else {
            val topAlpha = when {
                isSelected && !isDimmed -> 0.28f
                isSelected -> 0.18f
                !isDimmed -> if (isLightBasemap) 0.20f else 0.16f
                else -> 0.08f
            }
            val endAlpha = when {
                isSelected && !isDimmed -> 0.06f
                else -> 0.01f
            }
            Brush.verticalGradient(
                colors = listOf(
                    directionAccent.copy(alpha = topAlpha),
                    directionAccent.copy(alpha = endAlpha),
                ),
            )
        }
    }

    val borderBrush = remember(directionAccent, isSelected, isDimmed, isLightBasemap) {
        when {
            directionAccent == null -> liquidGlassRimBrush(
                topAlpha = when {
                    isSelected -> 0.72f
                    isDimmed -> 0.28f
                    isLightBasemap -> 0.40f
                    else -> 0.46f
                },
                midAlpha = if (isDimmed) 0.10f else 0.16f,
                bottomAlpha = if (isDimmed) 0.18f else 0.26f,
            )
            isSelected -> liquidGlassTintedRimBrush(
                accent = directionAccent,
                topWhiteAlpha = 0.85f,
                midAccentAlpha = 0.48f,
                bottomAccentAlpha = 0.82f,
            )
            else -> liquidGlassTintedRimBrush(
                accent = directionAccent,
                topWhiteAlpha = if (isDimmed) 0.26f else if (isLightBasemap) 0.42f else 0.48f,
                midAccentAlpha = if (isDimmed) 0.12f else 0.28f,
                bottomAccentAlpha = if (isDimmed) 0.18f else 0.46f,
            )
        }
    }
    val pillElevation by animateDpAsState(
        targetValue = if (isSelected) 9.dp else LiquidGlassElevation.MapChip,
        animationSpec = if (isReducedMotion) snap() else liquidGlassFastSpec(),
        label = "glass_bus_pill_elevation_${bus.vehicleId}",
    )

    Box(
        modifier = modifier
            .testTag("bus_chip_${bus.vehicleId}")
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = pillContentDescription
                role = Role.Button
                selected = isSelected
            }
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.SELECT_BUS,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .shadow(elevation = pillElevation, shape = pillShape, clip = false)
                .clip(pillShape)
                .then(
                    if (isRealGlass()) {
                        Modifier.realGlass({ 99.dp }, veil = Color(if (isSelected) 0xA010141F else 0x8C10141F))
                    } else {
                        Modifier
                            .background(smokedBaseBrush, pillShape)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                    },
                )
                .background(glassTintBrush, pillShape)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = directionAccent ?: Color.White,
                )
                .border(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    brush = borderBrush,
                    shape = pillShape,
                )
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(
                        color = (directionAccent ?: indicatorColor).copy(
                            alpha = if (isDimmed && !isSelected) 0.72f else 1f,
                        ),
                        shape = CircleShape,
                    )
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = if (isSelected) 0.72f else 0.34f),
                        shape = CircleShape,
                    ),
            )
            Icon(
                imageVector = vehicleIcon,
                contentDescription = null,
                tint = if (isDimmed && !isSelected) TextSubtitle else TextPrimary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = primaryText,
                style = primaryTextStyle,
                color = if (isDimmed && !isSelected) TextSubtitle else TextPrimary,
                maxLines = 1,
            )
            if (secondaryTag != null) {
                Text(
                    text = "· $secondaryTag",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (secondaryIsStatus) indicatorColor else TextSubtitle,
                    maxLines = 1,
                )
            }
        }
    }
}
