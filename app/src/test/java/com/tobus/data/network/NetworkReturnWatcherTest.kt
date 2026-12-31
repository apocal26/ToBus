package com.tobus.data.network

import androidx.test.core.app.ApplicationProvider
import com.tobus.data.realtime.mato.MatoEndpointHealth
import com.tobus.data.remote.NetworkReturnWatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NetworkReturnWatcherTest {
    private var returns = 0
    private val watcher = NetworkReturnWatcher(ApplicationProvider.getApplicationContext()) { returns++ }

    @After
    fun tearDown() = MatoEndpointHealth.reset()

    @Test
    fun `a network already there or changed without a gap is not a return`() {
        watcher.networkAvailable()
        watcher.networkAvailable()
        assertEquals(0, returns)
    }

    @Test
    fun `coming back after a loss is told once`() {
        watcher.networkLost()
        watcher.networkAvailable()
        watcher.networkAvailable()
        assertEquals(1, returns)
        watcher.networkLost()
        watcher.networkAvailable()
        assertEquals(2, returns)
    }

    @Test
    fun `only the pause given for being offline ends when the network is back`() {
        val now = 1_798_233_000_000L
        MatoEndpointHealth.stopBoardsDownUntilMillis.set(now + 12_000L)
        MatoEndpointHealth.forgetOfflinePause(now)
        assertEquals(0L, MatoEndpointHealth.stopBoardsDownUntilMillis.get())

        val serverPause = now + 3L * 60_000L
        MatoEndpointHealth.stopBoardsDownUntilMillis.set(serverPause)
        MatoEndpointHealth.forgetOfflinePause(now)
        assertEquals(serverPause, MatoEndpointHealth.stopBoardsDownUntilMillis.get())
    }
}
