package com.tobus.ui.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import com.tobus.R
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.ui.debug.BugReportDialog
import com.tobus.ui.debug.HiddenDebugMenuDialog
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSettingsHeroHeader
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.foundation.HeroEntranceText
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassRim
import com.tobus.ui.foundation.performEasterEggTensionHaptic
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performOverscrollBreakBurstHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.onboarding.SettingsPassEasterEggOverlay
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.WidgetPreviewSize
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.FavoriteAlertsWidgetPreviewCard
import com.tobus.ui.widgetconfig.MapLiveWidgetPreviewCard
import com.tobus.ui.widgetconfig.StopsLiveWidgetPreviewCard
import com.tobus.ui.widgetconfig.rememberWidgetPreviewWallpaperBrush
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import java.util.Date
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal const val MAX_SAVED_BACKUP_JSON_BYTES = 100 * 1024

// Android caps saved instance state; drop oversized JSON rather than risking TransactionTooLargeException.
internal val PendingImportBackupSaver = Saver<ToBusConfigBackup?, String>(
    save = { backup ->
        backup?.let {
            runCatching {
                ToBusConfigBackupCodec.encodeToJson(
                    settings = it.settings,
                    favoriteStops = it.favoriteStops,
                    favoriteLines = it.favoriteLines,
                    stopArrivalAlertRules = it.stopArrivalAlertRules,
                    nowMillis = it.exportedAtMillis,
                    appVersion = it.appVersion,
                )
            }.getOrNull()?.takeIf { json ->
                json.toByteArray(Charsets.UTF_8).size <= MAX_SAVED_BACKUP_JSON_BYTES
            }
        }
    },
    restore = { savedJson ->
        runCatching {
            ToBusConfigBackupCodec.parseFromJson(savedJson).getOrNull()
        }.getOrNull()
    },
)

/** Ordered item keys shared by compact (1-col, offset +1 for header) and wide (2-col) Settings lists. */
internal val SETTINGS_SECTION_KEYS: List<String> = listOf(
    "settings_section_line_favorites",
    "settings_section_notifications",
    "settings_section_appearance",
    "settings_section_map",
    "settings_section_widgets",
    "settings_section_advanced",
    "settings_section_backup_support",
    "settings_credits_footer",
)

internal fun settingsTargetIndexForSection(sectionKey: String?, isWideScreen: Boolean): Int? {
    val sectionIdx = sectionKey?.let { SETTINGS_SECTION_KEYS.indexOf(it) }?.takeIf { it >= 0 } ?: return null
    if (sectionIdx == 0) return 0
    return if (isWideScreen) sectionIdx else sectionIdx + 1
}

