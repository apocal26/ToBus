package com.tobus.ui.expressive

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
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.performLightHaptic

/**
 * Material 3 Expressive Motion Scheme tokens calibrated to Pixel Android 16 physics.
 *
 * Separates:
 * - **Spatial springs** (balanced elastic response — crisp, lively, never rubbery/jittery)
 * - **Effects springs** (critically damped, zero overshoot for color, alpha, elevation tints)
 */
object ExpressiveMotion {

    // Spatial Springs (balanced Pixel Android 16 elastic tuning)
    const val FAST_SPATIAL_DAMPING = 0.66f
    const val FAST_SPATIAL_STIFFNESS = 780f

    const val DEFAULT_SPATIAL_DAMPING = 0.72f
    const val DEFAULT_SPATIAL_STIFFNESS = 420f

    const val SLOW_SPATIAL_DAMPING = 0.76f
    const val SLOW_SPATIAL_STIFFNESS = 230f

    // Effects Springs (critically damped — zero overshoot)
    const val FAST_EFFECTS_STIFFNESS = 3800f
    const val DEFAULT_EFFECTS_STIFFNESS = 1600f
    const val SLOW_EFFECTS_STIFFNESS = 800f

    fun <T> fastSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = FAST_SPATIAL_DAMPING,
        stiffness = FAST_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> defaultSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = DEFAULT_SPATIAL_DAMPING,
        stiffness = DEFAULT_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> slowSpatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = SLOW_SPATIAL_DAMPING,
        stiffness = SLOW_SPATIAL_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> fastEffects(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = FAST_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> defaultEffects(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = DEFAULT_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    fun <T> slowEffects(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = SLOW_EFFECTS_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )
}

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
