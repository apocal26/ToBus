package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real case of 25/12/2026, 11:16:42, line 33 at stop 622: bus 2439 was 2,620 m away (GPS 10.7 minutes) and the board,
 * early as often on that day, said 3.3. For that one reading the bus was listed twice. It passed after 8.9 minutes.
 * The path is reduced to a straight one with the same distances and number of stops.
 */
class EarlyBoardTimeTest {
    private val nowMillis = 1_798_193_802_000L
    private val nowSec = nowMillis / 1000L
    private val stopLat = 45.0600

    /** North to south; [metres] before the stop. */
    private fun latAt(metres: Double) = stopLat + metres / 111_195.0

    private val stop622 = TransitStop("622", "622", "Fermata 622", stopLat, 7.65, directionId = 1, sequence = 12)
    private val line33 = RoutePattern(
        id = "33:1",
        name = "Val Salice",
        directionId = 1,
        segments = listOf(listOf(GeoPoint(latAt(12_000.0), 7.65), GeoPoint(stopLat, 7.65), GeoPoint(latAt(-3_000.0), 7.65))),
        stops = listOf(TransitStop("1", "1", "Collegno", latAt(12_000.0), 7.65, 1, 1)) +
            (8 downTo 1).map { TransitStop("s$it", "s$it", "Intermedia $it", latAt(it * 300.0), 7.65, 1, 12 - it) } +
            stop622 + TransitStop("99", "99", "Val Salice", latAt(-3_000.0), 7.65, 1, 13),
    )

    private fun bus(id: String, metres: Double) = BusVehicle(
        entityId = "e$id", vehicleId = id, label = id, lineCode = "33", rawRouteId = "33U", tripId = null,
        latitude = latAt(metres), longitude = 7.65, bearing = 180f, speedKmh = null, directionId = 1,
        timestampSeconds = nowSec - 15L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO, fetchedAtMillis = nowMillis,
    )

    private fun live(minutes: Double) = StopArrival(
        lineCode = "33", headsign = "Val Salice", arrivalEpochSeconds = nowSec + (minutes * 60).toLong(),
        isRealtime = true, sourceLabel = "GTT Palina",
    )

    /** Vehicle and minutes of every row; the answer must not depend on the line open on the map. */
    private fun shown(vehicles: List<BusVehicle>, vararg arrivals: StopArrival): List<Pair<String?, Double>> {
        val results = listOf("33", "4").map { preferred ->
            val selected = preferred == "33"
            GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
                stop = stop622,
                preferredLine = preferred,
                liveVehicles = emptyList(),
                allLivePool = vehicles,
                routePatterns = if (selected) listOf(line33) else emptyList(),
                otherLinePatterns = if (selected) emptyMap() else mapOf("33" to listOf(line33)),
                rawArrivals = arrivals.toList(),
                nowMillis = nowMillis,
            ).sortedBy { it.arrivalEpochSeconds }.map { it.vehicleId to (it.arrivalEpochSeconds - nowSec) / 60.0 }
        }
        assertEquals("selected line or not", results[0], results[1])
        return results[0]
    }

    @Test
    fun sameBusIsListedOnceBetweenTheTwoTimes() {
        val rows = shown(listOf(bus("2439", 2_620.0), bus("2423", 10_400.0)), live(3.3), live(47.3))
        assertEquals(listOf("2439", "2423"), rows.map { it.first })
        assertTrue("${rows.first().second}: real passage 8.9, never after it", rows.first().second in 6.0..8.9)
        assertEquals(47.3, rows.last().second, 0.1)
    }

    /** Line 43 at 2947, 09:25: a bus without a position 1.8 minutes away, the next one at 19.9. Two buses. */
    @Test
    fun busWithoutPositionIsNotReplacedByTheNextOne() {
        val rows = shown(listOf(bus("2416", 5_450.0), bus("2435", 11_000.0)), live(1.8))
        assertEquals(listOf(null, "2416"), rows.map { it.first })
        assertEquals(1.8, rows.first().second, 0.1)
    }

    /** Two live times before the vehicle: nothing tells which one is its own, so all rows stay. */
    @Test
    fun nothingIsJoinedWhenTwoTimesComeFirst() {
        assertEquals(3, shown(listOf(bus("2439", 2_620.0), bus("2423", 10_400.0)), live(1.0), live(3.0)).size)
    }
}
