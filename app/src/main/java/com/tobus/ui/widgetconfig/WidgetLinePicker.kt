package com.tobus.ui.widgetconfig

import com.tobus.ui.foundation.SheetListSink
import com.tobus.ui.foundation.navigationBarHeight
import com.tobus.ui.foundation.sinkBelowSheet
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.lineNameContains
import com.tobus.core.tr
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.LineSummary
import com.tobus.ui.foundation.ExpressiveMotion
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.linepicker.icon
import com.tobus.ui.linepicker.isLineCatalogMissing
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextHero
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

private val WidgetPickerTileShape = RoundedCornerShape(16.dp)
private val RegularFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFF171C28)
private val RegularSelectedFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.secondaryContainer else Color(0xFF1A2938)
private val InactiveFill: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.surfaceContainer else Color(0xFF121620)
private val RegularBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f) else Color(0x24FFFFFF)
private val InactiveBorder: Color
    @Composable @ReadOnlyComposable get() =
        if (ToBusThemeTokens.isExpressive) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f) else Color(0x16FFFFFF)

/**
 * In-app modal sheet wrapper used by SettingsScreen when pinning a Map widget:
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

    val isExpressive = ToBusThemeTokens.isExpressive
    val isReducedMotion = LocalToBusReducedMotion.current

    WidgetConfiguratorModalSheet(
        onDismiss = onDismiss,
        scrimTestTag = "widget_line_picker_scrim",
        sheetTestTag = "widget_line_picker_sheet",
        modifier = modifier,
    ) {
        AnimatedContent(
            targetState = chosenLine,
            transitionSpec = {
                widgetConfiguratorStepTransition(
                    isExpressive = isExpressive,
                    isReducedMotion = isReducedMotion,
                    forward = targetState != null,
                )
            },
            label = "widget_pin_config_step",
            modifier = Modifier.fillMaxSize(),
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
            if (isLineCatalogMissing(activeLines)) emptyList() else activeLines
        } else {
            activeLines.filter { summary ->
                lineNameContains(summary.lineCode, trimmedQuery) ||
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

    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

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
                    Modifier
                },
            )
            .then(
                if (!isExpressive && applyStatusBarPadding) {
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
        // Header row: widget size pill + close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            WidgetConfiguratorBadge(
                icon = ToBusIcons.Widgets,
                label = widgetSizeBadge,
            )
            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                hapticKind = LightHapticKind.SHEET_CLOSE,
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
                    "Attualmente fisso su Linea ${lineDisplayName(cleanCurrentWidget)} · la scelta vale solo per questo widget.",
                    "Currently fixed on Line ${lineDisplayName(cleanCurrentWidget)} · applies only to this widget.",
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

        // Search input (pill shape aligned with LinePickerSheet in both themes)
        val focusManager = LocalFocusManager.current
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
            trailingIcon = if (query.isNotEmpty()) {
                {
                    val clearInt = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .glassInteractive(
                                interactionSource = clearInt,
                                hapticKind = LightHapticKind.TAP_SOFT,
                                onClick = { query = "" },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Cancella ricerca", "Clear search"),
                            tint = TextSubtitle,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = if (isExpressive) RegularFill else Color(0xFF1D2434),
                unfocusedContainerColor = RegularFill,
                focusedBorderColor = primaryAccent.copy(alpha = if (isExpressive) 0.72f else 0.86f),
                unfocusedBorderColor = if (isExpressive) GlassPillBorder else Color(0x2EFFFFFF),
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextBody,
                cursorColor = primaryAccent,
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
                        WidgetConfiguratorLoader(size = if (isExpressive) 44.dp else 30.dp)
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
                        val retryInt = remember { MutableInteractionSource() }
                        val retryBg = if (isExpressive) MaterialTheme.colorScheme.primary else primaryAccent
                        val retryFg = if (isExpressive) MaterialTheme.colorScheme.onPrimary else onPrimaryAccent
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .glassInteractive(
                                    interactionSource = retryInt,
                                    hapticKind = LightHapticKind.TAP_SOFT,
                                    onClick = onRetryLoadLines,
                                )
                                .testTag("widget_picker_retry_button"),
                            shape = CircleShape,
                            color = retryBg,
                            border = if (isExpressive) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.27f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        .fillMaxWidth()
                        .then(if (applyStatusBarPadding) Modifier else Modifier.sinkBelowSheet()),
                    contentPadding = PaddingValues(
                        bottom = 16.dp + if (applyStatusBarPadding) 0.dp else navigationBarHeight() + SheetListSink,
                    ),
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
                            val isReducedMotion = LocalToBusReducedMotion.current
                            val chevronRotation by animateFloatAsState(
                                targetValue = if (expandInactive) 180f else 0f,
                                animationSpec = when {
                                    isReducedMotion -> snap()
                                    isExpressive -> ExpressiveMotion.fastSpatial()
                                    else -> LiquidGlassMotion.silkyFast()
                                },
                                label = "widget_picker_inactive_chevron",
                            )
                            val toggleShape = RoundedCornerShape(if (isExpressive) 16.dp else 12.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(toggleShape)
                                    .background(GlassRowFill)
                                    .then(
                                        if (isExpressive) {
                                            Modifier
                                        } else {
                                            Modifier.border(1.dp, GlassRowBorder, toggleShape)
                                        },
                                    )
                                    .glassInteractive(
                                        interactionSource = toggleInt,
                                        hapticKind = if (!expandInactive) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                                        onClick = { showInactive = !showInactive },
                                    )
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
                        item(key = "inactive_rows_animated") {
                            val isReducedMotion = LocalToBusReducedMotion.current
                            val expandSpring = if (isExpressive) {
                                ExpressiveMotion.defaultSpatial<IntSize>()
                            } else {
                                LiquidGlassMotion.silkySpatial()
                            }
                            AnimatedVisibility(
                                visible = expandInactive,
                                enter = if (isReducedMotion) {
                                    EnterTransition.None
                                } else {
                                    expandVertically(animationSpec = expandSpring) + fadeIn(tween(180))
                                },
                                exit = if (isReducedMotion) {
                                    ExitTransition.None
                                } else {
                                    shrinkVertically(animationSpec = expandSpring) + fadeOut(tween(130))
                                },
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    inactiveRows.forEach { row ->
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

            val isExpressiveTile = ToBusThemeTokens.isExpressive
            val cs = MaterialTheme.colorScheme
            val fill = when {
                isExpressiveTile && isCurrentWidget -> cs.secondaryContainer
                isExpressiveTile && isFav -> cs.primaryContainer
                isCurrentWidget -> RegularSelectedFill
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
            val tileInt = remember(codeUpper) { MutableInteractionSource() }
            val currentFg = if (isExpressiveTile) cs.onSecondaryContainer else secondaryAccent
            val favFg = if (isExpressiveTile) cs.onPrimaryContainer else primaryAccent

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 60.dp)
                    .clip(WidgetPickerTileShape)
                    .background(fill, WidgetPickerTileShape)
                    .then(
                        if (isExpressiveTile) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = if (isCurrentWidget) 1.5.dp else 1.dp,
                                color = borderColor,
                                shape = WidgetPickerTileShape,
                            )
                        },
                    )
                    .glassInteractive(
                        interactionSource = tileInt,
                        hapticKind = LightHapticKind.SELECT_BUS,
                        onClick = { onSelectLine(codeUpper) },
                    )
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
                            isFav -> favFg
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
                                color = when {
                                    isExpressiveTile && isFav -> cs.onPrimaryContainer.copy(alpha = 0.85f)
                                    isExpressiveTile -> cs.primary
                                    else -> secondaryAccent.copy(alpha = 0.85f)
                                },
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
