package com.tobus.ui.glass

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import java.util.WeakHashMap
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.OverlayShimmerBase
import com.tobus.ui.theme.OverlayShimmerHighlight
import com.tobus.ui.theme.ToBusThemeTokens

private val SwitchThumbCheckedBrush = Brush.verticalGradient(
    colors = listOf(Color.White, Color(0xFFE6F6FF)),
)
private val SwitchThumbUncheckedBrush = Brush.verticalGradient(
    colors = listOf(Color(0xD8FFFFFF), Color(0x9CB8C4D4)),
)

/**
 * Dual-mode Switch:
 * - LIQUID_GLASS: Elastic translucent refraction switch with specular glass orb.
 * - MATERIAL_EXPRESSIVE: Signature M3 Expressive Switch (54x32dp pill track, thumb diameter
 *   morphs 16dp -> 24dp -> 28dp on press with animated Check/Close icon inside thumb!).
 */
@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    accentColor: Color = ToBusThemeTokens.secondaryAccent,
    interactionSource: MutableInteractionSource? = null,
    /** A finger dragged the thumb across. A row that is itself the button passes null as [onCheckedChange] and its action here. */
    onSwiped: ((Boolean) -> Unit)? = onCheckedChange,
) {
    if (ToBusThemeTokens.isExpressive) {
        MaterialExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            externalInteractionSource = interactionSource,
            onSwiped = onSwiped,
        )
        return
    }

    val view = LocalView.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isReducedMotion = LocalToBusReducedMotion.current
    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by resolvedInteractionSource.collectIsPressedAsState()

    val thumbTravelPx = remember(density) { with(density) { 22.dp.toPx() } }
    val drop = rememberSlidingDrop(if (checked) 1 else 0, count = 2)
    // Follows the thumb while a finger drags it; the setting itself is [checked]
    val isOn = drop.shownIndex == 1
    val thumbScaleXState = animateFloatAsState(
        targetValue = if (pressed && !isReducedMotion) 1.10f else 1f,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
        label = "liquid_switch_thumb_scale_x",
    )
    val thumbScaleYState = animateFloatAsState(
        targetValue = if (pressed && !isReducedMotion) 0.90f else 1f,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
        label = "liquid_switch_thumb_scale_y",
    )
    val dotScaleState = animateFloatAsState(
        targetValue = if (isOn) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
        label = "liquid_switch_dot_scale",
    )
    val colorSpec = liquidGlassEffectsSpec<Color>(200)
    val trackTopColor by animateColorAsState(
        targetValue = if (isOn) accentColor.copy(alpha = 0.44f) else GlassPillFill,
        animationSpec = colorSpec,
        label = "liquid_switch_track_top",
    )
    val trackBottomColor by animateColorAsState(
        targetValue = if (isOn) accentColor.copy(alpha = 0.24f) else GlassRowFill,
        animationSpec = colorSpec,
        label = "liquid_switch_track_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (isOn) accentColor.copy(alpha = 0.88f) else GlassRowBorder,
        animationSpec = colorSpec,
        label = "liquid_switch_rim_bottom",
    )

    val containerMod = if (onCheckedChange != null) {
        modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = resolvedInteractionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
    } else {
        modifier
    }

    Box(
        modifier = containerMod.swipesTheSwitch(drop, thumbTravelPx, onSwiped),
        contentAlignment = Alignment.Center,
    ) {
        val trackBrush = remember(trackTopColor, trackBottomColor) {
            Brush.verticalGradient(listOf(trackTopColor, trackBottomColor))
        }
        val rimBrush = remember(isOn, rimBottomColor) {
            glassRim(
                lit = Color.White.copy(alpha = if (isOn) 0.78f else 0.46f),
                side = rimBottomColor,
                thrown = Color.White.copy(alpha = if (isOn) 0.34f else 0.20f),
            )
        }
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(PillShape)
                .background(trackBrush, PillShape)
                .liquidGlassSpecularPress(
                    interactionSource = resolvedInteractionSource,
                    tint = accentColor,
                    pressAlpha = 0.20f,
                    hoverAlpha = 0.08f,
                )
                .border(
                    width = if (isOn) 1.25.dp else 1.dp,
                    brush = rimBrush,
                    shape = PillShape,
                )
                .padding(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        val rawOffset = drop.thumbPosition * thumbTravelPx
                        translationX = if (isRtl) -rawOffset else rawOffset
                        scaleX = thumbScaleXState.value * drop.thumbWidth
                        scaleY = thumbScaleYState.value
                        shadowElevation = 4.dp.toPx()
                        shape = CircleShape
                        clip = true
                    }
                    .background(
                        if (isOn) SwitchThumbCheckedBrush else SwitchThumbUncheckedBrush,
                        CircleShape,
                    )
                    .border(
                        width = 0.9.dp,
                        brush = if (isOn) {
                            liquidGlassRimBrush(topAlpha = 0.95f, midAlpha = 0.55f, bottomAlpha = 0.72f)
                        } else {
                            liquidGlassRimBrush(topAlpha = 0.72f, midAlpha = 0.28f, bottomAlpha = 0.42f)
                        },
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer {
                            val s = dotScaleState.value
                            scaleX = s
                            scaleY = s
                            alpha = s.coerceIn(0f, 1f)
                        }
                        .background(accentColor.copy(alpha = 0.72f), CircleShape),
                )
            }
        }
    }
}

