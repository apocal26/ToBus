package com.example.data.network

import android.content.Context
import android.os.SystemClock
import com.example.data.model.BusVehicle
import com.example.data.model.DataSourceMode
import com.example.data.model.DataSourceStatus
import com.example.data.model.GttDataOutageReport
import com.example.data.model.GttDepot
import com.example.data.model.GttFleetAnalyzer
import com.example.data.model.LineSummary
import com.example.data.model.LiveFeedSnapshot
import com.example.data.model.RoutePattern
import com.example.data.model.ServiceAlertInfo
import com.example.data.model.StopArrival
import com.example.data.model.StopSearchEntry
import com.example.data.model.TransitStop
import com.example.data.model.TripDelayInfo
import com.example.util.runSuspendCatching
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * Multi-source Turin GTT aggregator combining:
 * 1. GTT Official GTFS-RT Vehicle Positions (percorsieorari.gtt.to.it)
 * 2. BusOne Normalized GTT GTFS-RT Proxy (proxy.busone.app)
 * 3. GTT Official / BusOne Trip Updates (real-time schedule delay & next stop)
 * 4. GTT Service Alerts (active line detours & warnings, throttled for low battery)
 * 5. MATO OpenTripPlanner GraphQL + MQTT WebSocket live telemetry
 *
 * Delegates disk persistence to [GttRepositoryDiskCache], movement tracking to
 * [GttMovementTracker], HTTP feeds to [GttRealtimeHttpFeeds], and stop arrivals to
 * [GttStopArrivalsCoordinator].
 */
