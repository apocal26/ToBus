package com.tobus.data.model.arrivalalerts

import com.tobus.core.haversineMeters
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
import java.util.TimeZone
import kotlin.math.roundToInt

internal object ArrivalPreDepartureEvaluator {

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
        val stopProj = RoutePassMatcher.projectStop(stop, matchingPattern, poly) ?: return null
        if (stopProj.perpMeters > 200.0) return null

        var intermediateStops = 0
        if (stopProj.alongMeters > 100.0 && matchingPattern.stops.isNotEmpty()) {
            val stopPositions = RoutePassMatcher.projectStopsInOrder(matchingPattern, poly)
            for ((index, st) in matchingPattern.stops.withIndex()) {
                if (st.stopId.equals(stop.stopId, ignoreCase = true) ||
                    st.stopCode.equals(stop.stopCode, ignoreCase = true)
                ) {
                    continue
                }
                val p = stopPositions[index] ?: continue
                if (p.perpMeters <= 120.0 && p.alongMeters > 45.0 && p.alongMeters < stopProj.alongMeters - 50.0) {
                    intermediateStops++
                }
            }
        }

        val distance = stopProj.alongMeters.coerceAtLeast(0.0)
        val travelSec = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(
            remainingMeters = distance,
            intermediateStops = intermediateStops,
            speedKmh = null,
            averageStopGapMeters = (distance / (intermediateStops + 1)).takeIf { matchingPattern.stops.isNotEmpty() },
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
            val distToOrigin = haversineMeters(
                v.latitude,
                v.longitude,
                originPoint.lat,
                originPoint.lon,
            )
            if (distToOrigin > ArrivalScheduleCalculator.ORIGIN_TERMINUS_PROXIMITY_METERS) return@any false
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
            haversineMeters(
                bus.latitude,
                bus.longitude,
                originPoint.lat,
                originPoint.lon,
            ) <= ArrivalScheduleCalculator.ORIGIN_TERMINUS_PROXIMITY_METERS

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
            ?: (rule.leadMinutes.coerceIn(1, 45) * 60L + ArrivalScheduleCalculator.LEAD_TIME_GRACE_SECONDS)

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
            originMetrics.distanceMeters <= ArrivalScheduleCalculator.NEAR_CAPOLINEA_DISTANCE_METERS &&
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
        val excludedUpper = if (excludedVehicleIds.isEmpty()) {
            emptySet()
        } else {
            excludedVehicleIds.mapTo(HashSet()) { it.trim().uppercase() }
        }
        val normalizedAnchorVid = anchorVehicleId?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL, ignoreCase = true) }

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
                if (kotlin.math.abs(arr.arrivalEpochSeconds - anchorEpochSeconds) > ArrivalScheduleCalculator.PRE_DEPARTURE_ANCHOR_MAX_DRIFT_SECONDS) {
                    return@filter false
                }
            }

            // Anti-ghost check:
            // - GTT Palina (`isRealtime = true` or official Palina AVM slot) is authoritative.
            // - Other scheduled slots (`Orario GTT` / `Orario MATO` / `Orario`) require a vehicle of the line on
            //   GPS, so suppressed trips cannot fire. Also when no vehicle of the city is visible: until 1.1.0 the
            //   timetable alone was enough then, but arrival alerts are live only (the user's choice, 26/12/2026).
            //   An alert already running keeps its last time if the positions stop.
            val trustedSource = arr.isRealtime ||
                arr.sourceLabel.equals("GTT Palina", ignoreCase = true) ||
                lineActiveInService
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
     * Progress (`35..ArrivalScheduleCalculator.PRE_DEPARTURE_MAX_PROGRESS_PERMILLE`) while waiting at capolinea before departure,
     * keeping ~88% of the progress bar available for the real street ride once the bus departs.
     */
    fun computePreDepartureProgressPermille(
        previousMaxPermille: Int,
        etaSeconds: Long,
        leadMinutes: Int,
    ): Int {
        val totalSec = (leadMinutes.coerceIn(1, 45) * 60L).toDouble().coerceAtLeast(60.0)
        val fraction = ((totalSec - etaSeconds.coerceAtLeast(0L).toDouble()) / totalSec).coerceIn(0.0, 1.0)
        val scaled = (35 + (fraction * (ArrivalScheduleCalculator.PRE_DEPARTURE_MAX_PROGRESS_PERMILLE - 35)).roundToInt())
            .coerceIn(35, ArrivalScheduleCalculator.PRE_DEPARTURE_MAX_PROGRESS_PERMILLE)
        return maxOf(previousMaxPermille.coerceIn(35, ArrivalScheduleCalculator.PROGRESS_MAX), scaled)
    }

    fun formatNextTriggerLabel(
        rules: List<StopArrivalAlertRule>,
        nowMillis: Long,
        completedWindowKeys: Set<String> = emptySet(),
        timeZone: TimeZone = TurinTimeZone,
    ): String? {
        val next = ArrivalScheduleCalculator.findNextWindowStart(rules, nowMillis, completedWindowKeys, timeZone) ?: return null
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
