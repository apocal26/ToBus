package com.tobus.data.realtime.merge

import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.cache.MovementRecord
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks physical bus coordinate progression across live polls/MQTT updates to infer headings
 * and distinguish stationary transponders from genuinely moving vehicles.
 */
internal class GttMovementTracker(
    private val diskCache: GttRepositoryDiskCache,
    private val depotGeometryService: GttDepotGeometryService,
) {
    private val movementTracker = ConcurrentHashMap<String, MovementRecord>()

    @Volatile
    private var movementStateHydratedFromDisk: Boolean = false

    val size: Int
        get() = movementTracker.size

    fun clear() {
        movementTracker.clear()
    }

    private fun ensureHydrated(nowMillis: Long) {
        if (movementStateHydratedFromDisk) return
        synchronized(this) {
            if (movementStateHydratedFromDisk) return
            movementStateHydratedFromDisk = true
            // Ensure background widget/worker processes also hydrate real OSM depot polygons from disk cache.
            depotGeometryService.loadCachedDepotsFast(nowMillis)
            for ((vid, record) in diskCache.loadMovementRecords(nowMillis)) {
                movementTracker.putIfAbsent(vid, record)
            }
        }
    }

    fun enrichWithTripUpdatesAndMovement(
        vehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
        nowMillis: Long,
    ): List<BusVehicle> {
        ensureHydrated(nowMillis)
        val withDelays = GttVehicleMergeEngine.enrichWithTripUpdates(vehicles, activeTripUpdates)
        val enriched = withDelays.map { bus ->
            val canonVid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId }
            val rawPrev = movementTracker[canonVid]
            val prev = rawPrev?.takeIf {
                it.lineCode.isBlank() || it.lineCode.equals(bus.lineCode, ignoreCase = true)
            }
            val anchorDistMeters = if (prev != null) {
                GttVehicleMergeEngine.haversineMeters(
                    prev.anchorLat,
                    prev.anchorLon,
                    bus.latitude,
                    bus.longitude,
                )
            } else {
                Double.POSITIVE_INFINITY
            }
            val stepDistMeters = if (prev != null) {
                GttVehicleMergeEngine.haversineMeters(
                    prev.lastLat,
                    prev.lastLon,
                    bus.latitude,
                    bus.longitude,
                )
            } else {
                Double.POSITIVE_INFINITY
            }
            val stepMovedForward = prev != null &&
                stepDistMeters >= 5.0 &&
                anchorDistMeters >= prev.lastAnchorDistMeters + 3.0
            val confirmedPhysicalMove = prev != null && (
                anchorDistMeters >= 22.0 ||
                    (anchorDistMeters >= 14.0 && prev.lastStepMovedForward && stepDistMeters >= 5.0)
                )

            val observationGapMs = if (prev != null) (nowMillis - prev.lastObservedAtMillis).coerceAtLeast(0L) else 0L
            val obsSec = (observationGapMs / 1000L).coerceAtLeast(1L)
            val maxPlausibleStepDistMeters = (80.0 + obsSec * 25.0).coerceAtMost(650.0)
            val stepSpeedPlausible = stepDistMeters <= maxPlausibleStepDistMeters
            val tripChanged = prev != null &&
                !bus.tripId.isNullOrBlank() &&
                !prev.tripId.isNullOrBlank() &&
                !bus.tripId.equals(prev.tripId, ignoreCase = true)
            val returnedOnNewTripAfterGap = tripChanged && observationGapMs > 8 * 60_000L
            val staleMovementHistory = prev != null && (
                tripChanged ||
                    observationGapMs > 5 * 60_000L ||
                    anchorDistMeters > 650.0 ||
                    !stepSpeedPlausible
                )

            val displacementBearing = when {
                prev == null || tripChanged || observationGapMs > 5 * 60_000L || !stepSpeedPlausible -> null
                confirmedPhysicalMove && anchorDistMeters in 18.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.anchorLat,
                        prev.anchorLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                confirmedPhysicalMove && stepDistMeters in 20.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.lastLat,
                        prev.lastLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                prev.inferredBearing == null && anchorDistMeters in 22.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.anchorLat,
                        prev.anchorLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                else -> null
            }

            // Fresh displacement vector for validating noisy/stuck onboard GPS bearings:
            // prefer the latest step vector (prev.last -> now) when >= 22m so real 90° corners stay crisp.
            val freshMoveBearing = when {
                prev == null || tripChanged || observationGapMs > 5 * 60_000L || !confirmedPhysicalMove || !stepSpeedPlausible -> null
                stepDistMeters in 22.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.lastLat,
                        prev.lastLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                anchorDistMeters in 26.0..650.0 && stepDistMeters >= 14.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.anchorLat,
                        prev.anchorLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                else -> null
            }

            // Override a protobuf default 0.0° bearing when real physical movement or fresh prior heading
            // on the same trip clearly disagrees (> 65° away from Due North).
            val zeroBearingContradicted = bus.bearing != null && bus.bearing == 0f && (
                (displacementBearing != null &&
                    GttFleetAnalyzer.angleDiffDeg(0.0, displacementBearing.toDouble()) > 65.0) ||
                    ((bus.speedKmh == null || bus.speedKmh < 3f) &&
                        !staleMovementHistory &&
                        prev?.inferredBearing != null &&
                        GttFleetAnalyzer.angleDiffDeg(0.0, prev.inferredBearing.toDouble()) > 65.0)
                )

            // Also override any non-zero raw GPS bearing that strongly contradicts confirmed physical travel
            // (e.g. stuck/sideways 270° transponder heading while physically moving 25m North).
            val moveContradictsRawBearing = bus.bearing != null &&
                freshMoveBearing != null &&
                GttFleetAnalyzer.angleDiffDeg(bus.bearing.toDouble(), freshMoveBearing.toDouble()) > 65.0

            // A vehicle that has not moved cannot have turned: the heading it had in motion is worth more than the compass at rest.
            // Measured on 25/12/2026 on the 1,457 readings where the two disagree: right way 22% -> 72%, opposite way 44% -> 12%.
            val restingBearingContradicted = bus.bearing != null &&
                prev?.inferredBearing != null &&
                prev.isBearingFromMotion &&
                !staleMovementHistory &&
                !confirmedPhysicalMove &&
                stepDistMeters < 8.0 &&
                (bus.speedKmh == null || bus.speedKmh < 3f) &&
                GttFleetAnalyzer.angleDiffDeg(bus.bearing.toDouble(), prev.inferredBearing.toDouble()) > 65.0

            val rawBearingContradicted = zeroBearingContradicted || moveContradictsRawBearing || restingBearingContradicted

            val computedBearing = when {
                moveContradictsRawBearing -> freshMoveBearing
                zeroBearingContradicted -> displacementBearing ?: prev?.inferredBearing
                restingBearingContradicted -> prev?.inferredBearing
                bus.bearing != null -> bus.bearing
                displacementBearing != null -> displacementBearing
                !staleMovementHistory && prev != null -> prev.inferredBearing
                else -> null
            }

            val record = when {
                prev == null || tripChanged || returnedOnNewTripAfterGap -> {
                    MovementRecord(
                        lineCode = bus.lineCode,
                        anchorLat = bus.latitude,
                        anchorLon = bus.longitude,
                        lastLat = bus.latitude,
                        lastLon = bus.longitude,
                        lastMovedAtMillis = when {
                            returnedOnNewTripAfterGap || confirmedPhysicalMove -> nowMillis
                            else -> bus.lastMovedAtMillis
                        },
                        firstSeenAtPositionMillis = if (returnedOnNewTripAfterGap || tripChanged) {
                            nowMillis
                        } else {
                            bus.stationarySinceMillis ?: nowMillis
                        },
                        lastObservedAtMillis = nowMillis,
                        inferredBearing = computedBearing,
                        lastAnchorDistMeters = 0.0,
                        lastStepMovedForward = false,
                        tripId = bus.tripId,
                    )
                }
                confirmedPhysicalMove -> {
                    MovementRecord(
                        lineCode = bus.lineCode,
                        anchorLat = bus.latitude,
                        anchorLon = bus.longitude,
                        lastLat = bus.latitude,
                        lastLon = bus.longitude,
                        lastMovedAtMillis = nowMillis,
                        firstSeenAtPositionMillis = nowMillis,
                        lastObservedAtMillis = nowMillis,
                        inferredBearing = computedBearing,
                        lastAnchorDistMeters = 0.0,
                        lastStepMovedForward = false,
                        tripId = bus.tripId ?: prev.tripId,
                        isBearingFromMotion = stepSpeedPlausible && !staleMovementHistory && computedBearing != null,
                    )
                }
                else -> {
                    prev.copy(
                        lineCode = bus.lineCode,
                        lastLat = bus.latitude,
                        lastLon = bus.longitude,
                        lastObservedAtMillis = nowMillis,
                        inferredBearing = computedBearing ?: if (!staleMovementHistory) prev.inferredBearing else null,
                        lastAnchorDistMeters = anchorDistMeters,
                        lastStepMovedForward = stepMovedForward,
                        tripId = bus.tripId ?: prev.tripId,
                        isBearingFromMotion = prev.isBearingFromMotion && !staleMovementHistory,
                    )
                }
            }
            movementTracker[canonVid] = record

            val stationarySince = if (prev != null && !confirmedPhysicalMove && !tripChanged && !returnedOnNewTripAfterGap) {
                record.firstSeenAtPositionMillis
            } else {
                null
            }

            bus.copy(
                bearing = if (rawBearingContradicted) computedBearing else (bus.bearing ?: record.inferredBearing),
                lastMovedAtMillis = record.lastMovedAtMillis,
                stationarySinceMillis = stationarySince,
            )
        }

        if (movementTracker.size > 800) {
            val cutoff = nowMillis - GttRepositoryDiskCache.MOVEMENT_STATE_DISK_TTL_MS
            movementTracker.entries.removeIf { it.value.lastObservedAtMillis < cutoff }
        }
        diskCache.maybePersistMovementState(movementTracker, nowMillis)
        return enriched
    }
}
