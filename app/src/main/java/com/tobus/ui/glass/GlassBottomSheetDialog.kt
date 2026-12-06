package com.tobus.ui.glass

import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import kotlin.math.sqrt

private val BottomSheetTopShape = RoundedCornerShape(
    topStart = 30.dp,
    topEnd = 30.dp,
    bottomStart = 0.dp,
    bottomEnd = 0.dp,
)

private val BottomSheetGlassSurfaceBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xF7191F2C),
        Color(0xF6111520),
        Color(0xFA0B0E16),
    ),
)

/**
 * Full-bleed edge-to-edge Liquid Glass Bottom Sheet anchored to the bottom of the screen,
 * featuring:
 * - Spring slide-up entrance and synchronized translucent scrim fade;
 * - Tactile grabber pill and interactive drag-to-dismiss gesture with subtle upward rubber-banding;
 * - Top-arc specular glass rim (no bottom rectangular border artifacts);
 * - Automatic cutout & navigation-bar safety.
 *
 * Consumers receive a [dragDismissModifier] to attach to the sheet header so users can naturally
 * pull down from either the grabber pill or the header area without fighting inner list scroll.
 */
@Composable
fun GlassBottomSheetDialog(
    onDismissRequest: () -> Unit,
    accentTint: Color? = null,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 540.dp,
    heightFraction: Float = 0.85f,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.(dragDismissModifier: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)

    var isDismissing by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    val entrance = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val scrimAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val dragOffsetPx = remember { Animatable(0f) }
    var measuredSheetHeightPx by remember { mutableFloatStateOf(1_600f) }

    val triggerAnimatedDismiss: () -> Unit = remember(isReducedMotion) {
        {
            if (!isDismissing) {
                isDismissing = true
                if (isReducedMotion) {
                    scope.launch {
                        scrimAlpha.snapTo(0f)
                        entrance.snapTo(0f)
                        latestOnDismiss()
                    }
                } else {
                    scope.launch {
                        val scrimJob = launch {
                            scrimAlpha.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 175, easing = FastOutSlowInEasing),
                            )
                        }
                        val slideJob = launch {
                            entrance.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 195, easing = FastOutSlowInEasing),
                            )
                        }
                        scrimJob.join()
                        slideJob.join()
                        latestOnDismiss()
                    }
                }
            }
        }
    }

    val triggerDragDismiss: () -> Unit = remember(isReducedMotion) {
        {
            if (!isDismissing) {
                isDismissing = true
                performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                scope.launch {
                    if (isReducedMotion) {
                        scrimAlpha.snapTo(0f)
                        dragOffsetPx.snapTo(measuredSheetHeightPx)
                        latestOnDismiss()
                    } else {
                        val scrimJob = launch {
                            scrimAlpha.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing),
                            )
                        }
                        val sheetJob = launch {
                            dragOffsetPx.animateTo(
                                targetValue = measuredSheetHeightPx.coerceAtLeast(600f),
                                animationSpec = tween(durationMillis = 185, easing = FastOutSlowInEasing),
                            )
                        }
                        scrimJob.join()
                        sheetJob.join()
                        latestOnDismiss()
                    }
                }
            }
        }
    }

    val dismissDistancePx = remember(density) { with(density) { 108.dp.toPx() } }
    val dismissVelocityPxPerSec = remember(density) { with(density) { 780.dp.toPx() } }
    val maxUpwardStretchPx = remember(density) { with(density) { 14.dp.toPx() } }

    val dragDismissModifier = remember(dismissDistancePx, dismissVelocityPxPerSec, maxUpwardStretchPx) {
        Modifier.pointerInput(Unit) {
            val velocityTracker = VelocityTracker()
            var accumulatedRawY = 0f
            detectVerticalDragGestures(
                onDragStart = {
                    if (!isDismissing) {
                        isDragging = true
                        accumulatedRawY = 0f
                        velocityTracker.resetTracking()
                    }
                },
                onDragCancel = {
                    isDragging = false
                    if (!isDismissing) {
                        scope.launch {
                            dragOffsetPx.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                            )
                        }
                    }
                },
                onDragEnd = {
                    isDragging = false
                    if (!isDismissing) {
                        val vy = velocityTracker.calculateVelocity().y
                        if (dragOffsetPx.value > dismissDistancePx || vy > dismissVelocityPxPerSec) {
                            triggerDragDismiss()
                        } else {
                            scope.launch {
                                dragOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 460f),
                                )
                            }
                        }
                    }
                },
                onVerticalDrag = { change, dragAmount ->
                    if (!isDismissing) {
                        change.consume()
                        accumulatedRawY += dragAmount
                        velocityTracker.addPosition(change.uptimeMillis, Offset(0f, accumulatedRawY))
                        val rawNext = dragOffsetPx.value + dragAmount
                        val damped = if (rawNext >= 0f) {
                            rawNext
                        } else {
                            // Subtle rubber-band stretch when nudging upward
                            val overscroll = (-rawNext).coerceAtMost(240f)
                            -(sqrt(overscroll) * 0.9f).coerceAtMost(maxUpwardStretchPx)
                        }
                        scope.launch { dragOffsetPx.snapTo(damped) }
                    }
                },
            )
        }
    }

    Dialog(
        onDismissRequest = { triggerAnimatedDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow) {
            dialogWindow?.let { win ->
                win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                win.decorView.setPadding(0, 0, 0, 0)
                win.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                )
                win.setGravity(Gravity.BOTTOM)
                win.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                win.setDimAmount(0f)
                win.setWindowAnimations(0)
                @Suppress("DEPRECATION")
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val attrs = win.attributes
                    attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    win.attributes = attrs
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val attrs = win.attributes
                    attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    win.attributes = attrs
                }
                WindowCompat.setDecorFitsSystemWindows(win, false)
                WindowCompat.getInsetsController(win, win.decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
            onDispose {}
        }

        val accentWashBrush = remember(accentTint) {
            accentTint?.let { tint ->
                Brush.verticalGradient(
                    colors = listOf(tint.copy(alpha = 0.13f), Color.Transparent),
                    endY = 240f,
                )
            }
        }
        val topRimBrush = remember(accentTint) {
            Brush.verticalGradient(
                colors = listOf(
                    accentTint?.copy(alpha = 0.56f) ?: Color(0x52FFFFFF),
                    Color(0x22FFFFFF),
                    Color.Transparent,
                ),
            )
        }
        val scrimInteraction = remember { MutableInteractionSource() }

        LaunchedEffect(isReducedMotion) {
            if (isReducedMotion) {
                scrimAlpha.snapTo(1f)
                entrance.snapTo(1f)
            } else {
                launch {
                    scrimAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    entrance.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 410f),
                    )
                }
            }
        }

        val layoutDirection = LocalLayoutDirection.current
        val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val topInset = barInsets.calculateTopPadding()
        val startInset = barInsets.calculateStartPadding(layoutDirection)
        val endInset = barInsets.calculateEndPadding(layoutDirection)

        Box(modifier = Modifier.fillMaxSize()) {
            // Synchronized translucent scrim that lightens smoothly as the user drags down
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val dragFrac = if (measuredSheetHeightPx > 1f) {
                            (dragOffsetPx.value / measuredSheetHeightPx).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val effectiveAlpha = (0.68f * scrimAlpha.value * (1f - dragFrac * 0.65f)).coerceIn(0f, 1f)
                        drawRect(Color.Black.copy(alpha = effectiveAlpha))
                    }
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        enabled = dismissOnClickOutside && !isDismissing,
                        onClick = { triggerAnimatedDismiss() },
                    )
                    .testTag("glass_modal_scrim"),
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(
                        top = topInset + 14.dp,
                        start = startInset,
                        end = endInset,
                    ),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val targetHeight = (this.maxHeight * heightFraction)
                    .coerceAtLeast(minOf(320.dp, this.maxHeight))
                    .coerceAtMost(this.maxHeight)
                val targetHeightPx = with(density) { targetHeight.toPx() }
                SideEffect {
                    measuredSheetHeightPx = targetHeightPx
                }

                CompositionLocalProvider(LocalGlassModalDismiss provides triggerAnimatedDismiss) {
                    Box(
                        modifier = modifier
                            .widthIn(max = maxWidth)
                            .fillMaxWidth()
                            .height(targetHeight)
                            .graphicsLayer {
                                val p = entrance.value
                                val slideInOffset = targetHeightPx * 0.28f * (1f - p)
                                translationY = slideInOffset + dragOffsetPx.value
                                alpha = (p * 1.15f).coerceIn(0f, 1f)
                            }
                            .clip(BottomSheetTopShape)
                            .background(BottomSheetGlassSurfaceBrush, BottomSheetTopShape)
                            .then(
                                if (accentWashBrush != null) {
                                    Modifier.background(accentWashBrush, BottomSheetTopShape)
                                } else {
                                    Modifier
                                },
                            )
                            .drawWithContent {
                                drawContent()
                                // Specular glass rim only across top corners & upper sides (zero bottom line)
                                val strokePx = 1.15.dp.toPx()
                                val radiusPx = 30.dp.toPx()
                                drawRoundRect(
                                    brush = topRimBrush,
                                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                    size = Size(size.width - strokePx, size.height + radiusPx),
                                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                                    style = Stroke(width = strokePx),
                                )
                            }
                            .pointerInput(Unit) {
                                detectTapGestures {}
                            },
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Sleek drag handle bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(dragDismissModifier)
                                    .padding(top = 10.dp, bottom = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(
                                            width = if (isDragging) 46.dp else 38.dp,
                                            height = 4.dp,
                                        )
                                        .background(
                                            color = if (isDragging) {
                                                Color.White.copy(alpha = 0.44f)
                                            } else {
                                                Color.White.copy(alpha = 0.24f)
                                            },
                                            shape = PillShape,
                                        ),
                                )
                            }

                            content(dragDismissModifier)
                        }
                    }
                }
            }
        }
    }
}
