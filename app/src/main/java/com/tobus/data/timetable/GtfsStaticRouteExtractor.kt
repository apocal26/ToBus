package com.tobus.data.timetable

import com.tobus.core.simplifyPolyline

import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.mergeStopSequences
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Streaming GTFS extractor for street-by-street [RoutePattern] geometries, ordered line stops,
 * and the static GTT line catalog.
 */
internal object GtfsStaticRouteExtractor {

    private class ServicesOfDay(val key: String, val ids: Set<String>)

    @Volatile
    private var lastServicesOfDay: ServicesOfDay? = null

    /**
     * The services running on a day, read once per timetable file: `calendar_dates.txt` has a row per service and day, and
     * reading it again was a fifth of the wait for each line opened for the first time. A new file or a new day reads it again.
     */
    private fun servicesOfDay(zipFile: File, zip: ZipFile, yyyymmdd: Int, dayColumnName: String): Set<String> {
        val key = "${zipFile.path}|${zipFile.lastModified()}|${zipFile.length()}|$yyyymmdd"
        lastServicesOfDay?.takeIf { it.key == key }?.let { return it.ids }
        return GtfsStaticCsvAndCalendar.resolveActiveServiceIds(zip, yyyymmdd, dayColumnName)
            .also { lastServicesOfDay = ServicesOfDay(key, it) }
    }

