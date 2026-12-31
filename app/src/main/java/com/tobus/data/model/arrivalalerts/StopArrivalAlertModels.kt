package com.tobus.data.model.arrivalalerts

import androidx.compose.runtime.Immutable
import com.tobus.core.TurinTimeZone
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.TransitStop
import java.util.Locale
import java.util.TimeZone

/**
 * Time-of-day window represented as minutes since midnight (`0..1439`).
 */
@Immutable
data class TimeWindow(
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
) {
    fun isValid(): Boolean =
        startMinuteOfDay in 0..1439 &&
            endMinuteOfDay in 1..1440 &&
            endMinuteOfDay >= startMinuteOfDay + MIN_DURATION_MINUTES

    fun durationMinutes(): Int = (endMinuteOfDay - startMinuteOfDay).coerceAtLeast(0)

    fun containsMinute(minuteOfDay: Int): Boolean =
        minuteOfDay in startMinuteOfDay until endMinuteOfDay

    fun formatStart(): String = formatMinuteOfDay(startMinuteOfDay)

    fun formatEnd(): String = formatMinuteOfDay(endMinuteOfDay)

    fun formatted(): String = "${formatStart()} – ${formatEnd()}"

    companion object {
        const val MIN_DURATION_MINUTES = 5

        fun formatMinuteOfDay(minuteOfDay: Int): String {
            val clamped = minuteOfDay.coerceIn(0, 1440)
            val h = (clamped / 60).coerceAtMost(23)
            val m = if (clamped >= 1440) 59 else clamped % 60
            return String.format(Locale.US, "%02d:%02d", h, m)
        }
    }
}

/**
 * Scheduled weekly arrival alert rule for a specific GTT line + physical stop
 * (a Turin stop code uniquely pins the direction of travel).
 *
 * Days of week use ISO-8601 numbering (`1 = Monday .. 7 = Sunday`) for API 24+ compatibility.
 */
