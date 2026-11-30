package com.example.data.model

import androidx.compose.runtime.Immutable
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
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
        timeZone: TimeZone = TimeZone.getDefault(),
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

/**
 * Pure, deterministic schedule & GPS approach calculator for scheduled arrival alerts.
 */
object ArrivalScheduleCalculator {

    const val PROGRESS_MAX = 1000
    const val MIN_REFERENCE_DISTANCE_METERS = 500.0
    const val ARRIVAL_THRESHOLD_METERS = 115.0
    const val ARRIVAL_THRESHOLD_SECONDS = 40L
    const val LEAD_TIME_GRACE_SECONDS = 30L
    const val MANUAL_TEST_HORIZON_SECONDS = 25L * 60L
    const val PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX = "CAPOLINEA_"
    const val PRE_DEPARTURE_DISPLAY_LABEL = "CAPOLINEA"
    const val PRE_DEPARTURE_MAX_PROGRESS_PERMILLE = 115
    const val NEAR_CAPOLINEA_DISTANCE_METERS = 1_500.0
    const val PRE_DEPARTURE_ANCHOR_MAX_DRIFT_SECONDS = 3L * 60L
    const val ONE_SHOT_SEARCH_DURATION_MS = 45L * 60L * 1000L
    const val ONE_SHOT_EMPTY_LINE_TIMEOUT_MS = 15L * 60L * 1000L
    const val ONE_SHOT_MIN_CATCHABLE_FLOOR_SECONDS = 120L
    const val ONE_SHOT_CITY_ONLINE_MIN_VEHICLES = 25
    private const val ORIGIN_TERMINUS_PROXIMITY_METERS = 260.0

    fun buildOneShotWindowKey(ruleId: String, startEpochMillis: Long): String =
        "$ruleId|ONESHOT|$startEpochMillis"

    fun isOneShotRuleExpired(rule: StopArrivalAlertRule, nowMillis: Long): Boolean =
        rule.isOneShot && (rule.oneShotEndEpochMillis <= 0L || nowMillis >= rule.oneShotEndEpochMillis)

