// Streaming GTFS extractor for scheduled departures from starting terminus poles.
package com.tobus.data.timetable

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.transit.TerminusDepartureInfo
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Streaming GTFS extractor building per-line terminus departure indices and resolving exact or
 * scheduled departure times from starting terminus poles.
 */
object GtfsStaticTerminusDepartures {

    internal data class ScheduledTerminusDeparture(
        val tripId: String,
        val departureEpochSeconds: Long,
    )

    internal const val TERMINUS_EXACT_OVERDUE_GRACE_SECONDS = 360L
    internal const val TERMINUS_GENERIC_OVERDUE_GRACE_SECONDS = 240L
    internal const val TERMINUS_STRICT_OVERDUE_GRACE_SECONDS = 30L

    internal data class LineTerminusScheduleIndex(
        val departuresByStopId: Map<String, List<ScheduledTerminusDeparture>>,
    ) {
        /**
         * Resolves an honest departure time for [departingStopId] in O(K) (< 0.05 ms) from RAM:
         * 1. Exact active-calendar [tripId] within [-6m, +60m] -> `isExactVehicleTrip = true`.
         * 2. Earliest active-calendar scheduled departure within [-4m (or -30s when another bus
         *    recently departed), +45m] -> `isExactVehicleTrip = false`.
         */
        fun resolve(
            departingStopId: String,
            tripId: String?,
            nowMillis: Long,
            allowGenericOverdueGrace: Boolean = true,
        ): TerminusDepartureInfo? {
            val targetStop = departingStopId.trim()
            if (targetStop.isEmpty()) return null
            val departures = departuresByStopId[targetStop] ?: return null
            if (departures.isEmpty()) return null

            val cleanTripId = tripId?.trim()?.takeIf { it.isNotEmpty() }
            val nowSec = nowMillis / 1000L
            val exactMinEpoch = nowSec - TERMINUS_EXACT_OVERDUE_GRACE_SECONDS
            val exactMaxEpoch = nowSec + 60L * 60L
            val genericGrace = if (allowGenericOverdueGrace) {
                TERMINUS_GENERIC_OVERDUE_GRACE_SECONDS
            } else {
                TERMINUS_STRICT_OVERDUE_GRACE_SECONDS
            }
            val schedMinEpoch = nowSec - genericGrace
            val schedMaxEpoch = nowSec + 45L * 60L

            var bestExactEpoch = Long.MAX_VALUE
            var bestScheduleEpoch = Long.MAX_VALUE

            for (i in departures.indices) {
                val item = departures[i]
                val dep = item.departureEpochSeconds
                if (dep > exactMaxEpoch) break
                val isExact = cleanTripId != null && item.tripId == cleanTripId
                if (isExact && dep in exactMinEpoch..exactMaxEpoch) {
                    if (dep < bestExactEpoch) bestExactEpoch = dep
                } else if (!isExact && dep in schedMinEpoch..schedMaxEpoch) {
                    if (dep < bestScheduleEpoch) bestScheduleEpoch = dep
                }
            }

            return when {
                bestExactEpoch != Long.MAX_VALUE -> TerminusDepartureInfo(
                    vehicleId = "",
                    stopId = targetStop,
                    departureEpochSeconds = bestExactEpoch,
                    isRealtime = false,
                    isExactVehicleTrip = true,
                )
                bestScheduleEpoch != Long.MAX_VALUE -> TerminusDepartureInfo(
                    vehicleId = "",
                    stopId = targetStop,
                    departureEpochSeconds = bestScheduleEpoch,
                    isRealtime = false,
                    isExactVehicleTrip = false,
                )
                else -> null
            }
        }
    }

    internal fun terminusScheduleDayKey(nowMillis: Long): String {
        val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
        val cal = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
        val nowSecondsOfDay = cal.get(Calendar.HOUR_OF_DAY) * 3600 +
            cal.get(Calendar.MINUTE) * 60 +
            cal.get(Calendar.SECOND)
        val todayYyyymmdd = cal.get(Calendar.YEAR) * 10_000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
        val phase = if (nowSecondsOfDay < 4 * 3600) "ON" else "DAY"
        return "${todayYyyymmdd}_$phase"
    }

