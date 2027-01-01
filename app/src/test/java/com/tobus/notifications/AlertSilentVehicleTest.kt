package com.tobus.notifications

import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.getActiveLiveTrackState
import com.tobus.data.preferences.removeActiveLiveTrackState
import com.tobus.data.preferences.upsertActiveLiveTrackState
import com.tobus.data.preferences.upsertStopArrivalAlertRule
import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import com.tobus.core.AppLocale
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.LiveBusMatchResult
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.routes.GttRouteGeometryService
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
        // The real route of line 12, put where the app keeps the routes already read. Without it these tests downloaded GTT's
        // timetable, and failed on 26/12/2026 when it did not answer. In memory and not on disk: the repository is one for all
        // the tests, and goes on using the folder of the first
        val today = GttRouteGeometryService.formatRomeYyyyMmDd(System.currentTimeMillis())
        val route = javaClass.getResource("/routes/line12_outbound_20261226.json")!!.readText()
        val memory = GttRouteGeometryService::class.java.getDeclaredField("routeMemoryCache").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (memory.get(GttRealtimeRepository.getInstance(app).routeGeometryService) as MutableMap<String, List<RoutePattern>>)["12_$today"] =
            GttRouteGeometryService.parseCachedPatterns(route)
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

    /** A real stop of line 12 and a vehicle on its path at [metersBefore] it, both from GTT's timetable of 26/12/2026. */
    private fun busOnLine12(metersBefore: ClosedRange<Double>): Triple<BusVehicle, StopArrivalAlertRule, RoutePattern> {
        val path = runBlocking { GttRealtimeRepository.getInstance(app).fetchRoutePatterns("12") }.first { it.directionId == 0 }
        fun along(lat: Double, lon: Double) = GttFleetAnalyzer.projectAlongPolyline(lat, lon, path.points)!!.alongMeters
        val (stop, point) = path.stops.drop(path.stops.size / 2).firstNotNullOf { stop ->
            path.points.firstOrNull { along(stop.lat, stop.lon) - along(it.lat, it.lon) in metersBefore }?.let { stop to it }
        }
        val bus = otherBus.copy(
            vehicleId = "7", label = "7", rawRouteId = "12U", lineCode = "12", latitude = point.lat, longitude = point.lon,
        )
        val realRule = rule.copy(stopId = stop.stopId, stopCode = stop.stopCode, lat = stop.lat, lon = stop.lon)
        prefs.upsertStopArrivalAlertRule(realRule)
        return Triple(bus, realRule, path)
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
        val (bus, realRule, path) = busOnLine12(280.0..330.0)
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

    /**
     * Seen on 25/12/2026 with line 33 and the network off: reading the same position again for two minutes made the bus look
     * stopped, and "Estimate, no GPS" turned back into "Traffic · Live GPS". A vehicle that really stands still renews the
     * time of its position every 28 s (GTT feed of that day, 15,340 readings: 99% within 50 s).
     */
    @Test
    fun `an old position read again is not a bus stopped in traffic`() {
        val (seen, realRule, path) = busOnLine12(1_000.0..1_200.0)
        val bus = seen.copy(stationarySinceMillis = start)
        val match = ArrivalScheduleCalculator.selectBestApproachingLiveBus(realRule, listOf(bus), listOf(path), "7", start + 125_000L)
        val approach = (match as LiveBusMatchResult.Approaching).approach
        assertTrue("it looks stopped", approach.isTrafficPaused)
        prefs.upsertActiveLiveTrackState(track.copy(lastRemainingMeters = approach.remainingMeters))

        val silent = notificationAfter(125, bus)!!
        assertEquals("Linea 12 · Stima, GPS assente", silent.text(Notification.EXTRA_SUB_TEXT))
        assertFalse(silent.text(Notification.EXTRA_TEXT), "Traffico" in silent.text(Notification.EXTRA_TEXT))

        val stopped = notificationAfter(135, bus.copy(timestampSeconds = start / 1_000L + 120L))!!
        assertEquals("Linea 12 · Live GPS", stopped.text(Notification.EXTRA_SUB_TEXT))
        assertTrue(stopped.text(Notification.EXTRA_TEXT), "Traffico" in stopped.text(Notification.EXTRA_TEXT))
    }

    /**
     * Seen on 25/12/2026 with line 9 and 15 minutes of notice: network lost with tram 1359 at 2.5 km and back a few minutes
     * later. A quick alert refuses vehicles closer than half its notice, so it let the tram it was following go by without a
     * word and took the next one.
     */
    @Test
    fun `a quick alert takes back the vehicle it was following, however close`() {
        val (bus, stopRule, path) = busOnLine12(1_000.0..1_200.0)
        val quick = stopRule.copy(
            leadMinutes = 15, isOneShot = true, oneShotStartEpochMillis = start - 60_000L, oneShotEndEpochMillis = start + 1_800_000L,
        )
        prefs.upsertStopArrivalAlertRule(quick)
        fun search(seconds: Long) = runBlocking {
            StopArrivalAlertEngine.tryAcquireNewAlertTrack(
                appContext = app, repo = GttRealtimeRepository.getInstance(app), prefs = prefs, rule = quick,
                liveVehicles = listOf(bus.copy(timestampSeconds = start / 1_000L + seconds)), routePatterns = listOf(path),
                completedKeys = emptySet(), stopShort = "Politecnico", triggerTag = "TEST", allowArrivalBoardHttp = false,
                nowMillis = start + seconds * 1_000L,
            )
            prefs.getActiveLiveTrackState(rule.id)?.lockedVehicleId
        }

        prefs.removeActiveLiveTrackState(rule.id)
        assertNull("a vehicle never followed is too close to leave in time", search(10))

        prefs.upsertActiveLiveTrackState(track)
        notificationAfter(201)
        assertNull("lost", prefs.getActiveLiveTrackState(rule.id))
        assertEquals("7", search(210))

        // Lost again and back long after it was due: it is on another run, or it is the next day of a repeated alert
        prefs.upsertActiveLiveTrackState(track)
        notificationAfter(201)
        assertNull("no longer the vehicle being waited for", search(1_100))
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
