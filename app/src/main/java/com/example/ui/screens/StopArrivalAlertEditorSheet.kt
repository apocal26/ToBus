package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FavoriteStop
import com.example.data.model.LineSummary
import com.example.data.model.RoutePattern
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.TimeWindow
import com.example.data.model.TransitStop
import com.example.data.model.formatTurinLabel
import com.example.data.model.isTurinTramLine
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.glass.GlassBand
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.LiquidGlassSwitch
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentRed
import com.example.ui.theme.GlassBandBorder
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowActiveBorder
import com.example.ui.theme.GlassRowActiveFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ToBusThemeTokens
import java.util.UUID

private data class ActiveTimePickerRequest(
    val title: String,
    val initialMinute: Int,
    val onApply: (Int) -> Unit,
)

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
    onSave: (StopArrivalAlertRule) -> Unit,
    onDismiss: () -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    var selectedLine by remember(initialRule) {
        val initCode = initialRule?.lineCode.orEmpty()
        mutableStateOf(if (GtfsRtProtobufParser.isNonLiveTrackedLine(initCode)) "" else initCode)
    }
    var selectedDirectionId by remember(initialRule) { mutableIntStateOf(initialRule?.directionId ?: 0) }
    var selectedStop by remember(initialRule) {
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
    var selectedTerminus by remember(initialRule) { mutableStateOf(initialRule?.terminusName) }

    var lineSearchQuery by remember { mutableStateOf("") }
    var isLineListExpanded by remember(initialRule) { mutableStateOf(initialRule == null) }
    var stopSearchQuery by remember { mutableStateOf("") }
    var loadedPatterns by remember { mutableStateOf<List<RoutePattern>>(emptyList()) }
    var isLoadingPatterns by remember { mutableStateOf(false) }

    var selectedDays by remember(initialRule) {
        mutableStateOf(initialRule?.daysOfWeek?.ifEmpty { setOf(1, 2, 3, 4, 5) } ?: setOf(1, 2, 3, 4, 5))
    }
    var defaultWindow by remember(initialRule) {
        mutableStateOf(
            initialRule?.defaultWindow ?: TimeWindow(
                startMinuteOfDay = 12 * 60 + 45,
                endMinuteOfDay = 13 * 60 + 5,
            ),
        )
    }
    var usePerDayWindows by remember(initialRule) { mutableStateOf(initialRule?.usePerDayWindows ?: false) }
    val perDayWindows = remember(initialRule) {
        mutableStateMapOf<Int, TimeWindow>().apply {
            initialRule?.perDayWindows?.forEach { (d, w) -> put(d, w) }
        }
    }
    var leadMinutes by remember(initialRule) {
        mutableIntStateOf(initialRule?.leadMinutes ?: StopArrivalAlertRule.DEFAULT_LEAD_MINUTES)
    }
    var notifyAllBusesInWindow by remember(initialRule) {
        mutableStateOf(initialRule?.notifyAllBusesInWindow ?: false)
    }

    var activePicker by remember { mutableStateOf<ActiveTimePickerRequest?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedLine) {
        if (selectedLine.isBlank() || GtfsRtProtobufParser.isNonLiveTrackedLine(selectedLine)) {
            loadedPatterns = emptyList()
            isLoadingPatterns = false
            return@LaunchedEffect
        }
        isLoadingPatterns = true
        val patterns = runCatching { onLoadRoutePatternsForLine(selectedLine) }.getOrDefault(emptyList())
        loadedPatterns = patterns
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

    val stopsForSelectedDirection = remember(loadedPatterns, selectedDirectionId) {
        val pats = loadedPatterns.filter { it.directionId == selectedDirectionId }
        val main = pats.maxByOrNull { it.stops.size } ?: pats.firstOrNull()
        main?.stops.orEmpty()
    }

    val filteredStops = remember(stopsForSelectedDirection, stopSearchQuery) {
        val q = stopSearchQuery.trim()
        if (q.isEmpty()) {
            stopsForSelectedDirection
        } else {
            stopsForSelectedDirection.filter { st ->
                st.name.contains(q, ignoreCase = true) ||
                    st.stopCode.contains(q, ignoreCase = true) ||
                    st.stopId.contains(q, ignoreCase = true)
            }
        }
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
                .filter { it.contains(trimmedLineQuery, ignoreCase = true) }
                .toList()
            val favMatches = nonMetroFavoriteLines.filter {
                it.contains(trimmedLineQuery, ignoreCase = true)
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

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground(accentColor = secondaryAccent)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .widthIn(max = 640.dp)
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
                        color = secondaryAccent,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // ═════════════════════════════════════════════════════════════════
                // BLOCCO 1: LINEA E FERMATA
                // ═════════════════════════════════════════════════════════════════
                GlassBand(contentPadding = 16.dp) {
                    SectionStepHeader(
                        stepNumber = "1",
                        title = tr("Linea e fermata", "Line & stop"),
                        accent = primaryAccent,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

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
                                val favInt = remember { MutableInteractionSource() }
                                Surface(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .glassInteractive(favInt) {
                                            selectedLine = fav.lineCode
                                            selectedDirectionId = fav.directionId
                                            selectedTerminus = fav.terminusName
                                            selectedStop = fav.toTransitStop()
                                            isLineListExpanded = false
                                            validationError = null
                                        }
                                        .testTag("editor_fav_stop_${fav.stopId}"),
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isChosen) primaryAccent.copy(alpha = 0.24f) else GlassRowFill,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isChosen) primaryAccent.copy(alpha = 0.70f) else GlassRowBorder,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = primaryAccent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "L.${fav.lineCode} · ${shortTurinPlaceName(fav.name)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextPrimary,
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassInteractive(lineToggleInt) { isLineListExpanded = !isLineListExpanded }
                            .background(GlassRowFill, RoundedCornerShape(14.dp))
                            .border(
                                1.dp,
                                if (selectedLine.isNotEmpty()) primaryAccent.copy(alpha = 0.45f) else GlassRowBorder,
                                RoundedCornerShape(14.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("editor_line_selector"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.vehicleForLine(selectedLine),
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Linea GTT", "GTT Line"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                            )
                            Text(
                                text = if (selectedLine.isNotEmpty()) {
                                    tr("Linea $selectedLine", "Line $selectedLine")
                                } else {
                                    tr("Tocca per cercare o scegliere una linea", "Tap to search or choose a line")
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                            )
                        }
                        Text(
                            text = if (isLineListExpanded) tr("Chiudi", "Close") else tr("Cambia", "Change"),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondaryAccent,
                        )
                    }

                    AnimatedVisibility(visible = isLineListExpanded) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            GlassSearchField(
                                value = lineSearchQuery,
                                onValueChange = { lineSearchQuery = it },
                                placeholder = tr("Cerca linea (es. 12, 55, 4…)", "Search line (e.g. 12, 55, 4…)"),
                                cursorColor = secondaryAccent,
                                testTag = "editor_line_search",
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            when {
                                isMetroQuery -> {
                                    // Explicit warning card when user searches for Metro / M1
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(AccentOrange.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                            .border(1.dp, AccentOrange.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                            .padding(12.dp)
                                            .testTag("editor_metro_not_tracked_warning"),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = ToBusIcons.WarningAmber,
                                            contentDescription = null,
                                            tint = AccentOrange,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr(
                                                    "Linea Metro non supportata",
                                                    "Metro line not supported",
                                                ),
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = AccentOrange,
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = tr(
                                                    "La linea Metro non è tracciata in tempo reale da GTT con GPS, quindi questa funzione non può funzionare.",
                                                    "The Metro line is not tracked in real time via GPS by GTT, so this feature cannot work.",
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextPrimary,
                                            )
                                        }
                                    }
                                }

                                trimmedLineQuery.isEmpty() -> {
                                    // Show ONLY favorite lines underneath the search box (no full grid of all lines)
                                    if (nonMetroFavoriteLines.isNotEmpty()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(bottom = 8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = primaryAccent,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = tr("Linee preferite", "Favorite lines"),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = primaryAccent,
                                            )
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            nonMetroFavoriteLines.forEach { lineCode ->
                                                LineSelectChip(
                                                    lineCode = lineCode,
                                                    isChosen = selectedLine.equals(lineCode, ignoreCase = true),
                                                    isFavorite = true,
                                                    primaryAccent = primaryAccent,
                                                    onPrimaryAccent = onPrimaryAccent,
                                                    onClick = {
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
                                        }
                                    } else {
                                        Text(
                                            text = tr(
                                                "Digita il numero della linea nel campo di ricerca qui sopra (oppure aggiungi le tue linee abituali ai preferiti ★).",
                                                "Type the line number in the search box above (or add your usual lines to favorites ★).",
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSubtitle,
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        )
                                    }
                                }

                                isLoadingLines && searchedLines.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            color = primaryAccent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }

                                searchedLines.isEmpty() -> {
                                    Text(
                                        text = tr(
                                            "Nessuna linea trovata per \"$trimmedLineQuery\".",
                                            "No line found for \"$trimmedLineQuery\".",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    )
                                }

                                else -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        searchedLines.forEach { lineCode ->
                                            val isFav = nonMetroFavoriteLines.any { it.equals(lineCode, ignoreCase = true) }
                                            LineSelectChip(
                                                lineCode = lineCode,
                                                isChosen = selectedLine.equals(lineCode, ignoreCase = true),
                                                isFavorite = isFav,
                                                primaryAccent = primaryAccent,
                                                onPrimaryAccent = onPrimaryAccent,
                                                onClick = {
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
                                    }
                                }
                            }
                        }
                    }

                    // Direction & Stop selector (shown once a line is chosen)
                    AnimatedVisibility(visible = selectedLine.isNotEmpty()) {
                        Column(modifier = Modifier.padding(top = 14.dp)) {
                            if (isLoadingPatterns && directionOptions.isEmpty()) {
                                Row(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        color = secondaryAccent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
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
                                        val dirInt = remember { MutableInteractionSource() }
                                        val terminusLabel = shortTurinPlaceName(
                                            pat.terminusName()
                                                ?: pat.name.ifBlank { tr("Direzione ${dirId + 1}", "Direction ${dirId + 1}") },
                                        )
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp)
                                                .glassInteractive(dirInt) {
                                                    if (selectedDirectionId != dirId) {
                                                        selectedDirectionId = dirId
                                                        selectedTerminus = pat.terminusName()
                                                        selectedStop = null
                                                    }
                                                }
                                                .testTag("editor_direction_$dirId"),
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isChosen) secondaryAccent.copy(alpha = 0.22f) else GlassRowFill,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChosen) secondaryAccent.copy(alpha = 0.65f) else GlassRowBorder,
                                            ),
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = "→ $terminusLabel",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                                    ),
                                                    color = if (isChosen) TextPrimary else TextSubtitle,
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
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(primaryAccent.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                            .border(1.dp, primaryAccent.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Place,
                                            contentDescription = null,
                                            tint = primaryAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = formatTurinLabel(chosen.name),
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "#${chosen.displayCode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = primaryAccent,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = primaryAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                GlassSearchField(
                                    value = stopSearchQuery,
                                    onValueChange = { stopSearchQuery = it },
                                    placeholder = tr("Filtra fermate (nome o codice…)", "Filter stops (name or code…)"),
                                    cursorColor = secondaryAccent,
                                    testTag = "editor_stop_search",
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                // Compact bounded list of stops along this direction
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 200.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    filteredStops.forEach { st ->
                                        val isChosen = selectedStop?.stopId.equals(st.stopId, ignoreCase = true)
                                        val stInt = remember { MutableInteractionSource() }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .glassInteractive(stInt) {
                                                    selectedStop = st
                                                    selectedTerminus = directionOptions
                                                        .firstOrNull { it.first == selectedDirectionId }
                                                        ?.second?.terminusName()
                                                    validationError = null
                                                }
                                                .background(
                                                    if (isChosen) GlassRowActiveFill else GlassRowFill,
                                                    RoundedCornerShape(12.dp),
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isChosen) GlassRowActiveBorder else GlassRowBorder,
                                                    RoundedCornerShape(12.dp),
                                                )
                                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                                .testTag("editor_stop_row_${st.stopCode}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = formatTurinLabel(st.name),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "#${st.displayCode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isChosen) primaryAccent else TextSubtitle,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ═════════════════════════════════════════════════════════════════
                // BLOCCO 2: GIORNI E FASCE ORARIE
                // ═════════════════════════════════════════════════════════════════
                GlassBand(contentPadding = 16.dp) {
                    SectionStepHeader(
                        stepNumber = "2",
                        title = tr("Giorni e fascia oraria", "Days & time window"),
                        accent = secondaryAccent,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // Animated circular weekday chips (L M M G V S D)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StopArrivalAlertRule.ALL_ISO_DAYS.forEach { isoDay ->
                            val isActive = isoDay in selectedDays
                            val scale by animateFloatAsState(
                                targetValue = if (isActive) 1.04f else 0.96f,
                                animationSpec = glassSpring(),
                                label = "day_chip_scale",
                            )
                            val fill by animateColorAsState(
                                targetValue = if (isActive) secondaryAccent.copy(alpha = 0.28f) else GlassRowFill,
                                animationSpec = tween(180),
                                label = "day_chip_fill",
                            )
                            val border by animateColorAsState(
                                targetValue = if (isActive) secondaryAccent else GlassRowBorder,
                                animationSpec = tween(180),
                                label = "day_chip_border",
                            )
                            val dayInt = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                    .glassInteractive(dayInt) {
                                        selectedDays = if (isActive) {
                                            selectedDays - isoDay
                                        } else {
                                            if (usePerDayWindows && isoDay !in perDayWindows) {
                                                perDayWindows[isoDay] = defaultWindow
                                            }
                                            selectedDays + isoDay
                                        }
                                        validationError = null
                                    }
                                    .background(fill, CircleShape)
                                    .border(1.2.dp, border, CircleShape)
                                    .testTag("editor_day_$isoDay"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = StopArrivalAlertRule.isoDayInitial(isoDay),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (isActive) TextPrimary else TextSubtitle,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Quick weekday presets
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickPillChip(
                            label = tr("Lun – Ven", "Mon – Fri"),
                            selected = selectedDays == setOf(1, 2, 3, 4, 5),
                            accentColor = secondaryAccent,
                            onClick = { selectedDays = setOf(1, 2, 3, 4, 5) },
                            testTag = "editor_days_weekdays",
                        )
                        QuickPillChip(
                            label = tr("Tutti i giorni", "Every day"),
                            selected = selectedDays.size == 7,
                            accentColor = secondaryAccent,
                            onClick = { selectedDays = setOf(1, 2, 3, 4, 5, 6, 7) },
                            testTag = "editor_days_all",
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Default (quick single) time range pills
                    if (!usePerDayWindows) {
                        TimeWindowRangeRow(
                            window = defaultWindow,
                            accentColor = primaryAccent,
                            onPickStart = {
                                activePicker = ActiveTimePickerRequest(
                                    title = tr("Inizio fascia", "Window start"),
                                    initialMinute = defaultWindow.startMinuteOfDay,
                                ) { newStart ->
                                    val dur = defaultWindow.durationMinutes().coerceAtLeast(15)
                                    val nextEnd = (newStart + dur).coerceAtMost(1439)
                                    defaultWindow = TimeWindow(newStart, nextEnd.coerceAtLeast(newStart + 5))
                                }
                            },
                            onPickEnd = {
                                activePicker = ActiveTimePickerRequest(
                                    title = tr("Fine fascia", "Window end"),
                                    initialMinute = defaultWindow.endMinuteOfDay,
                                ) { newEnd ->
                                    defaultWindow = defaultWindow.copy(endMinuteOfDay = newEnd)
                                }
                            },
                            tagPrefix = "editor_default_time",
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // Quick duration presets (15m / 20m / 30m)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 20, 30).forEach { durMin ->
                                QuickPillChip(
                                    label = "$durMin min",
                                    selected = defaultWindow.durationMinutes() == durMin,
                                    accentColor = secondaryAccent,
                                    onClick = {
                                        val end = (defaultWindow.startMinuteOfDay + durMin).coerceAtMost(1439)
                                        defaultWindow = defaultWindow.copy(endMinuteOfDay = end)
                                    },
                                    testTag = "editor_duration_$durMin",
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Optional toggle: "Orari diversi per giorno"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GlassRowFill, RoundedCornerShape(14.dp))
                            .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Orari diversi per giorno", "Different hours per day"),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = tr(
                                    "Imposta una fascia dedicata per ciascun giorno selezionato",
                                    "Set a custom time range for each selected weekday",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSubtitle,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        LiquidGlassSwitch(
                            checked = usePerDayWindows,
                            onCheckedChange = { enabled ->
                                usePerDayWindows = enabled
                                if (enabled) {
                                    selectedDays.forEach { d ->
                                        if (d !in perDayWindows) perDayWindows[d] = defaultWindow
                                    }
                                }
                            },
                            accentColor = secondaryAccent,
                            modifier = Modifier.testTag("editor_per_day_switch"),
                        )
                    }

                    AnimatedVisibility(visible = usePerDayWindows && selectedDays.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            selectedDays.sorted().forEach { isoDay ->
                                val dayWin = perDayWindows[isoDay] ?: defaultWindow
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(GlassRowFill, RoundedCornerShape(14.dp))
                                        .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = StopArrivalAlertRule.isoDayFullLabel(isoDay),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = secondaryAccent,
                                    )
                                    TimeWindowRangeRow(
                                        window = dayWin,
                                        accentColor = primaryAccent,
                                        onPickStart = {
                                            activePicker = ActiveTimePickerRequest(
                                                title = "${StopArrivalAlertRule.isoDayFullLabel(isoDay)} · ${tr("Dalle", "From")}",
                                                initialMinute = dayWin.startMinuteOfDay,
                                            ) { newStart ->
                                                val dur = dayWin.durationMinutes().coerceAtLeast(15)
                                                val nextEnd = (newStart + dur).coerceAtMost(1439)
                                                perDayWindows[isoDay] = TimeWindow(newStart, nextEnd.coerceAtLeast(newStart + 5))
                                            }
                                        },
                                        onPickEnd = {
                                            activePicker = ActiveTimePickerRequest(
                                                title = "${StopArrivalAlertRule.isoDayFullLabel(isoDay)} · ${tr("Alle", "Until")}",
                                                initialMinute = dayWin.endMinuteOfDay,
                                            ) { newEnd ->
                                                perDayWindows[isoDay] = dayWin.copy(endMinuteOfDay = newEnd)
                                            }
                                        },
                                        tagPrefix = "editor_day_${isoDay}_time",
                                    )
                                }
                            }
                        }
                    }
                }

                // ═════════════════════════════════════════════════════════════════
                // BLOCCO 3: SOGLIA DI ANTICIPO E MODALITÀ NELLA FASCIA
                // ═════════════════════════════════════════════════════════════════
                GlassBand(contentPadding = 16.dp) {
                    SectionStepHeader(
                        stepNumber = "3",
                        title = tr("Anticipo e modalità avvisi", "Lead time & alert mode"),
                        accent = primaryAccent,
                    )
                    val isSelectedTram = isTurinTramLine(selectedLine)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isSelectedTram) {
                            tr(
                                "Avvia la Live Update quando il tram GPS è entro:",
                                "Start the Live Update when the live GPS tram is within:",
                            )
                        } else {
                            tr(
                                "Avvia la Live Update quando il pullman GPS è entro:",
                                "Start the Live Update when the live GPS bus is within:",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StopArrivalAlertRule.LEAD_MINUTE_OPTIONS.forEach { mins ->
                            val isSelected = leadMinutes == mins
                            val chipInt = remember { MutableInteractionSource() }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .glassInteractive(chipInt) { leadMinutes = mins }
                                    .testTag("editor_lead_$mins"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) primaryAccent else GlassRowFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) primaryAccent else GlassRowBorder,
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$mins min",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (isSelected) onPrimaryAccent else TextPrimary,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = if (isSelectedTram) {
                            tr(
                                "Quanti tram vuoi monitorare nella fascia oraria?",
                                "How many trams should be tracked in the time window?",
                            )
                        } else {
                            tr(
                                "Quanti pullman vuoi monitorare nella fascia oraria?",
                                "How many buses should be tracked in the time window?",
                            )
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Option A: First vehicle only (default)
                    WindowNotifyModeOptionCard(
                        title = if (isSelectedTram) {
                            tr("Solo il primo tram (chiudi fascia all'arrivo)", "First tram only (close window on arrival)")
                        } else {
                            tr("Solo il primo pullman (chiudi fascia all'arrivo)", "First bus only (close window on arrival)")
                        },
                        description = if (isSelectedTram) {
                            tr(
                                "Trova il primo tram nella fascia che rispetta l'anticipo, invia la notifica Live e, appena arriva alla fermata, chiude gli avvisi per il resto della fascia.",
                                "Finds the first tram in the window matching your lead time, sends its Live Update, and once it arrives at the stop, closes alerts for the rest of the window.",
                            )
                        } else {
                            tr(
                                "Trova il primo pullman nella fascia che rispetta l'anticipo, invia la notifica Live e, appena arriva alla fermata, chiude gli avvisi per il resto della fascia.",
                                "Finds the first bus in the window matching your lead time, sends its Live Update, and once it arrives at the stop, closes alerts for the rest of the window.",
                            )
                        },
                        selected = !notifyAllBusesInWindow,
                        accentColor = primaryAccent,
                        onAccentColor = onPrimaryAccent,
                        onClick = { notifyAllBusesInWindow = false },
                        testTag = "editor_mode_first_bus",
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Option B: All vehicles passing during the window
                    WindowNotifyModeOptionCard(
                        title = if (isSelectedTram) {
                            tr("Tutti i tram nella fascia oraria", "All trams in the time window")
                        } else {
                            tr("Tutti i pullman nella fascia oraria", "All buses in the time window")
                        },
                        description = if (isSelectedTram) {
                            tr(
                                "Traccia tutti i tram che rispettano le condizioni durante la fascia scelta: se ad esempio passano 4 tram in quella fascia, riceverai la notifica Live per tutti e 4 fino al termine dell'orario.",
                                "Tracks every tram matching your criteria during the chosen window: e.g. if 4 trams pass in that window, you receive a Live Update for all 4 until the window ends.",
                            )
                        } else {
                            tr(
                                "Traccia tutti i pullman che rispettano le condizioni durante la fascia scelta: se ad esempio passano 4 pullman in quella fascia, riceverai la notifica Live per tutti e 4 fino al termine dell'orario.",
                                "Tracks every bus matching your criteria during the chosen window: e.g. if 4 buses pass in that window, you receive a Live Update for all 4 until the window ends.",
                            )
                        },
                        selected = notifyAllBusesInWindow,
                        accentColor = primaryAccent,
                        onAccentColor = onPrimaryAccent,
                        onClick = { notifyAllBusesInWindow = true },
                        testTag = "editor_mode_all_buses",
                    )
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AccentRed,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            // Bottom sticky Save bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                val saveInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .glassInteractive(saveInt) {
                            if (GtfsRtProtobufParser.isNonLiveTrackedLine(selectedLine)) {
                                validationError = tr(
                                    "La linea Metro non è tracciata in tempo reale da GTT e non può essere usata per gli avvisi Live.",
                                    "The Metro line is not tracked in real time by GTT and cannot be used for Live alerts.",
                                )
                                return@glassInteractive
                            }
                            val chosenStop = selectedStop
                            if (selectedLine.isBlank() || chosenStop == null) {
                                validationError = tr(
                                    "Seleziona prima una linea e una fermata.",
                                    "Please select a line and a stop first.",
                                )
                                return@glassInteractive
                            }
                            if (selectedDays.isEmpty()) {
                                validationError = tr(
                                    "Seleziona almeno un giorno della settimana.",
                                    "Select at least one day of the week.",
                                )
                                return@glassInteractive
                            }
                            if (!usePerDayWindows && !defaultWindow.isValid()) {
                                validationError = tr(
                                    "L'orario di fine deve essere almeno 5 minuti dopo l'inizio.",
                                    "End time must be at least 5 minutes after start time.",
                                )
                                return@glassInteractive
                            }
                            if (usePerDayWindows) {
                                val invalidDay = selectedDays.sorted().firstOrNull { d ->
                                    !(perDayWindows[d] ?: defaultWindow).isValid()
                                }
                                if (invalidDay != null) {
                                    validationError = tr(
                                        "Controlla la fascia di ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)} (minimo 5 minuti).",
                                        "Check ${StopArrivalAlertRule.isoDayFullLabel(invalidDay)}'s window (at least 5 minutes).",
                                    )
                                    return@glassInteractive
                                }
                            }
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
                ) {
                    Box(contentAlignment = Alignment.Center) {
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

@Composable
private fun LineSelectChip(
    lineCode: String,
    isChosen: Boolean,
    isFavorite: Boolean,
    primaryAccent: Color,
    onPrimaryAccent: Color,
    onClick: () -> Unit,
) {
    val chipInt = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .height(40.dp)
            .glassInteractive(chipInt, onClick = onClick)
            .testTag("editor_line_chip_$lineCode"),
        shape = RoundedCornerShape(12.dp),
        color = when {
            isChosen -> primaryAccent
            isFavorite -> primaryAccent.copy(alpha = 0.14f)
            else -> GlassRowFill
        },
        border = BorderStroke(
            1.dp,
            when {
                isChosen -> primaryAccent
                isFavorite -> primaryAccent.copy(alpha = 0.48f)
                else -> GlassRowBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isFavorite) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (isChosen) onPrimaryAccent else primaryAccent,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = lineCode,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = if (isChosen) onPrimaryAccent else TextPrimary,
            )
        }
    }
}

@Composable
private fun WindowNotifyModeOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val cardInt = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassInteractive(cardInt, onClick = onClick)
            .background(
                if (selected) accentColor.copy(alpha = 0.14f) else GlassRowFill,
                RoundedCornerShape(14.dp),
            )
            .border(
                1.2.dp,
                if (selected) accentColor.copy(alpha = 0.68f) else GlassRowBorder,
                RoundedCornerShape(14.dp),
            )
            .padding(12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .background(
                    if (selected) accentColor else GlassPillFill,
                    CircleShape,
                )
                .border(
                    1.dp,
                    if (selected) accentColor else GlassPillBorder,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = onAccentColor,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                ),
                color = if (selected) TextPrimary else TextSubtitle,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
    }
}

@Composable
private fun SectionStepHeader(
    stepNumber: String,
    title: String,
    accent: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(accent.copy(alpha = 0.20f), CircleShape)
                .border(1.dp, accent.copy(alpha = 0.60f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stepNumber,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = TextPrimary,
        )
    }
}

@Composable
private fun TimeWindowRangeRow(
    window: TimeWindow,
    accentColor: Color,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit,
    tagPrefix: String,
) {
    val startInt = remember { MutableInteractionSource() }
    val endInt = remember { MutableInteractionSource() }
    val isValid = window.isValid()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .glassInteractive(startInt, onClick = onPickStart)
                .testTag("${tagPrefix}_start"),
            shape = RoundedCornerShape(14.dp),
            color = GlassPillFill,
            border = BorderStroke(1.dp, GlassPillBorder),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Dalle", "From"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                )
                Text(
                    text = window.formatStart(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor,
                )
            }
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
                .glassInteractive(endInt, onClick = onPickEnd)
                .testTag("${tagPrefix}_end"),
            shape = RoundedCornerShape(14.dp),
            color = GlassPillFill,
            border = BorderStroke(1.dp, if (isValid) GlassPillBorder else AccentRed.copy(alpha = 0.7f)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = tr("Alle", "Until"),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSubtitle,
                )
                Text(
                    text = window.formatEnd(),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isValid) accentColor else AccentRed,
                )
            }
        }
    }
}

@Composable
private fun QuickPillChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val chipInt = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier
            .height(34.dp)
            .glassInteractive(chipInt, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accentColor.copy(alpha = 0.22f) else GlassRowFill,
        border = BorderStroke(1.dp, if (selected) accentColor.copy(alpha = 0.60f) else GlassRowBorder),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) TextPrimary else TextSubtitle,
            )
        }
    }
}

@Composable
private fun GlassSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    cursorColor: Color,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(GlassRowFill, RoundedCornerShape(12.dp))
            .border(1.dp, GlassBandBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = TextSubtitle,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                cursorBrush = SolidColor(cursorColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
            )
        }
        if (value.isNotEmpty()) {
            val clearInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .glassInteractive(clearInt) { onValueChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = tr("Pulisci", "Clear"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
