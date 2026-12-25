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
import com.tobus.data.model.lineDisplayName
import com.tobus.ui.glass.PressScale
import com.tobus.ui.glass.pressSquish
import com.tobus.ui.glass.selectedForAccessibility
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
import androidx.compose.ui.graphics.drawscope.translate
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.clip
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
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
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else RawInactiveTileFill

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
    val countLabels: List<String>? = null,
    val isNonLiveFlags: List<Boolean>? = null,
)

internal fun formatLineTileCountLabel(
    summary: LineSummary,
    isNonLiveLine: Boolean,
    isGlobalCountsUnavailable: Boolean,
    areCountsUnknown: Boolean = false,
): String {
    val isTramLine = isTurinTramLine(summary.lineCode)
    return when {
        isNonLiveLine -> tr("Orari stimati", "Scheduled")
        summary.activeVehicleCount == 0 && isGlobalCountsUnavailable -> tr("N/D · MaTO", "N/A · MaTO")
        summary.activeVehicleCount == 0 && areCountsUnknown -> tr("N/D", "N/A")
        isTramLine && summary.activeVehicleCount == 0 -> tr("0 tram", "0 trams")
        isTramLine && summary.activeVehicleCount == 1 -> tr("1 tram", "1 tram")
        isTramLine -> "${summary.activeVehicleCount} ${tr("tram", "trams")}"
        summary.activeVehicleCount == 0 -> tr("0 mezzi", "0 buses")
        summary.activeVehicleCount == 1 -> tr("1 mezzo", "1 bus")
        else -> "${summary.activeVehicleCount} ${tr("mezzi", "buses")}"
    }
}

/**
 * Shared immutable style, brush, typography, and pixel-metric cache hoisted ONCE above the
 * Lines LazyColumn so individual tiles perform zero CompositionLocal reads and zero Brush
 * or Stroke allocations during 90/120Hz flings (especially critical on 7-column tablets).
 */
@androidx.compose.runtime.Immutable
internal class LineTileStyleCache(
    val isExpressive: Boolean,
    val isReducedMotion: Boolean,
    val titleStyle: androidx.compose.ui.text.TextStyle,
    val countStyle: androidx.compose.ui.text.TextStyle,
    val minHeightDp: androidx.compose.ui.unit.Dp,
    val regularCornerRadius: CornerRadius,
    val selectedCornerRadius: CornerRadius,
    val strokeRegular: Stroke,
    val strokeHighlighted: Stroke,
    val strokeReordering: Stroke,
    val dotRadiusPx: Float,
    val dotCenterXPx: Float,
    // Fill colors
    val fillRegular: Color,
    val fillSelected: Color,
    val fillFavorite: Color,
    val fillFavoriteSelected: Color,
    val fillInactive: Color,
    val fillReorder: Color,
    val fillReordering: Color,
    // Expressive reordering & inactive borders
    val expressiveReorderingBorder: Color,
    val expressiveInactiveBorder: Color,
    // Pre-allocated Liquid Glass sheen & rim brushes (null in Expressive)
    val glassSheenRegular: Brush?,
    val glassSheenFavorite: Brush?,
    val glassSheenSelected: Brush?,
    val glassSheenInactive: Brush?,
    val glassRimRegular: Brush?,
    val glassRimFavorite: Brush?,
    val glassRimSelected: Brush?,
    val glassRimInactive: Brush?,
    val glassRimReorder: Brush?,
    val glassRimReordering: Brush?,
    // Title colors
    val titleRegular: Color,
    val titleSelected: Color,
    val titleFavorite: Color,
    val titleInactive: Color,
    val titleReorder: Color,
    val titleReordering: Color,
    // Count colors
    val countActive: Color,
    val countZero: Color,
    val countBoldPrimary: Color,
    val countExpressiveReorder: Color,
    val countExpressiveFavorite: Color,
    // Dot colors
    val dotLive: Color,
    val dotNonLive: Color,
    val dotZero: Color,
    val dotBoldPrimaryLive: Color,
    val dotBoldPrimaryZero: Color,
    // Star colors
    val starIdleDefault: Color,
    val starIdleFavorite: Color,
    val starIdleBoldPrimary: Color,
    val starActiveDefault: Color,
    val starActiveFavorite: Color,
    val starActiveBoldPrimary: Color,
    // Reorder badge colors
    val badgeBgNormal: Color,
    val badgeBgReordering: Color,
    val badgeFgNormal: Color,
    val badgeFgReordering: Color,
)

