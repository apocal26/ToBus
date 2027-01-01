package com.tobus.ui.map

import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.StopLineTimetableRequest

/** Active inspector sheet target displayed inside the map Dynamic Island or wide overlay panel. */
internal sealed interface MapInspectorTarget {
    data object None : MapInspectorTarget
    data class Bus(
        val vehicle: BusVehicle,
        val isExternal: Boolean,
        val resolvedDirectionId: Int?,
        val health: VehicleHealthAssessment,
        val terminusName: String?,
        val currentStopName: String?,
        val terminusDeparture: TerminusDepartureInfo? = null,
        val crowdingAlert: ServiceAlertInfo? = null,
        val isCrowded: Boolean = crowdingAlert != null,
    ) : MapInspectorTarget

    data class Stop(
        val stop: TransitStop,
        val terminusName: String?,
        val arrivals: List<StopArrival>,
        val isLoading: Boolean,
        val isFavorite: Boolean,
        val isOnTrackedLine: Boolean = true,
    ) : MapInspectorTarget

    data class StopTimetable(
        val stop: TransitStop,
        val request: StopLineTimetableRequest,
    ) : MapInspectorTarget

    data class LinePicker(
        val startsOnStops: Boolean,
    ) : MapInspectorTarget
}
