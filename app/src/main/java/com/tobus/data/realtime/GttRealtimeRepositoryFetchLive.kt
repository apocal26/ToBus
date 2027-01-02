// Live vehicle polling pipeline (10-step orchestration) for GttRealtimeRepository.
package com.tobus.data.realtime

import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.feeds.VehicleSourceResult
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.merge.GttLineFromRun
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun GttRealtimeRepository.fetchLiveVehiclesImpl(
    includeSecondaryFeeds: Boolean,
    widgetFastMode: Boolean,
    focusLine: String?,
    dataSourceMode: DataSourceMode,
    includeAlerts: Boolean,
): Result<LiveFeedSnapshot> =
    withContext(Dispatchers.IO) {
        val plan = planLiveVehicleFetch(
            includeSecondaryFeeds = includeSecondaryFeeds,
            widgetFastMode = widgetFastMode,
            focusLine = focusLine,
            dataSourceMode = dataSourceMode,
            includeAlerts = includeAlerts,
        )
        val feeds = fetchParallelVehicleFeeds(plan)
        val mato = collectMatoLiveVehicles(plan, feeds.matoGqlVehicles)
        val initialHealth = evaluateInitialSourceHealth(plan, feeds, mato)
        val resolved = retryFrozenSourcesIfNeeded(plan, feeds, mato, initialHealth)
        val statusAndHealth = buildSourceStatusesAndCacheMetadata(plan, resolved)
        val failure = checkTotalFeedFailure(plan, resolved, statusAndHealth)
        if (failure != null) return@withContext Result.failure(failure)
        val preLock = preparePreLockPollContext(plan, resolved, statusAndHealth)
        val committed = commitLivePollUnderLock(plan, resolved, statusAndHealth, preLock)
        persistLivePollDiskCaches(plan, preLock, committed)
        Result.success(committed.finalSnapshot)
    }

private fun GttRealtimeRepository.planLiveVehicleFetch(
    includeSecondaryFeeds: Boolean,
    widgetFastMode: Boolean,
    focusLine: String?,
    dataSourceMode: DataSourceMode,
    includeAlerts: Boolean,
): LiveVehicleFetchPlan {
    val nowMillis = System.currentTimeMillis()
    val normFocus = focusLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    if (!widgetFastMode && normFocus != null) {
        lastFocusLine = normFocus
    }

    val effectiveMode = if (normFocus == null && dataSourceMode == DataSourceMode.MATO_LIVE) {
        DataSourceMode.AUTO
    } else {
        dataSourceMode
    }
    val useMato = GttRealtimeRepository.shouldRunMatoStream(effectiveMode)
    val useGtt = effectiveMode == DataSourceMode.AUTO || effectiveMode == DataSourceMode.GTT_OFFICIAL
    val useBusOne = (effectiveMode == DataSourceMode.AUTO && (includeSecondaryFeeds || widgetFastMode)) ||
        effectiveMode == DataSourceMode.BUSONE_PROXY
    val allowCrossSourceFallback = effectiveMode == DataSourceMode.AUTO

    if (!widgetFastMode && useMato && normFocus != null) {
        matoMqttClient.ensureHealthyConnection(nowMillis)
    }

    if (!widgetFastMode) {
        if (lastDataSourceMode != null && lastDataSourceMode != effectiveMode) {
            verifiedDropoutGraceCache.clear()
        }
        lastDataSourceMode = effectiveMode
    }

    return LiveVehicleFetchPlan(
        nowMillis = nowMillis,
        normFocus = normFocus,
        effectiveMode = effectiveMode,
        useMato = useMato,
        useGtt = useGtt,
        useBusOne = useBusOne,
        allowCrossSourceFallback = allowCrossSourceFallback,
        widgetFastMode = widgetFastMode,
        includeSecondaryFeeds = includeSecondaryFeeds,
        includeAlerts = includeAlerts,
        gttTimeoutMs = if (widgetFastMode) 5_800L else 8_000L,
        busOneTimeoutMs = if (widgetFastMode) 5_800L else 7_000L,
        matoGqlTimeoutMs = if (widgetFastMode) 4_500L else 6_000L,
    )
}

