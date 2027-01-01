// Horizontal filter bar and glass filter chips for narrowing stop search results (All, Nearest, Active line, My lines).
package com.tobus.ui.stopsearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.scrollEdgeFade
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.ToBusThemeTokens

internal val FilterChipShape = RoundedCornerShape(999.dp)

@Composable
internal fun StopSearchFilterBar(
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
