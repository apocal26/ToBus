package com.tobus.ui.onboarding

import com.tobus.core.AppLocale
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.preferences.ToBusPreferences.CommuterStats
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PassCuriositiesTest {
    private val now = 1_798_000_000_000L

    @Before fun italian() = AppLocale.setTestLocaleOverride(true)

    @After fun restore() = AppLocale.setTestLocaleOverride(null)

    private fun facts(
        stats: CommuterStats = CommuterStats(),
        patterns: List<RoutePattern> = emptyList(),
        vehicles: Int = 0,
        updated: Long? = now,
        at: Long = now,
    ) = passCuriosities(stats, "9", patterns, vehicles, listOf(LineSummary("4", emptySet(), 21)), updated, at)

    @Test fun `a new phone gets only facts that need no data`() {
        assertEquals(listOf("DA AVVISTARE"), facts().map { it.title.substringBefore(":") })
    }

    @Test fun `the count of vehicles is not told from an old feed`() {
        assertTrue(facts(vehicles = 300).any { it.text.startsWith("300 mezzi GTT") && it.text.endsWith("è la 4: 21.") })
        assertFalse(facts(vehicles = 300, updated = now - 4 * 60_000L).any { it.title == "IN QUESTO MOMENTO" })
        assertFalse(facts(vehicles = 300, updated = null).any { it.title == "IN QUESTO MOMENTO" })
    }

    @Test fun `the line is measured on its longest path`() {
        // 0.045 degrees of latitude are 5 km: five stops, one every 1250 m, one hour on foot
        fun path(id: String, top: Double) = RoutePattern(
            id, id, 0, listOf(listOf(GeoPoint(45.0, 7.6), GeoPoint(top, 7.6))),
            List(5) { TransitStop("$it", "$it", "S$it", 45.0, 7.6, 0, it) },
        )
        val text = facts(patterns = listOf(path("a", 45.02), path("b", 45.045))).first { it.title.startsWith("LA LINEA") }.text
        assertEquals("5,0 km e 5 fermate, una ogni 1250 metri. A piedi ci vorrebbero 1 h 0 min.", text)
    }

    @Test fun `the stop is named as everywhere else in the app`() {
        val text = facts(CommuterStats(topStopName = "Fermata 1949 - D'AZEGLIO", topStopCount = 12)).first { it.title == "LA TUA FERMATA" }.text
        assertTrue(text, text.startsWith("D'Azeglio: l'hai aperta 12 volte"))
    }

    @Test fun `a tram already met is told as met and no longer as one to look for`() {
        val met = CommuterStats(historicTramLabels = listOf("116"))
        repeat(8) { day ->
            val titles = facts(met, at = now + day * 86_400_000L).map { it.title }
            assertTrue(titles.contains("L'HAI AVVISTATO: 116"))
            assertFalse(titles.contains("DA AVVISTARE: 116"))
        }
    }
}
