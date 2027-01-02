// Crash diagnostics runtime state and breadcrumb effects observed from ToBusApp.
package com.tobus.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.ui.map.AppDestination

@Composable
internal fun ToBusCrashDiagnosticsEffects(
    currentTab: AppDestination,
    showLinePicker: Boolean,
    selectedLine: String,
    selectedStopId: String?,
    selectedVehicleId: String?,
    isForegroundActive: Boolean,
) {
    LaunchedEffect(
        currentTab,
        showLinePicker,
        selectedLine,
        selectedStopId,
        selectedVehicleId,
        isForegroundActive,
    ) {
        val screenLabel = if (showLinePicker) "LINE_PICKER" else currentTab.name
        CrashDiagnosticsStore.updateRuntimeState(
            screen = screenLabel,
            line = selectedLine.ifBlank { "-" },
            stop = selectedStopId ?: "-",
            vehicle = selectedVehicleId ?: "-",
            isForeground = isForegroundActive,
        )
    }

    LaunchedEffect(currentTab, showLinePicker) {
        CrashDiagnosticsStore.recordBreadcrumb(
            "UI_SCREEN",
            if (showLinePicker) "LINE_PICKER" else currentTab.name,
        )
    }

    LaunchedEffect(selectedLine) {
        val line = selectedLine.trim()
        if (line.isNotEmpty()) {
            CrashDiagnosticsStore.recordBreadcrumb("UI_LINE", line)
        }
    }
}
