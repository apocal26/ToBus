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
internal fun VehicleDestinationTitle(destination: String, accent: Color, style: TextStyle, color: Color) {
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
    val isDarkSurface = values.isDarkSurface
    val colorScheme = values.colorScheme
    val liveEmerald = values.liveEmerald
    val amberInk = values.amberInk
    val warningText = values.warningText
    val ageSeconds = values.ageSeconds
    val badgeAccent = values.badgeAccent
    val shortTerminus = values.shortTerminus
    val shortCurrentStop = values.shortCurrentStop
    val shortTerminusStop = values.shortTerminusStop
    val stationarySeconds = values.stationarySeconds
    val isActuallyStationary = values.isActuallyStationary
    val historicTramInfo = values.historicTramInfo
    val wheelchairAccess = values.wheelchairAccess
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric
    val effectiveWarningRedInk = values.effectiveWarningRedInk
    val freshness = values.freshness
    val freshnessColor = values.freshnessColor
    val historicAccent = values.historic.accent
    val historicTitleInk = values.historic.titleInk
    val historicBodyInk = values.historic.bodyInk
    val historicSubtitleInk = values.historic.subtitleInk
    val historicPillBg = values.historic.pillBg
    val historicPillBorder = values.historic.pillBorder
    val historicActionFillActive = values.historic.actionFillActive
    val historicActionBorderActive = values.historic.actionBorderActive
    val historicActionFillIdle = values.historic.actionFillIdle
    val historicActionBorderIdle = values.historic.actionBorderIdle
    val effectiveCardAccent = values.effectiveCardAccent
    val effectiveTitleColor = values.effectiveTitleColor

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

