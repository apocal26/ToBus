// Pipeline data containers and atomic pipelineLock commit step for GttRealtimeRepository.fetchLiveVehiclesImpl.
package com.tobus.data.realtime

import com.tobus.core.GttIdentifiers
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.feeds.AlertsSourceResult
import com.tobus.data.realtime.feeds.TripUpdatesSourceResult
import com.tobus.data.realtime.feeds.VehicleSourceResult
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.realtime.merge.GttVehicleMergeEngine

internal data class LiveVehicleFetchPlan(
    val nowMillis: Long,
    val normFocus: String?,
    val effectiveMode: DataSourceMode,
    val useMato: Boolean,
    val useGtt: Boolean,
    val useBusOne: Boolean,
    val allowCrossSourceFallback: Boolean,
    val widgetFastMode: Boolean,
    val includeSecondaryFeeds: Boolean,
    val includeAlerts: Boolean,
    val gttTimeoutMs: Long,
    val busOneTimeoutMs: Long,
    val matoGqlTimeoutMs: Long,
)

internal data class ParallelFeedResponses(
    val gttRes: VehicleSourceResult?,
    val busOneRes: VehicleSourceResult?,
    val matoGqlVehicles: List<BusVehicle>,
    val tripRes: TripUpdatesSourceResult?,
    val alertsRes: AlertsSourceResult?,
)

internal data class MatoLiveBatch(
    val matoMqttVehicles: List<BusVehicle>,
    val matoCombined: List<BusVehicle>,
)

internal data class InitialSourceHealth(
    val gttVehicles: List<BusVehicle>,
    val busOneVehicles: List<BusVehicle>,
    val rawReports: HashMap<String, SourceHealthReport>,
    val sourceReports: Map<String, SourceHealthReport>,
)

internal data class ResolvedFeedState(
    val gttRes: VehicleSourceResult?,
    val busOneRes: VehicleSourceResult?,
    val gttVehicles: List<BusVehicle>,
    val busOneVehicles: List<BusVehicle>,
    val matoMqttVehicles: List<BusVehicle>,
    val matoGqlVehicles: List<BusVehicle>,
    val matoCombined: List<BusVehicle>,
    val tripRes: TripUpdatesSourceResult?,
    val alertsRes: AlertsSourceResult?,
    val sourceReports: Map<String, SourceHealthReport>,
)

internal data class FeedStatusesAndHealth(
    val statuses: List<DataSourceStatus>,
    val isMatoOnlyFallbackNow: Boolean,
    val matoConnecting: Boolean,
    val matoOnline: Boolean,
    val finalGttFrozen: Boolean,
    val finalBusOneFrozen: Boolean,
    val finalMatoFrozen: Boolean,
)

internal data class PreLockPollContext(
    val activeTripUpdates: List<TripDelayInfo>,
    val healthyOfficialGtfsOnline: Boolean,
    val staticTripDirs: Map<String, Int>,
)

internal data class CommittedPollResult(
    val commitNowMillis: Long,
    val enriched: List<BusVehicle>,
    val feedTs: Long,
    val outageReport: GttDataOutageReport?,
    val finalSnapshot: LiveFeedSnapshot,
    val rawSummaries: List<LineSummary>,
)

internal fun GttRealtimeRepository.commitLivePollUnderLock(
    plan: LiveVehicleFetchPlan,
    resolved: ResolvedFeedState,
    statusAndHealth: FeedStatusesAndHealth,
    preLock: PreLockPollContext,
): CommittedPollResult = synchronized(pipelineLock) {
    val commitNowMillis = System.currentTimeMillis()
    val normFocus = plan.normFocus
    val effectiveMode = plan.effectiveMode
    val widgetFastMode = plan.widgetFastMode
    val useMato = plan.useMato
    val useGtt = plan.useGtt
    val useBusOne = plan.useBusOne
    val allowCrossSourceFallback = plan.allowCrossSourceFallback
    val includeAlerts = plan.includeAlerts

    val gttRes = resolved.gttRes
    val busOneRes = resolved.busOneRes
    val tripRes = resolved.tripRes
    // Before anything is merged or kept: the map, the counts and the MQTT overlay must all see the same line
    val gttVehicles = withLineFromRun(resolved.gttVehicles, preLock.activeTripUpdates, commitNowMillis)
    val busOneVehicles = withLineFromRun(resolved.busOneVehicles, preLock.activeTripUpdates, commitNowMillis)
    var matoMqttVehicles = withLineFromRun(resolved.matoMqttVehicles, preLock.activeTripUpdates, commitNowMillis)
    val matoGqlVehicles = withLineFromRun(resolved.matoGqlVehicles, preLock.activeTripUpdates, commitNowMillis)
    var matoCombined = withLineFromRun(resolved.matoCombined, preLock.activeTripUpdates, commitNowMillis)
    val sourceReports = resolved.sourceReports

    val primarySnap = gttRes?.snapshot
    val secondarySnap = busOneRes?.snapshot
    val activeTripUpdates = preLock.activeTripUpdates
    val healthyOfficialGtfsOnline = preLock.healthyOfficialGtfsOnline
    val staticTripDirs = preLock.staticTripDirs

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
            matoMqttVehicles = withLineFromRun(latestMqtt, activeTripUpdates, commitNowMillis)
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
        activeTripUpdates = if (effectiveMode != DataSourceMode.MATO_LIVE && statusAndHealth.isMatoOnlyFallbackNow) {
            activeTripUpdates
        } else {
            emptyList()
        },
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
        val gttTag = gttRes?.let { "GTT=${it.status.itemCount}(${it.status.latencyMs}ms${if (statusAndHealth.finalGttFrozen) ",FROZEN" else ""})" } ?: "GTT=skip"
        val busOneTag = busOneRes?.let { "BusOne=${it.status.itemCount}(${it.status.latencyMs}ms${if (statusAndHealth.finalBusOneFrozen) ",FROZEN" else ""})" } ?: "BusOne=skip"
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
        sourceStatuses = statusAndHealth.statuses,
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