private suspend fun GttRealtimeRepository.fetchParallelVehicleFeeds(
    plan: LiveVehicleFetchPlan,
): ParallelFeedResponses = coroutineScope {
    val gttJob = if (plan.useGtt) {
        async {
            withTimeoutOrNull(plan.gttTimeoutMs) {
                httpFeeds.fetchVehicleSource(
                    "gtt_official",
                    "GTT Ufficiale",
                    GttRealtimeHttpFeeds.GTT_VP_URLS,
                    plan.nowMillis,
                )
            } ?: VehicleSourceResult(
                snapshot = null,
                status = DataSourceStatus(
                    id = "gtt_official",
                    name = "GTT Ufficiale",
                    isOnline = false,
                    latencyMs = plan.gttTimeoutMs,
                    itemCount = 0,
                    detail = "Timeout",
                ),
                error = IOException("Timeout GTT Ufficiale"),
            )
        }
    } else {
        null
    }
    val busOneJob = if (plan.useBusOne) {
        async {
            withTimeoutOrNull(plan.busOneTimeoutMs) {
                httpFeeds.fetchVehicleSource(
                    "busone_proxy",
                    "BusOne Proxy",
                    GttRealtimeHttpFeeds.BUSONE_VP_URLS,
                    plan.nowMillis,
                )
            } ?: VehicleSourceResult(
                snapshot = null,
                status = DataSourceStatus(
                    id = "busone_proxy",
                    name = "BusOne Proxy",
                    isOnline = false,
                    latencyMs = plan.busOneTimeoutMs,
                    itemCount = 0,
                    detail = "Timeout",
                ),
                error = IOException("Timeout BusOne Proxy"),
            )
        }
    } else {
        null
    }
    val mqttStreamingFocus = !plan.widgetFastMode &&
        matoMqttClient.isConnected() &&
        !plan.normFocus.isNullOrBlank() &&
        matoMqttClient.snapshotFreshVehicles(plan.nowMillis).any {
            it.lineCode.equals(plan.normFocus, ignoreCase = true) ||
                it.rawRouteId.equals(plan.normFocus, ignoreCase = true)
        }
    val matoGqlJob = if (plan.useMato && !plan.normFocus.isNullOrBlank() && !mqttStreamingFocus) {
        async {
            withTimeoutOrNull(plan.matoGqlTimeoutMs) {
                matoGraphQlClient.fetchVehiclePositions(plan.normFocus, plan.nowMillis)
            }.orEmpty()
        }
    } else {
        null
    }
    val tripUpdatesJob = if (plan.includeSecondaryFeeds && !plan.widgetFastMode) {
        async {
            withTimeoutOrNull(6_000L) { httpFeeds.fetchTripUpdatesSource() }
        }
    } else {
        null
    }
    val alertsTtl = if (cachedAlerts.isEmpty()) 20_000L else GttRealtimeRepository.ALERTS_TTL_MS
    val alertsJob = if (plan.includeAlerts && plan.includeSecondaryFeeds && !plan.widgetFastMode && plan.nowMillis - lastAlertsFetchMillis > alertsTtl) {
        async {
            withTimeoutOrNull(5_000L) { httpFeeds.fetchAlertsSource(cachedAlerts.size) }
        }
    } else {
        null
    }

    ParallelFeedResponses(
        gttRes = gttJob?.await(),
        busOneRes = busOneJob?.await(),
        matoGqlVehicles = matoGqlJob?.await().orEmpty(),
        tripRes = tripUpdatesJob?.await(),
        alertsRes = alertsJob?.await(),
    )
}

private suspend fun GttRealtimeRepository.collectMatoLiveVehicles(
    plan: LiveVehicleFetchPlan,
    matoGqlVehicles: List<BusVehicle>,
): MatoLiveBatch {
    var matoMqttVehicles = if (plan.useMato) {
        mergeForegroundWithServiceMatoLive(
            foregroundMato = matoMqttClient.snapshotFreshVehicles(plan.nowMillis),
            focusLine = plan.normFocus,
            nowMillis = plan.nowMillis,
        )
    } else {
        emptyList()
    }
    if (plan.effectiveMode == DataSourceMode.MATO_LIVE &&
        !plan.widgetFastMode &&
        matoMqttVehicles.isEmpty() &&
        matoGqlVehicles.isEmpty() &&
        matoMqttClient.isActiveOrConnecting()
    ) {
        val waitDeadline = System.currentTimeMillis() + 2_400L
        while (System.currentTimeMillis() < waitDeadline) {
            delay(200L)
            val fresh = matoMqttClient.snapshotFreshVehicles(System.currentTimeMillis())
            if (fresh.isNotEmpty()) {
                matoMqttVehicles = fresh
                break
            }
        }
    }
    val matoCombined = if (plan.useMato) {
        GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = matoMqttVehicles,
            gttVehicles = matoGqlVehicles,
            busOneVehicles = emptyList(),
            nowMillis = plan.nowMillis,
        )
    } else {
        emptyList()
    }
    return MatoLiveBatch(
        matoMqttVehicles = matoMqttVehicles,
        matoCombined = matoCombined,
    )
}

