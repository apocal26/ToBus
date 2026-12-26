package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.computeBottomBarWidth
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.TerminusDepartureInfo
import com.tobus.data.model.TransitStop
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState

data class QuickOneShotAlertRequest(
    val stop: TransitStop,
    val lineCode: String,
    val headsign: String?,
    val lineArrivals: List<StopArrival>,
    val preselectedArrivalEpochSeconds: Long? = null,
    val preselectedArrivalClockLabel: String? = null,
)

internal sealed interface MapInspectorTarget {
    data object None : MapInspectorTarget
    data class Bus(
        val vehicle: BusVehicle,
        val isExternal: Boolean,
        val resolvedDirectionId: Int?,
        val health: VehicleHealthAssessment,
        val terminusName: String?,
        val currentStopName: String?,
        val terminusDeparture: TerminusDepartureInfo? = null,
        val crowdingAlert: ServiceAlertInfo? = null,
        val isCrowded: Boolean = crowdingAlert != null,
    ) : MapInspectorTarget

    data class Stop(
        val stop: TransitStop,
        val terminusName: String?,
        val arrivals: List<StopArrival>,
        val isLoading: Boolean,
        val isFavorite: Boolean,
        val isOnTrackedLine: Boolean = true,
    ) : MapInspectorTarget

    data class StopTimetable(
        val stop: TransitStop,
        val request: StopLineTimetableRequest,
    ) : MapInspectorTarget
}

/**
 * Compact smartphone host unifying the floating bottom dock ("Mappa | Impostazioni")
 * and the map bus/stop inspector pop-up into a single Dynamic Island–style morphing glass shell.
 */
