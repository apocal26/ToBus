package com.tobus.data.timetable

import android.content.Context
import android.util.Log
import com.tobus.core.awaitResponse
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.TerminusDepartureInfo
import com.tobus.data.model.transit.TransitStop
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.remote.SourceSwitch
import com.tobus.data.remote.TOBUS_USER_AGENT
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Official GTT Static GTFS route geometry store.
 *
 * Downloads the official GTT static GTFS archive (`gtt_gtfs.zip`) once and caches it locally
 * (refreshed every 7 days with ETag/Last-Modified validation). Delegates heavy CSV/ZIP extraction to
 * [GtfsStaticRouteExtractor] and [GtfsStaticScheduleAndSearch].
 */
class GttStaticRouteStore(context: Context, httpClientOverride: OkHttpClient? = null) {

    private val appContext = context.applicationContext
    private val gtfsDir: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(appContext.filesDir, "gtt_gtfs").apply { mkdirs() }
    }
    private val gtfsZipFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(gtfsDir, "gtt_gtfs.zip").also { saved ->
            // Saved by a version that still accepted them: download it again rather than show ghost runs for a week
            if (saved.exists() && hasProvisionalCalendar(saved)) {
                Log.i(TAG, "GTFS salvato con calendario provvisorio: rimosso")
                saved.delete()
            }
        }
    }
    private val gtfsMetaFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(gtfsDir, "gtt_gtfs.meta")
    }

    /** ETag of the last BusOne copy refused by [hasProvisionalCalendar]: 29 MB not to be downloaded again at every request. */
    private val refusedCopyEtagFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(gtfsDir, "refused_copy.etag")
    }
    private val stopIndexCacheFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(gtfsDir, "stop_search_index_v1.tsv")
    }
    private val lineCatalogCacheFile: File by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        File(gtfsDir, "static_lines_v1.tsv")
    }
    private val downloadMutex = Mutex()
    private val stopIndexMutex = Mutex()
    private val lineCatalogMutex = Mutex()
    @Volatile
    private var cachedStopSearchIndex: List<StopSearchEntry>? = null
    @Volatile
    private var cachedStopIndexZipStamp: String = ""
    @Volatile
    private var cachedLineCatalog: List<LineSummary>? = null
    @Volatile
    private var cachedLineCatalogZipStamp: String = ""

    private class CachedTerminusSchedule(
        val index: GtfsStaticScheduleAndSearch.LineTerminusScheduleIndex?,
    )

    private val terminusScheduleCacheLock = Any()
    private val terminusScheduleCache = object : LinkedHashMap<String, CachedTerminusSchedule>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedTerminusSchedule>?): Boolean {
            return size > 8
        }
    }
    private val inFlightTerminusSchedules =
        ConcurrentHashMap<String, CompletableDeferred<GtfsStaticScheduleAndSearch.LineTerminusScheduleIndex?>>()

    private val stopLineTimetableCacheLock = Any()
    private val stopLineTimetableCache = object : LinkedHashMap<String, StopLineDayTimetable>(28, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StopLineDayTimetable>?): Boolean {
            return size > 24
        }
    }
    private val inFlightStopTimetables =
        ConcurrentHashMap<String, CompletableDeferred<StopLineDayTimetable>>()

    // The card of a stop with no runs asks again at every refresh: the file is read once a day per stop
    private val stopDayCacheLock = Any()
    private val stopDayCache = object : LinkedHashMap<String, GtfsStaticScheduleAndSearch.StopDaySchedule>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GtfsStaticScheduleAndSearch.StopDaySchedule>?): Boolean {
            return size > 6
        }
    }

    private val tripDirectionsCacheLock = Any()
    private val tripDirectionsCache = object : LinkedHashMap<String, Map<String, Int>>(20, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, Int>>?): Boolean {
            return size > 16
        }
    }
    private val inFlightTripDirections =
        ConcurrentHashMap<String, CompletableDeferred<Map<String, Int>>>()

    private val downloadClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        httpClientOverride ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(SourceSwitch)
            .build()
    }

    fun hasCachedGtfsZip(): Boolean {
        return gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES
    }

    fun getCacheDiagnosticSummary(): String {
        val zipExists = gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES
        val zipInfo = if (zipExists) {
            val mb = gtfsZipFile.length().toDouble() / (1024.0 * 1024.0)
            val ageHours = ((System.currentTimeMillis() - gtfsZipFile.lastModified()).coerceAtLeast(0L)) / 3_600_000L
            String.format(java.util.Locale.ITALY, "GTFS %.1fMB (%dh fa)", mb, ageHours)
        } else {
            "GTFS non scaricato"
        }
        val linesCount = cachedLineCatalog?.size ?: 0
        val stopsCount = cachedStopSearchIndex?.size ?: 0
        return "$zipInfo · lineeRAM=$linesCount · fermateRAM=$stopsCount"
    }

    suspend fun prefetchGtfsZip() = withContext(Dispatchers.IO) {
        ensureGtfsZipReady()
    }

    suspend fun getRoutePatternsForLine(
        lineCode: String,
        nowMillis: Long = System.currentTimeMillis(),
        activeTripIds: Set<String> = emptySet(),
    ): List<RoutePattern> = withContext(Dispatchers.IO) {
        val target = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (target.isEmpty()) return@withContext emptyList()

        val zipFile = ensureGtfsZipReady() ?: return@withContext emptyList()
        try {
            extractPatternsFromZip(zipFile, target, nowMillis, activeTripIds)
        } catch (e: ZipException) {
            Log.w(TAG, "GTFS zip corrotto per linea $target: ${e.message}")
            runCatching { zipFile.delete() }
            emptyList()
        } catch (e: Exception) {
            Log.w(TAG, "Errore lettura GTFS zip per linea $target: ${e.message}")
            emptyList()
        }
    }

    /** See [GtfsStaticRouteExtractor.extractLineStopsByDirection]. Empty without a saved timetable: never downloads it. */
    suspend fun getLineStopsByDirection(lineCode: String): Map<Int, List<TransitStop>> = withContext(Dispatchers.IO) {
        if (!hasCachedGtfsZip()) return@withContext emptyMap()
        try {
            GtfsStaticRouteExtractor.extractLineStopsByDirection(gtfsZipFile, lineCode)
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Fermate linea $lineCode non lette dal GTFS: ${e.message}")
            emptyMap()
        }
    }

    /**
     * Extracts route patterns for multiple lines in a SINGLE pass over the cached GTFS zip
     * (`routes.txt`, `trips.txt`, `stop_times.txt`, `stops.txt`, `shapes.txt` each read once),
     * preventing parallel ZIP I/O contention when opening multi-line stops.
     */
    suspend fun getRoutePatternsBatchForLines(
        lineCodes: Collection<String>,
        nowMillis: Long = System.currentTimeMillis(),
        activeTripIdsByLine: Map<String, Set<String>> = emptyMap(),
    ): Map<String, List<RoutePattern>> = withContext(Dispatchers.IO) {
        val targets = lineCodes
            .map { GtfsStaticCsvAndCalendar.normalizeLineKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()
        if (targets.isEmpty()) return@withContext emptyMap()

        val zipFile = if (hasCachedGtfsZip()) {
            gtfsZipFile
        } else {
            ensureGtfsZipReady() ?: return@withContext emptyMap()
        }
        try {
            extractPatternsBatchFromZip(zipFile, targets, nowMillis, activeTripIdsByLine)
        } catch (e: ZipException) {
            Log.w(TAG, "GTFS zip corrotto (batch ${targets.size} linee): ${e.message}")
            runCatching { zipFile.delete() }
            emptyMap()
        } catch (e: Exception) {
            Log.w(TAG, "Errore lettura GTFS zip batch (${targets.size} linee): ${e.message}")
            emptyMap()
        }
    }

    /**
     * Zero-I/O RAM lookup for cached GTFS `tripId -> directionId` mappings for [lineCode].
     * Returns `null` if not yet warmed in RAM.
     */
    fun getTripDirectionsFastIfInRam(lineCode: String): Map<String, Int>? {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return null
        val key = "${gtfsZipFile.lastModified()}_${gtfsZipFile.length()}|$normLine"
        return synchronized(tripDirectionsCacheLock) { tripDirectionsCache[key] }
    }

    /**
     * Returns explicit GTFS `tripId -> directionId` (`0` or `1`) mappings for [lineCode] from the
     * locally cached GTFS zip, cached in an LRU RAM map. Never triggers a network download.
     */
    suspend fun getTripDirectionsForLineIfZipReady(lineCode: String): Map<String, Int> {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return emptyMap()
        val key = "${gtfsZipFile.lastModified()}_${gtfsZipFile.length()}|$normLine"
        synchronized(tripDirectionsCacheLock) {
            tripDirectionsCache[key]?.let { return it }
        }

        val ownDeferred = CompletableDeferred<Map<String, Int>>()
        val existing = inFlightTripDirections.putIfAbsent(key, ownDeferred)
        if (existing != null) {
            return existing.await()
        }

        return try {
            val extracted = withContext(Dispatchers.IO) {
                runCatching {
                    GtfsStaticRouteExtractor.extractTripDirectionsFromZip(gtfsZipFile, normLine)
                }.getOrElse { e ->
                    Log.d(TAG, "Trip direction lookup skipped per linea $normLine: ${e.message}")
                    emptyMap()
                }
            }
            synchronized(tripDirectionsCacheLock) {
                tripDirectionsCache[key] = extracted
            }
            ownDeferred.complete(extracted)
            extracted
        } catch (e: Throwable) {
            ownDeferred.complete(emptyMap())
            if (e is kotlinx.coroutines.CancellationException) throw e
            emptyMap()
        } finally {
            inFlightTripDirections.remove(key, ownDeferred)
        }
    }

    suspend fun getScheduledArrivalsForStop(
        stop: TransitStop,
        preferredLine: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopArrival> = withContext(Dispatchers.IO) {
        val zipFile = if (gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES) {
            gtfsZipFile
        } else {
            ensureGtfsZipReady() ?: return@withContext emptyList()
        }
        try {
            val key = "${zipFile.lastModified()}_${zipFile.length()}|${GtfsStaticScheduleAndSearch.stopDayKey(nowMillis)}|${stop.stopId.trim()}"
            val schedule = synchronized(stopDayCacheLock) { stopDayCache[key] }
                ?: GtfsStaticScheduleAndSearch.extractStopDaySchedule(zipFile, stop.stopId, nowMillis)
                    .also { synchronized(stopDayCacheLock) { stopDayCache[key] = it } }
            GtfsStaticScheduleAndSearch.upcomingArrivals(schedule, preferredLine, nowMillis)
        } catch (e: Exception) {
            Log.d(TAG, "Orari statici non disponibili per fermata ${stop.stopId}: ${e.message}")
            emptyList()
        }
    }

    private fun isWithinTurinOvernightWindow(nowMillis: Long): Boolean {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Rome")).apply {
            timeInMillis = nowMillis
        }
        return cal.get(java.util.Calendar.HOUR_OF_DAY) < 4
    }

    private fun buildStopTimetableCacheKey(
        stop: TransitStop,
        normLine: String,
        dayOffset: Int,
        nowMillis: Long,
    ): String {
        val zipStamp = "${gtfsZipFile.lastModified()}_${gtfsZipFile.length()}"
        val yyyymmdd = GtfsStaticStopTimetableExtractor.resolveTargetDateYyyymmdd(dayOffset, nowMillis)
        val overnightPhase = if (dayOffset == 0 && isWithinTurinOvernightWindow(nowMillis)) "ov1" else "ov0"
        val stopKey = stop.stopId.trim().ifBlank { stop.stopCode.trim() }
        return "$zipStamp|$yyyymmdd|$overnightPhase|$stopKey|$normLine"
    }

    fun getStopLineDayTimetableFastIfInRam(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): StopLineDayTimetable? {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return null
        val key = buildStopTimetableCacheKey(stop, normLine, dayOffset, nowMillis)
        return synchronized(stopLineTimetableCacheLock) { stopLineTimetableCache[key] }
    }

    suspend fun getStopLineDayTimetable(
        stop: TransitStop,
        lineCode: String,
        dayOffset: Int,
        nowMillis: Long = System.currentTimeMillis(),
    ): StopLineDayTimetable = withContext(Dispatchers.IO) {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        val clampedOffset = dayOffset.coerceIn(0, 7)
        val zipFile = ensureGtfsZipReady()
        if (zipFile == null || normLine.isEmpty()) {
            val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
            val cal = java.util.Calendar.getInstance(romeTz).apply {
                timeInMillis = nowMillis
                add(java.util.Calendar.DAY_OF_YEAR, clampedOffset)
            }
            val yyyymmdd = cal.get(java.util.Calendar.YEAR) * 10_000 +
                (cal.get(java.util.Calendar.MONTH) + 1) * 100 +
                cal.get(java.util.Calendar.DAY_OF_MONTH)
            return@withContext StopLineDayTimetable(
                stopId = stop.stopId,
                lineCode = lineCode.trim().uppercase(),
                dayOffset = clampedOffset,
                dateYyyymmdd = yyyymmdd,
                dayOfWeekCalendar = cal.get(java.util.Calendar.DAY_OF_WEEK),
                dayOfMonth = cal.get(java.util.Calendar.DAY_OF_MONTH),
                monthZeroBased = cal.get(java.util.Calendar.MONTH),
                departures = emptyList(),
                sourceAvailable = zipFile != null,
                isCalendarExpired = false,
            )
        }

        val key = buildStopTimetableCacheKey(stop, normLine, clampedOffset, nowMillis)
        while (true) {
            synchronized(stopLineTimetableCacheLock) {
                stopLineTimetableCache[key]?.let { return@withContext it }
            }

            val ownDeferred = CompletableDeferred<StopLineDayTimetable>()
            val existing = inFlightStopTimetables.putIfAbsent(key, ownDeferred)
            if (existing != null) {
                try {
                    return@withContext existing.await()
                } catch (ce: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }

            return@withContext try {
                val result = try {
                    GtfsStaticStopTimetableExtractor.extractStopLineDayTimetableFromZip(
                        zipFile = zipFile,
                        stop = stop,
                        lineCode = lineCode,
                        dayOffset = clampedOffset,
                        nowMillis = nowMillis,
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Programmazione giornaliera non disponibile per ${stop.stopId} L.$lineCode: ${e.message}")
                    val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
                    val cal = java.util.Calendar.getInstance(romeTz).apply {
                        timeInMillis = nowMillis
                        add(java.util.Calendar.DAY_OF_YEAR, clampedOffset)
                    }
                    val yyyymmdd = cal.get(java.util.Calendar.YEAR) * 10_000 +
                        (cal.get(java.util.Calendar.MONTH) + 1) * 100 +
                        cal.get(java.util.Calendar.DAY_OF_MONTH)
                    StopLineDayTimetable(
                        stopId = stop.stopId,
                        lineCode = lineCode.trim().uppercase(),
                        dayOffset = clampedOffset,
                        dateYyyymmdd = yyyymmdd,
                        dayOfWeekCalendar = cal.get(java.util.Calendar.DAY_OF_WEEK),
                        dayOfMonth = cal.get(java.util.Calendar.DAY_OF_MONTH),
                        monthZeroBased = cal.get(java.util.Calendar.MONTH),
                        departures = emptyList(),
                        sourceAvailable = false,
                        isCalendarExpired = false,
                    )
                }
                if (result.sourceAvailable && !result.isCalendarExpired) {
                    synchronized(stopLineTimetableCacheLock) {
                        stopLineTimetableCache[key] = result
                    }
                }
                ownDeferred.complete(result)
                result
            } catch (ce: CancellationException) {
                inFlightStopTimetables.remove(key, ownDeferred)
                ownDeferred.cancel(ce)
                throw ce
            } catch (t: Throwable) {
                ownDeferred.completeExceptionally(t)
                throw t
            } finally {
                inFlightStopTimetables.remove(key, ownDeferred)
            }
        }
        error("Unreachable")
    }

    private fun buildTerminusScheduleCacheKey(normLine: String, nowMillis: Long): String {
        val zipStamp = "${gtfsZipFile.lastModified()}_${gtfsZipFile.length()}"
        val dayKey = GtfsStaticScheduleAndSearch.terminusScheduleDayKey(nowMillis)
        return "$zipStamp|$dayKey|$normLine"
    }

    /**
     * Zero-IO O(1) RAM lookup for terminus departures when the active line's schedule index
     * has already been pre-warmed. Safe to call synchronously on bus tap for frame-1 display.
     */
    fun getTerminusDepartureFastIfInRam(
        departingStopId: String,
        lineCode: String,
        tripId: String?,
        nowMillis: Long = System.currentTimeMillis(),
        allowGenericOverdueGrace: Boolean = true,
    ): TerminusDepartureInfo? {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return null
        val key = buildTerminusScheduleCacheKey(normLine, nowMillis)
        val cached = synchronized(terminusScheduleCacheLock) { terminusScheduleCache[key] } ?: return null
        return cached.index?.resolve(
            departingStopId = departingStopId,
            tripId = tripId,
            nowMillis = nowMillis,
            allowGenericOverdueGrace = allowGenericOverdueGrace,
        )
    }

    /**
     * Proactively warms the tiny (~8 KB) in-memory terminus departure index for [lineCode]
     * from an already-cached local GTFS archive so tapping a bus at a terminus resolves instantly.
     */
    suspend fun prefetchTerminusScheduleForLine(
        lineCode: String,
        nowMillis: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return@withContext
        loadOrGetTerminusScheduleIndex(normLine, nowMillis)
    }

    private suspend fun loadOrGetTerminusScheduleIndex(
        normLine: String,
        nowMillis: Long,
    ): GtfsStaticScheduleAndSearch.LineTerminusScheduleIndex? {
        if (!hasCachedGtfsZip()) return null
        val key = buildTerminusScheduleCacheKey(normLine, nowMillis)
        while (true) {
            synchronized(terminusScheduleCacheLock) {
                terminusScheduleCache[key]?.let { return it.index }
            }
            val ownDeferred = CompletableDeferred<GtfsStaticScheduleAndSearch.LineTerminusScheduleIndex?>()
            val existing = inFlightTerminusSchedules.putIfAbsent(key, ownDeferred)
            if (existing != null) {
                try {
                    return existing.await()
                } catch (ce: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            return try {
                val built = try {
                    GtfsStaticScheduleAndSearch.extractLineTerminusScheduleFromZip(
                        zipFile = gtfsZipFile,
                        lineCode = normLine,
                        nowMillis = nowMillis,
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Indice partenze capolinea non risolto per $normLine: ${e.message}")
                    null
                }
                synchronized(terminusScheduleCacheLock) {
                    terminusScheduleCache[key] = CachedTerminusSchedule(built)
                }
                ownDeferred.complete(built)
                built
            } catch (ce: CancellationException) {
                inFlightTerminusSchedules.remove(key, ownDeferred)
                ownDeferred.cancel(ce)
                throw ce
            } catch (t: Throwable) {
                ownDeferred.complete(null)
                throw t
            } finally {
                inFlightTerminusSchedules.remove(key, ownDeferred)
            }
        }
    }

    /**
     * Resolves a terminus departure strictly from an already-cached local GTFS archive
     * (using the RAM schedule cache when warm). Never triggers a 17 MB network download.
     */
    suspend fun getTerminusDepartureIfCached(
        departingStopId: String,
        lineCode: String,
        tripId: String?,
        nowMillis: Long = System.currentTimeMillis(),
        allowGenericOverdueGrace: Boolean = true,
    ): TerminusDepartureInfo? = withContext(Dispatchers.IO) {
        val normLine = GtfsStaticCsvAndCalendar.normalizeLineKey(lineCode)
        if (normLine.isEmpty() || !hasCachedGtfsZip()) return@withContext null
        loadOrGetTerminusScheduleIndex(normLine, nowMillis)?.resolve(
            departingStopId = departingStopId,
            tripId = tripId,
            nowMillis = nowMillis,
            allowGenericOverdueGrace = allowGenericOverdueGrace,
        )
    }

    suspend fun resolveStopNames(stopIds: Set<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val cleaned = stopIds.map { it.trim() }.filter { it.isNotEmpty() }.toHashSet()
        if (cleaned.isEmpty()) return@withContext emptyMap()
        val zipFile = if (gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES) {
            gtfsZipFile
        } else {
            ensureGtfsZipReady() ?: return@withContext emptyMap()
        }
        try {
            extractStopNamesFromZip(zipFile, cleaned)
        } catch (e: Exception) {
            Log.d(TAG, "Lookup nomi fermate fallito: ${e.message}")
            emptyMap()
        }
    }

    /**
     * Builds (and caches in RAM + compact disk file) an indexed directory of all Turin GTFS stops
     * enriched with the exact lines and primary headsigns serving each individual physical pole (`palina`).
     */
    suspend fun getStopSearchIndex(
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopSearchEntry> = withContext(Dispatchers.IO) {
        val zipFile = if (gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES) {
            gtfsZipFile
        } else {
            ensureGtfsZipReady() ?: return@withContext emptyList()
        }
        val stamp = "${zipFile.lastModified()}_${zipFile.length()}"
        cachedStopSearchIndex?.let { cached ->
            if (cached.isNotEmpty() && cachedStopIndexZipStamp == stamp) return@withContext cached
        }
        stopIndexMutex.withLock {
            cachedStopSearchIndex?.let { cached ->
                if (cached.isNotEmpty() && cachedStopIndexZipStamp == stamp) return@withContext cached
            }
            val fromDisk = readStopSearchIndexCache(stamp)
            if (!fromDisk.isNullOrEmpty()) {
                cachedStopSearchIndex = fromDisk
                cachedStopIndexZipStamp = stamp
                return@withLock fromDisk
            }
            val built = try {
                extractStopSearchIndexFromZip(zipFile, nowMillis)
            } catch (e: Exception) {
                Log.w(TAG, "Costruzione indice fermate fallita: ${e.message}")
                emptyList()
            }
            if (built.isNotEmpty()) {
                cachedStopSearchIndex = built
                cachedStopIndexZipStamp = stamp
                writeStopSearchIndexCache(stamp, built)
            }
            built
        }
    }

    /**
     * Ultra-fast non-blocking read of cached static GTT routes (`static_lines_v1.tsv`)
     * for instant Line Picker hydration when live vehicle feeds are empty or offline.
     */
    fun getCachedLineCatalogFast(): List<LineSummary> {
        val currentZipStamp = if (hasCachedGtfsZip()) {
            "${gtfsZipFile.lastModified()}_${gtfsZipFile.length()}"
        } else {
            null
        }
        cachedLineCatalog?.let { cached ->
            if (cached.isNotEmpty() && (currentZipStamp == null || cachedLineCatalogZipStamp == currentZipStamp)) {
                return cached
            }
        }
        val fromDisk = readLineCatalogCache(expectedStamp = currentZipStamp)
        if (!fromDisk.isNullOrEmpty()) {
            cachedLineCatalog = fromDisk
            if (currentZipStamp != null) cachedLineCatalogZipStamp = currentZipStamp
            return fromDisk
        }
        return emptyList()
    }

    suspend fun getAllKnownLineSummaries(
        downloadIfNeeded: Boolean = false,
    ): List<LineSummary> = withContext(Dispatchers.IO) {
        val zipFile = if (hasCachedGtfsZip()) {
            gtfsZipFile
        } else if (downloadIfNeeded) {
            ensureGtfsZipReady() ?: return@withContext getCachedLineCatalogFast()
        } else {
            return@withContext getCachedLineCatalogFast()
        }
        val stamp = "${zipFile.lastModified()}_${zipFile.length()}"
        cachedLineCatalog?.let { cached ->
            if (cached.isNotEmpty() && cachedLineCatalogZipStamp == stamp) return@withContext cached
        }
        lineCatalogMutex.withLock {
            cachedLineCatalog?.let { cached ->
                if (cached.isNotEmpty() && cachedLineCatalogZipStamp == stamp) return@withLock cached
            }
            val fromDisk = readLineCatalogCache(expectedStamp = stamp)
            if (!fromDisk.isNullOrEmpty()) {
                cachedLineCatalog = fromDisk
                cachedLineCatalogZipStamp = stamp
                return@withLock fromDisk
            }
            val built = try {
                extractAllLineSummariesFromZip(zipFile)
            } catch (e: Exception) {
                Log.w(TAG, "Estrazione lista linee statica fallita: ${e.message}")
                emptyList()
            }
            if (built.isNotEmpty()) {
                cachedLineCatalog = built
                cachedLineCatalogZipStamp = stamp
                writeLineCatalogCache(stamp, built)
            }
            built
        }
    }

    private fun readLineCatalogCache(expectedStamp: String?): List<LineSummary>? {
        val file = lineCatalogCacheFile
        if (!file.exists() || file.length() < 8L) return null
        return try {
            BufferedReader(InputStreamReader(file.inputStream(), StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                val header = reader.readLine() ?: return null
                val headerStamp = when {
                    header.startsWith("#V2|") -> header.removePrefix("#V2|")
                    header.startsWith("#V1|") -> header.removePrefix("#V1|")
                    else -> return null
                }
                if (expectedStamp != null && headerStamp != expectedStamp) return null
                val rawIdsByLine = LinkedHashMap<String, LinkedHashSet<String>>(160)
                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val tab = line.indexOf('\t')
                        val rawCode = (if (tab >= 0) line.substring(0, tab) else line).trim()
                        val rawIds = if (tab >= 0) {
                            GtfsStaticCsvAndCalendar.splitPipeFast(line.substring(tab + 1)).filter { it.isNotEmpty() }
                        } else {
                            listOf(rawCode)
                        }
                        if (rawCode.isNotEmpty()) {
                            val normalized = GttIdentifiers.normalizeGttLineCode(rawCode)
                            if (normalized.isNotBlank() && normalized != "?") {
                                val set = rawIdsByLine.getOrPut(normalized) { LinkedHashSet(3) }
                                set.addAll(rawIds)
                                if (set.isEmpty()) set.add(normalized)
                            }
                        }
                    }
                    line = reader.readLine()
                }
                rawIdsByLine.entries
                    .map { (lineCode, rawIds) ->
                        LineSummary(
                            lineCode = lineCode,
                            rawRouteIds = rawIds.ifEmpty { setOf(lineCode) },
                            activeVehicleCount = 0,
                        )
                    }
                    .sortedWith(GtfsRtProtobufParser.lineCodeComparator)
                    .takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Cache disco catalogo linee non leggibile: ${e.message}")
            null
        }
    }

    private fun writeLineCatalogCache(stamp: String, entries: List<LineSummary>) {
        try {
            val tmp = File(gtfsDir, "static_lines_v1.tsv.tmp")
            tmp.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write("#V2|")
                writer.write(stamp)
                writer.newLine()
                for (item in entries) {
                    writer.write(GtfsStaticCsvAndCalendar.sanitizeTsvField(item.lineCode))
                    writer.write('\t'.code)
                    writer.write(item.rawRouteIds.joinToString("|") { GtfsStaticCsvAndCalendar.sanitizePipeField(it) })
                    writer.newLine()
                }
            }
            if (!replaceFileAtomically(tmp, lineCatalogCacheFile)) {
                runCatching { tmp.delete() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Scrittura cache disco catalogo linee fallita: ${e.message}")
        }
    }

    private fun readStopSearchIndexCache(expectedStamp: String): List<StopSearchEntry>? {
        val file = stopIndexCacheFile
        if (!file.exists() || file.length() < 64L) return null
        return try {
            BufferedReader(InputStreamReader(file.inputStream(), StandardCharsets.UTF_8), 64 * 1024).use { reader ->
                val header = reader.readLine() ?: return null
                if (header != "#V2|$expectedStamp") return null
                val out = ArrayList<StopSearchEntry>(4096)
                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val t0 = line.indexOf('\t')
                        val t1 = if (t0 >= 0) line.indexOf('\t', t0 + 1) else -1
                        val t2 = if (t1 >= 0) line.indexOf('\t', t1 + 1) else -1
                        val t3 = if (t2 >= 0) line.indexOf('\t', t2 + 1) else -1
                        val t4 = if (t3 >= 0) line.indexOf('\t', t3 + 1) else -1
                        val t5 = if (t4 >= 0) line.indexOf('\t', t4 + 1) else -1
                        val t6 = if (t5 >= 0) line.indexOf('\t', t5 + 1) else -1
                        if (t5 >= 0) {
                            val lat = line.substring(t2 + 1, t3).toDoubleOrNull()
                            val lon = line.substring(t3 + 1, t4).toDoubleOrNull()
                            if (lat != null && lon != null) {
                                val linesField = line.substring(t4 + 1, t5)
                                val headsField = if (t6 >= 0) line.substring(t5 + 1, t6) else line.substring(t5 + 1)
                                val lineHeadsField = if (t6 >= 0) line.substring(t6 + 1) else ""
                                val normalizedLines = GtfsStaticCsvAndCalendar.splitPipeFast(linesField)
                                    .mapNotNull { raw ->
                                        GttIdentifiers.normalizeGttLineCode(raw)
                                            .takeIf { it.isNotBlank() && it != "?" }
                                    }
                                    .distinct()
                                val perLineHeads = if (lineHeadsField.isEmpty()) {
                                    emptyMap()
                                } else {
                                    val map = LinkedHashMap<String, String>(normalizedLines.size)
                                    for (pair in GtfsStaticCsvAndCalendar.splitPipeFast(lineHeadsField)) {
                                        val eq = pair.indexOf('=')
                                        if (eq > 0 && eq < pair.length - 1) {
                                            val rawLine = pair.substring(0, eq).trim()
                                            val normLine = GttIdentifiers.normalizeGttLineCode(rawLine)
                                                .takeIf { it.isNotBlank() && it != "?" }
                                                ?: rawLine
                                            val head = pair.substring(eq + 1).trim()
                                            if (normLine.isNotEmpty() && head.isNotEmpty()) {
                                                map[normLine] = head
                                            }
                                        }
                                    }
                                    map
                                }
                                out.add(
                                    StopSearchEntry(
                                        stopId = line.substring(0, t0),
                                        stopCode = line.substring(t0 + 1, t1),
                                        name = line.substring(t1 + 1, t2),
                                        lat = lat,
                                        lon = lon,
                                        lines = normalizedLines,
                                        headsigns = GtfsStaticCsvAndCalendar.splitPipeFast(headsField),
                                        lineHeadsigns = perLineHeads,
                                    ),
                                )
                            }
                        }
                    }
                    line = reader.readLine()
                }
                out.takeIf { it.isNotEmpty() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Cache disco indice fermate non leggibile: ${e.message}")
            null
        }
    }

    private fun writeStopSearchIndexCache(stamp: String, entries: List<StopSearchEntry>) {
        try {
            val tmp = File(gtfsDir, "stop_search_index_v1.tsv.tmp")
            tmp.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                writer.write("#V2|")
                writer.write(stamp)
                writer.newLine()
                for (e in entries) {
                    writer.write(GtfsStaticCsvAndCalendar.sanitizeTsvField(e.stopId))
                    writer.write('\t'.code)
                    writer.write(GtfsStaticCsvAndCalendar.sanitizeTsvField(e.stopCode))
                    writer.write('\t'.code)
                    writer.write(GtfsStaticCsvAndCalendar.sanitizeTsvField(e.name))
                    writer.write('\t'.code)
                    writer.write(e.lat.toString())
                    writer.write('\t'.code)
                    writer.write(e.lon.toString())
                    writer.write('\t'.code)
                    writer.write(e.lines.joinToString("|") { GtfsStaticCsvAndCalendar.sanitizePipeField(it) })
                    writer.write('\t'.code)
                    writer.write(e.headsigns.joinToString("|") { GtfsStaticCsvAndCalendar.sanitizePipeField(it) })
                    writer.write('\t'.code)
                    writer.write(
                        e.lineHeadsigns.entries.joinToString("|") { (k, v) ->
                            "${GtfsStaticCsvAndCalendar.sanitizePipeField(k).replace('=', ' ')}=${
                                GtfsStaticCsvAndCalendar.sanitizePipeField(v).replace('=', ' ')
                            }"
                        },
                    )
                    writer.newLine()
                }
            }
            if (!replaceFileAtomically(tmp, stopIndexCacheFile)) {
                runCatching { tmp.delete() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Scrittura cache disco indice fermate fallita: ${e.message}")
        }
    }

    private data class GtfsMetadata(
        val etag: String? = null,
        val lastModified: String? = null,
        val checkedAtMillis: Long = 0L,
    )

    private fun readGtfsMetadata(): GtfsMetadata {
        if (!gtfsMetaFile.exists()) return GtfsMetadata()
        return runCatching {
            val lines = gtfsMetaFile.readLines(StandardCharsets.UTF_8)
            val etag = lines.getOrNull(0)?.trim()?.takeIf { it.isNotEmpty() }
            val lastMod = lines.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            val checkedAt = lines.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
            GtfsMetadata(etag = etag, lastModified = lastMod, checkedAtMillis = checkedAt)
        }.getOrDefault(GtfsMetadata())
    }

    private fun saveGtfsMetadata(etag: String?, lastModified: String?, checkedAtMillis: Long = System.currentTimeMillis()) {
        runCatching {
            val tmp = File(gtfsDir, "gtt_gtfs.meta.tmp")
            tmp.writeText("${etag.orEmpty()}\n${lastModified.orEmpty()}\n$checkedAtMillis", StandardCharsets.UTF_8)
            if (!replaceFileAtomically(tmp, gtfsMetaFile)) {
                gtfsMetaFile.writeText("${etag.orEmpty()}\n${lastModified.orEmpty()}\n$checkedAtMillis", StandardCharsets.UTF_8)
                runCatching { tmp.delete() }
            }
        }
    }

    /**
     * Atomically replaces [target] with [tmp] on POSIX filesystems without deleting [target] first.
     * Falls back to backup-swap if rename over an existing destination is rejected by the filesystem.
     */
    private fun replaceFileAtomically(tmp: File, target: File): Boolean {
        if (tmp.renameTo(target)) return true
        if (!target.exists()) return false
        val backup = File(target.parentFile, "${target.name}.bak")
        runCatching { if (backup.exists()) backup.delete() }
        if (!target.renameTo(backup)) return false
        return if (tmp.renameTo(target)) {
            runCatching { backup.delete() }
            true
        } else {
            backup.renameTo(target)
            false
        }
    }

    /**
     * When the weekly refresh last failed with a usable file on disk. Every timetable, path and stop search passes through
     * [ensureGtfsZipReady] one at a time: with GTT not answering each waited for its own attempt, up to 15 seconds.
     * Only in memory: a new start may try again.
     */
    @Volatile
    private var refreshFailedAtMillis = 0L

    private suspend fun ensureGtfsZipReady(): File? = downloadMutex.withLock {
        val hasExistingValidZip = gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES
        val meta = if (hasExistingValidZip) readGtfsMetadata() else GtfsMetadata()
        if (hasExistingValidZip) {
            val lastFreshMs = maxOf(gtfsZipFile.lastModified(), meta.checkedAtMillis)
            val nowMs = System.currentTimeMillis()
            val ageMs = nowMs - lastFreshMs
            if (ageMs in 0L until GTFS_TTL_MS || nowMs - refreshFailedAtMillis in 0L until REFRESH_RETRY_MS) {
                return@withLock gtfsZipFile
            }
        }

        val savedEtag = meta.etag
        val savedLastMod = meta.lastModified
        val tmpFile = File(gtfsDir, "gtt_gtfs.zip.tmp")
        for (url in GTFS_ZIP_URLS) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", TOBUS_USER_AGENT)
                    .header("Accept", "application/zip, application/octet-stream, */*")
                val isBusOne = url.contains("busone.app")
                val refusedEtag = if (isBusOne) {
                    runCatching { refusedCopyEtagFile.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
                if (refusedEtag != null) {
                    // In place of the saved file's own headers: here a 304 must mean only "still the refused copy"
                    reqBuilder.header("If-None-Match", refusedEtag)
                } else {
                    if (!savedEtag.isNullOrBlank()) {
                        reqBuilder.header("If-None-Match", savedEtag)
                    }
                    if (!savedLastMod.isNullOrBlank()) {
                        reqBuilder.header("If-Modified-Since", savedLastMod)
                    }
                }
                if (isBusOne) {
                    reqBuilder
                        .header("X-BusOne-Client", "ToBusTorino; tobus.support@gmail.com")
                        .header("X-BusOne-Use", "nonprofit")
                }

                currentCoroutineContext().ensureActive()
                downloadClient.newCall(reqBuilder.build()).awaitResponse().use { resp ->
                    if (resp.code == 304 && refusedEtag != null) continue
                    if (resp.code == 304 && hasExistingValidZip) {
                        // Upstream GTFS zip is unchanged -> refresh check timestamp only, leaving
                        // zip mtime untouched so on-disk stop/line caches stay warm.
                        saveGtfsMetadata(
                            etag = resp.header("ETag") ?: savedEtag,
                            lastModified = resp.header("Last-Modified") ?: savedLastMod,
                            checkedAtMillis = System.currentTimeMillis(),
                        )
                        return@withLock gtfsZipFile
                    }
                    if (!resp.isSuccessful) {
                        Log.d(TAG, "GTFS zip HTTP ${resp.code} da $url")
                        continue
                    }
                    val body = resp.body ?: continue
                    if (tmpFile.exists()) tmpFile.delete()
                    body.byteStream().use { input ->
                        tmpFile.outputStream().buffered(32 * 1024).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    }

                    // Validate zip integrity before promoting
                    val isProvisional = hasProvisionalCalendar(tmpFile)
                    if (isBusOne && isProvisional) {
                        runCatching { refusedCopyEtagFile.writeText(resp.header("ETag").orEmpty()) }
                    }
                    if (tmpFile.length() > MIN_VALID_ZIP_BYTES && isValidGtfsZip(tmpFile) && !isProvisional) {
                        if (replaceFileAtomically(tmpFile, gtfsZipFile)) {
                            // BusOne has moved on from the refused copy: with its mark still here, the next check would
                            // ask about that one and download again the file just saved
                            if (isBusOne) runCatching { refusedCopyEtagFile.delete() }
                            saveGtfsMetadata(
                                etag = resp.header("ETag"),
                                lastModified = resp.header("Last-Modified"),
                                checkedAtMillis = System.currentTimeMillis(),
                            )
                            Log.i(TAG, "GTFS statico GTT scaricato (${gtfsZipFile.length() / 1024} KB) da $url")
                            return@withLock gtfsZipFile
                        } else {
                            runCatching { tmpFile.delete() }
                        }
                    } else {
                        tmpFile.delete()
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.d(TAG, "Download GTFS zip fallito su $url: ${e.message}")
                runCatching { tmpFile.delete() }
            }
        }

        // Fall back to stale cached zip if network failed
        if (gtfsZipFile.exists() && gtfsZipFile.length() > MIN_VALID_ZIP_BYTES) {
            refreshFailedAtMillis = System.currentTimeMillis()
            return@withLock gtfsZipFile
        }
        null
    }

    private fun isValidGtfsZip(file: File): Boolean {
        return try {
            ZipFile(file).use { zip ->
                zip.getEntry("routes.txt") != null &&
                    zip.getEntry("trips.txt") != null &&
                    (zip.getEntry("shapes.txt") != null || zip.getEntry("stops.txt") != null)
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * BusOne sometimes serves GTT's file with service dates of its own (`feed_version` "20261224+busone-provisional-
     * 20261225"). On 25/12/2026 they turned 3,285 Christmas runs into 14,318, and doubled every day until 1/1: line 9 at
     * stop 1949 had a 04:48 tram that does not exist. MaTO agreed with GTT's own calendar on every run (2 stops, 3 days).
     * No timetable is better than that one: live arrivals and MaTO do not need this file.
     */
    private fun hasProvisionalCalendar(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            val info = zip.getEntry("feed_info.txt") ?: return@use false
            zip.getInputStream(info).bufferedReader().use { it.readText() }.contains("provisional", ignoreCase = true)
        }
    }.getOrDefault(false)

    companion object {
        private const val TAG = "GttStaticRouteStore"
        private const val MIN_VALID_ZIP_BYTES = 10_000L
        private const val GTFS_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val REFRESH_RETRY_MS = 10L * 60L * 1000L

        private val GTFS_ZIP_URLS = listOf(
            "https://www.gtt.to.it/open_data/gtt_gtfs.zip",
            "https://proxy.busone.app/gtt/gtfs.zip",
        )

        internal fun extractPatternsFromZip(
            zipFile: File,
            targetLine: String,
            nowMillis: Long = System.currentTimeMillis(),
            activeTripIds: Set<String> = emptySet(),
        ): List<RoutePattern> {
            val normalizedTarget = GtfsStaticCsvAndCalendar.normalizeLineKey(targetLine)
            if (normalizedTarget.isEmpty()) return emptyList()
            val tripsByLine = if (activeTripIds.isNotEmpty()) {
                mapOf(normalizedTarget to activeTripIds)
            } else {
                emptyMap()
            }
            return extractPatternsBatchFromZip(
                zipFile = zipFile,
                targetLines = setOf(normalizedTarget),
                nowMillis = nowMillis,
                activeTripIdsByLine = tripsByLine,
            )[normalizedTarget].orEmpty()
        }

        internal fun extractPatternsBatchFromZip(
            zipFile: File,
            targetLines: Set<String>,
            nowMillis: Long = System.currentTimeMillis(),
            activeTripIdsByLine: Map<String, Set<String>> = emptyMap(),
        ): Map<String, List<RoutePattern>> = GtfsStaticRouteExtractor.extractPatternsBatchFromZip(
            zipFile = zipFile,
            targetLines = targetLines,
            nowMillis = nowMillis,
            activeTripIdsByLine = activeTripIdsByLine,
        )

        internal fun extractStopNamesFromZip(
            zipFile: File,
            wantedIds: Set<String>,
        ): Map<String, String> = GtfsStaticScheduleAndSearch.extractStopNamesFromZip(zipFile, wantedIds)

        internal fun extractScheduledArrivalsFromZip(
            zipFile: File,
            stopId: String,
            preferredLine: String,
            nowMillis: Long,
        ): List<StopArrival> = GtfsStaticScheduleAndSearch.extractScheduledArrivalsFromZip(
            zipFile = zipFile,
            stopId = stopId,
            preferredLine = preferredLine,
            nowMillis = nowMillis,
        )

        internal fun resolveActiveServiceIds(
            zip: ZipFile,
            yyyymmdd: Int,
            dayColumnName: String,
        ): Set<String> = GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, yyyymmdd, dayColumnName)

        internal fun extractStopSearchIndexFromZip(
            zipFile: File,
            nowMillis: Long = System.currentTimeMillis(),
        ): List<StopSearchEntry> = GtfsStaticScheduleAndSearch.extractStopSearchIndexFromZip(zipFile, nowMillis)

        internal fun searchStops(
            index: List<StopSearchEntry>,
            query: String,
            preferredLine: String,
            userLat: Double? = null,
            userLon: Double? = null,
            limit: Int = 36,
        ): List<StopSearchEntry> = GtfsStaticScheduleAndSearch.searchStops(
            index = index,
            query = query,
            preferredLine = preferredLine,
            userLat = userLat,
            userLon = userLon,
            limit = limit,
        )

        internal fun searchStopsWithFilter(
            index: List<StopSearchEntry>,
            query: String,
            preferredLine: String,
            favoriteLines: Set<String> = emptySet(),
            filterMode: GtfsStaticScheduleAndSearch.StopSearchFilterMode =
                GtfsStaticScheduleAndSearch.StopSearchFilterMode.ALL,
            userLat: Double? = null,
            userLon: Double? = null,
            limit: Int = 36,
        ): GtfsStaticScheduleAndSearch.StopSearchOutcome = GtfsStaticScheduleAndSearch.searchStopsWithFilter(
            index = index,
            query = query,
            preferredLine = preferredLine,
            favoriteLines = favoriteLines,
            filterMode = filterMode,
            userLat = userLat,
            userLon = userLon,
            limit = limit,
        )

        internal fun extractAllLineSummariesFromZip(zipFile: File): List<LineSummary> =
            GtfsStaticRouteExtractor.extractAllLineSummariesFromZip(zipFile)
    }
}
