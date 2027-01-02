package com.tobus.ui.widgetconfig

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.core.turinClockFormat
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Date

/** Live preview stage showing the rendered widget map card in [WidgetMapConfigStep]. */
@NonRestartableComposable
@Composable
internal fun WidgetMapConfigPreviewStage(
    cleanLine: String,
    isSquareWidget: Boolean,
    readPreviewBitmap: () -> Bitmap?,
    readIsRenderingPreview: () -> Boolean,
    lineVehicles: List<BusVehicle>,
    patterns: List<RoutePattern>,
    settings: UserWidgetSettings,
    directionFilter: WidgetDirectionFilter,
    previewTimestampMillis: Long?,
    dir0Name: String?,
    dir1Name: String?,
    themeMode: WidgetThemeMode,
    systemDark: Boolean,
    palette: RouteColorPalette,
    useSecondaryBadge: Boolean,
) {
    // Live Widget Preview (starts coherent with device theme, updates live when theme/direction/framing changes)
    val nowMillis = remember { System.currentTimeMillis() }
    val previewDisplayedCount = remember(lineVehicles, patterns, settings.hideInactiveInWidget, directionFilter, nowMillis) {
        WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = lineVehicles,
            routePatterns = patterns,
            hideInactive = settings.hideInactiveInWidget,
            directionFilter = directionFilter,
            nowMillis = nowMillis,
        ).let { WidgetMapCameraAndScale.countActiveVehicles(it, patterns, nowMillis) }
    }
    val timeFormatter = remember { turinClockFormat() }
    val previewTimeLabel = previewTimestampMillis?.let { timeFormatter.format(Date(it)) } ?: "--:--"
    val previewTerminusShort = when (directionFilter) {
        WidgetDirectionFilter.DIR_0 -> dir0Name?.let(::shortTurinPlaceName)
        WidgetDirectionFilter.DIR_1 -> dir1Name?.let(::shortTurinPlaceName)
        WidgetDirectionFilter.BOTH -> null
    }
    val effectivePreviewMapIsDark = themeMode.resolveIsDark(systemDark)
    val previewVisualStyle = settings.appVisualStyle
    val stageExpressive = ToBusThemeTokens.isExpressive
    val stageBrush = rememberWidgetPreviewWallpaperBrush()
    val stageShape = remember(stageExpressive) { RoundedCornerShape(if (stageExpressive) 20.dp else 18.dp) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(stageBrush, stageShape)
            .then(
                if (stageExpressive) Modifier else Modifier.border(1.dp, GlassBandBorder, stageShape),
            )
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag("widget_config_preview_stage"),
        contentAlignment = Alignment.Center,
    ) {
        ToBusTheme(
            palette = palette,
            visualStyle = previewVisualStyle,
            darkThemeOverride = effectivePreviewMapIsDark,
        ) {
            MapLiveWidgetPreviewCard(
                lineCode = cleanLine,
                isSquare = isSquareWidget,
                aspectRatio = if (isSquareWidget) 1f else 1.88f,
                bitmap = readPreviewBitmap(),
                isRefreshing = readIsRenderingPreview(),
                displayedCount = previewDisplayedCount,
                timeLabel = previewTimeLabel,
                routeColorPalette = palette,
                effectiveMapIsDark = effectivePreviewMapIsDark,
                useSecondaryBadge = useSecondaryBadge,
                terminusShort = previewTerminusShort,
                onRefreshPreview = null,
                modifier = Modifier
                    .then(
                        if (isSquareWidget) {
                            Modifier.width(152.dp)
                        } else {
                            Modifier
                                .widthIn(max = 284.dp)
                                .fillMaxWidth(0.94f)
                        },
                    )
                    .testTag("widget_config_preview_card"),
            )
        }
    }
}
