package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.tobus.ui.glass.GlassBottomSheetDialog
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.launch

private enum class TimetableDayTab(val offset: Int) {
    TODAY(0),
    TOMORROW(1),
}

/**
 * Liquid Glass Bottom Sheet displaying the official GTT theoretical ("tabellone") timetable
 * for a specific `(stop, lineCode)` across Today & Tomorrow in a clean editorial 4-column
 * timeline with synchronized hour jump rail and floating Dynamic-Island quick alert capsule.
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
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val isSecondaryDir = request.stop.directionId == 1
    val lineAccent = if (isSecondaryDir) secondaryAccent else primaryAccent
    val onLineAccent = if (isSecondaryDir) onSecondaryAccent else onPrimaryAccent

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
    val todayShortTag = remember(nowMillis / 60_000L) { formatShortDayTag(nowMillis, 0) }
    val tomorrowShortTag = remember(nowMillis / 60_000L) { formatShortDayTag(nowMillis, 1) }

    val pastCount = remember(currentTimetable, isToday, nowSec) {
        if (!isToday || currentTimetable == null) 0
        else currentTimetable.departures.count { it.epochSeconds < nowSec - 60L }
    }
    val upcomingCount = remember(currentTimetable, isToday, nowSec) {
        if (currentTimetable == null) 0
        else if (!isToday) currentTimetable.departures.size
        else currentTimetable.departures.count { it.epochSeconds >= nowSec - 60L }
    }
    val nextUpcomingDeparture = remember(currentTimetable, isToday, nowSec) {
        if (!isToday || currentTimetable == null) null
        else currentTimetable.departures.firstOrNull { it.epochSeconds >= nowSec - 60L }
    }
    val nextUpcomingEpochSec = nextUpcomingDeparture?.epochSeconds
    val typicalHeadwayMin = remember(currentTimetable, isToday, nowSec) {
        if (!isToday || currentTimetable == null) null
        else computeTypicalHeadwayMinutes(currentTimetable.departures, nowSec)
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

    GlassBottomSheetDialog(
        onDismissRequest = {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        },
        accentTint = lineAccent,
        maxWidth = 540.dp,
        heightFraction = 0.86f,
        modifier = Modifier.testTag("stop_line_timetable_dialog"),
    ) { dragDismissModifier ->
        val animatedDismiss = LocalGlassModalDismiss.current ?: {
            performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
            onDismiss()
        }

        // 1. Compact Cohesive Header (drag-to-dismiss enabled)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragDismissModifier)
                .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .background(lineAccent, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 2.5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = request.lineCode,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = onLineAccent,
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
                    iconSize = 17.dp,
                    buttonSize = 48.dp,
                    showSubtleBackdrop = true,
                    onClick = { animatedDismiss() },
                    modifier = Modifier.testTag("close_timetable_dialog_button"),
                )
            }

            // Quiet, honest theoretical notice — clear without a heavy warning box
            Row(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .testTag("timetable_theoretical_notice"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.Schedule,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = tr(
                        "Tabellone teorico GTT · non in tempo reale, possibili ritardi",
                        "Theoretical GTT timetable · not live-tracked, delays possible",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 2. Cohesive Elastic Day Switcher (Oggi · Sab 5 | Domani · Dom 6)
        SlidingGlassSegmentedControl(
            items = TimetableDayTab.entries,
            selectedIndex = selectedDay.ordinal,
            labelProvider = { tab ->
                when (tab) {
                    TimetableDayTab.TODAY -> "${tr("Oggi", "Today")} · $todayShortTag"
                    TimetableDayTab.TOMORROW -> "${tr("Domani", "Tomorrow")} · $tomorrowShortTag"
                }
            },
            onSelect = { _, tab -> selectedDay = tab },
            tagPrefix = "timetable_day",
            accentColor = lineAccent,
            height = 42.dp,
            modifier = Modifier.padding(horizontal = 18.dp),
        )

        // 3. Body State + Synchronized Hour Jump Rail + Editorial Timeline + Floating Alert Capsule
        val bodyKey = when {
            currentTimetable == null -> "loading_${selectedDay.offset}"
            !currentTimetable.sourceAvailable -> "unavailable"
            currentTimetable.isCalendarExpired -> "expired"
            currentTimetable.departures.isEmpty() -> "empty_${selectedDay.offset}"
            else -> "ready_${selectedDay.offset}"
        }

        val readyListState = rememberLazyListState()
        val hasBannerItem = allTodayFinished

        // Reset scroll to the top when flipping Oggi ↔ Domani or toggling past runs
        LaunchedEffect(selectedDay, showPastDepartures) {
            readyListState.scrollToItem(0)
        }

        val activeVisibleHourKey by remember(hourGroups, hasBannerItem) {
            derivedStateOf {
                if (hourGroups.isEmpty()) {
                    null
                } else {
                    val offset = if (hasBannerItem) 1 else 0
                    val groupIdx = (readyListState.firstVisibleItemIndex - offset)
                        .coerceIn(0, hourGroups.lastIndex)
                    hourGroups[groupIdx].key
                }
            }
        }

        // Whisper-quiet status strip (Prossima corsa + cadenza media / count + active alert pill)
        if (bodyKey.startsWith("ready_") && currentTimetable != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isToday && nextUpcomingDeparture != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(lineAccent, CircleShape),
                        )
                        val cadenceSuffix = typicalHeadwayMin?.let {
                            " · " + tr("ogni ~$it min", "every ~$it min")
                        }.orEmpty()
                        Text(
                            text = tr("Prossima", "Next") + " ${nextUpcomingDeparture.clockTime}$cadenceSuffix",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        val summaryLabel = when {
                            isToday -> "${currentTimetable.departures.size} " + tr("corse terminate", "trips ended")
                            else -> "${currentTimetable.departures.size} " + tr("corse programmate", "scheduled trips")
                        }
                        Text(
                            text = summaryLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isToday && upcomingCount > 0) {
                        Text(
                            text = "$upcomingCount " + tr("rimaste", "left"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = TextTertiary,
                            maxLines = 1,
                        )
                    }
                    if (existingOneShotRule != null && supportsQuickAlert) {
                        val badgeColor = if (isExistingOneShotLive) AccentEmerald else lineAccent
                        val activeInt = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .glassInteractive(activeInt) {
                                    onOpenQuickAlertForDeparture(null)
                                }
                                .testTag("timetable_existing_alert_badge"),
                            shape = RoundedCornerShape(999.dp),
                            color = badgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.48f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsActive,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(12.dp),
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
                }
            }

            // Synchronized horizontal hour jump-bar + collapsible Past pill
            if (hourGroups.size > 1 || (isToday && pastCount > 0 && upcomingCount > 0)) {
                TimetableHourJumpRail(
                    hourGroups = hourGroups,
                    activeHourKey = activeVisibleHourKey,
                    pastCount = pastCount,
                    showPastDepartures = showPastDepartures,
                    showPastToggle = isToday && pastCount > 0 && upcomingCount > 0,
                    accent = lineAccent,
                    onAccent = onLineAccent,
                    onTogglePast = { showPastDepartures = !showPastDepartures },
                    onJumpToHour = { groupIdx ->
                        val itemIndex = groupIdx + if (hasBannerItem) 1 else 0
                        scope.launch {
                            if (isReducedMotion) {
                                readyListState.scrollToItem(itemIndex)
                            } else {
                                readyListState.animateScrollToItem(itemIndex)
                            }
                        }
                    },
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
                )
            }

            // Subtle hairline separating sticky chrome from scrolling timetable
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Color(0x18FFFFFF)),
            )
        } else {
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Scrollable Editorial Timeline + Floating Dynamic-Island Alert Capsule overlay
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
                        (fadeIn(tween(185, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) {
                                if (forward) it / 9 else -it / 9
                            })
                            .togetherWith(
                                fadeOut(tween(120)) +
                                    slideOutHorizontally(tween(150)) {
                                        if (forward) -it / 11 else it / 11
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
                            title = tr("Nessuna corsa programmata", "No scheduled trips"),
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
                        val canScrollUp by remember(readyListState) {
                            derivedStateOf { readyListState.canScrollBackward }
                        }
                        val canScrollDown by remember(readyListState) {
                            derivedStateOf { readyListState.canScrollForward }
                        }
                        val navBarBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars
                            .asPaddingValues()
                            .calculateBottomPadding()
                        val bottomListPadding = navBarBottom + if (selectedDeparture != null) 118.dp else 74.dp

                        LazyColumn(
                            state = readyListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                .drawWithContent {
                                    drawContent()
                                    val topFadePx = 14.dp.toPx().coerceAtMost(size.height * 0.14f)
                                    val bottomFadePx = 44.dp.toPx().coerceAtMost(size.height * 0.24f)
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
                            contentPadding = PaddingValues(top = 2.dp, bottom = bottomListPadding),
                        ) {
                            if (allTodayFinished) {
                                item(key = "today_finished_banner") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                            .background(lineAccent.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                                            .border(1.dp, lineAccent.copy(alpha = 0.34f), RoundedCornerShape(16.dp))
                                            .padding(horizontal = 13.dp, vertical = 10.dp),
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
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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

                            itemsIndexed(
                                items = hourGroups,
                                key = { _, g -> g.key },
                            ) { idx, group ->
                                TimetableEditorialHourRow(
                                    group = group,
                                    isToday = isToday,
                                    nowSec = nowSec,
                                    nextUpcomingEpochSec = nextUpcomingEpochSec,
                                    selectedDeparture = selectedDeparture,
                                    primaryHeadsignNorm = primaryHeadsignNorm,
                                    accent = lineAccent,
                                    onAccent = onLineAccent,
                                    supportsQuickAlert = supportsQuickAlert,
                                    showBottomDivider = idx < hourGroups.lastIndex,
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

            // Soft bottom veil so scrolled rows glide seamlessly behind the floating capsule
            if (bodyKey.startsWith("ready_")) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(92.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xCC0B0E16),
                                    Color(0xF50B0E16),
                                ),
                            ),
                        ),
                )
            }

            // Floating Dynamic-Island Quick Live Alert Capsule (detached, rounded, zero rectangular border!)
            val selDep = selectedDeparture
            androidx.compose.animation.AnimatedVisibility(
                visible = selDep != null,
                enter = fadeIn(tween(170)) +
                    slideInVertically(
                        animationSpec = if (isReducedMotion) snap() else glassSpring(),
                        initialOffsetY = { (it * 0.45f).toInt() },
                    ) +
                    scaleIn(
                        initialScale = 0.94f,
                        animationSpec = if (isReducedMotion) snap() else glassSpring(),
                    ),
                exit = fadeOut(tween(120)) +
                    slideOutVertically(
                        animationSpec = tween(150, easing = FastOutSlowInEasing),
                        targetOffsetY = { (it * 0.35f).toInt() },
                    ) +
                    scaleOut(targetScale = 0.96f, animationSpec = tween(120)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (selDep != null) {
                    TimetableFloatingAlertCapsule(
                        departure = selDep,
                        isToday = isToday,
                        primaryHeadsignNorm = primaryHeadsignNorm,
                        existingOneShotRule = existingOneShotRule,
                        supportsQuickAlert = supportsQuickAlert,
                        accent = lineAccent,
                        onAccent = onLineAccent,
                        onOpenQuickAlert = onOpenQuickAlertForDeparture,
                    )
                }
            }

            // Minimal floating guidance pill when no time is selected yet
            androidx.compose.animation.AnimatedVisibility(
                visible = selDep == null &&
                    supportsQuickAlert &&
                    upcomingCount > 0 &&
                    bodyKey.startsWith("ready_"),
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(100)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .background(Color(0xCC141926), RoundedCornerShape(999.dp))
                        .border(0.75.dp, Color(0x24FFFFFF), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = ToBusIcons.NotificationsNone,
                        contentDescription = null,
                        tint = TextSubtitle,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = tr(
                            "Tocca un orario per impostare un avviso live",
                            "Tap any time to set a live GPS alert",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(GlassRowFill, RoundedCornerShape(22.dp))
                .border(1.dp, GlassRowBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 22.dp, vertical = 24.dp),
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
                        .height(48.dp)
                        .glassInteractive(actionInt, onClick = onAction)
                        .testTag("timetable_empty_action_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp),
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
                            color = accent,
                        )
                    }
                }
            }
        }
    }
}
