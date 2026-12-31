package com.tobus.ui.arrivalalerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.lineNameContains
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.foldForSearch
import com.tobus.data.model.transit.mergeStopSequences
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.servicealerts.TimetableServiceNotice
import com.tobus.ui.state.TransitStopSaver
import com.tobus.ui.theme.GlassRowActiveBorder
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.UUID
import kotlinx.coroutines.launch

/** Between the three steps of the editor. */
private val STEP_GAP = 16.dp

/**
 * Returns true when the user's line search query refers to the Turin underground Metro
 * (`METRO`, `METROPOLITANA`, `M1`, `M1U`), which is not GPS-tracked in real time by GTT.
 */
internal fun isMetroLineSearchQuery(rawQuery: String): Boolean {
    val q = rawQuery.trim().uppercase()
    if (q.isEmpty()) return false
    if (GtfsRtProtobufParser.isNonLiveTrackedLine(q)) return true
    if (q == "M1" || q == "M1U" || q == "M1F" || q == "M1UF") return true
    if (q.contains("METRO")) return true
    if (q.length >= 3 && "METROPOLITANA".startsWith(q)) return true
    return false
}

/**
 * Clean 3-block guided editor for creating or editing a [StopArrivalAlertRule]:
 * 1. Line + Direction + Stop (search bar + favorite lines directly underneath; Metro excluded with explanation)
 * 2. Weekdays + Time Window (Quick single window + optional "Orari diversi per giorno")
 * 3. Lead Time (5 / 8 / 10 / 15 min) + Window Mode (First bus only vs. All buses in window)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopArrivalAlertEditorSheet(
    initialRule: StopArrivalAlertRule?,
    allLines: List<LineSummary>,
    favoriteLines: List<String> = emptyList(),
    favoriteStops: List<FavoriteStop>,
    isLoadingLines: Boolean,
    onLoadRoutePatternsForLine: suspend (String) -> List<RoutePattern>,
    onLoadLineStopsByDirection: suspend (String) -> Map<Int, List<TransitStop>>,
    onCheckLineWithoutLivePositions: suspend (String) -> Boolean = { false },
    /** What GTT says about the stop with this number on its pole, see [stopNotices]. */
    noticesAtStop: (String) -> List<ServiceAlertInfo> = { emptyList() },
    onSave: (StopArrivalAlertRule) -> Unit,
    onDismiss: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
    val view = LocalView.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    // What the user has entered outlives the activity: turning the phone or switching to the dark theme recreates it
    var selectedLine by rememberSaveable(initialRule) {
        val initCode = initialRule?.lineCode.orEmpty()
        mutableStateOf(if (GtfsRtProtobufParser.isNonLiveTrackedLine(initCode)) "" else initCode)
    }
    var selectedDirectionId by rememberSaveable(initialRule) { mutableIntStateOf(initialRule?.directionId ?: 0) }
    var selectedStop by rememberSaveable(initialRule, stateSaver = TransitStopSaver) {
        mutableStateOf(
            initialRule?.takeUnless { GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) }?.let {
                TransitStop(
                    stopId = it.stopId,
                    stopCode = it.stopCode,
                    name = it.stopName,
                    lat = it.lat,
                    lon = it.lon,
                    directionId = it.directionId,
                )
            },
        )
    }
    var selectedTerminus by rememberSaveable(initialRule, stateSaver = TerminusSaver) { mutableStateOf(initialRule?.terminusName) }

    var lineSearchQuery by rememberSaveable { mutableStateOf("") }
    var isLineListExpanded by rememberSaveable(initialRule) { mutableStateOf(initialRule == null) }
    var stopSearchQuery by rememberSaveable { mutableStateOf("") }
    // Like the line list: open while there is no stop yet, then only on request, or the chosen stop would show twice
    var isStopListReopened by rememberSaveable(initialRule) { mutableStateOf(false) }
    var loadedPatterns by remember { mutableStateOf<List<RoutePattern>>(emptyList()) }
    var isLoadingPatterns by remember { mutableStateOf(false) }
    var patternsLoadError by remember(selectedLine) { mutableStateOf(false) }
    var patternsReloadNonce by remember(selectedLine) { mutableIntStateOf(0) }

    var selectedDays by rememberSaveable(initialRule, stateSaver = DaysSaver) {
        mutableStateOf(initialRule?.daysOfWeek?.ifEmpty { setOf(1, 2, 3, 4, 5) } ?: setOf(1, 2, 3, 4, 5))
    }
    var defaultWindow by rememberSaveable(initialRule, stateSaver = TimeWindowSaver) {
        mutableStateOf(
            initialRule?.defaultWindow ?: TimeWindow(
                startMinuteOfDay = 12 * 60 + 45,
                endMinuteOfDay = 13 * 60 + 5,
            ),
        )
    }
    var usePerDayWindows by rememberSaveable(initialRule) { mutableStateOf(initialRule?.usePerDayWindows ?: false) }
    val perDayWindows = rememberSaveable(initialRule, saver = DayWindowsSaver) {
        mutableStateMapOf<Int, TimeWindow>().apply {
            initialRule?.perDayWindows?.forEach { (d, w) -> put(d, w) }
        }
    }
    var leadMinutes by rememberSaveable(initialRule) {
        mutableIntStateOf(initialRule?.leadMinutes ?: StopArrivalAlertRule.DEFAULT_LEAD_MINUTES)
    }
    var notifyAllBusesInWindow by rememberSaveable(initialRule) {
        mutableStateOf(initialRule?.notifyAllBusesInWindow ?: false)
    }

    var activePicker by remember { mutableStateOf<ActiveTimePickerRequest?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    var isLineWithoutLivePositions by remember(selectedLine) { mutableStateOf(false) }
    LaunchedEffect(selectedLine) {
        isLineWithoutLivePositions = selectedLine.isNotBlank() && onCheckLineWithoutLivePositions(selectedLine)
    }

    LaunchedEffect(selectedLine, patternsReloadNonce) {
        if (selectedLine.isBlank() || GtfsRtProtobufParser.isNonLiveTrackedLine(selectedLine)) {
            loadedPatterns = emptyList()
            patternsLoadError = false
            isLoadingPatterns = false
            return@LaunchedEffect
        }
        isLoadingPatterns = true
        patternsLoadError = false
        val result = runCatching { onLoadRoutePatternsForLine(selectedLine) }
        val patterns = result.getOrDefault(emptyList())
        loadedPatterns = patterns
        patternsLoadError = result.isFailure || patterns.isEmpty()
        isLoadingPatterns = false
        if (patterns.isNotEmpty()) {
            val availableDirs = patterns.map { it.directionId }.distinct()
            if (selectedDirectionId !in availableDirs) {
                selectedDirectionId = availableDirs.first()
            }
            if (selectedTerminus.isNullOrBlank()) {
                selectedTerminus = patterns.firstOrNull { it.directionId == selectedDirectionId }?.terminusName()
            }
        }
    }

    val directionOptions = remember(loadedPatterns) {
        loadedPatterns
            .groupBy { it.directionId }
            .entries
            .sortedBy { it.key }
            .map { (dirId, pats) ->
                val main = pats.maxByOrNull { it.stops.size } ?: pats.first()
                dirId to main
            }
    }

    // The patterns are today's main path: an alert set on a holiday for Mon-Fri also needs the weekday stops. They take a
    // moment longer, so the list opens with today's path and completes itself.
    var allStopsByDirection by remember(selectedLine) { mutableStateOf<Map<Int, List<TransitStop>>>(emptyMap()) }
    // A list keeps its place when rows change above it: here that hid the first stops found
    val stopListState = rememberLazyListState()
    LaunchedEffect(selectedLine) {
        if (selectedLine.isBlank()) return@LaunchedEffect
        val allStops = onLoadLineStopsByDirection(selectedLine)
        val untouched = !stopListState.canScrollBackward
        allStopsByDirection = allStops
        if (untouched) stopListState.requestScrollToItem(0)
    }
    LaunchedEffect(stopSearchQuery, selectedDirectionId) { stopListState.requestScrollToItem(0) }

    val stopsForSelectedDirection = remember(loadedPatterns, selectedDirectionId, allStopsByDirection) {
        val pats = loadedPatterns.filter { it.directionId == selectedDirectionId }
        val main = pats.maxByOrNull { it.stops.size } ?: pats.firstOrNull()
        mergeStopSequences(listOf(main?.stops.orEmpty(), allStopsByDirection[selectedDirectionId].orEmpty()))
    }

    val filteredStops = remember(stopsForSelectedDirection, stopSearchQuery) {
        stopsForSelectedDirection.filter { it.matchesStopFilter(stopSearchQuery) }
    }

    val nonMetroFavoriteLines = remember(favoriteLines) {
        favoriteLines
            .map { it.trim().uppercase() }
            .filter { it.isNotEmpty() && !GtfsRtProtobufParser.isNonLiveTrackedLine(it) }
            .distinct()
    }

    val nonMetroFavoriteStops = remember(favoriteStops) {
        favoriteStops.filterNot { GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode) }
    }

    val trimmedLineQuery = lineSearchQuery.trim()
    val isMetroQuery = remember(trimmedLineQuery) { isMetroLineSearchQuery(trimmedLineQuery) }

    val searchedLines = remember(allLines, nonMetroFavoriteLines, trimmedLineQuery, isMetroQuery) {
        if (trimmedLineQuery.isEmpty() || isMetroQuery) {
            emptyList()
        } else {
            val catalogMatches = allLines
                .asSequence()
                .map { it.lineCode.trim().uppercase() }
                .filter { it.isNotEmpty() && !GtfsRtProtobufParser.isNonLiveTrackedLine(it) }
                .filter { lineNameContains(it, trimmedLineQuery) }
                .toList()
            val favMatches = nonMetroFavoriteLines.filter {
                lineNameContains(it, trimmedLineQuery)
            }
            (favMatches + catalogMatches)
                .distinctBy { it.uppercase() }
                .sortedWith(
                    compareBy<String> { !it.equals(trimmedLineQuery, ignoreCase = true) }
                        .thenBy { !it.startsWith(trimmedLineQuery, ignoreCase = true) }
                        .thenComparator(GtfsRtProtobufParser::compareLineCodes),
                )
                .take(24)
        }
    }

    val contentScroll = rememberScrollState()
    // "Save" is always in sight, the step to complete often is not: the error also scrolls to it
    val scope = rememberCoroutineScope()
    var firstStepHeight by remember { mutableIntStateOf(0) }
    val stepGapPx = with(LocalDensity.current) { STEP_GAP.roundToPx() }
    val showError: (message: String, inFirstStep: Boolean) -> Unit = { message, inFirstStep ->
        performLightHaptic(view, LightHapticKind.TOGGLE_OFF)
        validationError = message
        val target = if (inFirstStep) 0 else firstStepHeight + stepGapPx
        scope.launch { if (isReducedMotion) contentScroll.scrollTo(target) else contentScroll.animateScrollTo(target) }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground(accentColor = secondaryAccent)

        Column(
            modifier = Modifier
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                // The limit must come before the fill, or it does nothing
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi", "Close"),
                    onClick = onDismiss,
                    modifier = Modifier.testTag("arrival_editor_close"),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (initialRule == null) {
                            tr("Nuovo avviso di arrivo", "New arrival alert")
                        } else {
                            tr("Modifica avviso", "Edit arrival alert")
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                    )
                    Text(
                        text = tr("Solo mezzi tracciati Live GPS", "Live GPS vehicles only"),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isExpressive) cs.primary else secondaryAccent,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(contentScroll)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(STEP_GAP),
            ) {
                // ═════════════════════════════════════════════════════════════════
                // BLOCCO 1: LINEA E FERMATA
                // ═════════════════════════════════════════════════════════════════
                GlassBand(modifier = Modifier.onSizeChanged { firstStepHeight = it.height }, contentPadding = 16.dp) {
                    SectionStepHeader(
                        stepNumber = "1",
                        title = tr("Linea e fermata", "Line & stop"),
                        accent = primaryAccent,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    val primaryRimBrush = remember(primaryAccent) { liquidGlassTintedRimBrush(primaryAccent) }
                    val secondaryRimBrush = remember(secondaryAccent) { liquidGlassTintedRimBrush(secondaryAccent) }

                    // 1-tap shortcut from Favorite Stops (★) (Metro stops excluded)
                    if (nonMetroFavoriteStops.isNotEmpty()) {
                        Text(
                            text = tr("Scorciatoia Fermate Preferite ★", "Favorite Stops shortcut ★"),
                            style = MaterialTheme.typography.labelMedium,
                            color = primaryAccent,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            nonMetroFavoriteStops.forEach { fav ->
                                val isChosen = selectedStop?.stopId.equals(fav.stopId, ignoreCase = true) &&
                                    selectedLine.equals(fav.lineCode, ignoreCase = true)
                                val favInt = remember(fav.stopId, fav.lineCode) { MutableInteractionSource() }
                                val favBg by animateColorAsState(
                                    targetValue = if (isExpressive) {
                                        if (isChosen) cs.primaryContainer else cs.surfaceContainerLowest
                                    } else {
                                        if (isChosen) primaryAccent.copy(alpha = 0.24f) else GlassRowFill
                                    },
                                    animationSpec = when {
                                        isReducedMotion -> snap()
                                        isExpressive -> expressiveDefaultEffects()
                                        else -> LiquidGlassMotion.silkyEffects(200)
                                    },
                                    label = "editor_fav_bg_${fav.stopId}",
                                )
                                Surface(
                                    modifier = Modifier
                                        .heightIn(min = if (isExpressive) 44.dp else 40.dp)
                                        .glassInteractive(favInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                                            selectedLine = fav.lineCode
                                            selectedDirectionId = fav.directionId
                                            selectedTerminus = fav.terminusName
                                            selectedStop = fav.toTransitStop()
                                            isStopListReopened = false
                                            isLineListExpanded = false
                                            validationError = null
                                        }
                                        .testTag("editor_fav_stop_${fav.stopId}"),
                                    shape = RoundedCornerShape(999.dp),
                                    color = favBg,
                                    border = if (isExpressive) {
                                        null
                                    } else {
                                        BorderStroke(
                                            1.dp,
                                            if (isChosen) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                                        )
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .then(
                                                if (isExpressive) {
                                                    Modifier
                                                } else {
                                                    Modifier
                                                        .then(if (isChosen) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                                        .liquidGlassSpecularPress(favInt, tint = primaryAccent)
                                                },
                                            )
                                            .padding(horizontal = 13.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = if (isExpressive && isChosen) cs.onPrimaryContainer else primaryAccent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "L.${lineDisplayName(fav.lineCode)} · ${shortTurinPlaceName(fav.name)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isExpressive && isChosen) cs.onPrimaryContainer else TextPrimary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    // Line picker header row
                    val lineToggleInt = remember { MutableInteractionSource() }
                    val lineRowShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(lineRowShape)
                            .glassInteractive(lineToggleInt) { isLineListExpanded = !isLineListExpanded }
                            .then(
                                if (isExpressive) {
                                    Modifier.background(cs.surfaceContainerLowest, lineRowShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, lineRowShape)
                                        .border(
                                            1.dp,
                                            if (selectedLine.isNotEmpty()) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                                            lineRowShape,
                                        )
                                        .liquidGlassSpecularPress(lineToggleInt, tint = primaryAccent)
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("editor_line_selector"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isExpressive) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(cs.primaryContainer, ExpressiveSquircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = ToBusIcons.vehicleForLine(selectedLine),
                                    contentDescription = null,
                                    tint = cs.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = ToBusIcons.vehicleForLine(selectedLine),
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Linea GTT", "GTT Line"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                            )
                            Text(
                                text = if (selectedLine.isNotEmpty()) {
                                    tr("Linea ${lineDisplayName(selectedLine)}", "Line ${lineDisplayName(selectedLine)}")
                                } else if (isLineListExpanded) {
                                    tr("Scegli una linea", "Choose a line")
                                } else {
                                    tr("Tocca per cercare o scegliere una linea", "Tap to search or choose a line")
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (isLineListExpanded) tr("Chiudi", "Close") else tr("Cambia", "Change"),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isExpressive) cs.primary else secondaryAccent,
                        )
                    }

                    AnimatedVisibility(
                        visible = isLineListExpanded,
                        enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                        exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
                    ) {
                        AlertLineSearchSection(
                            lineSearchQuery = lineSearchQuery,
                            onLineSearchQueryChange = { lineSearchQuery = it },
                            isMetroQuery = isMetroQuery,
                            trimmedLineQuery = trimmedLineQuery,
                            nonMetroFavoriteLines = nonMetroFavoriteLines,
                            searchedLines = searchedLines,
                            isLoadingLines = isLoadingLines,
                            selectedLine = selectedLine,
                            primaryAccent = primaryAccent,
                            secondaryAccent = secondaryAccent,
                            onPrimaryAccent = onPrimaryAccent,
                            onSelectLine = { lineCode ->
                                if (!selectedLine.equals(lineCode, ignoreCase = true)) {
                                    selectedLine = lineCode
                                    selectedStop = null
                                    selectedTerminus = null
                                    stopSearchQuery = ""
                                }
                                isLineListExpanded = false
                                validationError = null
                            },
                        )
                    }

                    // Direction & Stop selector (shown once a line is chosen)
                    AnimatedVisibility(
                        visible = selectedLine.isNotEmpty(),
                        enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                        exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
                    ) {
                        Column(modifier = Modifier.padding(top = 14.dp)) {
                            if (isLineWithoutLivePositions) {
                                LineNotTrackedWarning(
                                    title = tr(
                                        "La linea ${lineDisplayName(selectedLine)} non trasmette la posizione",
                                        "Line ${lineDisplayName(selectedLine)} does not share its position",
                                    ),
                                    message = tr(
                                        "Gli avvisi seguono i mezzi dal vivo: su questa linea potrebbero non arrivare. Controlla gli orari della fermata.",
                                        "Alerts follow live vehicles: on this line they may never arrive. Check the stop timetable instead.",
                                    ),
                                    modifier = Modifier
                                        .padding(bottom = 12.dp)
                                        .testTag("editor_line_not_tracked_warning"),
                                )
                            }
                            if (isLoadingPatterns && directionOptions.isEmpty()) {
                                Row(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isExpressive) {
                                        ExpressiveMorphingLoader(
                                            size = 22.dp,
                                            containerColor = cs.primaryContainer,
                                            indicatorColor = cs.primary,
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            color = secondaryAccent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = tr("Carico direzioni e fermate…", "Loading directions & stops…"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                    )
                                }
                            } else if (directionOptions.isNotEmpty()) {
                                Text(
                                    text = tr("Direzione (capolinea)", "Direction (terminus)"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSubtitle,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    directionOptions.forEach { (dirId, pat) ->
                                        val isChosen = selectedDirectionId == dirId
                                        val dirInt = remember(dirId) { MutableInteractionSource() }
                                        val dirCorner by animateDpAsState(
                                            targetValue = if (isExpressive) (if (isChosen) 20.dp else 14.dp) else 14.dp,
                                            animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                                            label = "dir_corner_$dirId",
                                        )
                                        val dirBg by animateColorAsState(
                                            targetValue = if (isExpressive) {
                                                if (isChosen) cs.secondaryContainer else cs.surfaceContainerLowest
                                            } else {
                                                if (isChosen) secondaryAccent.copy(alpha = 0.22f) else GlassRowFill
                                            },
                                            animationSpec = when {
                                                isReducedMotion -> snap()
                                                isExpressive -> expressiveDefaultEffects()
                                                else -> LiquidGlassMotion.silkyEffects(200)
                                            },
                                            label = "dir_bg_$dirId",
                                        )
                                        val terminusLabel = shortTurinPlaceName(
                                            pat.terminusName()
                                                ?: pat.name.ifBlank { tr("Direzione ${dirId + 1}", "Direction ${dirId + 1}") },
                                        )
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .glassInteractive(dirInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                                                    if (selectedDirectionId != dirId) {
                                                        selectedDirectionId = dirId
                                                        selectedTerminus = pat.terminusName()
                                                        selectedStop = null
                                                    }
                                                }
                                                .selectedForAccessibility(isChosen)
                                                .testTag("editor_direction_$dirId"),
                                            shape = RoundedCornerShape(dirCorner),
                                            color = dirBg,
                                            border = if (isExpressive) {
                                                null
                                            } else {
                                                BorderStroke(
                                                    width = if (isChosen) 1.15.dp else 0.95.dp,
                                                    brush = if (isChosen) secondaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                                                )
                                            },
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .then(
                                                        if (isExpressive) {
                                                            Modifier
                                                        } else {
                                                            Modifier
                                                                .then(if (isChosen) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                                                .liquidGlassSpecularPress(dirInt, tint = secondaryAccent)
                                                        },
                                                    )
                                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "→ $terminusLabel",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                    ),
                                                    color = if (isExpressive) {
                                                        if (isChosen) cs.onSecondaryContainer else cs.onSurfaceVariant
                                                    } else {
                                                        if (isChosen) TextPrimary else TextSubtitle
                                                    },
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = tr("Fermata da monitorare", "Stop to monitor"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSubtitle,
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                selectedStop?.let { chosen ->
                                    val selectedStopShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                                    val stopToggleInt = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(selectedStopShape)
                                            .glassInteractive(stopToggleInt) {
                                                // Reopened to pick another one: an old filter would hide the others
                                                if (!isStopListReopened) stopSearchQuery = ""
                                                isStopListReopened = !isStopListReopened
                                            }
                                            .testTag("editor_chosen_stop")
                                            .background(
                                                if (isExpressive) cs.primaryContainer else primaryAccent.copy(alpha = 0.14f),
                                                selectedStopShape,
                                            )
                                            .then(
                                                if (isExpressive) {
                                                    Modifier
                                                } else {
                                                    Modifier
                                                        .background(LiquidGlassBrushes.CardTopSheenBrush, selectedStopShape)
                                                        .border(1.dp, primaryRimBrush, selectedStopShape)
                                                        .liquidGlassSpecularPress(stopToggleInt, tint = primaryAccent)
                                                },
                                            )
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Place,
                                            contentDescription = null,
                                            tint = if (isExpressive) cs.onPrimaryContainer else primaryAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stopNameLabel(chosen.name),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (isExpressive) cs.onPrimaryContainer else TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "#${chosen.displayCode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isExpressive) cs.onPrimaryContainer.copy(alpha = 0.85f) else primaryAccent,
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = if (isStopListReopened) tr("Chiudi", "Close") else tr("Cambia", "Change"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isExpressive) cs.onPrimaryContainer else secondaryAccent,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    // Suspended or moved: told before saving, never forbidden, as buses may call metres away
                                    TimetableServiceNotice(
                                        notices = noticesAtStop(chosen.displayCode),
                                        nowSec = System.currentTimeMillis() / 1000L,
                                        isShortWindow = false,
                                        modifier = Modifier.padding(bottom = 8.dp),
                                        showsFirstWords = true,
                                    )
                                }

                                AnimatedVisibility(
                                    visible = selectedStop == null || isStopListReopened,
                                    enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                                    exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
                                ) {
                                    Column(modifier = Modifier.keepAboveKeyboard(contentScroll)) {
                                        GlassSearchField(
                                            value = stopSearchQuery,
                                            onValueChange = { stopSearchQuery = it },
                                            placeholder = tr("Filtra fermate (nome o codice…)", "Filter stops (name or code…)"),
                                            cursorColor = if (isExpressive) cs.primary else secondaryAccent,
                                            testTag = "editor_stop_search",
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))

                                        if (filteredStops.isEmpty()) {
                                            val emptyShape = RoundedCornerShape(if (isExpressive) 18.dp else 12.dp)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(
                                                        if (isExpressive) {
                                                            Modifier.background(cs.surfaceContainerLowest, emptyShape)
                                                        } else {
                                                            Modifier
                                                                .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, emptyShape)
                                                                .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, emptyShape)
                                                        },
                                                    )
                                                    .padding(horizontal = 14.dp, vertical = 14.dp)
                                                    .testTag("editor_stops_empty"),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = if (stopSearchQuery.isNotBlank()) {
                                                        tr(
                                                            "Nessuna fermata trovata per \"${stopSearchQuery.trim()}\".",
                                                            "No stops matching \"${stopSearchQuery.trim()}\".",
                                                        )
                                                    } else {
                                                        tr(
                                                            "Nessuna fermata disponibile per questa direzione.",
                                                            "No stops available for this direction.",
                                                        )
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = TextSubtitle,
                                                )
                                            }
                                        } else {
                                            // Compact bounded LazyColumn of stops along this direction
                                            LazyColumn(
                                                state = stopListState,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 220.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                items(filteredStops, key = { it.stopId }) { st ->
                                                    val isChosen = selectedStop?.stopId.equals(st.stopId, ignoreCase = true)
                                                    val stInt = remember(st.stopId) { MutableInteractionSource() }
                                                    val rowShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .heightIn(min = if (isExpressive) 48.dp else 40.dp)
                                                            .clip(rowShape)
                                                            .glassInteractive(stInt, hapticKind = LightHapticKind.SWITCH_STOP) {
                                                                selectedStop = st
                                                                isStopListReopened = false
                                                                selectedTerminus = directionOptions
                                                                    .firstOrNull { it.first == selectedDirectionId }
                                                                    ?.second?.terminusName()
                                                                validationError = null
                                                            }
                                                            .then(
                                                                if (isExpressive) {
                                                                    Modifier.background(
                                                                        color = if (isChosen) cs.primaryContainer else cs.surfaceContainerLowest,
                                                                        shape = rowShape,
                                                                    )
                                                                } else {
                                                                    Modifier
                                                                        .then(
                                                                            if (isChosen) {
                                                                                Modifier
                                                                                    .background(GlassRowActiveFill, rowShape)
                                                                                    .background(LiquidGlassBrushes.PillSpecularSheenBrush, rowShape)
                                                                            } else {
                                                                                Modifier.background(LiquidGlassBrushes.SubtleRowSurfaceBrush, rowShape)
                                                                            },
                                                                        )
                                                                        .border(
                                                                            width = if (isChosen) 1.05.dp else 0.9.dp,
                                                                            brush = if (isChosen) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                                                                            shape = rowShape,
                                                                        )
                                                                        .liquidGlassSpecularPress(stInt, tint = primaryAccent)
                                                                },
                                                            )
                                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                                            .selectedForAccessibility(isChosen, longList = true)
                                                            .testTag("editor_stop_row_${st.stopCode}"),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Text(
                                                            text = stopNameLabel(st.name),
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = if (isExpressive && isChosen) cs.onPrimaryContainer else TextPrimary,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f),
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = "#${st.displayCode}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (isExpressive) {
                                                                if (isChosen) cs.onPrimaryContainer else cs.onSurfaceVariant
                                                            } else {
                                                                if (isChosen) primaryAccent else TextSubtitle
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                val errShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (isExpressive) {
                                                Modifier.background(cs.surfaceContainerLowest, errShape)
                                            } else {
                                                Modifier
                                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, errShape)
                                                    .border(0.95.dp, LiquidGlassBrushes.SubtleRowRimBrush, errShape)
                                            },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("editor_patterns_error"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = if (patternsLoadError) {
                                            tr(
                                                "Impossibile caricare direzioni e fermate. Controlla la connessione.",
                                                "Unable to load directions and stops. Check your connection.",
                                            )
                                        } else {
                                            tr(
                                                "Nessun percorso disponibile al momento per questa linea.",
                                                "No routes currently available for this line.",
                                            )
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val retryInt = remember { MutableInteractionSource() }
                                    Surface(
                                        modifier = Modifier
                                            .heightIn(min = if (isExpressive) 48.dp else 38.dp)
                                            .glassInteractive(retryInt, hapticKind = LightHapticKind.TAP_SOFT) { patternsReloadNonce++ }
                                            .testTag("editor_patterns_retry"),
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isExpressive) cs.secondaryContainer else secondaryAccent.copy(alpha = 0.20f),
                                        border = if (isExpressive) null else BorderStroke(1.dp, secondaryRimBrush),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .then(
                                                    if (isExpressive) {
                                                        Modifier
                                                    } else {
                                                        Modifier
                                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                                            .liquidGlassSpecularPress(retryInt, tint = secondaryAccent)
                                                    },
                                                )
                                                .padding(horizontal = 14.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = if (isExpressive) cs.onSecondaryContainer else secondaryAccent,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                text = tr("Riprova", "Retry"),
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (isExpressive) cs.onSecondaryContainer else TextPrimary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AlertScheduleAndLeadSections(
                    selectedLine = selectedLine,
                    selectedDays = selectedDays,
                    onSelectDays = { selectedDays = it },
                    defaultWindow = defaultWindow,
                    onUpdateDefaultWindow = { defaultWindow = it },
                    usePerDayWindows = usePerDayWindows,
                    onToggleUsePerDayWindows = { usePerDayWindows = it },
                    perDayWindows = perDayWindows,
                    leadMinutes = leadMinutes,
                    onSelectLeadMinutes = { leadMinutes = it },
                    notifyAllBusesInWindow = notifyAllBusesInWindow,
                    onSelectNotifyAllBusesInWindow = { notifyAllBusesInWindow = it },
                    primaryAccent = primaryAccent,
                    secondaryAccent = secondaryAccent,
                    onPrimaryAccent = onPrimaryAccent,
                    onRequestTimePicker = { activePicker = it },
                    onClearValidationError = { validationError = null },
                )

                Spacer(modifier = Modifier.height(8.dp))
            }

            // Bottom sticky Save bar (with always-visible inline validation banner above CTA)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ToBusThemeTokens.redTextInk,
                        modifier = Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .padding(horizontal = 4.dp)
                            .testTag("editor_validation_error"),
                    )
                }
                val saveInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .glassInteractive(saveInt, hapticKind = null) {
                            if (GtfsRtProtobufParser.isNonLiveTrackedLine(selectedLine)) {
                                showError(
                                    tr(
                                        "La linea Metro non è tracciata in tempo reale da GTT e non può essere usata per gli avvisi Live.",
                                        "The Metro line is not tracked in real time by GTT and cannot be used for Live alerts.",
                                    ),
                                    true,
                                )
                                return@glassInteractive
                            }
                            val chosenStop = selectedStop
                            if (selectedLine.isBlank() || chosenStop == null) {
                                showError(
                                    if (selectedLine.isBlank()) {
                                        tr("Seleziona prima una linea e una fermata.", "Please select a line and a stop first.")
                                    } else {
                                        tr("Scegli anche la fermata da seguire.", "Choose the stop to follow too.")
                                    },
                                    true,
                                )
                                return@glassInteractive
                            }
                            if (selectedDays.isEmpty()) {
                                showError(
                                    tr("Seleziona almeno un giorno della settimana.", "Select at least one day of the week."),
                                    false,
                                )
                                return@glassInteractive
                            }
                            if (!usePerDayWindows && !defaultWindow.isValid()) {
                                showError(
                                    tr(
                                        "L'orario di fine deve essere almeno 5 minuti dopo l'inizio.",
                                        "End time must be at least 5 minutes after start time.",
                                    ),
                                    false,
                                )
                                return@glassInteractive
                            }
                            if (usePerDayWindows) {
                                val invalidDay = selectedDays.sorted().firstOrNull { d ->
                                    !(perDayWindows[d] ?: defaultWindow).isValid()
                                }
                                if (invalidDay != null) {
                                    showError(
                                        tr(
                                            "Controlla la fascia di ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)} (minimo 5 minuti).",
                                            "Check ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)}'s window (at least 5 minutes).",
                                        ),
                                        false,
                                    )
                                    return@glassInteractive
                                }
                            }
                            performLightHaptic(view, LightHapticKind.SUCCESS)
                            val rule = StopArrivalAlertRule(
                                id = initialRule?.id ?: UUID.randomUUID().toString(),
                                enabled = initialRule?.enabled ?: true,
                                lineCode = selectedLine.trim().uppercase(),
                                stopId = chosenStop.stopId,
                                stopCode = chosenStop.displayCode,
                                stopName = chosenStop.name,
                                directionId = chosenStop.directionId,
                                terminusName = selectedTerminus,
                                lat = chosenStop.lat,
                                lon = chosenStop.lon,
                                daysOfWeek = selectedDays,
                                defaultWindow = defaultWindow,
                                usePerDayWindows = usePerDayWindows,
                                perDayWindows = if (usePerDayWindows) {
                                    selectedDays.associateWith { d -> perDayWindows[d] ?: defaultWindow }
                                } else {
                                    emptyMap()
                                },
                                leadMinutes = leadMinutes,
                                notifyAllBusesInWindow = notifyAllBusesInWindow,
                            )
                            onSave(rule)
                        }
                        .testTag("editor_save_rule_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = primaryAccent,
                    border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
                ) {
                    Box(
                        modifier = if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(saveInt, tint = Color.White, pressAlpha = 0.24f)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr("Salva avviso", "Save alert"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = onPrimaryAccent,
                        )
                    }
                }
            }
        }

        activePicker?.let { req ->
            GlassTimePickerDialog(
                title = req.title,
                initialMinuteOfDay = req.initialMinute,
                onConfirm = { picked ->
                    req.onApply(picked)
                    activePicker = null
                    validationError = null
                },
                onDismiss = { activePicker = null },
            )
        }
    }
}

/**
 * By name, or by the number written on the pole ("317" or "#317"). Never by the GTFS stop_id: it is not shown anywhere and
 * often is the number of another stop ("18" also listed pole 2653, whose id is 18).
 */
internal fun TransitStop.matchesStopFilter(query: String): Boolean {
    val typed = foldForSearch(query).trim().removePrefix("#")
    return typed.isEmpty() ||
        foldForSearch(name).contains(typed) ||
        stopCode.ifBlank { stopId }.contains(typed, ignoreCase = true)
}

/** Empty, not null, for the reason given at [TransitStopSaver]. */
private val TerminusSaver = Saver<String?, String>(save = { it.orEmpty() }, restore = { it.ifEmpty { null } })

private val DaysSaver = Saver<Set<Int>, IntArray>(save = { it.toIntArray() }, restore = { it.toSet() })

private val TimeWindowSaver = Saver<TimeWindow, IntArray>(
    save = { intArrayOf(it.startMinuteOfDay, it.endMinuteOfDay) },
    restore = { TimeWindow(it[0], it[1]) },
)

private val DayWindowsSaver = Saver<SnapshotStateMap<Int, TimeWindow>, IntArray>(
    save = { windows ->
        windows.flatMap { (day, w) -> listOf(day, w.startMinuteOfDay, w.endMinuteOfDay) }.toIntArray()
    },
    restore = { saved ->
        mutableStateMapOf<Int, TimeWindow>().apply {
            for (i in saved.indices step 3) put(saved[i], TimeWindow(saved[i + 1], saved[i + 2]))
        }
    },
)
