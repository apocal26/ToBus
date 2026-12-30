package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.GttDataOutageReport
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.VehicleSpatialStatus
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveOrganicBadge
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.POSITIONS_OLD_AFTER_SECONDS
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.ui.viewmodel.newestPositionAgeSeconds
import kotlin.math.abs
import kotlinx.coroutines.launch

@Immutable
internal data class LineFleetSummary(
    val activeReliableCount: Int = 0,
    val depotCount: Int = 0,
    val offRouteCount: Int = 0,
    val staleOrStuckCount: Int = 0,
)

@Immutable
internal data class MapFleetSnapshot(
    val spatialByVehicleId: Map<String, VehicleSpatialStatus> = emptyMap(),
    val healthByVehicleId: Map<String, VehicleHealthAssessment> = emptyMap(),
    val resolvedDirectionById: Map<String, Int?> = emptyMap(),
    val summary: LineFleetSummary = LineFleetSummary(),
)

internal fun computeLineFleetSummary(
    healthByVehicleId: Map<String, VehicleHealthAssessment>,
): LineFleetSummary {
    var activeReliable = 0
    var depot = 0
    var offRoute = 0
    var staleOrStuck = 0
    for (h in healthByVehicleId.values) {
        if (h.isReliableLive) activeReliable++
        if (h.isInDepot) {
            depot++
        } else if (h.showBlockedWarningOnMap) {
            staleOrStuck++
        } else if (h.isOffRoute) {
            offRoute++
        }
    }
    return LineFleetSummary(
        activeReliableCount = activeReliable,
        depotCount = depot,
        offRouteCount = offRoute,
        staleOrStuckCount = staleOrStuck,
    )
}

/**
 * Computes and caches per-vehicle spatial status, health assessment, sticky direction, and fleet
 * counts once so [MapScreen] and the compact bottom dock share identical numbers with zero duplicate work.
 */
@Composable
internal fun rememberMapFleetSnapshot(
    uiState: ToBusUiState,
    enabled: Boolean = true,
): MapFleetSnapshot {
    val spatialByVehicleId = remember(enabled, uiState.lineVehicles, uiState.routePatterns, uiState.depotZones) {
        if (!enabled) {
            emptyMap()
        } else {
            uiState.lineVehicles.associate { bus ->
                bus.vehicleId to GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
            }
        }
    }
    val healthBucketMillis = (uiState.nowMillis / 5_000L) * 5_000L
    val healthByVehicleId = remember(
        enabled,
        uiState.lineVehicles,
        spatialByVehicleId,
        healthBucketMillis,
        uiState.terminusHeldVehicleIds,
    ) {
        if (!enabled) {
            emptyMap()
        } else {
            uiState.lineVehicles.associate { bus ->
                val spatial = spatialByVehicleId[bus.vehicleId]
                    ?: GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                bus.vehicleId to GttFleetAnalyzer.assessWithSpatial(
                    bus = bus,
                    spatial = spatial,
                    nowMillis = healthBucketMillis,
                    wasAtTerminus = bus.vehicleId in uiState.terminusHeldVehicleIds,
                )
            }
        }
    }
    val stickyDirectionByVehicleId = remember {
        mutableMapOf<String, Triple<String, String?, Int>>()
    }
    val resolvedDirectionById = remember(enabled, uiState.lineVehicles, uiState.routePatterns) {
        if (!enabled) {
            emptyMap()
        } else {
            val activeIds = uiState.lineVehicles.mapTo(HashSet(uiState.lineVehicles.size)) { it.vehicleId }
            stickyDirectionByVehicleId.keys.retainAll(activeIds)
            uiState.lineVehicles.associate { bus ->
                val tripKey = bus.tripId?.trim()?.takeIf { it.isNotEmpty() }
                val prevEntry = stickyDirectionByVehicleId[bus.vehicleId]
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
                    stickyDirectionByVehicleId[bus.vehicleId] = Triple(bus.lineCode, tripKey, resolved)
                }
                bus.vehicleId to resolved
            }
        }
    }
    val summary = remember(healthByVehicleId) {
        computeLineFleetSummary(healthByVehicleId)
    }
    return remember(spatialByVehicleId, healthByVehicleId, resolvedDirectionById, summary) {
        MapFleetSnapshot(
            spatialByVehicleId = spatialByVehicleId,
            healthByVehicleId = healthByVehicleId,
            resolvedDirectionById = resolvedDirectionById,
            summary = summary,
        )
    }
}

