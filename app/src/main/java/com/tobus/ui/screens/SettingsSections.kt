package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.components.CreditsAndLicensesDialog
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentOrange
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState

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
    onExportConfigBackup: () -> Unit = {},
    onImportConfigBackup: () -> Unit = {},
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
                                com.tobus.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(settings.selectedLine) &&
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

        SettingsAdvancedSections(
            uiState = uiState,
            onSelectCameraMode = onSelectCameraMode,
            onSelectWidgetAnchorStopId = onSelectWidgetAnchorStopId,
            onSelectWidgetFramingRadius = onSelectWidgetFramingRadius,
            onSelectWidgetDirectionFilter = onSelectWidgetDirectionFilter,
            onCaptureCurrentMapArea = onCaptureCurrentMapArea,
            onToggleRouteInWidget = onToggleRouteInWidget,
            onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
            onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
            onSelectRefreshInterval = onSelectRefreshInterval,
            onSelectDataSourceMode = onSelectDataSourceMode,
            onSelectLivePollInterval = onSelectLivePollInterval,
            onOpenHiddenDebugMenu = onOpenHiddenDebugMenu,
            onCheckUpdates = onCheckUpdates,
            onClearAppCaches = onClearAppCaches,
            onExportConfigBackup = onExportConfigBackup,
            onImportConfigBackup = onImportConfigBackup,
            onReportBug = onReportBug,
            onOpenCredits = { showCreditsDialog = true },
        )
    }
}
