// Top-level settings sections column and LazyListScope item assembly for the settings screen.
package com.tobus.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.settings.AppVisualStyle
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LivePollInterval
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.theme.ToBusThemeTokens

@Composable
internal fun WidgetControlsColumn(
    uiState: ToBusUiState,
    onOpenLinePicker: () -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit = {},
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit = {},
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleNearbyVehicles: (Boolean) -> Unit = {},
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
            onToggleNearbyVehicles = onToggleNearbyVehicles,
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
    onToggleNearbyVehicles: (Boolean) -> Unit = {},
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
    onOpenWidgetSettings: (() -> Unit)? = null,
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
                onToggleNearbyVehicles = onToggleNearbyVehicles,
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
        onOpenWidgetSettings = onOpenWidgetSettings,
    )
}
