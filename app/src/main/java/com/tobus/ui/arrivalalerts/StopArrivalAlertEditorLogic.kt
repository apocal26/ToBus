package com.tobus.ui.arrivalalerts

import com.tobus.core.GttIdentifiers
import com.tobus.core.lineNameContains
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern

/** Pure filtering and rule-building helpers for [StopArrivalAlertEditorSheet]. */
internal fun buildAlertDirectionOptions(
    loadedPatterns: List<RoutePattern>,
): List<Pair<Int, RoutePattern>> = loadedPatterns
    .groupBy { it.directionId }
    .entries
    .sortedBy { it.key }
    .map { (dirId, pats) ->
        val main = pats.maxByOrNull { it.stops.size } ?: pats.first()
        dirId to main
    }

internal fun filterNonMetroFavoriteLines(favoriteLines: List<String>): List<String> = favoriteLines
    .map { it.trim().uppercase() }
    .filter { it.isNotEmpty() && !GttIdentifiers.isNonLiveTrackedLine(it) }
    .distinct()

internal fun filterAlertEditorLines(
    allLines: List<LineSummary>,
    nonMetroFavoriteLines: List<String>,
    trimmedLineQuery: String,
    isMetroQuery: Boolean,
): List<String> {
    if (trimmedLineQuery.isEmpty() || isMetroQuery) {
        return emptyList()
    }
    val catalogMatches = allLines
        .asSequence()
        .map { it.lineCode.trim().uppercase() }
        .filter { it.isNotEmpty() && !GttIdentifiers.isNonLiveTrackedLine(it) }
        .filter { lineNameContains(it, trimmedLineQuery) }
        .toList()
    val favMatches = nonMetroFavoriteLines.filter {
        lineNameContains(it, trimmedLineQuery)
    }
    return (favMatches + catalogMatches)
        .distinctBy { it.uppercase() }
        .sortedWith(
            compareBy<String> { !it.equals(trimmedLineQuery, ignoreCase = true) }
                .thenBy { !it.startsWith(trimmedLineQuery, ignoreCase = true) }
                .thenComparator(GttIdentifiers::compareLineCodes),
        )
        .take(24)
}
