package com.tobus.data.network

import com.tobus.core.lineNameContains
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.mato.MatoMqttCodec
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GTT gives four lines two names in the same GTFS (rows of 24/12/2026): the live feeds use the route_id, timetables and
 * MaTO the short name. The stop search kept the second, so opening stop 1949 from there selected a line "STAR2" that
 * no vehicle has, and the map stayed empty.
 */
class LineWithTwoNamesTest {
    private val names = listOf("13BU" to "13+", "68BU" to "68+", "ST1U" to "STAR 1", "ST2U" to "STAR 2")

    @Test
    fun liveFeedAndTimetableNamesAreTheSameLine() {
        for ((routeId, shortName) in names) {
            assertEquals(
                GtfsRtProtobufParser.normalizeGttLineCode(routeId),
                GtfsRtProtobufParser.normalizeGttLineCode(shortName),
            )
        }
    }

    @Test
    fun matoIsStillAskedWithTheNameItKnows() {
        for ((routeId, shortName) in names) {
            assertTrue(routeId, shortName in GtfsRtProtobufParser.alternateFeedQueryCodes(routeId))
        }
        // In MQTT "+" may only be a whole level ("/13B/+"): "/13+U" is invalid and the broker may drop the connection.
        for (line in listOf("13+", "68B")) {
            assertTrue(MatoMqttCodec.buildLineSubscriptionGroups(line).flatten().none { topic ->
                topic.split("/").any { "+" in it && it != "+" }
            })
        }
    }

    @Test
    fun line13PlusIsABusAsInTheGtfs() {
        for (code in listOf("13B", "13+", "13BU")) assertFalse(code, isTurinTramLine(code))
        assertTrue(isTurinTramLine("13"))
    }

    @Test
    fun stopSearchUsesTheLiveCodeAndUnderstandsTheNamesOnSigns() {
        val zip = File.createTempFile("two_names_", ".zip")
        try {
            ZipOutputStream(zip.outputStream()).use { out ->
                fun put(name: String, rows: List<String>) {
                    out.putNextEntry(ZipEntry(name))
                    out.write(rows.joinToString("\n").toByteArray())
                    out.closeEntry()
                }
                put("routes.txt", listOf("route_id,route_short_name", "13BU,13+", "68BU,68+", "ST2U,STAR 2", "17BU,17/"))
                put(
                    "trips.txt",
                    listOf("route_id,service_id,trip_id,trip_headsign,direction_id,shape_id") +
                        listOf("13BU", "68BU", "ST2U", "17BU").map { "$it,ALL,T$it,CENTRO,0,S$it" },
                )
                put(
                    "stop_times.txt",
                    listOf(
                        "trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type",
                        "T13BU,09:00:00,09:00:00,1,1,0",
                        "T68BU,09:00:00,09:00:00,2,1,0",
                        "TST2U,09:00:00,09:00:00,3,1,0",
                        "T17BU,09:00:00,09:00:00,4,1,0",
                    ),
                )
                put(
                    "stops.txt",
                    listOf("stop_id,stop_code,stop_name,stop_lat,stop_lon") +
                        (1..4).map { "$it,90$it,PIAZZA $it,45.06$it,7.67$it" },
                )
            }
            val index = GtfsStaticScheduleAndSearch.extractStopSearchIndexFromZip(zip)
            assertEquals(listOf("13B", "68B", "ST2", "17B"), index.sortedBy { it.stopId }.map { it.lines.single() })
            for ((query, stop) in listOf("13+" to "1", "68+" to "2", "star 2" to "3", "st2" to "3", "17/" to "4")) {
                val found = GtfsStaticScheduleAndSearch.searchStops(index, "piazza $query", preferredLine = "")
                assertEquals(query, listOf(stop), found.map { it.stopId })
            }
        } finally {
            zip.delete()
        }
    }

    @Test
    fun linePickersFindTheNameOnTheSign() {
        assertTrue(lineNameContains("13B", "13+"))
        assertTrue(lineNameContains("17B", "17/"))
        assertFalse(lineNameContains("13", "13+"))
    }
}
