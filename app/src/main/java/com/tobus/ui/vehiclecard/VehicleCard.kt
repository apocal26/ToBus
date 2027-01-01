package com.tobus.ui.vehiclecard

import com.tobus.data.preferences.isVehicleSourcesShown
import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.data.model.fleet.GttFleetAccessibility
import com.tobus.data.timetable.GtfsStaticTerminusDepartures
import com.tobus.core.GttIdentifiers
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.R
import com.tobus.core.AppLocale
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.expressive.ExpressiveCookie7Shape
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveOrganicBadge
import com.tobus.ui.expressive.ExpressiveStatusPill
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.HistoricGoldDivider
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.illustration.InteractiveVehicleBadge
import com.tobus.ui.illustration.VintageTramTicketStub
import com.tobus.ui.illustration.historicTramCardOrnament
import com.tobus.ui.glass.StopHeaderGhostActionButton
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Where the vehicle goes, with the dot in the colour its direction has on the map. */
@Composable
private fun VehicleDestinationTitle(destination: String, accent: Color, style: TextStyle, color: Color) {
    val spoken = tr("Verso $destination", "To $destination")
    Row(
        modifier = Modifier
            .testTag("selected_bus_direction_badge")
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color = accent, shape = CircleShape),
        )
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
@OptIn(ExperimentalLayoutApi::class)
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val cyanInk = ToBusThemeTokens.cyanInk
    val isItalian = AppLocale.isItalian()
    val warningText = remember(health, isItalian) { health.warningMessage() }
    val ageSeconds = bus.gpsAgeSeconds(nowMillis)
    val isAltDir = colorByDirection && resolvedDirectionId == 1
    val badgeAccent = when {
        isExternal -> liveEmerald
        isAltDir -> Color(routeColorPalette.secondaryArgb)
        else -> Color(routeColorPalette.primaryArgb)
    }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val shortCurrentStop = remember(currentStopName) {
        currentStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
    val shortTerminusStop = remember(health.terminusStopName) {
        health.terminusStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }

    val stationarySeconds = remember(bus.stationarySinceMillis, nowMillis) {
        val since = bus.stationarySinceMillis ?: return@remember 0L
        ((nowMillis - since) / 1000L).coerceAtLeast(0L)
    }
    val isActuallyStationary = stationarySeconds >= 25L

    val historicTramInfo = remember(bus.lineCode, bus.label, isItalian) {
        GttHistoricTrams.resolveHistoricTramInfo(bus.lineCode, bus.label)
    }
    val wheelchairAccess = remember(bus.lineCode, bus.label) {
        GttFleetAccessibility.resolveWheelchairAccessibility(bus.lineCode, bus.label)
    }
    val isHistoricCard = historicTramInfo != null
    val isLightHistoric = isHistoricCard && isExpressive && !isDarkSurface
    val effectiveWarningRedInk = ToBusThemeTokens.redTextInk
    val freshness = bus.freshness(nowMillis)
    val freshnessColor = when {
        health.showBlockedWarningOnMap -> effectiveWarningRedInk
        health.isInDepot || health.isOffRoute -> amberInk
        freshness == VehicleFreshness.LIVE -> liveEmerald
        else -> amberInk
    }
    val historicAccent = if (isLightHistoric) HistoricTramPalette.LightBorderGold else HistoricTramPalette.AntiqueGold
    val historicTitleInk = if (isLightHistoric) HistoricTramPalette.LightBurgundyInk else HistoricTramPalette.WarmIvory
    val historicBodyInk = if (isLightHistoric) HistoricTramPalette.TicketInk else HistoricTramPalette.WarmCream
    val historicSubtitleInk = if (isLightHistoric) HistoricTramPalette.TicketInkMuted else HistoricTramPalette.AntiqueGoldSoft.copy(alpha = 0.88f)
    val historicPillBg = if (isLightHistoric) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.07f)
    } else {
        HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.56f)
    }
    val historicPillBorder = Color.Transparent
    val historicActionFillActive = if (isLightHistoric) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.14f)
    } else {
        HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.48f)
    }
    val historicActionBorderActive = if (isLightHistoric) {
        HistoricTramPalette.LightBorderGold.copy(alpha = 0.50f)
    } else {
        HistoricTramPalette.AntiqueGold.copy(alpha = 0.48f)
    }
    val historicActionFillIdle = if (isLightHistoric) {
        HistoricTramPalette.LightBurgundyInk.copy(alpha = 0.06f)
    } else {
        HistoricTramPalette.BurgundyChassisDark.copy(alpha = 0.52f)
    }
    val historicActionBorderIdle = Color.Transparent
    val effectiveCardAccent = if (isHistoricCard) historicAccent else badgeAccent
    val effectiveTitleColor = if (isHistoricCard) historicTitleInk else TextPrimary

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
                                        fontFamily = if (isHistoricCard) androidx.compose.ui.text.font.FontFamily.Serif else MaterialTheme.typography.titleLarge.fontFamily,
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
            } else {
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
                                        fontFamily = if (isHistoricCard) androidx.compose.ui.text.font.FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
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

            // 2. Single Contextual Location / Health Strip (borderless tonal block in Expressive)
            if (warningText != null) {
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
                        text = warningText,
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

            // 3. Unified Telemetry Row: Live/GPS + Motion/Delay on left, source cleanly anchored right
            val isReducedMotion = LocalToBusReducedMotion.current
            val shouldPulse = !health.isInDepot &&
                !health.isOffRoute &&
                !health.showBlockedWarningOnMap &&
                freshness == VehicleFreshness.LIVE
            // Periodic calm radar heartbeat: smooth 780ms GPU-only pulse followed by 1.65s idle rest (0 FPS)
            // instead of locking 120Hz displays at continuous full frame rate while the card sits open.
            val lifecycleOwner = LocalLifecycleOwner.current
            var isLifecycleResumed by remember(lifecycleOwner) {
                mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            }
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, _ ->
                    isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val pulseProgress = remember { Animatable(0f) }
            LaunchedEffect(shouldPulse, isReducedMotion, isLifecycleResumed) {
                if (!shouldPulse || isReducedMotion || !isLifecycleResumed) {
                    pulseProgress.snapTo(0f)
                    return@LaunchedEffect
                }
                while (true) {
                    pulseProgress.snapTo(0f)
                    pulseProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 780, easing = FastOutSlowInEasing),
                    )
                    pulseProgress.snapTo(0f)
                    delay(1_650L)
                }
            }

            val signalLabel = when {
                warningText != null -> "GPS"
                freshness == VehicleFreshness.LIVE -> "Live"
                else -> tr("Segnale lento", "Slow signal")
            }
            val ageDisplay = ageSeconds?.let(::formatDetailedAge) ?: tr("N/D", "N/A")

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Signal freshness pill (warm burgundy-gold pill on historic cards; neutral tonal otherwise)
                val useHistoricSignalStyle = isHistoricCard && !health.showBlockedWarningOnMap
                val expressiveSignalBg = when {
                    health.showBlockedWarningOnMap -> colorScheme.errorContainer
                    isHistoricCard -> historicPillBg
                    else -> colorScheme.surfaceContainerHighest
                }
                val expressiveSignalFg = when {
                    health.showBlockedWarningOnMap -> colorScheme.onErrorContainer
                    isHistoricCard -> historicTitleInk
                    else -> colorScheme.onSurface
                }
                val expressiveSignalDot = if (health.showBlockedWarningOnMap) {
                    colorScheme.error
                } else {
                    freshnessColor
                }
                Row(
                    modifier = Modifier
                        .then(
                            when {
                                useHistoricSignalStyle -> Modifier
                                    .background(historicPillBg, RoundedCornerShape(999.dp))
                                    .then(
                                        if (!isExpressive) {
                                            Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .border(0.8.dp, historicPillBorder, RoundedCornerShape(999.dp))
                                isExpressive -> Modifier.background(expressiveSignalBg, RoundedCornerShape(999.dp))
                                else -> {
                                    val signalRim = remember(freshnessColor) {
                                        liquidGlassTintedRimBrush(
                                            accent = freshnessColor,
                                            topWhiteAlpha = 0.48f,
                                            midAccentAlpha = 0.24f,
                                            bottomAccentAlpha = 0.38f,
                                        )
                                    }
                                    Modifier
                                        .background(freshnessColor.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        .border(0.85.dp, signalRim, RoundedCornerShape(999.dp))
                                }
                            },
                        )
                        .padding(horizontal = if (isExpressive) 11.dp else 9.dp, vertical = if (isExpressive) 5.dp else 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier.size(11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (shouldPulse) {
                            Box(
                                modifier = Modifier
                                    .size(6.5.dp)
                                    .graphicsLayer {
                                        if (isReducedMotion) {
                                            scaleX = 1.45f
                                            scaleY = 1.45f
                                            alpha = 0.28f
                                        } else {
                                            val p = pulseProgress.value
                                            if (p <= 0.001f || p >= 0.999f) {
                                                scaleX = 1f
                                                scaleY = 1f
                                                alpha = 0f
                                            } else {
                                                val s = 1f + p * 1.15f
                                                scaleX = s
                                                scaleY = s
                                                alpha = (if (p < 0.2f) p / 0.2f else (1f - p) / 0.8f)
                                                    .coerceIn(0f, 1f) * 0.68f
                                            }
                                        }
                                    }
                                    .background(if (isExpressive) expressiveSignalDot else freshnessColor, CircleShape),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(if (isExpressive) 7.dp else 6.5.dp)
                                .background(if (isExpressive) expressiveSignalDot else freshnessColor, CircleShape),
                        )
                    }
                    Text(
                        text = signalLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            useHistoricSignalStyle -> freshnessColor
                            isExpressive -> expressiveSignalFg
                            else -> freshnessColor
                        },
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            useHistoricSignalStyle -> historicSubtitleInk
                            isExpressive -> expressiveSignalFg.copy(alpha = 0.65f)
                            else -> TextSubtitle
                        },
                    )
                    Text(
                        text = ageDisplay,
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            useHistoricSignalStyle -> historicBodyInk
                            isExpressive -> expressiveSignalFg
                            else -> TextBody
                        },
                        modifier = Modifier.testTag("selected_bus_age_text"),
                    )
                }

                // Calm neutral movement tag (warm burgundy-gold pill on historic cards)
                if (warningText == null && !health.isAtTerminus) {
                    val moveDotColor = if (isActuallyStationary) amberInk else liveEmerald
                    val moveLabel = if (isActuallyStationary) {
                        tr("Fermo · ${formatCompactAge(stationarySeconds)}", "Stopped · ${formatCompactAge(stationarySeconds)}")
                    } else {
                        tr("In movimento", "Moving")
                    }
                    if (isHistoricCard) {
                        Row(
                            modifier = Modifier
                                .background(historicPillBg, RoundedCornerShape(999.dp))
                                .then(
                                    if (!isExpressive) {
                                        Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .border(0.8.dp, historicPillBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = if (isExpressive) 11.dp else 9.dp, vertical = if (isExpressive) 5.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.5.dp)
                                    .background(moveDotColor, CircleShape),
                            )
                            Text(
                                text = moveLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = historicTitleInk,
                                maxLines = 1,
                            )
                        }
                    } else if (isExpressive) {
                        ExpressiveStatusPill(
                            text = moveLabel,
                            containerColor = colorScheme.surfaceContainerHighest,
                            contentColor = colorScheme.onSurface,
                            dotColor = moveDotColor,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .background(Color(0x14FFFFFF), RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(0.8.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(moveDotColor, CircleShape),
                            )
                            Text(
                                text = moveLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextBody,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Discreet icon-only wheelchair indicator for verified Turin tram & GTT low-floor bus series
                if (wheelchairAccess != null) {
                    val isAccessible = wheelchairAccess == GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE
                    val isTramVehicle = bus.isTram()
                    val accessCd = if (isAccessible) {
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
                    val accessTint = when {
                        isHistoricCard && !isAccessible -> if (isLightHistoric) {
                            Color(0xFFB3261E)
                        } else {
                            Color(0xFFFF8A8A)
                        }
                        isHistoricCard -> if (isLightHistoric) HistoricTramPalette.TicketInk else HistoricTramPalette.WarmIvory
                        isAccessible && isExpressive -> colorScheme.onSurfaceVariant
                        isAccessible -> TextBody
                        else -> effectiveWarningRedInk
                    }
                    val wheelchairInteraction = remember { MutableInteractionSource() }
                    val activeWheelchairBg by animateColorAsState(
                        targetValue = when {
                            showWheelchairNote && isHistoricCard -> historicActionFillActive
                            isHistoricCard -> historicPillBg
                            showWheelchairNote && isExpressive -> colorScheme.secondaryContainer
                            isExpressive -> colorScheme.surfaceContainerHighest
                            showWheelchairNote -> accessTint.copy(alpha = 0.22f)
                            else -> Color(0x14FFFFFF)
                        },
                        animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                        label = "wheelchair_badge_bg",
                    )
                    val activeWheelchairBorder by animateColorAsState(
                        targetValue = when {
                            showWheelchairNote && isHistoricCard -> historicActionBorderActive
                            isHistoricCard -> historicPillBorder
                            showWheelchairNote && isExpressive -> accessTint.copy(alpha = 0.42f)
                            isExpressive -> Color.Transparent
                            showWheelchairNote -> accessTint.copy(alpha = 0.56f)
                            else -> Color.Transparent
                        },
                        animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                        label = "wheelchair_badge_border",
                    )
                    val activeWheelchairTint by animateColorAsState(
                        targetValue = when {
                            showWheelchairNote && isExpressive && isAccessible && !isHistoricCard -> colorScheme.onSecondaryContainer
                            else -> accessTint
                        },
                        animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                        label = "wheelchair_badge_tint",
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .clip(RoundedCornerShape(999.dp))
                            .semantics { role = Role.Button }
                            .glassInteractive(
                                interactionSource = wheelchairInteraction,
                                enableHoverScale = false,
                                hapticKind = LightHapticKind.TAP_SOFT,
                            ) { showWheelchairNote = !showWheelchairNote }
                            .then(
                                when {
                                    isHistoricCard -> Modifier
                                        .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                        .then(
                                            if (!isExpressive) {
                                                Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .border(0.8.dp, activeWheelchairBorder, RoundedCornerShape(999.dp))
                                    isExpressive -> Modifier
                                        .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                        .then(
                                            if (showWheelchairNote) {
                                                Modifier.border(0.9.dp, activeWheelchairBorder, RoundedCornerShape(999.dp))
                                            } else {
                                                Modifier
                                            },
                                        )
                                    else -> Modifier
                                        .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        .border(
                                            0.8.dp,
                                            if (showWheelchairNote) activeWheelchairBorder else Color.White.copy(alpha = 0.22f),
                                            RoundedCornerShape(999.dp),
                                        )
                                },
                            )
                            .padding(
                                horizontal = if (isExpressive) 8.dp else 7.dp,
                                vertical = if (isExpressive) 5.dp else 4.dp,
                            )
                            .testTag("bus_wheelchair_badge"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isAccessible) ToBusIcons.Accessible else ToBusIcons.NotAccessible,
                            contentDescription = accessCd,
                            tint = activeWheelchairTint,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                // Compact single-line crowding pill when GTT reports active capacity saturation or FULL occupancy
                if (isCrowded) {
                    val crowdLabel = tr("Mezzo pieno · posti non garantiti", "Crowded · seats not guaranteed")
                    val crowdAccent = ToBusThemeTokens.orangeInk
                    val crowdRim = remember(crowdAccent) {
                        liquidGlassTintedRimBrush(
                            accent = crowdAccent,
                            topWhiteAlpha = 0.52f,
                            midAccentAlpha = 0.28f,
                            bottomAccentAlpha = 0.46f,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .then(
                                when {
                                    isHistoricCard -> Modifier
                                        .background(
                                            if (isLightHistoric) crowdAccent.copy(alpha = 0.14f) else HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.42f),
                                            RoundedCornerShape(999.dp),
                                        )
                                        .border(0.8.dp, crowdAccent.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
                                    isExpressive -> Modifier.background(colorScheme.tertiaryContainer, RoundedCornerShape(999.dp))
                                    else -> Modifier
                                        .background(crowdAccent.copy(alpha = 0.15f), RoundedCornerShape(999.dp))
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        .border(0.85.dp, crowdRim, RoundedCornerShape(999.dp))
                                },
                            )
                            .padding(
                                horizontal = if (isExpressive) 10.dp else 9.dp,
                                vertical = if (isExpressive) 5.dp else 4.dp,
                            )
                            .testTag("bus_crowding_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = ToBusIcons.Groups,
                            contentDescription = null,
                            tint = when {
                                isHistoricCard -> historicAccent
                                isExpressive -> colorScheme.onTertiaryContainer
                                else -> crowdAccent
                            },
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = crowdLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                isHistoricCard -> historicTitleInk
                                isExpressive -> colorScheme.onTertiaryContainer
                                else -> crowdAccent
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Optional inline accessibility note toggled by tapping the wheelchair badge
            if (wheelchairAccess != null) {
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

            // Vintage perforated paper ticket stub for historic Turin trams (ATTS/GTT & series 2800-2902)
            if (historicTramInfo != null) {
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
                        onClick = { showHistoricNote = !showHistoricNote },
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
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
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
                    textAlign = if (isHistoricCard) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("bus_sources_footer"),
                )
            }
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