@Composable
fun SettingsScreen(
    uiState: ToBusUiState,
    bottomNavClearance: Dp,
    leftRailClearance: Dp = 0.dp,
    onOpenLinePicker: () -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit = {},
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit = {},
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleNearbyVehicles: (Boolean) -> Unit = {},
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
    var showWidgetPage by rememberSaveable { mutableStateOf(false) }
    var pendingImportBackup by rememberSaveable(stateSaver = PendingImportBackupSaver) {
        mutableStateOf<ToBusConfigBackup?>(null)
    }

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
        modifier = modifier.fillMaxSize(),
    ) {
        val isWideScreen = (maxWidth - leftRailClearance) >= 680.dp && maxHeight >= 480.dp
        val density = LocalDensity.current
        val view = LocalView.current
        val pullScope = rememberCoroutineScope()
        val isReducedMotion = LocalToBusReducedMotion.current
        // Smooth, deliberate pull-to-open physics (~1.45s total crescendo):
        // - Active list scrolling locks out the easter egg for that swipe (zero accidental opens).
        // - Dragging past the bottom climbs steadily with progressive elastic resistance (never double-counted).
        // - Holding finger taut past 45% smoothly takes over only when drag pauses, building tension to 100%.
        val rawBreakThresholdPx = remember(density) { with(density) { 260.dp.toPx() } }
        val maxVisualPullPx = remember(density) { with(density) { 114.dp.toPx() } }
        val minPullDurationMs = 1_350L
        val scrollLockoutThresholdPx = remember(density) { with(density) { 20.dp.toPx() } }
        var rawPullPx by remember { mutableFloatStateOf(0f) }
        var bottomPullPx by remember { mutableFloatStateOf(0f) }
        var lastCreakBucket by remember { mutableIntStateOf(0) }
        var tensionShakeX by remember { mutableFloatStateOf(0f) }
        var pullReleasedOrBroken by remember { mutableStateOf(false) }
        var gestureWasScrollingList by remember { mutableStateOf(false) }
        var swipeScrolledPx by remember { mutableFloatStateOf(0f) }
        var isHoldingPull by remember { mutableStateOf(false) }
        var isFingerDown by remember { mutableStateOf(false) }
        var pullStartUptimeMs by remember { mutableStateOf(0L) }
        var lastPostScrollUptimeMs by remember { mutableStateOf(0L) }
        var snapBackJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

        val pullProgress = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
        val isStrainingHard = pullProgress >= 0.45f && isHoldingPull && isFingerDown && !showPassEasterEgg

        fun updateVisualPull(nextRaw: Float) {
            rawPullPx = nextRaw.coerceIn(0f, rawBreakThresholdPx)
            bottomPullPx = maxVisualPullPx * (1f - exp(-rawPullPx / (rawBreakThresholdPx * 0.56f)))
        }

        fun launchSnapBack(fromRaw: Float, playReboundHaptic: Boolean) {
            snapBackJob?.cancel()
            val p = (fromRaw / rawBreakThresholdPx).coerceIn(0f, 1f)
            if (playReboundHaptic && p >= 0.14f) {
                performRubberSnapBackHaptic(view, p.coerceIn(0.20f, 0.95f))
            }
            if (isReducedMotion || fromRaw <= 1f) {
                rawPullPx = 0f
                bottomPullPx = 0f
                snapBackJob = null
            } else {
                snapBackJob = pullScope.launch {
                    val anim = Animatable(fromRaw)
                    anim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.58f, stiffness = 360f),
                    ) {
                        updateVisualPull(value)
                    }
                    rawPullPx = 0f
                    bottomPullPx = 0f
                }
            }
        }

        fun triggerBreakthrough() {
            snapBackJob?.cancel()
            snapBackJob = null
            pullReleasedOrBroken = true
            isHoldingPull = false
            gestureWasScrollingList = false
            swipeScrolledPx = 0f
            tensionShakeX = 0f
            lastCreakBucket = 0
            pullStartUptimeMs = 0L
            lastPostScrollUptimeMs = 0L
            performOverscrollBreakBurstHaptic(view)
            showPassEasterEgg = true
            // Keep the stretched offset steady while the overlay backdrop fades in so Settings
            // never visibly snaps backward behind the opening transition.
            pullScope.launch {
                delay(240L)
                rawPullPx = 0f
                bottomPullPx = 0f
            }
        }

        fun releaseActivePull() {
            val currentRaw = rawPullPx
            val heldMs = if (pullStartUptimeMs > 0L) {
                android.os.SystemClock.uptimeMillis() - pullStartUptimeMs
            } else {
                0L
            }
            val shouldCheckBreak = isHoldingPull && !pullReleasedOrBroken && !showPassEasterEgg
            isHoldingPull = false
            gestureWasScrollingList = false
            swipeScrolledPx = 0f
            tensionShakeX = 0f
            pullStartUptimeMs = 0L
            lastPostScrollUptimeMs = 0L
            lastCreakBucket = 0
            if (shouldCheckBreak && currentRaw > 0f) {
                val p = (currentRaw / rawBreakThresholdPx).coerceIn(0f, 1f)
                if (p >= 0.96f && heldMs >= minPullDurationMs) {
                    triggerBreakthrough()
                } else {
                    launchSnapBack(currentRaw, playReboundHaptic = true)
                }
            } else if (!showPassEasterEgg && currentRaw > 0f && snapBackJob?.isActive != true) {
                launchSnapBack(currentRaw, playReboundHaptic = false)
            }
        }

        val fingerTrackerModifier = Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val anyPressed = event.changes.any { it.pressed }
                    if (anyPressed && !isFingerDown) {
                        isFingerDown = true
                        gestureWasScrollingList = false
                        swipeScrolledPx = 0f
                        pullReleasedOrBroken = false
                    } else if (!anyPressed && isFingerDown) {
                        isFingerDown = false
                        releaseActivePull()
                    }
                }
            }
        }

        // Escalating HD vibration rumble & visual tremor tightening smoothly right up to detonation.
        // Hold-creep only advances rawPullPx when the user pauses dragging (>90ms stationary), so
        // dragging + holding NEVER double-count or rocket past the suspense stages.
        LaunchedEffect(isStrainingHard, isReducedMotion) {
            if (!isStrainingHard) {
                tensionShakeX = 0f
                return@LaunchedEffect
            }
            var step = 0
            while (rawPullPx > 0f && isHoldingPull && isFingerDown && !showPassEasterEgg && !pullReleasedOrBroken) {
                val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                if (p < 0.45f) break
                val strain = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                val nowBefore = android.os.SystemClock.uptimeMillis()
                val isStationaryHold = lastPostScrollUptimeMs > 0L && (nowBefore - lastPostScrollUptimeMs) >= 90L
                if (isStationaryHold || p >= 0.72f) {
                    performEasterEggTensionHaptic(view, p)
                }
                if (!isReducedMotion) {
                    val ampPx = with(density) { (1.0f + strain * strain * 5.6f).dp.toPx() }
                    tensionShakeX = sin(step * 2.35f) * ampPx
                }
                step++
                val delayMs = (128L - (strain * 76f).toLong()).coerceIn(52L, 128L)
                delay(delayMs)
                if (!isHoldingPull || !isFingerDown || showPassEasterEgg || pullReleasedOrBroken) break
                val nowAfter = android.os.SystemClock.uptimeMillis()
                val heldMs = nowAfter - pullStartUptimeMs
                val stationaryNow = lastPostScrollUptimeMs > 0L && (nowAfter - lastPostScrollUptimeMs) >= 90L
                if (stationaryNow && pullProgress >= 0.45f) {
                    // Steady hold-charge rate (~1.55s across full range) when user holds finger taut
                    val creep = rawBreakThresholdPx * (delayMs / 1_550f)
                    updateVisualPull(rawPullPx + creep)
                }
                if (rawPullPx >= rawBreakThresholdPx && heldMs >= minPullDurationMs) {
                    triggerBreakthrough()
                    break
                }
            }
            tensionShakeX = 0f
        }

        fun makeBottomPullConnection(canScrollForwardProvider: () -> Boolean): NestedScrollConnection =
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput) {
                        if (available.y > 0f && rawPullPx > 0f) {
                            snapBackJob?.cancel()
                            snapBackJob = null
                            val consumed = available.y.coerceAtMost(rawPullPx)
                            updateVisualPull(rawPullPx - consumed)
                            val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                            lastCreakBucket = (p.pow(1.42f) * 18f).toInt()
                            if (rawPullPx <= 1f) {
                                tensionShakeX = 0f
                                isHoldingPull = false
                                pullStartUptimeMs = 0L
                                lastPostScrollUptimeMs = 0L
                                pullReleasedOrBroken = false
                            }
                            return Offset(0f, consumed)
                        }
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source != NestedScrollSource.UserInput) return Offset.Zero
                    val now = android.os.SystemClock.uptimeMillis()
                    val dtMs = if (lastPostScrollUptimeMs > 0L) {
                        (now - lastPostScrollUptimeMs).coerceIn(6L, 32L)
                    } else {
                        16L
                    }

                    // If this swipe actually scrolled the settings list meaningfully, lock out the
                    // easter egg for the rest of this swipe so fast scrolling never triggers it.
                    if (kotlin.math.abs(consumed.y) > 0.5f && rawPullPx <= 0f) {
                        swipeScrolledPx += kotlin.math.abs(consumed.y)
                        if (swipeScrolledPx >= scrollLockoutThresholdPx) {
                            gestureWasScrollingList = true
                        }
                        return Offset.Zero
                    }

                    if (available.y < 0f &&
                        !canScrollForwardProvider() &&
                        !gestureWasScrollingList &&
                        !showPassEasterEgg &&
                        !pullReleasedOrBroken
                    ) {
                        snapBackJob?.cancel()
                        snapBackJob = null
                        if (rawPullPx <= 0f || pullStartUptimeMs == 0L) {
                            pullStartUptimeMs = now
                        }
                        lastPostScrollUptimeMs = now
                        isHoldingPull = true
                        // Controlled hydraulic rate limit + progressive elastic heaviness:
                        // easy initial reveal -> noticeably heavier & more suspenseful near 100%.
                        val currentProgress = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                        val resistanceFactor = (1f - currentProgress * 0.42f).coerceIn(0.54f, 1f)
                        val maxGainPerFrame = rawBreakThresholdPx * (dtMs / minPullDurationMs.toFloat())
                        val dampedDelta = (-available.y * resistanceFactor).coerceAtMost(maxGainPerFrame)
                        updateVisualPull(rawPullPx + dampedDelta)
                        val p = (rawPullPx / rawBreakThresholdPx).coerceIn(0f, 1f)
                        val heldMs = now - pullStartUptimeMs
                        if (p >= 1f && heldMs >= minPullDurationMs) {
                            triggerBreakthrough()
                            return Offset(0f, available.y)
                        }
                        // Escalating HD notches spaced tighter & weightier as charge approaches 100%
                        val bucket = (p.pow(1.42f) * 18f).toInt()
                        if (bucket > lastCreakBucket && p >= 0.06f) {
                            lastCreakBucket = bucket
                            performEasterEggTensionHaptic(view, p)
                            if (!isReducedMotion && p >= 0.34f) {
                                val joltPx = with(density) { ((p - 0.30f) * 5.0f).dp.toPx() }
                                tensionShakeX = if (bucket % 2 == 0) joltPx else -joltPx
                            }
                        }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    val hadPull = rawPullPx > 0f
                    releaseActivePull()
                    return if (hadPull) available else Velocity.Zero
                }
            }

        LaunchedEffect(showPassEasterEgg) {
            if (!showPassEasterEgg) {
                snapBackJob?.cancel()
                snapBackJob = null
                pullReleasedOrBroken = false
                isHoldingPull = false
                gestureWasScrollingList = false
                swipeScrolledPx = 0f
                rawPullPx = 0f
                bottomPullPx = 0f
                pullStartUptimeMs = 0L
                lastPostScrollUptimeMs = 0L
                lastCreakBucket = 0
                tensionShakeX = 0f
            }
        }

        val wideLeftState = rememberLazyListState()
        val compactListState = rememberLazyListState()
        var lastVisibleSectionKey by rememberSaveable { mutableStateOf<String?>(null) }
        var previousIsWideScreen by rememberSaveable { mutableStateOf(isWideScreen) }
        val activeListState = if (isWideScreen) wideLeftState else compactListState
        LaunchedEffect(isWideScreen) {
            if (previousIsWideScreen != isWideScreen) {
                val targetKey = lastVisibleSectionKey
                previousIsWideScreen = isWideScreen
                settingsTargetIndexForSection(targetKey, isWideScreen)?.let { targetIdx ->
                    activeListState.scrollToItem(targetIdx)
                }
            }
            snapshotFlow {
                activeListState.layoutInfo.visibleItemsInfo
                    .mapNotNull { it.key as? String }
                    .firstOrNull { it in SETTINGS_SECTION_KEYS }
            }.distinctUntilChanged().collect { key ->
                lastVisibleSectionKey = key
            }
        }

        if (isWideScreen) {
            val wideRightState = rememberLazyListState()
            val widePullConnection = remember(wideLeftState, rawBreakThresholdPx, maxVisualPullPx, isReducedMotion) {
                makeBottomPullConnection { wideLeftState.canScrollForward }
            }
            // Tablet / Landscape 2-pane Glass Settings: full-width header, Settings on left, Widget Preview on right
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                    )
                    .padding(start = leftRailClearance + 24.dp, end = 24.dp, top = statusBarTop + 16.dp),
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
                            .then(fingerTrackerModifier)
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
                            onToggleNearbyVehicles = onToggleNearbyVehicles,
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
            val phoneShowcaseContent: @Composable () -> Unit = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LiveWidgetShowcaseBand(
                        uiState = uiState,
                        onSelectPreviewSize = onSelectPreviewSize,
                        onRefreshPreview = onSyncWidgetNow,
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
            BackHandler(enabled = showWidgetPage) { showWidgetPage = false }
            val compactPadding = PaddingValues(
                    start = leftRailClearance + 16.dp,
                    end = 16.dp,
                    top = statusBarTop + 12.dp,
                    bottom = bottomNavClearance + navBarBottom + 28.dp,
                )
            val slidePx = with(density) { 48.dp.roundToPx() }
            AnimatedContent(
                targetState = showWidgetPage,
                transitionSpec = {
                    if (isReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        // The page comes from the side its arrow points to, and goes back there
                        val from = if (targetState) slidePx else -slidePx
                        (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 440f)) { from })
                            .togetherWith(fadeOut(tween(110)) + slideOutHorizontally(tween(160)) { -from })
                    }
                },
                label = "settings_widget_page",
            ) { isWidgetPage ->
                if (isWidgetPage) {
                    WidgetSettingsPage(
                        contentPadding = compactPadding,
                        onBack = { showWidgetPage = false },
                        preview = phoneShowcaseContent,
                        options = {
                            HomeWidgetsSettingsSection(
                                uiState = uiState,
                                onToggleRouteInWidget = onToggleRouteInWidget,
                                onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                                onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                                onSelectRefreshInterval = onSelectRefreshInterval,
                                title = tr("CONTENUTO", "CONTENT"),
                            )
                        },
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                        ),
                    )
                } else {
                    LazyColumn(
                        state = compactListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(
                                WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                            )
                            .then(fingerTrackerModifier)
                            .nestedScroll(compactPullConnection)
                            .graphicsLayer {
                                translationY = -bottomPullPx * 0.52f
                                translationX = tensionShakeX * 0.25f
                            }
                            .testTag("widget_studio_scroll_list"),
                        contentPadding = compactPadding,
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
                            onToggleNearbyVehicles = onToggleNearbyVehicles,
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
                            onOpenWidgetSettings = { showWidgetPage = true },
                        )
                    }
                }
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
            val isDarkSurface = ToBusThemeTokens.isDarkSurface
            val colorScheme = MaterialTheme.colorScheme
            val primaryAccent = ToBusThemeTokens.primaryAccent
            val warmGold = if (isExpressive && !isDarkSurface) Color(0xFFB4690E) else Color(0xFFF6C453)
            val isCharging = progress >= 0.56f
            val isNearExplosion = progress >= 0.82f
            val activeAccent = if (isNearExplosion) warmGold else primaryAccent
            val peekLabel = when {
                isNearExplosion -> tr("Quasi…", "Almost…")
                isCharging -> tr("Ancora un po'…", "A little more…")
                progress >= 0.28f -> tr("…o forse sì?", "…or maybe?")
                else -> tr("Qui non c'è altro…", "Nothing else here…")
            }

            // Soft rising energy aura along the bottom edge as charge intensifies
            if (progress > 0.16f) {
                val auraAlpha = (((progress - 0.16f) / 0.84f) * (if (isExpressive && !isDarkSurface) 0.24f else 0.34f))
                    .coerceIn(0f, 0.36f)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(140.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    activeAccent.copy(alpha = auraAlpha * 0.42f),
                                    activeAccent.copy(alpha = auraAlpha),
                                ),
                            ),
                        ),
                )
            }

            val pillScale = 0.92f + 0.15f * progress + (if (isNearExplosion) 0.03f else 0f)
            val pillBg = if (isExpressive) {
                colorScheme.surfaceContainerHigh.copy(alpha = 0.97f)
            } else {
                Color(0xEE101726)
            }
            val pillTextColor = when {
                isNearExplosion -> activeAccent
                isExpressive -> colorScheme.onSurface
                else -> TextPrimary
            }
            val pillIconTint = when {
                progress >= 0.34f -> activeAccent
                isExpressive -> colorScheme.onSurfaceVariant
                else -> TextSubtitle
            }
            val pillShape = RoundedCornerShape(999.dp)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = leftRailClearance, bottom = bottomNavClearance + navBarBottom + 14.dp)
                    .graphicsLayer {
                        alpha = (progress * 3.2f).coerceIn(0f, 1f)
                        translationX = tensionShakeX
                        translationY = (1f - (progress * 2.2f).coerceIn(0f, 1f)) * 18f -
                            (if (isNearExplosion) 4f else 0f)
                        scaleX = pillScale
                        scaleY = pillScale
                    }
                    .clip(pillShape)
                    .background(color = pillBg, shape = pillShape)
                    .drawBehind {
                        // Liquid charge gauge sweeping smoothly across the pill as tension climbs
                        val fillWidth = (size.width * progress).coerceIn(0f, size.width)
                        if (fillWidth > 1f) {
                            val fillAlpha = when {
                                isNearExplosion -> if (isExpressive && !isDarkSurface) 0.22f else 0.28f
                                isCharging -> if (isExpressive && !isDarkSurface) 0.16f else 0.22f
                                else -> if (isExpressive && !isDarkSurface) 0.10f else 0.14f
                            }
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        activeAccent.copy(alpha = fillAlpha * 0.55f),
                                        activeAccent.copy(alpha = fillAlpha),
                                    ),
                                    startX = 0f,
                                    endX = fillWidth,
                                ),
                                topLeft = Offset.Zero,
                                size = Size(fillWidth, size.height),
                            )
                        }
                    }
                    .border(
                        width = when {
                            isNearExplosion -> 2.dp
                            isCharging -> 1.5.dp
                            else -> 1.dp
                        },
                        color = when {
                            isNearExplosion -> activeAccent
                            isCharging -> activeAccent.copy(alpha = 0.72f)
                            progress >= 0.34f -> primaryAccent.copy(alpha = 0.48f)
                            isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
                            else -> Color(0x33FFFFFF)
                        },
                        shape = pillShape,
                    )
                    .padding(horizontal = 16.dp, vertical = 9.dp)
                    .testTag("settings_bottom_easter_egg_hint"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = if (isNearExplosion) ToBusIcons.AutoAwesome else ToBusIcons.ConfirmationNumber,
                    contentDescription = null,
                    tint = pillIconTint,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            rotationZ = if (isReducedMotion) 0f else tensionShakeX * 2.2f
                        },
                )
                Text(
                    text = peekLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isCharging) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = pillTextColor,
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
private fun WidgetShowcasePaneHeader() = SettingsSectionHeader(
    title = tr("Anteprima widget", "Widget preview"),
    icon = ToBusIcons.Widgets,
)

@Composable
private fun LiveWidgetShowcaseBand(
    uiState: ToBusUiState,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onRefreshPreview: () -> Unit,
) {
    val timeFormatter = remember { turinClockFormat() }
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
                .padding(16.dp),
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
                                ).let {
                                    WidgetMapCameraAndScale.countActiveVehicles(
                                        shownVehicles = it,
                                        routePatterns = uiState.routePatterns,
                                        nowMillis = previewNowBucket * 5_000L,
                                    )
                                }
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

    GlassBand(
        modifier = Modifier.testTag("widget_live_preview_card"),
        contentPadding = 14.dp,
        content = showcaseContent,
    )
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
            glassRim(
                lit = accent.copy(alpha = if (pressed) 0.95f else 0.80f),
                side = Color.White.copy(alpha = if (pressed) 0.28f else 0.18f),
                thrown = accent.copy(alpha = if (pressed) 0.58f else 0.44f),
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
                .heightIn(min = if (isExpressive) 56.dp else 54.dp)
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
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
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
                        maxLines = 2,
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


