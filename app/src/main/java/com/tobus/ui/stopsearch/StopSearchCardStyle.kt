// Shared colors, shapes, style cache, and cached-shader card modifiers for stop search rows and hubs.
package com.tobus.ui.stopsearch

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassRim
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

internal val HubCardShape = RoundedCornerShape(18.dp)

internal val PoleCodePillShape = RoundedCornerShape(7.dp)

private val RawHubCardFill = Color(0xFF141925)

private val RawHubCardExpandedFill = Color(0xFF192132)

private val RawHubCardSelectedFill = Color(0xFF1D273B)

private val RawHubCardBorderIdle = Color(0x26FFFFFF)

private val RawHubDividerColor = Color(0x18FFFFFF)

internal val HubCardFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else RawHubCardFill

internal val HubCardExpandedFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHighest else RawHubCardExpandedFill

internal val HubCardBorderIdle: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubCardBorderIdle

internal val HubDividerColor: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubDividerColor

internal val MetroChipFill = Color(0x2EFF4D67)

internal val MetroChipBorder = Color(0x66FF4D67)

private val MetroChipText = Color(0xFFFFC0C9)

private val MetroChipTextLight = Color(0xFFB4233C)

internal val TramChipFill = Color(0x2260A5FA)

internal val TramChipBorder = Color(0x5260A5FA)

private val TramChipText = Color(0xFFCDE3FF)

private val TramChipTextLight = Color(0xFF1D4ED8)

private val RawRegularChipFill = Color(0x14FFFFFF)

private val RawRegularChipBorder = Color(0x1EFFFFFF)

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
    val hubCardSelectedFill: Color,
    val hubCardBorderIdle: Color,
    val hubDividerColor: Color,
    val polePillFill: Color,
    val polePillBorder: Color,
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
                hubCardSelectedFill = if (isExpressive) colorScheme.secondaryContainer.copy(alpha = 0.55f) else RawHubCardSelectedFill,
                hubCardBorderIdle = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubCardBorderIdle,
                hubDividerColor = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.45f) else RawHubDividerColor,
                polePillFill = if (isExpressive) colorScheme.surfaceContainerHighest else Color(0x16FFFFFF),
                polePillBorder = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.48f) else Color(0x1EFFFFFF),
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
 * Zero-clip, cached-shader Liquid Glass / Material Expressive card chrome engineered for locked
 * 90/120fps scrolling:
 * - Zero `.clip(shape)` hardware outline masks on scrolling cards.
 * - Caches vertical sheen and specular rim gradients inside `drawWithCache` (zero per-frame
 *   Brush or Stroke allocations).
 *
 * [presence] fades the whole card: 0 draws nothing, as for the plain rows of the stop search.
 */
internal fun Modifier.cachedGlassCardSurface(
    shape: Shape,
    baseFill: Color,
    rimColor: Color,
    isExpressive: Boolean,
    topSheenAlpha: Float = 0.085f,
    presence: Float = 1f,
): Modifier = this.drawWithCache {
    if (presence <= 0f) return@drawWithCache onDrawBehind {}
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
        glassRim(
            lit = Color.White.copy(alpha = (rimColor.alpha * 1.45f).coerceIn(0.30f, 0.68f)),
            side = rimColor.copy(alpha = rimColor.alpha * 0.8f),
            thrown = Color.White.copy(alpha = (rimColor.alpha * 0.7f).coerceIn(0.12f, 0.34f)),
        )
    } else {
        null
    }

    onDrawBehind {
        if (roundedRadius != null) {
            drawRoundRect(color = baseFill, cornerRadius = roundedRadius, alpha = presence)
            if (sheenBrush != null) {
                drawRoundRect(brush = sheenBrush, cornerRadius = roundedRadius, alpha = presence)
            }
            if (rimBrush != null) {
                drawRoundRect(brush = rimBrush, cornerRadius = roundedRadius, style = stroke, alpha = presence)
            } else {
                drawRoundRect(color = rimColor, cornerRadius = roundedRadius, style = stroke, alpha = presence)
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

/** Hairline under a plain row of the stop search, fading out while the row turns into a card. */
internal fun Modifier.stopRowHairline(color: Color, presence: Float = 1f): Modifier = drawBehind {
    val inset = 13.dp.toPx()
    drawLine(
        color = color,
        start = Offset(inset, size.height),
        end = Offset(size.width - inset, size.height),
        strokeWidth = 1.dp.toPx(),
        alpha = presence,
    )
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
