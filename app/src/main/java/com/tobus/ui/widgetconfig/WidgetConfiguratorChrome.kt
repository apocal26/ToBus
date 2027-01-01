package com.tobus.ui.widgetconfig

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassFastSpec
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import com.tobus.ui.glass.realGlass
import com.tobus.ui.linepicker.SheetGlassSink
import com.tobus.ui.linepicker.SheetGlassVeil
import com.tobus.ui.linepicker.icon
import com.tobus.ui.linepicker.shouldDismissLinePickerSheet
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val WidgetSheetGlassShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val WidgetSheetExpressiveShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
private val WidgetSheetGlassSurfaceColor = Color(0xFF0E111A)
private val WidgetSheetGlassTopRimBrush = Brush.verticalGradient(
    colors = listOf(Color(0x46FFFFFF), Color(0x14FFFFFF), Color.Transparent),
)
private val WidgetSheetGlassHandleWash = Brush.verticalGradient(
    colors = listOf(Color(0x1CFFFFFF), Color(0x06FFFFFF), Color.Transparent),
)

/**
 * Shared in-app modal bottom sheet shell for all widget configurators (Map & Stops),
 * mirroring [LinePickerSheet]'s 1:1 pull-to-dismiss physics, handle pill, scrim fade,
 * Liquid Glass top rim, Material 3 Expressive 32.dp tonal surface, and tablet responsiveness.
 */
