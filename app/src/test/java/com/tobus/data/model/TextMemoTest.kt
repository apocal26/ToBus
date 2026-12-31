package com.tobus.data.model

import com.tobus.core.TextMemo
import com.tobus.data.model.servicealerts.AlertTimeRange
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TextMemoTest {

    @Test
    fun `a text is computed once and old entries are dropped`() {
        var runs = 0
        val memo = TextMemo(maxEntries = 2) { runs++; it.uppercase() }

        assertEquals("A", memo["a"])
        assertEquals("A", memo["a"])
        assertEquals(1, runs)

        memo["b"]
        memo["a"] // still in use: "b" is now the oldest
        memo["c"]
        assertEquals(2, memo.size)
        assertEquals(3, runs)
        assertEquals("A", memo["a"])
        assertEquals(3, runs)
        assertEquals("B", memo["b"])
        assertEquals(4, runs)
    }

    /** Reopening the dialog must reuse the notices cleaned at download, and give the very same list. */
    @Test
    fun `cleaning an already clean list keeps the same notices`() {
        val now = 1_798_128_000L
        val raw = listOf(
            notice("1", "Linea 35 - Deviazione", "Dal 21/12/2026 deviazione&nbsp;in via Nizza<br>sino a nuove comunicazioni", setOf("35", "4"), now),
            notice("2", "Linea 4 - Lavori", "Dal 23/12/2026 fermata soppressa in corso Unione Sovietica", setOf("4"), now),
        )
        val first = ServiceAlertOrganizer.cleanAndDeduplicate(raw, now)
        val second = ServiceAlertOrganizer.cleanAndDeduplicate(first, now)

        assertEquals(2, first.size)
        assertEquals(first, second)
        first.zip(second).forEach { (a, b) -> assertSame(a, b) }
        assertEquals(listOf("4", "35"), first.first { it.id == "1" }.affectedLines.toList())
        assertEquals(false, first.any { "<br>" in it.descriptionText || "&nbsp;" in it.descriptionText })
    }

    private fun notice(id: String, header: String, text: String, lines: Set<String>, now: Long) = ServiceAlertInfo(
        id = id,
        headerText = header,
        descriptionText = text,
        affectedLines = lines,
        activePeriods = listOf(AlertTimeRange(now - 86_400L, null)),
    )
}
