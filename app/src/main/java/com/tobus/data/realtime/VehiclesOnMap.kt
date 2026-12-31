package com.tobus.data.realtime

import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern

/**
 * The vehicles the map draws for [line]: the last step after the sources are merged. One place for the whole app, so that the replay of real
 * recordings with GTT, BusOne and MaTO together goes through the same step as the phone.
 */
internal fun LiveFeedSnapshot.vehiclesOnMap(line: String, routePatterns: List<RoutePattern>, nowMillis: Long): List<BusVehicle> =
    GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles = allVehicles
            .filter { it.lineCode.equals(line, ignoreCase = true) || it.rawRouteId.equals(line, ignoreCase = true) }
            .sortedBy { it.vehicleId },
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )
