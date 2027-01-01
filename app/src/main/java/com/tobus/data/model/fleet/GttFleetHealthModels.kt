package com.tobus.data.model.fleet

import com.tobus.core.tr
import com.tobus.data.model.transit.GeoPoint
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
