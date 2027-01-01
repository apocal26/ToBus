// Verified single-poll dropout grace window bridging for focus-line vehicles.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle

internal object GttVehicleDropoutGrace {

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
            val cid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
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
}
