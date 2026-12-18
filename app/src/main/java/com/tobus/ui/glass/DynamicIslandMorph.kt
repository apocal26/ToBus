package com.tobus.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.theme.OverlayCardDarkBottom
import com.tobus.ui.theme.OverlayCardDarkTop
import com.tobus.ui.theme.OverlayCardLightBottom
import com.tobus.ui.theme.OverlayCardLightTop
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.SmokedGlassFill
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Exposes the vertical swipe-down-to-dismiss drag modifier for expanded Dynamic Island cards.
 * Attach ONLY to the top header region of expanded cards so scrollable bodies never lose touch ownership.
 */
val LocalDynamicIslandHeaderDragModifier = compositionLocalOf<Modifier> { Modifier }

private data class DynamicIslandTargetSize(
    val widthPx: Int,
    val heightPx: Int,
    val isExpanded: Boolean,
)

private val IslandOpenSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 405f)
private val IslandCloseSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 385f)
private val IslandResizeSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 400f)
private val ExpressiveIslandOpenSpring = ExpressiveMotion.defaultSpatial<Float>()
private val ExpressiveIslandCloseSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 385f)
private val ExpressiveIslandResizeSpring = ExpressiveMotion.defaultSpatial<Float>()

/**
 * Apple Dynamic Island–style morphing Liquid Glass container.
 * Smoothly expands a compact glass pill into an inspector card (and collapses back)
 * with subtle elastic spring bounce while keeping inner popup text measured at full target width
 * so content never wraps or jitters during the size transition.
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
    dockWidth: Dp = 284.dp,
    dockHeight: Dp = 60.dp,
    dockCornerRadius: Dp = 30.dp,
    expandedCornerRadius: Dp = 24.dp,
    expandedHorizontalPadding: Dp = 16.dp,
    expandedMaxWidth: Dp = 560.dp,
    horizontalAnchor: Alignment.Horizontal = Alignment.CenterHorizontally,
    hideShellWhenCollapsed: Boolean = false,
    animateInitialExpand: Boolean = false,
    onSwipeDismiss: (() -> Unit)? = null,
    dockContent: (@Composable (isInteractive: Boolean) -> Unit)? = null,
    expandedContent: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val latestIsExpressive by rememberUpdatedState(isExpressive)
    val latestOnSwipeDismiss by rememberUpdatedState(onSwipeDismiss)
    val latestOnCollapseSettled by rememberUpdatedState(onCollapseSettled)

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
        val maxExpandedHeightPx = with(density) { (maxAvailableHeight * 0.78f).roundToPx() }
            .coerceAtLeast(dockHeightPx)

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
        val dragOffsetY = remember { Animatable(0f) }
        var isDraggingHandle by remember { mutableStateOf(false) }
        val isReducedMotion = LocalToBusReducedMotion.current
        val latestIsReducedMotion by rememberUpdatedState(isReducedMotion)
        val latestAnimateInitialExpand by rememberUpdatedState(animateInitialExpand)
        val latestDockWidthPx by rememberUpdatedState(dockWidthPx)
        val latestDockHeightPx by rememberUpdatedState(dockHeightPx)
        val dismissThresholdPx = remember(density) { with(density) { 84.dp.toPx() } }
        val flingVelocityThresholdPx = remember(density) { with(density) { 1180.dp.toPx() } }
        val minFlingDragPx = remember(density) { with(density) { 26.dp.toPx() } }
        val targetSizeFlow = remember { MutableStateFlow<DynamicIslandTargetSize?>(null) }
        var sizeSettledTick by remember { mutableIntStateOf(0) }

        LaunchedEffect(isExpanded, isReducedMotion, hideShellWhenCollapsed) {
            if (!isExpanded && !hideShellWhenCollapsed && dragOffsetY.value != 0f && !dragOffsetY.isRunning) {
                if (isReducedMotion) {
                    dragOffsetY.snapTo(0f)
                } else {
                    dragOffsetY.animateTo(0f, animationSpec = spring(dampingRatio = 0.90f, stiffness = 360f))
                }
            } else if (isExpanded && dragOffsetY.value != 0f) {
                dragOffsetY.snapTo(0f)
            }
        }

        // Collapse target is known immediately without waiting for an extra layout pass.
        LaunchedEffect(isExpanded, dockWidthPx, dockHeightPx) {
            if (!isExpanded) {
                targetSizeFlow.value = DynamicIslandTargetSize(
                    widthPx = dockWidthPx,
                    heightPx = dockHeightPx,
                    isExpanded = false,
                )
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
                        !target.isExpanded -> if (latestIsExpressive) ExpressiveIslandCloseSpring else IslandCloseSpring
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

        LaunchedEffect(isExpanded, hideShellWhenCollapsed, isReducedMotion) {
            if (hideShellWhenCollapsed) {
                launch {
                    if (isReducedMotion) {
                        shellAlphaAnim.snapTo(if (isExpanded) 1f else 0f)
                    } else if (isExpanded) {
                        shellAlphaAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                        )
                    } else {
                        shellAlphaAnim.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 115, delayMillis = 0, easing = FastOutSlowInEasing),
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
            shellAlphaAnim.isRunning,
            inspectorAlphaAnim.isRunning,
            widthAnim.isRunning,
            heightAnim.isRunning,
            sizeSettledTick,
        ) {
            val shellCleared = !hideShellWhenCollapsed ||
                (shellAlphaAnim.value <= 0.005f && !shellAlphaAnim.isRunning)
            val sizeAtDock = abs(widthAnim.value - dockWidthPx) <= 2f &&
                abs(heightAnim.value - dockHeightPx) <= 2f
            if (!isExpanded &&
                shellCleared &&
                sizeAtDock &&
                inspectorAlphaAnim.value <= 0.005f &&
                !inspectorAlphaAnim.isRunning &&
                !widthAnim.isRunning &&
                !heightAnim.isRunning
            ) {
                latestOnCollapseSettled()
            }
        }

        val effectiveExpandedCorner = if (isExpressive) 28.dp else expandedCornerRadius
        val effectiveDockCorner = if (isExpressive) 30.dp else dockCornerRadius
        val cornerRadius by animateDpAsState(
            targetValue = if (isExpanded || hideShellWhenCollapsed) effectiveExpandedCorner else effectiveDockCorner,
            animationSpec = when {
                isReducedMotion -> snap()
                isExpressive -> ExpressiveMotion.defaultSpatial()
                else -> spring(dampingRatio = 0.78f, stiffness = 420f)
            },
            label = "dynamic_island_corner",
        )
        val quantizedCornerHalfDp = (cornerRadius.value.coerceAtLeast(16f) * 2f).roundToInt()
        val shellShape = remember(quantizedCornerHalfDp) {
            RoundedCornerShape((quantizedCornerHalfDp / 2f).dp)
        }

        val expressiveDockChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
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
        val surfaceTopColor by animateColorAsState(
            targetValue = when {
                isExpressive && useInspectorChrome -> expressiveInspectorChrome.containerColor
                isExpressive -> expressiveDockChrome.containerColor
                useInspectorChrome && isLightBasemap -> OverlayCardLightTop
                useInspectorChrome -> OverlayCardDarkTop
                isLightBasemap -> OverlayPillLightMapFill
                else -> SmokedGlassFill
            },
            animationSpec = colorAnimSpec,
            label = "island_surface_top",
        )
        val expressiveBorderColor by animateColorAsState(
            targetValue = if (useInspectorChrome) {
                expressiveInspectorChrome.borderColor
            } else {
                expressiveDockChrome.borderColor
            },
            animationSpec = colorAnimSpec,
            label = "island_expressive_border",
        )
        val sheenTintColor by animateColorAsState(
            targetValue = when {
                isExpressive -> accentTint ?: colorScheme.primary
                isExpanded -> (accentTint ?: Color.White)
                else -> Color.White
            },
            animationSpec = colorAnimSpec,
            label = "island_sheen_tint",
        )
        val sheenAlpha by animateFloatAsState(
            targetValue = when {
                isExpressive -> 0f
                isExpanded -> {
                    if (accentTint != null) {
                        if (isLightBasemap) 0.17f else 0.13f
                    } else {
                        if (isLightBasemap) 0.14f else 0.10f
                    }
                }
                else -> 0.08f
            },
            animationSpec = floatAnimSpec,
            label = "island_sheen_alpha",
        )

        val surfaceBrush: Brush?
        val rimBrush: Brush?
        if (isExpressive) {
            surfaceBrush = null
            rimBrush = null
        } else {
            val surfaceBottomColor by animateColorAsState(
                targetValue = when {
                    isExpanded && isLightBasemap -> OverlayCardLightBottom
                    isExpanded -> OverlayCardDarkBottom
                    isLightBasemap -> OverlayPillLightMapFill
                    else -> SmokedGlassFill
                },
                animationSpec = colorAnimSpec,
                label = "island_surface_bottom",
            )
            val rimTopColor by animateColorAsState(
                targetValue = Color.White.copy(
                    alpha = if (isExpanded) (if (isLightBasemap) 0.66f else 0.56f) else 0.45f,
                ),
                animationSpec = colorAnimSpec,
                label = "island_rim_top",
            )
            val rimMidColor by animateColorAsState(
                targetValue = when {
                    isExpanded && accentTint != null -> accentTint.copy(alpha = 0.44f)
                    else -> Color.White.copy(alpha = if (isExpanded) 0.18f else 0.16f)
                },
                animationSpec = colorAnimSpec,
                label = "island_rim_mid",
            )
            val rimBottomColor by animateColorAsState(
                targetValue = Color.White.copy(
                    alpha = if (isExpanded) (if (isLightBasemap) 0.24f else 0.28f) else 0.25f,
                ),
                animationSpec = colorAnimSpec,
                label = "island_rim_bottom",
            )
            surfaceBrush = remember(surfaceTopColor, surfaceBottomColor) {
                Brush.verticalGradient(listOf(surfaceTopColor, surfaceBottomColor))
            }
            rimBrush = remember(rimTopColor, rimMidColor, rimBottomColor) {
                Brush.verticalGradient(listOf(rimTopColor, rimMidColor, rimBottomColor))
            }
        }

        val shellInteraction = remember { MutableInteractionSource() }
        val minWidthFloor = (dockWidthPx * 0.88f).roundToInt().coerceAtLeast(1)
        val minHeightFloor = (dockHeightPx * 0.84f).roundToInt().coerceAtLeast(1)
        val isShellClickable = !hideShellWhenCollapsed || isExpanded

        val sheenBrush = remember(sheenTintColor, sheenAlpha) {
            if (sheenAlpha > 0.005f) {
                Brush.verticalGradient(
                    colors = listOf(sheenTintColor.copy(alpha = sheenAlpha), Color.Transparent),
                    endY = 240f,
                )
            } else {
                null
            }
        }

        val swipeDragModifier = remember(
            isExpanded,
            onSwipeDismiss != null,
            dismissThresholdPx,
            flingVelocityThresholdPx,
            minFlingDragPx,
            isReducedMotion,
        ) {
            if (isExpanded && onSwipeDismiss != null) {
                Modifier.pointerInput(dismissThresholdPx, isReducedMotion) {
                    var velocityTracker: VelocityTracker? = null
                    var currentDragY = 0f
                    detectVerticalDragGestures(
                        onDragStart = {
                            isDraggingHandle = true
                            velocityTracker = VelocityTracker()
                            currentDragY = dragOffsetY.value.coerceAtLeast(0f)
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val resistance = if (currentDragY > dismissThresholdPx) 0.38f else 0.86f
                            currentDragY = (currentDragY + dragAmount * resistance).coerceAtLeast(0f)
                            velocityTracker?.addPosition(change.uptimeMillis, Offset(0f, currentDragY))
                            scope.launch { dragOffsetY.snapTo(currentDragY) }
                        },
                        onDragEnd = {
                            isDraggingHandle = false
                            val vy = velocityTracker?.calculateVelocity()?.y ?: 0f
                            velocityTracker = null
                            val dragged = currentDragY
                            val shouldDismiss = dragged >= dismissThresholdPx ||
                                (vy >= flingVelocityThresholdPx && dragged >= minFlingDragPx)
                            if (shouldDismiss) {
                                performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                latestOnSwipeDismiss?.invoke()
                            }
                            if (hideShellWhenCollapsed && shouldDismiss) {
                                val exitTargetY = maxOf(dragged + 48f, dismissThresholdPx * 1.15f)
                                scope.launch {
                                    if (isReducedMotion) {
                                        dragOffsetY.snapTo(exitTargetY)
                                    } else {
                                        dragOffsetY.animateTo(
                                            targetValue = exitTargetY,
                                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                                        )
                                    }
                                }
                            } else {
                                val settleSpec = if (shouldDismiss) {
                                    spring<Float>(dampingRatio = 0.90f, stiffness = 360f)
                                } else {
                                    spring<Float>(dampingRatio = 0.82f, stiffness = 430f)
                                }
                                scope.launch {
                                    if (isReducedMotion) {
                                        dragOffsetY.snapTo(0f)
                                    } else {
                                        dragOffsetY.animateTo(0f, animationSpec = settleSpec)
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            isDraggingHandle = false
                            velocityTracker = null
                            scope.launch {
                                if (isReducedMotion) {
                                    dragOffsetY.snapTo(0f)
                                } else {
                                    dragOffsetY.animateTo(0f, animationSpec = spring(dampingRatio = 0.82f, stiffness = 430f))
                                }
                            }
                        },
                    )
                }
            } else {
                Modifier
            }
        }

        val expressiveShadowPx = with(density) { (if (isExpanded) 16.dp else 11.dp).toPx() }
        val glassShadowPx = with(density) {
            (if (isExpanded) LiquidGlassElevation.DockExpanded else LiquidGlassElevation.DockCollapsed).toPx()
        }
        Layout(
            modifier = Modifier
                .graphicsLayer {
                    alpha = shellAlphaAnim.value.coerceIn(0f, 1f)
                    shadowElevation = if (isExpressive) expressiveShadowPx else glassShadowPx
                    shape = shellShape
                    clip = true
                    val dragPx = dragOffsetY.value.coerceAtLeast(0f)
                    if (dragPx > 0.01f) {
                        val dragFrac = (dragPx / dismissThresholdPx).coerceIn(0f, 1f)
                        val dragScale = 1f - 0.04f * dragFrac
                        translationY = dragPx
                        scaleX = dragScale
                        scaleY = dragScale
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                }
                .then(
                    if (isExpressive) {
                        Modifier.background(surfaceTopColor)
                    } else {
                        Modifier.background(surfaceBrush!!)
                    },
                )
                .then(
                    if (sheenBrush != null) {
                        Modifier.background(sheenBrush)
                    } else {
                        Modifier
                    },
                )
                .then(
                    when {
                        isExpressive -> Modifier.border(
                            width = expressiveInspectorChrome.borderWidth,
                            color = expressiveBorderColor,
                            shape = shellShape,
                        )
                        rimBrush != null -> Modifier.border(
                            width = 1.2.dp,
                            brush = rimBrush,
                            shape = shellShape,
                        )
                        else -> Modifier
                    },
                )
                .then(
                    if (isShellClickable) {
                        Modifier.clickable(
                            interactionSource = shellInteraction,
                            indication = null,
                            onClick = {},
                        )
                    } else {
                        Modifier
                    },
                ),
            content = {
                if (dockContent != null) {
                    Box(
                        modifier = Modifier
                            .layoutId("dock")
                            .graphicsLayer {
                                val dockAlpha = dockAlphaAnim.value.coerceIn(0f, 1f)
                                val dockScale = 0.88f + 0.12f * dockAlpha
                                alpha = dockAlpha
                                scaleX = dockScale
                                scaleY = dockScale
                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                            },
                    ) {
                        dockContent(!isExpanded)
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
                                val inspectorAlpha = inspectorAlphaAnim.value.coerceIn(0f, 1f)
                                val inspectorScale = if (isExpanded) {
                                    0.93f + 0.07f * inspectorAlpha
                                } else {
                                    0.88f + 0.12f * inspectorAlpha
                                }
                                alpha = inspectorAlpha
                                scaleX = inspectorScale
                                scaleY = inspectorScale
                                transformOrigin = TransformOrigin(originX, originY)
                            },
                    ) {
                        CompositionLocalProvider(LocalDynamicIslandHeaderDragModifier provides swipeDragModifier) {
                            if (onSwipeDismiss != null) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val handleWidth: Dp
                                    val handleColor: Color
                                    if (isExpressive) {
                                        handleWidth = 40.dp
                                        handleColor = if (accentTint != null) {
                                            lerp(
                                                colorScheme.onSurfaceVariant,
                                                sheenTintColor,
                                                0.58f,
                                            ).copy(alpha = 0.72f)
                                        } else {
                                            colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                                        }
                                    } else {
                                        val glassHandleWidth by animateDpAsState(
                                            targetValue = if (isDraggingHandle) 48.dp else 36.dp,
                                            animationSpec = if (isReducedMotion) snap() else liquidGlassFastSpec(),
                                            label = "island_glass_handle_width",
                                        )
                                        val glassHandleColor by animateColorAsState(
                                            targetValue = when {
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
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(swipeDragModifier)
                                            .padding(top = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(handleWidth)
                                                .height(4.dp)
                                                .background(
                                                    color = handleColor,
                                                    shape = CircleShape,
                                                ),
                                        )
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

            val desiredW = if (isExpanded) expandedWidthPx else dockWidthPx
            val desiredH = if (isExpanded && expandedPlaceable != null) {
                expandedPlaceable.height.coerceAtLeast(dockHeightPx)
            } else {
                dockHeightPx
            }

            val nextTarget = DynamicIslandTargetSize(
                widthPx = desiredW,
                heightPx = desiredH,
                isExpanded = isExpanded,
            )
            if (targetSizeFlow.value != nextTarget) {
                targetSizeFlow.value = nextTarget
            }

            val currentW = widthAnim.value.roundToInt().coerceAtLeast(minWidthFloor)
            val currentH = heightAnim.value.roundToInt().coerceAtLeast(minHeightFloor)

            layout(currentW, currentH) {
                if (dockPlaceable != null && (dockAlphaAnim.value > 0.01f || !isExpanded)) {
                    val dockX = (currentW - dockPlaceable.width) / 2
                    val dockY = if (currentH >= dockPlaceable.height) {
                        currentH - dockPlaceable.height
                    } else {
                        (currentH - dockPlaceable.height) / 2
                    }
                    dockPlaceable.placeRelative(dockX, dockY)
                }
                if (expandedPlaceable != null && (inspectorAlphaAnim.value > 0.01f || isExpanded)) {
                    val expX = when (horizontalAnchor) {
                        Alignment.End -> currentW - expandedPlaceable.width
                        Alignment.Start -> 0
                        else -> (currentW - expandedPlaceable.width) / 2
                    }
                    expandedPlaceable.placeRelative(expX, 0)
                }
            }
        }
    }
}
