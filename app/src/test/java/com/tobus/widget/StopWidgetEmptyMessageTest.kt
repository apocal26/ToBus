package com.tobus.widget

import com.tobus.data.model.AppLocale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** What an empty stop widget may claim. */
class StopWidgetEmptyMessageTest {

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    private fun message(lines: List<String> = emptyList(), savedAt: String? = null, nothingRead: Boolean = false) =
        stopWidgetEmptyMessage("D'Azeglio", lines, savedAt, nothingRead)

    @Test
    fun aFailedReadIsNeverNoDepartures() {
        val expected = "Dati non raggiungibili. Tocca ⟳ quando torna la rete."
        assertEquals(expected, message(nothingRead = true))
        assertEquals(expected, message(lines = listOf("9"), nothingRead = true))
    }

    @Test
    fun aBoardReallyReadStillSaysNoDepartures() {
        assertEquals("Nessun passaggio imminente rilevato per D'Azeglio.", message())
        assertEquals("Nessun passaggio imminente per L.9, STAR 1 a D'Azeglio.", message(lines = listOf("9", "ST1")))
    }

    @Test
    fun aSavedBoardAllInThePastKeepsItsOwnText() {
        assertEquals("I passaggi delle 23:10 sono superati. Tocca ⟳ quando torna la rete.", message(savedAt = "23:10"))
    }
}
