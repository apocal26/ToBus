// Named steps of GttVehicleMergeEngine.mergeMultiSourceVehicles: retained official corroboration,
// raw-list precedence union, freshness check, per-pair signals, winner ladder, and field borrowing.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.core.haversineMeters
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.realtime.health.SourceHealthReport

private const val MOVING_BEATS_STUCK_MAX_LAG_SECONDS = 30L
private const val SAME_LINE_CORROBORATION_MAX_DIST_METERS = 1_200.0
private const val RETAINED_CORROBORATION_MAX_DIST_METERS = 500.0

internal data class MergePairSignals(
    val vFrozen: Boolean,
    val existingFrozen: Boolean,
    val vMoving: Boolean,
    val existingMoving: Boolean,
    val vStuck: Boolean,
    val existingStuck: Boolean,
    val distMeters: Double,
    val coordsDiverge: Boolean,
    val prevPose: GttVehicleMergeEngine.VehicleKinematicPose?,
    val vImplausible: Boolean,
    val existingImplausible: Boolean,
    val vNotStaleVsExisting: Boolean,
    val existingNotStaleVsV: Boolean,
    val vHasMatoCorroboration: Boolean,
    val existingHasMatoCorroboration: Boolean,
    val vIsRealGps: Boolean,
    val existingIsRealGps: Boolean,
    val vIsSoloBusOne: Boolean,
    val existingIsSoloBusOne: Boolean,
    val vCanBeatExistingByKinematics: Boolean,
    val existingCanBeatVByKinematics: Boolean,
    val rawBearingsOppose: Boolean,
)

internal data class MergeWinDecision(
    val incomingWins: Boolean,
    val winRule: String,
)

internal data class MergeOutcome(
    val winner: BusVehicle,
    val loser: BusVehicle,
    val loserFrozen: Boolean,
    val winnerMoving: Boolean,
    val loserStuck: Boolean,
    val loserImplausible: Boolean,
    val winnerImplausible: Boolean,
    val loserStaleDiverged: Boolean,
    val sameLine: Boolean,
    val ageDeltaSec: Long,
)

internal data class PreferredVehicleIdentity(
    val vehicleId: String,
    val label: String,
)

internal fun isFocusedLine(line: String, normFocus: String?): Boolean =
    normFocus != null && line.equals(normFocus, ignoreCase = true)

internal fun normalizeIncomingVehicle(v: BusVehicle, nowSec: Long): BusVehicle {
    val canonVid = GttIdentifiers.canonicalFleetId(v.vehicleId)
    val canonLabel = GttIdentifiers.canonicalFleetId(v.label).ifBlank { canonVid }
    val normTrip = GttIdentifiers.normalizeTripId(v.tripId)
    val tsRaw = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
    val clampedTs = if (tsRaw > nowSec + 120L) nowSec else tsRaw
    return if (canonVid == v.vehicleId &&
        canonLabel == v.label &&
        normTrip == v.tripId &&
        clampedTs == v.timestampSeconds
    ) {
        v
    } else {
        v.copy(
            vehicleId = canonVid,
            label = canonLabel,
            tripId = normTrip,
            timestampSeconds = clampedTs,
        )
    }
}

internal fun lineTripKey(lineCode: String, tripId: String?): String? {
    val cleanTrip = GttIdentifiers.normalizeTripId(tripId) ?: return null
    val cleanLine = lineCode.trim().uppercase()
    if (cleanLine.isEmpty()) return null
    return "$cleanLine|${cleanTrip.uppercase()}"
}

