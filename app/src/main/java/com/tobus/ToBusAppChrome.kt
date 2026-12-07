package com.tobus

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tobus.data.network.AppUpdateChecker
import com.tobus.data.network.AppUpdateDownloader
import com.tobus.data.network.UpdateInstallState
import com.tobus.ui.components.LinePickerSheet
import com.tobus.ui.components.UpdateAvailableDialog
import java.io.File
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.SmokedGlassFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusViewModel
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.WidgetStopConfig
import com.tobus.data.model.tr
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.ui.components.WidgetLinePickerSheet
import com.tobus.ui.components.WidgetStopConfigurator
import com.tobus.ui.components.sortStopWidgetLineCodes
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.screens.QuickOneShotAlertDialog
import com.tobus.ui.screens.QuickOneShotAlertRequest
import com.tobus.ui.screens.StopArrivalAlertsScreen
import com.tobus.ui.screens.StopLineTimetableDialog
import com.tobus.ui.screens.buildQuickAlertRequestFromTimetable
import com.tobus.ui.screens.findActiveOneShotRuleForStopLine
import com.tobus.ui.viewmodel.WidgetPreviewSize
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import com.tobus.ui.viewmodel.ToBusUiState
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.StopSearchEntry
import com.tobus.util.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AppDestination(
    val route: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    MAP("map_screen", ToBusIcons.MapRounded, ToBusIcons.MapOutlined),
    WIDGET("widget_studio_screen", Icons.Rounded.Settings, Icons.Outlined.Settings);

    fun localizedLabel(): String = when (this) {
        MAP -> tr("Mappa", "Map")
        WIDGET -> tr("Impostazioni", "Settings")
    }
}

