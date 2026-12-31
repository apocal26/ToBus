package com.tobus

import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.arrivalalerts.matchesStopFilter
import org.junit.Assert.assertEquals
import org.junit.Test

/** The stop filter of the alert editor. Codes and ids as in the GTT timetable of 24/12/2026. */
class AlertStopFilterTest {

    private val stops = listOf(
        TransitStop("18", "2653", "Fermata 2653 - VENTIMIGLIA", 45.0, 7.6, 0),
        TransitStop("9018", "18", "Fermata 18 - LARGO TOSCANA", 45.0, 7.6, 0),
        TransitStop("9019", "1317", "Fermata 1317 - D'AZEGLIO", 45.0, 7.6, 0),
    )

    private fun filter(query: String) = stops.filter { it.matchesStopFilter(query) }.map { it.stopCode }

    @Test
    fun aNumberIsTheOneOnThePoleNeverTheHiddenGtfsId() {
        assertEquals(listOf("18"), filter("18"))
        assertEquals(listOf("18"), filter(" #18 "))
        assertEquals(emptyList<String>(), filter("9019"))
    }

    @Test
    fun namesIgnoreAccentsAndApostrophes() {
        assertEquals(listOf("1317"), filter("d\u2019azeglio"))
        assertEquals(listOf("18"), filter("Largo Tosc"))
    }

    @Test
    fun anEmptyFilterShowsEveryStop() {
        assertEquals(3, filter("  ").size)
        assertEquals(3, filter("#").size)
    }
}
