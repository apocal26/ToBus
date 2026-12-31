package com.tobus

import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.mergeStopSequences
import com.tobus.data.timetable.GtfsStaticRouteExtractor
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The alert editor offers the stops of every path of the line, not only today's. Line 10, shortened: on 25/12/2026 it
 * ends at Statuto, on weekdays at Settembrini, which could not be chosen for a Mon-Fri alert.
 */
class AlertStopsOfEveryPathTest {

    private fun stops(vararg ids: String) = ids.map { TransitStop(it, it, it, 45.0, 7.6, 0) }
    private fun merged(vararg paths: List<TransitStop>) = mergeStopSequences(paths.toList()).map { it.stopId }

    @Test
    fun aVariantGoesWhereItLeavesTheMainPath() {
        assertEquals(listOf("a", "b", "x", "y", "c", "d"), merged(stops("a", "b", "c", "d"), stops("b", "x", "y", "c")))
        assertEquals(listOf("a", "b", "c", "d"), merged(stops("a", "b"), stops("b", "c", "d")))
        assertEquals(listOf("y", "z", "a", "b"), merged(stops("a", "b"), stops("y", "z", "a")))
    }

    @Test
    fun aStopCalledAtTwiceOrWrittenByMatoIsListedOnce() {
        assertEquals(listOf("a", "b", "c"), merged(stops("a", "b", "a", "c")))
        assertEquals(listOf("gtt:1", "2"), merged(stops("gtt:1"), stops("1", "2")))
        assertEquals(emptyList<String>(), merged(emptyList(), emptyList()))
    }

    @Test
    fun everyPathOfTheLineIsReadAndNoOtherLine() {
        val zip = File.createTempFile("gtfs", ".zip").apply { deleteOnExit() }
        ZipOutputStream(zip.outputStream()).use { out ->
            fun file(name: String, text: String) {
                out.putNextEntry(ZipEntry(name))
                out.write(text.trimIndent().toByteArray())
            }
            file("routes.txt", "route_id,route_short_name\n10U,10\n10N,10N")
            file(
                "trips.txt",
                """
                route_id,service_id,trip_id,direction_id,shape_id
                10U,festivo,F1,1,S1
                10U,feriale,W1,1,S2
                10U,feriale,W2,1,S2
                10U,feriale,R1,0,S3
                10N,feriale,N1,1,S9
                """,
            )
            file(
                "stop_times.txt",
                """
                trip_id,arrival_time,departure_time,stop_id,stop_sequence
                F1,08:00:00,08:00:00,1,1
                F1,08:05:00,08:05:00,951,2
                W1,08:00:00,08:00:00,1,1
                W1,08:05:00,08:05:00,820,2
                W1,08:06:00,08:06:00,822,3
                R1,08:00:00,08:00:00,823,1
                N1,08:00:00,08:00:00,777,1
                """,
            )
            file(
                "stops.txt",
                "stop_id,stop_code,stop_name,stop_lat,stop_lon\n" +
                    listOf(1, 951, 820, 822, 823, 777).joinToString("\n") { "$it,$it,Fermata $it,45.05,7.65" },
            )
        }
        val byDirection = GtfsStaticRouteExtractor.extractLineStopsByDirection(zip, "10")
        assertEquals(listOf("823"), byDirection[0]?.map { it.stopId })
        assertEquals(setOf("1", "820", "822", "951"), byDirection[1]?.map { it.stopId }?.toSet())
        assertEquals("1", byDirection[1]?.first()?.stopId)
    }
}
