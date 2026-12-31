package com.tobus.map

import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.ui.map.maplibre.buildRoutesFeatureCollection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SideBySideLineTest {
    @Test fun `the two directions of a street end up on its two sides`() {
        // Same street, out and back: y grows downwards, so to the right of who goes east is below
        assertArrayEquals(floatArrayOf(0f, 3f, 50f, 3f, 100f, 3f), shiftToTheRight(floatArrayOf(0f, 0f, 50f, 0f, 100f, 0f), 3f), 0.01f)
        assertArrayEquals(floatArrayOf(100f, -3f, 50f, -3f, 0f, -3f), shiftToTheRight(floatArrayOf(100f, 0f, 50f, 0f, 0f, 0f), 3f), 0.01f)
    }

    @Test fun `crowded points and a line that turns back do not throw the line away`() {
        assertArrayEquals(floatArrayOf(0f, 3f, 10f, 3f), shiftToTheRight(floatArrayOf(0f, 0f, 0.2f, 0.4f, 10f, 0f), 3f), 0.01f)
        val back = shiftToTheRight(floatArrayOf(0f, 0f, 10f, 0f, 0f, 0f), 3f)
        assertArrayEquals(floatArrayOf(10f, 0f), back.copyOfRange(2, 4), 0.01f)
        assertArrayEquals(floatArrayOf(5f, 5f, 5f, 5f), shiftToTheRight(floatArrayOf(5f, 5f, 5f, 5f), 3f), 0.01f)
    }

    @Test fun `on the map both directions move to their own right, a single one stays on the street`() {
        fun pattern(dir: Int, points: List<GeoPoint>) = RoutePattern("$dir", "$dir", dir, listOf(points))
        val street = listOf(GeoPoint(45.0, 7.6), GeoPoint(45.1, 7.6))
        fun sides(patterns: List<RoutePattern>, highlighted: Int? = null) =
            buildRoutesFeatureCollection(patterns, colorByDirection = true, highlightedDirectionId = highlighted).features()!!
                .associate { it.getNumberProperty("dir").toInt() to it.getNumberProperty("offsetSign").toInt() }
        val both = listOf(pattern(0, street), pattern(1, street.reversed()))
        assertEquals(mapOf(0 to 1, 1 to 1), sides(both))
        assertEquals(mapOf(0 to 0, 1 to 1), sides(both, highlighted = 0))
        assertEquals(mapOf(0 to 0), sides(both.take(1)))
    }
}
