package com.tobus.data.network

import com.tobus.data.realtime.merge.GttLineCatalogBuilder
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Line 9 on 25/12/2026: the map said "4 tram attivi +1 in deposito" and the line picker "5 tram". */
class LineCountsWithoutDepotTest {
    private val nowMillis = 1_798_180_000_000L

    @Before
    @After
    fun depotsOfTheApp() = GttFleetAnalyzer.resetDepotsForTest()

    private fun tram(id: String, line: String, lat: Double, lon: Double, stoppedMinutes: Long? = null) = BusVehicle(
        entityId = id,
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = null,
        directionId = null,
        latitude = lat,
        longitude = lon,
        bearing = null,
        speedKmh = null,
        timestampSeconds = nowMillis / 1000L,
        stopId = null,
        status = VehicleStopStatus.UNKNOWN,
        stationarySinceMillis = stoppedMinutes?.let { nowMillis - it * 60_000L },
        lastMovedAtMillis = if (stoppedMinutes == null) nowMillis - 10_000L else null,
        fetchedAtMillis = nowMillis,
    )

    private val onTheRoad = (1..4).map { tram("60$it", "9", 45.0600 + it * 0.002, 7.6800) }
    private val inDepot = tram("605", "9", 45.116444, 7.651136, stoppedMinutes = 40L)

    @Test
    fun aTramInTheDepotIsNotCounted() {
        val counts = GtfsRtProtobufParser.buildLineSummaries(onTheRoad + inDepot)

        assertEquals(listOf("9" to 4), counts.map { it.lineCode to it.activeVehicleCount })
    }

    @Test
    fun theLineOnTheMapIsCountedTheSameWay() {
        val before = listOf(LineSummary("9", setOf("9U"), 5), LineSummary("15", setOf("15U"), 6))

        val after = GttLineCatalogBuilder.updateLineSummariesForFocusLine(before, onTheRoad + inDepot, "9")

        assertEquals(listOf("9" to 4, "15" to 6), after.map { it.lineCode to it.activeVehicleCount })
    }

    @Test
    fun aLineWithOnlyVehiclesInTheDepotStaysInTheCatalogWithNone() {
        val catalog = listOf(LineSummary("9", setOf("9U"), 0), LineSummary("15", setOf("15U"), 0))
        val live = GtfsRtProtobufParser.buildLineSummaries(listOf(inDepot, tram("701", "15", 45.0700, 7.6800)))

        val shown = GttLineCatalogBuilder.mergeLiveSummariesWithStaticCatalog(live, catalog)
            .filter { it.lineCode in setOf("9", "15") }

        assertEquals(listOf("9" to 0, "15" to 1), shown.map { it.lineCode to it.activeVehicleCount })
    }

    @Test
    fun aTramDrivingPastTheDepotStillCounts() {
        val passing = tram("606", "9", 45.116444, 7.651136)

        assertEquals(1, GtfsRtProtobufParser.buildLineSummaries(listOf(passing)).single().activeVehicleCount)
    }
}
