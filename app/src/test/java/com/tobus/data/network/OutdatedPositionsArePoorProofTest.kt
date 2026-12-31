package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Real case, 24/12/2026 23:29, stop 1949, phone offline for 7 minutes: GTT's timetable had line 9 at 23:36 and 00:06,
 * the app showed only 00:06. "No vehicle of line 9 around" was deduced from positions read before losing the network.
 */
class OutdatedPositionsArePoorProofTest {

    private val nowMillis = 1_798_151_340_000L // 24/12/2026 23:29 in Turin
    private val nowSec = nowMillis / 1000L
    private val stop1949 = TransitStop("1041", "1949", "D'Azeglio", 45.05958, 7.68749, directionId = 0)

    private fun bus(id: Int, readMinutesAgo: Long) = BusVehicle(
        entityId = "e$id",
        vehicleId = "$id",
        label = "$id",
        lineCode = "4",
        rawRouteId = "4U",
        tripId = null,
        latitude = 45.0400 + id % 100 * 0.0005,
        longitude = 7.6800,
        bearing = 0f,
        speedKmh = 18f,
        directionId = 0,
        timestampSeconds = nowSec - readMinutesAgo * 60L - 5L,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis - readMinutesAgo * 60_000L,
    )

    /** Minutes of the line 9 runs shown; the line 4 vehicles produce arrivals of their own. */
    private fun minutesShown(positions: List<BusVehicle>): List<Long> =
        GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop1949,
            preferredLine = "4",
            liveVehicles = emptyList(),
            allLivePool = positions,
            routePatterns = emptyList(),
            rawArrivals = listOf(7L, 37L).map {
                StopArrival(
                    "9", "D'Azeglio Cap", nowSec + it * 60L,
                    isRealtime = false, sourceLabel = GttStopArrivalsParser.GTT_TIMETABLE_LABEL,
                )
            },
            nowMillis = nowMillis,
        ).filter { it.lineCode == "9" }.map { (it.arrivalEpochSeconds - nowSec) / 60L }

    @Test
    fun positionsReadBeforeLosingTheNetworkDoNotHideTheTimetable() {
        assertEquals(listOf(7L, 37L), minutesShown((3001..3030).map { bus(it, readMinutesAgo = 7) }))
    }

    /** MaTO still answers for the followed line: a few fresh vehicles do not make the old city picture current. */
    @Test
    fun aFewFreshVehiclesDoNotReviveAnOldCityPicture() {
        val pool = (3001..3030).map { bus(it, readMinutesAgo = 7) } + (3031..3034).map { bus(it, readMinutesAgo = 0) }
        assertEquals(listOf(7L, 37L), minutesShown(pool))
    }

    @Test
    fun aCurrentCityPictureStillHidesThePhantom() {
        assertEquals(listOf(37L), minutesShown((3001..3030).map { bus(it, readMinutesAgo = 1) }))
    }
}
