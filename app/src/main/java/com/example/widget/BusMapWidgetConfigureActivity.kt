package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.model.LineSummary
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetMapConfig
import com.example.data.model.tr
import com.example.data.network.GttRealtimeRepository
import com.example.data.preferences.ToBusPreferences
import com.example.ui.components.WidgetLinePickerContent
import com.example.ui.components.WidgetMapConfigStep
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.theme.ToBusTheme
import com.example.ui.theme.ToBusThemeTokens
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

        // If the user JUST configured this widget inside WidgetStudioScreen right before pinning,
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

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        val currentSettings = prefs.currentSettings()
        val appSelectedLine = currentSettings.selectedLine
        val activePalette = currentSettings.routeColorPalette
        val favoriteLines = prefs.currentFavoriteLines()
        val favoriteStops = prefs.currentFavoriteStops()
        val repo = GttRealtimeRepository.getInstance(applicationContext)
        val isReconfiguring = !existingLine.isNullOrBlank()
        val initialDraftConfig = existingConfig ?: existingLine?.let { line ->
            WidgetMapConfig(
                lineCode = line,
                directionFilter = currentSettings.widgetDirectionFilter,
                cameraMode = currentSettings.cameraMode,
                framingRadius = currentSettings.widgetFramingRadius,
                anchorStopId = currentSettings.widgetAnchorStopId,
            )
        }

        setContent {
            ToBusTheme(palette = activePalette) {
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
                var draftConfig by remember { mutableStateOf(initialDraftConfig) }
                var showingLinePicker by remember { mutableStateOf(initialDraftConfig == null) }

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
                    AnimatedContent(
                        targetState = showingLinePicker,
                        transitionSpec = {
                            fadeIn(tween(170)) togetherWith fadeOut(tween(120))
                        },
                        label = "widget_configure_activity_step",
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                    ) { isLineStep ->
                        if (isLineStep || draftConfig == null) {
                            WidgetLinePickerContent(
                                widgetSizeBadge = sizeBadge,
                                currentWidgetLine = draftConfig?.lineCode ?: existingLine,
                                appSelectedLine = appSelectedLine,
                                activeLines = lines,
                                favoriteLines = favoriteLines,
                                isLoadingLines = isLoading,
                                lineCatalogError = errorMessage,
                                onSelectLine = { chosenLine ->
                                    val prev = draftConfig
                                    val sameLine = prev != null && prev.lineCode.equals(chosenLine, ignoreCase = true)
                                    val sameAsStudio = chosenLine.equals(currentSettings.selectedLine, ignoreCase = true)
                                    draftConfig = if (sameLine && prev != null) {
                                        prev
                                    } else {
                                        val defaultCam = prev?.cameraMode
                                            ?: if (currentSettings.cameraMode == WidgetCameraMode.FIXED_AREA && !sameAsStudio) {
                                                WidgetCameraMode.AUTO_FIT_BUSES
                                            } else {
                                                currentSettings.cameraMode
                                            }
                                        WidgetMapConfig(
                                            lineCode = chosenLine,
                                            directionFilter = WidgetDirectionFilter.BOTH,
                                            cameraMode = defaultCam,
                                            framingRadius = prev?.framingRadius ?: currentSettings.widgetFramingRadius,
                                            anchorStopId = null,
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
                                initialConfig = draftConfig!!,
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
                                applyStatusBarPadding = true,
                                modifier = Modifier.fillMaxSize(),
                            )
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
