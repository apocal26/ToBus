package com.tobus.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.preferences.setMapWidgetLine
import com.tobus.data.preferences.setMapWidgetRenderedLine
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * goAsync() returns null when the widget is updated outside a broadcast. The map widget finished it anyway: the exception, thrown in the
 * background, landed on whichever test was running at that moment (30/12/2026: two full runs, two different tests failed).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapWidgetWithoutPendingResultTest {
    private val context = RuntimeEnvironment.getApplication()
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private val handlerBefore = Thread.getDefaultUncaughtExceptionHandler()

    @Before
    fun offlineWithWidgetAlreadyDrawn() {
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        // Offline and already drawn: the update ends at once and asks nothing of the network
        shadowOf(context.getSystemService(android.net.ConnectivityManager::class.java)).setDefaultNetworkActive(false)
        shadowOf(context.getSystemService(android.net.ConnectivityManager::class.java)).setActiveNetworkInfo(null)
        ToBusPreferences.getInstance(context).run {
            setMapWidgetLine(WIDGET, "4")
            setMapWidgetRenderedLine(WIDGET, "4")
        }
    }

    @After
    fun restoreHandler() = Thread.setDefaultUncaughtExceptionHandler(handlerBefore)

    @Test
    fun `an update outside a broadcast ends without an exception`() {
        BusMapWidgetProvider().onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(WIDGET))
        waitForWidgetWork()
        assertEquals(emptyList<Throwable>(), uncaught.toList())
    }

    @Test
    fun `a resize outside a broadcast ends without an exception`() {
        BusMapWidgetProvider().onAppWidgetOptionsChanged(context, AppWidgetManager.getInstance(context), WIDGET, Bundle())
        waitForWidgetWork()
        assertEquals(emptyList<Throwable>(), uncaught.toList())
    }

    private fun waitForWidgetWork() = runBlocking {
        withTimeout(20_000) { BusMapWidgetProvider.widgetScope.coroutineContext.job.children.forEach { it.join() } }
    }

    private companion object {
        const val WIDGET = 41
    }
}
