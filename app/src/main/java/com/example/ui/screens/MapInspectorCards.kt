package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.ArrivalScheduleCalculator
import com.example.data.model.BusVehicle
import com.example.data.model.RouteColorPalette
import com.example.data.model.StopArrival
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.TimeWindow
import com.example.data.model.TransitStop
import com.example.data.model.VehicleFreshness
import com.example.data.model.VehicleHealthAssessment
import com.example.data.model.isGenericDirectionLabel
import com.example.data.model.isTurinTramLine
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.ui.glass.AccentIconBadge
import com.example.ui.glass.DirectionColorBadge
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.LiquidGlassOverlaySurface
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.glass.performLightHaptic
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AccentRed
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Floating Liquid Glass inspector cards shown when tapping a vehicle or stop on [MapScreen]:
 * - [SelectedBusInspectorCard]: vehicle telemetry, health warnings, delay, and source attribution.
 * - [SelectedStopArrivalsCard]: grouped stop arrivals with custom scrollbar, edge fade, and scroll chevron cue.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SelectedBusInspectorCard(
    bus: BusVehicle,
    isExternal: Boolean,
    isLightBasemap: Boolean,
    resolvedDirectionId: Int?,
    health: VehicleHealthAssessment,
    terminusName: String?,
    currentStopName: String?,
    nowMillis: Long,
    colorByDirection: Boolean,
    routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    onSwitchToLine: (() -> Unit)?,
    isFollowingBus: Boolean = true,
    onRecenterBus: (() -> Unit)? = null,
    onClose: () -> Unit,
    drawContainerSurface: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val freshness = bus.freshness(nowMillis)
    val freshnessColor = when {
        health.showBlockedWarningOnMap -> AccentRed
        health.isInDepot || health.isOffRoute -> AccentGold
        freshness == VehicleFreshness.LIVE -> AccentEmerald
        else -> AccentGold
    }
    val isItalian = com.example.data.model.AppLocale.isItalian()
    val warningText = remember(health, isItalian) { health.warningMessage() }
    val ageSeconds = bus.gpsAgeSeconds(nowMillis)
    val isAltDir = colorByDirection && resolvedDirectionId == 1
    val badgeAccent = when {
        isExternal -> AccentEmerald
        isAltDir -> Color(routeColorPalette.secondaryArgb)
        else -> Color(routeColorPalette.primaryArgb)
    }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val shortCurrentStop = remember(currentStopName) {
        currentStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
    val shortTerminusStop = remember(health.terminusStopName) {
        health.terminusStopName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }

    val stationarySeconds = remember(bus.stationarySinceMillis, nowMillis) {
        val since = bus.stationarySinceMillis ?: return@remember 0L
        ((nowMillis - since) / 1000L).coerceAtLeast(0L)
    }
    val isActuallyStationary = stationarySeconds >= 25L

    val delayBadge = remember(bus.delaySeconds, isItalian) {
        val d = bus.delaySeconds ?: return@remember null
        val mins = (abs(d) / 60).coerceAtLeast(1)
        when {
            abs(d) < 45 -> tr("In orario", "On time") to AccentEmerald
            d >= 180 -> tr("+$mins min ritardo", "+$mins min late") to AccentRed
            d > 0 -> tr("+$mins min ritardo", "+$mins min late") to AccentGold
            else -> tr("-$mins min anticipo", "$mins min early") to AccentCyan
        }
    }

    val busCardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Clean Header: Fleet # + Line + Direction subtitle + Ghost Actions (symmetric visual margin)
            val isTramVehicle = bus.isTram()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.forVehicle(bus),
                    accent = badgeAccent,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Spacer(modifier = Modifier.width(11.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            text = if (isTramVehicle) {
                                tr("Tram #${bus.label}", "Tram #${bus.label}")
                            } else {
                                tr("Vettura #${bus.label}", "Bus #${bus.label}")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (onSwitchToLine != null) {
                            val switchInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .glassInteractive(switchInteraction, onClick = onSwitchToLine)
                                    .background(badgeAccent.copy(alpha = 0.20f), RoundedCornerShape(999.dp))
                                    .border(0.75.dp, badgeAccent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .testTag("switch_to_external_line_button"),
                            ) {
                                Text(
                                    text = tr("Passa a ${bus.lineCode} ↗", "Switch to ${bus.lineCode} ↗"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeAccent,
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .background(badgeAccent.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                    .border(0.75.dp, badgeAccent.copy(alpha = 0.42f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 7.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = tr("Linea ${bus.lineCode}", "Line ${bus.lineCode}"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeAccent,
                                )
                            }
                        }
                    }
                    if (shortTerminus != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(badgeAccent, CircleShape),
                            )
                            Text(
                                text = "→ $shortTerminus",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onRecenterBus != null) {
                        StopHeaderGhostActionButton(
                            icon = ToBusIcons.MyLocation,
                            contentDescription = if (isFollowingBus) {
                                tr("Telecamera agganciata al mezzo", "Following bus")
                            } else {
                                tr("Ricentra e segui mezzo", "Recenter and follow bus")
                            },
                            tint = if (isFollowingBus) badgeAccent else TextSubtitle.copy(alpha = 0.78f),
                            iconSize = 18.dp,
                            activeHaloColor = if (isFollowingBus) badgeAccent else Color.Unspecified,
                            onClick = onRecenterBus,
                            modifier = Modifier.testTag("follow_bus_button"),
                        )
                    }
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = TextSubtitle.copy(alpha = 0.88f),
                        iconSize = 16.dp,
                        showSubtleBackdrop = true,
                        onClick = onClose,
                        modifier = Modifier.testTag("close_bus_card_button"),
                    )
                }
            }

            // Hairline separator cleanly dividing header identity from live state
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(0.5.dp)
                    .background(Color(0x1AFFFFFF)),
            )

            // 2. Single Contextual Location / Health Strip (no heavy gray empty bar!)
            if (warningText != null) {
                val warnColor = if (health.showBlockedWarningOnMap) AccentRed else AccentGold
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .background(warnColor.copy(alpha = 0.13f), RoundedCornerShape(12.dp))
                        .border(0.75.dp, warnColor.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp)
                        .testTag("bus_health_warning"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = ToBusIcons.WarningAmber,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = warningText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (health.isAtTerminus) {
                val terminusLabel = if (shortTerminusStop != null) {
                    tr("Al capolinea · $shortTerminusStop", "At terminus · $shortTerminusStop")
                } else {
                    tr("Al capolinea", "At terminus")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .background(badgeAccent.copy(alpha = 0.10f), RoundedCornerShape(11.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .testTag("bus_terminus_info"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Place,
                        contentDescription = null,
                        tint = badgeAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = terminusLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (shortCurrentStop != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("bus_current_stop_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Place,
                        contentDescription = null,
                        tint = badgeAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = tr("Presso $shortCurrentStop", "Near $shortCurrentStop"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 3. Unified Telemetry Row: Live/GPS + Motion/Delay on left, source cleanly anchored right
            val shouldPulse = !health.isInDepot &&
                !health.isOffRoute &&
                !health.showBlockedWarningOnMap &&
                freshness == VehicleFreshness.LIVE
            val pulseAlpha: Float
            val pulseScale: Float
            if (shouldPulse) {
                val pulseTransition = rememberInfiniteTransition(label = "bus_live_dot_pulse")
                val animAlpha by pulseTransition.animateFloat(
                    initialValue = 0.22f,
                    targetValue = 0.72f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "bus_live_halo_alpha",
                )
                val animScale by pulseTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.95f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "bus_live_halo_scale",
                )
                pulseAlpha = animAlpha
                pulseScale = animScale
            } else {
                pulseAlpha = 0f
                pulseScale = 1f
            }

            val signalLabel = when {
                warningText != null -> "GPS"
                freshness == VehicleFreshness.LIVE -> "Live"
                else -> tr("Segnale lento", "Slow signal")
            }
            val ageDisplay = ageSeconds?.let(::formatDetailedAge) ?: tr("N/D", "N/A")

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Signal freshness pill (only pulsing green pill)
                Row(
                    modifier = Modifier
                        .background(freshnessColor.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
                        .border(0.75.dp, freshnessColor.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier.size(11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (shouldPulse) {
                            Box(
                                modifier = Modifier
                                    .size(6.5.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                        alpha = pulseAlpha
                                    }
                                    .background(freshnessColor, CircleShape),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(6.5.dp)
                                .background(freshnessColor, CircleShape),
                        )
                    }
                    Text(
                        text = signalLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = freshnessColor,
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSubtitle,
                    )
                    Text(
                        text = ageDisplay,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextBody,
                        modifier = Modifier.testTag("selected_bus_age_text"),
                    )
                }

                // Calm neutral movement tag (avoids green-on-green visual repetition)
                if (warningText == null && !health.isAtTerminus) {
                    val moveDotColor = if (isActuallyStationary) AccentGold else AccentEmerald
                    val moveLabel = if (isActuallyStationary) {
                        tr("Fermo · ${formatCompactAge(stationarySeconds)}", "Stopped · ${formatCompactAge(stationarySeconds)}")
                    } else {
                        tr("In movimento", "Moving")
                    }
                    Row(
                        modifier = Modifier
                            .background(Color(0x12FFFFFF), RoundedCornerShape(999.dp))
                            .border(0.75.dp, Color(0x22FFFFFF), RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .background(moveDotColor, CircleShape),
                        )
                        Text(
                            text = moveLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextBody,
                            maxLines = 1,
                        )
                    }
                }

                // Punctuality / Delay chip (shown ONLY when delay info is actually available)
                if (delayBadge != null) {
                    val (delayLabel, delayBadgeColor) = delayBadge
                    Box(
                        modifier = Modifier
                            .background(delayBadgeColor.copy(alpha = 0.11f), RoundedCornerShape(999.dp))
                            .border(0.75.dp, delayBadgeColor.copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = delayLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = delayBadgeColor,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Quiet full-width source attribution so multi-feed names never truncate
            if (bus.contributingSources.isNotEmpty()) {
                Text(
                    text = bus.contributingSources.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle.copy(alpha = 0.56f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("bus_sources_footer"),
                )
            }
        }
    }
    if (drawContainerSurface) {
        LiquidGlassOverlaySurface(
            isLightBasemap = isLightBasemap,
            accentTint = badgeAccent,
            shape = RoundedCornerShape(24.dp),
            modifier = modifier.testTag("selected_bus_card"),
        ) {
            busCardContent()
        }
    } else {
        Box(modifier = modifier.testTag("selected_bus_card")) {
            busCardContent()
        }
    }
}

internal fun formatCompactAge(seconds: Long): String {
    return when {
        seconds < 60L -> "${seconds}s"
        seconds < 3600L -> "${seconds / 60}m"
        else -> "${seconds / 3600}h"
    }
}

internal fun formatDetailedAge(seconds: Long): String {
    val suffix = tr("fa", "ago")
    return when {
        seconds < 60L -> "${seconds}s $suffix"
        seconds < 3600L -> {
            val m = seconds / 60L
            val s = seconds % 60L
            "${m}m ${s}s $suffix"
        }
        else -> "${seconds / 3600L}h $suffix"
    }
}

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
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onArrivalTap: (StopArrival, Int) -> Unit,
    onClose: () -> Unit,
    drawContainerSurface: Boolean = true,
    animateBodySize: Boolean = true,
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
    val clockFormat = remember { SimpleDateFormat("HH:mm", Locale.ITALY) }
    val displayStopName = remember(stop.name) { shortTurinPlaceName(stop.name) }
    val shortTerminus = remember(terminusName) { terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName) }
    val canOpenInMaps = remember(stop.lat, stop.lon) { hasValidStopCoordinates(stop.lat, stop.lon) }

    // Group arrivals cleanly by line (tracked line first, then by earliest arrival)
    val groupedLines = remember(arrivals, selectedLine) {
        arrivals
            .groupBy { it.lineCode.trim().uppercase() }
            .entries
            .map { (line, list) -> line to list.sortedBy { it.arrivalEpochSeconds }.take(4) }
            .sortedWith(
                compareByDescending<Pair<String, List<StopArrival>>> {
                    it.first.equals(selectedLine, ignoreCase = true)
                }.thenBy { it.second.firstOrNull()?.arrivalEpochSeconds ?: Long.MAX_VALUE },
            )
    }

    val stopCardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(start = 15.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            StopArrivalsCardHeader(
                displayStopName = displayStopName,
                displayCode = stop.displayCode,
                shortTerminus = shortTerminus,
                badgeAccent = badgeAccent,
                favoriteAccent = Color(routeColorPalette.primaryArgb),
                isFavorite = isFavorite,
                isLoading = isLoading,
                canOpenInMaps = canOpenInMaps,
                onOpenInMaps = {
                    performLightHaptic(view, LightHapticKind.TAP_SOFT)
                    openStopInGoogleMaps(context, stop, displayStopName)
                },
                onToggleFavorite = onToggleFavorite,
                onRefresh = onRefresh,
                onClose = onClose,
            )
            if (!canOpenInMaps) {
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Grouped arrivals content (one crisp card per line with time + minutes + Live/Stimato)
            val stopContentState = when {
                isLoading && groupedLines.isEmpty() -> "loading"
                groupedLines.isEmpty() -> "empty"
                else -> "list"
            }
            AnimatedContent(
                targetState = stopContentState,
                transitionSpec = {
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
                },
                label = "stop_arrivals_body_transition",
            ) { bodyState ->
                when (bodyState) {
                    "loading" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GlassRowFill, RoundedCornerShape(14.dp))
                                .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = badgeAccent,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = tr("Cerco i passaggi in arrivo…", "Searching upcoming arrivals…"),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextBody,
                            )
                        }
                    }

                    "empty" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(GlassRowFill, RoundedCornerShape(14.dp))
                                .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = tr(
                                    "Nessun passaggio imminente rilevato per questa fermata.",
                                    "No upcoming arrivals found for this stop.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSubtitle,
                            )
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
                        val chevronTransition = rememberInfiniteTransition(label = "stop_scroll_chevron")
                        val chevronBobDp by chevronTransition.animateFloat(
                            initialValue = -1.2f,
                            targetValue = 1.6f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse,
                            ),
                            label = "stop_scroll_chevron_bob",
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxScrollHeight)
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
                                            color = Color.White.copy(alpha = 0.10f),
                                            topLeft = Offset(barX, vPad),
                                            size = Size(barWidth, trackHeight),
                                            cornerRadius = radius,
                                        )
                                        drawRoundRect(
                                            color = badgeAccent.copy(alpha = 0.72f),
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
                                    .drawWithContent {
                                        drawContent()
                                        val topFadePx = 18.dp.toPx().coerceAtMost(size.height * 0.25f)
                                        val bottomFadePx = 38.dp.toPx().coerceAtMost(size.height * 0.35f)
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
                                    }
                                    .verticalScroll(scrollState)
                                    .padding(
                                        end = 8.dp,
                                        bottom = if (groupedLines.size >= 2) 22.dp else 0.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                groupedLines.forEach { (lineCode, lineArrivals) ->
                                    StopArrivalLineCard(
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
                                        onArrivalTap = onArrivalTap,
                                    )
                                }
                            }

                            // Minimal floating frosted chevron micro-pill (zero text; auto-hides at bottom)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = canScrollDown,
                                enter = fadeIn(tween(180)),
                                exit = fadeOut(tween(150)),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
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
                                    Box(
                                        modifier = Modifier
                                            .size(width = 32.dp, height = 17.dp)
                                            .background(Color(0xD8141A26), CircleShape)
                                            .border(1.dp, badgeAccent.copy(alpha = 0.45f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = stringResource(R.string.cd_scroll_more_lines),
                                            tint = badgeAccent,
                                            modifier = Modifier
                                                .size(15.dp)
                                                .graphicsLayer {
                                                    translationY = chevronBobDp.dp.toPx()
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
    displayStopName: String,
    displayCode: String,
    shortTerminus: String?,
    badgeAccent: Color,
    favoriteAccent: Color,
    isFavorite: Boolean,
    isLoading: Boolean,
    canOpenInMaps: Boolean,
    onOpenInMaps: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.padding(bottom = if (canOpenInMaps) 4.dp else 0.dp)) {
            AccentIconBadge(
                icon = Icons.Rounded.Place,
                accent = badgeAccent,
                size = 38.dp,
                iconSize = 19.dp,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Line 1: Single-line stop name + ergonomic 40x40dp utility actions (Star / Refresh / Close)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayStopName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StopHeaderGhostActionButton(
                        icon = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
                        contentDescription = stringResource(R.string.cd_favorite_stop),
                        tint = if (isFavorite) favoriteAccent else TextSubtitle.copy(alpha = 0.78f),
                        iconSize = 19.dp,
                        buttonSize = 40.dp,
                        activeHaloColor = if (isFavorite) favoriteAccent else Color.Unspecified,
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("favorite_stop_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_map),
                        tint = if (isLoading) badgeAccent else TextSubtitle.copy(alpha = 0.78f),
                        iconSize = 18.dp,
                        buttonSize = 40.dp,
                        spinning = isLoading,
                        onClick = onRefresh,
                        modifier = Modifier.testTag("refresh_stop_arrivals_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = TextSubtitle.copy(alpha = 0.88f),
                        iconSize = 16.dp,
                        buttonSize = 40.dp,
                        showSubtleBackdrop = true,
                        onClick = onClose,
                        modifier = Modifier.testTag("close_stop_card_button"),
                    )
                }
            }

            // Line 2: Stop code + direction badge + discreet inline Maps pill with enlarged 44x38dp hit area
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(top = 3.dp),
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
                    if (shortTerminus != null) {
                        DirectionColorBadge(
                            label = shortTerminus,
                            accent = badgeAccent,
                            prefix = "→",
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                if (canOpenInMaps) {
                    StopMapsPillButton(
                        onClick = onOpenInMaps,
                        modifier = Modifier.testTag("open_stop_in_maps_button"),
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val fill = if (pressed) Color(0x2CFFFFFF) else Color(0x16FFFFFF)
    val border = if (pressed) Color(0x48FFFFFF) else Color(0x28FFFFFF)

    // Generous 44x38dp touch target around the compact 32x24dp visual pill (zero visual bloat)
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 38.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .background(fill, RoundedCornerShape(999.dp))
                .border(1.dp, border, RoundedCornerShape(999.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToBusIcons.Directions,
                contentDescription = stringResource(R.string.cd_open_stop_in_maps),
                tint = TextPrimary.copy(alpha = 0.86f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun StopArrivalLineCard(
    stop: TransitStop,
    lineCode: String,
    lineArrivals: List<StopArrival>,
    selectedLine: String,
    shortTerminus: String?,
    badgeAccent: Color,
    onBadgeAccent: Color,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    oneShotRules: List<StopArrivalAlertRule>,
    activeLiveRuleIds: Set<String>,
    onQuickAlertLineClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit,
    onArrivalTap: (StopArrival, Int) -> Unit,
) {
    val isTrackedLine = lineCode.equals(selectedLine, ignoreCase = true)
    val headsign = lineArrivals
        .firstOrNull { !isGenericDirectionLabel(it.headsign) }
        ?.headsign
        ?.let(::shortTurinPlaceName)
        ?: (if (isTrackedLine) shortTerminus else null)
        ?: lineArrivals
            .firstOrNull { it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", true) }
            ?.headsign
            ?.let(::shortTurinPlaceName)

    val lineCardBaseBrush = remember(isTrackedLine) {
        Brush.verticalGradient(
            colors = if (isTrackedLine) {
                listOf(Color(0xBA181F2E), Color(0xCE10141F))
            } else {
                listOf(Color(0xA3121722), Color(0xBA0B0E16))
            },
        )
    }
    val lineCardTintBrush = remember(isTrackedLine, badgeAccent) {
        if (isTrackedLine) {
            Brush.verticalGradient(
                colors = listOf(badgeAccent.copy(alpha = 0.12f), Color.Transparent),
                endY = 140f,
            )
        } else {
            null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(lineCardBaseBrush, RoundedCornerShape(16.dp))
            .then(
                if (lineCardTintBrush != null) {
                    Modifier.background(lineCardTintBrush, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                },
            )
            .border(
                width = 1.dp,
                color = if (isTrackedLine) badgeAccent.copy(alpha = 0.46f) else Color(0x28FFFFFF),
                shape = RoundedCornerShape(16.dp),
            )
            .padding(start = 12.dp, end = 6.dp, top = 2.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val supportsLiveQuickAlert = !GtfsRtProtobufParser.isNonLiveTrackedLine(lineCode)
        val activeOneShot = if (supportsLiveQuickAlert) {
            oneShotRules.firstOrNull { rule ->
                rule.enabled &&
                    rule.isOneShot &&
                    !ArrivalScheduleCalculator.isOneShotRuleExpired(rule, nowMillis) &&
                    rule.lineCode.equals(lineCode, ignoreCase = true) &&
                    (rule.stopId.equals(stop.stopId, ignoreCase = true) ||
                        rule.stopCode.equals(stop.displayCode, ignoreCase = true))
            }
        } else {
            null
        }
        val isOneShotLive = activeOneShot != null && activeOneShot.id in activeLiveRuleIds

        // Line header row + quick one-shot alert bell
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .background(
                        color = if (isTrackedLine) badgeAccent else Color(0x28FFFFFF),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = lineCode,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isTrackedLine) onBadgeAccent else TextPrimary,
                )
            }
            if (!headsign.isNullOrBlank()) {
                Text(
                    text = "→ $headsign",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (supportsLiveQuickAlert) {
                val primaryAccent = ToBusThemeTokens.primaryAccent
                val bellAccent by animateColorAsState(
                    targetValue = when {
                        isOneShotLive -> AccentEmerald
                        activeOneShot != null -> primaryAccent
                        else -> TextSubtitle
                    },
                    animationSpec = tween(durationMillis = 200),
                    label = "quick_bell_accent",
                )
                val bellStatusText = when {
                    isOneShotLive -> "Live"
                    activeOneShot != null -> {
                        if (nowMillis < activeOneShot.oneShotStartEpochMillis) {
                            val cal = Calendar.getInstance().apply {
                                timeInMillis = activeOneShot.oneShotStartEpochMillis
                            }
                            TimeWindow.formatMinuteOfDay(
                                cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE),
                            )
                        } else {
                            tr("Attivo", "Active")
                        }
                    }
                    else -> null
                }
                val bellInteraction = remember(lineCode, stop.stopId) {
                    MutableInteractionSource()
                }
                val bellContentDescription = if (activeOneShot != null) {
                    tr(
                        "Gestisci avviso rapido linea $lineCode",
                        "Manage quick alert for line $lineCode",
                    )
                } else {
                    tr(
                        "Avviso rapido per linea $lineCode",
                        "Quick alert for line $lineCode",
                    )
                }
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(bellInteraction) {
                            onQuickAlertLineClick(lineCode, headsign, lineArrivals)
                        }
                        .testTag("quick_alert_line_${lineCode}_button"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    AnimatedContent(
                        targetState = activeOneShot != null,
                        transitionSpec = {
                            (fadeIn(tween(160)) + scaleIn(initialScale = 0.90f, animationSpec = tween(180)))
                                .togetherWith(fadeOut(tween(110)))
                        },
                        label = "quick_bell_state",
                    ) { isBellActive ->
                        if (isBellActive) {
                            Row(
                                modifier = Modifier
                                    .background(
                                        color = bellAccent.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = bellAccent.copy(alpha = 0.58f),
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsActive,
                                    contentDescription = bellContentDescription,
                                    tint = bellAccent,
                                    modifier = Modifier.size(15.dp),
                                )
                                if (bellStatusText != null) {
                                    Text(
                                        text = bellStatusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = bellAccent,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.padding(end = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsNone,
                                    contentDescription = bellContentDescription,
                                    tint = TextSubtitle.copy(alpha = 0.68f),
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Horizontal clickable chips: Minutes + Exact Clock + Live / Stimato -> tap to locate bus!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            lineArrivals.forEachIndexed { indexInLine, arrival ->
                StopArrivalChipItem(
                    lineCode = lineCode,
                    indexInLine = indexInLine,
                    arrival = arrival,
                    nowMillis = nowMillis,
                    clockFormat = clockFormat,
                    onClick = { onArrivalTap(arrival, indexInLine) },
                )
            }
        }
    }
}

@Composable
private fun StopArrivalChipItem(
    lineCode: String,
    indexInLine: Int,
    arrival: StopArrival,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    onClick: () -> Unit,
) {
    val mins = arrival.minutesUntil(nowMillis).coerceAtLeast(0)
    val countdownText = when {
        mins <= 0 -> tr("Ora", "Now")
        mins == 1 -> "1 min"
        else -> "$mins min"
    }
    val clockText = remember(arrival.arrivalEpochSeconds, clockFormat) {
        clockFormat.format(Date(arrival.arrivalEpochSeconds * 1000L))
    }
    val chipBg = if (arrival.isRealtime) {
        Color(0xB80E221E)
    } else {
        Color(0xA8141A26)
    }
    val chipBorder = if (arrival.isRealtime) {
        AccentEmerald.copy(alpha = 0.54f)
    } else {
        Color(0x2CFFFFFF)
    }
    val countdownColor by animateColorAsState(
        targetValue = if (mins <= 2) AccentEmerald else TextPrimary,
        animationSpec = tween(durationMillis = 200),
        label = "arrival_countdown_color",
    )
    val chipInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .glassInteractive(chipInteraction, onClick = onClick)
            .background(chipBg, RoundedCornerShape(12.dp))
            .border(1.dp, chipBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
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
                    (fadeIn(tween(160)) + slideInVertically(tween(180)) { -it / 3 })
                        .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(140)) { it / 3 })
                        .using(SizeTransform(clip = false))
                },
                label = "arrival_countdown_tick",
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = countdownColor,
                )
            }
            Text(
                text = clockText,
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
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
                    .size(5.dp)
                    .background(
                        color = if (arrival.isRealtime) AccentEmerald else TextSubtitle,
                        shape = CircleShape,
                    ),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (arrival.isRealtime) AccentEmerald else TextSubtitle,
            )
            if (canLocateLive) {
                val isTramLine = isTurinTramLine(lineCode)
                Icon(
                    imageVector = ToBusIcons.MyLocation,
                    contentDescription = if (isTramLine) {
                        tr("Mostra tram sulla mappa", "Locate tram on map")
                    } else {
                        tr("Mostra pullman sulla mappa", "Locate bus on map")
                    },
                    tint = AccentEmerald.copy(alpha = 0.85f),
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

/**
 * Low-profile, visually calm header icon button with a full 48dp accessibility touch target.
 * Keeps utility actions (Star, Refresh) borderless unless active/pressed, and renders the
 * Close button as a smaller, understated frosted disc so header titles keep maximum room.
 */
@Composable
private fun StopHeaderGhostActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    showSubtleBackdrop: Boolean = false,
    activeHaloColor: Color = Color.Unspecified,
    spinning: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotation = if (spinning) {
        val transition = rememberInfiniteTransition(label = "stop_header_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "stop_header_spin_angle",
        )
        angle
    } else {
        0f
    }

    val hasActiveHalo = activeHaloColor != Color.Unspecified
    val activeScale by animateFloatAsState(
        targetValue = if (hasActiveHalo) 1.08f else 1f,
        animationSpec = glassSpring(),
        label = "stop_header_active_scale",
    )
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = tween(durationMillis = 180),
        label = "stop_header_tint",
    )
    val backdropFill = when {
        pressed -> Color(0x26FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        showSubtleBackdrop -> Color(0x14FFFFFF)
        else -> Color.Transparent
    }
    val backdropBorder = when {
        pressed -> Color(0x38FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.34f)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .size(buttonSize)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .background(backdropFill, CircleShape)
                .border(0.75.dp, backdropBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
    }
}

internal fun hasValidStopCoordinates(lat: Double, lon: Double): Boolean =
    lat.isFinite() &&
        lon.isFinite() &&
        lat in -90.0..90.0 &&
        lon in -180.0..180.0 &&
        (abs(lat) > 0.0001 || abs(lon) > 0.0001)

/**
 * Builds an exact-coordinate `geo:` URI (`geo:lat,lon?q=lat,lon(Label)`) so Google Maps pins
 * the exact pole/sidewalk of this GTFS stop without running a fuzzy text search that could
 * snap to the opposite direction or another similarly named stop.
 */
internal fun buildExactStopMapsGeoUriString(
    stop: TransitStop,
    displayStopName: String = shortTurinPlaceName(stop.name),
): String? {
    if (!hasValidStopCoordinates(stop.lat, stop.lon)) return null
    val latStr = String.format(Locale.US, "%.6f", stop.lat)
    val lonStr = String.format(Locale.US, "%.6f", stop.lon)
    val cleanName = displayStopName
        .replace('(', ' ')
        .replace(')', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
    val code = stop.displayCode
        .replace('(', ' ')
        .replace(')', ' ')
        .trim()
    val rawLabel = when {
        cleanName.isNotEmpty() && code.isNotEmpty() -> "$cleanName #$code"
        cleanName.isNotEmpty() -> cleanName
        code.isNotEmpty() -> "Fermata #$code"
        else -> ""
    }
    if (rawLabel.isEmpty()) {
        return "geo:$latStr,$lonStr?q=$latStr,$lonStr"
    }
    val encodedLabel = URLEncoder.encode(rawLabel, "UTF-8").replace("+", "%20")
    return "geo:$latStr,$lonStr?q=$latStr,$lonStr($encodedLabel)"
}

/**
 * Exact-coordinate Google Maps web fallback URL when no native maps app is installed.
 */
internal fun buildExactStopMapsWebUrl(stop: TransitStop): String? {
    if (!hasValidStopCoordinates(stop.lat, stop.lon)) return null
    val latStr = String.format(Locale.US, "%.6f", stop.lat)
    val lonStr = String.format(Locale.US, "%.6f", stop.lon)
    return "https://www.google.com/maps/search/?api=1&query=$latStr,$lonStr"
}

internal fun openStopInGoogleMaps(
    context: Context,
    stop: TransitStop,
    displayStopName: String = shortTurinPlaceName(stop.name),
): Boolean {
    val geoUriString = buildExactStopMapsGeoUriString(stop, displayStopName) ?: return false
    val geoUri = Uri.parse(geoUriString)
    val extraFlags = if (context !is Activity) Intent.FLAG_ACTIVITY_NEW_TASK else 0

    // 1. Prefer Google Maps directly for immediate exact-pin + Directions access
    val googleMapsIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        setPackage("com.google.android.apps.maps")
        if (extraFlags != 0) addFlags(extraFlags)
    }
    try {
        context.startActivity(googleMapsIntent)
        return true
    } catch (_: ActivityNotFoundException) {
        // Google Maps not installed; try any registered geo: handler
    }

    // 2. Fallback to any installed map app supporting geo: URIs
    val genericGeoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
        if (extraFlags != 0) addFlags(extraFlags)
    }
    try {
        context.startActivity(genericGeoIntent)
        return true
    } catch (_: ActivityNotFoundException) {
        // No map app installed; fall back to exact-coordinate Google Maps web URL
    }

    // 3. Final browser fallback using exact coordinates (never text search)
    val webUrl = buildExactStopMapsWebUrl(stop) ?: return false
    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
        if (extraFlags != 0) addFlags(extraFlags)
    }
    return try {
        context.startActivity(webIntent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
