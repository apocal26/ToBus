package com.tobus.ui.screens

import com.tobus.ui.glass.dragsTheDrop
import com.tobus.ui.glass.slidingDrop
import com.tobus.ui.glass.rememberSlidingDrop
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.tobus.data.model.lineDisplayName
import com.tobus.ui.components.FastWrapChipRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.data.model.AppLocale
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.ServiceAlertOrganizer
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassSliderBottom
import com.tobus.ui.theme.GlassSliderMid
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle
import kotlinx.coroutines.delay
import java.util.Locale

private val EXTRA_BLANK_LINES_REGEX = Regex("\\n{2,}")

internal fun LazyListScope.alertSectionBlock(
    sectionKey: String,
    title: String,
    countLabel: String,
    accent: Color,
    alerts: List<ServiceAlertInfo>,
    selectedLine: String,
    favoriteSet: Set<String>,
    nowSec: Long,
    highlightForLine: Boolean,
    showNetworkBadgeOnCards: Boolean,
    isFirstSection: Boolean,
    categoryByAlert: Map<ServiceAlertInfo, ServiceAlertCategory> = emptyMap(),
) {
    item(key = "${sectionKey}_header") {
        AlertSectionHeader(
            title = title,
            countLabel = countLabel,
            accent = accent,
            topSpacing = if (isFirstSection) 2.dp else 10.dp,
        )
    }
    itemsIndexed(
        items = alerts,
        key = { _, it -> "${sectionKey}_${it.id}_${it.headerText.hashCode()}" },
    ) { idx, alert ->
        AlertItemCard(
            alert = alert,
            selectedLine = selectedLine,
            favoriteSet = favoriteSet,
            nowSec = nowSec,
            highlightForLine = highlightForLine,
            showNetworkBadge = showNetworkBadgeOnCards,
            indexInGroup = idx,
            groupSize = alerts.size,
            precomputedCategory = categoryByAlert[alert],
        )
    }
}

/** One quiet row for the old notices of the selected line; the cards appear only when it is open. */
internal fun LazyListScope.longRunningAlertsBlock(
    alerts: List<ServiceAlertInfo>,
    expanded: Boolean,
    onToggle: () -> Unit,
    selectedLine: String,
    favoriteSet: Set<String>,
    nowSec: Long,
) {
    if (alerts.isEmpty()) return
    item(key = "long_running_header") {
        val shape = RoundedCornerShape(16.dp)
        val view = LocalView.current
        val isExpressive = ToBusThemeTokens.isExpressive
        val isReducedMotion = LocalToBusReducedMotion.current
        val chevronRotation = animateFloatAsState(
            targetValue = if (expanded) 180f else 0f,
            animationSpec = when {
                isReducedMotion -> snap()
                isExpressive -> ExpressiveMotion.fastSpatial()
                else -> LiquidGlassMotion.silkyFast()
            },
            label = "long_running_chevron",
        )
        val stateLabel = if (expanded) tr("Aperto", "Expanded") else tr("Chiuso", "Collapsed")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(TextSubtitle.copy(alpha = 0.10f), shape)
                .clickable(role = Role.Button) {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    onToggle()
                }
                .semantics { stateDescription = stateLabel }
                .then(
                    if (isReducedMotion) {
                        Modifier
                    } else {
                        Modifier.animateContentSize(
                            animationSpec = if (isExpressive) {
                                ExpressiveMotion.fastSpatial()
                            } else {
                                LiquidGlassMotion.silkySpatial()
                            },
                        )
                    },
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("alerts_long_running_toggle"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr("Linea ${lineDisplayName(selectedLine)} · in corso da tempo", "Line ${lineDisplayName(selectedLine)} · long-running") +
                        " (${alerts.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextBody,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (expanded) tr("Nascondi", "Hide") else tr("Mostra", "Show"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ToBusThemeTokens.secondaryAccent,
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = TextSubtitle,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation.value },
                )
            }
            if (expanded) {
                Text(
                    text = tr(
                        "GTT li pubblica ancora, ma alcuni potrebbero non essere più validi.",
                        "GTT still publishes these, but some may no longer apply.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
    }
    if (!expanded) return
    itemsIndexed(
        items = alerts,
        key = { _, it -> "long_running_${it.id}_${it.headerText.hashCode()}" },
    ) { idx, alert ->
        AlertItemCard(
            alert = alert,
            selectedLine = selectedLine,
            favoriteSet = favoriteSet,
            nowSec = nowSec,
            highlightForLine = false,
            indexInGroup = idx,
            groupSize = alerts.size,
            validityOverride = alert.activeSinceLabel(nowSec),
            modifier = if (LocalToBusReducedMotion.current) {
                Modifier
            } else {
                Modifier.animateItem(
                    fadeInSpec = LiquidGlassMotion.silkyEffects(),
                    placementSpec = null,
                    fadeOutSpec = null,
                )
            },
        )
    }
}

@Composable
private fun AlertSectionHeader(
    title: String,
    countLabel: String,
    accent: Color,
    topSpacing: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = topSpacing, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(accent, CircleShape),
        )
        Text(
            text = title.uppercase(Locale.ITALIAN),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
            ),
            color = if (accent == TextSubtitle) TextSubtitle else accent,
        )
        Text(
            text = "· $countLabel",
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
    }
}

