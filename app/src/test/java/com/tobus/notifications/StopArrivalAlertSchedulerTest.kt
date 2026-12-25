package com.tobus.notifications

import android.app.AlarmManager
import android.content.Context
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.preferences.ToBusPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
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
        ToBusPreferences.getInstance(context).deleteStopArrivalAlertRule(rule.id)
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
}
