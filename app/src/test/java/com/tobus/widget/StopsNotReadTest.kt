package com.tobus.widget

import com.tobus.data.model.transit.StopArrival
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Stop 1001 (id 9) on 25/12/2026 at 18:43, with the servers of the boards blocked and the positions arriving: the widget
 * said "no upcoming departures" and saved it as the board of that time.
 */
class StopsNotReadTest {
    private val departures = listOf(StopArrival(lineCode = "9", headsign = "Stampalia", arrivalEpochSeconds = 1_798_220_900L, isRealtime = true))

    private fun notRead(fetched: Map<String, List<StopArrival>?>, arePositionsOld: Boolean = false, unanswered: Set<String> = emptySet()) =
        stopsNotRead(fetched, arePositionsOld) { it in unanswered }

    @Test
    fun `an empty board nobody answered for was not read`() {
        assertEquals(setOf("9"), notRead(mapOf("9" to emptyList()), unanswered = setOf("9")))
        assertEquals("answered: there are none", emptySet<String>(), notRead(mapOf("9" to emptyList())))
    }

    @Test
    fun `a widget with departures does not vouch for the other one`() {
        assertEquals(setOf("9"), notRead(mapOf("9" to null, "1041" to departures)))
        assertEquals(setOf("9"), notRead(mapOf("9" to emptyList(), "1041" to departures), unanswered = setOf("9")))
    }

    @Test
    fun `departures found another way are shown, and old positions still count`() {
        // Boards silent, rows from the timetable or from the GPS
        assertEquals(emptySet<String>(), notRead(mapOf("1041" to departures), arePositionsOld = true, unanswered = setOf("1041")))
        assertEquals(setOf("9"), notRead(mapOf("9" to emptyList()), arePositionsOld = true))
    }
}
