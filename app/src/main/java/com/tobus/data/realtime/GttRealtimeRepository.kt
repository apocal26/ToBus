package com.tobus.data.realtime

import com.tobus.data.realtime.merge.GttLineFromRun
import com.tobus.data.realtime.merge.GttTripDelayEnricher
import com.tobus.data.realtime.merge.GttLineCatalogBuilder
import com.tobus.data.timetable.GtfsStaticTerminusDepartures
import android.content.Context
import com.tobus.BuildConfig
import com.tobus.core.runSuspendCatching
import com.tobus.data.arrivals.GttStopArrivalsCoordinator
import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.arrivals.GttStopArrivalsParser
import com.tobus.data.arrivals.GttStopArrivalsReconciler
import com.tobus.data.arrivals.LiveTrackedLines
import com.tobus.data.depots.GttDepotGeometryService
import com.tobus.data.diagnostics.BusDiagnosticTracker
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.DroppedBusDiagnosticTrace
import com.tobus.data.diagnostics.FocusedBusDiagnosticTrace
import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.detours.DetoursDrivenNoMore
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.GttDataOutageReport
import com.tobus.data.model.settings.LiveFeedSnapshot
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.cache.GttRepositoryDiskCache
import com.tobus.data.realtime.feeds.GttRealtimeHttpFeeds
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.GttServiceOutageDetector
import com.tobus.data.realtime.health.OutageDetectorSnapshot
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker
import com.tobus.data.realtime.mato.GttMatoGraphQlClient
import com.tobus.data.realtime.mato.MatoMqttLiveClient
import com.tobus.data.realtime.merge.GttMovementTracker
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import com.tobus.data.remote.DetourFeed
import com.tobus.data.remote.SourceSwitch
import com.tobus.data.remote.TOBUS_USER_AGENT
import com.tobus.data.routes.GttRouteGeometryService
import com.tobus.data.timetable.GtfsStaticCsvAndCalendar
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

    init {
        SourceSwitch.attach(appContext.filesDir)
    }

    private val httpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .followRedirects(true)
            .addInterceptor(SourceSwitch)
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

    internal val matoMqttClient: MatoMqttLiveClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MatoMqttLiveClient { httpClient }
    }

    internal val staticRouteStore: GttStaticRouteStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttStaticRouteStore(appContext)
    }
    private val stopNameMemoryCache = ConcurrentHashMap<String, String>()
    private val routeCacheDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(appContext.cacheDir, "gtt_routes").apply { mkdirs() }
    }

    // Overpass and Nominatim ask not to be the engine of an app with many users. They are only a reserve (GTT's file has every
    // route, the depots are in the app), so the Play version does without them
    private val osmEndpoints = if (BuildConfig.IS_PLAY_STORE) emptyList() else GttRealtimeHttpFeeds.OVERPASS_ENDPOINTS
    internal val routeGeometryService: GttRouteGeometryService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRouteGeometryService(
            cacheDirProvider = { routeCacheDir },
            routeHttpClientProvider = { routeHttpClient },
            staticRouteStoreProvider = { staticRouteStore },
            stopNameCache = stopNameMemoryCache,
            userAgent = TOBUS_USER_AGENT,
            overpassEndpoints = osmEndpoints,
        )
    }
    internal val depotGeometryService: GttDepotGeometryService by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttDepotGeometryService(
            cacheFileProvider = { File(appContext.cacheDir, GttDepotGeometryService.CACHE_FILE_NAME) },
            httpClientProvider = { routeHttpClient },
            userAgent = TOBUS_USER_AGENT,
            overpassEndpoints = osmEndpoints,
            nominatimSearchUrl = GttDepotGeometryService.DEFAULT_NOMINATIM_SEARCH_URL.takeUnless { BuildConfig.IS_PLAY_STORE },
            bundledDepotsJsonProvider = {
                runCatching {
                    appContext.assets.open(GttDepotGeometryService.BUNDLED_ASSET_FILE_NAME)
                        .bufferedReader(Charsets.UTF_8)
                        .use { it.readText() }
                }.getOrNull()
            },
        )
    }
    internal val matoGraphQlClient: GttMatoGraphQlClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttMatoGraphQlClient(
            httpClientProvider = { matoFastHttpClient },
            userAgent = TOBUS_USER_AGENT,
            catalogEndpoints = GttRealtimeHttpFeeds.MATO_GRAPHQL_ENDPOINTS,
        )
    }
    internal val diskCache: GttRepositoryDiskCache by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRepositoryDiskCache(appContext.cacheDir)
    }
    internal val httpFeeds: GttRealtimeHttpFeeds by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttRealtimeHttpFeeds(httpClient = httpClient, userAgent = TOBUS_USER_AGENT)
    }
    internal val movementTracker: GttMovementTracker by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttMovementTracker(diskCache = diskCache, depotGeometryService = depotGeometryService)
    }
    private val liveTrackedLines: LiveTrackedLines by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LiveTrackedLines(java.io.File(appContext.cacheDir, LiveTrackedLines.FILE_NAME))
    }
    private val stopArrivalsCoordinator: GttStopArrivalsCoordinator by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttStopArrivalsCoordinator(
            matoFastHttpClient = matoFastHttpClient,
            userAgent = TOBUS_USER_AGENT,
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
            liveTrackedLines = liveTrackedLines,
        )
    }

    internal val pipelineLock = Any()
    internal val kinematicTracker = ConcurrentHashMap<String, GttVehicleMergeEngine.VehicleKinematicPose>()
    internal val verifiedDropoutGraceCache = ConcurrentHashMap<String, GttVehicleMergeEngine.VerifiedBusGraceEntry>()
    internal val sourceHealthTracker = SourceHealthTracker()

    internal val outageDetector: GttServiceOutageDetector by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        GttServiceOutageDetector(appContext) { matoFastHttpClient }
    }
    internal val busDiagnosticTracker = BusDiagnosticTracker()

    @Volatile
    internal var lastSnapshot: LiveFeedSnapshot? = null

    @Volatile
    internal var lastSourceReports: Map<String, SourceHealthReport> = emptyMap()

    @Volatile
    internal var lastStopArrivalsSummary: String = "Nessuna fermata interrogata"

    @Volatile
    internal var lastGttRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    internal var lastGttFetchedAtMillis: Long = 0L

    @Volatile
    internal var lastBusOneRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    internal var lastBusOneFetchedAtMillis: Long = 0L

    @Volatile
    internal var lastMatoGqlRawVehicles: List<BusVehicle> = emptyList()

    @Volatile
    internal var lastMatoGqlFetchedAtMillis: Long = 0L

    @Volatile
    internal var lastFocusLine: String? = null

    @Volatile
    internal var lastDataSourceMode: DataSourceMode? = null

    @Volatile
    internal var lastTripUpdates: List<TripDelayInfo> = emptyList()

    @Volatile
    internal var lastTripUpdatesFetchMillis: Long = 0L

    internal fun withLineFromRun(
        vehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
        nowMillis: Long,
    ): List<BusVehicle> =
        GttLineFromRun.correct(vehicles, activeTripUpdates, nowMillis, staticRouteStore::getTripDirectionsFastIfInRam)

    internal fun freshCachedTripUpdates(nowMillis: Long): List<TripDelayInfo> {
        val fetchedAt = lastTripUpdatesFetchMillis
        if (fetchedAt <= 0L || (nowMillis - fetchedAt) > TRIP_UPDATES_CACHE_TTL_MS) {
            return emptyList()
        }
        return lastTripUpdates
    }

    /**
     * Synchronous fast-path terminus departure lookup using fresh in-memory TripUpdates
     * or the pre-warmed static RAM schedule index (< 0.05 ms, zero disk/network I/O).
     */
    fun resolveTerminusDepartureFast(
        bus: BusVehicle,
        departingStopId: String,
        nowMillis: Long = System.currentTimeMillis(),
        allowGenericOverdueGrace: Boolean = true,
    ): TerminusDepartureInfo? {
        val stopId = departingStopId.trim()
        if (stopId.isEmpty()) return null

        val realtime = resolveRealtimeTerminusDeparture(
            bus = bus,
            departingStopId = stopId,
            tripUpdates = freshCachedTripUpdates(nowMillis),
            nowMillis = nowMillis,
        )
        if (realtime != null) return realtime

        return staticRouteStore.getTerminusDepartureFastIfInRam(
            departingStopId = stopId,
            lineCode = bus.lineCode,
            tripId = bus.tripId,
            nowMillis = nowMillis,
            allowGenericOverdueGrace = allowGenericOverdueGrace,
        )?.copy(vehicleId = bus.vehicleId)
    }

    suspend fun prefetchTerminusScheduleForLine(
        lineCode: String,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        staticRouteStore.prefetchTerminusScheduleForLine(lineCode, nowMillis)
    }

    /**
     * Resolves an honest departure hint for a vehicle sitting at a terminus:
     * 1. Live GTFS-RT [TripDelayInfo] prediction for the vehicle's exact trip at [departingStopId].
     * 2. Cached static GTFS exact [BusVehicle.tripId] departure at [departingStopId].
     * 3. Cached static GTFS active-calendar next departure for [BusVehicle.lineCode] at [departingStopId].
     */
    suspend fun resolveTerminusDeparture(
        bus: BusVehicle,
        departingStopId: String,
        nowMillis: Long = System.currentTimeMillis(),
        allowGenericOverdueGrace: Boolean = true,
    ): TerminusDepartureInfo? {
        val stopId = departingStopId.trim()
        if (stopId.isEmpty()) return null

        val realtime = resolveRealtimeTerminusDeparture(
            bus = bus,
            departingStopId = stopId,
            tripUpdates = freshCachedTripUpdates(nowMillis),
            nowMillis = nowMillis,
        )
        if (realtime != null) return realtime

        return staticRouteStore.getTerminusDepartureIfCached(
            departingStopId = stopId,
            lineCode = bus.lineCode,
            tripId = bus.tripId,
            nowMillis = nowMillis,
            allowGenericOverdueGrace = allowGenericOverdueGrace,
        )?.copy(vehicleId = bus.vehicleId)
    }

    fun getStopLineDayTimetableFastIfInRam(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): com.tobus.data.model.transit.StopLineDayTimetable? =
        staticRouteStore.getStopLineDayTimetableFastIfInRam(stop, lineCode, dayOffset, nowMillis)

    suspend fun loadStopLineDayTimetable(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): com.tobus.data.model.transit.StopLineDayTimetable =
        staticRouteStore.getStopLineDayTimetable(stop, lineCode, dayOffset, nowMillis)

    /**
     * Times (epoch seconds) of today's runs of [lineCode] at [stop], from the timetable already on the phone: never
     * downloads it. Unlike the arrivals of the stop, it also has the runs hidden there because the line has no vehicle.
     */
    suspend fun scheduledRunSeconds(stop: TransitStop, lineCode: String, nowMillis: Long): List<Long> {
        if (!staticRouteStore.hasCachedGtfsZip()) return emptyList()
        return staticRouteStore.getStopLineDayTimetable(stop, lineCode, 0, nowMillis).departures.map { it.epochSeconds }
    }

    /**
     * Direction of the runs of [lineCode] at [stop], [dayOffset] days from today, from the GTFS already on the phone (no download: `null`).
     * See [GttStopArrivalsMatching.directionOfScheduledRuns].
     */
    suspend fun directionOfScheduledRuns(
        stop: TransitStop,
        lineCode: String,
        headsign: String?,
        dayOffset: Int = 0,
    ): Int? {
        if (!staticRouteStore.hasCachedGtfsZip()) return null
        return GttStopArrivalsMatching.directionOfScheduledRuns(
            departures = staticRouteStore.getStopLineDayTimetable(stop, lineCode, dayOffset).departures,
            headsign = headsign,
            tripDirections = staticRouteStore.getTripDirectionsForLineIfZipReady(lineCode),
        )
    }

    @Volatile
    internal var cachedAlerts: List<ServiceAlertInfo> = emptyList()

    /** Kept apart from [cachedAlerts] so badges, notifications and widgets never see them. */
    internal val longRunningAlertsFlow =
        kotlinx.coroutines.flow.MutableStateFlow<List<ServiceAlertInfo>>(emptyList())

    @Volatile
    internal var lastAlertsFetchMillis: Long = 0L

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
        val lastDepotLoadSummary: String = "",
        /** Last stop board asked to MaTO (GraphQL); `null` if none yet. */
        val matoArrivals: String? = null,
        val isMatoArrivalsDown: Boolean = false,
        val verifiedGraceCount: Int = 0,
        val kinematicTrackedCount: Int = 0,
    )

    @Volatile
    private var simulatedVehicleCrowdingEnabled: Boolean = false

    /** Whether Android says that the phone's own network reaches the internet: then missing data are not for the user to fix. */
    fun isDeviceOnline(): Boolean = outageDetector.checkCurrentConnectivity().isHealthyForOutageCheck

    fun getCurrentOutageReport(): GttDataOutageReport? = outageDetector.currentActiveOutage()

    fun isSimulatedOutageEnabled(): Boolean = outageDetector.isSimulatedOutageEnabled()

    fun toggleSimulatedOutage(): GttDataOutageReport? {
        val next = !outageDetector.isSimulatedOutageEnabled()
        return outageDetector.setSimulatedOutage(next)
    }

    fun isSimulatedVehicleCrowdingEnabled(): Boolean = simulatedVehicleCrowdingEnabled

    fun toggleSimulatedVehicleCrowding(): Boolean {
        val next = !simulatedVehicleCrowdingEnabled
        simulatedVehicleCrowdingEnabled = next
        return next
    }

    internal fun applySimulatedVehicleCrowdingIfEnabled(
        vehicles: List<BusVehicle>,
        baseCrowded: Map<String, ServiceAlertInfo>,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): Map<String, ServiceAlertInfo> {
        val cleaned = baseCrowded.filterValues { it.id != SIMULATED_CROWDING_ALERT_ID }
        if (!simulatedVehicleCrowdingEnabled || vehicles.isEmpty()) return cleaned
        val targetBus = vehicles.firstOrNull { it.bearing != null } ?: vehicles.first()
        val fleetKey = GttIdentifiers.canonicalFleetId(targetBus.vehicleId)
            .ifBlank { GttIdentifiers.canonicalFleetId(targetBus.label) }
            .ifBlank { return cleaned }
        val synthetic = ServiceAlertInfo(
            id = SIMULATED_CROWDING_ALERT_ID,
            headerText = "Capacità posti disponibili non garantita sul mezzo $fleetKey",
            descriptionText = "Simulazione debug: capacità massima dei posti raggiunta.",
            affectedLines = setOf(targetBus.lineCode),
            activePeriods = listOf(
                com.tobus.data.model.servicealerts.AlertTimeRange(
                    startEpochSeconds = nowEpochSeconds - 60L,
                    endEpochSeconds = nowEpochSeconds + 3_600L,
                ),
            ),
            gtfsCause = 3,
            gtfsEffect = 2,
        )
        return LinkedHashMap(cleaned).apply { put(fleetKey, synthetic) }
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

    fun getDebugRuntimeTelemetry(): DebugRuntimeTelemetry =
        getDebugRuntimeTelemetryImpl()

    suspend fun runFullSourcesProbeNow(focusLine: String?): String =
        runFullSourcesProbeNowImpl(focusLine)

    suspend fun diagnoseRouteFetch(lineCode: String): String =
        diagnoseRouteFetchImpl(lineCode)

    private val matoStreamOwnerLock = Any()

    @Volatile
    private var activeMatoStreamOwner: Any? = null

    fun startMatoLiveStream(
        lineCode: String,
        owner: Any? = null,
        onFocusedUpdate: () -> Unit,
    ) {
        val cleaned = lineCode.trim().uppercase()
        if (cleaned.isEmpty()) return
        synchronized(matoStreamOwnerLock) {
            activeMatoStreamOwner = owner
            lastFocusLine = cleaned
            matoMqttClient.start(cleaned, onFocusedUpdate)
        }
    }

    fun updateMatoLiveLine(lineCode: String) {
        val cleaned = lineCode.trim().uppercase()
        if (cleaned.isEmpty()) return
        lastFocusLine = cleaned
        matoMqttClient.setFocusedLine(cleaned)
    }

    fun stopMatoLiveStream(owner: Any? = null) {
        synchronized(matoStreamOwnerLock) {
            val currentOwner = activeMatoStreamOwner
            if (owner != null && currentOwner != null && currentOwner !== owner) {
                return
            }
            activeMatoStreamOwner = null
            matoMqttClient.stop()
        }
    }

    fun createDedicatedMatoMqttClient(): MatoMqttLiveClient =
        MatoMqttLiveClient(isDedicatedServiceClient = true) { httpClient }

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

    suspend fun clearLocalCaches(): Int = withContext(Dispatchers.IO) {
        stopNameMemoryCache.clear()
        movementTracker.clear()
        verifiedDropoutGraceCache.clear()
        liveTrackedLines.clear()
        var deleted = routeGeometryService.clearCaches()
        deleted += depotGeometryService.clearCache()
        com.tobus.data.model.fleet.GttFleetAnalyzer.resetDepotsToDefault()
        deleted += diskCache.clearAll()
        deleted
    }

    fun getLiveMatoOverlaySnapshot(
        dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
    ): LiveFeedSnapshot? = getLiveMatoOverlaySnapshotImpl(dataSourceMode)

    suspend fun fetchLiveVehicles(
        includeSecondaryFeeds: Boolean = true,
        widgetFastMode: Boolean = false,
        focusLine: String? = null,
        dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
        includeAlerts: Boolean = true,
    ): Result<LiveFeedSnapshot> = fetchLiveVehiclesImpl(
        includeSecondaryFeeds = includeSecondaryFeeds,
        widgetFastMode = widgetFastMode,
        focusLine = focusLine,
        dataSourceMode = dataSourceMode,
        includeAlerts = includeAlerts,
    )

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

    /** See [LiveTrackedLines.looksUntracked]. Learns from the last reading first, in case no stop was opened yet. */
    suspend fun looksWithoutLivePositions(lineCode: String): Boolean = withContext(Dispatchers.IO) {
        lastSnapshot?.let { liveTrackedLines.record(it.allVehicles, it.fetchedAtMillis) }
        liveTrackedLines.looksUntracked(lineCode, System.currentTimeMillis())
    }

    fun getCachedActiveLinesFast(
        maxAgeMillis: Long = GttRepositoryDiskCache.ACTIVE_LINES_CACHE_TTL_MS,
    ): List<LineSummary> = diskCache.getCachedActiveLinesFast(staticRouteStore, maxAgeMillis)

    fun cachedActiveLinesSavedAtMillis(): Long = diskCache.activeLinesSavedAtMillis()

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

            val cachedFallback = getCachedActiveLinesFast()
            if (cachedFallback.isNotEmpty()) {
                return@coroutineScope Result.success(mergeLineSummariesWithCatalog(liveSummaries, cachedFallback))
            }

            Result.failure(IOException("Feed linee GTT non raggiungibili al momento"))
        }
    }

    suspend fun getKnownStaticLineCatalog(): List<LineSummary> = withContext(Dispatchers.IO) {
        staticRouteStore.getAllKnownLineSummaries(downloadIfNeeded = false)
    }

    /**
     * Alerts of the last successful read, or null when no read has succeeded in this process.
     * Use this, not [LiveFeedSnapshot.alerts], to decide that there are no alerts: a snapshot has an
     * empty list also when alerts were not requested or the GTT server did not answer, and the
     * widget would replace a real detour with "all clear" (seen on 24/12 with line 35).
     */
    fun lastKnownAlertsOrNull(): List<ServiceAlertInfo>? =
        if (lastAlertsFetchMillis > 0L) cachedAlerts else null

    private val detoursDrivenNoMore = DetoursDrivenNoMore()

    /** The detours the vehicles are driving whose notice GTT still publishes; empty while the function is off. */
    suspend fun drawnDetours(nowMillis: Long = System.currentTimeMillis()): List<DrawnDetour> {
        if (!DetourFeed.isEnabled(appContext)) return emptyList()
        val alerts = lastKnownAlertsOrNull()?.let { it + longRunningAlertsFlow.value }
        val announced = DrawnDetours.stillAnnounced(DetourFeed.current(appContext, nowMillis), alerts, nowMillis / 1000L)
        return detoursDrivenNoMore.without(announced, lastSnapshot?.allVehicles.orEmpty())
    }

    suspend fun fetchServiceAlertsNow(): List<ServiceAlertInfo>? = withContext(Dispatchers.IO) {
        val result = httpFeeds.fetchAlertsSource(cachedAlerts.size)
        val alerts = result.alerts
        if (alerts != null) {
            cachedAlerts = alerts
            longRunningAlertsFlow.value = result.longRunning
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

    suspend fun getLineStopsByDirection(lineCode: String): Map<Int, List<TransitStop>> =
        staticRouteStore.getLineStopsByDirection(lineCode)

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

    /** See [GttRouteGeometryService.prepareFromSavedTimetable]. */
    suspend fun prepareRoutesFromSavedTimetable(lineCodes: Collection<String>): Boolean {
        val live = getLastCachedSnapshot()?.allVehicles.orEmpty()
        val tripsByLine = lineCodes.associateWith { code ->
            live.filter { it.lineCode.equals(code, ignoreCase = true) }
                .mapNotNullTo(HashSet()) { it.tripId?.trim()?.takeIf(String::isNotEmpty) }
        }
        return routeGeometryService.prepareFromSavedTimetable(lineCodes, tripsByLine)
    }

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

    /** See [GttStopArrivalsCoordinator.isStopBoardUnanswered]. */
    fun isStopBoardUnanswered(stop: TransitStop): Boolean = stopArrivalsCoordinator.isStopBoardUnanswered(stop)

    fun reconcileCachedStopArrivals(
        stop: TransitStop,
        preferredLine: String,
        liveVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopArrival>? = stopArrivalsCoordinator.reconcileCachedStopArrivals(
        stop = stop,
        preferredLine = preferredLine,
        liveVehicles = liveVehicles,
        routePatterns = routePatterns,
        nowMillis = nowMillis,
    )

    internal fun deduplicateArrivals(
        list: List<StopArrival>,
    ): MutableList<StopArrival> = GttStopArrivalsParser.deduplicateArrivals(list)

    fun getCachedVerifiedDepotsFast(): List<GttDepot> =
        depotGeometryService.loadCachedDepotsFast()

    suspend fun ensureDepotPolygonsLoaded(forceRefresh: Boolean = false): List<GttDepot> =
        depotGeometryService.fetchOrLoadDepots(forceRefresh = forceRefresh)

    companion object {
        private const val SIMULATED_CROWDING_ALERT_ID = "debug_sim_crowding"
        internal const val ALERTS_TTL_MS = 35_000L
        private const val TRIP_UPDATES_CACHE_TTL_MS = 4L * 60L * 1000L
        internal const val OVERLAY_HTTP_CACHE_TTL_MS = GttVehicleMergeEngine.OVERLAY_HTTP_CACHE_TTL_MS
        internal val METRO_LINE_SUMMARY = GttLineCatalogBuilder.METRO_LINE_SUMMARY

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
        ): List<BusVehicle> = GttTripDelayEnricher.enrichWithTripUpdates(
            vehicles = vehicles,
            activeTripUpdates = activeTripUpdates,
        )

        internal fun updateLineSummariesForFocusLine(
            baseSummaries: List<LineSummary>,
            vehicles: List<BusVehicle>,
            focusLine: String?,
        ): List<LineSummary> = GttLineCatalogBuilder.updateLineSummariesForFocusLine(
            baseSummaries = baseSummaries,
            vehicles = vehicles,
            focusLine = focusLine,
        )

        internal fun mergeLineSummariesWithCatalog(
            liveSummaries: List<LineSummary>,
            catalogSummaries: List<LineSummary>,
        ): List<LineSummary> = GttLineCatalogBuilder.mergeLineSummariesWithCatalog(
            liveSummaries = liveSummaries,
            catalogSummaries = catalogSummaries,
        )

        internal fun mergeLiveSummariesWithStaticCatalog(
            liveSummaries: List<LineSummary>,
            staticCatalog: List<LineSummary>,
        ): List<LineSummary> = GttLineCatalogBuilder.mergeLiveSummariesWithStaticCatalog(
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
            activeTripUpdates: List<TripDelayInfo> = emptyList(),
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
            activeTripUpdates = activeTripUpdates,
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

        internal fun resolveRealtimeTerminusDeparture(
            bus: BusVehicle,
            departingStopId: String,
            tripUpdates: List<TripDelayInfo>,
            nowMillis: Long,
        ): TerminusDepartureInfo? {
            if (tripUpdates.isEmpty()) return null
            val targetStop = departingStopId.trim()
            if (targetStop.isEmpty()) return null
            val nowSec = nowMillis / 1000L
            val minEpoch = nowSec - GtfsStaticTerminusDepartures.TERMINUS_EXACT_OVERDUE_GRACE_SECONDS
            val maxEpoch = nowSec + 3600L
            val busTrip = bus.tripId?.trim()?.takeIf { it.isNotEmpty() }
            val busLineKey = GtfsStaticCsvAndCalendar.normalizeLineKey(bus.lineCode)

            var bestTripMatch: TerminusDepartureInfo? = null
            var bestVehicleMatch: TerminusDepartureInfo? = null

            for (tu in tripUpdates) {
                if (tu.stopPredictions.isEmpty()) continue
                val tripMatched = busTrip != null && !tu.tripId.isNullOrBlank() && tu.tripId.trim() == busTrip
                val vehicleMatched = !tripMatched && !tu.vehicleId.isNullOrBlank() && (
                    tu.vehicleId.trim().equals(bus.vehicleId, ignoreCase = true) ||
                        tu.vehicleId.trim().equals(bus.label, ignoreCase = true)
                    ) && (
                    tu.routeId.isNullOrBlank() ||
                        GtfsStaticCsvAndCalendar.normalizeLineKey(
                            GttIdentifiers.normalizeGttLineCode(tu.routeId),
                        ) == busLineKey
                    )
                if (!tripMatched && !vehicleMatched) continue

                val predIdx = tu.stopPredictions.indexOfFirst {
                    it.stopId.trim().equals(targetStop, ignoreCase = true)
                }
                if (predIdx < 0) continue
                val pred = tu.stopPredictions[predIdx]
                // Skip arriving-trip final-stop predictions at shared terminus stops:
                // if this stop is the last stop of a multi-stop TripUpdate, or a single-stop
                // prediction with arrival-only (no departure time), the trip is ENDING here.
                val isFinalArrivalOnly =
                    (predIdx > 0 && predIdx == tu.stopPredictions.lastIndex) ||
                        (tu.stopPredictions.size == 1 && pred.departureEpochSeconds == null)
                if (isFinalArrivalOnly) continue
                val depEpoch = pred.departureEpochSeconds ?: pred.arrivalEpochSeconds ?: continue
                if (depEpoch !in minEpoch..maxEpoch) continue

                val info = TerminusDepartureInfo(
                    vehicleId = bus.vehicleId,
                    stopId = targetStop,
                    departureEpochSeconds = depEpoch,
                    isRealtime = true,
                    isExactVehicleTrip = true,
                    delaySeconds = pred.delaySeconds ?: tu.delaySeconds,
                )
                if (tripMatched) {
                    if (bestTripMatch == null || info.departureEpochSeconds < bestTripMatch.departureEpochSeconds) {
                        bestTripMatch = info
                    }
                } else {
                    if (bestVehicleMatch == null || info.departureEpochSeconds < bestVehicleMatch.departureEpochSeconds) {
                        bestVehicleMatch = info
                    }
                }
            }
            return bestTripMatch ?: bestVehicleMatch
        }
    }
}
