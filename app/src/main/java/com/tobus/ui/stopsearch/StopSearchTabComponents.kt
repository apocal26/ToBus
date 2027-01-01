package com.tobus.ui.stopsearch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.linepicker.icon
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.SheetListSink
import com.tobus.ui.widgetconfig.navigationBarHeight
import com.tobus.ui.widgetconfig.sinkBelowSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