    fun extractPatternsBatchFromZip(
        zipFile: File,
        targetLines: Set<String>,
        nowMillis: Long = System.currentTimeMillis(),
        activeTripIdsByLine: Map<String, Set<String>> = emptyMap(),
    ): Map<String, List<RoutePattern>> {
        val normalizedTargets = targetLines
            .map { GtfsStaticCsvAndCalendar.normalizeLineKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()
        if (normalizedTargets.isEmpty()) return emptyMap()
        val cleanActiveTripsByLine = HashMap<String, HashSet<String>>(activeTripIdsByLine.size)
        for ((rawLine, trips) in activeTripIdsByLine) {
            val key = GtfsStaticCsvAndCalendar.normalizeLineKey(rawLine)
            if (key in normalizedTargets && trips.isNotEmpty()) {
                val cleaned = trips.map { it.trim().substringAfterLast(":") }.filter { it.isNotEmpty() }.toHashSet()
                if (cleaned.isNotEmpty()) {
                    cleanActiveTripsByLine.getOrPut(key) { HashSet() }.addAll(cleaned)
                }
            }
        }

        return ZipFile(zipFile).use { zip ->
            // Resolve today's active service_ids in Europe/Rome so Sunday/holiday/detour shapes win over weekday shapes!
            val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
            val cal = Calendar.getInstance(romeTz).apply { timeInMillis = nowMillis }
            val todayYyyymmdd = cal.get(Calendar.YEAR) * 10_000 +
                (cal.get(Calendar.MONTH) + 1) * 100 +
                cal.get(Calendar.DAY_OF_MONTH)
            val todayDayCol = GtfsStaticCsvAndCalendar.gtfsDayColumnName(cal.get(Calendar.DAY_OF_WEEK))
            val hasCalendarFiles = zip.getEntry("calendar.txt") != null || zip.getEntry("calendar_dates.txt") != null
            val todayServices = if (hasCalendarFiles) {
                servicesOfDay(zipFile, zip, todayYyyymmdd, todayDayCol)
            } else {
                emptySet()
            }

            // 1. Parse routes.txt ONCE -> map every matching route_id to its target line(s)
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyMap()
            val routeIdToLines = HashMap<String, MutableList<String>>()
            val routeNames = HashMap<String, String>()

            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val headerLine = reader.readLine() ?: return emptyMap()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(headerLine)
                    val idxRouteId = cols["route_id"] ?: return emptyMap()
                    val idxShortName = cols["route_short_name"] ?: -1
                    val idxLongName = cols["route_long_name"] ?: -1

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val routeId = fields.getOrNull(idxRouteId)?.trim().orEmpty()
                            if (routeId.isNotEmpty()) {
                                val shortName = if (idxShortName >= 0) fields.getOrNull(idxShortName)?.trim().orEmpty() else ""
                                val longName = if (idxLongName >= 0) fields.getOrNull(idxLongName)?.trim().orEmpty() else ""
                                for (target in normalizedTargets) {
                                    if (GtfsStaticCsvAndCalendar.matchesTargetLine(routeId, shortName, target)) {
                                        routeIdToLines.getOrPut(routeId) { ArrayList(1) }.add(target)
                                        routeNames[routeId] = longName.ifBlank { "Linea $target" }
                                    }
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }

            if (routeIdToLines.isEmpty()) return emptyMap()

            // 2. Parse trips.txt ONCE -> rank (direction_id, shape_id) per target line
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyMap()
            data class ShapeCandidate(
                val shapeId: String,
                val directionId: Int,
                var liveTripMatches: Int,
                var todayTripCount: Int,
                var tripCount: Int,
                var headsign: String,
                var sampleTripId: String,
                var samplePriority: Int, // 2 = live, 1 = today, 0 = other
            )

            val shapeCandidatesByLine = HashMap<String, HashMap<String, ShapeCandidate>>(normalizedTargets.size)
            val fallbackTripByLineDir = HashMap<String, HashMap<Int, String>>(normalizedTargets.size)
            val hasExplicitDirByLine = HashMap<String, Boolean>(normalizedTargets.size)

            var idxRouteId = -1
            var idxTripId = -1
            var idxServiceId = -1
            var idxDirId = -1
            var idxShapeId = -1
            var idxHeadsign = -1
            var tripsHeaderValid = false
            zip.getInputStream(tripsEntry).use { stream ->
                GtfsStaticCsvAndCalendar.scanCsvMatchingFirstColumn(
                    inputStream = stream,
                    targetColumnName = "route_id",
                    wantedValues = routeIdToLines.keys,
                    bufferSize = 64 * 1024,
                    onHeader = { cols ->
                        idxRouteId = cols["route_id"] ?: -1
                        if (idxRouteId < 0) {
                            false
                        } else {
                            idxTripId = cols["trip_id"] ?: -1
                            idxServiceId = cols["service_id"] ?: -1
                            idxDirId = cols["direction_id"] ?: -1
                            idxShapeId = cols["shape_id"] ?: -1
                            idxHeadsign = cols["trip_headsign"] ?: -1
                            tripsHeaderValid = true
                            true
                        }
                    },
                    onMatchingLine = { line ->
                        val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                        val routeId = fields.getOrNull(idxRouteId)?.trim().orEmpty()
                        val matchedLines = routeIdToLines[routeId] ?: return@scanCsvMatchingFirstColumn
                        val parsedDirId = if (idxDirId >= 0) {
                            fields.getOrNull(idxDirId)?.trim()?.toIntOrNull()
                        } else {
                            null
                        }
                        val dirId = parsedDirId ?: 0
                        val shapeId = if (idxShapeId >= 0) fields.getOrNull(idxShapeId)?.trim().orEmpty() else ""
                        val headsign = if (idxHeadsign >= 0) fields.getOrNull(idxHeadsign)?.trim().orEmpty() else ""
                        val tripId = if (idxTripId >= 0) fields.getOrNull(idxTripId)?.trim().orEmpty() else ""
                        val serviceId = if (idxServiceId >= 0) fields.getOrNull(idxServiceId)?.trim().orEmpty() else ""
                        val isTodayTrip = todayServices.isNotEmpty() && serviceId in todayServices

                        for (target in matchedLines) {
                            if (parsedDirId != null) hasExplicitDirByLine[target] = true
                            val activeTrips = cleanActiveTripsByLine[target]
                            val isLiveTrip = tripId.isNotEmpty() && activeTrips != null && tripId in activeTrips
                            val priority = when {
                                isLiveTrip -> 2
                                isTodayTrip -> 1
                                else -> 0
                            }
                            if (shapeId.isNotEmpty()) {
                                val lineShapes = shapeCandidatesByLine.getOrPut(target) { HashMap() }
                                val key = "$dirId|$shapeId"
                                val existing = lineShapes[key]
                                if (existing != null) {
                                    existing.tripCount++
                                    if (isLiveTrip) existing.liveTripMatches++
                                    if (isTodayTrip) existing.todayTripCount++
                                    if (priority > existing.samplePriority && tripId.isNotBlank()) {
                                        existing.sampleTripId = tripId
                                        existing.samplePriority = priority
                                        if (headsign.isNotBlank()) existing.headsign = headsign
                                    } else {
                                        if (existing.headsign.isBlank() && headsign.isNotBlank()) {
                                            existing.headsign = headsign
                                        }
                                        if (existing.sampleTripId.isBlank() && tripId.isNotBlank()) {
                                            existing.sampleTripId = tripId
                                        }
                                    }
                                } else {
                                    lineShapes[key] = ShapeCandidate(
                                        shapeId = shapeId,
                                        directionId = dirId,
                                        liveTripMatches = if (isLiveTrip) 1 else 0,
                                        todayTripCount = if (isTodayTrip) 1 else 0,
                                        tripCount = 1,
                                        headsign = headsign.ifBlank { routeNames[routeId] ?: "Linea $target" },
                                        sampleTripId = tripId,
                                        samplePriority = priority,
                                    )
                                }
                            } else if (tripId.isNotEmpty()) {
                                val fbMap = fallbackTripByLineDir.getOrPut(target) { HashMap() }
                                if (!fbMap.containsKey(dirId) || isTodayTrip || isLiveTrip) {
                                    fbMap[dirId] = tripId
                                }
                            }
                        }
                    },
                )
            }
            if (!tripsHeaderValid) return emptyMap()

            val shapeRankComparator = compareBy<ShapeCandidate> { it.liveTripMatches }
                .thenBy { it.todayTripCount }
                .thenBy { it.tripCount }

            // Choose winning shapes for EVERY target line
            val chosenShapesByLine = HashMap<String, List<ShapeCandidate>>(normalizedTargets.size)
            val dirByWantedTripId = HashMap<String, Int>()
            val allWantedShapeIds = HashSet<String>()

            for (target in normalizedTargets) {
                val lineShapes = shapeCandidatesByLine[target].orEmpty()
                val hasExplicitDirectionId = hasExplicitDirByLine[target] == true
                val chosen = mutableListOf<ShapeCandidate>()
                val byDir = lineShapes.values.groupBy { it.directionId }
                byDir[0]?.maxWithOrNull(shapeRankComparator)?.let { chosen.add(it) }
                byDir[1]?.maxWithOrNull(shapeRankComparator)?.let { chosen.add(it) }
                if (chosen.isEmpty()) {
                    chosen.addAll(
                        lineShapes.values
                            .sortedWith(shapeRankComparator.reversed())
                            .distinctBy { it.shapeId }
                            .take(2),
                    )
                } else if (chosen.size == 1 && !hasExplicitDirectionId) {
                    val alreadyId = chosen[0].shapeId
                    lineShapes.values
                        .filter { it.shapeId != alreadyId }
                        .maxWithOrNull(shapeRankComparator)
                        ?.let { chosen.add(it.copy(directionId = if (chosen[0].directionId == 0) 1 else 0)) }
                }
                if (chosen.isNotEmpty()) {
                    chosenShapesByLine[target] = chosen
                    for (cand in chosen) {
                        allWantedShapeIds.add(cand.shapeId)
                        if (cand.sampleTripId.isNotBlank()) {
                            dirByWantedTripId[cand.sampleTripId] = cand.directionId.coerceIn(0, 1)
                        }
                    }
                }
                fallbackTripByLineDir[target]?.forEach { (dirId, tripId) ->
                    if (tripId.isNotBlank()) {
                        dirByWantedTripId.putIfAbsent(tripId, dirId.coerceIn(0, 1))
                    }
                }
            }

            // 3. Parse stop_times.txt + stops.txt ONCE for all chosen & fallback sample trips
            val stopsByTripId = if (dirByWantedTripId.isNotEmpty()) {
                extractStopsForTrips(zip, dirByWantedTripId)
            } else {
                emptyMap()
            }

            // 4. Parse shapes.txt ONCE for all chosen shape_ids across all target lines
            val shapesEntry = zip.getEntry("shapes.txt")
            val rawShapePoints = HashMap<String, MutableList<Pair<Int, GeoPoint>>>(allWantedShapeIds.size)
            if (allWantedShapeIds.isNotEmpty() && shapesEntry != null) {
                allWantedShapeIds.forEach { rawShapePoints[it] = ArrayList(256) }
                var idxShapeId = -1
                var idxLat = -1
                var idxLon = -1
                var idxSeq = -1
                var seqFallback = 0
                zip.getInputStream(shapesEntry).use { stream ->
                    GtfsStaticCsvAndCalendar.scanCsvMatchingFirstColumn(
                        inputStream = stream,
                        targetColumnName = "shape_id",
                        wantedValues = allWantedShapeIds,
                        bufferSize = 128 * 1024,
                        onHeader = { cols ->
                            idxShapeId = cols["shape_id"] ?: -1
                            idxLat = cols["shape_pt_lat"] ?: -1
                            idxLon = cols["shape_pt_lon"] ?: -1
                            idxSeq = cols["shape_pt_sequence"] ?: -1
                            idxShapeId >= 0 && idxLat >= 0 && idxLon >= 0
                        },
                        onMatchingLine = { line ->
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val shapeId = fields.getOrNull(idxShapeId)?.trim().orEmpty()
                            val list = rawShapePoints[shapeId] ?: return@scanCsvMatchingFirstColumn
                            val lat = fields.getOrNull(idxLat)?.trim()?.toDoubleOrNull()
                            val lon = fields.getOrNull(idxLon)?.trim()?.toDoubleOrNull()
                            val seq = if (idxSeq >= 0) {
                                fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() ?: seqFallback++
                            } else {
                                seqFallback++
                            }
                            if (lat != null && lon != null && lat in 44.0..46.0 && lon in 6.5..9.0) {
                                list.add(seq to GeoPoint(lat, lon))
                            }
                        },
                    )
                }
            }

            // Assemble RoutePatterns for each target line
            val result = HashMap<String, List<RoutePattern>>(normalizedTargets.size)
            for (target in normalizedTargets) {
                val chosenShapes = chosenShapesByLine[target].orEmpty()
                val patterns = chosenShapes.mapNotNull { cand ->
                    val pts = rawShapePoints[cand.shapeId]
                        ?.sortedBy { it.first }
                        ?.map { it.second }
                        .orEmpty()
                    if (pts.size < 2) {
                        null
                    } else {
                        val simplified = simplifyPolyline(pts, maxPts = 320)
                        val dir = cand.directionId.coerceIn(0, 1)
                        val patternStops = stopsByTripId[cand.sampleTripId].orEmpty()
                        val lastStopName = if (patternStops.size >= 2) {
                            patternStops.lastOrNull()?.name?.trim()
                                ?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() || ch == '#' } }
                        } else {
                            null
                        }
                        val rawHeadsign = cand.headsign.trim()
                        val isGenericName = rawHeadsign.isBlank() ||
                            rawHeadsign.startsWith("Linea ", ignoreCase = true) ||
                            rawHeadsign.contains(" - ") ||
                            com.tobus.data.model.transit.isGenericDirectionLabel(rawHeadsign)
                        val resolvedName = if (!isGenericName) {
                            rawHeadsign
                        } else {
                            lastStopName
                                ?: patternStops.lastOrNull()?.name?.takeIf { it.isNotBlank() }
                                ?: rawHeadsign.ifBlank { "Linea $target" }
                        }
                        RoutePattern(
                            id = "gtfs_${cand.shapeId}",
                            name = resolvedName,
                            directionId = dir,
                            segments = listOf(simplified),
                            stops = patternStops,
                        )
                    }
                }

                if (patterns.isNotEmpty()) {
                    result[target] = patterns
                } else {
                    val fbByDir = fallbackTripByLineDir[target].orEmpty()
                    val fbPatterns = fbByDir.entries.mapNotNull { (dirId, tripId) ->
                        val stops = stopsByTripId[tripId].orEmpty()
                        if (stops.size < 2) {
                            null
                        } else {
                            RoutePattern(
                                id = "gtfs_stops_$tripId",
                                name = stops.lastOrNull()?.name?.takeIf { it.isNotBlank() }
                                    ?: "Linea $target",
                                directionId = dirId.coerceIn(0, 1),
                                segments = listOf(stops.map { GeoPoint(it.lat, it.lon) }),
                                stops = stops,
                            )
                        }
                    }
                    if (fbPatterns.isNotEmpty()) {
                        result[target] = fbPatterns
                    }
                }
            }
            result
        }
    }

