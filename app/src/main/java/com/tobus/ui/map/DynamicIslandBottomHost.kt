package com.tobus.ui.map

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.app.AppDestination
import com.tobus.app.DetachedIslandGap
import com.tobus.app.DetachedLocationIslandButton
import com.tobus.app.SettingsReturnToMapPillContent
import com.tobus.app.computeCompactDockHeight
import com.tobus.app.computeMapLineDockWidth
import com.tobus.app.computeSettingsReturnPillWidth
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.glass.DynamicIslandMorphContainer
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalIslandShellWidthPx
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.vehiclecard.SelectedBusInspectorCard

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

    data class LinePicker(
        val startsOnStops: Boolean,
    ) : MapInspectorTarget
}

/**
 * Compact smartphone host unifying the contextual two-island bottom dock
 * (`[Line] (Settings)` on Map, where the line opens both lines and stops, `[Map] (Settings active)` on Settings)
 * and the map bus/stop inspector pop-up into a single Dynamic Island morphing shell.
 */
@Composable
internal fun CompactDynamicIslandDockAndInspector(
    uiState: ToBusUiState,
    fleetSnapshot: MapFleetSnapshot,
    isMapTabActive: Boolean,
    isLightBasemap: Boolean,
    isFollowingSelectedBus: Boolean,
    showSourceCount: Boolean,
    maxAvailableHeight: Dp,
    onSelectDestination: (AppDestination) -> Unit,
    onUserLocationTap: () -> Unit = {},
    onOpenLinePicker: () -> Unit,
    onRecenterBus: (BusVehicle) -> Unit,
    onCloseBus: () -> Unit,
    onSwitchToLine: (String) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onRefreshStopArrivals: () -> Unit,
    onFocusArrivalBus: (StopArrival, Int) -> Unit,
    onQuickAlertLineClick: (QuickOneShotAlertRequest) -> Unit,
    onOpenLineTimetable: (StopLineTimetableRequest) -> Unit = {},
    onCloseStop: () -> Unit,
    isLinePickerOpen: Boolean = false,
    opensPickerOnStops: Boolean = false,
    onCloseLinePicker: () -> Unit = {},
    linePickerContent: (@Composable (startsOnStops: Boolean, embeddedHeight: Dp) -> Unit)? = null,
    isPickerMorphActive: Boolean = false,
    shellAlphaMultiplier: () -> Float = { 1f },
    shellScaleMultiplier: () -> Float = { 1f },
    shellOffsetYPx: () -> Float = { 0f },
    onCollapsedPillBoundsChanged: ((Rect) -> Unit)? = null,
    modifier: Modifier = Modifier,
    longRunningAlerts: List<ServiceAlertInfo> = emptyList(),
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val pillSwipeOffsetPx = remember { mutableFloatStateOf(0f) }
    val dockInteractionSource = remember { MutableInteractionSource() }

    val stickyBusDirRef = remember {
        object {
            var vehicleId: String? = null
            var lineCode: String? = null
            var tripId: String? = null
            var directionId: Int? = null
        }
    }

    val isLinePickerActive = isMapTabActive && isLinePickerOpen && linePickerContent != null
    val selBus = if (isMapTabActive && !isLinePickerActive) uiState.selectedVehicle else null
    val selStop = if (isMapTabActive && !isLinePickerActive) uiState.selectedStop else null
    val isExpanded = isLinePickerActive || selBus != null || selStop != null

    val liveTarget: MapInspectorTarget = when {
        isLinePickerActive -> MapInspectorTarget.LinePicker(startsOnStops = opensPickerOnStops)
        selBus != null -> {
            val isExternal = uiState.focusedExternalVehicle?.vehicleId == selBus.vehicleId &&
                uiState.lineVehicles.none { it.vehicleId == selBus.vehicleId }
            val activePatterns = if (isExternal) uiState.focusedExternalRoutePatterns else uiState.routePatterns
            val tripKey = selBus.tripId?.trim()?.takeIf { it.isNotEmpty() }
            val prevDir = if (!isExternal) {
                fleetSnapshot.resolvedDirectionById[selBus.vehicleId]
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
                fleetSnapshot.resolvedDirectionById[selBus.vehicleId] ?: selBus.directionId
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
            val selBusSpatial = if (!isExternal) {
                fleetSnapshot.spatialByVehicleId[selBus.vehicleId]
                    ?: remember(selBus, activePatterns) { GttFleetAnalyzer.assessSpatial(selBus, activePatterns) }
            } else {
                remember(selBus, activePatterns) { GttFleetAnalyzer.assessSpatial(selBus, activePatterns) }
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
        GttFleetAnalyzer.resolveHistoricTramInfo(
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
        is MapInspectorTarget.LinePicker -> null
    }

    val maxCardScrollHeight = (maxAvailableHeight * 0.43f).coerceIn(190.dp, 332.dp)
    val isLinePickerRendered = renderedTarget is MapInspectorTarget.LinePicker
    val imeBottomPx = if (isExpanded || isLinePickerRendered) WindowInsets.ime.getBottom(density) else 0
    val imeBottomDp = with(density) { imeBottomPx.toDp() }
    val statusTopDp = if (isLinePickerRendered) with(density) { WindowInsets.statusBars.getTop(this).toDp() } else 0.dp
    val navBottomDp = if (isExpanded || isLinePickerRendered) with(density) { WindowInsets.navigationBars.getBottom(this).toDp() } else 0.dp
    val imeExtraLiftDp = if (isExpanded || isLinePickerRendered) (imeBottomDp - navBottomDp).coerceAtLeast(0.dp) else 0.dp
    val usablePickerVerticalDp = (maxAvailableHeight - statusTopDp - maxOf(imeBottomDp, navBottomDp) - 20.dp)
        .coerceAtLeast(240.dp)
    // The keyboard first lifts the sheet, then shortens it once it reaches the top: one height for every frame of the way,
    // because two (closed, open) made it jump when the keyboard passed the threshold.
    val restingPickerVerticalDp = (maxAvailableHeight - statusTopDp - navBottomDp - 20.dp).coerceAtLeast(240.dp)
    val linePickerEmbeddedHeight = minOf(
        (restingPickerVerticalDp * 0.90f - 20.dp).coerceIn(240.dp, 680.dp),
        (usablePickerVerticalDp - 24.dp).coerceAtLeast(220.dp),
    )
    val effectiveMaxAvailableHeight = if (isLinePickerRendered) usablePickerVerticalDp else maxAvailableHeight
    val effectiveHeightFraction = if (isLinePickerRendered) 0.98f else 0.78f
    val oneShotRules = remember(uiState.stopArrivalAlertRules) {
        uiState.stopArrivalAlertRules.filter { it.isOneShot }
    }
    val visibleOutage = uiState.gttDataOutage?.takeUnless { uiState.isGttOutageDismissed }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val dockHeight = computeCompactDockHeight(density.fontScale)
        val mapDockWidth = computeMapLineDockWidth(maxWidth, density.fontScale)
        val settingsDockWidth = computeSettingsReturnPillWidth(density.fontScale, maxWidth)
        val dockWidth = if (isMapTabActive) mapDockWidth else settingsDockWidth

        DynamicIslandMorphContainer(
            isExpanded = isExpanded,
            keepExpandedContentMounted = renderedTarget !is MapInspectorTarget.None,
            accentTint = activeAccent,
            isLightBasemap = isLightBasemap,
            dockWidth = dockWidth,
            dockHeight = dockHeight,
            dockCornerRadius = dockHeight / 2f,
            maxAvailableHeight = effectiveMaxAvailableHeight,
            maxExpandedHeightFraction = effectiveHeightFraction,
            followsKeyboard = isLinePickerRendered,
            keyboardHeightPx = if (isLinePickerRendered) imeBottomPx else 0,
            useNeutralCollapsedExpressiveTone = true,
            trailingIslandWidth = dockHeight,
            trailingIslandGap = DetachedIslandGap,
            // The location is about the map: on Settings the way back stays alone, in the middle
            isTrailingIslandTucked = isPickerMorphActive || !isMapTabActive,
            externalSwipeOffsetPx = { if (isMapTabActive) pillSwipeOffsetPx.floatValue else 0f },
            dockInteractionSource = dockInteractionSource,
            // Closing the picker vibrates by itself
            handleTapHaptic = if (renderedTarget is MapInspectorTarget.LinePicker) null else LightHapticKind.SHEET_CLOSE,
            shellAlphaMultiplier = shellAlphaMultiplier,
            shellScaleMultiplier = shellScaleMultiplier,
            shellOffsetYPx = shellOffsetYPx,
            onCollapsedBoundsChanged = onCollapsedPillBoundsChanged,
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
                    is MapInspectorTarget.LinePicker -> onCloseLinePicker()
                    MapInspectorTarget.None -> Unit
                }
            },
            trailingIslandContent = { isInteractive ->
                DetachedLocationIslandButton(
                    isOn = uiState.isUserLocationEnabled,
                    isLocating = uiState.isLocatingUser && isMapTabActive,
                    isLightBasemap = isLightBasemap,
                    enabled = isInteractive,
                    size = dockHeight,
                    onClick = onUserLocationTap,
                )
            },
            dockContent = { isDockInteractive ->
                val isReducedMotionDock = LocalToBusReducedMotion.current
                AnimatedContent(
                    targetState = isMapTabActive,
                    transitionSpec = {
                        if (isReducedMotionDock) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            // They overlap a little, or the pill would stay empty for a moment
                            fadeIn(tween(170, delayMillis = 55, easing = LinearOutSlowInEasing))
                                .togetherWith(fadeOut(tween(85, easing = LinearEasing)))
                                .using(SizeTransform(clip = false) { _, _ -> snap() })
                        }
                    },
                    contentAlignment = Alignment.Center,
                    // Always as wide as the dock: at its own size the content sat to the left for the first frame
                    modifier = Modifier.fillMaxSize(),
                    label = "compact_dock_mode_morph",
                ) { onMapTab ->
                    // Each one keeps its own width and shrinks with the pill: at the width of the other, the line and its
                    // vehicles were squeezed to "2…" in one frame.
                    val ownWidth = if (onMapTab) mapDockWidth else settingsDockWidth
                    val shellWidthPx = LocalIslandShellWidthPx.current
                    val ownWidthModifier = Modifier
                        .requiredWidth(ownWidth)
                        .graphicsLayer {
                            val scale = ((shellWidthPx?.invoke() ?: size.width) / size.width).coerceIn(0.5f, 1f)
                            scaleX = scale
                            scaleY = scale
                        }
                    if (onMapTab) {
                        LineSelectorPillContent(
                            modifier = ownWidthModifier,
                            uiState = uiState,
                            fleetSummary = fleetSnapshot.summary,
                            showSourceCount = showSourceCount,
                            visibleOutage = visibleOutage,
                            enabled = isDockInteractive && !isPickerMorphActive,
                            onOpenLinePicker = onOpenLinePicker,
                            onSelectLine = onSwitchToLine,
                            onSwipeOffsetChanged = { pillSwipeOffsetPx.floatValue = it },
                            interactionSource = dockInteractionSource,
                        )
                    } else {
                        SettingsReturnToMapPillContent(
                            modifier = ownWidthModifier,
                            enabled = isDockInteractive,
                            interactionSource = dockInteractionSource,
                            onReturnToMap = { onSelectDestination(AppDestination.MAP) },
                        )
                    }
                }
            },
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
                            is MapInspectorTarget.LinePicker -> "line_picker"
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

                        is MapInspectorTarget.LinePicker -> {
                            linePickerContent?.invoke(target.startsOnStops, linePickerEmbeddedHeight)
                        }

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
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = imeExtraLiftDp),
        )
    }
}
