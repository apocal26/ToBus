package com.tobus.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Locale

private val HubCardShape = RoundedCornerShape(18.dp)
private val EmblemShape = RoundedCornerShape(12.dp)
private val PoleCodePillShape = RoundedCornerShape(7.dp)
private val HubCardFill = Color(0xFF151A26)
private val HubCardExpandedFill = Color(0xFF192030)
private val HubCardHighlightFill = Color(0xFF1A202E)
private val HubCardBorderIdle = Color(0x20FFFFFF)
private val HubDividerColor = Color(0x16FFFFFF)

private val MetroChipFill = Color(0x2EFF4D67)
private val MetroChipBorder = Color(0x66FF4D67)
private val MetroChipText = Color(0xFFFFC0C9)
private val TramChipFill = Color(0x2260A5FA)
private val TramChipBorder = Color(0x5260A5FA)
private val TramChipText = Color(0xFFCDE3FF)
private val RegularChipFill = Color(0x14FFFFFF)
private val RegularChipBorder = Color(0x1EFFFFFF)

private const val MAX_INITIAL_POLES_IN_HUB = 4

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
            isExpanded -> accentTint.copy(alpha = 0.44f)
            hub.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.42f)
            hub.hasActiveLine -> primaryAccent.copy(alpha = 0.34f)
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
            .clip(HubCardShape)
            .background(cardFill, HubCardShape)
            .border(width = 1.dp, color = cardBorder, shape = HubCardShape)
            .testTag("stop_hub_${hub.groupKey}"),
    ) {
        // Header row: single tap expands/collapses the physical poles inside this hub
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onToggleExpand()
                }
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
                        text = tr("${hub.poles.size} paline", "${hub.poles.size} poles"),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentTint,
                        modifier = Modifier
                            .background(accentTint.copy(alpha = 0.14f), PoleCodePillShape)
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
                            text = tr("${hub.totalDistinctLines} linee", "${hub.totalDistinctLines} lines"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(Color(0x14FFFFFF), CircleShape)
                    .border(1.dp, Color(0x1EFFFFFF), CircleShape),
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

        // Collapsed compact line preview (smoothly folds away when individual poles expand)
        AnimatedVisibility(
            visible = !isExpanded && hub.previewLines.isNotEmpty(),
            enter = expandVertically(animationSpec = tween(160)) + fadeIn(tween(150)),
            exit = shrinkVertically(animationSpec = tween(130)) + fadeOut(tween(100)),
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

        // Expanded physical poles connected by a transit stem rail
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
            ) + fadeIn(tween(170)),
            exit = shrinkVertically(
                animationSpec = spring(dampingRatio = 0.92f, stiffness = 540f),
            ) + fadeOut(tween(115)),
        ) {
            val visiblePoles = if (showAllPoles || hub.poles.size <= MAX_INITIAL_POLES_IN_HUB) {
                hub.poles
            } else {
                hub.poles.subList(0, MAX_INITIAL_POLES_IN_HUB)
            }
            val hiddenPolesCount = (hub.poles.size - visiblePoles.size).coerceAtLeast(0)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp)
                        .height(1.dp)
                        .background(HubDividerColor),
                )
                Spacer(modifier = Modifier.height(4.dp))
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, end = 13.dp, top = 4.dp, bottom = 2.dp)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0x12FFFFFF), RoundedCornerShape(11.dp))
                            .border(1.dp, Color(0x1CFFFFFF), RoundedCornerShape(11.dp))
                            .clickable {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                showAllPoles = true
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubPoleSubRow(
    pole: StopPoleUiModel,
    isFirst: Boolean,
    isLast: Boolean,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable { onSelect() }
            .drawBehind {
                // Transit connector rail aligned cleanly beneath the hub emblem
                val railX = 31.dp.toPx()
                val nodeY = 20.dp.toPx()
                val lineColor = Color(0x28FFFFFF)
                val strokeW = 1.6.dp.toPx()
                if (!isFirst) {
                    drawLine(
                        color = lineColor,
                        start = Offset(railX, 0f),
                        end = Offset(railX, nodeY - 5.dp.toPx()),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round,
                    )
                }
                if (!isLast) {
                    drawLine(
                        color = lineColor,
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
            }
            .padding(start = 46.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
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
                if (pole.focusLineCode != null && pole.focusLineTier != null) {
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

            // Second row: #code badge + capolinea tag + lines on this exact pole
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
                for (chip in pole.visibleLines) {
                    if (chip.code.equals(pole.focusLineCode, ignoreCase = true) && pole.visibleLines.size == 1) {
                        continue
                    }
                    StopLineChipBadge(chip = chip)
                }
                if (pole.overflowLineCount > 0) {
                    StopLineOverflowPill(count = pole.overflowLineCount)
                }
            }
        }

        // Quick favorite star (48dp touch zone) + subtle go chevron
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
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val accentTint = if (pole.hasActiveLine) primaryAccent else secondaryAccent
    val cardFill = if (pole.hasActiveLine || pole.hasQueryLineMatch) HubCardHighlightFill else HubCardFill
    val cardBorder = when {
        pole.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.44f)
        pole.hasActiveLine -> primaryAccent.copy(alpha = 0.36f)
        else -> HubCardBorderIdle
    }
    val titleAnnotated = remember(pole.entry.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(pole.entry.displayName, highlightTokens, secondaryAccent)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clip(HubCardShape)
            .background(cardFill, HubCardShape)
            .border(width = 1.dp, color = cardBorder, shape = HubCardShape)
            .clickable { onSelect(pole.entry) }
            .padding(start = 13.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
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

            if (pole.visibleLines.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (chip in pole.visibleLines) {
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
private fun StopHubEmblem(
    isMultiPole: Boolean,
    accentColor: Color,
    hasFavorite: Boolean,
    modifier: Modifier = Modifier,
) {
    val emblemBrush = remember(accentColor) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.24f),
                accentColor.copy(alpha = 0.08f),
            ),
        )
    }
    Box(
        modifier = modifier
            .size(36.dp)
            .background(emblemBrush, EmblemShape)
            .border(1.dp, accentColor.copy(alpha = 0.34f), EmblemShape),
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
    Text(
        text = "#$code",
        style = MaterialTheme.typography.labelSmall,
        color = TextSubtitle,
        modifier = Modifier
            .background(Color(0x16FFFFFF), PoleCodePillShape)
            .border(1.dp, Color(0x1EFFFFFF), PoleCodePillShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun StopLineChipBadge(
    chip: StopLineChipData,
    compact: Boolean = false,
) {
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
            textColor = MetroChipText
            weight = FontWeight.Bold
        }
        StopLineChipTier.TRAM -> {
            fillColor = TramChipFill
            borderColor = TramChipBorder
            textColor = TramChipText
            weight = FontWeight.Medium
        }
        StopLineChipTier.REGULAR -> {
            fillColor = RegularChipFill
            borderColor = RegularChipBorder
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
private fun StopLineOverflowPill(count: Int) {
    Text(
        text = "+$count",
        style = MaterialTheme.typography.labelSmall,
        color = TextTertiary,
        modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
    )
}

@Composable
private fun StopStarToggleButton(
    isFavorite: Boolean,
    stopName: String,
    stopId: String,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggle: () -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val starColor by animateColorAsState(
        targetValue = if (isFavorite) primaryAccent else Color(0x55FFFFFF),
        animationSpec = tween(160),
        label = "stop_star_tint",
    )
    val starScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.08f else 0.96f,
        animationSpec = glassSpring(),
        label = "stop_star_scale",
    )
    val starCd = if (isFavorite) {
        tr("Rimuovi $stopName dai preferiti", "Remove $stopName from favorites")
    } else {
        tr("Salva $stopName nei preferiti", "Save $stopName to favorites")
    }
    Box(
        modifier = Modifier
            .size(44.dp)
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