private fun GttRealtimeRepository.evaluateInitialSourceHealth(
    plan: LiveVehicleFetchPlan,
    feeds: ParallelFeedResponses,
    mato: MatoLiveBatch,
): InitialSourceHealth {
    val gttVehicles = if (plan.useGtt) feeds.gttRes?.snapshot?.allVehicles.orEmpty() else emptyList()
    val busOneVehicles = if (plan.useBusOne) feeds.busOneRes?.snapshot?.allVehicles.orEmpty() else emptyList()

    val rawReports = HashMap<String, SourceHealthReport>(3)
    if (gttVehicles.isNotEmpty()) {
        rawReports["GTT Ufficiale"] = sourceHealthTracker.recordAndEvaluate("GTT Ufficiale", gttVehicles, plan.normFocus, plan.nowMillis)
    }
    if (busOneVehicles.isNotEmpty()) {
        rawReports["BusOne Proxy"] = sourceHealthTracker.recordAndEvaluate("BusOne Proxy", busOneVehicles, plan.normFocus, plan.nowMillis)
    }
    if (mato.matoCombined.isNotEmpty()) {
        rawReports["MaTO Live"] = sourceHealthTracker.recordAndEvaluate("MaTO Live", mato.matoCombined, plan.normFocus, plan.nowMillis)
    }
    val sourceReports = SourceHealthTracker.refineWithCrossSourceComparison(rawReports)

    return InitialSourceHealth(
        gttVehicles = gttVehicles,
        busOneVehicles = busOneVehicles,
        rawReports = rawReports,
        sourceReports = sourceReports,
    )
}

