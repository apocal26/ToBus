package com.tobus.widget

import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopArrival
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 02/01/2027: the board goes by next arrival, favourite lines first. The line saved with the stop no longer counts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopWidgetRowOrderTest {
    private val now = 1_800_000_000L
    private val stop = FavoriteStop(
        stopId = "40", stopCode = "40", name = "Porta Nuova", lat = 45.06, lon = 7.67,
        lineCode = "64", directionId = 0, terminusName = "Grugliasco",
    )

    private fun arrival(line: String, minutes: Int) = StopArrival(line, "Capolinea $line", now + minutes * 60L, true)

    private fun board(favoriteLines: List<String>) = StopArrivalsWidgetProvider.buildGroupedLineRows(
        fav = stop,
        arrivals = listOf(arrival("64", 20), arrival("33", 2), arrival("33", 30), arrival("4", 15), arrival("9", 7)),
        colorByDirection = true,
        favoriteLines = favoriteLines,
    )

    @Test
    fun byArrivalWhenNoFavouriteLineCallsThere() {
        assertEquals(listOf("33", "9", "4", "64"), board(listOf("15")).map { it.lineCode })
        assertEquals(emptyList<String>(), board(listOf("15")).filter { it.isPrimaryLine }.map { it.lineCode })
    }

    @Test
    fun favouriteLinesComeFirst_byArrivalAmongThem() {
        val rows = board(listOf("4", "9"))
        assertEquals(listOf("9", "4", "33", "64"), rows.map { it.lineCode })
        assertEquals(listOf("9", "4"), rows.filter { it.isPrimaryLine }.map { it.lineCode })
    }

    @Test
    fun aLineGoesBackOnceItsBusIsGone() {
        val saved = StopWidgetCachedSnapshot("40", now * 1000L, board(listOf("4")))
        assertEquals(listOf("4", "33", "9", "64"), saved.rowsStillValid(now * 1000L).map { it.lineCode })
        assertEquals(listOf("4", "9", "64", "33"), saved.rowsStillValid((now + 4 * 60L) * 1000L).map { it.lineCode })
    }
}
