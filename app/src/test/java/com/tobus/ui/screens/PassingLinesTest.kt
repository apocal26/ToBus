package com.tobus.ui.screens

import com.tobus.ui.map.LINE_SWIPE_SETTLE_MS
import com.tobus.ui.map.PassingLines
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 30/12/2026, Pixel 6: swiping quickly through the lines opened every one of them and ran out of graphics memory. */
@OptIn(ExperimentalCoroutinesApi::class)
class PassingLinesTest {
    private val opened = mutableListOf<String>()

    private fun TestScope.lines() = PassingLines(backgroundScope) { opened += it }.also { it.onSelected("4") }

    private fun TestScope.swipe(lines: PassingLines, line: String, dragMillis: Long = 90, pauseMillis: Long = 0) {
        lines.hold()
        advanceTimeBy(dragMillis)
        lines.swipeTo(line)
        advanceTimeBy(pauseMillis)
    }

    @Test
    fun singleSwipe_opensAtOnce() = runTest {
        val lines = lines()
        swipe(lines, "10")
        assertEquals(listOf("10"), opened)
        assertNull(lines.passing)
    }

    @Test
    fun quickSwipes_openOnlyTheFirstAndTheLast() = runTest {
        val lines = lines()
        for (n in 1..30) {
            swipe(lines, "L$n", dragMillis = 200, pauseMillis = 150)
            if (n > 1) assertEquals("the pill follows the finger", "L$n", lines.passing)
        }
        assertEquals(listOf("L1"), opened)
        advanceTimeBy(LINE_SWIPE_SETTLE_MS)
        assertEquals(listOf("L1", "L30"), opened)
        assertNull(lines.passing)
    }

    @Test
    fun slowSwipes_openEveryLineAtOnce() = runTest {
        val lines = lines()
        for (n in 1..4) {
            swipe(lines, "L$n", pauseMillis = 1_000)
            assertEquals("L$n", opened.last())
        }
        assertEquals(4, opened.size)
    }

    @Test
    fun aLongDrag_neverOpensTheLineUnderTheFinger() = runTest {
        val lines = lines()
        swipe(lines, "10")
        swipe(lines, "13")
        lines.hold()
        advanceTimeBy(5_000)
        assertEquals(listOf("10"), opened)
        lines.release()
        advanceTimeBy(LINE_SWIPE_SETTLE_MS + 1)
        assertEquals(listOf("10", "13"), opened)
    }

    @Test
    fun backToTheOpenLine_opensNothingElse() = runTest {
        val lines = lines()
        swipe(lines, "10")
        swipe(lines, "13")
        swipe(lines, "10")
        assertNull(lines.passing)
        advanceTimeBy(2_000)
        assertEquals(listOf("10"), opened)
    }

    @Test
    fun leavingOrChoosingElsewhere_keepsTheRightLine() = runTest {
        val lines = lines()
        swipe(lines, "10")
        swipe(lines, "13")
        lines.flush()
        assertEquals(listOf("10", "13"), opened)

        swipe(lines, "15")
        lines.onSelected("55")
        advanceTimeBy(2_000)
        assertEquals("a line picked from the list wins", listOf("10", "13"), opened)
    }
}
