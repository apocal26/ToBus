package com.example.ui.glass

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.GlassBandBorder
import com.example.ui.theme.GlassBandFill
import com.example.ui.theme.GlassCardBorder
import com.example.ui.theme.GlassCardFill
import com.example.ui.theme.GlassPillActiveBorder
import com.example.ui.theme.GlassPillActiveFill
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRootBlack
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.GlassSliderBorder
import com.example.ui.theme.GlassSliderBottom
import com.example.ui.theme.GlassSliderMid
import com.example.ui.theme.GlassSliderTop
import com.example.ui.theme.OverlayCardDarkBottom
import com.example.ui.theme.OverlayCardDarkTop
import com.example.ui.theme.OverlayCardLightBottom
import com.example.ui.theme.OverlayCardLightTop
import com.example.ui.theme.OverlayPillBorder
import com.example.ui.theme.OverlayPillFill
import com.example.ui.theme.OverlayPillPressedBorder
import com.example.ui.theme.OverlayPillPressedFill
import com.example.ui.theme.OverlayShimmerBase
import com.example.ui.theme.OverlayShimmerHighlight
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusThemeTokens

import androidx.compose.ui.platform.LocalView

/**
 * Exact spring physics spec: stiffness = 380f, dampingRatio = 0.86f.
 */
fun <T> glassSpring() = spring<T>(dampingRatio = 0.86f, stiffness = 380f)

/**
 * Snappy, ultra-responsive tactile spring for press/release and micro-interactions.
 * Purely drives GPU graphicsLayer transforms (scale/translation/rotation) for zero layout cost.
 */
fun <T> glassTactileSpring() = spring<T>(dampingRatio = 0.64f, stiffness = 680f)

private val BandShape = RoundedCornerShape(26.dp)
private val CardDefaultShape = RoundedCornerShape(16.dp)
private val BadgeDefaultShape = RoundedCornerShape(12.dp)
private val DirectionBadgeShape = RoundedCornerShape(10.dp)
private val PillShape = RoundedCornerShape(999.dp)
private val ProgressPillShape = RoundedCornerShape(99.dp)
private val ModalDialogShape = RoundedCornerShape(28.dp)

private val PillTopSheenBrush = Brush.verticalGradient(
    colors = listOf(Color(0x16FFFFFF), Color.Transparent),
)
private val SliderGlassBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val SliderGlassRimBrush = liquidGlassRimBrush(
    topAlpha = 0.48f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
)
private val ModalGlassSurfaceBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0xF51A1F2C),
        Color(0xF311141E),
        Color(0xF50C0F17),
    ),
)
private val SwitchThumbCheckedBrush = Brush.verticalGradient(
    colors = listOf(Color.White, Color(0xFFE6F6FF)),
)
private val SwitchThumbUncheckedBrush = Brush.verticalGradient(
    colors = listOf(Color(0xD8FFFFFF), Color(0x9CB8C4D4)),
)

/**
 * Normalizes any accent color to HSV saturation [0.50..0.90] and value = 0.95 for rich ambient glow.
 */
