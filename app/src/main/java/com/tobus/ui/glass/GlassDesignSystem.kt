package com.tobus.ui.glass

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveDefaultSpatial
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassBandFill
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassCardFill
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillPressedBorder
import com.tobus.ui.theme.OverlayPillPressedFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.abs

/**
 * Exact spring physics spec: stiffness = 380f, dampingRatio = 0.86f.
 */
fun <T> glassSpring() = spring<T>(dampingRatio = 0.86f, stiffness = 380f)

/**
 * Adaptive reduced-motion profile: enabled ONLY on low-RAM devices (`ActivityManager.isLowRamDevice`)
 * or when system animations are explicitly disabled (`ANIMATOR_DURATION_SCALE == 0f`).
 * On normal/mid/high-end devices this stays `false` with zero visual degradation.
 */
val LocalToBusReducedMotion = staticCompositionLocalOf { false }

/**
 * Snappy, ultra-responsive tactile spring for press/release and micro-interactions.
 * Purely drives GPU graphicsLayer transforms (scale/translation/rotation) for zero layout cost.
 */
fun <T> glassTactileSpring() = spring<T>(dampingRatio = 0.64f, stiffness = 680f)

private val BandShape = RoundedCornerShape(26.dp)
private val ExpressiveBandShape = RoundedCornerShape(32.dp)
private val CardDefaultShape = RoundedCornerShape(16.dp)
private val BadgeDefaultShape = RoundedCornerShape(12.dp)
internal val PillShape = RoundedCornerShape(999.dp)
private val ProgressPillShape = RoundedCornerShape(99.dp)

private val SliderGlassBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val SliderGlassRimBrush = liquidGlassRimBrush(
    topAlpha = 0.48f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
)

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

/**
 * Press & hover feedback of every tappable surface. Liquid Glass swells and leans towards the finger (LiquidTouch.kt), Expressive
 * shrinks with its bouncy springs.
 * With no [hapticKind] the tap still vibrates softly, unless [onClick] vibrates by itself.
 */
fun Modifier.glassInteractive(
    interactionSource: MutableInteractionSource,
    enableHoverScale: Boolean = true,
    hapticKind: LightHapticKind? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    // Expressive keeps its own press; the two are never mixed in one control
    val body = if (isExpressive) {
        val pressed by interactionSource.collectIsPressedAsState()
        val hovered by interactionSource.collectIsHoveredAsState()
        val scale by animateFloatAsState(
            targetValue = when {
                isReducedMotion -> 1f
                pressed -> 0.935f
                hovered && enableHoverScale -> 1.04f
                else -> 1f
            },
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "expressive_touch_scale",
        )
        Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    } else {
        LiquidBodyElement(interactionSource, isMoving = !isReducedMotion, hasHover = enableHoverScale)
    }

    this
        .then(body)
        .hoverable(interactionSource = interactionSource)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                if (hapticKind != null) {
                    performLightHaptic(view, hapticKind)
                    onClick()
                } else {
                    runTapWithHaptic(view, onClick)
                }
            },
        )
}

/**
 * Tells TalkBack which option is the chosen one, otherwise shown by colour alone. In a [longList] only the chosen one says
 * so: hearing "not selected" after each of a hundred lines or times would be noise.
 */
fun Modifier.selectedForAccessibility(isSelected: Boolean, longList: Boolean = false): Modifier = semantics {
    if (isSelected || !longList) selected = isSelected
}

/**
 * Main section container:
 * - LIQUID_GLASS: translucent frosted band with subtle white border.
 * - MATERIAL_EXPRESSIVE: borderless tonal `surfaceContainerHigh` 32dp expressive surface group.
 */
@Composable
fun GlassBand(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val shape = if (isExpressive) ExpressiveBandShape else BandShape
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isExpressive) {
                    Modifier
                        .clip(shape)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = shape,
                        )
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.BandSurfaceBrush, shape)
                        .background(LiquidGlassBrushes.BandTopCatchlightBrush, shape)
                        .border(1.dp, LiquidGlassBrushes.BandRimBrush, shape)
                },
            )
            .padding(if (isExpressive) (contentPadding + 2.dp) else contentPadding),
        content = content,
    )
}

