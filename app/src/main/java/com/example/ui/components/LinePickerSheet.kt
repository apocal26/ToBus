package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import com.example.data.model.isTurinTramLine
import com.example.ui.icons.ToBusIcons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LineSummary
import com.example.data.model.StopSearchEntry
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.LightHapticKind
import com.example.ui.glass.glassInteractive
import com.example.ui.glass.glassSpring
import com.example.ui.glass.glassTactileSpring
import com.example.ui.glass.liquidGlassRimBrush
import com.example.ui.glass.performLightHaptic
import androidx.compose.ui.platform.LocalView
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowActiveBorder
import com.example.ui.theme.GlassRowActiveFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.GlassSliderBottom
import com.example.ui.theme.GlassSliderMid
import com.example.ui.theme.GlassSliderTop
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextHero
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.viewmodel.UserLocationState
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
// Fully opaque obsidian-slate sheet surface avoids cross-window / SurfaceFlinger alpha-blending overhead
// over the OpenGL MapView while keeping the crisp Liquid Glass top rim & frosted cards.
private val SheetOpaqueContainerColor = Color(0xFF0E111A)
private val SheetHeaderTopWash = Brush.verticalGradient(
    colors = listOf(Color(0x16FFFFFF), Color.Transparent),
)
private val SheetTopRimBrush = Brush.verticalGradient(
    colors = listOf(Color(0x38FFFFFF), Color(0x10FFFFFF), Color.Transparent),
)
private val PillShape = RoundedCornerShape(999.dp)
private val LineTileShape = RoundedCornerShape(14.dp)
private val StopRowShape = RoundedCornerShape(16.dp)
private val LineBadgeShape = RoundedCornerShape(8.dp)
private val RegularTileFill = Color(0xFF171C28)
private val RegularTileSelectedFill = Color(0xFF23293A)
private val InactiveTileFill = Color(0xFF121620)
private val RegularTileBorder = Color(0x22FFFFFF)
private val InactiveTileBorder = Color(0x16FFFFFF)
private val PickerSliderBrush = Brush.verticalGradient(
    colors = listOf(GlassSliderTop, GlassSliderMid, GlassSliderBottom),
)
private val PickerSliderRimBrush = liquidGlassRimBrush(
    topAlpha = 0.46f,
    midAlpha = 0.14f,
    bottomAlpha = 0.24f,
)

private enum class PickerTab {
    LINES,
    STOPS,
    ;

    val label: String
        get() = when (this) {
            LINES -> tr("Linee", "Lines")
            STOPS -> tr("Fermate", "Stops")
        }
}

@androidx.compose.runtime.Immutable
private data class LineRowItems(
    val key: String,
    val items: List<LineSummary>,
)

@androidx.compose.runtime.Immutable
private data class StopRowUiData(
    val entry: StopSearchEntry,
    val hasSelectedLine: Boolean,
    val visibleLines: List<String>,
    val overflowCount: Int,
    val distLabel: String?,
)

