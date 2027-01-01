// Scrollable arrivals list body and floating scroll-more hint for SelectedStopArrivalsCard.
package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.R
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.servicealerts.timetableNotices
import com.tobus.ui.theme.ToBusThemeTokens
import java.text.SimpleDateFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
@NonRestartableComposable
internal fun StopArrivalsListBody(
    stop: TransitStop,
    selectedLine: String,
    shortTerminus: String?,
    groupedLines: List<Pair<String, List<StopArrival>>>,
    serviceAlerts: List<ServiceAlertInfo>,
    badgeAccent: Color,
    onBadgeAccent: Color,
    bodyMaxHeight: Dp,
    nowMillis: Long,
    clockFormat: SimpleDateFormat,
    oneShotRules: List<StopArrivalAlertRule>,
    activeLiveRuleIds: Set<String>,
    isBodyReducedMotion: Boolean,
    highlightQuickAlertBell: Boolean,
    playHeaderButtonHaptics: Boolean,
    onQuickAlertLineClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit,
    onOpenLineTimetableClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit,
    onArrivalTap: (StopArrival, Int) -> Unit,
) {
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

        StopArrivalsScrollMoreHint(
            canScrollDown = canScrollDown,
            isBodyReducedMotion = isBodyReducedMotion,
            isExpressiveScroll = isExpressiveScroll,
            badgeAccent = badgeAccent,
            scrollState = scrollState,
            scrollScope = scrollScope,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
@NonRestartableComposable
internal fun StopArrivalsScrollMoreHint(
    canScrollDown: Boolean,
    isBodyReducedMotion: Boolean,
    isExpressiveScroll: Boolean,
    badgeAccent: Color,
    scrollState: ScrollState,
    scrollScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    // Minimal floating frosted chevron micro-pill (zero text; auto-hides at bottom)
    AnimatedVisibility(
        visible = canScrollDown,
        enter = if (isBodyReducedMotion) EnterTransition.None else fadeIn(tween(180)),
        exit = if (isBodyReducedMotion) ExitTransition.None else fadeOut(tween(150)),
        modifier = modifier,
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
