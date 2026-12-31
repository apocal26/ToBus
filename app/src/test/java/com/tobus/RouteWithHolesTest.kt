package com.tobus

import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.routes.GttRouteGeometryParsers
import com.tobus.ui.map.maplibre.buildRoutesFeatureCollection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.robolectric.RobolectricTestRunner

/** Routes with holes, as OpenStreetMap has them: the map must leave the hole empty, not cross it with a straight line. */
@RunWith(RobolectricTestRunner::class)
class RouteWithHolesTest {

    private fun way(vararg points: Pair<Double, Double>) =
        """{"type":"way","role":"forward","geometry":[${points.joinToString { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""

    @Test
    fun aHoleInTheRouteStaysEmpty() {
        // Two pieces of one street, then one about 2.9 km away, as in relation 1583536 (line 35)
        val json = """{"elements":[{"type":"relation","id":1583536,"tags":{"operator":"Gruppo Torinese Trasporti"},"members":[
            ${way(45.0200 to 7.6300, 45.0210 to 7.6310)},
            ${way(45.0210 to 7.6310, 45.0220 to 7.6320)},
            ${way(44.9960 to 7.6250, 44.9950 to 7.6240)}
        ]}]}"""
        val patterns = GttRouteGeometryParsers.parseOverpassRelations(json, "35")

        val drawn = buildRoutesFeatureCollection(patterns, colorByDirection = true).features()!!.single().geometry()

        val pieces = (drawn as MultiLineString).lineStrings()
        assertEquals(listOf(3, 2), pieces.map { it.coordinates().size })
    }

    @Test
    fun aRouteInOnePieceIsStillOneLine() {
        val route = RoutePattern("9_0", "9", 0, listOf(listOf(GeoPoint(45.0, 7.6), GeoPoint(45.1, 7.7), GeoPoint(45.2, 7.7))))
        val drawn = buildRoutesFeatureCollection(listOf(route), colorByDirection = true).features()!!.single().geometry()
        assertEquals(3, (drawn as LineString).coordinates().size)
    }
}
