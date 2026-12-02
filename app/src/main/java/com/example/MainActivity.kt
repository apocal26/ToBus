package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
import com.example.ui.icons.ToBusIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.MapStyle
import com.example.data.model.VehicleFreshness
import com.example.data.network.AppUpdateChecker
import com.example.data.network.AppUpdateDownloader
import com.example.data.network.UpdateInstallState
import com.example.ui.components.LinePickerSheet
import com.example.ui.components.UpdateAvailableDialog
import java.io.File
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.MapOverlayGlassPill
import com.example.ui.glass.glassSpring
import com.example.ui.glass.glassTactileSpring
import com.example.ui.glass.performLightHaptic
import com.example.ui.screens.MapScreen
import com.example.ui.screens.WidgetStudioScreen
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AccentRed
import com.example.ui.theme.GlassSliderBorder
import com.example.ui.theme.GlassSliderBottom
import com.example.ui.theme.GlassSliderMid
import com.example.ui.theme.GlassSliderTop
import com.example.ui.theme.SmokedGlassBorder
import com.example.ui.theme.SmokedGlassFill
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusTheme
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.viewmodel.ToBusViewModel

import com.example.data.model.ArrivalScheduleCalculator
import com.example.data.model.tr
import com.example.notifications.FavoriteAlertNotifier
import com.example.notifications.StopArrivalLiveNotifier
import com.example.ui.components.WidgetLinePickerSheet
import com.example.ui.screens.CompactDynamicIslandDockAndInspector
import com.example.ui.screens.QuickOneShotAlertDialog
import com.example.ui.screens.QuickOneShotAlertRequest
import com.example.ui.screens.StopArrivalAlertsScreen
import com.example.ui.viewmodel.WidgetPreviewSize
import com.example.widget.BusMapWidgetProvider
import com.example.widget.StopArrivalsWidgetProvider

private enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    MAP("map_screen", R.string.tab_map, ToBusIcons.MapRounded, ToBusIcons.MapOutlined),
    WIDGET("widget_studio_screen", R.string.tab_widget, Icons.Rounded.Settings, Icons.Outlined.Settings);

    fun localizedLabel(): String = when (this) {
        MAP -> tr("Mappa", "Map")
        WIDGET -> tr("Impostazioni", "Settings")
    }
}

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
    private val pendingOpenAlertsLine = mutableStateOf<String?>(null)
    private val pendingOpenAlertsSeq = mutableLongStateOf(0L)
    private val pendingOpenWidgetLine = mutableStateOf<String?>(null)
    private val pendingOpenWidgetLineSeq = mutableLongStateOf(0L)
    private val pendingArrivalAlertTarget = mutableStateOf<PendingArrivalAlertDeepLink?>(null)
    private val pendingArrivalAlertSeq = mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeLaunchIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            ToBusApp(
                pendingOpenStopId = pendingOpenStopId.value,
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

    private fun consumeLaunchIntent(intent: Intent?) {
        val stopId = intent?.getStringExtra(StopArrivalsWidgetProvider.EXTRA_OPEN_STOP_ID)?.trim()
        if (!stopId.isNullOrEmpty()) {
            pendingOpenStopId.value = stopId
            intent.removeExtra(StopArrivalsWidgetProvider.EXTRA_OPEN_STOP_ID)
        }
        val openAlerts = intent?.getBooleanExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG, false) == true
        if (openAlerts) {
            pendingOpenAlertsLine.value = intent.getStringExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE)?.trim()
            pendingOpenAlertsSeq.longValue += 1L
            intent.removeExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_DIALOG)
            intent.removeExtra(FavoriteAlertNotifier.EXTRA_OPEN_ALERTS_LINE)
        }
        val widgetLine = intent?.getStringExtra(BusMapWidgetProvider.EXTRA_OPEN_WIDGET_LINE)?.trim()?.uppercase()
        if (!widgetLine.isNullOrEmpty()) {
            pendingOpenWidgetLine.value = widgetLine
            pendingOpenWidgetLineSeq.longValue += 1L
            intent.removeExtra(BusMapWidgetProvider.EXTRA_OPEN_WIDGET_LINE)
        }
        val arrivalLine = intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_LINE)?.trim()?.uppercase()
        val arrivalStopId = intent?.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_ID)?.trim()
        if (!arrivalLine.isNullOrEmpty() && !arrivalStopId.isNullOrEmpty()) {
            pendingArrivalAlertTarget.value = PendingArrivalAlertDeepLink(
                lineCode = arrivalLine,
                stopId = arrivalStopId,
                stopCode = intent.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_CODE)?.trim().orEmpty(),
                stopName = intent.getStringExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_NAME)?.trim().orEmpty(),
                lat = intent.getDoubleExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_LAT, 45.0703),
                lon = intent.getDoubleExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_LON, 7.6869),
                directionId = intent.getIntExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_DIR, 0),
            )
            pendingArrivalAlertSeq.longValue += 1L
            intent.removeExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_LINE)
            intent.removeExtra(StopArrivalLiveNotifier.EXTRA_OPEN_ARRIVAL_STOP_ID)
        }
    }
}

