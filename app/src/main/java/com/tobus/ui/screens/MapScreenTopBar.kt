package com.tobus.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.lineDisplayName
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.tobus.R
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.highestAlertCategory
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.ui.components.UpdateAvailableBanner
import com.tobus.ui.expressive.ExpressiveCookie9Shape
import com.tobus.ui.expressive.ExpressiveMapChromeTone
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.expressive.ExpressiveOrganicBadge
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.expressive.expressiveMapControlChrome
import androidx.compose.ui.draw.clip
import com.tobus.ui.glass.HeroEntranceText
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassElevation
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.MapOverlayGlassPill
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.realGlass
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassRimBrush
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.viewmodel.POSITIONS_OLD_AFTER_SECONDS
import com.tobus.ui.viewmodel.newestPositionAgeSeconds
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.OverlayPillFill
import com.tobus.ui.theme.OverlayPillLightMapFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState
import kotlinx.coroutines.flow.StateFlow

/**
 * Resolves the target favorite line when swiping horizontally on the top line selector pill.
 * [step] > 0 corresponds to swiping left (next favorite); [step] < 0 to swiping right (previous).
 * Returns `null` when no distinct favorite line is available to switch to.
 */
internal fun resolveNextFavoriteLineOnSwipe(
    favoriteLines: List<String>,
    currentLine: String,
    step: Int,
): String? {
    if (step == 0 || favoriteLines.isEmpty()) return null
    val cleanFavs = ArrayList<String>(favoriteLines.size)
    for (raw in favoriteLines) {
        val code = raw.trim().uppercase()
        if (code.isNotEmpty() && cleanFavs.none { it.equals(code, ignoreCase = true) }) {
            cleanFavs.add(code)
        }
    }
    if (cleanFavs.isEmpty()) return null
    val currentClean = currentLine.trim().uppercase()
    val currentIdx = cleanFavs.indexOfFirst { it.equals(currentClean, ignoreCase = true) }
    if (cleanFavs.size == 1) {
        return if (currentIdx >= 0) null else cleanFavs.first()
    }
    return if (currentIdx >= 0) {
        val normalizedStep = if (step > 0) 1 else -1
        val nextIdx = (currentIdx + normalizedStep + cleanFavs.size) % cleanFavs.size
        cleanFavs[nextIdx].takeUnless { it.equals(currentClean, ignoreCase = true) }
    } else {
        if (step > 0) cleanFavs.first() else cleanFavs.last()
    }
}

/**
 * Computes the ultra-discrete pager dots `(dotCount, activeDotIndex)` for the top line pill.
 * Returns `(0, -1)` when fewer than 2 distinct favorite lines exist.
 */
internal fun computeFavoritePillDots(
    favoriteLines: List<String>,
    currentLine: String,
    maxDots: Int = 5,
): Pair<Int, Int> {
    val cleanFavs = ArrayList<String>(favoriteLines.size)
    for (raw in favoriteLines) {
        val code = raw.trim().uppercase()
        if (code.isNotEmpty() && cleanFavs.none { it.equals(code, ignoreCase = true) }) {
            cleanFavs.add(code)
        }
    }
    if (cleanFavs.size < 2 || maxDots < 2) return 0 to -1
    val currentClean = currentLine.trim().uppercase()
    val currentIdx = cleanFavs.indexOfFirst { it.equals(currentClean, ignoreCase = true) }
    val count = minOf(cleanFavs.size, maxDots)
    if (currentIdx < 0) return count to -1
    val mappedIdx = if (cleanFavs.size <= maxDots) {
        currentIdx
    } else {
        ((currentIdx.toFloat() / (cleanFavs.size - 1).toFloat()) * (count - 1))
            .toInt()
            .coerceIn(0, count - 1)
    }
    return count to mappedIdx
}

internal data class AlertsBellUiState(
    val lineAlertCategory: ServiceAlertCategory?,
    val unreadLineAlertCount: Int,
    val unreadGeneralAlertCount: Int,
    val badgeCount: Int,
    val isLineAlertBadge: Boolean,
)

/**
 * Resolves the top-bar GTT alerts bell visual state:
 * - Numeric badge reflects strictly UNREAD alerts (disappears once the user opens the Alerts sheet).
 * - [lineAlertCategory] remains active whenever alerts affect the selected line so the bell stays
 *   colored even after the user has read them.
 */
internal fun computeAlertsBellUiState(
    lineAlerts: List<ServiceAlertInfo>,
    allAlerts: List<ServiceAlertInfo>,
    readAlertFingerprints: Set<String>,
): AlertsBellUiState {
    fun isUnread(alert: ServiceAlertInfo): Boolean {
        if (readAlertFingerprints.isEmpty()) return true
        val fps = FavoriteAlertNotifier.computeAlertFingerprints(alert)
        return fps.none { it in readAlertFingerprints }
    }
    val lineAlertCategory = lineAlerts.highestAlertCategory()
    val unreadLine = lineAlerts.count(::isUnread)
    val unreadAll = allAlerts.count(::isUnread)
    val badgeCount = when {
        unreadLine > 0 -> unreadLine
        unreadAll > 0 -> unreadAll
        else -> 0
    }
    return AlertsBellUiState(
        lineAlertCategory = lineAlertCategory,
        unreadLineAlertCount = unreadLine,
        unreadGeneralAlertCount = unreadAll,
        badgeCount = badgeCount,
        isLineAlertBadge = unreadLine > 0,
    )
}

