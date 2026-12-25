package com.tobus.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.data.model.foldForSearch
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TransitStop
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Locale

internal val HubCardShape = RoundedCornerShape(18.dp)
internal val PoleCodePillShape = RoundedCornerShape(7.dp)

private val RawHubCardFill = Color(0xFF141925)
private val RawHubCardExpandedFill = Color(0xFF192132)
private val RawHubCardHighlightFill = Color(0xFF181F2E)
private val RawHubCardSelectedFill = Color(0xFF1D273B)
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

/**
 * Hoisted immutable style, typography, brush, and pixel-metric cache shared across all
 * scrolling stop cards and line badges in a Stops tab so individual LazyColumn rows perform
 * zero redundant CompositionLocal reads and zero Stroke/Brush allocations during 120Hz flings.
 */
@Immutable
internal class StopCardStyleCache(
    val isExpressive: Boolean,
    val isDarkSurface: Boolean,
    val isReducedMotion: Boolean,
    val primaryAccent: Color,
    val onPrimaryAccent: Color,
    val secondaryAccent: Color,
    val onSecondaryAccent: Color,
    val textPrimary: Color,
    val textBody: Color,
    val textSubtitle: Color,
    val textTertiary: Color,
    val titleMediumStyle: TextStyle,
    val bodyMediumStyle: TextStyle,
    val bodySmallStyle: TextStyle,
    val labelSmallStyle: TextStyle,
    val hubCardFill: Color,
    val hubCardExpandedFill: Color,
    val hubCardHighlightFill: Color,
    val hubCardSelectedFill: Color,
    val hubCardBorderIdle: Color,
    val hubDividerColor: Color,
    val polePillFill: Color,
    val polePillBorder: Color,
    val chevronIdleBg: Color,
    val chevronIdleBorder: Color,
    val idleStarColor: Color,
    val railLineColor: Color,
    val subDividerColor: Color,
    val regularChipFill: Color,
    val regularChipBorder: Color,
    val metroChipText: Color,
    val tramChipText: Color,
    val favoriteChipFill: Color,
    val favoriteChipBorder: Color,
    val oneDpStroke: Stroke,
    val chipCornerRegular: CornerRadius,
    val chipCornerCompact: CornerRadius,
    val polePillCorner: CornerRadius,
    val emblemCorner: CornerRadius,
    val emblemPrimaryBrush: Brush,
    val emblemSecondaryBrush: Brush,
    val starBoxPx: Float,
)

