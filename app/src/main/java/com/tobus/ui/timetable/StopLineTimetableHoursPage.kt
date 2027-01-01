// Scrollable hour-grouped timetable page for a single day (today or tomorrow) inside AnimatedContent.
package com.tobus.ui.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.TextPrimary

@NonRestartableComposable
@Composable
internal fun StopLineTimetableHoursPage(
    pageIsToday: Boolean,
    pageTimetable: StopLineDayTimetable?,
    pageListState: LazyListState,
    nowSec: Long,
    showPastDepartures: Boolean,
    isInlineWidePanel: Boolean,
    hasSelectedDeparture: Boolean,
    pageSelectedDepartureProvider: () -> ScheduledStopDeparture?,
    ambientPulseProvider: () -> Float,
    lineAccent: Color,
    onLineAccent: Color,
    supportsQuickAlert: Boolean,
    isExpressiveTimetable: Boolean,
    timetableSurface: Color,
    onSwitchToTomorrow: () -> Unit,
    onSelectDeparture: (ScheduledStopDeparture) -> Unit,
) {
    val pageNextUpcomingEpochSec = remember(pageTimetable, pageIsToday, nowSec) {
        findNextUpcomingTimetableDeparture(pageTimetable, pageIsToday, nowSec)?.epochSeconds
    }
    val pageUpcomingCount = remember(pageTimetable, pageIsToday, nowSec) {
        countUpcomingTimetableDepartures(pageTimetable, pageIsToday, nowSec)
    }
    val pageAllTodayFinished = pageIsToday &&
        pageTimetable != null &&
        pageTimetable.departures.isNotEmpty() &&
        pageUpcomingCount == 0
    val pagePrimaryHeadsignNorm = remember(pageTimetable?.primaryHeadsign) {
        normalizeTimetableHeadsign(pageTimetable?.primaryHeadsign)
    }
    val pageHourGroups = remember(
        pageTimetable,
        pageIsToday,
        nowSec,
        showPastDepartures,
        pageAllTodayFinished,
        pageNextUpcomingEpochSec,
    ) {
        if (pageTimetable == null) {
            emptyList()
        } else {
            buildTimetableHourGroups(
                departures = pageTimetable.departures,
                isToday = pageIsToday,
                nowSec = nowSec,
                includePast = showPastDepartures || pageAllTodayFinished,
                nextUpcomingEpochSec = pageNextUpcomingEpochSec,
            )
        }
    }

    val canScrollUp by remember(pageListState) {
        derivedStateOf { pageListState.canScrollBackward }
    }
    val safeBottomInset = if (isInlineWidePanel) {
        12.dp
    } else {
        val navBarBottom = WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()
        val gestureBottom = WindowInsets.mandatorySystemGestures
            .asPaddingValues()
            .calculateBottomPadding()
        maxOf(navBarBottom, gestureBottom, 30.dp)
    }
    val bottomListPadding = safeBottomInset + if (hasSelectedDeparture) {
        if (isInlineWidePanel) 108.dp else 128.dp
    } else {
        if (isInlineWidePanel) 70.dp else 86.dp
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = pageListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomListPadding),
        ) {
            if (pageAllTodayFinished) {
                item(key = "today_finished_banner") {
                    val finishedRim = remember(lineAccent) {
                        liquidGlassTintedRimBrush(
                            accent = lineAccent,
                            topWhiteAlpha = 0.44f,
                            midAccentAlpha = 0.28f,
                            bottomAccentAlpha = 0.34f,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(lineAccent.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                            .then(
                                if (isExpressiveTimetable) {
                                    Modifier.border(1.dp, lineAccent.copy(alpha = 0.36f), RoundedCornerShape(18.dp))
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.CardTopSheenBrush, RoundedCornerShape(18.dp))
                                        .border(1.dp, finishedRim, RoundedCornerShape(18.dp))
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = tr(
                                "Ultime corse di oggi terminate",
                                "Today's scheduled trips have ended",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        val tomorrowInt = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .glassInteractive(tomorrowInt) {
                                    onSwitchToTomorrow()
                                }
                                .testTag("timetable_switch_tomorrow_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .liquidGlassSpecularPress(tomorrowInt, tint = lineAccent),
                                shape = RoundedCornerShape(999.dp),
                                color = lineAccent,
                                border = if (isExpressiveTimetable) null else BorderStroke(0.85.dp, Color.White.copy(alpha = 0.34f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .then(if (isExpressiveTimetable) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = tr("Domani", "Tomorrow"),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = onLineAccent,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = onLineAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(
                items = pageHourGroups,
                key = { _, g -> g.key },
            ) { idx, group ->
                TimetableEditorialHourRow(
                    group = group,
                    ambientPulseProvider = ambientPulseProvider,
                    isToday = pageIsToday,
                    nowSec = nowSec,
                    nextUpcomingEpochSec = pageNextUpcomingEpochSec,
                    selectedDeparture = pageSelectedDepartureProvider(),
                    primaryHeadsignNorm = pagePrimaryHeadsignNorm,
                    accent = lineAccent,
                    onAccent = onLineAccent,
                    supportsQuickAlert = supportsQuickAlert,
                    showBottomDivider = idx < pageHourGroups.lastIndex,
                    onSelectDeparture = onSelectDeparture,
                    modifier = Modifier.animateItem(),
                )
            }
        }

        // Lightweight top edge feather (replaces heavy Offscreen DstIn compositing pass)
        if (canScrollUp) {
            TimetableTopEdgeVeil(
                isExpressive = isExpressiveTimetable,
                expressiveSurface = timetableSurface,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}
