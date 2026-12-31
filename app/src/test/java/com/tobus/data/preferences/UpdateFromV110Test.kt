package com.tobus.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Updating from v1.1.0 must lose nothing. The files in `resources/saved_by_v1_1_0` were written by the code of the
 * v1.1.0 tag itself, not by hand: do not regenerate them with newer code. They use on purpose the double names
 * ("13+", "68+", "STAR2") that v1.1.0 could save and that no live vehicle carries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateFromV110Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val previous = FILES.associateWith { context.getSharedPreferences(it, Context.MODE_PRIVATE).all }

    private fun resource(name: String) =
        checkNotNull(javaClass.classLoader?.getResource("saved_by_v1_1_0/$name")).readText()

    private fun replaceAll(file: String, values: Map<String, *>) {
        val editor = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.map { it.toString() }.toSet())
            }
        }
        editor.commit()
    }

    /** A new object, as after an app restart: the shared one would keep what it read before. */
    private fun restartedPreferences(): ToBusPreferences =
        ToBusPreferences::class.java.declaredConstructors.first { it.parameterCount == 1 }
            .apply { isAccessible = true }
            .newInstance(context) as ToBusPreferences

    @Before
    fun installOldFiles() {
        for (file in FILES) {
            val copy = File(context.dataDir, "shared_prefs/v110_$file.xml")
            copy.parentFile?.mkdirs()
            copy.writeText(resource("$file.xml"))
            replaceAll(file, context.getSharedPreferences("v110_$file", Context.MODE_PRIVATE).all)
        }
    }

    @After
    fun restore() = previous.forEach { (file, values) -> replaceAll(file, values) }

    private fun assertUserChoicesKept(prefs: ToBusPreferences) {
        val settings = prefs.currentSettings()
        assertEquals("68B", settings.selectedLine)
        assertEquals(MapStyle.SATELLITE, settings.mapStyle)
        assertEquals(AppVisualStyle.MATERIAL_EXPRESSIVE, settings.appVisualStyle)
        assertEquals(RefreshInterval.MIN_15, settings.refreshInterval)
        assertTrue(settings.notifyFavoriteLineAlerts && settings.hasCompletedOnboarding)
        assertEquals(listOf("35", "METRO", "58B", "ST2", "13B", "4"), prefs.currentFavoriteLines())
        assertEquals(
            listOf("8224" to "METRO", "1411" to "ST1", "1220" to "13B"),
            prefs.currentFavoriteStops().map { it.stopCode to it.lineCode },
        )
        // The one-shot alert "r3" is left out: it expires two hours after the files were written.
        val rules = prefs.currentStopArrivalAlertRules().associateBy { it.id }
        assertEquals("13B" to true, rules.getValue("r1").let { it.lineCode to it.enabled })
        val weekend = rules.getValue("r2")
        assertEquals(false, weekend.enabled)
        assertEquals(mapOf(6 to TimeWindow(1380, 1440), 7 to TimeWindow(0, 30)), weekend.perDayWindows)
    }

    @Test
    fun settingsFavoritesAlertsAndWidgetsSurviveTheUpdate() {
        val prefs = restartedPreferences()
        assertUserChoicesKept(prefs)
        val map = checkNotNull(prefs.getMapWidgetConfig(2))
        assertEquals("13B", map.lineCode)
        assertEquals(WidgetDirectionFilter.DIR_0, map.directionFilter)
        assertEquals(WidgetCameraMode.FIXED_AREA, map.cameraMode)
        assertEquals("ST2", prefs.getMapWidgetConfig(3)?.lineCode)
        assertEquals("68B", prefs.getMapWidgetConfig(4)?.lineCode)
        assertEquals(setOf("13B", "ST1", "46"), prefs.getStopWidgetConfig(5)?.selectedLines)
        assertEquals("1949", prefs.currentRecentSearchedStops().single().stopCode)
        assertTrue(prefs.isAlertBaselineSeeded())
    }

    @Test
    fun backupMadeByV110CanBeRestored() {
        FILES.forEach { replaceAll(it, emptyMap<String, Any>()) }
        val prefs = restartedPreferences()
        prefs.importConfigBackup(ToBusConfigBackupCodec.parseFromJson(resource("backup.json")).getOrThrow())
        assertUserChoicesKept(restartedPreferences())
    }

    private companion object {
        val FILES = listOf("tobus_torino_prefs", "tobus_device_local_prefs")
    }
}