@Composable
internal fun ToBusAppOverlays(
    uiState: ToBusUiState,
    viewModel: ToBusViewModel,
    showLinePicker: Boolean,
    pendingPinMapPreviewSize: WidgetPreviewSize?,
    onDismissPinMapWidget: () -> Unit,
    showPinStopWidgetConfigurator: Boolean = false,
    onDismissPinStopWidget: () -> Unit = {},
    showArrivalAlertsScreen: Boolean,
    onDismissArrivalAlertsScreen: () -> Unit,
    quickAlertRequest: QuickOneShotAlertRequest?,
    onDismissQuickAlert: () -> Unit,
    timetableRequest: StopLineTimetableRequest? = null,
    isWideScreen: Boolean = false,
    onDismissTimetable: () -> Unit = {},
    onOpenQuickAlertFromTimetable: (QuickOneShotAlertRequest) -> Unit = {},
    ensureNotificationPermissionThen: (() -> Unit) -> Unit,
    onSelectSearchedStop: (StopSearchEntry) -> Unit,
    onCloseLinePicker: () -> Unit,
) {
    val appContext = LocalContext.current
    AnimatedVisibility(
        visible = showLinePicker,
        enter = fadeIn(animationSpec = tween(durationMillis = 160)) +
            scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) +
            slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) { it / 4 },
        exit = fadeOut(animationSpec = tween(durationMillis = 135)) +
            scaleOut(targetScale = 0.97f, animationSpec = tween(durationMillis = 150)) +
            slideOutVertically(animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing)) { it / 4 },
        modifier = Modifier.fillMaxSize(),
    ) {
        LinePickerHost(
            viewModel = viewModel,
            isInitialSetup = !uiState.settings.hasSelectedLine,
            onSelectStop = onSelectSearchedStop,
            onDismiss = onCloseLinePicker,
        )
    }

    AnimatedVisibility(
        visible = pendingPinMapPreviewSize != null,
        enter = fadeIn(animationSpec = tween(durationMillis = 160)) +
            scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) +
            slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) { it / 4 },
        exit = fadeOut(animationSpec = tween(durationMillis = 135)) +
            scaleOut(targetScale = 0.97f, animationSpec = tween(durationMillis = 150)) +
            slideOutVertically(animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing)) { it / 4 },
        modifier = Modifier.fillMaxSize(),
    ) {
        val pinSize = pendingPinMapPreviewSize
        if (pinSize != null) {
            WidgetLinePickerHost(
                viewModel = viewModel,
                previewSize = pinSize,
                favoriteStops = uiState.favoriteStops,
                defaultSettings = uiState.settings,
                onConfirmConfig = { chosenConfig ->
                    onDismissPinMapWidget()
                    BusMapWidgetProvider.requestPinWidget(
                        context = appContext,
                        square = pinSize.isSquare,
                        config = chosenConfig,
                    )
                },
                onDismiss = { onDismissPinMapWidget() },
            )
        }
    }

    AnimatedVisibility(
        visible = showPinStopWidgetConfigurator,
        enter = fadeIn(animationSpec = tween(durationMillis = 160)) +
            scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) +
            slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) { it / 4 },
        exit = fadeOut(animationSpec = tween(durationMillis = 135)) +
            scaleOut(targetScale = 0.97f, animationSpec = tween(durationMillis = 150)) +
            slideOutVertically(animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing)) { it / 4 },
        modifier = Modifier.fillMaxSize(),
    ) {
        WidgetStopConfiguratorHost(
            favoriteStops = uiState.favoriteStops,
            favoriteLines = uiState.favoriteLines,
            onAddFavoriteStop = { newStop -> viewModel.toggleFavoriteStop(newStop.toTransitStop()) },
            onConfirmConfig = { chosenConfig ->
                onDismissPinStopWidget()
                StopArrivalsWidgetProvider.requestPinWidget(
                    context = appContext,
                    config = chosenConfig,
                )
            },
            onDismiss = onDismissPinStopWidget,
        )
    }

    AnimatedVisibility(
        visible = showArrivalAlertsScreen,
        enter = fadeIn(animationSpec = tween(durationMillis = 160)) +
            scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) +
            slideInVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 430f)) { it / 5 },
        exit = fadeOut(animationSpec = tween(durationMillis = 135)) +
            scaleOut(targetScale = 0.97f, animationSpec = tween(durationMillis = 150)) +
            slideOutVertically(animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing)) { it / 5 },
        modifier = Modifier.fillMaxSize(),
    ) {
        StopArrivalAlertsScreen(
            rules = uiState.stopArrivalAlertRules,
            activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
            allLines = uiState.allActiveLines,
            favoriteLines = uiState.favoriteLines,
            favoriteStops = uiState.favoriteStops,
            isLoadingLines = uiState.isLoadingLines,
            onEnsureLinesLoaded = { viewModel.ensureLineCatalogLoaded(force = false) },
            onLoadRoutePatternsForLine = viewModel::loadRoutePatternsForAlertEditor,
            onSaveRule = { rule ->
                if (rule.enabled) {
                    ensureNotificationPermissionThen { viewModel.saveStopArrivalAlertRule(rule) }
                } else {
                    viewModel.saveStopArrivalAlertRule(rule)
                }
            },
            onToggleRule = { ruleId, enabled ->
                if (enabled) {
                    ensureNotificationPermissionThen { viewModel.toggleStopArrivalAlertRule(ruleId, true) }
                } else {
                    viewModel.toggleStopArrivalAlertRule(ruleId, false)
                }
            },
            onDeleteRule = viewModel::deleteStopArrivalAlertRule,
            onStopLiveTracking = viewModel::stopLiveAlertTracking,
            onDismiss = onDismissArrivalAlertsScreen,
        )
    }

    val pendingUpdate = uiState.availableUpdate
    if (pendingUpdate != null) {
        val ctx = LocalContext.current
        val installState = uiState.updateInstallState
        val installPermLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
        ) {
            viewModel.onInstallPermissionReturned()
        }

        var lastLaunchedInstallSeq by rememberSaveable { mutableLongStateOf(0L) }

        // Automatically trigger Android's system package installer confirmation dialog
        // once per downloaded/retriggered launchSeq (never re-triggering on rotation).
        LaunchedEffect(installState) {
            if (installState is UpdateInstallState.ReadyToInstall &&
                installState.launchSeq != lastLaunchedInstallSeq
            ) {
                val apkFile = File(installState.apkFilePath)
                if (apkFile.exists()) {
                    lastLaunchedInstallSeq = installState.launchSeq
                    runCatching {
                        ctx.startActivity(AppUpdateDownloader.buildInstallApkIntent(ctx, apkFile))
                    }
                }
            }
        }

        UpdateAvailableDialog(
            update = pendingUpdate,
            installState = installState,
            onDownloadClick = {
                if (pendingUpdate.apkDownloadUrl != null) {
                    viewModel.startInAppUpdateDownload()
                } else {
                    val url = pendingUpdate.preferredOpenUrl
                    if (AppUpdateChecker.isTrustedGithubUrl(url)) {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                },
                            )
                        }
                    }
                    viewModel.dismissUpdateDialog()
                }
            },
            onCancelDownload = viewModel::cancelUpdateDownload,
            onOpenInstallPermission = {
                runCatching {
                    installPermLauncher.launch(AppUpdateDownloader.buildUnknownSourcesSettingsIntent(ctx))
                }
            },
            onInstallNow = viewModel::retriggerReadyApkInstall,
            onOpenBrowserFallback = {
                val url = pendingUpdate.preferredOpenUrl
                if (AppUpdateChecker.isTrustedGithubUrl(url)) {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    }
                }
                viewModel.dismissUpdateDialog()
            },
            onDismissLater = viewModel::dismissUpdateDialog,
            onIgnoreVersion = viewModel::ignoreCurrentUpdateVersion,
        )
    }

    if (!isWideScreen) {
        timetableRequest?.let { req ->
            val existingRule = findActiveOneShotRuleForStopLine(
                rules = uiState.stopArrivalAlertRules,
                stopId = req.stop.stopId,
                stopCode = req.stop.displayCode,
                lineCode = req.lineCode,
                nowMillis = uiState.nowMillis,
            )
            StopLineTimetableDialog(
                request = req,
                nowMillis = uiState.nowMillis,
                existingOneShotRule = existingRule,
                isExistingOneShotLive = existingRule != null && existingRule.id in uiState.activeLiveAlertRuleIds,
                getFastCachedTimetable = { dayOffset ->
                    viewModel.getStopLineDayTimetableFast(
                        stop = req.stop,
                        lineCode = req.lineCode,
                        dayOffset = dayOffset,
                        nowMillis = uiState.nowMillis,
                    )
                },
                loadDayTimetable = { dayOffset ->
                    viewModel.loadStopLineDayTimetable(
                        stop = req.stop,
                        lineCode = req.lineCode,
                        dayOffset = dayOffset,
                        nowMillis = uiState.nowMillis,
                    )
                },
                onOpenQuickAlertForDeparture = { tappedDep ->
                    onOpenQuickAlertFromTimetable(
                        buildQuickAlertRequestFromTimetable(
                            request = req,
                            stopArrivals = uiState.stopArrivals,
                            tappedDeparture = tappedDep,
                        ),
                    )
                },
                onDismiss = onDismissTimetable,
            )
        }
    }

    quickAlertRequest?.let { req ->
        val existingRule = uiState.stopArrivalAlertRules.firstOrNull { rule ->
            rule.enabled &&
                rule.isOneShot &&
                !ArrivalScheduleCalculator.isOneShotRuleExpired(rule, uiState.nowMillis) &&
                rule.lineCode.equals(req.lineCode, ignoreCase = true) &&
                (rule.stopId.equals(req.stop.stopId, ignoreCase = true) ||
                    rule.stopCode.equals(req.stop.displayCode, ignoreCase = true))
        }
        val liveArrivalsForLine = remember(uiState.stopArrivals, req.lineCode, req.lineArrivals) {
            uiState.stopArrivals
                .filter { it.lineCode.equals(req.lineCode, ignoreCase = true) }
                .ifEmpty { req.lineArrivals }
        }
        QuickOneShotAlertDialog(
            stop = req.stop,
            lineCode = req.lineCode,
            headsign = req.headsign,
            lineArrivals = liveArrivalsForLine,
            existingOneShotRule = existingRule,
            isLiveActive = existingRule != null && existingRule.id in uiState.activeLiveAlertRuleIds,
            nowMillis = uiState.nowMillis,
            preselectedArrivalEpochSeconds = req.preselectedArrivalEpochSeconds,
            preselectedArrivalClockLabel = req.preselectedArrivalClockLabel,
            onStartOneShot = { startNow, startMinuteOfDay, leadMinutes, explicitStartEpochMillis ->
                ensureNotificationPermissionThen {
                    viewModel.createQuickOneShotAlert(
                        stop = req.stop,
                        lineCode = req.lineCode,
                        headsign = req.headsign,
                        startNow = startNow,
                        startMinuteOfDay = startMinuteOfDay,
                        leadMinutes = leadMinutes,
                        explicitStartEpochMillis = explicitStartEpochMillis,
                    )
                }
            },
            onCancelExisting = viewModel::cancelQuickOneShotAlert,
            onDismiss = onDismissQuickAlert,
        )
    }
}

