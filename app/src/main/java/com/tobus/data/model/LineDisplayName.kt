package com.tobus.data.model

import com.tobus.data.network.GtfsRtProtobufParser

/**
 * Line name to show to people. Everything else (feeds, favorites, widgets, alerts, backups) keeps using the code.
 *
 * GTT feeds call the two STAR lines "ST1" and "ST2", while signs, timetables and the stop board say "STAR 1" and
 * "STAR 2": the short code could be mistaken for another line. Use this for every visible text, never as a key.
 */
fun lineDisplayName(lineCode: String): String {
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