@Composable
internal fun rememberLineTileStyleCache(): LineTileStyleCache {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val textPrimary = TextPrimary
    val textBody = TextBody
    val textSubtitle = TextSubtitle
    val textTertiary = TextTertiary
    val density = androidx.compose.ui.platform.LocalDensity.current

    return remember(
        isExpressive,
        isReducedMotion,
        colorScheme,
        typography,
        primaryAccent,
        onPrimaryAccent,
        secondaryAccent,
        liveEmerald,
        textPrimary,
        textBody,
        textSubtitle,
        textTertiary,
        density,
    ) {
        val regCornerPx = with(density) { (if (isExpressive) 20.dp else 14.dp).toPx() }
        val selCornerPx = with(density) { (if (isExpressive) 24.dp else 14.dp).toPx() }
        val stroke1 = with(density) { Stroke(width = 1.dp.toPx()) }
        val stroke12 = with(density) { Stroke(width = 1.2.dp.toPx()) }
        val stroke2 = with(density) { Stroke(width = 2.dp.toPx()) }
        val dotR = with(density) { 3.dp.toPx() }

        val glassTileH = with(density) { 74.dp.toPx() }
        val sheenEndY = (glassTileH * 0.56f).coerceAtLeast(1f)

        LineTileStyleCache(
            isExpressive = isExpressive,
            isReducedMotion = isReducedMotion,
            titleStyle = typography.titleLarge,
            countStyle = typography.labelSmall,
            minHeightDp = if (isExpressive) 82.dp else 74.dp,
            regularCornerRadius = CornerRadius(regCornerPx, regCornerPx),
            selectedCornerRadius = CornerRadius(selCornerPx, selCornerPx),
            strokeRegular = stroke1,
            strokeHighlighted = stroke12,
            strokeReordering = stroke2,
            dotRadiusPx = dotR,
            dotCenterXPx = dotR,
            fillRegular = if (isExpressive) colorScheme.surfaceContainerHigh else RawRegularTileFill,
            fillSelected = if (isExpressive) colorScheme.primary else RawRegularTileSelectedFill,
            fillFavorite = if (isExpressive) colorScheme.tertiaryContainer else primaryAccent.copy(alpha = 0.12f),
            fillFavoriteSelected = if (isExpressive) colorScheme.primary else primaryAccent.copy(alpha = 0.22f),
            fillInactive = if (isExpressive) colorScheme.surfaceContainer else RawInactiveTileFill,
            fillReorder = if (isExpressive) colorScheme.secondaryContainer else primaryAccent.copy(alpha = 0.08f),
            fillReordering = if (isExpressive) colorScheme.primary else primaryAccent.copy(alpha = 0.28f),
            expressiveReorderingBorder = colorScheme.onPrimary.copy(alpha = 0.75f),
            expressiveInactiveBorder = colorScheme.outlineVariant.copy(alpha = 0.55f),
            glassSheenRegular = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.075f), Color.Transparent),
                startY = 0f,
                endY = sheenEndY,
            ),
            glassSheenFavorite = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.11f), Color.Transparent),
                startY = 0f,
                endY = sheenEndY,
            ),
            glassSheenSelected = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                startY = 0f,
                endY = sheenEndY,
            ),
            glassSheenInactive = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.04f), Color.Transparent),
                startY = 0f,
                endY = sheenEndY,
            ),
            // Fainter than the rims of the favourite and chosen tiles: 44 bright outlines hid the two that matter
            glassRimRegular = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.05f)),
                startY = 0f,
                endY = glassTileH,
            ),
            glassRimFavorite = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.48f), primaryAccent.copy(alpha = 0.55f)),
                startY = 0f,
                endY = glassTileH,
            ),
            glassRimSelected = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.58f), primaryAccent.copy(alpha = 0.72f)),
                startY = 0f,
                endY = glassTileH,
            ),
            glassRimInactive = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.16f), RawInactiveTileBorder),
                startY = 0f,
                endY = glassTileH,
            ),
            glassRimReorder = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.36f), primaryAccent.copy(alpha = 0.34f)),
                startY = 0f,
                endY = glassTileH,
            ),
            glassRimReordering = if (isExpressive) null else Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.72f), primaryAccent),
                startY = 0f,
                endY = glassTileH,
            ),
            titleRegular = if (isExpressive) colorScheme.onSurface else textPrimary,
            titleSelected = if (isExpressive) colorScheme.onPrimary else primaryAccent,
            titleFavorite = if (isExpressive) colorScheme.onTertiaryContainer else primaryAccent,
            titleInactive = textBody,
            titleReorder = if (isExpressive) colorScheme.onSecondaryContainer else primaryAccent,
            titleReordering = if (isExpressive) colorScheme.onPrimary else primaryAccent,
            countActive = textSubtitle,
            countZero = textTertiary,
            countBoldPrimary = colorScheme.onPrimary.copy(alpha = 0.86f),
            countExpressiveReorder = colorScheme.onSecondaryContainer.copy(alpha = 0.82f),
            countExpressiveFavorite = colorScheme.onTertiaryContainer.copy(alpha = 0.82f),
            dotLive = liveEmerald,
            dotNonLive = secondaryAccent,
            dotZero = textTertiary,
            dotBoldPrimaryLive = colorScheme.onPrimary,
            dotBoldPrimaryZero = colorScheme.onPrimary.copy(alpha = 0.65f),
            starIdleDefault = if (isExpressive) colorScheme.onSurfaceVariant.copy(alpha = 0.52f) else textTertiary.copy(alpha = 0.42f),
            starIdleFavorite = if (isExpressive) colorScheme.onTertiaryContainer.copy(alpha = 0.68f) else textTertiary,
            starIdleBoldPrimary = colorScheme.onPrimary.copy(alpha = 0.68f),
            starActiveDefault = primaryAccent,
            starActiveFavorite = if (isExpressive) colorScheme.onTertiaryContainer else primaryAccent,
            starActiveBoldPrimary = colorScheme.onPrimary,
            badgeBgNormal = if (isExpressive) colorScheme.surfaceContainerHighest else Color(0x22FFFFFF),
            badgeBgReordering = if (isExpressive) colorScheme.primaryContainer else primaryAccent,
            badgeFgNormal = if (isExpressive) colorScheme.onSurfaceVariant else textSubtitle,
            badgeFgReordering = if (isExpressive) colorScheme.onPrimaryContainer else onPrimaryAccent,
        )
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
    val isReducedMotion = LocalToBusReducedMotion.current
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
            val indicatorFraction by animateFloatAsState(
                targetValue = selectedIdx.toFloat(),
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> ExpressiveMotion.fastSpatial()
                    else -> LiquidGlassMotion.silkySpatial()
                },
                label = "picker_tab_slider_fraction",
            )
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = indicatorFraction * slotWPx }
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
                                .background(
                                    brush = LiquidGlassBrushes.PillSpecularSheenBrush,
                                    shape = PillShape,
                                )
                                .border(
                                    width = 1.1.dp,
                                    brush = glassSliderRim,
                                    shape = PillShape,
                                )
                        },
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val isSelected = tab == selected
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
                            .selectedForAccessibility(isSelected)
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
    styleCache: LineTileStyleCache = rememberLineTileStyleCache(),
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val items = row.items
        val labels = row.countLabels
        val nonLiveFlags = row.isNonLiveFlags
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
                val isNonLiveLine = nonLiveFlags?.getOrNull(idx)
                    ?: (GtfsRtProtobufParser.isNonLiveTrackedLine(item.lineCode) && item.activeVehicleCount == 0)
                val countLabel = labels?.getOrNull(idx)
                    ?: formatLineTileCountLabel(item, isNonLiveLine, isGlobalCountsUnavailable)
                GlassLineTile(
                    summary = item,
                    countLabel = countLabel,
                    isNonLiveLine = isNonLiveLine,
                    isSelected = isSelected,
                    isFavorite = isFavoriteRow,
                    highlightedFavorite = isFavoriteRow,
                    isInactive = isInactiveRow,
                    isReorderMode = isFavoriteRow && isReorderMode,
                    isBeingReordered = isBeingReordered,
                    reorderPositionNumber = orderNumber,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    styleCache = styleCache,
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
 * - Zero `Icon` / `VectorPainter` allocations (shared pre-built star Path & live status dot via Canvas).
 * - Zero `MutableInteractionSource`, `Animatable`, or `GraphicsLayer` allocations during normal flings.
 * - Zero per-tile CompositionLocal reads or `Brush.verticalGradient` shader allocations (all hoisted in [LineTileStyleCache]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassLineTile(
    summary: LineSummary,
    countLabel: String,
    isNonLiveLine: Boolean,
    isSelected: Boolean,
    isFavorite: Boolean,
    highlightedFavorite: Boolean,
    isInactive: Boolean,
    isReorderMode: Boolean,
    isBeingReordered: Boolean,
    reorderPositionNumber: Int?,
    starPath: Path,
    starOutlineStroke: Stroke,
    styleCache: LineTileStyleCache,
    onToggleFavorite: (String) -> Unit,
    onSelectLine: (String) -> Unit,
    onLongPressFavorite: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val isExpressive = styleCache.isExpressive
    val fillColor = when {
        isBeingReordered -> styleCache.fillReordering
        isReorderMode -> styleCache.fillReorder
        highlightedFavorite && isSelected -> styleCache.fillFavoriteSelected
        isSelected -> styleCache.fillSelected
        highlightedFavorite -> styleCache.fillFavorite
        isInactive -> styleCache.fillInactive
        else -> styleCache.fillRegular
    }
    val drawExpressiveStroke = isExpressive && (isBeingReordered || isInactive)
    val stroke = when {
        isBeingReordered -> styleCache.strokeReordering
        isSelected || highlightedFavorite -> styleCache.strokeHighlighted
        else -> styleCache.strokeRegular
    }
    val corner = if (isSelected || isBeingReordered) styleCache.selectedCornerRadius else styleCache.regularCornerRadius
    val glassSheen = if (isExpressive) {
        null
    } else {
        when {
            isBeingReordered || isSelected -> styleCache.glassSheenSelected
            highlightedFavorite -> styleCache.glassSheenFavorite
            isInactive -> styleCache.glassSheenInactive
            else -> styleCache.glassSheenRegular
        }
    }
    val glassRim = if (isExpressive) {
        null
    } else {
        when {
            isBeingReordered -> styleCache.glassRimReordering
            isReorderMode -> styleCache.glassRimReorder
            isSelected -> styleCache.glassRimSelected
            highlightedFavorite -> styleCache.glassRimFavorite
            isInactive -> styleCache.glassRimInactive
            else -> styleCache.glassRimRegular
        }
    }
    val isBoldPrimaryExpressive = isExpressive && (isSelected || isBeingReordered)
    val dotColor = when {
        isBoldPrimaryExpressive && summary.activeVehicleCount > 0 -> styleCache.dotBoldPrimaryLive
        isBoldPrimaryExpressive -> styleCache.dotBoldPrimaryZero
        summary.activeVehicleCount > 0 -> styleCache.dotLive
        isNonLiveLine -> styleCache.dotNonLive
        else -> styleCache.dotZero
    }
    val titleText = lineDisplayName(summary.lineCode)
    val titleColor = when {
        isBeingReordered -> styleCache.titleReordering
        isSelected -> styleCache.titleSelected
        isReorderMode -> styleCache.titleReorder
        highlightedFavorite -> styleCache.titleFavorite
        isInactive -> styleCache.titleInactive
        else -> styleCache.titleRegular
    }
    val countColor = when {
        isBoldPrimaryExpressive -> styleCache.countBoldPrimary
        isExpressive && isReorderMode -> styleCache.countExpressiveReorder
        isExpressive && highlightedFavorite -> styleCache.countExpressiveFavorite
        summary.activeVehicleCount > 0 -> styleCache.countActive
        else -> styleCache.countZero
    }
    val starIdleColor = when {
        isBoldPrimaryExpressive -> styleCache.starIdleBoldPrimary
        highlightedFavorite -> styleCache.starIdleFavorite
        else -> styleCache.starIdleDefault
    }
    val starActiveColor = when {
        isBoldPrimaryExpressive -> styleCache.starActiveBoldPrimary
        highlightedFavorite -> styleCache.starActiveFavorite
        else -> styleCache.starActiveDefault
    }
    val starContentDesc = if (isFavorite) {
        tr("Rimuovi linea ${lineDisplayName(summary.lineCode)} dalle preferite", "Remove line ${lineDisplayName(summary.lineCode)} from favorites")
    } else {
        tr("Aggiungi linea ${lineDisplayName(summary.lineCode)} alle preferite", "Add line ${lineDisplayName(summary.lineCode)} to favorites")
    }

    // Only instantiate Animatable + graphicsLayer when actively reordering favorites;
    // normal 90/120Hz scrolling tiles allocate ZERO animation coroutines or graphics layers.
    val reorderModifier = if (isReorderMode) {
        val reorderScale by animateFloatAsState(
            targetValue = if (isBeingReordered) 1.045f else 1f,
            animationSpec = when {
                styleCache.isReducedMotion -> snap()
                isExpressive -> ExpressiveMotion.fastSpatial()
                else -> LiquidGlassMotion.silkyFast()
            },
            label = "favorite_tile_reorder_scale_${summary.lineCode}",
        )
        Modifier.graphicsLayer {
            scaleX = reorderScale
            scaleY = reorderScale
            alpha = if (!isBeingReordered) 0.76f else 1f
        }
    } else {
        Modifier
    }

    val tileInteractionModifier = if (onLongPressFavorite != null) {
        Modifier.combinedClickable(
            interactionSource = null,
            indication = pressSquish(PressScale.TILE),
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
            indication = pressSquish(PressScale.TILE),
            role = Role.Button,
            onClick = { onSelectLine(summary.lineCode) },
        )
    }

    val expressiveReorderingBorder = styleCache.expressiveReorderingBorder
    val expressiveInactiveBorder = styleCache.expressiveInactiveBorder
    val dotRadiusPx = styleCache.dotRadiusPx
    val dotCenterXPx = styleCache.dotCenterXPx

    Box(
        modifier = modifier
            .heightIn(min = styleCache.minHeightDp)
            .then(reorderModifier)
            .then(tileInteractionModifier)
            .drawBehind {
                drawRoundRect(color = fillColor, cornerRadius = corner)
                if (glassSheen != null) {
                    drawRoundRect(brush = glassSheen, cornerRadius = corner)
                }
                if (glassRim != null) {
                    drawRoundRect(brush = glassRim, cornerRadius = corner, style = stroke)
                } else if (drawExpressiveStroke) {
                    drawRoundRect(
                        color = if (isBeingReordered) expressiveReorderingBorder else expressiveInactiveBorder,
                        cornerRadius = corner,
                        style = stroke,
                    )
                }
            }
            .selectedForAccessibility(isSelected, longList = true)
            .testTag("line_tile_${summary.lineCode}"),
        contentAlignment = Alignment.Center,
    ) {
        val isLongLineCode = titleText.length >= 4
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isLongLineCode) 12.dp else 8.dp,
                    end = if (isLongLineCode) 12.dp else 8.dp,
                    top = if (isLongLineCode) 16.dp else 12.dp,
                    bottom = if (isLongLineCode) 10.dp else 12.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Text(
                text = titleText,
                style = if (isLongLineCode) {
                    styleCache.titleStyle.copy(fontSize = styleCache.titleStyle.fontSize * 0.84f)
                } else {
                    styleCache.titleStyle
                },
                color = titleColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = countLabel,
                style = styleCache.countStyle,
                color = countColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .drawBehind {
                        drawCircle(
                            color = dotColor,
                            radius = dotRadiusPx,
                            center = Offset(dotCenterXPx, size.height * 0.5f),
                        )
                    }
                    .padding(start = 10.dp),
            )
        }

        if (isSelected && !isReorderMode) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = titleColor,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 8.dp, start = 8.dp)
                    .size(14.dp),
            )
        }

        if (isReorderMode && reorderPositionNumber != null) {
            val badgeBg = if (isBeingReordered) styleCache.badgeBgReordering else styleCache.badgeBgNormal
            val badgeFg = if (isBeingReordered) styleCache.badgeFgReordering else styleCache.badgeFgNormal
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
                    style = styleCache.countStyle,
                    color = badgeFg,
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(
                        interactionSource = null,
                        indication = pressSquish(PressScale.ICON),
                        role = Role.Button,
                        onClick = { onToggleFavorite(summary.lineCode) },
                    )
                    .semantics { contentDescription = starContentDesc }
                    .drawBehind {
                        translate(left = (size.width - 32.dp.toPx()).coerceAtLeast(0f), top = 0f) {
                            if (isFavorite) {
                                drawPath(path = starPath, color = starActiveColor)
                            } else {
                                drawPath(path = starPath, color = starIdleColor, style = starOutlineStroke)
                            }
                        }
                    }
                    .testTag("favorite_line_toggle_${summary.lineCode}"),
            )
        }
    }
}
