package com.tobus.ui.glass

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush

/**
 * The one light of the Liquid Glass theme: it comes from the top left and is thrown back, weaker, by the opposite rim. Every rim and
 * sheen is painted with it, so all the glass of the app looks lit by the same lamp. It costs what a vertical gradient costs, so it
 * is the same on every device; the bending of what lies behind (RealGlass.kt) is an addition for those that can afford it.
 *
 * [at] 0 is the top left corner and 1 the bottom right one, whatever the proportions: with a fixed angle in degrees a long pill would
 * be bright at its left end and dark along the whole top edge.
 */
internal data class GlassLightBrush(val at: List<Float>, val colors: List<Color>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        // The gradient that is 0 in the first corner, 1 in the opposite one and ACROSS along the top edge
        val gx = ACROSS / w
        val gy = (1f - ACROSS) / h
        val length2 = gx * gx + gy * gy
        return LinearGradientShader(Offset.Zero, Offset(gx / length2, gy / length2), colors, at)
    }

    private companion object {
        const val ACROSS = 0.38f
    }
}

/** A rim lit by the light: [lit] where it hits, [side] along the flanks, [thrown] on the opposite corner. */
internal fun glassRim(lit: Color, side: Color, thrown: Color): Brush = GlassLightBrush(
    at = listOf(0f, 0.20f, 0.46f, 0.72f, 1f),
    colors = listOf(lit, lit.copy(alpha = lit.alpha * 0.62f), side, side, thrown),
)

/** The light inside the thickness of the glass: [lit] near the first corner, a breath of it ([thrown]) near the opposite one. */
internal fun glassSheen(lit: Color, thrown: Color = lit.copy(alpha = lit.alpha * 0.38f)): Brush = GlassLightBrush(
    at = listOf(0f, 0.26f, 0.52f, 0.80f, 1f),
    colors = listOf(lit, lit.copy(alpha = lit.alpha * 0.26f), Color.Transparent, Color.Transparent, thrown),
)
