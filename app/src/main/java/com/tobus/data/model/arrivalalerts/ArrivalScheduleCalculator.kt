package com.tobus.data.model.arrivalalerts

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.core.TurinTimeZone
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.RoutePassMatcher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Pure, deterministic schedule & GPS approach calculator for scheduled arrival alerts.
 */
object ArrivalScheduleCalculator {

    const val PROGRESS_MAX = 1000
    const val MIN_REFERENCE_DISTANCE_METERS = 500.0
    const val ARRIVAL_THRESHOLD_METERS = 115.0
    const val ARRIVAL_THRESHOLD_SECONDS = 40L

    /** Up to this distance between stops the city speed of [computeLiveGpsEtaSeconds] holds. */
    private const val CITY_STOP_GAP_METERS = 350.0

    /** 43 km/h, for the metres beyond [CITY_STOP_GAP_METERS]. */
    private const val OPEN_ROAD_SPEED_MS = 12.0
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
    internal const val ORIGIN_TERMINUS_PROXIMITY_METERS = 260.0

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
        timeZone: TimeZone = TurinTimeZone,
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
     * Start of a one-shot alert the user confirmed for [startEpochMillis]. A start that went by meanwhile (the notification
     * permission was being asked) means now: going through [computeOneShotStartEpochMillis] it became tomorrow, and the
     * alert stayed silent for the bus the user was waiting for.
     */
    fun resolveOneShotStartEpochMillis(startEpochMillis: Long, minuteOfDay: Int, nowMillis: Long): Long = when {
        startEpochMillis > nowMillis -> startEpochMillis
        nowMillis - startEpochMillis < ONE_SHOT_SEARCH_DURATION_MS -> nowMillis
        else -> computeOneShotStartEpochMillis(minuteOfDay, nowMillis)
    }

