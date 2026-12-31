package com.tobus.data.model

import com.tobus.core.LineCategory
import com.tobus.core.lineCategory
import org.junit.Assert.assertEquals
import org.junit.Test

/** The codes are real: the 215 lines of the GTT timetable of 29/12/2026, as the app writes them. */
class LineCategoryTest {

    private fun assertAll(expected: LineCategory, vararg codes: String) {
        for (code in codes) assertEquals(code, expected, lineCategory(code))
    }

    @Test
    fun `every kind of line goes in its own section`() {
        assertAll(LineCategory.METRO, "METRO")
        assertAll(LineCategory.TRAM, "3", "4", "9", "10", "13", "15", "16CS", "16CD")
        assertAll(LineCategory.NIGHT, "N4", "N04", "N8", "N10", "S4", "S5", "S18", "W1", "W15", "W60", "E68")
        assertAll(LineCategory.SUBURBAN, "1068", "1511", "2009", "3432", "3990", "4108", "5322")
    }

    @Test
    fun `names that only look like night or suburban lines are buses`() {
        assertAll(LineCategory.BUS, "SE1", "SE2", "ST1", "ST2", "VE1", "VEX", "SPX", "CP1", "LS1", "OB1", "RV2", "E", "N")
        // Buses that carry the number of a tram, and the bus that replaces the metro
        assertAll(LineCategory.BUS, "10N", "13B", "1N", "1S", "38S", "M1S")
        assertAll(LineCategory.BUS, "2", "74", "102", "159", "68B")
    }
}
