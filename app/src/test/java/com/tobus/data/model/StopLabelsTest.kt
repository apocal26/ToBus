package com.tobus.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Names as GTT wrote them in the timetable of 31/12/2026. */
class StopLabelsTest {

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
}
