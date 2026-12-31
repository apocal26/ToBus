package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.model.transit.boardRows
import com.tobus.data.model.transit.eitherDestination
import com.tobus.data.model.transit.isGenericDirectionLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        RoutePattern("$name:$directionId", name, directionId, listOf(list.map { GeoPoint(it.lat, it.lon) }), list)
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

    private val line43 = listOf(
        pattern(
            0, "RIVALTA, TRANSITA SAN LUIGI",
            "2976:45.02358,7.63374 2971:45.02452,7.63126 2969:45.02549,7.62878 2967:45.02641,7.62643 " +
                "2965:45.02824,7.62168 2963:45.02957,7.61833 745:45.03030,7.61637 300:45.03160,7.61411 " +
                "297:45.02788,7.59963 295:45.02725,7.59721 293:45.02524,7.59224 2958:45.02532,7.58937 " +
                "2956:45.02829,7.58569 2954:45.02900,7.58302 2952:45.02871,7.57845 2950:45.02590,7.56604 " +
                "2948:45.02605,7.56048 2947:45.02866,7.55970 2946:45.02790,7.54322 2944:45.02943,7.53597 " +
                "2942:45.02930,7.52846 2494:45.02928,7.52486 2934:45.03188,7.52482 2932:45.03429,7.52316 " +
                "2975:45.03676,7.52296 2930:45.03960,7.51927 3674:45.03611,7.51743",
        ),
        pattern(
            1, "MONCALIERI, VIA GOITO",
            "3674:45.03611,7.51743 2933:45.03401,7.51635 2936:45.03024,7.51649 2937:45.02750,7.51663 " +
                "2938:45.02503,7.51747 2939:45.02457,7.52277 2940:45.02826,7.52388 2941:45.02926,7.52882 " +
                "2943:45.02907,7.53684 2945:45.02761,7.54410 2948:45.02605,7.56048 2947:45.02866,7.55970 " +
                "2951:45.02570,7.56690 2953:45.02865,7.57883 2955:45.02839,7.58489 2959:45.02475,7.58948 " +
                "292:45.02514,7.59258 294:45.02727,7.59799 296:45.02825,7.60173 298:45.02974,7.60721 " +
                "299:45.03103,7.61202 2962:45.02945,7.61753 2964:45.02826,7.62065 2972:45.02314,7.63383",
        ),
    )

    /**
     * Line 43 at San Luigi, recorded on 25/12/2026 at 08:08:34. The board lists 08:16 and 08:18 under both destinations:
     * 2416 has just left Gorizia for Moncalieri, 2407 is coming from Moncalieri. The app showed only 2407.
     */
    @Test
    fun `two vehicles that meet at the pole are both shown`() {
        val sanLuigi = TransitStop("id2948", "2948", "SAN LUIGI", 45.02605, 7.56048, directionId = 0)
        fun bus43(id: String, lat: Double, lon: Double, bearing: Float) =
            bus(id, null, lat, lon, bearing).copy(lineCode = "43", rawRouteId = "43U")
        val vehicles = listOf(
            bus43("2407", 45.02820, 7.62180, 298f),
            bus43("2416", 45.03568, 7.51740, 202f),
        )
        val rows = listOf(446L, 566L, 2546L, 2666L).map {
            board(0, "RIVALTA, TRANSITA SAN LUIGI").copy(lineCode = "43", arrivalEpochSeconds = nowSec + it)
        }
        // The same holds when the stop is opened with another line selected on the map
        for (selected in listOf("43", "45")) {
            val result = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
                stop = sanLuigi, preferredLine = selected, liveVehicles = vehicles, allLivePool = vehicles,
                routePatterns = if (selected == "43") line43 else patterns, rawArrivals = rows, nowMillis = nowMillis,
                otherLinePatterns = mapOf("43" to line43), isStopDirectionProven = false,
            ).sortedBy { it.arrivalEpochSeconds }
            assertEquals("line $selected selected", listOf("2416", "2407", null, null), result.map { it.vehicleId })
            assertEquals(listOf(446L, 566L), result.take(2).map { it.arrivalEpochSeconds - nowSec })
            // Each bus says where it goes, whatever destination was left on the board's row
            assertEquals(listOf(true, false), result.take(2).map { "MONCALIERI" in it.headsign.uppercase() })
            assertEquals(listOf(false, true), result.take(2).map { "RIVALTA" in it.headsign.uppercase() })
            // On the card each destination has its own row
            assertEquals(listOf(listOf("2416"), listOf("2407", null, null)), boardRows(result).map { row -> row.second.map { it.vehicleId } })
        }
    }

    /**
     * Same stop, GTT board of 10:58:49 on 25/12/2026: every live time is under both destinations. The app wrote "Rivalta"
     * on all of them; on that day's passages 81 of 114 such destinations were wrong.
     */
    @Test
    fun `a live time without a vehicle names both destinations`() {
        val readAt = 1_798_192_729_000L
        val rows = GttStopArrivalsParser.parseGttPalinaJson(
            """[{"Linea":"43","Direzione":"RIVALTA, TRANSITA SAN LUIGI","PassaggiRT":["11:15","11:44","11:47"],"PassaggiPR":["11:19","11:54","12:29"]},
                {"Linea":"43","Direzione":"MONCALIERI, VIA GOITO","PassaggiRT":["11:15","11:44","11:47"],"PassaggiPR":["11:16","11:51","12:26"]}]""",
            readAt,
        )
        fun shownWith(vehicle: BusVehicle) = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = TransitStop("id2948", "2948", "SAN LUIGI", 45.02605, 7.56048, directionId = 0),
            preferredLine = "43", liveVehicles = listOf(vehicle), allLivePool = listOf(vehicle),
            routePatterns = line43, rawArrivals = GttStopArrivalsParser.deduplicateArrivals(rows),
            nowMillis = readAt, isStopDirectionProven = false,
        )
        fun bus43(id: String, lat: Double, lon: Double, bearing: Float) = bus(id, null, lat, lon, bearing).copy(
            lineCode = "43", rawRouteId = "43U", timestampSeconds = readAt / 1000L - 10L, fetchedAtMillis = readAt,
        )
        // 2407 has just left Moncalieri: the first live time is certainly its own, towards Rivalta
        val result = shownWith(bus43("2407", 45.02820, 7.62180, 298f))
        val live = result.filter { it.isRealtime }
        assertEquals(listOf("2407", null, null), live.map { it.vehicleId })
        assertEquals("RIVALTA, TRANSITA SAN LUIGI", live[0].headsign)
        assertEquals(null, live[0].otherPossibleHeadsign)
        assertEquals(listOf("Rivalta / Moncalieri", "Rivalta / Moncalieri"), live.drop(1).map { it.headsign })
        // The two unsure times share one row, apart from the sure ones
        assertEquals(live.drop(1), boardRows(result).single { it.second.first().otherPossibleHeadsign != null }.second)

        // The other way the vehicle gets the name GTT uses there, not the one of the terminus ("Goito Cap")
        val back = shownWith(bus43("2416", 45.03568, 7.51740, 202f)).first { it.vehicleId == "2416" }
        assertEquals("MONCALIERI, VIA GOITO", back.headsign)
    }

    /**
     * Same stop at 10:00:11 on 25/12/2026, two vehicles and two live times: 2416 passed at 10:02:45, 2407 at 10:06:45. Stops
     * are far apart there and the GPS estimate (10:08 and 10:14) was too slow: 10:05 went to 2416, 2407 was shown at 10:14
     * and 10:02 had no vehicle.
     */
    @Test
    fun `each live time goes to the vehicle that can run that fast`() {
        val readAt = 1_798_189_211_000L
        fun bus43(id: String, lat: Double, lon: Double, bearing: Float, fixAt: Long) = bus(id, null, lat, lon, bearing).copy(
            lineCode = "43", rawRouteId = "43U", speedKmh = null, timestampSeconds = fixAt, fetchedAtMillis = readAt,
        )
        val vehicles = listOf(
            bus43("2407", 45.02811, 7.60066, 226f, 1_798_189_196L),
            bus43("2416", 45.02992, 7.53238, 77f, 1_798_189_197L),
        )
        val rows = GttStopArrivalsParser.parseGttPalinaJson(
            """[{"Linea":"43","Direzione":"RIVALTA, TRANSITA SAN LUIGI","PassaggiRT":["10:02","10:05","10:37"],"PassaggiPR":["10:09","10:44"]},
                {"Linea":"43","Direzione":"MONCALIERI, VIA GOITO","PassaggiRT":["10:02","10:05","10:37"],"PassaggiPR":["10:06","10:41"]}]""",
            readAt,
        )
        val live = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = TransitStop("id2948", "2948", "SAN LUIGI", 45.02605, 7.56048, directionId = 0),
            preferredLine = "43", liveVehicles = vehicles, allLivePool = vehicles, routePatterns = line43,
            rawArrivals = GttStopArrivalsParser.deduplicateArrivals(rows), nowMillis = readAt, isStopDirectionProven = false,
        ).filter { it.isRealtime }.sortedBy { it.arrivalEpochSeconds }
        val boardTimes = rows.filter { it.isRealtime }.map { it.arrivalEpochSeconds }.distinct().sorted()
        assertEquals(boardTimes, live.map { it.arrivalEpochSeconds })
        assertEquals(
            listOf("2416" to "MONCALIERI, VIA GOITO", "2407" to "RIVALTA, TRANSITA SAN LUIGI", null to "Rivalta / Moncalieri"),
            live.map { it.vehicleId to it.headsign },
        )
    }

    @Test
    fun `both destinations have a short name`() {
        assertEquals("Torino / Orbassano", eitherDestination("TORINO, TRANSITA CIMITERO", "ORBASSANO, TRANSITA CIMITERO"))
        assertEquals("Lingotto / Mirafiori Sud", eitherDestination("LINGOTTO, VIA PANNUNZIO", "MIRAFIORI SUD, P.LE CAIO MARIO"))
        assertFalse(isGenericDirectionLabel(eitherDestination("RIVALTA, TRANSITA SAN LUIGI", "MONCALIERI, VIA GOITO")))
    }
}
