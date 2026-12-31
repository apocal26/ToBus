package com.tobus.ui.widgetconfig

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.notifications.StopNoticeStore
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.ui.theme.visualStyle
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.WidgetMiniatures
import com.tobus.widget.stopWidgetEmptyMessage
import com.tobus.widget.stopWidgetSubtitle
import java.text.SimpleDateFormat
import java.util.Date

// Liquid Glass widget preview tokens aligned with values/colors_widget_glass.xml and values-night/colors_widget_glass.xml.
private val WidgetGlassLightSurface = Color(0xEDF3F7FC)
private val WidgetGlassLightBorder = Color(0xC7C3CEDC)
private val WidgetGlassLightCard = Color(0xD6FFFFFF)
private val WidgetGlassLightCardStroke = Color(0xB8CBD5E1)
private val WidgetGlassLightPill = Color(0xEEF8FAFC)
private val WidgetGlassLightRefreshBg = Color(0xF2FFFFFF)
private val WidgetGlassLightRefreshTint = Color(0xFF0F172A)
private val WidgetGlassLightOnSurface = Color(0xFF0F172A)
private val WidgetGlassLightOnSurfaceSecondary = Color(0xFF334155)
private val WidgetGlassLightOnSurfaceVariant = Color(0xFF475569)
private val WidgetGlassLightBadgeNeutralBg = Color(0xFF334155)
private val WidgetGlassLightBadgeNeutralInk = Color.White
private val WidgetGlassLightLiveInk = Color(0xFF065F46)
private val WidgetGlassLightOkBg = Color(0x2E10B981)
private val WidgetGlassLightOkStroke = Color(0x80059669)
private val WidgetGlassLightNoticeInk = Color(0xFF92400E)
private val WidgetGlassDarkSurface = Color(0xE60D1119)
private val WidgetGlassDarkBorder = Color(0x30FFFFFF)
private val WidgetGlassDarkCard = Color(0x1AFFFFFF)
private val WidgetGlassDarkCardStroke = Color(0x2BFFFFFF)
private val WidgetGlassDarkPill = Color(0xE6131824)
private val WidgetGlassDarkOnSurface = Color(0xFFF8FAFC)
private val WidgetGlassDarkOnSurfaceSecondary = Color(0xDDE2E8F0)
private val WidgetGlassDarkOnSurfaceVariant = Color(0xA8CBD5E1)
private val WidgetGlassDarkBadgeNeutralBg = Color(0x33FFFFFF)
private val WidgetGlassDarkLiveInk = Color(0xFF6EE7B7)
private val WidgetGlassDarkOkBg = Color(0x2610B981)
private val WidgetGlassDarkOkStroke = Color(0x5C34D399)
private val WidgetGlassDarkNoticeInk = Color(0xFFFCD34D)
private val WidgetGlassLightShimmer = Brush.linearGradient(
    colors = listOf(Color(0x180F172A), Color(0x300F172A), Color(0x180F172A)),
)
private val WidgetGlassDarkShimmer = Brush.linearGradient(
    colors = listOf(Color(0x14FFFFFF), Color(0x28FFFFFF), Color(0x14FFFFFF)),
)

private const val PREVIEW_MAX_MINUTES_SHOWN = 99L

private fun glassHighlightBg(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0x26FFB300) else Color(0x33F59E0B)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0x2610B981) else Color(0x2910B981)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0x26FB7185) else Color(0x29F43F5E)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0x265294FF) else Color(0x293B82F6)
}

private fun glassHighlightStroke(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0x66FFB300) else Color(0x99D97706)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0x6610B981) else Color(0x85059669)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0x66FB7185) else Color(0x85E11D48)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0x665294FF) else Color(0x852563EB)
}

private fun glassAlertColors(category: ServiceAlertCategory, isDark: Boolean): Triple<Color, Color, Color> = when (category) {
    ServiceAlertCategory.CRITICAL -> if (isDark) {
        Triple(Color(0x2CEF4444), Color(0x66F87171), Color(0xFFFCA5A5))
    } else {
        Triple(Color(0x33EF4444), Color(0x80DC2626), Color(0xFF991B1B))
    }
    ServiceAlertCategory.DISRUPTION -> if (isDark) {
        Triple(Color(0x28F97316), Color(0x61FB923C), Color(0xFFFDBA74))
    } else {
        Triple(Color(0x33F97316), Color(0x80EA580C), Color(0xFF9A3412))
    }
    ServiceAlertCategory.NOTICE -> if (isDark) {
        Triple(Color(0x26F59E0B), Color(0x5CFBBF24), Color(0xFFFDE68A))
    } else {
        Triple(Color(0x33F59E0B), Color(0x80D97706), Color(0xFF78350F))
    }
    ServiceAlertCategory.POSITIVE -> if (isDark) {
        Triple(Color(0x2610B981), Color(0x5C34D399), Color(0xFF6EE7B7))
    } else {
        Triple(Color(0x2E10B981), Color(0x80059669), Color(0xFF065F46))
    }
    ServiceAlertCategory.INFO -> if (isDark) {
        Triple(Color(0x2638BDF8), Color(0x5C38BDF8), Color(0xFF7DD3FC))
    } else {
        Triple(Color(0x2E0EA5E9), Color(0x800284C7), Color(0xFF075985))
    }
}