@Composable
internal fun MapScreenTopBar(
    uiState: ToBusUiState,
    pollProgressFlow: StateFlow<Float>,
    isForegroundActive: Boolean,
    isLightBasemap: Boolean,
    activeReliableCount: Int,
    depotCount: Int,
    offRouteCount: Int,
    staleOrStuckCount: Int,
    directionTermini: Map<Int, String>,
    focusedDirectionFilter: Int?,
    onCycleDirectionFilter: () -> Unit,
    onOpenLinePicker: () -> Unit,
    onOpenStopSearch: () -> Unit = {},
    /** Vehicles and stops can be tapped: said once, to who has just finished the introduction. */
    showMapHint: Boolean = false,
    onDismissMapHint: () -> Unit = {},
    /** From the debug menu: how many services answer, instead of the plain words. */
    showSourceCount: Boolean = false,
    onSelectLine: (String) -> Unit = {},
    onOpenAlertsDialog: () -> Unit,
    onUserLocationTap: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onOpenUpdateDialog: () -> Unit = {},
    onDismissUpdateBanner: () -> Unit = {},
    topToastSlot: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val pillSwipeOffset = remember { Animatable(0f) }
    var lastSwipeDirection by remember { mutableIntStateOf(0) }
    var lastSwipeAtMillis by remember { mutableLongStateOf(0L) }
    val latestFavoriteLines by rememberUpdatedState(uiState.favoriteLines)
    val latestSelectedLine by rememberUpdatedState(uiState.settings.selectedLine)
    val latestOnSelectLine by rememberUpdatedState(onSelectLine)
    val canSwipeFavoriteLines = remember(uiState.favoriteLines, uiState.settings.selectedLine) {
        resolveNextFavoriteLineOnSwipe(
            favoriteLines = uiState.favoriteLines,
            currentLine = uiState.settings.selectedLine,
            step = 1,
        ) != null
    }
    val swipeTriggerPx = remember(density) { with(density) { 32.dp.toPx() } }
    val maxPillNudgePx = remember(density) { with(density) { 16.dp.toPx() } }
Column(
    modifier = modifier
        .fillMaxWidth()
        .statusBarsPadding()
        // Keep top-bar controls clear of side camera cutouts and 3-button nav bars in landscape.
        .windowInsetsPadding(
            WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
        )
        .padding(vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // High-contrast Liquid Glass Line Selector Pill (supports horizontal swipe across favorite lines)
        val isExpressiveSwipe = ToBusThemeTokens.isExpressive
        val swipeSnapbackSpec = remember(isExpressiveSwipe) {
            if (isExpressiveSwipe) {
                spring<Float>(dampingRatio = 0.68f, stiffness = 540f)
            } else {
                LiquidGlassMotion.silkyFast()
            }
        }
        val swipeModifier = if (canSwipeFavoriteLines) {
            Modifier.pointerInput(canSwipeFavoriteLines, swipeTriggerPx, maxPillNudgePx, swipeSnapbackSpec) {
                var accumulatedDragPx = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumulatedDragPx = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumulatedDragPx += dragAmount
                        val damped = (accumulatedDragPx * 0.28f).coerceIn(-maxPillNudgePx, maxPillNudgePx)
                        coroutineScope.launch {
                            pillSwipeOffset.snapTo(damped)
                        }
                    },
                    onDragCancel = {
                        accumulatedDragPx = 0f
                        coroutineScope.launch {
                            pillSwipeOffset.animateTo(
                                targetValue = 0f,
                                animationSpec = swipeSnapbackSpec,
                            )
                        }
                    },
                    onDragEnd = {
                        val drag = accumulatedDragPx
                        accumulatedDragPx = 0f
                        if (abs(drag) >= swipeTriggerPx) {
                            val step = if (drag < 0f) 1 else -1
                            val targetLine = resolveNextFavoriteLineOnSwipe(
                                favoriteLines = latestFavoriteLines,
                                currentLine = latestSelectedLine,
                                step = step,
                            )
                            if (targetLine != null) {
                                lastSwipeDirection = step
                                lastSwipeAtMillis = System.currentTimeMillis()
                                performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                                latestOnSelectLine(targetLine)
                            }
                        }
                        coroutineScope.launch {
                            pillSwipeOffset.animateTo(
                                targetValue = 0f,
                                animationSpec = swipeSnapbackSpec,
                            )
                        }
                    },
                )
            }
        } else {
            Modifier
        }
        val (favDotCount, favActiveDotIndex) = remember(uiState.favoriteLines, uiState.settings.selectedLine) {
            computeFavoritePillDots(
                favoriteLines = uiState.favoriteLines,
                currentLine = uiState.settings.selectedLine,
            )
        }
        val showFavoriteDots = favDotCount >= 2
        MapOverlayGlassPill(
            onClick = onOpenLinePicker,
            isLightBasemap = isLightBasemap,
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = 360.dp)
                .graphicsLayer { translationX = pillSwipeOffset.value }
                .then(swipeModifier)
                .testTag("open_line_picker_pill"),
        ) {
            val isExpressive = ToBusThemeTokens.isExpressive
            val primaryAccent = ToBusThemeTokens.primaryAccent
            val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
            val liveEmerald = ToBusThemeTokens.liveEmerald
            Box {
                Row(
                    modifier = Modifier.padding(
                        start = 6.dp,
                        top = 5.dp,
                        end = 12.dp,
                        bottom = if (showFavoriteDots) 11.dp else 5.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isSelectedNonLiveLine = com.tobus.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(
                        uiState.settings.selectedLine,
                    )
                    val isReducedMotion = LocalToBusReducedMotion.current
                    // Whole minutes since the newest vehicle of the line sent its position: green and "live" only while it is fresh
                    val positionsAgeMinutes = (newestPositionAgeSeconds(uiState.lineVehicles, uiState.nowMillis) ?: 0L) / POSITIONS_OLD_AFTER_SECONDS
                    val animatedStatusDotColor by animateColorAsState(
                        targetValue = when {
                            uiState.errorMessage != null -> ToBusThemeTokens.redInk
                            !uiState.settings.hasSelectedLine -> primaryAccent
                            isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() -> ToBusThemeTokens.secondaryAccent
                            activeReliableCount == 0 || positionsAgeMinutes >= 1L -> ToBusThemeTokens.amberInk
                            else -> liveEmerald
                        },
                        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 220),
                        label = "top_pill_status_dot",
                    )
                    val animatedLineBadgeBg by animateColorAsState(
                        targetValue = primaryAccent,
                        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 240),
                        label = "top_pill_line_badge_bg",
                    )
                    val animatedLineBadgeFg by animateColorAsState(
                        targetValue = onPrimaryAccent,
                        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 240),
                        label = "top_pill_line_badge_fg",
                    )
                    val lineBadgeText = uiState.settings.selectedLine.ifBlank { "—" }
                    val useExpressiveCookieBadge = isExpressive && lineBadgeText.length <= 2
                    val lineLabelContent: @Composable () -> Unit = {
                        AnimatedContent(
                            targetState = lineBadgeText,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val isRecentSwipe = lastSwipeDirection != 0 &&
                                        (System.currentTimeMillis() - lastSwipeAtMillis) in 0L..700L
                                    if (isRecentSwipe) {
                                        val dir = lastSwipeDirection
                                        (fadeIn(tween(150)) + slideInHorizontally(
                                            animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                        ) { width -> (width * dir) / 2 })
                                            .togetherWith(
                                                fadeOut(tween(100)) + slideOutHorizontally(tween(110)) { width ->
                                                    -(width * dir) / 2
                                                },
                                            )
                                            .using(SizeTransform(clip = false))
                                    } else {
                                        (fadeIn(tween(150)) + scaleIn(
                                            initialScale = if (isExpressive) 0.74f else 0.88f,
                                            animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                        ))
                                            .togetherWith(fadeOut(tween(100)))
                                            .using(SizeTransform(clip = false))
                                    }
                                }
                            },
                            label = "top_pill_line_code",
                        ) { lineLabel ->
                            Text(
                                text = lineDisplayName(lineLabel),
                                style = if (isExpressive && lineLabel.length <= 2) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                                color = animatedLineBadgeFg,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                    if (useExpressiveCookieBadge) {
                        ExpressiveOrganicBadge(
                            shape = ExpressiveCookie9Shape,
                            containerColor = animatedLineBadgeBg,
                            size = 40.dp,
                            animateKey = lineBadgeText,
                        ) {
                            lineLabelContent()
                        }
                    } else {
                        Box(
                            modifier = if (isExpressive) {
                                Modifier
                                    .background(animatedLineBadgeBg, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 13.dp, vertical = 7.dp)
                            } else {
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(animatedLineBadgeBg, RoundedCornerShape(999.dp))
                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                    .border(0.75.dp, Color.White.copy(alpha = 0.34f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            lineLabelContent()
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(if (isExpressive) 8.dp else 7.dp)
                                    .background(
                                        color = animatedStatusDotColor,
                                        shape = CircleShape,
                                    ),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val isSelectedTramLine = isTurinTramLine(uiState.settings.selectedLine)
                            val status = when {
                                !uiState.settings.hasSelectedLine ->
                                    LineStatusText(tr("Scegli una linea", "Select a line"), tr("Scegli", "Select"))
                                uiState.isLoadingFeed ->
                                    LineStatusText(tr("Connessione…", "Connecting…"), tr("Attendi…", "Wait…"))
                                isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                    LineStatusText(tr("Orari", "Schedule"), tr("Orari", "Times"))
                                // Feeds unreachable: "No trams" would be a claim we cannot make
                                uiState.isVehicleDataMissing && activeReliableCount == 0 ->
                                    LineStatusText(tr("Dati assenti", "No data"), tr("No dati", "No data"))
                                uiState.lineVehicles.isEmpty() ->
                                    if (isSelectedTramLine) {
                                        LineStatusText(tr("Nessun tram", "No trams"), tr("0 tram", "0 trams"))
                                    } else {
                                        LineStatusText(tr("Nessun mezzo", "No buses"), tr("0 bus", "0 buses"))
                                    }
                                activeReliableCount == 0 && depotCount > 0 ->
                                    LineStatusText(
                                        tr("$depotCount in deposito", "$depotCount in depot"),
                                        tr("$depotCount dep.", "$depotCount depot"),
                                    )
                                activeReliableCount == 0 && offRouteCount > 0 ->
                                    LineStatusText(
                                        tr("$offRouteCount fuori percorso", "$offRouteCount off-route"),
                                        tr("$offRouteCount fuori", "$offRouteCount off"),
                                    )
                                activeReliableCount == 1 ->
                                    if (isSelectedTramLine) {
                                        LineStatusText(tr("1 tram attivo", "1 active tram"), "1 tram")
                                    } else {
                                        LineStatusText(tr("1 bus attivo", "1 active bus"), "1 bus")
                                    }
                                else ->
                                    if (isSelectedTramLine) {
                                        LineStatusText(
                                            tr("$activeReliableCount tram attivi", "$activeReliableCount active trams"),
                                            tr("$activeReliableCount tram", "$activeReliableCount trams"),
                                        )
                                    } else {
                                        LineStatusText(
                                            tr("$activeReliableCount bus attivi", "$activeReliableCount active buses"),
                                            tr("$activeReliableCount bus", "$activeReliableCount buses"),
                                        )
                                    }
                            }
                            LineStatusTitle(
                                status = status,
                                key = "${uiState.settings.selectedLine}_${activeReliableCount}_${depotCount}_$offRouteCount",
                            )
                        }
                        val subtitle = when {
                            !uiState.settings.hasSelectedLine ->
                                tr("Tocca per scegliere", "Tap to choose line")
                            isSelectedNonLiveLine && uiState.lineVehicles.isEmpty() ->
                                tr("Stazioni e orari", "Stations & schedule")
                            uiState.settings.dataSourceMode.isFixed ->
                                tr("Solo ${uiState.settings.dataSourceMode.labelIt}", "${uiState.settings.dataSourceMode.labelIt} only")
                            depotCount > 0 && staleOrStuckCount > 0 ->
                                tr(
                                    if (staleOrStuckCount == 1) "$depotCount dep. · 1 fermo" else "$depotCount dep. · $staleOrStuckCount fermi",
                                    "$depotCount depot · $staleOrStuckCount stalled",
                                )
                            depotCount > 0 && activeReliableCount > 0 ->
                                tr("+$depotCount in deposito", "+$depotCount in depot")
                            offRouteCount > 0 && activeReliableCount > 0 ->
                                tr("+$offRouteCount fuori percorso", "+$offRouteCount off-route")
                            staleOrStuckCount == 1 ->
                                tr("1 non aggiornato", "1 outdated")
                            staleOrStuckCount > 1 ->
                                tr("$staleOrStuckCount non aggiornati", "$staleOrStuckCount outdated")
                            positionsAgeMinutes >= 1L ->
                                tr("Posizioni di $positionsAgeMinutes min fa", "Positions $positionsAgeMinutes min old")
                            uiState.onlineSourcesCount > 0 && !showSourceCount ->
                                tr("In diretta", "Live")
                            uiState.onlineSourcesCount == 1 ->
                                tr("1 fonte live", "1 live feed")
                            uiState.onlineSourcesCount > 1 ->
                                tr("${uiState.onlineSourcesCount} fonti live", "${uiState.onlineSourcesCount} live feeds")
                            else -> tr("Linee e fermate", "Lines & stops")
                        }
                        AnimatedContent(
                            targetState = subtitle,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    (fadeIn(tween(170)) + slideInVertically(tween(190)) { it / 3 })
                                        .togetherWith(fadeOut(tween(110)) + slideOutVertically(tween(150)) { -it / 3 })
                                        .using(SizeTransform(clip = false))
                                }
                            },
                            contentAlignment = Alignment.CenterStart,
                            label = "top_pill_subtitle",
                        ) { shownSubtitle ->
                            Text(
                                text = shownSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.settings.dataSourceMode.isFixed) primaryAccent else TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    if (isExpressive) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.cd_select_line),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_select_line),
                            tint = TextSubtitle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (showFavoriteDots) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 4.dp)
                            .testTag("favorite_lines_swipe_dots"),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val isReducedMotionDots = LocalToBusReducedMotion.current
                        for (dotIndex in 0 until favDotCount) {
                            val isActiveDot = dotIndex == favActiveDotIndex
                            val dotWidth by animateDpAsState(
                                targetValue = if (isActiveDot) 9.dp else 2.5.dp,
                                animationSpec = when {
                                    isReducedMotionDots -> snap()
                                    isExpressive -> spring(dampingRatio = 0.78f, stiffness = 520f)
                                    else -> LiquidGlassMotion.silkyFast()
                                },
                                label = "fav_swipe_dot_width_$dotIndex",
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (isActiveDot) {
                                    primaryAccent.copy(alpha = 0.80f)
                                } else {
                                    TextSubtitle.copy(alpha = 0.34f)
                                },
                                animationSpec = if (isReducedMotionDots) snap() else tween(durationMillis = 180),
                                label = "fav_swipe_dot_color_$dotIndex",
                            )
                            Box(
                                modifier = Modifier
                                    .width(dotWidth)
                                    .height(2.5.dp)
                                    .background(dotColor, CircleShape),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Glowing Glass GTT Alerts Button (optional via Settings)
            if (uiState.settings.showServiceAlerts) {
                val bellState = remember(uiState.lineAlerts, uiState.allAlerts, uiState.readAlertFingerprints) {
                    computeAlertsBellUiState(
                        lineAlerts = uiState.lineAlerts,
                        allAlerts = uiState.allAlerts,
                        readAlertFingerprints = uiState.readAlertFingerprints,
                    )
                }
                GttAlertsGlassButton(
                    lineAlertCategory = bellState.lineAlertCategory,
                    hasUnreadGeneralAlerts = bellState.unreadGeneralAlertCount > 0,
                    badgeCount = bellState.badgeCount,
                    isLineAlertBadge = bellState.isLineAlertBadge,
                    isLightBasemap = isLightBasemap,
                    onClick = onOpenAlertsDialog,
                )
            }

            // Discreet optional GPS Location button right beside Refresh
            UserLocationGlassButton(
                isEnabled = uiState.isUserLocationEnabled,
                isLocating = uiState.isLocatingUser && isForegroundActive,
                isLightBasemap = isLightBasemap,
                onClick = onUserLocationTap,
            )

            // Refresh button with integrated circular live-countdown progress ring
            RefreshProgressGlassButton(
                pollProgressFlow = pollProgressFlow,
                isRefreshing = uiState.isRefreshing && isForegroundActive,
                isForegroundActive = isForegroundActive,
                isLightBasemap = isLightBasemap,
                onClick = onRefresh,
                modifier = Modifier.testTag("refresh_map_button"),
            )
        }
    }

    // Unobtrusive Direction Filter + Favorite Stops micro-pills bar
    val hasTwoDirections = directionTermini.size >= 2 && uiState.settings.showRouteLine
    run {
        val chipBarListState = rememberLazyListState()
        // When route patterns finish loading after startup, direction_filter_chip is prepended at
        // index 0 ahead of favorite stops; keep scroll anchored at index 0 unless the user scrolled right.
        LaunchedEffect(hasTwoDirections, uiState.settings.selectedLine) {
            if (hasTwoDirections &&
                chipBarListState.firstVisibleItemIndex <= 1 &&
                chipBarListState.firstVisibleItemScrollOffset == 0
            ) {
                chipBarListState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos {}
                if (chipBarListState.firstVisibleItemIndex == 1 &&
                    chipBarListState.firstVisibleItemScrollOffset == 0
                ) {
                    chipBarListState.scrollToItem(0)
                }
            }
        }
        val isExpressiveChips = ToBusThemeTokens.isExpressive
        val isChipsReducedMotion = LocalToBusReducedMotion.current
        val chipColorScheme = MaterialTheme.colorScheme
        val neutralPillRim = remember {
            liquidGlassRimBrush(topAlpha = 0.46f, midAlpha = 0.14f, bottomAlpha = 0.24f)
        }
        val neutralPillFillBrush = remember {
            Brush.verticalGradient(listOf(Color(0x16FFFFFF), Color.Transparent))
        }
        LazyRow(
            state = chipBarListState,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("favorite_stops_bar"),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "stop_search_chip") {
                StopSearchChip(isLightBasemap = isLightBasemap, rim = neutralPillRim, fill = neutralPillFillBrush, onClick = onOpenStopSearch)
            }
            if (hasTwoDirections) {
                item(key = "direction_filter_chip") {
                    val palettePrimary = Color(uiState.settings.routeColorPalette.primaryArgb)
                    val paletteSecondary = Color(uiState.settings.routeColorPalette.secondaryArgb)
                    val dir0Name = directionTermini[0] ?: tr("Andata", "Outbound")
                    val dir1Name = directionTermini[1] ?: tr("Ritorno", "Inbound")
                    // The dots match the line drawn on the map; the texts keep the tone readable on the pill
                    val outboundDot = Color(uiState.settings.routeColorPalette.lineArgb(0, isDarkBasemap = !isLightBasemap))
                    val inboundDot = Color(uiState.settings.routeColorPalette.lineArgb(1, isDarkBasemap = !isLightBasemap))
                    val activeAccent = when (focusedDirectionFilter) {
                        0 -> palettePrimary
                        1 -> if (uiState.settings.colorByDirection) paletteSecondary else palettePrimary
                        else -> TextPrimary
                    }
                    val isFiltered = focusedDirectionFilter != null
                    val dirInteraction = remember { MutableInteractionSource() }
                    val chipShape = if (isExpressiveChips) {
                        val expressiveDirCorner by animateDpAsState(
                            targetValue = if (isFiltered) 11.dp else 20.dp,
                            animationSpec = if (isChipsReducedMotion) snap() else expressiveFastSpatial(),
                            label = "exp_dir_chip_corner",
                        )
                        RoundedCornerShape(expressiveDirCorner)
                    } else {
                        RoundedCornerShape(999.dp)
                    }
                    val expressiveDirChrome = if (isExpressiveChips) {
                        expressiveMapControlChrome(
                            tone = if (isFiltered) {
                                ExpressiveMapChromeTone.TERTIARY_TONAL
                            } else {
                                ExpressiveMapChromeTone.NEUTRAL
                            },
                            isLightBasemap = isLightBasemap,
                            shadowElevationOverride = 7.dp,
                        )
                    } else {
                        null
                    }
                    val pillBaseFill = if (expressiveDirChrome != null) {
                        expressiveDirChrome.containerColor
                    } else {
                        val animatedGlassFill by animateColorAsState(
                            targetValue = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                            animationSpec = liquidGlassEffectsSpec(),
                            label = "glass_dir_chip_fill",
                        )
                        animatedGlassFill
                    }
                    val dirBorderStroke = if (expressiveDirChrome != null) {
                        BorderStroke(expressiveDirChrome.borderWidth, expressiveDirChrome.borderColor)
                    } else {
                        val dirBorderBrush = remember(isFiltered, activeAccent) {
                            if (isFiltered) {
                                liquidGlassTintedRimBrush(
                                    accent = activeAccent,
                                    topWhiteAlpha = 0.64f,
                                    midAccentAlpha = 0.42f,
                                    bottomAccentAlpha = 0.76f,
                                )
                            } else {
                                neutralPillRim
                            }
                        }
                        BorderStroke(
                            width = if (isFiltered) 1.3.dp else 1.dp,
                            brush = dirBorderBrush,
                        )
                    }
                    val dirFillModifier = if (isExpressiveChips) {
                        Modifier
                    } else {
                        val dirFillBrush = remember(isFiltered, activeAccent) {
                            if (isFiltered) {
                                Brush.verticalGradient(
                                    listOf(activeAccent.copy(alpha = 0.24f), activeAccent.copy(alpha = 0.06f)),
                                )
                            } else {
                                neutralPillFillBrush
                            }
                        }
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                            .background(dirFillBrush)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(
                                interactionSource = dirInteraction,
                                tint = if (isFiltered) activeAccent else Color.White,
                            )
                    }
                    Surface(
                        modifier = Modifier
                            .height(if (isExpressiveChips) 36.dp else 32.dp)
                            .glassInteractive(
                                interactionSource = dirInteraction,
                                hapticKind = LightHapticKind.TAP_SOFT,
                            ) {
                                onCycleDirectionFilter()
                            }
                            .testTag("direction_focus_chip"),
                        shape = chipShape,
                        color = if (isRealGlass()) Color.Transparent else pillBaseFill,
                        shadowElevation = expressiveDirChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
                        border = if (isRealGlass() && !isFiltered) null else dirBorderStroke,
                    ) {
                        Box(
                            modifier = dirFillModifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            AnimatedContent(
                                targetState = focusedDirectionFilter,
                                transitionSpec = {
                                    if (isChipsReducedMotion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        (fadeIn(tween(150)) + slideInVertically(tween(170)) { -it / 4 })
                                            .togetherWith(fadeOut(tween(100)))
                                            .using(SizeTransform(clip = false))
                                    }
                                },
                                label = "direction_chip_transition",
                            ) { dirFilter ->
                                Row(
                                    modifier = Modifier.padding(horizontal = if (isExpressiveChips) 12.dp else 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val lightDotBorder = if (isExpressiveChips && !ToBusThemeTokens.isDarkSurface) {
                                        Modifier.border(0.75.dp, chipColorScheme.outline.copy(alpha = 0.55f), CircleShape)
                                    } else {
                                        Modifier
                                    }
                                    if (dirFilter == null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isExpressiveChips) 7.5.dp else 7.dp)
                                                    .background(outboundDot, CircleShape)
                                                    .then(lightDotBorder),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(if (isExpressiveChips) 7.5.dp else 7.dp)
                                                    .background(
                                                        color = if (uiState.settings.colorByDirection) {
                                                            inboundDot
                                                        } else {
                                                            outboundDot
                                                        },
                                                        shape = CircleShape,
                                                    )
                                                    .then(lightDotBorder),
                                            )
                                        }
                                        Text(
                                            text = tr("2 direzioni", "2 directions"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isExpressiveChips) chipColorScheme.onSurface else TextPrimary,
                                            maxLines = 1,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(if (isExpressiveChips) 8.dp else 7.dp)
                                                .background(activeAccent, CircleShape)
                                                .then(lightDotBorder),
                                        )
                                        Text(
                                            text = "→ ${if (dirFilter == 0) dir0Name else dir1Name}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isExpressiveChips) chipColorScheme.onTertiaryContainer else activeAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 280.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            items(uiState.favoriteStops, key = { it.stopId }) { fav ->
                val favPrimary = ToBusThemeTokens.primaryAccent
                val isSelectedFav = uiState.selectedStop?.stopId.equals(fav.stopId, ignoreCase = true)
                val favInteraction = remember { MutableInteractionSource() }
                val favLabel = remember(fav.name) { shortTurinPlaceName(fav.name) }
                val favShape = if (isExpressiveChips) {
                    val expressiveFavCorner by animateDpAsState(
                        targetValue = if (isSelectedFav) 11.dp else 20.dp,
                        animationSpec = if (isChipsReducedMotion) snap() else expressiveFastSpatial(),
                        label = "exp_fav_chip_corner_${fav.stopId}",
                    )
                    RoundedCornerShape(expressiveFavCorner)
                } else {
                    RoundedCornerShape(999.dp)
                }
                val expressiveFavChrome = if (isExpressiveChips) {
                    expressiveMapControlChrome(
                        tone = if (isSelectedFav) {
                            ExpressiveMapChromeTone.PRIMARY_SOLID
                        } else {
                            ExpressiveMapChromeTone.NEUTRAL
                        },
                        isLightBasemap = isLightBasemap,
                        shadowElevationOverride = if (isSelectedFav) 8.dp else 7.dp,
                    )
                } else {
                    null
                }
                val favBorderStroke = if (expressiveFavChrome != null) {
                    BorderStroke(expressiveFavChrome.borderWidth, expressiveFavChrome.borderColor)
                } else {
                    val favBorderBrush = remember(isSelectedFav, favPrimary) {
                        if (isSelectedFav) {
                            liquidGlassTintedRimBrush(
                                accent = favPrimary,
                                topWhiteAlpha = 0.66f,
                                midAccentAlpha = 0.44f,
                                bottomAccentAlpha = 0.78f,
                            )
                        } else {
                            neutralPillRim
                        }
                    }
                    BorderStroke(
                        width = if (isSelectedFav) 1.25.dp else 1.dp,
                        brush = favBorderBrush,
                    )
                }
                val favFillModifier = if (isExpressiveChips) {
                    Modifier
                } else {
                    val favFillBrush = remember(isSelectedFav, favPrimary) {
                        if (isSelectedFav) {
                            Brush.verticalGradient(
                                listOf(favPrimary.copy(alpha = 0.26f), favPrimary.copy(alpha = 0.06f)),
                            )
                        } else {
                            neutralPillFillBrush
                        }
                    }
                    Modifier
                        .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                        .background(favFillBrush)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                        .liquidGlassSpecularPress(
                            interactionSource = favInteraction,
                            tint = if (isSelectedFav) favPrimary else Color.White,
                        )
                }
                val favBaseFill = if (expressiveFavChrome != null) {
                    expressiveFavChrome.containerColor
                } else {
                    val animatedGlassFavFill by animateColorAsState(
                        targetValue = if (isLightBasemap) OverlayPillLightMapFill else OverlayPillFill,
                        animationSpec = liquidGlassEffectsSpec(),
                        label = "glass_fav_chip_fill_${fav.stopId}",
                    )
                    animatedGlassFavFill
                }
                Surface(
                    modifier = Modifier
                        .animateItem()
                        .height(if (isExpressiveChips) 36.dp else 32.dp)
                        .glassInteractive(
                            interactionSource = favInteraction,
                            hapticKind = LightHapticKind.SWITCH_STOP,
                        ) { onOpenFavoriteStop(fav) }
                        .testTag("favorite_stop_chip_${fav.stopId}"),
                    shape = favShape,
                    color = if (isRealGlass()) Color.Transparent else favBaseFill,
                    shadowElevation = expressiveFavChrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
                    border = if (isRealGlass() && !isSelectedFav) null else favBorderStroke,
                ) {
                    Box(
                        modifier = favFillModifier,
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isExpressiveChips) 11.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = if (isExpressiveChips && isSelectedFav) chipColorScheme.onPrimary else favPrimary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = favLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isExpressiveChips && isSelectedFav) chipColorScheme.onPrimary else TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 128.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .background(
                                        color = if (isExpressiveChips) {
                                            if (isSelectedFav) chipColorScheme.onPrimary.copy(alpha = 0.22f) else chipColorScheme.secondaryContainer
                                        } else {
                                            favPrimary.copy(alpha = 0.20f)
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = lineDisplayName(fav.lineCode),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isExpressiveChips) {
                                        if (isSelectedFav) chipColorScheme.onPrimary else chipColorScheme.onSecondaryContainer
                                    } else {
                                        favPrimary
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingUpdate = uiState.availableUpdate
    val showUpdateBanner = pendingUpdate != null &&
        !showMapHint &&
        !uiState.isUpdateDialogOpen &&
        uiState.selectedVehicle == null &&
        uiState.selectedStop == null
    val isBannerReducedMotion = LocalToBusReducedMotion.current
    AnimatedVisibility(
        visible = showMapHint,
        // The first thing a new user meets on the map: it comes down on a spring, like the cards
        enter = if (isBannerReducedMotion) {
            EnterTransition.None
        } else {
            fadeIn(tween(160)) +
                slideInVertically(spring(dampingRatio = 0.62f, stiffness = 320f)) { -it / 2 } +
                scaleIn(spring(dampingRatio = 0.62f, stiffness = 320f), initialScale = 0.90f, transformOrigin = TransformOrigin(0.5f, 0f))
        },
        exit = if (isBannerReducedMotion) {
            ExitTransition.None
        } else {
            fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 } +
                scaleOut(tween(180), targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            MapHintBanner(
                isTram = isTurinTramLine(uiState.settings.selectedLine),
                isLightBasemap = isLightBasemap,
                onDismiss = onDismissMapHint,
                modifier = Modifier.widthIn(max = 460.dp),
            )
        }
    }
    AnimatedVisibility(
        visible = showUpdateBanner,
        enter = if (isBannerReducedMotion) EnterTransition.None else fadeIn(tween(220)) + slideInVertically(tween(240)) { -it / 2 },
        exit = if (isBannerReducedMotion) ExitTransition.None else fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        if (pendingUpdate != null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                UpdateAvailableBanner(
                    update = pendingUpdate,
                    isLightBasemap = isLightBasemap,
                    onOpenDialog = onOpenUpdateDialog,
                    onDismiss = onDismissUpdateBanner,
                    modifier = Modifier.widthIn(max = 460.dp),
                )
            }
        }
    }

    if (topToastSlot != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            topToastSlot()
        }
    }
}
}

/** The search of stops had no sign of its own on the map: it was one more tab behind the name of the line. */
@Composable
private fun StopSearchChip(isLightBasemap: Boolean, rim: Brush, fill: Brush, onClick: () -> Unit) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val interaction = remember { MutableInteractionSource() }
    val chrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.NEUTRAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 7.dp,
        )
    } else {
        null
    }
    val ink = if (isExpressive) MaterialTheme.colorScheme.onSurface else TextPrimary
    Surface(
        modifier = Modifier
            .height(if (isExpressive) 36.dp else 32.dp)
            .glassInteractive(interactionSource = interaction, hapticKind = null, onClick = onClick)
            .testTag("stop_search_chip"),
        shape = RoundedCornerShape(if (isExpressive) 20.dp else 999.dp),
        color = when {
            isRealGlass() -> Color.Transparent
            chrome != null -> chrome.containerColor
            isLightBasemap -> OverlayPillLightMapFill
            else -> OverlayPillFill
        },
        shadowElevation = chrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = when {
            chrome != null -> BorderStroke(chrome.borderWidth, chrome.borderColor)
            isRealGlass() -> null
            else -> BorderStroke(1.dp, rim)
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 99.dp }) else Modifier)
                            .background(fill)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                            .liquidGlassSpecularPress(interactionSource = interaction, tint = Color.White)
                    },
                )
                .padding(horizontal = if (isExpressive) 12.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
            Text(
                text = tr("Cerca fermata", "Find a stop"),
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

/** Stays until the first vehicle or stop is opened, or until it is closed: then it never comes back. */
@Composable
private fun MapHintBanner(isTram: Boolean, isLightBasemap: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val chrome = if (isExpressive) {
        expressiveMapControlChrome(
            tone = ExpressiveMapChromeTone.PRIMARY_TONAL,
            isLightBasemap = isLightBasemap,
            shadowElevationOverride = 8.dp,
        )
    } else {
        null
    }
    val ink = if (isExpressive) colorScheme.onPrimaryContainer else TextPrimary
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier.testTag("map_hint_banner"),
        shape = RoundedCornerShape(24.dp),
        color = when {
            chrome != null -> chrome.containerColor
            isRealGlass() -> Color.Transparent
            isLightBasemap -> OverlayPillLightMapFill
            else -> Color(0xEB111622)
        },
        shadowElevation = chrome?.shadowElevation ?: LiquidGlassElevation.MapChip,
        border = if (chrome != null) {
            BorderStroke(chrome.borderWidth, chrome.borderColor)
        } else {
            BorderStroke(1.dp, liquidGlassTintedRimBrush(ToBusThemeTokens.primaryAccent))
        },
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (isExpressive) {
                        Modifier
                    } else {
                        Modifier
                            .then(if (isRealGlass()) Modifier.realGlass({ 24.dp }) else Modifier)
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                    },
                )
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The same vehicle the card will show once one is tapped: the hint already shows what it speaks of
            InteractiveVehicleBadge(
                isTram = isTram,
                badgeAccent = ToBusThemeTokens.primaryAccent,
                isMoving = true,
                speedKmh = null,
                isAtTerminus = false,
                isInDepot = false,
                hasWarning = false,
                isCrowded = false,
                vehicleKey = "map_hint",
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = tr(
                    "Tocca un mezzo per seguirlo. Da vicino, tocca una fermata per gli arrivi.",
                    "Tap a vehicle to follow it. Zoom in and tap a stop to see its arrivals.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = ink,
                modifier = Modifier.weight(1f, fill = false),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .glassInteractive(interactionSource = interaction, hapticKind = LightHapticKind.TAP_SOFT, onClick = onDismiss)
                    .testTag("map_hint_dismiss"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi suggerimento", "Dismiss hint"),
                    tint = ink,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private const val FULL_STATUS_MIN_SCALE = 0.88f

/** What the selected line is doing: [full] wherever it fits, [short] on small phones or with large text. */
private data class LineStatusText(val full: String, val short: String)

/**
 * The most important words of the map, never cut to "Ness…": the short text replaces the full one when that would
 * have to shrink below [FULL_STATUS_MIN_SCALE]. Beyond that, large text is better served by fewer words than by small ones.
 */
@Composable
private fun LineStatusTitle(status: LineStatusText, key: Any) {
    val style = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints {
        val fullFits = remember(status.full, style, constraints.maxWidth, LocalDensity.current) {
            textMeasurer.measure(status.full, style, maxLines = 1).size.width * FULL_STATUS_MIN_SCALE <= constraints.maxWidth
        }
        HeroEntranceText(
            text = if (fullFits) status.full else status.short,
            key = key,
            style = style,
            color = TextPrimary,
            modifier = Modifier.shrinkToFit(minScale = 0.75f),
        )
    }
}

/** Draws the content smaller, down to [minScale], when it is wider than the room it has. Its height does not change. */
private fun Modifier.shrinkToFit(minScale: Float): Modifier = layout { measurable, constraints ->
    val room = constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (room / minScale).toInt()))
    val scale = (room.toFloat() / placeable.width.coerceAtLeast(1)).coerceAtMost(1f)
    layout(placeable.width.coerceAtMost(room), placeable.height) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    }
}
