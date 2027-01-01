package com.tobus.core

/**
 * Canonical Turin GTT line, vehicle fleet, and trip identifiers shared across feeds,
 * timetable lookups, preferences, widgets, and UI without depending on the protobuf parser.
 */
object GttIdentifiers {

    const val LINE_CODE_METRO = "METRO"

    fun isNonLiveTrackedLine(lineCode: String): Boolean {
        return normalizeGttLineCode(lineCode) == LINE_CODE_METRO
    }

    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val COMPACT_BARRATO_REGEX = Regex("^([0-9]+[A-Z]?)\\s*BARR(?:AT[OA])?$")
    private val LEADING_ZERO_ALPHA_NUM_REGEX = Regex("^([A-Z])0+([1-9][0-9]*[A-Z/+]*)$")
    internal val PLUS_NAMED_LINES = setOf("13B", "68B")
    private val SINGLE_ALPHA_SINGLE_DIGIT_REGEX = Regex("^([A-Z])([1-9])$")

    /**
     * Canonicalizes a Turin GTT route identifier or short name across every feed
     * (GTFS Static `routes.txt`, GTFS-RT VehiclePositions/TripUpdates/Alerts, MaTO GraphQL,
     * MaTO MQTT, GTT Palina):
     * - Strips operator prefixes (`gtt:17BU` -> `17B`, `1:17/` -> `17B`)
     * - Collapses GTT spacing variants (`17 /` -> `17B`, `13 +` -> `13B`, `STAR 1` -> `ST1`,
     *   `16 CS` -> `16CS`, `16 CD` -> `16CD`, `VE 1` -> `VE1`, `M1 S` -> `M1S`) while preserving
     *   multi-word descriptive names (`VENARIA EXPRESS`, `DORA FLY`)
     * - Unifies Turin Metro (`M1`, `M1U`, `M1F`, `METRO`, `METROPOLITANA` -> `METRO`, preserving `M1S`)
     * - Strips GTT service suffixes (`UF` Urbano Festivo, `U` Urbano, `F` Festivo on numbered/variant
     *   lines like `12F`/`17BF`/`10NF`/`13+F`/`16CSF`/`M1SF`/`STAR1F`, `E` Extraurbano/Estivo on
     *   numeric/barrata/plus lines like `1510E`/`265E`/`12E`/`17BE`/`13+E`)
     * - Unifies barrata notation (`17/`, `17/U`, `17/F`, `17 BARRATO`, `17BU`, `17BF` -> `17B`)
     * - Drops redundant leading zeros on numeric (`04` -> `4`) and Night Buster (`W01` -> `W1`,
     *   `S04` -> `S4`, `N04` -> `N4`) codes.
     */
    fun normalizeGttLineCode(rawRouteId: String): String {
        var s = rawRouteId.trim().substringAfterLast(":").trim().uppercase()
        if (s.isEmpty()) return "?"

        // Normalize internal spacing
        if (s.contains(' ') || s.contains('\t')) {
            s = MULTI_SPACE_REGEX.replace(s, " ")
                .replace(" /", "/")
                .replace("/ ", "/")
                .replace(" +", "+")
                .replace("+ ", "+")
        }

        // Handle explicit "17 BARRATO" / "17 BARR" notation
        COMPACT_BARRATO_REGEX.matchEntire(s)?.let { match ->
            s = "${match.groupValues[1]}B"
        }

        // Collapse compact spaced alphanumeric GTT codes (e.g. "STAR 1", "16 CS", "M 1", "VE 1")
        // without collapsing multi-word names that have no digits (e.g. "VENARIA EXPRESS").
        if (s.contains(' ') && s.any { it.isDigit() }) {
            val tokens = s.split(' ')
            if (tokens.all { it.isNotEmpty() && it.length <= 4 }) {
                s = tokens.joinToString("")
            }
        }

        if (s == "M1" || s == "M1U" || s == "M1F" || s == "M1UF" ||
            s == "METRO" || s == "METROPOLITANA"
        ) {
            return LINE_CODE_METRO
        }
        if (s == "BLU") return s

        // Strip GTT service-type suffixes (UF, U, F, E)
        s = when {
            s.length >= 3 && s.endsWith("UF") && s.dropLast(2).any { it.isDigit() } ->
                s.dropLast(2)
            s.length >= 2 && s.endsWith("U") ->
                s.dropLast(1)
            s.length >= 2 && s.endsWith("F") && s.dropLast(1).any { it.isDigit() } ->
                s.dropLast(1)
            s.length >= 2 && s.endsWith("E") -> {
                val prefix = s.dropLast(1)
                val isStrippableE = prefix.all { it.isDigit() } ||
                    (prefix.length >= 2 &&
                        (prefix.endsWith("B") || prefix.endsWith("/") || prefix.endsWith("+")) &&
                        prefix.dropLast(1).all { it.isDigit() })
                if (isStrippableE) prefix else s
            }
            else -> s
        }

        // Convert trailing slash barrata notation (17/, 5/, 58/, 72/, N1/) to canonical B (17B, 5B...)
        if (s.length >= 2 && s.endsWith("/") && s.dropLast(1).any { it.isDigit() }) {
            s = s.dropLast(1) + "B"
        }

        // One line, two names inside GTT's own GTFS: route_id "13BU"/"68BU"/"ST1U" (used by every live feed)
        // but route_short_name "13+"/"68+"/"STAR 1" (used by timetables, stop search and MaTO).
        // The live code wins: with the other one, a line opened from the stop search showed no vehicles.
        // What people read is decided separately by lineDisplayName().
        if (s.length >= 2 && s.endsWith("+") && s.dropLast(1).all { it.isDigit() }) {
            s = s.dropLast(1) + "B"
        } else if (s.length > 4 && s.startsWith("STAR") && s.drop(4).all { it.isDigit() }) {
            s = "ST" + s.drop(4)
        }

        // Normalize redundant leading zeros (04 -> 4, W01 -> W1, S04 -> S4, N04 -> N4, M01 -> METRO)
        if (s.length > 1 && s.all { it.isDigit() } && s.startsWith('0')) {
            s = s.trimStart('0').ifEmpty { "0" }
        } else {
            LEADING_ZERO_ALPHA_NUM_REGEX.matchEntire(s)?.let { match ->
                s = "${match.groupValues[1]}${match.groupValues[2]}"
            }
        }

        return if (s == "M1") LINE_CODE_METRO else s
    }

