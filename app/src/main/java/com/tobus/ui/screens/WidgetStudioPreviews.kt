package com.tobus.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.StopArrival
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.data.model.turinClockFormat
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.ui.theme.visualStyle
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.notifications.StopNoticeStore
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.stopWidgetEmptyMessage
import com.tobus.widget.stopWidgetSubtitle
import java.text.SimpleDateFormat
import java.util.Date

// Liquid Glass fixed-dark widget preview tokens (preserved verbatim for Liquid Glass style).
private val WidgetTextPrimary = Color.White
private val WidgetTextBody = Color(0xEBFFFFFF)
private val WidgetTextSubtitle = Color(0xC7FFFFFF)
private val WidgetRowFill = Color(0x16FFFFFF)
private val WidgetRowBorder = Color(0x26FFFFFF)
private val WidgetDarkShimmer = Brush.linearGradient(
    colors = listOf(Color(0x14FFFFFF), Color(0x28FFFFFF), Color(0x14FFFFFF)),
)

@Composable
internal fun rememberWidgetPreviewWallpaperBrush(): Brush {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    return remember(isExpressive, isDarkSurface, colorScheme) {
        when {
            isExpressive && !isDarkSurface -> Brush.verticalGradient(
                colors = listOf(
                    colorScheme.surfaceContainerHigh,
                    colorScheme.surfaceContainer,
                ),
            )
            isExpressive -> Brush.linearGradient(
                colors = listOf(
                    colorScheme.surfaceContainerLowest,
                    colorScheme.surfaceContainerLow,
                    colorScheme.surfaceContainer,
                ),
            )
            else -> Brush.linearGradient(
                colors = listOf(Color(0xFF0E1626), Color(0xFF080A10), Color(0xFF142133)),
            )
        }
    }
}

