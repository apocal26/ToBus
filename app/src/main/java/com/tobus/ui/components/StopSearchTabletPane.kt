package com.tobus.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TransitStop
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.UserLocationState

private val InspectorPaneShape = RoundedCornerShape(22.dp)
private val InspectorPaneFill = Color(0xFF151C2B)

/**
 * Adaptive 2-pane Master-Detail layout for the Stops tab on tablets and foldables (>= 740dp).
 *
 * Left pane: quick discovery strips (Recents & horizontal Favorites) + selectable hub/stop list.
 * Right pane: live Hub / Stop Inspector showing all physical poles, in-hub clickable line filter pills,
 * exact per-line directions (`→ ...`), and instant 1-tap open with zero accordion layout jumps.
 */
@Composable
internal fun StopSearchTabletMasterDetailContent(
    hubs: List<StopHubUiModel>,
    favoriteStops: List<FavoriteStop>,
    recentSearchedStops: List<StopSearchEntry>,
    showDiscoverySections: Boolean,
    isQueryEmpty: Boolean,
    activeFilter: StopSearchFilterMode,
    selectedLine: String,
    userLocation: UserLocationState?,
    highlightTokens: List<String>,
    stopListState: LazyListState,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectFilter: (StopSearchFilterMode) -> Unit,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onClearRecentStops: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val totalPolesCount = remember(hubs) { hubs.sumOf { it.poles.size } }

    var selectedHubKey by remember { mutableStateOf<String?>(null) }
    val activeHub = remember(hubs, selectedHubKey) {
        hubs.firstOrNull { it.groupKey == selectedHubKey }
            ?: hubs.firstOrNull { it.isMultiPole }
            ?: hubs.firstOrNull()
    }
    LaunchedEffect(activeHub?.groupKey) {
        if (activeHub != null && selectedHubKey != activeHub.groupKey) {
            selectedHubKey = activeHub.groupKey
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Left Master Pane (~46%)
        LazyColumn(
            state = stopListState,
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight()
                .testTag("stop_search_results_list"),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 22.dp),
        ) {
            if (showDiscoverySections && recentSearchedStops.isNotEmpty()) {
                item(key = "stop_recent_section", contentType = "recent_strip") {
                    RecentSearchedStopsSection(
                        recentStops = recentSearchedStops,
                        onSelectStop = onSelectStop,
                        onClear = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onClearRecentStops()
                        },
                    )
                }
            }

            if (showDiscoverySections && favoriteStops.isNotEmpty()) {
                item(key = "stop_fav_carousel", contentType = "fav_carousel") {
                    FavoriteStopsHorizontalSection(
                        favoriteStops = favoriteStops,
                        userLat = userLocation?.lat,
                        userLon = userLocation?.lon,
                        starPath = starPath,
                        starOutlineStroke = starOutlineStroke,
                        cardWidthDp = 224.dp,
                        onSelectStop = onSelectStop,
                        onToggleFavoriteStop = onToggleFavoriteStop,
                        modifier = Modifier.padding(top = if (recentSearchedStops.isNotEmpty()) 4.dp else 0.dp),
                    )
                }
            }

            if (hubs.isNotEmpty()) {
                item(key = "stop_results_context_header", contentType = "section_header") {
                    val headerTitle = when {
                        !isQueryEmpty -> tr(
                            if (hubs.size == 1) "1 fermata · $totalPolesCount paline" else "${hubs.size} fermate · $totalPolesCount paline",
                            if (hubs.size == 1) "1 stop · $totalPolesCount poles" else "${hubs.size} stops · $totalPolesCount poles",
                        )
                        activeFilter == StopSearchFilterMode.ACTIVE_LINE && selectedLine.isNotBlank() ->
                            tr("Fermate Linea $selectedLine", "Line $selectedLine stops")
                        activeFilter == StopSearchFilterMode.FAVORITE_LINES ->
                            tr("Fermate delle tue linee", "Stops on your favorite lines")
                        userLocation != null ->
                            tr("Vicino a te", "Near you")
                        selectedLine.isNotBlank() ->
                            tr("Fermate Linea $selectedLine", "Line $selectedLine stops")
                        else ->
                            tr("Fermate Torino", "Turin stops")
                    }
                    val headerTint = when (activeFilter) {
                        StopSearchFilterMode.ACTIVE_LINE, StopSearchFilterMode.FAVORITE_LINES -> primaryAccent
                        else -> secondaryAccent
                    }
                    StopSectionHeaderRow(
                        icon = if (!isQueryEmpty) Icons.Rounded.Search else Icons.Rounded.Place,
                        iconTint = headerTint,
                        title = headerTitle,
                        badgeText = if (isQueryEmpty) "${hubs.size}" else null,
                        trailingActionLabel = if (activeFilter != StopSearchFilterMode.ALL) {
                            tr("Mostra tutte", "Show all")
                        } else {
                            null
                        },
                        onTrailingAction = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onSelectFilter(StopSearchFilterMode.ALL)
                        },
                        modifier = Modifier.padding(
                            top = if (showDiscoverySections && (recentSearchedStops.isNotEmpty() || favoriteStops.isNotEmpty())) {
                                6.dp
                            } else {
                                0.dp
                            },
                        ),
                    )
                }

                items(
                    count = hubs.size,
                    key = { hubs[it].groupKey },
                    contentType = { if (hubs[it].isMultiPole) "tablet_hub_row" else "tablet_single_row" },
                ) { idx ->
                    val hub = hubs[idx]
                    val isSelected = hub.groupKey == activeHub?.groupKey
                    if (hub.isMultiPole) {
                        StopHubTabletMasterRow(
                            hub = hub,
                            isSelected = isSelected,
                            highlightTokens = highlightTokens,
                            onSelectHub = { selectedHubKey = hub.groupKey },
                        )
                    } else {
                        SingleStopGlassCard(
                            pole = hub.poles.first(),
                            highlightTokens = highlightTokens,
                            starPath = starPath,
                            starOutlineStroke = starOutlineStroke,
                            isHighlightedSelection = isSelected,
                            onSelect = onSelectStop,
                            onToggleFavoriteStop = onToggleFavoriteStop,
                        )
                    }
                }
            }
        }

        // Right Detail Inspector Pane (~54%)
        Box(
            modifier = Modifier
                .weight(0.54f)
                .fillMaxHeight()
                .padding(top = 2.dp, bottom = 22.dp),
        ) {
            if (activeHub != null) {
                AnimatedContent(
                    targetState = activeHub,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(110))
                    },
                    contentKey = { it.groupKey },
                    label = "tablet_hub_inspector_swap",
                ) { hub ->
                    StopHubTabletInspectorPanel(
                        hub = hub,
                        highlightTokens = highlightTokens,
                        starPath = starPath,
                        starOutlineStroke = starOutlineStroke,
                        onSelectStop = onSelectStop,
                        onToggleFavoriteStop = onToggleFavoriteStop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StopHubTabletInspectorPanel(
    hub: StopHubUiModel,
    highlightTokens: List<String>,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val accentTint = if (hub.hasActiveLine) primaryAccent else secondaryAccent

    var selectedHubLine by remember(hub.groupKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(hub.allLineChips) {
        if (selectedHubLine != null && hub.allLineChips.none { it.code.equals(selectedHubLine, ignoreCase = true) }) {
            selectedHubLine = null
        }
    }

    val displayedPoles = remember(hub, selectedHubLine) {
        StopSearchGrouping.filterHubPolesForLine(hub, selectedHubLine)
    }
    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .liquidGlassCardSurface(
                shape = InspectorPaneShape,
                baseFill = InspectorPaneFill,
                rimColor = accentTint.copy(alpha = 0.44f),
                topSheenAlpha = 0.11f,
            )
            .testTag("tablet_stop_hub_inspector"),
    ) {
        // Inspector Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StopHubEmblem(
                isMultiPole = hub.isMultiPole,
                accentColor = accentTint,
                hasFavorite = hub.hasFavoriteStop,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = titleAnnotated,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (hub.isMultiPole) {
                        Text(
                            text = if (selectedHubLine != null) {
                                tr(
                                    "${displayedPoles.size} di ${hub.poles.size} paline",
                                    "${displayedPoles.size} of ${hub.poles.size} poles",
                                )
                            } else {
                                tr("${hub.poles.size} paline", "${hub.poles.size} poles")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accentTint,
                            modifier = Modifier
                                .background(accentTint.copy(alpha = 0.16f), PoleCodePillShape)
                                .border(1.dp, accentTint.copy(alpha = 0.28f), PoleCodePillShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    } else {
                        PoleCodeMicroPill(code = hub.poles.first().entry.stopCode)
                    }
                    if (hub.distanceLabel != null) {
                        Text(
                            text = if (hub.walkMinutesLabel != null) {
                                "${hub.distanceLabel} · ${hub.walkMinutesLabel}"
                            } else {
                                hub.distanceLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                    if (hub.totalDistinctLines > 0) {
                        Text(
                            text = tr("${hub.totalDistinctLines} linee", "${hub.totalDistinctLines} lines"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(1.dp)
                .background(HubDividerColor),
        )

        if (hub.isMultiPole) {
            if (hub.allLineChips.size >= 2) {
                HubInCardLineFilterRow(
                    hubGroupKey = "${hub.groupKey}_inspector",
                    lines = hub.allLineChips,
                    selectedLine = selectedHubLine,
                    onSelectLine = { next ->
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        selectedHubLine = if (selectedHubLine.equals(next, ignoreCase = true)) null else next
                    },
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                )
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = 14.dp),
            ) {
                itemsIndexed(
                    items = displayedPoles,
                    key = { _, pole -> "inspector_pole_${pole.entry.stopId}" },
                ) { index, pole ->
                    HubPoleSubRow(
                        pole = pole,
                        isFirst = index == 0,
                        isLast = index == displayedPoles.lastIndex,
                        starPath = starPath,
                        starOutlineStroke = starOutlineStroke,
                        onSelect = { onSelectStop(pole.entry) },
                        onToggleFavorite = { onToggleFavoriteStop(pole.entry.toTransitStop()) },
                    )
                }
            }
        } else {
            val pole = hub.poles.first()
            val remainingLines = remember(pole) {
                StopSearchGrouping.remainingLinesWithoutFocus(pole)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pole.focusLineCode != null && pole.focusLineTier != null && pole.primaryDirectionLabel != null) {
                        StopLineChipBadge(
                            chip = StopLineChipData(pole.focusLineCode, pole.focusLineTier),
                        )
                    }
                    Text(
                        text = pole.primaryDirectionLabel?.let { "→ $it" }
                            ?: tr("Fermata #${pole.entry.stopCode}", "Stop #${pole.entry.stopCode}"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    StopStarToggleButton(
                        isFavorite = pole.isFavoriteStop,
                        stopName = pole.entry.displayName,
                        stopId = pole.entry.stopId,
                        starPath = starPath,
                        starOutlineStroke = starOutlineStroke,
                        onToggle = {
                            performLightHaptic(
                                view,
                                if (!pole.isFavoriteStop) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                            )
                            onToggleFavoriteStop(pole.entry.toTransitStop())
                        },
                    )
                }

                if (remainingLines.isNotEmpty() || pole.overflowLineCount > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = tr("Linee in transito", "Serving lines"),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSubtitle,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (chip in remainingLines) {
                                StopLineChipBadge(chip = chip)
                            }
                            if (pole.overflowLineCount > 0) {
                                StopLineOverflowPill(count = pole.overflowLineCount)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                val openInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .glassInteractive(interactionSource = openInteraction, hapticKind = null) {
                            onSelectStop(pole.entry)
                        }
                        .background(secondaryAccent, RoundedCornerShape(999.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("tablet_inspector_open_stop_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = tr("Apri passaggi e mappa", "Open arrivals & map"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = onSecondaryAccent,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = onSecondaryAccent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