private suspend fun GttRealtimeRepository.retryFrozenSourcesIfNeeded(
    plan: LiveVehicleFetchPlan,
    feeds: ParallelFeedResponses,
    mato: MatoLiveBatch,
    initialHealth: InitialSourceHealth,
): ResolvedFeedState {
    var busOneRes = feeds.busOneRes
    var busOneVehicles = initialHealth.busOneVehicles
    var matoGqlVehicles = feeds.matoGqlVehicles
    var matoCombined = mato.matoCombined
    val rawReports = initialHealth.rawReports
    var sourceReports = initialHealth.sourceReports

    val gttFrozen = sourceReports["GTT Ufficiale"]?.isFrozenForLine(plan.normFocus ?: "", plan.normFocus) == true
    val busOneFrozen = sourceReports["BusOne Proxy"]?.isFrozenForLine(plan.normFocus ?: "", plan.normFocus) == true
    val anyGtfsFrozen = gttFrozen || busOneFrozen

    if (plan.allowCrossSourceFallback && anyGtfsFrozen) {
        if (!plan.widgetFastMode) {
            val hasFocusedMqtt = plan.normFocus != null && mato.matoMqttVehicles.any {
                it.lineCode.equals(plan.normFocus, ignoreCase = true) ||
                    it.rawRouteId.equals(plan.normFocus, ignoreCase = true)
            }
            if (!hasFocusedMqtt) {
                matoMqttClient.nudgeFocusedLineSubscription(plan.normFocus, plan.nowMillis)
            }
        }

        coroutineScope {
            val retryMatoDeferred = if (!plan.normFocus.isNullOrBlank() && matoGqlVehicles.isEmpty()) {
                matoGraphQlClient.resetPreferredEndpoints()
                async {
                    withTimeoutOrNull(3_500L) {
                        matoGraphQlClient.fetchVehiclePositions(plan.normFocus, plan.nowMillis)
                    }.orEmpty()
                }
            } else {
                null
            }
            val fallbackBusOneDeferred = if (busOneRes == null && gttFrozen) {
                async {
                    withTimeoutOrNull(4_500L) {
                        httpFeeds.fetchVehicleSource(
                            "busone_proxy",
                            "BusOne Proxy",
                            GttRealtimeHttpFeeds.BUSONE_VP_URLS,
                            plan.nowMillis,
                        )
                    }
                }
            } else {
                null
            }

            val retriedMato = retryMatoDeferred?.await().orEmpty()
            if (retriedMato.isNotEmpty()) {
                matoGqlVehicles = retriedMato
                matoCombined = GttRealtimeRepository.mergeMultiSourceVehicles(
                    matoVehicles = mato.matoMqttVehicles,
                    gttVehicles = matoGqlVehicles,
                    busOneVehicles = emptyList(),
                    nowMillis = System.currentTimeMillis(),
                )
                rawReports["MaTO Live"] = sourceHealthTracker.recordAndEvaluate("MaTO Live", matoCombined, plan.normFocus, System.currentTimeMillis())
            }
            val fallbackBusOne = fallbackBusOneDeferred?.await()
            if (fallbackBusOne != null) {
                busOneRes = fallbackBusOne
                busOneVehicles = fallbackBusOne.snapshot?.allVehicles.orEmpty()
                if (busOneVehicles.isNotEmpty()) {
                    rawReports["BusOne Proxy"] = sourceHealthTracker.recordAndEvaluate("BusOne Proxy", busOneVehicles, plan.normFocus, System.currentTimeMillis())
                }
            }
        }
        sourceReports = SourceHealthTracker.refineWithCrossSourceComparison(rawReports)
    } else if (plan.effectiveMode == DataSourceMode.MATO_LIVE && !plan.normFocus.isNullOrBlank() && matoCombined.isEmpty()) {
        if (!plan.widgetFastMode) {
            matoMqttClient.nudgeFocusedLineSubscription(plan.normFocus, plan.nowMillis)
        }
    }

    return ResolvedFeedState(
        gttRes = feeds.gttRes,
        busOneRes = busOneRes,
        gttVehicles = initialHealth.gttVehicles,
        busOneVehicles = busOneVehicles,
        matoMqttVehicles = mato.matoMqttVehicles,
        matoGqlVehicles = matoGqlVehicles,
        matoCombined = matoCombined,
        tripRes = feeds.tripRes,
        alertsRes = feeds.alertsRes,
        sourceReports = sourceReports,
    )
}

