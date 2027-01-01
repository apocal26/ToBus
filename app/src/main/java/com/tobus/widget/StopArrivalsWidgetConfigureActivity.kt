package com.tobus.widget

import com.tobus.data.preferences.consumePendingPinStopWidgetConfigIfFresh
import com.tobus.data.preferences.getStopWidgetConfig
import com.tobus.data.preferences.setStopWidgetConfig
import com.tobus.data.preferences.toggleFavoriteStop
import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.core.runSuspendCatching
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.launcher.AppShortcutsManager
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.theme.ToBusTheme
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.widgetconfig.WidgetStopConfigurator
import com.tobus.core.sortStopWidgetLineCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Configuration Activity launched by Android whenever the user places a ToBus Stops Widget
 * from the Home Screen — or reconfigures an existing Stops Widget on Android 9+.
 *
 * Mirrors [BusMapWidgetConfigureActivity] so the user gets a clear, guided choice of:
 * - Target favorite stop (or cycle-all mode)
 * - All lines vs selected lines filter
 */
class StopArrivalsWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val prefs = ToBusPreferences.getInstance(applicationContext)
        val existingConfig = prefs.getStopWidgetConfig(appWidgetId)

        // Honor a configuration just completed in-app right before pinning without asking twice
        if (existingConfig == null) {
            val freshInAppConfig = prefs.consumePendingPinStopWidgetConfigIfFresh()
            if (freshInAppConfig != null) {
                completeConfiguration(freshInAppConfig)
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

        val activePalette = currentSettings.routeColorPalette
        val favoriteLines = prefs.currentFavoriteLines()
        val repo = GttRealtimeRepository.getInstance(applicationContext)
        val isReconfiguring = existingConfig != null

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
                    var favoriteStops by remember { mutableStateOf(prefs.currentFavoriteStops()) }
                    var stopSearchIndex by remember { mutableStateOf<List<StopSearchEntry>>(emptyList()) }
                    var availableLinesByStopId by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
                    var isLoadingStopLines by remember { mutableStateOf(true) }

                    LaunchedEffect(favoriteStops) {
                        isLoadingStopLines = true
                        val index = withContext(Dispatchers.IO) {
                            runSuspendCatching { repo.getStopSearchIndex() }
                                .getOrDefault(emptyList())
                        }
                        stopSearchIndex = index

                        val resolvedLines = withContext(Dispatchers.IO) {
                            val indexById = index.associateBy { it.stopId.trim().lowercase() }
                            val indexByCode = index.associateBy { it.stopCode.trim().lowercase() }

                            coroutineScope {
                                favoriteStops.map { fav ->
                                    async {
                                        val set = LinkedHashSet<String>()
                                        val entry = indexById[fav.stopId.trim().lowercase()]
                                            ?: indexByCode[fav.stopCode.trim().lowercase()]
                                        entry?.lines?.forEach { set.add(it) }
                                        if (fav.lineCode.isNotBlank()) set.add(fav.lineCode)

                                        // If static index has no lines for this stop yet, peek live arrivals once in parallel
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
                        }
                        availableLinesByStopId = resolvedLines
                        isLoadingStopLines = false
                    }

                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        AmbientGlowBackground(accentColor = ToBusThemeTokens.secondaryAccent)
                        WidgetStopConfigurator(
                            favoriteStops = favoriteStops,
                            favoriteLines = favoriteLines,
                            availableLinesByStopId = availableLinesByStopId,
                            isLoadingStopLines = isLoadingStopLines,
                            initialConfig = existingConfig,
                            isReconfiguring = isReconfiguring,
                            stopSearchCandidates = stopSearchIndex,
                            onAddFavoriteStop = { newStop: FavoriteStop ->
                                val (updated, _) = prefs.toggleFavoriteStop(newStop)
                                favoriteStops = updated
                                AppShortcutsManager.syncDynamicShortcuts(
                                    context = applicationContext,
                                    favoriteStops = updated,
                                    favoriteLines = favoriteLines,
                                )
                            },
                            onConfirm = { confirmedConfig ->
                                completeConfiguration(confirmedConfig)
                            },
                            onClose = {
                                setResult(RESULT_CANCELED)
                                finish()
                            },
                            applyStatusBarPadding = true,
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    private fun completeConfiguration(config: WidgetStopConfig) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val prefs = ToBusPreferences.getInstance(applicationContext)
        prefs.setStopWidgetConfig(appWidgetId, config)
        StopArrivalsWidgetProvider.updateConfiguredWidget(
            context = applicationContext,
            appWidgetId = appWidgetId,
            config = config,
        )
        val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_OK, resultValue)
        finish()
    }
}