internal fun corroborateRetainedWithOfficialFeeds(
    matoRetainedCandidates: List<BusVehicle>,
    gttVehicles: List<BusVehicle>,
    busOneVehicles: List<BusVehicle>,
    nowSec: Long,
    normFocus: String?,
    onDecision: ((PipelineBusDecision) -> Unit)?,
): List<BusVehicle> {
    val officialById = HashMap<String, BusVehicle>(gttVehicles.size + busOneVehicles.size)
    for (official in gttVehicles) {
        val ts = if (official.timestampSeconds > 1_000_000_000_000L) official.timestampSeconds / 1000L else official.timestampSeconds
        if (ts > 0L && (nowSec - ts) > GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
        val cid = GttIdentifiers.canonicalFleetId(official.vehicleId)
        if (cid.isNotEmpty()) officialById.putIfAbsent(cid, official)
    }
    for (official in busOneVehicles) {
        val ts = if (official.timestampSeconds > 1_000_000_000_000L) official.timestampSeconds / 1000L else official.timestampSeconds
        if (ts > 0L && (nowSec - ts) > GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
        val cid = GttIdentifiers.canonicalFleetId(official.vehicleId)
        if (cid.isNotEmpty()) officialById.putIfAbsent(cid, official)
    }
    return matoRetainedCandidates.mapNotNull { candidate ->
        val cid = GttIdentifiers.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
        val match = officialById[cid]
        if (match == null) {
            if (onDecision != null && isFocusedLine(candidate.lineCode, normFocus)) {
                onDecision(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = candidate.lineCode,
                        stage = "RETAINED_STAGE",
                        action = "STAGED",
                        reason = "retained_no_official_match",
                        detail = "notInActiveGttOrBusOne",
                    ),
                )
            }
            return@mapNotNull null
        }
        if (!match.lineCode.equals(candidate.lineCode, ignoreCase = true)) {
            if (onDecision != null && (isFocusedLine(candidate.lineCode, normFocus) || isFocusedLine(match.lineCode, normFocus))) {
                onDecision(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = candidate.lineCode,
                        stage = "RETAINED_STAGE",
                        action = "STAGED",
                        reason = "retained_line_mismatch(ret=${candidate.lineCode},off=${match.lineCode})",
                        detail = "officialSrc=${match.sourceName}",
                    ),
                )
            }
            return@mapNotNull null
        }
        val retDistMeters = haversineMeters(
            candidate.latitude,
            candidate.longitude,
            match.latitude,
            match.longitude,
        )
        if (retDistMeters > RETAINED_CORROBORATION_MAX_DIST_METERS) {
            if (onDecision != null && isFocusedLine(candidate.lineCode, normFocus)) {
                onDecision(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = candidate.lineCode,
                        stage = "RETAINED_STAGE",
                        action = "STAGED",
                        reason = "retained_spatial_mismatch(dist=${retDistMeters.toInt()}m)",
                        detail = "officialSrc=${compactSourceTag(match.sourceName)} maxDist=${RETAINED_CORROBORATION_MAX_DIST_METERS.toInt()}m",
                    ),
                )
            }
            return@mapNotNull null
        }
        val matchTs = if (match.timestampSeconds > 1_000_000_000_000L) match.timestampSeconds / 1000L else match.timestampSeconds
        // Keep timestamp strictly older than official so official pose wins while enriching metadata
        val cappedTs = if (matchTs > 0L) (matchTs - GttVehicleMergeEngine.MATO_PRECEDENCE_WINDOW_SECONDS - 1L).coerceAtLeast(1L) else candidate.timestampSeconds
        if (onDecision != null && isFocusedLine(candidate.lineCode, normFocus)) {
            onDecision(
                PipelineBusDecision(
                    vehicleId = cid,
                    lineCode = candidate.lineCode,
                    stage = "RETAINED_STAGE",
                    action = "PROMOTED",
                    reason = "retained_corroborated_by_${compactSourceTag(match.sourceName)}",
                    detail = "dist=${retDistMeters.toInt()}m cappedTs=$cappedTs matchTs=$matchTs",
                ),
            )
        }
        candidate.copy(
            timestampSeconds = cappedTs,
            isMqttRetained = false,
        )
    }
}

internal fun combineRawVehiclesInPrecedenceOrder(
    matoVehicles: List<BusVehicle>,
    corroboratedRetained: List<BusVehicle>,
    gttVehicles: List<BusVehicle>,
    busOneVehicles: List<BusVehicle>,
): List<BusVehicle> = buildList(matoVehicles.size + corroboratedRetained.size + gttVehicles.size + busOneVehicles.size) {
    addAll(matoVehicles.filterNot { it.isMqttRetained })
    addAll(corroboratedRetained)
    addAll(gttVehicles)
    addAll(busOneVehicles)
}

