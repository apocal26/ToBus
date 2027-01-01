package com.tobus

import com.tobus.data.model.fleet.GttFleetGeometry
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Line 45/ in Santena, 24/12/2026: the route enters the centre along via Einaudi, turns around and leaves
 * along the same street, with one pole per side. Path and stops are a stretch of the GTT GTFS, the positions
 * are those of bus 9458 in the GTT feed while it drove the whole loop.
 */
class RouteUsingSameStreetTwiceTest {
    private val path = """
        44.96764,7.77038 44.96771,7.77135 44.96742,7.77345 44.96759,7.77386 44.96807,7.77464 44.96894,7.77579
        44.97047,7.77677 44.97005,7.77954 44.97004,7.77986 44.97008,7.78001 44.97016,7.78014 44.97152,7.78027
        44.97211,7.78042 44.97259,7.77802 44.97252,7.77789 44.97234,7.77772 44.97148,7.77738 44.96894,7.77579
        44.96807,7.77464 44.96759,7.77386 44.96742,7.77345 44.96771,7.77135 44.96764,7.77038 44.96677,7.77182
        44.96646,7.77215 44.96360,7.77659
    """.trim().split(Regex("\\s+")).map { p -> p.split(",").let { GeoPoint(it[0].toDouble(), it[1].toDouble()) } }

    private fun stop(id: String, code: String, lat: Double, lon: Double) =
        TransitStop(stopId = id, stopCode = code, name = code, lat = lat, lon = lon, directionId = 0)

    private val losanoIn = stop("2238", "3036", 44.967660, 7.771110)
    private val einaudiIn = stop("2215", "3014", 44.968150, 7.774810)
    private val cavour = stop("2237", "3035", 44.972300, 7.779990)
    private val einaudiOut = stop("2448", "3230", 44.968290, 7.774800)
    private val losanoOut = stop("2239", "3037", 44.967750, 7.770700)
    private val torino = stop("2229", "3028", 44.963700, 7.776160)

    private val pattern = RoutePattern(
        id = "gtfs_45/_0",
        name = "45/",
        directionId = 0,
        segments = listOf(path),
        stops = listOf(losanoIn, einaudiIn, cavour, einaudiOut, losanoOut, torino),
    )

    private fun bus(epoch: Long, lat: Double, lon: Double, bearing: Float?) = BusVehicle(
        entityId = "9458", vehicleId = "9458", label = "9458", rawRouteId = "45/", lineCode = "45/",
        tripId = null, directionId = 0, latitude = lat, longitude = lon, bearing = bearing, speedKmh = null,
        timestampSeconds = epoch, stopId = null, status = VehicleStopStatus.entries.first(),
        fetchedAtMillis = epoch * 1000,
    )

    private val entering = bus(1798134166, 44.967529, 7.773820, 82f)
    private val leaving = bus(1798134439, 44.968639, 7.775330, 215f)

    private fun approach(bus: BusVehicle, stop: TransitStop, pattern: RoutePattern = this.pattern) =
        GttFleetAnalyzer.estimateBusApproachToStop(bus, stop, listOf(pattern), bus.timestampSeconds * 1000)

    @Test
    fun `a bus entering the loop reaches first the near side and then the far side`() {
        val near = approach(entering, einaudiIn)!!
        assertFalse(near.alreadyPassed)
        assertTrue("${near.remainingMeters}", near.remainingMeters in 50.0..200.0)

        // It really passed here 273 seconds later.
        val far = approach(entering, einaudiOut)!!
        assertFalse(far.alreadyPassed)
        assertTrue("${far.remainingMeters}", far.remainingMeters in 1_500.0..1_800.0)
        assertTrue("${far.estimatedEtaSeconds}", far.estimatedEtaSeconds in 180L..480L)
    }

    @Test
    fun `a bus leaving along the same street is not read as driving the wrong way`() {
        val next = approach(leaving, losanoOut)
        assertNotNull("the bus lost its GPS arrival", next)
        assertFalse(next!!.alreadyPassed)
        // 420 metres by road; it passed 56 seconds later.
        assertTrue("${next.remainingMeters}", next.remainingMeters in 350.0..500.0)
        assertTrue("the stop on the way in is behind it", approach(leaving, losanoIn)!!.alreadyPassed)
    }

    @Test
    fun `stops between the bus and the target are counted on their own pass`() {
        assertEquals(4, approach(entering, torino)!!.intermediateStops)
        // Einaudi is still 57 metres ahead of the bus, then Losano.
        assertEquals(2, approach(leaving, torino)!!.intermediateStops)
    }

    @Test
    fun `travel time from the first stop follows the order of the stops`() {
        val metrics = ArrivalScheduleCalculator.estimateOriginToStopMetrics(losanoOut, listOf(pattern))!!
        assertTrue("${metrics.distanceMeters}", metrics.distanceMeters in 2_100.0..2_500.0)
    }

    @Test
    fun `a terminus that is both first and last stop is the last one for a bus already on its way`() {
        val ring = pattern.copy(stops = listOf(losanoOut, einaudiIn, cavour, einaudiOut, losanoOut))
        val end = approach(entering, losanoOut, ring)!!
        assertFalse(end.alreadyPassed)
        assertTrue("${end.remainingMeters}", end.remainingMeters in 1_900.0..2_200.0)
    }

    @Test
    fun `the arrow on the map points the way the bus is going`() {
        // Slow bus: the arrow is aligned to the street, which must be the pass it is driving (towards south-west).
        val arrow = GttFleetAnalyzer.resolveDisplayBearing(
            bus = leaving.copy(speedKmh = 6f),
            routePatterns = listOf(pattern),
            resolvedDirectionId = 0,
        )!!
        assertTrue("$arrow", GttFleetGeometry.angleDiffDeg(arrow.toDouble(), 215.0) <= 45.0)
    }

    @Test
    fun `geometry without a reliable stop order keeps the nearest point`() {
        val osm = pattern.copy(id = "osm_1", stops = pattern.stops.reversed())
        assertNotNull(approach(entering, einaudiIn, osm))
    }
}
