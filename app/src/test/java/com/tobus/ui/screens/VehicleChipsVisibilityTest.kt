package com.tobus.ui.screens

import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.ui.map.showsVehicleChips
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 31/12/2026: without the location the row was only fleet numbers over the map; with it, it says which vehicle is near. */
class VehicleChipsVisibilityTest {
    private val settings = UserWidgetSettings()

    @Test
    fun appearsWithTheLocationOnly() {
        assertFalse(showsVehicleChips(settings, hasDistances = false, isTouchExplorationOn = false))
        assertTrue(showsVehicleChips(settings, hasDistances = true, isTouchExplorationOn = false))
    }

    @Test
    fun staysForWhoAskedForFleetNumbersAndForScreenReaders() {
        assertTrue(showsVehicleChips(settings.copy(showVehicleLabels = true), hasDistances = false, isTouchExplorationOn = false))
        assertTrue(showsVehicleChips(settings, hasDistances = false, isTouchExplorationOn = true))
    }

    @Test
    fun theSwitchHidesItEverywhere() {
        val off = settings.copy(showNearbyVehicles = false, showVehicleLabels = true)
        assertFalse(showsVehicleChips(off, hasDistances = true, isTouchExplorationOn = true))
    }
}
