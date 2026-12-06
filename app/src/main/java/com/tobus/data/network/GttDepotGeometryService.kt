package com.tobus.data.network

import android.util.Log
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.GttDepot
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.network.GttDepotOsmParsers.optDouble
import com.tobus.data.network.GttDepotOsmParsers.toFiniteDouble
import com.tobus.data.network.MinimalJsonParser.optArray
import com.tobus.data.network.MinimalJsonParser.optLong
import com.tobus.data.network.MinimalJsonParser.optString
import com.tobus.util.awaitResponse
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Fetches and caches real, wall-accurate OpenStreetMap polygon footprints for Turin's
 * active GTT bus & tram depots via Overpass API with OSM Nominatim GeoJSON fallback.
 *
 * Design guarantees:
 * - Zero guessed circular overlays: only verified closed OSM polygons (`polygon.size >= 4`)
 *   are emitted for map rendering and upgraded into [GttFleetAnalyzer] Point-in-Polygon geofencing.
 * - Strict negative filters reject residential buildings, non-GTT rail/logistics yards, metro stations,
 *   and tiny shelters so depot overlays NEVER spill onto residential neighborhoods.
 * - 30-day disk cache (`gtt_depots_osm_v1.json`) provides instant 0ms startup hydration after first load.
 */
internal class GttDepotGeometryService(
    private val cacheFileProvider: () -> File,
    private val httpClientProvider: () -> OkHttpClient,
    private val userAgent: String,
    private val overpassEndpoints: List<String>,
    private val nominatimSearchUrl: String? = DEFAULT_NOMINATIM_SEARCH_URL,
    private val nominatimDelayMillis: Long = NOMINATIM_REQUEST_INTERVAL_MS,
) {
    private val fetchMutex = Mutex()

    private val fastOsmHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClientProvider().newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var memoryCache: List<GttDepot> = emptyList()

    @Volatile
    private var memoryFetchedAtMillis: Long = 0L

    @Volatile
    private var memoryCacheSchemaVersion: Int = 0

    @Volatile
    private var consecutiveFailures: Int = 0

    @Volatile
    private var backoffUntilMillis: Long = 0L

    @Volatile
    internal var lastDepotLoadSummary: String = "In attesa"

    /**
     * Synchronous fast hydration from local disk cache (safe on IO thread or cold init).
     * Returns only depots with verified OSM polygons (`hasVerifiedPolygon == true`).
     */
    fun loadCachedDepotsFast(nowMillis: Long = System.currentTimeMillis()): List<GttDepot> {
        val inMem = memoryCache
        if (inMem.isNotEmpty()) return inMem
        val parsed = readCacheFromDisk(nowMillis, allowExpired = true)
        if (parsed != null && parsed.depots.isNotEmpty()) {
            memoryCache = parsed.depots
            memoryFetchedAtMillis = parsed.fetchedAtMillis
            memoryCacheSchemaVersion = parsed.schemaVersion
            GttFleetAnalyzer.updateResolvedDepots(parsed.depots)
            lastDepotLoadSummary = "Cache locale (${parsed.depots.size} poligoni)"
            return parsed.depots
        }
        return emptyList()
    }

    /**
     * Ensures real OSM depot polygons are loaded from fresh disk cache, Overpass mirrors,
     * or OSM Nominatim GeoJSON fallback. Thread-safe with mutex deduplication and backoff.
     */
    suspend fun fetchOrLoadDepots(
        forceRefresh: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<GttDepot> = withContext(Dispatchers.IO) {
        if (!forceRefresh &&
            memoryCache.isNotEmpty() &&
            memoryCacheSchemaVersion == CACHE_SCHEMA_VERSION &&
            (nowMillis - memoryFetchedAtMillis) < CACHE_TTL_MS
        ) {
            return@withContext memoryCache
        }

        fetchMutex.withLock {
            val now = System.currentTimeMillis()
            if (!forceRefresh &&
                memoryCache.isNotEmpty() &&
                memoryCacheSchemaVersion == CACHE_SCHEMA_VERSION &&
                (now - memoryFetchedAtMillis) < CACHE_TTL_MS
            ) {
                return@withLock memoryCache
            }

            if (!forceRefresh) {
                val disk = readCacheFromDisk(now, allowExpired = false)
                if (disk != null && disk.depots.isNotEmpty()) {
                    memoryCache = disk.depots
                    memoryFetchedAtMillis = disk.fetchedAtMillis
                    memoryCacheSchemaVersion = disk.schemaVersion
                    GttFleetAnalyzer.updateResolvedDepots(disk.depots)
                    lastDepotLoadSummary = "Cache locale (${disk.depots.size} poligoni)"
                    return@withLock disk.depots
                }
            }

            if (!forceRefresh && now < backoffUntilMillis) {
                return@withLock memoryCache.ifEmpty {
                    readCacheFromDisk(now, allowExpired = true)?.depots.orEmpty()
                }
            }

            val endpointErrors = mutableListOf<String>()
            var hitRateLimitOrBlock = false
            val overpassResult = queryOverpassTurinDepots(
                endpointErrors = endpointErrors,
                onRateLimited = { hitRateLimitOrBlock = true },
            )
            if (overpassResult != null && overpassResult.depots.isNotEmpty()) {
                val fetched = overpassResult.depots
                val host = extractHost(overpassResult.sourceUrl)
                consecutiveFailures = 0
                backoffUntilMillis = 0L
                memoryCache = fetched
                memoryFetchedAtMillis = now
                memoryCacheSchemaVersion = CACHE_SCHEMA_VERSION
                GttFleetAnalyzer.updateResolvedDepots(fetched)
                writeCacheToDisk(fetched, now)
                lastDepotLoadSummary = "OK via $host (${fetched.size} poligoni)"
                val msg = "Loaded ${fetched.size} verified OSM GTT depot polygons via $host: ${fetched.joinToString(", ") { it.name }}"
                Log.i(TAG, msg)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.CACHE,
                    message = "Depots OSM OK via $host (${fetched.size})",
                    detail = msg,
                    severity = DiagSeverity.OK,
                )
                return@withLock fetched
            }

            val nominatimDepots = queryNominatimTurinDepots(
                endpointErrors = endpointErrors,
                onRateLimited = { hitRateLimitOrBlock = true },
            )
            if (nominatimDepots.isNotEmpty()) {
                consecutiveFailures = 0
                backoffUntilMillis = 0L
                memoryCache = nominatimDepots
                memoryFetchedAtMillis = now
                memoryCacheSchemaVersion = CACHE_SCHEMA_VERSION
                GttFleetAnalyzer.updateResolvedDepots(nominatimDepots)
                writeCacheToDisk(nominatimDepots, now)
                lastDepotLoadSummary = "OK via Nominatim OSM (${nominatimDepots.size} poligoni)"
                val msg = "Loaded ${nominatimDepots.size} verified OSM GTT depot polygons via Nominatim fallback: ${nominatimDepots.joinToString(", ") { it.name }}"
                Log.i(TAG, msg)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.CACHE,
                    message = "Depots OSM OK via Nominatim (${nominatimDepots.size})",
                    detail = msg,
                    severity = DiagSeverity.OK,
                )
                return@withLock nominatimDepots
            }

            consecutiveFailures = (consecutiveFailures + 1).coerceAtMost(10)
            val backoffMs = computeFailureBackoffMs(consecutiveFailures, hitRateLimitOrBlock)
            backoffUntilMillis = now + backoffMs

            val errSummary = endpointErrors.joinToString(" · ").ifBlank { "nessun endpoint disponibile" }.take(180)
            lastDepotLoadSummary = "Fail: $errSummary"
            ToBusDiagnosticsLog.record(
                category = DiagCategory.CACHE,
                message = "Depots OSM non disponibili (retry ${backoffMs / 60_000L}m)",
                detail = errSummary,
                severity = DiagSeverity.WARN,
            )

            // Fallback to expired/older-schema disk cache if all OSM endpoints are temporarily unreachable
            val staleDisk = readCacheFromDisk(now, allowExpired = true)
            if (staleDisk != null && staleDisk.depots.isNotEmpty()) {
                memoryCache = staleDisk.depots
                memoryFetchedAtMillis = staleDisk.fetchedAtMillis
                memoryCacheSchemaVersion = staleDisk.schemaVersion
                GttFleetAnalyzer.updateResolvedDepots(staleDisk.depots)
                lastDepotLoadSummary = "Cache prec. (${staleDisk.depots.size}) · rete KO"
                return@withLock staleDisk.depots
            }
            memoryCache
        }
    }

    fun clearCache(): Int {
        memoryCache = emptyList()
        memoryFetchedAtMillis = 0L
        memoryCacheSchemaVersion = 0
        consecutiveFailures = 0
        backoffUntilMillis = 0L
        lastDepotLoadSummary = "Cache svuotata"
        return runCatching {
            val f = cacheFileProvider()
            if (f.exists() && f.delete()) 1 else 0
        }.getOrDefault(0)
    }

    private data class DepotFetchSuccess(
        val sourceUrl: String,
        val depots: List<GttDepot>,
    )

    private suspend fun queryOverpassTurinDepots(
        endpointErrors: MutableList<String>,
        onRateLimited: () -> Unit,
    ): DepotFetchSuccess? {
        if (overpassEndpoints.isEmpty()) return null
        val mediaType = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
        val encodedBody = "data=" + URLEncoder.encode(OVERPASS_DEPOTS_QL, "UTF-8")

        for (endpoint in overpassEndpoints) {
            val host = extractHost(endpoint)
            try {
                val req = Request.Builder()
                    .url(endpoint)
                    .post(encodedBody.toRequestBody(mediaType))
                    .header("User-Agent", "$userAgent (tobus.support@gmail.com)")
                    .header("Accept", "application/json, */*")
                    .build()

                fastOsmHttpClient.newCall(req).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 429 || resp.code == 403) {
                            onRateLimited()
                        }
                        val err = "$host HTTP ${resp.code}"
                        endpointErrors.add(err)
                        Log.d(TAG, "Overpass depot HTTP ${resp.code} on $endpoint")
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.CACHE,
                            message = "Depots Overpass HTTP ${resp.code}",
                            detail = endpoint,
                            severity = DiagSeverity.WARN,
                        )
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    val trimmed = body.trimStart()
                    if (!trimmed.startsWith("{")) {
                        val contentType = resp.header("Content-Type").orEmpty()
                        val preview = trimmed.take(48).replace('\n', ' ').replace('\r', ' ')
                        val err = "$host non-JSON (${contentType.ifBlank { preview }.take(36)})"
                        endpointErrors.add(err)
                        Log.d(TAG, "Overpass depot non-JSON on $endpoint: $preview")
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.CACHE,
                            message = "Depots Overpass risposta non-JSON ($host)",
                            detail = "ct=$contentType body=$preview",
                            severity = DiagSeverity.WARN,
                        )
                        return@use
                    }
                    val root = runCatching { MinimalJsonParser.parseObject(body) }.getOrNull()
                    if (root == null) {
                        endpointErrors.add("$host JSON invalido")
                        return@use
                    }
                    val remark = root.optString("remark", "").trim()
                    val rawCount = root.optArray("elements")?.size ?: 0
                    val parsed = GttDepotOsmParsers.parseOverpassDepotsRoot(root)
                    if (parsed.isNotEmpty()) {
                        return DepotFetchSuccess(sourceUrl = endpoint, depots = parsed)
                    }
                    val shortReason = if (remark.isNotEmpty()) {
                        "$host remark=${remark.take(36)}"
                    } else {
                        "$host raw=$rawCount/0 match"
                    }
                    endpointErrors.add(shortReason)
                    val note = buildString {
                        append("endpoint=").append(endpoint)
                        append(" rawElements=").append(rawCount)
                        if (remark.isNotEmpty()) append(" remark=").append(remark)
                    }
                    Log.d(TAG, "Overpass depot 0 parsed ($note)")
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.CACHE,
                        message = "Depots Overpass 0 matched (raw=$rawCount)",
                        detail = note,
                        severity = DiagSeverity.WARN,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message?.take(40) ?: e::class.java.simpleName
                endpointErrors.add("$host $msg")
                Log.d(TAG, "Overpass depot skip $endpoint: ${e.message}")
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.CACHE,
                    message = "Depots Overpass error ($host)",
                    detail = "$endpoint -> ${e.message}",
                    severity = DiagSeverity.WARN,
                )
            }
        }
        return null
    }

    private suspend fun queryNominatimTurinDepots(
        endpointErrors: MutableList<String>,
        onRateLimited: () -> Unit,
    ): List<GttDepot> {
        val baseUrl = nominatimSearchUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val matchedByKey = LinkedHashMap<String, GttDepot>()
        var requestCount = 0
        var rateLimitedOrBlocked = false

        for (seed in GttDepotOsmParsers.CANONICAL_SEEDS) {
            if (rateLimitedOrBlocked) break
            val seedKey = seed.displayName.lowercase()
            for (query in seed.nominatimQueries) {
                if (rateLimitedOrBlocked || matchedByKey.containsKey(seedKey)) break
                if (requestCount > 0 && nominatimDelayMillis > 0L) {
                    delay(nominatimDelayMillis)
                }
                requestCount++
                try {
                    val encodedQ = URLEncoder.encode(query, "UTF-8")
                    val url = "$baseUrl?q=$encodedQ&format=jsonv2&polygon_geojson=1&extratags=1&bounded=1&viewbox=7.550,45.160,7.780,45.000&limit=5"
                    val req = Request.Builder()
                        .url(url)
                        .get()
                        .header("User-Agent", "$userAgent (tobus.support@gmail.com)")
                        .header("Accept", "application/json")
                        .header("Accept-Language", "it")
                        .build()

                    fastOsmHttpClient.newCall(req).awaitResponse().use { resp ->
                        if (resp.code == 429 || resp.code == 403) {
                            endpointErrors.add("nominatim HTTP ${resp.code}")
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.CACHE,
                                message = "Depots Nominatim HTTP ${resp.code} (stop)",
                                detail = url,
                                severity = DiagSeverity.WARN,
                            )
                            onRateLimited()
                            rateLimitedOrBlocked = true
                            return@use
                        }
                        if (!resp.isSuccessful) {
                            endpointErrors.add("nominatim HTTP ${resp.code}")
                            return@use
                        }
                        val body = resp.body?.string().orEmpty()
                        val depots = GttDepotOsmParsers.parseNominatimDepotsJson(body, expectedSeed = seed)
                        if (depots.isNotEmpty()) {
                            matchedByKey[seedKey] = depots.first()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message?.take(36) ?: e::class.java.simpleName
                    endpointErrors.add("nominatim $msg")
                    Log.d(TAG, "Nominatim skip ($query): ${e.message}")
                    if (e.message?.contains("timeout", ignoreCase = true) == true) {
                        break
                    }
                }
            }
        }

        if (matchedByKey.isEmpty() && !endpointErrors.any { it.startsWith("nominatim") }) {
            endpointErrors.add("nominatim 0 match")
        }
        return matchedByKey.values.toList()
    }

    private data class DiskDepotCache(
        val schemaVersion: Int,
        val fetchedAtMillis: Long,
        val depots: List<GttDepot>,
    )

    private fun readCacheFromDisk(nowMillis: Long, allowExpired: Boolean): DiskDepotCache? {
        return runCatching {
            val file = cacheFileProvider()
            if (!file.exists() || file.length() <= 0L) return null
            val root = MinimalJsonParser.parseObject(file.readText(Charsets.UTF_8)) ?: return null
            val schemaVersion = root.optLong("version", 0L).toInt()
            if (schemaVersion !in MIN_COMPATIBLE_CACHE_VERSION..CACHE_SCHEMA_VERSION) return null
            val fetchedAt = root.optLong("fetchedAtMillis", 0L)
            if (fetchedAt <= 0L) return null
            val isSchemaOutdated = schemaVersion < CACHE_SCHEMA_VERSION
            if (!allowExpired && (isSchemaOutdated || (nowMillis - fetchedAt) > CACHE_TTL_MS)) return null
            val arr = root.optArray("depots") ?: return null
            val depots = ArrayList<GttDepot>(arr.size)
            for (item in arr) {
                val obj = item as? Map<*, *> ?: continue
                val name = obj.optString("name", "").trim()
                val lat = obj.optDouble("lat")
                val lon = obj.optDouble("lon")
                val radius = obj.optDouble("radiusMeters")
                val polyArr = obj.optArray("polygon") ?: continue
                if (name.isEmpty() || !lat.isFinite() || !lon.isFinite() || !radius.isFinite()) continue
                val ring = ArrayList<GeoPoint>(polyArr.size)
                for (pairAny in polyArr) {
                    val pair = pairAny as? List<*> ?: continue
                    if (pair.size < 2) continue
                    val pLat = pair[0].toFiniteDouble()
                    val pLon = pair[1].toFiniteDouble()
                    if (pLat.isFinite() && pLon.isFinite()) {
                        ring.add(GeoPoint(pLat, pLon))
                    }
                }
                if (ring.size >= 4) {
                    depots.add(
                        GttDepot(
                            name = name,
                            lat = lat,
                            lon = lon,
                            radiusMeters = radius.coerceIn(30.0, 500.0),
                            polygon = ring,
                        ),
                    )
                }
            }
            if (depots.isEmpty()) null else DiskDepotCache(schemaVersion, fetchedAt, depots)
        }.getOrNull()
    }

    private fun writeCacheToDisk(depots: List<GttDepot>, fetchedAtMillis: Long) {
        runCatching {
            val target = cacheFileProvider()
            target.parentFile?.mkdirs()
            val verified = depots.filter { it.hasVerifiedPolygon }
            val sb = StringBuilder(verified.size * 512)
            sb.append("{\"version\":").append(CACHE_SCHEMA_VERSION)
                .append(",\"fetchedAtMillis\":").append(fetchedAtMillis)
                .append(",\"depots\":[")
            verified.forEachIndexed { idx, depot ->
                if (idx > 0) sb.append(',')
                sb.append("{\"name\":\"").append(escapeJson(depot.name)).append('"')
                    .append(",\"lat\":").append(depot.lat)
                    .append(",\"lon\":").append(depot.lon)
                    .append(",\"radiusMeters\":").append(depot.radiusMeters)
                    .append(",\"polygon\":[")
                depot.polygon.forEachIndexed { pIdx, pt ->
                    if (pIdx > 0) sb.append(',')
                    sb.append('[').append(pt.lat).append(',').append(pt.lon).append(']')
                }
                sb.append("]}")
            }
            sb.append("]}")
            val payload = sb.toString()

            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to persist OSM depot cache: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "GttDepotGeometry"
        internal const val CACHE_FILE_NAME = "gtt_depots_osm_v1.json"
        internal const val DEFAULT_NOMINATIM_SEARCH_URL = "https://nominatim.openstreetmap.org/search"
        private const val MIN_COMPATIBLE_CACHE_VERSION = 2
        private const val CACHE_SCHEMA_VERSION = 3
        private const val CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val BACKOFF_STEP_1_MS = 2L * 60L * 1000L
        private const val BACKOFF_STEP_2_MS = 10L * 60L * 1000L
        private const val BACKOFF_MAX_MS = 30L * 60L * 1000L
        private const val NOMINATIM_REQUEST_INTERVAL_MS = 1_050L

        internal fun computeFailureBackoffMs(consecutiveFailures: Int, rateLimitedOrBlocked: Boolean): Long {
            if (rateLimitedOrBlocked) return BACKOFF_MAX_MS
            return when {
                consecutiveFailures <= 1 -> BACKOFF_STEP_1_MS
                consecutiveFailures == 2 -> BACKOFF_STEP_2_MS
                else -> BACKOFF_MAX_MS
            }
        }

        internal val OVERPASS_DEPOTS_QL: String
            get() = GttDepotOsmParsers.OVERPASS_DEPOTS_QL

        internal fun parseOverpassDepotsJson(jsonText: String): List<GttDepot> =
            GttDepotOsmParsers.parseOverpassDepotsJson(jsonText)

        internal fun parseNominatimDepotsJson(
            jsonText: String,
            expectedSeed: GttDepotOsmParsers.CanonicalDepotSeed? = null,
        ): List<GttDepot> = GttDepotOsmParsers.parseNominatimDepotsJson(jsonText, expectedSeed)

        private fun extractHost(url: String): String =
            url.substringAfter("://").substringBefore('/').ifBlank { url }

        private fun escapeJson(value: String): String = buildString(value.length + 4) {
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
    }
}
