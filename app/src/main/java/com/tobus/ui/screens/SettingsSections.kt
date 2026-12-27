package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.AppVisualStyle
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.DataSourceMode
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.model.LivePollInterval
import com.tobus.data.model.MapStyle
import com.tobus.data.model.RefreshInterval
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.ServiceAlertCategory
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.lineDisplayName
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.components.CreditsAndLicensesDialog
import com.tobus.ui.expressive.ExpressiveActionCard
import com.tobus.ui.expressive.expressiveGroupedShape
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.DirectionColorBadge
import com.tobus.ui.glass.GlassCard
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.SlidingGlassSegmentedControl
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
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
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit = {},
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit = {},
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
    widgetShowcaseContent: (@Composable () -> Unit)? = null,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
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
        LineFavoritesSettingsSection(
            uiState = uiState,
            onOpenLinePicker = onOpenLinePicker,
            onOpenFavoriteStop = onOpenFavoriteStop,
            onRemoveFavoriteStop = onRemoveFavoriteStop,
        )

        NotificationsAlertsSettingsSection(
            uiState = uiState,
            onOpenArrivalAlerts = onOpenArrivalAlerts,
            onToggleShowServiceAlerts = onToggleShowServiceAlerts,
            onToggleNotifyFavoriteLineAlerts = onToggleNotifyFavoriteLineAlerts,
            onToggleNotifyAlertCategory = onToggleNotifyAlertCategory,
            onToggleAllNotifyAlertCategories = onToggleAllNotifyAlertCategories,
        )

        AppearanceSettingsSection(
            uiState = uiState,
            onSelectAppVisualStyle = onSelectAppVisualStyle,
            onSelectRouteColorPalette = onSelectRouteColorPalette,
        )

        MapSettingsSection(
            uiState = uiState,
            onSelectMapStyle = onSelectMapStyle,
            onToggleAutoMapStyle = onToggleAutoMapStyle,
            onToggleColorByDirection = onToggleColorByDirection,
            onToggleRouteLine = onToggleRouteLine,
            onToggleStopsOnMap = onToggleStopsOnMap,
            onToggleVehicleLabels = onToggleVehicleLabels,
            onToggleHideInactiveOnMap = onToggleHideInactiveOnMap,
            onToggleDepotsOnMap = onToggleDepotsOnMap,
            onToggleKeepScreenOn = onToggleKeepScreenOn,
        )

        SettingsAdvancedSections(
            uiState = uiState,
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
            widgetShowcaseContent = widgetShowcaseContent,
        )
    }
}

internal fun LazyListScope.widgetControlsItems(
    uiState: ToBusUiState,
    showAdvanced: Boolean,
    onToggleAdvanced: () -> Unit,
    onOpenLinePicker: () -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit = {},
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit = {},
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
    onOpenCredits: () -> Unit = {},
    itemWrapper: (@Composable (@Composable () -> Unit) -> Unit) = { content -> content() },
    widgetShowcaseContent: (@Composable () -> Unit)? = null,
) {
    // What the user follows comes first (line, favourite stops, alerts): it changes often and was below a whole page of
    // appearance options, chosen once.
    item(key = "settings_section_line_favorites", contentType = "settings_section") {
        itemWrapper {
            LineFavoritesSettingsSection(
                uiState = uiState,
                onOpenLinePicker = onOpenLinePicker,
                onOpenFavoriteStop = onOpenFavoriteStop,
                onRemoveFavoriteStop = onRemoveFavoriteStop,
            )
        }
    }

    item(key = "settings_section_notifications", contentType = "settings_section") {
        itemWrapper {
            NotificationsAlertsSettingsSection(
                uiState = uiState,
                onOpenArrivalAlerts = onOpenArrivalAlerts,
                onToggleShowServiceAlerts = onToggleShowServiceAlerts,
                onToggleNotifyFavoriteLineAlerts = onToggleNotifyFavoriteLineAlerts,
                onToggleNotifyAlertCategory = onToggleNotifyAlertCategory,
                onToggleAllNotifyAlertCategories = onToggleAllNotifyAlertCategories,
            )
        }
    }

    item(key = "settings_section_appearance", contentType = "settings_section") {
        itemWrapper {
            AppearanceSettingsSection(
                uiState = uiState,
                onSelectAppVisualStyle = onSelectAppVisualStyle,
                onSelectRouteColorPalette = onSelectRouteColorPalette,
            )
        }
    }
    item(key = "settings_section_map", contentType = "settings_section") {
        itemWrapper {
            MapSettingsSection(
                uiState = uiState,
                onSelectMapStyle = onSelectMapStyle,
                onToggleAutoMapStyle = onToggleAutoMapStyle,
                onToggleColorByDirection = onToggleColorByDirection,
                onToggleRouteLine = onToggleRouteLine,
                onToggleStopsOnMap = onToggleStopsOnMap,
                onToggleVehicleLabels = onToggleVehicleLabels,
                onToggleHideInactiveOnMap = onToggleHideInactiveOnMap,
                onToggleDepotsOnMap = onToggleDepotsOnMap,
                onToggleKeepScreenOn = onToggleKeepScreenOn,
            )
        }
    }

    settingsAdvancedItems(
        uiState = uiState,
        showAdvanced = showAdvanced,
        onToggleAdvanced = onToggleAdvanced,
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
        onOpenCredits = onOpenCredits,
        itemWrapper = itemWrapper,
        widgetShowcaseContent = widgetShowcaseContent,
    )
}