/**
 * Elastic Sliding Liquid Glass Scope Selector matching [com.tobus.ui.glass.SlidingGlassSegmentedControl]
 * and [com.tobus.ui.components.LinePickerSheet]'s segmented switcher (zero stacked rounded boxes).
 */
@Composable
internal fun AlertsSlidingScopeBar(
    options: List<AlertsScopeOption>,
    selectedScope: AlertsScopeFilter,
    onSelect: (AlertsScopeFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val selectedIndex = options.indexOfFirst { it.scope == selectedScope }.coerceAtLeast(0)
    val selectedAccent by animateColorAsState(
        targetValue = options[selectedIndex].accent,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220),
        label = "alerts_scope_accent",
    )
    val pillShape = RoundedCornerShape(999.dp)

    val indicatorRimBrush = remember(selectedAccent) {
        liquidGlassTintedRimBrush(
            accent = selectedAccent,
            topWhiteAlpha = 0.62f,
            midAccentAlpha = 0.34f,
            bottomAccentAlpha = 0.46f,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp, max = 42.dp)
            .clip(pillShape)
            .then(
                if (isExpressive) {
                    Modifier.background(cs.surfaceContainerHighest, pillShape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.TrackSurfaceBrush, pillShape)
                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, pillShape)
                },
            )
            .padding(3.5.dp),
    ) {
        val density = LocalDensity.current
        val slotWidth = maxWidth / options.size
        val slotWidthPx = with(density) { slotWidth.toPx() }
        val useCompactLabels = slotWidth < 86.dp
        val drop = rememberSlidingDrop(selectedIndex, options.size)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .slidingDrop(
                    state = drop,
                    fills = if (isExpressive) {
                        listOf(SolidColor(cs.primaryContainer))
                    } else {
                        listOf(
                            Brush.verticalGradient(
                                colors = listOf(selectedAccent.copy(alpha = 0.24f), GlassSliderMid, GlassSliderBottom),
                            ),
                            LiquidGlassBrushes.PillSpecularSheenBrush,
                        )
                    },
                    rim = if (isExpressive) null else indicatorRimBrush,
                    stepPx = slotWidthPx,
                    isLiquid = !isExpressive,
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .dragsTheDrop(drop, slotWidthPx) { onSelect(options[it].scope) },
        ) {
            options.forEachIndexed { idx, option ->
                val isSelected = idx == drop.shownIndex
                val interaction = remember(option.testTag) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val labelScaleState = animateFloatAsState(
                    targetValue = when {
                        pressed -> 0.94f
                        isSelected -> 1.02f
                        else -> 1f
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> glassTactileSpring()
                        else -> LiquidGlassMotion.silkyFast()
                    },
                    label = "alerts_scope_label_scale",
                )
                val labelColor by animateColorAsState(
                    targetValue = when {
                        isSelected && isExpressive -> cs.onPrimaryContainer
                        isSelected -> TextPrimary
                        else -> TextSubtitle.copy(alpha = 0.85f)
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 160),
                    label = "alerts_scope_label_color",
                )
                val countColor by animateColorAsState(
                    targetValue = when {
                        isSelected && isExpressive -> cs.onPrimaryContainer.copy(alpha = 0.85f)
                        isSelected -> option.accent
                        else -> TextTertiary
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 160),
                    label = "alerts_scope_count_color",
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .testTag(option.testTag)
                        .selectable(
                            selected = idx == selectedIndex,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelect(option.scope) },
                        )
                        .liquidGlassSpecularPress(interaction, tint = option.accent, pressAlpha = 0.14f, hoverAlpha = 0.06f)
                        .padding(horizontal = if (useCompactLabels) 2.dp else 4.dp)
                        .graphicsLayer {
                            val s = labelScaleState.value
                            scaleX = s
                            scaleY = s
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(
                        if (useCompactLabels) 3.dp else 5.dp,
                        Alignment.CenterHorizontally,
                    ),
                ) {
                    Text(
                        text = if (useCompactLabels) option.compactLabel else option.fullLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = if (useCompactLabels) 11.sp else 12.sp,
                        ),
                        color = labelColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (option.count > 0) {
                        val badgeBg = when {
                            isSelected && isExpressive -> cs.onPrimaryContainer.copy(alpha = 0.14f)
                            isSelected -> option.accent.copy(alpha = 0.18f)
                            isExpressive -> cs.onSurface.copy(alpha = 0.08f)
                            else -> Color.White.copy(alpha = 0.09f)
                        }
                        Box(
                            modifier = Modifier
                                .background(badgeBg, CircleShape)
                                .padding(
                                    horizontal = if (useCompactLabels) 4.5.dp else 5.5.dp,
                                    vertical = 1.dp,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = option.count.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = if (useCompactLabels) 9.5.sp else 10.sp,
                                    lineHeight = 12.sp,
                                ),
                                color = countColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AlertCategoryDotFilter(
    label: String,
    count: Int?,
    dotColor: Color?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember(testTag) { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> tween(durationMillis = 180)
            else -> liquidGlassEffectsSpec(190)
        },
        label = "cat_filter_bg",
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) TextPrimary else TextSubtitle.copy(alpha = 0.85f),
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> tween(durationMillis = 180)
            else -> liquidGlassEffectsSpec(190)
        },
        label = "cat_filter_text",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1.25f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> glassTactileSpring()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "cat_filter_dot_scale",
    )
    val pillShape = RoundedCornerShape(999.dp)
    val selectedRim = remember(accent) {
        liquidGlassTintedRimBrush(accent, topWhiteAlpha = 0.44f, midAccentAlpha = 0.24f, bottomAccentAlpha = 0.34f)
    }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .glassInteractive(interaction, enableHoverScale = false, onClick = onClick)
            .selectedForAccessibility(selected)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(pillShape)
                .background(bgColor, pillShape)
                .then(
                    if (!isExpressive && selected) {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                            .border(0.85.dp, selectedRim, pillShape)
                    } else {
                        Modifier
                    },
                )
                .liquidGlassSpecularPress(interaction, tint = accent, pressAlpha = 0.16f, hoverAlpha = 0.07f)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .graphicsLayer {
                            scaleX = dotScale
                            scaleY = dotScale
                        }
                        .background(dotColor, CircleShape),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = labelColor,
                maxLines = 1,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) labelColor.copy(alpha = 0.78f) else TextTertiary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun AlertsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    val focusInteraction = remember { MutableInteractionSource() }
    val rowInteraction = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    // Prevent Android Dialog's initial window focus traversal from auto-focusing the search field on open
    var focusArmed by remember { mutableStateOf(false) }
    var pendingFocusRequest by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(220L)
        focusArmed = true
    }
    LaunchedEffect(focusArmed, pendingFocusRequest) {
        if (focusArmed && pendingFocusRequest) {
            pendingFocusRequest = false
            focusRequester.requestFocus()
        }
    }
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val isFocused by focusInteraction.collectIsFocusedAsState()
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val unfocusedBorder = if (isExpressive) cs.outlineVariant.copy(alpha = 0.65f) else Color(0x1EFFFFFF)
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) secondaryAccent.copy(alpha = 0.72f) else unfocusedBorder,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "alerts_search_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isFocused) secondaryAccent else TextSubtitle.copy(alpha = 0.75f),
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "alerts_search_icon",
    )

    val focusManager = LocalFocusManager.current
    val focusedGlassRim = remember(secondaryAccent) {
        liquidGlassTintedRimBrush(secondaryAccent, topWhiteAlpha = 0.56f, midAccentAlpha = 0.38f, bottomAccentAlpha = 0.48f)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(
                if (isExpressive) {
                    Modifier
                        .background(cs.surfaceContainerHighest, shape)
                        .border(0.9.dp, borderColor, shape)
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, shape)
                        .border(
                            width = if (isFocused) 1.1.dp else 0.9.dp,
                            brush = if (isFocused) focusedGlassRim else LiquidGlassBrushes.SubtleRowRimBrush,
                            shape = shape,
                        )
                },
            )
            .clickable(
                interactionSource = rowInteraction,
                indication = null,
            ) {
                focusArmed = true
                pendingFocusRequest = true
            }
            .padding(start = 14.dp, end = if (query.isNotEmpty()) 0.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = tr("Cerca linea, via o evento…", "Search line, street or event…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                interactionSource = focusInteraction,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                cursorBrush = SolidColor(secondaryAccent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .focusProperties { canFocus = focusArmed }
                    .testTag("alerts_search_input"),
            )
        }
        AnimatedVisibility(
            visible = query.isNotEmpty(),
            enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(140)) + scaleIn(initialScale = 0.78f, animationSpec = glassTactileSpring()),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(110)) + scaleOut(targetScale = 0.78f, animationSpec = tween(110)),
        ) {
            val clearInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(clearInt, enableHoverScale = false, hapticKind = LightHapticKind.TAP_SOFT) {
                        onQueryChange("")
                    }
                    .testTag("alerts_search_clear"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Cancella ricerca", "Clear search"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Which alerts were opened with "Read more". The window keeps them, not the cards: turning the phone, a list forgets the state of the
 * rows that end off screen, and an alert opened in portrait was closed again after a look in landscape.
 */
internal class OpenAlerts(keys: List<String> = emptyList()) {
    private val keys = mutableStateListOf<String>().apply { addAll(keys) }

    operator fun contains(alert: ServiceAlertInfo): Boolean = key(alert) in keys
    fun toggle(alert: ServiceAlertInfo) {
        if (!keys.remove(key(alert))) keys.add(key(alert))
    }

    private fun key(alert: ServiceAlertInfo) = "${alert.id}_${alert.headerText.hashCode()}"

    companion object {
        val Saver = listSaver<OpenAlerts, String>(save = { it.keys.toList() }, restore = { OpenAlerts(it) })
    }
}

@Composable
internal fun rememberOpenAlerts(): OpenAlerts = rememberSaveable(saver = OpenAlerts.Saver) { OpenAlerts() }

/** Null outside the alerts window: a card on its own keeps its own state. */
internal val LocalOpenAlerts = staticCompositionLocalOf<OpenAlerts?> { null }

@Composable
internal fun AlertItemCard(
    alert: ServiceAlertInfo,
    selectedLine: String,
    favoriteSet: Set<String>,
    nowSec: Long,
    highlightForLine: Boolean,
    showNetworkBadge: Boolean = false,
    indexInGroup: Int = 0,
    groupSize: Int = 1,
    precomputedCategory: ServiceAlertCategory? = null,
    validityOverride: String? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val cs = MaterialTheme.colorScheme
    val category = remember(alert, precomputedCategory) { precomputedCategory ?: alert.classifyCategory() }
    val style = remember(category, isDarkSurface) { category.visualStyle(isDarkSurface = isDarkSurface) }
    val cardShape = if (isExpressive) {
        expressiveGroupedShape(indexInGroup, groupSize, outerRadius = 24.dp, innerRadius = 6.dp)
    } else {
        RoundedCornerShape(16.dp)
    }
    val bgColor = when {
        highlightForLine -> style.accent.copy(alpha = if (isExpressive && !isDarkSurface) 0.12f else 0.16f)
        isExpressive -> cs.surfaceContainer
        else -> Color(0xF5161C29)
    }
    val borderColor = when {
        highlightForLine -> style.accent.copy(alpha = 0.44f)
        else -> Color(0x18FFFFFF)
    }
    val isItalian = AppLocale.isItalian()
    val validity = validityOverride
        ?: remember(alert, nowSec, isItalian) { alert.validityLabel(nowSec) }
    val activeNow = remember(alert, nowSec) { alert.isActiveNow(nowSec) }
    var hasTextOverflow by remember(alert.id, alert.headerText, alert.descriptionText) { mutableStateOf(false) }
    val openAlerts = LocalOpenAlerts.current ?: rememberOpenAlerts()
    val isExpanded = alert in openAlerts
    val canExpand = isExpanded || hasTextOverflow

    val sortedLines = remember(alert.affectedLines, selectedLine, favoriteSet) {
        alert.affectedLines.sortedWith(
            compareByDescending<String> { it.equals(selectedLine, ignoreCase = true) }
                .thenByDescending { it.uppercase(Locale.ROOT) in favoriteSet }
                .then(ServiceAlertOrganizer.naturalLineComparator),
        )
    }
    val visibleLines = remember(sortedLines) { sortedLines.take(8) }
    val extraLinesCount = (sortedLines.size - visibleLines.size).coerceAtLeast(0)
    val isNetworkWide = remember(alert, showNetworkBadge) {
        if (showNetworkBadge) ServiceAlertOrganizer.isNetworkWide(alert) else false
    }

    val hasBarrier = showsDetourBarrier(
        category = category,
        isActiveNow = activeNow,
        isFollowedLine = highlightForLine || alert.affectedLines.any { it.uppercase(Locale.ROOT) in favoriteSet },
        isOldNotice = validityOverride != null,
    )

    val isReducedMotion = LocalToBusReducedMotion.current
    val highlightRimBrush = remember(style.accent) {
        liquidGlassTintedRimBrush(style.accent, topWhiteAlpha = 0.48f, midAccentAlpha = 0.30f, bottomAccentAlpha = 0.40f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isExpressive) {
                    Modifier.background(bgColor, cardShape)
                } else if (highlightForLine) {
                    Modifier
                        .background(Color(0xF5141A26), cardShape)
                        .background(bgColor, cardShape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, cardShape)
                } else {
                    Modifier
                        .background(bgColor, cardShape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, cardShape)
                },
            )
            .drawBehind {
                val barWidth = (if (highlightForLine) 3.5.dp else 2.5.dp).toPx()
                val vInset = 16.dp.toPx().coerceAtMost(size.height * 0.25f)
                val barHeight = (size.height - vInset * 2f).coerceAtLeast(14.dp.toPx())
                drawRoundRect(
                    color = style.accent.copy(alpha = if (highlightForLine) 0.92f else 0.72f),
                    topLeft = Offset(1.dp.toPx(), vInset),
                    size = Size(width = barWidth, height = barHeight),
                    cornerRadius = CornerRadius(barWidth, barWidth),
                )
            }
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier.border(
                        width = if (highlightForLine) 1.dp else 0.9.dp,
                        brush = if (highlightForLine) highlightRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                        shape = cardShape,
                    )
                },
            )
            .then(
                if (canExpand) {
                    Modifier
                        .clip(cardShape)
                        .clickable {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                            openAlerts.toggle(alert)
                        }
                        .then(
                            if (isReducedMotion) {
                                Modifier
                            } else {
                                Modifier.animateContentSize(
                                    animationSpec = if (isExpressive) {
                                        spring(dampingRatio = 0.82f, stiffness = 420f)
                                    } else {
                                        LiquidGlassMotion.silkySpatial()
                                    },
                                )
                            },
                        )
                } else {
                    Modifier
                },
            )
            .padding(start = 15.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // 1. Quiet typographic metadata line (category + validity — zero competing pill boxes)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = null,
                        tint = style.softText,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = category.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = style.softText,
                        maxLines = 1,
                    )
                    if (validity != null) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                        )
                        Text(
                            text = validity,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (activeNow) TextBody.copy(alpha = 0.86f) else TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }

                // 2. Hero Title — immediate visual focus
                if (alert.headerText.isNotBlank()) {
                    Text(
                        text = alert.headerText,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                    )
                }
            }
            if (hasBarrier) {
                Spacer(modifier = Modifier.width(8.dp))
                DetourBarrier(accent = style.accent, flashKey = isExpanded)
            }
        }

        // 3. Clean body copy
        if (alert.descriptionText.isNotBlank() && alert.descriptionText != alert.headerText) {
            val cleanDisplayDesc = remember(alert.descriptionText) {
                EXTRA_BLANK_LINES_REGEX.replace(alert.descriptionText, "\n")
            }
            Text(
                text = cleanDisplayDesc,
                style = MaterialTheme.typography.bodySmall,
                color = TextBody.copy(alpha = 0.94f),
                maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!isExpanded && result.hasVisualOverflow) {
                        hasTextOverflow = true
                    }
                },
            )
            if (canExpand) {
                Text(
                    text = if (isExpanded) tr("Riduci", "Less") else tr("Leggi tutto", "Read more"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = style.softText,
                )
            }
        }

        // 4. Compact borderless line tags at bottom (only when specific lines apply, or network-wide in flat views)
        val primaryAccent = ToBusThemeTokens.primaryAccent
        val secondaryAccent = ToBusThemeTokens.secondaryAccent
        if (visibleLines.isNotEmpty()) {
            FastWrapChipRow(
                horizontalSpacing = 5.dp,
                verticalSpacing = 5.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            ) {
                visibleLines.forEach { line ->
                    val isSelectedLineChip = highlightForLine && line.equals(selectedLine, ignoreCase = true)
                    val isFavLine = line.uppercase(Locale.ROOT) in favoriteSet
                    Box(
                        modifier = Modifier
                            .background(
                                color = when {
                                    isSelectedLineChip -> style.accent
                                    isFavLine -> primaryAccent.copy(alpha = 0.16f)
                                    isExpressive -> cs.surfaceContainerHighest
                                    else -> Color(0x16FFFFFF)
                                },
                                shape = RoundedCornerShape(7.dp),
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (isFavLine && !isSelectedLineChip) "★ ${lineDisplayName(line)}" else lineDisplayName(line),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelectedLineChip || isFavLine) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = when {
                                isSelectedLineChip -> style.onAccentInk
                                isFavLine -> primaryAccent
                                else -> TextBody.copy(alpha = 0.88f)
                            },
                        )
                    }
                }
                if (extraLinesCount > 0) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isExpressive) cs.surfaceContainerHighest else Color(0x12FFFFFF),
                                RoundedCornerShape(7.dp),
                            )
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "+$extraLinesCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSubtitle,
                        )
                    }
                }
            }
        } else if (isNetworkWide && showNetworkBadge) {
            Text(
                text = tr("Tutta la rete GTT", "Entire GTT network"),
                style = MaterialTheme.typography.labelSmall,
                color = secondaryAccent.copy(alpha = 0.86f),
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/**
 * Calm, low-profile ghost action button matching [StopHeaderGhostActionButton]
 * (full 48dp touch target, borderless unless pressed or subtle close disc).
 */
@Composable
internal fun AlertsHeaderGhostButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSubtleBackdrop: Boolean = false,
    spinning: Boolean = false,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "alerts_header_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "alerts_header_spin_angle",
        )
    } else {
        null
    }

    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "alerts_header_tint",
    )
    val backdropFill = when {
        isExpressive && pressed -> cs.secondaryContainer
        isExpressive && showSubtleBackdrop -> cs.surfaceContainerHighest
        isExpressive -> Color.Transparent
        pressed -> Color(0x26FFFFFF)
        showSubtleBackdrop -> Color(0x14FFFFFF)
        else -> Color.Transparent
    }
    val backdropBorder = when {
        isExpressive -> Color.Transparent
        pressed -> Color(0x36FFFFFF)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(backdropFill, CircleShape)
                .then(
                    if (!isExpressive && (pressed || showSubtleBackdrop)) {
                        Modifier
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                            .border(
                                width = 0.85.dp,
                                brush = if (pressed) LiquidGlassBrushes.SubtleCircleActiveRimBrush else LiquidGlassBrushes.SubtleCircleRimBrush,
                                shape = CircleShape,
                            )
                    } else if (backdropBorder != Color.Transparent) {
                        Modifier.border(0.75.dp, backdropBorder, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .liquidGlassSpecularPress(interactionSource, pressAlpha = 0.22f, hoverAlpha = 0.10f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotationState?.value ?: 0f },
            )
        }
    }
}
