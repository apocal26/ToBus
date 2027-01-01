package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.core.haversineMeters
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.model.transit.BusVehicle

internal object GttVehicleMergeKinematics {

    private const val KINEMATIC_MAX_URBAN_SPEED_KMH = 135.0
    private const val KINEMATIC_POSE_TTL_MS = 20 * 60_000L
    private const val KINEMATIC_FALLBACK_MAX_LAG_SECONDS = 25L
    internal const val BUSONE_WRONG_METERS = 300.0
    private const val BUSONE_DISTRUST_MS = 60 * 60_000L

    internal fun effectiveKinematicDtSeconds(
        prev: GttVehicleMergeEngine.VehicleKinematicPose,
        next: BusVehicle,
        nowMillis: Long,
    ): Long {
        val wallDtSec = ((nowMillis - prev.observedAtMillis) / 1000L).coerceAtLeast(1L)
        val hasBothTs = prev.timestampSeconds > 0L && next.timestampSeconds > 0L
        // When falling back to a lagged source (e.g. live GTT/MaTO dropped for 1 poll -> 2m-older BusOne),
        // next.timestampSeconds < prev.timestampSeconds. Use the true absolute GPS time separation so an
        // older-source snapshot 500m behind is evaluated at realistic urban speed, never as a 2000 km/h warp!
        if (hasBothTs && next.timestampSeconds < prev.timestampSeconds) {
            val lagSec = prev.timestampSeconds - next.timestampSeconds
            return maxOf(lagSec, wallDtSec)
        }
        val tsDtSec = if (hasBothTs && next.timestampSeconds > prev.timestampSeconds) {
            next.timestampSeconds - prev.timestampSeconds
        } else {
            0L
        }
        val sourceChanged = prev.sourceName.isNotEmpty() &&
            !prev.sourceName.equals(next.sourceName, ignoreCase = true)
        return when {
            tsDtSec <= 0L -> wallDtSec
            // Cross-source handoffs (e.g. lagged GTT -> live MaTO) or synthesized timestamps must
            // NEVER shrink dtSec below real monotonic wall-clock observation elapsed time!
            sourceChanged || !next.hasExplicitTimestamp -> maxOf(tsDtSec, wallDtSec)
            // Also protect tunnel/GPS-shadow catch-ups where feed timestamp barely advanced over a long wall gap
            wallDtSec > tsDtSec * 2L -> wallDtSec
            else -> tsDtSec
        }
    }

    fun isKinematicJumpImpossible(
        prev: GttVehicleMergeEngine.VehicleKinematicPose,
        next: BusVehicle,
        nowMillis: Long,
    ): Boolean {
        if (!prev.lineCode.equals(next.lineCode, ignoreCase = true)) return false
        val distM = haversineMeters(prev.lat, prev.lon, next.latitude, next.longitude)
        val dtSec = effectiveKinematicDtSeconds(prev, next, nowMillis)
        if (dtSec !in 1L..120L) return false
        val sourceChanged = prev.sourceName.isNotEmpty() &&
            !prev.sourceName.equals(next.sourceName, ignoreCase = true)
        val minJumpDistMeters = if (sourceChanged) {
            380.0
        } else {
            (85.0 + dtSec * 15.0).coerceAtMost(380.0)
        }
        if (distM <= minJumpDistMeters) return false
        val impliedKmh = (distM / dtSec.toDouble()) * 3.6
        return impliedKmh > KINEMATIC_MAX_URBAN_SPEED_KMH
    }

    /**
     * Returns true when [older] lags behind [newer] by more than [KINEMATIC_FALLBACK_MAX_LAG_SECONDS]
     * AND the spatial separation [distMeters] is consistent with plausible urban transit travel over
     * that time gap (~72 km/h + 150m GPS margin). Prevents a 50–80s stale feed from yanking a fast
     * moving tram backwards via `kinematic_plausibility`, while still allowing an older feed to block
     * genuine multi-kilometer teleports.
     */
    fun isOlderConsistentFallback(
        older: BusVehicle,
        newer: BusVehicle,
        distMeters: Double,
    ): Boolean {
        if (older.timestampSeconds <= 0L || newer.timestampSeconds <= 0L) return false
        val lagSec = newer.timestampSeconds - older.timestampSeconds
        if (lagSec <= KINEMATIC_FALLBACK_MAX_LAG_SECONDS) return false
        val maxConsistentTravelMeters = 150.0 + lagSec * 20.0
        return distMeters <= maxConsistentTravelMeters
    }

