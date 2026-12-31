package com.tobus.data.network

import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real case, 24/12/2026: searching stop "#27" opened Artom (#1018) first, because 27 is Artom's internal GTFS id.
 * 3415 of GTT's 7082 stop numbers are also the internal id of another stop. The three stops below are real.
 */
class StopNumberSearchTest {

    private val index = listOf(
        StopSearchEntry("27", "1018", "Fermata 1018 - ARTOM", 45.01745, 7.64736, lines = listOf("43", "99")),
        StopSearchEntry("1870", "27", "Fermata 27 - XVIII DICEMBRE", 45.07412, 7.66819, lines = listOf("10", "13")),
        StopSearchEntry("1041", "1949", "Fermata 1949 - D'AZEGLIO", 45.05958, 7.68749, lines = listOf("9")),
    )

    private fun numbersFound(query: String, preferredLine: String = "") =
        GtfsStaticScheduleAndSearch.searchStops(index, query, preferredLine).map { it.stopCode }

    @Test
    fun theNumberWrittenOnTheStopWins() {
        assertEquals(listOf("27"), numbersFound("#27"))
        assertEquals(listOf("27"), numbersFound("27"))
        // The followed line gave the wrong stop extra points
        assertEquals(listOf("27"), numbersFound("27", preferredLine = "43"))
    }

    @Test
    fun theInternalIdIsNotSearchable() {
        assertEquals(emptyList<String>(), numbersFound("1041"))
        assertEquals(listOf("1949"), numbersFound("1949"))
    }
}
