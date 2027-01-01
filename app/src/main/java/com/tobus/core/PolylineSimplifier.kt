// Polyline downsampling shared across GTFS static route extraction and Overpass geometry parsing.
package com.tobus.core

/** Downsamples dense polylines to at most [maxPts] vertices while always preserving endpoints. */
fun <T> simplifyPolyline(points: List<T>, maxPts: Int): List<T> {
    if (points.size <= maxPts) return points
    val step = (points.size / maxPts).coerceAtLeast(1)
    val out = ArrayList<T>(points.size / step + 2)
    var i = 0
    while (i < points.size) {
        out.add(points[i])
        i += step
    }
    if (out.last() != points.last()) out.add(points.last())
    return out
}
