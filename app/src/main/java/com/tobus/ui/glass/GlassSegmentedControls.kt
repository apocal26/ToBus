// Dual-mode segmented controls (Liquid Glass sliding lens and Material Expressive connected button group) plus shared band shapes.
package com.tobus.ui.glass

import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveDefaultSpatial
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

internal val BandShape = RoundedCornerShape(26.dp)

internal val ExpressiveBandShape = RoundedCornerShape(32.dp)

/**
 * Segmented Control:
 * - LIQUID_GLASS: Elastic sliding translucent glass pill.
 * - MATERIAL_EXPRESSIVE: Signature M3 Expressive Connected Button Group where unselected items
 *   have snug inner corners (8dp) and the selected segment morphs into a full vibrant pill (24dp)
 *   with bouncy width expansion & spring physics!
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
    alwaysHapticOnTap: Boolean = false,
) {
    if (items.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, items.lastIndex)

    if (ToBusThemeTokens.isExpressive) {
        ExpressiveConnectedButtonGroup(
            items = items,
            selectedIndex = clampedIndex,
            labelProvider = labelProvider,
            onSelect = onSelect,
            modifier = modifier,
            tagPrefix = tagPrefix,
            height = height,
            alwaysHapticOnTap = alwaysHapticOnTap,
        )
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(PillShape)
            .background(LiquidGlassBrushes.TrackSurfaceBrush, PillShape)
            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, PillShape)
            .padding(4.dp),
    ) {
        val density = LocalDensity.current
        val isReducedMotion = LocalToBusReducedMotion.current
        val slotWidth = maxWidth / items.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val drop = rememberSlidingDrop(clampedIndex, items.size)
        val indicatorFillBrush = remember(accentColor) {
            Brush.verticalGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.28f),
                    GlassSliderMid,
                    GlassSliderBottom,
                ),
            )
        }
        val indicatorRimBrush = remember(accentColor) {
            liquidGlassTintedRimBrush(
                accent = accentColor,
                topWhiteAlpha = 0.64f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.42f,
            )
        }

        // Sliding translucent glass lens with vertical specular reflection + theme accent tint
        Box(
            modifier = Modifier
                .fillMaxSize()
                .slidingDrop(
                    state = drop,
                    fills = listOf(indicatorFillBrush, LiquidGlassBrushes.PillSpecularSheenBrush),
                    rim = indicatorRimBrush,
                    stepPx = slotWidthPx,
                ),
        )

        val view = LocalView.current
        Row(
            modifier = Modifier
                .fillMaxSize()
                .dragsTheDrop(drop, slotWidthPx) { onSelect(it, items[it]) },
        ) {
            items.forEachIndexed { idx, item ->
                val isSelected = idx == drop.shownIndex
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val labelScaleState = animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.95f
                        isSelected -> 1.03f
                        else -> 1f
                    },
                    animationSpec = if (isReducedMotion) snap() else LiquidGlassMotion.silkyFast(),
                    label = "segment_label_scale",
                )
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) TextPrimary else TextSubtitle,
                    animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(180),
                    label = "segment_label_color_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(PillShape)
                        .liquidGlassSpecularPress(
                            interactionSource = interactionSource,
                            tint = accentColor,
                            pressAlpha = 0.16f,
                            hoverAlpha = 0.06f,
                        )
                        .testTag("${tagPrefix}_$idx")
                        .selectable(
                            selected = idx == clampedIndex,
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (idx != clampedIndex || alwaysHapticOnTap) {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            }
                            onSelect(idx, item)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelProvider(item),
                        style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                        color = labelColor,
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

@Composable
private fun <T> ExpressiveConnectedButtonGroup(
    items: List<T>,
    selectedIndex: Int,
    labelProvider: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "segment",
    height: Dp = 48.dp,
    alwaysHapticOnTap: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val fontScale = LocalDensity.current.fontScale
    val effectiveHeight = (height + 2.dp).coerceAtLeast(50.dp)
    val outerRadius = effectiveHeight / 2f
    val innerRestingRadius = 6.dp
    val pressedInnerRadius = 4.dp

    // Here the drop is not drawn: the segment under the finger blooms in its place
    val drop = rememberSlidingDrop(selectedIndex, items.size)
    var widthPx by remember { mutableIntStateOf(0) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(effectiveHeight)
            .onSizeChanged { widthPx = it.width }
            .dragsTheDrop(drop, widthPx / items.size.toFloat()) { onSelect(it, items[it]) },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { idx, item ->
            val isSelected = idx == drop.shownIndex
            val isFirst = idx == 0
            val isLast = idx == items.lastIndex
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()

            // M3 Expressive connected shape morph: selected segment blooms into a full pill,
            // pressed segment squishes sharply, unselected segments nest tightly with 6dp inner corners!
            val startCorner by animateDpAsState(
                targetValue = when {
                    isSelected || isFirst -> outerRadius
                    pressed -> pressedInnerRadius
                    else -> innerRestingRadius
                },
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "exp_seg_start_corner_$idx",
            )
            val endCorner by animateDpAsState(
                targetValue = when {
                    isSelected || isLast -> outerRadius
                    pressed -> pressedInnerRadius
                    else -> innerRestingRadius
                },
                animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                label = "exp_seg_end_corner_$idx",
            )
            val segmentWeight by animateFloatAsState(
                targetValue = when {
                    isSelected && items.size <= 4 && !isReducedMotion && fontScale <= 1.15f -> 1.08f
                    else -> 1f
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultSpatial(),
                label = "exp_seg_weight_$idx",
            )
            val containerColor by animateColorAsState(
                targetValue = when {
                    isSelected -> cs.primary
                    pressed -> cs.primaryContainer
                    else -> cs.surfaceContainerLowest
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "exp_seg_fill_$idx",
            )
            val contentColor by animateColorAsState(
                targetValue = when {
                    isSelected -> cs.onPrimary
                    pressed -> cs.onPrimaryContainer
                    else -> cs.onSurfaceVariant
                },
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "exp_seg_content_$idx",
            )
            val shape = RoundedCornerShape(
                topStart = startCorner,
                bottomStart = startCorner,
                topEnd = endCorner,
                bottomEnd = endCorner,
            )

            Box(
                modifier = Modifier
                    .weight(segmentWeight)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(containerColor, shape)
                    .testTag("${tagPrefix}_$idx")
                    .selectable(
                        selected = idx == selectedIndex,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                    ) {
                        if (idx != selectedIndex || alwaysHapticOnTap) {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        }
                        onSelect(idx, item)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelProvider(item),
                    style = if (isSelected) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }
}
