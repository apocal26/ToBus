package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.boardRows
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.EmptyStopShelter
import com.tobus.ui.illustration.InteractiveStopSignBadge
import com.tobus.ui.map.maplibre.LocalDrawnDetours
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.ui.servicealerts.stopNotices
import com.tobus.ui.servicealerts.timetableNotices
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.launch

/**
 * Destination in the header, only where a single line calls: at Porta Palazzo "→ Hermada Cap" was the one of the 3 above
 * the rows of four lines, each with its own (31/12/2026).
 */
internal fun headerTerminus(terminus: String?, stopLines: List<String>, arrivals: List<StopArrival>): String? =
    terminus.takeIf { timetableLinesForEmptyStop("", stopLines + arrivals.map { it.lineCode }).size <= 1 }

/** The line on screen first, then the others of the stop, once each: the metro has more than one code. */
internal fun timetableLinesForEmptyStop(trackedLine: String, stopLines: List<String>): List<String> =
    (listOf(trackedLine) + stopLines)
        .map { it.trim().uppercase() }
        .filter { it.isNotEmpty() }
        .distinctBy { if (isTurinMetroLine(it)) GtfsRtProtobufParser.LINE_CODE_METRO else it }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectedStopArrivalsCard(
    stop: TransitStop,
    terminusName: String?,
    selectedLine: String,
    arrivals: List<StopArrival>,
    isLoading: Boolean,
    isFavorite: Boolean,
    isLightBasemap: Boolean,
    nowMillis: Long,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    maxScrollHeight: Dp = 246.dp,
    oneShotRules: List<StopArrivalAlertRule> = emptyList(),
    activeLiveRuleIds: Set<String> = emptySet(),
    onQuickAlertLineClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit = { _, _, _ -> },
    onOpenLineTimetableClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit = { _, _, _ -> },
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onArrivalTap: (StopArrival, Int) -> Unit,
    onClose: () -> Unit,
    drawContainerSurface: Boolean = true,
    animateBodySize: Boolean = true,
    highlightQuickAlertBell: Boolean = false,
    playHeaderButtonHaptics: Boolean = true,
    isStopOnTrackedLine: Boolean = true,
    /** Every line that calls here: with no departure to show, their timetables are the only useful answer. */
    stopLines: List<String> = emptyList(),
    /** Live feeds not answering: an empty list then means "could not read", not "no departures". */
    areFeedsUnreachable: Boolean = false,
    serviceAlerts: List<ServiceAlertInfo> = emptyList(),
    /** Open for more than two weeks: used only for notices about this stop, see [stopNotices]. */
    olderAlerts: List<ServiceAlertInfo> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val isAltDir = colorByDirection && stop.directionId == 1
    val badgeAccent = if (isAltDir) {
        Color(routeColorPalette.secondaryArgb)
    } else {
        Color(routeColorPalette.primaryArgb)
    }
    val onBadgeAccent = if (isAltDir) {
        Color(routeColorPalette.onSecondaryArgb)
    } else {
        Color(routeColorPalette.onPrimaryArgb)
    }
    val context = LocalContext.current
    val view = LocalView.current
    val clockFormat = remember {
        SimpleDateFormat("HH:mm", Locale.ITALY).apply {
            timeZone = TimeZone.getTimeZone("Europe/Rome")
        }
    }
    val displayStopName = remember(stop.name) { shortTurinPlaceName(stop.name) }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val canOpenInMaps = remember(stop.lat, stop.lon) { hasValidStopCoordinates(stop.lat, stop.lon) }
    val hasImminentArrival = remember(arrivals, nowMillis) {
        arrivals.any { it.isRealtime && it.minutesUntil(nowMillis) <= 2 }
    }
    val isMetroStop = remember(stop.name, stop.displayCode, selectedLine, isStopOnTrackedLine, arrivals) {
        stop.name.trim().startsWith("METRO", ignoreCase = true) ||
            stop.displayCode.trim().toIntOrNull() in 8200..8299 ||
            (isStopOnTrackedLine && isTurinMetroLine(selectedLine)) ||
            arrivals.any { isTurinMetroLine(it.lineCode) }
    }

    // Group arrivals cleanly by board row (tracked line first, then by earliest arrival)
    val groupedLines = remember(arrivals, selectedLine) {
        boardRows(arrivals)
            .map { (line, list) -> line to list.take(4) }
            .sortedWith(
                compareByDescending<Pair<String, List<StopArrival>>> {
                    it.first.equals(selectedLine, ignoreCase = true)
                }.thenBy { it.second.firstOrNull()?.arrivalEpochSeconds ?: Long.MAX_VALUE },
            )
    }

    // The line has two rows, one per destination: a single one in the header would follow the next vehicle and change by
    // itself (every metro station)
    val isServedBothWays = remember(groupedLines, selectedLine) {
        val lines = groupedLines.map { it.first }
        val headerLine = lines.firstOrNull { it.equals(selectedLine, ignoreCase = true) } ?: lines.distinct().singleOrNull()
        lines.count { it == headerLine } > 1
    }

    val headerTouchTargets = remember { StopHeaderExpandedTouchTargets() }
    val latestOnToggleFavorite by rememberUpdatedState(onToggleFavorite)
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestOnClose by rememberUpdatedState(onClose)
    val latestPlayHaptics by rememberUpdatedState(playHeaderButtonHaptics)
    val latestIsFavorite by rememberUpdatedState(isFavorite)
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val touchSlopPx = LocalViewConfiguration.current.touchSlop

    val stopCardContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .onGloballyPositioned { coords ->
                    headerTouchTargets.containerOrigin = coords.boundsInRoot().topLeft
                }
                .pointerInput(density, isRtl, touchSlopPx) {
                    val outerSidePx = with(density) { 6.dp.toPx() }
                    val innerSidePx = with(density) { 1.dp.toPx() }
                    val verticalPadPx = with(density) { 10.dp.toPx() }
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val down = event.changes.firstOrNull {
                                it.changedToDownIgnoreConsumed() && !it.isConsumed
                            } ?: continue
                            val rootDown = headerTouchTargets.containerOrigin + down.position
                            val targetId = headerTouchTargets.hitTestExpandedMargin(
                                rootPos = rootDown,
                                outerSidePx = outerSidePx,
                                innerSidePx = innerSidePx,
                                verticalPadPx = verticalPadPx,
                                isRtl = isRtl,
                            ) ?: continue
                            val pointerId = down.id
                            val startPos = down.position
                            var cancelled = false
                            while (true) {
                                val nextEvent = awaitPointerEvent(PointerEventPass.Initial)
                                val change = nextEvent.changes.firstOrNull { it.id == pointerId }
                                if (change == null) {
                                    cancelled = true
                                    break
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    if (!cancelled && !change.isConsumed) {
                                        val rootUp = headerTouchTargets.containerOrigin + change.position
                                        val upTarget = headerTouchTargets.hitTestExpandedMargin(
                                            rootPos = rootUp,
                                            outerSidePx = outerSidePx,
                                            innerSidePx = innerSidePx,
                                            verticalPadPx = verticalPadPx,
                                            isRtl = isRtl,
                                        )
                                        if (upTarget == targetId) {
                                            change.consume()
                                            when (targetId) {
                                                StopHeaderTouchTargetId.FAVORITE -> {
                                                    if (latestPlayHaptics) {
                                                        performLightHaptic(
                                                            view,
                                                            if (latestIsFavorite) LightHapticKind.TOGGLE_OFF else LightHapticKind.FAVORITE_ADD,
                                                        )
                                                    }
                                                    latestOnToggleFavorite()
                                                }
                                                StopHeaderTouchTargetId.REFRESH -> {
                                                    if (latestPlayHaptics) {
                                                        performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                                    }
                                                    latestOnRefresh()
                                                }
                                                StopHeaderTouchTargetId.CLOSE -> {
                                                    if (latestPlayHaptics) {
                                                        performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                                    }
                                                    latestOnClose()
                                                }
                                            }
                                        }
                                    }
                                    break
                                }
                                if (change.isConsumed || (change.position - startPos).getDistance() > touchSlopPx) {
                                    cancelled = true
                                }
                            }
                        }
                    }
                },
        ) {
            Column(
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                StopArrivalsCardHeader(
                    stopKey = stop.stopId,
                    displayStopName = displayStopName,
                    displayCode = stop.displayCode,
                    shortTerminus = remember(shortTerminus, stopLines, arrivals) { headerTerminus(shortTerminus, stopLines, arrivals) },
                    isServedBothWays = isServedBothWays,
                    badgeAccent = badgeAccent,
                    favoriteAccent = if (ToBusThemeTokens.isExpressive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        Color(routeColorPalette.primaryArgb)
                    },
                    isFavorite = isFavorite,
                    isLoading = isLoading,
                    hasImminentArrival = hasImminentArrival,
                    isMetro = isMetroStop,
                    canOpenInMaps = canOpenInMaps,
                    onOpenInMaps = {
                        if (playHeaderButtonHaptics) {
                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                        }
                        openStopInGoogleMaps(context, stop, displayStopName)
                    },
                    onToggleFavorite = onToggleFavorite,
                    onRefresh = onRefresh,
                    onClose = onClose,
                    playHeaderButtonHaptics = playHeaderButtonHaptics,
                    expandedTouchTargets = headerTouchTargets,
                )
            val noticesHere = remember(serviceAlerts, olderAlerts, stop.displayCode, nowMillis / 60_000L) {
                stopNotices(serviceAlerts, olderAlerts, stop.displayCode, nowMillis)
            }
            TimetableServiceNotice(
                notices = noticesHere,
                nowSec = nowMillis / 1000L,
                isShortWindow = maxScrollHeight < 200.dp,
                modifier = Modifier.padding(start = 15.dp, end = 15.dp, bottom = 8.dp),
                showsFirstWords = true,
            )
            val drawnDetours = LocalDrawnDetours.current
            val detoursHere = remember(drawnDetours, stop.displayCode) { DrawnDetours.at(stop.displayCode, drawnDetours) }
            DetourStopNote(detoursHere, Modifier.padding(start = 15.dp, end = 15.dp, bottom = 8.dp))
            // The notices take their room from the list, so the card never outgrows the screen
            val noticeRoom = (if (noticesHere.isEmpty()) 0.dp else 96.dp) + (if (detoursHere.isEmpty()) 0.dp else 64.dp)
            val bodyMaxHeight = if (noticeRoom == 0.dp) maxScrollHeight else (maxScrollHeight - noticeRoom).coerceAtLeast(96.dp)
            // Grouped arrivals content (one crisp card per line with time + minutes + Live/Stimato)
            val stopContentState = when {
                isLoading && groupedLines.isEmpty() -> "loading"
                groupedLines.isEmpty() -> "empty"
                else -> "list"
            }
            val isBodyReducedMotion = LocalToBusReducedMotion.current
            AnimatedContent(
                targetState = stopContentState,
                modifier = Modifier.padding(start = 15.dp, end = 10.dp),
                transitionSpec = {
                    if (isBodyReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(180, easing = FastOutSlowInEasing))
                            .togetherWith(fadeOut(tween(110)))
                            .using(
                                if (animateBodySize) {
                                    SizeTransform(clip = true) { _, _ ->
                                        tween(durationMillis = 210, easing = FastOutSlowInEasing)
                                    }
                                } else {
                                    SizeTransform(clip = false) { _, _ -> snap() }
                                },
                            )
                    }
                },
                label = "stop_arrivals_body_transition",
            ) { bodyState ->
                when (bodyState) {
                    "loading" -> {
                        if (ToBusThemeTokens.isExpressive) {
                            Box(modifier = Modifier.padding(end = 5.dp)) {
                                ExpressiveLoadingCard(
                                    message = tr("Caricamento arrivi…", "Loading arrivals…"),
                                )
                            }
                        } else {
                            val shimmerBrush = rememberGlassShimmerBrush()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                repeat(2) { rowIdx ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(14.dp))
                                            .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(34.dp)
                                                    .height(22.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                brush = shimmerBrush,
                                            )
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(if (rowIdx == 0) 136.dp else 108.dp)
                                                    .height(14.dp),
                                                shape = RoundedCornerShape(7.dp),
                                                brush = shimmerBrush,
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(64.dp)
                                                    .height(28.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                brush = shimmerBrush,
                                            )
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(58.dp)
                                                    .height(28.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                brush = shimmerBrush,
                                            )
                                            if (rowIdx == 0) {
                                                GlassShimmerBox(
                                                    modifier = Modifier
                                                        .width(54.dp)
                                                        .height(28.dp),
                                                    shape = RoundedCornerShape(10.dp),
                                                    brush = shimmerBrush,
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = tr("Caricamento arrivi…", "Loading arrivals…"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSubtitle,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    "empty" -> {
                        val isExpressiveEmpty = ToBusThemeTokens.isExpressive
                        val isDarkEmpty = ToBusThemeTokens.isDarkSurface
                        val cs = MaterialTheme.colorScheme
                        val emptyShape = RoundedCornerShape(if (isExpressiveEmpty) 22.dp else 14.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 5.dp)
                                .then(
                                    if (isExpressiveEmpty) {
                                        Modifier
                                            .background(
                                                color = if (isDarkEmpty) cs.surfaceContainerHigh else cs.surfaceContainerLow,
                                                shape = emptyShape,
                                            )
                                            .border(
                                                width = 0.85.dp,
                                                color = cs.outlineVariant.copy(alpha = if (isDarkEmpty) 0.36f else 0.40f),
                                                shape = emptyShape,
                                            )
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyShape)
                                            .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyShape)
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                // Not at metro stations, nor where it would push the timetables off a short card
                                if (!isMetroStop && bodyMaxHeight >= 200.dp) EmptyStopShelter(isLit = !areFeedsUnreachable)
                                Text(
                                    text = if (areFeedsUnreachable) {
                                        // Real case: offline without the GTT timetable downloaded yet, the card said
                                        // "no upcoming arrivals" with a run due in 3 minutes.
                                        tr(
                                            "Dati in tempo reale non raggiungibili: potrebbero esserci passaggi non mostrati.",
                                            "Live data unavailable: some departures may not be shown.",
                                        )
                                    } else {
                                        tr(
                                            "Nessun passaggio imminente rilevato per questa fermata.",
                                            "No upcoming arrivals found for this stop.",
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSubtitle,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            val fallbackLine = when {
                                isMetroStop -> GtfsRtProtobufParser.LINE_CODE_METRO
                                isStopOnTrackedLine -> selectedLine.trim().uppercase()
                                else -> ""
                            }
                            val timetableLines = remember(fallbackLine, stopLines) {
                                timetableLinesForEmptyStop(fallbackLine, stopLines)
                            }
                            if (timetableLines.size > 1) {
                                // Real case: stop 1142 at night, away from the drawn path of the 38, gave no way to
                                // know when the first bus would come
                                Text(
                                    text = tr("Orari programmati", "Scheduled timetables"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                )
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = bodyMaxHeight)
                                        .verticalScroll(rememberScrollState())
                                        .testTag("empty_stop_timetable_lines"),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    timetableLines.forEach { line ->
                                        key(line) {
                                            StopLineTimetableEntryChip(
                                                lineCode = line,
                                                accent = badgeAccent,
                                                isTrackedLine = line == fallbackLine,
                                                playHaptics = playHeaderButtonHaptics,
                                                lineLabel = lineDisplayName(line),
                                                onClick = {
                                                    val headsign = shortTerminus.takeIf { line == fallbackLine }
                                                    onOpenLineTimetableClick(line, headsign, emptyList())
                                                },
                                            )
                                        }
                                    }
                                }
                            } else if (timetableLines.isNotEmpty()) {
                                val onlyLine = timetableLines.first()
                                val emptyTimetableInt = remember(stop.stopId, onlyLine) {
                                    MutableInteractionSource()
                                }
                                val btnShape = RoundedCornerShape(if (isExpressiveEmpty) 16.dp else 12.dp)
                                val emptyBtnRim = remember(badgeAccent) {
                                    liquidGlassTintedRimBrush(
                                        accent = badgeAccent,
                                        topWhiteAlpha = 0.56f,
                                        midAccentAlpha = 0.30f,
                                        bottomAccentAlpha = 0.48f,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .glassInteractive(
                                            emptyTimetableInt,
                                            hapticKind = if (playHeaderButtonHaptics) LightHapticKind.SELECT_BUS else null,
                                        ) {
                                            onOpenLineTimetableClick(onlyLine, shortTerminus.takeIf { onlyLine == fallbackLine }, emptyList())
                                        }
                                        .then(
                                            if (isExpressiveEmpty) {
                                                Modifier.background(cs.primaryContainer, btnShape)
                                            } else {
                                                Modifier
                                                    .clip(btnShape)
                                                    .background(badgeAccent.copy(alpha = 0.16f), btnShape)
                                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, btnShape)
                                                    .liquidGlassSpecularPress(emptyTimetableInt, tint = badgeAccent)
                                                    .border(1.dp, emptyBtnRim, btnShape)
                                            },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                        .testTag("empty_stop_open_timetable_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = ToBusIcons.Schedule,
                                        contentDescription = null,
                                        tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = tr(
                                            "Orari programmati · Linea ${lineDisplayName(onlyLine)}",
                                            "Scheduled timetable · Line ${lineDisplayName(onlyLine)}",
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isExpressiveEmpty) cs.onPrimaryContainer else TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        val scrollState = rememberScrollState()
                        val scrollScope = rememberCoroutineScope()
                        LaunchedEffect(stop.displayCode) {
                            scrollState.scrollTo(0)
                        }
                        val canScrollDown by remember(scrollState) {
                            derivedStateOf { scrollState.canScrollForward }
                        }
                        val canScrollUp by remember(scrollState) {
                            derivedStateOf { scrollState.canScrollBackward }
                        }

                        val isExpressiveScroll = ToBusThemeTokens.isExpressive
                        val scrollTrackColor = if (isExpressiveScroll) {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        } else {
                            Color.White.copy(alpha = 0.10f)
                        }
                        val scrollThumbColor = if (isExpressiveScroll) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                        } else {
                            badgeAccent.copy(alpha = 0.72f)
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = bodyMaxHeight)
                                .drawWithContent {
                                    drawContent()
                                    val maxScroll = scrollState.maxValue
                                    if (maxScroll > 0 && size.height > 24f) {
                                        val barWidth = 2.75.dp.toPx()
                                        val vPad = 6.dp.toPx()
                                        val trackHeight = (size.height - vPad * 2f).coerceAtLeast(16f)
                                        val totalContentHeight = size.height + maxScroll.toFloat()
                                        val thumbFraction = (size.height / totalContentHeight).coerceIn(0.18f, 0.82f)
                                        val thumbHeight = (trackHeight * thumbFraction)
                                            .coerceAtLeast(24.dp.toPx())
                                            .coerceAtMost(trackHeight)
                                        val progress = (scrollState.value.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f)
                                        val thumbY = vPad + (trackHeight - thumbHeight) * progress
                                        val barX = size.width - barWidth
                                        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                                        drawRoundRect(
                                            color = scrollTrackColor,
                                            topLeft = Offset(barX, vPad),
                                            size = Size(barWidth, trackHeight),
                                            cornerRadius = radius,
                                        )
                                        drawRoundRect(
                                            color = scrollThumbColor,
                                            topLeft = Offset(barX, thumbY),
                                            size = Size(barWidth, thumbHeight),
                                            cornerRadius = radius,
                                        )
                                    }
                                },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithCache {
                                        val topFadePx = 18.dp.toPx().coerceAtMost(size.height * 0.25f)
                                        val bottomFadePx = 38.dp.toPx().coerceAtMost(size.height * 0.35f)
                                        val topFadeBrush = if (topFadePx > 0f) {
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black),
                                                startY = 0f,
                                                endY = topFadePx,
                                            )
                                        } else {
                                            null
                                        }
                                        val bottomFadeBrush = if (bottomFadePx > 0f) {
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Black, Color.Transparent),
                                                startY = size.height - bottomFadePx,
                                                endY = size.height,
                                            )
                                        } else {
                                            null
                                        }
                                        onDrawWithContent {
                                            drawContent()
                                            if (canScrollUp && topFadeBrush != null) {
                                                drawRect(
                                                    brush = topFadeBrush,
                                                    topLeft = Offset.Zero,
                                                    size = Size(size.width, topFadePx),
                                                    blendMode = BlendMode.DstIn,
                                                )
                                            }
                                            if (canScrollDown && bottomFadeBrush != null) {
                                                drawRect(
                                                    brush = bottomFadeBrush,
                                                    topLeft = Offset(0f, size.height - bottomFadePx),
                                                    size = Size(size.width, bottomFadePx),
                                                    blendMode = BlendMode.DstIn,
                                                )
                                            }
                                        }
                                    }
                                    .verticalScroll(scrollState)
                                    .padding(
                                        end = 6.dp,
                                        bottom = when {
                                            canScrollDown -> 36.dp
                                            groupedLines.size >= 2 -> 22.dp
                                            else -> 0.dp
                                        },
                                    ),
                                verticalArrangement = Arrangement.spacedBy(if (isExpressiveScroll) 6.dp else 8.dp),
                            ) {
                                groupedLines.forEachIndexed { lineIdx, (lineCode, lineArrivals) ->
                                    // A line has two rows where it calls both ways
                                    key(lineCode, groupedLines.take(lineIdx).count { it.first == lineCode }) {
                                        val notice = remember(serviceAlerts, lineCode, nowMillis / 60_000L) {
                                            timetableNotices(serviceAlerts, lineCode, dayOffset = 0, nowMillis).firstOrNull()
                                        }
                                        StopArrivalLineCard(
                                            notice = notice,
                                            stop = stop,
                                            lineCode = lineCode,
                                            lineArrivals = lineArrivals,
                                            selectedLine = selectedLine,
                                            shortTerminus = shortTerminus,
                                            badgeAccent = badgeAccent,
                                            onBadgeAccent = onBadgeAccent,
                                            nowMillis = nowMillis,
                                            clockFormat = clockFormat,
                                            oneShotRules = oneShotRules,
                                            activeLiveRuleIds = activeLiveRuleIds,
                                            onQuickAlertLineClick = onQuickAlertLineClick,
                                            onOpenTimetableClick = onOpenLineTimetableClick,
                                            onArrivalTap = onArrivalTap,
                                            indexInList = lineIdx,
                                            totalLineCount = groupedLines.size,
                                            highlightQuickAlertBell = highlightQuickAlertBell,
                                            playHaptics = playHeaderButtonHaptics,
                                        )
                                    }
                                }
                            }

                            // Minimal floating frosted chevron micro-pill (zero text; auto-hides at bottom)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = canScrollDown,
                                enter = if (isBodyReducedMotion) EnterTransition.None else fadeIn(tween(180)),
                                exit = if (isBodyReducedMotion) ExitTransition.None else fadeOut(tween(150)),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                val isReducedMotion = LocalToBusReducedMotion.current
                                val lifecycleOwner = LocalLifecycleOwner.current
                                var isLifecycleResumed by remember(lifecycleOwner) {
                                    mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                                }
                                DisposableEffect(lifecycleOwner) {
                                    val observer = LifecycleEventObserver { _, _ ->
                                        isLifecycleResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                                    }
                                    lifecycleOwner.lifecycle.addObserver(observer)
                                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                                }
                                val chevronBob = remember { Animatable(0f) }
                                LaunchedEffect(canScrollDown, isReducedMotion, isLifecycleResumed) {
                                    if (!canScrollDown || isReducedMotion || !isLifecycleResumed) {
                                        chevronBob.snapTo(0f)
                                        return@LaunchedEffect
                                    }
                                    repeat(2) {
                                        chevronBob.animateTo(2.4f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
                                        chevronBob.animateTo(0f, tween(durationMillis = 420, easing = FastOutSlowInEasing))
                                    }
                                    chevronBob.snapTo(0f)
                                }
                                val scrollMoreInteraction = remember { MutableInteractionSource() }
                                val view = LocalView.current
                                Box(
                                    modifier = Modifier
                                        .size(width = 56.dp, height = 48.dp)
                                        .clickable(
                                            interactionSource = scrollMoreInteraction,
                                            indication = null,
                                        ) {
                                            performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                                            scrollScope.launch {
                                                val nextTarget = (scrollState.value + 240)
                                                    .coerceAtMost(scrollState.maxValue)
                                                scrollState.animateScrollTo(nextTarget)
                                            }
                                        }
                                        .testTag("stop_arrivals_scroll_more_hint"),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    val chevronAccent = if (isExpressiveScroll) MaterialTheme.colorScheme.primary else badgeAccent
                                    val chevronRim = remember(chevronAccent) {
                                        liquidGlassTintedRimBrush(
                                            accent = chevronAccent,
                                            topWhiteAlpha = 0.54f,
                                            midAccentAlpha = 0.30f,
                                            bottomAccentAlpha = 0.50f,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(width = 32.dp, height = 17.dp)
                                            .background(
                                                color = if (isExpressiveScroll) MaterialTheme.colorScheme.primaryContainer else Color(0xDC141A26),
                                                shape = CircleShape,
                                            )
                                            .then(
                                                if (isExpressiveScroll) {
                                                    Modifier
                                                } else {
                                                    Modifier
                                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                                                        .border(1.dp, chevronRim, CircleShape)
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = stringResource(R.string.cd_scroll_more_lines),
                                            tint = if (isExpressiveScroll) MaterialTheme.colorScheme.onPrimaryContainer else chevronAccent,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .graphicsLayer {
                                                    translationY = chevronBob.value.dp.toPx()
                                                },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    if (drawContainerSurface) {
        LiquidGlassOverlaySurface(
            isLightBasemap = isLightBasemap,
            accentTint = badgeAccent,
            shape = RoundedCornerShape(24.dp),
            modifier = modifier.testTag("selected_stop_card"),
        ) {
            stopCardContent()
        }
    } else {
        Box(modifier = modifier.testTag("selected_stop_card")) {
            stopCardContent()
        }
    }
}

@Composable
private fun StopArrivalsCardHeader(
    stopKey: String,
    displayStopName: String,
    displayCode: String,
    shortTerminus: String?,
    isServedBothWays: Boolean,
    badgeAccent: Color,
    favoriteAccent: Color,
    isFavorite: Boolean,
    isLoading: Boolean,
    hasImminentArrival: Boolean,
    isMetro: Boolean,
    canOpenInMaps: Boolean,
    onOpenInMaps: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    playHeaderButtonHaptics: Boolean = true,
    expandedTouchTargets: StopHeaderExpandedTouchTargets? = null,
) {
    val headerDragModifier = LocalDynamicIslandHeaderDragModifier.current
    val isReducedMotion = LocalToBusReducedMotion.current
    var prevFavorite by remember(displayCode) { mutableStateOf(isFavorite) }
    val favIconBounceScale = remember(displayCode) { Animatable(1f) }
    LaunchedEffect(displayCode, isFavorite, isReducedMotion) {
        if (!prevFavorite && isFavorite && !isReducedMotion) {
            try {
                favIconBounceScale.snapTo(1f)
                favIconBounceScale.animateTo(
                    targetValue = 1.26f,
                    animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                )
                favIconBounceScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 540f),
                )
            } finally {
                favIconBounceScale.snapTo(1f)
            }
        } else if (!isFavorite) {
            favIconBounceScale.snapTo(1f)
        }
        prevFavorite = isFavorite
    }

    val isExpressiveHeader = ToBusThemeTokens.isExpressive
    val headerColorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(headerDragModifier)
            .padding(
                start = 15.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = if (isExpressiveHeader) 14.dp else 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InteractiveStopSignBadge(
            badgeAccent = badgeAccent,
            isFavorite = isFavorite,
            isLoading = isLoading,
            hasImminentArrival = hasImminentArrival,
            stopKey = stopKey,
            isMetro = isMetro,
            modifier = Modifier.testTag("selected_stop_icon_badge"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 8.dp else 7.dp),
        ) {
            // Line 1: Stop name (up to 2 lines for long Turin stop names) + compact utility actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayStopName,
                    style = MaterialTheme.typography.titleMedium.copy(lineHeight = 19.sp),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("selected_stop_title"),
                )
                Spacer(modifier = Modifier.width(6.dp))
                val actionHeight = 28.dp
                val actionDiscSize = 28.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 4.dp else 2.dp),
                ) {
                    StopHeaderGhostActionButton(
                        icon = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
                        contentDescription = if (isFavorite) {
                            tr("Rimuovi fermata dai preferiti", "Remove stop from favorites")
                        } else {
                            tr("Salva fermata nei preferiti", "Save stop to favorites")
                        },
                        tint = if (isFavorite) favoriteAccent else TextSubtitle.copy(alpha = 0.78f),
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        activeHaloColor = if (isFavorite) favoriteAccent else Color.Unspecified,
                        iconScaleProvider = { favIconBounceScale.value },
                        hapticKind = if (!playHeaderButtonHaptics) {
                            null
                        } else if (isFavorite) {
                            LightHapticKind.TOGGLE_OFF
                        } else {
                            LightHapticKind.FAVORITE_ADD
                        },
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.favoriteRect = coords.boundsInRoot()
                            }
                            .testTag("favorite_stop_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = tr("Aggiorna arrivi", "Refresh arrivals"),
                        tint = if (isLoading) {
                            if (isExpressiveHeader) headerColorScheme.primary else badgeAccent
                        } else {
                            TextSubtitle.copy(alpha = 0.78f)
                        },
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        spinning = isLoading,
                        hapticKind = if (playHeaderButtonHaptics) LightHapticKind.TAP_SOFT else null,
                        onClick = onRefresh,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.refreshRect = coords.boundsInRoot()
                            }
                            .testTag("refresh_stop_arrivals_button"),
                    )
                    if (!LocalClosesFromHandle.current) {
                        StopHeaderGhostActionButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = TextSubtitle.copy(alpha = 0.88f),
                            iconSize = 15.dp,
                            buttonWidth = 34.dp,
                            buttonHeight = actionHeight,
                            discSize = actionDiscSize,
                            showSubtleBackdrop = true,
                            hapticKind = if (playHeaderButtonHaptics) LightHapticKind.SHEET_CLOSE else null,
                            onClick = onClose,
                            modifier = Modifier
                                .onGloballyPositioned { coords ->
                                    expandedTouchTargets?.closeRect = coords.boundsInRoot()
                                }
                                .testTag("close_stop_card_button"),
                        )
                    }
                }
            }

            // Line 2: Stop code + direction badge + compact inline Maps pill aligned cleanly on the same centerline
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("selected_stop_meta_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "#$displayCode",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                    maxLines = 1,
                    softWrap = false,
                )
                if (shortTerminus != null || isServedBothWays) {
                    DirectionColorBadge(
                        label = if (isServedBothWays) tr("2 direzioni", "2 directions") else shortTerminus.orEmpty(),
                        accent = badgeAccent,
                        prefix = if (isServedBothWays) null else "→",
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (canOpenInMaps) {
                    StopMapsPillButton(
                        onClick = onOpenInMaps,
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                expandedTouchTargets?.mapsRect = coords.boundsInRoot()
                            }
                            .testTag("open_stop_in_maps_button"),
                    )
                }
            }
        }
    }
}

@Composable
private fun StopMapsPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val isReducedMotion = LocalToBusReducedMotion.current
    val fill by animateColorAsState(
        targetValue = when {
            isExpressive && pressed -> colorScheme.primaryContainer
            isExpressive -> colorScheme.surfaceContainerHighest
            pressed -> Color(0x2CFFFFFF)
            else -> Color(0x16FFFFFF)
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> com.tobus.ui.expressive.expressiveDefaultEffects()
            else -> tween(durationMillis = 150)
        },
        label = "stop_maps_pill_fill",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isExpressive && pressed -> colorScheme.onPrimaryContainer
            isExpressive -> colorScheme.onSurfaceVariant
            else -> TextPrimary.copy(alpha = 0.86f)
        },
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> com.tobus.ui.expressive.expressiveDefaultEffects()
            else -> tween(durationMillis = 150)
        },
        label = "stop_maps_pill_tint",
    )
    val pillCorner by animateDpAsState(
        targetValue = if (isExpressive && pressed && !isReducedMotion) 8.dp else 12.dp,
        animationSpec = if (isExpressive && !isReducedMotion) {
            com.tobus.ui.expressive.expressiveFastSpatial()
        } else {
            snap()
        },
        label = "stop_maps_pill_corner",
    )
    val border = when {
        isExpressive && pressed -> colorScheme.primary.copy(alpha = 0.36f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.40f)
        pressed -> Color(0x48FFFFFF)
        else -> Color(0x28FFFFFF)
    }
    val pillShape = RoundedCornerShape(pillCorner)

    // Compact pill aligned cleanly to Line 2 height (24dp) without invisible vertical bloat
    Box(
        modifier = modifier
            .size(width = 36.dp, height = 24.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick)
            .then(
                if (isExpressive) {
                    Modifier
                        .background(fill, pillShape)
                        .border(0.75.dp, border, pillShape)
                } else {
                    Modifier
                        .clip(pillShape)
                        .background(fill, pillShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                        .liquidGlassSpecularPress(interactionSource)
                        .border(
                            width = 1.dp,
                            brush = if (pressed) {
                                LiquidGlassBrushes.SubtleCircleActiveRimBrush
                            } else {
                                LiquidGlassBrushes.SubtleCircleRimBrush
                            },
                            shape = pillShape,
                        )
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ToBusIcons.Directions,
            contentDescription = stringResource(R.string.cd_open_stop_in_maps),
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * Low-profile, visually calm header icon button with configurable hit-box dimensions around a 30dp visual disc.
 */
@Composable
internal fun StopHeaderGhostActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    buttonWidth: Dp = buttonSize,
    buttonHeight: Dp = buttonSize,
    discSize: Dp = 30.dp,
    showSubtleBackdrop: Boolean = false,
    activeHaloColor: Color = Color.Unspecified,
    forceCircleShape: Boolean = false,
    backdropFillOverride: Color = Color.Unspecified,
    backdropBorderOverride: Color = Color.Unspecified,
    spinning: Boolean = false,
    hapticKind: com.tobus.ui.glass.LightHapticKind? = com.tobus.ui.glass.LightHapticKind.TAP_SOFT,
    iconScaleProvider: () -> Float = { 1f },
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "stop_header_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "stop_header_spin_angle",
        )
    } else {
        null
    }

    val hasActiveHalo = activeHaloColor != Color.Unspecified
    val hasFillOverride = backdropFillOverride != Color.Unspecified
    val hasBorderOverride = backdropBorderOverride != Color.Unspecified
    val activeScaleState = animateFloatAsState(
        targetValue = if (hasActiveHalo && !isExpressive) 1.05f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> LiquidGlassMotion.silkyFast()
        },
        label = "stop_header_active_scale",
    )
    val discShape = if (isExpressive && !forceCircleShape) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed || hasActiveHalo) 9.dp else 15.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "stop_header_corner",
        )
        RoundedCornerShape(expressiveCorner)
    } else {
        CircleShape
    }
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "stop_header_tint",
    )
    val targetBackdropFill = when {
        hasFillOverride && pressed -> androidx.compose.ui.graphics.lerp(backdropFillOverride, tint, 0.18f)
        hasFillOverride -> backdropFillOverride
        isExpressive && pressed -> colorScheme.primaryContainer
        isExpressive && hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        isExpressive && showSubtleBackdrop -> colorScheme.surfaceContainerHighest
        pressed -> Color(0x28FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.18f)
        showSubtleBackdrop -> Color(0x16FFFFFF)
        else -> Color.Transparent
    }
    val backdropFill by animateColorAsState(
        targetValue = targetBackdropFill,
        animationSpec = if (isReducedMotion) {
            snap()
        } else if (isExpressive) {
            com.tobus.ui.expressive.expressiveDefaultEffects()
        } else {
            liquidGlassEffectsSpec(160)
        },
        label = "stop_header_backdrop",
    )
    val backdropBorder = when {
        hasBorderOverride && pressed -> backdropBorderOverride.copy(alpha = (backdropBorderOverride.alpha + 0.22f).coerceAtMost(1f))
        hasBorderOverride -> backdropBorderOverride
        isExpressive && pressed -> colorScheme.primary.copy(alpha = 0.34f)
        isExpressive && showSubtleBackdrop -> colorScheme.outlineVariant.copy(alpha = 0.38f)
        isExpressive -> Color.Transparent
        pressed -> Color(0x38FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.34f)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }
    val glassActiveHaloRim = remember(activeHaloColor) {
        if (activeHaloColor != Color.Unspecified) {
            liquidGlassTintedRimBrush(
                accent = activeHaloColor,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.32f,
                bottomAccentAlpha = 0.50f,
            )
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(width = buttonWidth, height = buttonHeight)
            .glassInteractive(
                interactionSource = interactionSource,
                hapticKind = hapticKind,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer {
                    val activeScale = activeScaleState.value
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .then(
                    if (isExpressive) {
                        Modifier
                            .background(backdropFill, discShape)
                            .then(
                                if (backdropBorder == Color.Transparent) Modifier else Modifier.border(0.85.dp, backdropBorder, discShape),
                            )
                    } else {
                        val showGlassChrome = pressed || hasActiveHalo || showSubtleBackdrop || hasFillOverride || hasBorderOverride
                        Modifier
                            .clip(discShape)
                            .background(backdropFill, discShape)
                            .then(
                                if (showGlassChrome) {
                                    Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, discShape)
                                } else {
                                    Modifier
                                },
                            )
                            .liquidGlassSpecularPress(
                                interactionSource = interactionSource,
                                tint = if (hasActiveHalo) activeHaloColor else Color.White,
                            )
                            .then(
                                when {
                                    hasBorderOverride ->
                                        Modifier.border(0.85.dp, backdropBorder, discShape)
                                    hasActiveHalo && glassActiveHaloRim != null ->
                                        Modifier.border(0.85.dp, glassActiveHaloRim, discShape)
                                    pressed ->
                                        Modifier.border(0.85.dp, LiquidGlassBrushes.SubtleCircleActiveRimBrush, discShape)
                                    showSubtleBackdrop ->
                                        Modifier.border(0.75.dp, LiquidGlassBrushes.SubtleCircleRimBrush, discShape)
                                    else -> Modifier
                                },
                            )
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        rotationZ = rotationState?.value ?: 0f
                        val scale = iconScaleProvider()
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}

private enum class StopHeaderTouchTargetId {
    FAVORITE,
    REFRESH,
    CLOSE,
}

private class StopHeaderExpandedTouchTargets {
    @Volatile var containerOrigin: Offset = Offset.Zero
    @Volatile var favoriteRect: Rect = Rect.Zero
    @Volatile var refreshRect: Rect = Rect.Zero
    @Volatile var closeRect: Rect = Rect.Zero
    @Volatile var mapsRect: Rect = Rect.Zero

    fun hitTestExpandedMargin(
        rootPos: Offset,
        outerSidePx: Float,
        innerSidePx: Float,
        verticalPadPx: Float,
        isRtl: Boolean,
    ): StopHeaderTouchTargetId? {
        // Let the buttons themselves handle taps inside their own compact inner bounds.
        if (favoriteRect.contains(rootPos) ||
            refreshRect.contains(rootPos) ||
            closeRect.contains(rootPos) ||
            mapsRect.contains(rootPos)
        ) {
            return null
        }
        val favExpanded = favoriteRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - if (isRtl) innerSidePx else outerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + if (isRtl) outerSidePx else innerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        val refreshExpanded = refreshRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - innerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + innerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        val closeExpanded = closeRect.takeIf { !it.isEmpty }?.let { r ->
            Rect(
                left = r.left - if (isRtl) outerSidePx else innerSidePx,
                top = r.top - verticalPadPx,
                right = r.right + if (isRtl) innerSidePx else outerSidePx,
                bottom = r.bottom + verticalPadPx,
            )
        }
        return when {
            closeExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.CLOSE
            refreshExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.REFRESH
            favExpanded?.contains(rootPos) == true -> StopHeaderTouchTargetId.FAVORITE
            else -> null
        }
    }
}
