package com.tobus.data.network

import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LiveFeedSnapshot
import com.tobus.data.model.RoutePattern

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
