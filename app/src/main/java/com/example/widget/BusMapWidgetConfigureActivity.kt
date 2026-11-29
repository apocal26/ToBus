package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.graphics.Color
import com.example.data.model.LineSummary
import com.example.data.model.tr
import com.example.data.network.GttRealtimeRepository
import com.example.data.preferences.ToBusPreferences
import com.example.ui.components.WidgetLinePickerContent
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.theme.ToBusTheme
import com.example.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Configuration Activity launched by Android whenever the user places a ToBus Map Widget (2×2 or 4×2)
 * from the phone Home Screen — or reconfigures an existing Map Widget on Android 9+.
 *
 * Lets the user choose the fixed GTT line that this specific widget instance will permanently track,
 * completely independent of whichever line is opened in the main app.
 */
class BusMapWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var isSquareWidget: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Standard Android AppWidget contract: if the user backs out before choosing a line,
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
        val existingLine = prefs.getMapWidgetLine(appWidgetId)

        // If the user JUST chose the fixed line inside WidgetStudioScreen right before pinning,
        // some launchers still launch android:configure: honor that choice immediately without asking twice.
        if (existingLine == null) {
            val freshInAppLine = prefs.consumePendingPinWidgetLineIfFresh()
            if (!freshInAppLine.isNullOrEmpty()) {
                completeConfiguration(freshInAppLine)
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
        val repo = GttRealtimeRepository.getInstance(applicationContext)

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

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    AmbientGlowBackground(accentColor = ToBusThemeTokens.secondaryAccent)
                    WidgetLinePickerContent(
                        widgetSizeBadge = if (isSquareWidget) {
                            tr("Widget Mappa 2×2", "2×2 Map Widget")
                        } else {
                            tr("Widget Mappa 4×2", "4×2 Map Widget")
                        },
                        currentWidgetLine = existingLine,
                        appSelectedLine = appSelectedLine,
                        activeLines = lines,
                        favoriteLines = favoriteLines,
                        isLoadingLines = isLoading,
                        lineCatalogError = errorMessage,
                        onSelectLine = { chosenLine ->
                            completeConfiguration(chosenLine)
                        },
                        onRetryLoadLines = { reloadTrigger += 1 },
                        onClose = {
                            setResult(RESULT_CANCELED)
                            finish()
                        },
                        applyStatusBarPadding = true,
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                    )
                }
            }
        }
    }

    private fun completeConfiguration(lineCode: String) {
        val clean = lineCode.trim().uppercase()
        if (clean.isEmpty() || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val prefs = ToBusPreferences.getInstance(applicationContext)
        prefs.setMapWidgetLine(appWidgetId, clean)
        BusMapWidgetProvider.updateConfiguredWidget(
            context = applicationContext,
            appWidgetId = appWidgetId,
            isSquare = isSquareWidget,
            lineCode = clean,
        )
        val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, resultValue)
        finish()
    }
}
