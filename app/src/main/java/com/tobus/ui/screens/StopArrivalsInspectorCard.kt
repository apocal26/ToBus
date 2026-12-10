package com.tobus.ui.screens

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
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TransitStop
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassShimmerBox
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassOverlaySurface
import com.tobus.ui.glass.LocalDynamicIslandHeaderDragModifier
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.glassSpring
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.rememberGlassShimmerBrush
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.animation.core.animateDpAsState
import com.tobus.ui.expressive.ExpressiveLoadingCard
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveOrganicBadge
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.theme.expressiveDirectionColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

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
            modifier = Modifier.padding(
                start = 15.dp,
                end = 10.dp,
                top = 10.dp,
                bottom = 14.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            StopArrivalsCardHeader(
                displayStopName = displayStopName,
                displayCode = stop.displayCode,
                shortTerminus = shortTerminus,
                badgeAccent = badgeAccent,
                favoriteAccent = if (ToBusThemeTokens.isExpressive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color(routeColorPalette.primaryArgb)
                },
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
            Spacer(modifier = Modifier.height(10.dp))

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
                        if (ToBusThemeTokens.isExpressive) {
                            Box(modifier = Modifier.padding(end = 5.dp)) {
                                ExpressiveLoadingCard(
                                    message = tr("Caricamento arrivi…", "Loading arrivals…"),
                                )
                            }
                        } else {
                            val shimmerBrush = rememberGlassShimmerBrush()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                repeat(2) { rowIdx ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(GlassRowFill, RoundedCornerShape(14.dp))
                                            .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(34.dp)
                                                    .height(22.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                brush = shimmerBrush,
                                            )
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(if (rowIdx == 0) 136.dp else 108.dp)
                                                    .height(14.dp),
                                                shape = RoundedCornerShape(7.dp),
                                                brush = shimmerBrush,
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(64.dp)
                                                    .height(28.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                brush = shimmerBrush,
                                            )
                                            GlassShimmerBox(
                                                modifier = Modifier
                                                    .width(58.dp)
                                                    .height(28.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                brush = shimmerBrush,
                                            )
                                            if (rowIdx == 0) {
                                                GlassShimmerBox(
                                                    modifier = Modifier
                                                        .width(54.dp)
                                                        .height(28.dp),
                                                    shape = RoundedCornerShape(10.dp),
                                                    brush = shimmerBrush,
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = tr("Caricamento arrivi…", "Loading arrivals…"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSubtitle,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    "empty" -> {
                        val isExpressiveEmpty = ToBusThemeTokens.isExpressive
                        val cs = MaterialTheme.colorScheme
                        val emptyShape = RoundedCornerShape(if (isExpressiveEmpty) 22.dp else 14.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 5.dp)
                                .then(
                                    if (isExpressiveEmpty) {
                                        Modifier.background(cs.surfaceContainerHigh, emptyShape)
                                    } else {
                                        Modifier
                                            .background(GlassRowFill, emptyShape)
                                            .border(1.dp, GlassRowBorder, emptyShape)
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = tr(
                                    "Nessun passaggio imminente rilevato per questa fermata.",
                                    "No upcoming arrivals found for this stop.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSubtitle,
                            )
                            val fallbackLine = selectedLine.trim().uppercase()
                            if (fallbackLine.isNotEmpty()) {
                                val emptyTimetableInt = remember(stop.stopId, fallbackLine) {
                                    MutableInteractionSource()
                                }
                                val btnShape = RoundedCornerShape(if (isExpressiveEmpty) 16.dp else 12.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .glassInteractive(emptyTimetableInt, hapticKind = LightHapticKind.TAP_SOFT) {
                                            onOpenLineTimetableClick(fallbackLine, shortTerminus, emptyList())
                                        }
                                        .then(
                                            if (isExpressiveEmpty) {
                                                Modifier.background(cs.primaryContainer, btnShape)
                                            } else {
                                                Modifier
                                                    .background(badgeAccent.copy(alpha = 0.14f), btnShape)
                                                    .border(1.dp, badgeAccent.copy(alpha = 0.42f), btnShape)
                                            },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                        .testTag("empty_stop_open_timetable_button"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = ToBusIcons.Schedule,
                                        contentDescription = null,
                                        tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = tr(
                                            "Orari programmati · Linea $fallbackLine",
                                            "Scheduled timetable · Line $fallbackLine",
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isExpressiveEmpty) cs.onPrimaryContainer else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = if (isExpressiveEmpty) cs.onPrimaryContainer else badgeAccent,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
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
                                        end = 6.dp,
                                        bottom = if (groupedLines.size >= 2) 22.dp else 0.dp,
                                    ),
                                verticalArrangement = Arrangement.spacedBy(if (isExpressiveScroll) 3.dp else 8.dp),
                            ) {
                                groupedLines.forEachIndexed { lineIdx, (lineCode, lineArrivals) ->
                                    key(lineCode) {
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
                                            onOpenTimetableClick = onOpenLineTimetableClick,
                                            onArrivalTap = onArrivalTap,
                                            indexInList = lineIdx,
                                            totalLineCount = groupedLines.size,
                                        )
                                    }
                                }
                            }

                            // Minimal floating frosted chevron micro-pill (zero text; auto-hides at bottom)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = canScrollDown,
                                enter = fadeIn(tween(180)),
                                exit = fadeOut(tween(150)),
                                modifier = Modifier.align(Alignment.BottomCenter),
                            ) {
                                val isReducedMotion = LocalToBusReducedMotion.current
                                val chevronBobState: State<Float>? = if (canScrollDown && !isReducedMotion) {
                                    val chevronTransition = rememberInfiniteTransition(label = "stop_scroll_chevron")
                                    chevronTransition.animateFloat(
                                        initialValue = -1.2f,
                                        targetValue = 1.6f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                                            repeatMode = RepeatMode.Reverse,
                                        ),
                                        label = "stop_scroll_chevron_bob",
                                    )
                                } else {
                                    null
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
                                    Box(
                                        modifier = Modifier
                                            .size(width = 32.dp, height = 17.dp)
                                            .background(
                                                color = if (isExpressiveScroll) MaterialTheme.colorScheme.primaryContainer else Color(0xD8141A26),
                                                shape = CircleShape,
                                            )
                                            .then(
                                                if (isExpressiveScroll) {
                                                    Modifier
                                                } else {
                                                    Modifier.border(1.dp, chevronAccent.copy(alpha = 0.45f), CircleShape)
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
                                                    translationY = (chevronBobState?.value ?: 0f).dp.toPx()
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
    val headerDragModifier = LocalDynamicIslandHeaderDragModifier.current
    val isReducedMotion = LocalToBusReducedMotion.current
    var prevFavorite by remember(displayCode) { mutableStateOf(isFavorite) }
    val favIconBounceScale = remember(displayCode) { Animatable(1f) }
    LaunchedEffect(displayCode, isFavorite, isReducedMotion) {
        if (!prevFavorite && isFavorite && !isReducedMotion) {
            try {
                favIconBounceScale.snapTo(1f)
                favIconBounceScale.animateTo(
                    targetValue = 1.26f,
                    animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                )
                favIconBounceScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.45f, stiffness = 540f),
                )
            } finally {
                favIconBounceScale.snapTo(1f)
            }
        } else if (!isFavorite) {
            favIconBounceScale.snapTo(1f)
        }
        prevFavorite = isFavorite
    }

    val isExpressiveHeader = ToBusThemeTokens.isExpressive
    val isDarkHeaderSurface = ToBusThemeTokens.isDarkSurface
    val headerColorScheme = MaterialTheme.colorScheme
    val expressiveDirColors = remember(
        isExpressiveHeader,
        badgeAccent,
        headerColorScheme.surfaceContainerLow,
        isDarkHeaderSurface,
    ) {
        if (isExpressiveHeader) {
            expressiveDirectionColors(
                accent = badgeAccent,
                surfaceBase = headerColorScheme.surfaceContainerLow,
                isDarkSurface = isDarkHeaderSurface,
            )
        } else {
            null
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(headerDragModifier)
            .padding(end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.testTag("selected_stop_icon_badge")) {
            if (isExpressiveHeader && expressiveDirColors != null) {
                ExpressiveOrganicBadge(
                    shape = ExpressiveSquircleShape,
                    containerColor = expressiveDirColors.container,
                    size = 40.dp,
                    animateKey = displayCode,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Place,
                        contentDescription = null,
                        tint = expressiveDirColors.onContainer,
                        modifier = Modifier.size(19.dp),
                    )
                }
            } else {
                AccentIconBadge(
                    icon = Icons.Rounded.Place,
                    accent = badgeAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
            }
        }
        Spacer(modifier = Modifier.width(if (isExpressiveHeader) 8.dp else 10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 2.dp else 1.dp),
        ) {
            // Line 1: Stop name (up to 2 lines in Expressive for long Turin stop names) + compact utility actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayStopName,
                    style = if (isExpressiveHeader) {
                        MaterialTheme.typography.titleMedium.copy(lineHeight = 19.sp)
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = TextPrimary,
                    maxLines = if (isExpressiveHeader) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("selected_stop_title"),
                )
                Spacer(modifier = Modifier.width(4.dp))
                val actionHeight = 28.dp
                val actionDiscSize = if (isExpressiveHeader) 25.dp else 28.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isExpressiveHeader) 2.dp else 0.dp),
                ) {
                    StopHeaderGhostActionButton(
                        icon = if (isFavorite) Icons.Rounded.Star else ToBusIcons.StarOutline,
                        contentDescription = stringResource(R.string.cd_favorite_stop),
                        tint = if (isFavorite) favoriteAccent else TextSubtitle.copy(alpha = 0.78f),
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        activeHaloColor = if (isFavorite) favoriteAccent else Color.Unspecified,
                        iconScaleProvider = { favIconBounceScale.value },
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("favorite_stop_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_map),
                        tint = if (isLoading) {
                            if (isExpressiveHeader) headerColorScheme.primary else badgeAccent
                        } else {
                            TextSubtitle.copy(alpha = 0.78f)
                        },
                        iconSize = 17.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        spinning = isLoading,
                        onClick = onRefresh,
                        modifier = Modifier.testTag("refresh_stop_arrivals_button"),
                    )
                    StopHeaderGhostActionButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = TextSubtitle.copy(alpha = 0.88f),
                        iconSize = 15.dp,
                        buttonWidth = 34.dp,
                        buttonHeight = actionHeight,
                        discSize = actionDiscSize,
                        showSubtleBackdrop = true,
                        onClick = onClose,
                        modifier = Modifier.testTag("close_stop_card_button"),
                    )
                }
            }

            // Line 2: Stop code + direction badge + compact inline Maps pill aligned cleanly on the same centerline
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("selected_stop_meta_row"),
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
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val fill = when {
        isExpressive && pressed -> colorScheme.primaryContainer
        isExpressive -> colorScheme.surfaceContainerHighest
        pressed -> Color(0x2CFFFFFF)
        else -> Color(0x16FFFFFF)
    }
    val border = when {
        isExpressive -> Color.Transparent
        pressed -> Color(0x48FFFFFF)
        else -> Color(0x28FFFFFF)
    }

    // Compact pill aligned cleanly to Line 2 height (24dp) without invisible vertical bloat
    Box(
        modifier = modifier
            .size(width = 34.dp, height = 24.dp)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick)
            .background(fill, RoundedCornerShape(999.dp))
            .then(
                if (isExpressive) Modifier else Modifier.border(1.dp, border, RoundedCornerShape(999.dp)),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = ToBusIcons.Directions,
            contentDescription = stringResource(R.string.cd_open_stop_in_maps),
            tint = when {
                isExpressive && pressed -> colorScheme.onPrimaryContainer
                isExpressive -> colorScheme.onSurfaceVariant
                else -> TextPrimary.copy(alpha = 0.86f)
            },
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * Low-profile, visually calm header icon button with configurable hit-box dimensions around a 30dp visual disc.
 */
@Composable
internal fun StopHeaderGhostActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    buttonWidth: Dp = buttonSize,
    buttonHeight: Dp = buttonSize,
    discSize: Dp = 30.dp,
    showSubtleBackdrop: Boolean = false,
    activeHaloColor: Color = Color.Unspecified,
    spinning: Boolean = false,
    iconScaleProvider: () -> Float = { 1f },
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val isReducedMotion = LocalToBusReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val rotationState: State<Float>? = if (spinning && !isReducedMotion) {
        val transition = rememberInfiniteTransition(label = "stop_header_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "stop_header_spin_angle",
        )
    } else {
        null
    }

    val hasActiveHalo = activeHaloColor != Color.Unspecified
    val activeScaleState = animateFloatAsState(
        targetValue = if (hasActiveHalo && !isExpressive) 1.08f else 1f,
        animationSpec = when {
            isReducedMotion -> snap()
            isExpressive -> ExpressiveMotion.fastSpatial()
            else -> glassSpring()
        },
        label = "stop_header_active_scale",
    )
    val discShape = if (isExpressive) {
        val expressiveCorner by animateDpAsState(
            targetValue = if (pressed || hasActiveHalo) 9.dp else 15.dp,
            animationSpec = if (isReducedMotion) snap() else ExpressiveMotion.fastSpatial(),
            label = "stop_header_corner",
        )
        RoundedCornerShape(expressiveCorner)
    } else {
        CircleShape
    }
    val animatedTint by animateColorAsState(
        targetValue = tint,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 180),
        label = "stop_header_tint",
    )
    val backdropFill = when {
        isExpressive && pressed -> colorScheme.primaryContainer
        isExpressive && hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        isExpressive && showSubtleBackdrop -> colorScheme.surfaceContainerHighest
        pressed -> Color(0x26FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.16f)
        showSubtleBackdrop -> Color(0x14FFFFFF)
        else -> Color.Transparent
    }
    val backdropBorder = when {
        isExpressive -> Color.Transparent
        pressed -> Color(0x38FFFFFF)
        hasActiveHalo -> activeHaloColor.copy(alpha = 0.34f)
        showSubtleBackdrop -> Color(0x1EFFFFFF)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .size(width = buttonWidth, height = buttonHeight)
            .glassInteractive(interactionSource = interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(discSize)
                .graphicsLayer {
                    val activeScale = activeScaleState.value
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .background(backdropFill, discShape)
                .then(
                    if (isExpressive) Modifier else Modifier.border(0.75.dp, backdropBorder, discShape),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = animatedTint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        rotationZ = rotationState?.value ?: 0f
                        val scale = iconScaleProvider()
                        scaleX = scale
                        scaleY = scale
                    },
            )
        }
    }
}
