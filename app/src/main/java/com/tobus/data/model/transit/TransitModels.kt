package com.tobus.data.model.transit

import androidx.compose.runtime.Immutable
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer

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

private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
private val TAIL_TO_PARENS_REGEX = Regex("\\s*\\(TO\\)\\s*$", RegexOption.IGNORE_CASE)
private val FERMATA_PREFIX_REGEX = Regex("^Fermata\\s+\\d+\\s*[-–:]\\s*", RegexOption.IGNORE_CASE)
private val NUMERIC_PREFIX_REGEX = Regex("^#?\\d{2,5}\\s*[-–:]\\s*")
private val LINEA_ARROW_PREFIX_REGEX = Regex("^Linea\\s+[A-Za-z0-9/]+\\s*(?:->|→)\\s*", RegexOption.IGNORE_CASE)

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
        isTurinTramLine(lineCode) || GttFleetAnalyzer.isTramFleetNumber(label)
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

/**
 * Returns true when a direction/headsign label is too generic (e.g. "Centro", "Torino", "Linea 5")
 * to tell a commuter the actual terminus stop name (such as "Siccardi Cap").
 */
private val GENERIC_DIRECTION_ZONES = setOf(
    "centro",
    "torino",
    "torino centro",
    "nord",
    "sud",
    "est",
    "ovest",
    "andata",
    "ritorno",
    "circolare",
    "mirafiori",
    "mirafiori nord",
    "mirafiori sud",
    "grugliasco",
    "collegno",
    "orbassano",
    "moncalieri",
    "nichelino",
    "venaria",
    "settimo",
    "rivoli",
    "beinasco",
    "san mauro",
)

fun isGenericDirectionLabel(raw: String?): Boolean {
    val cleaned = raw?.trim()?.replace(WHITESPACE_COLLAPSE_REGEX, " ")?.lowercase(java.util.Locale.ITALY)
        ?: return true
    if (cleaned.isEmpty() || cleaned == "?" || cleaned.startsWith("linea ")) return true
    return cleaned in GENERIC_DIRECTION_ZONES
}

enum class TransitLineMode {
    BUS,
    TRAM,
    METRO,
}

/**
 * Canonical Turin GTT tramway lines (regular and barrata routes).
 * Note: night/bus variants like 10N, 13N and 13B (signed "13+", route_type 3 in the GTFS)
 * are intentionally excluded because operated by bus.
 */
val TURIN_TRAM_LINE_CODES: Set<String> = setOf(
    "3", "3B",
    "4", "4B",
    "7",
    "9", "9B",
    "10", "10B",
    "13",
    "15", "15B",
    "16", "16CS", "16CD",
)

fun isTurinTramLine(lineCode: String?): Boolean {
    val raw = lineCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val normalized = com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw)
    return normalized in TURIN_TRAM_LINE_CODES
}

fun isTurinMetroLine(lineCode: String?): Boolean {
    val raw = lineCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.normalizeGttLineCode(raw) ==
        com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.LINE_CODE_METRO
}

/**
 * Arrivals of a stop as the rows of its board: one per line, or one per destination where the line calls both ways at the
 * same stop. That is every metro station (one code for both platforms) and a few bus stops: under a single heading the
 * passenger could not tell which train goes where. Elsewhere headsigns are not compared, because the sources give
 * different names to the same direction ("Gorizia Cap" and "Rivalta, Transita San Luigi").
 */
fun boardRows(arrivals: List<StopArrival>): List<Pair<String, List<StopArrival>>> = arrivals
    .groupBy { arrival ->
        val line = arrival.lineCode.trim().uppercase()
        val destination = when {
            isTurinMetroLine(line) -> metroDestination(arrival)
            else -> arrival.directionAtSharedStop?.toString()
        }
        line to destination
    }
    .map { (row, rowArrivals) -> row.first to rowArrivals.sortedBy { it.arrivalEpochSeconds } }

/** Short name of both destinations of a live time that may belong to either, for example "Rivalta / Moncalieri". */
fun eitherDestination(first: String, second: String): String {
    fun town(raw: String) = shortTurinPlaceName(raw.substringBefore(','))
    val names = listOf(first, second)
    return names.map(::town).distinct().takeIf { it.size == 2 }?.joinToString(" / ")
        ?: names.joinToString(" / ", transform = ::shortTurinPlaceName)
}