fun normalizeAmbientGlowColor(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.50f, 0.90f)
    hsv[2] = 0.95f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Full-screen pure black (#FF000000) root with elliptical 4-stop RadialGradient Ambient Glow:
 * cx = width * 0.48, cy = height * 0.34, rx = width * 0.56, ry = height * 0.62,
 * alpha stops: 110/255 (0.0), 58/255 (0.42), 18/255 (0.76), 0 (1.0), 500ms ARGB interpolation.
 * Zero real-time blur.
 */
@Composable
fun AmbientGlowBackground(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val normalizedTarget = remember(accentColor) { normalizeAmbientGlowColor(accentColor) }
    val animatedColor by animateColorAsState(
        targetValue = normalizedTarget,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "ambient_glow_color",
    )

    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val matrix = remember { Matrix() }
    val shaderCache = remember {
        object {
            var width: Float = -1f
            var height: Float = -1f
            var rgb: Int = -1
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = GlassRootBlack)
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val rgb = animatedColor.toArgb() and 0x00FFFFFF
        if (shaderCache.width != w || shaderCache.height != h || shaderCache.rgb != rgb || paint.shader == null) {
            val cx = w * 0.48f
            val cy = h * 0.34f
            val rx = (w * 0.56f).coerceAtLeast(1f)
            val ry = (h * 0.62f).coerceAtLeast(1f)
            val colors = intArrayOf(
                (110 shl 24) or rgb,
                (58 shl 24) or rgb,
                (18 shl 24) or rgb,
                0x00000000 or rgb,
            )
            val stops = floatArrayOf(0f, 0.42f, 0.76f, 1f)
            val shader = RadialGradient(0f, 0f, 1f, colors, stops, Shader.TileMode.CLAMP)
            matrix.reset()
            matrix.setScale(rx, ry)
            matrix.postTranslate(cx, cy)
            shader.setLocalMatrix(matrix)
            paint.shader = shader
            shaderCache.width = w
            shaderCache.height = h
            shaderCache.rgb = rgb
        }

        drawContext.canvas.nativeCanvas.drawRect(0f, 0f, w, h, paint)
    }
}

/**
 * GPU-accelerated press (scale 0.95f) & hover (scale 1.03f) feedback modifier with elastic spring rebound.
 */
fun Modifier.glassInteractive(
    interactionSource: MutableInteractionSource,
    enableHoverScale: Boolean = true,
    hapticKind: LightHapticKind? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            hovered && enableHoverScale -> 1.03f
            else -> 1f
        },
        animationSpec = if (pressed) {
            spring(dampingRatio = 0.82f, stiffness = 900f)
        } else {
            glassTactileSpring()
        },
        label = "glass_touch_scale",
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .hoverable(interactionSource = interactionSource)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = {
                if (hapticKind != null) {
                    performLightHaptic(view, hapticKind)
                }
                onClick()
            },
        )
}

/**
 * Main section container (Glass Band): fill #14FFFFFF, border 1dp #22FFFFFF, radius 26dp.
 */
@Composable
fun GlassBand(
    modifier: Modifier = Modifier,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(GlassBandFill, BandShape)
            .border(1.dp, GlassBandBorder, BandShape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Opaque dark content card (Tiles & Cards): fill #FF1C1C22, border 1dp #22FFFFFF, radius 16dp.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    borderColor: Color = GlassCardBorder,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember(cornerRadius) {
        if (cornerRadius == 16.dp) CardDefaultShape else RoundedCornerShape(cornerRadius)
    }
    Box(
        modifier = modifier
            .background(GlassCardFill, shape)
            .border(1.dp, borderColor, shape),
        content = content,
    )
}

/**
 * Rounded 12dp icon badge with 18% accent fill + 45% accent stroke for rich interactive cards.
 */
@Composable
fun AccentIconBadge(
    icon: ImageVector,
    accent: Color,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .background(accent.copy(alpha = 0.18f), BadgeDefaultShape)
            .border(1.dp, accent.copy(alpha = 0.45f), BadgeDefaultShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accent,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Recessed metric mini-pill (#12FFFFFF) for dashboard / bus telemetry cards.
 */
@Composable
fun RecessedMetricPill(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0x8C141A26), Color(0x9E0B0E16)),
                ),
                BadgeDefaultShape,
            )
            .border(1.dp, Color(0x26FFFFFF), BadgeDefaultShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Circular vector-only glass icon button (48dp touch target, GPU rotation when spinning).
 */
@Composable
fun GlassCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highContrastOverlay: Boolean = false,
    tint: Color = TextPrimary,
    spinning: Boolean = false,
    isActive: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val fillColor = when {
        highContrastOverlay && pressed -> OverlayPillPressedFill
        highContrastOverlay -> OverlayPillFill
        isActive || pressed -> GlassPillActiveFill
        else -> GlassPillFill
    }
    val borderColor = when {
        highContrastOverlay && (pressed || hovered) -> OverlayPillPressedBorder
        highContrastOverlay -> OverlayPillBorder
        isActive || pressed || hovered -> GlassPillActiveBorder
        else -> GlassPillBorder
    }
    val borderWidth = if (pressed || isActive) 1.5.dp else 1.dp

    val rotation = if (spinning) {
        val transition = rememberInfiniteTransition(label = "icon_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_angle",
        )
        angle
    } else {
        0f
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = LightHapticKind.TAP_SOFT,
                onClick = onClick,
            )
            .background(fillColor, CircleShape)
            .border(borderWidth, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = rotation },
        )
    }
}