@Immutable
data class StopArrivalAlertRule(
    val id: String,
    val enabled: Boolean = true,
    val lineCode: String,
    val stopId: String,
    val stopCode: String,
    val stopName: String,
    val directionId: Int,
    val terminusName: String? = null,
    val lat: Double,
    val lon: Double,
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5),
    val defaultWindow: TimeWindow = TimeWindow(startMinuteOfDay = 12 * 60 + 45, endMinuteOfDay = 13 * 60 + 5),
    val usePerDayWindows: Boolean = false,
    val perDayWindows: Map<Int, TimeWindow> = emptyMap(),
    val leadMinutes: Int = DEFAULT_LEAD_MINUTES,
    val notifyAllBusesInWindow: Boolean = false,
    val isOneShot: Boolean = false,
    val oneShotStartEpochMillis: Long = 0L,
    val oneShotEndEpochMillis: Long = 0L,
) {
    fun windowForIsoDay(isoDay: Int): TimeWindow? {
        if (isOneShot) return null
        if (isoDay !in daysOfWeek) return null
        val candidate = if (usePerDayWindows) {
            perDayWindows[isoDay] ?: defaultWindow
        } else {
            defaultWindow
        }
        return candidate.takeIf { it.isValid() }
    }

    fun toTransitStop(): TransitStop = TransitStop(
        stopId = stopId,
        stopCode = stopCode,
        name = stopName,
        lat = lat,
        lon = lon,
        directionId = directionId,
    )

    fun daysSummary(): String {
        if (isOneShot) return tr("Una volta", "One-shot")
        val sorted = daysOfWeek.filter { it in 1..7 }.sorted()
        if (sorted.isEmpty()) return tr("Nessun giorno", "No days")
        if (sorted == listOf(1, 2, 3, 4, 5, 6, 7)) return tr("Tutti i giorni", "Every day")
        if (sorted == listOf(1, 2, 3, 4, 5)) return tr("Lun – Ven", "Mon – Fri")
        if (sorted == listOf(6, 7)) return tr("Sab – Dom", "Sat – Sun")
        return sorted.joinToString(" · ") { isoDayShortLabel(it) }
    }

    fun scheduleSummary(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TurinTimeZone,
    ): String {
        if (isOneShot) {
            return ArrivalScheduleCalculator.formatOneShotSummary(
                startEpochMillis = oneShotStartEpochMillis,
                endEpochMillis = oneShotEndEpochMillis,
                nowMillis = nowMillis,
                timeZone = timeZone,
            )
        }
        if (daysOfWeek.isEmpty()) return tr("Nessun giorno", "No days")
        return if (!usePerDayWindows) {
            "${daysSummary()} · ${defaultWindow.formatted()}"
        } else {
            val distinctWindows = daysOfWeek.sorted().mapNotNull { d ->
                windowForIsoDay(d)?.let { d to it }
            }
            val uniqueRanges = distinctWindows.map { it.second }.distinct()
            if (uniqueRanges.size == 1) {
                "${daysSummary()} · ${uniqueRanges.first().formatted()}"
            } else {
                val preview = distinctWindows.take(2).joinToString(" · ") { (d, w) ->
                    "${isoDayShortLabel(d)} ${w.formatStart()}–${w.formatEnd()}"
                }
                if (distinctWindows.size > 2) "$preview (+${distinctWindows.size - 2})" else preview
            }
        }
    }

    companion object {
        const val DEFAULT_LEAD_MINUTES = 10
        val LEAD_MINUTE_OPTIONS = listOf(5, 8, 10, 15)
        val ALL_ISO_DAYS = listOf(1, 2, 3, 4, 5, 6, 7)

        fun isoDayShortLabel(isoDay: Int): String = when (isoDay) {
            1 -> tr("Lun", "Mon")
            2 -> tr("Mar", "Tue")
            3 -> tr("Mer", "Wed")
            4 -> tr("Gio", "Thu")
            5 -> tr("Ven", "Fri")
            6 -> tr("Sab", "Sat")
            7 -> tr("Dom", "Sun")
            else -> "?"
        }

        fun isoDayInitial(isoDay: Int): String = when (isoDay) {
            1 -> tr("L", "M")
            2 -> tr("M", "T")
            3 -> tr("M", "W")
            4 -> tr("G", "T")
            5 -> tr("V", "F")
            6 -> tr("S", "S")
            7 -> tr("D", "S")
            else -> "?"
        }

        fun isoDayFullLabel(isoDay: Int): String = when (isoDay) {
            1 -> tr("Lunedì", "Monday")
            2 -> tr("Martedì", "Tuesday")
            3 -> tr("Mercoledì", "Wednesday")
            4 -> tr("Giovedì", "Thursday")
            5 -> tr("Venerdì", "Friday")
            6 -> tr("Sabato", "Saturday")
            7 -> tr("Domenica", "Sunday")
            else -> ""
        }
    }
}

/**
 * Persistent state of an active Live Update notification tracking a single GPS bus
 * approaching a rule's target stop.
 */
data class ActiveLiveTrackState(
    val ruleId: String,
    val windowInstanceKey: String,
    val lockedVehicleId: String,
    val vehicleLabel: String,
    val initialRemainingMeters: Double,
    val maxProgressPermille: Int,
    val hasAlertedOnce: Boolean,
    val lastSeenAtMillis: Long,
    val lastRemainingMeters: Double,
    val lastEtaSeconds: Long,
    val lastIntermediateStops: Int,
    val isManualTest: Boolean,
    val windowEndEpochMillis: Long,
    val lastBusTimestampSeconds: Long = 0L,
    val isPreDepartureCapolinea: Boolean = false,
    val scheduledArrivalEpochSeconds: Long = 0L,
)

data class OriginStopMetrics(
    val distanceMeters: Double,
    val intermediateStops: Int,
    val travelSeconds: Long,
    val originPoint: GeoPoint?,
)

data class ActiveWindowInstance(
    val ruleId: String,
    val windowKey: String,
    val isoDay: Int,
    val window: TimeWindow,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
)

data class NextWindowTrigger(
    val ruleId: String,
    val lineCode: String,
    val stopName: String,
    val startEpochMillis: Long,
    val isoDay: Int,
    val window: TimeWindow,
)

sealed interface LiveBusMatchResult {
    data class Approaching(
        val approach: GttFleetAnalyzer.BusStopApproach,
        val isArrivingNow: Boolean,
    ) : LiveBusMatchResult

    data class ArrivedOrPassed(
        val vehicleLabel: String,
    ) : LiveBusMatchResult

    data object NoLiveBusFound : LiveBusMatchResult
}