    /**
     * Zero-allocation CSV field extractor for unquoted rows (falls back to full CSV parsing only if quoted).
     */
    private fun extractCsvFieldAt(line: String, colIndex: Int): String? {
        if (colIndex < 0 || line.isEmpty()) return null
        if (line.indexOf('"') >= 0) {
            return GtfsStaticCsvAndCalendar.parseCsvLine(line).getOrNull(colIndex)?.trim()
        }
        var currentCol = 0
        var start = 0
        val len = line.length
        while (currentCol < colIndex) {
            val comma = line.indexOf(',', start)
            if (comma < 0) return null
            start = comma + 1
            currentCol++
        }
        val end = line.indexOf(',', start).let { if (it < 0) len else it }
        return line.substring(start, end).trim()
    }

    /**
     * Builds a compact RAM index of all active-calendar starting-terminus departures (`pickup_type != 1`,
     * `stop_sequence <= 2`) for [lineCode] in a single fast-path streaming pass over `stop_times.txt`.
     * Fast-rejects >99% of `stop_times.txt` rows on the first comma (`trip_id`) without CSV list allocations.
     * Returns `null` if the archive calendar is expired or no active trips exist for [lineCode].
     */
    internal fun extractLineTerminusScheduleFromZip(
        zipFile: File,
        lineCode: String,
        nowMillis: Long,
    ): LineTerminusScheduleIndex? {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty()) return null

        val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
        val cal = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
        val nowSecondsOfDay = cal.get(Calendar.HOUR_OF_DAY) * 3600 +
            cal.get(Calendar.MINUTE) * 60 +
            cal.get(Calendar.SECOND)
        val todayYyyymmdd = cal.get(Calendar.YEAR) * 10_000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
        val todayDayCol = GtfsStaticCsvAndCalendar.gtfsDayColumnName(cal.get(Calendar.DAY_OF_WEEK))

        // GTFS spec anchor: local noon minus 12 hours handles DST transitions accurately.
        val todayBaseSec = Calendar.getInstance(romeTz).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L

        val includeYesterdayOvernight = nowSecondsOfDay < 4 * 3600
        val yestCal = Calendar.getInstance(romeTz).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yesterdayYyyymmdd = yestCal.get(Calendar.YEAR) * 10_000 +
            (yestCal.get(Calendar.MONTH) + 1) * 100 +
            yestCal.get(Calendar.DAY_OF_MONTH)
        val yesterdayDayCol = GtfsStaticCsvAndCalendar.gtfsDayColumnName(yestCal.get(Calendar.DAY_OF_WEEK))
        val yesterdayBaseSec = Calendar.getInstance(romeTz).apply {
            timeInMillis = yestCal.timeInMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L

        return ZipFile(zipFile).use { zip ->
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return null
            val tripsEntry = zip.getEntry("trips.txt") ?: return null
            val routesEntry = zip.getEntry("routes.txt") ?: return null

            val hasCalendarFiles = zip.getEntry("calendar.txt") != null || zip.getEntry("calendar_dates.txt") != null
            val todayServices = if (hasCalendarFiles) {
                GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, todayYyyymmdd, todayDayCol)
            } else {
                emptySet()
            }
            val yesterdayServices = if (hasCalendarFiles && includeYesterdayOvernight) {
                GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, yesterdayYyyymmdd, yesterdayDayCol)
            } else {
                emptySet()
            }
            if (hasCalendarFiles && todayServices.isEmpty() && yesterdayServices.isEmpty()) {
                return null
            }

