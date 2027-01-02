package com.tobus.ui.state

import com.tobus.data.preferences.checkedAlertDirections
import com.tobus.data.preferences.checkedFavoriteDirections
import com.tobus.data.preferences.deleteStopArrivalAlertRule
import com.tobus.data.preferences.markAlertFingerprintsRead
import com.tobus.data.preferences.removeFavoriteStop
import com.tobus.data.preferences.reorderFavoriteLines
import com.tobus.data.preferences.replaceFavoriteStop
import com.tobus.data.preferences.replaceStopArrivalAlertRule
import com.tobus.data.preferences.saveCheckedAlertDirections
import com.tobus.data.preferences.saveCheckedFavoriteDirections
import com.tobus.data.preferences.setAlertBaselineSeeded
import com.tobus.data.preferences.setStopArrivalAlertRuleEnabled
import com.tobus.data.preferences.toggleFavoriteLine
import com.tobus.data.preferences.toggleFavoriteStop
import com.tobus.data.preferences.updateSettings
import com.tobus.data.preferences.upsertStopArrivalAlertRule
import android.content.Context
import com.tobus.core.lineDisplayName
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.model.transit.stopNameLabel
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.core.GttIdentifiers
import com.tobus.launcher.AppShortcutsManager
import com.tobus.map.WidgetMapCameraAndScale
import com.tobus.notifications.FavoriteAlertNotifier
import com.tobus.notifications.FavoriteAlertsScheduler
import com.tobus.notifications.StopArrivalAlertEngine
import com.tobus.notifications.StopArrivalAlertScheduler
import com.tobus.widget.FavoriteAlertsWidgetProvider
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val openStopOnItsLine: (FavoriteStop) -> Unit,
) {
    private val alertMentionRegexCache = ConcurrentHashMap<String, Regex>()

    fun filterAlertsForLine(
        alerts: List<ServiceAlertInfo>,
        lineCode: String,
    ): List<ServiceAlertInfo> = filterAlertsForLineShared(alerts, lineCode, alertMentionRegexCache)

    companion object {
        /** Destination of the first run of [lineCode] that declares one: another line's would be shown as its own. */
        internal fun destinationOfLine(arrivals: List<StopArrival>, lineCode: String): String? = arrivals.firstOrNull {
            it.lineCode.trim().equals(lineCode, ignoreCase = true) &&
                it.headsign.isNotBlank() && !it.headsign.startsWith("Linea ", ignoreCase = true)
        }?.headsign

        /**
         * Gives each saved favourite the direction its line really has there; true if any changed. One starred while
         * looking at another line carries a guess (0), and settings and widgets coloured it as the opposite direction.
         * Each is checked once; without the paths of its line it is retried at the next start.
         */
        internal suspend fun correctFavoriteDirections(
            preferences: ToBusPreferences,
            loadPatterns: suspend (lineCode: String) -> List<RoutePattern>,
        ): Boolean {
            fun key(fav: FavoriteStop) = "${fav.stopId}|${fav.lineCode}|${fav.directionId}"
            val alreadyChecked = preferences.checkedFavoriteDirections()
            var changed = false
            val checked = preferences.currentFavoriteStops().filter { it.lineCode.isNotBlank() }.mapNotNull { fav ->
                if (key(fav) in alreadyChecked) return@mapNotNull key(fav)
                val patterns = loadPatterns(fav.lineCode)
                if (patterns.isEmpty()) return@mapNotNull null
                // Same rule as the map widget; where both directions call, the saved one stays
                val placed = WidgetMapCameraAndScale.withDirectionOnLine(listOf(fav), fav.lineCode, patterns).single()
                if (placed != fav && preferences.replaceFavoriteStop(expected = fav, replacement = placed)) changed = true
                key(placed)
            }.toSet()
            if (checked != alreadyChecked) preferences.saveCheckedFavoriteDirections(checked)
            return changed
        }

        /** The drawn paths that call at [stop]. */
        private fun pathsThrough(patterns: List<RoutePattern>, stop: TransitStop): List<RoutePattern> =
            patterns.filter { pat -> pat.stops.containsStop(stop) }

        private fun List<TransitStop>.containsStop(stop: TransitStop): Boolean = any { s ->
            s.stopId.equals(stop.stopId, ignoreCase = true) ||
                s.stopCode.equals(stop.displayCode, ignoreCase = true) ||
                s.displayCode.equals(stop.displayCode, ignoreCase = true)
        }

        /**
         * True if the line calls at the stop of [rule] in its direction, on any day: then the direction is not wrong.
         *
         * The drawn paths cannot tell, they only have today's main one. On 25/12/2026 line 67 calls at Ada Negri one way
         * only, while on weekdays 38 runs call there the other way: a right Mon-Fri alert was turned round and would have
         * announced the wrong buses (128 stop-line pairs even on a normal Tuesday).
         */
        internal fun isDirectionServed(
            rule: StopArrivalAlertRule,
            stopsByDirection: Map<Int, List<TransitStop>>,
        ): Boolean = stopsByDirection[rule.directionId].orEmpty().containsStop(rule.toTransitStop())

        /**
         * [rule] with the only direction that serves its stop: the one of the drawn paths or, for a stop they miss,
         * [runsDirection]. Where both directions call, the one the user chose stays.
         */
        internal fun withDirection(
            rule: StopArrivalAlertRule,
            patterns: List<RoutePattern>,
            runsDirection: Int?,
        ): StopArrivalAlertRule {
            val onPath = pathsThrough(patterns, rule.toTransitStop()).map { it.directionId }.distinct()
            val direction = (if (onPath.isEmpty()) runsDirection else onPath.singleOrNull()) ?: return rule
            if (direction == rule.directionId) return rule
            // A terminus read from the wrong path goes with it; one that came from an arrival was already right
            val wrongTermini = patterns.filter { it.directionId == rule.directionId }.mapNotNull { it.terminusName() }
            val terminus = rule.terminusName?.takeIf { saved -> wrongTermini.none { it.equals(shortTurinPlaceName(saved), ignoreCase = true) } }
                ?: patterns.firstOrNull { it.directionId == direction }?.terminusName()
            return rule.copy(directionId = direction, terminusName = terminus)
        }

        /**
         * Direction and terminus an alert must follow. It is the only thing the alert trusts: a wrong direction
         * announces the vehicles going the other way and never the right ones.
         *
         * [runsDirection] comes from the runs scheduled at the stop. It replaced "nearest stop of the line within
         * 80 m", which picked the pole across the street: wrong 271 times out of 291 on Tuesday 29/12/2026. It also wins
         * over the drawn paths, which only have the main one of each direction: at Genova (3504) that is the 67 to
         * Moncalieri, and an alert for the runs to Piazza Arbarello followed the buses going the other way (128
         * stop-line pairs, 698 runs that day).
         */
        internal fun resolveDirectionForStopOnLine(
            patterns: List<RoutePattern>,
            stop: TransitStop,
            headsign: String?,
            isCurrentlySelectedLine: Boolean,
            runsDirection: Int?,
        ): Pair<Int, String?> {
            val cleanHeadsign = headsign?.trim()?.takeIf { it.isNotEmpty() }
            val exactMatches = pathsThrough(patterns, stop)
            val bestExact = if (runsDirection != null) {
                exactMatches.firstOrNull { it.directionId == runsDirection }
            } else {
                exactMatches.firstOrNull { pat ->
                    val term = pat.terminusName()?.trim().orEmpty()
                    cleanHeadsign != null && term.isNotEmpty() &&
                        (term.contains(cleanHeadsign, ignoreCase = true) || cleanHeadsign.contains(term, ignoreCase = true))
                }
                    ?: exactMatches.firstOrNull { isCurrentlySelectedLine && it.directionId == stop.directionId }
                    ?: exactMatches.firstOrNull()
            }
            if (bestExact != null) {
                return bestExact.directionId to (bestExact.terminusName()?.takeIf { it.isNotBlank() } ?: cleanHeadsign)
            }

            val directionId = runsDirection
                ?: GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(stop, patterns, listOfNotNull(cleanHeadsign))
                ?: return stop.directionId to cleanHeadsign
            // The drawn path of this direction does not call here, so its terminus may not be where these runs go
            val terminus = patterns.firstOrNull { it.directionId == directionId }?.terminusName()
            return directionId to (cleanHeadsign ?: terminus?.takeIf { it.isNotBlank() })
        }

        private val sharedMentionRegexCache = ConcurrentHashMap<String, Regex>()

        fun filterAlertsForLine(
            alerts: List<ServiceAlertInfo>,
            lineCode: String,
        ): List<ServiceAlertInfo> = filterAlertsForLineShared(alerts, lineCode, sharedMentionRegexCache)

        private fun filterAlertsForLineShared(
            alerts: List<ServiceAlertInfo>,
            lineCode: String,
            regexCache: ConcurrentHashMap<String, Regex>,
        ): List<ServiceAlertInfo> {
            val target = lineCode.trim().uppercase()
            if (target.isEmpty()) return emptyList()
            val mentionRegex = regexCache.getOrPut(target) {
                Regex(
                    pattern = "\\b(?:linea|linee)\\b[^.\\n]{0,45}\\b${Regex.escape(target)}\\b",
                    option = RegexOption.IGNORE_CASE,
                )
            }
            return alerts.filter { alert ->
                if (alert.isSingleVehicleCapacityNotice()) return@filter false
                if (alert.affectedLines.isNotEmpty()) {
                    alert.affectedLines.any { it.equals(target, ignoreCase = true) }
                } else {
                    mentionRegex.containsMatchIn(alert.headerText) ||
                        mentionRegex.containsMatchIn(alert.descriptionText)
                }
            }
        }
    }

    fun toggleFavoriteStop(stop: TransitStop) {
        val state = uiState.value
        val matchedPattern = state.routePatterns.firstOrNull { pat ->
            pat.stops.any {
                it.stopId.equals(stop.stopId, ignoreCase = true) ||
                    it.stopCode.equals(stop.displayCode, ignoreCase = true)
            }
        }
        val isMetroStop = stop.name.trim().startsWith("METRO", ignoreCase = true) ||
            stop.displayCode.trim().toIntOrNull() in 8200..8299
        val isCurrentSelectedStop = state.selectedStop?.stopId.equals(stop.stopId, ignoreCase = true)
        val currentArrivals = if (isCurrentSelectedStop) state.stopArrivals else emptyList()
        val resolvedLineCode: String
        val resolvedDirId: Int
        val resolvedTerminus: String?
        if (matchedPattern != null) {
            resolvedLineCode = state.settings.selectedLine
            resolvedDirId = matchedPattern.directionId
            resolvedTerminus = state.terminusForDirection(matchedPattern.directionId)
        } else {
            val topArrival = currentArrivals.firstOrNull()
            resolvedLineCode = when {
                topArrival != null && topArrival.lineCode.isNotBlank() -> topArrival.lineCode.trim().uppercase()
                isMetroStop -> GttIdentifiers.LINE_CODE_METRO
                else -> ""
            }
            resolvedDirId = stop.directionId
            resolvedTerminus = destinationOfLine(currentArrivals, resolvedLineCode)
        }
        val fav = FavoriteStop(
            stopId = stop.stopId,
            stopCode = stop.displayCode,
            name = stop.name,
            lat = stop.lat,
            lon = stop.lon,
            lineCode = resolvedLineCode,
            directionId = resolvedDirId,
            terminusName = resolvedTerminus,
        )
        val wasFavorite = preferences.currentFavoriteStops().any { it.stopId.equals(fav.stopId, ignoreCase = true) }
        val (updated, added) = preferences.toggleFavoriteStop(fav)
        val label = stopNameLabel(stop.name)
        if (!added && !wasFavorite) {
            val limit = ToBusPreferences.MAX_FAVORITES
            uiState.update {
                it.copy(
                    statusToast = tr(
                        "Hai già $limit fermate preferite, il massimo. Togline una per aggiungere \"$label\"",
                        "You already have $limit favorite stops, the maximum. Remove one to add \"$label\"",
                    ),
                )
            }
            return
        }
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
        syncLinePickerState()
        widgetCoordinator.regenerateWidgetPreview()
        widgetCoordinator.refreshStopWidgetPreview()
        widgetCoordinator.requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
        val favLinesSnapshot = uiState.value.favoriteLines
        scope.launch(Dispatchers.IO) {
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = updated,
                favoriteLines = favLinesSnapshot,
            )
            if (added) runSuspendCatching { correctSavedFavoriteDirections() }
        }
    }

    /** See [correctFavoriteDirections]; also refreshes what is on screen. */
    suspend fun correctSavedFavoriteDirections() {
        if (!correctFavoriteDirections(preferences, ::loadRoutePatternsForAlertEditor)) return
        uiState.update { it.copy(favoriteStops = preferences.currentFavoriteStops()) }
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
        syncLinePickerState()
        widgetCoordinator.regenerateWidgetPreview()
        widgetCoordinator.refreshStopWidgetPreview()
        widgetCoordinator.requestWidgetUpdatesAsync(includeMap = true, includeStops = true)
        val favLinesSnapshot = uiState.value.favoriteLines
        scope.launch(Dispatchers.IO) {
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = updated,
                favoriteLines = favLinesSnapshot,
            )
        }
    }

    fun toggleFavoriteLine(lineCode: String, showToast: Boolean = true, atEnd: Boolean = false) {
        val raw = lineCode.trim().uppercase().ifBlank { return }
        val cleaned = GttIdentifiers.normalizeGttLineCode(raw)
            .takeIf { it.isNotBlank() && it != "?" } ?: raw
        val wasFavorite = preferences.currentFavoriteLines().any { it.equals(cleaned, ignoreCase = true) }
        val (updated, added) = preferences.toggleFavoriteLine(cleaned, atEnd)
        // Refused, the list is full. The picker says so by itself: a message from here would open behind it
        if (!added && !wasFavorite) return
        val settingsNow = uiState.value.settings
        uiState.update {
            it.copy(
                favoriteLines = updated,
                statusToast = if (!showToast) {
                    it.statusToast
                } else if (added) {
                    tr("Linea ${lineDisplayName(cleaned)} aggiunta ai preferiti", "Line ${lineDisplayName(cleaned)} added to favorites")
                } else {
                    tr("Linea ${lineDisplayName(cleaned)} rimossa dai preferiti", "Line ${lineDisplayName(cleaned)} removed from favorites")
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
                ?: repository.lastKnownAlertsOrNull()
            FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, cachedAlerts)
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = uiState.value.favoriteStops,
                favoriteLines = updated,
            )
        }
    }

    fun reorderFavoriteLines(orderedLines: List<String>) {
        val updated = preferences.reorderFavoriteLines(orderedLines)
        if (updated == uiState.value.favoriteLines) return
        uiState.update { it.copy(favoriteLines = updated) }
        syncLinePickerState()
        scope.launch(Dispatchers.IO) {
            val cachedAlerts = uiState.value.allAlerts.takeIf { it.isNotEmpty() }
                ?: repository.lastKnownAlertsOrNull()
            FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, cachedAlerts)
            AppShortcutsManager.syncDynamicShortcuts(
                context = appContext,
                favoriteStops = uiState.value.favoriteStops,
                favoriteLines = updated,
            )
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
                "Notifiche attivate per la linea ${lineDisplayName(favorites.first())}",
                "Notifications enabled for line ${lineDisplayName(favorites.first())}",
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
                val cachedAlerts = uiState.value.allAlerts
                    .ifEmpty { repository.getLastCachedSnapshot()?.alerts.orEmpty() }
                val baselineAlerts = cachedAlerts.takeIf { it.isNotEmpty() }
                    ?: repository.fetchServiceAlertsNow()
                if (baselineAlerts != null) {
                    if (baselineAlerts.isNotEmpty()) {
                        FavoriteAlertNotifier.markAlertsSeen(
                            context = appContext,
                            alerts = baselineAlerts,
                            favoriteLines = favorites.ifEmpty { null },
                        )
                    }
                    preferences.setAlertBaselineSeeded(true)
                }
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
                    val nowEpochSec = System.currentTimeMillis() / 1000L
                    val generalAlerts = ServiceAlertOrganizer.filterOutVehicleCapacityAlerts(fresh)
                    val crowdedByFleet = ServiceAlertOrganizer.extractActiveVehicleCapacityAlerts(fresh, nowEpochSec)
                    val lineAlerts = if (activeLine.isBlank()) {
                        emptyList()
                    } else {
                        filterAlertsForLine(generalAlerts, activeLine)
                    }
                    uiState.update { state ->
                        state.copy(
                            allAlerts = generalAlerts,
                            lineAlerts = lineAlerts,
                            alertsKnown = true,
                            crowdedVehicleAlerts = crowdedByFleet,
                            isRefreshingAlerts = false,
                        )
                    }
                    FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, generalAlerts)
                } else {
                    uiState.update { state ->
                        state.copy(
                            isRefreshingAlerts = false,
                            // With no notice ever read, the alerts window says it itself, with its own "Riprova"
                            statusToast = if (state.alertsKnown) {
                                tr("Impossibile aggiornare gli avvisi GTT ora", "Unable to refresh GTT alerts right now")
                            } else {
                                state.statusToast
                            },
                        )
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                uiState.update { it.copy(isRefreshingAlerts = false) }
                throw c
            } catch (_: Exception) {
                uiState.update { it.copy(isRefreshingAlerts = false) }
            }
        }
    }

    fun markVisibleAlertsAsSeen() {
        val state = uiState.value
        val alerts = if (state.allAlerts.isNotEmpty()) state.allAlerts else state.lineAlerts
        if (alerts.isEmpty()) return
        val readFps = HashSet<String>(alerts.size * 2)
        for (alert in alerts) {
            readFps.addAll(FavoriteAlertNotifier.computeAlertFingerprints(alert))
        }
        for (alert in state.lineAlerts) {
            readFps.addAll(FavoriteAlertNotifier.computeAlertFingerprints(alert))
        }
        if (readFps.isNotEmpty() && !state.readAlertFingerprints.containsAll(readFps)) {
            uiState.update { current ->
                current.copy(readAlertFingerprints = current.readAlertFingerprints + readFps)
            }
        }
        val favorites = state.favoriteLines
        scope.launch(Dispatchers.IO) {
            if (readFps.isNotEmpty()) {
                preferences.markAlertFingerprintsRead(readFps)
            }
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
            val fast = runSuspendCatching { repository.getFastRoutePatternsBatch(setOf(clean))[clean] }.getOrNull()
            if (!fast.isNullOrEmpty()) return@withContext fast
            runSuspendCatching { repository.fetchRoutePatterns(clean) }.getOrDefault(emptyList())
        }

    fun saveStopArrivalAlertRule(rule: StopArrivalAlertRule) {
        scope.launch(Dispatchers.IO) {
            val updated = preferences.upsertStopArrivalAlertRule(withProvenDirection(rule) ?: rule)
            uiState.update {
                it.copy(
                    stopArrivalAlertRules = updated,
                    statusToast = tr(
                        "Avviso salvato · Linea ${lineDisplayName(rule.lineCode)} (${stopNameLabel(rule.stopName)})",
                        "Alert saved · Line ${lineDisplayName(rule.lineCode)} (${stopNameLabel(rule.stopName)})",
                    ),
                )
            }
            StopArrivalAlertScheduler.syncSchedule(appContext)
        }
    }

    /** `null` when it cannot be told now (no patterns, no timetable on the phone, no run in the next days). */
    private suspend fun withProvenDirection(rule: StopArrivalAlertRule): StopArrivalAlertRule? {
        val stop = rule.toTransitStop()
        val patterns = loadRoutePatternsForAlertEditor(rule.lineCode)
        if (patterns.isEmpty()) return null
        val stopsByDirection = repository.getLineStopsByDirection(rule.lineCode)
        if (stopsByDirection.isEmpty()) return null
        if (isDirectionServed(rule, stopsByDirection)) return rule
        val runsDirection = if (pathsThrough(patterns, stop).isEmpty()) {
            // The first days the alert works on: a Mon-Fri one saved on a Sunday has no run "today". Three, because
            // each costs a scan of the timetable and holidays come at most two in a row
            ArrivalScheduleCalculator.nextDayOffsets(rule.daysOfWeek, System.currentTimeMillis()).take(3)
                .firstNotNullOfOrNull { repository.directionOfScheduledRuns(stop, rule.lineCode, headsign = null, it) }
                ?: return null
        } else {
            null
        }
        return withDirection(rule, patterns, runsDirection)
    }

    /**
     * Corrects the direction of the recurring alerts saved by v1.1.0 or restored from its backups: a wrong one never
     * announces the right vehicles. Each alert is checked once; one that cannot be checked is retried at next start.
     */
    suspend fun correctSavedAlertDirections() {
        val rules = preferences.currentStopArrivalAlertRules().filter { !it.isOneShot }
        val alreadyChecked = preferences.checkedAlertDirections()
        val checked = rules.mapNotNull { rule ->
            if (directionCheckKey(rule) in alreadyChecked) return@mapNotNull directionCheckKey(rule)
            val proven = withProvenDirection(rule) ?: return@mapNotNull null
            if (proven != rule) preferences.replaceStopArrivalAlertRule(expected = rule, replacement = proven)
            directionCheckKey(proven)
        }.toSet()
        if (checked != alreadyChecked) preferences.saveCheckedAlertDirections(checked)
    }

    private fun directionCheckKey(rule: StopArrivalAlertRule) =
        "${rule.id}|${rule.lineCode}|${rule.stopId}|${rule.directionId}"

    fun toggleStopArrivalAlertRule(ruleId: String, enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            val updated = preferences.setStopArrivalAlertRuleEnabled(ruleId, enabled)
            uiState.update { it.copy(stopArrivalAlertRules = updated) }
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
                it.copy(statusToast = tr("Notifica live interrotta", "Live Update stopped"))
            }
        }
    }

    fun createQuickOneShotAlert(
        stop: TransitStop,
        lineCode: String,
        headsign: String?,
        startNow: Boolean,
        startMinuteOfDay: Int?,
        leadMinutes: Int,
        explicitStartEpochMillis: Long? = null,
    ) {
        val rawLine = lineCode.trim().uppercase()
        val cleanLine = GttIdentifiers.normalizeGttLineCode(rawLine)
            .takeIf { it.isNotBlank() && it != "?" } ?: rawLine
        if (cleanLine.isEmpty()) return

        if (GttIdentifiers.isNonLiveTrackedLine(cleanLine)) {
            uiState.update {
                it.copy(
                    statusToast = tr(
                        "La linea ${lineDisplayName(cleanLine)} non ha posizione GPS live per gli avvisi",
                        "Line ${lineDisplayName(cleanLine)} has no live GPS tracking for arrival alerts",
                    ),
                )
            }
            return
        }

        val clampedLead = leadMinutes.coerceIn(3, 30)
        scope.launch(Dispatchers.IO) {
            val nowMillis = System.currentTimeMillis()
            val state = uiState.value
            val patterns = if (state.settings.selectedLine.equals(cleanLine, ignoreCase = true) &&
                state.routePatterns.isNotEmpty()
            ) {
                state.routePatterns
            } else {
                loadRoutePatternsForAlertEditor(cleanLine)
            }

            val resolvedDirectionAndTerminus = resolveDirectionForStopOnLine(
                patterns = patterns,
                stop = stop,
                headsign = headsign,
                isCurrentlySelectedLine = state.settings.selectedLine.equals(cleanLine, ignoreCase = true),
                runsDirection = repository.directionOfScheduledRuns(stop, cleanLine, headsign),
            )
            val resolvedDirectionId = resolvedDirectionAndTerminus.first
            val resolvedTerminus = resolvedDirectionAndTerminus.second

            val startEpochMillis = if (startNow) {
                nowMillis
            } else {
                val romeTz = TimeZone.getTimeZone("Europe/Rome")
                val fallbackMinute = Calendar.getInstance(romeTz).let { cal ->
                    cal.timeInMillis = nowMillis + 15L * 60L * 1000L
                    cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                }
                val minuteOfDay = startMinuteOfDay ?: fallbackMinute
                if (explicitStartEpochMillis != null) {
                    ArrivalScheduleCalculator.resolveOneShotStartEpochMillis(explicitStartEpochMillis, minuteOfDay, nowMillis)
                } else {
                    ArrivalScheduleCalculator.computeOneShotStartEpochMillis(minuteOfDay, nowMillis)
                }
            }
            val startsNow = startEpochMillis <= nowMillis
            val endEpochMillis = startEpochMillis + ArrivalScheduleCalculator.ONE_SHOT_SEARCH_DURATION_MS

            // Replace any existing one-shot rule for the same (line, stop) so there are never duplicates.
            val existingDuplicates = preferences.currentStopArrivalAlertRules().filter { existing ->
                existing.isOneShot &&
                    existing.lineCode.equals(cleanLine, ignoreCase = true) &&
                    (existing.stopId.equals(stop.stopId, ignoreCase = true) ||
                        existing.stopCode.equals(stop.displayCode, ignoreCase = true))
            }
            for (dup in existingDuplicates) {
                StopArrivalAlertEngine.stopRuleTracking(
                    context = appContext,
                    ruleId = dup.id,
                    markWindowCompleted = false,
                )
                preferences.deleteStopArrivalAlertRule(dup.id)
            }

            val newRule = StopArrivalAlertRule(
                id = UUID.randomUUID().toString(),
                enabled = true,
                lineCode = cleanLine,
                stopId = stop.stopId,
                stopCode = stop.displayCode,
                stopName = stop.name,
                directionId = resolvedDirectionId,
                terminusName = resolvedTerminus,
                lat = stop.lat,
                lon = stop.lon,
                daysOfWeek = emptySet(),
                leadMinutes = clampedLead,
                notifyAllBusesInWindow = false,
                isOneShot = true,
                oneShotStartEpochMillis = startEpochMillis,
                oneShotEndEpochMillis = endEpochMillis,
            )

            val updatedRules = preferences.upsertStopArrivalAlertRule(newRule)
            val toast = if (startsNow) {
                tr(
                    "Avviso rapido attivo · Linea ${lineDisplayName(cleanLine)} (≤ $clampedLead min)",
                    "Quick alert active · Line ${lineDisplayName(cleanLine)} (≤ $clampedLead min)",
                )
            } else {
                val romeTz = TimeZone.getTimeZone("Europe/Rome")
                val startCal = Calendar.getInstance(romeTz).apply { timeInMillis = startEpochMillis }
                val timeLabel = TimeWindow.formatMinuteOfDay(
                    startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE),
                )
                val day = ArrivalScheduleCalculator.turinDayName(startEpochMillis, nowMillis)
                tr(
                    "Avviso rapido programmato · Linea ${lineDisplayName(cleanLine)} · $day dalle $timeLabel",
                    "Quick alert scheduled · Line ${lineDisplayName(cleanLine)} · $day from $timeLabel",
                )
            }
            uiState.update {
                it.copy(
                    stopArrivalAlertRules = updatedRules,
                    statusToast = toast,
                )
            }

            if (startsNow) {
                StopArrivalAlertEngine.evaluateTick(
                    context = appContext,
                    triggerTag = "ONE-SHOT-START",
                )
            } else {
                StopArrivalAlertScheduler.syncSchedule(appContext, nowMillis)
            }
        }
    }

    fun cancelQuickOneShotAlert(ruleId: String) {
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
                    statusToast = tr("Avviso rapido annullato", "Quick alert cancelled"),
                )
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
        val resolvedCode = stopCode.ifBlank { stopId }
        val fav = FavoriteStop(
            stopId = stopId,
            stopCode = resolvedCode,
            name = stopName.ifBlank { tr("Fermata $resolvedCode", "Stop $resolvedCode") },
            lat = lat,
            lon = lon,
            lineCode = lineCode.trim().uppercase(),
            directionId = directionId,
            terminusName = null,
        )
        openStopOnItsLine(fav)
    }
}
