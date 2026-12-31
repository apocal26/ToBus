package com.tobus.ui.stopsearch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.scrollEdgeFade
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.SheetListSink
import com.tobus.ui.widgetconfig.navigationBarHeight
import com.tobus.ui.widgetconfig.sinkBelowSheet
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RecentChipShape = RoundedCornerShape(13.dp)
private val FavoriteCardShape = RoundedCornerShape(17.dp)
private val FilterChipShape = RoundedCornerShape(999.dp)
private val EmptyCardShape = RoundedCornerShape(20.dp)

internal val ExpandedByHubKeySaver: Saver<Map<String, Boolean>, Any> = listSaver(
    save = { map ->
        buildList(map.size * 2) {
            map.forEach { (key, expanded) ->
                add(key)
                add(if (expanded) "1" else "0")
            }
        }
    },
    restore = { saved ->
        buildMap(saved.size / 2) {
            var i = 0
            while (i + 1 < saved.size) {
                put(saved[i], saved[i + 1] == "1")
                i += 2
            }
        }
    },
)

@Composable
internal fun StopSearchTabContent(
    isLoadingStopIndex: Boolean,
    stopSearchResults: List<StopSearchEntry>,
    stopSearchUnfilteredCount: Int,
    stopQuery: String,
    activeFilter: StopSearchFilterMode,
    selectedLine: String,
    favoriteLines: List<String>,
    favoriteStops: List<FavoriteStop>,
    favoriteStopIds: Set<String>,
    recentSearchedStops: List<StopSearchEntry>,
    userLocation: UserLocationState?,
    stopListState: LazyListState,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectFilter: (StopSearchFilterMode) -> Unit,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    onClearRecentStops: () -> Unit,
    onDismiss: () -> Unit,
    isTabletWide: Boolean = false,
    isImeVisible: Boolean = false,
    embeddedInDynamicIsland: Boolean = false,
    onRequestUserLocation: (() -> Unit)? = null,
    precomputedHubs: List<StopHubUiModel>? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)
    val latestOnToggleFavoriteStop by rememberUpdatedState(onToggleFavoriteStop)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val stopStyleCache = rememberStopCardStyleCache()

    val userLat = userLocation?.lat
    val userLon = userLocation?.lon
    val favoriteLineSet = remember(favoriteLines) { favoriteLines.toSet() }
    val trimmedQuery = remember(stopQuery) { stopQuery.trim() }
    val isQueryEmpty = trimmedQuery.isEmpty()

    var computedHubs by remember { mutableStateOf<List<StopHubUiModel>>(emptyList()) }
    LaunchedEffect(
        precomputedHubs,
        stopSearchResults,
        trimmedQuery,
        selectedLine,
        favoriteLineSet,
        favoriteStopIds,
        activeFilter,
        userLat,
        userLon,
    ) {
        if (precomputedHubs != null) return@LaunchedEffect
        if (stopSearchResults.isEmpty()) {
            computedHubs = emptyList()
        } else {
            val grouped = withContext(Dispatchers.Default) {
                StopSearchGrouping.groupStopsIntoHubs(
                    entries = stopSearchResults,
                    query = trimmedQuery,
                    selectedLine = selectedLine,
                    favoriteLines = favoriteLineSet,
                    favoriteStopIds = favoriteStopIds,
                    filterMode = activeFilter,
                    userLat = userLat,
                    userLon = userLon,
                )
            }
            computedHubs = grouped
        }
    }
    val hubs = when {
        stopSearchResults.isEmpty() -> emptyList()
        precomputedHubs != null -> precomputedHubs
        else -> computedHubs
    }
    val isGroupingStops = stopSearchResults.isNotEmpty() && hubs.isEmpty()

    // Track per-hub expand state on phone; keying rememberSaveable by query/filter resets on new searches
    // while keeping manual toggles intact across rotation (unlike a LaunchedEffect that would wipe on restore).
    var expandedByHubKey by rememberSaveable(
        trimmedQuery,
        activeFilter.name,
        stateSaver = ExpandedByHubKeySaver,
    ) {
        mutableStateOf<Map<String, Boolean>>(emptyMap())
    }
    val autoExpandedTopKey = remember(hubs, isQueryEmpty) {
        if (!isQueryEmpty) {
            hubs.firstOrNull()?.takeIf { it.isMultiPole }?.groupKey
        } else {
            null
        }
    }

    val highlightTokens = remember(trimmedQuery) {
        StopSearchGrouping.extractQueryTokens(trimmedQuery).filter { tok ->
            tok.length >= 2 && tok.any { it.isLetter() }
        }
    }

    val selectStopAndDismiss = remember(view, embeddedInDynamicIsland) {
        { entry: StopSearchEntry ->
            performLightHaptic(view, LightHapticKind.SWITCH_STOP)
            latestOnSelectStop(entry)
            if (!embeddedInDynamicIsland) {
                latestOnDismiss()
            }
        }
    }

    // Same margin as the tabs and the search field above, which are 4 dp closer to the edge inside the pop-up of the dock
    val horizontalPad = when {
        embeddedInDynamicIsland -> 16.dp
        isTabletWide -> 24.dp
        else -> 20.dp
    }
    val filterBottomSpacer = if (isImeVisible) 6.dp else if (isTabletWide) 12.dp else 8.dp
    val phoneListBottomPad = when {
        embeddedInDynamicIsland -> 12.dp
        isImeVisible -> 10.dp
        else -> 22.dp + navigationBarHeight()
    }

    Column(modifier = modifier) {
        // 1. Sleek Quick-Filter Chip Rail (including 1-tap GPS activation when location is off)
        StopSearchFilterBar(
            activeFilter = activeFilter,
            selectedLine = selectedLine,
            hasFavoriteLines = favoriteLines.isNotEmpty(),
            hasUserLocation = userLocation != null,
            horizontalPadding = horizontalPad,
            onSelectFilter = { next ->
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onSelectFilter(next)
            },
            onRequestUserLocation = onRequestUserLocation?.let { req ->
                {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    req()
                }
            },
        )

        Spacer(modifier = Modifier.height(filterBottomSpacer))

        // 2. Main adaptive body (Tablet 2-Pane Master-Detail vs Phone single column)
        when {
            (isLoadingStopIndex || isGroupingStops) && hubs.isEmpty() && (!isQueryEmpty || (favoriteStops.isEmpty() && recentSearchedStops.isEmpty())) -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .liquidGlassCardSurface(
                                shape = RoundedCornerShape(16.dp),
                                baseFill = HubCardFill,
                                rimColor = HubCardBorderIdle,
                            )
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (ToBusThemeTokens.isExpressive) {
                            ExpressiveMorphingLoader(
                                size = 24.dp,
                                indicatorColor = secondaryAccent,
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = secondaryAccent,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isGroupingStops) {
                                tr("Caricamento fermate…", "Loading stops…")
                            } else {
                                tr("Indicizzazione fermate GTT…", "Indexing GTT stops…")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                    }
                }
            }

            hubs.isEmpty() && stopSearchResults.isEmpty() && (!isQueryEmpty || activeFilter != StopSearchFilterMode.ALL || (favoriteStops.isEmpty() && recentSearchedStops.isEmpty())) -> {
                StopSearchEmptyOrRecoveryState(
                    query = trimmedQuery,
                    activeFilter = activeFilter,
                    selectedLine = selectedLine,
                    unfilteredMatchCount = stopSearchUnfilteredCount,
                    onResetFilter = {
                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        onSelectFilter(StopSearchFilterMode.ALL)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = horizontalPad),
                )
            }

            isTabletWide && hubs.isNotEmpty() -> {
                val showDiscoverySections = isQueryEmpty && activeFilter == StopSearchFilterMode.ALL
                StopSearchTabletMasterDetailContent(
                    hubs = hubs,
                    favoriteStops = favoriteStops,
                    recentSearchedStops = recentSearchedStops,
                    showDiscoverySections = showDiscoverySections,
                    isQueryEmpty = isQueryEmpty,
                    isImeVisible = isImeVisible,
                    activeFilter = activeFilter,
                    selectedLine = selectedLine,
                    userLocation = userLocation,
                    highlightTokens = highlightTokens,
                    stopListState = stopListState,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    onSelectFilter = onSelectFilter,
                    onSelectStop = selectStopAndDismiss,
                    onToggleFavoriteStop = latestOnToggleFavoriteStop,
                    onClearRecentStops = onClearRecentStops,
                    styleCache = stopStyleCache,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }

            else -> {
                val showDiscoverySections = isQueryEmpty && activeFilter == StopSearchFilterMode.ALL
                val totalPolesCount = remember(hubs) { hubs.sumOf { it.poles.size } }

                LazyColumn(
                    state = stopListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(if (embeddedInDynamicIsland) Modifier else Modifier.sinkBelowSheet())
                        .testTag("stop_search_results_list"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(
                        top = 2.dp,
                        bottom = if (embeddedInDynamicIsland) phoneListBottomPad else phoneListBottomPad + SheetListSink,
                    ),
                ) {
                    // Discovery Home: Recent searched stops strip
                    if (showDiscoverySections && recentSearchedStops.isNotEmpty()) {
                        item(key = "stop_recent_section", contentType = "recent_strip") {
                            RecentSearchedStopsSection(
                                recentStops = recentSearchedStops,
                                horizontalPadding = horizontalPad,
                                onSelectStop = selectStopAndDismiss,
                                onClear = {
                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    onClearRecentStops()
                                },
                            )
                        }
                    }

                    // Discovery Home: Compact Horizontal Favorite Stops Carousel
                    // (smoothly tucks away while keyboard is open so nearby stops stay visible above the keyboard)
                    if (showDiscoverySections && !isImeVisible && favoriteStops.isNotEmpty()) {
                        item(key = "stop_fav_carousel", contentType = "fav_carousel") {
                            FavoriteStopsHorizontalSection(
                                favoriteStops = favoriteStops,
                                userLat = userLat,
                                userLon = userLon,
                                starPath = starPath,
                                starOutlineStroke = starOutlineStroke,
                                cardWidthDp = 240.dp,
                                horizontalPadding = horizontalPad,
                                onSelectStop = selectStopAndDismiss,
                                onToggleFavoriteStop = latestOnToggleFavoriteStop,
                                styleCache = stopStyleCache,
                                modifier = Modifier
                                    .padding(top = if (recentSearchedStops.isNotEmpty()) 12.dp else 0.dp),
                            )
                        }
                    }

                    // Context Header for Nearby / Filtered / Search Results
                    if (hubs.isNotEmpty()) {
                        item(key = "stop_results_context_header", contentType = "section_header") {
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
                                modifier = Modifier
                                    .padding(
                                        start = horizontalPad,
                                        end = horizontalPad,
                                        top = if (showDiscoverySections && (recentSearchedStops.isNotEmpty() || favoriteStops.isNotEmpty())) {
                                            14.dp
                                        } else {
                                            0.dp
                                        },
                                    ),
                            )
                        }

                        items(
                            items = hubs,
                            key = { it.groupKey },
                            contentType = { if (it.isMultiPole) "stop_hub_card" else "single_stop_card" },
                        ) { hub ->
                            // A row keeps room inside for when it opens into a card: less margin outside, or its text would
                            // start further in than every heading
                            val itemPadModifier = Modifier.padding(horizontal = horizontalPad - StopRowInnerInset)
                            if (hub.isMultiPole) {
                                val isExpanded = expandedByHubKey[hub.groupKey]
                                    ?: (hub.groupKey == autoExpandedTopKey)
                                val toggleCurrentHub = remember(hub.groupKey, isExpanded) {
                                    {
                                        expandedByHubKey = expandedByHubKey.toMutableMap().apply {
                                            put(hub.groupKey, !isExpanded)
                                        }
                                    }
                                }
                                StopHubAccordionCard(
                                    hub = hub,
                                    isExpanded = isExpanded,
                                    highlightTokens = highlightTokens,
                                    starPath = starPath,
                                    starOutlineStroke = starOutlineStroke,
                                    onToggleExpand = toggleCurrentHub,
                                    onSelectStop = selectStopAndDismiss,
                                    onToggleFavoriteStop = latestOnToggleFavoriteStop,
                                    styleCache = stopStyleCache,
                                    modifier = itemPadModifier,
                                )
                            } else {
                                SingleStopGlassCard(
                                    pole = hub.poles.first(),
                                    highlightTokens = highlightTokens,
                                    starPath = starPath,
                                    starOutlineStroke = starOutlineStroke,
                                    onSelect = selectStopAndDismiss,
                                    onToggleFavoriteStop = latestOnToggleFavoriteStop,
                                    styleCache = stopStyleCache,
                                    modifier = itemPadModifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val StopRowInnerInset = 9.dp

/** As long as the margin of the row, but never nothing: beside the detail pane of a tablet the rows have no margin. */
private fun edgeFadeFor(horizontalPadding: Dp): Dp = horizontalPadding.coerceAtLeast(18.dp)

private val FavoriteCardGap = 10.dp
private val FavoriteCardMinWidth = 208.dp

/** Few cards share the whole width; more than fit keep [scrollingWidth], with the next one half in sight. */
internal fun favoriteCardWidth(available: Dp, cardCount: Int, scrollingWidth: Dp): Dp {
    val sharedWidth = (available - FavoriteCardGap * (cardCount - 1)) / cardCount.coerceAtLeast(1)
    return if (sharedWidth >= FavoriteCardMinWidth) sharedWidth else scrollingWidth
}

@Composable
private fun StopSearchFilterBar(
    activeFilter: StopSearchFilterMode,
    selectedLine: String,
    hasFavoriteLines: Boolean,
    hasUserLocation: Boolean,
    horizontalPadding: Dp,
    onSelectFilter: (StopSearchFilterMode) -> Unit,
    onRequestUserLocation: (() -> Unit)?,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val cleanLine = selectedLine.trim()

    val rowState = rememberLazyListState()
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .scrollEdgeFade(rowState, Orientation.Horizontal, start = edgeFadeFor(horizontalPadding), end = edgeFadeFor(horizontalPadding))
            .testTag("stop_search_filter_bar"),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "filter_all") {
            FilterGlassChip(
                label = tr("Tutte", "All"),
                icon = null,
                selected = activeFilter == StopSearchFilterMode.ALL,
                accentColor = secondaryAccent,
                onClick = { onSelectFilter(StopSearchFilterMode.ALL) },
                modifier = Modifier.testTag("stop_filter_all"),
            )
        }
        // Second, never last: it is the most used one and at the end of the row it was cut off
        if (hasUserLocation) {
            item(key = "filter_nearby") {
                FilterGlassChip(
                    label = tr("Più vicine", "Nearest"),
                    icon = Icons.Rounded.Place,
                    selected = activeFilter == StopSearchFilterMode.NEARBY,
                    accentColor = secondaryAccent,
                    onClick = {
                        onSelectFilter(
                            if (activeFilter == StopSearchFilterMode.NEARBY) {
                                StopSearchFilterMode.ALL
                            } else {
                                StopSearchFilterMode.NEARBY
                            },
                        )
                    },
                    modifier = Modifier.testTag("stop_filter_nearby"),
                )
            }
        } else if (onRequestUserLocation != null) {
            item(key = "filter_enable_location") {
                FilterGlassChip(
                    label = tr("Vicino a me", "Near me"),
                    icon = ToBusIcons.MyLocation,
                    selected = false,
                    accentColor = secondaryAccent,
                    onClick = onRequestUserLocation,
                    modifier = Modifier.testTag("stop_filter_enable_location"),
                )
            }
        }
        if (cleanLine.isNotEmpty()) {
            item(key = "filter_active_line") {
                FilterGlassChip(
                    label = if (cleanLine.equals("METRO", ignoreCase = true) || cleanLine.equals("M1", ignoreCase = true)) {
                        tr("Solo $cleanLine", "$cleanLine only")
                    } else {
                        tr("Solo L.${lineDisplayName(cleanLine)}", "Line ${lineDisplayName(cleanLine)} only")
                    },
                    icon = ToBusIcons.vehicleForLine(cleanLine),
                    selected = activeFilter == StopSearchFilterMode.ACTIVE_LINE,
                    accentColor = primaryAccent,
                    onClick = {
                        onSelectFilter(
                            if (activeFilter == StopSearchFilterMode.ACTIVE_LINE) {
                                StopSearchFilterMode.ALL
                            } else {
                                StopSearchFilterMode.ACTIVE_LINE
                            },
                        )
                    },
                    modifier = Modifier.testTag("stop_filter_active_line"),
                )
            }
        }
        if (hasFavoriteLines) {
            item(key = "filter_fav_lines") {
                FilterGlassChip(
                    label = tr("Le mie linee", "My lines"),
                    icon = Icons.Rounded.Star,
                    selected = activeFilter == StopSearchFilterMode.FAVORITE_LINES,
                    accentColor = primaryAccent,
                    onClick = {
                        onSelectFilter(
                            if (activeFilter == StopSearchFilterMode.FAVORITE_LINES) {
                                StopSearchFilterMode.ALL
                            } else {
                                StopSearchFilterMode.FAVORITE_LINES
                            },
                        )
                    },
                    modifier = Modifier.testTag("stop_filter_favorite_lines"),
                )
            }
        }
    }
}

@Composable
internal fun FilterGlassChip(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color? = null,
) {
    val view = LocalView.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val fillColor = when {
        selected -> accentColor.copy(alpha = 0.22f)
        else -> HubCardFill
    }
    val borderColor = when {
        selected -> accentColor.copy(alpha = 0.70f)
        isExpressive -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
        else -> Color(0x28FFFFFF)
    }
    val contentColor = when {
        selected -> accentColor
        else -> TextBody
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .selectedForAccessibility(selected)
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.TILE),
                role = Role.Button,
                onClick = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 38.dp)
                .drawWithCache {
                    val r = size.height * 0.5f
                    val corner = CornerRadius(r, r)
                    val borderStroke = Stroke(width = 1.dp.toPx())
                    onDrawBehind {
                        drawRoundRect(color = fillColor, cornerRadius = corner)
                        drawRoundRect(
                            color = borderColor,
                            cornerRadius = corner,
                            style = borderStroke,
                        )
                    }
                }
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint ?: contentColor,
                modifier = Modifier.size(15.dp),
            )
        }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
            )
        }
    }
}

