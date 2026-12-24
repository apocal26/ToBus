package com.tobus

import com.tobus.widget.StopWidgetCachedSnapshot
import com.tobus.widget.WidgetEtaChip
import com.tobus.widget.WidgetStopLineRow
import com.tobus.widget.rowsStillValid
import org.junit.Assert.assertEquals
import org.junit.Test

/** Board saved by the widget for stop 1949 (D'Azeglio) on 24/12/2026 at 21:41, real values. */
class StopWidgetSavedBoardTest {
    private val savedAt = 1_798_144_863_955L
    private val board = StopWidgetCachedSnapshot(
        stopId = "1041",
        updatedAtMillis = savedAt,
        rows = listOf(
            row("9", WidgetEtaChip(1_798_145_880, true), WidgetEtaChip(1_798_146_300, false), WidgetEtaChip(1_798_147_500, true)),
            row("ST2", WidgetEtaChip(1_798_146_480, false)),
        ),
    )

    private fun row(line: String, vararg etas: WidgetEtaChip) =
        WidgetStopLineRow("1041", line, "", isPrimaryLine = false, useCyanBadge = false, arrivals = etas.toList())

    @Test
    fun freshBoardIsUntouched() {
        assertEquals(board.rows, board.rowsStillValid(savedAt + 60_000L))
    }

    @Test
    fun afterFortyMinutesOfflinePassedBusesAreGoneAndNothingIsLive() {
        val rows = board.rowsStillValid(savedAt + 40 * 60_000L)

        assertEquals("Line ST2 has no bus left", listOf("9"), rows.map { it.lineCode })
        assertEquals(listOf(WidgetEtaChip(1_798_147_500, false)), rows.single().arrivals)
    }

    @Test
    fun aBusDueNowStaysForOneMinute() {
        val due = 1_798_145_880L * 1000L
        assertEquals(3, board.rowsStillValid(due + 60_000L).first().arrivals.size)
        assertEquals(2, board.rowsStillValid(due + 61_000L).first().arrivals.size)
    }
}
