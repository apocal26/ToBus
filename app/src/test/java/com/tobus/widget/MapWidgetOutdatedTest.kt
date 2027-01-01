package com.tobus.widget

import com.tobus.data.preferences.setMapWidgetRenderedLine
import com.tobus.data.preferences.setMapWidgetShownDataMillis
import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import com.tobus.core.AppLocale
import com.tobus.data.preferences.ToBusPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Refreshes that get nothing keep the last map, which went on saying "● 6 tram" for hours (night, phone offline). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapWidgetOutdatedTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(app)
    private val prefs = ToBusPreferences.getInstance(app)
    private val now = 1_798_163_200_000L

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    /** The real provider would redraw the new widget in the background, over the one under test. */
    class PlainProvider : AppWidgetProvider()

    private fun widgetAfterEmptyRefresh(dataAgeMinutes: Long, line: String = "4", square: Boolean = false): Pair<String, Boolean> {
        val layout = if (square) R.layout.widget_bus_map_square else R.layout.widget_bus_map
        // On a slow machine the real provider had time to write "Scegli linea" over "6 tram" (red CI, 25/12)
        val id = shadowOf(manager).createWidget(PlainProvider::class.java, layout)
        val view = shadowOf(manager).getViewFor(id)
        view.findViewById<TextView>(R.id.widget_status_text).text = "6 tram"
        view.findViewById<View>(R.id.widget_live_dot).visibility = View.VISIBLE
        prefs.setMapWidgetRenderedLine(id, line)
        prefs.setMapWidgetShownDataMillis(id, now - dataAgeMinutes * 60_000L)

        // Applied by hand: Robolectric ignores partiallyUpdateAppWidget
        BusMapWidgetUpdater.outdatedViews(app, manager, id, square, now)?.reapply(app, view)
        return view.findViewById<TextView>(R.id.widget_status_text).text.toString() to
            (view.findViewById<View>(R.id.widget_live_dot).visibility == View.VISIBLE)
    }

    @Test
    fun `hours old positions no longer look live`() {
        assertEquals("Non aggiornato" to false, widgetAfterEmptyRefresh(dataAgeMinutes = 180))
        assertEquals("N/D" to false, widgetAfterEmptyRefresh(dataAgeMinutes = 180, square = true))
    }

    @Test
    fun `one missed refresh changes nothing`() {
        assertEquals("6 tram" to true, widgetAfterEmptyRefresh(dataAgeMinutes = 9))
    }

    @Test
    fun `the metro timetable does not get old`() {
        assertEquals("6 tram" to true, widgetAfterEmptyRefresh(dataAgeMinutes = 180, line = "METRO"))
    }

    @Test
    fun `the green dot is only for live data`() {
        assertEquals(View.VISIBLE, BusMapWidgetUpdater.liveDotVisibility(isOffline = false, isOutdated = false, activeCount = 6))
        assertEquals("None in service", View.GONE, BusMapWidgetUpdater.liveDotVisibility(isOffline = false, isOutdated = false, activeCount = 0))
        assertEquals(View.GONE, BusMapWidgetUpdater.liveDotVisibility(isOffline = true, isOutdated = false, activeCount = 6))
        assertEquals(View.GONE, BusMapWidgetUpdater.liveDotVisibility(isOffline = false, isOutdated = true, activeCount = 6))
    }

    @Test
    fun `unknown or future data time is left alone`() {
        assertFalse(BusMapWidgetUpdater.isMapOutdated(0L, now))
        assertFalse(BusMapWidgetUpdater.isMapOutdated(now + 3_600_000L, now))
        assertTrue(BusMapWidgetUpdater.isMapOutdated(now - 601_000L, now))
    }
}
