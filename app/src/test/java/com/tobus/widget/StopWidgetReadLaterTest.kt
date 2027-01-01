package com.tobus.widget

import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.toggleFavoriteStop
import android.app.AlarmManager
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.os.SystemClock
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import com.tobus.core.AppLocale
import com.tobus.core.turinClockFormat
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.preferences.ToBusPreferences
import java.util.Date
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The launcher can read the list again long after the widget was drawn (it restarts, the page is rebuilt) without
 * the app drawing anything: passed departures go, and the text left behind is the one chosen while there were rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopWidgetReadLaterTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(app)
    private val prefs = ToBusPreferences.getInstance(app)
    private val widgetId = 72

    @Before
    fun setUp() {
        AppLocale.setTestLocaleOverride(true)
        prefs.toggleFavoriteStop(FavoriteStop("1949", "1949", "D'Azeglio", 45.04, 7.68, "9", 0))
        // Bound without running the provider, which would redraw in the background over this test
        shadowOf(manager).addBoundWidget(
            widgetId,
            AppWidgetProviderInfo().apply { provider = ComponentName(app, StopArrivalsWidgetProvider::class.java) },
        )
    }

    @After
    fun tearDown() {
        prefs.removeFavoriteStop("1949")
        AppLocale.setTestLocaleOverride(null)
    }

    private fun textBehindTheList(rows: List<WidgetStopLineRow>, readAt: Long): String {
        StopWidgetRowCache.saveRows(app, widgetId, "1949", rows, emptySet(), updatedAtMillis = readAt)
        runBlocking { StopArrivalsWidgetProvider.redrawSavedBoards(app, widgetId) }
        return shadowOf(manager).getViewFor(widgetId)
            .findViewById<TextView>(R.id.stop_widget_empty_text).text.toString()
    }

    @Test
    fun departuresThatPassLaterAreNotNoDepartures() {
        val now = System.currentTimeMillis()
        val row = WidgetStopLineRow("1949", "9", "Stampalia", true, false, listOf(WidgetEtaChip(now / 1000L + 300L, true)))
        assertEquals(
            "I passaggi delle ${turinClockFormat().format(Date(now))} sono superati. Tocca ⟳ quando torna la rete.",
            textBehindTheList(listOf(row), now),
        )
    }

    /** Seconds from now to the next redraw armed for the stop widget, null when there is none. */
    private fun redrawInSeconds(vararg departuresInSeconds: Long): Long? {
        val now = System.currentTimeMillis()
        val rows = departuresInSeconds.map {
            WidgetStopLineRow("1949", "9", "Stampalia", true, false, listOf(WidgetEtaChip(now / 1000L + it, true)))
        }
        textBehindTheList(rows, now)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .filter { shadowOf(it.operation).savedIntent.action == StopArrivalsWidgetProvider.ACTION_STOP_WIDGET_REDRAW }
        assertTrue("One alarm at most, never waking the phone", alarms.size <= 1)
        return alarms.singleOrNull()?.let {
            assertEquals(AlarmManager.ELAPSED_REALTIME, it.type)
            (it.triggerAtMs - SystemClock.elapsedRealtime()) / 1000L
        }
    }

    @Test
    fun theBoardIsDrawnAgainWhenTheFirstBusHasGone() {
        assertEquals(91.0, redrawInSeconds(900L, 30L)!!.toDouble(), 3.0)
        assertEquals("Late alarms: small steps", 120.0, redrawInSeconds(900L, 300L)!!.toDouble(), 3.0)
        assertEquals("Not more than once a minute", 60.0, redrawInSeconds(-30L, 300L)!!.toDouble(), 3.0)
        assertNull("Nothing left to remove", redrawInSeconds())
    }

    @Test
    fun aBoardReadEmptyStillSaysNoDepartures() {
        assertEquals(
            "Nessun passaggio imminente rilevato per D'Azeglio.",
            textBehindTheList(emptyList(), System.currentTimeMillis()),
        )
    }
}
