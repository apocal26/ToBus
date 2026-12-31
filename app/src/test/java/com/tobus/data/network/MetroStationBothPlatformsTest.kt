package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.boardRows
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Board of METRO MASSAUA (8213) read from GTT on 25/12/2026 at 08:20:56, shortened. Every metro station has one code for
 * both platforms; the trains are 2 minutes apart and the app showed only those to Bengasi.
 */
class MetroStationBothPlatformsTest {
    private val nowMillis = 1_798_183_256_000L
    private val clock = SimpleDateFormat("HH:mm", Locale.ITALY).apply { timeZone = TimeZone.getTimeZone("Europe/Rome") }

    private val massaua = """[
        {"Linea":"METRO","LineaAlias":"M1","PassaggiRT":[],"Passaggi":"08:15;08:22;08:29;08:36;08:43;",
         "Direzione":"METRO BENGASI","DirezioneBreve":"METRO BENGASI","PassaggiPR":["08:15","08:22","08:29","08:36","08:43"]},
        {"Linea":"METRO","LineaAlias":"M1","PassaggiRT":[],"Passaggi":"08:17;08:24;08:31;08:38;08:45;",
         "Direzione":"METRO FERMI","DirezioneBreve":"METRO FERMI","PassaggiPR":["08:17","08:24","08:31","08:38","08:45"]}
    ]"""

    private fun rows(arrivals: List<StopArrival>) = boardRows(arrivals).associate { (line, trains) ->
        assertEquals("METRO", line)
        trains.first().headsign.uppercase() to trains.map { clock.format(Date(it.arrivalEpochSeconds * 1000L)) }
    }

    @Test
    fun `trains to both termini are shown, each under its own destination`() {
        val board = GttStopArrivalsParser.deduplicateArrivals(GttStopArrivalsParser.parseGttPalinaJson(massaua, nowMillis))
        val shown = rows(board).mapValues { (_, times) -> times.filter { it >= "08:21" } }
        assertEquals(
            mapOf(
                "METRO BENGASI" to listOf("08:22", "08:29", "08:36", "08:43"),
                "METRO FERMI" to listOf("08:24", "08:31", "08:38", "08:45"),
            ),
            shown,
        )
    }

    @Test
    fun `the same train from two sources is still one`() {
        val board = GttStopArrivalsParser.parseGttPalinaJson(massaua, nowMillis)
        val once = GttStopArrivalsParser.deduplicateArrivals(board)
        assertEquals(once.size, GttStopArrivalsParser.deduplicateArrivals(board + board).size)
        // A source that does not name the destination adds nothing
        val unnamed = board.map { it.copy(headsign = "Linea METRO") }
        assertEquals(once.size, GttStopArrivalsParser.deduplicateArrivals(board + unnamed).size)
    }

    @Test
    fun `a bus line keeps one row whatever the sources call its terminus`() {
        val bus = StopArrival(lineCode = "43", headsign = "Gorizia Cap", arrivalEpochSeconds = 1_000L, isRealtime = true)
        val sameWay = bus.copy(headsign = "RIVALTA, TRANSITA SAN LUIGI", arrivalEpochSeconds = 2_000L)
        assertEquals(1, boardRows(listOf(sameWay, bus)).size)
    }
}