private fun glassAccentInk(palette: RouteColorPalette, isDark: Boolean): Color = when (palette) {
    RouteColorPalette.TURIN_GOLD -> if (isDark) Color(0xFFFCD34D) else Color(0xFF92400E)
    RouteColorPalette.EMERALD_VIOLET -> if (isDark) Color(0xFF34D399) else Color(0xFF065F46)
    RouteColorPalette.CORAL_TEAL -> if (isDark) Color(0xFFFDA4AF) else Color(0xFF9F1239)
    RouteColorPalette.COBALT_MAGENTA -> if (isDark) Color(0xFF93C5FD) else Color(0xFF1E40AF)
}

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
            WidgetGlassDarkShimmer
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
private fun WidgetPreviewScrollCue(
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

@Composable
internal fun FavoriteAlertsWidgetPreviewCard(
    uiState: ToBusUiState,
    timeLabel: String,
    onRefreshPreview: () -> Unit,
) {
    val context = LocalContext.current
    val favorites = uiState.favoriteLines
    val refreshInt = remember { MutableInteractionSource() }
    val isItalian = com.tobus.core.AppLocale.isItalian()
    val rows = remember(uiState.allAlerts, favorites, uiState.nowMillis / 60_000L, isItalian) {
        FavoriteAlertsWidgetProvider.buildAlertRows(
            alerts = uiState.allAlerts,
            favoriteLines = favorites,
            nowEpochSeconds = uiState.nowMillis / 1000L,
        )
    }
    val favPreview = remember(favorites) {
        favorites.take(4).joinToString(", ") { lineDisplayName(it) } + if (favorites.size > 4) "…" else ""
    }
    val subtitleLines = remember(favorites, timeLabel) {
        FavoriteAlertsWidgetProvider.formatMonitoredLinesSubtitle(
            favorites = favorites,
            timeStr = timeLabel,
            isNarrow = false,
        )
    }
    val hasAlerts = rows.isNotEmpty()
    val allClear = favorites.isNotEmpty() && !hasAlerts && uiState.alertsKnown
    val topCategory = rows.maxByOrNull { it.category.priority }?.category
    val hasCritical = rows.any { it.category == ServiceAlertCategory.CRITICAL }
    val hasBarrier = topCategory == ServiceAlertCategory.DISRUPTION &&
        rows.any { it.category == topCategory && it.isActiveNow }

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val systemDark = isSystemInDarkTheme()
    val isWidgetDark = if (isExpressive) isDarkSurface else systemDark
    val colorScheme = MaterialTheme.colorScheme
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
    val bodyColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceSecondary
        else -> WidgetGlassLightOnSurfaceSecondary
    }
    val subtitleColor = when {
        isExpressive -> colorScheme.onSurfaceVariant
        isWidgetDark -> WidgetGlassDarkOnSurfaceVariant
        else -> WidgetGlassLightOnSurfaceVariant
    }
    val neutralRowBg = when {
        isExpressive && !isDarkSurface -> colorScheme.surfaceContainerLowest
        isExpressive -> colorScheme.surfaceContainerHigh
        isWidgetDark -> WidgetGlassDarkCard
        else -> WidgetGlassLightCard
    }
    val rowBorder = if (isWidgetDark) WidgetGlassDarkCardStroke else WidgetGlassLightCardStroke
    val primaryAccent = if (isExpressive) colorScheme.primary else Color(uiState.settings.routeColorPalette.primaryArgb)
    val okBg = when {
        isExpressive && !isDarkSurface -> Color(0xFFD1FAE5)
        isExpressive -> Color(0xFF0E3B2B)
        isWidgetDark -> WidgetGlassDarkOkBg
        else -> WidgetGlassLightOkBg
    }
    val okStroke = if (isWidgetDark) WidgetGlassDarkOkStroke else WidgetGlassLightOkStroke
    val okInk = when {
        isExpressive && !isDarkSurface -> Color(0xFF065F46)
        isExpressive -> Color(0xFF6EE7B7)
        isWidgetDark -> WidgetGlassDarkLiveInk
        else -> WidgetGlassLightLiveInk
    }
    val countPillBg = when {
        isExpressive && hasCritical -> colorScheme.errorContainer
        isExpressive -> colorScheme.secondaryContainer
        isWidgetDark -> WidgetGlassDarkPill
        else -> WidgetGlassLightPill
    }
    val countPillInk = when {
        isExpressive && hasCritical -> colorScheme.onErrorContainer
        isExpressive -> colorScheme.onSecondaryContainer
        isWidgetDark -> WidgetGlassDarkOnSurface
        else -> WidgetGlassLightOnSurface
    }
    val alertIconBg = when {
        isExpressive && hasCritical -> colorScheme.errorContainer
        isExpressive -> colorScheme.primaryContainer
        else -> glassHighlightBg(uiState.settings.routeColorPalette, isWidgetDark)
    }
    val alertIconInk = when {
        isExpressive && hasCritical -> colorScheme.onErrorContainer
        isExpressive -> colorScheme.onPrimaryContainer
        else -> glassAccentInk(uiState.settings.routeColorPalette, isWidgetDark)
    }
    val alertIconBorder = glassHighlightStroke(uiState.settings.routeColorPalette, isWidgetDark)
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
    val barrierBitmap = remember(context, uiState.settings, isWidgetDark, hasBarrier) {
        if (!hasBarrier) null
        else runCatching { WidgetMiniatures.detourBarrier(context, uiState.settings, isWidgetDark).asImageBitmap() }.getOrNull()
    }
    val shelterBitmap = remember(context, uiState.settings, isWidgetDark, allClear) {
        if (!allClear) null
        else runCatching { WidgetMiniatures.shelter(context, uiState.settings, isWidgetDark).asImageBitmap() }.getOrNull()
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
        // Header mirroring widget_favorite_alerts.xml
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasBarrier && barrierBitmap != null) {
                Image(
                    bitmap = barrierBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 35.dp, height = 30.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(
                            if (allClear) okBg else alertIconBg,
                            CircleShape,
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (allClear) okStroke else alertIconBorder,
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
                            topCategory == ServiceAlertCategory.POSITIVE -> "✓"
                            topCategory == ServiceAlertCategory.INFO -> "i"
                            else -> "!"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (allClear) okInk else alertIconInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Avvisi Preferite", "Favorite Alerts"),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (favorites.isEmpty()) {
                        tr("Nessuna linea preferita", "No favorite lines")
                    } else {
                        subtitleLines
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
                        .background(countPillBg, RoundedCornerShape(999.dp))
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, rowBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (rows.size == 1) tr("1 avviso", "1 alert") else "${rows.size} ${tr("avvisi", "alerts")}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = countPillInk,
                    )
                }
            }
            Spacer(modifier = Modifier.width(3.dp))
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

        when {
            favorites.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(neutralRowBg, RoundedCornerShape(rowRadius))
                        .then(
                            if (isExpressive) Modifier else Modifier.border(1.dp, rowBorder, RoundedCornerShape(rowRadius)),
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
                        textAlign = TextAlign.Center,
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
                            val (glassBg, glassStroke, glassInk) = glassAlertColors(row.category, isWidgetDark)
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
                                row.isActiveNow -> glassBg
                                else -> neutralRowBg
                            }
                            val cardStroke = if (row.isActiveNow) glassStroke else rowBorder
                            val linePillBg = when {
                                isExpressive -> colorScheme.primary
                                else -> Color(uiState.settings.routeColorPalette.primaryArgb)
                            }
                            val linePillInk = when {
                                isExpressive -> colorScheme.onPrimary
                                else -> Color(uiState.settings.routeColorPalette.onPrimaryArgb)
                            }
                            val morePillBg = when {
                                isExpressive -> colorScheme.secondaryContainer
                                isWidgetDark -> WidgetGlassDarkPill
                                else -> WidgetGlassLightPill
                            }
                            val morePillInk = when {
                                isExpressive -> colorScheme.onSecondaryContainer
                                isWidgetDark -> WidgetGlassDarkOnSurface
                                else -> WidgetGlassLightOnSurface
                            }
                            val statusInk = expColors?.onContainer ?: glassInk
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
                                            Modifier.border(1.dp, cardStroke, RoundedCornerShape(rowRadius))
                                        },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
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
                                                .padding(horizontal = 9.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = lineDisplayName(code),
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = linePillInk,
                                            )
                                        }
                                    }
                                    if (row.matchedLines.size > 3) {
                                        Box(
                                            modifier = Modifier
                                                .background(morePillBg, RoundedCornerShape(999.dp))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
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
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = statusInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = rowTitleColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.body.isNotBlank()) {
                                    Text(
                                        text = row.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = rowBodyColor,
                                        maxLines = 3,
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
                            isDarkSurface = isWidgetDark,
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (allClear) okBg else neutralRowBg,
                            RoundedCornerShape(rowRadius),
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(
                                    1.dp,
                                    if (allClear) okStroke else rowBorder,
                                    RoundedCornerShape(rowRadius),
                                )
                            },
                        )
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (allClear && shelterBitmap != null) {
                        Image(
                            bitmap = shelterBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(width = 96.dp, height = 66.dp),
                        )
                    }
                    Text(
                        text = if (allClear) {
                            tr("Servizio regolare", "Regular service")
                        } else {
                            tr("Feed GTT non raggiungibile", "GTT feed unreachable")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (allClear) okInk else alertIconInk,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = if (allClear) {
                            if (favorites.size == 1) {
                                tr(
                                    "Nessun avviso o deviazione attiva sulla linea $favPreview.",
                                    "No active alerts or detours on line $favPreview.",
                                )
                            } else {
                                tr(
                                    "Nessun avviso o deviazione attiva sulle linee $favPreview.",
                                    "No active alerts or detours on lines $favPreview.",
                                )
                            }
                        } else {
                            tr(
                                "Tocca aggiorna appena torna la connessione.",
                                "Tap refresh as soon as your connection is back.",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (allClear) bodyColor else subtitleColor,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
