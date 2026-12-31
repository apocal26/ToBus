package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Two real cases of 24/12/2026, 18:20, with positions then recorded for 15 minutes: a vehicle parked at the first stop
 * of its line, about 100 m before the stop on screen. Geometry and coordinates come from the GTFS and the feeds.
 */
class VehicleWaitingAtTerminusTest {
    private val nowMillis = 1_798_132_860_000L
    private val nowSec = nowMillis / 1000L

    private fun bus(id: String, line: String, lat: Double, lon: Double, bearing: Float?, speed: Float?) = BusVehicle(
        entityId = "e$id",
        vehicleId = id,
        label = id,
        lineCode = line,
        rawRouteId = "${line}U",
        tripId = null,
        latitude = lat,
        longitude = lon,
        bearing = bearing,
        speedKmh = speed,
        directionId = null,
        timestampSeconds = nowSec - 20L,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis,
    )

    private val stop39 = TransitStop("39", "39", "Porta Nuova", 45.06256, 7.67898, directionId = 0, sequence = 2)
    private val line6 = RoutePattern(
        id = "6:0",
        name = "Hermada",
        directionId = 0,
        segments = listOf(
            listOf(
                GeoPoint(45.0637, 7.67909), GeoPoint(45.06286, 7.67854), GeoPoint(45.06275, 7.67855),
                GeoPoint(45.06178, 7.68123), GeoPoint(45.06062, 7.68462), GeoPoint(45.06581, 7.6886),
            ),
        ),
        stops = listOf(TransitStop("3582", "3582", "Carlo Felice Cap", 45.06371, 7.67905, 0, 1), stop39),
    )

    private val stop1411 = TransitStop("1411", "1411", "XVIII Dicembre", 45.07426, 7.66867, directionId = 0, sequence = 2)
    private val line46 = RoutePattern(
        id = "46:0",
        name = "Leini",
        directionId = 0,
        segments = listOf(
            listOf(
                GeoPoint(45.07348, 7.66797), GeoPoint(45.07362, 7.66827), GeoPoint(45.07388, 7.66832),
                GeoPoint(45.07439, 7.66867), GeoPoint(45.07672, 7.67025), GeoPoint(45.08045, 7.67136),
            ),
        ),
        stops = listOf(TransitStop("1218", "1218", "Bolzano Cap", 45.07338, 7.66795, 0, 1), stop1411),
    )

