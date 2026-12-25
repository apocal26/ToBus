package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.VehicleFreshness
import com.tobus.data.model.VehicleHealthAssessment
import com.tobus.data.model.isTurinMetroLine
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.tr
import com.tobus.ui.components.StopSearchGrouping
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveSoftBurstShape
import com.tobus.ui.expressive.ExpressiveWavyRingProgress
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.expressive.expressiveMapControlChrome
import com.tobus.ui.glass.glassRim
import com.tobus.ui.glass.GlassProgressBar
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.realGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassFastSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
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
import com.tobus.ui.theme.expressiveBellColors
import com.tobus.ui.theme.visualStyle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.abs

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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val shimmerBrush = if (!isExpressive) rememberGlassShimmerBrush() else null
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
    val isReducedMotion = LocalToBusReducedMotion.current
    val animatedProgress by animateFloatAsState(
        targetValue = stepProgressTarget,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "startup_glass_progress",
    )
    val cardShape = remember(isExpressive) { RoundedCornerShape(if (isExpressive) 32.dp else 28.dp) }
    val statusText = when {
        !isRouteReady && !isFeedReady -> tr("Caricamento percorso e fonti live…", "Loading route & live feeds…")
        !isRouteReady -> tr("Caricamento percorso e fermate…", "Loading route & stops…")
        !isFeedReady -> tr("Sincronizzazione mezzi live…", "Syncing live vehicles…")
        !isMapReady -> tr("Inizializzazione mappa…", "Initializing map…")
        else -> tr("Mappa pronta", "Map ready")
    }

    // On a line change the map is already there. Decided once, when the card appears: the map gets ready while it is open
    val isLineChange = remember { isMapReady }
    val title = if (isLineChange) tr("Cambio linea", "Switching line") else tr("Preparazione mappa", "Preparing map")

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isExpressive) {
                    Modifier.background(colorScheme.background.copy(alpha = 0.86f))
                } else {
                    Modifier.background(backdropBrush)
                },
            )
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
                    .then(if (shimmerBrush != null) Modifier.background(shimmerBrush) else Modifier),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (isExpressive) {
                        // Flagship Material 3 Expressive morphing organic polygon loader!
                        ExpressiveMorphingLoader(
                            size = 64.dp,
                            containerColor = colorScheme.primaryContainer,
                            indicatorColor = colorScheme.primary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (selectedLine.isNotBlank()) {
                            Box(
                                modifier = if (isExpressive && selectedLine.length <= 2) {
                                    Modifier
                                        .size(34.dp)
                                        .background(primaryAccent, ExpressiveCookie9Shape)
                                } else {
                                    Modifier
                                        .background(primaryAccent, RoundedCornerShape(999.dp))
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = lineDisplayName(selectedLine),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onPrimaryAccent,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextHero,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (!isExpressive && shimmerBrush != null) {
                        // Widget-style frosted glass shimmer preview block
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(18.dp))
                                .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(18.dp))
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val accent = if (done) liveEmerald else ToBusThemeTokens.primaryAccent
    val glassStepBg by animateColorAsState(
        targetValue = if (done) AccentEmerald.copy(alpha = 0.16f) else Color(0x14FFFFFF),
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "startup_step_bg_$label",
    )
    val glassStepTextColor by animateColorAsState(
        targetValue = if (done) TextPrimary else TextSubtitle,
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "startup_step_text_$label",
    )
    val glassStepBorderBrush = remember(done) {
        if (done) {
            liquidGlassTintedRimBrush(
                accent = AccentEmerald,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.50f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }
    Row(
        modifier = modifier
            .background(
                color = when {
                    isExpressive && done -> colorScheme.primaryContainer
                    isExpressive -> colorScheme.surfaceContainerHighest
                    else -> glassStepBg
                },
                shape = RoundedCornerShape(999.dp),
            )
            .then(
                if (isExpressive) {
                    Modifier
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                        .border(
                            width = 1.dp,
                            brush = glassStepBorderBrush,
                            shape = RoundedCornerShape(999.dp),
                        )
                },
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (isExpressive) colorScheme.onPrimaryContainer else liveEmerald,
                modifier = Modifier.size(14.dp),
            )
        } else if (isExpressive) {
            ExpressiveMorphingLoader(
                size = 14.dp,
                containerColor = Color.Transparent,
                indicatorColor = colorScheme.primary,
                showContainer = false,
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
            color = when {
                isExpressive && done -> colorScheme.onPrimaryContainer
                isExpressive -> TextSubtitle
                else -> glassStepTextColor
            },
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
    distanceMeters: Int? = null,
    directionLabel: String? = null,
    showFleetLabelWithDistance: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val amberInk = ToBusThemeTokens.amberInk
    val freshness = bus.freshness(nowMillis)
    val indicatorColor = when {
        health.isInDepot -> amberInk
        health.isOffRoute -> amberInk
        health.showBlockedWarningOnMap -> ToBusThemeTokens.redTextInk
        health.isAtTerminus -> directionAccent ?: ToBusThemeTokens.secondaryAccent
        freshness == VehicleFreshness.LIVE -> liveEmerald
        else -> amberInk
    }
    val statusTag: String? = when {
        health.isInDepot -> tr("Deposito", "Depot")
        health.isOffRoute -> tr("Fuori linea", "Off-route")
        health.isStuck -> health.stationarySeconds?.let {
            tr("Fermo ${formatCompactAge(it)}", "Stalled ${formatCompactAge(it)}")
        } ?: tr("Fermo", "Stalled")
        health.showBlockedWarningOnMap -> bus.gpsAgeSeconds(nowMillis)?.let {
            tr("GPS ${formatCompactAge(it)}", "GPS ${formatCompactAge(it)}")
        } ?: tr("GPS fermo", "GPS frozen")
        health.isAtTerminus -> tr("Capolinea", "Terminus")
        freshness != VehicleFreshness.LIVE -> bus.gpsAgeSeconds(nowMillis)?.let {
            formatCompactAge(it)
        }
        else -> null
    }

    val safeDistanceMeters = distanceMeters?.coerceAtLeast(0)
    val formattedDistance = remember(safeDistanceMeters) {
        safeDistanceMeters?.let(StopSearchGrouping::formatDistanceMeters)
    }
    val primaryText = formattedDistance ?: "#${bus.label}"
    val secondaryTag: String? = when {
        statusTag != null -> statusTag
        formattedDistance != null && showFleetLabelWithDistance && bus.label.isNotBlank() -> "#${bus.label}"
        else -> null
    }
    val secondaryIsStatus = statusTag != null
    val vehicleIcon = remember(bus.lineCode) { ToBusIcons.vehicleForLine(bus.lineCode) }
    val vehicleTypeWord = when {
        isTurinMetroLine(bus.lineCode) -> tr("Metro", "Metro")
        isTurinTramLine(bus.lineCode) -> tr("Tram", "Tram")
        else -> tr("Bus", "Bus")
    }
    val distanceA11y = formattedDistance?.let {
        tr("a $it da te", "$it away")
    }
    val directionA11y = directionLabel?.takeIf { it.isNotBlank() }?.let {
        tr("direzione $it", "towards $it")
    }
    val pillContentDescription = buildString {
        append(vehicleTypeWord)
        if (bus.label.isNotBlank()) {
            append(' ')
            append(bus.label)
        }
        if (distanceA11y != null) {
            append(", ")
            append(distanceA11y)
        }
        if (directionA11y != null) {
            append(", ")
            append(directionA11y)
        }
        if (statusTag != null) {
            append(", ")
            append(statusTag)
        }
    }
    val labelLargeStyle = MaterialTheme.typography.labelLarge
    val primaryTextStyle = remember(labelLargeStyle, formattedDistance != null) {
        if (formattedDistance != null) {
            labelLargeStyle.copy(fontFeatureSettings = "tnum")
        } else {
            labelLargeStyle
        }
    }

    val isDimmed = health.isInDepot || health.showBlockedWarningOnMap || health.isOffRoute
    val pillShape = RoundedCornerShape(999.dp)
    val interaction = remember { MutableInteractionSource() }

    if (isExpressive) {
        val busCorner by animateDpAsState(
            targetValue = if (isSelected) 12.dp else 22.dp,
            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
            label = "exp_bus_chip_corner_${bus.vehicleId}",
        )
        val expShape = RoundedCornerShape(busCorner)
        val chrome = expressiveMapControlChrome(
            tone = when {
                isSelected -> ExpressiveMapChromeTone.PRIMARY_SOLID
                isDimmed -> ExpressiveMapChromeTone.MUTED_NEUTRAL
                else -> ExpressiveMapChromeTone.NEUTRAL
            },
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = when {
                isSelected -> 9.dp
                isDimmed -> 5.dp
                else -> 7.dp
            },
        )
        val labelColor = when {
            isSelected -> colorScheme.onPrimary
            isDimmed -> colorScheme.onSurfaceVariant
            else -> colorScheme.onSurface
        }
        val targetBorderColor = when {
            !isSelected && !isDimmed && directionAccent != null ->
                lerp(chrome.borderColor, directionAccent, 0.58f)
            else -> chrome.borderColor
        }
        val targetBorderWidth = if (!isSelected && !isDimmed && directionAccent != null) {
            maxOf(chrome.borderWidth, 1.35.dp)
        } else {
            chrome.borderWidth
        }
        val animatedBg by animateColorAsState(
            targetValue = chrome.containerColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_bg_${bus.vehicleId}",
        )
        val animatedBorder by animateColorAsState(
            targetValue = targetBorderColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_border_${bus.vehicleId}",
        )
        val animatedLabel by animateColorAsState(
            targetValue = labelColor,
            animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
            label = "exp_bus_chip_label_${bus.vehicleId}",
        )
        Box(
            modifier = modifier
                .testTag("bus_chip_${bus.vehicleId}")
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = pillContentDescription
                    role = Role.Button
                    selected = isSelected
                }
                .glassInteractive(
                    interactionSource = interaction,
                    hapticKind = LightHapticKind.SELECT_BUS,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .shadow(elevation = chrome.shadowElevation, shape = expShape, clip = false)
                    .background(animatedBg, expShape)
                    .border(targetBorderWidth, animatedBorder, expShape)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .graphicsLayer { alpha = if (isDimmed && !isSelected) 0.84f else 1f },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val dotFill = directionAccent ?: indicatorColor
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .background(
                            color = dotFill,
                            shape = CircleShape,
                        )
                        .then(
                            if (isSelected) {
                                Modifier.border(1.25.dp, colorScheme.onPrimary, CircleShape)
                            } else if (!ToBusThemeTokens.isDarkSurface) {
                                Modifier.border(0.75.dp, colorScheme.outline.copy(alpha = 0.55f), CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
                Icon(
                    imageVector = vehicleIcon,
                    contentDescription = null,
                    tint = animatedLabel,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = primaryText,
                    style = primaryTextStyle,
                    color = animatedLabel,
                    maxLines = 1,
                )
                if (secondaryTag != null) {
                    val secondaryColor = when {
                        isSelected -> colorScheme.onPrimary.copy(alpha = 0.88f)
                        !secondaryIsStatus -> colorScheme.onSurfaceVariant
                        health.isAtTerminus -> colorScheme.onSurfaceVariant
                        else -> indicatorColor
                    }
                    Text(
                        text = "· $secondaryTag",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryColor,
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }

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
                topAlpha = when {
                    isSelected -> 0.72f
                    isDimmed -> 0.28f
                    isLightBasemap -> 0.40f
                    else -> 0.46f
                },
                midAlpha = if (isDimmed) 0.10f else 0.16f,
                bottomAlpha = if (isDimmed) 0.18f else 0.26f,
            )
            isSelected -> liquidGlassTintedRimBrush(
                accent = directionAccent,
                topWhiteAlpha = 0.85f,
                midAccentAlpha = 0.48f,
                bottomAccentAlpha = 0.82f,
            )
            else -> liquidGlassTintedRimBrush(
                accent = directionAccent,
                topWhiteAlpha = if (isDimmed) 0.26f else if (isLightBasemap) 0.42f else 0.48f,
                midAccentAlpha = if (isDimmed) 0.12f else 0.28f,
                bottomAccentAlpha = if (isDimmed) 0.18f else 0.46f,
            )
        }
    }
    val pillElevation by animateDpAsState(
        targetValue = if (isSelected) 9.dp else LiquidGlassElevation.MapChip,
        animationSpec = if (isReducedMotion) snap() else liquidGlassFastSpec(),
        label = "glass_bus_pill_elevation_${bus.vehicleId}",
    )

    Box(
        modifier = modifier
            .testTag("bus_chip_${bus.vehicleId}")
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = pillContentDescription
                role = Role.Button
                selected = isSelected
            }
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.SELECT_BUS,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .shadow(elevation = pillElevation, shape = pillShape, clip = false)
                .clip(pillShape)
                .then(
                    if (isRealGlass()) {
                        Modifier.realGlass({ 99.dp }, veil = Color(if (isSelected) 0xA010141F else 0x8C10141F))
                    } else {
                        Modifier
                            .background(smokedBaseBrush, pillShape)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, pillShape)
                    },
                )
                .background(glassTintBrush, pillShape)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = directionAccent ?: Color.White,
                )
                .border(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    brush = borderBrush,
                    shape = pillShape,
                )
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(
                        color = (directionAccent ?: indicatorColor).copy(
                            alpha = if (isDimmed && !isSelected) 0.72f else 1f,
                        ),
                        shape = CircleShape,
                    )
                    .border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = if (isSelected) 0.72f else 0.34f),
                        shape = CircleShape,
                    ),
            )
            Icon(
                imageVector = vehicleIcon,
                contentDescription = null,
                tint = if (isDimmed && !isSelected) TextSubtitle else TextPrimary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = primaryText,
                style = primaryTextStyle,
                color = if (isDimmed && !isSelected) TextSubtitle else TextPrimary,
                maxLines = 1,
            )
            if (secondaryTag != null) {
                Text(
                    text = "· $secondaryTag",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (secondaryIsStatus) indicatorColor else TextSubtitle,
                    maxLines = 1,
                )
            }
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val hasLineAlert = lineAlertCategory != null
    val lineStyle = remember(lineAlertCategory, isDarkSurface) {
        lineAlertCategory?.visualStyle(isDarkSurface = isDarkSurface)
    }
    val interaction = remember { MutableInteractionSource() }
    val expressiveBell = remember(lineAlertCategory, isDarkSurface, colorScheme) {
        lineAlertCategory?.expressiveBellColors(
            isDarkSurface = isDarkSurface,
            errorContainer = colorScheme.errorContainer,
            onErrorContainer = colorScheme.onErrorContainer,
            error = colorScheme.error,
            onError = colorScheme.onError,
        )
    }
    val neutralBellChrome = expressiveMapControlChrome(
        tone = if (hasUnreadGeneralAlerts) {
            ExpressiveMapChromeTone.TERTIARY_TONAL
        } else {
            ExpressiveMapChromeTone.NEUTRAL
        },
        isLightBasemap = isLightBasemap,
        shadowElevationOverride = 8.dp,
    )
    val expressiveAlertContainer = expressiveBell?.container ?: neutralBellChrome.containerColor
    val expressiveAlertBorder = if (expressiveBell != null) {
        expressiveBell.onContainer.copy(alpha = if (isDarkSurface) 0.40f else 0.28f)
    } else {
        neutralBellChrome.borderColor
    }
    val expressiveAlertOnContainer = when {
        expressiveBell != null -> expressiveBell.onContainer
        hasUnreadGeneralAlerts -> colorScheme.onTertiaryContainer
        else -> lerp(colorScheme.onSurface, colorScheme.onSurfaceVariant, 0.25f)
    }
    val glassIconTint by animateColorAsState(
        targetValue = when {
            lineStyle != null -> lineStyle.softText
            hasUnreadGeneralAlerts -> TextPrimary.copy(alpha = 0.92f)
            else -> TextSubtitle
        },
        animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
        label = "glass_alerts_icon_tint",
    )
    val iconTint = if (isExpressive) expressiveAlertOnContainer else glassIconTint

    var displayedBadgeCount by remember { mutableIntStateOf(badgeCount.coerceAtLeast(1)) }
    if (badgeCount > 0) {
        displayedBadgeCount = badgeCount
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = LightHapticKind.SHEET_OPEN,
                onClick = onClick,
            )
            .testTag("gtt_alerts_button"),
        contentAlignment = Alignment.Center,
    ) {
        val buttonBoxModifier = if (isExpressive) {
            val pressed by interaction.collectIsPressedAsState()
            val expressiveCorner by animateDpAsState(
                targetValue = if (pressed || hasLineAlert) 12.dp else 23.dp,
                animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                label = "alerts_btn_corner",
            )
            val animatedContainer by animateColorAsState(
                targetValue = expressiveAlertContainer,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "alerts_btn_container",
            )
            val animatedBorder by animateColorAsState(
                targetValue = expressiveAlertBorder,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "alerts_btn_border",
            )
            val expressiveShape = RoundedCornerShape(expressiveCorner)
            Modifier
                .size(46.dp)
                .shadow(elevation = neutralBellChrome.shadowElevation, shape = expressiveShape, clip = false)
                .background(
                    color = animatedContainer,
                    shape = expressiveShape,
                )
                .border(
                    width = neutralBellChrome.borderWidth,
                    color = animatedBorder,
                    shape = expressiveShape,
                )
        } else {
            val bgBrush = remember(lineStyle, isLightBasemap) {
                val neutralFill = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill
                if (lineStyle != null) {
                    Brush.verticalGradient(listOf(lineStyle.bellGradientTop, lineStyle.bellGradientBottom))
                } else {
                    Brush.verticalGradient(listOf(neutralFill, neutralFill))
                }
            }
            val borderBrush = remember(lineStyle, hasUnreadGeneralAlerts) {
                when {
                    lineStyle != null -> liquidGlassTintedRimBrush(
                        accent = lineStyle.accent,
                        topWhiteAlpha = 0.56f,
                        midAccentAlpha = 0.48f,
                        bottomAccentAlpha = 0.90f,
                    )
                    hasUnreadGeneralAlerts -> liquidGlassRimBrush(topAlpha = 0.58f, midAlpha = 0.22f, bottomAlpha = 0.36f)
                    else -> liquidGlassRimBrush(topAlpha = 0.48f, midAlpha = 0.16f, bottomAlpha = 0.28f)
                }
            }
            Modifier
                .size(44.dp)
                .shadow(elevation = LiquidGlassElevation.MapCircleButton, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .glassOr(if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill)
                .background(bgBrush, CircleShape, alpha = if (lineStyle != null) 0.55f else 0f)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = lineStyle?.accent ?: Color.White,
                )
                .border(
                    width = if (hasLineAlert) 1.5.dp else 1.dp,
                    brush = borderBrush,
                    shape = CircleShape,
                )
        }
        Box(
            modifier = buttonBoxModifier,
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
            enter = if (isReducedMotion) {
                EnterTransition.None
            } else {
                scaleIn(
                    initialScale = 0.6f,
                    animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                ) + fadeIn(tween(140))
            },
            exit = if (isReducedMotion) {
                ExitTransition.None
            } else {
                scaleOut(
                    targetScale = 0.6f,
                    animationSpec = tween(120),
                ) + fadeOut(tween(110))
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp),
        ) {
            val useLineBadgeColors = isLineAlertBadge && lineStyle != null
            val dotColor = when {
                isExpressive && useLineBadgeColors && expressiveBell != null -> expressiveBell.badgeContainer
                useLineBadgeColors -> lineStyle.accent
                isExpressive -> colorScheme.primary
                else -> Color(0xFF334155)
            }
            val badgeTextColor = when {
                isExpressive && useLineBadgeColors && expressiveBell != null -> expressiveBell.onBadge
                useLineBadgeColors -> lineStyle.onAccentInk
                isExpressive -> colorScheme.onPrimary
                else -> Color(0xFFE2E8F0)
            }
            Box(
                modifier = when {
                    isExpressive && displayedBadgeCount > 9 -> {
                        Modifier
                            .defaultMinSize(minWidth = 24.dp, minHeight = 20.dp)
                            .background(dotColor, RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                            .testTag("gtt_alerts_unread_badge")
                    }
                    isExpressive -> {
                        Modifier
                            .size(21.dp)
                            .background(dotColor, ExpressiveSoftBurstShape)
                            .testTag("gtt_alerts_unread_badge")
                    }
                    else -> {
                        Modifier
                            .background(dotColor, CircleShape)
                            .border(
                                width = 1.dp,
                                color = if (useLineBadgeColors) Color(0xFF0A0A0E) else Color(0x66FFFFFF),
                                shape = CircleShape,
                            )
                            .padding(horizontal = if (displayedBadgeCount > 9) 4.dp else 5.dp, vertical = 1.dp)
                            .testTag("gtt_alerts_unread_badge")
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (displayedBadgeCount > 9) "9+" else "$displayedBadgeCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeTextColor,
                    maxLines = 1,
                    softWrap = false,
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interaction = remember { MutableInteractionSource() }
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val iconTint by animateColorAsState(
        targetValue = when {
            isExpressive && isEnabled -> colorScheme.onPrimary
            isExpressive -> lerp(colorScheme.onSurface, colorScheme.onSurfaceVariant, 0.25f)
            isEnabled -> secondaryAccent
            else -> TextPrimary.copy(alpha = 0.88f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "gps_icon_tint",
    )

    val locatingAlphaState: State<Float>? = if (isLocating && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "gps_locating_pulse")
        transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 700),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "gps_locating_alpha",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(
                interactionSource = interaction,
                hapticKind = if (isEnabled) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                onClick = onClick,
            )
            .testTag("user_location_button"),
        contentAlignment = Alignment.Center,
    ) {
        val locationBoxModifier = if (isExpressive) {
            val pressed by interaction.collectIsPressedAsState()
            val expressiveCorner by animateDpAsState(
                targetValue = if (pressed || isEnabled) 12.dp else 23.dp,
                animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
                label = "gps_btn_corner",
            )
            val expressiveShape = RoundedCornerShape(expressiveCorner)
            val gpsChrome = expressiveMapControlChrome(
                tone = if (isEnabled) {
                    ExpressiveMapChromeTone.PRIMARY_SOLID
                } else {
                    ExpressiveMapChromeTone.NEUTRAL
                },
                isLightBasemap = isLightBasemap,
                shadowElevationOverride = 8.dp,
            )
            val animatedGpsBg by animateColorAsState(
                targetValue = gpsChrome.containerColor,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "gps_btn_bg",
            )
            val animatedGpsBorder by animateColorAsState(
                targetValue = gpsChrome.borderColor,
                animationSpec = if (isReducedMotion) snap() else expressiveDefaultEffects(),
                label = "gps_btn_border",
            )
            Modifier
                .size(46.dp)
                .shadow(elevation = gpsChrome.shadowElevation, shape = expressiveShape, clip = false)
                .background(
                    color = animatedGpsBg,
                    shape = expressiveShape,
                )
                .border(
                    width = gpsChrome.borderWidth,
                    color = animatedGpsBorder,
                    shape = expressiveShape,
                )
        } else {
            val activeAlpha by animateFloatAsState(
                targetValue = if (isEnabled) 1f else 0f,
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "gps_active_alpha",
            )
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
                glassRim(
                    lit = secondaryAccent.copy(alpha = 0.90f),
                    side = Color.White.copy(alpha = 0.22f),
                    thrown = secondaryAccent.copy(alpha = 0.56f),
                )
            }
            Modifier
                .size(44.dp)
                .shadow(elevation = LiquidGlassElevation.MapCircleButton, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .glassOr(baseFill)
                .then(
                    if (activeSheenBrush != null) {
                        Modifier.background(activeSheenBrush, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = if (isEnabled) secondaryAccent else Color.White,
                )
                .border(
                    width = if (isEnabled) 1.35.dp else 1.dp,
                    brush = if (isEnabled) activeRimBrush else inactiveRimBrush,
                    shape = CircleShape,
                )
        }
        Box(
            modifier = locationBoxModifier,
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = ToBusIcons.MyLocation,
                contentDescription = stringResource(R.string.cd_user_location),
                tint = iconTint,
                modifier = Modifier
                    .size(19.dp)
                    .graphicsLayer {
                        alpha = locatingAlphaState?.value ?: if (isLocating) 0.78f else 1f
                    },
            )
        }
    }
}

/** Steps of the whole refresh ring: about half a dp each, too small to be seen one by one. */
private const val REFRESH_RING_STEPS = 270f

/**
 * Fills the gaps between two values of the countdown to the next refresh, which come once a second. This runs all the
 * time the map is open: an animation would redraw at every frame (60-120 a second) an end that moves by a few pixels.
 */
@Composable
internal fun rememberRefreshRingProgress(target: Float, isSmooth: Boolean): State<Float> {
    val shown = remember { mutableFloatStateOf(target) }
    LaunchedEffect(target, isSmooth) {
        val from = shown.floatValue
        val steps = (abs(target - from) * REFRESH_RING_STEPS).roundToInt()
        // A big step back is a new countdown
        if (isSmooth && steps > 1 && target >= from - 0.12f) {
            for (step in 1 until steps) {
                delay(960L / steps)
                shown.floatValue = from + (target - from) * step / steps
            }
            delay(960L / steps)
        }
        shown.floatValue = target
    }
    return shown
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val progress by pollProgressFlow.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val fillColor = when {
        isExpressive -> colorScheme.surfaceContainerHigh
        isLightBasemap -> OverlayPillLightMapFill
        else -> OverlayPillFill
    }
    val smoothProgress = rememberRefreshRingProgress(clampedProgress, isSmooth = isForegroundActive && !isReducedMotion)

    if (isExpressive) {
        val pressed by interaction.collectIsPressedAsState()
        val refreshCorner by animateDpAsState(
            targetValue = if (pressed || isRefreshing) 13.dp else 23.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "exp_refresh_corner",
        )
        val expShape = RoundedCornerShape(refreshCorner)
        val refreshChrome = expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 8.dp,
        )
        Box(
            modifier = modifier
                .size(48.dp)
                .glassInteractive(interaction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .shadow(elevation = refreshChrome.shadowElevation, shape = expShape, clip = false)
                    .background(refreshChrome.containerColor, expShape)
                    .border(refreshChrome.borderWidth, refreshChrome.borderColor, expShape),
                contentAlignment = Alignment.Center,
            ) {
                if (isRefreshing) {
                    ExpressiveMorphingLoader(
                        size = 32.dp,
                        containerColor = Color.Transparent,
                        indicatorColor = colorScheme.primary,
                        showContainer = false,
                    )
                } else {
                    ExpressiveWavyRingProgress(
                        progressProvider = { smoothProgress.value.coerceAtLeast(0.18f) },
                        activeColor = colorScheme.primary,
                        trackColor = colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                        strokeWidth = 2.8.dp,
                        amplitude = 1.4.dp,
                        waveCycles = 9,
                        animateWave = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_map),
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        return
    }

    val rotationState: State<Float>? = if (isRefreshing && isForegroundActive && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "refresh_icon_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "refresh_spin_angle",
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .glassInteractive(interaction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val secondaryAccent = ToBusThemeTokens.secondaryAccent
        val refreshIconTint by animateColorAsState(
            targetValue = if (isRefreshing) secondaryAccent else TextPrimary,
            animationSpec = if (isReducedMotion) snap() else liquidGlassEffectsSpec(),
            label = "glass_refresh_icon_tint",
        )
        val trackRimColor = Color.White.copy(alpha = 0.20f)
        val sweepColor = Color.White.copy(alpha = 0.88f)
        val tipColor = Color.White.copy(alpha = 0.94f)
        Box(
            modifier = Modifier
                .size(44.dp)
                .shadow(elevation = LiquidGlassElevation.MapCircleButton, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .glassOr(fillColor)
                .liquidGlassSpecularPress(
                    interactionSource = interaction,
                    tint = if (isRefreshing) secondaryAccent else Color.White,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = 2.dp.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(
                    width = size.width - strokePx,
                    height = size.height - strokePx,
                )
                drawArc(
                    color = trackRimColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (isRefreshing) {
                    val rotation = rotationState?.value ?: 0f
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
                        color = tipColor,
                        startAngle = -90f + rotation + 92f,
                        sweepAngle = 42f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                } else {
                    val sweep = smoothProgress.value * 360f
                    if (sweep > 0.5f) {
                        drawArc(
                            color = sweepColor,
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
                tint = refreshIconTint,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = rotationState?.value ?: 0f },
            )
        }
    }
}

/** Real glass where the phone can draw it, else the smoked one filled with [fill]. */
@Composable
private fun Modifier.glassOr(fill: Color): Modifier = if (isRealGlass()) {
    this.realGlass({ 99.dp })
} else {
    background(fill, CircleShape).background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
}