/**
 * Resolves the target favorite line when swiping horizontally on the line selector pill.
 * [step] > 0 corresponds to swiping left (next favorite); [step] < 0 to swiping right (previous).
 * Returns `null` when no distinct favorite line is available to switch to.
 */
internal fun resolveNextFavoriteLineOnSwipe(
    favoriteLines: List<String>,
    currentLine: String,
    step: Int,
): String? {
    if (step == 0 || favoriteLines.isEmpty()) return null
    val cleanFavs = ArrayList<String>(favoriteLines.size)
    for (raw in favoriteLines) {
        val code = raw.trim().uppercase()
        if (code.isNotEmpty() && cleanFavs.none { it.equals(code, ignoreCase = true) }) {
            cleanFavs.add(code)
        }
    }
    if (cleanFavs.isEmpty()) return null
    val currentClean = currentLine.trim().uppercase()
    val currentIdx = cleanFavs.indexOfFirst { it.equals(currentClean, ignoreCase = true) }
    if (cleanFavs.size == 1) {
        return if (currentIdx >= 0) null else cleanFavs.first()
    }
    return if (currentIdx >= 0) {
        val normalizedStep = if (step > 0) 1 else -1
        val nextIdx = (currentIdx + normalizedStep + cleanFavs.size) % cleanFavs.size
        cleanFavs[nextIdx].takeUnless { it.equals(currentClean, ignoreCase = true) }
    } else {
        if (step > 0) cleanFavs.first() else cleanFavs.last()
    }
}

/**
 * Computes the ultra-discrete pager dots `(dotCount, activeDotIndex)` for the line pill.
 * Returns `(0, -1)` when fewer than 2 distinct favorite lines exist.
 */
internal fun computeFavoritePillDots(
    favoriteLines: List<String>,
    currentLine: String,
    maxDots: Int = 5,
): Pair<Int, Int> {
    val cleanFavs = ArrayList<String>(favoriteLines.size)
    for (raw in favoriteLines) {
        val code = raw.trim().uppercase()
        if (code.isNotEmpty() && cleanFavs.none { it.equals(code, ignoreCase = true) }) {
            cleanFavs.add(code)
        }
    }
    if (cleanFavs.size < 2 || maxDots < 2) return 0 to -1
    val currentClean = currentLine.trim().uppercase()
    val currentIdx = cleanFavs.indexOfFirst { it.equals(currentClean, ignoreCase = true) }
    val count = minOf(cleanFavs.size, maxDots)
    if (currentIdx < 0) return count to -1
    val mappedIdx = if (cleanFavs.size <= maxDots) {
        currentIdx
    } else {
        ((currentIdx.toFloat() / (cleanFavs.size - 1).toFloat()) * (count - 1))
            .toInt()
            .coerceIn(0, count - 1)
    }
    return count to mappedIdx
}

/**
 * Standalone floating pill wrapper used in the wide-screen top bar (`useNavigationRail == true`).
 */