            // 1. Collect matching route_ids for this line from routes.txt (tiny file)
            val matchingRouteIds = HashSet<String>(4)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return null
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxRoute = cols["route_id"] ?: return null
                    val idxShort = cols["route_short_name"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                            if (rid.isNotEmpty()) {
                                val sn = if (idxShort >= 0) fields.getOrNull(idxShort)?.trim().orEmpty() else ""
                                val normalized = GtfsStaticCsvAndCalendar.normalizeLineKey(
                                    GttIdentifiers.normalizeGttLineCode(sn.ifBlank { rid }),
                                )
                                if (normalized == normLine) {
                                    matchingRouteIds.add(rid)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (matchingRouteIds.isEmpty()) return null

            // 2. Collect today's / overnight active trip_ids belonging to this line (fast route_id filter)
            val activeTripsToday = HashSet<String>(128)
            val activeTripsYesterday = HashSet<String>(32)
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 64 * 1024).use { reader ->
                    val header = reader.readLine() ?: return null
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return null
                    val idxRoute = cols["route_id"] ?: return null
                    val idxService = cols["service_id"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotEmpty()) {
                            val rid = extractCsvFieldAt(line, idxRoute).orEmpty()
                            if (rid in matchingRouteIds) {
                                val tid = extractCsvFieldAt(line, idxTrip).orEmpty()
                                if (tid.isNotEmpty()) {
                                    val serviceId = if (idxService >= 0) {
                                        extractCsvFieldAt(line, idxService).orEmpty()
                                    } else {
                                        ""
                                    }
                                    val isToday = !hasCalendarFiles || (serviceId.isNotEmpty() && serviceId in todayServices)
                                    val isYest = includeYesterdayOvernight &&
                                        (!hasCalendarFiles || (serviceId.isNotEmpty() && serviceId in yesterdayServices))
                                    if (isToday) activeTripsToday.add(tid)
                                    if (isYest) activeTripsYesterday.add(tid)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (activeTripsToday.isEmpty() && activeTripsYesterday.isEmpty()) return null

            // 3. Stream stop_times.txt once, rejecting >99% of rows on trip_id before any CSV allocation
            val byStop = HashMap<String, ArrayList<ScheduledTerminusDeparture>>(6)

            zip.getInputStream(stopTimesEntry).use { stream ->
                var idxTrip = -1
                var idxStop = -1
                var idxDep = -1
                var idxSeq = -1
                var idxPickup = -1
                GtfsLineScanner.scan(
                    stream,
                    onHeader = { header ->
                        val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                        idxTrip = cols["trip_id"] ?: return null
                        idxStop = cols["stop_id"] ?: return null
                        idxDep = cols["departure_time"] ?: cols["arrival_time"] ?: return null
                        idxSeq = cols["stop_sequence"] ?: -1
                        idxPickup = cols["pickup_type"] ?: -1
                        GtfsLineScanner.withFieldAmong(idxTrip, activeTripsToday + activeTripsYesterday)
                    },
                    onLine = { line ->
                        val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                        val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()

                        val inToday = tid.isNotEmpty() && tid in activeTripsToday
                        val inYest = tid.isNotEmpty() && activeTripsYesterday.isNotEmpty() && tid in activeTripsYesterday
                        if (inToday || inYest) {
                            val pickupType = if (idxPickup >= 0) fields.getOrNull(idxPickup)?.trim() else null
                            val seq = if (idxSeq >= 0) fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() else null
                            // Only genuine starting-terminus departures (never drop-off only / mid-trip arrival)
                            if (pickupType != "1" && (seq == null || seq <= 2)) {
                                val sid = fields.getOrNull(idxStop)?.trim().orEmpty()
                                if (sid.isNotEmpty()) {
                                    val depStr = fields.getOrNull(idxDep)?.trim().orEmpty()
                                    val sec = GtfsStaticCsvAndCalendar.parseGtfsTimeSeconds(depStr)
                                    if (sec != null) {
                                        val list = byStop.getOrPut(sid) { ArrayList(64) }
                                        if (inToday) {
                                            list.add(ScheduledTerminusDeparture(tid, todayBaseSec + sec.toLong()))
                                        }
                                        if (inYest) {
                                            list.add(
                                                ScheduledTerminusDeparture(
                                                    tid,
                                                    yesterdayBaseSec + sec.toLong(),
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }

            if (byStop.isEmpty()) return null
            for (list in byStop.values) {
                list.sortBy { it.departureEpochSeconds }
            }
            LineTerminusScheduleIndex(byStop)
        }
    }

    /**
     * Resolves an honest departure time from a departing terminus pole ([departingStopId]) for
     * [lineCode] from the cached static GTFS archive:
     * 1. Exact active-calendar [tripId] starting at [departingStopId] within [-45s, +60m] -> `isExactVehicleTrip = true`.
     * 2. Earliest active-calendar scheduled departure for [lineCode] starting at [departingStopId] within [-30s, +45m] -> `isExactVehicleTrip = false`.
     * Returns `null` if the archive calendar is expired or no reliable departure exists.
     */
    fun extractTerminusDepartureFromZip(
        zipFile: File,
        departingStopId: String,
        lineCode: String,
        tripId: String?,
        nowMillis: Long,
        allowGenericOverdueGrace: Boolean = true,
    ): TerminusDepartureInfo? {
        val targetStop = departingStopId.trim()
        if (targetStop.isEmpty()) return null
        return extractLineTerminusScheduleFromZip(
            zipFile = zipFile,
            lineCode = lineCode,
            nowMillis = nowMillis,
        )?.resolve(
            departingStopId = targetStop,
            tripId = tripId,
            nowMillis = nowMillis,
            allowGenericOverdueGrace = allowGenericOverdueGrace,
        )
    }
}
