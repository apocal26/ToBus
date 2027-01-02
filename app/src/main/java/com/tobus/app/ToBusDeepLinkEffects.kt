// Deep-link LaunchedEffects for widget and notification launches consumed by ToBusApp.
package com.tobus.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.selectLine
import com.tobus.ui.state.setShowServiceAlerts

internal data class PendingArrivalAlertDeepLink(
    val lineCode: String,
    val stopId: String,
    val stopCode: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val directionId: Int,
)

@Composable
internal fun ToBusDeepLinkEffects(
    viewModel: ToBusViewModel,
    pendingOpenStopSeq: Long,
    readPendingOpenStopId: () -> String?,
    onConsumedOpenStopId: () -> Unit,
    pendingOpenAlertsSeq: Long,
    readPendingOpenAlertsLine: () -> String?,
    readSelectedLine: () -> String,
    readShowServiceAlerts: () -> Boolean,
    onRequestOpenAlertsDialog: () -> Unit,
    onConsumedOpenAlerts: () -> Unit,
    pendingOpenWidgetLineSeq: Long,
    readPendingOpenWidgetLine: () -> String?,
    onConsumedOpenWidgetLine: () -> Unit,
    pendingArrivalAlertSeq: Long,
    readPendingArrivalAlertTarget: () -> PendingArrivalAlertDeepLink?,
    onConsumedArrivalAlertTarget: () -> Unit,
    onResetOverlaysToMap: () -> Unit,
) {
    LaunchedEffect(pendingOpenStopSeq) {
        if (pendingOpenStopSeq <= 0L) return@LaunchedEffect
        val targetStopId = readPendingOpenStopId() ?: return@LaunchedEffect
        onResetOverlaysToMap()
        viewModel.openFavoriteStopById(targetStopId)
        onConsumedOpenStopId()
    }

    LaunchedEffect(pendingOpenAlertsSeq) {
        if (pendingOpenAlertsSeq <= 0L) return@LaunchedEffect
        onResetOverlaysToMap()
        val line = readPendingOpenAlertsLine()?.trim().orEmpty()
        if (line.isNotEmpty() && !line.equals(readSelectedLine(), ignoreCase = true)) {
            viewModel.selectLine(line)
        }
        if (!readShowServiceAlerts()) {
            viewModel.setShowServiceAlerts(true)
        }
        onRequestOpenAlertsDialog()
        onConsumedOpenAlerts()
    }

    LaunchedEffect(pendingOpenWidgetLineSeq) {
        if (pendingOpenWidgetLineSeq <= 0L) return@LaunchedEffect
        val targetLine = readPendingOpenWidgetLine()?.trim()?.uppercase().orEmpty()
        if (targetLine.isNotEmpty()) {
            onResetOverlaysToMap()
            viewModel.selectLine(targetLine)
        }
        onConsumedOpenWidgetLine()
    }

    LaunchedEffect(pendingArrivalAlertSeq) {
        if (pendingArrivalAlertSeq <= 0L) return@LaunchedEffect
        val target = readPendingArrivalAlertTarget()
        if (target != null) {
            onResetOverlaysToMap()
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
}
