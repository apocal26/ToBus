package com.tobus.ui.components

import com.tobus.ui.map.maplibre.computeBottomSheetAdjustedLat
import com.tobus.ui.map.maplibre.computeScreenDisplacementDp
import com.tobus.ui.map.maplibre.isCameraFlyTargetingVehicle
import com.tobus.ui.map.maplibre.shouldDetachBusFollowAfterGesture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BusCameraFollowTest {

    private val turinLat = 45.0703
    private val turinLon = 7.6869

    @Test
    fun bottomSheetAdjustedLat_leavesLatUnchangedWhenDisabled() {
        val adjusted = computeBottomSheetAdjustedLat(
            lat = turinLat,
            mlZoom = 15.0,
            shiftForBottomSheet = false,
        )
        assertEquals(turinLat, adjusted, 1e-9)
    }

    @Test
    fun bottomSheetAdjustedLat_shiftsSouthByExpected88DpWhenEnabled() {
        val mlZoom = 15.0
        val adjustedLat = computeBottomSheetAdjustedLat(
            lat = turinLat,
            mlZoom = mlZoom,
            shiftForBottomSheet = true,
        )
        assertTrue("Expected camera target south of bus so bus renders above card", adjustedLat < turinLat)
        val displacementDp = computeScreenDisplacementDp(
            lat1 = turinLat,
            lon1 = turinLon,
            lat2 = adjustedLat,
            lon2 = turinLon,
            mlZoom = mlZoom,
        )
        assertEquals(88.0, displacementDp, 0.5)
    }

    @Test
    fun shouldDetachBusFollowAfterGesture_keepsFollowingOnPinchZoomIn() {
        val startZoom = 14.5
        val endZoom = 16.0
        val startAnchorLat = computeBottomSheetAdjustedLat(turinLat, startZoom, shiftForBottomSheet = true)

        val detach = shouldDetachBusFollowAfterGesture(
            gestureStartLat = startAnchorLat,
            gestureStartLon = turinLon,
            gestureStartMlZoom = startZoom,
            endLat = startAnchorLat,
            endLon = turinLon,
            endMlZoom = endZoom,
            busLat = turinLat,
            busLon = turinLon,
            shiftForBottomSheet = true,
        )
        assertFalse("Pinch-zooming in should preserve bus follow at the new zoom level", detach)
    }

    @Test
    fun shouldDetachBusFollowAfterGesture_keepsFollowingOnPinchZoomOut() {
        val startZoom = 16.0
        val endZoom = 13.5
        val startAnchorLat = computeBottomSheetAdjustedLat(turinLat, startZoom, shiftForBottomSheet = true)

        val detach = shouldDetachBusFollowAfterGesture(
            gestureStartLat = startAnchorLat,
            gestureStartLon = turinLon,
            gestureStartMlZoom = startZoom,
            endLat = startAnchorLat,
            endLon = turinLon,
            endMlZoom = endZoom,
            busLat = turinLat,
            busLon = turinLon,
            shiftForBottomSheet = true,
        )
        assertFalse("Pinch-zooming out should preserve bus follow", detach)
    }

    @Test
    fun shouldDetachBusFollowAfterGesture_keepsFollowingOnTinyJitter() {
        val mlZoom = 15.0
        val anchorLat = computeBottomSheetAdjustedLat(turinLat, mlZoom, shiftForBottomSheet = true)
        val detach = shouldDetachBusFollowAfterGesture(
            gestureStartLat = anchorLat,
            gestureStartLon = turinLon,
            gestureStartMlZoom = mlZoom,
            endLat = anchorLat + 0.00005,
            endLon = turinLon + 0.00005,
            endMlZoom = mlZoom,
            busLat = turinLat,
            busLon = turinLon,
            shiftForBottomSheet = true,
        )
        assertFalse("Tiny finger jitter should not accidentally detach follow", detach)
    }

    @Test
    fun shouldDetachBusFollowAfterGesture_detachesOnDeliberateManualPan() {
        val mlZoom = 15.0
        val anchorLat = computeBottomSheetAdjustedLat(turinLat, mlZoom, shiftForBottomSheet = true)
        // Pan ~450m east (well over 84dp at zoom 15)
        val detach = shouldDetachBusFollowAfterGesture(
            gestureStartLat = anchorLat,
            gestureStartLon = turinLon,
            gestureStartMlZoom = mlZoom,
            endLat = anchorLat,
            endLon = turinLon + 0.0055,
            endMlZoom = mlZoom,
            busLat = turinLat,
            busLon = turinLon,
            shiftForBottomSheet = true,
        )
        assertTrue("Deliberate manual pan away from the bus should detach follow", detach)
    }

    @Test
    fun shouldDetachBusFollowAfterGesture_detachesWhenDraggingFarEvenWhileZooming() {
        val startZoom = 15.0
        val endZoom = 14.0
        val anchorLat = computeBottomSheetAdjustedLat(turinLat, startZoom, shiftForBottomSheet = true)
        // Pan ~1.5km across town while zooming out
        val detach = shouldDetachBusFollowAfterGesture(
            gestureStartLat = anchorLat,
            gestureStartLon = turinLon,
            gestureStartMlZoom = startZoom,
            endLat = anchorLat + 0.012,
            endLon = turinLon + 0.012,
            endMlZoom = endZoom,
            busLat = turinLat,
            busLon = turinLon,
            shiftForBottomSheet = true,
        )
        assertTrue("Dragging far across the map while zooming should detach follow", detach)
    }

    @Test
    fun isCameraFlyTargetingVehicle_distinguishesBusFocusFromRouteOrGpsFly() {
        assertTrue(
            isCameraFlyTargetingVehicle(
                targetLat = turinLat + 0.0002,
                targetLon = turinLon + 0.0002,
                busLat = turinLat,
                busLon = turinLon,
            ),
        )
        assertFalse(
            isCameraFlyTargetingVehicle(
                targetLat = turinLat + 0.008,
                targetLon = turinLon,
                busLat = turinLat,
                busLon = turinLon,
            ),
        )
    }
}
