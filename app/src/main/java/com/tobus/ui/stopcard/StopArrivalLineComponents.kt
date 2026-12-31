package com.tobus.ui.stopcard

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.headsignBesideLineBadge
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.rowHeadsign
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.servicealerts.LineNoticeMark
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal object StopArrivalHapticGuard {
    private const val SUPPRESS_WINDOW_MS = 1_500L

    @Volatile
    var lastConfirmHapticAtMillis: Long = 0L

    fun markConfirmHaptic() {
        lastConfirmHapticAtMillis = SystemClock.uptimeMillis()
    }

    fun shouldSuppressToggleOnHaptic(): Boolean {
        val last = lastConfirmHapticAtMillis
        if (last <= 0L) return false
        val elapsed = SystemClock.uptimeMillis() - last
        return elapsed in 0L..SUPPRESS_WINDOW_MS
    }
}

@Composable
internal fun StopArrivalLineCard(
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
    onOpenTimetableClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit = { _, _, _ -> },
    onArrivalTap: (StopArrival, Int) -> Unit,
    /** Suspension or detour of this line in force today, if any. */
    notice: ServiceAlertInfo? = null,
    indexInList: Int = 0,
    totalLineCount: Int = 1,
    highlightQuickAlertBell: Boolean = false,
    playHaptics: Boolean = true,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val isTrackedLine = lineCode.equals(selectedLine, ignoreCase = true)
    val headsign = rowHeadsign(lineArrivals)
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
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val cardShape = if (isExpressive) {
        expressiveGroupedShape(
            index = indexInList,
            count = totalLineCount,
            outerRadius = 22.dp,
            innerRadius = 8.dp,
        )
    } else {
        RoundedCornerShape(16.dp)
    }
    val expressiveCardBg = when {
        !isExpressive -> Color.Unspecified
        isDarkSurface && isTrackedLine -> lerp(colorScheme.surfaceContainerHighest, colorScheme.primaryContainer, 0.18f)
        isDarkSurface -> colorScheme.surfaceContainerHigh
        isTrackedLine -> lerp(colorScheme.surfaceContainerHigh, colorScheme.primaryContainer, 0.20f)
        else -> colorScheme.surfaceContainerLow
    }
    val expressiveCardBorderColor = when {
        !isExpressive -> Color.Transparent
        isTrackedLine -> colorScheme.primary.copy(alpha = if (isDarkSurface) 0.42f else 0.36f)
        else -> colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.36f else 0.40f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isExpressive) {
                    Modifier
                        .background(
                            color = expressiveCardBg,
                            shape = cardShape,
                        )
                        .border(
                            width = if (isTrackedLine) 1.dp else 0.85.dp,
                            color = expressiveCardBorderColor,
                            shape = cardShape,
                        )
                } else {
                    val glassLineRim = remember(isTrackedLine, badgeAccent) {
                        if (isTrackedLine) {
                            liquidGlassTintedRimBrush(
                                accent = badgeAccent,
                                topWhiteAlpha = 0.56f,
                                midAccentAlpha = 0.30f,
                                bottomAccentAlpha = 0.48f,
                            )
                        } else {
                            LiquidGlassBrushes.SubtleRowRimBrush
                        }
                    }
                    Modifier
                        .clip(cardShape)
                        .background(lineCardBaseBrush, cardShape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, cardShape)
                        .then(
                            if (lineCardTintBrush != null) {
                                Modifier.background(lineCardTintBrush, cardShape)
                            } else {
                                Modifier
                            },
                        )
                        .border(
                            width = 1.dp,
                            brush = glassLineRim,
                            shape = cardShape,
                        )
                },
            )
            .padding(
                start = if (isExpressive) 13.dp else 12.dp,
                end = if (isExpressive) 8.dp else 6.dp,
                top = if (isExpressive) 8.dp else 2.dp,
                bottom = if (isExpressive) 12.dp else 10.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (isExpressive) 8.dp else 3.dp),
    ) {
        // An alert follows one direction only: from a time that may go either way it could announce the wrong vehicles.
        // The rows of the line with a sure destination keep their bell.
        val isDestinationUnsure = lineArrivals.any { it.otherPossibleHeadsign != null }
        val supportsLiveQuickAlert = !isDestinationUnsure && !GtfsRtProtobufParser.isNonLiveTrackedLine(lineCode)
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

        // Line header row + quick one-shot alert bell (keep 48dp min height even when bell is hidden
        // on Metro/non-live lines so vertical rhythm and padding match bus/tram cards identically)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val useExpressiveSquircleLine = isExpressive && lineCode.length <= 2
            Box(
                modifier = if (useExpressiveSquircleLine) {
                    Modifier
                        .size(28.dp)
                        .background(
                            color = if (isTrackedLine) colorScheme.primary else colorScheme.secondaryContainer,
                            shape = ExpressiveSquircleShape,
                        )
                } else {
                    Modifier
                        .background(
                            color = when {
                                isExpressive && isTrackedLine -> colorScheme.primary
                                isExpressive -> colorScheme.secondaryContainer
                                isTrackedLine -> badgeAccent
                                else -> Color(0x28FFFFFF)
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
                                        width = 0.75.dp,
                                        color = Color.White.copy(alpha = if (isTrackedLine) 0.34f else 0.18f),
                                        shape = RoundedCornerShape(999.dp),
                                    )
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = lineDisplayName(lineCode),
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        isExpressive && isTrackedLine -> colorScheme.onPrimary
                        isExpressive -> colorScheme.onSecondaryContainer
                        isTrackedLine -> onBadgeAccent
                        else -> TextPrimary
                    },
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (!headsign.isNullOrBlank()) {
                Text(
                    text = "→ ${headsignBesideLineBadge(lineCode, headsign)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (supportsLiveQuickAlert) 0.dp else 6.dp),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            if (notice != null) {
                LineNoticeMark(notice, lineCode, playHaptics) {
                    onOpenTimetableClick(lineCode, headsign.takeUnless { isDestinationUnsure }, lineArrivals)
                }
            }

            LineTimetableButton(lineCode, playHaptics) {
                onOpenTimetableClick(lineCode, headsign.takeUnless { isDestinationUnsure }, lineArrivals)
            }

            if (supportsLiveQuickAlert) {
                val isReducedMotion = LocalToBusReducedMotion.current
                val primaryAccent = ToBusThemeTokens.primaryAccent
                val bellAccent by animateColorAsState(
                    targetValue = when {
                        isOneShotLive -> liveEmerald
                        activeOneShot != null -> primaryAccent
                        else -> TextSubtitle
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_accent",
                )
                val bellStatusText = when {
                    isOneShotLive -> tr("Attivo", "Active")
                    activeOneShot != null -> {
                        if (nowMillis < activeOneShot.oneShotStartEpochMillis) {
                            val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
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
                        "Gestisci avviso rapido linea ${lineDisplayName(lineCode)}",
                        "Manage quick alert for line ${lineDisplayName(lineCode)}",
                    )
                } else {
                    tr(
                        "Avviso rapido per linea ${lineDisplayName(lineCode)}",
                        "Quick alert for line ${lineDisplayName(lineCode)}",
                    )
                }
                val view = LocalView.current
                val isOneShotActive = activeOneShot != null
                var wasOneShotActive by remember(stop.stopId, lineCode) { mutableStateOf(isOneShotActive) }
                val bellIconBounceScale = remember(stop.stopId, lineCode) { Animatable(1f) }
                val bellIconRingDeg = remember(stop.stopId, lineCode) { Animatable(0f) }
                LaunchedEffect(stop.stopId, lineCode, isOneShotActive, isReducedMotion) {
                    if (!wasOneShotActive && isOneShotActive) {
                        if (playHaptics && !StopArrivalHapticGuard.shouldSuppressToggleOnHaptic()) {
                            performLightHaptic(view, LightHapticKind.TOGGLE_ON)
                        }
                        if (!isReducedMotion) {
                            try {
                                delay(60)
                                bellIconBounceScale.snapTo(1f)
                                bellIconRingDeg.snapTo(0f)
                                coroutineScope {
                                    launch {
                                        bellIconBounceScale.animateTo(
                                            targetValue = 1.26f,
                                            animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                                        )
                                        bellIconBounceScale.animateTo(
                                            targetValue = 1f,
                                            animationSpec = spring(dampingRatio = 0.45f, stiffness = 540f),
                                        )
                                    }
                                    launch {
                                        bellIconRingDeg.animateTo(
                                            targetValue = 15f,
                                            animationSpec = tween(durationMillis = 65, easing = FastOutSlowInEasing),
                                        )
                                        bellIconRingDeg.animateTo(
                                            targetValue = -11f,
                                            animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                                        )
                                        bellIconRingDeg.animateTo(
                                            targetValue = 6f,
                                            animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                                        )
                                        bellIconRingDeg.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(durationMillis = 85, easing = FastOutSlowInEasing),
                                        )
                                    }
                                }
                            } finally {
                                bellIconBounceScale.snapTo(1f)
                                bellIconRingDeg.snapTo(0f)
                            }
                        }
                    } else if (!isOneShotActive) {
                        bellIconBounceScale.snapTo(1f)
                        bellIconRingDeg.snapTo(0f)
                    }
                    wasOneShotActive = isOneShotActive
                }

                val highlightAccent = if (isExpressive) colorScheme.primary else badgeAccent
                val showStatusLabel = isOneShotActive && bellStatusText != null
                var lastBellStatusText by remember(stop.stopId, lineCode) {
                    mutableStateOf(bellStatusText.orEmpty())
                }
                if (bellStatusText != null) {
                    lastBellStatusText = bellStatusText
                }

                val haloVisibility by animateFloatAsState(
                    targetValue = if (highlightQuickAlertBell && !isOneShotActive && !isReducedMotion) 1f else 0f,
                    animationSpec = if (isReducedMotion) {
                        snap()
                    } else if (isOneShotActive) {
                        tween(durationMillis = 160)
                    } else {
                        tween(durationMillis = 220, delayMillis = 60)
                    },
                    label = "quick_bell_halo_visibility",
                )
                val ringProgressState: State<Float> = if (
                    highlightQuickAlertBell &&
                    !isReducedMotion &&
                    (!isOneShotActive || haloVisibility > 0.01f)
                ) {
                    val infinite = rememberInfiniteTransition(label = "highlight_bell_ring")
                    infinite.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1_800, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                        label = "highlight_bell_ring_progress",
                    )
                } else {
                    remember { mutableFloatStateOf(0f) }
                }

                val pillBgColor by animateColorAsState(
                    targetValue = when {
                        isOneShotActive -> bellAccent.copy(alpha = 0.18f)
                        highlightQuickAlertBell -> highlightAccent.copy(alpha = 0.18f)
                        else -> Color.Transparent
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_pill_bg",
                )
                val pillBorderColor by animateColorAsState(
                    targetValue = when {
                        isOneShotActive -> bellAccent.copy(alpha = if (isExpressive) 0.58f else 0.54f)
                        highlightQuickAlertBell -> highlightAccent.copy(alpha = 0.86f)
                        else -> Color.Transparent
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_pill_border",
                )
                val pillBorderWidth by animateDpAsState(
                    targetValue = when {
                        isOneShotActive -> 1.dp
                        highlightQuickAlertBell -> 1.25.dp
                        else -> 0.dp
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_pill_border_w",
                )
                val activeGlassSheenAlpha by animateFloatAsState(
                    targetValue = if (!isExpressive && isOneShotActive) 1f else 0f,
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_glass_sheen",
                )
                val bellIconTint by animateColorAsState(
                    targetValue = when {
                        isOneShotActive -> bellAccent
                        highlightQuickAlertBell -> highlightAccent
                        else -> TextSubtitle.copy(alpha = 0.68f)
                    },
                    animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
                    label = "quick_bell_icon_tint",
                )
                val pillPaddingStart by animateDpAsState(
                    targetValue = if (showStatusLabel) 9.dp else 7.dp,
                    animationSpec = if (isReducedMotion) {
                        snap()
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 500f)
                    },
                    label = "quick_bell_pad_start",
                )
                val pillPaddingEnd by animateDpAsState(
                    targetValue = if (showStatusLabel) 10.dp else 7.dp,
                    animationSpec = if (isReducedMotion) {
                        snap()
                    } else {
                        spring(dampingRatio = 0.84f, stiffness = 500f)
                    },
                    label = "quick_bell_pad_end",
                )
                val activeBellRim = remember(bellAccent) {
                    liquidGlassTintedRimBrush(
                        accent = bellAccent,
                        topWhiteAlpha = 0.56f,
                        midAccentAlpha = 0.36f,
                        bottomAccentAlpha = 0.58f,
                    )
                }

                // Single unified 30.dp-tall morphing capsule anchored to CenterEnd:
                // zero height jump, zero TopStart snap, and crisp unclipped vector halo behind the pill.
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(
                            bellInteraction,
                            hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                        ) {
                            onQuickAlertLineClick(lineCode, headsign, lineArrivals)
                        }
                        .testTag("quick_alert_line_${lineCode}_button"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Row(
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .height(30.dp)
                            .drawBehind {
                                val cornerR = size.height * 0.5f
                                val cornerRadius = CornerRadius(cornerR, cornerR)

                                // Unclipped vector ripple ring centered on the stationary right circle
                                if (haloVisibility > 0.01f && !isReducedMotion) {
                                    val p = ringProgressState.value
                                    val haloCenter = Offset(size.width - cornerR, cornerR)
                                    val ringRadius = cornerR + p * 5.dp.toPx()
                                    val fadeIn = (p / 0.18f).coerceIn(0f, 1f)
                                    val fadeOut = (1f - ((p - 0.18f) / 0.82f).coerceIn(0f, 1f))
                                    val ringAlpha = fadeIn * fadeOut * fadeOut * 0.72f * haloVisibility
                                    if (ringAlpha > 0.005f) {
                                        val strokePx = (1.45f - p * 0.5f).dp.toPx()
                                        drawCircle(
                                            color = highlightAccent.copy(alpha = ringAlpha),
                                            radius = ringRadius,
                                            center = haloCenter,
                                            style = Stroke(width = strokePx),
                                        )
                                    }
                                }

                                // Unified capsule fill
                                if (pillBgColor.alpha > 0.005f) {
                                    drawRoundRect(
                                        color = pillBgColor,
                                        cornerRadius = cornerRadius,
                                    )
                                }
                                // Liquid Glass top specular sheen (fades smoothly with active state)
                                if (activeGlassSheenAlpha > 0.005f) {
                                    drawRoundRect(
                                        brush = LiquidGlassBrushes.PillSpecularSheenBrush,
                                        alpha = activeGlassSheenAlpha,
                                        cornerRadius = cornerRadius,
                                    )
                                }
                                // Crisp inset border (blends tinted glass rim cleanly in Liquid Glass mode)
                                val borderPx = pillBorderWidth.toPx()
                                if (borderPx > 0.1f && pillBorderColor.alpha > 0.005f) {
                                    val half = borderPx * 0.5f
                                    val insetCorner = (cornerR - half).coerceAtLeast(0f)
                                    val insetSize = Size(
                                        width = (size.width - borderPx).coerceAtLeast(0f),
                                        height = (size.height - borderPx).coerceAtLeast(0f),
                                    )
                                    if (activeGlassSheenAlpha > 0.005f) {
                                        if (activeGlassSheenAlpha < 0.995f) {
                                            drawRoundRect(
                                                color = pillBorderColor,
                                                topLeft = Offset(half, half),
                                                size = insetSize,
                                                cornerRadius = CornerRadius(insetCorner, insetCorner),
                                                alpha = 1f - activeGlassSheenAlpha,
                                                style = Stroke(width = borderPx),
                                            )
                                        }
                                        drawRoundRect(
                                            brush = activeBellRim,
                                            topLeft = Offset(half, half),
                                            size = insetSize,
                                            cornerRadius = CornerRadius(insetCorner, insetCorner),
                                            alpha = activeGlassSheenAlpha,
                                            style = Stroke(width = borderPx),
                                        )
                                    } else {
                                        drawRoundRect(
                                            color = pillBorderColor,
                                            topLeft = Offset(half, half),
                                            size = insetSize,
                                            cornerRadius = CornerRadius(insetCorner, insetCorner),
                                            style = Stroke(width = borderPx),
                                        )
                                    }
                                }
                            }
                            .padding(start = pillPaddingStart, end = pillPaddingEnd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isOneShotActive) {
                                ToBusIcons.NotificationsActive
                            } else {
                                ToBusIcons.NotificationsNone
                            },
                            contentDescription = bellContentDescription,
                            tint = bellIconTint,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer {
                                    val s = if (isOneShotActive) bellIconBounceScale.value else 1f
                                    scaleX = s
                                    scaleY = s
                                    rotationZ = if (isOneShotActive) {
                                        bellIconRingDeg.value
                                    } else if (haloVisibility > 0.01f && !isReducedMotion) {
                                        val p = ringProgressState.value
                                        val swingDeg = when {
                                            p < 0.08f -> (p / 0.08f) * 9f
                                            p < 0.16f -> 9f - ((p - 0.08f) / 0.08f) * 16f
                                            p < 0.24f -> -7f + ((p - 0.16f) / 0.08f) * 10f
                                            p < 0.31f -> 3f - ((p - 0.24f) / 0.07f) * 3f
                                            else -> 0f
                                        }
                                        swingDeg * haloVisibility
                                    } else {
                                        0f
                                    }
                                    transformOrigin = TransformOrigin(0.5f, 0.14f)
                                },
                        )
                        AnimatedVisibility(
                            visible = showStatusLabel,
                            enter = if (isReducedMotion) {
                                EnterTransition.None
                            } else {
                                fadeIn(tween(durationMillis = 150, delayMillis = 45)) +
                                    expandHorizontally(
                                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 500f),
                                        expandFrom = Alignment.Start,
                                    )
                            },
                            exit = if (isReducedMotion) {
                                ExitTransition.None
                            } else {
                                fadeOut(tween(durationMillis = 95)) +
                                    shrinkHorizontally(
                                        animationSpec = spring(dampingRatio = 0.88f, stiffness = 540f),
                                        shrinkTowards = Alignment.Start,
                                    )
                            },
                        ) {
                            Text(
                                text = lastBellStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = bellAccent,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Horizontal clickable chips: Minutes + Exact Clock + Live / Stimato -> tap to locate bus!
        val arrivalsScrollState = rememberScrollState()
        val isArrivalsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val canScrollBackState = remember(arrivalsScrollState) {
            derivedStateOf { arrivalsScrollState.canScrollBackward }
        }
        val canScrollFwdState = remember(arrivalsScrollState) {
            derivedStateOf { arrivalsScrollState.canScrollForward }
        }
        val hasArrivalsEdgeFade by remember(canScrollBackState, canScrollFwdState) {
            derivedStateOf { canScrollBackState.value || canScrollFwdState.value }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasArrivalsEdgeFade) {
                        Modifier
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithCache {
                                val leftFadePx = 16.dp.toPx()
                                val rightFadePx = 22.dp.toPx()
                                val leftBrush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, Color.Black),
                                    startX = 0f,
                                    endX = leftFadePx,
                                )
                                val rightBrush = Brush.horizontalGradient(
                                    colors = listOf(Color.Black, Color.Transparent),
                                    startX = (size.width - rightFadePx).coerceAtLeast(0f),
                                    endX = size.width,
                                )
                                onDrawWithContent {
                                    drawContent()
                                    val fadeLeft = if (isArrivalsRtl) canScrollFwdState.value else canScrollBackState.value
                                    val fadeRight = if (isArrivalsRtl) canScrollBackState.value else canScrollFwdState.value
                                    if (fadeLeft && size.width > leftFadePx) {
                                        drawRect(
                                            brush = leftBrush,
                                            topLeft = Offset.Zero,
                                            size = Size(leftFadePx, size.height),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                    if (fadeRight && size.width > rightFadePx) {
                                        drawRect(
                                            brush = rightBrush,
                                            topLeft = Offset(size.width - rightFadePx, 0f),
                                            size = Size(rightFadePx, size.height),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                }
                            }
                    } else {
                        Modifier
                    },
                )
                .horizontalScroll(arrivalsScrollState)
                .padding(end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            lineArrivals.forEachIndexed { indexInLine, arrival ->
                StopArrivalChipItem(
                    lineCode = lineCode,
                    indexInLine = indexInLine,
                    arrival = arrival,
                    nowMillis = nowMillis,
                    clockFormat = clockFormat,
                    playHaptics = playHaptics,
                    onClick = { onArrivalTap(arrival, indexInLine) },
                )
            }
        }
    }
}

/**
 * The day's timetable, always on screen in the heading of the line. It was the last chip of the arrivals: with three or
 * more of them it sat past the edge, and nothing said it was there (line 4 at Porta Nuova, 27/12/2026).
 */
@Composable
private fun LineTimetableButton(
    lineCode: String,
    playHaptics: Boolean,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember(lineCode) { MutableInteractionSource() }
    val description = "${stringResource(R.string.cd_open_line_timetable)} ${lineDisplayName(lineCode)}"
    val ink = if (isExpressive) colorScheme.onSurfaceVariant else TextPrimary.copy(alpha = 0.90f)
    val shape = RoundedCornerShape(999.dp)
    // With larger text the destination needs the room more than the word ("Via Bert…" at 1.3 on 360 dp): the clock stays
    val showLabel = LocalDensity.current.fontScale < 1.2f
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .glassInteractive(
                interactionSource,
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                onClick = onClick,
            )
            .semantics { contentDescription = description }
            .testTag("line_timetable_chip_$lineCode"),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(shape)
                .background(if (isExpressive) colorScheme.surfaceContainerLowest else Color(0x9C151B28), shape)
                .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush, shape))
                .liquidGlassSpecularPress(interactionSource)
                .border(
                    width = 0.85.dp,
                    color = if (isExpressive) colorScheme.outlineVariant.copy(alpha = 0.52f) else Color(0x32FFFFFF),
                    shape = shape,
                )
                .padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(ToBusIcons.Schedule, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp))
            if (showLabel) {
                Text(
                    text = tr("Orari", "Times"),
                    style = MaterialTheme.typography.labelMedium,
                    color = ink,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
internal fun StopLineTimetableEntryChip(
    lineCode: String,
    accent: Color,
    isTrackedLine: Boolean,
    playHaptics: Boolean = true,
    /** Shown instead of "Timetable", where a heading already says it and every chip is another line. */
    lineLabel: String? = null,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember(lineCode) { MutableInteractionSource() }
    val chipBg = when {
        isExpressive && isDarkSurface -> colorScheme.surfaceContainer
        isExpressive -> colorScheme.surfaceContainerLowest
        isTrackedLine -> accent.copy(alpha = 0.14f)
        else -> Color(0x9C151B28)
    }
    val chipBorder = when {
        isExpressive && isTrackedLine -> colorScheme.primary.copy(alpha = if (isDarkSurface) 0.42f else 0.34f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.52f else 0.46f)
        isTrackedLine -> accent.copy(alpha = 0.44f)
        else -> Color(0x32FFFFFF)
    }
    val tintColor = when {
        isExpressive && isTrackedLine -> colorScheme.primary
        isExpressive -> colorScheme.onSurfaceVariant
        isTrackedLine -> accent
        else -> TextPrimary.copy(alpha = 0.90f)
    }
    val cdText = stringResource(R.string.cd_open_line_timetable)
    val chipShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)

    val glassTimetableRim = remember(isTrackedLine, accent) {
        if (isTrackedLine) {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.56f,
                midAccentAlpha = 0.30f,
                bottomAccentAlpha = 0.48f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }

    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .glassInteractive(
                interactionSource,
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
                onClick = onClick,
            )
            .then(
                if (isExpressive) {
                    Modifier
                        .background(chipBg, chipShape)
                        .border(0.85.dp, chipBorder, chipShape)
                } else {
                    Modifier
                        .clip(chipShape)
                        .background(chipBg, chipShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, chipShape)
                        .liquidGlassSpecularPress(
                            interactionSource = interactionSource,
                            tint = if (isTrackedLine) accent else Color.White,
                        )
                        .border(1.dp, glassTimetableRim, chipShape)
                },
            )
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .semantics { contentDescription = "$cdText ${lineDisplayName(lineCode)}" }
            .testTag("line_timetable_chip_$lineCode"),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = ToBusIcons.Schedule,
                contentDescription = null,
                tint = tintColor,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = lineLabel ?: tr("Orari", "Schedule"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (isExpressive) colorScheme.onSurface else TextPrimary,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = tintColor.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp),
            )
        }
        if (lineLabel == null) {
            Text(
                text = tr("Tabellone", "Timetable"),
                style = MaterialTheme.typography.labelSmall,
                color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
                maxLines = 1,
            )
        }
    }
}

/** The arrival drawn in the colour of live data. Never an estimate: two minutes away it was green too, with "Stimato" written below. */
internal fun isComingNowLive(arrival: StopArrival, nowMillis: Long): Boolean =
    arrival.isRealtime && arrival.minutesUntil(nowMillis) <= 2

@Composable
private fun StopArrivalChipItem(
    lineCode: String,
    indexInLine: Int,
    arrival: StopArrival,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    playHaptics: Boolean = true,
    onClick: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val mins = arrival.minutesUntil(nowMillis).coerceAtLeast(0)
    val countdownText = when {
        mins <= 0 -> tr("Ora", "Now")
        mins == 1 -> "1 min"
        else -> "$mins min"
    }
    val clockText = remember(arrival.arrivalEpochSeconds, clockFormat) {
        clockFormat.format(Date(arrival.arrivalEpochSeconds * 1000L))
    }
    val isComingNow = isComingNowLive(arrival, nowMillis)
    val isImminentExpressive = isExpressive && isComingNow
    val chipBg = when {
        isImminentExpressive -> colorScheme.primary
        isExpressive && arrival.isRealtime -> colorScheme.primaryContainer
        isExpressive && isDarkSurface -> colorScheme.surfaceContainer
        isExpressive -> colorScheme.surfaceContainerLowest
        arrival.isRealtime -> Color(0xB80E221E)
        else -> Color(0xA8141A26)
    }
    val chipBorder = when {
        isImminentExpressive -> Color.Transparent
        isExpressive && arrival.isRealtime -> colorScheme.primary.copy(alpha = if (isDarkSurface) 0.32f else 0.24f)
        isExpressive -> colorScheme.outlineVariant.copy(alpha = if (isDarkSurface) 0.48f else 0.45f)
        arrival.isRealtime -> AccentEmerald.copy(alpha = 0.54f)
        else -> Color(0x2CFFFFFF)
    }
    val isReducedMotion = LocalToBusReducedMotion.current
    val countdownColor by animateColorAsState(
        targetValue = when {
            isImminentExpressive -> colorScheme.onPrimary
            isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer
            isExpressive -> colorScheme.onSurface
            isComingNow -> liveEmerald
            else -> TextPrimary
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "arrival_countdown_color",
    )
    val clockColor = when {
        isImminentExpressive -> colorScheme.onPrimary.copy(alpha = 0.80f)
        isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
        else -> TextSubtitle
    }
    val liveStatusTint = when {
        isImminentExpressive -> colorScheme.onPrimary
        isExpressive && arrival.isRealtime -> colorScheme.onPrimaryContainer
        arrival.isRealtime -> liveEmerald
        else -> TextSubtitle
    }
    val chipInteraction = remember { MutableInteractionSource() }
    val chipShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)

    val glassArrivalRim = remember(arrival.isRealtime) {
        if (arrival.isRealtime) {
            liquidGlassTintedRimBrush(
                accent = AccentEmerald,
                topWhiteAlpha = 0.58f,
                midAccentAlpha = 0.36f,
                bottomAccentAlpha = 0.54f,
            )
        } else {
            LiquidGlassBrushes.SubtleRowRimBrush
        }
    }

    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .glassInteractive(
                chipInteraction,
                hapticKind = if (playHaptics) LightHapticKind.TAP_SOFT else null,
                onClick = onClick,
            )
            .then(
                if (isExpressive) {
                    Modifier
                        .background(chipBg, chipShape)
                        .then(
                            if (chipBorder == Color.Transparent) {
                                Modifier
                            } else {
                                Modifier.border(0.85.dp, chipBorder, chipShape)
                            },
                        )
                } else {
                    Modifier
                        .clip(chipShape)
                        .background(chipBg, chipShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, chipShape)
                        .liquidGlassSpecularPress(
                            interactionSource = chipInteraction,
                            tint = if (arrival.isRealtime) AccentEmerald else Color.White,
                        )
                        .border(1.dp, glassArrivalRim, chipShape)
                },
            )
            .padding(horizontal = if (isExpressive) 11.dp else 10.dp, vertical = 7.dp)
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
                    if (isReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(160)) + slideInVertically(tween(180)) { -it / 3 })
                            .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(140)) { it / 3 })
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "arrival_countdown_tick",
            ) { label ->
                Text(
                    text = label,
                    // The minutes are what one looks for: a step larger than the destination beside them
                    style = (if (isExpressive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge)
                        .copy(fontSize = 17.sp, lineHeight = 21.sp),
                    color = countdownColor,
                )
            }
            Text(
                text = clockText,
                style = MaterialTheme.typography.labelSmall,
                color = clockColor,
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
                    .size(if (isImminentExpressive || (isExpressive && arrival.isRealtime)) 6.dp else 5.dp)
                    .background(
                        color = liveStatusTint,
                        shape = CircleShape,
                    ),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = liveStatusTint,
            )
            if (canLocateLive) {
                val isTramLine = isTurinTramLine(lineCode)
                Icon(
                    imageVector = ToBusIcons.MyLocation,
                    contentDescription = if (isTramLine) {
                        tr("Mostra tram sulla mappa", "Locate tram on map")
                    } else {
                        tr("Mostra bus sulla mappa", "Locate bus on map")
                    },
                    tint = liveStatusTint.copy(alpha = 0.88f),
                    modifier = Modifier.size(11.dp),
                )
            }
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
        code.isNotEmpty() -> "${tr("Fermata", "Stop")} #$code"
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
