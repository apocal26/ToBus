// Multi-pole stop hub cards (phone accordion, in-hub line filter strip, tablet master row, and pole sub-rows).
package com.tobus.ui.stopsearch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

private const val MAX_INITIAL_POLES_IN_HUB = 4

/**
 * Stop with more than one pole. Closed it is a plain row, open it is the only card of the list: with every stop in its
 * own bordered box behind the same pin, nothing stood out.
 */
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
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val accentTint = if (hub.hasActiveLine) primaryAccent else secondaryAccent
    var showAllPoles by rememberSaveable(hub.groupKey, hub.poles.size) { mutableStateOf(false) }
    var selectedHubLine by remember(hub.groupKey) { mutableStateOf<String?>(null) }
    var hasToggled by remember(hub.groupKey) { mutableStateOf(false) }

    val shouldAnimateCard = hasToggled && !styleCache.isReducedMotion
    val targetPresence = if (isExpanded) 1f else 0f
    val cardPresence = if (shouldAnimateCard) {
        // Starts from the state before the tap: this animation is created by the tap itself
        val animated = remember { Animatable(1f - targetPresence) }
        LaunchedEffect(targetPresence) { animated.animateTo(targetPresence, tween(durationMillis = 190)) }
        animated.value
    } else {
        targetPresence
    }

    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .stopRowHairline(styleCache.hubDividerColor, presence = 1f - cardPresence)
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = styleCache.hubCardExpandedFill,
                rimColor = accentTint.copy(alpha = 0.50f),
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = 0.11f,
                presence = cardPresence,
            ),
    ) {
        // Header + collapsed line preview share one generous clickable target so tapping
        // anywhere on a collapsed hub card immediately expands its physical poles.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = null,
                    indication = pressSquish(PressScale.ROW),
                ) {
                    performLightHaptic(
                        view,
                        if (isExpanded) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                    )
                    hasToggled = true
                    if (isExpanded) {
                        selectedHubLine = null
                    }
                    onToggleExpand()
                }
                .testTag("stop_hub_${hub.groupKey}"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 13.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StopHubTitle(hub, titleAnnotated, styleCache, modifier = Modifier.weight(1f))
                val targetChevronBg = if (isExpanded) accentTint.copy(alpha = 0.16f) else Color.Transparent
                val targetChevronBorder = if (isExpanded) accentTint.copy(alpha = 0.36f) else Color.Transparent
                val chevronBg = if (shouldAnimateCard) {
                    val animBg by animateColorAsState(
                        targetValue = targetChevronBg,
                        animationSpec = tween(durationMillis = 180),
                        label = "hub_chevron_bg",
                    )
                    animBg
                } else {
                    targetChevronBg
                }
                val chevronBorder = if (shouldAnimateCard) {
                    val animBorder by animateColorAsState(
                        targetValue = targetChevronBorder,
                        animationSpec = tween(durationMillis = 180),
                        label = "hub_chevron_border",
                    )
                    animBorder
                } else {
                    targetChevronBorder
                }
                val chevronIconModifier = if (shouldAnimateCard) {
                    val animatedRot by animateFloatAsState(
                        targetValue = if (isExpanded) 180f else 0f,
                        animationSpec = if (styleCache.isExpressive) {
                            ExpressiveMotion.fastSpatial()
                        } else {
                            LiquidGlassMotion.silkyFast()
                        },
                        label = "hub_chevron_rot",
                    )
                    Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = animatedRot }
                } else if (isExpanded) {
                    Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = 180f }
                } else {
                    Modifier.size(18.dp)
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .drawBehind {
                            val r = size.minDimension * 0.5f
                            drawCircle(color = chevronBg, radius = r)
                            drawCircle(color = chevronBorder, radius = r, style = styleCache.oneDpStroke)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isExpanded) {
                            tr("Comprimi paline", "Collapse poles")
                        } else {
                            tr("Mostra paline", "Expand poles")
                        },
                        tint = if (isExpanded) accentTint else styleCache.textBody.copy(alpha = 0.88f),
                        modifier = chevronIconModifier,
                    )
                }
            }

            // Collapsed compact line preview: zero idle AnimatedVisibility controllers while scrolling,
            // smoothly tucks/restores with spring physics as soon as the user toggles the hub.
            if (hub.previewLines.isNotEmpty()) {
                if (shouldAnimateCard) {
                    val previewVisibleState = remember(hub.groupKey) {
                        MutableTransitionState(isExpanded)
                    }
                    previewVisibleState.targetState = !isExpanded
                    AnimatedVisibility(
                        visibleState = previewVisibleState,
                        enter = expandVertically(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
                            expandFrom = Alignment.Top,
                        ) + fadeIn(tween(durationMillis = 170, delayMillis = 35)),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
                            shrinkTowards = Alignment.Top,
                        ) + fadeOut(tween(durationMillis = 90)),
                    ) {
                        FastWrapChipRow(
                            horizontalSpacing = 5.dp,
                            verticalSpacing = 5.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 13.dp, end = 14.dp, bottom = 12.dp),
                        ) {
                            for (chip in hub.previewLines) {
                                StopLineChipBadge(chip = chip, styleCache = styleCache)
                            }
                            if (hub.overflowLineCount > 0) {
                                StopLineOverflowPill(count = hub.overflowLineCount, styleCache = styleCache)
                            }
                        }
                    }
                } else if (!isExpanded) {
                    FastWrapChipRow(
                        horizontalSpacing = 5.dp,
                        verticalSpacing = 5.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 13.dp, end = 14.dp, bottom = 12.dp),
                    ) {
                        for (chip in hub.previewLines) {
                            StopLineChipBadge(chip = chip, styleCache = styleCache)
                        }
                        if (hub.overflowLineCount > 0) {
                            StopLineOverflowPill(count = hub.overflowLineCount, styleCache = styleCache)
                        }
                    }
                }
            }
        }

        // Expanded physical poles connected by a transit stem rail + optional in-hub line filter pills.
        // Uses MutableTransitionState once toggled so idle scrolling allocates zero animation state
        // while the very first tap expands or collapses smoothly with spring physics.
        val expandedBodyContent: @Composable () -> Unit = {
            val activeHubLine = selectedHubLine?.takeIf { sel ->
                hub.allLineChips.any { it.code.equals(sel, ignoreCase = true) }
            }
            val filteredPoles = remember(hub, activeHubLine) {
                StopSearchGrouping.filterHubPolesForLine(hub, activeHubLine)
            }
            val visiblePoles = if (showAllPoles || activeHubLine != null || filteredPoles.size <= MAX_INITIAL_POLES_IN_HUB) {
                filteredPoles
            } else {
                filteredPoles.subList(0, MAX_INITIAL_POLES_IN_HUB)
            }
            val hiddenPolesCount = (filteredPoles.size - visiblePoles.size).coerceAtLeast(0)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (styleCache.isReducedMotion) {
                            Modifier
                        } else {
                            Modifier.animateContentSize(animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f))
                        },
                    )
                    .padding(bottom = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 13.dp)
                        .height(1.dp)
                        .background(styleCache.hubDividerColor),
                )
                if (hub.allLineChips.size >= 2) {
                    HubInCardLineFilterRow(
                        hubGroupKey = hub.groupKey,
                        lines = hub.allLineChips,
                        selectedLine = activeHubLine,
                        onSelectLine = { next ->
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            selectedHubLine = if (activeHubLine.equals(next, ignoreCase = true)) null else next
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
                        styleCache = styleCache,
                    )
                }
                if (hiddenPolesCount > 0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 42.dp, end = 13.dp, top = 4.dp, bottom = 2.dp)
                            .heightIn(min = 44.dp)
                            .clickable(
                                interactionSource = null,
                                indication = pressSquish(PressScale.ROW),
                            ) {
                                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                showAllPoles = true
                            }
                            .cachedGlassCardSurface(
                                shape = RoundedCornerShape(11.dp),
                                baseFill = if (styleCache.isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0x14FFFFFF),
                                rimColor = if (styleCache.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x22FFFFFF),
                                isExpressive = styleCache.isExpressive,
                                topSheenAlpha = 0f,
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = if (hiddenPolesCount == 1) {
                                tr("Mostra un'altra palina", "Show 1 more pole")
                            } else {
                                tr(
                                    "Mostra altre $hiddenPolesCount paline",
                                    "Show $hiddenPolesCount more poles",
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryAccent,
                        )
                    }
                }
            }
        }
        if (shouldAnimateCard) {
            val expandedVisibleState = remember(hub.groupKey) {
                MutableTransitionState(!isExpanded)
            }
            expandedVisibleState.targetState = isExpanded
            AnimatedVisibility(
                visibleState = expandedVisibleState,
                enter = expandVertically(
                    animationSpec = if (styleCache.isExpressive) {
                        ExpressiveMotion.defaultSpatial()
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 410f)
                    },
                    expandFrom = Alignment.Top,
                ) + fadeIn(tween(durationMillis = 195, delayMillis = 30)),
                exit = shrinkVertically(
                    animationSpec = if (styleCache.isExpressive) {
                        ExpressiveMotion.fastSpatial()
                    } else {
                        spring(dampingRatio = 0.88f, stiffness = 470f)
                    },
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(tween(durationMillis = 115)),
            ) {
                expandedBodyContent()
            }
        } else if (isExpanded) {
            expandedBodyContent()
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
    val view = LocalView.current
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val isExpressive = ToBusThemeTokens.isExpressive
    val idleChipFill = if (isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0x14FFFFFF)
    val idleChipBorder = if (isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else Color(0x1EFFFFFF)

    val filterListState = rememberLazyListState()
    val isFilterRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val canScrollBackState = remember(filterListState) {
        derivedStateOf { filterListState.canScrollBackward }
    }
    val canScrollFwdState = remember(filterListState) {
        derivedStateOf { filterListState.canScrollForward }
    }
    val hasFilterEdgeFade by remember(canScrollBackState, canScrollFwdState) {
        derivedStateOf { canScrollBackState.value || canScrollFwdState.value }
    }

    LazyRow(
        state = filterListState,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (hasFilterEdgeFade) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithCache {
                            val leftFadePx = 16.dp.toPx()
                            val rightFadePx = 22.dp.toPx()
                            val leftBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = 0f,
                                endX = leftFadePx,
                            )
                            val rightBrush = Brush.horizontalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startX = (size.width - rightFadePx).coerceAtLeast(0f),
                                endX = size.width,
                            )
                            onDrawWithContent {
                                drawContent()
                                val fadeLeft = if (isFilterRtl) canScrollFwdState.value else canScrollBackState.value
                                val fadeRight = if (isFilterRtl) canScrollBackState.value else canScrollFwdState.value
                                if (fadeLeft && size.width > leftFadePx) {
                                    drawRect(
                                        brush = leftBrush,
                                        topLeft = Offset.Zero,
                                        size = Size(leftFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                                if (fadeRight && size.width > rightFadePx) {
                                    drawRect(
                                        brush = rightBrush,
                                        topLeft = Offset(size.width - rightFadePx, 0f),
                                        size = Size(rightFadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                        }
                } else {
                    Modifier
                },
            )
            .testTag("hub_line_filter_row_$hubGroupKey"),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "hub_line_all") {
            val isAll = selectedLine == null
            val allFill = if (isAll) secondaryAccent.copy(alpha = 0.22f) else idleChipFill
            val allBorder = if (isAll) secondaryAccent.copy(alpha = 0.65f) else idleChipBorder
            val allText = if (isAll) secondaryAccent else TextSubtitle
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = null,
                        indication = pressSquish(PressScale.TILE),
                        role = Role.Button,
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onSelectLine(null)
                        },
                    )
                    .selectedForAccessibility(selectedLine == null)
                    .testTag("hub_line_filter_${hubGroupKey}_all"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .drawWithCache {
                            val r = size.height * 0.5f
                            val corner = CornerRadius(r, r)
                            val borderStroke = Stroke(width = 1.dp.toPx())
                            onDrawBehind {
                                drawRoundRect(color = allFill, cornerRadius = corner)
                                drawRoundRect(
                                    color = allBorder,
                                    cornerRadius = corner,
                                    style = borderStroke,
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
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
        }
        items(
            items = lines,
            key = { "hub_line_${it.code}" },
        ) { chip ->
            val isSelected = selectedLine != null && selectedLine.equals(chip.code, ignoreCase = true)
            val pillFill = when {
                isSelected -> secondaryAccent
                chip.tier == StopLineChipTier.ACTIVE -> primaryAccent.copy(alpha = 0.20f)
                chip.tier == StopLineChipTier.FAVORITE -> primaryAccent.copy(alpha = 0.13f)
                else -> idleChipFill
            }
            val pillBorder = when {
                isSelected -> secondaryAccent
                chip.tier == StopLineChipTier.ACTIVE -> primaryAccent.copy(alpha = 0.62f)
                chip.tier == StopLineChipTier.FAVORITE -> primaryAccent.copy(alpha = 0.42f)
                else -> idleChipBorder
            }
            val pillTextColor = when {
                isSelected -> onSecondaryAccent
                chip.tier == StopLineChipTier.ACTIVE -> primaryAccent
                else -> TextPrimary
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(
                        interactionSource = null,
                        indication = pressSquish(PressScale.TILE),
                        role = Role.Button,
                        onClick = {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            onSelectLine(chip.code)
                        },
                    )
                    .selectedForAccessibility(isSelected)
                    .testTag("hub_line_filter_${hubGroupKey}_${chip.code}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .drawWithCache {
                            val r = size.height * 0.5f
                            val corner = CornerRadius(r, r)
                            val borderStroke = Stroke(width = 1.dp.toPx())
                            onDrawBehind {
                                drawRoundRect(color = pillFill, cornerRadius = corner)
                                drawRoundRect(
                                    color = pillBorder,
                                    cornerRadius = corner,
                                    style = borderStroke,
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = lineDisplayName(chip.code),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected || chip.tier == StopLineChipTier.ACTIVE) FontWeight.Bold else FontWeight.SemiBold,
                        color = pillTextColor,
                    )
                }
            }
        }
    }
}

/** Name first; favourite star and distance (or number of poles) follow in small plain text. */
@Composable
private fun StopHubTitle(
    hub: StopHubUiModel,
    name: AnnotatedString,
    styleCache: StopCardStyleCache,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = name,
            style = styleCache.titleMediumStyle,
            color = styleCache.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (hub.hasFavoriteStop) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = tr("Preferita", "Favorite"),
                tint = styleCache.primaryAccent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            // One detail only, so a long name keeps its room: how far it is, or how many poles when that is unknown
            text = hub.distanceLabel?.let { listOfNotNull(it, hub.walkMinutesLabel).joinToString(" · ") }
                ?: formatPoleCountLabel(hub.poles.size),
            style = styleCache.labelSmallStyle,
            color = styleCache.textSubtitle,
            maxLines = 1,
        )
    }
}

/**
 * Compact selectable master-list card for multi-pole hubs in the tablet 2-pane layout.
 * Tapping selects this hub into the live right-hand Detail Inspector without accordion shifting.
 */
@Composable
internal fun StopHubTabletMasterRow(
    hub: StopHubUiModel,
    isSelected: Boolean,
    highlightTokens: List<String>,
    onSelectHub: () -> Unit,
    modifier: Modifier = Modifier,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val accentTint = if (hub.hasActiveLine) primaryAccent else secondaryAccent

    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .stopRowHairline(styleCache.hubDividerColor, presence = if (isSelected) 0f else 1f)
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.ROW),
            ) {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onSelectHub()
            }
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = styleCache.hubCardSelectedFill,
                rimColor = accentTint.copy(alpha = 0.65f),
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = 0.13f,
                presence = if (isSelected) 1f else 0f,
            )
            .then(
                if (isSelected) {
                    Modifier.drawBehind {
                        val barW = 3.5.dp.toPx()
                        val vPad = 12.dp.toPx()
                        drawRoundRect(
                            color = accentTint,
                            topLeft = Offset(0f, vPad),
                            size = Size(barW, (size.height - vPad * 2f).coerceAtLeast(16f)),
                            cornerRadius = CornerRadius(barW, barW),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .padding(start = 13.dp, end = 10.dp, top = 11.dp, bottom = 10.dp)
            .selectedForAccessibility(isSelected, longList = true)
            .testTag("stop_hub_${hub.groupKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StopHubTitle(hub, titleAnnotated, styleCache, modifier = Modifier.weight(1f))

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSelected) accentTint else styleCache.textBody.copy(alpha = 0.84f),
                modifier = Modifier.size(18.dp),
            )
        }

        if (hub.previewLines.isNotEmpty()) {
            FastWrapChipRow(
                horizontalSpacing = 5.dp,
                verticalSpacing = 5.dp,
                modifier = Modifier
                    .fillMaxWidth(),
            ) {
                for (chip in hub.previewLines) {
                    StopLineChipBadge(chip = chip, styleCache = styleCache)
                }
                if (hub.overflowLineCount > 0) {
                    StopLineOverflowPill(count = hub.overflowLineCount, styleCache = styleCache)
                }
            }
        }
    }
}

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
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val nodeColor = when {
        pole.hasQueryLineMatch -> secondaryAccent
        pole.hasActiveLine -> primaryAccent
        pole.isFavoriteStop -> primaryAccent.copy(alpha = 0.85f)
        else -> secondaryAccent.copy(alpha = 0.72f)
    }
    val remainingLines = remember(pole) {
        StopSearchGrouping.remainingLinesWithoutFocus(pole)
    }
    val railLineColor = styleCache.railLineColor
    val subDividerColor = styleCache.subDividerColor

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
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
            // After the rail, which joins the poles and must stay still
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.ROW),
            ) { onSelect() }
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
                        styleCache = styleCache,
                    )
                }
                val dirText = pole.primaryDirectionLabel?.let { label ->
                    if (label.trim().equals(pole.entry.name.trim(), ignoreCase = true)) {
                        tr("Capolinea", "Terminus")
                    } else {
                        "→ $label"
                    }
                }
                    ?: tr("Palina #${pole.entry.stopCode}", "Pole #${pole.entry.stopCode}")
                Text(
                    text = dirText,
                    style = styleCache.bodyMediumStyle,
                    fontWeight = FontWeight.Medium,
                    color = styleCache.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }

            // Second row: #code badge + capolinea tag + deduplicated remaining lines on this exact pole
            FastWrapChipRow(
                horizontalSpacing = 5.dp,
                verticalSpacing = 5.dp,
            ) {
                PoleCodeMicroPill(code = pole.entry.stopCode, styleCache = styleCache)
                if (pole.isCapolinea) {
                    val capBg = primaryAccent.copy(alpha = 0.14f)
                    Text(
                        text = tr("Capolinea", "Terminus"),
                        style = styleCache.labelSmallStyle,
                        color = primaryAccent,
                        modifier = Modifier
                            .drawBehind {
                                drawRoundRect(color = capBg, cornerRadius = styleCache.polePillCorner)
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                val maxInlineChips = if (pole.isCapolinea) 4 else 5
                val shownChips = if (remainingLines.size > maxInlineChips) {
                    remainingLines.subList(0, maxInlineChips)
                } else {
                    remainingLines
                }
                val totalOverflow = pole.overflowLineCount + (remainingLines.size - shownChips.size).coerceAtLeast(0)
                for (chip in shownChips) {
                    StopLineChipBadge(chip = chip, styleCache = styleCache)
                }
                if (totalOverflow > 0) {
                    StopLineOverflowPill(count = totalOverflow, styleCache = styleCache)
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
            styleCache = styleCache,
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = styleCache.textTertiary,
            modifier = Modifier
                .padding(end = 4.dp)
                .size(16.dp),
        )
    }
}
