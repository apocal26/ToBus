package com.example.ui.viewmodel

import android.graphics.Bitmap
import com.example.data.model.BusVehicle
import com.example.data.model.CameraState
import com.example.data.model.DataSourceStatus
import com.example.data.model.FavoriteStop
import com.example.data.model.GttDataOutageReport
import com.example.data.model.GttDepot
import com.example.data.model.LineSummary
import com.example.data.model.RoutePattern
import com.example.data.model.ServiceAlertInfo
import com.example.data.model.StopArrival
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.StopSearchEntry
import com.example.data.model.TransitStop
import com.example.data.model.UserWidgetSettings
import com.example.data.model.formatTurinLabel
import com.example.data.model.tr
import com.example.data.network.AppUpdateInfo
import com.example.data.network.UpdateInstallState

enum class WidgetPreviewSize(
    val widthDp: Int,
    val heightDp: Int,
    val isSquare: Boolean,
) {
    SQUARE_2X2(176, 176, true),
    WIDE_4X2(320, 168, false),
    TABLET_5X3(380, 224, false),
    STOPS_LIVE(340, 178, false),
    ALERTS_LIVE(340, 178, false);

    val labelIt: String
        get() = when (this) {
            SQUARE_2X2 -> "2×2"
            WIDE_4X2 -> "4×2"
            TABLET_5X3 -> "5×3"
            STOPS_LIVE -> tr("Fermate", "Stops")
            ALERTS_LIVE -> tr("Avvisi", "Alerts")
        }
}

@androidx.compose.runtime.Immutable
data class UserLocationState(
    val lat: Double,
    val lon: Double,
    val accuracyMeters: Float,
    val updatedAtMillis: Long,
)

@androidx.compose.runtime.Immutable
data class CameraFlyRequest(
    val target: CameraState,
    val id: Long,
    val instant: Boolean = false,
)

@androidx.compose.runtime.Immutable
data class LinePickerUiState(
    val selectedLine: String = "",
    val activeLines: List<LineSummary> = emptyList(),
    val favoriteLines: List<String> = emptyList(),
    val stopSearchResults: List<StopSearchEntry> = emptyList(),
    val isLoadingStopIndex: Boolean = false,
    val isLoadingLines: Boolean = false,
    val lineCatalogError: String? = null,
    val userLocation: UserLocationState? = null,
)

@androidx.compose.runtime.Immutable
data class ToBusUiState(
    val settings: UserWidgetSettings = UserWidgetSettings(),
    val camera: CameraState = CameraState(),
    val cameraFlyRequest: CameraFlyRequest? = null,
    val lineSelectionEpoch: Long = 0L,
    val userLocation: UserLocationState? = null,
    val isUserLocationEnabled: Boolean = false,
    val isLocatingUser: Boolean = false,
    val lineVehicles: List<BusVehicle> = emptyList(),
    val allActiveLines: List<LineSummary> = emptyList(),
    val routePatterns: List<RoutePattern> = emptyList(),
    val depotZones: List<GttDepot> = emptyList(),
    val stopNames: Map<String, String> = emptyMap(),
    val sourceStatuses: List<DataSourceStatus> = emptyList(),
    val allAlerts: List<ServiceAlertInfo> = emptyList(),
    val lineAlerts: List<ServiceAlertInfo> = emptyList(),
    val isRefreshingAlerts: Boolean = false,
    val selectedVehicleId: String? = null,
    val focusedExternalVehicle: BusVehicle? = null,
    val focusedExternalTerminus: String? = null,
    val focusedExternalRoutePatterns: List<RoutePattern> = emptyList(),
    val selectedStop: TransitStop? = null,
    val stopArrivals: List<StopArrival> = emptyList(),
    val isLoadingStopArrivals: Boolean = false,
    val stopSearchResults: List<StopSearchEntry> = emptyList(),
    val isLoadingStopIndex: Boolean = false,
    val favoriteStops: List<FavoriteStop> = emptyList(),
    val favoriteStopIds: Set<String> = emptySet(),
    val favoriteLines: List<String> = emptyList(),
    val stopArrivalAlertRules: List<StopArrivalAlertRule> = emptyList(),
    val activeLiveAlertRuleIds: Set<String> = emptySet(),
    val stopWidgetPreviewByStopId: Map<String, List<StopArrival>> = emptyMap(),
    val isLoadingStopWidgetPreview: Boolean = false,
    val isLoadingFeed: Boolean = true,
    val isLoadingInitialRoute: Boolean = false,
    val isLoadingLines: Boolean = false,
    val lineCatalogError: String? = null,
    val isRefreshing: Boolean = false,
    val lastUpdatedMillis: Long? = null,
    val feedTimestampSeconds: Long = 0L,
    val nowMillis: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val gttDataOutage: GttDataOutageReport? = null,
    val isGttOutageDismissed: Boolean = false,
    val totalCityVehicles: Int = 0,
    val previewSize: WidgetPreviewSize = WidgetPreviewSize.SQUARE_2X2,
    val widgetPreviewBitmap: Bitmap? = null,
    val isRenderingPreview: Boolean = false,
    val statusToast: String? = null,
    val availableUpdate: AppUpdateInfo? = null,
    val updateInstallState: UpdateInstallState = UpdateInstallState.Idle,
    val isCheckingUpdate: Boolean = false,
    val githubRepoSlug: String = "",
) {
    val selectedVehicle: BusVehicle?
        get() = lineVehicles.firstOrNull { it.vehicleId == selectedVehicleId }
            ?: focusedExternalVehicle?.takeIf { it.vehicleId == selectedVehicleId }

    val onlineSourcesCount: Int
        get() = sourceStatuses.count { it.isOnline }

    fun isFavoriteStop(stopId: String): Boolean =
        favoriteStops.any { it.stopId.equals(stopId, ignoreCase = true) }

    fun terminusForDirection(directionId: Int?): String? {
        if (directionId == null) return null
        val exact = routePatterns.firstOrNull { it.directionId == directionId }
            ?: routePatterns.getOrNull(directionId)
        return exact?.terminusName()
    }

    fun stopNameForId(rawId: String?): String? {
        val key = rawId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        routePatterns.forEach { pattern ->
            val match = pattern.stops.firstOrNull {
                it.stopId.equals(key, ignoreCase = true) || it.stopCode.equals(key, ignoreCase = true)
            }
            if (match != null && match.name.isNotBlank()) {
                return formatTurinLabel(match.name)
            }
        }
        return stopNames[key]?.takeIf { it.isNotBlank() }?.let(::formatTurinLabel)
    }
}
