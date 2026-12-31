package com.tobus.data.model

import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.formatTurinLabel
import com.tobus.data.model.transit.rowHeadsign
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.stopcard.headerTerminus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Names as GTT wrote them in the timetable of 31/12/2026. */
class StopLabelsTest {

    private fun arrival(line: String, headsign: String, at: Long = 1_000L) =
        StopArrival(lineCode = line, headsign = headsign, arrivalEpochSeconds = at, isRealtime = true)

    @Test
    fun theFinalApostropheIsAnAccent() {
        assertEquals("Città Giardino, Via Grosso", shortTurinPlaceName("CITTA' GIARDINO, VIA GROSSO"))
        assertEquals("Martiri della Libertà", shortTurinPlaceName("MARTIRI DELLA LIBERTA'"))
        assertEquals("Cuorgnè", shortTurinPlaceName("Cuorgne'"))
        assertEquals("Castellamonte (Rondò)", formatTurinLabel("CASTELLAMONTE (RONDO')"))
    }

    @Test
    fun theOtherApostrophesStay() {
        assertEquals("D'Azeglio", shortTurinPlaceName("D'AZEGLIO"))
        assertEquals("V. Ca' D'Ostino", formatTurinLabel("V. CA' D'OSTINO"))
        assertEquals("Libertà", shortTurinPlaceName("LIBERTÀ"))
    }

    @Test
    fun aRowKeepsItsNameWhenTheNextVehicleLeaves() {
        val lastStop = arrival("16CD", "PORTA PALAZZO EST", 1_000L)
        val timetable = arrival("16CD", "CIRCOLARE DESTRA, PORTA PALAZZO", 2_000L)
        assertEquals("CIRCOLARE DESTRA, PORTA PALAZZO", rowHeadsign(listOf(lastStop, timetable)))
        assertEquals("CIRCOLARE DESTRA, PORTA PALAZZO", rowHeadsign(listOf(timetable)))
    }

    @Test
    fun aRunToAnotherPlaceKeepsItsOwn() {
        val shorter = arrival("16CD", "PORTA PALAZZO EST")
        val whole = arrival("16CD", "CIRCOLARE DESTRA, PIAZZA SABOTINO", 2_000L)
        assertEquals("PORTA PALAZZO EST", rowHeadsign(listOf(shorter, whole)))
        assertNull(rowHeadsign(listOf(arrival("4", "Linea 4"))))
    }

    @Test
    fun theHeaderNamesADestinationOnlyWhereOneLineCalls() {
        assertNull(headerTerminus("Hermada Cap", listOf("3", "16CD", "STAR 2"), emptyList()))
        assertNull(headerTerminus("Crocetta", emptyList(), listOf(arrival("11", "A"), arrival("58", "B"))))
        assertEquals("Hermada Cap", headerTerminus("Hermada Cap", listOf("3"), listOf(arrival("3", "A"))))
    }
}
