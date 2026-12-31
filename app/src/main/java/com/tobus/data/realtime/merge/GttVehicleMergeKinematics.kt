package com.tobus.data.realtime.merge

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal object GttVehicleMergeKinematics {

    private const val KINEMATIC_MAX_URBAN_SPEED_KMH = 135.0
    private const val KINEMATIC_EXTREME_WARP_KMH = 350.0
    private const val KINEMATIC_QUARANTINE_MS = 75_000L
    private const val KINEMATIC_POSE_TTL_MS = 20 * 60_000L
    private const val KINEMATIC_FALLBACK_MAX_LAG_SECONDS = 25L
    private const val BUSONE_WRONG_METERS = 300.0
    private const val BUSONE_SNAPBACK_MAX_DIST_TO_LAST_REAL_METERS = 150.0
    private const val BUSONE_REGRESSIVE_TS_DROP_SECONDS = 60L
    private const val BUSONE_DISTRUST_MS = 60 * 60_000L

    private fun effectiveKinematicDtSeconds(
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
            val vid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            if (vid.isEmpty()) continue
            busOneGaps[vid] = busOneGapAfter(kinematicPoses[vid], bus, nowMillis)

            val gpsSources = bus.gpsSourceNames()
            val gpsFeedCount = gpsSources.size.coerceAtLeast(1)
            val hasIndependentCorroboration = gpsFeedCount >= 2 && (
                gpsSources.any { it.equals("MaTO Live", ignoreCase = true) } ||
                    (gpsSources.any { it.equals("GTT Ufficiale", ignoreCase = true) } &&
                        gpsSources.any { it.equals("BusOne Proxy", ignoreCase = true) })
                )

            val prev = kinematicPoses[vid]
            if (prev == null || !prev.lineCode.equals(bus.lineCode, ignoreCase = true)) {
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
                continue
            }

            // If previously quarantined (or awaiting calm recovery after quarantine expiry), evaluate continuous
            // step speed against the latest quarantined observation so a runaway looping vehicle (e.g. #9715 L.2)
            // never returns to the map while it is still sprinting or via an unchanged cached packet!
            if (prev.quarantinedUntilMillis > 0L) {
                if (hasIndependentCorroboration) {
                    onDecision?.invoke(
                        PipelineBusDecision(
                            vehicleId = vid,
                            lineCode = bus.lineCode,
                            stage = "KINEMATIC",
                            action = "QUARANTINE_LIFT",
                            reason = "multi_source_corroborated",
                            detail = "src=${compactSourceTag(bus.sourceName)}",
                        ),
                    )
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
                    continue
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
                    onDecision?.invoke(
                        PipelineBusDecision(
                            vehicleId = vid,
                            lineCode = bus.lineCode,
                            stage = "KINEMATIC",
                            action = "QUARANTINE",
                            reason = "quarantine_active(${remSec}s_left)",
                            detail = "src=${compactSourceTag(bus.sourceName)} strikes=${prev.strikeCount}",
                        ),
                    )
                    continue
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
                    onDecision?.invoke(
                        PipelineBusDecision(
                            vehicleId = vid,
                            lineCode = bus.lineCode,
                            stage = "KINEMATIC",
                            action = "QUARANTINE",
                            reason = "quarantine_active(${remSec}s_left)",
                            detail = "src=${compactSourceTag(bus.sourceName)} strikes=$nextStrikes step=${stepDistM.toInt()}m/${stepDtSec}s(${stepKmh.toInt()}kmh)",
                        ),
                    )
                    kinematicPoses[vid] = prev.copy(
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
                    continue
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
                    onDecision?.invoke(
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
                    kinematicPoses[vid] = GttVehicleMergeEngine.VehicleKinematicPose(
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
                    surviving.add(bus)
                } else {
                    val remSec = ((prev.quarantinedUntilMillis - nowMillis) / 1000L).coerceAtLeast(0L)
                    onDecision?.invoke(
                        PipelineBusDecision(
                            vehicleId = vid,
                            lineCode = bus.lineCode,
                            stage = "KINEMATIC",
                            action = "QUARANTINE",
                            reason = "quarantine_active(${remSec}s_left)",
                            detail = "src=${compactSourceTag(bus.sourceName)} strikes=${prev.strikeCount} calm=$nextCalmCount",
                        ),
                    )
                    kinematicPoses[vid] = prev.copy(
                        lastOutlierAtMillis = nowMillis,
                        lastOutlierLat = bus.latitude,
                        lastOutlierLon = bus.longitude,
                        lastOutlierTimestampSeconds = bus.timestampSeconds,
                        lastOutlierSourceName = bus.sourceName,
                        lastPacketFetchedAtMillis = bus.fetchedAtMillis,
                        calmConfirmCount = nextCalmCount,
                    )
                }
                continue
            }

            val distM = haversineMeters(prev.lat, prev.lon, bus.latitude, bus.longitude)
            val nowSec = nowMillis / 1000L
            // A stuck BusOne sitting motionless >300 m behind the last real GPS fix must not yank
            // the vehicle backwards once MaTO's 120 s MQTT cache expires while GTT is absent
            // (line 4 #8020, 31/12/2026: BusOne frozen at Autostrade Nord 805 m behind Stazione Stura).
            val prevIsRealGps = prev.sourceName == "MaTO Live" || prev.sourceName == "GTT Ufficiale"
            if (bus.sourceName == "BusOne Proxy" &&
                !hasIndependentCorroboration &&
                prevIsRealGps &&
                vid in stuckBusOneIds &&
                prev.timestampSeconds > 0L &&
                (nowSec - prev.timestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS &&
                distM > BUSONE_WRONG_METERS
            ) {
                busOneGaps[vid] = prev.busOneGap
                surviving.add(
                    bus.copy(
                        latitude = prev.lat,
                        longitude = prev.lon,
                        timestampSeconds = prev.timestampSeconds,
                    ),
                )
                continue
            }

            // After 2-5 min of GPS silence BusOne's extrapolation expires and snaps back 800-2400 m to the
            // pre-gap real fix — either with the ancient pre-gap timestamp (#8051: -261 s, -1606 m) or with
            // a fresh synthetic timestamp (#8033: -1275 m; #9472: -874 m, even when a stale >75 s GTT fix
            // is merged into contributingSources). Hold the extrapolated pose until real GPS returns (a fresh
            // real GPS fix wins as MaTO Live or GTT Ufficiale, never BusOne Proxy), bounded by 6 minutes.
            if (bus.sourceName == "BusOne Proxy" &&
                prev.sourceName == "BusOne Proxy" &&
                distM > BUSONE_WRONG_METERS
            ) {
                val gap = prev.busOneGap
                val gapWithinZombieWindow = gap.lastRealTimestampSeconds > 0L &&
                    (nowSec - gap.lastRealTimestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
                val snappedBackToLastReal = gapWithinZombieWindow &&
                    gap.lastRealLat != null && gap.lastRealLon != null &&
                    haversineMeters(prev.lat, prev.lon, gap.lastRealLat, gap.lastRealLon) > BUSONE_WRONG_METERS &&
                    haversineMeters(bus.latitude, bus.longitude, gap.lastRealLat, gap.lastRealLon) <= BUSONE_SNAPBACK_MAX_DIST_TO_LAST_REAL_METERS
                val staleTimestampRegression = bus.timestampSeconds > 0L &&
                    prev.timestampSeconds > 0L &&
                    bus.timestampSeconds < prev.timestampSeconds - BUSONE_REGRESSIVE_TS_DROP_SECONDS &&
                    (nowSec - bus.timestampSeconds) > GttVehicleMergeEngine.REAL_GPS_SILENT_AFTER_SECONDS &&
                    (nowSec - bus.timestampSeconds) <= GttVehicleMergeEngine.MAX_VEHICLE_ZOMBIE_AGE_SECONDS
                if (snappedBackToLastReal || staleTimestampRegression) {
                    busOneGaps[vid] = gap
                    surviving.add(
                        bus.copy(
                            latitude = prev.lat,
                            longitude = prev.lon,
                            timestampSeconds = minOf(prev.timestampSeconds, bus.timestampSeconds).takeIf { it > 0L } ?: prev.timestampSeconds,
                        ),
                    )
                    continue
                }
            }

            val isUnchangedNormalPacket = distM < 1.5 &&
                prev.strikeCount == 0 &&
                prev.sourceName.equals(bus.sourceName, ignoreCase = true) &&
                prev.lastPacketFetchedAtMillis > 0L &&
                bus.fetchedAtMillis == prev.lastPacketFetchedAtMillis
            if (isUnchangedNormalPacket) {
                surviving.add(bus)
                continue
            }

            val dtSec = effectiveKinematicDtSeconds(prev, bus, nowMillis)
            val impliedKmh = (distM / dtSec.toDouble()) * 3.6
            val isJumpImpossible = isKinematicJumpImpossible(prev, bus, nowMillis)

            if (!isJumpImpossible) {
                val decayedStrikes = if (nowMillis - prev.lastOutlierAtMillis > 90_000L) 0 else prev.strikeCount
                kinematicPoses[vid] = GttVehicleMergeEngine.VehicleKinematicPose(
                    lineCode = bus.lineCode,
                    lat = bus.latitude,
                    lon = bus.longitude,
                    timestampSeconds = bus.timestampSeconds,
                    observedAtMillis = nowMillis,
                    sourceName = bus.sourceName,
                    strikeCount = decayedStrikes,
                    lastOutlierAtMillis = prev.lastOutlierAtMillis,
                    lastPacketFetchedAtMillis = bus.fetchedAtMillis,
                )
                surviving.add(bus)
                continue
            }

            // Never double-strike the exact same unchanged cached packet (e.g. an MQTT overlay tick 1s later
            // re-evaluating the identical HTTP BusOne/GTT record that was just held on strike 1).
            val isDuplicateCachedOutlier = prev.strikeCount >= 1 &&
                prev.lastOutlierLat != null && prev.lastOutlierLon != null &&
                haversineMeters(prev.lastOutlierLat, prev.lastOutlierLon, bus.latitude, bus.longitude) < 5.0 &&
                prev.lastOutlierSourceName.equals(bus.sourceName, ignoreCase = true) &&
                (
                    (prev.lastPacketFetchedAtMillis > 0L && bus.fetchedAtMillis == prev.lastPacketFetchedAtMillis) ||
                        (bus.timestampSeconds > 0L && bus.timestampSeconds == prev.lastOutlierTimestampSeconds) ||
                        (nowMillis - prev.lastOutlierAtMillis) < 4_000L
                )
            if (isDuplicateCachedOutlier) {
                surviving.add(
                    bus.copy(
                        latitude = prev.lat,
                        longitude = prev.lon,
                        timestampSeconds = maxOf(prev.timestampSeconds, bus.timestampSeconds),
                    ),
                )
                continue
            }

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

            if (hasIndependentCorroboration && impliedKmh <= KINEMATIC_EXTREME_WARP_KMH) {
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
                continue
            }

            val sourceChanged = prev.sourceName.isNotEmpty() &&
                !prev.sourceName.equals(bus.sourceName, ignoreCase = true)
            val recentWindow = (nowMillis - prev.lastOutlierAtMillis) <= 90_000L
            val nextStrikes = if (recentWindow) prev.strikeCount + 1 else 1
            // Only instant-quarantine on a truly extreme single-source multi-km teleport (never on a
            // cross-source handoff or tunnel catch-up!)
            val isExtremeSoloWarp = !hasIndependentCorroboration &&
                !sourceChanged &&
                distM > 1_800.0 &&
                dtSec in 1L..15L &&
                impliedKmh > KINEMATIC_EXTREME_WARP_KMH

            if (nearPrevOutlier && !isExtremeSoloWarp && prev.strikeCount == 1) {
                // Coherent catch-up from temporary GPS blackhole -> accept smoothly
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
                continue
            }

            if (nextStrikes >= 2 || isExtremeSoloWarp) {
                val reason = "${distM.toInt()}m in ${dtSec}s (${impliedKmh.toInt()} km/h, strikes=$nextStrikes)"
                val backoffFactor = (nextStrikes - 1).coerceIn(1, 4)
                kinematicPoses[vid] = prev.copy(
                    strikeCount = nextStrikes,
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = bus.latitude,
                    lastOutlierLon = bus.longitude,
                    lastOutlierTimestampSeconds = bus.timestampSeconds,
                    lastOutlierSourceName = bus.sourceName,
                    quarantinedUntilMillis = nowMillis + KINEMATIC_QUARANTINE_MS * backoffFactor,
                    lastPacketFetchedAtMillis = bus.fetchedAtMillis,
                    calmConfirmCount = 0,
                )
                onDecision?.invoke(
                    PipelineBusDecision(
                        vehicleId = vid,
                        lineCode = bus.lineCode,
                        stage = "KINEMATIC",
                        action = "QUARANTINE",
                        reason = if (isExtremeSoloWarp) "extreme_solo_warp" else "kinematic_2_strikes",
                        detail = "$reason src=${compactSourceTag(bus.sourceName)} prevSrc=${compactSourceTag(prev.sourceName)}",
                    ),
                )
                onQuarantine?.invoke(bus, reason)
            } else {
                // First uncertain outlier: hold stable pose for 1 poll instead of teleporting or hiding prematurely
                onDecision?.invoke(
                    PipelineBusDecision(
                        vehicleId = vid,
                        lineCode = bus.lineCode,
                        stage = "KINEMATIC",
                        action = "HOLD",
                        reason = "hold_1tick_jump(${distM.toInt()}m/${dtSec}s=${impliedKmh.toInt()}kmh)",
                        detail = "src=${compactSourceTag(bus.sourceName)} prevSrc=${compactSourceTag(prev.sourceName)}",
                    ),
                )
                kinematicPoses[vid] = prev.copy(
                    strikeCount = nextStrikes,
                    lastOutlierAtMillis = nowMillis,
                    lastOutlierLat = bus.latitude,
                    lastOutlierLon = bus.longitude,
                    lastOutlierTimestampSeconds = bus.timestampSeconds,
                    lastOutlierSourceName = bus.sourceName,
                    lastPacketFetchedAtMillis = bus.fetchedAtMillis,
                )
                surviving.add(
                    bus.copy(
                        latitude = prev.lat,
                        longitude = prev.lon,
                        timestampSeconds = maxOf(prev.timestampSeconds, bus.timestampSeconds),
                    ),
                )
            }
        }

        // Every branch above may rebuild the pose: what is known about BusOne outlives them all
        for ((vid, gap) in busOneGaps) {
            val pose = kinematicPoses[vid] ?: continue
            if (pose.busOneGap != gap) kinematicPoses[vid] = pose.copy(busOneGap = gap)
        }

        if (kinematicPoses.size > 900) {
            val cutoff = nowMillis - KINEMATIC_POSE_TTL_MS
            kinematicPoses.entries.removeIf { it.value.observedAtMillis < cutoff }
        }
        return surviving
    }

    /**
     * Bridges single-poll GTFS-RT dropouts (up to [graceWindowMillis], default 55s) EXCLUSIVELY
     * for vehicles on [focusLine] that were recently confirmed live & non-stuck.
     *
     * Safety invariants:
     * - Retained, stuck (>= 2m stationary), stale (> 150s GPS age), depot, or already-holdover
     *   records NEVER receive or extend grace.
     * - If the vehicle does not return within [graceWindowMillis], it expires deterministically.
     */
    fun applyVerifiedDropoutGrace(
        freshVehicles: List<BusVehicle>,
        graceCache: MutableMap<String, GttVehicleMergeEngine.VerifiedBusGraceEntry>,
        focusLine: String?,
        nowMillis: Long,
        graceWindowMillis: Long = GttVehicleMergeEngine.VERIFIED_DROPOUT_GRACE_MS,
        quarantinedIds: Set<String> = emptySet(),
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
    ): List<BusVehicle> {
        val targetLine = focusLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val presentIds = HashSet<String>(freshVehicles.size * 2)

        for (bus in freshVehicles) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            if (cid.isEmpty()) continue
            presentIds.add(cid)

            if (cid in quarantinedIds) {
                graceCache.remove(cid)
                continue
            }

            val gpsAgeSec = bus.gpsAgeSeconds(nowMillis)
            val statSec = bus.stationarySinceMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
            val inDepot = GttFleetAnalyzer.resolveVehicleDepot(bus, nowMillis = nowMillis) != null
            val isEligibleLive = !bus.isMqttRetained &&
                !bus.isHoldover &&
                !inDepot &&
                (gpsAgeSec == null || gpsAgeSec <= 150L) &&
                (statSec == null || statSec < 120L) &&
                (bus.hasOfficialGtfsCorroboration() || bus.hasRecentPhysicalMovement(nowMillis, 120L))

            if (isEligibleLive) {
                graceCache[cid] = GttVehicleMergeEngine.VerifiedBusGraceEntry(bus = bus, confirmedAtMillis = nowMillis)
            } else {
                graceCache.remove(cid)
            }
        }

        // Prune expired or quarantined grace entries
        val expireCutoff = nowMillis - graceWindowMillis
        val iter = graceCache.entries.iterator()
        while (iter.hasNext()) {
            val (cid, entry) = iter.next()
            val expired = entry.confirmedAtMillis < expireCutoff
            val quarantined = cid in quarantinedIds
            if (expired || quarantined) {
                if (onDecision != null && targetLine != null &&
                    (entry.bus.lineCode.equals(targetLine, ignoreCase = true) ||
                        entry.bus.rawRouteId.equals(targetLine, ignoreCase = true)) &&
                    cid !in presentIds
                ) {
                    val missedSec = ((nowMillis - entry.confirmedAtMillis) / 1000L).coerceAtLeast(0L)
                    onDecision(
                        PipelineBusDecision(
                            vehicleId = cid,
                            lineCode = entry.bus.lineCode,
                            stage = "GRACE",
                            action = "GRACE_EXPIRED",
                            reason = if (quarantined) "quarantined_evict" else "dropout_grace_expired(${missedSec}s>${graceWindowMillis / 1000L}s)",
                            detail = "lastSrc=${compactSourceTag(entry.bus.sourceName)} lastPos=${ToBusDiagnosticsLog.formatCoordPair(entry.bus.latitude, entry.bus.longitude)}",
                        ),
                    )
                }
                iter.remove()
            }
        }

        if (targetLine == null || graceCache.isEmpty()) return freshVehicles

        val bridged = ArrayList<BusVehicle>(freshVehicles.size + 4)
        bridged.addAll(freshVehicles)
        for ((cid, entry) in graceCache) {
            if (cid in presentIds) continue
            val cachedBus = entry.bus
            if (!cachedBus.lineCode.equals(targetLine, ignoreCase = true) &&
                !cachedBus.rawRouteId.equals(targetLine, ignoreCase = true)
            ) {
                continue
            }
            val missedSec = ((nowMillis - entry.confirmedAtMillis) / 1000L).coerceAtLeast(0L)
            onDecision?.invoke(
                PipelineBusDecision(
                    vehicleId = cid,
                    lineCode = cachedBus.lineCode,
                    stage = "GRACE",
                    action = "GRACE_BRIDGE",
                    reason = "bridged_single_poll_dropout(${missedSec}s/${graceWindowMillis / 1000L}s)",
                    detail = "lastSrc=${compactSourceTag(cachedBus.sourceName)} pos=${ToBusDiagnosticsLog.formatCoordPair(cachedBus.latitude, cachedBus.longitude)}",
                ),
            )
            bridged.add(cachedBus.copy(isHoldover = true, fetchedAtMillis = nowMillis))
        }
        return bridged
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        val clampedA = a.coerceIn(0.0, 1.0)
        return r * 2.0 * atan2(sqrt(clampedA), sqrt(1.0 - clampedA))
    }

    fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }
}
