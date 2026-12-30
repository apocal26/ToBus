package com.tobus.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.saveable.rememberSaveable
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.lineNameContains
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.tobus.ui.glass.isRealGlass
import com.tobus.ui.glass.realGlass
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassFastSpec
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.performResistanceCreakHaptic
import com.tobus.ui.glass.performRubberSnapBackHaptic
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val ExpressiveSheetTopShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
/** Smoke of the sheet where it is real glass: dense, because lists scroll on it. */
/** More than the corners (28) and than the stretch of a sheet pulled upwards (22), which shows what is below the screen. */
internal val SheetGlassSink = 56.dp
internal val SheetGlassVeil = Color(0xC80E111A)
// Without real glass (older phones, battery saver): fully opaque obsidian-slate sheet surface avoids cross-window / SurfaceFlinger alpha-blending overhead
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
 * True while no line list could be loaded. The metro does not count: the app always adds it by itself, so without a
 * connection it was the only tile and the picker said "1 lines available" instead of explaining and offering a retry.
 */
internal fun isLineCatalogMissing(lines: List<LineSummary>): Boolean =
    lines.all { it.lineCode.equals(GtfsRtProtobufParser.LINE_CODE_METRO, ignoreCase = true) }

/**
 * Pure velocity + distance physics gate for dismissing [LinePickerSheet] on vertical drag release:
 * - Fast downward flick dismisses once the user has pulled down past [minFlickDistancePx].
 * - Pulling past [dismissDistancePx] dismisses UNLESS the user actively flicks back upward faster
 *   than [cancelUpwardVelocityPxPerSec] (allowing intuitive mid-drag cancellation).
 * - Moderate downward toss dismisses when momentum projection clears the threshold comfortably.
 */
