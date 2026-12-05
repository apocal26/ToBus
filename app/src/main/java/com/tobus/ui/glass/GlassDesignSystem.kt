package com.tobus.ui.glass

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassBandFill
import com.tobus.ui.theme.GlassCardBorder
import com.tobus.ui.theme.GlassCardFill
import com.tobus.ui.theme.GlassPillActiveBorder
import com.tobus.ui.theme.GlassPillActiveFill
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRootBlack
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillPressedBorder
import com.tobus.ui.theme.OverlayPillPressedFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import androidx.compose.ui.platform.LocalView

/**
 * Exact spring physics spec: stiffness = 380f, dampingRatio = 0.86f.
 */
fun <T> glassSpring() = spring<T>(dampingRatio = 0.86f, stiffness = 380f)

/**
 * Adaptive reduced-motion profile: enabled ONLY on low-RAM devices (`ActivityManager.isLowRamDevice`)
 * or when system animations are explicitly disabled (`ANIMATOR_DURATION_SCALE == 0f`).
 * On normal/mid/high-end devices this stays `false` with zero visual degradation.
 */
val LocalToBusReducedMotion = staticCompositionLocalOf { false }

/**
 * Snappy, ultra-responsive tactile spring for press/release and micro-interactions.
 * Purely drives GPU graphicsLayer transforms (scale/translation/rotation) for zero layout cost.
 */
fun <T> glassTactileSpring() = spring<T>(dampingRatio = 0.64f, stiffness = 680f)

private val BandShape = RoundedCornerShape(26.dp)
private val CardDefaultShape = RoundedCornerShape(16.dp)
private val BadgeDefaultShape = RoundedCornerShape(12.dp)
internal val PillShape = RoundedCornerShape(999.dp)
private val ProgressPillShape = RoundedCornerShape(99.dp)

private val SliderGlassBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val SliderGlassRimBrush = liquidGlassRimBrush(
    topAlpha = 0.48f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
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
 * Circular vector-only glass icon button with a full 48dp touch target and a calm,
 * standardized 30dp frosted visual disc matching the bus/stop inspector close buttons.
 */
@Composable
fun GlassCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highContrastOverlay: Boolean = false,
    tint: Color = TextSubtitle.copy(alpha = 0.88f),
    iconSize: androidx.compose.ui.unit.Dp = 16.dp,
    visualSize: androidx.compose.ui.unit.Dp = 30.dp,
    spinning: Boolean = false,
    isActive: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val fillColor = when {
        highContrastOverlay && pressed -> OverlayPillPressedFill
        highContrastOverlay -> OverlayPillFill
        isActive || pressed -> Color(0x26FFFFFF)
        else -> Color(0x14FFFFFF)
    }
    val borderColor = when {
        highContrastOverlay && (pressed || hovered) -> OverlayPillPressedBorder
        highContrastOverlay -> OverlayPillBorder
        isActive || pressed || hovered -> Color(0x38FFFFFF)
        else -> Color(0x1EFFFFFF)
    }
    val borderWidth = if (pressed || isActive) 1.dp else 0.75.dp

    val isReducedMotion = LocalToBusReducedMotion.current
    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "icon_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "spin_angle",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = LightHapticKind.TAP_SOFT,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(visualSize)
                .background(fillColor, CircleShape)
                .border(borderWidth, borderColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotationState?.value ?: 0f },
            )
        }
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
    accentColor: Color = ToBusThemeTokens.primaryAccent,
    height: Dp = 48.dp,
) {
    if (items.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, items.lastIndex)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(PillShape)
            .background(GlassPillFill, PillShape)
            .border(1.dp, GlassPillBorder, PillShape)
            .padding(4.dp),
    ) {
        val density = LocalDensity.current
        val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val isReducedMotion = LocalToBusReducedMotion.current
        val slotWidth = maxWidth / items.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val indicatorOffsetState = animateFloatAsState(
            targetValue = slotWidthPx * clampedIndex,
            animationSpec = if (isReducedMotion) snap() else glassSpring(),
            label = "segment_indicator_x",
        )

        // Sliding translucent glass indicator with vertical specular reflection + theme accent tint
        Box(
            modifier = Modifier
                .graphicsLayer {
                    val x = indicatorOffsetState.value
                    translationX = if (isRtl) -x else x
                }
                .width(slotWidth)
                .fillMaxHeight()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.24f),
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
                            accentColor.copy(alpha = 0.62f),
                            Color.White.copy(alpha = 0.18f),
                            accentColor.copy(alpha = 0.34f),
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
                val labelScaleState = animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.94f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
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
                                val s = labelScaleState.value
                                scaleX = s
                                scaleY = s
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
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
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
                    transformOrigin = TransformOrigin(if (isRtl) 1f else 0f, 0.5f)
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
    val isReducedMotion = LocalToBusReducedMotion.current
    val startPx = with(density) { 10.dp.toPx() }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(key, isReducedMotion) {
        if (isReducedMotion) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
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
