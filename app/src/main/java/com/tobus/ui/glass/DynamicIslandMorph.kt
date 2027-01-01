package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.foundation.sheetHandleClose
import com.tobus.ui.theme.OverlayCardDarkBottom
import com.tobus.ui.theme.OverlayCardDarkTop
import com.tobus.ui.theme.OverlayCardLightBottom
import com.tobus.ui.theme.OverlayCardLightTop
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.SmokedGlassFill
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * Exposes the 2D handle/header drag modifier for expanded Dynamic Island cards:
 * - Swiping downward smoothly dismisses back into the Dynamic Island (tolerating slight diagonal flicks).
 * - Pulling upward or sideways applies taut exponential rubber-band resistance, escalating haptic creaks,
 *   subtle 3D tilt, and elastic spring rebound on release.
 * Attach ONLY to the top header/handle region of expanded cards so scrollable bodies never lose touch ownership.
 */
val LocalDynamicIslandHeaderDragModifier = compositionLocalOf<Modifier> { Modifier }

/** Width of the shell at this frame, for what lives in the dock: read it only while drawing. */
internal val LocalIslandShellWidthPx = staticCompositionLocalOf<(() -> Float)?> { null }

private data class DynamicIslandTargetSize(
    val widthPx: Int,
    val heightPx: Int,
    val isExpanded: Boolean,
    val followsKeyboard: Boolean = false,
    val keyboardHeightPx: Int = 0,
) {
    // Only snap height changes driven by keyboard movement, not content transitions (e.g. Bus/Stop -> LinePicker)
    // where AnimatedContent reports the previous card's height on frame 1 before switching to the picker's height.
    fun isKeyboardResizeFrom(previous: DynamicIslandTargetSize?): Boolean =
        previous != null &&
            previous.followsKeyboard &&
            followsKeyboard &&
            previous.keyboardHeightPx != keyboardHeightPx
}

private val IslandOpenSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 405f)
private val IslandCloseSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 385f)
private val IslandResizeSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 400f)
private val ExpressiveIslandOpenSpring = ExpressiveMotion.defaultSpatial<Float>()
private val ExpressiveIslandCloseSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 385f)
private val ExpressiveIslandResizeSpring = ExpressiveMotion.defaultSpatial<Float>()

private val ElasticReboundSpring = spring<Float>(dampingRatio = 0.42f, stiffness = 420f)
private val DismissSettleSpring = spring<Float>(dampingRatio = 0.90f, stiffness = 360f)
private val SoftSettleSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 430f)
private val TabletDismissFadeEasing = CubicBezierEasing(0.35f, 0.0f, 0.65f, 1.0f)

private class DragSettleJobs {
    var x: Job? = null
    var y: Job? = null
    var tension: Job? = null
    var exitGlide: Job? = null

    fun cancelAll() {
        x?.cancel()
        y?.cancel()
        tension?.cancel()
        exitGlide?.cancel()
        x = null
        y = null
        tension = null
        exitGlide = null
    }
}

private class LastIslandTargetHolder {
    var target: DynamicIslandTargetSize? = null

    /** The one the size animations are heading to: it follows [target] one frame later. */
    var applied: DynamicIslandTargetSize? = null
}

/**
 * Apple Dynamic Island–style morphing Liquid Glass container.
 * Smoothly expands a compact glass pill into an inspector card (and collapses back)
 * without re-measuring children on every animation frame, and provides tactile rubber-band
 * handle physics with escalating resistance haptics and spring rebound.
 */
