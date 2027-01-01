package com.tobus.notifications

import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.getActiveLiveTrackStates
import com.tobus.data.preferences.removeActiveLiveTrackState
import com.tobus.data.preferences.upsertActiveLiveTrackState
import com.tobus.data.preferences.upsertStopArrivalAlertRule
import com.tobus.core.hasNotificationPermission

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.content.pm.ServiceInfo
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * When the arrival alert wakes up. Android 14+ denies exact alarms to new installs; the 12:45 alarm of a 12:45-13:05
 * alert was then given a one hour window (dumpsys on Android 16, 25/12) and could ring when the bus was long gone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopArrivalAlertSchedulerTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
    private val rule = StopArrivalAlertRule(
        id = "r1", lineCode = "9", stopId = "1949", stopCode = "1949", stopName = "D'Azeglio",
        directionId = 1, lat = 45.05, lon = 7.68,
    )

    private val night = 1_798_161_600_000L // Fri 25/12/2026 02:20 in Turin
    private val windowStart = 1_798_199_100_000L // 12:45

    @Before
    fun setUp() = ToBusPreferences.getInstance(context).run { upsertStopArrivalAlertRule(rule); Unit }

    @After
    fun tearDown() {
        val prefs = ToBusPreferences.getInstance(context)
        prefs.removeActiveLiveTrackState(rule.id)
        prefs.deleteStopArrivalAlertRule(rule.id)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun wakeUpSetAt(now: Long): Long {
        StopArrivalAlertScheduler.syncSchedule(context, now)
        return alarms.scheduledAlarms.single().triggerAtTime
    }

    @Test
    fun `with exact alarms the app sleeps until the window opens`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertEquals(windowStart, wakeUpSetAt(night))
    }

    @Test
    fun `without exact alarms the latest delivery is still in time`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        // Android delivers up to 75% of the wait later, one hour at most. Best case: every alarm rings at once.
        var now = night
        var wakeUps = 0
        while (now < windowStart) {
            val trigger = wakeUpSetAt(now)
            assertTrue("moves forward", trigger > now)
            val latest = trigger + minOf((trigger - now) * 3 / 4, 3_600_000L)
            assertTrue("late by ${(latest - windowStart) / 1000} s", latest <= windowStart + 4 * 60_000L)
            now = trigger
            wakeUps++
        }
        assertTrue("only a few extra wake-ups: $wakeUps", wakeUps <= 5)
    }

    @Test
    fun `revoking notification permission clears active tracks instead of looping 18s wakeups forever`() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertFalse("Robolectric SDK 34 starts without POST_NOTIFICATIONS", hasNotificationPermission(context))
        val prefs = ToBusPreferences.getInstance(context)
        val now = System.currentTimeMillis()
        // Move rule to a window outside now so no window is open
        val tomorrowIsoDay = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Rome")).plusDays(1).dayOfWeek.value
        val dormantRule = rule.copy(daysOfWeek = setOf(tomorrowIsoDay))
        prefs.upsertStopArrivalAlertRule(dormantRule)
        prefs.upsertActiveLiveTrackState(
            ActiveLiveTrackState(
                ruleId = dormantRule.id,
                windowInstanceKey = "r1|past|0765",
                lockedVehicleId = "9001",
                vehicleLabel = "9001",
                initialRemainingMeters = 1000.0,
                maxProgressPermille = 200,
                hasAlertedOnce = true,
                lastSeenAtMillis = now - 3_600_000L,
                lastRemainingMeters = 800.0,
                lastEtaSeconds = 180L,
                lastIntermediateStops = 2,
                isManualTest = false,
                windowEndEpochMillis = now - 3_000_000L,
            ),
        )

        StopArrivalAlertEngine.evaluateTick(context, triggerTag = "ALARM")

        assertTrue("Active tracks must be cleared when notification permission is revoked", prefs.getActiveLiveTrackStates().isEmpty())
        val nextAlarm = alarms.scheduledAlarms.single().triggerAtTime
        assertTrue(
            "Scheduler must sleep until next window instead of rescheduling an 18s wakeup loop (got +${(nextAlarm - now) / 1000}s)",
            nextAlarm > now + 60_000L,
        )
    }

    @Test
    fun `alarm forceRetry does not override dataSync FGS timeout backoff`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val prefs = ToBusPreferences.getInstance(context)
        val now = System.currentTimeMillis()
        prefs.upsertActiveLiveTrackState(
            ActiveLiveTrackState(
                ruleId = rule.id,
                windowInstanceKey = "r1|today|0765",
                lockedVehicleId = "9001",
                vehicleLabel = "9001",
                initialRemainingMeters = 1000.0,
                maxProgressPermille = 200,
                hasAlertedOnce = true,
                lastSeenAtMillis = now,
                lastRemainingMeters = 800.0,
                lastEtaSeconds = 180L,
                lastIntermediateStops = 2,
                isManualTest = false,
                windowEndEpochMillis = now + 1_200_000L,
            ),
        )
        try {
            val service = Robolectric.buildService(StopArrivalLiveTrackingService::class.java).create().get()
            service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

            val restarted = StopArrivalLiveTrackingService.ensureRunning(context, forceRetry = true)
            assertFalse("FGS dataSync timeout backoff must stay active across ALARM forceRetry ticks", restarted)
        } finally {
            prefs.removeActiveLiveTrackState(rule.id)
            StopArrivalLiveTrackingService.ensureRunning(context, forceRetry = false)
            shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
