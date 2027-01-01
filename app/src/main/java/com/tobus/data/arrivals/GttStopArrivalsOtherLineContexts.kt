// Per-line stop approach contexts for secondary lines sharing a stop pole.
package com.tobus.data.arrivals

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop

internal object GttStopArrivalsOtherLineContexts {

    fun buildOtherLineContexts(
        stop: TransitStop,
        normPref: String,
        nowMillis: Long,
        otherLinePatterns: Map<String, List<RoutePattern>>,
        headsignsByLine: Map<String, List<String>>,
        reliableLiveByLine: Map<String, List<BusVehicle>>,
    ): Map<String, GttStopArrivalsMatching.OtherLineContext> {
    val otherLineContexts = HashMap<String, GttStopArrivalsMatching.OtherLineContext>()
    for ((rawKey, patterns) in otherLinePatterns) {
        val lineKey = rawKey.trim().uppercase()
        if (lineKey.isEmpty() || lineKey == normPref || patterns.isEmpty()) continue
        val otherDir = GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = patterns,
            arrivalHeadsigns = headsignsByLine[lineKey].orEmpty(),
        )
        // Served both ways: as for the selected line, each vehicle is judged in its own direction
        val servedDirections = otherDir?.let(::listOf) ?: GttStopArrivalsMatching.directionsCallingAt(stop, patterns)
        if (servedDirections.isEmpty()) continue
        val otherDirPat = patterns
            .filter { it.directionId == otherDir && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: patterns.firstOrNull { otherDir != null && it.directionId == otherDir && it.points.size >= 2 }
        val otherAlong = otherDirPat?.let { pat ->
            RoutePassMatcher.projectStop(stop, pat)
                ?.takeIf { it.perpMeters <= 220.0 }
                ?.alongMeters
        }
        val otherFloor = otherAlong?.let { along ->
            if (along < 250.0) 90L else (along / 5.8).toLong().coerceIn(180L, 1_200L)
        }
        val otherOriginPoint = otherDirPat?.stops?.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
            ?: otherDirPat?.points?.firstOrNull()
        val otherBuses = GttFleetAnalyzer.filterOutConfirmedMatoPhantoms(
            vehicles = reliableLiveByLine[lineKey].orEmpty(),
            routePatterns = patterns,
            nowMillis = nowMillis,
        )
        val appMap = LinkedHashMap<String, GttFleetAnalyzer.BusStopApproach>()
        val directionByVehId = HashMap<String, Int>()
        for (bus in otherBuses) {
            val (direction, app) = GttStopArrivalsMatching.approachInServedDirection(bus, stop, servedDirections, patterns, nowMillis) ?: continue
            val canonBusId = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            appMap[canonBusId] = app
            directionByVehId[canonBusId] = direction
        }
        val upstream = appMap.values
            .filter { !it.alreadyPassed && it.remainingMeters <= GttStopArrivalsMatching.UPSTREAM_MATCH_MAX_METERS }
            .sortedBy { it.remainingMeters }
        val recentlyPassed = appMap.values
            .filter { it.alreadyPassed && it.remainingMeters in -950.0..-75.0 }
        otherLineContexts[lineKey] = GttStopArrivalsMatching.OtherLineContext(
            patterns = patterns,
            directionByVehId = directionByVehId,
            servedDirections = servedDirections,
            terminusName = otherDirPat?.terminusName(),
            terminusFloorSec = otherFloor,
            originPoint = otherOriginPoint,
            activeBuses = otherBuses,
            approachByVehId = appMap,
            approachingUpstream = upstream,
            recentlyPassedDownstream = recentlyPassed,
        )
    }
        return otherLineContexts
    }
}
