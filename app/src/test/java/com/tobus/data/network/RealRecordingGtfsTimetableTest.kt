package com.tobus.data.network

import com.tobus.data.model.transit.TransitStop
import com.tobus.data.timetable.GtfsStaticRouteExtractor
import com.tobus.data.timetable.GtfsStaticStopTimetableExtractor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Verifies GTFS static route extraction and weekday stop timetables against the compact real
 * snapshot `mini_gtfs_weekday_20261228.zip` (Monday 28/12/2026).
 */
class RealRecordingGtfsTimetableTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun copyMiniGtfs(): File {
        val out = tempFolder.newFile("mini_gtfs_weekday_20261228.zip")
        javaClass.classLoader!!.getResourceAsStream("real_recordings/mini_gtfs_weekday_20261228.zip")!!.use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        return out
    }

    @Test
    fun `extracts real line summaries and bidirectional shapes for 4, 18, 40, 55`() {
        val zip = copyMiniGtfs()
        val summaries = GtfsStaticRouteExtractor.extractAllLineSummariesFromZip(zip)
        val codes = summaries.map { it.lineCode }.toSet()
        assertTrue("Expected lines 4, 18, 40, 55 in mini GTFS, got $codes", setOf("4", "18", "40", "55").all { it in codes })

        val mondayMillis = 1_798_443_521_000L // 2026-12-28 08:38 CET
        val batch = GtfsStaticRouteExtractor.extractPatternsBatchFromZip(zip, setOf("4", "18", "40", "55"), mondayMillis)
        for (line in listOf("4", "18", "40", "55")) {
            val pats = batch[line].orEmpty()
            assertEquals("Line $line must expose both directions from real GTFS", 2, pats.map { it.directionId }.distinct().size)
            assertTrue("Line $line shapes must have polyline points", pats.all { it.points.size >= 2 })
        }
    }

    @Test
    fun `extracts ordered weekday morning departures for real stop 1216 line 4 and 1604 line 18`() {
        val zip = copyMiniGtfs()
        val mondayMillis = 1_798_443_521_000L // 2026-12-28 08:38 CET

        val stop1216 = TransitStop("248", "1216", "Fermata 1216 - EMILIA", 45.08175, 7.68682, directionId = 1)
        val tt4 = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(zip, stop1216, "4", 0, mondayMillis)
        assertTrue("Expected real weekday departures for line 4 at stop 1216", tt4.departures.isNotEmpty())
        val epochs4 = tt4.departures.map { it.epochSeconds }
        assertEquals("Departures for line 4 must be monotonically ordered", epochs4.sorted(), epochs4)

        val stop1604 = TransitStop("675", "1604", "Fermata 1604 - CRAVERO", 45.09394, 7.71358, directionId = 1)
        val tt18 = GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(zip, stop1604, "18", 0, mondayMillis)
        assertTrue("Expected real weekday departures for line 18 at stop 1604", tt18.departures.isNotEmpty())
    }
}
