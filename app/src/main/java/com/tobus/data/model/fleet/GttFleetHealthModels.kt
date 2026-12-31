package com.tobus.data.model.fleet

import com.tobus.core.tr
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.shortTurinPlaceName



data class GttDepot(
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusMeters: Double,
    val polygon: List<GeoPoint> = emptyList(),
) {
    /** True ONLY when backed by a real, verified closed OpenStreetMap footprint polygon. */
    val hasVerifiedPolygon: Boolean
        get() = polygon.size >= 4
}

data class VehicleHealthAssessment(
    val depotName: String?,
    val isStaleGps: Boolean,
    val isStuck: Boolean,
    val isOffRoute: Boolean,
    val gpsAgeSeconds: Long?,
    val stationarySeconds: Long?,
    val isAtTerminus: Boolean = false,
    val terminusStopName: String? = null,
) {
    val isInDepot: Boolean
        get() = depotName != null

    val isInactiveOrSuspicious: Boolean
        get() = isInDepot || isStaleGps || isStuck || isOffRoute

    val isReliableLive: Boolean
        get() = !isInDepot && !isStaleGps && !isStuck && !isOffRoute

    /**
     * Controls the `!` warning badge directly on the map marker:
     * shown ONLY when a vehicle outside depots & termini is genuinely stuck without real movement
     * for >= 4 minutes (240s), or has a deeply stale GPS timestamp (>= 4 min) with no observed motion.
     * Actively moving buses and brief traffic-light stops (< 4 min) NEVER display `!`.
     */
    val showBlockedWarningOnMap: Boolean
        get() = !isInDepot && !isOffRoute && !isAtTerminus && (
            isStuck || (isStaleGps && (stationarySeconds == null || stationarySeconds >= GttFleetAnalyzer.STUCK_STATIONARY_SECONDS))
        )

    fun warningMessage(): String? {
        return when {
            depotName != null ->
                tr(
                    "Vettura al $depotName — in sosta o fuori servizio.",
                    "Vehicle at $depotName — parked or out of service.",
                )
            isStuck -> {
                val mins = ((stationarySeconds ?: GttFleetAnalyzer.STUCK_STATIONARY_SECONDS) / 60L).coerceAtLeast(4L)
                tr(
                    "Vettura ferma da ${mins} min senza movimento — il segnale potrebbe essere bloccato.",
                    "Stationary for ${mins} min without movement — GPS signal may be frozen.",
                )
            }
            isStaleGps && gpsAgeSeconds != null -> {
                val mins = (gpsAgeSeconds / 60L).coerceAtLeast(4L)
                tr(
                    "Segnale GPS vecchio ($mins min fa) — la posizione potrebbe non essere più reale.",
                    "Old GPS signal ($mins min ago) — position may no longer be current.",
                )
            }
            isOffRoute ->
                tr(
                    "Vettura fuori percorso — probabile rientro in deposito o deviazione.",
                    "Vehicle off-route — likely returning to depot or on detour.",
                )
            else -> null
        }
    }

    fun terminusMessage(): String? {
        if (!isAtTerminus || isInactiveOrSuspicious) return null
        val stopLabel = terminusStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
        return if (stopLabel != null) {
            tr(
                "Al capolinea ($stopLabel) — in attesa della prossima partenza.",
                "At terminus ($stopLabel) — waiting for next departure.",
            )
        } else {
            tr(
                "Al capolinea — in attesa della prossima partenza.",
                "At terminus — waiting for next departure.",
            )
        }
    }
}

data class VehicleSpatialStatus(
    val depotName: String?,
    val isOffRoute: Boolean,
    val isNearTerminus: Boolean = false,
    val distanceToTerminusMeters: Double = Double.POSITIVE_INFINITY,
    val terminusStopName: String? = null,
    val distToRouteMeters: Double? = null,
    val depotHasVerifiedPolygon: Boolean = false,
)


internal object GttFleetPhantomFilter {

    /**
     * True when the vehicle's ONLY GPS position feed is MaTO Live.
     * Non-GPS enrichers such as `TripUpdates` (schedule delay/next-stop) are strictly excluded so
     * a dead MaTO ghost carrying an old tripId can never masquerade as multi-source corroborated.
     */
    fun isMatoOnlySource(bus: BusVehicle): Boolean {
        val gpsSources = bus.gpsSourceNames()
        return if (gpsSources.isNotEmpty()) {
            gpsSources.all { it.equals("MaTO Live", ignoreCase = true) }
        } else {
            bus.sourceName.equals("MaTO Live", ignoreCase = true)
        }
    }