@Composable
internal fun WidgetConfiguratorModalSheet(
    onDismiss: () -> Unit,
    scrimTestTag: String,
    sheetTestTag: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val density = LocalDensity.current
    val sheetScope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDraggingSheet by remember { mutableStateOf(false) }
    var isDismissingByDrag by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var measuredSheetHeightPx by remember { mutableFloatStateOf(0f) }

    val dismissDistancePx = remember(density) { with(density) { 112.dp.toPx() } }
    val dismissVelocityPxPerSec = remember(density) { with(density) { 720.dp.toPx() } }
    val minFlickDistancePx = remember(density) { with(density) { 14.dp.toPx() } }
    val cancelUpwardVelocityPxPerSec = remember(density) { with(density) { 260.dp.toPx() } }
    val maxUpwardStretchPx = remember(density) { with(density) { 22.dp.toPx() } }
    val minExitVelocityPx = remember(density) { with(density) { 480.dp.toPx() } }
    val maxExitVelocityPx = remember(density) { with(density) { 4200.dp.toPx() } }
    val fallbackOffscreenPx = remember(density) { with(density) { 560.dp.toPx() } }

    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }

    val activeSheetShape = if (isExpressive) WidgetSheetExpressiveShape else WidgetSheetGlassShape
    val sheetSurfaceColor = if (isExpressive) colorScheme.surfaceContainerLow else WidgetSheetGlassSurfaceColor
    val scrimBaseColor = if (isExpressive) colorScheme.scrim else Color(0xFF05070D)
    // The same glass as [LinePickerSheet]: the two sheets open one after the other from the same Settings
    val isGlass = isRealGlass()
    val scrimMaxAlpha = if (isExpressive) 0.54f else if (isGlass) 0.46f else 0.84f

    val dragHandleModifier = remember(
        dismissDistancePx,
        dismissVelocityPxPerSec,
        minFlickDistancePx,
        cancelUpwardVelocityPxPerSec,
        maxUpwardStretchPx,
        minExitVelocityPx,
        maxExitVelocityPx,
        fallbackOffscreenPx,
        isExpressive,
        isReducedMotion,
    ) {
        Modifier.pointerInput(isExpressive, isReducedMotion) {
            val velocityTracker = VelocityTracker()
            var startOffsetY = 0f
            var startWindowY = Float.NaN
            var lastResistanceBucket = 0
            var crossedDismissThreshold = false

            detectVerticalDragGestures(
                onDragStart = {
                    if (!isDismissingByDrag) {
                        settleJob?.cancel()
                        settleJob = null
                        isDraggingSheet = true
                        startOffsetY = dragOffsetY
                        startWindowY = Float.NaN
                        lastResistanceBucket = 0
                        crossedDismissThreshold = dragOffsetY >= dismissDistancePx
                        velocityTracker.resetTracking()
                    }
                },
                onVerticalDrag = { change, _ ->
                    if (!isDismissingByDrag) {
                        change.consume()
                        val currentTranslationY = dragOffsetY
                        if (startWindowY.isNaN()) {
                            startWindowY = change.previousPosition.y + currentTranslationY
                            velocityTracker.addPosition(change.previousUptimeMillis, Offset(0f, startWindowY))
                        }
                        val curWindowY = change.position.y + currentTranslationY
                        velocityTracker.addPosition(change.uptimeMillis, Offset(0f, curWindowY))
                        val rawY = startOffsetY + (curWindowY - startWindowY)
                        if (rawY >= 0f) {
                            dragOffsetY = rawY
                            if (!crossedDismissThreshold && rawY >= dismissDistancePx) {
                                crossedDismissThreshold = true
                                performLightHaptic(view, LightHapticKind.WHEEL_TICK)
                            } else if (crossedDismissThreshold && rawY < dismissDistancePx * 0.78f) {
                                crossedDismissThreshold = false
                            }
                            lastResistanceBucket = 0
                        } else {
                            val overscroll = (-rawY).coerceAtMost(maxUpwardStretchPx * 4.5f)
                            val stretched = -(maxUpwardStretchPx * (1f - kotlin.math.exp(-overscroll / (maxUpwardStretchPx * 1.55f))))
                            dragOffsetY = stretched
                            val tension = ((-stretched) / maxUpwardStretchPx).coerceIn(0f, 1f)
                            val resBucket = (tension * 5.0f).toInt()
                            if (resBucket > lastResistanceBucket && tension > 0.18f) {
                                lastResistanceBucket = resBucket
                                performResistanceCreakHaptic(view, tension)
                            } else if (resBucket < lastResistanceBucket) {
                                lastResistanceBucket = resBucket
                            }
                        }
                    }
                },
                onDragEnd = {
                    isDraggingSheet = false
                    if (!isDismissingByDrag) {
                        val vy = velocityTracker.calculateVelocity().y
                        val currentY = dragOffsetY
                        val shouldDismiss = shouldDismissLinePickerSheet(
                            currentOffsetPx = currentY,
                            velocityYPxPerSec = vy,
                            dismissDistancePx = dismissDistancePx,
                            dismissVelocityPxPerSec = dismissVelocityPxPerSec,
                            minFlickDistancePx = minFlickDistancePx,
                            cancelUpwardVelocityPxPerSec = cancelUpwardVelocityPxPerSec,
                        )
                        if (shouldDismiss) {
                            isDismissingByDrag = true
                            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                            settleJob?.cancel()
                            settleJob = sheetScope.launch {
                                val targetOffscreenY = measuredSheetHeightPx.coerceAtLeast(fallbackOffscreenPx)
                                if (isReducedMotion) {
                                    dragOffsetY = targetOffscreenY
                                } else {
                                    val exitAnim = Animatable(currentY)
                                    exitAnim.animateTo(
                                        targetValue = targetOffscreenY,
                                        initialVelocity = vy.coerceIn(minExitVelocityPx, maxExitVelocityPx),
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = 340f,
                                            visibilityThreshold = 4f,
                                        ),
                                    ) {
                                        dragOffsetY = value
                                    }
                                }
                                latestOnDismiss()
                            }
                        } else {
                            val upTension = ((-currentY) / maxUpwardStretchPx).coerceIn(0f, 1f)
                            if (upTension > 0.14f) {
                                performRubberSnapBackHaptic(view, upTension)
                            }
                            settleJob?.cancel()
                            settleJob = sheetScope.launch {
                                if (isReducedMotion) {
                                    dragOffsetY = 0f
                                } else {
                                    val snapAnim = Animatable(currentY)
                                    snapAnim.animateTo(
                                        targetValue = 0f,
                                        initialVelocity = vy.coerceIn(-maxExitVelocityPx, maxExitVelocityPx),
                                        animationSpec = if (upTension > 0.14f) {
                                            spring(dampingRatio = 0.54f, stiffness = 440f)
                                        } else if (isExpressive) {
                                            ExpressiveMotion.fastSpatial()
                                        } else {
                                            LiquidGlassMotion.silkyFast()
                                        },
                                    ) {
                                        dragOffsetY = value
                                    }
                                }
                            }
                        }
                    }
                },
                onDragCancel = {
                    isDraggingSheet = false
                    if (!isDismissingByDrag) {
                        val currentY = dragOffsetY
                        settleJob?.cancel()
                        settleJob = sheetScope.launch {
                            if (isReducedMotion) {
                                dragOffsetY = 0f
                            } else {
                                val snapAnim = Animatable(currentY)
                                snapAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = if (isExpressive) {
                                        ExpressiveMotion.fastSpatial()
                                    } else {
                                        LiquidGlassMotion.silkyFast()
                                    },
                                ) {
                                    dragOffsetY = value
                                }
                            }
                        }
                    }
                },
            )
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val isTabletWide = maxWidth >= 740.dp
        val isTightHeight = maxHeight < 520.dp
        val sheetTopPadding = if (isImeVisible || isTightHeight) 4.dp else if (isTabletWide) 18.dp else 22.dp
        val sheetHeightFraction = if (isImeVisible || isTightHeight) 1f else if (isTabletWide) 0.90f else 0.91f

        val scrimInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val sheetH = measuredSheetHeightPx.coerceAtLeast(fallbackOffscreenPx)
                    val dragFrac = (dragOffsetY / sheetH).coerceIn(0f, 1f)
                    val effectiveAlpha = (scrimMaxAlpha * (1f - dragFrac)).coerceIn(0f, 1f)
                    drawRect(scrimBaseColor.copy(alpha = effectiveAlpha))
                }
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    enabled = !isDismissingByDrag,
                    onClick = {
                        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                        latestOnDismiss()
                    },
                )
                .testTag(scrimTestTag),
        )

        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = sheetTopPadding)
                .widthIn(max = if (isTabletWide) 760.dp else 580.dp)
                .fillMaxWidth()
                .fillMaxHeight(sheetHeightFraction)
                .onSizeChanged { measuredSheetHeightPx = it.height.toFloat() }
                .graphicsLayer {
                    val y = dragOffsetY
                    val sheetH = measuredSheetHeightPx.coerceAtLeast(fallbackOffscreenPx)
                    val dragFrac = (y / sheetH).coerceIn(0f, 1f)
                    translationY = y
                    if (!isReducedMotion && dragFrac > 0f) {
                        val s = 1f - dragFrac * 0.025f
                        scaleX = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                    }
                }
                .then(
                    if (isGlass) {
                        Modifier.realGlass(
                            corner = { 28.dp },
                            veil = SheetGlassVeil,
                            blur = 16.dp,
                            isOverPages = true,
                            isClipped = true,
                            sinksBy = SheetGlassSink,
                        )
                    } else {
                        Modifier.sheetBody(
                            color = sheetSurfaceColor,
                            rim = if (isExpressive) SolidColor(colorScheme.outlineVariant.copy(alpha = 0.32f)) else WidgetSheetGlassTopRimBrush,
                            corner = if (isExpressive) 32.dp else 28.dp,
                        )
                    },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                // The system bar is left to the content: a list ends behind it instead of being cut above it
                .imePadding()
                .testTag(sheetTestTag),
        ) {
            // Dedicated top grab handle bar with 1:1 pull-to-dismiss gesture & haptic feedback
            val isDraggingHeader by remember { derivedStateOf { isDraggingSheet || dragOffsetY > 2f } }
            val isArmedToDismiss by remember(dismissDistancePx) {
                derivedStateOf { dragOffsetY >= dismissDistancePx }
            }
            val handleWidth by animateDpAsState(
                targetValue = when {
                    isArmedToDismiss -> 56.dp
                    isDraggingHeader -> 48.dp
                    isExpressive -> 38.dp
                    else -> 40.dp
                },
                animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else liquidGlassFastSpec(),
                label = "widget_sheet_handle_w",
            )
            val handleColor by animateColorAsState(
                targetValue = when {
                    isArmedToDismiss -> ToBusThemeTokens.primaryAccent.copy(alpha = 0.90f)
                    isDraggingHeader && isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    isDraggingHeader -> Color(0xB8FFFFFF)
                    isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
                    else -> Color(0x4EFFFFFF)
                },
                animationSpec = liquidGlassEffectsSpec(150),
                label = "widget_sheet_handle_c",
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isExpressive) Modifier else Modifier.background(WidgetSheetGlassHandleWash, activeSheetShape),
                    )
                    .then(dragHandleModifier)
                    .padding(top = 12.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(handleWidth)
                        .height(4.dp)
                        .background(handleColor, CircleShape),
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                content = content,
            )
        }
    }
}