/**
 * Content card (Tiles & Cards):
 * - LIQUID_GLASS: stratified translucent smoked glass card with specular catchlight and refractive rim.
 * - MATERIAL_EXPRESSIVE: borderless tonal `surfaceContainerLowest` / `surfaceContainerHighest`
 *   block with generous 24dp rounding for crisp color-blocked contrast.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    borderColor: Color = GlassCardBorder,
    content: @Composable BoxScope.() -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val effectiveRadius = if (isExpressive) (cornerRadius + 8.dp).coerceAtLeast(24.dp) else cornerRadius
    val shape = remember(effectiveRadius) {
        if (effectiveRadius == 16.dp) CardDefaultShape else RoundedCornerShape(effectiveRadius)
    }
    val hasExplicitAccentBorder = isExpressive && borderColor != GlassCardBorder && borderColor.alpha > 0.01f
    val hasCustomGlassBorder = !isExpressive && borderColor != GlassCardBorder
    val glassRimBrush = remember(hasCustomGlassBorder, borderColor) {
        if (hasCustomGlassBorder) {
            liquidGlassTintedRimBrush(
                accent = borderColor,
                topWhiteAlpha = 0.52f,
                midAccentAlpha = (borderColor.alpha * 0.72f).coerceIn(0.18f, 0.55f),
                bottomAccentAlpha = (borderColor.alpha * 0.90f).coerceIn(0.24f, 0.72f),
            )
        } else {
            LiquidGlassBrushes.CardRimBrush
        }
    }
    Box(
        modifier = modifier
            .then(
                if (isExpressive) {
                    Modifier
                        .clip(shape)
                        .background(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = shape,
                        )
                        .then(
                            if (hasExplicitAccentBorder) {
                                Modifier.border(1.5.dp, borderColor.copy(alpha = 0.65f), shape)
                            } else {
                                Modifier
                            },
                        )
                } else {
                    Modifier
                        .clip(shape)
                        .background(LiquidGlassBrushes.CardSurfaceBrush, shape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, shape)
                        .border(1.dp, glassRimBrush, shape)
                },
            ),
        content = content,
    )
}

/**
 * Icon badge:
 * - LIQUID_GLASS: 12dp refractive glass squircle with tinted fill, top catchlight, and specular rim.
 * - MATERIAL_EXPRESSIVE: organic [ExpressiveSquircleShape] vibrant tonal container with crisp high-contrast icon.
 */