private fun GttRealtimeRepository.buildSourceStatusesAndCacheMetadata(
    plan: LiveVehicleFetchPlan,
    resolved: ResolvedFeedState,
): FeedStatusesAndHealth {
    val isMatoOnlyFallbackNow = plan.useMato &&
        !plan.widgetFastMode &&
        resolved.gttVehicles.isEmpty() &&
        resolved.busOneVehicles.isEmpty()
    if (!plan.widgetFastMode) {
        matoMqttClient.setMatoOnlyFallbackActive(isMatoOnlyFallbackNow)
    }

    val finalGttFrozen = plan.allowCrossSourceFallback &&
        resolved.sourceReports["GTT Ufficiale"]?.isFrozenForLine(plan.normFocus ?: "", plan.normFocus) == true
    val finalBusOneFrozen = plan.allowCrossSourceFallback &&
        resolved.sourceReports["BusOne Proxy"]?.isFrozenForLine(plan.normFocus ?: "", plan.normFocus) == true
    val finalMatoFrozen = plan.allowCrossSourceFallback &&
        resolved.sourceReports["MaTO Live"]?.isFrozenForLine(plan.normFocus ?: "", plan.normFocus) == true

    val statuses = mutableListOf<DataSourceStatus>()
    val matoConnecting = plan.useMato && !plan.widgetFastMode && matoMqttClient.isActiveOrConnecting()
    val matoOnline = plan.useMato && ((!plan.widgetFastMode && matoMqttClient.isConnected()) || resolved.matoCombined.isNotEmpty())
    if (plan.useMato && (!plan.widgetFastMode || resolved.matoGqlVehicles.isNotEmpty() || plan.effectiveMode == DataSourceMode.MATO_LIVE)) {
        val matoMode = when {
            plan.effectiveMode == DataSourceMode.MATO_LIVE && resolved.matoCombined.isNotEmpty() -> "Fonte fissa"
            plan.effectiveMode == DataSourceMode.MATO_LIVE && !plan.widgetFastMode && matoMqttClient.isConnected() ->
                buildMatoConnectedIdleDetail(isFixedMato = true, nowMillis = plan.nowMillis)
            plan.effectiveMode == DataSourceMode.MATO_LIVE && matoConnecting ->
                "Fonte fissa · ${matoMqttClient.lastError() ?: "Connessione in corso…"}"
            finalMatoFrozen && resolved.matoCombined.isNotEmpty() -> "GPS fermi · fallback attivo"
            (finalGttFrozen || finalBusOneFrozen) && resolved.matoCombined.isNotEmpty() -> "Priorità attiva"
            resolved.matoMqttVehicles.isNotEmpty() && resolved.matoGqlVehicles.isNotEmpty() -> "MQTT + GraphQL"
            resolved.matoMqttVehicles.isNotEmpty() -> "MQTT Live"
            resolved.matoGqlVehicles.isNotEmpty() -> "GraphQL Live"
            !plan.widgetFastMode && matoMqttClient.isConnected() ->
                buildMatoConnectedIdleDetail(isFixedMato = false, nowMillis = plan.nowMillis)
            else -> matoMqttClient.lastError() ?: "In connessione…"
        }
        statuses.add(
            DataSourceStatus(
                id = "mato_live",
                name = "MaTO Live",
                isOnline = matoOnline,
                latencyMs = 0L,
                itemCount = resolved.matoCombined.size,
                detail = if (resolved.matoCombined.isNotEmpty() && !finalMatoFrozen) {
                    "${resolved.matoCombined.size} mezzi · $matoMode"
                } else {
                    matoMode
                },
            ),
        )
    }
    resolved.gttRes?.let { res ->
        statuses.add(
            when {
                plan.effectiveMode == DataSourceMode.GTT_OFFICIAL && res.status.isOnline ->
                    res.status.copy(detail = "${resolved.gttVehicles.size} mezzi · Fonte fissa")
                finalGttFrozen && res.status.isOnline ->
                    res.status.copy(detail = "GPS fermi · fallback attivo")
                else -> res.status
            },
        )
    }
    resolved.busOneRes?.let { res ->
        statuses.add(
            when {
                plan.effectiveMode == DataSourceMode.BUSONE_PROXY && res.status.isOnline ->
                    res.status.copy(detail = "${resolved.busOneVehicles.size} mezzi · Fonte fissa")
                finalBusOneFrozen && res.status.isOnline ->
                    res.status.copy(detail = "GPS fermi · fallback attivo")
                finalGttFrozen && !finalBusOneFrozen && res.status.isOnline ->
                    res.status.copy(detail = "${resolved.busOneVehicles.size} mezzi · Fallback attivo")
                else -> res.status
            },
        )
    }
    resolved.tripRes?.let {
        statuses.add(it.status)
        if (it.updates.isNotEmpty()) {
            lastTripUpdates = it.updates
            lastTripUpdatesFetchMillis = plan.nowMillis
        }
    }
    if (plan.includeAlerts) {
        val alertsRes = resolved.alertsRes
        if (alertsRes != null) {
            if (alertsRes.alerts != null) {
                cachedAlerts = alertsRes.alerts
                longRunningAlertsFlow.value = alertsRes.longRunning
                lastAlertsFetchMillis = plan.nowMillis
            }
            statuses.add(alertsRes.status)
        } else if (plan.includeSecondaryFeeds && !plan.widgetFastMode) {
            statuses.add(
                DataSourceStatus(
                    id = "gtt_alerts",
                    name = "Avvisi GTT",
                    isOnline = true,
                    latencyMs = 0L,
                    itemCount = cachedAlerts.size,
                    detail = "Cache locale",
                ),
            )
        }
    }

    if (!plan.widgetFastMode || lastSourceReports.isEmpty()) {
        lastSourceReports = resolved.sourceReports
    }

    return FeedStatusesAndHealth(
        statuses = statuses,
        isMatoOnlyFallbackNow = isMatoOnlyFallbackNow,
        matoConnecting = matoConnecting,
        matoOnline = matoOnline,
        finalGttFrozen = finalGttFrozen,
        finalBusOneFrozen = finalBusOneFrozen,
        finalMatoFrozen = finalMatoFrozen,
    )
}

