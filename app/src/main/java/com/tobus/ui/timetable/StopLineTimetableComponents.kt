package com.tobus.ui.timetable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassRim
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal data class TimetableHourGroup(
    val key: String,
    val hourOfDay: Int,
    val isPostMidnight: Boolean,
    val departures: List<ScheduledStopDeparture>,
    val hasUpcoming: Boolean,
    val isNextActiveHour: Boolean,
)

private val RomeTimeZone: TimeZone = TimeZone.getTimeZone("Europe/Rome")
private val FloatingCapsuleShape = RoundedCornerShape(28.dp)
private val ActiveHourCardShape = RoundedCornerShape(20.dp)
private val TimeCellShape = RoundedCornerShape(14.dp)
private val JumpChipShape = RoundedCornerShape(999.dp)

private val NormalCellFillBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x1CFFFFFF),
        Color(0x0EFFFFFF),
    ),
)
private val NormalCellBorderBrush = glassRim(lit = Color(0x34FFFFFF), side = Color(0x0BFFFFFF), thrown = Color(0x16FFFFFF))
private val SelectedCellSpecularBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x38FFFFFF),
        Color.Transparent,
    ),
)

/**
 * Groups chronologically sorted departures into clean hour blocks (`05`, `06`, ..., `23`, `00 notte`),
 * keeping early-morning `00:xx` runs (before 04:00) distinct from end-of-day post-midnight `00:xx` runs.
 */
internal fun buildTimetableHourGroups(
    departures: List<ScheduledStopDeparture>,
    isToday: Boolean,
    nowSec: Long,
    includePast: Boolean,
    nextUpcomingEpochSec: Long?,
): List<TimetableHourGroup> {
    if (departures.isEmpty()) return emptyList()
    val filtered = if (isToday && !includePast) {
        departures.filter { it.epochSeconds >= nowSec - 60L }
    } else {
        departures
    }
    if (filtered.isEmpty()) return emptyList()

    val orderedGroups = LinkedHashMap<String, MutableList<ScheduledStopDeparture>>(24)
    for (dep in filtered) {
        val bucketKey = "${if (dep.isPostMidnight) "1" else "0"}_${dep.hourOfDay}"
        orderedGroups.getOrPut(bucketKey) { ArrayList(8) }.add(dep)
    }

    return orderedGroups.entries.map { (bucketKey, items) ->
        val first = items.first()
        val hasUpcoming = !isToday || items.any { it.epochSeconds >= nowSec - 60L }
        val isNextActiveHour = nextUpcomingEpochSec != null &&
            items.any { it.epochSeconds == nextUpcomingEpochSec }
        TimetableHourGroup(
            key = bucketKey,
            hourOfDay = first.hourOfDay,
            isPostMidnight = first.isPostMidnight,
            departures = items,
            hasUpcoming = hasUpcoming,
            isNextActiveHour = isNextActiveHour,
        )
    }
}

internal fun formatTimetableDateLabel(timetable: StopLineDayTimetable): String {
    val dow = when (timetable.dayOfWeekCalendar) {
        Calendar.MONDAY -> tr("Lunedì", "Monday")
        Calendar.TUESDAY -> tr("Martedì", "Tuesday")
        Calendar.WEDNESDAY -> tr("Mercoledì", "Wednesday")
        Calendar.THURSDAY -> tr("Giovedì", "Thursday")
        Calendar.FRIDAY -> tr("Venerdì", "Friday")
        Calendar.SATURDAY -> tr("Sabato", "Saturday")
        else -> tr("Domenica", "Sunday")
    }
    val month = when (timetable.monthZeroBased) {
        Calendar.JANUARY -> tr("Gen", "Jan")
        Calendar.FEBRUARY -> tr("Feb", "Feb")
        Calendar.MARCH -> tr("Mar", "Mar")
        Calendar.APRIL -> tr("Apr", "Apr")
        Calendar.MAY -> tr("Mag", "May")
        Calendar.JUNE -> tr("Giu", "Jun")
        Calendar.JULY -> tr("Lug", "Jul")
        Calendar.AUGUST -> tr("Ago", "Aug")
        Calendar.SEPTEMBER -> tr("Set", "Sep")
        Calendar.OCTOBER -> tr("Ott", "Oct")
        Calendar.NOVEMBER -> tr("Nov", "Nov")
        else -> tr("Dic", "Dec")
    }
    return "$dow ${timetable.dayOfMonth} $month"
}

