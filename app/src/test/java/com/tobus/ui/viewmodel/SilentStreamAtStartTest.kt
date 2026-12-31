package com.tobus.ui.viewmodel

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.ui.state.isStreamStillSilent
import com.tobus.ui.state.updatedAtAfterStreamPush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Opening the app on line 9 showed "No active trams now" for about a second, with 5 trams running (25/12/2026). */
class SilentStreamAtStartTest {
    private val tram = BusVehicle(
        entityId = "1359", vehicleId = "1359", label = "1359", rawRouteId = "9U", lineCode = "9", tripId = null, directionId = 0,
        latitude = 45.05, longitude = 7.68, bearing = null, speedKmh = null, timestampSeconds = 1_766_686_000L, stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
    )

    @Test
    fun `an empty stream before the first refresh says nothing`() {
        assertTrue(isStreamStillSilent(emptyList(), lastUpdatedMillis = null))
    }

    @Test
    fun `vehicles from the stream are shown at once`() {
        assertFalse(isStreamStillSilent(listOf(tram), lastUpdatedMillis = null))
    }

    @Test
    fun `after a complete refresh an empty line is really empty`() {
        assertFalse(isStreamStillSilent(emptyList(), lastUpdatedMillis = 1_766_686_000_000L))
    }

    @Test
    fun `the first vehicles heard are not the count of the line until the refresh answers`() {
        assertNull(updatedAtAfterStreamPush(isLoadingFeed = true, lastUpdatedMillis = null, streamMillis = 5L))
        assertEquals(5L, updatedAtAfterStreamPush(isLoadingFeed = false, lastUpdatedMillis = 1L, streamMillis = 5L))
    }

    @Test
    fun `with the refresh failed the stream alone is enough`() {
        assertEquals(5L, updatedAtAfterStreamPush(isLoadingFeed = false, lastUpdatedMillis = null, streamMillis = 5L))
    }
}
