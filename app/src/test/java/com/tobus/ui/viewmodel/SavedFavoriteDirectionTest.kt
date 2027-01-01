package com.tobus.ui.viewmodel

import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.saveCheckedFavoriteDirections
import com.tobus.data.preferences.toggleFavoriteStop
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.ui.state.AlertNotificationsCoordinator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SavedFavoriteDirectionTest {
    private val prefs = ToBusPreferences.getInstance(ApplicationProvider.getApplicationContext())

    // Line 9 calls at 1949 only in direction 1, at 30 in both
    private val line9 = listOf(path(0, "10" to 45.05, "30" to 45.06), path(1, "30" to 45.06, "1949" to 45.04))

    private fun path(dir: Int, vararg stops: Pair<String, Double>) = RoutePattern(
        id = "p$dir",
        directionId = dir,
        name = "9 $dir",
        segments = listOf(stops.map { GeoPoint(it.second, 7.68) }),
        stops = stops.map { (code, lat) -> TransitStop(code, code, "Fermata $code", lat, 7.68, directionId = dir) },
    )

    private fun favorite(code: String, lat: Double) = FavoriteStop(code, code, "Fermata $code", lat, 7.68, "9", 0)

    private fun directions() = prefs.currentFavoriteStops().associate { it.stopId to it.directionId }

    @Before
    @After
    fun clear() {
        prefs.currentFavoriteStops().forEach { prefs.removeFavoriteStop(it.stopId) }
        prefs.saveCheckedFavoriteDirections(emptySet())
    }

    @Test
    fun `a guessed direction is corrected once and a chosen one stays`() = runBlocking {
        prefs.toggleFavoriteStop(favorite("1949", 45.04))
        prefs.toggleFavoriteStop(favorite("30", 45.06))
        assertTrue(AlertNotificationsCoordinator.correctFavoriteDirections(prefs) { line9 })
        assertEquals(mapOf("30" to 0, "1949" to 1), directions())
        assertEquals("the order must not change", listOf("30", "1949"), prefs.currentFavoriteStops().map { it.stopId })

        // Already checked: the paths, which may need the network, are not asked for again
        assertFalse(AlertNotificationsCoordinator.correctFavoriteDirections(prefs) { error("asked again") })
    }

    @Test
    fun `without the paths nothing changes and it is tried again later`() = runBlocking {
        prefs.toggleFavoriteStop(favorite("1949", 45.04))
        assertFalse(AlertNotificationsCoordinator.correctFavoriteDirections(prefs) { emptyList() })
        assertEquals(mapOf("1949" to 0), directions())
        assertTrue(AlertNotificationsCoordinator.correctFavoriteDirections(prefs) { line9 })
    }

    @Test
    fun `a favourite removed during the check does not come back`() = runBlocking {
        prefs.toggleFavoriteStop(favorite("1949", 45.04))
        val changed = AlertNotificationsCoordinator.correctFavoriteDirections(prefs) {
            prefs.removeFavoriteStop("1949")
            line9
        }
        assertFalse(changed)
        assertTrue(prefs.currentFavoriteStops().isEmpty())
    }
}