private suspend fun GttRealtimeRepository.checkTotalFeedFailure(
    plan: LiveVehicleFetchPlan,
    resolved: ResolvedFeedState,
    statusAndHealth: FeedStatusesAndHealth,
): Exception? {
    val primarySnap = resolved.gttRes?.snapshot
    val secondarySnap = resolved.busOneRes?.snapshot

    when (plan.effectiveMode) {
        DataSourceMode.GTT_OFFICIAL -> {
            if (primarySnap == null) {
                val err = resolved.gttRes?.error ?: IOException("Feed GTT Ufficiale non raggiungibile")
                if (!plan.widgetFastMode) {
                    outageDetector.onTotalFeedFailure(plan.effectiveMode, err.message, plan.nowMillis)
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.POLL,
                        message = "Poll fallito (GTT Ufficiale fisso)",
                        detail = err.message,
                        severity = DiagSeverity.ERROR,
                    )
                }
                return err
            }
        }
        DataSourceMode.BUSONE_PROXY -> {
            if (secondarySnap == null) {
                val err = resolved.busOneRes?.error ?: IOException("Feed BusOne Proxy non raggiungibile")
                if (!plan.widgetFastMode) {
                    outageDetector.onTotalFeedFailure(plan.effectiveMode, err.message, plan.nowMillis)
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.POLL,
                        message = "Poll fallito (BusOne Proxy fisso)",
                        detail = err.message,
                        severity = DiagSeverity.ERROR,
                    )
                }
                return err
            }
        }
        DataSourceMode.MATO_LIVE -> {
            if (resolved.matoCombined.isEmpty() && !statusAndHealth.matoOnline && !statusAndHealth.matoConnecting) {
                val err = IOException("Feed MaTO Live non raggiungibile")
                if (!plan.widgetFastMode) {
                    outageDetector.onTotalFeedFailure(plan.effectiveMode, err.message, plan.nowMillis)
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.POLL,
                        message = "Poll fallito (MaTO Live fisso)",
                        detail = matoMqttClient.lastError(),
                        severity = DiagSeverity.ERROR,
                    )
                }
                return err
            }
        }
        DataSourceMode.AUTO -> {
            val matoMatchesWidgetFocus = !plan.widgetFastMode ||
                plan.normFocus.isNullOrBlank() ||
                resolved.matoGqlVehicles.isNotEmpty() ||
                resolved.matoCombined.any {
                    it.lineCode.equals(plan.normFocus, ignoreCase = true) ||
                        it.rawRouteId.equals(plan.normFocus, ignoreCase = true)
                }
            val matoFocusedStreamAlive = !plan.widgetFastMode && !plan.normFocus.isNullOrBlank() && statusAndHealth.matoOnline
            if (primarySnap == null && secondarySnap == null && !matoFocusedStreamAlive && (!matoMatchesWidgetFocus || resolved.matoCombined.isEmpty())) {
                val err = resolved.gttRes?.error ?: resolved.busOneRes?.error
                    ?: IOException("Tutte le fonti GTT/MaTO sono irraggiungibili")
                if (!plan.widgetFastMode) {
                    outageDetector.onTotalFeedFailure(plan.effectiveMode, err.message, plan.nowMillis)
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.POLL,
                        message = "Poll AUTO fallito: tutte le fonti irraggiungibili",
                        detail = "gtt=${resolved.gttRes?.error?.message ?: "n/d"} busOne=${resolved.busOneRes?.error?.message ?: "n/d"} mqtt=${matoMqttClient.lastError() ?: "off"}",
                        severity = DiagSeverity.ERROR,
                    )
                }
                return err
            } else if (primarySnap == null && secondarySnap == null && matoFocusedStreamAlive && resolved.matoCombined.isEmpty()) {
                matoMqttClient.nudgeFocusedLineSubscription(plan.normFocus, plan.nowMillis)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.POLL,
                    message = "Poll AUTO in fallback MaTO Live (GTT/BusOne offline, MQTT connesso)",
                    detail = "linea=${plan.normFocus} stagedRetained=${matoMqttClient.stagedRetainedCount()} gtt=${resolved.gttRes?.error?.message ?: "n/d"} busOne=${resolved.busOneRes?.error?.message ?: "n/d"}",
                    severity = DiagSeverity.WARN,
                )
            }
        }
    }
    return null
}