    /**
     * Every stop [targetLine] serves in the whole timetable, by direction, each once and in travel order.
     * [extractPatternsBatchFromZip] keeps only today's main path: right for the map, but on 25/12/2026 it left out 3961 of
     * the 16118 line-stop pairs, among them Settembrini, terminus of line 10 on weekdays.
     */
    fun extractLineStopsByDirection(zipFile: File, targetLine: String): Map<Int, List<TransitStop>> {
        val target = GtfsStaticCsvAndCalendar.normalizeLineKey(targetLine)
        if (target.isEmpty()) return emptyMap()
        return ZipFile(zipFile).use { zip ->
            val routeIds = HashSet<String>()
            forEachCsvRow(zip, "routes.txt") { row ->
                val id = row("route_id")
                if (GtfsStaticCsvAndCalendar.matchesTargetLine(id, row("route_short_name"), target)) routeIds.add(id)
            }
            if (routeIds.isEmpty()) return emptyMap()

            // One run for each path is enough: runs with the same shape_id call at the same stops
            class Path(val tripId: String, val directionId: Int, var runs: Int)
            val paths = LinkedHashMap<String, Path>()
            forEachCsvRow(zip, "trips.txt") { row ->
                if (row("route_id") !in routeIds) return@forEachCsvRow
                val tripId = row("trip_id")
                val direction = (row("direction_id").toIntOrNull() ?: 0).coerceIn(0, 1)
                paths.getOrPut("$direction|${row("shape_id").ifEmpty { tripId }}") { Path(tripId, direction, 0) }.runs++
            }
            val stopsByTrip = extractStopsForTrips(zip, paths.values.associate { it.tripId to it.directionId })
            paths.values.groupBy { it.directionId }.mapValues { (_, all) ->
                mergeStopSequences(all.sortedByDescending { it.runs }.map { stopsByTrip[it.tripId].orEmpty() })
            }
        }
    }

