package com.tobus.ui.screens

import com.tobus.ui.servicealerts.titleNamesEveryLine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lines are repeated under a notice only if its title does not say them. Titles of 31/12/2026. */
class AlertTitleLinesTest {

    @Test
    fun aTitleThatSaysThemAll() {
        assertTrue(titleNamesEveryLine("Intensificazione linee 4 e 10", listOf("4", "10")))
        assertTrue(titleNamesEveryLine("Linea 35 capolinea spostato", listOf("35")))
    }

    @Test
    fun aTitleThatLeavesSomeOut() {
        assertFalse(titleNamesEveryLine("Linea 35 deviata", listOf("35", "5")))
        assertFalse(titleNamesEveryLine("Linea 68+ deviata", listOf("68")))
        assertFalse(titleNamesEveryLine("Chiusura via Artom", listOf("35")))
    }
}
