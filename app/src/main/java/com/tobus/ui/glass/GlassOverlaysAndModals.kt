package com.tobus.ui.glass

import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.widthIn
import com.tobus.ui.theme.OverlayCardDarkBottom
import com.tobus.ui.theme.OverlayCardDarkTop
import com.tobus.ui.theme.OverlayCardLightBottom
import com.tobus.ui.theme.OverlayCardLightTop
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillPressedFill
import com.tobus.ui.theme.TextPrimary
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag

private val DirectionBadgeShape = RoundedCornerShape(10.dp)
private val ModalDialogShape = RoundedCornerShape(28.dp)

private val PillTopSheenBrush = Brush.verticalGradient(
    colors = listOf(Color(0x16FFFFFF), Color.Transparent),
)
private val ModalGlassSurfaceBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xF51A1F2C),
        Color(0xF311141E),
        Color(0xF50C0F17),
    ),
)

/**
 * Vertical specular border brush reminiscent of Apple Liquid Glass edge refraction.
 */
fun liquidGlassRimBrush(
    topAlpha: Float = 0.44f,
    midAlpha: Float = 0.14f,
    bottomAlpha: Float = 0.24f,
): Brush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = topAlpha),
        Color.White.copy(alpha = midAlpha),
        Color.White.copy(alpha = bottomAlpha),
    ),
)

/**
 * High-contrast Smoked / Liquid Glass pill surface for controls floating directly over the live map.
 */
@Composable
fun MapOverlayGlassPill(
    onClick: (() -> Unit)? = null,
    isLightBasemap: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val fill = when {
        pressed -> OverlayPillPressedFill
        isLightBasemap -> com.tobus.ui.theme.OverlayPillLightMapFill
        else -> OverlayPillFill
    }
    val borderBrush = remember(pressed, hovered) {
        if (pressed || hovered) {
            liquidGlassRimBrush(topAlpha = 0.72f, midAlpha = 0.30f, bottomAlpha = 0.46f)
        } else {
            liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.15f, bottomAlpha = 0.26f)
        }
    }
    val borderW = if (pressed) 1.5.dp else 1.dp

    val baseMod = if (onClick != null) {
        modifier.glassInteractive(interactionSource = interactionSource, onClick = onClick)
    } else {
        modifier
    }

    Surface(
        modifier = baseMod,
        shape = PillShape,
        color = fill,
        border = BorderStroke(borderW, borderBrush),
    ) {
        Box(
            modifier = Modifier.background(PillTopSheenBrush),
            content = content,
        )
    }
}

/**
 * Rounded tinted glass badge for Gold / Cyan route direction termini.
 * Keeps stop/terminus names crisp and scannable without ugly mid-sentence wrapping.
 */
