package com.tobus.ui.stopcard

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tobus.core.GttIdentifiers
import com.tobus.core.lineDisplayName
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.headsignBesideLineBadge
import com.tobus.data.model.transit.rowHeadsign
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.servicealerts.LineNoticeMark
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat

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
        val supportsLiveQuickAlert = !isDestinationUnsure && !GttIdentifiers.isNonLiveTrackedLine(lineCode)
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
                StopArrivalQuickAlertBell(
                    stop = stop,
                    lineCode = lineCode,
                    headsign = headsign,
                    lineArrivals = lineArrivals,
                    activeOneShot = activeOneShot,
                    isOneShotLive = isOneShotLive,
                    isExpressive = isExpressive,
                    colorScheme = colorScheme,
                    badgeAccent = badgeAccent,
                    liveEmerald = liveEmerald,
                    nowMillis = nowMillis,
                    highlightQuickAlertBell = highlightQuickAlertBell,
                    playHaptics = playHaptics,
                    onQuickAlertLineClick = onQuickAlertLineClick,
                )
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
