package com.tobus

import com.tobus.ui.screens.Signal
import com.tobus.ui.screens.isDataBack
import com.tobus.ui.screens.signalOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalLightTest {
    @Test
    fun `green only after a new reading`() {
        assertTrue(isDataBack(errorMessage = null, updatedDuringError = 1_000L, lastUpdatedMillis = 2_000L))
        assertTrue("first reading after an offline start", isDataBack(null, updatedDuringError = null, lastUpdatedMillis = 2_000L))
    }

    @Test
    fun `another line chosen while offline does not say the data are back`() {
        assertFalse(isDataBack(errorMessage = null, updatedDuringError = 1_000L, lastUpdatedMillis = 1_000L))
        assertFalse(isDataBack(errorMessage = null, updatedDuringError = 1_000L, lastUpdatedMillis = null))
        assertFalse(isDataBack(errorMessage = "Dati non raggiungibili", updatedDuringError = 1_000L, lastUpdatedMillis = 2_000L))
    }

    @Test
    fun `amber while asking again`() {
        assertEquals(Signal.WAITING, signalOf(isBack = false, isRetrying = true))
        assertEquals(Signal.STOPPED, signalOf(isBack = false, isRetrying = false))
        assertEquals(Signal.GO, signalOf(isBack = true, isRetrying = true))
    }
}
