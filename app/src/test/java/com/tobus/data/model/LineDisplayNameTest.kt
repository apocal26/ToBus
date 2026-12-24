package com.tobus.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineDisplayNameTest {
    @Test
    fun onlyTheTwoStarLinesGetALongerName() {
        assertEquals("STAR 1", lineDisplayName("ST1"))
        assertEquals("STAR 2", lineDisplayName("ST2"))
        assertEquals("STAR 1", lineDisplayName("STAR1"))
        for (code in listOf("4", "58B", "13B", "10N", "METRO", "SF2", "ST10", "", "—")) assertEquals(code, lineDisplayName(code))
    }

    @Test
    fun searchFindsTheLineByCodeAndByVisibleName() {
        for (query in listOf("st1", "star 1", "STAR1", "star")) assertTrue(query, lineNameContains("ST1", query))
        assertFalse(lineNameContains("ST1", "star 2"))
        assertFalse(lineNameContains("ST1", "11"))
        assertTrue(lineNameContains("58B", "58"))
    }
}
