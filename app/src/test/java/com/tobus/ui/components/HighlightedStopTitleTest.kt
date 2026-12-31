package com.tobus.ui.components

import androidx.compose.ui.graphics.Color
import com.tobus.ui.stopsearch.buildHighlightedStopTitle
import org.junit.Assert.assertEquals
import org.junit.Test

/** The letters that matched light up as the search found them, accents and apostrophes included. */
class HighlightedStopTitleTest {

    private fun lit(title: String, vararg tokens: String) =
        buildHighlightedStopTitle(title, tokens.toList(), Color.Red).spanStyles.map { title.substring(it.start, it.end) }

    @Test
    fun lightsUpTheRightLetters() {
        assertEquals(listOf("Ciri\u00E8"), lit("Ciri\u00E8", "cirie"))
        assertEquals(listOf("D'Azeglio"), lit("D'Azeglio Cap", "d\u2019azeglio"))
        assertEquals(listOf("Libert\u00E0"), lit("Martiri della Libert\u00E0", "liberta'"))
        assertEquals(listOf("Porta", "Nuova"), lit("Porta Nuova", "porta", "nuova"))
        assertEquals(emptyList<String>(), lit("Ciri\u00E8", "'", "zz"))
    }
}
