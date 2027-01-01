package com.tobus.data.model.fleet

import com.tobus.core.haversineMeters
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import java.util.concurrent.ConcurrentHashMap

/**
 * Stateful, thread-safe hysteresis tracker for terminus layover stability.
 *
 * Once a vehicle is confirmed parked at a terminus (`isAtTerminus == true`), slow shuffles
 * inside the turnaround bay/loop (<= [GttFleetAnalyzer.TERMINUS_HYSTERESIS_HOLD_METERS] without
 * genuine driving speed >= 12 km/h) keep the vehicle calmly in terminus pause instead of
 * ping-ponging between Pause and Arrow every ~20 seconds.
 *
 * Safety invariants:
 * - Scoped by `(vehicleId, lineCode)` and original terminus entry anchor (<= 260m).
 * - Expires automatically after 5 minutes without updates.
 * - Immediately releases on genuine departure (>= 12 km/h while moving, > 115m with motion,
 *   leaving the terminus ring, depot entry, off-route, or stale GPS).
 */
class TerminusHysteresisTracker {

    private data class HeldTerminusEntry(
        val lineCode: String,
        val anchorLat: Double,
        val anchorLon: Double,
        val lastSeenAtMillis: Long,
    )

    private val entries = ConcurrentHashMap<String, HeldTerminusEntry>()

    fun isHeldAtTerminus(
        bus: BusVehicle,
        nowMillis: Long,
    ): Boolean {
        val key = bus.vehicleId.trim()
        if (key.isEmpty()) return false
        val entry = entries[key] ?: return false
        if (!entry.lineCode.equals(bus.lineCode.trim(), ignoreCase = true)) return false
        if (nowMillis - entry.lastSeenAtMillis > TERMINUS_HYSTERESIS_EXPIRY_MS) return false
        val distFromAnchor = haversineMeters(
            bus.latitude,
            bus.longitude,
            entry.anchorLat,
            entry.anchorLon,
        )
        return distFromAnchor <= TERMINUS_HYSTERESIS_ANCHOR_MAX_METERS
    }

    fun updateAndAssess(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        nowMillis: Long,
    ): VehicleHealthAssessment {
        val key = bus.vehicleId.trim()
        val wasAtTerminus = isHeldAtTerminus(bus, nowMillis)
        val health = GttFleetAnalyzer.assessWithSpatial(
            bus = bus,
            spatial = spatial,
            nowMillis = nowMillis,
            wasAtTerminus = wasAtTerminus,
        )
        if (key.isNotEmpty()) {
            if (health.isAtTerminus) {
                val existing = entries[key]
                val preserveAnchor = existing != null &&
                    existing.lineCode.equals(bus.lineCode.trim(), ignoreCase = true) &&
                    haversineMeters(
                        bus.latitude,
                        bus.longitude,
                        existing.anchorLat,
                        existing.anchorLon,
                    ) <= TERMINUS_HYSTERESIS_ANCHOR_MAX_METERS
                val anchorLat = if (preserveAnchor && existing != null) existing.anchorLat else bus.latitude
                val anchorLon = if (preserveAnchor && existing != null) existing.anchorLon else bus.longitude
                entries[key] = HeldTerminusEntry(
                    lineCode = bus.lineCode.trim(),
                    anchorLat = anchorLat,
                    anchorLon = anchorLon,
                    lastSeenAtMillis = nowMillis,
                )
            } else {
                entries.remove(key)
            }
        }
        return health
    }

    fun updateFleet(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
    ): Set<String> {
        pruneExpired(nowMillis)
        if (routePatterns.isEmpty()) {
            return emptySet()
        }
        val heldIds = LinkedHashSet<String>()
        for (bus in vehicles) {
            val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns, nowMillis)
            val health = updateAndAssess(bus, spatial, nowMillis)
            if (health.isAtTerminus) {
                heldIds.add(bus.vehicleId)
            }
        }
        return heldIds
    }

    fun pruneExpired(nowMillis: Long) {
        val cutoff = nowMillis - TERMINUS_HYSTERESIS_EXPIRY_MS
        entries.entries.removeIf { it.value.lastSeenAtMillis < cutoff }
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        internal const val TERMINUS_HYSTERESIS_EXPIRY_MS = 5L * 60L * 1000L
        internal const val TERMINUS_HYSTERESIS_ANCHOR_MAX_METERS = 260.0
    }
}