/**
 * Unified top pill badge shared across all 3 widget configurators (Line Picker, Map Config, Stops Config)
 * so typography, icon size, border weight, and Expressive vs Liquid Glass styling stay 100% consistent.
 */
@Composable
internal fun WidgetConfiguratorBadge(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    Row(
        modifier = modifier
            .background(
                if (isExpressive) colorScheme.secondaryContainer else secondaryAccent.copy(alpha = 0.14f),
                CircleShape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.dp, secondaryAccent.copy(alpha = 0.45f), CircleShape)
                },
            )
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isExpressive) colorScheme.onSecondaryContainer else secondaryAccent,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (isExpressive) colorScheme.onSecondaryContainer else secondaryAccent,
            maxLines = 1,
        )
    }
}

/**
 * Style-aware loading indicator for widget configurators:
 * - Material 3 Expressive: [ExpressiveMorphingLoader]
 * - Liquid Glass: crisp [CircularProgressIndicator]
 */
@Composable
internal fun WidgetConfiguratorLoader(
    size: Dp,
    inline: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    if (isExpressive) {
        ExpressiveMorphingLoader(
            modifier = modifier,
            size = size,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            indicatorColor = MaterialTheme.colorScheme.secondary,
            showContainer = !inline,
        )
    } else {
        CircularProgressIndicator(
            color = ToBusThemeTokens.secondaryAccent,
            strokeWidth = if (inline) 2.dp else 2.5.dp,
            modifier = modifier.size(size),
        )
    }
}