/**
 * Elastic Sliding Glass Pill Segmented Control with spring physics (stiffness = 380f, dampingRatio = 0.86f).
 */
@Composable
fun <T> SlidingGlassSegmentedControl(
    items: List<T>,
    selectedIndex: Int,
    labelProvider: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "segment",
) {
    if (items.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, items.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(PillShape)
            .background(GlassPillFill, PillShape)
            .border(1.dp, GlassPillBorder, PillShape)
            .padding(4.dp),
    ) {
        val density = LocalDensity.current
        val slotWidth = maxWidth / items.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val indicatorOffsetPx by animateFloatAsState(
            targetValue = slotWidthPx * clampedIndex,
            animationSpec = glassSpring(),
            label = "segment_indicator_x",
        )

        val primaryAccent = ToBusThemeTokens.primaryAccent
        // Sliding translucent glass indicator with vertical specular reflection + theme accent tint
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = indicatorOffsetPx }
                .width(slotWidth)
                .fillMaxHeight()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            primaryAccent.copy(alpha = 0.24f),
                            GlassSliderMid,
                            GlassSliderBottom,
                        ),
                    ),
                    shape = PillShape,
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            primaryAccent.copy(alpha = 0.62f),
                            Color.White.copy(alpha = 0.18f),
                            primaryAccent.copy(alpha = 0.34f),
                        ),
                    ),
                    shape = PillShape,
                ),
        )

        val view = LocalView.current
        Row(modifier = Modifier.fillMaxSize()) {
            items.forEachIndexed { idx, item ->
                val isSelected = idx == clampedIndex
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val labelScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.94f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = glassTactileSpring(),
                    label = "segment_label_scale",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("${tagPrefix}_$idx")
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            if (idx != clampedIndex) {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            }
                            onSelect(idx, item)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelProvider(item),
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        color = if (isSelected) TextPrimary else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .graphicsLayer {
                                scaleX = labelScale
                                scaleY = labelScale
                            },
                    )
                }
            }
        }
    }
}

/**
 * GPU-only Glass Progress Bar (3.5dp, radius 99dp, track #26FFFFFF, fill #E6FFFFFF via scaleX).
 */
@Composable
fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.5.dp)
            .background(Color(0x26FFFFFF), ProgressPillShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = clamped
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(Color(0xE6FFFFFF), ProgressPillShape),
        )
    }
}

/**
 * Hero Entrance animated title (translationX +10dp -> 0dp, alpha 0 -> 1 in 260ms).
 */