@Composable
private fun ToBusApp(
    viewModel: ToBusViewModel = viewModel(),
    pendingOpenStopId: String? = null,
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContext = LocalContext.current
    // Observe device configuration so system language changes trigger immediate recomposition
    @Suppress("UNUSED_VARIABLE")
    val currentConfig = androidx.compose.ui.platform.LocalConfiguration.current
    var isForegroundActive by remember { mutableStateOf(true) }
    var currentTab by rememberSaveable { mutableStateOf(AppDestination.MAP) }
    var showLinePicker by rememberSaveable {
        mutableStateOf(!uiState.settings.hasSelectedLine && pendingOpenWidgetLine.isNullOrBlank())
    }
    var pendingPinMapPreviewSize by remember { mutableStateOf<WidgetPreviewSize?>(null) }
    var showArrivalAlertsScreen by rememberSaveable { mutableStateOf(false) }
    var isFollowingSelectedBus by remember { mutableStateOf(false) }
    var quickAlertRequest by remember { mutableStateOf<QuickOneShotAlertRequest?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var openAlertsRequestSeq by rememberSaveable { mutableLongStateOf(0L) }
    val snackbarHostState = remember { SnackbarHostState() }
    val rootView = LocalView.current

    LaunchedEffect(uiState.selectedStop?.stopId) {
        if (quickAlertRequest != null &&
            !quickAlertRequest?.stop?.stopId.equals(uiState.selectedStop?.stopId, ignoreCase = true)
        ) {
            quickAlertRequest = null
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

    LaunchedEffect(pendingOpenStopId) {
        val targetStopId = pendingOpenStopId ?: return@LaunchedEffect
        currentTab = AppDestination.MAP
        showLinePicker = false
        viewModel.openFavoriteStopById(targetStopId)
        onConsumedOpenStopId()
    }

    LaunchedEffect(pendingOpenAlertsSeq) {
        if (pendingOpenAlertsSeq <= 0L) return@LaunchedEffect
        currentTab = AppDestination.MAP
        showLinePicker = false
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
            showLinePicker = false
            pendingPinMapPreviewSize = null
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
            showLinePicker = false
            pendingPinMapPreviewSize = null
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
                    viewModel.setForegroundActive(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setForegroundActive(false)
        }
    }

    BackHandler(enabled = currentTab != AppDestination.MAP) {
        currentTab = AppDestination.MAP
    }

    LaunchedEffect(currentTab) {
        viewModel.setStudioTabActive(currentTab == AppDestination.WIDGET)
    }

    LaunchedEffect(showLinePicker) {
        viewModel.setLinePickerOpen(showLinePicker)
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
        performLightHaptic(
            rootView,
            if (isWarningToast) LightHapticKind.ALERT_NOTICE else LightHapticKind.TAP_SOFT,
        )
        snackbarHostState.showSnackbar(message)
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

    val isLightMapVisible = currentTab == AppDestination.MAP && !uiState.settings.mapStyle.isDark && !showLinePicker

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
    val needsBlockingLoadOverlay = uiState.settings.hasSelectedLine &&
        (isRoutePending || isFeedPending || !isMapStyleReady)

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
        !showLinePicker
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(activity, isLightMapVisible) {
        activity?.enableEdgeToEdge(
            statusBarStyle = if (isLightMapVisible) {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            },
            navigationBarStyle = if (isLightMapVisible) {
                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
            } else {
                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            },
        )
    }

    val openLinePicker = remember(viewModel, rootView) {
        {
            performLightHaptic(rootView, LightHapticKind.SHEET_OPEN)
            viewModel.setLinePickerOpen(true)
            showLinePicker = true
        }
    }
    val closeLinePicker = remember(viewModel, rootView) {
        {
            performLightHaptic(rootView, LightHapticKind.SHEET_CLOSE)
            showLinePicker = false
            viewModel.setLinePickerOpen(false)
        }
    }
    val refreshLive = remember(viewModel) { { viewModel.refreshLiveData() } }
    val refreshStopArrivals = remember(viewModel) { { viewModel.refreshSelectedStopArrivals(silent = false) } }
    val ensureWidgetPreviewRendered = remember(viewModel) { { viewModel.regenerateWidgetPreview(force = true) } }
    val selectSearchedStop = remember(viewModel) {
        { entry: com.example.data.model.StopSearchEntry ->
            currentTab = AppDestination.MAP
            viewModel.openSearchedStop(entry)
        }
    }

    ToBusTheme(palette = uiState.settings.routeColorPalette) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Pure #FF000000 root + Dynamic Elliptical Ambient Glow Shader (smooth crossfade when entering Settings)
        AnimatedVisibility(
            visible = currentTab != AppDestination.MAP,
            enter = fadeIn(animationSpec = tween(durationMillis = 280)),
            exit = fadeOut(animationSpec = tween(durationMillis = 220)),
        ) {
            AmbientGlowBackground(accentColor = ambientAccent)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 680.dp
            val availableHeight = maxHeight
            val isInspectingMapPopup = currentTab == AppDestination.MAP &&
                (uiState.selectedVehicle != null || uiState.selectedStop != null)
            val bottomClearance by animateDpAsState(
                targetValue = if (useNavigationRail || isInspectingMapPopup) 0.dp else 86.dp,
                animationSpec = tween(durationMillis = 220),
                label = "bottom_bar_clearance",
            )
            val snackbarBottomPadding by animateDpAsState(
                targetValue = when {
                    useNavigationRail -> 74.dp
                    currentTab == AppDestination.MAP -> 146.dp
                    else -> 88.dp
                },
                animationSpec = tween(durationMillis = 220),
                label = "snackbar_bottom_padding",
            )
            val leftRailClearance = if (useNavigationRail) 112.dp else 0.dp

            val toastAtTop = !useNavigationRail && isInspectingMapPopup
            val renderToastPill: @Composable (String) -> Unit = { message ->
                val popAnim = remember(message) { Animatable(0f) }
                LaunchedEffect(message) {
                    popAnim.snapTo(0f)
                    popAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.66f, stiffness = 540f),
                    )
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

            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = currentTab,
                    transitionSpec = {
                        if (targetState == AppDestination.WIDGET) {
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
                    label = "app_tab_transition",
                ) { destination ->
                    when (destination) {
                        AppDestination.MAP -> MapScreen(
                            uiState = uiState,
                            pollProgressFlow = viewModel.pollProgress,
                            isForegroundActive = isForegroundActive && !showLinePicker,
                            isWideScreen = useNavigationRail,
                            maxViewportHeight = availableHeight,
                            showStartupOverlay = showStartupGlassOverlay,
                            isMapReady = isMapStyleReady,
                            bottomNavClearance = bottomClearance,
                            onCameraChange = viewModel::updateCamera,
                            onViewportSizeChange = viewModel::updateViewportSize,
                            onCameraFlyConsumed = viewModel::consumeCameraFlyRequest,
                            onMapReadyChanged = { isMapStyleReady = it },
                            onOpenLinePicker = openLinePicker,
                            onRefresh = refreshLive,
                            onUserLocationClick = viewModel::onUserLocationButtonClicked,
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
                            onBusFollowStateChange = { isFollowingSelectedBus = it },
                            onOpenQuickAlert = { quickAlertRequest = it },
                            topToastSlot = if (toastAtTop) {
                                {
                                    SnackbarHost(hostState = snackbarHostState) { data ->
                                        renderToastPill(data.visuals.message)
                                    }
                                }
                            } else {
                                null
                            },
                        )

                        AppDestination.WIDGET -> WidgetStudioScreen(
                            uiState = uiState,
                            bottomNavClearance = bottomClearance,
                            leftRailClearance = leftRailClearance,
                            onOpenLinePicker = openLinePicker,
                            onSelectMapStyle = viewModel::setMapStyle,
                            onSelectCameraMode = viewModel::setCameraMode,
                            onSelectWidgetFramingRadius = viewModel::setWidgetFramingRadius,
                            onSelectWidgetDirectionFilter = viewModel::setWidgetDirectionFilter,
                            onSelectWidgetAnchorStopId = viewModel::setWidgetAnchorStopId,
                            onCaptureCurrentMapArea = viewModel::saveCurrentMapAsWidgetArea,
                            onToggleVehicleLabels = viewModel::setShowVehicleLabels,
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
                            onClearAppCaches = viewModel::clearAppCaches,
                            onDebugStateChanged = viewModel::syncOutageStateFromRepository,
                            onRequestPinMapWidget = { previewSize ->
                                viewModel.ensureLineCatalogLoaded(force = false)
                                pendingPinMapPreviewSize = previewSize
                            },
                            onOpenArrivalAlerts = {
                                viewModel.ensureLineCatalogLoaded(force = false)
                                showArrivalAlertsScreen = true
                            },
                        )
                    }
                }

                // Floating Smoked Glass Navigation Rail over full-bleed content on Tablet / Foldable
                if (useNavigationRail) {
                    GlassNavigationRail(
                        selected = currentTab,
                        onSelect = { currentTab = it },
                        isLightMapVisible = isLightMapVisible,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                } else {
                    // Unified Dynamic Island Morphing Pill <-> Map Pop-up Dock on Smartphone
                    CompactDynamicIslandDockAndInspector(
                        uiState = uiState,
                        isMapTabActive = currentTab == AppDestination.MAP,
                        isLightBasemap = isLightMapVisible,
                        isFollowingSelectedBus = isFollowingSelectedBus,
                        maxAvailableHeight = availableHeight,
                        onRecenterBus = viewModel::selectVehicle,
                        onCloseBus = { viewModel.selectVehicle(null) },
                        onSwitchToLine = viewModel::selectLine,
                        onToggleFavoriteStop = viewModel::toggleFavoriteStop,
                        onRefreshStopArrivals = refreshStopArrivals,
                        onFocusArrivalBus = viewModel::focusBusForArrival,
                        onQuickAlertLineClick = { quickAlertRequest = it },
                        onCloseStop = { viewModel.selectStop(null) },
                        dockContent = { isDockInteractive ->
                            FloatingGlassBottomBarContent(
                                selected = currentTab,
                                onSelect = { currentTab = it },
                                enabled = isDockInteractive,
                            )
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 14.dp),
                    )
                }

                // Compact Liquid Glass Toast Pill when anchored at bottom (Settings or Map with no inspector open)
                if (!toastAtTop) {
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
        }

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
                onSelectStop = selectSearchedStop,
                onDismiss = closeLinePicker,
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
                        pendingPinMapPreviewSize = null
                        BusMapWidgetProvider.requestPinWidget(
                            context = appContext,
                            square = pinSize.isSquare,
                            config = chosenConfig,
                        )
                    },
                    onDismiss = { pendingPinMapPreviewSize = null },
                )
            }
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
                onDismiss = { showArrivalAlertsScreen = false },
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
                onStartOneShot = { startNow, startMinuteOfDay, leadMinutes ->
                    ensureNotificationPermissionThen {
                        viewModel.createQuickOneShotAlert(
                            stop = req.stop,
                            lineCode = req.lineCode,
                            headsign = req.headsign,
                            startNow = startNow,
                            startMinuteOfDay = startMinuteOfDay,
                            leadMinutes = leadMinutes,
                        )
                    }
                },
                onCancelExisting = viewModel::cancelQuickOneShotAlert,
                onDismiss = { quickAlertRequest = null },
            )
        }
    }
    }
}