    /**
     * Resolves a user-picked `HH:mm` start minute into the next future epoch timestamp
     * (today if at least 30 seconds in the future, otherwise tomorrow).
     */
    fun computeOneShotStartEpochMillis(
        minuteOfDay: Int,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        val targetCal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, clamped / 60)
            set(Calendar.MINUTE, clamped % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (targetCal.timeInMillis <= nowMillis + 30_000L) {
            targetCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return targetCal.timeInMillis
    }

    /**
     * Computes the minimum initial ETA (in seconds) required before a one-shot ("una tantum")
     * alert locks onto an approaching bus.
     *
     * Prevents an already-almost-arriving bus (e.g. 2 min away when the user asked for 10–15 min
     * notice) from consuming and deleting the one-shot alert before the user can catch it, while
     * gracefully adapting to stops very close to their origin capolinea.
     */
    fun computeOneShotMinInitialLockEtaSeconds(
        leadMinutes: Int,
        originMetrics: OriginStopMetrics? = null,
    ): Long {
        val leadSec = leadMinutes.coerceIn(3, 30) * 60L
        val baseMinSec = maxOf(150L, leadSec / 2L)
        if (originMetrics != null && originMetrics.travelSeconds in 1L until baseMinSec) {
            val capolineaFloor = (originMetrics.travelSeconds * 0.65).toLong()
            return capolineaFloor.coerceIn(ONE_SHOT_MIN_CATCHABLE_FLOOR_SECONDS, baseMinSec)
        }
        return baseMinSec
    }

    fun formatOneShotSummary(
        startEpochMillis: Long,
        endEpochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (startEpochMillis <= 0L || endEpochMillis <= startEpochMillis) {
            return tr("Una volta", "One-shot")
        }
        val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = startEpochMillis }
        val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = endEpochMillis }
        val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val startStr = TimeWindow.formatMinuteOfDay(
            startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE),
        )
        val endStr = TimeWindow.formatMinuteOfDay(
            endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE),
        )
        val sameDay = nowCal.get(Calendar.YEAR) == startCal.get(Calendar.YEAR) &&
            nowCal.get(Calendar.DAY_OF_YEAR) == startCal.get(Calendar.DAY_OF_YEAR)
        val tomorrowCal = (nowCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = tomorrowCal.get(Calendar.YEAR) == startCal.get(Calendar.YEAR) &&
            tomorrowCal.get(Calendar.DAY_OF_YEAR) == startCal.get(Calendar.DAY_OF_YEAR)

        return when {
            nowMillis in startEpochMillis until endEpochMillis ->
                tr("Una volta · Attivo fino alle $endStr", "One-shot · Active until $endStr")
            sameDay ->
                tr("Una volta · Oggi $startStr – $endStr", "One-shot · Today $startStr – $endStr")
            isTomorrow ->
                tr("Una volta · Domani $startStr – $endStr", "One-shot · Tomorrow $startStr – $endStr")
            else ->
                tr("Una volta · $startStr – $endStr", "One-shot · $startStr – $endStr")
        }
    }

    /**
     * Calibrated, monotonic Turin urban ETA computed from real along-route GPS distance,
     * intermediate stops, and live vehicle speed.
     *
     * - Strictly monotonic across `0..50 km/h` (eliminates the jump where `<10 km/h` or null speed
     *   previously fell back to a faster baseline than `12..20 km/h` cruising).
     * - Distance-adaptive speed weight: instantaneous speed carries higher weight near the stop
     *   (`<= 800m`: 42%) and gradually yields to Turin's urban cruise baseline on longer stretches
     *   (`>= 2200m`: 22%) so brief traffic-light stops or green-wave bursts don't whip long ETAs.
     */
    fun computeLiveGpsEtaSeconds(
        remainingMeters: Double,
        intermediateStops: Int,
        speedKmh: Float?,
    ): Long {
        if (remainingMeters <= ARRIVAL_THRESHOLD_METERS) return 20L
        val urbanBaselineMs = 5.4
        val movingSpeedMs = if (speedKmh != null && speedKmh >= 0f) {
            val instantMs = ((speedKmh.coerceIn(0f, 50f) / 3.6) * 0.88).coerceIn(3.2, 9.0)
            val distFrac = ((remainingMeters - 800.0) / 1_400.0).coerceIn(0.0, 1.0)
            val instantWeight = 0.42 - (distFrac * 0.20)
            ((instantMs * instantWeight) + (urbanBaselineMs * (1.0 - instantWeight))).coerceIn(3.8, 7.6)
        } else {
            urbanBaselineMs
        }
        val rawSec = (remainingMeters / movingSpeedMs) + (intermediateStops.coerceAtLeast(0) * 12.0)
        return rawSec.toLong().coerceIn(25L, 48L * 60L)
    }

    /**
     * Temporally smooths successive live GPS ETA samples while staying honest about real urban
     * traffic and long red lights:
     * - When actively advancing along the route, applies a time-adaptive EMA that prevents upward
     *   micro-bounces and sudden -60s cliffs from momentary speed spikes or stop boundary crossings.
     * - When paused at a red light or crawling in heavy traffic, holds the countdown steady rather
     *   than falsely ticking down and lets ETA drift gently upward as real delay accumulates.
     * - On final approach (`<= 300m`), converges quickly so arrival notifications remain punctual.
     */
    fun smoothLiveTrackingEtaSeconds(
        previousEtaSeconds: Long,
        rawEtaSeconds: Long,
        elapsedSeconds: Long,
        distanceCoveredMeters: Double,
        remainingMeters: Double,
        speedKmh: Float?,
        isTrafficPaused: Boolean,
    ): Long {
        val clampedRaw = rawEtaSeconds.coerceIn(20L, 48L * 60L)
        if (previousEtaSeconds <= 0L || elapsedSeconds >= 45L) return clampedRaw
        if (elapsedSeconds <= 0L) return previousEtaSeconds

        val covered = distanceCoveredMeters.coerceAtLeast(0.0)
        val avgSpeedMs = covered / elapsedSeconds.toDouble()
        val isPausedOrCrawling = isTrafficPaused ||
            (covered < 8.0 && (speedKmh == null || speedKmh < 8f)) ||
            (elapsedSeconds >= 10L && avgSpeedMs < 1.2)

        if (isPausedOrCrawling) {
            val target = if (isTrafficPaused) {
                maxOf(clampedRaw, previousEtaSeconds + (elapsedSeconds / 2L).coerceAtLeast(1L))
            } else {
                clampedRaw
            }
            return if (target > previousEtaSeconds) {
                val maxUp = maxOf(2L, (elapsedSeconds * 0.45).roundToInt().toLong())
                val step = ((target - previousEtaSeconds) * 0.35).roundToInt().toLong().coerceIn(1L, maxUp)
                (previousEtaSeconds + step).coerceAtMost(target)
            } else {
                val maxDown = if (remainingMeters <= 300.0) 8L else 3L
                maxOf(target, previousEtaSeconds - maxDown)
            }.coerceIn(25L, 48L * 60L)
        }

        val decayedPrev = (previousEtaSeconds - elapsedSeconds).coerceAtLeast(25L)
        val tauSec = if (remainingMeters <= 350.0) 10.0 else 22.0
        val alpha = (1.0 - kotlin.math.exp(-elapsedSeconds.toDouble() / tauSec)).coerceIn(0.14, 0.72)
        var smoothed = (decayedPrev * (1.0 - alpha) + clampedRaw * alpha).roundToInt().toLong()

        val activelyCruising = covered >= 15.0 && avgSpeedMs >= 2.5
        if (smoothed > previousEtaSeconds) {
            if (activelyCruising) {
                smoothed = if (clampedRaw > previousEtaSeconds + 60L) {
                    previousEtaSeconds + maxOf(1L, elapsedSeconds / 4L)
                } else {
                    previousEtaSeconds
                }
            } else {
                val maxUp = maxOf(3L, (elapsedSeconds * 0.5).roundToInt().toLong())
                smoothed = minOf(smoothed, previousEtaSeconds + maxUp)
            }
        } else if (remainingMeters > 300.0) {
            val maxDown = elapsedSeconds + maxOf(10L, elapsedSeconds * 2L)
            smoothed = maxOf(smoothed, previousEtaSeconds - maxDown)
        }

        return smoothed.coerceIn(25L, 48L * 60L)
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
        if (rule.isOneShot) {
            if (rule.oneShotStartEpochMillis <= 0L || rule.oneShotEndEpochMillis <= rule.oneShotStartEpochMillis) {
                return null
            }
            if (nowMillis !in rule.oneShotStartEpochMillis until rule.oneShotEndEpochMillis) {
                return null
            }
            val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = rule.oneShotStartEpochMillis }
            val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = rule.oneShotEndEpochMillis }
            val startMin = startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE)
            val endMinRaw = endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE)
            val safeEndMin = if (endMinRaw > startMin) endMinRaw else 1440
            return ActiveWindowInstance(
                ruleId = rule.id,
                windowKey = buildOneShotWindowKey(rule.id, rule.oneShotStartEpochMillis),
                isoDay = calendarToIsoDay(startCal.get(Calendar.DAY_OF_WEEK)),
                window = TimeWindow(startMin, safeEndMin.coerceAtLeast((startMin + 5).coerceAtMost(1440))),
                startEpochMillis = rule.oneShotStartEpochMillis,
                endEpochMillis = rule.oneShotEndEpochMillis,
            )
        }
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
     * within the next 8 days (including one-shot epoch windows).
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
            if (!rule.enabled) continue
            if (rule.isOneShot) {
                if (rule.oneShotStartEpochMillis <= 0L || rule.oneShotEndEpochMillis <= nowMillis) continue
                val key = buildOneShotWindowKey(rule.id, rule.oneShotStartEpochMillis)
                if (key in completedWindowKeys) continue
                val triggerMs = if (nowMillis < rule.oneShotStartEpochMillis) {
                    rule.oneShotStartEpochMillis
                } else {
                    nowMillis
                }
                val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = rule.oneShotStartEpochMillis }
                val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = rule.oneShotEndEpochMillis }
                val startMin = startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE)
                val endMinRaw = endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE)
                val safeEndMin = if (endMinRaw > startMin) endMinRaw else 1440
                if (best == null || triggerMs < best.startEpochMillis) {
                    best = NextWindowTrigger(
                        ruleId = rule.id,
                        lineCode = rule.lineCode,
                        stopName = rule.stopName,
                        startEpochMillis = triggerMs,
                        isoDay = calendarToIsoDay(startCal.get(Calendar.DAY_OF_WEEK)),
                        window = TimeWindow(startMin, safeEndMin.coerceAtLeast((startMin + 5).coerceAtMost(1440))),
                    )
                }
                continue
            }
            if (rule.daysOfWeek.isEmpty()) continue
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
     * Rejects stale/lagged cross-feed coordinates (e.g. a 53s-old BusOne edge sample arriving
     * right after a 14s-old GTT sample) so remaining distance and ETA never bounce backward.
     */
    fun shouldAcceptLockedSample(
        existing: ActiveLiveTrackState,
        newBusTimestampSeconds: Long,
        newRemainingMeters: Double,
        nowMillis: Long,
    ): Boolean {
        val elapsedSinceLastSeenMs = (nowMillis - existing.lastSeenAtMillis).coerceAtLeast(0L)
        if (elapsedSinceLastSeenMs >= 45_000L) {
            return true
        }
        if (existing.lastBusTimestampSeconds > 0L &&
            newBusTimestampSeconds > 0L &&
            newBusTimestampSeconds < existing.lastBusTimestampSeconds - 4L
        ) {
            return false
        }
        if (newRemainingMeters > existing.lastRemainingMeters + 25.0) {
            return false
        }
        return true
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
        excludedVehicleIds: Set<String> = emptySet(),
        minInitialEtaSeconds: Long = 0L,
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
                isLockedTrack = true,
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
        val excludedUpper = if (excludedVehicleIds.isEmpty()) {
            emptySet()
        } else {
            excludedVehicleIds.mapTo(HashSet()) { it.trim().uppercase() }
        }
        val maxLeadSec = maxLeadSecondsOverride ?: (rule.leadMinutes.coerceIn(1, 45) * 60L + LEAD_TIME_GRACE_SECONDS)
        val effectiveMinInitialSec = minInitialEtaSeconds.coerceAtLeast(0L).coerceAtMost(maxLeadSec)
        var bestApproach: GttFleetAnalyzer.BusStopApproach? = null
        for (bus in lineVehicles) {
            if (excludedUpper.isNotEmpty() &&
                (bus.vehicleId.trim().uppercase() in excludedUpper ||
                    bus.label.trim().uppercase() in excludedUpper)
            ) {
                continue
            }
            val approach = GttFleetAnalyzer.estimateBusApproachToStop(
                bus = bus,
                stop = stop,
                routePatterns = routePatterns,
                nowMillis = nowMillis,
                allowTrafficPaused = false,
                requireDepartedFromOrigin = true,
            ) ?: continue
            if (approach.alreadyPassed) continue
            if (approach.remainingMeters < -35.0) continue
            val calibratedEtaSec = computeLiveGpsEtaSeconds(
                remainingMeters = approach.remainingMeters,
                intermediateStops = approach.intermediateStops,
                speedKmh = approach.bus.speedKmh,
            )
            if (calibratedEtaSec > maxLeadSec) continue
            if (effectiveMinInitialSec > 0L &&
                (calibratedEtaSec < effectiveMinInitialSec || approach.remainingMeters <= ARRIVAL_THRESHOLD_METERS)
            ) {
                continue
            }
            val calibrated = approach.copy(estimatedEtaSeconds = calibratedEtaSec)
            if (bestApproach == null || calibrated.estimatedEtaSeconds < bestApproach.estimatedEtaSeconds) {
                bestApproach = calibrated
            }
        }

        val chosen = bestApproach ?: return LiveBusMatchResult.NoLiveBusFound
        val arrivingNow = effectiveMinInitialSec <= 0L && (
            chosen.remainingMeters <= ARRIVAL_THRESHOLD_METERS ||
                chosen.estimatedEtaSeconds <= ARRIVAL_THRESHOLD_SECONDS
            )
        return LiveBusMatchResult.Approaching(
            approach = chosen,
            isArrivingNow = arrivingNow,
        )
    }

    /**
     * Returns a non-null diagnostic reason ONLY when a currently locked live vehicle is freshly
     * observed on the same line, outside terminus turnaround zones, and unambiguously travelling
     * in the opposite direction to [rule]'s target stop.
     *
     * Intentionally conservative: never triggers on stale GPS, red-light pauses (`bearing == null`),
     * sharp 90°-135° intersections, or capolinea bay loops.
     */
    fun detectConfirmedOppositeDirectionLock(
        rule: StopArrivalAlertRule,
        lockedBus: BusVehicle,
        routePatterns: List<RoutePattern>,
        lastRemainingMeters: Double,
        nowMillis: Long,
    ): String? {
        val matchesLine = lockedBus.lineCode.equals(rule.lineCode, ignoreCase = true) ||
            lockedBus.rawRouteId.equals(rule.lineCode, ignoreCase = true)
        if (!matchesLine || routePatterns.isEmpty()) return null

        val gpsAgeSec = lockedBus.gpsAgeSeconds(nowMillis)
        if (gpsAgeSec == null || gpsAgeSec > 45L) return null

        val spatial = GttFleetAnalyzer.assessSpatial(lockedBus, routePatterns)
        val health = GttFleetAnalyzer.assessWithSpatial(lockedBus, spatial, nowMillis)
        if (health.isInDepot || health.isStaleGps || health.isOffRoute) return null
        if (GttFleetAnalyzer.isConfirmedMatoPhantomWithSpatial(lockedBus, spatial, true, nowMillis)) return null
        if (spatial.isNearTerminus) return null

        val stop = rule.toTransitStop()
        val matchingPattern = routePatterns
            .filter { it.directionId == stop.directionId && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: routePatterns.firstOrNull { it.directionId == stop.directionId && it.points.size >= 2 }
            ?: return null

        val poly = matchingPattern.points
        val busProj = GttFleetAnalyzer.projectAlongPolyline(lockedBus.latitude, lockedBus.longitude, poly) ?: return null
        val stopProj = GttFleetAnalyzer.projectAlongPolyline(stop.lat, stop.lon, poly) ?: return null
        if (busProj.perpMeters > 280.0 || stopProj.perpMeters > 200.0) return null
        if (busProj.alongMeters <= 220.0) return null

        val explicitOppDir = lockedBus.directionId != null && lockedBus.directionId != stop.directionId
        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(
            bus = lockedBus,
            routePatterns = routePatterns,
            previousDirectionId = null,
        )
        val tangentDiff = lockedBus.bearing?.let {
            GttFleetAnalyzer.angleDiffDeg(it.toDouble(), busProj.tangentBearingDeg)
        }
        val strictOppositeHeading = tangentDiff != null && tangentDiff >= 145.0
        val movingSpeed = (lockedBus.speedKmh ?: 0f) >= 8f
        val currentRemaining = stopProj.alongMeters - busProj.alongMeters
        val movedAwayMeters = currentRemaining - lastRemainingMeters

        val confirmedOpposite = (explicitOppDir && strictOppositeHeading) ||
            (strictOppositeHeading && (movingSpeed || movedAwayMeters >= 60.0) &&
                (resolvedDir == null || resolvedDir != stop.directionId)) ||
            (explicitOppDir && resolvedDir != null && resolvedDir != stop.directionId &&
                movingSpeed && (tangentDiff == null || tangentDiff >= 135.0))
        if (!confirmedOpposite) return null

        return "src=${lockedBus.sourceName},dir=${lockedBus.directionId},brg=${lockedBus.bearing?.roundToInt() ?: -1}°,diff=${tangentDiff?.roundToInt() ?: -1}°,spd=${lockedBus.speedKmh?.roundToInt() ?: -1}kmh"
    }

    /**
     * Computes along-route distance and baseline urban travel time from the origin capolinea
     * of [stop.directionId] to [stop]. Used to detect stops located close enough to a capolinea
     * that a user's `leadMinutes` window begins before the bus leaves the bay.
     */
    fun estimateOriginToStopMetrics(
        stop: TransitStop,
        routePatterns: List<RoutePattern>,
    ): OriginStopMetrics? {
        val matchingPattern = routePatterns
            .filter { it.directionId == stop.directionId && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: routePatterns.firstOrNull { it.directionId == stop.directionId && it.points.size >= 2 }
            ?: return null

        val poly = matchingPattern.points
        val stopProj = GttFleetAnalyzer.projectAlongPolyline(stop.lat, stop.lon, poly) ?: return null
        if (stopProj.perpMeters > 200.0) return null

        var intermediateStops = 0
        if (stopProj.alongMeters > 100.0 && matchingPattern.stops.isNotEmpty()) {
            for (st in matchingPattern.stops) {
                if (st.stopId.equals(stop.stopId, ignoreCase = true) ||
                    st.stopCode.equals(stop.stopCode, ignoreCase = true)
                ) {
                    continue
                }
                val p = GttFleetAnalyzer.projectAlongPolyline(st.lat, st.lon, poly) ?: continue
                if (p.perpMeters <= 120.0 && p.alongMeters > 45.0 && p.alongMeters < stopProj.alongMeters - 50.0) {
                    intermediateStops++
                }
            }
        }

        val distance = stopProj.alongMeters.coerceAtLeast(0.0)
        val travelSec = computeLiveGpsEtaSeconds(
            remainingMeters = distance,
            intermediateStops = intermediateStops,
            speedKmh = null,
        )
        val originPoint = matchingPattern.stops.firstOrNull()?.let { GeoPoint(it.lat, it.lon) }
            ?: matchingPattern.points.firstOrNull()
        return OriginStopMetrics(
            distanceMeters = distance,
            intermediateStops = intermediateStops,
            travelSeconds = travelSec,
            originPoint = originPoint,
        )
    }

    /**
     * Returns true when a real live non-depot vehicle of [lineCode] is currently sitting near
     * the origin capolinea of [originPoint]. Fast-moving vehicles already confirmed on the opposite
     * direction passing nearby are ignored.
     */
    fun hasBusAtOriginTerminus(
        lineCode: String,
        originPoint: GeoPoint?,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        targetDirectionId: Int? = null,
    ): Boolean {
        if (originPoint == null || liveVehicles.isEmpty()) return false
        return liveVehicles.any { v ->
            val matchesLine = v.lineCode.equals(lineCode, ignoreCase = true) ||
                v.rawRouteId.equals(lineCode, ignoreCase = true)
            if (!matchesLine) return@any false
            val spatial = GttFleetAnalyzer.assessSpatial(v, routePatterns)
            val health = GttFleetAnalyzer.assessWithSpatial(v, spatial, nowMillis)
            if (health.isInDepot || health.isStaleGps || health.isOffRoute) return@any false
            if (GttFleetAnalyzer.isConfirmedMatoPhantomWithSpatial(v, spatial, routePatterns.isNotEmpty(), nowMillis)) {
                return@any false
            }
            val distToOrigin = GttFleetAnalyzer.haversineMeters(
                v.latitude,
                v.longitude,
                originPoint.lat,
                originPoint.lon,
            )
            if (distToOrigin > ORIGIN_TERMINUS_PROXIMITY_METERS) return@any false
            if (targetDirectionId != null && (v.speedKmh ?: 0f) >= 15f) {
                val resolvedDir = GttFleetAnalyzer.resolveDirectionId(v, routePatterns)
                if (resolvedDir != null && resolvedDir != targetDirectionId) return@any false
            }
            true
        }
    }

    /**
     * Validates that a live physical [bus] linked to a pre-departure capolinea arrival is actually
     * healthy, on the same line, and either resting at the origin terminus waiting to depart or
     * actively approaching [rule]'s stop on the correct direction.
     */
    fun isPreDepartureLinkedVehicleValid(
        bus: BusVehicle,
        rule: StopArrivalAlertRule,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        originMetrics: OriginStopMetrics? = estimateOriginToStopMetrics(rule.toTransitStop(), routePatterns),
    ): Boolean {
        val sameLine = bus.lineCode.equals(rule.lineCode, ignoreCase = true) ||
            bus.rawRouteId.equals(rule.lineCode, ignoreCase = true)
        if (!sameLine) return false

        val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns)
        val health = GttFleetAnalyzer.assessWithSpatial(bus, spatial, nowMillis)
        if (health.isInDepot ||
            GttFleetAnalyzer.isConfirmedMatoPhantomWithSpatial(bus, spatial, routePatterns.isNotEmpty(), nowMillis)
        ) {
            return false
        }

        val stop = rule.toTransitStop()
        val originPoint = originMetrics?.originPoint
        val nearOriginTerminus = originPoint != null &&
            GttFleetAnalyzer.haversineMeters(
                bus.latitude,
                bus.longitude,
                originPoint.lat,
                originPoint.lon,
            ) <= ORIGIN_TERMINUS_PROXIMITY_METERS

        if (nearOriginTerminus) {
            // Inside the origin capolinea bay/turnaround loop:
            // - Allow normal layovers (up to 15m stale timestamp) and bay-exit pivots at 15-25 km/h.
            // - Reject only fast-moving vehicles confirmed on the opposite direction or already past stop.
            val gpsAgeSec = bus.gpsAgeSeconds(nowMillis)
            if (gpsAgeSec != null && gpsAgeSec >= 15L * 60L && !bus.hasRecentPhysicalMovement(nowMillis, 240L)) {
                return false
            }
            if ((bus.speedKmh ?: 0f) >= 15f) {
                val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, routePatterns)
                if (resolvedDir != null && resolvedDir != stop.directionId) {
                    return false
                }
            }
            val linkedApproach = GttFleetAnalyzer.estimateBusApproachToStop(
                bus = bus,
                stop = stop,
                routePatterns = routePatterns,
                nowMillis = nowMillis,
                allowTrafficPaused = true,
                isLockedTrack = false,
            )
            if (linkedApproach != null && linkedApproach.alreadyPassed) {
                return false
            }
            return true
        }

        if (health.isStaleGps || health.isOffRoute) {
            return false
        }
        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(bus, routePatterns)
        if (resolvedDir != null && resolvedDir != stop.directionId) {
            return false
        }
        val linkedApproach = GttFleetAnalyzer.estimateBusApproachToStop(
            bus = bus,
            stop = stop,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            allowTrafficPaused = true,
            isLockedTrack = false,
        )
        if (linkedApproach == null || linkedApproach.alreadyPassed) {
            return false
        }
        return true
    }

    /**
     * Selects a reliable upcoming pre-departure arrival from Palina / MaTO when no moving GPS bus
     * has left the origin capolinea yet and the stop is close enough (or a bus is parked at the
     * origin bay) that the user's `leadMinutes` window starts prior to departure.
     *
     * Rejects uncorroborated static/scheduled entries when city fleet telemetry is active and the
     * requested line has zero buses in service.
     */
    fun selectPreDepartureCapolineaArrival(
        rule: StopArrivalAlertRule,
        arrivals: List<StopArrival>,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        maxLeadSecondsOverride: Long? = null,
        anchorEpochSeconds: Long? = null,
        anchorVehicleId: String? = null,
        excludedVehicleIds: Set<String> = emptySet(),
        excludedScheduledEpochs: Set<Long> = emptySet(),
        minInitialEtaSeconds: Long = 0L,
    ): StopArrival? {
        if (arrivals.isEmpty()) return null
        val stop = rule.toTransitStop()
        val nowSec = nowMillis / 1000L
        val maxLeadSec = maxLeadSecondsOverride
            ?: (rule.leadMinutes.coerceIn(1, 45) * 60L + LEAD_TIME_GRACE_SECONDS)

        val originMetrics = estimateOriginToStopMetrics(stop, routePatterns)
        val busAtOrigin = hasBusAtOriginTerminus(
            lineCode = rule.lineCode,
            originPoint = originMetrics?.originPoint,
            liveVehicles = liveVehicles,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            targetDirectionId = stop.directionId,
        )
        val nearOriginWithinLead = originMetrics != null &&
            originMetrics.distanceMeters <= NEAR_CAPOLINEA_DISTANCE_METERS &&
            originMetrics.travelSeconds <= maxLeadSec
        val reachableFromOrigin = originMetrics == null || originMetrics.travelSeconds <= maxLeadSec
        if (!nearOriginWithinLead && !(busAtOrigin && reachableFromOrigin)) return null

        val isInitialAcquisition = anchorEpochSeconds == null || anchorEpochSeconds <= 0L
        val baseMinPreDepEtaSec = if (originMetrics != null && originMetrics.distanceMeters >= 500.0) {
            val factor = if (!isInitialAcquisition) 0.45 else 0.55
            maxOf(45L, (originMetrics.travelSeconds * factor).toLong())
        } else {
            45L
        }
        val minPreDepEtaSec = if (isInitialAcquisition && minInitialEtaSeconds > 0L) {
            maxOf(baseMinPreDepEtaSec, minInitialEtaSeconds).coerceAtMost(maxLeadSec)
        } else {
            baseMinPreDepEtaSec
        }

        val lineVehicles = liveVehicles.filter { v ->
            (v.lineCode.equals(rule.lineCode, ignoreCase = true) ||
                v.rawRouteId.equals(rule.lineCode, ignoreCase = true)) &&
                !GttFleetAnalyzer.assess(v, routePatterns, nowMillis).isInDepot
        }
        val lineActiveInService = lineVehicles.isNotEmpty()
        val fleetOnline = liveVehicles.isNotEmpty()
        val excludedUpper = if (excludedVehicleIds.isEmpty()) {
            emptySet()
        } else {
            excludedVehicleIds.mapTo(HashSet()) { it.trim().uppercase() }
        }
        val normalizedAnchorVid = anchorVehicleId?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(PRE_DEPARTURE_DISPLAY_LABEL, ignoreCase = true) }

        val candidates = arrivals.filter { arr ->
            if (!arr.lineCode.equals(rule.lineCode, ignoreCase = true)) return@filter false
            val etaSec = arr.arrivalEpochSeconds - nowSec
            if (etaSec !in minPreDepEtaSec..maxLeadSec) return@filter false

            if (excludedScheduledEpochs.isNotEmpty() &&
                excludedScheduledEpochs.any { kotlin.math.abs(arr.arrivalEpochSeconds - it) <= 120L }
            ) {
                return@filter false
            }

            if (anchorEpochSeconds != null && anchorEpochSeconds > 0L) {
                if (kotlin.math.abs(arr.arrivalEpochSeconds - anchorEpochSeconds) > PRE_DEPARTURE_ANCHOR_MAX_DRIFT_SECONDS) {
                    return@filter false
                }
            }

            // Anti-ghost check:
            // - GTT Palina (`isRealtime = true` or official Palina AVM slot) is authoritative.
            // - Other scheduled slots (`Orario GTT` offline / `Orario MATO` / `Orario`) require
            //   line activity on GPS when the city feed is online so suppressed trips cannot fire.
            val trustedSource = arr.isRealtime ||
                arr.sourceLabel.equals("GTT Palina", ignoreCase = true) ||
                (lineActiveInService || (!fleetOnline && originMetrics != null))
            if (!trustedSource) return@filter false

            val linkedVid = arr.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
            if (normalizedAnchorVid != null && linkedVid != null && !linkedVid.equals(normalizedAnchorVid, ignoreCase = true)) {
                return@filter false
            }
            if (linkedVid != null) {
                if (excludedUpper.isNotEmpty() && linkedVid.uppercase() in excludedUpper) {
                    return@filter false
                }
                val linkedBus = liveVehicles.firstOrNull {
                    it.vehicleId.equals(linkedVid, ignoreCase = true) ||
                        it.label.equals(linkedVid, ignoreCase = true)
                }
                if (linkedBus != null &&
                    !isPreDepartureLinkedVehicleValid(
                        bus = linkedBus,
                        rule = rule,
                        routePatterns = routePatterns,
                        nowMillis = nowMillis,
                        originMetrics = originMetrics,
                    )
                ) {
                    return@filter false
                }
            }
            true
        }

        return candidates.sortedWith(
            compareBy<StopArrival> { it.arrivalEpochSeconds }
                .thenByDescending { it.isRealtime }
                .thenByDescending { !it.vehicleId.isNullOrBlank() },
        ).firstOrNull()
    }

    /**
     * Progress (`35..PRE_DEPARTURE_MAX_PROGRESS_PERMILLE`) while waiting at capolinea before departure,
     * keeping ~88% of the progress bar available for the real street ride once the bus departs.
     */
    fun computePreDepartureProgressPermille(
        previousMaxPermille: Int,
        etaSeconds: Long,
        leadMinutes: Int,
    ): Int {
        val totalSec = (leadMinutes.coerceIn(1, 45) * 60L).toDouble().coerceAtLeast(60.0)
        val fraction = ((totalSec - etaSeconds.coerceAtLeast(0L).toDouble()) / totalSec).coerceIn(0.0, 1.0)
        val scaled = (35 + (fraction * (PRE_DEPARTURE_MAX_PROGRESS_PERMILLE - 35)).roundToInt())
            .coerceIn(35, PRE_DEPARTURE_MAX_PROGRESS_PERMILLE)
        return maxOf(previousMaxPermille.coerceIn(35, PROGRESS_MAX), scaled)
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