@Composable
private fun MaterialExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    externalInteractionSource: MutableInteractionSource? = null,
    onSwiped: ((Boolean) -> Unit)? = onCheckedChange,
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = externalInteractionSource ?: remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val drop = rememberSlidingDrop(if (checked) 1 else 0, count = 2)
    val isOn = drop.shownIndex == 1

    val trackWidth = 54.dp
    val trackHeight = 32.dp
    val thumbDiameter by animateDpAsState(
        targetValue = when {
            pressed || drop.heldIndex >= 0 -> 27.dp
            isOn -> 24.dp
            else -> 18.dp
        },
        animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
        label = "expressive_switch_thumb_size",
    )
    // Center of thumb moves from 16dp (start) to 38dp (end) inside 54dp track
    val thumbRestPx = with(density) { 16.dp.toPx() }
    val thumbTravelPx = with(density) { 22.dp.toPx() }
    val trackColor by animateColorAsState(
        targetValue = if (isOn) cs.primary else cs.surfaceContainerHighest,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "expressive_switch_track",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isOn) cs.primary else cs.outline,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "expressive_switch_border",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isOn) cs.onPrimary else cs.outline,
        animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
        label = "expressive_switch_thumb",
    )
    val iconScaleState = animateFloatAsState(
        targetValue = if (isOn) 1f else 0.76f,
        animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
        label = "expressive_switch_icon_scale",
    )

    val containerMod = if (onCheckedChange != null) {
        modifier
            .defaultMinSize(minWidth = 54.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
    } else {
        modifier
    }

    Box(
        modifier = containerMod.swipesTheSwitch(drop, thumbTravelPx, onSwiped),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(PillShape)
                .background(trackColor, PillShape)
                .then(
                    if (isOn) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 2.dp,
                            color = borderColor,
                            shape = PillShape,
                        )
                    },
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            val halfThumbPx = with(density) { (thumbDiameter / 2f).toPx() }
            Box(
                modifier = Modifier
                    .size(thumbDiameter)
                    .graphicsLayer {
                        val x = thumbRestPx + drop.thumbPosition * thumbTravelPx - halfThumbPx
                        // Alignment.CenterStart already anchors at the right edge in RTL,
                        // so moving toward the end edge requires negating the offset.
                        translationX = if (isRtl) -x else x
                        scaleX = drop.thumbWidth
                    }
                    .background(thumbColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isOn) Icons.Rounded.Check else Icons.Rounded.Close,
                    contentDescription = null,
                    tint = if (isOn) cs.primary else cs.surfaceContainerHighest,
                    modifier = Modifier
                        .size(if (isOn) 15.dp else 11.dp)
                        .graphicsLayer {
                            val s = iconScaleState.value
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }
    }
}

/** The thumb can be dragged across like the drop of a selector: a swipe on a switch did nothing at all before. */
@Composable
private fun Modifier.swipesTheSwitch(drop: SlidingDropState, travelPx: Float, onSwiped: ((Boolean) -> Unit)?): Modifier =
    if (onSwiped == null) {
        this
    } else {
        dragsTheDrop(
            state = drop,
            stepPx = travelPx,
            landingHaptic = { if (it == 1) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF },
        ) { onSwiped(it == 1) }
    }

private val GlassCheckboxShape = RoundedCornerShape(8.dp)

/**
 * Dual-mode Checkbox:
 * - LIQUID_GLASS: Translucent glass checkbox with specular top rim.
 * - MATERIAL_EXPRESSIVE: Bold M3 Expressive checkbox with bouncy shape-morph on press.
 */
