package com.tobus.data.network

import android.os.SystemClock
import android.util.Log
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.RoutePattern
import com.tobus.util.awaitResponse
import com.tobus.util.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * Loads, simplifies, stitches, and caches Turin GTT street-by-street route geometries & stop lists:
 * 1. Same-day RAM / Disk cache (`route_v5_<LINE>_<YYYYMMDD>.json`)
 * 2. Daily-updated MaTO / 5T GraphQL with `tripsForDate(serviceDate)` + live `activeTripIds`
 * 3. Official GTT Static GTFS ZIP filtered by today's calendar & live trips
 * 4. OpenStreetMap Overpass API last-resort fallback
 */
internal class GttRouteGeometryService(
    private val cacheDirProvider: () -> File,
    private val matoFastHttpClientProvider: () -> OkHttpClient,
    private val routeHttpClientProvider: () -> OkHttpClient,
    private val staticRouteStoreProvider: () -> GttStaticRouteStore,
    private val stopNameCache: ConcurrentHashMap<String, String>,
    private val userAgent: String,
    private val matoEndpoints: List<String>,
    private val overpassEndpoints: List<String>,
) {
    private val routeMemoryCache = ConcurrentHashMap<String, List<RoutePattern>>()
    private val inFlightRouteFetches = ConcurrentHashMap<String, CompletableDeferred<List<RoutePattern>>>()
    private val backgroundBatchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val zipBatchMutex = Mutex()

    @Volatile
    var lastRouteLoadSummary: String = "Nessun percorso caricato"
        private set

    @Volatile
    private var preferredMatoEndpointIdx: Int = 0

    @Volatile
    private var preferredMatoQueryIdx: Int = 0

    @Volatile
    private var matoRouteDownUntilMillis: Long = 0L

    @Volatile
    private var consecutiveMatoEmptyCount: Int = 0

    @Volatile
    private var lastPrunedRomeDate: String = ""

    fun getMemoryCachedPatterns(normalizedLine: String): List<RoutePattern> {
        val todayYyyyMmDd = formatRomeYyyyMmDd(System.currentTimeMillis())
        return routeMemoryCache["${normalizedLine}_$todayYyyyMmDd"]
            ?: routeMemoryCache[normalizedLine].orEmpty()
    }

    /**
     * Automatically removes expired previous-day route files (`route_v*_<OLD_DATE>.json`)
     * and stale RAM entries once per Europe/Rome service day so holiday/weekday transitions
     * never leave obsolete route shapes on disk or in memory.
     */
    internal fun pruneStaleDiskRouteCachesIfNeeded(todayYyyyMmDd: String): Int {
        if (lastPrunedRomeDate == todayYyyyMmDd) return 0
        lastPrunedRomeDate = todayYyyyMmDd
        val suffix = "_$todayYyyyMmDd.json"
        // Evict stale-day RAM entries (dated keys from prior days and bare alias keys).
        val staleMemKeys = routeMemoryCache.keys.filter { key ->
            val hasDateSuffix = key.length > 9 && key[key.length - 9] == '_' &&
                key.takeLast(8).all { it.isDigit() }
            if (hasDateSuffix) {
                !key.endsWith("_$todayYyyyMmDd")
            } else {
                !routeMemoryCache.containsKey("${key}_$todayYyyyMmDd")
            }
        }
        for (staleKey in staleMemKeys) {
            routeMemoryCache.remove(staleKey)
        }
        var deleted = 0
        runCatching {
            cacheDirProvider().listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.name.startsWith("route_v") &&
                    file.name.endsWith(".json") &&
                    !file.name.endsWith(suffix)
                ) {
                    if (file.delete()) deleted++
                }
            }
        }
        return deleted
    }

    fun getMemoryCachedPatternsBatch(lineCodes: Collection<String>): Map<String, List<RoutePattern>> {
        if (lineCodes.isEmpty()) return emptyMap()
        val todayYyyyMmDd = formatRomeYyyyMmDd(System.currentTimeMillis())
        val out = HashMap<String, List<RoutePattern>>(lineCodes.size)
        for (raw in lineCodes) {
            val norm = GtfsRtProtobufParser.normalizeGttLineCode(raw)
            if (norm.isEmpty() || norm == "?") continue
            val cached = routeMemoryCache["${norm}_$todayYyyyMmDd"]?.takeIf { it.isNotEmpty() }
                ?: routeMemoryCache[norm]?.takeIf { it.isNotEmpty() }
            if (cached != null) out[norm] = cached
        }
        return out
    }

    /**
     * Invokes [onReady] once any currently in-flight background route extractions for [lineCodes]
     * finish and populate at least one newly cached line pattern.
     */
    fun notifyWhenInFlightComplete(
        lineCodes: Collection<String>,
        onReady: () -> Unit,
    ) {
        val todayYyyyMmDd = formatRomeYyyyMmDd(System.currentTimeMillis())
        val pending = lineCodes
            .map { GtfsRtProtobufParser.normalizeGttLineCode(it) }
            .filter { it.isNotEmpty() && it != "?" }
            .distinct()
            .mapNotNull { norm -> inFlightRouteFetches["${norm}_$todayYyyyMmDd"] }
            .distinct()
        if (pending.isEmpty()) return
        backgroundBatchScope.launch {
            var anyLoaded = false
            for (d in pending) {
                val loaded = runSuspendCatching { withTimeoutOrNull(18_000L) { d.await() } }.getOrNull()
                if (!loaded.isNullOrEmpty()) anyLoaded = true
            }
            if (anyLoaded) {
                runCatching { onReady() }
            }
        }
    }

    fun cacheRamCount(): Int = routeMemoryCache.size

    fun cacheDiskCount(): Int =
        runCatching { cacheDirProvider().listFiles()?.count { it.isFile } ?: 0 }.getOrDefault(0)

    fun clearCaches(): Int {
        routeMemoryCache.clear()
        var deleted = 0
        runCatching {
            cacheDirProvider().listFiles()?.forEach { f ->
                if (f.isFile && f.delete()) deleted++
            }
        }
        return deleted
    }

    suspend fun fetchRoutePatterns(
        lineCode: String,
        activeTripIds: Set<String> = emptySet(),
        forceRefresh: Boolean = false,
    ): List<RoutePattern> = withContext(Dispatchers.IO) {
        val normalized = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (normalized.isEmpty() || normalized == "?") return@withContext emptyList()

        val nowMillis = System.currentTimeMillis()
        val todayYyyyMmDd = formatRomeYyyyMmDd(nowMillis)
        pruneStaleDiskRouteCachesIfNeeded(todayYyyyMmDd)
        val memKey = "${normalized}_$todayYyyyMmDd"

        if (!forceRefresh) {
            routeMemoryCache[memKey]?.let {
                val totalStops = it.sumOf { p -> p.stops.size }
                lastRouteLoadSummary = "L.$normalized via Cache RAM (${it.size} dir, $totalStops ferm)"
                return@withContext it
            }
        }

        val safeKey = normalized.replace(SAFE_ROUTE_KEY_REGEX, "_")
        val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
        if (!forceRefresh && diskFile.exists() && nowMillis - diskFile.lastModified() < ROUTE_CACHE_TTL_MS) {
            runCatching { parseCachedPatterns(diskFile.readText()) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    cacheRouteStops(it)
                    routeMemoryCache[memKey] = it
                    routeMemoryCache[normalized] = it
                    val totalStops = it.sumOf { p -> p.stops.size }
                    lastRouteLoadSummary = "L.$normalized via Cache Disco (${it.size} dir, $totalStops ferm)"
                    return@withContext it
                }
        }

        // Coalesce concurrent requests for the same line (e.g. main UI + Map Widget firing together
        // on line switch) so two threads never parse the 12.7MB GTFS zip simultaneously.
        if (!forceRefresh) {
            inFlightRouteFetches[memKey]?.let { existingDeferred ->
                val awaited = runSuspendCatching { existingDeferred.await() }.getOrNull()
                if (!awaited.isNullOrEmpty()) return@withContext awaited
            }
        }
        val myDeferred = CompletableDeferred<List<RoutePattern>>()
        val existingDeferred = if (!forceRefresh) inFlightRouteFetches.putIfAbsent(memKey, myDeferred) else null
        if (existingDeferred != null) {
            val awaited = runSuspendCatching { existingDeferred.await() }.getOrNull()
            if (!awaited.isNullOrEmpty()) return@withContext awaited
        }
        if (existingDeferred == null) {
            inFlightRouteFetches[memKey] = myDeferred
        }

        try {
            val routeFetchStart = SystemClock.elapsedRealtime()
            var routeSourceTag = "none"

            val staticStore = staticRouteStoreProvider()
            val hasLocalGtfs = staticStore.hasCachedGtfsZip()
            val skipMatoForLocalLiveVerify = forceRefresh &&
                activeTripIds.isNotEmpty() &&
                hasLocalGtfs &&
                nowMillis < matoRouteDownUntilMillis

            var fetched: List<RoutePattern> = emptyList()
            if (!skipMatoForLocalLiveVerify && nowMillis >= matoRouteDownUntilMillis) {
                fetched = queryMatoGraphQl(normalized, todayYyyyMmDd, activeTripIds, nowMillis = nowMillis)
                if (fetched.isNotEmpty()) {
                    routeSourceTag = "MaTO GraphQL ($normalized)"
                }
                if (fetched.isEmpty() && !hasLocalGtfs && nowMillis >= matoRouteDownUntilMillis) {
                    for (altQuery in GtfsRtProtobufParser.alternateFeedQueryCodes(normalized)) {
                        fetched = queryMatoGraphQl(
                            lineCode = altQuery,
                            todayYyyyMmDd = todayYyyyMmDd,
                            activeTripIds = activeTripIds,
                            matchTargetLine = normalized,
                            nowMillis = nowMillis,
                        )
                        if (fetched.isNotEmpty()) {
                            routeSourceTag = "MaTO GraphQL (alt:$altQuery)"
                            break
                        }
                        if (nowMillis < matoRouteDownUntilMillis) break
                    }
                }
            }

            if (fetched.isEmpty()) {
                fetched = staticStore.getRoutePatternsForLine(normalized, nowMillis, activeTripIds)
                if (fetched.isNotEmpty()) routeSourceTag = "GTFS Statico"
            }

            if (fetched.isEmpty()) {
                fetched = queryOverpassTurinRoute(normalized)
                if (fetched.isNotEmpty()) {
                    routeSourceTag = "OSM Overpass ($normalized)"
                } else {
                    for (altQuery in GtfsRtProtobufParser.alternateFeedQueryCodes(normalized)) {
                        fetched = queryOverpassTurinRoute(altQuery)
                        if (fetched.isNotEmpty()) {
                            routeSourceTag = "OSM Overpass (alt:$altQuery)"
                            break
                        }
                    }
                }
            }

            val routeElapsedMs = SystemClock.elapsedRealtime() - routeFetchStart
            val totalStops = fetched.sumOf { it.stops.size }
            lastRouteLoadSummary = "L.$normalized via $routeSourceTag (${fetched.size} dir, $totalStops ferm, ${routeElapsedMs}ms)"
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ROUTE,
                message = "Percorso L.$normalized: $routeSourceTag",
                detail = "dir=${fetched.size} fermate=$totalStops ${routeElapsedMs}ms liveTrips=${activeTripIds.size}",
                severity = if (fetched.isNotEmpty()) DiagSeverity.OK else DiagSeverity.WARN,
            )

            if (fetched.isNotEmpty()) {
                cacheRouteStops(fetched)
                routeMemoryCache[memKey] = fetched
                routeMemoryCache[normalized] = fetched
                runCatching { diskFile.writeText(serializePatterns(fetched)) }
            }
            myDeferred.complete(fetched)
            fetched
        } catch (t: Throwable) {
            myDeferred.complete(emptyList())
            throw t
        } finally {
            inFlightRouteFetches.remove(memKey, myDeferred)
        }
    }

    /**
     * Low-latency route loader for stop arrival verification & cross-line bus focusing:
     * checks same-day RAM/disk cache first, then local GTFS zip (if cached on disk),
     * and finally bounded network fetch so stop interactions stay instantaneous.
     */
    suspend fun getFastRoutePatternsForLine(
        lineCode: String,
        activeTripIds: Set<String> = emptySet(),
    ): List<RoutePattern> = withContext(Dispatchers.IO) {
        val normalized = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (normalized.isEmpty() || normalized == "?") return@withContext emptyList()

        val nowMillis = System.currentTimeMillis()
        val todayYyyyMmDd = formatRomeYyyyMmDd(nowMillis)
        pruneStaleDiskRouteCachesIfNeeded(todayYyyyMmDd)
        val memKey = "${normalized}_$todayYyyyMmDd"

        routeMemoryCache[memKey]?.takeIf { it.isNotEmpty() }?.let { return@withContext it }

        val safeKey = normalized.replace(SAFE_ROUTE_KEY_REGEX, "_")
        val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
        if (diskFile.exists() && nowMillis - diskFile.lastModified() < ROUTE_CACHE_TTL_MS) {
            runCatching { parseCachedPatterns(diskFile.readText()) }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?.let {
                    cacheRouteStops(it)
                    routeMemoryCache[memKey] = it
                    routeMemoryCache[normalized] = it
                    return@withContext it
                }
        }

        val store = staticRouteStoreProvider()
        if (store.hasCachedGtfsZip()) {
            val fromZip = runSuspendCatching {
                store.getRoutePatternsForLine(normalized, nowMillis, activeTripIds)
            }.getOrNull().orEmpty()
            if (fromZip.isNotEmpty()) {
                cacheRouteStops(fromZip)
                routeMemoryCache[memKey] = fromZip
                routeMemoryCache[normalized] = fromZip
                runCatching { diskFile.writeText(serializePatterns(fromZip)) }
                return@withContext fromZip
            }
        }

        withTimeoutOrNull(3_600L) {
            fetchRoutePatterns(normalized, activeTripIds)
        }.orEmpty()
    }

    /**
     * Batch route pattern loader for multi-line stop arrivals:
     * 1. Serves all lines already in RAM cache in < 1ms.
     * 2. Hydrates any lines cached on disk today in ~2ms each.
     * 3. Extracts ALL remaining missing lines from the local GTFS ZIP in ONE single pass
     *    (avoiding N× parallel 60MB decompressions that previously timed out at 2.4s),
     *    persisting each result into both RAM and today's disk cache.
     * 4. Only falls back to bounded network fetches if the GTFS ZIP isn't on disk yet.
     */
    suspend fun getFastRoutePatternsBatch(
        lineCodes: Collection<String>,
        activeTripIdsByLine: Map<String, Set<String>> = emptyMap(),
    ): Map<String, List<RoutePattern>> = withContext(Dispatchers.IO) {
        val normalizedLines = lineCodes
            .map { GtfsRtProtobufParser.normalizeGttLineCode(it) }
            .filter { it.isNotEmpty() && it != "?" }
            .distinct()
        if (normalizedLines.isEmpty()) return@withContext emptyMap()

        val nowMillis = System.currentTimeMillis()
        val todayYyyyMmDd = formatRomeYyyyMmDd(nowMillis)
        pruneStaleDiskRouteCachesIfNeeded(todayYyyyMmDd)
        val result = ConcurrentHashMap<String, List<RoutePattern>>(normalizedLines.size)
        val missingAfterRamAndDisk = ArrayList<String>()

        for (norm in normalizedLines) {
            val memKey = "${norm}_$todayYyyyMmDd"
            val fromRam = routeMemoryCache[memKey]?.takeIf { it.isNotEmpty() }
            if (fromRam != null) {
                result[norm] = fromRam
                continue
            }
            val safeKey = norm.replace(SAFE_ROUTE_KEY_REGEX, "_")
            val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
            val fromDisk = if (diskFile.exists() && nowMillis - diskFile.lastModified() < ROUTE_CACHE_TTL_MS) {
                runCatching { parseCachedPatterns(diskFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            if (fromDisk != null) {
                cacheRouteStops(fromDisk)
                routeMemoryCache[memKey] = fromDisk
                routeMemoryCache[norm] = fromDisk
                result[norm] = fromDisk
            } else {
                missingAfterRamAndDisk.add(norm)
            }
        }

        if (missingAfterRamAndDisk.isEmpty()) return@withContext HashMap(result)

        val store = staticRouteStoreProvider()
        if (store.hasCachedGtfsZip()) {
            val deferredsToAwait = LinkedHashMap<String, CompletableDeferred<List<RoutePattern>>>(missingAfterRamAndDisk.size)
            val newlyOwned = LinkedHashMap<String, CompletableDeferred<List<RoutePattern>>>()
            for (norm in missingAfterRamAndDisk) {
                val memKey = "${norm}_$todayYyyyMmDd"
                val freshDeferred = CompletableDeferred<List<RoutePattern>>()
                val existing = inFlightRouteFetches.putIfAbsent(memKey, freshDeferred)
                if (existing != null) {
                    deferredsToAwait[norm] = existing
                } else {
                    deferredsToAwait[norm] = freshDeferred
                    newlyOwned[norm] = freshDeferred
                }
            }

            if (newlyOwned.isNotEmpty()) {
                // Run the local GTFS ZIP batch scan on an application-scoped background coroutine
                // serialized by zipBatchMutex so a caller's withTimeoutOrNull NEVER aborts or
                // discards the extracted routes before they are persisted into RAM & disk cache.
                backgroundBatchScope.launch {
                    try {
                        zipBatchMutex.withLock {
                            val linesStillNeeded = ArrayList<String>(newlyOwned.size)
                            for ((norm, deferred) in newlyOwned) {
                                val memKey = "${norm}_$todayYyyyMmDd"
                                val cachedNow = routeMemoryCache[memKey]?.takeIf { it.isNotEmpty() }
                                if (cachedNow != null) {
                                    deferred.complete(cachedNow)
                                } else {
                                    linesStillNeeded.add(norm)
                                }
                            }
                            if (linesStillNeeded.isNotEmpty()) {
                                val fromZipBatch = runSuspendCatching {
                                    store.getRoutePatternsBatchForLines(
                                        lineCodes = linesStillNeeded,
                                        nowMillis = nowMillis,
                                        activeTripIdsByLine = activeTripIdsByLine,
                                    )
                                }.getOrNull().orEmpty()
                                for (norm in linesStillNeeded) {
                                    val patterns = fromZipBatch[norm]
                                        ?: fromZipBatch[GtfsStaticCsvAndCalendar.normalizeLineKey(norm)]
                                        ?: emptyList()
                                    if (patterns.isNotEmpty()) {
                                        val memKey = "${norm}_$todayYyyyMmDd"
                                        val safeKey = norm.replace(SAFE_ROUTE_KEY_REGEX, "_")
                                        val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
                                        cacheRouteStops(patterns)
                                        routeMemoryCache[memKey] = patterns
                                        routeMemoryCache[norm] = patterns
                                        runCatching { diskFile.writeText(serializePatterns(patterns)) }
                                    }
                                    newlyOwned[norm]?.complete(patterns)
                                }
                            }
                        }
                    } catch (c: kotlinx.coroutines.CancellationException) {
                        throw c
                    } catch (_: Throwable) {
                        newlyOwned.values.forEach { it.complete(emptyList()) }
                    } finally {
                        for ((norm, deferred) in newlyOwned) {
                            if (!deferred.isCompleted) deferred.complete(emptyList())
                            inFlightRouteFetches.remove("${norm}_$todayYyyyMmDd", deferred)
                        }
                    }
                }
            }

            for ((norm, deferred) in deferredsToAwait) {
                val patterns = deferred.await()
                if (patterns.isNotEmpty()) {
                    result[norm] = patterns
                }
            }
            return@withContext HashMap(result)
        }

        // Local GTFS ZIP not on disk yet (fresh install): bounded network fallback.
        withTimeoutOrNull(2_400L) {
            coroutineScope {
                missingAfterRamAndDisk.take(6).forEach { norm ->
                    async {
                        val fetched = runSuspendCatching {
                            fetchRoutePatterns(norm, activeTripIdsByLine[norm].orEmpty())
                        }.getOrNull().orEmpty()
                        if (fetched.isNotEmpty()) {
                            result[norm] = fetched
                        }
                    }
                }
            }
        }

        HashMap(result)
    }

    private fun cacheRouteStops(patterns: List<RoutePattern>) {
        for (p in patterns) {
            for (st in p.stops) {
                if (st.name.isNotBlank()) {
                    if (st.stopId.isNotBlank()) stopNameCache[st.stopId] = st.name
                    if (st.stopCode.isNotBlank()) stopNameCache[st.stopCode] = st.name
                }
            }
        }
    }

    private suspend fun queryMatoGraphQl(
        lineCode: String,
        todayYyyyMmDd: String,
        activeTripIds: Set<String> = emptySet(),
        matchTargetLine: String = lineCode,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<RoutePattern> {
        if (nowMillis < matoRouteDownUntilMillis) return emptyList()
        val escapedName = lineCode.replace("\"", "")
        val queries = listOf(
            """
            {
              routes(name: "$escapedName") {
                shortName
                patterns {
                  code
                  name
                  directionId
                  tripsForDate(serviceDate: "$todayYyyyMmDd") {
                    gtfsId
                  }
                  geometry {
                    lat
                    lon
                  }
                  stops {
                    gtfsId
                    code
                    name
                    lat
                    lon
                  }
                }
              }
            }
            """.trimIndent(),
            """
            {
              routes(name: "$escapedName") {
                shortName
                patterns {
                  id
                  name
                  directionId
                  tripsForDate(serviceDate: "$todayYyyyMmDd") {
                    gtfsId
                  }
                  patternGeometry {
                    points
                  }
                  stops {
                    gtfsId
                    code
                    name
                    lat
                    lon
                  }
                }
              }
            }
            """.trimIndent(),
            """
            {
              routes(name: "$escapedName") {
                shortName
                patterns {
                  code
                  name
                  directionId
                  trips {
                    gtfsId
                  }
                  geometry {
                    lat
                    lon
                  }
                  stops {
                    gtfsId
                    code
                    name
                    lat
                    lon
                  }
                }
              }
            }
            """.trimIndent(),
            """
            {
              routes(name: "$escapedName") {
                shortName
                patterns {
                  id
                  name
                  directionId
                  patternGeometry {
                    points
                  }
                  stops {
                    gtfsId
                    code
                    name
                    lat
                    lon
                  }
                }
              }
            }
            """.trimIndent(),
        )
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val client = matoFastHttpClientProvider()

        val endpointOrder = matoEndpoints.indices.sortedBy { if (it == preferredMatoEndpointIdx) 0 else 1 }
        val queryOrder = queries.indices.sortedBy { if (it == preferredMatoQueryIdx) 0 else 1 }
        var anyValidGraphQlData = false

        for (epIdx in endpointOrder) {
            val endpoint = matoEndpoints[epIdx]
            if (!MatoEndpointHealth.isAvailable(endpoint, nowMillis)) continue
            var endpointFailed = false
            for (qIdx in queryOrder) {
                if (endpointFailed) break
                val query = queries[qIdx]
                try {
                    val payload = JSONObject().put("query", query).toString()
                    val request = Request.Builder()
                        .url(endpoint)
                        .post(payload.toRequestBody(mediaType))
                        .header("User-Agent", userAgent)
                        .header("Accept", "application/json")
                        .header("Origin", "https://mato.muoversiatorino.it")
                        .build()

                    currentCoroutineContext().ensureActive()
                    client.newCall(request).awaitResponse().use { response ->
                        if (!response.isSuccessful) {
                            MatoEndpointHealth.recordHttpFailure(endpoint, response.code, nowMillis)
                            if (response.code == 403 || response.code == 404 || response.code == 405 || response.code >= 500) {
                                endpointFailed = true
                            }
                            continue
                        }
                        val body = response.body?.string() ?: continue
                        val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
                        val hasErrors = root.optJSONArray("errors")?.let { it.length() > 0 } == true
                        val hasDataRoutes = root.optJSONObject("data")?.optJSONArray("routes") != null
                        if (!hasErrors && hasDataRoutes) {
                            anyValidGraphQlData = true
                        }
                        val parsed = GttRouteGeometryParsers.parseMatoGraphQlResponse(body, matchTargetLine, activeTripIds)
                        if (parsed.isNotEmpty()) {
                            preferredMatoEndpointIdx = epIdx
                            preferredMatoQueryIdx = qIdx
                            matoRouteDownUntilMillis = 0L
                            consecutiveMatoEmptyCount = 0
                            return parsed
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    endpointFailed = true
                    Log.d(TAG, "MATO GraphQL skip su $endpoint: ${e.message}")
                }
            }
        }
        if (!anyValidGraphQlData || ++consecutiveMatoEmptyCount >= 2) {
            matoRouteDownUntilMillis = nowMillis + MATO_ROUTE_DOWN_COOLDOWN_MS
        }
        return emptyList()
    }

    private suspend fun queryOverpassTurinRoute(lineCode: String): List<RoutePattern> {
        val safeRef = lineCode.replace(OVERPASS_SAFE_REF_REGEX, "")
        if (safeRef.isBlank()) return emptyList()

        val ql = """
            [out:json][timeout:20];
            (
              relation["type"="route"]["route"="bus"]["ref"="$safeRef"](44.92,7.48,45.22,7.86);
              relation["type"="route"]["route"="tram"]["ref"="$safeRef"](44.92,7.48,45.22,7.86);
              relation["type"="route"]["route"="trolleybus"]["ref"="$safeRef"](44.92,7.48,45.22,7.86);
            );
            out geom;
        """.trimIndent()

        val mediaType = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
        val encodedBody = "data=" + URLEncoder.encode(ql, "UTF-8")
        val client = routeHttpClientProvider()

        for (endpoint in overpassEndpoints) {
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .post(encodedBody.toRequestBody(mediaType))
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .build()

                currentCoroutineContext().ensureActive()
                client.newCall(req).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) continue
                    val body = resp.body?.string() ?: continue
                    val parsed = GttRouteGeometryParsers.parseOverpassRelations(body, safeRef)
                    if (parsed.isNotEmpty()) return parsed
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Overpass skip $endpoint: ${e.message}")
            }
        }
        return emptyList()
    }

    companion object {
        private const val TAG = "GttRouteGeometry"
        private const val ROUTE_CACHE_TTL_MS = 3L * 60L * 60L * 1000L
        private const val MATO_ROUTE_DOWN_COOLDOWN_MS = 5L * 60L * 1000L
        private val SAFE_ROUTE_KEY_REGEX = Regex("[^A-Z0-9_]")
        private val OVERPASS_SAFE_REF_REGEX = Regex("[^A-Za-z0-9/+\\- ]")

        fun formatRomeYyyyMmDd(nowMillis: Long): String =
            GttRouteGeometryParsers.formatRomeYyyyMmDd(nowMillis)

        fun stitchConnectedWays(ways: List<List<GeoPoint>>): List<List<GeoPoint>> =
            GttRouteGeometryParsers.stitchConnectedWays(ways)

        fun decodeGooglePolyline(encoded: String): List<GeoPoint> =
            GttRouteGeometryParsers.decodeGooglePolyline(encoded)

        fun simplifySegment(points: List<GeoPoint>, maxPts: Int = 140): List<GeoPoint> =
            GttRouteGeometryParsers.simplifySegment(points, maxPts)

        fun serializePatterns(patterns: List<RoutePattern>): String =
            GttRouteGeometryParsers.serializePatterns(patterns)

        fun parseCachedPatterns(raw: String): List<RoutePattern> =
            GttRouteGeometryParsers.parseCachedPatterns(raw)
    }
}
