package com.example.data.model

import androidx.compose.runtime.Immutable
import com.example.data.network.GtfsRtProtobufParser
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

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
) {
    fun windowForIsoDay(isoDay: Int): TimeWindow? {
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
        val sorted = daysOfWeek.filter { it in 1..7 }.sorted()
        if (sorted.isEmpty()) return tr("Nessun giorno", "No days")
        if (sorted == listOf(1, 2, 3, 4, 5, 6, 7)) return tr("Tutti i giorni", "Every day")
        if (sorted == listOf(1, 2, 3, 4, 5)) return tr("Lun – Ven", "Mon – Fri")
        if (sorted == listOf(6, 7)) return tr("Sab – Dom", "Sat – Sun")
        return sorted.joinToString(" · ") { isoDayShortLabel(it) }
    }

    fun scheduleSummary(): String {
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

data class ReconciledLiveEta(
    val etaSeconds: Long,
    val matchedArrivalEpochSeconds: Long? = null,
)

/**
 * Pure, deterministic schedule & GPS approach calculator for scheduled arrival alerts.
 */
object ArrivalScheduleCalculator {

    const val PROGRESS_MAX = 1000
    const val MIN_REFERENCE_DISTANCE_METERS = 500.0
    const val ARRIVAL_THRESHOLD_METERS = 115.0
    const val ARRIVAL_THRESHOLD_SECONDS = 45L
    const val LEAD_TIME_GRACE_SECONDS = 30L
    const val MANUAL_TEST_HORIZON_SECONDS = 25L * 60L

    /**
     * Calibrated Turin urban ETA from real along-route GPS distance + intermediate stops.
     * Avoids over-estimating ETA on fast corridors (e.g. 2 stops / ~600m is ~2 min, not 4 min).
     */
    fun computeLiveGpsEtaSeconds(
        remainingMeters: Double,
        intermediateStops: Int,
        speedKmh: Float?,
    ): Long {
        if (remainingMeters <= ARRIVAL_THRESHOLD_METERS) return 20L
        val movingSpeedMs = speedKmh
            ?.takeIf { it in 12f..48f }
            ?.let { ((it / 3.6) * 0.84).coerceIn(4.5, 8.8) }
            ?: 5.8
        val rawSec = (remainingMeters / movingSpeedMs) + (intermediateStops.coerceAtLeast(0) * 11.0)
        return rawSec.toLong().coerceIn(25L, 48L * 60L)
    }

    /**
     * Fuses the real-time GPS approach with reconciled Palina/MaTO [stopArrivals] (the exact same
     * source displayed in the Stop Popup) so the Live Update notification stays closely correlated
     * with the popup while remaining physically anchored to GPS distance.
     */
    fun reconcileLiveEtaSeconds(
        approach: GttFleetAnalyzer.BusStopApproach,
        stopArrivals: List<StopArrival>,
        lineCode: String,
        nowMillis: Long,
    ): ReconciledLiveEta {
        val gpsEtaSec = computeLiveGpsEtaSeconds(
            remainingMeters = approach.remainingMeters,
            intermediateStops = approach.intermediateStops,
            speedKmh = approach.bus.speedKmh,
        )
        if (approach.remainingMeters <= ARRIVAL_THRESHOLD_METERS) {
            return ReconciledLiveEta(etaSeconds = 20L, matchedArrivalEpochSeconds = (nowMillis / 1000L) + 20L)
        }

        val nowSec = nowMillis / 1000L
        val normLine = lineCode.trim().uppercase()
        val canonVehId = GtfsRtProtobufParser.canonicalFleetId(approach.bus.vehicleId)
            .ifBlank { GtfsRtProtobufParser.canonicalFleetId(approach.bus.label) }
        val normTripId = GtfsRtProtobufParser.normalizeTripId(approach.bus.tripId)

        val matchedArrival = stopArrivals
            .asSequence()
            .filter { arr ->
                arr.isRealtime &&
                    arr.lineCode.trim().uppercase() == normLine &&
                    arr.arrivalEpochSeconds >= nowSec - 30L
            }
            .firstOrNull { arr ->
                val arrVeh = GtfsRtProtobufParser.canonicalFleetId(arr.vehicleId)
                val arrTrip = GtfsRtProtobufParser.normalizeTripId(arr.tripId)
                (canonVehId.isNotBlank() && arrVeh.equals(canonVehId, ignoreCase = true)) ||
                    (normTripId != null && arrTrip != null && arrTrip.equals(normTripId, ignoreCase = true))
            }

        if (matchedArrival == null) {
            return ReconciledLiveEta(etaSeconds = gpsEtaSec, matchedArrivalEpochSeconds = null)
        }

        val feedEtaSec = (matchedArrival.arrivalEpochSeconds - nowSec).coerceAtLeast(15L)
        val delta = abs(feedEtaSec - gpsEtaSec)
        val minPhysicalSec = if (approach.remainingMeters > 350.0) {
            (approach.remainingMeters / 14.5).toLong().coerceAtLeast(25L)
        } else {
            15L
        }
        val maxPhysicalSec = (gpsEtaSec + 180L).coerceAtLeast(240L)

        val finalEtaSec = when {
            delta <= 95L -> feedEtaSec.coerceIn(minPhysicalSec, maxPhysicalSec)
            delta <= 220L -> ((feedEtaSec * 0.65) + (gpsEtaSec * 0.35))
                .roundToInt()
                .toLong()
                .coerceIn(minPhysicalSec, maxPhysicalSec)
            else -> gpsEtaSec
        }
        return ReconciledLiveEta(
            etaSeconds = finalEtaSec,
            matchedArrivalEpochSeconds = nowSec + finalEtaSec,
        )
    }

    fun calendarToIsoDay(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 1
    }

    fun buildWindowKey(ruleId: String, year: Int, monthZeroBased: Int, dayOfMonth: Int, startMinute: Int): String =
        String.format(
            Locale.US,
            "%s|%04d-%02d-%02d|%04d",
            ruleId,
            year,
            monthZeroBased + 1,
            dayOfMonth,
            startMinute,
        )

    fun findActiveWindow(
        rule: StopArrivalAlertRule,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): ActiveWindowInstance? {
        if (!rule.enabled) return null
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val isoDay = calendarToIsoDay(cal.get(Calendar.DAY_OF_WEEK))
        val window = rule.windowForIsoDay(isoDay) ?: return null
        val minuteNow = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        if (!window.containsMinute(minuteNow)) return null

        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)

        val startCal = Calendar.getInstance(timeZone).apply {
            set(year, month, day, window.startMinuteOfDay / 60, window.startMinuteOfDay % 60, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCal = Calendar.getInstance(timeZone).apply {
            set(year, month, day, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MINUTE, window.endMinuteOfDay)
        }
        return ActiveWindowInstance(
            ruleId = rule.id,
            windowKey = buildWindowKey(rule.id, year, month, day, window.startMinuteOfDay),
            isoDay = isoDay,
            window = window,
            startEpochMillis = startCal.timeInMillis,
            endEpochMillis = endCal.timeInMillis,
        )
    }

    /**
     * Finds the earliest upcoming uncompleted window start across all enabled [rules]
     * within the next 8 days.
     */
    fun findNextWindowStart(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
        completedWindowKeys: Set<String> = emptySet(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): NextWindowTrigger? {
        var best: NextWindowTrigger? = null
        val baseCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }

        for (rule in rules) {
            if (!rule.enabled || rule.daysOfWeek.isEmpty()) continue
            for (dayOffset in 0..7) {
                val dayCal = (baseCal.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                }
                val isoDay = calendarToIsoDay(dayCal.get(Calendar.DAY_OF_WEEK))
                val window = rule.windowForIsoDay(isoDay) ?: continue
                val year = dayCal.get(Calendar.YEAR)
                val month = dayCal.get(Calendar.MONTH)
                val day = dayCal.get(Calendar.DAY_OF_MONTH)
                val key = buildWindowKey(rule.id, year, month, day, window.startMinuteOfDay)
                if (key in completedWindowKeys) continue

                val startCal = Calendar.getInstance(timeZone).apply {
                    set(year, month, day, window.startMinuteOfDay / 60, window.startMinuteOfDay % 60, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val endCal = Calendar.getInstance(timeZone).apply {
                    set(year, month, day, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                    add(Calendar.MINUTE, window.endMinuteOfDay)
                }

                // If currently inside this uncompleted window, schedule immediately (now)
                val triggerMs = when {
                    nowMillis < startCal.timeInMillis -> startCal.timeInMillis
                    nowMillis < endCal.timeInMillis -> nowMillis
                    else -> continue
                }

                if (best == null || triggerMs < best.startEpochMillis) {
                    best = NextWindowTrigger(
                        ruleId = rule.id,
                        lineCode = rule.lineCode,
                        stopName = rule.stopName,
                        startEpochMillis = triggerMs,
                        isoDay = isoDay,
                        window = window,
                    )
                }
                break
            }
        }
        return best
    }

    /**
     * Computes monotonic along-route progress (`0..1000`) from real GPS remaining distance.
     * Prevents minor GPS jitter from moving the tracker icon backward along the bar.
     */
    fun computeMonotonicProgressPermille(
        initialRemainingMeters: Double,
        currentRemainingMeters: Double,
        previousMaxPermille: Int,
    ): Int {
        val refMeters = initialRemainingMeters.coerceAtLeast(MIN_REFERENCE_DISTANCE_METERS)
        val clampedCurrent = currentRemainingMeters.coerceAtLeast(0.0)
        val rawFraction = ((refMeters - clampedCurrent) / refMeters).coerceIn(0.0, 1.0)
        val rawPermille = (rawFraction * PROGRESS_MAX).roundToInt().coerceIn(0, PROGRESS_MAX)
        // Always show a visible starting position (>= 35/1000) once tracking locks so icon isn't clipped
        val floored = rawPermille.coerceAtLeast(35)
        return maxOf(previousMaxPermille.coerceIn(0, PROGRESS_MAX), floored)
    }

    /**
     * Selects or updates the strictly LIVE GPS-tracked vehicle approaching [rule]'s stop.
     * Never uses scheduled-only timetables.
     */
    fun selectBestApproachingLiveBus(
        rule: StopArrivalAlertRule,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        lockedVehicleId: String?,
        nowMillis: Long,
        maxLeadSecondsOverride: Long? = null,
    ): LiveBusMatchResult {
        val stop = rule.toTransitStop()
        val lineVehicles = liveVehicles.filter { v ->
            v.lineCode.equals(rule.lineCode, ignoreCase = true) ||
                v.rawRouteId.equals(rule.lineCode, ignoreCase = true)
        }

        // 1. If already tracking a specific bus, stay locked on that exact vehicleId
        if (!lockedVehicleId.isNullOrBlank()) {
            val lockedBus = lineVehicles.firstOrNull {
                it.vehicleId.equals(lockedVehicleId, ignoreCase = true) ||
                    it.label.equals(lockedVehicleId, ignoreCase = true)
            } ?: return LiveBusMatchResult.NoLiveBusFound

            val approach = GttFleetAnalyzer.estimateBusApproachToStop(
                bus = lockedBus,
                stop = stop,
                routePatterns = routePatterns,
                nowMillis = nowMillis,
                allowTrafficPaused = true,
            ) ?: return LiveBusMatchResult.NoLiveBusFound

            if (approach.alreadyPassed || approach.remainingMeters <= -45.0) {
                return LiveBusMatchResult.ArrivedOrPassed(vehicleLabel = lockedBus.label)
            }
            val liveGpsEtaSec = computeLiveGpsEtaSeconds(
                remainingMeters = approach.remainingMeters,
                intermediateStops = approach.intermediateStops,
                speedKmh = approach.bus.speedKmh,
            )
            val arrivingNow = approach.remainingMeters <= ARRIVAL_THRESHOLD_METERS ||
                liveGpsEtaSec <= ARRIVAL_THRESHOLD_SECONDS
            return LiveBusMatchResult.Approaching(
                approach = approach.copy(estimatedEtaSeconds = liveGpsEtaSec),
                isArrivingNow = arrivingNow,
            )
        }

        // 2. Otherwise search for the nearest live GPS bus on this line & direction within lead time
        val maxLeadSec = maxLeadSecondsOverride ?: (rule.leadMinutes.coerceIn(1, 45) * 60L + LEAD_TIME_GRACE_SECONDS)
        var bestApproach: GttFleetAnalyzer.BusStopApproach? = null
        for (bus in lineVehicles) {
            val approach = GttFleetAnalyzer.estimateBusApproachToStop(
                bus = bus,
                stop = stop,
                routePatterns = routePatterns,
                nowMillis = nowMillis,
                allowTrafficPaused = false,
            ) ?: continue
            if (approach.alreadyPassed) continue
            if (approach.remainingMeters < -35.0) continue
            val calibratedEtaSec = computeLiveGpsEtaSeconds(
                remainingMeters = approach.remainingMeters,
                intermediateStops = approach.intermediateStops,
                speedKmh = approach.bus.speedKmh,
            )
            if (calibratedEtaSec > maxLeadSec) continue
            val calibrated = approach.copy(estimatedEtaSeconds = calibratedEtaSec)
            if (bestApproach == null || calibrated.estimatedEtaSeconds < bestApproach.estimatedEtaSeconds) {
                bestApproach = calibrated
            }
        }

        val chosen = bestApproach ?: return LiveBusMatchResult.NoLiveBusFound
        val arrivingNow = chosen.remainingMeters <= ARRIVAL_THRESHOLD_METERS ||
            chosen.estimatedEtaSeconds <= ARRIVAL_THRESHOLD_SECONDS
        return LiveBusMatchResult.Approaching(
            approach = chosen,
            isArrivingNow = arrivingNow,
        )
    }

    fun formatNextTriggerLabel(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
        completedWindowKeys: Set<String> = emptySet(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String? {
        val next = findNextWindowStart(rules, nowMillis, completedWindowKeys, timeZone) ?: return null
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val targetCal = Calendar.getInstance(timeZone).apply { timeInMillis = next.startEpochMillis }
        val sameDay = nowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
        val tomorrowCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = tomorrowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            tomorrowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val dayLabel = when {
            next.startEpochMillis <= nowMillis -> tr("Attivo ora", "Active now")
            sameDay -> "${tr("Oggi", "Today")} ${next.window.formatStart()}"
            isTomorrow -> "${tr("Domani", "Tomorrow")} ${next.window.formatStart()}"
            else -> "${StopArrivalAlertRule.isoDayShortLabel(next.isoDay)} ${next.window.formatStart()}"
        }
        return dayLabel
    }
}