    /**
     * Computes an exact future start epoch for a one-shot live alert targeting a scheduled
     * timetable arrival ([targetArrivalEpochSeconds]) with [leadMinutes] advance notice.
     *
     * Starts searching 3 minutes before the lead window opens (`target - (leadMinutes + 3) min`)
     * so earlier buses are naturally skipped by the catchable floor while slight early arrivals
     * and up to ~30 min delays are still caught within the 45-minute search window.
     * Returns `null` if the suggested start is already imminent (`<= 60s` ahead), signaling `startNow`.
     */
    fun computeSuggestedOneShotStartEpochMillis(
        targetArrivalEpochSeconds: Long,
        leadMinutes: Int,
        nowMillis: Long,
    ): Long? {
        val clampedLead = leadMinutes.coerceIn(3, 30)
        val rawStartMs = (targetArrivalEpochSeconds * 1000L) - ((clampedLead + 3L) * 60_000L)
        return rawStartMs.takeIf { it > nowMillis + 60_000L }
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

    /**
     * "Today", "Tomorrow" or "Sun 27". The late runs of tomorrow's timetable leave after midnight, the day after
     * tomorrow: "Tomorrow 00:31" would read as one night too early.
     */
    fun turinDayName(epochMillis: Long, nowMillis: Long, timeZone: TimeZone = TurinTimeZone): String {
        fun day(offset: Int, millis: Long) = Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            add(Calendar.DAY_OF_YEAR, offset)
        }
        fun sameDay(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        val target = day(0, epochMillis)
        return when {
            sameDay(target, day(0, nowMillis)) -> tr("Oggi", "Today")
            sameDay(target, day(1, nowMillis)) -> tr("Domani", "Tomorrow")
            else -> "${StopArrivalAlertRule.isoDayShortLabel(calendarToIsoDay(target.get(Calendar.DAY_OF_WEEK)))} ${target.get(Calendar.DAY_OF_MONTH)}"
        }
    }

    fun formatOneShotSummary(
        startEpochMillis: Long,
        endEpochMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TurinTimeZone,
    ): String {
        if (startEpochMillis <= 0L || endEpochMillis <= startEpochMillis) {
            return tr("Una volta", "One-shot")
        }
        val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = startEpochMillis }
        val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = endEpochMillis }
        val startStr = TimeWindow.formatMinuteOfDay(
            startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE),
        )
        val endStr = TimeWindow.formatMinuteOfDay(
            endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE),
        )
        return when {
            nowMillis in startEpochMillis until endEpochMillis ->
                tr("Una volta · Attivo fino alle $endStr", "One-shot · Active until $endStr")
            else -> {
                val day = turinDayName(startEpochMillis, nowMillis, timeZone)
                tr("Una volta · $day $startStr – $endStr", "One-shot · $day $startStr – $endStr")
            }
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
     * - Stops far apart ([averageStopGapMeters] over [CITY_STOP_GAP_METERS], suburban lines): the metres beyond are run at
     *   [OPEN_ROAD_SPEED_MS]. With the city speed alone "5 minutes" left 2.4 on 25/12/2026 where stops are over 550 m apart,
     *   and under 3 on 56% of the same stretches in the timetable of a weekday rush hour (now 18%). In the city nothing changes.
     */
    fun computeLiveGpsEtaSeconds(
        remainingMeters: Double,
        intermediateStops: Int,
        speedKmh: Float?,
        averageStopGapMeters: Double? = null,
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
        // One average speed for the whole way, so the countdown does not jump when the bus passes a stop
        val fastShare = averageStopGapMeters?.let { ((it - CITY_STOP_GAP_METERS) / it).coerceAtLeast(0.0) } ?: 0.0
        val secondsPerMeter = (1.0 - fastShare) / movingSpeedMs + fastShare / OPEN_ROAD_SPEED_MS
        val rawSec = remainingMeters * secondsPerMeter + (intermediateStops.coerceAtLeast(0) * 12.0)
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
        timeZone: TimeZone = TurinTimeZone,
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

        val startCal = buildWallClockCalendar(year, month, day, window.startMinuteOfDay, timeZone)
        val endCal = buildWallClockCalendar(year, month, day, window.endMinuteOfDay, timeZone)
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
     * Resolves a wall-clock [minuteOfDay] (0..1440+) on `(year, month, day)` in [timeZone]
     * without adding elapsed minutes from midnight — avoiding 1-hour shifts on DST fall-back
     * and spring-forward days.
     */
    private fun buildWallClockCalendar(
        year: Int,
        month: Int,
        day: Int,
        minuteOfDay: Int,
        timeZone: TimeZone,
    ): Calendar = Calendar.getInstance(timeZone).apply {
        set(Calendar.MILLISECOND, 0)
        if (minuteOfDay >= 1440) {
            val extraDays = minuteOfDay / 1440
            val remMinutes = minuteOfDay % 1440
            set(year, month, day, 0, 0, 0)
            add(Calendar.DAY_OF_MONTH, extraDays)
            set(Calendar.HOUR_OF_DAY, remMinutes / 60)
            set(Calendar.MINUTE, remMinutes % 60)
            set(Calendar.SECOND, 0)
        } else {
            val safeMin = minuteOfDay.coerceAtLeast(0)
            set(year, month, day, safeMin / 60, safeMin % 60, 0)
        }
    }

    /**
     * Finds the earliest upcoming uncompleted window start across all enabled [rules]
     * within the next 8 days (including one-shot epoch windows).
     */
    fun findNextWindowStart(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
        completedWindowKeys: Set<String> = emptySet(),
        timeZone: TimeZone = TurinTimeZone,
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

                val startCal = buildWallClockCalendar(year, month, day, window.startMinuteOfDay, timeZone)
                val endCal = buildWallClockCalendar(year, month, day, window.endMinuteOfDay, timeZone)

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

    /** Days from today (0..7) that fall on [isoDays], in the calendar of Turin. */
    fun nextDayOffsets(isoDays: Set<Int>, nowMillis: Long): List<Int> {
        val today = Calendar.getInstance(TurinTimeZone).apply { timeInMillis = nowMillis }.get(Calendar.DAY_OF_WEEK)
        val isoToday = if (today == Calendar.SUNDAY) 7 else today - 1
        return (0..7).filter { (isoToday - 1 + it) % 7 + 1 in isoDays }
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
                averageStopGapMeters = approach.averageStopGapMeters,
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
                averageStopGapMeters = approach.averageStopGapMeters,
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
        val busProj = RoutePassMatcher.projectVehicle(lockedBus, poly) ?: return null
        val stopProj = RoutePassMatcher.projectStop(stop, matchingPattern, poly, busProj.alongMeters) ?: return null
        if (busProj.perpMeters > 280.0 || stopProj.perpMeters > 200.0) return null
        if (busProj.alongMeters <= 220.0) return null

        val explicitOppDir = lockedBus.directionId != null && lockedBus.directionId != stop.directionId
        val resolvedDir = GttFleetAnalyzer.resolveDirectionId(
            bus = lockedBus,
            routePatterns = routePatterns,
            previousDirectionId = null,
        )
        val tangentDiff = lockedBus.bearing?.let {
            GttFleetGeometry.angleDiffDeg(it.toDouble(), busProj.tangentBearingDeg)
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

    fun estimateOriginToStopMetrics(
        stop: TransitStop,
        routePatterns: List<RoutePattern>,
    ): OriginStopMetrics? =
        ArrivalPreDepartureEvaluator.estimateOriginToStopMetrics(stop, routePatterns)

    fun hasBusAtOriginTerminus(
        lineCode: String,
        originPoint: GeoPoint?,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        targetDirectionId: Int? = null,
    ): Boolean = ArrivalPreDepartureEvaluator.hasBusAtOriginTerminus(
        lineCode = lineCode,
        originPoint = originPoint,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        targetDirectionId = targetDirectionId,
    )

    fun isPreDepartureLinkedVehicleValid(
        bus: BusVehicle,
        rule: StopArrivalAlertRule,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        originMetrics: OriginStopMetrics? = estimateOriginToStopMetrics(rule.toTransitStop(), routePatterns),
    ): Boolean = ArrivalPreDepartureEvaluator.isPreDepartureLinkedVehicleValid(
        bus = bus,
        rule = rule,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        originMetrics = originMetrics,
    )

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
    ): StopArrival? = ArrivalPreDepartureEvaluator.selectPreDepartureCapolineaArrival(
        rule = rule,
        arrivals = arrivals,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        maxLeadSecondsOverride = maxLeadSecondsOverride,
        anchorEpochSeconds = anchorEpochSeconds,
        anchorVehicleId = anchorVehicleId,
        excludedVehicleIds = excludedVehicleIds,
        excludedScheduledEpochs = excludedScheduledEpochs,
        minInitialEtaSeconds = minInitialEtaSeconds,
    )

    fun computePreDepartureProgressPermille(
        previousMaxPermille: Int,
        etaSeconds: Long,
        leadMinutes: Int,
    ): Int = ArrivalPreDepartureEvaluator.computePreDepartureProgressPermille(
        previousMaxPermille = previousMaxPermille,
        etaSeconds = etaSeconds,
        leadMinutes = leadMinutes,
    )

    fun formatNextTriggerLabel(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
        completedWindowKeys: Set<String> = emptySet(),
        timeZone: TimeZone = TurinTimeZone,
    ): String? = ArrivalPreDepartureEvaluator.formatNextTriggerLabel(
        rules = rules,
        nowMillis = nowMillis,
        completedWindowKeys = completedWindowKeys,
        timeZone = timeZone,
    )
}
