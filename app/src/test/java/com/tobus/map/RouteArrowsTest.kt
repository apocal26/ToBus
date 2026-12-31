package com.tobus.map

import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.map.maplibre.buildRoutesFeatureCollection
import com.tobus.ui.map.maplibre.runsLikeItsStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arrows inside the line say which way the vehicles go: where that is not certain there must be none. */
class RouteArrowsTest {
    private val street = (0..20).map { GeoPoint(45.0 + it * 0.001, 7.6) }
    private val stops = (0..20 step 4).map { TransitStop("$it", "$it", "Stop $it", 45.0 + it * 0.001, 7.6001, directionId = 0) }

    private fun pattern(vararg pieces: List<GeoPoint>, stops: List<TransitStop> = this.stops) =
        RoutePattern("p", "p", 0, pieces.toList(), stops = stops)

    @Test fun `a line that follows its stops has arrows`() = assertTrue(runsLikeItsStops(pattern(street)))

    @Test fun `a line drawn backwards has none`() = assertFalse(runsLikeItsStops(pattern(street.reversed())))

    @Test fun `a line in pieces, or without enough stops, has none`() {
        assertFalse(runsLikeItsStops(pattern(street.take(10), street.drop(10))))
        assertFalse(runsLikeItsStops(pattern(street, stops = stops.take(3))))
        assertFalse(runsLikeItsStops(pattern()))
    }

    @Test fun `the map is told direction by direction`() {
        val features = buildRoutesFeatureCollection(
            listOf(pattern(street), pattern(street.reversed()).copy(id = "q", directionId = 1)),
            colorByDirection = true,
        ).features()!!
        assertEquals(
            mapOf(0 to true, 1 to false),
            features.associate { it.getNumberProperty("dir").toInt() to it.getBooleanProperty("hasArrows") },
        )
    }
}
