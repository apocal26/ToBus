package com.tobus.ui.viewmodel

import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.ui.state.AlertNotificationsCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A favourite shows "Line X → destination": both must come from the same line. */
class FavoriteStopDestinationTest {
    /** Stop 1005 as in the GTT timetable of 24/12/2026. */
    private val cattaneoEst = StopSearchEntry(
        stopId = "1005",
        stopCode = "1005",
        name = "Fermata 1005 - CATTANEO EST",
        lat = 45.0,
        lon = 7.6,
        lines = listOf("40", "62", "90", "91"),
        headsigns = listOf("Galimberti", "Caio Mario Nord", "Tazzoli C.2"),
        lineHeadsigns = mapOf("40" to "Caio Mario Cap"),
    )

    private fun run(line: String, headsign: String) =
        StopArrival(lineCode = line, headsign = headsign, arrivalEpochSeconds = 1_798_200_000L, isRealtime = false)

    @Test
    fun `a stop added from the widget setup takes the destination of its own line`() {
        val favorite = cattaneoEst.toFavoriteStop()
        assertEquals("40", favorite.lineCode)
        assertEquals("Caio Mario Cap", favorite.terminusName)
        assertNull("Unknown for the 40: the others' would be wrong", cattaneoEst.copy(lineHeadsigns = emptyMap()).toFavoriteStop().terminusName)
        assertEquals("Galimberti", cattaneoEst.copy(lines = listOf("62"), lineHeadsigns = emptyMap()).toFavoriteStop().terminusName)
    }

    @Test
    fun `a stop saved from its card never takes the destination of another line`() {
        val board = listOf(run("40", "Linea 40"), run("62", "Piazza Sofia"), run("40", "Caio Mario"))
        assertEquals("Caio Mario", AlertNotificationsCoordinator.destinationOfLine(board, "40"))
        assertNull(AlertNotificationsCoordinator.destinationOfLine(board.take(2), "40"))
    }
}
