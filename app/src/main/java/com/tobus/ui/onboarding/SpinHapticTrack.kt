package com.tobus.ui.onboarding

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sign

/** What the hand should feel at one moment of a turning pass. */
internal sealed interface SpinTouch {
    /** The pass is edge-on: a tick, as strong as the pass is fast ([speed] 0..1). */
    data class Edge(val speed: Float) : SpinTouch

    /** First time it lies flat on the side it was going to. */
    data object Seat : SpinTouch

    /** End of the swing past the resting side: the last, faintest touch. */
    data object Settle : SpinTouch
}

/**
 * Turns the real rotation of the pass into touches, frame by frame. A vibration written beforehand could not follow the spring:
 * it was over while the pass was still turning. One track per spin, from [startDeg] to [targetDeg].
 */
internal class SpinHapticTrack(private val startDeg: Float, private val targetDeg: Float) {
    private val direction = sign(targetDeg - startDeg)
    private var lastEdge = edgeIndex(startDeg)
    private var isSeated = false
    private var isSettled = false

    /** [degreesPerSecond] is the speed of the spring at [deg]. At most one touch per frame: the seat wins over an edge. */
    fun step(deg: Float, degreesPerSecond: Float): SpinTouch? {
        if (direction == 0f) return null
        val edge = edgeIndex(deg)
        val crossedEdge = edge != lastEdge
        lastEdge = edge
        if (!isSeated) {
            if ((deg - targetDeg) * direction >= 0f) {
                isSeated = true
                return SpinTouch.Seat
            }
            return if (crossedEdge) SpinTouch.Edge((abs(degreesPerSecond) / FULL_SPEED).coerceIn(0f, 1f)) else null
        }
        if (!isSettled && degreesPerSecond * direction <= 0f) {
            isSettled = true
            return SpinTouch.Settle
        }
        return null
    }

    private fun edgeIndex(deg: Float): Int = floor((deg - 90f) / 180f).toInt()

    private companion object {
        /** About the fastest a held-and-released pass turns, in degrees per second. */
        const val FULL_SPEED = 3_000f
    }
}