    /**
     * Explains why a MaTO-only vehicle is rejected as a confirmed phantom, or returns `null` if kept.
     * Single source of truth for both [isConfirmedMatoPhantomWithSpatial] and forensic diagnostics.
     */
    fun explainMatoPhantomWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? {
        if (bus.isMqttRetained && !bus.hasOfficialGtfsCorroboration()) {
            return "mato_retained_uncorroborated"
        }
        if (!isMatoOnlySource(bus)) return null
        if (spatial.depotName != null) return null

        val statSec = bus.stationarySinceMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        val gpsAgeSec = bus.gpsAgeSeconds(nowMillis)
        val hasMovedRecently = bus.hasRecentPhysicalMovement(nowMillis)
        val nearTerminus = hasKnownRoutePatterns && (
            spatial.isNearTerminus ||
                spatial.distanceToTerminusMeters <= GttFleetAnalyzer.TERMINUS_PHANTOM_GUARD_METERS
            )

        if (nearTerminus) {
            if (statSec != null && statSec >= GttFleetAnalyzer.TERMINUS_MAX_LAYOVER_SECONDS) {
                return "mato_terminus_over_30m(stat=${statSec}s)"
            }
            if (healthyOfficialGtfsOnline) {
                if (statSec != null && statSec >= GttFleetAnalyzer.TERMINUS_UNCORROBORATED_MAX_STATIONARY_SECONDS) {
                    return "mato_terminus_uncorroborated(stat=${statSec}s,officialOnline=true)"
                }
                if (gpsAgeSec != null && gpsAgeSec >= 180L && !hasMovedRecently) {
                    return "mato_terminus_stale_gps(age=${gpsAgeSec}s,officialOnline=true)"
                }
            }
            return null
        }

        if (!hasKnownRoutePatterns) {
            if (statSec != null && statSec >= GttFleetAnalyzer.TERMINUS_MAX_LAYOVER_SECONDS) {
                return "mato_no_route_over_30m(stat=${statSec}s)"
            }
            return null
        }

        if (bus.speedKmh != null && bus.speedKmh >= 5f && hasMovedRecently) return null
        if (statSec == null) return null
        val offRouteStationaryThreshold = if (bus.lastMovedAtMillis != null) {
            GttFleetAnalyzer.MATO_UNCORROBORATED_OFFROUTE_MOVED_STATIONARY_SECONDS
        } else {
            GttFleetAnalyzer.MATO_UNCORROBORATED_OFFROUTE_STATIONARY_SECONDS
        }
        if (healthyOfficialGtfsOnline &&
            spatial.isOffRoute &&
            statSec >= offRouteStationaryThreshold &&
            (bus.speedKmh == null || bus.speedKmh < 3f)
        ) {
            return "mato_offroute_uncorroborated(stat=${statSec}s,dRoute=${spatial.distToRouteMeters?.toInt() ?: -1}m,officialOnline=true)"
        }
        if (healthyOfficialGtfsOnline &&
            statSec >= GttFleetAnalyzer.MATO_UNCORROBORATED_MIDROUTE_STATIONARY_SECONDS &&
            (bus.speedKmh == null || bus.speedKmh < 3f)
        ) {
            return "mato_midroute_uncorroborated(stat=${statSec}s,spd=${bus.speedKmh?.toInt() ?: -1},officialOnline=true)"
        }
        if (statSec >= GttFleetAnalyzer.MATO_PHANTOM_STATIONARY_SECONDS) {
            return "mato_midroute_stationary_4m(stat=${statSec}s)"
        }
        return null
    }

