package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.BuildConfig
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.tr
import com.tobus.ui.components.ConfigBackupIcon
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.ExpressiveSquircleShape
import com.tobus.ui.expressive.expressiveGroupedShape
import androidx.compose.animation.core.snap
import androidx.compose.ui.draw.clip
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LiquidGlassMotion
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassBandBorder
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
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
    onReplayOnboarding: () -> Unit = {},
    widgetShowcaseContent: (@Composable () -> Unit)? = null,
) {
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    HomeWidgetsSettingsSection(
        uiState = uiState,
        onToggleRouteInWidget = onToggleRouteInWidget,
        onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
        onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
        onSelectRefreshInterval = onSelectRefreshInterval,
        widgetShowcaseContent = widgetShowcaseContent,
    )

    AdvancedSettingsSection(
        uiState = uiState,
        showAdvanced = showAdvanced,
        onToggleAdvanced = { showAdvanced = !showAdvanced },
        onSelectDataSourceMode = onSelectDataSourceMode,
        onSelectLivePollInterval = onSelectLivePollInterval,
        onClearAppCaches = onClearAppCaches,
    )

    AppBackupSupportSettingsSection(
        uiState = uiState,
        onOpenHiddenDebugMenu = onOpenHiddenDebugMenu,
        onCheckUpdates = onCheckUpdates,
        onExportConfigBackup = onExportConfigBackup,
        onImportConfigBackup = onImportConfigBackup,
        onReportBug = onReportBug,
        onReplayOnboarding = onReplayOnboarding,
    )

    SettingsCreditsFooter(onOpenCredits = onOpenCredits)
}

internal fun LazyListScope.settingsAdvancedItems(
    uiState: ToBusUiState,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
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
    onReplayOnboarding: () -> Unit = {},
    itemWrapper: (@Composable (@Composable () -> Unit) -> Unit) = { content -> content() },
    widgetShowcaseContent: (@Composable () -> Unit)? = null,
) {
    item(key = "settings_section_widgets", contentType = "settings_section") {
        itemWrapper {
            HomeWidgetsSettingsSection(
                uiState = uiState,
                onToggleRouteInWidget = onToggleRouteInWidget,
                onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                onSelectRefreshInterval = onSelectRefreshInterval,
                widgetShowcaseContent = widgetShowcaseContent,
            )
        }
    }

    item(key = "settings_section_advanced", contentType = "settings_section") {
        itemWrapper {
            AdvancedSettingsSection(
                uiState = uiState,
                showAdvanced = showAdvanced,
                onToggleAdvanced = onToggleAdvanced,
                onSelectDataSourceMode = onSelectDataSourceMode,
                onSelectLivePollInterval = onSelectLivePollInterval,
                onClearAppCaches = onClearAppCaches,
            )
        }
    }

    item(key = "settings_section_backup_support", contentType = "settings_section") {
        itemWrapper {
            AppBackupSupportSettingsSection(
                uiState = uiState,
                onOpenHiddenDebugMenu = onOpenHiddenDebugMenu,
                onCheckUpdates = onCheckUpdates,
                onExportConfigBackup = onExportConfigBackup,
                onImportConfigBackup = onImportConfigBackup,
                onReportBug = onReportBug,
                onReplayOnboarding = onReplayOnboarding,
            )
        }
    }

    item(key = "settings_credits_footer", contentType = "settings_footer") {
        itemWrapper {
            SettingsCreditsFooter(onOpenCredits = onOpenCredits)
        }
    }
}

