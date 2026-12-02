package com.example.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import com.example.ui.icons.ToBusIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DataSourceMode
import com.example.data.model.FavoriteStop
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LivePollInterval
import com.example.data.model.MapStyle
import com.example.data.model.RefreshInterval
import com.example.data.model.RouteColorPalette
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.isTurinTramLine
import com.example.data.model.StopArrival
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetFramingRadius
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.map.WidgetMapCameraAndScale
import com.example.ui.components.BugReportDialog
import com.example.ui.components.HiddenDebugMenuDialog
import com.example.ui.glass.GlassBand
import com.example.ui.glass.GlassShimmerBox
import com.example.ui.glass.HeroEntranceText
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.SlidingGlassSegmentedControl
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.rememberGlassShimmerBrush
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.theme.visualStyle
import com.example.ui.theme.GlassBandBorder
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.OverlayPillBorder
import com.example.ui.theme.OverlayPillFill
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextHero
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.viewmodel.ToBusUiState
import com.example.ui.viewmodel.WidgetPreviewSize
import com.example.widget.BusMapWidgetProvider
import com.example.widget.FavoriteAlertsWidgetProvider
import com.example.widget.StopArrivalsWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WidgetStudioScreen(
    uiState: ToBusUiState,
    bottomNavClearance: Dp,
    leftRailClearance: Dp = 0.dp,
    onOpenLinePicker: () -> Unit,
    onSelectMapStyle: (MapStyle) -> Unit,
    onSelectCameraMode: (WidgetCameraMode) -> Unit,
    onSelectWidgetFramingRadius: (WidgetFramingRadius) -> Unit = {},
    onSelectWidgetDirectionFilter: (WidgetDirectionFilter) -> Unit = {},
    onSelectWidgetAnchorStopId: (String?) -> Unit = {},
    onCaptureCurrentMapArea: () -> Unit,
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleRouteLine: (Boolean) -> Unit,
    onToggleStopsOnMap: (Boolean) -> Unit = {},
    onToggleDepotsOnMap: (Boolean) -> Unit = {},
    onToggleColorByDirection: (Boolean) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit = {},
    onToggleRouteInWidget: (Boolean) -> Unit = {},
    onToggleFavoriteStopsInWidget: (Boolean) -> Unit = {},
    onToggleHideInactiveInWidget: (Boolean) -> Unit,
    onToggleHideInactiveOnMap: (Boolean) -> Unit = {},
    onToggleShowServiceAlerts: (Boolean) -> Unit = {},
    onToggleNotifyFavoriteLineAlerts: (Boolean) -> Unit = {},
    onToggleNotifyAlertCategory: (ServiceAlertCategory) -> Unit = {},
    onToggleAllNotifyAlertCategories: (Boolean) -> Unit = {},
    onToggleKeepScreenOn: (Boolean) -> Unit = {},
    onSelectDataSourceMode: (DataSourceMode) -> Unit = {},
    onSelectLivePollInterval: (LivePollInterval) -> Unit = {},
    onSelectRefreshInterval: (RefreshInterval) -> Unit,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onSyncWidgetNow: () -> Unit,
    onEnsurePreviewRendered: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onRemoveFavoriteStop: (String) -> Unit,
    onCheckUpdates: () -> Unit = {},
    onSaveGithubRepo: (String) -> Unit = {},
    onClearAppCaches: () -> Unit = {},
    onDebugStateChanged: (Boolean) -> Unit = {},
    onRequestPinMapWidget: (WidgetPreviewSize) -> Unit = {},
    onOpenArrivalAlerts: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showHiddenDebugDialog by remember { mutableStateOf(false) }
    var showBugReportDialog by remember { mutableStateOf(false) }

    if (showHiddenDebugDialog) {
        HiddenDebugMenuDialog(
            uiState = uiState,
            onDebugStateChanged = onDebugStateChanged,
            onSaveGithubRepo = onSaveGithubRepo,
            onDismiss = { showHiddenDebugDialog = false },
        )
    }

    if (showBugReportDialog) {
        BugReportDialog(
            uiState = uiState,
            onDismiss = { showBugReportDialog = false },
        )
    }

    LaunchedEffect(Unit) {
        if (uiState.widgetPreviewBitmap == null) {
            onEnsurePreviewRendered()
        }
    }

    val notifyPinUnsupported = {
        Toast.makeText(
            context,
            tr(
                "Aggiungi il widget ToBus tenendo premuto sulla schermata Home.",
                "Add the ToBus widget by long-pressing your Home screen.",
            ),
            Toast.LENGTH_LONG,
        ).show()
    }

    val pinSelectedWidget = {
        when (uiState.previewSize) {
            WidgetPreviewSize.STOPS_LIVE -> {
                if (!StopArrivalsWidgetProvider.requestPinWidget(context)) {
                    notifyPinUnsupported()
                }
            }
            WidgetPreviewSize.ALERTS_LIVE -> {
                if (!FavoriteAlertsWidgetProvider.requestPinWidget(context)) {
                    notifyPinUnsupported()
                }
            }
            WidgetPreviewSize.MAP_LIVE -> {
                if (BusMapWidgetProvider.isPinWidgetSupported(context)) {
                    onRequestPinMapWidget(uiState.previewSize)
                } else {
                    notifyPinUnsupported()
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = leftRailClearance),
    ) {
        val isWideScreen = maxWidth >= 640.dp

        if (isWideScreen) {
            // Tablet / Landscape 2-pane Glass Studio
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.02f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StudioTopBar(lineCode = uiState.settings.selectedLine)
                    LiveWidgetShowcaseBand(
                        uiState = uiState,
                        onSelectPreviewSize = onSelectPreviewSize,
                        onRefreshPreview = onSyncWidgetNow,
                    )
                    PinWidgetActionButton(
                        previewSize = uiState.previewSize,
                        onPin = pinSelectedWidget,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Column(
                    modifier = Modifier
                        .weight(0.98f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    WidgetControlsColumn(
                        uiState = uiState,
                        onOpenLinePicker = onOpenLinePicker,
                        onSelectMapStyle = onSelectMapStyle,
                        onSelectCameraMode = onSelectCameraMode,
                        onSelectWidgetFramingRadius = onSelectWidgetFramingRadius,
                        onSelectWidgetDirectionFilter = onSelectWidgetDirectionFilter,
                        onSelectWidgetAnchorStopId = onSelectWidgetAnchorStopId,
                        onCaptureCurrentMapArea = onCaptureCurrentMapArea,
                        onToggleVehicleLabels = onToggleVehicleLabels,
                        onToggleRouteLine = onToggleRouteLine,
                        onToggleStopsOnMap = onToggleStopsOnMap,
                        onToggleDepotsOnMap = onToggleDepotsOnMap,
                        onToggleColorByDirection = onToggleColorByDirection,
                        onSelectRouteColorPalette = onSelectRouteColorPalette,
                        onToggleRouteInWidget = onToggleRouteInWidget,
                        onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                        onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                        onToggleHideInactiveOnMap = onToggleHideInactiveOnMap,
                        onToggleShowServiceAlerts = onToggleShowServiceAlerts,
                        onToggleNotifyFavoriteLineAlerts = onToggleNotifyFavoriteLineAlerts,
                        onToggleNotifyAlertCategory = onToggleNotifyAlertCategory,
                        onToggleAllNotifyAlertCategories = onToggleAllNotifyAlertCategories,
                        onToggleKeepScreenOn = onToggleKeepScreenOn,
                        onSelectDataSourceMode = onSelectDataSourceMode,
                        onSelectLivePollInterval = onSelectLivePollInterval,
                        onSelectRefreshInterval = onSelectRefreshInterval,
                        onOpenFavoriteStop = onOpenFavoriteStop,
                        onRemoveFavoriteStop = onRemoveFavoriteStop,
                        onCheckUpdates = onCheckUpdates,
                        onClearAppCaches = onClearAppCaches,
                        onOpenHiddenDebugMenu = { showHiddenDebugDialog = true },
                        onOpenArrivalAlerts = onOpenArrivalAlerts,
                        onReportBug = { showBugReportDialog = true },
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        } else {
            // Smartphone Compact Glass Studio
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StudioTopBar(lineCode = uiState.settings.selectedLine)
                    LiveWidgetShowcaseBand(
                        uiState = uiState,
                        onSelectPreviewSize = onSelectPreviewSize,
                        onRefreshPreview = onSyncWidgetNow,
                    )
                    PinWidgetActionButton(
                        previewSize = uiState.previewSize,
                        onPin = pinSelectedWidget,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    WidgetControlsColumn(
                        uiState = uiState,
                        onOpenLinePicker = onOpenLinePicker,
                        onSelectMapStyle = onSelectMapStyle,
                        onSelectCameraMode = onSelectCameraMode,
                        onSelectWidgetFramingRadius = onSelectWidgetFramingRadius,
                        onSelectWidgetDirectionFilter = onSelectWidgetDirectionFilter,
                        onSelectWidgetAnchorStopId = onSelectWidgetAnchorStopId,
                        onCaptureCurrentMapArea = onCaptureCurrentMapArea,
                        onToggleVehicleLabels = onToggleVehicleLabels,
                        onToggleRouteLine = onToggleRouteLine,
                        onToggleStopsOnMap = onToggleStopsOnMap,
                        onToggleDepotsOnMap = onToggleDepotsOnMap,
                        onToggleColorByDirection = onToggleColorByDirection,
                        onSelectRouteColorPalette = onSelectRouteColorPalette,
                        onToggleRouteInWidget = onToggleRouteInWidget,
                        onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                        onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                        onToggleHideInactiveOnMap = onToggleHideInactiveOnMap,
                        onToggleShowServiceAlerts = onToggleShowServiceAlerts,
                        onToggleNotifyFavoriteLineAlerts = onToggleNotifyFavoriteLineAlerts,
                        onToggleNotifyAlertCategory = onToggleNotifyAlertCategory,
                        onToggleAllNotifyAlertCategories = onToggleAllNotifyAlertCategories,
                        onToggleKeepScreenOn = onToggleKeepScreenOn,
                        onSelectDataSourceMode = onSelectDataSourceMode,
                        onSelectLivePollInterval = onSelectLivePollInterval,
                        onSelectRefreshInterval = onSelectRefreshInterval,
                        onOpenFavoriteStop = onOpenFavoriteStop,
                        onRemoveFavoriteStop = onRemoveFavoriteStop,
                        onCheckUpdates = onCheckUpdates,
                        onClearAppCaches = onClearAppCaches,
                        onOpenHiddenDebugMenu = { showHiddenDebugDialog = true },
                        onOpenArrivalAlerts = onOpenArrivalAlerts,
                        onReportBug = { showBugReportDialog = true },
                    )
                    Spacer(modifier = Modifier.height(bottomNavClearance + 16.dp))
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    lineCode: String,
) {
    HeroEntranceText(
        text = tr("Impostazioni", "Settings"),
        key = "studio_$lineCode",
        style = MaterialTheme.typography.headlineLarge,
        color = TextHero,
    )
}

@Composable
private fun LiveWidgetShowcaseBand(
    uiState: ToBusUiState,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onRefreshPreview: () -> Unit,
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.ITALY) }
    val timeLabel = uiState.lastUpdatedMillis?.let { timeFormatter.format(Date(it)) } ?: "--:--"
    val aspectRatio = uiState.previewSize.widthDp.toFloat() / uiState.previewSize.heightDp.toFloat()
    val isSquare = uiState.previewSize.isSquare

    val wallpaperBrush = remember {
        Brush.linearGradient(
            colors = listOf(Color(0xFF0E1626), Color(0xFF080A10), Color(0xFF142133)),
        )
    }

    GlassBand(
        modifier = Modifier.testTag("widget_live_preview_card"),
        contentPadding = 14.dp,
    ) {
        // Simulated dark home screen backdrop with smooth crossfade between widget types
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(wallpaperBrush, RoundedCornerShape(20.dp))
                .border(1.dp, GlassBandBorder, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = uiState.previewSize,
                transitionSpec = {
                    (fadeIn(tween(175, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.97f, animationSpec = tween(190, easing = FastOutSlowInEasing)))
                        .togetherWith(fadeOut(tween(110, easing = FastOutSlowInEasing)))
                        .using(SizeTransform(clip = false))
                },
                contentAlignment = Alignment.Center,
                label = "widget_preview_stage",
            ) { targetPreview ->
                when (targetPreview) {
                    WidgetPreviewSize.STOPS_LIVE -> {
                        StopsLiveWidgetPreviewCard(
                            uiState = uiState,
                            timeLabel = timeLabel,
                            onRefreshPreview = onRefreshPreview,
                        )
                    }

                    WidgetPreviewSize.ALERTS_LIVE -> {
                        FavoriteAlertsWidgetPreviewCard(
                            uiState = uiState,
                            timeLabel = timeLabel,
                            onRefreshPreview = onRefreshPreview,
                        )
                    }

                    WidgetPreviewSize.MAP_LIVE -> {
                        val displayedCount = remember(
                            uiState.lineVehicles,
                            uiState.routePatterns,
                            uiState.settings.hideInactiveInWidget,
                            uiState.settings.widgetDirectionFilter,
                            uiState.nowMillis,
                        ) {
                            WidgetMapCameraAndScale.filterVehiclesForWidget(
                                vehicles = uiState.lineVehicles,
                                routePatterns = uiState.routePatterns,
                                hideInactive = uiState.settings.hideInactiveInWidget,
                                directionFilter = uiState.settings.widgetDirectionFilter,
                                nowMillis = uiState.nowMillis,
                            ).size
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.96f)
                                .aspectRatio(aspectRatio)
                                .shadow(elevation = 16.dp, shape = RoundedCornerShape(26.dp))
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color(0xFF12151C))
                                .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(26.dp)),
                        ) {
                            val bmp = uiState.widgetPreviewBitmap
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.widget_description),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                if (uiState.isRefreshing) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(rememberGlassShimmerBrush()),
                                    )
                                }
                            } else {
                                val shimmerBrush = rememberGlassShimmerBrush()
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

                            // Top-left Smoked Glass pill (matches actual RemoteViews)
                            val useSecondaryPreviewBadge = uiState.settings.colorByDirection &&
                                uiState.settings.widgetDirectionFilter == WidgetDirectionFilter.DIR_1
                            val previewTerminusShort = uiState.settings.widgetDirectionFilter.directionId
                                ?.let { dirId -> uiState.terminusForDirection(dirId)?.let(::shortTurinPlaceName) }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(if (isSquare) 8.dp else 10.dp)
                                    .padding(end = if (isSquare) 42.dp else 52.dp)
                                    .background(OverlayPillFill, RoundedCornerShape(999.dp))
                                    .border(1.dp, OverlayPillBorder, RoundedCornerShape(999.dp))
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
                                        .background(
                                            if (useSecondaryPreviewBadge) ToBusThemeTokens.secondaryAccent else ToBusThemeTokens.primaryAccent,
                                            RoundedCornerShape(999.dp),
                                        )
                                        .padding(horizontal = if (isSquare) 6.dp else 8.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = uiState.settings.selectedLine.ifBlank { "—" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (useSecondaryPreviewBadge) ToBusThemeTokens.onSecondaryAccent else ToBusThemeTokens.onPrimaryAccent,
                                    )
                                }
                                Spacer(modifier = Modifier.width(if (isSquare) 6.dp else 8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(if (isSquare) 6.dp else 7.dp)
                                        .background(AccentEmerald, CircleShape),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                val isPreviewNonLive = GtfsRtProtobufParser.isNonLiveTrackedLine(uiState.settings.selectedLine)
                                val isPreviewTram = isTurinTramLine(uiState.settings.selectedLine)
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
                                Text(
                                    text = if (!isSquare && previewTerminusShort != null && uiState.settings.hasSelectedLine) {
                                        "$basePreviewStatus · → $previewTerminusShort"
                                    } else {
                                        basePreviewStatus
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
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
                                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
                                    .background(OverlayPillFill, CircleShape)
                                    .border(1.dp, OverlayPillBorder, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.widget_tap_to_refresh),
                                    tint = TextPrimary,
                                    modifier = Modifier.size(if (isSquare) 15.dp else 17.dp),
                                )
                            }

                            // Bottom-left timestamp pill
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(if (isSquare) 8.dp else 10.dp)
                                    .background(OverlayPillFill, RoundedCornerShape(999.dp))
                                    .border(1.dp, OverlayPillBorder, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = timeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSubtitle,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Clean 3-tab Sliding Glass Segmented Control: Mappa · Fermate · Avvisi
        val presets = WidgetPreviewSize.entries
        SlidingGlassSegmentedControl(
            items = presets,
            selectedIndex = presets.indexOf(uiState.previewSize),
            labelProvider = { it.labelIt },
            onSelect = { _, item -> onSelectPreviewSize(item) },
            tagPrefix = "preview_size",
        )
    }
}

@Composable
private fun StopsLiveWidgetPreviewCard(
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
                tint = ToBusThemeTokens.primaryAccent,
                modifier = Modifier.size(17.dp),
            )
            Spacer(modifier = Modifier.width(7.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeFav?.let { shortTurinPlaceName(it.name) } ?: tr("Fermate Live", "Live Stops"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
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
                    color = TextSubtitle,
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
                        color = TextPrimary,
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
                    tint = TextPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        if (activeFav == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Text(
                    text = tr(
                        "Tocca una fermata nella Mappa e premi ★ per vedere qui tutte le linee in arrivo in tempo reale.",
                        "Tap a stop on the Map and press ★ to see all incoming lines here in real time.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        } else if (uiState.isLoadingStopWidgetPreview && groupedLines.isEmpty()) {
            val shimmerBrush = rememberGlassShimmerBrush()
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(2) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GlassRowFill, RoundedCornerShape(14.dp))
                            .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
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
                    .background(GlassRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                val placeName = shortTurinPlaceName(activeFav.name)
                Text(
                    text = tr(
                        "Nessun passaggio imminente rilevato per $placeName.",
                        "No upcoming arrivals found for $placeName.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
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
                            .firstOrNull { !com.example.data.model.isGenericDirectionLabel(it.headsign) }
                            ?.headsign
                            ?.let(::shortTurinPlaceName)
                            ?: (if (isPrimary) savedTerminus else null)
                            ?: arrivals
                                .firstOrNull { it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", true) }
                                ?.headsign
                                ?.let(::shortTurinPlaceName)
                            ?: ""
                        val badgeColor = when {
                            isPrimary && uiState.settings.colorByDirection && activeFav.directionId == 1 ->
                                Color(uiState.settings.routeColorPalette.secondaryArgb)
                            isPrimary -> Color(uiState.settings.routeColorPalette.primaryArgb)
                            else -> Color(0x2EFFFFFF)
                        }
                        PreviewStopCardRow(
                            lineCode = lineCode,
                            isPrimaryLine = isPrimary,
                            badgeColor = badgeColor,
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
    badgeColor: Color,
    headsign: String,
    arrivals: List<StopArrival>,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
) {
    val hasAnyLive = arrivals.any { it.isRealtime }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isPrimaryLine) primaryAccent.copy(alpha = 0.14f) else GlassRowFill, RoundedCornerShape(14.dp))
            .border(
                width = 1.dp,
                color = if (isPrimaryLine) primaryAccent.copy(alpha = 0.45f) else GlassRowBorder,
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
                    color = if (isPrimaryLine) ToBusThemeTokens.onPrimaryAccent else TextPrimary,
                )
            }
            Text(
                text = if (headsign.isNotBlank()) "→ $headsign" else tr("Linea $lineCode", "Line $lineCode"),
                style = MaterialTheme.typography.labelMedium,
                color = TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (hasAnyLive) tr("● Live", "● Live") else tr("○ Orario", "○ Sched."),
                style = MaterialTheme.typography.labelSmall,
                color = if (hasAnyLive) AccentEmerald else TextSubtitle,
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
                            if (highlight) AccentEmerald.copy(alpha = 0.45f) else GlassRowBorder,
                            RoundedCornerShape(9.dp),
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (highlight) AccentEmerald else if (arr.isRealtime) TextPrimary else TextSubtitle,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteAlertsWidgetPreviewCard(
    uiState: ToBusUiState,
    timeLabel: String,
    onRefreshPreview: () -> Unit,
) {
    val favorites = uiState.favoriteLines
    val refreshInt = remember { MutableInteractionSource() }
    val isItalian = com.example.data.model.AppLocale.isItalian()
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
        val primaryAccent = ToBusThemeTokens.primaryAccent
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
                    color = TextPrimary,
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
                    color = TextSubtitle,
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
                    tint = TextPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        when {
            favorites.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0x16FFFFFF), RoundedCornerShape(14.dp))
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
                        color = TextBody,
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
                            val style = row.category.visualStyle()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (row.isActiveNow) style.accent.copy(alpha = 0.14f) else Color(0x16FFFFFF),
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
                                                color = TextPrimary,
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
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (row.body.isNotBlank()) {
                                    Text(
                                        text = row.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextBody,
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
                        color = TextBody,
                    )
                }
            }
        }
    }
}

@Composable
private fun PinWidgetActionButton(
    previewSize: WidgetPreviewSize,
    onPin: () -> Unit,
) {
    val isMap = previewSize == WidgetPreviewSize.MAP_LIVE
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = ToBusThemeTokens.primaryAccent
    val pillShape = RoundedCornerShape(999.dp)

    val glassSheenBrush = remember(accent, pressed) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = if (pressed) 0.34f else 0.24f),
                accent.copy(alpha = if (pressed) 0.16f else 0.10f),
                Color.Transparent,
            ),
        )
    }
    val specularRimBrush = remember(accent, pressed) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = if (pressed) 0.86f else 0.68f),
                Color.White.copy(alpha = if (pressed) 0.28f else 0.18f),
                accent.copy(alpha = if (pressed) 0.50f else 0.34f),
            ),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.TAP_SOFT,
                    onClick = onPin,
                )
                .clip(pillShape)
                .background(Color(0xD9101520), pillShape)
                .background(glassSheenBrush, pillShape)
                .border(1.15.dp, specularRimBrush, pillShape)
                .testTag("pin_widget_button"),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = previewSize,
                transitionSpec = {
                    fadeIn(tween(150, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(95, easing = FastOutSlowInEasing)))
                        .using(SizeTransform(clip = false))
                },
                label = "pin_widget_cta_content",
            ) { target ->
                val targetLabel = when (target) {
                    WidgetPreviewSize.MAP_LIVE -> tr("Aggiungi widget Mappa alla Home", "Add Map widget to Home")
                    WidgetPreviewSize.STOPS_LIVE -> tr("Aggiungi widget Fermate alla Home", "Add Stops widget to Home")
                    WidgetPreviewSize.ALERTS_LIVE -> tr("Aggiungi widget Avvisi alla Home", "Add Alerts widget to Home")
                }
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(accent.copy(alpha = 0.18f), CircleShape)
                            .border(0.85.dp, accent.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (target) {
                                WidgetPreviewSize.ALERTS_LIVE -> Icons.Rounded.Notifications
                                WidgetPreviewSize.STOPS_LIVE -> Icons.Rounded.Star
                                WidgetPreviewSize.MAP_LIVE -> ToBusIcons.Widgets
                            },
                            contentDescription = stringResource(R.string.cd_pin_widget),
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (isMap) {
            Text(
                text = tr(
                    "Ridimensionabile sulla Home · resta fisso sulla linea che scegli.",
                    "Resizable on Home · stays fixed on the line you choose.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                textAlign = TextAlign.Center,
            )
        }
    }
}


