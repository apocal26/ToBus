package com.tobus.data.realtime.cache

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

internal data class MovementRecord(
    val lineCode: String,
    val anchorLat: Double,
    val anchorLon: Double,
    val lastLat: Double,
    val lastLon: Double,
    val lastMovedAtMillis: Long?,
    val firstSeenAtPositionMillis: Long,
    val lastObservedAtMillis: Long,
    val inferredBearing: Float? = null,
    val lastAnchorDistMeters: Double = 0.0,
    val lastStepMovedForward: Boolean = false,
    val tripId: String? = null,
    /** Whether [inferredBearing] was seen while the vehicle was really moving. Not saved: after a restart it must be seen again. */
    val isBearingFromMotion: Boolean = false,
)

/**
 * Handles compact JSON/TSV disk caches owned by [GttRealtimeRepository] for:
 * - validated widget line vehicle snapshots (`widget_line_vehicles_v1.json`)
 * - vehicle stationary/movement state (`vehicle_movement_state_v1.json`)
 * - active line summary cache (`active_lines_v1.tsv`)
 */
internal class GttRepositoryDiskCache(
    private val cacheDir: File,
) {
    private val widgetVehiclesCacheFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(cacheDir, "widget_line_vehicles_v1.json")
    }
    private val movementStateCacheFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(cacheDir, "vehicle_movement_state_v1.json")
    }
    private val activeLinesCacheFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(cacheDir, "active_lines_v1.tsv")
    }

    @Volatile
    private var lastMovementStateSavedAtMillis: Long = 0L

    fun clearAll(): Int {
        var deleted = 0
        runCatching { if (activeLinesCacheFile.exists() && activeLinesCacheFile.delete()) deleted++ }
        runCatching { if (widgetVehiclesCacheFile.exists() && widgetVehiclesCacheFile.delete()) deleted++ }
        runCatching { if (movementStateCacheFile.exists() && movementStateCacheFile.delete()) deleted++ }
        return deleted
    }

    fun loadMovementRecords(nowMillis: Long): List<Pair<String, MovementRecord>> {
        val out = ArrayList<Pair<String, MovementRecord>>()
        runCatching {
            val file = movementStateCacheFile
            if (!file.exists()) return@runCatching
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("records") ?: return@runCatching
            val cutoff = nowMillis - MOVEMENT_STATE_DISK_TTL_MS
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val vid = obj.optString("vid").trim()
                if (vid.isEmpty()) continue
                val obsAt = obj.optLong("obs", 0L)
                if (obsAt < cutoff) continue
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (!lat.isFinite() || !lon.isFinite()) continue
                val firstAt = obj.optLong("first", obsAt)
                val movedAt = if (obj.has("moved")) obj.optLong("moved") else null
                val savedTrip = obj.optString("trip").takeIf { it.isNotBlank() }
                out.add(
                    vid to MovementRecord(
                        lineCode = obj.optString("line"),
                        anchorLat = lat,
                        anchorLon = lon,
                        lastLat = lat,
                        lastLon = lon,
                        lastMovedAtMillis = movedAt,
                        firstSeenAtPositionMillis = firstAt,
                        lastObservedAtMillis = obsAt,
                        tripId = savedTrip,
                    ),
                )
            }
        }
        return out
    }

    fun maybePersistMovementState(
        records: Map<String, MovementRecord>,
        nowMillis: Long,
    ) {
        if (nowMillis - lastMovementStateSavedAtMillis < MOVEMENT_STATE_SAVE_INTERVAL_MS) return
        lastMovementStateSavedAtMillis = nowMillis
        runCatching {
            val cutoff = nowMillis - MOVEMENT_STATE_DISK_TTL_MS
            val arr = JSONArray()
            var count = 0
            for ((vid, rec) in records) {
                if (rec.lastObservedAtMillis < cutoff) continue
                arr.put(
                    JSONObject().apply {
                        put("vid", vid)
                        put("line", rec.lineCode)
                        put("lat", rec.anchorLat)
                        put("lon", rec.anchorLon)
                        put("first", rec.firstSeenAtPositionMillis)
                        put("obs", rec.lastObservedAtMillis)
                        if (rec.lastMovedAtMillis != null) put("moved", rec.lastMovedAtMillis)
                        if (!rec.tripId.isNullOrBlank()) put("trip", rec.tripId)
                    },
                )
                if (++count >= 450) break
            }
            val root = JSONObject().apply {
                put("savedAt", nowMillis)
                put("records", arr)
            }
            movementStateCacheFile.writeText(root.toString())
        }
    }

    fun saveWidgetLineVehiclesCache(
        lineCode: String,
        fetchedAtMillis: Long,
        vehicles: List<BusVehicle>,
        confirmedEmpty: Boolean = false,
    ) {
        runCatching {
            val arr = JSONArray()
            vehicles.filterNot { it.isMqttRetained }.forEach { v ->
                arr.put(
                    JSONObject().apply {
                        put("entityId", v.entityId)
                        put("vehicleId", v.vehicleId)
                        put("label", v.label)
                        put("rawRouteId", v.rawRouteId)
                        put("lineCode", v.lineCode)
                        if (v.tripId != null) put("tripId", v.tripId)
                        if (v.directionId != null) put("directionId", v.directionId)
                        put("lat", v.latitude)
                        put("lon", v.longitude)
                        if (v.bearing != null) put("bearing", v.bearing.toDouble())
                        if (v.speedKmh != null) put("speedKmh", v.speedKmh.toDouble())
                        put("ts", v.timestampSeconds)
                        if (v.stopId != null) put("stopId", v.stopId)
                        put("sourceName", v.sourceName)
                        val srcs = JSONArray()
                        v.contributingSources.forEach { srcs.put(it) }
                        put("sources", srcs)
                        if (v.stationarySinceMillis != null) put("statSince", v.stationarySinceMillis)
                        if (v.lastMovedAtMillis != null) put("movedAt", v.lastMovedAtMillis)
                    },
                )
            }
            val root = JSONObject().apply {
                put("lineCode", lineCode.trim().uppercase())
                put("fetchedAtMillis", fetchedAtMillis)
                put("confirmedEmpty", confirmedEmpty && arr.length() == 0)
                put("vehicles", arr)
            }
            widgetVehiclesCacheFile.writeText(root.toString())
        }
    }

    fun loadFreshWidgetLineVehicles(
        lineCode: String,
        maxAgeMillis: Long = 5 * 60_000L,
    ): Pair<Long, List<BusVehicle>>? {
        return runCatching {
            val file = widgetVehiclesCacheFile
            if (!file.exists()) return null
            val root = JSONObject(file.readText())
            val cachedLine = root.optString("lineCode").trim().uppercase()
            if (!cachedLine.equals(lineCode.trim().uppercase(), ignoreCase = true)) return null
            val fetchedAt = root.optLong("fetchedAtMillis", 0L)
            if (fetchedAt <= 0L || System.currentTimeMillis() - fetchedAt > maxAgeMillis) return null
            val confirmedEmpty = root.optBoolean("confirmedEmpty", false)
            val arr = root.optJSONArray("vehicles") ?: return null
            val list = ArrayList<BusVehicle>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lat = obj.optDouble("lat", Double.NaN)
                val lon = obj.optDouble("lon", Double.NaN)
                if (!lat.isFinite() || !lon.isFinite()) continue
                val srcName = obj.optString("sourceName", "Cache")
                val sourcesArr = obj.optJSONArray("sources")
                val contributing = LinkedHashSet<String>()
                if (sourcesArr != null) {
                    for (sIdx in 0 until sourcesArr.length()) {
                        val s = sourcesArr.optString(sIdx).trim()
                        if (s.isNotEmpty()) contributing.add(s)
                    }
                }
                if (contributing.isEmpty()) contributing.add(srcName)
                list.add(
                    BusVehicle(
                        entityId = obj.optString("entityId"),
                        vehicleId = obj.optString("vehicleId"),
                        label = obj.optString("label"),
                        rawRouteId = obj.optString("rawRouteId"),
                        lineCode = obj.optString("lineCode"),
                        tripId = obj.optString("tripId").takeIf { it.isNotBlank() },
                        directionId = if (obj.has("directionId")) obj.optInt("directionId") else null,
                        latitude = lat,
                        longitude = lon,
                        bearing = if (obj.has("bearing")) obj.optDouble("bearing").toFloat() else null,
                        speedKmh = if (obj.has("speedKmh")) obj.optDouble("speedKmh").toFloat() else null,
                        timestampSeconds = obj.optLong("ts", fetchedAt / 1000L),
                        stopId = obj.optString("stopId").takeIf { it.isNotBlank() },
                        status = VehicleStopStatus.IN_TRANSIT_TO,
                        sourceName = srcName,
                        contributingSources = contributing,
                        lastMovedAtMillis = if (obj.has("movedAt")) obj.optLong("movedAt") else null,
                        stationarySinceMillis = if (obj.has("statSince")) obj.optLong("statSince") else null,
                        fetchedAtMillis = fetchedAt,
                    ),
                )
            }
            if (list.isEmpty() && !confirmedEmpty) null else fetchedAt to list
        }.getOrNull()
    }

    fun getCachedActiveLinesFast(
        staticRouteStore: GttStaticRouteStore,
        maxAgeMillis: Long = ACTIVE_LINES_CACHE_TTL_MS,
    ): List<LineSummary> {
        val file = activeLinesCacheFile
        val isFresh = file.exists() && (System.currentTimeMillis() - file.lastModified() <= maxAgeMillis)
        if (isFresh) {
            val freshLines = readActiveLinesTsv(file, zeroCountsOnly = false)
            if (freshLines.isNotEmpty()) return freshLines
        }
        val staticFast = staticRouteStore.getCachedLineCatalogFast()
        if (staticFast.isNotEmpty()) return staticFast
        if (file.exists()) {
            return readActiveLinesTsv(file, zeroCountsOnly = true)
        }
        return emptyList()
    }

    /** When the counts given by [getCachedActiveLinesFast] were read from the feeds; 0 = nothing saved. */
    fun activeLinesSavedAtMillis(): Long = activeLinesCacheFile.lastModified()

    fun saveActiveLinesCache(lines: List<LineSummary>) {
        runCatching {
            val sb = StringBuilder(lines.size * 10)
            for (item in lines) {
                sb.append(item.lineCode).append('\t').append(item.activeVehicleCount).append('\n')
            }
            activeLinesCacheFile.writeText(sb.toString())
        }
    }

    private fun readActiveLinesTsv(file: File, zeroCountsOnly: Boolean): List<LineSummary> {
        return runCatching {
            val out = ArrayList<LineSummary>(120)
            file.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val code = line.substring(0, tab).trim()
                    val count = line.substring(tab + 1).trim().toIntOrNull() ?: continue
                    if (code.isNotEmpty() && count >= 0) {
                        out.add(
                            LineSummary(
                                lineCode = code,
                                rawRouteIds = setOf(code),
                                activeVehicleCount = if (zeroCountsOnly) 0 else count,
                            ),
                        )
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    companion object {
        /**
         * How long a "N vehicles on this line" count can be shown as current. It was 24 hours: opening
         * the app offline in the morning listed last night's counts as "active now". After this time
         * only the list of lines is reused, never the numbers.
         */
        const val ACTIVE_LINES_CACHE_TTL_MS = 5L * 60L * 1000L
        const val MOVEMENT_STATE_DISK_TTL_MS = 45L * 60L * 1000L
        private const val MOVEMENT_STATE_SAVE_INTERVAL_MS = 30_000L
    }
}
