// Streaming GTFS extractor for stop names and calendar-aware daily scheduled arrivals at a stop.
package com.tobus.data.timetable

import com.tobus.core.GttIdentifiers
import com.tobus.core.isTurinMetroLine
import com.tobus.data.model.transit.GTT_TIMETABLE_LABEL
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.metroDestination
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Streaming GTFS extractor for stop name lookup and calendar-aware scheduled stop arrivals.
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

    /** One call of the day at a stop: seconds from the start of its service day, which may go past 24:00. */
    internal class StopDayCall(val tripId: String, val secOfDay: Int, val stopSequence: Int?)

    /** What the calls of a trip have in common. [lastSequence] and [stopCount] tell whether the trip ends at the stop. */
    internal class StopDayTrip(
        val routeId: String,
        val lineCode: String,
        val headsign: String,
        val runsToday: Boolean,
        val runsYesterday: Boolean,
        val lastSequence: Int?,
        val stopCount: Int,
    )

    /**
     * Every call at one stop that may be shown on one service day, in the order of the file. Reading it takes one or two passes
     * over `stop_times.txt` (170 MB), so it is kept while the card of the stop refreshes; [upcomingArrivals] is instant.
     */
    internal class StopDaySchedule(val calls: List<StopDayCall>, val trips: Map<String, StopDayTrip>)

    /** Turin's date and whether last night's service still counts: a [StopDaySchedule] is good until this changes. */
    internal fun stopDayKey(nowMillis: Long): String = GtfsStaticTerminusDepartures.terminusScheduleDayKey(nowMillis)

    fun extractScheduledArrivalsFromZip(
        zipFile: File,
        stopId: String,
        preferredLine: String,
        nowMillis: Long,
    ): List<StopArrival> =
        upcomingArrivals(extractStopDaySchedule(zipFile, stopId, nowMillis), preferredLine, nowMillis)

    internal fun extractStopDaySchedule(zipFile: File, stopId: String, nowMillis: Long): StopDaySchedule {
        val nothing = StopDaySchedule(emptyList(), emptyMap())
        val targetStop = stopId.trim()
        if (targetStop.isEmpty()) return nothing

        val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
        val today = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
        val yesterday = Calendar.getInstance(romeTz).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, -1)
        }

        return ZipFile(zipFile).use { zip ->
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return nothing
            val tripsEntry = zip.getEntry("trips.txt") ?: return nothing
            val routesEntry = zip.getEntry("routes.txt") ?: return nothing

            val hasCalendarFiles = zip.getEntry("calendar.txt") != null || zip.getEntry("calendar_dates.txt") != null
            fun activeServices(day: Calendar): Set<String> = if (hasCalendarFiles) {
                GtfsStaticCsvAndCalendar.resolveActiveServiceIds(
                    zip,
                    day.get(Calendar.YEAR) * 10_000 + (day.get(Calendar.MONTH) + 1) * 100 + day.get(Calendar.DAY_OF_MONTH),
                    GtfsStaticCsvAndCalendar.gtfsDayColumnName(day.get(Calendar.DAY_OF_WEEK)),
                )
            } else {
                emptySet()
            }
            val todayServices = activeServices(today)
            val yesterdayServices = if (countsLastNight(today)) activeServices(yesterday) else emptySet()

            // If the GTFS archive defines calendars but ZERO services are active today (e.g. expired archive),
            // return empty rather than leaking weekday/wrong-day phantom buses!
            if (hasCalendarFiles && todayServices.isEmpty() && yesterdayServices.isEmpty()) return nothing

            // 1. Rows of the stop (skip drop-off only!)
            val calls = ArrayList<StopDayCall>()
            zip.getInputStream(stopTimesEntry).use { stream ->
                var idxTrip = -1
                var idxStop = -1
                var idxDep = -1
                var idxArr = -1
                var idxSeq = -1
                var idxPickup = -1
                GtfsLineScanner.scan(
                    stream,
                    onHeader = { header ->
                        val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                        idxTrip = cols["trip_id"] ?: return nothing
                        idxStop = cols["stop_id"] ?: return nothing
                        idxDep = cols["departure_time"] ?: cols["arrival_time"] ?: return nothing
                        idxArr = cols["arrival_time"] ?: idxDep
                        idxSeq = cols["stop_sequence"] ?: -1
                        idxPickup = cols["pickup_type"] ?: -1
                        GtfsLineScanner.withFieldAmong(idxStop, setOf(targetStop))
                    },
                    onLine = { line ->
                        val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                        val sid = fields.getOrNull(idxStop)?.trim().orEmpty()
                        // pickup_type == 1 means no passenger boarding allowed (terminus drop-off only)
                        val pickupType = if (idxPickup >= 0) fields.getOrNull(idxPickup)?.trim() else null
                        if (sid == targetStop && pickupType != "1") {
                            val timeStr = fields.getOrNull(idxDep)?.trim().orEmpty()
                                .ifBlank { fields.getOrNull(idxArr)?.trim().orEmpty() }
                            val sec = GtfsStaticCsvAndCalendar.parseGtfsTimeSeconds(timeStr)
                            val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()
                            val seq = if (idxSeq >= 0) fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() else null
                            if (sec != null && tid.isNotEmpty()) calls.add(StopDayCall(tid, sec, seq))
                        }
                    },
                )
            }
            if (calls.isEmpty()) return nothing

            // 2. Resolve route_id, service_id & headsign for those trips and strictly filter by active calendar!
            class TripMeta(val routeId: String, val headsign: String, val runsToday: Boolean, val runsYesterday: Boolean)
            val calledTrips = calls.mapTo(HashSet()) { it.tripId }
            val tripMeta = HashMap<String, TripMeta>()
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val header = reader.readLine() ?: return nothing
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxTrip = cols["trip_id"] ?: return nothing
                    val idxRoute = cols["route_id"] ?: return nothing
                    val idxService = cols["service_id"] ?: -1
                    val idxHeadsign = cols["trip_headsign"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()
                            if (tid in calledTrips) {
                                val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                                val serviceId = if (idxService >= 0) fields.getOrNull(idxService)?.trim().orEmpty() else ""
                                val runsToday = !hasCalendarFiles || serviceId in todayServices
                                val runsYesterday = !hasCalendarFiles || serviceId in yesterdayServices
                                if (rid.isNotEmpty() && (runsToday || runsYesterday)) {
                                    val hs = if (idxHeadsign >= 0) fields.getOrNull(idxHeadsign)?.trim().orEmpty() else ""
                                    tripMeta[tid] = TripMeta(rid, hs, runsToday, runsYesterday)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (tripMeta.isEmpty()) return nothing

            // 2b. Where each of those trips ends, to tell the arrivals that only drop off (see [upcomingArrivals])
            val tripsToMeasure = calls.asSequence()
                .filter { it.tripId in tripMeta && it.stopSequence != null && it.stopSequence > 1 }
                .mapTo(HashSet()) { it.tripId }
            val maxSeqByTrip = HashMap<String, Int>(tripsToMeasure.size)
            val stopCountByTrip = HashMap<String, Int>(tripsToMeasure.size)
            if (tripsToMeasure.isNotEmpty()) {
                zip.getInputStream(stopTimesEntry).use { stream ->
                    var idxTrip = -1
                    var idxSeq = -1
                    GtfsLineScanner.scan(
                        stream,
                        onHeader = { header ->
                            val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                            idxTrip = cols["trip_id"] ?: -1
                            idxSeq = cols["stop_sequence"] ?: -1
                            if (idxTrip < 0 || idxSeq < 0) null else GtfsLineScanner.withFieldAmong(idxTrip, tripsToMeasure)
                        },
                        onLine = { line ->
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val tid = fields.getOrNull(idxTrip)?.trim().orEmpty()
                            val seq = fields.getOrNull(idxSeq)?.trim()?.toIntOrNull()
                            if (seq != null && tid in tripsToMeasure) {
                                maxSeqByTrip[tid] = maxOf(seq, maxSeqByTrip[tid] ?: seq)
                                stopCountByTrip[tid] = (stopCountByTrip[tid] ?: 0) + 1
                            }
                        },
                    )
                }
            }

            // 3. Resolve route_short_name for those route_ids
            val neededRoutes = tripMeta.values.map { it.routeId }.toHashSet()
            val routeShortNames = HashMap<String, String>(neededRoutes.size)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return nothing
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxRoute = cols["route_id"] ?: return nothing
                    val idxShort = cols["route_short_name"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = fields.getOrNull(idxRoute)?.trim().orEmpty()
                            if (rid in neededRoutes) {
                                val sn = if (idxShort >= 0) fields.getOrNull(idxShort)?.trim().orEmpty() else ""
                                routeShortNames[rid] = GttIdentifiers.normalizeGttLineCode(sn.ifBlank { rid })
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            StopDaySchedule(
                calls = calls.filter { it.tripId in tripMeta },
                trips = tripMeta.mapValues { (tid, meta) ->
                    StopDayTrip(
                        routeId = meta.routeId,
                        lineCode = routeShortNames[meta.routeId] ?: GttIdentifiers.normalizeGttLineCode(meta.routeId),
                        headsign = meta.headsign,
                        runsToday = meta.runsToday,
                        runsYesterday = meta.runsYesterday,
                        lastSequence = maxSeqByTrip[tid],
                        stopCount = stopCountByTrip[tid] ?: 0,
                    )
                },
            )
        }
    }

    /** Support post-midnight trips (24:xx:xx..27:59:59) from yesterday's service between 00:00 and 04:00. */
    private fun countsLastNight(now: Calendar): Boolean = now.get(Calendar.HOUR_OF_DAY) < 4

    /** The next 50 minutes of [schedule], [preferredLine] first. */
    internal fun upcomingArrivals(
        schedule: StopDaySchedule,
        preferredLine: String,
        nowMillis: Long,
    ): List<StopArrival> {
        if (schedule.calls.isEmpty()) return emptyList()
        val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
        // GTFS spec anchor: local noon minus 12 hours handles DST transitions accurately.
        fun serviceDayStartSec(dayOffset: Int): Long = Calendar.getInstance(romeTz).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L
        val todayBaseSec = serviceDayStartSec(0)
        val yesterdayBaseSec = serviceDayStartSec(-1)
        val includeYesterdayOvernight = countsLastNight(Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis })

        val nowSec = nowMillis / 1000L
        val todayNow = (nowSec - todayBaseSec).toInt()
        val yesterdayNow = (nowSec - yesterdayBaseSec).toInt()
        val todayWindow = todayNow - 60..todayNow + 50 * 60
        val yesterdayWindow = yesterdayNow - 60..yesterdayNow + 50 * 60

        class Upcoming(val call: StopDayCall, val isFromYesterday: Boolean)
        val upcomingByTrip = HashMap<String, Upcoming>()
        for (call in schedule.calls) {
            val candidate = when {
                call.secOfDay in todayWindow -> Upcoming(call, false)
                includeYesterdayOvernight && call.secOfDay in yesterdayWindow -> Upcoming(call, true)
                else -> continue
            }
            // On circular trips that start & end at the same stop, prefer the earlier departure sequence.
            val existingSeq = upcomingByTrip[call.tripId]?.call?.stopSequence
            if (call.tripId !in upcomingByTrip ||
                (call.stopSequence != null && (existingSeq == null || call.stopSequence < existingSeq))
            ) {
                upcomingByTrip[call.tripId] = candidate
            }
        }
        upcomingByTrip.entries.removeAll { (tid, upcoming) ->
            val trip = schedule.trips[tid]
            trip == null || !(if (upcoming.isFromYesterday) trip.runsYesterday else trip.runsToday)
        }

        // Exclude end-of-trip terminal drop-off arrivals (stop_sequence == maxSeq on multi-stop trips)
        // even when GTT omits pickup_type=1 on the last stop of incoming trips at a shared terminus pole.
        val terminalTripIds = upcomingByTrip.filterTo(HashMap()) { (tid, upcoming) ->
            val trip = schedule.trips.getValue(tid)
            val seq = upcoming.call.stopSequence
            seq != null && seq > 1 && trip.lastSequence != null && trip.stopCount >= 2 && seq >= trip.lastSequence
        }.keys
        // For any route that has genuine boarding trips at this stop (shared terminus pole
        // or intermediate stop with pull-ins), exclude all terminal drop-off arrivals.
        val routesWithBoardingTrips = upcomingByTrip.keys
            .filter { it !in terminalTripIds }
            .mapTo(HashSet()) { schedule.trips.getValue(it).routeId }
        for (tid in terminalTripIds) {
            if (schedule.trips.getValue(tid).routeId in routesWithBoardingTrips) upcomingByTrip.remove(tid)
        }

        val normPref = GtfsStaticCsvAndCalendar.normalizeLineKey(preferredLine)
        return upcomingByTrip.entries
            .map { (tid, upcoming) ->
                val trip = schedule.trips.getValue(tid)
                StopArrival(
                    lineCode = trip.lineCode,
                    headsign = trip.headsign.ifBlank { "Linea ${trip.lineCode}" },
                    arrivalEpochSeconds =
                        (if (upcoming.isFromYesterday) yesterdayBaseSec else todayBaseSec) + upcoming.call.secOfDay.toLong(),
                    isRealtime = false,
                    tripId = tid,
                    sourceLabel = GTT_TIMETABLE_LABEL,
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