@Composable
fun CompactDynamicIslandDockAndInspector(
    uiState: ToBusUiState,
    isMapTabActive: Boolean,
    isLightBasemap: Boolean,
    isFollowingSelectedBus: Boolean,
    maxAvailableHeight: Dp,
    onRecenterBus: (BusVehicle) -> Unit,
    onCloseBus: () -> Unit,
    onSwitchToLine: (String) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onRefreshStopArrivals: () -> Unit,
    onFocusArrivalBus: (StopArrival, Int) -> Unit,
    onQuickAlertLineClick: (QuickOneShotAlertRequest) -> Unit,
    onOpenLineTimetable: (StopLineTimetableRequest) -> Unit = {},
    onCloseStop: () -> Unit,
    dockContent: @Composable (isInteractive: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    longRunningAlerts: List<com.tobus.data.model.ServiceAlertInfo> = emptyList(),
) {
    val view = LocalView.current
    val stickyLineDirections = remember {
        mutableMapOf<String, Triple<String, String?, Int>>()
    }
    val lineResolvedDirectionById = remember(isMapTabActive, uiState.lineVehicles, uiState.routePatterns) {
        if (!isMapTabActive) {
            emptyMap()
        } else {
            val activeIds = uiState.lineVehicles.mapTo(HashSet(uiState.lineVehicles.size)) { it.vehicleId }
            stickyLineDirections.keys.retainAll(activeIds)
            uiState.lineVehicles.associate { bus ->
                val tripKey = bus.tripId?.trim()?.takeIf { it.isNotEmpty() }
                val prevEntry = stickyLineDirections[bus.vehicleId]
                val prevDir = if (
                    prevEntry != null &&
                    prevEntry.first.equals(bus.lineCode, ignoreCase = true) &&
                    (tripKey == null || prevEntry.second == null || prevEntry.second == tripKey)
                ) {
                    prevEntry.third
                } else {
                    null
                }
                val resolved = GttFleetAnalyzer.resolveDirectionId(
                    bus = bus,
                    routePatterns = uiState.routePatterns,
                    previousDirectionId = prevDir,
                )
                if (resolved != null) {
                    stickyLineDirections[bus.vehicleId] = Triple(bus.lineCode, tripKey, resolved)
                }
                bus.vehicleId to resolved
            }
        }
    }
    val stickyBusDirRef = remember {
        object {
            var vehicleId: String? = null
            var lineCode: String? = null
            var tripId: String? = null
            var directionId: Int? = null
        }
    }

    val selBus = if (isMapTabActive) uiState.selectedVehicle else null
    val selStop = if (isMapTabActive) uiState.selectedStop else null
    val isExpanded = selBus != null || selStop != null

    val liveTarget: MapInspectorTarget = when {
        selBus != null -> {
            val isExternal = uiState.focusedExternalVehicle?.vehicleId == selBus.vehicleId &&
                uiState.lineVehicles.none { it.vehicleId == selBus.vehicleId }
            val activePatterns = if (isExternal) uiState.focusedExternalRoutePatterns else uiState.routePatterns
            val tripKey = selBus.tripId?.trim()?.takeIf { it.isNotEmpty() }
            val prevDir = if (!isExternal) {
                lineResolvedDirectionById[selBus.vehicleId]
            } else if (
                stickyBusDirRef.vehicleId == selBus.vehicleId &&
                stickyBusDirRef.lineCode.equals(selBus.lineCode, ignoreCase = true) &&
                (tripKey == null || stickyBusDirRef.tripId == null || stickyBusDirRef.tripId == tripKey)
            ) {
                stickyBusDirRef.directionId
            } else {
                null
            }
            val resolvedDirectionId = if (!isExternal) {
                lineResolvedDirectionById[selBus.vehicleId] ?: selBus.directionId
            } else {
                GttFleetAnalyzer.resolveDirectionId(
                    bus = selBus,
                    routePatterns = activePatterns,
                    previousDirectionId = prevDir,
                ) ?: selBus.directionId
            }
            stickyBusDirRef.vehicleId = selBus.vehicleId
            stickyBusDirRef.lineCode = selBus.lineCode
            stickyBusDirRef.tripId = tripKey
            stickyBusDirRef.directionId = resolvedDirectionId

            val currentStop = remember(selBus, activePatterns, resolvedDirectionId) {
                GttFleetAnalyzer.findCurrentStop(selBus, activePatterns, resolvedDirectionId)
            }
            val selBusSpatial = remember(selBus, activePatterns) {
                GttFleetAnalyzer.assessSpatial(selBus, activePatterns)
            }
            val healthBucketMillis = (uiState.nowMillis / 5_000L) * 5_000L
            val health = remember(
                selBus,
                selBusSpatial,
                healthBucketMillis,
                isExternal,
                uiState.terminusHeldVehicleIds,
            ) {
                GttFleetAnalyzer.assessWithSpatial(
                    bus = selBus,
                    spatial = selBusSpatial,
                    nowMillis = healthBucketMillis,
                    wasAtTerminus = !isExternal && selBus.vehicleId in uiState.terminusHeldVehicleIds,
                )
            }
            val terminusName = if (isExternal) {
                uiState.focusedExternalTerminus
                    ?: activePatterns.firstOrNull { it.directionId == resolvedDirectionId }?.terminusName()
            } else {
                uiState.terminusForDirection(resolvedDirectionId)
            }
            val hideCrowding = health.isInDepot || health.isOffRoute
            MapInspectorTarget.Bus(
                vehicle = selBus,
                isExternal = isExternal,
                resolvedDirectionId = resolvedDirectionId,
                health = health,
                terminusName = terminusName,
                currentStopName = currentStop?.name,
                terminusDeparture = uiState.selectedBusTerminusDeparture
                    ?.takeIf { it.vehicleId == selBus.vehicleId },
                crowdingAlert = if (hideCrowding) {
                    null
                } else {
                    uiState.crowdingAlertFor(selBus)
                },
                isCrowded = !hideCrowding && uiState.isVehicleCrowded(selBus),
            )
        }

        selStop != null -> {
            val matchedPattern = remember(selStop.stopId, selStop.stopCode, uiState.routePatterns) {
                uiState.routePatterns.firstOrNull { pat ->
                    pat.stops.any {
                        it.stopId.equals(selStop.stopId, ignoreCase = true) ||
                            it.stopCode.equals(selStop.stopCode, ignoreCase = true)
                    }
                }
            }
            val stopTerminusName = if (matchedPattern != null) {
                uiState.terminusForDirection(matchedPattern.directionId)
            } else {
                uiState.stopArrivals.firstOrNull {
                    it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", ignoreCase = true)
                }?.headsign
            }
            MapInspectorTarget.Stop(
                stop = selStop,
                terminusName = stopTerminusName,
                arrivals = uiState.stopArrivals,
                isLoading = uiState.isLoadingStopArrivals,
                isFavorite = uiState.isFavoriteStop(selStop.stopId),
                isOnTrackedLine = matchedPattern != null,
            )
        }

        else -> MapInspectorTarget.None
    }

    var renderedTarget by remember { mutableStateOf<MapInspectorTarget>(MapInspectorTarget.None) }
    if (liveTarget !is MapInspectorTarget.None) {
        renderedTarget = liveTarget
    }

    val palette = uiState.settings.routeColorPalette
    val colorByDir = uiState.settings.colorByDirection
    val isHistoricBusSelected = remember(renderedTarget) {
        val busTarget = renderedTarget as? MapInspectorTarget.Bus ?: return@remember false
        com.tobus.data.model.GttFleetAnalyzer.resolveHistoricTramInfo(
            busTarget.vehicle.lineCode,
            busTarget.vehicle.label,
        ) != null
    }
    val isLightHistoricExpressive = isHistoricBusSelected &&
        ToBusThemeTokens.isExpressive &&
        !ToBusThemeTokens.isDarkSurface
    val activeAccent: Color? = when (val t = renderedTarget) {
        MapInspectorTarget.None -> null
        is MapInspectorTarget.Bus -> when {
            isHistoricBusSelected -> if (isLightHistoricExpressive) {
                HistoricTramPalette.LightBorderGold
            } else {
                HistoricTramPalette.AntiqueGold
            }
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
    }

    val maxCardScrollHeight = (maxAvailableHeight * 0.43f).coerceIn(190.dp, 332.dp)
    val oneShotRules = remember(uiState.stopArrivalAlertRules) {
        uiState.stopArrivalAlertRules.filter { it.isOneShot }
    }

    val dockWidth = computeBottomBarWidth(LocalDensity.current.fontScale, LocalConfiguration.current.screenWidthDp.dp)

    DynamicIslandMorphContainer(
        isExpanded = isExpanded,
        keepExpandedContentMounted = renderedTarget !is MapInspectorTarget.None,
        accentTint = activeAccent,
        isLightBasemap = isLightBasemap,
        dockWidth = dockWidth,
        maxAvailableHeight = maxAvailableHeight,
        expandedSurfaceTopOverride = when {
            !isHistoricBusSelected -> null
            isLightHistoricExpressive -> HistoricTramPalette.LightParchmentTop
            else -> HistoricTramPalette.BurgundyTop
        },
        expandedSurfaceBottomOverride = when {
            !isHistoricBusSelected -> null
            isLightHistoricExpressive -> HistoricTramPalette.LightParchmentBottom
            else -> HistoricTramPalette.BurgundyBottom
        },
        expandedBorderOverride = when {
            !isHistoricBusSelected -> null
            isLightHistoricExpressive -> HistoricTramPalette.LightBorderGold.copy(alpha = 0.42f)
            else -> HistoricTramPalette.AntiqueGold.copy(alpha = 0.46f)
        },
        onCollapseSettled = {
            if (!isExpanded) {
                renderedTarget = MapInspectorTarget.None
            }
        },
        onSwipeDismiss = {
            when (renderedTarget) {
                is MapInspectorTarget.Bus -> onCloseBus()
                is MapInspectorTarget.Stop, is MapInspectorTarget.StopTimetable -> onCloseStop()
                MapInspectorTarget.None -> Unit
            }
        },
        dockContent = dockContent,
        expandedContent = {
            val isExpressiveHost = ToBusThemeTokens.isExpressive
            val isReducedMotionHost = LocalToBusReducedMotion.current
            AnimatedContent(
                targetState = renderedTarget,
                contentAlignment = Alignment.TopCenter,
                contentKey = { target ->
                    when (target) {
                        MapInspectorTarget.None -> "none"
                        is MapInspectorTarget.Bus -> "bus_${target.vehicle.vehicleId}"
                        is MapInspectorTarget.Stop -> "stop_${target.stop.stopId}"
                        is MapInspectorTarget.StopTimetable ->
                            "timetable_${target.request.stop.stopId}_${target.request.lineCode}"
                    }
                },
                transitionSpec = {
                    if (isReducedMotionHost || initialState is MapInspectorTarget.None || targetState is MapInspectorTarget.None) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val enterAnim = fadeIn(tween(150, delayMillis = 15, easing = FastOutSlowInEasing)) +
                            scaleIn(
                                initialScale = if (isExpressiveHost) 0.94f else 0.955f,
                                animationSpec = if (isExpressiveHost) {
                                    spring(dampingRatio = 0.72f, stiffness = 480f)
                                } else {
                                    LiquidGlassMotion.silkyFast()
                                },
                            )
                        val exitAnim = fadeOut(tween(90))
                        enterAnim.togetherWith(exitAnim).using(
                            SizeTransform(clip = false) { _, _ -> snap() },
                        )
                    }
                },
                label = "dynamic_island_inspector_switch",
            ) { target ->
                when (target) {
                    MapInspectorTarget.None -> Unit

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
                                { onSwitchToLine(bus.lineCode) }
                            } else {
                                null
                            },
                            isFollowingBus = isFollowingSelectedBus,
                            onRecenterBus = { onRecenterBus(bus) },
                            onClose = onCloseBus,
                            drawContainerSurface = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    is MapInspectorTarget.Stop,
                    is MapInspectorTarget.StopTimetable,
                    -> {
                        val stop = when (target) {
                            is MapInspectorTarget.Stop -> target.stop
                            is MapInspectorTarget.StopTimetable -> target.stop
                        }
                        val stopTerminus = (target as? MapInspectorTarget.Stop)?.terminusName
                        val stopArrivals = (target as? MapInspectorTarget.Stop)?.arrivals ?: uiState.stopArrivals
                        val stopLoading = (target as? MapInspectorTarget.Stop)?.isLoading ?: uiState.isLoadingStopArrivals
                        val stopFav = (target as? MapInspectorTarget.Stop)?.isFavorite
                            ?: uiState.isFavoriteStop(stop.stopId)
                        val isStopOnTrackedLine = (target as? MapInspectorTarget.Stop)?.isOnTrackedLine ?: remember(
                            stop.stopId,
                            stop.stopCode,
                            uiState.routePatterns,
                        ) {
                            uiState.routePatterns.any { pat ->
                                pat.stops.any {
                                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                                }
                            }
                        }
                        SelectedStopArrivalsCard(
                            stop = stop,
                            terminusName = stopTerminus,
                            selectedLine = uiState.settings.selectedLine,
                            arrivals = stopArrivals,
                            isLoading = stopLoading,
                            isFavorite = stopFav,
                            isStopOnTrackedLine = isStopOnTrackedLine,
                            stopLines = uiState.selectedStopLines,
                            areFeedsUnreachable = uiState.areStopArrivalsUnknown,
                            isLightBasemap = isLightBasemap,
                            nowMillis = uiState.nowMillis,
                            colorByDirection = colorByDir,
                            routeColorPalette = palette,
                            maxScrollHeight = maxCardScrollHeight,
                            oneShotRules = oneShotRules,
                            serviceAlerts = uiState.allAlerts,
                            olderAlerts = longRunningAlerts,
                            activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
                            onQuickAlertLineClick = { lineCode, headsign, lineArrivals ->
                                onQuickAlertLineClick(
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
                            onArrivalTap = { arrival, indexInLine ->
                                val hasLiveTarget = arrival.isRealtime &&
                                    (!arrival.vehicleId.isNullOrBlank() || !arrival.tripId.isNullOrBlank())
                                if (hasLiveTarget) {
                                    performLightHaptic(view, LightHapticKind.SELECT_BUS)
                                }
                                onFocusArrivalBus(arrival, indexInLine)
                            },
                            onClose = onCloseStop,
                            drawContainerSurface = false,
                            animateBodySize = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        modifier = modifier,
    )
}
