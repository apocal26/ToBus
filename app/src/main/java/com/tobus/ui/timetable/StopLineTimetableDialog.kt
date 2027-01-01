package com.tobus.ui.timetable

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.mandatorySystemGestures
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopLineTimetableRequest
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.core.GttIdentifiers
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassBottomSheetDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.data.model.arrivalalerts.QuickOneShotAlertRequest
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.ui.servicealerts.timetableNotices
import com.tobus.ui.stopcard.StopHeaderGhostActionButton
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.launch

/** Low and wide. A split screen is low but narrow: there the day switcher would leave no room for the stop name. */
@Composable
private fun isPhoneOnItsSide(): Boolean =
    LocalConfiguration.current.run { screenHeightDp < 480 && screenWidthDp >= 640 }

private enum class TimetableDayTab(val offset: Int) {
    TODAY(0),
    TOMORROW(1),
}

private val LinePillSpecularBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x34FFFFFF),
        Color.Transparent,
    ),
)

private val TimelineBackingBrush = Brush.verticalGradient(
    colors = listOf(
        Color(0x38070B13),
        Color(0x78060911),
        Color(0xA605080F),
    ),
)

/**
 * Liquid Glass Bottom Sheet displaying the official GTT theoretical ("tabellone") timetable
 * on compact smartphones, delegating layout & interaction to [StopLineTimetableContent].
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
    colorByDirection: Boolean = true,
    serviceAlerts: List<ServiceAlertInfo> = emptyList(),
    olderAlerts: List<ServiceAlertInfo> = emptyList(),
) {
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val isSecondaryDir = colorByDirection && request.stop.directionId == 1
    val lineAccent = if (ToBusThemeTokens.isExpressive) {
        MaterialTheme.colorScheme.primary
    } else if (isSecondaryDir) {
        secondaryAccent
    } else {
        primaryAccent
    }

    val isShortWindow = isPhoneOnItsSide()
    GlassBottomSheetDialog(
        onDismissRequest = onDismiss,
        accentTint = lineAccent,
        maxWidth = if (isShortWindow) 760.dp else 540.dp,
        heightFraction = if (isShortWindow) 1f else 0.87f,
        modifier = Modifier.testTag("stop_line_timetable_dialog"),
    ) { dragDismissModifier ->
        val animatedDismiss = LocalGlassModalDismiss.current ?: onDismiss
        StopLineTimetableContent(
            request = request,
            nowMillis = nowMillis,
            existingOneShotRule = existingOneShotRule,
            isExistingOneShotLive = isExistingOneShotLive,
            getFastCachedTimetable = getFastCachedTimetable,
            loadDayTimetable = loadDayTimetable,
            onOpenQuickAlertForDeparture = onOpenQuickAlertForDeparture,
            onClosePanel = { animatedDismiss() },
            colorByDirection = colorByDirection,
            serviceAlerts = serviceAlerts,
            olderAlerts = olderAlerts,
            isInlineWidePanel = false,
            dragDismissModifier = dragDismissModifier,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Shared timetable body rendered inside [StopLineTimetableDialog] on smartphones or inline
 * inside the wide-screen Dynamic Island inspector panel on tablets.
 */
