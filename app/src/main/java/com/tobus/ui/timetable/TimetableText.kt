// Hour grouping, localized date/day label formatting, and median headway calculation for stop timetables.
package com.tobus.ui.timetable

import androidx.compose.foundation.layout.size
import com.tobus.core.tr
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.shortTurinPlaceName
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal data class TimetableHourGroup(
    val key: String,
    val hourOfDay: Int,
    val isPostMidnight: Boolean,
    val departures: List<ScheduledStopDeparture>,
    val hasUpcoming: Boolean,
    val isNextActiveHour: Boolean,
)

private val RomeTimeZone: TimeZone = TimeZone.getTimeZone("Europe/Rome")

/**
 * Groups chronologically sorted departures into clean hour blocks (`05`, `06`, ..., `23`, `00 notte`),
 * keeping early-morning `00:xx` runs (before 04:00) distinct from end-of-day post-midnight `00:xx` runs.
 */
internal fun buildTimetableHourGroups(
    departures: List<ScheduledStopDeparture>,
    isToday: Boolean,
    nowSec: Long,
    includePast: Boolean,
    nextUpcomingEpochSec: Long?,
): List<TimetableHourGroup> {
    if (departures.isEmpty()) return emptyList()
    val filtered = if (isToday && !includePast) {
        departures.filter { it.epochSeconds >= nowSec - 60L }
    } else {
        departures
    }
    if (filtered.isEmpty()) return emptyList()

    val orderedGroups = LinkedHashMap<String, MutableList<ScheduledStopDeparture>>(24)
    for (dep in filtered) {
        val bucketKey = "${if (dep.isPostMidnight) "1" else "0"}_${dep.hourOfDay}"
        orderedGroups.getOrPut(bucketKey) { ArrayList(8) }.add(dep)
    }

    return orderedGroups.entries.map { (bucketKey, items) ->
        val first = items.first()
        val hasUpcoming = !isToday || items.any { it.epochSeconds >= nowSec - 60L }
        val isNextActiveHour = nextUpcomingEpochSec != null &&
            items.any { it.epochSeconds == nextUpcomingEpochSec }
        TimetableHourGroup(
            key = bucketKey,
            hourOfDay = first.hourOfDay,
            isPostMidnight = first.isPostMidnight,
            departures = items,
            hasUpcoming = hasUpcoming,
            isNextActiveHour = isNextActiveHour,
        )
    }
}

internal fun formatTimetableDateLabel(timetable: StopLineDayTimetable): String {
    val dow = when (timetable.dayOfWeekCalendar) {
        Calendar.MONDAY -> tr("Lunedì", "Monday")
        Calendar.TUESDAY -> tr("Martedì", "Tuesday")
        Calendar.WEDNESDAY -> tr("Mercoledì", "Wednesday")
        Calendar.THURSDAY -> tr("Giovedì", "Thursday")
        Calendar.FRIDAY -> tr("Venerdì", "Friday")
        Calendar.SATURDAY -> tr("Sabato", "Saturday")
        else -> tr("Domenica", "Sunday")
    }
    val month = when (timetable.monthZeroBased) {
        Calendar.JANUARY -> tr("Gen", "Jan")
        Calendar.FEBRUARY -> tr("Feb", "Feb")
        Calendar.MARCH -> tr("Mar", "Mar")
        Calendar.APRIL -> tr("Apr", "Apr")
        Calendar.MAY -> tr("Mag", "May")
        Calendar.JUNE -> tr("Giu", "Jun")
        Calendar.JULY -> tr("Lug", "Jul")
        Calendar.AUGUST -> tr("Ago", "Aug")
        Calendar.SEPTEMBER -> tr("Set", "Sep")
        Calendar.OCTOBER -> tr("Ott", "Oct")
        Calendar.NOVEMBER -> tr("Nov", "Nov")
        else -> tr("Dic", "Dec")
    }
    return "$dow ${timetable.dayOfMonth} $month"
}

/**
 * Formats a compact date suffix (`Sab 5`, `Dom 6`) directly from [nowMillis] + [dayOffset]
 * in `Europe/Rome` so the segmented day switcher renders immediately with zero flicker.
 */
internal fun formatShortDayTag(nowMillis: Long, dayOffset: Int): String {
    val cal = Calendar.getInstance(RomeTimeZone, Locale.ITALY).apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, dayOffset)
    }
    val shortDow = when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> tr("Lun", "Mon")
        Calendar.TUESDAY -> tr("Mar", "Tue")
        Calendar.WEDNESDAY -> tr("Mer", "Wed")
        Calendar.THURSDAY -> tr("Gio", "Thu")
        Calendar.FRIDAY -> tr("Ven", "Fri")
        Calendar.SATURDAY -> tr("Sab", "Sat")
        else -> tr("Dom", "Sun")
    }
    return "$shortDow ${cal.get(Calendar.DAY_OF_MONTH)}"
}

/**
 * Computes the typical median headway (in minutes) across the upcoming window (~3 hours)
 * when at least 3 departures exist with realistic urban intervals (3..90 min).
 */
internal fun computeTypicalHeadwayMinutes(
    departures: List<ScheduledStopDeparture>,
    fromEpochSec: Long,
): Int? {
    val windowEnd = fromEpochSec + 3L * 3600L
    val window = departures.filter { it.epochSeconds in (fromEpochSec - 60L)..windowEnd }
    if (window.size < 3) return null
    val gaps = ArrayList<Int>(window.size - 1)
    for (i in 1 until window.size) {
        val diffMin = ((window[i].epochSeconds - window[i - 1].epochSeconds) / 60L).toInt()
        if (diffMin in 3..90) {
            gaps.add(diffMin)
        }
    }
    if (gaps.size < 2) return null
    gaps.sort()
    return gaps[gaps.size / 2]
}

internal fun resolveTimetableHeadsign(
    requestHeadsign: String?,
    primaryHeadsign: String?,
): String? {
    val raw = requestHeadsign?.takeIf { it.isNotBlank() && !it.startsWith("Linea ", true) }
        ?: primaryHeadsign
    return raw?.let(::shortTurinPlaceName)?.takeIf { it.isNotBlank() }
}

internal fun normalizeTimetableHeadsign(primaryHeadsign: String?): String? =
    primaryHeadsign?.let(::shortTurinPlaceName)?.trim()

internal fun countPastTimetableDepartures(
    timetable: StopLineDayTimetable?,
    isToday: Boolean,
    nowSec: Long,
): Int = if (!isToday || timetable == null) {
    0
} else {
    timetable.departures.count { it.epochSeconds < nowSec - 60L }
}

internal fun countUpcomingTimetableDepartures(
    timetable: StopLineDayTimetable?,
    isToday: Boolean,
    nowSec: Long,
): Int = if (timetable == null) {
    0
} else if (!isToday) {
    timetable.departures.size
} else {
    timetable.departures.count { it.epochSeconds >= nowSec - 60L }
}

internal fun findNextUpcomingTimetableDeparture(
    timetable: StopLineDayTimetable?,
    isToday: Boolean,
    nowSec: Long,
): ScheduledStopDeparture? = if (!isToday || timetable == null) {
    null
} else {
    timetable.departures.firstOrNull { it.epochSeconds >= nowSec - 60L }
}

internal fun formatTimetableServiceSpan(timetable: StopLineDayTimetable): String? {
    val first = timetable.departures.firstOrNull()?.clockTime
    val last = timetable.departures.lastOrNull()?.clockTime
    return if (first != null && last != null && first != last) "$first – $last" else null
}
