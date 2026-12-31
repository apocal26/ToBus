package com.tobus.ui.components

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.ui.map.maplibre.LastDrawn
import com.tobus.ui.map.maplibre.buildBusesFeatureCollection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The map is redrawn for an update only when a vehicle looks or stands different from what is already shown. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LastDrawnTest {

    private val tram = BusVehicle(
        entityId = "1364", vehicleId = "1364", label = "1364", rawRouteId = "9U", lineCode = "9", tripId = null,
        directionId = 0, latitude = 45.0786, longitude = 7.6652, bearing = 40f, speedKmh = null,
        timestampSeconds = 1_798_200_000L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO, fetchedAtMillis = 1L,
    )

    private fun drawing(
        bus: BusVehicle = tram,
        selected: String? = null,
        crowded: Set<String> = emptySet(),
        directions: Map<String, Int?> = emptyMap(),
        labels: Boolean = false,
    ) = buildBusesFeatureCollection(
        vehicles = listOf(bus),
        poseForBus = { Triple(it.latitude, it.longitude, it.bearing) },
        selectedVehicleId = selected,
        busHealthById = emptyMap(),
        resolvedDirectionById = directions,
        colorByDirection = true,
        showVehicleLabels = labels,
        crowdedVehicleIds = crowded,
    )

    @Test
    fun anUpdateThatChangesNothingLeavesTheMapAlone() {
        val drawn = LastDrawn()
        val source = Any()
        assertTrue(drawn.isNew(source, drawing()))
        // The feed confirms a tram standing at the lights
        assertFalse(drawn.isNew(source, drawing(tram.copy(timestampSeconds = 1_798_200_030L, fetchedAtMillis = 2L))))
    }

    @Test
    fun whateverCanBeSeenIsDrawn() {
        listOf(
            drawing(tram.copy(latitude = 45.0787)),
            drawing(tram.copy(bearing = 41f)),
            drawing(selected = "1364"),
            drawing(crowded = setOf("1364")),
            drawing(directions = mapOf("1364" to 1)),
            drawing(labels = true),
        ).forEachIndexed { i, changed ->
            val drawn = LastDrawn()
            val source = Any()
            drawn.isNew(source, drawing())
            assertTrue("change $i", drawn.isNew(source, changed))
            assertTrue("change $i, and back", drawn.isNew(source, drawing()))
        }
    }

    @Test
    fun aReloadedStyleIsFilledAgain() {
        val drawn = LastDrawn()
        drawn.isNew(Any(), drawing())
        assertTrue(drawn.isNew(Any(), drawing()))
    }
}
