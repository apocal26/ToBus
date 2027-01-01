// Polygon, polyline distance, and angular difference geometry helpers for fleet analysis.
package com.tobus.data.model.fleet

import com.tobus.core.haversineMeters
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

object GttFleetGeometry {

    /**
     * Exact ray-casting Point-in-Polygon check plus tight metric fence margin (handles GPS jitter
     * of buses parked right along a depot perimeter wall without bleeding into residential streets).
     */
    fun isPointInOrNearPolygon(
        lat: Double,
        lon: Double,
        polygon: List<GeoPoint>,
        marginMeters: Double = GttFleetAnalyzer.DEPOT_POLYGON_EDGE_MARGIN_METERS,
    ): Boolean {
        if (polygon.size < 4) return false
        if (isPointInPolygon(lat, lon, polygon)) return true
        if (marginMeters <= 0.0) return false
        return minDistanceToPolygonEdgesMeters(lat, lon, polygon) <= marginMeters
    }

    internal fun isPointInPolygon(lat: Double, lon: Double, polygon: List<GeoPoint>): Boolean {
        if (polygon.size < 4) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val yi = polygon[i].lat
            val xi = polygon[i].lon
            val yj = polygon[j].lat
            val xj = polygon[j].lon
            val intersects = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).takeIf { abs(it) > 1e-12 } ?: 1e-12) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    internal fun minDistanceToPolygonEdgesMeters(
        lat: Double,
        lon: Double,
        polygon: List<GeoPoint>,
    ): Double {
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.2)
        val metersPerDegLat = 110_540.0
        val metersPerDegLon = 111_320.0 * cosLat
        var best = Double.POSITIVE_INFINITY
        for (i in 0 until polygon.size - 1) {
            val a = polygon[i]
            val b = polygon[i + 1]
            val ax = (a.lon - lon) * metersPerDegLon
            val ay = (a.lat - lat) * metersPerDegLat
            val bx = (b.lon - lon) * metersPerDegLon
            val by = (b.lat - lat) * metersPerDegLat
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val d = if (lenSq < 0.25) {
                hypot(ax, ay)
            } else {
                val t = (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
                hypot(ax + t * dx, ay + t * dy)
            }
            if (d < best) best = d
        }
        return best
    }

    internal fun minDistanceToRouteMeters(
        lat: Double,
        lon: Double,
        patterns: List<RoutePattern>,
    ): Double? {
        val cosLat = cos(Math.toRadians(lat))
        val metersPerDegLat = 110_540.0
        val metersPerDegLon = 111_320.0 * cosLat
        var best = Double.POSITIVE_INFINITY
        var any = false
        for (pattern in patterns) {
            for (segment in pattern.segments) {
                if (segment.isEmpty()) continue
                if (segment.size == 1) {
                    val d = haversineMeters(lat, lon, segment[0].lat, segment[0].lon)
                    if (d < best) best = d
                    any = true
                    continue
                }
                for (i in 0 until segment.size - 1) {
                    val a = segment[i]
                    val b = segment[i + 1]
                    val ax = (a.lon - lon) * metersPerDegLon
                    val ay = (a.lat - lat) * metersPerDegLat
                    val bx = (b.lon - lon) * metersPerDegLon
                    val by = (b.lat - lat) * metersPerDegLat
                    val dx = bx - ax
                    val dy = by - ay
                    val lenSq = dx * dx + dy * dy
                    val d = if (lenSq < 0.25) {
                        hypot(ax, ay)
                    } else {
                        val t = (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
                        hypot(ax + t * dx, ay + t * dy)
                    }
                    if (d < best) best = d
                    any = true
                }
            }
        }
        return if (any) best else null
    }

    fun angleDiffDeg(a: Double, b: Double): Double =
        abs(((a - b + 540.0) % 360.0) - 180.0)
}
