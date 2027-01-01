package com.tobus.ui.foundation

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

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
