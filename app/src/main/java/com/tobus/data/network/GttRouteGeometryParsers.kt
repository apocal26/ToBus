package com.tobus.data.network

import com.tobus.data.model.GeoPoint
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

internal object GttRouteGeometryParsers {

    fun parseMatoGraphQlResponse(
        jsonStr: String,
        targetLine: String,
        activeTripIds: Set<String> = emptySet(),
    ): List<RoutePattern> {
        val root = JSONObject(jsonStr)
        val routes = root.optJSONObject("data")?.optJSONArray("routes") ?: return emptyList()
        val result = mutableListOf<RoutePattern>()
        val cleanActiveTrips = activeTripIds
            .map { it.trim().substringAfterLast(":") }
            .filter { it.isNotEmpty() }
            .toHashSet()

        data class ScoredPattern(
            val pattern: RoutePattern,
            val liveMatches: Int,
            val todayTrips: Int,
            val totalTrips: Int,
        )

        val patternScoreComparator = compareBy<ScoredPattern> { it.liveMatches }
            .thenBy { it.todayTrips }
            .thenBy { it.totalTrips }
            .thenBy { it.pattern.stops.size }
            .thenBy { it.pattern.points.size }

        for (i in 0 until routes.length()) {
            val routeObj = routes.optJSONObject(i) ?: continue
            val shortName = routeObj.optString("shortName", "").trim().uppercase()
            if (shortName != targetLine && GtfsRtProtobufParser.normalizeGttLineCode(shortName) != targetLine) {
                continue
            }
            val patterns = routeObj.optJSONArray("patterns") ?: continue
            val bestByDir = mutableMapOf<Int, ScoredPattern>()
            for (p in 0 until patterns.length()) {
                val pObj = patterns.optJSONObject(p) ?: continue
                val dirId = pObj.optInt("directionId", p % 2).coerceIn(0, 1)

                val pts = mutableListOf<GeoPoint>()
                val encoded = pObj.optJSONObject("patternGeometry")?.optString("points", "").orEmpty()
                if (encoded.isNotBlank()) {
                    pts.addAll(decodeGooglePolyline(encoded))
                }
                if (pts.size < 2) {
                    val geom = pObj.optJSONArray("geometry")
                    if (geom != null) {
                        for (g in 0 until geom.length()) {
                            val gObj = geom.optJSONObject(g) ?: continue
                            val lat = gObj.optDouble("lat", Double.NaN)
                            val lon = gObj.optDouble("lon", Double.NaN)
                            if (!lat.isNaN() && !lon.isNaN()) pts.add(GeoPoint(lat, lon))
                        }
                    }
                }
                if (pts.size >= 2) {
                    val simplified = simplifySegment(pts, maxPts = 280)
                    val stopsArr = pObj.optJSONArray("stops")
                    val stopsList = mutableListOf<TransitStop>()
                    if (stopsArr != null) {
                        for (s in 0 until stopsArr.length()) {
                            val sObj = stopsArr.optJSONObject(s) ?: continue
                            val sLat = sObj.optDouble("lat", Double.NaN)
                            val sLon = sObj.optDouble("lon", Double.NaN)
                            if (sLat.isNaN() || sLon.isNaN()) continue
                            val rawId = sObj.optString("gtfsId", "").substringAfter(":")
                            val code = sObj.optString("code", "").ifBlank { rawId }
                            val sName = sObj.optString("name", "").ifBlank { "Fermata $code" }
                            stopsList.add(
                                TransitStop(
                                    stopId = rawId.ifBlank { code },
                                    stopCode = code,
                                    name = sName,
                                    lat = sLat,
                                    lon = sLon,
                                    directionId = dirId,
                                    sequence = s,
                                ),
                            )
                        }
                    }

                    val todayTripsArr = pObj.optJSONArray("tripsForDate")
                    val allTripsArr = pObj.optJSONArray("trips")
                    val todayCount = todayTripsArr?.length() ?: 0
                    val totalCount = allTripsArr?.length() ?: todayCount
                    var liveHits = 0
                    if (cleanActiveTrips.isNotEmpty()) {
                        val scanArr = todayTripsArr ?: allTripsArr
                        if (scanArr != null) {
                            for (t in 0 until scanArr.length()) {
                                val tid = scanArr.optJSONObject(t)?.optString("gtfsId", "")
                                    ?.substringAfterLast(":")?.trim()
                                if (!tid.isNullOrEmpty() && tid in cleanActiveTrips) {
                                    liveHits++
                                }
                            }
                        }
                    }

                    val candidate = ScoredPattern(
                        pattern = RoutePattern(
                            id = pObj.optString("code", pObj.optString("id", "mato_$p")),
                            name = pObj.optString("name", shortName),
                            directionId = dirId,
                            segments = listOf(simplified),
                            stops = stopsList,
                        ),
                        liveMatches = liveHits,
                        todayTrips = todayCount,
                        totalTrips = totalCount,
                    )
                    val existing = bestByDir[dirId]
                    if (existing == null || patternScoreComparator.compare(candidate, existing) > 0) {
                        bestByDir[dirId] = candidate
                    }
                }
            }
            result.addAll(bestByDir.values.map { it.pattern })
            if (result.isNotEmpty()) break
        }
        return result
    }

