package com.tobus.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import com.tobus.ui.map.maplibre.headingOf
import com.tobus.ui.map.maplibre.turnBetween
import com.tobus.ui.map.maplibre.turnedTowards
import com.tobus.ui.state.MapLocationController
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.state.hasWalked
import com.tobus.ui.stopcard.metersFromUser
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapLocationControllerTest {

    /**
     * Without network location (switched off, or a phone without Google services) the system leaves the GPS off for a
     * request that does not ask for accuracy: "Near me" stayed without a position (seen on the emulator on 25/12).
     */
    @Test
    fun fusedProvider_isAskedForAccuracy_soThatItMayUseTheGps() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        manager.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        manager.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)

        val controller = MapLocationController(app, MutableStateFlow(ToBusUiState()), {}, { 1L })
        controller.onLocationPermissionResult(granted = true)

        val requests = manager.getLocationRequests(LocationManager.FUSED_PROVIDER)
        assertEquals(setOf(LocationRequest.QUALITY_HIGH_ACCURACY), requests.map { it.quality }.toSet())
        controller.stopLocationUpdates()
        assertEquals(0, manager.getLocationRequests(LocationManager.FUSED_PROVIDER).size)
    }

    private fun buttonTappedAt(lat: Double, lon: Double): MutableStateFlow<ToBusUiState> {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val state = MutableStateFlow(
            ToBusUiState(isUserLocationEnabled = true, userLocation = UserLocationState(lat, lon, 10f, 1L)),
        )
        MapLocationController(app, state, {}, { 1L }).onUserLocationButtonClicked()
        return state
    }

    /** In Mondovi' the map used to fly 50 km north of the user: only Turin's surroundings were accepted. */
    @Test
    fun theMapReachesWhoIsAtTheFarthestStops() {
        val target = buttonTappedAt(44.3852, 7.83251).value.cameraFlyRequest!!.target
        assertEquals(44.3852, target.centerLat, 1e-6)
        assertEquals(7.83251, target.centerLon, 1e-6)
    }

    @Test
    fun farFromTheNetwork_theMapStays_andTheTapTurnsThePositionOff() {
        val state = buttonTappedAt(41.9028, 12.4964).value
        assertEquals(null, state.cameraFlyRequest)
        assertEquals(false, state.isUserLocationEnabled)
    }

    /** Walking, a fix every 9 seconds left the dot a whole crossing behind (asked on 02/01/2027). Standing still it costs as before. */
    @Test
    fun theGpsIsAskedOftenOnlyWhileTheUserWalks() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = shadowOf(app.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        manager.setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        manager.setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        val controller = MapLocationController(app, MutableStateFlow(ToBusUiState()), {}, { 1L })
        controller.onLocationPermissionResult(granted = true)
        fun intervals() = manager.getLocationRequests(LocationManager.FUSED_PROVIDER).map { it.intervalMillis }
        fun fixAt(lat: Double) {
            manager.simulateLocation(
                Location(LocationManager.FUSED_PROVIDER).apply {
                    latitude = lat
                    longitude = 7.68
                    accuracy = 8f
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                },
            )
            shadowOf(Looper.getMainLooper()).idle()
        }
        // With it, at the start, the single request for a position at once
        assertEquals(setOf(2_000L), intervals().toSet())
        fixAt(45.0700)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(46))
        assertEquals("standing still", listOf(9_000L), intervals())
        fixAt(45.0702)
        assertEquals("walking again, and one request only", listOf(2_000L), intervals())
        controller.stopLocationUpdates()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60))
        assertEquals("the timer does not turn it on again", emptyList<Long>(), intervals())
    }

    @Test
    fun aWanderingFixIsNotAStep() {
        assertFalse(hasWalked(9.0, 5f))
        assertFalse(hasWalked(25.0, 30f))
        assertTrue(hasWalked(25.0, 12f))
    }

    @Test
    fun theStopCardTellsTheDistanceOnlyWhenItIsWorthSomething() {
        val user = UserLocationState(45.0700, 7.6800, 12f, 1L)
        assertEquals(220, metersFromUser(user, 45.0720, 7.6800))
        assertNull("no position", metersFromUser(null, 45.0720, 7.6800))
        assertNull("position too vague", metersFromUser(user.copy(accuracyMeters = 250f), 45.0720, 7.6800))
        assertNull("from Rome", metersFromUser(user.copy(lat = 41.9, lon = 12.5), 45.0720, 7.6800))
    }

    /** Device to world, east-north-up. The cone is the same flat in the hand or held up as for a photo. */
    @Test
    fun theConePointsWhereTheUserLooks_howeverThePhoneIsHeld() {
        val flatToNorth = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val uprightToNorth = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
        val flatToEast = floatArrayOf(0f, 1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f)
        assertEquals(0f, headingOf(flatToNorth, Surface.ROTATION_0)!!, 0.1f)
        assertEquals(0f, headingOf(uprightToNorth, Surface.ROTATION_0)!!, 0.1f)
        assertEquals(90f, headingOf(flatToEast, Surface.ROTATION_0)!!, 0.1f)
        // Turned on its side, the side now on top is the one that looks ahead
        assertEquals(90f, headingOf(flatToNorth, Surface.ROTATION_90)!!, 0.1f)
        assertEquals(270f, headingOf(flatToNorth, Surface.ROTATION_270)!!, 0.1f)
        val uprightOnItsSide = floatArrayOf(0f, -1f, 0f, 0f, 0f, -1f, 1f, 0f, 0f)
        assertEquals(0f, headingOf(uprightOnItsSide, Surface.ROTATION_90)!!, 0.1f)
    }

    @Test
    fun theConeTurnsByTheShorterWay() {
        assertEquals(20f, turnBetween(350f, 10f), 0.01f)
        assertEquals(-20f, turnBetween(10f, 350f), 0.01f)
        assertEquals(355f, turnedTowards(350f, 10f, 0.25f), 0.01f)
    }
}