    /**
     * Alternate feed query names to try when querying MaTO GraphQL, OpenStreetMap Overpass,
     * or MaTO MQTT if the canonical code (e.g. `17B`, `METRO`, `ST1`, `16CS`, `W1`) is
     * indexed under its display/padded shortName (`17/`, `M1`, `STAR 1`, `16 CS`, `W01`).
     */
    fun alternateFeedQueryCodes(canonicalLineCode: String): List<String> {
        val code = normalizeGttLineCode(canonicalLineCode)
        if (code.isEmpty() || code == "?") return emptyList()
        val alts = LinkedHashSet<String>(3)
        if (code == LINE_CODE_METRO) {
            alts.add("M1")
        }
        if (code.length >= 2 && code.endsWith("B") && code.dropLast(1).any { it.isDigit() }) {
            // "13+" and "68+" are the only two lines GTT writes with a plus instead of a slash.
            if (code in PLUS_NAMED_LINES) alts.add(code.dropLast(1) + "+")
            alts.add(code.dropLast(1) + "/")
        }
        if (code.startsWith("ST") && code.length > 2 && code.drop(2).all { it.isDigit() }) {
            alts.add("STAR ${code.drop(2)}")
        }
        if ((code.endsWith("CS") || code.endsWith("CD")) &&
            code.length >= 3 &&
            code.dropLast(2).all { it.isDigit() }
        ) {
            alts.add("${code.dropLast(2)} ${code.takeLast(2)}")
        }
        SINGLE_ALPHA_SINGLE_DIGIT_REGEX.matchEntire(code)?.let { match ->
            alts.add("${match.groupValues[1]}0${match.groupValues[2]}")
        }
        alts.remove(code)
        return alts.toList()
    }

    /**
     * Canonicalizes a Turin/GTT vehicle identifier across all feeds (MaTO MQTT, MaTO GraphQL,
     * GTT Official GTFS-RT, BusOne Proxy, and TripUpdates):
     * - Strips operator prefixes (`gtt:9320U` -> `9320U`)
     * - Strips GTT urban/festivo/night service suffixes attached to numeric fleet matricole
     *   (`9320U` -> `9320`, `9320UF` -> `9320`, `9320F` -> `9320`, `9320E` -> `9320`)
     * - Trims redundant leading zeros on purely numeric fleet numbers (`0805` -> `805`)
     * - Preserves fallback trip IDs or special alphanumeric IDs (`T88421`, `TR1234`) intact.
     */
    private val GTT_ELECTRIC_E_SERIES_REGEX = Regex("^(3[0-9]|4[0-9]|5[0-7])E$")

    fun canonicalFleetId(rawId: String?): String {
        var s = rawId?.trim()?.substringAfterLast(":")?.trim().orEmpty()
        if (s.isEmpty() || s.equals("null", ignoreCase = true)) return ""
        val upper = s.uppercase()
        s = when {
            GTT_ELECTRIC_E_SERIES_REGEX.matches(upper) -> upper
            upper.length >= 4 && upper.endsWith("UF") && upper.dropLast(2).all { it.isDigit() } ->
                upper.dropLast(2)
            upper.length >= 3 &&
                (upper.endsWith("U") || upper.endsWith("F") || upper.endsWith("E")) &&
                upper.dropLast(1).all { it.isDigit() } ->
                upper.dropLast(1)
            else -> s
        }
        if (s.length > 1 && s.all { it.isDigit() } && s.startsWith('0')) {
            s = s.trimStart('0').ifEmpty { "0" }
        }
        return s
    }

    fun normalizeTripId(rawTripId: String?): String? {
        val clean = rawTripId?.trim()?.substringAfterLast(":")?.trim()
        return clean?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    /**
     * Returns true when [rawId] resolves to a real physical GTT fleet number (2..6 digits, e.g. 790,
     * 9320, 11200, or electric E-series 30E..57E) rather than a fallback tripId (`T88421`, `TR1234`).
     */
    fun isPhysicalFleetId(rawId: String?): Boolean {
        val c = canonicalFleetId(rawId)
        return (c.length in 2..6 && c.all { it.isDigit() }) || GTT_ELECTRIC_E_SERIES_REGEX.matches(c)
    }

    fun compareLineCodes(a: String, b: String): Int {
        val isMetroA = a.equals(LINE_CODE_METRO, ignoreCase = true)
        val isMetroB = b.equals(LINE_CODE_METRO, ignoreCase = true)
        if (isMetroA && !isMetroB) return -1
        if (!isMetroA && isMetroB) return 1
        val numA = extractLeadingInt(a)
        val numB = extractLeadingInt(b)
        return when {
            numA != null && numB != null -> {
                val cmp = numA.compareTo(numB)
                if (cmp != 0) cmp else a.compareTo(b)
            }
            numA != null -> -1
            numB != null -> 1
            else -> a.compareTo(b)
        }
    }

    private fun extractLeadingInt(code: String): Int? {
        var idx = 0
        while (idx < code.length && code[idx].isDigit()) idx++
        return if (idx > 0) code.substring(0, idx).toIntOrNull() else null
    }
}
