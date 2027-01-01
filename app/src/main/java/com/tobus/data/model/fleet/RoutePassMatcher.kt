package com.tobus.data.model.fleet

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Places stops and vehicles on routes that use the same street more than once.
 *
 * Many GTT routes come back along a street they already used: lines 20, 44, 45 and 63/ go into a
 * neighbourhood and out again. There, "the nearest point of the path" can belong to the other pass,
 * hundreds of metres or several kilometres away along the route. Measured on 24/12/2026: 70 stops of
 * 21 lines were placed on the wrong pass, and buses driving the return pass were read as going the
 * wrong way and lost their GPS arrival.
 *
 * - A stop is placed by the order of the stops of the route.
 * - A vehicle is placed by its heading.
 *
 * Where the route passes only once, the result is the plain [GttFleetAnalyzer.projectAlongPolyline].
 */
internal object RoutePassMatcher {
    /** A pole stands at the roadside: a farther stretch of the route is another street. */
    private const val STOP_PASS_RADIUS_METERS = 80.0

    /** Two stretches near the same point are two passes only if this much road lies between them. */
    private const val MIN_ROAD_BETWEEN_PASSES_METERS = 250.0

    /** Same limit used by the approach estimate to call a heading "opposite". */
    private const val OPPOSITE_HEADING_DEG = 105.0
    private const val ALIGNED_HEADING_DEG = 60.0

    /** The two carriageways of an avenue, plus GPS error. */
    private const val MAX_EXTRA_VEHICLE_DISTANCE_METERS = 30.0

    /** A bus this far beyond a stop is still serving it (same tolerance as the approach estimate). */
    private const val STILL_AT_STOP_METERS = 75.0

    /**
     * Position of a vehicle on [points]. The nearest pass wins, unless the vehicle is driving against
     * it while another pass just as close goes its way. Without a heading there is nothing to decide with.
     */
    fun projectVehicle(bus: BusVehicle, points: List<GeoPoint>): GttFleetAnalyzer.PolylineProjection? {
        val nearest = GttFleetAnalyzer.projectAlongPolyline(bus.latitude, bus.longitude, points) ?: return null
        val heading = bus.bearing?.toDouble() ?: return nearest
        fun headingError(p: GttFleetAnalyzer.PolylineProjection) =
            GttFleetGeometry.angleDiffDeg(heading, p.tangentBearingDeg)
        if (headingError(nearest) <= OPPOSITE_HEADING_DEG) return nearest

        val radius = nearest.perpMeters + MAX_EXTRA_VEHICLE_DISTANCE_METERS
        return projectOnEachPass(bus.latitude, bus.longitude, points, radius)
            .filter { headingError(it) <= ALIGNED_HEADING_DEG }
            .minByOrNull { it.perpMeters }
            ?: nearest
    }

    /**
     * Position of [stop] on [pattern]. When the route serves the stop twice (a terminus that is both
     * first and last stop), returns the call the vehicle at [vehicleAlongMeters] makes next, or the
     * nearest one when no vehicle is given.
     */
    fun projectStop(
        stop: TransitStop,
        pattern: RoutePattern,
        points: List<GeoPoint> = pattern.points,
        vehicleAlongMeters: Double? = null,
    ): GttFleetAnalyzer.PolylineProjection? {
        val nearest = GttFleetAnalyzer.projectAlongPolyline(stop.lat, stop.lon, points) ?: return null
        // The usual case: one pass only, no need to look at the other stops.
        if (projectOnEachPass(stop.lat, stop.lon, points, STOP_PASS_RADIUS_METERS).size < 2) return nearest

        val calls = projectStopsInOrder(pattern, points)
            .filterIndexed { i, _ -> isSameStop(pattern.stops[i], stop) }
            .filterNotNull()
        if (vehicleAlongMeters != null) {
            calls.firstOrNull { it.alongMeters >= vehicleAlongMeters - STILL_AT_STOP_METERS }?.let { return it }
        }
        return calls.minByOrNull { it.perpMeters } ?: nearest
    }

