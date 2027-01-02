package com.tobus

import com.tobus.data.preferences.isVehicleSourcesShown
import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import android.Manifest
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tobus.ui.map.AppDestination
import com.tobus.app.GlassNavigationRail
import com.tobus.app.LinePickerHost
import com.tobus.app.ToBusAppOverlays
import com.tobus.core.AppLocale
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.map.MapTileManager
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.ui.debug.CrashDiagnosticsDialog
import com.tobus.ui.debug.PostCrashAlertBanner
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.hiddenFromTalkBack
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LocalGlassQuality
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.glassBackdropSource
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.rememberGlassQuality
import com.tobus.ui.map.CompactDynamicIslandDockAndInspector
import com.tobus.ui.map.MapScreen
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest
import com.tobus.ui.map.maplibre.LocalDrawnDetours
import com.tobus.ui.map.maplibre.clearMapLibreSpriteCaches
import com.tobus.ui.map.needsLoadingScreen
import com.tobus.ui.map.rememberMapFleetSnapshot
import com.tobus.ui.map.rememberUserLocationTap
import com.tobus.ui.onboarding.ToBusOnboardingScreen
import com.tobus.ui.settings.SettingsScreen
import com.tobus.ui.state.QuickAlertRequestSaver
import com.tobus.ui.state.TimetableRequestSaver
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.WidgetPreviewSize
import com.tobus.ui.state.applyImportedConfigurationBackup
import com.tobus.ui.state.clearAppCaches
import com.tobus.ui.state.completeOnboarding
import com.tobus.ui.state.consumeCameraFlyRequest
import com.tobus.ui.state.dismissGttOutageBanner
import com.tobus.ui.state.exportConfigurationToUri
import com.tobus.ui.state.inspectConfigurationBackupUri
import com.tobus.ui.state.markOnboardingCompleted
import com.tobus.ui.state.navigateBackFromInspector
import com.tobus.ui.state.refreshLiveData
import com.tobus.ui.state.selectLine
import com.tobus.ui.state.selectVehicle
import com.tobus.ui.state.setAppVisualStyle
import com.tobus.ui.state.setAutoMapStyle
import com.tobus.ui.state.setColorByDirection
import com.tobus.ui.state.setDataSourceMode
import com.tobus.ui.state.setHideInactiveInWidget
import com.tobus.ui.state.setHideInactiveOnMap
import com.tobus.ui.state.setKeepScreenOn
import com.tobus.ui.state.setLivePollInterval
import com.tobus.ui.state.setMapStyle
import com.tobus.ui.state.setRefreshInterval
import com.tobus.ui.state.setRouteColorPalette
import com.tobus.ui.state.setShowDepotsOnMap
import com.tobus.ui.state.setShowFavoriteStopsInWidget
import com.tobus.ui.state.setShowNearbyVehicles
import com.tobus.ui.state.setShowRouteInWidget
import com.tobus.ui.state.setShowRouteLine
import com.tobus.ui.state.setShowServiceAlerts
import com.tobus.ui.state.setShowStopsOnMap
import com.tobus.ui.state.setShowVehicleLabels
import com.tobus.ui.state.syncOutageStateFromRepository
import com.tobus.ui.state.updateCamera
import com.tobus.ui.state.updateViewportSize
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.DarkScrims
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.core.EXTRA_OPEN_STOP_ID
import com.tobus.core.EXTRA_OPEN_WIDGET_LINE
import com.tobus.ui.update.LocalUpdateProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre

private data class PendingArrivalAlertDeepLink(
    val lineCode: String,
    val stopId: String,
    val stopCode: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val directionId: Int,
)

class MainActivity : ComponentActivity() {
    private val pendingOpenStopId = mutableStateOf<String?>(null)
    private val pendingOpenStopSeq = mutableLongStateOf(0L)
    private val pendingOpenAlertsLine = mutableStateOf<String?>(null)
    private val pendingOpenAlertsSeq = mutableLongStateOf(0L)
    private val pendingOpenWidgetLine = mutableStateOf<String?>(null)
    private val pendingOpenWidgetLineSeq = mutableLongStateOf(0L)
    private val pendingArrivalAlertTarget = mutableStateOf<PendingArrivalAlertDeepLink?>(null)
    private val pendingArrivalAlertSeq = mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Warm up the process-wide MapLibre JNI singleton before Compose creates a MapView,
        // avoiding cold-boot races during rapid app close/reopen cycles.
        runCatching { MapLibre.getInstance(applicationContext) }
        consumeLaunchIntent(intent)
        val initialSettings = ToBusPreferences.getInstance(applicationContext).currentSettings()
        val isInitialSystemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialMapIsDark = initialSettings.resolvedMapStyle(isInitialSystemDark).isDark
        val isInitialExpressiveLight = initialSettings.appVisualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE &&
            !initialMapIsDark
        window.decorView.setBackgroundColor(
            if (isInitialExpressiveLight) 0xFFFAF8FF.toInt() else 0xFF0C1117.toInt(),
        )
        val initialBarStyle = if (isInitialExpressiveLight) {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = initialBarStyle,
            navigationBarStyle = initialBarStyle,
        )
        setContent {
            ToBusApp(
                pendingOpenStopId = pendingOpenStopId.value,
                pendingOpenStopSeq = pendingOpenStopSeq.longValue,
                onConsumedOpenStopId = { pendingOpenStopId.value = null },
                pendingOpenAlertsLine = pendingOpenAlertsLine.value,
                pendingOpenAlertsSeq = pendingOpenAlertsSeq.longValue,
                onConsumedOpenAlerts = { pendingOpenAlertsLine.value = null },
                pendingOpenWidgetLine = pendingOpenWidgetLine.value,
                pendingOpenWidgetLineSeq = pendingOpenWidgetLineSeq.longValue,
                onConsumedOpenWidgetLine = { pendingOpenWidgetLine.value = null },
                pendingArrivalAlertTarget = pendingArrivalAlertTarget.value,
                pendingArrivalAlertSeq = pendingArrivalAlertSeq.longValue,
                onConsumedArrivalAlertTarget = { pendingArrivalAlertTarget.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeLaunchIntent(intent)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            clearMapLibreSpriteCaches()
        }
        MapTileManager.onTrimMemoryIfInitialized(level)
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        clearMapLibreSpriteCaches()
        MapTileManager.clearMemoryCacheIfInitialized()
    }

    private fun sanitizeDeepLinkText(raw: String?, maxLen: Int): String? {
        val cleaned = raw
            ?.trim()
            ?.filterNot { it.isISOControl() }
            ?.take(maxLen)
            ?.trim()
        return cleaned?.takeIf { it.isNotEmpty() }
    }

    private fun consumeLaunchIntent(intent: Intent?) {
        val stopId = sanitizeDeepLinkText(
            intent?.getStringExtra(EXTRA_OPEN_STOP_ID),
            maxLen = 64,
        )
        if (stopId != null) {
            pendingOpenStopId.value = stopId
            pendingOpenStopSeq.longValue += 1L
            intent?.removeExtra(EXTRA_OPEN_STOP_ID)
        }
        val openAlerts = intent?.getBooleanExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG, false) == true
        if (openAlerts) {
            pendingOpenAlertsLine.value = sanitizeDeepLinkText(
                intent?.getStringExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE),
                maxLen = 24,
            )
            pendingOpenAlertsSeq.longValue += 1L
            intent?.removeExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG)
            intent?.removeExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE)
        }
        val widgetLine = sanitizeDeepLinkText(
            intent?.getStringExtra(EXTRA_OPEN_WIDGET_LINE),
            maxLen = 24,
        )?.uppercase()
        if (widgetLine != null) {
            pendingOpenWidgetLine.value = widgetLine
            pendingOpenWidgetLineSeq.longValue += 1L
            intent?.removeExtra(EXTRA_OPEN_WIDGET_LINE)
        }
        val arrivalLine = sanitizeDeepLinkText(
            intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_LINE),
            maxLen = 24,
        )?.uppercase()
        val arrivalStopId = sanitizeDeepLinkText(
            intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_ID),
            maxLen = 64,
        )
        if (arrivalLine != null && arrivalStopId != null) {
            val rawLat = intent?.getDoubleExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_LAT, 45.0703) ?: 45.0703
            val rawLon = intent?.getDoubleExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_LON, 7.6869) ?: 7.6869
            val coordsValid = rawLat.isFinite() && rawLon.isFinite() &&
                rawLat in -90.0..90.0 && rawLon in -180.0..180.0
            if (coordsValid) {
                val rawDir = intent?.getIntExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_DIR, 0) ?: 0
                pendingArrivalAlertTarget.value = PendingArrivalAlertDeepLink(
                    lineCode = arrivalLine,
                    stopId = arrivalStopId,
                    stopCode = sanitizeDeepLinkText(
                        intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_CODE),
                        maxLen = 24,
                    ).orEmpty(),
                    stopName = sanitizeDeepLinkText(
                        intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_NAME),
                        maxLen = 120,
                    ).orEmpty(),
                    lat = rawLat,
                    lon = rawLon,
                    directionId = if (rawDir == 1) 1 else 0,
                )
                pendingArrivalAlertSeq.longValue += 1L
            }
            intent?.removeExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_LINE)
            intent?.removeExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_ID)
        }
    }
}

