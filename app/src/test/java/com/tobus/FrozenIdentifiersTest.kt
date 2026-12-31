package com.tobus

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.diagnostics.CrashKind
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.remote.RemoteSource
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.notifications.StopNoticeKind
import com.tobus.ui.glass.GlassQuality
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What must keep its name and its number when the code is moved: change one and, on a phone that updates, a widget disappears from the home,
 * an alert already set never fires, or the favourites are empty. No other test would notice, because in a test everything is always new.
 * A value here changes only together with the code that reads the old one.
 */
@RunWith(RobolectricTestRunner::class)
class FrozenIdentifiersTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `Android finds the same components under the same names`() {
        val all = PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES
        val info = app.packageManager.getPackageInfo(app.packageName, all)
        val found = (info.activities!!.map { it.name } + info.receivers!!.map { it.name } + info.services!!.map { it.name }).filter { it.startsWith("com.tobus.") }
        assertEquals(
            listOf(
                "com.tobus.MainActivity",
                "com.tobus.notifications.FavoriteAlertsJobService",
                "com.tobus.notifications.FavoriteAlertsReceiver",
                "com.tobus.notifications.StopArrivalAlertReceiver",
                "com.tobus.notifications.StopArrivalLiveTrackingService",
                "com.tobus.widget.BusMapWidgetConfigureActivity",
                "com.tobus.widget.BusMapWidgetProvider",
                "com.tobus.widget.BusMapWidgetSquareProvider",
                "com.tobus.widget.FavoriteAlertsWidgetProvider",
                "com.tobus.widget.FavoriteAlertsWidgetService",
                "com.tobus.widget.StopArrivalsWidgetConfigureActivity",
                "com.tobus.widget.StopArrivalsWidgetProvider",
                "com.tobus.widget.StopArrivalsWidgetService",
                "com.tobus.widget.WidgetInternalActionReceiver",
                "com.tobus.widget.WidgetRefreshJobService",
            ),
            found.sorted(),
        )
        assertEquals("com.tobus.ToBusApplication", info.applicationInfo!!.className)
        found.forEach { assertNotNull(it, Class.forName(it)) }
    }

    @Test
    fun `the widgets on the home keep the screen that sets them`() {
        fun xml(name: String) = File("src/main/res/xml/$name.xml").readText()
        val map = "android:configure=\"com.tobus.widget.BusMapWidgetConfigureActivity\""
        assertEquals(listOf(true, true), listOf("bus_map_widget_info", "bus_map_widget_square_info").map { map in xml(it) })
        assertEquals(true, "android:configure=\"com.tobus.widget.StopArrivalsWidgetConfigureActivity\"" in xml("stop_arrivals_widget_info"))
    }

    @Test
    fun `saved choices keep their value`() {
        assertEquals("LIQUID_GLASS=liquid_glass MATERIAL_EXPRESSIVE=material_expressive", AppVisualStyle.entries.saved { it.id })
        assertEquals("AUTO=auto MATO_LIVE=mato_live GTT_OFFICIAL=gtt_official BUSONE_PROXY=busone_proxy", DataSourceMode.entries.saved { it.id })
        assertEquals("SEC_15=15 SEC_25=25 SEC_45=45", LivePollInterval.entries.saved { it.seconds })
        assertEquals("DARK=dark POSITRON=positron VOYAGER=voyager SATELLITE=satellite", MapStyle.entries.saved { it.id })
        assertEquals(mapOf("MANUAL" to 0, "MIN_2" to 2, "MIN_5" to 5, "MIN_15" to 15), RefreshInterval.entries.associate { it.name to it.minutes })
        assertEquals("TURIN_GOLD=turin_gold EMERALD_VIOLET=emerald_violet CORAL_TEAL=coral_teal COBALT_MAGENTA=cobalt_magenta", RouteColorPalette.entries.saved { it.id })
        assertEquals(setOf("critical", "disruption", "notice", "info", "positive"), ServiceAlertCategory.entries.map { it.id }.toSet())
        assertEquals("AUTO_FIT_BUSES=auto_fit AROUND_FAVORITE_STOP=around_stop AROUND_ME=around_me FIXED_AREA=fixed_area", WidgetCameraMode.entries.saved { it.id })
        assertEquals("BOTH=both DIR_0=dir_0 DIR_1=dir_1", WidgetDirectionFilter.entries.saved { it.id })
        assertEquals("COMPACT=compact BALANCED=balanced WIDE=wide", WidgetFramingRadius.entries.saved { it.id })
        assertEquals("AUTO=auto DARK=dark LIGHT=light CLASSIC=classic SATELLITE=satellite", WidgetThemeMode.entries.saved { it.id })
        assertEquals(setOf("anr", "jvm", "oom", "native", "system", "test"), CrashKind.entries.map { it.id }.toSet())
        // The switches published in config/sources.json
        assertEquals(setOf("palina", "gtt_live", "gtt_timetables", "busone", "mato", "osm_tiles", "orthophoto"), RemoteSource.entries.map { it.id }.toSet())
        // Saved by name
        assertEquals(setOf("SUSPENDED", "MOVED", "OTHER"), StopNoticeKind.entries.map { it.name }.toSet())
        // Saved by position
        assertEquals(listOf("DRAWN", "BLUR", "LENS"), GlassQuality.entries.map { it.name })
    }

    private fun <T : Enum<T>> Iterable<T>.saved(value: (T) -> Any) = joinToString(" ") { "${it.name}=${value(it)}" }

    @Test
    fun `an alert already on screen keeps its number`() {
        assertEquals(54_000 + ("r1".hashCode() and 0x3FFF), StopArrivalLiveNotifier.notificationIdForRule("r1"))
    }

    @Test
    fun `every name kept outside the code is still written as it was`() {
        fun String.oneLine() = replace(Regex("\\s+"), " ")
        val sources = File("src/main/java").walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText().oneLine() }
        val frozen = javaClass.getResource("/frozen_identifiers.txt")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals("the list has been read", true, frozen.size > 400)
        assertEquals(emptyList<String>(), frozen.filter { !Regex(Regex.escape(it) + "(?![A-Za-z0-9_])").containsMatchIn(sources) })
    }
}
