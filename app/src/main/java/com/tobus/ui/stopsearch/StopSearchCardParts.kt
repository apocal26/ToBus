// Reusable building blocks for stop search cards: chip wrap layout, query highlight, line/pole badges, and favorite toggle.
package com.tobus.ui.stopsearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.foldForSearch
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish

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
                indication = pressSquish(PressScale.ICON),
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
