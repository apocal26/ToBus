// Horizontal active vehicle chips bar, empty-map status note, and chip visibility/shadow helpers.
package com.tobus.ui.map

import com.tobus.core.GttIdentifiers
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.runTapWithHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * When the row of vehicles above the line button is worth its space: with the location on it says how far each one is,
 * nearest first. Without it, it was only a row of fleet numbers over the map, where the same vehicles can be tapped; it
 * stays for who asked for fleet numbers, and for a screen reader, which cannot reach the vehicles drawn on the map.
 */
internal fun showsVehicleChips(
    settings: UserWidgetSettings,
    hasDistances: Boolean,
    isTouchExplorationOn: Boolean,
): Boolean = settings.showNearbyVehicles && (hasDistances || settings.showVehicleLabels || isTouchExplorationOn)

/** Whether a screen reader is exploring the screen by touch, also when it is turned on with the map open. */
@Composable
internal fun rememberIsTouchExplorationOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var isOn by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { isOn = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return isOn
}

@Composable
internal fun ActiveBusChipsBar(
    sortedVehicles: List<BusVehicle>,
    /** From [showsVehicleChips]. The note for an empty map does not depend on it. */
    showsChips: Boolean = true,
    uiState: ToBusUiState,
    healthByVehicleId: Map<String, VehicleHealthAssessment>,
    resolvedDirectionById: Map<String, Int?>,
    distanceByVehicleId: Map<String, Int> = emptyMap(),
    directionTermini: Map<Int, String> = emptyMap(),
    focusedDirectionFilter: Int? = null,
    onClearDirectionFilter: () -> Unit = {},
    isWideScreen: Boolean,
    isLightBasemap: Boolean,
    onSelectVehicle: (BusVehicle) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
) {
    val view = LocalView.current
if (sortedVehicles.isNotEmpty()) {
    val isReducedMotion = LocalToBusReducedMotion.current
    AnimatedVisibility(
        visible = showsChips,
        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(180)) + slideInVertically(spring(0.72f, 420f)) { it / 2 },
        exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(110)) + slideOutVertically(tween(140)) { it / 2 },
    ) {
    val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
    val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
    val chipsListState = remember(uiState.settings.selectedLine) { LazyListState() }
    var userHasScrolled by remember(uiState.settings.selectedLine) { mutableStateOf(false) }
    LaunchedEffect(chipsListState) {
        snapshotFlow { chipsListState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) userHasScrolled = true
        }
    }
    val firstVehicleKey = sortedVehicles.firstOrNull()?.let { "${it.vehicleId}_${it.lineCode}" }
    LaunchedEffect(firstVehicleKey, uiState.selectedVehicleId) {
        if (!userHasScrolled && uiState.selectedVehicleId == null && firstVehicleKey != null) {
            chipsListState.scrollToItem(0)
        }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val canScrollBackwardState = remember(chipsListState) {
        derivedStateOf { chipsListState.canScrollBackward }
    }
    val canScrollForwardState = remember(chipsListState) {
        derivedStateOf { chipsListState.canScrollForward }
    }
    val hasEdgeFade by remember(canScrollBackwardState, canScrollForwardState) {
        derivedStateOf { canScrollBackwardState.value || canScrollForwardState.value }
    }
    LazyRow(
        state = chipsListState,
        modifier = Modifier
            .fillMaxWidth()
            .roomForShadow(ChipShadowTop, ChipShadowBottom)
            .then(
                if (hasEdgeFade) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithCache {
                            val leftFadePx = 20.dp.toPx()
                            val rightFadePx = 28.dp.toPx()
                            val leftBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = 0f,
                                endX = leftFadePx,
                            )
                            val rightBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = (size.width - rightFadePx).coerceAtLeast(0f),
                                endX = size.width,
                            )
                            onDrawWithContent {
                                drawContent()
                                val fadeLeft = if (isRtl) canScrollForwardState.value else canScrollBackwardState.value
                                val fadeRight = if (isRtl) canScrollBackwardState.value else canScrollForwardState.value
                                if (fadeLeft && size.width > leftFadePx) {
                                    drawRect(
                                        brush = leftBrush,
                                        topLeft = Offset.Zero,
                                        size = Size(leftFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                if (fadeRight && size.width > rightFadePx) {
                                    drawRect(
                                        brush = rightBrush,
                                        topLeft = Offset(size.width - rightFadePx, 0f),
                                        size = Size(rightFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                },
            ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = ChipShadowTop, bottom = ChipShadowBottom),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(sortedVehicles, key = { "${it.vehicleId}_${it.lineCode}" }) { bus ->
            val isSelected = bus.vehicleId == uiState.selectedVehicleId
            val health = healthByVehicleId[bus.vehicleId]
                ?: GttFleetAnalyzer.assess(bus, uiState.routePatterns, uiState.nowMillis)
            val resolvedDir = resolvedDirectionById[bus.vehicleId]
            val directionAccent = when {
                health.isInDepot || health.isOffRoute -> null
                uiState.settings.colorByDirection && resolvedDir == 1 -> paletteSecondary
                else -> palettePrimary
            }
            val directionLabel = resolvedDir?.let { directionTermini[it] }
            ActiveBusDirectionGlassPill(
                bus = bus,
                health = health,
                nowMillis = uiState.nowMillis,
                directionAccent = directionAccent,
                isSelected = isSelected,
                isLightBasemap = isLightBasemap,
                distanceMeters = distanceByVehicleId[bus.vehicleId],
                directionLabel = directionLabel,
                showFleetLabelWithDistance = uiState.settings.showVehicleLabels,
                onClick = { onSelectVehicle(bus) },
                modifier = Modifier.animateItem(),
            )
        }
    }
    }
} else if (emptyMapNeedsNote(uiState, focusedDirectionFilter)) {
    val isFilteredDirectionEmpty = focusedDirectionFilter != null && uiState.lineVehicles.isNotEmpty()
    val isNonLiveLine = GttIdentifiers.isNonLiveTrackedLine(
        uiState.settings.selectedLine,
    )
    val isFixedMato = !isFilteredDirectionEmpty && !isNonLiveLine && uiState.settings.dataSourceMode == DataSourceMode.MATO_LIVE
    val matoStatusDetail = if (isFixedMato) {
        uiState.sourceStatuses.firstOrNull { it.id == "mato_live" }?.detail
    } else {
        null
    }
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isWideScreen) Alignment.CenterStart else Alignment.Center,
    ) {
        MapOverlayGlassPill(
            isLightBasemap = isLightBasemap,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = if (isWideScreen) 420.dp else 360.dp),
        ) {
            val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isTurinMetroLine(uiState.settings.selectedLine)) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(Color(0xFFE3261E), RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "M",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            ),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                } else {
                    Icon(
                        imageVector = ToBusIcons.vehicleForLine(uiState.settings.selectedLine),
                        contentDescription = null,
                        tint = if (isNonLiveLine) ToBusThemeTokens.secondaryAccent else ToBusThemeTokens.primaryAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = when {
                            isFilteredDirectionEmpty ->
                                tr("Nessun mezzo in questa direzione", "No vehicles in this direction")
                            isNonLiveLine ->
                                tr(
                                    "Linea ${lineDisplayName(uiState.settings.selectedLine)} non tracciata dal vivo",
                                    "Line ${lineDisplayName(uiState.settings.selectedLine)} has no live tracking",
                                )
                            uiState.settings.hideInactiveOnMap && uiState.lineVehicles.isNotEmpty() -> {
                                val hiddenCount = uiState.lineVehicles.size
                                if (isSelectedTramLine) {
                                    if (hiddenCount == 1) {
                                        tr(
                                            "1 tram in deposito o fermo nascosto",
                                            "1 depot or stalled tram hidden",
                                        )
                                    } else {
                                        tr(
                                            "$hiddenCount tram in deposito o fermi nascosti",
                                            "$hiddenCount depot or stalled trams hidden",
                                        )
                                    }
                                } else {
                                    if (hiddenCount == 1) {
                                        tr(
                                            "1 mezzo in deposito o fermo nascosto",
                                            "1 depot or stalled bus hidden",
                                        )
                                    } else {
                                        tr(
                                            "$hiddenCount mezzi in deposito o fermi nascosti",
                                            "$hiddenCount depot or stalled buses hidden",
                                        )
                                    }
                                }
                            }
                            uiState.isVehicleDataMissing ->
                                tr("Dati in tempo reale non raggiungibili", "Real-time data unreachable")
                            // Only a source chosen by hand is left: see emptyMapNeedsNote
                            else ->
                                if (isSelectedTramLine) {
                                    tr(
                                        "MaTO Live · 0 tram sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "MaTO Live · 0 trams on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                } else {
                                    tr(
                                        "MaTO Live · 0 mezzi sulla linea ${lineDisplayName(uiState.settings.selectedLine)}",
                                        "MaTO Live · 0 buses on line ${lineDisplayName(uiState.settings.selectedLine)}",
                                    )
                                }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                    )
                    val secondaryLine = when {
                        isNonLiveLine -> tr(
                            "Fermate, arrivi stimati e avvisi GTT disponibili",
                            "Stops, scheduled arrivals & GTT alerts",
                        )
                        !matoStatusDetail.isNullOrBlank() -> matoStatusDetail
                        else -> null
                    }
                    if (secondaryLine != null) {
                        Text(
                            text = secondaryLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextBody.copy(alpha = 0.72f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (isFilteredDirectionEmpty) {
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = { runTapWithHaptic(view, onClearDirectionFilter) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("clear_direction_filter_button"),
                    ) {
                        Text(
                            text = tr("Mostra entrambe", "Show both"),
                            style = MaterialTheme.typography.labelMedium,
                            color = ToBusThemeTokens.primaryAccent,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else if (isFixedMato) {
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = { runTapWithHaptic(view) { onSelectDataSourceMode(DataSourceMode.AUTO) } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("switch_to_auto_source_button"),
                    ) {
                        Text(
                            text = tr("Usa Auto", "Use Auto"),
                            style = MaterialTheme.typography.labelMedium,
                            color = ToBusThemeTokens.secondaryAccent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
}

private val ChipShadowTop = 6.dp

private val ChipShadowBottom = 16.dp

/**
 * Takes [top] and [bottom] more than it tells its parent. The faded row is drawn in a layer as tall as itself, which cut the shadow
 * of the chips along a straight line, plain to see on the light map. With the same room as padding inside, nothing moves.
 */
private fun Modifier.roomForShadow(top: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val above = top.roundToPx()
    val extra = above + bottom.roundToPx()
    val placeable = measurable.measure(constraints.offset(vertical = extra))
    layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) { placeable.place(0, -above) }
}