    /**
     * A GPS gap filled by BusOne ends when a real fix comes back. If it is far from where BusOne had put the vehicle, and
     * nearer to the last fix before the gap, BusOne only invented the motion and does not fill the next gaps of that vehicle:
     * tram 6035 (30/12/2026) went silent nine times in an hour, and seven times BusOne sent it 400-800 m too far ahead.
     */
    private fun busOneGapAfter(
        prev: GttVehicleMergeEngine.VehicleKinematicPose?,
        bus: BusVehicle,
        nowMillis: Long,
    ): GttVehicleMergeEngine.BusOneGap {
        val gap = prev?.busOneGap ?: return GttVehicleMergeEngine.BusOneGap()
        val wasBusOne = prev.sourceName == "BusOne Proxy"
        val isBusOne = bus.sourceName == "BusOne Proxy"
        if (isBusOne) {
            return if (wasBusOne) {
                gap
            } else {
                gap.copy(
                    lastRealLat = prev.lat,
                    lastRealLon = prev.lon,
                    lastRealTimestampSeconds = prev.timestampSeconds,
                )
            }
        }
        if (!wasBusOne || gap.lastRealLat == null || gap.lastRealLon == null) return gap
        val isFreshFix = bus.timestampSeconds > 0L &&
            nowMillis / 1000L - bus.timestampSeconds <= GttVehicleMergeEngine.REAL_GPS_SILENT_AFTER_SECONDS
        if (!isFreshFix) return gap
        val fromBusOne = haversineMeters(prev.lat, prev.lon, bus.latitude, bus.longitude)
        val fromLastFix = haversineMeters(gap.lastRealLat, gap.lastRealLon, bus.latitude, bus.longitude)
        val busOneMovedFromLastFix = haversineMeters(gap.lastRealLat, gap.lastRealLon, prev.lat, prev.lon)
        // Only distrust BusOne for an hour when it actually extrapolated >300 m away and got it wrong
        // (tram 6035: 754 m); a momentarily stuck BusOne 62 m from the last fix (tram 8018, 30/12/2026)
        // did not invent motion and should not stay blocked on later gaps.
        val wasInvented = busOneMovedFromLastFix > BUSONE_WRONG_METERS &&
            fromBusOne > BUSONE_WRONG_METERS &&
            fromLastFix < fromBusOne
        return GttVehicleMergeEngine.BusOneGap(distrustedUntilMillis = if (wasInvented) nowMillis + BUSONE_DISTRUST_MS else gap.distrustedUntilMillis)
    }

    /**
     * Evaluates merged vehicles against recent kinematic history [kinematicPoses] to detect
     * physically impossible jumps or rapid ping-pong glitches.
     *
     * Rules (designed for 100% certainty before hiding any bus):
     * - Independent multi-source corroboration (e.g., MaTO Live + GTT/BusOne agreeing) resets erratic strikes.
     * - First moderate uncorroborated jump is held cautiously at the previous valid coordinates for 1 tick
     *   in case the bus just caught up from a temporary GPS shadow.
     * - If a vehicle commits >= 2 impossible jumps within 90s (rapid flip-flop / erratic bounce) OR an
     *   extreme solo-feed warp (> 220 km/h over > 650m in <= 25s), it is quarantined for 120s and hidden
     *   until multi-source corroboration or consecutive coherent poses confirm stability.
     */
    fun evaluateKinematicAnomalies(
        vehicles: List<BusVehicle>,
        kinematicPoses: MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose>,
        nowMillis: Long,
        stuckBusOneIds: Set<String> = emptySet(),
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
        onQuarantine: ((BusVehicle, String) -> Unit)? = null,
    ): List<BusVehicle> {
        if (vehicles.isEmpty()) return emptyList()
        val surviving = ArrayList<BusVehicle>(vehicles.size)
        val busOneGaps = HashMap<String, GttVehicleMergeEngine.BusOneGap>(vehicles.size)

        for (bus in vehicles) {
            val vid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            if (vid.isEmpty()) continue
            val prev = kinematicPoses[vid]
            busOneGaps[vid] = busOneGapAfter(prev, bus, nowMillis)

            val hasIndependentCorroboration = hasIndependentGpsCorroboration(bus)
            if (prev == null || !prev.lineCode.equals(bus.lineCode, ignoreCase = true)) {
                acceptFirstSightingOrLineChange(vid, bus, nowMillis, kinematicPoses, surviving)
                continue
            }

            evaluateVehicleKinematicRules(
                KinematicVehicleEval(
                    vid = vid,
                    bus = bus,
                    prev = prev,
                    nowMillis = nowMillis,
                    hasIndependentCorroboration = hasIndependentCorroboration,
                    stuckBusOneIds = stuckBusOneIds,
                    kinematicPoses = kinematicPoses,
                    busOneGaps = busOneGaps,
                    surviving = surviving,
                    onDecision = onDecision,
                    onQuarantine = onQuarantine,
                ),
            )
        }

        // Every branch above may rebuild the pose: what is known about BusOne outlives them all
        applyBusOneGaps(kinematicPoses, busOneGaps)
        pruneExpiredPoses(kinematicPoses, nowMillis)
        return surviving
    }

    private fun applyBusOneGaps(
        kinematicPoses: MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose>,
        busOneGaps: Map<String, GttVehicleMergeEngine.BusOneGap>,
    ) {
        for ((vid, gap) in busOneGaps) {
            val pose = kinematicPoses[vid] ?: continue
            if (pose.busOneGap != gap) kinematicPoses[vid] = pose.copy(busOneGap = gap)
        }
    }

    private fun pruneExpiredPoses(
        kinematicPoses: MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose>,
        nowMillis: Long,
    ) {
        if (kinematicPoses.size > 900) {
            val cutoff = nowMillis - KINEMATIC_POSE_TTL_MS
            kinematicPoses.entries.removeIf { it.value.observedAtMillis < cutoff }
        }
    }
}
