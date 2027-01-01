package com.tobus.data.realtime

import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.feeds.VehicleSourceResult
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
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

        val gttTimeoutMs = if (widgetFastMode) 5_800L else 8_000L
        val busOneTimeoutMs = if (widgetFastMode) 5_800L else 7_000L
        val matoGqlTimeoutMs = if (widgetFastMode) 4_500L else 6_000L

        coroutineScope {
            val gttJob = if (useGtt) {
                async {
                    withTimeoutOrNull(gttTimeoutMs) {
                        httpFeeds.fetchVehicleSource(
                            "gtt_official",
                            "GTT Ufficiale",
                            GttRealtimeHttpFeeds.GTT_VP_URLS,
                            nowMillis,
                        )
                    } ?: VehicleSourceResult(
                        snapshot = null,
                        status = DataSourceStatus(
                            id = "gtt_official",
                            name = "GTT Ufficiale",
                            isOnline = false,
                            latencyMs = gttTimeoutMs,
                            itemCount = 0,
                            detail = "Timeout",
                        ),
                        error = IOException("Timeout GTT Ufficiale"),
                    )
                }
            } else {
                null
            }
            val busOneJob = if (useBusOne) {
                async {
                    withTimeoutOrNull(busOneTimeoutMs) {
                        httpFeeds.fetchVehicleSource(
                            "busone_proxy",
                            "BusOne Proxy",
                            GttRealtimeHttpFeeds.BUSONE_VP_URLS,
                            nowMillis,
                        )
                    } ?: VehicleSourceResult(
                        snapshot = null,
                        status = DataSourceStatus(
                            id = "busone_proxy",
                            name = "BusOne Proxy",
                            isOnline = false,
                            latencyMs = busOneTimeoutMs,
                            itemCount = 0,
                            detail = "Timeout",
                        ),
                        error = IOException("Timeout BusOne Proxy"),
                    )
                }
            } else {
                null
            }
            val mqttStreamingFocus = !widgetFastMode &&
                matoMqttClient.isConnected() &&
                !normFocus.isNullOrBlank() &&
                matoMqttClient.snapshotFreshVehicles(nowMillis).any {
                    it.lineCode.equals(normFocus, ignoreCase = true) ||
                        it.rawRouteId.equals(normFocus, ignoreCase = true)
                }
            val matoGqlJob = if (useMato && !normFocus.isNullOrBlank() && !mqttStreamingFocus) {
                async {
                    withTimeoutOrNull(matoGqlTimeoutMs) {
                        matoGraphQlClient.fetchVehiclePositions(normFocus, nowMillis)
                    }.orEmpty()
                }
            } else {
                null
            }
            val tripUpdatesJob = if (includeSecondaryFeeds && !widgetFastMode) {
                async {
                    withTimeoutOrNull(6_000L) { httpFeeds.fetchTripUpdatesSource() }
                }
            } else {
                null
            }
            val alertsTtl = if (cachedAlerts.isEmpty()) 20_000L else GttRealtimeRepository.ALERTS_TTL_MS
            val alertsJob = if (includeAlerts && includeSecondaryFeeds && !widgetFastMode && nowMillis - lastAlertsFetchMillis > alertsTtl) {
                async {
                    withTimeoutOrNull(5_000L) { httpFeeds.fetchAlertsSource(cachedAlerts.size) }
                }
            } else {
                null
            }

            val gttRes = gttJob?.await()
            var busOneRes = busOneJob?.await()
            var matoGqlVehicles = matoGqlJob?.await().orEmpty()
            val tripRes = tripUpdatesJob?.await()
            val alertsRes = alertsJob?.await()

            var matoMqttVehicles = if (useMato) {
                mergeForegroundWithServiceMatoLive(
                    foregroundMato = matoMqttClient.snapshotFreshVehicles(nowMillis),
                    focusLine = normFocus,
                    nowMillis = nowMillis,
                )
            } else {
                emptyList()
            }
            if (effectiveMode == DataSourceMode.MATO_LIVE &&
                !widgetFastMode &&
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
            var matoCombined = if (useMato) {
                GttRealtimeRepository.mergeMultiSourceVehicles(
                    matoVehicles = matoMqttVehicles,
                    gttVehicles = matoGqlVehicles,
                    busOneVehicles = emptyList(),
                    nowMillis = nowMillis,
                )
            } else {
                emptyList()
            }

            val gttVehicles = if (useGtt) gttRes?.snapshot?.allVehicles.orEmpty() else emptyList()
            var busOneVehicles = if (useBusOne) busOneRes?.snapshot?.allVehicles.orEmpty() else emptyList()

            val rawReports = HashMap<String, SourceHealthReport>(3)
            if (gttVehicles.isNotEmpty()) {
                rawReports["GTT Ufficiale"] = sourceHealthTracker.recordAndEvaluate("GTT Ufficiale", gttVehicles, normFocus, nowMillis)
            }
            if (busOneVehicles.isNotEmpty()) {
                rawReports["BusOne Proxy"] = sourceHealthTracker.recordAndEvaluate("BusOne Proxy", busOneVehicles, normFocus, nowMillis)
            }
            if (matoCombined.isNotEmpty()) {
                rawReports["MaTO Live"] = sourceHealthTracker.recordAndEvaluate("MaTO Live", matoCombined, normFocus, nowMillis)
            }
            var sourceReports = SourceHealthTracker.refineWithCrossSourceComparison(rawReports)

            val gttFrozen = sourceReports["GTT Ufficiale"]?.isFrozenForLine(normFocus ?: "", normFocus) == true
            val busOneFrozen = sourceReports["BusOne Proxy"]?.isFrozenForLine(normFocus ?: "", normFocus) == true
            val anyGtfsFrozen = gttFrozen || busOneFrozen

            if (allowCrossSourceFallback && anyGtfsFrozen) {
                if (!widgetFastMode) {
                    val hasFocusedMqtt = normFocus != null && matoMqttVehicles.any {
                        it.lineCode.equals(normFocus, ignoreCase = true) ||
                            it.rawRouteId.equals(normFocus, ignoreCase = true)
                    }
                    if (!hasFocusedMqtt) {
                        matoMqttClient.nudgeFocusedLineSubscription(normFocus, nowMillis)
                    }
                }

                val retryMatoDeferred = if (!normFocus.isNullOrBlank() && matoGqlVehicles.isEmpty()) {
                    matoGraphQlClient.resetPreferredEndpoints()
                    async {
                        withTimeoutOrNull(3_500L) {
                            matoGraphQlClient.fetchVehiclePositions(normFocus, nowMillis)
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
                                nowMillis,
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
                        matoVehicles = matoMqttVehicles,
                        gttVehicles = matoGqlVehicles,
                        busOneVehicles = emptyList(),
                        nowMillis = System.currentTimeMillis(),
                    )
                    rawReports["MaTO Live"] = sourceHealthTracker.recordAndEvaluate("MaTO Live", matoCombined, normFocus, System.currentTimeMillis())
                }
                val fallbackBusOne = fallbackBusOneDeferred?.await()
                if (fallbackBusOne != null) {
                    busOneRes = fallbackBusOne
                    busOneVehicles = fallbackBusOne.snapshot?.allVehicles.orEmpty()
                    if (busOneVehicles.isNotEmpty()) {
                        rawReports["BusOne Proxy"] = sourceHealthTracker.recordAndEvaluate("BusOne Proxy", busOneVehicles, normFocus, System.currentTimeMillis())
                    }
                }
                sourceReports = SourceHealthTracker.refineWithCrossSourceComparison(rawReports)
            } else if (effectiveMode == DataSourceMode.MATO_LIVE && !normFocus.isNullOrBlank() && matoCombined.isEmpty()) {
                if (!widgetFastMode) {
                    matoMqttClient.nudgeFocusedLineSubscription(normFocus, nowMillis)
                }
            }

            val isMatoOnlyFallbackNow = useMato && !widgetFastMode && gttVehicles.isEmpty() && busOneVehicles.isEmpty()
            if (!widgetFastMode) {
                matoMqttClient.setMatoOnlyFallbackActive(isMatoOnlyFallbackNow)
            }

            val finalGttFrozen = allowCrossSourceFallback &&
                sourceReports["GTT Ufficiale"]?.isFrozenForLine(normFocus ?: "", normFocus) == true
            val finalBusOneFrozen = allowCrossSourceFallback &&
                sourceReports["BusOne Proxy"]?.isFrozenForLine(normFocus ?: "", normFocus) == true
            val finalMatoFrozen = allowCrossSourceFallback &&
                sourceReports["MaTO Live"]?.isFrozenForLine(normFocus ?: "", normFocus) == true

            val statuses = mutableListOf<DataSourceStatus>()
            val matoConnecting = useMato && !widgetFastMode && matoMqttClient.isActiveOrConnecting()
            val matoOnline = useMato && ((!widgetFastMode && matoMqttClient.isConnected()) || matoCombined.isNotEmpty())
            if (useMato && (!widgetFastMode || matoGqlVehicles.isNotEmpty() || effectiveMode == DataSourceMode.MATO_LIVE)) {
                val matoMode = when {
                    effectiveMode == DataSourceMode.MATO_LIVE && matoCombined.isNotEmpty() -> "Fonte fissa"
                    effectiveMode == DataSourceMode.MATO_LIVE && !widgetFastMode && matoMqttClient.isConnected() ->
                        buildMatoConnectedIdleDetail(isFixedMato = true, nowMillis = nowMillis)
                    effectiveMode == DataSourceMode.MATO_LIVE && matoConnecting ->
                        "Fonte fissa · ${matoMqttClient.lastError() ?: "Connessione in corso…"}"
                    finalMatoFrozen && matoCombined.isNotEmpty() -> "GPS fermi · fallback attivo"
                    (finalGttFrozen || finalBusOneFrozen) && matoCombined.isNotEmpty() -> "Priorità attiva"
                    matoMqttVehicles.isNotEmpty() && matoGqlVehicles.isNotEmpty() -> "MQTT + GraphQL"
                    matoMqttVehicles.isNotEmpty() -> "MQTT Live"
                    matoGqlVehicles.isNotEmpty() -> "GraphQL Live"
                    !widgetFastMode && matoMqttClient.isConnected() ->
                        buildMatoConnectedIdleDetail(isFixedMato = false, nowMillis = nowMillis)
                    else -> matoMqttClient.lastError() ?: "In connessione…"
                }
                statuses.add(
                    DataSourceStatus(
                        id = "mato_live",
                        name = "MaTO Live",
                        isOnline = matoOnline,
                        latencyMs = 0L,
                        itemCount = matoCombined.size,
                        detail = if (matoCombined.isNotEmpty() && !finalMatoFrozen) {
                            "${matoCombined.size} mezzi · $matoMode"
                        } else {
                            matoMode
                        },
                    ),
                )
            }
            gttRes?.let { res ->
                statuses.add(
                    when {
                        effectiveMode == DataSourceMode.GTT_OFFICIAL && res.status.isOnline ->
                            res.status.copy(detail = "${gttVehicles.size} mezzi · Fonte fissa")
                        finalGttFrozen && res.status.isOnline ->
                            res.status.copy(detail = "GPS fermi · fallback attivo")
                        else -> res.status
                    },
                )
            }
            busOneRes?.let { res ->
                statuses.add(
                    when {
                        effectiveMode == DataSourceMode.BUSONE_PROXY && res.status.isOnline ->
                            res.status.copy(detail = "${busOneVehicles.size} mezzi · Fonte fissa")
                        finalBusOneFrozen && res.status.isOnline ->
                            res.status.copy(detail = "GPS fermi · fallback attivo")
                        finalGttFrozen && !finalBusOneFrozen && res.status.isOnline ->
                            res.status.copy(detail = "${busOneVehicles.size} mezzi · Fallback attivo")
                        else -> res.status
                    },
                )
            }
            tripRes?.let {
                statuses.add(it.status)
                if (it.updates.isNotEmpty()) {
                    lastTripUpdates = it.updates
                    lastTripUpdatesFetchMillis = nowMillis
                }
            }
            if (includeAlerts) {
                if (alertsRes != null) {
                    if (alertsRes.alerts != null) {
                        cachedAlerts = alertsRes.alerts
                        longRunningAlertsFlow.value = alertsRes.longRunning
                        lastAlertsFetchMillis = nowMillis
                    }
                    statuses.add(alertsRes.status)
                } else if (includeSecondaryFeeds && !widgetFastMode) {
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

            val primarySnap = gttRes?.snapshot
            val secondarySnap = busOneRes?.snapshot

            if (!widgetFastMode || lastSourceReports.isEmpty()) {
                lastSourceReports = sourceReports
            }

            when (effectiveMode) {
                DataSourceMode.GTT_OFFICIAL -> {
                    if (primarySnap == null) {
                        val err = gttRes?.error ?: IOException("Feed GTT Ufficiale non raggiungibile")
                        if (!widgetFastMode) {
                            outageDetector.onTotalFeedFailure(effectiveMode, err.message, nowMillis)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.POLL,
                                message = "Poll fallito (GTT Ufficiale fisso)",
                                detail = err.message,
                                severity = DiagSeverity.ERROR,
                            )
                        }
                        return@coroutineScope Result.failure(err)
                    }
                }
                DataSourceMode.BUSONE_PROXY -> {
                    if (secondarySnap == null) {
                        val err = busOneRes?.error ?: IOException("Feed BusOne Proxy non raggiungibile")
                        if (!widgetFastMode) {
                            outageDetector.onTotalFeedFailure(effectiveMode, err.message, nowMillis)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.POLL,
                                message = "Poll fallito (BusOne Proxy fisso)",
                                detail = err.message,
                                severity = DiagSeverity.ERROR,
                            )
                        }
                        return@coroutineScope Result.failure(err)
                    }
                }
                DataSourceMode.MATO_LIVE -> {
                    if (matoCombined.isEmpty() && !matoOnline && !matoConnecting) {
                        val err = IOException("Feed MaTO Live non raggiungibile")
                        if (!widgetFastMode) {
                            outageDetector.onTotalFeedFailure(effectiveMode, err.message, nowMillis)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.POLL,
                                message = "Poll fallito (MaTO Live fisso)",
                                detail = matoMqttClient.lastError(),
                                severity = DiagSeverity.ERROR,
                            )
                        }
                        return@coroutineScope Result.failure(err)
                    }
                }
                DataSourceMode.AUTO -> {
                    val matoMatchesWidgetFocus = !widgetFastMode ||
                        normFocus.isNullOrBlank() ||
                        matoGqlVehicles.isNotEmpty() ||
                        matoCombined.any {
                            it.lineCode.equals(normFocus, ignoreCase = true) ||
                                it.rawRouteId.equals(normFocus, ignoreCase = true)
                        }
                    val matoFocusedStreamAlive = !widgetFastMode && !normFocus.isNullOrBlank() && matoOnline
                    if (primarySnap == null && secondarySnap == null && !matoFocusedStreamAlive && (!matoMatchesWidgetFocus || matoCombined.isEmpty())) {
                        val err = gttRes?.error ?: busOneRes?.error
                            ?: IOException("Tutte le fonti GTT/MaTO sono irraggiungibili")
                        if (!widgetFastMode) {
                            outageDetector.onTotalFeedFailure(effectiveMode, err.message, nowMillis)
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.POLL,
                                message = "Poll AUTO fallito: tutte le fonti irraggiungibili",
                                detail = "gtt=${gttRes?.error?.message ?: "n/d"} busOne=${busOneRes?.error?.message ?: "n/d"} mqtt=${matoMqttClient.lastError() ?: "off"}",
                                severity = DiagSeverity.ERROR,
                            )
                        }
                        return@coroutineScope Result.failure(err)
                    } else if (primarySnap == null && secondarySnap == null && matoFocusedStreamAlive && matoCombined.isEmpty()) {
                        matoMqttClient.nudgeFocusedLineSubscription(normFocus, nowMillis)
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.POLL,
                            message = "Poll AUTO in fallback MaTO Live (GTT/BusOne offline, MQTT connesso)",
                            detail = "linea=$normFocus stagedRetained=${matoMqttClient.stagedRetainedCount()} gtt=${gttRes?.error?.message ?: "n/d"} busOne=${busOneRes?.error?.message ?: "n/d"}",
                            severity = DiagSeverity.WARN,
                        )
                    }
                }
            }

            val activeTripUpdates = tripRes?.updates ?: freshCachedTripUpdates(nowMillis)
            val healthyOfficialGtfsOnline = (gttVehicles.isNotEmpty() && !finalGttFrozen) ||
                (busOneVehicles.isNotEmpty() && !finalBusOneFrozen)

            data class CommittedPollResult(
                val commitNowMillis: Long,
                val enriched: List<BusVehicle>,
                val feedTs: Long,
                val outageReport: GttDataOutageReport?,
                val finalSnapshot: LiveFeedSnapshot,
                val rawSummaries: List<LineSummary>,
            )

            val staticTripDirs = if (!normFocus.isNullOrBlank() && staticRouteStore.hasCachedGtfsZip()) {
                staticRouteStore.getTripDirectionsForLineIfZipReady(normFocus)
            } else {
                emptyMap()
            }

            val committed = synchronized(pipelineLock) {
                val commitNowMillis = System.currentTimeMillis()
                if (!widgetFastMode) {
                    if (useGtt) {
                        if (gttRes?.snapshot != null) {
                            lastGttRawVehicles = gttVehicles
                            lastGttFetchedAtMillis = commitNowMillis
                        } else {
                            lastGttRawVehicles = emptyList()
                            lastGttFetchedAtMillis = 0L
                        }
                    } else {
                        lastGttRawVehicles = emptyList()
                        lastGttFetchedAtMillis = 0L
                    }
                    if (useBusOne || busOneRes != null) {
                        if (busOneRes?.snapshot != null) {
                            lastBusOneRawVehicles = busOneVehicles
                            lastBusOneFetchedAtMillis = commitNowMillis
                        } else {
                            lastBusOneRawVehicles = emptyList()
                            lastBusOneFetchedAtMillis = 0L
                        }
                    } else if (effectiveMode != DataSourceMode.AUTO) {
                        lastBusOneRawVehicles = emptyList()
                        lastBusOneFetchedAtMillis = 0L
                    }
                    if (useMato && matoGqlVehicles.isNotEmpty()) {
                        lastMatoGqlRawVehicles = matoGqlVehicles
                        lastMatoGqlFetchedAtMillis = commitNowMillis
                    } else if (!useMato) {
                        lastMatoGqlRawVehicles = emptyList()
                        lastMatoGqlFetchedAtMillis = 0L
                    }
                }

                if (useMato) {
                    val latestMqtt = mergeForegroundWithServiceMatoLive(
                        foregroundMato = matoMqttClient.snapshotFreshVehicles(commitNowMillis),
                        focusLine = normFocus,
                        nowMillis = commitNowMillis,
                    )
                    if (latestMqtt.isNotEmpty() || matoMqttVehicles.isEmpty()) {
                        matoMqttVehicles = latestMqtt
                        matoCombined = GttRealtimeRepository.mergeMultiSourceVehicles(
                            matoVehicles = matoMqttVehicles,
                            gttVehicles = matoGqlVehicles,
                            busOneVehicles = emptyList(),
                            nowMillis = commitNowMillis,
                        )
                    }
                }

                val matoRetainedCandidates = if (useMato && effectiveMode != DataSourceMode.MATO_LIVE) {
                    matoMqttClient.snapshotRetainedCandidates(commitNowMillis)
                } else {
                    emptyList()
                }
                val pipelineDecisions = if (!widgetFastMode && !normFocus.isNullOrBlank()) {
                    ArrayList<PipelineBusDecision>()
                } else {
                    null
                }
                val decisionSink: ((PipelineBusDecision) -> Unit)? = if (pipelineDecisions != null && !normFocus.isNullOrBlank()) {
                    { d ->
                        if (d.lineCode.equals(normFocus, ignoreCase = true)) {
                            pipelineDecisions.add(d)
                        }
                    }
                } else {
                    null
                }
                val effectiveMatoForMerge = GttVehicleMergeEngine.filterStaleUncorroboratedMato(
                    matoVehicles = matoCombined,
                    gttVehicles = gttVehicles,
                    busOneVehicles = busOneVehicles,
                    healthyOfficialGtfsOnline = healthyOfficialGtfsOnline && effectiveMode != DataSourceMode.MATO_LIVE,
                    nowMillis = commitNowMillis,
                    isWidgetFastMode = widgetFastMode,
                    onDecision = decisionSink,
                )

                val merged = GttRealtimeRepository.mergeMultiSourceVehicles(
                    matoVehicles = effectiveMatoForMerge,
                    gttVehicles = gttVehicles,
                    busOneVehicles = busOneVehicles,
                    nowMillis = commitNowMillis,
                    focusLine = normFocus,
                    sourceReports = if (allowCrossSourceFallback) sourceReports else emptyMap(),
                    previousPoses = if (widgetFastMode) emptyMap() else kinematicTracker,
                    matoRetainedCandidates = matoRetainedCandidates,
                    activeTripUpdates = if (effectiveMode != DataSourceMode.MATO_LIVE && isMatoOnlyFallbackNow) activeTripUpdates else emptyList(),
                    onDecision = decisionSink,
                )
                val quarantinedIds = HashSet<String>(4)
                val kinematicallySafe = if (widgetFastMode) {
                    merged
                } else {
                    GttVehicleMergeEngine.evaluateKinematicAnomalies(
                        vehicles = merged,
                        kinematicPoses = kinematicTracker,
                        nowMillis = commitNowMillis,
                        stuckBusOneIds = if (allowCrossSourceFallback) sourceReports["BusOne Proxy"]?.stuckVehicleIds.orEmpty() else emptySet(),
                        onDecision = decisionSink,
                    ) { bus, reason ->
                        quarantinedIds.add(GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() })
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.VEHICLE,
                            message = "#${bus.label} L.${bus.lineCode} QUARANTENA CINEMATICA: $reason",
                            detail = "src=${compactSourceTag(bus.sourceName)} [POLL]",
                            severity = DiagSeverity.WARN,
                            timestampMillis = commitNowMillis,
                        )
                    }
                }

                val enrichedMovement = movementTracker.enrichWithTripUpdatesAndMovement(kinematicallySafe, activeTripUpdates, commitNowMillis)
                val cachedFocusPatterns = if (!normFocus.isNullOrBlank()) {
                    routeGeometryService.getMemoryCachedPatterns(normFocus)
                } else {
                    emptyList()
                }
                val enrichedRaw = if (!normFocus.isNullOrBlank() && staticTripDirs.isNotEmpty()) {
                    GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
                        vehicles = enrichedMovement,
                        targetLine = normFocus,
                        tripDirections = staticTripDirs,
                        routePatterns = cachedFocusPatterns,
                        activeTripUpdates = activeTripUpdates,
                        nowMillis = commitNowMillis,
                    )
                } else {
                    enrichedMovement
                }
                val enriched = if (widgetFastMode) {
                    enrichedRaw
                } else {
                    GttVehicleMergeEngine.applyVerifiedDropoutGrace(
                        freshVehicles = enrichedRaw,
                        graceCache = verifiedDropoutGraceCache,
                        focusLine = normFocus,
                        nowMillis = commitNowMillis,
                        quarantinedIds = quarantinedIds,
                        onDecision = decisionSink,
                    )
                }

                if (!widgetFastMode && !normFocus.isNullOrBlank() && pipelineDecisions != null) {
                    busDiagnosticTracker.evaluateCycle(
                        focusLine = normFocus,
                        trigger = "POLL",
                        rawGtt = gttVehicles,
                        rawBusOne = busOneVehicles,
                        rawMatoLive = matoMqttVehicles,
                        rawMatoGql = matoGqlVehicles,
                        rawMatoRetained = matoRetainedCandidates,
                        mergedAndGraceVehicles = enriched,
                        routePatterns = routeGeometryService.getMemoryCachedPatterns(normFocus),
                        healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
                        pipelineDecisions = pipelineDecisions,
                        nowMillis = commitNowMillis,
                    )
                }

                val matoMaxTs = matoCombined.filter { it.hasExplicitTimestamp }.maxOfOrNull { it.timestampSeconds } ?: 0L
                val feedTs = maxOf(
                    primarySnap?.feedTimestampSeconds ?: 0L,
                    secondarySnap?.feedTimestampSeconds ?: 0L,
                    matoMaxTs,
                )

                val outageReport = if (!widgetFastMode) {
                    val rawOfficialForOutage = when {
                        gttVehicles.size >= busOneVehicles.size -> gttVehicles
                        else -> busOneVehicles
                    }
                    val vehiclesForOutageCheck = if (rawOfficialForOutage.size >= 15 &&
                        enriched.size < rawOfficialForOutage.size / 2
                    ) {
                        (enriched + rawOfficialForOutage).distinctBy {
                            GttIdentifiers.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() }
                        }
                    } else {
                        enriched
                    }
                    val anyOfficialEndpointResponded = gttRes?.status?.isOnline == true ||
                        busOneRes?.status?.isOnline == true ||
                        tripRes?.status?.isOnline == true
                    val officialVehiclesEmpty = effectiveMode == DataSourceMode.AUTO &&
                        gttVehicles.isEmpty() &&
                        busOneVehicles.isEmpty() &&
                        anyOfficialEndpointResponded
                    val tripUpdatesFreshForOutage = (tripRes?.status?.isOnline == true && tripRes.updates.isNotEmpty()) ||
                        (lastTripUpdates.isNotEmpty() && (commitNowMillis - lastTripUpdatesFetchMillis) in 0L..90_000L)
                    outageDetector.onLivePollSuccess(
                        vehicles = vehiclesForOutageCheck,
                        feedTimestampSeconds = feedTs,
                        sourceReports = sourceReports,
                        dataSourceMode = effectiveMode,
                        nowMillis = commitNowMillis,
                        officialVehiclesEmpty = officialVehiclesEmpty,
                        activeTripUpdateCount = if (tripUpdatesFreshForOutage) activeTripUpdates.size else 0,
                    )
                } else {
                    outageDetector.currentActiveOutage(commitNowMillis)
                }

                if (!widgetFastMode) {
                    val gttTag = gttRes?.let { "GTT=${it.status.itemCount}(${it.status.latencyMs}ms${if (finalGttFrozen) ",FROZEN" else ""})" } ?: "GTT=skip"
                    val busOneTag = busOneRes?.let { "BusOne=${it.status.itemCount}(${it.status.latencyMs}ms${if (finalBusOneFrozen) ",FROZEN" else ""})" } ?: "BusOne=skip"
                    val matoTag = "MaTO=${matoMqttVehicles.size}live+${matoRetainedCandidates.size}ret+${matoGqlVehicles.size}gql"
                    val holdoverCount = enriched.count { it.isHoldover }
                    val holdoverTag = if (holdoverCount > 0) " · hold=$holdoverCount" else ""
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.POLL,
                        message = "Poll ${effectiveMode.shortLabelIt} OK · ${enriched.size} mezzi (L.${normFocus ?: "-"})",
                        detail = "$gttTag · $busOneTag · $matoTag · TU=${activeTripUpdates.size}$holdoverTag",
                        severity = if (outageReport != null && !outageReport.isSimulated) DiagSeverity.WARN else DiagSeverity.OK,
                        timestampMillis = commitNowMillis,
                    )
                }

                val rawSummaries = GtfsRtProtobufParser.buildLineSummaries(enriched)
                val staticCatalog = staticRouteStore.getCachedLineCatalogFast()
                val summaries = when {
                    rawSummaries.size > 5 && staticCatalog.isNotEmpty() ->
                        GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(rawSummaries, staticCatalog)
                    rawSummaries.size <= 5 -> {
                        val catalogFallback = staticCatalog
                            .ifEmpty { getCachedActiveLinesFast() }
                        GttRealtimeRepository.mergeLineSummariesWithCatalog(rawSummaries, catalogFallback)
                    }
                    else -> GttRealtimeRepository.mergeLiveSummariesWithStaticCatalog(rawSummaries, listOf(GttRealtimeRepository.METRO_LINE_SUMMARY))
                }
                val finalSnapshot = LiveFeedSnapshot(
                    feedTimestampSeconds = feedTs,
                    fetchedAtMillis = commitNowMillis,
                    allVehicles = enriched,
                    availableLines = summaries,
                    sourceStatuses = statuses,
                    alerts = if (includeAlerts) cachedAlerts else emptyList(),
                    outageReport = outageReport,
                    healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
                )
                val prevSnap = lastSnapshot
                if (!widgetFastMode || prevSnap == null || (commitNowMillis - prevSnap.fetchedAtMillis) > 120_000L) {
                    if (widgetFastMode) {
                        rememberOfficialInputsOfWidgetRead(
                            gttVehicles = gttVehicles.takeIf { useGtt && gttRes?.snapshot != null },
                            busOneVehicles = busOneVehicles.takeIf { busOneRes?.snapshot != null },
                            atMillis = commitNowMillis,
                        )
                    }
                    lastSnapshot = if (widgetFastMode && !includeAlerts && prevSnap != null && prevSnap.alerts.isNotEmpty()) {
                        finalSnapshot.copy(alerts = prevSnap.alerts)
                    } else {
                        finalSnapshot
                    }
                }
                CommittedPollResult(
                    commitNowMillis = commitNowMillis,
                    enriched = enriched,
                    feedTs = feedTs,
                    outageReport = outageReport,
                    finalSnapshot = finalSnapshot,
                    rawSummaries = rawSummaries,
                )
            }

            if (committed.rawSummaries.size > 1 ||
                (effectiveMode != DataSourceMode.MATO_LIVE && committed.rawSummaries.isNotEmpty())
            ) {
                diskCache.saveActiveLinesCache(committed.rawSummaries)
            }
            if (!normFocus.isNullOrBlank()) {
                val rawLineBuses = committed.enriched.filter {
                    it.lineCode.equals(normFocus, ignoreCase = true) ||
                        it.rawRouteId.equals(normFocus, ignoreCase = true)
                }
                val cachedPatterns = routeGeometryService.getMemoryCachedPatterns(normFocus)
                val validatedLineBuses = GttFleetAnalyzer.filterOutConfirmedPhantomsAndDeadGhosts(
                    vehicles = rawLineBuses,
                    routePatterns = cachedPatterns,
                    nowMillis = committed.commitNowMillis,
                    healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
                )
                if (validatedLineBuses.isNotEmpty()) {
                    saveWidgetLineVehiclesCache(normFocus, committed.commitNowMillis, validatedLineBuses, confirmedEmpty = false)
                } else if (healthyOfficialGtfsOnline) {
                    // Only mark a line as confirmed-empty when official citywide feeds are actually
                    // healthy and populated; never overwrite disk cache with 0 buses during an
                    // official-GPS 0-vehicle blackout.
                    saveWidgetLineVehiclesCache(normFocus, committed.commitNowMillis, emptyList(), confirmedEmpty = true)
                }
            }
            Result.success(committed.finalSnapshot)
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
