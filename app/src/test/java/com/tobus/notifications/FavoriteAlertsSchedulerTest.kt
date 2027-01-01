package com.tobus.notifications

import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.updateSettings
import android.app.AlarmManager
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import com.tobus.data.preferences.ToBusPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FavoriteAlertsSchedulerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        FavoriteAlertsScheduler.syncSchedule(context, enabled = false, hasFavoriteLines = false)
    }

    @Test
    fun syncSchedule_armsBothAlarmManagerAndJobSchedulerAndCancelsBothWhenDisabled() {
        FavoriteAlertsScheduler.syncSchedule(context, enabled = true, hasFavoriteLines = true)

        assertTrue("Expected AlarmManager PendingIntent to be armed", FavoriteAlertsScheduler.isAlarmScheduled(context))
        assertTrue("Expected JobScheduler periodic job to be armed", FavoriteAlertsScheduler.isJobScheduled(context))

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarm = Shadows.shadowOf(alarmManager)
        val nextAlarm = shadowAlarm.nextScheduledAlarm
        assertNotNull("Expected scheduled alarm in AlarmManager", nextAlarm)
        assertTrue(
            "Alarm should use ELAPSED_REALTIME_WAKEUP for Doze/screen-off notifications",
            nextAlarm?.type == AlarmManager.ELAPSED_REALTIME_WAKEUP,
        )

        FavoriteAlertsScheduler.syncSchedule(context, enabled = false, hasFavoriteLines = true)
        assertFalse("Alarm should be cancelled when disabled", FavoriteAlertsScheduler.isAlarmScheduled(context))
        assertFalse("Periodic job should be cancelled when disabled", FavoriteAlertsScheduler.isJobScheduled(context))
    }

    @Test
    fun receiver_restoresDualEngineScheduleOnBootAndPackageReplace() {
        val prefs = ToBusPreferences.getInstance(context)
        prefs.updateSettings { it.copy(notifyFavoriteLineAlerts = true) }
        if ("4" !in prefs.currentFavoriteLines()) {
            prefs.toggleFavoriteLine("4")
        }

        // Simulate OS clearing schedules after APK update
        FavoriteAlertsScheduler.syncSchedule(context, enabled = false, hasFavoriteLines = false)
        assertFalse(FavoriteAlertsScheduler.isAlarmScheduled(context))
        assertFalse(FavoriteAlertsScheduler.isJobScheduled(context))

        val receiver = FavoriteAlertsReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        assertTrue("MY_PACKAGE_REPLACED must restore AlarmManager chain", FavoriteAlertsScheduler.isAlarmScheduled(context))
        assertTrue("MY_PACKAGE_REPLACED must restore JobScheduler backup", FavoriteAlertsScheduler.isJobScheduled(context))

        FavoriteAlertsScheduler.syncSchedule(context, enabled = false, hasFavoriteLines = false)
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertTrue("BOOT_COMPLETED must restore AlarmManager chain", FavoriteAlertsScheduler.isAlarmScheduled(context))
        assertTrue("BOOT_COMPLETED must restore JobScheduler backup", FavoriteAlertsScheduler.isJobScheduled(context))
    }

    @Test
    fun scheduleNetworkRetry_schedulesAndCancelsOneShotRetryJob() {
        val prefs = ToBusPreferences.getInstance(context)
        prefs.updateSettings { it.copy(notifyFavoriteLineAlerts = true) }
        if ("4" !in prefs.currentFavoriteLines()) {
            prefs.toggleFavoriteLine("4")
        }

        FavoriteAlertsScheduler.scheduleNetworkRetry(context)
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        assertNotNull(scheduler.getPendingJob(FavoriteAlertsScheduler.RETRY_JOB_ID))

        FavoriteAlertsScheduler.cancelNetworkRetry(context)
        assertTrue(scheduler.getPendingJob(FavoriteAlertsScheduler.RETRY_JOB_ID) == null)
    }

    @Test
    fun shouldSkipAsRecentlyChecked_deduplicatesWithinWindowOnly() {
        val now = 1_750_000_000_000L
        assertFalse(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(0L, now))
        assertTrue(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(now - 5L * 60_000L, now))
        assertTrue(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(now - 17L * 60_000L, now))
        assertFalse(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(now - 18L * 60_000L, now))
        assertFalse(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(now - 30L * 60_000L, now))
        // Clock jumped backwards -> do not starve checks
        assertFalse(FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(now + 60_000L, now))
    }
}
