// Named rules of GttVehicleMergeKinematics.evaluateKinematicAnomalies: first sighting / line
// change, quarantine lifecycle, BusOne stuck/snapback holds, unchanged-packet fast path, plausible
// motion, cached-outlier dedup, corroborated jump, coherent catch-up, new quarantine, and 1-tick hold.
package com.tobus.data.realtime.merge

import com.tobus.core.haversineMeters
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.transit.BusVehicle

private const val KINEMATIC_EXTREME_WARP_KMH = 350.0
private const val KINEMATIC_QUARANTINE_MS = 75_000L
private const val BUSONE_SNAPBACK_MAX_DIST_TO_LAST_REAL_METERS = 150.0
private const val BUSONE_REGRESSIVE_TS_DROP_SECONDS = 60L

internal class KinematicVehicleEval(
    val vid: String,
    val bus: BusVehicle,
    val prev: GttVehicleMergeEngine.VehicleKinematicPose,
    val nowMillis: Long,
    val hasIndependentCorroboration: Boolean,
    val stuckBusOneIds: Set<String>,
    val kinematicPoses: MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose>,
    val busOneGaps: MutableMap<String, GttVehicleMergeEngine.BusOneGap>,
    val surviving: MutableList<BusVehicle>,
    val onDecision: ((PipelineBusDecision) -> Unit)?,
    val onQuarantine: ((BusVehicle, String) -> Unit)?,
)

internal data class KinematicJumpMetrics(
    val distM: Double,
    val dtSec: Long,
    val impliedKmh: Double,
    val nearPrevOutlier: Boolean,
    val nextStrikes: Int,
    val isExtremeSoloWarp: Boolean,
)

internal fun hasIndependentGpsCorroboration(bus: BusVehicle): Boolean {
    val gpsSources = bus.gpsSourceNames()
    val gpsFeedCount = gpsSources.size.coerceAtLeast(1)
    return gpsFeedCount >= 2 && (
        gpsSources.any { it.equals("MaTO Live", ignoreCase = true) } ||
            (gpsSources.any { it.equals("GTT Ufficiale", ignoreCase = true) } &&
                gpsSources.any { it.equals("BusOne Proxy", ignoreCase = true) })
        )
}

internal fun acceptFirstSightingOrLineChange(
    vid: String,
    bus: BusVehicle,
    nowMillis: Long,
    kinematicPoses: MutableMap<String, GttVehicleMergeEngine.VehicleKinematicPose>,
    surviving: MutableList<BusVehicle>,
) {
    kinematicPoses[vid] = GttVehicleMergeEngine.VehicleKinematicPose(
        lineCode = bus.lineCode,
        lat = bus.latitude,
        lon = bus.longitude,
        timestampSeconds = bus.timestampSeconds,
        observedAtMillis = nowMillis,
        sourceName = bus.sourceName,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
    )
    surviving.add(bus)
}