@Composable
internal fun HomeWidgetsSettingsSection(
    uiState: ToBusUiState,
    onToggleRouteInWidget: (Boolean) -> Unit,
    onToggleFavoriteStopsInWidget: (Boolean) -> Unit,
    onToggleHideInactiveInWidget: (Boolean) -> Unit,
    onSelectRefreshInterval: (RefreshInterval) -> Unit,
    widgetShowcaseContent: (@Composable () -> Unit)? = null,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 4. WIDGET HOME (anteprima opzionale su smartphone + opzioni globali)
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("WIDGET HOME", "HOME WIDGETS"),
        icon = ToBusIcons.Widgets,
        accent = secondaryAccent,
    ) {
        if (widgetShowcaseContent != null) {
            widgetShowcaseContent()
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(14.dp))
        }

        Text(
            text = tr("Frequenza aggiornamento widget", "Widget refresh rate"),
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
        Spacer(modifier = Modifier.height(10.dp))
        val intervals = RefreshInterval.entries
        SlidingGlassSegmentedControl(
            items = intervals,
            selectedIndex = intervals.indexOf(settings.refreshInterval),
            labelProvider = { it.labelIt },
            onSelect = { _, item -> onSelectRefreshInterval(item) },
            tagPrefix = "refresh_interval",
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = GlassBandBorder)
        Spacer(modifier = Modifier.height(if (isExpressive) 12.dp else 4.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
        ) {
            GlassToggleRow(
                title = tr("Percorso nel widget", "Route line in widget"),
                subtitle = tr("Disegna il tracciato della linea nella mappa del widget", "Draw the route path inside the widget map"),
                icon = ToBusIcons.MapRounded,
                iconAccent = secondaryAccent,
                checked = settings.showRouteInWidget,
                onCheckedChange = onToggleRouteInWidget,
                testTag = "toggle_route_in_widget",
                restingShape = expressiveGroupedShape(0, 3, outerRadius = 24.dp, innerRadius = 6.dp),
            )
            if (!isExpressive) SettingsRowDivider()
            GlassToggleRow(
                title = tr("Fermate preferite nel widget", "Favorite stops in widget"),
                subtitle = tr("Mostra i segnaposto delle tue fermate ★ nel widget", "Show markers for your ★ favorite stops in the widget"),
                icon = Icons.Rounded.Place,
                iconAccent = primaryAccent,
                checked = settings.showFavoriteStopsInWidget,
                onCheckedChange = onToggleFavoriteStopsInWidget,
                testTag = "toggle_fav_stops_widget",
                restingShape = expressiveGroupedShape(1, 3, outerRadius = 24.dp, innerRadius = 6.dp),
            )
            if (!isExpressive) SettingsRowDivider()
            GlassToggleRow(
                title = tr("Nascondi mezzi fermi nei widget", "Hide inactive vehicles in widgets"),
                subtitle = tr("Esclude dal widget mezzi in deposito o fermi", "Hide vehicles in depot or stopped from the widget"),
                icon = ToBusIcons.Widgets,
                iconAccent = secondaryAccent,
                checked = settings.hideInactiveInWidget,
                onCheckedChange = onToggleHideInactiveInWidget,
                testTag = "toggle_hide_inactive_widget",
                restingShape = expressiveGroupedShape(2, 3, outerRadius = 24.dp, innerRadius = 6.dp),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = GlassBandBorder)
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (widgetShowcaseContent != null) {
                tr(
                    "Linea, direzione e inquadratura si scelgono per ogni singolo widget quando lo aggiungi da questa sezione o direttamente dalla schermata Home.",
                    "Line, direction and framing are configured individually for each widget when adding it from this section or directly from your Home screen.",
                )
            } else {
                tr(
                    "Linea, direzione e inquadratura si scelgono per ogni singolo widget quando lo aggiungi dal pannello Anteprima Widget o direttamente dalla schermata Home.",
                    "Line, direction and framing are configured individually for each widget when adding it from the Widget Preview panel or directly from your Home screen.",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextSubtitle,
        )
    }
}

@Composable
internal fun AdvancedSettingsSection(
    uiState: ToBusUiState,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
    onSelectLivePollInterval: (LivePollInterval) -> Unit,
    onClearAppCaches: () -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 5. IMPOSTAZIONI AVANZATE (card collassabile chiusa di default)
    // ═══════════════════════════════════════════════════════════════════════
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val redInk = ToBusThemeTokens.redInk
    SettingsSection(
        title = tr("AVANZATE", "ADVANCED"),
        icon = ToBusIcons.Sensors,
        accent = liveEmerald,
        trailingBadge = if (settings.dataSourceMode.isFixed) tr("Fissa", "Fixed") else "Auto",
    ) {
        val isReducedMotion = LocalToBusReducedMotion.current
        val chevronRotation by animateFloatAsState(
            targetValue = if (showAdvanced) 180f else 0f,
            animationSpec = when {
                isReducedMotion -> snap()
                isExpressive -> tween(durationMillis = 220, easing = FastOutSlowInEasing)
                else -> LiquidGlassMotion.silkyFast()
            },
            label = "advanced_chevron_rotation",
        )
        if (isExpressive) {
            ExpressiveActionCard(
                title = tr("Impostazioni avanzate", "Advanced settings"),
                subtitle = "${settings.dataSourceMode.shortLabelIt} · ${settings.livePollInterval.labelIt}",
                icon = ToBusIcons.Sensors,
                trailingIcon = Icons.Rounded.KeyboardArrowDown,
                trailingIconRotation = chevronRotation,
                trailingContentDescription = if (showAdvanced) {
                    tr("Comprimi impostazioni avanzate", "Collapse advanced settings")
                } else {
                    tr("Espandi impostazioni avanzate", "Expand advanced settings")
                },
                restingShape = RoundedCornerShape(24.dp),
                testTag = "settings_advanced_toggle",
                onClick = onToggleAdvanced,
            )
        } else {
            val advancedInt = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .glassInteractive(advancedInt, enableHoverScale = false) { onToggleAdvanced() }
                    .liquidGlassSpecularPress(advancedInt, tint = liveEmerald, pressAlpha = 0.14f)
                    .padding(vertical = 4.dp)
                    .testTag("settings_advanced_toggle"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.Sensors,
                    accent = liveEmerald,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Impostazioni avanzate", "Advanced settings"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "${settings.dataSourceMode.shortLabelIt} · ${settings.livePollInterval.labelIt}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (showAdvanced) {
                        tr("Comprimi impostazioni avanzate", "Collapse advanced settings")
                    } else {
                        tr("Espandi impostazioni avanzate", "Expand advanced settings")
                    },
                    tint = TextSubtitle,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(chevronRotation),
                )
            }
        }

        AnimatedVisibility(
            visible = showAdvanced,
            enter = if (isReducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = GlassBandBorder)
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = tr("Fonte dati", "Data source"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (settings.dataSourceMode.isFixed) {
                        tr("Fonte fissa · nessun fallback automatico", "Fixed source · no automatic fallback")
                    } else {
                        tr("Multi-fonte intelligente con fallback", "Smart multi-source with automatic fallback")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSubtitle,
                )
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
                val statusBoxShape = RoundedCornerShape(if (isExpressive) 20.dp else 14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(statusBoxShape)
                        .then(
                            if (isExpressive) {
                                Modifier.background(colorScheme.surfaceContainerLowest, statusBoxShape)
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, statusBoxShape)
                                    .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, statusBoxShape)
                            },
                        )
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
                                            color = if (st.isOnline) liveEmerald else redInk,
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
                        accent = liveEmerald,
                        size = 34.dp,
                        iconSize = 17.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Frequenza aggiornamento mappa", "Map update rate"),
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

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = GlassBandBorder)
                Spacer(modifier = Modifier.height(12.dp))

                if (isExpressive) {
                    ExpressiveActionCard(
                        title = tr("Cache percorsi e linee", "Routes & lines cache"),
                        subtitle = tr("Ricarica tracciati e fermate GTT aggiornati", "Reload updated GTT routes and stops"),
                        icon = Icons.Rounded.Delete,
                        usePrimaryMedallion = true,
                        trailingLabel = tr("Svuota", "Clear"),
                        trailingTestTag = "clear_cache_button",
                        restingShape = RoundedCornerShape(24.dp),
                        onClick = onClearAppCaches,
                    )
                } else {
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
                                .clip(RoundedCornerShape(999.dp))
                                .liquidGlassSpecularPress(clearInt)
                                .glassInteractive(clearInt, enableHoverScale = false, onClick = onClearAppCaches)
                                .background(GlassPillFill, RoundedCornerShape(999.dp))
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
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
                }
            }
        }
    }
}