@Composable
internal fun MapLiveWidgetPreviewCard(
    lineCode: String,
    isSquare: Boolean,
    aspectRatio: Float,
    bitmap: Bitmap?,
    isRefreshing: Boolean,
    displayedCount: Int,
    timeLabel: String,
    routeColorPalette: RouteColorPalette,
    effectiveMapIsDark: Boolean,
    useSecondaryBadge: Boolean = false,
    terminusShort: String? = null,
    onRefreshPreview: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme

    val widgetPrimaryColor = when {
        isExpressive && useSecondaryBadge -> colorScheme.tertiary
        isExpressive -> colorScheme.primary
        useSecondaryBadge -> Color(routeColorPalette.secondaryArgb)
        else -> Color(routeColorPalette.primaryArgb)
    }
    val widgetOnPrimaryColor = when {
        isExpressive && useSecondaryBadge -> colorScheme.onTertiary
        isExpressive -> colorScheme.onPrimary
        useSecondaryBadge -> Color(routeColorPalette.onSecondaryArgb)
        else -> Color(routeColorPalette.onPrimaryArgb)
    }
    val widgetTextPrimary = if (isExpressive) colorScheme.onSurface else Color.White
    val widgetTextSubtitle = if (isExpressive) colorScheme.onSurfaceVariant else Color(0xC7FFFFFF)
    val mapPillFill = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        else -> OverlayPillFill
    }
    val mapPillBorder = if (isExpressive) {
        colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.55f else 0.72f)
    } else {
        OverlayPillBorder
    }
    val mapRefreshFill = if (isExpressive) colorScheme.primaryContainer else OverlayPillFill
    val mapRefreshInk = if (isExpressive) colorScheme.onPrimaryContainer else Color.White
    val mapLiveDotColor = if (isExpressive) ToBusThemeTokens.liveEmerald else AccentEmerald
    val mapCornerRadius = if (isExpressive) 28.dp else 26.dp
    val mapFrameBorderColor = if (isExpressive) {
        colorScheme.outlineVariant.copy(alpha = 0.42f)
    } else {
        Color(0x38FFFFFF)
    }

    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .shadow(elevation = if (isExpressive) 6.dp else 16.dp, shape = RoundedCornerShape(mapCornerRadius))
            .clip(RoundedCornerShape(mapCornerRadius))
            .background(
                if (isExpressive) {
                    colorScheme.surfaceContainerLow
                } else if (effectiveMapIsDark) {
                    Color(0xFF12151C)
                } else {
                    Color(0xFFECEFF3)
                },
            )
            .border(1.dp, mapFrameBorderColor, RoundedCornerShape(mapCornerRadius)),
    ) {
        val mapShimmerBrush = if (isExpressive) {
            Brush.linearGradient(
                colors = listOf(
                    colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                    colorScheme.surfaceContainerHigh,
                    colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                ),
            )
        } else if (isDarkSurface) {
            rememberGlassShimmerBrush()
        } else {
            WidgetDarkShimmer
        }
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.widget_description),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isRefreshing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(mapShimmerBrush),
                )
            }
        } else {
            val shimmerBrush = mapShimmerBrush
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(shimmerBrush)
                    .padding(14.dp),
            ) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassShimmerBox(
                        modifier = Modifier
                            .width(96.dp)
                            .height(14.dp),
                        shape = RoundedCornerShape(999.dp),
                        brush = shimmerBrush,
                    )
                    GlassShimmerBox(
                        modifier = Modifier
                            .width(64.dp)
                            .height(10.dp),
                        shape = RoundedCornerShape(999.dp),
                        brush = shimmerBrush,
                    )
                }
            }
        }

        // Top-left pill (mirrors actual RemoteViews in both Material Expressive & Liquid Glass)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(if (isSquare) 8.dp else 10.dp)
                .padding(end = if (isSquare) 42.dp else 52.dp)
                .background(mapPillFill, RoundedCornerShape(999.dp))
                .border(1.dp, mapPillBorder, RoundedCornerShape(999.dp))
                .padding(
                    start = if (isSquare) 3.dp else 4.dp,
                    top = if (isSquare) 3.dp else 4.dp,
                    end = if (isSquare) 8.dp else 10.dp,
                    bottom = if (isSquare) 3.dp else 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .background(widgetPrimaryColor, RoundedCornerShape(999.dp))
                    .padding(horizontal = if (isSquare) 6.dp else 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = lineDisplayName(lineCode).ifBlank { "—" },
                    style = MaterialTheme.typography.labelSmall,
                    color = widgetOnPrimaryColor,
                )
            }
            Spacer(modifier = Modifier.width(if (isSquare) 6.dp else 8.dp))
            val isPreviewNonLive = GtfsRtProtobufParser.isNonLiveTrackedLine(lineCode)
            val isPreviewTram = isTurinTramLine(lineCode)
            val previewDotColor = if (isPreviewNonLive && displayedCount == 0) {
                ToBusThemeTokens.secondaryAccent
            } else {
                mapLiveDotColor
            }
            Box(
                modifier = Modifier
                    .size(if (isSquare) 6.dp else 7.dp)
                    .background(previewDotColor, CircleShape),
            )
            Spacer(modifier = Modifier.width(4.dp))
            val basePreviewStatus = when {
                isSquare -> if (isPreviewNonLive && displayedCount == 0) "M1" else "$displayedCount"
                isPreviewNonLive && displayedCount == 0 -> tr("Orari stimati", "Scheduled")
                isPreviewTram && displayedCount == 0 -> tr("Nessun tram", "No trams")
                isPreviewTram && displayedCount == 1 -> tr("1 tram", "1 tram")
                isPreviewTram -> "$displayedCount ${tr("tram", "trams")}"
                displayedCount == 0 -> tr("Nessun mezzo", "No buses")
                displayedCount == 1 -> tr("1 mezzo", "1 bus")
                else -> "$displayedCount ${tr("mezzi", "buses")}"
            }
            val cleanTerminus = terminusShort?.takeIf { !isSquare && it.isNotBlank() && lineCode.isNotBlank() }
                ?.let { name -> if (name.length > 16) name.take(15).trimEnd() + "…" else name }
            val fullStatus = if (cleanTerminus != null) {
                "$basePreviewStatus · → $cleanTerminus"
            } else {
                basePreviewStatus
            }
            Text(
                text = fullStatus,
                style = MaterialTheme.typography.labelSmall,
                color = widgetTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Top-right refresh circle
        val refreshInt = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(if (isSquare) 8.dp else 10.dp)
                .size(if (isSquare) 30.dp else 34.dp)
                .then(
                    if (onRefreshPreview != null) {
                        Modifier.glassInteractive(refreshInt, onClick = onRefreshPreview)
                    } else {
                        Modifier
                    },
                )
                .background(mapRefreshFill, CircleShape)
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(1.dp, OverlayPillBorder, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.widget_tap_to_refresh),
                tint = mapRefreshInk,
                modifier = Modifier.size(if (isSquare) 15.dp else 17.dp),
            )
        }

        // Bottom-left timestamp pill
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(if (isSquare) 8.dp else 10.dp)
                .background(mapPillFill, RoundedCornerShape(999.dp))
                .border(1.dp, mapPillBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = widgetTextSubtitle,
            )
        }
    }
}

