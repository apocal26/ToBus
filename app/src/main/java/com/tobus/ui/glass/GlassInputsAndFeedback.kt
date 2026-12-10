package com.tobus.ui.glass

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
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
) {
    if (ToBusThemeTokens.isExpressive) {
        MaterialExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            externalInteractionSource = interactionSource,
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
    val thumbOffsetPxState = animateFloatAsState(
        targetValue = if (checked) thumbTravelPx else 0f,
        animationSpec = if (isReducedMotion) snap() else spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "liquid_switch_thumb_x",
    )
    val thumbScaleXState = animateFloatAsState(
        targetValue = if (pressed && !isReducedMotion) 1.08f else 1f,
        animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
        label = "liquid_switch_thumb_scale_x",
    )
    val thumbScaleYState = animateFloatAsState(
        targetValue = if (pressed && !isReducedMotion) 0.90f else 1f,
        animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
        label = "liquid_switch_thumb_scale_y",
    )
    val dotScaleState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
        label = "liquid_switch_dot_scale",
    )
    val trackTopColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.42f) else GlassPillFill,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "liquid_switch_track_top",
    )
    val trackBottomColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.24f) else GlassRowFill,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "liquid_switch_track_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.85f) else GlassRowBorder,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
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
        modifier = containerMod,
        contentAlignment = Alignment.Center,
    ) {
        val trackBrush = remember(trackTopColor, trackBottomColor) {
            Brush.verticalGradient(listOf(trackTopColor, trackBottomColor))
        }
        val rimBrush = remember(checked, rimBottomColor) {
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (checked) 0.65f else 0.36f),
                    rimBottomColor,
                ),
            )
        }
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(PillShape)
                .background(trackBrush, PillShape)
                .border(
                    width = if (checked) 1.25.dp else 1.dp,
                    brush = rimBrush,
                    shape = PillShape,
                )
                .padding(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        val rawOffset = thumbOffsetPxState.value
                        translationX = if (isRtl) -rawOffset else rawOffset
                        scaleX = thumbScaleXState.value
                        scaleY = thumbScaleYState.value
                    }
                    .background(
                        if (checked) SwitchThumbCheckedBrush else SwitchThumbUncheckedBrush,
                        CircleShape,
                    )
                    .border(
                        width = 0.8.dp,
                        color = if (checked) Color.White else Color(0x66FFFFFF),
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
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = externalInteractionSource ?: remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val trackWidth = 54.dp
    val trackHeight = 32.dp
    val thumbDiameter by animateDpAsState(
        targetValue = when {
            pressed -> 27.dp
            checked -> 24.dp
            else -> 18.dp
        },
        animationSpec = expressiveFastSpatial(),
        label = "expressive_switch_thumb_size",
    )
    // Center of thumb moves from 16dp (start) to 38dp (end) inside 54dp track
    val thumbCenterXState = animateFloatAsState(
        targetValue = with(density) { (if (checked) 38.dp else 16.dp).toPx() },
        animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "expressive_switch_thumb_x",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) cs.primary else cs.surfaceContainerHighest,
        animationSpec = expressiveDefaultEffects(),
        label = "expressive_switch_track",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) cs.primary else cs.outline,
        animationSpec = expressiveDefaultEffects(),
        label = "expressive_switch_border",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) cs.onPrimary else cs.outline,
        animationSpec = expressiveDefaultEffects(),
        label = "expressive_switch_thumb",
    )
    val iconScaleState = animateFloatAsState(
        targetValue = if (checked) 1f else 0.76f,
        animationSpec = expressiveFastSpatial(),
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
        modifier = containerMod,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .clip(PillShape)
                .background(trackColor, PillShape)
                .then(
                    if (checked) {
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
                        val x = thumbCenterXState.value - halfThumbPx
                        // Alignment.CenterStart already anchors at the right edge in RTL,
                        // so moving toward the end edge requires negating the offset.
                        translationX = if (isRtl) -x else x
                    }
                    .background(thumbColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                    contentDescription = null,
                    tint = if (checked) cs.primary else cs.surfaceContainerHighest,
                    modifier = Modifier
                        .size(if (checked) 15.dp else 11.dp)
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
        val boxScale by animateFloatAsState(
            targetValue = if (pressed) 0.86f else 1f,
            animationSpec = expressiveFastSpatial(),
            label = "exp_checkbox_scale",
        )
        val cornerRadius by animateDpAsState(
            targetValue = if (pressed) 12.dp else if (isActive) 8.dp else 6.dp,
            animationSpec = expressiveFastSpatial(),
            label = "exp_checkbox_corner",
        )
        val checkProgress by animateFloatAsState(
            targetValue = if (isActive) 1f else 0f,
            animationSpec = expressiveFastSpatial(),
            label = "exp_checkbox_progress",
        )
        val bgColor by animateColorAsState(
            targetValue = if (isActive) cs.primary else Color.Transparent,
            animationSpec = expressiveDefaultEffects(),
            label = "exp_checkbox_bg",
        )
        val borderColor by animateColorAsState(
            targetValue = if (isActive) cs.primary else cs.outline,
            animationSpec = expressiveDefaultEffects(),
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

    val boxScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = glassTactileSpring(),
        label = "liquid_checkbox_scale",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
        label = "liquid_checkbox_progress",
    )
    val fillTopColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.44f) else GlassPillFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_fill_top",
    )
    val fillBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.22f) else GlassRowFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_fill_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.88f) else GlassRowBorder,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_rim_bottom",
    )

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
                .background(
                    Brush.verticalGradient(listOf(fillTopColor, fillBottomColor)),
                    GlassCheckboxShape,
                )
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isActive) 0.24f else 0.10f),
                            Color.Transparent,
                        ),
                    ),
                    GlassCheckboxShape,
                )
                .border(
                    width = if (isActive) 1.25.dp else 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isActive) 0.72f else 0.36f),
                            rimBottomColor,
                        ),
                    ),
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