@Composable
internal fun AppBackupSupportSettingsSection(
    uiState: ToBusUiState,
    onOpenHiddenDebugMenu: () -> Unit,
    onCheckUpdates: () -> Unit,
    onExportConfigBackup: () -> Unit,
    onImportConfigBackup: () -> Unit,
    onReportBug: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 6. APP, BACKUP E SUPPORTO (backup, aggiornamenti + debug 7-tap, segnalazioni)
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("APP, BACKUP E SUPPORTO", "APP, BACKUP & SUPPORT"),
        icon = ToBusIcons.SystemUpdate,
        accent = TextSubtitle,
        trailingBadge = "v${BuildConfig.VERSION_NAME}",
    ) {
        if (isExpressive) {
            var versionTapCount by remember { mutableIntStateOf(0) }
            var lastVersionTapMillis by remember { mutableLongStateOf(0L) }
            val isCheckingUpdate = uiState.isCheckingUpdate
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val backupShape = expressiveGroupedShape(0, 4, outerRadius = 24.dp, innerRadius = 6.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainerLowest, backupShape)
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(colorScheme.secondaryContainer, ExpressiveSquircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = ConfigBackupIcon,
                                contentDescription = null,
                                tint = colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Backup configurazione", "Configuration backup"),
                                style = MaterialTheme.typography.titleSmall,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                text = tr(
                                    "Salva o ripristina preferiti, alert e impostazioni (.json)",
                                    "Save or restore favorites, alerts & settings (.json)",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val exportInt = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .glassInteractive(exportInt, enableHoverScale = false, onClick = onExportConfigBackup)
                                .background(colorScheme.secondaryContainer, RoundedCornerShape(999.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("backup_export_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Esporta", "Export"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSecondaryContainer,
                            )
                        }
                        val importInt = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .glassInteractive(importInt, enableHoverScale = false, onClick = onImportConfigBackup)
                                .background(colorScheme.secondaryContainer, RoundedCornerShape(999.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("backup_import_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Importa", "Import"),
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }

                ExpressiveActionCard(
                    title = tr("Aggiornamenti app", "App updates"),
                    subtitle = "v${BuildConfig.VERSION_NAME} · ${uiState.githubRepoSlug.ifBlank { BuildConfig.GITHUB_REPO }.replace("/", "\u2060/\u2060")}",
                    icon = ToBusIcons.SystemUpdate,
                    enabled = !isCheckingUpdate,
                    trailingLabel = if (isCheckingUpdate) tr("Controllo…", "Checking…") else tr("Controlla", "Check"),
                    trailingTestTag = "check_updates_button",
                    restingShape = expressiveGroupedShape(1, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                    onClick = onCheckUpdates,
                    onTitleClick = {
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
                )

                ExpressiveActionCard(
                    title = tr("Guida di benvenuto", "Welcome tour"),
                    subtitle = tr("Rivedi il pass Torino e le scelte iniziali", "Replay the Turin pass & initial setup"),
                    icon = ToBusIcons.ConfirmationNumber,
                    trailingLabel = tr("Apri", "Open"),
                    trailingTestTag = "settings_replay_onboarding_button",
                    restingShape = expressiveGroupedShape(2, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                    onClick = onReplayOnboarding,
                )

                ExpressiveActionCard(
                    title = tr("Hai riscontrato un problema?", "Found a problem?"),
                    subtitle = tr("Invia a tobus.support@gmail.com o GitHub", "Send to tobus.support@gmail.com or GitHub"),
                    icon = ToBusIcons.WarningAmber,
                    trailingLabel = tr("Segnala", "Report"),
                    trailingTestTag = "report_bug_button",
                    restingShape = expressiveGroupedShape(3, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                    onClick = onReportBug,
                )
            }
        } else {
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
                            .clip(RoundedCornerShape(999.dp))
                            .liquidGlassSpecularPress(exportInt)
                            .glassInteractive(exportInt, enableHoverScale = false, onClick = onExportConfigBackup)
                            .background(GlassPillFill, RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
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
                            .clip(RoundedCornerShape(999.dp))
                            .liquidGlassSpecularPress(importInt)
                            .glassInteractive(importInt, enableHoverScale = false, onClick = onImportConfigBackup)
                            .background(GlassPillFill, RoundedCornerShape(999.dp))
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                            .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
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
                val isCheckingUpdate = uiState.isCheckingUpdate
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .then(
                            if (!isCheckingUpdate) {
                                Modifier
                                    .liquidGlassSpecularPress(checkInt)
                                    .glassInteractive(checkInt, enableHoverScale = false, onClick = onCheckUpdates)
                            } else {
                                Modifier.semantics { disabled() }
                            },
                        )
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("check_updates_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isCheckingUpdate) tr("Controllo…", "Checking…") else tr("Controlla", "Check"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCheckingUpdate) TextSubtitle else TextPrimary,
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
                    icon = ToBusIcons.ConfirmationNumber,
                    accent = primaryAccent,
                    size = 38.dp,
                    iconSize = 19.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Guida di benvenuto", "Welcome tour"),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = tr("Rivedi il pass Torino e le scelte iniziali", "Replay the Turin pass & initial setup"),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSubtitle,
                    )
                }
                val replayInt = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .liquidGlassSpecularPress(replayInt)
                        .glassInteractive(replayInt, enableHoverScale = false, onClick = onReplayOnboarding)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("settings_replay_onboarding_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Apri", "Open"),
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
                        .clip(RoundedCornerShape(999.dp))
                        .liquidGlassSpecularPress(reportInt)
                        .glassInteractive(reportInt, enableHoverScale = false, onClick = onReportBug)
                        .background(GlassPillFill, RoundedCornerShape(999.dp))
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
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
    }
}

@Composable
internal fun SettingsCreditsFooter(
    onOpenCredits: () -> Unit,
) {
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
