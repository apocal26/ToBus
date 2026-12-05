package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.ScheduledStopDeparture
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.StopLineDayTimetable
import com.tobus.data.model.StopLineTimetableRequest
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

private enum class TimetableDayTab(val offset: Int) {
    TODAY(0),
    TOMORROW(1),
}

/**
 * Liquid Glass modal displaying the full official GTT theoretical ("tabellone") timetable
 * for a specific `(stop, lineCode)` across Today & Tomorrow, with exact `HH:mm` clock times
 * and a safe 2-step shortcut to schedule a Live GPS quick alert for any future departure.
 */
@Composable
internal fun StopLineTimetableDialog(
    request: StopLineTimetableRequest,
    nowMillis: Long,
    existingOneShotRule: StopArrivalAlertRule?,
    isExistingOneShotLive: Boolean,
    getFastCachedTimetable: (dayOffset: Int) -> StopLineDayTimetable?,
    loadDayTimetable: suspend (dayOffset: Int) -> StopLineDayTimetable,
    onOpenQuickAlertForDeparture: (ScheduledStopDeparture?) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val lineAccent = if (request.stop.directionId == 1) secondaryAccent else primaryAccent

    val stopShort = remember(request.stop.name) { shortTurinPlaceName(request.stop.name) }
    val supportsQuickAlert = remember(request.lineCode) {
        !GtfsRtProtobufParser.isNonLiveTrackedLine(request.lineCode)
    }

    var selectedDay by remember(request.stop.stopId, request.lineCode) {
        mutableStateOf(TimetableDayTab.TODAY)
    }
    var showPastDepartures by remember(request.stop.stopId, request.lineCode) {
        mutableStateOf(false)
    }
    var selectedDeparture by remember(request.stop.stopId, request.lineCode) {
        mutableStateOf<ScheduledStopDeparture?>(null)
    }
    var reloadNonce by remember(request.stop.stopId, request.lineCode) { mutableIntStateOf(0) }

    val loadedByOffset = remember(request.stop.stopId, request.lineCode) {
        mutableStateMapOf<Int, StopLineDayTimetable>().apply {
            getFastCachedTimetable(0)?.let { put(0, it) }
            getFastCachedTimetable(1)?.let { put(1, it) }
        }
    }

    LaunchedEffect(request.stop.stopId, request.lineCode, selectedDay, reloadNonce) {
        val targetOffset = selectedDay.offset
        if (loadedByOffset[targetOffset] == null || reloadNonce > 0) {
            val loaded = loadDayTimetable(targetOffset)
            loadedByOffset[targetOffset] = loaded
        }
        // Silently pre-warm the opposite day so switching Oggi ↔ Domani feels instantaneous
        val otherOffset = if (targetOffset == 0) 1 else 0
        if (loadedByOffset[otherOffset] == null) {
            runCatching {
                val otherLoaded = loadDayTimetable(otherOffset)
                if (otherLoaded.sourceAvailable) {
                    loadedByOffset[otherOffset] = otherLoaded
                }
            }
        }
    }

    // Clear selection when switching days so the footer never points to the wrong day's departure
    LaunchedEffect(selectedDay) {
        selectedDeparture = null
    }

    val currentTimetable = loadedByOffset[selectedDay.offset]
    val resolvedHeadsign = remember(request.headsign, currentTimetable?.primaryHeadsign) {
        val raw = request.headsign?.takeIf { it.isNotBlank() && !it.startsWith("Linea ", true) }
            ?: currentTimetable?.primaryHeadsign
        raw?.let(::shortTurinPlaceName)?.takeIf { it.isNotBlank() }
    }
    val primaryHeadsignNorm = remember(currentTimetable?.primaryHeadsign) {
        currentTimetable?.primaryHeadsign?.let(::shortTurinPlaceName)?.trim()
    }

    val nowSec = nowMillis / 1000L
    val isToday = selectedDay == TimetableDayTab.TODAY

    val pastCount = remember(currentTimetable, isToday, nowSec) {
        if (!isToday || currentTimetable == null) 0
        else currentTimetable.departures.count { it.epochSeconds < nowSec - 60L }
    }
    val upcomingCount = remember(currentTimetable, isToday, nowSec) {
        if (currentTimetable == null) 0
        else if (!isToday) currentTimetable.departures.size
        else currentTimetable.departures.count { it.epochSeconds >= nowSec - 60L }
    }
    val nextUpcomingEpochSec = remember(currentTimetable, isToday, nowSec) {
        if (!isToday || currentTimetable == null) null
        else currentTimetable.departures.firstOrNull { it.epochSeconds >= nowSec - 60L }?.epochSeconds
    }
    val allTodayFinished = isToday &&
        currentTimetable != null &&
        currentTimetable.departures.isNotEmpty() &&
        upcomingCount == 0

    val hourGroups = remember(
        currentTimetable,
        isToday,
        nowSec,
        showPastDepartures,
        allTodayFinished,
        nextUpcomingEpochSec,
    ) {
        if (currentTimetable == null) {
            emptyList()
        } else {
            buildTimetableHourGroups(
                departures = currentTimetable.departures,
                isToday = isToday,
                nowSec = nowSec,
                includePast = showPastDepartures || allTodayFinished,
                nextUpcomingEpochSec = nextUpcomingEpochSec,
            )
        }
    }

    GlassModalDialog(
        onDismissRequest = {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        },
        accentTint = lineAccent,
        maxWidth = 468.dp,
        maxHeightFraction = 0.86f,
        fillMaxHeight = true,
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.testTag("stop_line_timetable_dialog"),
    ) {
        val animatedDismiss = LocalGlassModalDismiss.current ?: {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        }

        // 1. Cohesive Liquid Glass Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.vehicleForLine(request.lineCode),
                accent = lineAccent,
                size = 40.dp,
                iconSize = 20.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .background(lineAccent, RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = request.lineCode,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (request.stop.directionId == 1) Color(0xFF061018) else onPrimaryAccent,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = stopShort,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                val subtitle = buildString {
                    append("#${request.stop.displayCode}")
                    if (!resolvedHeadsign.isNullOrBlank()) {
                        append(" · → $resolvedHeadsign")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StopHeaderGhostActionButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                tint = TextSubtitle.copy(alpha = 0.88f),
                iconSize = 16.dp,
                buttonSize = 42.dp,
                showSubtleBackdrop = true,
                onClick = { animatedDismiss() },
                modifier = Modifier.testTag("close_timetable_dialog_button"),
            )
        }

        // Hairline specular divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .height(0.5.dp)
                .background(Color(0x1AFFFFFF)),
        )

        Spacer(modifier = Modifier.height(10.dp))

        // 2. Honest Theoretical Timetable Disclaimer Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(AccentGold.copy(alpha = 0.10f), RoundedCornerShape(13.dp))
                .border(1.dp, AccentGold.copy(alpha = 0.28f), RoundedCornerShape(13.dp))
                .padding(horizontal = 11.dp, vertical = 8.dp)
                .testTag("timetable_theoretical_notice"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = ToBusIcons.Schedule,
                contentDescription = null,
                tint = AccentGold,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = tr(
                    "Orari teorici da tabellone GTT · non tracciati in tempo reale, possibili ritardi o variazioni.",
                    "Theoretical GTT timetable times · not live-tracked, subject to traffic delays or changes.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = TextBody,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Elastic Sliding Glass Day Switcher (Oggi / Domani)
        SlidingGlassSegmentedControl(
            items = TimetableDayTab.entries,
            selectedIndex = selectedDay.ordinal,
            labelProvider = { tab ->
                when (tab) {
                    TimetableDayTab.TODAY -> tr("Oggi", "Today")
                    TimetableDayTab.TOMORROW -> tr("Domani", "Tomorrow")
                }
            },
            onSelect = { _, tab -> selectedDay = tab },
            tagPrefix = "timetable_day",
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // 4. Date Metadata + Collapsible Past Runs Pill / Active Alert Pill
        if (currentTimetable != null && currentTimetable.sourceAvailable && !currentTimetable.isCalendarExpired) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val dateLabel = remember(currentTimetable) { formatTimetableDateLabel(currentTimetable) }
                val countSummary = when {
                    currentTimetable.departures.isEmpty() ->
                        tr("Nessuna corsa", "No trips")
                    isToday && upcomingCount > 0 ->
                        "$upcomingCount " + tr("rimaste", "left")
                    isToday ->
                        "${currentTimetable.departures.size} " + tr("corse (terminate)", "trips (ended)")
                    else ->
                        "${currentTimetable.departures.size} " + tr("corse", "trips")
                }
                Text(
                    text = "$dateLabel · $countSummary",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (existingOneShotRule != null && supportsQuickAlert) {
                        val badgeColor = if (isExistingOneShotLive) AccentEmerald else primaryAccent
                        val activeInt = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .glassInteractive(activeInt) {
                                    onOpenQuickAlertForDeparture(null)
                                }
                                .testTag("timetable_existing_alert_badge"),
                            shape = RoundedCornerShape(999.dp),
                            color = badgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.48f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsActive,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = if (isExistingOneShotLive) "Live" else tr("Avviso", "Alert"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    if (isToday && pastCount > 0 && upcomingCount > 0) {
                        val pastInt = remember { MutableInteractionSource() }
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showPastDepartures) 180f else 0f,
                            animationSpec = if (isReducedMotion) snap() else glassSpring(),
                            label = "timetable_past_chevron",
                        )
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .glassInteractive(pastInt) {
                                    showPastDepartures = !showPastDepartures
                                }
                                .testTag("timetable_toggle_past_button"),
                            shape = RoundedCornerShape(999.dp),
                            color = if (showPastDepartures) Color(0x24FFFFFF) else GlassPillFill,
                            border = BorderStroke(
                                1.dp,
                                if (showPastDepartures) Color(0x42FFFFFF) else GlassPillBorder,
                            ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = tr("Passate ($pastCount)", "Past ($pastCount)"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = if (showPastDepartures) TextPrimary else TextSubtitle,
                                    maxLines = 1,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (showPastDepartures) TextPrimary else TextSubtitle,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .graphicsLayer { rotationZ = chevronRotation },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
        }

        // 5. Scrollable Timetable Body (Animated between loading, empty, and Oggi ↔ Domani)
        val bodyKey = when {
            currentTimetable == null -> "loading_${selectedDay.offset}"
            !currentTimetable.sourceAvailable -> "unavailable"
            currentTimetable.isCalendarExpired -> "expired"
            currentTimetable.departures.isEmpty() -> "empty_${selectedDay.offset}"
            else -> "ready_${selectedDay.offset}"
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            AnimatedContent(
                targetState = bodyKey,
                transitionSpec = {
                    val isDayFlip = initialState.startsWith("ready_") && targetState.startsWith("ready_")
                    if (isReducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else if (isDayFlip) {
                        val forward = targetState.endsWith("_1")
                        (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(210, easing = FastOutSlowInEasing)) {
                                if (forward) it / 8 else -it / 8
                            })
                            .togetherWith(
                                fadeOut(tween(120)) +
                                    slideOutHorizontally(tween(150)) {
                                        if (forward) -it / 10 else it / 10
                                    },
                            )
                            .using(SizeTransform(clip = false))
                    } else {
                        fadeIn(tween(180, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(110)))
                    }
                },
                label = "timetable_body_transition",
                modifier = Modifier.fillMaxSize(),
            ) { stateKey ->
                when {
                    stateKey.startsWith("loading_") -> {
                        TimetableLoadingSkeleton()
                    }

                    stateKey == "unavailable" || stateKey == "expired" -> {
                        TimetableEmptyStateCard(
                            title = if (stateKey == "expired") {
                                tr("Calendario orari non aggiornato", "Timetable calendar expired")
                            } else {
                                tr("Orari GTT non ancora disponibili", "GTT timetable unavailable")
                            },
                            body = if (stateKey == "expired") {
                                tr(
                                    "L'archivio orari GTT locale non copre questa data. Riprova quando sei connesso.",
                                    "The cached GTT schedule archive does not cover this date. Retry while online.",
                                )
                            } else {
                                tr(
                                    "Serve una connessione una sola volta per scaricare gli orari ufficiali GTT e consultarli anche offline.",
                                    "A one-time connection is needed to download the official GTT timetable for offline viewing.",
                                )
                            },
                            actionLabel = tr("Riprova", "Retry"),
                            actionIcon = Icons.Rounded.Refresh,
                            accent = lineAccent,
                            onAction = {
                                loadedByOffset.remove(selectedDay.offset)
                                reloadNonce++
                            },
                        )
                    }

                    stateKey.startsWith("empty_") -> {
                        TimetableEmptyStateCard(
                            title = tr(
                                "Nessuna corsa programmata",
                                "No scheduled trips",
                            ),
                            body = tr(
                                "Il tabellone GTT non prevede passaggi della linea ${request.lineCode} da questa fermata in questa giornata.",
                                "The official GTT timetable shows no scheduled trips for line ${request.lineCode} at this stop on this day.",
                            ),
                            actionLabel = if (selectedDay == TimetableDayTab.TODAY) {
                                tr("Vedi orari di domani", "View tomorrow's timetable")
                            } else {
                                null
                            },
                            actionIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            accent = lineAccent,
                            onAction = { selectedDay = TimetableDayTab.TOMORROW },
                        )
                    }

                    else -> {
                        val listState = rememberLazyListState()
                        val canScrollUp by remember(listState) {
                            derivedStateOf { listState.canScrollBackward }
                        }
                        val canScrollDown by remember(listState) {
                            derivedStateOf { listState.canScrollForward }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val topFadePx = 14.dp.toPx().coerceAtMost(size.height * 0.15f)
                                    val bottomFadePx = 22.dp.toPx().coerceAtMost(size.height * 0.2f)
                                    if (canScrollUp && topFadePx > 0f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = topFadePx,
                                            ),
                                            topLeft = Offset.Zero,
                                            size = Size(size.width, topFadePx),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                    if (canScrollDown && bottomFadePx > 0f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startY = size.height - bottomFadePx,
                                                endY = size.height,
                                            ),
                                            topLeft = Offset(0f, size.height - bottomFadePx),
                                            size = Size(size.width, bottomFadePx),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                },
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 16.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (allTodayFinished) {
                                item(key = "today_finished_banner") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(lineAccent.copy(alpha = 0.12f), RoundedCornerShape(15.dp))
                                            .border(1.dp, lineAccent.copy(alpha = 0.36f), RoundedCornerShape(15.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                        Surface(
                                            modifier = Modifier
                                                .heightIn(min = 36.dp)
                                                .glassInteractive(tomorrowInt) {
                                                    selectedDay = TimetableDayTab.TOMORROW
                                                }
                                                .testTag("timetable_switch_tomorrow_button"),
                                            shape = RoundedCornerShape(999.dp),
                                            color = lineAccent,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Text(
                                                    text = tr("Domani", "Tomorrow"),
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = if (request.stop.directionId == 1) Color(0xFF061018) else onPrimaryAccent,
                                                )
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = if (request.stop.directionId == 1) Color(0xFF061018) else onPrimaryAccent,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            items(
                                items = hourGroups,
                                key = { it.key },
                            ) { group ->
                                TimetableHourBlockCard(
                                    group = group,
                                    isToday = isToday,
                                    nowSec = nowSec,
                                    nextUpcomingEpochSec = nextUpcomingEpochSec,
                                    selectedDeparture = selectedDeparture,
                                    primaryHeadsignNorm = primaryHeadsignNorm,
                                    accent = lineAccent,
                                    supportsQuickAlert = supportsQuickAlert,
                                    onSelectDeparture = { tapped ->
                                        selectedDeparture = if (selectedDeparture?.epochSeconds == tapped.epochSeconds &&
                                            selectedDeparture?.tripId == tapped.tripId
                                        ) {
                                            null
                                        } else {
                                            tapped
                                        }
                                    },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Floating Quick Live Alert Footer Bar (appears smoothly when a future time is selected)
        val selDep = selectedDeparture
        AnimatedVisibility(
            visible = selDep != null,
            enter = fadeIn(tween(160)) + expandVertically(
                animationSpec = if (isReducedMotion) snap() else glassSpring(),
            ),
            exit = fadeOut(tween(110)) + shrinkVertically(tween(150)),
        ) {
            if (selDep != null) {
                val depDayLabel = if (isToday && !selDep.isPostMidnight) {
                    tr("Oggi", "Today")
                } else if (isToday && selDep.isPostMidnight) {
                    tr("Stanotte", "Tonight")
                } else {
                    tr("Domani", "Tomorrow")
                }
                val depShortHead = selDep.headsign
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::shortTurinPlaceName)
                val showVariantDir = !depShortHead.isNullOrBlank() &&
                    !primaryHeadsignNorm.isNullOrBlank() &&
                    !depShortHead.equals(primaryHeadsignNorm, ignoreCase = true)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xD9101521))
                        .border(
                            width = 0.5.dp,
                            color = lineAccent.copy(alpha = 0.32f),
                            shape = RoundedCornerShape(0.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("timetable_selected_departure_bar"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = tr(
                                    "Corsa delle ${selDep.clockTime} · $depDayLabel",
                                    "${selDep.clockTime} run · $depDayLabel",
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detailText = buildString {
                                if (showVariantDir) {
                                    append("→ $depShortHead")
                                    if (supportsQuickAlert) append(" · ")
                                }
                                if (supportsQuickAlert) {
                                    append(
                                        if (existingOneShotRule != null) {
                                            tr("Avviso rapido già attivo su questa linea", "Quick alert already active on this line")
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
                                    color = TextSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (supportsQuickAlert) {
                            val ctaInt = remember { MutableInteractionSource() }
                            Surface(
                                modifier = Modifier
                                    .height(48.dp)
                                    .glassInteractive(ctaInt, hapticKind = LightHapticKind.TOGGLE_ON) {
                                        onOpenQuickAlertForDeparture(selDep)
                                    }
                                    .testTag("timetable_create_quick_alert_button"),
                                shape = RoundedCornerShape(999.dp),
                                color = primaryAccent,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = ToBusIcons.NotificationsActive,
                                        contentDescription = null,
                                        tint = onPrimaryAccent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = if (existingOneShotRule != null) {
                                            tr("Gestisci", "Manage")
                                        } else {
                                            tr("Avviso live", "Live alert")
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = onPrimaryAccent,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Subtle footer guidance when no time chip is selected yet
        AnimatedVisibility(
            visible = selDep == null && supportsQuickAlert && upcomingCount > 0 && currentTimetable?.sourceAvailable == true,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x660B0F18))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.NotificationsNone,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr(
                        "Tocca un orario futuro per impostare un avviso live",
                        "Tap any upcoming time to set a live GPS alert",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TimetableEmptyStateCard(
    title: String,
    body: String,
    actionLabel: String?,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onAction: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GlassRowFill, RoundedCornerShape(20.dp))
                .border(1.dp, GlassRowBorder, RoundedCornerShape(20.dp))
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AccentIconBadge(
                icon = ToBusIcons.Schedule,
                accent = accent,
                size = 46.dp,
                iconSize = 22.dp,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            if (actionLabel != null) {
                Spacer(modifier = Modifier.height(4.dp))
                val actionInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .height(44.dp)
                        .glassInteractive(actionInt, onClick = onAction)
                        .testTag("timetable_empty_action_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                        )
                    }
                }
            }
        }
    }
}
