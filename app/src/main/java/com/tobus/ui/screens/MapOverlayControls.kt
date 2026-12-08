package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tobus.R
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.VehicleFreshness
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.tr
import com.tobus.ui.glass.GlassProgressBar
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.OverlayBusPillLightBottom
import com.tobus.ui.theme.OverlayBusPillLightTop
import com.tobus.ui.theme.OverlayPillBorder
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.visualStyle
import kotlinx.coroutines.flow.StateFlow

/**
 * Floating Liquid Glass controls overlaid on [MapScreen]:
 * - [StartupGlassLoadingOverlay] shown while cold-boot route and live feeds hydrate.
 * - [ActiveBusDirectionGlassPill] bottom fleet chips colored by direction and health.
 * - [GttAlertsGlassButton], [UserLocationGlassButton], and [RefreshProgressGlassButton] top-right actions.
 */
@Composable
internal fun StartupGlassLoadingOverlay(
    selectedLine: String,
    isRouteReady: Boolean,
    isFeedReady: Boolean,
    isMapReady: Boolean = true,
) {
    val shimmerBrush = rememberGlassShimmerBrush()
    val backdropBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xBC070A12),
                Color(0xD405070D),
            ),
        )
    }
    val readyStepsCount = (if (isRouteReady) 1 else 0) +
        (if (isFeedReady) 1 else 0) +
        (if (isMapReady) 1 else 0)
    val stepProgressTarget = when (readyStepsCount) {
        3 -> 1f
        2 -> 0.82f
        1 -> 0.56f
        else -> 0.32f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = stepProgressTarget,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "startup_glass_progress",
    )
    val cardShape = remember { RoundedCornerShape(28.dp) }
    val statusText = when {
        !isRouteReady && !isFeedReady -> tr("Caricamento percorso e fonti live…", "Loading route & live feeds…")
        !isRouteReady -> tr("Caricamento percorso e fermate…", "Loading route & stops…")
        !isFeedReady -> tr("Sincronizzazione mezzi live…", "Syncing live vehicles…")
        !isMapReady -> tr("Inizializzazione mappa…", "Initializing map…")
        else -> tr("Mappa pronta", "Map ready")
    }

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropBrush)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 24.dp)
            .testTag("startup_loading_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassOverlaySurface(
            isLightBasemap = false,
            accentTint = primaryAccent,
            shape = cardShape,
            modifier = Modifier
                .widthIn(max = 328.dp)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(shimmerBrush),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (selectedLine.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .background(primaryAccent, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = selectedLine,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onPrimaryAccent,
                                )
                            }
                        }
                        Text(
                            text = tr("Preparazione mappa", "Preparing map"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Widget-style frosted glass shimmer preview block
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0x14FFFFFF), RoundedCornerShape(18.dp))
                            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassShimmerBox(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(12.dp),
                                shape = RoundedCornerShape(999.dp),
                                brush = shimmerBrush,
                            )
                            GlassShimmerBox(
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(12.dp),
                                shape = RoundedCornerShape(999.dp),
                                brush = shimmerBrush,
                            )
                        }
                        GlassShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.76f)
                                .height(10.dp),
                            shape = RoundedCornerShape(999.dp),
                            brush = shimmerBrush,
                        )
                    }

                    GlassProgressBar(progress = animatedProgress)

                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StartupStepChip(
                            label = tr("Percorso", "Route"),
                            done = isRouteReady,
                            modifier = Modifier.weight(1f),
                        )
                        StartupStepChip(
                            label = tr("Fonti", "Feeds"),
                            done = isFeedReady,
                            modifier = Modifier.weight(1f),
                        )
                        StartupStepChip(
                            label = tr("Mappa", "Map"),
                            done = isMapReady,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartupStepChip(
    label: String,
    done: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = if (done) AccentEmerald else ToBusThemeTokens.primaryAccent
    Row(
        modifier = modifier
            .background(
                color = if (done) AccentEmerald.copy(alpha = 0.14f) else Color(0x14FFFFFF),
                shape = RoundedCornerShape(999.dp),
            )
            .border(
                width = 1.dp,
                color = if (done) AccentEmerald.copy(alpha = 0.45f) else Color(0x22FFFFFF),
                shape = RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = AccentEmerald,
                modifier = Modifier.size(14.dp),
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.8.dp,
                color = accent,
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (done) TextPrimary else TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ActiveBusDirectionGlassPill(
    bus: BusVehicle,
    health: VehicleHealthAssessment,
    nowMillis: Long,
    directionAccent: Color?,
    isSelected: Boolean,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val freshness = bus.freshness(nowMillis)
    val indicatorColor = when {
        health.isInDepot -> Color(0xFFF59E0B)
        health.isOffRoute -> Color(0xFFF59E0B)
        health.showBlockedWarningOnMap -> AccentRed
        health.isAtTerminus -> directionAccent ?: ToBusThemeTokens.secondaryAccent
        freshness == VehicleFreshness.LIVE -> AccentEmerald
        else -> AccentGold
    }
    val statusTag = when {
        health.isInDepot -> tr("Deposito", "Depot")
        health.isOffRoute -> tr("Fuori linea", "Off-route")
        health.isStuck -> health.stationarySeconds?.let {
            tr("fermo ${formatCompactAge(it)}", "stalled ${formatCompactAge(it)}")
        } ?: tr("bloccato", "stalled")
        health.showBlockedWarningOnMap -> bus.gpsAgeSeconds(nowMillis)?.let {
            tr("agg. ${formatCompactAge(it)} fa", "upd. ${formatCompactAge(it)} ago")
        } ?: tr("GPS fermo", "GPS frozen")
        health.isAtTerminus -> tr("Capolinea", "Terminus")
        else -> bus.gpsAgeSeconds(nowMillis)?.let {
            tr("agg. ${formatCompactAge(it)} fa", "upd. ${formatCompactAge(it)} ago")
        } ?: tr("agg. N/D", "upd. N/A")
    }

    val isDimmed = health.isInDepot || health.showBlockedWarningOnMap || health.isOffRoute
    val pillShape = RoundedCornerShape(999.dp)
    val interaction = remember { MutableInteractionSource() }

    val smokedBaseBrush = remember(isSelected, isLightBasemap) {
        when {
            isSelected && isLightBasemap -> Brush.verticalGradient(
                colors = listOf(Color(0xE0212A3B), Color(0xD8151C29)),
            )
            isSelected -> Brush.verticalGradient(
                colors = listOf(Color(0xEB1D2230), Color(0xE811141E)),
            )
            isLightBasemap -> Brush.verticalGradient(
                colors = listOf(OverlayBusPillLightTop, OverlayBusPillLightBottom),
            )
            else -> Brush.verticalGradient(
                colors = listOf(Color(0xDD171B26), Color(0xD80E1119)),
            )
        }
    }

    val glassTintBrush = remember(directionAccent, isSelected, isDimmed, isLightBasemap) {
        if (directionAccent == null) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(if (isSelected || isLightBasemap) 0x1EFFFFFF else 0x12FFFFFF),
                    Color.Transparent,
                ),
            )
        } else {
            val topAlpha = when {
                isSelected && !isDimmed -> 0.28f
                isSelected -> 0.18f
                !isDimmed -> if (isLightBasemap) 0.20f else 0.16f
                else -> 0.08f
            }
            val endAlpha = when {
                isSelected && !isDimmed -> 0.06f
                else -> 0.01f
            }
            Brush.verticalGradient(
                colors = listOf(
                    directionAccent.copy(alpha = topAlpha),
                    directionAccent.copy(alpha = endAlpha),
                ),
            )
        }
    }

    val borderBrush = remember(directionAccent, isSelected, isDimmed, isLightBasemap) {
        when {
            directionAccent == null -> liquidGlassRimBrush(
                topAlpha = if (isSelected) 0.72f else if (isLightBasemap) 0.56f else 0.46f,
                midAlpha = 0.16f,
                bottomAlpha = 0.26f,
            )
            isSelected -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.85f),
                    directionAccent.copy(alpha = 0.82f),
                ),
            )
            else -> Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isDimmed) 0.28f else if (isLightBasemap) 0.58f else 0.46f),
                    directionAccent.copy(alpha = if (isDimmed) 0.18f else 0.44f),
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (isDimmed && !isSelected) 0.68f else 1f }
            .glassInteractive(interaction, onClick = onClick)
            .background(smokedBaseBrush, pillShape)
            .background(glassTintBrush, pillShape)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                brush = borderBrush,
                shape = pillShape,
            )
            .testTag("bus_chip_${bus.vehicleId}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(directionAccent ?: indicatorColor, CircleShape),
            )
            Text(
                text = "#${bus.label}",
                style = MaterialTheme.typography.labelLarge,
                color = if (health.isInDepot) TextSubtitle else TextPrimary,
            )
            Text(
                text = "· $statusTag",
                style = MaterialTheme.typography.labelSmall,
                color = indicatorColor,
            )
        }
    }
}

