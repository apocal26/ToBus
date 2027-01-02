package com.tobus.map

import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WidgetFavoriteDirectionTest {
    private fun stop(code: String, lat: Double, dir: Int) = TransitStop(code, code, "Fermata $code", lat, 7.68, directionId = dir)

    private fun path(dir: Int, stops: List<TransitStop>) = RoutePattern(
        id = "p$dir",
        directionId = dir,
        name = "9 $dir",
        segments = listOf(stops.map { GeoPoint(it.lat, it.lon) }),
        stops = stops,
    )

    private val paths = listOf(
        path(0, listOf(stop("10", 45.05, 0), stop("11", 45.06, 0))),
        path(1, listOf(stop("21", 45.0601, 1), stop("20", 45.0501, 1))),
    )

    private fun favorite(code: String, line: String, savedDirection: Int) =
        FavoriteStop(code, code, "Fermata $code", 45.0601, 7.68, line, savedDirection)

    @Test
    fun `a stop starred from another line keeps its place on a map of one direction`() {
        // Saved with 0, the default of a stop opened from the search, but the line calls there in direction 1
        val placed = WidgetMapCameraAndScale.withDirectionOnLine(listOf(favorite("21", "9", 0)), "9", paths)
        assertEquals(1, placed.single().directionId)
    }

    @Test
    fun `favourites of other lines and lines without a path are left as saved`() {
        val other = favorite("21", "4", 0)
        assertSame(other, WidgetMapCameraAndScale.withDirectionOnLine(listOf(other), "9", paths).single())
        val saved = favorite("21", "9", 0)
        assertSame(saved, WidgetMapCameraAndScale.withDirectionOnLine(listOf(saved), "9", emptyList()).single())
    }

    @Test
    fun `a stop belongs to every line that calls there, whatever line it was starred from`() {
        val fromSearch = favorite("21", "", 0)
        val fromLine4 = favorite("20", "4", 0)
        val elsewhere = favorite("99", "4", 0)
        val marked = WidgetMapCameraAndScale.markedOnLine(listOf(fromSearch, fromLine4, elsewhere), "9", paths)
        assertEquals(listOf("9", "9", "4"), marked.map { it.lineCode })
        assertEquals(listOf(1, 1), marked.take(2).map { it.directionId })
        assertSame(elsewhere, marked.last())
    }
}