@Composable
private fun ToBusApp(
    viewModel: ToBusViewModel = viewModel(),
    pendingOpenStopId: String? = null,
    pendingOpenStopSeq: Long = 0L,
    onConsumedOpenStopId: () -> Unit = {},
    pendingOpenAlertsLine: String? = null,
    pendingOpenAlertsSeq: Long = 0L,
    onConsumedOpenAlerts: () -> Unit = {},
    pendingOpenWidgetLine: String? = null,
    pendingOpenWidgetLineSeq: Long = 0L,
    onConsumedOpenWidgetLine: () -> Unit = {},
    pendingArrivalAlertTarget: PendingArrivalAlertDeepLink? = null,
    pendingArrivalAlertSeq: Long = 0L,
    onConsumedArrivalAlertTarget: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val longRunningAlerts by viewModel.longRunningAlerts.collectAsStateWithLifecycle()
    val drawnDetours by viewModel.drawnDetours.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContext = LocalContext.current
    // Observe device configuration and debug locale override so language changes recompose cleanly
    @Suppress("UNUSED_VARIABLE")
    val currentConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val debugLocaleMode by AppLocale.overrideModeFlow.collectAsStateWithLifecycle()
    var isForegroundActive by remember { mutableStateOf(true) }
    var currentTab by rememberSaveable { mutableStateOf(AppDestination.MAP) }
    var showOnboarding by rememberSaveable {
        mutableStateOf(
            !uiState.settings.hasCompletedOnboarding &&
                pendingOpenWidgetLine.isNullOrBlank() &&
                pendingOpenStopId.isNullOrBlank() &&
                pendingArrivalAlertTarget == null,
        )
    }
    var showLinePicker by rememberSaveable {
        mutableStateOf(
            !showOnboarding &&
                !uiState.settings.hasSelectedLine &&
                pendingOpenWidgetLine.isNullOrBlank() &&
                pendingOpenStopId.isNullOrBlank() &&
                pendingArrivalAlertTarget == null,
        )
    }
    // The search action of the map opens the same sheet on its second tab
    var opensPickerOnStops by rememberSaveable { mutableStateOf(false) }
    var pendingSearchedStopMorphId by remember { mutableStateOf<String?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current
    var pendingPinMapPreviewSize by remember { mutableStateOf<WidgetPreviewSize?>(null) }
    var showPinStopWidgetConfigurator by remember { mutableStateOf(false) }
    var showArrivalAlertsScreen by rememberSaveable { mutableStateOf(false) }
    var isFollowingSelectedBus by remember { mutableStateOf(false) }
    var quickAlertRequest by rememberSaveable(stateSaver = QuickAlertRequestSaver) { mutableStateOf<QuickOneShotAlertRequest?>(null) }
    var timetableRequest by rememberSaveable(stateSaver = TimetableRequestSaver) { mutableStateOf<StopLineTimetableRequest?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var openAlertsRequestSeq by rememberSaveable { mutableLongStateOf(0L) }
    var showCrashDiagnosticsDialog by remember { mutableStateOf(false) }
    val unreadCrash by CrashDiagnosticsStore.unreadCrashFlow.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val appScope = rememberCoroutineScope()
    val rootView = LocalView.current

    LaunchedEffect(
        currentTab,
        showLinePicker,
        uiState.settings.selectedLine,
        uiState.selectedStop?.stopId,
        uiState.selectedVehicle?.vehicleId,
        isForegroundActive,
    ) {
        val screenLabel = if (showLinePicker) "LINE_PICKER" else currentTab.name
        CrashDiagnosticsStore.updateRuntimeState(
            screen = screenLabel,
            line = uiState.settings.selectedLine.ifBlank { "-" },
            stop = uiState.selectedStop?.stopId ?: "-",
            vehicle = uiState.selectedVehicle?.vehicleId ?: "-",
            isForeground = isForegroundActive,
        )
    }

    LaunchedEffect(currentTab, showLinePicker) {
        CrashDiagnosticsStore.recordBreadcrumb(
            "UI_SCREEN",
            if (showLinePicker) "LINE_PICKER" else currentTab.name,
        )
    }

    LaunchedEffect(uiState.settings.selectedLine) {
        val line = uiState.settings.selectedLine.trim()
        if (line.isNotEmpty()) {
            CrashDiagnosticsStore.recordBreadcrumb("UI_LINE", line)
        }
    }

    LaunchedEffect(uiState.selectedStop?.stopId, uiState.selectedVehicle?.vehicleId) {
        if (quickAlertRequest != null &&
            !quickAlertRequest?.stop?.stopId.equals(uiState.selectedStop?.stopId, ignoreCase = true)
        ) {
            quickAlertRequest = null
        }
        if (timetableRequest != null &&
            (uiState.selectedVehicle != null ||
                !timetableRequest?.stop?.stopId.equals(uiState.selectedStop?.stopId, ignoreCase = true))
        ) {
            timetableRequest = null
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingNotificationAction
        pendingNotificationAction = null
        if (granted) {
            if (action != null) {
                action()
            } else {
                viewModel.setNotifyFavoriteLineAlerts(true)
            }
        } else {
            viewModel.onNotificationPermissionDenied()
        }
    }

    val ensureNotificationPermissionThen: (() -> Unit) -> Unit = { onGranted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationAction = onGranted
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

    val handleToggleNotifyFavoriteAlerts: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setNotifyFavoriteLineAlerts(false)
        } else {
            ensureNotificationPermissionThen { viewModel.setNotifyFavoriteLineAlerts(true) }
        }
    }

    val shouldKeepScreenOn = uiState.settings.keepScreenOn &&
        currentTab == AppDestination.MAP &&
        isForegroundActive &&
        !showLinePicker

    DisposableEffect(rootView, shouldKeepScreenOn) {
        rootView.keepScreenOn = shouldKeepScreenOn
        onDispose {
            rootView.keepScreenOn = false
        }
    }

    LaunchedEffect(pendingOpenStopSeq) {
        if (pendingOpenStopSeq <= 0L) return@LaunchedEffect
        val targetStopId = pendingOpenStopId ?: return@LaunchedEffect
        currentTab = AppDestination.MAP
        showOnboarding = false
        showLinePicker = false
        pendingPinMapPreviewSize = null
        showPinStopWidgetConfigurator = false
        showArrivalAlertsScreen = false
        viewModel.openFavoriteStopById(targetStopId)
        onConsumedOpenStopId()
    }

    LaunchedEffect(pendingOpenAlertsSeq) {
        if (pendingOpenAlertsSeq <= 0L) return@LaunchedEffect
        currentTab = AppDestination.MAP
        showOnboarding = false
        showLinePicker = false
        pendingPinMapPreviewSize = null
        showPinStopWidgetConfigurator = false
        showArrivalAlertsScreen = false
        val line = pendingOpenAlertsLine?.trim().orEmpty()
        if (line.isNotEmpty() && !line.equals(uiState.settings.selectedLine, ignoreCase = true)) {
            viewModel.selectLine(line)
        }
        if (!uiState.settings.showServiceAlerts) {
            viewModel.setShowServiceAlerts(true)
        }
        openAlertsRequestSeq += 1L
        onConsumedOpenAlerts()
    }

    LaunchedEffect(pendingOpenWidgetLineSeq) {
        if (pendingOpenWidgetLineSeq <= 0L) return@LaunchedEffect
        val targetLine = pendingOpenWidgetLine?.trim()?.uppercase().orEmpty()
        if (targetLine.isNotEmpty()) {
            currentTab = AppDestination.MAP
            showOnboarding = false
            showLinePicker = false
            pendingPinMapPreviewSize = null
            showPinStopWidgetConfigurator = false
            showArrivalAlertsScreen = false
            viewModel.selectLine(targetLine)
        }
        onConsumedOpenWidgetLine()
    }

    LaunchedEffect(pendingArrivalAlertSeq) {
        if (pendingArrivalAlertSeq <= 0L) return@LaunchedEffect
        val target = pendingArrivalAlertTarget
        if (target != null) {
            currentTab = AppDestination.MAP
            showOnboarding = false
            showLinePicker = false
            pendingPinMapPreviewSize = null
            showPinStopWidgetConfigurator = false
            showArrivalAlertsScreen = false
            viewModel.openStopArrivalAlertTarget(
                lineCode = target.lineCode,
                stopId = target.stopId,
                stopCode = target.stopCode,
                stopName = target.stopName,
                lat = target.lat,
                lon = target.lon,
                directionId = target.directionId,
            )
        }
        onConsumedArrivalAlertTarget()
    }

    // Energy efficiency: stop polling, clocks & animations automatically when app goes to background
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    isForegroundActive = true
                    viewModel.setForegroundActive(true)
                }
                Lifecycle.Event.ON_STOP -> {
                    isForegroundActive = false
                    val isConfigChange = (appContext as? android.app.Activity)?.isChangingConfigurations == true
                    viewModel.setForegroundActive(false, isConfigChange = isConfigChange)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val isConfigChange = (appContext as? android.app.Activity)?.isChangingConfigurations == true
            viewModel.setForegroundActive(false, isConfigChange = isConfigChange)
        }
    }

    BackHandler(enabled = currentTab != AppDestination.MAP) {
        currentTab = AppDestination.MAP
    }

    LaunchedEffect(currentTab) {
        snackbarHostState.currentSnackbarData?.dismiss()
        viewModel.setStudioTabActive(currentTab == AppDestination.WIDGET)
    }

    LaunchedEffect(showLinePicker) {
        viewModel.setLinePickerOpen(showLinePicker)
    }

    LaunchedEffect(showOnboarding) {
        viewModel.setOnboardingVisible(showOnboarding)
    }

    LaunchedEffect(uiState.statusToast) {
        val message = uiState.statusToast ?: return@LaunchedEffect
        val lower = message.lowercase()
        val isWarningToast = lower.contains("non disponibile") ||
            lower.contains("unavailable") ||
            lower.contains("non attivo") ||
            lower.contains("no live gps") ||
            lower.contains("disattivata") ||
            lower.contains("disabled") ||
            lower.contains("non concesso") ||
            lower.contains("denied")
        if (isWarningToast) {
            performLightHaptic(rootView, LightHapticKind.ALERT_NOTICE)
        }
        snackbarHostState.currentSnackbarData?.dismiss()
        val autoDismissJob = launch {
            delay(2_200L)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        try {
            snackbarHostState.showSnackbar(message)
        } finally {
            autoDismissJob.cancel()
        }
        viewModel.clearToast()
    }

    // Dynamic Ambient Glow accent shifts smoothly (500ms) with active screen / bus health / stop / map style
    val ambientAccent: Color = when {
        currentTab == AppDestination.MAP && uiState.selectedVehicle != null -> {
            when (uiState.selectedVehicle!!.freshness(uiState.nowMillis)) {
                VehicleFreshness.LIVE -> AccentEmerald
                VehicleFreshness.SLOW -> AccentGold
                VehicleFreshness.STALE -> AccentRed
            }
        }
        currentTab == AppDestination.MAP && uiState.selectedStop != null -> {
            if (uiState.settings.colorByDirection && uiState.selectedStop!!.directionId == 1) {
                Color(uiState.settings.routeColorPalette.secondaryArgb)
            } else {
                Color(uiState.settings.routeColorPalette.primaryArgb)
            }
        }
        currentTab == AppDestination.MAP -> Color(uiState.settings.routeColorPalette.primaryArgb)
        else -> Color(uiState.settings.routeColorPalette.primaryArgb)
    }

    var isMapStyleReady by remember { mutableStateOf(false) }
    var hasCompletedInitialMapReady by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isMapStyleReady) {
        if (isMapStyleReady) {
            hasCompletedInitialMapReady = true
        }
    }

    val selectedLineKey = uiState.settings.selectedLine.trim().uppercase()
    val overlayKey = "${uiState.lineSelectionEpoch}:$selectedLineKey"
    val isRoutePending = uiState.isLoadingInitialRoute && uiState.routePatterns.isEmpty()
    val isFeedPending = uiState.isLoadingFeed && uiState.lastUpdatedMillis == null
    // With the map and the route on screen the app can be used: slow feeds may hold it only for a moment, then "Connecting…" is enough
    var isFeedWaitOver by remember { mutableStateOf(false) }
    LaunchedEffect(isRoutePending, isMapStyleReady) {
        isFeedWaitOver = false
        if (!isRoutePending && isMapStyleReady) {
            kotlinx.coroutines.delay(1_200L)
            isFeedWaitOver = true
        }
    }
    // Saveable: turning the phone is not a new opening
    var hasShownFirstLine by rememberSaveable { mutableStateOf(false) }
    val needsBlockingLoadOverlay = uiState.settings.hasSelectedLine && needsLoadingScreen(
        isMapReady = isMapStyleReady,
        isRoutePending = isRoutePending,
        isFeedPending = isFeedPending && !isFeedWaitOver,
        hasShownFirstLine = hasShownFirstLine,
    )
    LaunchedEffect(needsBlockingLoadOverlay, uiState.settings.hasSelectedLine, showOnboarding) {
        if (uiState.settings.hasSelectedLine && !needsBlockingLoadOverlay && !showOnboarding) hasShownFirstLine = true
    }

    var overlayTimedOutForKey by rememberSaveable(overlayKey) { mutableStateOf(false) }
    var overlayGraceElapsed by remember(overlayKey) { mutableStateOf(false) }
    var overlayMinDwellActive by remember(overlayKey) { mutableStateOf(false) }
    var overlayShownAtMillis by remember(overlayKey) { mutableLongStateOf(0L) }

    LaunchedEffect(overlayKey, needsBlockingLoadOverlay) {
        if (!needsBlockingLoadOverlay) {
            val shownAt = overlayShownAtMillis
            if (shownAt > 0L && overlayGraceElapsed && !overlayTimedOutForKey) {
                val elapsed = android.os.SystemClock.elapsedRealtime() - shownAt
                val remaining = 220L - elapsed
                if (remaining > 0L) {
                    overlayMinDwellActive = true
                    kotlinx.coroutines.delay(remaining)
                    overlayMinDwellActive = false
                }
            }
            overlayGraceElapsed = false
            overlayShownAtMillis = 0L
            return@LaunchedEffect
        }
        if (overlayTimedOutForKey) return@LaunchedEffect

        val graceDelayMs = when {
            !hasCompletedInitialMapReady || uiState.lastUpdatedMillis == null -> 0L
            isRoutePending || isFeedPending -> 65L
            else -> 150L
        }
        if (graceDelayMs > 0L) {
            overlayGraceElapsed = false
            kotlinx.coroutines.delay(graceDelayMs)
        }
        overlayGraceElapsed = true
        if (overlayShownAtMillis == 0L) {
            overlayShownAtMillis = android.os.SystemClock.elapsedRealtime()
        }
        kotlinx.coroutines.delay(8_500L)
        overlayMinDwellActive = false
        overlayTimedOutForKey = true
    }

    val showStartupGlassOverlay = (needsBlockingLoadOverlay || overlayMinDwellActive) &&
        overlayGraceElapsed &&
        !overlayTimedOutForKey &&
        currentTab == AppDestination.MAP &&
        !showLinePicker &&
        !showOnboarding
    val systemDark = isSystemInDarkTheme()
    val effectiveMapStyle = uiState.settings.resolvedMapStyle(systemDark)
    val isLightMapVisible = currentTab == AppDestination.MAP &&
        !effectiveMapStyle.isDark &&
        !showLinePicker &&
        !showOnboarding &&
        !showStartupGlassOverlay
    val isExpressiveLightUi = uiState.settings.appVisualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE &&
        !effectiveMapStyle.isDark
    val isDarkScrimSheetOpen = showLinePicker ||
        pendingPinMapPreviewSize != null ||
        showPinStopWidgetConfigurator
    val hasLightExpressiveFullOverlay = currentTab != AppDestination.MAP ||
        showOnboarding ||
        showStartupGlassOverlay ||
        showArrivalAlertsScreen
    val useLightStatusBars = !isDarkScrimSheetOpen && !DarkScrims.anyOpen && (
        isLightMapVisible ||
            (isExpressiveLightUi && hasLightExpressiveFullOverlay)
        )
    val useLightNavigationBars = isLightMapVisible ||
        (isExpressiveLightUi && (hasLightExpressiveFullOverlay || isDarkScrimSheetOpen))
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(activity, isExpressiveLightUi) {
        activity?.window?.decorView?.setBackgroundColor(
            if (isExpressiveLightUi) 0xFFFAF8FF.toInt() else 0xFF0C1117.toInt(),
        )
    }
    LaunchedEffect(activity, useLightStatusBars, useLightNavigationBars) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (useLightStatusBars) {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            },
            navigationBarStyle = if (useLightNavigationBars) {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            },
        )
    }

    val openLinePicker = remember(viewModel, rootView) {
        {
            performLightHaptic(rootView, LightHapticKind.SHEET_OPEN)
            pendingSearchedStopMorphId = null
            viewModel.setLinePickerOpen(true)
            showLinePicker = true
            opensPickerOnStops = false
        }
    }
    val openStopSearch = {
        openLinePicker()
        opensPickerOnStops = true
    }
    val closeLinePicker = remember(viewModel, rootView, keyboardController) {
        {
            keyboardController?.hide()
            performLightHaptic(rootView, LightHapticKind.SHEET_CLOSE)
            pendingSearchedStopMorphId = null
            showLinePicker = false
            viewModel.setLinePickerOpen(false)
        }
    }
    val refreshLive = remember(viewModel) { { viewModel.refreshLiveData() } }
    val refreshStopArrivals = remember(viewModel) { { viewModel.refreshSelectedStopArrivals(silent = false) } }
    val ensureWidgetPreviewRendered = remember(viewModel) { { viewModel.regenerateWidgetPreview(force = true) } }
    val selectSearchedStop = remember(viewModel, keyboardController) {
        { entry: com.tobus.data.model.transit.StopSearchEntry ->
            keyboardController?.hide()
            currentTab = AppDestination.MAP
            // Hold the Dynamic Island open until uiState.selectedStop arrives on the very next
            // collector frame so the popup morphs directly into the selected stop with zero close/reopen.
            pendingSearchedStopMorphId = entry.stopId
            viewModel.openSearchedStop(entry)
        }
    }

    val isLowRamDevice = remember(appContext) {
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        activityManager?.isLowRamDevice == true
    }
    val isSystemAnimatorDisabled = remember(appContext, isForegroundActive) {
        runCatching {
            Settings.Global.getFloat(
                appContext.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
    val isReducedMotion = isLowRamDevice || isSystemAnimatorDisabled

    CompositionLocalProvider(
        LocalToBusReducedMotion provides isReducedMotion,
        LocalGlassQuality provides rememberGlassQuality(
            isLowRam = isLowRamDevice,
            isGlassActive = uiState.settings.appVisualStyle == AppVisualStyle.LIQUID_GLASS,
        ),
        LocalDrawnDetours provides drawnDetours,
        LocalUpdateProgress provides viewModel.updateProgress,
    ) {
    key(debugLocaleMode) {
    ToBusTheme(
        palette = uiState.settings.routeColorPalette,
        visualStyle = uiState.settings.appVisualStyle,
        darkThemeOverride = effectiveMapStyle.isDark,
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GlassRootBlack),
    ) {
        // On low-RAM devices (which unmount MapScreen when switching to Settings), keep the root ambient glow.
        // On normal/mid/high devices, the ambient glow lives inside the opaque Settings overlay above the kept MapScreen.
        if (isLowRamDevice) {
            AnimatedVisibility(
                visible = currentTab != AppDestination.MAP,
                enter = fadeIn(animationSpec = tween(durationMillis = 280)),
                exit = fadeOut(animationSpec = tween(durationMillis = 220)),
            ) {
                AmbientGlowBackground(accentColor = ambientAccent)
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 680.dp && maxHeight >= 480.dp
            val availableHeight = maxHeight
            val isDockLinePickerHost = !useNavigationRail &&
                currentTab == AppDestination.MAP &&
                uiState.settings.hasSelectedLine
            val isSearchedStopReady = pendingSearchedStopMorphId != null &&
                uiState.selectedStop?.stopId.equals(pendingSearchedStopMorphId, ignoreCase = true)
            LaunchedEffect(isSearchedStopReady, isDockLinePickerHost) {
                if (isSearchedStopReady || (!isDockLinePickerHost && pendingSearchedStopMorphId != null)) {
                    pendingSearchedStopMorphId = null
                    showLinePicker = false
                    viewModel.setLinePickerOpen(false)
                }
            }
            val isDockLinePickerActive = isDockLinePickerHost && showLinePicker && !isSearchedStopReady
            val isInspectingMapPopup = currentTab == AppDestination.MAP &&
                (uiState.selectedVehicle != null || uiState.selectedStop != null || isDockLinePickerActive)
            val bottomClearance by animateDpAsState(
                targetValue = if (useNavigationRail || isInspectingMapPopup) 0.dp else 70.dp,
                animationSpec = tween(durationMillis = 220),
                label = "bottom_bar_clearance",
            )
            val snackbarBottomPadding by animateDpAsState(
                targetValue = when {
                    useNavigationRail -> 74.dp
                    currentTab == AppDestination.MAP -> 132.dp
                    else -> 80.dp
                },
                animationSpec = tween(durationMillis = 220),
                label = "snackbar_bottom_padding",
            )
            val leftRailClearance = if (useNavigationRail) 112.dp else 0.dp

            val toastAtTop = !useNavigationRail && isInspectingMapPopup
            val renderToastPill: @Composable (String) -> Unit = { message ->
                val isExpressive = ToBusThemeTokens.isExpressive
                val isReducedMotion = LocalToBusReducedMotion.current
                val popAnim = remember(message) { Animatable(if (isReducedMotion) 1f else 0f) }
                LaunchedEffect(message, isExpressive, isReducedMotion) {
                    if (isReducedMotion) {
                        popAnim.snapTo(1f)
                    } else {
                        popAnim.snapTo(0f)
                        popAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = if (isExpressive) {
                                ExpressiveMotion.fastSpatial()
                            } else {
                                spring(dampingRatio = 0.66f, stiffness = 540f)
                            },
                        )
                    }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.graphicsLayer {
                        val p = popAnim.value
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                        translationY = (1f - p) * -10f
                    },
                ) {
                    if (isExpressive) {
                        val cs = MaterialTheme.colorScheme
                        val toastChrome = expressiveMapControlChrome(
                            tone = ExpressiveMapChromeTone.NEUTRAL,
                            isLightBasemap = isLightMapVisible,
                            shadowElevationOverride = 8.dp,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = toastChrome.containerColor,
                            border = androidx.compose.foundation.BorderStroke(
                                width = toastChrome.borderWidth,
                                color = toastChrome.borderColor,
                            ),
                            shadowElevation = toastChrome.shadowElevation,
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .background(cs.primary, CircleShape),
                                )
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = cs.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        MapOverlayGlassPill(
                            isLightBasemap = isLightMapVisible,
                            modifier = Modifier.widthIn(max = 320.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(ToBusThemeTokens.primaryAccent, CircleShape),
                                )
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            val setMapReady = remember { { ready: Boolean -> isMapStyleReady = ready } }
            val setBusFollow = remember { { following: Boolean -> isFollowingSelectedBus = following } }
            val setQuickAlert = remember { { req: QuickOneShotAlertRequest -> quickAlertRequest = req } }
            val setTimetable = remember { { req: StopLineTimetableRequest -> timetableRequest = req } }
            val dismissTimetable = remember { { timetableRequest = null } }
            val clearSelectedVehicle = remember(viewModel) { { viewModel.selectVehicle(null) } }
            val clearSelectedStop = remember(viewModel) { { viewModel.selectStop(null) } }
            val getFastTimetable = remember(viewModel) {
                { req: StopLineTimetableRequest, dayOffset: Int ->
                    viewModel.getStopLineDayTimetableFast(
                        stop = req.stop,
                        lineCode = req.lineCode,
                        dayOffset = dayOffset,
                    )
                }
            }
            val loadTimetable: suspend (StopLineTimetableRequest, Int) -> com.tobus.data.model.transit.StopLineDayTimetable =
                remember(viewModel) {
                    { req, dayOffset ->
                        viewModel.loadStopLineDayTimetable(
                            stop = req.stop,
                            lineCode = req.lineCode,
                            dayOffset = dayOffset,
                        )
                    }
                }

            val mapFleetSnapshot = rememberMapFleetSnapshot(
                uiState = uiState,
                enabled = currentTab == AppDestination.MAP || !isLowRamDevice,
            )
            val showSourceCount = remember(isForegroundActive, currentTab) {
                ToBusPreferences.getInstance(appContext).isVehicleSourcesShown()
            }

            val renderMapScreen: @Composable (Boolean) -> Unit = { mapForegroundActive ->
                MapScreen(
                    uiState = uiState,
                    fleetSnapshot = mapFleetSnapshot,
                    longRunningAlerts = longRunningAlerts,
                    isForegroundActive = mapForegroundActive,
                    isWideScreen = useNavigationRail,
                    maxViewportHeight = availableHeight,
                    showStartupOverlay = showStartupGlassOverlay,
                    isMapReady = isMapStyleReady,
                    bottomNavClearance = bottomClearance,
                    isDockPickerOpen = isDockLinePickerActive,
                    onCameraChange = viewModel::updateCamera,
                    onViewportSizeChange = viewModel::updateViewportSize,
                    onCameraFlyConsumed = viewModel::consumeCameraFlyRequest,
                    onMapReadyChanged = setMapReady,
                    onOpenLinePicker = openLinePicker,
                    onOpenStopSearch = openStopSearch,
                    onRefresh = refreshLive,
                    onUserLocationClick = viewModel::onUserLocationButtonClicked,
                    onOpenSettings = { currentTab = AppDestination.WIDGET },
                    onLocationPermissionResult = viewModel::onLocationPermissionResult,
                    onSelectVehicle = viewModel::selectVehicle,
                    onSelectStop = viewModel::selectStop,
                    onNavigateBackFromInspector = viewModel::navigateBackFromInspector,
                    onRefreshStopArrivals = refreshStopArrivals,
                    onToggleFavoriteStop = viewModel::toggleFavoriteStop,
                    onOpenFavoriteStop = viewModel::openFavoriteStop,
                    onFocusArrivalBus = viewModel::focusBusForArrival,
                    onSelectLine = viewModel::selectLine,
                    onSelectDataSourceMode = viewModel::setDataSourceMode,
                    onDismissGttOutage = viewModel::dismissGttOutageBanner,
                    openAlertsRequestSeq = openAlertsRequestSeq,
                    onAlertsDialogOpened = viewModel::markVisibleAlertsAsSeen,
                    onRefreshAlerts = viewModel::refreshServiceAlerts,
                    onOpenUpdateDialog = viewModel::openUpdateDialog,
                    onDismissUpdateBanner = viewModel::dismissUpdateDialog,
                    onBusFollowStateChange = setBusFollow,
                    onOpenQuickAlert = setQuickAlert,
                    onOpenLineTimetable = setTimetable,
                    activeTimetableRequest = if (useNavigationRail) timetableRequest else null,
                    onDismissTimetable = dismissTimetable,
                    getFastCachedTimetable = getFastTimetable,
                    loadDayTimetable = loadTimetable,
                    topToastSlot = if (toastAtTop) {
                        {
                            SnackbarHost(hostState = snackbarHostState) { data ->
                                renderToastPill(data.visuals.message)
                            }
                        }
                    } else {
                        null
                    },
                    bottomToastSlot = if (currentTab == AppDestination.MAP && !toastAtTop && !useNavigationRail) {
                        {
                            SnackbarHost(
                                hostState = snackbarHostState,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            ) { data ->
                                renderToastPill(data.visuals.message)
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            val renderWidgetStudio: @Composable () -> Unit = {
                SettingsScreen(
                    uiState = uiState,
                    bottomNavClearance = bottomClearance,
                    leftRailClearance = leftRailClearance,
                    onOpenLinePicker = openLinePicker,
                    onSelectAppVisualStyle = viewModel::setAppVisualStyle,
                    onSelectMapStyle = viewModel::setMapStyle,
                    onToggleAutoMapStyle = viewModel::setAutoMapStyle,
                    onToggleVehicleLabels = viewModel::setShowVehicleLabels,
                    onToggleNearbyVehicles = viewModel::setShowNearbyVehicles,
                    onToggleRouteLine = viewModel::setShowRouteLine,
                    onToggleStopsOnMap = viewModel::setShowStopsOnMap,
                    onToggleDepotsOnMap = viewModel::setShowDepotsOnMap,
                    onToggleColorByDirection = viewModel::setColorByDirection,
                    onSelectRouteColorPalette = viewModel::setRouteColorPalette,
                    onToggleRouteInWidget = viewModel::setShowRouteInWidget,
                    onToggleFavoriteStopsInWidget = viewModel::setShowFavoriteStopsInWidget,
                    onToggleHideInactiveInWidget = viewModel::setHideInactiveInWidget,
                    onToggleHideInactiveOnMap = viewModel::setHideInactiveOnMap,
                    onToggleShowServiceAlerts = viewModel::setShowServiceAlerts,
                    onToggleNotifyFavoriteLineAlerts = handleToggleNotifyFavoriteAlerts,
                    onToggleNotifyAlertCategory = viewModel::toggleNotifyAlertCategory,
                    onToggleAllNotifyAlertCategories = viewModel::toggleAllNotifyAlertCategories,
                    onToggleKeepScreenOn = viewModel::setKeepScreenOn,
                    onSelectDataSourceMode = viewModel::setDataSourceMode,
                    onSelectLivePollInterval = viewModel::setLivePollInterval,
                    onSelectRefreshInterval = viewModel::setRefreshInterval,
                    onSelectPreviewSize = viewModel::setPreviewSize,
                    onSyncWidgetNow = viewModel::triggerHomeWidgetSync,
                    onEnsurePreviewRendered = ensureWidgetPreviewRendered,
                    onOpenFavoriteStop = { fav ->
                        currentTab = AppDestination.MAP
                        viewModel.openFavoriteStop(fav)
                    },
                    onRemoveFavoriteStop = viewModel::removeFavoriteStop,
                    onCheckUpdates = viewModel::checkForUpdatesManually,
                    onSaveGithubRepo = viewModel::saveGithubRepoSlug,
                    onBetaUpdatesToggled = { enabled ->
                        if (!enabled) viewModel.dismissUpdateDialog()
                    },
                    onClearAppCaches = viewModel::clearAppCaches,
                    onExportConfigBackup = viewModel::exportConfigurationToUri,
                    onInspectConfigBackup = viewModel::inspectConfigurationBackupUri,
                    onApplyConfigBackup = { backup ->
                        // Ask only after the restore is saved: a refusal turns the favorite line
                        // notifications off, and the restore must not switch them back on.
                        viewModel.applyImportedConfigurationBackup(backup) {
                            if (backup.needsNotificationPermission) ensureNotificationPermissionThen {}
                        }
                    },
                    onDebugStateChanged = viewModel::syncOutageStateFromRepository,
                    onRequestPinMapWidget = { previewSize ->
                        performLightHaptic(rootView, LightHapticKind.SHEET_OPEN)
                        viewModel.ensureLineCatalogLoaded(force = false)
                        pendingPinMapPreviewSize = previewSize
                    },
                    onRequestPinStopWidget = {
                        performLightHaptic(rootView, LightHapticKind.SHEET_OPEN)
                        showPinStopWidgetConfigurator = true
                    },
                    onOpenArrivalAlerts = {
                        viewModel.ensureLineCatalogLoaded(force = false)
                        showArrivalAlertsScreen = true
                    },
                    onReplayOnboarding = {
                        viewModel.ensureLineCatalogLoaded(force = false)
                        showOnboarding = true
                    },
                )
            }

            // Screens drawn over the tabs. Toasts are left out on purpose: TalkBack must still read them.
            val isCoveredByScreen = showArrivalAlertsScreen || showOnboarding
            Box(modifier = Modifier.fillMaxSize()) {
                if (isLowRamDevice) {
                    // Low-RAM path: unmount MapScreen when switching to Settings to minimize memory footprint
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            if (isReducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (targetState == AppDestination.WIDGET) {
                                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                    scaleIn(initialScale = 0.97f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f)) +
                                    slideInVertically(spring(dampingRatio = 0.82f, stiffness = 440f)) { it / 22 })
                                    .togetherWith(fadeOut(tween(160)))
                            } else {
                                (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                                    scaleIn(initialScale = 0.98f, animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f)))
                                    .togetherWith(
                                        fadeOut(tween(150)) +
                                            slideOutVertically(tween(190)) { it / 22 },
                                    )
                            }
                        },
                        modifier = Modifier.hiddenFromTalkBack(isCoveredByScreen),
                        label = "app_tab_transition",
                    ) { destination ->
                        when (destination) {
                            AppDestination.MAP -> renderMapScreen(isForegroundActive && !showLinePicker && !showOnboarding)
                            AppDestination.WIDGET -> renderWidgetStudio()
                        }
                    }
                } else {
                    // Standard/high-RAM path: keep MapView mounted (pausing GL cleanly via isForegroundActive)
                    // so returning from Settings to Map is instant with zero style/sprite reload.
                    val isSettingsOverlayVisible = currentTab == AppDestination.WIDGET
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .hiddenFromTalkBack(isSettingsOverlayVisible || isCoveredByScreen),
                    ) {
                        renderMapScreen(isForegroundActive && !isSettingsOverlayVisible && !showLinePicker && !showOnboarding)
                    }

                    AnimatedVisibility(
                        visible = isSettingsOverlayVisible,
                        enter = if (isReducedMotion) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.97f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f)) +
                                slideInVertically(spring(dampingRatio = 0.82f, stiffness = 440f)) { it / 22 }
                        },
                        exit = if (isReducedMotion) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(150)) +
                                slideOutVertically(tween(190)) { it / 22 }
                        },
                        modifier = Modifier.fillMaxSize().glassBackdropSource(isPage = true),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .hiddenFromTalkBack(isCoveredByScreen)
                                .background(GlassRootBlack),
                        ) {
                            // Sibling touch-blocker behind Settings so stray touches never pass through
                            // to MapView underneath while Settings owns 100% of scroll & tap gestures.
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    },
                            )
                            AmbientGlowBackground(accentColor = ambientAccent)
                            renderWidgetStudio()
                        }
                    }
                }

                // Floating Smoked Glass Navigation Rail over full-bleed content on Tablet / Foldable
                if (useNavigationRail) {
                    GlassNavigationRail(
                        selected = currentTab,
                        onSelect = { currentTab = it },
                        isLightMapVisible = isLightMapVisible,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .hiddenFromTalkBack(isCoveredByScreen),
                    )
                } else {
                    // Unified Dynamic Island Two-Island Dock <-> Bus/Stop Inspector & Line/Stop Picker on Smartphone
                    AnimatedVisibility(
                        visible = isDockLinePickerActive,
                        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(180)),
                        exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(150)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val isExpScrim = ToBusThemeTokens.isExpressive
                        val scrimCol = if (isExpScrim) {
                            MaterialTheme.colorScheme.scrim.copy(alpha = 0.42f)
                        } else {
                            Color(0x6605070D)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(scrimCol)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = closeLinePicker,
                                ),
                        )
                    }
                    CompactDynamicIslandDockAndInspector(
                        uiState = uiState,
                        fleetSnapshot = mapFleetSnapshot,
                        longRunningAlerts = longRunningAlerts,
                        isMapTabActive = currentTab == AppDestination.MAP,
                        isLightBasemap = isLightMapVisible,
                        isFollowingSelectedBus = isFollowingSelectedBus,
                        showSourceCount = showSourceCount,
                        maxAvailableHeight = availableHeight,
                        onSelectDestination = { currentTab = it },
                        onUserLocationTap = rememberUserLocationTap(
                            onClick = viewModel::onUserLocationButtonClicked,
                            onPermissionResult = viewModel::onLocationPermissionResult,
                        ),
                        onOpenLinePicker = openLinePicker,
                        onRecenterBus = viewModel::selectVehicle,
                        onCloseBus = clearSelectedVehicle,
                        onSwitchToLine = viewModel::selectLine,
                        onToggleFavoriteStop = viewModel::toggleFavoriteStop,
                        onRefreshStopArrivals = refreshStopArrivals,
                        onFocusArrivalBus = viewModel::focusBusForArrival,
                        onQuickAlertLineClick = setQuickAlert,
                        onOpenLineTimetable = setTimetable,
                        onCloseStop = clearSelectedStop,
                        isLinePickerOpen = isDockLinePickerActive,
                        opensPickerOnStops = opensPickerOnStops,
                        onCloseLinePicker = closeLinePicker,
                        linePickerContent = { startsOnStops, embeddedHeight ->
                            LinePickerHost(
                                viewModel = viewModel,
                                isInitialSetup = false,
                                startsOnStops = startsOnStops,
                                onSelectStop = selectSearchedStop,
                                onDismiss = closeLinePicker,
                                embeddedInDynamicIsland = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(embeddedHeight),
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .hiddenFromTalkBack(isCoveredByScreen && !isDockLinePickerActive)
                            .navigationBarsPadding()
                            .windowInsetsPadding(
                                WindowInsets.displayCutout.union(WindowInsets.navigationBars)
                                    .only(WindowInsetsSides.Horizontal),
                            )
                            .padding(bottom = 8.dp),
                    )
                }

                // Compact Liquid Glass / Expressive Toast Pill:
                // - On wide 2-pane Settings, anchor cleanly at top-end beside the "Impostazioni" header so it never straddles the column split
                // - On compact non-Map screens (Settings), float cleanly under status bar so bottom cards stay unobstructed
                // - On wide map or bottom-clear contexts, anchor cleanly at bottom-center
                if (useNavigationRail && currentTab == AppDestination.WIDGET) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 18.dp, end = 24.dp, start = leftRailClearance + 24.dp),
                    ) { data ->
                        renderToastPill(data.visuals.message)
                    }
                } else if (!useNavigationRail && currentTab != AppDestination.MAP) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 10.dp, start = 20.dp, end = 20.dp),
                    ) { data ->
                        renderToastPill(data.visuals.message)
                    }
                } else if (useNavigationRail) {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(
                                bottom = snackbarBottomPadding,
                                start = if (useNavigationRail) leftRailClearance else 20.dp,
                                end = 20.dp,
                            ),
                    ) { data ->
                        renderToastPill(data.visuals.message)
                    }
                }
            }

            ToBusAppOverlays(
                uiState = uiState,
                viewModel = viewModel,
                showLinePicker = showLinePicker && !isDockLinePickerHost,
                opensPickerOnStops = opensPickerOnStops,
                pendingPinMapPreviewSize = pendingPinMapPreviewSize,
                onDismissPinMapWidget = { pendingPinMapPreviewSize = null },
                showPinStopWidgetConfigurator = showPinStopWidgetConfigurator,
                onDismissPinStopWidget = { showPinStopWidgetConfigurator = false },
                showArrivalAlertsScreen = showArrivalAlertsScreen,
                onDismissArrivalAlertsScreen = { showArrivalAlertsScreen = false },
                quickAlertRequest = quickAlertRequest,
                onDismissQuickAlert = { quickAlertRequest = null },
                timetableRequest = timetableRequest,
                isWideScreen = useNavigationRail,
                onDismissTimetable = { timetableRequest = null },
                onOpenQuickAlertFromTimetable = { quickAlertRequest = it },
                ensureNotificationPermissionThen = ensureNotificationPermissionThen,
                onSelectSearchedStop = selectSearchedStop,
                onCloseLinePicker = closeLinePicker,
                isOnboardingVisible = showOnboarding,
            )

            AnimatedVisibility(
                visible = showOnboarding,
                enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(260, easing = FastOutSlowInEasing)),
                exit = if (isReducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 1.04f, animationSpec = tween(280, easing = FastOutSlowInEasing))
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                ToBusOnboardingScreen(
                    uiState = uiState,
                    onToggleFavoriteLine = { line ->
                        viewModel.toggleFavoriteLine(line, showToast = false, atEnd = true)
                    },
                    onEnsureLineCatalogLoaded = { viewModel.ensureLineCatalogLoaded(force = false) },
                    onMarkOnboardingCompleted = viewModel::markOnboardingCompleted,
                    onFinishOnboarding = {
                        viewModel.completeOnboarding()
                        currentTab = AppDestination.MAP
                        showOnboarding = false
                        if (!viewModel.uiState.value.settings.hasSelectedLine) {
                            viewModel.setLinePickerOpen(true)
                            showLinePicker = true
                        }
                    },
                    onSkipOnboarding = {
                        viewModel.completeOnboarding()
                        showOnboarding = false
                        if (!viewModel.uiState.value.settings.hasSelectedLine) {
                            viewModel.setLinePickerOpen(true)
                            showLinePicker = true
                        }
                    },
                )
            }

            // Non-blocking top banner on reopen right after a real uncaught JVM, native, ANR, or OOM crash
            val activeUnreadCrash = unreadCrash
            AnimatedVisibility(
                visible = activeUnreadCrash != null && !showCrashDiagnosticsDialog,
                enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(220)) + slideInVertically(tween(240)) { -it },
                exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (activeUnreadCrash != null) {
                    PostCrashAlertBanner(
                        record = activeUnreadCrash,
                        onCopy = {
                            val reportText = CrashDiagnosticsStore.formatSingleCrashReport(activeUnreadCrash)
                            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("ToBus Crash Report", reportText))
                            appScope.launch {
                                withContext(Dispatchers.IO) {
                                    CrashDiagnosticsStore.markAllRead(appContext)
                                }
                                snackbarHostState.showSnackbar(
                                    com.tobus.core.tr(
                                        "Report crash copiato negli appunti",
                                        "Crash report copied to clipboard",
                                    ),
                                )
                            }
                        },
                        onOpenDetails = {
                            showCrashDiagnosticsDialog = true
                            appScope.launch(Dispatchers.IO) {
                                CrashDiagnosticsStore.markAllRead(appContext)
                            }
                        },
                        onDismiss = {
                            appScope.launch(Dispatchers.IO) {
                                CrashDiagnosticsStore.markAllRead(appContext)
                            }
                        },
                    )
                }
            }

            if (showCrashDiagnosticsDialog) {
                CrashDiagnosticsDialog(
                    onDismiss = { showCrashDiagnosticsDialog = false },
                )
            }
        }
    }
    }
    }
    }
}
