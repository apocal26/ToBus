package com.tobus.map

import kotlin.math.hypot

/**
 * Moves a line drawn on the screen to the right of its own direction of travel by [by] pixels, as traffic does: the two
 * directions of a route on the same street end up next to each other instead of one over the other.
 * [xy] is x0, y0, x1, y1...; points closer than a pixel are dropped, their direction is only noise. The map does the same
 * with `line-offset`; Android's Canvas has nothing like it.
 */
internal fun shiftToTheRight(xy: FloatArray, by: Float): FloatArray {
    val kept = ArrayList<Float>(xy.size)
    for (i in xy.indices step 2) {
        val isFar = kept.isEmpty() || hypot(xy[i] - kept[kept.size - 2], xy[i + 1] - kept[kept.size - 1]) >= 1f
        if (isFar) {
            kept += xy[i]
            kept += xy[i + 1]
        }
    }
    val count = kept.size / 2
    if (count < 2) return xy
    val out = FloatArray(kept.size)
    for (p in 0 until count) {
        // Right of the street before and after this corner: with y growing downwards, right of (dx, dy) is (-dy, dx)
        var nx = 0f
        var ny = 0f
        for (q in intArrayOf(p - 1, p)) {
            if (q < 0 || q + 1 >= count) continue
            val dx = kept[2 * q + 2] - kept[2 * q]
            val dy = kept[2 * q + 3] - kept[2 * q + 1]
            val length = hypot(dx, dy)
            nx -= dy / length
            ny += dx / length
        }
        val length = hypot(nx, ny)
        // A line that turns straight back has no side at the tip
        val scale = if (length < 0.1f) 0f else by / length
        out[2 * p] = kept[2 * p] + nx * scale
        out[2 * p + 1] = kept[2 * p + 1] + ny * scale
    }
    return out
}
