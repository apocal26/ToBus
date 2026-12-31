package com.tobus.data.arrivals

import com.tobus.data.model.transit.StopArrival
import java.util.concurrent.ConcurrentHashMap

/**
 * Last board read from the GTT pole page, per stop number, for the times GTT does not answer in time.
 *
 * Without it a single missed answer moved the whole board to the weaker sources and back: at 1949 on 25/12/2026 the
 * same minute showed line 9 in 10 and 24 minutes, then 11 and 20 (the second one from the timetable), then 10 and 24.
 * Boards read about two minutes apart that morning agree within one minute for 305 passages out of 325, hence the limit.
 */
internal class LastPalinaBoards {
    private class Board(val readAtMillis: Long, val arrivals: List<StopArrival>)

    private val boards = ConcurrentHashMap<String, Board>()

    /** [answer] is null when GTT did not answer; an empty one is an answer too, and wins over the saved board. */
    fun resolve(stopNumber: String, answer: List<StopArrival>?, nowMillis: Long): List<StopArrival> {
        if (answer != null) {
            if (boards.size >= MAX_BOARDS) boards.entries.removeIf { nowMillis - it.value.readAtMillis > MAX_AGE_MS }
            boards[stopNumber] = Board(nowMillis, answer)
            return answer
        }
        val last = boards[stopNumber] ?: return emptyList()
        // Not in the future either: the phone clock may have been moved back
        return if (nowMillis - last.readAtMillis in 0L..MAX_AGE_MS) last.arrivals else emptyList()
    }

    fun clear() = boards.clear()

    companion object {
        const val MAX_AGE_MS = 120_000L
        private const val MAX_BOARDS = 40
    }
}
