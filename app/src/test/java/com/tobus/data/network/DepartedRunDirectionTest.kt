package com.tobus.data.network

import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Cold start on 25/12/2026, 11:42:12: GTT's trip updates for three real vehicles, before BusOne or MaTO have told the app
 * which run each one is on. Tram 1364 was leaving stop 1949 and the app announced it there as live "in 10 min".
 */
class DepartedRunDirectionTest {

    private val now = 1_798_195_332_000L
    private val updates = GtfsRtProtobufParser.parseTripUpdates(Base64.getDecoder().decode(FEED))

    /** Same links as if GTT had just refreshed them, so that only the departure time decides. */
    private val refreshed = updates.map { it.copy(timestampSeconds = now / 1000L) }

    /** As read from the GTFS: only the runs of each line. */
    private val runsOf = mapOf(
        "9" to mapOf("28729125U" to 0),
        "10" to mapOf("28726298U" to 0),
        "15" to mapOf("28726696U" to 0),
        "61" to mapOf("28728409U" to 1, "28728414U" to 0),
    )

    private fun directionOf(vehicle: String, line: String, nowMillis: Long = now, links: List<TripDelayInfo> = updates): Int? =
        GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
            vehicles = listOf(
                BusVehicle(
                    entityId = vehicle,
                    vehicleId = vehicle,
                    label = vehicle,
                    lineCode = line,
                    rawRouteId = "${line}U",
                    latitude = 45.0711,
                    longitude = 7.6558,
                    bearing = 297f,
                    speedKmh = null,
                    timestampSeconds = nowMillis / 1000L - 12L,
                    tripId = null,
                    directionId = null,
                    stopId = null,
                    status = VehicleStopStatus.IN_TRANSIT_TO,
                ),
            ),
            targetLine = line,
            tripDirections = runsOf.getValue(line),
            activeTripUpdates = links,
            nowMillis = nowMillis,
        ).single().directionId

    @Test
    fun runAlreadyDepartedGivesTheDirection() {
        assertNull("Before: unknown, so guessed from the heading", directionOf("1364", "9", links = emptyList()))
        assertEquals("1364 left at 11:25 for Piazza Stampalia", 0, directionOf("1364", "9"))
    }

    @Test
    fun nextRunSaysNothingUntilItDeparts() {
        assertNull("9341 is still arriving: its 11:45 run goes the other way", directionOf("9341", "15", links = refreshed))
        assertEquals("...then it counts", 0, directionOf("9341", "15", now + 4 * 60_000L, refreshed))
    }

    @Test
    fun withTwoRunsTheOneInProgressCounts() {
        assertEquals("9114: the 11:02 run, not the one of 11:50", 1, directionOf("9114", "61", links = refreshed))
    }

    @Test
    fun linkNotRefreshedForTenMinutesOrOfAnotherLineIsIgnored() {
        assertNull(directionOf("1364", "9", nowMillis = now + 11 * 60_000L))
        assertNull(directionOf("1364", "10"))
    }

    @Test
    fun departureTimeFollowsGtfsHours() {
        assertEquals(1_798_194_300L, GtfsRtProtobufParser.tripStartEpochSeconds("20261225", "11:25:00"))
        assertEquals("25:10 is 01:10 of the next day", 1_798_243_800L, GtfsRtProtobufParser.tripStartEpochSeconds("20261225", "25:10:00"))
        // Clocks go forward on 28/03/2027: 05:00 is still 05:00 on the wall (03:00 UTC)
        assertEquals(1_806_202_800L, GtfsRtProtobufParser.tripStartEpochSeconds("20270328", "05:00:00"))
        assertNull(GtfsRtProtobufParser.tripStartEpochSeconds(null, "11:25:00"))
        assertNull(GtfsRtProtobufParser.tripStartEpochSeconds("20261225", "11.25"))
    }

    private companion object {
        const val FEED =
            "Cg0KAzIuMBAAGIWRudkGEmMKCTI4NzI4NDA5VRpWCiEKCTI4NzI4NDA5VRIIMTE6MDI6MDAaCDIwMjYxMjI1IAASEQgmEgsIxv//////////AS" +
            "gAGhgKBTkxMTRVEgQ5MTE0GgdHUjI0NkJNIAIgl5C52QYSwwEKCTI4NzI5MTI1VRq1AQohCgkyODcyOTEyNVUSCDExOjI1OjAwGggyMDI2MTIy" +
            "NSAAEhEIDhILCMr//////////wEoABIRCA8SCwik//////////8BKAASEQgQEgsIjf//////////ASgAEhEIERILCNP+/////////wEoABIRCB" +
            "ISCwie/v////////8BKAASEQgTEgsIyv3/////////ASgAGhgKBTEzNjRVEgQxMzY0GgdGWTczNUhWIAIg+ZC52QYSzQEKCTI4NzI2Njk2VRq/" +
            "AQohCgkyODcyNjY5NlUSCDExOjQ1OjAwGggyMDI2MTIyNSAAEggIARICCAAoABIRCAISCwjv//////////8BKAASEQgDEgsI7v//////////AS" +
            "gAEhEIBBILCMv//////////wEoABIRCAUSCwio//////////8BKAASEQgGEgsIi///////////ASgAEhEIBxILCPH+/////////wEoABoYCgU5" +
            "MzQxVRIEOTM0MRoHR1YyMzdWRiACIMeEudkGEnAKCTI4NzI4NDE0VRpjCiEKCTI4NzI4NDE0VRIIMTE6NTA6MDAaCDIwMjYxMjI1IAASCAgBEg" +
            "IIACgAEgkIAhIDCMIBKAASCQgDEgMIwwEoABoYCgU5MTE0VRIEOTExNBoHR1IyNDZCTSACIPiGudkG"
    }
}
