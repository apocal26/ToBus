package com.tobus.app

import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationPermissionResultTest {
    private val done = mutableListOf<String>()
    private val pending = AtomicReference<(() -> Unit)?>(null)

    private fun answer(granted: Boolean) = onNotificationPermissionResult(granted, pending) { done += "denied" }

    @Test
    fun allowedDoesWhatWasAskedOnce() {
        pending.set { done += "quick alert" }
        answer(granted = true)
        answer(granted = true)
        assertEquals(listOf("quick alert"), done)
    }

    @Test
    fun refusedForgetsIt() {
        pending.set { done += "quick alert" }
        answer(granted = false)
        assertEquals(listOf("denied"), done)
        assertNull(pending.get())
    }

    /** 02/01/2027: allowed after a rotation, the quick alert was lost and the favourite line notices came on instead. */
    @Test
    fun nothingPendingTurnsNothingOn() {
        answer(granted = true)
        assertEquals(emptyList<String>(), done)
    }
}
