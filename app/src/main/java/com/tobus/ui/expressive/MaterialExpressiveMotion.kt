package com.tobus.ui.expressive

import com.tobus.ui.foundation.ExpressiveMotion
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic

@Composable
fun <T> expressiveFastSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else ExpressiveMotion.fastSpatial(visibilityThreshold)

@Composable
fun <T> expressiveDefaultSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else ExpressiveMotion.defaultSpatial(visibilityThreshold)

@Composable
fun <T> expressiveSlowSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else ExpressiveMotion.slowSpatial(visibilityThreshold)

@Composable
fun <T> expressiveFastEffects(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else ExpressiveMotion.fastEffects(visibilityThreshold)

@Composable
fun <T> expressiveDefaultEffects(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
    if (LocalToBusReducedMotion.current) snap() else ExpressiveMotion.defaultEffects(visibilityThreshold)

/**
 * Tactile M3 Expressive press response combining balanced elastic compression
 * with a native Material 3 tonal ripple state layer and HD haptic feedback.
 */
fun Modifier.expressiveInteractive(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    role: Role? = null,
    hapticKind: LightHapticKind? = LightHapticKind.TAP_SOFT,
    showRipple: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val view = LocalView.current
    val reducedMotion = LocalToBusReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = if (reducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "expressive_press_scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = if (showRipple) ripple(bounded = true) else null,
            enabled = enabled,
            role = role,
            onClick = {
                if (hapticKind != null) {
                    performLightHaptic(view, hapticKind)
                }
                onClick()
            },
        )
}
