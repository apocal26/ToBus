// Scrollable arrivals list body and floating scroll-more hint for SelectedStopArrivalsCard.
package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.R
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
@NonRestartableComposable
internal fun StopArrivalsScrollMoreHint(
    canScrollDown: Boolean,
    isBodyReducedMotion: Boolean,
    isExpressiveScroll: Boolean,
    badgeAccent: Color,
    scrollState: ScrollState,
    scrollScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    // Minimal floating frosted chevron micro-pill (zero text; auto-hides at bottom)
    AnimatedVisibility(
        visible = canScrollDown,
        enter = if (isBodyReducedMotion) EnterTransition.None else fadeIn(tween(180)),
        exit = if (isBodyReducedMotion) ExitTransition.None else fadeOut(tween(150)),
        modifier = modifier,
    ) {
        val isReducedMotion = LocalToBusReducedMotion.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var isLifecycleResumed by remember(lifecycleOwner) {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, _ ->
                isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        val chevronBob = remember { Animatable(0f) }
        LaunchedEffect(canScrollDown, isReducedMotion, isLifecycleResumed) {
            if (!canScrollDown || isReducedMotion || !isLifecycleResumed) {
                chevronBob.snapTo(0f)
                return@LaunchedEffect
            }
            repeat(2) {
                chevronBob.animateTo(2.4f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
                chevronBob.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
            }
            chevronBob.snapTo(0f)
        }
        val scrollMoreInteraction = remember { MutableInteractionSource() }
        val view = LocalView.current
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 48.dp)
                .clickable(
                    interactionSource = scrollMoreInteraction,
                    indication = null,
                ) {
                    performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                    scrollScope.launch {
                        val nextTarget = (scrollState.value + 240)
                            .coerceAtMost(scrollState.maxValue)
                        scrollState.animateScrollTo(nextTarget)
                    }
                }
                .testTag("stop_arrivals_scroll_more_hint"),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val chevronAccent = if (isExpressiveScroll) MaterialTheme.colorScheme.primary else badgeAccent
            val chevronRim = remember(chevronAccent) {
                liquidGlassTintedRimBrush(
                    accent = chevronAccent,
                    topWhiteAlpha = 0.54f,
                    midAccentAlpha = 0.30f,
                    bottomAccentAlpha = 0.50f,
                )
            }
            Box(
                modifier = Modifier
                    .size(width = 32.dp, height = 17.dp)
                    .background(
                        color = if (isExpressiveScroll) MaterialTheme.colorScheme.primaryContainer else Color(0xDC141A26),
                        shape = CircleShape,
                    )
                    .then(
                        if (isExpressiveScroll) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                                .border(1.dp, chevronRim, CircleShape)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_scroll_more_lines),
                    tint = if (isExpressiveScroll) MaterialTheme.colorScheme.onPrimaryContainer else chevronAccent,
                    modifier = Modifier
                        .size(15.dp)
                        .graphicsLayer {
                            translationY = chevronBob.value.dp.toPx()
                        },
                )
            }
        }
    }
}
