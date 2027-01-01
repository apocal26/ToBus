package com.tobus.data.model.transit

import androidx.compose.runtime.Immutable
import com.tobus.core.isTramFleetNumber
import com.tobus.core.isTurinMetroLine
import com.tobus.core.isTurinTramLine
import com.tobus.core.tr

@Immutable
data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

enum class VehicleStopStatus(
    private val itLabel: String,
    private val enLabel: String,
) {
    INCOMING_AT("In arrivo alla fermata", "Arriving at stop"),
    STOPPED_AT("Fermo alla fermata", "At stop"),
    IN_TRANSIT_TO("In transito", "In transit"),
    UNKNOWN("In servizio", "In service");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

enum class VehicleFreshness(
    private val itLabel: String,
    private val enLabel: String,
) {
    LIVE("Segnale live", "Live signal"),
    SLOW("Aggiornamento lento", "Slow update"),
    STALE("Segnale fermo / datato", "Outdated signal");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

@Immutable
data class StopTimePrediction(
    val stopId: String,
    val arrivalEpochSeconds: Long?,
    val departureEpochSeconds: Long?,
    val delaySeconds: Int?,
)

@Immutable
data class TripDelayInfo(
    val tripId: String?,
    val vehicleId: String?,
    val routeId: String?,
    val delaySeconds: Int?,
    val nextStopId: String?,
    val timestampSeconds: Long,
    val stopPredictions: List<StopTimePrediction> = emptyList(),
    val directionId: Int? = null,
    /** Planned departure of the run from its terminus, to tell the current run from the next one. */
    val startEpochSeconds: Long? = null,
)

@Immutable
data class DataSourceStatus(
    val id: String,
    val name: String,
    val isOnline: Boolean,
    val latencyMs: Long,
    val itemCount: Int,
    val detail: String,
)

/**
 * True when GTT and BusOne were both asked and neither answered. Zero vehicles then means "nobody told us", not "no
 * trams": MaTO alone, connected but silent, is no proof. An empty feed that does answer (every night) is a real zero.
 */
fun List<DataSourceStatus>.officialFeedsUnreachable(): Boolean {
    val official = filter { it.id == "gtt_official" || it.id == "busone_proxy" }
    return official.isNotEmpty() && official.none { it.isOnline }
}

@Immutable
data class BusVehicle(
    val entityId: String,
    val vehicleId: String,
    val label: String,
    val rawRouteId: String,
    val lineCode: String,
    val tripId: String?,
    val directionId: Int?,
    val latitude: Double,
    val longitude: Double,
    val bearing: Float?,
    val speedKmh: Float?,
    val timestampSeconds: Long,
    val stopId: String?,
    val status: VehicleStopStatus,
    val sourceName: String = "GTT GTFS-RT",
    val contributingSources: Set<String> = setOf("GTT GTFS-RT"),
    val delaySeconds: Int? = null,
    val nextStopId: String? = null,
    val lastMovedAtMillis: Long? = null,
    val stationarySinceMillis: Long? = null,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
    val isMqttRetained: Boolean = false,
    val hasExplicitTimestamp: Boolean = true,
    val isHoldover: Boolean = false,
    val occupancyStatus: Int? = null,
) {
    /**
     * True when GTFS-RT `VehiclePosition.occupancy_status` explicitly reports severe crowding or full:
     * 4 = CRUSHED_STANDING_ROOM_ONLY, 5 = FULL, 6 = NOT_ACCEPTING_PASSENGERS, 8 = NOT_BOARDABLE.
     * Explicitly excludes 0..3 and 7 = NO_DATA_AVAILABLE.
     */
    val isOccupancyCrowded: Boolean
        get() = occupancyStatus == 4 || occupancyStatus == 5 || occupancyStatus == 6 || occupancyStatus == 8
    /**
     * Exact age in seconds since the bus's onboard GPS last emitted this position.
     * Falls back to null if GPS timestamp is missing (0).
     */
    fun gpsAgeSeconds(nowMillis: Long): Long? {
        if (timestampSeconds <= 0L) return null
        return ((nowMillis / 1000L) - timestampSeconds).coerceAtLeast(0L)
    }

    /**
     * Returns only genuine GPS position feed names (excluding schedule/delay enrichers such as
     * `TripUpdates` or disk-cache tags so non-GPS metadata can never mask a single-source phantom).
     */
    fun gpsSourceNames(): Set<String> {
        val raw = if (contributingSources.isNotEmpty()) contributingSources else setOf(sourceName)
        return raw.filterTo(LinkedHashSet(raw.size)) { src ->
            !src.equals("TripUpdates", ignoreCase = true) &&
                !src.equals("Cache", ignoreCase = true)
        }
    }

    /**
     * True when at least one official GTFS-RT vehicle position feed (`GTT Ufficiale` or
     * `BusOne Proxy`) corroborated this vehicle on its current line.
     */
    fun hasOfficialGtfsCorroboration(): Boolean {
        val sources = gpsSourceNames()
        if (sources.any {
                it.equals("GTT Ufficiale", ignoreCase = true) ||
                    it.equals("BusOne Proxy", ignoreCase = true)
            }
        ) {
            return true
        }
        return sourceName.equals("GTT Ufficiale", ignoreCase = true) ||
            sourceName.equals("BusOne Proxy", ignoreCase = true)
    }

    /**
     * True when coordinates have genuinely progressed between distinct observations within
     * [windowSeconds] and the vehicle is not currently parked at a stationary anchor.
     */
    fun hasRecentPhysicalMovement(nowMillis: Long, windowSeconds: Long = 240L): Boolean {
        if (stationarySinceMillis != null) return false
        val movedAt = lastMovedAtMillis ?: return false
        val sinceMoveSec = ((nowMillis - movedAt) / 1000L).coerceAtLeast(0L)
        return sinceMoveSec < windowSeconds
    }

    fun freshness(nowMillis: Long): VehicleFreshness {
        val age = gpsAgeSeconds(nowMillis) ?: return VehicleFreshness.SLOW
        if (hasRecentPhysicalMovement(nowMillis) && age > 45L) {
            return VehicleFreshness.SLOW
        }
        return when {
            age <= 45L -> VehicleFreshness.LIVE
            age <= 240L -> VehicleFreshness.SLOW
            else -> VehicleFreshness.STALE
        }
    }

    /**
     * True when this vehicle operates on a Turin GTT tramway line or carries a tram fleet serial.
     */
    fun isTram(): Boolean =
        isTurinTramLine(lineCode) || isTramFleetNumber(label)
}

@Immutable
data class TransitStop(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val directionId: Int,
    val sequence: Int = 0,
) {
    val displayCode: String
        get() = stopCode.ifBlank { stopId }
}

@Immutable
data class FavoriteStop(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val lineCode: String,
    val directionId: Int,
    val terminusName: String? = null,
) {
    val displayCode: String
        get() = stopCode.ifBlank { stopId }

    fun toTransitStop(): TransitStop = TransitStop(
        stopId = stopId,
        stopCode = stopCode,
        name = name,
        lat = lat,
        lon = lon,
        directionId = directionId,
    )
}

@Immutable
data class StopArrival(
    val lineCode: String,
    val headsign: String,
    val arrivalEpochSeconds: Long,
    val isRealtime: Boolean,
    val delaySeconds: Int? = null,
    val vehicleId: String? = null,
    val tripId: String? = null,
    val sourceLabel: String = "GTT Live",
    /** Set only at a stop where the line calls both ways: the direction this vehicle takes. See [boardRows]. */
    val directionAtSharedStop: Int? = null,
    /**
     * GTT lists this live time under this destination too: at a stop served both ways it repeats every live time under
     * both. On a finished board it is set only if nothing proved which one is right, and [headsign] names both.
     */
    val otherPossibleHeadsign: String? = null,
) {
    fun minutesUntil(nowMillis: Long): Int {
        val diffMs = (arrivalEpochSeconds * 1000L) - nowMillis
        return (diffMs / 60_000L).toInt()
    }
}

@Immutable
data class TerminusDepartureInfo(
    val vehicleId: String,
    val stopId: String,
    val departureEpochSeconds: Long,
    val isRealtime: Boolean,
    val isExactVehicleTrip: Boolean,
    val delaySeconds: Int? = null,
) {
    fun minutesUntil(nowMillis: Long): Int {
        val diffMs = (departureEpochSeconds * 1000L) - nowMillis
        return (diffMs / 60_000L).toInt()
    }
}

@Immutable
data class RoutePattern(
    val id: String,
    val name: String,
    val directionId: Int,
    val segments: List<List<GeoPoint>>,
    val stops: List<TransitStop> = emptyList(),
) {
    val points: List<GeoPoint>
        get() = segments.flatten()

    /**
     * Returns the real human-readable terminus (capolinea) stop name for this direction.
     * Prefers the actual final stop name of the route (e.g. "Siccardi Cap", "Allamano Cap")
     * whenever the pattern has its ordered stop sequence, avoiding overly generic zone headsigns
     * like "Centro" or "Torino".
     */
    fun terminusName(): String? {
        val lastStop = if (stops.size >= 2) {
            stops.lastOrNull()?.name?.trim()
                ?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() || ch == '#' } }
        } else {
            null
        }
        if (lastStop != null) {
            return shortTurinPlaceName(lastStop)
        }

        val rawName = name.trim()
        val cleanedHeadsign = rawName
            .substringAfter(" to ", rawName)
            .substringAfter(" -> ", rawName)
            .replace(TAIL_TO_PARENS_REGEX, "")
            .trim()
        val isGeneric = cleanedHeadsign.isBlank() ||
            cleanedHeadsign.startsWith("Linea ", ignoreCase = true) ||
            cleanedHeadsign.contains(" - ") ||
            cleanedHeadsign.length <= 2
        val chosen = if (!isGeneric) {
            cleanedHeadsign
        } else {
            stops.lastOrNull()?.name?.trim().orEmpty()
        }
        return chosen.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
}

@Immutable
data class LineSummary(
    val lineCode: String,
    val rawRouteIds: Set<String>,
    val activeVehicleCount: Int,
)

/**
 * Lines that call at [stop]. By public code: GTT reuses the same numbers as internal ids of other stops, so the id only
 * counts for a stop without a code.
 */
fun List<StopSearchEntry>.linesCallingAt(stop: TransitStop): List<String> {
    val code = stop.stopCode.trim().substringAfterLast(":")
    val id = stop.stopId.trim().substringAfterLast(":")
    val entry = if (code.isNotEmpty()) {
        firstOrNull { it.stopCode.trim().equals(code, ignoreCase = true) }
    } else {
        firstOrNull { it.stopId.trim().substringAfterLast(":").equals(id, ignoreCase = true) }
    }
    return entry?.lines.orEmpty().filter { it.isNotBlank() }
}

/**
 * One list out of the [paths] a line can follow in one direction, each stop once. The first path keeps its order; a stop
 * found only on another one goes right after the stop that precedes it there, so the list still reads along the street.
 */
fun mergeStopSequences(paths: List<List<TransitStop>>): List<TransitStop> {
    fun key(stop: TransitStop) = stop.stopId.substringAfterLast(":")
    val merged = ArrayList<TransitStop>()
    val known = HashSet<String>()
    for (path in paths) {
        // A path that starts elsewhere: its first stops go before the first one it shares with the list
        val firstShared = path.firstOrNull { key(it) in known }
        var at = if (firstShared == null) merged.size else merged.indexOfFirst { key(it) == key(firstShared) }
        for (stop in path) {
            if (known.add(key(stop))) {
                merged.add(at, stop)
                at++
            } else {
                // Never backwards: a run that calls twice at a stop goes on from the second time
                at = maxOf(at, merged.indexOfFirst { key(it) == key(stop) } + 1)
            }
        }
    }
    return merged
}

/** GTT names a stop "Fermata 317 - SANTA RITA": with it no name ever began with what people type. */
private val GTT_STOP_NAME_PREFIX = Regex("^Fermata \\S+ - ")

@Immutable
data class StopSearchEntry(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val lines: List<String> = emptyList(),
    val headsigns: List<String> = emptyList(),
    val lineHeadsigns: Map<String, String> = emptyMap(),
) {
    // Pre-computed display & lowercase search fields (allocated once on background thread
    // when the stop index loads -> zero regexes & zero string allocations during scroll/search).
    val displayName: String = shortTurinPlaceName(name)
    val headsignSummary: String? = headsigns.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
    internal val searchCodeLower: String = stopCode.lowercase(java.util.Locale.ITALY)
    internal val searchNameLower: String = foldForSearch(name.replaceFirst(GTT_STOP_NAME_PREFIX, ""))
    internal val searchHeadLower: String = foldForSearch(
        buildString {
            append(headsigns.joinToString(" "))
            if (lineHeadsigns.isNotEmpty()) {
                append(' ')
                append(lineHeadsigns.values.distinct().joinToString(" "))
            }
        },
    )
    internal val searchLinesLower: List<String> = lines.map { it.lowercase(java.util.Locale.ITALY) }
    internal val searchLinesUpper: List<String> = lines.map { it.trim().uppercase().replace(" ", "") }
    private val normalizedLineHeadsigns: Map<String, String> = if (lineHeadsigns.isEmpty()) {
        emptyMap()
    } else {
        HashMap<String, String>(lineHeadsigns.size).apply {
            for ((k, v) in lineHeadsigns) {
                val nk = k.trim().uppercase().replace(" ", "")
                if (nk.isNotEmpty() && v.isNotBlank()) put(nk, v)
            }
        }
    }

    fun directionForLine(lineCode: String?): String? {
        val norm = lineCode?.trim()?.uppercase()?.replace(" ", "")?.takeIf { it.isNotEmpty() }
            ?: return headsignSummary
        return normalizedLineHeadsigns[norm] ?: headsignSummary
    }

    /**
     * Favourite on the first line of the stop, with the destination of that line. The first of [headsigns] may belong to
     * another one: 610 stops out of 5,129 on 24/12/2026 (stop 1005 read "Line 40 → Galimberti", where the 40 does not go).
     */
    fun toFavoriteStop(): FavoriteStop {
        val line = lines.firstOrNull().orEmpty()
        return FavoriteStop(
            stopId = stopId,
            stopCode = stopCode.ifBlank { stopId },
            name = name,
            lat = lat,
            lon = lon,
            lineCode = line,
            directionId = 0,
            // Not directionForLine: for a line without a known destination it falls back on those of the others
            terminusName = normalizedLineHeadsigns[line.trim().uppercase().replace(" ", "")]
                ?: headsigns.firstOrNull()?.takeIf { lines.size == 1 },
        )
    }

    fun toTransitStop(directionId: Int = 0): TransitStop = TransitStop(
        stopId = stopId,
        stopCode = stopCode.ifBlank { stopId },
        name = name,
        lat = lat,
        lon = lon,
        directionId = directionId,
        sequence = 0,
    )
}
