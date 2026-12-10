package com.tobus.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TransitStop
import com.tobus.data.model.tr
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import androidx.compose.runtime.ReadOnlyComposable
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Locale

internal val HubCardShape = RoundedCornerShape(18.dp)
private val EmblemShape = RoundedCornerShape(12.dp)
internal val PoleCodePillShape = RoundedCornerShape(7.dp)

private val RawHubCardFill = Color(0xFF141925)
private val RawHubCardExpandedFill = Color(0xFF192132)
private val RawHubCardHighlightFill = Color(0xFF181F2E)
private val RawHubCardBorderIdle = Color(0x26FFFFFF)
private val RawHubDividerColor = Color(0x18FFFFFF)

internal val HubCardFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else RawHubCardFill

internal val HubCardExpandedFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else RawHubCardExpandedFill

internal val HubCardHighlightFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else RawHubCardHighlightFill

internal val HubCardBorderIdle: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubCardBorderIdle

internal val HubDividerColor: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubDividerColor

private val MetroChipFill = Color(0x2EFF4D67)
private val MetroChipBorder = Color(0x66FF4D67)
private val MetroChipText = Color(0xFFFFC0C9)
private val MetroChipTextLight = Color(0xFFB4233C)
private val TramChipFill = Color(0x2260A5FA)
private val TramChipBorder = Color(0x5260A5FA)
private val TramChipText = Color(0xFFCDE3FF)
private val TramChipTextLight = Color(0xFF1D4ED8)
private val RawRegularChipFill = Color(0x14FFFFFF)
private val RawRegularChipBorder = Color(0x1EFFFFFF)

private const val MAX_INITIAL_POLES_IN_HUB = 4

internal fun formatPoleCountLabel(count: Int): String = if (count == 1) {
    tr("1 palina", "1 pole")
} else {
    tr("$count paline", "$count poles")
}

internal fun formatLineCountLabel(count: Int): String = if (count == 1) {
    tr("1 linea", "1 line")
} else {
    tr("$count linee", "$count lines")
}

/**
 * Lightweight Liquid Glass / Material Expressive card chrome designed for 90/120fps scrolling.
 */
@Composable
internal fun Modifier.liquidGlassCardSurface(
    shape: Shape,
    baseFill: Color,
    rimColor: Color,
    topSheenAlpha: Float = 0.085f,
): Modifier {
    val isExpressive = ToBusThemeTokens.isExpressive
    return if (isExpressive) {
        this
            .clip(shape)
            .background(baseFill, shape)
            .border(width = 1.dp, color = rimColor, shape = shape)
    } else {
        this
            .clip(shape)
            .background(baseFill, shape)
            .drawBehind {
                if (topSheenAlpha > 0f && size.height > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = topSheenAlpha),
                                0.38f to Color.White.copy(alpha = topSheenAlpha * 0.22f),
                                0.68f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                }
            }
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        rimColor,
                        rimColor.copy(alpha = (rimColor.alpha * 0.42f).coerceIn(0.06f, 0.45f)),
                    ),
                ),
                shape = shape,
            )
    }
}

/**
 * Highlights query tokens inside a stop name so users scan matching results effortlessly.
 */
