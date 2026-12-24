package com.tobus.ui.onboarding

import android.graphics.Bitmap
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TOTAL_ONBOARDING_STEPS = 6

/**
 * Full-screen, 100% skippable first-launch boarding pass onboarding experience for ToBus.
 * The digital Turin boarding pass stays continuously present across Steps 0..4 — tucking
 * cleanly to the left edge when previewing the real map (Step 2) or real stop popup (Step 3),
 * then springing back into center focus on Step 4 before validating on Step 5.
 */
@Composable
internal fun ToBusOnboardingScreen(
    uiState: ToBusUiState,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit,
    onToggleFavoriteLine: (String) -> Unit,
    onEnsureLineCatalogLoaded: () -> Unit,
    onLocationPermissionResult: (Boolean) -> Unit = {},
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
    val systemDark = isSystemInDarkTheme()
    val effectiveMapStyle = uiState.settings.resolvedMapStyle(systemDark)
    val effectiveMapIsDark = effectiveMapStyle.isDark
    val haptics = rememberOnboardingHaptics()
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val context = LocalContext.current
    val sharedMapPreviewCache = remember { mutableStateMapOf<OnboardingMapPreviewKey, Bitmap>() }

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
        isActive = currentStep == 5,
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
                // ── TOP BAR: Back + 6-step progress pills + Always-accessible 1-tap Skip ──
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
                        // Left Pane: Single Continuous Boarding Pass across ALL Steps 0..5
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
                                effectiveMapStyle = effectiveMapStyle,
                                effectiveMapIsDark = effectiveMapIsDark,
                                sharedMapPreviewCache = sharedMapPreviewCache,
                                isValidated = isValidated,
                                isReducedMotion = isReducedMotion,
                                isWidePane = true,
                                validatorController = validatorController,
                                ticketPulseAccent = ticketPulseAccent,
                                ticketPulseSeq = ticketPulseSeq,
                                haptics = haptics,
                                onTuckedTap = {
                                    ticketPulseAccent = primaryAccent
                                    ticketPulseSeq += 1
                                },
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
                                    ticketFavoriteLines = ticketFavoriteOrder,
                                    effectiveMapStyle = effectiveMapStyle,
                                    effectiveMapIsDark = effectiveMapIsDark,
                                    showInlineStopDemo = false,
                                    isValidated = isValidated,
                                    isValidatorBroken = validatorController.isBroken,
                                    haptics = haptics,
                                    isReducedMotion = isReducedMotion,
                                    onFeatureCardPulse = { accent ->
                                        ticketPulseAccent = accent
                                        ticketPulseSeq += 1
                                    },
                                    onSelectAppVisualStyle = onSelectAppVisualStyle,
                                    onSelectMapStyle = onSelectMapStyle,
                                    onToggleAutoMapStyle = onToggleAutoMapStyle,
                                    onSelectRouteColorPalette = onSelectRouteColorPalette,
                                    onToggleFavoriteLine = onToggleFavoriteLine,
                                    onLocationPermissionResult = onLocationPermissionResult,
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            OnboardingPrimaryCtaBar(
                                currentStep = currentStep,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                hasFavorites = uiState.favoriteLines.isNotEmpty(),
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
                        val collapseHeroForSearch = currentStep == 4 && isImeVisible
                        val isValidatorStepCompact = currentStep == 5
                        val validatorOpticalTopPad = ((this@BoxWithConstraints.maxHeight - 620.dp) * 0.30f)
                            .coerceIn(12.dp, 68.dp)
                        val welcomeOpticalTopPad = ((this@BoxWithConstraints.maxHeight - 640.dp) * 0.16f)
                            .coerceIn(20.dp, 46.dp)
                        val compactTopPadding by animateDpAsState(
                            targetValue = when {
                                collapseHeroForSearch -> 10.dp
                                isValidatorStepCompact -> validatorOpticalTopPad
                                currentStep == 0 || currentStep == 1 -> welcomeOpticalTopPad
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
                                    effectiveMapStyle = effectiveMapStyle,
                                    effectiveMapIsDark = effectiveMapIsDark,
                                    sharedMapPreviewCache = sharedMapPreviewCache,
                                    isValidated = isValidated,
                                    isReducedMotion = isReducedMotion,
                                    isWidePane = false,
                                    validatorController = validatorController,
                                    ticketPulseAccent = ticketPulseAccent,
                                    ticketPulseSeq = ticketPulseSeq,
                                    haptics = haptics,
                                    onTuckedTap = {
                                        ticketPulseAccent = primaryAccent
                                        ticketPulseSeq += 1
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            OnboardingStepAnimatedBody(
                                currentStep = currentStep,
                                uiState = uiState,
                                ticketFavoriteLines = ticketFavoriteOrder,
                                effectiveMapStyle = effectiveMapStyle,
                                effectiveMapIsDark = effectiveMapIsDark,
                                showInlineStopDemo = false,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                haptics = haptics,
                                isReducedMotion = isReducedMotion,
                                onFeatureCardPulse = { accent ->
                                    ticketPulseAccent = accent
                                    ticketPulseSeq += 1
                                },
                                onSelectAppVisualStyle = onSelectAppVisualStyle,
                                onSelectMapStyle = onSelectMapStyle,
                                onToggleAutoMapStyle = onToggleAutoMapStyle,
                                onSelectRouteColorPalette = onSelectRouteColorPalette,
                                onToggleFavoriteLine = onToggleFavoriteLine,
                                onLocationPermissionResult = onLocationPermissionResult,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        if (!collapseHeroForSearch) {
                            Spacer(modifier = Modifier.height(10.dp))

                            OnboardingPrimaryCtaBar(
                                currentStep = currentStep,
                                isValidated = isValidated,
                                isValidatorBroken = validatorController.isBroken,
                                hasFavorites = uiState.favoriteLines.isNotEmpty(),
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
            isValidatorStep = currentStep == 5,
            rootOriginProvider = { rootOriginInWindow },
            modifier = Modifier.zIndex(10f),
        )
    }
}

@Composable
private fun OnboardingStepAnimatedBody(
    currentStep: Int,
    uiState: ToBusUiState,
    ticketFavoriteLines: List<String> = uiState.favoriteLines,
    effectiveMapStyle: MapStyle,
    effectiveMapIsDark: Boolean,
    showInlineStopDemo: Boolean,
    isValidated: Boolean,
    isValidatorBroken: Boolean = false,
    haptics: OnboardingHaptics,
    isReducedMotion: Boolean,
    onFeatureCardPulse: (Color) -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit,
    onToggleFavoriteLine: (String) -> Unit,
    onLocationPermissionResult: (Boolean) -> Unit,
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
            0 -> OnboardingWelcomeStepContent(
                haptics = haptics,
                onFeatureCardPulse = onFeatureCardPulse,
            )
            1 -> OnboardingStyleStepContent(
                selectedStyle = uiState.settings.appVisualStyle,
                selectedPalette = uiState.settings.routeColorPalette,
                isDarkTheme = effectiveMapIsDark,
                haptics = haptics,
                onSelectStyle = onSelectAppVisualStyle,
            )
            2 -> OnboardingMapThemeStepContent(
                effectiveMapStyle = effectiveMapStyle,
                autoMapStyle = uiState.settings.autoMapStyle,
                selectedPalette = uiState.settings.routeColorPalette,
                haptics = haptics,
                onSelectMapStyle = onSelectMapStyle,
                onToggleAutoMapStyle = onToggleAutoMapStyle,
                onSelectPalette = onSelectRouteColorPalette,
            )
            3 -> OnboardingLiveAlertsStepContent(
                routePalette = uiState.settings.routeColorPalette,
                nowMillis = uiState.nowMillis,
                isLightBasemap = !effectiveMapIsDark,
                showInlineStopDemo = showInlineStopDemo,
                haptics = haptics,
                onLocationPermissionResult = onLocationPermissionResult,
            )
            4 -> OnboardingLinesStepContent(
                allActiveLines = uiState.allActiveLines,
                favoriteLines = uiState.favoriteLines,
                haptics = haptics,
                onToggleFavoriteLine = onToggleFavoriteLine,
            )
            else -> {
                val isExpressiveSummary = ToBusThemeTokens.isExpressive
                val summaryColorScheme = MaterialTheme.colorScheme
                val summaryChipBg = if (isExpressiveSummary) summaryColorScheme.surfaceContainerLow else GlassPillFill
                val summaryChipBorder = if (isExpressiveSummary) {
                    summaryColorScheme.outlineVariant.copy(alpha = 0.45f)
                } else {
                    GlassPillBorder
                }
                val summaryLinesText = if (ticketFavoriteLines.isEmpty()) {
                    tr("Tutta la rete", "Full network")
                } else {
                    val top = ticketFavoriteLines.take(3).joinToString(" · ") { lineDisplayName(it) }
                    if (ticketFavoriteLines.size > 3) "$top +${ticketFavoriteLines.size - 3}" else top
                }
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = when {
                                isValidated && isValidatorBroken -> tr(
                                    "Convalidato… più o meno!",
                                    "Validated… sort of!",
                                )
                                isValidated -> tr("Biglietto convalidato!", "Pass validated!")
                                isValidatorBroken -> tr(
                                    "Ops, l'obliteratrice fuma!",
                                    "Oops, the validator is smoking!",
                                )
                                else -> tr("Tutto pronto per partire", "Ready to depart")
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-0.4).sp,
                            ),
                            color = TextHero,
                        )
                        Text(
                            text = when {
                                isValidated && isValidatorBroken -> tr(
                                    "Un po' storto ma vale lo stesso! Ti portiamo subito sulla mappa live di Torino…",
                                    "A bit crooked, still counts! Taking you straight to the live Turin map…",
                                )
                                isValidated -> tr(
                                    "Benvenuto a bordo. Ti portiamo subito sulla mappa live di Torino…",
                                    "Welcome aboard. Taking you straight to the live Turin map…",
                                )
                                isValidatorBroken -> tr(
                                    "Tranquillo, funziona comunque (solo un po' storta). Trascina il pass o tocca il pulsante.",
                                    "No worries, it still works (just a bit crooked). Slide the pass or tap the button.",
                                )
                                else -> tr(
                                    "Trascina il pass nella fessura oppure tocca il pulsante per aprire subito la mappa.",
                                    "Slide your pass into the slot or tap the button to open the map right away.",
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                            color = TextSubtitle,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            tr("Stile", "Style") to if (uiState.settings.appVisualStyle == AppVisualStyle.MATERIAL_EXPRESSIVE) {
                                "Expressive"
                            } else {
                                uiState.settings.appVisualStyle.labelIt
                            },
                            tr("Mappa", "Map") to effectiveMapStyle.labelIt,
                            tr("Linee", "Lines") to summaryLinesText,
                        ).forEach { (label, value) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(summaryChipBg, RoundedCornerShape(14.dp))
                                    .border(1.dp, summaryChipBorder, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = label.uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.7.sp,
                                    ),
                                    color = TextSubtitle.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (!isValidated) {
                        Text(
                            text = tr(
                                "Potrai modificare stile, mappa o linee preferite in qualsiasi momento dalle Impostazioni.",
                                "You can change style, map, or favorite lines anytime in Settings.",
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
                            color = TextSubtitle.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingTopBar(
    currentStep: Int,
    isValidated: Boolean,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    onBack: () -> Unit,
    onJumpToStep: (Int) -> Unit,
    onSkip: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        if (currentStep > 0 && !isValidated) {
            val backInteraction = remember { MutableInteractionSource() }
            val backDesc = tr("Torna al passo precedente", "Go to previous step")
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = backDesc
                    }
                    .glassInteractive(
                        interactionSource = backInteraction,
                        enableHoverScale = false,
                        hapticKind = null,
                        onClick = onBack,
                    )
                    .testTag("onboarding_back_button"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                            shape = CircleShape,
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, GlassPillBorder, CircleShape)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.width(48.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (index in 0 until TOTAL_ONBOARDING_STEPS) {
                val isCurrent = index == currentStep
                val isCompleted = index < currentStep
                val width by animateDpAsState(
                    targetValue = if (isCurrent) 26.dp else 8.dp,
                    animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                    label = "onboarding_dot_w_$index",
                )
                val dotColor by animateColorAsState(
                    targetValue = when {
                        isCurrent -> primaryAccent
                        isCompleted -> primaryAccent.copy(alpha = 0.48f)
                        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.65f)
                        else -> Color.White.copy(alpha = 0.22f)
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(200),
                    label = "onboarding_dot_c_$index",
                )
                val dotInt = remember(index) { MutableInteractionSource() }
                val stepDesc = tr("Torna al passo ${index + 1} di $TOTAL_ONBOARDING_STEPS", "Go to step ${index + 1} of $TOTAL_ONBOARDING_STEPS")
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = if (isCompleted && !isValidated) 24.dp else 12.dp, minHeight = 48.dp)
                        .then(
                            if (isCompleted && !isValidated) {
                                Modifier
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = stepDesc
                                    }
                                    .glassInteractive(dotInt, enableHoverScale = false, hapticKind = null) {
                                        onJumpToStep(index)
                                    }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(dotColor, CircleShape),
                    )
                }
            }
        }

        if (!isValidated) {
            val skipInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .glassInteractive(
                        interactionSource = skipInteraction,
                        enableHoverScale = false,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onSkip,
                    )
                    .testTag("onboarding_skip_button"),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            color = if (isExpressive) colorScheme.surfaceContainerHigh else GlassPillFill,
                            shape = RoundedCornerShape(999.dp),
                        )
                        .then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier.border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = tr("Salta", "Skip"),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextSubtitle,
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.align(Alignment.CenterEnd).width(48.dp))
        }
    }
}

@Composable
private fun OnboardingPrimaryCtaBar(
    currentStep: Int,
    isValidated: Boolean,
    isValidatorBroken: Boolean = false,
    hasFavorites: Boolean,
    onPrimaryClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()

    val label = when {
        isValidated && isValidatorBroken -> tr("Convalidato? · Si parte!", "Validated? · Let's ride!")
        isValidated -> tr("Convalidato · Buon viaggio!", "Validated · Enjoy your ride!")
        currentStep == 0 -> tr("Prendi il biglietto", "Take your pass")
        currentStep in 1..3 -> tr("Continua", "Continue")
        currentStep == 4 -> if (hasFavorites) {
            tr("Stampa e vai alla convalida", "Print & continue to validate")
        } else {
            tr("Continua senza preferite", "Continue without favorites")
        }
        else -> tr("Convalida e sali a bordo", "Validate & hop aboard")
    }

    val buttonTag = if (currentStep == TOTAL_ONBOARDING_STEPS - 1) {
        "onboarding_validate_button"
    } else {
        "onboarding_next_button"
    }

    val expressiveCorner by animateDpAsState(
        targetValue = if (pressed) 16.dp else 28.dp,
        animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
        label = "onboarding_cta_corner",
    )
    val shape = RoundedCornerShape(if (isExpressive) expressiveCorner else 999.dp)
    val validatedFill = if (isValidatorBroken) ValidatorBreakdownPalette.RuinedInkDark else liveEmerald
    val activeFill = if (isValidated) validatedFill else primaryAccent

    val surfaceModifier = if (isExpressive) {
        Modifier
            .clip(shape)
            .background(if (isValidated) validatedFill else colorScheme.primary, shape)
    } else {
        Modifier
            .clip(shape)
            .background(Color(0xE6111724), shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        activeFill.copy(alpha = if (pressed) 0.38f else 0.28f),
                        activeFill.copy(alpha = if (pressed) 0.20f else 0.14f),
                    ),
                ),
                shape,
            )
            .border(
                width = 1.25.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        activeFill.copy(alpha = 0.86f),
                        Color.White.copy(alpha = 0.26f),
                        activeFill.copy(alpha = 0.50f),
                    ),
                ),
                shape = shape,
            )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = null,
                onClick = onPrimaryClick,
            )
            .then(surfaceModifier)
            .testTag(buttonTag),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = Pair(label, isValidated),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(110)) },
            label = "onboarding_cta_label",
        ) { (text, done) ->
            val isDarkSurface = ToBusThemeTokens.isDarkSurface
            val expressiveTextColor = when {
                done && isValidatorBroken -> Color.White
                done && isDarkSurface -> Color(0xFF062016)
                done -> Color.White
                else -> colorScheme.onPrimary
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    ),
                    color = if (isExpressive) expressiveTextColor else TextHero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = if (done) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = if (isExpressive) expressiveTextColor else activeFill,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun buildClipAboveTopShape(horizontalPadPx: Float, bottomPadPx: Float): GenericShape =
    GenericShape { size, _ ->
        addRect(
            Rect(
                left = -horizontalPadPx,
                top = 0f,
                right = size.width + horizontalPadPx,
                bottom = size.height + bottomPadPx,
            ),
        )
    }

@Composable
private fun OnboardingContinuousHeroStage(
    currentStep: Int,
    uiState: ToBusUiState,
    ticketFavoriteLines: List<String> = uiState.favoriteLines,
    effectiveMapStyle: MapStyle,
    effectiveMapIsDark: Boolean,
    sharedMapPreviewCache: MutableMap<OnboardingMapPreviewKey, Bitmap>,
    isValidated: Boolean,
    isReducedMotion: Boolean,
    isWidePane: Boolean,
    validatorController: OnboardingValidatorController,
    ticketPulseAccent: Color?,
    ticketPulseSeq: Int,
    haptics: OnboardingHaptics,
    onTuckedTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isPassFocused = currentStep == 0 || currentStep == 1 || currentStep == 4
    val isValidatorStep = currentStep == 5
    val isCenteredCard = isPassFocused || isValidatorStep
    val clipAboveTopShape = remember(density) {
        val hPadPx = with(density) { 120.dp.toPx() }
        val bPadPx = with(density) { 140.dp.toPx() }
        buildClipAboveTopShape(hPadPx, bPadPx)
    }
    val peekNudge = remember { Animatable(0f) }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val stageWidthPx = with(density) { maxWidth.toPx() }
        val peekVisiblePx = with(density) { 30.dp.toPx() }
        val peekNudgeMaxPx = with(density) { 26.dp.toPx() }
        val passSpring = if (isReducedMotion) {
            snap<Float>()
        } else {
            spring(dampingRatio = 0.72f, stiffness = 265f)
        }
        val passTxState = animateFloatAsState(
            targetValue = when {
                isCenteredCard -> 0f
                isWidePane -> -stageWidthPx * 0.62f
                else -> -(0.92f * stageWidthPx - peekVisiblePx)
            },
            animationSpec = passSpring,
            label = "continuous_pass_tx",
        )
        val passScaleState = animateFloatAsState(
            targetValue = when {
                isCenteredCard -> 1f
                isWidePane -> 0.78f
                else -> 0.84f
            },
            animationSpec = passSpring,
            label = "continuous_pass_scale",
        )
        val passRotZState = animateFloatAsState(
            targetValue = when {
                isCenteredCard -> 0f
                isWidePane -> -6f
                else -> -4.5f
            },
            animationSpec = passSpring,
            label = "continuous_pass_rotz",
        )
        val passAlphaState = animateFloatAsState(
            targetValue = if (isCenteredCard) 1f else 0.92f,
            animationSpec = if (isReducedMotion) snap() else tween(220),
            label = "continuous_pass_alpha",
        )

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
        val ticketPeekInteraction = remember { MutableInteractionSource() }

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
                // Single continuous boarding pass container across ALL Steps 0..5.
                // Top padding smoothly lowers the clip edge to just inside the front scanner lip on Step 5.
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
                        enableTouchTilt = isPassFocused,
                        isTucked = !isCenteredCard,
                        insertProgressProvider = { if (isValidatorStep) validatorController.progress else 0f },
                        pulseAccent = ticketPulseAccent,
                        pulseSeq = ticketPulseSeq,
                        haptics = haptics,
                        modifier = Modifier
                            .then(if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier.fillMaxWidth())
                            .padding(horizontal = validatorPassSideInset.coerceAtLeast(0.dp))
                            .zIndex(if (isCenteredCard) 2f else 0f)
                            .then(if (isValidatorStep) validatorController.dragModifier else Modifier)
                            .graphicsLayer {
                                val tension = if (isValidatorStep) validatorController.resistanceTension else 0f
                                val nudge = if (!isCenteredCard && !isReducedMotion) peekNudge.value else 0f
                                val stretchScaleX = if (!isReducedMotion && tension > 0.005f) 1f - tension * 0.028f else 1f
                                val stretchScaleY = if (!isReducedMotion && tension > 0.005f) 1f + tension * 0.032f else 1f
                                val nudgeScale = 1f + nudge * 0.045f
                                translationX = passTxState.value + nudge * peekNudgeMaxPx
                                translationY = validatorController.slideOffsetPx
                                scaleX = passScaleState.value * stretchScaleX * nudgeScale
                                scaleY = passScaleState.value * stretchScaleY * nudgeScale
                                rotationX = if (!isReducedMotion && tension > 0.005f) -tension * 10.5f else 0f
                                rotationZ = passRotZState.value + nudge * 5.2f
                                alpha = (passAlphaState.value + nudge * 0.08f).coerceIn(0f, 1f)
                                if (!isReducedMotion && tension > 0.005f) {
                                    cameraDistance = 15f * density.density
                                }
                            }
                            .then(
                                if (!isCenteredCard) {
                                    Modifier.clickable(
                                        interactionSource = ticketPeekInteraction,
                                        indication = null,
                                    ) {
                                        haptics.playTicketPickup()
                                        onTuckedTap()
                                        if (!isReducedMotion) {
                                            scope.launch {
                                                peekNudge.animateTo(
                                                    targetValue = 1f,
                                                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 460f),
                                                )
                                                peekNudge.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(dampingRatio = 0.54f, stiffness = 290f),
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            )
                            .then(if (isValidatorStep) Modifier.testTag("onboarding_draggable_ticket") else Modifier),
                    )

                    // Real Turin Map Preview (Step 2) or Real Stop Popup (Step 3) in focus beside tucked pass
                    androidx.compose.animation.AnimatedVisibility(
                        visible = currentStep == 2 || currentStep == 3,
                        enter = if (isReducedMotion) {
                            fadeIn(tween(120))
                        } else {
                            fadeIn(tween(240)) + slideInHorizontally(
                                spring(dampingRatio = 0.78f, stiffness = 320f),
                            ) { it / 2 } + scaleIn(initialScale = if (isWidePane) 0.92f else 0.94f)
                        },
                        exit = if (isReducedMotion) {
                            fadeOut(tween(100))
                        } else {
                            fadeOut(tween(150)) + slideOutHorizontally(tween(170)) { it / 2 } + scaleOut(targetScale = if (isWidePane) 0.92f else 0.94f)
                        },
                        modifier = Modifier
                            .then(if (isWidePane) Modifier else Modifier.fillMaxWidth())
                            .zIndex(1f)
                            .padding(start = if (isWidePane) 38.dp else 36.dp),
                    ) {
                        var lastPreviewStep by remember { mutableIntStateOf(2) }
                        if (currentStep == 2 || currentStep == 3) {
                            lastPreviewStep = currentStep
                        }
                        AnimatedContent(
                            targetState = lastPreviewStep,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                                } else {
                                    val forward = targetState >= initialState
                                    val enterSlide = slideInHorizontally(
                                        spring(dampingRatio = 0.76f, stiffness = 340f),
                                    ) { if (forward) it / 3 else -it / 3 }
                                    val exitSlide = slideOutHorizontally(
                                        tween(180, easing = FastOutSlowInEasing),
                                    ) { if (forward) -it / 4 else it / 4 }
                                    (fadeIn(tween(210)) + enterSlide + scaleIn(initialScale = 0.96f))
                                        .togetherWith(fadeOut(tween(140)) + exitSlide + scaleOut(targetScale = 0.96f))
                                        .using(SizeTransform(clip = false))
                                }
                            },
                            label = "onboarding_hero_preview_swap",
                        ) { previewStep ->
                            when (previewStep) {
                                2 -> OnboardingRealMapPreviewCard(
                                    mapStyle = effectiveMapStyle,
                                    autoMapStyle = uiState.settings.autoMapStyle,
                                    routePalette = uiState.settings.routeColorPalette,
                                    sharedBitmapCache = sharedMapPreviewCache,
                                    modifier = if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier,
                                )
                                else -> OnboardingStopPopupDemoCard(
                                    routePalette = uiState.settings.routeColorPalette,
                                    nowMillis = uiState.nowMillis,
                                    isLightBasemap = !effectiveMapIsDark,
                                    haptics = haptics,
                                    modifier = if (isWidePane) Modifier.widthIn(max = 420.dp) else Modifier,
                                )
                            }
                        }
                    }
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