/**
 * Formats a compact date suffix (`Sab 5`, `Dom 6`) directly from [nowMillis] + [dayOffset]
 * in `Europe/Rome` so the segmented day switcher renders immediately with zero flicker.
 */
internal fun formatShortDayTag(nowMillis: Long, dayOffset: Int): String {
    val cal = Calendar.getInstance(RomeTimeZone, Locale.ITALY).apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, dayOffset)
    }
    val shortDow = when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY -> tr("Lun", "Mon")
        Calendar.TUESDAY -> tr("Mar", "Tue")
        Calendar.WEDNESDAY -> tr("Mer", "Wed")
        Calendar.THURSDAY -> tr("Gio", "Thu")
        Calendar.FRIDAY -> tr("Ven", "Fri")
        Calendar.SATURDAY -> tr("Sab", "Sat")
        else -> tr("Dom", "Sun")
    }
    return "$shortDow ${cal.get(Calendar.DAY_OF_MONTH)}"
}

/**
 * Computes the typical median headway (in minutes) across the upcoming window (~3 hours)
 * when at least 3 departures exist with realistic urban intervals (3..90 min).
 */
internal fun computeTypicalHeadwayMinutes(
    departures: List<ScheduledStopDeparture>,
    fromEpochSec: Long,
): Int? {
    val windowEnd = fromEpochSec + 3L * 3600L
    val window = departures.filter { it.epochSeconds in (fromEpochSec - 60L)..windowEnd }
    if (window.size < 3) return null
    val gaps = ArrayList<Int>(window.size - 1)
    for (i in 1 until window.size) {
        val diffMin = ((window[i].epochSeconds - window[i - 1].epochSeconds) / 60L).toInt()
        if (diffMin in 3..90) {
            gaps.add(diffMin)
        }
    }
    if (gaps.size < 2) return null
    gaps.sort()
    return gaps[gaps.size / 2]
}

/**
 * Shared gentle breathing pulse (0.52f..1.0f) for active-hour & next-departure accents.
 * Static `1f` when reduced motion is enabled.
 */
@Composable
internal fun rememberTimetableAmbientPulse(): State<Float> {
    val isReducedMotion = LocalToBusReducedMotion.current
    if (isReducedMotion) {
        return remember { mutableFloatStateOf(1f) }
    }
    val transition = rememberInfiniteTransition(label = "timetable_ambient_pulse")
    return transition.animateFloat(
        initialValue = 0.52f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "timetable_ambient_pulse_alpha",
    )
}

/**
 * Compact frosted pill embedded in the status strip to expand/collapse already-passed departures.
 */
@Composable
internal fun TimetablePastTogglePill(
    pastCount: Int,
    showPastDepartures: Boolean,
    onTogglePast: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val pastInt = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (showPastDepartures) 180f else 0f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> glassSpring()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "timetable_past_chevron",
    )
    val pillFill by animateColorAsState(
        targetValue = when {
            isExpressive && showPastDepartures -> cs.secondaryContainer
            isExpressive -> cs.surfaceContainerHighest
            showPastDepartures -> Color(0x2AFFFFFF)
            else -> GlassPillFill
        },
        animationSpec = if (isReducedMotion || isExpressive) snap() else liquidGlassEffectsSpec(180),
        label = "timetable_past_fill",
    )
    val pillBorder = when {
        isExpressive -> null
        showPastDepartures -> BorderStroke(0.9.dp, LiquidGlassBrushes.TrackRimBrush)
        else -> BorderStroke(0.85.dp, LiquidGlassBrushes.SubtleRowRimBrush)
    }
    val pillContentColor by animateColorAsState(
        targetValue = when {
            isExpressive && showPastDepartures -> cs.onSecondaryContainer
            isExpressive -> cs.onSurfaceVariant
            showPastDepartures -> TextPrimary
            else -> TextPrimary.copy(alpha = 0.78f)
        },
        animationSpec = if (isReducedMotion || isExpressive) snap() else liquidGlassEffectsSpec(180),
        label = "timetable_past_content",
    )
    Surface(
        modifier = modifier
            .height(30.dp)
            .clip(JumpChipShape)
            .glassInteractive(pastInt, hapticKind = LightHapticKind.TAP_SOFT, onClick = onTogglePast)
            .liquidGlassSpecularPress(pastInt)
            .testTag("timetable_toggle_past_button"),
        shape = JumpChipShape,
        color = pillFill,
        border = pillBorder,
    ) {
        Row(
            modifier = Modifier
                .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = tr("Passate ($pastCount)", "Past ($pastCount)"),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = pillContentColor,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = pillContentColor,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }
    }
}