@Composable
internal fun StopLineTimetableContent(
    request: StopLineTimetableRequest,
    nowMillis: Long,
    existingOneShotRule: StopArrivalAlertRule?,
    isExistingOneShotLive: Boolean,
    getFastCachedTimetable: (dayOffset: Int) -> StopLineDayTimetable?,
    loadDayTimetable: suspend (dayOffset: Int) -> StopLineDayTimetable,
    onOpenQuickAlertForDeparture: (ScheduledStopDeparture?) -> Unit,
    onClosePanel: () -> Unit,
    colorByDirection: Boolean = true,
    serviceAlerts: List<ServiceAlertInfo> = emptyList(),
    olderAlerts: List<ServiceAlertInfo> = emptyList(),
    isInlineWidePanel: Boolean = false,
    onBackToStop: (() -> Unit)? = null,
    dragDismissModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = LocalToBusReducedMotion.current
    val ambientPulseState = rememberTimetableAmbientPulse()
    val ambientPulseProvider: () -> Float = remember(ambientPulseState) { { ambientPulseState.value } }
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent
    val isSecondaryDir = colorByDirection && request.stop.directionId == 1
    val lineAccent = if (isExpressive) {
        cs.primary
    } else if (isSecondaryDir) {
        secondaryAccent
    } else {
        primaryAccent
    }
    val onLineAccent = if (isExpressive) {
        cs.onPrimary
    } else if (isSecondaryDir) {
        onSecondaryAccent
    } else {
        onPrimaryAccent
    }
    val activePalette = ToBusThemeTokens.palette
    val semanticDirectionColor = Color(
        if (isSecondaryDir) activePalette.secondaryArgb else activePalette.primaryArgb,
    )

    val stopShort = remember(request.stop.name) { shortTurinPlaceName(request.stop.name) }
    val supportsQuickAlert = remember(request.lineCode) {
        !GttIdentifiers.isNonLiveTrackedLine(request.lineCode)
    }

    var selectedDay by rememberSaveable(request.stop.stopId, request.lineCode) {
        mutableStateOf(TimetableDayTab.TODAY)
    }
    var showPastDepartures by rememberSaveable(request.stop.stopId, request.lineCode) {
        mutableStateOf(false)
    }
    var selectedDeparture by remember(request.stop.stopId, request.lineCode) {
        mutableStateOf<ScheduledStopDeparture?>(null)
    }
    var reloadNonce by remember(request.stop.stopId, request.lineCode) { mutableIntStateOf(0) }
    var lastHandledReloadNonce by remember(request.stop.stopId, request.lineCode) { mutableIntStateOf(0) }

    val romeDayKey = remember(nowMillis / 60_000L) {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
            timeInMillis = nowMillis
        }
        cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    }

    val loadedByOffset = remember(request.stop.stopId, request.lineCode, romeDayKey) {
        mutableStateMapOf<Int, StopLineDayTimetable>().apply {
            getFastCachedTimetable(0)?.let { put(0, it) }
            getFastCachedTimetable(1)?.let { put(1, it) }
        }
    }

    LaunchedEffect(request.stop.stopId, request.lineCode, selectedDay, reloadNonce, romeDayKey) {
        val targetOffset = selectedDay.offset
        val isExplicitReload = reloadNonce != lastHandledReloadNonce
        if (isExplicitReload) {
            lastHandledReloadNonce = reloadNonce
        }
        if (loadedByOffset[targetOffset] == null || isExplicitReload) {
            val loaded = loadDayTimetable(targetOffset)
            loadedByOffset[targetOffset] = loaded
        }
        // Silently pre-warm the opposite day so switching Oggi ↔ Domani feels instantaneous
        val otherOffset = if (targetOffset == 0) 1 else 0
        if (loadedByOffset[otherOffset] == null) {
            runSuspendCatching {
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

    val nowMinuteBucket = nowMillis / 60_000L
    val nowSec = nowMinuteBucket * 60L
    val isToday = selectedDay == TimetableDayTab.TODAY
    val todayShortTag = remember(nowMinuteBucket) { formatShortDayTag(nowMillis, 0) }
    val tomorrowShortTag = remember(nowMinuteBucket) { formatShortDayTag(nowMillis, 1) }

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

    val rootModifier = if (isInlineWidePanel) {
        modifier.testTag("stop_line_timetable_dialog")
    } else {
        modifier
    }

    // A phone on its side: day switcher in the header and tighter spacing, or only one row of times would be left
    val isShortWindow = !isInlineWidePanel && isPhoneOnItsSide()
    // Cohesive Elastic Day Switcher (Oggi · Sab 5 | Domani · Dom 6)
    val daySwitcher: @Composable (Modifier) -> Unit = { switcherModifier ->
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
            modifier = switcherModifier,
        )
    }

    Column(modifier = rootModifier) {
        // 1. Refined Architectural Header (with inline Back navigation on wide tablet panel)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragDismissModifier)
                .padding(
                    start = if (isInlineWidePanel) 8.dp else 18.dp,
                    end = 8.dp,
                    top = 4.dp,
                    bottom = if (isShortWindow) 2.dp else 11.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (isShortWindow) 2.dp else 6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isInlineWidePanel && onBackToStop != null) {
                    StopHeaderGhostActionButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = tr("Torna agli arrivi della fermata", "Back to stop arrivals"),
                        tint = TextPrimary.copy(alpha = 0.92f),
                        iconSize = 18.dp,
                        buttonSize = 48.dp,
                        showSubtleBackdrop = true,
                        onClick = onBackToStop,
                        modifier = Modifier.testTag("timetable_back_button"),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        val linePillRim = remember(lineAccent) {
                            liquidGlassTintedRimBrush(
                                accent = lineAccent,
                                topWhiteAlpha = 0.68f,
                                midAccentAlpha = 0.28f,
                                bottomAccentAlpha = 0.34f,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(lineAccent)
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                            .border(0.85.dp, linePillRim, RoundedCornerShape(999.dp))
                                    },
                                )
                                .padding(horizontal = 11.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = lineDisplayName(request.lineCode),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = onLineAccent,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = stopShort,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }

                    val headerTextPrimary = TextPrimary
                    val headerTextSubtitle = TextSubtitle
                    val subtitleAnnotated = remember(request.stop.displayCode, resolvedHeadsign, headerTextPrimary, headerTextSubtitle) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = headerTextSubtitle.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)) {
                                append("#${request.stop.displayCode}")
                            }
                            if (!resolvedHeadsign.isNullOrBlank()) {
                                withStyle(SpanStyle(color = headerTextSubtitle.copy(alpha = 0.65f))) {
                                    append("  ·  → ")
                                }
                                withStyle(SpanStyle(color = headerTextPrimary.copy(alpha = 0.80f), fontWeight = FontWeight.Medium)) {
                                    append(resolvedHeadsign)
                                }
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isExpressive) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(semanticDirectionColor, CircleShape)
                                    .then(
                                        if (!ToBusThemeTokens.isDarkSurface) {
                                            Modifier.border(0.75.dp, cs.outline.copy(alpha = 0.55f), CircleShape)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                        Text(
                            text = subtitleAnnotated,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (isShortWindow) daySwitcher(Modifier.padding(horizontal = 8.dp).width(300.dp))

                if (!LocalClosesFromHandle.current) {
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = TextPrimary.copy(alpha = 0.84f),
                        iconSize = 17.dp,
                        buttonSize = 48.dp,
                        showSubtleBackdrop = true,
                        hapticKind = if (isInlineWidePanel) LightHapticKind.SHEET_CLOSE else null,
                        onClick = onClosePanel,
                        modifier = Modifier.testTag("close_timetable_dialog_button"),
                    )
                }
            }

            // Crisp, legible inline theoretical timetable notice
            Row(
                modifier = Modifier
                    .padding(start = if (isInlineWidePanel) 10.dp else 0.dp, end = 10.dp)
                    .then(
                        if (isExpressive) {
                            Modifier.background(cs.surfaceContainerHighest, RoundedCornerShape(999.dp))
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                                .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("timetable_theoretical_notice"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.Schedule,
                    contentDescription = null,
                    tint = lineAccent.copy(alpha = 0.80f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = if (isInlineWidePanel) {
                        tr(
                            "Tabellone teorico GTT · non in tempo reale",
                            "Theoretical GTT timetable · not live-tracked",
                        )
                    } else {
                        tr(
                            "Tabellone teorico GTT · non in tempo reale, possibili ritardi",
                            "Theoretical GTT timetable · not live-tracked, delays possible",
                        )
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = TextPrimary.copy(alpha = 0.68f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 2. Day switcher, unless it is already in the header
        if (!isShortWindow) daySwitcher(Modifier.padding(horizontal = 18.dp))

        val notices = remember(serviceAlerts, olderAlerts, request.lineCode, selectedDay, nowMinuteBucket) {
            timetableNotices(serviceAlerts, request.lineCode, selectedDay.offset, nowMillis, olderAlerts, request.stop.displayCode)
        }
        TimetableServiceNotice(
            notices = notices,
            nowSec = nowSec,
            isShortWindow = isShortWindow,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = if (isShortWindow) 2.dp else 10.dp),
        )

        // 3. Body State + Accurately Scroll-Synced Hour Jump Rail + Editorial Timeline + Floating Dock
        val bodyKey = when {
            currentTimetable == null -> "loading_${selectedDay.offset}"
            !currentTimetable.sourceAvailable -> "unavailable"
            currentTimetable.isCalendarExpired -> "expired"
            currentTimetable.departures.isEmpty() -> "empty_${selectedDay.offset}"
            else -> "ready_${selectedDay.offset}"
        }

        // Dedicated LazyListState per day so outgoing & incoming AnimatedContent pages never fight
        // over a single scroll controller during the Oggi ↔ Domani transition.
        val todayListState = rememberLazyListState()
        val tomorrowListState = rememberLazyListState()
        val activeListState = if (isToday) todayListState else tomorrowListState
        val hasBannerItem = allTodayFinished

        // Reset Today's scroll to top when expanding/collapsing past runs
        LaunchedEffect(showPastDepartures) {
            todayListState.scrollToItem(0)
        }

        // Clean interactive status strip (fixed min height prevents vertical jump on Oggi ↔ Domani flip)
        if (bodyKey.startsWith("ready_") && currentTimetable != null) {
            val serviceSpanLabel = remember(currentTimetable) {
                val first = currentTimetable.departures.firstOrNull()?.clockTime
                val last = currentTimetable.departures.lastOrNull()?.clockTime
                if (first != null && last != null && first != last) "$first – $last" else null
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 18.dp,
                        end = 18.dp,
                        top = if (isShortWindow) 2.dp else 12.dp,
                        bottom = if (isShortWindow) 4.dp else 10.dp,
                    )
                    .heightIn(min = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (isToday && nextUpcomingDeparture != null) {
                        val nextJumpInt = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .glassInteractive(nextJumpInt, hapticKind = LightHapticKind.TAP_SOFT) {
                                    val nextGroupIdx = hourGroups.indexOfFirst { it.isNextActiveHour }
                                    if (nextGroupIdx >= 0) {
                                        val itemIndex = nextGroupIdx + if (hasBannerItem) 1 else 0
                                        scope.launch {
                                            if (isReducedMotion) {
                                                activeListState.scrollToItem(itemIndex)
                                            } else {
                                                activeListState.animateScrollToItem(itemIndex)
                                            }
                                        }
                                    }
                                    if (supportsQuickAlert) {
                                        selectedDeparture = nextUpcomingDeparture
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .drawBehind {
                                            drawCircle(color = lineAccent.copy(alpha = 0.24f * ambientPulseProvider()))
                                        },
                                )
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(lineAccent, CircleShape),
                                )
                            }
                            val statusTextPrimary = TextPrimary
                            val statusTextSubtitle = TextSubtitle
                            val statusText = remember(nextUpcomingDeparture.clockTime, typicalHeadwayMin, statusTextPrimary, statusTextSubtitle) {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = statusTextPrimary, fontWeight = FontWeight.SemiBold)) {
                                        append(tr("Prossima", "Next"))
                                        append(" ")
                                        append(nextUpcomingDeparture.clockTime)
                                    }
                                    if (typicalHeadwayMin != null) {
                                        withStyle(SpanStyle(color = statusTextSubtitle.copy(alpha = 0.90f), fontWeight = FontWeight.Normal)) {
                                            append(" · ")
                                            append(tr("ogni ~$typicalHeadwayMin min", "every ~$typicalHeadwayMin min"))
                                        }
                                    }
                                }
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum",
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        val depCount = currentTimetable.departures.size
                        val summaryLabel = when {
                            isToday -> if (depCount == 1) {
                                tr("1 corsa terminata", "1 trip ended")
                            } else {
                                "$depCount " + tr("corse terminate", "trips ended")
                            }
                            else -> if (depCount == 1) {
                                tr("1 corsa programmata", "1 scheduled trip")
                            } else {
                                "$depCount " + tr("corse programmate", "scheduled trips")
                            }
                        }
                        Text(
                            text = summaryLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextPrimary.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (isToday && pastCount > 0 && upcomingCount > 0) {
                        TimetablePastTogglePill(
                            pastCount = pastCount,
                            showPastDepartures = showPastDepartures,
                            onTogglePast = { showPastDepartures = !showPastDepartures },
                        )
                    } else if (isToday && upcomingCount > 0) {
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(cs.surfaceContainerHighest, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                                            .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                                    },
                                )
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (upcomingCount == 1) {
                                    tr("1 rimasta", "1 left")
                                } else {
                                    "$upcomingCount " + tr("rimaste", "left")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TextPrimary.copy(alpha = 0.76f),
                                maxLines = 1,
                            )
                        }
                    } else if (!isToday && serviceSpanLabel != null) {
                        Box(
                            modifier = Modifier
                                .height(30.dp)
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(cs.surfaceContainerHighest, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                                            .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                                    },
                                )
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = serviceSpanLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = TextPrimary.copy(alpha = 0.74f),
                                maxLines = 1,
                            )
                        }
                    }
                    if (existingOneShotRule != null && supportsQuickAlert) {
                        val badgeColor = if (isExistingOneShotLive) ToBusThemeTokens.liveEmerald else lineAccent
                        val activeInt = remember { MutableInteractionSource() }
                        val alertBadgeRim = remember(badgeColor) {
                            liquidGlassTintedRimBrush(
                                accent = badgeColor,
                                topWhiteAlpha = 0.56f,
                                midAccentAlpha = 0.44f,
                                bottomAccentAlpha = 0.52f,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .glassInteractive(activeInt) {
                                    onOpenQuickAlertForDeparture(null)
                                }
                                .testTag("timetable_existing_alert_badge"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                modifier = Modifier
                                    .heightIn(min = 30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .liquidGlassSpecularPress(activeInt, tint = badgeColor),
                                shape = RoundedCornerShape(999.dp),
                                color = badgeColor.copy(alpha = 0.18f),
                                border = if (isExpressive) {
                                    BorderStroke(1.dp, badgeColor.copy(alpha = 0.54f))
                                } else {
                                    BorderStroke(1.dp, alertBadgeRim)
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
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
            }

            // Crisp hairline separating sticky header chrome from the deeper timeline backdrop
            val headerDividerColors = if (isExpressive) {
                listOf(
                    cs.outlineVariant.copy(alpha = 0.18f),
                    cs.outlineVariant.copy(alpha = 0.60f),
                    cs.outlineVariant.copy(alpha = 0.18f),
                )
            } else {
                listOf(
                    Color(0x0CFFFFFF),
                    Color(0x26FFFFFF),
                    Color(0x0CFFFFFF),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(Brush.horizontalGradient(colors = headerDividerColors)),
            )
        } else {
            Spacer(modifier = Modifier.height(10.dp))
        }

        val isExpressiveTimetable = ToBusThemeTokens.isExpressive
        val timetableSurface = MaterialTheme.colorScheme.surfaceContainerLow

        // Scrollable Editorial Timeline + Unified Dynamic-Island Floating Bottom Dock
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(
                    if (isExpressiveTimetable) {
                        Modifier.background(timetableSurface)
                    } else {
                        Modifier.background(TimelineBackingBrush)
                    },
                ),
        ) {
            AnimatedContent(
                targetState = bodyKey,
                transitionSpec = {
                    val isDayFlip = initialState.startsWith("ready_") && targetState.startsWith("ready_")
                    if (isReducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else if (isDayFlip) {
                        val forward = targetState.endsWith("_1")
                        (fadeIn(tween(190, delayMillis = 35, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) {
                                if (forward) it / 10 else -it / 10
                            })
                            .togetherWith(
                                fadeOut(tween(115, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(145, easing = FastOutSlowInEasing)) {
                                        if (forward) -it / 12 else it / 12
                                    },
                            )
                            .using(SizeTransform(clip = true))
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
                            applyNavBarPadding = !isInlineWidePanel,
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
                                "Il tabellone GTT non prevede passaggi della linea ${lineDisplayName(request.lineCode)} da questa fermata in questa giornata.",
                                "The official GTT timetable shows no scheduled trips for line ${lineDisplayName(request.lineCode)} at this stop on this day.",
                            ),
                            actionLabel = if (selectedDay == TimetableDayTab.TODAY) {
                                tr("Vedi orari di domani", "View tomorrow's timetable")
                            } else {
                                null
                            },
                            actionIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            accent = lineAccent,
                            applyNavBarPadding = !isInlineWidePanel,
                            onAction = { selectedDay = TimetableDayTab.TOMORROW },
                        )
                    }

                    else -> {
                        val pageOffset = if (stateKey.endsWith("_1")) 1 else 0
                        val pageIsToday = pageOffset == 0
                        val pageTimetable = loadedByOffset[pageOffset]
                        val pageListState = if (pageIsToday) todayListState else tomorrowListState
                        val pageNextUpcomingEpochSec = remember(pageTimetable, pageIsToday, nowSec) {
                            if (!pageIsToday || pageTimetable == null) null
                            else pageTimetable.departures.firstOrNull { it.epochSeconds >= nowSec - 60L }?.epochSeconds
                        }
                        val pageUpcomingCount = remember(pageTimetable, pageIsToday, nowSec) {
                            if (pageTimetable == null) 0
                            else if (!pageIsToday) pageTimetable.departures.size
                            else pageTimetable.departures.count { it.epochSeconds >= nowSec - 60L }
                        }
                        val pageAllTodayFinished = pageIsToday &&
                            pageTimetable != null &&
                            pageTimetable.departures.isNotEmpty() &&
                            pageUpcomingCount == 0
                        val pagePrimaryHeadsignNorm = remember(pageTimetable?.primaryHeadsign) {
                            pageTimetable?.primaryHeadsign?.let(::shortTurinPlaceName)?.trim()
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
                        val bottomListPadding = safeBottomInset + if (selectedDeparture != null) {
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
                                                        selectedDay = TimetableDayTab.TOMORROW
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
                                        selectedDeparture = if (pageOffset == selectedDay.offset) selectedDeparture else null,
                                        primaryHeadsignNorm = pagePrimaryHeadsignNorm,
                                        accent = lineAccent,
                                        onAccent = onLineAccent,
                                        supportsQuickAlert = supportsQuickAlert,
                                        showBottomDivider = idx < pageHourGroups.lastIndex,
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

                            // Lightweight top edge feather (replaces heavy Offscreen DstIn compositing pass)
                            if (canScrollUp) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .fillMaxWidth()
                                        .height(14.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    if (isExpressiveTimetable) timetableSurface.copy(alpha = 0.90f) else Color(0xD80A0F1A),
                                                    Color.Transparent,
                                                ),
                                            ),
                                        ),
                                )
                            }
                        }
                    }
                }
            }

            // Compute safe bottom clearance: compact panel-relative padding when inline on tablet,
            // gesture-bar-safe clearance when inside an edge-to-edge full-screen Dialog on smartphone.
            val dockSafeBottomPadding = if (isInlineWidePanel) {
                12.dp
            } else {
                val dockNavBottom = WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding()
                val dockGestureBottom = WindowInsets.mandatorySystemGestures
                    .asPaddingValues()
                    .calculateBottomPadding()
                maxOf(dockNavBottom, dockGestureBottom, 30.dp) + 10.dp
            }

            // Deep, smooth bottom veil so scrolled hours dissolve completely before reaching the floating dock
            if (bodyKey.startsWith("ready_")) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height((if (isInlineWidePanel) 74.dp else 94.dp) + dockSafeBottomPadding)
                        .background(
                            Brush.verticalGradient(
                                colors = if (isExpressiveTimetable) {
                                    listOf(
                                        Color.Transparent,
                                        timetableSurface.copy(alpha = 0.78f),
                                        timetableSurface.copy(alpha = 0.94f),
                                        timetableSurface,
                                    )
                                } else {
                                    listOf(
                                        Color.Transparent,
                                        Color(0xBC080B13),
                                        Color(0xEE070A11),
                                        Color(0xFC060910),
                                    )
                                },
                            ),
                        ),
                )
            }

            // Unified morphing bottom floating dock: seamless cross-morph between subtle hint pill
            // and the elevated Dynamic-Island alert capsule (never overlapping system navigation!)
            var lastSelectedDeparture by remember(request.stop.stopId, request.lineCode, selectedDay) {
                mutableStateOf<ScheduledStopDeparture?>(null)
            }
            SideEffect {
                if (selectedDeparture != null) {
                    lastSelectedDeparture = selectedDeparture
                }
            }
            val showFloatingDock = bodyKey.startsWith("ready_") &&
                (selectedDeparture != null || (supportsQuickAlert && upcomingCount > 0))
            if (showFloatingDock) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = dockSafeBottomPadding),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AnimatedContent(
                        targetState = selectedDeparture != null,
                        transitionSpec = {
                            if (isReducedMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else if (targetState) {
                                // Expanding from guidance pill → Dynamic Island alert capsule
                                val dockEnterSpring = if (isExpressiveTimetable) glassSpring() else LiquidGlassMotion.silkySpatial<androidx.compose.ui.unit.IntOffset>()
                                val dockScaleSpring = if (isExpressiveTimetable) glassSpring() else LiquidGlassMotion.silkySpatial<Float>()
                                (fadeIn(tween(180)) +
                                    slideInVertically(
                                        animationSpec = dockEnterSpring,
                                        initialOffsetY = { (it * 0.40f).toInt() },
                                    ) +
                                    scaleIn(
                                        initialScale = 0.92f,
                                        animationSpec = dockScaleSpring,
                                    ))
                                    .togetherWith(
                                        fadeOut(tween(100)) +
                                            scaleOut(targetScale = 0.92f, animationSpec = tween(100)),
                                    )
                                    .using(SizeTransform(clip = false))
                            } else {
                                // Collapsing from alert capsule → quiet guidance pill
                                (fadeIn(tween(180, delayMillis = 55)) +
                                    scaleIn(initialScale = 0.94f, animationSpec = tween(190, easing = FastOutSlowInEasing)))
                                    .togetherWith(
                                        fadeOut(tween(120)) +
                                            slideOutVertically(
                                                animationSpec = tween(145, easing = FastOutSlowInEasing),
                                                targetOffsetY = { (it * 0.30f).toInt() },
                                            ) +
                                            scaleOut(targetScale = 0.94f, animationSpec = tween(120)),
                                    )
                                    .using(SizeTransform(clip = false))
                            }
                        },
                        contentAlignment = Alignment.BottomCenter,
                        label = "timetable_bottom_floating_dock",
                    ) { hasSelection ->
                        val selDep = selectedDeparture ?: lastSelectedDeparture
                        if (hasSelection && selDep != null) {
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
                        } else {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .then(
                                        if (isExpressiveTimetable) {
                                            Modifier
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(999.dp))
                                                .border(
                                                    0.8.dp,
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                                    RoundedCornerShape(999.dp),
                                                )
                                        } else {
                                            Modifier
                                                .background(Color(0xDE141A29), RoundedCornerShape(999.dp))
                                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                                .border(0.9.dp, LiquidGlassBrushes.CardRimBrush, RoundedCornerShape(999.dp))
                                        },
                                    )
                                    .padding(horizontal = 15.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsNone,
                                    contentDescription = null,
                                    tint = lineAccent.copy(alpha = 0.88f),
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = tr(
                                        "Tocca un orario per impostare un avviso live",
                                        "Tap any time to set a live GPS alert",
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = TextPrimary.copy(alpha = 0.80f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun findActiveOneShotRuleForStopLine(
    rules: List<StopArrivalAlertRule>,
    stopId: String,
    stopCode: String,
    lineCode: String,
    nowMillis: Long,
): StopArrivalAlertRule? = rules.firstOrNull { rule ->
    rule.enabled &&
        rule.isOneShot &&
        !ArrivalScheduleCalculator.isOneShotRuleExpired(rule, nowMillis) &&
        rule.lineCode.equals(lineCode, ignoreCase = true) &&
        (rule.stopId.equals(stopId, ignoreCase = true) ||
            rule.stopCode.equals(stopCode, ignoreCase = true))
}

internal fun buildQuickAlertRequestFromTimetable(
    request: StopLineTimetableRequest,
    stopArrivals: List<StopArrival>,
    tappedDeparture: ScheduledStopDeparture?,
): QuickOneShotAlertRequest {
    val liveArrivalsForLine = stopArrivals
        .filter { it.lineCode.equals(request.lineCode, ignoreCase = true) }
        .ifEmpty { request.lineArrivals }
    return QuickOneShotAlertRequest(
        stop = request.stop,
        lineCode = request.lineCode,
        headsign = tappedDeparture?.headsign?.takeIf { it.isNotBlank() } ?: request.headsign,
        lineArrivals = liveArrivalsForLine,
        preselectedArrivalEpochSeconds = tappedDeparture?.epochSeconds,
        preselectedArrivalClockLabel = tappedDeparture?.clockTime,
    )
}

@Composable
private fun TimetableEmptyStateCard(
    title: String,
    body: String,
    actionLabel: String?,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    applyNavBarPadding: Boolean = true,
    onAction: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val actionRim = remember(accent) {
        liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.56f,
            midAccentAlpha = 0.44f,
            bottomAccentAlpha = 0.52f,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (applyNavBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(GlassRowFill, RoundedCornerShape(22.dp))
                            .border(1.dp, GlassRowBorder, RoundedCornerShape(22.dp))
                    } else {
                        Modifier
                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(22.dp))
                            .background(LiquidGlassBrushes.CardTopSheenBrush, RoundedCornerShape(22.dp))
                            .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(22.dp))
                    },
                )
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
                        .clip(RoundedCornerShape(999.dp))
                        .glassInteractive(actionInt, onClick = onAction)
                        .liquidGlassSpecularPress(actionInt, tint = accent)
                        .testTag("timetable_empty_action_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.18f),
                    border = if (isExpressive) {
                        BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                    } else {
                        BorderStroke(1.dp, actionRim)
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                            .padding(horizontal = 18.dp),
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
