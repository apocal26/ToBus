// Dual-mode Liquid Glass and Material Expressive checkbox with indeterminate state.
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.ToBusThemeTokens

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