/**
 * [headsign] as written next to the badge of its line. The metro badge already says "METRO", and in a narrow widget
 * "Metro Bengasi" and "Metro Fermi" were both cut to "Metro…".
 */
fun headsignBesideLineBadge(lineCode: String, headsign: String): String =
    if (isTurinMetroLine(lineCode)) headsign.replaceFirst(METRO_PREFIX_REGEX, "") else headsign

private val METRO_PREFIX_REGEX = Regex("^metro\\s+", RegexOption.IGNORE_CASE)

/** Destination of a metro train, `null` if the source does not name it. */
fun metroDestination(arrival: StopArrival): String? =
    arrival.headsign.takeUnless(::isGenericDirectionLabel)?.let(::shortTurinPlaceName)?.uppercase()

fun transitLineMode(lineCode: String?): TransitLineMode = when {
    isTurinMetroLine(lineCode) -> TransitLineMode.METRO
    isTurinTramLine(lineCode) -> TransitLineMode.TRAM
    else -> TransitLineMode.BUS
}

/**
 * Formats ALL-CAPS Turin GTT stop/terminus labels into clean readable Title Case
 * while preserving abbreviations like FS, GTT, M1 and already mixed-case names.
 */
private val TURIN_KEEP_UPPER = setOf(
    "FS", "GTT", "M1", "TO",
    "II", "III", "IV", "VI", "VII", "VIII", "IX",
    "XI", "XII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX",
    "XX", "XXI", "XXII", "XXIII", "XXIV", "XXV",
)
private val TURIN_SMALL_WORDS = setOf("di", "da", "del", "della", "delle", "dei", "degli", "dello", "in", "su", "per", "a", "e", "al", "alla", "alle", "ai")
private val TURIN_ITALIAN_ABBR = mapOf(
    "p.za" to "P.za",
    "c.so" to "C.so",
    "l.go" to "L.go",
    "v.le" to "V.le",
    "s.ta" to "S.ta",
)

fun formatTurinLabel(raw: String): String {
    val trimmed = raw.trim().replace(WHITESPACE_COLLAPSE_REGEX, " ")
    if (trimmed.isEmpty()) return trimmed
    if (trimmed.contains(',')) {
        val formattedParts = trimmed.split(",")
            .map { formatTurinLabel(it) }
            .filter { it.isNotEmpty() }
        if (formattedParts.isNotEmpty()) {
            return formattedParts.joinToString(", ")
        }
    }
    val hasLower = trimmed.any { it.isLowerCase() }
    if (hasLower) return withFinalAccents(trimmed)

    return withFinalAccents(trimmed).split(" ").mapIndexed { idx, token ->
        val lower = token.lowercase()
        when {
            lower in TURIN_ITALIAN_ABBR -> TURIN_ITALIAN_ABBR.getValue(lower)
            token in TURIN_KEEP_UPPER -> token
            idx > 0 && lower in TURIN_SMALL_WORDS -> lower
            else -> {
                // Handle apostrophes (e.g., D'AZEGLIO -> D'Azeglio, L'UNIONE -> L'Unione) and slashes/hyphens
                val sb = StringBuilder(lower.length)
                var capNext = true
                for (ch in lower) {
                    if (capNext && ch.isLetter()) {
                        sb.append(ch.titlecaseChar())
                        capNext = false
                    } else {
                        sb.append(ch)
                        if (ch == '\'' || ch == '-' || ch == '/' || ch == '.') {
                            capNext = true
                        }
                    }
                }
                sb.toString()
            }
        }
    }.joinToString(" ")
}

/**
 * GTT writes the accent of a last letter as an apostrophe in most names ("CITTA' GIARDINO", 1500 times in the timetable of
 * 31/12/2026) and properly in others ("LIBERTÀ"). Always the grave one, as GTT does where it writes it ("CUORGNÈ").
 * "CA' ROSSA" and "PO'" are cut words: their apostrophe is right.
 */
private fun withFinalAccents(label: String): String {
    if ('\'' !in label) return label
    return FINAL_APOSTROPHE_REGEX.replace(label) { match ->
        val word = match.groupValues[1]
        if (word.uppercase() in CUT_WORDS) match.value else word.dropLast(1) + GRAVE.getValue(word.last())
    }
}

