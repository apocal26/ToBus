package com.tobus.ui.viewmodel

import com.tobus.data.model.transit.StopArrival
import com.tobus.ui.state.arrivalsToShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open stop card when the feeds stop answering. */
class OfflineStopArrivalsTest {

    private val nowSec = 1_798_150_000L
    private val now = nowSec * 1000L
    private val minute = 60_000L

    private fun arrival(line: String, inMinutes: Int, live: Boolean, label: String = "GTT Palina") =
        StopArrival(line, "Capolinea", nowSec + inMinutes * 60L, isRealtime = live, sourceLabel = label)

    private val live = listOf(arrival("9", -3, true), arrival("9", 4, true), arrival("9", 19, true))
    private val timetable = listOf(arrival("9", 6, false), arrival("9", 21, false))

    private fun show(fetched: List<StopArrival>, liveMinutesAgo: Long, unreachable: Boolean = true) =
        arrivalsToShow(live, fetched, unreachable, now - liveMinutesAgo * minute, now)

    @Test
    fun recentForecastsSurviveAShortDropWithoutBusesAlreadyGone() {
        assertEquals(live.drop(1), show(fetched = timetable, liveMinutesAgo = 2))
    }

    @Test
    fun oldForecastsAreReplacedByTheTimetable() {
        assertEquals(timetable, show(fetched = timetable, liveMinutesAgo = 6))
    }

    @Test
    fun withoutTimetableOldForecastsStayButAreNoLongerLive() {
        val shown = show(fetched = emptyList(), liveMinutesAgo = 6)
        assertEquals(live.drop(1).map { it.arrivalEpochSeconds }, shown.map { it.arrivalEpochSeconds })
        assertTrue(shown.none { it.isRealtime })
    }

    /**
     * Without network the last position is counted as if it were current: a bus 8 minutes away when the connection
     * dropped was still "8 minutes, Live" four minutes later. The forecast read before keeps the right time.
     */
    @Test
    fun anOldPositionDoesNotPushTheForecastLater() {
        val fromOldPosition = listOf(arrival("9", 8, true, label = "GPS Live"))
        assertEquals(live.drop(1), show(fetched = fromOldPosition, liveMinutesAgo = 4))
        // With the feeds answering the position is current
        assertEquals(fromOldPosition, show(fetched = fromOldPosition, liveMinutesAgo = 4, unreachable = false))
    }

    @Test
    fun aBoardThatAnswersAlwaysWins() {
        val fresh = listOf(arrival("9", 5, true))
        // Positions down, stop board up
        assertEquals(fresh, show(fetched = fresh, liveMinutesAgo = 1))
        // Everything up, no live bus at this stop
        assertEquals(timetable, show(fetched = timetable, liveMinutesAgo = 1, unreachable = false))
        assertEquals(emptyList<StopArrival>(), show(fetched = emptyList(), liveMinutesAgo = 1, unreachable = false))
    }
}
