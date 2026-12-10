package com.tobus.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import com.tobus.ui.icons.ToBusIcons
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
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.components.BugReportDialog
import com.tobus.ui.components.ConfigBackupImportDialog
import com.tobus.ui.components.HiddenDebugMenuDialog
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSettingsHeroHeader
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.ui.viewmodel.WidgetPreviewSize
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WidgetStudioScreen(
    uiState: ToBusUiState,
    bottomNavClearance: Dp,
    leftRailClearance: Dp = 0.dp,
    onOpenLinePicker: () -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit = {},
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit = {},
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
    onExportConfigBackup: (Uri) -> Unit = {},
    onInspectConfigBackup: (Uri, (ToBusConfigBackup) -> Unit) -> Unit = { _, _ -> },
    onApplyConfigBackup: (ToBusConfigBackup) -> Unit = {},
    onDebugStateChanged: (Boolean) -> Unit = {},
    onRequestPinMapWidget: (WidgetPreviewSize) -> Unit = {},
    onRequestPinStopWidget: () -> Unit = {},
    onOpenArrivalAlerts: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showHiddenDebugDialog by remember { mutableStateOf(false) }
    var showBugReportDialog by remember { mutableStateOf(false) }
    var pendingImportBackup by remember { mutableStateOf<ToBusConfigBackup?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            onExportConfigBackup(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            onInspectConfigBackup(uri) { parsed ->
                pendingImportBackup = parsed
            }
        }
    }

    val triggerExportBackup: () -> Unit = {
        runCatching {
            exportBackupLauncher.launch(ToBusConfigBackupCodec.suggestedBackupFileName())
        }.onFailure {
            Toast.makeText(
                context,
                tr(
                    "Nessun gestore file disponibile per salvare il backup.",
                    "No file picker available to save the backup.",
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val triggerImportBackup: () -> Unit = {
        runCatching {
            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }.onFailure {
            Toast.makeText(
                context,
                tr(
                    "Nessun gestore file disponibile per aprire il backup.",
                    "No file picker available to open the backup.",
                ),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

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

    pendingImportBackup?.let { backupToRestore ->
        ConfigBackupImportDialog(
            summary = backupToRestore.summary,
            onConfirm = {
                pendingImportBackup = null
                onApplyConfigBackup(backupToRestore)
            },
            onDismiss = { pendingImportBackup = null },
        )
    }

    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(uiState.settings.autoMapStyle, systemDark) {
        if (uiState.widgetPreviewBitmap == null || uiState.settings.autoMapStyle) {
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
                if (StopArrivalsWidgetProvider.isPinWidgetSupported(context)) {
                    onRequestPinStopWidget()
                } else {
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
        val isWideScreen = maxWidth >= 680.dp && maxHeight >= 480.dp

        if (isWideScreen) {
            // Tablet / Landscape 2-pane Glass Settings: full-width header, Settings on left, Widget Preview on right
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StudioTopBar()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.04f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        WidgetControlsColumn(
                            uiState = uiState,
                            onOpenLinePicker = onOpenLinePicker,
                            onSelectAppVisualStyle = onSelectAppVisualStyle,
                            onSelectMapStyle = onSelectMapStyle,
                            onToggleAutoMapStyle = onToggleAutoMapStyle,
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
                            onExportConfigBackup = triggerExportBackup,
                            onImportConfigBackup = triggerImportBackup,
                            onOpenHiddenDebugMenu = { showHiddenDebugDialog = true },
                            onOpenArrivalAlerts = onOpenArrivalAlerts,
                            onReportBug = { showBugReportDialog = true },
                            widgetShowcaseContent = null,
                        )
                        Spacer(modifier = Modifier.height(bottomNavClearance + 16.dp))
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.96f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        WidgetShowcasePaneHeader()
                        LiveWidgetShowcaseBand(
                            uiState = uiState,
                            onSelectPreviewSize = onSelectPreviewSize,
                            onRefreshPreview = onSyncWidgetNow,
                            embeddedInSection = false,
                        )
                        PinWidgetActionButton(
                            previewSize = uiState.previewSize,
                            onPin = pinSelectedWidget,
                        )
                        Spacer(modifier = Modifier.height(bottomNavClearance + 16.dp))
                    }
                }
            }
        } else {
            // Smartphone Compact Glass Settings: App settings first, Widget showcase unified inside WIDGET HOME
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
                    StudioTopBar()
                    WidgetControlsColumn(
                        uiState = uiState,
                        onOpenLinePicker = onOpenLinePicker,
                        onSelectAppVisualStyle = onSelectAppVisualStyle,
                        onSelectMapStyle = onSelectMapStyle,
                        onToggleAutoMapStyle = onToggleAutoMapStyle,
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
                        onExportConfigBackup = triggerExportBackup,
                        onImportConfigBackup = triggerImportBackup,
                        onOpenHiddenDebugMenu = { showHiddenDebugDialog = true },
                        onOpenArrivalAlerts = onOpenArrivalAlerts,
                        onReportBug = { showBugReportDialog = true },
                        widgetShowcaseContent = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                LiveWidgetShowcaseBand(
                                    uiState = uiState,
                                    onSelectPreviewSize = onSelectPreviewSize,
                                    onRefreshPreview = onSyncWidgetNow,
                                    embeddedInSection = true,
                                )
                                PinWidgetActionButton(
                                    previewSize = uiState.previewSize,
                                    onPin = pinSelectedWidget,
                                )
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(bottomNavClearance + 16.dp))
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar() {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveSettingsHeroHeader(
            title = tr("Impostazioni", "Settings"),
            subtitle = null,
            icon = ToBusIcons.DirectionsBus,
        )
    } else {
        HeroEntranceText(
            text = tr("Impostazioni", "Settings"),
            key = "studio_header",
            style = MaterialTheme.typography.headlineLarge,
            color = TextHero,
        )
    }
}

@Composable
private fun WidgetShowcasePaneHeader() {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveSettingsSectionHeader(
            title = tr("Anteprima widget", "Widget preview"),
            icon = ToBusIcons.Widgets,
        )
        return
    }
    val accent = ToBusThemeTokens.secondaryAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(accent.copy(alpha = 0.16f), CircleShape)
                .border(1.dp, accent.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToBusIcons.Widgets,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(13.dp),
            )
        }
        Text(
            text = tr("ANTEPRIMA WIDGET", "WIDGET PREVIEW"),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.0.sp,
            ),
            color = accent,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.28f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
    }
}

@Composable
private fun LiveWidgetShowcaseBand(
    uiState: ToBusUiState,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onRefreshPreview: () -> Unit,
    embeddedInSection: Boolean = false,
) {
    val timeFormatter = remember { SimpleDateFormat("HH:mm", Locale.ITALY) }
    val timeLabel = uiState.lastUpdatedMillis?.let { timeFormatter.format(Date(it)) } ?: "--:--"
    val aspectRatio = uiState.previewSize.widthDp.toFloat() / uiState.previewSize.heightDp.toFloat()
    val isSquare = uiState.previewSize.isSquare

    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val isSystemDark = isSystemInDarkTheme()
    val effectiveMapIsDark = uiState.settings.resolvedMapStyle(isSystemDark).isDark

    val wallpaperBrush = remember(isExpressive, isDarkSurface, colorScheme) {
        when {
            isExpressive && !isDarkSurface -> Brush.linearGradient(
                colors = listOf(
                    colorScheme.primaryContainer.copy(alpha = 0.52f),
                    colorScheme.surfaceContainerHighest,
                    colorScheme.tertiaryContainer.copy(alpha = 0.50f),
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
    val stageShape = remember(isExpressive) { RoundedCornerShape(if (isExpressive) 24.dp else 20.dp) }

    val showcaseContent: @Composable ColumnScope.() -> Unit = {
        // Simulated home screen backdrop adapting cleanly to Material Expressive Light/Dark & Liquid Glass
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(wallpaperBrush, stageShape)
                .then(
                    if (isExpressive) Modifier else Modifier.border(1.dp, GlassBandBorder, stageShape),
                )
                .padding(horizontal = if (embeddedInSection) 12.dp else 16.dp, vertical = 18.dp),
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
                            uiState.nowMillis,
                        ) {
                            WidgetMapCameraAndScale.filterVehiclesForWidget(
                                vehicles = uiState.lineVehicles,
                                routePatterns = uiState.routePatterns,
                                hideInactive = uiState.settings.hideInactiveInWidget,
                                directionFilter = WidgetDirectionFilter.BOTH,
                                nowMillis = uiState.nowMillis,
                            ).size
                        }

                        val widgetPalette = uiState.settings.routeColorPalette
                        val widgetPrimaryColor = if (isExpressive) colorScheme.primary else Color(widgetPalette.primaryArgb)
                        val widgetOnPrimaryColor = if (isExpressive) colorScheme.onPrimary else Color(widgetPalette.onPrimaryArgb)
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
                        val widgetDarkShimmer = remember {
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0x14FFFFFF),
                                    Color(0x28FFFFFF),
                                    Color(0x14FFFFFF),
                                ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.96f)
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
                                            .background(if (ToBusThemeTokens.isDarkSurface) rememberGlassShimmerBrush() else widgetDarkShimmer),
                                    )
                                }
                            } else {
                                val shimmerBrush = if (ToBusThemeTokens.isDarkSurface) rememberGlassShimmerBrush() else widgetDarkShimmer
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
                                        .background(
                                            widgetPrimaryColor,
                                            RoundedCornerShape(999.dp),
                                        )
                                        .padding(horizontal = if (isSquare) 6.dp else 8.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = uiState.settings.selectedLine.ifBlank { "—" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = widgetOnPrimaryColor,
                                    )
                                }
                                Spacer(modifier = Modifier.width(if (isSquare) 6.dp else 8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(if (isSquare) 6.dp else 7.dp)
                                        .background(mapLiveDotColor, CircleShape),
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
                                    text = basePreviewStatus,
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
                                    .glassInteractive(refreshInt, onClick = onRefreshPreview)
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

    if (embeddedInSection) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("widget_live_preview_card"),
            content = showcaseContent,
        )
    } else {
        GlassBand(
            modifier = Modifier.testTag("widget_live_preview_card"),
            contentPadding = 14.dp,
            content = showcaseContent,
        )
    }
}

@Composable
private fun PinWidgetActionButton(
    previewSize: WidgetPreviewSize,
    onPin: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val isMap = previewSize == WidgetPreviewSize.MAP_LIVE
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = ToBusThemeTokens.primaryAccent
    val buttonSurfaceModifier = if (isExpressive) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed) 14.dp else 28.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "expressive_cta_corner",
        )
        val expressiveShape = RoundedCornerShape(expressiveCorner)
        Modifier
            .clip(expressiveShape)
            .background(colorScheme.primary, expressiveShape)
    } else {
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
        Modifier
            .clip(pillShape)
            .background(Color(0xD9101520), pillShape)
            .background(glassSheenBrush, pillShape)
            .border(1.15.dp, specularRimBrush, pillShape)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isExpressive) 56.dp else 54.dp)
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.TAP_SOFT,
                    onClick = onPin,
                )
                .then(buttonSurfaceModifier)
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
                            .background(
                                color = if (isExpressive) colorScheme.onPrimary.copy(alpha = 0.16f) else accent.copy(alpha = 0.18f),
                                shape = CircleShape,
                            )
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier.border(0.85.dp, accent.copy(alpha = 0.45f), CircleShape)
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (target) {
                                WidgetPreviewSize.ALERTS_LIVE -> Icons.Rounded.Notifications
                                WidgetPreviewSize.STOPS_LIVE -> Icons.Rounded.Star
                                WidgetPreviewSize.MAP_LIVE -> ToBusIcons.Widgets
                            },
                            contentDescription = stringResource(R.string.cd_pin_widget),
                            tint = if (isExpressive) colorScheme.onPrimary else accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isExpressive) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        color = if (isExpressive) colorScheme.onPrimary else TextPrimary,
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