@Composable
internal fun RecentSearchedStopsSection(
    recentStops: List<StopSearchEntry>,
    onSelectStop: (StopSearchEntry) -> Unit,
    onClear: () -> Unit,
    horizontalPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr("Ricerche recenti", "Recent searches"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
            )
            Text(
                text = tr("Pulisci", "Clear"),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClear)
                    .padding(start = 6.dp, end = 0.dp, top = 4.dp, bottom = 4.dp)
                    .testTag("clear_recent_stops_button"),
            )
        }
        val recentRowState = rememberLazyListState()
        LazyRow(
            state = recentRowState,
            modifier = Modifier
                .fillMaxWidth()
                .scrollEdgeFade(recentRowState, Orientation.Horizontal, start = edgeFadeFor(horizontalPadding), end = edgeFadeFor(horizontalPadding)),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = horizontalPadding),
        ) {
            items(
                items = recentStops,
                key = { "recent_${it.stopId}" },
            ) { entry ->
                val isExpressive = ToBusThemeTokens.isExpressive
                Row(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clickable(
                            interactionSource = null,
                            indication = pressSquish(PressScale.TILE),
                        ) { onSelectStop(entry) }
                        // Flat, without rim or sheen: a shortcut must weigh less than the favourites below
                        .background(
                            color = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0x12FFFFFF),
                            shape = RecentChipShape,
                        )
                        .padding(horizontal = 11.dp, vertical = 8.dp)
                        .testTag("recent_stop_chip_${entry.stopId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "#${entry.stopCode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                    )
                }
            }
        }
    }
}