@Composable
internal fun MapLineSelectorPill(
    uiState: ToBusUiState,
    fleetSummary: LineFleetSummary,
    isLightBasemap: Boolean,
    showSourceCount: Boolean,
    onOpenLinePicker: () -> Unit,
    onSelectLine: (String) -> Unit,
    visibleOutage: GttDataOutageReport? = null,
    modifier: Modifier = Modifier,
) {
    val pillSwipeOffset = remember { Animatable(0f) }
    var lastSwipeDirection by remember { mutableIntStateOf(0) }
    var lastSwipeAtMillis by remember { mutableLongStateOf(0L) }
    val swipeModifier = rememberFavoriteLineSwipeModifier(
        favoriteLines = uiState.favoriteLines,
        selectedLine = uiState.settings.selectedLine,
        onSelectLine = onSelectLine,
        onOffsetChanged = { offset -> pillSwipeOffset.snapTo(offset) },
        onAnimateSnapback = { spec -> pillSwipeOffset.animateTo(0f, spec) },
        onSwiped = { dir ->
            lastSwipeDirection = dir
            lastSwipeAtMillis = System.currentTimeMillis()
        },
    )

    MapOverlayGlassPill(
        onClick = onOpenLinePicker,
        isLightBasemap = isLightBasemap,
        modifier = modifier
            .widthIn(max = 360.dp)
            .graphicsLayer { translationX = pillSwipeOffset.value }
            .then(swipeModifier)
            .testTag("open_line_picker_pill"),
    ) {
        LineSelectorZoneBody(
            uiState = uiState,
            fleetSummary = fleetSummary,
            showSourceCount = showSourceCount,
            visibleOutage = visibleOutage,
            chevronPointsUp = false,
            lastSwipeDirection = lastSwipeDirection,
            lastSwipeAtMillis = lastSwipeAtMillis,
            endPadding = 12.dp,
        )
    }
}

/**
 * Surface-less line selector + optional integrated stop-search action designed to sit directly
 * inside the compact bottom Dynamic Island shell (`60.dp` height) with zero double shadows or glass layers.
 */
@Composable
internal fun LineSelectorPillContent(
    uiState: ToBusUiState,
    fleetSummary: LineFleetSummary,
    showSourceCount: Boolean,
    onOpenLinePicker: () -> Unit,
    onOpenStopSearch: (() -> Unit)?,
    onSelectLine: (String) -> Unit,
    enabled: Boolean = true,
    visibleOutage: GttDataOutageReport? = null,
    onSwipeOffsetChanged: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val localSwipeOffset = remember { Animatable(0f) }
    var lastSwipeDirection by remember { mutableIntStateOf(0) }
    var lastSwipeAtMillis by remember { mutableLongStateOf(0L) }
    val latestOnSwipeOffsetChanged by rememberUpdatedState(onSwipeOffsetChanged)

    val swipeModifier = rememberFavoriteLineSwipeModifier(
        favoriteLines = uiState.favoriteLines,
        selectedLine = uiState.settings.selectedLine,
        enabled = enabled,
        onSelectLine = onSelectLine,
        onOffsetChanged = { offset ->
            localSwipeOffset.snapTo(offset)
            latestOnSwipeOffsetChanged?.invoke(offset)
        },
        onAnimateSnapback = { spec ->
            localSwipeOffset.animateTo(0f, spec) {
                latestOnSwipeOffsetChanged?.invoke(value)
            }
            latestOnSwipeOffsetChanged?.invoke(0f)
        },
        onSwiped = { dir ->
            lastSwipeDirection = dir
            lastSwipeAtMillis = System.currentTimeMillis()
        },
    )

    val lineZoneInteraction = remember { MutableInteractionSource() }
    val lineZoneShape = remember(onOpenStopSearch != null) {
        if (onOpenStopSearch != null) {
            RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 10.dp, bottomEnd = 10.dp)
        } else {
            RoundedCornerShape(26.dp)
        }
    }
    val lineZoneA11y = if (uiState.settings.hasSelectedLine) {
        tr(
            "Linea ${lineDisplayName(uiState.settings.selectedLine)}. Tocca per cambiare linea",
            "Line ${lineDisplayName(uiState.settings.selectedLine)}. Tap to change line",
        )
    } else {
        tr("Scegli una linea", "Choose a line")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .then(
                if (onSwipeOffsetChanged == null) {
                    Modifier.graphicsLayer { translationX = localSwipeOffset.value }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(lineZoneShape)
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.liquidGlassSpecularPress(
                            interactionSource = lineZoneInteraction,
                            tint = ToBusThemeTokens.primaryAccent,
                            pressAlpha = 0.16f,
                        )
                    },
                )
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = lineZoneA11y
                }
                .then(
                    if (enabled) {
                        Modifier
                            .glassInteractive(
                                interactionSource = lineZoneInteraction,
                                enableHoverScale = false,
                                hapticKind = LightHapticKind.SHEET_OPEN,
                                onClick = onOpenLinePicker,
                            )
                            .then(swipeModifier)
                    } else {
                        Modifier
                    },
                )
                .testTag("open_line_picker_pill"),
            contentAlignment = Alignment.CenterStart,
        ) {
            LineSelectorZoneBody(
                uiState = uiState,
                fleetSummary = fleetSummary,
                showSourceCount = showSourceCount,
                visibleOutage = visibleOutage,
                chevronPointsUp = true,
                lastSwipeDirection = lastSwipeDirection,
                lastSwipeAtMillis = lastSwipeAtMillis,
                endPadding = if (onOpenStopSearch != null) 6.dp else 10.dp,
                isCompactDock = true,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (onOpenStopSearch != null) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(
                        if (isExpressive) {
                            colorScheme.outlineVariant.copy(alpha = 0.50f)
                        } else {
                            Color.White.copy(alpha = 0.16f)
                        },
                    ),
            )
            DockStopSearchButton(
                enabled = enabled,
                isExpressive = isExpressive,
                isReducedMotion = isReducedMotion,
                onClick = onOpenStopSearch,
                modifier = Modifier.padding(end = 2.dp),
            )
        }
    }
}

