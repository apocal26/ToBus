package com.tobus.notifications

import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.data.preferences.getCompletedArrivalWindowKeys
import com.tobus.data.preferences.upsertActiveLiveTrackState
import com.tobus.data.preferences.upsertStopArrivalAlertRule
import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.testing.FakeCity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/** How an alert that is following a vehicle ends, or passes to the foreground service and back: who keeps the notification, who cancels it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.tobus"])
class ArrivalAlertStopAndServiceTest {
    @get:Rule
    val city = FakeCity()

    private val app get() = city.context as Application
    private val shade get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private var service: ServiceController<StopArrivalLiveTrackingService>? = null

    @Before
    fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
    }

    @After
    fun tearDown() {
        city.preferences.getActiveLiveTrackStates().keys.forEach { StopArrivalAlertEngine.stopRuleTracking(app, it, markWindowCompleted = false) }
        service?.destroy()
        StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
    }

    private fun follow(id: String, allBuses: Boolean = false, oneShot: Boolean = false, manual: Boolean = false): Int {
        city.preferences.upsertStopArrivalAlertRule(
            StopArrivalAlertRule(
                id = id, lineCode = "4", stopId = "1142", stopCode = "1142", stopName = "Morandi", directionId = 0, lat = 45.02, lon = 7.63,
                daysOfWeek = (1..7).toSet(), notifyAllBusesInWindow = allBuses, isOneShot = oneShot,
                oneShotStartEpochMillis = if (oneShot) city.now() - 60_000 else 0, oneShotEndEpochMillis = if (oneShot) city.now() + 2_700_000 else 0,
            ),
        )
        city.preferences.upsertActiveLiveTrackState(
            ActiveLiveTrackState(
                ruleId = id, windowInstanceKey = "$id|2026-12-31|0585", lockedVehicleId = "8010", vehicleLabel = "8010", initialRemainingMeters = 1000.0,
                maxProgressPermille = 200, hasAlertedOnce = true, lastSeenAtMillis = city.now(), lastRemainingMeters = 800.0, lastEtaSeconds = 180L,
                lastIntermediateStops = 2, isManualTest = manual, windowEndEpochMillis = city.now() + 900_000,
            ),
        )
        return StopArrivalLiveNotifier.notificationIdForRule(id)
    }

    private fun startService() = Robolectric.buildService(StopArrivalLiveTrackingService::class.java).create().startCommand(0, 1).also { service = it }
    private fun ids() = shade.activeNotifications.map { it.id }.toSet()
    private fun nextServiceAction(): String? {
        var last: Intent? = null
        while (true) last = shadowOf(app).nextStartedService ?: return last?.action
    }

    @Test
    fun `stopping forgets the vehicle, takes the notification away and remembers what was already told`() {
        val id = follow("r1")
        app.getSystemService(NotificationManager::class.java).notify(id, Notification())
        val generation = StopArrivalAlertEngine.currentRuleRevocationGen("r1")

        StopArrivalAlertEngine.stopRuleTracking(app, "r1", markWindowCompleted = true)

        assertTrue(city.preferences.getActiveLiveTrackStates().isEmpty())
        assertFalse(id in ids())
        assertTrue("a tick already running must not start it again", StopArrivalAlertEngine.isRuleRevokedSince("r1", generation))
        assertTrue(("r1|2026-12-31|0585" in city.preferences.getCompletedArrivalWindowKeys()))
        assertNotNull("the rule stays", city.preferences.currentStopArrivalAlertRules().firstOrNull { it.id == "r1" })
        assertEquals("the next window is armed", 1, shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size)
    }

    @Test
    fun `an alert for every bus goes on to the next one, a single one is deleted, a trial leaves no trace`() {
        follow("all", allBuses = true)
        StopArrivalAlertEngine.stopRuleTracking(app, "all", markWindowCompleted = true)
        assertFalse(("all|2026-12-31|0585" in city.preferences.getCompletedArrivalWindowKeys()))

        follow("once", oneShot = true)
        StopArrivalAlertEngine.stopRuleTracking(app, "once", markWindowCompleted = true)
        assertNull(city.preferences.currentStopArrivalAlertRules().firstOrNull { it.id == "once" })

        follow("trial", manual = true)
        StopArrivalAlertEngine.stopRuleTracking(app, "trial", markWindowCompleted = true)
        assertFalse(("trial|2026-12-31|0585" in city.preferences.getCompletedArrivalWindowKeys()))
    }

    @Test
    fun `Ferma and the swipe do the same`() {
        for (action in listOf("com.tobus.ACTION_STOP_LIVE_ALERT", "com.tobus.ACTION_DISMISS_LIVE_ALERT")) {
            follow("r1")
            StopArrivalAlertReceiver().onReceive(app, Intent(action).putExtra("extra_arrival_alert_rule_id", " r1 "))
            assertTrue(action, city.preferences.getActiveLiveTrackStates().isEmpty())
            assertTrue(action, ("r1|2026-12-31|0585" in city.preferences.getCompletedArrivalWindowKeys()))
        }
        follow("r2")
        StopArrivalAlertReceiver().onReceive(app, Intent("com.tobus.ACTION_STOP_LIVE_ALERT"))
        assertEquals("without a rule nothing is stopped", setOf("r2"), city.preferences.getActiveLiveTrackStates().keys)
    }

    @Test
    fun `the service shows the notification of the alert itself`() {
        val id = follow("r1")
        val running = startService()
        assertTrue(StopArrivalLiveTrackingService.isServiceRunning)
        assertTrue(StopArrivalLiveTrackingService.isWakeLockHeld)
        assertEquals(id, shadowOf(running.get()).lastForegroundNotificationId)
        assertTrue("already running: not started twice", StopArrivalLiveTrackingService.ensureRunning(app))
        assertNull(nextServiceAction())
    }

    @Test
    fun `stopping the followed alert closes the service`() {
        follow("r1")
        val running = startService()
        StopArrivalAlertEngine.stopRuleTracking(app, "r1", markWindowCompleted = true)
        // The service looks for followed alerts from its own thread too: having found none it has already closed, and then
        // nobody asks it to. Either way it must end up closed.
        val asked = nextServiceAction()
        if (asked != null) {
            assertEquals("com.tobus.ACTION_STOP_LIVE_TRACKING_SERVICE", asked)
            running.withIntent(Intent("com.tobus.ACTION_STOP_LIVE_TRACKING_SERVICE")).startCommand(0, 2)
        }
        val deadline = System.currentTimeMillis() + 5_000L
        while (!shadowOf(running.get()).isStoppedBySelf && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertFalse(StopArrivalLiveTrackingService.isServiceRunning)
        assertFalse(StopArrivalLiveTrackingService.isWakeLockHeld)
        assertTrue(shadowOf(running.get()).isForegroundStopped)
        assertTrue(shadowOf(running.get()).isStoppedBySelf)
        assertTrue(ids().isEmpty())
    }

    @Test
    fun `with two alerts the service passes to the other one`() {
        follow("r1")
        val running = startService()
        val first = shadowOf(running.get()).lastForegroundNotificationId
        val other = follow("r2")
        val stopped = if (first == other) "r2" else "r1"
        val left = if (stopped == "r1") "r2" else "r1"
        StopArrivalAlertEngine.stopRuleTracking(app, stopped, markWindowCompleted = true)
        assertEquals("com.tobus.ACTION_SYNC_LIVE_TRACKING", nextServiceAction())
        running.startCommand(0, 2)
        assertTrue(StopArrivalLiveTrackingService.isServiceRunning)
        assertEquals(StopArrivalLiveNotifier.notificationIdForRule(left), shadowOf(running.get()).lastForegroundNotificationId)
        assertFalse(StopArrivalLiveNotifier.notificationIdForRule(stopped) in ids())
    }

    @Test
    fun `without permission or with nothing to follow the service closes at once`() {
        assertFalse(StopArrivalLiveTrackingService.ensureRunning(app))
        val idle = startService()
        assertFalse(StopArrivalLiveTrackingService.isServiceRunning)
        assertTrue(shadowOf(idle.get()).isStoppedBySelf)
        assertEquals("a service started in the foreground must show something, even for an instant", 54_998, shadowOf(idle.get()).lastForegroundNotificationId)

        follow("r1")
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(StopArrivalLiveTrackingService.ensureRunning(app))
        assertFalse(startService().let { StopArrivalLiveTrackingService.isServiceRunning })
    }

    @Test
    fun `when Android's time for the service is over the alert stays and the alarm takes its place`() {
        val id = follow("r1")
        val running = startService()
        running.get().onTimeout(1, 1)
        assertFalse(StopArrivalLiveTrackingService.isServiceRunning)
        assertEquals(setOf("r1"), city.preferences.getActiveLiveTrackStates().keys)
        assertTrue("the notification stays", id in ids())
        assertFalse("not started again until the alerts change", StopArrivalLiveTrackingService.ensureRunning(app, forceRetry = true))
        assertTrue(shadowOf(app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms.isNotEmpty())
    }
}
