package com.tobus.ui.linepicker

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.dragsTheDrop
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.rememberSlidingDrop
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.glass.slidingDrop
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.GlassSliderTop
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
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else RawInactiveTileFill

private val RegularTileBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f) else RawRegularTileBorder

private val InactiveTileBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f) else RawInactiveTileBorder

internal val PickerSliderBrush = Brush.verticalGradient(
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
    val colorScheme = MaterialTheme.colorScheme
    val tabs = PickerTab.entries
    val selectedIdx = tabs.indexOf(selected).coerceAtLeast(0)
    val selectedTabAccent = if (selected == PickerTab.LINES) {
        ToBusThemeTokens.primaryAccent
    } else {
        ToBusThemeTokens.secondaryAccent
    }
    val glassSliderRim = remember(selectedTabAccent) {
        liquidGlassTintedRimBrush(
            accent = selectedTabAccent,
            topWhiteAlpha = 0.62f,
            midAccentAlpha = 0.28f,
            bottomAccentAlpha = 0.44f,
        )
    }
    Surface(
        modifier = modifier.height(if (isExpressive) 52.dp else 48.dp),
        shape = PillShape,
        color = if (isExpressive) colorScheme.primaryContainer else RegularTileFill,
        border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val slotW = maxWidth / tabs.size
            val slotWPx = with(androidx.compose.ui.platform.LocalDensity.current) { slotW.toPx() }
            val drop = rememberSlidingDrop(selectedIdx, tabs.size)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .slidingDrop(
                        state = drop,
                        fills = if (isExpressive) {
                            listOf(SolidColor(colorScheme.primary))
                        } else {
                            listOf(PickerSliderBrush, LiquidGlassBrushes.PillSpecularSheenBrush)
                        },
                        rim = if (isExpressive) null else glassSliderRim,
                        rimWidth = 1.1.dp,
                        stepPx = slotWPx,
                        isLiquid = !isExpressive,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .dragsTheDrop(drop, slotWPx) { onSelect(tabs[it]) },
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isSelected = index == drop.shownIndex
                    val interaction = remember { MutableInteractionSource() }
                    val tabGlassAccent = if (tab == PickerTab.LINES) {
                        ToBusThemeTokens.primaryAccent
                    } else {
                        ToBusThemeTokens.secondaryAccent
                    }
                    val activeTint = if (isExpressive) {
                        colorScheme.onPrimary
                    } else {
                        tabGlassAccent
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
                            .selectedForAccessibility(tab == selected)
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
                            tint = if (isExpressive) {
                                if (isSelected) activeTint else inactiveTint
                            } else if (isSelected) {
                                tabGlassAccent
                            } else {
                                TextSubtitle
                            },
                            modifier = Modifier.size(if (isExpressive) 18.dp else 16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isExpressive) {
                                if (isSelected) activeTint else inactiveTint
                            } else if (isSelected) {
                                TextPrimary
                            } else {
                                TextSubtitle
                            },
                        )
                    }
                }
            }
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
    val reorderBarRim = remember(primaryAccent) {
        liquidGlassTintedRimBrush(
            accent = primaryAccent,
            topWhiteAlpha = 0.52f,
            midAccentAlpha = 0.28f,
            bottomAccentAlpha = 0.44f,
        )
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = if (isExpressive) colorScheme.primaryContainer else primaryAccent.copy(alpha = 0.12f),
                shape = barShape,
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.CardTopSheenBrush, barShape)
                        .border(1.dp, reorderBarRim, barShape)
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
                text = lineDisplayName(lineCode),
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
            contentDescription = tr("Sposta linea ${lineDisplayName(lineCode)} prima", "Move line ${lineDisplayName(lineCode)} earlier"),
            enabled = canMoveLeft,
            onClick = onMoveLeft,
            modifier = Modifier.testTag("move_favorite_left_button"),
        )
        ReorderStepCircleButton(
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = tr("Sposta linea ${lineDisplayName(lineCode)} dopo", "Move line ${lineDisplayName(lineCode)} later"),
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
    val bgBorder = if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f) else InactiveTileBorder
    val badgeBg = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0x14FFFFFF)
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "inactive_lines_chevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.ROW),
                role = Role.Button,
                onClick = onToggle,
            )
            .drawBehind {
                val r = (if (isExpressive) 22.dp else 14.dp).toPx()
                val cr = CornerRadius(r, r)
                drawRoundRect(color = bgFill, cornerRadius = cr)
                drawRoundRect(color = bgBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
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
                "Non dipende dall'app: i dati GTT con il numero di bus per linea non sono disponibili al momento (di solito si risolve in pochi minuti). Puoi comunque aprire una linea per controllare eventuali bus visibili e gli orari alle fermate.",
                "Not an app issue: GTT line vehicle counts are temporarily unavailable (usually recovers within a few minutes). You can still open any line to check visible buses and stop arrival times.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = if (isExpressive) colorScheme.onSecondaryContainer else TextSubtitle,
            modifier = Modifier.weight(1f),
        )
    }
}
