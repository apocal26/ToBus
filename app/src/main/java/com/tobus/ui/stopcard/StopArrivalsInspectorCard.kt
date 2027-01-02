package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.haversineMeters
import com.tobus.core.ServiceArea
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.core.isTurinMetroLine
import com.tobus.core.GttIdentifiers
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.map.maplibre.LocalDrawnDetours
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.data.model.servicealerts.stopNotices
import com.tobus.ui.state.UserLocationState
import com.tobus.ui.theme.ToBusThemeTokens

/** The line on screen first, then the others of the stop, once each: the metro has more than one code. */
internal fun timetableLinesForEmptyStop(trackedLine: String, stopLines: List<String>): List<String> =
    (listOf(trackedLine) + stopLines)
        .map { it.trim().uppercase() }
        .filter { it.isNotEmpty() }
        .distinctBy { if (isTurinMetroLine(it)) GttIdentifiers.LINE_CODE_METRO else it }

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
    userLocation: UserLocationState? = null,
    modifier: Modifier = Modifier,
) {
    val values = rememberStopArrivalsCardValues(
        stop = stop,
        terminusName = terminusName,
        selectedLine = selectedLine,
        arrivals = arrivals,
        nowMillis = nowMillis,
        colorByDirection = colorByDirection,
        routeColorPalette = routeColorPalette,
        isStopOnTrackedLine = isStopOnTrackedLine,
    )
    val badgeAccent = values.badgeAccent
    val onBadgeAccent = values.onBadgeAccent
    val context = LocalContext.current
    val view = LocalView.current
    val clockFormat = values.clockFormat
    val displayStopName = values.displayStopName
    val shortTerminus = values.shortTerminus
    val canOpenInMaps = values.canOpenInMaps
    val hasImminentArrival = values.hasImminentArrival
    val isMetroStop = values.isMetroStop
    val groupedLines = values.groupedLines
    val isServedBothWays = values.isServedBothWays

    val headerTouchState = rememberStopHeaderTouchState(
        isFavorite = isFavorite,
        playHeaderButtonHaptics = playHeaderButtonHaptics,
        onToggleFavorite = onToggleFavorite,
        onRefresh = onRefresh,
        onClose = onClose,
    )

    val stopCardContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier.stopHeaderExpandedTouchTargets(headerTouchState, view),
        ) {
            Column(
                modifier = Modifier.padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                StopArrivalsCardHeader(
                    stopKey = stop.stopId,
                    displayStopName = displayStopName,
                    displayCode = stop.displayCode,
                    metersAway = remember(stop.stopId, userLocation) { metersFromUser(userLocation, stop.lat, stop.lon) },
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
                    expandedTouchTargets = headerTouchState.targets,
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
            val detourNotices = remember(detoursHere, serviceAlerts, olderAlerts) {
                val ids = detoursHere.mapTo(HashSet()) { it.noticeId }
                (serviceAlerts + olderAlerts).filter { it.id in ids }.distinctBy { it.id }
            }
            DetourStopNote(
                at = detoursHere,
                notices = detourNotices,
                isShortWindow = maxScrollHeight < 200.dp,
                playHaptics = playHeaderButtonHaptics,
                modifier = Modifier.padding(start = 15.dp, end = 15.dp, bottom = 8.dp),
            )
            // The notices take their room from the list, so the card never outgrows the screen
            val noticeRoom = (if (noticesHere.isEmpty()) 0.dp else 96.dp) + 64.dp * detoursHere.distinctBy { it.kind }.size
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
                    "loading" -> StopArrivalsLoadingBody()

                    "empty" -> StopArrivalsEmptyBody(
                        stopId = stop.stopId,
                        selectedLine = selectedLine,
                        shortTerminus = shortTerminus,
                        badgeAccent = badgeAccent,
                        bodyMaxHeight = bodyMaxHeight,
                        isMetroStop = isMetroStop,
                        isStopOnTrackedLine = isStopOnTrackedLine,
                        areFeedsUnreachable = areFeedsUnreachable,
                        stopLines = stopLines,
                        playHeaderButtonHaptics = playHeaderButtonHaptics,
                        onOpenLineTimetableClick = onOpenLineTimetableClick,
                    )

                    else -> StopArrivalsListBody(
                        stop = stop,
                        selectedLine = selectedLine,
                        shortTerminus = shortTerminus,
                        groupedLines = groupedLines,
                        serviceAlerts = serviceAlerts,
                        badgeAccent = badgeAccent,
                        onBadgeAccent = onBadgeAccent,
                        bodyMaxHeight = bodyMaxHeight,
                        nowMillis = nowMillis,
                        clockFormat = clockFormat,
                        oneShotRules = oneShotRules,
                        activeLiveRuleIds = activeLiveRuleIds,
                        isBodyReducedMotion = isBodyReducedMotion,
                        highlightQuickAlertBell = highlightQuickAlertBell,
                        playHeaderButtonHaptics = playHeaderButtonHaptics,
                        onQuickAlertLineClick = onQuickAlertLineClick,
                        onOpenLineTimetableClick = onOpenLineTimetableClick,
                        onArrivalTap = onArrivalTap,
                    )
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

/**
 * As the crow flies, never a walking time: the streets are not known here. Nothing from outside GTT's area, where it is "795 km", nor
 * from a position worse than the distances it would tell apart.
 */
internal fun metersFromUser(user: UserLocationState?, lat: Double, lon: Double): Int? {
    if (user == null || user.accuracyMeters > 100f || !ServiceArea.contains(user.lat, user.lon)) return null
    val meters = haversineMeters(user.lat, user.lon, lat, lon)
    return if (meters < 1000) (meters / 10).toInt() * 10 else meters.toInt()
}
