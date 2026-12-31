// Arrival countdown chips and timetable entry controls shown inside stop arrival line cards.
package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import java.util.Date

/**
 * The day's timetable, always on screen in the heading of the line. It was the last chip of the arrivals: with three or
 * more of them it sat past the edge, and nothing said it was there (line 4 at Porta Nuova, 27/12/2026).
 */
@Composable
internal fun LineTimetableButton(
    lineCode: String,
    playHaptics: Boolean,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember(lineCode) { MutableInteractionSource() }
    val description = "${stringResource(R.string.cd_open_line_timetable)} ${lineDisplayName(lineCode)}"
    val ink = if (isExpressive) colorScheme.onSurfaceVariant else TextPrimary.copy(alpha = 0.90f)
    val shape = RoundedCornerShape(999.dp)
    // With larger text the destination needs the room more than the word ("Via Bert…" at 1.3 on 360 dp): the clock stays
    val showLabel = LocalDensity.current.fontScale < 1.2f
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .glassInteractive(
                interactionSource,
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .testTag("line_timetable_chip_$lineCode"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(if (isExpressive) colorScheme.surfaceContainerLowest else Color(0x9C151B28), shape)
                .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, shape))
                .liquidGlassSpecularPress(interactionSource)
                .border(
                    width = 0.85.dp,
                    color = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.52f) else Color(0x32FFFFFF),
                    shape = shape,
                )
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(ToBusIcons.Schedule, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
            if (showLabel) {
                Text(
                    text = tr("Orari", "Times"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ink,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
internal fun StopLineTimetableEntryChip(
    lineCode: String,
    accent: Color,
    isTrackedLine: Boolean,
    playHaptics: Boolean = true,
    /** Shown instead of "Timetable", where a heading already says it and every chip is another line. */
    lineLabel: String? = null,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember(lineCode) { MutableInteractionSource() }
    val chipBg = when {
        isExpressive && isDarkSurface -> colorScheme.surfaceContainer
        isExpressive -> colorScheme.surfaceContainerLowest
        isTrackedLine -> accent.copy(alpha = 0.14f)
        else -> Color(0x9C151B28)
    }
    val chipBorder = when {
        isExpressive && isTrackedLine -> colorScheme.primary.copy(alpha = if (isDarkSurface) 0.42f else 0.34f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.52f else 0.46f)
        isTrackedLine -> accent.copy(alpha = 0.44f)
        else -> Color(0x32FFFFFF)
    }
    val tintColor = when {
        isExpressive && isTrackedLine -> colorScheme.primary
        isExpressive -> colorScheme.onSurfaceVariant
        isTrackedLine -> accent
        else -> TextPrimary.copy(alpha = 0.90f)
    }
    val cdText = stringResource(R.string.cd_open_line_timetable)
    val chipShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)

    val glassTimetableRim = remember(isTrackedLine, accent) {
        if (isTrackedLine) {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.30f,
                bottomAccentAlpha = 0.48f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }

    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .glassInteractive(
                interactionSource,
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                onClick = onClick,
            )
            .then(
                if (isExpressive) {
                    Modifier
                        .background(chipBg, chipShape)
                        .border(0.85.dp, chipBorder, chipShape)
                } else {
                    Modifier
                        .clip(chipShape)
                        .background(chipBg, chipShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, chipShape)
                        .liquidGlassSpecularPress(
                            interactionSource = interactionSource,
                            tint = if (isTrackedLine) accent else Color.White,
                        )
                        .border(1.dp, glassTimetableRim, chipShape)
                },
            )
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .semantics { contentDescription = "$cdText ${lineDisplayName(lineCode)}" }
            .testTag("line_timetable_chip_$lineCode"),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = ToBusIcons.Schedule,
                contentDescription = null,
                tint = tintColor,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = lineLabel ?: tr("Orari", "Schedule"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (isExpressive) colorScheme.onSurface else TextPrimary,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = tintColor.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp),
            )
        }
        if (lineLabel == null) {
            Text(
                text = tr("Tabellone", "Timetable"),
                style = MaterialTheme.typography.labelSmall,
                color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
                maxLines = 1,
            )
        }
    }
}

/** The arrival drawn in the colour of live data. Never an estimate: two minutes away it was green too, with "Stimato" written below. */
internal fun isComingNowLive(arrival: StopArrival, nowMillis: Long): Boolean =
    arrival.isRealtime && arrival.minutesUntil(nowMillis) <= 2

@Composable
internal fun StopArrivalChipItem(
    lineCode: String,
    indexInLine: Int,
    arrival: StopArrival,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    playHaptics: Boolean = true,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val mins = arrival.minutesUntil(nowMillis).coerceAtLeast(0)
    val countdownText = when {
        mins <= 0 -> tr("Ora", "Now")
        mins == 1 -> "1 min"
        else -> "$mins min"
    }
    val clockText = remember(arrival.arrivalEpochSeconds, clockFormat) {
        clockFormat.format(Date(arrival.arrivalEpochSeconds * 1000L))
    }
    val isComingNow = isComingNowLive(arrival, nowMillis)
    val isImminentExpressive = isExpressive && isComingNow
    val chipBg = when {
        isImminentExpressive -> colorScheme.primary
        isExpressive && arrival.isRealtime -> colorScheme.primaryContainer
        isExpressive && isDarkSurface -> colorScheme.surfaceContainer
        isExpressive -> colorScheme.surfaceContainerLowest
        arrival.isRealtime -> Color(0xB80E221E)
        else -> Color(0xA8141A26)
    }
    val chipBorder = when {
        isImminentExpressive -> Color.Transparent
        isExpressive && arrival.isRealtime -> colorScheme.primary.copy(alpha = if (isDarkSurface) 0.32f else 0.24f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.48f else 0.45f)
        arrival.isRealtime -> AccentEmerald.copy(alpha = 0.54f)
        else -> Color(0x2CFFFFFF)
    }
    val isReducedMotion = LocalToBusReducedMotion.current
    val countdownColor by animateColorAsState(
        targetValue = when {
            isImminentExpressive -> colorScheme.onPrimary
            isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer
            isExpressive -> colorScheme.onSurface
            isComingNow -> liveEmerald
            else -> TextPrimary
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "arrival_countdown_color",
    )
    val clockColor = when {
        isImminentExpressive -> colorScheme.onPrimary.copy(alpha = 0.80f)
        isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
        else -> TextSubtitle
    }
    val liveStatusTint = when {
        isImminentExpressive -> colorScheme.onPrimary
        isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer
        arrival.isRealtime -> liveEmerald
        else -> TextSubtitle
    }
    val chipInteraction = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)

    val glassArrivalRim = remember(arrival.isRealtime) {
        if (arrival.isRealtime) {
            liquidGlassTintedRimBrush(
                accent = AccentEmerald,
                topWhiteAlpha = 0.58f,
                midAccentAlpha = 0.36f,
                bottomAccentAlpha = 0.54f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }

    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .glassInteractive(
                chipInteraction,
                hapticKind = if (playHaptics) LightHapticKind.TAP_SOFT else null,
                onClick = onClick,
            )
            .then(
                if (isExpressive) {
                    Modifier
                        .background(chipBg, chipShape)
                        .then(
                            if (chipBorder == Color.Transparent) {
                                Modifier
                            } else {
                                Modifier.border(0.85.dp, chipBorder, chipShape)
                            },
                        )
                } else {
                    Modifier
                        .clip(chipShape)
                        .background(chipBg, chipShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, chipShape)
                        .liquidGlassSpecularPress(
                            interactionSource = chipInteraction,
                            tint = if (arrival.isRealtime) AccentEmerald else Color.White,
                        )
                        .border(1.dp, glassArrivalRim, chipShape)
                },
            )
            .padding(horizontal = if (isExpressive) 11.dp else 10.dp, vertical = 7.dp)
            .testTag("arrival_chip_${lineCode}_$indexInLine"),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            AnimatedContent(
                targetState = countdownText,
                transitionSpec = {
                    if (isReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(160)) + slideInVertically(tween(180)) { -it / 3 })
                            .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(140)) { it / 3 })
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "arrival_countdown_tick",
            ) { label ->
                Text(
                    text = label,
                    // The minutes are what one looks for: a step larger than the destination beside them
                    style = (if (isExpressive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge)
                        .copy(fontSize = 17.sp, lineHeight = 21.sp),
                    color = countdownColor,
                )
            }
            Text(
                text = clockText,
                style = MaterialTheme.typography.labelSmall,
                color = clockColor,
            )
        }
        val linkedVid = arrival.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
        val canLocateLive = arrival.isRealtime && linkedVid != null
        val statusLabel = when {
            arrival.isRealtime && linkedVid != null -> "Live · #$linkedVid"
            arrival.isRealtime -> "Live"
            else -> tr("Stimato", "Sched.")
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isImminentExpressive || (isExpressive && arrival.isRealtime)) 6.dp else 5.dp)
                    .background(
                        color = liveStatusTint,
                        shape = CircleShape,
                    ),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = liveStatusTint,
            )
            if (canLocateLive) {
                val isTramLine = isTurinTramLine(lineCode)
                Icon(
                    imageVector = ToBusIcons.MyLocation,
                    contentDescription = if (isTramLine) {
                        tr("Mostra tram sulla mappa", "Locate tram on map")
                    } else {
                        tr("Mostra bus sulla mappa", "Locate bus on map")
                    },
                    tint = liveStatusTint.copy(alpha = 0.88f),
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}
