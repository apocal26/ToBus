package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.model.DataSourceMode
import com.example.data.model.FavoriteStop
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LivePollInterval
import com.example.data.model.MapStyle
import com.example.data.model.RefreshInterval
import com.example.data.model.RouteColorPalette
import com.example.data.model.ArrivalScheduleCalculator
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.WidgetCameraMode
import com.example.data.model.WidgetDirectionFilter
import com.example.data.model.WidgetFramingRadius
import com.example.data.model.isTurinTramLine
import com.example.data.model.shortTurinPlaceName
import com.example.data.model.tr
import com.example.ui.components.CreditsAndLicensesDialog
import com.example.ui.components.WidgetAnchorStopSelector
import com.example.ui.components.WidgetDirectionFilterSelector
import com.example.ui.components.WidgetFramingRadiusSelector
import com.example.ui.components.widgetCameraModeIcon
import com.example.ui.glass.AccentIconBadge
import com.example.ui.glass.DirectionColorBadge
import com.example.ui.glass.GlassBand
import com.example.ui.glass.GlassCard
import com.example.ui.glass.GlassCircleIconButton
import com.example.ui.glass.LiquidGlassCheckbox
import com.example.ui.glass.LiquidGlassSwitch
import com.example.ui.glass.SlidingGlassSegmentedControl
import com.example.ui.glass.glassInteractive
import com.example.ui.icons.ToBusIcons
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.AccentOrange
import com.example.ui.theme.AccentRed
import com.example.ui.theme.GlassBandBorder
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowActiveBorder
import com.example.ui.theme.GlassRowActiveFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextHero
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusThemeTokens
import com.example.ui.theme.visualStyle
import com.example.ui.viewmodel.ToBusUiState

