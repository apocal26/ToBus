package com.tobus.data.model.detours

import androidx.compose.runtime.Immutable
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import kotlin.math.cos
import kotlin.math.hypot
import org.json.JSONObject

/**
 * A detour as the vehicles are really driving it, worked out by `tools/detours` (docs/DEVIAZIONI.md): GTT only describes detours in
 * words. It is an estimate and the app always says so.
 */
@Immutable
data class DrawnDetour(
    val id: String,
    val lineCode: String,
    val directionId: Int,
    /** The GTT notice that confirms it: when GTT withdraws it, the drawing goes too. */
    val noticeId: String,
    /** End of the notice, 0 if GTT gives none. */
    val untilEpochSeconds: Long,
    /** Last time a vehicle was seen driving it. */
    val seenEpochSeconds: Long,
    val path: List<GeoPoint>,
    /** The stretch of the normal route nobody drives for now. */
    val replaced: List<GeoPoint>,
    /** Stops of the line that are far from the new road. */
    val skippedStops: List<DetourStop>,
    /** Stops of other lines along the new road. */
    val extraStops: List<DetourStop>,
)

@Immutable
data class DetourStop(
    val stop: TransitStop,
    /** GTT's notice says it is served. Without that it is only a stop the bus passes: never to be called served. */
    val isDeclaredByGtt: Boolean,
)

/** What a detour means for one stop. */
@Immutable
data class DetourAtStop(val lineCode: String, val kind: Kind, val noticeId: String = "") {
    enum class Kind { SKIPPED, SERVED_FOR_NOW, MAYBE_SERVED }
}

object DrawnDetours {
    /** The check runs seven times a day: after two days without it, better GTT's plain notice than an old drawing. */
    private const val MAX_FILE_AGE_SECONDS = 48L * 3600L

    /** Some lines do not run at the weekend or at Christmas: their detour is not seen for days, and is still there after. */
    private const val MAX_UNSEEN_SECONDS = 7L * 86_400L

    /** How far from the drawn route the two ends may be; beyond that the app has another version of the route. */
    private const val JOIN_METERS = 45.0

    /** How long the detour runs along the route before leaving it and after coming back, in the drawing. */
    private const val JOIN_LEAD_METERS = 14.0

    private const val JOG_METERS = 6.0

    private const val VERSION = 1

    /** The two carriageways of a wide avenue are one street, for [leftOutOnce]. */
    private const val SAME_STREET_METERS = 28.0
    private const val SAME_STREET_STEP_METERS = 10.0

    /** As in [DetoursDrivenNoMore]: nearer than this to the stretch left out, a vehicle is on its normal route. */
    private const val OFF_ROUTE_METERS = 60.0

    private const val ON_DETOUR_METERS = 45.0

    /** [bus] is on the road of one of [detours], of its own line and direction. */
    fun isDrivenBy(bus: BusVehicle, detours: List<DrawnDetour>): Boolean {
        val place = GeoPoint(bus.latitude, bus.longitude)
        return detours.any { detour ->
            bus.lineCode.equals(detour.lineCode, ignoreCase = true) &&
                (bus.directionId == null || bus.directionId == detour.directionId) &&
                alongAndAway(place, detour.path).second <= ON_DETOUR_METERS &&
                (detour.replaced.size < 2 || alongAndAway(place, detour.replaced).second > OFF_ROUTE_METERS)
        }
    }

