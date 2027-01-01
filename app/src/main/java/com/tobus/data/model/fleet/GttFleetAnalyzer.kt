package com.tobus.data.model.fleet

import com.tobus.core.haversineMeters
import com.tobus.core.GttIdentifiers
import com.tobus.core.tr
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.formatTurinLabel
import com.tobus.core.isTurinTramLine
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turin GTT domain intelligence:
 * - Real geofences for all major GTT bus & tram depots in Turin
 * - Terminus layover detection (cleanly separated from depot & mid-route stalls, capped at 30 min)
 * - Movement-first stale GPS & 4-minute stuck detection (moving buses never get false `!` badges)
 * - Unified ghost & retained-phantom elimination shared identically across Map, Stops, and Widgets
 * - Off-route check against active line geometry
 * - Real Turin GTT fleet series vehicle type decoder (electric BYD/Iveco, articulated, trams)
 */
object GttFleetAnalyzer {

    internal const val STALE_GPS_SECONDS = 240L
    internal const val STUCK_STATIONARY_SECONDS = 240L
    private const val TERMINUS_STALE_GPS_SECONDS = 360L
    internal const val TERMINUS_MAX_LAYOVER_SECONDS = 30L * 60L
    internal const val TERMINUS_UNCORROBORATED_MAX_STATIONARY_SECONDS = 120L
    internal const val MATO_PHANTOM_STATIONARY_SECONDS = 240L
    internal const val MATO_UNCORROBORATED_MIDROUTE_STATIONARY_SECONDS = 120L
    internal const val MATO_UNCORROBORATED_OFFROUTE_STATIONARY_SECONDS = 60L
    internal const val MATO_UNCORROBORATED_OFFROUTE_MOVED_STATIONARY_SECONDS = 105L
    private const val OFF_ROUTE_METERS = 500.0
    private const val TERMINUS_NEAR_METERS = 125.0
    private const val TERMINUS_ONROUTE_LOOP_METERS = 190.0
    internal const val TERMINUS_PHANTOM_GUARD_METERS = 190.0
    internal const val TERMINUS_CORE_BAY_METERS = 35.0
    private const val TERMINUS_BAY_METERS = 65.0
    internal const val TERMINUS_HYSTERESIS_HOLD_METERS = 115.0
    private const val TERMINUS_STATIONARY_SECONDS = 20L
    private const val TERMINUS_OUTER_LOOP_STATIONARY_SECONDS = 40L
    private const val TERMINUS_ACTIVE_MOTION_WINDOW_SECONDS = 30L

    internal const val DEPOT_POLYGON_EDGE_MARGIN_METERS = 0.0
    private const val DEPOT_BORDER_STREET_BUFFER_METERS = 28.0
    private const val DEPOT_BORDER_ROUTE_CORRIDOR_METERS = 45.0
    private const val DEPOT_BORDER_MAX_STATIONARY_SECONDS = 180L

    /**
     * Verified fallback seed coordinates for Turin's active GTT bus & tram depots.
     * Used ONLY for geofence fallback before real OSM polygons load from disk/Overpass —
     * NEVER rendered as guessed circles on the map (see [GttDepot.hasVerifiedPolygon]).
     */
    val DEFAULT_TURIN_DEPOTS: List<GttDepot> = listOf(
        GttDepot("Deposito Gerbido", 45.0393, 7.5882, 200.0),    // Via Paolo Gorini 26
        GttDepot("Deposito San Paolo", 45.063392, 7.634581, 105.0),  // Corso Trapani 154 / Via Monginevro
        GttDepot("Deposito Venaria", 45.116444, 7.651136, 181.0), // Via Gaetano Amati / Strada Venaria
        GttDepot("Deposito Tortona", 45.073301, 7.704282, 105.0),    // Corso Tortona 53/55
        GttDepot("Deposito Nizza", 45.042111, 7.669171, 95.0),       // Corso Bramante 68
        GttDepot("Deposito Novara", 45.0807, 7.6990, 95.0),      // Corso Novara 122
        GttDepot("Deposito Fiochetto", 45.0761, 7.6891, 70.0),   // Via Fiochetto 23
    )

    @Volatile
    private var resolvedDepots: List<GttDepot> = DEFAULT_TURIN_DEPOTS