@Composable
fun HeroEntranceText(
    text: String,
    key: Any,
    style: TextStyle,
    color: Color = TextPrimary,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    val density = LocalDensity.current
    val startPx = with(density) { 10.dp.toPx() }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(key) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        )
    }

    Text(
        text = text,
        style = style,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.graphicsLayer {
            translationX = startPx * (1f - progress.value)
            alpha = progress.value
        },
    )
}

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
        isLightBasemap -> com.example.ui.theme.OverlayPillLightMapFill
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
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    var isDismissing by remember { mutableStateOf(false) }
    val entrance = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }

    val triggerAnimatedDismiss: () -> Unit = remember {
        {
            if (!isDismissing) {
                isDismissing = true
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
        val cardInteraction = remember { MutableInteractionSource() }

        LaunchedEffect(Unit) {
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

        val density = LocalDensity.current
        val slideOffsetPx = remember(density) { with(density) { 18.dp.toPx() } }
        // Use permanent system bars + cutout (excluding IME) so vertical margins remain strictly symmetric
        // and mathematically center the modal on physical screen height, while imePadding() lifts smoothly for keyboard.
        val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val symmetricVerticalInset = maxOf(
            barInsets.calculateTopPadding(),
            barInsets.calculateBottomPadding(),
        )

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
                ),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .padding(
                        top = symmetricVerticalInset + 16.dp,
                        bottom = symmetricVerticalInset + 16.dp,
                        start = 18.dp,
                        end = 18.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val cappedMaxHeight = (this.maxHeight * maxHeightFraction).coerceAtLeast(240.dp)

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
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = null,
                                onClick = {},
                            ),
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

/**
 * Elastic Liquid Glass Switch with spring thumb travel, translucent track refraction,
 * and specular white-glass orb (48dp minimum touch target, full Switch accessibility semantics).
 */
@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = ToBusThemeTokens.secondaryAccent,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "liquid_switch_thumb_x",
    )
    val thumbScaleX by animateFloatAsState(
        targetValue = if (pressed) 1.08f else 1f,
        animationSpec = glassTactileSpring(),
        label = "liquid_switch_thumb_scale_x",
    )
    val thumbScaleY by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = glassTactileSpring(),
        label = "liquid_switch_thumb_scale_y",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = glassTactileSpring(),
        label = "liquid_switch_dot_scale",
    )
    val trackTopColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.42f) else GlassPillFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_switch_track_top",
    )
    val trackBottomColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.24f) else GlassRowFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_switch_track_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (checked) accentColor.copy(alpha = 0.85f) else GlassRowBorder,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_switch_rim_bottom",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .background(
                    Brush.verticalGradient(listOf(trackTopColor, trackBottomColor)),
                    PillShape,
                )
                .border(
                    width = if (checked) 1.25.dp else 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (checked) 0.65f else 0.36f),
                            rimBottomColor,
                        ),
                    ),
                    shape = PillShape,
                )
                .padding(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .graphicsLayer {
                        scaleX = thumbScaleX
                        scaleY = thumbScaleY
                    }
                    .background(
                        if (checked) SwitchThumbCheckedBrush else SwitchThumbUncheckedBrush,
                        CircleShape,
                    )
                    .border(
                        width = 0.8.dp,
                        color = if (checked) Color.White else Color(0x66FFFFFF),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (dotScale > 0.05f) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer {
                                scaleX = dotScale
                                scaleY = dotScale
                                alpha = dotScale.coerceIn(0f, 1f)
                            }
                            .background(accentColor.copy(alpha = 0.72f), CircleShape),
                    )
                }
            }
        }
    }
}

private val GlassCheckboxShape = RoundedCornerShape(8.dp)

/**
 * Translucent Liquid Glass Checkbox matching [LiquidGlassSwitch] with vertical glass refraction,
 * specular white top rim, spring check reveal, and optional [indeterminate] dash state.
 */