internal fun hasFreshTelemetryForZombieFilter(
    matoVehicles: List<BusVehicle>,
    allRaw: List<BusVehicle>,
    nowSec: Long,
): Boolean {
    // Live MaTO MQTT frames arrive in real time without an explicit timestamp field in their JSON payload;
    // when GTT/BusOne stay frozen past 6 minutes while MaTO is streaming live, zombie filtering must stay active
    // so frozen HTTP vehicles cannot resurrect and yank a bus kilometres backwards (line 4 #6035, 30/12/2026).
    val hasFreshLiveMato = matoVehicles.any { v ->
        if (v.isMqttRetained || v.sourceName != "MaTO Live" || v.timestampSeconds <= 0L) return@any false
        val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
        (nowSec - ts) in -120L..GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
    }
    val explicitTsVehicles = allRaw.filter { it.hasExplicitTimestamp && it.timestampSeconds > 0L }
    val freshExplicitCount = explicitTsVehicles.count { v ->
        val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
        ts > 0L && (nowSec - ts) in -120L..GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
    }
    val minRequiredFresh = if (explicitTsVehicles.size >= 25) 3 else 1
    return hasFreshLiveMato || if (explicitTsVehicles.isNotEmpty()) {
        freshExplicitCount >= minRequiredFresh
    } else {
        allRaw.any { v ->
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            ts > 0L && (nowSec - ts) in -120L..GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
        }
    }
}

internal fun isZombieVehicleAndLog(
    v: BusVehicle,
    vid: String,
    hasAnyFreshTelemetry: Boolean,
    nowSec: Long,
    normFocus: String?,
    onDecision: ((PipelineBusDecision) -> Unit)?,
): Boolean {
    // Drop zombie vehicles older than 6 minutes across ALL sources (including MaTO GraphQL)
    // whenever fresher telemetry is present
    if (hasAnyFreshTelemetry && v.timestampSeconds > 0L &&
        (nowSec - v.timestampSeconds) > GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
    ) {
        if (onDecision != null && isFocusedLine(v.lineCode, normFocus)) {
            val ageSec = nowSec - v.timestampSeconds
            onDecision(
                PipelineBusDecision(
                    vehicleId = vid,
                    lineCode = v.lineCode,
                    stage = "MERGE_ZOMBIE",
                    action = "DROPPED",
                    reason = "zombie_gps_age(${compactSourceTag(v.sourceName)}:${ageSec}s>${GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS}s)",
                    detail = "pos=${ToBusDiagnosticsLog.formatCoordPair(v.latitude, v.longitude)}",
                ),
            )
        }
        return true
    }
    return false
}

internal fun findExistingMergeKey(
    v: BusVehicle,
    vid: String,
    mergedByVehicleId: LinkedHashMap<String, BusVehicle>,
    keyByLineAndTrip: HashMap<String, String>,
): String? {
    var existingKey: String? = if (mergedByVehicleId.containsKey(vid)) vid else null
    if (existingKey == null) {
        val ltKey = lineTripKey(v.lineCode, v.tripId)
        val candidateKey = ltKey?.let { keyByLineAndTrip[it] }
        if (candidateKey != null && mergedByVehicleId.containsKey(candidateKey)) {
            // Only merge by (lineCode, tripId) when at least one record used a non-physical fallback ID
            // (never collapse two distinct physical fleet buses like #9320 and #9321!)
            val bothPhysical = GttIdentifiers.isPhysicalFleetId(candidateKey) &&
                GttIdentifiers.isPhysicalFleetId(vid)
            if (!bothPhysical) {
                existingKey = candidateKey
            }
        }
    }
    return existingKey
}