@Composable
fun LiquidGlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    accentColor: Color = ToBusThemeTokens.secondaryAccent,
    indeterminate: Boolean = false,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val view = LocalView.current
    val isActive = checked || indeterminate
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val interactiveModifier = if (onCheckedChange != null) {
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
    } else {
        modifier.size(24.dp)
    }

    if (isExpressive) {
        val cs = MaterialTheme.colorScheme
        val isReducedMotion = LocalToBusReducedMotion.current
        val boxScale by animateFloatAsState(
            targetValue = if (pressed && !isReducedMotion) 0.86f else 1f,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_checkbox_scale",
        )
        val cornerRadius by animateDpAsState(
            targetValue = if (pressed && !isReducedMotion) 12.dp else if (isActive) 8.dp else 6.dp,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_checkbox_corner",
        )
        val checkProgress by animateFloatAsState(
            targetValue = if (isActive) 1f else 0f,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_checkbox_progress",
        )
        val bgColor by animateColorAsState(
            targetValue = if (isActive) cs.primary else Color.Transparent,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_checkbox_bg",
        )
        val borderColor by animateColorAsState(
            targetValue = if (isActive) cs.primary else cs.outline,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_checkbox_border",
        )
        val shape = RoundedCornerShape(cornerRadius)

        Box(
            modifier = interactiveModifier,
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = boxScale
                        scaleY = boxScale
                    }
                    .background(bgColor, shape)
                    .border(2.dp, borderColor, shape),
                contentAlignment = Alignment.Center,
            ) {
                if (checkProgress > 0.05f) {
                    if (indeterminate && !checked) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(2.5.dp)
                                .graphicsLayer {
                                    alpha = checkProgress.coerceIn(0f, 1f)
                                    scaleX = checkProgress.coerceIn(0f, 1.15f)
                                }
                                .background(cs.onPrimary, CircleShape),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = cs.onPrimary,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    alpha = checkProgress.coerceIn(0f, 1f)
                                    val s = (0.5f + 0.5f * checkProgress).coerceIn(0f, 1.22f)
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                }
            }
        }
        return
    }

    val isReducedMotion = LocalToBusReducedMotion.current
    val boxScale by animateFloatAsState(
        targetValue = if (pressed && !isReducedMotion) 0.90f else 1f,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
        label = "liquid_checkbox_scale",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
        label = "liquid_checkbox_progress",
    )
    val checkboxColorSpec = liquidGlassEffectsSpec<Color>(200)
    val fillTopColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.46f) else GlassPillFill,
        animationSpec = checkboxColorSpec,
        label = "liquid_checkbox_fill_top",
    )
    val fillBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.24f) else GlassRowFill,
        animationSpec = checkboxColorSpec,
        label = "liquid_checkbox_fill_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.90f) else GlassRowBorder,
        animationSpec = checkboxColorSpec,
        label = "liquid_checkbox_rim_bottom",
    )

    val fillBrush = remember(fillTopColor, fillBottomColor) {
        Brush.verticalGradient(listOf(fillTopColor, fillBottomColor))
    }
    val sheenBrush = remember(isActive) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (isActive) 0.26f else 0.12f),
                Color.Transparent,
            ),
        )
    }
    val rimBrush = remember(isActive, rimBottomColor) {
        glassRim(
            lit = Color.White.copy(alpha = if (isActive) 0.88f else 0.50f),
            side = rimBottomColor,
            thrown = Color.White.copy(alpha = if (isActive) 0.36f else 0.20f),
        )
    }

    Box(
        modifier = interactiveModifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = boxScale
                    scaleY = boxScale
                }
                .clip(GlassCheckboxShape)
                .background(fillBrush, GlassCheckboxShape)
                .background(sheenBrush, GlassCheckboxShape)
                .liquidGlassSpecularPress(
                    interactionSource = interactionSource,
                    tint = accentColor,
                    pressAlpha = 0.24f,
                    hoverAlpha = 0.08f,
                )
                .border(
                    width = if (isActive) 1.25.dp else 1.dp,
                    brush = rimBrush,
                    shape = GlassCheckboxShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checkProgress > 0.05f) {
                if (indeterminate && !checked) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(2.2.dp)
                            .graphicsLayer {
                                alpha = checkProgress.coerceIn(0f, 1f)
                                scaleX = (0.6f + 0.4f * checkProgress).coerceIn(0f, 1.15f)
                            }
                            .background(Color.White, CircleShape),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(15.dp)
                            .graphicsLayer {
                                alpha = checkProgress.coerceIn(0f, 1f)
                                val s = (0.55f + 0.45f * checkProgress).coerceIn(0f, 1.18f)
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }
    }
}

private val ShimmerGradientColors = listOf(
    OverlayShimmerBase,
    OverlayShimmerHighlight,
    OverlayShimmerBase,
)

private val GlassShimmerBaseBrush: Brush = Brush.linearGradient(
    colors = ShimmerGradientColors,
    start = Offset(-170f, -110f),
    end = Offset(170f, 110f),
)

/**
 * Lightweight static-identity shimmer base brush that adapts to Liquid Glass and Material Expressive
 * without triggering per-frame recomposition in callers. [GlassShimmerBox] animates the sheen band
 * purely inside the draw phase.
 */
