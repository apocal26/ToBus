package com.tobus.data.realtime

import android.content.Context
import com.tobus.ToBusApplication
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.notifications.StopArrivalLiveTrackingService
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ServiceMatoLiveBridgeTest {

    private lateinit var savedProvider: (Long) -> List<BusVehicle>
    private var savedRunning: Boolean = false
    private var savedClient: MatoMqttLiveClient? = null

    private fun setServiceField(name: String, value: Any?) {
        StopArrivalLiveTrackingService::class.java
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .set(null, value)
    }

    private fun getServiceField(name: String): Any? =
        StopArrivalLiveTrackingService::class.java
            .getDeclaredField(name)
            .apply { isAccessible = true }
            .get(null)

    private fun vehicle(
        id: String,
        line: String,
        lat: Double,
        tsSec: Long,
        fetchedAtMillis: Long,
    ): BusVehicle = BusVehicle(
        entityId = id,
        vehicleId = id,
        label = id,
        rawRouteId = "${line}U",
        lineCode = line,
        tripId = "T$id",
        directionId = 0,
        latitude = lat,
        longitude = 7.6860,
        bearing = 90f,
        speedKmh = 20f,
        timestampSeconds = tsSec,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
        sourceName = "MaTO Live",
        contributingSources = setOf("MaTO Live"),
        fetchedAtMillis = fetchedAtMillis,
        hasExplicitTimestamp = true,
    )

    @Before
    fun setUp() {
        savedProvider = ServiceMatoLiveBridge.readActiveServiceVehicles
        savedRunning = getServiceField("isServiceRunning") as Boolean
        savedClient = getServiceField("activeMqttClientRef") as MatoMqttLiveClient?
    }

    @After
    fun tearDown() {
        setServiceField("isServiceRunning", savedRunning)
        setServiceField("activeMqttClientRef", savedClient)
        ServiceMatoLiveBridge.readActiveServiceVehicles = savedProvider
    }

    @Test
    fun `ToBusApplication onCreate wires ServiceMatoLiveBridge and checks isServiceRunning before reading`() {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val app = RuntimeEnvironment.getApplication()
        assertTrue("Expected Robolectric to run with ToBusApplication", app is ToBusApplication)

        // Reset to an unwired no-op first so this test fails unless ToBusApplication.onCreate() wires it
        ServiceMatoLiveBridge.readActiveServiceVehicles = { emptyList() }
        app.onCreate()

        val fakeServiceClient = MatoMqttLiveClient(isDedicatedServiceClient = true) { OkHttpClient() }
        fakeServiceClient.vehiclesById["9001"] = vehicle("9001", "4", 45.0705, nowSec - 3, nowMillis)
        setServiceField("activeMqttClientRef", fakeServiceClient)

        // Service not running: bridge must return empty without reading vehicles
        setServiceField("isServiceRunning", false)
        assertTrue(
            "Bridge must return empty while StopArrivalLiveTrackingService.isServiceRunning is false",
            ServiceMatoLiveBridge.readActiveServiceVehicles(nowMillis).isEmpty(),
        )

        // Service running: bridge must return the live vehicles from the service client
        setServiceField("isServiceRunning", true)
        val fromService = ServiceMatoLiveBridge.readActiveServiceVehicles(nowMillis)
        assertEquals(listOf("9001"), fromService.map { it.vehicleId })
    }

    @Test
    fun `mergeForegroundWithServiceMatoLive merges service vehicles with app foreground vehicles`() {
        val nowMillis = System.currentTimeMillis()
        val nowSec = nowMillis / 1000L
        val app = RuntimeEnvironment.getApplication()
        app.onCreate()

        val ctor = GttRealtimeRepository::class.java
            .getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }
        val repo = ctor.newInstance(app)

        val fakeServiceClient = MatoMqttLiveClient(isDedicatedServiceClient = true) { OkHttpClient() }
        fakeServiceClient.vehiclesById["4001"] = vehicle("4001", "4", 45.0725, nowSec - 2, nowMillis)
        fakeServiceClient.vehiclesById["4003"] = vehicle("4003", "4", 45.0740, nowSec - 3, nowMillis)
        fakeServiceClient.vehiclesById["5001"] = vehicle("5001", "15", 45.0680, nowSec - 3, nowMillis)
        setServiceField("activeMqttClientRef", fakeServiceClient)
        setServiceField("isServiceRunning", true)

        val foreground = listOf(
            vehicle("4001", "4", 45.0700, nowSec - 20, nowMillis - 15_000L),
            vehicle("4002", "4", 45.0710, nowSec - 5, nowMillis),
        )

        val mergedFocused = repo.mergeForegroundWithServiceMatoLive(
            foregroundMato = foreground,
            focusLine = "4",
            nowMillis = nowMillis,
        )
        assertEquals(setOf("4001", "4002", "4003"), mergedFocused.map { it.vehicleId }.toSet())
        val updated4001 = mergedFocused.single { it.vehicleId == "4001" }
        assertEquals(45.0725, updated4001.latitude, 1e-6)
        assertEquals(nowSec - 2, updated4001.timestampSeconds)

        val mergedAllLines = repo.mergeForegroundWithServiceMatoLive(
            foregroundMato = foreground,
            focusLine = null,
            nowMillis = nowMillis,
        )
        assertEquals(setOf("4001", "4002", "4003", "5001"), mergedAllLines.map { it.vehicleId }.toSet())

        // Once the service stops, live reads immediately fall back to foreground vehicles only
        setServiceField("isServiceRunning", false)
        val mergedStopped = repo.mergeForegroundWithServiceMatoLive(
            foregroundMato = foreground,
            focusLine = "4",
            nowMillis = nowMillis,
        )
        assertEquals(listOf("4001", "4002"), mergedStopped.map { it.vehicleId })
    }
}