internal fun buildHighlightedStopTitle(
    title: String,
    highlightTokens: List<String>,
    highlightColor: Color,
): AnnotatedString {
    if (highlightTokens.isEmpty()) return AnnotatedString(title)
    val lowerTitle = title.lowercase(Locale.ITALY)
    return buildAnnotatedString {
        append(title)
        for (rawTok in highlightTokens) {
            val tok = rawTok.trim().lowercase(Locale.ITALY)
            if (tok.length < 2) continue
            var start = 0
            while (start < lowerTitle.length) {
                val idx = lowerTitle.indexOf(tok, start)
                if (idx < 0) break
                addStyle(
                    style = SpanStyle(
                        color = highlightColor,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    start = idx,
                    end = (idx + tok.length).coerceAtMost(title.length),
                )
                start = idx + tok.length
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopHubAccordionCard(
    hub: StopHubUiModel,
    isExpanded: Boolean,
    highlightTokens: List<String>,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggleExpand: () -> Unit,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val accentTint = if (hub.hasActiveLine) primaryAccent else secondaryAccent
    var showAllPoles by remember(hub.groupKey, hub.poles.size) { mutableStateOf(false) }
    var selectedHubLine by remember(hub.groupKey) { mutableStateOf<String?>(null) }

    LaunchedEffect(isExpanded, hub.allLineChips) {
        if (!isExpanded) {
            selectedHubLine = null
        } else if (selectedHubLine != null && hub.allLineChips.none { it.code.equals(selectedHubLine, ignoreCase = true) }) {
            selectedHubLine = null
        }
    }

    val cardFill by animateColorAsState(
        targetValue = when {
            isExpanded -> HubCardExpandedFill
            hub.hasActiveLine || hub.hasQueryLineMatch -> HubCardHighlightFill
            else -> HubCardFill
        },
        animationSpec = tween(180),
        label = "hub_fill",
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            isExpanded -> accentTint.copy(alpha = 0.50f)
            hub.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.44f)
            hub.hasActiveLine -> primaryAccent.copy(alpha = 0.36f)
            else -> HubCardBorderIdle
        },
        animationSpec = tween(180),
        label = "hub_border",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = glassSpring(),
        label = "hub_chevron_rot",
    )

    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                topSheenAlpha = if (isExpanded) 0.11f else 0.075f,
            ),
    ) {
        // Header + collapsed line preview share one generous clickable target so tapping
        // anywhere on a collapsed hub card immediately expands its physical poles.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onToggleExpand()
                }
                .testTag("stop_hub_${hub.groupKey}"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 62.dp)
                    .padding(start = 13.dp, end = 12.dp, top = 11.dp, bottom = if (isExpanded) 10.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                StopHubEmblem(
                    isMultiPole = true,
                    accentColor = accentTint,
                    hasFavorite = hub.hasFavoriteStop,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = titleAnnotated,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = formatPoleCountLabel(hub.poles.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = accentTint,
                            modifier = Modifier
                                .background(accentTint.copy(alpha = 0.15f), PoleCodePillShape)
                                .border(1.dp, accentTint.copy(alpha = 0.25f), PoleCodePillShape)
                                .padding(horizontal = 6.dp, vertical = 1.5.dp),
                        )
                        if (hub.distanceLabel != null) {
                            val distText = if (hub.walkMinutesLabel != null) {
                                "${hub.distanceLabel} · ${hub.walkMinutesLabel}"
                            } else {
                                hub.distanceLabel
                            }
                            Text(
                                text = distText,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (hub.totalDistinctLines > 0) {
                            Text(
                                text = formatLineCountLabel(hub.totalDistinctLines),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                            )
                        }
                    }
                }

                val isExpressive = ToBusThemeTokens.isExpressive
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            if (isExpanded) accentTint.copy(alpha = 0.16f)
                            else if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest
                            else Color(0x14FFFFFF),
                            CircleShape,
                        )
                        .border(
                            1.dp,
                            if (isExpanded) accentTint.copy(alpha = 0.36f)
                            else if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
                            else Color(0x1EFFFFFF),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isExpanded) {
                            tr("Comprimi paline", "Collapse poles")
                        } else {
                            tr("Mostra paline", "Expand poles")
                        },
                        tint = if (isExpanded) accentTint else TextSubtitle,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }

            // Collapsed compact line preview (smoothly folds away with matching spring when individual poles expand)
            AnimatedVisibility(
                visible = !isExpanded && hub.previewLines.isNotEmpty(),
                enter = expandVertically(animationSpec = spring(dampingRatio = 0.88f, stiffness = 440f)) + fadeIn(tween(150)),
                exit = shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 540f)) + fadeOut(tween(100)),
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 60.dp, end = 14.dp, bottom = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (chip in hub.previewLines) {
                        StopLineChipBadge(chip = chip)
                    }
                    if (hub.overflowLineCount > 0) {
                        StopLineOverflowPill(count = hub.overflowLineCount)
                    }
                }
            }
        }

        // Expanded physical poles connected by a transit stem rail + optional in-hub line filter pills
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
            ) + fadeIn(tween(170)),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 540f),
            ) + fadeOut(tween(115)),
        ) {
            val filteredPoles = remember(hub, selectedHubLine) {
                StopSearchGrouping.filterHubPolesForLine(hub, selectedHubLine)
            }
            val visiblePoles = if (showAllPoles || selectedHubLine != null || filteredPoles.size <= MAX_INITIAL_POLES_IN_HUB) {
                filteredPoles
            } else {
                filteredPoles.subList(0, MAX_INITIAL_POLES_IN_HUB)
            }
            val hiddenPolesCount = (filteredPoles.size - visiblePoles.size).coerceAtLeast(0)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f))
                    .padding(bottom = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp)
                        .height(1.dp)
                        .background(HubDividerColor),
                )
                if (hub.allLineChips.size >= 2) {
                    HubInCardLineFilterRow(
                        hubGroupKey = hub.groupKey,
                        lines = hub.allLineChips,
                        selectedLine = selectedHubLine,
                        onSelectLine = { next ->
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            selectedHubLine = if (selectedHubLine.equals(next, ignoreCase = true)) null else next
                        },
                        contentPadding = PaddingValues(start = 13.dp, end = 13.dp, top = 8.dp, bottom = 4.dp),
                    )
                } else {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                visiblePoles.forEachIndexed { index, pole ->
                    HubPoleSubRow(
                        pole = pole,
                        isFirst = index == 0,
                        isLast = index == visiblePoles.lastIndex && hiddenPolesCount == 0,
                        starPath = starPath,
                        starOutlineStroke = starOutlineStroke,
                        onSelect = { onSelectStop(pole.entry) },
                        onToggleFavorite = { onToggleFavoriteStop(pole.entry.toTransitStop()) },
                    )
                }
                if (hiddenPolesCount > 0) {
                    val isExpressive = ToBusThemeTokens.isExpressive
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, end = 13.dp, top = 4.dp, bottom = 2.dp)
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0x14FFFFFF),
                                RoundedCornerShape(11.dp),
                            )
                            .border(
                                1.dp,
                                if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x22FFFFFF),
                                RoundedCornerShape(11.dp),
                            )
                            .clickable {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                showAllPoles = true
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = tr(
                                "Mostra altre $hiddenPolesCount paline",
                                "Show $hiddenPolesCount more poles",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryAccent,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clickable in-hub line filter strip ("Tutte" + hub lines) that narrows a multi-pole hub
 * down to only the poles serving the tapped line and spotlights that line's exact destination.
 */
@Composable
internal fun HubInCardLineFilterRow(
    hubGroupKey: String,
    lines: List<StopLineChipData>,
    selectedLine: String?,
    onSelectLine: (String?) -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
    modifier: Modifier = Modifier,
) {
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val isExpressive = ToBusThemeTokens.isExpressive
    val idleChipFill = if (isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0x14FFFFFF)
    val idleChipBorder = if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else Color(0x1EFFFFFF)

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hub_line_filter_row_$hubGroupKey"),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "hub_line_all") {
            val isAll = selectedLine == null
            val interaction = remember { MutableInteractionSource() }
            val allFill by animateColorAsState(
                targetValue = if (isAll) secondaryAccent.copy(alpha = 0.22f) else idleChipFill,
                animationSpec = tween(150),
                label = "hub_line_all_fill",
            )
            val allBorder by animateColorAsState(
                targetValue = if (isAll) secondaryAccent.copy(alpha = 0.65f) else idleChipBorder,
                animationSpec = tween(150),
                label = "hub_line_all_border",
            )
            val allText by animateColorAsState(
                targetValue = if (isAll) secondaryAccent else TextSubtitle,
                animationSpec = tween(150),
                label = "hub_line_all_text",
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .glassInteractive(interactionSource = interaction, hapticKind = null) {
                        onSelectLine(null)
                    }
                    .background(allFill, RoundedCornerShape(999.dp))
                    .border(1.dp, allBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("hub_line_filter_${hubGroupKey}_all"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tr("Tutte", "All"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isAll) FontWeight.SemiBold else FontWeight.Medium,
                    color = allText,
                )
            }
        }
        items(
            items = lines,
            key = { "hub_line_${it.code}" },
        ) { chip ->
            val isSelected = selectedLine != null && selectedLine.equals(chip.code, ignoreCase = true)
            val interaction = remember { MutableInteractionSource() }
            val pillFill by animateColorAsState(
                targetValue = when {
                    isSelected -> secondaryAccent
                    chip.tier == StopLineChipTier.ACTIVE -> primaryAccent.copy(alpha = 0.20f)
                    chip.tier == StopLineChipTier.FAVORITE -> primaryAccent.copy(alpha = 0.13f)
                    else -> idleChipFill
                },
                animationSpec = tween(150),
                label = "hub_line_pill_fill",
            )
            val pillBorder by animateColorAsState(
                targetValue = when {
                    isSelected -> secondaryAccent
                    chip.tier == StopLineChipTier.ACTIVE -> primaryAccent.copy(alpha = 0.62f)
                    chip.tier == StopLineChipTier.FAVORITE -> primaryAccent.copy(alpha = 0.42f)
                    else -> idleChipBorder
                },
                animationSpec = tween(150),
                label = "hub_line_pill_border",
            )
            val pillTextColor by animateColorAsState(
                targetValue = when {
                    isSelected -> onSecondaryAccent
                    chip.tier == StopLineChipTier.ACTIVE -> primaryAccent
                    else -> TextPrimary
                },
                animationSpec = tween(150),
                label = "hub_line_pill_text",
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .glassInteractive(interactionSource = interaction, hapticKind = null) {
                        onSelectLine(chip.code)
                    }
                    .background(pillFill, RoundedCornerShape(999.dp))
                    .border(1.dp, pillBorder, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("hub_line_filter_${hubGroupKey}_${chip.code}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = chip.code,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected || chip.tier == StopLineChipTier.ACTIVE) FontWeight.Bold else FontWeight.SemiBold,
                    color = pillTextColor,
                )
            }
        }
    }
}

/**
 * Compact selectable master-list card for multi-pole hubs in the tablet 2-pane layout.
 * Tapping selects this hub into the live right-hand Detail Inspector without accordion shifting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopHubTabletMasterRow(
    hub: StopHubUiModel,
    isSelected: Boolean,
    highlightTokens: List<String>,
    onSelectHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val accentTint = if (hub.hasActiveLine) primaryAccent else secondaryAccent

    val isExpressive = ToBusThemeTokens.isExpressive
    val selectedCardFill = if (isExpressive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f) else Color(0xFF1D273B)
    val cardFill by animateColorAsState(
        targetValue = when {
            isSelected -> selectedCardFill
            hub.hasActiveLine || hub.hasQueryLineMatch -> HubCardHighlightFill
            else -> HubCardFill
        },
        animationSpec = tween(160),
        label = "tablet_hub_fill",
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            isSelected -> accentTint.copy(alpha = 0.65f)
            hub.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.38f)
            hub.hasActiveLine -> primaryAccent.copy(alpha = 0.32f)
            else -> HubCardBorderIdle
        },
        animationSpec = tween(160),
        label = "tablet_hub_border",
    )
    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                topSheenAlpha = if (isSelected) 0.13f else 0.07f,
            )
            .drawBehind {
                if (isSelected) {
                    val barW = 3.5.dp.toPx()
                    val vPad = 12.dp.toPx()
                    drawRoundRect(
                        color = accentTint,
                        topLeft = Offset(0f, vPad),
                        size = Size(barW, (size.height - vPad * 2f).coerceAtLeast(16f)),
                        cornerRadius = CornerRadius(barW, barW),
                    )
                }
            }
            .clickable {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onSelectHub()
            }
            .padding(start = 13.dp, end = 10.dp, top = 11.dp, bottom = 10.dp)
            .testTag("stop_hub_${hub.groupKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StopHubEmblem(
                isMultiPole = true,
                accentColor = accentTint,
                hasFavorite = hub.hasFavoriteStop,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = titleAnnotated,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = formatPoleCountLabel(hub.poles.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentTint,
                        modifier = Modifier
                            .background(accentTint.copy(alpha = 0.15f), PoleCodePillShape)
                            .border(1.dp, accentTint.copy(alpha = 0.25f), PoleCodePillShape)
                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                    )
                    if (hub.distanceLabel != null) {
                        Text(
                            text = if (hub.walkMinutesLabel != null) {
                                "${hub.distanceLabel} · ${hub.walkMinutesLabel}"
                            } else {
                                hub.distanceLabel
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (hub.totalDistinctLines > 0) {
                        Text(
                            text = formatLineCountLabel(hub.totalDistinctLines),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSelected) accentTint else TextTertiary,
                modifier = Modifier.size(18.dp),
            )
        }

        if (hub.previewLines.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 46.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                for (chip in hub.previewLines) {
                    StopLineChipBadge(chip = chip)
                }
                if (hub.overflowLineCount > 0) {
                    StopLineOverflowPill(count = hub.overflowLineCount)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HubPoleSubRow(
    pole: StopPoleUiModel,
    isFirst: Boolean,
    isLast: Boolean,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val nodeColor = when {
        pole.hasQueryLineMatch -> secondaryAccent
        pole.hasActiveLine -> primaryAccent
        pole.isFavoriteStop -> primaryAccent.copy(alpha = 0.85f)
        else -> secondaryAccent.copy(alpha = 0.72f)
    }
    val remainingLines = remember(pole) {
        StopSearchGrouping.remainingLinesWithoutFocus(pole)
    }

    val isExpressive = ToBusThemeTokens.isExpressive
    val railLineColor = if (isExpressive) MaterialTheme.colorScheme.outlineVariant else Color(0x28FFFFFF)
    val subDividerColor = if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else Color(0x12FFFFFF)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable { onSelect() }
            .drawBehind {
                // Transit connector rail aligned cleanly beneath the hub emblem
                val railX = 31.dp.toPx()
                val nodeY = 20.dp.toPx()
                val strokeW = 1.6.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = railLineColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, nodeY - 5.dp.toPx()),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
                if (!isLast) {
                    drawLine(
                        color = railLineColor,
                        start = Offset(railX, nodeY + 5.dp.toPx()),
                        end = Offset(railX, size.height),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = nodeColor.copy(alpha = 0.22f),
                    radius = 7.dp.toPx(),
                    center = Offset(railX, nodeY),
                )
                drawCircle(
                    color = nodeColor,
                    radius = 3.6.dp.toPx(),
                    center = Offset(railX, nodeY),
                )
                if (!isLast) {
                    drawLine(
                        color = subDividerColor,
                        start = Offset(46.dp.toPx(), size.height - 0.5.dp.toPx()),
                        end = Offset(size.width - 14.dp.toPx(), size.height - 0.5.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }
            .padding(start = 46.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            .testTag("stop_search_item_${pole.entry.stopId}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Direction Hero Row: unmistakably answers "which way does this pole go?"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (pole.focusLineCode != null && pole.focusLineTier != null && pole.primaryDirectionLabel != null) {
                    StopLineChipBadge(
                        chip = StopLineChipData(pole.focusLineCode, pole.focusLineTier),
                        compact = true,
                    )
                }
                val dirText = pole.primaryDirectionLabel?.let { "→ $it" }
                    ?: tr("Palina #${pole.entry.stopCode}", "Pole #${pole.entry.stopCode}")
                Text(
                    text = dirText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            // Second row: #code badge + capolinea tag + deduplicated remaining lines on this exact pole
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                PoleCodeMicroPill(code = pole.entry.stopCode)
                if (pole.isCapolinea) {
                    Text(
                        text = tr("Capolinea", "Terminus"),
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryAccent,
                        modifier = Modifier
                            .background(primaryAccent.copy(alpha = 0.14f), PoleCodePillShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                for (chip in remainingLines) {
                    StopLineChipBadge(chip = chip)
                }
                if (pole.overflowLineCount > 0) {
                    StopLineOverflowPill(count = pole.overflowLineCount)
                }
            }
        }

        // Quick favorite star (accessible 48dp touch zone) + subtle go chevron
        StopStarToggleButton(
            isFavorite = pole.isFavoriteStop,
            stopName = pole.entry.displayName,
            stopId = pole.entry.stopId,
            starPath = starPath,
            starOutlineStroke = starOutlineStroke,
            onToggle = {
                performLightHaptic(
                    view,
                    if (!pole.isFavoriteStop) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                )
                onToggleFavorite()
            },
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier
                .padding(end = 4.dp)
                .size(16.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SingleStopGlassCard(
    pole: StopPoleUiModel,
    highlightTokens: List<String>,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelect: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit,
    isHighlightedSelection: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val accentTint = if (pole.hasActiveLine) primaryAccent else secondaryAccent
    val isExpressive = ToBusThemeTokens.isExpressive
    val highlightedFill = if (isExpressive) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f) else Color(0xFF1D273B)
    val cardFill by animateColorAsState(
        targetValue = when {
            isHighlightedSelection -> highlightedFill
            pole.hasActiveLine || pole.hasQueryLineMatch -> HubCardHighlightFill
            else -> HubCardFill
        },
        animationSpec = tween(160),
        label = "single_stop_fill",
    )
    val cardBorder by animateColorAsState(
        targetValue = when {
            isHighlightedSelection -> accentTint.copy(alpha = 0.62f)
            pole.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.44f)
            pole.hasActiveLine -> primaryAccent.copy(alpha = 0.36f)
            else -> HubCardBorderIdle
        },
        animationSpec = tween(160),
        label = "single_stop_border",
    )
    val titleAnnotated = remember(pole.entry.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(pole.entry.displayName, highlightTokens, secondaryAccent)
    }
    val remainingLines = remember(pole) {
        StopSearchGrouping.remainingLinesWithoutFocus(pole)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .liquidGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                topSheenAlpha = if (isHighlightedSelection) 0.12f else 0.075f,
            )
            .clickable { onSelect(pole.entry) }
            .padding(start = 13.dp, end = 4.dp, top = 11.dp, bottom = 11.dp)
            .testTag("stop_search_item_${pole.entry.stopId}"),
        verticalAlignment = Alignment.Top,
    ) {
        StopHubEmblem(
            isMultiPole = false,
            accentColor = accentTint,
            hasFavorite = pole.isFavoriteStop,
            modifier = Modifier.padding(top = 1.dp),
        )

        Spacer(modifier = Modifier.width(11.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Text(
                    text = titleAnnotated,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pole.distanceLabel != null) {
                    Text(
                        text = pole.distanceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryAccent,
                    )
                }
            }

            // Direction + #code row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PoleCodeMicroPill(code = pole.entry.stopCode)
                if (pole.focusLineCode != null && pole.focusLineTier != null && pole.primaryDirectionLabel != null) {
                    StopLineChipBadge(
                        chip = StopLineChipData(pole.focusLineCode, pole.focusLineTier),
                        compact = true,
                    )
                }
                if (pole.primaryDirectionLabel != null) {
                    Text(
                        text = "→ ${pole.primaryDirectionLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else if (pole.isCapolinea) {
                    Text(
                        text = tr("Capolinea", "Terminus"),
                        style = MaterialTheme.typography.labelSmall,
                        color = primaryAccent,
                    )
                }
            }

            if (remainingLines.isNotEmpty() || pole.overflowLineCount > 0) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (chip in remainingLines) {
                        StopLineChipBadge(chip = chip)
                    }
                    if (pole.overflowLineCount > 0) {
                        StopLineOverflowPill(count = pole.overflowLineCount)
                    }
                }
            }
        }

        StopStarToggleButton(
            isFavorite = pole.isFavoriteStop,
            stopName = pole.entry.displayName,
            stopId = pole.entry.stopId,
            starPath = starPath,
            starOutlineStroke = starOutlineStroke,
            onToggle = {
                performLightHaptic(
                    view,
                    if (!pole.isFavoriteStop) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                )
                onToggleFavoriteStop(pole.entry.toTransitStop())
            },
        )
    }
}

@Composable
internal fun StopHubEmblem(
    isMultiPole: Boolean,
    accentColor: Color,
    hasFavorite: Boolean,
    modifier: Modifier = Modifier,
) {
    val emblemBrush = remember(accentColor) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.26f),
                accentColor.copy(alpha = 0.08f),
            ),
        )
    }
    Box(
        modifier = modifier
            .size(36.dp)
            .background(emblemBrush, EmblemShape)
            .border(1.dp, accentColor.copy(alpha = 0.36f), EmblemShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Place,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp),
        )
        if (isMultiPole) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(6.dp)
                    .background(accentColor, CircleShape),
            )
        } else if (hasFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(6.dp)
                    .background(ToBusThemeTokens.primaryAccent, CircleShape),
            )
        }
    }
}

@Composable
internal fun PoleCodeMicroPill(code: String) {
    val isExpressive = ToBusThemeTokens.isExpressive
    Text(
        text = "#$code",
        style = MaterialTheme.typography.labelSmall,
        color = TextSubtitle,
        modifier = Modifier
            .background(
                if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else Color(0x16FFFFFF),
                PoleCodePillShape,
            )
            .border(
                1.dp,
                if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f) else Color(0x1EFFFFFF),
                PoleCodePillShape,
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun StopLineChipBadge(
    chip: StopLineChipData,
    compact: Boolean = false,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent

    val fillColor: Color
    val borderColor: Color
    val textColor: Color
    val weight: FontWeight

    when (chip.tier) {
        StopLineChipTier.QUERY_MATCH -> {
            fillColor = secondaryAccent
            borderColor = secondaryAccent
            textColor = onSecondaryAccent
            weight = FontWeight.Bold
        }
        StopLineChipTier.ACTIVE -> {
            fillColor = primaryAccent
            borderColor = primaryAccent
            textColor = onPrimaryAccent
            weight = FontWeight.Bold
        }
        StopLineChipTier.FAVORITE -> {
            fillColor = primaryAccent.copy(alpha = 0.14f)
            borderColor = primaryAccent.copy(alpha = 0.55f)
            textColor = TextPrimary
            weight = FontWeight.SemiBold
        }
        StopLineChipTier.METRO -> {
            fillColor = MetroChipFill
            borderColor = MetroChipBorder
            textColor = if (isDarkSurface) MetroChipText else MetroChipTextLight
            weight = FontWeight.Bold
        }
        StopLineChipTier.TRAM -> {
            fillColor = TramChipFill
            borderColor = TramChipBorder
            textColor = if (isDarkSurface) TramChipText else TramChipTextLight
            weight = FontWeight.Medium
        }
        StopLineChipTier.REGULAR -> {
            fillColor = if (isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else RawRegularChipFill
            borderColor = if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else RawRegularChipBorder
            textColor = TextBody
            weight = FontWeight.Medium
        }
    }

    Text(
        text = chip.code,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = weight,
        color = textColor,
        modifier = Modifier
            .drawBehind {
                val r = (if (compact) 6.dp else 7.5.dp).toPx()
                val cr = CornerRadius(r, r)
                drawRoundRect(color = fillColor, cornerRadius = cr)
                drawRoundRect(color = borderColor, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
            .padding(
                horizontal = if (compact) 5.5.dp else 7.dp,
                vertical = if (compact) 1.5.dp else 2.dp,
            ),
    )
}

@Composable
internal fun StopLineOverflowPill(count: Int) {
    Text(
        text = "+$count",
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary,
        modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
    )
}

@Composable
internal fun StopStarToggleButton(
    isFavorite: Boolean,
    stopName: String,
    stopId: String,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val idleStar = if (isExpressive) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f) else Color(0x55FFFFFF)
    val starColor by animateColorAsState(
        targetValue = if (isFavorite) primaryAccent else idleStar,
        animationSpec = if (isReducedMotion) snap() else tween(160),
        label = "stop_star_tint",
    )
    val starScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.08f else 0.96f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> glassSpring()
        },
        label = "stop_star_scale",
    )
    val starCd = if (isFavorite) {
        tr("Rimuovi $stopName dai preferiti", "Remove $stopName from favorites")
    } else {
        tr("Salva $stopName nei preferiti", "Save $stopName to favorites")
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { contentDescription = starCd }
            .testTag("stop_fav_toggle_$stopId"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(32.dp)
                .graphicsLayer {
                    scaleX = starScale
                    scaleY = starScale
                },
        ) {
            drawPath(
                path = starPath,
                color = starColor,
                style = if (isFavorite) Fill else starOutlineStroke,
            )
        }
    }
}
