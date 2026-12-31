package com.tobus

import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import org.junit.Assert.assertEquals
import org.junit.Test

/** Names as GTT writes them in the timetable of 24/12/2026, searched as people type them. */
class StopSearchAccentsTest {

    private val index = listOf(
        "1303" to "Fermata 1303 - CIRIÈ",
        "14615" to "Fermata 14615 - CIRIE' (OSPEDALE)",
        "1090" to "Fermata 1090 - MARTIRI DELLA LIBERTÀ",
        "1317" to "Fermata 1317 - D'AZEGLIO",
        "1106" to "Fermata 1106 - OSPEDALE MAURIZIANO",
    ).map { (code, name) -> StopSearchEntry("9$code", code, name, 45.0, 7.6) }

    private fun search(query: String) =
        GtfsStaticScheduleAndSearch.searchStops(index, query, "").map { it.stopCode }.toSet()

    @Test
    fun accentsDoNotMatterEitherWay() {
        for (q in listOf("ciriè", "cirie", "cirie'", "CIRIÈ")) assertEquals(q, setOf("1303", "14615"), search(q))
        for (q in listOf("libertà", "liberta", "liberta'")) assertEquals(q, setOf("1090"), search(q))
    }

    @Test
    fun everyKindOfApostropheFindsTheStop() {
        for (q in listOf("d'azeglio", "d\u2019azeglio", "d azeglio", "dazeglio", "azeglio")) {
            assertEquals(q, setOf("1317"), search(q))
        }
    }

    @Test
    fun aLoneApostropheFindsNothingAndDoesNotCrash() {
        assertEquals(emptySet<String>(), search("' \u2019 zzz"))
        assertEquals(setOf("1303"), search("#1303"))
    }
}
