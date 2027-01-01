package com.tobus.notifications

import com.tobus.data.preferences.upsertStopArrivalAlertRule
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A quick alert set before the first run of the day: after 15 minutes without vehicles of the line it deleted itself
 * and said "no buses in service", with the first bus still due.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickAlertBeforeFirstRunTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = ToBusPreferences.getInstance(context)
    private val start = 1798260900_000L // 26/12/2026 05:55 in Turin
    private val firstRunSec = start / 1000L + 18 * 60L // 06:13, line 38 at stop 1142

    private val rule = StopArrivalAlertRule(
        id = "r38", lineCode = "38", stopId = "1142", stopCode = "1142", stopName = "Morandi", directionId = 0,
        lat = 45.01, lon = 7.62, daysOfWeek = emptySet(), leadMinutes = 15, isOneShot = true,
        oneShotStartEpochMillis = start, oneShotEndEpochMillis = start + 45 * 60_000L,
    )

    // The arrivals of the stop stay empty on purpose: they hide the runs of a line without vehicles (DATA_SOURCES.md)

    /** The city is online, but nothing of line 38 is out yet. */
    private fun cityAt(nowMillis: Long) = List(30) { i ->
        BusVehicle(
            entityId = "e$i", vehicleId = "${1000 + i}", label = "${1000 + i}", lineCode = "4", rawRouteId = "4",
            tripId = null, directionId = 0, latitude = 45.07, longitude = 7.68, bearing = null, speedKmh = null,
            timestampSeconds = nowMillis / 1000L, stopId = null, status = VehicleStopStatus.IN_TRANSIT_TO,
        )
    }

    private fun isAliveAfter(scheduled: List<Long>, vararg minutes: Int): List<Boolean> = runBlocking {
        prefs.upsertStopArrivalAlertRule(rule)
        minutes.map { minute ->
            val now = start + minute * 60_000L
            if (prefs.currentStopArrivalAlertRules().isNotEmpty()) {
                StopArrivalAlertEngine.evaluateOneShotEmptyLineGuard(
                    appContext = context, repo = GttRealtimeRepository.getInstance(context), prefs = prefs, rule = rule,
                    liveVehicles = cityAt(now), routePatterns = emptyList(), cachedArrivals = emptyList(),
                    stopShort = "Morandi", nowMillis = now, scheduledRunSeconds = { scheduled },
                )
            }
            prefs.currentStopArrivalAlertRules().isNotEmpty()
        }
    }

    @Test
    fun waitsForTheFirstRunAndForItsUsualDelay() {
        assertEquals(listOf(true, true, true, true), isAliveAfter(listOf(firstRunSec), 0, 15, 20, 30))
    }

    @Test
    fun stillStopsWhenTheFirstRunNeverShowsUp() {
        assertEquals(listOf(true, true, false), isAliveAfter(listOf(firstRunSec), 0, 15, 34))
    }

    @Test
    fun stillStopsAfterFifteenMinutesWithNoRunInTheSearch() {
        assertEquals(listOf(true, false), isAliveAfter(listOf(firstRunSec + 3600L), 0, 15))
    }
}