@Composable
private fun LinePickerHost(
    viewModel: ToBusViewModel,
    isInitialSetup: Boolean,
    onSelectStop: (com.tobus.data.model.StopSearchEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState by viewModel.linePickerState.collectAsStateWithLifecycle()
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }
    val requestUserLocation = remember(viewModel, locationPermissionLauncher) {
        {
            if (viewModel.hasLocationPermission()) {
                viewModel.onUserLocationButtonClicked()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            }
        }
    }
    LinePickerSheet(
        selectedLine = pickerState.selectedLine,
        activeLines = pickerState.activeLines,
        favoriteLines = pickerState.favoriteLines,
        favoriteStops = pickerState.favoriteStops,
        favoriteStopIds = pickerState.favoriteStopIds,
        recentSearchedStops = pickerState.recentSearchedStops,
        stopSearchResults = pickerState.stopSearchResults,
        stopSearchUnfilteredCount = pickerState.stopSearchUnfilteredCount,
        isLoadingStopIndex = pickerState.isLoadingStopIndex,
        isLoadingLines = pickerState.isLoadingLines,
        lineCatalogError = pickerState.lineCatalogError,
        userLocation = pickerState.userLocation,
        isGlobalLineCountsUpstreamEmpty = pickerState.isGlobalLineCountsUpstreamEmpty,
        onSelectLine = viewModel::selectLine,
        onToggleFavoriteLine = viewModel::toggleFavoriteLine,
        onReorderFavoriteLines = viewModel::reorderFavoriteLines,
        onSearchStops = { query -> viewModel.searchStops(query) },
        onSearchStopsWithFilter = viewModel::searchStops,
        onSelectStop = onSelectStop,
        onToggleFavoriteStop = viewModel::toggleFavoriteStop,
        onClearRecentStops = viewModel::clearRecentSearchedStops,
        onRequestUserLocation = requestUserLocation,
        onRetryLoadLines = { viewModel.ensureLineCatalogLoaded(force = true) },
        onDismiss = onDismiss,
        isInitialSetup = isInitialSetup,
    )
}

