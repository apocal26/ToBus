package com.tobus.data.model.fleet

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

internal object GttFleetRouteMatcher {

    private const val CURRENT_STOP_PROXIMITY_METERS = 85.0
    private const val DECLARED_STOP_VERIFY_METERS = 135.0

    /** Longer stretches without stops can be run at [OPEN_ROAD_SPEED_MS], as suburban lines do. */
    private const val CITY_STRETCH_METERS = 300.0

    /** 54 km/h. */
    private const val OPEN_ROAD_SPEED_MS = 15.0

    private data class DirectionGeoMatch(
        val directionId: Int,
        val distMeters: Double,
        val angleDiffDeg: Double?,
        val score: Double,
    )

    /**
     * Resolves a bus's real travel direction (`0` = Gold, `1` = Cyan) using route geometry and heading.
     * - Fixes missing `direction_id == null` (very frequent in GTT GTFS-RT VehiclePositions)
     * - Corrects stale/inverted `direction_id` when the vehicle's live heading clearly opposes
     *   the declared polyline tangent and aligns with the opposite branch
     * - Prevents first-movement / terminus-loop color flips via bay-exit turnaround tolerance,
     *   outbound-origin & `nextStopId` hints, and optional [previousDirectionId] hysteresis.
     */
    fun resolveDirectionId(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        previousDirectionId: Int? = null,
    ): Int? {
        val validPrevDir = previousDirectionId?.takeIf { it == 0 || it == 1 }
        if (routePatterns.isEmpty()) return bus.directionId ?: validPrevDir

        val patternsByDir = routePatterns
            .filter { p -> p.segments.any { it.size >= 2 } }
            .groupBy { it.directionId }

        val dir0 = patternsByDir[0]
        val dir1 = patternsByDir[1]
        if (dir0.isNullOrEmpty() || dir1.isNullOrEmpty()) {
            return bus.directionId ?: validPrevDir ?: patternsByDir.keys.firstOrNull()
        }

        val m0 = bestMatchForPatterns(bus, dir0, 0)
        val m1 = bestMatchForPatterns(bus, dir1, 1)
        if (m0 == null || m1 == null) return bus.directionId ?: validPrevDir

        // If the bus is far off-route (e.g. heading to depot), do not guess from route geometry
        if (minOf(m0.distMeters, m1.distMeters) > 350.0) {
            return bus.directionId ?: validPrevDir
        }

        val bearing = bus.bearing
        val declared = bus.directionId?.takeIf { it == 0 || it == 1 }
        val nearTerminus = isNearPatternTerminus(bus, dir0 + dir1, 125.0)
        val terminusOrigin = if (nearTerminus) outboundOriginInfoAtTerminus(bus, dir0, dir1) else null

        if (bearing != null && m0.angleDiffDeg != null && m1.angleDiffDeg != null) {
            val dir0StronglyAligned = m0.angleDiffDeg <= 65.0 && m1.angleDiffDeg >= 115.0 && m0.distMeters <= 180.0
            val dir1StronglyAligned = m1.angleDiffDeg <= 65.0 && m0.angleDiffDeg >= 115.0 && m1.distMeters <= 180.0
            val isActivelyMovingBySpeed = bus.speedKmh != null && bus.speedKmh >= 8f
            val isMidRouteStationary = !nearTerminus && !isActivelyMovingBySpeed &&
                (bus.stationarySinceMillis != null || (bus.speedKmh != null && bus.speedKmh <= 3f))

            if (declared != null) {
                val declaredMatch = if (declared == 0) m0 else m1
                val oppositeMatch = if (declared == 0) m1 else m0
                val isDeclaredFinishedInboundAndDepartingOutbound =
                    terminusOrigin != null &&
                        oppositeMatch.directionId == terminusOrigin.outboundDir &&
                        (declaredMatch.angleDiffDeg ?: 0.0) >= 135.0 &&
                        (oppositeMatch.angleDiffDeg ?: 180.0) <= 45.0 &&
                        oppositeMatch.distMeters <= 45.0 &&
                        (bus.speedKmh ?: 0f) >= 10f
                val headingStrictlyInverted = if (nearTerminus) {
                    // Buses exiting a terminus bay or turning around at a loop temporarily pivot 90–140°.
                    // Only override an explicit declared direction here if overwhelming evidence points opposite
                    // (or if a stale inbound tripId is already accelerating away along the outbound branch).
                    isDeclaredFinishedInboundAndDepartingOutbound || (
                        (declaredMatch.angleDiffDeg ?: 0.0) >= 135.0 &&
                            (oppositeMatch.angleDiffDeg ?: 180.0) <= 45.0 &&
                            oppositeMatch.distMeters <= 45.0 &&
                            (declaredMatch.distMeters >= 45.0 || oppositeMatch.distMeters + 18.0 < declaredMatch.distMeters)
                        )
                } else {
                    !isMidRouteStationary &&
                        (declaredMatch.angleDiffDeg ?: 0.0) >= 120.0 &&
                        (oppositeMatch.angleDiffDeg ?: 180.0) <= 60.0 &&
                        oppositeMatch.distMeters <= 160.0
                }
                val clearlyOnOppositeOneWayBranch =
                    declaredMatch.distMeters >= 110.0 &&
                        oppositeMatch.distMeters <= 35.0 &&
                        (oppositeMatch.angleDiffDeg ?: 0.0) <= 85.0
                return if (headingStrictlyInverted || clearlyOnOppositeOneWayBranch) {
                    oppositeMatch.directionId
                } else {
                    declared
                }
            }

            // Inside a non-circular terminus where one direction ends and the opposite starts:
            // - Parked buses in the core bay retain their arrival bearing -> prefer outbound.
            // - Already-outbound buses pivoting around a turnaround loop -> hold outbound.
            // - Arriving buses still approaching along the inbound branch (even crawling slowly in
            //   traffic, paused at a red light, or with null speed from GTFS-RT) -> keep inbound
            //   until they actually enter the bay and stop, preserving the last arrival for riders.
            // - Uses relative branch comparison (inMatch vs outMatch) so parallel, L-shaped,
            //   block-loop, and balloon-loop termini all behave consistently.
            if (terminusOrigin != null) {
                matchDirectionByStopIds(bus, dir0, dir1)?.let { return it }
                val outDir = terminusOrigin.outboundDir
                val inDir = 1 - outDir
                val outMatch = if (outDir == 0) m0 else m1
                val inMatch = if (inDir == 0) m0 else m1
                val outAngle = outMatch.angleDiffDeg ?: 180.0
                val inAngle = inMatch.angleDiffDeg ?: 180.0

                val clearlyAlignedOutbound =
                    outMatch.distMeters <= 60.0 &&
                        outAngle <= 65.0 &&
                        (outAngle + 25.0 <= inAngle || outMatch.distMeters + 20.0 < inMatch.distMeters)
                if (clearlyAlignedOutbound) {
                    return outDir
                }

                // Once committed to outbound inside the terminus turnaround zone, never flicker back
                // onto the finished inbound branch during a bay-exit pivot or loop maneuver.
                if (validPrevDir == outDir) {
                    return outDir
                }

                val inCoreBay =
                    terminusOrigin.inboundEndDistMeters <= GttFleetAnalyzer.TERMINUS_CORE_BAY_METERS ||
                        terminusOrigin.outboundOriginDistMeters <= GttFleetAnalyzer.TERMINUS_CORE_BAY_METERS
                val isAtSeparateOutboundBay =
                    terminusOrigin.outboundOriginDistMeters <= GttFleetAnalyzer.TERMINUS_CORE_BAY_METERS &&
                        terminusOrigin.outboundOriginDistMeters + 15.0 < terminusOrigin.inboundEndDistMeters
                val isStationaryOrStopped =
                    bus.stationarySinceMillis != null || (bus.speedKmh != null && bus.speedKmh <= 4f)
                val isActivelyMovingFast = bus.speedKmh != null && bus.speedKmh >= 10f

                if (isAtSeparateOutboundBay ||
                    (inCoreBay && (isStationaryOrStopped || (validPrevDir != inDir && !isActivelyMovingFast)))
                ) {
                    return outDir
                }

                val clearlyAlignedInbound =
                    inMatch.distMeters <= 50.0 &&
                        inAngle <= 55.0 &&
                        (inAngle + 25.0 <= outAngle || inMatch.distMeters + 20.0 < outMatch.distMeters)
                if (clearlyAlignedInbound) {
                    return inDir
                }

                // Ambiguous / sideways turnaround bearing inside the terminus zone (neither aligned
                // with inbound approach nor yet aligned with outbound departure): prefer outbound.
                return outDir
            }

            if (validPrevDir != null) {
                val prevMatch = if (validPrevDir == 0) m0 else m1
                val oppMatch = if (validPrevDir == 0) m1 else m0
                val clearReversal = (
                    !isMidRouteStationary &&
                        (oppMatch.angleDiffDeg ?: 180.0) <= 50.0 &&
                        (prevMatch.angleDiffDeg ?: 0.0) >= 130.0 &&
                        oppMatch.distMeters <= 160.0 &&
                        (prevMatch.score - oppMatch.score) >= 28.0
                    ) || (
                    prevMatch.distMeters >= 110.0 &&
                        oppMatch.distMeters <= 35.0 &&
                        (oppMatch.angleDiffDeg ?: 0.0) <= 85.0
                    )
                return if (clearReversal) oppMatch.directionId else validPrevDir
            }

            if (dir0StronglyAligned) return 0
            if (dir1StronglyAligned) return 1

            // Check unique stopId / nextStopId match before falling back to weak bearing score,
            // so a noisy sideways GPS angle on a shared corridor never overrides an explicit stop match.
            matchDirectionByStopIds(bus, dir0, dir1)?.let { return it }

            val winner = if (m0.score < m1.score) m0 else m1
            val loser = if (m0.score < m1.score) m1 else m0
            val winnerAlignedWithTrack = (winner.angleDiffDeg ?: 180.0) <= 55.0
            val clearlyOnSeparateOneWayBranch =
                (loser.distMeters - winner.distMeters) >= 28.0 && winner.distMeters <= 120.0
            if (winnerAlignedWithTrack || clearlyOnSeparateOneWayBranch) {
                val threshold = if (!nearTerminus) 28.0 else 42.0
                if (abs(m0.score - m1.score) >= threshold) {
                    return winner.directionId
                }
            }
            return null
        }

        // Fallback when no heading is available (e.g. freshly polled stationary bus)
        if (declared != null) {
            val declaredMatch = if (declared == 0) m0 else m1
            val oppositeMatch = if (declared == 0) m1 else m0
            return if (declaredMatch.distMeters >= 110.0 && oppositeMatch.distMeters <= 35.0) {
                oppositeMatch.directionId
            } else {
                declared
            }
        }

        // Check if bus.stopId or bus.nextStopId uniquely identifies a stop on one direction
        matchDirectionByStopIds(bus, dir0, dir1)?.let { return it }

        // If stationary at a terminus before departure (no bearing & no declared dir),
        // prefer the outbound branch that ORIGINATES here rather than the finished inbound branch.
        (terminusOrigin ?: outboundOriginInfoAtTerminus(bus, dir0, dir1))?.outboundDir?.let { return it }

        // Preserve established direction across temporary stops / red lights
        if (validPrevDir != null) {
            return validPrevDir
        }

        // One-way corridor separation without bearing (skip inside terminus turnaround loops)
        if (!nearTerminus && abs(m0.distMeters - m1.distMeters) >= 35.0 && minOf(m0.distMeters, m1.distMeters) <= 120.0) {
            return if (m0.distMeters < m1.distMeters) 0 else 1
        }

        return null
    }

