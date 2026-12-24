package com.tobus.map

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.util.Log
import android.util.LruCache
import com.tobus.BuildConfig
import com.tobus.data.model.MapStyle
import com.tobus.util.awaitResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 100% keyless, high-speed map tile manager:
 * - Interactive Map: Pure lossless OpenStreetMap PNG tiles (+ OSM-FR fallback) with GPU ColorMatrix styling
 * - Home Widgets: Ultra-clean keyless Esri Dark/Light Gray Canvas (ZERO giant district labels!)
 *   with automatic fallback to muted OSM tiles
 * - Strict RAM-only main-thread lookup (`getMemoryCachedTile`) so UI scrolling never blocks on disk I/O
 * - In-flight request deduplication so rapid pan/zoom never fires duplicate HTTP calls
 */
class MapTileManager private constructor(context: Context) {

    private val appContext = context.applicationContext

    private val tileCacheDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val dir = File(appContext.cacheDir, "map_tiles_v6").apply { mkdirs() }
        runCatching {
            listOf("map_tiles", "map_tiles_v3", "map_tiles_v4", "map_tiles_v5").forEach { legacy ->
                val legacyDir = File(appContext.cacheDir, legacy)
                if (legacyDir.exists()) legacyDir.deleteRecursively()
            }
        }
        dir
    }

    private val httpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val dispatcher = Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 20
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val maxCacheSizeKb: Int = computeAdaptiveCacheSizeKb(appContext)

    private val memoryCache: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(maxCacheSizeKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    private val inFlightRequests = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()
    private val tileWriteCount = AtomicInteger(0)

    fun clearMemoryCache() {
        memoryCache.evictAll()
    }

    @Suppress("DEPRECATION")
    fun onTrimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                memoryCache.evictAll()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                memoryCache.trimToSize((maxCacheSizeKb / 2).coerceAtLeast(4 * 1024))
            }
        }
    }

    /**
     * Strictly RAM-only lookup safe to call on the Main Thread during Compose layout/draw.
     */
    fun getMemoryCachedTile(z: Int, x: Int, y: Int): Bitmap? {
        val maxTile = 1 shl z
        if (z < 0 || z > 19 || y < 0 || y >= maxTile) return null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        return memoryCache.get(tileKey("osm", z, wrappedX, y))?.takeIf { !it.isRecycled }
    }

    suspend fun loadTile(z: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val maxTile = 1 shl z
        if (z < 0 || z > 19 || y < 0 || y >= maxTile) return@withContext null
        val wrappedX = ((x % maxTile) + maxTile) % maxTile
        val key = tileKey("osm", z, wrappedX, y)
        loadWithDeduplication(key) { buildCrispOsmUrls(z, wrappedX, y) }
    }

    /**
     * Loads minimalist, label-free architectural map tiles for Home Screen Widgets so
     * routes and buses stand out cleanly without giant neighborhood names cluttering the card.
     * Returns Pair(bitmap, needsStyleColorFilter).
     */
    suspend fun loadCleanWidgetTile(z: Int, x: Int, y: Int, style: MapStyle): Pair<Bitmap?, Boolean> =
        withContext(Dispatchers.IO) {
            val maxTile = 1 shl z
            if (z < 0 || z > 19 || y < 0 || y >= maxTile) return@withContext (null to false)
            val wrappedX = ((x % maxTile) + maxTile) % maxTile

            if (style == MapStyle.VOYAGER) {
                val bmp = loadTile(z, wrappedX, y)
                return@withContext (bmp to false)
            }

            if (style == MapStyle.SATELLITE) {
                val key = tileKey("esrisat", z, wrappedX, y)
                val satBmp = loadWithDeduplication(key) {
                    buildSatelliteUrls(z, wrappedX, y)
                }
                if (satBmp != null) {
                    return@withContext (satBmp to false)
                }
            }

            val prefix = if (style.isDark) "wdark" else "wlight"
            val key = tileKey(prefix, z, wrappedX, y)
            val cleanBmp = loadWithDeduplication(key) {
                buildCleanWidgetUrls(z, wrappedX, y, isDark = style.isDark)
            }
            if (cleanBmp != null) {
                // Esri Dark/Light Gray Base is already natively styled and label-free!
                return@withContext (cleanBmp to false)
            }

            // Fallback to OSM tiles with ColorMatrix styling if Dark Gray is temporarily unreachable
            val fallbackOsm = loadTile(z, wrappedX, y)
            fallbackOsm to true
        }

    /**
     * Cache-only (RAM + disk, zero network) lookup for a widget tile.
     * Used by [TransitMapBitmapRenderer] to draw a cached parent-zoom quadrant if an edge tile
     * ever times out on slow mobile data, preventing bare vertical strips at widget borders.
     */
    suspend fun getCachedWidgetTile(z: Int, x: Int, y: Int, style: MapStyle): Pair<Bitmap, Boolean>? =
        withContext(Dispatchers.IO) {
            val maxTile = 1 shl z
            if (z < 0 || z > 19 || y < 0 || y >= maxTile) return@withContext null
            val wrappedX = ((x % maxTile) + maxTile) % maxTile

            val primaryCandidates: List<Pair<String, Boolean>> = when (style) {
                MapStyle.VOYAGER -> listOf(tileKey("osm", z, wrappedX, y) to false)
                MapStyle.SATELLITE -> listOf(
                    tileKey("esrisat", z, wrappedX, y) to false,
                    tileKey("wdark", z, wrappedX, y) to false,
                    tileKey("osm", z, wrappedX, y) to true,
                )
                MapStyle.DARK -> listOf(
                    tileKey("wdark", z, wrappedX, y) to false,
                    tileKey("osm", z, wrappedX, y) to true,
                )
                MapStyle.POSITRON -> listOf(
                    tileKey("wlight", z, wrappedX, y) to false,
                    tileKey("osm", z, wrappedX, y) to true,
                )
            }
            for ((key, needsFilter) in primaryCandidates) {
                readCachedTile(key)?.let { return@withContext (it to needsFilter) }
            }
            null
        }

    private fun readCachedTile(key: String): Bitmap? {
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
        val diskFile = tileFile(key)
        if (!diskFile.exists()) return null
        val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
        if (decoded != null) {
            memoryCache.put(key, decoded)
            return decoded
        }
        runCatching { diskFile.delete() }
        return null
    }

    private suspend fun loadWithDeduplication(
        key: String,
        urlProvider: () -> List<String>,
    ): Bitmap? {
        memoryCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        // Check disk cache off main thread
        val diskFile = tileFile(key)
        if (diskFile.exists()) {
            val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (decoded != null) {
                memoryCache.put(key, decoded)
                return decoded
            } else {
                runCatching { diskFile.delete() }
            }
        }

        // Deduplicate concurrent fetches for the same tile
        val existingDeferred = inFlightRequests[key]
        if (existingDeferred != null) {
            return existingDeferred.await()
        }

        val deferred = CompletableDeferred<Bitmap?>()
        val prev = inFlightRequests.putIfAbsent(key, deferred)
        if (prev != null) {
            return prev.await()
        }

        return try {
            var result: Bitmap? = null
            for (url in urlProvider()) {
                try {
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "image/png,image/*;q=0.9,*/*;q=0.8")
                        .build()

                    httpClient.newCall(request).awaitResponse().use { response ->
                        if (!response.isSuccessful) continue
                        val bytes = response.body?.bytes() ?: continue
                        if (bytes.size < 100) continue
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                        memoryCache.put(key, bitmap)
                        saveToDisk(key, bytes)
                        result = bitmap
                        break
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.d(TAG, "Tile skip $url: ${e.message}")
                }
            }
            deferred.complete(result)
            result
        } catch (ce: CancellationException) {
            deferred.complete(null)
            throw ce
        } catch (t: Throwable) {
            deferred.complete(null)
            null
        } finally {
            inFlightRequests.remove(key, deferred)
        }
    }

    private fun buildCrispOsmUrls(z: Int, x: Int, y: Int): List<String> {
        val sub = OSM_FR_SUBDOMAINS[(x + y) % OSM_FR_SUBDOMAINS.size]
        return listOf(
            "https://tile.openstreetmap.org/$z/$x/$y.png",
            "https://$sub.tile.openstreetmap.fr/osmfr/$z/$x/$y.png",
        )
    }

    private fun buildSatelliteUrls(z: Int, x: Int, y: Int): List<String> {
        return listOf(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
            "https://services.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
        )
    }

    private fun buildCleanWidgetUrls(z: Int, x: Int, y: Int, isDark: Boolean): List<String> {
        return if (isDark) {
            listOf(
                // Minimalist dark architectural canvas with ZERO text/district labels
                "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$z/$y/$x",
                "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$z/$y/$x",
            )
        } else {
            listOf(
                // Minimalist light architectural canvas with ZERO text/district labels
                "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/$z/$y/$x",
                "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/$z/$y/$x",
            )
        }
    }

    private fun tileKey(prefix: String, z: Int, x: Int, y: Int): String = "${prefix}_${z}_${x}_${y}"

    private fun tileFile(key: String): File = File(tileCacheDir, "$key.tile")

    private fun saveToDisk(key: String, bytes: ByteArray) {
        val file = tileFile(key)
        val tmpFile = File(tileCacheDir, "$key.tile.tmp")
        runCatching {
            FileOutputStream(tmpFile).use { it.write(bytes) }
            if (file.exists()) {
                file.delete()
            }
            if (!tmpFile.renameTo(file)) {
                tmpFile.delete()
                return
            }
            if (tileWriteCount.incrementAndGet() % DISK_TRIM_WRITE_INTERVAL == 0) {
                trimDiskCacheIfNeeded()
            }
        }.onFailure {
            runCatching { tmpFile.delete() }
        }
    }

    private fun trimDiskCacheIfNeeded() {
        val files = tileCacheDir.listFiles() ?: return
        if (files.size <= MAX_DISK_TILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - (MAX_DISK_TILES * 3 / 4))
            .forEach { it.delete() }
    }

    companion object {
        private const val TAG = "MapTileManager"
        private val REPO_URL = "https://github.com/${BuildConfig.GITHUB_REPO}"
        // The OpenStreetMap tile policy wants native apps identified by User-Agent only, without a Referer.
        private val USER_AGENT = "ToBusAndroid/${BuildConfig.VERSION_NAME} ($REPO_URL; transit widget)"
        private val OSM_FR_SUBDOMAINS = arrayOf("a", "b", "c")
        private const val MAX_DISK_TILES = 600
        private const val DISK_TRIM_WRITE_INTERVAL = 25

        @Volatile
        private var instance: MapTileManager? = null

        fun getInstance(context: Context): MapTileManager {
            return instance ?: synchronized(this) {
                instance ?: MapTileManager(context).also { instance = it }
            }
        }

        fun onTrimMemoryIfInitialized(level: Int) {
            instance?.onTrimMemory(level)
        }

        fun clearMemoryCacheIfInitialized() {
            instance?.clearMemoryCache()
        }

        private fun computeAdaptiveCacheSizeKb(context: Context): Int {
            val maxHeapKb = (Runtime.getRuntime().maxMemory() / 1024L)
                .coerceAtLeast(32L * 1024L)
                .coerceAtMost(Int.MAX_VALUE.toLong())
                .toInt()
            val activityManager = runCatching {
                context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            }.getOrNull()
            return if (activityManager?.isLowRamDevice == true) {
                minOf(12 * 1024, (maxHeapKb / 10).coerceAtLeast(6 * 1024))
            } else {
                (maxHeapKb / 8).coerceIn(12 * 1024, 32 * 1024)
            }
        }

        fun colorMatrixForStyle(style: MapStyle): FloatArray? {
            return when (style) {
                MapStyle.DARK,
                MapStyle.SATELLITE -> {
                    val invert = ColorMatrix(
                        floatArrayOf(
                            -1f, 0f, 0f, 0f, 255f,
                            0f, -1f, 0f, 0f, 255f,
                            0f, 0f, -1f, 0f, 255f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    val hue180 = ColorMatrix(
                        floatArrayOf(
                            -0.574f, 1.430f, 0.144f, 0f, 0f,
                            0.426f, 0.430f, 0.144f, 0f, 0f,
                            0.426f, 1.430f, -0.856f, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    // Deep slate-obsidian background with crisp, legible street names and muted emerald parks
                    val grade = ColorMatrix(
                        floatArrayOf(
                            0.86f, 0.03f, 0.04f, 0f, 4f,
                            0.03f, 0.88f, 0.06f, 0f, 8f,
                            0.03f, 0.05f, 0.94f, 0f, 15f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    val combined = ColorMatrix()
                    combined.postConcat(invert)
                    combined.postConcat(hue180)
                    combined.postConcat(grade)
                    combined.array
                }
                MapStyle.POSITRON -> {
                    val desat = ColorMatrix().apply { setSaturation(0.32f) }
                    val brighten = ColorMatrix(
                        floatArrayOf(
                            1.04f, 0f, 0f, 0f, 6f,
                            0f, 1.04f, 0f, 0f, 6f,
                            0f, 0f, 1.05f, 0f, 8f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    desat.postConcat(brighten)
                    desat.array
                }
                MapStyle.VOYAGER -> null
            }
        }
    }
}