/**
 * Lightweight animated diagonal shimmer brush that adapts to Liquid Glass and Material Expressive.
 */
@Composable
fun rememberGlassShimmerBrush(): Brush {
    val isExpressive = ToBusThemeTokens.isExpressive
    val base = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else OverlayShimmerBase
    val highlight = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else OverlayShimmerHighlight

    if (LocalToBusReducedMotion.current) {
        return remember(base) { SolidColor(base) }
    }
    val colors = remember(base, highlight, isExpressive) {
        if (isExpressive) listOf(base, highlight, base) else ShimmerGradientColors
    }
    val transition = rememberInfiniteTransition(label = "widget_glass_shimmer")
    val shift by transition.animateFloat(
        initialValue = -320f,
        targetValue = 960f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "widget_shimmer_shift",
    )
    return Brush.linearGradient(
        colors = colors,
        start = Offset(shift, shift * 0.45f),
        end = Offset(shift + 340f, shift * 0.45f + 220f),
    )
}

@Composable
fun GlassShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    brush: Brush = rememberGlassShimmerBrush(),
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    Box(
        modifier = modifier
            .background(brush, shape)
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.dp, Color(0x18FFFFFF), shape)
                },
            ),
    )
}

enum class LightHapticKind {
    /** Feather-light micro-impulse for tabs, direction filters, and secondary pills. */
    TAP_SOFT,
    /** Crisp single-impulse click when locking onto a bus/tram on the map or bottom pill. */
    SELECT_BUS,
    /** Discrete step tick when switching to another stop or scrolling arrivals. */
    SWITCH_STOP,
    /** Ascending confirmation pulse when enabling a switch, favorite star, or alert. */
    TOGGLE_ON,
    /** Soft release tick when disabling a switch or removing a favorite. */
    TOGGLE_OFF,
    /** Subtle lift impulse when blooming open a sheet, dialog, or Dynamic Island card. */
    SHEET_OPEN,
    /** Soft settle click when collapsing a popup or snapping a sheet closed. */
    SHEET_CLOSE,
    /** Distinct double-pulse feedback when an action reports unavailable GPS or an alert notice. */
    ALERT_NOTICE,
}

/**
 * Triggers a subtle, zero-permission hardware haptic primitive tailored for devices
 * with linear resonant actuators (HD haptics), while automatically respecting system settings.
 */
fun performLightHaptic(view: View, kind: LightHapticKind) {
    val constant = when (kind) {
        LightHapticKind.TAP_SOFT -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.SELECT_BUS -> HapticFeedbackConstants.CONTEXT_CLICK
        LightHapticKind.SWITCH_STOP -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.TOGGLE_ON -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
        }
        LightHapticKind.TOGGLE_OFF -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_END
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.SHEET_OPEN -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_START
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        }
        LightHapticKind.SHEET_CLOSE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_END
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.ALERT_NOTICE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
    }
    view.performHapticFeedback(constant)
}
