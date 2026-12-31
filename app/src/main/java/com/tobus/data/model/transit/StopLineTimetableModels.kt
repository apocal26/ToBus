package com.tobus.data.model.transit

import java.util.Locale

/**
 * Navigation/modal request to open the full scheduled ("tabellone") timetable for a specific
 * [lineCode] passing at physical pole [stop].
 */
data class StopLineTimetableRequest(
    val stop: TransitStop,
    val lineCode: String,
    val headsign: String? = null,
    val lineArrivals: List<StopArrival> = emptyList(),
)

/**
 * A single theoretical scheduled transit of a line at a specific physical stop (`palina`)
 * extracted from the official static GTT GTFS timetable.
 */
data class ScheduledStopDeparture(
    val epochSeconds: Long,
    val hourOfDay: Int,
    val minuteOfHour: Int,
    val isPostMidnight: Boolean = false,
    val headsign: String? = null,
    val tripId: String = "",
) {
    /** Exact 24-hour clock string (`HH:mm`), e.g. `14:05` or `00:18`. */
    val clockTime: String
        get() = String.format(Locale.US, "%02d:%02d", hourOfDay.coerceIn(0, 23), minuteOfHour.coerceIn(0, 59))

    /** Exact minute-of-day (`0..1439`) corresponding to [clockTime]. */
    val minuteOfDay: Int
        get() = (hourOfDay.coerceIn(0, 23) * 60) + minuteOfHour.coerceIn(0, 59)
}

/**
 * Full-day theoretical timetable for one `(stop, lineCode)` on a specific calendar day
 * (`dayOffset = 0` for today, `1` for tomorrow).
 */
data class StopLineDayTimetable(
    val stopId: String,
    val lineCode: String,
    val dayOffset: Int,
    val dateYyyymmdd: Int,
    val dayOfWeekCalendar: Int,
    val dayOfMonth: Int,
    val monthZeroBased: Int,
    val departures: List<ScheduledStopDeparture>,
    val primaryHeadsign: String? = null,
    val sourceAvailable: Boolean = true,
    val isCalendarExpired: Boolean = false,
)