internal fun shouldDismissLinePickerSheet(
    currentOffsetPx: Float,
    velocityYPxPerSec: Float,
    dismissDistancePx: Float,
    dismissVelocityPxPerSec: Float,
    minFlickDistancePx: Float,
    cancelUpwardVelocityPxPerSec: Float,
): Boolean {
    if (currentOffsetPx <= 0f) return false
    if (velocityYPxPerSec <= -cancelUpwardVelocityPxPerSec) return false
    if (velocityYPxPerSec >= dismissVelocityPxPerSec && currentOffsetPx >= minFlickDistancePx) return true
    if (currentOffsetPx >= dismissDistancePx) return true
    val projectedY = currentOffsetPx + (velocityYPxPerSec * 0.14f)
    return projectedY >= dismissDistancePx * 1.15f &&
        currentOffsetPx >= minFlickDistancePx * 3f &&
        velocityYPxPerSec > dismissVelocityPxPerSec * 0.36f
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
    areLineCountsUnknown: Boolean = false,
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
    startsOnStops: Boolean = false,
    isVisible: Boolean = true,
    morphFromBottomDock: Boolean = false,
    dockAnchorRectProvider: (() -> Rect?)? = null,
    isClosingToInspector: Boolean = false,
    onMorphProgressChanged: ((Float) -> Unit)? = null,
    onExitSettled: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // Saveable: turning the phone in the middle of a search must not lose it
    var activeTab by rememberSaveable { mutableStateOf(if (startsOnStops) PickerTab.STOPS else PickerTab.LINES) }
    var wasVisibleForTabSync by remember { mutableStateOf(isVisible) }
    LaunchedEffect(isVisible, startsOnStops) {
        if (isVisible && !wasVisibleForTabSync) {
            activeTab = if (startsOnStops) PickerTab.STOPS else PickerTab.LINES
        }
        wasVisibleForTabSync = isVisible
    }
    var lineQuery by rememberSaveable { mutableStateOf("") }
    var stopQuery by rememberSaveable { mutableStateOf("") }
    var stopFilter by rememberSaveable { mutableStateOf(StopSearchFilterMode.ALL) }
    var showInactiveLines by rememberSaveable { mutableStateOf(false) }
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

    // The first position also starts a new search: the list on screen was not chosen by distance, yet its title becomes
    // "Near you". Not the later ones, which would reorder the rows every few seconds while the user reads them.
    LaunchedEffect(activeTab, stopQuery, stopFilter, userLocation != null) {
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
    val isCatalogMissing = isLineCatalogMissing(stableActiveLines)
    val matchesLineQuery: (String) -> Boolean = remember(cleanedLineQuery, normalizedLineQuery) {
        { code ->
            cleanedLineQuery.isEmpty() ||
                lineNameContains(code, cleanedLineQuery) ||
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
    val collapseZeroCountLines = hasActiveAny && !isGlobalLineCountsUpstreamEmpty && !areLineCountsUnknown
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
        // Compared by visible name too: "star 1" is line ST1, not a new line "STAR1" to track.
        val typedName = lineDisplayName(normalizedLineQuery)
        val isTypedLine: (LineSummary) -> Boolean = {
            it.lineCode.equals(cleanedLineQuery, ignoreCase = true) ||
                lineDisplayName(it.lineCode).equals(typedName, ignoreCase = true)
        }
        cleanedLineQuery.isNotEmpty() && (filteredLines.any(isTypedLine) || favoriteSummaries.any(isTypedLine))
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
    val rootFocusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDraggingSheet by remember { mutableStateOf(false) }
    var isDismissingByDrag by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var measuredSheetHeightPx by remember { mutableFloatStateOf(0f) }
    val sheetWindowRectHolder = remember { object { var rect: Rect? = null } }
    val density = LocalDensity.current
    val latestOnMorphProgressChanged by rememberUpdatedState(onMorphProgressChanged)
    val latestOnExitSettled by rememberUpdatedState(onExitSettled)
    val latestDockAnchorRectProvider by rememberUpdatedState(dockAnchorRectProvider)
    val isReducedMotionTop = com.tobus.ui.glass.LocalToBusReducedMotion.current
    val isExpressiveTop = ToBusThemeTokens.isExpressive
    val morphProgress = remember {
        Animatable(if (isVisible && (!morphFromBottomDock && onExitSettled == null || isReducedMotionTop)) 1f else 0f)
    }

    LaunchedEffect(isVisible, morphFromBottomDock, isClosingToInspector, isReducedMotionTop, isExpressiveTop) {
        if (isVisible) {
            isDismissingByDrag = false
            if (isReducedMotionTop) {
                morphProgress.snapTo(1f)
                latestOnMorphProgressChanged?.invoke(1f)
            } else {
                val openSpec = if (isExpressiveTop) {
                    ExpressiveMotion.defaultSpatial<Float>()
                } else {
                    LiquidGlassMotion.silkySpatial()
                }
                morphProgress.animateTo(targetValue = 1f, animationSpec = openSpec) {
                    latestOnMorphProgressChanged?.invoke(value)
                }
                latestOnMorphProgressChanged?.invoke(1f)
            }
        } else {
            keyboardController?.hide()
            rootFocusManager.clearFocus(force = true)
            if (isReducedMotionTop) {
                morphProgress.snapTo(0f)
                dragOffsetY = 0f
                latestOnMorphProgressChanged?.invoke(0f)
                latestOnExitSettled?.invoke()
            } else if (isClosingToInspector) {
                morphProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 145, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) {
                    latestOnMorphProgressChanged?.invoke(value)
                }
                dragOffsetY = 0f
                latestOnMorphProgressChanged?.invoke(0f)
                latestOnExitSettled?.invoke()
            } else if (isDismissingByDrag) {
                // Drag-to-dismiss already animated the sheet cleanly offscreen with momentum; just settle!
                morphProgress.snapTo(0f)
                dragOffsetY = 0f
                latestOnMorphProgressChanged?.invoke(0f)
                latestOnExitSettled?.invoke()
            } else if (morphFromBottomDock) {
                morphProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 430f),
                ) {
                    latestOnMorphProgressChanged?.invoke(value)
                }
                dragOffsetY = 0f
                latestOnMorphProgressChanged?.invoke(0f)
                latestOnExitSettled?.invoke()
            } else {
                morphProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 165, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                ) {
                    latestOnMorphProgressChanged?.invoke(value)
                }
                dragOffsetY = 0f
                latestOnMorphProgressChanged?.invoke(0f)
                latestOnExitSettled?.invoke()
            }
        }
    }
    val dismissDistancePx = remember(density) { with(density) { 112.dp.toPx() } }
    val dismissVelocityPxPerSec = remember(density) { with(density) { 720.dp.toPx() } }
    val minFlickDistancePx = remember(density) { with(density) { 14.dp.toPx() } }
    val cancelUpwardVelocityPxPerSec = remember(density) { with(density) { 260.dp.toPx() } }
    val maxUpwardStretchPx = remember(density) { with(density) { 22.dp.toPx() } }
    val minExitVelocityPx = remember(density) { with(density) { 480.dp.toPx() } }
    val maxExitVelocityPx = remember(density) { with(density) { 4200.dp.toPx() } }
    val fallbackOffscreenPx = remember(density) { with(density) { 560.dp.toPx() } }
    val sharedStarPath = remember(density) {
        with(density) { buildSharedStarPath(32.dp.toPx(), 6.8.dp.toPx()) }
    }
    val sharedStarOutlineStroke = remember(density) {
        with(density) { Stroke(width = 1.25.dp.toPx()) }
    }
    val linesListState = rememberLazyListState()
    val stopListState = rememberLazyListState()

    BackHandler(enabled = isVisible && !isInitialSetup && !isDismissingByDrag, onBack = latestOnDismiss)
    BackHandler(enabled = isVisible && reorderingLineCode != null) { reorderingLineCode = null }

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
        val isCompactTypingMode = activeTab == PickerTab.STOPS && (isImeVisible || isTightHeight) && !isInitialSetup
        val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val maxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val navBarBottomPx = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density).toFloat()
        val morphClipPath = remember { Path() }
        val morphRimPath = remember { Path() }

        val sheetTopPadding = if (isImeVisible || isTightHeight) 4.dp else if (isTabletWide) 18.dp else 22.dp
        val sheetHeightFraction = if (isImeVisible || isTightHeight) 1f else if (isTabletWide) 0.90f else 0.93f
        val typingTopSpacer = if (isCompactTypingMode) 10.dp else 0.dp
        val postSearchSpacer = 10.dp

        val isExpressive = ToBusThemeTokens.isExpressive
        val isReducedMotion = com.tobus.ui.glass.LocalToBusReducedMotion.current
        val colorScheme = MaterialTheme.colorScheme
        val activeSheetShape = if (isExpressive) ExpressiveSheetTopShape else SheetTopShape
        val sheetSurfaceColor = if (isExpressive) colorScheme.surfaceContainerLow else SheetOpaqueContainerColor
        val scrimBaseColor = if (isExpressive) colorScheme.scrim else Color(0xFF05070D)
        val isGlass = isRealGlass()
        val scrimMaxAlpha = if (isExpressive) 0.56f else if (isGlass) 0.46f else 0.86f

        val sheetDismissDragModifier = remember(
            isInitialSetup,
            dismissDistancePx,
            dismissVelocityPxPerSec,
            minFlickDistancePx,
            cancelUpwardVelocityPxPerSec,
            maxUpwardStretchPx,
            minExitVelocityPx,
            maxExitVelocityPx,
            fallbackOffscreenPx,
            isExpressive,
            isReducedMotion,
        ) {
            if (isInitialSetup) {
                Modifier
            } else {
                Modifier.pointerInput(isExpressive, isReducedMotion) {
                    val velocityTracker = VelocityTracker()
                    var startOffsetY = 0f
                    var startWindowY = Float.NaN
                    var lastResistanceBucket = 0
                    var crossedDismissThreshold = false

                    detectVerticalDragGestures(
                        onDragStart = {
                            if (!isDismissingByDrag) {
                                settleJob?.cancel()
                                settleJob = null
                                isDraggingSheet = true
                                startOffsetY = dragOffsetY
                                startWindowY = Float.NaN
                                lastResistanceBucket = 0
                                crossedDismissThreshold = dragOffsetY >= dismissDistancePx
                                velocityTracker.resetTracking()
                            }
                        },
                        onVerticalDrag = { change, _ ->
                            if (!isDismissingByDrag) {
                                change.consume()
                                // Reconstruct true stationary window-space Y so translating the parent
                                // sheet via graphicsLayer.translationY NEVER creates a coordinate feedback loop.
                                val currentTranslationY = dragOffsetY
                                if (startWindowY.isNaN()) {
                                    startWindowY = change.previousPosition.y + currentTranslationY
                                    velocityTracker.addPosition(change.previousUptimeMillis, Offset(0f, startWindowY))
                                }
                                val curWindowY = change.position.y + currentTranslationY
                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, curWindowY))
                                val rawY = startOffsetY + (curWindowY - startWindowY)
                                if (rawY >= 0f) {
                                    dragOffsetY = rawY
                                    if (!crossedDismissThreshold && rawY >= dismissDistancePx) {
                                        crossedDismissThreshold = true
                                        performLightHaptic(view, LightHapticKind.WHEEL_TICK)
                                    } else if (crossedDismissThreshold && rawY < dismissDistancePx * 0.78f) {
                                        crossedDismissThreshold = false
                                    }
                                    lastResistanceBucket = 0
                                } else {
                                    val overscroll = (-rawY).coerceAtMost(maxUpwardStretchPx * 4.5f)
                                    val stretched = -(maxUpwardStretchPx * (1f - kotlin.math.exp(-overscroll / (maxUpwardStretchPx * 1.55f))))
                                    dragOffsetY = stretched
                                    val tension = ((-stretched) / maxUpwardStretchPx).coerceIn(0f, 1f)
                                    val resBucket = (tension * 5.0f).toInt()
                                    if (resBucket > lastResistanceBucket && tension > 0.18f) {
                                        lastResistanceBucket = resBucket
                                        performResistanceCreakHaptic(view, tension)
                                    } else if (resBucket < lastResistanceBucket) {
                                        lastResistanceBucket = resBucket
                                    }
                                }
                            }
                        },
                        onDragEnd = {
                            isDraggingSheet = false
                            if (!isDismissingByDrag) {
                                val vy = velocityTracker.calculateVelocity().y
                                val currentY = dragOffsetY
                                val shouldDismiss = shouldDismissLinePickerSheet(
                                    currentOffsetPx = currentY,
                                    velocityYPxPerSec = vy,
                                    dismissDistancePx = dismissDistancePx,
                                    dismissVelocityPxPerSec = dismissVelocityPxPerSec,
                                    minFlickDistancePx = minFlickDistancePx,
                                    cancelUpwardVelocityPxPerSec = cancelUpwardVelocityPxPerSec,
                                )
                                if (shouldDismiss) {
                                    isDismissingByDrag = true
                                    keyboardController?.hide()
                                    rootFocusManager.clearFocus(force = true)
                                    performLightHaptic(view, LightHapticKind.SHEET_CLOSE)
                                    settleJob?.cancel()
                                    settleJob = sheetScope.launch {
                                        val targetOffscreenY = measuredSheetHeightPx.coerceAtLeast(fallbackOffscreenPx)
                                        if (isReducedMotion) {
                                            dragOffsetY = targetOffscreenY
                                            latestOnMorphProgressChanged?.invoke(0f)
                                        } else {
                                            val exitAnim = Animatable(currentY)
                                            exitAnim.animateTo(
                                                targetValue = targetOffscreenY,
                                                initialVelocity = vy.coerceIn(minExitVelocityPx, maxExitVelocityPx),
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = 340f,
                                                    visibilityThreshold = 4f,
                                                ),
                                            ) {
                                                dragOffsetY = value
                                                val p = (1f - (value / targetOffscreenY)).coerceIn(0f, 1f)
                                                latestOnMorphProgressChanged?.invoke(p)
                                            }
                                            latestOnMorphProgressChanged?.invoke(0f)
                                        }
                                        latestOnDismiss()
                                    }
                                } else {
                                    val upTension = ((-currentY) / maxUpwardStretchPx).coerceIn(0f, 1f)
                                    if (upTension > 0.14f) {
                                        performRubberSnapBackHaptic(view, upTension)
                                    }
                                    settleJob?.cancel()
                                    settleJob = sheetScope.launch {
                                        if (isReducedMotion) {
                                            dragOffsetY = 0f
                                        } else {
                                            val snapAnim = Animatable(currentY)
                                            snapAnim.animateTo(
                                                targetValue = 0f,
                                                initialVelocity = vy.coerceIn(-maxExitVelocityPx, maxExitVelocityPx),
                                                animationSpec = if (upTension > 0.14f) {
                                                    spring(dampingRatio = 0.54f, stiffness = 440f)
                                                } else if (isExpressive) {
                                                    ExpressiveMotion.fastSpatial()
                                                } else {
                                                    LiquidGlassMotion.silkyFast()
                                                },
                                            ) {
                                                dragOffsetY = value
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            isDraggingSheet = false
                            if (!isDismissingByDrag) {
                                val currentY = dragOffsetY
                                settleJob?.cancel()
                                settleJob = sheetScope.launch {
                                    if (isReducedMotion) {
                                        dragOffsetY = 0f
                                    } else {
                                        val snapAnim = Animatable(currentY)
                                        snapAnim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = if (isExpressive) {
                                                ExpressiveMotion.fastSpatial()
                                            } else {
                                                LiquidGlassMotion.silkyFast()
                                            },
                                        ) {
                                            dragOffsetY = value
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }

        // Clickable scrim behind sheet (lightens smoothly in draw phase with morph & drag progress; zero recomposition)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val sheetH = measuredSheetHeightPx.coerceAtLeast(fallbackOffscreenPx)
                    val dragFrac = (dragOffsetY / sheetH).coerceIn(0f, 1f)
                    val morphP = morphProgress.value.coerceIn(0f, 1f)
                    val effectiveAlpha = (scrimMaxAlpha * morphP * (1f - dragFrac)).coerceIn(0f, 1f)
                    if (effectiveAlpha > 0.002f) {
                        drawRect(scrimBaseColor.copy(alpha = effectiveAlpha))
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = isVisible && !isInitialSetup && !isDismissingByDrag,
                    onClick = latestOnDismiss,
                ),
        )

        // True Dynamic Island container-bounds morph:
        // During open/close from the bottom dock pill, drawWithContent clips both the sheet surface
        // (RealGlass or Expressive) and inner content to the exact expanding/collapsing pill-to-sheet
        // RoundRect on every frame, while the inner header rides cleanly along the rising top edge
        // at 1:1 native sharpness (scaleX == scaleY == 1f). At rest, clipPath is skipped (120fps scroll).
        val topCornerDp = if (isExpressive) 32f else 28f
        val isClosingState = !isVisible || isDismissingByDrag
        val morphRimColor = if (isExpressive) {
            colorScheme.outlineVariant.copy(alpha = 0.45f)
        } else {
            Color.White.copy(alpha = 0.34f)
        }
        val morphRectScratch = remember { FloatArray(6) } // [left, top, right, bottom, topR, botR]
        fun computeMorphRect(rawMorph: Float, sheetW: Float, sheetH: Float, out: FloatArray) {
            val fallbackPillW = with(density) { 244.dp.toPx() }.coerceAtMost(maxWidthPx - with(density) { 92.dp.toPx() })
            val fallbackPillH = with(density) { 52.dp.toPx() }
            val fallbackPairW = fallbackPillW + with(density) { 60.dp.toPx() }
            val fallbackLeft = (maxWidthPx - fallbackPairW) * 0.5f
            val fallbackBottom = maxHeightPx - navBarBottomPx - with(density) { 8.dp.toPx() }
            val anchor = latestDockAnchorRectProvider?.invoke()
                ?.takeIf { it.width > 10f && it.height > 10f }
                ?: Rect(
                    left = fallbackLeft,
                    top = fallbackBottom - fallbackPillH,
                    right = fallbackLeft + fallbackPillW,
                    bottom = fallbackBottom,
                )
            val sheetRect = sheetWindowRectHolder.rect
            val sheetLeftWin = sheetRect?.left ?: ((maxWidthPx - sheetW) * 0.5f)
            val sheetTopWin = sheetRect?.top ?: (maxHeightPx - sheetH)

            val aLeft = (anchor.left - sheetLeftWin).coerceIn(0f, sheetW - 20f)
            val aRight = (anchor.right - sheetLeftWin).coerceIn(aLeft + 20f, sheetW)
            val aTop = (anchor.top - sheetTopWin).coerceIn(0f, sheetH - 20f)
            val aBottom = (anchor.bottom - sheetTopWin).coerceIn(aTop + 20f, sheetH)

            // Signature Dynamic Island bloom: width expands swiftly ahead of height so the sheet
            // blooms wide right out of the bottom pill and content never clips horizontally.
            val pW = (rawMorph * 1.65f).coerceIn(0f, 1f)
            val pH = rawMorph.coerceIn(0f, 1f)
            val anchorRadius = (anchor.height * 0.5f).coerceAtMost(with(density) { 30.dp.toPx() })
            val targetTopRadius = with(density) { topCornerDp.dp.toPx() }

            out[0] = aLeft * (1f - pW)
            out[1] = aTop * (1f - pH)
            out[2] = sheetW - (sheetW - aRight) * (1f - pW)
            out[3] = sheetH - (sheetH - aBottom) * (1f - pH)
            out[4] = anchorRadius + (targetTopRadius - anchorRadius) * pH
            out[5] = anchorRadius * (1f - pH)
        }

        Box(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = sheetTopPadding)
                .widthIn(max = if (isTabletWide) 940.dp else 580.dp)
                .fillMaxWidth()
                .fillMaxHeight(sheetHeightFraction)
                .onSizeChanged { measuredSheetHeightPx = it.height.toFloat() }
                .onGloballyPositioned { coords ->
                    if (coords.isAttached && dragOffsetY == 0f) {
                        sheetWindowRectHolder.rect = coords.boundsInWindow()
                    }
                }
                .graphicsLayer {
                    val y = dragOffsetY
                    val sheetH = size.height.coerceAtLeast(fallbackOffscreenPx)
                    val dragFrac = (y / sheetH).coerceIn(0f, 1f)
                    val rawMorph = morphProgress.value.coerceIn(0f, 1f)

                    if (morphFromBottomDock && !isClosingToInspector && !isReducedMotion) {
                        val isBoundsMorph = rawMorph < 0.998f && !isDraggingSheet && y <= 1f
                        if (isBoundsMorph) {
                            translationX = 0f
                            translationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                            alpha = (rawMorph / 0.04f).coerceIn(0f, 1f)
                            clip = false
                        } else {
                            translationX = 0f
                            translationY = y
                            val dragScale = 1f - dragFrac * 0.025f
                            scaleX = dragScale
                            scaleY = dragScale
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            alpha = 1f
                            clip = false
                        }
                    } else {
                        val isAnimatingModal = rawMorph < 0.998f
                        translationX = 0f
                        translationY = y + if (isAnimatingModal && !isReducedMotion) {
                            (1f - rawMorph) * (sheetH * 0.14f)
                        } else {
                            0f
                        }
                        alpha = if (isReducedMotion) (if (isVisible) 1f else 0f) else rawMorph
                        if (!isReducedMotion && (dragFrac > 0f || isClosingToInspector && isAnimatingModal)) {
                            val s = (1f - dragFrac * 0.025f) * (0.96f + 0.04f * rawMorph)
                            scaleX = s
                            scaleY = if (isClosingToInspector) s else 1f
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
                    }
                }
                .drawWithContent {
                    val rawMorph = morphProgress.value.coerceIn(0f, 1f)
                    val isBoundsMorph = morphFromBottomDock && !isClosingToInspector && !isReducedMotion &&
                        rawMorph < 0.998f && !isDraggingSheet && dragOffsetY <= 1f
                    if (!isBoundsMorph) {
                        drawContent()
                    } else {
                        computeMorphRect(rawMorph, size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f), morphRectScratch)
                        val l = morphRectScratch[0]
                        val t = morphRectScratch[1]
                        val r = morphRectScratch[2].coerceAtLeast(l + 1f)
                        val b = morphRectScratch[3].coerceAtLeast(t + 1f)
                        val tr = CornerRadius(morphRectScratch[4].coerceAtLeast(0f))
                        val br = CornerRadius(morphRectScratch[5].coerceAtLeast(0f))

                        morphClipPath.reset()
                        morphClipPath.addRoundRect(
                            RoundRect(
                                left = l,
                                top = t,
                                right = r,
                                bottom = b,
                                topLeftCornerRadius = tr,
                                topRightCornerRadius = tr,
                                bottomRightCornerRadius = br,
                                bottomLeftCornerRadius = br,
                            ),
                        )
                        clipPath(morphClipPath) {
                            this@drawWithContent.drawContent()
                        }

                        val strokePx = 1.15.dp.toPx()
                        val half = strokePx * 0.5f
                        morphRimPath.reset()
                        morphRimPath.addRoundRect(
                            RoundRect(
                                left = l + half,
                                top = t + half,
                                right = (r - half).coerceAtLeast(l + half + 1f),
                                bottom = (b - half).coerceAtLeast(t + half + 1f),
                                topLeftCornerRadius = tr,
                                topRightCornerRadius = tr,
                                bottomRightCornerRadius = br,
                                bottomLeftCornerRadius = br,
                            ),
                        )
                        drawPath(
                            path = morphRimPath,
                            color = morphRimColor,
                            style = Stroke(width = strokePx),
                        )
                    }
                }
                .then(
                    if (isGlass) {
                        Modifier.realGlass(
                            corner = { 28.dp },
                            veil = SheetGlassVeil,
                            blur = 16.dp,
                            isOverPages = true,
                            isClipped = true,
                            sinksBy = SheetGlassSink,
                        )
                    } else {
                        Modifier.sheetBody(
                            color = sheetSurfaceColor,
                            rim = if (isExpressive) SolidColor(colorScheme.outlineVariant.copy(alpha = 0.32f)) else SheetTopRimBrush,
                            corner = if (isExpressive) 32.dp else 28.dp,
                        )
                    },
                )
                .pointerInput(Unit) {
                    detectTapGestures {}
                }
                // Freeze IME inset during exit morph so hiding the soft keyboard never bounces the collapse
                .then(if (isClosingState) Modifier else Modifier.imePadding()),
        ) {
            val contentRectScratch = remember { FloatArray(6) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val rawMorph = morphProgress.value.coerceIn(0f, 1f)
                        if (morphFromBottomDock && !isClosingToInspector && !isReducedMotion && rawMorph < 0.998f && !isDraggingSheet && dragOffsetY <= 1f) {
                            computeMorphRect(rawMorph, size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f), contentRectScratch)
                            // Pin the sheet header cleanly to the rising/falling top edge of the morphing capsule
                            // and apply a subtle UNIFORM scale (scaleX == scaleY) matched to the capsule width
                            // so "Linea GTT" / "Fermate" and the close button stay 100% unclipped on every frame.
                            val capsuleW = (contentRectScratch[2] - contentRectScratch[0]).coerceAtLeast(1f)
                            val uniformScale = (capsuleW / size.width.coerceAtLeast(1f)).coerceIn(0.84f, 1f)
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleX = uniformScale
                            scaleY = uniformScale
                            translationY = contentRectScratch[1]
                            translationX = ((contentRectScratch[0] + contentRectScratch[2]) - size.width) * 0.5f
                            alpha = ((rawMorph - 0.16f) / 0.34f).coerceIn(0f, 1f)
                        } else {
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f
                            translationX = 0f
                            translationY = 0f
                        }
                    },
            ) {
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
                        .then(sheetDismissDragModifier)
                        .padding(
                            start = horizontalPad,
                            end = horizontalPad,
                            top = 12.dp,
                            bottom = 12.dp,
                        ),
                ) {
                if (!isInitialSetup) {
                    val isDraggingHeader by remember { derivedStateOf { isDraggingSheet || dragOffsetY > 2f } }
                    val isArmedToDismiss by remember(dismissDistancePx) {
                        derivedStateOf { dragOffsetY >= dismissDistancePx }
                    }
                    val handleWidth by animateDpAsState(
                        targetValue = when {
                            isArmedToDismiss -> 56.dp
                            isDraggingHeader -> 48.dp
                            isExpressive -> 38.dp
                            else -> 40.dp
                        },
                        animationSpec = if (isExpressive) ExpressiveMotion.fastSpatial() else liquidGlassFastSpec(),
                        label = "picker_handle_w",
                    )
                    val handleColor by animateColorAsState(
                        targetValue = when {
                            isArmedToDismiss -> ToBusThemeTokens.primaryAccent.copy(alpha = 0.90f)
                            isDraggingHeader && isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            isDraggingHeader -> Color(0xB8FFFFFF)
                            isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
                            else -> Color(0x4EFFFFFF)
                        },
                        animationSpec = liquidGlassEffectsSpec(150),
                        label = "picker_handle_c",
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 10.dp)
                            .width(handleWidth)
                            .height(4.dp)
                            .background(handleColor, CircleShape),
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
                        contentAlignment = Alignment.CenterStart,
                        transitionSpec = {
                            if (isReducedMotion) {
                                (EnterTransition.None togetherWith ExitTransition.None)
                                    .using(SizeTransform(clip = false))
                            } else {
                                (
                                    fadeIn(animationSpec = tween(175, delayMillis = 25)) togetherWith
                                        fadeOut(animationSpec = tween(105))
                                    ).using(SizeTransform(clip = false))
                            }
                        },
                        label = "picker_header_tab_swap",
                    ) { headerTab ->
                        if (headerTab == PickerTab.STOPS) {
                            val secondaryAccent = ToBusThemeTokens.secondaryAccent
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = tr("Fermate", "Stops"),
                                        style = MaterialTheme.typography.headlineMedium,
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
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (userLocation != null) {
                                        tr("Fermate e paline GTT ordinate per distanza", "GTT stops & poles sorted by distance")
                                    } else {
                                        tr("Cerca per nome, codice palina o linea", "Search by name, pole code or line")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSubtitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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
                                        isInitialSetup && !isGlobalLineCountsUpstreamEmpty && !areLineCountsUnknown && activeNowCount > 0 ->
                                            if (activeNowCount == 1) {
                                                tr(
                                                    "1 linea attiva ora · usata su mappa e widget",
                                                    "1 active line now · used on map & widgets",
                                                )
                                            } else {
                                                tr(
                                                    "$activeNowCount linee attive ora · usata su mappa e widget",
                                                    "$activeNowCount active lines now · used on map & widgets",
                                                )
                                            }
                                        isInitialSetup && !isCatalogMissing ->
                                            tr(
                                                "${stableActiveLines.size} linee GTT disponibili · usata su mappa e widget",
                                                "${stableActiveLines.size} GTT lines available · used on map & widgets",
                                            )
                                        isInitialSetup ->
                                            tr("Seleziona la linea da seguire su mappa e widget", "Select the line to track on map and widgets")
                                        !isGlobalLineCountsUpstreamEmpty && !areLineCountsUnknown && activeNowCount > 0 ->
                                            if (activeNowCount == 1) {
                                                tr("1 linea attiva ora su Torino", "1 active line in Turin now")
                                            } else {
                                                tr("$activeNowCount linee attive ora su Torino", "$activeNowCount active lines in Turin now")
                                            }
                                        !isCatalogMissing ->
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
                                        .clickable {
                                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                            lineQuery = ""
                                        },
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
                                        .clickable {
                                            performLightHaptic(view, LightHapticKind.TAP_SOFT)
                                            stopQuery = ""
                                        },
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
                    .then(sheetDismissDragModifier)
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
            val activeCanScrollDown by remember(activeTab, linesListState, stopListState) {
                derivedStateOf {
                    if (activeTab == PickerTab.LINES) {
                        linesListState.canScrollForward
                    } else {
                        stopListState.canScrollForward
                    }
                }
            }
            val bottomSheetFadeBrush = remember(sheetSurfaceColor, isGlass) {
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, if (isGlass) SheetGlassVeil else sheetSurfaceColor),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
            if (activeTab == PickerTab.LINES) {
                val nothingToChoose = regularLines.isEmpty() || (isCatalogMissing && cleanedLineQuery.isEmpty())
                if (favoriteSummaries.isEmpty() && nothingToChoose) {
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
                        val favoriteRows = remember(favoriteSummaries, columnCount, isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown) {
                            favoriteSummaries.chunked(columnCount).mapIndexed { rowIdx, row ->
                                val nonLive = row.map {
                                    GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                }
                                val labels = row.mapIndexed { idx, item ->
                                    formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown)
                                }
                                LineRowItems(
                                    key = "fav_row_$rowIdx",
                                    items = row,
                                    countLabels = labels,
                                    isNonLiveFlags = nonLive,
                                )
                            }
                        }
                        val regularRows = remember(primaryRegularLines, columnCount, isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown) {
                            primaryRegularLines.chunked(columnCount).map { row ->
                                val nonLive = row.map {
                                    GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                }
                                val labels = row.mapIndexed { idx, item ->
                                    formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown)
                                }
                                LineRowItems(
                                    key = "reg_row_${row.first().lineCode}",
                                    items = row,
                                    countLabels = labels,
                                    isNonLiveFlags = nonLive,
                                )
                            }
                        }
                        val inactiveRows = remember(bottomInactiveLines, columnCount, isInactiveExpanded, isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown) {
                            if (!isInactiveExpanded) {
                                emptyList()
                            } else {
                                bottomInactiveLines.chunked(columnCount).map { row ->
                                    val nonLive = row.map {
                                        GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) && it.activeVehicleCount == 0
                                    }
                                    val labels = row.mapIndexed { idx, item ->
                                        formatLineTileCountLabel(item, nonLive[idx], isGlobalLineCountsUpstreamEmpty, areLineCountsUnknown)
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
                                .sinkBelowSheet()
                                .testTag("active_lines_grid"),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 2.dp, bottom = 20.dp + navigationBarHeight() + SheetListSink),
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
            if (activeCanScrollDown) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .sinkBelowSheet()
                        .background(bottomSheetFadeBrush),
                )
            }
            }
            }
        }
    }
}
