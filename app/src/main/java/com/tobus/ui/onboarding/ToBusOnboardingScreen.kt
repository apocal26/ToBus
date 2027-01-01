package com.tobus.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tobus.core.tr
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay

internal const val STEP_WELCOME = 0

internal const val STEP_LINES = 1

internal const val STEP_READER = 2

internal const val TOTAL_ONBOARDING_STEPS = 3

/**
 * The first launch, always skippable: the three gestures of the map, the lines one takes, and in.
 *
 * It had six steps until 31/12/2026. Style, map colours and permissions asked for decisions before the map had been seen:
 * the first two are in the settings, and each permission is asked when it is needed (the location from its button, the
 * notifications from the first alert). Think twice before adding a step here.
 */
@Composable
internal fun ToBusOnboardingScreen(
    uiState: ToBusUiState,
    onToggleFavoriteLine: (String) -> Unit,
    onEnsureLineCatalogLoaded: () -> Unit,
    onMarkOnboardingCompleted: () -> Unit = {},
    onFinishOnboarding: () -> Unit,
    onSkipOnboarding: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val rootBackground by animateColorAsState(
        targetValue = if (isExpressive) colorScheme.surface else GlassRootBlack,
        animationSpec = if (isReducedMotion) snap() else tween(260),
        label = "onboarding_root_bg",
    )
    val haptics = rememberOnboardingHaptics()
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }

    var currentStep by rememberSaveable { mutableIntStateOf(0) }
    var isValidated by rememberSaveable { mutableStateOf(false) }
    var ticketFavoriteOrder by rememberSaveable {
        mutableStateOf(ArrayList(uiState.favoriteLines))
    }
    LaunchedEffect(uiState.favoriteLines) {
        val currentSet = uiState.favoriteLines.map { it.trim().uppercase() }.toSet()
        val retained = ticketFavoriteOrder.filter { it.trim().uppercase() in currentSet }
        val retainedSet = retained.map { it.trim().uppercase() }.toSet()
        val appended = uiState.favoriteLines.filter { it.trim().uppercase() !in retainedSet }
        val nextOrder = ArrayList(retained + appended)
        if (nextOrder != ticketFavoriteOrder) {
            ticketFavoriteOrder = nextOrder
        }
    }
    var ticketPulseAccent by remember { mutableStateOf<Color?>(null) }
    var ticketPulseSeq by remember { mutableIntStateOf(0) }

    val validatorController = rememberOnboardingValidatorController(
        isActive = currentStep == STEP_READER,
        isValidated = isValidated,
        isReducedMotion = isReducedMotion,
        haptics = haptics,
        onValidated = { isValidated = true },
    )

    LaunchedEffect(Unit) {
        onEnsureLineCatalogLoaded()
    }

    var finishDispatched by rememberSaveable { mutableStateOf(false) }
    val dispatchFinish: () -> Unit = {
        if (!finishDispatched) {
            finishDispatched = true
            onMarkOnboardingCompleted()
            onFinishOnboarding()
        }
    }

    LaunchedEffect(isValidated, isReducedMotion) {
        if (isValidated) {
            onMarkOnboardingCompleted()
            val delayMs = when {
                isReducedMotion -> 240L
                validatorController.isBroken -> 2_100L
                else -> 1_250L
            }
            delay(delayMs)
            dispatchFinish()
        }
    }

    BackHandler(enabled = true) {
        if (!isValidated && !validatorController.validationTriggered) {
            if (currentStep > 0) {
                haptics.playStepTransition(forward = false)
                currentStep -= 1
            } else {
                onSkipOnboarding()
            }
        }
    }

    var rootOriginInWindow by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootOriginInWindow = coords.positionInRoot()
            }
            .background(rootBackground),
    ) {
        // Touch blocker behind onboarding so stray taps/drags never bleed into MapView underneath
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
        )

        AmbientGlowBackground(accentColor = primaryAccent)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val isWideScreen = maxWidth >= 700.dp && maxHeight >= 460.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(horizontal = if (isWideScreen) 28.dp else 20.dp, vertical = 10.dp),
            ) {
                // ── TOP BAR: Back + progress pills + Always-accessible 1-tap Skip ──
                val isNavLocked = isValidated || validatorController.validationTriggered
                OnboardingTopBar(
                    currentStep = currentStep,
                    isValidated = isNavLocked,
                    isExpressive = isExpressive,
                    isReducedMotion = isReducedMotion,
                    onBack = {
                        if (currentStep > 0 && !isNavLocked) {
                            haptics.playStepTransition(forward = false)
                            currentStep -= 1
                        }
                    },
                    onJumpToStep = { target ->
                        if (!isNavLocked && target in 0 until currentStep) {
                            haptics.playStepTransition(forward = false)
                            currentStep = target
                        }
                    },
                    onSkip = {
                        if (!isNavLocked) onSkipOnboarding()
                    },
                )

                if (isWideScreen) {
                    Spacer(modifier = Modifier.height(18.dp))
                }

                if (isWideScreen) {
                    // ── TABLET / LANDSCAPE 2-PANE LAYOUT ──
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left Pane: Single Continuous Boarding Pass across all the steps
                        Box(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            OnboardingContinuousHeroStage(
                                currentStep = currentStep,
                                uiState = uiState,
                                ticketFavoriteLines = ticketFavoriteOrder,
                                isValidated = isValidated,
                                isReducedMotion = isReducedMotion,
                                isWidePane = true,
                                validatorController = validatorController,
                                ticketPulseAccent = ticketPulseAccent,
                                ticketPulseSeq = ticketPulseSeq,
                                haptics = haptics,
                                onInsertCard = { isValidated = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Right Pane: Step Controls + Bottom Action CTA
                        Column(
                            modifier = Modifier
                                .weight(1.05f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            val wideScrollState = rememberScrollState()
                            LaunchedEffect(currentStep) {
                                if (wideScrollState.value != 0) {
                                    wideScrollState.scrollTo(0)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(wideScrollState),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                OnboardingStepAnimatedBody(
                                    currentStep = currentStep,
                                    uiState = uiState,
                                    isValidated = isValidated,
                                    isValidatorBroken = validatorController.isBroken,
                                    haptics = haptics,
                                    isReducedMotion = isReducedMotion,
                                    onFeatureCardPulse = { accent ->
                                        ticketPulseAccent = accent
                                        ticketPulseSeq += 1
                                    },
                                    onToggleFavoriteLine = onToggleFavoriteLine,
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            OnboardingPrimaryCtaBar(
                                currentStep = currentStep,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                onPrimaryClick = {
                                    if (currentStep < TOTAL_ONBOARDING_STEPS - 1) {
                                        haptics.playStepTransition(forward = true)
                                        currentStep += 1
                                    } else if (!isValidated) {
                                        isValidated = true
                                    } else {
                                        dispatchFinish()
                                    }
                                },
                            )
                        }
                    }
                } else {
                    // ── COMPACT SMARTPHONE VERTICAL LAYOUT ──
                    val compactScrollState = rememberScrollState()
                    LaunchedEffect(currentStep) {
                        if (compactScrollState.value != 0) {
                            compactScrollState.scrollTo(0)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val collapseHeroForSearch = currentStep == STEP_LINES && isImeVisible
                        val isValidatorStepCompact = currentStep == STEP_READER
                        val validatorOpticalTopPad = ((this@BoxWithConstraints.maxHeight - 620.dp) * 0.30f)
                            .coerceIn(12.dp, 68.dp)
                        val welcomeOpticalTopPad = ((this@BoxWithConstraints.maxHeight - 640.dp) * 0.16f)
                            .coerceIn(20.dp, 46.dp)
                        val compactTopPadding by animateDpAsState(
                            targetValue = when {
                                collapseHeroForSearch -> 10.dp
                                isValidatorStepCompact -> validatorOpticalTopPad
                                currentStep == STEP_WELCOME -> welcomeOpticalTopPad
                                else -> 20.dp
                            },
                            animationSpec = if (isReducedMotion) snap() else tween(220),
                            label = "compact_top_padding",
                        )
                        val isCompactScrollEnabled = !isValidatorStepCompact || compactScrollState.maxValue > 0
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(compactScrollState, enabled = isCompactScrollEnabled)
                                .padding(
                                    top = compactTopPadding,
                                    bottom = 8.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(if (isValidatorStepCompact) 10.dp else 14.dp),
                        ) {
                            AnimatedVisibility(
                                visible = !collapseHeroForSearch,
                                enter = if (isReducedMotion) {
                                    fadeIn(tween(100))
                                } else {
                                    expandVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                        fadeIn(tween(180))
                                },
                                exit = if (isReducedMotion) {
                                    fadeOut(tween(80))
                                } else {
                                    shrinkVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                        fadeOut(tween(120))
                                },
                            ) {
                                OnboardingContinuousHeroStage(
                                    currentStep = currentStep,
                                    uiState = uiState,
                                    ticketFavoriteLines = ticketFavoriteOrder,
                                    isValidated = isValidated,
                                    isReducedMotion = isReducedMotion,
                                    isWidePane = false,
                                    validatorController = validatorController,
                                    ticketPulseAccent = ticketPulseAccent,
                                    ticketPulseSeq = ticketPulseSeq,
                                    haptics = haptics,
                                    onInsertCard = { isValidated = true },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            OnboardingStepAnimatedBody(
                                currentStep = currentStep,
                                uiState = uiState,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                haptics = haptics,
                                isReducedMotion = isReducedMotion,
                                onFeatureCardPulse = { accent ->
                                    ticketPulseAccent = accent
                                    ticketPulseSeq += 1
                                },
                                onToggleFavoriteLine = onToggleFavoriteLine,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        if (!collapseHeroForSearch) {
                            Spacer(modifier = Modifier.height(10.dp))

                            OnboardingPrimaryCtaBar(
                                currentStep = currentStep,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                onPrimaryClick = {
                                    if (currentStep < TOTAL_ONBOARDING_STEPS - 1) {
                                        haptics.playStepTransition(forward = true)
                                        currentStep += 1
                                    } else if (!isValidated) {
                                        isValidated = true
                                    } else {
                                        dispatchFinish()
                                    }
                                },
                            )
                        } else {
                            val doneInt = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = when (uiState.favoriteLines.size) {
                                        0 -> tr("Scegli una o più linee", "Pick one or more lines")
                                        1 -> tr("1 preferita selezionata", "1 favorite selected")
                                        else -> tr(
                                            "${uiState.favoriteLines.size} preferite selezionate",
                                            "${uiState.favoriteLines.size} favorites selected",
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics(mergeDescendants = true) { role = Role.Button }
                                        .glassInteractive(doneInt, enableHoverScale = false, hapticKind = LightHapticKind.TAP_SOFT) {
                                            focusManager.clearFocus()
                                        }
                                        .testTag("onboarding_search_done_button"),
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = if (isExpressive) colorScheme.primary else primaryAccent,
                                                shape = RoundedCornerShape(999.dp),
                                            )
                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                    ) {
                                        Text(
                                            text = tr("Fatto", "Done"),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = ToBusThemeTokens.onPrimaryAccent,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Unclipped root-level smoke & electrical spark layer so plumes rise cleanly past the scroll edge
        OnboardingValidatorSmokeOverlay(
            controller = validatorController,
            isReducedMotion = isReducedMotion,
            isValidatorStep = currentStep == STEP_READER,
            rootOriginProvider = { rootOriginInWindow },
            modifier = Modifier.zIndex(10f),
        )
    }
}

@Composable
private fun OnboardingStepAnimatedBody(
    currentStep: Int,
    uiState: ToBusUiState,
    isValidated: Boolean,
    isValidatorBroken: Boolean = false,
    haptics: OnboardingHaptics,
    isReducedMotion: Boolean,
    onFeatureCardPulse: (Color) -> Unit,
    onToggleFavoriteLine: (String) -> Unit,
) {
    AnimatedContent(
        targetState = currentStep,
        transitionSpec = {
            if (isReducedMotion) {
                fadeIn(tween(120)) togetherWith fadeOut(tween(80))
            } else {
                val forward = targetState >= initialState
                val enterSlide = slideInHorizontally(
                    spring(dampingRatio = 0.78f, stiffness = 380f),
                ) {
                    if (forward) it / 4 else -it / 4
                }
                val exitSlide = slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) {
                    if (forward) -it / 5 else it / 5
                }
                (fadeIn(tween(220)) + enterSlide)
                    .togetherWith(fadeOut(tween(140)) + exitSlide)
                    .using(SizeTransform(clip = false))
            }
        },
        label = "onboarding_step_content",
    ) { step ->
        when (step) {
            STEP_WELCOME -> OnboardingWelcomeStepContent(
                haptics = haptics,
                onFeatureCardPulse = onFeatureCardPulse,
            )
            STEP_LINES -> OnboardingLinesStepContent(
                allActiveLines = uiState.allActiveLines,
                favoriteLines = uiState.favoriteLines,
                haptics = haptics,
                onToggleFavoriteLine = onToggleFavoriteLine,
            )
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = when {
                                isValidated && isValidatorBroken -> tr(
                                    "Tutto pronto… più o meno!",
                                    "All set… sort of!",
                                )
                                isValidated -> tr("Tutto pronto", "All set")
                                isValidatorBroken -> tr(
                                    "Ops, il lettore fuma!",
                                    "Oops, the reader is smoking!",
                                )
                                else -> tr("Ultimo passo", "Last step")
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextHero,
                        )
                        Text(
                            text = when {
                                isValidated && isValidatorBroken -> tr(
                                    "Un po' storta ma va bene lo stesso! Ti portiamo subito sulla mappa live di Torino…",
                                    "A bit crooked, still counts! Taking you straight to the live Turin map…",
                                )
                                isValidated -> tr(
                                    "Ti portiamo subito sulla mappa live di Torino…",
                                    "Welcome aboard. Taking you straight to the live Turin map…",
                                )
                                isValidatorBroken -> tr(
                                    "Tranquillo, funziona comunque. Trascina la scheda o tocca il pulsante.",
                                    "No worries, it still works (just a bit crooked). Slide the card or tap the button.",
                                )
                                else -> tr(
                                    // How to go on is already said by the hint under the card and by the button
                                    "Stile dell'app, colori della mappa e avvisi di arrivo ti aspettano nelle Impostazioni.",
                                    "App style, map colors and arrival alerts are waiting in Settings.",
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                            color = TextSubtitle,
                        )
                    }
                }
            }
        }
    }
}
