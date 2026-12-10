package com.tobus.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import com.tobus.data.model.isTurinTramLine
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.LineSummary
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.liquidGlassRimBrush
import androidx.compose.runtime.ReadOnlyComposable
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

internal val PillShape = RoundedCornerShape(999.dp)
private val LineTileShape = RoundedCornerShape(14.dp)
private val RawRegularTileFill = Color(0xFF171C28)
private val RawRegularTileSelectedFill = Color(0xFF23293A)
private val RawInactiveTileFill = Color(0xFF121620)
private val RawRegularTileBorder = Color(0x22FFFFFF)
private val RawInactiveTileBorder = Color(0x16FFFFFF)

internal val RegularTileFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else RawRegularTileFill

internal val RegularTileSelectedFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.primaryContainer else RawRegularTileSelectedFill

private val InactiveTileFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerLow else RawInactiveTileFill

private val RegularTileBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f) else RawRegularTileBorder

private val InactiveTileBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f) else RawInactiveTileBorder

private val PickerSliderBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val PickerSliderRimBrush = liquidGlassRimBrush(
    topAlpha = 0.46f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
)

internal enum class PickerTab {
    LINES,
    STOPS,
    ;

    val label: String
        get() = when (this) {
            LINES -> tr("Linee", "Lines")
            STOPS -> tr("Fermate", "Stops")
        }
}

@androidx.compose.runtime.Immutable
internal data class LineRowItems(
    val key: String,
    val items: List<LineSummary>,
)

