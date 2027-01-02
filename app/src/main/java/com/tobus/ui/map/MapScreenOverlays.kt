package com.tobus.ui.map

import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.timetable.StopLineTimetableContent
import com.tobus.ui.timetable.buildQuickAlertRequestFromTimetable
import com.tobus.ui.timetable.findActiveOneShotRuleForStopLine
import com.tobus.ui.vehiclecard.SelectedBusInspectorCard
import kotlin.math.roundToInt

@Composable
internal fun WideInspectorCardSlot(
    wideInspectorTarget: MapInspectorTarget,
    uiState: ToBusUiState,
    longRunningAlerts: List<ServiceAlertInfo> = emptyList(),
    isLightBasemap: Boolean,
    maxViewportHeight: Dp,
    isFollowingSelectedBus: Boolean,
    onSelectLine: (String) -> Unit,
    onSelectVehicle: (BusVehicle?) -> Unit,
    onSelectStop: (TransitStop?) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onRefreshStopArrivals: () -> Unit,
    onFocusArrivalBus: (StopArrival, Int) -> Unit,
    onOpenQuickAlert: (QuickOneShotAlertRequest) -> Unit,
    onOpenLineTimetable: (StopLineTimetableRequest) -> Unit = {},
    onDismissTimetable: () -> Unit = {},
    getFastCachedTimetable: (StopLineTimetableRequest, Int) -> StopLineDayTimetable? = { _, _ -> null },
    loadDayTimetable: suspend (StopLineTimetableRequest, Int) -> StopLineDayTimetable = { req, dayOffset ->
        StopLineDayTimetable(
            stopId = req.stop.stopId,
            lineCode = req.lineCode,
            dayOffset = dayOffset,
            dateYyyymmdd = 0,
            dayOfWeekCalendar = 1,
            dayOfMonth = 1,
            monthZeroBased = 0,
            departures = emptyList(),
            primaryHeadsign = req.headsign,
            sourceAvailable = false,
            isCalendarExpired = false,
        )
    },
) {
    val view = LocalView.current

var wideRenderedTarget by remember { mutableStateOf<MapInspectorTarget>(MapInspectorTarget.None) }
if (wideInspectorTarget !is MapInspectorTarget.None) {
    wideRenderedTarget = wideInspectorTarget
}

val isWideExpanded = wideInspectorTarget !is MapInspectorTarget.None

if (wideRenderedTarget !is MapInspectorTarget.None) {
    val palette = uiState.settings.routeColorPalette
    val colorByDir = uiState.settings.colorByDirection
    val wideAccent: Color? = when (val t = wideRenderedTarget) {
        MapInspectorTarget.None -> null
        is MapInspectorTarget.Bus -> when {
            t.isExternal -> AccentEmerald
            colorByDir && t.resolvedDirectionId == 1 -> Color(palette.secondaryArgb)
            else -> Color(palette.primaryArgb)
        }
        is MapInspectorTarget.Stop -> {
            if (colorByDir && t.stop.directionId == 1) {
                Color(palette.secondaryArgb)
            } else {
                Color(palette.primaryArgb)
            }
        }
        is MapInspectorTarget.StopTimetable -> {
            if (colorByDir && t.stop.directionId == 1) {
                Color(palette.secondaryArgb)
            } else {
                Color(palette.primaryArgb)
            }
        }
        is MapInspectorTarget.LinePicker -> null
    }
    val wideScrollMax = (maxViewportHeight - 238.dp).coerceIn(110.dp, 344.dp)
    val wideTimetableHeight = (maxViewportHeight - 208.dp).coerceIn(300.dp, 540.dp)
    val wideExpandedMaxWidth = if (wideRenderedTarget is MapInspectorTarget.StopTimetable) 440.dp else 408.dp

    val isWideHistoricBus = remember(wideRenderedTarget) {
        val busTarget = wideRenderedTarget as? MapInspectorTarget.Bus ?: return@remember false
        com.tobus.data.model.fleet.GttHistoricTrams.resolveHistoricTramInfo(
            busTarget.vehicle.lineCode,
            busTarget.vehicle.label,
        ) != null
    }
    val isWideLightHistoric = isWideHistoricBus &&
        ToBusThemeTokens.isExpressive &&
        !ToBusThemeTokens.isDarkSurface
    val effectiveWideAccent = if (isWideHistoricBus) {
        if (isWideLightHistoric) HistoricTramPalette.LightBorderGold else HistoricTramPalette.AntiqueGold
    } else {
        wideAccent
    }

    DynamicIslandMorphContainer(
        isExpanded = isWideExpanded,
        keepExpandedContentMounted = true,
        accentTint = effectiveWideAccent,
        isLightBasemap = isLightBasemap,
        maxAvailableHeight = maxViewportHeight,
        expandedSurfaceTopOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightParchmentTop
            else -> HistoricTramPalette.BurgundyTop
        },
        expandedSurfaceBottomOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightParchmentBottom
            else -> HistoricTramPalette.BurgundyBottom
        },
        expandedBorderOverride = when {
            !isWideHistoricBus -> null
            isWideLightHistoric -> HistoricTramPalette.LightBorderGold.copy(alpha = 0.42f)
            else -> HistoricTramPalette.AntiqueGold.copy(alpha = 0.46f)
        },
        onCollapseSettled = {
            if (wideInspectorTarget is MapInspectorTarget.None) {
                wideRenderedTarget = MapInspectorTarget.None
            }
        },
        dockWidth = 136.dp,
        dockHeight = 46.dp,
        dockCornerRadius = 26.dp,
        expandedCornerRadius = 24.dp,
        expandedHorizontalPadding = 0.dp,
        expandedMaxWidth = wideExpandedMaxWidth,
        horizontalAnchor = Alignment.End,
        hideShellWhenCollapsed = true,
        animateInitialExpand = true,
        allowEndEdgeDismiss = true,
        onSwipeDismiss = {
            when (wideRenderedTarget) {
                is MapInspectorTarget.Bus -> onSelectVehicle(null)
                is MapInspectorTarget.Stop -> onSelectStop(null)
                is MapInspectorTarget.StopTimetable -> {
                    onDismissTimetable()
                    onSelectStop(null)
                }
                is MapInspectorTarget.LinePicker, MapInspectorTarget.None -> Unit
            }
        },
        dockContent = null,
        expandedContent = {
            val isReducedMotion = com.tobus.ui.foundation.LocalToBusReducedMotion.current
            AnimatedContent(
                targetState = wideRenderedTarget,
                contentAlignment = Alignment.TopCenter,
                contentKey = { target ->
                    when (target) {
                        MapInspectorTarget.None -> "none"
                        is MapInspectorTarget.Bus -> "bus_${target.vehicle.vehicleId}"
                        is MapInspectorTarget.Stop -> "stop_${target.stop.stopId}"
                        is MapInspectorTarget.StopTimetable ->
                            "timetable_${target.request.stop.stopId}_${target.request.lineCode}"
                        is MapInspectorTarget.LinePicker -> "line_picker"
                    }
                },
                transitionSpec = {
                    val isDrillForward = initialState is MapInspectorTarget.Stop &&
                        targetState is MapInspectorTarget.StopTimetable
                    val isDrillBack = initialState is MapInspectorTarget.StopTimetable &&
                        targetState is MapInspectorTarget.Stop
                    when {
                        isReducedMotion || initialState is MapInspectorTarget.None || targetState is MapInspectorTarget.None ->
                            EnterTransition.None togetherWith ExitTransition.None

                        isDrillForward -> {
                            val enterAnim = fadeIn(tween(200, delayMillis = 35, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(235, easing = FastOutSlowInEasing)) { (it * 0.16f).roundToInt() }
                            val exitAnim = fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { -(it * 0.10f).roundToInt() }
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }

                        isDrillBack -> {
                            val enterAnim = fadeIn(tween(200, delayMillis = 35, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(tween(235, easing = FastOutSlowInEasing)) { -(it * 0.16f).roundToInt() }
                            val exitAnim = fadeOut(tween(110, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(170, easing = FastOutSlowInEasing)) { (it * 0.10f).roundToInt() }
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }

                        else -> {
                            val enterAnim = fadeIn(tween(170, delayMillis = 25, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.965f, animationSpec = tween(190, easing = FastOutSlowInEasing))
                            val exitAnim = fadeOut(tween(95))
                            enterAnim.togetherWith(exitAnim).using(
                                SizeTransform(clip = false) { _, _ -> snap() },
                            )
                        }
                    }
                },
                label = "wide_inspector_card_transition",
            ) { target ->
                when (target) {
                    MapInspectorTarget.None, is MapInspectorTarget.LinePicker -> Unit

                    is MapInspectorTarget.Bus -> {
                        val bus = target.vehicle
                        SelectedBusInspectorCard(
                            bus = bus,
                            isExternal = target.isExternal,
                            isLightBasemap = isLightBasemap,
                            resolvedDirectionId = target.resolvedDirectionId,
                            health = target.health,
                            terminusName = target.terminusName,
                            currentStopName = target.currentStopName,
                            terminusDeparture = target.terminusDeparture,
                            crowdingAlert = target.crowdingAlert,
                            isCrowded = target.isCrowded,
                            nowMillis = uiState.nowMillis,
                            colorByDirection = colorByDir,
                            routeColorPalette = palette,
                            onSwitchToLine = if (target.isExternal) {
                                { onSelectLine(bus.lineCode) }
                            } else {
                                null
                            },
                            isFollowingBus = isFollowingSelectedBus,
                            onRecenterBus = { onSelectVehicle(bus) },
                            onClose = { onSelectVehicle(null) },
                            drawContainerSurface = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is MapInspectorTarget.Stop -> {
                        val stop = target.stop
                        val oneShotRules = remember(uiState.stopArrivalAlertRules) {
                            uiState.stopArrivalAlertRules.filter { it.isOneShot }
                        }
                        SelectedStopArrivalsCard(
                            stop = stop,
                            terminusName = target.terminusName,
                            selectedLine = uiState.settings.selectedLine,
                            arrivals = target.arrivals,
                            isLoading = target.isLoading,
                            isFavorite = target.isFavorite,
                            isStopOnTrackedLine = target.isOnTrackedLine,
                            stopLines = uiState.selectedStopLines,
                            areFeedsUnreachable = uiState.areStopArrivalsUnknown,
                            isLightBasemap = isLightBasemap,
                            nowMillis = uiState.nowMillis,
                            colorByDirection = colorByDir,
                            routeColorPalette = palette,
                            maxScrollHeight = wideScrollMax,
                            oneShotRules = oneShotRules,
                            serviceAlerts = uiState.allAlerts,
                            olderAlerts = longRunningAlerts,
                            userLocation = uiState.userLocation,
                            activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
                            onQuickAlertLineClick = { lineCode, headsign, lineArrivals ->
                                onOpenQuickAlert(
                                    QuickOneShotAlertRequest(
                                        stop = stop,
                                        lineCode = lineCode,
                                        headsign = headsign,
                                        lineArrivals = lineArrivals,
                                    ),
                                )
                            },
                            onOpenLineTimetableClick = { lineCode, headsign, lineArrivals ->
                                onOpenLineTimetable(
                                    StopLineTimetableRequest(
                                        stop = stop,
                                        lineCode = lineCode,
                                        headsign = headsign,
                                        lineArrivals = lineArrivals,
                                    ),
                                )
                            },
                            onToggleFavorite = { onToggleFavoriteStop(stop) },
                            onRefresh = onRefreshStopArrivals,
                            onArrivalTap = onFocusArrivalBus,
                            onClose = { onSelectStop(null) },
                            drawContainerSurface = false,
                            animateBodySize = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is MapInspectorTarget.StopTimetable -> {
                        val req = target.request
                        val existingRule = remember(
                            uiState.stopArrivalAlertRules,
                            req.stop.stopId,
                            req.stop.displayCode,
                            req.lineCode,
                            uiState.nowMillis,
                        ) {
                            findActiveOneShotRuleForStopLine(
                                rules = uiState.stopArrivalAlertRules,
                                stopId = req.stop.stopId,
                                stopCode = req.stop.displayCode,
                                lineCode = req.lineCode,
                                nowMillis = uiState.nowMillis,
                            )
                        }
                        StopLineTimetableContent(
                            request = req,
                            serviceAlerts = uiState.allAlerts,
                            olderAlerts = longRunningAlerts,
                            nowMillis = uiState.nowMillis,
                            existingOneShotRule = existingRule,
                            isExistingOneShotLive = existingRule != null &&
                                existingRule.id in uiState.activeLiveAlertRuleIds,
                            getFastCachedTimetable = { dayOffset -> getFastCachedTimetable(req, dayOffset) },
                            loadDayTimetable = { dayOffset -> loadDayTimetable(req, dayOffset) },
                            onOpenQuickAlertForDeparture = { tappedDep ->
                                onOpenQuickAlert(
                                    buildQuickAlertRequestFromTimetable(
                                        request = req,
                                        stopArrivals = uiState.stopArrivals,
                                        tappedDeparture = tappedDep,
                                    ),
                                )
                            },
                            onBackToStop = onDismissTimetable,
                            onClosePanel = {
                                onDismissTimetable()
                                onSelectStop(null)
                            },
                            colorByDirection = colorByDir,
                            isInlineWidePanel = true,
                            dragDismissModifier = LocalDynamicIslandHeaderDragModifier.current,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(wideTimetableHeight),
                        )
                    }
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
}

@Composable
internal fun MapAttributionBadge(
    mapStyle: MapStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val isLightBasemap = !mapStyle.isDark
    val contentColor = when {
        mapStyle == MapStyle.SATELLITE -> Color.White.copy(alpha = 0.88f)
        isLightBasemap -> Color(0xFF0F172A).copy(alpha = 0.72f)
        else -> Color.White.copy(alpha = 0.52f)
    }
    val containerColor = when {
        mapStyle == MapStyle.SATELLITE -> Color.Black.copy(alpha = 0.56f)
        isLightBasemap -> Color.White.copy(alpha = 0.72f)
        else -> Color.Black.copy(alpha = 0.18f)
    }
    val label = if (mapStyle == MapStyle.SATELLITE) "© Regione Piemonte · OSM" else "© OpenMapTiles · © OSM"
    val description = tr("Crediti mappa e fonti dati", "Map credits and data sources")
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .testTag("map_attribution_badge")
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = description,
            ) {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(containerColor, RoundedCornerShape(6.dp))
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(10.dp),
            )
            Text(
                text = label,
                color = contentColor,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
