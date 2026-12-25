package com.tobus.data.network

import com.tobus.data.model.ScheduledStopDeparture
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.TransitStop
import com.tobus.data.model.shortTurinPlaceName
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipFile

/**
 * Fast streaming GTFS extractor for a single `(stop, lineCode, dayOffset)` full-day timetable.
 *
 * Uses the official Turin GTT static GTFS archive (`gtt_gtfs.zip`) already cached locally,
 * respecting `calendar.txt`, `calendar_dates.txt` exceptions, overnight post-midnight trips
 * (`24:xx..27:xx`), and `pickup_type != 1` (excluding drop-off-only terminus arrivals).
 */
internal object GtfsStaticStopTimetableExtractor {

    private const val TURIN_TIMEZONE_ID = "Europe/Rome"

    fun resolveTargetDateYyyymmdd(
        dayOffset: Int,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getTimeZone(TURIN_TIMEZONE_ID),
    ): Int {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, dayOffset.coerceIn(0, 7))
        }
        return cal.get(Calendar.YEAR) * 10_000 +
            (cal.get(Calendar.MONTH) + 1) * 100 +
            cal.get(Calendar.DAY_OF_MONTH)
    }

    fun extractStopLineDayTimetableFromZip(
        zipFile: File,
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getTimeZone(TURIN_TIMEZONE_ID),
    ): StopLineDayTimetable {
        val clampedOffset = dayOffset.coerceIn(0, 7)
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)

        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val nowSecondsOfDay = nowCal.get(Calendar.HOUR_OF_DAY) * 3600 +
            nowCal.get(Calendar.MINUTE) * 60 +
            nowCal.get(Calendar.SECOND)

        val targetCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, clampedOffset)
        }
        val targetYyyymmdd = targetCal.get(Calendar.YEAR) * 10_000 +
            (targetCal.get(Calendar.MONTH) + 1) * 100 +
            targetCal.get(Calendar.DAY_OF_MONTH)
        val targetDayCol = GtfsStaticCsvAndCalendar.gtfsDayColumnName(targetCal.get(Calendar.DAY_OF_WEEK))
        val targetDow = targetCal.get(Calendar.DAY_OF_WEEK)
        val targetDom = targetCal.get(Calendar.DAY_OF_MONTH)
        val targetMonth = targetCal.get(Calendar.MONTH)

        // GTFS spec anchor: local noon minus 12 hours handles DST transitions accurately.
        val targetBaseSec = Calendar.getInstance(timeZone).apply {
            timeInMillis = targetCal.timeInMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L

        // Between 00:00 and 03:59 on "Oggi", include active overnight trips (24:xx..27:xx)
        // belonging to yesterday's service day so riders still see tonight's remaining runs.
        val includeYesterdayOvernight = clampedOffset == 0 && nowSecondsOfDay < 4 * 3600
        val yestCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = targetCal.timeInMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yesterdayYyyymmdd = yestCal.get(Calendar.YEAR) * 10_000 +
            (yestCal.get(Calendar.MONTH) + 1) * 100 +
            yestCal.get(Calendar.DAY_OF_MONTH)
        val yesterdayDayCol = GtfsStaticCsvAndCalendar.gtfsDayColumnName(yestCal.get(Calendar.DAY_OF_WEEK))
        val yesterdayBaseSec = Calendar.getInstance(timeZone).apply {
            timeInMillis = yestCal.timeInMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L

        fun emptyResult(
            sourceAvailable: Boolean = true,
            isCalendarExpired: Boolean = false,
        ) = StopLineDayTimetable(
            stopId = stop.stopId,
            lineCode = lineCode.trim().uppercase(),
            dayOffset = clampedOffset,
            dateYyyymmdd = targetYyyymmdd,
            dayOfWeekCalendar = targetDow,
            dayOfMonth = targetDom,
            monthZeroBased = targetMonth,
            departures = emptyList(),
            primaryHeadsign = null,
            sourceAvailable = sourceAvailable,
            isCalendarExpired = isCalendarExpired,
        )

        val rawStopKeys = buildSet {
            stop.stopId.trim().takeIf { it.isNotEmpty() }?.let {
                add(it)
                add(it.substringAfterLast(":"))
            }
            stop.stopCode.trim().takeIf { it.isNotEmpty() }?.let {
                add(it)
                add(it.substringAfterLast(":"))
            }
        }
        if (normLine.isEmpty() || rawStopKeys.isEmpty()) {
            return emptyResult(sourceAvailable = true, isCalendarExpired = false)
        }

        return ZipFile(zipFile).use { zip ->
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyResult(sourceAvailable = false)
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyResult(sourceAvailable = false)
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return emptyResult(sourceAvailable = false)

            val hasCalendarFiles = zip.getEntry("calendar.txt") != null || zip.getEntry("calendar_dates.txt") != null
            val targetServices = if (hasCalendarFiles) {
                GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, targetYyyymmdd, targetDayCol)
            } else {
                emptySet()
            }
            val yesterdayServices = if (hasCalendarFiles && includeYesterdayOvernight) {
                GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, yesterdayYyyymmdd, yesterdayDayCol)
            } else {
                emptySet()
            }
            if (hasCalendarFiles && targetServices.isEmpty() && yesterdayServices.isEmpty()) {
                return emptyResult(sourceAvailable = true, isCalendarExpired = true)
            }

            // 1. Resolve exact GTFS stop_ids matching this pole (handles stop_code != stop_id cleanly)
            // GTT reuses the same numbers for ids and codes (stop 253 is Pastrengo, code 253 is Porta Nuova):
            // when a row matches both our id and our code, only that stop is ours.
            val resolvedStopIds = HashSet<String>(rawStopKeys)
            val exactStopIds = HashSet<String>(2)
            val ownId = stop.stopId.trim().substringAfterLast(":")
            val ownCode = stop.stopCode.trim().substringAfterLast(":")
            zip.getEntry("stops.txt")?.let { stopsEntry ->
                zip.getInputStream(stopsEntry).use { stream ->
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                        val header = reader.readLine() ?: return@use
                        val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                        val idxId = cols["stop_id"] ?: return@use
                        val idxCode = cols["stop_code"] ?: -1
                        var line = reader.readLine()
                        while (line != null) {
                            if (line.isNotBlank()) {
                                val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                                val sid = fields.getOrNull(idxId)?.trim().orEmpty()
                                val scode = if (idxCode >= 0) fields.getOrNull(idxCode)?.trim().orEmpty() else ""
                                if (sid.isNotEmpty() && (sid in rawStopKeys || (scode.isNotEmpty() && scode in rawStopKeys))) {
                                    resolvedStopIds.add(sid)
                                    if (scode == ownCode && sid.substringAfterLast(":") == ownId) exactStopIds.add(sid)
                                }
                            }
                            line = reader.readLine()
                        }
                    }
                }
            }

            if (exactStopIds.isNotEmpty()) {
                resolvedStopIds.retainAll(exactStopIds)
            }

            // 2. Collect route_ids matching this line from routes.txt
            val matchingRouteIds = HashSet<String>(4)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyResult(sourceAvailable = false)
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxRoute = cols["route_id"] ?: return emptyResult(sourceAvailable = false)
                    val idxShort = cols["route_short_name"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                            if (rid.isNotEmpty()) {
                                val sn = if (idxShort >= 0) fields.getOrNull(idxShort)?.trim().orEmpty() else ""
                                if (GtfsStaticCsvAndCalendar.matchesTargetLine(rid, sn, normLine)) {
                                    matchingRouteIds.add(rid)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (matchingRouteIds.isEmpty()) return emptyResult()

            // 3. Collect active trip_ids & headsigns for this line on target date (+ overnight yesterday)
            val activeTripsTarget = HashMap<String, String>(192)
            val activeTripsYesterday = HashMap<String, String>(32)
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 64 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyResult(sourceAvailable = false)
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return emptyResult(sourceAvailable = false)
                    val idxRoute = cols["route_id"] ?: return emptyResult(sourceAvailable = false)
                    val idxService = cols["service_id"] ?: -1
                    val idxHeadsign = cols["trip_headsign"] ?: -1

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
                                    val runsOnTarget = !hasCalendarFiles ||
                                        (serviceId.isNotEmpty() && serviceId in targetServices)
                                    val runsFromYest = includeYesterdayOvernight &&
                                        (!hasCalendarFiles || (serviceId.isNotEmpty() && serviceId in yesterdayServices))
                                    if (runsOnTarget || runsFromYest) {
                                        val hs = if (idxHeadsign >= 0) {
                                            extractCsvFieldAt(line, idxHeadsign).orEmpty()
                                        } else {
                                            ""
                                        }
                                        if (runsOnTarget) activeTripsTarget[tid] = hs
                                        if (runsFromYest) activeTripsYesterday[tid] = hs
                                    }
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (activeTripsTarget.isEmpty() && activeTripsYesterday.isEmpty()) {
                return emptyResult()
            }

            // 4. Single streaming pass over stop_times.txt rejecting >99% of rows on trip_id before CSV splitting.
            // Also track each active trip's (maxStopSequence, stopCount) in the same pass so end-of-trip
            // drop-off arrivals at a shared terminus pole (where GTT leaves pickup_type blank/0) are
            // strictly excluded from boarding departures, regardless of row order in stop_times.txt.
            data class CandidateDeparture(
                val departure: ScheduledStopDeparture,
                val stopSequence: Int?,
            )
            val candidates = ArrayList<CandidateDeparture>(96)
            val maxSeqByTrip = HashMap<String, Int>(activeTripsTarget.size + activeTripsYesterday.size)
            val stopCountByTrip = HashMap<String, Int>(activeTripsTarget.size + activeTripsYesterday.size)
            zip.getInputStream(stopTimesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 128 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyResult(sourceAvailable = false)
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return emptyResult(sourceAvailable = false)
                    val idxStop = cols["stop_id"] ?: return emptyResult(sourceAvailable = false)
                    val idxDep = cols["departure_time"] ?: cols["arrival_time"] ?: return emptyResult(sourceAvailable = false)
                    val idxArr = cols["arrival_time"] ?: idxDep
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

                            val targetHeadsign = if (tid.isNotEmpty()) activeTripsTarget[tid] else null
                            val yestHeadsign = if (tid.isNotEmpty() && activeTripsYesterday.isNotEmpty()) {
                                activeTripsYesterday[tid]
                            } else {
                                null
                            }

                            if (targetHeadsign != null || yestHeadsign != null) {
                                val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                                val seq = if (idxSeq >= 0) fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() else null
                                if (seq != null) {
                                    val prevMax = maxSeqByTrip[tid]
                                    if (prevMax == null || seq > prevMax) {
                                        maxSeqByTrip[tid] = seq
                                    }
                                    stopCountByTrip[tid] = (stopCountByTrip[tid] ?: 0) + 1
                                }
                                val sid = fields.getOrNull(idxStop)?.trim().orEmpty()
                                if (sid in resolvedStopIds) {
                                    val pickupType = if (idxPickup >= 0) fields.getOrNull(idxPickup)?.trim() else null
                                    if (pickupType != "1") {
                                        val timeStr = fields.getOrNull(idxDep)?.trim().orEmpty()
                                            .ifBlank { fields.getOrNull(idxArr)?.trim().orEmpty() }
                                        val sec = GtfsStaticCsvAndCalendar.parseGtfsTimeSeconds(timeStr)
                                        if (sec != null && sec >= 0) {
                                            if (targetHeadsign != null) {
                                                val totalMin = sec / 60
                                                val hour = (totalMin / 60) % 24
                                                val minute = totalMin % 60
                                                candidates.add(
                                                    CandidateDeparture(
                                                        departure = ScheduledStopDeparture(
                                                            epochSeconds = targetBaseSec + sec.toLong(),
                                                            hourOfDay = hour,
                                                            minuteOfHour = minute,
                                                            isPostMidnight = sec >= 86_400,
                                                            headsign = targetHeadsign.takeIf { it.isNotBlank() },
                                                            tripId = tid,
                                                        ),
                                                        stopSequence = seq,
                                                    ),
                                                )
                                            }
                                            if (yestHeadsign != null && sec >= 86_400) {
                                                // Yesterday's post-midnight trip (24:xx..27:xx) arriving in early hours of today
                                                val adjustedSec = sec - 86_400
                                                if (adjustedSec in 0 until 4 * 3600) {
                                                    val totalMin = adjustedSec / 60
                                                    candidates.add(
                                                        CandidateDeparture(
                                                            departure = ScheduledStopDeparture(
                                                                epochSeconds = yesterdayBaseSec + sec.toLong(),
                                                                hourOfDay = (totalMin / 60) % 24,
                                                                minuteOfHour = totalMin % 60,
                                                                isPostMidnight = false,
                                                                headsign = yestHeadsign.takeIf { it.isNotBlank() },
                                                                tripId = tid,
                                                            ),
                                                            stopSequence = seq,
                                                        ),
                                                    )
                                                }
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

            val rawDepartures = candidates.mapNotNull { cand ->
                val tid = cand.departure.tripId
                val seq = cand.stopSequence
                val maxSeq = maxSeqByTrip[tid]
                val tripStopCount = stopCountByTrip[tid] ?: 0
                val isTerminalDropOff = seq != null && maxSeq != null && tripStopCount >= 2 && seq >= maxSeq
                if (isTerminalDropOff) null else cand.departure
            }
            if (rawDepartures.isEmpty()) return emptyResult()

            // One cell per minute and destination, sorted chronologically. Two runs of a line can leave together for
            // different places (stop 2641 at 05:22: a 26 to Stura and one to Borgaro) and both must be listed; with the
            // same destination on screen they would look like a repeated time. A run without headsign adds nothing.
            val byMinute = LinkedHashMap<Long, LinkedHashMap<String, ScheduledStopDeparture>>(rawDepartures.size)
            for (dep in rawDepartures.sortedBy { it.epochSeconds }) {
                val destination = dep.headsign?.let(::shortTurinPlaceName)?.trim()?.uppercase().orEmpty()
                val sameMinute = byMinute.getOrPut(dep.epochSeconds / 60L) { LinkedHashMap(2) }
                if (destination.isEmpty() && sameMinute.isNotEmpty()) continue
                if (destination.isNotEmpty()) sameMinute.remove("")
                sameMinute.putIfAbsent(destination, dep)
            }
            val finalDepartures = byMinute.values.flatMap { it.values }

            val primaryHeadsign = finalDepartures
                .mapNotNull { it.headsign?.trim()?.takeIf { h -> h.isNotEmpty() } }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key

            StopLineDayTimetable(
                stopId = stop.stopId,
                lineCode = lineCode.trim().uppercase(),
                dayOffset = clampedOffset,
                dateYyyymmdd = targetYyyymmdd,
                dayOfWeekCalendar = targetDow,
                dayOfMonth = targetDom,
                monthZeroBased = targetMonth,
                departures = finalDepartures,
                primaryHeadsign = primaryHeadsign,
                sourceAvailable = true,
                isCalendarExpired = false,
            )
        }
    }

    private fun extractCsvFieldAt(line: String, targetCol: Int): String? {
        if (targetCol < 0) return null
        if (!line.contains('"')) {
            var col = 0
            var start = 0
            val len = line.length
            var i = 0
            while (i < len) {
                if (line[i] == ',') {
                    if (col == targetCol) return line.substring(start, i).trim()
                    col++
                    start = i + 1
                }
                i++
            }
            return if (col == targetCol) line.substring(start, len).trim() else null
        }
        return GtfsStaticCsvAndCalendar.parseCsvLine(line).getOrNull(targetCol)?.trim()
    }
}
