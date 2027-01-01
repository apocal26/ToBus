package com.tobus.ui.glass

import androidx.compose.runtime.setValue
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.ExpressiveWavyProgressBar
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillPressedFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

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
