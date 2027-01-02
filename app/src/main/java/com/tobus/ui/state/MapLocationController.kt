package com.tobus.ui.state

import com.tobus.data.preferences.setLastKnownUserLocation
import com.tobus.core.haversineMeters
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.tobus.core.ServiceArea
import com.tobus.core.tr
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import java.util.function.Consumer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Walking, the dot has to keep up with the step; standing still, the GPS is asked as rarely as before. */
internal enum class LocationPace(val intervalMs: Long, val distanceMeters: Float) {
    WALKING(2_000L, 3f),
    STILL(9_000L, 10f),
}

private const val STILL_AFTER_MS = 45_000L
private const val SAVE_EVERY_MS = 9_000L

/** A fix that wanders around a person standing still is not a step: a move counts past this, or past the error of the fix itself. */
internal fun hasWalked(metersFromAnchor: Double, accuracyMeters: Float): Boolean = metersFromAnchor > maxOf(10f, accuracyMeters)

/**
 * Manages optional foreground-only GPS tracking and camera fly-to-user behavior for [ToBusViewModel].
 *
 * Updates are strictly bound to foreground visibility (`ON_START` / `ON_STOP`) so background
 * battery usage remains zero.
 */
internal class MapLocationController(
    private val appContext: Context,
    private val uiState: MutableStateFlow<ToBusUiState>,
    private val syncLinePickerState: () -> Unit,
    private val nextCameraFlyId: () -> Long,
) {
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private var activeLocationListener: LocationListener? = null
    private var currentLocationCancelSignal: CancellationSignal? = null
    private var pendingCenterOnNextFix: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val slowDown = Runnable { changePace(LocationPace.STILL) }
    private var pace = LocationPace.WALKING
    private var anchor: Location? = null
    private var savedAtMillis = 0L

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun resumeIfEnabled() {
        if (uiState.value.isUserLocationEnabled && hasLocationPermission()) {
            startLocationUpdates(centerOnNextFix = false)
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        if (granted) {
            enableAndCenterUserLocation()
        } else {
            uiState.update {
                it.copy(
                    isUserLocationEnabled = false,
                    isLocatingUser = false,
                    userLocation = null,
                    statusToast = tr("Permesso posizione non concesso", "Location permission denied"),
                )
            }
            syncLinePickerState()
        }
    }

    /**
     * Discreet 3-state GPS toggle when permission is already granted:
     * 1. Off -> turn ON and smoothly fly to user position
     * 2. On & map panned away -> smoothly re-center on user position
     * 3. On & already centered on user -> turn OFF cleanly to save battery
     */
    fun onUserLocationButtonClicked() {
        if (!hasLocationPermission()) return
        val state = uiState.value
        if (!state.isUserLocationEnabled) {
            enableAndCenterUserLocation()
            return
        }

        val loc = state.userLocation
        if (loc == null) {
            startLocationUpdates(centerOnNextFix = true)
            return
        }

        val distFromCenter = haversineMeters(
            state.camera.centerLat,
            state.camera.centerLon,
            loc.lat,
            loc.lon,
        )
        // Far from GTT's area the map cannot get there: the second tap turns the position off, as when it is centred
        val isReachable = ServiceArea.contains(loc.lat, loc.lon)
        if (isReachable && (distFromCenter > 85.0 || state.camera.zoom < 14.5)) {
            flyCameraToUser(loc, announceNearestStop = true)
        } else {
            stopLocationUpdates()
            uiState.update {
                it.copy(
                    isUserLocationEnabled = false,
                    isLocatingUser = false,
                    userLocation = null,
                    statusToast = tr("Posizione GPS disattivata", "GPS location disabled"),
                )
            }
            syncLinePickerState()
        }
    }

    fun stopLocationUpdates() {
        mainHandler.removeCallbacks(slowDown)
        anchor = null
        currentLocationCancelSignal?.cancel()
        currentLocationCancelSignal = null
        activeLocationListener?.let { listener ->
            runCatching { locationManager?.removeUpdates(listener) }
        }
        activeLocationListener = null
    }

    private fun enableAndCenterUserLocation() {
        val lm = locationManager
        if (lm == null) {
            uiState.update { it.copy(statusToast = tr("Servizio GPS non disponibile", "GPS service unavailable")) }
            return
        }
        val anyEnabled = runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
        if (!anyEnabled) {
            uiState.update {
                it.copy(
                    isUserLocationEnabled = false,
                    isLocatingUser = false,
                    statusToast = tr(
                        "Attiva la geolocalizzazione sul dispositivo",
                        "Enable location services on your device",
                    ),
                )
            }
            return
        }

        uiState.update { it.copy(isUserLocationEnabled = true, isLocatingUser = true) }
        startLocationUpdates(centerOnNextFix = true)
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(centerOnNextFix: Boolean) {
        if (!hasLocationPermission()) return
        val lm = locationManager ?: return
        stopLocationUpdates()
        pendingCenterOnNextFix = centerOnNextFix

        // 1. Check freshest cached system fix for instant feedback
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

        val bestLastKnown = providers
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .filter { loc -> System.currentTimeMillis() - loc.time <= 10 * 60_000L }
            .maxByOrNull { it.time }

        if (bestLastKnown != null) {
            handleNewLocation(bestLastKnown, fromFreshFix = false)
        }

        // 2. Request lightweight foreground updates (stopped immediately on ON_STOP)
        val listener = LocationListener { location ->
            handleNewLocation(location, fromFreshFix = true)
        }
        activeLocationListener = listener
        pace = LocationPace.WALKING
        mainHandler.postDelayed(slowDown, STILL_AFTER_MS)
        val primaryProviders = primaryProviders(lm)
        requestUpdates(lm, primaryProviders, listener)

        // 3. Kick off a single immediate fresh fix on API 30+ if no recent lastKnown fix exists
        if (bestLastKnown == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fastProvider = primaryProviders.firstOrNull() ?: return
            val cancel = CancellationSignal()
            currentLocationCancelSignal = cancel
            runCatching {
                val onFix = Consumer<Location?> { loc ->
                    if (loc != null) {
                        handleNewLocation(loc, fromFreshFix = true)
                    } else if (uiState.value.userLocation == null) {
                        uiState.update { it.copy(isLocatingUser = false) }
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    lm.getCurrentLocation(fastProvider, accurateRequest(pace), cancel, appContext.mainExecutor, onFix)
                } else {
                    lm.getCurrentLocation(fastProvider, cancel, appContext.mainExecutor, onFix)
                }
            }
        }
    }

    private fun primaryProviders(lm: LocationManager): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
        ) {
            listOf(LocationManager.FUSED_PROVIDER)
        } else {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        }

    @SuppressLint("MissingPermission")
    private fun requestUpdates(lm: LocationManager, providers: List<String>, listener: LocationListener) {
        providers.forEach { provider ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    lm.requestLocationUpdates(provider, accurateRequest(pace), appContext.mainExecutor, listener)
                } else {
                    lm.requestLocationUpdates(provider, pace.intervalMs, pace.distanceMeters, listener, Looper.getMainLooper())
                }
            }
        }
    }

    /** Asking again with the same listener replaces the request: no second one is left running. */
    private fun changePace(next: LocationPace) {
        val listener = activeLocationListener ?: return
        val lm = locationManager ?: return
        if (pace == next || !hasLocationPermission()) return
        pace = next
        requestUpdates(lm, primaryProviders(lm), listener)
    }

    private fun followPace(location: Location) {
        val from = anchor
        if (from == null) {
            anchor = location
            return
        }
        if (!hasWalked(haversineMeters(from.latitude, from.longitude, location.latitude, location.longitude), location.accuracy)) return
        anchor = location
        changePace(LocationPace.WALKING)
        mainHandler.removeCallbacks(slowDown)
        mainHandler.postDelayed(slowDown, STILL_AFTER_MS)
    }

    /**
     * The plain overloads ask for a balanced fix, for which the system never turns the GPS on: without network location
     * (switched off, or a phone without Google services) no position ever came. Only in foreground and while the user
     * keeps the position on, as on Android 11 and older, where the GPS is asked for by name.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun accurateRequest(pace: LocationPace): LocationRequest = LocationRequest.Builder(pace.intervalMs)
        .setMinUpdateDistanceMeters(pace.distanceMeters)
        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
        .build()

    private fun handleNewLocation(location: Location, fromFreshFix: Boolean) {
        val nowMillis = System.currentTimeMillis()
        val stateLoc = UserLocationState(
            lat = location.latitude,
            lon = location.longitude,
            accuracyMeters = location.accuracy.coerceIn(5f, 300f),
            updatedAtMillis = nowMillis,
        )
        if (nowMillis - savedAtMillis >= SAVE_EVERY_MS) {
            savedAtMillis = nowMillis
            com.tobus.data.preferences.ToBusPreferences.getInstance(appContext)
                .setLastKnownUserLocation(location.latitude, location.longitude, nowMillis)
        }
        if (fromFreshFix) followPace(location)
        uiState.update {
            it.copy(
                userLocation = stateLoc,
                isLocatingUser = if (fromFreshFix) false else it.isLocatingUser && pendingCenterOnNextFix,
            )
        }
        syncLinePickerState()
        if (pendingCenterOnNextFix) {
            pendingCenterOnNextFix = false
            flyCameraToUser(stateLoc, announceNearestStop = true)
            uiState.update { it.copy(isLocatingUser = false) }
        }
    }

    private fun flyCameraToUser(loc: UserLocationState, announceNearestStop: Boolean) {
        if (!ServiceArea.contains(loc.lat, loc.lon)) {
            uiState.update { it.copy(statusToast = tr("Sei fuori dall'area servita da GTT", "You are outside the area served by GTT")) }
            return
        }
        val currentZoom = uiState.value.camera.zoom
        val target = CameraState(
            centerLat = loc.lat,
            centerLon = loc.lon,
            zoom = currentZoom.coerceAtLeast(15.6).coerceAtMost(CameraState.MAX_ZOOM),
        )
        val nearestToast = if (announceNearestStop) {
            val stops = uiState.value.routePatterns.flatMap { it.stops }
            val nearest = stops.minByOrNull {
                haversineMeters(loc.lat, loc.lon, it.lat, it.lon)
            }
            if (nearest != null) {
                val meters = haversineMeters(loc.lat, loc.lon, nearest.lat, nearest.lon).toInt()
                if (meters <= 500) {
                    tr(
                        "Fermata vicina: ${shortTurinPlaceName(nearest.name)} (${meters} m)",
                        "Nearby stop: ${shortTurinPlaceName(nearest.name)} (${meters} m)",
                    )
                } else {
                    null
                }
            } else {
                null
            }
        } else {
            null
        }
        val flyId = nextCameraFlyId()
        uiState.update {
            it.copy(
                cameraFlyRequest = CameraFlyRequest(target = target, id = flyId),
                statusToast = nearestToast ?: it.statusToast,
            )
        }
    }
}
