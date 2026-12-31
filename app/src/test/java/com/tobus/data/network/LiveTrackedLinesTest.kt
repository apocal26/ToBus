package com.tobus.data.network

import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Real case, 24/12/2026 16:41, stop 1829: the GTT board listed line 40 at 16:55, 17:16 and 17:37, but the app
 * started from 17:16. Line 40 never publishes positions, and that was read as "the run is not operating".
 */
class LiveTrackedLinesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val nowMillis = 1_798_126_860_000L // 24/12/2026 16:41 in Turin
    private val nowSec = nowMillis / 1000L
    private val dayMillis = 86_400_000L
    private val stop1829 = TransitStop("1829", "1829", "Carrera Est", 45.0790, 7.6350, directionId = 0)

    private fun bus(id: Int, line: String) = BusVehicle(
        entityId = "e$id",
        vehicleId = "$id",
        label = "$id",
        lineCode = line,
        rawRouteId = "${line}U",
        tripId = null,
        latitude = 45.0400 + id % 100 * 0.0005,
        longitude = 7.6800,
        bearing = 0f,
        speedKmh = 18f,
        directionId = 0,
        timestampSeconds = nowSec - 5L,
        stopId = null,
        status = VehicleStopStatus.IN_TRANSIT_TO,
    )

    /** Enough vehicles for the app to consider the city-wide feed working; none of them is a line 40. */
    private val cityWithoutLine40 = (3001..3030).map { bus(it, "4") }

    private fun run(minutes: Long, live: Boolean = false, label: String = GttStopArrivalsParser.GTT_TIMETABLE_LABEL) =
        StopArrival("40", "Caio Mario", nowSec + minutes * 60L, isRealtime = live, sourceLabel = label)

    private fun minutesShown(arrivals: List<StopArrival>, tracked: Boolean): List<Long> {
        val shown = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop1829,
            preferredLine = "68",
            liveVehicles = emptyList(),
            allLivePool = cityWithoutLine40,
            routePatterns = emptyList(),
            rawArrivals = arrivals,
            nowMillis = nowMillis,
            isLineTracked = { tracked },
        )
        assertTrue("A timetable run must never look live", shown.none { it.isRealtime })
        return shown.map { (it.arrivalEpochSeconds - nowSec) / 60L }
    }

    @Test
    fun nextRunOfALineWithoutGpsStaysVisibleAsAnEstimate() {
        assertEquals(listOf(14L, 35L), minutesShown(listOf(run(14), run(35)), tracked = false))
    }

    @Test
    fun runWithoutAnyVehicleIsStillAPhantomOnATrackedLine() {
        assertEquals(listOf(35L), minutesShown(listOf(run(14), run(35)), tracked = true))
    }

    @Test
    fun onlyTheGttTimetableIsTrustedForLinesWithoutGps() {
        val others = listOf(run(8, label = "Orario MATO"), run(12, live = true, label = "MATO Live"))
        assertEquals(emptyList<Long>(), minutesShown(others, tracked = false))
    }

    @Test
    fun linesAreLearntFromTheFeedAndSurviveARestart() {
        val file = folder.newFile()
        LiveTrackedLines(file).record(cityWithoutLine40 + bus(5001, "72B"), nowMillis)

        val afterRestart = LiveTrackedLines(file)
        assertTrue(afterRestart.isTracked("4", nowMillis))
        assertTrue(afterRestart.isTracked("72b", nowMillis))
        assertFalse(afterRestart.isTracked("40", nowMillis))
    }

    @Test
    fun linesWithTwoOfficialNamesAreTheSameLine() {
        val lines = LiveTrackedLines(folder.newFile())
        lines.record(listOf(bus(1, "ST1"), bus(2, "13B"), bus(3, "58B")), nowMillis)
        for (name in listOf("STAR 1", "STAR1", "ST1", "13+", "13B", "58/")) {
            assertTrue(name, lines.isTracked(name, nowMillis))
        }
        assertFalse(lines.isTracked("STAR 2", nowMillis))
    }

    @Test
    fun aLineNoLongerSeenIsForgottenAfterTwoWeeks() {
        val lines = LiveTrackedLines(folder.newFile())
        lines.record(cityWithoutLine40, nowMillis)
        assertTrue(lines.isTracked("4", nowMillis + 14 * dayMillis))
        assertFalse(lines.isTracked("4", nowMillis + 15 * dayMillis))
    }

    @Test
    fun aDamagedFileIsIgnored() {
        val file = folder.newFile().apply { writeText("not a table\n4\tabc\n\n") }
        val lines = LiveTrackedLines(file)
        assertFalse(lines.isTracked("4", nowMillis))
        lines.record(cityWithoutLine40, nowMillis)
        assertTrue(LiveTrackedLines(file).isTracked("4", nowMillis))
    }

    /** Alerts follow only vehicles with a position: on line 40 they never start, and the editor must say it. */
    @Test
    fun alertsWarnOnlyAboutLinesNeverSeenInANormalDay() {
        val lines = LiveTrackedLines(folder.newFile())
        lines.record(busesOf(LINES_AT_NIGHT), nowMillis)
        // First opening after midnight: line 12 is only asleep, it had vehicles all afternoon.
        assertFalse("Too few lines known to judge", lines.looksUntracked("12", nowMillis))
        assertFalse("Too few lines known to judge", lines.looksUntracked("40", nowMillis))

        lines.record(busesOf(LINES_BY_DAY), nowMillis)
        assertFalse(lines.looksUntracked("12", nowMillis))
        assertTrue(lines.looksUntracked("40", nowMillis))
        assertTrue(lines.looksUntracked(" 72b ", nowMillis))
        assertFalse(lines.looksUntracked("4", nowMillis))
        assertFalse(lines.looksUntracked("", nowMillis))
        assertFalse("Old readings prove nothing", lines.looksUntracked("40", nowMillis + 15 * dayMillis))
    }

    private fun busesOf(lines: String) = lines.split(" ").mapIndexed { i, line -> bus(3000 + i, line.replace('_', ' ')) }

    private companion object {
        // Lines with at least one vehicle in the GTT feed ("_" stands for a space in the name).
        /** 25/12/2026 00:15. */
        const val LINES_AT_NIGHT = "35 10 13 9 11 46 72 10N 74 33 55 56 63/ 71 34 17 62 58/ 15 16_CD 16_CS 3 4 CP1 59 49 27 61 30 " +
        "68 51 43 14 5 36 2 8 32 67 45 18 42"

        /** 24/12/2026 16:40. */
        const val LINES_BY_DAY = "2 3 4 5 8 9 10 11 12 13 14 15 16_CD 17 18 19 26 27 29 30 32 33 34 35 36 38 42 43 44 45 46 47 49 " +
        "50 51 52 55 56 58 59 60 61 62 63 64 65 66 67 68 69 71 72 74 75 76 77 STAR_2 STAR_1 SPX 10N 132 " +
        "19N 13+ 16_CS VEX 45/ 36N 63/ 58/ 59/ 39 68+ 35N 81 CP1 83 20 VE1 79/ 6 RV2 159"
    }
}