@Composable
internal fun rememberStopCardStyleCache(): StopCardStyleCache {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val textPrimary = TextPrimary
    val textBody = TextBody
    val textSubtitle = TextSubtitle
    val textTertiary = TextTertiary
    val density = LocalDensity.current

    return remember(
        isExpressive,
        isDarkSurface,
        isReducedMotion,
        colorScheme,
        typography,
        primaryAccent,
        onPrimaryAccent,
        secondaryAccent,
        onSecondaryAccent,
        textPrimary,
        textBody,
        textSubtitle,
        textTertiary,
        density,
    ) {
        with(density) {
            val oneDp = 1.dp.toPx()
            val chipRegularR = 7.5.dp.toPx()
            val chipCompactR = 6.dp.toPx()
            val polePillR = 7.dp.toPx()
            val emblemR = 12.dp.toPx()
            StopCardStyleCache(
                isExpressive = isExpressive,
                isDarkSurface = isDarkSurface,
                isReducedMotion = isReducedMotion,
                primaryAccent = primaryAccent,
                onPrimaryAccent = onPrimaryAccent,
                secondaryAccent = secondaryAccent,
                onSecondaryAccent = onSecondaryAccent,
                textPrimary = textPrimary,
                textBody = textBody,
                textSubtitle = textSubtitle,
                textTertiary = textTertiary,
                titleMediumStyle = typography.titleMedium,
                bodyMediumStyle = typography.bodyMedium,
                bodySmallStyle = typography.bodySmall,
                labelSmallStyle = typography.labelSmall,
                hubCardFill = if (isExpressive) colorScheme.surfaceContainerHigh else RawHubCardFill,
                hubCardExpandedFill = if (isExpressive) colorScheme.surfaceContainerHighest else RawHubCardExpandedFill,
                hubCardHighlightFill = if (isExpressive) colorScheme.surfaceContainerHighest else RawHubCardHighlightFill,
                hubCardSelectedFill = if (isExpressive) colorScheme.secondaryContainer.copy(alpha = 0.55f) else RawHubCardSelectedFill,
                hubCardBorderIdle = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubCardBorderIdle,
                hubDividerColor = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubDividerColor,
                polePillFill = if (isExpressive) colorScheme.surfaceContainerHighest else Color(0x16FFFFFF),
                polePillBorder = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.48f) else Color(0x1EFFFFFF),
                chevronIdleBg = if (isExpressive) colorScheme.surfaceContainerHighest else Color(0x24FFFFFF),
                chevronIdleBorder = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x3AFFFFFF),
                idleStarColor = if (isExpressive) colorScheme.onSurfaceVariant.copy(alpha = 0.50f) else Color(0x55FFFFFF),
                railLineColor = if (isExpressive) colorScheme.outlineVariant else Color(0x28FFFFFF),
                subDividerColor = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else Color(0x12FFFFFF),
                regularChipFill = if (isExpressive) colorScheme.surfaceContainerHighest else RawRegularChipFill,
                regularChipBorder = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else RawRegularChipBorder,
                metroChipText = if (isDarkSurface) MetroChipText else MetroChipTextLight,
                tramChipText = if (isDarkSurface) TramChipText else TramChipTextLight,
                favoriteChipFill = primaryAccent.copy(alpha = 0.14f),
                favoriteChipBorder = primaryAccent.copy(alpha = 0.55f),
                oneDpStroke = Stroke(width = oneDp),
                chipCornerRegular = CornerRadius(chipRegularR, chipRegularR),
                chipCornerCompact = CornerRadius(chipCompactR, chipCompactR),
                polePillCorner = CornerRadius(polePillR, polePillR),
                emblemCorner = CornerRadius(emblemR, emblemR),
                emblemPrimaryBrush = Brush.linearGradient(
                    colors = listOf(primaryAccent.copy(alpha = 0.26f), primaryAccent.copy(alpha = 0.08f)),
                ),
                emblemSecondaryBrush = Brush.linearGradient(
                    colors = listOf(secondaryAccent.copy(alpha = 0.26f), secondaryAccent.copy(alpha = 0.08f)),
                ),
                starBoxPx = 32.dp.toPx(),
            )
        }
    }
}

/**
 * Single-pass wrap layout for compact transit line chips inside scrolling stop cards.
 * Eliminates the intrinsic measurement overhead of Material/Foundation FlowRow during 120Hz flings.
 */
@Composable
internal fun FastWrapChipRow(
    horizontalSpacing: Dp,
    verticalSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(constraints.minWidth, constraints.minHeight) {}
        }
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxWidth = constraints.maxWidth
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val placeables = ArrayList<Placeable>(measurables.size)
        val xPositions = IntArray(measurables.size)
        val yPositions = IntArray(measurables.size)

        var cursorX = 0
        var cursorY = 0
        var rowHeight = 0
        var usedWidth = 0

        for (i in measurables.indices) {
            val p = measurables[i].measure(childConstraints)
            placeables.add(p)
            if (cursorX > 0 && cursorX + p.width > maxWidth) {
                cursorX = 0
                cursorY += rowHeight + vGap
                rowHeight = 0
            }
            xPositions[i] = cursorX
            yPositions[i] = cursorY
            cursorX += p.width
            if (cursorX > usedWidth) usedWidth = cursorX
            cursorX += hGap
            if (p.height > rowHeight) rowHeight = p.height
        }

        val totalWidth = usedWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
        val totalHeight = (cursorY + rowHeight).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(totalWidth, totalHeight) {
            for (i in placeables.indices) {
                placeables[i].placeRelative(xPositions[i], yPositions[i])
            }
        }
    }
}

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
 * Zero-clip, cached-shader Liquid Glass / Material Expressive card chrome engineered for locked
 * 90/120fps scrolling:
 * - Zero `.clip(shape)` hardware outline masks on scrolling cards.
 * - Caches vertical sheen and specular rim gradients inside `drawWithCache` (zero per-frame
 *   Brush or Stroke allocations).
 */