internal fun computeMergePairSignals(
    v: BusVehicle,
    vid: String,
    rawVidTrimmed: String,
    existing: BusVehicle,
    existingKey: String,
    focusLine: String?,
    sourceReports: Map<String, SourceHealthReport>,
    previousPoses: Map<String, GttVehicleMergeEngine.VehicleKinematicPose>,
    nowMillis: Long,
): MergePairSignals {
    val vReport = sourceReports[v.sourceName]
    val existingReport = sourceReports[existing.sourceName]
    val vFrozen = vReport?.isFrozenForLine(v.lineCode, focusLine) == true
    val existingFrozen = existingReport?.isFrozenForLine(existing.lineCode, focusLine) == true

    val vMoving = vReport?.confirmedMovingVehicleIds?.let {
        vid in it || rawVidTrimmed in it
    } == true
    val existingMoving = existingReport?.confirmedMovingVehicleIds?.let {
        existingKey in it || existing.vehicleId in it
    } == true
    val vStuck = vReport?.stuckVehicleIds?.let {
        vid in it || rawVidTrimmed in it
    } == true
    val existingStuck = existingReport?.stuckVehicleIds?.let {
        existingKey in it || existing.vehicleId in it
    } == true

    val distMeters = haversineMeters(
        v.latitude,
        v.longitude,
        existing.latitude,
        existing.longitude,
    )
    val coordsDiverge = distMeters >= 40.0

    val prevPose = previousPoses[vid] ?: previousPoses[existingKey]
    val vImplausible = prevPose != null && GttVehicleMergeEngine.isKinematicJumpImpossible(prevPose, v, nowMillis)
    val existingImplausible = prevPose != null && GttVehicleMergeEngine.isKinematicJumpImpossible(prevPose, existing, nowMillis)

    val vNotStaleVsExisting = v.timestampSeconds <= 0L || existing.timestampSeconds <= 0L ||
        (existing.timestampSeconds - v.timestampSeconds) <= MOVING_BEATS_STUCK_MAX_LAG_SECONDS
    val existingNotStaleVsV = existing.timestampSeconds <= 0L || v.timestampSeconds <= 0L ||
        (v.timestampSeconds - existing.timestampSeconds) <= MOVING_BEATS_STUCK_MAX_LAG_SECONDS

    val vHasMatoCorroboration = "MaTO Live" in v.contributingSources && v.contributingSources.size >= 2
    val existingHasMatoCorroboration = "MaTO Live" in existing.contributingSources && existing.contributingSources.size >= 2
    val vIsRealGps = GttVehicleMergeEngine.isRealGpsSource(v.sourceName)
    val existingIsRealGps = GttVehicleMergeEngine.isRealGpsSource(existing.sourceName)
    val vIsSoloBusOne = v.sourceName == "BusOne Proxy" && v.contributingSources.none(GttVehicleMergeEngine::isRealGpsSource)
    val existingIsSoloBusOne = existing.sourceName == "BusOne Proxy" && existing.contributingSources.none(GttVehicleMergeEngine::isRealGpsSource)

    val vCanBeatExistingByKinematics = existingImplausible && !vImplausible &&
        !GttVehicleMergeKinematics.isOlderConsistentFallback(older = v, newer = existing, distMeters = distMeters) &&
        !(existingHasMatoCorroboration && vIsSoloBusOne) &&
        !(existingIsRealGps && !existingFrozen && vIsSoloBusOne && vStuck)
    val existingCanBeatVByKinematics = vImplausible && !existingImplausible &&
        !GttVehicleMergeKinematics.isOlderConsistentFallback(older = existing, newer = v, distMeters = distMeters) &&
        !(vHasMatoCorroboration && existingIsSoloBusOne) &&
        !(vIsRealGps && !vFrozen && existingIsSoloBusOne && existingStuck)

    val rawBearingsOppose = v.bearing != null && existing.bearing != null &&
        GttFleetGeometry.angleDiffDeg(v.bearing.toDouble(), existing.bearing.toDouble()) >= 110.0

    return MergePairSignals(
        vFrozen = vFrozen,
        existingFrozen = existingFrozen,
        vMoving = vMoving,
        existingMoving = existingMoving,
        vStuck = vStuck,
        existingStuck = existingStuck,
        distMeters = distMeters,
        coordsDiverge = coordsDiverge,
        prevPose = prevPose,
        vImplausible = vImplausible,
        existingImplausible = existingImplausible,
        vNotStaleVsExisting = vNotStaleVsExisting,
        existingNotStaleVsV = existingNotStaleVsV,
        vHasMatoCorroboration = vHasMatoCorroboration,
        existingHasMatoCorroboration = existingHasMatoCorroboration,
        vIsRealGps = vIsRealGps,
        existingIsRealGps = existingIsRealGps,
        vIsSoloBusOne = vIsSoloBusOne,
        existingIsSoloBusOne = existingIsSoloBusOne,
        vCanBeatExistingByKinematics = vCanBeatExistingByKinematics,
        existingCanBeatVByKinematics = existingCanBeatVByKinematics,
        rawBearingsOppose = rawBearingsOppose,
    )
}

