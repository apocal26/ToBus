package com.tobus

import com.tobus.ui.illustration.LeadVehicle
import com.tobus.ui.illustration.LeadVehicleModel
import com.tobus.ui.map.loadingRoadCreep
import com.tobus.ui.map.loadingRoadTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingRoadTest {
    @Test
    fun `arrives only when everything is loaded`() {
        assertEquals(1f, loadingRoadTarget(3, 3), 0f)
        for (ready in 0..2) assertTrue(loadingRoadCreep(ready, 3) < 1f)
    }

    @Test
    fun `waiting never takes it as far as the next step`() {
        for (ready in 0..2) {
            assertTrue(loadingRoadTarget(ready, 3) < loadingRoadCreep(ready, 3))
            assertTrue(loadingRoadCreep(ready, 3) < loadingRoadTarget(ready + 1, 3))
        }
    }

    /** The metro used to be drawn as a bus. */
    @Test
    fun `each line has its own vehicle`() {
        for (code in listOf("METRO", "M1", "metro")) assertEquals(code, LeadVehicle.METRO, LeadVehicleModel.kindOf(code))
        assertEquals(LeadVehicle.TRAM, LeadVehicleModel.kindOf("4"))
        for (code in listOf("35", "VEN1", "")) assertEquals(code, LeadVehicle.BUS, LeadVehicleModel.kindOf(code))
    }
}