    /**
     * Active Turin GTT depots: starts with conservative verified fallback seeds and upgrades
     * automatically to exact OpenStreetMap compound polygons once hydrated.
     */
    val TURIN_DEPOTS: List<GttDepot>
        get() = resolvedDepots

    /**
     * Upgrades active depot geofences with verified real OSM polygons fetched from Overpass/cache.
     * Canonical depots matched by name are upgraded in-place to their exact OSM polygon & centroid;
     * any unmatched canonical depot retains its tight fallback seed (without `hasVerifiedPolygon`),
     * and any extra verified OSM GTT depot (e.g. Sassi) is appended.
     */
    fun updateResolvedDepots(osmDepots: List<GttDepot>) {
        val verified = osmDepots.filter { it.hasVerifiedPolygon }
        if (verified.isEmpty()) return
        val byKey = LinkedHashMap<String, GttDepot>(verified.size)
        for (depot in verified) {
            byKey[depot.name.trim().lowercase()] = depot
        }
        val merged = ArrayList<GttDepot>(DEFAULT_TURIN_DEPOTS.size + verified.size)
        val consumedKeys = HashSet<String>()
        for (seed in DEFAULT_TURIN_DEPOTS) {
            val key = seed.name.trim().lowercase()
            val osm = byKey[key]
            if (osm != null) {
                merged.add(osm)
                consumedKeys.add(key)
            } else {
                merged.add(seed)
            }
        }
        for ((key, extra) in byKey) {
            if (key !in consumedKeys) {
                merged.add(extra)
            }
        }
        resolvedDepots = merged
    }

    internal fun resetDepotsToDefault() {
        resolvedDepots = DEFAULT_TURIN_DEPOTS
    }

    internal fun resetDepotsForTest() = resetDepotsToDefault()

    fun assessSpatial(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long = maxOf(bus.fetchedAtMillis, bus.timestampSeconds * 1000L),
    ): VehicleSpatialStatus {
        val minRouteDist = if (routePatterns.isNotEmpty()) {
            GttFleetGeometry.minDistanceToRouteMeters(bus.latitude, bus.longitude, routePatterns)
        } else {
            null
        }
        val depot = resolveVehicleDepot(
            bus = bus,
            minRouteDistMeters = minRouteDist,
            nowMillis = nowMillis,
        )
        val isOffRoute = depot == null && minRouteDist != null && minRouteDist > OFF_ROUTE_METERS
        var bestTerminusDist = Double.POSITIVE_INFINITY
        var bestTerminusName: String? = null
        if (depot == null && !isOffRoute && routePatterns.isNotEmpty()) {
            for (pattern in routePatterns) {
                val firstStop = pattern.stops.firstOrNull()
                val lastStop = pattern.stops.lastOrNull()
                if (firstStop != null) {
                    val d = haversineMeters(bus.latitude, bus.longitude, firstStop.lat, firstStop.lon)
                    if (d < bestTerminusDist) {
                        bestTerminusDist = d
                        bestTerminusName = firstStop.name
                    }
                } else {
                    pattern.points.firstOrNull()?.let { pt ->
                        val d = haversineMeters(bus.latitude, bus.longitude, pt.lat, pt.lon)
                        if (d < bestTerminusDist) {
                            bestTerminusDist = d
                            bestTerminusName = null
                        }
                    }
                }
                if (lastStop != null) {
                    val d = haversineMeters(bus.latitude, bus.longitude, lastStop.lat, lastStop.lon)
                    if (d < bestTerminusDist) {
                        bestTerminusDist = d
                        bestTerminusName = lastStop.name
                    }
                } else {
                    pattern.points.lastOrNull()?.let { pt ->
                        val d = haversineMeters(bus.latitude, bus.longitude, pt.lat, pt.lon)
                        if (d < bestTerminusDist) {
                            bestTerminusDist = d
                            bestTerminusName = null
                        }
                    }
                }
            }
        }
        val effectiveTerminusRadius = if (minRouteDist != null && minRouteDist <= 45.0) {
            TERMINUS_ONROUTE_LOOP_METERS
        } else {
            TERMINUS_NEAR_METERS
        }
        val isNearTerminus = bestTerminusDist <= effectiveTerminusRadius
        return VehicleSpatialStatus(
            depotName = depot?.name,
            isOffRoute = isOffRoute,
            isNearTerminus = isNearTerminus,
            distanceToTerminusMeters = bestTerminusDist,
            terminusStopName = if (isNearTerminus) bestTerminusName?.let(::formatTurinLabel) else null,
            distToRouteMeters = minRouteDist,
            depotHasVerifiedPolygon = depot?.hasVerifiedPolygon == true,
        )
    }

