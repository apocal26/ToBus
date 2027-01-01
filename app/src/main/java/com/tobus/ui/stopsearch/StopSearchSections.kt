// Recent searches strip, favorite stops horizontal carousel, section header row, and empty/recovery state for the Stops tab.
package com.tobus.ui.stopsearch

import com.tobus.core.haversineMeters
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.scrollEdgeFade
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.roundToInt

private val RecentChipShape = RoundedCornerShape(13.dp)

private val FavoriteCardShape = RoundedCornerShape(17.dp)

private val EmptyCardShape = RoundedCornerShape(20.dp)

/** As long as the margin of the row, but never nothing: beside the detail pane of a tablet the rows have no margin. */
internal fun edgeFadeFor(horizontalPadding: Dp): Dp = horizontalPadding.coerceAtLeast(18.dp)

private val FavoriteCardGap = 10.dp

private val FavoriteCardMinWidth = 208.dp

/** Few cards share the whole width; more than fit keep [scrollingWidth], with the next one half in sight. */
internal fun favoriteCardWidth(available: Dp, cardCount: Int, scrollingWidth: Dp): Dp {
    val sharedWidth = (available - FavoriteCardGap * (cardCount - 1)) / cardCount.coerceAtLeast(1)
    return if (sharedWidth >= FavoriteCardMinWidth) sharedWidth else scrollingWidth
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
            val m = haversineMeters(userLat, userLon, fav.lat, fav.lon).roundToInt()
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
internal fun StopSearchEmptyOrRecoveryState(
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
