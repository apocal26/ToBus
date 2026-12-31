package com.tobus.data.routes

import android.os.SystemClock
import android.util.Log
import com.tobus.core.awaitResponse
import com.tobus.core.runSuspendCatching
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.timetable.GtfsStaticCsvAndCalendar
import com.tobus.data.timetable.GttStaticRouteStore
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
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

/**
 * Loads, simplifies, stitches, and caches Turin GTT street-by-street route geometries & stop lists:
 * 1. Same-day RAM / Disk cache (`route_v5_<LINE>_<YYYYMMDD>.json`)
 * 2. Official GTT Static GTFS ZIP filtered by today's calendar & live trips (same routes as MaTO, see DATA_SOURCES.md)
 * 3. OpenStreetMap Overpass API last-resort fallback
 */
internal class GttRouteGeometryService(
    private val cacheDirProvider: () -> File,
    private val routeHttpClientProvider: () -> OkHttpClient,
    private val staticRouteStoreProvider: () -> GttStaticRouteStore,
    private val stopNameCache: ConcurrentHashMap<String, String>,
    private val userAgent: String,
    private val overpassEndpoints: List<String>,
) {
    private val routeMemoryCache = ConcurrentHashMap<String, List<RoutePattern>>()

    /** When the OpenStreetMap route of a line was kept: see [routeToUse]. */
    private val fallbackKeptAtMillis = ConcurrentHashMap<String, Long>()
    private val inFlightRouteFetches = ConcurrentHashMap<String, CompletableDeferred<List<RoutePattern>>>()
    private val backgroundBatchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val zipBatchMutex = Mutex()

    @Volatile
    var lastRouteLoadSummary: String = "Nessun percorso caricato"
        private set

    @Volatile
    private var lastPrunedRomeDate: String = ""

    fun getMemoryCachedPatterns(normalizedLine: String): List<RoutePattern> {
        val todayYyyyMmDd = formatRomeYyyyMmDd(System.currentTimeMillis())
        return routeMemoryCache["${normalizedLine}_$todayYyyyMmDd"]
            ?: routeMemoryCache[normalizedLine].orEmpty()
    }

    /**
     * The route in memory, unless it is time to ask GTT again. The OpenStreetMap one has no stops and uncertain directions:
     * it is for when GTT does not answer. Kept like the real one, it left the line without stops all day even with GTT back.
     */
    private fun routeToUse(memKey: String, nowMillis: Long): List<RoutePattern>? {
        val route = routeMemoryCache[memKey]?.takeIf { it.isNotEmpty() } ?: return null
        if (!isFallbackRoute(route)) return route
        val age = nowMillis - (fallbackKeptAtMillis[memKey] ?: 0L)
        return route.takeIf { age in -60_000L until FALLBACK_ROUTE_RETRY_MS } // slightly negative: kept while this request was starting
    }

    /** Reads today's saved route into memory; null when there is none or it is time to ask GTT again. */
    private fun routeFromDisk(diskFile: File, normalized: String, memKey: String, nowMillis: Long): List<RoutePattern>? {
        val savedAt = diskFile.lastModified()
        if (!diskFile.exists() || nowMillis - savedAt >= ROUTE_CACHE_TTL_MS) return null
        val saved = runCatching { parseCachedPatterns(diskFile.readText()) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        if (isFallbackRoute(saved)) fallbackKeptAtMillis.putIfAbsent(memKey, savedAt)
        cacheRouteStops(saved)
        routeMemoryCache[memKey] = saved
        routeMemoryCache[normalized] = saved
        return routeToUse(memKey, nowMillis)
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
            routeToUse(memKey, nowMillis)?.let {
                val totalStops = it.sumOf { p -> p.stops.size }
                lastRouteLoadSummary = "L.$normalized via Cache RAM (${it.size} dir, $totalStops ferm)"
                return@withContext it
            }
        }

        val safeKey = normalized.replace(SAFE_ROUTE_KEY_REGEX, "_")
        val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
        if (!forceRefresh) {
            routeFromDisk(diskFile, normalized, memKey, nowMillis)?.let {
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
            var fetched = staticStore.getRoutePatternsForLine(normalized, nowMillis, activeTripIds)
            if (fetched.isNotEmpty()) routeSourceTag = "GTFS Statico"

            if (fetched.isEmpty() && !forceRefresh) {
                // GTT still silent: the OpenStreetMap route already here is as good as a new one, without asking again
                fetched = routeMemoryCache[memKey]?.takeIf { isFallbackRoute(it) }.orEmpty()
                if (fetched.isNotEmpty()) routeSourceTag = "OSM (già in memoria)"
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
                if (isFallbackRoute(fetched)) fallbackKeptAtMillis[memKey] = System.currentTimeMillis()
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

        routeToUse(memKey, nowMillis)?.let { return@withContext it }

        val safeKey = normalized.replace(SAFE_ROUTE_KEY_REGEX, "_")
        val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
        routeFromDisk(diskFile, normalized, memKey, nowMillis)?.let { return@withContext it }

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
        }.orEmpty().ifEmpty { routeMemoryCache[memKey].orEmpty() } // too slow: better the OpenStreetMap route than none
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
            val fromRam = routeToUse(memKey, nowMillis)
            if (fromRam != null) {
                result[norm] = fromRam
                continue
            }
            val safeKey = norm.replace(SAFE_ROUTE_KEY_REGEX, "_")
            val diskFile = File(cacheDirProvider(), "route_v5_${safeKey}_$todayYyyyMmDd.json")
            val fromDisk = routeFromDisk(diskFile, norm, memKey, nowMillis)
            if (fromDisk != null) {
                result[norm] = fromDisk
            } else {
                routeMemoryCache[memKey]?.let { result[norm] = it } // the OpenStreetMap route, until GTT answers below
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
                                val cachedNow = routeToUse(memKey, nowMillis)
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

    /**
     * Prepares several lines together, the favourites, so that swiping to one of them does not wait for the timetable.
     * All of them cost one reading of the saved file, as much as opening a single new line, and only once a day: then they
     * come from the disk. Without a saved timetable it does nothing: this must never go on the network.
     */
    suspend fun prepareFromSavedTimetable(lineCodes: Collection<String>, activeTripIdsByLine: Map<String, Set<String>>): Boolean =
        withContext(Dispatchers.IO) {
            if (lineCodes.isEmpty() || !staticRouteStoreProvider().hasCachedGtfsZip()) return@withContext false
            getFastRoutePatternsBatch(lineCodes, activeTripIdsByLine)
            true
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
        private const val FALLBACK_ROUTE_RETRY_MS = 5L * 60L * 1000L

        /** Drawn from OpenStreetMap because GTT did not answer: no stops, and directions 0/1 given at random. */
        fun isFallbackRoute(patterns: List<RoutePattern>): Boolean =
            patterns.isNotEmpty() && patterns.all { it.id.startsWith("osm_", ignoreCase = true) }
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