class GttRealtimeRepository private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val httpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val routeHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    private val matoFastHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private val matoMqttClient: MatoMqttLiveClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MatoMqttLiveClient { httpClient }
    }

    private val staticRouteStore: GttStaticRouteStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttStaticRouteStore(appContext)
    }
    private val stopNameMemoryCache = ConcurrentHashMap<String, String>()
    private val routeCacheDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(appContext.cacheDir, "gtt_routes").apply { mkdirs() }
    }
    private val routeGeometryService: GttRouteGeometryService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRouteGeometryService(
            cacheDirProvider = { routeCacheDir },
            matoFastHttpClientProvider = { matoFastHttpClient },
            routeHttpClientProvider = { routeHttpClient },
            staticRouteStoreProvider = { staticRouteStore },
            stopNameCache = stopNameMemoryCache,
            userAgent = USER_AGENT,
            matoEndpoints = GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS,
            overpassEndpoints = GttRealtimeHttpFeeds.OVERPASS_ENDPOINTS,
        )
    }
    private val depotGeometryService: GttDepotGeometryService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttDepotGeometryService(
            cacheFileProvider = { File(appContext.cacheDir, GttDepotGeometryService.CACHE_FILE_NAME) },
            httpClientProvider = { routeHttpClient },
            userAgent = USER_AGENT,
            overpassEndpoints = GttRealtimeHttpFeeds.OVERPASS_ENDPOINTS,
        )
    }
    private val matoGraphQlClient: GttMatoGraphQlClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttMatoGraphQlClient(
            httpClientProvider = { matoFastHttpClient },
            userAgent = USER_AGENT,
            catalogEndpoints = GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS,
        )
    }
    private val diskCache: GttRepositoryDiskCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRepositoryDiskCache(appContext.cacheDir)
    }
    private val httpFeeds: GttRealtimeHttpFeeds by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRealtimeHttpFeeds(httpClient = httpClient, userAgent = USER_AGENT)
    }
    private val movementTracker: GttMovementTracker by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttMovementTracker(diskCache = diskCache, depotGeometryService = depotGeometryService)
    }
    private val stopArrivalsCoordinator: GttStopArrivalsCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttStopArrivalsCoordinator(
            matoFastHttpClient = matoFastHttpClient,
            userAgent = USER_AGENT,
            routeGeometryService = routeGeometryService,
            staticRouteStore = staticRouteStore,
            movementTracker = movementTracker,
            httpFeeds = httpFeeds,
            matoGraphQlClient = matoGraphQlClient,
            tripUpdatesProvider = { lastTripUpdates },
            tripUpdatesFetchMillisProvider = { lastTripUpdatesFetchMillis },
            onTripUpdatesRefreshed = { fresh, ts ->
                lastTripUpdates = fresh
                lastTripUpdatesFetchMillis = ts
            },
            lastPoolVehiclesProvider = { lastSnapshot?.allVehicles.orEmpty() },
            onLastSummaryUpdated = { summary -> lastStopArrivalsSummary = summary },
        )
    }

    private val pipelineLock = Any()
    private val kinematicTracker = ConcurrentHashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
    private val verifiedDropoutGraceCache = ConcurrentHashMap<String, GttVehicleMergeEngine.VerifiedBusGraceEntry>()
    private val sourceHealthTracker = SourceHealthTracker()

    private val outageDetector: GttServiceOutageDetector by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttServiceOutageDetector(appContext) { matoFastHttpClient }
    }
    private val busDiagnosticTracker = BusDiagnosticTracker()

    @Volatile
    private var lastSnapshot: LiveFeedSnapshot? = null

    @Volatile
    private var lastSourceReports: Map<String, SourceHealthReport> = emptyMap()

    @Volatile
    private var lastStopArrivalsSummary: String = "Nessuna fermata interrogata"

    @Volatile
    private var lastGttRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    private var lastGttFetchedAtMillis: Long = 0L

    @Volatile
    private var lastBusOneRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    private var lastBusOneFetchedAtMillis: Long = 0L

    @Volatile
    private var lastMatoGqlRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    private var lastMatoGqlFetchedAtMillis: Long = 0L

    @Volatile
    private var lastFocusLine: String? = null

    @Volatile
    private var lastDataSourceMode: DataSourceMode? = null

    @Volatile
    private var lastTripUpdates: List<TripDelayInfo> = emptyList()

    @Volatile
    private var lastTripUpdatesFetchMillis: Long = 0L

    private fun freshCachedTripUpdates(nowMillis: Long): List<TripDelayInfo> {
        val fetchedAt = lastTripUpdatesFetchMillis
        if (fetchedAt <= 0L || (nowMillis - fetchedAt) > TRIP_UPDATES_CACHE_TTL_MS) {
            return emptyList()
        }
        return lastTripUpdates
    }

    @Volatile
    private var cachedAlerts: List<ServiceAlertInfo> = emptyList()

    @Volatile
    private var lastAlertsFetchMillis: Long = 0L

    data class DebugSourceMotionSummary(
        val sourceName: String,
        val statusLabel: String,
        val observedNonDepot: Int,
        val movingCount: Int,
        val stuckCount: Int,
        val frozenDurationSec: Long,
        val fleetFrozen: Boolean,
        val focusLineFrozen: Boolean,
    )

    data class DebugMqttSummary(
        val isActiveDesired: Boolean,
        val isConnected: Boolean,
        val profileLabel: String,
        val focusedLine: String,
        val rawPublishCount: Long,
        val parsedVehicleCount: Long,
        val cachedVehicles: Int,
        val subAckAccepted: Int,
        val subAckRejected: Int,
        val reconnectAttempts: Int,
        val lastSampleTopic: String?,
        val lastError: String?,
        val livePublishCount: Long = 0L,
        val retainedPublishCount: Long = 0L,
        val stagedRetainedCount: Int = 0,
    )

    data class DebugRuntimeTelemetry(
        val outageSnapshot: OutageDetectorSnapshot,
        val mqtt: DebugMqttSummary,
        val sourceMotion: List<DebugSourceMotionSummary>,
        val routeCacheRamCount: Int,
        val routeCacheDiskCount: Int,
        val movementTrackedCount: Int,
        val tripUpdatesCount: Int,
        val staticStoreSummary: String,
        val lastRouteLoadSummary: String,
        val lastStopArrivalsSummary: String,
        val matoGqlPreferredEndpointIdx: Int,
        val matoGqlPreferredQueryIdx: Int,
        val focusedLineBusTraces: List<FocusedBusDiagnosticTrace> = emptyList(),
        val recentDroppedBuses: List<DroppedBusDiagnosticTrace> = emptyList(),
        val depotPolygonsLoaded: Int = 0,
        val depotTotalCount: Int = 0,
        val verifiedGraceCount: Int = 0,
        val kinematicTrackedCount: Int = 0,
    )

    fun getCurrentOutageReport(): GttDataOutageReport? = outageDetector.currentActiveOutage()

    fun isSimulatedOutageEnabled(): Boolean = outageDetector.isSimulatedOutageEnabled()

    fun toggleSimulatedOutage(): GttDataOutageReport? {
        val next = !outageDetector.isSimulatedOutageEnabled()
        return outageDetector.setSimulatedOutage(next)
    }

    fun forceReconnectMatoMqtt(lineCode: String? = null): String {
        val target = lineCode?.takeIf { it.isNotBlank() } ?: lastFocusLine
        matoMqttClient.forceReconnect(target)
        return "Riconnessione MaTO MQTT avviata (linea ${target ?: "-"}, profilo ${matoMqttClient.activeProfileLabel()})."
    }

    fun recordMapUiHideState(
        lineCode: String,
        hideInactiveOnMap: Boolean,
        hiddenEntries: List<Pair<String, String>>,
    ) {
        busDiagnosticTracker.recordMapUiHideState(lineCode, hideInactiveOnMap, hiddenEntries)
    }

    fun notifyFocusLineSwitched(lineCode: String?) {
        busDiagnosticTracker.onLineSwitched(lineCode)
    }

    fun resetHealthAndOutageTrackers() {
        sourceHealthTracker.reset()
        movementTracker.clear()
        kinematicTracker.clear()
        verifiedDropoutGraceCache.clear()
        busDiagnosticTracker.reset()
        stopArrivalsCoordinator.clearArrivalsCache()
        outageDetector.reset()
        lastSourceReports = emptyMap()
        ToBusDiagnosticsLog.record(
            category = DiagCategory.DEBUG,
            message = "Azzerati tracker GPS bloccati, movimento, grace e rilevatore disservizi",
            severity = DiagSeverity.OK,
        )
    }

    fun getDebugRuntimeTelemetry(): DebugRuntimeTelemetry {
        val motion = lastSourceReports.values
            .sortedBy { it.sourceName }
            .map { r ->
                DebugSourceMotionSummary(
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
        return DebugRuntimeTelemetry(
            outageSnapshot = outageDetector.getDiagnosticSnapshot(),
            mqtt = DebugMqttSummary(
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
            verifiedGraceCount = verifiedDropoutGraceCache.size,
            kinematicTrackedCount = kinematicTracker.size,
        )
    }

    suspend fun runFullSourcesProbeNow(focusLine: String?): String = withContext(Dispatchers.IO) {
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
                    val v = runCatching { matoGraphQlClient.fetchVehiclePositions(normLine, nowMillis) }.getOrDefault(emptyList())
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

    suspend fun diagnoseRouteFetch(lineCode: String): String = withContext(Dispatchers.IO) {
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

    fun startMatoLiveStream(lineCode: String, onFocusedUpdate: () -> Unit) {
        val cleaned = lineCode.trim().uppercase()
        if (cleaned.isEmpty()) return
        lastFocusLine = cleaned
        matoMqttClient.start(cleaned, onFocusedUpdate)
    }

    fun updateMatoLiveLine(lineCode: String) {
        val cleaned = lineCode.trim().uppercase()
        if (cleaned.isEmpty()) return
        lastFocusLine = cleaned
        matoMqttClient.setFocusedLine(cleaned)
    }

    fun stopMatoLiveStream() {
        matoMqttClient.stop()
    }

    fun createDedicatedMatoMqttClient(): MatoMqttLiveClient =
        MatoMqttLiveClient(isDedicatedServiceClient = true) { httpClient }

    private fun mergeForegroundWithServiceMatoLive(
        foregroundMato: List<BusVehicle>,
        focusLine: String?,
        nowMillis: Long,
    ): List<BusVehicle> {
        if (!com.example.notifications.StopArrivalLiveTrackingService.isServiceRunning) {
            return foregroundMato
        }
        val svcMato = com.example.notifications.StopArrivalLiveTrackingService.currentServiceMatoVehicles(nowMillis)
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
            val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId.trim() }
            if (cid.isNotEmpty()) byId[cid] = v
        }
        for (v in relevantSvc) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId).ifBlank { v.vehicleId.trim() }
            if (cid.isEmpty()) continue
            val existing = byId[cid]
            if (existing == null || v.timestampSeconds > existing.timestampSeconds || v.fetchedAtMillis > existing.fetchedAtMillis + 3_000L) {
                byId[cid] = v
            }
        }
        return byId.values.toList()
    }

    fun mergeLiveMatoIntoBaseline(
        matoVehicles: List<BusVehicle>,
        baselineVehicles: List<BusVehicle>,
        nowMillis: Long = System.currentTimeMillis(),
        matoRetainedCandidates: List<BusVehicle> = emptyList(),
    ): List<BusVehicle> {
        if (matoVehicles.isEmpty() && matoRetainedCandidates.isEmpty()) return baselineVehicles
        if (baselineVehicles.isEmpty()) return matoVehicles
        return mergeMultiSourceVehicles(
            matoVehicles = matoVehicles,
            gttVehicles = baselineVehicles,
            busOneVehicles = emptyList(),
            nowMillis = nowMillis,
            matoRetainedCandidates = matoRetainedCandidates,
        )
    }

    private fun buildMatoConnectedIdleDetail(isFixedMato: Boolean, nowMillis: Long): String {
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

    suspend fun clearLocalCaches(): Int = withContext(Dispatchers.IO) {
        stopNameMemoryCache.clear()
        movementTracker.clear()
        verifiedDropoutGraceCache.clear()
        var deleted = routeGeometryService.clearCaches()
        deleted += depotGeometryService.clearCache()
        deleted += diskCache.clearAll()
        deleted
    }

    fun getLiveMatoOverlaySnapshot(
        dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
    ): LiveFeedSnapshot? {
        if (!shouldRunMatoStream(dataSourceMode)) return null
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
            if (matoLive.isEmpty() && !connected && !(isFixedMato && lastErr != null)) {
                return@synchronized null
            }

            val base = lastSnapshot
            if (matoLive.isEmpty() && base != null) {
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
            val matoCombined = mergeMultiSourceVehicles(
                matoVehicles = matoLive,
                gttVehicles = freshMatoGql,
                busOneVehicles = emptyList(),
                nowMillis = nowMillis,
            )

            val gttInputs = if (isFixedMato) {
                emptyList()
            } else {
                filterFreshOverlayVehicles(lastGttRawVehicles, lastGttFetchedAtMillis, nowMillis)
            }
            val busOneInputs = if (isFixedMato) {
                emptyList()
            } else {
                filterFreshOverlayVehicles(lastBusOneRawVehicles, lastBusOneFetchedAtMillis, nowMillis)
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
                        val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
                        if (cid.isNotEmpty()) add(cid)
                    }
                    for (v in matoRetained) {
                        val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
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
                val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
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

            val mergedScope = mergeMultiSourceVehicles(
                matoVehicles = effectiveMatoForMerge,
                gttVehicles = scopedGttInputs,
                busOneVehicles = scopedBusOneInputs,
                nowMillis = nowMillis,
                focusLine = activeFocus,
                sourceReports = sourceReports,
                previousPoses = kinematicTracker,
                matoRetainedCandidates = if (isFixedMato) emptyList() else matoRetained,
                onDecision = decisionSink,
            )
            val quarantinedIds = HashSet<String>(4)
            val kinematicallySafeScope = GttVehicleMergeEngine.evaluateKinematicAnomalies(
                vehicles = mergedScope,
                kinematicPoses = kinematicTracker,
                nowMillis = nowMillis,
                onDecision = decisionSink,
            ) { bus, reason ->
                quarantinedIds.add(GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() })
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.VEHICLE,
                    message = "#${bus.label} L.${bus.lineCode} QUARANTENA CINEMATICA: $reason",
                    detail = "src=${compactSourceTag(bus.sourceName)} [MQTT_OVERLAY]",
                    severity = DiagSeverity.WARN,
                    timestampMillis = nowMillis,
                )
            }
            val enrichedScopeRaw = movementTracker.enrichWithTripUpdatesAndMovement(
                kinematicallySafeScope,
                freshCachedTripUpdates(nowMillis),
                nowMillis,
            )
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
                        val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
                        if (cid.isNotEmpty()) add(cid)
                    }
                }
                val combined = ArrayList<BusVehicle>(base.allVehicles.size + enrichedScope.size)
                for (existing in base.allVehicles) {
                    val isFocus = existing.lineCode.equals(activeFocus, ignoreCase = true) ||
                        existing.rawRouteId.equals(activeFocus, ignoreCase = true)
                    if (isFocus) continue
                    val cid = GtfsRtProtobufParser.canonicalFleetId(existing.vehicleId)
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

            val matoMaxTs = matoCombined.maxOfOrNull { it.timestampSeconds } ?: 0L
            val feedTs = maxOf(base?.feedTimestampSeconds ?: 0L, matoMaxTs)

            val nextSummaries = if (base != null && base.availableLines.isNotEmpty() && !activeFocus.isNullOrBlank()) {
                updateLineSummariesForFocusLine(base.availableLines, enrichedAll, activeFocus)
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

    suspend fun fetchLiveVehicles(
        includeSecondaryFeeds: Boolean = true,
        widgetFastMode: Boolean = false,
        focusLine: String? = null,
        dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
        includeAlerts: Boolean = true,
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
            val useMato = shouldRunMatoStream(effectiveMode)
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
                val alertsTtl = if (cachedAlerts.isEmpty()) 45_000L else ALERTS_TTL_MS
                val alertsJob = if (includeAlerts && includeSecondaryFeeds && !widgetFastMode && nowMillis - lastAlertsFetchMillis > alertsTtl) {
                    async {
                        withTimeoutOrNull(7_500L) { httpFeeds.fetchAlertsSource(cachedAlerts.size) }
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
                    mergeMultiSourceVehicles(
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
                        matoCombined = mergeMultiSourceVehicles(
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
                        if (primarySnap == null && secondarySnap == null && (!matoMatchesWidgetFocus || matoCombined.isEmpty())) {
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
                            matoCombined = mergeMultiSourceVehicles(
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

                    val merged = mergeMultiSourceVehicles(
                        matoVehicles = effectiveMatoForMerge,
                        gttVehicles = gttVehicles,
                        busOneVehicles = busOneVehicles,
                        nowMillis = commitNowMillis,
                        focusLine = normFocus,
                        sourceReports = if (allowCrossSourceFallback) sourceReports else emptyMap(),
                        previousPoses = if (widgetFastMode) emptyMap() else kinematicTracker,
                        matoRetainedCandidates = matoRetainedCandidates,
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
                            onDecision = decisionSink,
                        ) { bus, reason ->
                            quarantinedIds.add(GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() })
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.VEHICLE,
                                message = "#${bus.label} L.${bus.lineCode} QUARANTENA CINEMATICA: $reason",
                                detail = "src=${compactSourceTag(bus.sourceName)} [POLL]",
                                severity = DiagSeverity.WARN,
                                timestampMillis = commitNowMillis,
                            )
                        }
                    }

                    val enrichedRaw = movementTracker.enrichWithTripUpdatesAndMovement(kinematicallySafe, activeTripUpdates, commitNowMillis)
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
                                GtfsRtProtobufParser.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() }
                            }
                        } else {
                            enriched
                        }
                        outageDetector.onLivePollSuccess(
                            vehicles = vehiclesForOutageCheck,
                            feedTimestampSeconds = feedTs,
                            sourceReports = sourceReports,
                            dataSourceMode = effectiveMode,
                            nowMillis = commitNowMillis,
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
                            mergeLiveSummariesWithStaticCatalog(rawSummaries, staticCatalog)
                        rawSummaries.size <= 5 -> {
                            val catalogFallback = staticCatalog
                                .ifEmpty { getCachedActiveLinesFast(maxAgeMillis = Long.MAX_VALUE) }
                            mergeLineSummariesWithCatalog(rawSummaries, catalogFallback)
                        }
                        else -> mergeLiveSummariesWithStaticCatalog(rawSummaries, listOf(METRO_LINE_SUMMARY))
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
                    val officialResponded = primarySnap != null || secondarySnap != null
                    if (validatedLineBuses.isNotEmpty()) {
                        saveWidgetLineVehiclesCache(normFocus, committed.commitNowMillis, validatedLineBuses, confirmedEmpty = false)
                    } else if (officialResponded) {
                        saveWidgetLineVehiclesCache(normFocus, committed.commitNowMillis, emptyList(), confirmedEmpty = true)
                    }
                }
                Result.success(committed.finalSnapshot)
            }
        }

    fun getCachedSingleLineVehicles(
        lineCode: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<BusVehicle> = stopArrivalsCoordinator.getCachedSingleLineVehicles(lineCode, nowMillis)

    suspend fun fetchLiveVehiclesForSingleLine(
        lineCode: String,
        forceRefresh: Boolean = false,
    ): List<BusVehicle> = stopArrivalsCoordinator.fetchLiveVehiclesForSingleLine(lineCode, forceRefresh)

    fun saveWidgetLineVehiclesCache(
        lineCode: String,
        fetchedAtMillis: Long,
        vehicles: List<BusVehicle>,
        confirmedEmpty: Boolean = false,
    ) = diskCache.saveWidgetLineVehiclesCache(lineCode, fetchedAtMillis, vehicles, confirmedEmpty)

    fun loadFreshWidgetLineVehicles(
        lineCode: String,
        maxAgeMillis: Long = 5 * 60_000L,
    ): Pair<Long, List<BusVehicle>>? = diskCache.loadFreshWidgetLineVehicles(lineCode, maxAgeMillis)

    fun getLastCachedSnapshot(): LiveFeedSnapshot? = lastSnapshot

    fun getCachedActiveLinesFast(
        maxAgeMillis: Long = GttRepositoryDiskCache.ACTIVE_LINES_CACHE_TTL_MS,
    ): List<LineSummary> = diskCache.getCachedActiveLinesFast(staticRouteStore, maxAgeMillis)

    suspend fun fetchCitywideLineCatalog(): Result<List<LineSummary>> = withContext(Dispatchers.IO) {
        val nowMillis = System.currentTimeMillis()
        coroutineScope {
            val liveJob = async {
                withTimeoutOrNull(5_500L) {
                    val gttDeferred = async {
                        withTimeoutOrNull(5_000L) {
                            httpFeeds.fetchVehicleSource(
                                "gtt_official",
                                "GTT Ufficiale",
                                GttRealtimeHttpFeeds.GTT_VP_URLS,
                                nowMillis,
                            )
                        }
                    }
                    val busOneDeferred = async {
                        withTimeoutOrNull(5_000L) {
                            httpFeeds.fetchVehicleSource(
                                "busone_proxy",
                                "BusOne Proxy",
                                GttRealtimeHttpFeeds.BUSONE_VP_URLS,
                                nowMillis,
                            )
                        }
                    }
                    val gttVehicles = gttDeferred.await()?.snapshot?.allVehicles.orEmpty()
                    val busOneVehicles = busOneDeferred.await()?.snapshot?.allVehicles.orEmpty()
                    val merged = mergeMultiSourceVehicles(
                        matoVehicles = emptyList(),
                        gttVehicles = gttVehicles,
                        busOneVehicles = busOneVehicles,
                        nowMillis = nowMillis,
                    )
                    GtfsRtProtobufParser.buildLineSummaries(merged)
                }.orEmpty()
            }

            val fastStatic = staticRouteStore.getAllKnownLineSummaries(downloadIfNeeded = false)
            val matoCatalogJob = if (fastStatic.isEmpty()) {
                async {
                    withTimeoutOrNull(3_800L) {
                        matoGraphQlClient.fetchLineCatalog()
                    }.orEmpty()
                }
            } else {
                null
            }

            val liveSummaries = liveJob.await()
            if (liveSummaries.size > 5) {
                diskCache.saveActiveLinesCache(liveSummaries)
                val fullCatalog = fastStatic.ifEmpty {
                    matoCatalogJob?.await().orEmpty()
                }
                val combined = mergeLiveSummariesWithStaticCatalog(
                    liveSummaries = liveSummaries,
                    staticCatalog = fullCatalog.ifEmpty { listOf(METRO_LINE_SUMMARY) },
                )
                return@coroutineScope Result.success(combined)
            }

            var catalog = fastStatic
            if (catalog.isEmpty()) {
                val matoCatalog = matoCatalogJob?.await().orEmpty()
                if (matoCatalog.isNotEmpty()) {
                    catalog = matoCatalog
                }
            }
            if (catalog.isEmpty()) {
                val downloadedStatic = withTimeoutOrNull(7_500L) {
                    staticRouteStore.getAllKnownLineSummaries(downloadIfNeeded = true)
                }.orEmpty()
                if (downloadedStatic.isNotEmpty()) {
                    catalog = downloadedStatic
                }
            }

            if (liveSummaries.size > 1) {
                diskCache.saveActiveLinesCache(liveSummaries)
            }

            val combined = mergeLiveSummariesWithStaticCatalog(liveSummaries, catalog)
            if (combined.isNotEmpty()) {
                return@coroutineScope Result.success(combined)
            }

            val cachedFallback = getCachedActiveLinesFast(maxAgeMillis = Long.MAX_VALUE)
            if (cachedFallback.isNotEmpty()) {
                return@coroutineScope Result.success(mergeLineSummariesWithCatalog(liveSummaries, cachedFallback))
            }

            Result.failure(IOException("Feed linee GTT non raggiungibili al momento"))
        }
    }

    suspend fun getKnownStaticLineCatalog(): List<LineSummary> = withContext(Dispatchers.IO) {
        staticRouteStore.getAllKnownLineSummaries(downloadIfNeeded = false)
    }

    suspend fun fetchServiceAlertsNow(): List<ServiceAlertInfo>? = withContext(Dispatchers.IO) {
        val result = httpFeeds.fetchAlertsSource(cachedAlerts.size)
        val alerts = result.alerts
        if (alerts != null) {
            cachedAlerts = alerts
            lastAlertsFetchMillis = System.currentTimeMillis()
        }
        alerts
    }

    suspend fun resolveStopNames(stopIds: Set<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val cleaned = stopIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (cleaned.isEmpty()) return@withContext emptyMap()
        val missing = cleaned.filter { !stopNameMemoryCache.containsKey(it) }.toSet()
        if (missing.isNotEmpty()) {
            val resolved = staticRouteStore.resolveStopNames(missing)
            resolved.forEach { (id, name) -> stopNameMemoryCache[id] = name }
        }
        cleaned.mapNotNull { id -> stopNameMemoryCache[id]?.let { id to it } }.toMap()
    }

    suspend fun getStopSearchIndex(): List<StopSearchEntry> =
        staticRouteStore.getStopSearchIndex()

    suspend fun prefetchStaticGtfsInBackground() {
        runSuspendCatching { staticRouteStore.prefetchGtfsZip() }
    }

    suspend fun fetchRoutePatterns(
        lineCode: String,
        activeTripIds: Set<String> = emptySet(),
        forceRefresh: Boolean = false,
    ): List<RoutePattern> = routeGeometryService.fetchRoutePatterns(
        lineCode = lineCode,
        activeTripIds = activeTripIds,
        forceRefresh = forceRefresh,
    )

    suspend fun getFastRoutePatternsForLine(
        lineCode: String,
        activeTripIds: Set<String> = emptySet(),
    ): List<RoutePattern> = routeGeometryService.getFastRoutePatternsForLine(
        lineCode = lineCode,
        activeTripIds = activeTripIds,
    )

    suspend fun getFastRoutePatternsBatch(
        lineCodes: Collection<String>,
        activeTripIdsByLine: Map<String, Set<String>> = emptyMap(),
    ): Map<String, List<RoutePattern>> = routeGeometryService.getFastRoutePatternsBatch(
        lineCodes = lineCodes,
        activeTripIdsByLine = activeTripIdsByLine,
    )

    suspend fun fetchStopArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern> = emptyList(),
        forceRefresh: Boolean = false,
        onDeferredPatternsReady: (() -> Unit)? = null,
    ): List<StopArrival> = stopArrivalsCoordinator.fetchStopArrivals(
        stop = stop,
        preferredLine = preferredLine,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        forceRefresh = forceRefresh,
        onDeferredPatternsReady = onDeferredPatternsReady,
    )

    internal fun deduplicateArrivals(
        list: List<StopArrival>,
    ): MutableList<StopArrival> = GttStopArrivalsParser.deduplicateArrivals(list)

    fun getCachedVerifiedDepotsFast(): List<GttDepot> =
        depotGeometryService.loadCachedDepotsFast()

    suspend fun ensureDepotPolygonsLoaded(forceRefresh: Boolean = false): List<GttDepot> =
        depotGeometryService.fetchOrLoadDepots(forceRefresh = forceRefresh)

    companion object {
        private const val USER_AGENT = "ToBusTorino/2.0 (Android Transit Widget)"
        private const val ALERTS_TTL_MS = 3L * 60L * 1000L
        private const val TRIP_UPDATES_CACHE_TTL_MS = 4L * 60L * 1000L
        internal const val OVERLAY_HTTP_CACHE_TTL_MS = GttVehicleMergeEngine.OVERLAY_HTTP_CACHE_TTL_MS
        private val METRO_LINE_SUMMARY = GttVehicleMergeEngine.METRO_LINE_SUMMARY

        fun shouldRunMatoStream(mode: DataSourceMode): Boolean =
            mode == DataSourceMode.AUTO || mode == DataSourceMode.MATO_LIVE

        @Volatile
        private var instance: GttRealtimeRepository? = null

        fun getInstance(context: Context): GttRealtimeRepository {
            return instance ?: synchronized(this) {
                instance ?: GttRealtimeRepository(context).also { instance = it }
            }
        }

        // Pure domain facades preserved for backwards compatibility with existing callers & unit tests.

        internal fun filterFreshOverlayVehicles(
            rawVehicles: List<BusVehicle>,
            fetchedAtMillis: Long,
            nowMillis: Long,
            ttlMillis: Long = OVERLAY_HTTP_CACHE_TTL_MS,
        ): List<BusVehicle> = GttVehicleMergeEngine.filterFreshOverlayVehicles(
            rawVehicles = rawVehicles,
            fetchedAtMillis = fetchedAtMillis,
            nowMillis = nowMillis,
            ttlMillis = ttlMillis,
        )

        internal fun enrichWithTripUpdates(
            vehicles: List<BusVehicle>,
            activeTripUpdates: List<TripDelayInfo>,
        ): List<BusVehicle> = GttVehicleMergeEngine.enrichWithTripUpdates(
            vehicles = vehicles,
            activeTripUpdates = activeTripUpdates,
        )

        internal fun updateLineSummariesForFocusLine(
            baseSummaries: List<LineSummary>,
            vehicles: List<BusVehicle>,
            focusLine: String?,
        ): List<LineSummary> = GttVehicleMergeEngine.updateLineSummariesForFocusLine(
            baseSummaries = baseSummaries,
            vehicles = vehicles,
            focusLine = focusLine,
        )

        internal fun mergeLineSummariesWithCatalog(
            liveSummaries: List<LineSummary>,
            catalogSummaries: List<LineSummary>,
        ): List<LineSummary> = GttVehicleMergeEngine.mergeLineSummariesWithCatalog(
            liveSummaries = liveSummaries,
            catalogSummaries = catalogSummaries,
        )

        internal fun mergeLiveSummariesWithStaticCatalog(
            liveSummaries: List<LineSummary>,
            staticCatalog: List<LineSummary>,
        ): List<LineSummary> = GttVehicleMergeEngine.mergeLiveSummariesWithStaticCatalog(
            liveSummaries = liveSummaries,
            staticCatalog = staticCatalog,
        )

        internal fun mergeMultiSourceVehicles(
            matoVehicles: List<BusVehicle>,
            gttVehicles: List<BusVehicle>,
            busOneVehicles: List<BusVehicle>,
            nowMillis: Long,
            focusLine: String? = null,
            sourceReports: Map<String, SourceHealthReport> = emptyMap(),
            previousPoses: Map<String, GttVehicleMergeEngine.VehicleKinematicPose> = emptyMap(),
            matoRetainedCandidates: List<BusVehicle> = emptyList(),
            onDecision: ((PipelineBusDecision) -> Unit)? = null,
        ): List<BusVehicle> = GttVehicleMergeEngine.mergeMultiSourceVehicles(
            matoVehicles = matoVehicles,
            gttVehicles = gttVehicles,
            busOneVehicles = busOneVehicles,
            nowMillis = nowMillis,
            focusLine = focusLine,
            sourceReports = sourceReports,
            previousPoses = previousPoses,
            matoRetainedCandidates = matoRetainedCandidates,
            onDecision = onDecision,
        )

        internal fun parseGttPalinaJson(
            jsonText: String,
            nowMillis: Long,
        ): List<StopArrival> = GttStopArrivalsParser.parseGttPalinaJson(jsonText, nowMillis)

        internal fun resolveStopDirectionOnLinePatterns(
            stop: TransitStop,
            linePatterns: List<RoutePattern>,
            arrivalHeadsigns: List<String> = emptyList(),
        ): Int? = GttStopArrivalsReconciler.resolveStopDirectionOnLinePatterns(
            stop = stop,
            linePatterns = linePatterns,
            arrivalHeadsigns = arrivalHeadsigns,
        )

        internal fun findExactBusForArrival(
            arrival: StopArrival,
            stop: TransitStop,
            allLivePool: List<BusVehicle>,
            targetLinePatterns: List<RoutePattern>,
            claimedVehicleIds: Set<String> = emptySet(),
            nowMillis: Long,
        ): BusVehicle? = GttStopArrivalsReconciler.findExactBusForArrival(
            arrival = arrival,
            stop = stop,
            allLivePool = allLivePool,
            targetLinePatterns = targetLinePatterns,
            claimedVehicleIds = claimedVehicleIds,
            nowMillis = nowMillis,
        )

        internal fun reconcileLiveVehiclesWithArrivals(
            stop: TransitStop,
            preferredLine: String,
            liveVehicles: List<BusVehicle>,
            allLivePool: List<BusVehicle>,
            routePatterns: List<RoutePattern>,
            rawArrivals: List<StopArrival>,
            nowMillis: Long,
            otherLinePatterns: Map<String, List<RoutePattern>> = emptyMap(),
        ): List<StopArrival> = GttStopArrivalsReconciler.reconcileLiveVehiclesWithArrivals(
            stop = stop,
            preferredLine = preferredLine,
            liveVehicles = liveVehicles,
            allLivePool = allLivePool,
            routePatterns = routePatterns,
            rawArrivals = rawArrivals,
            nowMillis = nowMillis,
            otherLinePatterns = otherLinePatterns,
        )

        internal fun deduplicateArrivals(
            list: List<StopArrival>,
        ): MutableList<StopArrival> = GttStopArrivalsParser.deduplicateArrivals(list)
    }
}
