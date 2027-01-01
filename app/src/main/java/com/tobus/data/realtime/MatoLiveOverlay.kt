// MaTO MQTT live overlay snapshots and foreground/background stream merging for GttRealtimeRepository.
package com.tobus.data.realtime

import com.tobus.data.realtime.merge.GttStaticDirectionEnricher
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine

internal fun GttRealtimeRepository.mergeForegroundWithServiceMatoLive(
    foregroundMato: List<BusVehicle>,
    focusLine: String?,
    nowMillis: Long,
): List<BusVehicle> {
    if (!com.tobus.notifications.StopArrivalLiveTrackingService.isServiceRunning) {
        return foregroundMato
    }
    val svcMato = com.tobus.notifications.StopArrivalLiveTrackingService.currentServiceMatoVehicles(nowMillis)
    if (svcMato.isEmpty()) return foregroundMato
    val normFocus = focusLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
    val relevantSvc = if (normFocus != null) {
        svcMato.filter {
            it.lineCode.equals(normFocus, ignoreCase = true) ||
                it.rawRouteId.equals(normFocus, ignoreCase = true)
        }
    } else {
        svcMato
    }
    if (relevantSvc.isEmpty()) return foregroundMato
    if (foregroundMato.isEmpty()) return relevantSvc
    val byId = LinkedHashMap<String, BusVehicle>(foregroundMato.size + relevantSvc.size)
    for (v in foregroundMato) {
        val cid = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId.trim() }
        if (cid.isNotEmpty()) byId[cid] = v
    }
    for (v in relevantSvc) {
        val cid = GttIdentifiers.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId.trim() }
        if (cid.isEmpty()) continue
        val existing = byId[cid]
        if (existing == null || v.timestampSeconds > existing.timestampSeconds || v.fetchedAtMillis > existing.fetchedAtMillis + 3_000L) {
            byId[cid] = v
        }
    }
    return byId.values.toList()
}

internal fun GttRealtimeRepository.buildMatoConnectedIdleDetail(isFixedMato: Boolean, nowMillis: Long): String {
    val prefix = if (isFixedMato) "Fonte fissa · " else ""
    val rawMsgs = matoMqttClient.rawPublishCount()
    val parsed = matoMqttClient.parsedVehicleCount()
    val cached = matoMqttClient.totalCachedVehicles()
    val subOk = matoMqttClient.subAckAcceptedCount()
    val subRej = matoMqttClient.subAckRejectedCount()
    val sampleTopic = matoMqttClient.lastSampleTopic()?.take(24)
    val connSince = matoMqttClient.connectedSinceMillis()
    val connectedAgeMs = if (connSince > 0L) (nowMillis - connSince).coerceAtLeast(0L) else 0L
    return when {
        matoMqttClient.subAckRejectedAll() -> "${prefix}Topic rifiutati dal broker 5T ($subRej)"
        rawMsgs > 0L && parsed == 0L -> {
            val topicPart = sampleTopic?.let { " ($it)" }.orEmpty()
            "${prefix}$rawMsgs msg non riconosciuti$topicPart"
        }
        cached > 0 -> "${prefix}0 mezzi su linea ($cached in rete)"
        connectedAgeMs < 10_000L -> "${prefix}Connesso · in attesa dati…"
        subOk > 0 -> "${prefix}Connesso ($subOk topic OK · 0 msg da 5T)"
        else -> "${prefix}Connesso · 0 msg dal broker 5T"
    }
}