@Composable
private fun WidgetLinePickerHost(
    viewModel: ToBusViewModel,
    previewSize: WidgetPreviewSize,
    favoriteStops: List<com.tobus.data.model.FavoriteStop>,
    defaultSettings: com.tobus.data.model.UserWidgetSettings,
    onConfirmConfig: (com.tobus.data.model.WidgetMapConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState by viewModel.linePickerState.collectAsStateWithLifecycle()
    val badge = if (previewSize.isSquare) {
        tr("Widget Mappa 2×2", "2×2 Map Widget")
    } else {
        tr("Widget Mappa", "Map Widget")
    }
    WidgetLinePickerSheet(
        widgetSizeBadge = badge,
        appSelectedLine = pickerState.selectedLine,
        activeLines = pickerState.activeLines,
        favoriteLines = pickerState.favoriteLines,
        favoriteStops = favoriteStops,
        defaultSettings = defaultSettings,
        isLoadingLines = pickerState.isLoadingLines,
        lineCatalogError = pickerState.lineCatalogError,
        onConfirmConfig = onConfirmConfig,
        onRetryLoadLines = { viewModel.ensureLineCatalogLoaded(force = true) },
        onDismiss = onDismiss,
    )
}

@Composable
private fun WidgetStopConfiguratorHost(
    favoriteStops: List<FavoriteStop>,
    favoriteLines: List<String>,
    onAddFavoriteStop: (FavoriteStop) -> Unit,
    onConfirmConfig: (WidgetStopConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var stopSearchIndex by remember { mutableStateOf<List<StopSearchEntry>>(emptyList()) }
    var availableLinesByStopId by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    var isLoadingStopLines by remember { mutableStateOf(true) }

    BackHandler(onBack = onDismiss)

    LaunchedEffect(favoriteStops) {
        isLoadingStopLines = true
        val loaded = withContext(Dispatchers.IO) {
            val repo = GttRealtimeRepository.getInstance(context.applicationContext)
            val index = runSuspendCatching { repo.getStopSearchIndex() }.getOrDefault(emptyList())
            val indexById = index.associateBy { it.stopId.trim().lowercase() }
            val indexByCode = index.associateBy { it.stopCode.trim().lowercase() }
            val byId = HashMap<String, List<String>>(favoriteStops.size)

            for (fav in favoriteStops) {
                val set = LinkedHashSet<String>()
                val entry = indexById[fav.stopId.trim().lowercase()]
                    ?: indexByCode[fav.stopCode.trim().lowercase()]
                entry?.lines?.forEach { set.add(it) }
                if (fav.lineCode.isNotBlank()) set.add(fav.lineCode)
                if (set.size <= 1) {
                    val liveArrivals = runSuspendCatching {
                        repo.fetchStopArrivals(
                            stop = fav.toTransitStop(),
                            preferredLine = fav.lineCode,
                            liveVehicles = emptyList(),
                        )
                    }.getOrDefault(emptyList())
                    liveArrivals.forEach { set.add(it.lineCode) }
                }
                byId[fav.stopId] = sortStopWidgetLineCodes(set)
            }
            index to byId
        }
        stopSearchIndex = loaded.first
        availableLinesByStopId = loaded.second
        isLoadingStopLines = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF505070B)),
        contentAlignment = Alignment.TopCenter,
    ) {
        AmbientGlowBackground(accentColor = ToBusThemeTokens.secondaryAccent)
        WidgetStopConfigurator(
            favoriteStops = favoriteStops,
            favoriteLines = favoriteLines,
            availableLinesByStopId = availableLinesByStopId,
            isLoadingStopLines = isLoadingStopLines,
            initialConfig = null,
            isReconfiguring = false,
            stopSearchCandidates = stopSearchIndex,
            onAddFavoriteStop = onAddFavoriteStop,
            onConfirm = onConfirmConfig,
            onClose = onDismiss,
            applyStatusBarPadding = true,
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
        )
    }
}