@Composable
internal fun GttAlertsGlassButton(
    lineAlertCategory: ServiceAlertCategory?,
    hasUnreadGeneralAlerts: Boolean,
    badgeCount: Int,
    isLineAlertBadge: Boolean = lineAlertCategory != null && badgeCount > 0,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasLineAlert = lineAlertCategory != null
    val lineStyle = remember(lineAlertCategory) { lineAlertCategory?.visualStyle() }
    val interaction = remember { MutableInteractionSource() }
    val bgBrush = remember(lineStyle, isLightBasemap) {
        val neutralFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
        if (lineStyle != null) {
            Brush.verticalGradient(listOf(lineStyle.bellGradientTop, lineStyle.bellGradientBottom))
        } else {
            // Keep general (non-current-line) alerts calm smoked glass so active-line alerts stand out unmistakably.
            Brush.verticalGradient(listOf(neutralFill, neutralFill))
        }
    }
    val borderBrush = remember(lineStyle, hasUnreadGeneralAlerts) {
        when {
            lineStyle != null -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), lineStyle.accent))
            hasUnreadGeneralAlerts -> liquidGlassRimBrush(topAlpha = 0.56f, midAlpha = 0.22f, bottomAlpha = 0.36f)
            else -> liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.15f, bottomAlpha = 0.26f)
        }
    }
    val iconTint = when {
        lineStyle != null -> lineStyle.softText
        hasUnreadGeneralAlerts -> TextPrimary.copy(alpha = 0.90f)
        else -> TextSubtitle
    }

    var displayedBadgeCount by remember { mutableIntStateOf(badgeCount.coerceAtLeast(1)) }
    if (badgeCount > 0) {
        displayedBadgeCount = badgeCount
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interaction, onClick = onClick)
            .testTag("gtt_alerts_button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(bgBrush, CircleShape)
                .border(
                    width = if (hasLineAlert) 1.5.dp else 1.dp,
                    brush = borderBrush,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (hasLineAlert || hasUnreadGeneralAlerts) {
                    ToBusIcons.NotificationsActive
                } else {
                    ToBusIcons.NotificationsNone
                },
                contentDescription = stringResource(R.string.cd_gtt_alerts),
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }

        AnimatedVisibility(
            visible = badgeCount > 0,
            enter = scaleIn(
                initialScale = 0.6f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
            ) + fadeIn(tween(140)),
            exit = scaleOut(
                targetScale = 0.6f,
                animationSpec = tween(120),
            ) + fadeOut(tween(110)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp),
        ) {
            val useLineBadgeColors = isLineAlertBadge && lineStyle != null
            val dotColor = if (useLineBadgeColors) lineStyle.accent else Color(0xFF334155)
            val badgeTextColor = if (useLineBadgeColors) lineStyle.onAccentInk else Color(0xFFE2E8F0)
            Box(
                modifier = Modifier
                    .background(dotColor, CircleShape)
                    .border(
                        width = 1.dp,
                        color = if (useLineBadgeColors) Color(0xFF0A0A0E) else Color(0x66FFFFFF),
                        shape = CircleShape,
                    )
                    .padding(horizontal = if (displayedBadgeCount > 9) 4.dp else 5.dp, vertical = 1.dp)
                    .testTag("gtt_alerts_unread_badge"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (displayedBadgeCount > 9) "9+" else "$displayedBadgeCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeTextColor,
                )
            }
        }
    }
}