private fun isRealGpsFreshAgainstBusOne(
    real: BusVehicle,
    busOne: BusVehicle,
    existing: BusVehicle,
    existingMoving: Boolean,
    vMoving: Boolean,
    existingStuck: Boolean,
    vStuck: Boolean,
    prevPose: GttVehicleMergeEngine.VehicleKinematicPose?,
    nowSec: Long,
    nowMillis: Long,
): Boolean {
    if (real.timestampSeconds <= 0L) return true
    val isBusOneNewer = busOne.timestampSeconds > real.timestampSeconds + GttVehicleMergeEngine.MATO_PRECEDENCE_WINDOW_SECONDS
    val isGpsSilent = nowSec - real.timestampSeconds > GttVehicleMergeEngine.REAL_GPS_SILENT_AFTER_SECONDS
    val hasGtt = real.sourceName == "GTT Ufficiale" || "GTT Ufficiale" in real.contributingSources
    // The vehicle was travelling when every real GPS went silent: it is still going, and BusOne is nearer
    // than the last fix. Measured on 30/12/2026 over 108 gaps longer than 75 s of the whole network: BusOne
    // nearer 87 times, the old fix 17. For a vehicle that was standing still BusOne invents the motion
    // (bus 9710: 830 m away while it had not moved; tram 9488: 773 m after GTT dropped out), and a stuck
    // or distrusted BusOne (tram 8020, 31/12/2026: frozen 805 m behind) must not override the last real fix.
    val wasTravelling = if (real === existing) existingMoving else vMoving
    val busOneStuck = if (busOne === existing) existingStuck else vStuck
    val isBusOneAlreadyFillingTheGap = prevPose?.sourceName == "BusOne Proxy"
    val isBusOneTrusted = nowMillis >= (prevPose?.busOneGap?.distrustedUntilMillis ?: 0L)
    if (isGpsSilent && isBusOneNewer && isBusOneTrusted &&
        ((wasTravelling && !busOneStuck) || isBusOneAlreadyFillingTheGap)
    ) {
        return false
    }
    // Solo MaTO older than a real GTT fix we already displayed must not yank the bus back
    // (line 2 #9617 on 30/12/2026; line 4 #8021 on 31/12/2026).
    val prevRealTs = prevPose?.let {
        when {
            GttVehicleMergeEngine.isRealGpsSource(it.sourceName) && it.timestampSeconds > 0L -> it.timestampSeconds
            it.sourceName == "BusOne Proxy" && it.busOneGap.lastRealTimestampSeconds > 0L -> it.busOneGap.lastRealTimestampSeconds
            else -> null
        }
    }
    if (prevRealTs != null && !hasGtt &&
        real.timestampSeconds < prevRealTs - 15L &&
        (busOne.timestampSeconds <= 0L || busOne.timestampSeconds >= prevRealTs)
    ) {
        return false
    }
    return true
}

