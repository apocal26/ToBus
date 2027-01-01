package com.tobus.ui.onboarding

import com.tobus.data.model.fleet.GttHistoricTrams
import com.tobus.core.haversineMeters
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.data.preferences.ToBusPreferences
import java.util.Locale
import kotlin.math.roundToInt

/** One fact printed on the slip under the hidden pass. */
internal data class PassCuriosity(val title: String, val text: String)

private const val FRESH_FEED_MS = 3 * 60_000L
private const val DAY_MS = 86_400_000L

/** Historic single cars that still run in Turin: the ones [GttFleetAnalyzer.resolveHistoricTramInfo] tells the year of. */
private val HISTORIC_CARS = listOf("116", "502", "2592", "2595", "2598", "3104", "3203", "3279")

/** Any tram line: the numbers of the historic cars are also numbers of buses, and are recognised only on tracks. */
private const val ANY_TRAM_LINE = "4"

/**
 * What the slip can tell, all of it true: counted on this phone, measured on the route drawn on the map, reported by GTT now,
 * or from the verified notes on historic trams. A fact without its data is left out, never guessed. The first one changes every day.
 */
internal fun passCuriosities(
    stats: ToBusPreferences.CommuterStats,
    lineCode: String,
    routePatterns: List<RoutePattern>,
    cityVehicles: Int,
    lines: List<LineSummary>,
    lastUpdatedMillis: Long?,
    nowMillis: Long,
): List<PassCuriosity> {
    val day = Math.floorDiv(nowMillis, DAY_MS).toInt()
    val facts = listOfNotNull(
        onTheRoadNow(cityVehicles, lines, lastUpdatedMillis, nowMillis),
        lineMeasured(lineCode, routePatterns),
        yourStop(stats),
        yourHabit(stats),
        spottedTram(stats, day),
        tramToSpot(stats, day),
    )
    if (facts.isEmpty()) return facts
    val first = Math.floorMod(day, facts.size)
    return facts.drop(first) + facts.take(first)
}

private fun onTheRoadNow(cityVehicles: Int, lines: List<LineSummary>, lastUpdatedMillis: Long?, nowMillis: Long): PassCuriosity? {
    if (cityVehicles < 2 || lastUpdatedMillis == null || nowMillis - lastUpdatedMillis > FRESH_FEED_MS) return null
    val top = lines.maxByOrNull { it.activeVehicleCount }?.takeIf { it.activeVehicleCount > 1 }
    val busiest = top?.let {
        val name = lineDisplayName(it.lineCode)
        tr(" La linea con più mezzi è la $name: ${it.activeVehicleCount}.", " The busiest line is $name, with ${it.activeVehicleCount}.")
    }.orEmpty()
    return PassCuriosity(
        tr("IN QUESTO MOMENTO", "RIGHT NOW"),
        tr("$cityVehicles mezzi GTT trasmettono la loro posizione.", "$cityVehicles GTT vehicles are sending their position.") + busiest,
    )
}

/** Length and stops of the longest path of the line, and how long it would take on foot at 5 km/h. */
private fun lineMeasured(lineCode: String, patterns: List<RoutePattern>): PassCuriosity? {
    if (lineCode.isBlank()) return null
    val (path, meters) = patterns.filter { it.stops.size >= 5 }
        .map { it to it.lengthMeters() }
        .maxByOrNull { it.second } ?: return null
    if (meters < 1_000.0) return null
    val km = String.format(if (tr("it", "en") == "it") Locale.ITALY else Locale.ENGLISH, "%.1f", meters / 1_000.0)
    val gap = (meters / (path.stops.size - 1) / 10.0).roundToInt() * 10
    val walk = (meters / 5_000.0 * 60.0).roundToInt()
    val walkText = if (walk < 60) "$walk min" else "${walk / 60} h ${walk % 60} min"
    val name = lineDisplayName(lineCode)
    return PassCuriosity(
        tr("LA LINEA $name", "LINE $name"),
        tr(
            "$km km e ${path.stops.size} fermate, una ogni $gap metri. A piedi ci vorrebbero $walkText.",
            "$km km and ${path.stops.size} stops, one every $gap metres. On foot it would take $walkText.",
        ),
    )
}

private fun RoutePattern.lengthMeters(): Double = segments.sumOf { segment ->
    segment.zipWithNext { a, b -> haversineMeters(a.lat, a.lon, b.lat, b.lon) }.sum()
}

private fun yourStop(stats: ToBusPreferences.CommuterStats): PassCuriosity? {
    val name = stats.topStopName?.takeIf { stats.topStopCount >= 3 }?.let(::stopNameLabel) ?: return null
    return PassCuriosity(
        tr("LA TUA FERMATA", "YOUR STOP"),
        tr("$name: l'hai aperta ${stats.topStopCount} volte, più di ogni altra.", "$name: you opened it ${stats.topStopCount} times, more than any other."),
    )
}

private fun yourHabit(stats: ToBusPreferences.CommuterStats): PassCuriosity? {
    val days = stats.activeDaysCount
    if (days < 2 || stats.appOpenCount < days) return null
    val perDay = (stats.appOpenCount.toDouble() / days).roundToInt()
    val average = if (perDay == 1) tr("una volta al giorno", "once a day") else tr("$perDay volte al giorno", "$perDay times a day")
    return PassCuriosity(
        tr("IN VIAGGIO CON TOBUS", "TRAVELLING WITH TOBUS"),
        tr(
            "${stats.appOpenCount} aperture in $days giorni diversi: circa $average.",
            "Opened ${stats.appOpenCount} times on $days different days: about $average.",
        ),
    )
}

private fun spottedTram(stats: ToBusPreferences.CommuterStats, day: Int): PassCuriosity? {
    val known = stats.historicTramLabels.mapNotNull { label ->
        GttHistoricTrams.resolveHistoricTramInfo(ANY_TRAM_LINE, label)?.let { label to it }
    }
    if (known.isEmpty()) return null
    val (label, info) = known[Math.floorMod(day, known.size)]
    return PassCuriosity(tr("L'HAI AVVISTATO: $label", "YOU SPOTTED IT: $label"), "${info.detailText}.")
}

private fun tramToSpot(stats: ToBusPreferences.CommuterStats, day: Int): PassCuriosity? {
    val spotted = stats.historicTramLabels.mapNotNull { label -> label.filter(Char::isDigit).ifEmpty { null } }.toSet()
    val missing = HISTORIC_CARS.filter { it !in spotted }
    if (missing.isEmpty()) return null
    val label = missing[Math.floorMod(day, missing.size)]
    val info = GttHistoricTrams.resolveHistoricTramInfo(ANY_TRAM_LINE, label) ?: return null
    return PassCuriosity(
        tr("DA AVVISTARE: $label", "TO SPOT: $label"),
        info.detailText + tr(". Se passa sulla mappa, toccalo: finisce sul retro.", ". If it shows on the map, tap it: it goes on the back."),
    )
}
