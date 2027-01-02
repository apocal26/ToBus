// Full-screen onboarding AnimatedVisibility host shown above ToBusApp content.
package com.tobus.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tobus.ui.onboarding.ToBusOnboardingScreen
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.ToBusViewModel
import com.tobus.ui.state.completeOnboarding
import com.tobus.ui.state.markOnboardingCompleted

@Composable
internal fun ToBusOnboardingHost(
    visible: Boolean,
    isReducedMotion: Boolean,
    uiState: () -> ToBusUiState,
    viewModel: ToBusViewModel,
    onSetCurrentTabMap: () -> Unit,
    onHideOnboarding: () -> Unit,
    onShowLinePicker: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(260, easing = FastOutSlowInEasing)),
        exit = if (isReducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(260, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 1.04f, animationSpec = tween(280, easing = FastOutSlowInEasing))
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        ToBusOnboardingScreen(
            uiState = uiState(),
            onToggleFavoriteLine = { line ->
                viewModel.toggleFavoriteLine(line, showToast = false, atEnd = true)
            },
            onEnsureLineCatalogLoaded = { viewModel.ensureLineCatalogLoaded(force = false) },
            onMarkOnboardingCompleted = viewModel::markOnboardingCompleted,
            onFinishOnboarding = {
                viewModel.completeOnboarding()
                onSetCurrentTabMap()
                onHideOnboarding()
                if (!viewModel.uiState.value.settings.hasSelectedLine) {
                    viewModel.setLinePickerOpen(true)
                    onShowLinePicker()
                }
            },
            onSkipOnboarding = {
                viewModel.completeOnboarding()
                onHideOnboarding()
                if (!viewModel.uiState.value.settings.hasSelectedLine) {
                    viewModel.setLinePickerOpen(true)
                    onShowLinePicker()
                }
            },
        )
    }
}
