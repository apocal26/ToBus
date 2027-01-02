package com.tobus.ui.viewmodel

import com.tobus.data.preferences.updateSettings
import android.app.Application
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.data.preferences.ToBusConfigBackupCodec
import com.tobus.testing.FakeCity
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.applyImportedConfigurationBackup
import com.tobus.ui.state.refreshLiveData
import com.tobus.ui.state.selectLine
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the ViewModel does today when things cross: a line chosen while the reading of the one before is still travelling, MaTO's messages
 * between two readings, a backup restored on another line, the app that goes to the background and comes back. It describes, it does not judge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.tobus"])
class LineSwitchAndReadingsTest {
    @get:Rule
    val city = FakeCity()

    private lateinit var vm: ToBusViewModel
    private val seen = CopyOnWriteArrayList<ToBusUiState>()
    private val watcher = CoroutineScope(Dispatchers.Unconfined)
    private val fleet = (0 until 20).map { FakeCity.Bus("80${10 + it}", "4", 45.02 + it * 0.004, 7.64) } +
        (0 until 20).map { FakeCity.Bus("50${10 + it}", "15", 45.02 + it * 0.004, 7.70) }

    private fun start(line: String, mode: DataSourceMode = DataSourceMode.GTT_OFFICIAL) {
        city.buses = fleet
        city.preferences.updateSettings { it.copy(selectedLine = line, dataSourceMode = mode, hasCompletedOnboarding = true) }
        vm = ToBusViewModel(city.context as Application)
        watcher.launch { vm.uiState.collect { seen += it } }
    }

    @After
    fun stop() {
        watcher.cancel()
        if (::vm.isInitialized) {
            vm.setForegroundActive(false)
            city.letEverythingFinish()
        }
    }

    private val state get() = vm.uiState.value
    private fun linesShown() = state.lineVehicles.map { it.lineCode }.toSet()

    @Test
    fun `a reading that arrives after the line was changed is thrown away`() {
        start("4")
        val answerNow = CountDownLatch(1)
        val asked = CountDownLatch(1)
        city.whileReadingVehicles = { asked.countDown(); answerNow.await(10, TimeUnit.SECONDS) }
        vm.refreshLiveData()
        city.until("the first reading is asked") { asked.count == 0L }

        vm.selectLine("15")
        assertEquals("15", state.settings.selectedLine)
        city.whileReadingVehicles = {}
        answerNow.countDown()

        city.until("line 15 is shown") { linesShown() == setOf("15") }
        city.letEverythingFinish()
        assertEquals(setOf("15"), linesShown())
        assertFalse(state.isRefreshing)
        assertTrue("never a vehicle of another line on the map", seen.all { s -> s.lineVehicles.all { it.lineCode == s.settings.selectedLine } })
    }

    @Test
    fun `choosing a line closes what was open and starts from an empty map`() {
        start("4")
        vm.refreshLiveData()
        city.until("line 4 is shown") { linesShown() == setOf("4") }
        val epoch = state.lineSelectionEpoch
        vm._uiState.update {
            it.copy(selectedVehicleId = "8010", selectedStop = TransitStop("1142", "1142", "Morandi", 45.02, 7.63, 0), isLoadingStopArrivals = true)
        }

        vm.selectLine(" 15 ")

        assertEquals("15", state.settings.selectedLine)
        assertEquals("15", city.preferences.currentSettings().selectedLine)
        assertEquals("15", vm.linePickerState.value.selectedLine)
        assertEquals(epoch + 1, state.lineSelectionEpoch)
        assertNull(state.selectedVehicleId)
        assertNull(state.selectedStop)
        assertFalse(state.isLoadingStopArrivals)
        assertTrue(state.isLoadingInitialRoute)
        // From the last reading of the whole city: the vehicles are there before any new request
        assertEquals(setOf("15"), linesShown())
    }

    @Test
    fun `an empty name is not a line`() {
        start("4")
        val epoch = state.lineSelectionEpoch
        vm.selectLine("  ")
        assertEquals("4", state.settings.selectedLine)
        assertEquals(epoch, state.lineSelectionEpoch)
    }

    @Test
    fun `one failed reading keeps the vehicles in silence and the second says it`() {
        start("4")
        vm.refreshLiveData()
        city.until("line 4 is shown") { linesShown() == setOf("4") }
        val shown = state.lineVehicles.size

        city.buses = null
        vm.refreshLiveData()
        city.until("the first failure") { vm.consecutivePollFailures == 1 }
        assertNull(state.errorMessage)
        assertEquals(shown, state.lineVehicles.size)

        vm.refreshLiveData()
        city.until("the second failure") { vm.consecutivePollFailures == 2 }
        assertNotNull(state.errorMessage)
        assertEquals(shown, state.lineVehicles.size)

        city.buses = fleet
        vm.refreshLiveData()
        city.until("GTT is back") { vm.consecutivePollFailures == 0 && state.errorMessage == null }
        assertEquals(setOf("4"), linesShown())
    }