    private fun isNearPatternTerminus(
        bus: BusVehicle,
        patterns: List<RoutePattern>,
        maxMeters: Double,
    ): Boolean {
        for (p in patterns) {
            val firstPt = p.segments.firstOrNull()?.firstOrNull()
            val lastPt = p.segments.lastOrNull()?.lastOrNull()
            if (firstPt != null && GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, firstPt.lat, firstPt.lon) <= maxMeters) {
                return true
            }
            if (lastPt != null && GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, lastPt.lat, lastPt.lon) <= maxMeters) {
                return true
            }
            val firstStop = p.stops.firstOrNull()
            val lastStop = p.stops.lastOrNull()
            if (firstStop != null && GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, firstStop.lat, firstStop.lon) <= maxMeters) {
                return true
            }
            if (lastStop != null && GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, lastStop.lat, lastStop.lon) <= maxMeters) {
                return true
            }
        }
        return false
    }

    private data class TerminusOriginInfo(
        val outboundDir: Int,
        val outboundOriginDistMeters: Double,
        val inboundEndDistMeters: Double,
    )

    private fun outboundOriginInfoAtTerminus(
        bus: BusVehicle,
        dir0: List<RoutePattern>,
        dir1: List<RoutePattern>,
    ): TerminusOriginInfo? {
        fun minOriginDist(patterns: List<RoutePattern>): Double {
            var best = Double.POSITIVE_INFINITY
            for (p in patterns) {
                p.segments.firstOrNull()?.firstOrNull()?.let { pt ->
                    best = minOf(best, GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, pt.lat, pt.lon))
                }
                p.stops.firstOrNull()?.let { st ->
                    best = minOf(best, GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, st.lat, st.lon))
                }
            }
            return best
        }

        fun minEndDist(patterns: List<RoutePattern>): Double {
            var best = Double.POSITIVE_INFINITY
            for (p in patterns) {
                p.segments.lastOrNull()?.lastOrNull()?.let { pt ->
                    best = minOf(best, GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, pt.lat, pt.lon))
                }
                p.stops.lastOrNull()?.let { st ->
                    best = minOf(best, GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, st.lat, st.lon))
                }
            }
            return best
        }

        val o0 = minOriginDist(dir0)
        val e0 = minEndDist(dir0)
        val o1 = minOriginDist(dir1)
        val e1 = minEndDist(dir1)

        val dir0StartsHere = o0 <= 125.0 && o1 > 200.0 && e1 <= 180.0
        val dir1StartsHere = o1 <= 125.0 && o0 > 200.0 && e0 <= 180.0
        return when {
            dir0StartsHere && !dir1StartsHere -> TerminusOriginInfo(
                outboundDir = 0,
                outboundOriginDistMeters = o0,
                inboundEndDistMeters = e1,
            )
            dir1StartsHere && !dir0StartsHere -> TerminusOriginInfo(
                outboundDir = 1,
                outboundOriginDistMeters = o1,
                inboundEndDistMeters = e0,
            )
            else -> null
        }
    }

    private fun matchDirectionByStopIds(
        bus: BusVehicle,
        dir0: List<RoutePattern>,
        dir1: List<RoutePattern>,
    ): Int? {
        val stopKey = bus.stopId?.trim()?.takeIf { it.isNotEmpty() }
        if (stopKey != null) {
            val match0 = dir0.flatMap { it.stops }.firstOrNull {
                (it.stopId.equals(stopKey, ignoreCase = true) || it.stopCode.equals(stopKey, ignoreCase = true)) &&
                    GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, it.lat, it.lon) <= 200.0
            }
            val match1 = dir1.flatMap { it.stops }.firstOrNull {
                (it.stopId.equals(stopKey, ignoreCase = true) || it.stopCode.equals(stopKey, ignoreCase = true)) &&
                    GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, it.lat, it.lon) <= 200.0
            }
            if (match0 != null && match1 == null) return 0
            if (match1 != null && match0 == null) return 1
        }
        val nextKey = bus.nextStopId?.trim()?.takeIf { it.isNotEmpty() && !it.equals(stopKey, ignoreCase = true) }
        if (nextKey != null) {
            val next0 = dir0.flatMap { it.stops }.firstOrNull {
                (it.stopId.equals(nextKey, ignoreCase = true) || it.stopCode.equals(nextKey, ignoreCase = true)) &&
                    GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, it.lat, it.lon) <= 1500.0
            }
            val next1 = dir1.flatMap { it.stops }.firstOrNull {
                (it.stopId.equals(nextKey, ignoreCase = true) || it.stopCode.equals(nextKey, ignoreCase = true)) &&
                    GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, it.lat, it.lon) <= 1500.0
            }
            if (next0 != null && next1 == null) return 0
            if (next1 != null && next0 == null) return 1
        }
        return null
    }

    /**
     * Returns the stop the bus is ACTUALLY at right now, or `null` if the bus is mid-route between stops.
     * Deliberately ignores distant departure/origin stop IDs that GTT feeds often keep attached to a trip.
     */
    fun findCurrentStop(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        resolvedDirectionId: Int? = null,
    ): TransitStop? {
        if (routePatterns.isEmpty()) return null

        val preferredStops = if (resolvedDirectionId != null) {
            routePatterns
                .filter { it.directionId == resolvedDirectionId }
                .flatMap { it.stops }
                .ifEmpty { routePatterns.flatMap { it.stops } }
        } else {
            routePatterns.flatMap { it.stops }
        }
        if (preferredStops.isEmpty()) return null

        // 1. If the feed explicitly reports a current stopId, verify the bus is actually near it
        val reportedStopId = bus.stopId?.trim()?.takeIf { it.isNotEmpty() }
        if (reportedStopId != null) {
            val matched = preferredStops.firstOrNull {
                it.stopId.equals(reportedStopId, ignoreCase = true) ||
                    it.stopCode.equals(reportedStopId, ignoreCase = true)
            }
            if (matched != null) {
                val d = GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, matched.lat, matched.lon)
                if (d <= DECLARED_STOP_VERIFY_METERS) return matched
            }
        }

        // 2. Otherwise check physical proximity to stops along the bus's direction
        var closest: TransitStop? = null
        var closestDist = Double.POSITIVE_INFINITY
        for (stop in preferredStops) {
            val d = GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, stop.lat, stop.lon)
            if (d < closestDist) {
                closestDist = d
                closest = stop
            }
        }
        return if (closest != null && closestDist <= CURRENT_STOP_PROXIMITY_METERS) closest else null
    }

    /**
     * Projects a geographic coordinate onto an ordered polyline and returns exact cumulative
     * distance along the route (`alongMeters`), perpendicular offset (`perpMeters`), and
     * forward tangent bearing (`tangentBearingDeg`).
     */
    fun projectAlongPolyline(
        lat: Double,
        lon: Double,
        points: List<GeoPoint>,
    ): GttFleetAnalyzer.PolylineProjection? {
        if (points.size < 2) return null
        val cosLat = cos(Math.toRadians(lat))
        val metersPerDegLat = 110_540.0
        val metersPerDegLon = 111_320.0 * cosLat

        var cumulative = 0.0
        var bestAlong = 0.0
        var bestPerp = Double.POSITIVE_INFINITY
        var bestTangent = 0.0
        var bestRight = 0.0

        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val ax = (a.lon - lon) * metersPerDegLon
            val ay = (a.lat - lat) * metersPerDegLat
            val bx = (b.lon - lon) * metersPerDegLon
            val by = (b.lat - lat) * metersPerDegLat
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val segLen = sqrt(lenSq)
            if (lenSq < 0.25) {
                cumulative += segLen
                continue
            }

            val t = (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
            val cx = ax + t * dx
            val cy = ay + t * dy
            val perp = hypot(cx, cy)

            if (perp < bestPerp) {
                bestPerp = perp
                bestAlong = cumulative + t * segLen
                bestRight = (dx * ay - dy * ax) / segLen
                bestTangent = if (lenSq >= 64.0) {
                    GttFleetAnalyzer.initialBearingDeg(a.lat, a.lon, b.lat, b.lon)
                } else {
                    val pStart = points[(i - 1).coerceAtLeast(0)]
                    val pEnd = points[(i + 2).coerceAtMost(points.lastIndex)]
                    GttFleetAnalyzer.initialBearingDeg(pStart.lat, pStart.lon, pEnd.lat, pEnd.lon)
                }
            }
            cumulative += segLen
        }

        if (!bestPerp.isFinite()) return null
        return GttFleetAnalyzer.PolylineProjection(
            alongMeters = bestAlong,
            perpMeters = bestPerp,
            tangentBearingDeg = bestTangent,
            totalLengthMeters = cumulative,
            rightOffsetMeters = bestRight,
        )
    }

    /**
     * Computes a bus's exact street-by-street approach to [stop] along the matching [RoutePattern] polyline.
     * Distinguishes accurately between a bus 150m upstream (arriving in ~1 min) vs a bus 150m past the stop
     * or travelling in the opposite direction — even around sharp urban corners where straight-line bearing fails.
     */
    fun estimateBusApproachToStop(
        bus: BusVehicle,
        stop: TransitStop,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        allowTrafficPaused: Boolean = false,
        isLockedTrack: Boolean = false,
        requireDepartedFromOrigin: Boolean = false,
    ): GttFleetAnalyzer.BusStopApproach? {
        val spatial = GttFleetAnalyzer.assessSpatial(bus, routePatterns)
        val health = GttFleetAnalyzer.assessWithSpatial(bus, spatial, nowMillis)
        if (health.isInDepot ||
            health.isStaleGps ||
            health.isOffRoute ||
            GttFleetAnalyzer.isConfirmedMatoPhantomWithSpatial(bus, spatial, routePatterns.isNotEmpty(), nowMillis)
        ) {
            return null
        }
        val isTrafficPaused = health.isStuck ||
            (!health.isAtTerminus && health.stationarySeconds != null && health.stationarySeconds >= 120L)
        if (isTrafficPaused && !allowTrafficPaused) return null

        val resolvedDir = resolveDirectionId(
            bus = bus,
            routePatterns = routePatterns,
            previousDirectionId = if (isLockedTrack) stop.directionId else null,
        )
        if (resolvedDir != null && resolvedDir != stop.directionId) return null

        val matchingPattern = routePatterns
            .filter { it.directionId == stop.directionId && it.points.size >= 2 }
            .firstOrNull { pat ->
                pat.stops.any {
                    it.stopId.equals(stop.stopId, ignoreCase = true) ||
                        it.stopCode.equals(stop.stopCode, ignoreCase = true)
                }
            }
            ?: routePatterns.firstOrNull { it.directionId == stop.directionId && it.points.size >= 2 }

        if (matchingPattern != null) {
            val poly = matchingPattern.points
            val busProj = RoutePassMatcher.projectVehicle(bus, poly) ?: return null
            val stopProj = RoutePassMatcher.projectStop(stop, matchingPattern, poly, busProj.alongMeters)
                ?: return null

            // Bus must actually be near this route branch
            val maxBusPerpMeters = if (isLockedTrack) 280.0 else 230.0
            if (busProj.perpMeters > maxBusPerpMeters || stopProj.perpMeters > 200.0) return null

            // Do NOT lock onto a bus that is still laying over or looping at its origin capolinea:
            // wait until it either clears the capolinea zone (>165m & outside terminus proximity)
            // or shows clear outbound cruise motion along the departure branch.
            if (requireDepartedFromOrigin) {
                // A vehicle seen standing at the terminus gets some more: line 18 waits 320 m after its first point, on the stretch where the other
                // direction ends, and stop 1604 said "1 min" for the 8 to 18 minutes before it left (28/12/2026, three times)
                val atOriginCapolineaZone = busProj.alongMeters <= 165.0 ||
                    (spatial.isNearTerminus && busProj.alongMeters <= 300.0) ||
                    (health.isAtTerminus && busProj.alongMeters <= 400.0)
                if (atOriginCapolineaZone && stopProj.alongMeters > busProj.alongMeters) {
                    if (health.isAtTerminus || bus.stationarySinceMillis != null) {
                        return null
                    }
                    val movingOutbound = (bus.speedKmh ?: 0f) >= 12f
                    val alignedOutbound = bus.bearing != null &&
                        GttFleetAnalyzer.angleDiffDeg(bus.bearing.toDouble(), busProj.tangentBearingDeg) <= 70.0
                    val explicitSameDirection = bus.directionId == null || bus.directionId == stop.directionId
                    val clearlyDeparting = movingOutbound &&
                        alignedOutbound &&
                        explicitSameDirection &&
                        busProj.alongMeters >= 45.0
                    if (!clearlyDeparting) return null
                }
            }

            // If we have BOTH directions on this route, never guess during initial discovery that a
            // bus with unknown direction AND unknown bearing is approaching this stop unless its reported
            // stopId explicitly matches a stop on this exact direction. Already-locked buses retain
            // their route continuity across temporary red-light pauses when bearing goes null.
            val hasOppositeDirection = routePatterns.any { it.directionId != stop.directionId && it.points.size >= 2 }
            if (!isLockedTrack && resolvedDir == null && bus.bearing == null && hasOppositeDirection) {
                val reportedStop = bus.stopId?.trim()?.takeIf { it.isNotEmpty() }
                val matchedThisStop = reportedStop?.let { rep ->
                    matchingPattern.stops.firstOrNull {
                        (it.stopId.equals(rep, ignoreCase = true) ||
                            it.stopCode.equals(rep, ignoreCase = true)) &&
                            GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, it.lat, it.lon) <= 1500.0
                    }
                }
                val alsoOnOppositeDir = reportedStop != null && routePatterns
                    .asSequence()
                    .filter { it.directionId != stop.directionId }
                    .flatMap { it.stops.asSequence() }
                    .any {
                        it.stopId.equals(reportedStop, ignoreCase = true) ||
                            it.stopCode.equals(reportedStop, ignoreCase = true)
                    }
                val matchesThisDirStop = matchedThisStop != null && !alsoOnOppositeDir
                if (!matchesThisDirStop) return null
            }

            // Reject if live heading clearly opposes this polyline's forward direction
            // (locked buses tolerate sharp 90-130° city-block turns and roundabouts)
            val maxTangentAngleDiff = if (isLockedTrack) 135.0 else 105.0
            bus.bearing?.let { b ->
                if (GttFleetAnalyzer.angleDiffDeg(b.toDouble(), busProj.tangentBearingDeg) > maxTangentAngleDiff) return null
            }

            val remaining = stopProj.alongMeters - busProj.alongMeters
            if (remaining < -75.0) {
                return GttFleetAnalyzer.BusStopApproach(
                    bus = bus,
                    remainingMeters = remaining,
                    intermediateStops = 0,
                    estimatedEtaSeconds = 0L,
                    alreadyPassed = true,
                    isTrafficPaused = isTrafficPaused,
                )
            }

            // Count intermediate stops along this pattern between bus and target stop
            var intermediateStops = 0
            // Where the stretch the bus is on began: the stop it has just left
            var lastStopBehindMeters: Double? = null
            if (remaining > 100.0 && matchingPattern.stops.isNotEmpty()) {
                val stopPositions = RoutePassMatcher.projectStopsInOrder(matchingPattern, poly)
                for ((index, st) in matchingPattern.stops.withIndex()) {
                    if (st.stopId.equals(stop.stopId, ignoreCase = true)) continue
                    val p = stopPositions[index] ?: continue
                    if (p.perpMeters <= 120.0 && p.alongMeters <= busProj.alongMeters + 50.0) {
                        lastStopBehindMeters = maxOf(lastStopBehindMeters ?: p.alongMeters, p.alongMeters)
                    }
                    if (p.perpMeters <= 120.0 &&
                        p.alongMeters > busProj.alongMeters + 50.0 &&
                        p.alongMeters < stopProj.alongMeters - 50.0
                    ) {
                        intermediateStops++
                    }
                }
            }

            val etaSec = computeUrbanEtaSeconds(
                remainingMeters = remaining,
                intermediateStops = intermediateStops,
                speedKmh = bus.speedKmh,
            )
            return GttFleetAnalyzer.BusStopApproach(
                bus = bus,
                remainingMeters = remaining,
                intermediateStops = intermediateStops,
                estimatedEtaSeconds = etaSec,
                alreadyPassed = false,
                isTrafficPaused = isTrafficPaused,
                fastestEtaSeconds = minOf(etaSec, fastestEtaSeconds(remaining, intermediateStops, bus.speedKmh)),
                averageStopGapMeters = lastStopBehindMeters?.let { (stopProj.alongMeters - it) / (intermediateStops + 1) },
            )
        }

        // Geometric fallback if route polyline is not yet loaded
        val distMeters = GttFleetAnalyzer.haversineMeters(bus.latitude, bus.longitude, stop.lat, stop.lon)
        if (distMeters > 5500.0) return null
        val bearing = bus.bearing
        val maxFallbackAngleDiff = if (isLockedTrack) 130.0 else 95.0
        if (bearing != null && distMeters > 120.0) {
            val toStop = GttFleetAnalyzer.initialBearingDeg(bus.latitude, bus.longitude, stop.lat, stop.lon)
            val diff = GttFleetAnalyzer.angleDiffDeg(bearing.toDouble(), toStop)
            if (diff > maxFallbackAngleDiff) {
                return GttFleetAnalyzer.BusStopApproach(
                    bus = bus,
                    remainingMeters = -distMeters,
                    intermediateStops = 0,
                    estimatedEtaSeconds = 0L,
                    alreadyPassed = true,
                    isTrafficPaused = isTrafficPaused,
                )
            }
        } else if (!isLockedTrack && resolvedDir == null && distMeters > 220.0) {
            return null
        }

        val roadMeters = distMeters * 1.18
        val estStops = (roadMeters / 360.0).toInt().coerceAtLeast(0)
        val etaSec = computeUrbanEtaSeconds(roadMeters, estStops, bus.speedKmh)
        return GttFleetAnalyzer.BusStopApproach(
            bus = bus,
            remainingMeters = roadMeters,
            intermediateStops = estStops,
            estimatedEtaSeconds = etaSec,
            alreadyPassed = false,
            isTrafficPaused = isTrafficPaused,
        )
    }

    private fun computeUrbanEtaSeconds(
        remainingMeters: Double,
        intermediateStops: Int,
        speedKmh: Float?,
    ): Long {
        if (remainingMeters <= 95.0) return 20L
        // Turin urban moving speed ~18.5 km/h (5.15 m/s) + 17s avg dwell/signals per intermediate stop
        val movingSpeedMs = speedKmh
            ?.takeIf { it in 10f..44f }
            ?.let { ((it / 3.6) * 0.72).coerceIn(3.8, 7.2) }
            ?: 5.15
        val rawSec = (remainingMeters / movingSpeedMs) + (intermediateStops * 17.0)
        return rawSec.toLong().coerceIn(25L, 48L * 60L)
    }

    /**
     * [computeUrbanEtaSeconds] with the metres beyond [CITY_STRETCH_METERS] from a stop to the next run on an open road.
     *
     * On GTT's timetable of Monday 28/12/2026 (5000 stretches of 10 minutes, every line) the city formula takes 0.99 of the
     * scheduled time with stops within 300 m, but 1.8-2.1 of it with stops beyond 550 m; this one takes 1.2 there.
     */
    private fun fastestEtaSeconds(remainingMeters: Double, intermediateStops: Int, speedKmh: Float?): Long {
        val cityMeters = minOf(remainingMeters, (intermediateStops + 1) * CITY_STRETCH_METERS)
        return computeUrbanEtaSeconds(cityMeters, intermediateStops, speedKmh) +
            ((remainingMeters - cityMeters) / OPEN_ROAD_SPEED_MS).toLong()
    }

    private fun bestMatchForPatterns(
        bus: BusVehicle,
        patterns: List<RoutePattern>,
        directionId: Int,
    ): DirectionGeoMatch? {
        val cosLat = cos(Math.toRadians(bus.latitude))
        val metersPerDegLat = 110_540.0
        val metersPerDegLon = 111_320.0 * cosLat
        val busBearing = bus.bearing?.toDouble()

        var best: DirectionGeoMatch? = null

        for (pattern in patterns) {
            for (seg in pattern.segments) {
                if (seg.size < 2) continue
                for (i in 0 until seg.size - 1) {
                    val a = seg[i]
                    val b = seg[i + 1]
                    val ax = (a.lon - bus.longitude) * metersPerDegLon
                    val ay = (a.lat - bus.latitude) * metersPerDegLat
                    val bx = (b.lon - bus.longitude) * metersPerDegLon
                    val by = (b.lat - bus.latitude) * metersPerDegLat
                    val dx = bx - ax
                    val dy = by - ay
                    val lenSq = dx * dx + dy * dy
                    if (lenSq < 1.0) continue

                    val t = (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
                    val cx = ax + t * dx
                    val cy = ay + t * dy
                    val dist = hypot(cx, cy)

                    // For very short segments (< 8m), widen tangent span slightly to smooth GPS/OSM jitter
                    val segBearing = if (lenSq >= 64.0) {
                        GttFleetAnalyzer.initialBearingDeg(a.lat, a.lon, b.lat, b.lon)
                    } else {
                        val pStart = seg[(i - 1).coerceAtLeast(0)]
                        val pEnd = seg[(i + 2).coerceAtMost(seg.lastIndex)]
                        GttFleetAnalyzer.initialBearingDeg(pStart.lat, pStart.lon, pEnd.lat, pEnd.lon)
                    }

                    val angleDiff = busBearing?.let { GttFleetAnalyzer.angleDiffDeg(it, segBearing) }
                    val score = dist + (angleDiff?.let { it * 1.6 } ?: 0.0)
                    if (best == null || score < best.score) {
                        best = DirectionGeoMatch(
                            directionId = directionId,
                            distMeters = dist,
                            angleDiffDeg = angleDiff,
                            score = score,
                        )
                    }
                }
            }
        }
        return best
    }

    /**
     * Resolves the cleanest visual marker bearing for rendering on the map and widget.
     *
     * - Off-route / detour (> 45m from route polyline) or missing route geometry: returns raw bearing unchanged.
     * - On-route with a resolved direction: keeps raw bearing when already aligned (<= 25°), keeps raw
     *   bearing when travelling fast opposite to declared direction (>= 12 km/h & >= 135°), and otherwise
     *   snaps noisy/sideways/missing headings cleanly onto the route polyline tangent.
     * - On-route with unresolved direction (ambiguous cold start): suppresses sideways bearings (> 55°
     *   from every route direction) by returning `null` so the UI shows the clean upright dot (`NODIR`)
     *   instead of an arrow pointing sideways into buildings.
     */
    fun resolveDisplayBearing(
        bus: BusVehicle,
        routePatterns: List<RoutePattern>,
        resolvedDirectionId: Int?,
        rawBearing: Float? = bus.bearing,
    ): Float? {
        val cleanRaw = rawBearing?.takeIf { it.isFinite() }?.let { ((it % 360f) + 360f) % 360f }
        if (routePatterns.isEmpty()) return cleanRaw

        val maxSnapPerpMeters = 45.0
        var bestDir0: GttFleetAnalyzer.PolylineProjection? = null
        var bestDir1: GttFleetAnalyzer.PolylineProjection? = null
        var bestAny: GttFleetAnalyzer.PolylineProjection? = null

        for (pattern in routePatterns) {
            for (seg in pattern.segments) {
                if (seg.size < 2) continue
                val proj = RoutePassMatcher.projectVehicle(bus, seg) ?: continue
                if (bestAny == null || proj.perpMeters < bestAny.perpMeters) {
                    bestAny = proj
                }
                when (pattern.directionId) {
                    0 -> if (bestDir0 == null || proj.perpMeters < bestDir0.perpMeters) bestDir0 = proj
                    1 -> if (bestDir1 == null || proj.perpMeters < bestDir1.perpMeters) bestDir1 = proj
                }
            }
        }

        val closestAny = bestAny ?: return cleanRaw
        if (closestAny.perpMeters > maxSnapPerpMeters) {
            return cleanRaw
        }

        val dirProj = when (resolvedDirectionId) {
            0 -> bestDir0
            1 -> bestDir1
            else -> null
        }

        if (dirProj != null && dirProj.perpMeters <= maxSnapPerpMeters) {
            val tangent = (((dirProj.tangentBearingDeg.toFloat() % 360f) + 360f) % 360f)
            if (cleanRaw == null) {
                return tangent
            }
            val diff = GttFleetAnalyzer.angleDiffDeg(cleanRaw.toDouble(), dirProj.tangentBearingDeg)
            if (diff <= 25.0) return cleanRaw
            if (diff >= 135.0 && (bus.speedKmh ?: 0f) >= 12f) return cleanRaw
            return tangent
        }

        // Unresolved direction on-route (cold start without trip/stop/movement confirmation)
        if (cleanRaw == null) return null

        val candidateProjs = listOfNotNull(bestDir0, bestDir1)
            .filter { it.perpMeters <= maxSnapPerpMeters }
            .ifEmpty { listOf(closestAny) }

        var bestAlignedProj: GttFleetAnalyzer.PolylineProjection? = null
        var minAngleDiff = Double.POSITIVE_INFINITY
        for (proj in candidateProjs) {
            val d = GttFleetAnalyzer.angleDiffDeg(cleanRaw.toDouble(), proj.tangentBearingDeg)
            if (d < minAngleDiff) {
                minAngleDiff = d
                bestAlignedProj = proj
            }
        }

        return when {
            minAngleDiff > 55.0 -> null // Sideways noise at cold start -> show clean NODIR dot
            minAngleDiff <= 25.0 -> cleanRaw
            else -> bestAlignedProj?.let { (((it.tangentBearingDeg.toFloat() % 360f) + 360f) % 360f) } ?: cleanRaw
        }
    }
}
