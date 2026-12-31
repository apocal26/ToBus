package com.tobus.data.network

import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

/** The calendar of the day is remembered between two lines: never past midnight, never past a new timetable. */
class ServicesOfDayTest {

    private fun writeTimetable(file: File, servicesByDate: Map<String, String>) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            entry(
                "calendar_dates.txt",
                "service_id,date,exception_type\n" + servicesByDate.entries.joinToString("\n") { "${it.value},${it.key},1" } + "\n",
            )
            entry("routes.txt", "route_id,route_short_name,route_long_name\n55U,55,Linea 55\n")
            entry("trips.txt", "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n55U,A,t1,Uno,0,SA\n55U,B,t2,Due,0,SB\n")
            entry(
                "shapes.txt",
                "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence\n" +
                    "SA,45.01,7.61,1\nSA,45.02,7.62,2\nSB,45.03,7.63,1\nSB,45.04,7.64,2\n",
            )
        }
    }

    private fun pathOn(file: File, day: Int): String {
        val noon = LocalDate.of(2026, 12, day).atTime(12, 0).atZone(ZoneId.of("Europe/Rome")).toInstant().toEpochMilli()
        return GttStaticRouteStore.extractPatternsFromZip(file, "55", noon).single().id
    }

    @Test
    fun `another day or a new timetable is read again`() {
        val file = File.createTempFile("services", ".zip")
        try {
            writeTimetable(file, mapOf("20261230" to "A", "20261231" to "B"))
            assertEquals("gtfs_SA", pathOn(file, 30))
            assertEquals("gtfs_SA", pathOn(file, 30))
            assertEquals("gtfs_SB", pathOn(file, 31))

            val before = file.lastModified()
            writeTimetable(file, mapOf("20261230" to "B", "20261231" to "A"))
            file.setLastModified(before + 60_000L)
            assertEquals("gtfs_SA", pathOn(file, 31))
        } finally {
            file.delete()
        }
    }
}