internal fun GttRealtimeRepository.getLiveMatoOverlaySnapshotImpl(
    dataSourceMode: DataSourceMode,
): LiveFeedSnapshot? {
    if (!GttRealtimeRepository.shouldRunMatoStream(dataSourceMode)) return null
    val isFixedMato = dataSourceMode == DataSourceMode.MATO_LIVE
    val connected = matoMqttClient.isConnected()
    val lastErr = matoMqttClient.lastError()

    return synchronized(pipelineLock) {
        val nowMillis = System.currentTimeMillis()
        val matoLive = mergeForegroundWithServiceMatoLive(
            foregroundMato = matoMqttClient.snapshotFreshVehicles(nowMillis),
            focusLine = lastFocusLine,
            nowMillis = nowMillis,
        )
        val matoRetained = matoMqttClient.snapshotRetainedCandidates(nowMillis)
        val freshTripUpdates = if (!isFixedMato) freshCachedTripUpdates(nowMillis) else emptyList()
        if (matoLive.isEmpty() && !connected && !(isFixedMato && lastErr != null)) {
            return@synchronized null
        }

        val gttInputsPreview = if (isFixedMato) {
            emptyList()
        } else {
            GttRealtimeRepository.filterFreshOverlayVehicles(lastGttRawVehicles, lastGttFetchedAtMillis, nowMillis)
        }
        val busOneInputsPreview = if (isFixedMato) {
            emptyList()
        } else {
            GttRealtimeRepository.filterFreshOverlayVehicles(lastBusOneRawVehicles, lastBusOneFetchedAtMillis, nowMillis)
        }
        if (gttInputsPreview.isNotEmpty() || busOneInputsPreview.isNotEmpty()) {
            matoMqttClient.setMatoOnlyFallbackActive(false)
        }
        val canCorroborateRetainedOnOverlay = !isFixedMato &&
            matoMqttClient.isMatoOnlyFallbackActive() &&
            gttInputsPreview.isEmpty() &&
            busOneInputsPreview.isEmpty() &&
            matoRetained.isNotEmpty() &&
            freshTripUpdates.isNotEmpty()

        val base = lastSnapshot
        if (matoLive.isEmpty() && !canCorroborateRetainedOnOverlay && base != null) {
            val matoStatus = DataSourceStatus(
                id = "mato_live",
                name = "MaTO Live",
                isOnline = connected,
                latencyMs = 0L,
                itemCount = 0,
                detail = if (connected) {
                    buildMatoConnectedIdleDetail(isFixedMato, nowMillis)
                } else {
                    "Fonte fissa · ${lastErr ?: "Disconnesso"}"
                },
            )
            val filteredBaseStatuses = if (isFixedMato) {
                base.sourceStatuses.filterNot { it.id == "mato_live" || it.id == "gtt_official" || it.id == "busone_proxy" }
            } else {
                base.sourceStatuses.filterNot { it.id == "mato_live" }
            }
            val updatedStatuses = listOf(matoStatus) + filteredBaseStatuses
            val updated = if (isFixedMato) {
                base.copy(
                    allVehicles = base.allVehicles.filter { it.sourceName == "MaTO Live" && !it.isMqttRetained },
                    sourceStatuses = updatedStatuses,
                )
            } else {
                base.copy(sourceStatuses = updatedStatuses)
            }
            lastSnapshot = updated
            return@synchronized updated
        }

        val freshMatoGql = if (nowMillis - lastMatoGqlFetchedAtMillis <= 95_000L) {
            lastMatoGqlRawVehicles
        } else {
            emptyList()
        }
        val matoCombined = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = matoLive,
            gttVehicles = freshMatoGql,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
        )

        val gttInputs = if (isFixedMato) {
            emptyList()
        } else {
            GttRealtimeRepository.filterFreshOverlayVehicles(lastGttRawVehicles, lastGttFetchedAtMillis, nowMillis)
        }
        val busOneInputs = if (isFixedMato) {
            emptyList()
        } else {
            GttRealtimeRepository.filterFreshOverlayVehicles(lastBusOneRawVehicles, lastBusOneFetchedAtMillis, nowMillis)
        }

        val activeFocus = lastFocusLine
        val rawReports = HashMap<String, SourceHealthReport>(3)
        if (matoCombined.isNotEmpty()) {
            rawReports["MaTO Live"] = sourceHealthTracker.recordAndEvaluate("MaTO Live", matoCombined, activeFocus, nowMillis)
        }
        if (gttInputs.isNotEmpty()) {
            rawReports["GTT Ufficiale"] = sourceHealthTracker.peekReport("GTT Ufficiale", gttInputs, activeFocus, nowMillis)
        }
        if (busOneInputs.isNotEmpty()) {
            rawReports["BusOne Proxy"] = sourceHealthTracker.peekReport("BusOne Proxy", busOneInputs, activeFocus, nowMillis)
        }
        val sourceReports = SourceHealthTracker.refineWithCrossSourceComparison(rawReports)

        if (lastDataSourceMode != null && lastDataSourceMode != dataSourceMode) {
            verifiedDropoutGraceCache.clear()
        }
        lastDataSourceMode = dataSourceMode

        val gttFrozenNow = !isFixedMato &&
            sourceReports["GTT Ufficiale"]?.isFrozenForLine(activeFocus ?: "", activeFocus) == true
        val busOneFrozenNow = !isFixedMato &&
            sourceReports["BusOne Proxy"]?.isFrozenForLine(activeFocus ?: "", activeFocus) == true
        val anyGtfsFrozen = gttFrozenNow || busOneFrozenNow
        val healthyOfficialGtfsOnline = !isFixedMato && (
            (gttInputs.isNotEmpty() && !gttFrozenNow) ||
                (busOneInputs.isNotEmpty() && !busOneFrozenNow)
            )
        val pipelineDecisions = ArrayList<PipelineBusDecision>()
        val decisionSink: (PipelineBusDecision) -> Unit = { d ->
            if (activeFocus != null && d.lineCode.equals(activeFocus, ignoreCase = true)) {
                pipelineDecisions.add(d)
            }
        }

        val useScopedOverlay = base != null && !isFixedMato && !activeFocus.isNullOrBlank()
        val matoTouchedIds = if (useScopedOverlay) {
            HashSet<String>(matoCombined.size + matoRetained.size).apply {
                for (v in matoCombined) {
                    val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
                    if (cid.isNotEmpty()) add(cid)
                }
                for (v in matoRetained) {
                    val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
                    if (cid.isNotEmpty()) add(cid)
                }
            }
        } else {
            emptySet()
        }
        fun isInOverlayScope(v: BusVehicle): Boolean {
            if (!useScopedOverlay || activeFocus.isNullOrBlank()) return true
            if (v.lineCode.equals(activeFocus, ignoreCase = true) ||
                v.rawRouteId.equals(activeFocus, ignoreCase = true)
            ) {
                return true
            }
            val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
            return cid.isNotEmpty() && cid in matoTouchedIds
        }

        val scopedGttInputs = if (useScopedOverlay) gttInputs.filter(::isInOverlayScope) else gttInputs
        val scopedBusOneInputs = if (useScopedOverlay) busOneInputs.filter(::isInOverlayScope) else busOneInputs

        val effectiveMatoForMerge = GttVehicleMergeEngine.filterStaleUncorroboratedMato(
            matoVehicles = matoCombined,
            gttVehicles = scopedGttInputs,
            busOneVehicles = scopedBusOneInputs,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
            nowMillis = nowMillis,
            isWidgetFastMode = false,
            onDecision = decisionSink,
        )

        val mergedScope = GttRealtimeRepository.mergeMultiSourceVehicles(
            matoVehicles = effectiveMatoForMerge,
            gttVehicles = scopedGttInputs,
            busOneVehicles = scopedBusOneInputs,
            nowMillis = nowMillis,
            focusLine = activeFocus,
            sourceReports = sourceReports,
            previousPoses = kinematicTracker,
            matoRetainedCandidates = if (isFixedMato) emptyList() else matoRetained,
            activeTripUpdates = if (canCorroborateRetainedOnOverlay) freshTripUpdates else emptyList(),
            onDecision = decisionSink,
        )
        val quarantinedIds = HashSet<String>(4)
        val kinematicallySafeScope = GttVehicleMergeEngine.evaluateKinematicAnomalies(
            vehicles = mergedScope,
            kinematicPoses = kinematicTracker,
            nowMillis = nowMillis,
            stuckBusOneIds = sourceReports["BusOne Proxy"]?.stuckVehicleIds.orEmpty(),
            onDecision = decisionSink,
        ) { bus, reason ->
            quarantinedIds.add(GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() })
            ToBusDiagnosticsLog.record(
                category = DiagCategory.VEHICLE,
                message = "#${bus.label} L.${bus.lineCode} QUARANTENA CINEMATICA: $reason",
                detail = "src=${compactSourceTag(bus.sourceName)} [MQTT_OVERLAY]",
                severity = DiagSeverity.WARN,
                timestampMillis = nowMillis,
            )
        }
        val enrichedScopeMovement = movementTracker.enrichWithTripUpdatesAndMovement(
            kinematicallySafeScope,
            freshCachedTripUpdates(nowMillis),
            nowMillis,
        )
        val cachedFocusTripDirs = activeFocus?.let { staticRouteStore.getTripDirectionsFastIfInRam(it) }
        val enrichedScopeRaw = if (!activeFocus.isNullOrBlank() && !cachedFocusTripDirs.isNullOrEmpty()) {
            GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
                vehicles = enrichedScopeMovement,
                targetLine = activeFocus,
                tripDirections = cachedFocusTripDirs,
                routePatterns = routeGeometryService.getMemoryCachedPatterns(activeFocus),
                activeTripUpdates = freshCachedTripUpdates(nowMillis),
                nowMillis = nowMillis,
            )
        } else {
            enrichedScopeMovement
        }
        val enrichedScope = GttVehicleMergeEngine.applyVerifiedDropoutGrace(
            freshVehicles = enrichedScopeRaw,
            graceCache = verifiedDropoutGraceCache,
            focusLine = activeFocus,
            nowMillis = nowMillis,
            quarantinedIds = quarantinedIds,
            onDecision = decisionSink,
        )

        val enrichedAll = if (useScopedOverlay && !activeFocus.isNullOrBlank()) {
            val replacedIds = HashSet<String>(enrichedScope.size + matoTouchedIds.size + quarantinedIds.size).apply {
                addAll(matoTouchedIds)
                addAll(quarantinedIds)
                for (v in enrichedScope) {
                    val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
                    if (cid.isNotEmpty()) add(cid)
                }
            }
            val combined = ArrayList<BusVehicle>(base.allVehicles.size + enrichedScope.size)
            for (existing in base.allVehicles) {
                val isFocus = existing.lineCode.equals(activeFocus, ignoreCase = true) ||
                    existing.rawRouteId.equals(activeFocus, ignoreCase = true)
                if (isFocus) continue
                val cid = GttIdentifiers.canonicalFleetId(existing.vehicleId)
                if (cid.isNotEmpty() && cid in replacedIds) continue
                combined.add(existing)
            }
            combined.addAll(enrichedScope)
            combined
        } else {
            enrichedScope
        }

        if (!activeFocus.isNullOrBlank()) {
            busDiagnosticTracker.evaluateCycle(
                focusLine = activeFocus,
                trigger = "MQTT_OVERLAY",
                rawGtt = scopedGttInputs,
                rawBusOne = scopedBusOneInputs,
                rawMatoLive = matoLive,
                rawMatoGql = freshMatoGql,
                rawMatoRetained = if (isFixedMato) emptyList() else matoRetained,
                mergedAndGraceVehicles = enrichedScope,
                routePatterns = routeGeometryService.getMemoryCachedPatterns(activeFocus),
                healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
                pipelineDecisions = pipelineDecisions,
                nowMillis = nowMillis,
            )
        }
        val matoStatus = DataSourceStatus(
            id = "mato_live",
            name = "MaTO Live",
            isOnline = true,
            latencyMs = 0L,
            itemCount = matoCombined.size,
            detail = when {
                isFixedMato -> "${matoCombined.size} mezzi · Fonte fissa"
                anyGtfsFrozen -> "${matoCombined.size} mezzi · Priorità attiva"
                else -> "${matoCombined.size} mezzi · MQTT Live"
            },
        )
        val existingStatuses = base?.sourceStatuses
            ?.filterNot { status ->
                status.id == "mato_live" ||
                    (isFixedMato && (status.id == "gtt_official" || status.id == "busone_proxy"))
            }
            ?.map { status ->
                val report = sourceReports[status.name]
                if (!isFixedMato && report != null && report.isFrozenForLine(activeFocus ?: "", activeFocus)) {
                    status.copy(detail = "GPS fermi · fallback attivo")
                } else {
                    status
                }
            }
            .orEmpty()
        val updatedStatuses = listOf(matoStatus) + existingStatuses

        val matoMaxTs = matoCombined.filter { it.hasExplicitTimestamp }.maxOfOrNull { it.timestampSeconds } ?: 0L
        val feedTs = maxOf(base?.feedTimestampSeconds ?: 0L, matoMaxTs)

        val nextSummaries = if (base != null && base.availableLines.isNotEmpty() && !activeFocus.isNullOrBlank()) {
            GttRealtimeRepository.updateLineSummariesForFocusLine(base.availableLines, enrichedAll, activeFocus)
        } else {
            GtfsRtProtobufParser.buildLineSummaries(enrichedAll)
        }

        val updated = LiveFeedSnapshot(
            feedTimestampSeconds = feedTs,
            fetchedAtMillis = nowMillis,
            allVehicles = enrichedAll,
            availableLines = nextSummaries,
            sourceStatuses = updatedStatuses,
            alerts = base?.alerts ?: cachedAlerts,
            outageReport = base?.outageReport,
            healthyOfficialGtfsOnline = healthyOfficialGtfsOnline,
        )
        lastSnapshot = updated
        updated
    }
}
