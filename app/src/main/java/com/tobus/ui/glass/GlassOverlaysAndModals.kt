package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.theme.DarkScrims
import com.tobus.ui.theme.OverlayCardDarkBottom
import com.tobus.ui.theme.OverlayCardDarkTop
import com.tobus.ui.theme.OverlayCardLightBottom
import com.tobus.ui.theme.OverlayCardLightTop
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillPressedFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlinx.coroutines.launch

private val DirectionBadgeShape = RoundedCornerShape(10.dp)
private val ModalDialogShape = RoundedCornerShape(28.dp)
private val ExpressiveModalDialogShape = RoundedCornerShape(32.dp)

private val PillTopSheenBrush = Brush.verticalGradient(
    colors = listOf(Color(0x16FFFFFF), Color.Transparent),
)
private val ModalGlassSurfaceBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFA161C29),
        Color(0xFC0E121C),
        Color(0xFE090C14),
    ),
)

/**
 * Rim of a neutral glass: brightest where the light hits it, on the top left (see [GlassLightBrush]).
 */
fun liquidGlassRimBrush(
    topAlpha: Float = 0.44f,
    midAlpha: Float = 0.14f,
    bottomAlpha: Float = 0.24f,
): Brush = glassRim(
    lit = Color.White.copy(alpha = (topAlpha * 1.35f).coerceAtMost(1f)),
    side = Color.White.copy(alpha = midAlpha),
    thrown = Color.White.copy(alpha = (bottomAlpha * 1.45f).coerceAtMost(1f)),
)

/**
 * Floating map control pill:
 * - LIQUID_GLASS: High-contrast Smoked / Liquid Glass pill with specular border.
 * - MATERIAL_EXPRESSIVE: Elevated Material You tonal container with subtle corner morph on press.
 */
@Composable
fun MapOverlayGlassPill(
    onClick: (() -> Unit)? = null,
    isLightBasemap: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val baseMod = if (onClick != null) {
        modifier.glassInteractive(interactionSource = interactionSource, onClick = onClick)
    } else {
        modifier
    }

    if (isExpressive) {
        val restingChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.NEUTRAL,
            isLightBasemap = isLightBasemap,
        )
        val pressedChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 2.dp,
        )
        val cornerDp by animateDpAsState(
            targetValue = if (pressed) 16.dp else 30.dp,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_overlay_pill_corner",
        )
        val fill by animateColorAsState(
            targetValue = if (pressed) pressedChrome.containerColor else restingChrome.containerColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_overlay_pill_fill",
        )
        val borderColor by animateColorAsState(
            targetValue = if (pressed) pressedChrome.borderColor else restingChrome.borderColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_overlay_pill_border",
        )
        Surface(
            modifier = baseMod,
            shape = RoundedCornerShape(cornerDp),
            color = fill,
            shadowElevation = if (pressed) pressedChrome.shadowElevation else restingChrome.shadowElevation,
            border = BorderStroke(restingChrome.borderWidth, borderColor),
        ) {
            Box(content = content)
        }
        return
    }

    val targetFill = when {
        pressed -> OverlayPillPressedFill
        isLightBasemap -> com.tobus.ui.theme.OverlayPillLightMapFill
        else -> OverlayPillFill
    }
    val fill by animateColorAsState(
        targetValue = targetFill,
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(160),
        label = "glass_overlay_pill_fill",
    )
    val shadowElevation by animateDpAsState(
        targetValue = when {
            pressed -> 4.dp
            isLightBasemap -> LiquidGlassElevation.MapPillLight
            else -> LiquidGlassElevation.MapPillDark
        },
        animationSpec = if (isReducedMotion) snap() else liquidGlassFastSpec(),
        label = "glass_overlay_pill_elevation",
    )
    val borderBrush = remember(pressed, hovered, isLightBasemap) {
        when {
            isLightBasemap && !(pressed || hovered) -> Brush.verticalGradient(
                colors = listOf(Color(0x33000000), Color(0x22000000), Color(0x3D000000)),
            )
            pressed || hovered -> liquidGlassRimBrush(topAlpha = 0.78f, midAlpha = 0.32f, bottomAlpha = 0.48f)
            else -> liquidGlassRimBrush(
                topAlpha = 0.50f,
                midAlpha = 0.16f,
                bottomAlpha = 0.28f,
            )
        }
    }
    val borderW = if (pressed) 1.35.dp else 1.05.dp

    Surface(
        modifier = baseMod,
        shape = PillShape,
        color = if (isRealGlass()) Color.Transparent else fill,
        shadowElevation = shadowElevation,
        border = if (isRealGlass()) null else BorderStroke(borderW, borderBrush),
    ) {
        Box(
            modifier = Modifier
                .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                .liquidGlassSpecularPress(
                    interactionSource = interactionSource,
                    pressAlpha = 0.22f,
                    hoverAlpha = 0.08f,
                ),
            content = content,
        )
    }
}