@Composable
internal fun UserLocationGlassButton(
    isEnabled: Boolean,
    isLocating: Boolean,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val activeAlpha by animateFloatAsState(
        targetValue = if (isEnabled) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "gps_active_alpha",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isEnabled) secondaryAccent else TextPrimary.copy(alpha = 0.88f),
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "gps_icon_tint",
    )
    // Always preserve the high-legibility smoked glass base matching neighboring map pills on both dark and light basemaps
    val baseFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
    val activeSheenBrush = remember(secondaryAccent, activeAlpha) {
        if (activeAlpha > 0.01f) {
            Brush.verticalGradient(
                listOf(
                    secondaryAccent.copy(alpha = 0.22f * activeAlpha),
                    secondaryAccent.copy(alpha = 0.08f * activeAlpha),
                    Color.Transparent,
                ),
            )
        } else {
            null
        }
    }
    val inactiveRimBrush = remember {
        liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.15f, bottomAlpha = 0.26f)
    }
    val activeRimBrush = remember(secondaryAccent) {
        Brush.verticalGradient(
            listOf(
                secondaryAccent.copy(alpha = 0.78f),
                Color.White.copy(alpha = 0.22f),
                secondaryAccent.copy(alpha = 0.44f),
            ),
        )
    }

    val isReducedMotion = LocalToBusReducedMotion.current
    val locatingAlpha = if (isLocating && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "gps_locating_pulse")
        val a by transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "gps_locating_alpha",
        )
        a
    } else if (isLocating) {
        0.78f
    } else {
        1f
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interaction, onClick = onClick)
            .testTag("user_location_button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(baseFill, CircleShape)
                .then(
                    if (activeSheenBrush != null) {
                        Modifier.background(activeSheenBrush, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .border(
                    width = if (isEnabled) 1.35.dp else 1.dp,
                    brush = if (isEnabled) activeRimBrush else inactiveRimBrush,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToBusIcons.MyLocation,
                contentDescription = stringResource(R.string.cd_user_location),
                tint = iconTint,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer { alpha = locatingAlpha },
            )
        }
    }
}

@Composable
internal fun RefreshProgressGlassButton(
    pollProgressFlow: StateFlow<Float>,
    isRefreshing: Boolean,
    isForegroundActive: Boolean = true,
    isLightBasemap: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val progress by pollProgressFlow.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val fillColor = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
    val smoothProgress = remember { Animatable(clampedProgress) }

    LaunchedEffect(clampedProgress, isForegroundActive, isReducedMotion) {
        if (!isForegroundActive || isReducedMotion || clampedProgress < smoothProgress.value - 0.12f) {
            smoothProgress.snapTo(clampedProgress)
        } else {
            smoothProgress.animateTo(
                targetValue = clampedProgress,
                animationSpec = tween(durationMillis = 960, easing = LinearEasing),
            )
        }
    }

    val rotation = if (isRefreshing && isForegroundActive && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "refresh_icon_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "refresh_spin_angle",
        )
        angle
    } else {
        0f
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interaction, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val topSpecularBrush = remember {
            Brush.verticalGradient(
                listOf(
                    Color(0x16FFFFFF),
                    Color.Transparent,
                ),
            )
        }
        val secondaryAccent = ToBusThemeTokens.secondaryAccent
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(fillColor, CircleShape)
                .background(topSpecularBrush, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 2.dp.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(
                    width = size.width - strokePx,
                    height = size.height - strokePx,
                )
                // Subtle glass outer rim track
                drawArc(
                    color = Color.White.copy(alpha = 0.16f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (isRefreshing) {
                    // Fluid rotating accent/specular arc while live feeds are fetching
                    drawArc(
                        color = secondaryAccent.copy(alpha = 0.28f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx),
                    )
                    drawArc(
                        color = secondaryAccent,
                        startAngle = -90f + rotation,
                        sweepAngle = 135f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = Color.White.copy(alpha = 0.90f),
                        startAngle = -90f + rotation + 92f,
                        sweepAngle = 42f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                } else {
                    // Silky 60fps interpolated countdown sweep along the circular button rim
                    val sweep = smoothProgress.value * 360f
                    if (sweep > 0.5f) {
                        drawArc(
                            color = Color.White.copy(alpha = 0.86f),
                            startAngle = -90f,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.cd_refresh_map),
                tint = if (isRefreshing) secondaryAccent else TextPrimary,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = rotation },
            )
        }
    }
}
