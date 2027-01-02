package com.tobus.ui.arrivalalerts

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.core.lineDisplayName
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
import com.tobus.core.GttIdentifiers
import com.tobus.ui.expressive.ExpressiveMorphingLoader
import com.tobus.ui.glass.AmbientGlowBackground
import com.tobus.ui.glass.GlassBand
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.state.TransitStopSaver
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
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
    if (GttIdentifiers.isNonLiveTrackedLine(q)) return true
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
        mutableStateOf(if (GttIdentifiers.isNonLiveTrackedLine(initCode)) "" else initCode)
    }
    var selectedDirectionId by rememberSaveable(initialRule) { mutableIntStateOf(initialRule?.directionId ?: 0) }
    var selectedStop by rememberSaveable(initialRule, stateSaver = TransitStopSaver) {
        mutableStateOf(
            initialRule?.takeUnless { GttIdentifiers.isNonLiveTrackedLine(it.lineCode) }?.let {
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

    // The chosen favourite has no line of its own: kept while a line is picked, then checked against the path of that line
    var isFavoriteToPlace by rememberSaveable(initialRule) { mutableStateOf(false) }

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
        if (selectedLine.isBlank() || GttIdentifiers.isNonLiveTrackedLine(selectedLine)) {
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

    LaunchedEffect(loadedPatterns, selectedStop?.stopId, isFavoriteToPlace) {
        val stop = selectedStop
        if (!isFavoriteToPlace || stop == null || isLoadingPatterns || loadedPatterns.isEmpty()) return@LaunchedEffect
        val calls = loadedPatterns.filter { pattern -> pattern.stops.any { GttStopArrivalsMatching.isSamePole(it, stop) } }
        val match = calls.firstOrNull { it.directionId == selectedDirectionId } ?: calls.firstOrNull()
        if (match != null) {
            selectedDirectionId = match.directionId
            selectedTerminus = match.terminusName()
            selectedStop = stop.copy(directionId = match.directionId)
        } else {
            validationError = tr(
                "La linea ${lineDisplayName(selectedLine)} non passa da ${shortTurinPlaceName(stop.name)}",
                "Line ${lineDisplayName(selectedLine)} does not call at ${shortTurinPlaceName(stop.name)}",
            )
            selectedStop = null
        }
        isFavoriteToPlace = false
    }

    val directionOptions = remember(loadedPatterns) {
        buildAlertDirectionOptions(loadedPatterns)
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
        filterNonMetroFavoriteLines(favoriteLines)
    }

    val nonMetroFavoriteStops = remember(favoriteStops) {
        favoriteStops.filterNot { GttIdentifiers.isNonLiveTrackedLine(it.lineCode) }
    }

    val trimmedLineQuery = lineSearchQuery.trim()
    val isMetroQuery = remember(trimmedLineQuery) { isMetroLineSearchQuery(trimmedLineQuery) }

    val searchedLines = remember(allLines, nonMetroFavoriteLines, trimmedLineQuery, isMetroQuery) {
        filterAlertEditorLines(
            allLines = allLines,
            nonMetroFavoriteLines = nonMetroFavoriteLines,
            trimmedLineQuery = trimmedLineQuery,
            isMetroQuery = isMetroQuery,
        )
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
            AlertEditorTopBar(
                isNewRule = initialRule == null,
                isExpressive = isExpressive,
                cs = cs,
                secondaryAccent = secondaryAccent,
                onDismiss = onDismiss,
            )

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
                        AlertEditorFavoriteStopsStrip(
                            nonMetroFavoriteStops = nonMetroFavoriteStops,
                            selectedStop = selectedStop,
                            selectedLine = selectedLine,
                            isExpressive = isExpressive,
                            isReducedMotion = isReducedMotion,
                            cs = cs,
                            primaryAccent = primaryAccent,
                            primaryRimBrush = primaryRimBrush,
                            onSelectFavoriteStop = { fav ->
                                // A stop starred from the search has no line: the one already chosen stays, or it is asked for
                                if (fav.lineCode.isNotBlank()) selectedLine = fav.lineCode
                                isFavoriteToPlace = fav.lineCode.isBlank()
                                selectedDirectionId = fav.directionId
                                selectedTerminus = fav.terminusName
                                selectedStop = fav.toTransitStop()
                                isStopListReopened = false
                                isLineListExpanded = selectedLine.isBlank()
                                validationError = null
                            },
                        )
                    }

                    // Line picker header row
                    AlertEditorLineSelectorRow(
                        selectedLine = selectedLine,
                        isLineListExpanded = isLineListExpanded,
                        isExpressive = isExpressive,
                        cs = cs,
                        primaryAccent = primaryAccent,
                        secondaryAccent = secondaryAccent,
                        primaryRimBrush = primaryRimBrush,
                        onToggleExpand = { isLineListExpanded = !isLineListExpanded },
                    )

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
                                    if (!isFavoriteToPlace) selectedStop = null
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
                                AlertEditorDirectionSelector(
                                    directionOptions = directionOptions,
                                    selectedDirectionId = selectedDirectionId,
                                    isExpressive = isExpressive,
                                    isReducedMotion = isReducedMotion,
                                    cs = cs,
                                    secondaryAccent = secondaryAccent,
                                    secondaryRimBrush = secondaryRimBrush,
                                    onSelectDirection = { dirId, pat ->
                                        if (selectedDirectionId != dirId) {
                                            selectedDirectionId = dirId
                                            selectedTerminus = pat.terminusName()
                                            selectedStop = null
                                        }
                                    },
                                )

                                Spacer(modifier = Modifier.height(14.dp))
                                AlertEditorStopSelector(
                                    readSelectedStop = { selectedStop },
                                    isStopListReopened = isStopListReopened,
                                    stopSearchQuery = stopSearchQuery,
                                    filteredStops = filteredStops,
                                    stopListState = stopListState,
                                    contentScroll = contentScroll,
                                    noticesAtStop = noticesAtStop,
                                    isExpressive = isExpressive,
                                    isReducedMotion = isReducedMotion,
                                    cs = cs,
                                    primaryAccent = primaryAccent,
                                    secondaryAccent = secondaryAccent,
                                    primaryRimBrush = primaryRimBrush,
                                    onToggleStopList = {
                                        // Reopened to pick another one: an old filter would hide the others
                                        if (!isStopListReopened) stopSearchQuery = ""
                                        isStopListReopened = !isStopListReopened
                                    },
                                    onStopSearchQueryChange = { stopSearchQuery = it },
                                    onSelectStop = { st ->
                                        selectedStop = st
                                        isStopListReopened = false
                                        selectedTerminus = directionOptions
                                            .firstOrNull { it.first == selectedDirectionId }
                                            ?.second?.terminusName()
                                        validationError = null
                                    },
                                )
                            } else {
                                AlertEditorPatternsErrorBanner(
                                    patternsLoadError = patternsLoadError,
                                    isExpressive = isExpressive,
                                    cs = cs,
                                    secondaryAccent = secondaryAccent,
                                    secondaryRimBrush = secondaryRimBrush,
                                    onRetry = { patternsReloadNonce++ },
                                )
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
            AlertEditorSaveBar(
                initialRule = initialRule,
                selectedLine = selectedLine,
                readSelectedStop = { selectedStop },
                readSelectedTerminus = { selectedTerminus },
                selectedDays = selectedDays,
                defaultWindow = defaultWindow,
                usePerDayWindows = usePerDayWindows,
                perDayWindows = perDayWindows,
                leadMinutes = leadMinutes,
                notifyAllBusesInWindow = notifyAllBusesInWindow,
                validationError = validationError,
                isExpressive = isExpressive,
                primaryAccent = primaryAccent,
                onPrimaryAccent = onPrimaryAccent,
                view = view,
                onValidationError = showError,
                onSave = onSave,
            )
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