@Composable
fun DirectionColorBadge(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    prefix: String? = null,
) {
    Row(
        modifier = modifier
            .background(accent.copy(alpha = 0.16f), DirectionBadgeShape)
            .border(1.dp, accent.copy(alpha = 0.50f), DirectionBadgeShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(accent, CircleShape),
        )
        Text(
            text = if (prefix != null) "$prefix $label" else label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Triggers the enclosing [GlassModalDialog]'s animated exit transition before invoking `onDismissRequest`.
 */
val LocalGlassModalDismiss = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * True Dark Translucent Glass modal dialog with top specular border reflection,
 * optional ambient tint wash, edge-to-edge physical centering (including cutout displays),
 * and synchronized spring/scrim enter & exit animations.
 */
@Composable
fun GlassModalDialog(
    onDismissRequest: () -> Unit,
    accentTint: Color? = null,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 520.dp,
    maxHeightFraction: Float = 0.86f,
    fillMaxHeight: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    var isDismissing by remember { mutableStateOf(false) }
    val entrance = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val scrimAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }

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
                                animationSpec = tween(durationMillis = 145, easing = FastOutSlowInEasing),
                            )
                        }
                        val cardJob = launch {
                            entrance.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 155, easing = FastOutSlowInEasing),
                            )
                        }
                        scrimJob.join()
                        cardJob.join()
                        latestOnDismiss()
                    }
                }
            }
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
                win.setGravity(Gravity.CENTER)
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

        val borderBrush = remember(accentTint) {
            Brush.verticalGradient(
                colors = listOf(
                    accentTint?.copy(alpha = 0.55f) ?: Color(0x52FFFFFF),
                    Color(0x24FFFFFF),
                    Color(0x14FFFFFF),
                ),
            )
        }
        val accentWashBrush = remember(accentTint) {
            accentTint?.let { tint ->
                Brush.verticalGradient(
                    colors = listOf(tint.copy(alpha = 0.14f), Color.Transparent),
                    endY = 260f,
                )
            }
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
                        animationSpec = tween(durationMillis = 185, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    entrance.animateTo(
                        targetValue = 1f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
                    )
                }
            }
        }

        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val slideOffsetPx = remember(density) { with(density) { 18.dp.toPx() } }
        // Use permanent system bars + cutout (excluding IME) so vertical margins remain strictly symmetric
        // and mathematically center the modal on physical screen height, while imePadding() lifts smoothly for keyboard.
        val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val symmetricVerticalInset = maxOf(
            barInsets.calculateTopPadding(),
            barInsets.calculateBottomPadding(),
        )
        val startInset = barInsets.calculateStartPadding(layoutDirection)
        val endInset = barInsets.calculateEndPadding(layoutDirection)

        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(Color.Black.copy(alpha = (0.72f * scrimAlpha.value).coerceIn(0f, 1f)))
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
                        top = symmetricVerticalInset + 16.dp,
                        bottom = symmetricVerticalInset + 16.dp,
                        start = startInset + 18.dp,
                        end = endInset + 18.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val cappedMaxHeight = (this.maxHeight * maxHeightFraction)
                    .coerceAtLeast(minOf(240.dp, this.maxHeight))
                    .coerceAtMost(this.maxHeight)

                CompositionLocalProvider(LocalGlassModalDismiss provides triggerAnimatedDismiss) {
                    Box(
                        modifier = modifier
                            .widthIn(max = maxWidth)
                            .fillMaxWidth()
                            .then(
                                if (fillMaxHeight) {
                                    Modifier.height(cappedMaxHeight)
                                } else {
                                    Modifier.heightIn(max = cappedMaxHeight)
                                },
                            )
                            .graphicsLayer {
                                val p = entrance.value
                                alpha = p.coerceIn(0f, 1f)
                                val s = 0.94f + 0.06f * p
                                scaleX = s
                                scaleY = s
                                translationY = slideOffsetPx * (1f - p)
                            }
                            .background(ModalGlassSurfaceBrush, ModalDialogShape)
                            .then(
                                if (accentWashBrush != null) {
                                    Modifier.background(accentWashBrush, ModalDialogShape)
                                } else {
                                    Modifier
                                },
                            )
                            .border(1.2.dp, borderBrush, ModalDialogShape)
                            .pointerInput(Unit) {
                                detectTapGestures {}
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .then(if (fillMaxHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                                .padding(contentPadding),
                            content = content,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Cohesive Liquid Glass pop-up / inspector container calibrated for both dark and light basemaps.
 * Shares the exact refractive specular rim and translucent smoked tint as the floating map pills.
 */
@Composable
fun LiquidGlassOverlaySurface(
    isLightBasemap: Boolean,
    accentTint: Color? = null,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val baseTop = if (isLightBasemap) OverlayCardLightTop else OverlayCardDarkTop
    val baseBottom = if (isLightBasemap) OverlayCardLightBottom else OverlayCardDarkBottom
    val baseBrush = remember(isLightBasemap) {
        Brush.verticalGradient(colors = listOf(baseTop, baseBottom))
    }
    val topSheenBrush = remember(accentTint, isLightBasemap) {
        val topHighlight = accentTint?.copy(alpha = if (isLightBasemap) 0.16f else 0.12f)
            ?: Color(if (isLightBasemap) 0x22FFFFFF else 0x18FFFFFF)
        Brush.verticalGradient(
            colors = listOf(topHighlight, Color.Transparent),
            endY = 240f,
        )
    }
    val borderBrush = remember(accentTint, isLightBasemap) {
        if (accentTint != null) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isLightBasemap) 0.66f else 0.56f),
                    accentTint.copy(alpha = 0.44f),
                    Color.White.copy(alpha = 0.24f),
                ),
            )
        } else {
            liquidGlassRimBrush(
                topAlpha = if (isLightBasemap) 0.66f else 0.56f,
                midAlpha = 0.18f,
                bottomAlpha = 0.28f,
            )
        }
    }

    Box(
        modifier = modifier
            .background(baseBrush, shape)
            .background(topSheenBrush, shape)
            .border(1.2.dp, borderBrush, shape),
        content = content,
    )
}
