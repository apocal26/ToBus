package com.tobus.data.network

import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.realtime.rememberOfficialInputsOfWidgetRead
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * 25/12/2026, network just back: the widget had read the whole city, the user opened line 10 and the first tram heard on the MaTO
 * stream made the others disappear, 6 → 3 for some seconds.
 */
@RunWith(RobolectricTestRunner::class)
class StreamAfterWidgetReadTest {
    private val repository by lazy { GttRealtimeRepository.getInstance(RuntimeEnvironment.getApplication()) }
    private val now = System.currentTimeMillis()

    // Line 10 between Statuto and Lingotto, as the feed gave it that evening
    private val trams = listOf("1354" to 45.0332, "1362" to 45.0951, "1366" to 45.0560, "1392" to 45.0418, "1370" to 45.0745, "1378" to 45.1003)
        .map { (id, latitude) -> tram(id, latitude) }

    private fun tram(id: String, latitude: Double, source: String = "GTT Ufficiale") = BusVehicle(
        entityId = id, vehicleId = id, label = id, rawRouteId = "10U", lineCode = "10", tripId = null, directionId = 0,
        latitude = latitude, longitude = 7.6650, bearing = 20f, speedKmh = null, timestampSeconds = now / 1000L - 12L, stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO, sourceName = source, contributingSources = setOf(source), fetchedAtMillis = now,
        hasExplicitTimestamp = true,
    )

    @Before
    fun widgetReadTheCity() {
        reset()
        repository.lastFocusLine = "10"
        repository.lastSnapshot = LiveFeedSnapshot(
            feedTimestampSeconds = now / 1000L, fetchedAtMillis = now, allVehicles = trams, availableLines = emptyList(),
            sourceStatuses = emptyList(), alerts = emptyList(), healthyOfficialGtfsOnline = true,
        )
    }

    @After
    fun reset() {
        repository.lastSnapshot = null
        repository.lastFocusLine = null
        repository.lastGttRawVehicles = emptyList()
        repository.lastGttFetchedAtMillis = 0L
        repository.lastBusOneRawVehicles = emptyList()
        repository.lastBusOneFetchedAtMillis = 0L
        repository.matoMqttClient.vehiclesById.clear()
        // One repository for the whole process: vehicles just verified stay shown for a while, from one test to the next too
        repository.verifiedDropoutGraceCache.clear()
        repository.kinematicTracker.clear()
    }

    private fun shownAfterFirstTramHeard(): Set<String> {
        repository.matoMqttClient.vehiclesById["1354"] = tram("1354", 45.0333, source = "MaTO Live")
        return repository.getLiveMatoOverlaySnapshot(DataSourceMode.AUTO)!!.allVehicles.map { it.vehicleId }.toSet()
    }

    @Test
    fun `the first tram heard on the stream does not hide the others`() {
        repository.rememberOfficialInputsOfWidgetRead(gttVehicles = trams, busOneVehicles = null, atMillis = now)
        assertEquals(trams.map { it.vehicleId }.toSet(), shownAfterFirstTramHeard())
    }

    /** The limit against ghosts is the one of the app's own reads: positions known for over two minutes are not brought back. */
    @Test
    fun `an old widget read brings nothing back`() {
        repository.rememberOfficialInputsOfWidgetRead(gttVehicles = trams, busOneVehicles = null, atMillis = now - 121_000L)
        assertEquals(setOf("1354"), shownAfterFirstTramHeard())
    }

    @Test
    fun `a source that did not answer the widget keeps what the app knew`() {
        repository.rememberOfficialInputsOfWidgetRead(gttVehicles = trams, busOneVehicles = trams, atMillis = now)
        repository.rememberOfficialInputsOfWidgetRead(gttVehicles = null, busOneVehicles = null, atMillis = now + 5_000L)
        assertEquals(now, repository.lastGttFetchedAtMillis)
        assertTrue(repository.lastBusOneRawVehicles.size == 6)
    }
}
