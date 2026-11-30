package com.example.data.network

import com.example.data.model.BusVehicle
import com.example.data.model.TripDelayInfo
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

            val computedBearing = when {
                bus.bearing != null -> bus.bearing
                prev != null && confirmedPhysicalMove && anchorDistMeters in 18.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.anchorLat,
                        prev.anchorLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                prev != null && confirmedPhysicalMove && stepDistMeters in 20.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.lastLat,
                        prev.lastLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                prev != null && prev.inferredBearing == null && anchorDistMeters in 22.0..650.0 ->
                    GttVehicleMergeEngine.initialBearingDeg(
                        prev.anchorLat,
                        prev.anchorLon,
                        bus.latitude,
                        bus.longitude,
                    ).toFloat()
                prev != null -> prev.inferredBearing
                else -> null
            }

            val observationGapMs = if (prev != null) (nowMillis - prev.lastObservedAtMillis).coerceAtLeast(0L) else 0L
            val returnedOnNewTripAfterGap = prev != null &&
                observationGapMs > 8 * 60_000L &&
                !bus.tripId.isNullOrBlank() &&
                !prev.tripId.isNullOrBlank() &&
                !bus.tripId.equals(prev.tripId, ignoreCase = true)

            val record = when {
                prev == null || returnedOnNewTripAfterGap -> {
                    MovementRecord(
                        lineCode = bus.lineCode,
                        anchorLat = bus.latitude,
                        anchorLon = bus.longitude,
                        lastLat = bus.latitude,
                        lastLon = bus.longitude,
                        lastMovedAtMillis = if (returnedOnNewTripAfterGap) nowMillis else bus.lastMovedAtMillis,
                        firstSeenAtPositionMillis = if (returnedOnNewTripAfterGap) nowMillis else (bus.stationarySinceMillis ?: nowMillis),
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
                    )
                }
                else -> {
                    prev.copy(
                        lineCode = bus.lineCode,
                        lastLat = bus.latitude,
                        lastLon = bus.longitude,
                        lastObservedAtMillis = nowMillis,
                        inferredBearing = computedBearing ?: prev.inferredBearing,
                        lastAnchorDistMeters = anchorDistMeters,
                        lastStepMovedForward = stepMovedForward,
                        tripId = bus.tripId ?: prev.tripId,
                    )
                }
            }
            movementTracker[canonVid] = record

            val stationarySince = if (prev != null && !confirmedPhysicalMove && !returnedOnNewTripAfterGap) {
                record.firstSeenAtPositionMillis
            } else {
                null
            }

            bus.copy(
                bearing = bus.bearing ?: record.inferredBearing,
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
