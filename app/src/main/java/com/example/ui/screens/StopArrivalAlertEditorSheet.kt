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
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.ui.glass.AmbientGlowBackground
import com.example.ui.glass.GlassBand
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.LiquidGlassSwitch
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AccentRed
import com.example.ui.theme.DarkInkOnAccent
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
import java.util.UUID

private data class ActiveTimePickerRequest(
    val title: String,
    val initialMinute: Int,
    val onApply: (Int) -> Unit,
)

/**
 * Clean 3-block guided editor for creating or editing a [StopArrivalAlertRule]:
 * 1. Line + Direction + Stop (with 1-tap Favorite Stops shortcut)
 * 2. Weekdays + Time Window (Quick single window + optional "Orari diversi per giorno")
 * 3. Lead Time (5 / 8 / 10 / 15 min, strictly Live GPS)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StopArrivalAlertEditorSheet(
    initialRule: StopArrivalAlertRule?,
    allLines: List<LineSummary>,
    favoriteStops: List<FavoriteStop>,
    isLoadingLines: Boolean,
    onLoadRoutePatternsForLine: suspend (String) -> List<RoutePattern>,
    onSave: (StopArrivalAlertRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedLine by remember(initialRule) { mutableStateOf(initialRule?.lineCode.orEmpty()) }
    var selectedDirectionId by remember(initialRule) { mutableIntStateOf(initialRule?.directionId ?: 0) }
    var selectedStop by remember(initialRule) {
        mutableStateOf(
            initialRule?.let {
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

    var activePicker by remember { mutableStateOf<ActiveTimePickerRequest?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedLine) {
        if (selectedLine.isBlank()) {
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

    val filteredLines = remember(allLines, lineSearchQuery) {
        val q = lineSearchQuery.trim()
        val nonMetro = allLines.filterNot { it.lineCode.equals("M1", ignoreCase = true) }
        if (q.isEmpty()) {
            nonMetro.take(36)
        } else {
            nonMetro.filter { it.lineCode.contains(q, ignoreCase = true) }.take(36)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientGlowBackground(accentColor = AccentCyan)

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
                        text = tr("Solo mezzi tracciati Live GPS", "Live GPS buses only"),
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentCyan,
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
                        accent = AccentGold,
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    // 1-tap shortcut from Favorite Stops (★)
                    if (favoriteStops.isNotEmpty()) {
                        Text(
                            text = tr("Scorciatoia Fermate Preferite ★", "Favorite Stops shortcut ★"),
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentGold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            favoriteStops.forEach { fav ->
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
                                    color = if (isChosen) AccentGold.copy(alpha = 0.24f) else GlassRowFill,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isChosen) AccentGold.copy(alpha = 0.70f) else GlassRowBorder,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = AccentGold,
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
                                if (selectedLine.isNotEmpty()) AccentGold.copy(alpha = 0.45f) else GlassRowBorder,
                                RoundedCornerShape(14.dp),
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("editor_line_selector"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.DirectionsBus,
                            contentDescription = null,
                            tint = AccentGold,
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
                                    tr("Tocca per scegliere una linea", "Tap to choose a line")
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary,
                            )
                        }
                        Text(
                            text = if (isLineListExpanded) tr("Chiudi", "Close") else tr("Cambia", "Change"),
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan,
                        )
                    }

                    AnimatedVisibility(visible = isLineListExpanded) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            GlassSearchField(
                                value = lineSearchQuery,
                                onValueChange = { lineSearchQuery = it },
                                placeholder = tr("Cerca linea (es. 12, 55, 4…)", "Search line (e.g. 12, 55, 4…)"),
                                testTag = "editor_line_search",
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            if (isLoadingLines && filteredLines.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = AccentGold,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    filteredLines.forEach { summary ->
                                        val isChosen = selectedLine.equals(summary.lineCode, ignoreCase = true)
                                        val chipInt = remember { MutableInteractionSource() }
                                        Surface(
                                            modifier = Modifier
                                                .height(40.dp)
                                                .glassInteractive(chipInt) {
                                                    if (!selectedLine.equals(summary.lineCode, ignoreCase = true)) {
                                                        selectedLine = summary.lineCode
                                                        selectedStop = null
                                                        selectedTerminus = null
                                                        stopSearchQuery = ""
                                                    }
                                                    isLineListExpanded = false
                                                    validationError = null
                                                }
                                                .testTag("editor_line_chip_${summary.lineCode}"),
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isChosen) AccentGold else GlassRowFill,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChosen) AccentGold else GlassRowBorder,
                                            ),
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = summary.lineCode,
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                    ),
                                                    color = if (isChosen) DarkInkOnAccent else TextPrimary,
                                                )
                                            }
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
                                        color = AccentCyan,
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
                                            color = if (isChosen) AccentCyan.copy(alpha = 0.22f) else GlassRowFill,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isChosen) AccentCyan.copy(alpha = 0.65f) else GlassRowBorder,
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
                                            .background(AccentGold.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                            .border(1.dp, AccentGold.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Place,
                                            contentDescription = null,
                                            tint = AccentGold,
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
                                                color = AccentGold,
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = AccentGold,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                }

                                GlassSearchField(
                                    value = stopSearchQuery,
                                    onValueChange = { stopSearchQuery = it },
                                    placeholder = tr("Filtra fermate (nome o codice…)", "Filter stops (name or code…)"),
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
                                                color = if (isChosen) AccentGold else TextSubtitle,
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
                        accent = AccentCyan,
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
                                targetValue = if (isActive) AccentCyan.copy(alpha = 0.28f) else GlassRowFill,
                                animationSpec = tween(180),
                                label = "day_chip_fill",
                            )
                            val border by animateColorAsState(
                                targetValue = if (isActive) AccentCyan else GlassRowBorder,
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
                            onClick = { selectedDays = setOf(1, 2, 3, 4, 5) },
                            testTag = "editor_days_weekdays",
                        )
                        QuickPillChip(
                            label = tr("Tutti i giorni", "Every day"),
                            selected = selectedDays.size == 7,
                            onClick = { selectedDays = setOf(1, 2, 3, 4, 5, 6, 7) },
                            testTag = "editor_days_all",
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Default (quick single) time range pills
                    if (!usePerDayWindows) {
                        TimeWindowRangeRow(
                            window = defaultWindow,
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
                                    label = "${durMin} min",
                                    selected = defaultWindow.durationMinutes() == durMin,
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
                            accentColor = AccentCyan,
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
                                        color = AccentCyan,
                                    )
                                    TimeWindowRangeRow(
                                        window = dayWin,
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
                // BLOCCO 3: SOGLIA DI ANTICIPO
                // ═════════════════════════════════════════════════════════════════
                GlassBand(contentPadding = 16.dp) {
                    SectionStepHeader(
                        stepNumber = "3",
                        title = tr("Anticipo avviso", "Alert lead time"),
                        accent = AccentGold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = tr(
                            "Avvia la Live Update quando il pullman GPS è entro:",
                            "Start the Live Update when the live GPS bus is within:",
                        ),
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
                                color = if (isSelected) AccentGold else GlassRowFill,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) AccentGold else GlassRowBorder,
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "$mins min",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (isSelected) DarkInkOnAccent else TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = tr(
                            "Avviso solo per autobus realmente tracciati via GPS. Al passaggio del bus la fascia di oggi si chiude automaticamente.",
                            "Only live GPS-tracked buses trigger alerts. Today's window closes automatically upon arrival.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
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
                            )
                            onSave(rule)
                        }
                        .testTag("editor_save_rule_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = AccentGold,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tr("Salva avviso", "Save alert"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = DarkInkOnAccent,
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
                    color = AccentGold,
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
                    color = if (isValid) AccentGold else AccentRed,
                )
            }
        }
    }
}

@Composable
private fun QuickPillChip(
    label: String,
    selected: Boolean,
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
        color = if (selected) AccentCyan.copy(alpha = 0.22f) else GlassRowFill,
        border = BorderStroke(1.dp, if (selected) AccentCyan.copy(alpha = 0.60f) else GlassRowBorder),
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
                cursorBrush = SolidColor(AccentCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag),
            )
        }
    }
}