@Composable
internal fun AppearanceSettingsSection(
    uiState: ToBusUiState,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit,
) {
    val settings = uiState.settings
    // How the app looks; what the map draws has its own section, or this card would be two screens long
    SettingsSection(
        title = tr("ASPETTO", "APPEARANCE"),
        icon = ToBusIcons.AutoAwesome,
        accent = ToBusThemeTokens.primaryAccent,
    ) {
        AppVisualStylePickerSection(
            selected = settings.appVisualStyle,
            onSelect = onSelectAppVisualStyle,
            isDarkTheme = settings.resolvedMapStyle(isSystemInDarkTheme()).isDark,
        )

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = GlassBandBorder)
        Spacer(modifier = Modifier.height(12.dp))

        RoutePalettePickerRow(
            selected = settings.routeColorPalette,
            onSelect = onSelectRouteColorPalette,
        )
    }
}

@Composable
internal fun MapSettingsSection(
    uiState: ToBusUiState,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onToggleColorByDirection: (Boolean) -> Unit,
    onToggleRouteLine: (Boolean) -> Unit,
    onToggleStopsOnMap: (Boolean) -> Unit,
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleHideInactiveOnMap: (Boolean) -> Unit,
    onToggleDepotsOnMap: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // MAPPA (stile basemap, colori direzione e opzioni mappa)
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("MAPPA", "MAP"),
        icon = ToBusIcons.MapRounded,
        accent = secondaryAccent,
    ) {
            val systemDark = isSystemInDarkTheme()
            val effectiveMapStyle = settings.resolvedMapStyle(systemDark)
            val autoInteraction = remember { MutableInteractionSource() }
            val autoReducedMotion = LocalToBusReducedMotion.current
            val autoActive = settings.autoMapStyle
            val autoBg by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primaryContainer
                    isExpressive -> colorScheme.surfaceContainerHigh
                    autoActive -> primaryAccent.copy(alpha = 0.20f)
                    else -> GlassPillFill
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_bg",
            )
            val autoBorder by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primary.copy(alpha = 0.65f)
                    isExpressive -> colorScheme.outlineVariant.copy(alpha = 0.55f)
                    autoActive -> primaryAccent.copy(alpha = 0.72f)
                    else -> GlassPillBorder
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_border",
            )
            val autoTextColor by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.onPrimaryContainer
                    isExpressive -> colorScheme.onSurfaceVariant
                    autoActive -> primaryAccent
                    else -> TextSubtitle
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_text",
            )
            val autoDotColor by animateColorAsState(
                targetValue = when {
                    isExpressive && autoActive -> colorScheme.primary
                    isExpressive -> colorScheme.onSurfaceVariant.copy(alpha = 0.40f)
                    autoActive -> primaryAccent
                    else -> TextSubtitle.copy(alpha = 0.45f)
                },
                animationSpec = if (autoReducedMotion) snap() else tween(180),
                label = "auto_map_pill_dot",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = tr("Stile mappa", "Map style"),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    // Wraps instead of ellipsizing beside the System theme chip at 1.5x font scale
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics(mergeDescendants = true) {
                            role = Role.Switch
                            toggleableState = if (autoActive) ToggleableState.On else ToggleableState.Off
                        }
                        .glassInteractive(
                            interactionSource = autoInteraction,
                            enableHoverScale = false,
                            hapticKind = if (!autoActive) LightHapticKind.TOGGLE_ON else LightHapticKind.TOGGLE_OFF,
                            onClick = { onToggleAutoMapStyle(!autoActive) },
                        )
                        .testTag("map_style_auto_chip"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    val autoActiveRim = remember(primaryAccent) {
                        liquidGlassTintedRimBrush(
                            accent = primaryAccent,
                            topWhiteAlpha = 0.62f,
                            midAccentAlpha = 0.44f,
                            bottomAccentAlpha = 0.56f,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(autoBg, CircleShape)
                            .then(
                                if (isExpressive) {
                                    Modifier.border(1.dp, autoBorder, CircleShape)
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                                        .liquidGlassSpecularPress(autoInteraction, tint = if (autoActive) primaryAccent else Color.White)
                                        .border(
                                            1.dp,
                                            if (autoActive) autoActiveRim else LiquidGlassBrushes.TrackRimBrush,
                                            CircleShape,
                                        )
                                },
                            )
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(autoDotColor, CircleShape),
                        )
                        Text(
                            text = tr("Tema di sistema", "System theme"),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (autoActive) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = autoTextColor,
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            MapStylePreviews(
                selected = effectiveMapStyle,
                palette = settings.routeColorPalette,
                onSelect = onSelectMapStyle,
            )
            Spacer(modifier = Modifier.height(6.dp))
            val styles = MapStyle.entries
            SlidingGlassSegmentedControl(
                items = styles,
                selectedIndex = styles.indexOf(effectiveMapStyle),
                labelProvider = { it.labelIt },
                onSelect = { _, item -> onSelectMapStyle(item) },
                tagPrefix = "map_style",
                alwaysHapticOnTap = settings.autoMapStyle,
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = GlassBandBorder)
            Spacer(modifier = Modifier.height(12.dp))

            val dir0Short = uiState.terminusForDirection(0)?.let(::shortTurinPlaceName)
            val dir1Short = uiState.terminusForDirection(1)?.let(::shortTurinPlaceName)
            Text(
                text = tr("Percorso e fermate", "Route & stops"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
                modifier = Modifier.padding(start = 4.dp, bottom = if (isExpressive) 6.dp else 4.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                DirectionColorsToggleRow(
                    dir0Name = dir0Short,
                    dir1Name = dir1Short,
                    palette = settings.routeColorPalette,
                    checked = settings.colorByDirection,
                    onCheckedChange = onToggleColorByDirection,
                    restingShape = expressiveGroupedShape(0, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = GlassBandBorder)
                    Spacer(modifier = Modifier.height(4.dp))
                }
                GlassToggleRow(
                    title = tr("Percorso linea", "Route line"),
                    subtitle = tr("Mostra il tracciato sotto ai mezzi", "Show the route line under vehicles"),
                    icon = ToBusIcons.MapRounded,
                    iconAccent = secondaryAccent,
                    checked = settings.showRouteLine,
                    onCheckedChange = onToggleRouteLine,
                    testTag = "toggle_route_line",
                    restingShape = expressiveGroupedShape(1, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Fermate sul percorso", "Stops along route"),
                    subtitle = tr("Mostra i punti fermata sulla mappa", "Show stop markers on the map"),
                    icon = Icons.Rounded.Place,
                    iconAccent = secondaryAccent,
                    checked = settings.showStopsOnMap,
                    onCheckedChange = onToggleStopsOnMap,
                    testTag = "toggle_stops_on_map",
                    restingShape = expressiveGroupedShape(2, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Depositi GTT sulla mappa", "GTT depots on map"),
                    subtitle = tr("Evidenzia i piazzali e depositi di Torino", "Highlight Turin GTT yards and depots"),
                    icon = ToBusIcons.DepotGarage,
                    iconAccent = primaryAccent,
                    checked = settings.showDepotsOnMap,
                    onCheckedChange = onToggleDepotsOnMap,
                    testTag = "toggle_depots_on_map",
                    restingShape = expressiveGroupedShape(3, 4, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
            Spacer(modifier = Modifier.height(if (isExpressive) 14.dp else 10.dp))
            if (!isExpressive) {
                HorizontalDivider(color = GlassBandBorder)
                Spacer(modifier = Modifier.height(10.dp))
            }
            Text(
                text = tr("Veicoli e schermo", "Vehicles & display"),
                style = MaterialTheme.typography.labelMedium,
                color = TextSubtitle,
                modifier = Modifier.padding(start = 4.dp, bottom = if (isExpressive) 6.dp else 4.dp),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                GlassToggleRow(
                    title = tr("Numero vettura sui mezzi", "Fleet numbers on vehicles"),
                    subtitle = tr("Mostra la matricola GTT sulla mappa", "Show GTT fleet ID on the map"),
                    icon = ToBusIcons.VehicleTag,
                    iconAccent = secondaryAccent,
                    checked = settings.showVehicleLabels,
                    onCheckedChange = onToggleVehicleLabels,
                    testTag = "toggle_vehicle_labels",
                    restingShape = expressiveGroupedShape(0, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Nascondi mezzi fermi", "Hide inactive vehicles"),
                    subtitle = tr("Esclude dalla mappa mezzi fermi o in deposito", "Hide stopped or depot vehicles from the map"),
                    icon = ToBusIcons.VisibilityOff,
                    iconAccent = secondaryAccent,
                    checked = settings.hideInactiveOnMap,
                    onCheckedChange = onToggleHideInactiveOnMap,
                    testTag = "toggle_hide_inactive_map",
                    restingShape = expressiveGroupedShape(1, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                GlassToggleRow(
                    title = tr("Schermo sempre acceso", "Keep screen on"),
                    subtitle = tr("Evita lo spegnimento mentre aspetti il mezzo", "Prevent screen timeout while waiting"),
                    icon = ToBusIcons.KeepScreenOn,
                    iconAccent = secondaryAccent,
                    checked = settings.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    testTag = "toggle_keep_screen_on",
                    restingShape = expressiveGroupedShape(2, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
        }
}

@Composable
internal fun NotificationsAlertsSettingsSection(
    uiState: ToBusUiState,
    onOpenArrivalAlerts: () -> Unit,
    onToggleShowServiceAlerts: (Boolean) -> Unit,
    onToggleNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onToggleNotifyAlertCategory: (ServiceAlertCategory) -> Unit,
    onToggleAllNotifyAlertCategories: (Boolean) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 2. NOTIFICHE E AVVISI
    // ═══════════════════════════════════════════════════════════════════════
    val totalCategories = ServiceAlertCategory.entries.size
    val activeCategoriesCount = settings.notifyAlertCategories.size
    val enabledArrivalRules = uiState.stopArrivalAlertRules.count { it.enabled }
    val hasLiveTracking = uiState.activeLiveAlertRuleIds.isNotEmpty()
    val orangeInk = ToBusThemeTokens.orangeInk
    val liveEmerald = ToBusThemeTokens.liveEmerald
    SettingsSection(
        title = tr("NOTIFICHE E AVVISI", "NOTIFICATIONS & ALERTS"),
        icon = ToBusIcons.NotificationsActive,
        accent = orangeInk,
        trailingBadge = when {
            enabledArrivalRules == 1 -> tr("1 attivo", "1 active")
            enabledArrivalRules > 1 -> tr("$enabledArrivalRules attivi", "$enabledArrivalRules active")
            !settings.notifyFavoriteLineAlerts -> null
            activeCategoriesCount == totalCategories -> tr("Tutte", "All")
            activeCategoriesCount == 0 -> tr("Nessuna", "None")
            else -> "$activeCategoriesCount/$totalCategories ${tr("tipi", "types")}"
        },
    ) {
            val nextArrivalLabel = remember(uiState.stopArrivalAlertRules) {
                ArrivalScheduleCalculator.formatNextTriggerLabel(
                    rules = uiState.stopArrivalAlertRules,
                    nowMillis = System.currentTimeMillis(),
                )
            }
            val arrivalAlertsSubtitle = when {
                hasLiveTracking -> if (enabledArrivalRules == 1) {
                    tr("1 attivo · notifica live in corso", "1 active · Live Update active")
                } else {
                    tr("$enabledArrivalRules attivi · notifica live in corso", "$enabledArrivalRules active · Live Update active")
                }
                enabledArrivalRules == 0 -> tr(
                    "Avvisi programmati Live GPS per le tue fermate",
                    "Scheduled Live GPS arrival alerts for your stops",
                )
                nextArrivalLabel != null -> if (enabledArrivalRules == 1) {
                    tr("1 attivo · prossimo $nextArrivalLabel", "1 active · next $nextArrivalLabel")
                } else {
                    tr("$enabledArrivalRules attivi · prossimo $nextArrivalLabel", "$enabledArrivalRules active · next $nextArrivalLabel")
                }
                enabledArrivalRules == 1 -> tr("1 regola attiva", "1 active rule")
                else -> tr(
                    "$enabledArrivalRules regole attive",
                    "$enabledArrivalRules active rules",
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 0.dp),
            ) {
                if (isExpressive) {
                    ExpressiveActionCard(
                        title = tr("Avvisi di arrivo alla fermata", "Stop arrival alerts"),
                        subtitle = arrivalAlertsSubtitle,
                        icon = ToBusIcons.NotificationsActive,
                        usePrimaryMedallion = hasLiveTracking,
                        subtitleColor = if (hasLiveTracking) liveEmerald else null,
                        trailingContentDescription = tr("Apri avvisi di arrivo alla fermata", "Open stop arrival alerts"),
                        restingShape = expressiveGroupedShape(0, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                        testTag = "settings_open_arrival_alerts_row",
                        onClick = onOpenArrivalAlerts,
                    )
                } else {
                    val arrivalAlertsInt = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .glassInteractive(arrivalAlertsInt, onClick = onOpenArrivalAlerts)
                            .liquidGlassSpecularPress(
                                arrivalAlertsInt,
                                tint = if (hasLiveTracking) liveEmerald else secondaryAccent,
                                pressAlpha = 0.14f,
                            )
                            .padding(vertical = 8.dp)
                            .testTag("settings_open_arrival_alerts_row"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AccentIconBadge(
                            icon = ToBusIcons.NotificationsActive,
                            accent = if (hasLiveTracking) liveEmerald else secondaryAccent,
                            size = 38.dp,
                            iconSize = 19.dp,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Avvisi di arrivo alla fermata", "Stop arrival alerts"),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = arrivalAlertsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasLiveTracking) liveEmerald else TextSubtitle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = tr("Apri avvisi di arrivo alla fermata", "Open stop arrival alerts"),
                            tint = TextSubtitle,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    SettingsRowDivider()
                }
                GlassToggleRow(
                    title = tr("Avvisi e deviazioni GTT", "GTT alerts & diversions"),
                    subtitle = tr("Mostra gli avvisi sulla mappa e controlla le deviazioni", "Show alerts on the map and monitor diversions"),
                    icon = ToBusIcons.WarningAmber,
                    iconAccent = orangeInk,
                    checked = settings.showServiceAlerts,
                    onCheckedChange = onToggleShowServiceAlerts,
                    testTag = "toggle_service_alerts",
                    restingShape = expressiveGroupedShape(1, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
                if (!isExpressive) SettingsRowDivider()
                val favLinesPreview = if (uiState.favoriteLines.isEmpty()) {
                    tr(
                        "Aggiungi almeno una linea ai preferiti (★) per ricevere notifiche",
                        "Add at least one favorite line (★) to receive notifications",
                    )
                } else {
                    val head = uiState.favoriteLines.take(5).joinToString(", ") { lineDisplayName(it) }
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
                    restingShape = expressiveGroupedShape(2, 3, outerRadius = 24.dp, innerRadius = 6.dp),
                )
            }
            AnimatedVisibility(visible = settings.notifyFavoriteLineAlerts) {
                NotifyAlertCategoriesChecklist(
                    selectedCategories = settings.notifyAlertCategories,
                    onToggleCategory = onToggleNotifyAlertCategory,
                    onToggleAll = onToggleAllNotifyAlertCategories,
                )
            }
        }
}

@Composable
internal fun LineFavoritesSettingsSection(
    uiState: ToBusUiState,
    onOpenLinePicker: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onRemoveFavoriteStop: (String) -> Unit,
) {
    val settings = uiState.settings
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent

    // ═══════════════════════════════════════════════════════════════════════
    // 3. LINEA E PREFERITI
    // ═══════════════════════════════════════════════════════════════════════
    SettingsSection(
        title = tr("LINEA E PREFERITI", "LINE & FAVORITES"),
        icon = ToBusIcons.vehicleForLine(settings.selectedLine),
        accent = primaryAccent,
        trailingBadge = if (uiState.favoriteStops.isNotEmpty()) "${uiState.favoriteStops.size}/6 ${tr("fermate", "stops")}" else null,
    ) {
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
                                tr("Linea ${lineDisplayName(settings.selectedLine)}", "Line ${lineDisplayName(settings.selectedLine)}")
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
                        val nowBucket = uiState.nowMillis / 5_000L
                        val activeReliableCount = remember(uiState.lineVehicles, spatialById, nowBucket) {
                            val evalNow = nowBucket * 5_000L
                            uiState.lineVehicles.count { bus ->
                                val spatial = spatialById[bus.vehicleId]
                                    ?: GttFleetAnalyzer.assessSpatial(bus, uiState.routePatterns)
                                GttFleetAnalyzer.assessWithSpatial(bus, spatial, evalNow).isReliableLive
                            }
                        }
                        val isSelectedTram = isTurinTramLine(settings.selectedLine)
                        val sourcesCountLabel = if (uiState.onlineSourcesCount == 1) {
                            tr("1 fonte", "1 source")
                        } else {
                            tr("${uiState.onlineSourcesCount} fonti", "${uiState.onlineSourcesCount} sources")
                        }
                        Text(
                            text = when {
                                !settings.hasSelectedLine -> tr("Scegli una linea per iniziare", "Choose a line to get started")
                                com.tobus.data.network.GtfsRtProtobufParser.isNonLiveTrackedLine(settings.selectedLine) &&
                                    uiState.lineVehicles.isEmpty() ->
                                    tr(
                                        "La linea ${lineDisplayName(settings.selectedLine)} non viene tracciata in tempo reale",
                                        "Line ${lineDisplayName(settings.selectedLine)} is not tracked in real time",
                                    )
                                uiState.isVehicleDataMissing && activeReliableCount == 0 ->
                                    tr("Dati in tempo reale non raggiungibili", "Real-time data unreachable")
                                uiState.lineVehicles.isEmpty() ->
                                    if (isSelectedTram) tr("Nessun tram attivo ora", "No active trams now") else tr("Nessun mezzo attivo ora", "No active buses now")
                                activeReliableCount == 0 -> "${uiState.lineVehicles.size} ${tr("in deposito o fermi", "in depot or stopped")} · $sourcesCountLabel"
                                activeReliableCount == 1 ->
                                    "${if (isSelectedTram) tr("1 tram attivo", "1 active tram") else tr("1 bus attivo", "1 active bus")} · $sourcesCountLabel"
                                else ->
                                    "$activeReliableCount ${if (isSelectedTram) tr("tram attivi", "active trams") else tr("bus attivi", "active buses")} · $sourcesCountLabel"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSubtitle,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                color = if (isExpressive) colorScheme.secondaryContainer else GlassPillFill,
                                shape = RoundedCornerShape(999.dp),
                            )
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(999.dp))
                                        .border(1.dp, LiquidGlassBrushes.TrackRimBrush, RoundedCornerShape(999.dp))
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = if (settings.hasSelectedLine) tr("Cambia", "Change") else tr("Scegli", "Choose"),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isExpressive) colorScheme.onSecondaryContainer else TextPrimary,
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
                Column(verticalArrangement = Arrangement.spacedBy(if (isExpressive) 3.dp else 8.dp)) {
                    uiState.favoriteStops.forEachIndexed { favIdx, fav ->
                        val openInt = remember(fav.stopId) { MutableInteractionSource() }
                        val shape = if (isExpressive) {
                            expressiveGroupedShape(favIdx, uiState.favoriteStops.size, outerRadius = 24.dp, innerRadius = 6.dp)
                        } else {
                            RoundedCornerShape(14.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .glassInteractive(openInt, enableHoverScale = false) { onOpenFavoriteStop(fav) }
                                .then(
                                    if (isExpressive) {
                                        Modifier.background(colorScheme.surfaceContainerLowest, shape)
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, shape)
                                            .liquidGlassSpecularPress(openInt, tint = primaryAccent, pressAlpha = 0.15f)
                                            .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, shape)
                                    },
                                )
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
                                        text = tr("Linea ${lineDisplayName(fav.lineCode)}", "Line ${lineDisplayName(fav.lineCode)}"),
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
}