    fun parseOverpassRelations(jsonStr: String, lineCode: String): List<RoutePattern> {
        val root = JSONObject(jsonStr)
        val elements = root.optJSONArray("elements") ?: return emptyList()

        data class ScoredRelation(
            val isGtt: Boolean,
            val totalPoints: Int,
            val pattern: RoutePattern,
        )

        val candidates = mutableListOf<ScoredRelation>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            if (el.optString("type") != "relation") continue
            val members = el.optJSONArray("members") ?: continue

            val rawWays = mutableListOf<List<GeoPoint>>()
            for (m in 0 until members.length()) {
                val mem = members.optJSONObject(m) ?: continue
                if (mem.optString("type") != "way") continue
                val role = mem.optString("role", "")
                if (role.contains("platform", ignoreCase = true) || role.contains("stop", ignoreCase = true)) {
                    continue
                }
                val geom = mem.optJSONArray("geometry") ?: continue
                val pts = ArrayList<GeoPoint>(geom.length())
                for (g in 0 until geom.length()) {
                    val gObj = geom.optJSONObject(g) ?: continue
                    val lat = gObj.optDouble("lat", Double.NaN)
                    val lon = gObj.optDouble("lon", Double.NaN)
                    if (!lat.isNaN() && !lon.isNaN()) pts.add(GeoPoint(lat, lon))
                }
                if (pts.size >= 2) rawWays.add(pts)
            }

            if (rawWays.isEmpty()) continue
            val stitched = stitchConnectedWays(rawWays).map { simplifySegment(it, maxPts = 140) }
            val tags = el.optJSONObject("tags")
            val operator = tags?.optString("operator", "").orEmpty()
            val network = tags?.optString("network", "").orEmpty()
            val isGtt = operator.contains("GTT", ignoreCase = true) ||
                operator.contains("Gruppo Torinese", ignoreCase = true) ||
                network.contains("GTT", ignoreCase = true)
            val name = tags?.optString("name", "Linea $lineCode").orEmpty().ifBlank { "Linea $lineCode" }
            val totalPts = stitched.sumOf { it.size }
            candidates.add(
                ScoredRelation(
                    isGtt = isGtt,
                    totalPoints = totalPts,
                    pattern = RoutePattern(
                        id = "osm_${el.optLong("id", i.toLong())}",
                        name = name,
                        directionId = 0,
                        segments = stitched,
                    ),
                ),
            )
        }

