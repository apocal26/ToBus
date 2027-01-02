package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.foundation.performResistanceCreakHaptic
import com.tobus.ui.foundation.performRubberSnapBackHaptic
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.foundation.sheetHandleClose
import com.tobus.ui.theme.DarkScrims
import com.tobus.ui.theme.ToBusThemeTokens
import kotlin.math.sqrt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val BottomSheetTopShape = RoundedCornerShape(
    topStart = 30.dp,
    topEnd = 30.dp,
    bottomStart = 0.dp,
    bottomEnd = 0.dp,
)

private val ExpressiveBottomSheetTopShape = RoundedCornerShape(
    topStart = 32.dp,
    topEnd = 32.dp,
    bottomStart = 0.dp,
    bottomEnd = 0.dp,
)

private val BottomSheetGlassSurfaceBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFA161C29),
        Color(0xFC0E121C),
        Color(0xFE090C13),
    ),
)

/**
 * Full-bleed edge-to-edge Bottom Sheet anchored to the bottom of the screen.
 * Renders as translucent Liquid Glass in [AppVisualStyle.LIQUID_GLASS] or as a
 * Material You tonal 32dp sheet with bouncy expressive spatial springs in
 * [AppVisualStyle.MATERIAL_EXPRESSIVE].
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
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

    val triggerAnimatedDismiss: () -> Unit = remember(isReducedMotion, view) {
        {
            if (!isDismissing) {
                isDismissing = true
                performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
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
    val maxUpwardStretchPx = remember(density) { with(density) { 26.dp.toPx() } }

    val dragDismissModifier = remember(dismissDistancePx, dismissVelocityPxPerSec, maxUpwardStretchPx, isExpressive, isReducedMotion) {
        Modifier.pointerInput(isExpressive, isReducedMotion) {
            val velocityTracker = VelocityTracker()
            var accumulatedRawY = 0f
            var lastResistanceBucket = 0
            var snapJob: Job? = null
            detectVerticalDragGestures(
                onDragStart = {
                    if (!isDismissing) {
                        snapJob?.cancel()
                        isDragging = true
                        accumulatedRawY = dragOffsetPx.value
                        lastResistanceBucket = 0
                        velocityTracker.resetTracking()
                    }
                },
                onDragCancel = {
                    isDragging = false
                    if (!isDismissing) {
                        snapJob?.cancel()
                        snapJob = scope.launch {
                            if (isReducedMotion) {
                                dragOffsetPx.snapTo(0f)
                            } else {
                                dragOffsetPx.animateTo(
                                    targetValue = 0f,
                                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                )
                            }
                        }
                    }
                },
                onDragEnd = {
                    isDragging = false
                    if (!isDismissing) {
                        val vy = velocityTracker.calculateVelocity().y
                        val currentY = dragOffsetPx.value
                        if (currentY > dismissDistancePx || vy > dismissVelocityPxPerSec) {
                            triggerDragDismiss()
                        } else {
                            val upTension = ((-currentY) / maxUpwardStretchPx).coerceIn(0f, 1f)
                            if (upTension > 0.14f) {
                                performRubberSnapBackHaptic(view, upTension)
                            }
                            snapJob?.cancel()
                            snapJob = scope.launch {
                                if (isReducedMotion) {
                                    dragOffsetPx.snapTo(0f)
                                } else {
                                    dragOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = if (upTension > 0.14f) {
                                            spring(dampingRatio = 0.44f, stiffness = 420f)
                                        } else if (isExpressive) {
                                            ExpressiveMotion.fastSpatial()
                                        } else {
                                            LiquidGlassMotion.silkyFast()
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                onVerticalDrag = { change, dragAmount ->
                    if (!isDismissing) {
                        change.consume()
                        accumulatedRawY += dragAmount
                        velocityTracker.addPosition(change.uptimeMillis, Offset(0f, accumulatedRawY))
                        val damped = if (accumulatedRawY >= 0f) {
                            accumulatedRawY
                        } else {
                            val overscroll = (-accumulatedRawY).coerceAtMost(maxUpwardStretchPx * 4.5f)
                            val stretched = -(maxUpwardStretchPx * (1f - kotlin.math.exp(-overscroll / (maxUpwardStretchPx * 1.45f))))
                            val tension = ((-stretched) / maxUpwardStretchPx).coerceIn(0f, 1f)
                            val resBucket = (tension * 5.5f).toInt()
                            if (resBucket > lastResistanceBucket && tension > 0.18f) {
                                lastResistanceBucket = resBucket
                                performResistanceCreakHaptic(view, tension)
                            } else if (resBucket < lastResistanceBucket) {
                                lastResistanceBucket = resBucket
                            }
                            stretched
                        }
                        dragOffsetPx.updateBounds(lowerBound = -maxUpwardStretchPx, upperBound = null)
                        snapJob?.cancel()
                        snapJob = scope.launch { dragOffsetPx.snapTo(damped) }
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
            usePlatformDefaultWidth = letsWindowFillScreen(),
            decorFitsSystemWindows = false,
        ),
    ) {
        DarkScrims.Track(isDark = !isExpressive || isDarkSurface)
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow, isExpressive, isDarkSurface) {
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
                    val lightBars = isExpressive && !isDarkSurface
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
            onDispose {}
        }
        // Clears together with the veil while the finger drags the sheet away
        val isBlurred = rememberWindowGlass(dialogWindow) {
            val dragged = if (measuredSheetHeightPx > 1f) (dragOffsetPx.value / measuredSheetHeightPx).coerceIn(0f, 1f) else 0f
            scrimAlpha.value * (1f - dragged)
        }

        val accentWashBrush = remember(accentTint, isExpressive) {
            if (isExpressive) {
                null
            } else {
                accentTint?.let { tint ->
                    Brush.verticalGradient(
                        colors = listOf(tint.copy(alpha = 0.13f), Color.Transparent),
                        endY = 240f,
                    )
                }
            }
        }
        val topRimBrush = remember(accentTint, isExpressive, colorScheme.outlineVariant) {
            if (isExpressive) {
                Brush.verticalGradient(
                    colors = listOf(
                        colorScheme.outlineVariant.copy(alpha = 0.48f),
                        colorScheme.outlineVariant.copy(alpha = 0.16f),
                        Color.Transparent,
                    ),
                )
            } else {
                glassRim(
                    lit = accentTint?.copy(alpha = 0.70f) ?: Color(0x80FFFFFF),
                    side = Color(0x24FFFFFF),
                    thrown = Color.Transparent,
                )
            }
        }
        val scrimInteraction = remember { MutableInteractionSource() }

        LaunchedEffect(isReducedMotion, isExpressive) {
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
                        animationSpec = if (isExpressive) {
                            ExpressiveMotion.defaultSpatial()
                        } else {
                            LiquidGlassMotion.silkySpatial()
                        },
                    )
                }
            }
        }

        val layoutDirection = LocalLayoutDirection.current
        val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val imeBottomPx = WindowInsets.ime.getBottom(density)
        val topInset = barInsets.calculateTopPadding()
        val startInset = barInsets.calculateStartPadding(layoutDirection)
        val endInset = barInsets.calculateEndPadding(layoutDirection)
        val scrimColor = if (isExpressive) colorScheme.scrim else Color(0xFF04060B)
        val maxScrimAlpha = if (isExpressive && !isDarkSurface) 0.36f else if (isBlurred) 0.46f else 0.78f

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
                        val effectiveAlpha = (maxScrimAlpha * scrimAlpha.value * (1f - dragFrac * 0.65f)).coerceIn(0f, 1f)
                        drawRect(scrimColor.copy(alpha = effectiveAlpha))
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

                val activeSheetShape = if (isExpressive) ExpressiveBottomSheetTopShape else BottomSheetTopShape
                val activeSheetCornerDp = if (isExpressive) 32.dp else 30.dp
                val bottomSkirtColor = if (isExpressive) colorScheme.surfaceContainerLow else if (isBlurred) BlurredWindowBottom else Color(0xFE090C13)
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
                            .drawBehind {
                                // Overscroll skirt seals the bottom edge during entrance and upward rubber-band stretch
                                if (imeBottomPx == 0 || dragOffsetPx.value < 0f) {
                                    val maxSkirtPx = 28.dp.toPx()
                                    val skirtHeightPx = if (imeBottomPx == 0) {
                                        maxSkirtPx
                                    } else {
                                        (-dragOffsetPx.value).coerceIn(0f, maxSkirtPx)
                                    }
                                    if (skirtHeightPx > 0f) {
                                        drawRect(
                                            color = bottomSkirtColor,
                                            // The overlap hides the seam; on a clear sheet it would be a darker line
                                            topLeft = Offset(0f, size.height - if (isBlurred) 0f else 1f),
                                            size = Size(size.width, skirtHeightPx + if (isBlurred) 0f else 1f),
                                        )
                                    }
                                }
                            }
                            .clip(activeSheetShape)
                            .then(
                                if (isExpressive) {
                                    Modifier.background(colorScheme.surfaceContainerLow, activeSheetShape)
                                } else {
                                    Modifier
                                        .background(if (isBlurred) BlurredWindowBrush else BottomSheetGlassSurfaceBrush, activeSheetShape)
                                        .glassBevel(30.dp)
                                },
                            )
                            .then(
                                if (accentWashBrush != null) {
                                    Modifier.background(accentWashBrush, activeSheetShape)
                                } else {
                                    Modifier
                                },
                            )
                            .drawWithContent {
                                drawContent()
                                val strokePx = if (isExpressive) 1.dp.toPx() else 1.15.dp.toPx()
                                val radiusPx = activeSheetCornerDp.toPx()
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
                                    .padding(top = 12.dp, bottom = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val targetHandleColor = if (isExpressive) {
                                    colorScheme.onSurfaceVariant.copy(alpha = if (isDragging) 0.72f else 0.42f)
                                } else if (isDragging) {
                                    Color.White.copy(alpha = 0.72f)
                                } else {
                                    Color.White.copy(alpha = 0.30f)
                                }
                                val handleColor by animateColorAsState(
                                    targetValue = targetHandleColor,
                                    animationSpec = when {
                                        isReducedMotion -> snap()
                                        isExpressive -> expressiveDefaultEffects()
                                        else -> liquidGlassEffectsSpec(180)
                                    },
                                    label = "sheet_handle_color",
                                )
                                val handleWidth by animateDpAsState(
                                    targetValue = when {
                                        isExpressive && isDragging -> 54.dp
                                        isExpressive -> 36.dp
                                        isDragging -> 50.dp
                                        else -> 38.dp
                                    },
                                    animationSpec = when {
                                        isReducedMotion -> snap()
                                        isExpressive -> expressiveFastSpatial()
                                        else -> liquidGlassFastSpec()
                                    },
                                    label = "sheet_handle_width",
                                )
                                Box(
                                    modifier = Modifier
                                        .width(120.dp)
                                        .sheetHandleClose(hapticKind = null) { triggerAnimatedDismiss() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                Box(
                                    modifier = Modifier
                                        .size(
                                            width = handleWidth,
                                            height = 4.dp,
                                        )
                                        .background(
                                            color = handleColor,
                                            shape = PillShape,
                                        ),
                                )
                                }
                            }

                            CompositionLocalProvider(LocalClosesFromHandle provides true) { content(dragDismissModifier) }
                        }
                    }
                }
            }
        }
    }
}