    /** The published file, or empty for anything wrong, too old, or of a version this app does not know. */
    fun parse(json: String, lineCodeOf: (String) -> String, nowSeconds: Long): List<DrawnDetour> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        if (root.optInt("version") != VERSION) return emptyList()
        if (nowSeconds - root.optLong("checked") > MAX_FILE_AGE_SECONDS) return emptyList()
        val list = root.optJSONArray("detours") ?: return emptyList()
        return (0 until list.length()).mapNotNull { index ->
            // One broken detour must not hide the others
            runCatching {
                val item = list.getJSONObject(index)
                val direction = item.getInt("direction")
                fun points(key: String): List<GeoPoint> {
                    val array = item.getJSONArray(key)
                    return (0 until array.length()).map { i -> array.getJSONArray(i).let { GeoPoint(it.getDouble(0), it.getDouble(1)) } }
                }
                fun stops(key: String): List<DetourStop> {
                    val array = item.getJSONArray(key)
                    return (0 until array.length()).map { i ->
                        val stop = array.getJSONObject(i)
                        val at = stop.getJSONArray("at")
                        DetourStop(
                            stop = TransitStop(
                                stopId = stop.getString("id"),
                                stopCode = stop.getString("code"),
                                name = stop.getString("name"),
                                lat = at.getDouble(0),
                                lon = at.getDouble(1),
                                directionId = direction,
                            ),
                            isDeclaredByGtt = stop.optBoolean("declared"),
                        )
                    }
                }
                DrawnDetour(
                    id = item.getString("id"),
                    lineCode = lineCodeOf(item.getString("route")),
                    directionId = direction,
                    noticeId = item.getString("notice"),
                    untilEpochSeconds = item.optLong("until"),
                    seenEpochSeconds = item.getLong("seen"),
                    path = points("path"),
                    replaced = points("replaced"),
                    skippedStops = stops("skipped"),
                    extraStops = stops("extra"),
                )
            }.getOrNull()?.takeIf { it.path.size >= 2 && nowSeconds - it.seenEpochSeconds <= MAX_UNSEEN_SECONDS }
        }
    }

    /** Only the detours whose notice is still there. [alerts] is null when GTT has not answered: then the end it gave decides. */
    fun stillAnnounced(detours: List<DrawnDetour>, alerts: List<ServiceAlertInfo>?, nowSeconds: Long): List<DrawnDetour> {
        if (detours.isEmpty()) return detours
        val active = alerts?.filter { it.isActiveNow(nowSeconds) }?.mapTo(HashSet()) { it.id }
        return detours.filter { (it.untilEpochSeconds == 0L || it.untilEpochSeconds >= nowSeconds) && (active == null || it.noticeId in active) }
    }

    /**
     * Those that fit the routes on the map. The map may have another version of the route than the one the detour was worked out on (GTT
     * changes the timetable, or MaTO answers instead): if the ends do not touch the route in the right order, or the route already goes
     * that way, nothing is drawn.
     */
    fun fitting(detours: List<DrawnDetour>, lineCode: String, patterns: List<RoutePattern>): List<DrawnDetour> {
        if (detours.isEmpty() || patterns.isEmpty()) return emptyList()
        return detours.filter { detour ->
            detour.lineCode.equals(lineCode.trim(), ignoreCase = true) &&
                patterns.any { it.directionId == detour.directionId && fits(detour, it.segments) }
        }
    }

    /**
     * The road of the detour with its two ends on the route it leaves and comes back to, plus the last metres of that route: only for
     * drawing. The ends come from where vehicles were seen, 6 and 10 metres off on the real 68+ of 30/12/2026, and the gap looked like
     * a mistake. Running together for a moment, the two lines also bend as one.
     */
    fun joinedToRoute(detour: DrawnDetour, patterns: List<RoutePattern>): List<GeoPoint> {
        val route = routeOf(detour, patterns) ?: return withoutJogs(detour.path)
        val (leaves, returns) = leavesAndReturns(detour, route)
        return stretch(route, leaves - JOIN_LEAD_METERS, leaves) + withoutJogs(detour.path) + stretch(route, returns, returns + JOIN_LEAD_METERS)
    }

    private fun routeOf(detour: DrawnDetour, patterns: List<RoutePattern>): List<GeoPoint>? =
        patterns.firstOrNull { it.directionId == detour.directionId && fits(detour, it.segments) }?.segments?.flatten()

    /** Metres along [route] where the detour leaves it and where it comes back. */
    private fun leavesAndReturns(detour: DrawnDetour, route: List<GeoPoint>): Pair<Double, Double> {
        val leaves = alongAndAway(detour.path.first(), route).first
        return leaves to alongAndAway(detour.path.last(), route, from = leaves).first
    }

    /** The stretch nobody drives for now, cut from the very line on the map: the published one lay a few metres beside it. */
    fun leftOut(detour: DrawnDetour, patterns: List<RoutePattern>): List<GeoPoint> {
        val route = routeOf(detour, patterns) ?: return detour.replaced
        val (leaves, returns) = leavesAndReturns(detour, route)
        return stretch(route, leaves, returns)
    }

    /**
     * [leftOut] of each detour, a street only once: the two directions mostly leave out the same one, and two dashed lines side by side
     * ran into each other. Each road comes with the place of its detour in [detours]; the first ones keep theirs whole.
     */
    fun leftOutOnce(detours: List<DrawnDetour>, patterns: List<RoutePattern>): List<Pair<Int, List<GeoPoint>>> {
        val kept = ArrayList<Pair<Int, List<GeoPoint>>>()
        detours.forEachIndexed { index, detour ->
            val road = leftOut(detour, patterns)
            val before = kept.map { it.second }
            if (before.isEmpty()) {
                if (road.size >= 2) kept += index to road
                return@forEachIndexed
            }
            val steps = (lengthOf(road) / SAME_STREET_STEP_METERS).toInt()
            val points = (0 until steps).mapNotNull { stretch(road, it * SAME_STREET_STEP_METERS, (it + 1) * SAME_STREET_STEP_METERS).firstOrNull() } + road.takeLast(1)
            var piece = ArrayList<GeoPoint>()
            fun keepPiece() {
                // Without the points of the steps: the dashes start again at each one, and came out as a hatching
                if (piece.size >= 2) kept += index to withoutJogs(piece)
                piece = ArrayList()
            }
            for (point in points) {
                if (before.none { alongAndAway(point, it).second < SAME_STREET_METERS }) piece += point else keepPiece()
            }
            keepPiece()
        }
        return kept
    }

    /** [pattern] without the stretches left out, or the same one if no detour touches it. Only for drawing. */
    fun withoutLeftOut(pattern: RoutePattern, detours: List<DrawnDetour>): RoutePattern {
        val route = pattern.segments.singleOrNull() ?: return pattern
        val gaps = detours.filter { it.directionId == pattern.directionId && fits(it, pattern.segments) }
            .map { leavesAndReturns(it, route) }.sortedBy { it.first }
        if (gaps.isEmpty()) return pattern
        val pieces = ArrayList<List<GeoPoint>>()
        var from = 0.0
        for ((leaves, returns) in gaps) {
            if (leaves > from) pieces += stretch(route, from, leaves)
            from = maxOf(from, returns)
        }
        pieces += stretch(route, from, lengthOf(route))
        return pattern.copy(segments = pieces.filter { it.size >= 2 })
    }

    /** The same stretches as shares of the length of the line, for the tracing of a new line. */
    fun gapShares(directionId: Int, detours: List<DrawnDetour>, patterns: List<RoutePattern>): List<ClosedFloatingPointRange<Float>> =
        detours.filter { it.directionId == directionId }.mapNotNull { detour ->
            val route = routeOf(detour, patterns) ?: return@mapNotNull null
            val total = lengthOf(route)
            val (leaves, returns) = leavesAndReturns(detour, route)
            (leaves / total).toFloat()..(returns / total).toFloat()
        }.sortedBy { it.start }

    /**
     * The part of the time a line takes to trace itself in which this detour is traced: it starts when the pen gets to where the detour
     * leaves the route and goes at the same pace. Null if it does not fit the route.
     */
    fun traceWindow(detour: DrawnDetour, patterns: List<RoutePattern>): ClosedFloatingPointRange<Float>? {
        val route = patterns.firstOrNull { it.directionId == detour.directionId && fits(detour, it.segments) }?.segments?.flatten() ?: return null
        val total = lengthOf(route)
        val from = (alongAndAway(detour.path.first(), route).first / total).toFloat()
        return from..(from + (lengthOf(detour.path) / total).toFloat()).coerceAtMost(1f)
    }

    private fun lengthOf(points: List<GeoPoint>): Double = points.zipWithNext { a, b ->
        hypot((b.lon - a.lon) * 111_195.0 * cos(Math.toRadians(a.lat)), (b.lat - a.lat) * 111_195.0)
    }.sum()

    /** Without the corners smaller than a carriageway: where a vehicle changed side of a street the line showed a notch (68+, 5 metres). */
    private fun withoutJogs(path: List<GeoPoint>): List<GeoPoint> {
        if (path.size < 3) return path
        val ends = listOf(path.first(), path.last())
        val (index, away) = (1 until path.size - 1).map { it to alongAndAway(path[it], ends).second }.maxBy { it.second }
        if (away <= JOG_METERS) return ends
        return withoutJogs(path.subList(0, index + 1)) + withoutJogs(path.subList(index, path.size)).drop(1)
    }

    /** The part of [route] between two distances from its start. */
    private fun stretch(route: List<GeoPoint>, from: Double, to: Double): List<GeoPoint> {
        val out = ArrayList<GeoPoint>()
        var along = 0.0
        for (i in 0 until route.size - 1) {
            val (a, b) = route[i] to route[i + 1]
            val length = hypot((b.lon - a.lon) * 111_195.0 * cos(Math.toRadians(a.lat)), (b.lat - a.lat) * 111_195.0)
            fun at(meters: Double) = ((meters - along) / length).let { GeoPoint(a.lat + (b.lat - a.lat) * it, a.lon + (b.lon - a.lon) * it) }
            if (length > 0.0 && along + length >= from && along <= to) {
                if (out.isEmpty()) out += at(from.coerceAtLeast(along))
                out += at(to.coerceAtMost(along + length))
            }
            along += length
        }
        return out
    }

    private fun fits(detour: DrawnDetour, segments: List<List<GeoPoint>>): Boolean {
        val route = segments.flatten()
        if (route.size < 2) return false
        val start = alongAndAway(detour.path.first(), route)
        val end = alongAndAway(detour.path.last(), route, from = start.first)
        if (start.second > JOIN_METERS || end.second > JOIN_METERS || end.first <= start.first) return false
        return detour.path.any { alongAndAway(it, route).second > JOIN_METERS }
    }

    /** Metres along [route] of its point nearest to [p] (after [from]) and how far that is. */
    internal fun alongAndAway(p: GeoPoint, route: List<GeoPoint>, from: Double = 0.0): Pair<Double, Double> {
        val metersPerLon = 111_195.0 * cos(Math.toRadians(p.lat))
        fun x(q: GeoPoint) = (q.lon - p.lon) * metersPerLon
        fun y(q: GeoPoint) = (q.lat - p.lat) * 111_195.0
        var along = 0.0
        var best = 0.0 to Double.MAX_VALUE
        for (i in 0 until route.size - 1) {
            val ax = x(route[i]); val ay = y(route[i])
            val dx = x(route[i + 1]) - ax; val dy = y(route[i + 1]) - ay
            val length = hypot(dx, dy)
            if (length > 0.0) {
                val t = (-(ax * dx + ay * dy) / (length * length)).coerceIn(0.0, 1.0)
                val away = hypot(ax + t * dx, ay + t * dy)
                val at = along + t * length
                if (at >= from && away < best.second) best = at to away
            }
            along += length
        }
        return best
    }

    /** What the detours in force mean for the stop with this public number, one line each. */
    fun at(stopNumber: String, detours: List<DrawnDetour>): List<DetourAtStop> {
        val number = stopNumber.trim().trimStart('0')
        if (number.isEmpty()) return emptyList()
        fun DetourStop.isHere() = stop.stopCode.trim().trimStart('0') == number
        return detours.mapNotNull { detour ->
            val extra = detour.extraStops.firstOrNull { it.isHere() }
            when {
                detour.skippedStops.any { it.isHere() } -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.SKIPPED, detour.noticeId)
                extra?.isDeclaredByGtt == true -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.SERVED_FOR_NOW, detour.noticeId)
                extra != null -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.MAYBE_SERVED, detour.noticeId)
                else -> null
            }
        }.distinct()
    }
}
