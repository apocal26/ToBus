package com.tobus.map

import androidx.core.graphics.ColorUtils

private const val DARK_INK = 0xFF0B0F17.toInt()
private const val WHITE_INK = 0xFFFFFFFF.toInt()

/**
 * Ink of the arrow inside a vehicle marker: dark on the bright colours of dark maps and on gold, white on the deep ones of light
 * maps. Not simply the higher contrast: on the deep teal the two are equal, and a small black arrow there looked like a stain.
 */
internal fun readableInkOn(fillArgb: Int): Int =
    if (ColorUtils.calculateContrast(WHITE_INK, fillArgb) >= 4.0) WHITE_INK else DARK_INK
