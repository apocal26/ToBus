package com.tobus.ui.foundation

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Adaptive reduced-motion profile: enabled ONLY on low-RAM devices (`ActivityManager.isLowRamDevice`)
 * or when system animations are explicitly disabled (`ANIMATOR_DURATION_SCALE == 0f`).
 * On normal/mid/high-end devices this stays `false` with zero visual degradation.
 */
val LocalToBusReducedMotion = staticCompositionLocalOf { false }
