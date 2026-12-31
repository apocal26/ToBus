package com.tobus

import com.tobus.data.timetable.GtfsLineScanner
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.extractScheduledArrivalsFromZip
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.extractStopDaySchedule
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.stopDayKey
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch.upcomingArrivals
import java.io.File
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The timetable of a stop with no live data: the file is read once, then every refresh only moves the window. */
class StopDayScheduleTest {

    private fun at(day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.of("Europe/Rome")).toInstant().toEpochMilli()

    /** Same columns, quotes and order (by stop) as GTT's file. MON runs on 28/12/2026, TUE on the 29th. */
    private fun gttLikeZip(): File = File.createTempFile("stop_day", ".zip").apply {
        deleteOnExit()
        val tables = mapOf(
            "routes.txt" to "\"route_id\",\"route_short_name\"\n\"12U\",\"12\"\n",
            "trips.txt" to "\"route_id\",\"service_id\",\"trip_id\",\"trip_headsign\"\n" +
                "\"12U\",\"MON\",\"a\",\"ALLAMANO, CORSO\"\n\"12U\",\"MON\",\"b\",\"ALLAMANO, CORSO\"\n" +
                "\"12U\",\"MON\",\"ends\",\"SANTA RITA\"\n\"12U\",\"MON\",\"night\",\"ALLAMANO, CORSO\"\n" +
                "\"12U\",\"TUE\",\"tomorrow\",\"ALLAMANO, CORSO\"\n",
            "calendar_dates.txt" to "\"service_id\",\"date\",\"exception_type\"\n\"MON\",\"20261228\",\"1\"\n\"TUE\",\"20261229\",\"1\"\n",
            "stop_times.txt" to "\"trip_id\",\"arrival_time\",\"departure_time\",\"stop_id\",\"stop_sequence\",\"pickup_type\"\n" +
                "\"a\",\"10:05:00\",\"10:05:00\",\"9\",\"1\",\"0\"\n\"b\",\"10:55:00\",\"10:55:00\",\"9\",\"1\",\"0\"\n" +
                "\"ends\",\"10:07:00\",\"10:07:00\",\"9\",\"2\",\"0\"\n\"night\",\"24:20:00\",\"24:20:00\",\"9\",\"1\",\"0\"\n" +
                "\"tomorrow\",\"10:06:00\",\"10:06:00\",\"9\",\"1\",\"0\"\n\"ends\",\"09:50:00\",\"09:50:00\",\"99\",\"1\",\"0\"\n" +
                "\"a\",\"10:09:00\",\"10:09:00\",\"99\",\"2\",\"0\"\n",
        )
        ZipOutputStream(outputStream()).use { zip ->
            tables.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test
    fun oneReadingServesTheWholeDay() {
        val zip = gttLikeZip()
        val morning = extractStopDaySchedule(zip, "9", at(28, 10, 0))

        fun trips(now: Long) = upcomingArrivals(morning, "12", now).map { it.tripId }
        // Not the one that ends here, nor tomorrow's
        assertEquals(listOf("a"), trips(at(28, 10, 0)))
        assertEquals(listOf("b"), trips(at(28, 10, 20)))
        assertEquals(emptyList<String>(), trips(at(28, 11, 0)))
        assertEquals("ALLAMANO, CORSO", upcomingArrivals(morning, "12", at(28, 10, 0)).single().headsign)
        for (minute in 0..59 step 7) {
            val now = at(28, 10, minute)
            assertEquals(extractScheduledArrivalsFromZip(zip, "9", "12", now), upcomingArrivals(morning, "12", now))
        }
    }

    /** What was read before midnight, or before 4, no longer holds after: another key, so another reading. */
    @Test
    fun midnightAndTheEndOfTheNightAskForAnotherReading() {
        val zip = gttLikeZip()
        assertNotEquals(stopDayKey(at(28, 23, 59)), stopDayKey(at(29, 0, 1)))
        assertNotEquals(stopDayKey(at(29, 3, 59)), stopDayKey(at(29, 4, 0)))
        assertEquals(stopDayKey(at(28, 4, 0)), stopDayKey(at(28, 23, 59)))
        val justAfterMidnight = extractScheduledArrivalsFromZip(zip, "9", "12", at(29, 0, 5)).single()
        assertEquals("night" to at(29, 0, 20) / 1000, justAfterMidnight.tripId to justAfterMidnight.arrivalEpochSeconds)
    }

    @Test
    fun theScannerNeverLosesALine() {
        val long = "x".repeat(300_000) // longer than its buffer
        val text = "id,name\r\n1,\"a, b\"\r\n\n\"2\",\"tram, bus\",9\n3,$long\n 2 ,è\n4,last"
        // One byte at a time as well: every line gets split between two reads
        val slow = object : InputStream() {
            val bytes = text.toByteArray().inputStream()
            override fun read() = bytes.read()
            override fun read(b: ByteArray, off: Int, len: Int) = bytes.read(b, off, minOf(len, 1))
        }
        for (stream in listOf(text.toByteArray().inputStream(), slow)) {
            val lines = ArrayList<String>()
            GtfsLineScanner.scan(stream, onHeader = { assertEquals("id,name", it); { _, _, _ -> true } }, onLine = { lines += it })
            assertEquals(listOf("1,\"a, b\"", "\"2\",\"tram, bus\",9", "3,$long", " 2 ,è", "4,last"), lines)
        }
        fun chosen(column: Int, value: String) = ArrayList<String>().also { lines ->
            GtfsLineScanner.scan(
                text.toByteArray().inputStream(),
                onHeader = { GtfsLineScanner.withFieldAmong(column, setOf(value)) },
                onLine = { lines += it },
            )
        }
        assertEquals(listOf("\"2\",\"tram, bus\",9", " 2 ,è"), chosen(0, "2"))
        assertEquals(listOf("1,\"a, b\""), chosen(1, "a, b"))
        assertEquals(listOf("\"2\",\"tram, bus\",9"), chosen(2, "9"))
    }
}
