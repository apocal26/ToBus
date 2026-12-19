package com.tobus.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import com.tobus.R
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TimeWindow
import com.tobus.data.model.TransitStop
import com.tobus.data.model.isGenericDirectionLabel
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveGroupedShape
import androidx.compose.ui.draw.clip
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.icons.ToBusIcons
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
    indexInList: Int = 0,
    totalLineCount: Int = 1,
    highlightQuickAlertBell: Boolean = false,
    playHaptics: Boolean = true,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val liveEmerald = ToBusThemeTokens.liveEmerald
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
                    text = lineCode,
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
                    text = "→ $headsign",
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
                        "Gestisci avviso rapido linea $lineCode",
                        "Manage quick alert for line $lineCode",
                    )
                } else {
                    tr(
                        "Avviso rapido per linea $lineCode",
                        "Quick alert for line $lineCode",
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

                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(
                            bellInteraction,
                            hapticKind = if (playHaptics) LightHapticKind.TAP_SOFT else null,
                        ) {
                            onQuickAlertLineClick(lineCode, headsign, lineArrivals)
                        }
                        .testTag("quick_alert_line_${lineCode}_button"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    AnimatedContent(
                        targetState = isOneShotActive,
                        transitionSpec = {
                            if (isReducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                (fadeIn(tween(160)) + scaleIn(initialScale = 0.90f, animationSpec = tween(180)))
                                    .togetherWith(fadeOut(tween(110)))
                            }
                        },
                        label = "quick_bell_state",
                    ) { isBellActive ->
                        if (isBellActive) {
                            val activeBellRim = remember(bellAccent) {
                                liquidGlassTintedRimBrush(
                                    accent = bellAccent,
                                    topWhiteAlpha = 0.56f,
                                    midAccentAlpha = 0.36f,
                                    bottomAccentAlpha = 0.58f,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .background(
                                        color = bellAccent.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .then(
                                        if (isExpressive) {
                                            Modifier.border(
                                                width = 1.dp,
                                                color = bellAccent.copy(alpha = 0.58f),
                                                shape = RoundedCornerShape(999.dp),
                                            )
                                        } else {
                                            Modifier
                                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                                .border(
                                                    width = 1.dp,
                                                    brush = activeBellRim,
                                                    shape = RoundedCornerShape(999.dp),
                                                )
                                        },
                                    )
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.NotificationsActive,
                                    contentDescription = bellContentDescription,
                                    tint = bellAccent,
                                    modifier = Modifier
                                        .size(15.dp)
                                        .graphicsLayer {
                                            val s = bellIconBounceScale.value
                                            scaleX = s
                                            scaleY = s
                                            rotationZ = bellIconRingDeg.value
                                            transformOrigin = TransformOrigin(0.5f, 0.15f)
                                        },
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
                        } else if (highlightQuickAlertBell) {
                            val highlightAccent = if (isExpressive) colorScheme.primary else badgeAccent
                            Box(
                                modifier = Modifier.size(38.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (!isReducedMotion) {
                                    val infinite = rememberInfiniteTransition(label = "highlight_bell_ring")
                                    val ringProgressState = infinite.animateFloat(
                                        initialValue = 0f,
                                        targetValue = 1f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 1_450, easing = FastOutSlowInEasing),
                                            repeatMode = RepeatMode.Restart,
                                        ),
                                        label = "highlight_bell_ring_progress",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .graphicsLayer {
                                                val ringProgress = ringProgressState.value
                                                val s = 0.86f + ringProgress * 0.42f
                                                scaleX = s
                                                scaleY = s
                                                alpha = (1f - ringProgress) * 0.65f
                                            }
                                            .border(1.75.dp, highlightAccent, CircleShape),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(highlightAccent.copy(alpha = 0.22f), CircleShape)
                                        .border(1.5.dp, highlightAccent, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = ToBusIcons.NotificationsNone,
                                        contentDescription = bellContentDescription,
                                        tint = highlightAccent,
                                        modifier = Modifier.size(18.dp),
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
            StopLineTimetableEntryChip(
                lineCode = lineCode,
                accent = badgeAccent,
                isTrackedLine = isTrackedLine,
                playHaptics = playHaptics,
                onClick = { onOpenTimetableClick(lineCode, headsign, lineArrivals) },
            )
        }
    }
}

@Composable
private fun StopLineTimetableEntryChip(
    lineCode: String,
    accent: Color,
    isTrackedLine: Boolean,
    playHaptics: Boolean = true,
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
                hapticKind = if (playHaptics) LightHapticKind.TAP_SOFT else null,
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
            .semantics { contentDescription = "$cdText $lineCode" }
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
                text = tr("Orari", "Schedule"),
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
        Text(
            text = tr("Tabellone", "Timetable"),
            style = MaterialTheme.typography.labelSmall,
            color = if (isExpressive) colorScheme.onSurfaceVariant else TextSubtitle,
            maxLines = 1,
        )
    }
}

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
    val isImminentExpressive = isExpressive && arrival.isRealtime && mins <= 2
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
            mins <= 2 -> liveEmerald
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
                    style = if (isExpressive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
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
