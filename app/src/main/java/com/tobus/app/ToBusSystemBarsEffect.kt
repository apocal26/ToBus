// System status/navigation bar styling and window decor background synchronization for ToBusApp.
package com.tobus.app

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.ui.map.AppDestination
import com.tobus.ui.theme.DarkScrims

@Composable
internal fun ToBusSystemBarsEffect(
    visualStyle: AppVisualStyle,
    isDarkMapStyle: Boolean,
    currentTab: AppDestination,
    isLightMapVisible: Boolean,
    showLinePicker: Boolean,
    hasPendingPinMapWidget: Boolean,
    showPinStopWidgetConfigurator: Boolean,
    showOnboarding: Boolean,
    showStartupGlassOverlay: Boolean,
    showArrivalAlertsScreen: Boolean,
) {
    val isExpressiveLightUi = visualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE &&
        !isDarkMapStyle
    val isDarkScrimSheetOpen = showLinePicker ||
        hasPendingPinMapWidget ||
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
}