private fun buildSharedStarPath(boxSizePx: Float, outerR: Float): Path {
    val cx = boxSizePx * 0.5f
    val cy = boxSizePx * 0.5f
    val innerR = outerR * 0.44f
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angleRad = Math.toRadians(-90.0 + i * 36.0)
        val x = cx + (r * kotlin.math.cos(angleRad)).toFloat()
        val y = cy + (r * kotlin.math.sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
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
    stopSearchResults: List<StopSearchEntry>,
    isLoadingStopIndex: Boolean,
    isLoadingLines: Boolean = false,
    lineCatalogError: String? = null,
    userLocation: UserLocationState?,
    onSelectLine: (String) -> Unit,
    onToggleFavoriteLine: (String) -> Unit = {},
    onSearchStops: (String) -> Unit,
    onSelectStop: (StopSearchEntry) -> Unit,
    onRetryLoadLines: () -> Unit = {},
    onDismiss: () -> Unit,
    isInitialSetup: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var activeTab by remember { mutableStateOf(PickerTab.LINES) }
    var lineQuery by remember { mutableStateOf("") }
    var stopQuery by remember { mutableStateOf("") }
    var showInactiveLines by remember { mutableStateOf(false) }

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

    LaunchedEffect(activeTab, stopQuery) {
        if (activeTab == PickerTab.STOPS) {
            onSearchStops(stopQuery)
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
    val activeRegularLines = remember(regularLines) {
        regularLines.filter {
            it.activeVehicleCount > 0 || GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode)
        }
    }
    val inactiveRegularLines = remember(regularLines) {
        regularLines.filter {
            it.activeVehicleCount == 0 && !GtfsRtProtobufParser.isNonLiveTrackedLine(it.lineCode)
        }
    }
    // When live telemetry is active, keep 0-vehicle lines cleanly tucked in a dedicated bottom
    // section (while keeping METRO always visible among active lines); when offline/catalog-only
    // (0 live-tracked lines total), display the catalog directly.
    val hasActiveAny = activeRegularLines.any { it.activeVehicleCount > 0 } ||
        favoriteSummaries.any { it.activeVehicleCount > 0 }
    val primaryRegularLines = if (hasActiveAny) activeRegularLines else regularLines
    val bottomInactiveLines = if (hasActiveAny) inactiveRegularLines else emptyList()
    val isInactiveExpanded = showInactiveLines || cleanedLineQuery.isNotEmpty()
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

    val latestOnSelectLine by rememberUpdatedState(onSelectLine)
    val latestOnToggleFavoriteLine by rememberUpdatedState(onToggleFavoriteLine)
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

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // Clickable scrim behind sheet (absorbs map touches; non-dismissible during initial line choice)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xA6000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = !isInitialSetup,
                    onClick = latestOnDismiss,
                ),
        )

        // Opaque dark-glass sheet body — NO outer .clip(SheetTopShape) so the GPU never
        // evaluates a rounded-rect path clip over the scrolling list every frame.
        Column(
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = 28.dp)
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .graphicsLayer { translationY = headerDragOffsetY.value }
                .background(SheetOpaqueContainerColor, SheetTopShape)
                .border(width = 1.dp, brush = SheetTopRimBrush, shape = SheetTopShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Dedicated top grab handle & header — ONLY this strip handles swipe-to-dismiss.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SheetHeaderTopWash, SheetTopShape)
                    .then(
                        if (!isInitialSetup) {
                            Modifier.pointerInput(dismissThresholdPx) {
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
                                                headerDragOffsetY.animateTo(0f, animationSpec = glassSpring())
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        sheetScope.launch {
                                            headerDragOffsetY.animateTo(0f, animationSpec = glassSpring())
                                        }
                                    },
                                )
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                if (!isInitialSetup) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 10.dp)
                            .width(40.dp)
                            .height(4.dp)
                            .background(Color(0x45FFFFFF), CircleShape),
                    )
                } else {
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isInitialSetup && activeTab == PickerTab.LINES -> tr("Scegli la tua linea", "Choose your line")
                                activeTab == PickerTab.LINES -> tr("Linea GTT", "GTT Line")
                                else -> tr("Cerca Fermata", "Search Stop")
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextHero,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (activeTab == PickerTab.LINES) {
                                when {
                                    isInitialSetup && activeNowCount > 0 ->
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
                                    activeNowCount > 0 ->
                                        tr("$activeNowCount linee attive ora su Torino", "$activeNowCount active lines in Turin now")
                                    stableActiveLines.isNotEmpty() ->
                                        tr("${stableActiveLines.size} linee GTT disponibili · tocca o cerca", "${stableActiveLines.size} GTT lines available · tap or search")
                                    else ->
                                        tr("Cerca o inserisci il numero della linea", "Search or enter the line number")
                                }
                            } else {
                                if (stopQuery.isBlank() && userLocation != null) {
                                    tr("Paline più vicine con linee e direzione", "Nearest stops with lines and direction")
                                } else if (stopQuery.isBlank()) {
                                    tr("Scrivi nome, #palina o anche la linea (es. Porta Nuova 4)", "Type stop name, #code or line (e.g. Porta Nuova 4)")
                                } else {
                                    tr("Ogni risultato mostra #palina, direzione e linee", "Each result shows #code, direction and lines")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSubtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!isInitialSetup) {
                        GlassCircleIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            onClick = latestOnDismiss,
                            modifier = Modifier.testTag("close_line_picker_button"),
                        )
                    }
                }
            }

            // Segmented switcher & search input
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                PickerSegmentedToggle(
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("picker_mode_segmented_toggle"),
                )

                Spacer(modifier = Modifier.height(12.dp))

                val primaryAccent = ToBusThemeTokens.primaryAccent
                val secondaryAccent = ToBusThemeTokens.secondaryAccent
                val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
                if (activeTab == PickerTab.LINES) {
                    OutlinedTextField(
                        value = lineQuery,
                        onValueChange = { if (it.length <= 10) lineQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("line_search_input"),
                        placeholder = {
                            Text(
                                text = tr("Cerca linea (es. 4, 15, 55, 68, SF2…)", "Search line (e.g. 4, 15, 55, 68, SF2…)"),
                                color = TextTertiary,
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
                        shape = PillShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RegularTileFill,
                            unfocusedContainerColor = RegularTileFill,
                            focusedBorderColor = primaryAccent.copy(alpha = 0.72f),
                            unfocusedBorderColor = GlassPillBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextBody,
                            cursorColor = primaryAccent,
                        ),
                    )

                    if (cleanedLineQuery.isNotEmpty() && !exactMatchExists) {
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
                } else {
                    OutlinedTextField(
                        value = stopQuery,
                        onValueChange = { if (it.length <= 42) stopQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stop_search_input"),
                        placeholder = {
                            Text(
                                text = tr("Es. Porta Nuova 12, #317, Politecnico…", "E.g. Porta Nuova 12, #317, Politecnico…"),
                                color = TextTertiary,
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
                        shape = PillShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = RegularTileFill,
                            unfocusedContainerColor = RegularTileFill,
                            focusedBorderColor = secondaryAccent.copy(alpha = 0.72f),
                            unfocusedBorderColor = GlassPillBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextBody,
                            cursorColor = secondaryAccent,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Scrollable content owns 100% of remaining vertical space with zero gesture wrappers.
            if (activeTab == PickerTab.LINES) {
                if (favoriteSummaries.isEmpty() && regularLines.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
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
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = ToBusThemeTokens.primaryAccent,
                                        )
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
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .glassInteractive(retryInteraction) {
                                                latestOnRetryLoadLines()
                                            }
                                            .background(RegularTileSelectedFill, PillShape)
                                            .border(1.dp, primaryAccent.copy(alpha = 0.65f), PillShape)
                                            .padding(horizontal = 20.dp, vertical = 12.dp)
                                            .testTag("retry_load_lines_button"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = null,
                                            tint = primaryAccent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = tr("Riprova", "Retry"),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = primaryAccent,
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        val columnCount = remember(maxWidth) {
                            ((maxWidth - 40.dp + 10.dp) / 104.dp).toInt().coerceIn(3, 5)
                        }
                        val favoriteRows = remember(favoriteSummaries, columnCount) {
                            favoriteSummaries.chunked(columnCount).map { row ->
                                LineRowItems(key = "fav_row_${row.first().lineCode}", items = row)
                            }
                        }
                        val regularRows = remember(primaryRegularLines, columnCount) {
                            primaryRegularLines.chunked(columnCount).map { row ->
                                LineRowItems(key = "reg_row_${row.first().lineCode}", items = row)
                            }
                        }
                        val inactiveRows = remember(bottomInactiveLines, columnCount, isInactiveExpanded) {
                            if (!isInactiveExpanded) {
                                emptyList()
                            } else {
                                bottomInactiveLines.chunked(columnCount).map { row ->
                                    LineRowItems(key = "inact_row_${row.first().lineCode}", items = row)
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
                        val toggleFavoriteStable = remember(view, favoriteSet) {
                            { code: String ->
                                val wasFav = favoriteSet.contains(code.uppercase())
                                performLightHaptic(
                                    view,
                                    if (!wasFav) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                                )
                                latestOnToggleFavoriteLine(code)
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
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 20.dp),
                        ) {
                            if (favoriteRows.isNotEmpty()) {
                                item(
                                    key = "header_favorites",
                                    contentType = "section_header",
                                ) {
                                    LineSectionHeader(
                                        title = tr("Linee preferite", "Favorite lines"),
                                        count = favoriteSummaries.size,
                                        isFavoriteHeader = true,
                                        modifier = Modifier.testTag("favorite_lines_section_header"),
                                    )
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
                                        starPath = sharedStarPath,
                                        starOutlineStroke = sharedStarOutlineStroke,
                                        onSelectLine = selectAndDismiss,
                                        onToggleFavorite = toggleFavoriteStable,
                                    )
                                }
                                if (regularRows.isNotEmpty()) {
                                    item(
                                        key = "header_all_lines",
                                        contentType = "section_header",
                                    ) {
                                        LineSectionHeader(
                                            title = if (hasActiveAny) tr("Tutte le linee attive", "All active lines") else tr("Tutte le linee", "All lines"),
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
                                    starPath = sharedStarPath,
                                    starOutlineStroke = sharedStarOutlineStroke,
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
                when {
                    isLoadingStopIndex && stopSearchResults.isEmpty() -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ToBusThemeTokens.secondaryAccent,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = tr("Indicizzazione fermate GTT…", "Indexing GTT stops…"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSubtitle,
                            )
                        }
                    }

                    stopSearchResults.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (stopQuery.isBlank()) {
                                    tr("Digita il nome o il numero di una palina", "Type a stop name or number")
                                } else {
                                    tr("Nessuna fermata trovata per \"${stopQuery.trim()}\"", "No stop found for \"${stopQuery.trim()}\"")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSubtitle,
                            )
                        }
                    }

                    else -> {
                        val userLat = userLocation?.lat
                        val userLon = userLocation?.lon
                        val preparedStopRows = remember(stopSearchResults, selectedLine, userLat, userLon) {
                            val selectedUpper = selectedLine.trim().uppercase()
                            stopSearchResults.map { entry ->
                                val hasSelected = selectedUpper.isNotEmpty() && entry.searchLinesUpper.contains(selectedUpper)
                                val visibleLines = if (entry.lines.isEmpty()) {
                                    emptyList()
                                } else if (!hasSelected) {
                                    if (entry.lines.size <= 8) entry.lines else entry.lines.subList(0, 8)
                                } else {
                                    val ordered = ArrayList<String>(minOf(8, entry.lines.size))
                                    for (code in entry.lines) {
                                        if (code.equals(selectedUpper, ignoreCase = true)) {
                                            ordered.add(code)
                                            break
                                        }
                                    }
                                    for (code in entry.lines) {
                                        if (ordered.size >= 8) break
                                        if (!code.equals(selectedUpper, ignoreCase = true)) {
                                            ordered.add(code)
                                        }
                                    }
                                    ordered
                                }
                                val distLabel = if (userLat != null && userLon != null) {
                                    val m = GttFleetAnalyzer.haversineMeters(userLat, userLon, entry.lat, entry.lon).roundToInt()
                                    if (m < 1000) "$m m" else "${(m / 100) / 10.0} km".replace('.', ',')
                                } else {
                                    null
                                }
                                StopRowUiData(
                                    entry = entry,
                                    hasSelectedLine = hasSelected,
                                    visibleLines = visibleLines,
                                    overflowCount = (entry.lines.size - visibleLines.size).coerceAtLeast(0),
                                    distLabel = distLabel,
                                )
                            }
                        }
                        val selectStopAndDismiss = remember(view) {
                            { entry: StopSearchEntry ->
                                performLightHaptic(view, LightHapticKind.SWITCH_STOP)
                                latestOnSelectStop(entry)
                                latestOnDismiss()
                            }
                        }
                        LazyColumn(
                            state = stopListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("stop_search_results_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 20.dp),
                        ) {
                            items(
                                items = preparedStopRows,
                                key = { it.entry.stopId },
                                contentType = { "stop_row" },
                            ) { rowData ->
                                GlassStopSearchRow(
                                    row = rowData,
                                    selectedLine = selectedLine,
                                    onSelect = selectStopAndDismiss,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerSegmentedToggle(
    selected: PickerTab,
    onSelect: (PickerTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = PickerTab.entries
    val selectedIdx = tabs.indexOf(selected).coerceAtLeast(0)
    Surface(
        modifier = modifier.height(48.dp),
        shape = PillShape,
        color = RegularTileFill,
        border = BorderStroke(1.dp, RegularTileBorder),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val slotW = maxWidth / tabs.size
            val indicatorX by animateDpAsState(
                targetValue = slotW * selectedIdx,
                animationSpec = glassSpring(),
                label = "picker_tab_slider_x",
            )
            Box(
                modifier = Modifier
                    .offset(x = indicatorX)
                    .width(slotW)
                    .fillMaxHeight()
                    .background(
                        brush = PickerSliderBrush,
                        shape = PillShape,
                    )
                    .border(
                        width = 1.dp,
                        brush = PickerSliderRimBrush,
                        shape = PillShape,
                    ),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEach { tab ->
                    val isSelected = tab == selected
                    val interaction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .glassInteractive(
                                interactionSource = interaction,
                                hapticKind = if (!isSelected) LightHapticKind.TAP_SOFT else null,
                            ) { onSelect(tab) }
                            .testTag("picker_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (tab == PickerTab.LINES) {
                                ToBusIcons.DirectionsBus
                            } else {
                                Icons.Rounded.Place
                            },
                            contentDescription = null,
                            tint = if (isSelected) {
                                if (tab == PickerTab.LINES) ToBusThemeTokens.primaryAccent else ToBusThemeTokens.secondaryAccent
                            } else {
                                TextSubtitle
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) TextPrimary else TextSubtitle,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassStopSearchRow(
    row: StopRowUiData,
    selectedLine: String,
    onSelect: (StopSearchEntry) -> Unit,
) {
    val entry = row.entry
    val hasSelectedLine = row.hasSelectedLine
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val fillColor = if (hasSelectedLine) RegularTileSelectedFill else RegularTileFill
    val borderColor = if (hasSelectedLine) primaryAccent.copy(alpha = 0.45f) else RegularTileBorder

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                val radius = 16.dp.toPx()
                val cr = CornerRadius(radius, radius)
                drawRoundRect(color = fillColor, cornerRadius = cr)
                drawRoundRect(color = borderColor, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = { onSelect(entry) },
            )
            .padding(horizontal = 13.dp, vertical = 10.dp)
            .testTag("stop_search_item_${entry.stopId}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = entry.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "#${entry.stopCode}",
                style = MaterialTheme.typography.labelSmall,
                color = TextBody,
                modifier = Modifier
                    .drawBehind {
                        val cr = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                        drawRoundRect(color = Color(0x22FFFFFF), cornerRadius = cr)
                        drawRoundRect(color = RegularTileBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
                    }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
            if (row.distLabel != null) {
                Text(
                    text = row.distLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryAccent,
                )
            }
        }

        if (entry.headsignSummary != null) {
            Text(
                text = "→ ${entry.headsignSummary}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (row.visibleLines.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (lineCode in row.visibleLines) {
                    val isActiveLine = lineCode.equals(selectedLine, ignoreCase = true)
                    val badgeFill = if (isActiveLine) primaryAccent else Color(0x1EFFFFFF)
                    val badgeBorder = if (isActiveLine) primaryAccent else RegularTileBorder
                    Text(
                        text = lineCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActiveLine) onPrimaryAccent else TextPrimary,
                        modifier = Modifier
                            .drawBehind {
                                val r = 8.dp.toPx()
                                val cr = CornerRadius(r, r)
                                drawRoundRect(color = badgeFill, cornerRadius = cr)
                                drawRoundRect(color = badgeBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
                            }
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
                if (row.overflowCount > 0) {
                    Text(
                        text = "+${row.overflowCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSubtitle,
                    )
                }
            }
        }
    }
}

@Composable
private fun LineSectionHeader(
    title: String,
    count: Int,
    isFavoriteHeader: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isFavoriteHeader) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = primaryAccent,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (isFavoriteHeader) primaryAccent else TextSubtitle,
        )
        Box(
            modifier = Modifier
                .background(if (isFavoriteHeader) primaryAccent.copy(alpha = 0.14f) else Color(0x18FFFFFF), PillShape)
                .border(
                    width = 0.8.dp,
                    color = if (isFavoriteHeader) primaryAccent.copy(alpha = 0.55f) else RegularTileBorder,
                    shape = PillShape,
                )
                .padding(horizontal = 7.dp, vertical = 1.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = if (isFavoriteHeader) primaryAccent else TextSubtitle,
            )
        }
    }
}

@Composable
private fun InactiveLinesSectionHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = glassTactileSpring(),
        label = "inactive_lines_chevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .drawBehind {
                val r = 14.dp.toPx()
                val cr = CornerRadius(r, r)
                drawRoundRect(color = InactiveTileFill, cornerRadius = cr)
                drawRoundRect(color = InactiveTileBorder, cornerRadius = cr, style = Stroke(width = 1.dp.toPx()))
            }
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = tr("Linee senza mezzi ora", "Lines with no vehicles now"),
            style = MaterialTheme.typography.labelLarge,
            color = TextSubtitle,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .background(Color(0x14FFFFFF), PillShape)
                .border(0.8.dp, InactiveTileBorder, PillShape)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )
        }
        Text(
            text = if (expanded) tr("Nascondi", "Hide") else tr("Mostra", "Show"),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary,
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (expanded) tr("Nascondi linee senza mezzi", "Hide inactive lines") else tr("Mostra linee senza mezzi", "Show inactive lines"),
            tint = TextSubtitle,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = chevronRotation },
        )
    }
}

@Composable
private fun LineTileRow(
    row: LineRowItems,
    columnCount: Int,
    selectedLine: String,
    isFavoriteRow: Boolean,
    isInactiveRow: Boolean,
    starPath: Path,
    starOutlineStroke: Stroke,
    onSelectLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val items = row.items
        for (idx in 0 until columnCount) {
            val item = items.getOrNull(idx)
            if (item != null) {
                val isSelected = item.lineCode.equals(selectedLine, ignoreCase = true)
                GlassLineTile(
                    summary = item,
                    isSelected = isSelected,
                    isFavorite = isFavoriteRow,
                    highlightedFavorite = isFavoriteRow,
                    isInactive = isInactiveRow,
                    starPath = starPath,
                    starOutlineStroke = starOutlineStroke,
                    onToggleFavorite = onToggleFavorite,
                    onSelectLine = onSelectLine,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Ultra-lightweight line tile engineered for locked 90/120fps first-pass scrolling:
 * - Zero `.clip()` hardware outline masks.
 * - Zero `Icon` / `VectorPainter` allocations (shared pre-built star Path & live status dot rendered directly via Canvas).
 * - Zero `MutableInteractionSource` or Material Ripple allocations during flings.
 */
@Composable
private fun GlassLineTile(
    summary: LineSummary,
    isSelected: Boolean,
    isFavorite: Boolean,
    highlightedFavorite: Boolean,
    isInactive: Boolean,
    starPath: Path,
    starOutlineStroke: Stroke,
    onToggleFavorite: (String) -> Unit,
    onSelectLine: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isNonLiveLine = GtfsRtProtobufParser.isNonLiveTrackedLine(summary.lineCode) &&
        summary.activeVehicleCount == 0
    val isTramLine = isTurinTramLine(summary.lineCode)
    val countLabel = when {
        isNonLiveLine -> tr("Orari stimati", "Scheduled")
        isTramLine && summary.activeVehicleCount == 0 -> tr("0 tram", "0 trams")
        isTramLine && summary.activeVehicleCount == 1 -> tr("1 tram", "1 tram")
        isTramLine -> "${summary.activeVehicleCount} ${tr("tram", "trams")}"
        summary.activeVehicleCount == 0 -> tr("0 mezzi", "0 buses")
        summary.activeVehicleCount == 1 -> tr("1 mezzo", "1 bus")
        else -> "${summary.activeVehicleCount} ${tr("mezzi", "buses")}"
    }
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val fillColor = when {
        highlightedFavorite && isSelected -> primaryAccent.copy(alpha = 0.22f)
        highlightedFavorite -> primaryAccent.copy(alpha = 0.12f)
        isSelected -> RegularTileSelectedFill
        isInactive -> InactiveTileFill
        else -> RegularTileFill
    }
    val borderColor = when {
        isSelected -> primaryAccent.copy(alpha = 0.72f)
        highlightedFavorite -> primaryAccent.copy(alpha = 0.55f)
        isInactive -> InactiveTileBorder
        else -> RegularTileBorder
    }
    val borderWidthDp = if (isSelected || highlightedFavorite) 1.2.dp else 1.dp
    val dotColor = when {
        summary.activeVehicleCount > 0 -> AccentEmerald
        isNonLiveLine -> secondaryAccent
        else -> TextTertiary
    }
    val titleText = if (isSelected) "${summary.lineCode} ✓" else summary.lineCode
    val titleColor = when {
        isSelected || highlightedFavorite -> primaryAccent
        isInactive -> TextBody
        else -> TextPrimary
    }
    val starContentDesc = if (isFavorite) {
        tr("Rimuovi linea ${summary.lineCode} dalle preferite", "Remove line ${summary.lineCode} from favorites")
    } else {
        tr("Aggiungi linea ${summary.lineCode} alle preferite", "Add line ${summary.lineCode} to favorites")
    }

    Box(
        modifier = modifier
            .height(74.dp)
            .drawWithCache {
                val radiusPx = 14.dp.toPx()
                val corner = CornerRadius(radiusPx, radiusPx)
                val stroke = Stroke(width = borderWidthDp.toPx())
                onDrawBehind {
                    drawRoundRect(color = fillColor, cornerRadius = corner)
                    drawRoundRect(color = borderColor, cornerRadius = corner, style = stroke)
                }
            }
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = { onSelectLine(summary.lineCode) },
            )
            .testTag("line_tile_${summary.lineCode}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleLarge,
                color = titleColor,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = countLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (summary.activeVehicleCount > 0) TextSubtitle else TextTertiary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .drawBehind {
                        drawCircle(
                            color = dotColor,
                            radius = 3.dp.toPx(),
                            center = Offset(3.dp.toPx(), size.height * 0.5f),
                        )
                    }
                    .padding(start = 10.dp),
            )
        }

        // Top-right favorite star toggle — 48dp touch target preserving visual 32dp top-right star placement
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .semantics { contentDescription = starContentDesc }
                .drawBehind {
                    translate(left = size.width - 32.dp.toPx(), top = 0f) {
                        if (isFavorite) {
                            drawPath(path = starPath, color = primaryAccent)
                        } else {
                            drawPath(path = starPath, color = TextTertiary, style = starOutlineStroke)
                        }
                    }
                }
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClick = { onToggleFavorite(summary.lineCode) },
                )
                .testTag("favorite_line_toggle_${summary.lineCode}"),
        )
    }
}
