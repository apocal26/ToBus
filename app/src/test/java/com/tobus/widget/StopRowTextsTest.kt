package com.tobus.widget

import com.tobus.data.model.AppLocale
import com.tobus.widget.StopWidgetRowCache.DensityMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What a row of the stop widget says, and above all that a time from the timetable never looks live. */
class StopRowTextsTest {
    private val now = 1_000_000L

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restore() = AppLocale.setTestLocaleOverride(null)

    private fun row(vararg arrivals: Pair<Int, Boolean>) = WidgetStopLineRow(
        stopId = "1041", lineCode = "ST2", headsign = "Piazza Vittorio", isPrimaryLine = false, useCyanBadge = false,
        arrivals = arrivals.map { (minutes, isLive) -> WidgetEtaChip(now + minutes * 60L + 20L, isLive) },
    )

    /** The clock of the tests: minutes from now. */
    private fun texts(row: WidgetStopLineRow, density: DensityMode) =
        stopRowTexts(row, now, density) { "h${(it - now) / 60L}" }!!

    @Test
    fun aLiveBus_showsMinutesClockAndTheNextOnes() {
        val t = texts(row(3 to true, 12 to true, 22 to false), DensityMode.STANDARD)
        assertEquals(listOf("3", "min", "● h3", "poi 12' · ○ 22'"), listOf(t.minutes, t.unit, t.status, t.next))
        assertEquals("● Live · h3", texts(row(3 to true), DensityMode.WIDE).status)
    }

    @Test
    fun aTimetableTime_isNeverMarkedLive_evenBeforeALiveOne() {
        for (density in DensityMode.entries) {
            val t = texts(row(5 to false, 9 to true), density)
            assertTrue(!t.isLive && t.status.startsWith("○") && "●" !in t.status)
            assertTrue("da orario" in t.spoken && "dal vivo" !in t.spoken)
        }
    }

    @Test
    fun theNarrowWidget_hasRoomForOneMoreDepartureOnly() {
        assertEquals("poi ○ 12'", texts(row(3 to true, 12 to false, 22 to true), DensityMode.NARROW).next)
    }

    @Test
    fun arrivingNow_andBeyondAnHour_haveNoMinutes() {
        val arriving = texts(row(0 to true), DensityMode.STANDARD)
        assertEquals("Ora", arriving.minutes)
        assertNull(arriving.unit)
        assertNull(arriving.next)
        val far = texts(row(59 to true, 84 to false), DensityMode.STANDARD)
        assertEquals("59" to "poi ○ h84", far.minutes to far.next)
        val clock = texts(row(84 to false), DensityMode.STANDARD)
        assertEquals(listOf("h84", null, "○ Orario"), listOf(clock.minutes, clock.unit, clock.status))
    }

    @Test
    fun aRowThatLostItsArrivals_saysNothing() = assertNull(stopRowTexts(row(), now, DensityMode.WIDE) { "" })
}