internal fun decideMergeWinner(
    v: BusVehicle,
    existing: BusVehicle,
    isMato: Boolean,
    signals: MergePairSignals,
    nowSec: Long,
    nowMillis: Long,
): MergeWinDecision {
    val existingIsMato = existing.sourceName == "MaTO Live"
    return when {
        // Priority 0: Kinematical plausibility against recent pose defeats a teleporting glitch source,
        // without letting a 50-80s stale feed pull a fast-moving vehicle backwards into the past,
        // and without letting a solo BusOne pose lock out a MaTO-corroborated pair or a real GPS
        // source recovering while BusOne is stuck at old coordinates.
        signals.vCanBeatExistingByKinematics -> MergeWinDecision(incomingWins = true, winRule = "kinematic_plausibility")
        signals.existingCanBeatVByKinematics -> MergeWinDecision(incomingWins = false, winRule = "kinematic_plausibility")
        // Priority 1: Any non-frozen source beats a frozen source regardless of fake timestamps
        signals.existingFrozen && !signals.vFrozen -> MergeWinDecision(incomingWins = true, winRule = "non_frozen_beats_frozen")
        signals.vFrozen && !signals.existingFrozen -> MergeWinDecision(incomingWins = false, winRule = "non_frozen_beats_frozen")
        // Priority 2: Confirmed real movement on this vehicle beats a stuck competitor ONLY if
        // the moving source is not dramatically older (> 30s stale) than the competitor.
        // BusOne Proxy synthesizes interpolated movement on stationary buses (94.3% ts==header.ts,
        // 30/12/2026), so solo BusOne must never beat a healthy real GPS source via moving_beats_stuck.
        signals.vMoving && signals.existingStuck && signals.coordsDiverge && signals.vNotStaleVsExisting &&
            !(signals.vIsSoloBusOne && signals.existingIsRealGps) -> {
            MergeWinDecision(incomingWins = true, winRule = "moving_beats_stuck")
        }
        signals.existingMoving && signals.vStuck && signals.coordsDiverge && signals.existingNotStaleVsV &&
            !(signals.existingIsSoloBusOne && signals.vIsRealGps) -> {
            MergeWinDecision(incomingWins = false, winRule = "moving_beats_stuck")
        }
        // Priority 3: Healthy real GPS sources (MaTO Live / GTT Ufficiale) beat solo BusOne Proxy,
        // except while they are silent on a vehicle that was travelling: see isRealGpsFreshAgainstBusOne.
        signals.vIsRealGps && signals.existingIsSoloBusOne && isRealGpsFreshAgainstBusOne(
            real = v,
            busOne = existing,
            existing = existing,
            existingMoving = signals.existingMoving,
            vMoving = signals.vMoving,
            existingStuck = signals.existingStuck,
            vStuck = signals.vStuck,
            prevPose = signals.prevPose,
            nowSec = nowSec,
            nowMillis = nowMillis,
        ) -> {
            MergeWinDecision(incomingWins = true, winRule = "real_gps_beats_busone_proxy")
        }
        signals.existingIsRealGps && signals.vIsSoloBusOne && isRealGpsFreshAgainstBusOne(
            real = existing,
            busOne = v,
            existing = existing,
            existingMoving = signals.existingMoving,
            vMoving = signals.vMoving,
            existingStuck = signals.existingStuck,
            vStuck = signals.vStuck,
            prevPose = signals.prevPose,
            nowSec = nowSec,
            nowMillis = nowMillis,
        ) -> {
            MergeWinDecision(incomingWins = false, winRule = "real_gps_beats_busone_proxy")
        }
        // Priority 4: Healthy MaTO Live precedence window over healthy GTT Ufficiale
        isMato && !existingIsMato -> {
            MergeWinDecision(
                incomingWins = existing.timestampSeconds <= 0L ||
                    v.timestampSeconds >= existing.timestampSeconds - GttVehicleMergeEngine.MATO_PRECEDENCE_WINDOW_SECONDS,
                winRule = "mato_precedence_window",
            )
        }
        existingIsMato && !isMato -> {
            MergeWinDecision(
                incomingWins = v.timestampSeconds > existing.timestampSeconds + GttVehicleMergeEngine.MATO_PRECEDENCE_WINDOW_SECONDS,
                winRule = "mato_precedence_window",
            )
        }
        v.timestampSeconds != existing.timestampSeconds -> {
            MergeWinDecision(
                incomingWins = v.timestampSeconds > existing.timestampSeconds,
                winRule = "fresher_timestamp",
            )
        }
        existing.sourceName == "MaTO Live" -> MergeWinDecision(incomingWins = false, winRule = "tie_breaker")
        v.sourceName == "MaTO Live" -> MergeWinDecision(incomingWins = true, winRule = "tie_breaker")
        existing.sourceName == "GTT Ufficiale" -> MergeWinDecision(incomingWins = false, winRule = "tie_breaker")
        v.sourceName == "GTT Ufficiale" -> MergeWinDecision(incomingWins = true, winRule = "tie_breaker")
        else -> MergeWinDecision(incomingWins = false, winRule = "tie_breaker")
    }
}

internal fun resolveMergeOutcome(
    v: BusVehicle,
    existing: BusVehicle,
    signals: MergePairSignals,
    winDecision: MergeWinDecision,
): MergeOutcome {
    val incomingWins = winDecision.incomingWins
    val winRule = winDecision.winRule
    val winner = if (incomingWins) v else existing
    val loser = if (incomingWins) existing else v
    val loserFrozen = if (incomingWins) signals.existingFrozen else signals.vFrozen
    val winnerMoving = if (incomingWins) signals.vMoving else signals.existingMoving
    val loserStuck = if (incomingWins) signals.existingStuck else signals.vStuck
    val loserImplausible = if (incomingWins) signals.existingImplausible else signals.vImplausible
    val winnerImplausible = if (incomingWins) signals.vImplausible else signals.existingImplausible
    val movingBeatStuckHere = winRule == "moving_beats_stuck" && winnerMoving && loserStuck
    val loserStaleDiverged = (loserFrozen || movingBeatStuckHere || loserImplausible || winRule == "real_gps_beats_busone_proxy") && signals.coordsDiverge
    val sameLine = winner.lineCode.equals(loser.lineCode, ignoreCase = true)
    val ageDeltaSec = if (winner.timestampSeconds > 0L && loser.timestampSeconds > 0L) {
        kotlin.math.abs(winner.timestampSeconds - loser.timestampSeconds)
    } else {
        0L
    }
    return MergeOutcome(
        winner = winner,
        loser = loser,
        loserFrozen = loserFrozen,
        winnerMoving = winnerMoving,
        loserStuck = loserStuck,
        loserImplausible = loserImplausible,
        winnerImplausible = winnerImplausible,
        loserStaleDiverged = loserStaleDiverged,
        sameLine = sameLine,
        ageDeltaSec = ageDeltaSec,
    )
}

