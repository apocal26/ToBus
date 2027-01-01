package com.tobus.ui.stopsearch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.linepicker.icon
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Below this height (a 10" tablet held in landscape is 800dp) the discovery strips stand side by side and the
 * inspector drops its hint: stacked, they left the inspector about 160dp and none of the hub's poles was visible.
 */
private const val SHORT_WINDOW_MAX_HEIGHT_DP = 900

private val InspectorPaneShape = RoundedCornerShape(22.dp)
private val InspectorPaneFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0xFF151C2B)
private val InspectorPaneRim: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x34FFFFFF)

/**
 * Adaptive 2-pane Master-Detail layout for the Stops tab on tablets and foldables (>= 740dp).
 *
 * - Full-width discovery strips (Recents & Favorites) sit cleanly above both columns when browsing
 *   (and collapse automatically when the software keyboard is open so results stay spacious).
 * - Left & right columns start at the exact same baseline height for crisp visual balance.
 * - Right-hand Hub Inspector hugs its content height (zero empty void for 2-pole hubs!) while
 *   scrolling cleanly when a major hub has many physical poles.
 */
@Composable
internal fun StopSearchTabletMasterDetailContent(
    hubs: List<StopHubUiModel>,
    favoriteStops: List<FavoriteStop>,
    recentSearchedStops: List<StopSearchEntry>,
    showDiscoverySections: Boolean,
    isQueryEmpty: Boolean,
    isImeVisible: Boolean,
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
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val totalPolesCount = remember(hubs) { hubs.sumOf { it.poles.size } }

    // Default to the actual #1 top result so left list & right inspector always stay visually aligned.
    var selectedHubKey by remember { mutableStateOf<String?>(null) }
    val activeHub = remember(hubs, selectedHubKey) {
        hubs.firstOrNull { it.groupKey == selectedHubKey } ?: hubs.firstOrNull()
    }
    LaunchedEffect(activeHub?.groupKey) {
        if (activeHub != null && selectedHubKey != activeHub.groupKey) {
            selectedHubKey = activeHub.groupKey
        }
    }

    val bottomInsetPad by animateDpAsState(
        targetValue = if (isImeVisible) 10.dp else 22.dp,
        animationSpec = if (styleCache.isReducedMotion) snap() else spring(dampingRatio = 0.88f, stiffness = 420f),
        label = "tablet_stops_bottom_pad",
    )
    val isShortWindow = LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_MAX_HEIGHT_DP
    val showTopDiscovery = showDiscoverySections && !isImeVisible &&
        (recentSearchedStops.isNotEmpty() || favoriteStops.isNotEmpty())

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        // Full-width discovery strips above both columns — fold smoothly with spring physics
        // when the software keyboard opens so landscape tablet typing keeps spacious results.
        AnimatedVisibility(
            visible = showTopDiscovery,
            enter = if (styleCache.isReducedMotion) EnterTransition.None else expandVertically(animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeIn(tween(150)),
            exit = if (styleCache.isReducedMotion) ExitTransition.None else shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 500f)) + fadeOut(tween(100)),
        ) {
            val isSideBySide = isShortWindow && recentSearchedStops.isNotEmpty() && favoriteStops.isNotEmpty()
            // Side by side the row itself has the padding, to line up with the two columns below
            val stripPadding = if (isSideBySide) 0.dp else 24.dp
            val recents: @Composable () -> Unit = {
                RecentSearchedStopsSection(
                    recentStops = recentSearchedStops,
                    horizontalPadding = stripPadding,
                    onSelectStop = onSelectStop,
                    onClear = {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onClearRecentStops()
                    },
                )
            }
            val favorites: @Composable () -> Unit = {
                FavoriteStopsHorizontalSection(
                    favoriteStops = favoriteStops,
                    userLat = userLocation?.lat,
                    userLon = userLocation?.lon,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    cardWidthDp = 248.dp,
                    horizontalPadding = stripPadding,
                    onSelectStop = onSelectStop,
                    onToggleFavoriteStop = onToggleFavoriteStop,
                    styleCache = styleCache,
                )
            }
            if (isSideBySide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(modifier = Modifier.weight(0.46f)) { recents() }
                    Box(modifier = Modifier.weight(0.54f)) { favorites() }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (recentSearchedStops.isNotEmpty()) {
                        recents()
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (favoriteStops.isNotEmpty()) {
                        favorites()
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
        }

        // Aligned column headers row so Master list & Detail inspector start at the exact same Y
        if (hubs.isNotEmpty()) {
            val headerTitle = when {
                !isQueryEmpty -> tr(
                    if (hubs.size == 1) "1 fermata · ${formatPoleCountLabel(totalPolesCount)}" else "${hubs.size} fermate · ${formatPoleCountLabel(totalPolesCount)}",
                    if (hubs.size == 1) "1 stop · ${formatPoleCountLabel(totalPolesCount)}" else "${hubs.size} stops · ${formatPoleCountLabel(totalPolesCount)}",
                )
                activeFilter == StopSearchFilterMode.ACTIVE_LINE && selectedLine.isNotBlank() ->
                    tr("Fermate Linea ${lineDisplayName(selectedLine)}", "Line ${lineDisplayName(selectedLine)} stops")
                activeFilter == StopSearchFilterMode.FAVORITE_LINES ->
                    tr("Fermate delle tue linee", "Stops on your favorite lines")
                userLocation != null ->
                    tr("Vicino a te", "Near you")
                // Under "Tutte": it said "Fermate Linea 12", as if the list held only those
                selectedLine.isNotBlank() ->
                    tr("Suggerite dalla linea ${lineDisplayName(selectedLine)}", "Suggested from line ${lineDisplayName(selectedLine)}")
                else ->
                    tr("Fermate Torino", "Turin stops")
            }
            val headerTint = when (activeFilter) {
                StopSearchFilterMode.ACTIVE_LINE, StopSearchFilterMode.FAVORITE_LINES -> primaryAccent
                else -> secondaryAccent
            }

            AnimatedVisibility(
                visible = !isImeVisible,
                enter = if (styleCache.isReducedMotion) EnterTransition.None else expandVertically(animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeIn(tween(150)),
                exit = if (styleCache.isReducedMotion) ExitTransition.None else shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 500f)) + fadeOut(tween(100)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                        modifier = Modifier.weight(0.46f),
                    )
                    Text(
                        text = if (activeHub?.isMultiPole == true) {
                            tr("Paline del nodo", "Hub poles")
                        } else {
                            tr("Dettaglio fermata", "Stop details")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.54f),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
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
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(top = 1.dp, bottom = bottomInsetPad),
                ) {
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
                                styleCache = styleCache,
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
                                styleCache = styleCache,
                            )
                        }
                    }
                }

                // Right Detail Inspector Pane (~54%): hugs content height cleanly with smooth size morphing!
                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .padding(top = 1.dp, bottom = bottomInsetPad),
                    contentAlignment = Alignment.TopStart,
                ) {
                    if (activeHub != null) {
                        AnimatedContent(
                            targetState = activeHub,
                            modifier = Modifier.fillMaxWidth(),
                            transitionSpec = {
                                if (styleCache.isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(animationSpec = tween(165)) +
                                        slideInVertically(
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
                                        ) { it / 28 })
                                        .togetherWith(fadeOut(animationSpec = tween(105)))
                                        .using(
                                            SizeTransform(clip = false) { _, _ ->
                                                spring(dampingRatio = 0.86f, stiffness = 420f)
                                            },
                                        )
                                }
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
                                styleCache = styleCache,
                                showHint = !isShortWindow,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StopHubTabletInspectorPanel(
    hub: StopHubUiModel,
    highlightTokens: List<String>,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    styleCache: StopCardStyleCache,
    showHint: Boolean,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val onSecondaryAccent = styleCache.onSecondaryAccent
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
            .then(
                if (styleCache.isReducedMotion) {
                    Modifier
                } else {
                    Modifier.animateContentSize(animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f))
                },
            )
            .clip(InspectorPaneShape)
            .cachedGlassCardSurface(
                shape = InspectorPaneShape,
                baseFill = InspectorPaneFill,
                rimColor = InspectorPaneRim,
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = 0.10f,
            )
            .drawWithCache {
                val washBrush = Brush.verticalGradient(
                    colors = listOf(
                        accentTint.copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = 64.dp.toPx(),
                )
                onDrawBehind {
                    drawRect(brush = washBrush)
                }
            }
            .testTag("tablet_stop_hub_inspector"),
    ) {
        // Inspector Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StopHubEmblem(
                isMultiPole = hub.isMultiPole,
                accentColor = accentTint,
                hasFavorite = hub.hasFavoriteStop,
                styleCache = styleCache,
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
                                    "${displayedPoles.size} di ${formatPoleCountLabel(hub.poles.size)}",
                                    "${displayedPoles.size} of ${formatPoleCountLabel(hub.poles.size)}",
                                )
                            } else {
                                formatPoleCountLabel(hub.poles.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accentTint,
                            modifier = Modifier
                                .background(accentTint.copy(alpha = 0.16f), PoleCodePillShape)
                                .border(1.dp, accentTint.copy(alpha = 0.28f), PoleCodePillShape)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    } else {
                        PoleCodeMicroPill(code = hub.poles.first().entry.stopCode, styleCache = styleCache)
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
                            text = formatLineCountLabel(hub.totalDistinctLines),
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 5.dp),
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
            }

            // weight(1f, fill = false) hugs content for 2-pole hubs while scrolling smoothly for 8+ pole hubs
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 6.dp),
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
                        styleCache = styleCache,
                    )
                }
            }

            // Subtle closing micro-footer giving clear guidance without empty dead space
            if (showHint) {
                val isExpressive = ToBusThemeTokens.isExpressive
                val footerDividerColor = HubDividerColor
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0x0AFFFFFF),
                        )
                        .drawBehind {
                            drawLine(
                                color = footerDividerColor,
                                start = Offset(0f, 0f),
                                end = Offset(size.width, 0f),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = tr(
                            "Tocca una palina per aprire arrivi in tempo reale e posizione",
                            "Tap a pole to open live arrivals & map location",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (pole.focusLineCode != null && pole.focusLineTier != null && pole.primaryDirectionLabel != null) {
                        StopLineChipBadge(
                            chip = StopLineChipData(pole.focusLineCode, pole.focusLineTier),
                            styleCache = styleCache,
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
                        styleCache = styleCache,
                    )
                }

                if (pole.isCapolinea) {
                    Text(
                        text = tr("Capolinea", "Terminus"),
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryAccent,
                        modifier = Modifier
                            .background(primaryAccent.copy(alpha = 0.14f), PoleCodePillShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }

                if (remainingLines.isNotEmpty() || pole.overflowLineCount > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(
                            text = tr("Linee in transito", "Serving lines"),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSubtitle,
                        )
                        FastWrapChipRow(
                            horizontalSpacing = 6.dp,
                            verticalSpacing = 6.dp,
                        ) {
                            for (chip in remainingLines) {
                                StopLineChipBadge(chip = chip, styleCache = styleCache)
                            }
                            if (pole.overflowLineCount > 0) {
                                StopLineOverflowPill(count = pole.overflowLineCount, styleCache = styleCache)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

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
