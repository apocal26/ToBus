package com.tobus.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import com.tobus.ui.map.maplibre.ROUTE_TRACE_DURATION_MS
import com.tobus.ui.map.maplibre.ROUTE_TRACE_EASING
import com.tobus.ui.map.maplibre.ROUTE_TRACE_SETTLE_DELAY_MS
import com.tobus.ui.map.maplibre.routeTraceDelayMs
import com.tobus.ui.map.maplibre.runRouteTraceReveal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A newly selected line waits for the loading card and camera pan to clear before tracing itself, and rapid swipes skip skipped lines. */
@OptIn(ExperimentalCoroutinesApi::class)
class RouteTraceRevealTest {

    @Test
    fun `rapid switch cancelled during settle delay skips gradient tracing and restores full opacity`() = runTest {
        var revealStarted = false
        val opacities = mutableListOf<Float>()
        val traceShares = mutableListOf<Float?>()

        val job = launch {
            runRouteTraceReveal(
                settleDelayMs = ROUTE_TRACE_SETTLE_DELAY_MS,
                onRevealStarted = { revealStarted = true },
                onOpacityFactor = { opacities += it },
                onTraceShare = { traceShares += it },
                animateTrace = { onStep -> onStep(0.5f); onStep(1f) },
                animateFinish = { onStep -> onStep(1f) },
            )
        }

        advanceTimeBy(ROUTE_TRACE_SETTLE_DELAY_MS - 1L)
        runCurrent()
        assertFalse(revealStarted)
        assertEquals(listOf(0f), opacities)
        assertEquals(listOf<Float?>(null), traceShares)

        // Rapid swipe to another line cancels before the trace ever begins
        job.cancel()
        runCurrent()
        assertFalse(revealStarted)
        assertEquals(listOf(0f, 1f), opacities)
        assertTrue(traceShares.all { it == null })
    }

    @Test
    fun `settled switch marks reveal started after delay then traces and fades in cleanly`() = runTest {
        var revealStarted = false
        val opacities = mutableListOf<Float>()
        val traceShares = mutableListOf<Float?>()

        val job = launch {
            runRouteTraceReveal(
                settleDelayMs = ROUTE_TRACE_SETTLE_DELAY_MS,
                onRevealStarted = { revealStarted = true },
                onOpacityFactor = { opacities += it },
                onTraceShare = { traceShares += it },
                animateTrace = { onStep ->
                    onStep(0.25f)
                    onStep(0.75f)
                    onStep(1f)
                },
                animateFinish = { onStep ->
                    onStep(0.5f)
                    onStep(1f)
                },
            )
        }

        advanceTimeBy(ROUTE_TRACE_SETTLE_DELAY_MS)
        runCurrent()
        assertTrue(job.isCompleted)
        assertTrue(revealStarted)
        assertEquals(listOf(null, 0f, 0.25f, 0.75f, 1f, null), traceShares)
        assertEquals(0f, opacities.first(), 0.001f)
        assertEquals(1f, opacities.last(), 0.001f)
        assertNull(traceShares.last())
    }

    @Test
    fun `trace settle delay clears the 260ms loading overlay exit and easing launches more gently`() {
        assertTrue(routeTraceDelayMs(wasCovered = true) > 260L)
        // On a change of line nothing is in front of the map: waiting as long was only lag
        assertTrue(routeTraceDelayMs(wasCovered = false) <= 100L)
        assertTrue(ROUTE_TRACE_DURATION_MS >= 820)
        // Gentler launch and steady midpoint so the stroke visibly leaves the first stop and stays readable after camera settle
        assertTrue(ROUTE_TRACE_EASING.transform(0.25f) < FastOutSlowInEasing.transform(0.25f))
        assertTrue(ROUTE_TRACE_EASING.transform(0.50f) < FastOutSlowInEasing.transform(0.50f))
        assertEquals(0f, ROUTE_TRACE_EASING.transform(0f), 0.001f)
        assertEquals(1f, ROUTE_TRACE_EASING.transform(1f), 0.001f)
    }
}
