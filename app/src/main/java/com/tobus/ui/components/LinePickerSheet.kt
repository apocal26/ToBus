package com.tobus.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.LineSummary
import com.tobus.data.model.StopSearchEntry
import com.tobus.data.model.TransitStop
import com.tobus.data.model.tr
import com.tobus.data.network.GtfsRtProtobufParser
import com.tobus.data.network.GtfsStaticScheduleAndSearch.StopSearchFilterMode
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveMotion
import androidx.compose.animation.animateColorAsState
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassFastSpec
import com.tobus.ui.glass.performLightHaptic
import androidx.compose.ui.platform.LocalView
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.UserLocationState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val ExpressiveSheetTopShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
// Fully opaque obsidian-slate sheet surface avoids cross-window / SurfaceFlinger alpha-blending overhead
// over the OpenGL MapView while keeping the crisp Liquid Glass top rim & frosted cards.
private val SheetOpaqueContainerColor = Color(0xFF0E111A)
private val SheetHeaderTopWash = Brush.verticalGradient(
    colors = listOf(Color(0x1CFFFFFF), Color(0x06FFFFFF), Color.Transparent),
)
private val SheetTopRimBrush = Brush.verticalGradient(
    colors = listOf(Color(0x46FFFFFF), Color(0x14FFFFFF), Color.Transparent),
)

internal fun moveFavoriteLineByStep(
    favoriteLines: List<String>,
    lineCode: String,
    delta: Int,
): List<String>? {
    if (delta == 0 || favoriteLines.size < 2) return null
    val cleanTarget = lineCode.trim()
    val idx = favoriteLines.indexOfFirst { it.equals(cleanTarget, ignoreCase = true) }
    if (idx < 0) return null
    val nextIdx = idx + delta
    if (nextIdx !in favoriteLines.indices) return null
    val updated = favoriteLines.toMutableList()
    val moved = updated.removeAt(idx)
    updated.add(nextIdx, moved)
    return updated
}

/**
 * In-window Line & Stop Picker sheet designed for locked 90/120fps scrolling:
 * - Lives directly inside the main Activity window (NO translucent ModalBottomSheet Dialog window).
 * - Uses an opaque deep-obsidian surface with glass rim & cards (zero GPU overdraw / SurfaceFlinger blending).
 * - Gives [LazyVerticalGrid] and [LazyColumn] direct `weight(1f)` ownership with ZERO nested-scroll
 *   or AnchoredDraggable gesture competition.
 * - Downward swipe-to-dismiss lives exclusively on the top header handle bar.
 */
