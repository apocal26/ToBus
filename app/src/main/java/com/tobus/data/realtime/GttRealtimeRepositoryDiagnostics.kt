package com.tobus.data.realtime

import android.os.SystemClock
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceMotionStatus
import com.tobus.data.realtime.mato.MatoEndpointHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal fun GttRealtimeRepository.getDebugRuntimeTelemetryImpl(): GttRealtimeRepository.DebugRuntimeTelemetry {
    val motion = lastSourceReports.values
        .sortedBy { it.sourceName }
        .map { r ->
            GttRealtimeRepository.DebugSourceMotionSummary(
                sourceName = r.sourceName,
                statusLabel = when {
                    r.isFrozenOverall -> "FERMO (${r.frozenDurationSeconds}s)"
                    r.status == SourceMotionStatus.MOVING -> "IN MOTO"
                    else -> "WARMUP"
                },
                observedNonDepot = r.observedNonDepotCount,
                movingCount = r.movingCount,
                stuckCount = r.stuckVehicleIds.size,
                frozenDurationSec = r.frozenDurationSeconds,
                fleetFrozen = r.fleetFrozen,
                focusLineFrozen = r.focusLineFrozen,
            )
        }
    val depots = GttFleetAnalyzer.TURIN_DEPOTS
    return GttRealtimeRepository.DebugRuntimeTelemetry(
        outageSnapshot = outageDetector.getDiagnosticSnapshot(),
        mqtt = GttRealtimeRepository.DebugMqttSummary(
            isActiveDesired = matoMqttClient.isActiveOrConnecting(),
            isConnected = matoMqttClient.isConnected(),
            profileLabel = matoMqttClient.activeProfileLabel(),
            focusedLine = matoMqttClient.focusedLineCode(),
            rawPublishCount = matoMqttClient.rawPublishCount(),
            parsedVehicleCount = matoMqttClient.parsedVehicleCount(),
            cachedVehicles = matoMqttClient.totalCachedVehicles(),
            subAckAccepted = matoMqttClient.subAckAcceptedCount(),
            subAckRejected = matoMqttClient.subAckRejectedCount(),
            reconnectAttempts = matoMqttClient.reconnectAttemptCount(),
            lastSampleTopic = matoMqttClient.lastSampleTopic(),
            lastError = matoMqttClient.lastError(),
            livePublishCount = matoMqttClient.livePublishCount(),
            retainedPublishCount = matoMqttClient.retainedPublishCount(),
            stagedRetainedCount = matoMqttClient.stagedRetainedCount(),
        ),
        sourceMotion = motion,
        routeCacheRamCount = routeGeometryService.cacheRamCount(),
        routeCacheDiskCount = routeGeometryService.cacheDiskCount(),
        movementTrackedCount = movementTracker.size,
        tripUpdatesCount = lastTripUpdates.size,
        staticStoreSummary = staticRouteStore.getCacheDiagnosticSummary(),
        lastRouteLoadSummary = routeGeometryService.lastRouteLoadSummary,
        lastStopArrivalsSummary = lastStopArrivalsSummary,
        matoGqlPreferredEndpointIdx = matoGraphQlClient.preferredVpEndpointIdx,
        matoGqlPreferredQueryIdx = matoGraphQlClient.preferredVpQueryIdx,
        focusedLineBusTraces = busDiagnosticTracker.getLatestFocusedBusTraces(),
        recentDroppedBuses = busDiagnosticTracker.getRecentDroppedBuses(),
        depotPolygonsLoaded = depots.count { it.hasVerifiedPolygon },
        depotTotalCount = depots.size,
        lastDepotLoadSummary = depotGeometryService.lastDepotLoadSummary,
        matoArrivals = MatoEndpointHealth.lastArrivals?.describe(System.currentTimeMillis()),
        isMatoArrivalsDown = MatoEndpointHealth.lastArrivals?.answered == false,
        verifiedGraceCount = verifiedDropoutGraceCache.size,
        kinematicTrackedCount = kinematicTracker.size,
    )
}

