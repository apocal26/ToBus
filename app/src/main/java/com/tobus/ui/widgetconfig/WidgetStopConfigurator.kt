package com.tobus.ui.widgetconfig

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.settings.WidgetStopConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.ExpressiveMotion
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.linepicker.icon
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

private enum class StopWidgetLineFilterMode {
    ALL_LINES,
    SELECTED_LINES,
}

/**
 * Pure comparator sorting GTT line codes naturally (numeric ascending, then alphanumeric suffix).
 */
internal fun sortStopWidgetLineCodes(lines: Collection<String>): List<String> = lines
    .map { it.trim().uppercase() }
    .filter { it.isNotEmpty() }
    .distinct()
    .sortedWith(
        compareBy<String>(
            { code -> code.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
            { it },
        ),
    )

/**
 * Guided Liquid Glass configuration flow for the Stop Arrivals Home Widget ("Widget Fermate").
 * Lets the user choose:
 * 1. A specific favorite stop (or cycle through all favorite stops).
 * 2. Whether to display all lines arriving at that stop or only selected lines.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetStopConfigurator(
    favoriteStops: List<FavoriteStop>,
    favoriteLines: List<String>,
    availableLinesByStopId: Map<String, List<String>>,
    isLoadingStopLines: Boolean,
    initialConfig: WidgetStopConfig? = null,
    isReconfiguring: Boolean = false,
    stopSearchCandidates: List<StopSearchEntry> = emptyList(),
    onAddFavoriteStop: ((FavoriteStop) -> Unit)? = null,
    onConfirm: (WidgetStopConfig) -> Unit,
    onClose: () -> Unit,
    applyStatusBarPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val favoriteLineSet = remember(favoriteLines) {
        favoriteLines.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
    }

    val initialStopId = remember(initialConfig, favoriteStops) {
        val requested = initialConfig?.stopId?.trim()?.takeIf { it.isNotEmpty() }
        when {
            requested != null && favoriteStops.any { it.stopId.equals(requested, ignoreCase = true) } ->
                favoriteStops.first { it.stopId.equals(requested, ignoreCase = true) }.stopId
            initialConfig != null && requested == null && favoriteStops.size >= 2 -> null
            favoriteStops.isNotEmpty() -> favoriteStops.first().stopId
            else -> null
        }
    }

    val filterModeSaver = remember {
        Saver<StopWidgetLineFilterMode, String>(
            save = { it.name },
            restore = { saved ->
                runCatching { StopWidgetLineFilterMode.valueOf(saved) }
                    .getOrDefault(StopWidgetLineFilterMode.ALL_LINES)
            },
        )
    }
    val selectedLinesSaver = remember {
        listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() },
        )
    }

    var selectedStopId by rememberSaveable(initialStopId) { mutableStateOf(initialStopId) }
    var filterMode by rememberSaveable(initialConfig, stateSaver = filterModeSaver) {
        mutableStateOf(
            if (initialConfig?.hasLineFilter == true) {
                StopWidgetLineFilterMode.SELECTED_LINES
            } else {
                StopWidgetLineFilterMode.ALL_LINES
            },
        )
    }
    var selectedLines by rememberSaveable(initialConfig, stateSaver = selectedLinesSaver) {
        mutableStateOf(
            initialConfig?.selectedLines
                ?.map { it.trim().uppercase() }
                ?.filter { it.isNotEmpty() }
                ?.toSet()
                .orEmpty(),
        )
    }
    var stopSearchQuery by rememberSaveable { mutableStateOf("") }

    // Keep selectedStopId synced when the user adds a first favorite stop right inside the configurator
    LaunchedEffect(favoriteStops) {
        if (selectedStopId == null && favoriteStops.size == 1) {
            selectedStopId = favoriteStops.first().stopId
        } else if (selectedStopId != null &&
            favoriteStops.none { it.stopId.equals(selectedStopId, ignoreCase = true) }
        ) {
            selectedStopId = favoriteStops.firstOrNull()?.stopId
        }
    }

    val selectedFavoriteStop = remember(selectedStopId, favoriteStops) {
        selectedStopId?.let { target ->
            favoriteStops.firstOrNull { it.stopId.equals(target, ignoreCase = true) }
        }
    }

    // Compute available lines for the chosen stop (or union across all favorite stops in cycle mode)
    val availableLines = remember(selectedStopId, favoriteStops, availableLinesByStopId, selectedLines) {
        val pool = LinkedHashSet<String>()
        if (selectedStopId != null) {
            availableLinesByStopId[selectedStopId].orEmpty().forEach { pool.add(it) }
            selectedFavoriteStop?.lineCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }?.let { pool.add(it) }
        } else {
            favoriteStops.forEach { stop ->
                availableLinesByStopId[stop.stopId].orEmpty().forEach { pool.add(it) }
                stop.lineCode.trim().uppercase().takeIf { it.isNotEmpty() }?.let { pool.add(it) }
            }
        }
        // Keep any previously saved lines visible when reconfiguring even before async fetch completes
        selectedLines.forEach { pool.add(it) }
        sortStopWidgetLineCodes(pool)
    }

    // When switching to a different pinned stop with known lines, prune lines that don't serve that stop
    // only if the new stop has an explicit line list (avoid clearing while loading).
    val selectStop: (String?) -> Unit = { nextStopId ->
        selectedStopId = nextStopId
        if (filterMode == StopWidgetLineFilterMode.SELECTED_LINES && nextStopId != null) {
            val nextLines = availableLinesByStopId[nextStopId]
                ?.map { it.trim().uppercase() }
                ?.toSet()
                .orEmpty()
            if (nextLines.isNotEmpty()) {
                val kept = selectedLines.intersect(nextLines)
                if (kept.isNotEmpty()) {
                    selectedLines = kept
                } else {
                    selectedLines = emptySet()
                }
            }
        }
    }

    val isLineSelectionValid = filterMode == StopWidgetLineFilterMode.ALL_LINES ||
        selectedLines.isNotEmpty() ||
        favoriteStops.isEmpty()

    val effectiveSelectedLines = if (filterMode == StopWidgetLineFilterMode.SELECTED_LINES && favoriteStops.isNotEmpty()) {
        selectedLines
    } else {
        emptySet()
    }

    val summaryText = remember(selectedFavoriteStop, favoriteStops.size, filterMode, selectedLines) {
        if (favoriteStops.isEmpty()) {
            tr(
                "Aggiungi poi una fermata preferita (★) dalla Mappa",
                "Add a favorite stop (★) from the Map anytime",
            )
        } else {
            val stopPart = if (selectedFavoriteStop != null) {
                "${shortTurinPlaceName(selectedFavoriteStop.name)} (#${selectedFavoriteStop.displayCode})"
            } else {
                tr("Tutte le preferite (${favoriteStops.size})", "All favorites (${favoriteStops.size})")
            }
            val linesPart = if (filterMode == StopWidgetLineFilterMode.ALL_LINES) {
                tr("Tutte le linee", "All lines")
            } else if (selectedLines.isEmpty()) {
                tr("Nessuna linea selezionata", "No lines selected")
            } else {
                val sorted = sortStopWidgetLineCodes(selectedLines)
                val preview = sorted.take(4).joinToString(", ")
                val extra = if (sorted.size > 4) " +${sorted.size - 4}" else ""
                val prefix = if (sorted.size == 1) tr("Linea", "Line") else tr("Linee", "Lines")
                "$prefix $preview$extra"
            }
            "$stopPart · $linesPart"
        }
    }

    val isExpressiveRoot = ToBusThemeTokens.isExpressive
    Column(
        modifier = modifier
            .then(
                if (applyStatusBarPadding) {
                    Modifier
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .navigationBarsPadding()
                        .imePadding()
                } else {
                    Modifier.navigationBarsPadding()
                },
            )
            .then(
                if (!isExpressiveRoot && applyStatusBarPadding) {
                    Modifier.background(
                        Brush.verticalGradient(
                            colors = listOf(secondaryAccent.copy(alpha = 0.08f), Color.Transparent),
                            startY = 0f,
                            endY = 260f,
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = if (applyStatusBarPadding) 14.dp else 6.dp,
                bottom = 14.dp,
            ),
    ) {
        // Header row: widget badge + close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WidgetConfiguratorBadge(
                icon = Icons.Rounded.Place,
                label = tr("Widget Fermate", "Stops Widget"),
            )

            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                hapticKind = LightHapticKind.SHEET_CLOSE,
                onClick = onClose,
                modifier = Modifier.testTag("widget_stop_config_close_button"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = if (isReconfiguring) {
                tr("Modifica widget fermata", "Edit stop widget")
            } else {
                tr("Configura widget fermata", "Configure stop widget")
            },
            style = MaterialTheme.typography.headlineSmall,
            color = TextHero,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tr(
                "Scegli quale fermata tenere sulla Home e quali linee mostrare.",
                "Choose which stop to pin on your Home screen and which lines to show.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Scrollable configuration sections
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // SECTION 1: Target stop
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = tr("1 · Fermata da mostrare", "1 · Stop to display"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )

                if (favoriteStops.isEmpty()) {
                    EmptyFavoritesStopPickerCard(
                        query = stopSearchQuery,
                        onQueryChange = { stopSearchQuery = it },
                        candidates = stopSearchCandidates,
                        canQuickAdd = onAddFavoriteStop != null,
                        onQuickAddStop = { entry ->
                            val newFav = entry.toFavoriteStop()
                            onAddFavoriteStop?.invoke(newFav)
                            selectedStopId = newFav.stopId
                            stopSearchQuery = ""
                        },
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        favoriteStops.forEach { stop ->
                            val isSelected = selectedStopId.equals(stop.stopId, ignoreCase = true)
                            val subtitleParts = buildList {
                                add("#${stop.displayCode}")
                                val stopLines = availableLinesByStopId[stop.stopId].orEmpty()
                                if (stopLines.isNotEmpty()) {
                                    val preview = stopLines.take(4).joinToString(", ") { lineDisplayName(it) }
                                    val extra = if (stopLines.size > 4) " +${stopLines.size - 4}" else ""
                                    add(tr("Linee $preview$extra", "Lines $preview$extra"))
                                } else if (stop.lineCode.isNotBlank()) {
                                    add(tr("Linea ${lineDisplayName(stop.lineCode)}", "Line ${lineDisplayName(stop.lineCode)}"))
                                }
                            }
                            StopOptionRow(
                                title = shortTurinPlaceName(stop.name),
                                subtitle = subtitleParts.joinToString(" · "),
                                isSelected = isSelected,
                                accent = primaryAccent,
                                isCycleAll = false,
                                onClick = { selectStop(stop.stopId) },
                                modifier = Modifier.testTag("widget_stop_option_${stop.stopId}"),
                            )
                        }

                        if (favoriteStops.size >= 2) {
                            StopOptionRow(
                                title = tr("Tutte le preferite (scorrimento)", "All favorites (cycle)"),
                                subtitle = tr(
                                    "Scorri tra le tue ${favoriteStops.size} fermate con il tasto 1/${favoriteStops.size} ›",
                                    "Switch across your ${favoriteStops.size} stops with the 1/${favoriteStops.size} › button",
                                ),
                                isSelected = selectedStopId == null,
                                accent = secondaryAccent,
                                isCycleAll = true,
                                onClick = { selectStop(null) },
                                modifier = Modifier.testTag("widget_stop_option_cycle_all"),
                            )
                        }
                    }
                }
            }

            // SECTION 2: Line filter
            if (favoriteStops.isNotEmpty()) {
                HorizontalDivider(color = GlassBandBorder)

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = tr("2 · Linee da mostrare", "2 · Lines to display"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )

                    val modes = remember { StopWidgetLineFilterMode.entries }
                    SlidingGlassSegmentedControl(
                        items = modes,
                        selectedIndex = modes.indexOf(filterMode).coerceAtLeast(0),
                        labelProvider = { mode ->
                            when (mode) {
                                StopWidgetLineFilterMode.ALL_LINES -> tr("Tutte le linee", "All lines")
                                StopWidgetLineFilterMode.SELECTED_LINES -> tr("Solo linee scelte", "Selected only")
                            }
                        },
                        onSelect = { _, nextMode ->
                            filterMode = nextMode
                            if (nextMode == StopWidgetLineFilterMode.SELECTED_LINES && selectedLines.isEmpty()) {
                                // Pre-select matching favorite lines at this stop for effortless 1-tap setup
                                val favAtStop = availableLines.filter { it in favoriteLineSet }.toSet()
                                if (favAtStop.isNotEmpty()) {
                                    selectedLines = favAtStop
                                }
                            }
                        },
                        tagPrefix = "widget_stop_line_mode",
                    )

                    val isReducedMotion = LocalToBusReducedMotion.current
                    val isExpressiveLines = ToBusThemeTokens.isExpressive
                    val linesScheme = MaterialTheme.colorScheme
                    val lineSectionSpring = if (isExpressiveLines) {
                        ExpressiveMotion.defaultSpatial<IntSize>()
                    } else {
                        LiquidGlassMotion.silkySpatial()
                    }
                    AnimatedVisibility(
                        visible = filterMode == StopWidgetLineFilterMode.ALL_LINES,
                        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = lineSectionSpring),
                        exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = lineSectionSpring),
                    ) {
                        Text(
                            text = tr(
                                "Mostra tutti i mezzi in arrivo alla fermata, ordinati per prossimo passaggio.",
                                "Shows every incoming line at the stop, sorted by soonest arrival.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }

                    AnimatedVisibility(
                        visible = filterMode == StopWidgetLineFilterMode.SELECTED_LINES,
                        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(170)) + expandVertically(animationSpec = lineSectionSpring),
                        exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(animationSpec = lineSectionSpring),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isLoadingStopLines && availableLines.isEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(vertical = 8.dp),
                                ) {
                                    WidgetConfiguratorLoader(
                                        size = if (isExpressiveLines) 18.dp else 16.dp,
                                        inline = true,
                                    )
                                    Text(
                                        text = tr("Carico le linee della fermata…", "Loading stop lines…"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSubtitle,
                                    )
                                }
                            } else if (availableLines.isEmpty()) {
                                Text(
                                    text = tr(
                                        "Nessun elenco linee locale disponibile per questa fermata. Usa «Tutte le linee» per mostrarle automaticamente.",
                                        "No local line directory available for this stop yet. Use \"All lines\" to show them automatically.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSubtitle,
                                )
                            } else {
                                // Quick helper row when multiple lines serve this stop (48.dp outer touch targets)
                                val favoriteLinesAtStop = remember(availableLines, favoriteLineSet) {
                                    availableLines.filter { it in favoriteLineSet }.toSet()
                                }
                                if (availableLines.size >= 2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (favoriteLinesAtStop.isNotEmpty()) {
                                            val favBtnInt = remember { MutableInteractionSource() }
                                            val amberInk = ToBusThemeTokens.amberInk
                                            Box(
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .glassInteractive(
                                                        interactionSource = favBtnInt,
                                                        hapticKind = LightHapticKind.TOGGLE_ON,
                                                    ) {
                                                        selectedLines = favoriteLinesAtStop
                                                    }
                                                    .testTag("widget_stop_select_favorites_btn"),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Surface(
                                                    modifier = Modifier.heightIn(min = 36.dp),
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (isExpressiveLines) {
                                                        linesScheme.primaryContainer
                                                    } else {
                                                        amberInk.copy(alpha = 0.14f)
                                                    },
                                                    border = if (isExpressiveLines) {
                                                        null
                                                    } else {
                                                        BorderStroke(0.75.dp, amberInk.copy(alpha = 0.40f))
                                                    },
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Star,
                                                            contentDescription = null,
                                                            tint = if (isExpressiveLines) linesScheme.onPrimaryContainer else amberInk,
                                                            modifier = Modifier.size(13.dp),
                                                        )
                                                        Text(
                                                            text = tr("Solo preferite", "Favorites only"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (isExpressiveLines) linesScheme.onPrimaryContainer else TextPrimary,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        val allSelected = selectedLines.size == availableLines.size
                                        val toggleAllInt = remember { MutableInteractionSource() }
                                        Box(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .glassInteractive(
                                                    interactionSource = toggleAllInt,
                                                    hapticKind = if (allSelected) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                                                ) {
                                                    selectedLines = if (allSelected) {
                                                        emptySet()
                                                    } else {
                                                        availableLines.toSet()
                                                    }
                                                }
                                                .testTag("widget_stop_toggle_all_lines_btn"),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Surface(
                                                modifier = Modifier.heightIn(min = 36.dp),
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isExpressiveLines) linesScheme.surfaceContainerHighest else GlassPillFill,
                                                border = if (isExpressiveLines) null else BorderStroke(0.75.dp, GlassPillBorder),
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = if (allSelected) {
                                                            tr("Deseleziona tutte", "Clear all")
                                                        } else {
                                                            tr("Seleziona tutte", "Select all")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = TextSubtitle,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Selectable line chips (48dp min touch target for accessibility)
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    availableLines.forEach { lineCode ->
                                        val isChecked = lineCode in selectedLines
                                        val isFav = lineCode in favoriteLineSet
                                        val chipInt = remember(lineCode) { MutableInteractionSource() }
                                        val chipFill by animateColorAsState(
                                            targetValue = when {
                                                isExpressiveLines && isChecked -> linesScheme.secondaryContainer
                                                isExpressiveLines -> linesScheme.surfaceContainerHigh
                                                isChecked -> primaryAccent.copy(alpha = 0.22f)
                                                else -> GlassRowFill
                                            },
                                            animationSpec = if (isReducedMotion) snap() else tween(160),
                                            label = "widget_stop_line_bg_$lineCode",
                                        )
                                        val chipFg by animateColorAsState(
                                            targetValue = when {
                                                isExpressiveLines && isChecked -> linesScheme.onSecondaryContainer
                                                isChecked -> TextPrimary
                                                else -> TextSubtitle
                                            },
                                            animationSpec = if (isReducedMotion) snap() else tween(160),
                                            label = "widget_stop_line_fg_$lineCode",
                                        )
                                        Surface(
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .glassInteractive(
                                                    interactionSource = chipInt,
                                                    hapticKind = if (isChecked) LightHapticKind.TOGGLE_OFF else LightHapticKind.TOGGLE_ON,
                                                ) {
                                                    selectedLines = if (isChecked) {
                                                        selectedLines - lineCode
                                                    } else {
                                                        selectedLines + lineCode
                                                    }
                                                }
                                                .testTag("widget_stop_line_chip_$lineCode"),
                                            shape = RoundedCornerShape(if (isExpressiveLines) 18.dp else 14.dp),
                                            color = chipFill,
                                            border = if (isExpressiveLines) {
                                                null
                                            } else {
                                                BorderStroke(
                                                    width = if (isChecked) 1.25.dp else 0.75.dp,
                                                    color = if (isChecked) primaryAccent.copy(alpha = 0.80f) else GlassRowBorder,
                                                )
                                            },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (isFav) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Star,
                                                        contentDescription = null,
                                                        tint = if (isExpressiveLines && isChecked) {
                                                            linesScheme.onSecondaryContainer
                                                        } else {
                                                            ToBusThemeTokens.amberInk
                                                        },
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                                Text(
                                                    text = lineDisplayName(lineCode),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = chipFg,
                                                )
                                                if (isChecked) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = if (isExpressiveLines) linesScheme.onSecondaryContainer else primaryAccent,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (selectedLines.isEmpty()) {
                                    Text(
                                        text = tr(
                                            "Seleziona almeno una linea oppure torna su «Tutte le linee».",
                                            "Select at least one line or switch back to \"All lines\".",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ToBusThemeTokens.amberInk,
                                        modifier = Modifier.testTag("widget_stop_empty_selection_warning"),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live concise summary line right above confirm CTA
        Text(
            text = summaryText,
            style = MaterialTheme.typography.labelMedium,
            color = TextSubtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("widget_stop_config_summary"),
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Primary confirm CTA matching WidgetMapConfigStep
        val confirmInt = remember { MutableInteractionSource() }
        val isExpressiveCta = ToBusThemeTokens.isExpressive
        val ctaBg = if (isExpressiveCta) MaterialTheme.colorScheme.primary else primaryAccent
        val ctaFg = if (isExpressiveCta) MaterialTheme.colorScheme.onPrimary else onPrimaryAccent
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .alpha(if (isLineSelectionValid) 1f else 0.45f)
                .then(
                    if (isLineSelectionValid) {
                        Modifier.glassInteractive(
                            interactionSource = confirmInt,
                            hapticKind = LightHapticKind.SUCCESS,
                        ) {
                            onConfirm(
                                WidgetStopConfig(
                                    stopId = selectedStopId,
                                    selectedLines = effectiveSelectedLines,
                                ),
                            )
                        }
                    } else {
                        Modifier
                    },
                )
                .testTag("widget_stop_config_confirm_button"),
            shape = RoundedCornerShape(999.dp),
            color = ctaBg,
            border = if (isExpressiveCta) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.27f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = ctaFg,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isReconfiguring) {
                        tr("Salva widget Fermate", "Save Stops widget")
                    } else {
                        tr("Aggiungi widget Fermate", "Add Stops widget")
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = ctaFg,
                )
            }
        }
    }
}