private val NavSliderShape = RoundedCornerShape(999.dp)
private val NavRailShape = RoundedCornerShape(28.dp)
private val NavRailSliderShape = RoundedCornerShape(20.dp)
private val NavSliderBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val NavGlassRimBrush = com.tobus.ui.glass.liquidGlassRimBrush(
    topAlpha = 0.45f,
    midAlpha = 0.16f,
    bottomAlpha = 0.25f,
)

@Composable
internal fun FloatingGlassBottomBarContent(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val entries = AppDestination.entries
    val selectedIdx = entries.indexOf(selected).coerceAtLeast(0)
    val primaryAccent = ToBusThemeTokens.primaryAccent

    BoxWithConstraints(
        modifier = modifier
            .widthIn(min = 284.dp)
            .width(284.dp)
            .height(60.dp)
            .padding(5.dp),
    ) {
        val density = LocalDensity.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val isReducedMotion = LocalToBusReducedMotion.current
        val slotW = maxWidth / entries.size
        val slotWidthPx = with(density) { slotW.toPx() }
        val indicatorOffsetState = animateFloatAsState(
            targetValue = slotWidthPx * selectedIdx,
            animationSpec = if (isReducedMotion) snap() else glassSpring(),
            label = "bottom_nav_slider_x",
        )
        val sliderAccentBrush = remember(primaryAccent) {
            Brush.verticalGradient(
                colors = listOf(
                    primaryAccent.copy(alpha = 0.22f),
                    GlassSliderMid,
                    GlassSliderBottom,
                ),
            )
        }

        // Sliding Glass Pill with vertical reflection & active theme accent border
        Box(
            modifier = Modifier
                .width(slotW)
                .fillMaxHeight()
                .graphicsLayer {
                    val x = indicatorOffsetState.value
                    translationX = if (isRtl) -x else x
                }
                .background(sliderAccentBrush, NavSliderShape)
                .border(1.5.dp, primaryAccent.copy(alpha = 0.58f), NavSliderShape),
        )

        val view = LocalView.current
        Row(modifier = Modifier.fillMaxSize()) {
            entries.forEach { dest ->
                val isSelected = dest == selected
                val label = dest.localizedLabel()
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val itemScaleState = animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.93f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
                    label = "bottom_nav_item_scale",
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val s = itemScaleState.value
                            scaleX = s
                            scaleY = s
                        }
                        .testTag("nav_${dest.route}")
                        .selectable(
                            selected = isSelected,
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled,
                            role = Role.Tab,
                        ) {
                            if (dest != selected) {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            }
                            onSelect(dest)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (isSelected) dest.selectedIcon else dest.unselectedIcon,
                        contentDescription = null,
                        tint = if (isSelected) primaryAccent else TextSubtitle,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        color = if (isSelected) TextPrimary else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun GlassNavigationRail(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    isLightMapVisible: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val entries = AppDestination.entries
    val selectedIdx = entries.indexOf(selected).coerceAtLeast(0)
    val itemHeight = 62.dp
    val itemSpacing = 8.dp
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val stepPx = remember(density) { with(density) { (itemHeight + itemSpacing).toPx() } }
    val indicatorOffsetYState = animateFloatAsState(
        targetValue = stepPx * selectedIdx,
        animationSpec = if (isReducedMotion) snap() else glassSpring(),
        label = "rail_slider_y",
    )
    val railSliderBrush = remember(primaryAccent) {
        Brush.verticalGradient(
            colors = listOf(
                primaryAccent.copy(alpha = 0.22f),
                GlassSliderMid,
                GlassSliderBottom,
            ),
        )
    }

    Box(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(88.dp),
            shape = NavRailShape,
            color = if (isLightMapVisible) com.tobus.ui.theme.OverlayPillLightMapFill else SmokedGlassFill,
            border = BorderStroke(1.2.dp, NavGlassRimBrush),
        ) {
            Box(modifier = Modifier.padding(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .graphicsLayer { translationY = indicatorOffsetYState.value }
                        .background(railSliderBrush, NavRailSliderShape)
                        .border(1.5.dp, primaryAccent.copy(alpha = 0.58f), NavRailSliderShape),
                )

                Column(verticalArrangement = Arrangement.spacedBy(itemSpacing)) {
                    entries.forEach { dest ->
                        val isSelected = dest == selected
                        val label = dest.localizedLabel()
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val itemScaleState = animateFloatAsState(
                            targetValue = when {
                                pressed -> 0.93f
                                isSelected -> 1.03f
                                else -> 1f
                            },
                            animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
                            label = "rail_nav_item_scale",
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeight)
                                .graphicsLayer {
                                    val s = itemScaleState.value
                                    scaleX = s
                                    scaleY = s
                                }
                                .testTag("nav_rail_${dest.route}")
                                .selectable(
                                    selected = isSelected,
                                    interactionSource = interaction,
                                    indication = null,
                                    role = Role.Tab,
                                ) {
                                    if (dest != selected) {
                                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                    }
                                    onSelect(dest)
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = if (isSelected) dest.selectedIcon else dest.unselectedIcon,
                                contentDescription = null,
                                tint = if (isSelected) primaryAccent else TextSubtitle,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) TextPrimary else TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
