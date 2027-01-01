// GTFS physical pole search index builder and zero-allocation multi-token stop search.
package com.tobus.data.timetable

import com.tobus.core.GttIdentifiers
import com.tobus.core.haversineMeters
import com.tobus.data.model.transit.StopSearchEntry
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Builds the Turin physical stop (`palina`) search index from static GTFS and performs
 * multi-token, accent-folded, proximity-aware stop search.
 */
object GtfsStaticStopSearch {

    /**
     * Pure-Kotlin builder extracting every Turin physical stop (`palina`) along with the exact lines
     * and headsigns serving that specific pole from [zipFile].
     * Uses 1 representative trip per `(routeId, directionId, shapeId)` so scanning `stop_times.txt`
     * covers all variants/detours in ~60-100 ms with low memory footprint.
     */
    fun extractStopSearchIndexFromZip(
        zipFile: File,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<StopSearchEntry> {
        ZipFile(zipFile).use { zip ->
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyList()
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyList()
            val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return emptyList()
            val stopsEntry = zip.getEntry("stops.txt") ?: return emptyList()

            val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
            val cal = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
            val yyyymmdd = cal.get(Calendar.YEAR) * 10000 +
                (cal.get(Calendar.MONTH) + 1) * 100 +
                cal.get(Calendar.DAY_OF_MONTH)
            val activeServiceIds = GtfsStaticCsvAndCalendar.resolveActiveServiceIds(
                zip,
                yyyymmdd,
                GtfsStaticCsvAndCalendar.gtfsDayColumnName(cal.get(Calendar.DAY_OF_WEEK)),
            )

            // 1. routeId -> clean short line code (e.g. "12U" -> "12")
            val routeCodeById = HashMap<String, String>(256)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxId = cols["route_id"] ?: return@use
                    val idxShort = cols["route_short_name"]
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = f.getOrNull(idxId)?.trim().orEmpty()
                            val rawShort = idxShort?.let { f.getOrNull(it)?.trim() }.orEmpty()
                            if (rid.isNotEmpty()) {
                                val normalized = GttIdentifiers.normalizeGttLineCode(
                                    rawShort.ifBlank { rid },
                                ).ifBlank { rawShort.ifBlank { rid }.uppercase() }
                                routeCodeById[rid] = normalized
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            // 2. Pick 1 representative trip per (routeId, directionId, shapeId/headsign)
            //    preferring trips active today, with automatic fallback if a variant runs other days.
            data class RepTrip(val lineCode: String, val headsign: String, val isToday: Boolean)
            val chosenByVariantKey = HashMap<String, Pair<String, RepTrip>>(2048)
            zip.getInputStream(tripsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxRoute = cols["route_id"] ?: return@use
                    val idxTrip = cols["trip_id"] ?: return@use
                    val idxService = cols["service_id"]
                    val idxDir = cols["direction_id"]
                    val idxShape = cols["shape_id"]
                    val idxHeadsign = cols["trip_headsign"]
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rid = f.getOrNull(idxRoute)?.trim().orEmpty()
                            val tid = f.getOrNull(idxTrip)?.trim().orEmpty()
                            val lineCode = routeCodeById[rid]
                            if (tid.isNotEmpty() && lineCode != null) {
                                val sid = idxService?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val dir = idxDir?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val shape = idxShape?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val headsign = idxHeadsign?.let { f.getOrNull(it)?.trim() }.orEmpty()
                                val isToday = activeServiceIds.isEmpty() || sid in activeServiceIds
                                val variantKey = "$rid|$dir|${shape.ifBlank { headsign }}"
                                val prev = chosenByVariantKey[variantKey]
                                if (prev == null || (!prev.second.isToday && isToday)) {
                                    chosenByVariantKey[variantKey] = tid to RepTrip(lineCode, headsign, isToday)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            val repByTripId = HashMap<String, RepTrip>(chosenByVariantKey.size * 2)
            for ((tid, meta) in chosenByVariantKey.values) {
                repByTripId[tid] = meta
            }

            // 3. Stream stop_times.txt once to map stopId -> lines, representative trips, and each trip's final stop
            val linesByStop = HashMap<String, LinkedHashSet<String>>(4096)
            val repTripsByStop = HashMap<String, LinkedHashSet<String>>(4096)
            val lastStopByTrip = HashMap<String, Pair<Int, String>>(repByTripId.size * 2)
            zip.getInputStream(stopTimesEntry).use { stream ->
                var idxTrip = -1
                var idxStop = -1
                var idxSeq = -1
                var idxPickup = -1
                GtfsLineScanner.scan(
                    stream,
                    onHeader = { header ->
                        val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                        idxTrip = cols["trip_id"] ?: -1
                        idxStop = cols["stop_id"] ?: -1
                        idxSeq = cols["stop_sequence"] ?: -1
                        idxPickup = cols["pickup_type"] ?: -1
                        if (idxTrip < 0 || idxStop < 0) null else GtfsLineScanner.withFieldAmong(idxTrip, repByTripId.keys)
                    },
                    onLine = { line ->
                        val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                        val tid = f.getOrNull(idxTrip)?.trim().orEmpty()
                        val meta = repByTripId[tid]
                        val sid = f.getOrNull(idxStop)?.trim().orEmpty()
                        if (meta != null && sid.isNotEmpty()) {
                            val seq = (if (idxSeq >= 0) f.getOrNull(idxSeq)?.trim()?.toIntOrNull() else null) ?: 0
                            val prevLast = lastStopByTrip[tid]
                            if (prevLast == null || seq >= prevLast.first) {
                                lastStopByTrip[tid] = seq to sid
                            }
                            val pickup = if (idxPickup >= 0) f.getOrNull(idxPickup)?.trim() else null
                            if (pickup != "1") {
                                linesByStop.getOrPut(sid) { LinkedHashSet(4) }.add(meta.lineCode)
                                repTripsByStop.getOrPut(sid) { LinkedHashSet(4) }.add(tid)
                            }
                        }
                    },
                )
            }

            // 4. Stream stops.txt to collect stop names + metadata, then resolve exact terminus names
            data class RawStopRow(val id: String, val code: String, val name: String, val lat: Double, val lon: Double)
            val rawStops = ArrayList<RawStopRow>(linesByStop.size.coerceAtLeast(256))
            val stopNameById = HashMap<String, String>(4096)
            zip.getInputStream(stopsEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return@use)
                    val idxId = cols["stop_id"] ?: return@use
                    val idxCode = cols["stop_code"]
                    val idxName = cols["stop_name"] ?: return@use
                    val idxLat = cols["stop_lat"] ?: return@use
                    val idxLon = cols["stop_lon"] ?: return@use
                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val sid = f.getOrNull(idxId)?.trim().orEmpty()
                            val name = f.getOrNull(idxName)?.trim().orEmpty()
                            if (sid.isNotEmpty() && name.isNotEmpty()) {
                                stopNameById[sid] = name
                                val scode = idxCode?.let { f.getOrNull(it)?.trim() }.orEmpty().ifBlank { sid }
                                val lat = f.getOrNull(idxLat)?.trim()?.toDoubleOrNull()
                                val lon = f.getOrNull(idxLon)?.trim()?.toDoubleOrNull()
                                if (lat != null && lon != null && lat in 44.80..45.35 && lon in 7.30..8.00 &&
                                    linesByStop.containsKey(sid)
                                ) {
                                    rawStops.add(RawStopRow(sid, scode, name, lat, lon))
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            val out = ArrayList<StopSearchEntry>(rawStops.size)
            val lineSortComparator = compareBy<String>(
                { it.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
                { it },
            )
            for (row in rawStops) {
                val stopLines = linesByStop[row.id]?.sortedWith(lineSortComparator).orEmpty()
                if (stopLines.isEmpty()) continue
                val heads = LinkedHashSet<String>(3)
                val perLineHeads = LinkedHashMap<String, String>(stopLines.size)
                repTripsByStop[row.id]?.forEach { tid ->
                    val meta = repByTripId[tid] ?: return@forEach
                    val finalStopId = lastStopByTrip[tid]?.second
                    val finalStopName = if (finalStopId != null && finalStopId != row.id) {
                        stopNameById[finalStopId]
                    } else {
                        null
                    }
                    val chosen = finalStopName?.takeIf { it.isNotBlank() }
                        ?: meta.headsign.takeIf { it.isNotBlank() }
                        ?: return@forEach
                    val clean = com.tobus.data.model.transit.shortTurinPlaceName(chosen)
                    if (clean.isNotBlank()) {
                        heads.add(clean)
                        if (!perLineHeads.containsKey(meta.lineCode)) {
                            perLineHeads[meta.lineCode] = clean
                        }
                    }
                }
                out.add(
                    StopSearchEntry(
                        stopId = row.id,
                        stopCode = row.code,
                        name = row.name,
                        lat = row.lat,
                        lon = row.lon,
                        lines = stopLines,
                        headsigns = heads.take(3),
                        lineHeadsigns = perLineHeads,
                    ),
                )
            }
            return out
        }
    }

    private val STAR_LINE_QUERY_REGEX = Regex("\\bstar\\s+(\\d+)\\b")

    /**
     * "fermata 317", "palina 317": what is written on the pole. The word is in no stop's own name (GTFS of 24/12/2026) and
     * [StopSearchEntry] leaves out GTT's "Fermata N - ", so searched as a word it found nothing.
     */
    private val STOP_WORD_REGEX = Regex("^(fermata|palina)\\s+(?=\\S)")

    internal fun joinStarLineName(lowercaseQuery: String): String =
        STAR_LINE_QUERY_REGEX.replace(lowercaseQuery, "star$1")

    /** "rita" starts a word in "santa rita", not in "santa margherita". */
    private fun startsAWord(text: String, token: String): Boolean {
        var at = text.indexOf(token)
        while (at > 0 && text[at - 1].isLetterOrDigit()) at = text.indexOf(token, at + 1)
        return at >= 0
    }

    enum class StopSearchFilterMode {
        ALL,
        ACTIVE_LINE,
        FAVORITE_LINES,
        NEARBY,
    }

    data class StopSearchOutcome(
        val results: List<StopSearchEntry>,
        val unfilteredMatchCount: Int,
    )

    /**
     * Multi-token stop search supporting stop names, palina numbers, and line numbers together
     * (e.g. `"317"`, `"porta nuova"`, or `"porta nuova 12"`).
     * Uses pre-normalized lowercase fields on [StopSearchEntry] and bounding-box pre-filtering
     * for near-zero GC churn on low-end devices.
     */
    fun searchStops(
        index: List<StopSearchEntry>,
        query: String,
        preferredLine: String,
        userLat: Double? = null,
        userLon: Double? = null,
        limit: Int = 36,
    ): List<StopSearchEntry> = searchStopsWithFilter(
        index = index,
        query = query,
        preferredLine = preferredLine,
        favoriteLines = emptySet(),
        filterMode = StopSearchFilterMode.ALL,
        userLat = userLat,
        userLon = userLon,
        limit = limit,
    ).results

    fun searchStopsWithFilter(
        index: List<StopSearchEntry>,
        query: String,
        preferredLine: String,
        favoriteLines: Set<String> = emptySet(),
        filterMode: StopSearchFilterMode = StopSearchFilterMode.ALL,
        userLat: Double? = null,
        userLon: Double? = null,
        limit: Int = 36,
    ): StopSearchOutcome {
        if (index.isEmpty()) return StopSearchOutcome(emptyList(), 0)
        val normPref = GtfsStaticCsvAndCalendar.normalizeLineKey(preferredLine)
        val normFavs = if (favoriteLines.isEmpty()) {
            emptySet()
        } else {
            favoriteLines.map { GtfsStaticCsvAndCalendar.normalizeLineKey(it) }
                .filter { it.isNotEmpty() }
                .toHashSet()
        }
        // "star 2" is one line name written in two words: joined, or it would be searched as "star" and "2".
        val trimmed = joinStarLineName(com.tobus.data.model.transit.foldForSearch(query).trim()).replaceFirst(STOP_WORD_REGEX, "")

        fun passesFilter(entry: StopSearchEntry): Boolean = when (filterMode) {
            StopSearchFilterMode.ALL -> true
            StopSearchFilterMode.NEARBY -> true
            StopSearchFilterMode.ACTIVE_LINE -> normPref.isEmpty() || normPref in entry.searchLinesUpper
            StopSearchFilterMode.FAVORITE_LINES -> normFavs.isEmpty() || entry.searchLinesUpper.any { it in normFavs }
        }

        if (trimmed.isEmpty()) {
            if (filterMode == StopSearchFilterMode.ACTIVE_LINE && normPref.isNotEmpty()) {
                val matching = ArrayList<Pair<StopSearchEntry, Double>>(64)
                for (entry in index) {
                    if (normPref !in entry.searchLinesUpper) continue
                    val dist = if (userLat != null && userLon != null) {
                        haversineMeters(userLat, userLon, entry.lat, entry.lon)
                    } else {
                        100_000.0
                    }
                    matching.add(entry to dist)
                }
                if (userLat != null && userLon != null) {
                    matching.sortBy { it.second }
                } else {
                    matching.sortBy { it.first.displayName }
                }
                val takeCount = minOf(limit, matching.size)
                val out = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) out.add(matching[i].first)
                return StopSearchOutcome(out, matching.size)
            }
            if (filterMode == StopSearchFilterMode.FAVORITE_LINES && normFavs.isNotEmpty()) {
                val matching = ArrayList<Pair<StopSearchEntry, Double>>(64)
                for (entry in index) {
                    if (entry.searchLinesUpper.none { it in normFavs }) continue
                    val dist = if (userLat != null && userLon != null) {
                        haversineMeters(userLat, userLon, entry.lat, entry.lon)
                    } else {
                        100_000.0
                    }
                    matching.add(entry to dist)
                }
                if (userLat != null && userLon != null) {
                    matching.sortBy { it.second }
                } else {
                    matching.sortBy { it.first.displayName }
                }
                val takeCount = minOf(limit, matching.size)
                val out = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) out.add(matching[i].first)
                return StopSearchOutcome(out, matching.size)
            }
            return if (userLat != null && userLon != null) {
                // Fast bounding-box pre-filter (~2.5 km in Turin ≈ 0.023° lat, 0.033° lon) avoids trig on 90%+ of stops
                val maxLatDelta = 0.024
                val maxLonDelta = 0.034
                val nearby = ArrayList<Pair<StopSearchEntry, Double>>(48)
                for (entry in index) {
                    if (kotlin.math.abs(entry.lat - userLat) > maxLatDelta) continue
                    if (kotlin.math.abs(entry.lon - userLon) > maxLonDelta) continue
                    val dist = haversineMeters(
                        userLat,
                        userLon,
                        entry.lat,
                        entry.lon,
                    )
                    if (dist <= 2_500.0) {
                        nearby.add(entry to dist)
                    }
                }
                nearby.sortBy { it.second }
                val takeCount = minOf(28, nearby.size)
                val res = ArrayList<StopSearchEntry>(takeCount)
                for (i in 0 until takeCount) {
                    res.add(nearby[i].first)
                }
                StopSearchOutcome(res, res.size)
            } else {
                val matching = ArrayList<StopSearchEntry>(64)
                for (entry in index) {
                    if (normPref in entry.searchLinesUpper) {
                        matching.add(entry)
                    }
                }
                matching.sortBy { it.displayName }
                val res = if (matching.size > 24) matching.subList(0, 24).toList() else matching
                StopSearchOutcome(res, res.size)
            }
        }

        // Manual zero-regex whitespace/hash tokenization
        val tokens = ArrayList<String>(4)
        var tokStart = -1
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            val isSep = ch == '#' || ch.isWhitespace()
            if (isSep) {
                if (tokStart >= 0) {
                    tokens.add(trimmed.substring(tokStart, i))
                    tokStart = -1
                }
            } else if (tokStart < 0) {
                tokStart = i
            }
        }
        if (tokStart >= 0) {
            tokens.add(trimmed.substring(tokStart))
        }
        // The dash of a pasted "Fermata 317 - SANTA RITA" is not something to look for
        tokens.removeAll { tok -> tok.none { it.isLetterOrDigit() } }
        if (tokens.isEmpty()) return StopSearchOutcome(emptyList(), 0)
        // Lines are indexed by code, people type what they read at the stop: "13+", "17/", "star2".
        val lineTokens = tokens.map { GtfsStaticCsvAndCalendar.normalizeLineKey(it).lowercase(java.util.Locale.ITALY) }

        data class ScoredStop(val entry: StopSearchEntry, val score: Double, val distMeters: Double)
        val scored = ArrayList<ScoredStop>(64)
        var unfilteredMatches = 0

        for (entry in index) {
            val codeLower = entry.searchCodeLower
            val nameLower = entry.searchNameLower
            val headLower = entry.searchHeadLower
            val linesLower = entry.searchLinesLower

            var allMatch = true
            var score = 0.0
            for (ti in tokens.indices) {
                val tok = tokens[ti]
                var lineExact = false
                for (li in linesLower.indices) {
                    if (linesLower[li] == lineTokens[ti]) {
                        lineExact = true
                        break
                    }
                }
                when {
                    // Never the GTFS stop_id: nobody can read it anywhere, and for 3415 stops out of 7082 it is the
                    // number written on a DIFFERENT stop ("#27" gave Artom, #1018, before the real 27).
                    codeLower == tok -> score += 120.0
                    lineExact -> score += 55.0
                    nameLower.startsWith(tok) -> score += 70.0
                    codeLower.startsWith(tok) -> score += 65.0
                    startsAWord(nameLower, tok) -> score += 62.0
                    // Low enough that the two line bonuses below (18 + 8) never lift it above a whole word
                    nameLower.contains(tok) -> score += 35.0
                    // Found, but worth nothing: "molinette" with line 9 selected gave Carlo Alberto (9 to Ospedale
                    // Molinette) before Molinette itself
                    headLower.contains(tok) -> Unit
                    else -> {
                        allMatch = false
                        break
                    }
                }
            }
            if (!allMatch) continue
            unfilteredMatches++
            if (!passesFilter(entry)) continue
            // The name as typed goes above the bonuses below. Without this 27 stops were cut off by the limit when
            // searched by their own full name ("Chivasso", "Susa").
            if (nameLower == trimmed) score += 60.0 else if (nameLower.startsWith(trimmed)) score += 20.0

            if (normPref.isNotEmpty() && normPref in entry.searchLinesUpper) {
                score += 18.0
            }
            if (normFavs.isNotEmpty() && entry.searchLinesUpper.any { it in normFavs }) {
                score += 8.0
            }
            val dist = if (userLat != null && userLon != null) {
                val d = haversineMeters(
                    userLat,
                    userLon,
                    entry.lat,
                    entry.lon,
                )
                // Gentle proximity bonus (stronger when NEARBY filter is explicitly active)
                val proxWeight = if (filterMode == StopSearchFilterMode.NEARBY) 90.0 else 20.0
                score += (proxWeight * (1.0 - (d / 4_000.0).coerceIn(0.0, 1.0)))
                d
            } else {
                100_000.0
            }
            scored.add(ScoredStop(entry, score, dist))
        }

        if (filterMode == StopSearchFilterMode.NEARBY && userLat != null && userLon != null) {
            scored.sortWith(
                compareBy<ScoredStop> { it.distMeters }
                    .thenByDescending { it.score }
                    .thenBy { it.entry.stopCode },
            )
        } else {
            scored.sortWith(
                compareByDescending<ScoredStop> { it.score }
                    .thenBy { it.distMeters }
                    .thenBy { it.entry.stopCode },
            )
        }
        val takeCount = minOf(limit, scored.size)
        val out = ArrayList<StopSearchEntry>(takeCount)
        for (i in 0 until takeCount) {
            out.add(scored[i].entry)
        }
        return StopSearchOutcome(out, unfilteredMatches)
    }
}
