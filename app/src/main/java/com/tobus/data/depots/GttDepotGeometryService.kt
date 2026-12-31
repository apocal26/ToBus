package com.tobus.data.depots

import android.util.Log
import com.tobus.core.MinimalJsonParser
import com.tobus.core.MinimalJsonParser.optArray
import com.tobus.core.MinimalJsonParser.optLong
import com.tobus.core.MinimalJsonParser.optString
import com.tobus.core.awaitResponse
import com.tobus.data.depots.GttDepotOsmParsers.optDouble
import com.tobus.data.depots.GttDepotOsmParsers.toFiniteDouble
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.GeoPoint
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
    private val bundledDepotsJsonProvider: (() -> String?)? = null,
) {
    private val fetchMutex = Mutex()

    private val fastOsmHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClientProvider().newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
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
    private var bundledCacheLoaded: Boolean = false

    @Volatile
    private var bundledDepotsCache: List<GttDepot> = emptyList()

    @Volatile
    internal var lastDepotLoadSummary: String = "In attesa"

    /**
     * Synchronous fast hydration from local disk cache (safe on IO thread or cold init).
     * Returns only depots with verified OSM polygons (`hasVerifiedPolygon == true`).
     */
    fun loadCachedDepotsFast(nowMillis: Long = System.currentTimeMillis()): List<GttDepot> {
        val inMem = memoryCache
        if (inMem.isNotEmpty()) return inMem
        val bundled = loadBundledDepots()
        val parsedDisk = readCacheFromDisk(nowMillis, allowExpired = true)
        val validDisk = parsedDisk?.takeIf { it.schemaVersion >= CACHE_SCHEMA_VERSION }
        val merged = if (validDisk != null) {
            mergeDepotsByCanonicalName(validDisk.depots, bundled)
        } else {
            mergeDepotsByCanonicalName(bundled, parsedDisk?.depots.orEmpty())
        }
        if (merged.isNotEmpty()) {
            val usedBundled = bundled.isNotEmpty() && (validDisk == null || merged.size > validDisk.depots.size)
            memoryCache = merged
            memoryFetchedAtMillis = validDisk?.fetchedAtMillis ?: nowMillis
            memoryCacheSchemaVersion = validDisk?.schemaVersion ?: CACHE_SCHEMA_VERSION
            GttFleetAnalyzer.updateResolvedDepots(merged)
            lastDepotLoadSummary = formatDepotLoadSummary(
                if (validDisk == null) "Poligoni integrati OSM" else if (usedBundled) "Cache + Integrati OSM" else "Cache locale",
                merged,
            )
            return merged
        }
        return emptyList()
    }

    /**
     * Ensures real OSM depot polygons are loaded from bundled app assets, fresh disk cache,
     * Overpass mirrors, and targeted OSM Nominatim GeoJSON gap-fill for any missing canonical
     * Turin depots. Thread-safe with mutex deduplication and backoff.
     */
    suspend fun fetchOrLoadDepots(
        forceRefresh: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<GttDepot> = withContext(Dispatchers.IO) {
        if (!forceRefresh &&
            memoryCache.isNotEmpty() &&
            memoryCacheSchemaVersion == CACHE_SCHEMA_VERSION &&
            isSatisfiedWithoutNetwork(memoryCache, memoryFetchedAtMillis, nowMillis)
        ) {
            return@withContext memoryCache
        }

        fetchMutex.withLock {
            val now = System.currentTimeMillis()
            if (!forceRefresh &&
                memoryCache.isNotEmpty() &&
                memoryCacheSchemaVersion == CACHE_SCHEMA_VERSION &&
                isSatisfiedWithoutNetwork(memoryCache, memoryFetchedAtMillis, now)
            ) {
                return@withLock memoryCache
            }

            val bundled = loadBundledDepots()
            if (!forceRefresh) {
                val disk = readCacheFromDisk(now, allowExpired = false)
                if (disk != null && disk.depots.isNotEmpty()) {
                    val merged = mergeDepotsByCanonicalName(disk.depots, bundled)
                    val usedBundled = bundled.isNotEmpty() && merged.size > disk.depots.size
                    memoryCache = merged
                    memoryFetchedAtMillis = disk.fetchedAtMillis
                    memoryCacheSchemaVersion = disk.schemaVersion
                    GttFleetAnalyzer.updateResolvedDepots(merged)
                    lastDepotLoadSummary = formatDepotLoadSummary(
                        if (usedBundled) "Cache + Integrati OSM" else "Cache locale",
                        merged,
                    )
                    return@withLock merged
                }
                if (bundled.isNotEmpty() && hasSufficientBundledDepots(bundled)) {
                    val staleDisk = readCacheFromDisk(now, allowExpired = true)
                    val staleSameSchema = staleDisk?.takeIf { it.schemaVersion >= CACHE_SCHEMA_VERSION }?.depots.orEmpty()
                    val merged = mergeDepotsByCanonicalName(bundled, staleSameSchema)
                    memoryCache = merged
                    memoryFetchedAtMillis = now
                    memoryCacheSchemaVersion = CACHE_SCHEMA_VERSION
                    GttFleetAnalyzer.updateResolvedDepots(merged)
                    lastDepotLoadSummary = formatDepotLoadSummary("Poligoni integrati OSM", merged)
                    return@withLock merged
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
                val overpassDepots = overpassResult.depots
                val host = extractHost(overpassResult.sourceUrl)
                val missingCoreSeeds = findMissingCoreDepotSeeds(overpassDepots)
                val gapFillDepots = if (missingCoreSeeds.isNotEmpty()) {
                    queryNominatimTurinDepots(
                        seeds = missingCoreSeeds,
                        endpointErrors = endpointErrors,
                        onRateLimited = { hitRateLimitOrBlock = true },
                    )
                } else {
                    emptyList()
                }
                val fetched = mergeDepotsByCanonicalName(
                    mergeDepotsByCanonicalName(overpassDepots, gapFillDepots),
                    bundled,
                )
                val sourceLabel = if (gapFillDepots.isNotEmpty()) "OK via $host+Nominatim" else "OK via $host"
                consecutiveFailures = 0
                backoffUntilMillis = 0L
                memoryCache = fetched
                memoryFetchedAtMillis = now
                memoryCacheSchemaVersion = CACHE_SCHEMA_VERSION
                GttFleetAnalyzer.updateResolvedDepots(fetched)
                writeCacheToDisk(fetched, now)
                lastDepotLoadSummary = formatDepotLoadSummary(sourceLabel, fetched)
                val msg = "Loaded ${fetched.size} verified OSM GTT depot polygons ($sourceLabel): ${fetched.joinToString(", ") { it.name }}"
                Log.i(TAG, msg)
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.CACHE,
                    message = "Depots OSM $sourceLabel (${fetched.size})",
                    detail = msg,
                    severity = DiagSeverity.OK,
                )
                return@withLock fetched
            }

            val nominatimDepots = mergeDepotsByCanonicalName(
                queryNominatimTurinDepots(
                    seeds = GttDepotOsmParsers.CANONICAL_SEEDS,
                    endpointErrors = endpointErrors,
                    onRateLimited = { hitRateLimitOrBlock = true },
                ),
                bundled,
            )
            if (nominatimDepots.isNotEmpty()) {
                consecutiveFailures = 0
                backoffUntilMillis = 0L
                memoryCache = nominatimDepots
                memoryFetchedAtMillis = now
                memoryCacheSchemaVersion = CACHE_SCHEMA_VERSION
                GttFleetAnalyzer.updateResolvedDepots(nominatimDepots)
                writeCacheToDisk(nominatimDepots, now)
                lastDepotLoadSummary = formatDepotLoadSummary("OK via Nominatim OSM", nominatimDepots)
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

            // Fallback to expired/older-schema disk cache + bundled asset if all OSM endpoints are temporarily unreachable
            val staleDisk = readCacheFromDisk(now, allowExpired = true)
            val validStaleDisk = staleDisk?.takeIf { it.schemaVersion >= CACHE_SCHEMA_VERSION }
            val fallbackMerged = if (validStaleDisk != null) {
                mergeDepotsByCanonicalName(validStaleDisk.depots, bundled)
            } else {
                mergeDepotsByCanonicalName(bundled, emptyList())
            }
            if (fallbackMerged.isNotEmpty()) {
                memoryCache = fallbackMerged
                memoryFetchedAtMillis = validStaleDisk?.fetchedAtMillis ?: now
                memoryCacheSchemaVersion = validStaleDisk?.schemaVersion ?: CACHE_SCHEMA_VERSION
                GttFleetAnalyzer.updateResolvedDepots(fallbackMerged)
                lastDepotLoadSummary = if (validStaleDisk != null) {
                    "Cache prec. (${fallbackMerged.size}) · rete KO"
                } else {
                    formatDepotLoadSummary("Poligoni integrati OSM", fallbackMerged)
                }
                return@withLock fallbackMerged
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
        seeds: List<GttDepotOsmParsers.CanonicalDepotSeed>,
        endpointErrors: MutableList<String>,
        onRateLimited: () -> Unit,
    ): List<GttDepot> {
        val baseUrl = nominatimSearchUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val matchedByKey = LinkedHashMap<String, GttDepot>()
        var requestCount = 0
        var rateLimitedOrBlocked = false

        val reverseUrl = deriveNominatimReverseUrl(baseUrl)

        for (seed in seeds) {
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

            // If text search didn't match this depot (e.g. unnamed industrial yard or ambiguous Italian city name like "Novara"),
            // query Nominatim /reverse at the verified yard coordinate to fetch its exact enclosing OSM polygon.
            if (!rateLimitedOrBlocked && !matchedByKey.containsKey(seedKey) && reverseUrl != null) {
                if (requestCount > 0 && nominatimDelayMillis > 0L) {
                    delay(nominatimDelayMillis)
                }
                requestCount++
                try {
                    val latStr = String.format(java.util.Locale.US, "%.5f", seed.lat)
                    val lonStr = String.format(java.util.Locale.US, "%.5f", seed.lon)
                    val url = "$reverseUrl?lat=$latStr&lon=$lonStr&format=jsonv2&polygon_geojson=1&extratags=1&zoom=18"
                    val req = Request.Builder()
                        .url(url)
                        .get()
                        .header("User-Agent", "$userAgent (tobus.support@gmail.com)")
                        .header("Accept", "application/json")
                        .header("Accept-Language", "it")
                        .build()

                    fastOsmHttpClient.newCall(req).awaitResponse().use { resp ->
                        if (resp.code == 429 || resp.code == 403) {
                            endpointErrors.add("nominatim-rev HTTP ${resp.code}")
                            onRateLimited()
                            rateLimitedOrBlocked = true
                            return@use
                        }
                        if (!resp.isSuccessful) {
                            return@use
                        }
                        val body = resp.body?.string().orEmpty()
                        val reverseDepot = GttDepotOsmParsers.parseNominatimReverseDepotJson(body, expectedSeed = seed)
                        if (reverseDepot != null) {
                            matchedByKey[seedKey] = reverseDepot
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "Nominatim reverse skip (${seed.displayName}): ${e.message}")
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

    private fun loadBundledDepots(): List<GttDepot> {
        if (bundledCacheLoaded) return bundledDepotsCache
        val provider = bundledDepotsJsonProvider ?: run {
            bundledCacheLoaded = true
            return emptyList()
        }
        val raw = runCatching { provider() }.getOrNull()
        val parsed = if (!raw.isNullOrBlank()) {
            parseDepotCacheJson(raw, nowMillis = 0L, allowExpired = true)?.depots.orEmpty()
        } else {
            emptyList()
        }
        bundledDepotsCache = parsed
        bundledCacheLoaded = true
        return parsed
    }

    private fun isSatisfiedWithoutNetwork(
        depots: List<GttDepot>,
        fetchedAtMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (isCacheFresh(depots, fetchedAtMillis, nowMillis)) return true
        val bundled = loadBundledDepots()
        return bundled.isNotEmpty() && hasSufficientBundledDepots(bundled)
    }

    private fun readCacheFromDisk(nowMillis: Long, allowExpired: Boolean): DiskDepotCache? {
        return runCatching {
            val file = cacheFileProvider()
            if (!file.exists() || file.length() <= 0L) return null
            parseDepotCacheJson(file.readText(Charsets.UTF_8), nowMillis, allowExpired)
        }.getOrNull()
    }

    private fun parseDepotCacheJson(
        rawJson: String,
        nowMillis: Long,
        allowExpired: Boolean,
    ): DiskDepotCache? {
        return runCatching {
            val root = MinimalJsonParser.parseObject(rawJson) ?: return null
            val schemaVersion = root.optLong("version", 0L).toInt()
            if (schemaVersion !in MIN_COMPATIBLE_CACHE_VERSION..CACHE_SCHEMA_VERSION) return null
            val fetchedAt = root.optLong("fetchedAtMillis", 0L)
            if (fetchedAt <= 0L) return null
            val isSchemaOutdated = schemaVersion < CACHE_SCHEMA_VERSION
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
            if (depots.isEmpty()) return null
            if (!allowExpired && (isSchemaOutdated || !isCacheFresh(depots, fetchedAt, nowMillis))) return null
            DiskDepotCache(schemaVersion, fetchedAt, depots)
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
        internal const val BUNDLED_ASSET_FILE_NAME = "gtt_depots_osm_bundled.json"
        internal const val DEFAULT_NOMINATIM_SEARCH_URL = "https://nominatim.openstreetmap.org/search"
        private const val MIN_COMPATIBLE_CACHE_VERSION = 2
        private const val CACHE_SCHEMA_VERSION = 5
        private const val MIN_BUNDLED_SUFFICIENT_CORE_DEPOTS = 7
        private const val CACHE_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val PARTIAL_CACHE_TTL_MS = 6L * 60L * 60L * 1000L
        private const val BACKOFF_STEP_1_MS = 2L * 60L * 1000L
        private const val BACKOFF_STEP_2_MS = 10L * 60L * 1000L
        private const val BACKOFF_MAX_MS = 30L * 60L * 1000L
        private const val NOMINATIM_REQUEST_INTERVAL_MS = 1_050L

        internal fun hasSufficientBundledDepots(depots: List<GttDepot>): Boolean {
            val coreNames = GttFleetAnalyzer.DEFAULT_TURIN_DEPOTS.map { it.name.trim().lowercase() }.toSet()
            val matchedCore = depots.count {
                it.hasVerifiedPolygon && it.name.trim().lowercase() in coreNames
            }
            return matchedCore >= MIN_BUNDLED_SUFFICIENT_CORE_DEPOTS
        }

        internal fun findMissingCoreDepotSeeds(
            loadedDepots: List<GttDepot>,
        ): List<GttDepotOsmParsers.CanonicalDepotSeed> {
            val loadedKeys = loadedDepots.map { it.name.trim().lowercase() }.toSet()
            val coreNames = GttFleetAnalyzer.DEFAULT_TURIN_DEPOTS.map { it.name.trim().lowercase() }.toSet()
            return GttDepotOsmParsers.CANONICAL_SEEDS.filter { seed ->
                val key = seed.displayName.trim().lowercase()
                key in coreNames && key !in loadedKeys
            }
        }

        internal fun mergeDepotsByCanonicalName(
            primary: List<GttDepot>,
            supplemental: List<GttDepot>,
        ): List<GttDepot> {
            if (supplemental.isEmpty()) return primary
            val merged = LinkedHashMap<String, GttDepot>(primary.size + supplemental.size)
            for (depot in primary) {
                merged[depot.name.trim().lowercase()] = depot
            }
            for (depot in supplemental) {
                val key = depot.name.trim().lowercase()
                if (!merged.containsKey(key)) {
                    merged[key] = depot
                }
            }
            return merged.values.toList()
        }

        private fun isCacheFresh(
            depots: List<GttDepot>,
            fetchedAtMillis: Long,
            nowMillis: Long,
        ): Boolean {
            val ageMs = nowMillis - fetchedAtMillis
            if (ageMs < 0L) return false
            val ttl = if (findMissingCoreDepotSeeds(depots).isEmpty()) {
                CACHE_TTL_MS
            } else {
                PARTIAL_CACHE_TTL_MS
            }
            return ageMs < ttl
        }

        internal fun formatDepotLoadSummary(prefix: String, depots: List<GttDepot>): String {
            val missing = findMissingCoreDepotSeeds(depots)
            return if (missing.isEmpty()) {
                "$prefix (${depots.size} poligoni)"
            } else {
                val missingShort = missing.joinToString(", ") {
                    it.displayName.removePrefix("Deposito ").trim()
                }
                "$prefix (${depots.size} poligoni · mancanti: $missingShort)"
            }
        }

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

        private fun deriveNominatimReverseUrl(searchUrl: String): String? {
            val trimmed = searchUrl.trim().trimEnd('/')
            return when {
                trimmed.endsWith("/search") -> trimmed.removeSuffix("/search") + "/reverse"
                else -> null
            }
        }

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