/**
 * Rounded tinted badge for route direction termini.
 */
@Composable
fun DirectionColorBadge(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    prefix: String? = null,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val dirColors = remember(isExpressive, accent, colorScheme.surfaceContainerLow, isDarkSurface) {
        if (isExpressive) {
            expressiveDirectionColors(
                accent = accent,
                surfaceBase = colorScheme.surfaceContainerLow,
                isDarkSurface = isDarkSurface,
            )
        } else {
            null
        }
    }
    val shape = if (isExpressive) PillShape else DirectionBadgeShape
    val glassDirRim = remember(isExpressive, accent) {
        if (isExpressive) null else liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.48f,
            midAccentAlpha = 0.38f,
            bottomAccentAlpha = 0.52f,
        )
    }
    Row(
        modifier = modifier
            .background(
                color = dirColors?.pillContainer ?: accent.copy(alpha = 0.17f),
                shape = shape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(PillTopSheenBrush, shape)
                        .border(1.dp, glassDirRim!!, shape)
                },
            )
            .padding(horizontal = if (isExpressive) 9.dp else 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (isExpressive) 7.5.dp else 6.dp)
                .background(dirColors?.dot ?: accent, CircleShape)
                .then(
                    if (isExpressive && !isDarkSurface) {
                        Modifier.border(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), CircleShape)
                    } else {
                        Modifier
                    },
                ),
        )
        Text(
            text = if (prefix != null) "$prefix $label" else label,
            style = MaterialTheme.typography.labelSmall,
            color = dirColors?.onPillContainer ?: TextPrimary,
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
 * Triggers the enclosing [GlassModalDialog]'s animated exit transition and then executes the
 * supplied action (without invoking `onDismissRequest` or firing a duplicate close haptic).
 */
val LocalGlassModalDismissThen = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

/**
 * Dual-mode Modal Dialog:
 * - LIQUID_GLASS: Dark Translucent Glass modal with top specular reflection.
 * - MATERIAL_EXPRESSIVE: Material You `surfaceContainerHigh` 32dp modal with joyful spatial spring pop.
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    var isDismissing by remember { mutableStateOf(false) }
    val entrance = remember { Animatable(if (isReducedMotion) 1f else 0f) }
    val scrimAlpha = remember { Animatable(if (isReducedMotion) 1f else 0f) }

    val triggerAnimatedDismissThen: (() -> Unit) -> Unit = remember(isReducedMotion, view) {
        { afterDismiss ->
            if (!isDismissing) {
                isDismissing = true
                if (isReducedMotion) {
                    scope.launch {
                        scrimAlpha.snapTo(0f)
                        entrance.snapTo(0f)
                        afterDismiss()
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
                        afterDismiss()
                    }
                }
            }
        }
    }

    val triggerAnimatedDismiss: () -> Unit = remember(triggerAnimatedDismissThen, view) {
        {
            if (!isDismissing) {
                performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                triggerAnimatedDismissThen { latestOnDismiss() }
            }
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
                val useLightSystemBarIcons = isExpressive && !isDarkSurface
                WindowCompat.getInsetsController(win, win.decorView).apply {
                    isAppearanceLightStatusBars = useLightSystemBarIcons
                    isAppearanceLightNavigationBars = useLightSystemBarIcons
                }
            }
            onDispose {}
        }
        val isBlurred = rememberWindowGlass(dialogWindow) { scrimAlpha.value }

        val borderBrush = remember(accentTint) {
            glassRim(
                lit = accentTint?.copy(alpha = 0.70f) ?: Color(0x80FFFFFF),
                side = Color(0x24FFFFFF),
                thrown = accentTint?.copy(alpha = 0.34f) ?: Color(0x3DFFFFFF),
            )
        }
        val accentWashBrush = remember(accentTint, isExpressive) {
            accentTint?.let { tint ->
                Brush.verticalGradient(
                    colors = listOf(tint.copy(alpha = if (isExpressive) 0.08f else 0.14f), Color.Transparent),
                    endY = 260f,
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
                        animationSpec = tween(durationMillis = 185, easing = FastOutSlowInEasing),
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

        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val slideOffsetPx = remember(density, isExpressive) {
            with(density) { (if (isExpressive) 26.dp else 18.dp).toPx() }
        }
        val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val symmetricVerticalInset = maxOf(
            barInsets.calculateTopPadding(),
            barInsets.calculateBottomPadding(),
        )
        val startInset = barInsets.calculateStartPadding(layoutDirection)
        val endInset = barInsets.calculateEndPadding(layoutDirection)

        val expressiveBg = MaterialTheme.colorScheme.surfaceContainerHigh
        val expressiveScrimColor = MaterialTheme.colorScheme.scrim
        val expressiveScrimMaxAlpha = if (isDarkSurface) 0.62f else 0.46f

        Box(
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val maxAlpha = if (isExpressive) expressiveScrimMaxAlpha else if (isBlurred) 0.50f else 0.84f
                        val baseScrim = if (isExpressive) expressiveScrimColor else Color(0xFF04060B)
                        drawRect(baseScrim.copy(alpha = (maxAlpha * scrimAlpha.value).coerceIn(0f, 1f)))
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

                CompositionLocalProvider(
                    LocalGlassModalDismiss provides triggerAnimatedDismiss,
                    LocalGlassModalDismissThen provides triggerAnimatedDismissThen,
                ) {
                    val dialogShape = if (isExpressive) ExpressiveModalDialogShape else ModalDialogShape
                    val containerModifier = modifier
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
                            val s = if (isExpressive) (0.88f + 0.12f * p) else (0.94f + 0.06f * p)
                            scaleX = s
                            scaleY = s
                            translationY = slideOffsetPx * (1f - p)
                        }

                    if (isExpressive) {
                        Surface(
                            modifier = containerModifier.pointerInput(Unit) { detectTapGestures {} },
                            shape = dialogShape,
                            color = expressiveBg,
                            shadowElevation = 12.dp,
                            border = if (isDarkSurface) {
                                BorderStroke(
                                    0.5.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                                )
                            } else {
                                null
                            },
                        ) {
                            Column(
                                modifier = Modifier
                                    .then(if (fillMaxHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                                    .padding(contentPadding),
                                content = content,
                            )
                        }
                    } else {
                        val modalShadowPx = with(density) { LiquidGlassElevation.ModalDialog.toPx() }
                        Box(
                            modifier = containerModifier
                                .graphicsLayer {
                                    // Through a clear pane its own shadow would show as a dark frame
                                    shadowElevation = if (isBlurred) 0f else modalShadowPx
                                    shape = dialogShape
                                    clip = false
                                }
                                .clip(dialogShape)
                                .background(if (isBlurred) BlurredWindowBrush else ModalGlassSurfaceBrush, dialogShape)
                                .glassBevel(28.dp)
                                .then(
                                    if (accentWashBrush != null) {
                                        Modifier.background(accentWashBrush, dialogShape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .border(1.2.dp, borderBrush, dialogShape)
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
}

/**
 * Pop-up / inspector overlay container:
 * - LIQUID_GLASS: Smoked refractive glass surface calibrated for dark & light basemaps.
 * - MATERIAL_EXPRESSIVE: Elevated Material You `surfaceContainerHigh` card with soft accent wash.
 */
@Composable
fun LiquidGlassOverlaySurface(
    isLightBasemap: Boolean,
    accentTint: Color? = null,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    if (ToBusThemeTokens.isExpressive) {
        val inspectorChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.INSPECTOR_SURFACE,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 10.dp,
        )
        Surface(
            modifier = modifier,
            shape = shape,
            color = inspectorChrome.containerColor,
            shadowElevation = inspectorChrome.shadowElevation,
            border = BorderStroke(inspectorChrome.borderWidth, inspectorChrome.borderColor),
        ) {
            Box(content = content)
        }
        return
    }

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
        when {
            isLightBasemap && accentTint != null -> Brush.verticalGradient(
                colors = listOf(
                    Color(0x33000000),
                    accentTint.copy(alpha = 0.44f),
                    Color(0x3D000000),
                ),
            )
            isLightBasemap -> Brush.verticalGradient(
                colors = listOf(
                    Color(0x33000000),
                    Color(0x20000000),
                    Color(0x3D000000),
                ),
            )
            accentTint != null -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.56f),
                    accentTint.copy(alpha = 0.44f),
                    Color.White.copy(alpha = 0.24f),
                ),
            )
            else -> liquidGlassRimBrush(
                topAlpha = 0.56f,
                midAlpha = 0.18f,
                bottomAlpha = 0.28f,
            )
        }
    }

    val density = LocalDensity.current
    val overlayShadowPx = remember(density, isLightBasemap) {
        with(density) {
            (if (isLightBasemap) LiquidGlassElevation.OverlayCardLight else LiquidGlassElevation.OverlayCardDark).toPx()
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                shadowElevation = overlayShadowPx
                this.shape = shape
                clip = true
            }
            .then(
                if (isRealGlass()) {
                    Modifier.realGlass({ 24.dp }, veil = Color(0xB810141F), blur = 14.dp, edge = 20.dp, bend = 30.dp).background(topSheenBrush, shape)
                } else {
                    Modifier
                        .background(baseBrush, shape)
                        .background(LiquidGlassBrushes.BandTopCatchlightBrush, shape)
                        .background(topSheenBrush, shape)
                        .border(1.2.dp, borderBrush, shape)
                },
            ),
        content = content,
    )
}
