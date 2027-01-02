package com.tobus.ui.arrivalalerts

import com.tobus.core.GttIdentifiers
import com.tobus.core.lineNameContains
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import java.util.UUID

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

internal sealed interface AlertRuleSaveOutcome {
    data class Invalid(val message: String, val inFirstStep: Boolean) : AlertRuleSaveOutcome
    data class Valid(val rule: StopArrivalAlertRule) : AlertRuleSaveOutcome
}

internal fun validateAndBuildAlertRule(
    initialRule: StopArrivalAlertRule?,
    selectedLine: String,
    selectedStop: TransitStop?,
    selectedTerminus: String?,
    selectedDays: Set<Int>,
    defaultWindow: TimeWindow,
    usePerDayWindows: Boolean,
    perDayWindows: Map<Int, TimeWindow>,
    leadMinutes: Int,
    notifyAllBusesInWindow: Boolean,
): AlertRuleSaveOutcome {
    if (GttIdentifiers.isNonLiveTrackedLine(selectedLine)) {
        return AlertRuleSaveOutcome.Invalid(
            tr(
                "La linea Metro non è tracciata in tempo reale da GTT e non può essere usata per gli avvisi Live.",
                "The Metro line is not tracked in real time by GTT and cannot be used for Live alerts.",
            ),
            true,
        )
    }
    if (selectedLine.isBlank() || selectedStop == null) {
        return AlertRuleSaveOutcome.Invalid(
            if (selectedLine.isBlank()) {
                tr("Seleziona prima una linea e una fermata.", "Please select a line and a stop first.")
            } else {
                tr("Scegli anche la fermata da seguire.", "Choose the stop to follow too.")
            },
            true,
        )
    }
    if (selectedDays.isEmpty()) {
        return AlertRuleSaveOutcome.Invalid(
            tr("Seleziona almeno un giorno della settimana.", "Select at least one day of the week."),
            false,
        )
    }
    if (!usePerDayWindows && !defaultWindow.isValid()) {
        return AlertRuleSaveOutcome.Invalid(
            tr(
                "L'orario di fine deve essere almeno 5 minuti dopo l'inizio.",
                "End time must be at least 5 minutes after start time.",
            ),
            false,
        )
    }
    if (usePerDayWindows) {
        val invalidDay = selectedDays.sorted().firstOrNull { d ->
            !(perDayWindows[d] ?: defaultWindow).isValid()
        }
        if (invalidDay != null) {
            return AlertRuleSaveOutcome.Invalid(
                tr(
                    "Controlla la fascia di ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)} (minimo 5 minuti).",
                    "Check ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)}'s window (at least 5 minutes).",
                ),
                false,
            )
        }
    }
    val rule = StopArrivalAlertRule(
        id = initialRule?.id ?: UUID.randomUUID().toString(),
        enabled = initialRule?.enabled ?: true,
        lineCode = selectedLine.trim().uppercase(),
        stopId = selectedStop.stopId,
        stopCode = selectedStop.displayCode,
        stopName = selectedStop.name,
        directionId = selectedStop.directionId,
        terminusName = selectedTerminus,
        lat = selectedStop.lat,
        lon = selectedStop.lon,
        daysOfWeek = selectedDays,
        defaultWindow = defaultWindow,
        usePerDayWindows = usePerDayWindows,
        perDayWindows = if (usePerDayWindows) {
            selectedDays.associateWith { d -> perDayWindows[d] ?: defaultWindow }
        } else {
            emptyMap()
        },
        leadMinutes = leadMinutes,
        notifyAllBusesInWindow = notifyAllBusesInWindow,
    )
    return AlertRuleSaveOutcome.Valid(rule)
}
