package com.tobus

import androidx.lifecycle.Lifecycle
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.ui.map.maplibre.MapViewLifecycleController
import com.tobus.ui.map.maplibre.MapViewLifecycleDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MapViewLifecycleControllerTest {

    private class RecordingDelegate : MapViewLifecycleDelegate {
        val events = mutableListOf<String>()

        override fun onCreate() {
            events += "onCreate"
        }

        override fun onStart() {
            events += "onStart"
        }

        override fun onResume() {
            events += "onResume"
        }

        override fun onPause() {
            events += "onPause"
        }

        override fun onStop() {
            events += "onStop"
        }

        override fun onBeforeDestroy() {
            events += "onBeforeDestroy"
        }

        override fun onDestroy() {
            events += "onDestroy"
        }
    }

    @Test
    fun normalLifecycleFollowsStrictOrderAndUnwindsCleanly() {
        val delegate = RecordingDelegate()
        val resumedStates = mutableListOf<Boolean>()
        val controller = MapViewLifecycleController(delegate) { resumedStates += it }

        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.onLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        controller.onLifecycleEvent(Lifecycle.Event.ON_STOP)
        controller.onLifecycleEvent(Lifecycle.Event.ON_DESTROY)

        assertEquals(
            listOf("onCreate", "onStart", "onResume", "onPause", "onStop", "onBeforeDestroy", "onDestroy"),
            delegate.events,
        )
        assertEquals(listOf(true, false), resumedStates)
        assertTrue(controller.isDestroyed)
    }

    @Test
    fun rapidOpenAndCloseBeforeResumeNeverStartsOrResumes() {
        val delegate = RecordingDelegate()
        val controller = MapViewLifecycleController(delegate)

        controller.syncTo(Lifecycle.State.CREATED, foreground = true)
        controller.onLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        // Simulate subsequent DisposableEffect.onDispose and AndroidView.onRelease calls
        controller.destroy()
        controller.destroy()

        assertEquals(listOf("onCreate", "onBeforeDestroy", "onDestroy"), delegate.events)
        assertTrue(controller.isDestroyed)
    }

    @Test
    fun staleForegroundToggleWhileStoppedNeverCallsOnResume() {
        val delegate = RecordingDelegate()
        val controller = MapViewLifecycleController(delegate)

        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.onLifecycleEvent(Lifecycle.Event.ON_STOP)
        // Even if Compose delivers foreground=true after ON_STOP, MapView must stay paused/stopped.
        controller.setForegroundActive(active = true, currentLifecycleState = Lifecycle.State.CREATED)
        controller.setForegroundActive(active = true, currentLifecycleState = Lifecycle.State.STARTED)

        assertEquals(
            listOf("onCreate", "onStart", "onResume", "onPause", "onStop"),
            delegate.events,
        )
        assertFalse(controller.isDestroyed)
    }

    @Test
    fun onStopWhileResumedAlwaysPausesBeforeStopping() {
        val delegate = RecordingDelegate()
        val controller = MapViewLifecycleController(delegate)

        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.onLifecycleEvent(Lifecycle.Event.ON_STOP)

        assertEquals(
            listOf("onCreate", "onStart", "onResume", "onPause", "onStop"),
            delegate.events,
        )
    }

    @Test
    fun destroyWhileResumedUnwindsPauseStopDestroyOnceAndIgnoresSubsequentEvents() {
        val delegate = RecordingDelegate()
        val controller = MapViewLifecycleController(delegate)

        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.onLifecycleEvent(Lifecycle.Event.ON_DESTROY)

        // All post-destroy events and redundant teardown hooks must be strict no-ops
        controller.onLifecycleEvent(Lifecycle.Event.ON_START)
        controller.onLifecycleEvent(Lifecycle.Event.ON_RESUME)
        controller.setForegroundActive(true, Lifecycle.State.RESUMED)
        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.destroy()

        assertEquals(
            listOf("onCreate", "onStart", "onResume", "onBeforeDestroy", "onPause", "onStop", "onDestroy"),
            delegate.events,
        )
        assertTrue(controller.isDestroyed)
    }

    @Test
    fun foregroundTabSwitchPausesAndResumesWithoutStoppingOrDestroying() {
        val delegate = RecordingDelegate()
        val controller = MapViewLifecycleController(delegate)

        controller.syncTo(Lifecycle.State.RESUMED, foreground = true)
        controller.setForegroundActive(false, Lifecycle.State.RESUMED)
        controller.setForegroundActive(true, Lifecycle.State.RESUMED)

        assertEquals(
            listOf("onCreate", "onStart", "onResume", "onPause", "onResume"),
            delegate.events,
        )
    }

    @Test
    fun mqttStreamOwnerPreventsClosingActivityFromStoppingNewerActivityStream() {
        val context = RuntimeEnvironment.getApplication()
        val repo = GttRealtimeRepository.getInstance(context)
        val oldActivityOwner = Any()
        val newActivityOwner = Any()

        try {
            repo.startMatoLiveStream("12", owner = oldActivityOwner) {}
            assertTrue(repo.matoMqttClient.isActiveOrConnecting())

            // Rapid reopen: Activity #2 starts stream before Activity #1's ON_STOP/onCleared runs
            repo.startMatoLiveStream("12", owner = newActivityOwner) {}
            assertTrue(repo.matoMqttClient.isActiveOrConnecting())

            // Activity #1's delayed teardown must NOT kill Activity #2's active stream
            repo.stopMatoLiveStream(owner = oldActivityOwner)
            assertTrue(
                "Stale owner stop must not interrupt active stream of newer owner",
                repo.matoMqttClient.isActiveOrConnecting(),
            )

            // Activity #2 stopping its own stream must cleanly deactivate MQTT
            repo.stopMatoLiveStream(owner = newActivityOwner)
            assertFalse(repo.matoMqttClient.isActiveOrConnecting())
        } finally {
            repo.stopMatoLiveStream()
        }
    }
}