internal fun recordSignificantMergeConflictIfNeeded(
    outcome: MergeOutcome,
    winRule: String,
    distMeters: Double,
    nowMillis: Long,
    normFocus: String?,
    onDecision: ((PipelineBusDecision) -> Unit)?,
) {
    val winner = outcome.winner
    val loser = outcome.loser
    // Normal travel drift between a live feed (e.g. MaTO 2s) and a lagging HTTP feed
    // (e.g. BusOne 175s) can easily reach 500–1200m at urban bus speeds (~36 km/h).
    val expectedNormalDriftMeters = 350.0 + outcome.ageDeltaSec * 10.0
    val isSignificantConflict = !outcome.sameLine ||
        outcome.loserFrozen ||
        outcome.loserImplausible ||
        winRule == "kinematic_plausibility" ||
        winRule == "non_frozen_beats_frozen" ||
        (winRule == "real_gps_beats_busone_proxy" && distMeters >= 180.0) ||
        distMeters >= expectedNormalDriftMeters
    if (onDecision != null && (isFocusedLine(winner.lineCode, normFocus) || isFocusedLine(loser.lineCode, normFocus)) && isSignificantConflict) {
        val wAge = winner.gpsAgeSeconds(nowMillis)
        val lAge = loser.gpsAgeSeconds(nowMillis)
        onDecision(
            PipelineBusDecision(
                vehicleId = winner.vehicleId,
                lineCode = winner.lineCode,
                stage = "MERGE",
                action = "MERGE_CONFLICT",
                reason = "${compactSourceTag(winner.sourceName)}>${compactSourceTag(loser.sourceName)}($winRule)",
                detail = "dist=${distMeters.toInt()}m winAge=${wAge ?: -1}s loseAge=${lAge ?: -1}s loserStale=${outcome.loserStaleDiverged}${if (!outcome.sameLine) " lineSwitch=${loser.lineCode}->${winner.lineCode}" else ""}",
            ),
        )
    }
}

internal fun resolvePreferredPhysicalIdentity(
    outcome: MergeOutcome,
): PreferredVehicleIdentity {
    val winner = outcome.winner
    val loser = outcome.loser
    // Prefer the real physical fleet matricola over a tripId fallback whenever both describe one bus
    val preferredPhysicalId = when {
        GttIdentifiers.isPhysicalFleetId(winner.vehicleId) -> winner.vehicleId
        outcome.sameLine &&
            GttIdentifiers.isPhysicalFleetId(loser.vehicleId) -> loser.vehicleId
        else -> winner.vehicleId
    }
    val preferredLabel = if (GttIdentifiers.isPhysicalFleetId(preferredPhysicalId)) {
        preferredPhysicalId
    } else {
        winner.label.ifBlank { preferredPhysicalId }
    }
    return PreferredVehicleIdentity(
        vehicleId = preferredPhysicalId,
        label = preferredLabel,
    )
}

