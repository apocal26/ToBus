package com.example.ui.viewmodel

import android.content.Context
import com.example.data.model.FavoriteStop
import com.example.data.model.RoutePattern
import com.example.data.model.ServiceAlertCategory
import com.example.data.model.ServiceAlertInfo
import com.example.data.model.StopArrivalAlertRule
import com.example.data.model.TransitStop
import com.example.data.model.formatTurinLabel
import com.example.data.model.tr
import com.example.data.network.GtfsRtProtobufParser
import com.example.data.network.GttRealtimeRepository
import com.example.data.preferences.ToBusPreferences
import com.example.notifications.FavoriteAlertNotifier
import com.example.notifications.FavoriteAlertsScheduler
import com.example.notifications.StopArrivalAlertEngine
import com.example.notifications.StopArrivalAlertScheduler
import com.example.widget.FavoriteAlertsWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates favorite lines/stops, service alert filtering & notifications,
 * and scheduled Stop Arrival Live Update rules for [ToBusViewModel].
 */
internal class AlertNotificationsCoordinator(
    private val appContext: Context,
    private val preferences: ToBusPreferences,
    private val repository: GttRealtimeRepository,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ToBusUiState>,
    private val widgetCoordinator: WidgetPreviewCoordinator,
    private val syncLinePickerState: () -> Unit,
    private val openFavoriteStop: (FavoriteStop) -> Unit,
) {
    private val alertMentionRegexCache = ConcurrentHashMap<String, Regex>()

    fun filterAlertsForLine(
        alerts: List<ServiceAlertInfo>,
        lineCode: String,
    ): List<ServiceAlertInfo> {
        val target = lineCode.trim().uppercase()
        if (target.isEmpty()) return emptyList()
        val mentionRegex = alertMentionRegexCache.getOrPut(target) {
            Regex(
                pattern = "\\b(?:linea|linee)\\b[^.\\n]{0,45}\\b${Regex.escape(target)}\\b",
                option = RegexOption.IGNORE_CASE,
            )
        }
        return alerts.filter { alert ->
            if (alert.affectedLines.isNotEmpty()) {
                alert.affectedLines.any { it.equals(target, ignoreCase = true) }
            } else {
                mentionRegex.containsMatchIn(alert.headerText) ||
                    mentionRegex.containsMatchIn(alert.descriptionText)
            }
        }
    }

    fun toggleFavoriteStop(stop: TransitStop) {
        val state = uiState.value
        val fav = FavoriteStop(
            stopId = stop.stopId,
            stopCode = stop.displayCode,
            name = stop.name,
            lat = stop.lat,
            lon = stop.lon,
            lineCode = state.settings.selectedLine,
            directionId = stop.directionId,
            terminusName = state.terminusForDirection(stop.directionId),
        )
        val (updated, added) = preferences.toggleFavoriteStop(fav)
        val label = formatTurinLabel(stop.name)
        uiState.update {
            it.copy(
                favoriteStops = updated,
                favoriteStopIds = updated.map { favStop -> favStop.stopId }.toSet(),
                statusToast = if (added) {
                    tr("Fermata \"$label\" salvata nei preferiti", "Stop \"$label\" saved to favorites")
                } else {
                    tr("Rimossa dai preferiti", "Removed from favorites")
                },
            )
        }
        widgetCoordinator.regenerateWidgetPreview()
        widgetCoordinator.refreshStopWidgetPreview()
        widgetCoordinator.requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
    }

    fun removeFavoriteStop(stopId: String) {
        val updated = preferences.removeFavoriteStop(stopId)
        uiState.update {
            it.copy(
                favoriteStops = updated,
                favoriteStopIds = updated.map { favStop -> favStop.stopId }.toSet(),
                statusToast = tr("Fermata rimossa dai preferiti", "Stop removed from favorites"),
            )
        }
        widgetCoordinator.regenerateWidgetPreview()
        widgetCoordinator.refreshStopWidgetPreview()
        widgetCoordinator.requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
    }

    fun toggleFavoriteLine(lineCode: String) {
        val raw = lineCode.trim().uppercase().ifBlank { return }
        val cleaned = GtfsRtProtobufParser.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        val (updated, added) = preferences.toggleFavoriteLine(cleaned)
        val settingsNow = uiState.value.settings
        uiState.update {
            it.copy(
                favoriteLines = updated,
                statusToast = if (added) {
                    tr("Linea $cleaned aggiunta ai preferiti", "Line $cleaned added to favorites")
                } else {
                    tr("Linea $cleaned rimossa dai preferiti", "Line $cleaned removed to favorites")
                },
            )
        }
        syncLinePickerState()
        scope.launch(Dispatchers.IO) {
            if (added && settingsNow.notifyFavoriteLineAlerts) {
                val knownAlerts = uiState.value.allAlerts.ifEmpty {
                    repository.getLastCachedSnapshot()?.alerts.orEmpty()
                }
                if (knownAlerts.isNotEmpty()) {
                    FavoriteAlertNotifier.markAlertsSeen(
                        context = appContext,
                        alerts = knownAlerts,
                        favoriteLines = listOf(cleaned),
                    )
                }
            }
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = settingsNow.notifyFavoriteLineAlerts,
                hasFavoriteLines = updated.isNotEmpty(),
            )
            val cachedAlerts = uiState.value.allAlerts.takeIf { it.isNotEmpty() }
                ?: repository.getLastCachedSnapshot()?.alerts
            FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, cachedAlerts)
        }
    }

    fun setNotifyFavoriteLineAlerts(enabled: Boolean) {
        val updated = preferences.updateSettings { it.copy(notifyFavoriteLineAlerts = enabled) }
        val favorites = uiState.value.favoriteLines
        val toast = when {
            !enabled -> tr("Notifiche avvisi disattivate", "Alert notifications disabled")
            favorites.isEmpty() -> tr(
                "Notifiche attivate · aggiungi una linea ai preferiti (★)",
                "Notifications enabled · add a line to favorites (★)",
            )
            favorites.size == 1 -> tr(
                "Notifiche attivate per la linea ${favorites.first()}",
                "Notifications enabled for line ${favorites.first()}",
            )
            else -> tr(
                "Notifiche attivate per ${favorites.size} linee preferite",
                "Notifications enabled for ${favorites.size} favorite lines",
            )
        }
        uiState.update { it.copy(settings = updated, statusToast = toast) }

        scope.launch(Dispatchers.IO) {
            if (enabled) {
                FavoriteAlertNotifier.ensureChannel(appContext)
                val baselineAlerts = uiState.value.allAlerts
                    .ifEmpty { repository.getLastCachedSnapshot()?.alerts.orEmpty() }
                    .ifEmpty { repository.fetchServiceAlertsNow().orEmpty() }
                if (baselineAlerts.isNotEmpty()) {
                    FavoriteAlertNotifier.markAlertsSeen(
                        context = appContext,
                        alerts = baselineAlerts,
                        favoriteLines = favorites.ifEmpty { null },
                    )
                }
                preferences.setAlertBaselineSeeded(true)
            }
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = enabled,
                hasFavoriteLines = favorites.isNotEmpty(),
            )
        }
    }

    fun onNotificationPermissionDenied() {
        val updated = preferences.updateSettings { it.copy(notifyFavoriteLineAlerts = false) }
        uiState.update {
            it.copy(
                settings = updated,
                statusToast = tr("Permesso notifiche non concesso", "Notification permission denied"),
            )
        }
        scope.launch(Dispatchers.IO) {
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = false,
                hasFavoriteLines = false,
            )
        }
    }

    fun toggleNotifyAlertCategory(category: ServiceAlertCategory) {
        val current = preferences.currentSettings().notifyAlertCategories
        val next = if (category in current) current - category else current + category
        updateNotifyAlertCategories(next, newlyAdded = if (category !in current) setOf(category) else emptySet())
    }

    fun toggleAllNotifyAlertCategories(selectAll: Boolean) {
        val current = preferences.currentSettings().notifyAlertCategories
        val all = ServiceAlertCategory.entries.toSet()
        val next = if (selectAll) all else emptySet()
        updateNotifyAlertCategories(next, newlyAdded = next - current)
    }

    private fun updateNotifyAlertCategories(
        next: Set<ServiceAlertCategory>,
        newlyAdded: Set<ServiceAlertCategory>,
    ) {
        val updated = preferences.updateSettings { it.copy(notifyAlertCategories = next) }
        uiState.update { it.copy(settings = updated) }
        if (updated.notifyFavoriteLineAlerts && newlyAdded.isNotEmpty()) {
            val favorites = uiState.value.favoriteLines
            scope.launch(Dispatchers.IO) {
                val active = uiState.value.allAlerts
                    .ifEmpty { repository.getLastCachedSnapshot()?.alerts.orEmpty() }
                    .filter { it.classifyCategory() in newlyAdded }
                if (active.isNotEmpty()) {
                    FavoriteAlertNotifier.markAlertsSeen(
                        context = appContext,
                        alerts = active,
                        favoriteLines = favorites.ifEmpty { null },
                    )
                }
            }
        }
    }

    fun refreshServiceAlerts() {
        if (!uiState.value.settings.showServiceAlerts || uiState.value.isRefreshingAlerts) return
        uiState.update { it.copy(isRefreshingAlerts = true) }
        scope.launch(Dispatchers.IO) {
            try {
                val fresh = repository.fetchServiceAlertsNow()
                if (fresh != null) {
                    val activeLine = preferences.currentSettings().selectedLine
                    val lineAlerts = if (activeLine.isBlank()) {
                        emptyList()
                    } else {
                        filterAlertsForLine(fresh, activeLine)
                    }
                    uiState.update { state ->
                        state.copy(
                            allAlerts = fresh,
                            lineAlerts = lineAlerts,
                            isRefreshingAlerts = false,
                        )
                    }
                    FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, fresh)
                } else {
                    uiState.update { state ->
                        state.copy(
                            isRefreshingAlerts = false,
                            statusToast = tr(
                                "Impossibile aggiornare gli avvisi GTT ora",
                                "Unable to refresh GTT alerts right now",
                            ),
                        )
                    }
                }
            } catch (_: Exception) {
                uiState.update { it.copy(isRefreshingAlerts = false) }
            }
        }
    }

    fun markVisibleAlertsAsSeen() {
        val alerts = uiState.value.allAlerts
        if (alerts.isEmpty()) return
        val favorites = uiState.value.favoriteLines
        scope.launch(Dispatchers.IO) {
            FavoriteAlertNotifier.markAlertsSeen(
                context = appContext,
                alerts = alerts,
                favoriteLines = favorites.ifEmpty { null },
            )
        }
    }

    suspend fun loadRoutePatternsForAlertEditor(lineCode: String): List<RoutePattern> =
        withContext(Dispatchers.IO) {
            val clean = lineCode.trim().uppercase()
            if (clean.isEmpty()) return@withContext emptyList()
            val fast = runCatching { repository.getFastRoutePatternsBatch(setOf(clean))[clean] }.getOrNull()
            if (!fast.isNullOrEmpty()) return@withContext fast
            runCatching { repository.fetchRoutePatterns(clean) }.getOrDefault(emptyList())
        }

    fun saveStopArrivalAlertRule(rule: StopArrivalAlertRule) {
        val updated = preferences.upsertStopArrivalAlertRule(rule)
        uiState.update {
            it.copy(
                stopArrivalAlertRules = updated,
                statusToast = tr(
                    "Avviso salvato · Linea ${rule.lineCode} (${formatTurinLabel(rule.stopName)})",
                    "Alert saved · Line ${rule.lineCode} (${formatTurinLabel(rule.stopName)})",
                ),
            )
        }
        scope.launch(Dispatchers.IO) {
            StopArrivalAlertScheduler.syncSchedule(appContext)
        }
    }

    fun toggleStopArrivalAlertRule(ruleId: String, enabled: Boolean) {
        val updated = preferences.setStopArrivalAlertRuleEnabled(ruleId, enabled)
        uiState.update { it.copy(stopArrivalAlertRules = updated) }
        scope.launch(Dispatchers.IO) {
            if (!enabled) {
                StopArrivalAlertEngine.stopRuleTracking(
                    context = appContext,
                    ruleId = ruleId,
                    markWindowCompleted = false,
                )
            } else {
                StopArrivalAlertScheduler.syncSchedule(appContext)
            }
        }
    }

    fun deleteStopArrivalAlertRule(ruleId: String) {
        scope.launch(Dispatchers.IO) {
            StopArrivalAlertEngine.stopRuleTracking(
                context = appContext,
                ruleId = ruleId,
                markWindowCompleted = false,
            )
            val updated = preferences.deleteStopArrivalAlertRule(ruleId)
            StopArrivalAlertScheduler.syncSchedule(appContext)
            uiState.update {
                it.copy(
                    stopArrivalAlertRules = updated,
                    statusToast = tr("Avviso eliminato", "Alert deleted"),
                )
            }
        }
    }

    fun stopLiveAlertTracking(ruleId: String) {
        scope.launch(Dispatchers.IO) {
            StopArrivalAlertEngine.stopRuleTracking(
                context = appContext,
                ruleId = ruleId,
                markWindowCompleted = false,
            )
            uiState.update {
                it.copy(statusToast = tr("Live Update fermata", "Live Update stopped"))
            }
        }
    }

    fun openStopArrivalAlertTarget(
        lineCode: String,
        stopId: String,
        stopCode: String,
        stopName: String,
        lat: Double,
        lon: Double,
        directionId: Int,
    ) {
        val fav = FavoriteStop(
            stopId = stopId,
            stopCode = stopCode.ifBlank { stopId },
            name = stopName.ifBlank { "Fermata $stopCode" },
            lat = lat,
            lon = lon,
            lineCode = lineCode.trim().uppercase(),
            directionId = directionId,
            terminusName = null,
        )
        openFavoriteStop(fav)
    }
}
