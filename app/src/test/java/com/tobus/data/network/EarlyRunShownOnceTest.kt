package com.tobus.data.network

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A bus running well ahead of its timetable must appear once, as live, and not again as an estimate a few minutes
 * later. All boards are real GTT answers of 24 and 25 December 2026, reduced to the times.
 */
class EarlyRunShownOnceTest {
    private val rome = ZoneId.of("Europe/Rome")

    /** What the rider sees for one line: "HH:mm" for live rows, "~HH:mm" for timetable rows. */
    private fun shown(now: String, live: List<String>, timetable: List<String>): List<String> {
        fun json(times: List<String>) = times.joinToString(",", "[", "]") { "\"$it\"" }
        val board = """[{"Linea":"56","Direzione":"X","PassaggiRT":${json(live)},"PassaggiPR":${json(timetable)}}]"""
        val nowMillis = LocalDateTime.parse(now).atZone(rome).toInstant().toEpochMilli()
        val rows = GttStopArrivalsParser.deduplicateArrivals(GttStopArrivalsParser.parseGttPalinaJson(board, nowMillis))
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(rome)
        return rows.sortedBy { it.arrivalEpochSeconds }.map {
            (if (it.isRealtime) "" else "~") + clock.format(java.time.Instant.ofEpochSecond(it.arrivalEpochSeconds))
        }
    }

    @Test
    fun `a bus nine minutes early is not listed again at its timetable minute`() {
        // Stop 476, line 56: 00:27 is the run predicted at 00:18; 01:01 is beyond the 50 minutes the app looks ahead.
        assertEquals(listOf("00:18"), shown("2026-12-25T00:05:34", listOf("00:18"), listOf("00:27", "01:01")))
    }

    @Test
    fun `each early bus takes its own run`() {
        // Stop 476, line 15.
        assertEquals(
            listOf("00:10", "00:29"),
            shown("2026-12-25T00:05:34", listOf("00:10", "00:29"), listOf("00:12", "00:39")),
        )
    }

    @Test
    fun `a late bus belongs to the run already gone, the next run stays`() {
        // Stop 249, line 11: the 15:23 bus is the 15:16 run; without it, 15:34 would look like its timetable minute.
        assertEquals(
            listOf("15:23", "~15:34", "15:49", "~16:08"),
            shown("2026-12-24T15:19:00", listOf("15:23", "15:49"), listOf("15:16", "15:34", "15:52", "16:08")),
        )
    }

    @Test
    fun `a very late bus does not hide the next run`() {
        // Stop 1946, line 61: 15:44 is 11 minutes after the 15:33 run and 13 before the 15:57 one. Nobody can tell
        // which one it is, so both stay: a repeated estimate is better than a bus that is not listed.
        assertEquals(
            listOf("~15:33", "15:44", "~15:57"),
            shown("2026-12-24T15:23:00", listOf("15:44"), listOf("15:33", "15:57", "16:21")),
        )
        // Same delay as above, but the bus is nearer to the next run: on the recorded boards it was always that one.
        assertEquals(
            listOf("~22:38", "22:58", "23:28"),
            shown("2026-12-24T22:38:00", listOf("22:58", "23:28"), listOf("22:38", "23:08")),
        )
    }

    @Test
    fun `an extra bus does not hide a run that has its own vehicle`() {
        // Stop 3210, line 55: three buses for the first three runs; the 15:42 run got its own bus (15:44) later on.
        val rows = shown(
            "2026-12-24T14:55:00",
            listOf("14:56", "15:10", "15:15", "15:29"),
            listOf("14:57", "15:12", "15:27", "15:42"),
        )
        assertEquals(listOf("14:56", "15:10", "15:15", "15:29", "~15:42"), rows)
    }

    @Test
    fun `with close runs the next one stays, it is often another bus`() {
        // Stop 247, line 4, a run every 8-9 minutes: ten minutes later buses were predicted for both hidden slots.
        val rows = shown("2026-12-24T14:55:00", listOf("14:56", "15:05"), listOf("14:56", "15:05", "15:13", "15:22"))
        assertEquals(listOf("14:56", "15:05", "~15:13", "~15:22"), rows)
    }

    @Test
    fun `a star-suffixed live passage in Passaggi suppresses its timetable run regardless of order`() {
        val boardEarly = """[{"Linea":"56","Direzione":"X","PassaggiRT":[],"Passaggi":["00:18*","00:27","01:01"]}]"""
        val nowEarly = LocalDateTime.parse("2026-12-25T00:05:34").atZone(rome).toInstant().toEpochMilli()
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(rome)
        val rowsEarly = GttStopArrivalsParser.parseGttPalinaJson(boardEarly, nowEarly)
            .sortedBy { it.arrivalEpochSeconds }
            .map { (if (it.isRealtime) "" else "~") + clock.format(java.time.Instant.ofEpochSecond(it.arrivalEpochSeconds)) }
        assertEquals(listOf("00:18"), rowsEarly)

        val boardUnordered = """[{"Linea":"56","Direzione":"X","PassaggiRT":[],"Passaggi":["15:30","15:31*"]}]"""
        val nowUnordered = LocalDateTime.parse("2026-12-24T15:20:00").atZone(rome).toInstant().toEpochMilli()
        val rowsUnordered = GttStopArrivalsParser.parseGttPalinaJson(boardUnordered, nowUnordered)
            .sortedBy { it.arrivalEpochSeconds }
            .map { (if (it.isRealtime) "" else "~") + clock.format(java.time.Instant.ofEpochSecond(it.arrivalEpochSeconds)) }
        assertEquals(listOf("15:31"), rowsUnordered)
    }
}
