package com.tobus.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.LineSummary
import com.tobus.data.model.UserWidgetSettings
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
import com.tobus.data.model.WidgetMapConfig
import com.tobus.data.model.tr
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import androidx.compose.runtime.ReadOnlyComposable
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

private val WidgetPickerSurfaceColor: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFF0E111A)
private val WidgetPickerTileShape = RoundedCornerShape(16.dp)
private val WidgetPickerSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val RegularFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFF171C28)
private val RegularSelectedFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.secondaryContainer else Color(0xFF1A2938)
private val InactiveFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerLow else Color(0xFF121620)
private val RegularBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x24FFFFFF)
private val InactiveBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f) else Color(0x16FFFFFF)

/**
 * In-app modal sheet wrapper used by WidgetStudioScreen when pinning a Map widget:
 * Step 1 chooses the fixed GTT line, Step 2 lets the user configure direction filter and framing
 * (whole line, around favorite stop, or around me with calibrated radius) for that specific widget.
 */
@Composable
fun WidgetLinePickerSheet(
    widgetSizeBadge: String,
    appSelectedLine: String,
    activeLines: List<LineSummary>,
    favoriteLines: List<String>,
    favoriteStops: List<FavoriteStop> = emptyList(),
    defaultSettings: UserWidgetSettings = UserWidgetSettings(),
    isSquareWidget: Boolean = false,
    isLoadingLines: Boolean,
    lineCatalogError: String? = null,
    onConfirmConfig: (WidgetMapConfig) -> Unit,
    onRetryLoadLines: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var chosenLine by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler {
        if (chosenLine != null) {
            chosenLine = null
        } else {
            onDismiss()
        }
    }

    val scrimInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val isExpressive = ToBusThemeTokens.isExpressive
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isExpressive) MaterialTheme.colorScheme.scrim.copy(alpha = 0.48f) else Color(0xB805070C))
                .clickable(
                    interactionSource = scrimInteraction,
                    indication = null,
                    onClick = onDismiss,
                )
                .testTag("widget_line_picker_scrim"),
        )
        Surface(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .pointerInput(Unit) { detectTapGestures {} }
                .testTag("widget_line_picker_sheet"),
            shape = WidgetPickerSheetShape,
            color = WidgetPickerSurfaceColor,
            border = if (isExpressive) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            } else {
                BorderStroke(1.dp, LiquidGlassBrushes.SubtleRowRimBrush)
            },
        ) {
            val isReducedMotion = LocalToBusReducedMotion.current
            AnimatedContent(
                targetState = chosenLine,
                transitionSpec = {
                    if (isReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(170)) togetherWith fadeOut(tween(120))
                    }
                },
                label = "widget_pin_config_step",
            ) { selectedLineCode ->
                if (selectedLineCode == null) {
                    WidgetLinePickerContent(
                        widgetSizeBadge = widgetSizeBadge,
                        currentWidgetLine = null,
                        appSelectedLine = appSelectedLine,
                        activeLines = activeLines,
                        favoriteLines = favoriteLines,
                        isLoadingLines = isLoadingLines,
                        lineCatalogError = lineCatalogError,
                        onSelectLine = { chosenLine = it },
                        onRetryLoadLines = onRetryLoadLines,
                        onClose = onDismiss,
                        applyStatusBarPadding = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    val initialConfig = remember(selectedLineCode) {
                        WidgetMapConfig(
                            lineCode = selectedLineCode,
                            directionFilter = WidgetDirectionFilter.BOTH,
                            cameraMode = WidgetCameraMode.AUTO_FIT_BUSES,
                            framingRadius = WidgetFramingRadius.BALANCED,
                            anchorStopId = null,
                        )
                    }
                    WidgetMapConfigStep(
                        widgetSizeBadge = widgetSizeBadge,
                        initialConfig = initialConfig,
                        favoriteStops = favoriteStops,
                        colorByDirection = defaultSettings.colorByDirection,
                        palette = defaultSettings.routeColorPalette,
                        isReconfiguring = false,
                        canGoBackToLinePicker = true,
                        onChangeLine = { chosenLine = null },
                        onConfirm = onConfirmConfig,
                        onClose = onDismiss,
                        settings = defaultSettings,
                        isSquareWidget = isSquareWidget,
                        applyStatusBarPadding = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Shared Liquid Glass fixed-line selector for Map widgets.
 * Used both by [com.tobus.widget.BusMapWidgetConfigureActivity] (when adding/reconfiguring
 * from the phone Home Screen) and by [WidgetLinePickerSheet] (when adding from inside the app).
 */
@Composable
fun WidgetLinePickerContent(
    widgetSizeBadge: String,
    currentWidgetLine: String?,
    appSelectedLine: String?,
    activeLines: List<LineSummary>,
    favoriteLines: List<String>,
    isLoadingLines: Boolean,
    lineCatalogError: String? = null,
    onSelectLine: (String) -> Unit,
    onRetryLoadLines: () -> Unit = {},
    onClose: () -> Unit,
    applyStatusBarPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var showInactive by rememberSaveable { mutableStateOf(false) }

    val cleanCurrentWidget = currentWidgetLine?.trim()?.uppercase().orEmpty()
    val cleanAppLine = appSelectedLine?.trim()?.uppercase().orEmpty()
    val favSet = remember(favoriteLines) {
        favoriteLines.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
    }
    val favOrderMap = remember(favoriteLines) {
        favoriteLines.mapIndexed { idx, code -> code.trim().uppercase() to idx }.toMap()
    }

    val trimmedQuery = query.trim().uppercase()
    val filteredAll = remember(activeLines, trimmedQuery, favSet, favOrderMap) {
        val base = if (trimmedQuery.isEmpty()) {
            activeLines
        } else {
            activeLines.filter { summary ->
                summary.lineCode.uppercase().contains(trimmedQuery) ||
                    summary.rawRouteIds.any { it.uppercase().contains(trimmedQuery) }
            }
        }
        base.sortedWith(
            compareBy<LineSummary> { if (it.lineCode.uppercase() in favSet) 0 else 1 }
                .thenBy { favOrderMap[it.lineCode.uppercase()] ?: Int.MAX_VALUE }
                .thenBy { it.activeVehicleCount <= 0 }
                .thenBy { lineSortKey(it.lineCode) },
        )
    }

    val favoriteSummaries = remember(filteredAll, favSet) {
        filteredAll.filter { it.lineCode.uppercase() in favSet }
    }
    val nonFavActive = remember(filteredAll, favSet) {
        filteredAll.filter { it.lineCode.uppercase() !in favSet && it.activeVehicleCount > 0 }
    }
    val nonFavInactive = remember(filteredAll, favSet) {
        filteredAll.filter { it.lineCode.uppercase() !in favSet && it.activeVehicleCount <= 0 }
    }
    val isReconfiguring = cleanCurrentWidget.isNotEmpty()

    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onSecondaryAccent = ToBusThemeTokens.onSecondaryAccent

    Column(
        modifier = modifier
            .then(
                if (applyStatusBarPadding) {
                    Modifier
                        .statusBarsPadding()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                } else {
                    Modifier
                },
            )
            .navigationBarsPadding()
            .imePadding()
            .background(
                Brush.verticalGradient(
                    colors = listOf(secondaryAccent.copy(alpha = 0.08f), Color.Transparent),
                    startY = 0f,
                    endY = 260f,
                ),
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        // Header row: widget size pill + close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val isExpressiveHeader = ToBusThemeTokens.isExpressive
            val headerScheme = MaterialTheme.colorScheme
            Row(
                modifier = Modifier
                    .background(
                        if (isExpressiveHeader) headerScheme.secondaryContainer else secondaryAccent.copy(alpha = 0.14f),
                        RoundedCornerShape(999.dp),
                    )
                    .then(
                        if (isExpressiveHeader) {
                            Modifier
                        } else {
                            Modifier.border(1.dp, secondaryAccent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        },
                    )
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = ToBusIcons.Widgets,
                    contentDescription = null,
                    tint = if (isExpressiveHeader) headerScheme.onSecondaryContainer else secondaryAccent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = widgetSizeBadge,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isExpressiveHeader) headerScheme.onSecondaryContainer else secondaryAccent,
                )
            }
            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                onClick = onClose,
                modifier = Modifier.testTag("widget_picker_close_button"),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = if (isReconfiguring) {
                tr("Cambia linea del widget", "Change widget line")
            } else {
                tr("Scegli la linea del widget", "Choose widget line")
            },
            style = MaterialTheme.typography.headlineSmall,
            color = TextHero,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isReconfiguring) {
                tr(
                    "Attualmente fisso su Linea $cleanCurrentWidget · la scelta vale solo per questo widget.",
                    "Currently fixed on Line $cleanCurrentWidget · applies only to this widget.",
                )
            } else {
                tr(
                    "Questo widget resterà sempre fisso sulla linea scelta, anche quando ne cambi un'altra nell'app.",
                    "This widget will always stay fixed on your chosen line, even when you switch lines in the app.",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Search input
        val focusManager = LocalFocusManager.current
        val isExpressiveSearch = ToBusThemeTokens.isExpressive
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("widget_picker_search_input"),
            placeholder = {
                Text(
                    text = tr("Cerca linea (es. 4, 5, 12, 55)…", "Search line (e.g. 4, 5, 12, 55)…"),
                    style = MaterialTheme.typography.bodyMedium,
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
            trailingIcon = {
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = { query = "" }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = TextSubtitle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = RoundedCornerShape(if (isExpressiveSearch) 22.dp else 16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = RegularFill,
                unfocusedContainerColor = RegularFill,
                focusedBorderColor = if (isExpressiveSearch) MaterialTheme.colorScheme.primary else secondaryAccent.copy(alpha = 0.65f),
                unfocusedBorderColor = if (isExpressiveSearch) Color.Transparent else RegularBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = if (isExpressiveSearch) MaterialTheme.colorScheme.primary else secondaryAccent,
            ),
        )

        Spacer(modifier = Modifier.height(12.dp))

        when {
            filteredAll.isEmpty() && isLoadingLines -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = secondaryAccent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(30.dp),
                        )
                        Text(
                            text = tr("Caricamento linee Torino…", "Loading Turin lines…"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSubtitle,
                        )
                    }
                }
            }

            filteredAll.isEmpty() && trimmedQuery.isNotEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Nessuna linea trovata per \"$trimmedQuery\"", "No line found for \"$trimmedQuery\""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSubtitle,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            filteredAll.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = lineCatalogError ?: tr(
                                "Impossibile caricare l'elenco linee.",
                                "Unable to load line list.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSubtitle,
                            textAlign = TextAlign.Center,
                        )
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onRetryLoadLines)
                                .testTag("widget_picker_retry_button"),
                            shape = RoundedCornerShape(999.dp),
                            color = secondaryAccent,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = onSecondaryAccent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = tr("Riprova", "Retry"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = onSecondaryAccent,
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                val favRows = remember(favoriteSummaries) { favoriteSummaries.chunked(4) }
                val activeRows = remember(nonFavActive) { nonFavActive.chunked(4) }
                val inactiveRows = remember(nonFavInactive) { nonFavInactive.chunked(4) }
                val expandInactive = showInactive || trimmedQuery.isNotEmpty() || (favoriteSummaries.isEmpty() && nonFavActive.isEmpty())

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (favoriteSummaries.isNotEmpty()) {
                        item(key = "hdr_fav") {
                            SectionCaptionRow(
                                label = tr("PREFERITE", "FAVORITES"),
                                accent = primaryAccent,
                                showStar = true,
                            )
                        }
                        items(favRows, key = { row -> "fav_${row.first().lineCode}" }) { row ->
                            WidgetLineTileRow(
                                row = row,
                                favSet = favSet,
                                currentWidgetLine = cleanCurrentWidget,
                                appSelectedLine = cleanAppLine,
                                onSelectLine = onSelectLine,
                            )
                        }
                        item(key = "sp_fav") { Spacer(modifier = Modifier.height(6.dp)) }
                    }

                    if (nonFavActive.isNotEmpty()) {
                        item(key = "hdr_active") {
                            SectionCaptionRow(
                                label = tr("LINEE ATTIVE ORA (${nonFavActive.size})", "ACTIVE LINES NOW (${nonFavActive.size})"),
                                accent = ToBusThemeTokens.liveEmerald,
                                showStar = false,
                            )
                        }
                        items(activeRows, key = { row -> "act_${row.first().lineCode}" }) { row ->
                            WidgetLineTileRow(
                                row = row,
                                favSet = favSet,
                                currentWidgetLine = cleanCurrentWidget,
                                appSelectedLine = cleanAppLine,
                                onSelectLine = onSelectLine,
                            )
                        }
                    }

                    if (nonFavInactive.isNotEmpty()) {
                        item(key = "hdr_inactive") {
                            Spacer(modifier = Modifier.height(6.dp))
                            val toggleInt = remember { MutableInteractionSource() }
                            val isExpressiveToggle = ToBusThemeTokens.isExpressive
                            val isReducedMotion = LocalToBusReducedMotion.current
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (expandInactive) 180f else 0f,
                                animationSpec = if (isReducedMotion) snap() else tween(200),
                                label = "widget_picker_inactive_chevron",
                            )
                            val toggleShape = RoundedCornerShape(if (isExpressiveToggle) 16.dp else 12.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(toggleShape)
                                    .background(GlassRowFill)
                                    .then(
                                        if (isExpressiveToggle) {
                                            Modifier
                                        } else {
                                            Modifier.border(1.dp, GlassRowBorder, toggleShape)
                                        },
                                    )
                                    .glassInteractive(toggleInt, onClick = { showInactive = !showInactive })
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("widget_picker_toggle_inactive"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = tr(
                                        "Altre linee Torino (${nonFavInactive.size})",
                                        "Other Turin lines (${nonFavInactive.size})",
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextBody,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = TextSubtitle,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .graphicsLayer {
                                            rotationZ = chevronRotation
                                        },
                                )
                            }
                        }
                        if (expandInactive) {
                            items(inactiveRows, key = { row -> "inact_${row.first().lineCode}" }) { row ->
                                WidgetLineTileRow(
                                    row = row,
                                    favSet = favSet,
                                    currentWidgetLine = cleanCurrentWidget,
                                    appSelectedLine = cleanAppLine,
                                    onSelectLine = onSelectLine,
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
private fun SectionCaptionRow(
    label: String,
    accent: Color,
    showStar: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showStar) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(13.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accent, CircleShape),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
        )
    }
}

@Composable
private fun WidgetLineTileRow(
    row: List<LineSummary>,
    favSet: Set<String>,
    currentWidgetLine: String,
    appSelectedLine: String,
    onSelectLine: (String) -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (item in row) {
            val codeUpper = item.lineCode.trim().uppercase()
            val isFav = codeUpper in favSet
            val isCurrentWidget = currentWidgetLine.isNotEmpty() && codeUpper == currentWidgetLine
            val isAppLine = appSelectedLine.isNotEmpty() && codeUpper == appSelectedLine
            val isActive = item.activeVehicleCount > 0

            val fill = when {
                isCurrentWidget -> if (isFav) primaryAccent.copy(alpha = 0.22f) else RegularSelectedFill
                isFav -> primaryAccent.copy(alpha = 0.12f)
                isActive -> RegularFill
                else -> InactiveFill
            }
            val borderColor = when {
                isCurrentWidget -> secondaryAccent
                isFav -> primaryAccent.copy(alpha = 0.55f)
                isActive -> RegularBorder
                else -> InactiveBorder
            }
            val isExpressiveTile = ToBusThemeTokens.isExpressive
            val cs = MaterialTheme.colorScheme
            val tileInt = remember(codeUpper) { MutableInteractionSource() }
            val currentFg = if (isExpressiveTile) cs.onSecondaryContainer else secondaryAccent

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 60.dp)
                    .clip(WidgetPickerTileShape)
                    .background(fill, WidgetPickerTileShape)
                    .then(
                        if (isExpressiveTile && !isCurrentWidget && !isFav) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = if (isCurrentWidget) 1.5.dp else 1.dp,
                                color = borderColor,
                                shape = WidgetPickerTileShape,
                            )
                        },
                    )
                    .glassInteractive(tileInt, onClick = { onSelectLine(codeUpper) })
                    .padding(horizontal = 6.dp, vertical = 8.dp)
                    .testTag("widget_picker_line_$codeUpper"),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = codeUpper,
                        style = MaterialTheme.typography.titleMedium,
                        color = when {
                            isCurrentWidget -> currentFg
                            isFav -> primaryAccent
                            isActive -> TextPrimary
                            else -> TextSubtitle
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    when {
                        isCurrentWidget -> {
                            Text(
                                text = tr("Attuale", "Current"),
                                style = MaterialTheme.typography.labelSmall,
                                color = currentFg,
                                maxLines = 1,
                            )
                        }
                        isAppLine -> {
                            Text(
                                text = tr("In app", "In app"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isExpressiveTile) cs.primary else secondaryAccent.copy(alpha = 0.85f),
                                maxLines = 1,
                            )
                        }
                        isActive -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .background(ToBusThemeTokens.liveEmerald, CircleShape),
                                )
                                Text(
                                    text = "${item.activeVehicleCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSubtitle,
                                    maxLines = 1,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = "—",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        repeat(4 - row.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

private fun lineSortKey(code: String): String {
    val clean = code.trim().uppercase()
    val numPart = clean.takeWhile { it.isDigit() }
    return if (numPart.isNotEmpty()) {
        val rest = clean.drop(numPart.length)
        "0_${numPart.padStart(5, '0')}_$rest"
    } else {
        "1_$clean"
    }
}