@Composable
fun rememberGlassShimmerBrush(): Brush {
    val isExpressive = ToBusThemeTokens.isExpressive
    val base = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else OverlayShimmerBase
    if (LocalToBusReducedMotion.current) {
        return remember(base) { SolidColor(base) }
    }
    if (!isExpressive) {
        return GlassShimmerBaseBrush
    }
    val highlight = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(base, highlight) {
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(-170f, -110f),
            end = Offset(170f, 110f),
        )
    }
}

@Composable
fun GlassShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    brush: Brush? = null,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val base = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else OverlayShimmerBase
    val highlight = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else OverlayShimmerHighlight
    val borderMod = if (isExpressive) {
        Modifier
    } else {
        Modifier.border(1.dp, Color(0x18FFFFFF), shape)
    }
    if (isReducedMotion) {
        val staticBrush = brush ?: rememberGlassShimmerBrush()
        Box(
            modifier = modifier
                .background(staticBrush, shape)
                .then(borderMod),
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "widget_glass_shimmer")
    val shiftState = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "widget_shimmer_shift",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawWithCache {
                val bandW = (size.width * 0.65f).coerceAtLeast(160f)
                val dy = size.height.coerceAtLeast(40f) * 0.45f
                val slantPad = ((size.height * dy) / bandW).coerceAtLeast(dy) + 4f
                val totalW = bandW + slantPad * 2f
                val sheenColors = listOf(Color.Transparent, highlight, Color.Transparent)
                val sheenBrush = Brush.linearGradient(
                    colors = sheenColors,
                    start = Offset(slantPad, 0f),
                    end = Offset(slantPad + bandW, dy),
                )
                val bandSize = Size(totalW, size.height)
                onDrawBehind {
                    if (brush != null) {
                        drawRect(brush = brush)
                    } else {
                        drawRect(color = base)
                    }
                    val norm = ((shiftState.value + 1f) / 2.6f).coerceIn(0f, 1f)
                    val travelX = norm * (size.width + totalW) - totalW
                    translate(left = travelX, top = 0f) {
                        drawRect(
                            brush = sheenBrush,
                            topLeft = Offset.Zero,
                            size = bandSize,
                        )
                    }
                }
            }
            .then(borderMod),
    )
}

enum class LightHapticKind {
    /** Feather-light micro-impulse for tabs, direction filters, and secondary pills. */
    TAP_SOFT,
    /** Ultra-fine mechanical detent for scroll-wheel time pickers and stepped sliders. */
    WHEEL_TICK,
    /** Crisp single-impulse click when locking onto a bus/tram on the map or bottom pill. */
    SELECT_BUS,
    /** Discrete step tick when switching to another stop or scrolling arrivals. */
    SWITCH_STOP,
    /** Ascending two-note confirmation pulse when enabling a switch or alert. */
    TOGGLE_ON,
    /** Soft release tick when disabling a switch or removing a favorite. */
    TOGGLE_OFF,
    /** Warm celebratory double micro-pulse when starring a favorite line or stop. */
    FAVORITE_ADD,
    /** Crisp mechanical confirmation for saving an alert, completing refresh, or export. */
    SUCCESS,
    /** Subtle lift impulse when blooming open a sheet, dialog, or Dynamic Island card. */
    SHEET_OPEN,
    /** Soft settle click when collapsing a popup or snapping a sheet closed. */
    SHEET_CLOSE,
    /** Crisp, understated two-note brass lever pulse when tapping a tram miniature. */
    TRAM_BELL,
    /** Distinct double-pulse feedback when an action reports unavailable GPS or an alert notice. */
    ALERT_NOTICE,
}

private object ToBusHapticSynthesizer {
    private data class VibratorCapabilities(
        val hasAmplitudeControl: Boolean,
        val hasLowTick: Boolean,
        val hasTick: Boolean,
        val hasClick: Boolean,
        val hasThud: Boolean,
        val hasQuickRise: Boolean,
    )

    private val lock = Any()
    private val capabilityCache = WeakHashMap<Vibrator, VibratorCapabilities>()
    @Volatile
    private var cachedVibrator: Vibrator? = null
    @Volatile
    private var vibratorResolved: Boolean = false

    private val touchVibrationAttributes: VibrationAttributes by lazy(LazyThreadSafetyMode.PUBLICATION) {
        VibrationAttributes.Builder()
            .setUsage(VibrationAttributes.USAGE_TOUCH)
            .build()
    }

