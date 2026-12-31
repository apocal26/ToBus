package com.tobus

import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The stop with the searched name comes first. Stops and codes of the GTT timetable of 24/12/2026, line 9 selected. */
class StopSearchOrderTest {

    private fun stop(code: String, name: String, line: String, headsign: String = "Stampalia Cap") = StopSearchEntry(
        "9$code", code, "Fermata $code - $name", 45.0, 7.6, listOf(line), listOf(headsign), mapOf(line to headsign),
    )

    private fun search(index: List<StopSearchEntry>, query: String) =
        GtfsStaticScheduleAndSearch.searchStops(index, query, "9").map { it.displayName }

    @Test
    fun theNameBeatsTheDestinationOfTheSelectedLine() {
        val index = listOf(stop("1945", "CARLO ALBERTO", "9", "Ospedale Molinette"), stop("1237", "MOLINETTE", "35"))
        assertEquals(listOf("Molinette", "Carlo Alberto"), search(index, "molinette"))
    }

    @Test
    fun wholeWordsBeatPiecesOfWords() {
        val index = listOf(
            stop("1475", "SANTA MARGHERITA", "9"),
            stop("1499", "SANTA RITA NORD", "4"),
            stop("317", "SANTA RITA", "4"),
        )
        assertEquals(listOf("Santa Rita", "Santa Rita Nord", "Santa Margherita"), search(index, "santa rita"))
        assertEquals("Santa Margherita", search(index, "rita").last())
    }

    @Test
    fun theExactNameIsNeverCutOffByTheLongerOnes() {
        val index = List(60) { stop("${100 + it}", "TORINO (VIA $it)", "9") } + stop("9999", "TORINO", "3329")
        assertEquals("Torino", search(index, "torino").first())
    }

    @Test
    fun theNumberOnThePoleStillWins() {
        val index = listOf(stop("460", "COLLEGNO", "9"), stop("46", "NIZZA", "35"), stop("1303", "CIRIE'", "46"))
        assertEquals(listOf("Nizza", "Collegno", "Ciriè"), search(index, "46"))
        assertTrue(search(index, "fermata").isEmpty())
    }

    /** GTT writes "CIRIE'", the app shows "Ciriè": whoever types either, or neither, finds it. */
    @Test
    fun anAccentedNameIsFoundHoweverItIsTyped() {
        val index = listOf(stop("1303", "CIRIE'", "46"), stop("2", "MARTIRI DELLA LIBERTA'", "4"))
        for (typed in listOf("cirie", "ciriè", "cirie'", "CIRIE’")) assertEquals(typed, listOf("Ciriè"), search(index, typed))
        assertEquals(listOf("Martiri della Libertà"), search(index, "libertà"))
    }

    /** What is written on the pole and in GTT's own names: 1.1.0 found it, then the word was no longer in the searched name. */
    @Test
    fun theWordFermataBeforeTheNumberOrTheNameIsAccepted() {
        val index = listOf(stop("1475", "SANTA MARGHERITA", "9"), stop("317", "SANTA RITA", "4"))
        for (typed in listOf("fermata 317", "Fermata #317", "palina 317", "Fermata 317 - SANTA RITA", "fermata santa rita")) {
            assertEquals(typed, "Santa Rita", search(index, typed).firstOrNull())
        }
        assertEquals(1, search(index, "fermata 317").size)
    }
}
