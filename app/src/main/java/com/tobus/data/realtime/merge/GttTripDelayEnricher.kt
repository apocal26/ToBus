// Enriches live vehicles with real-time delay and next-stop metadata from GTFS-RT TripUpdates.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo

internal object GttTripDelayEnricher {

    /**
     * Enriches live [vehicles] with real-time schedule delay and next-stop metadata from
     * GTFS-RT [activeTripUpdates], matching by normalized `tripId` first and canonical fleet ID second.
     */
    fun enrichWithTripUpdates(
        vehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
    ): List<BusVehicle> {
        if (vehicles.isEmpty() || activeTripUpdates.isEmpty()) return vehicles
        val tripByTripId = HashMap<String, TripDelayInfo>(activeTripUpdates.size)
        val tripByVehicleId = HashMap<String, TripDelayInfo>(activeTripUpdates.size)
        for (tu in activeTripUpdates) {
            GttIdentifiers.normalizeTripId(tu.tripId)?.let { tripByTripId[it] = tu }
            val rawVid = tu.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
            if (rawVid != null) {
                tripByVehicleId[rawVid] = tu
                val canonVid = GttIdentifiers.canonicalFleetId(rawVid)
                if (canonVid.isNotEmpty()) {
                    tripByVehicleId[canonVid] = tu
                }
            }
        }
        return vehicles.map { bus ->
            val normTrip = GttIdentifiers.normalizeTripId(bus.tripId)
            val canonVid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            val tripMatch = normTrip?.let { tripByTripId[it] }?.takeIf { tu ->
                tu.routeId.isNullOrBlank() ||
                    GttIdentifiers.normalizeGttLineCode(tu.routeId).equals(bus.lineCode, ignoreCase = true)
            }
            val vehMatch = (tripByVehicleId[canonVid] ?: tripByVehicleId[bus.vehicleId.trim()])?.takeIf { tu ->
                val tuTrip = GttIdentifiers.normalizeTripId(tu.tripId)
                val tripConflicts = normTrip != null &&
                    tuTrip != null &&
                    !normTrip.equals(tuTrip, ignoreCase = true)
                !tripConflicts && (
                    tu.routeId.isNullOrBlank() ||
                        GttIdentifiers.normalizeGttLineCode(tu.routeId).equals(bus.lineCode, ignoreCase = true)
                    )
            }
            val tu = tripMatch ?: vehMatch
            if (tu == null) {
                bus
            } else {
                bus.copy(
                    contributingSources = bus.contributingSources + "TripUpdates",
                    directionId = bus.directionId ?: tu.directionId?.takeIf { it == 0 || it == 1 },
                    delaySeconds = tu.delaySeconds ?: bus.delaySeconds,
                    nextStopId = tu.nextStopId ?: bus.nextStopId ?: bus.stopId,
                )
            }
        }
    }
}