@Composable
fun LiquidGlassCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    accentColor: Color = ToBusThemeTokens.secondaryAccent,
    indeterminate: Boolean = false,
) {
    val view = LocalView.current
    val isActive = checked || indeterminate
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val boxScale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = glassTactileSpring(),
        label = "liquid_checkbox_scale",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 540f),
        label = "liquid_checkbox_progress",
    )
    val fillTopColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.44f) else GlassPillFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_fill_top",
    )
    val fillBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.22f) else GlassRowFill,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_fill_bottom",
    )
    val rimBottomColor by animateColorAsState(
        targetValue = if (isActive) accentColor.copy(alpha = 0.88f) else GlassRowBorder,
        animationSpec = tween(durationMillis = 200),
        label = "liquid_checkbox_rim_bottom",
    )

    val interactiveModifier = if (onCheckedChange != null) {
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    performLightHaptic(
                        view,
                        if (next) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                    )
                    onCheckedChange(next)
                },
            )
    } else {
        modifier.size(24.dp)
    }

    Box(
        modifier = interactiveModifier,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = boxScale
                    scaleY = boxScale
                }
                .background(
                    Brush.verticalGradient(listOf(fillTopColor, fillBottomColor)),
                    GlassCheckboxShape,
                )
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isActive) 0.24f else 0.10f),
                            Color.Transparent,
                        ),
                    ),
                    GlassCheckboxShape,
                )
                .border(
                    width = if (isActive) 1.25.dp else 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (isActive) 0.72f else 0.36f),
                            rimBottomColor,
                        ),
                    ),
                    shape = GlassCheckboxShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checkProgress > 0.05f) {
                if (indeterminate && !checked) {
                    Box(
                        modifier = Modifier
                            .width(10.dp)
                            .height(2.2.dp)
                            .graphicsLayer {
                                alpha = checkProgress.coerceIn(0f, 1f)
                                scaleX = (0.6f + 0.4f * checkProgress).coerceIn(0f, 1.15f)
                            }
                            .background(Color.White, CircleShape),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(15.dp)
                            .graphicsLayer {
                                alpha = checkProgress.coerceIn(0f, 1f)
                                val s = (0.55f + 0.45f * checkProgress).coerceIn(0f, 1.18f)
                                scaleX = s
                                scaleY = s
                            },
                    )
                }
            }
        }
    }
}

private val ShimmerGradientColors = listOf(
    OverlayShimmerBase,
    OverlayShimmerHighlight,
    OverlayShimmerBase,
)

/**
 * Lightweight animated diagonal specular shimmer brush for loading widget previews.
 */
@Composable
fun rememberGlassShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "widget_glass_shimmer")
    val shift by transition.animateFloat(
        initialValue = -320f,
        targetValue = 960f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "widget_shimmer_shift",
    )
    return Brush.linearGradient(
        colors = ShimmerGradientColors,
        start = Offset(shift, shift * 0.45f),
        end = Offset(shift + 340f, shift * 0.45f + 220f),
    )
}

@Composable
fun GlassShimmerBox(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(14.dp),
    brush: Brush = rememberGlassShimmerBrush(),
) {
    Box(
        modifier = modifier
            .background(brush, shape)
            .border(1.dp, Color(0x18FFFFFF), shape),
    )
}

enum class LightHapticKind {
    /** Feather-light micro-impulse for tabs, direction filters, and secondary pills. */
    TAP_SOFT,
    /** Crisp single-impulse click when locking onto a bus/tram on the map or bottom pill. */
    SELECT_BUS,
    /** Discrete step tick when switching to another stop or scrolling arrivals. */
    SWITCH_STOP,
    /** Ascending confirmation pulse when enabling a switch, favorite star, or alert. */
    TOGGLE_ON,
    /** Soft release tick when disabling a switch or removing a favorite. */
    TOGGLE_OFF,
    /** Subtle lift impulse when blooming open a sheet, dialog, or Dynamic Island card. */
    SHEET_OPEN,
    /** Soft settle click when collapsing a popup or snapping a sheet closed. */
    SHEET_CLOSE,
    /** Distinct double-pulse feedback when an action reports unavailable GPS or an alert notice. */
    ALERT_NOTICE,
}

/**
 * Triggers a subtle, zero-permission hardware haptic primitive tailored for devices
 * with linear resonant actuators (HD haptics), while automatically respecting system settings.
 */
fun performLightHaptic(view: View, kind: LightHapticKind) {
    val constant = when (kind) {
        LightHapticKind.TAP_SOFT -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.SELECT_BUS -> HapticFeedbackConstants.CONTEXT_CLICK
        LightHapticKind.SWITCH_STOP -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.TOGGLE_ON -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            }
        }
        LightHapticKind.TOGGLE_OFF -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_END
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.SHEET_OPEN -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_START
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        }
        LightHapticKind.SHEET_CLOSE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.GESTURE_END
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        LightHapticKind.ALERT_NOTICE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
    }
    view.performHapticFeedback(constant)
}

