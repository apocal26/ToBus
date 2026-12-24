package com.tobus.data.network

import com.tobus.data.model.BusVehicle
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers which lines have been seen with at least one live vehicle in the last [RETENTION_DAYS] days.
 *
 * Why it exists: "no vehicle of this line anywhere in Turin" has two opposite meanings.
 * - On a line GTT normally tracks, the run is probably not operating: showing it creates a phantom.
 * - Many lines (e.g. 40, 70, 41, 1510) never publish positions at all, so it says nothing about the run.
 *   Hiding those made real timetable runs vanish from the board 15 minutes before their arrival.
 *
 * Measured on 24/12/2026, 14:50-15:30, 80 readings of the GTT feed: 34 lines with runs in progress never had
 * a vehicle, while tracked lines were left without vehicles in only 4 of 6161 line readings with runs in progress.
 *
 * Lines are learnt from the feed instead of being listed in the code, because GTT can start or stop tracking
 * a line at any time. Losing the file is harmless: it is rebuilt from the next city-wide reading.
 */
internal class LiveTrackedLines(private val file: File) {

    /** Line code (upper case) -> last day it was seen live, as days since epoch. */
    private val lastSeenDay: ConcurrentHashMap<String, Long> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { load() }

    /** Call off the main thread: it writes the file, but only when a line is new or first seen today. */
    fun record(vehicles: List<BusVehicle>, nowMillis: Long) {
        val today = nowMillis / DAY_MILLIS
        var changed = false
        for (vehicle in vehicles) {
            for (key in keysOf(vehicle)) {
                if (lastSeenDay.put(key, today) != today) changed = true
            }
        }
        if (changed) save(today)
    }

    fun isTracked(lineCode: String, nowMillis: Long): Boolean {
        val day = lastSeenDay[canonical(lineCode)] ?: return false
        return nowMillis / DAY_MILLIS - day <= RETENTION_DAYS
    }

    /**
     * True when arrival alerts, which follow only vehicles with a live position, cannot work on this line.
     *
     * Needs a normal daytime picture first: right after installing, or at night, few lines are known and "never seen"
     * would wrongly accuse lines that are simply not running (82 lines had vehicles on 24/12/2026 afternoon).
     */
    fun looksUntracked(lineCode: String, nowMillis: Long): Boolean {
        if (lineCode.isBlank() || isTracked(lineCode, nowMillis)) return false
        val today = nowMillis / DAY_MILLIS
        return lastSeenDay.values.count { today - it <= RETENTION_DAYS } >= MIN_KNOWN_LINES
    }

    fun clear() {
        lastSeenDay.clear()
        runCatching { file.delete() }
    }

    /** Same two keys used by the reconciler to group vehicles by line. */
    private fun keysOf(vehicle: BusVehicle): Set<String> = setOf(
        canonical(vehicle.lineCode),
        canonical(vehicle.rawRouteId),
    ).filterTo(HashSet()) { it.isNotEmpty() && it != "?" }

    /**
     * GTT names three families differently in the vehicle feed (route_id) and on boards or timetables:
     * ST1/ST2 = "STAR 1/2", 13B = "13+", 68B = "68+" (all routes of the 24/12/2026 GTFS compared).
     * Treating them as one line avoids calling a tracked line untracked.
     */
    private fun canonical(lineCode: String): String {
        val code = GtfsRtProtobufParser.normalizeGttLineCode(lineCode).trim().uppercase()
        return when {
            code.startsWith("STAR") -> "ST" + code.removePrefix("STAR")
            code.endsWith("+") -> code.dropLast(1) + "B"
            else -> code
        }
    }

    private fun load(): ConcurrentHashMap<String, Long> {
        val out = ConcurrentHashMap<String, Long>()
        runCatching {
            if (file.exists()) {
                file.forEachLine { row ->
                    val day = row.substringAfter('\t', "").toLongOrNull()
                    if (day != null) out[row.substringBefore('\t')] = day
                }
            }
        }
        return out
    }

    @Synchronized
    private fun save(today: Long) {
        runCatching {
            file.writeText(
                lastSeenDay.entries
                    .filter { today - it.value <= RETENTION_DAYS }
                    .joinToString("\n") { "${it.key}\t${it.value}" },
            )
        }
    }

    companion object {
        const val FILE_NAME = "live_tracked_lines_v1.tsv"
        private const val DAY_MILLIS = 86_400_000L
        private const val RETENTION_DAYS = 14L
        private const val MIN_KNOWN_LINES = 40
    }
}
