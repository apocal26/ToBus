// Derived state, accent colors, and grouped arrival rows for SelectedStopArrivalsCard.
package com.tobus.ui.stopcard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.tobus.core.isTurinMetroLine
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.boardRows
import com.tobus.data.model.transit.shortTurinPlaceName
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal data class StopArrivalsCardValues(
    val badgeAccent: Color,
    val onBadgeAccent: Color,
    val clockFormat: SimpleDateFormat,
    val displayStopName: String,
    val shortTerminus: String?,
    val canOpenInMaps: Boolean,
    val hasImminentArrival: Boolean,
    val isMetroStop: Boolean,
    val groupedLines: List<Pair<String, List<StopArrival>>>,
    val isServedBothWays: Boolean,
)

@Composable
internal fun rememberStopArrivalsCardValues(
    stop: TransitStop,
    terminusName: String?,
    selectedLine: String,
    arrivals: List<StopArrival>,
    nowMillis: Long,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette,
    isStopOnTrackedLine: Boolean,
): StopArrivalsCardValues {
    val isAltDir = colorByDirection && stop.directionId == 1
    val badgeAccent = if (isAltDir) {
        Color(routeColorPalette.secondaryArgb)
    } else {
        Color(routeColorPalette.primaryArgb)
    }
    val onBadgeAccent = if (isAltDir) {
        Color(routeColorPalette.onSecondaryArgb)
    } else {
        Color(routeColorPalette.onPrimaryArgb)
    }
    val clockFormat = remember {
        SimpleDateFormat("HH:mm", Locale.ITALY).apply {
            timeZone = TimeZone.getTimeZone("Europe/Rome")
        }
    }
    val displayStopName = remember(stop.name) { shortTurinPlaceName(stop.name) }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val canOpenInMaps = remember(stop.lat, stop.lon) { hasValidStopCoordinates(stop.lat, stop.lon) }
    val hasImminentArrival = remember(arrivals, nowMillis) {
        arrivals.any { it.isRealtime && it.minutesUntil(nowMillis) <= 2 }
    }
    val isMetroStop = remember(stop.name, stop.displayCode, selectedLine, isStopOnTrackedLine, arrivals) {
        stop.name.trim().startsWith("METRO", ignoreCase = true) ||
            stop.displayCode.trim().toIntOrNull() in 8200..8299 ||
            (isStopOnTrackedLine && isTurinMetroLine(selectedLine)) ||
            arrivals.any { isTurinMetroLine(it.lineCode) }
    }

    // Group arrivals cleanly by board row (tracked line first, then by earliest arrival)
    val groupedLines = remember(arrivals, selectedLine) {
        boardRows(arrivals)
            .map { (line, list) -> line to list.take(4) }
            .sortedWith(
                compareByDescending<Pair<String, List<StopArrival>>> {
                    it.first.equals(selectedLine, ignoreCase = true)
                }.thenBy { it.second.firstOrNull()?.arrivalEpochSeconds ?: Long.MAX_VALUE },
            )
    }

    // The line has two rows, one per destination: a single one in the header would follow the next vehicle and change by
    // itself (every metro station)
    val isServedBothWays = remember(groupedLines, selectedLine) {
        val lines = groupedLines.map { it.first }
        val headerLine = lines.firstOrNull { it.equals(selectedLine, ignoreCase = true) } ?: lines.distinct().singleOrNull()
        lines.count { it == headerLine } > 1
    }

    return StopArrivalsCardValues(
        badgeAccent = badgeAccent,
        onBadgeAccent = onBadgeAccent,
        clockFormat = clockFormat,
        displayStopName = displayStopName,
        shortTerminus = shortTerminus,
        canOpenInMaps = canOpenInMaps,
        hasImminentArrival = hasImminentArrival,
        isMetroStop = isMetroStop,
        groupedLines = groupedLines,
        isServedBothWays = isServedBothWays,
    )
}
