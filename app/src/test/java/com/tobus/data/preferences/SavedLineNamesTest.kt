package com.tobus.data.preferences

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v1.1.0 could save a line opened from the stop search as "13+" or "STAR2": after the update it must find its vehicles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SavedLineNamesTest {
    @Test
    fun linesSavedByTheOldVersionTakeTheLiveCode() {
        val prefs = ToBusPreferences.getInstance(ApplicationProvider.getApplicationContext<Context>())
        val before = prefs.prefs.all.filterKeys { it in KEYS }
        try {
            prefs.prefs.edit()
                .putString(ToBusPreferences.KEY_LINE, "STAR2")
                .putString(ToBusPreferences.KEY_FAVORITE_LINES, """["13+","13B","68+","4"]""")
                .putString(ToBusPreferences.KEY_STOP_ARRIVAL_RULES, """[{"id":"a","line":"STAR2","stopId":"1","days":[1]}]""")
                .commit()
            assertEquals("ST2", prefs.readSettings().selectedLine)
            assertEquals(listOf("13B", "68B", "4"), prefs.readFavoriteLines())
            assertEquals("ST2", prefs.readStopArrivalAlertRules().single().lineCode)
        } finally {
            // The preferences object is shared by all tests of the same process.
            prefs.prefs.edit().apply { KEYS.forEach { putString(it, before[it] as String?) } }.commit()
        }
    }

    private companion object {
        val KEYS = listOf(
            ToBusPreferences.KEY_LINE,
            ToBusPreferences.KEY_FAVORITE_LINES,
            ToBusPreferences.KEY_STOP_ARRIVAL_RULES,
        )
    }
}