internal fun buildSharedStarPath(boxSizePx: Float, outerR: Float): Path {
    val cx = boxSizePx * 0.5f
    val cy = boxSizePx * 0.5f
    val innerR = outerR * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angleRad = Math.toRadians(-90.0 + i * 36.0)
        val x = cx + (r * kotlin.math.cos(angleRad)).toFloat()
        val y = cy + (r * kotlin.math.sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

@Composable
internal fun PickerSegmentedToggle(
    selected: PickerTab,
    onSelect: (PickerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val tabs = PickerTab.entries
    val selectedIdx = tabs.indexOf(selected).coerceAtLeast(0)
    Surface(
        modifier = modifier.height(if (isExpressive) 52.dp else 48.dp),
        shape = PillShape,
        color = if (isExpressive) colorScheme.primaryContainer else RegularTileFill,
        border = if (isExpressive) null else BorderStroke(1.dp, RegularTileBorder),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val slotW = maxWidth / tabs.size
            val indicatorX by animateDpAsState(
                targetValue = slotW * selectedIdx,
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> ExpressiveMotion.fastSpatial()
                    else -> glassSpring()
                },
                label = "picker_tab_slider_x",
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorX)
                    .width(slotW)
                    .fillMaxHeight()
                    .then(
                        if (isExpressive) {
                            Modifier.background(
                                color = colorScheme.primary,
                                shape = PillShape,
                            )
                        } else {
                            Modifier
                                .background(
                                    brush = PickerSliderBrush,
                                    shape = PillShape,
                                )
                                .border(
                                    width = 1.dp,
                                    brush = PickerSliderRimBrush,
                                    shape = PillShape,
                                )
                        },
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val isSelected = tab == selected
                    val interaction = remember { MutableInteractionSource() }
                    val activeTint = if (isExpressive) {
                        colorScheme.onPrimary
                    } else {
                        if (tab == PickerTab.LINES) ToBusThemeTokens.primaryAccent else ToBusThemeTokens.secondaryAccent
                    }
                    val inactiveTint = if (isExpressive) {
                        colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                    } else {
                        TextSubtitle
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .glassInteractive(
                                interactionSource = interaction,
                                hapticKind = if (!isSelected) LightHapticKind.TAP_SOFT else null,
                            ) { onSelect(tab) }
                            .testTag("picker_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (tab == PickerTab.LINES) {
                                ToBusIcons.DirectionsBus
                            } else {
                                Icons.Rounded.Place
                            },
                            contentDescription = null,
                            tint = if (isSelected) activeTint else inactiveTint,
                            modifier = Modifier.size(if (isExpressive) 18.dp else 16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) {
                                if (isExpressive) activeTint else TextPrimary
                            } else {
                                inactiveTint
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LineSectionHeader(
    title: String,
    count: Int,
    isFavoriteHeader: Boolean,
    trailingHint: String? = null,
    isReorderMode: Boolean = false,
    onDoneReorder: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (isExpressive) 4.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isFavoriteHeader) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = if (isExpressive) colorScheme.tertiary else primaryAccent,
                modifier = Modifier.size(if (isExpressive) 17.dp else 15.dp),
            )
        }
        Text(
            text = title,
            style = if (isExpressive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
            color = when {
                isExpressive && isFavoriteHeader -> colorScheme.onSurface
                isExpressive -> colorScheme.onSurfaceVariant
                isFavoriteHeader -> primaryAccent
                else -> TextSubtitle
            },
        )
        Box(
            modifier = Modifier
                .background(
                    color = when {
                        isExpressive && isFavoriteHeader -> colorScheme.tertiaryContainer
                        isExpressive -> colorScheme.surfaceContainerHighest
                        isFavoriteHeader -> primaryAccent.copy(alpha = 0.14f)
                        else -> Color(0x18FFFFFF)
                    },
                    shape = PillShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 0.8.dp,
                            color = if (isFavoriteHeader) primaryAccent.copy(alpha = 0.55f) else RegularTileBorder,
                            shape = PillShape,
                        )
                    },
                )
                .padding(horizontal = if (isExpressive) 9.dp else 7.dp, vertical = if (isExpressive) 2.dp else 1.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    isExpressive && isFavoriteHeader -> colorScheme.onTertiaryContainer
                    isExpressive -> colorScheme.onSurfaceVariant
                    isFavoriteHeader -> primaryAccent
                    else -> TextSubtitle
                },
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (isReorderMode && onDoneReorder != null) {
            val doneInteraction = remember { MutableInteractionSource() }
            val doneBg = if (isExpressive) colorScheme.primary else primaryAccent
            val doneFg = if (isExpressive) colorScheme.onPrimary else onPrimaryAccent
            Row(
                modifier = Modifier
                    .glassInteractive(doneInteraction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onDoneReorder)
                    .background(doneBg, PillShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("done_reorder_favorites_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = doneFg,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = tr("Fine", "Done"),
                    style = MaterialTheme.typography.labelSmall,
                    color = doneFg,
                )
            }
        } else if (!trailingHint.isNullOrBlank()) {
            Text(
                text = trailingHint,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary.copy(alpha = 0.80f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun FavoriteLineReorderBar(
    lineCode: String,
    currentIndex: Int,
    totalCount: Int,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val canMoveLeft = currentIndex > 0
    val canMoveRight = currentIndex in 0 until (totalCount - 1)
    val barShape = if (isExpressive) RoundedCornerShape(22.dp) else LineTileShape
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = if (isExpressive) colorScheme.primaryContainer else primaryAccent.copy(alpha = 0.10f),
                shape = barShape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(1.dp, primaryAccent.copy(alpha = 0.36f), barShape)
                },
            )
            .padding(start = 12.dp, end = 4.dp, top = if (isExpressive) 4.dp else 2.dp, bottom = if (isExpressive) 4.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .background(if (isExpressive) colorScheme.primary else primaryAccent, PillShape)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = lineCode,
                style = MaterialTheme.typography.labelMedium,
                color = if (isExpressive) colorScheme.onPrimary else onPrimaryAccent,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr(
                    "Posizione ${currentIndex + 1} di $totalCount",
                    "Position ${currentIndex + 1} of $totalCount",
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (isExpressive) colorScheme.onPrimaryContainer else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = tr("Tocca un'altra linea o usa le frecce", "Tap another line or use arrows"),
                style = MaterialTheme.typography.labelSmall,
                color = if (isExpressive) colorScheme.onPrimaryContainer.copy(alpha = 0.78f) else TextSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ReorderStepCircleButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
            contentDescription = tr("Sposta linea $lineCode prima", "Move line $lineCode earlier"),
            enabled = canMoveLeft,
            onClick = onMoveLeft,
            modifier = Modifier.testTag("move_favorite_left_button"),
        )
        ReorderStepCircleButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = tr("Sposta linea $lineCode dopo", "Move line $lineCode later"),
            enabled = canMoveRight,
            onClick = onMoveRight,
            modifier = Modifier.testTag("move_favorite_right_button"),
        )
    }
}

@Composable
private fun ReorderStepCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val activeModifier = if (enabled) {
        Modifier.glassInteractive(
            interactionSource = interactionSource,
            hapticKind = LightHapticKind.SWITCH_STOP,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(48.dp)
            .then(activeModifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (isExpressive) 34.dp else 30.dp)
                .background(
                    color = if (isExpressive) {
                        if (enabled) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
                    } else {
                        if (enabled) Color(0x1EFFFFFF) else Color(0x0AFFFFFF)
                    },
                    shape = CircleShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = 0.75.dp,
                            color = if (enabled) Color(0x30FFFFFF) else Color(0x12FFFFFF),
                            shape = CircleShape,
                        )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isExpressive) {
                    if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                } else {
                    if (enabled) TextPrimary else TextTertiary.copy(alpha = 0.45f)
                },
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun InactiveLinesSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val bgFill = InactiveTileFill
    val bgBorder = InactiveTileBorder
    val badgeBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0x14FFFFFF)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> glassTactileSpring()
        },
        label = "inactive_lines_chevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .drawBehind {
                val r = (if (isExpressive) 22.dp else 14.dp).toPx()
                val cr = CornerRadius(r, r)
                drawRoundRect(color = bgFill, cornerRadius = cr)
                if (!isExpressive) {
                    drawRoundRect(color = bgBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
                }
            }
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tr("Linee senza mezzi ora", "Lines with no vehicles now"),
            style = MaterialTheme.typography.labelLarge,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .background(badgeBg, PillShape)
                .then(
                    if (isExpressive) Modifier else Modifier.border(0.8.dp, bgBorder, PillShape),
                )
                .padding(horizontal = 9.dp, vertical = 2.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )
        }
        Text(
            text = if (expanded) tr("Nascondi", "Hide") else tr("Mostra", "Show"),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (expanded) tr("Nascondi linee senza mezzi", "Hide inactive lines") else tr("Mostra linee senza mezzi", "Show inactive lines"),
            tint = TextSubtitle,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
    }
}

@Composable
internal fun UpstreamGlobalCountsNoticeBanner(
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val bannerShape = if (isExpressive) RoundedCornerShape(22.dp) else LineTileShape
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = if (isExpressive) colorScheme.secondaryContainer else RegularTileFill,
                shape = bannerShape,
            )
            .then(
                if (isExpressive) Modifier else Modifier.border(1.dp, RegularTileBorder, bannerShape),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = if (isExpressive) colorScheme.onSecondaryContainer else TextSubtitle,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = tr(
                "Conteggi linee non disponibili dai server GTT in questo momento. Tocca una linea per vedere i mezzi live su mappa.",
                "Line vehicle counts are temporarily unavailable from GTT servers. Tap any line to view live vehicles on the map.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (isExpressive) colorScheme.onSecondaryContainer else TextSubtitle,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun LineTileRow(
    row: LineRowItems,
    columnCount: Int,
    selectedLine: String,
    isFavoriteRow: Boolean,
    isInactiveRow: Boolean,
    isGlobalCountsUnavailable: Boolean = false,
    isReorderMode: Boolean = false,
    reorderingLineCode: String? = null,
    favoriteOrderMap: Map<String, Int> = emptyMap(),
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressFavorite: ((String) -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val items = row.items
        for (idx in 0 until columnCount) {
            val item = items.getOrNull(idx)
            if (item != null) {
                val isSelected = item.lineCode.equals(selectedLine, ignoreCase = true)
                val isBeingReordered = isFavoriteRow &&
                    isReorderMode &&
                    reorderingLineCode != null &&
                    item.lineCode.equals(reorderingLineCode, ignoreCase = true)
                val orderNumber = if (isFavoriteRow && isReorderMode) {
                    favoriteOrderMap[item.lineCode.uppercase()]?.plus(1)
                } else {
                    null
                }
                GlassLineTile(
                    summary = item,
                    isSelected = isSelected,
                    isFavorite = isFavoriteRow,
                    highlightedFavorite = isFavoriteRow,
                    isInactive = isInactiveRow,
                    isGlobalCountsUnavailable = isGlobalCountsUnavailable,
                    isReorderMode = isFavoriteRow && isReorderMode,
                    isBeingReordered = isBeingReordered,
                    reorderPositionNumber = orderNumber,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    onToggleFavorite = onToggleFavorite,
                    onSelectLine = onSelectLine,
                    onLongPressFavorite = if (isFavoriteRow) onLongPressFavorite else null,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Ultra-lightweight line tile engineered for locked 90/120fps first-pass scrolling:
 * - Zero `.clip()` hardware outline masks.
 * - Zero `Icon` / `VectorPainter` allocations (shared pre-built star Path & live status dot rendered directly via Canvas).
 * - Zero `MutableInteractionSource` or Material Ripple allocations during flings.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassLineTile(
    summary: LineSummary,
    isSelected: Boolean,
    isFavorite: Boolean,
    highlightedFavorite: Boolean,
    isInactive: Boolean,
    isGlobalCountsUnavailable: Boolean,
    isReorderMode: Boolean,
    isBeingReordered: Boolean,
    reorderPositionNumber: Int?,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggleFavorite: (String) -> Unit,
    onSelectLine: (String) -> Unit,
    onLongPressFavorite: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isNonLiveLine = GtfsRtProtobufParser.isNonLiveTrackedLine(summary.lineCode) &&
        summary.activeVehicleCount == 0
    val isTramLine = isTurinTramLine(summary.lineCode)
    val countLabel = when {
        isNonLiveLine -> tr("Orari stimati", "Scheduled")
        summary.activeVehicleCount == 0 && isGlobalCountsUnavailable -> tr("N/D · MaTO", "N/A · MaTO")
        isTramLine && summary.activeVehicleCount == 0 -> tr("0 tram", "0 trams")
        isTramLine && summary.activeVehicleCount == 1 -> tr("1 tram", "1 tram")
        isTramLine -> "${summary.activeVehicleCount} ${tr("tram", "trams")}"
        summary.activeVehicleCount == 0 -> tr("0 mezzi", "0 buses")
        summary.activeVehicleCount == 1 -> tr("1 mezzo", "1 bus")
        else -> "${summary.activeVehicleCount} ${tr("mezzi", "buses")}"
    }
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val fillColor = if (isExpressive) {
        when {
            isBeingReordered || isSelected -> colorScheme.primary
            isReorderMode -> colorScheme.secondaryContainer
            highlightedFavorite -> colorScheme.tertiaryContainer
            isInactive -> colorScheme.surfaceContainerLow
            else -> colorScheme.surfaceContainerHigh
        }
    } else {
        when {
            isBeingReordered -> primaryAccent.copy(alpha = 0.28f)
            isReorderMode -> primaryAccent.copy(alpha = 0.08f)
            highlightedFavorite && isSelected -> primaryAccent.copy(alpha = 0.22f)
            highlightedFavorite -> primaryAccent.copy(alpha = 0.12f)
            isSelected -> RegularTileSelectedFill
            isInactive -> InactiveTileFill
            else -> RegularTileFill
        }
    }
    val drawExpressiveStroke = isExpressive && isBeingReordered
    val borderColor = if (isExpressive) {
        if (isBeingReordered) colorScheme.onPrimary.copy(alpha = 0.75f) else Color.Transparent
    } else {
        when {
            isBeingReordered -> primaryAccent
            isReorderMode -> primaryAccent.copy(alpha = 0.34f)
            isSelected -> primaryAccent.copy(alpha = 0.72f)
            highlightedFavorite -> primaryAccent.copy(alpha = 0.55f)
            isInactive -> InactiveTileBorder
            else -> RegularTileBorder
        }
    }
    val borderWidthDp = when {
        isBeingReordered -> 2.dp
        isSelected || highlightedFavorite -> 1.2.dp
        else -> 1.dp
    }
    val isBoldPrimaryExpressive = isExpressive && (isSelected || isBeingReordered)
    val dotColor = when {
        isBoldPrimaryExpressive && summary.activeVehicleCount > 0 -> colorScheme.onPrimary
        isBoldPrimaryExpressive -> colorScheme.onPrimary.copy(alpha = 0.65f)
        summary.activeVehicleCount > 0 -> ToBusThemeTokens.liveEmerald
        isNonLiveLine -> secondaryAccent
        else -> TextTertiary
    }
    val titleText = if (isSelected && !isReorderMode) "${summary.lineCode} ✓" else summary.lineCode
    val titleColor = if (isExpressive) {
        when {
            isBeingReordered || isSelected -> colorScheme.onPrimary
            isReorderMode -> colorScheme.onSecondaryContainer
            highlightedFavorite -> colorScheme.onTertiaryContainer
            isInactive -> TextBody
            else -> colorScheme.onSurface
        }
    } else {
        when {
            isBeingReordered || isSelected || highlightedFavorite -> primaryAccent
            isInactive -> TextBody
            else -> TextPrimary
        }
    }
    val starIdleColor = when {
        isBoldPrimaryExpressive -> colorScheme.onPrimary.copy(alpha = 0.68f)
        isExpressive && highlightedFavorite -> colorScheme.onTertiaryContainer.copy(alpha = 0.68f)
        isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
        else -> TextTertiary
    }
    val starActiveColor = when {
        isBoldPrimaryExpressive -> colorScheme.onPrimary
        isExpressive && highlightedFavorite -> colorScheme.onTertiaryContainer
        else -> primaryAccent
    }
    val starContentDesc = if (isFavorite) {
        tr("Rimuovi linea ${summary.lineCode} dalle preferite", "Remove line ${summary.lineCode} from favorites")
    } else {
        tr("Aggiungi linea ${summary.lineCode} alle preferite", "Add line ${summary.lineCode} to favorites")
    }
    val isReducedMotion = LocalToBusReducedMotion.current
    val reorderScale by animateFloatAsState(
        targetValue = if (isBeingReordered) 1.045f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> glassTactileSpring()
        },
        label = "favorite_tile_reorder_scale_${summary.lineCode}",
    )
    val tileCornerDp = if (isExpressive) {
        if (isSelected || isBeingReordered) 24.dp else 20.dp
    } else {
        14.dp
    }
    val tileInteractionModifier = if (onLongPressFavorite != null) {
        Modifier.combinedClickable(
            interactionSource = null,
            indication = null,
            role = Role.Button,
            onClick = {
                if (isReorderMode) {
                    onLongPressFavorite(summary.lineCode)
                } else {
                    onSelectLine(summary.lineCode)
                }
            },
            onLongClick = { onLongPressFavorite(summary.lineCode) },
        )
    } else {
        Modifier.clickable(
            interactionSource = null,
            indication = null,
            role = Role.Button,
            onClick = { onSelectLine(summary.lineCode) },
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = if (isExpressive) 82.dp else 74.dp)
            .graphicsLayer {
                scaleX = reorderScale
                scaleY = reorderScale
                alpha = if (isReorderMode && !isBeingReordered) 0.76f else 1f
            }
            .drawWithCache {
                val radiusPx = tileCornerDp.toPx()
                val corner = CornerRadius(radiusPx, radiusPx)
                val stroke = Stroke(width = borderWidthDp.toPx())
                onDrawBehind {
                    drawRoundRect(color = fillColor, cornerRadius = corner)
                    if (!isExpressive || drawExpressiveStroke) {
                        drawRoundRect(color = borderColor, cornerRadius = corner, style = stroke)
                    }
                }
            }
            .then(tileInteractionModifier)
            .testTag("line_tile_${summary.lineCode}"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                color = titleColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    isBoldPrimaryExpressive -> colorScheme.onPrimary.copy(alpha = 0.86f)
                    isExpressive && isReorderMode -> colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                    isExpressive && highlightedFavorite -> colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
                    summary.activeVehicleCount > 0 -> TextSubtitle
                    else -> TextTertiary
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .drawBehind {
                        drawCircle(
                            color = dotColor,
                            radius = 3.dp.toPx(),
                            center = Offset(3.dp.toPx(), size.height * 0.5f),
                        )
                    }
                    .padding(start = 10.dp),
            )
        }

        if (isReorderMode && reorderPositionNumber != null) {
            // During reorder mode, replace the star toggle with a calm ordinal badge so users
            // can see exact order at a glance and never accidentally unfavorite a line.
            val badgeBg = when {
                isExpressive && isBeingReordered -> colorScheme.primaryContainer
                isExpressive -> colorScheme.surfaceContainerHighest
                isBeingReordered -> primaryAccent
                else -> Color(0x22FFFFFF)
            }
            val badgeFg = when {
                isExpressive && isBeingReordered -> colorScheme.onPrimaryContainer
                isExpressive -> colorScheme.onSurfaceVariant
                isBeingReordered -> ToBusThemeTokens.onPrimaryAccent
                else -> TextSubtitle
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .background(
                        color = badgeBg,
                        shape = PillShape,
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
                    .testTag("favorite_order_badge_${summary.lineCode}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = reorderPositionNumber.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeFg,
                )
            }
        } else {
            // Top-right favorite star toggle — crisp 32dp corner hit target matching sharedStarPath
            // so it never overlaps the centered line number or steals line-selection taps.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .semantics { contentDescription = starContentDesc }
                    .drawBehind {
                        if (isFavorite) {
                            drawPath(path = starPath, color = starActiveColor)
                        } else {
                            drawPath(path = starPath, color = starIdleColor, style = starOutlineStroke)
                        }
                    }
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = { onToggleFavorite(summary.lineCode) },
                    )
                    .testTag("favorite_line_toggle_${summary.lineCode}"),
            )
        }
    }
}
