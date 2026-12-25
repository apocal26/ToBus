package com.tobus.data.network

import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TerminusDepartureInfo
import com.tobus.data.model.isTurinMetroLine
import com.tobus.data.model.metroDestination
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Streaming GTFS extractor for stop name lookup, calendar-aware scheduled stop arrivals,
 * physical pole (`palina`) search index construction, and zero-allocation multi-token stop search.
 */
object GtfsStaticScheduleAndSearch {

    fun extractStopNamesFromZip(
        zipFile: File,
        wantedIds: Set<String>,
    ): Map<String, String> {
        if (wantedIds.isEmpty()) return emptyMap()
        return ZipFile(zipFile).use { zip ->
            val stopsEntry = zip.getEntry("stops.txt") ?: return emptyMap()
            val out = HashMap<String, String>(wantedIds.size)
            zip.getInputStream(stopsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyMap()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxStop = cols["stop_id"] ?: return emptyMap()
                    val idxCode = cols["stop_code"] ?: -1
                    val idxName = cols["stop_name"] ?: return emptyMap()

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val stopId = fields.getOrNull(idxStop)?.trim().orEmpty()
                            val stopCode = if (idxCode >= 0) fields.getOrNull(idxCode)?.trim().orEmpty() else ""
                            val matchesId = stopId.isNotEmpty() && stopId in wantedIds
                            val matchesCode = stopCode.isNotEmpty() && stopCode in wantedIds
                            if (matchesId || matchesCode) {
                                val name = fields.getOrNull(idxName)?.trim().orEmpty()
                                if (name.isNotEmpty()) {
                                    if (matchesId) out[stopId] = name
                                    if (matchesCode) out[stopCode] = name
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            out
        }
    }

    fun extractScheduledArrivalsFromZip(
        zipFile: File,
        stopId: String,
        preferredLine: String,
        nowMillis: Long,
    ): List<StopArrival> {
        val targetStop = stopId.trim()
        if (targetStop.isEmpty()) return emptyList()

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

        // Support post-midnight trips (24:xx:xx..27:59:59) from yesterday's service between 00:00 and 04:00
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

        val nowSec = nowMillis / 1000L
        val todayNowOffsetSec = (nowSec - todayBaseSec).toInt()
        val yestNowOffsetSec = (nowSec - yesterdayBaseSec).toInt()
        val minSec = todayNowOffsetSec - 60
        val maxSec = todayNowOffsetSec + 50 * 60
        val yestMinSec = yestNowOffsetSec - 60
        val yestMaxSec = yestNowOffsetSec + 50 * 60

        return ZipFile(zipFile).use { zip ->
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return emptyList()
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyList()
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyList()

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

            // If the GTFS archive defines calendars but ZERO services are active today (e.g. expired archive),
            // return empty rather than leaking weekday/wrong-day phantom buses!
            if (hasCalendarFiles && todayServices.isEmpty() && yesterdayServices.isEmpty()) {
                return emptyList()
            }

            // 1. Scan stop_times.txt for rows matching targetStop within [-1m, +50m] (skip drop-off only!)
            data class RawStopTime(
                val secOfDay: Int,
                val isFromYesterday: Boolean,
                val stopSequence: Int?,
            )
            val upcomingByTrip = HashMap<String, RawStopTime>()
            zip.getInputStream(stopTimesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 64 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyList()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return emptyList()
                    val idxStop = cols["stop_id"] ?: return emptyList()
                    val idxDep = cols["departure_time"] ?: cols["arrival_time"] ?: return emptyList()
                    val idxArr = cols["arrival_time"] ?: idxDep
                    val idxSeq = cols["stop_sequence"] ?: -1
                    val idxPickup = cols["pickup_type"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.contains(targetStop)) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val sid = fields.getOrNull(idxStop)?.trim().orEmpty()
                            if (sid == targetStop) {
                                // pickup_type == 1 means no passenger boarding allowed (terminus drop-off only)
                                val pickupType = if (idxPickup >= 0) fields.getOrNull(idxPickup)?.trim() else null
                                if (pickupType != "1") {
                                    val timeStr = fields.getOrNull(idxDep)?.trim().orEmpty()
                                        .ifBlank { fields.getOrNull(idxArr)?.trim().orEmpty() }
                                    val sec = GtfsStaticCsvAndCalendar.parseGtfsTimeSeconds(timeStr)
                                    val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()
                                    val seq = if (idxSeq >= 0) fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() else null
                                    if (sec != null && tid.isNotEmpty()) {
                                        val candidate = when {
                                            sec in minSec..maxSec -> RawStopTime(sec, false, seq)
                                            includeYesterdayOvernight && sec in yestMinSec..yestMaxSec ->
                                                RawStopTime(sec, true, seq)
                                            else -> null
                                        }
                                        if (candidate != null) {
                                            // On circular trips that start & end at the same stop, prefer the earlier departure sequence.
                                            val existing = upcomingByTrip[tid]
                                            if (existing == null ||
                                                (candidate.stopSequence != null && (existing.stopSequence == null || candidate.stopSequence < existing.stopSequence))
                                            ) {
                                                upcomingByTrip[tid] = candidate
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            if (upcomingByTrip.isEmpty()) return emptyList()

            // 2. Resolve route_id, service_id & headsign for those trips and strictly filter by active calendar!
            data class TripMeta(val routeId: String, val headsign: String, val serviceId: String)
            val tripMeta = HashMap<String, TripMeta>(upcomingByTrip.size)
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyList()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return emptyList()
                    val idxRoute = cols["route_id"] ?: return emptyList()
                    val idxService = cols["service_id"] ?: -1
                    val idxHeadsign = cols["trip_headsign"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()
                            val rawTime = upcomingByTrip[tid]
                            if (rawTime != null) {
                                val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                                val serviceId = if (idxService >= 0) fields.getOrNull(idxService)?.trim().orEmpty() else ""
                                val serviceActive = when {
                                    !hasCalendarFiles -> true
                                    serviceId.isEmpty() -> false
                                    rawTime.isFromYesterday -> serviceId in yesterdayServices
                                    else -> serviceId in todayServices
                                }
                                if (rid.isNotEmpty() && serviceActive) {
                                    val hs = if (idxHeadsign >= 0) fields.getOrNull(idxHeadsign)?.trim().orEmpty() else ""
                                    tripMeta[tid] = TripMeta(rid, hs, serviceId)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            if (tripMeta.isEmpty()) return emptyList()

            // 2b. Exclude end-of-trip terminal drop-off arrivals (stop_sequence == maxSeq on multi-stop trips)
            // even when GTT omits pickup_type=1 on the last stop of incoming trips at a shared terminus pole.
            val tripsToVerifyTerminal = tripMeta.keys.filterTo(HashSet()) { tid ->
                val seq = upcomingByTrip[tid]?.stopSequence
                seq != null && seq > 1
            }
            if (tripsToVerifyTerminal.isNotEmpty()) {
                val maxSeqByTrip = HashMap<String, Int>(tripsToVerifyTerminal.size)
                val stopCountByTrip = HashMap<String, Int>(tripsToVerifyTerminal.size)
                zip.getInputStream(stopTimesEntry).use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 128 * 1024).use { reader ->
                        val header = reader.readLine() ?: return@use
                        val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                        val idxTrip = cols["trip_id"] ?: return@use
                        val idxSeq = cols["stop_sequence"] ?: return@use

                        var line = reader.readLine()
                        while (line != null) {
                            if (line.isNotEmpty()) {
                                val tid = if (idxTrip == 0) {
                                    val c0 = line.indexOf(',')
                                    if (c0 <= 0) {
                                        line = reader.readLine()
                                        continue
                                    }
                                    if (line[0] == '"' && c0 >= 2 && line[c0 - 1] == '"') {
                                        line.substring(1, c0 - 1).trim()
                                    } else {
                                        line.substring(0, c0).trim()
                                    }
                                } else {
                                    extractCsvFieldAt(line, idxTrip).orEmpty()
                                }
                                if (tid.isNotEmpty() && tid in tripsToVerifyTerminal) {
                                    val seq = extractCsvFieldAt(line, idxSeq)?.toIntOrNull()
                                    if (seq != null) {
                                        val prevMax = maxSeqByTrip[tid]
                                        if (prevMax == null || seq > prevMax) {
                                            maxSeqByTrip[tid] = seq
                                        }
                                        stopCountByTrip[tid] = (stopCountByTrip[tid] ?: 0) + 1
                                    }
                                }
                            }
                            line = reader.readLine()
                        }
                    }
                }
                val terminalTripIds = HashSet<String>()
                for (tid in tripsToVerifyTerminal) {
                    val seq = upcomingByTrip[tid]?.stopSequence ?: continue
                    val maxSeq = maxSeqByTrip[tid] ?: continue
                    val count = stopCountByTrip[tid] ?: 0
                    if (count >= 2 && seq >= maxSeq) {
                        terminalTripIds.add(tid)
                    }
                }
                if (terminalTripIds.isNotEmpty()) {
                    // For any route that has genuine boarding trips at this stop (shared terminus pole
                    // or intermediate stop with pull-ins), exclude all terminal drop-off arrivals.
                    val routesWithBoardingTrips = tripMeta.entries
                        .asSequence()
                        .filter { (tid, _) -> tid !in terminalTripIds }
                        .map { (_, meta) -> meta.routeId }
                        .toHashSet()
                    for (tid in terminalTripIds) {
                        val routeId = tripMeta[tid]?.routeId
                        if (routeId != null && routeId in routesWithBoardingTrips) {
                            tripMeta.remove(tid)
                        }
                    }
                    if (tripMeta.isEmpty()) return emptyList()
                }
            }

            // 3. Resolve route_short_name for those route_ids
            val neededRoutes = tripMeta.values.map { it.routeId }.toHashSet()
            val routeShortNames = HashMap<String, String>(neededRoutes.size)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyList()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxRoute = cols["route_id"] ?: return emptyList()
                    val idxShort = cols["route_short_name"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                            if (rid in neededRoutes) {
                                val sn = if (idxShort >= 0) fields.getOrNull(idxShort)?.trim().orEmpty() else ""
                                routeShortNames[rid] = GtfsRtProtobufParser.normalizeGttLineCode(sn.ifBlank { rid })
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            val normPref = GtfsStaticCsvAndCalendar.normalizeLineKey(preferredLine)
            upcomingByTrip.entries
                .mapNotNull { (tid, rawTime) ->
                    val meta = tripMeta[tid] ?: return@mapNotNull null
                    val lineCode = routeShortNames[meta.routeId]
                        ?: GtfsRtProtobufParser.normalizeGttLineCode(meta.routeId)
                    val epochSec = if (rawTime.isFromYesterday) {
                        yesterdayBaseSec + rawTime.secOfDay.toLong()
                    } else {
                        todayBaseSec + rawTime.secOfDay.toLong()
                    }
                    StopArrival(
                        lineCode = lineCode,
                        headsign = meta.headsign.ifBlank { "Linea $lineCode" },
                        arrivalEpochSeconds = epochSec,
                        isRealtime = false,
                        tripId = tid,
                        sourceLabel = GttStopArrivalsParser.GTT_TIMETABLE_LABEL,
                    )
                }
                .distinctBy {
                    // One code for both platforms: a train each way in the same minute is not a duplicate
                    val metroTowards = if (isTurinMetroLine(it.lineCode)) metroDestination(it) else null
                    Triple(it.lineCode, it.arrivalEpochSeconds / 60L, metroTowards)
                }
                .sortedWith(
                    compareByDescending<StopArrival> {
                        GtfsStaticCsvAndCalendar.normalizeLineKey(it.lineCode) == normPref
                    }.thenBy { it.arrivalEpochSeconds },
                )
                .take(12)
        }
    }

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
                                    GtfsRtProtobufParser.normalizeGttLineCode(sn.ifBlank { rid }),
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
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 128 * 1024).use { reader ->
                    val header = reader.readLine() ?: return null
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return null
                    val idxStop = cols["stop_id"] ?: return null
                    val idxDep = cols["departure_time"] ?: cols["arrival_time"] ?: return null
                    val idxSeq = cols["stop_sequence"] ?: -1
                    val idxPickup = cols["pickup_type"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotEmpty()) {
                            val tid = if (idxTrip == 0) {
                                val c0 = line.indexOf(',')
                                if (c0 <= 0) {
                                    line = reader.readLine()
                                    continue
                                }
                                if (line[0] == '"' && c0 >= 2 && line[c0 - 1] == '"') {
                                    line.substring(1, c0 - 1).trim()
                                } else {
                                    line.substring(0, c0).trim()
                                }
                            } else {
                                extractCsvFieldAt(line, idxTrip).orEmpty()
                            }

                            val inToday = tid.isNotEmpty() && tid in activeTripsToday
                            val inYest = tid.isNotEmpty() && activeTripsYesterday.isNotEmpty() && tid in activeTripsYesterday
                            if (inToday || inYest) {
                                val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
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
                        }
                        line = reader.readLine()
                    }
                }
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

    /**
     * Pure-Kotlin builder extracting every Turin physical stop (`palina`) along with the exact lines
     * and headsigns serving that specific pole from [zipFile].
     * Uses 1 representative trip per `(routeId, directionId, shapeId)` so scanning `stop_times.txt`
     * covers all variants/detours in ~60-100 ms with low memory footprint.
     */
    fun extractStopSearchIndexFromZip(
        zipFile: File,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopSearchEntry> {
        ZipFile(zipFile).use { zip ->
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyList()
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyList()
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return emptyList()
            val stopsEntry = zip.getEntry("stops.txt") ?: return emptyList()

            val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
            val cal = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
            val yyyymmdd = cal.get(Calendar.YEAR) * 10000 +
                (cal.get(Calendar.MONTH) + 1) * 100 +
                cal.get(Calendar.DAY_OF_MONTH)
            val activeServiceIds = GtfsStaticCsvAndCalendar.resolveActiveServiceIds(
                zip,
                yyyymmdd,
                GtfsStaticCsvAndCalendar.gtfsDayColumnName(cal.get(Calendar.DAY_OF_WEEK)),
            )

            // 1. routeId -> clean short line code (e.g. "12U" -> "12")
            val routeCodeById = HashMap<String, String>(256)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxId = cols["route_id"] ?: return@use
                    val idxShort = cols["route_short_name"]
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = f.getOrNull(idxId)?.trim().orEmpty()
                            val rawShort = idxShort?.let { f.getOrNull(it)?.trim() }.orEmpty()
                            if (rid.isNotEmpty()) {
                                val normalized = GtfsRtProtobufParser.normalizeGttLineCode(
                                    rawShort.ifBlank { rid },
                                ).ifBlank { rawShort.ifBlank { rid }.uppercase() }
                                routeCodeById[rid] = normalized
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            // 2. Pick 1 representative trip per (routeId, directionId, shapeId/headsign)
            //    preferring trips active today, with automatic fallback if a variant runs other days.
            data class RepTrip(val lineCode: String, val headsign: String, val isToday: Boolean)
            val chosenByVariantKey = HashMap<String, Pair<String, RepTrip>>(2048)
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxRoute = cols["route_id"] ?: return@use
                    val idxTrip = cols["trip_id"] ?: return@use
                    val idxService = cols["service_id"]
                    val idxDir = cols["direction_id"]
                    val idxShape = cols["shape_id"]
                    val idxHeadsign = cols["trip_headsign"]
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = f.getOrNull(idxRoute)?.trim().orEmpty()
                            val tid = f.getOrNull(idxTrip)?.trim().orEmpty()
                            val lineCode = routeCodeById[rid]
                            if (tid.isNotEmpty() && lineCode != null) {
                                val sid = idxService?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val dir = idxDir?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val shape = idxShape?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val headsign = idxHeadsign?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val isToday = activeServiceIds.isEmpty() || sid in activeServiceIds
                                val variantKey = "$rid|$dir|${shape.ifBlank { headsign }}"
                                val prev = chosenByVariantKey[variantKey]
                                if (prev == null || (!prev.second.isToday && isToday)) {
                                    chosenByVariantKey[variantKey] = tid to RepTrip(lineCode, headsign, isToday)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            val repByTripId = HashMap<String, RepTrip>(chosenByVariantKey.size * 2)
            for ((tid, meta) in chosenByVariantKey.values) {
                repByTripId[tid] = meta
            }

            // 3. Stream stop_times.txt once to map stopId -> lines, representative trips, and each trip's final stop
            val linesByStop = HashMap<String, LinkedHashSet<String>>(4096)
            val repTripsByStop = HashMap<String, LinkedHashSet<String>>(4096)
            val lastStopByTrip = HashMap<String, Pair<Int, String>>(repByTripId.size * 2)
            zip.getInputStream(stopTimesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 128 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxTrip = cols["trip_id"] ?: return@use
                    val idxStop = cols["stop_id"] ?: return@use
                    val idxSeq = cols["stop_sequence"]
                    val idxPickup = cols["pickup_type"]
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotEmpty()) {
                            // Fast-path: reject >99% of stop_times rows without allocating a CSV List
                            val tid: String
                            val meta: RepTrip?
                            if (idxTrip == 0) {
                                val c0 = line.indexOf(',')
                                if (c0 <= 0) {
                                    line = reader.readLine()
                                    continue
                                }
                                tid = if (line[0] == '"' && c0 >= 2 && line[c0 - 1] == '"') {
                                    line.substring(1, c0 - 1).trim()
                                } else {
                                    line.substring(0, c0).trim()
                                }
                                meta = repByTripId[tid]
                                if (meta == null) {
                                    line = reader.readLine()
                                    continue
                                }
                            } else {
                                val quickFields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                                tid = quickFields.getOrNull(idxTrip)?.trim().orEmpty()
                                meta = repByTripId[tid]
                                if (meta == null) {
                                    line = reader.readLine()
                                    continue
                                }
                            }
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val sid = f.getOrNull(idxStop)?.trim().orEmpty()
                            if (sid.isNotEmpty()) {
                                val seq = idxSeq?.let { f.getOrNull(it)?.trim()?.toIntOrNull() } ?: 0
                                val prevLast = lastStopByTrip[tid]
                                if (prevLast == null || seq >= prevLast.first) {
                                    lastStopByTrip[tid] = seq to sid
                                }
                                val pickup = idxPickup?.let { f.getOrNull(it)?.trim() }
                                if (pickup != "1") {
                                    linesByStop.getOrPut(sid) { LinkedHashSet(4) }.add(meta.lineCode)
                                    repTripsByStop.getOrPut(sid) { LinkedHashSet(4) }.add(tid)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            // 4. Stream stops.txt to collect stop names + metadata, then resolve exact terminus names
            data class RawStopRow(val id: String, val code: String, val name: String, val lat: Double, val lon: Double)
            val rawStops = ArrayList<RawStopRow>(linesByStop.size.coerceAtLeast(256))
            val stopNameById = HashMap<String, String>(4096)
            zip.getInputStream(stopsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxId = cols["stop_id"] ?: return@use
                    val idxCode = cols["stop_code"]
                    val idxName = cols["stop_name"] ?: return@use
                    val idxLat = cols["stop_lat"] ?: return@use
                    val idxLon = cols["stop_lon"] ?: return@use
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val sid = f.getOrNull(idxId)?.trim().orEmpty()
                            val name = f.getOrNull(idxName)?.trim().orEmpty()
                            if (sid.isNotEmpty() && name.isNotEmpty()) {
                                stopNameById[sid] = name
                                val scode = idxCode?.let { f.getOrNull(it)?.trim() }.orEmpty().ifBlank { sid }
                                val lat = f.getOrNull(idxLat)?.trim()?.toDoubleOrNull()
                                val lon = f.getOrNull(idxLon)?.trim()?.toDoubleOrNull()
                                if (lat != null && lon != null && lat in 44.80..45.35 && lon in 7.30..8.00 &&
                                    linesByStop.containsKey(sid)
                                ) {
                                    rawStops.add(RawStopRow(sid, scode, name, lat, lon))
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            val out = ArrayList<StopSearchEntry>(rawStops.size)
            val lineSortComparator = compareBy<String>(
                { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
                { it },
            )
            for (row in rawStops) {
                val stopLines = linesByStop[row.id]?.sortedWith(lineSortComparator).orEmpty()
                if (stopLines.isEmpty()) continue
                val heads = LinkedHashSet<String>(3)
                val perLineHeads = LinkedHashMap<String, String>(stopLines.size)
                repTripsByStop[row.id]?.forEach { tid ->
                    val meta = repByTripId[tid] ?: return@forEach
                    val finalStopId = lastStopByTrip[tid]?.second
                    val finalStopName = if (finalStopId != null && finalStopId != row.id) {
                        stopNameById[finalStopId]
                    } else {
                        null
                    }
                    val chosen = finalStopName?.takeIf { it.isNotBlank() }
                        ?: meta.headsign.takeIf { it.isNotBlank() }
                        ?: return@forEach
                    val clean = com.tobus.data.model.shortTurinPlaceName(chosen)
                    if (clean.isNotBlank()) {
                        heads.add(clean)
                        if (!perLineHeads.containsKey(meta.lineCode)) {
                            perLineHeads[meta.lineCode] = clean
                        }
                    }
                }
                out.add(
                    StopSearchEntry(
                        stopId = row.id,
                        stopCode = row.code,
                        name = row.name,
                        lat = row.lat,
                        lon = row.lon,
                        lines = stopLines,
                        headsigns = heads.take(3),
                        lineHeadsigns = perLineHeads,
                    ),
                )
            }
            return out
        }
    }

    private val STAR_LINE_QUERY_REGEX = Regex("\\bstar\\s+(\\d+)\\b")

    /**
     * "fermata 317", "palina 317": what is written on the pole. The word is in no stop's own name (GTFS of 24/12/2026) and
     * [StopSearchEntry] leaves out GTT's "Fermata N - ", so searched as a word it found nothing.
     */
    private val STOP_WORD_REGEX = Regex("^(fermata|palina)\\s+(?=\\S)")

    internal fun joinStarLineName(lowercaseQuery: String): String =
        STAR_LINE_QUERY_REGEX.replace(lowercaseQuery, "star$1")

    /** "rita" starts a word in "santa rita", not in "santa margherita". */
    private fun startsAWord(text: String, token: String): Boolean {
        var at = text.indexOf(token)
        while (at > 0 && text[at - 1].isLetterOrDigit()) at = text.indexOf(token, at + 1)
        return at >= 0
    }

    enum class StopSearchFilterMode {
        ALL,
        ACTIVE_LINE,
        FAVORITE_LINES,
        NEARBY,
    }

    data class StopSearchOutcome(
        val results: List<StopSearchEntry>,
        val unfilteredMatchCount: Int,
    )

    /**
     * Multi-token stop search supporting stop names, palina numbers, and line numbers together
     * (e.g. `"317"`, `"porta nuova"`, or `"porta nuova 12"`).
     * Uses pre-normalized lowercase fields on [StopSearchEntry] and bounding-box pre-filtering
     * for near-zero GC churn on low-end devices.
     */
    fun searchStops(
        index: List<StopSearchEntry>,
        query: String,
        preferredLine: String,
        userLat: Double? = null,
        userLon: Double? = null,
        limit: Int = 36,
    ): List<StopSearchEntry> = searchStopsWithFilter(
        index = index,
        query = query,
        preferredLine = preferredLine,
        favoriteLines = emptySet(),
        filterMode = StopSearchFilterMode.ALL,
        userLat = userLat,
        userLon = userLon,
        limit = limit,
    ).results

    fun searchStopsWithFilter(
        index: List<StopSearchEntry>,
        query: String,
        preferredLine: String,
        favoriteLines: Set<String> = emptySet(),
        filterMode: StopSearchFilterMode = StopSearchFilterMode.ALL,
        userLat: Double? = null,
        userLon: Double? = null,
        limit: Int = 36,
    ): StopSearchOutcome {
        if (index.isEmpty()) return StopSearchOutcome(emptyList(), 0)
        val normPref = GtfsStaticCsvAndCalendar.normalizeLineKey(preferredLine)
        val normFavs = if (favoriteLines.isEmpty()) {
            emptySet()
        } else {
            favoriteLines.map { GtfsStaticCsvAndCalendar.normalizeLineKey(it) }
                .filter { it.isNotEmpty() }
                .toHashSet()
        }
        // "star 2" is one line name written in two words: joined, or it would be searched as "star" and "2".
        val trimmed = joinStarLineName(com.tobus.data.model.foldForSearch(query).trim()).replaceFirst(STOP_WORD_REGEX, "")

        fun passesFilter(entry: StopSearchEntry): Boolean = when (filterMode) {
            StopSearchFilterMode.ALL -> true
            StopSearchFilterMode.NEARBY -> true
            StopSearchFilterMode.ACTIVE_LINE -> normPref.isEmpty() || normPref in entry.searchLinesUpper
            StopSearchFilterMode.FAVORITE_LINES -> normFavs.isEmpty() || entry.searchLinesUpper.any { it in normFavs }
        }

        if (trimmed.isEmpty()) {
            if (filterMode == StopSearchFilterMode.ACTIVE_LINE && normPref.isNotEmpty()) {
                val matching = ArrayList<Pair<StopSearchEntry, Double>>(64)
                for (entry in index) {
                    if (normPref !in entry.searchLinesUpper) continue
                    val dist = if (userLat != null && userLon != null) {
                        com.tobus.data.model.GttFleetAnalyzer.haversineMeters(userLat, userLon, entry.lat, entry.lon)
                    } else {
                        100_000.0
                    }
                    matching.add(entry to dist)
                }
                if (userLat != null && userLon != null) {
                    matching.sortBy { it.second }
                } else {
                    matching.sortBy { it.first.displayName }
                }
                val takeCount = minOf(limit, matching.size)
                val out = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) out.add(matching[i].first)
                return StopSearchOutcome(out, matching.size)
            }
            if (filterMode == StopSearchFilterMode.FAVORITE_LINES && normFavs.isNotEmpty()) {
                val matching = ArrayList<Pair<StopSearchEntry, Double>>(64)
                for (entry in index) {
                    if (entry.searchLinesUpper.none { it in normFavs }) continue
                    val dist = if (userLat != null && userLon != null) {
                        com.tobus.data.model.GttFleetAnalyzer.haversineMeters(userLat, userLon, entry.lat, entry.lon)
                    } else {
                        100_000.0
                    }
                    matching.add(entry to dist)
                }
                if (userLat != null && userLon != null) {
                    matching.sortBy { it.second }
                } else {
                    matching.sortBy { it.first.displayName }
                }
                val takeCount = minOf(limit, matching.size)
                val out = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) out.add(matching[i].first)
                return StopSearchOutcome(out, matching.size)
            }
            return if (userLat != null && userLon != null) {
                // Fast bounding-box pre-filter (~2.5 km in Turin ≈ 0.023° lat, 0.033° lon) avoids trig on 90%+ of stops
                val maxLatDelta = 0.024
                val maxLonDelta = 0.034
                val nearby = ArrayList<Pair<StopSearchEntry, Double>>(48)
                for (entry in index) {
                    if (kotlin.math.abs(entry.lat - userLat) > maxLatDelta) continue
                    if (kotlin.math.abs(entry.lon - userLon) > maxLonDelta) continue
                    val dist = com.tobus.data.model.GttFleetAnalyzer.haversineMeters(
                        userLat,
                        userLon,
                        entry.lat,
                        entry.lon,
                    )
                    if (dist <= 2_500.0) {
                        nearby.add(entry to dist)
                    }
                }
                nearby.sortBy { it.second }
                val takeCount = minOf(28, nearby.size)
                val res = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) {
                    res.add(nearby[i].first)
                }
                StopSearchOutcome(res, res.size)
            } else {
                val matching = ArrayList<StopSearchEntry>(64)
                for (entry in index) {
                    if (normPref in entry.searchLinesUpper) {
                        matching.add(entry)
                    }
                }
                matching.sortBy { it.displayName }
                val res = if (matching.size > 24) matching.subList(0, 24).toList() else matching
                StopSearchOutcome(res, res.size)
            }
        }

        // Manual zero-regex whitespace/hash tokenization
        val tokens = ArrayList<String>(4)
        var tokStart = -1
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            val isSep = ch == '#' || ch.isWhitespace()
            if (isSep) {
                if (tokStart >= 0) {
                    tokens.add(trimmed.substring(tokStart, i))
                    tokStart = -1
                }
            } else if (tokStart < 0) {
                tokStart = i
            }
        }
        if (tokStart >= 0) {
            tokens.add(trimmed.substring(tokStart))
        }
        // The dash of a pasted "Fermata 317 - SANTA RITA" is not something to look for
        tokens.removeAll { tok -> tok.none { it.isLetterOrDigit() } }
        if (tokens.isEmpty()) return StopSearchOutcome(emptyList(), 0)
        // Lines are indexed by code, people type what they read at the stop: "13+", "17/", "star2".
        val lineTokens = tokens.map { GtfsStaticCsvAndCalendar.normalizeLineKey(it).lowercase(java.util.Locale.ITALY) }

        data class ScoredStop(val entry: StopSearchEntry, val score: Double, val distMeters: Double)
        val scored = ArrayList<ScoredStop>(64)
        var unfilteredMatches = 0

        for (entry in index) {
            val codeLower = entry.searchCodeLower
            val nameLower = entry.searchNameLower
            val headLower = entry.searchHeadLower
            val linesLower = entry.searchLinesLower

            var allMatch = true
            var score = 0.0
            for (ti in tokens.indices) {
                val tok = tokens[ti]
                var lineExact = false
                for (li in linesLower.indices) {
                    if (linesLower[li] == lineTokens[ti]) {
                        lineExact = true
                        break
                    }
                }
                when {
                    // Never the GTFS stop_id: nobody can read it anywhere, and for 3415 stops out of 7082 it is the
                    // number written on a DIFFERENT stop ("#27" gave Artom, #1018, before the real 27).
                    codeLower == tok -> score += 120.0
                    lineExact -> score += 55.0
                    nameLower.startsWith(tok) -> score += 70.0
                    codeLower.startsWith(tok) -> score += 65.0
                    startsAWord(nameLower, tok) -> score += 62.0
                    // Low enough that the two line bonuses below (18 + 8) never lift it above a whole word
                    nameLower.contains(tok) -> score += 35.0
                    // Found, but worth nothing: "molinette" with line 9 selected gave Carlo Alberto (9 to Ospedale
                    // Molinette) before Molinette itself
                    headLower.contains(tok) -> Unit
                    else -> {
                        allMatch = false
                        break
                    }
                }
            }
            if (!allMatch) continue
            unfilteredMatches++
            if (!passesFilter(entry)) continue
            // The name as typed goes above the bonuses below. Without this 27 stops were cut off by the limit when
            // searched by their own full name ("Chivasso", "Susa").
            if (nameLower == trimmed) score += 60.0 else if (nameLower.startsWith(trimmed)) score += 20.0

            if (normPref.isNotEmpty() && normPref in entry.searchLinesUpper) {
                score += 18.0
            }
            if (normFavs.isNotEmpty() && entry.searchLinesUpper.any { it in normFavs }) {
                score += 8.0
            }
            val dist = if (userLat != null && userLon != null) {
                val d = com.tobus.data.model.GttFleetAnalyzer.haversineMeters(
                    userLat,
                    userLon,
                    entry.lat,
                    entry.lon,
                )
                // Gentle proximity bonus (stronger when NEARBY filter is explicitly active)
                val proxWeight = if (filterMode == StopSearchFilterMode.NEARBY) 90.0 else 20.0
                score += (proxWeight * (1.0 - (d / 4_000.0).coerceIn(0.0, 1.0)))
                d
            } else {
                100_000.0
            }
            scored.add(ScoredStop(entry, score, dist))
        }

        if (filterMode == StopSearchFilterMode.NEARBY && userLat != null && userLon != null) {
            scored.sortWith(
                compareBy<ScoredStop> { it.distMeters }
                    .thenByDescending { it.score }
                    .thenBy { it.entry.stopCode },
            )
        } else {
            scored.sortWith(
                compareByDescending<ScoredStop> { it.score }
                    .thenBy { it.distMeters }
                    .thenBy { it.entry.stopCode },
            )
        }
        val takeCount = minOf(limit, scored.size)
        val out = ArrayList<StopSearchEntry>(takeCount)
        for (i in 0 until takeCount) {
            out.add(scored[i].entry)
        }
        return StopSearchOutcome(out, unfilteredMatches)
    }
}
