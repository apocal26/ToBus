package com.tobus.ui.onboarding

import com.tobus.ui.glass.letsWindowFillScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Seen on a Huawei with Android 8 (01/01/2027): no ticket in the introduction, light strips above and below the windows. */
class TicketOnOldPhonesTest {
    @Test
    fun notchesAreCutByHandBeforeAndroid10() {
        assertFalse(canCutNotches(26))
        assertFalse(canCutNotches(28))
        assertTrue(canCutNotches(29))
    }

    @Test
    fun onlyFromAndroid15ComposeKnowsTheWholeScreen() {
        assertTrue(letsWindowFillScreen(26))
        assertTrue(letsWindowFillScreen(34))
        assertFalse(letsWindowFillScreen(35))
    }
}
