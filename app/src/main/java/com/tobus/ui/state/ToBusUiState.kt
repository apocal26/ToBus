package com.tobus.ui.state

import android.graphics.Bitmap
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.formatTurinLabel
import com.tobus.data.model.transit.officialFeedsUnreachable
import com.tobus.data.update.AppUpdateInfo
import com.tobus.data.update.UpdateInstallState

enum class WidgetPreviewSize(
    val widthDp: Int,
    val heightDp: Int,
    val isSquare: Boolean,
) {
    MAP_LIVE(320, 168, false),
    STOPS_LIVE(340, 178, false),
    ALERTS_LIVE(340, 178, false);

    val labelIt: String
        get() = when (this) {
            MAP_LIVE -> tr("Mappa", "Map")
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
    val favoriteStops: List<FavoriteStop> = emptyList(),
    val favoriteStopIds: Set<String> = emptySet(),
    val recentSearchedStops: List<StopSearchEntry> = emptyList(),
    val stopSearchResults: List<StopSearchEntry> = emptyList(),
    val stopSearchUnfilteredCount: Int = 0,
    val isLoadingStopIndex: Boolean = false,
    val isLoadingLines: Boolean = false,
    val lineCatalogError: String? = null,
    val userLocation: UserLocationState? = null,
    val isGlobalLineCountsUpstreamEmpty: Boolean = false,
    /** No recent citywide feed: a line without a count is "unknown", not "0 vehicles". */
    val areLineCountsUnknown: Boolean = false,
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
    /** False until GTT has answered: an empty [allAlerts] then means "unknown", not "no alerts". */
    val alertsKnown: Boolean = false,
    val crowdedVehicleAlerts: Map<String, ServiceAlertInfo> = emptyMap(),
    val readAlertFingerprints: Set<String> = emptySet(),
    val isRefreshingAlerts: Boolean = false,
    val selectedVehicleId: String? = null,
    val selectedBusTerminusDeparture: TerminusDepartureInfo? = null,
    val terminusHeldVehicleIds: Set<String> = emptySet(),
    val focusedExternalVehicle: BusVehicle? = null,
    val focusedExternalTerminus: String? = null,
    val focusedExternalRoutePatterns: List<RoutePattern> = emptyList(),
    val selectedStop: TransitStop? = null,
    /** Every line of [selectedStop] in the GTT timetable; empty until the stop index is ready. */
    val selectedStopLines: List<String> = emptyList(),
    val stopArrivals: List<StopArrival> = emptyList(),
    val isLoadingStopArrivals: Boolean = false,
    /** Neither GTT nor MaTO answered the last reading of [selectedStop]. */
    val isStopBoardUnanswered: Boolean = false,
    val stopSearchResults: List<StopSearchEntry> = emptyList(),
    val stopSearchUnfilteredCount: Int = 0,
    val isLoadingStopIndex: Boolean = false,
    val recentSearchedStops: List<StopSearchEntry> = emptyList(),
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
    val previewSize: WidgetPreviewSize = WidgetPreviewSize.MAP_LIVE,
    val widgetPreviewBitmap: Bitmap? = null,
    val isRenderingPreview: Boolean = false,
    val statusToast: String? = null,
    val availableUpdate: AppUpdateInfo? = null,
    val isUpdateDialogOpen: Boolean = false,
    val updateInstallState: UpdateInstallState = UpdateInstallState.Idle,
    val isCheckingUpdate: Boolean = false,
    val githubRepoSlug: String = "",
) {
    val selectedVehicle: BusVehicle?
        get() = lineVehicles.firstOrNull { it.vehicleId == selectedVehicleId }
            ?: focusedExternalVehicle?.takeIf { it.vehicleId == selectedVehicleId }

    val onlineSourcesCount: Int
        get() = sourceStatuses.count { it.isOnline }

    /** With no active vehicle to show, whether the reason is missing data: "No trams" would then be a false claim. */
    val isVehicleDataMissing: Boolean
        get() = errorMessage != null || (lineVehicles.isEmpty() && sourceStatuses.officialFeedsUnreachable())

    /**
     * What the banner on the map says. With GTT and BusOne both down MaTO is enough where it has vehicles; on a line where it
     * has none the pill said "Dati assenti" and nothing told why. Only in AUTO: a source chosen by hand is the user's choice.
     */
    val mapErrorMessage: String?
        get() = errorMessage ?: if (isVehicleDataMissing && !isLoadingFeed && settings.hasSelectedLine && settings.dataSourceMode == DataSourceMode.AUTO) {
            tr(
                "Posizioni GTT non disponibili. Su questa linea potrebbero esserci mezzi che ora non vedo.",
                "GTT positions unavailable. There may be vehicles on this line that cannot be shown now.",
            )
        } else {
            null
        }

    /** An empty stop card must then say that data is missing, not that nothing is coming. */
    val areStopArrivalsUnknown: Boolean
        get() = errorMessage != null || isStopBoardUnanswered

    fun crowdingAlertFor(bus: BusVehicle, nowMillis: Long = this.nowMillis): ServiceAlertInfo? =
        ServiceAlertOrganizer.findCrowdingAlertForVehicle(
            bus = bus,
            crowdedByFleetId = crowdedVehicleAlerts,
            nowEpochSeconds = nowMillis / 1000L,
        )

    fun isVehicleCrowded(bus: BusVehicle, nowMillis: Long = this.nowMillis): Boolean =
        bus.isOccupancyCrowded || crowdingAlertFor(bus, nowMillis) != null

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
