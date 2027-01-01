package com.tobus.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.theme.ToBusThemeTokens

/**
 * Low-profile, visually calm header icon button with configurable hit-box dimensions around a 30dp visual disc.
 */
@Composable
internal fun StopHeaderGhostActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    buttonWidth: Dp = buttonSize,
    buttonHeight: Dp = buttonSize,
    discSize: Dp = 30.dp,
    showSubtleBackdrop: Boolean = false,
    activeHaloColor: Color = Color.Unspecified,
    forceCircleShape: Boolean = false,
    backdropFillOverride: Color = Color.Unspecified,
    backdropBorderOverride: Color = Color.Unspecified,
    spinning: Boolean = false,
    hapticKind: LightHapticKind? = LightHapticKind.TAP_SOFT,
    iconScaleProvider: () -> Float = { 1f },
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "stop_header_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "stop_header_spin_angle",
        )
    } else {
        null
    }

    val hasActiveHalo = activeHaloColor != Color.Unspecified
    val hasFillOverride = backdropFillOverride != Color.Unspecified
    val hasBorderOverride = backdropBorderOverride != Color.Unspecified
    val activeScaleState = animateFloatAsState(
        targetValue = if (hasActiveHalo && !isExpressive) 1.05f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "stop_header_active_scale",
    )
    val discShape = if (isExpressive && !forceCircleShape) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed || hasActiveHalo) 9.dp else 15.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "stop_header_corner",
        )
        RoundedCornerShape(expressiveCorner)
    } else {
        CircleShape
    }
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "stop_header_tint",
    )
    val targetBackdropFill = when {
        hasFillOverride && pressed -> lerp(backdropFillOverride, tint, 0.18f)
        hasFillOverride -> backdropFillOverride
        isExpressive && pressed -> colorScheme.primaryContainer
        isExpressive && hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        isExpressive && showSubtleBackdrop -> colorScheme.surfaceContainerHighest
        pressed -> Color(0x28FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.18f)
        showSubtleBackdrop -> Color(0x16FFFFFF)
        else -> Color.Transparent
    }
    val backdropFill by animateColorAsState(
        targetValue = targetBackdropFill,
        animationSpec = if (isReducedMotion) {
            snap()
        } else if (isExpressive) {
            expressiveDefaultEffects()
        } else {
            liquidGlassEffectsSpec(160)
        },
        label = "stop_header_backdrop",
    )
    val backdropBorder = when {
        hasBorderOverride && pressed -> backdropBorderOverride.copy(alpha = (backdropBorderOverride.alpha + 0.22f).coerceAtMost(1f))
        hasBorderOverride -> backdropBorderOverride
        isExpressive && pressed -> colorScheme.primary.copy(alpha = 0.34f)
        isExpressive && showSubtleBackdrop -> colorScheme.outlineVariant.copy(alpha = 0.38f)
        isExpressive -> Color.Transparent
        pressed -> Color(0x38FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.34f)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }
    val glassActiveHaloRim = remember(activeHaloColor) {
        if (activeHaloColor != Color.Unspecified) {
            liquidGlassTintedRimBrush(
                accent = activeHaloColor,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.32f,
                bottomAccentAlpha = 0.50f,
            )
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(width = buttonWidth, height = buttonHeight)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = hapticKind,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer {
                    val activeScale = activeScaleState.value
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(backdropFill, discShape)
                            .then(
                                if (backdropBorder == Color.Transparent) Modifier else Modifier.border(0.85.dp, backdropBorder, discShape),
                            )
                    } else {
                        val showGlassChrome = pressed || hasActiveHalo || showSubtleBackdrop || hasFillOverride || hasBorderOverride
                        Modifier
                            .clip(discShape)
                            .background(backdropFill, discShape)
                            .then(
                                if (showGlassChrome) {
                                    Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, discShape)
                                } else {
                                    Modifier
                                },
                            )
                            .liquidGlassSpecularPress(
                                interactionSource = interactionSource,
                                tint = if (hasActiveHalo) activeHaloColor else Color.White,
                            )
                            .then(
                                when {
                                    hasBorderOverride ->
                                        Modifier.border(0.85.dp, backdropBorder, discShape)
                                    hasActiveHalo && glassActiveHaloRim != null ->
                                        Modifier.border(0.85.dp, glassActiveHaloRim, discShape)
                                    pressed ->
                                        Modifier.border(0.85.dp, LiquidGlassBrushes.SubtleCircleActiveRimBrush, discShape)
                                    showSubtleBackdrop ->
                                        Modifier.border(0.75.dp, LiquidGlassBrushes.SubtleCircleRimBrush, discShape)
                                    else -> Modifier
                                },
                            )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        rotationZ = rotationState?.value ?: 0f
                        val scale = iconScaleProvider()
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}