/**
 * Compact horizontal carousel of Liquid Glass favorite stop cards so users with many saved stops
 * still see "Vicino a te" immediately above the fold on both phone and tablet.
 */
@Composable
internal fun FavoriteStopsHorizontalSection(
    favoriteStops: List<FavoriteStop>,
    userLat: Double?,
    userLon: Double?,
    starPath: Path,
    starOutlineStroke: Stroke,
    cardWidthDp: Dp,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    horizontalPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val primaryAccent = styleCache.primaryAccent
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        StopSectionHeaderRow(
            icon = Icons.Rounded.Star,
            iconTint = primaryAccent,
            title = tr("Fermate preferite", "Favorite stops"),
            badgeText = "${favoriteStops.size}",
            modifier = Modifier.padding(horizontal = horizontalPadding),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val cardWidth = favoriteCardWidth(maxWidth - horizontalPadding * 2, favoriteStops.size, scrollingWidth = cardWidthDp)
            // The cards come to rest on the margin of the other sections, and the next one fades before the border: cut in half
            // against the rim of the pop-up they looked as if they were falling out of it.
            val cardRowState = rememberLazyListState()
            LazyRow(
                state = cardRowState,
                flingBehavior = rememberSnapFlingBehavior(cardRowState, SnapPosition.Start),
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollEdgeFade(cardRowState, Orientation.Horizontal, start = edgeFadeFor(horizontalPadding), end = edgeFadeFor(horizontalPadding)),
                horizontalArrangement = Arrangement.spacedBy(FavoriteCardGap),
                contentPadding = PaddingValues(horizontal = horizontalPadding),
            ) {
                items(
                    items = favoriteStops,
                    key = { "fav_stop_${it.stopId}" },
                ) { fav ->
                    FavoriteStopGlassCard(
                        fav = fav,
                        userLat = userLat,
                        userLon = userLon,
                        starPath = starPath,
                        cardWidth = cardWidth,
                        styleCache = styleCache,
                        onClick = {
                            onSelectStop(
                                StopSearchEntry(
                                    stopId = fav.stopId,
                                    stopCode = fav.stopCode,
                                    name = fav.name,
                                    lat = fav.lat,
                                    lon = fav.lon,
                                    lines = listOfNotNull(fav.lineCode.takeIf { it.isNotBlank() }),
                                    headsigns = listOfNotNull(fav.terminusName?.takeIf { it.isNotBlank() }),
                                ),
                            )
                        },
                        onToggleFavorite = { onToggleFavoriteStop(fav.toTransitStop()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteStopGlassCard(
    fav: FavoriteStop,
    userLat: Double?,
    userLon: Double?,
    starPath: Path,
    cardWidth: Dp,
    styleCache: StopCardStyleCache,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val distLabel = remember(fav.lat, fav.lon, userLat, userLon) {
        if (userLat != null && userLon != null) {
            val m = GttFleetAnalyzer.haversineMeters(userLat, userLon, fav.lat, fav.lon).roundToInt()
            StopSearchGrouping.formatDistanceMeters(m)
        } else {
            null
        }
    }
    val displayName = remember(fav.name) { shortTurinPlaceName(fav.name) }
    val shortDir = remember(fav.terminusName) {
        fav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
    val removeCd = tr("Rimuovi $displayName dai preferiti", "Remove $displayName from favorites")

    Column(
        modifier = Modifier
            .width(cardWidth)
            .heightIn(min = 82.dp)
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.TILE),
                onClick = onClick,
            )
            .cachedGlassCardSurface(
                shape = FavoriteCardShape,
                baseFill = if (styleCache.isExpressive) styleCache.hubCardFill else Color(0xFF192030),
                rimColor = primaryAccent.copy(alpha = 0.36f),
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = 0.10f,
            )
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)
            .testTag("favorite_stop_search_row_${fav.stopId}"),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = styleCache.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PoleCodeMicroPill(code = fav.stopCode, styleCache = styleCache)
                    if (distLabel != null) {
                        Text(
                            text = distLabel,
                            style = styleCache.labelSmallStyle,
                            color = secondaryAccent,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Accessible 48dp direct unfavorite star action (zero clip/Canvas node)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(
                        interactionSource = null,
                        indication = pressSquish(PressScale.ICON),
                        role = Role.Button,
                    ) {
                        performLightHaptic(view, LightHapticKind.TOGGLE_OFF)
                        onToggleFavorite()
                    }
                    .drawBehind {
                        val dx = (size.width - styleCache.starBoxPx) * 0.5f
                        val dy = (size.height - styleCache.starBoxPx) * 0.5f
                        translate(left = dx, top = dy) {
                            drawPath(
                                path = starPath,
                                color = primaryAccent,
                                style = Fill,
                            )
                        }
                    }
                    .semantics { contentDescription = removeCd }
                    .testTag("favorite_stop_remove_${fav.stopId}"),
            )
        }

        if (shortDir != null || fav.lineCode.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (fav.lineCode.isNotBlank()) {
                    StopLineChipBadge(
                        chip = StopLineChipData(fav.lineCode, StopLineChipTier.FAVORITE),
                        compact = true,
                        styleCache = styleCache,
                    )
                }
                if (shortDir != null) {
                    Text(
                        text = "→ $shortDir",
                        style = styleCache.bodySmallStyle,
                        color = styleCache.textSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun StopSectionHeaderRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    badgeText: String? = null,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badgeText != null) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
                modifier = Modifier
                    .background(
                        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0x16FFFFFF),
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 7.dp, vertical = 1.5.dp),
            )
        }
        if (trailingActionLabel != null && onTrailingAction != null) {
            Text(
                text = trailingActionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = ToBusThemeTokens.secondaryAccent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onTrailingAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun StopSearchEmptyOrRecoveryState(
    query: String,
    activeFilter: StopSearchFilterMode,
    selectedLine: String,
    unfilteredMatchCount: Int,
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val canRecoverWithUnfiltered = activeFilter != StopSearchFilterMode.ALL && unfilteredMatchCount > 0

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassCardSurface(
                    shape = EmptyCardShape,
                    baseFill = HubCardFill,
                    rimColor = HubCardBorderIdle,
                    topSheenAlpha = 0.08f,
                )
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(
                        (if (canRecoverWithUnfiltered) primaryAccent else secondaryAccent).copy(alpha = 0.14f),
                        CircleShape,
                    )
                    .border(
                        1.dp,
                        (if (canRecoverWithUnfiltered) primaryAccent else secondaryAccent).copy(alpha = 0.34f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (canRecoverWithUnfiltered) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (canRecoverWithUnfiltered) primaryAccent else secondaryAccent,
                    modifier = Modifier.size(22.dp),
                )
            }

            val filterLabel = when (activeFilter) {
                StopSearchFilterMode.ACTIVE_LINE -> if (selectedLine.equals("METRO", ignoreCase = true) || selectedLine.equals("M1", ignoreCase = true)) {
                    tr("Solo $selectedLine", "$selectedLine only")
                } else {
                    tr("Solo L.${lineDisplayName(selectedLine)}", "Line ${lineDisplayName(selectedLine)} only")
                }
                StopSearchFilterMode.FAVORITE_LINES -> tr("Le mie linee", "My lines")
                StopSearchFilterMode.NEARBY -> tr("Più vicine", "Nearest")
                StopSearchFilterMode.ALL -> ""
            }

            Text(
                text = when {
                    canRecoverWithUnfiltered && query.isNotBlank() ->
                        tr("Nessun risultato per \"$query\" con «$filterLabel»", "No \"$query\" match under \"$filterLabel\"")
                    canRecoverWithUnfiltered ->
                        tr("Nessuna fermata con «$filterLabel»", "No stops under \"$filterLabel\"")
                    query.isNotBlank() ->
                        tr("Nessuna fermata trovata per \"$query\"", "No stop found for \"$query\"")
                    else ->
                        tr("Cerca qualsiasi fermata di Torino", "Search any Turin stop")
                },
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )

            Text(
                text = when {
                    canRecoverWithUnfiltered ->
                        tr(
                            if (unfilteredMatchCount == 1) {
                                "C'è 1 fermata corrispondente su altre linee"
                            } else {
                                "Ci sono $unfilteredMatchCount paline corrispondenti su altre linee"
                            },
                            if (unfilteredMatchCount == 1) {
                                "1 matching stop found on other lines"
                            } else {
                                "$unfilteredMatchCount matching poles found on other lines"
                            },
                        )
                    else ->
                        tr(
                            "Prova con nome, #codice palina oppure nome + linea (es. Porta Nuova 12)",
                            "Try a stop name, #pole number, or name + line (e.g. Porta Nuova 12)",
                        )
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                textAlign = TextAlign.Center,
            )

            if (canRecoverWithUnfiltered) {
                Spacer(modifier = Modifier.height(2.dp))
                val interaction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .glassInteractive(interactionSource = interaction, hapticKind = null, onClick = onResetFilter)
                        .background(secondaryAccent, FilterChipShape)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("stop_search_reset_filter_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr(
                            "Cerca su tutte le linee ($unfilteredMatchCount)",
                            "Search all lines ($unfilteredMatchCount)",
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = onSecondaryAccent,
                    )
                }
            }
        }
    }
}