@Composable
private fun DockStopSearchButton(
    enabled: Boolean,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val stopSearchLabel = tr("Cerca fermata", "Find a stop")

    Box(
        modifier = modifier
            .width(48.dp)
            .fillMaxHeight()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = stopSearchLabel
            }
            .then(
                if (enabled) {
                    Modifier.glassInteractive(
                        interactionSource = interaction,
                        hapticKind = LightHapticKind.SHEET_OPEN,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .testTag("dock_stop_search_button"),
        contentAlignment = Alignment.Center,
    ) {
        if (isExpressive) {
            val corner by animateDpAsState(
                targetValue = if (pressed) 11.dp else 18.dp,
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "dock_search_btn_corner",
            )
            val fill by animateColorAsState(
                targetValue = if (pressed) colorScheme.primary else colorScheme.primaryContainer.copy(alpha = 0.85f),
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "dock_search_btn_fill",
            )
            val tint by animateColorAsState(
                targetValue = if (pressed) colorScheme.onPrimary else colorScheme.onPrimaryContainer,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "dock_search_btn_tint",
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(corner))
                    .background(fill, RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            val fill by animateColorAsState(
                targetValue = if (pressed) Color(0x2EFFFFFF) else Color(0x16FFFFFF),
                animationSpec = if (isReducedMotion) snap() else tween(140),
                label = "glass_dock_search_btn_fill",
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(fill, CircleShape)
                    .liquidGlassSpecularPress(
                        interactionSource = interaction,
                        tint = Color.White,
                        pressAlpha = 0.24f,
                    )
                    .border(
                        width = if (pressed) 1.dp else 0.75.dp,
                        brush = if (pressed) {
                            LiquidGlassBrushes.SubtleCircleActiveRimBrush
                        } else {
                            LiquidGlassBrushes.SubtleCircleRimBrush
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun rememberFavoriteLineSwipeModifier(
    favoriteLines: List<String>,
    selectedLine: String,
    enabled: Boolean = true,
    onSelectLine: (String) -> Unit,
    onOffsetChanged: suspend (Float) -> Unit,
    onAnimateSnapback: suspend (androidx.compose.animation.core.FiniteAnimationSpec<Float>) -> Unit,
    onSwiped: (Int) -> Unit,
): Modifier {
    val view = LocalView.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val isExpressiveSwipe = ToBusThemeTokens.isExpressive
    val latestFavoriteLines by rememberUpdatedState(favoriteLines)
    val latestSelectedLine by rememberUpdatedState(selectedLine)
    val latestOnSelectLine by rememberUpdatedState(onSelectLine)
    val latestOnOffsetChanged by rememberUpdatedState(onOffsetChanged)
    val latestOnAnimateSnapback by rememberUpdatedState(onAnimateSnapback)
    val latestOnSwiped by rememberUpdatedState(onSwiped)

    val canSwipeFavoriteLines = remember(enabled, favoriteLines, selectedLine) {
        enabled && resolveNextFavoriteLineOnSwipe(
            favoriteLines = favoriteLines,
            currentLine = selectedLine,
            step = 1,
        ) != null
    }
    val swipeTriggerPx = remember(density) { with(density) { 32.dp.toPx() } }
    val maxPillNudgePx = remember(density) { with(density) { 16.dp.toPx() } }
    val swipeSnapbackSpec = remember(isExpressiveSwipe) {
        if (isExpressiveSwipe) {
            spring<Float>(dampingRatio = 0.68f, stiffness = 540f)
        } else {
            LiquidGlassMotion.silkyFast()
        }
    }
    if (!canSwipeFavoriteLines) return Modifier
    return Modifier.pointerInput(canSwipeFavoriteLines, swipeTriggerPx, maxPillNudgePx, swipeSnapbackSpec) {
        var accumulatedDragPx = 0f
        detectHorizontalDragGestures(
            onDragStart = {
                accumulatedDragPx = 0f
            },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                accumulatedDragPx += dragAmount
                val damped = (accumulatedDragPx * 0.28f).coerceIn(-maxPillNudgePx, maxPillNudgePx)
                coroutineScope.launch {
                    latestOnOffsetChanged(damped)
                }
            },
            onDragCancel = {
                accumulatedDragPx = 0f
                coroutineScope.launch {
                    latestOnAnimateSnapback(swipeSnapbackSpec)
                }
            },
            onDragEnd = {
                val drag = accumulatedDragPx
                accumulatedDragPx = 0f
                if (abs(drag) >= swipeTriggerPx) {
                    val step = if (drag < 0f) 1 else -1
                    val targetLine = resolveNextFavoriteLineOnSwipe(
                        favoriteLines = latestFavoriteLines,
                        currentLine = latestSelectedLine,
                        step = step,
                    )
                    if (targetLine != null) {
                        latestOnSwiped(step)
                        performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                        latestOnSelectLine(targetLine)
                    }
                }
                coroutineScope.launch {
                    latestOnAnimateSnapback(swipeSnapbackSpec)
                }
            },
        )
    }
}

@Composable
private fun LineSelectorZoneBody(
    uiState: ToBusUiState,
    fleetSummary: LineFleetSummary,
    showSourceCount: Boolean,
    visibleOutage: GttDataOutageReport?,
    chevronPointsUp: Boolean,
    lastSwipeDirection: Int,
    lastSwipeAtMillis: Long,
    endPadding: androidx.compose.ui.unit.Dp,
    isCompactDock: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val (favDotCount, favActiveDotIndex) = remember(uiState.favoriteLines, uiState.settings.selectedLine) {
        computeFavoritePillDots(
            favoriteLines = uiState.favoriteLines,
            currentLine = uiState.settings.selectedLine,
        )
    }
    val showFavoriteDots = favDotCount >= 2
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald

    val activeReliableCount = fleetSummary.activeReliableCount
    val depotCount = fleetSummary.depotCount
    val offRouteCount = fleetSummary.offRouteCount
    val staleOrStuckCount = fleetSummary.staleOrStuckCount

    val isSelectedNonLiveLine = GtfsRtProtobufParser.isNonLiveTrackedLine(uiState.settings.selectedLine)
    val positionsAgeMinutes = (newestPositionAgeSeconds(uiState.lineVehicles, uiState.nowMillis) ?: 0L) /
        POSITIONS_OLD_AFTER_SECONDS
    val showOutageSignal = uiState.settings.hasSelectedLine &&
        !isSelectedNonLiveLine &&
        (visibleOutage != null || uiState.errorMessage != null || (uiState.isVehicleDataMissing && activeReliableCount == 0))
    val outageSignalValue = when {
        uiState.isRefreshing || uiState.isLoadingFeed -> Signal.WAITING
        visibleOutage != null -> outageSignal(visibleOutage.kind)
        else -> Signal.STOPPED
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .then(if (isCompactDock) Modifier.fillMaxSize() else Modifier)
                .padding(
                    start = if (isCompactDock) 8.dp else 6.dp,
                    top = if (isCompactDock) 0.dp else 5.dp,
                    end = endPadding,
                    bottom = if (isCompactDock) 0.dp else if (showFavoriteDots) 11.dp else 5.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val animatedStatusDotColor by animateColorAsState(
                targetValue = when {
                    uiState.errorMessage != null -> ToBusThemeTokens.redInk
                    !uiState.settings.hasSelectedLine -> primaryAccent
                    isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() -> ToBusThemeTokens.secondaryAccent
                    activeReliableCount == 0 || positionsAgeMinutes >= 1L -> ToBusThemeTokens.amberInk
                    else -> liveEmerald
                },
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220),
                label = "line_pill_status_dot",
            )
            val animatedLineBadgeBg by animateColorAsState(
                targetValue = primaryAccent,
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 240),
                label = "line_pill_badge_bg",
            )
            val animatedLineBadgeFg by animateColorAsState(
                targetValue = onPrimaryAccent,
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 240),
                label = "line_pill_badge_fg",
            )
            val lineBadgeText = uiState.settings.selectedLine.ifBlank { "—" }
            val useExpressiveCookieBadge = isExpressive && lineBadgeText.length <= 2
            val lineLabelContent: @Composable () -> Unit = {
                AnimatedContent(
                    targetState = lineBadgeText,
                    transitionSpec = {
                        if (isReducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val isRecentSwipe = lastSwipeDirection != 0 &&
                                (System.currentTimeMillis() - lastSwipeAtMillis) in 0L..700L
                            if (isRecentSwipe) {
                                val dir = lastSwipeDirection
                                (fadeIn(tween(150)) + slideInHorizontally(
                                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                ) { width -> (width * dir) / 2 })
                                    .togetherWith(
                                        fadeOut(tween(100)) + slideOutHorizontally(tween(110)) { width ->
                                            -(width * dir) / 2
                                        },
                                    )
                                    .using(SizeTransform(clip = false))
                            } else {
                                (fadeIn(tween(150)) + scaleIn(
                                    initialScale = if (isExpressive) 0.74f else 0.88f,
                                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                ))
                                    .togetherWith(fadeOut(tween(100)))
                                    .using(SizeTransform(clip = false))
                            }
                        }
                    },
                    label = "line_pill_code",
                ) { lineLabel ->
                    Text(
                        text = lineDisplayName(lineLabel),
                        style = if (isExpressive && lineLabel.length <= 2 && !isCompactDock) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        color = animatedLineBadgeFg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (useExpressiveCookieBadge) {
                ExpressiveOrganicBadge(
                    shape = ExpressiveCookie9Shape,
                    containerColor = animatedLineBadgeBg,
                    size = if (isCompactDock) 34.dp else 40.dp,
                    animateKey = lineBadgeText,
                ) {
                    lineLabelContent()
                }
            } else {
                Box(
                    modifier = if (isExpressive) {
                        Modifier
                            .background(animatedLineBadgeBg, RoundedCornerShape(999.dp))
                            .padding(
                                horizontal = if (isCompactDock) 10.dp else 13.dp,
                                vertical = if (isCompactDock) 5.dp else 7.dp,
                            )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(animatedLineBadgeBg, RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(0.75.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                            .padding(
                                horizontal = if (isCompactDock) 10.dp else 12.dp,
                                vertical = if (isCompactDock) 4.dp else 5.dp,
                            )
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    lineLabelContent()
                }
            }
            Spacer(modifier = Modifier.width(if (isCompactDock) 8.dp else 9.dp))
            Column(
                modifier = Modifier.weight(1f, fill = isCompactDock),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showOutageSignal) {
                        SignalLight(signal = outageSignalValue, height = 20.dp)
                        Spacer(modifier = Modifier.width(5.dp))
                    } else {
                        Box(
                            modifier = Modifier
                                .size(if (isExpressive) 8.dp else 7.dp)
                                .background(
                                    color = animatedStatusDotColor,
                                    shape = CircleShape,
                                ),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
                    val status = when {
                        !uiState.settings.hasSelectedLine ->
                            LineStatusText(tr("Scegli una linea", "Select a line"), tr("Scegli", "Select"))
                        uiState.isLoadingFeed ->
                            LineStatusText(tr("Connessione…", "Connecting…"), tr("Attendi…", "Wait…"))
                        isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                            LineStatusText(tr("Orari", "Schedule"), tr("Orari", "Times"))
                        // Feeds unreachable: "No trams" would be a claim we cannot make
                        uiState.isVehicleDataMissing && activeReliableCount == 0 ->
                            LineStatusText(tr("Dati assenti", "No data"), tr("No dati", "No data"))
                        uiState.lineVehicles.isEmpty() ->
                            if (isSelectedTramLine) {
                                LineStatusText(tr("Nessun tram", "No trams"), tr("0 tram", "0 trams"))
                            } else {
                                LineStatusText(tr("Nessun mezzo", "No buses"), tr("0 bus", "0 buses"))
                            }
                        activeReliableCount == 0 && depotCount > 0 ->
                            LineStatusText(
                                tr("$depotCount in deposito", "$depotCount in depot"),
                                tr("$depotCount dep.", "$depotCount depot"),
                            )
                        activeReliableCount == 0 && offRouteCount > 0 ->
                            LineStatusText(
                                tr("$offRouteCount fuori percorso", "$offRouteCount off-route"),
                                tr("$offRouteCount fuori", "$offRouteCount off"),
                            )
                        activeReliableCount == 1 ->
                            if (isSelectedTramLine) {
                                LineStatusText(tr("1 tram attivo", "1 active tram"), "1 tram")
                            } else {
                                LineStatusText(tr("1 bus attivo", "1 active bus"), "1 bus")
                            }
                        else ->
                            if (isSelectedTramLine) {
                                LineStatusText(
                                    tr("$activeReliableCount tram attivi", "$activeReliableCount active trams"),
                                    tr("$activeReliableCount tram", "$activeReliableCount trams"),
                                )
                            } else {
                                LineStatusText(
                                    tr("$activeReliableCount bus attivi", "$activeReliableCount active buses"),
                                    tr("$activeReliableCount bus", "$activeReliableCount buses"),
                                )
                            }
                    }
                    LineStatusTitle(
                        status = status,
                        key = "${uiState.settings.selectedLine}_${activeReliableCount}_${depotCount}_$offRouteCount",
                    )
                }
                val subtitle = when {
                    !uiState.settings.hasSelectedLine ->
                        tr("Tocca per scegliere", "Tap to choose line")
                    isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                        tr("Stazioni e orari", "Stations & schedule")
                    uiState.settings.dataSourceMode.isFixed ->
                        tr("Solo ${uiState.settings.dataSourceMode.labelIt}", "${uiState.settings.dataSourceMode.labelIt} only")
                    depotCount > 0 && staleOrStuckCount > 0 ->
                        tr(
                            if (staleOrStuckCount == 1) "$depotCount dep. · 1 fermo" else "$depotCount dep. · $staleOrStuckCount fermi",
                            "$depotCount depot · $staleOrStuckCount stalled",
                        )
                    depotCount > 0 && activeReliableCount > 0 ->
                        tr("+$depotCount in deposito", "+$depotCount in depot")
                    offRouteCount > 0 && activeReliableCount > 0 ->
                        tr("+$offRouteCount fuori percorso", "+$offRouteCount off-route")
                    staleOrStuckCount == 1 ->
                        tr("1 non aggiornato", "1 outdated")
                    staleOrStuckCount > 1 ->
                        tr("$staleOrStuckCount non aggiornati", "$staleOrStuckCount outdated")
                    positionsAgeMinutes >= 1L ->
                        tr("Posizioni di $positionsAgeMinutes min fa", "Positions $positionsAgeMinutes min old")
                    uiState.onlineSourcesCount > 0 && !showSourceCount ->
                        tr("In diretta", "Live")
                    uiState.onlineSourcesCount == 1 ->
                        tr("1 fonte live", "1 live feed")
                    uiState.onlineSourcesCount > 1 ->
                        tr("${uiState.onlineSourcesCount} fonti live", "${uiState.onlineSourcesCount} live feeds")
                    else -> tr("Linee e fermate", "Lines & stops")
                }
                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = {
                        if (isReducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(tween(170)) + slideInVertically(tween(190)) { it / 3 })
                                .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(150)) { -it / 3 })
                                .using(SizeTransform(clip = false))
                        }
                    },
                    contentAlignment = Alignment.CenterStart,
                    label = "line_pill_subtitle",
                ) { shownSubtitle ->
                    Text(
                        text = shownSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.settings.dataSourceMode.isFixed) primaryAccent else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(5.dp))
            val chevronIcon = if (chevronPointsUp) {
                Icons.Rounded.KeyboardArrowUp
            } else {
                Icons.Rounded.KeyboardArrowDown
            }
            if (isExpressive && !chevronPointsUp) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = chevronIcon,
                        contentDescription = stringResource(R.string.cd_select_line),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(17.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = chevronIcon,
                    contentDescription = if (chevronPointsUp) null else stringResource(R.string.cd_select_line),
                    tint = TextSubtitle,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (showFavoriteDots) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (isCompactDock) 2.5.dp else 4.dp)
                    .testTag("favorite_lines_swipe_dots"),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (dotIndex in 0 until favDotCount) {
                    val isActiveDot = dotIndex == favActiveDotIndex
                    val dotWidth by animateDpAsState(
                        targetValue = if (isActiveDot) (if (isCompactDock) 8.dp else 9.dp) else 2.5.dp,
                        animationSpec = when {
                            isReducedMotion -> snap()
                            isExpressive -> spring(dampingRatio = 0.78f, stiffness = 520f)
                            else -> LiquidGlassMotion.silkyFast()
                        },
                        label = "fav_swipe_dot_width_$dotIndex",
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (isActiveDot) {
                            primaryAccent.copy(alpha = 0.78f)
                        } else {
                            TextSubtitle.copy(alpha = 0.30f)
                        },
                        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
                        label = "fav_swipe_dot_color_$dotIndex",
                    )
                    Box(
                        modifier = Modifier
                            .width(dotWidth)
                            .height(if (isCompactDock) 2.dp else 2.5.dp)
                            .background(dotColor, CircleShape),
                    )
                }
            }
        }
    }
}

private const val FULL_STATUS_MIN_SCALE = 0.88f

/** What the selected line is doing: [full] wherever it fits, [short] on small phones or with large text. */
private data class LineStatusText(val full: String, val short: String)

/**
 * The most important words of the map, never cut to "Ness…": the short text replaces the full one when that would
 * have to shrink below [FULL_STATUS_MIN_SCALE]. Beyond that, large text is better served by fewer words than by small ones.
 */
@Composable
private fun LineStatusTitle(status: LineStatusText, key: Any) {
    val style = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints {
        val fullFits = remember(status.full, style, constraints.maxWidth, LocalDensity.current) {
            textMeasurer.measure(status.full, style, maxLines = 1).size.width * FULL_STATUS_MIN_SCALE <= constraints.maxWidth
        }
        HeroEntranceText(
            text = if (fullFits) status.full else status.short,
            key = key,
            style = style,
            color = TextPrimary,
            modifier = Modifier.shrinkToFit(minScale = 0.75f),
        )
    }
}

/** Draws the content smaller, down to [minScale], when it is wider than the room it has. Its height does not change. */
private fun Modifier.shrinkToFit(minScale: Float): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (room / minScale).toInt()))
    val scale = (room.toFloat() / placeable.width.coerceAtLeast(1)).coerceAtMost(1f)
    layout(placeable.width.coerceAtMost(room), placeable.height) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    }
}
