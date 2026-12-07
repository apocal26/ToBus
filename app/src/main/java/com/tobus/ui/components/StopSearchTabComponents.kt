package com.tobus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TransitStop
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.UserLocationState
import kotlin.math.roundToInt

private val RecentChipShape = RoundedCornerShape(13.dp)
private val FilterChipShape = RoundedCornerShape(999.dp)
private val EmptyCardShape = RoundedCornerShape(20.dp)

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
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)
    val latestOnToggleFavoriteStop by rememberUpdatedState(onToggleFavoriteStop)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    val userLat = userLocation?.lat
    val userLon = userLocation?.lon
    val favoriteLineSet = remember(favoriteLines) { favoriteLines.toSet() }
    val trimmedQuery = remember(stopQuery) { stopQuery.trim() }
    val isQueryEmpty = trimmedQuery.isEmpty()

    val hubs = remember(
        stopSearchResults,
        trimmedQuery,
        selectedLine,
        favoriteLineSet,
        favoriteStopIds,
        activeFilter,
        userLat,
        userLon,
    ) {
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

    // Track per-hub expand state; when searching, auto-expand the #1 top multi-pole hub
    // so the user immediately sees both sides of the street with zero extra taps!
    var expandedByHubKey by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(trimmedQuery, activeFilter) {
        expandedByHubKey = emptyMap()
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

    val selectStopAndDismiss = remember(view) {
        { entry: StopSearchEntry ->
            performLightHaptic(view, LightHapticKind.SWITCH_STOP)
            latestOnSelectStop(entry)
            latestOnDismiss()
        }
    }

    Column(modifier = modifier) {
        // 1. Sleek Quick-Filter Chip Rail
        StopSearchFilterBar(
            activeFilter = activeFilter,
            selectedLine = selectedLine,
            hasFavoriteLines = favoriteLines.isNotEmpty(),
            hasUserLocation = userLocation != null,
            onSelectFilter = { next ->
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onSelectFilter(next)
            },
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Main scrollable body
        when {
            isLoadingStopIndex && hubs.isEmpty() && (!isQueryEmpty || favoriteStops.isEmpty()) -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .background(Color(0xFF151A26), RoundedCornerShape(16.dp))
                            .border(1.dp, Color(0x20FFFFFF), RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = secondaryAccent,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = tr("Indicizzazione fermate GTT…", "Indexing GTT stops…"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                        )
                    }
                }
            }

            hubs.isEmpty() && (!isQueryEmpty || activeFilter != StopSearchFilterMode.ALL) -> {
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
                        .padding(horizontal = 20.dp),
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
                        .testTag("stop_search_results_list"),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 22.dp),
                ) {
                    // Discovery Home: Recent searched stops strip
                    if (showDiscoverySections && recentSearchedStops.isNotEmpty()) {
                        item(key = "stop_recent_section", contentType = "recent_strip") {
                            RecentSearchedStopsSection(
                                recentStops = recentSearchedStops,
                                onSelectStop = selectStopAndDismiss,
                                onClear = {
                                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    onClearRecentStops()
                                },
                            )
                        }
                    }

                    // Discovery Home: Favorite stops quick access
                    if (showDiscoverySections && favoriteStops.isNotEmpty()) {
                        item(key = "stop_fav_header", contentType = "section_header") {
                            StopSectionHeaderRow(
                                icon = Icons.Rounded.Star,
                                iconTint = primaryAccent,
                                title = tr("Fermate preferite", "Favorite stops"),
                                badgeText = "${favoriteStops.size}",
                                modifier = Modifier.padding(top = if (recentSearchedStops.isNotEmpty()) 4.dp else 0.dp),
                            )
                        }
                        items(
                            items = favoriteStops,
                            key = { "fav_stop_${it.stopId}" },
                            contentType = { "fav_stop_row" },
                        ) { fav ->
                            FavoriteStopCompactRow(
                                fav = fav,
                                userLat = userLat,
                                userLon = userLon,
                                onClick = {
                                    selectStopAndDismiss(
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
                            )
                        }
                    }

                    // Context Header for Nearby / Filtered / Search Results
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
                            items = hubs,
                            key = { it.groupKey },
                            contentType = { if (it.isMultiPole) "stop_hub_card" else "single_stop_card" },
                        ) { hub ->
                            if (hub.isMultiPole) {
                                val isExpanded = expandedByHubKey[hub.groupKey]
                                    ?: (hub.groupKey == autoExpandedTopKey)
                                StopHubAccordionCard(
                                    hub = hub,
                                    isExpanded = isExpanded,
                                    highlightTokens = highlightTokens,
                                    starPath = starPath,
                                    starOutlineStroke = starOutlineStroke,
                                    onToggleExpand = {
                                        expandedByHubKey = expandedByHubKey.toMutableMap().apply {
                                            put(hub.groupKey, !isExpanded)
                                        }
                                    },
                                    onSelectStop = selectStopAndDismiss,
                                    onToggleFavoriteStop = latestOnToggleFavoriteStop,
                                )
                            } else {
                                SingleStopGlassCard(
                                    pole = hub.poles.first(),
                                    highlightTokens = highlightTokens,
                                    starPath = starPath,
                                    starOutlineStroke = starOutlineStroke,
                                    onSelect = selectStopAndDismiss,
                                    onToggleFavoriteStop = latestOnToggleFavoriteStop,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StopSearchFilterBar(
    activeFilter: StopSearchFilterMode,
    selectedLine: String,
    hasFavoriteLines: Boolean,
    hasUserLocation: Boolean,
    onSelectFilter: (StopSearchFilterMode) -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val cleanLine = selectedLine.trim()

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stop_search_filter_bar"),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "filter_all") {
            StopFilterGlassChip(
                label = tr("Tutte", "All"),
                icon = null,
                selected = activeFilter == StopSearchFilterMode.ALL,
                accentColor = secondaryAccent,
                onClick = { onSelectFilter(StopSearchFilterMode.ALL) },
                modifier = Modifier.testTag("stop_filter_all"),
            )
        }
        if (cleanLine.isNotEmpty()) {
            item(key = "filter_active_line") {
                StopFilterGlassChip(
                    label = tr("Solo L.$cleanLine", "Line $cleanLine only"),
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
                StopFilterGlassChip(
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
        if (hasUserLocation) {
            item(key = "filter_nearby") {
                StopFilterGlassChip(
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
        }
    }
}

@Composable
private fun StopFilterGlassChip(
    label: String,
    icon: ImageVector?,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val fillColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.20f) else Color(0xFF151A26),
        animationSpec = tween(160),
        label = "filter_chip_fill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.65f) else Color(0x22FFFFFF),
        animationSpec = tween(160),
        label = "filter_chip_border",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) accentColor else TextBody,
        animationSpec = tween(160),
        label = "filter_chip_text",
    )

    Row(
        modifier = modifier
            .heightIn(min = 38.dp)
            .glassInteractive(interactionSource = interaction, hapticKind = null, onClick = onClick)
            .background(fillColor, FilterChipShape)
            .border(1.dp, borderColor, FilterChipShape)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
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

@Composable
private fun RecentSearchedStopsSection(
    recentStops: List<StopSearchEntry>,
    onSelectStop: (StopSearchEntry) -> Unit,
    onClear: () -> Unit,
) {
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("clear_recent_stops_button"),
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(
                items = recentStops,
                key = { "recent_${it.stopId}" },
            ) { entry ->
                Row(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RecentChipShape)
                        .background(Color(0xFF161C29), RecentChipShape)
                        .border(1.dp, Color(0x22FFFFFF), RecentChipShape)
                        .clickable { onSelectStop(entry) }
                        .padding(horizontal = 11.dp, vertical = 8.dp)
                        .testTag("recent_stop_chip_${entry.stopId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(secondaryAccent, CircleShape),
                    )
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

@Composable
private fun FavoriteStopCompactRow(
    fav: FavoriteStop,
    userLat: Double?,
    userLon: Double?,
    onClick: () -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF191F2E), RoundedCornerShape(16.dp))
            .border(1.dp, primaryAccent.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("favorite_stop_search_row_${fav.stopId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(primaryAccent.copy(alpha = 0.16f), RoundedCornerShape(11.dp))
                .border(1.dp, primaryAccent.copy(alpha = 0.34f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = primaryAccent,
                modifier = Modifier.size(17.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                PoleCodeMicroPill(code = fav.stopCode)
            }
            if (shortDir != null || fav.lineCode.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (fav.lineCode.isNotBlank()) {
                        StopLineChipBadge(
                            chip = StopLineChipData(fav.lineCode, StopLineChipTier.FAVORITE),
                            compact = true,
                        )
                    }
                    if (shortDir != null) {
                        Text(
                            text = "→ $shortDir",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (distLabel != null) {
            Text(
                text = distLabel,
                style = MaterialTheme.typography.labelSmall,
                color = secondaryAccent,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StopSectionHeaderRow(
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
                    .background(Color(0x16FFFFFF), RoundedCornerShape(999.dp))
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
                .background(Color(0xFF151A26), EmptyCardShape)
                .border(1.dp, Color(0x20FFFFFF), EmptyCardShape)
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
                StopSearchFilterMode.ACTIVE_LINE -> tr("Solo L.$selectedLine", "Line $selectedLine only")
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