/**
 * Swiss-timetable 4-column editorial hour row with an inset Liquid Glass ambient card
 * for the active hour and crisp tabular numerals.
 */
@Composable
internal fun TimetableEditorialHourRow(
    group: TimetableHourGroup,
    ambientPulseProvider: () -> Float,
    isToday: Boolean,
    nowSec: Long,
    nextUpcomingEpochSec: Long?,
    selectedDeparture: ScheduledStopDeparture?,
    primaryHeadsignNorm: String?,
    accent: Color,
    onAccent: Color,
    supportsQuickAlert: Boolean,
    showBottomDivider: Boolean,
    onSelectDeparture: (ScheduledStopDeparture) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val columns = when {
        fontScale >= 1.6f -> 2
        fontScale >= 1.15f -> 3
        else -> 4
    }
    val hourText = remember(group.hourOfDay) {
        String.format(Locale.US, "%02d", group.hourOfDay)
    }
    val chunkedRows = remember(group.departures, columns) {
        group.departures.chunked(columns)
    }

    val activeCardFill = remember(group.isNextActiveHour, accent, isExpressive, cs) {
        if (group.isNextActiveHour) {
            if (isExpressive) {
                Brush.horizontalGradient(
                    colors = listOf(
                        cs.primaryContainer.copy(alpha = 0.55f),
                        cs.surfaceContainerHighest.copy(alpha = 0.72f),
                    ),
                )
            } else {
                Brush.horizontalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.14f),
                        accent.copy(alpha = 0.055f),
                        Color(0x0AFFFFFF),
                    ),
                )
            }
        } else {
            null
        }
    }
    val activeCardBorder = remember(group.isNextActiveHour, accent, isExpressive) {
        if (group.isNextActiveHour && !isExpressive) {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.44f,
                midAccentAlpha = 0.24f,
                bottomAccentAlpha = 0.16f,
            )
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("timetable_hour_${group.key}"),
    ) {
        val rowContainerModifier = if (activeCardFill != null) {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp)
                .clip(ActiveHourCardShape)
                .background(activeCardFill, ActiveHourCardShape)
                .then(
                    if (activeCardBorder != null) {
                        Modifier
                            .background(LiquidGlassBrushes.CardTopSheenBrush, ActiveHourCardShape)
                            .border(0.95.dp, activeCardBorder, ActiveHourCardShape)
                    } else {
                        Modifier
                    },
                )
                .padding(start = 8.dp, end = 10.dp, top = 11.dp, bottom = 12.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 20.dp, top = 12.dp, bottom = 13.dp)
        }

        Row(
            modifier = rowContainerModifier,
            verticalAlignment = Alignment.Top,
        ) {
            // Architectural left hour column with glowing breathing accent rail on the active hour
            Row(
                modifier = Modifier
                    .widthIn(min = 46.dp)
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (group.isNextActiveHour) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 22.dp)
                            .drawBehind {
                                val pulse = ambientPulseProvider()
                                drawRoundRect(
                                    color = accent.copy(alpha = 0.34f * pulse),
                                    topLeft = Offset(-2.dp.toPx(), -2.dp.toPx()),
                                    size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()),
                                    cornerRadius = CornerRadius(6.dp.toPx()),
                                )
                                drawRoundRect(
                                    color = accent.copy(alpha = 0.78f + 0.22f * pulse),
                                    cornerRadius = CornerRadius(size.width / 2f),
                                )
                            },
                    )
                } else {
                    val dotColor = if (isExpressive) {
                        if (group.hasUpcoming) cs.outline.copy(alpha = 0.60f) else cs.outlineVariant.copy(alpha = 0.55f)
                    } else {
                        if (group.hasUpcoming) Color(0x38FFFFFF) else Color(0x1AFFFFFF)
                    }
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = 3.dp)
                            .background(
                                color = dotColor,
                                shape = CircleShape,
                            ),
                    )
                }
                Spacer(modifier = Modifier.width(7.dp))
                Column(
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = hourText,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = if (group.isNextActiveHour) FontWeight.Bold else FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = when {
                            group.isNextActiveHour -> accent
                            group.hasUpcoming -> TextPrimary.copy(alpha = 0.82f)
                            else -> TextTertiary.copy(alpha = 0.62f)
                        },
                        maxLines = 1,
                    )
                    if (group.isPostMidnight) {
                        Text(
                            text = tr("notte", "late"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accent.copy(alpha = 0.78f),
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Fixed 4-column mathematical grid — every departure aligns cleanly down the sheet
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chunkedRows.forEach { rowDepartures ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowDepartures.forEach { dep ->
                            val isPast = isToday && dep.epochSeconds < nowSec - 60L
                            val isNext = nextUpcomingEpochSec != null && dep.epochSeconds == nextUpcomingEpochSec
                            val isSelected = selectedDeparture != null &&
                                selectedDeparture.epochSeconds == dep.epochSeconds &&
                                selectedDeparture.tripId == dep.tripId
                            val depShortHead = dep.headsign?.let(::shortTurinPlaceName)?.trim()
                            val isVariantHeadsign = !primaryHeadsignNorm.isNullOrBlank() &&
                                !depShortHead.isNullOrBlank() &&
                                !depShortHead.equals(primaryHeadsignNorm, ignoreCase = true)

                            TimetableTimeCell(
                                departure = dep,
                                isPast = isPast,
                                isNext = isNext,
                                isSelected = isSelected,
                                isVariantHeadsign = isVariantHeadsign,
                                ambientPulseProvider = ambientPulseProvider,
                                accent = accent,
                                onAccent = onAccent,
                                interactive = !isPast && (supportsQuickAlert || isVariantHeadsign),
                                onClick = { onSelectDeparture(dep) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - rowDepartures.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (showBottomDivider && !group.isNextActiveHour) {
            val dividerColor = if (isExpressive) cs.outlineVariant.copy(alpha = 0.55f) else Color(0x1CFFFFFF)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(0.5.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                dividerColor,
                                dividerColor,
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun TimetableTimeCell(
    departure: ScheduledStopDeparture,
    isPast: Boolean,
    isNext: Boolean,
    isSelected: Boolean,
    isVariantHeadsign: Boolean,
    ambientPulseProvider: () -> Float,
    accent: Color,
    onAccent: Color,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember(departure.epochSeconds, departure.tripId) {
        MutableInteractionSource()
    }

    val nextCellBrush = remember(accent) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.24f),
                accent.copy(alpha = 0.11f),
            ),
        )
    }
    val nextCellBorderBrush = remember(accent) {
        liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.72f,
            midAccentAlpha = 0.56f,
            bottomAccentAlpha = 0.44f,
        )
    }
    val selectedCellRim = remember(accent) {
        liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.68f,
            midAccentAlpha = 0.28f,
            bottomAccentAlpha = 0.36f,
        )
    }

    val selectedBgColor by animateColorAsState(
        targetValue = if (isSelected) accent else Color.Transparent,
        animationSpec = if (isReducedMotion) snap() else tween(175, easing = FastOutSlowInEasing),
        label = "timetable_cell_selected_bg",
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isSelected -> onAccent
            isNext && isExpressive -> cs.onPrimaryContainer
            isNext -> TextPrimary
            isPast -> TextTertiary
            else -> TextPrimary.copy(alpha = 0.96f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(160, easing = FastOutSlowInEasing),
        label = "timetable_cell_text",
    )
    val cellScale by animateFloatAsState(
        targetValue = if (isSelected) 1.045f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> glassTactileSpring()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "timetable_cell_scale",
    )
    val selectionGlowAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else tween(200, easing = FastOutSlowInEasing),
        label = "timetable_cell_glow",
    )

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = cellScale
                scaleY = cellScale
            }
            .drawBehind {
                if (selectionGlowAlpha > 0.01f) {
                    val spread = 3.dp.toPx()
                    drawRoundRect(
                        color = accent.copy(alpha = 0.28f * selectionGlowAlpha),
                        topLeft = Offset(-spread, -spread),
                        size = Size(size.width + spread * 2f, size.height + spread * 2f),
                        cornerRadius = CornerRadius(17.dp.toPx()),
                    )
                }
            }
            .clip(TimeCellShape)
            .then(
                if (isExpressive) {
                    when {
                        isSelected -> Modifier.background(selectedBgColor, TimeCellShape)
                        isNext -> Modifier
                            .background(cs.primaryContainer, TimeCellShape)
                            .border(1.2.dp, accent, TimeCellShape)
                        isPast -> Modifier.background(cs.surfaceContainerLow, TimeCellShape)
                        else -> Modifier.background(cs.surfaceContainerHigh, TimeCellShape)
                    }
                } else {
                    when {
                        isSelected -> Modifier
                            .background(selectedBgColor, TimeCellShape)
                            .background(SelectedCellSpecularBrush, TimeCellShape)
                            .border(1.dp, selectedCellRim, TimeCellShape)

                        isNext -> Modifier
                            .background(nextCellBrush, TimeCellShape)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, TimeCellShape)
                            .border(1.15.dp, nextCellBorderBrush, TimeCellShape)

                        isPast -> Modifier
                            .background(Color(0x07FFFFFF), TimeCellShape)

                        else -> Modifier
                            .background(NormalCellFillBrush, TimeCellShape)
                            .border(0.85.dp, LiquidGlassBrushes.SubtleRowRimBrush, TimeCellShape)
                    }
                },
            )
            .then(
                if (interactive) {
                    Modifier
                        .glassInteractive(
                            interactionSource = interactionSource,
                            hapticKind = LightHapticKind.SWITCH_STOP,
                            onClick = onClick,
                        )
                        .liquidGlassSpecularPress(interactionSource, tint = accent)
                } else {
                    Modifier
                },
            )
            .alpha(if (isPast) 0.42f else 1f)
            .selectedForAccessibility(isSelected, longList = true)
            .testTag("timetable_time_${departure.clockTime}"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = departure.clockTime,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = if (isSelected) 15.5.sp else 15.sp,
                letterSpacing = 0.2.sp,
                fontWeight = when {
                    isSelected -> FontWeight.Bold
                    isNext -> FontWeight.Bold
                    isPast -> FontWeight.Normal
                    else -> FontWeight.Medium
                },
                fontFeatureSettings = "tnum",
            ),
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )

        // Breathing luminous underline clearly anchors the next scheduled departure
        if (isNext && !isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(width = 18.dp, height = 2.5.dp)
                    .drawBehind {
                        val pulse = ambientPulseProvider()
                        drawRoundRect(
                            color = accent.copy(alpha = 0.65f + 0.35f * pulse),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    },
            )
        }

        // Tiny variant-destination corner pip
        if (isVariantHeadsign && !isPast) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(4.5.dp)
                    .background(
                        color = if (isSelected) onAccent.copy(alpha = 0.78f) else accent.copy(alpha = 0.75f),
                        shape = CircleShape,
                    ),
            )
        }
    }
}