@Composable
fun AccentIconBadge(
    icon: ImageVector,
    accent: Color,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    if (isExpressive) {
        val isDark = ToBusThemeTokens.isDarkSurface
        val containerFill = accent.copy(alpha = if (isDark) 0.28f else 0.16f)
        val iconTint = if (!isDark && accent.luminance() > 0.16f) {
            lerp(accent, Color(0xFF0A0D14), 0.54f)
        } else {
            accent
        }
        Box(
            modifier = Modifier
                .size(size)
                .background(containerFill, ExpressiveSquircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize + 1.dp),
            )
        }
    } else {
        val fillBrush = remember(accent) {
            Brush.verticalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.26f),
                    accent.copy(alpha = 0.14f),
                ),
            )
        }
        val rimBrush = remember(accent) {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.48f,
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(BadgeDefaultShape)
                .background(fillBrush, BadgeDefaultShape)
                .background(LiquidGlassBrushes.PillSpecularSheenBrush, BadgeDefaultShape)
                .border(1.dp, rimBrush, BadgeDefaultShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accent,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Recessed metric mini-pill for dashboard / bus telemetry cards.
 */
@Composable
fun RecessedMetricPill(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val shape = if (isExpressive) RoundedCornerShape(18.dp) else BadgeDefaultShape
    Column(
        modifier = modifier
            .then(
                if (isExpressive) {
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
                } else {
                    Modifier
                        .clip(shape)
                        .background(LiquidGlassBrushes.RecessedSurfaceBrush, shape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, shape)
                        .border(1.dp, LiquidGlassBrushes.RecessedRimBrush, shape)
                },
            )
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Circular vector-only icon button with a full 48dp touch target.
 * In MATERIAL_EXPRESSIVE mode, dynamically morphs from Circle ↔ Squircle on press/active
 * with bouncy M3 Expressive spatial physics!
 */
@Composable
fun GlassCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highContrastOverlay: Boolean = false,
    tint: Color = TextSubtitle.copy(alpha = 0.88f),
    iconSize: Dp = 16.dp,
    visualSize: Dp = 30.dp,
    spinning: Boolean = false,
    isActive: Boolean = false,
    hapticKind: LightHapticKind? = LightHapticKind.TAP_SOFT,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val isReducedMotion = LocalToBusReducedMotion.current

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "icon_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_angle",
        )
    } else {
        null
    }

    if (isExpressive) {
        val cs = MaterialTheme.colorScheme
        val effectiveSize = (visualSize + 6.dp).coerceAtMost(46.dp)
        // Signature M3 Expressive corner morph: Circle (50%) -> Chunky Squircle (11dp) on press/active!
        val cornerDp by animateDpAsState(
            targetValue = when {
                pressed -> 10.dp
                isActive -> 12.dp
                else -> effectiveSize / 2f
            },
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "expressive_icon_btn_corner",
        )
        val containerColor by animateColorAsState(
            targetValue = when {
                isActive -> cs.primary
                pressed -> cs.primaryContainer
                highContrastOverlay -> cs.surfaceContainerHighest
                else -> cs.secondaryContainer
            },
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "expressive_icon_btn_fill",
        )
        val resolvedTint = when {
            isActive -> cs.onPrimary
            pressed -> cs.onPrimaryContainer
            !highContrastOverlay -> cs.onSecondaryContainer
            else -> tint
        }

        Box(
            modifier = modifier
                .size(48.dp)
                .glassInteractive(
                    interactionSource = interactionSource,
                    hapticKind = hapticKind,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(effectiveSize),
                shape = RoundedCornerShape(cornerDp),
                color = containerColor,
                shadowElevation = if (highContrastOverlay) 6.dp else 0.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = resolvedTint,
                        modifier = Modifier
                            .size(iconSize + 2.dp)
                            .graphicsLayer { rotationZ = rotationState?.value ?: 0f },
                    )
                }
            }
        }
        return
    }

    val colorSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec<Color>()
    val fillColor by animateColorAsState(
        targetValue = when {
            highContrastOverlay && pressed -> OverlayPillPressedFill
            highContrastOverlay -> OverlayPillFill
            isActive || pressed -> Color(0x2AFFFFFF)
            else -> Color(0x16FFFFFF)
        },
        animationSpec = colorSpec,
        label = "glass_circle_btn_fill",
    )
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = colorSpec,
        label = "glass_circle_btn_tint",
    )
    val rimBrush = when {
        highContrastOverlay && (pressed || hovered || isActive) -> LiquidGlassBrushes.HighContrastCirclePressedRimBrush
        highContrastOverlay -> LiquidGlassBrushes.HighContrastCircleRimBrush
        isActive || pressed || hovered -> LiquidGlassBrushes.SubtleCircleActiveRimBrush
        else -> LiquidGlassBrushes.SubtleCircleRimBrush
    }
    val borderWidth = if (pressed || isActive) 1.15.dp else 0.9.dp
    val density = LocalDensity.current
    val elevationPx = remember(density, highContrastOverlay, pressed) {
        with(density) {
            when {
                !highContrastOverlay -> 0f
                pressed -> 3.dp.toPx()
                else -> LiquidGlassElevation.MapCircleButton.toPx()
            }
        }
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = hapticKind,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .graphicsLayer {
                    shadowElevation = elevationPx
                    shape = CircleShape
                    clip = true
                }
                .background(fillColor, CircleShape)
                .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                .liquidGlassSpecularPress(
                    interactionSource = interactionSource,
                    pressAlpha = 0.24f,
                    hoverAlpha = 0.10f,
                )
                .border(borderWidth, rimBrush, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotationState?.value ?: 0f },
            )
        }
    }
}

/**
 * Segmented Control:
 * - LIQUID_GLASS: Elastic sliding translucent glass pill.
 * - MATERIAL_EXPRESSIVE: Signature M3 Expressive Connected Button Group where unselected items
 *   have snug inner corners (8dp) and the selected segment morphs into a full vibrant pill (24dp)
 *   with bouncy width expansion & spring physics!
 */
