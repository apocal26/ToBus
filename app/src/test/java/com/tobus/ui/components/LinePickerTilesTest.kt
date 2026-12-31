package com.tobus.ui.components

import androidx.compose.ui.unit.dp
import com.tobus.core.AppLocale
import com.tobus.data.model.transit.LineSummary
import com.tobus.ui.linepicker.lineColumnCount
import com.tobus.ui.linepicker.lineSections
import com.tobus.ui.linepicker.lineTileRows
import com.tobus.ui.linepicker.lineTileUi
import com.tobus.ui.linepicker.runningLinesLabel
import com.tobus.ui.stopsearch.favoriteCardWidth
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LinePickerTilesTest {

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restoreLocale() = AppLocale.setTestLocaleOverride(null)

    private fun tiles(vararg codes: String) = codes.map { lineTileUi(LineSummary(it, setOf(it), 1), areCountsUnavailable = false) }

    @Test
    fun `sections come from the most known to the least and lose no line`() {
        val all = tiles("3432", "N10", "55", "METRO", "4", "STAR 1", "10")
        val sections = lineSections(all)
        assertEquals(listOf("Metro e tram", "Bus", "Notturne", "Extraurbane"), sections.map { it.title })
        assertEquals(listOf("METRO", "4", "10"), sections.first().tiles.map { it.lineCode })
        assertEquals(all.map { it.lineCode }.toSet(), sections.flatMap { it.tiles }.map { it.lineCode }.toSet())
    }

    @Test
    fun `a group without lines has no heading, and the first one is named after what is left`() {
        assertEquals(listOf("Tram"), lineSections(tiles("4", "10")).map { it.title })
        assertEquals(listOf("Metro", "Bus"), lineSections(tiles("METRO", "55")).map { it.title })
        assertTrue(lineSections(emptyList()).isEmpty())
    }

    @Test
    fun `buttons follow one another, full rows reach the edge and no line is lost`() {
        val lines = tiles("4", "10", "35N", "STAR 1", "5", "6", "7")
        val rows = lineTileRows("bus", lines, availableWidth = 200, gap = 10) { 20 + it.name.length * 10 }
        assertEquals(lines.map { it.lineCode }, rows.flatMap { it.tiles }.map { it.lineCode })
        for (row in rows) {
            val used = row.widths.sum() + 10 * (row.widths.size - 1)
            if (row === rows.last()) assertTrue(used <= 200) else assertEquals(200, used)
        }
        // A name wider than the screen takes a row of its own instead of overflowing
        assertEquals(listOf(200), lineTileRows("bus", tiles("STAR 1"), 200, 10) { 900 }.single().widths)
        assertTrue(lineTileRows("bus", emptyList(), 200, 10) { 50 }.isEmpty())
    }

    @Test
    fun `the heading says when the other running lines are above`() {
        assertEquals("altre 63 linee in servizio", runningLinesLabel(63, isRest = true))
        assertEquals("un'altra linea in servizio", runningLinesLabel(1, isRest = true))
        assertEquals("8 linee in servizio", runningLinesLabel(8, isRest = false))
        // None running, or nobody knows: no claim
        assertEquals(null, runningLinesLabel(0, isRest = false))
        assertEquals(null, runningLinesLabel(1, isRest = false, areCountsUnavailable = true))
    }

    @Test
    fun `columns shrink with large text and never disappear`() {
        assertEquals(5, lineColumnCount(347.dp, 8.dp, 58.dp, fontScale = 1f))
        assertTrue(lineColumnCount(347.dp, 8.dp, 58.dp, fontScale = 1.6f) in 3..4)
        assertEquals(2, lineColumnCount(120.dp, 8.dp, 58.dp, fontScale = 2f))
    }

    @Test
    fun `few favourite stops share the width, many keep the size of a card`() {
        assertEquals(347.dp, favoriteCardWidth(347.dp, cardCount = 1, scrollingWidth = 240.dp))
        assertEquals(240.dp, favoriteCardWidth(347.dp, cardCount = 2, scrollingWidth = 240.dp))
        assertEquals(230.dp, favoriteCardWidth(710.dp, cardCount = 3, scrollingWidth = 240.dp))
        assertEquals(240.dp, favoriteCardWidth(710.dp, cardCount = 6, scrollingWidth = 240.dp))
    }
}
