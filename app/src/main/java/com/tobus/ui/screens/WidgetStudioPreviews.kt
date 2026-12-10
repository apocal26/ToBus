package com.tobus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.StopArrival
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.widget.FavoriteAlertsWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Home Screen widgets always render on a fixed dark obsidian RemoteViews backdrop regardless of
// the in-app Light/Dark Material Expressive theme; keep preview ink & chrome strictly fixed-dark.
private val WidgetTextPrimary = Color.White
private val WidgetTextBody = Color(0xEBFFFFFF)
private val WidgetTextSubtitle = Color(0xC7FFFFFF)
private val WidgetRowFill = Color(0x16FFFFFF)
private val WidgetRowBorder = Color(0x26FFFFFF)
private val WidgetDarkShimmer = Brush.linearGradient(
    colors = listOf(Color(0x14FFFFFF), Color(0x28FFFFFF), Color(0x14FFFFFF)),
)

@Composable
internal fun StopsLiveWidgetPreviewCard(
    uiState: ToBusUiState,
    timeLabel: String,
    onRefreshPreview: () -> Unit,
) {
    val favorites = uiState.favoriteStops
    var previewStopIdx by remember(favorites.size) { mutableStateOf(0) }
    val activeFav = favorites.getOrNull(previewStopIdx.coerceIn(0, (favorites.size - 1).coerceAtLeast(0)))
    val refreshInt = remember { MutableInteractionSource() }
    val switchInt = remember { MutableInteractionSource() }
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.ITALY) }

    val groupedLines = remember(activeFav, uiState.stopWidgetPreviewByStopId) {
        if (activeFav == null) {
            emptyList()
        } else {
            val savedLine = activeFav.lineCode.trim().uppercase()
            uiState.stopWidgetPreviewByStopId[activeFav.stopId]
                .orEmpty()
                .groupBy { it.lineCode.trim().uppercase() }
                .entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, List<StopArrival>>> {
                        savedLine.isNotEmpty() && it.key.equals(savedLine, ignoreCase = true)
                    }.thenBy { entry ->
                        entry.value.minOfOrNull { it.arrivalEpochSeconds } ?: Long.MAX_VALUE
                    },
                )
                .map { (code, list) -> code to list.sortedBy { it.arrivalEpochSeconds }.take(3) }
        }
    }

    val widgetPalette = uiState.settings.routeColorPalette
    val widgetPrimaryAccent = Color(widgetPalette.primaryArgb)
    val widgetOnPrimaryAccent = Color(widgetPalette.onPrimaryArgb)

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = 16.dp, shape = RoundedCornerShape(26.dp))
            .background(Color(0xF011131B), RoundedCornerShape(26.dp))
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(26.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header mirroring widget_stop_arrivals.xml (Single Stop + #code · N linee · clock + Switcher + Refresh)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = widgetPrimaryAccent,
                modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(7.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeFav?.let { shortTurinPlaceName(it.name) } ?: tr("Fermate Live", "Live Stops"),
                    style = MaterialTheme.typography.titleSmall,
                    color = WidgetTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val lineCountPart = when (groupedLines.size) {
                    0 -> tr("nessun arrivo", "no arrivals")
                    1 -> tr("1 linea", "1 line")
                    else -> "${groupedLines.size} ${tr("linee", "lines")}"
                }
                Text(
                    text = if (activeFav != null) {
                        "#${activeFav.stopCode} · $lineCountPart · $timeLabel"
                    } else {
                        tr("Nessuna fermata preferita", "No favorite stops")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WidgetTextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (favorites.size > 1) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .glassInteractive(switchInt) {
                            previewStopIdx = (previewStopIdx + 1) % favorites.size
                        }
                        .background(OverlayPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, OverlayPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${previewStopIdx + 1}/${favorites.size} ›",
                        style = MaterialTheme.typography.labelSmall,
                        color = WidgetTextPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(OverlayPillFill, CircleShape)
                    .border(1.dp, OverlayPillBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = WidgetTextPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        if (activeFav == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WidgetRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, WidgetRowBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Text(
                    text = tr(
                        "Tocca una fermata nella Mappa e premi ★ per vedere qui tutte le linee in arrivo in tempo reale.",
                        "Tap a stop on the Map and press ★ to see all incoming lines here in real time.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = WidgetTextSubtitle,
                )
            }
        } else if (uiState.isLoadingStopWidgetPreview && groupedLines.isEmpty()) {
            val shimmerBrush = if (ToBusThemeTokens.isDarkSurface) rememberGlassShimmerBrush() else WidgetDarkShimmer
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(2) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(WidgetRowFill, RoundedCornerShape(14.dp))
                            .border(1.dp, WidgetRowBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GlassShimmerBox(
                                modifier = Modifier
                                    .width(28.dp)
                                    .height(16.dp),
                                shape = RoundedCornerShape(999.dp),
                                brush = shimmerBrush,
                            )
                            GlassShimmerBox(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp),
                                shape = RoundedCornerShape(6.dp),
                                brush = shimmerBrush,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(3) {
                                GlassShimmerBox(
                                    modifier = Modifier
                                        .width(66.dp)
                                        .height(18.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    brush = shimmerBrush,
                                )
                            }
                        }
                    }
                }
            }
        } else if (groupedLines.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WidgetRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, WidgetRowBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                val placeName = shortTurinPlaceName(activeFav.name)
                Text(
                    text = tr(
                        "Nessun passaggio imminente rilevato per $placeName.",
                        "No upcoming arrivals found for $placeName.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = WidgetTextSubtitle,
                )
            }
        } else {
            val savedLine = activeFav.lineCode.trim().uppercase()
            val savedTerminus = activeFav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
            val hasMoreLines = groupedLines.size > 3
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hasMoreLines) {
                            Modifier
                                .heightIn(max = 216.dp)
                                .clip(RoundedCornerShape(14.dp))
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = if (hasMoreLines) 7.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    groupedLines.take(4).forEach { (lineCode, arrivals) ->
                        val isPrimary = savedLine.isNotEmpty() && lineCode.equals(savedLine, ignoreCase = true)
                        val headsign = arrivals
                            .firstOrNull { !com.tobus.data.model.isGenericDirectionLabel(it.headsign) }
                            ?.headsign
                            ?.let(::shortTurinPlaceName)
                            ?: (if (isPrimary) savedTerminus else null)
                            ?: arrivals
                                .firstOrNull { it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", true) }
                                ?.headsign
                                ?.let(::shortTurinPlaceName)
                            ?: ""
                        val useSecondary = isPrimary && uiState.settings.colorByDirection && activeFav.directionId == 1
                        val badgeColor = when {
                            useSecondary -> Color(widgetPalette.secondaryArgb)
                            isPrimary -> widgetPrimaryAccent
                            else -> Color(0x2EFFFFFF)
                        }
                        val badgeInk = when {
                            useSecondary -> Color(widgetPalette.onSecondaryArgb)
                            isPrimary -> widgetOnPrimaryAccent
                            else -> WidgetTextPrimary
                        }
                        PreviewStopCardRow(
                            lineCode = lineCode,
                            isPrimaryLine = isPrimary,
                            primaryAccent = widgetPrimaryAccent,
                            badgeColor = badgeColor,
                            badgeInk = badgeInk,
                            headsign = headsign,
                            arrivals = arrivals,
                            nowMillis = uiState.nowMillis,
                            clockFormat = clockFormat,
                        )
                    }
                }
                if (hasMoreLines) {
                    WidgetPreviewScrollCue(
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetPreviewScrollCue(
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        // Hairline translucent scrollbar on the right edge mirroring widget_scrollbar_thumb.xml
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp, bottom = 26.dp)
                .width(2.5.dp)
                .fillMaxHeight()
                .background(Color(0x18FFFFFF), CircleShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.46f)
                    .background(Color(0x66FFFFFF), CircleShape),
            )
        }
        // Bottom fade gradient + minimal frosted chevron pill mirroring widget_bottom_scroll_fade.xml
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(30.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x000E1117),
                            Color(0xB80E1117),
                            Color(0xF50E1117),
                        ),
                    ),
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .size(width = 28.dp, height = 15.dp)
                    .background(Color(0xCC171D2A), CircleShape)
                    .border(1.dp, Color(0x38FFFFFF), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color(0xE0FFFFFF),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewStopCardRow(
    lineCode: String,
    isPrimaryLine: Boolean,
    primaryAccent: Color,
    badgeColor: Color,
    badgeInk: Color,
    headsign: String,
    arrivals: List<StopArrival>,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
) {
    val hasAnyLive = arrivals.any { it.isRealtime }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isPrimaryLine) primaryAccent.copy(alpha = 0.14f) else WidgetRowFill, RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = if (isPrimaryLine) primaryAccent.copy(alpha = 0.45f) else WidgetRowBorder,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .background(badgeColor, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = lineCode,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeInk,
                )
            }
            Text(
                text = if (headsign.isNotBlank()) "→ $headsign" else tr("Linea $lineCode", "Line $lineCode"),
                style = MaterialTheme.typography.labelMedium,
                color = WidgetTextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (hasAnyLive) tr("● Live", "● Live") else tr("○ Orario", "○ Sched."),
                style = MaterialTheme.typography.labelSmall,
                color = if (hasAnyLive) AccentEmerald else WidgetTextSubtitle,
                maxLines = 1,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val nowWord = tr("Ora", "Now")
            arrivals.forEachIndexed { idx, arr ->
                val mins = arr.minutesUntil(nowMillis).coerceAtLeast(0)
                val clock = clockFormat.format(Date(arr.arrivalEpochSeconds * 1000L))
                val prefix = if (arr.isRealtime) "● " else "○ "
                val text = when (idx) {
                    0 -> "$prefix${if (mins <= 0) nowWord else "$mins min"} · $clock"
                    1 -> "$prefix${if (mins <= 0) nowWord else "${mins}'"} · $clock"
                    else -> "$prefix${if (mins <= 0) nowWord else "${mins}'"}"
                }
                val highlight = arr.isRealtime && idx == 0
                Box(
                    modifier = Modifier
                        .background(
                            color = if (highlight) AccentEmerald.copy(alpha = 0.16f) else Color(0x18FFFFFF),
                            shape = RoundedCornerShape(9.dp),
                        )
                        .border(
                            1.dp,
                            if (highlight) AccentEmerald.copy(alpha = 0.45f) else WidgetRowBorder,
                            RoundedCornerShape(9.dp),
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (highlight) AccentEmerald else if (arr.isRealtime) WidgetTextPrimary else WidgetTextSubtitle,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FavoriteAlertsWidgetPreviewCard(
    uiState: ToBusUiState,
    timeLabel: String,
    onRefreshPreview: () -> Unit,
) {
    val favorites = uiState.favoriteLines
    val refreshInt = remember { MutableInteractionSource() }
    val isItalian = com.tobus.data.model.AppLocale.isItalian()
    val rows = remember(uiState.allAlerts, favorites, uiState.nowMillis, isItalian) {
        FavoriteAlertsWidgetProvider.buildAlertRows(
            alerts = uiState.allAlerts,
            favoriteLines = favorites,
            nowEpochSeconds = uiState.nowMillis / 1000L,
        )
    }
    val favPreview = remember(favorites) {
        favorites.take(4).joinToString(", ") + if (favorites.size > 4) "…" else ""
    }
    val hasAlerts = rows.isNotEmpty()
    val allClear = favorites.isNotEmpty() && !hasAlerts

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = 16.dp, shape = RoundedCornerShape(26.dp))
            .background(Color(0xF00E1117), RoundedCornerShape(26.dp))
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(26.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header mirroring widget_favorite_alerts.xml
        val primaryAccent = Color(uiState.settings.routeColorPalette.primaryArgb)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        if (allClear) Color(0x2434D399) else primaryAccent.copy(alpha = 0.16f),
                        CircleShape,
                    )
                    .border(
                        1.dp,
                        if (allClear) Color(0x5934D399) else primaryAccent.copy(alpha = 0.40f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        favorites.isEmpty() -> "★"
                        allClear -> "✓"
                        else -> "!"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (allClear) AccentEmerald else primaryAccent,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Avvisi Preferite", "Favorite Alerts"),
                    style = MaterialTheme.typography.titleSmall,
                    color = WidgetTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (favorites.isEmpty()) {
                        tr("Nessuna linea preferita", "No favorite lines")
                    } else {
                        "$favPreview · $timeLabel"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = WidgetTextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasAlerts) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(primaryAccent.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                        .border(1.dp, primaryAccent.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (rows.size == 1) tr("1 attivo", "1 active") else "${rows.size} ${tr("attivi", "active")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryAccent,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(OverlayPillFill, CircleShape)
                    .border(1.dp, OverlayPillBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = WidgetTextPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        when {
            favorites.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WidgetRowFill, RoundedCornerShape(14.dp))
                        .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tr("★ Aggiungi le tue linee", "★ Add your lines"),
                        style = MaterialTheme.typography.labelLarge,
                        color = primaryAccent,
                    )
                    Text(
                        text = tr(
                            "Tocca ★ sulle linee che usi per vedere qui deviazioni e avvisi GTT.",
                            "Tap ★ on the lines you use to see GTT diversions and alerts here.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = WidgetTextBody,
                    )
                }
            }

            hasAlerts -> {
                val hasMoreAlerts = rows.size > 2
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (hasMoreAlerts) {
                                Modifier
                                    .heightIn(max = 216.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = if (hasMoreAlerts) 7.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rows.take(3).forEach { row ->
                            val style = row.category.visualStyle(isDarkSurface = true)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (row.isActiveNow) style.accent.copy(alpha = 0.14f) else WidgetRowFill,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .border(
                                        1.dp,
                                        if (row.isActiveNow) style.accent.copy(alpha = 0.42f) else Color(0x24FFFFFF),
                                        RoundedCornerShape(14.dp),
                                    )
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    row.matchedLines.take(3).forEach { code ->
                                        Box(
                                            modifier = Modifier
                                                .background(style.accent, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 7.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = code,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = style.onAccentInk,
                                            )
                                        }
                                    }
                                    if (row.matchedLines.size > 3) {
                                        Box(
                                            modifier = Modifier
                                                .background(OverlayPillFill, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = "+${row.matchedLines.size - 3}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = WidgetTextPrimary,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = row.statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = style.softText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = WidgetTextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.body.isNotBlank()) {
                                    Text(
                                        text = row.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = WidgetTextBody,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (hasMoreAlerts) {
                        WidgetPreviewScrollCue(
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0x1434D399), RoundedCornerShape(14.dp))
                        .border(1.dp, Color(0x3D34D399), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = tr("✓ Servizio regolare", "✓ Regular service"),
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentEmerald,
                    )
                    Text(
                        text = tr(
                            "Nessun avviso o deviazione attiva sulle linee $favPreview.",
                            "No active alerts or diversions on lines $favPreview.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = WidgetTextBody,
                    )
                }
            }
        }
    }
}
