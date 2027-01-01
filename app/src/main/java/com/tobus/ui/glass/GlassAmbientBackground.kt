// Dual-mode ambient background canvas (Liquid Glass radial glow and Material Expressive tonal surface wash) and glow color normalizer.
package com.tobus.ui.glass

import com.tobus.ui.foundation.LocalToBusReducedMotion
import androidx.compose.runtime.setValue
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Normalizes any accent color to HSV saturation [0.50..0.90] and value = 0.95 for rich ambient glow.
 */
fun normalizeAmbientGlowColor(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.50f, 0.90f)
    hsv[2] = 0.95f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Ambient background canvas:
 * - In LIQUID_GLASS: Pure black (#FF000000) root with elliptical 4-stop RadialGradient Ambient Glow.
 * - In MATERIAL_EXPRESSIVE: Clean Material You surface with a calm subtle top tonal wash.
 */
@Composable
fun AmbientGlowBackground(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveAmbientCanvas(modifier = modifier)
        return
    }

    val isReducedMotion = LocalToBusReducedMotion.current
    val normalizedTarget = remember(accentColor) { normalizeAmbientGlowColor(accentColor) }
    val animatedColor by animateColorAsState(
        targetValue = normalizedTarget,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "ambient_glow_color",
    )
    val rootBg = GlassRootBlack

    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val secondaryPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val matrix = remember { Matrix() }
    val shaderCache = remember {
        object {
            var width: Float = -1f
            var height: Float = -1f
            var rgb: Int = -1
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = rootBg)
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val rgb = animatedColor.toArgb() and 0x00FFFFFF
        if (shaderCache.width != w || shaderCache.height != h || shaderCache.rgb != rgb || paint.shader == null) {
            val cx = w * 0.46f
            val cy = h * 0.30f
            val rx = (w * 0.58f).coerceAtLeast(1f)
            val ry = (h * 0.58f).coerceAtLeast(1f)
            val colors = intArrayOf(
                (114 shl 24) or rgb,
                (60 shl 24) or rgb,
                (20 shl 24) or rgb,
                0x00000000 or rgb,
            )
            val stops = floatArrayOf(0f, 0.42f, 0.76f, 1f)
            val shader = RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP)
            matrix.reset()
            matrix.setScale(rx, ry)
            matrix.postTranslate(cx, cy)
            shader.setLocalMatrix(matrix)
            paint.shader = shader

            // Soft secondary counterweight lobe for richer OLED liquid-glass atmosphere
            val cx2 = w * 0.84f
            val cy2 = h * 0.76f
            val rx2 = (w * 0.46f).coerceAtLeast(1f)
            val ry2 = (h * 0.44f).coerceAtLeast(1f)
            val secondaryColors = intArrayOf(
                (44 shl 24) or rgb,
                (18 shl 24) or rgb,
                0x00000000 or rgb,
            )
            val secondaryStops = floatArrayOf(0f, 0.55f, 1f)
            val secondaryShader = RadialGradient(0f, 0f, 1f, secondaryColors, secondaryStops, Shader.TileMode.CLAMP)
            matrix.reset()
            matrix.setScale(rx2, ry2)
            matrix.postTranslate(cx2, cy2)
            secondaryShader.setLocalMatrix(matrix)
            secondaryPaint.shader = secondaryShader

            shaderCache.width = w
            shaderCache.height = h
            shaderCache.rgb = rgb
        }

        drawContext.canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
        drawContext.canvas.nativeCanvas.drawRect(0f, 0f, w, h, secondaryPaint)
    }
}

@Composable
private fun ExpressiveAmbientCanvas(
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val surfaceColor by animateColorAsState(
        targetValue = cs.surface,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "expressive_bg",
    )
    if (isReducedMotion) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(surfaceColor),
        )
        return
    }
    val topWashColor by animateColorAsState(
        targetValue = cs.primaryContainer.copy(alpha = 0.14f),
        animationSpec = expressiveDefaultEffects(),
        label = "expressive_top_wash",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) {
                    onDrawBehind { drawRect(color = surfaceColor) }
                } else {
                    val topWashBrush = Brush.verticalGradient(
                        colors = listOf(topWashColor, Color.Transparent),
                        startY = 0f,
                        endY = h * 0.35f,
                    )
                    onDrawBehind {
                        drawRect(color = surfaceColor)
                        drawRect(brush = topWashBrush)
                    }
                }
            },
    )
}
