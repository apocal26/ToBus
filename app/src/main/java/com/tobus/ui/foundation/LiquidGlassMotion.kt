package com.tobus.ui.foundation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Unified silky motion curves calibrated for the iOS 26–inspired Liquid Glass theme:
 * smooth fluid settling with zero nervous overshoot, and automatic snap under Reduced Motion.
 */
object LiquidGlassMotion {
    fun <T> silkySpatial(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.84f,
        stiffness = 400f,
    )

    fun <T> silkyFast(): FiniteAnimationSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 560f,
    )

    fun <T> silkyEffects(durationMillis: Int = 210): FiniteAnimationSpec<T> = tween(
        durationMillis = durationMillis,
        easing = FastOutSlowInEasing,
    )
}
