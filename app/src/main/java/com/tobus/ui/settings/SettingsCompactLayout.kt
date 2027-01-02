// Smartphone compact single-pane layout and animated Home-widget subpage for SettingsScreen.
package com.tobus.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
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
internal fun SettingsCompactLayout(
    uiState: ToBusUiState,
    compactListState: LazyListState,
    showWidgetPage: Boolean,
    onOpenWidgetPage: () -> Unit,
    onCloseWidgetPage: () -> Unit,
    density: Density,
    isReducedMotion: Boolean,
    leftRailClearance: Dp,
    statusBarTop: Dp,
    bottomNavClearance: Dp,
    navBarBottom: Dp,
    fingerTrackerModifier: Modifier,
    compactPullConnection: NestedScrollConnection,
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
    // Smartphone Compact Glass Settings: Lazy section inflation keeps open & scroll snappy
    val phoneShowcaseContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LiveWidgetShowcaseBand(
                uiState = uiState,
                onSelectPreviewSize = onSelectPreviewSize,
                onRefreshPreview = onSyncWidgetNow,
            )
            PinWidgetActionButton(
                previewSize = uiState.previewSize,
                onPin = onPinSelectedWidget,
            )
        }
    }
    val compactSectionWrapper: (@Composable (@Composable () -> Unit) -> Unit) = { content ->
        Box(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
    val compactPadding = PaddingValues(
        start = leftRailClearance + 16.dp,
        end = 16.dp,
        top = statusBarTop + 12.dp,
        bottom = bottomNavClearance + navBarBottom + 28.dp,
    )
    val slidePx = with(density) { 48.dp.roundToPx() }
    AnimatedContent(
        targetState = showWidgetPage,
        transitionSpec = {
            if (isReducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // The page comes from the side its arrow points to, and goes back there
                val from = if (targetState) slidePx else -slidePx
                (fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                    slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 440f)) { from })
                    .togetherWith(fadeOut(tween(110)) + slideOutHorizontally(tween(160)) { -from })
            }
        },
        label = "settings_widget_page",
    ) { isWidgetPage ->
        if (isWidgetPage) {
            WidgetSettingsPage(
                contentPadding = compactPadding,
                onBack = onCloseWidgetPage,
                preview = phoneShowcaseContent,
                options = {
                    HomeWidgetsSettingsSection(
                        uiState = uiState,
                        onToggleRouteInWidget = onToggleRouteInWidget,
                        onToggleFavoriteStopsInWidget = onToggleFavoriteStopsInWidget,
                        onToggleHideInactiveInWidget = onToggleHideInactiveInWidget,
                        onSelectRefreshInterval = onSelectRefreshInterval,
                        title = tr("CONTENUTO", "CONTENT"),
                    )
                },
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                ),
            )
        } else {
            LazyColumn(
                state = compactListState,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal),
                    )
                    .then(fingerTrackerModifier)
                    .nestedScroll(compactPullConnection)
                    .graphicsLayer {
                        translationY = -readBottomPullPx() * 0.52f
                        translationX = readTensionShakeX() * 0.25f
                    }
                    .testTag("widget_studio_scroll_list"),
                contentPadding = compactPadding,
                verticalArrangement = Arrangement.spacedBy(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "studio_top_bar", contentType = "studio_header") {
                    compactSectionWrapper {
                        StudioTopBar()
                    }
                }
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
                    onOpenCredits = { onOpenCredits() },
                    itemWrapper = compactSectionWrapper,
                    onOpenWidgetSettings = { onOpenWidgetPage() },
                )
            }
        }
    }
}