@Composable
private fun LinePickerHost(
    viewModel: ToBusViewModel,
    isInitialSetup: Boolean,
    onSelectStop: (com.example.data.model.StopSearchEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState by viewModel.linePickerState.collectAsStateWithLifecycle()
    LinePickerSheet(
        selectedLine = pickerState.selectedLine,
        activeLines = pickerState.activeLines,
        favoriteLines = pickerState.favoriteLines,
        stopSearchResults = pickerState.stopSearchResults,
        isLoadingStopIndex = pickerState.isLoadingStopIndex,
        isLoadingLines = pickerState.isLoadingLines,
        lineCatalogError = pickerState.lineCatalogError,
        userLocation = pickerState.userLocation,
        onSelectLine = viewModel::selectLine,
        onToggleFavoriteLine = viewModel::toggleFavoriteLine,
        onSearchStops = viewModel::searchStops,
        onSelectStop = onSelectStop,
        onRetryLoadLines = { viewModel.ensureLineCatalogLoaded(force = true) },
        onDismiss = onDismiss,
        isInitialSetup = isInitialSetup,
    )
}

@Composable
private fun WidgetLinePickerHost(
    viewModel: ToBusViewModel,
    previewSize: WidgetPreviewSize,
    favoriteStops: List<com.example.data.model.FavoriteStop>,
    defaultSettings: com.example.data.model.UserWidgetSettings,
    onConfirmConfig: (com.example.data.model.WidgetMapConfig) -> Unit,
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

private val NavSliderShape = RoundedCornerShape(999.dp)
private val NavRailShape = RoundedCornerShape(28.dp)
private val NavRailSliderShape = RoundedCornerShape(20.dp)
private val NavSliderBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val NavGlassRimBrush = com.example.ui.glass.liquidGlassRimBrush(
    topAlpha = 0.45f,
    midAlpha = 0.16f,
    bottomAlpha = 0.25f,
)

@Composable
private fun FloatingGlassBottomBarContent(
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
            .width(284.dp)
            .height(60.dp)
            .padding(5.dp),
    ) {
        val slotW = maxWidth / entries.size
        val indicatorX by animateDpAsState(
            targetValue = slotW * selectedIdx,
            animationSpec = glassSpring(),
            label = "bottom_nav_slider_x",
        )

        // Sliding Glass Pill with vertical reflection & active theme accent border
        Box(
            modifier = Modifier
                .offset(x = indicatorX)
                .width(slotW)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            primaryAccent.copy(alpha = 0.22f),
                            GlassSliderMid,
                            GlassSliderBottom,
                        ),
                    ),
                    NavSliderShape,
                )
                .border(1.5.dp, primaryAccent.copy(alpha = 0.58f), NavSliderShape),
        )

        val view = LocalView.current
        Row(modifier = Modifier.fillMaxSize()) {
            entries.forEach { dest ->
                val isSelected = dest == selected
                val label = dest.localizedLabel()
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val itemScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.93f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = glassTactileSpring(),
                    label = "bottom_nav_item_scale",
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = itemScale
                            scaleY = itemScale
                        }
                        .testTag("nav_${dest.route}")
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            enabled = enabled,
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
                        contentDescription = label,
                        tint = if (isSelected) primaryAccent else TextSubtitle,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = label,
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        color = if (isSelected) TextPrimary else TextSubtitle,
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassNavigationRail(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    isLightMapVisible: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val entries = AppDestination.entries
    val selectedIdx = entries.indexOf(selected).coerceAtLeast(0)
    val itemHeight = 62.dp
    val itemSpacing = 8.dp
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val indicatorY by animateDpAsState(
        targetValue = (itemHeight + itemSpacing) * selectedIdx,
        animationSpec = glassSpring(),
        label = "rail_slider_y",
    )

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
            color = if (isLightMapVisible) com.example.ui.theme.OverlayPillLightMapFill else SmokedGlassFill,
            border = BorderStroke(1.2.dp, NavGlassRimBrush),
        ) {
            Box(modifier = Modifier.padding(8.dp)) {
                Box(
                    modifier = Modifier
                        .offset(y = indicatorY)
                        .fillMaxWidth()
                        .height(itemHeight)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    primaryAccent.copy(alpha = 0.22f),
                                    GlassSliderMid,
                                    GlassSliderBottom,
                                ),
                            ),
                            NavRailSliderShape,
                        )
                        .border(1.5.dp, primaryAccent.copy(alpha = 0.58f), NavRailSliderShape),
                )

                Column(verticalArrangement = Arrangement.spacedBy(itemSpacing)) {
                    entries.forEach { dest ->
                        val isSelected = dest == selected
                        val label = dest.localizedLabel()
                        val interaction = remember { MutableInteractionSource() }
                        val pressed by interaction.collectIsPressedAsState()
                        val itemScale by animateFloatAsState(
                            targetValue = when {
                                pressed -> 0.93f
                                isSelected -> 1.03f
                                else -> 1f
                            },
                            animationSpec = glassTactileSpring(),
                            label = "rail_nav_item_scale",
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeight)
                                .graphicsLayer {
                                    scaleX = itemScale
                                    scaleY = itemScale
                                }
                                .testTag("nav_rail_${dest.route}")
                                .clickable(
                                    interactionSource = interaction,
                                    indication = null,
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
                                contentDescription = label,
                                tint = if (isSelected) primaryAccent else TextSubtitle,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) TextPrimary else TextSubtitle,
                            )
                        }
                    }
                }
            }
        }
    }
}