    @Test
    fun `a message of MaTO moves a vehicle between two readings and one of another line changes nothing`() {
        start("4", DataSourceMode.AUTO)
        vm.setForegroundActive(true)
        city.until("line 4 is shown") { linesShown() == setOf("4") && city.isMatoOpen }
        val before = state.lineVehicles.first { it.vehicleId == "8010" }

        city.later(seconds = 20)
        city.matoSays(FakeCity.Bus("8010", "4", before.latitude + 0.002, before.longitude))
        city.until("the vehicle moved") { state.lineVehicles.first { it.vehicleId == "8010" }.latitude > before.latitude + 0.0015 }

        city.matoSays(FakeCity.Bus("5010", "15", 45.02, 7.70))
        city.letEverythingFinish()
        assertEquals(setOf("4"), linesShown())
    }

    @Test
    fun `in the background nothing is asked and MaTO is closed, and coming back reads again`() {
        start("4", DataSourceMode.AUTO)
        vm.setForegroundActive(true)
        city.until("line 4 is shown") { linesShown() == setOf("4") && city.isMatoOpen }

        vm.setForegroundActive(false)
        assertNull(vm.refreshLiveJob)
        city.until("MaTO is closed") { !city.isMatoOpen }
        city.letEverythingFinish()
        val readings = city.asked.count { "vehicle_position" in it }
        city.letEverythingFinish()
        assertEquals(readings, city.asked.count { "vehicle_position" in it })
        assertEquals("what was on screen stays", setOf("4"), linesShown())

        vm.setForegroundActive(true)
        city.until("a new reading") { city.asked.count { "vehicle_position" in it } > readings }
        city.until("MaTO is open again") { city.isMatoOpen }
    }

    private val stop = FavoriteStop("1142", "1142", "Morandi", 45.02, 7.63, "15", 0, "Falchera")
    private fun rule(id: String) = StopArrivalAlertRule(
        id = id, enabled = true, lineCode = "15", stopId = "1142", stopCode = "1142", stopName = "Morandi", directionId = 0, lat = 45.02, lon = 7.63,
    )

    /** Through the file, as the user does: what is restored is what can be saved. */
    private fun backup(line: String): ToBusConfigBackup {
        val settings = city.preferences.currentSettings().copy(selectedLine = line, appVisualStyle = AppVisualStyle.MATERIAL_EXPRESSIVE)
        val json = ToBusConfigBackupCodec.encodeToJson(settings, listOf(stop), listOf("15", "4"), listOf(rule("kept")))
        return ToBusConfigBackupCodec.parseFromJson(json).getOrThrow()
    }

    private fun restore(line: String) {
        var applied = 0
        vm.applyImportedConfigurationBackup(backup(line)) { applied++ }
        city.until("the backup is applied") { applied > 0 }
        assertEquals("told once, at the end", 1, applied)
        assertNotNull(state.statusToast)
        assertEquals(listOf("1142"), state.favoriteStops.map { it.stopId })
        assertEquals(setOf("1142"), state.favoriteStopIds)
        assertEquals(listOf("15", "4"), state.favoriteLines)
        assertEquals(listOf("kept"), state.stopArrivalAlertRules.map { it.id })
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, state.settings.appVisualStyle)
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, city.preferences.currentSettings().appVisualStyle)
    }

    @Test
    fun `a backup on another line empties the map and reads that line`() {
        start("4")
        vm.refreshLiveData()
        city.until("line 4 is shown") { linesShown() == setOf("4") }
        val epoch = state.lineSelectionEpoch
        vm._uiState.update { it.copy(selectedVehicleId = "8010") }

        restore("15")

        assertEquals("15", state.settings.selectedLine)
        assertEquals(epoch + 1, state.lineSelectionEpoch)
        assertNull(state.selectedVehicleId)
        city.until("line 15 is shown") { linesShown() == setOf("15") }
    }

    @Test
    fun `a backup on the same line leaves the map as it is`() {
        start("4")
        vm.refreshLiveData()
        city.until("line 4 is shown") { linesShown() == setOf("4") }
        val epoch = state.lineSelectionEpoch
        val shown = state.lineVehicles
        vm._uiState.update { it.copy(selectedVehicleId = "8010") }

        restore("4")

        assertEquals(epoch, state.lineSelectionEpoch)
        assertEquals("8010", state.selectedVehicleId)
        assertEquals(shown.map { it.vehicleId }, state.lineVehicles.map { it.vehicleId })
    }
}
