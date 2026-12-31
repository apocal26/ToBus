package com.tobus.core

import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser

/**
 * Line name to show to people. Everything else (feeds, favorites, widgets, alerts, backups) keeps using the code.
 *
 * GTT feeds call the two STAR lines "ST1" and "ST2", while signs, timetables and the stop board say "STAR 1" and
 * "STAR 2": the short code could be mistaken for another line. The same with the "barrate": the feeds say 17B, 58B and
 * 68B, the stop and the bus say 17/, 58/ and 68+. Whoever looks for a "68B" at the stop does not find it (checked on all
 * the 215 lines of the timetable of 29/12/2026). Use this for every visible text, never as a key.
 */
fun lineDisplayName(lineCode: String): String {
    if (lineCode.length >= 2 && (lineCode.last() == 'B' || lineCode.last() == 'b') && lineCode[lineCode.length - 2].isDigit()) {
        return lineCode.dropLast(1) + if (lineCode.uppercase() in GtfsRtProtobufParser.PLUS_NAMED_LINES) "+" else "/"
    }
    if (!lineCode.startsWith("ST", ignoreCase = true)) return lineCode // all other lines: no work, same text
    return when (lineCode.trim().uppercase()) {
        "ST1", "STAR1" -> "STAR 1"
        "ST2", "STAR2" -> "STAR 2"
        else -> lineCode
    }
}

/**
 * True when what the user typed is part of the code ("ST1") or of the visible name ("star 1", "star1"), or is
 * another way GTT writes the same line ("13+" on signs for code 13B, "17/" for 17B).
 */
fun lineNameContains(lineCode: String, query: String): Boolean {
    if (lineCode.contains(query, ignoreCase = true)) return true
    if (query.isNotBlank() && GtfsRtProtobufParser.normalizeGttLineCode(query) == lineCode) return true
    val name = lineDisplayName(lineCode)
    return name != lineCode &&
        name.replace(" ", "").contains(query.filterNot { it.isWhitespace() }, ignoreCase = true)
}
