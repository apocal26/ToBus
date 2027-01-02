package com.tobus.app

import com.tobus.data.preferences.clearRecentSearchedStops
import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.reorderFavoriteLines
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tobus.R
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.AppUpdateDownloader
import com.tobus.data.update.UpdateInstallState
import com.tobus.ui.arrivalalerts.QuickOneShotAlertDialog
import com.tobus.ui.arrivalalerts.StopArrivalAlertsScreen
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.dragsTheDrop
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.realGlass
import com.tobus.ui.glass.rememberSlidingDrop
import com.tobus.ui.glass.slidingDrop
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.LinePickerSheet
import com.tobus.ui.map.AppDestination
import com.tobus.ui.map.NavGlassRimBrush
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest
import com.tobus.data.model.servicealerts.stopNotices
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.WidgetPreviewSize
import com.tobus.ui.state.selectLine
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.SmokedGlassFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.timetable.StopLineTimetableDialog
import com.tobus.ui.timetable.buildQuickAlertRequestFromTimetable
import com.tobus.ui.timetable.findActiveOneShotRuleForStopLine
import com.tobus.ui.update.AppNoticeHost
import com.tobus.ui.update.UpdateAvailableDialog
import com.tobus.ui.widgetconfig.WidgetConfiguratorModalSheet
import com.tobus.ui.widgetconfig.WidgetLinePickerSheet
import com.tobus.ui.widgetconfig.WidgetStopConfigurator
import com.tobus.core.sortStopWidgetLineCodes
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun ToBusAppOverlays(
    uiState: ToBusUiState,
    viewModel: ToBusViewModel,
    showLinePicker: Boolean,
    opensPickerOnStops: Boolean = false,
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
    isOnboardingVisible: Boolean = false,
) {
    val appContext = LocalContext.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = com.tobus.ui.foundation.LocalToBusReducedMotion.current
    val overlayScaleSpring = if (isExpressive) ExpressiveMotion.defaultSpatial<Float>() else LiquidGlassMotion.silkySpatial()
    val overlaySlideSpring = if (isExpressive) ExpressiveMotion.defaultSpatial<androidx.compose.ui.unit.IntOffset>() else LiquidGlassMotion.silkySpatial()
    val sheetEnter = if (isReducedMotion) {
        EnterTransition.None
    } else {
        fadeIn(animationSpec = tween(durationMillis = 140)) +
            slideInVertically(animationSpec = overlaySlideSpring) { it / 10 }
    }
    val sheetExit = if (isReducedMotion) {
        ExitTransition.None
    } else {
        fadeOut(animationSpec = tween(durationMillis = 115)) +
            slideOutVertically(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)) { it / 10 }
    }
    AnimatedVisibility(
        visible = showLinePicker,
        enter = sheetEnter,
        exit = sheetExit,
        modifier = Modifier.fillMaxSize(),
    ) {
        LinePickerHost(
            viewModel = viewModel,
            isInitialSetup = !uiState.settings.hasSelectedLine,
            startsOnStops = opensPickerOnStops,
            onSelectStop = onSelectSearchedStop,
            onDismiss = onCloseLinePicker,
        )
    }

    var lastPinMapPreviewSize by remember { mutableStateOf<WidgetPreviewSize?>(null) }
    if (pendingPinMapPreviewSize != null) {
        lastPinMapPreviewSize = pendingPinMapPreviewSize
    }
    AnimatedVisibility(
        visible = pendingPinMapPreviewSize != null,
        enter = sheetEnter,
        exit = sheetExit,
        modifier = Modifier.fillMaxSize(),
    ) {
        val pinSize = pendingPinMapPreviewSize ?: lastPinMapPreviewSize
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
        enter = sheetEnter,
        exit = sheetExit,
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
        enter = if (isReducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(animationSpec = tween(durationMillis = 160)) +
                scaleIn(initialScale = if (isExpressive) 0.93f else 0.96f, animationSpec = overlayScaleSpring) +
                slideInVertically(animationSpec = overlaySlideSpring) { it / 5 }
        },
        exit = if (isReducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(animationSpec = tween(durationMillis = 135)) +
                scaleOut(targetScale = 0.97f, animationSpec = tween(durationMillis = 150)) +
                slideOutVertically(animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing)) { it / 5 }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        val longRunningAlerts by viewModel.longRunningAlerts.collectAsStateWithLifecycle()
        StopArrivalAlertsScreen(
            rules = uiState.stopArrivalAlertRules,
            activeLiveRuleIds = uiState.activeLiveAlertRuleIds,
            allLines = uiState.allActiveLines,
            favoriteLines = uiState.favoriteLines,
            favoriteStops = uiState.favoriteStops,
            isLoadingLines = uiState.isLoadingLines,
            onEnsureLinesLoaded = { viewModel.ensureLineCatalogLoaded(force = false) },
            onLoadRoutePatternsForLine = viewModel::loadRoutePatternsForAlertEditor,
            onLoadLineStopsByDirection = viewModel::loadLineStopsByDirection,
            onCheckLineWithoutLivePositions = viewModel::looksWithoutLivePositions,
            noticesAtStop = { number -> stopNotices(uiState.allAlerts, longRunningAlerts, number, uiState.nowMillis) },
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
    if (pendingUpdate != null && uiState.isUpdateDialogOpen && !isOnboardingVisible) {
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
                val exists = withContext(Dispatchers.IO) { apkFile.exists() }
                if (exists) {
                    lastLaunchedInstallSeq = installState.launchSeq
                    runCatching {
                        ctx.startActivity(AppUpdateDownloader.buildInstallApkIntent(ctx, apkFile))
                    }.onFailure { err ->
                        viewModel.reportUpdateInstallLaunchError(
                            err.message ?: tr("Impossibile avviare l'installer APK", "Unable to launch APK installer"),
                        )
                    }
                } else {
                    viewModel.reportUpdateInstallLaunchError(
                        tr("File APK non trovato, riprova il download", "APK file not found, retry download"),
                    )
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

    // Never over the first steps (welcome, choice of the line) nor on top of another window that waits for an answer
    AppNoticeHost(
        canShow = !isOnboardingVisible && uiState.settings.hasSelectedLine && !showLinePicker &&
            !(pendingUpdate != null && uiState.isUpdateDialogOpen),
        nowMillis = uiState.nowMillis,
    )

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
                serviceAlerts = uiState.allAlerts,
                olderAlerts = viewModel.longRunningAlerts.collectAsStateWithLifecycle().value,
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
                colorByDirection = uiState.settings.colorByDirection,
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
            onCheckLineWithoutLivePositions = viewModel::looksWithoutLivePositions,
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
internal fun LinePickerHost(
    viewModel: ToBusViewModel,
    isInitialSetup: Boolean,
    startsOnStops: Boolean,
    onSelectStop: (com.tobus.data.model.transit.StopSearchEntry) -> Unit,
    onDismiss: () -> Unit,
    embeddedInDynamicIsland: Boolean = false,
    modifier: Modifier = Modifier,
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
    val onSelectLineStable = remember(viewModel) { viewModel::selectLine }
    // No message: the line moves to "Le tue linee" under the finger, and the message would come out half hidden behind the pop-up
    val onToggleFavoriteLineStable = remember(viewModel) { { line: String -> viewModel.toggleFavoriteLine(line, showToast = false) } }
    val onReorderFavoriteLinesStable = remember(viewModel) { viewModel::reorderFavoriteLines }
    val onSearchStopsStable = remember(viewModel) { { query: String -> viewModel.searchStops(query) } }
    val onSearchStopsWithFilterStable = remember(viewModel) { viewModel::searchStops }
    val onToggleFavoriteStopStable = remember(viewModel) { viewModel::toggleFavoriteStop }
    val onClearRecentStopsStable = remember(viewModel) { viewModel::clearRecentSearchedStops }
    val onRetryLoadLinesStable = remember(viewModel) { { viewModel.ensureLineCatalogLoaded(force = true) } }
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
        areLineCountsUnknown = pickerState.areLineCountsUnknown,
        onSelectLine = onSelectLineStable,
        onToggleFavoriteLine = onToggleFavoriteLineStable,
        onReorderFavoriteLines = onReorderFavoriteLinesStable,
        onSearchStops = onSearchStopsStable,
        onSearchStopsWithFilter = onSearchStopsWithFilterStable,
        onSelectStop = onSelectStop,
        onToggleFavoriteStop = onToggleFavoriteStopStable,
        onClearRecentStops = onClearRecentStopsStable,
        onRequestUserLocation = requestUserLocation,
        onRetryLoadLines = onRetryLoadLinesStable,
        onDismiss = onDismiss,
        isInitialSetup = isInitialSetup,
        startsOnStops = startsOnStops,
        embeddedInDynamicIsland = embeddedInDynamicIsland,
        modifier = modifier,
    )
}

@Composable
private fun WidgetLinePickerHost(
    viewModel: ToBusViewModel,
    previewSize: WidgetPreviewSize,
    favoriteStops: List<com.tobus.data.model.transit.FavoriteStop>,
    defaultSettings: com.tobus.data.model.settings.UserWidgetSettings,
    onConfirmConfig: (com.tobus.data.model.settings.WidgetMapConfig) -> Unit,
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
        isSquareWidget = previewSize.isSquare,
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
            val byId = coroutineScope {
                favoriteStops.map { fav ->
                    async {
                        val set = LinkedHashSet<String>()
                        val entry = indexById[fav.stopId.trim().lowercase()]
                            ?: indexByCode[fav.stopCode.trim().lowercase()]
                        entry?.lines?.forEach { set.add(it) }
                        if (fav.lineCode.isNotBlank()) set.add(fav.lineCode)
                        if (set.size <= 1) {
                            val liveArrivals = withTimeoutOrNull(3_000L) {
                                runSuspendCatching {
                                    repo.fetchStopArrivals(
                                        stop = fav.toTransitStop(),
                                        preferredLine = fav.lineCode,
                                        liveVehicles = emptyList(),
                                    )
                                }.getOrDefault(emptyList())
                            }.orEmpty()
                            liveArrivals.forEach { set.add(it.lineCode) }
                        }
                        fav.stopId to sortStopWidgetLineCodes(set)
                    }
                }.awaitAll().toMap()
            }
            index to byId
        }
        stopSearchIndex = loaded.first
        availableLinesByStopId = loaded.second
        isLoadingStopLines = false
    }

    WidgetConfiguratorModalSheet(
        onDismiss = onDismiss,
        scrimTestTag = "widget_stop_config_scrim",
        sheetTestTag = "widget_stop_config_sheet",
    ) {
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
            applyStatusBarPadding = false,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private val NavRailShape = RoundedCornerShape(28.dp)
private val NavRailSliderShape = RoundedCornerShape(20.dp)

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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val entries = AppDestination.entries
    val selectedIdx = entries.indexOf(selected).coerceAtLeast(0)
    val itemHeight = 62.dp
    val itemSpacing = 8.dp
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val stepPx = remember(density) { with(density) { (itemHeight + itemSpacing).toPx() } }
    val drop = rememberSlidingDrop(selectedIdx, entries.size)
    val railSliderBrush = if (isExpressive) {
        null
    } else {
        remember(primaryAccent) {
            Brush.verticalGradient(
                colors = listOf(
                    primaryAccent.copy(alpha = 0.24f),
                    GlassSliderMid,
                    GlassSliderBottom,
                ),
            )
        }
    }
    val railSliderBorderBrush = if (isExpressive) {
        null
    } else {
        remember(primaryAccent) {
            liquidGlassTintedRimBrush(
                accent = primaryAccent,
                topWhiteAlpha = 0.68f,
                midAccentAlpha = 0.36f,
                bottomAccentAlpha = 0.56f,
            )
        }
    }

    val expressiveRailChrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightMapVisible,
            shadowElevationOverride = 10.dp,
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(if (isExpressive) 96.dp else 88.dp),
            shape = if (isExpressive) RoundedCornerShape(36.dp) else NavRailShape,
            color = when {
                expressiveRailChrome != null -> expressiveRailChrome.containerColor
                isRealGlass() -> Color.Transparent
                isLightMapVisible -> com.tobus.ui.theme.OverlayPillLightMapFill
                else -> SmokedGlassFill
            },
            shadowElevation = expressiveRailChrome?.shadowElevation ?: LiquidGlassElevation.NavRail,
            border = if (expressiveRailChrome != null) {
                BorderStroke(expressiveRailChrome.borderWidth, expressiveRailChrome.borderColor)
            } else if (isRealGlass()) {
                null
            } else {
                BorderStroke(1.2.dp, NavGlassRimBrush)
            },
        ) {
            Box(
                modifier = Modifier
                    .then(
                        when {
                            isExpressive -> Modifier
                            isRealGlass() -> Modifier.realGlass({ 28.dp }, edge = 20.dp, bend = 30.dp, isOverPages = true)
                            else -> Modifier.background(LiquidGlassBrushes.BandTopCatchlightBrush)
                        },
                    )
                    .padding(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .slidingDrop(
                            state = drop,
                            fills = if (isExpressive) {
                                listOf(SolidColor(colorScheme.primary))
                            } else {
                                listOf(railSliderBrush!!, LiquidGlassBrushes.PillSpecularSheenBrush)
                            },
                            rim = railSliderBorderBrush,
                            rimWidth = 1.35.dp,
                            corner = if (isExpressive) 24.dp else 20.dp,
                            stepPx = stepPx,
                            gapPx = with(density) { itemSpacing.toPx() },
                            orientation = Orientation.Vertical,
                            isLiquid = !isExpressive,
                        ),
                )

                Column(
                    modifier = Modifier.dragsTheDrop(drop, stepPx, Orientation.Vertical) { onSelect(entries[it]) },
                    verticalArrangement = Arrangement.spacedBy(itemSpacing),
                ) {
                    entries.forEachIndexed { index, dest ->
                        val isSelected = index == drop.shownIndex
                        val label = dest.localizedLabel()
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val iconWiggle = remember(dest) { Animatable(0f) }
                        LaunchedEffect(isSelected, isExpressive, isReducedMotion) {
                            if (isSelected && isExpressive && !isReducedMotion) {
                                iconWiggle.snapTo(-14f)
                                iconWiggle.animateTo(0f, animationSpec = ExpressiveMotion.fastSpatial())
                            } else {
                                iconWiggle.snapTo(0f)
                            }
                        }
                        val itemScaleState = animateFloatAsState(
                            targetValue = when {
                                pressed -> if (isExpressive) 0.88f else 0.94f
                                isSelected -> if (isExpressive) 1.06f else 1.02f
                                else -> 1f
                            },
                            animationSpec = when {
                                isReducedMotion -> snap()
                                isExpressive -> ExpressiveMotion.fastSpatial()
                                else -> LiquidGlassMotion.silkyFast()
                            },
                            label = "rail_nav_item_scale",
                        )
                        val iconTint by animateColorAsState(
                            targetValue = when {
                                isExpressive && isSelected -> colorScheme.onPrimary
                                isExpressive -> colorScheme.onPrimaryContainer
                                isSelected -> primaryAccent
                                else -> TextSubtitle
                            },
                            animationSpec = when {
                                isReducedMotion -> snap()
                                isExpressive -> ExpressiveMotion.fastEffects()
                                else -> liquidGlassEffectsSpec()
                            },
                            label = "rail_nav_icon_${dest.route}",
                        )
                        val labelColor by animateColorAsState(
                            targetValue = when {
                                isExpressive && isSelected -> colorScheme.onPrimary
                                isExpressive -> colorScheme.onPrimaryContainer
                                isSelected -> TextPrimary
                                else -> TextSubtitle
                            },
                            animationSpec = when {
                                isReducedMotion -> snap()
                                isExpressive -> ExpressiveMotion.fastEffects()
                                else -> liquidGlassEffectsSpec()
                            },
                            label = "rail_nav_label_${dest.route}",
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
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .clip(NavRailSliderShape)
                                            .liquidGlassSpecularPress(
                                                interactionSource = interaction,
                                                tint = if (isSelected) primaryAccent else Color.White,
                                                pressAlpha = 0.18f,
                                            )
                                    },
                                )
                                .testTag("nav_rail_${dest.route}")
                                .selectable(
                                    selected = dest == selected,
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
                                tint = iconTint,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer { rotationZ = iconWiggle.value },
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
