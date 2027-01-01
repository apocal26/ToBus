package com.tobus

import com.tobus.data.preferences.clearNextWidgetPeriodicAlarmAtMillis
import com.tobus.data.preferences.getNextWidgetPeriodicAlarmAtMillis
import com.tobus.data.preferences.setNextWidgetPeriodicAlarmAtMillis
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.ui.state.ToBusViewModel
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import com.tobus.widget.WidgetInternalActionReceiver
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Regression tests for proven technical leaks found in the Phase 2C battery/background audit
 * (strictly verifying lifecycle/socket/alarm cleanup without changing any polling interval policies).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackgroundLifecycleLeakRegressionTest {

    @Test
    fun `viewModel blocks mato stream restart after lifecycle stop`() {
        val app = RuntimeEnvironment.getApplication()
        val vm = ToBusViewModel(app)
        assertTrue("Before any lifecycle stop, stream guard stays open for direct unit callers", vm.canRunMatoLiveStream)

        vm.setForegroundActive(true)
        assertTrue(vm.isForegroundActive)
        assertTrue(vm.shouldStartMatoLiveStream(DataSourceMode.AUTO))

        vm.refreshLiveJob?.cancel()
        vm.terminusDepartureJob?.cancel()
        val liveJob = Job()
        val terminusJob = Job()
        vm.refreshLiveJob = liveJob
        vm.terminusDepartureJob = terminusJob
        assertTrue(liveJob.isActive)
        assertTrue(terminusJob.isActive)

        vm.setForegroundActive(false)
        assertFalse(vm.isForegroundActive)
        assertTrue(vm.hasObservedLifecycleStop)
        assertFalse("Stopped ViewModel must not restart MQTT stream", vm.shouldStartMatoLiveStream(DataSourceMode.AUTO))
        assertTrue("In-flight refreshLiveJob must be cancelled on background", liveJob.isCancelled)
        assertTrue("In-flight terminusDepartureJob must be cancelled on background", terminusJob.isCancelled)
        assertNull("In-flight refreshLiveJob must be cleared on background", vm.refreshLiveJob)
        assertNull("In-flight terminusDepartureJob must be cleared on background", vm.terminusDepartureJob)
    }

    @Test
    fun `mqtt destroy immediately cancels active socket and stop cancels after brief grace`() = runBlocking {
        val cancelled = AtomicInteger(0)
        val closed = AtomicInteger(0)
        val fakeWs = object : WebSocket {
            override fun request(): Request = Request.Builder().url("https://mapi.5t.torino.it/scre").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean = true
            override fun send(bytes: ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean {
                closed.incrementAndGet()
                return true
            }
            override fun cancel() {
                cancelled.incrementAndGet()
            }
        }

        // Verify destroy() cancels synchronously after close()
        val destroyClient = MatoMqttLiveClient { OkHttpClient() }
        destroyClient.activeWebSocket = fakeWs
        destroyClient.destroy()
        assertEquals(1, closed.get())
        assertEquals(1, cancelled.get())

        // Verify stop() cancels even if peer never completes close handshake
        val stopCancelled = AtomicInteger(0)
        val stopClosed = AtomicInteger(0)
        val stallingWs = object : WebSocket {
            override fun request(): Request = Request.Builder().url("https://mapi.5t.torino.it/scre").build()
            override fun queueSize(): Long = 0L
            override fun send(text: String): Boolean = true
            override fun send(bytes: ByteString): Boolean = true
            override fun close(code: Int, reason: String?): Boolean {
                stopClosed.incrementAndGet()
                return true
            }
            override fun cancel() {
                stopCancelled.incrementAndGet()
            }
        }
        val stopClient = MatoMqttLiveClient { OkHttpClient() }
        try {
            stopClient.activeWebSocket = stallingWs
            stopClient.stop()
            delay(450L)
            assertEquals(1, stopClosed.get())
            assertEquals("Stalled socket must be cancelled after close grace", 1, stopCancelled.get())
        } finally {
            stopClient.destroy()
        }
    }

    @Test
    fun `stop widget onDisabled cancels orphan redraw alarm`() {
        val context = RuntimeEnvironment.getApplication()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
            action = StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_REDRAW
        }
        val pi = PendingIntent.getBroadcast(
            context,
            8399,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.set(AlarmManager.ELAPSED_REALTIME, 120_000L, pi)
        val shadowAlarm = shadowOf(alarmManager)
        assertTrue(shadowAlarm.scheduledAlarms.isNotEmpty())

        StopArrivalsWidgetProvider().onDisabled(context)
        val after = PendingIntent.getBroadcast(
            context,
            8399,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        assertNull("Orphan ACTION_STOP_WIDGET_REDRAW PendingIntent must be cancelled when disabled", after)
    }

    @Test
    fun `ensurePeriodicAlarmScheduled cancels when no widgets and keeps healthy alarm untouched`() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ToBusPreferences.getInstance(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val periodicIntent = Intent(context, WidgetInternalActionReceiver::class.java).apply {
            action = BusMapWidgetProvider.ACTION_WIDGET_REFRESH
            putExtra(BusMapWidgetProvider.EXTRA_MANUAL_TAP, false)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            4041,
            periodicIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.set(AlarmManager.ELAPSED_REALTIME, 300_000L, pi)
        prefs.setNextWidgetPeriodicAlarmAtMillis(System.currentTimeMillis() + 300_000L)

        // With no widgets installed, ensurePeriodicAlarmScheduled cancels the periodic alarm and clears prefs
        BusMapWidgetProvider.ensurePeriodicAlarmScheduled(context, RefreshInterval.MIN_5)
        val afterNoWidgets = PendingIntent.getBroadcast(
            context,
            4041,
            periodicIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        assertNull("Periodic PendingIntent must be cancelled when no widgets are installed", afterNoWidgets)
        assertEquals(0L, prefs.getNextWidgetPeriodicAlarmAtMillis())

        // With a widget installed and an already-healthy alarm, ensurePeriodicAlarmScheduled must NOT overwrite it
        val manager = AppWidgetManager.getInstance(context)
        shadowOf(manager).createWidget(BusMapWidgetProvider::class.java, R.layout.widget_bus_map)
        BusMapWidgetProvider.schedulePeriodicUpdates(context, RefreshInterval.MIN_5)
        val healthyAlarmAt = System.currentTimeMillis() + 180_000L
        prefs.setNextWidgetPeriodicAlarmAtMillis(healthyAlarmAt)

        BusMapWidgetProvider.ensurePeriodicAlarmScheduled(context, RefreshInterval.MIN_5)
        assertEquals(
            "Healthy periodic alarm timestamp must not be overwritten unnecessarily",
            healthyAlarmAt,
            prefs.getNextWidgetPeriodicAlarmAtMillis(),
        )
        val healthyPi = PendingIntent.getBroadcast(
            context,
            4041,
            periodicIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        assertNotNull("Healthy periodic PendingIntent must stay scheduled", healthyPi)

        // When the stored timestamp is cleared/stale, ensurePeriodicAlarmScheduled re-arms the alarm
        prefs.clearNextWidgetPeriodicAlarmAtMillis()
        BusMapWidgetProvider.ensurePeriodicAlarmScheduled(context, RefreshInterval.MIN_5)
        assertTrue("Stale periodic alarm must be rescheduled", prefs.getNextWidgetPeriodicAlarmAtMillis() > 0L)
        assertNotNull(
            PendingIntent.getBroadcast(
                context,
                4041,
                periodicIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }
}
