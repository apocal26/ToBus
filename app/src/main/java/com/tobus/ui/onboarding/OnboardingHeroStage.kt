// Continuous onboarding hero stage layering the validator backplate, draggable boarding pass, front casing, and sparks.
package com.tobus.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tobus.core.tr
import com.tobus.ui.state.ToBusUiState

@Composable
internal fun OnboardingContinuousHeroStage(
    currentStep: Int,
    uiState: ToBusUiState,
    ticketFavoriteLines: List<String>,
    isValidated: Boolean,
    isReducedMotion: Boolean,
    isWidePane: Boolean,
    validatorController: OnboardingValidatorController,
    ticketPulseAccent: Color?,
    ticketPulseSeq: Int,
    haptics: OnboardingHaptics,
    onInsertCard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val isValidatorStep = currentStep == STEP_READER
    val clipAboveTopShape = remember(density) {
        val hPadPx = with(density) { 120.dp.toPx() }
        val bPadPx = with(density) { 140.dp.toPx() }
        buildClipAboveTopShape(hPadPx, bPadPx)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val defaultUpperPx = with(density) { 54.dp.roundToPx() }
        var upperCasingHeightPx by remember { mutableIntStateOf(defaultUpperPx) }
        val measuredUpperDp = with(density) { upperCasingHeightPx.toDp() }
        val backplateTopOffsetPx = (upperCasingHeightPx - with(density) { 6.dp.roundToPx() }).coerceAtLeast(0)

        val validatorClipTopPad by animateDpAsState(
            targetValue = if (isValidatorStep) (measuredUpperDp - 4.dp).coerceAtLeast(0.dp) else 0.dp,
            animationSpec = if (isReducedMotion) snap() else spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = 290f,
            ),
            label = "validator_clip_top_pad",
        )
        val validatorPassTopGap by animateDpAsState(
            targetValue = if (isValidatorStep) 28.dp else 0.dp,
            animationSpec = if (isReducedMotion) snap() else tween(220),
            label = "validator_pass_top_gap",
        )
        val validatorPassSideInset by animateDpAsState(
            targetValue = if (isValidatorStep) 18.dp else 0.dp,
            animationSpec = if (isReducedMotion) snap() else tween(210),
            label = "validator_pass_side_inset",
        )
        val tapInteraction = remember { MutableInteractionSource() }

        Box(modifier = Modifier.fillMaxWidth()) {
            // Backplate throat cavity sits BEHIND the ticket (zIndex 0f) so inserted card flanks show black pocket walls
            androidx.compose.animation.AnimatedVisibility(
                visible = isValidatorStep,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(120)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, backplateTopOffsetPx) }
                    .zIndex(0f),
            ) {
                Box(
                    modifier = if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    OnboardingValidatorSlotBackplate(
                        controller = validatorController,
                        isReducedMotion = isReducedMotion,
                    )
                }
            }

            // Open-mouth validator front hood & left/right jaws sit IN FRONT of the ticket (zIndex 3f)
            androidx.compose.animation.AnimatedVisibility(
                visible = isValidatorStep,
                enter = if (isReducedMotion) {
                    fadeIn(tween(120))
                } else {
                    expandVertically(
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 270f),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(tween(220))
                },
                exit = if (isReducedMotion) {
                    fadeOut(tween(100))
                } else {
                    shrinkVertically(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 320f),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(tween(140))
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(3f),
            ) {
                Box(
                    modifier = if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    OnboardingValidatorHousingBlock(
                        controller = validatorController,
                        isReducedMotion = isReducedMotion,
                        onUpperCasingHeightChanged = { upperCasingHeightPx = it },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Single continuous boarding pass container across all the steps.
                // Top padding smoothly lowers the clip edge to just inside the front scanner lip on the last step.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = validatorClipTopPad.coerceAtLeast(0.dp))
                        .then(if (isValidatorStep) Modifier.clip(clipAboveTopShape) else Modifier)
                        .padding(top = validatorPassTopGap.coerceAtLeast(0.dp)),
                    contentAlignment = if (isWidePane) Alignment.Center else Alignment.CenterStart,
                ) {
                    TurinBoardingPassCard(
                        visualStyle = uiState.settings.appVisualStyle,
                        routePalette = uiState.settings.routeColorPalette,
                        favoriteLines = ticketFavoriteLines,
                        nowMillis = uiState.nowMillis,
                        stepIndex = currentStep,
                        isCompact = false,
                        showInsertCue = isValidatorStep,
                        isValidated = validatorController.showStamp || isValidated,
                        isStampRuined = validatorController.isBroken,
                        enableTouchTilt = !isValidatorStep,
                        insertProgressProvider = { if (isValidatorStep) validatorController.progress else 0f },
                        pulseAccent = ticketPulseAccent,
                        pulseSeq = ticketPulseSeq,
                        haptics = haptics,
                        modifier = Modifier
                            .then(if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth())
                            .padding(horizontal = validatorPassSideInset.coerceAtLeast(0.dp))
                            .zIndex(2f)
                            .then(if (isValidatorStep) validatorController.dragModifier else Modifier)
                            .graphicsLayer {
                                val tension = if (isValidatorStep) validatorController.resistanceTension else 0f
                                val stretchScaleX = if (!isReducedMotion && tension > 0.005f) 1f - tension * 0.028f else 1f
                                val stretchScaleY = if (!isReducedMotion && tension > 0.005f) 1f + tension * 0.032f else 1f
                                translationY = validatorController.slideOffsetPx
                                scaleX = stretchScaleX
                                scaleY = stretchScaleY
                                rotationX = if (!isReducedMotion && tension > 0.005f) -tension * 10.5f else 0f
                                if (!isReducedMotion && tension > 0.005f) {
                                    cameraDistance = 15f * density.density
                                }
                            }
                            .then(
                                // "INSERISCI" on the card looks like a button: tapping it slides the card in, as dragging does
                                if (isValidatorStep && !isValidated && !validatorController.validationTriggered) {
                                    Modifier.clickable(
                                        interactionSource = tapInteraction,
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = tr("Apri la mappa", "Open the map"),
                                        onClick = onInsertCard,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .then(if (isValidatorStep) Modifier.testTag("onboarding_draggable_ticket") else Modifier),
                    )
                }

                // Reserved cushion below the ticket so rubber-band downward pulls NEVER overlap the hint or headline
                AnimatedVisibility(
                    visible = isValidatorStep,
                    enter = if (isReducedMotion) {
                        fadeIn(tween(120))
                    } else {
                        expandVertically(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(200))
                    },
                    exit = if (isReducedMotion) {
                        fadeOut(tween(100))
                    } else {
                        shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(tween(120))
                    },
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(modifier = Modifier.height(44.dp))
                        OnboardingValidatorDragHint(
                            controller = validatorController,
                            isReducedMotion = isReducedMotion,
                        )
                    }
                }
            }

            OnboardingValidatorSparksOverlay(
                controller = validatorController,
                isReducedMotion = isReducedMotion,
                modifier = Modifier
                    .then(if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth())
                    .align(Alignment.TopCenter)
                    .zIndex(4f),
            )
        }
    }
}