    @Suppress("DEPRECATION")
    private val legacyHapticAudioAttributes: AudioAttributes by lazy(LazyThreadSafetyMode.PUBLICATION) {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        if (vibratorResolved) return cachedVibrator
        synchronized(lock) {
            if (vibratorResolved) return cachedVibrator
            val appContext = context.applicationContext ?: context
            val resolved = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    manager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            }.getOrNull()?.takeIf { runCatching { it.hasVibrator() }.getOrDefault(false) }
            cachedVibrator = resolved
            vibratorResolved = true
            return resolved
        }
    }

    private fun capabilitiesFor(vib: Vibrator): VibratorCapabilities {
        synchronized(lock) {
            capabilityCache[vib]?.let { return it }
        }
        val hasAmplitude = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            runCatching { vib.hasAmplitudeControl() }.getOrDefault(false)
        var hasLowTick = false
        var hasTick = false
        var hasClick = false
        var hasThud = false
        var hasQuickRise = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val primitives = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                )
            } else {
                intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                )
            }
            val flags = runCatching { vib.arePrimitivesSupported(*primitives) }.getOrNull()
            if (flags != null && flags.size >= 3) {
                hasLowTick = flags[0]
                hasTick = flags[1]
                hasClick = flags[2]
                if (flags.size >= 5) {
                    hasThud = flags[3]
                    hasQuickRise = flags[4]
                }
            } else {
                hasLowTick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
                }.getOrDefault(false)
                hasTick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)
                }.getOrDefault(false)
                hasClick = runCatching {
                    vib.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
                }.getOrDefault(false)
            }
        }
        return VibratorCapabilities(
            hasAmplitudeControl = hasAmplitude,
            hasLowTick = hasLowTick,
            hasTick = hasTick,
            hasClick = hasClick,
            hasThud = hasThud,
            hasQuickRise = hasQuickRise,
        ).also { caps ->
            synchronized(lock) {
                capabilityCache[vib] = caps
            }
        }
    }

    private fun isSystemHapticsEnabled(view: View, context: Context): Boolean {
        if (!view.isHapticFeedbackEnabled) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
        return runCatching {
            @Suppress("DEPRECATION")
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
        }.getOrDefault(true)
    }

    @SuppressLint("MissingPermission")
    private fun dispatchEffect(vib: Vibrator, effect: VibrationEffect): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vib.vibrate(effect, touchVibrationAttributes)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vib.vibrate(effect, legacyHapticAudioAttributes)
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(effect)
        }
        true
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun play(view: View, kind: LightHapticKind) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return

        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            val composed = runCatching { buildComposition(caps, kind) }.getOrNull()
            if (composed != null && dispatchEffect(vib, composed)) return
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val effect = runCatching { buildWaveformFallback(caps, kind) }.getOrNull()
            if (effect != null && dispatchEffect(vib, effect)) return
        }
        view.performHapticFeedback(fallbackViewConstant(kind))
    }

    private fun buildComposition(caps: VibratorCapabilities, kind: LightHapticKind): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val hasLowTick = caps.hasLowTick
        val hasTick = caps.hasTick
        val hasClick = caps.hasClick
        if (!hasLowTick && !hasTick && !hasClick) return null

        val lowTick = when {
            hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        val tick = when {
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_CLICK
        }
        val click = when {
            hasClick -> VibrationEffect.Composition.PRIMITIVE_CLICK
            hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
            else -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        }

        val comp = VibrationEffect.startComposition()
        when (kind) {
            LightHapticKind.WHEEL_TICK -> comp.addPrimitive(lowTick, 0.26f)
            LightHapticKind.TAP_SOFT -> comp.addPrimitive(lowTick, 0.36f)
            LightHapticKind.SELECT_BUS -> comp.addPrimitive(click, 0.64f)
            LightHapticKind.SWITCH_STOP -> comp.addPrimitive(tick, 0.48f)
            LightHapticKind.TOGGLE_ON -> {
                comp.addPrimitive(lowTick, 0.34f)
                comp.addPrimitive(click, 0.66f, 18)
            }
            LightHapticKind.TOGGLE_OFF -> comp.addPrimitive(lowTick, 0.38f)
            LightHapticKind.FAVORITE_ADD -> {
                comp.addPrimitive(tick, 0.50f)
                comp.addPrimitive(click, 0.72f, 30)
            }
            LightHapticKind.SUCCESS -> {
                comp.addPrimitive(tick, 0.46f)
                comp.addPrimitive(click, 0.76f, 26)
            }
            LightHapticKind.SHEET_OPEN -> comp.addPrimitive(lowTick, 0.44f)
            LightHapticKind.SHEET_CLOSE -> comp.addPrimitive(lowTick, 0.28f)
            LightHapticKind.TRAM_BELL -> {
                comp.addPrimitive(tick, 0.46f)
                comp.addPrimitive(tick, 0.32f, 74)
            }
            LightHapticKind.ALERT_NOTICE -> {
                comp.addPrimitive(click, 0.74f)
                comp.addPrimitive(click, 0.54f, 48)
            }
        }
        return comp.compose()
    }

    private fun buildWaveformFallback(caps: VibratorCapabilities, kind: LightHapticKind): VibrationEffect {
        val ampControl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && caps.hasAmplitudeControl
        fun oneShot(ms: Long, amp: Int): VibrationEffect =
            VibrationEffect.createOneShot(ms, if (ampControl) amp.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE)

        fun wave(timings: LongArray, amps: IntArray): VibrationEffect =
            if (ampControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }

        return when (kind) {
            LightHapticKind.WHEEL_TICK -> oneShot(5L, 30)
            LightHapticKind.TAP_SOFT -> oneShot(7L, 42)
            LightHapticKind.SELECT_BUS -> oneShot(12L, 108)
            LightHapticKind.SWITCH_STOP -> oneShot(9L, 72)
            LightHapticKind.TOGGLE_ON -> wave(longArrayOf(0L, 6L, 18L, 12L), intArrayOf(0, 52, 0, 118))
            LightHapticKind.TOGGLE_OFF -> oneShot(8L, 48)
            LightHapticKind.FAVORITE_ADD -> wave(longArrayOf(0L, 9L, 28L, 14L), intArrayOf(0, 76, 0, 132))
            LightHapticKind.SUCCESS -> wave(longArrayOf(0L, 8L, 24L, 14L), intArrayOf(0, 70, 0, 138))
            LightHapticKind.SHEET_OPEN -> oneShot(9L, 58)
            LightHapticKind.SHEET_CLOSE -> oneShot(6L, 36)
            LightHapticKind.TRAM_BELL -> wave(longArrayOf(0L, 6L, 74L, 5L), intArrayOf(0, 74, 0, 50))
            LightHapticKind.ALERT_NOTICE -> wave(longArrayOf(0L, 14L, 46L, 12L), intArrayOf(0, 138, 0, 96))
        }
    }

    private fun fallbackViewConstant(kind: LightHapticKind): Int = when (kind) {
        LightHapticKind.WHEEL_TICK,
        LightHapticKind.TAP_SOFT,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.SELECT_BUS -> HapticFeedbackConstants.CONTEXT_CLICK
        LightHapticKind.SWITCH_STOP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.TOGGLE_ON,
        LightHapticKind.FAVORITE_ADD,
        LightHapticKind.SUCCESS,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        LightHapticKind.TOGGLE_OFF,
        LightHapticKind.SHEET_CLOSE,
        -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_END
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.SHEET_OPEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.GESTURE_START
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        LightHapticKind.TRAM_BELL -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        LightHapticKind.ALERT_NOTICE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
    }
    @SuppressLint("MissingPermission")
    fun playResistanceCreak(view: View, tension: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val t = tension.coerceIn(0f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val lead = when {
                        caps.hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                        caps.hasTick -> VibrationEffect.Composition.PRIMITIVE_TICK
                        else -> VibrationEffect.Composition.PRIMITIVE_CLICK
                    }
                    comp.addPrimitive(lead, (0.48f + t * 0.42f).coerceIn(0.48f, 0.90f))
                    val stopper = when {
                        caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                            VibrationEffect.Composition.PRIMITIVE_THUD
                        caps.hasLowTick -> VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                        caps.hasClick -> VibrationEffect.Composition.PRIMITIVE_CLICK
                        else -> VibrationEffect.Composition.PRIMITIVE_TICK
                    }
                    comp.addPrimitive(stopper, (0.55f + t * 0.45f).coerceIn(0.55f, 1.0f), 16)
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val amp = (110 + t * 135f).toInt().coerceIn(110, 245)
            val timings = longArrayOf(0L, 14L, 14L, 16L + (t * 10f).toLong())
            val amps = intArrayOf(0, (amp * 0.72f).toInt(), 0, amp)
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(fallbackConst)
    }

    @SuppressLint("MissingPermission")
    fun playRubberSnapBack(view: View, tension: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val t = tension.coerceIn(0.15f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(
                            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                            (0.58f + t * 0.34f).coerceIn(0.58f, 0.92f),
                        )
                    } else {
                        val lead = if (caps.hasClick) {
                            VibrationEffect.Composition.PRIMITIVE_CLICK
                        } else {
                            VibrationEffect.Composition.PRIMITIVE_TICK
                        }
                        comp.addPrimitive(lead, (0.62f + t * 0.30f).coerceIn(0.62f, 0.92f))
                    }
                    val mid = if (caps.hasTick) {
                        VibrationEffect.Composition.PRIMITIVE_TICK
                    } else {
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    }
                    comp.addPrimitive(mid, (0.48f + t * 0.24f).coerceIn(0.48f, 0.72f), 28)
                    if (caps.hasLowTick) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.36f, 26)
                    }
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val timings = longArrayOf(0L, 18L, 26L, 14L, 24L, 10L)
            val amps = intArrayOf(
                0,
                (145 + t * 95f).toInt().coerceIn(145, 240),
                0,
                (105 + t * 65f).toInt().coerceIn(105, 170),
                0,
                75,
            )
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    }

    @SuppressLint("MissingPermission")
    fun playEasterEggTensionPulse(view: View, progress: Float) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val p = progress.coerceIn(0f, 1f)
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasLowTick || caps.hasTick || caps.hasClick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    val tick = VibrationEffect.Composition.PRIMITIVE_TICK
                    val click = VibrationEffect.Composition.PRIMITIVE_CLICK
                    val quickRise = VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                    val hasThud = caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    when {
                        // Stage 4 (84%-100%): intense pre-detonation double-rumble + rising snap
                        p >= 0.84f -> {
                            val strain = ((p - 0.84f) / 0.16f).coerceIn(0f, 1f)
                            val heavy = if (hasThud) VibrationEffect.Composition.PRIMITIVE_THUD else if (caps.hasClick) click else tick
                            if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                comp.addPrimitive(quickRise, (0.76f + strain * 0.24f).coerceIn(0.76f, 1f))
                                comp.addPrimitive(heavy, (0.88f + strain * 0.12f).coerceIn(0.88f, 1f), 12)
                            } else {
                                comp.addPrimitive(if (caps.hasClick) click else tick, (0.86f + strain * 0.14f).coerceIn(0.86f, 1f))
                                comp.addPrimitive(heavy, 1.0f, 12)
                            }
                        }
                        // Stage 3 (62%-84%): taut weighted straining thud
                        p >= 0.62f -> {
                            val stage = ((p - 0.62f) / 0.22f).coerceIn(0f, 1f)
                            val lead = if (caps.hasLowTick) lowTick else if (caps.hasTick) tick else click
                            val stopper = if (hasThud) VibrationEffect.Composition.PRIMITIVE_THUD else if (caps.hasClick) click else tick
                            comp.addPrimitive(lead, (0.58f + stage * 0.30f).coerceIn(0.58f, 0.88f))
                            comp.addPrimitive(stopper, (0.68f + stage * 0.28f).coerceIn(0.68f, 0.96f), 14)
                        }
                        // Stage 2 (34%-62%): playful curious ratchet double-click
                        p >= 0.34f -> {
                            val stage = ((p - 0.34f) / 0.28f).coerceIn(0f, 1f)
                            val tPrim = if (caps.hasTick) tick else if (caps.hasLowTick) lowTick else click
                            val cPrim = if (caps.hasClick) click else tPrim
                            comp.addPrimitive(tPrim, (0.38f + stage * 0.26f).coerceIn(0.38f, 0.64f))
                            comp.addPrimitive(cPrim, (0.44f + stage * 0.28f).coerceIn(0.44f, 0.72f), 16)
                        }
                        // Stage 1 (0%-34%): whisper-soft curiosity micro-detent
                        else -> {
                            val stage = (p / 0.34f).coerceIn(0f, 1f)
                            val soft = if (caps.hasLowTick) lowTick else if (caps.hasTick) tick else click
                            comp.addPrimitive(soft, (0.24f + stage * 0.24f).coerceIn(0.24f, 0.48f))
                        }
                    }
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            val amp = (58 + (p * p) * 197f).toInt().coerceIn(58, 255)
            val timings = if (p >= 0.62f) {
                longArrayOf(0L, 12L + (p * 10f).toLong(), 10L, 14L + (p * 14f).toLong())
            } else {
                longArrayOf(0L, 8L + (p * 10f).toLong())
            }
            val amps = if (p >= 0.62f) {
                intArrayOf(0, (amp * 0.76f).toInt().coerceAtLeast(60), 0, amp)
            } else {
                intArrayOf(0, amp)
            }
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = when {
            p >= 0.78f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> HapticFeedbackConstants.REJECT
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(fallbackConst)
    }

    @SuppressLint("MissingPermission")
    fun playOverscrollBreakBurst(view: View) {
        val context = view.context ?: return
        if (!isSystemHapticsEnabled(view, context)) return
        val vib = resolveVibrator(context)
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val caps = capabilitiesFor(vib)
            if (caps.hasClick || caps.hasTick || caps.hasLowTick) {
                val composed = runCatching {
                    val comp = VibrationEffect.startComposition()
                    val tick = VibrationEffect.Composition.PRIMITIVE_TICK
                    val lowTick = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                    val click = VibrationEffect.Composition.PRIMITIVE_CLICK
                    // 1. Taut snap-charge right into detonation
                    if (caps.hasQuickRise && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 1.0f)
                    } else if (caps.hasTick) {
                        comp.addPrimitive(tick, 0.90f)
                    }
                    // 2. Full-power resonant BOOM thud + crisp cork-pop crack
                    if (caps.hasThud && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        comp.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 14)
                    } else if (caps.hasClick) {
                        comp.addPrimitive(click, 1.0f, 14)
                    }
                    val pop = when {
                        caps.hasClick -> click
                        caps.hasTick -> tick
                        else -> lowTick
                    }
                    comp.addPrimitive(pop, 1.0f, 22)
                    // 3. Celebratory confetti-sparkle flutter trailing off smoothly
                    val sparkle = when {
                        caps.hasTick -> tick
                        caps.hasLowTick -> lowTick
                        else -> click
                    }
                    comp.addPrimitive(sparkle, 0.84f, 34)
                    comp.addPrimitive(sparkle, 0.64f, 30)
                    if (caps.hasLowTick) {
                        comp.addPrimitive(lowTick, 0.48f, 34)
                    } else {
                        comp.addPrimitive(sparkle, 0.44f, 34)
                    }
                    comp.addPrimitive(sparkle, 0.34f, 38)
                    comp.compose()
                }.getOrNull()
                if (composed != null && dispatchEffect(vib, composed)) return
            }
        }
        if (vib != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val caps = capabilitiesFor(vib)
            // Snap -> BOOM -> Pop -> Sparkling confetti cascade
            val timings = longArrayOf(0L, 18L, 12L, 52L, 20L, 24L, 30L, 14L, 28L, 11L, 34L, 9L)
            val amps = intArrayOf(0, 215, 0, 255, 0, 235, 0, 175, 0, 130, 0, 85)
            val effect = if (caps.hasAmplitudeControl) {
                VibrationEffect.createWaveform(timings, amps, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            if (dispatchEffect(vib, effect)) return
        }
        val fallbackConst = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(fallbackConst)
    }
}

