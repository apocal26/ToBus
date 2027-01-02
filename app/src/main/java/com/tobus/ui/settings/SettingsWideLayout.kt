// Tablet / landscape two-pane layout for SettingsScreen (settings list on left, widget showcase on right).
package com.tobus.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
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
import com.tobus.ui.state.WidgetPreviewSize

@Composable
@NonRestartableComposable
internal fun SettingsWideLayout(
    uiState: ToBusUiState,
    wideLeftState: LazyListState,
    wideRightState: LazyListState,
    leftRailClearance: Dp,
    statusBarTop: Dp,
    bottomNavClearance: Dp,
    navBarBottom: Dp,
    fingerTrackerModifier: Modifier,
    widePullConnection: NestedScrollConnection,
    readBottomPullPx: () -> Float,
    readTensionShakeX: () -> Float,
    readShowAdvanced: () -> Boolean,
    onToggleAdvanced: () -> Unit,
    onOpenLinePicker: () -> Unit,
    onSelectAppVisualStyle: (AppVisualStyle) -> Unit,
    onSelectMapStyle: (MapStyle) -> Unit,
    onToggleAutoMapStyle: (Boolean) -> Unit,
    onToggleVehicleLabels: (Boolean) -> Unit,
    onToggleNearbyVehicles: (Boolean) -> Unit,
    onToggleRouteLine: (Boolean) -> Unit,
    onToggleStopsOnMap: (Boolean) -> Unit,
    onToggleDepotsOnMap: (Boolean) -> Unit,
    onToggleColorByDirection: (Boolean) -> Unit,
    onSelectRouteColorPalette: (RouteColorPalette) -> Unit,
    onToggleRouteInWidget: (Boolean) -> Unit,
    onToggleFavoriteStopsInWidget: (Boolean) -> Unit,
    onToggleHideInactiveInWidget: (Boolean) -> Unit,
    onToggleHideInactiveOnMap: (Boolean) -> Unit,
    onToggleShowServiceAlerts: (Boolean) -> Unit,
    onToggleNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onToggleNotifyAlertCategory: (ServiceAlertCategory) -> Unit,
    onToggleAllNotifyAlertCategories: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectDataSourceMode: (DataSourceMode) -> Unit,
    onSelectLivePollInterval: (LivePollInterval) -> Unit,
    onSelectRefreshInterval: (RefreshInterval) -> Unit,
    onSelectPreviewSize: (WidgetPreviewSize) -> Unit,
    onSyncWidgetNow: () -> Unit,
    onPinSelectedWidget: () -> Unit,
    onOpenFavoriteStop: (FavoriteStop) -> Unit,
    onRemoveFavoriteStop: (String) -> Unit,
    onCheckUpdates: () -> Unit,
    onClearAppCaches: () -> Unit,
    onExportConfigBackup: () -> Unit,
    onImportConfigBackup: () -> Unit,
    onOpenHiddenDebugMenu: () -> Unit,
    onOpenArrivalAlerts: () -> Unit,
    onReportBug: () -> Unit,
    onOpenCredits: () -> Unit,
) {
    // Tablet / Landscape 2-pane Glass Settings: full-width header, Settings on left, Widget Preview on right
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
            )
            .padding(start = leftRailClearance + 24.dp, end = 24.dp, top = statusBarTop + 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StudioTopBar()
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            LazyColumn(
                state = wideLeftState,
                modifier = Modifier
                    .weight(1.04f)
                    .fillMaxHeight()
                    .then(fingerTrackerModifier)
                    .nestedScroll(widePullConnection)
                    .graphicsLayer {
                        translationY = -readBottomPullPx() * 0.52f
                        translationX = readTensionShakeX() * 0.25f
                    }
                    .testTag("widget_studio_scroll_list"),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                contentPadding = PaddingValues(bottom = bottomNavClearance + navBarBottom + 16.dp),
            ) {
                widgetControlsItems(
                    uiState = uiState,
                    showAdvanced = readShowAdvanced(),
                    onToggleAdvanced = onToggleAdvanced,
                    onOpenLinePicker = onOpenLinePicker,
                    onSelectAppVisualStyle = onSelectAppVisualStyle,
                    onSelectMapStyle = onSelectMapStyle,
                    onToggleAutoMapStyle = onToggleAutoMapStyle,
                    onToggleVehicleLabels = onToggleVehicleLabels,
                    onToggleNearbyVehicles = onToggleNearbyVehicles,
                    onToggleRouteLine = onToggleRouteLine,
                    onToggleStopsOnMap = onToggleStopsOnMap,
                    onToggleDepotsOnMap = onToggleDepotsOnMap,
                    onToggleColorByDirection = onToggleColorByDirection,
                    onSelectRouteColorPalette = onSelectRouteColorPalette,
                    onToggleRouteInWidget = onToggleRouteInWidget,
                    onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                    onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                    onToggleHideInactiveOnMap = onToggleHideInactiveOnMap,
                    onToggleShowServiceAlerts = onToggleShowServiceAlerts,
                    onToggleNotifyFavoriteLineAlerts = onToggleNotifyFavoriteLineAlerts,
                    onToggleNotifyAlertCategory = onToggleNotifyAlertCategory,
                    onToggleAllNotifyAlertCategories = onToggleAllNotifyAlertCategories,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onSelectDataSourceMode = onSelectDataSourceMode,
                    onSelectLivePollInterval = onSelectLivePollInterval,
                    onSelectRefreshInterval = onSelectRefreshInterval,
                    onOpenFavoriteStop = onOpenFavoriteStop,
                    onRemoveFavoriteStop = onRemoveFavoriteStop,
                    onCheckUpdates = onCheckUpdates,
                    onClearAppCaches = onClearAppCaches,
                    onExportConfigBackup = onExportConfigBackup,
                    onImportConfigBackup = onImportConfigBackup,
                    onOpenHiddenDebugMenu = onOpenHiddenDebugMenu,
                    onOpenArrivalAlerts = onOpenArrivalAlerts,
                    onReportBug = onReportBug,
                    onOpenCredits = onOpenCredits,
                )
            }

            LazyColumn(
                state = wideRightState,
                modifier = Modifier
                    .weight(0.96f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = bottomNavClearance + navBarBottom + 16.dp),
            ) {
                item(key = "widget_showcase_header") {
                    WidgetShowcasePaneHeader()
                }
                item(key = "widget_showcase_band") {
                    LiveWidgetShowcaseBand(
                        uiState = uiState,
                        onSelectPreviewSize = onSelectPreviewSize,
                        onRefreshPreview = onSyncWidgetNow,
                    )
                }
                item(key = "widget_pin_button") {
                    PinWidgetActionButton(
                        previewSize = uiState.previewSize,
                        onPin = onPinSelectedWidget,
                    )
                }
            }
        }
    }
}
