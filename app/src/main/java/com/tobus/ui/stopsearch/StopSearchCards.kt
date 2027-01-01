package com.tobus.ui.stopsearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.PressScale
import com.tobus.ui.foundation.pressSquish
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.performLightHaptic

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
    val titleAnnotated = remember(pole.entry.displayName, highlightTokens, secondaryAccent) {
        buildHighlightedStopTitle(pole.entry.displayName, highlightTokens, secondaryAccent)
    }
    val remainingLines = remember(pole) {
        StopSearchGrouping.remainingLinesWithoutFocus(pole)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .stopRowHairline(styleCache.hubDividerColor, presence = if (isHighlightedSelection) 0f else 1f)
            .clickable(
                interactionSource = null,
                indication = pressSquish(PressScale.ROW),
            ) { onSelect(pole.entry) }
            .cachedGlassCardSurface(
                shape = HubCardShape,
                baseFill = styleCache.hubCardSelectedFill,
                rimColor = accentTint.copy(alpha = 0.62f),
                isExpressive = styleCache.isExpressive,
                topSheenAlpha = 0.12f,
                presence = if (isHighlightedSelection) 1f else 0f,
            )
            .padding(start = 13.dp, end = 4.dp, top = 11.dp, bottom = 11.dp)
            .testTag("stop_search_item_${pole.entry.stopId}"),
        verticalAlignment = Alignment.Top,
    ) {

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