    private fun shown(
        stop: TransitStop,
        preferredLine: String,
        pattern: RoutePattern,
        vehicles: List<BusVehicle>,
        arrivals: List<StopArrival>,
    ): List<StopArrival> {
        val line = pattern.id.substringBefore(":")
        val isPreferred = line == preferredLine
        return GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop,
            preferredLine = preferredLine,
            liveVehicles = emptyList(),
            allLivePool = vehicles,
            routePatterns = if (isPreferred) listOf(pattern) else emptyList(),
            otherLinePatterns = if (isPreferred) emptyMap() else mapOf(line to listOf(pattern)),
            rawArrivals = arrivals,
            nowMillis = nowMillis,
        ).filter { it.lineCode == line }.sortedBy { it.arrivalEpochSeconds }
    }

    private fun arrival(line: String, minutes: Double, label: String, live: Boolean, trip: String? = null) = StopArrival(
        lineCode = line,
        headsign = "Capolinea",
        arrivalEpochSeconds = nowSec + (minutes * 60).toLong(),
        isRealtime = live,
        tripId = trip,
        sourceLabel = label,
    )

    private fun minutes(list: List<StopArrival>) = list.map { (it.arrivalEpochSeconds - nowSec) / 60 }

    /** Tram-bus 9206 stood at Carlo Felice for the whole recording; the board said 17 minutes, the app "arriving". */
    @Test
    fun parkedVehicleIsNotAnnouncedAsArriving() {
        val parked = bus("9206", "6", 45.06369, 7.67897, bearing = 180f, speed = 0f)
        val board = listOf(arrival("6", 16.7, "GTT Palina", true), arrival("6", 36.7, "GTT Palina", true))
        for (preferred in listOf("6", "4")) {
            assertEquals("selected line $preferred", listOf(16L, 36L), minutes(shown(stop39, preferred, line6, listOf(parked), board)))
        }
    }

    /** The same vehicle, once it leaves, must appear at once even if no other source knows it. */
    @Test
    fun vehicleThatLeftTheTerminusIsShown() {
        val leaving = bus("9206", "6", 45.06310, 7.67870, bearing = 200f, speed = 25f)
        val board = listOf(arrival("6", 16.7, "GTT Palina", true))
        for (preferred in listOf("6", "4")) {
            val rows = shown(stop39, preferred, line6, listOf(leaving), board)
            assertEquals("selected line $preferred", "9206", rows.first().vehicleId)
            assertEquals(0L, minutes(rows).first())
        }
    }

    /** Bus 1388 passed after 8 minutes; MaTO said 5.9, the timetable 5.0, the app showed only the run at 34 minutes. */
    @Test
    fun nextDepartureIsShownWhenAVehicleIsWaitingForIt() {
        val waiting = bus("1388", "46", 45.07337, 7.66789, bearing = null, speed = 0f)
        val rows = listOf(
            arrival("46", 5.9, "MATO Live", true, "28722025U"),
            arrival("46", 34.6, "MATO Live", true, "28722040U"),
        )
        for (preferred in listOf("46", "4")) {
            val result = shown(stop1411, preferred, line46, listOf(waiting), rows)
            assertEquals("selected line $preferred", listOf(5L, 34L), minutes(result))
            assertFalse("A vehicle that has not left is an estimate, not live", result.first().isRealtime)
        }
    }

    /** One vehicle can make one departure: the other runs stay hidden, as does any run with nobody at the terminus. */
    @Test
    fun runsWithoutAVehicleStayHidden() {
        val waiting = bus("1388", "46", 45.07337, 7.66789, bearing = null, speed = 0f)
        val faraway = bus("1387", "46", 45.12168, 7.70000, bearing = null, speed = 0f)
        val rows = listOf(arrival("46", 5.9, "MATO Live", true, "a"), arrival("46", 15.0, "MATO Live", true, "b"))
        for (preferred in listOf("46", "4")) {
            assertEquals(listOf(5L), minutes(shown(stop1411, preferred, line46, listOf(waiting), rows)))
            assertEquals(emptyList<Long>(), minutes(shown(stop1411, preferred, line46, listOf(faraway), rows)))
        }
    }

    private fun pattern(line: String, points: List<Pair<Double, Double>>, terminus: TransitStop, stop: TransitStop) =
        RoutePattern(
            id = "$line:0",
            name = "Capolinea",
            directionId = 0,
            segments = listOf(points.map { (lat, lon) -> GeoPoint(lat, lon) }),
            stops = listOf(terminus, stop),
        )

    /**
     * 24/12/2026 18:45:30, line 59 at stop 1411, 1 km from the terminus: bus 9401 stood there for the 18:47 run and
     * passed at 18:53. The run was dropped because no bus can come from the terminus in a minute and a half, so the
     * next one listed was at 19:18.
     */
    @Test
    fun runOfAVehicleLeavingLateIsNotLost() {
        val line59 = pattern(
            "59",
            listOf(45.06854 to 7.67718, 45.0703 to 7.678, 45.0737 to 7.66833, 45.07672 to 7.67025, 45.07972 to 7.66591),
            TransitStop("2531", "2531", "Solferino Cap", 45.06853, 7.67721, 0, 1),
            stop1411,
        )
        val waiting = bus("9401", "59", 45.06856, 7.67719, bearing = null, speed = null)
        val board = listOf(arrival("59", 1.5, "Orario GTT", false), arrival("59", 32.5, "Orario GTT", false))
        for (preferred in listOf("59", "4")) {
            val rows = shown(stop1411, preferred, line59, listOf(waiting), board)
            // Three minutes is the time from the terminus: the earliest the bus can be here.
            assertEquals("selected line $preferred", listOf(3L, 32L), minutes(rows))
            assertFalse(rows.first().isRealtime)
            assertEquals("nobody at the terminus", listOf(32L), minutes(shown(stop1411, preferred, line59, listOf(waiting.copy(latitude = 45.13605, longitude = 7.57679)), board)))
        }
    }

    /**
     * Same evening, STAR 1 at stop 1682, tram 69 waiting at Manin for the 18:48 run: the board already predicted it
     * at 19:04 (it was 15 minutes late), so the timetable run must stay hidden or it would be listed twice.
     */
    @Test
    fun lateDepartureAlreadyPredictedByTheBoardIsNotRepeated() {
        val arsenale = TransitStop("1682", "1682", "Arsenale", 45.06556, 7.67718, directionId = 0, sequence = 11)
        val star1 = pattern(
            "ST1",
            listOf(
                45.07174 to 7.70278, 45.0725 to 7.70183, 45.0713 to 7.70284, 45.06893 to 7.69984, 45.0708 to 7.69696,
                45.06885 to 7.69466, 45.06998 to 7.69148, 45.06673 to 7.68921, 45.06583 to 7.68856, 45.06289 to 7.6865,
                45.0652 to 7.67915, 45.06492 to 7.67886, 45.06633 to 7.67501, 45.06459 to 7.67378,
            ),
            TransitStop("3743", "3743", "Manin Cap", 45.07177, 7.70284, 0, 1),
            arsenale,
        )
        val waiting = bus("69", "ST1", 45.07178, 7.70275, bearing = null, speed = null)
        val board = listOf(
            arrival("ST1", 2.5, "Orario GTT", false),
            arrival("ST1", 18.5, "GTT Palina", true),
            arrival("ST1", 42.5, "Orario GTT", false),
        )
        for (preferred in listOf("ST1", "4")) {
            assertEquals("selected line $preferred", listOf(18L, 42L), minutes(shown(arsenale, preferred, star1, listOf(waiting), board)))
        }
    }
}
