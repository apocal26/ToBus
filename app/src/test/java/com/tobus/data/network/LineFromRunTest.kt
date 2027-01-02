package com.tobus.data.network

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttLineFromRun
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * GTT's own answers of 02/01/2027, 09:36, cut to three buses. All three positions say "72", but 1381 and 1352 are on runs of
 * the 72/ (and went on to drive its road); only 1387 is a 72.
 */
class LineFromRunTest {

    private val now = READ_AT * 1000L
    private val positions = GtfsRtProtobufParser.parseFeedMessage(decode(POSITIONS), fetchedAtMillis = now).allVehicles
    private val runs = GtfsRtProtobufParser.parseTripUpdates(decode(TRIP_UPDATES))

    /** From the timetable of that day: runs of the 72/ with their direction. */
    private val timetable = mapOf("72B" to mapOf("28706813U" to 1, "28706821U" to 0))

    private fun decode(text: String) = Base64.getDecoder().decode(text)

    private fun corrected(vehicles: List<BusVehicle> = positions, nowMillis: Long = now) =
        GttLineFromRun.correct(vehicles, runs, nowMillis, timetable::get)

    private fun List<BusVehicle>.lines() = associate { it.label to it.lineCode }

    @Test
    fun busesOnARunOfThe72BarredGetTheirLineBack() {
        assertEquals("What GTT sends", mapOf("1387" to "72", "1381" to "72", "1352" to "72"), positions.lines())
        val out = corrected()
        assertEquals(mapOf("1387" to "72", "1381" to "72B", "1352" to "72B"), out.lines())
        val bus = out.single { it.label == "1381" }
        assertEquals("The run is known, so its direction too", 1, bus.directionId)
        assertEquals("72BU", bus.rawRouteId)
        assertEquals("The position is not touched", positions.single { it.label == "1381" }.latitude, bus.latitude, 0.0)
    }

    @Test
    fun aRunStillToDepartDoesNotCount() {
        val before = now - 40 * 60_000L // 08:56: 1381 leaves at 09:23, 1352 at 09:07
        assertEquals(setOf("72"), corrected(nowMillis = before).map { it.lineCode }.toSet())
    }

    @Test
    fun withTheRunsOfBothLinesTheLastDepartedOneWins() {
        // 1395 drove both lines on that day: after a 72/ it went out as a 72
        val finished = runs.single { it.vehicleId == "1381" }
        val next = runs.single { it.vehicleId == "1387" }.copy(vehicleId = "1381", startEpochSeconds = finished.startEpochSeconds!! + 600)
        val out = GttLineFromRun.correct(positions, listOf(next, finished), now, timetable::get)
        assertEquals("72", out.single { it.label == "1381" }.lineCode)
    }

    @Test
    fun withoutProofNothingChanges() {
        assertSame("no runs from GTT", positions, GttLineFromRun.correct(positions, emptyList(), now, timetable::get))
        assertSame("timetable not read yet", positions, GttLineFromRun.correct(positions, runs, now) { null })
        assertEquals("answer older than ten minutes", setOf("72"), corrected(nowMillis = now + 15 * 60_000L).map { it.lineCode }.toSet())
    }

    @Test
    fun theOtherLinesAreLeftAlone() {
        // On 59 and 59/ the same contradiction was not proved: the only run that tells them apart followed the 59
        val as59 = positions.map { it.copy(lineCode = "59", rawRouteId = "59U") }
        val out = GttLineFromRun.correct(as59, runs, now) { mapOf("28706813U" to 1, "28706821U" to 0) }
        assertEquals(setOf("59"), out.map { it.lineCode }.toSet())
    }

    private companion object {
        const val READ_AT = 1798878984L
        const val TRIP_UPDATES =
            "Cg0KAzIuMBAAGInu4tkGEsQBCgkyODcwNjgxM1UatgEKIQoJMjg3MDY4MTNVEggwOToyMzowMBoIMjAyNzAxMDIgABIICA0SAgggKAASCAgOEg" +
                "IICygAEhEIDxILCP3//////////wEoABIRCBASCwiS//////////8BKAASEQgREgsI9f7/////////ASgAEhEIEhILCOf+/////////wEoABIR" +
                "CBMSCwi9/v////////8BKAAaGAoFMTM4MVUSBDEzODEaB0ZZNzIxSFYgAiCB7uLZBhLDAQoJMjg3MDY3ODNVGrUBCiEKCTI4NzA2NzgzVRIIMD" +
                "k6MjI6MDAaCDIwMjcwMTAyIAASEQgJEgsIpP7/////////ASgAEhEIChILCPr9/////////wEoABIRCAsSCwjt/f////////8BKAASEQgMEgsI" +
                "wP3/////////ASgAEhEIDRILCIb9/////////wEoABIRCA4SCwjR/P////////8BKAAaGAoFMTM4N1USBDEzODcaB0dDNjU1SFogAiCm7OLZBh" +
                "LpAQoJMjg3MDY4MjFVGtsBCiEKCTI4NzA2ODIxVRIIMDk6MDc6MDAaCDIwMjcwMTAyIAASEQgSEgsIzf3/////////ASgAEhEIExILCLT9////" +
                "/////wEoABIRCBQSCwjP/f////////8BKAASEQgVEgsI+f3/////////ASgAEhEIFhILCMf9/////////wEoABIRCBcSCwis/f////////8BKA" +
                "ASEQgYEgsIjv3/////////ASgAEhEIGRILCOL8/////////wEoABoYCgUxMzUyVRIEMTM1MhoHRlcwNjZTSiACIP7r4tkG"
        const val POSITIONS =
            "Cg0KAzIuMBAAGInu4tkGEjcKBDEzODciLwoHIAAqAzcyVRIPDaFhNEIVDkr1QB0AAIdDKPrt4tkGQg0KBTEzODdVEgQxMzg3EjcKBDEzODEiLw" +
                "oHIAAqAzcyVRIPDVlrNEIVrKj0QB0AABxDKPzt4tkGQg0KBTEzODFVEgQxMzgxEjcKBDEzNTIiLwoHIAAqAzcyVRIPDYBuNEIVYab0QB0AADRD" +
                "KPbt4tkGQg0KBTEzNTJVEgQxMzUy"
    }
}