    /**
     * Positions of all the stops of [pattern], one per stop and in the same order, chosen so that they
     * never go backwards along the route: among all such choices, the one closest to the poles.
     */
    fun projectStopsInOrder(
        pattern: RoutePattern,
        points: List<GeoPoint> = pattern.points,
    ): List<GttFleetAnalyzer.PolylineProjection?> {
        val nearest = pattern.stops.map { GttFleetAnalyzer.projectAlongPolyline(it.lat, it.lon, points) }
        // OpenStreetMap relations (last-resort geometry) guarantee neither the order of stops nor of streets.
        if (pattern.id.startsWith("osm_", ignoreCase = true)) return nearest

        // One step per stop and pass: the cheapest way to get there, and the step it came from.
        class Step(
            val stopIndex: Int,
            val position: GttFleetAnalyzer.PolylineProjection,
            val cost: Double,
            val previous: Step?,
        )
        var reached = emptyList<Step>()
        pattern.stops.forEachIndexed { i, stop ->
            val steps = projectOnEachPass(stop.lat, stop.lon, points, STOP_PASS_RADIUS_METERS).mapNotNull { pass ->
                val previous = reached
                    .filter { it.position.alongMeters <= pass.alongMeters + 5.0 }
                    .minByOrNull { it.cost }
                if (previous == null && reached.isNotEmpty()) return@mapNotNull null
                Step(i, pass, (previous?.cost ?: 0.0) + pass.perpMeters * pass.perpMeters, previous)
            }
            // A stop off the path, or out of order, keeps its nearest point and does not affect the others.
            if (steps.isNotEmpty()) reached = steps
        }

        val ordered = nearest.toMutableList()
        var step = reached.minByOrNull { it.cost }
        while (step != null) {
            ordered[step.stopIndex] = step.position
            step = step.previous
        }
        return ordered
    }

    private fun isSameStop(a: TransitStop, b: TransitStop): Boolean =
        (a.stopId.isNotBlank() && a.stopId.equals(b.stopId, ignoreCase = true)) ||
            (a.stopCode.isNotBlank() && a.stopCode.equals(b.stopCode, ignoreCase = true))

    /** One projection for each separate stretch of [points] within [radiusMeters], in route order. */
    private fun projectOnEachPass(
        lat: Double,
        lon: Double,
        points: List<GeoPoint>,
        radiusMeters: Double,
    ): List<GttFleetAnalyzer.PolylineProjection> {
        val metersPerDegLat = 110_540.0
        val metersPerDegLon = 111_320.0 * cos(Math.toRadians(lat))
        val passes = ArrayList<GttFleetAnalyzer.PolylineProjection>(2)

        // Stretch being collected: its first and last segment, and where it starts along the route.
        var first = -1
        var last = -1
        var startMeters = 0.0
        var endMeters = 0.0
        fun closeStretch() {
            if (first < 0) return
            GttFleetAnalyzer.projectAlongPolyline(lat, lon, points.subList(first, last + 2))?.let {
                passes += it.copy(alongMeters = it.alongMeters + startMeters)
            }
            first = -1
        }

        var cumulative = 0.0
        for (i in 0 until points.size - 1) {
            val ax = (points[i].lon - lon) * metersPerDegLon
            val ay = (points[i].lat - lat) * metersPerDegLat
            val dx = (points[i + 1].lon - lon) * metersPerDegLon - ax
            val dy = (points[i + 1].lat - lat) * metersPerDegLat - ay
            val length = hypot(dx, dy)
            val t = if (length < 0.5) 0.0 else (-(ax * dx + ay * dy) / (length * length)).coerceIn(0.0, 1.0)
            if (hypot(ax + t * dx, ay + t * dy) <= radiusMeters) {
                val here = cumulative + t * length
                if (first >= 0 && here - endMeters >= MIN_ROAD_BETWEEN_PASSES_METERS) closeStretch()
                if (first < 0) {
                    first = i
                    startMeters = cumulative
                }
                last = i
                endMeters = here
            }
            cumulative += length
        }
        closeStretch()
        return passes.map { it.copy(totalLengthMeters = cumulative) }
    }
}