internal fun Modifier.cachedGlassCardSurface(
    shape: Shape,
    baseFill: Color,
    rimColor: Color,
    isExpressive: Boolean,
    topSheenAlpha: Float = 0.085f,
): Modifier = this.drawWithCache {
    val stroke = Stroke(width = 1.dp.toPx())
    val roundedRadius = if (shape is RoundedCornerShape) {
        val raw = shape.topStart.toPx(size, this)
        val clamped = raw.coerceAtMost(minOf(size.width, size.height) * 0.5f)
        CornerRadius(clamped, clamped)
    } else {
        null
    }
    val fallbackOutline = if (roundedRadius == null) {
        shape.createOutline(size, layoutDirection, this)
    } else {
        null
    }
    val sheenBrush = if (!isExpressive && topSheenAlpha > 0f && size.height > 0f) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = (topSheenAlpha * 1.15f).coerceAtMost(0.22f)),
                0.36f to Color.White.copy(alpha = topSheenAlpha * 0.24f),
                0.68f to Color.Transparent,
            ),
            startY = 0f,
            endY = size.height,
        )
    } else {
        null
    }
    val rimBrush = if (!isExpressive) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = (rimColor.alpha * 1.18f).coerceIn(0.24f, 0.56f)),
                rimColor,
                rimColor.copy(alpha = (rimColor.alpha * 0.45f).coerceIn(0.08f, 0.45f)),
            ),
            startY = 0f,
            endY = size.height,
        )
    } else {
        null
    }

    onDrawBehind {
        if (roundedRadius != null) {
            drawRoundRect(color = baseFill, cornerRadius = roundedRadius)
            if (sheenBrush != null) {
                drawRoundRect(brush = sheenBrush, cornerRadius = roundedRadius)
            }
            if (rimBrush != null) {
                drawRoundRect(brush = rimBrush, cornerRadius = roundedRadius, style = stroke)
            } else {
                drawRoundRect(color = rimColor, cornerRadius = roundedRadius, style = stroke)
            }
        } else if (fallbackOutline != null) {
            drawOutline(outline = fallbackOutline, color = baseFill)
            if (sheenBrush != null) {
                drawOutline(outline = fallbackOutline, brush = sheenBrush)
            }
            if (rimBrush != null) {
                drawOutline(outline = fallbackOutline, brush = rimBrush, style = stroke)
            } else {
                drawOutline(outline = fallbackOutline, color = rimColor, style = stroke)
            }
        }
    }
}

/**
 * Composable wrapper over [cachedGlassCardSurface] for call sites that do not hold a hoisted
 * [StopCardStyleCache].
 */
@Composable
internal fun Modifier.liquidGlassCardSurface(
    shape: Shape,
    baseFill: Color,
    rimColor: Color,
    topSheenAlpha: Float = 0.085f,
): Modifier = cachedGlassCardSurface(
    shape = shape,
    baseFill = baseFill,
    rimColor = rimColor,
    isExpressive = ToBusThemeTokens.isExpressive,
    topSheenAlpha = topSheenAlpha,
)

/**
 * Highlights query tokens inside a stop name so users scan matching results effortlessly.
 */
