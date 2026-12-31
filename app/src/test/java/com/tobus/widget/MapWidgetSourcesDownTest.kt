package com.tobus.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.tobus.R
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.DataSourceStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** GTT and BusOne down, MaTO connected but silent: nobody said there are no trams, so the widget must not either. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapWidgetSourcesDownTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = AppWidgetManager.getInstance(app)

    @Before
    fun setUp() = AppLocale.setTestLocaleOverride(true)

    @After
    fun tearDown() = AppLocale.setTestLocaleOverride(null)

    /** The real provider would redraw the new widget in the background, over the one under test. */
    class PlainProvider : AppWidgetProvider()

    private fun status(id: String, online: Boolean) =
        DataSourceStatus(id = id, name = id, isOnline = online, latencyMs = 0L, itemCount = 0, detail = "")

    /** Status text, green dot, clock after a tap on refresh that finds no vehicles. */
    private fun widgetWithoutVehicles(gttOnline: Boolean, busOneOnline: Boolean): Triple<String, Boolean, Boolean> {
        val id = shadowOf(manager).createWidget(PlainProvider::class.java, R.layout.widget_bus_map)
        val now = System.currentTimeMillis()
        val snapshot = LiveFeedSnapshot(
            feedTimestampSeconds = now / 1_000L,
            fetchedAtMillis = now,
            allVehicles = emptyList(),
            availableLines = emptyList(),
            sourceStatuses = listOf(
                status("mato_live", true),
                status("gtt_official", gttOnline),
                status("busone_proxy", busOneOnline),
            ),
        )
        runBlocking {
            BusMapWidgetUpdater.updateSingleWidget(
                context = app, appWidgetManager = manager, appWidgetId = id, configuredLine = "4",
                preloadedSnapshot = snapshot, preloadedPatterns = emptyList(), isManualOrInitial = true,
            )
        }
        val view = shadowOf(manager).getViewFor(id)
        return Triple(
            view.findViewById<TextView>(R.id.widget_status_text).text.toString(),
            view.findViewById<View>(R.id.widget_live_dot).visibility == View.VISIBLE,
            view.findViewById<TextView>(R.id.widget_time_pill).text.toString() != "--:--",
        )
    }

    @Test
    fun `silence of the sources is not an empty line`() {
        assertEquals(Triple("Dati assenti", false, false), widgetWithoutVehicles(gttOnline = false, busOneOnline = false))
    }

    @Test
    fun `one official feed that answers is enough to say there are none`() {
        assertEquals(Triple("Nessun tram", false, true), widgetWithoutVehicles(gttOnline = true, busOneOnline = false))
        assertEquals(Triple("Nessun tram", false, true), widgetWithoutVehicles(gttOnline = false, busOneOnline = true))
    }
}