// If previously quarantined (or awaiting calm recovery after quarantine expiry), evaluate continuous
// step speed against the latest quarantined observation so a runaway looping vehicle (e.g. #9715 L.2)
// never returns to the map while it is still sprinting or via an unchanged cached packet!
internal fun tryEvaluateQuarantinedPose(eval: KinematicVehicleEval): Boolean {
    val prev = eval.prev
    if (prev.quarantinedUntilMillis <= 0L) return false

    val vid = eval.vid
    val bus = eval.bus
    val nowMillis = eval.nowMillis

    if (eval.hasIndependentCorroboration) {
        eval.onDecision?.invoke(
            PipelineBusDecision(
                vehicleId = vid,
                lineCode = bus.lineCode,
                stage = "KINEMATIC",
                action = "QUARANTINE_LIFT",
                reason = "multi_source_corroborated",
                detail = "src=${compactSourceTag(bus.sourceName)}",
            ),
        )
        eval.kinematicPoses[vid] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = bus.lineCode,
            lat = bus.latitude,
            lon = bus.longitude,
            timestampSeconds = bus.timestampSeconds,
            observedAtMillis = nowMillis,
            sourceName = bus.sourceName,
            lastPacketFetchedAtMillis = bus.fetchedAtMillis,
        )
        eval.surviving.add(bus)
        return true
    }

    val lastRefLat = prev.lastOutlierLat ?: prev.lat
    val lastRefLon = prev.lastOutlierLon ?: prev.lon
    val lastRefMillis = prev.lastOutlierAtMillis.takeIf { it > 0L } ?: prev.observedAtMillis
    val lastRefTs = if (prev.lastOutlierAtMillis > 0L) prev.lastOutlierTimestampSeconds else prev.timestampSeconds
    val stepDistM = haversineMeters(lastRefLat, lastRefLon, bus.latitude, bus.longitude)
    val isUnchangedCachedPacket = stepDistM < 1.5 &&
        (
            (prev.lastPacketFetchedAtMillis > 0L && bus.fetchedAtMillis == prev.lastPacketFetchedAtMillis) ||
                (bus.timestampSeconds > 0L && bus.timestampSeconds == lastRefTs && (nowMillis - lastRefMillis) < 25_000L)
        )
    if (isUnchangedCachedPacket) {
        val remSec = ((prev.quarantinedUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
        eval.onDecision?.invoke(
            PipelineBusDecision(
                vehicleId = vid,
                lineCode = bus.lineCode,
                stage = "KINEMATIC",
                action = "QUARANTINE",
                reason = "quarantine_active(${remSec}s_left)",
                detail = "src=${compactSourceTag(bus.sourceName)} strikes=${prev.strikeCount}",
            ),
        )
        return true
    }

    val wallStepSec = ((nowMillis - lastRefMillis) / 1000L).coerceAtLeast(1L)
    val tsStepSec = if (lastRefTs > 0L && bus.timestampSeconds > lastRefTs) {
        bus.timestampSeconds - lastRefTs
    } else {
        wallStepSec
    }
    val stepDtSec = maxOf(wallStepSec, tsStepSec).coerceAtLeast(1L)
    val stepKmh = (stepDistM / stepDtSec.toDouble()) * 3.6
    val minRunawayDistM = (85.0 + stepDtSec * 15.0).coerceAtMost(350.0)
    val isStepRunaway = stepDistM > minRunawayDistM && stepKmh > 110.0

    if (isStepRunaway) {
        val nextStrikes = (prev.strikeCount + 1).coerceAtMost(20)
        val backoffFactor = (nextStrikes - 1).coerceIn(1, 4)
        val newQuarantineUntil = maxOf(
            prev.quarantinedUntilMillis,
            nowMillis + KINEMATIC_QUARANTINE_MS * backoffFactor,
        )
        val remSec = ((newQuarantineUntil - nowMillis) / 1000L).coerceAtLeast(0L)
        eval.onDecision?.invoke(
            PipelineBusDecision(
                vehicleId = vid,
                lineCode = bus.lineCode,
                stage = "KINEMATIC",
                action = "QUARANTINE",
                reason = "quarantine_active(${remSec}s_left)",
                detail = "src=${compactSourceTag(bus.sourceName)} strikes=$nextStrikes step=${stepDistM.toInt()}m/${stepDtSec}s(${stepKmh.toInt()}kmh)",
            ),
        )
        eval.kinematicPoses[vid] = prev.copy(
            strikeCount = nextStrikes,
            lastOutlierAtMillis = nowMillis,
            lastOutlierLat = bus.latitude,
            lastOutlierLon = bus.longitude,
            lastOutlierTimestampSeconds = bus.timestampSeconds,
            lastOutlierSourceName = bus.sourceName,
            quarantinedUntilMillis = newQuarantineUntil,
            lastPacketFetchedAtMillis = bus.fetchedAtMillis,
            calmConfirmCount = 0,
        )
        return true
    }

    val isCalmStep = (nowMillis - lastRefMillis) >= 2_500L && stepKmh <= 95.0
    val nextCalmCount = if (isCalmStep) prev.calmConfirmCount + 1 else prev.calmConfirmCount
    val timerExpired = nowMillis >= prev.quarantinedUntilMillis
    val canLiftNow = when {
        prev.strikeCount >= 3 -> timerExpired && nextCalmCount >= 2
        else -> (timerExpired && nextCalmCount >= 1) || (nextCalmCount >= 2 && stepDistM <= 90.0)
    }

    if (canLiftNow) {
        val liftWhy = if (timerExpired) "quarantine_expired_calm" else "coherent_with_outlier"
        eval.onDecision?.invoke(
            PipelineBusDecision(
                vehicleId = vid,
                lineCode = bus.lineCode,
                stage = "KINEMATIC",
                action = "QUARANTINE_LIFT",
                reason = liftWhy,
                detail = "src=${compactSourceTag(bus.sourceName)} calm=$nextCalmCount",
            ),
        )
        // Keep 1 probation strike for 90s so any resume of runaway sprinting re-quarantines on frame 1!
        eval.kinematicPoses[vid] = GttVehicleMergeEngine.VehicleKinematicPose(
            lineCode = bus.lineCode,
            lat = bus.latitude,
            lon = bus.longitude,
            timestampSeconds = bus.timestampSeconds,
            observedAtMillis = nowMillis,
            sourceName = bus.sourceName,
            strikeCount = 1,
            lastOutlierAtMillis = nowMillis,
            lastPacketFetchedAtMillis = bus.fetchedAtMillis,
            calmConfirmCount = 0,
        )
        eval.surviving.add(bus)
    } else {
        val remSec = ((prev.quarantinedUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
        eval.onDecision?.invoke(
            PipelineBusDecision(
                vehicleId = vid,
                lineCode = bus.lineCode,
                stage = "KINEMATIC",
                action = "QUARANTINE",
                reason = "quarantine_active(${remSec}s_left)",
                detail = "src=${compactSourceTag(bus.sourceName)} strikes=${prev.strikeCount} calm=$nextCalmCount",
            ),
        )
        eval.kinematicPoses[vid] = prev.copy(
            lastOutlierAtMillis = nowMillis,
            lastOutlierLat = bus.latitude,
            lastOutlierLon = bus.longitude,
            lastOutlierTimestampSeconds = bus.timestampSeconds,
            lastOutlierSourceName = bus.sourceName,
            lastPacketFetchedAtMillis = bus.fetchedAtMillis,
            calmConfirmCount = nextCalmCount,
        )
    }
    return true
}

// A stuck BusOne sitting motionless >300 m behind the last real GPS fix must not yank
// the vehicle backwards once MaTO's 120 s MQTT cache expires while GTT is absent
// (line 4 #8020, 31/12/2026: BusOne frozen at Autostrade Nord 805 m behind Stazione Stura).
internal fun tryHoldStuckBusOne(
    eval: KinematicVehicleEval,
    distM: Double,
    nowSec: Long,
): Boolean {
    val prev = eval.prev
    val bus = eval.bus
    val prevIsRealGps = prev.sourceName == "MaTO Live" || prev.sourceName == "GTT Ufficiale"
    if (bus.sourceName == "BusOne Proxy" &&
        !eval.hasIndependentCorroboration &&
        prevIsRealGps &&
        eval.vid in eval.stuckBusOneIds &&
        prev.timestampSeconds > 0L &&
        (nowSec - prev.timestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS &&
        distM > GttVehicleMergeKinematics.BUSONE_WRONG_METERS
    ) {
        eval.busOneGaps[eval.vid] = prev.busOneGap
        eval.surviving.add(
            bus.copy(
                latitude = prev.lat,
                longitude = prev.lon,
                timestampSeconds = prev.timestampSeconds,
            ),
        )
        return true
    }
    return false
}

// After 2-5 min of GPS silence BusOne's extrapolation expires and snaps back 800-2400 m to the
// pre-gap real fix — either with the ancient pre-gap timestamp (#8051: -261 s, -1606 m) or with
// a fresh synthetic timestamp (#8033: -1275 m; #9472: -874 m, even when a stale >75 s GTT fix
// is merged into contributingSources). Hold the extrapolated pose until real GPS returns (a fresh
// real GPS fix wins as MaTO Live or GTT Ufficiale, never BusOne Proxy), bounded by 6 minutes.
internal fun tryHoldBusOneSnapback(
    eval: KinematicVehicleEval,
    distM: Double,
    nowSec: Long,
): Boolean {
    val prev = eval.prev
    val bus = eval.bus
    if (bus.sourceName == "BusOne Proxy" &&
        prev.sourceName == "BusOne Proxy" &&
        distM > GttVehicleMergeKinematics.BUSONE_WRONG_METERS
    ) {
        val gap = prev.busOneGap
        val gapWithinZombieWindow = gap.lastRealTimestampSeconds > 0L &&
            (nowSec - gap.lastRealTimestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
        val snappedBackToLastReal = gapWithinZombieWindow &&
            gap.lastRealLat != null && gap.lastRealLon != null &&
            haversineMeters(prev.lat, prev.lon, gap.lastRealLat, gap.lastRealLon) > GttVehicleMergeKinematics.BUSONE_WRONG_METERS &&
            haversineMeters(bus.latitude, bus.longitude, gap.lastRealLat, gap.lastRealLon) <= BUSONE_SNAPBACK_MAX_DIST_TO_LAST_REAL_METERS
        val staleTimestampRegression = bus.timestampSeconds > 0L &&
            prev.timestampSeconds > 0L &&
            bus.timestampSeconds < prev.timestampSeconds - BUSONE_REGRESSIVE_TS_DROP_SECONDS &&
            (nowSec - bus.timestampSeconds) > GttVehicleMergeEngine.REAL_GPS_SILENT_AFTER_SECONDS &&
            (nowSec - bus.timestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
        if (snappedBackToLastReal || staleTimestampRegression) {
            eval.busOneGaps[eval.vid] = gap
            eval.surviving.add(
                bus.copy(
                    latitude = prev.lat,
                    longitude = prev.lon,
                    timestampSeconds = minOf(prev.timestampSeconds, bus.timestampSeconds).takeIf { it > 0L } ?: prev.timestampSeconds,
                ),
            )
            return true
        }
    }
    return false
}

internal fun tryPassUnchangedNormalPacket(
    eval: KinematicVehicleEval,
    distM: Double,
): Boolean {
    val prev = eval.prev
    val bus = eval.bus
    val isUnchangedNormalPacket = distM < 1.5 &&
        prev.strikeCount == 0 &&
        prev.sourceName.equals(bus.sourceName, ignoreCase = true) &&
        prev.lastPacketFetchedAtMillis > 0L &&
        bus.fetchedAtMillis == prev.lastPacketFetchedAtMillis
    if (isUnchangedNormalPacket) {
        eval.surviving.add(bus)
        return true
    }
    return false
}

internal fun tryAcceptPlausibleMovement(
    eval: KinematicVehicleEval,
    isJumpImpossible: Boolean,
): Boolean {
    if (isJumpImpossible) return false
    val prev = eval.prev
    val bus = eval.bus
    val decayedStrikes = if (eval.nowMillis - prev.lastOutlierAtMillis > 90_000L) 0 else prev.strikeCount
    eval.kinematicPoses[eval.vid] = GttVehicleMergeEngine.VehicleKinematicPose(
        lineCode = bus.lineCode,
        lat = bus.latitude,
        lon = bus.longitude,
        timestampSeconds = bus.timestampSeconds,
        observedAtMillis = eval.nowMillis,
        sourceName = bus.sourceName,
        strikeCount = decayedStrikes,
        lastOutlierAtMillis = prev.lastOutlierAtMillis,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
    )
    eval.surviving.add(bus)
    return true
}

// Never double-strike the exact same unchanged cached packet (e.g. an MQTT overlay tick 1s later
// re-evaluating the identical HTTP BusOne/GTT record that was just held on strike 1).
internal fun tryHoldDuplicateCachedOutlier(eval: KinematicVehicleEval): Boolean {
    val prev = eval.prev
    val bus = eval.bus
    val isDuplicateCachedOutlier = prev.strikeCount >= 1 &&
        prev.lastOutlierLat != null && prev.lastOutlierLon != null &&
        haversineMeters(prev.lastOutlierLat, prev.lastOutlierLon, bus.latitude, bus.longitude) < 5.0 &&
        prev.lastOutlierSourceName.equals(bus.sourceName, ignoreCase = true) &&
        (
            (prev.lastPacketFetchedAtMillis > 0L && bus.fetchedAtMillis == prev.lastPacketFetchedAtMillis) ||
                (bus.timestampSeconds > 0L && bus.timestampSeconds == prev.lastOutlierTimestampSeconds) ||
                (eval.nowMillis - prev.lastOutlierAtMillis) < 4_000L
        )
    if (isDuplicateCachedOutlier) {
        eval.surviving.add(
            bus.copy(
                latitude = prev.lat,
                longitude = prev.lon,
                timestampSeconds = maxOf(prev.timestampSeconds, bus.timestampSeconds),
            ),
        )
        return true
    }
    return false
}

internal fun computeImpossibleJumpMetrics(
    eval: KinematicVehicleEval,
    distM: Double,
    dtSec: Long,
    impliedKmh: Double,
): KinematicJumpMetrics {
    val prev = eval.prev
    val bus = eval.bus
    val nowMillis = eval.nowMillis

    // Check if a held 1-tick jump is actually corroborated by a second coherent frame near that new position
    val outlierStepDistM = if (prev.lastOutlierLat != null && prev.lastOutlierLon != null) {
        haversineMeters(prev.lastOutlierLat, prev.lastOutlierLon, bus.latitude, bus.longitude)
    } else {
        Double.MAX_VALUE
    }
    val outlierElapsedMs = (nowMillis - prev.lastOutlierAtMillis).coerceAtLeast(1L)
    val outlierStepKmh = (outlierStepDistM / (outlierElapsedMs / 1000.0).coerceAtLeast(1.0)) * 3.6
    val nearPrevOutlier = outlierStepDistM <= 120.0 &&
        outlierElapsedMs in 4_000L..65_000L &&
        outlierStepKmh <= 95.0

    val sourceChanged = prev.sourceName.isNotEmpty() &&
        !prev.sourceName.equals(bus.sourceName, ignoreCase = true)
    val recentWindow = (nowMillis - prev.lastOutlierAtMillis) <= 90_000L
    val nextStrikes = if (recentWindow) prev.strikeCount + 1 else 1
    // Only instant-quarantine on a truly extreme single-source multi-km teleport (never on a
    // cross-source handoff or tunnel catch-up!)
    val isExtremeSoloWarp = !eval.hasIndependentCorroboration &&
        !sourceChanged &&
        distM > 1_800.0 &&
        dtSec in 1L..15L &&
        impliedKmh > KINEMATIC_EXTREME_WARP_KMH

    return KinematicJumpMetrics(
        distM = distM,
        dtSec = dtSec,
        impliedKmh = impliedKmh,
        nearPrevOutlier = nearPrevOutlier,
        nextStrikes = nextStrikes,
        isExtremeSoloWarp = isExtremeSoloWarp,
    )
}

internal fun tryAcceptCorroboratedJump(
    eval: KinematicVehicleEval,
    jump: KinematicJumpMetrics,
): Boolean {
    if (!eval.hasIndependentCorroboration || jump.impliedKmh > KINEMATIC_EXTREME_WARP_KMH) return false
    val bus = eval.bus
    eval.kinematicPoses[eval.vid] = GttVehicleMergeEngine.VehicleKinematicPose(
        lineCode = bus.lineCode,
        lat = bus.latitude,
        lon = bus.longitude,
        timestampSeconds = bus.timestampSeconds,
        observedAtMillis = eval.nowMillis,
        sourceName = bus.sourceName,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
    )
    eval.surviving.add(bus)
    return true
}

internal fun tryAcceptCoherentCatchUp(
    eval: KinematicVehicleEval,
    jump: KinematicJumpMetrics,
): Boolean {
    if (!jump.nearPrevOutlier || jump.isExtremeSoloWarp || eval.prev.strikeCount != 1) return false
    val bus = eval.bus
    // Coherent catch-up from temporary GPS blackhole -> accept smoothly
    eval.kinematicPoses[eval.vid] = GttVehicleMergeEngine.VehicleKinematicPose(
        lineCode = bus.lineCode,
        lat = bus.latitude,
        lon = bus.longitude,
        timestampSeconds = bus.timestampSeconds,
        observedAtMillis = eval.nowMillis,
        sourceName = bus.sourceName,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
    )
    eval.surviving.add(bus)
    return true
}

internal fun tryQuarantineImpossibleJump(
    eval: KinematicVehicleEval,
    jump: KinematicJumpMetrics,
): Boolean {
    if (jump.nextStrikes < 2 && !jump.isExtremeSoloWarp) return false
    val prev = eval.prev
    val bus = eval.bus
    val nowMillis = eval.nowMillis
    val reason = "${jump.distM.toInt()}m in ${jump.dtSec}s (${jump.impliedKmh.toInt()} km/h, strikes=${jump.nextStrikes})"
    val backoffFactor = (jump.nextStrikes - 1).coerceIn(1, 4)
    eval.kinematicPoses[eval.vid] = prev.copy(
        strikeCount = jump.nextStrikes,
        lastOutlierAtMillis = nowMillis,
        lastOutlierLat = bus.latitude,
        lastOutlierLon = bus.longitude,
        lastOutlierTimestampSeconds = bus.timestampSeconds,
        lastOutlierSourceName = bus.sourceName,
        quarantinedUntilMillis = nowMillis + KINEMATIC_QUARANTINE_MS * backoffFactor,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
        calmConfirmCount = 0,
    )
    eval.onDecision?.invoke(
        PipelineBusDecision(
            vehicleId = eval.vid,
            lineCode = bus.lineCode,
            stage = "KINEMATIC",
            action = "QUARANTINE",
            reason = if (jump.isExtremeSoloWarp) "extreme_solo_warp" else "kinematic_2_strikes",
            detail = "$reason src=${compactSourceTag(bus.sourceName)} prevSrc=${compactSourceTag(prev.sourceName)}",
        ),
    )
    eval.onQuarantine?.invoke(bus, reason)
    return true
}

// First uncertain outlier: hold stable pose for 1 poll instead of teleporting or hiding prematurely
internal fun holdFirstUncertainOutlier(
    eval: KinematicVehicleEval,
    jump: KinematicJumpMetrics,
) {
    val prev = eval.prev
    val bus = eval.bus
    val nowMillis = eval.nowMillis
    eval.onDecision?.invoke(
        PipelineBusDecision(
            vehicleId = eval.vid,
            lineCode = bus.lineCode,
            stage = "KINEMATIC",
            action = "HOLD",
            reason = "hold_1tick_jump(${jump.distM.toInt()}m/${jump.dtSec}s=${jump.impliedKmh.toInt()}kmh)",
            detail = "src=${compactSourceTag(bus.sourceName)} prevSrc=${compactSourceTag(prev.sourceName)}",
        ),
    )
    eval.kinematicPoses[eval.vid] = prev.copy(
        strikeCount = jump.nextStrikes,
        lastOutlierAtMillis = nowMillis,
        lastOutlierLat = bus.latitude,
        lastOutlierLon = bus.longitude,
        lastOutlierTimestampSeconds = bus.timestampSeconds,
        lastOutlierSourceName = bus.sourceName,
        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
    )
    eval.surviving.add(
        bus.copy(
            latitude = prev.lat,
            longitude = prev.lon,
            timestampSeconds = maxOf(prev.timestampSeconds, bus.timestampSeconds),
        ),
    )
}

internal fun evaluateVehicleKinematicRules(eval: KinematicVehicleEval) {
    if (tryEvaluateQuarantinedPose(eval)) return

    val prev = eval.prev
    val bus = eval.bus
    val distM = haversineMeters(prev.lat, prev.lon, bus.latitude, bus.longitude)
    val nowSec = eval.nowMillis / 1000L
    if (tryHoldStuckBusOne(eval, distM, nowSec)) return
    if (tryHoldBusOneSnapback(eval, distM, nowSec)) return
    if (tryPassUnchangedNormalPacket(eval, distM)) return

    val dtSec = GttVehicleMergeKinematics.effectiveKinematicDtSeconds(prev, bus, eval.nowMillis)
    val impliedKmh = (distM / dtSec.toDouble()) * 3.6
    val isJumpImpossible = GttVehicleMergeKinematics.isKinematicJumpImpossible(prev, bus, eval.nowMillis)
    if (tryAcceptPlausibleMovement(eval, isJumpImpossible)) return

    if (tryHoldDuplicateCachedOutlier(eval)) return

    val jump = computeImpossibleJumpMetrics(eval, distM, dtSec, impliedKmh)
    if (tryAcceptCorroboratedJump(eval, jump)) return
    if (tryAcceptCoherentCatchUp(eval, jump)) return
    if (tryQuarantineImpossibleJump(eval, jump)) return

    holdFirstUncertainOutlier(eval, jump)
}