@Composable
fun <T> SlidingGlassSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    labelProvider: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "segment",
    accentColor: Color = ToBusThemeTokens.primaryAccent,
    height: Dp = 48.dp,
    alwaysHapticOnTap: Boolean = false,
) {
    if (items.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, items.lastIndex)

    if (ToBusThemeTokens.isExpressive) {
        ExpressiveConnectedButtonGroup(
            items = items,
            selectedIndex = clampedIndex,
            labelProvider = labelProvider,
            onSelect = onSelect,
            modifier = modifier,
            tagPrefix = tagPrefix,
            height = height,
            alwaysHapticOnTap = alwaysHapticOnTap,
        )
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(PillShape)
            .background(LiquidGlassBrushes.TrackSurfaceBrush, PillShape)
            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, PillShape)
            .padding(4.dp),
    ) {
        val density = LocalDensity.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val isReducedMotion = LocalToBusReducedMotion.current
        val slotWidth = maxWidth / items.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        // A drop: the front edge leaves first and the back one catches up, so it stretches on the way and closes on arrival
        val frontState = animateFloatAsState(
            targetValue = slotWidthPx * clampedIndex,
            animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.78f, stiffness = 620f),
            label = "segment_drop_front",
        )
        val backState = animateFloatAsState(
            targetValue = slotWidthPx * clampedIndex,
            animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.86f, stiffness = 300f),
            label = "segment_drop_back",
        )
        val indicatorFillBrush = remember(accentColor) {
            Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.28f),
                    GlassSliderMid,
                    GlassSliderBottom,
                ),
            )
        }
        val indicatorRimBrush = remember(accentColor) {
            liquidGlassTintedRimBrush(
                accent = accentColor,
                topWhiteAlpha = 0.64f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.42f,
            )
        }

        // Sliding translucent glass lens with vertical specular reflection + theme accent tint
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val front = frontState.value
                    val back = backState.value
                    val stretch = abs(front - back)
                    val x = minOf(front, back) + stretch / 2f
                    translationX = if (isRtl) -x else x
                    scaleX = 1f + stretch / slotWidthPx.coerceAtLeast(1f)
                    // Longer means thinner: the drop keeps its volume
                    scaleY = 1f - 0.16f * (stretch / slotWidthPx.coerceAtLeast(1f)).coerceAtMost(1f)
                }
                .width(slotWidth)
                .fillMaxHeight()
                .clip(PillShape)
                .background(brush = indicatorFillBrush, shape = PillShape)
                .background(brush = LiquidGlassBrushes.PillSpecularSheenBrush, shape = PillShape)
                .border(
                    width = 1.dp,
                    brush = indicatorRimBrush,
                    shape = PillShape,
                ),
        )

        val view = LocalView.current
        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { idx, item ->
                val isSelected = idx == clampedIndex
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val labelScaleState = animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.95f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
                    label = "segment_label_scale",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) TextPrimary else TextSubtitle,
                    animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(180),
                    label = "segment_label_color_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(PillShape)
                        .liquidGlassSpecularPress(
                            interactionSource = interactionSource,
                            tint = accentColor,
                            pressAlpha = 0.16f,
                            hoverAlpha = 0.06f,
                        )
                        .testTag("${tagPrefix}_$idx")
                        .selectable(
                            selected = isSelected,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (idx != clampedIndex || alwaysHapticOnTap) {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            }
                            onSelect(idx, item)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelProvider(item),
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .graphicsLayer {
                                val s = labelScaleState.value
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ExpressiveConnectedButtonGroup(
    items: List<T>,
    selectedIndex: Int,
    labelProvider: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "segment",
    height: Dp = 48.dp,
    alwaysHapticOnTap: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val fontScale = LocalDensity.current.fontScale
    val effectiveHeight = (height + 2.dp).coerceAtLeast(50.dp)
    val outerRadius = effectiveHeight / 2f
    val innerRestingRadius = 6.dp
    val pressedInnerRadius = 4.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(effectiveHeight),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, item ->
            val isSelected = idx == selectedIndex
            val isFirst = idx == 0
            val isLast = idx == items.lastIndex
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()

            // M3 Expressive connected shape morph: selected segment blooms into a full pill,
            // pressed segment squishes sharply, unselected segments nest tightly with 6dp inner corners!
            val startCorner by animateDpAsState(
                targetValue = when {
                    isSelected || isFirst -> outerRadius
                    pressed -> pressedInnerRadius
                    else -> innerRestingRadius
                },
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "exp_seg_start_corner_$idx",
            )
            val endCorner by animateDpAsState(
                targetValue = when {
                    isSelected || isLast -> outerRadius
                    pressed -> pressedInnerRadius
                    else -> innerRestingRadius
                },
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "exp_seg_end_corner_$idx",
            )
            val segmentWeight by animateFloatAsState(
                targetValue = when {
                    isSelected && items.size <= 4 && !isReducedMotion && fontScale <= 1.15f -> 1.08f
                    else -> 1f
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultSpatial(),
                label = "exp_seg_weight_$idx",
            )
            val containerColor by animateColorAsState(
                targetValue = when {
                    isSelected -> cs.primary
                    pressed -> cs.primaryContainer
                    else -> cs.surfaceContainerLowest
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "exp_seg_fill_$idx",
            )
            val contentColor by animateColorAsState(
                targetValue = when {
                    isSelected -> cs.onPrimary
                    pressed -> cs.onPrimaryContainer
                    else -> cs.onSurfaceVariant
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "exp_seg_content_$idx",
            )
            val shape = RoundedCornerShape(
                topStart = startCorner,
                bottomStart = startCorner,
                topEnd = endCorner,
                bottomEnd = endCorner,
            )

            Box(
                modifier = Modifier
                    .weight(segmentWeight)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(containerColor, shape)
                    .testTag("${tagPrefix}_$idx")
                    .selectable(
                        selected = isSelected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                    ) {
                        if (idx != selectedIndex || alwaysHapticOnTap) {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        }
                        onSelect(idx, item)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(item),
                    style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }
}

/**
 * Progress bar:
 * - LIQUID_GLASS: sleek 3.5dp GPU-scaled pill bar.
 * - MATERIAL_EXPRESSIVE: signature animated sinusoidal [ExpressiveWavyProgressBar]!
 */
@Composable
fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    if (ToBusThemeTokens.isExpressive) {
        ExpressiveWavyProgressBar(
            progress = progress,
            modifier = modifier,
        )
        return
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isReducedMotion = LocalToBusReducedMotion.current
    val accent = ToBusThemeTokens.primaryAccent
    val clamped = progress.coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkySpatial(),
        label = "glass_progress_value",
    )
    val fillBrush = remember(accent) {
        Brush.horizontalGradient(
            colors = listOf(
                accent.copy(alpha = 0.85f),
                Color.White.copy(alpha = 0.96f),
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(ProgressPillShape)
            .background(Color(0x22FFFFFF), ProgressPillShape)
            .border(0.75.dp, LiquidGlassBrushes.SubtleCircleRimBrush, ProgressPillShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = smoothProgress.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
                }
                .background(fillBrush, ProgressPillShape),
        )
    }
}

/**
 * Hero Entrance animated title (translation + scale bounce in Expressive mode;
 * silky fluid spring settle in Liquid Glass mode).
 */
@Composable
fun HeroEntranceText(
    text: String,
    key: Any,
    style: TextStyle,
    color: Color = TextPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val density = LocalDensity.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val startPx = with(density) { if (isExpressive) 14.dp.toPx() else 10.dp.toPx() }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(key, isReducedMotion, isExpressive) {
        if (isReducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (isExpressive) {
                    ExpressiveMotion.defaultSpatial()
                } else {
                    LiquidGlassMotion.silkySpatial()
                },
            )
        }
    }

    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer {
            val p = progress.value
            if (isExpressive) {
                translationY = startPx * (1f - p)
                val s = 0.96f + 0.04f * p
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            } else {
                translationX = startPx * (1f - p)
                val s = 0.98f + 0.02f * p
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
            }
        },
    )
}