/** widget_glass_accent_gold_ink of the dark widget: the glass preview is always dark. */
private val WidgetNoticeAmber = Color(0xFFFCD34D)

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
            com.tobus.data.model.boardRows(uiState.stopWidgetPreviewByStopId[activeFav.stopId].orEmpty())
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
    val colorScheme = MaterialTheme.colorScheme

    val widgetPalette = uiState.settings.routeColorPalette
    val widgetPrimaryAccent = if (isExpressive) colorScheme.primary else Color(widgetPalette.primaryArgb)
    val widgetOnPrimaryAccent = if (isExpressive) colorScheme.onPrimary else Color(widgetPalette.onPrimaryArgb)

    val cardRadius = if (isExpressive) 28.dp else 26.dp
    val rowRadius = if (isExpressive) 18.dp else 14.dp
    val rootBg = if (isExpressive) colorScheme.surfaceContainerLow else Color(0xF011131B)
    val titleColor = if (isExpressive) colorScheme.onSurface else WidgetTextPrimary
    val subtitleColor = if (isExpressive) colorScheme.onSurfaceVariant else WidgetTextSubtitle
    val noticeColor = if (isExpressive) colorScheme.primary else WidgetNoticeAmber
    val rowBg = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        else -> WidgetRowFill
    }
    val switcherBg = if (isExpressive) colorScheme.secondaryContainer else OverlayPillFill
    val switcherInk = if (isExpressive) colorScheme.onSecondaryContainer else WidgetTextPrimary
    val refreshBg = if (isExpressive) colorScheme.primaryContainer else OverlayPillFill
    val refreshInk = if (isExpressive) colorScheme.onPrimaryContainer else WidgetTextPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = if (isExpressive) 6.dp else 16.dp, shape = RoundedCornerShape(cardRadius))
            .background(rootBg, RoundedCornerShape(cardRadius))
            .then(
                if (isExpressive) {
                    Modifier.border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(cardRadius))
                } else {
                    Modifier.border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(cardRadius))
                },
            )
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
                                Modifier.border(1.dp, OverlayPillBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${previewStopIdx + 1}/${favorites.size} ›",
                        style = MaterialTheme.typography.labelSmall,
                        color = switcherInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(refreshBg, CircleShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, OverlayPillBorder, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = refreshInk,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        if (activeFav == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg, RoundedCornerShape(rowRadius))
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, WidgetRowBorder, RoundedCornerShape(rowRadius)),
                    )
                    .padding(12.dp),
            ) {
                Text(
                    text = tr(
                        "Tocca una fermata nella Mappa e premi ★ per vedere qui tutte le linee in arrivo in tempo reale.",
                        "Tap a stop on the Map and press ★ to see all incoming lines here in real time.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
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
            } else if (isDarkSurface) {
                rememberGlassShimmerBrush()
            } else {
                WidgetDarkShimmer
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(2) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(rowBg, RoundedCornerShape(rowRadius))
                            .then(
                                if (isExpressive) Modifier else Modifier.border(1.dp, WidgetRowBorder, RoundedCornerShape(rowRadius)),
                            )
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
                    .background(rowBg, RoundedCornerShape(rowRadius))
                    .then(
                        if (isExpressive) Modifier else Modifier.border(1.dp, WidgetRowBorder, RoundedCornerShape(rowRadius)),
                    )
                    .padding(12.dp),
            ) {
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
                    color = subtitleColor,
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
                            isExpressive && useSecondary -> colorScheme.tertiary
                            isExpressive && isPrimary -> colorScheme.primary
                            isExpressive -> colorScheme.secondaryContainer
                            useSecondary -> Color(widgetPalette.secondaryArgb)
                            isPrimary -> widgetPrimaryAccent
                            else -> Color(0x2EFFFFFF)
                        }
                        val badgeInk = when {
                            isExpressive && useSecondary -> colorScheme.onTertiary
                            isExpressive && isPrimary -> colorScheme.onPrimary
                            isExpressive -> colorScheme.onSecondaryContainer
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
                            isExpressive = isExpressive,
                            isDarkSurface = isDarkSurface,
                        )
                    }
                }
                if (hasMoreLines) {
                    WidgetPreviewScrollCue(
                        modifier = Modifier.matchParentSize(),
                        isExpressive = isExpressive,
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetPreviewScrollCue(
    modifier: Modifier = Modifier,
    isExpressive: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val trackColor = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.25f) else Color(0x18FFFFFF)
    val thumbColor = if (isExpressive) colorScheme.outline.copy(alpha = 0.55f) else Color(0x66FFFFFF)
    val fadeBase = if (isExpressive) colorScheme.surfaceContainerLow else Color(0xFF0E1117)
    val chevronPillBg = if (isExpressive) colorScheme.secondaryContainer else Color(0xCC171D2A)
    val chevronInk = if (isExpressive) colorScheme.onSecondaryContainer else Color(0xE0FFFFFF)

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
        // Bottom fade gradient + minimal chevron pill mirroring widget_bottom_scroll_fade / widget_exp_bottom_fade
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
    primaryAccent: Color,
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
    val hasAnyLive = arrivals.any { it.isRealtime }
    val rowShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
    val rowBg = when {
        isExpressive && isPrimaryLine -> colorScheme.primaryContainer
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        isPrimaryLine -> primaryAccent.copy(alpha = 0.14f)
        else -> WidgetRowFill
    }
    val headsignColor = when {
        isExpressive && isPrimaryLine -> colorScheme.onPrimaryContainer
        isExpressive -> colorScheme.onSurface
        else -> WidgetTextBody
    }
    val liveInk = when {
        isExpressive && !isDarkSurface -> Color(0xFF065F46)
        isExpressive -> Color(0xFF6EE7B7)
        else -> AccentEmerald
    }
    val liveChipBg = when {
        isExpressive && !isDarkSurface -> Color(0xFFD1FAE5)
        isExpressive -> Color(0xFF0E3B2B)
        else -> AccentEmerald.copy(alpha = 0.16f)
    }
    val schedChipBg = when {
        isExpressive -> colorScheme.surfaceContainerHighest
        else -> Color(0x18FFFFFF)
    }
    val statusColor = when {
        hasAnyLive -> liveInk
        isExpressive && isPrimaryLine -> colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
        isExpressive -> colorScheme.onSurfaceVariant
        else -> WidgetTextSubtitle
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg, rowShape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(
                        width = 1.dp,
                        color = if (isPrimaryLine) primaryAccent.copy(alpha = 0.45f) else WidgetRowBorder,
                        shape = rowShape,
                    )
                },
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
                    text = lineDisplayName(lineCode),
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeInk,
                )
            }
            Text(
                text = if (headsign.isNotBlank()) "→ ${com.tobus.data.model.headsignBesideLineBadge(lineCode, headsign)}" else tr("Linea ${lineDisplayName(lineCode)}", "Line ${lineDisplayName(lineCode)}"),
                style = MaterialTheme.typography.labelMedium,
                color = headsignColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (hasAnyLive) tr("● Live", "● Live") else tr("○ Orario", "○ Sched."),
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                maxLines = 1,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val nowWord = tr("Ora", "Now")
            val chipShape = RoundedCornerShape(if (isExpressive) 10.dp else 9.dp)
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
                val chipInk = when {
                    highlight -> liveInk
                    isExpressive && arr.isRealtime -> colorScheme.onSurface
                    isExpressive -> colorScheme.onSurfaceVariant
                    arr.isRealtime -> WidgetTextPrimary
                    else -> WidgetTextSubtitle
                }
                Box(
                    modifier = Modifier
                        .background(
                            color = if (highlight) liveChipBg else schedChipBg,
                            shape = chipShape,
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (highlight) AccentEmerald.copy(alpha = 0.45f) else WidgetRowBorder,
                                    chipShape,
                                )
                            },
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall,
                        color = chipInk,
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
    val rows = remember(uiState.allAlerts, favorites, uiState.nowMillis / 60_000L, isItalian) {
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
    val allClear = favorites.isNotEmpty() && !hasAlerts && uiState.alertsKnown
    val hasCritical = rows.any { it.category == ServiceAlertCategory.CRITICAL }

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val cardRadius = if (isExpressive) 28.dp else 26.dp
    val rowRadius = if (isExpressive) 18.dp else 14.dp

    val rootBg = if (isExpressive) colorScheme.surfaceContainerLow else Color(0xF00E1117)
    val titleColor = if (isExpressive) colorScheme.onSurface else WidgetTextPrimary
    val bodyColor = if (isExpressive) colorScheme.onSurfaceVariant else WidgetTextBody
    val subtitleColor = if (isExpressive) colorScheme.onSurfaceVariant else WidgetTextSubtitle
    val neutralRowBg = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        else -> WidgetRowFill
    }
    val primaryAccent = if (isExpressive) colorScheme.primary else Color(uiState.settings.routeColorPalette.primaryArgb)
    val okBg = when {
        isExpressive && !isDarkSurface -> Color(0xFFD1FAE5)
        isExpressive -> Color(0xFF0E3B2B)
        else -> Color(0x2434D399)
    }
    val okInk = when {
        isExpressive && !isDarkSurface -> Color(0xFF065F46)
        isExpressive -> Color(0xFF6EE7B7)
        else -> AccentEmerald
    }
    val alertPillBg = when {
        isExpressive && hasCritical -> colorScheme.errorContainer
        isExpressive -> colorScheme.primaryContainer
        else -> primaryAccent.copy(alpha = 0.16f)
    }
    val alertPillInk = when {
        isExpressive && hasCritical -> colorScheme.onErrorContainer
        isExpressive -> colorScheme.onPrimaryContainer
        else -> primaryAccent
    }
    val refreshBg = if (isExpressive) colorScheme.primaryContainer else OverlayPillFill
    val refreshInk = if (isExpressive) colorScheme.onPrimaryContainer else WidgetTextPrimary

    Column(
        modifier = Modifier
            .fillMaxWidth(0.98f)
            .shadow(elevation = if (isExpressive) 6.dp else 16.dp, shape = RoundedCornerShape(cardRadius))
            .background(rootBg, RoundedCornerShape(cardRadius))
            .then(
                if (isExpressive) {
                    Modifier.border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f), RoundedCornerShape(cardRadius))
                } else {
                    Modifier.border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(cardRadius))
                },
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header mirroring widget_favorite_alerts.xml
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        if (allClear) okBg else alertPillBg,
                        CircleShape,
                    )
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(
                                1.dp,
                                if (allClear) Color(0x5934D399) else primaryAccent.copy(alpha = 0.40f),
                                CircleShape,
                            )
                        },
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
                    color = if (allClear) okInk else alertPillInk,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Avvisi Preferite", "Favorite Alerts"),
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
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
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasAlerts) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .background(alertPillBg, RoundedCornerShape(999.dp))
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, primaryAccent.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = if (rows.size == 1) tr("1 attivo", "1 active") else "${rows.size} ${tr("attivi", "active")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = alertPillInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                    .background(refreshBg, CircleShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, OverlayPillBorder, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                    tint = refreshInk,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        when {
            favorites.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(neutralRowBg, RoundedCornerShape(rowRadius))
                        .then(
                            if (isExpressive) Modifier else Modifier.border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(rowRadius)),
                        )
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
                        color = bodyColor,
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
                                    .clip(RoundedCornerShape(rowRadius))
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
                            val style = row.category.visualStyle(isDarkSurface = if (isExpressive) isDarkSurface else true)
                            val expColors = if (isExpressive) {
                                row.category.expressiveBellColors(
                                    isDarkSurface = isDarkSurface,
                                    errorContainer = colorScheme.errorContainer,
                                    onErrorContainer = colorScheme.onErrorContainer,
                                    error = colorScheme.error,
                                    onError = colorScheme.onError,
                                )
                            } else {
                                null
                            }
                            val cardBg = when {
                                expColors != null && row.isActiveNow -> expColors.container
                                isExpressive -> neutralRowBg
                                row.isActiveNow -> style.accent.copy(alpha = 0.14f)
                                else -> WidgetRowFill
                            }
                            val linePillBg = if (isExpressive) colorScheme.primary else style.accent
                            val linePillInk = if (isExpressive) colorScheme.onPrimary else style.onAccentInk
                            val morePillBg = if (isExpressive) colorScheme.secondaryContainer else OverlayPillFill
                            val morePillInk = if (isExpressive) colorScheme.onSecondaryContainer else WidgetTextPrimary
                            val statusInk = expColors?.onContainer ?: style.softText
                            val rowTitleColor = if (isExpressive && expColors != null && row.isActiveNow) {
                                expColors.onContainer
                            } else {
                                titleColor
                            }
                            val rowBodyColor = if (isExpressive && expColors != null && row.isActiveNow) {
                                expColors.onContainer.copy(alpha = 0.85f)
                            } else {
                                bodyColor
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(cardBg, RoundedCornerShape(rowRadius))
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier.border(
                                                1.dp,
                                                if (row.isActiveNow) style.accent.copy(alpha = 0.42f) else Color(0x24FFFFFF),
                                                RoundedCornerShape(rowRadius),
                                            )
                                        },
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
                                                .background(linePillBg, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 7.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = code,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = linePillInk,
                                            )
                                        }
                                    }
                                    if (row.matchedLines.size > 3) {
                                        Box(
                                            modifier = Modifier
                                                .background(morePillBg, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = "+${row.matchedLines.size - 3}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = morePillInk,
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(
                                        text = row.statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = rowTitleColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.body.isNotBlank()) {
                                    Text(
                                        text = row.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = rowBodyColor,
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
                            isExpressive = isExpressive,
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (!allClear) alertPillBg else if (isExpressive) okBg else Color(0x1434D399),
                            RoundedCornerShape(rowRadius),
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (allClear) Color(0x3D34D399) else primaryAccent.copy(alpha = 0.40f),
                                    RoundedCornerShape(rowRadius),
                                )
                            },
                        )
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (allClear) {
                            tr("✓ Servizio regolare", "✓ Regular service")
                        } else {
                            tr("Feed GTT non raggiungibile", "GTT feed unreachable")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (allClear) okInk else alertPillInk,
                    )
                    Text(
                        text = if (allClear) {
                            tr(
                                "Nessun avviso o deviazione attiva sulle linee $favPreview.",
                                "No active alerts or diversions on lines $favPreview.",
                            )
                        } else {
                            tr(
                                "Tocca aggiorna appena torna la connessione.",
                                "Tap refresh as soon as your connection is back.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isExpressive) colorScheme.onSurface else WidgetTextBody,
                    )
                }
            }
        }
    }
}
