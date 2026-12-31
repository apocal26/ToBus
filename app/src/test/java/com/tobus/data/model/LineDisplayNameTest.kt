package com.tobus.data.model

import com.tobus.core.lineDisplayName
import com.tobus.core.lineNameContains
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineDisplayNameTest {
    @Test
    fun starLinesAreWrittenInFull() {
        assertEquals("STAR 1", lineDisplayName("ST1"))
        assertEquals("STAR 2", lineDisplayName("ST2"))
        assertEquals("STAR 1", lineDisplayName("STAR1"))
        for (code in listOf("4", "10N", "16CD", "BLU", "B1", "B", "METRO", "SF2", "ST10", "", "—")) assertEquals(code, lineDisplayName(code))
    }

    /** Every line of GTT's timetable of 29/12/2026 whose code ends in B, with the name GTT gives it (route_short_name). */
    @Test
    fun barrateAreWrittenAsOnTheBusAndAtTheStop() {
        val names = "13+ 17/ 45/ 58/ 59/ 5/ 63/ 68+ 72/ 79/ 86/ 89/ 93/ 95/".split(" ")
        for (name in names) {
            val code = GtfsRtProtobufParser.normalizeGttLineCode(name)
            assertEquals(name, lineDisplayName(code))
            assertEquals("the name leads back to the same line", code, GtfsRtProtobufParser.normalizeGttLineCode(lineDisplayName(code)))
        }
    }

    @Test
    fun searchFindsTheLineByCodeAndByVisibleName() {
        for (query in listOf("st1", "star 1", "STAR1", "star")) assertTrue(query, lineNameContains("ST1", query))
        assertFalse(lineNameContains("ST1", "star 2"))
        assertFalse(lineNameContains("ST1", "11"))
        assertTrue(lineNameContains("58B", "58"))
    }
}
