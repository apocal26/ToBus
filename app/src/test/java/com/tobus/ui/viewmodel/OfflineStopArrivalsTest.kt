package com.tobus.ui.viewmodel

import com.tobus.data.model.StopArrival
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open stop card when the feeds stop answering. */
class OfflineStopArrivalsTest {

    private val nowSec = 1_798_150_000L
    private val now = nowSec * 1000L
    private val minute = 60_000L

    private fun arrival(line: String, inMinutes: Int, live: Boolean) =
        StopArrival(line, "Capolinea", nowSec + inMinutes * 60L, isRealtime = live)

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