/**
 * Triggers a precision hardware haptic signature tailored for linear resonant actuators (HD haptics)
 * via Android 11+ [VibrationEffect.Composition] primitives, with calibrated waveform and
 * [View.performHapticFeedback] fallbacks while automatically respecting system settings.
 */
fun performLightHaptic(view: View, kind: LightHapticKind) {
    lastLightHapticKind = kind
    noteHapticRequest()
    ToBusHapticSynthesizer.play(view, kind)
}

/** Haptics asked so far, even if the phone has them off. Main thread only, like every tap. */
internal var lightHapticRequests: Int = 0
    private set

/** Last haptic kind requested through [performLightHaptic], for deterministic unit/Compose assertions. */
internal var lastLightHapticKind: LightHapticKind? = null
    private set

/**
 * To be called by whoever vibrates without [performLightHaptic], like the introduction. Otherwise [runTapWithHaptic]
 * takes the tap for a mute one and its soft tick cuts the real effect after a millisecond.
 */
internal fun noteHapticRequest() {
    lightHapticRequests++
}

/**
 * Runs a tap and vibrates softly only if the tap did not already vibrate: no button stays mute, and
 * those with their own feeling (favorites, bus selection) are never felt twice.
 */
internal fun runTapWithHaptic(view: View, onClick: () -> Unit) {
    val before = lightHapticRequests
    onClick()
    if (lightHapticRequests == before) performLightHaptic(view, LightHapticKind.TAP_SOFT)
}

/**
 * Taut rubber-band resistance creak matching the boarding-pass validator feel.
 * Escalates smoothly as [tension] climbs from 0f -> 1f.
 */
fun performResistanceCreakHaptic(view: View, tension: Float) {
    ToBusHapticSynthesizer.playResistanceCreak(view, tension)
}

/**
 * Four-stage progressive haptic crescendo tailored for pulling past the bottom of Settings:
 * starts whisper-soft and intensifies into a weighty pre-explosion pulse.
 */
fun performEasterEggTensionHaptic(view: View, progress: Float) {
    ToBusHapticSynthesizer.playEasterEggTensionPulse(view, progress)
}

/**
 * Celebratory detonation + sparkling cascade played when pulling past the resistance limit
 * pops open the secret commuter pass reward.
 */
fun performOverscrollBreakBurstHaptic(view: View) {
    ToBusHapticSynthesizer.playOverscrollBreakBurst(view)
}

/**
 * Elastic spring-rebound thump played when releasing a stretched Dynamic Island card or sheet.
 */
fun performRubberSnapBackHaptic(view: View, tension: Float) {
    ToBusHapticSynthesizer.playRubberSnapBack(view, tension)
}
