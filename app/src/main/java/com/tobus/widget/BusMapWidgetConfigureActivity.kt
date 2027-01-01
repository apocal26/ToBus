package com.tobus.widget

import com.tobus.data.preferences.consumePendingPinWidgetConfigIfFresh
import com.tobus.data.preferences.consumePendingPinWidgetLineIfFresh
import com.tobus.data.preferences.getMapWidgetConfig
import com.tobus.data.preferences.getMapWidgetLine
import com.tobus.data.preferences.setMapWidgetConfig
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.WidgetLinePickerContent
import com.tobus.ui.widgetconfig.WidgetMapConfigStep
import com.tobus.ui.widgetconfig.widgetConfiguratorStepTransition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Configuration Activity launched by Android whenever the user places a ToBus Map Widget (2×2 or 4×2)
 * from the phone Home Screen — or reconfigures an existing Map Widget on Android 9+.
 *
 * Lets the user choose the fixed GTT line, single-direction filter, and map framing
 * (whole line, around favorite stop, or around me with calibrated radius) for this specific widget.
 */
class BusMapWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var isSquareWidget: Boolean = false

    companion object {
        private val WidgetMapConfigSaver = Saver<WidgetMapConfig?, List<String?>>(
            save = { config ->
                config?.let {
                    arrayListOf<String?>(
                        it.lineCode,
                        it.directionFilter.name,
                        it.cameraMode?.name,
                        it.framingRadius?.name,
                        it.anchorStopId,
                        it.themeMode.name,
                    )
                }
            },
            restore = { saved ->
                val code = saved.getOrNull(0).orEmpty()
                if (code.isBlank()) {
                    null
                } else {
                    WidgetMapConfig(
                        lineCode = code,
                        directionFilter = saved.getOrNull(1)
                            ?.let { name -> WidgetDirectionFilter.entries.firstOrNull { it.name == name } }
                            ?: WidgetDirectionFilter.BOTH,
                        cameraMode = saved.getOrNull(2)
                            ?.let { name -> WidgetCameraMode.entries.firstOrNull { it.name == name } },
                        framingRadius = saved.getOrNull(3)
                            ?.let { name -> WidgetFramingRadius.entries.firstOrNull { it.name == name } },
                        anchorStopId = saved.getOrNull(4),
                        themeMode = saved.getOrNull(5)
                            ?.let { name -> WidgetThemeMode.entries.firstOrNull { it.name == name } }
                            ?: WidgetThemeMode.AUTO,
                    )
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Standard Android AppWidget contract: if the user backs out before confirming,
        // the Home Screen cancels placing the widget cleanly.
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val manager = AppWidgetManager.getInstance(this)
        val providerClass = manager.getAppWidgetInfo(appWidgetId)?.provider?.className
        isSquareWidget = providerClass == BusMapWidgetSquareProvider::class.java.name

        val prefs = ToBusPreferences.getInstance(applicationContext)
        val existingConfig = prefs.getMapWidgetConfig(appWidgetId)
        val existingLine = existingConfig?.lineCode?.takeIf { it.isNotBlank() } ?: prefs.getMapWidgetLine(appWidgetId)

        // If the user JUST configured this widget inside SettingsScreen right before pinning,
        // some launchers still launch android:configure: honor that choice immediately without asking twice.
        if (existingLine == null) {
            val freshInAppConfig = prefs.consumePendingPinWidgetConfigIfFresh()
            if (freshInAppConfig != null && freshInAppConfig.lineCode.isNotBlank()) {
                completeConfiguration(freshInAppConfig)
                return
            }
            val freshInAppLine = prefs.consumePendingPinWidgetLineIfFresh()
            if (!freshInAppLine.isNullOrEmpty()) {
                completeConfiguration(WidgetMapConfig(lineCode = freshInAppLine))
                return
            }
        }

        val currentSettings = prefs.currentSettings()
        val appVisualStyle = currentSettings.appVisualStyle
        val isInitialDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val effectiveInitialDark = currentSettings.resolvedMapStyle(isInitialDark).isDark
        val isInitialExpressiveLight = appVisualStyle == com.tobus.data.model.settings.AppVisualStyle.MATERIAL_EXPRESSIVE && !effectiveInitialDark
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

        val appSelectedLine = currentSettings.selectedLine
        val activePalette = currentSettings.routeColorPalette
        val favoriteLines = prefs.currentFavoriteLines()
        val favoriteStops = prefs.currentFavoriteStops()
        val repo = GttRealtimeRepository.getInstance(applicationContext)
        val isReconfiguring = !existingLine.isNullOrBlank()
        val initialDraftConfig = existingConfig ?: existingLine?.let { line ->
            WidgetMapConfig(
                lineCode = line,
                directionFilter = WidgetDirectionFilter.BOTH,
                cameraMode = WidgetCameraMode.AUTO_FIT_BUSES,
                framingRadius = WidgetFramingRadius.BALANCED,
                anchorStopId = null,
            )
        }

        val isReducedMotion = run {
            val activityManager = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isLowRam = activityManager?.isLowRamDevice == true
            val isAnimatorDisabled = runCatching {
                Settings.Global.getFloat(
                    contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
            isLowRam || isAnimatorDisabled
        }

        setContent {
            val isSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val effectiveDark = currentSettings.resolvedMapStyle(isSystemDark).isDark
            val useLightBars = appVisualStyle == com.tobus.data.model.settings.AppVisualStyle.MATERIAL_EXPRESSIVE && !effectiveDark
            LaunchedEffect(useLightBars) {
                val barStyle = if (useLightBars) {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }
            CompositionLocalProvider(LocalToBusReducedMotion provides isReducedMotion) {
            ToBusTheme(
                palette = activePalette,
                visualStyle = appVisualStyle,
                darkThemeOverride = effectiveDark,
            ) {
                var lines by remember {
                    val snapshotLines = repo.getLastCachedSnapshot()?.availableLines.orEmpty()
                    val initial = if (snapshotLines.isNotEmpty()) {
                        snapshotLines
                    } else {
                        repo.getCachedActiveLinesFast()
                    }
                    mutableStateOf<List<LineSummary>>(initial)
                }
                var isLoading by remember { mutableStateOf(lines.isEmpty()) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var reloadTrigger by remember { mutableIntStateOf(0) }
                // Open directly on Step 2 when reconfiguring an existing widget; Step 1 when creating new
                var draftConfig by rememberSaveable(stateSaver = WidgetMapConfigSaver) {
                    mutableStateOf(initialDraftConfig)
                }
                var showingLinePicker by rememberSaveable { mutableStateOf(initialDraftConfig == null) }

                LaunchedEffect(reloadTrigger) {
                    if (lines.isEmpty()) isLoading = true
                    errorMessage = null
                    val catalogResult = withContext(Dispatchers.IO) {
                        repo.fetchCitywideLineCatalog()
                    }
                    catalogResult.fold(
                        onSuccess = { loaded ->
                            if (loaded.isNotEmpty()) {
                                lines = loaded
                            }
                        },
                        onFailure = {
                            if (lines.isEmpty()) {
                                errorMessage = tr(
                                    "Connessione non disponibile. Riprova per caricare le linee.",
                                    "No connection available. Retry to load lines.",
                                )
                            }
                        },
                    )
                    isLoading = false
                }

                val sizeBadge = if (isSquareWidget) {
                    tr("Widget Mappa 2×2", "2×2 Map Widget")
                } else {
                    tr("Widget Mappa 4×2", "4×2 Map Widget")
                }

                BackHandler(enabled = showingLinePicker && draftConfig != null) {
                    showingLinePicker = false
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AmbientGlowBackground(accentColor = ToBusThemeTokens.secondaryAccent)
                    val isExpressiveActivity = ToBusThemeTokens.isExpressive
                    AnimatedContent(
                        targetState = showingLinePicker,
                        transitionSpec = {
                            widgetConfiguratorStepTransition(
                                isExpressive = isExpressiveActivity,
                                isReducedMotion = isReducedMotion,
                                forward = !targetState,
                            )
                        },
                        label = "widget_configure_activity_step",
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize(),
                    ) { isLineStep ->
                        val currentConfig = draftConfig
                        if (isLineStep || currentConfig == null) {
                            WidgetLinePickerContent(
                                widgetSizeBadge = sizeBadge,
                                currentWidgetLine = currentConfig?.lineCode ?: existingLine,
                                appSelectedLine = appSelectedLine,
                                activeLines = lines,
                                favoriteLines = favoriteLines,
                                isLoadingLines = isLoading,
                                lineCatalogError = errorMessage,
                                onSelectLine = { chosenLine ->
                                    val prev = draftConfig
                                    draftConfig = if (prev != null && prev.lineCode.equals(chosenLine, ignoreCase = true)) {
                                        prev
                                    } else {
                                        val inheritedCam = prev?.cameraMode
                                            ?.takeUnless { it == WidgetCameraMode.FIXED_AREA }
                                            ?: WidgetCameraMode.AUTO_FIT_BUSES
                                        WidgetMapConfig(
                                            lineCode = chosenLine,
                                            directionFilter = WidgetDirectionFilter.BOTH,
                                            cameraMode = inheritedCam,
                                            framingRadius = prev?.framingRadius ?: WidgetFramingRadius.BALANCED,
                                            anchorStopId = null,
                                            themeMode = prev?.themeMode ?: WidgetThemeMode.AUTO,
                                        )
                                    }
                                    showingLinePicker = false
                                },
                                onRetryLoadLines = { reloadTrigger += 1 },
                                onClose = {
                                    if (draftConfig != null && isReconfiguring) {
                                        showingLinePicker = false
                                    } else {
                                        setResult(RESULT_CANCELED)
                                        finish()
                                    }
                                },
                                applyStatusBarPadding = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            WidgetMapConfigStep(
                                widgetSizeBadge = sizeBadge,
                                initialConfig = currentConfig,
                                favoriteStops = favoriteStops,
                                colorByDirection = currentSettings.colorByDirection,
                                palette = activePalette,
                                isReconfiguring = isReconfiguring,
                                canGoBackToLinePicker = !isReconfiguring,
                                onChangeLine = { showingLinePicker = true },
                                onConfirm = { confirmedConfig ->
                                    completeConfiguration(confirmedConfig)
                                },
                                onClose = {
                                    setResult(RESULT_CANCELED)
                                    finish()
                                },
                                settings = currentSettings,
                                isSquareWidget = isSquareWidget,
                                applyStatusBarPadding = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            }
        }
    }

    private fun completeConfiguration(config: WidgetMapConfig) {
        val clean = config.lineCode.trim().uppercase()
        if (clean.isEmpty() || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val normalized = config.copy(lineCode = clean)
        val prefs = ToBusPreferences.getInstance(applicationContext)
        prefs.setMapWidgetConfig(appWidgetId, normalized)
        BusMapWidgetProvider.updateConfiguredWidget(
            context = applicationContext,
            appWidgetId = appWidgetId,
            isSquare = isSquareWidget,
            lineCode = clean,
            config = normalized,
        )
        val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, resultValue)
        finish()
    }
}