    fun assessWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        nowMillis: Long,
        wasAtTerminus: Boolean = false,
    ): VehicleHealthAssessment {
        val ageSec = bus.gpsAgeSeconds(nowMillis)
        val statSec = bus.stationarySinceMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        val hasMovedRecently = bus.hasRecentPhysicalMovement(nowMillis, STUCK_STATIONARY_SECONDS)
        val staleThreshold = if (spatial.isNearTerminus) TERMINUS_STALE_GPS_SECONDS else STALE_GPS_SECONDS
        // Real physical movement always defeats a lagged feed timestamp: an actively moving bus
        // never triggers stale/blocked warnings just because GTT's protobuf timestamp lags behind.
        val isStale = ageSec != null && ageSec >= staleThreshold && !hasMovedRecently
        val inCoreTerminusBay = spatial.distanceToTerminusMeters <= TERMINUS_CORE_BAY_METERS
        val inTerminusBay = spatial.distanceToTerminusMeters <= TERMINUS_BAY_METERS
        val requiredTerminusStationarySec = if (spatial.distanceToTerminusMeters > TERMINUS_NEAR_METERS) {
            TERMINUS_OUTER_LOOP_STATIONARY_SECONDS
        } else {
            TERMINUS_STATIONARY_SECONDS
        }
        // Check raw displacement timestamp directly because TransitModels.hasRecentPhysicalMovement
        // returns false as soon as stationarySinceMillis is set (1–6s after departing into the loop).
        val rawMovedAgoSec = bus.lastMovedAtMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        // A bus physically stationary for >= requiredTerminusStationarySec cannot genuinely travel
        // at >= 12 km/h (>= 67m in 20s): treat such onboard speedKmh as stale/frozen sensor telemetry.
        val isPhysicallyStationaryAtTerminus = statSec != null &&
            statSec >= requiredTerminusStationarySec &&
            (rawMovedAgoSec == null || rawMovedAgoSec >= requiredTerminusStationarySec)
        val isMovingFast = bus.speedKmh != null &&
            bus.speedKmh >= 12f &&
            !isPhysicallyStationaryAtTerminus
        // When a vehicle was ALREADY confirmed parked at this terminus, keep it calmly in pause
        // during slow shuffles inside the turnaround bay/loop (<= 115m without >= 12 km/h driving speed).
        val inTerminusHysteresisZone = wasAtTerminus &&
            spatial.distanceToTerminusMeters <= TERMINUS_HYSTERESIS_HOLD_METERS
        val isActivelyDepartingTerminus = !inCoreTerminusBay &&
            !inTerminusHysteresisZone &&
            rawMovedAgoSec != null &&
            rawMovedAgoSec < TERMINUS_ACTIVE_MOTION_WINDOW_SECONDS &&
            (statSec == null || statSec < requiredTerminusStationarySec)
        val isAtTerminus = spatial.depotName == null &&
            !spatial.isOffRoute &&
            !isStale &&
            spatial.isNearTerminus &&
            !isMovingFast &&
            !isActivelyDepartingTerminus &&
            (
                inCoreTerminusBay ||
                    inTerminusHysteresisZone ||
                    (inTerminusBay && (bus.speedKmh == null || bus.speedKmh < 8f || statSec != null || bus.bearing == null)) ||
                    (statSec != null && statSec >= requiredTerminusStationarySec)
                )
        // Genuinely stuck ONLY outside depots & termini after >= 4 minutes (240s) without real motion.
        val isStuck = spatial.depotName == null &&
            !spatial.isNearTerminus &&
            statSec != null &&
            statSec >= STUCK_STATIONARY_SECONDS

        return VehicleHealthAssessment(
            depotName = spatial.depotName,
            isStaleGps = isStale,
            isStuck = isStuck,
            isOffRoute = spatial.isOffRoute,
            gpsAgeSeconds = ageSec,
            stationarySeconds = statSec,
            isAtTerminus = isAtTerminus,
            terminusStopName = if (isAtTerminus) spatial.terminusStopName else null,
        )
    }

    fun assess(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        wasAtTerminus: Boolean = false,
    ): VehicleHealthAssessment {
        return assessWithSpatial(
            bus = bus,
            spatial = assessSpatial(bus, routePatterns, nowMillis),
            nowMillis = nowMillis,
            wasAtTerminus = wasAtTerminus,
        )
    }

    /**
     * Resolves the departing terminus stop (the first stop of a route pattern) near a bus
     * sitting at a terminus. Prefers [resolvedDirectionId] when its starting terminus is within
     * [TERMINUS_ONROUTE_LOOP_METERS], otherwise falls back to the nearest starting terminus
     * (commonly the reverse direction when a bus finishes its trip and prepares to turn around).
     */
    fun findDepartingTerminusStop(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        resolvedDirectionId: Int? = null,
    ): TransitStop? {
        if (routePatterns.isEmpty()) return null
        var preferredStop: TransitStop? = null
        var preferredDist = Double.MAX_VALUE
        var nearestStop: TransitStop? = null
        var nearestDist = Double.MAX_VALUE

        for (pattern in routePatterns) {
            val startStop = pattern.stops.firstOrNull() ?: continue
            val d = haversineMeters(bus.latitude, bus.longitude, startStop.lat, startStop.lon)
            if (d > TERMINUS_ONROUTE_LOOP_METERS) continue
            if (resolvedDirectionId != null && pattern.directionId == resolvedDirectionId && d < preferredDist) {
                preferredDist = d
                preferredStop = startStop
            }
            if (d < nearestDist) {
                nearestDist = d
                nearestStop = startStop
            }
        }
        return preferredStop ?: nearestStop
    }

    /**
     * Returns true when another active bus of the same line has already pulled out from
     * [departingStop] and is currently travelling outbound along the departing branch
     * (roughly 150m..1800m down-route, i.e. ~0.5-5 min after departure).
     *
     * Used to guard generic terminus schedule overdue grace so a second bus waiting behind
     * an already-departed run does not falsely claim the departed run's past slot.
     */
    fun hasOtherBusRecentlyDepartedFromTerminus(
        bus: BusVehicle,
        departingStop: TransitStop,
        fleetVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
    ): Boolean {
        if (fleetVehicles.isEmpty() || routePatterns.isEmpty()) return false
        val targetStopId = departingStop.stopId.trim()
        val targetStopCode = departingStop.stopCode.trim()
        val outboundPatterns = routePatterns.filter { pat ->
            if (pat.points.size < 2) return@filter false
            val firstStop = pat.stops.firstOrNull() ?: return@filter false
            (targetStopId.isNotEmpty() && firstStop.stopId.trim().equals(targetStopId, ignoreCase = true)) ||
                (targetStopCode.isNotEmpty() && firstStop.stopCode.trim().equals(targetStopCode, ignoreCase = true)) ||
                haversineMeters(departingStop.lat, departingStop.lon, firstStop.lat, firstStop.lon) <= 45.0
        }
        if (outboundPatterns.isEmpty()) return false

        val targetLine = bus.lineCode.trim()
        val targetVehId = bus.vehicleId.trim()
        for (other in fleetVehicles) {
            if (other.vehicleId.trim().equals(targetVehId, ignoreCase = true)) continue
            if (!other.lineCode.trim().equals(targetLine, ignoreCase = true)) continue

            val spatial = assessSpatial(other, routePatterns, nowMillis)
            val health = assessWithSpatial(other, spatial, nowMillis)
            if (health.isInDepot ||
                health.isStaleGps ||
                health.isOffRoute ||
                health.isAtTerminus ||
                health.isStuck ||
                isConfirmedMatoPhantomWithSpatial(other, spatial, true, nowMillis)
            ) {
                continue
            }

            val otherDir = resolveDirectionId(other, routePatterns)
            for (pattern in outboundPatterns) {
                if (otherDir != null && otherDir != pattern.directionId) continue
                val proj = projectAlongPolyline(other.latitude, other.longitude, pattern.points) ?: continue
                if (proj.perpMeters > 120.0) continue
                // Keep window to 150m..950m (~0.5-3 min after pull-out) so high-frequency lines
                // (e.g. Line 4 every 4-5 min) do not suppress overdue grace due to a previous run.
                if (proj.alongMeters !in 150.0..950.0) continue

                val bearing = other.bearing
                if (bearing != null) {
                    val maxAngle = if (otherDir == pattern.directionId) 105.0 else 65.0
                    if (GttFleetGeometry.angleDiffDeg(bearing.toDouble(), proj.tangentBearingDeg) > maxAngle) continue
                } else if (otherDir != pattern.directionId) {
                    // Without confirmed direction OR outbound bearing, don't mistake an inbound bus on a 2-way road
                    continue
                }
                return true
            }
        }
        return false
    }

    fun isMatoOnlySource(bus: BusVehicle): Boolean =
        GttFleetPhantomFilter.isMatoOnlySource(bus)

    fun explainMatoPhantomWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? = GttFleetPhantomFilter.explainMatoPhantomWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun isConfirmedMatoPhantomWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = GttFleetPhantomFilter.isConfirmedMatoPhantomWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun isConfirmedMatoPhantom(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = GttFleetPhantomFilter.isConfirmedMatoPhantom(
        bus = bus,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun filterOutConfirmedMatoPhantoms(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): List<BusVehicle> = GttFleetPhantomFilter.filterOutConfirmedMatoPhantoms(
        vehicles = vehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun explainDeadGhostWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? = GttFleetPhantomFilter.explainDeadGhostWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun isConfirmedDeadGhostWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = GttFleetPhantomFilter.isConfirmedDeadGhostWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun explainFilterVerdictWithSpatial(
        bus: BusVehicle,
        spatial: VehicleSpatialStatus,
        hasKnownRoutePatterns: Boolean,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): String? = GttFleetPhantomFilter.explainFilterVerdictWithSpatial(
        bus = bus,
        spatial = spatial,
        hasKnownRoutePatterns = hasKnownRoutePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun isConfirmedDeadGhost(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): Boolean = GttFleetPhantomFilter.isConfirmedDeadGhost(
        bus = bus,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    data class FilteredFleetAudit(
        val kept: List<BusVehicle>,
        val dropped: List<Pair<BusVehicle, String>>,
    )

    fun filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): FilteredFleetAudit = GttFleetPhantomFilter.filterOutConfirmedPhantomsAndDeadGhostsWithAudit(
        vehicles = vehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    fun filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        healthyOfficialGtfsOnline: Boolean = false,
    ): List<BusVehicle> = GttFleetPhantomFilter.filterOutConfirmedPhantomsAndDeadGhosts(
        vehicles = vehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
    )

    /**
     * Determines whether [bus] is genuinely parked/out-of-service inside a GTT depot, while
     * never false-flagging an active line vehicle that is travelling along a street bordering
     * a depot wall (e.g. Line 15/64 on Via Monginevro or Line 2/15/22/68 on Corso Trapani beside
     * Deposito San Paolo, Corso Tortona beside Deposito Tortona, Corso Bramante beside Deposito Nizza).
     *
     * A vehicle matching a depot footprint is exempted as active street service when ANY of:
     * 1. It has confirmed recent physical displacement (`hasRecentPhysicalMovement(nowMillis, 120L)`), OR
     * 2. It is on its active route polyline (`minRouteDistMeters <= 45m`) and has not been parked
     *    motionless for >= 3 minutes (`stationarySeconds == null || stationarySeconds < 180s`), OR
     * 3. Its GPS coordinate lies within the outer perimeter zone of the depot (<= 28m from the
     *    OSM polygon wall, or outer 45% of a fallback seed circle) while reporting active cruising
     *    speed (`speedKmh >= 5 km/h`) and not stationary (`stationarySeconds == null || stationarySeconds < 120s`).
     */
    fun resolveVehicleDepot(
        bus: BusVehicle,
        minRouteDistMeters: Double? = null,
        nowMillis: Long = maxOf(bus.fetchedAtMillis, bus.timestampSeconds * 1000L),
    ): GttDepot? {
        val depot = findDepot(bus.latitude, bus.longitude) ?: return null
        val statSec = bus.stationarySinceMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }

        // 1. Confirmed physical movement across observations always proves active service
        if (bus.hasRecentPhysicalMovement(nowMillis, 120L)) {
            return null
        }
        val movedAgoSec = bus.lastMovedAtMillis?.let { ((nowMillis - it) / 1000L).coerceAtLeast(0L) }
        if (movedAgoSec != null && movedAgoSec <= 90L && (statSec == null || statSec < 75L)) {
            return null
        }

        // 2. Vehicle is on its active route corridor bordering the depot and not parked long-term
        if (minRouteDistMeters != null &&
            minRouteDistMeters <= DEPOT_BORDER_ROUTE_CORRIDOR_METERS &&
            (statSec == null || statSec < DEPOT_BORDER_MAX_STATIONARY_SECONDS)
        ) {
            return null
        }

        // 3. Near the outer perimeter wall (urban GPS multipath while driving along the bordering street)
        val isNearDepotPerimeter = if (depot.hasVerifiedPolygon) {
            GttFleetGeometry.minDistanceToPolygonEdgesMeters(bus.latitude, bus.longitude, depot.polygon) <= DEPOT_BORDER_STREET_BUFFER_METERS
        } else {
            haversineMeters(bus.latitude, bus.longitude, depot.lat, depot.lon) >= depot.radiusMeters * 0.55
        }
        val speed = bus.speedKmh
        if (isNearDepotPerimeter &&
            speed != null &&
            speed >= 5f &&
            (statSec == null || statSec < 120L)
        ) {
            return null
        }

        return depot
    }

    fun findDepot(lat: Double, lon: Double): GttDepot? {
        for (depot in resolvedDepots) {
            if (depot.hasVerifiedPolygon) {
                // O(1) bounding-circle reject before exact ray-casting Point-in-Polygon
                if (haversineMeters(lat, lon, depot.lat, depot.lon) >
                    depot.radiusMeters + DEPOT_POLYGON_EDGE_MARGIN_METERS
                ) {
                    continue
                }
                if (GttFleetGeometry.isPointInOrNearPolygon(lat, lon, depot.polygon, DEPOT_POLYGON_EDGE_MARGIN_METERS)) {
                    return depot
                }
            } else {
                if (haversineMeters(lat, lon, depot.lat, depot.lon) <= depot.radiusMeters) {
                    return depot
                }
            }
        }
        return null
    }

    data class PolylineProjection(
        val alongMeters: Double,
        val perpMeters: Double,
        val tangentBearingDeg: Double,
        val totalLengthMeters: Double,
        /** Signed distance from the path: positive on the right of the direction of travel. */
        val rightOffsetMeters: Double = 0.0,
    )

    data class BusStopApproach(
        val bus: BusVehicle,
        val remainingMeters: Double,
        val intermediateStops: Int,
        val estimatedEtaSeconds: Long,
        val alreadyPassed: Boolean,
        val isTrafficPaused: Boolean = false,
        /**
         * The same with fast running between distant stops. [estimatedEtaSeconds] is right in the city and twice GTT's own
         * running time on suburban lines; an express in city traffic is the opposite case, so neither holds everywhere.
         * A time of the board between the two agrees with this vehicle.
         */
        val fastestEtaSeconds: Long = estimatedEtaSeconds,
        /** Average metres from one stop to the next on the way to the target stop; null when the stops are not known. */
        val averageStopGapMeters: Double? = null,
    ) {
        /** Seconds between [boardEtaSeconds] and the nearest time at which this vehicle can be there; 0 when they agree. */
        fun gapSeconds(boardEtaSeconds: Long): Long =
            maxOf(0L, fastestEtaSeconds - boardEtaSeconds, boardEtaSeconds - maxOf(estimatedEtaSeconds, fastestEtaSeconds))
    }

    fun resolveDirectionId(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        previousDirectionId: Int? = null,
    ): Int? = GttFleetRouteMatcher.resolveDirectionId(
        bus = bus,
        routePatterns = routePatterns,
        previousDirectionId = previousDirectionId,
    )

    fun resolveDisplayBearing(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        resolvedDirectionId: Int?,
        rawBearing: Float? = bus.bearing,
    ): Float? = GttFleetRouteMatcher.resolveDisplayBearing(
        bus = bus,
        routePatterns = routePatterns,
        resolvedDirectionId = resolvedDirectionId,
        rawBearing = rawBearing,
    )

    fun findCurrentStop(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        resolvedDirectionId: Int? = null,
    ): TransitStop? = GttFleetRouteMatcher.findCurrentStop(
        bus = bus,
        routePatterns = routePatterns,
        resolvedDirectionId = resolvedDirectionId,
    )

    fun projectAlongPolyline(
        lat: Double,
        lon: Double,
        points: List<GeoPoint>,
    ): PolylineProjection? = GttFleetRouteMatcher.projectAlongPolyline(
        lat = lat,
        lon = lon,
        points = points,
    )

    fun estimateBusApproachToStop(
        bus: BusVehicle,
        stop: TransitStop,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        allowTrafficPaused: Boolean = false,
        isLockedTrack: Boolean = false,
        requireDepartedFromOrigin: Boolean = false,
    ): BusStopApproach? = GttFleetRouteMatcher.estimateBusApproachToStop(
        bus = bus,
        stop = stop,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
        allowTrafficPaused = allowTrafficPaused,
        isLockedTrack = isLockedTrack,
        requireDepartedFromOrigin = requireDepartedFromOrigin,
    )

    /**
     * Detects when live, active, non-depot buses on the tracked line clearly disagree with the
     * currently cached [routePatterns] (e.g., holiday/weekday branch switch like Ponte
     * dell'Immacolata, morning market detour, or stale widget-cached variant).
     *
     * Returns a compact diagnostic reason string when a mismatch is detected, or `null` when
     * cached patterns match live vehicles cleanly.
     */
    fun detectCachedRouteMismatch(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        if (vehicles.isEmpty() || routePatterns.isEmpty()) return null
        val validPatterns = routePatterns.filter { it.segments.any { seg -> seg.size >= 2 } }
        if (validPatterns.isEmpty()) return null
        // Overpass fallback uses arbitrary 0/1 direction IDs, so only run overall off-route checks on OSM.
        val isOsmFallback = validPatterns.all { it.id.startsWith("osm_", ignoreCase = true) }
        val dir0Patterns = validPatterns.filter { it.directionId == 0 }
        val dir1Patterns = validPatterns.filter { it.directionId == 1 }
        val hasCanonicalBothDirections = !isOsmFallback && dir0Patterns.isNotEmpty() && dir1Patterns.isNotEmpty()

        for (bus in vehicles) {
            if (bus.isMqttRetained || bus.isHoldover) continue
            val ageSec = bus.gpsAgeSeconds(nowMillis)
            val movedRecently = bus.hasRecentPhysicalMovement(nowMillis, 180L)
            if (ageSec != null && ageSec >= 180L && !movedRecently) continue
            val hasTrip = !bus.tripId.isNullOrBlank()
            val isMoving = movedRecently || (bus.speedKmh != null && bus.speedKmh >= 6f)
            if (!isMoving && !hasTrip) continue

            val spatial = assessSpatial(bus, validPatterns, nowMillis)
            if (spatial.depotName != null || findDepot(bus.latitude, bus.longitude) != null) continue
            if (spatial.isNearTerminus) continue

            // 1. Direction-specific branch mismatch: e.g., a live cyan (dir 1) bus running along the
            // southern weekday branch while the cached cyan polyline is still on the northern holiday loop.
            val dirId = bus.directionId
            if (hasCanonicalBothDirections && (dirId == 0 || dirId == 1) && (isMoving || hasTrip)) {
                val ownDirPatterns = if (dirId == 0) dir0Patterns else dir1Patterns
                val distOwnDir = GttFleetGeometry.minDistanceToRouteMeters(bus.latitude, bus.longitude, ownDirPatterns)
                if (distOwnDir != null && distOwnDir >= ROUTE_MISMATCH_OWN_DIR_METERS) {
                    val distAny = spatial.distToRouteMeters?.toInt() ?: -1
                    return "dir_mismatch:#${bus.vehicleId}(dir=$dirId,dOwn=${distOwnDir.toInt()}m,dAny=${distAny}m)"
                }
            }

            // 2. Overall detour / off-route mismatch: an actively running bus with an assigned trip
            // is far from all cached polylines of the line (and outside every depot & terminus).
            val distAny = spatial.distToRouteMeters
            if (distAny != null && distAny >= ROUTE_MISMATCH_ANY_DIR_METERS && hasTrip && isMoving) {
                return "off_route:#${bus.vehicleId}(dAny=${distAny.toInt()}m)"
            }
        }
        return null
    }

    private const val ROUTE_MISMATCH_OWN_DIR_METERS = 180.0
    private const val ROUTE_MISMATCH_ANY_DIR_METERS = 220.0
}
