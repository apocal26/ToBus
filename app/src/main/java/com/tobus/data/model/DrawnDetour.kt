package com.tobus.data.model

import androidx.compose.runtime.Immutable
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
data class DetourAtStop(val lineCode: String, val kind: Kind) {
    enum class Kind { SKIPPED, SERVED_FOR_NOW, MAYBE_SERVED }
}

object DrawnDetours {
    /** The check runs seven times a day: after two days without it, better GTT's plain notice than an old drawing. */
    private const val MAX_FILE_AGE_SECONDS = 48L * 3600L

    /** Some lines do not run at the weekend or at Christmas: their detour is not seen for days, and is still there after. */
    private const val MAX_UNSEEN_SECONDS = 7L * 86_400L

    /** How far from the drawn route the two ends may be; beyond that the app has another version of the route. */
    private const val JOIN_METERS = 45.0

    private const val VERSION = 1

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
                detour.skippedStops.any { it.isHere() } -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.SKIPPED)
                extra?.isDeclaredByGtt == true -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.SERVED_FOR_NOW)
                extra != null -> DetourAtStop(detour.lineCode, DetourAtStop.Kind.MAYBE_SERVED)
                else -> null
            }
        }.distinct()
    }
}
