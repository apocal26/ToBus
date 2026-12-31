// Live stops widget preview card, preview arrival rows, and scrollable overflow cue.
package com.tobus.ui.widgetconfig

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.notifications.StopNoticeStore
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.widget.WidgetMiniatures
import com.tobus.widget.stopWidgetEmptyMessage
import com.tobus.widget.stopWidgetSubtitle
import java.text.SimpleDateFormat
import java.util.Date

private const val PREVIEW_MAX_MINUTES_SHOWN = 99L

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
    val clockFormat = remember { turinClockFormat() }

    val groupedLines = remember(activeFav, uiState.stopWidgetPreviewByStopId) {
        if (activeFav == null) {
            emptyList()
        } else {
            val savedLine = activeFav.lineCode.trim().uppercase()
            com.tobus.data.model.transit.boardRows(uiState.stopWidgetPreviewByStopId[activeFav.stopId].orEmpty())
                .sortedWith(
                    compareByDescending<Pair<String, List<StopArrival>>> { (line, _) ->
                        savedLine.isNotEmpty() && line.equals(savedLine, ignoreCase = true)
                    }.thenBy { (_, list) -> list.first().arrivalEpochSeconds },
                )
                .map { (line, list) -> line to list.take(3) }
        }
    }

    // The same saved notice the real widget reads, brought up to date by refreshStopWidgetPreview
    val context = LocalContext.current
    val stopNotice = remember(activeFav, uiState.stopWidgetPreviewByStopId, uiState.isLoadingStopWidgetPreview) {
        activeFav?.let { StopNoticeStore.saved(context, it.displayCode, System.currentTimeMillis()) }
    }

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val systemDark = isSystemInDarkTheme()
    val isWidgetDark = if (isExpressive) isDarkSurface else systemDark
    val colorScheme = MaterialTheme.colorScheme

    val widgetPalette = uiState.settings.routeColorPalette
    val widgetPrimaryAccent = if (isExpressive) colorScheme.primary else Color(widgetPalette.primaryArgb)
    val widgetOnPrimaryAccent = if (isExpressive) colorScheme.onPrimary else Color(widgetPalette.onPrimaryArgb)

    val cardRadius = if (isExpressive) 28.dp else 26.dp
    val rowRadius = if (isExpressive) 18.dp else 14.dp
    val rootBg = when {
        isExpressive -> colorScheme.surfaceContainerLow
        isWidgetDark -> WidgetGlassDarkSurface
        else -> WidgetGlassLightSurface
    }
    val rootBorder = when {
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.35f)
        isWidgetDark -> WidgetGlassDarkBorder
        else -> WidgetGlassLightBorder
    }
    val titleColor = when {
        isExpressive -> colorScheme.onSurface
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val subtitleColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceVariant
        else -> WidgetGlassLightOnSurfaceVariant
    }
    val bodyColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceSecondary
        else -> WidgetGlassLightOnSurfaceSecondary
    }
    val noticeColor = when {
        isExpressive -> colorScheme.primary
        isWidgetDark -> WidgetGlassDarkNoticeInk
        else -> WidgetGlassLightNoticeInk
    }
    val rowBg = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        isWidgetDark -> WidgetGlassDarkCard
        else -> WidgetGlassLightCard
    }
    val rowBorder = if (isWidgetDark) WidgetGlassDarkCardStroke else WidgetGlassLightCardStroke
    val switcherBg = when {
        isExpressive -> colorScheme.secondaryContainer
        isWidgetDark -> WidgetGlassDarkPill
        else -> WidgetGlassLightPill
    }
    val switcherInk = when {
        isExpressive -> colorScheme.onSecondaryContainer
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val refreshBg = when {
        isExpressive -> colorScheme.primaryContainer
        isWidgetDark -> WidgetGlassDarkPill
        else -> WidgetGlassLightRefreshBg
    }
    val refreshInk = when {
        isExpressive -> colorScheme.onPrimaryContainer
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightRefreshTint
    }
    val useSecondarySign = uiState.settings.colorByDirection && activeFav?.directionId == 1
    val isMetroStop = activeFav != null && isTurinMetroLine(activeFav.lineCode)
    val signBitmap = remember(context, uiState.settings, isWidgetDark, useSecondarySign, isMetroStop) {
        runCatching {
            WidgetMiniatures.stopSign(context, uiState.settings, isWidgetDark, useSecondarySign, isMetroStop).asImageBitmap()
        }.getOrNull()
    }
    val shelterBitmap = remember(context, uiState.settings, isWidgetDark) {
        runCatching {
            WidgetMiniatures.shelter(context, uiState.settings, isWidgetDark).asImageBitmap()
        }.getOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = if (isExpressive) 6.dp else 16.dp, shape = RoundedCornerShape(cardRadius))
            .background(rootBg, RoundedCornerShape(cardRadius))
            .border(1.dp, rootBorder, RoundedCornerShape(cardRadius))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // Header mirroring widget_stop_arrivals.xml (Stop Pole + Stop Name & Metadata + Switcher + Refresh)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (signBitmap != null) {
                Image(
                    bitmap = signBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 29.dp, height = 42.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = widgetPrimaryAccent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeFav?.let { shortTurinPlaceName(it.name) } ?: tr("Fermate Live", "Live Stops"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val lineCount = groupedLines.distinctBy { it.first }.size
                val lineCountPart = when (lineCount) {
                    0 -> tr("nessun arrivo", "no arrivals")
                    1 -> tr("1 linea", "1 line")
                    else -> "$lineCount ${tr("linee", "lines")}"
                }
                Text(
                    text = if (activeFav != null) {
                        stopWidgetSubtitle(activeFav.stopCode, lineCountPart, timeLabel, stopNotice, isNarrow = false)
                    } else {
                        tr("Nessuna fermata preferita", "No favorite stops")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (stopNotice != null) noticeColor else subtitleColor,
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
                        .background(switcherBg, RoundedCornerShape(999.dp))
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, rowBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "${previewStopIdx + 1}/${favorites.size} ›",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = switcherInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(refreshBg, CircleShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, rowBorder, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = refreshInk,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (activeFav == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg, RoundedCornerShape(rowRadius))
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, rowBorder, RoundedCornerShape(rowRadius)),
                    )
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (shelterBitmap != null) {
                    Image(
                        bitmap = shelterBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width = 96.dp, height = 66.dp),
                    )
                }
                Text(
                    text = tr(
                        "Tocca una fermata nella Mappa e premi ★ per vedere qui tutte le linee in arrivo in tempo reale.",
                        "Tap a stop on the Map and press ★ to see all incoming lines here in real time.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = bodyColor,
                    textAlign = TextAlign.Center,
                )
            }
        } else if (uiState.isLoadingStopWidgetPreview && groupedLines.isEmpty()) {
            val shimmerBrush = if (isExpressive) {
                Brush.linearGradient(
                    colors = listOf(
                        colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                        colorScheme.surfaceContainerHigh,
                        colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                    ),
                )
            } else if (isWidgetDark) {
                WidgetGlassDarkShimmer
            } else {
                WidgetGlassLightShimmer
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg, RoundedCornerShape(rowRadius))
                            .then(
                                if (isExpressive) Modifier else Modifier.border(1.dp, rowBorder, RoundedCornerShape(rowRadius)),
                            )
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(44.dp)
                                .height(26.dp),
                            shape = RoundedCornerShape(999.dp),
                            brush = shimmerBrush,
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            GlassShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.78f)
                                    .height(14.dp),
                                shape = RoundedCornerShape(6.dp),
                                brush = shimmerBrush,
                            )
                            GlassShimmerBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.45f)
                                    .height(11.dp),
                                shape = RoundedCornerShape(6.dp),
                                brush = shimmerBrush,
                            )
                        }
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(48.dp)
                                .height(20.dp),
                            shape = RoundedCornerShape(6.dp),
                            brush = shimmerBrush,
                        )
                    }
                }
            }
        } else if (groupedLines.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg, RoundedCornerShape(rowRadius))
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, rowBorder, RoundedCornerShape(rowRadius)),
                    )
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (shelterBitmap != null) {
                    Image(
                        bitmap = shelterBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(width = 96.dp, height = 66.dp),
                    )
                }
                val placeName = shortTurinPlaceName(activeFav.name)
                Text(
                    text = if (stopNotice != null) {
                        stopWidgetEmptyMessage(placeName, emptyList(), savedBoardTime = null, nothingRead = false, notice = stopNotice)
                    } else {
                        tr(
                            "Nessun passaggio imminente rilevato per $placeName.",
                            "No upcoming arrivals found for $placeName.",
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = bodyColor,
                    textAlign = TextAlign.Center,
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
                                .clip(RoundedCornerShape(rowRadius))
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
                            .firstOrNull { !com.tobus.data.model.transit.isGenericDirectionLabel(it.headsign) }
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
                            isExpressive && useSecondary -> colorScheme.tertiary
                            isExpressive && isPrimary -> colorScheme.primary
                            isExpressive -> colorScheme.secondaryContainer
                            useSecondary -> Color(widgetPalette.secondaryArgb)
                            isPrimary -> widgetPrimaryAccent
                            isWidgetDark -> WidgetGlassDarkBadgeNeutralBg
                            else -> WidgetGlassLightBadgeNeutralBg
                        }
                        val badgeInk = when {
                            isExpressive && useSecondary -> colorScheme.onTertiary
                            isExpressive && isPrimary -> colorScheme.onPrimary
                            isExpressive -> colorScheme.onSecondaryContainer
                            useSecondary -> Color(widgetPalette.onSecondaryArgb)
                            isPrimary -> widgetOnPrimaryAccent
                            isWidgetDark -> WidgetGlassDarkOnSurface
                            else -> WidgetGlassLightBadgeNeutralInk
                        }
                        PreviewStopCardRow(
                            lineCode = lineCode,
                            isPrimaryLine = isPrimary,
                            palette = widgetPalette,
                            badgeColor = badgeColor,
                            badgeInk = badgeInk,
                            headsign = headsign,
                            arrivals = arrivals,
                            nowMillis = uiState.nowMillis,
                            clockFormat = clockFormat,
                            isExpressive = isExpressive,
                            isDarkSurface = isWidgetDark,
                        )
                    }
                }
                if (hasMoreLines) {
                    WidgetPreviewScrollCue(
                        modifier = Modifier.matchParentSize(),
                        isExpressive = isExpressive,
                        isDarkSurface = isWidgetDark,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WidgetPreviewScrollCue(
    modifier: Modifier = Modifier,
    isExpressive: Boolean = false,
    isDarkSurface: Boolean = true,
) {
    val colorScheme = MaterialTheme.colorScheme
    val trackColor = when {
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.25f)
        isDarkSurface -> Color(0x18FFFFFF)
        else -> Color(0x180F172A)
    }
    val thumbColor = when {
        isExpressive -> colorScheme.outline.copy(alpha = 0.55f)
        isDarkSurface -> Color(0x59FFFFFF)
        else -> Color(0x59475569)
    }
    val fadeBase = when {
        isExpressive -> colorScheme.surfaceContainerLow
        isDarkSurface -> WidgetGlassDarkSurface
        else -> WidgetGlassLightSurface
    }
    val chevronPillBg = when {
        isExpressive -> colorScheme.secondaryContainer
        isDarkSurface -> Color(0xCC171D2A)
        else -> WidgetGlassLightPill
    }
    val chevronInk = when {
        isExpressive -> colorScheme.onSecondaryContainer
        isDarkSurface -> Color(0xE0FFFFFF)
        else -> WidgetGlassLightOnSurface
    }

    Box(modifier = modifier) {
        // Hairline scrollbar on the right edge mirroring widget_scrollbar_thumb.xml
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp, bottom = 26.dp)
                .width(2.5.dp)
                .fillMaxHeight()
                .background(trackColor, CircleShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.46f)
                    .background(thumbColor, CircleShape),
            )
        }
        // Bottom fade gradient + minimal chevron pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(30.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            fadeBase.copy(alpha = 0f),
                            fadeBase.copy(alpha = 0.72f),
                            fadeBase.copy(alpha = 0.96f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = 2.dp)
                    .size(width = 28.dp, height = 15.dp)
                    .background(chevronPillBg, CircleShape)
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, Color(0x38FFFFFF), CircleShape),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = chevronInk,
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
    palette: RouteColorPalette,
    badgeColor: Color,
    badgeInk: Color,
    headsign: String,
    arrivals: List<StopArrival>,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    isExpressive: Boolean,
    isDarkSurface: Boolean,
) {
    val colorScheme = MaterialTheme.colorScheme
    val first = arrivals.firstOrNull() ?: return
    val rowShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
    val rowBg = when {
        isExpressive && isPrimaryLine -> colorScheme.primaryContainer
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        isPrimaryLine -> glassHighlightBg(palette, isDarkSurface)
        isDarkSurface -> WidgetGlassDarkCard
        else -> WidgetGlassLightCard
    }
    val rowStroke = when {
        isPrimaryLine -> glassHighlightStroke(palette, isDarkSurface)
        isDarkSurface -> WidgetGlassDarkCardStroke
        else -> WidgetGlassLightCardStroke
    }
    val titleColor = when {
        isExpressive && isPrimaryLine -> colorScheme.onPrimaryContainer
        isExpressive -> colorScheme.onSurface
        isDarkSurface -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val subtitleColor = when {
        isExpressive && isPrimaryLine -> colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
        isExpressive -> colorScheme.onSurfaceVariant
        isDarkSurface -> WidgetGlassDarkOnSurfaceVariant
        else -> WidgetGlassLightOnSurfaceVariant
    }
    val liveInk = when {
        isExpressive && !isDarkSurface -> Color(0xFF065F46)
        isExpressive -> Color(0xFF6EE7B7)
        isDarkSurface -> WidgetGlassDarkLiveInk
        else -> WidgetGlassLightLiveInk
    }

    val mins = first.minutesUntil(nowMillis).coerceAtLeast(0).toLong()
    val clock = clockFormat.format(Date(first.arrivalEpochSeconds * 1000L))
    val nowWord = tr("Ora", "Now")
    val isClock = mins > PREVIEW_MAX_MINUTES_SHOWN
    val bigText = if (isClock) clock else if (mins == 0L) nowWord else "$mins"
    val unitText = if (isClock || mins == 0L) null else "min"
    val mark = if (first.isRealtime) "●" else "○"
    val kind = if (first.isRealtime) "Live" else tr("Orario", "Sched.")
    val statusText = if (isClock) "$mark $kind" else "$mark $kind · $clock"
    val later = arrivals.drop(1).take(2)
    val nextText = later.takeIf { it.isNotEmpty() }?.joinToString(" · ", prefix = tr("poi ", "then ")) { arr ->
        val wait = arr.minutesUntil(nowMillis).coerceAtLeast(0).toLong()
        (if (arr.isRealtime) "" else "○ ") + if (wait > PREVIEW_MAX_MINUTES_SHOWN) {
            clockFormat.format(Date(arr.arrivalEpochSeconds * 1000L))
        } else {
            "$wait'"
        }
    }
    val destination = if (headsign.isNotBlank()) {
        com.tobus.data.model.transit.headsignBesideLineBadge(lineCode, headsign)
    } else {
        tr("Linea ${lineDisplayName(lineCode)}", "Line ${lineDisplayName(lineCode)}")
    }

    // Mirrors StopArrivalsWidgetService: [line pill] [destination / poi ...] [big ETA / ● Live · HH:mm]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, rowShape)
            .then(
                if (isExpressive) Modifier else Modifier.border(1.dp, rowStroke, rowShape),
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 44.dp)
                .background(badgeColor, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = lineDisplayName(lineCode),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = badgeInk,
                maxLines = 1,
                softWrap = false,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = destination,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!nextText.isNullOrBlank()) {
                Text(
                    text = nextText,
                    style = MaterialTheme.typography.labelSmall,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = bigText,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (first.isRealtime) liveInk else titleColor,
                    maxLines = 1,
                    softWrap = false,
                )
                if (unitText != null) {
                    Text(
                        text = unitText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (first.isRealtime) liveInk else subtitleColor,
                        modifier = Modifier.padding(bottom = 2.dp),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (first.isRealtime) liveInk else subtitleColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
