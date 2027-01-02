package com.tobus

import com.tobus.data.preferences.toggleFavoriteStop
import com.tobus.data.preferences.updateSettings
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.tobus.core.AppLocale
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.testing.FakeCity
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.selectLine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What opens when the app starts, and when a notification or a widget opens it: the extras are written out in full because those of a
 * notification already in the shade, or of a widget already on the home, were made by the version before the update.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowMapLibre::class, ShadowMapView::class], instrumentedPackages = ["com.tobus"])
class OpenedFromOutsideTest {
    @get:Rule(order = 0)
    val city = FakeCity()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        AppLocale.setTestLocaleOverride(true)
        city.buses = (0 until 20).map { FakeCity.Bus("80${10 + it}", if (it < 10) "4" else "15", 45.02 + it * 0.004, 7.64) }
        city.boards = mapOf("1142" to "[]")
        city.alerts = emptyList()
    }

    @After
    fun tearDown() {
        scenario?.close()
        AppLocale.setTestLocaleOverride(null)
    }

    private fun used(line: String = "") {
        city.preferences.updateSettings { it.copy(hasCompletedOnboarding = true, selectedLine = line, dataSourceMode = DataSourceMode.GTT_OFFICIAL) }
        city.preferences.toggleFavoriteStop(FavoriteStop("1142", "1142", "Morandi", 45.02, 7.63, "4", 0, "Falchera"))
    }

    private fun open(extras: Intent.() -> Unit = {}) {
        scenario = ActivityScenario.launch(Intent(city.context, MainActivity::class.java).apply(extras))
        settle()
    }

    private fun openAgain(extras: Intent.() -> Unit) {
        scenario!!.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(it, MainActivity::class.java).apply(extras)) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(300)
        Thread.sleep(30)
    }

    private val state: ToBusUiState
        get() {
            lateinit var s: ToBusUiState
            scenario!!.onActivity { s = ViewModelProvider(it)[ToBusViewModel::class.java].uiState.value }
            return s
        }

    private fun isShown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Before
    fun byHand() {
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun `the first time there are the first steps`() {
        open()
        assertTrue(isShown("Ti diamo il benvenuto"))
        assertFalse(isShown("Scegli la tua linea"))
    }

    @Test
    fun `without a line the list of lines opens, with one the map`() {
        used()
        open()
        assertFalse(isShown("Ti diamo il benvenuto"))
        assertTrue(isShown("Scegli la tua linea"))
        scenario!!.close()

        used(line = "4")
        open()
        assertFalse(isShown("Scegli la tua linea"))
        assertEquals("4", state.settings.selectedLine)
    }

    @Test
    fun `from the map widget`() {
        used(line = "4")
        open { putExtra("extra_open_widget_line", " 15 ") }
        assertEquals("15", state.settings.selectedLine)
        assertFalse(isShown("Scegli la tua linea"))
        openAgain { putExtra("extra_open_widget_line", "4") }
        assertEquals("4", state.settings.selectedLine)
    }

    @Test
    fun `a widget opens its line even before the first steps`() {
        open { putExtra("extra_open_widget_line", "4") }
        assertFalse(isShown("Ti diamo il benvenuto"))
        assertEquals("4", state.settings.selectedLine)
    }

    @Test
    fun `from the stop widget`() {
        used(line = "15")
        open { putExtra("extra_open_stop_id", "1142") }
        assertEquals("1142", state.selectedStop?.stopId)
        // Until 02/01/2027 it went to the line saved with the favourite: a favourite is a stop, the line being looked at stays
        assertEquals("15", state.settings.selectedLine)
    }

    @Test
    fun `from the notification of a GTT notice`() {
        used(line = "4")
        city.preferences.updateSettings { it.copy(showServiceAlerts = false) }
        open { putExtra("extra_open_alerts_dialog", true); putExtra("extra_open_alerts_line", "15") }
        assertEquals("15", state.settings.selectedLine)
        assertTrue("turned on again, or the window would be empty", state.settings.showServiceAlerts)
        assertTrue(isShown("Avvisi GTT"))
    }

    @Test
    fun `from the notification of an arrival`() {
        used(line = "15")
        open {
            putExtra("extra_open_arrival_line", "4"); putExtra("extra_open_arrival_stop_id", "1142"); putExtra("extra_open_arrival_stop_code", "1142")
            putExtra("extra_open_arrival_stop_name", "Morandi"); putExtra("extra_open_arrival_stop_lat", 45.02); putExtra("extra_open_arrival_stop_lon", 7.63)
            putExtra("extra_open_arrival_stop_dir", 1); putExtra("extra_open_arrival_vehicle_id", "8010")
        }
        assertEquals("4", state.settings.selectedLine)
        assertEquals("1142", state.selectedStop?.stopId)
        assertEquals("Morandi", state.selectedStop?.name)
        assertEquals(1, state.selectedStop?.directionId)
    }

    @Test
    fun `what makes no sense is ignored`() {
        used(line = "4")
        open {
            putExtra("extra_open_arrival_line", "15"); putExtra("extra_open_arrival_stop_id", "1142"); putExtra("extra_open_arrival_stop_lat", 900.0)
            putExtra("extra_open_stop_id", " \n ")
        }
        assertEquals("4", state.settings.selectedLine)
        assertNull(state.selectedStop)
    }

    @Test
    fun `an extra is used once and not again when the screen turns`() {
        used(line = "4")
        open { putExtra("extra_open_widget_line", "15") }
        scenario!!.onActivity { assertFalse(it.intent.hasExtra("extra_open_widget_line")) }
        scenario!!.onActivity { ViewModelProvider(it)[ToBusViewModel::class.java].selectLine("4") }
        scenario!!.recreate()
        settle()
        assertEquals("4", state.settings.selectedLine)
    }
}
