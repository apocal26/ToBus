package com.tobus.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import com.tobus.data.model.ActiveLiveTrackState
import com.tobus.data.model.AppLocale
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LiveBusMatchResult
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The followed vehicle goes silent (tunnel, phone offline): the notification used to stay on "4 min" for two minutes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlertSilentVehicleTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val prefs = ToBusPreferences.getInstance(app)
    private val start = System.currentTimeMillis()
    private val rule = StopArrivalAlertRule(
        // One of its own for each test: the engine remembers when it last refreshed a silent alert, and on a busy computer
        // the memory of the previous test made the next one skip its first refresh
        id = "silent-${System.nanoTime()}", lineCode = "12", stopId = "s", stopCode = "1284", stopName = "Politecnico",
        directionId = 0, lat = 45.0620, lon = 7.6620,
    )
    private val track = ActiveLiveTrackState(
        ruleId = rule.id, windowInstanceKey = "w", lockedVehicleId = "7", vehicleLabel = "7",
        initialRemainingMeters = 2_000.0, maxProgressPermille = 300, hasAlertedOnce = true,
        lastSeenAtMillis = start, lastRemainingMeters = 1_060.0, lastEtaSeconds = 220L, lastIntermediateStops = 2,
        isManualTest = false, windowEndEpochMillis = start + 900_000L, lastBusTimestampSeconds = start / 1_000L,
    )
    private val otherBus = BusVehicle(
        entityId = "e", vehicleId = "99", label = "99", rawRouteId = "4U", lineCode = "4", tripId = null, directionId = 0,
        latitude = 45.07, longitude = 7.68, bearing = null, speedKmh = null, timestampSeconds = start / 1_000L,
        stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
    )

    @Before
    fun setUp() {
        AppLocale.setTestLocaleOverride(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        prefs.upsertStopArrivalAlertRule(rule)
        prefs.upsertActiveLiveTrackState(track)
    }

    @After
    fun tearDown() {
        prefs.removeActiveLiveTrackState(rule.id)
        prefs.deleteStopArrivalAlertRule(rule.id)
        AppLocale.setTestLocaleOverride(null)
    }

    private fun notificationAfter(seconds: Long, bus: BusVehicle = otherBus): Notification? {
        runBlocking {
            StopArrivalAlertEngine.refreshActiveFromForegroundSnapshot(app, listOf(bus), "TEST", start + seconds * 1_000L)
        }
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return shadowOf(manager).allNotifications.singleOrNull()
    }

    private fun Notification.text(key: String) = extras.getCharSequence(key).toString()

    @Test
    fun `the countdown goes on and stops calling itself live`() {
        val early = notificationAfter(20)!!
        assertTrue(early.text(Notification.EXTRA_TITLE), early.text(Notification.EXTRA_TITLE).startsWith("Tra 3 min"))
        assertEquals("Linea 12 · Live GPS", early.text(Notification.EXTRA_SUB_TEXT))

        // The rest of the feed goes on: it is this vehicle that is silent
        val updatedBus = otherBus.copy(timestampSeconds = start / 1_000L + 90L)
        val late = notificationAfter(100, updatedBus)!!
        assertTrue(late.text(Notification.EXTRA_TITLE), late.text(Notification.EXTRA_TITLE).startsWith("Tra 2 min"))
        assertEquals("Linea 12 · Stima, GPS assente", late.text(Notification.EXTRA_SUB_TEXT))
        assertEquals("the last real sighting is kept", track, prefs.getActiveLiveTrackState(rule.id))

        notificationAfter(111, updatedBus)
        assertNull("given up as before", prefs.getActiveLiveTrackState(rule.id))
    }

    /**
     * Seen on 25/12/2026 with line 33: network off, the notification vanished after 110 s instead of 200 s. The positions
     * MaTO sent before the cut are kept for two minutes and more, so the list of vehicles was old but never empty.
     */
    @Test
    fun `old positions left in memory do not hide that the phone is offline`() {
        // Read just before the cut, but after the last sighting of the followed vehicle
        val lastRead = otherBus.copy(timestampSeconds = start / 1_000L + 8L)
        notificationAfter(130, lastRead)
        assertEquals("still waiting for the network", track, prefs.getActiveLiveTrackState(rule.id))

        notificationAfter(201, lastRead)
        assertNull("not forever", prefs.getActiveLiveTrackState(rule.id))
    }

    /** The feed goes on sending the last position of a silent vehicle: near the stop that silence must end like any other. */
    @Test
    fun `a position repeated near the stop does not hold back the arriving notice`() {
        // A real stop of line 12 and a vehicle on its path 300 m before it, both from the timetable inside the app
        val path = runBlocking { GttRealtimeRepository.getInstance(app).fetchRoutePatterns("12") }.first { it.directionId == 0 }
        fun along(lat: Double, lon: Double) = GttFleetAnalyzer.projectAlongPolyline(lat, lon, path.points)!!.alongMeters
        val (stop, point) = path.stops.drop(path.stops.size / 2).firstNotNullOf { stop ->
            path.points.firstOrNull { along(stop.lat, stop.lon) - along(it.lat, it.lon) in 280.0..330.0 }?.let { stop to it }
        }
        val bus = otherBus.copy(
            vehicleId = "7", label = "7", rawRouteId = "12U", lineCode = "12", latitude = point.lat, longitude = point.lon,
        )
        val realRule = rule.copy(stopId = stop.stopId, stopCode = stop.stopCode, lat = stop.lat, lon = stop.lon)
        prefs.upsertStopArrivalAlertRule(realRule)
        val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(realRule, listOf(bus), listOf(path), "7", start)
        val approach = (match as LiveBusMatchResult.Approaching).approach
        assertTrue("${approach.remainingMeters} m", approach.remainingMeters in 200.0..380.0)
        val near = track.copy(lastRemainingMeters = approach.remainingMeters, lastEtaSeconds = 90L)
        prefs.upsertActiveLiveTrackState(near)

        notificationAfter(30, bus)
        assertEquals("too early to say it is arriving", near, prefs.getActiveLiveTrackState(rule.id))

        notificationAfter(111, bus)
        assertNull("announced and closed", prefs.getActiveLiveTrackState(rule.id))
    }

    @Test
    fun `only the very same position counts as repeated`() {
        val ts = track.lastBusTimestampSeconds
        assertTrue(StopArrivalAlertEngine.isRepeatedPosition(track, ts, 1_060.0))
        assertFalse(StopArrivalAlertEngine.isRepeatedPosition(track, ts + 5, 1_060.0))
        assertFalse(StopArrivalAlertEngine.isRepeatedPosition(track, ts, 900.0))
        assertFalse(StopArrivalAlertEngine.isRepeatedPosition(track.copy(lastBusTimestampSeconds = 0L), 0L, 1_060.0))
    }

    @Test
    fun `the countdown never ends without a position`() {
        assertEquals(120L, StopArrivalAlertEngine.etaWhileSilent(track, start + 100_000L))
        assertEquals(25L, StopArrivalAlertEngine.etaWhileSilent(track, start + 400_000L))
        assertEquals(220L, StopArrivalAlertEngine.etaWhileSilent(track, start - 5_000L))
    }
}
