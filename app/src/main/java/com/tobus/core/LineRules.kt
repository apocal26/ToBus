package com.tobus.core

/**
 * Transit mode classification (bus, tram, metro) and canonical Turin GTT tramway line list.
 */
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
    val normalized = GttIdentifiers.normalizeGttLineCode(raw)
    return normalized in TURIN_TRAM_LINE_CODES
}

fun isTurinMetroLine(lineCode: String?): Boolean {
    val raw = lineCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return GttIdentifiers.normalizeGttLineCode(raw) == GttIdentifiers.LINE_CODE_METRO
}

fun transitLineMode(lineCode: String?): TransitLineMode = when {
    isTurinMetroLine(lineCode) -> TransitLineMode.METRO
    isTurinTramLine(lineCode) -> TransitLineMode.TRAM
    else -> TransitLineMode.BUS
}
