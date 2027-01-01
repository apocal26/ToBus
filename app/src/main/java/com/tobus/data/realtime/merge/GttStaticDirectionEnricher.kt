// Fills missing vehicle direction_id from static GTFS trip directions and departed TripUpdates.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo

internal object GttStaticDirectionEnricher {

    /** GTT keeps publishing the run of a vehicle that went silent (over 20 minutes seen on 25/12/2026): too old to trust. */
    private const val TRIP_LINK_MAX_AGE_SEC = 600L

    /**
     * Fills missing `directionId` on vehicles of [targetLine] using explicit GTFS static
     * `tripId -> direction_id` mappings so cold-start vehicles display the right direction color
     * and track-aligned arrow immediately before their first physical movement update.
     *
     * GTT's positions carry no run: usually BusOne or MaTO add it. Until they answer (first seconds after opening the
     * app) the run comes from GTT's own [activeTripUpdates]. Without it the direction was guessed from the heading: on
     * 25/12/2026 at 11:39 tram 1364, leaving stop 1949, was announced there "in 10 min" as live. Only a run that has
     * already departed counts, because GTT ties the next one to the vehicle minutes before the turnaround. Measured on the
     * whole network (2,734 readings): vehicles taken for approaching while going the other way from 74 to 23, no new one.
     * Known limit: a vehicle leaving its terminus early keeps the finished run for a few minutes (4 right ones lost).
     *
     * Safety guards:
     * - Never overwrites an already-declared `bus.directionId`.
     * - Skips completely if [routePatterns] come from Overpass OSM (`osm_*`), whose 0/1 direction
     *   indices are assigned by relation size rather than GTT's GTFS `direction_id`.
     */
    fun enrichMissingDirectionsFromStaticTrips(
        vehicles: List<BusVehicle>,
        targetLine: String?,
        tripDirections: Map<String, Int>,
        routePatterns: List<com.tobus.data.model.transit.RoutePattern> = emptyList(),
        activeTripUpdates: List<TripDelayInfo> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): List<BusVehicle> {
        val normTarget = targetLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return vehicles
        if (vehicles.isEmpty() || tripDirections.isEmpty()) return vehicles
        if (routePatterns.any { it.id.startsWith("osm_", ignoreCase = true) }) return vehicles

        val nowSec = nowMillis / 1000L
        val departedRunByVehicle = activeTripUpdates
            .filter { tu ->
                tu.vehicleId != null &&
                    tu.startEpochSeconds != null && tu.startEpochSeconds <= nowSec &&
                    nowSec - tu.timestampSeconds <= TRIP_LINK_MAX_AGE_SEC
            }
            .sortedBy { it.startEpochSeconds }
            .associateBy { it.vehicleId } // the last one departed wins; of another line, it is not in [tripDirections]

        var anyChanged = false
        val out = ArrayList<BusVehicle>(vehicles.size)
        for (bus in vehicles) {
            if (bus.directionId == null && bus.lineCode.equals(normTarget, ignoreCase = true)) {
                fun directionOf(tripId: String?) =
                    GttIdentifiers.normalizeTripId(tripId)?.let { tripDirections[it] }?.takeIf { it == 0 || it == 1 }
                val staticDir = directionOf(bus.tripId)
                    ?: directionOf(departedRunByVehicle[GttIdentifiers.canonicalFleetId(bus.vehicleId)]?.tripId)
                if (staticDir != null) {
                    out.add(bus.copy(directionId = staticDir))
                    anyChanged = true
                    continue
                }
            }
            out.add(bus)
        }
        return if (anyChanged) out else vehicles
    }
}
