package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.BuildConfig
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
import com.tobus.data.model.tr
import com.tobus.ui.components.ConfigBackupIcon
import com.tobus.ui.components.WidgetAnchorStopSelector
import com.tobus.ui.components.WidgetDirectionFilterSelector
import com.tobus.ui.components.WidgetFramingRadiusSelector
import com.tobus.ui.components.widgetCameraModeIcon
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowActiveFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import com.tobus.ui.viewmodel.ToBusUiState

@Composable
internal fun SettingsAdvancedSections(
    uiState: ToBusUiState,
    onSelectCameraMode: (WidgetCameraMode) -> Unit,
    onSelectWidgetAnchorStopId: (String?) -> Unit,
    onSelectWidgetFramingRadius: (WidgetFramingRadius) -> Unit,
    onSelectWidgetDirectionFilter: (WidgetDirectionFilter) -> Unit,
    onCaptureCurrentMapArea: () -> Unit,
    onToggleRouteInWidget: (Boolean) -> Unit,
    onToggleFavoriteStopsInWidget: (Boolean) -> Unit,
    onToggleHideInactiveInWidget: (Boolean) -> Unit,
    onSelectRefreshInterval: (RefreshInterval) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
    onSelectLivePollInterval: (LivePollInterval) -> Unit,
    onOpenHiddenDebugMenu: () -> Unit,
    onCheckUpdates: () -> Unit,
    onClearAppCaches: () -> Unit,
    onExportConfigBackup: () -> Unit = {},
    onImportConfigBackup: () -> Unit = {},
    onReportBug: () -> Unit,
    onOpenCredits: () -> Unit,
) {
    val settings = uiState.settings
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AccentIconBadge(
                    icon = ConfigBackupIcon,
                    accent = secondaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Backup configurazione", "Configuration backup"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = tr(
                            "Salva o ripristina preferiti, alert e impostazioni (.json)",
                            "Save or restore favorites, alerts & settings (.json)",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val exportInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .glassInteractive(exportInt, enableHoverScale = false, onClick = onExportConfigBackup)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("backup_export_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Esporta", "Export"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
                val importInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .glassInteractive(importInt, enableHoverScale = false, onClick = onImportConfigBackup)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .border(1.dp, GlassPillBorder, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("backup_import_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Importa", "Import"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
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
            .glassInteractive(creditsInt, enableHoverScale = false, onClick = onOpenCredits)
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