private suspend fun GttRealtimeRepository.preparePreLockPollContext(
    plan: LiveVehicleFetchPlan,
    resolved: ResolvedFeedState,
    statusAndHealth: FeedStatusesAndHealth,
): PreLockPollContext {
    val activeTripUpdates = resolved.tripRes?.updates ?: freshCachedTripUpdates(plan.nowMillis)
    val healthyOfficialGtfsOnline = (resolved.gttVehicles.isNotEmpty() && !statusAndHealth.finalGttFrozen) ||
        (resolved.busOneVehicles.isNotEmpty() && !statusAndHealth.finalBusOneFrozen)
    val staticTripDirs = if (!plan.normFocus.isNullOrBlank() && staticRouteStore.hasCachedGtfsZip()) {
        staticRouteStore.getTripDirectionsForLineIfZipReady(plan.normFocus)
    } else {
        emptyMap()
    }
    if (!plan.widgetFastMode && staticRouteStore.hasCachedGtfsZip()) {
        GttLineFromRun.linesToLoad.forEach { staticRouteStore.getTripDirectionsForLineIfZipReady(it) }
    }
    return PreLockPollContext(
        activeTripUpdates = activeTripUpdates,
        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        staticTripDirs = staticTripDirs,
    )
}

private fun GttRealtimeRepository.persistLivePollDiskCaches(
    plan: LiveVehicleFetchPlan,
    preLock: PreLockPollContext,
    committed: CommittedPollResult,
) {
    if (committed.rawSummaries.size > 1 ||
        (plan.effectiveMode != DataSourceMode.MATO_LIVE && committed.rawSummaries.isNotEmpty())
    ) {
        diskCache.saveActiveLinesCache(committed.rawSummaries)
    }
    if (!plan.normFocus.isNullOrBlank()) {
        val rawLineBuses = committed.enriched.filter {
            it.lineCode.equals(plan.normFocus, ignoreCase = true) ||
                it.rawRouteId.equals(plan.normFocus, ignoreCase = true)
        }
        val cachedPatterns = routeGeometryService.getMemoryCachedPatterns(plan.normFocus)
        val validatedLineBuses = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
            vehicles = rawLineBuses,
            routePatterns = cachedPatterns,
            nowMillis = committed.commitNowMillis,
            healthyOfficialGtfsOnline = preLock.healthyOfficialGtfsOnline,
        )
        if (validatedLineBuses.isNotEmpty()) {
            saveWidgetLineVehiclesCache(plan.normFocus, committed.commitNowMillis, validatedLineBuses, confirmedEmpty = false)
        } else if (preLock.healthyOfficialGtfsOnline) {
            // Only mark a line as confirmed-empty when official citywide feeds are actually
            // healthy and populated; never overwrite disk cache with 0 buses during an
            // official-GPS 0-vehicle blackout.
            saveWidgetLineVehiclesCache(plan.normFocus, committed.commitNowMillis, emptyList(), confirmedEmpty = true)
        }
    }
}

/**
 * A read made for a widget became the app's own snapshot: the official positions it is made of must be known too. The MaTO stream
 * rebuilds the selected line from them; not finding them, it took GTT for silent and dropped every vehicle it had not heard yet.
 * With the network just back, line 10 went from 6 trams to 3 and took 6 seconds to recover (25/12/2026).
 *
 * Null means "did not answer": what is known stays, and expires by itself after [GttVehicleMergeEngine.OVERLAY_HTTP_CACHE_TTL_MS].
 */
internal fun GttRealtimeRepository.rememberOfficialInputsOfWidgetRead(
    gttVehicles: List<BusVehicle>?,
    busOneVehicles: List<BusVehicle>?,
    atMillis: Long,
) {
    if (gttVehicles != null) {
        lastGttRawVehicles = gttVehicles
        lastGttFetchedAtMillis = atMillis
    }
    if (busOneVehicles != null) {
        lastBusOneRawVehicles = busOneVehicles
        lastBusOneFetchedAtMillis = atMillis
    }
}