internal suspend fun GttRealtimeRepository.runFullSourcesProbeNowImpl(focusLine: String?): String = withContext(Dispatchers.IO) {
    val nowMillis = System.currentTimeMillis()
    val normLine = focusLine?.let { GtfsRtProtobufParser.normalizeGttLineCode(it) }
        ?.takeIf { it.isNotEmpty() && it != "?" }
    val conn = outageDetector.checkCurrentConnectivity()

    val summary = coroutineScope {
        val netDef = async { outageDetector.probeNeutralInternet(force = true, nowMillis = nowMillis) }
        val gttDef = async {
            httpFeeds.fetchVehicleSource("gtt_official", "GTT Ufficiale", GttRealtimeHttpFeeds.GTT_VP_URLS, nowMillis)
        }
        val busOneDef = async {
            httpFeeds.fetchVehicleSource("busone_proxy", "BusOne Proxy", GttRealtimeHttpFeeds.BUSONE_VP_URLS, nowMillis)
        }
        val tripDef = async { httpFeeds.fetchTripUpdatesSource() }
        val alertsDef = async { httpFeeds.fetchAlertsSource(cachedAlerts.size) }
        val matoGqlDef = async {
            if (normLine != null) {
                val t0 = SystemClock.elapsedRealtime()
                val v = com.tobus.core.runSuspendCatching { matoGraphQlClient.fetchVehiclePositions(normLine, nowMillis) }.getOrDefault(emptyList())
                v.size to (SystemClock.elapsedRealtime() - t0)
            } else {
                0 to 0L
            }
        }

        val net = netDef.await()
        val gtt = gttDef.await()
        val busOne = busOneDef.await()
        val trip = tripDef.await()
        val alerts = alertsDef.await()
        val (matoCount, matoMs) = matoGqlDef.await()

        val lines = buildList {
            add("Rete: ${conn.transportLabel} (validata=${conn.isValidated}, captive=${conn.isCaptivePortal}) · Probe neutrale: ${if (net.reachable) "OK" else "FAIL"} (${net.detail})")
            add("GTT Ufficiale: ${if (gtt.status.isOnline) "OK" else "FAIL"} · ${gtt.status.detail}")
            add("BusOne Proxy: ${if (busOne.status.isOnline) "OK" else "FAIL"} · ${busOne.status.detail}")
            add("TripUpdates: ${if (trip.status.isOnline) "OK" else "FAIL"} · ${trip.status.detail}")
            add("Avvisi GTT: ${if (alerts.status.isOnline) "OK" else "FAIL"} · ${alerts.status.itemCount} avvisi (${alerts.status.latencyMs}ms)")
            if (normLine != null) {
                add("MaTO GraphQL (L.$normLine): $matoCount mezzi · ${matoMs}ms (ep#${matoGraphQlClient.preferredVpEndpointIdx}/q#${matoGraphQlClient.preferredVpQueryIdx})")
            }
            add("MaTO MQTT: conn=${matoMqttClient.isConnected()} · profilo=${matoMqttClient.activeProfileLabel()} · raw=${matoMqttClient.rawPublishCount()} · parsed=${matoMqttClient.parsedVehicleCount()} · subOk=${matoMqttClient.subAckAcceptedCount()}/rej=${matoMqttClient.subAckRejectedCount()}")
        }
        lines.joinToString("\n")
    }

    ToBusDiagnosticsLog.record(
        category = DiagCategory.DEBUG,
        message = "Test completo fonti completato",
        detail = summary.replace("\n", " || "),
        severity = DiagSeverity.OK,
    )
    summary
}

internal suspend fun GttRealtimeRepository.diagnoseRouteFetchImpl(lineCode: String): String = withContext(Dispatchers.IO) {
    val norm = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
    val start = SystemClock.elapsedRealtime()
    val patterns = fetchRoutePatterns(norm, forceRefresh = true)
    val elapsed = SystemClock.elapsedRealtime() - start
    val totalStops = patterns.sumOf { it.stops.size }
    val totalPoints = patterns.sumOf { it.points.size }
    val dirs = patterns.joinToString(", ") { p ->
        "dir${p.directionId}=${p.terminusName() ?: p.name.take(18)}(${p.stops.size}f)"
    }.ifBlank { "nessun tracciato" }
    val msg = "Percorso L.$norm ricaricato in ${elapsed}ms: ${patterns.size} direzioni, $totalStops fermate, $totalPoints punti [$dirs] (${routeGeometryService.lastRouteLoadSummary})"
    ToBusDiagnosticsLog.record(
        category = DiagCategory.DEBUG,
        message = "Diagnostica percorso L.$norm",
        detail = msg,
        severity = if (patterns.isNotEmpty()) DiagSeverity.OK else DiagSeverity.WARN,
    )
    msg
}