@Composable
internal fun WidgetControlsColumn(
    uiState: ToBusUiState,
    onOpenLinePicker: () -> Unit,
    onSelectMapStyle: (MapStyle) -> Unit,
    onSelectCameraMode: (WidgetCameraMode) -> Unit,
    onSelectWidgetFramingRadius: (WidgetFramingRadius) -> Unit = {},
    onSelectWidgetDirectionFilter: (WidgetDirectionFilter) -> Unit = {},
    onSelectWidgetAnchorStopId: (String?) -> Unit = {},
    onCaptureCurrentMapArea: () -> Unit,
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleRouteLine: (Boolean) -> Unit,
    onToggleStopsOnMap: (Boolean) -> Unit = {},
    onToggleDepotsOnMap: (Boolean) -> Unit = {},
    onToggleColorByDirection: (Boolean) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit = {},
    onToggleRouteInWidget: (Boolean) -> Unit = {},
    onToggleFavoriteStopsInWidget: (Boolean) -> Unit = {},
    onToggleHideInactiveInWidget: (Boolean) -> Unit,
    onToggleHideInactiveOnMap: (Boolean) -> Unit,
    onToggleShowServiceAlerts: (Boolean) -> Unit,
    onToggleNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onToggleNotifyAlertCategory: (ServiceAlertCategory) -> Unit = {},
    onToggleAllNotifyAlertCategories: (Boolean) -> Unit = {},
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
    onSelectLivePollInterval: (LivePollInterval) -> Unit,
    onSelectRefreshInterval: (RefreshInterval) -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onRemoveFavoriteStop: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onClearAppCaches: () -> Unit,
    onOpenHiddenDebugMenu: () -> Unit = {},
    onOpenArrivalAlerts: () -> Unit = {},
    onReportBug: () -> Unit = {},
) {
    val settings = uiState.settings
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    var showCreditsDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreditsDialog) {
        CreditsAndLicensesDialog(
            githubRepoSlug = uiState.githubRepoSlug,
            onDismiss = { showCreditsDialog = false },
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // ═══════════════════════════════════════════════════════════════════════
        // 1. LINEA E FERMATE PREFERITE
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("LINEA E PREFERITI", "LINE & FAVORITES"),
            icon = ToBusIcons.vehicleForLine(settings.selectedLine),
            accent = primaryAccent,
            trailingBadge = if (uiState.favoriteStops.isNotEmpty()) "${uiState.favoriteStops.size}/6 ${tr("fermate", "stops")}" else null,
        ) {
            // Active line picker card
            val lineInt = remember { MutableInteractionSource() }
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .glassInteractive(lineInt, onClick = onOpenLinePicker)
                    .testTag("studio_change_line_row"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccentIconBadge(
                        icon = ToBusIcons.vehicleForLine(settings.selectedLine),
                        accent = primaryAccent,
                        size = 44.dp,
                        iconSize = 22.dp,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.hasSelectedLine) {
                                tr("Linea ${settings.selectedLine}", "Line ${settings.selectedLine}")
                            } else {
                                tr("Nessuna linea selezionata", "No line selected")
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        val spatialById = remember(uiState.lineVehicles, uiState.routePatterns) {
                            uiState.lineVehicles.associate { bus ->
                                bus.vehicleId to GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                            }
                        }
                        val activeReliableCount = remember(uiState.lineVehicles, spatialById, uiState.nowMillis) {
                            uiState.lineVehicles.count { bus ->
                                val spatial = spatialById[bus.vehicleId]
                                    ?: GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                                GttFleetAnalyzer.assessWithSpatial(bus, spatial, uiState.nowMillis).isReliableLive
                            }
                        }
                        val isSelectedTram = isTurinTramLine(settings.selectedLine)
                        Text(
                            text = when {
                                !settings.hasSelectedLine -> tr("Scegli una linea per iniziare", "Choose a line to get started")
                                com.example.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(settings.selectedLine) &&
                                    uiState.lineVehicles.isEmpty() ->
                                    tr(
                                        "La linea ${settings.selectedLine} non viene tracciata in tempo reale",
                                        "Line ${settings.selectedLine} is not tracked in real time",
                                    )
                                uiState.lineVehicles.isEmpty() ->
                                    if (isSelectedTram) tr("Nessun tram attivo ora", "No active trams now") else tr("Nessun mezzo attivo ora", "No active buses now")
                                activeReliableCount == 0 -> "${uiState.lineVehicles.size} ${tr("in deposito o fermi", "in depot or stopped")} · ${uiState.onlineSourcesCount} ${tr("fonti", "sources")}"
                                activeReliableCount == 1 ->
                                    "${if (isSelectedTram) tr("1 tram attivo", "1 active tram") else tr("1 pullman attivo", "1 active bus")} · ${uiState.onlineSourcesCount} ${tr("fonti", "sources")}"
                                else ->
                                    "$activeReliableCount ${if (isSelectedTram) tr("tram attivi", "active trams") else tr("pullman attivi", "active buses")} · ${uiState.onlineSourcesCount} ${tr("fonti", "sources")}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .background(GlassPillFill, RoundedCornerShape(999.dp))
                            .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (settings.hasSelectedLine) tr("Cambia", "Change") else tr("Scegli", "Choose"),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tr("Fermate preferite", "Favorite stops"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                if (uiState.favoriteStops.isNotEmpty()) {
                    Text(
                        text = "${uiState.favoriteStops.size}/6",
                        style = MaterialTheme.typography.labelMedium,
                        color = primaryAccent,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (uiState.favoriteStops.isEmpty()) {
                Text(
                    text = tr(
                        "Tocca una fermata sulla mappa e premi ★ per salvarla e usarla nel widget Fermate Live.",
                        "Tap a stop on the map and press ★ to save it and use it in the Live Stops widget.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    uiState.favoriteStops.forEach { fav ->
                        val openInt = remember(fav.stopId) { MutableInteractionSource() }
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassInteractive(openInt, enableHoverScale = false) { onOpenFavoriteStop(fav) }
                                .background(GlassRowFill, shape)
                                .border(1.dp, GlassRowBorder, shape)
                                .padding(start = 10.dp, top = 8.dp, end = 6.dp, bottom = 8.dp)
                                .testTag("studio_fav_stop_${fav.stopId}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AccentIconBadge(
                                icon = Icons.Rounded.Place,
                                accent = primaryAccent,
                                size = 34.dp,
                                iconSize = 17.dp,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = shortTurinPlaceName(fav.name),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val favAccent = if (settings.colorByDirection && fav.directionId == 1) {
                                    Color(settings.routeColorPalette.secondaryArgb)
                                } else {
                                    Color(settings.routeColorPalette.primaryArgb)
                                }
                                val favTerminus = fav.terminusName?.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = tr("Linea ${fav.lineCode}", "Line ${fav.lineCode}"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSubtitle,
                                    )
                                    if (favTerminus != null) {
                                        DirectionColorBadge(
                                            label = favTerminus,
                                            accent = favAccent,
                                            prefix = "→",
                                        )
                                    }
                                }
                            }
                            GlassCircleIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = tr("Rimuovi fermata preferita", "Remove favorite stop"),
                                onClick = { onRemoveFavoriteStop(fav.stopId) },
                                modifier = Modifier.testTag("remove_fav_stop_${fav.stopId}"),
                            )
                        }
                    }
                }
            }
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 2. MAPPA (solo opzioni dedicate alla mappa interattiva)
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("MAPPA", "MAP"),
            icon = ToBusIcons.MapRounded,
            accent = secondaryAccent,
        ) {
            GlassToggleRow(
                title = tr("Percorso linea", "Route line"),
                subtitle = tr("Mostra il tracciato GTT sotto ai mezzi", "Show the GTT route line under buses"),
                icon = ToBusIcons.MapRounded,
                iconAccent = secondaryAccent,
                checked = settings.showRouteLine,
                onCheckedChange = onToggleRouteLine,
                testTag = "toggle_route_line",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Pallini delle fermate", "Stop markers"),
                subtitle = tr("Mostra le fermate lungo il percorso", "Show stops along the route"),
                icon = Icons.Rounded.Place,
                iconAccent = secondaryAccent,
                checked = settings.showStopsOnMap,
                onCheckedChange = onToggleStopsOnMap,
                testTag = "toggle_stops_on_map",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Depositi GTT sulla mappa", "GTT depots on map"),
                subtitle = tr("Evidenzia i piazzali e depositi GTT di Torino", "Highlight Turin GTT yards and depots"),
                icon = ToBusIcons.DirectionsBus,
                iconAccent = primaryAccent,
                checked = settings.showDepotsOnMap,
                onCheckedChange = onToggleDepotsOnMap,
                testTag = "toggle_depots_on_map",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Numero vettura sui mezzi", "Fleet numbers on vehicles"),
                subtitle = tr("Mostra la matricola GTT sulla mappa interattiva", "Show GTT fleet ID on the interactive map"),
                icon = ToBusIcons.vehicleForLine(settings.selectedLine),
                iconAccent = secondaryAccent,
                checked = settings.showVehicleLabels,
                onCheckedChange = onToggleVehicleLabels,
                testTag = "toggle_vehicle_labels",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Nascondi mezzi fermi", "Hide inactive vehicles"),
                subtitle = tr("Esclude dalla mappa mezzi in deposito o con GPS vecchio", "Hide vehicles in depot or with stale GPS from the map"),
                icon = ToBusIcons.MyLocation,
                iconAccent = secondaryAccent,
                checked = settings.hideInactiveOnMap,
                onCheckedChange = onToggleHideInactiveOnMap,
                testTag = "toggle_hide_inactive_map",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Schermo sempre acceso", "Keep screen on"),
                subtitle = tr("Evita lo spegnimento mentre aspetti il mezzo", "Prevent screen timeout while waiting"),
                icon = ToBusIcons.AutoAwesome,
                iconAccent = secondaryAccent,
                checked = settings.keepScreenOn,
                onCheckedChange = onToggleKeepScreenOn,
                testTag = "toggle_keep_screen_on",
            )
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 3. ASPETTO E TEMA (stile basemap e colori direzione)
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("ASPETTO E TEMA", "APPEARANCE & THEME"),
            icon = ToBusIcons.AutoAwesome,
            accent = primaryAccent,
        ) {
            Text(
                text = tr("Stile mappa", "Map style"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = tr("Tema grafico della mappa nell'app e nei widget.", "Map visual theme in the app and Home widgets."),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            Spacer(modifier = Modifier.height(10.dp))
            val styles = MapStyle.entries
            SlidingGlassSegmentedControl(
                items = styles,
                selectedIndex = styles.indexOf(settings.mapStyle),
                labelProvider = { it.labelIt },
                onSelect = { _, item -> onSelectMapStyle(item) },
                tagPrefix = "map_style",
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            RoutePalettePickerRow(
                selected = settings.routeColorPalette,
                onSelect = onSelectRouteColorPalette,
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(4.dp))

            val dir0Short = uiState.terminusForDirection(0)?.let(::shortTurinPlaceName)
            val dir1Short = uiState.terminusForDirection(1)?.let(::shortTurinPlaceName)
            DirectionColorsToggleRow(
                dir0Name = dir0Short,
                dir1Name = dir1Short,
                palette = settings.routeColorPalette,
                checked = settings.colorByDirection,
                onCheckedChange = onToggleColorByDirection,
            )
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 4. NOTIFICHE E AVVISI
        // ═══════════════════════════════════════════════════════════════════════
        val totalCategories = ServiceAlertCategory.entries.size
        val activeCategoriesCount = settings.notifyAlertCategories.size
        SettingsSection(
            title = tr("NOTIFICHE E AVVISI", "NOTIFICATIONS & ALERTS"),
            icon = ToBusIcons.NotificationsActive,
            accent = AccentOrange,
            trailingBadge = when {
                !settings.notifyFavoriteLineAlerts -> null
                activeCategoriesCount == totalCategories -> tr("Tutte", "All")
                activeCategoriesCount == 0 -> tr("Nessuna", "None")
                else -> "$activeCategoriesCount/$totalCategories ${tr("tipi", "types")}"
            },
        ) {
            val favLinesPreview = if (uiState.favoriteLines.isEmpty()) {
                tr(
                    "Aggiungi almeno una linea ai preferiti (★) per ricevere notifiche",
                    "Add at least one favorite line (★) to receive notifications",
                )
            } else {
                val head = uiState.favoriteLines.take(5).joinToString(", ")
                val suffix = if (uiState.favoriteLines.size > 5) "…" else ""
                tr(
                    "Solo nuovi avvisi per $head$suffix (senza ripetizioni)",
                    "Only new alerts for $head$suffix (no duplicates)",
                )
            }
            GlassToggleRow(
                title = tr("Notifiche linee preferite", "Favorite line notifications"),
                subtitle = favLinesPreview,
                icon = ToBusIcons.NotificationsActive,
                iconAccent = primaryAccent,
                checked = settings.notifyFavoriteLineAlerts,
                onCheckedChange = onToggleNotifyFavoriteLineAlerts,
                testTag = "toggle_notify_favorite_alerts",
            )
            AnimatedVisibility(visible = settings.notifyFavoriteLineAlerts) {
                NotifyAlertCategoriesChecklist(
                    selectedCategories = settings.notifyAlertCategories,
                    onToggleCategory = onToggleNotifyAlertCategory,
                    onToggleAll = onToggleAllNotifyAlertCategories,
                )
            }
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Avvisi e deviazioni GTT", "GTT alerts & diversions"),
                subtitle = tr("Mostra il pulsante avvisi in mappa e controlla le deviazioni", "Show the alerts button on the map and monitor diversions"),
                icon = ToBusIcons.WarningAmber,
                iconAccent = AccentOrange,
                checked = settings.showServiceAlerts,
                onCheckedChange = onToggleShowServiceAlerts,
                testTag = "toggle_service_alerts",
            )
            SettingsRowDivider()
            val enabledArrivalRules = uiState.stopArrivalAlertRules.count { it.enabled }
            val hasLiveTracking = uiState.activeLiveAlertRuleIds.isNotEmpty()
            val nextArrivalLabel = remember(uiState.stopArrivalAlertRules) {
                ArrivalScheduleCalculator.formatNextTriggerLabel(
                    rules = uiState.stopArrivalAlertRules,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            val arrivalAlertsSubtitle = when {
                hasLiveTracking -> tr(
                    "Live Update attiva ora · tocca per gestire",
                    "Live Update active now · tap to manage",
                )
                enabledArrivalRules == 0 -> tr(
                    "Avvisi programmati Live GPS per le tue fermate",
                    "Scheduled Live GPS arrival alerts for your stops",
                )
                nextArrivalLabel != null -> tr(
                    "$enabledArrivalRules attivi · prossimo $nextArrivalLabel",
                    "$enabledArrivalRules active · next $nextArrivalLabel",
                )
                else -> tr(
                    "$enabledArrivalRules avvisi attivi",
                    "$enabledArrivalRules active alerts",
                )
            }
            val arrivalAlertsInt = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .glassInteractive(arrivalAlertsInt, onClick = onOpenArrivalAlerts)
                    .padding(vertical = 8.dp)
                    .testTag("settings_open_arrival_alerts_row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.vehicleForLine(settings.selectedLine),
                    accent = if (hasLiveTracking) AccentEmerald else secondaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Avvisi di arrivo", "Arrival alerts"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = arrivalAlertsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasLiveTracking) AccentEmerald else TextSubtitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = tr("Apri avvisi di arrivo", "Open arrival alerts"),
                    tint = TextSubtitle,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 5. WIDGET HOME (inquadratura, filtri widget e frequenza aggiornamento)
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("WIDGET HOME", "HOME WIDGETS"),
            icon = ToBusIcons.Widgets,
            accent = secondaryAccent,
        ) {
            Text(
                text = tr("Inquadratura mappa", "Map framing"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetCameraMode.entries.forEach { mode ->
                    val isSelected = settings.cameraMode == mode
                    val interaction = remember { MutableInteractionSource() }
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .glassInteractive(interaction) { onSelectCameraMode(mode) }
                            .background(if (isSelected) GlassRowActiveFill else GlassRowFill, shape)
                            .border(
                                1.dp,
                                if (isSelected) secondaryAccent.copy(alpha = 0.50f) else GlassRowBorder,
                                shape,
                            )
                            .padding(12.dp)
                            .testTag("camera_mode_${mode.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentIconBadge(
                            icon = widgetCameraModeIcon(mode),
                            accent = if (isSelected) secondaryAccent else TextSubtitle,
                            size = 36.dp,
                            iconSize = 18.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.labelIt,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = mode.descriptionIt,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSubtitle,
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = settings.cameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        WidgetAnchorStopSelector(
                            lineCode = settings.selectedLine,
                            favoriteStops = uiState.favoriteStops,
                            selectedStopId = settings.widgetAnchorStopId,
                            directionFilter = settings.widgetDirectionFilter,
                            colorByDirection = settings.colorByDirection,
                            palette = settings.routeColorPalette,
                            onSelectStopId = onSelectWidgetAnchorStopId,
                            tagPrefix = "studio_anchor_stop",
                        )
                        WidgetFramingRadiusSelector(
                            selectedRadius = settings.widgetFramingRadius,
                            onSelectRadius = onSelectWidgetFramingRadius,
                            tagPrefix = "studio_framing_radius",
                        )
                    }
                }

                AnimatedVisibility(visible = settings.cameraMode == WidgetCameraMode.AROUND_ME) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WidgetFramingRadiusSelector(
                            selectedRadius = settings.widgetFramingRadius,
                            onSelectRadius = onSelectWidgetFramingRadius,
                            tagPrefix = "studio_framing_radius",
                        )
                        Text(
                            text = tr(
                                "Usa l'ultima posizione nota a Torino (senza GPS continuo in background). Se non disponibile mostra tutta la linea.",
                                "Uses your last known Turin position (no continuous background GPS). Falls back to the whole line if unavailable.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }
                }

                if (settings.cameraMode == WidgetCameraMode.FIXED_AREA) {
                    val capInt = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .glassInteractive(capInt, onClick = onCaptureCurrentMapArea)
                            .testTag("capture_map_area_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = GlassPillFill,
                        border = BorderStroke(1.dp, GlassPillBorder),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.CropFree,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("Usa inquadratura attuale della Mappa", "Use current Map area"),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            WidgetDirectionFilterSelector(
                selectedFilter = settings.widgetDirectionFilter,
                dir0Name = uiState.terminusForDirection(0),
                dir1Name = uiState.terminusForDirection(1),
                colorByDirection = settings.colorByDirection,
                palette = settings.routeColorPalette,
                onSelectFilter = onSelectWidgetDirectionFilter,
                tagPrefix = "studio_widget_direction",
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(4.dp))

            GlassToggleRow(
                title = tr("Percorso nel widget", "Route line in widget"),
                subtitle = tr("Disegna il tracciato della linea nella mappa del widget", "Draw the route path inside the widget map"),
                icon = ToBusIcons.MapRounded,
                iconAccent = secondaryAccent,
                checked = settings.showRouteInWidget,
                onCheckedChange = onToggleRouteInWidget,
                testTag = "toggle_route_in_widget",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Fermate preferite nel widget", "Favorite stops in widget"),
                subtitle = tr("Mostra i segnaposto delle tue fermate ★ nel widget", "Show markers for your ★ favorite stops in the widget"),
                icon = Icons.Rounded.Place,
                iconAccent = primaryAccent,
                checked = settings.showFavoriteStopsInWidget,
                onCheckedChange = onToggleFavoriteStopsInWidget,
                testTag = "toggle_fav_stops_widget",
            )
            SettingsRowDivider()
            GlassToggleRow(
                title = tr("Nascondi mezzi fermi nel widget", "Hide inactive vehicles in widget"),
                subtitle = tr("Esclude dal widget mezzi in deposito o con GPS vecchio", "Hide vehicles in depot or with stale GPS from the widget"),
                icon = ToBusIcons.Widgets,
                iconAccent = secondaryAccent,
                checked = settings.hideInactiveInWidget,
                onCheckedChange = onToggleHideInactiveInWidget,
                testTag = "toggle_hide_inactive_widget",
            )

            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = tr("Aggiornamento automatico", "Auto refresh"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = tr(
                    "Intervallo di aggiornamento in background dei widget sulla Home.",
                    "Background refresh interval for Home Screen widgets.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            Spacer(modifier = Modifier.height(8.dp))
            val intervals = RefreshInterval.entries
            SlidingGlassSegmentedControl(
                items = intervals,
                selectedIndex = intervals.indexOf(settings.refreshInterval),
                labelProvider = { it.labelIt },
                onSelect = { _, item -> onSelectRefreshInterval(item) },
                tagPrefix = "refresh_interval",
            )
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 6. DATI LIVE E PRESTAZIONI
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("DATI E PRESTAZIONI", "DATA & PERFORMANCE"),
            icon = ToBusIcons.Sensors,
            accent = AccentEmerald,
            trailingBadge = if (settings.dataSourceMode.isFixed) tr("Fissa", "Fixed") else "Auto",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Fonte dati live", "Live data source"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = if (settings.dataSourceMode.isFixed) {
                            tr("Fonte fissa · nessun fallback automatico", "Fixed source · no automatic fallback")
                        } else {
                            tr("Multi-fonte intelligente con fallback", "Smart multi-source with automatic fallback")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            val modes = DataSourceMode.entries
            SlidingGlassSegmentedControl(
                items = modes,
                selectedIndex = modes.indexOf(settings.dataSourceMode).coerceAtLeast(0),
                labelProvider = { it.shortLabelIt },
                onSelect = { _, item -> onSelectDataSourceMode(item) },
                tagPrefix = "data_source_mode",
            )
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(14.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = settings.dataSourceMode.descriptionIt,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextBody,
                )
                val vehicleStatuses = remember(uiState.sourceStatuses) {
                    uiState.sourceStatuses.filter {
                        it.id == "mato_live" || it.id == "gtt_official" || it.id == "busone_proxy"
                    }
                }
                if (vehicleStatuses.isNotEmpty()) {
                    HorizontalDivider(color = GlassBandBorder)
                    vehicleStatuses.forEach { st ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        color = if (st.isOnline) AccentEmerald else AccentRed,
                                        shape = CircleShape,
                                    ),
                            )
                            Text(
                                text = st.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = st.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSubtitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.BatterySaver,
                    accent = AccentEmerald,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Frequenza mappa live", "Live map poll rate"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = tr("Bilancia reattività in app e autonomia della batteria.", "Balance in-app responsiveness and battery life."),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            val liveIntervals = LivePollInterval.entries
            SlidingGlassSegmentedControl(
                items = liveIntervals,
                selectedIndex = liveIntervals.indexOf(settings.livePollInterval).coerceAtLeast(0),
                labelProvider = { it.labelIt },
                onSelect = { _, item -> onSelectLivePollInterval(item) },
                tagPrefix = "live_poll_interval",
            )
        }

        // ═══════════════════════════════════════════════════════════════════════
        // 7. APP E MANUTENZIONE (aggiornamenti, repo GitHub, cache & debug nascosto)
        // ═══════════════════════════════════════════════════════════════════════
        SettingsSection(
            title = tr("APP E MANUTENZIONE", "APP & MAINTENANCE"),
            icon = ToBusIcons.SystemUpdate,
            accent = TextSubtitle,
            trailingBadge = "v${BuildConfig.VERSION_NAME}",
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.SystemUpdate,
                    accent = secondaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                var versionTapCount by remember { mutableIntStateOf(0) }
                var lastVersionTapMillis by remember { mutableLongStateOf(0L) }
                val silentVersionInteraction = remember { MutableInteractionSource() }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = silentVersionInteraction,
                            indication = null,
                        ) {
                            val now = System.currentTimeMillis()
                            val nextCount = if (now - lastVersionTapMillis <= 1_800L) versionTapCount + 1 else 1
                            lastVersionTapMillis = now
                            if (nextCount >= 7) {
                                versionTapCount = 0
                                onOpenHiddenDebugMenu()
                            } else {
                                versionTapCount = nextCount
                            }
                        },
                ) {
                    Text(
                        text = tr("Aggiornamenti app", "App updates"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "v${BuildConfig.VERSION_NAME} · ${uiState.githubRepoSlug.ifBlank { BuildConfig.GITHUB_REPO }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val checkInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(checkInt, enableHoverScale = false, onClick = onCheckUpdates)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("check_updates_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (uiState.isCheckingUpdate) tr("Controllo…", "Checking…") else tr("Controlla", "Check"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = Icons.Rounded.Delete,
                    accent = primaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Cache percorsi e linee", "Routes & lines cache"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = tr("Ricarica tracciati e fermate GTT aggiornati", "Reload updated GTT routes and stops"),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                val clearInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(clearInt, enableHoverScale = false, onClick = onClearAppCaches)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("clear_cache_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Svuota", "Clear"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.WarningAmber,
                    accent = secondaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Hai riscontrato un problema?", "Found a problem?"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = tr("Invia a tobus.support@gmail.com o GitHub", "Send to tobus.support@gmail.com or GitHub"),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                val reportInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .glassInteractive(reportInt, enableHoverScale = false, onClick = onReportBug)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("report_bug_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Segnala", "Report"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
            }
        }

        val creditsInt = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .glassInteractive(creditsInt, enableHoverScale = false) { showCreditsDialog = true }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("settings_credits_button"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = TextSubtitle,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = tr("Crediti, fonti dati e licenze", "Credits, data sources & licenses"),
                style = MaterialTheme.typography.labelSmall,
                color = TextSubtitle,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = TextSubtitle,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/**
 * Distinct visual chapter container with an exterior eyebrow category header,
 * accent micro-badge, fading hairline rule, and an enclosed Liquid Glass band.
 */
@Composable
private fun SettingsSection(
    title: String,
    icon: ImageVector,
    accent: Color,
    trailingBadge: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(accent.copy(alpha = 0.16f), CircleShape)
                    .border(1.dp, accent.copy(alpha = 0.34f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                ),
                color = if (accent == TextSubtitle) TextPrimary else accent,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.28f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            if (trailingBadge != null) {
                Box(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                        .border(1.dp, accent.copy(alpha = 0.32f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = trailingBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (accent == TextSubtitle) TextBody else accent,
                        maxLines = 1,
                    )
                }
            }
        }

        GlassBand(content = content)
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 46.dp),
        color = GlassBandBorder,
    )
}

@Composable
private fun GlassToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconAccent: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    val interaction = remember { MutableInteractionSource() }
    val activeAccent = if (checked) iconAccent else TextSubtitle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassInteractive(interaction, enableHoverScale = false) { onCheckedChange(!checked) }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    color = if (checked) iconAccent.copy(alpha = 0.15f) else Color(0x12FFFFFF),
                    shape = RoundedCornerShape(11.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (checked) iconAccent.copy(alpha = 0.34f) else GlassRowBorder,
                    shape = RoundedCornerShape(11.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = activeAccent,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun RoutePalettePickerRow(
    selected: RouteColorPalette,
    onSelect: (RouteColorPalette) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = tr("Colori interfaccia, linee e widget", "App, route & widget colors"),
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = tr("Tonalità di interfaccia, percorsi, fermate e widget.", "Color theme for interface, routes, stops and widgets."),
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RouteColorPalette.entries.forEach { palette ->
                val isSelected = palette == selected
                val primaryColor = Color(palette.primaryArgb)
                val secondaryColor = Color(palette.secondaryArgb)
                val interaction = remember(palette.id) { MutableInteractionSource() }
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .glassInteractive(interaction, enableHoverScale = false) { onSelect(palette) }
                        .background(if (isSelected) GlassRowActiveFill else GlassRowFill, shape)
                        .border(
                            width = if (isSelected) 1.25.dp else 1.dp,
                            color = if (isSelected) primaryColor.copy(alpha = 0.75f) else GlassRowBorder,
                            shape = shape,
                        )
                        .padding(horizontal = 6.dp, vertical = 9.dp)
                        .testTag("route_palette_${palette.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .background(primaryColor, CircleShape)
                                .border(1.dp, Color.White.copy(alpha = if (isSelected) 0.72f else 0.30f), CircleShape),
                        )
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .background(secondaryColor, CircleShape)
                                .border(1.dp, Color.White.copy(alpha = if (isSelected) 0.72f else 0.30f), CircleShape),
                        )
                    }
                    Text(
                        text = palette.labelIt,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) TextPrimary else TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DirectionColorsToggleRow(
    dir0Name: String?,
    dir1Name: String?,
    palette: RouteColorPalette,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val primaryColor = Color(palette.primaryArgb)
    val secondaryColor = Color(palette.secondaryArgb)
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassInteractive(interaction, enableHoverScale = false) { onCheckedChange(!checked) }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(
                    color = if (checked) primaryColor.copy(alpha = 0.15f) else Color(0x12FFFFFF),
                    shape = RoundedCornerShape(11.dp),
                )
                .border(
                    width = 1.dp,
                    color = if (checked) primaryColor.copy(alpha = 0.34f) else GlassRowBorder,
                    shape = RoundedCornerShape(11.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = if (checked) primaryColor else TextSubtitle,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = tr("Colori per direzione", "Color by direction"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            if (dir0Name != null && dir1Name != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DirectionColorBadge(
                        label = dir0Name,
                        accent = primaryColor,
                    )
                    DirectionColorBadge(
                        label = dir1Name,
                        accent = secondaryColor,
                    )
                }
            } else {
                Text(
                    text = tr("Colori distinti per i due capolinea", "Distinct colors for the two directions"),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag("toggle_color_direction"),
        )
    }
}

@Composable
private fun NotifyAlertCategoriesChecklist(
    selectedCategories: Set<ServiceAlertCategory>,
    onToggleCategory: (ServiceAlertCategory) -> Unit,
    onToggleAll: (Boolean) -> Unit,
) {
    val allCategories = ServiceAlertCategory.entries
    val allSelected = selectedCategories.size == allCategories.size
    val partiallySelected = selectedCategories.isNotEmpty() && !allSelected
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 10.dp)
            .background(GlassRowFill, shape)
            .border(1.dp, GlassRowBorder, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        // Master "Tutte le categorie" glass checkbox row
        val allInt = remember { MutableInteractionSource() }
        val primaryAccent = ToBusThemeTokens.primaryAccent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .glassInteractive(allInt, enableHoverScale = false) { onToggleAll(!allSelected) }
                .padding(horizontal = 2.dp)
                .testTag("notify_cat_all"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LiquidGlassCheckbox(
                checked = allSelected,
                indeterminate = partiallySelected,
                onCheckedChange = null,
                accentColor = primaryAccent,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = tr("Tutte le categorie", "All categories"),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .background(
                        color = if (selectedCategories.isEmpty()) {
                            AccentOrange.copy(alpha = 0.14f)
                        } else {
                            primaryAccent.copy(alpha = 0.14f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = if (selectedCategories.isEmpty()) {
                            AccentOrange.copy(alpha = 0.35f)
                        } else {
                            primaryAccent.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${selectedCategories.size}/${allCategories.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selectedCategories.isEmpty()) AccentOrange else primaryAccent,
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            color = GlassBandBorder,
        )

        allCategories.forEach { category ->
            val isChecked = category in selectedCategories
            val style = category.visualStyle()
            val rowInt = remember(category.id) { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(rowInt, enableHoverScale = false) { onToggleCategory(category) }
                    .padding(horizontal = 2.dp)
                    .testTag("notify_cat_${category.id}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassCheckbox(
                    checked = isChecked,
                    onCheckedChange = null,
                    accentColor = style.accent,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(
                            color = if (isChecked) style.accent else style.accent.copy(alpha = 0.35f),
                            shape = CircleShape,
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = category.filterLabelIt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isChecked) TextPrimary else TextSubtitle,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (selectedCategories.isEmpty()) {
            Text(
                text = tr(
                    "Seleziona almeno un tipo di avviso per ricevere notifiche.",
                    "Select at least one alert type to receive notifications.",
                ),
                style = MaterialTheme.typography.labelSmall,
                color = AccentOrange,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}