@Composable
fun DynamicIslandMorphContainer(
    isExpanded: Boolean,
    keepExpandedContentMounted: Boolean,
    accentTint: Color?,
    isLightBasemap: Boolean,
    maxAvailableHeight: Dp,
    onCollapseSettled: () -> Unit,
    modifier: Modifier = Modifier,
    dockWidth: Dp = 244.dp,
    dockHeight: Dp = 52.dp,
    dockCornerRadius: Dp = 26.dp,
    expandedCornerRadius: Dp = 24.dp,
    expandedHorizontalPadding: Dp = 16.dp,
    expandedMaxWidth: Dp = 560.dp,
    maxExpandedHeightFraction: Float = 0.78f,
    followsKeyboard: Boolean = false,
    keyboardHeightPx: Int = 0,
    horizontalAnchor: Alignment.Horizontal = Alignment.CenterHorizontally,
    hideShellWhenCollapsed: Boolean = false,
    animateInitialExpand: Boolean = false,
    allowEndEdgeDismiss: Boolean = false,
    expandedSurfaceTopOverride: Color? = null,
    expandedSurfaceBottomOverride: Color? = null,
    expandedBorderOverride: Color? = null,
    useNeutralCollapsedExpressiveTone: Boolean = false,
    trailingIslandWidth: Dp = 0.dp,
    trailingIslandGap: Dp = 0.dp,
    isTrailingIslandTucked: Boolean = false,
    externalSwipeOffsetPx: () -> Float = { 0f },
    dockInteractionSource: InteractionSource? = null,
    handleTapHaptic: LightHapticKind? = LightHapticKind.SHEET_CLOSE,
    shellAlphaMultiplier: () -> Float = { 1f },
    shellScaleMultiplier: () -> Float = { 1f },
    shellOffsetYPx: () -> Float = { 0f },
    onCollapsedBoundsChanged: ((Rect) -> Unit)? = null,
    onSwipeDismiss: (() -> Unit)? = null,
    trailingIslandContent: (@Composable (isInteractive: Boolean) -> Unit)? = null,
    dockContent: (@Composable (isInteractive: Boolean) -> Unit)? = null,
    expandedContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val rtlSign = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val latestIsExpressive by rememberUpdatedState(isExpressive)
    val latestIsExpanded by rememberUpdatedState(isExpanded)
    val latestOnSwipeDismiss by rememberUpdatedState(onSwipeDismiss)
    val latestOnCollapseSettled by rememberUpdatedState(onCollapseSettled)
    val latestHideShellWhenCollapsed by rememberUpdatedState(hideShellWhenCollapsed)
    val latestAllowEndEdgeDismiss by rememberUpdatedState(allowEndEdgeDismiss)
    val latestOnCollapsedBoundsChanged by rememberUpdatedState(onCollapsedBoundsChanged)

    val outerAlignment = when (horizontalAnchor) {
        Alignment.End -> Alignment.BottomEnd
        Alignment.Start -> Alignment.BottomStart
        else -> Alignment.BottomCenter
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = outerAlignment,
    ) {
        val maxContainerWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val dockWidthPx = with(density) { dockWidth.roundToPx() }.coerceAtMost(maxContainerWidthPx).coerceAtLeast(1)
        val dockHeightPx = with(density) { dockHeight.roundToPx() }.coerceAtLeast(1)
        val horizPadPx = with(density) { expandedHorizontalPadding.roundToPx() }
        val expandedMaxWidthPx = with(density) { expandedMaxWidth.roundToPx() }
        val expandedWidthPx = (maxContainerWidthPx - horizPadPx * 2)
            .coerceAtMost(expandedMaxWidthPx)
            .coerceAtLeast(dockWidthPx)
        val maxExpandedHeightPx = with(density) { (maxAvailableHeight * maxExpandedHeightFraction).roundToPx() }
            .coerceAtLeast(dockHeightPx)
        val hasTrailingIsland = trailingIslandContent != null && trailingIslandWidth > 0.dp
        val trailingWidthPx = remember(density, trailingIslandWidth) { with(density) { trailingIslandWidth.toPx() } }
        val trailingGapPx = remember(density, trailingIslandGap) { with(density) { trailingIslandGap.toPx() } }
        val collapsedPairOffsetPx = if (hasTrailingIsland) {
            -((trailingWidthPx + trailingGapPx) * 0.5f)
        } else {
            0f
        }
        val trailingTuckSlidePx = remember(density) { with(density) { 12.dp.toPx() } }
        val isTrailingVisible = hasTrailingIsland && !isExpanded && !isTrailingIslandTucked
        // Tucked with the shell closed, the pair is one: the shell goes to the middle
        val pairFraction by animateFloatAsState(
            targetValue = if (isTrailingIslandTucked) 0f else 1f,
            animationSpec = when {
                LocalToBusReducedMotion.current -> snap()
                ToBusThemeTokens.isExpressive -> ExpressiveMotion.fastSpatial()
                else -> LiquidGlassMotion.silkyFast()
            },
            label = "dynamic_island_pair",
        )
        val trailingRevealAnim = remember { Animatable(if (isTrailingVisible) 1f else 0f) }
        val expandProgressAnim = remember { Animatable(if (isExpanded) 1f else 0f) }

        val widthAnim = remember { Animatable(dockWidthPx.toFloat()) }
        val heightAnim = remember { Animatable(dockHeightPx.toFloat()) }
        val shellAlphaAnim = remember {
            Animatable(if (hideShellWhenCollapsed && !(isExpanded && !animateInitialExpand)) 0f else 1f)
        }
        val dockAlphaAnim = remember {
            Animatable(if (dockContent == null || isExpanded) 0f else 1f)
        }
        val inspectorAlphaAnim = remember {
            Animatable(if (isExpanded && !animateInitialExpand) 1f else 0f)
        }

        // Zero-allocation, draw-phase-only drag offsets & elastic tension
        val dragXState = remember { mutableFloatStateOf(0f) }
        val dragYState = remember { mutableFloatStateOf(0f) }
        val dragTensionState = remember { mutableFloatStateOf(0f) }
        val dragSettleJobs = remember { DragSettleJobs() }
        var isDraggingHandle by remember { mutableStateOf(false) }
        var swipeDismissInProgress by remember { mutableStateOf(false) }
        var exitGlideRunning by remember { mutableStateOf(false) }
        var tabletCollapseReady by remember { mutableStateOf(false) }

        val isReducedMotion = LocalToBusReducedMotion.current
        val latestIsReducedMotion by rememberUpdatedState(isReducedMotion)
        val latestAnimateInitialExpand by rememberUpdatedState(animateInitialExpand)
        val latestDockWidthPx by rememberUpdatedState(dockWidthPx)
        val latestDockHeightPx by rememberUpdatedState(dockHeightPx)
        val latestExpandedWidthPx by rememberUpdatedState(expandedWidthPx)

        val dismissThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
        val rightDismissThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }
        val flingVelocityThresholdPx = remember(density) { with(density) { 920.dp.toPx() } }
        val minFlingDragPx = remember(density) { with(density) { 24.dp.toPx() } }
        val tabletDismissThresholdPx = remember(density) { with(density) { 112.dp.toPx() } }
        val tabletModerateFlingVelPx = remember(density) { with(density) { 380.dp.toPx() } }
        val tabletModerateFlingDragPx = remember(density) { with(density) { 64.dp.toPx() } }
        val tabletFastFlingVelPx = remember(density) { with(density) { 1350.dp.toPx() } }
        val tabletFastFlingDragPx = remember(density) { with(density) { 48.dp.toPx() } }
        val tabletMaxExitVelPx = remember(density) { with(density) { 1050.dp.toPx() } }
        val tabletMaxCrossVelPx = remember(density) { with(density) { 360.dp.toPx() } }
        val tabletMinRemainingGlidePx = remember(density) { with(density) { 160.dp.toPx() } }
        val tabletMaxDownGlidePx = remember(density) { with(density) { 380.dp.toPx() } }
        val tabletExitSpringThresholdPx = remember(density) { with(density) { 10.dp.toPx() } }
        val tabletCloseDriftPx = remember(density) { with(density) { 18.dp.toPx() } }
        val maxUpStretchPx = remember(density) { with(density) { 42.dp.toPx() } }
        val maxSideStretchPx = remember(density) { with(density) { 34.dp.toPx() } }
        val offscreenPadPx = remember(density) { with(density) { 40.dp.toPx() } }
        val latestDismissThresholdPx by rememberUpdatedState(dismissThresholdPx)
        val latestRightDismissThresholdPx by rememberUpdatedState(rightDismissThresholdPx)
        val latestFlingVelocityPx by rememberUpdatedState(flingVelocityThresholdPx)
        val latestMinFlingDragPx by rememberUpdatedState(minFlingDragPx)
        val latestTabletDismissThresholdPx by rememberUpdatedState(tabletDismissThresholdPx)
        val latestTabletModerateFlingVelPx by rememberUpdatedState(tabletModerateFlingVelPx)
        val latestTabletModerateFlingDragPx by rememberUpdatedState(tabletModerateFlingDragPx)
        val latestTabletFastFlingVelPx by rememberUpdatedState(tabletFastFlingVelPx)
        val latestTabletFastFlingDragPx by rememberUpdatedState(tabletFastFlingDragPx)
        val latestTabletMaxExitVelPx by rememberUpdatedState(tabletMaxExitVelPx)
        val latestTabletMaxCrossVelPx by rememberUpdatedState(tabletMaxCrossVelPx)
        val latestTabletMinRemainingGlidePx by rememberUpdatedState(tabletMinRemainingGlidePx)
        val latestTabletMaxDownGlidePx by rememberUpdatedState(tabletMaxDownGlidePx)
        val latestTabletExitSpringThresholdPx by rememberUpdatedState(tabletExitSpringThresholdPx)
        val latestMaxUpStretchPx by rememberUpdatedState(maxUpStretchPx)
        val latestMaxSideStretchPx by rememberUpdatedState(maxSideStretchPx)
        val latestOffscreenPadPx by rememberUpdatedState(offscreenPadPx)

        val targetSizeFlow = remember { MutableStateFlow<DynamicIslandTargetSize?>(null) }
        val lastTargetHolder = remember { LastIslandTargetHolder() }
        var sizeSettledTick by remember { mutableIntStateOf(0) }

        LaunchedEffect(isExpanded, isReducedMotion, hideShellWhenCollapsed) {
            if (!isExpanded) {
                isDraggingHandle = false
            }
            if (!isExpanded && !hideShellWhenCollapsed &&
                (dragYState.floatValue != 0f || dragXState.floatValue != 0f) &&
                dragSettleJobs.y?.isActive != true && dragSettleJobs.x?.isActive != true
            ) {
                if (isReducedMotion) {
                    dragXState.floatValue = 0f
                    dragYState.floatValue = 0f
                    dragTensionState.floatValue = 0f
                } else {
                    dragSettleJobs.cancelAll()
                    dragSettleJobs.x = launch {
                        animate(dragXState.floatValue, 0f, animationSpec = DismissSettleSpring) { v, _ ->
                            dragXState.floatValue = v
                        }
                    }
                    dragSettleJobs.y = launch {
                        animate(dragYState.floatValue, 0f, animationSpec = DismissSettleSpring) { v, _ ->
                            dragYState.floatValue = v
                        }
                    }
                    dragSettleJobs.tension = launch {
                        animate(dragTensionState.floatValue, 0f, animationSpec = DismissSettleSpring) { v, _ ->
                            dragTensionState.floatValue = v
                        }
                    }
                }
            } else if (isExpanded) {
                swipeDismissInProgress = false
                exitGlideRunning = false
                tabletCollapseReady = false
                if (!isDraggingHandle && (dragYState.floatValue != 0f || dragXState.floatValue != 0f)) {
                    dragSettleJobs.cancelAll()
                    dragXState.floatValue = 0f
                    dragYState.floatValue = 0f
                    dragTensionState.floatValue = 0f
                }
            }
        }

        // Collapse target is known immediately without waiting for an extra layout pass.
        // On tablet floating cards (hideShellWhenCollapsed), keep full size until fade/glide finishes.
        LaunchedEffect(isExpanded, dockWidthPx, dockHeightPx, hideShellWhenCollapsed) {
            if (!isExpanded && !hideShellWhenCollapsed) {
                val target = DynamicIslandTargetSize(
                    widthPx = dockWidthPx,
                    heightPx = dockHeightPx,
                    isExpanded = false,
                )
                lastTargetHolder.target = target
                targetSizeFlow.value = target
            }
        }

        LaunchedEffect(Unit) {
            var initialized = false
            var wasExpanded = false
            var sizeAnimJob: Job? = null

            targetSizeFlow.filterNotNull().collect { target ->
                val desiredW = target.widthPx.toFloat()
                val desiredH = target.heightPx.toFloat()
                val reduced = latestIsReducedMotion
                val previous = lastTargetHolder.applied
                if (target.isKeyboardResizeFrom(previous)) {
                    // The layout is already at the new height (see below): only what is left of a running spring goes on
                    val left = heightAnim.targetValue - heightAnim.value
                    val velocity = heightAnim.velocity
                    lastTargetHolder.applied = target
                    sizeAnimJob?.cancel()
                    heightAnim.snapTo(desiredH - left)
                    sizeAnimJob = launch {
                        launch { if (widthAnim.value != desiredW) widthAnim.animateTo(desiredW, IslandResizeSpring) }
                        // Also when nothing is left: it moves the target that the layout reads
                        heightAnim.animateTo(desiredH, if (reduced) snap() else IslandResizeSpring, velocity)
                        sizeSettledTick++
                    }
                    return@collect
                }
                lastTargetHolder.applied = target

                if (!initialized) {
                    initialized = true
                    wasExpanded = target.isExpanded
                    if (target.widthPx != latestDockWidthPx || target.heightPx != latestDockHeightPx) {
                        val openSpec = if (latestIsExpressive) ExpressiveIslandOpenSpring else IslandOpenSpring
                        sizeAnimJob?.cancel()
                        sizeAnimJob = launch {
                            val wJob = launch {
                                if (latestAnimateInitialExpand && target.isExpanded && !reduced) {
                                    widthAnim.animateTo(desiredW, openSpec)
                                } else {
                                    widthAnim.snapTo(desiredW)
                                }
                            }
                            val hJob = launch {
                                if (latestAnimateInitialExpand && target.isExpanded && !reduced) {
                                    heightAnim.animateTo(desiredH, openSpec)
                                } else {
                                    heightAnim.snapTo(desiredH)
                                }
                            }
                            wJob.join()
                            hJob.join()
                            sizeSettledTick++
                        }
                    } else {
                        sizeSettledTick++
                    }
                } else {
                    val spec = when {
                        !wasExpanded && target.isExpanded -> if (latestIsExpressive) ExpressiveIslandOpenSpring else IslandOpenSpring
                        wasExpanded && !target.isExpanded -> if (latestIsExpressive) ExpressiveIslandCloseSpring else IslandCloseSpring
                        !wasExpanded && !target.isExpanded -> if (latestIsExpressive) ExpressiveMotion.defaultSpatial() else LiquidGlassMotion.silkySpatial()
                        else -> if (latestIsExpressive) ExpressiveIslandResizeSpring else IslandResizeSpring
                    }
                    wasExpanded = target.isExpanded
                    val needsWidth = widthAnim.targetValue != desiredW || abs(widthAnim.value - desiredW) > 0.5f
                    val needsHeight = heightAnim.targetValue != desiredH || abs(heightAnim.value - desiredH) > 0.5f
                    if (needsWidth || needsHeight) {
                        sizeAnimJob?.cancel()
                        sizeAnimJob = launch {
                            val wJob = launch {
                                if (reduced) {
                                    widthAnim.snapTo(desiredW)
                                } else {
                                    widthAnim.animateTo(desiredW, spec)
                                }
                            }
                            val hJob = launch {
                                if (reduced) {
                                    heightAnim.snapTo(desiredH)
                                } else {
                                    heightAnim.animateTo(desiredH, spec)
                                }
                            }
                            wJob.join()
                            hJob.join()
                            sizeSettledTick++
                        }
                    } else {
                        sizeSettledTick++
                    }
                }
            }
        }

        LaunchedEffect(isExpanded, hideShellWhenCollapsed, swipeDismissInProgress, isReducedMotion) {
            if (hideShellWhenCollapsed) {
                launch {
                    if (isReducedMotion) {
                        shellAlphaAnim.snapTo(if (isExpanded) 1f else 0f)
                    } else if (isExpanded) {
                        shellAlphaAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                        )
                    } else if (swipeDismissInProgress) {
                        shellAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 250, delayMillis = 90, easing = TabletDismissFadeEasing),
                        )
                    } else {
                        shellAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                        )
                    }
                }
            } else {
                launch { shellAlphaAnim.snapTo(1f) }
            }

            if (isExpanded) {
                if (dockContent != null) {
                    launch {
                        if (isReducedMotion) {
                            dockAlphaAnim.snapTo(0f)
                        } else {
                            dockAlphaAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                            )
                        }
                    }
                }
                launch {
                    if (isReducedMotion) {
                        inspectorAlphaAnim.snapTo(1f)
                    } else {
                        inspectorAlphaAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 185, delayMillis = 36, easing = FastOutSlowInEasing),
                        )
                    }
                }
            } else {
                launch {
                    if (isReducedMotion) {
                        inspectorAlphaAnim.snapTo(0f)
                    } else if (hideShellWhenCollapsed && swipeDismissInProgress) {
                        inspectorAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 250, delayMillis = 90, easing = TabletDismissFadeEasing),
                        )
                    } else if (hideShellWhenCollapsed) {
                        inspectorAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                        )
                    } else {
                        inspectorAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                        )
                    }
                }
                if (dockContent != null) {
                    launch {
                        if (isReducedMotion) {
                            dockAlphaAnim.snapTo(1f)
                        } else {
                            dockAlphaAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 165, delayMillis = 32, easing = FastOutSlowInEasing),
                            )
                        }
                    }
                }
            }
        }

        LaunchedEffect(
            isExpanded,
            hideShellWhenCollapsed,
            swipeDismissInProgress,
            exitGlideRunning,
            tabletCollapseReady,
            shellAlphaAnim.isRunning,
            inspectorAlphaAnim.isRunning,
            widthAnim.isRunning,
            heightAnim.isRunning,
            sizeSettledTick,
        ) {
            if (isExpanded) return@LaunchedEffect
            val inspectorCleared = inspectorAlphaAnim.value <= 0.005f && !inspectorAlphaAnim.isRunning
            if (hideShellWhenCollapsed) {
                val shellCleared = shellAlphaAnim.value <= 0.005f && !shellAlphaAnim.isRunning
                if (shellCleared &&
                    inspectorCleared &&
                    !exitGlideRunning &&
                    !widthAnim.isRunning &&
                    !heightAnim.isRunning &&
                    !tabletCollapseReady
                ) {
                    widthAnim.snapTo(dockWidthPx.toFloat())
                    heightAnim.snapTo(dockHeightPx.toFloat())
                    val dockTarget = DynamicIslandTargetSize(
                        widthPx = dockWidthPx,
                        heightPx = dockHeightPx,
                        isExpanded = false,
                    )
                    lastTargetHolder.target = dockTarget
                    targetSizeFlow.value = dockTarget
                    tabletCollapseReady = true
                    dragXState.floatValue = 0f
                    dragYState.floatValue = 0f
                    dragTensionState.floatValue = 0f
                    swipeDismissInProgress = false
                    latestOnCollapseSettled()
                }
            } else {
                val sizeSettledForClose = abs(widthAnim.value - dockWidthPx) <= 2f &&
                    abs(heightAnim.value - dockHeightPx) <= 2f
                if (sizeSettledForClose &&
                    inspectorCleared &&
                    !widthAnim.isRunning &&
                    !heightAnim.isRunning
                ) {
                    latestOnCollapseSettled()
                }
            }
        }

        val effectiveExpandedCorner = if (isExpressive) 28.dp else expandedCornerRadius
        val effectiveDockCorner = dockCornerRadius
        val cornerRadiusState = animateDpAsState(
            targetValue = if (isExpanded || hideShellWhenCollapsed) effectiveExpandedCorner else effectiveDockCorner,
            animationSpec = when {
                isReducedMotion -> snap()
                isExpressive -> ExpressiveMotion.defaultSpatial()
                else -> spring(dampingRatio = 0.78f, stiffness = 420f)
            },
            label = "dynamic_island_corner",
        )
        val shapeCache = remember { HashMap<Int, RoundedCornerShape>(16) }

        LaunchedEffect(isExpanded, isReducedMotion, isExpressive) {
            if (!hasTrailingIsland) {
                expandProgressAnim.snapTo(if (isExpanded) 1f else 0f)
            } else if (isReducedMotion) {
                expandProgressAnim.snapTo(if (isExpanded) 1f else 0f)
            } else {
                val spec = if (isExpanded) {
                    if (isExpressive) ExpressiveIslandOpenSpring else IslandOpenSpring
                } else {
                    if (isExpressive) ExpressiveIslandCloseSpring else IslandCloseSpring
                }
                expandProgressAnim.animateTo(if (isExpanded) 1f else 0f, animationSpec = spec)
            }
        }

        LaunchedEffect(isTrailingVisible, isReducedMotion, isExpressive) {
            if (!hasTrailingIsland) {
                trailingRevealAnim.snapTo(0f)
            } else if (isReducedMotion) {
                trailingRevealAnim.snapTo(if (isTrailingVisible) 1f else 0f)
            } else if (isTrailingVisible) {
                if (trailingRevealAnim.value < 0.05f) {
                    kotlinx.coroutines.delay(35L)
                }
                trailingRevealAnim.animateTo(
                    targetValue = 1f,
                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                )
            } else {
                trailingRevealAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                )
            }
        }

        val expressiveDockChrome = expressiveMapControlChrome(
            tone = if (useNeutralCollapsedExpressiveTone) {
                ExpressiveMapChromeTone.NEUTRAL
            } else {
                ExpressiveMapChromeTone.PRIMARY_TONAL
            },
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 11.dp,
        )
        val expressiveInspectorChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.INSPECTOR_SURFACE,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 16.dp,
        )
        val colorAnimSpec = if (isReducedMotion) snap<Color>() else tween(durationMillis = 220)
        val floatAnimSpec = if (isReducedMotion) snap<Float>() else tween(durationMillis = 200)
        val useInspectorChrome = isExpanded || hideShellWhenCollapsed

        val surfaceTopColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedSurfaceTopOverride != null -> expandedSurfaceTopOverride
                isExpressive && useInspectorChrome -> expressiveInspectorChrome.containerColor
                isExpressive -> expressiveDockChrome.containerColor
                useInspectorChrome && isLightBasemap -> OverlayCardLightTop
                useInspectorChrome -> OverlayCardDarkTop
                isLightBasemap -> OverlayPillLightMapFill
                else -> Color(0xFB10131C)
            },
            animationSpec = colorAnimSpec,
            label = "island_surface_top",
        )
        val surfaceBottomColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedSurfaceBottomOverride != null -> expandedSurfaceBottomOverride
                isExpressive && useInspectorChrome -> expressiveInspectorChrome.containerColor
                isExpressive -> expressiveDockChrome.containerColor
                useInspectorChrome && isLightBasemap -> OverlayCardLightBottom
                useInspectorChrome -> OverlayCardDarkBottom
                isLightBasemap -> OverlayPillLightMapFill
                else -> Color(0xFD090C14)
            },
            animationSpec = colorAnimSpec,
            label = "island_surface_bottom",
        )
        val expressiveBorderColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedBorderOverride != null -> expandedBorderOverride
                useInspectorChrome -> expressiveInspectorChrome.borderColor
                else -> expressiveDockChrome.borderColor
            },
            animationSpec = colorAnimSpec,
            label = "island_expressive_border",
        )
        val sheenTintColorState = animateColorAsState(
            targetValue = when {
                isExpressive -> accentTint ?: colorScheme.primary
                isExpanded -> accentTint ?: Color.White
                else -> Color.White
            },
            animationSpec = colorAnimSpec,
            label = "island_sheen_tint",
        )
        val sheenAlphaState = animateFloatAsState(
            targetValue = when {
                isExpressive -> 0f
                isExpanded -> if (accentTint != null) {
                    if (isLightBasemap) 0.17f else 0.13f
                } else {
                    if (isLightBasemap) 0.14f else 0.10f
                }
                else -> 0.08f
            },
            animationSpec = floatAnimSpec,
            label = "island_sheen_alpha",
        )
        val rimTopColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedBorderOverride != null -> expandedBorderOverride
                else -> Color.White.copy(
                    alpha = if (isExpanded) (if (isLightBasemap) 0.66f else 0.56f) else 0.45f,
                )
            },
            animationSpec = colorAnimSpec,
            label = "island_rim_top",
        )
        val rimMidColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedBorderOverride != null -> expandedBorderOverride.copy(alpha = 0.72f)
                useInspectorChrome && accentTint != null -> accentTint.copy(alpha = 0.44f)
                else -> Color.White.copy(alpha = if (useInspectorChrome) 0.18f else 0.16f)
            },
            animationSpec = colorAnimSpec,
            label = "island_rim_mid",
        )
        val rimBottomColorState = animateColorAsState(
            targetValue = when {
                useInspectorChrome && expandedBorderOverride != null -> expandedBorderOverride.copy(alpha = 0.55f)
                else -> Color.White.copy(
                    alpha = if (useInspectorChrome) (if (isLightBasemap) 0.24f else 0.28f) else 0.25f,
                )
            },
            animationSpec = colorAnimSpec,
            label = "island_rim_bottom",
        )

        // Not a share of dockWidthPx: when the dock changes width the shell jumped there at once, over the island beside it
        val minWidthFloor = minOf(dockWidthPx, dockHeightPx)
        val minHeightFloor = (dockHeightPx * 0.84f).roundToInt().coerceAtLeast(1)
        val shellWidthPx = remember { { widthAnim.value } }
        val isShellClickable = !hideShellWhenCollapsed || isExpanded

        val createSwipeDragModifier: () -> Modifier = {
            if (isExpanded && onSwipeDismiss != null) {
                var nodeCoords: LayoutCoordinates? = null
                Modifier
                    .onGloballyPositioned { nodeCoords = it }
                    .pointerInput(Unit) {
                        var velocityTracker: VelocityTracker? = null
                        var lastRootPos: Offset? = null
                        var rawX = 0f
                        var rawY = 0f
                        var lastResistanceBucket = 0
                        var dismissThresholdLocked = false

                        detectDragGestures(
                            onDragStart = { startLocal ->
                                if (!latestIsExpanded || latestOnSwipeDismiss == null) return@detectDragGestures
                                dragSettleJobs.cancelAll()
                                isDraggingHandle = true
                                velocityTracker = VelocityTracker()
                                lastRootPos = nodeCoords?.takeIf { it.isAttached }?.localToRoot(startLocal)
                                rawX = if (latestAllowEndEdgeDismiss) dragXState.floatValue.coerceAtLeast(0f) else 0f
                                rawY = dragYState.floatValue.coerceAtLeast(0f)
                                lastResistanceBucket = 0
                                dismissThresholdLocked = false
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            },
                            onDrag = { change, dragAmount ->
                                if (!latestIsExpanded || latestOnSwipeDismiss == null) return@detectDragGestures
                                change.consume()

                                val coords = nodeCoords?.takeIf { it.isAttached }
                                val delta = if (coords != null) {
                                    val curRoot = coords.localToRoot(change.position)
                                    val d = lastRootPos?.let { curRoot - it } ?: dragAmount
                                    lastRootPos = curRoot
                                    d
                                } else {
                                    dragAmount
                                }

                                val dismissThresh = if (latestHideShellWhenCollapsed) {
                                    latestTabletDismissThresholdPx
                                } else {
                                    latestDismissThresholdPx
                                }
                                val rightDismissThresh = if (latestHideShellWhenCollapsed) {
                                    latestTabletDismissThresholdPx
                                } else {
                                    latestRightDismissThresholdPx
                                }
                                val maxUpPx = latestMaxUpStretchPx
                                val maxSidePx = latestMaxSideStretchPx
                                val allowEndDismiss = latestAllowEndEdgeDismiss

                                // 1. Vertical axis: free close downward, taut exponential resistance upward
                                rawY += delta.y
                                val nextY: Float
                                val upNorm: Float
                                if (rawY >= 0f) {
                                    upNorm = 0f
                                    nextY = if (latestHideShellWhenCollapsed) {
                                        if (rawY <= dismissThresh) {
                                            rawY * 0.90f
                                        } else {
                                            dismissThresh * 0.90f + (rawY - dismissThresh) * 0.72f
                                        }
                                    } else {
                                        if (rawY <= dismissThresh) {
                                            rawY * 0.88f
                                        } else {
                                            val extra = rawY - dismissThresh
                                            dismissThresh * 0.88f + extra * 0.34f
                                        }
                                    }
                                } else {
                                    val rawUp = (-rawY).coerceAtMost(maxUpPx * 4.5f)
                                    val stretchedUp = maxUpPx * (1f - exp(-rawUp / (maxUpPx * 1.45f)))
                                    nextY = -stretchedUp
                                    upNorm = (stretchedUp / maxUpPx).coerceIn(0f, 1f)
                                }

                                // 2. Horizontal axis:
                                // - Smartphone / centered dock: taut exponential resistance in both directions
                                // - Tablet bottom-end floating card (allowEndDismiss): free rightward flick-to-dismiss,
                                //   taut exponential resistance leftward (inward toward map center)
                                rawX += delta.x
                                val nextX: Float
                                val sideNorm: Float
                                val rightProgress: Float
                                if (allowEndDismiss && rawX >= 0f) {
                                    sideNorm = 0f
                                    nextX = if (latestHideShellWhenCollapsed) {
                                        if (rawX <= rightDismissThresh) {
                                            rawX * 0.90f
                                        } else {
                                            rightDismissThresh * 0.90f + (rawX - rightDismissThresh) * 0.72f
                                        }
                                    } else {
                                        if (rawX <= rightDismissThresh) {
                                            rawX * 0.88f
                                        } else {
                                            val extra = rawX - rightDismissThresh
                                            rightDismissThresh * 0.88f + extra * 0.36f
                                        }
                                    }
                                    rightProgress = (rawX / rightDismissThresh).coerceIn(0f, 1f)
                                } else {
                                    rawX = if (allowEndDismiss) {
                                        rawX.coerceAtLeast(-maxSidePx * 4.5f)
                                    } else {
                                        rawX.coerceIn(-maxSidePx * 4.5f, maxSidePx * 4.5f)
                                    }
                                    val rawSideAbs = abs(rawX)
                                    val stretchedSide = maxSidePx * (1f - exp(-rawSideAbs / (maxSidePx * 1.45f)))
                                    nextX = if (rawX >= 0f) stretchedSide else -stretchedSide
                                    sideNorm = (stretchedSide / maxSidePx).coerceIn(0f, 1f)
                                    rightProgress = 0f
                                }

                                // Close progress lock tick (downward, or rightward on bottom-end tablet card)
                                val downProgress = (rawY / dismissThresh).coerceIn(0f, 1f)
                                val dismissProgress = maxOf(downProgress, rightProgress)
                                if (dismissProgress >= 1f && !dismissThresholdLocked) {
                                    dismissThresholdLocked = true
                                    performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                                } else if (dismissProgress < 0.82f && dismissThresholdLocked) {
                                    dismissThresholdLocked = false
                                }

                                // Combined elastic tension for resisted pull directions (mirrors onboarding boarding pass)
                                val tension = hypot(upNorm, sideNorm).coerceIn(0f, 1f)
                                val resBucket = (tension * 6.5f).toInt()
                                if (resBucket > lastResistanceBucket && tension > 0.14f && dismissProgress < 0.14f) {
                                    lastResistanceBucket = resBucket
                                    performResistanceCreakHaptic(view, tension)
                                } else if (resBucket < lastResistanceBucket) {
                                    lastResistanceBucket = resBucket
                                }

                                // Direct draw-phase writes: zero coroutine allocations & zero recompositions per touch event
                                dragXState.floatValue = nextX
                                dragYState.floatValue = nextY
                                dragTensionState.floatValue = tension
                                velocityTracker?.addPosition(change.uptimeMillis, Offset(rawX, rawY))
                            },
                            onDragEnd = {
                                isDraggingHandle = false
                                lastRootPos = null
                                val velocity = velocityTracker?.calculateVelocity()
                                val vx = velocity?.x ?: 0f
                                val vy = velocity?.y ?: 0f
                                velocityTracker = null
                            val draggedRawX = rawX
                            val draggedRawY = rawY
                            val draggedY = dragYState.floatValue
                            val draggedX = dragXState.floatValue
                            val tension = dragTensionState.floatValue
                            val dismissThresh = if (latestHideShellWhenCollapsed) {
                                latestTabletDismissThresholdPx
                            } else {
                                latestDismissThresholdPx
                            }
                            val rightDismissThresh = if (latestHideShellWhenCollapsed) {
                                latestTabletDismissThresholdPx
                            } else {
                                latestRightDismissThresholdPx
                            }
                            val allowEndDismiss = latestAllowEndEdgeDismiss
                            val reduced = latestIsReducedMotion

                            val shouldDismissDown = if (latestHideShellWhenCollapsed) {
                                draggedRawY >= dismissThresh ||
                                    draggedY >= dismissThresh ||
                                    (vy >= latestTabletModerateFlingVelPx && draggedRawY >= latestTabletModerateFlingDragPx) ||
                                    (vy >= latestTabletFastFlingVelPx && draggedRawY >= latestTabletFastFlingDragPx)
                            } else {
                                draggedRawY >= dismissThresh ||
                                    draggedY >= dismissThresh ||
                                    (vy >= latestFlingVelocityPx && (draggedRawY >= latestMinFlingDragPx || draggedY >= latestMinFlingDragPx))
                            }
                            val shouldDismissRight = allowEndDismiss && if (latestHideShellWhenCollapsed) {
                                draggedRawX >= rightDismissThresh ||
                                    draggedX >= rightDismissThresh ||
                                    (vx >= latestTabletModerateFlingVelPx && draggedRawX >= latestTabletModerateFlingDragPx) ||
                                    (vx >= latestTabletFastFlingVelPx && draggedRawX >= latestTabletFastFlingDragPx)
                            } else {
                                draggedRawX >= rightDismissThresh ||
                                    draggedX >= rightDismissThresh ||
                                    (vx >= latestFlingVelocityPx && (draggedRawX >= latestMinFlingDragPx || draggedX >= latestMinFlingDragPx))
                            }
                            val shouldDismiss = shouldDismissDown || shouldDismissRight

                            dragSettleJobs.cancelAll()
                            if (shouldDismiss) {
                                performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                if (latestHideShellWhenCollapsed) {
                                    swipeDismissInProgress = true
                                    exitGlideRunning = true
                                    latestOnSwipeDismiss?.invoke()
                                    val rightScore = (draggedRawX / rightDismissThresh.coerceAtLeast(1f)) +
                                        (vx / latestTabletMaxExitVelPx.coerceAtLeast(1f))
                                    val downScore = (draggedRawY / dismissThresh.coerceAtLeast(1f)) +
                                        (vy / latestTabletMaxExitVelPx.coerceAtLeast(1f))
                                    val primaryRight = shouldDismissRight && (!shouldDismissDown || rightScore >= downScore)
                                    val offscreenPad = latestOffscreenPadPx
                                    val minGlide = latestTabletMinRemainingGlidePx
                                    val exitTargetX = if (primaryRight) {
                                        maxOf(
                                            draggedX + minGlide,
                                            latestExpandedWidthPx.toFloat() + offscreenPad,
                                        )
                                    } else {
                                        draggedX + (vx * 0.10f).coerceIn(-offscreenPad, offscreenPad * 2.4f)
                                    }
                                    val exitTargetY = if (!primaryRight) {
                                        val cardClearY = heightAnim.value
                                            .coerceIn(latestDockHeightPx.toFloat(), latestTabletMaxDownGlidePx) + offscreenPad
                                        maxOf(draggedY + minGlide, cardClearY)
                                    } else {
                                        draggedY + (vy * 0.10f).coerceIn(-offscreenPad, offscreenPad * 2.4f)
                                    }
                                    val exitSpring = spring<Float>(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = 135f,
                                        visibilityThreshold = latestTabletExitSpringThresholdPx,
                                    )
                                    val initVx = if (primaryRight) {
                                        vx.coerceIn(0f, latestTabletMaxExitVelPx)
                                    } else {
                                        vx.coerceIn(-latestTabletMaxCrossVelPx, latestTabletMaxCrossVelPx)
                                    }
                                    val initVy = if (!primaryRight) {
                                        vy.coerceIn(0f, latestTabletMaxExitVelPx)
                                    } else {
                                        vy.coerceIn(-latestTabletMaxCrossVelPx, latestTabletMaxCrossVelPx)
                                    }
                                    dragSettleJobs.exitGlide = scope.launch {
                                        try {
                                            if (reduced) {
                                                dragXState.floatValue = exitTargetX
                                                dragYState.floatValue = exitTargetY
                                            } else {
                                                val xJob = launch {
                                                    animate(
                                                        initialValue = draggedX,
                                                        targetValue = exitTargetX,
                                                        initialVelocity = initVx,
                                                        animationSpec = exitSpring,
                                                    ) { v, _ ->
                                                        dragXState.floatValue = v
                                                    }
                                                }
                                                val yJob = launch {
                                                    animate(
                                                        initialValue = draggedY,
                                                        targetValue = exitTargetY,
                                                        initialVelocity = initVy,
                                                        animationSpec = exitSpring,
                                                    ) { v, _ ->
                                                        dragYState.floatValue = v
                                                    }
                                                }
                                                xJob.join()
                                                yJob.join()
                                            }
                                        } finally {
                                            exitGlideRunning = false
                                        }
                                    }
                                } else {
                                    latestOnSwipeDismiss?.invoke()
                                    dragSettleJobs.y = scope.launch {
                                        if (reduced) {
                                            dragYState.floatValue = 0f
                                        } else {
                                            animate(draggedY, 0f, animationSpec = DismissSettleSpring) { v, _ ->
                                                dragYState.floatValue = v
                                            }
                                        }
                                    }
                                    dragSettleJobs.x = scope.launch {
                                        if (reduced) {
                                            dragXState.floatValue = 0f
                                        } else {
                                            animate(draggedX, 0f, animationSpec = DismissSettleSpring) { v, _ ->
                                                dragXState.floatValue = v
                                            }
                                        }
                                    }
                                }
                                dragTensionState.floatValue = 0f
                            } else {
                                val wasRubberStretched = tension > 0.14f ||
                                    (abs(draggedX) > 3f && (!allowEndDismiss || draggedX < -3f)) ||
                                    draggedY < -3f
                                if (wasRubberStretched) {
                                    performRubberSnapBackHaptic(view, tension.coerceAtLeast(0.18f))
                                }
                                val reboundSpec = if (wasRubberStretched) ElasticReboundSpring else SoftSettleSpring
                                dragSettleJobs.x = scope.launch {
                                    if (reduced) {
                                        dragXState.floatValue = 0f
                                    } else {
                                        animate(draggedX, 0f, animationSpec = reboundSpec) { v, _ ->
                                            dragXState.floatValue = v
                                        }
                                    }
                                }
                                dragSettleJobs.y = scope.launch {
                                    if (reduced) {
                                        dragYState.floatValue = 0f
                                    } else {
                                        animate(draggedY, 0f, animationSpec = reboundSpec) { v, _ ->
                                            dragYState.floatValue = v
                                        }
                                    }
                                }
                                dragSettleJobs.tension = scope.launch {
                                    if (reduced) {
                                        dragTensionState.floatValue = 0f
                                    } else {
                                        animate(tension, 0f, animationSpec = reboundSpec) { v, _ ->
                                            dragTensionState.floatValue = v
                                        }
                                    }
                                }
                            }
                        },
                            onDragCancel = {
                                isDraggingHandle = false
                                lastRootPos = null
                                velocityTracker = null
                                val startX = dragXState.floatValue
                                val startY = dragYState.floatValue
                                val startT = dragTensionState.floatValue
                                val reduced = latestIsReducedMotion
                                dragSettleJobs.cancelAll()
                                dragSettleJobs.x = scope.launch {
                                    if (reduced) {
                                        dragXState.floatValue = 0f
                                    } else {
                                        animate(startX, 0f, animationSpec = SoftSettleSpring) { v, _ ->
                                            dragXState.floatValue = v
                                        }
                                    }
                                }
                                dragSettleJobs.y = scope.launch {
                                    if (reduced) {
                                        dragYState.floatValue = 0f
                                    } else {
                                        animate(startY, 0f, animationSpec = SoftSettleSpring) { v, _ ->
                                            dragYState.floatValue = v
                                        }
                                    }
                                }
                                dragSettleJobs.tension = scope.launch {
                                    if (reduced) {
                                        dragTensionState.floatValue = 0f
                                    } else {
                                        animate(startT, 0f, animationSpec = SoftSettleSpring) { v, _ ->
                                            dragTensionState.floatValue = v
                                        }
                                    }
                                }
                            },
                        )
                    }
            } else {
                Modifier
            }
        }
        val handleDragModifier = remember(isExpanded, onSwipeDismiss != null) { createSwipeDragModifier() }
        val headerDragModifier = remember(isExpanded, onSwipeDismiss != null) { createSwipeDragModifier() }

        val expressiveShadowPx = with(density) { (if (isExpanded) 16.dp else 11.dp).toPx() }
        val glassShadowPx = with(density) {
            (if (isExpanded) LiquidGlassElevation.DockExpanded else LiquidGlassElevation.DockCollapsed).toPx()
        }
        val expressiveBorderWidthPx = with(density) { expressiveInspectorChrome.borderWidth.toPx() }
        val glassBorderWidthPx = with(density) { 1.2.dp.toPx() }
        val innerStableConstraints = remember(expandedWidthPx, maxExpandedHeightPx) {
            Constraints(
                minWidth = 0,
                maxWidth = expandedWidthPx,
                minHeight = 0,
                maxHeight = maxExpandedHeightPx,
            )
        }

        // Optional detached trailing island (the location on the map) placed behind the main shell so it
        // smoothly tucks under the right edge when the Dynamic Island expands and springs back out on collapse.
        if (hasTrailingIsland) {
            Box(
                modifier = Modifier
                    .height(dockHeight)
                    .graphicsLayer {
                        val curW = widthAnim.value
                        val tuck = trailingRevealAnim.value.coerceIn(0f, 1f)
                        val baseOffsetX = (curW + trailingGapPx) * 0.5f
                        val inwardSlide = (1f - tuck) * trailingTuckSlidePx
                        val swipeNudge = if (!isExpanded) externalSwipeOffsetPx() else 0f
                        // Gently yield when the primary pill is swiped toward Settings so the two islands never collide
                        val pushAway = if (swipeNudge * rtlSign > 0f) swipeNudge * 0.80f else 0f
                        translationX = rtlSign * (baseOffsetX - inwardSlide) + pushAway
                        val s = 0.58f + 0.42f * tuck
                        scaleX = s
                        scaleY = s
                        alpha = tuck
                    },
                contentAlignment = Alignment.Center,
            ) {
                trailingIslandContent(isTrailingVisible)
            }
        }

        // Outer animated shell: Box receives exact animated (currentW, currentH) from the .layout
        // modifier on the inner Layout, so shadow, clip, border, background and hit-testing always match
        // the morphing pill while dock/expanded subtrees keep CONSTANT constraints (zero re-measure!).
        val realGlassNow = isRealGlass()
        val isDockPressed = if (dockInteractionSource != null && !isExpanded) {
            dockInteractionSource.collectIsPressedAsState().value
        } else {
            false
        }
        val expressiveDockPressScale by animateFloatAsState(
            targetValue = if (isExpressive && isDockPressed && !isReducedMotion && !isExpanded) 0.945f else 1f,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "dynamic_island_exp_dock_press_scale",
        )
        val liquidDockBodyModifier = if (!isExpressive && dockInteractionSource != null && !isExpanded) {
            LiquidBodyElement(
                interactionSource = dockInteractionSource,
                isMoving = !isReducedMotion,
                hasHover = false,
            )
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .then(liquidDockBodyModifier)
                .graphicsLayer {
                    val cornerHalfDp = (cornerRadiusState.value.value.coerceAtLeast(16f) * 2f).roundToInt()
                    val shellShape = shapeCache.getOrPut(cornerHalfDp) {
                        RoundedCornerShape((cornerHalfDp / 2f).dp)
                    }
                    val tx = dragXState.floatValue
                    val ty = dragYState.floatValue
                    val tension = dragTensionState.floatValue
                    val activeDismissThresholdPx = if (hideShellWhenCollapsed) {
                        tabletDismissThresholdPx
                    } else {
                        dismissThresholdPx
                    }
                    val activeRightDismissThresholdPx = if (hideShellWhenCollapsed) {
                        tabletDismissThresholdPx
                    } else {
                        rightDismissThresholdPx
                    }
                    val downFrac = (ty / activeDismissThresholdPx).coerceIn(0f, 1f)
                    val rightFrac = if (allowEndEdgeDismiss) {
                        (tx / activeRightDismissThresholdPx).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val dismissFrac = maxOf(downFrac, rightFrac)

                    val expandFrac = if (hasTrailingIsland) {
                        expandProgressAnim.value.coerceIn(0f, 1f)
                    } else {
                        1f
                    }
                    val pairShiftX = if (hasTrailingIsland) {
                        rtlSign * collapsedPairOffsetPx * (1f - expandFrac) * pairFraction
                    } else {
                        0f
                    }
                    val swipeNudgeX = if (!isExpanded) externalSwipeOffsetPx() else 0f
                    val extScale = if (!isExpanded) {
                        (shellScaleMultiplier() * expressiveDockPressScale).coerceIn(0.85f, 1.05f)
                    } else {
                        1f
                    }
                    val extOffsetY = if (!isExpanded) shellOffsetYPx() else 0f

                    alpha = (shellAlphaAnim.value * shellAlphaMultiplier()).coerceIn(0f, 1f)
                    shadowElevation = if (isExpressive) expressiveShadowPx else glassShadowPx
                    shape = shellShape
                    clip = true

                    translationX = pairShiftX + swipeNudgeX + tx
                    if (abs(tx) > 0.01f || abs(ty) > 0.01f) {
                        translationY = ty + extOffsetY
                        transformOrigin = when (horizontalAnchor) {
                            Alignment.End -> TransformOrigin(0.84f, 0.88f)
                            Alignment.Start -> TransformOrigin(0.16f, 0.88f)
                            else -> TransformOrigin(0.5f, 1f)
                        }
                        if (dismissFrac > 0.01f) {
                            val dragScale = (1f - 0.035f * dismissFrac) * extScale
                            scaleX = dragScale
                            scaleY = dragScale
                            if (!isReducedMotion && allowEndEdgeDismiss && tx > 0.01f) {
                                val rightNorm = (tx / expandedWidthPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                rotationZ = rightNorm * 2.8f
                                rotationY = rightNorm * 2.0f
                                cameraDistance = 18f * density.density
                            }
                        } else if (!isReducedMotion && tension > 0.005f) {
                            val upNorm = ((-ty) / maxUpStretchPx).coerceIn(0f, 1f)
                            val sideNorm = (tx / maxSideStretchPx).coerceIn(-1f, 1f)
                            scaleX = (1f - upNorm * 0.018f + abs(sideNorm) * 0.014f) * extScale
                            scaleY = (1f + upNorm * 0.022f - abs(sideNorm) * 0.010f) * extScale
                            rotationX = upNorm * 3.8f
                            rotationY = sideNorm * 3.4f
                            cameraDistance = 18f * density.density
                        } else {
                            scaleX = extScale
                            scaleY = extScale
                        }
                    } else if (hideShellWhenCollapsed && !isExpanded && !swipeDismissInProgress && !isReducedMotion) {
                        val closeProgress = (1f - shellAlphaAnim.value).coerceIn(0f, 1f)
                        translationY = closeProgress * tabletCloseDriftPx
                        val closeScale = 1f - 0.055f * closeProgress
                        scaleX = closeScale
                        scaleY = closeScale
                        transformOrigin = when (horizontalAnchor) {
                            Alignment.End -> TransformOrigin(0.84f, 0.88f)
                            Alignment.Start -> TransformOrigin(0.16f, 0.88f)
                            else -> TransformOrigin(0.5f, 1f)
                        }
                    } else {
                        translationY = extOffsetY
                        scaleX = extScale
                        scaleY = extScale
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                }
                .then(
                    if (onCollapsedBoundsChanged != null) {
                        Modifier.onGloballyPositioned { coords ->
                            if (!latestIsExpanded && coords.isAttached) {
                                latestOnCollapsedBoundsChanged?.invoke(coords.boundsInWindow())
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .then(if (isRealGlass()) Modifier.realGlass({ cornerRadiusState.value }, veil = Color(if (isExpanded) 0xC010141F else 0x9410141F), blur = if (isExpanded) 14.dp else 6.dp, edge = 20.dp, bend = 30.dp, isOverPages = true) else Modifier)
                .drawBehind {
                    val crPx = cornerRadiusState.value.toPx().coerceAtLeast(0f)
                    val cr = CornerRadius(crPx, crPx)
                    if (isExpressive) {
                        val topCol = surfaceTopColorState.value
                        val bottomCol = surfaceBottomColorState.value
                        if (topCol != bottomCol) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(topCol, bottomCol),
                                    startY = 0f,
                                    endY = size.height.coerceAtLeast(1f),
                                ),
                                cornerRadius = cr,
                            )
                        } else {
                            drawRoundRect(
                                color = topCol,
                                cornerRadius = cr,
                            )
                        }
                        val strokePx = expressiveBorderWidthPx
                        val half = strokePx * 0.5f
                        drawRoundRect(
                            color = expressiveBorderColorState.value,
                            topLeft = Offset(half, half),
                            size = Size(
                                (size.width - strokePx).coerceAtLeast(0f),
                                (size.height - strokePx).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius(
                                (crPx - half).coerceAtLeast(0f),
                                (crPx - half).coerceAtLeast(0f),
                            ),
                            style = Stroke(width = strokePx),
                        )
                    } else if (!realGlassNow) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(surfaceTopColorState.value, surfaceBottomColorState.value),
                                startY = 0f,
                                endY = size.height.coerceAtLeast(1f),
                            ),
                            cornerRadius = cr,
                        )
                        val sAlpha = sheenAlphaState.value
                        if (sAlpha > 0.005f) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(sheenTintColorState.value.copy(alpha = sAlpha), Color.Transparent),
                                    startY = 0f,
                                    endY = 240f.coerceAtMost(size.height.coerceAtLeast(1f)),
                                ),
                                cornerRadius = cr,
                            )
                        }
                        val strokePx = glassBorderWidthPx
                        val half = strokePx * 0.5f
                        drawRoundRect(
                            brush = glassRim(
                                lit = rimTopColorState.value,
                                side = rimMidColorState.value,
                                thrown = rimBottomColorState.value,
                            ),
                            topLeft = Offset(half, half),
                            size = Size(
                                (size.width - strokePx).coerceAtLeast(0f),
                                (size.height - strokePx).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius(
                                (crPx - half).coerceAtLeast(0f),
                                (crPx - half).coerceAtLeast(0f),
                            ),
                            style = Stroke(width = strokePx),
                        )
                    }
                }
                .then(
                    if (isShellClickable) {
                        Modifier.pointerInput(Unit) {
                            detectTapGestures {}
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Layout(
                modifier = Modifier.layout { measurable, _ ->
                    val placeable = measurable.measure(innerStableConstraints)
                    val currentW = widthAnim.value.roundToInt().coerceAtLeast(minWidthFloor)
                    val next = lastTargetHolder.target
                    val follows = next != null && next.isKeyboardResizeFrom(lastTargetHolder.applied)
                    // The keyboard lifts the sheet at once: a height that chased it with a spring pushed the search off screen
                    val height = if (follows) {
                        next.heightPx + heightAnim.value - heightAnim.targetValue
                    } else {
                        heightAnim.value
                    }
                    val currentH = height.roundToInt().coerceAtLeast(minHeightFloor)
                    layout(currentW, currentH) {
                        placeable.placeRelative(0, 0)
                    }
                },
                content = {
                    if (dockContent != null) {
                        Box(
                            modifier = Modifier
                                .layoutId("dock")
                                .graphicsLayer {
                                    val curW = widthAnim.value
                                    val curH = heightAnim.value
                                    translationX = (curW - dockWidthPx) * 0.5f
                                    translationY = if (curH >= dockHeightPx) {
                                        curH - dockHeightPx
                                    } else {
                                        (curH - dockHeightPx) * 0.5f
                                    }
                                    val dockAlpha = dockAlphaAnim.value.coerceIn(0f, 1f)
                                    val dockScale = 0.88f + 0.12f * dockAlpha
                                    alpha = dockAlpha
                                    scaleX = dockScale
                                    scaleY = dockScale
                                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                                },
                        ) {
                            CompositionLocalProvider(LocalIslandShellWidthPx provides shellWidthPx) { dockContent(!isExpanded) }
                        }
                    }

                    if (keepExpandedContentMounted) {
                        val originX = when (horizontalAnchor) {
                            Alignment.End -> 0.84f
                            Alignment.Start -> 0.16f
                            else -> 0.5f
                        }
                        val originY = if (isExpanded) 0.16f else 0.70f
                        Box(
                            modifier = Modifier
                                .layoutId("expanded")
                                .graphicsLayer {
                                    val curW = widthAnim.value
                                    translationX = when (horizontalAnchor) {
                                        Alignment.End -> curW - expandedWidthPx
                                        Alignment.Start -> 0f
                                        else -> (curW - expandedWidthPx) * 0.5f
                                    }
                                    if (hideShellWhenCollapsed && !isExpanded) {
                                        alpha = 1f
                                        scaleX = 1f
                                        scaleY = 1f
                                    } else {
                                        val inspectorAlpha = inspectorAlphaAnim.value.coerceIn(0f, 1f)
                                        val inspectorScale = if (isExpanded) {
                                            0.93f + 0.07f * inspectorAlpha
                                        } else {
                                            0.88f + 0.12f * inspectorAlpha
                                        }
                                        alpha = inspectorAlpha
                                        scaleX = inspectorScale
                                        scaleY = inspectorScale
                                    }
                                    transformOrigin = TransformOrigin(originX, originY)
                                },
                        ) {
                            CompositionLocalProvider(
                                LocalDynamicIslandHeaderDragModifier provides headerDragModifier,
                                LocalClosesFromHandle provides (onSwipeDismiss != null),
                            ) {
                                if (onSwipeDismiss != null) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        val handleWidth: Dp
                                        val handleColor: Color
                                        if (isExpressive) {
                                            val expressiveHandleWidth by animateDpAsState(
                                                targetValue = if (isDraggingHandle) 50.dp else 40.dp,
                                                animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                                                label = "island_expressive_handle_width",
                                            )
                                            val expressiveHandleColor by animateColorAsState(
                                                targetValue = when {
                                                    expandedBorderOverride != null && useInspectorChrome ->
                                                        expandedBorderOverride.copy(alpha = if (isDraggingHandle) 0.92f else 0.56f)
                                                    accentTint != null -> lerp(
                                                        colorScheme.onSurfaceVariant,
                                                        sheenTintColorState.value,
                                                        if (isDraggingHandle) 0.72f else 0.58f,
                                                    ).copy(alpha = if (isDraggingHandle) 0.92f else 0.72f)
                                                    else -> colorScheme.onSurfaceVariant.copy(
                                                        alpha = if (isDraggingHandle) 0.66f else 0.42f,
                                                    )
                                                },
                                                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 150),
                                                label = "island_expressive_handle_color",
                                            )
                                            handleWidth = expressiveHandleWidth
                                            handleColor = expressiveHandleColor
                                        } else {
                                            val glassHandleWidth by animateDpAsState(
                                                targetValue = if (isDraggingHandle) 48.dp else 36.dp,
                                                animationSpec = if (isReducedMotion) snap() else liquidGlassFastSpec(),
                                                label = "island_glass_handle_width",
                                            )
                                            val glassHandleColor by animateColorAsState(
                                                targetValue = when {
                                                    expandedBorderOverride != null && useInspectorChrome ->
                                                        expandedBorderOverride.copy(alpha = if (isDraggingHandle) 0.90f else 0.56f)
                                                    isDraggingHandle -> Color.White.copy(alpha = 0.78f)
                                                    isLightBasemap -> Color.White.copy(alpha = 0.46f)
                                                    else -> Color.White.copy(alpha = 0.34f)
                                                },
                                                animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(160),
                                                label = "island_glass_handle_color",
                                            )
                                            handleWidth = glassHandleWidth
                                            handleColor = glassHandleColor
                                        }
                                        // Generous invisible grab strip around the visual handle pill
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(handleDragModifier),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(120.dp)
                                                    .sheetHandleClose(handleTapHaptic) { latestOnSwipeDismiss?.invoke() }
                                                    .padding(top = 8.dp, bottom = 6.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(handleWidth)
                                                    .height(4.dp)
                                                    .graphicsLayer {
                                                        val t = dragTensionState.floatValue
                                                        if (!isReducedMotion && t > 0.01f) {
                                                            scaleX = 1f + t * 0.28f
                                                            alpha = (0.85f + t * 0.15f).coerceIn(0f, 1f)
                                                        }
                                                    }
                                                    .background(
                                                        color = handleColor,
                                                        shape = CircleShape,
                                                    ),
                                            )
                                            }
                                        }
                                        expandedContent()
                                    }
                                } else {
                                    expandedContent()
                                }
                            }
                        }
                    }
                },
            ) { measurables, _ ->
                val dockMeasurable = measurables.firstOrNull { it.layoutId == "dock" }
                val expandedMeasurable = measurables.firstOrNull { it.layoutId == "expanded" }

                val dockPlaceable = dockMeasurable?.measure(
                    Constraints.fixed(dockWidthPx, dockHeightPx),
                )
                val expandedPlaceable = expandedMeasurable?.measure(
                    Constraints(
                        minWidth = expandedWidthPx,
                        maxWidth = expandedWidthPx,
                        minHeight = 0,
                        maxHeight = maxExpandedHeightPx,
                    ),
                )

                val keepFullSizeForTabletExit = !isExpanded && hideShellWhenCollapsed && !tabletCollapseReady
                val desiredW = if (isExpanded || keepFullSizeForTabletExit) expandedWidthPx else dockWidthPx
                val desiredH = if ((isExpanded || keepFullSizeForTabletExit) && expandedPlaceable != null) {
                    expandedPlaceable.height.coerceAtLeast(dockHeightPx)
                } else {
                    dockHeightPx
                }

                val nextTarget = DynamicIslandTargetSize(
                    widthPx = desiredW,
                    heightPx = desiredH,
                    isExpanded = isExpanded,
                    followsKeyboard = isExpanded && followsKeyboard,
                    keyboardHeightPx = if (isExpanded && followsKeyboard) keyboardHeightPx else 0,
                )
                if (lastTargetHolder.target != nextTarget) {
                    lastTargetHolder.target = nextTarget
                    targetSizeFlow.value = nextTarget
                }

                layout(expandedWidthPx, maxExpandedHeightPx) {
                    dockPlaceable?.placeRelative(0, 0)
                    expandedPlaceable?.placeRelative(0, 0)
                }
            }
        }
    }
}
