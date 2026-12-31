package com.tobus.data.model.detours

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint

/**
 * Takes a drawn detour away as soon as a vehicle is seen driving the stretch it leaves out.
 *
 * The published file is made a few times a day and GTT often withdraws its notice hours late, or never: in between, people would be sent
 * to a stop nobody serves any more. The positions already on the phone say it at once. Tried on the recordings of 27-29/12/2026: never
 * triggered in three days on line 68+, really detoured; on line 42 it did at 11:10 on the Monday the works ended, on STAR 1 at 18:32 with
 * works until 18. If it is wrong nothing serious happens: GTT's notice stays, as without the drawing.
 */
class DetoursDrivenNoMore {
    private data class Seen(val epochSeconds: Long, val alongMeters: Double)

    private val lastSeen = HashMap<Pair<String, String>, Seen>()
    private val backSince = HashMap<String, Long>()

    /** [detours] without those that one of [vehicles] has just contradicted; they come back if a later file still sees them driven. */
    @Synchronized
    fun without(detours: List<DrawnDetour>, vehicles: List<BusVehicle>): List<DrawnDetour> {
        if (detours.isEmpty()) return detours
        for (detour in detours) {
            if (detour.replaced.size < 2) continue
            for (bus in vehicles) {
                if (!bus.lineCode.equals(detour.lineCode, ignoreCase = true)) continue
                if (bus.directionId != null && bus.directionId != detour.directionId) continue
                look(detour, bus)
            }
        }
        return detours.filter { (backSince[it.id] ?: 0L) <= it.seenEpochSeconds }
    }

    private fun look(detour: DrawnDetour, bus: BusVehicle) {
        val place = GeoPoint(bus.latitude, bus.longitude)
        val (along, away) = DrawnDetours.alongAndAway(place, detour.replaced)
        if (away > ON_ROUTE_METERS || DrawnDetours.alongAndAway(place, detour.path).second < OFF_DETOUR_METERS) return
        val key = detour.id to bus.vehicleId
        val before = lastSeen[key]
        if (before != null && bus.timestampSeconds <= before.epochSeconds) return
        lastSeen[key] = Seen(bus.timestampSeconds, along)
        // Two positions, going forward: one alone may be a poor signal, or a vehicle of the other direction, or one crossing the road
        if (before != null && bus.timestampSeconds - before.epochSeconds <= MAX_GAP_SECONDS && along - before.alongMeters >= FORWARD_METERS) {
            backSince[detour.id] = maxOf(backSince[detour.id] ?: 0L, bus.timestampSeconds)
        }
    }

    private companion object {
        const val ON_ROUTE_METERS = 20.0
        const val OFF_DETOUR_METERS = 60.0
        const val FORWARD_METERS = 80.0
        const val MAX_GAP_SECONDS = 300L
    }
}
