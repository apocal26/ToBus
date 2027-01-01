// Dual-mode Liquid Glass and Material Expressive switch with thumb swipe gesture support.
package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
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
