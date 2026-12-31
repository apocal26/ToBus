package com.tobus.ui.viewmodel

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.LocationManager
import android.location.LocationRequest
import androidx.test.core.app.ApplicationProvider
import com.tobus.ui.state.MapLocationController
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.UserLocationState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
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
}
