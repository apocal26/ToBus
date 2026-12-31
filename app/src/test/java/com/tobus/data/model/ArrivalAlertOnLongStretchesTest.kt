package com.tobus.data.model

import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.LiveBusMatchResult
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The alerts used one city speed everywhere. Where stops are far apart "5 minutes" left 2.4 (median of the vehicles of
 * 25/12/2026, stops over 550 m apart): too late to walk to the stop.
 */
class ArrivalAlertOnLongStretchesTest {
    /** Line 43 towards Rivalta, from Settembrini to San Luigi: path and stops of the GTT file of 24/12/2026. */
    private val stops43 = (
        "2965:45.02824,7.62168 2963:45.02957,7.61833 745:45.03030,7.61637 300:45.03160,7.61411 297:45.02788,7.59963 " +
            "295:45.02725,7.59721 293:45.02524,7.59224 2958:45.02532,7.58937 2956:45.02829,7.58569 " +
            "2954:45.02900,7.58302 2952:45.02871,7.57845 2950:45.02590,7.56604 2948:45.02605,7.56048 2947:45.02866,7.55970"
        ).split(" ").mapIndexed { index, raw ->
        val (code, lat, lon) = raw.split(":", ",")
        TransitStop("id$code", code, code, lat.toDouble(), lon.toDouble(), 0, index)
    }
    private val path43 = (
        "45.03060,7.61548;45.03106,7.61494;45.03161,7.61470;45.03147,7.61266;45.03299,7.60947;45.03299,7.60754;" +
            "45.03238,7.60599;45.02919,7.60293;45.02854,7.60195;45.02819,7.60105;45.02764,7.59847;45.02598,7.59367;" +
            "45.02441,7.59061;45.02441,7.59022;45.02501,7.58955;45.02828,7.58706;45.02805,7.58636;45.02901,7.58272;" +
            "45.02915,7.58150;45.02932,7.58136;45.02905,7.58070;45.02816,7.57622;45.02647,7.57295;45.02572,7.57028;" +
            "45.02561,7.56865;45.02587,7.56482;45.02513,7.56073;45.02531,7.56031;45.02912,7.56093"
        ).split(";").map { p -> p.split(",").let { GeoPoint(it[0].toDouble(), it[1].toDouble()) } }
    private val line43 = listOf(RoutePattern("43:0", "Rivalta", 0, listOf(path43), stops43))
    private val pole2948 = stops43.first { it.stopCode == "2948" }

    /**
     * Vehicle 2416 on 25/12/2026 at 09:30:14, a fast one: it passed the pole at 09:32:25, 131 seconds later. The estimate
     * was still over 6 minutes, so an alert of 5 minutes had not started yet.
     */
    @Test
    fun `an alert of 5 minutes has started when the bus is 2 minutes away`() {
        val now = 1_798_187_425_000L
        val bus = BusVehicle(
            entityId = "e2416", vehicleId = "2416", label = "2416", lineCode = "43", rawRouteId = "43U", tripId = null,
            latitude = 45.02903, longitude = 7.58266, bearing = 283f, speedKmh = null, directionId = 0,
            timestampSeconds = 1_798_187_414L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO, fetchedAtMillis = now,
        )
        val rule = StopArrivalAlertRule(
            id = "r43", lineCode = "43", stopId = pole2948.stopId, stopCode = pole2948.stopCode, stopName = "Caserma Brevi",
            directionId = 0, terminusName = "Rivalta", lat = pole2948.lat, lon = pole2948.lon, leadMinutes = 5,
        )
        val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(rule, listOf(bus), line43, null, now)
        assertTrue("$match", match is LiveBusMatchResult.Approaching)
        val eta = (match as LiveBusMatchResult.Approaching).approach.estimatedEtaSeconds
        assertTrue("$eta s, 131 in reality", eta <= 5 * 60L)
    }

    @Test
    fun `stops close to each other and unknown stops keep the city speed`() {
        fun eta(gap: Double?) = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(1_800.0, 5, null, gap)
        assertEquals(eta(null), eta(300.0))
        assertEquals(eta(null), eta(350.0))
        assertTrue(eta(360.0) in eta(null) - 10L until eta(null))
    }

    /** Passing a stop takes off the 12 seconds of its call and nothing more, or the countdown would jump. */
    @Test
    fun `the countdown does not jump at a stop`() {
        val before = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(2_110.0, 3, null, 700.0)
        val after = ArrivalScheduleCalculator.computeLiveGpsEtaSeconds(2_090.0, 2, null, 700.0)
        assertTrue("$before $after", before - after in 12L..16L)
    }
}