internal fun buildMergedVehicle(
    outcome: MergeOutcome,
    winRule: String,
    signals: MergePairSignals,
    identity: PreferredVehicleIdentity,
    corroboratedRetainedKeys: Set<String>,
    nowSec: Long,
): BusVehicle {
    val winner = outcome.winner
    val loser = outcome.loser
    val preferredPhysicalId = identity.vehicleId
    val preferredLabel = identity.label

    val loserFromRetained = loser.sourceName == "MaTO Live" &&
        preferredPhysicalId in corroboratedRetainedKeys &&
        (winner.timestampSeconds > 0L && loser.timestampSeconds > 0L &&
            (winner.timestampSeconds - loser.timestampSeconds) >= GttVehicleMergeEngine.MATO_PRECEDENCE_WINDOW_SECONDS)

    val winnerTrip = GttIdentifiers.normalizeTripId(winner.tripId)
    val loserTrip = GttIdentifiers.normalizeTripId(loser.tripId)
    val sameLineTripConflict = winnerTrip != null &&
        loserTrip != null &&
        !winnerTrip.equals(loserTrip, ignoreCase = true)

    // Two sources that agree with each other and not with the last pose prove that the pose was wrong: they still confirm each other.
    // Tram 8008, 29/12/2026: BusOne stood still for two minutes and, with GTT left out here, beat MaTO and GTT 1.3 km further on.
    val bothDisagreeWithLastPose = outcome.winnerImplausible && outcome.loserImplausible && winner.sourceName != loser.sourceName
    val loserCanCorroborateSameLine = !outcome.loserFrozen &&
        (!outcome.loserImplausible || bothDisagreeWithLastPose) &&
        (!signals.rawBearingsOppose || signals.distMeters < 250.0) &&
        signals.distMeters <= SAME_LINE_CORROBORATION_MAX_DIST_METERS

    return if (outcome.sameLine) {
        if (sameLineTripConflict) {
            // Same line, different tripId (e.g. bus rolled over to next departure at capolinea while
            // GTT/BusOne still reports previous run): never bleed old trip's directionId, bearing,
            // or stopIds, but preserve corroborating source membership so active termini vehicles
            // are never falsely treated as uncorroborated MaTO-only phantoms.
            winner.copy(
                vehicleId = preferredPhysicalId,
                label = preferredLabel,
                contributingSources = if (loserCanCorroborateSameLine) {
                    winner.contributingSources + loser.contributingSources
                } else {
                    winner.contributingSources
                },
            )
        } else if (outcome.loserStaleDiverged || (loserFromRetained && signals.coordsDiverge)) {
            val maxExpectedSameTripDriftMeters = (140.0 + outcome.ageDeltaSec * 12.0).coerceAtMost(450.0)
            val allowTripBorrow = !loserFromRetained &&
                !(winRule == "real_gps_beats_busone_proxy" && signals.distMeters >= 180.0) &&
                !signals.rawBearingsOppose &&
                signals.distMeters <= maxExpectedSameTripDriftMeters
            val keepCorroboration = loserFromRetained || loserCanCorroborateSameLine
            winner.copy(
                vehicleId = preferredPhysicalId,
                label = preferredLabel,
                contributingSources = if (keepCorroboration) {
                    winner.contributingSources + loser.contributingSources
                } else {
                    winner.contributingSources
                },
                directionId = winner.directionId ?: if (allowTripBorrow) loser.directionId else null,
                tripId = winner.tripId ?: if (allowTripBorrow) loser.tripId else null,
            )
        } else {
            val maxExpectedSameTripDriftMeters = (140.0 + outcome.ageDeltaSec * 12.0).coerceAtMost(450.0)
            val allowBearingBorrow = !(
                signals.rawBearingsOppose ||
                    (signals.coordsDiverge && outcome.ageDeltaSec >= 60L) ||
                    signals.distMeters >= 240.0 ||
                    outcome.ageDeltaSec >= 180L
                )
            val allowMetadataBorrow = !(
                signals.rawBearingsOppose ||
                    signals.distMeters > maxExpectedSameTripDriftMeters ||
                    outcome.ageDeltaSec >= 180L
                )
            val allowOccupancyBorrow = allowMetadataBorrow &&
                !loserFromRetained &&
                winner.occupancyStatus == null &&
                loser.occupancyStatus != null &&
                winner.sourceName != "GTT Ufficiale" &&
                "GTT Ufficiale" !in winner.contributingSources &&
                (loser.timestampSeconds <= 0L || (nowSec - loser.timestampSeconds) <= 120L)
            val keepCorroboration = loserCanCorroborateSameLine
            winner.copy(
                vehicleId = preferredPhysicalId,
                label = preferredLabel,
                contributingSources = if (keepCorroboration) {
                    winner.contributingSources + loser.contributingSources
                } else {
                    winner.contributingSources
                },
                directionId = winner.directionId ?: if (allowMetadataBorrow) loser.directionId else null,
                bearing = winner.bearing ?: if (allowBearingBorrow) loser.bearing else null,
                speedKmh = winner.speedKmh ?: if (allowMetadataBorrow) loser.speedKmh else null,
                stopId = winner.stopId ?: if (allowMetadataBorrow) loser.stopId else null,
                nextStopId = winner.nextStopId ?: if (allowMetadataBorrow) loser.nextStopId else null,
                tripId = winner.tripId ?: if (allowMetadataBorrow) loser.tripId else null,
                delaySeconds = winner.delaySeconds ?: loser.delaySeconds,
                occupancyStatus = winner.occupancyStatus ?: if (allowOccupancyBorrow) loser.occupancyStatus else null,
            )
        }
    } else {
        // Physical vehicle switched lines: keep ONLY the fresher/moving line record and never
        // bleed the old line's tripId, stopId, or directionId onto the new line!
        winner.copy(vehicleId = preferredPhysicalId, label = preferredLabel)
    }
}