internal fun buildHighlightedStopTitle(
    title: String,
    highlightTokens: List<String>,
    highlightColor: Color,
): AnnotatedString {
    if (highlightTokens.isEmpty()) return AnnotatedString(title)
    // Compared as the search does ("cirie" lights up "Ciriè"); [origin] leads each letter back to its place in the title
    val folded = StringBuilder(title.length)
    val origin = ArrayList<Int>(title.length)
    title.forEachIndexed { i, ch ->
        for (plain in foldForSearch(ch.toString())) {
            folded.append(plain)
            origin.add(i)
        }
    }
    return buildAnnotatedString {
        append(title)
        for (rawTok in highlightTokens) {
            val token = foldForSearch(rawTok.trim())
            if (token.length < 2) continue
            var idx = folded.indexOf(token)
            while (idx >= 0) {
                val last = idx + token.length - 1
                addStyle(
                    style = SpanStyle(
                        color = highlightColor,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    start = origin[idx],
                    end = origin[last] + 1,
                )
                idx = folded.indexOf(token, last + 1)
            }
        }
    }
}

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
    var showAllPoles by remember(hub.groupKey, hub.poles.size) { mutableStateOf(false) }
    var selectedHubLine by remember(hub.groupKey) { mutableStateOf<String?>(null) }
    var hasToggled by remember(hub.groupKey) { mutableStateOf(false) }

    val targetCardFill = when {
        isExpanded -> styleCache.hubCardExpandedFill
        hub.hasActiveLine || hub.hasQueryLineMatch -> styleCache.hubCardHighlightFill
        else -> styleCache.hubCardFill
    }
    val targetCardBorder = when {
        isExpanded -> accentTint.copy(alpha = 0.50f)
        hub.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.44f)
        hub.hasActiveLine -> primaryAccent.copy(alpha = 0.36f)
        else -> styleCache.hubCardBorderIdle
    }
    val shouldAnimateCard = hasToggled && !styleCache.isReducedMotion
    val cardFill = if (shouldAnimateCard) {
        val animFill by animateColorAsState(
            targetValue = targetCardFill,
            animationSpec = tween(durationMillis = 190),
            label = "hub_card_fill",
        )
        animFill
    } else {
        targetCardFill
    }
    val cardBorder = if (shouldAnimateCard) {
        val animBorder by animateColorAsState(
            targetValue = targetCardBorder,
            animationSpec = tween(durationMillis = 190),
            label = "hub_card_border",
        )
        animBorder
    } else {
        targetCardBorder
    }

    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = if (isExpanded) 0.11f else 0.075f,
            ),
    ) {
        // Header + collapsed line preview share one generous clickable target so tapping
        // anywhere on a collapsed hub card immediately expands its physical poles.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = null,
                    indication = null,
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
                    .heightIn(min = 62.dp)
                    .padding(start = 13.dp, end = 12.dp, top = 11.dp, bottom = if (isExpanded) 10.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                StopHubEmblem(
                    isMultiPole = true,
                    accentColor = accentTint,
                    hasFavorite = hub.hasFavoriteStop,
                    styleCache = styleCache,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = titleAnnotated,
                        style = styleCache.titleMediumStyle,
                        color = styleCache.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val poleBadgeBg = accentTint.copy(alpha = 0.15f)
                        val poleBadgeBorder = accentTint.copy(alpha = 0.25f)
                        Text(
                            text = formatPoleCountLabel(hub.poles.size),
                            style = styleCache.labelSmallStyle,
                            color = accentTint,
                            modifier = Modifier
                                .drawBehind {
                                    drawRoundRect(color = poleBadgeBg, cornerRadius = styleCache.polePillCorner)
                                    drawRoundRect(
                                        color = poleBadgeBorder,
                                        cornerRadius = styleCache.polePillCorner,
                                        style = styleCache.oneDpStroke,
                                    )
                                }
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
                                style = styleCache.labelSmallStyle,
                                color = styleCache.textSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (hub.totalDistinctLines > 0) {
                            Text(
                                text = formatLineCountLabel(hub.totalDistinctLines),
                                style = styleCache.labelSmallStyle,
                                color = styleCache.textSubtitle,
                            )
                        }
                    }
                }

                val targetChevronBg = if (isExpanded) accentTint.copy(alpha = 0.16f) else styleCache.chevronIdleBg
                val targetChevronBorder = if (isExpanded) accentTint.copy(alpha = 0.36f) else styleCache.chevronIdleBorder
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
                                .padding(start = 60.dp, end = 14.dp, bottom = 11.dp),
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
                            .padding(start = 60.dp, end = 14.dp, bottom = 11.dp),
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
                            .cachedGlassCardSurface(
                                shape = RoundedCornerShape(11.dp),
                                baseFill = if (styleCache.isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0x14FFFFFF),
                                rimColor = if (styleCache.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x22FFFFFF),
                                isExpressive = styleCache.isExpressive,
                                topSheenAlpha = 0f,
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
                        indication = null,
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
                        indication = null,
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

    val cardFill = when {
        isSelected -> styleCache.hubCardSelectedFill
        hub.hasActiveLine || hub.hasQueryLineMatch -> styleCache.hubCardHighlightFill
        else -> styleCache.hubCardFill
    }
    val cardBorder = when {
        isSelected -> accentTint.copy(alpha = 0.65f)
        hub.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.38f)
        hub.hasActiveLine -> primaryAccent.copy(alpha = 0.32f)
        else -> styleCache.hubCardBorderIdle
    }
    val titleAnnotated = remember(hub.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(hub.displayName, highlightTokens, secondaryAccent)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = if (isSelected) 0.13f else 0.07f,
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
            .clickable(
                interactionSource = null,
                indication = null,
            ) {
                performLightHaptic(view, LightHapticKind.TAP_SOFT)
                onSelectHub()
            }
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
            StopHubEmblem(
                isMultiPole = true,
                accentColor = accentTint,
                hasFavorite = hub.hasFavoriteStop,
                styleCache = styleCache,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = titleAnnotated,
                    style = styleCache.titleMediumStyle,
                    color = styleCache.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val poleBadgeBg = accentTint.copy(alpha = 0.15f)
                    val poleBadgeBorder = accentTint.copy(alpha = 0.25f)
                    Text(
                        text = formatPoleCountLabel(hub.poles.size),
                        style = styleCache.labelSmallStyle,
                        color = accentTint,
                        modifier = Modifier
                            .drawBehind {
                                drawRoundRect(color = poleBadgeBg, cornerRadius = styleCache.polePillCorner)
                                drawRoundRect(
                                    color = poleBadgeBorder,
                                    cornerRadius = styleCache.polePillCorner,
                                    style = styleCache.oneDpStroke,
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                    )
                    if (hub.distanceLabel != null) {
                        Text(
                            text = if (hub.walkMinutesLabel != null) {
                                "${hub.distanceLabel} · ${hub.walkMinutesLabel}"
                            } else {
                                hub.distanceLabel
                            },
                            style = styleCache.labelSmallStyle,
                            color = styleCache.textSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (hub.totalDistinctLines > 0) {
                        Text(
                            text = formatLineCountLabel(hub.totalDistinctLines),
                            style = styleCache.labelSmallStyle,
                            color = styleCache.textSubtitle,
                        )
                    }
                }
            }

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
                    .fillMaxWidth()
                    .padding(start = 46.dp),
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
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val view = LocalView.current
    val primaryAccent = styleCache.primaryAccent
    val secondaryAccent = styleCache.secondaryAccent
    val accentTint = if (pole.hasActiveLine) primaryAccent else secondaryAccent
    val cardFill = when {
        isHighlightedSelection -> styleCache.hubCardSelectedFill
        pole.hasActiveLine || pole.hasQueryLineMatch -> styleCache.hubCardHighlightFill
        else -> styleCache.hubCardFill
    }
    val cardBorder = when {
        isHighlightedSelection -> accentTint.copy(alpha = 0.62f)
        pole.hasQueryLineMatch -> secondaryAccent.copy(alpha = 0.44f)
        pole.hasActiveLine -> primaryAccent.copy(alpha = 0.36f)
        else -> styleCache.hubCardBorderIdle
    }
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
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = cardFill,
                rimColor = cardBorder,
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = if (isHighlightedSelection) 0.12f else 0.075f,
            )
            .clickable(
                interactionSource = null,
                indication = null,
            ) { onSelect(pole.entry) }
            .padding(start = 13.dp, end = 4.dp, top = 11.dp, bottom = 11.dp)
            .testTag("stop_search_item_${pole.entry.stopId}"),
        verticalAlignment = Alignment.Top,
    ) {
        StopHubEmblem(
            isMultiPole = false,
            accentColor = accentTint,
            hasFavorite = pole.isFavoriteStop,
            styleCache = styleCache,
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
                    style = styleCache.titleMediumStyle,
                    color = styleCache.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (pole.distanceLabel != null) {
                    Text(
                        text = pole.distanceLabel,
                        style = styleCache.labelSmallStyle,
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
                PoleCodeMicroPill(code = pole.entry.stopCode, styleCache = styleCache)
                if (pole.focusLineCode != null && pole.focusLineTier != null && pole.primaryDirectionLabel != null) {
                    StopLineChipBadge(
                        chip = StopLineChipData(pole.focusLineCode, pole.focusLineTier),
                        compact = true,
                        styleCache = styleCache,
                    )
                }
                if (pole.primaryDirectionLabel != null) {
                    val isSelfTerminus = pole.primaryDirectionLabel.trim().equals(
                        pole.entry.name.trim(),
                        ignoreCase = true,
                    )
                    Text(
                        text = if (isSelfTerminus) tr("Capolinea", "Terminus") else "→ ${pole.primaryDirectionLabel}",
                        style = styleCache.bodySmallStyle,
                        color = if (isSelfTerminus) primaryAccent else styleCache.textBody,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else if (pole.isCapolinea) {
                    Text(
                        text = tr("Capolinea", "Terminus"),
                        style = styleCache.labelSmallStyle,
                        color = primaryAccent,
                    )
                }
            }

            if (remainingLines.isNotEmpty() || pole.overflowLineCount > 0) {
                FastWrapChipRow(
                    horizontalSpacing = 5.dp,
                    verticalSpacing = 5.dp,
                ) {
                    for (chip in remainingLines) {
                        StopLineChipBadge(chip = chip, styleCache = styleCache)
                    }
                    if (pole.overflowLineCount > 0) {
                        StopLineOverflowPill(count = pole.overflowLineCount, styleCache = styleCache)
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
            styleCache = styleCache,
        )
    }
}

@Composable
internal fun StopHubEmblem(
    isMultiPole: Boolean,
    accentColor: Color,
    hasFavorite: Boolean,
    modifier: Modifier = Modifier,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val emblemBrush = if (accentColor == styleCache.primaryAccent) {
        styleCache.emblemPrimaryBrush
    } else {
        styleCache.emblemSecondaryBrush
    }
    val borderColor = accentColor.copy(alpha = 0.36f)
    val favDotColor = styleCache.primaryAccent
    Box(
        modifier = modifier
            .size(36.dp)
            .drawBehind {
                drawRoundRect(brush = emblemBrush, cornerRadius = styleCache.emblemCorner)
                drawRoundRect(
                    color = borderColor,
                    cornerRadius = styleCache.emblemCorner,
                    style = styleCache.oneDpStroke,
                )
                if (isMultiPole) {
                    val pad = 7.dp.toPx()
                    drawCircle(
                        color = accentColor,
                        radius = 3.dp.toPx(),
                        center = Offset(size.width - pad, size.height - pad),
                    )
                } else if (hasFavorite) {
                    val pad = 7.dp.toPx()
                    drawCircle(
                        color = favDotColor,
                        radius = 3.dp.toPx(),
                        center = Offset(size.width - pad, pad),
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Place,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun PoleCodeMicroPill(
    code: String,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    Text(
        text = "#$code",
        style = styleCache.labelSmallStyle,
        color = styleCache.textSubtitle,
        modifier = Modifier
            .drawBehind {
                drawRoundRect(color = styleCache.polePillFill, cornerRadius = styleCache.polePillCorner)
                drawRoundRect(
                    color = styleCache.polePillBorder,
                    cornerRadius = styleCache.polePillCorner,
                    style = styleCache.oneDpStroke,
                )
            }
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun StopLineChipBadge(
    chip: StopLineChipData,
    compact: Boolean = false,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val fillColor: Color
    val borderColor: Color
    val textColor: Color
    val weight: FontWeight

    when (chip.tier) {
        StopLineChipTier.QUERY_MATCH -> {
            fillColor = styleCache.secondaryAccent
            borderColor = styleCache.secondaryAccent
            textColor = styleCache.onSecondaryAccent
            weight = FontWeight.Bold
        }
        StopLineChipTier.ACTIVE -> {
            fillColor = styleCache.primaryAccent
            borderColor = styleCache.primaryAccent
            textColor = styleCache.onPrimaryAccent
            weight = FontWeight.Bold
        }
        StopLineChipTier.FAVORITE -> {
            fillColor = styleCache.favoriteChipFill
            borderColor = styleCache.favoriteChipBorder
            textColor = styleCache.textPrimary
            weight = FontWeight.SemiBold
        }
        StopLineChipTier.METRO -> {
            fillColor = MetroChipFill
            borderColor = MetroChipBorder
            textColor = styleCache.metroChipText
            weight = FontWeight.Bold
        }
        StopLineChipTier.TRAM -> {
            fillColor = TramChipFill
            borderColor = TramChipBorder
            textColor = styleCache.tramChipText
            weight = FontWeight.Medium
        }
        StopLineChipTier.REGULAR -> {
            fillColor = styleCache.regularChipFill
            borderColor = styleCache.regularChipBorder
            textColor = styleCache.textBody
            weight = FontWeight.Medium
        }
    }

    val corner = if (compact) styleCache.chipCornerCompact else styleCache.chipCornerRegular
    Text(
        text = lineDisplayName(chip.code),
        style = styleCache.labelSmallStyle,
        fontWeight = weight,
        color = textColor,
        modifier = Modifier
            .drawBehind {
                drawRoundRect(color = fillColor, cornerRadius = corner)
                drawRoundRect(color = borderColor, cornerRadius = corner, style = styleCache.oneDpStroke)
            }
            .padding(
                horizontal = if (compact) 5.5.dp else 7.dp,
                vertical = if (compact) 1.5.dp else 2.dp,
            ),
    )
}

@Composable
internal fun StopLineOverflowPill(
    count: Int,
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    Text(
        text = "+$count",
        style = styleCache.labelSmallStyle,
        color = styleCache.textTertiary,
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
    styleCache: StopCardStyleCache = rememberStopCardStyleCache(),
) {
    val starColor = if (isFavorite) styleCache.primaryAccent else styleCache.idleStarColor
    val starCd = if (isFavorite) {
        tr("Rimuovi $stopName dai preferiti", "Remove $stopName from favorites")
    } else {
        tr("Salva $stopName nei preferiti", "Save $stopName to favorites")
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .drawBehind {
                val dx = (size.width - styleCache.starBoxPx) * 0.5f
                val dy = (size.height - styleCache.starBoxPx) * 0.5f
                translate(left = dx, top = dy) {
                    drawPath(
                        path = starPath,
                        color = starColor,
                        style = if (isFavorite) Fill else starOutlineStroke,
                    )
                }
            }
            .semantics { contentDescription = starCd }
            .testTag("stop_fav_toggle_$stopId"),
    )
}