/**
 * Style-aware directional spring transition between Step 1 (line picker) and Step 2 (map config)
 * across both the in-app modal sheet and the Home Screen Configure Activity.
 */
internal fun <S> AnimatedContentTransitionScope<S>.widgetConfiguratorStepTransition(
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    forward: Boolean,
): ContentTransform {
    if (isReducedMotion) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    val slideSpring = if (isExpressive) {
        ExpressiveMotion.defaultSpatial<IntOffset>()
    } else {
        LiquidGlassMotion.silkySpatial()
    }
    val dir = if (forward) 1 else -1
    return (
        slideInHorizontally(animationSpec = slideSpring) { fullWidth -> (fullWidth / 8) * dir } +
            fadeIn(animationSpec = tween(durationMillis = 190))
        ).togetherWith(
        slideOutHorizontally(animationSpec = tween(durationMillis = 150)) { fullWidth -> -(fullWidth / 12) * dir } +
            fadeOut(animationSpec = tween(durationMillis = 130)),
    )
}

/** Ground and rim of a sheet that is not glass. As [realGlass] does, it goes on below the screen, so no edge shows when pulled upwards. */
internal fun Modifier.sheetBody(color: Color, rim: Brush, corner: Dp): Modifier = drawBehind {
    val body = Size(size.width, size.height + SheetGlassSink.toPx())
    drawRoundRect(color, size = body, cornerRadius = CornerRadius(corner.toPx()))
    val stroke = 1.dp.toPx()
    drawRoundRect(
        brush = rim,
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size(body.width - stroke, body.height - stroke),
        cornerRadius = CornerRadius(corner.toPx() - stroke / 2f),
        style = Stroke(stroke),
    )
}

/** More than a sheet can be pulled upwards (22 dp). */
internal val SheetListSink = 24.dp

/**
 * Lets a list at the bottom of a sheet go on below the screen. Pulled upwards, the whole sheet moves: a list ending at the edge of the
 * screen showed its cards cut in a straight line there (seen by the user on 26/12/2026). Add [SheetListSink] to its bottom padding.
 */
internal fun Modifier.sinkBelowSheet(): Modifier = layout { measurable, constraints ->
    val sink = SheetListSink.roundToPx()
    val placeable = measurable.measure(
        constraints.copy(minHeight = constraints.minHeight + sink, maxHeight = constraints.maxHeight + sink),
    )
    layout(placeable.width, placeable.height - sink) { placeable.place(0, 0) }
}

/** Room to leave at the end of a list that goes on behind the system bar. */
@Composable
internal fun navigationBarHeight(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