        return candidates
            .sortedWith(compareByDescending<ScoredRelation> { it.isGtt }.thenByDescending { it.totalPoints })
            .take(2)
            .mapIndexed { idx, item -> item.pattern.copy(directionId = idx % 2) }
    }

    fun formatRomeYyyyMmDd(nowMillis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
            timeInMillis = nowMillis
        }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "%04d%02d%02d".format(y, m, d)
    }

    /**
     * Stitches consecutive OSM ways into clean continuous chains without drawing artificial
     * straight lines across gaps or reversed segments.
     */
    fun stitchConnectedWays(ways: List<List<GeoPoint>>): List<List<GeoPoint>> {
        val chains = mutableListOf<MutableList<GeoPoint>>()
        val thresholdDeg = 0.0012 // ~110m tolerance

        fun closeEnough(a: GeoPoint, b: GeoPoint): Boolean =
            abs(a.lat - b.lat) < thresholdDeg && abs(a.lon - b.lon) < thresholdDeg

        for (way in ways) {
            if (way.size < 2) continue
            val current = chains.lastOrNull()
            if (current == null) {
                chains.add(way.toMutableList())
                continue
            }
            when {
                closeEnough(current.last(), way.first()) -> current.addAll(way.drop(1))
                closeEnough(current.last(), way.last()) -> current.addAll(way.asReversed().drop(1))
                closeEnough(current.first(), way.last()) -> current.addAll(0, way.dropLast(1))
                closeEnough(current.first(), way.first()) -> current.addAll(0, way.asReversed().dropLast(1))
                else -> chains.add(way.toMutableList())
            }
        }
        return chains
    }

    /** Decodes a Google-encoded polyline string (1e5 precision) into [GeoPoint] coordinates. */
    fun decodeGooglePolyline(encoded: String): List<GeoPoint> {
        val poly = mutableListOf<GeoPoint>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0
        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                if (index >= len) break
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lat += dlat

            shift = 0
            result = 0
            do {
                if (index >= len) break
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
            lng += dlng

            poly.add(GeoPoint(lat / 1E5, lng / 1E5))
        }
        return poly
    }

    /** Downsamples dense polylines to at most [maxPts] vertices while always preserving endpoints. */
    fun simplifySegment(points: List<GeoPoint>, maxPts: Int = 140): List<GeoPoint> {
        if (points.size <= maxPts) return points
        val step = (points.size / maxPts).coerceAtLeast(1)
        val out = ArrayList<GeoPoint>(points.size / step + 2)
        var i = 0
        while (i < points.size) {
            out.add(points[i])
            i += step
        }
        if (out.last() != points.last()) out.add(points.last())
        return out
    }

    fun serializePatterns(patterns: List<RoutePattern>): String {
        val arr = JSONArray()
        for (p in patterns) {
            val segsArr = JSONArray()
            for (seg in p.segments) {
                val ptsArr = JSONArray()
                for (pt in seg) ptsArr.put(JSONArray().put(pt.lat).put(pt.lon))
                segsArr.put(ptsArr)
            }
            val stopsArr = JSONArray()
            for (st in p.stops) {
                stopsArr.put(
                    JSONObject()
                        .put("id", st.stopId)
                        .put("code", st.stopCode)
                        .put("name", st.name)
                        .put("lat", st.lat)
                        .put("lon", st.lon)
                        .put("dir", st.directionId)
                        .put("seq", st.sequence),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("dir", p.directionId)
                    .put("segs", segsArr)
                    .put("stops", stopsArr),
            )
        }
        return arr.toString()
    }

    fun parseCachedPatterns(raw: String): List<RoutePattern> {
        val arr = JSONArray(raw)
        val out = mutableListOf<RoutePattern>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val segsArr = obj.optJSONArray("segs") ?: continue
            val segments = mutableListOf<List<GeoPoint>>()
            for (s in 0 until segsArr.length()) {
                val ptsArr = segsArr.optJSONArray(s) ?: continue
                val pts = ArrayList<GeoPoint>(ptsArr.length())
                for (j in 0 until ptsArr.length()) {
                    val pair = ptsArr.optJSONArray(j) ?: continue
                    pts.add(GeoPoint(pair.getDouble(0), pair.getDouble(1)))
                }
                if (pts.size >= 2) segments.add(pts)
            }
            val stopsList = mutableListOf<TransitStop>()
            val stopsArr = obj.optJSONArray("stops")
            if (stopsArr != null) {
                for (k in 0 until stopsArr.length()) {
                    val sObj = stopsArr.optJSONObject(k) ?: continue
                    stopsList.add(
                        TransitStop(
                            stopId = sObj.optString("id"),
                            stopCode = sObj.optString("code"),
                            name = sObj.optString("name"),
                            lat = sObj.optDouble("lat"),
                            lon = sObj.optDouble("lon"),
                            directionId = sObj.optInt("dir", 0),
                            sequence = sObj.optInt("seq", k),
                        ),
                    )
                }
            }
            if (segments.isNotEmpty()) {
                out.add(
                    RoutePattern(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        directionId = obj.optInt("dir", 0),
                        segments = segments,
                        stops = stopsList,
                    ),
                )
            }
        }
        return out
    }
}
