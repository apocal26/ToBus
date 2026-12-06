package com.tobus.ui.screens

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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.AppLocale
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.TerminusDepartureInfo
import com.tobus.data.model.VehicleFreshness
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentCyan
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import kotlin.math.abs

/**
 * Floating Liquid Glass inspector card shown when tapping a vehicle on [MapScreen].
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
    terminusDeparture: TerminusDepartureInfo? = null,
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
    val isItalian = AppLocale.isItalian()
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
        val headerDragModifier = LocalDynamicIslandHeaderDragModifier.current
        Column(
            modifier = Modifier.padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Clean Header: Fleet # + Line + Direction subtitle + Ghost Actions (symmetric visual margin)
            val isTramVehicle = bus.isTram()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(headerDragModifier)
                    .padding(start = 16.dp, top = 14.dp, end = 7.dp),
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
                val departureHint = remember(terminusDeparture, nowMillis / 15_000L) {
                    terminusDeparture?.let { formatTerminusDepartureHint(it, nowMillis) }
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
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = terminusLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (departureHint != null) {
                            Text(
                                text = departureHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("bus_terminus_departure_hint"),
                            )
                        }
                    }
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
            val isReducedMotion = LocalToBusReducedMotion.current
            val shouldPulse = !health.isInDepot &&
                !health.isOffRoute &&
                !health.showBlockedWarningOnMap &&
                freshness == VehicleFreshness.LIVE
            val pulseAlphaState: State<Float>?
            val pulseScaleState: State<Float>?
            if (shouldPulse && !isReducedMotion) {
                val pulseTransition = rememberInfiniteTransition(label = "bus_live_dot_pulse")
                pulseAlphaState = pulseTransition.animateFloat(
                    initialValue = 0.22f,
                    targetValue = 0.72f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "bus_live_halo_alpha",
                )
                pulseScaleState = pulseTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.95f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1050, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "bus_live_halo_scale",
                )
            } else {
                pulseAlphaState = null
                pulseScaleState = null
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
                                        val s = pulseScaleState?.value ?: 1.45f
                                        scaleX = s
                                        scaleY = s
                                        alpha = pulseAlphaState?.value ?: 0.28f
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

internal fun formatTerminusDepartureHint(
    info: TerminusDepartureInfo,
    nowMillis: Long,
): String? {
    val diffSec = info.departureEpochSeconds - (nowMillis / 1000L)
    val maxOverdueSec = if (info.isExactVehicleTrip) {
        com.tobus.data.network.GtfsStaticScheduleAndSearch.TERMINUS_EXACT_OVERDUE_GRACE_SECONDS
    } else {
        com.tobus.data.network.GtfsStaticScheduleAndSearch.TERMINUS_GENERIC_OVERDUE_GRACE_SECONDS
    }
    if (diffSec < -maxOverdueSec || diffSec > 60L * 60L) return null
    val minutes = (diffSec / 60L).toInt()
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ITALY).apply {
        timeZone = java.util.TimeZone.getTimeZone("Europe/Rome")
    }.format(java.util.Date(info.departureEpochSeconds * 1000L))
    val rel = when {
        diffSec >= 60L -> tr("tra $minutes min", "in $minutes min")
        diffSec > -60L -> tr("a breve", "soon")
        else -> tr("in ritardo", "delayed")
    }
    return when {
        info.isExactVehicleTrip && info.isRealtime ->
            tr("Partenza stimata · $clock ($rel)", "Est. departure · $clock ($rel)")
        info.isExactVehicleTrip ->
            tr("Partenza corsa · $clock ($rel)", "Trip departure · $clock ($rel)")
        else ->
            tr("Partenza prevista · $clock ($rel)", "Scheduled departure · $clock ($rel)")
    }
}

