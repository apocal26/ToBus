// Signal freshness (with GPU-only radar pulse), movement, wheelchair, and crowding pills for SelectedBusInspectorCard.
package com.tobus.ui.vehiclecard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttFleetAccessibility
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleFreshness
import com.tobus.ui.expressive.ExpressiveStatusPill
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.illustration.HistoricTramPalette
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.delay

/** Longer than a stop or a red light; from four minutes on the warning above takes over. */
internal const val LONG_STOP_SECONDS = 120L

@OptIn(ExperimentalLayoutApi::class)
@Composable
@NonRestartableComposable
internal fun VehicleCardTelemetryRow(
    bus: BusVehicle,
    health: VehicleHealthAssessment,
    values: VehicleCardValues,
    isReducedMotion: Boolean,
    isCrowded: Boolean,
    showWheelchairNote: Boolean,
    onToggleWheelchairNote: () -> Unit,
) {
    val isExpressive = values.isExpressive
    val colorScheme = values.colorScheme
    val amberInk = values.amberInk
    val warningText = values.warningText
    val ageSeconds = values.ageSeconds
    val stationarySeconds = values.stationarySeconds
    val wheelchairAccess = values.wheelchairAccess
    val isHistoricCard = values.isHistoricCard
    val isLightHistoric = values.isLightHistoric
    val effectiveWarningRedInk = values.effectiveWarningRedInk
    val freshness = values.freshness
    val freshnessColor = values.freshnessColor
    val historicAccent = values.historic.accent
    val historicTitleInk = values.historic.titleInk
    val historicBodyInk = values.historic.bodyInk
    val historicSubtitleInk = values.historic.subtitleInk
    val historicPillBg = values.historic.pillBg
    val historicPillBorder = values.historic.pillBorder
    val historicActionFillActive = values.historic.actionFillActive
    val historicActionBorderActive = values.historic.actionBorderActive

    // 3. Unified Telemetry Row: Live/GPS + Motion/Delay on left, source cleanly anchored right
    val shouldPulse = !health.isInDepot &&
        !health.isOffRoute &&
        !health.showBlockedWarningOnMap &&
        freshness == VehicleFreshness.LIVE
    // Periodic calm radar heartbeat: smooth 780ms GPU-only pulse followed by 1.65s idle rest (0 FPS)
    // instead of locking 120Hz displays at continuous full frame rate while the card sits open.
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
    val pulseProgress = remember { Animatable(0f) }
    LaunchedEffect(shouldPulse, isReducedMotion, isLifecycleResumed) {
        if (!shouldPulse || isReducedMotion || !isLifecycleResumed) {
            pulseProgress.snapTo(0f)
            return@LaunchedEffect
        }
        while (true) {
            pulseProgress.snapTo(0f)
            pulseProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 780, easing = FastOutSlowInEasing),
            )
            pulseProgress.snapTo(0f)
            delay(1_650L)
        }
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
        // Signal freshness pill (warm burgundy-gold pill on historic cards; neutral tonal otherwise)
        val useHistoricSignalStyle = isHistoricCard && !health.showBlockedWarningOnMap
        val expressiveSignalBg = when {
            health.showBlockedWarningOnMap -> colorScheme.errorContainer
            isHistoricCard -> historicPillBg
            else -> colorScheme.surfaceContainerHighest
        }
        val expressiveSignalFg = when {
            health.showBlockedWarningOnMap -> colorScheme.onErrorContainer
            isHistoricCard -> historicTitleInk
            else -> colorScheme.onSurface
        }
        val expressiveSignalDot = if (health.showBlockedWarningOnMap) {
            colorScheme.error
        } else {
            freshnessColor
        }
        Row(
            modifier = Modifier
                .then(
                    when {
                        useHistoricSignalStyle -> Modifier
                            .background(historicPillBg, RoundedCornerShape(999.dp))
                            .then(
                                if (!isExpressive) {
                                    Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .border(0.8.dp, historicPillBorder, RoundedCornerShape(999.dp))
                        isExpressive -> Modifier.background(expressiveSignalBg, RoundedCornerShape(999.dp))
                        else -> {
                            val signalRim = remember(freshnessColor) {
                                liquidGlassTintedRimBrush(
                                    accent = freshnessColor,
                                    topWhiteAlpha = 0.48f,
                                    midAccentAlpha = 0.24f,
                                    bottomAccentAlpha = 0.38f,
                                )
                            }
                            Modifier
                                .background(freshnessColor.copy(alpha = 0.13f), RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(0.85.dp, signalRim, RoundedCornerShape(999.dp))
                        }
                    },
                )
                .padding(horizontal = if (isExpressive) 11.dp else 9.dp, vertical = if (isExpressive) 5.dp else 4.dp),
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
                                if (isReducedMotion) {
                                    scaleX = 1.45f
                                    scaleY = 1.45f
                                    alpha = 0.28f
                                } else {
                                    val p = pulseProgress.value
                                    if (p <= 0.001f || p >= 0.999f) {
                                        scaleX = 1f
                                        scaleY = 1f
                                        alpha = 0f
                                    } else {
                                        val s = 1f + p * 1.15f
                                        scaleX = s
                                        scaleY = s
                                        alpha = (if (p < 0.2f) p / 0.2f else (1f - p) / 0.8f)
                                            .coerceIn(0f, 1f) * 0.68f
                                    }
                                }
                            }
                            .background(if (isExpressive) expressiveSignalDot else freshnessColor, CircleShape),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(if (isExpressive) 7.dp else 6.5.dp)
                        .background(if (isExpressive) expressiveSignalDot else freshnessColor, CircleShape),
                )
            }
            Text(
                text = signalLabel,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    useHistoricSignalStyle -> freshnessColor
                    isExpressive -> expressiveSignalFg
                    else -> freshnessColor
                },
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    useHistoricSignalStyle -> historicSubtitleInk
                    isExpressive -> expressiveSignalFg.copy(alpha = 0.65f)
                    else -> TextSubtitle
                },
            )
            Text(
                text = ageDisplay,
                style = MaterialTheme.typography.labelMedium,
                color = when {
                    useHistoricSignalStyle -> historicBodyInk
                    isExpressive -> expressiveSignalFg
                    else -> TextBody
                },
                modifier = Modifier.testTag("selected_bus_age_text"),
            )
        }

        // Moving is the normal case and the map already shows it: the tag comes in only for a vehicle that stays put
        val isStoppedForLong = warningText == null && !health.isAtTerminus && stationarySeconds >= LONG_STOP_SECONDS
        key(bus.vehicleId) {
            val stoppedFor = formatCompactAge(stationarySeconds)
            // While it leaves it keeps its last time, or it would say "Stopped · 0s" on the way out
            var lastStoppedFor by remember { mutableStateOf(stoppedFor) }
            if (isStoppedForLong) lastStoppedFor = stoppedFor
            val moveDotColor = amberInk
            val moveLabel = tr("Fermo · $lastStoppedFor", "Stopped · $lastStoppedFor")
            AnimatedVisibility(
                visible = isStoppedForLong,
                enter = if (isReducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(180)) +
                        scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.82f) +
                        expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow), clip = false)
                },
                exit = if (isReducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(140)) + scaleOut(tween(180), targetScale = 0.88f) + shrinkHorizontally(tween(220), clip = false)
                },
                modifier = Modifier.testTag("selected_bus_stopped_pill"),
            ) {
                if (isHistoricCard) {
                    Row(
                        modifier = Modifier
                            .background(historicPillBg, RoundedCornerShape(999.dp))
                            .then(
                                if (!isExpressive) {
                                    Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .border(0.8.dp, historicPillBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = if (isExpressive) 11.dp else 9.dp, vertical = if (isExpressive) 5.dp else 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.5.dp)
                                .background(moveDotColor, CircleShape),
                        )
                        Text(
                            text = moveLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = historicTitleInk,
                            maxLines = 1,
                        )
                    }
                } else if (isExpressive) {
                    ExpressiveStatusPill(
                        text = moveLabel,
                        containerColor = colorScheme.surfaceContainerHighest,
                        contentColor = colorScheme.onSurface,
                        dotColor = moveDotColor,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .background(Color(0x14FFFFFF), RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(0.8.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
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
            }
        }

        // Discreet icon-only wheelchair indicator for verified Turin tram & GTT low-floor bus series
        if (wheelchairAccess != null) {
            val isAccessible = wheelchairAccess == GttFleetAccessibility.VehicleWheelchairAccess.ACCESSIBLE
            val isTramVehicle = bus.isTram()
            val accessCd = if (isAccessible) {
                if (isTramVehicle) {
                    tr(
                        "Tram a pianale ribassato, accessibile in sedia a rotelle (soggetto a funzionalità pedana)",
                        "Low-floor tram, wheelchair accessible (subject to ramp availability)",
                    )
                } else {
                    tr(
                        "Bus a pianale ribassato, accessibile in sedia a rotelle (soggetto a funzionalità pedana)",
                        "Low-floor bus, wheelchair accessible (subject to ramp availability)",
                    )
                }
            } else {
                tr(
                    "Tram a pianale alto con gradini, non accessibile in sedia a rotelle",
                    "High-floor tram with steps, not wheelchair accessible",
                )
            }
            val accessTint = when {
                isHistoricCard && !isAccessible -> if (isLightHistoric) {
                    Color(0xFFB3261E)
                } else {
                    Color(0xFFFF8A8A)
                }
                isHistoricCard -> if (isLightHistoric) HistoricTramPalette.TicketInk else HistoricTramPalette.WarmIvory
                isAccessible && isExpressive -> colorScheme.onSurfaceVariant
                isAccessible -> TextBody
                else -> effectiveWarningRedInk
            }
            val wheelchairInteraction = remember { MutableInteractionSource() }
            val activeWheelchairBg by animateColorAsState(
                targetValue = when {
                    showWheelchairNote && isHistoricCard -> historicActionFillActive
                    isHistoricCard -> historicPillBg
                    showWheelchairNote && isExpressive -> colorScheme.secondaryContainer
                    isExpressive -> colorScheme.surfaceContainerHighest
                    showWheelchairNote -> accessTint.copy(alpha = 0.22f)
                    else -> Color(0x14FFFFFF)
                },
                animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                label = "wheelchair_badge_bg",
            )
            val activeWheelchairBorder by animateColorAsState(
                targetValue = when {
                    showWheelchairNote && isHistoricCard -> historicActionBorderActive
                    isHistoricCard -> historicPillBorder
                    showWheelchairNote && isExpressive -> accessTint.copy(alpha = 0.42f)
                    isExpressive -> Color.Transparent
                    showWheelchairNote -> accessTint.copy(alpha = 0.56f)
                    else -> Color.Transparent
                },
                animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                label = "wheelchair_badge_border",
            )
            val activeWheelchairTint by animateColorAsState(
                targetValue = when {
                    showWheelchairNote && isExpressive && isAccessible && !isHistoricCard -> colorScheme.onSecondaryContainer
                    else -> accessTint
                },
                animationSpec = tween(durationMillis = if (isReducedMotion) 80 else 180, easing = FastOutSlowInEasing),
                label = "wheelchair_badge_tint",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .clip(RoundedCornerShape(999.dp))
                    .semantics { role = Role.Button }
                    .glassInteractive(
                        interactionSource = wheelchairInteraction,
                        enableHoverScale = false,
                        hapticKind = LightHapticKind.TAP_SOFT,
                        onClick = onToggleWheelchairNote,
                    )
                    .then(
                        when {
                            isHistoricCard -> Modifier
                                .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                .then(
                                    if (!isExpressive) {
                                        Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .border(0.8.dp, activeWheelchairBorder, RoundedCornerShape(999.dp))
                            isExpressive -> Modifier
                                .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                .then(
                                    if (showWheelchairNote) {
                                        Modifier.border(0.9.dp, activeWheelchairBorder, RoundedCornerShape(999.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                            else -> Modifier
                                .background(activeWheelchairBg, RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(
                                    0.8.dp,
                                    if (showWheelchairNote) activeWheelchairBorder else Color.White.copy(alpha = 0.22f),
                                    RoundedCornerShape(999.dp),
                                )
                        },
                    )
                    .padding(
                        horizontal = if (isExpressive) 8.dp else 7.dp,
                        vertical = if (isExpressive) 5.dp else 4.dp,
                    )
                    .testTag("bus_wheelchair_badge"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isAccessible) ToBusIcons.Accessible else ToBusIcons.NotAccessible,
                    contentDescription = accessCd,
                    tint = activeWheelchairTint,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Compact single-line crowding pill when GTT reports active capacity saturation or FULL occupancy
        if (isCrowded) {
            val crowdLabel = tr("Mezzo pieno · posti non garantiti", "Crowded · seats not guaranteed")
            val crowdAccent = ToBusThemeTokens.orangeInk
            val crowdRim = remember(crowdAccent) {
                liquidGlassTintedRimBrush(
                    accent = crowdAccent,
                    topWhiteAlpha = 0.52f,
                    midAccentAlpha = 0.28f,
                    bottomAccentAlpha = 0.46f,
                )
            }
            Row(
                modifier = Modifier
                    .then(
                        when {
                            isHistoricCard -> Modifier
                                .background(
                                    if (isLightHistoric) crowdAccent.copy(alpha = 0.14f) else HistoricTramPalette.BurgundyChassisLight.copy(alpha = 0.42f),
                                    RoundedCornerShape(999.dp),
                                )
                                .border(0.8.dp, crowdAccent.copy(alpha = 0.50f), RoundedCornerShape(999.dp))
                            isExpressive -> Modifier.background(colorScheme.tertiaryContainer, RoundedCornerShape(999.dp))
                            else -> Modifier
                                .background(crowdAccent.copy(alpha = 0.15f), RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(0.85.dp, crowdRim, RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(
                        horizontal = if (isExpressive) 10.dp else 9.dp,
                        vertical = if (isExpressive) 5.dp else 4.dp,
                    )
                    .testTag("bus_crowding_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.Groups,
                    contentDescription = null,
                    tint = when {
                        isHistoricCard -> historicAccent
                        isExpressive -> colorScheme.onTertiaryContainer
                        else -> crowdAccent
                    },
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = crowdLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        isHistoricCard -> historicTitleInk
                        isExpressive -> colorScheme.onTertiaryContainer
                        else -> crowdAccent
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