@Composable
fun LinePickerSheet(
    selectedLine: String,
    activeLines: List<LineSummary>,
    favoriteLines: List<String> = emptyList(),
    favoriteStops: List<FavoriteStop> = emptyList(),
    favoriteStopIds: Set<String> = emptySet(),
    recentSearchedStops: List<StopSearchEntry> = emptyList(),
    stopSearchResults: List<StopSearchEntry>,
    stopSearchUnfilteredCount: Int = 0,
    isLoadingStopIndex: Boolean,
    isLoadingLines: Boolean = false,
    lineCatalogError: String? = null,
    userLocation: UserLocationState?,
    isGlobalLineCountsUpstreamEmpty: Boolean = false,
    onSelectLine: (String) -> Unit,
    onToggleFavoriteLine: (String) -> Unit = {},
    onReorderFavoriteLines: (List<String>) -> Unit = {},
    onSearchStops: (String) -> Unit,
    onSearchStopsWithFilter: ((String, StopSearchFilterMode) -> Unit)? = null,
    onSelectStop: (StopSearchEntry) -> Unit,
    onToggleFavoriteStop: (TransitStop) -> Unit = {},
    onClearRecentStops: () -> Unit = {},
    onRequestUserLocation: (() -> Unit)? = null,
    onRetryLoadLines: () -> Unit = {},
    onDismiss: () -> Unit,
    isInitialSetup: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var activeTab by remember { mutableStateOf(PickerTab.LINES) }
    var lineQuery by remember { mutableStateOf("") }
    var stopQuery by remember { mutableStateOf("") }
    var stopFilter by remember { mutableStateOf(StopSearchFilterMode.ALL) }
    var showInactiveLines by remember { mutableStateOf(false) }
    var reorderingLineCode by remember { mutableStateOf<String?>(null) }

    // Freeze activeLines snapshot while the picker is open so background telemetry never causes
    // grid recompositions mid-scroll; allow upgrade from empty, single-line, larger catalog, or 0-count fallback.
    var stableActiveLines by remember { mutableStateOf(activeLines) }
    LaunchedEffect(activeLines) {
        val shouldUpdate = when {
            stableActiveLines.isEmpty() && activeLines.isNotEmpty() -> true
            stableActiveLines.size <= 1 && activeLines.size > 1 -> true
            activeLines.size > stableActiveLines.size -> true
            stableActiveLines.none { it.activeVehicleCount > 0 } && activeLines.any { it.activeVehicleCount > 0 } -> true
            else -> false
        }
        if (shouldUpdate) {
            stableActiveLines = activeLines
        }
    }

    LaunchedEffect(selectedLine, favoriteLines, userLocation) {
        if ((stopFilter == StopSearchFilterMode.ACTIVE_LINE && selectedLine.isBlank()) ||
            (stopFilter == StopSearchFilterMode.FAVORITE_LINES && favoriteLines.isEmpty()) ||
            (stopFilter == StopSearchFilterMode.NEARBY && userLocation == null)
        ) {
            stopFilter = StopSearchFilterMode.ALL
        }
    }

    LaunchedEffect(Unit) {
        if (stopSearchResults.isEmpty()) {
            // Brief yield so the sheet opening spring settles cleanly before pre-warming stops.
            delay(110L)
            val withFilter = onSearchStopsWithFilter
            if (withFilter != null) {
                withFilter(stopQuery, stopFilter)
            } else {
                onSearchStops(stopQuery)
            }
        }
    }

    LaunchedEffect(activeTab, stopQuery, stopFilter) {
        if (activeTab == PickerTab.STOPS) {
            val withFilter = onSearchStopsWithFilter
            if (withFilter != null) {
                withFilter(stopQuery, stopFilter)
            } else {
                onSearchStops(stopQuery)
            }
        }
    }

    val cleanedLineQuery = remember(lineQuery) { lineQuery.trim().uppercase() }
    val normalizedLineQuery = remember(cleanedLineQuery) {
        if (cleanedLineQuery.isEmpty()) {
            ""
        } else {
            GtfsRtProtobufParser.normalizeGttLineCode(cleanedLineQuery)
                .takeIf { it.isNotBlank() && it != "?" }
                ?: cleanedLineQuery
        }
    }
    val matchesLineQuery: (String) -> Boolean = remember(cleanedLineQuery, normalizedLineQuery) {
        { code ->
            cleanedLineQuery.isEmpty() ||
                code.contains(cleanedLineQuery, ignoreCase = true) ||
                (normalizedLineQuery.isNotEmpty() && code.contains(normalizedLineQuery, ignoreCase = true))
        }
    }
    val activeByCode = remember(stableActiveLines) {
        stableActiveLines.associateBy { it.lineCode.uppercase() }
    }
    val favoriteCodesNormalized = remember(favoriteLines) {
        favoriteLines.map {
            val raw = it.trim().uppercase()
            if (raw.isEmpty()) "" else GtfsRtProtobufParser.normalizeGttLineCode(raw).takeIf { c -> c.isNotBlank() && c != "?" } ?: raw
        }.filter { it.isNotEmpty() }.distinct()
    }
    val favoriteSet = remember(favoriteCodesNormalized) { favoriteCodesNormalized.toSet() }
    val trimmedStopQuery = remember(stopQuery) { stopQuery.trim() }
    val userLatForPrecompute = userLocation?.lat
    val userLonForPrecompute = userLocation?.lon
    var precomputedStopHubs by remember { mutableStateOf<List<StopHubUiModel>?>(null) }
    LaunchedEffect(
        stopSearchResults,
        trimmedStopQuery,
        selectedLine,
        favoriteSet,
        favoriteStopIds,
        stopFilter,
        userLatForPrecompute,
        userLonForPrecompute,
    ) {
        if (stopSearchResults.isEmpty()) {
            precomputedStopHubs = emptyList()
        } else {
            val grouped = withContext(Dispatchers.Default) {
                StopSearchGrouping.groupStopsIntoHubs(
                    entries = stopSearchResults,
                    query = trimmedStopQuery,
                    selectedLine = selectedLine,
                    favoriteLines = favoriteSet,
                    favoriteStopIds = favoriteStopIds,
                    filterMode = stopFilter,
                    userLat = userLatForPrecompute,
                    userLon = userLonForPrecompute,
                )
            }
            precomputedStopHubs = grouped
        }
    }
    val favoriteSummaries = remember(favoriteCodesNormalized, activeByCode, matchesLineQuery) {
        favoriteCodesNormalized
            .filter { code -> matchesLineQuery(code) }
            .map { code ->
                activeByCode[code] ?: LineSummary(
                    lineCode = code,
                    rawRouteIds = setOf(code),
                    activeVehicleCount = 0,
                )
            }
    }
    val filteredLines = remember(stableActiveLines, cleanedLineQuery, matchesLineQuery) {
        if (cleanedLineQuery.isEmpty()) {
            stableActiveLines
        } else {
            stableActiveLines.filter { matchesLineQuery(it.lineCode) }
        }
    }
    val regularLines = remember(filteredLines, favoriteSet) {
        filteredLines.filterNot { favoriteSet.contains(it.lineCode.uppercase()) }
    }
    val (activeRegularLines, inactiveRegularLines) = remember(regularLines) {
        val active = ArrayList<LineSummary>(regularLines.size)
        val inactive = ArrayList<LineSummary>(regularLines.size)
        for (item in regularLines) {
            if (item.activeVehicleCount > 0 || GtfsRtProtobufParser.isNonLiveTrackedLine(item.lineCode)) {
                active.add(item)
            } else {
                inactive.add(item)
            }
        }
        active to inactive
    }
    // When live telemetry is active, keep 0-vehicle lines cleanly tucked in a dedicated bottom
    // section (while keeping METRO always visible among active lines); when offline/catalog-only
    // (0 live-tracked lines total), display the catalog directly.
    val hasActiveAny = activeRegularLines.any { it.activeVehicleCount > 0 } ||
        favoriteSummaries.any { it.activeVehicleCount > 0 }
    val collapseZeroCountLines = hasActiveAny && !isGlobalLineCountsUpstreamEmpty
    val primaryRegularLines = if (collapseZeroCountLines) activeRegularLines else regularLines
    val bottomInactiveLines = if (collapseZeroCountLines) inactiveRegularLines else emptyList()
    val isLineQueryActive = cleanedLineQuery.isNotEmpty()
    LaunchedEffect(isLineQueryActive) {
        if (isLineQueryActive) {
            showInactiveLines = true
        }
    }
    val isInactiveExpanded = showInactiveLines
    val exactMatchExists = remember(filteredLines, favoriteSummaries, cleanedLineQuery, normalizedLineQuery) {
        cleanedLineQuery.isNotEmpty() &&
            (filteredLines.any {
                it.lineCode.equals(cleanedLineQuery, ignoreCase = true) ||
                    it.lineCode.equals(normalizedLineQuery, ignoreCase = true)
            } ||
                favoriteSummaries.any {
                    it.lineCode.equals(cleanedLineQuery, ignoreCase = true) ||
                        it.lineCode.equals(normalizedLineQuery, ignoreCase = true)
                })
    }

    val canReorderFavorites = favoriteCodesNormalized.size >= 2 && cleanedLineQuery.isEmpty()
    LaunchedEffect(canReorderFavorites, favoriteSet, activeTab) {
        if (!canReorderFavorites || activeTab != PickerTab.LINES ||
            (reorderingLineCode != null && !favoriteSet.contains(reorderingLineCode!!.uppercase()))
        ) {
            reorderingLineCode = null
        }
    }
    val favoriteOrderMap = remember(favoriteCodesNormalized) {
        favoriteCodesNormalized.mapIndexed { idx, code -> code.uppercase() to idx }.toMap()
    }
    val latestOnSelectLine by rememberUpdatedState(onSelectLine)
    val latestOnToggleFavoriteLine by rememberUpdatedState(onToggleFavoriteLine)
    val latestOnReorderFavoriteLines by rememberUpdatedState(onReorderFavoriteLines)
    val latestOnSelectStop by rememberUpdatedState(onSelectStop)
    val latestOnRetryLoadLines by rememberUpdatedState(onRetryLoadLines)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val activeNowCount = remember(stableActiveLines) {
        stableActiveLines.count {
            it.activeVehicleCount > 0 || GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode)
        }
    }

    val sheetScope = rememberCoroutineScope()
    val view = LocalView.current
    val headerDragOffsetY = remember { Animatable(0f) }
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 72.dp.toPx() }
    val sharedStarPath = remember(density) {
        with(density) { buildSharedStarPath(32.dp.toPx(), 6.8.dp.toPx()) }
    }
    val sharedStarOutlineStroke = remember(density) {
        with(density) { Stroke(width = 1.25.dp.toPx()) }
    }
    val linesListState = rememberLazyListState()
    val stopListState = rememberLazyListState()

    BackHandler(enabled = !isInitialSetup, onBack = latestOnDismiss)
    BackHandler(enabled = reorderingLineCode != null) { reorderingLineCode = null }

    // Observe IME visibility via derivedStateOf so per-frame keyboard height changes
    // never recompose the whole sheet while .imePadding() slides smoothly in layout phase.
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val isTabletWide = maxWidth >= 740.dp
        val isTightHeight = maxHeight < 520.dp
        val horizontalPad = if (isTabletWide) 24.dp else 20.dp
        val isCompactStopsHeader = activeTab == PickerTab.STOPS && !isInitialSetup
        val isCompactTypingMode = activeTab == PickerTab.STOPS && (isImeVisible || isTightHeight) && !isInitialSetup

        val sheetTopPadding = if (isImeVisible || isTightHeight) 4.dp else if (isTabletWide) 18.dp else 22.dp
        val sheetHeightFraction = if (isImeVisible || isTightHeight) 1f else if (isTabletWide) 0.90f else 0.93f
        val typingTopSpacer = if (isCompactTypingMode) 10.dp else 0.dp
        val postSearchSpacer = if (activeTab == PickerTab.STOPS) 8.dp else 12.dp

        val isExpressive = ToBusThemeTokens.isExpressive
        val colorScheme = MaterialTheme.colorScheme
        val activeSheetShape = if (isExpressive) ExpressiveSheetTopShape else SheetTopShape

        // Clickable scrim behind sheet (absorbs map touches; non-dismissible during initial line choice)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isExpressive) colorScheme.scrim.copy(alpha = 0.56f) else Color(0xDC05070D))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isInitialSetup,
                    onClick = latestOnDismiss,
                ),
        )

        // Opaque dark-glass sheet body — NO outer .clip(SheetTopShape) so the GPU never
        // evaluates a rounded-rect path clip over the scrolling list every frame.
        // Smoothly expands to full height when keyboard opens so landscape tablets & phones keep spacious results.
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = sheetTopPadding)
                .widthIn(max = if (isTabletWide) 940.dp else 580.dp)
                .fillMaxWidth()
                .fillMaxHeight(sheetHeightFraction)
                .graphicsLayer { translationY = headerDragOffsetY.value }
                .background(
                    if (isExpressive) colorScheme.surfaceContainerLow else SheetOpaqueContainerColor,
                    activeSheetShape,
                )
                .then(
                    if (isExpressive) {
                        Modifier.border(
                            width = 1.dp,
                            color = colorScheme.outlineVariant.copy(alpha = 0.32f),
                            shape = activeSheetShape,
                        )
                    } else {
                        Modifier.border(width = 1.dp, brush = SheetTopRimBrush, shape = activeSheetShape)
                    },
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .imePadding(),
        ) {
            val isReducedMotion = com.tobus.ui.glass.LocalToBusReducedMotion.current
            // Dedicated top grab handle & header — collapses smoothly with spring physics while typing
            // in Stops tab so the search bar & results get maximum vertical room above the keyboard.
            AnimatedVisibility(
                visible = !isCompactTypingMode,
                enter = if (isReducedMotion) {
                    EnterTransition.None
                } else {
                    expandVertically(animationSpec = if (isExpressive) ExpressiveMotion.defaultSpatial() else spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeIn(tween(150))
                },
                exit = if (isReducedMotion) {
                    ExitTransition.None
                } else {
                    shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 500f)) + fadeOut(tween(100))
                },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isExpressive) Modifier else Modifier.background(SheetHeaderTopWash, activeSheetShape),
                        )
                        .then(
                            if (!isInitialSetup) {
                                Modifier.pointerInput(dismissThresholdPx, isExpressive, isReducedMotion) {
                                    detectVerticalDragGestures(
                                        onVerticalDrag = { _, dragAmount ->
                                            val next = (headerDragOffsetY.value + dragAmount).coerceAtLeast(0f)
                                            sheetScope.launch { headerDragOffsetY.snapTo(next) }
                                        },
                                        onDragEnd = {
                                            if (headerDragOffsetY.value >= dismissThresholdPx) {
                                                latestOnDismiss()
                                            } else {
                                                sheetScope.launch {
                                                    if (isReducedMotion) {
                                                        headerDragOffsetY.snapTo(0f)
                                                    } else {
                                                        headerDragOffsetY.animateTo(
                                                            0f,
                                                            animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onDragCancel = {
                                            sheetScope.launch {
                                                if (isReducedMotion) {
                                                    headerDragOffsetY.snapTo(0f)
                                                } else {
                                                    headerDragOffsetY.animateTo(
                                                        0f,
                                                        animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else LiquidGlassMotion.silkyFast(),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(
                            start = horizontalPad,
                            end = horizontalPad,
                            top = if (isCompactStopsHeader) 10.dp else 12.dp,
                            bottom = if (isCompactStopsHeader) 8.dp else 12.dp,
                        ),
                ) {
                if (!isInitialSetup) {
                    val isDraggingHeader by remember { derivedStateOf { headerDragOffsetY.value > 2f } }
                    val glassHandleWidth = if (isExpressive) {
                        38.dp
                    } else {
                        val animW by animateDpAsState(
                            targetValue = if (isDraggingHeader) 52.dp else 40.dp,
                            animationSpec = liquidGlassFastSpec(),
                            label = "picker_glass_handle_w",
                        )
                        animW
                    }
                    val glassHandleColor = if (isExpressive) {
                        colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
                    } else {
                        val animC by animateColorAsState(
                            targetValue = if (isDraggingHeader) Color(0xB8FFFFFF) else Color(0x4EFFFFFF),
                            animationSpec = liquidGlassEffectsSpec(160),
                            label = "picker_glass_handle_c",
                        )
                        animC
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = if (isCompactStopsHeader) 6.dp else 10.dp)
                            .width(glassHandleWidth)
                            .height(4.dp)
                            .background(glassHandleColor, CircleShape),
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AnimatedContent(
                        targetState = activeTab,
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            if (isReducedMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(100))
                            }
                        },
                        label = "picker_header_tab_swap",
                    ) { headerTab ->
                        if (headerTab == PickerTab.STOPS) {
                            val secondaryAccent = ToBusThemeTokens.secondaryAccent
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = tr("Fermate", "Stops"),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TextHero,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val stopsPillFg = when {
                                    isExpressive && userLocation != null -> colorScheme.onSecondaryContainer
                                    isExpressive -> colorScheme.onSurfaceVariant
                                    userLocation != null -> secondaryAccent
                                    else -> TextSubtitle
                                }
                                Row(
                                    modifier = Modifier
                                        .background(
                                            if (userLocation != null) {
                                                if (isExpressive) colorScheme.secondaryContainer else secondaryAccent.copy(alpha = 0.14f)
                                            } else {
                                                if (isExpressive) colorScheme.surfaceContainerHigh else Color(0x14FFFFFF)
                                            },
                                            PillShape,
                                        )
                                        .then(
                                            if (isExpressive) {
                                                Modifier
                                            } else {
                                                Modifier.border(
                                                    1.dp,
                                                    if (userLocation != null) secondaryAccent.copy(alpha = 0.34f) else Color(0x20FFFFFF),
                                                    PillShape,
                                                )
                                            },
                                        )
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(
                                                when {
                                                    isExpressive && userLocation != null -> colorScheme.onSecondaryContainer
                                                    userLocation != null -> secondaryAccent
                                                    else -> TextTertiary
                                                },
                                                CircleShape,
                                            ),
                                    )
                                    Text(
                                        text = if (userLocation != null) {
                                            tr("Vicino a te", "Near you")
                                        } else {
                                            tr("Torino", "Turin")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = stopsPillFg,
                                    )
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (isInitialSetup) {
                                        tr("Scegli la tua linea", "Choose your line")
                                    } else {
                                        tr("Linea GTT", "GTT Line")
                                    },
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = TextHero,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = when {
                                        isInitialSetup && !isGlobalLineCountsUpstreamEmpty && activeNowCount > 0 ->
                                            tr(
                                                "$activeNowCount linee attive ora · usata su mappa e widget",
                                                "$activeNowCount active lines now · used on map & widgets",
                                            )
                                        isInitialSetup && stableActiveLines.isNotEmpty() ->
                                            tr(
                                                "${stableActiveLines.size} linee GTT disponibili · usata su mappa e widget",
                                                "${stableActiveLines.size} GTT lines available · used on map & widgets",
                                            )
                                        isInitialSetup ->
                                            tr("Seleziona la linea da seguire su mappa e widget", "Select the line to track on map and widgets")
                                        !isGlobalLineCountsUpstreamEmpty && activeNowCount > 0 ->
                                            tr("$activeNowCount linee attive ora su Torino", "$activeNowCount active lines in Turin now")
                                        stableActiveLines.isNotEmpty() ->
                                            tr("${stableActiveLines.size} linee GTT disponibili · tocca o cerca", "${stableActiveLines.size} GTT lines available · tap or search")
                                        else ->
                                            tr("Cerca o inserisci il numero della linea", "Search or enter the line number")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (!isInitialSetup) {
                        GlassCircleIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            onClick = latestOnDismiss,
                            hapticKind = null,
                            modifier = Modifier.testTag("close_line_picker_button"),
                        )
                    }
                }
                }
            }

            if (typingTopSpacer > 0.dp) {
                Spacer(modifier = Modifier.height(typingTopSpacer))
            }

            // Segmented switcher & search input: side-by-side command bar on tablet, compact stack on phone
            val focusManager = LocalFocusManager.current
            val primaryAccent = ToBusThemeTokens.primaryAccent
            val secondaryAccent = ToBusThemeTokens.secondaryAccent
            val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

            val searchFieldContent: @Composable (Modifier) -> Unit = { fieldModifier ->
                if (activeTab == PickerTab.LINES) {
                    OutlinedTextField(
                        value = lineQuery,
                        onValueChange = { if (it.length <= 10) lineQuery = it },
                        modifier = fieldModifier.testTag("line_search_input"),
                        placeholder = {
                            Text(
                                text = tr("Cerca linea (es. 4, 15, 55, 68, SF2…)", "Search line (e.g. 4, 15, 55, 68, SF2…)"),
                                color = TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = TextSubtitle,
                            )
                        },
                        trailingIcon = if (lineQuery.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { lineQuery = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Cancella ricerca", "Clear search"),
                                        tint = TextSubtitle,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        shape = PillShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (isExpressive) RegularTileFill else Color(0xFF1D2434),
                            unfocusedContainerColor = RegularTileFill,
                            focusedBorderColor = primaryAccent.copy(alpha = if (isExpressive) 0.72f else 0.86f),
                            unfocusedBorderColor = if (isExpressive) GlassPillBorder else Color(0x2EFFFFFF),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextBody,
                            cursorColor = primaryAccent,
                        ),
                    )
                } else {
                    OutlinedTextField(
                        value = stopQuery,
                        onValueChange = { if (it.length <= 42) stopQuery = it },
                        modifier = fieldModifier.testTag("stop_search_input"),
                        placeholder = {
                            Text(
                                text = tr("Es. Porta Nuova 12, #317, Politecnico…", "E.g. Porta Nuova 12, #317, Politecnico…"),
                                color = TextTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = secondaryAccent,
                            )
                        },
                        trailingIcon = if (stopQuery.isNotEmpty()) {
                            {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .clickable { stopQuery = "" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Cancella ricerca", "Clear search"),
                                        tint = TextSubtitle,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        shape = PillShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (isExpressive) RegularTileFill else Color(0xFF1D2434),
                            unfocusedContainerColor = RegularTileFill,
                            focusedBorderColor = secondaryAccent.copy(alpha = if (isExpressive) 0.72f else 0.86f),
                            unfocusedBorderColor = if (isExpressive) GlassPillBorder else Color(0x2EFFFFFF),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextBody,
                            cursorColor = secondaryAccent,
                        ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad),
            ) {
                if (isTabletWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PickerSegmentedToggle(
                            selected = activeTab,
                            onSelect = { activeTab = it },
                            modifier = Modifier
                                .weight(0.36f)
                                .testTag("picker_mode_segmented_toggle"),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        searchFieldContent(Modifier.weight(0.64f))
                        AnimatedVisibility(
                            visible = isCompactTypingMode,
                            enter = if (isReducedMotion) {
                                EnterTransition.None
                            } else {
                                expandHorizontally(
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
                                    expandFrom = Alignment.End,
                                ) + fadeIn(tween(140))
                            },
                            exit = if (isReducedMotion) {
                                ExitTransition.None
                            } else {
                                shrinkHorizontally(
                                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
                                    shrinkTowards = Alignment.End,
                                ) + fadeOut(tween(100))
                            },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(modifier = Modifier.width(10.dp))
                                GlassCircleIconButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    onClick = latestOnDismiss,
                                    hapticKind = null,
                                    modifier = Modifier.testTag("close_line_picker_button"),
                                )
                            }
                        }
                    }
                } else {
                    AnimatedVisibility(
                        visible = !isCompactTypingMode,
                        enter = if (isReducedMotion) {
                            EnterTransition.None
                        } else {
                            expandVertically(animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f)) + fadeIn(tween(150))
                        },
                        exit = if (isReducedMotion) {
                            ExitTransition.None
                        } else {
                            shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 500f)) + fadeOut(tween(100))
                        },
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            PickerSegmentedToggle(
                                selected = activeTab,
                                onSelect = { activeTab = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("picker_mode_segmented_toggle"),
                            )
                            Spacer(modifier = Modifier.height(if (activeTab == PickerTab.STOPS) 8.dp else 12.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        searchFieldContent(Modifier.weight(1f))
                        AnimatedVisibility(
                            visible = isCompactTypingMode,
                            enter = if (isReducedMotion) {
                                EnterTransition.None
                            } else {
                                expandHorizontally(
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
                                    expandFrom = Alignment.End,
                                ) + fadeIn(tween(140))
                            },
                            exit = if (isReducedMotion) {
                                ExitTransition.None
                            } else {
                                shrinkHorizontally(
                                    animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
                                    shrinkTowards = Alignment.End,
                                ) + fadeOut(tween(100))
                            },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Spacer(modifier = Modifier.width(10.dp))
                                GlassCircleIconButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    onClick = latestOnDismiss,
                                    hapticKind = null,
                                    modifier = Modifier.testTag("close_line_picker_button"),
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeTab == PickerTab.LINES && cleanedLineQuery.isNotEmpty() && !exactMatchExists,
                    enter = if (isReducedMotion) {
                        EnterTransition.None
                    } else {
                        expandVertically(animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f)) + fadeIn(tween(140))
                    },
                    exit = if (isReducedMotion) {
                        ExitTransition.None
                    } else {
                        shrinkVertically(animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f)) + fadeOut(tween(100))
                    },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val customInteraction = remember { MutableInteractionSource() }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .glassInteractive(customInteraction) {
                                    latestOnSelectLine(normalizedLineQuery.ifEmpty { cleanedLineQuery })
                                    latestOnDismiss()
                                }
                                .testTag("select_custom_line_button"),
                            shape = PillShape,
                            color = primaryAccent,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.vehicleForLine(normalizedLineQuery.ifEmpty { cleanedLineQuery }),
                                    contentDescription = null,
                                    tint = onPrimaryAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr("Monitora linea $cleanedLineQuery", "Track line $cleanedLineQuery"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onPrimaryAccent,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(postSearchSpacer))

            // Scrollable content owns 100% of remaining vertical space cleanly without mounting
            // both heavy LazyColumns simultaneously during tab switches.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            if (activeTab == PickerTab.LINES) {
                if (favoriteSummaries.isEmpty() && regularLines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (cleanedLineQuery.isEmpty()) {
                            if (isLoadingLines) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (isExpressive) {
                                            ExpressiveMorphingLoader(
                                                size = 24.dp,
                                                indicatorColor = colorScheme.primary,
                                            )
                                        } else {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = ToBusThemeTokens.primaryAccent,
                                            )
                                        }
                                        Text(
                                            text = tr("Caricamento linee GTT…", "Loading GTT lines…"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                        )
                                    }
                                    Text(
                                        text = tr(
                                            "Puoi comunque digitare subito un numero linea qui sopra",
                                            "You can still type a line number right above",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            } else {
                                val primaryAccent = ToBusThemeTokens.primaryAccent
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = lineCatalogError ?: tr("Elenco linee non disponibile", "Line list unavailable"),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextPrimary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = tr(
                                            "Cerca manualmente qualsiasi numero linea qui sopra oppure riprova",
                                            "Search any line number manually above or retry",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val retryInteraction = remember { MutableInteractionSource() }
                                    val retryFg = if (isExpressive) colorScheme.onPrimaryContainer else primaryAccent
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .glassInteractive(retryInteraction) {
                                                latestOnRetryLoadLines()
                                            }
                                            .background(
                                                if (isExpressive) colorScheme.primaryContainer else RegularTileSelectedFill,
                                                PillShape,
                                            )
                                            .then(
                                                if (isExpressive) {
                                                    Modifier
                                                } else {
                                                    Modifier.border(1.dp, primaryAccent.copy(alpha = 0.65f), PillShape)
                                                },
                                            )
                                            .padding(horizontal = 20.dp, vertical = 12.dp)
                                            .testTag("retry_load_lines_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = retryFg,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = tr("Riprova", "Retry"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = retryFg,
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = tr("Nessuna linea trovata per \"$cleanedLineQuery\"", "No line found for \"$cleanedLineQuery\""),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSubtitle,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val tileStyleCache = rememberLineTileStyleCache()
                        val fontScale = density.fontScale
                        val effectiveTileWidth = if (fontScale >= 1.4f) 128.dp else 104.dp
                        val maxColumns = if (isTabletWide) {
                            if (fontScale >= 1.4f) 5 else 7
                        } else {
                            if (fontScale >= 1.4f) 3 else 5
                        }
                        val minColumns = if (fontScale >= 1.4f) 2 else 3
                        val columnCount = remember(maxWidth, isTabletWide, fontScale) {
                            ((maxWidth - (horizontalPad * 2) + 10.dp) / effectiveTileWidth)
                                .toInt()
                                .coerceIn(minColumns, maxColumns)
                        }
                        val favoriteRows = remember(favoriteSummaries, columnCount, isGlobalLineCountsUpstreamEmpty) {
                            favoriteSummaries.chunked(columnCount).mapIndexed { rowIdx, row ->
                                val nonLive = row.map {
                                    GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                }
                                val labels = row.mapIndexed { idx, item ->
                                    formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty)
                                }
                                LineRowItems(
                                    key = "fav_row_$rowIdx",
                                    items = row,
                                    countLabels = labels,
                                    isNonLiveFlags = nonLive,
                                )
                            }
                        }
                        val regularRows = remember(primaryRegularLines, columnCount, isGlobalLineCountsUpstreamEmpty) {
                            primaryRegularLines.chunked(columnCount).map { row ->
                                val nonLive = row.map {
                                    GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                }
                                val labels = row.mapIndexed { idx, item ->
                                    formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty)
                                }
                                LineRowItems(
                                    key = "reg_row_${row.first().lineCode}",
                                    items = row,
                                    countLabels = labels,
                                    isNonLiveFlags = nonLive,
                                )
                            }
                        }
                        val inactiveRows = remember(bottomInactiveLines, columnCount, isInactiveExpanded, isGlobalLineCountsUpstreamEmpty) {
                            if (!isInactiveExpanded) {
                                emptyList()
                            } else {
                                bottomInactiveLines.chunked(columnCount).map { row ->
                                    val nonLive = row.map {
                                        GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                    }
                                    val labels = row.mapIndexed { idx, item ->
                                        formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty)
                                    }
                                    LineRowItems(
                                        key = "inact_row_${row.first().lineCode}",
                                        items = row,
                                        countLabels = labels,
                                        isNonLiveFlags = nonLive,
                                    )
                                }
                            }
                        }
                        val selectAndDismiss = remember(view) {
                            { code: String ->
                                performLightHaptic(view, LightHapticKind.SELECT_BUS)
                                latestOnSelectLine(code)
                                latestOnDismiss()
                            }
                        }
                        val latestFavoriteSet by rememberUpdatedState(favoriteSet)
                        val latestCanReorderFavorites by rememberUpdatedState(canReorderFavorites)
                        val latestReorderingLineCode by rememberUpdatedState(reorderingLineCode)
                        val toggleFavoriteStable = remember(view) {
                            { code: String ->
                                val wasFav = latestFavoriteSet.contains(code.uppercase())
                                performLightHaptic(
                                    view,
                                    if (!wasFav) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                                )
                                latestOnToggleFavoriteLine(code)
                            }
                        }
                        val pickFavoriteForReorder = remember(view) {
                            { code: String ->
                                if (latestCanReorderFavorites) {
                                    val entering = latestReorderingLineCode == null
                                    performLightHaptic(
                                        view,
                                        if (entering) LightHapticKind.TOGGLE_ON else LightHapticKind.TAP_SOFT,
                                    )
                                    reorderingLineCode = code.uppercase()
                                }
                            }
                        }

                        // Pre-chunked LazyColumn cuts lazy subcomposition slots by 3x-5x during flings
                        // compared to LazyVerticalGrid, keeping scrolling locked at 90/120fps from frame 1.
                        LazyColumn(
                            state = linesListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("active_lines_grid"),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 2.dp, bottom = 20.dp),
                        ) {
                            if (isGlobalLineCountsUpstreamEmpty && cleanedLineQuery.isEmpty()) {
                                item(
                                    key = "upstream_global_counts_notice",
                                    contentType = "upstream_notice",
                                ) {
                                    UpstreamGlobalCountsNoticeBanner(
                                        modifier = Modifier.testTag("upstream_global_counts_notice"),
                                    )
                                }
                            }
                            if (favoriteRows.isNotEmpty()) {
                                val activeReorderCode = reorderingLineCode
                                val isFavoriteReorderActive = canReorderFavorites && activeReorderCode != null
                                item(
                                    key = "header_favorites",
                                    contentType = "section_header",
                                ) {
                                    LineSectionHeader(
                                        title = tr("Linee preferite", "Favorite lines"),
                                        count = favoriteSummaries.size,
                                        isFavoriteHeader = true,
                                        trailingHint = if (canReorderFavorites) {
                                            tr("Tieni premuto per ordinare", "Hold to reorder")
                                        } else {
                                            null
                                        },
                                        isReorderMode = isFavoriteReorderActive,
                                        onDoneReorder = { reorderingLineCode = null },
                                        modifier = Modifier.testTag("favorite_lines_section_header"),
                                    )
                                }
                                if (isFavoriteReorderActive) {
                                    val activeReorderIdx = favoriteOrderMap[activeReorderCode.uppercase()] ?: -1
                                    if (activeReorderIdx >= 0) {
                                        item(
                                            key = "favorite_reorder_bar",
                                            contentType = "favorite_reorder_bar",
                                        ) {
                                            FavoriteLineReorderBar(
                                                lineCode = activeReorderCode,
                                                currentIndex = activeReorderIdx,
                                                totalCount = favoriteCodesNormalized.size,
                                                onMoveLeft = {
                                                    moveFavoriteLineByStep(
                                                        favoriteLines = favoriteCodesNormalized,
                                                        lineCode = activeReorderCode,
                                                        delta = -1,
                                                    )?.let(latestOnReorderFavoriteLines)
                                                },
                                                onMoveRight = {
                                                    moveFavoriteLineByStep(
                                                        favoriteLines = favoriteCodesNormalized,
                                                        lineCode = activeReorderCode,
                                                        delta = 1,
                                                    )?.let(latestOnReorderFavoriteLines)
                                                },
                                                modifier = Modifier.testTag("favorite_reorder_bar"),
                                            )
                                        }
                                    }
                                }
                                items(
                                    items = favoriteRows,
                                    key = { it.key },
                                    contentType = { "fav_line_row" },
                                ) { rowData ->
                                    LineTileRow(
                                        row = rowData,
                                        columnCount = columnCount,
                                        selectedLine = selectedLine,
                                        isFavoriteRow = true,
                                        isInactiveRow = false,
                                        isGlobalCountsUnavailable = isGlobalLineCountsUpstreamEmpty,
                                        isReorderMode = isFavoriteReorderActive,
                                        reorderingLineCode = activeReorderCode,
                                        favoriteOrderMap = favoriteOrderMap,
                                        starPath = sharedStarPath,
                                        starOutlineStroke = sharedStarOutlineStroke,
                                        styleCache = tileStyleCache,
                                        onSelectLine = selectAndDismiss,
                                        onToggleFavorite = toggleFavoriteStable,
                                        onLongPressFavorite = if (canReorderFavorites) pickFavoriteForReorder else null,
                                    )
                                }
                                if (regularRows.isNotEmpty()) {
                                    item(
                                        key = "header_all_lines",
                                        contentType = "section_header",
                                    ) {
                                        LineSectionHeader(
                                            title = if (collapseZeroCountLines) tr("Tutte le linee attive", "All active lines") else tr("Tutte le linee", "All lines"),
                                            count = primaryRegularLines.size,
                                            isFavoriteHeader = false,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }
                            }

                            items(
                                items = regularRows,
                                key = { it.key },
                                contentType = { "line_row" },
                            ) { rowData ->
                                LineTileRow(
                                    row = rowData,
                                    columnCount = columnCount,
                                    selectedLine = selectedLine,
                                    isFavoriteRow = false,
                                    isInactiveRow = false,
                                    isGlobalCountsUnavailable = isGlobalLineCountsUpstreamEmpty,
                                    starPath = sharedStarPath,
                                    starOutlineStroke = sharedStarOutlineStroke,
                                    styleCache = tileStyleCache,
                                    onSelectLine = selectAndDismiss,
                                    onToggleFavorite = toggleFavoriteStable,
                                )
                            }

                            if (bottomInactiveLines.isNotEmpty()) {
                                item(
                                    key = "header_inactive_lines",
                                    contentType = "inactive_section_toggle",
                                ) {
                                    InactiveLinesSectionHeader(
                                        count = bottomInactiveLines.size,
                                        expanded = isInactiveExpanded,
                                        onToggle = {
                                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                            showInactiveLines = !isInactiveExpanded
                                        },
                                        modifier = Modifier
                                            .padding(top = if (regularRows.isNotEmpty() || favoriteRows.isNotEmpty()) 10.dp else 2.dp)
                                            .testTag("inactive_lines_section_toggle"),
                                    )
                                }
                                if (inactiveRows.isNotEmpty()) {
                                    items(
                                        items = inactiveRows,
                                        key = { it.key },
                                        contentType = { "inactive_line_row" },
                                    ) { rowData ->
                                        LineTileRow(
                                            row = rowData,
                                            columnCount = columnCount,
                                            selectedLine = selectedLine,
                                            isFavoriteRow = false,
                                            isInactiveRow = true,
                                            starPath = sharedStarPath,
                                            starOutlineStroke = sharedStarOutlineStroke,
                                            styleCache = tileStyleCache,
                                            onSelectLine = selectAndDismiss,
                                            onToggleFavorite = toggleFavoriteStable,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                StopSearchTabContent(
                    isLoadingStopIndex = isLoadingStopIndex,
                    stopSearchResults = stopSearchResults,
                    stopSearchUnfilteredCount = stopSearchUnfilteredCount,
                    stopQuery = stopQuery,
                    activeFilter = stopFilter,
                    selectedLine = selectedLine,
                    favoriteLines = favoriteCodesNormalized,
                    favoriteStops = favoriteStops,
                    favoriteStopIds = favoriteStopIds,
                    recentSearchedStops = recentSearchedStops,
                    userLocation = userLocation,
                    stopListState = stopListState,
                    starPath = sharedStarPath,
                    starOutlineStroke = sharedStarOutlineStroke,
                    onSelectFilter = { stopFilter = it },
                    onSelectStop = latestOnSelectStop,
                    onToggleFavoriteStop = onToggleFavoriteStop,
                    onClearRecentStops = onClearRecentStops,
                    onDismiss = latestOnDismiss,
                    isTabletWide = isTabletWide,
                    isImeVisible = isImeVisible || isTightHeight,
                    onRequestUserLocation = onRequestUserLocation,
                    precomputedHubs = precomputedStopHubs,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            }
        }
    }
}