private val FINAL_APOSTROPHE_REGEX = Regex("(\\p{L}*[aeiouAEIOU])'(?![\\p{L}\\p{N}])")
private val CUT_WORDS = setOf("CA", "PO", "DE", "MO")
private val GRAVE = mapOf(
    'a' to 'à', 'e' to 'è', 'i' to 'ì', 'o' to 'ò', 'u' to 'ù',
    'A' to 'À', 'E' to 'È', 'I' to 'Ì', 'O' to 'Ò', 'U' to 'Ù',
)

/**
 * Destination written on a row of the board: the one of its next vehicle. The sources name the same place in two ways, the
 * last stop ("PORTA PALAZZO EST") and the timetable ("CIRCOLARE DESTRA, PORTA PALAZZO"): when the row has both, the
 * timetable one, or the name would change by itself when that vehicle leaves (16CD at 199, 31/12/2026). Two different
 * places are never swapped: a run that ends earlier keeps its own.
 */
fun rowHeadsign(rowArrivals: List<StopArrival>): String? {
    val known = rowArrivals.map { it.headsign.trim() }.filterNot(::isGenericDirectionLabel)
    val next = known.firstOrNull() ?: return null
    if (',' in next) return next
    val nextPlace = next.uppercase()
    return known.firstOrNull { other ->
        val place = other.substringAfter(',', "").trim().uppercase()
        place.length >= 4 && (nextPlace == place || nextPlace.startsWith("$place "))
    } ?: next
}

/**
 * Cleans non-essential boilerplate from Turin GTT stop/terminus names while ALWAYS preserving
 * the exact recognizable stop/capolinea name:
 * - "SICCARDI CAP" -> "Siccardi Cap" (keeps "Cap"!)
 * - "Fermata 3284 - POLITECNICO" -> "Politecnico"
 * - "CENTRO, Via Siccardi" -> "Via Siccardi" (never discards the street to show generic "Centro")
 * - "TORINO, Piazza Arbarello" -> "Piazza Arbarello"
 * - "MIRAFIORI NORD, Via Allason" -> "Mirafiori Nord, Via Allason"
 */
fun shortTurinPlaceName(raw: String): String {
    val stripped = raw.trim()
        .replace(FERMATA_PREFIX_REGEX, "")
        .replace(NUMERIC_PREFIX_REGEX, "")
        .replace(LINEA_ARROW_PREFIX_REGEX, "")
        .replace(TAIL_TO_PARENS_REGEX, "")
        .trim()
    val formatted = formatTurinLabel(stripped)
    val commaIdx = formatted.indexOf(',')
    if (commaIdx > 0) {
        val left = formatted.substring(0, commaIdx).trim()
        val right = formatted.substring(commaIdx + 1).trim()
        val leftLower = left.lowercase(java.util.Locale.ITALY)
        if (right.length >= 3 && (leftLower == "torino" || leftLower == "centro" || leftLower == "torino centro")) {
            return right
        }
    }
    return formatted
}

/**
 * Stop name for rows that already show the pole number next to it. GTT writes the number inside almost every name
 * ("Fermata 39 - PORTA NUOVA", 7057 stops out of 7082 on 24/12/2026): repeated, it pushed the useful part out of the row.
 */
fun stopNameLabel(raw: String): String = shortTurinPlaceName(raw).ifBlank { formatTurinLabel(raw) }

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

/**
 * [text] as it is compared in a search: lowercase, without accents or apostrophes. GTT writes both "CIRIÈ" and "CIRIE'",
 * people type "cirie", and some keyboards insert a curly apostrophe: 137 stops out of 5129 could not be found with it.
 */
fun foldForSearch(text: String): String {
    val lower = text.lowercase(java.util.Locale.ITALY)
    // Most names are plain ASCII: no normalizer for them, the whole index is built in one go
    val plain = if (lower.all { it.code < 128 }) {
        lower
    } else {
        java.text.Normalizer.normalize(lower, java.text.Normalizer.Form.NFD)
    }
    return plain.filterNot { it in "'\u2018\u2019\u02BC`\u00B4" || Character.getType(it) == Character.NON_SPACING_MARK.toInt() }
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
