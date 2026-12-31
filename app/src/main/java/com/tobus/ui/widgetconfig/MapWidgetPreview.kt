// Live map widget preview card mirroring the home-screen map RemoteViews overlay.
package com.tobus.ui.widgetconfig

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.ToBusThemeTokens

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
