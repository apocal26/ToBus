package com.tobus.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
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
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.tr
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.components.BugReportDialog
import com.tobus.ui.components.ConfigBackupImportDialog
import com.tobus.ui.components.CreditsAndLicensesDialog
import com.tobus.ui.components.HiddenDebugMenuDialog
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSettingsHeroHeader
import com.tobus.ui.expressive.ExpressiveSettingsSectionHeader
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.performOverscrollBreakBurstHaptic
import com.tobus.ui.glass.performResistanceCreakHaptic
import com.tobus.ui.glass.performRubberSnapBackHaptic
import com.tobus.ui.onboarding.SettingsPassEasterEggOverlay
import com.tobus.ui.theme.AccentEmerald
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.GlassBandBorder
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
    onBetaUpdatesToggled: (Boolean) -> Unit = {},
    onClearAppCaches: () -> Unit = {},
    onExportConfigBackup: (Uri) -> Unit = {},
    onInspectConfigBackup: (Uri, (ToBusConfigBackup) -> Unit) -> Unit = { _, _ -> },
    onApplyConfigBackup: (ToBusConfigBackup) -> Unit = {},
    onDebugStateChanged: (Boolean) -> Unit = {},
    onRequestPinMapWidget: (WidgetPreviewSize) -> Unit = {},
    onRequestPinStopWidget: () -> Unit = {},
    onOpenArrivalAlerts: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showHiddenDebugDialog by rememberSaveable { mutableStateOf(false) }
    var showBugReportDialog by rememberSaveable { mutableStateOf(false) }
    var showCreditsDialog by rememberSaveable { mutableStateOf(false) }
    var showPassEasterEgg by rememberSaveable { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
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
            onBetaUpdatesToggled = onBetaUpdatesToggled,
            onReplayOnboarding = {
                showHiddenDebugDialog = false
                onReplayOnboarding()
            },
            onDismiss = { showHiddenDebugDialog = false },
        )
    }

    if (showBugReportDialog) {
        BugReportDialog(
            uiState = uiState,
            onDismiss = { showBugReportDialog = false },
        )
    }

    if (showCreditsDialog) {
        CreditsAndLicensesDialog(
            githubRepoSlug = uiState.githubRepoSlug,
            onDismiss = { showCreditsDialog = false },
        )
    }

    if (showPassEasterEgg) {
        SettingsPassEasterEggOverlay(
            uiState = uiState,
            onDismiss = { showPassEasterEgg = false },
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
    LaunchedEffect(uiState.settings.appVisualStyle, uiState.settings.autoMapStyle, systemDark) {
        if (uiState.widgetPreviewBitmap == null ||
            uiState.settings.appVisualStyle != AppVisualStyle.LIQUID_GLASS ||
            uiState.settings.autoMapStyle ||
            systemDark
        ) {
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

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isExpressive = ToBusThemeTokens.isExpressive
    val scrimBaseColor = if (isExpressive) MaterialTheme.colorScheme.background else Color(0xFF07090F)
    val topBarScrimBrush = remember(scrimBaseColor) {
        Brush.verticalGradient(
            0.0f to scrimBaseColor.copy(alpha = 0.98f),
            0.65f to scrimBaseColor.copy(alpha = 0.88f),
            1.0f to Color.Transparent,
        )
    }
    val bottomDockScrimBrush = remember(scrimBaseColor) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.55f to scrimBaseColor.copy(alpha = 0.82f),
            1.0f to scrimBaseColor.copy(alpha = 0.98f),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(start = leftRailClearance),
    ) {
        val isWideScreen = maxWidth >= 680.dp && maxHeight >= 480.dp
        val density = LocalDensity.current
        val view = LocalView.current
        val pullScope = rememberCoroutineScope()
        val isReducedMotion = LocalToBusReducedMotion.current
        // Generous raw pull so "Qui non c'è altro…" stays visible and resistance builds dramatically
        val rawBreakThresholdPx = remember(density) { with(density) { 330.dp.toPx() } }
        val maxVisualPullPx = remember(density) { with(density) { 108.dp.toPx() } }
        var rawPullPx by remember { mutableFloatStateOf(0f) }
        var bottomPullPx by remember { mutableFloatStateOf(0f) }
        var lastCreakBucket by remember { mutableStateOf(0) }
        var tensionShakeX by remember { mutableFloatStateOf(0f) }
        var pullReleasedOrBroken by remember { mutableStateOf(false) }

        val pullProgress = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
        val isStrainingHard = pullProgress >= 0.72f && !showPassEasterEgg

        // Escalating HD vibration rumble & visual tremor as the user strains near breakthrough
        LaunchedEffect(isStrainingHard, isReducedMotion) {
            if (!isStrainingHard) {
                tensionShakeX = 0f
                return@LaunchedEffect
            }
            var step = 0
            while (rawPullPx > 0f && !showPassEasterEgg && !pullReleasedOrBroken) {
                val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                if (p < 0.72f) break
                val strain = ((p - 0.72f) / 0.28f).coerceIn(0f, 1f)
                performResistanceCreakHaptic(view, (0.72f + strain * 0.28f).coerceIn(0.72f, 1f))
                if (!isReducedMotion) {
                    val ampPx = with(density) { (1.8f + strain * 4.4f).dp.toPx() }
                    tensionShakeX = sin(step * 2.15f) * ampPx
                }
                step++
                val delayMs = (128L - (strain * 58f).toLong()).coerceIn(66L, 128L)
                delay(delayMs)
            }
            tensionShakeX = 0f
        }

        fun updateVisualPull(nextRaw: Float) {
            rawPullPx = nextRaw.coerceIn(0f, rawBreakThresholdPx)
            bottomPullPx = maxVisualPullPx * (1f - exp(-rawPullPx / (rawBreakThresholdPx * 0.52f)))
        }

        fun triggerBreakthrough() {
            pullReleasedOrBroken = true
            tensionShakeX = 0f
            lastCreakBucket = 0
            rawPullPx = 0f
            bottomPullPx = 0f
            performOverscrollBreakBurstHaptic(view)
            showPassEasterEgg = true
        }

        fun makeBottomPullConnection(canScrollForwardProvider: () -> Boolean): NestedScrollConnection =
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0f && rawPullPx > 0f) {
                        val consumed = available.y.coerceAtMost(rawPullPx)
                        updateVisualPull(rawPullPx - consumed)
                        val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                        lastCreakBucket = (p.pow(1.35f) * 14f).toInt()
                        if (rawPullPx <= 1f) {
                            tensionShakeX = 0f
                            pullReleasedOrBroken = false
                        }
                        return Offset(0f, consumed)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput &&
                        available.y < 0f &&
                        !canScrollForwardProvider() &&
                        !showPassEasterEgg &&
                        !pullReleasedOrBroken
                    ) {
                        val nextRaw = rawPullPx + (-available.y)
                        updateVisualPull(nextRaw)
                        val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                        if (p >= 1f) {
                            triggerBreakthrough()
                            return Offset(0f, available.y)
                        }
                        // Escalating HD creak ticks spaced tighter as tension builds
                        val bucket = (p.pow(1.35f) * 14f).toInt()
                        if (bucket > lastCreakBucket && p >= 0.08f) {
                            lastCreakBucket = bucket
                            val hapticTension = (0.18f + p * 0.82f).coerceIn(0.18f, 1f)
                            performResistanceCreakHaptic(view, hapticTension)
                            if (!isReducedMotion && p >= 0.48f) {
                                val joltPx = with(density) { ((p - 0.40f) * 4.5f).dp.toPx() }
                                tensionShakeX = if (bucket % 2 == 0) joltPx else -joltPx
                            }
                        }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val currentRaw = rawPullPx
                    tensionShakeX = 0f
                    pullReleasedOrBroken = false
                    if (currentRaw > 0f) {
                        val p = (currentRaw / rawBreakThresholdPx).coerceIn(0f, 1f)
                        lastCreakBucket = 0
                        if (p >= 0.94f) {
                            triggerBreakthrough()
                        } else {
                            if (p >= 0.14f) {
                                performRubberSnapBackHaptic(view, p.coerceIn(0.20f, 0.95f))
                            }
                            if (isReducedMotion) {
                                rawPullPx = 0f
                                bottomPullPx = 0f
                            } else {
                                pullScope.launch {
                                    val anim = Animatable(currentRaw)
                                    anim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.56f, stiffness = 360f),
                                    ) {
                                        updateVisualPull(value)
                                    }
                                }
                            }
                        }
                        return available
                    }
                    return Velocity.Zero
                }
            }

        LaunchedEffect(showPassEasterEgg) {
            if (!showPassEasterEgg) {
                pullReleasedOrBroken = false
                lastCreakBucket = 0
                tensionShakeX = 0f
            }
        }

        if (isWideScreen) {
            val wideLeftState = rememberLazyListState()
            val wideRightState = rememberLazyListState()
            val widePullConnection = remember(wideLeftState, rawBreakThresholdPx, maxVisualPullPx, isReducedMotion) {
                makeBottomPullConnection { wideLeftState.canScrollForward }
            }
            // Tablet / Landscape 2-pane Glass Settings: full-width header, Settings on left, Widget Preview on right
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = statusBarTop + 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StudioTopBar()
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    LazyColumn(
                        state = wideLeftState,
                        modifier = Modifier
                            .weight(1.04f)
                            .fillMaxHeight()
                            .nestedScroll(widePullConnection)
                            .graphicsLayer {
                                translationY = -bottomPullPx * 0.52f
                                translationX = tensionShakeX * 0.25f
                            }
                            .testTag("widget_studio_scroll_list"),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                        contentPadding = PaddingValues(bottom = bottomNavClearance + navBarBottom + 16.dp),
                    ) {
                        widgetControlsItems(
                            uiState = uiState,
                            showAdvanced = showAdvanced,
                            onToggleAdvanced = { showAdvanced = !showAdvanced },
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
                            onOpenCredits = { showCreditsDialog = true },
                            widgetShowcaseContent = null,
                        )
                    }

                    LazyColumn(
                        state = wideRightState,
                        modifier = Modifier
                            .weight(0.96f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = bottomNavClearance + navBarBottom + 16.dp),
                    ) {
                        item(key = "widget_showcase_header") {
                            WidgetShowcasePaneHeader()
                        }
                        item(key = "widget_showcase_band") {
                            LiveWidgetShowcaseBand(
                                uiState = uiState,
                                onSelectPreviewSize = onSelectPreviewSize,
                                onRefreshPreview = onSyncWidgetNow,
                                embeddedInSection = false,
                            )
                        }
                        item(key = "widget_pin_button") {
                            PinWidgetActionButton(
                                previewSize = uiState.previewSize,
                                onPin = pinSelectedWidget,
                            )
                        }
                    }
                }
            }
        } else {
            // Smartphone Compact Glass Settings: Lazy section inflation keeps open & scroll snappy
            val compactListState = rememberLazyListState()
            val phoneShowcaseContent: @Composable () -> Unit = {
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
            }
            val compactSectionWrapper: (@Composable (@Composable () -> Unit) -> Unit) = { content ->
                Box(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                ) {
                    content()
                }
            }
            val compactPullConnection = remember(compactListState, rawBreakThresholdPx, maxVisualPullPx, isReducedMotion) {
                makeBottomPullConnection { compactListState.canScrollForward }
            }
            LazyColumn(
                state = compactListState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(compactPullConnection)
                    .graphicsLayer {
                        translationY = -bottomPullPx * 0.52f
                        translationX = tensionShakeX * 0.25f
                    }
                    .testTag("widget_studio_scroll_list"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = statusBarTop + 12.dp,
                    bottom = bottomNavClearance + navBarBottom + 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "studio_top_bar", contentType = "studio_header") {
                    compactSectionWrapper {
                        StudioTopBar()
                    }
                }
                widgetControlsItems(
                    uiState = uiState,
                    showAdvanced = showAdvanced,
                    onToggleAdvanced = { showAdvanced = !showAdvanced },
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
                    onOpenCredits = { showCreditsDialog = true },
                    itemWrapper = compactSectionWrapper,
                    widgetShowcaseContent = phoneShowcaseContent,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(bottomNavClearance + navBarBottom + 24.dp)
                    .background(bottomDockScrimBrush),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusBarTop + 18.dp)
                .background(topBarScrimBrush),
        )
        if (rawPullPx > 10f && !showPassEasterEgg) {
            val progress = pullProgress
            val isExpressive = ToBusThemeTokens.isExpressive
            val colorScheme = MaterialTheme.colorScheme
            val primaryAccent = ToBusThemeTokens.primaryAccent
            val isHighStrain = progress >= 0.80f
            val peekLabel = when {
                isHighStrain -> tr("Dai, ancora un po'…", "Come on, a bit more…")
                progress >= 0.48f -> tr("…o forse sì?", "…or maybe there is?")
                else -> tr("Qui non c'è altro…", "Nothing else down here…")
            }
            val pillScale = 0.92f + 0.12f * progress
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomNavClearance + navBarBottom + 14.dp)
                    .graphicsLayer {
                        alpha = (progress * 3.2f).coerceIn(0f, 1f)
                        translationX = tensionShakeX
                        translationY = (1f - (progress * 2.2f).coerceIn(0f, 1f)) * 18f
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .background(
                        color = if (isExpressive) {
                            colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
                        } else {
                            Color(0xE8101726)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .border(
                        width = if (isHighStrain) 1.75.dp else 1.dp,
                        color = if (isHighStrain) {
                            primaryAccent
                        } else if (progress >= 0.48f) {
                            primaryAccent.copy(alpha = 0.58f)
                        } else if (isExpressive) {
                            colorScheme.outlineVariant.copy(alpha = 0.55f)
                        } else {
                            Color(0x33FFFFFF)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("settings_bottom_easter_egg_hint"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.ConfirmationNumber,
                    contentDescription = null,
                    tint = if (progress >= 0.48f) primaryAccent else TextSubtitle,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = peekLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isHighStrain) primaryAccent else TextPrimary,
                    maxLines = 1,
                )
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
            icon = Icons.Rounded.Settings,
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

    val isSystemDark = isSystemInDarkTheme()
    val effectiveMapIsDark = uiState.settings.resolvedWidgetMapStyle(isSystemDark).isDark

    val showcaseContent: @Composable ColumnScope.() -> Unit = {
        val isExpressive = ToBusThemeTokens.isExpressive
        val wallpaperBrush = rememberWidgetPreviewWallpaperBrush()
        val stageShape = remember(isExpressive) { RoundedCornerShape(if (isExpressive) 24.dp else 20.dp) }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(wallpaperBrush, stageShape)
                .then(
                    if (isExpressive) Modifier else Modifier.border(1.dp, GlassBandBorder, stageShape),
                )
                .padding(if (embeddedInSection) 12.dp else 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Only the widget card inside the stage reflects the device's OS theme,
            // matching how default Android Home Screen widgets appear without jarring black framing.
            val isStageReducedMotion = LocalToBusReducedMotion.current
            ToBusTheme(
                palette = uiState.settings.routeColorPalette,
                visualStyle = uiState.settings.appVisualStyle,
                darkThemeOverride = isSystemDark,
            ) {
                AnimatedContent(
                    targetState = uiState.previewSize,
                    transitionSpec = {
                        if (isStageReducedMotion) {
                            (EnterTransition.None togetherWith ExitTransition.None)
                                .using(SizeTransform(clip = false))
                        } else {
                            (fadeIn(tween(175, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.97f, animationSpec = tween(190, easing = FastOutSlowInEasing)))
                                .togetherWith(fadeOut(tween(110, easing = FastOutSlowInEasing)))
                                .using(SizeTransform(clip = false))
                        }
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
                            val previewNowBucket = uiState.nowMillis / 5_000L
                            val displayedCount = remember(
                                uiState.lineVehicles,
                                uiState.routePatterns,
                                uiState.settings.hideInactiveInWidget,
                                previewNowBucket,
                            ) {
                                WidgetMapCameraAndScale.filterVehiclesForWidget(
                                    vehicles = uiState.lineVehicles,
                                    routePatterns = uiState.routePatterns,
                                    hideInactive = uiState.settings.hideInactiveInWidget,
                                    directionFilter = WidgetDirectionFilter.BOTH,
                                    nowMillis = previewNowBucket * 5_000L,
                                ).size
                            }
                            MapLiveWidgetPreviewCard(
                                lineCode = uiState.settings.selectedLine,
                                isSquare = isSquare,
                                aspectRatio = aspectRatio,
                                bitmap = uiState.widgetPreviewBitmap,
                                isRefreshing = uiState.isRefreshing,
                                displayedCount = displayedCount,
                                timeLabel = timeLabel,
                                routeColorPalette = uiState.settings.routeColorPalette,
                                effectiveMapIsDark = effectiveMapIsDark,
                                onRefreshPreview = onRefreshPreview,
                                modifier = Modifier.fillMaxWidth(),
                            )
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
                    if (isReducedMotion) {
                        (EnterTransition.None togetherWith ExitTransition.None)
                            .using(SizeTransform(clip = false))
                    } else {
                        fadeIn(tween(150, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(95, easing = FastOutSlowInEasing)))
                            .using(SizeTransform(clip = false))
                    }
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


