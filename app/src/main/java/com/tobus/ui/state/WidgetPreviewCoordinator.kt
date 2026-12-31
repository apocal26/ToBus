package com.tobus.ui.state

import android.content.Context
import com.tobus.core.runSuspendCatching
import com.tobus.data.model.settings.RefreshInterval
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.map.TransitMapBitmapRenderer
import com.tobus.notifications.StopNoticeStore
import com.tobus.widget.BusMapWidgetProvider
import com.tobus.widget.FavoriteAlertsWidgetProvider
import com.tobus.widget.StopArrivalsWidgetProvider
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Home Screen AppWidget update broadcasts and live Studio preview rendering
 * (Map bitmap preview, Stop arrivals preview, and Alerts preview) for [ToBusViewModel].
 */
internal class WidgetPreviewCoordinator(
    private val appContext: Context,
    private val repository: GttRealtimeRepository,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ToBusUiState>,
) {
    private var isStudioTabActive = false
    private var previewDirty = true
    private var previewRenderJob: Job? = null
    private var stopPreviewJob: Job? = null
    private var widgetUpdateJob: Job? = null
    @Volatile
    private var stopPreviewSeq: Long = 0L
    @Volatile
    private var previewRenderSeq: Long = 0L
    private val pendingMapUpdate = AtomicBoolean(false)
    private val pendingStopsUpdate = AtomicBoolean(false)
    private val pendingAlertsUpdate = AtomicBoolean(false)

    fun setStudioTabActive(active: Boolean) {
        isStudioTabActive = active
        if (active && (previewDirty || uiState.value.widgetPreviewBitmap == null)) {
            previewDirty = false
            regenerateWidgetPreview(force = true)
        }
    }

    fun requestWidgetUpdatesAsync(
        includeMap: Boolean = true,
        includeStops: Boolean = false,
        includeAlerts: Boolean = false,
        rescheduleInterval: RefreshInterval? = null,
        forceNetwork: Boolean = false,
        immediateThemeSync: Boolean = false,
    ) {
        val doForce = forceNetwork || rescheduleInterval != null
        if (immediateThemeSync && !doForce) {
            pendingMapUpdate.set(false)
            pendingStopsUpdate.set(false)
            pendingAlertsUpdate.set(false)
            widgetUpdateJob?.cancel()
            widgetUpdateJob = scope.launch(Dispatchers.IO) {
                BusMapWidgetProvider.syncAllWidgetsThemeFromCache(appContext)
            }
            return
        }
        if (includeMap) pendingMapUpdate.set(true)
        if (includeStops) pendingStopsUpdate.set(true)
        if (includeAlerts) pendingAlertsUpdate.set(true)

        widgetUpdateJob?.cancel()
        widgetUpdateJob = scope.launch(Dispatchers.IO) {
            if (rescheduleInterval != null) {
                BusMapWidgetProvider.schedulePeriodicUpdates(appContext, rescheduleInterval)
            }
            if (!doForce) {
                delay(550L)
            }
            val doMap = pendingMapUpdate.getAndSet(false)
            val doStops = pendingStopsUpdate.getAndSet(false)
            val doAlerts = pendingAlertsUpdate.getAndSet(false)

            val cachedSnapshot = repository.getLastCachedSnapshot()
            val hasFreshCache = cachedSnapshot != null &&
                (System.currentTimeMillis() - cachedSnapshot.fetchedAtMillis) <= 45_000L

            if (doMap) {
                if (!doForce && hasFreshCache) {
                    BusMapWidgetProvider.syncWidgetsWithCachedSnapshot(appContext)
                } else {
                    BusMapWidgetProvider.requestUpdateAllWidgets(appContext)
                }
            }
            if (doStops) {
                StopArrivalsWidgetProvider.requestUpdateAll(appContext)
            }
            if (doAlerts) {
                val cachedAlerts = repository.lastKnownAlertsOrNull()
                if (!doForce && hasFreshCache && cachedAlerts != null) {
                    FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, cachedAlerts)
                } else {
                    FavoriteAlertsWidgetProvider.requestUpdateAll(appContext)
                }
            }
        }
    }

    fun setPreviewSize(size: WidgetPreviewSize) {
        uiState.update { it.copy(previewSize = size) }
        when (size) {
            WidgetPreviewSize.STOPS_LIVE -> refreshStopWidgetPreview()
            WidgetPreviewSize.ALERTS_LIVE -> {
                if (uiState.value.allAlerts.isEmpty()) {
                    scope.launch(Dispatchers.IO) {
                        val alerts = repository.fetchServiceAlertsNow().orEmpty()
                        if (alerts.isNotEmpty()) {
                            val current = uiState.value
                            val showAlerts = current.settings.showServiceAlerts
                            val general = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(alerts)
                            val crowded = repository.applySimulatedVehicleCrowdingIfEnabled(
                                vehicles = current.lineVehicles,
                                baseCrowded = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(alerts),
                                nowEpochSeconds = current.nowMillis / 1000L,
                            )
                            val effectiveGeneral = if (showAlerts) general else emptyList()
                            val selected = current.settings.selectedLine
                            val forLine = if (showAlerts && selected.isNotEmpty()) {
                                AlertNotificationsCoordinator.filterAlertsForLine(effectiveGeneral, selected)
                            } else {
                                emptyList()
                            }
                            uiState.update {
                                it.copy(
                                    allAlerts = effectiveGeneral,
                                    lineAlerts = forLine,
                                    alertsKnown = showAlerts,
                                    crowdedVehicleAlerts = crowded,
                                )
                            }
                        }
                    }
                }
            }
            else -> regenerateWidgetPreview()
        }
    }

    fun triggerHomeWidgetSync() {
        requestWidgetUpdatesAsync(
            includeMap = true,
            includeStops = true,
            includeAlerts = true,
            forceNetwork = true,
        )
        when (uiState.value.previewSize) {
            WidgetPreviewSize.STOPS_LIVE -> refreshStopWidgetPreview()
            WidgetPreviewSize.ALERTS_LIVE -> {
                scope.launch(Dispatchers.IO) {
                    val alerts = repository.fetchServiceAlertsNow()
                    if (alerts != null) {
                        val current = uiState.value
                        val showAlerts = current.settings.showServiceAlerts
                        val general = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(alerts)
                        val crowded = repository.applySimulatedVehicleCrowdingIfEnabled(
                            vehicles = current.lineVehicles,
                            baseCrowded = com.tobus.data.model.servicealerts.ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(alerts),
                            nowEpochSeconds = current.nowMillis / 1000L,
                        )
                        val effectiveGeneral = if (showAlerts) general else emptyList()
                        val selected = current.settings.selectedLine
                        val forLine = if (showAlerts && selected.isNotEmpty()) {
                            AlertNotificationsCoordinator.filterAlertsForLine(effectiveGeneral, selected)
                        } else {
                            emptyList()
                        }
                        uiState.update {
                            it.copy(
                                allAlerts = effectiveGeneral,
                                lineAlerts = forLine,
                                alertsKnown = showAlerts,
                                crowdedVehicleAlerts = crowded,
                            )
                        }
                    }
                }
            }
            else -> regenerateWidgetPreview()
        }
        uiState.update {
            it.copy(
                statusToast = com.tobus.core.tr(
                    "Widget sulla Home aggiornati",
                    "Home widgets updated",
                ),
            )
        }
    }

    fun refreshStopWidgetPreview() {
        val allFavorites = uiState.value.favoriteStops
        if (allFavorites.isEmpty()) {
            uiState.update { it.copy(stopWidgetPreviewByStopId = emptyMap(), isLoadingStopWidgetPreview = false) }
            return
        }
        val seq = ++stopPreviewSeq
        stopPreviewJob?.cancel()
        stopPreviewJob = scope.launch {
            uiState.update { it.copy(isLoadingStopWidgetPreview = true) }
            try {
                val cachedAll = repository.getLastCachedSnapshot()?.allVehicles ?: uiState.value.lineVehicles
                val byStopId: Map<String, List<StopArrival>> = coroutineScope {
                    launch { StopNoticeStore.refreshIfOld(appContext, allFavorites.map { it.displayCode }) }
                    allFavorites.map { fav ->
                        async {
                            val lineVehicles = cachedAll.filter {
                                it.lineCode.equals(fav.lineCode, ignoreCase = true)
                            }
                            val arrivals = runSuspendCatching {
                                repository.fetchStopArrivals(
                                    stop = fav.toTransitStop(),
                                    preferredLine = fav.lineCode,
                                    liveVehicles = lineVehicles,
                                )
                            }.getOrDefault(emptyList())
                            fav.stopId to arrivals
                        }
                    }.awaitAll().toMap()
                }
                uiState.update {
                    it.copy(
                        stopWidgetPreviewByStopId = byStopId,
                        isLoadingStopWidgetPreview = false,
                    )
                }
            } finally {
                if (stopPreviewSeq == seq && uiState.value.isLoadingStopWidgetPreview) {
                    uiState.update { it.copy(isLoadingStopWidgetPreview = false) }
                }
            }
        }
    }

    fun regenerateWidgetPreview(force: Boolean = false) {
        if (!force && !isStudioTabActive) {
            previewDirty = true
            return
        }
        previewDirty = false
        if (uiState.value.previewSize == WidgetPreviewSize.STOPS_LIVE) {
            refreshStopWidgetPreview()
            return
        }
        if (uiState.value.previewSize == WidgetPreviewSize.ALERTS_LIVE) {
            return
        }
        val seq = ++previewRenderSeq
        previewRenderJob?.cancel()
        previewRenderJob = scope.launch(Dispatchers.IO) {
            val state = uiState.value
            uiState.update { it.copy(isRenderingPreview = true) }
            try {
                val density = appContext.resources.displayMetrics.density.coerceIn(2.0f, 3.0f)
                val widthPx = (state.previewSize.widthDp * density).toInt()
                val heightPx = (state.previewSize.heightDp * density).toInt()

                val neutralPreviewConfig = WidgetMapConfig(
                    lineCode = state.settings.selectedLine,
                    directionFilter = WidgetDirectionFilter.BOTH,
                    cameraMode = WidgetCameraMode.AUTO_FIT_BUSES,
                    framingRadius = WidgetFramingRadius.BALANCED,
                    anchorStopId = null,
                )

                val bitmap = runSuspendCatching {
                    TransitMapBitmapRenderer.renderWidgetMap(
                        context = appContext,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        density = density,
                        settings = state.settings,
                        vehicles = state.lineVehicles,
                        routePatterns = state.routePatterns,
                        favoriteStops = state.favoriteStops,
                        isCompactSquare = state.previewSize.isSquare,
                        cornerRadiusDp = 0f,
                        widgetConfig = neutralPreviewConfig,
                        userLocation = null,
                    )
                }.getOrNull()

                uiState.update {
                    it.copy(
                        widgetPreviewBitmap = bitmap ?: it.widgetPreviewBitmap,
                        isRenderingPreview = false,
                    )
                }
            } finally {
                if (previewRenderSeq == seq && uiState.value.isRenderingPreview) {
                    uiState.update { it.copy(isRenderingPreview = false) }
                }
            }
        }
    }
}
