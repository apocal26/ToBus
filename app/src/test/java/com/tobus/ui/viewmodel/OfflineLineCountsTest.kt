package com.tobus.ui.viewmodel

import com.tobus.core.AppLocale
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.ui.linepicker.lineTileUi
import com.tobus.ui.state.areLineCountsExpired
import com.tobus.ui.state.keepCountsWithoutCitywideFeed
import com.tobus.ui.state.withoutExpiredCounts
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Without network the app must not show old or invented vehicle counts as current. */
class OfflineLineCountsTest {

    private val now = 1_798_149_600_000L
    private val minute = 60_000L
    private val lines = listOf(
        LineSummary("4", setOf("4U"), activeVehicleCount = 5),
        LineSummary("35", setOf("35U"), activeVehicleCount = 0),
    )

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    @Test
    fun shortDropKeepsTheCounts() {
        assertEquals(lines, withoutExpiredCounts(lines, countsAtMillis = now - 2 * minute, nowMillis = now))
    }

    @Test
    fun expiredOrNeverReadCountsAreDroppedButLinesStay() {
        for (countsAt in listOf(now - 6 * minute, 0L)) {
            val shown = withoutExpiredCounts(lines, countsAt, now)
            assertEquals(listOf("4", "35"), shown.map { it.lineCode })
            assertTrue(shown.all { it.activeVehicleCount == 0 })
        }
    }

    @Test
    fun countsSavedLastNightAreNotReusedInTheMorning() {
        // It was 24 hours: 23:00 counts were shown as "active now" at 7:00
        assertTrue(areLineCountsExpired(now - 8 * 60 * minute, now))
        assertTrue(GttRepositoryDiskCache.ACTIVE_LINES_CACHE_TTL_MS <= 10 * minute)
        assertFalse(areLineCountsExpired(now, now))
    }

    @Test
    fun savedCountsKeepTheirRealAge() {
        val dir = Files.createTempDirectory("tobus").toFile()
        try {
            val cache = GttRepositoryDiskCache(dir)
            assertEquals("Nothing saved", 0L, cache.activeLinesSavedAtMillis())
            cache.saveActiveLinesCache(lines)
            dir.listFiles()!!.single().setLastModified(now - 4 * minute)

            // App opened offline 4 minutes later: still good now, too old 2 minutes after that
            assertFalse(areLineCountsExpired(cache.activeLinesSavedAtMillis(), now))
            assertTrue(areLineCountsExpired(cache.activeLinesSavedAtMillis(), now + 2 * minute))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun unknownCountIsNotZero() {
        val line35 = lines[1]
        val unknown = lineTileUi(line35, areCountsUnavailable = true)
        assertEquals(null, unknown.runningCount)
        assertEquals("Mezzi n.d.", unknown.runningLabel)
        val none = lineTileUi(line35, areCountsUnavailable = false)
        assertEquals(0, none.runningCount)
        assertEquals("Nessuno ora", none.runningLabel)
        // The followed line can still have a live count from MaTO
        assertEquals("5 in giro", lineTileUi(lines[0], areCountsUnavailable = true).runningLabel)
    }

    @Test
    fun matoAloneDoesNotZeroTheOtherLines() {
        val shown = listOf(LineSummary("4", setOf("4U"), 5), LineSummary("35", setOf("35U"), 1))
        // Only MaTO on the followed line 4 answers: the catalogue comes back with 0 everywhere else
        val matoOnly = listOf(LineSummary("4", setOf("4U"), 4), LineSummary("35", setOf("35U"), 0))
        fun count35(countsAt: Long) = keepCountsWithoutCitywideFeed(shown, matoOnly, countsAt, now)
            .first { it.lineCode == "35" }.activeVehicleCount
        assertEquals(1, count35(now - minute))
        assertEquals(0, count35(now - 6 * minute)) // expired: shown as "N/D"
        val line4 = keepCountsWithoutCitywideFeed(shown, matoOnly, now - 6 * minute, now).first { it.lineCode == "4" }
        assertEquals(4, line4.activeVehicleCount)
    }
}