    /** Calls [onRow] with a reader of the fields by column name (empty when missing). */
    private fun forEachCsvRow(zip: ZipFile, file: String, onRow: ((String) -> String) -> Unit) {
        val entry = zip.getEntry(file) ?: return
        BufferedReader(InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8), 64 * 1024).use { reader ->
            val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(reader.readLine() ?: return)
            reader.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                onRow { name -> cols[name]?.let { fields.getOrNull(it) }?.trim().orEmpty() }
            }
        }
    }

    private fun extractStopsForTrips(
        zip: ZipFile,
        dirByTrip: Map<String, Int>,
    ): Map<String, List<TransitStop>> {
        val stopTimesEntry = zip.getEntry("stop_times.txt") ?: return emptyMap()
        val stopsEntry = zip.getEntry("stops.txt") ?: return emptyMap()
        val wantedTrips = dirByTrip.keys.toHashSet()
        val tripStops = HashMap<String, MutableList<Pair<Int, String>>>()

        var idxTrip = -1
        var idxStop = -1
        var idxSeq = -1
        var seqFallback = 0
        var stopTimesHeaderValid = false
        zip.getInputStream(stopTimesEntry).use { stream ->
            GtfsStaticCsvAndCalendar.scanCsvMatchingFirstColumn(
                inputStream = stream,
                targetColumnName = "trip_id",
                wantedValues = wantedTrips,
                bufferSize = 128 * 1024,
                onHeader = { cols ->
                    idxTrip = cols["trip_id"] ?: -1
                    idxStop = cols["stop_id"] ?: -1
                    idxSeq = cols["stop_sequence"] ?: -1
                    stopTimesHeaderValid = idxTrip >= 0 && idxStop >= 0
                    stopTimesHeaderValid
                },
                onMatchingLine = { line ->
                    val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                    val tripId = fields.getOrNull(idxTrip)?.trim().orEmpty()
                    if (tripId in wantedTrips) {
                        val stopId = fields.getOrNull(idxStop)?.trim().orEmpty()
                        val seq = if (idxSeq >= 0) {
                            fields.getOrNull(idxSeq)?.trim()?.toIntOrNull() ?: seqFallback++
                        } else {
                            seqFallback++
                        }
                        if (stopId.isNotEmpty()) {
                            tripStops.getOrPut(tripId) { ArrayList() }.add(seq to stopId)
                        }
                    }
                },
            )
        }
        if (!stopTimesHeaderValid) return emptyMap()

        val neededStopIds = tripStops.values.flatten().map { it.second }.toHashSet()
        if (neededStopIds.isEmpty()) return emptyMap()

        data class RawStopMeta(
            val stopId: String,
            val stopCode: String,
            val name: String,
            val lat: Double,
            val lon: Double,
        )

        val stopMeta = HashMap<String, RawStopMeta>(neededStopIds.size)
        zip.getInputStream(stopsEntry).use { stream ->
            BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                val header = reader.readLine() ?: return emptyMap()
                val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                val idxStop = cols["stop_id"] ?: return emptyMap()
                val idxCode = cols["stop_code"] ?: -1
                val idxName = cols["stop_name"] ?: -1
                val idxLat = cols["stop_lat"] ?: return emptyMap()
                val idxLon = cols["stop_lon"] ?: return emptyMap()

                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val quickStop = if (idxStop == 0) {
                            val comma = line.indexOf(',')
                            if (comma > 0) {
                                if (line[0] == '"' && comma >= 2 && line[comma - 1] == '"') {
                                    line.substring(1, comma - 1).trim()
                                } else {
                                    line.substring(0, comma).trim()
                                }
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                        if (quickStop == null || quickStop in neededStopIds) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val stopId = fields.getOrNull(idxStop)?.trim().orEmpty()
                            if (stopId in neededStopIds) {
                                val lat = fields.getOrNull(idxLat)?.trim()?.toDoubleOrNull()
                                val lon = fields.getOrNull(idxLon)?.trim()?.toDoubleOrNull()
                                if (lat != null && lon != null && lat in 44.0..46.0 && lon in 6.5..9.0) {
                                    val code = if (idxCode >= 0) fields.getOrNull(idxCode)?.trim().orEmpty() else ""
                                    val name = if (idxName >= 0) fields.getOrNull(idxName)?.trim().orEmpty() else ""
                                    stopMeta[stopId] = RawStopMeta(
                                        stopId = stopId,
                                        stopCode = code.ifBlank { stopId },
                                        name = name.ifBlank { "Fermata $stopId" },
                                        lat = lat,
                                        lon = lon,
                                    )
                                }
                            }
                        }
                    }
                    line = reader.readLine()
                }
            }
        }

        return tripStops.mapValues { (tripId, seqList) ->
            val dir = dirByTrip[tripId] ?: 0
            seqList.sortedBy { it.first }.mapNotNull { (seq, sid) ->
                val meta = stopMeta[sid] ?: return@mapNotNull null
                TransitStop(
                    stopId = meta.stopId,
                    stopCode = meta.stopCode,
                    name = meta.name,
                    lat = meta.lat,
                    lon = meta.lon,
                    directionId = dir,
                    sequence = seq,
                )
            }
        }
    }

    fun extractAllLineSummariesFromZip(zipFile: File): List<LineSummary> {
        return ZipFile(zipFile).use { zip ->
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyList()
            val rawIdsByLine = HashMap<String, LinkedHashSet<String>>(160)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyList()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxId = cols["route_id"] ?: -1
                    val idxShort = cols["route_short_name"] ?: -1
                    if (idxId < 0 && idxShort < 0) return emptyList()

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val f = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val rawId = if (idxId >= 0) f.getOrNull(idxId)?.trim().orEmpty() else ""
                            val rawShort = if (idxShort >= 0) f.getOrNull(idxShort)?.trim().orEmpty() else ""
                            val candidate = rawShort.ifBlank { rawId }
                            if (candidate.isNotEmpty()) {
                                val normalized = GttIdentifiers.normalizeGttLineCode(candidate)
                                if (normalized.isNotBlank() && normalized != "?") {
                                    val set = rawIdsByLine.getOrPut(normalized) { LinkedHashSet(2) }
                                    if (rawId.isNotEmpty()) set.add(rawId)
                                    if (rawShort.isNotEmpty()) set.add(rawShort)
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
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
        }
    }

    /**
     * Extracts normalized `trip_id -> direction_id` mappings for [targetLine] from `trips.txt`.
     * Only records rows that carry an explicit GTFS `direction_id` (`0` or `1`) — never fabricates
     * synthetic directions when the column is absent or blank.
     */
    fun extractTripDirectionsFromZip(
        zipFile: File,
        targetLine: String,
    ): Map<String, Int> {
        val normTarget = GtfsStaticCsvAndCalendar.normalizeLineKey(targetLine)
        if (normTarget.isEmpty()) return emptyMap()
        return ZipFile(zipFile).use { zip ->
            val routesEntry = zip.getEntry("routes.txt") ?: return emptyMap()
            val tripsEntry = zip.getEntry("trips.txt") ?: return emptyMap()

            val matchingRouteIds = HashSet<String>(4)
            zip.getInputStream(routesEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return emptyMap()
                    val cols = GtfsStaticCsvAndCalendar.parseCsvHeader(header)
                    val idxId = cols["route_id"] ?: -1
                    val idxShort = cols["route_short_name"] ?: -1
                    if (idxId < 0) return emptyMap()

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                            val routeId = fields.getOrNull(idxId)?.trim().orEmpty()
                            val shortName = if (idxShort >= 0) fields.getOrNull(idxShort)?.trim().orEmpty() else ""
                            if (routeId.isNotEmpty() &&
                                (GtfsStaticCsvAndCalendar.normalizeLineKey(shortName) == normTarget ||
                                    GtfsStaticCsvAndCalendar.normalizeLineKey(routeId) == normTarget)
                            ) {
                                matchingRouteIds.add(routeId)
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
            if (matchingRouteIds.isEmpty()) return emptyMap()

            val result = HashMap<String, Int>(256)
            var idxRouteId = -1
            var idxTripId = -1
            var idxDirId = -1
            zip.getInputStream(tripsEntry).use { stream ->
                GtfsStaticCsvAndCalendar.scanCsvMatchingFirstColumn(
                    inputStream = stream,
                    targetColumnName = "route_id",
                    wantedValues = matchingRouteIds,
                    bufferSize = 64 * 1024,
                    onHeader = { cols ->
                        idxRouteId = cols["route_id"] ?: -1
                        idxTripId = cols["trip_id"] ?: -1
                        idxDirId = cols["direction_id"] ?: -1
                        idxRouteId >= 0 && idxTripId >= 0 && idxDirId >= 0
                    },
                    onMatchingLine = { line ->
                        val fields = GtfsStaticCsvAndCalendar.parseCsvLine(line)
                        val routeId = fields.getOrNull(idxRouteId)?.trim().orEmpty()
                        if (routeId !in matchingRouteIds) return@scanCsvMatchingFirstColumn
                        val dirId = fields.getOrNull(idxDirId)?.trim()?.toIntOrNull()
                        if (dirId != 0 && dirId != 1) return@scanCsvMatchingFirstColumn
                        val normTrip = GttIdentifiers.normalizeTripId(fields.getOrNull(idxTripId))
                        if (!normTrip.isNullOrEmpty()) {
                            result[normTrip] = dirId
                        }
                    },
                )
            }
            result
        }
    }
}
