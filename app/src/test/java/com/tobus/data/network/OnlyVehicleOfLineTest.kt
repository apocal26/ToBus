package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real case of 24/12/2026, 18:42, line VEX (Venaria Express) at stop 1411: a single bus in service, shown twice
 * because the GPS estimate (5.8 minutes) and the board (13.4) were too far apart. It passed after 10 minutes.
 */
class OnlyVehicleOfLineTest {
    private val nowMillis = 1_798_134_154_000L
    private val nowSec = nowMillis / 1000L
    private val trip = "28748921U"

    private val stop1411 = TransitStop("463", "1411", "XVIII Dicembre", 45.07426, 7.66867, directionId = 1, sequence = 4)
    private val vex = RoutePattern(
        id = "VEX:1",
        name = "Venaria Express",
        directionId = 1,
        segments = listOf(
            listOf(
                GeoPoint(45.07626, 7.68946), GeoPoint(45.07287, 7.69149), GeoPoint(45.0662, 7.69804),
                GeoPoint(45.06448, 7.69595), GeoPoint(45.07029, 7.68693), GeoPoint(45.07031, 7.68676),
                GeoPoint(45.0708, 7.68428), GeoPoint(45.0703, 7.67778), GeoPoint(45.0736, 7.66844),
                GeoPoint(45.07439, 7.66867), GeoPoint(45.07672, 7.67025), GeoPoint(45.08045, 7.67136),
                GeoPoint(45.1047, 7.66427), GeoPoint(45.13841, 7.62197),
            ),
        ),
        stops = listOf(
            TransitStop("8324", "10001", "Fiochetto", 45.07641, 7.68937, 1, 1),
            TransitStop("3026", "479", "Vittorio Veneto", 45.06492, 7.69529, 1, 2),
            stop1411,
            TransitStop("8335", "9010", "Giardini Reggia", 45.13841, 7.62197, 1, 9),
        ),
    )

    private fun bus(id: String, lat: Double, lon: Double, tripId: String?) = BusVehicle(
        entityId = "e$id", vehicleId = id, label = id, lineCode = "VEX", rawRouteId = "VEXU", tripId = tripId,
        latitude = lat, longitude = lon, bearing = 310f, speedKmh = 20f, directionId = 1,
        timestampSeconds = nowSec - 34L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis,
    )

    private val bus9243 = bus("9243", 45.06879, 7.68926, trip)

    private fun live(minutes: Double, tripId: String? = null) = StopArrival(
        lineCode = "VEX",
        headsign = "Venaria",
        arrivalEpochSeconds = nowSec + (minutes * 60).toLong(),
        isRealtime = true,
        tripId = tripId,
        sourceLabel = if (tripId == null) "GTT Palina" else "MATO Live",
    )

    /** Vehicle and minutes of every row, with the line selected or not: the answer must not depend on it. */
    private fun shown(vehicles: List<BusVehicle>, vararg arrivals: StopArrival): List<Pair<String?, Long>> {
        val results = listOf("VEX", "4").map { preferred ->
            val selected = preferred == "VEX"
            GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
                stop = stop1411,
                preferredLine = preferred,
                liveVehicles = emptyList(),
                allLivePool = vehicles,
                routePatterns = if (selected) listOf(vex) else emptyList(),
                otherLinePatterns = if (selected) emptyMap() else mapOf("VEX" to listOf(vex)),
                rawArrivals = arrivals.toList(),
                nowMillis = nowMillis,
            ).sortedBy { it.arrivalEpochSeconds }.map { it.vehicleId to (it.arrivalEpochSeconds - nowSec) / 60 }
        }
        assertEquals("selected line or not", results[0], results[1])
        return results[0]
    }

    @Test
    fun onlyVehicleIsShownOnceWithTheBoardTime() {
        assertEquals(listOf("9243" to 13L), shown(listOf(bus9243), live(13.4)))
    }

    /** With a second bus in service the board could mean that one: both rows stay. */
    @Test
    fun nothingIsMergedWhenAnotherVehicleIsInService() {
        val other = bus("9244", 45.13841, 7.62197, null)
        assertEquals(2, shown(listOf(bus9243, other), live(13.4)).size)
    }

    /** A run half an hour away is the next lap, and one MaTO ties to another trip is another run. */
    @Test
    fun otherRunsAreNotAbsorbed() {
        assertEquals("9243", shown(listOf(bus9243), live(35.0)).first().first)
        assertEquals(2, shown(listOf(bus9243), live(35.0)).size)
        assertEquals("9243", shown(listOf(bus9243), live(13.4, "other-trip")).first().first)
    }
}
