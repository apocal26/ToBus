package com.tobus.widget

import com.tobus.data.preferences.getMapWidgetRenderedLine
import com.tobus.data.preferences.setMapWidgetConfig
import com.tobus.data.preferences.setMapWidgetRenderedLine
import com.tobus.data.preferences.setMapWidgetShownDataMillis
import com.tobus.data.preferences.setStopWidgetConfig
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import com.tobus.data.preferences.updateSettings
import android.app.AlarmManager
import android.app.Application
import android.app.job.JobScheduler
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.tobus.R
import com.tobus.core.AppLocale
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.testing.FakeCity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/**
 * What the widgets show today in every combination of network, answer, saved board and kind of refresh: `refreshAllStopWidgets` and
 * `refreshAllInstalledWidgets` decide it with returns in the middle, easy to move by mistake. The tables in `resources/widget_decisions` were
 * written by the code of 31/12/2026: they say what it does, not what it should do. When a behaviour is changed on purpose, copy the new table
 * from the message of the test and read the difference.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.tobus"])
class WidgetRefreshDecisionsTest {
    @get:Rule
    val city = FakeCity()

    private val app get() = city.context as Application
    private val manager get() = AppWidgetManager.getInstance(app)
    private val stopId = 91
    private val mapId = 92
    private val alertsId = 93
    private val stop = FavoriteStop("1142", "1142", "Morandi", 45.02, 7.63, "4", 0, "Falchera")
    private val otherStop = FavoriteStop("253", "253", "Porta Nuova", 45.06, 7.68, "9", 1, null)

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun back() = AppLocale.setTestLocaleOverride(null)

    /** Bound without running the provider, which would redraw in the background over the one under test. */
    private fun bind(id: Int, provider: Class<out AppWidgetProvider>, layout: Int) = shadowOf(manager).addBoundWidget(
        id,
        AppWidgetProviderInfo().apply {
            this.provider = ComponentName(app, provider)
            initialLayout = layout
        },
    )

    private fun setNetwork(isOn: Boolean) {
        val connectivity = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        if (!isOn) return connectivity.setDefaultNetworkActive(false).also { connectivity.setActiveNetworkInfo(null) }
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        connectivity.setNetworkCapabilities(app.getSystemService(ConnectivityManager::class.java).activeNetwork, caps)
    }

    private fun text(view: View, id: Int): String = view.findViewById<TextView>(id)?.text?.toString()?.ifEmpty { "-" } ?: "?"
    private fun visible(view: View, id: Int) = view.findViewById<View>(id)?.visibility == View.VISIBLE
    private fun isRetryPlanned() = app.getSystemService(JobScheduler::class.java).getPendingJob(42_032) != null
    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.size
    private fun saved() = StopWidgetRowCache.loadSnapshot(app, stopId)?.let { s ->
        s.stopId + "@" + (s.updatedAtMillis - FakeCity.START) / 60_000 + "min " + s.rows.joinToString("+") { r -> r.lineCode + ":" + r.arrivals.size }.ifEmpty { "vuoto" }
    } ?: "niente"

    private fun save(what: String) {
        val soon = FakeCity.START / 1000 + 540
        val rows = listOf(WidgetStopLineRow("x", "9", "Stampalia", true, false, listOf(WidgetEtaChip(soon, true), WidgetEtaChip(soon + 1200, false))))
        val id = when (what) { "sua" -> "1142"; "altra" -> "253"; else -> return }
        StopWidgetRowCache.saveRows(app, stopId, id, rows, emptySet(), FakeCity.START - 3 * 60_000L)
    }

    private fun newRow(isNetworkOn: Boolean) {
        city.renew()
        app.getSystemService(JobScheduler::class.java).cancelAll()
        shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.toList().forEach { alarm -> alarm.operation?.let { app.getSystemService(AlarmManager::class.java).cancel(it) } }
        BusMapWidgetProvider.hasCompletedAutoRefresh = false
        setNetwork(isNetworkOn)
        city.preferences.updateSettings { it.copy(selectedLine = "4", dataSourceMode = DataSourceMode.GTT_OFFICIAL) }
    }

    private fun assertTable(name: String, rows: List<String>) {
        val expected = javaClass.getResource("/widget_decisions/$name.txt")?.readText()?.trim()
        val now = rows.joinToString("\n")
        if (expected != now) File(System.getProperty("java.io.tmpdir"), "widget_decisions_$name.txt").writeText(now + "\n")
        assertEquals("$name (the new table is in java.io.tmpdir)", expected, now)
    }

    @Test
    fun stopWidget() {
        bind(stopId, StopArrivalsWidgetProvider::class.java, R.layout.widget_stop_arrivals)
        val board = """[{"Linea":"4","LineaAlias":"4","PassaggiRT":["10:07"],"Passaggi":"10:05;10:20;10:35;","PassaggiPR":["10:05","10:20","10:35"],""" +
            """"Direzione":"FALCHERA","DirezioneBreve":"FALCHERA","Bacino":"U","Regol":"GE","Avviso":false}]"""
        val rows = mutableListOf("rete | GTT | salvato | lettura -> titolo | sottotitolo | se vuoto | salvato dopo | riprova | sveglie | chieste")
        for (network in listOf(true, false)) for (answer in listOf("arrivi", "nessuno", "muta")) for (saved in listOf("niente", "sua", "altra"))
            for (kind in listOf("sola", "a mano", "dai salvati", "tema")) {
                newRow(network)
                city.preferences.apply { toggleFavoriteStop(stop); toggleFavoriteStop(otherStop); setStopWidgetConfig(stopId, WidgetStopConfig("1142")) }
                if (answer != "muta") city.buses = emptyList()
                city.boards = when (answer) { "arrivi" -> mapOf("1142" to board); "nessuno" -> mapOf("1142" to "[]"); else -> emptyMap() }
                save(saved)
                runBlocking {
                    StopArrivalsWidgetProvider.refreshAllStopWidgets(
                        app, showLoading = kind == "a mano", useCachedOnly = kind == "dai salvati" || kind == "tema", forceThemeSync = kind == "tema",
                    )
                }
                shadowOf(Looper.getMainLooper()).idle()
                val view = shadowOf(manager).getViewFor(stopId)
                rows += listOf(if (network) "sì" else "no", answer, saved, kind).joinToString(" | ") + " -> " + listOf(
                    text(view, R.id.stop_widget_title), text(view, R.id.stop_widget_subtitle), text(view, R.id.stop_widget_empty_text).replace("\n", " / "),
                    saved(), if (isRetryPlanned()) "sì" else "no", alarms(), city.asked.count { "getTransitiOld" in it },
                ).joinToString(" | ")
            }
        assertTable("stop", rows)
    }

    @Test
    fun everyWidgetTogether() {
        bind(stopId, StopArrivalsWidgetProvider::class.java, R.layout.widget_stop_arrivals)
        bind(mapId, BusMapWidgetProvider::class.java, R.layout.widget_bus_map)
        bind(alertsId, FavoriteAlertsWidgetProvider::class.java, R.layout.widget_favorite_alerts)
        val rows = mutableListOf("rete | GTT | già disegnata | lettura -> linea | stato | punto | ora | linea disegnata | fermata | avvisi | riprova | posizioni | avvisi chiesti")
        for (network in listOf(true, false)) for (answer in listOf("mezzi", "nessuno", "muta")) for (drawn in listOf(false, true)) for (kind in listOf("sola", "a mano", "dai salvati", "subito dopo")) {
            newRow(network)
            city.preferences.apply { toggleFavoriteStop(stop); toggleFavoriteLine("4"); setMapWidgetConfig(mapId, com.tobus.data.model.settings.WidgetMapConfig("4")) }
            if (drawn) city.preferences.apply { setMapWidgetRenderedLine(mapId, "4"); setMapWidgetShownDataMillis(mapId, FakeCity.START - 60 * 60_000L) }
            if (answer != "muta") {
                city.buses = if (answer == "mezzi") (0 until 20).map { FakeCity.Bus("80${10 + it}", if (it < 5) "4" else "15", 45.02 + it * 0.004, 7.64) } else emptyList()
                city.alerts = listOf(ServiceAlertInfo("a", "Linea 4 deviata", "Lavori in corso.", setOf("4"), listOf(AlertTimeRange(FakeCity.START / 1000 - 3600, FakeCity.START / 1000 + 86_400))))
                city.boards = mapOf("1142" to "[]")
            }
            if (kind == "subito dopo") {
                BusMapWidgetProvider.hasCompletedAutoRefresh = true
                BusMapWidgetProvider.lastAutoRefreshCompletedElapsedMs = android.os.SystemClock.elapsedRealtime()
            }
            runBlocking {
                BusMapWidgetUpdater.refreshAllInstalledWidgets(app, showLoadingFeedback = kind == "a mano", useCachedOnly = kind == "dai salvati", timeoutMs = 20_000L)
            }
            shadowOf(Looper.getMainLooper()).idle()
            val map = shadowOf(manager).getViewFor(mapId)
            rows += listOf(if (network) "sì" else "no", answer, if (drawn) "sì" else "no", kind).joinToString(" | ") + " -> " + listOf(
                text(map, R.id.widget_line_badge), text(map, R.id.widget_status_text), if (visible(map, R.id.widget_live_dot)) "sì" else "no", text(map, R.id.widget_time_pill),
                city.preferences.getMapWidgetRenderedLine(mapId).ifEmpty { "-" }, text(shadowOf(manager).getViewFor(stopId), R.id.stop_widget_subtitle),
                FavoriteAlertsWidgetCache.loadRows(app).joinToString("+") { it.title }.ifEmpty { if (FavoriteAlertsWidgetCache.hasSavedRows(app)) "nessuno" else "niente" },
                if (isRetryPlanned()) "sì" else "no", city.asked.count { "vehicle_position" in it }, city.asked.count { "alerts.aspx" in it },
            ).joinToString(" | ")
        }
        assertTable("all", rows)
    }
}
