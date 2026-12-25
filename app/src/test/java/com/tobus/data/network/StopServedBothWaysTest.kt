package com.tobus.data.network

import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.StopArrival
import com.tobus.data.model.TransitStop
import com.tobus.data.model.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real path of line 45 in Santena (GTFS of 24/12/2026): both directions run the same loop through the town, so pole 3032
 * is on both drawn paths and its runs go both ways. No single direction can be proven there, and every vehicle of the
 * line had been left out of the arrivals. On Tuesday 29/12/2026 this holds for 139 stop-line pairs (21 of them metro).
 */
class StopServedBothWaysTest {
    private val nowMillis = 1_798_193_400_000L
    private val nowSec = nowMillis / 1000L

    private fun pattern(directionId: Int, name: String, stops: String) = stops.split(" ").map { raw ->
        val (code, lat, lon) = raw.split(":", ",")
        TransitStop("id$code", code, code, lat.toDouble(), lon.toDouble(), directionId)
    }.let { list ->
        RoutePattern("45:$directionId", name, directionId, listOf(list.map { GeoPoint(it.lat, it.lon) }), list)
    }

    private val patterns = listOf(
        pattern(
            0, "Santena",
            "2634:44.98149,7.74711 3044:44.98021,7.75081 3042:44.97700,7.75578 3040:44.97479,7.75935 " +
                "3038:44.97134,7.76452 3088:44.96880,7.76846 3036:44.96766,7.77111 3014:44.96815,7.77481 " +
                "3032:44.97008,7.77658 3034:44.97005,7.77906 3035:44.97230,7.77999 3033:44.96981,7.77621 " +
                "3230:44.96829,7.77480 3037:44.96775,7.77070 3030:44.96494,7.77436 3028:44.96370,7.77616 " +
                "3026:44.96046,7.77693 3024:44.95788,7.77612 3022:44.95512,7.77529 3518:44.95045,7.77477",
        ),
        pattern(
            1, "Millefonti",
            "3518:44.95045,7.77477 3152:44.95257,7.77479 3153:44.95463,7.77540 3154:44.95819,7.77651 " +
                "3155:44.95974,7.77686 3029:44.96335,7.77725 3031:44.96574,7.77332 3014:44.96815,7.77481 " +
                "3032:44.97008,7.77658 3034:44.97005,7.77906 3035:44.97230,7.77999 3033:44.96981,7.77621 " +
                "3230:44.96829,7.77480 3037:44.96775,7.77070 3087:44.96946,7.76766 3039:44.97167,7.76441 " +
                "3041:44.97489,7.75939 3043:44.97792,7.75456 3045:44.98029,7.75084 2635:44.98169,7.74656",
        ),
    )
    private val pole3032 = TransitStop("id3032", "3032", "FOSCOLO EST", 44.97008, 7.77658, directionId = 0)

    private fun bus(id: String, directionId: Int?, lat: Double, lon: Double, bearing: Float) = BusVehicle(
        entityId = "e$id", vehicleId = id, label = id, lineCode = "45", rawRouteId = "45U", tripId = null,
        latitude = lat, longitude = lon, bearing = bearing, speedKmh = 25f, directionId = directionId,
        timestampSeconds = nowSec - 10L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis,
    )

    /** Coming from Turin, about 1.6 km before the pole. */
    private val toSantena = bus("9461", 0, 44.97310, 7.76190, 130f)

    /** Coming from the terminus in Santena, about 1.4 km before the pole. */
    private val toTurin = bus("9462", 1, 44.95897, 7.77669, 12f)

    private fun board(minutes: Int, headsign: String) = StopArrival(
        lineCode = "45", headsign = headsign, arrivalEpochSeconds = nowSec + minutes * 60, isRealtime = true,
        sourceLabel = "GTT Palina",
    )

    private fun shown(vehicles: List<BusVehicle>, vararg rows: StopArrival, stop: TransitStop = pole3032) =
        GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop, preferredLine = "45", liveVehicles = vehicles, allLivePool = vehicles, routePatterns = patterns,
            rawArrivals = rows.toList(), nowMillis = nowMillis, isStopDirectionProven = false,
        ).map { it.vehicleId to it.headsign }

    @Test
    fun `each vehicle is linked in its own direction`() {
        // The board lists both destinations, so its headsigns do not tell one direction either
        val rows = arrayOf(board(5, "SANTENA"), board(40, "MILLEFONTI"))
        assertEquals(listOf("9461" to "SANTENA", null to "MILLEFONTI"), shown(listOf(toSantena), *rows))
        val back = arrayOf(board(5, "MILLEFONTI"), board(40, "SANTENA"))
        assertEquals(listOf("9462" to "MILLEFONTI", null to "SANTENA"), shown(listOf(toTurin), *back))
    }

    @Test
    fun `a vehicle missing from the board says where it goes`() {
        assertEquals(listOf<Pair<String?, String>>("9461" to "Santena"), shown(listOf(toSantena)))
        assertEquals(listOf<Pair<String?, String>>("9462" to "Millefonti"), shown(listOf(toTurin)))
    }

    @Test
    fun `at a terminus only the departing direction counts`() {
        // 3518 ends direction 0: a bus arriving there is not one to board
        val terminus = TransitStop("id3518", "3518", "COSMA E DAMIANO", 44.95045, 7.77477, directionId = 0)
        val arriving = bus("9463", 0, 44.95788, 7.77612, 190f)
        assertEquals(emptyList<Pair<String?, String>>(), shown(listOf(arriving), stop = terminus))
    }
}