/**
 * Floating Dynamic-Island-inspired Liquid Glass action capsule detached from the sheet edges,
 * with concentric radii, soft ambient elevation, and odometer-smooth departure morphing.
 */
@Composable
internal fun TimetableFloatingAlertCapsule(
    departure: ScheduledStopDeparture,
    isToday: Boolean,
    primaryHeadsignNorm: String?,
    existingOneShotRule: StopArrivalAlertRule?,
    supportsQuickAlert: Boolean,
    accent: Color,
    onAccent: Color,
    onOpenQuickAlert: (ScheduledStopDeparture) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val capsuleSurface = remember(isExpressive, colorScheme) {
        if (isExpressive) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFA192030),
                    Color(0xFC131826),
                    Color(0xFA172030),
                ),
            )
        }
    }
    val capsuleAccentAura = remember(accent, isExpressive) {
        if (isExpressive) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.11f),
                    Color.Transparent,
                    accent.copy(alpha = 0.09f),
                ),
            )
        }
    }
    val capsuleBorder = remember(accent, isExpressive, colorScheme) {
        if (isExpressive) {
            null
        } else {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.60f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.28f,
            )
        }
    }
    val medallionRim = remember(accent) {
        liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.52f,
            midAccentAlpha = 0.32f,
            bottomAccentAlpha = 0.42f,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isExpressive) 10.dp else 16.dp,
                shape = FloatingCapsuleShape,
                ambientColor = Color.Black,
                spotColor = if (isExpressive) Color.Black.copy(alpha = 0.18f) else accent.copy(alpha = 0.45f),
            )
            .clip(FloatingCapsuleShape)
            .then(
                if (isExpressive) {
                    Modifier
                        .background(colorScheme.surfaceContainerHigh, FloatingCapsuleShape)
                        .border(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.42f), FloatingCapsuleShape)
                } else {
                    Modifier
                        .background(capsuleSurface!!, FloatingCapsuleShape)
                        .background(capsuleAccentAura!!, FloatingCapsuleShape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, FloatingCapsuleShape)
                        .border(1.15.dp, capsuleBorder!!, FloatingCapsuleShape)
                },
            )
            .padding(start = 12.dp, end = 9.dp, top = 9.dp, bottom = 9.dp)
            .testTag("timetable_selected_departure_bar"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left clock medallion anchors the capsule visually
            Box(
                modifier = if (isExpressive) {
                    Modifier
                        .size(40.dp)
                        .background(colorScheme.primaryContainer, com.tobus.ui.expressive.ExpressiveSquircleShape)
                } else {
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f), CircleShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                        .border(0.95.dp, medallionRim, CircleShape)
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.Schedule,
                    contentDescription = null,
                    tint = if (isExpressive) colorScheme.onPrimaryContainer else accent,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedContent(
                targetState = departure,
                transitionSpec = {
                    if (isReducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(tween(155)) + slideInVertically(tween(185, easing = FastOutSlowInEasing)) { it / 2 })
                            .togetherWith(
                                fadeOut(tween(95)) + slideOutVertically(tween(130, easing = LinearEasing)) { -it / 3 },
                            )
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "timetable_capsule_departure_morph",
                modifier = Modifier.weight(1f),
            ) { dep ->
                val depDayLabel = if (isToday && !dep.isPostMidnight) {
                    tr("Oggi", "Today")
                } else if (isToday && dep.isPostMidnight) {
                    tr("Stanotte", "Tonight")
                } else if (dep.isPostMidnight) {
                    // On tomorrow's timetable, but it leaves the day after ("Sun 27"), as the alert then says
                    formatShortDayTag(dep.epochSeconds * 1000L, 0)
                } else {
                    tr("Domani", "Tomorrow")
                }
                val depShortHead = dep.headsign
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::shortTurinPlaceName)
                val showVariantDir = !depShortHead.isNullOrBlank() &&
                    !primaryHeadsignNorm.isNullOrBlank() &&
                    !depShortHead.equals(primaryHeadsignNorm, ignoreCase = true)

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = dep.clockTime,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.16f), JumpChipShape)
                                .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        ) {
                            Text(
                                text = depDayLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1,
                            )
                        }
                    }
                    val detailText = buildString {
                        if (showVariantDir) {
                            append("→ $depShortHead")
                            if (supportsQuickAlert) append(" · ")
                        }
                        if (supportsQuickAlert) {
                            append(
                                if (existingOneShotRule != null) {
                                    tr("Avviso rapido già attivo", "Quick alert already active")
                                } else {
                                    tr("Avviso GPS live prima dell'arrivo", "Live GPS alert before arrival")
                                },
                            )
                        }
                    }
                    if (detailText.isNotEmpty()) {
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary.copy(alpha = 0.70f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (supportsQuickAlert) {
                val ctaInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(JumpChipShape)
                        .glassInteractive(ctaInt, hapticKind = LightHapticKind.TOGGLE_ON) {
                            onOpenQuickAlert(departure)
                        }
                        .liquidGlassSpecularPress(ctaInt, tint = accent)
                        .testTag("timetable_create_quick_alert_button"),
                    shape = JumpChipShape,
                    color = accent,
                    border = if (isExpressive) null else BorderStroke(0.95.dp, Color.White.copy(alpha = 0.42f)),
                ) {
                    Box(
                        modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = ToBusIcons.NotificationsActive,
                                contentDescription = null,
                                tint = onAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (existingOneShotRule != null) {
                                    tr("Gestisci", "Manage")
                                } else {
                                    tr("Avviso live", "Live alert")
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = onAccent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TimetableLoadingSkeleton(modifier: Modifier = Modifier) {
    val shimmerBrush = rememberGlassShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(5) { rowIdx ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassShimmerBox(
                    modifier = Modifier
                        .width(34.dp)
                        .height(22.dp),
                    shape = RoundedCornerShape(8.dp),
                    brush = shimmerBrush,
                )
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val count = if (rowIdx % 2 == 0) 4 else 3
                    repeat(count) {
                        GlassShimmerBox(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            shape = TimeCellShape,
                            brush = shimmerBrush,
                        )
                    }
                    repeat(4 - count) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Text(
            text = tr("Lettura orari ufficiali GTT…", "Loading official GTT timetable…"),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
    }
}
