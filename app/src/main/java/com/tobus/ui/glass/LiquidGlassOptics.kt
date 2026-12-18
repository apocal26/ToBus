package com.tobus.ui.glass

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Unified silky motion curves calibrated for the iOS 26–inspired Liquid Glass theme:
 * smooth fluid settling with zero nervous overshoot, and automatic snap under Reduced Motion.
 */
object LiquidGlassMotion {
    fun <T> silkySpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.84f,
        stiffness = 400f,
    )

    fun <T> silkyFast(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 560f,
    )

    fun <T> silkyEffects(durationMillis: Int = 210): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        easing = FastOutSlowInEasing,
    )
}

@Composable
fun <T> liquidGlassSpatialSpec(): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else LiquidGlassMotion.silkySpatial()

@Composable
fun <T> liquidGlassFastSpec(): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else LiquidGlassMotion.silkyFast()

@Composable
fun <T> liquidGlassEffectsSpec(durationMillis: Int = 210): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else LiquidGlassMotion.silkyEffects(durationMillis)

/**
 * Calibrated floating elevation levels for Liquid Glass map overlays, pills, docks, and modals.
 */
object LiquidGlassElevation {
    val MapChip: Dp = 6.dp
    val MapCircleButton: Dp = 8.dp
    val MapPillDark: Dp = 8.dp
    val MapPillLight: Dp = 10.dp
    val NavRail: Dp = 12.dp
    val DockCollapsed: Dp = 12.dp
    val OverlayCardDark: Dp = 13.dp
    val OverlayCardLight: Dp = 16.dp
    val DockExpanded: Dp = 18.dp
    val ModalDialog: Dp = 20.dp
}

/**
 * Pre-allocated optical gradients and refractive rim brushes for 90/120fps Liquid Glass rendering.
 * Eliminates flat borders and opaque grey slabs without allocating brushes per frame.
 */
object LiquidGlassBrushes {
    // Tier 1: Frosted Glass Bands (Settings groups, alert sections)
    val BandSurfaceBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color(0x1EFFFFFF),
            Color(0x13FFFFFF),
            Color(0x0DFFFFFF),
        ),
    )
    val BandTopCatchlightBrush: Brush = Brush.verticalGradient(
        colors = listOf(Color(0x16FFFFFF), Color.Transparent),
        endY = 96f,
    )
    val BandRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.34f,
        midAlpha = 0.11f,
        bottomAlpha = 0.18f,
    )

    // Tier 2: Stratified Smoked Glass Cards (Content cards, stop/alert rows)
    val CardSurfaceBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color(0xEB1F2534),
            Color(0xEF161B26),
            Color(0xF311151F),
        ),
    )
    val CardTopSheenBrush: Brush = Brush.verticalGradient(
        colors = listOf(Color(0x19FFFFFF), Color.Transparent),
        endY = 86f,
    )
    val CardRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.36f,
        midAlpha = 0.12f,
        bottomAlpha = 0.20f,
    )

    // Tier 3: Recessed Glass Pills & Metric Tiles
    val RecessedSurfaceBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color(0xA6161C2A),
            Color(0xBC0C1018),
        ),
    )
    val RecessedRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.32f,
        midAlpha = 0.10f,
        bottomAlpha = 0.18f,
    )

    // Interactive Controls: Segmented tracks, search fields, compact chips
    val TrackSurfaceBrush: Brush = Brush.verticalGradient(
        colors = listOf(Color(0x22FFFFFF), Color(0x14FFFFFF)),
    )
    val TrackRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.38f,
        midAlpha = 0.13f,
        bottomAlpha = 0.22f,
    )
    val PillSpecularSheenBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color(0x26FFFFFF),
            Color(0x08FFFFFF),
            Color.Transparent,
        ),
    )
    val SubtleRowSurfaceBrush: Brush = Brush.verticalGradient(
        colors = listOf(Color(0x1CFFFFFF), Color(0x11FFFFFF)),
    )
    val SubtleRowRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.30f,
        midAlpha = 0.10f,
        bottomAlpha = 0.16f,
    )
    val HighContrastCircleRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.56f,
        midAlpha = 0.20f,
        bottomAlpha = 0.30f,
    )
    val HighContrastCirclePressedRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.80f,
        midAlpha = 0.34f,
        bottomAlpha = 0.48f,
    )
    val SubtleCircleRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.34f,
        midAlpha = 0.11f,
        bottomAlpha = 0.18f,
    )
    val SubtleCircleActiveRimBrush: Brush = liquidGlassRimBrush(
        topAlpha = 0.54f,
        midAlpha = 0.20f,
        bottomAlpha = 0.30f,
    )
}

/**
 * Vertical specular border brush tinted with an active accent (e.g., Turin Gold, Cyan, Emerald),
 * preserving a crisp white catchlight along the top edge.
 */
fun liquidGlassTintedRimBrush(
    accent: Color,
    topWhiteAlpha: Float = 0.56f,
    midAccentAlpha: Float = 0.36f,
    bottomAccentAlpha: Float = 0.48f,
): Brush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = topWhiteAlpha),
        accent.copy(alpha = midAccentAlpha),
        accent.copy(alpha = bottomAccentAlpha),
    ),
)

/**
 * Draws a soft, silk-animated specular catchlight flash across a clipped Liquid Glass surface
 * whenever the control is pressed or hovered. Strictly no-op in Material 3 Expressive mode.
 */
fun Modifier.liquidGlassSpecularPress(
    interactionSource: InteractionSource,
    tint: Color = Color.White,
    pressAlpha: Float = 0.22f,
    hoverAlpha: Float = 0.09f,
): Modifier = composed {
    if (ToBusThemeTokens.isExpressive) return@composed this
    val isReducedMotion = LocalToBusReducedMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val targetAlpha = when {
        pressed -> pressAlpha
        hovered -> hoverAlpha
        else -> 0f
    }
    val glowAlphaState = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = when {
            isReducedMotion -> snap()
            pressed -> tween(durationMillis = 80, easing = FastOutSlowInEasing)
            else -> tween(durationMillis = 220, easing = FastOutSlowInEasing)
        },
        label = "liquid_glass_specular_press",
    )
    this.drawWithCache {
        val specularBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White,
                tint.copy(alpha = 0.48f),
                Color.Transparent,
            ),
            startY = 0f,
            endY = size.height.coerceAtLeast(1f),
        )
        onDrawWithContent {
            drawContent()
            val glowAlpha = glowAlphaState.value
            if (glowAlpha > 0.005f && size.width > 0f && size.height > 0f) {
                drawRect(
                    brush = specularBrush,
                    alpha = (glowAlpha * 1.15f).coerceAtMost(0.36f),
                )
            }
        }
    }
}

/**
 * Zero-layout-node top edge specular refraction line for high-FPS scrolling tiles & chips.
 * Draws a crisp luminous catchlight along the top rounded contour directly in the draw pass.
 */
fun Modifier.liquidGlassTopRefraction(
    cornerRadius: Dp,
    topAlpha: Float = 0.30f,
    strokeWidth: Dp = 0.9.dp,
): Modifier = drawWithCache {
    val strokePx = strokeWidth.toPx()
    val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = topAlpha),
            Color.White.copy(alpha = topAlpha * 0.22f),
            Color.Transparent,
        ),
        startY = 0f,
        endY = (size.height * 0.55f).coerceAtLeast(1f),
    )
    onDrawWithContent {
        drawContent()
        if (size.width > strokePx * 2f && size.height > strokePx * 2f) {
            drawRoundRect(
                brush = rimBrush,
                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                size = Size(size.width - strokePx, size.height - strokePx),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx),
            )
        }
    }
}
