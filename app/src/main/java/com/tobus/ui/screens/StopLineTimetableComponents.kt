package com.tobus.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.data.model.ScheduledStopDeparture
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassTactileSpring
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import java.util.Calendar
import java.util.Locale

internal data class TimetableHourGroup(
    val key: String,
    val hourOfDay: Int,
    val isPostMidnight: Boolean,
    val departures: List<ScheduledStopDeparture>,
    val hasUpcoming: Boolean,
    val isNextActiveHour: Boolean,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimetableHourBlockCard(
    group: TimetableHourGroup,
    isToday: Boolean,
    nowSec: Long,
    nextUpcomingEpochSec: Long?,
    selectedDeparture: ScheduledStopDeparture?,
    primaryHeadsignNorm: String?,
    accent: Color,
    supportsQuickAlert: Boolean,
    onSelectDeparture: (ScheduledStopDeparture) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardBorder = when {
        group.isNextActiveHour -> accent.copy(alpha = 0.44f)
        !group.hasUpcoming -> Color(0x18FFFFFF)
        else -> GlassRowBorder
    }
    val cardBg = if (group.isNextActiveHour) {
        Brush.horizontalGradient(
            colors = listOf(
                accent.copy(alpha = 0.14f),
                Color(0x9E141925),
                Color(0xA610141F),
            ),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                if (group.hasUpcoming) GlassRowFill else Color(0x52121620),
                if (group.hasUpcoming) Color(0x8A0E121C) else Color(0x420D1018),
            ),
        )
    }
    val hourText = remember(group.hourOfDay) {
        String.format(Locale.US, "%02d", group.hourOfDay)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(cardBg, RoundedCornerShape(16.dp))
            .border(
                width = if (group.isNextActiveHour) 1.15.dp else 1.dp,
                color = cardBorder,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("timetable_hour_${group.key}"),
        verticalAlignment = Alignment.Top,
    ) {
        // Left fixed hour column (tabular numerals + subtle post-midnight indicator)
        Column(
            modifier = Modifier
                .width(42.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = hourText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = when {
                    group.isNextActiveHour -> accent
                    group.hasUpcoming -> TextPrimary
                    else -> TextTertiary
                },
                maxLines = 1,
            )
            if (group.isPostMidnight) {
                Text(
                    text = tr("notte", "late"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    maxLines = 1,
                )
            } else if (group.isNextActiveHour) {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 2.5.dp)
                        .background(accent.copy(alpha = 0.85f), RoundedCornerShape(999.dp)),
                )
            }
        }

        // Subtle vertical separator
        Box(
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(
                    if (group.isNextActiveHour) accent.copy(alpha = 0.25f) else Color(0x18FFFFFF),
                ),
        )

        // Exact HH:mm departure pills flowing smoothly across the card
        FlowRow(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 1.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            group.departures.forEach { dep ->
                val isPast = isToday && dep.epochSeconds < nowSec - 60L
                val isNext = nextUpcomingEpochSec != null && dep.epochSeconds == nextUpcomingEpochSec
                val isSelected = selectedDeparture != null &&
                    selectedDeparture.epochSeconds == dep.epochSeconds &&
                    selectedDeparture.tripId == dep.tripId
                val depShortHead = dep.headsign?.let(::shortTurinPlaceName)?.trim()
                val isVariantHeadsign = !primaryHeadsignNorm.isNullOrBlank() &&
                    !depShortHead.isNullOrBlank() &&
                    !depShortHead.equals(primaryHeadsignNorm, ignoreCase = true)

                TimetableTimeChip(
                    departure = dep,
                    isPast = isPast,
                    isNext = isNext,
                    isSelected = isSelected,
                    isVariantHeadsign = isVariantHeadsign,
                    accent = accent,
                    interactive = !isPast && (supportsQuickAlert || isVariantHeadsign),
                    onClick = { onSelectDeparture(dep) },
                )
            }
        }
    }
}

@Composable
private fun TimetableTimeChip(
    departure: ScheduledStopDeparture,
    isPast: Boolean,
    isNext: Boolean,
    isSelected: Boolean,
    isVariantHeadsign: Boolean,
    accent: Color,
    interactive: Boolean,
    onClick: () -> Unit,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember(departure.epochSeconds, departure.tripId) {
        MutableInteractionSource()
    }
    val targetBg = when {
        isSelected -> accent.copy(alpha = 0.26f)
        isNext -> accent.copy(alpha = 0.14f)
        isPast -> Color(0x4D0D111A)
        else -> Color(0xA6141A27)
    }
    val targetBorder = when {
        isSelected -> accent.copy(alpha = 0.88f)
        isNext -> accent.copy(alpha = 0.56f)
        isPast -> Color(0x16FFFFFF)
        else -> Color(0x28FFFFFF)
    }
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (isReducedMotion) snap() else tween(170, easing = FastOutSlowInEasing),
        label = "timetable_chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = targetBorder,
        animationSpec = if (isReducedMotion) snap() else tween(170, easing = FastOutSlowInEasing),
        label = "timetable_chip_border",
    )
    val selectedScale by animateFloatAsState(
        targetValue = if (isSelected) 1.04f else 1f,
        animationSpec = if (isReducedMotion) snap() else glassTactileSpring(),
        label = "timetable_chip_scale",
    )

    val chipModifier = Modifier
        .heightIn(min = 38.dp)
        .graphicsLayer {
            scaleX = selectedScale
            scaleY = selectedScale
        }
        .then(
            if (interactive) {
                Modifier.glassInteractive(
                    interactionSource = interactionSource,
                    hapticKind = LightHapticKind.TAP_SOFT,
                    onClick = onClick,
                )
            } else {
                Modifier
            },
        )
        .alpha(if (isPast) 0.46f else 1f)
        .testTag("timetable_time_${departure.clockTime}")

    Surface(
        modifier = chipModifier,
        shape = RoundedCornerShape(11.dp),
        color = bgColor,
        border = BorderStroke(
            width = if (isSelected) 1.35.dp else 1.dp,
            color = borderColor,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isNext || isSelected) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .background(accent, CircleShape),
                )
            }
            Text(
                text = departure.clockTime,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = when {
                        isSelected || isNext -> FontWeight.Bold
                        isPast -> FontWeight.Normal
                        else -> FontWeight.SemiBold
                    },
                    fontFeatureSettings = "tnum",
                ),
                color = when {
                    isSelected -> TextPrimary
                    isNext -> TextPrimary
                    isPast -> TextSubtitle
                    else -> TextPrimary.copy(alpha = 0.94f)
                },
                maxLines = 1,
            )
            if (isVariantHeadsign && !isPast) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .background(TextSubtitle.copy(alpha = 0.78f), CircleShape),
                )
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
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        repeat(4) { rowIdx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(16.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val count = if (rowIdx % 2 == 0) 4 else 3
                    repeat(count) {
                        GlassShimmerBox(
                            modifier = Modifier
                                .width(54.dp)
                                .height(34.dp),
                            shape = RoundedCornerShape(11.dp),
                            brush = shimmerBrush,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = tr("Lettura orari ufficiali GTT…", "Loading official GTT timetable…"),
            style = MaterialTheme.typography.labelSmall,
            color = TextSubtitle,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