    /**
     * Returns true when a MaTO-only vehicle is a confirmed phantom:
     * 1. Any uncorroborated MQTT RETAINED message (always hidden until corroborated or live-updated).
     * 2. At a terminus: hidden if stationary >= 2 min while healthy official GTFS-RT feeds
     *    (`GTT Ufficiale`/`BusOne Proxy`) are online and do NOT report it, or if GPS is stale >= 3 min.
     * 3. Mid-route (outside depots & termini): hidden after >= 4 min stationary (or >= 3 min stationary
     *    with zero speed when healthy official GTFS-RT feeds are online and don't see it).
     */
    fun isConfirmedMatoPhantomWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = explainMatoPhantomWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    ) != null

    fun isConfirmedMatoPhantom(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean {
        val hasPatterns = routePatterns.isNotEmpty()
        val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns, nowMillis)
        return isConfirmedMatoPhantomWithSpatial(
            bus = bus,
            spatial = spatial,
            hasKnownRoutePatterns = hasPatterns,
            nowMillis = nowMillis,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        )
    }

    fun filterOutConfirmedMatoPhantoms(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): List<BusVehicle> {
        if (vehicles.isEmpty()) return vehicles
        return vehicles.filterNot { bus ->
            isConfirmedMatoPhantom(bus, routePatterns, nowMillis, healthyOfficialGtfsOnline)
        }
    }

    /**
     * Explains why ANY vehicle (including corroborated GTFS-RT) is rejected as a dead/abandoned
     * ghost, or returns `null` if kept. Single source of truth for [isConfirmedDeadGhostWithSpatial].
     */
    fun explainDeadGhostWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? {
        if (bus.isMqttRetained && !bus.hasOfficialGtfsCorroboration()) {
            return "retained_uncorroborated"
        }
        if (spatial.depotName != null) return null

        val gpsAgeSec = bus.gpsAgeSeconds(nowMillis)
        val statSec = bus.stationarySinceMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        val hasMovedRecently = bus.hasRecentPhysicalMovement(nowMillis)

        // Universal 30-minute motionless ceiling (catches terminus overstays even before route loads)
        if (statSec != null && statSec >= GttFleetAnalyzer.TERMINUS_MAX_LAYOVER_SECONDS) {
            return "universal_stationary_over_30m(stat=${statSec}s)"
        }

        if (!hasKnownRoutePatterns) {
            // Conservative fallback when route geometry is not loaded yet: only drop extreme 15+ min dead GPS
            if (gpsAgeSec != null && gpsAgeSec >= 900L && !hasMovedRecently) {
                return "no_route_stale_gps_15m(age=${gpsAgeSec}s)"
            }
            return null
        }

        val nearTerminus = spatial.isNearTerminus ||
            spatial.distanceToTerminusMeters <= GttFleetAnalyzer.TERMINUS_PHANTOM_GUARD_METERS
        if (nearTerminus) {
            // Legitimate corroborated terminus layovers up to 30 min stay visible; drop deeply dead GPS (>= 15m)
            if (gpsAgeSec != null && gpsAgeSec >= 900L && !hasMovedRecently) {
                return "terminus_stale_gps_15m(age=${gpsAgeSec}s)"
            }
            if (healthyOfficialGtfsOnline && isMatoOnlySource(bus) &&
                statSec != null && statSec >= GttFleetAnalyzer.TERMINUS_UNCORROBORATED_MAX_STATIONARY_SECONDS
            ) {
                return "terminus_mato_uncorroborated(stat=${statSec}s)"
            }
            return null
        }

        // Mid-route vehicle (strictly outside depot & >160m from any terminus)
        if (gpsAgeSec != null && gpsAgeSec >= 600L && !hasMovedRecently) {
            return "midroute_stale_gps_10m(age=${gpsAgeSec}s)"
        }
        if (statSec == null || statSec < 420L) return null

        val hasStaleTimestamp = gpsAgeSec != null && gpsAgeSec >= 180L
        val reportedSpeed = bus.speedKmh
        val hasFreshLiveSpeed = !hasStaleTimestamp && reportedSpeed != null && reportedSpeed >= 3f
        // If speed is fresh and >=3 km/h, still catch buses physically frozen within anchor for >= 9 min
        if (hasFreshLiveSpeed && statSec < 540L) return null
        return when {
            hasStaleTimestamp -> "midroute_stationary_7m_stale(stat=${statSec}s,age=${gpsAgeSec}s)"
            statSec >= 480L -> "midroute_stationary_8m(stat=${statSec}s,spd=${reportedSpeed?.toInt() ?: -1})"
            else -> null
        }
    }

    /**
     * Returns true when ANY vehicle (including corroborated GTFS-RT) is provably dead/abandoned:
     * - Uncorroborated MQTT retained ghost -> always hidden.
     * - Terminus overstay: motionless at/near a terminus for > 30 minutes (1800s), OR stale GPS >= 15 min
     *   with no movement at terminus -> hidden. Legitimate corroborated layovers <= 30 min are preserved.
     * - Mid-route dead ghost: outside depots & termini, GPS stale >= 10 min with no recent movement, OR
     *   motionless >= 8 min (480s), OR motionless >= 7 min (420s) with stale GPS >= 3 min.
     */
    fun isConfirmedDeadGhostWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = explainDeadGhostWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    ) != null

    fun explainFilterVerdictWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? {
        return explainMatoPhantomWithSpatial(
            bus = bus,
            spatial = spatial,
            hasKnownRoutePatterns = hasKnownRoutePatterns,
            nowMillis = nowMillis,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        ) ?: explainDeadGhostWithSpatial(
            bus = bus,
            spatial = spatial,
            hasKnownRoutePatterns = hasKnownRoutePatterns,
            nowMillis = nowMillis,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        )
    }

    fun isConfirmedDeadGhost(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean {
        val hasPatterns = routePatterns.isNotEmpty()
        val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns, nowMillis)
        return isConfirmedDeadGhostWithSpatial(
            bus = bus,
            spatial = spatial,
            hasKnownRoutePatterns = hasPatterns,
            nowMillis = nowMillis,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        )
    }

    fun filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): GttFleetAnalyzer.FilteredFleetAudit {
        if (vehicles.isEmpty()) return GttFleetAnalyzer.FilteredFleetAudit(emptyList(), emptyList())
        val hasPatterns = routePatterns.isNotEmpty()
        val kept = ArrayList<BusVehicle>(vehicles.size)
        val dropped = ArrayList<Pair<BusVehicle, String>>()
        for (bus in vehicles) {
            val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns, nowMillis)
            val dropReason = explainFilterVerdictWithSpatial(
                bus = bus,
                spatial = spatial,
                hasKnownRoutePatterns = hasPatterns,
                nowMillis = nowMillis,
                healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
            )
            if (dropReason == null) {
                kept.add(bus)
            } else {
                dropped.add(bus to dropReason)
            }
        }
        return GttFleetAnalyzer.FilteredFleetAudit(kept = kept, dropped = dropped)
    }

    fun filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): List<BusVehicle> {
        return filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
            vehicles = vehicles,
            routePatterns = routePatterns,
            nowMillis = nowMillis,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        ).kept
    }
}
