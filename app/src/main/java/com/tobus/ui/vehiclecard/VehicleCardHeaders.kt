// Material Expressive and Liquid Glass header rows for SelectedBusInspectorCard (kept separate by design).
package com.tobus.ui.vehiclecard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.BusVehicle
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.StopHeaderGhostActionButton
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.illustration.InteractiveVehicleBadge
import com.tobus.ui.theme.TextSubtitle

@OptIn(ExperimentalLayoutApi::class)
@Composable
@NonRestartableComposable
internal fun VehicleCardExpressiveHeader(
    bus: BusVehicle,
    health: VehicleHealthAssessment,
    values: VehicleCardValues,
    destinationFirst: Boolean,
    isTramVehicle: Boolean,
    isVehicleMoving: Boolean,
    isCrowded: Boolean,
    vehicleTitleText: String,
    onSwitchToLine: (() -> Unit)?,
    isFollowingBus: Boolean,
    onRecenterBus: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val colorScheme = values.colorScheme
    val badgeAccent = values.badgeAccent
    val shortTerminus = values.shortTerminus
    val warningText = values.warningText
    val historicTramInfo = values.historicTramInfo
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric
    val historicAccent = values.historic.accent
    val historicBodyInk = values.historic.bodyInk
    val historicActionFillActive = values.historic.actionFillActive
    val historicActionBorderActive = values.historic.actionBorderActive
    val historicActionFillIdle = values.historic.actionFillIdle
    val historicActionBorderIdle = values.historic.actionBorderIdle
    val effectiveCardAccent = values.effectiveCardAccent
    val effectiveTitleColor = values.effectiveTitleColor

    val linePill: @Composable RowScope.() -> Unit = {
        if (onSwitchToLine != null) {
            val switchInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .glassInteractive(
                        interactionSource = switchInteraction,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onSwitchToLine,
                    )
                    .background(colorScheme.tertiaryContainer, RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
                    .testTag("switch_to_external_line_button"),
            ) {
                Text(
                    text = tr("Passa a ${lineDisplayName(bus.lineCode)} ↗", "Switch to ${lineDisplayName(bus.lineCode)} ↗"),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .background(
                        if (isHistoricCard) {
                            if (isLightHistoric) HistoricTramPalette.LightBurgundyInk else HistoricTramPalette.BurgundyChassisDark
                        } else {
                            colorScheme.primary
                        },
                        RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isHistoricCard) {
                            Modifier.border(0.9.dp, historicAccent, RoundedCornerShape(999.dp))
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
                    .testTag("selected_bus_line_badge"),
            ) {
                Text(
                    text = tr("Linea ${lineDisplayName(bus.lineCode)}", "Line ${lineDisplayName(bus.lineCode)}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHistoricCard) HistoricTramPalette.AntiqueGoldBright else colorScheme.onPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 15.dp, top = 10.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InteractiveVehicleBadge(
            isTram = isTramVehicle,
            badgeAccent = badgeAccent,
            isMoving = isVehicleMoving,
            speedKmh = bus.speedKmh,
            isAtTerminus = health.isAtTerminus,
            isInDepot = health.isInDepot,
            hasWarning = warningText != null && !health.isInDepot,
            isCrowded = isCrowded,
            vehicleKey = bus.vehicleId,
            isHistoricTram = historicTramInfo != null,
            modifier = Modifier.testTag("selected_bus_icon_badge"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (destinationFirst) {
                VehicleDestinationTitle(
                    destination = shortTerminus.orEmpty().removeSuffix(" Cap"), // GTT's "Cap" says terminus, as the title does
                    accent = badgeAccent,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-0.25).sp),
                    color = effectiveTitleColor,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    linePill()
                    Text(
                        text = vehicleTitleText,
                        style = MaterialTheme.typography.labelMedium,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("selected_bus_title"),
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = vehicleTitleText,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 17.sp,
                            lineHeight = 21.sp,
                            letterSpacing = if (isHistoricCard) 0.1.sp else (-0.25).sp,
                            fontFamily = if (isHistoricCard) FontFamily.Serif else MaterialTheme.typography.titleLarge.fontFamily,
                        ),
                        color = effectiveTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("selected_bus_title"),
                    )
                    linePill()
                }
                if (shortTerminus != null) {
                    Row(
                        modifier = Modifier.testTag("selected_bus_direction_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(color = effectiveCardAccent, shape = CircleShape),
                        )
                        Text(
                            text = "→ $shortTerminus",
                            style = MaterialTheme.typography.labelMedium,
                            color = historicBodyInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onRecenterBus != null) {
                val followActiveColor = if (isHistoricCard) {
                    if (isLightHistoric) HistoricTramPalette.LightBurgundyInk else HistoricTramPalette.AntiqueGoldBright
                } else {
                    colorScheme.primary
                }
                StopHeaderGhostActionButton(
                    icon = ToBusIcons.MyLocation,
                    contentDescription = if (isFollowingBus) {
                        tr("Telecamera agganciata al mezzo", "Following bus")
                    } else {
                        tr("Ricentra e segui mezzo", "Recenter and follow bus")
                    },
                    tint = when {
                        isHistoricCard && isFollowingBus -> followActiveColor
                        isHistoricCard -> if (isLightHistoric) HistoricTramPalette.TicketInkMuted else HistoricTramPalette.WarmIvory.copy(alpha = 0.80f)
                        isFollowingBus -> followActiveColor
                        else -> colorScheme.onSurfaceVariant
                    },
                    iconSize = 18.dp,
                    buttonWidth = 48.dp,
                    buttonHeight = 48.dp,
                    discSize = if (isHistoricCard) 34.dp else 30.dp,
                    showSubtleBackdrop = isHistoricCard,
                    activeHaloColor = if (isFollowingBus) {
                        if (isHistoricCard) historicAccent else followActiveColor
                    } else {
                        Color.Unspecified
                    },
                    forceCircleShape = isHistoricCard,
                    backdropFillOverride = when {
                        isHistoricCard && isFollowingBus -> historicActionFillActive
                        isHistoricCard -> historicActionFillIdle
                        else -> Color.Unspecified
                    },
                    backdropBorderOverride = when {
                        isHistoricCard && isFollowingBus -> historicActionBorderActive
                        isHistoricCard -> historicActionBorderIdle
                        else -> Color.Unspecified
                    },
                    hapticKind = LightHapticKind.SELECT_BUS,
                    onClick = onRecenterBus,
                    modifier = Modifier.testTag("follow_bus_button"),
                )
            }
            if (!LocalClosesFromHandle.current) {
                StopHeaderGhostActionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = if (isHistoricCard) {
                        if (isLightHistoric) HistoricTramPalette.TicketInk else HistoricTramPalette.WarmIvory.copy(alpha = 0.88f)
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    iconSize = 16.dp,
                    buttonWidth = 48.dp,
                    buttonHeight = 48.dp,
                    discSize = if (isHistoricCard) 34.dp else 30.dp,
                    showSubtleBackdrop = true,
                    forceCircleShape = isHistoricCard,
                    backdropFillOverride = if (isHistoricCard) historicActionFillIdle else Color.Unspecified,
                    backdropBorderOverride = if (isHistoricCard) historicActionBorderIdle else Color.Unspecified,
                    hapticKind = LightHapticKind.SHEET_CLOSE,
                    onClick = onClose,
                    modifier = Modifier.testTag("close_bus_card_button"),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
@NonRestartableComposable
internal fun VehicleCardGlassHeader(
    bus: BusVehicle,
    health: VehicleHealthAssessment,
    values: VehicleCardValues,
    destinationFirst: Boolean,
    isTramVehicle: Boolean,
    isVehicleMoving: Boolean,
    isCrowded: Boolean,
    vehicleTitleText: String,
    onSwitchToLine: (() -> Unit)?,
    isFollowingBus: Boolean,
    onRecenterBus: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val badgeAccent = values.badgeAccent
    val shortTerminus = values.shortTerminus
    val warningText = values.warningText
    val historicTramInfo = values.historicTramInfo
    val isHistoricCard = values.isHistoricCard
    val historicAccent = values.historic.accent
    val historicBodyInk = values.historic.bodyInk
    val historicActionFillActive = values.historic.actionFillActive
    val historicActionBorderActive = values.historic.actionBorderActive
    val historicActionFillIdle = values.historic.actionFillIdle
    val historicActionBorderIdle = values.historic.actionBorderIdle
    val effectiveCardAccent = values.effectiveCardAccent
    val effectiveTitleColor = values.effectiveTitleColor

    val linePill: @Composable RowScope.() -> Unit = {
        val badgeRim = remember(effectiveCardAccent) {
            liquidGlassTintedRimBrush(
                accent = effectiveCardAccent,
                topWhiteAlpha = 0.58f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.52f,
            )
        }
        if (onSwitchToLine != null) {
            val switchInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .glassInteractive(
                        interactionSource = switchInteraction,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onSwitchToLine,
                    )
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (isHistoricCard) {
                            HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.92f)
                        } else {
                            badgeAccent.copy(alpha = 0.22f)
                        },
                        RoundedCornerShape(999.dp),
                    )
                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                    .liquidGlassSpecularPress(
                        switchInteraction,
                        tint = if (isHistoricCard) HistoricTramPalette.AntiqueGoldBright else badgeAccent,
                    )
                    .border(0.85.dp, badgeRim, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("switch_to_external_line_button"),
            ) {
                Text(
                    text = tr("Passa a ${lineDisplayName(bus.lineCode)} ↗", "Switch to ${lineDisplayName(bus.lineCode)} ↗"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHistoricCard) HistoricTramPalette.AntiqueGoldBright else badgeAccent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .background(
                        if (isHistoricCard) {
                            HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.92f)
                        } else {
                            badgeAccent.copy(alpha = 0.16f)
                        },
                        RoundedCornerShape(999.dp),
                    )
                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                    .border(0.85.dp, badgeRim, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 1.5.dp),
            ) {
                Text(
                    text = tr("Linea ${lineDisplayName(bus.lineCode)}", "Line ${lineDisplayName(bus.lineCode)}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isHistoricCard) HistoricTramPalette.AntiqueGoldBright else badgeAccent,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 15.dp, top = 10.dp, end = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InteractiveVehicleBadge(
            isTram = isTramVehicle,
            badgeAccent = badgeAccent,
            isMoving = isVehicleMoving,
            speedKmh = bus.speedKmh,
            isAtTerminus = health.isAtTerminus,
            isInDepot = health.isInDepot,
            hasWarning = warningText != null && !health.isInDepot,
            isCrowded = isCrowded,
            vehicleKey = bus.vehicleId,
            isHistoricTram = historicTramInfo != null,
            modifier = Modifier.testTag("selected_bus_icon_badge"),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            if (destinationFirst) {
                VehicleDestinationTitle(
                    destination = shortTerminus.orEmpty().removeSuffix(" Cap"), // GTT's "Cap" says terminus, as the title does
                    accent = badgeAccent,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 22.sp),
                    color = effectiveTitleColor,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    linePill()
                    Text(
                        text = vehicleTitleText,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("selected_bus_title"),
                    )
                }
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = vehicleTitleText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = if (isHistoricCard) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                            letterSpacing = if (isHistoricCard) 0.2.sp else MaterialTheme.typography.titleMedium.letterSpacing,
                        ),
                        color = effectiveTitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("selected_bus_title"),
                    )
                    linePill()
                }
                if (shortTerminus != null) {
                    Row(
                        modifier = Modifier.testTag("selected_bus_direction_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(
                                    color = effectiveCardAccent,
                                    shape = CircleShape,
                                ),
                        )
                        Text(
                            text = "→ $shortTerminus",
                            style = MaterialTheme.typography.labelMedium,
                            color = historicBodyInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onRecenterBus != null) {
                StopHeaderGhostActionButton(
                    icon = ToBusIcons.MyLocation,
                    contentDescription = if (isFollowingBus) {
                        tr("Telecamera agganciata al mezzo", "Following bus")
                    } else {
                        tr("Ricentra e segui mezzo", "Recenter and follow bus")
                    },
                    tint = when {
                        isHistoricCard && isFollowingBus -> HistoricTramPalette.AntiqueGoldBright
                        isHistoricCard -> HistoricTramPalette.WarmIvory.copy(alpha = 0.80f)
                        isFollowingBus -> badgeAccent
                        else -> TextSubtitle.copy(alpha = 0.78f)
                    },
                    iconSize = 18.dp,
                    buttonWidth = 48.dp,
                    buttonHeight = 48.dp,
                    discSize = if (isHistoricCard) 34.dp else 32.dp,
                    showSubtleBackdrop = isHistoricCard,
                    activeHaloColor = if (isFollowingBus) {
                        if (isHistoricCard) historicAccent else badgeAccent
                    } else {
                        Color.Unspecified
                    },
                    forceCircleShape = isHistoricCard,
                    backdropFillOverride = when {
                        isHistoricCard && isFollowingBus -> historicActionFillActive
                        isHistoricCard -> historicActionFillIdle
                        else -> Color.Unspecified
                    },
                    backdropBorderOverride = when {
                        isHistoricCard && isFollowingBus -> historicActionBorderActive
                        isHistoricCard -> historicActionBorderIdle
                        else -> Color.Unspecified
                    },
                    hapticKind = LightHapticKind.SELECT_BUS,
                    onClick = onRecenterBus,
                    modifier = Modifier.testTag("follow_bus_button"),
                )
            }
            if (!LocalClosesFromHandle.current) {
                StopHeaderGhostActionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = if (isHistoricCard) HistoricTramPalette.WarmIvory.copy(alpha = 0.88f) else TextSubtitle.copy(alpha = 0.88f),
                    iconSize = 16.dp,
                    buttonWidth = 48.dp,
                    buttonHeight = 48.dp,
                    discSize = if (isHistoricCard) 34.dp else 32.dp,
                    showSubtleBackdrop = true,
                    forceCircleShape = isHistoricCard,
                    backdropFillOverride = if (isHistoricCard) historicActionFillIdle else Color.Unspecified,
                    backdropBorderOverride = if (isHistoricCard) historicActionBorderIdle else Color.Unspecified,
                    hapticKind = LightHapticKind.SHEET_CLOSE,
                    onClick = onClose,
                    modifier = Modifier.testTag("close_bus_card_button"),
                )
            }
        }
    }
}
