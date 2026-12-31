package com.tobus.ui.screens

import com.tobus.ui.map.needsLoadingScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadingScreenTest {

    @Test
    fun atTheOpeningItWaitsForMapRouteAndVehicles() {
        assertTrue(needsLoadingScreen(isMapReady = false, isRoutePending = false, isFeedPending = false, hasShownFirstLine = false))
        assertTrue(needsLoadingScreen(isMapReady = true, isRoutePending = true, isFeedPending = false, hasShownFirstLine = false))
        assertTrue(needsLoadingScreen(isMapReady = true, isRoutePending = false, isFeedPending = true, hasShownFirstLine = false))
        assertFalse(needsLoadingScreen(isMapReady = true, isRoutePending = false, isFeedPending = false, hasShownFirstLine = false))
    }

    /** 31/12/2026: every change of line darkened the map for 0.7 s. */
    @Test
    fun aChangeOfLineNeverCoversTheMap() {
        assertFalse(needsLoadingScreen(isMapReady = true, isRoutePending = true, isFeedPending = true, hasShownFirstLine = true))
    }

    /** Another map style is built again from nothing: without the cover the background flashed. */
    @Test
    fun aMapThatIsBuiltAgainIsCovered() {
        assertTrue(needsLoadingScreen(isMapReady = false, isRoutePending = false, isFeedPending = false, hasShownFirstLine = true))
    }
}
