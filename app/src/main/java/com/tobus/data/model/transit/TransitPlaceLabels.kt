// Turin stop, terminus, headsign formatting, and search-folding helpers.
package com.tobus.data.model.transit

import com.tobus.core.isTurinMetroLine

private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
internal val TAIL_TO_PARENS_REGEX = Regex("\\s*\\(TO\\)\\s*$", RegexOption.IGNORE_CASE)
private val FERMATA_PREFIX_REGEX = Regex("^Fermata\\s+\\d+\\s*[-–:]\\s*", RegexOption.IGNORE_CASE)
private val NUMERIC_PREFIX_REGEX = Regex("^#?\\d{2,5}\\s*[-–:]\\s*")
private val LINEA_ARROW_PREFIX_REGEX = Regex("^Linea\\s+[A-Za-z0-9/]+\\s*(?:->|→)\\s*", RegexOption.IGNORE_CASE)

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

/**
 * Rows of [boardRows] in the order of the stop widget: the lines the user starred, then the others, each group by next
 * arrival. The line the stop was starred from no longer counts (02/01/2027): a favourite is a stop, not a stop of a line.
 */
fun favoriteLinesFirst(
    rows: List<Pair<String, List<StopArrival>>>,
    favoriteLines: Collection<String>,
): List<Pair<String, List<StopArrival>>> = rows.sortedWith(
    compareByDescending<Pair<String, List<StopArrival>>> { (line, _) -> isFavoriteLine(line, favoriteLines) }
        .thenBy { (_, arrivals) -> arrivals.first().arrivalEpochSeconds },
)

fun isFavoriteLine(line: String, favoriteLines: Collection<String>): Boolean =
    favoriteLines.any { it.trim().equals(line.trim(), ignoreCase = true) }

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
