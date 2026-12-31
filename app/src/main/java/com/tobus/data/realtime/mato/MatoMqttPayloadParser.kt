package com.tobus.data.realtime.mato

import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Universal payload parser for 5T / Muoversi a Torino (MaTO) `/scre` MQTT vehicle messages.
 * Supports GZIP-compressed frames, 5T native positional arrays, Digitransit HFP JSON, GeoJSON,
 * nested 1/2-level vehicle maps, delimited ASCII text, and binary GTFS-RT protobuf fallbacks.
 */
internal object MatoMqttPayloadParser {

    private val TOPIC_NON_ROUTE_SEGMENTS = setOf(
        "5t", "gtt", "mato", "scre", "map", "eta", "vp", "bus", "tram", "metro",
        "rail", "train", "all", "vehicles", "vehicle", "positions", "position", "pos",
        "live", "realtime", "rt", "gtfs", "gtfsrt", "hfp", "journey", "ongoing",
        "torino", "turin", "piemonte", "to", "api", "ws", "mqtt", "feed", "data",
        "v1", "v2", "v3", "v4", "v5", "s1", "s2",
    )

    private val KNOWN_ALPHA_LINES = setOf(
        "BLU", "DORA", "STAR", "METRO", "VENARIA", "RIVOLI", "SUPERGA",
    )

    private data class TopicMeta(
        val routeId: String? = null,
        val directionId: Int? = null,
        val vehicleId: String? = null,
        val tripId: String? = null,
        val nextStopId: String? = null,
    )

    fun parseMatoMessage(
        topic: String,
        payload: ByteArray,
        nowMillis: Long = System.currentTimeMillis(),
        isRetained: Boolean = false,
    ): List<BusVehicle> {
        val parsed = parseMatoMessageRaw(topic, payload, nowMillis)
        return if (!isRetained || parsed.isEmpty()) {
            parsed
        } else {
            parsed.map { it.copy(isMqttRetained = true) }
        }
    }

    private fun parseMatoMessageRaw(
        topic: String,
        payload: ByteArray,
        nowMillis: Long,
    ): List<BusVehicle> {
        if (payload.isEmpty()) return emptyList()
        val effectivePayload = if (
            payload.size >= 2 &&
            (payload[0].toInt() and 0xFF) == 0x1F &&
            (payload[1].toInt() and 0xFF) == 0x8B
        ) {
            runCatching {
                GZIPInputStream(ByteArrayInputStream(payload)).use { gzip ->
                    val maxBytes = 1_048_576
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = gzip.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) return emptyList()
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
            }.getOrDefault(payload)
        } else {
            payload
        }
        if (effectivePayload.isEmpty()) return emptyList()

        val firstNonSpace = effectivePayload.firstOrNull {
            it != ' '.code.toByte() &&
                it != '\n'.code.toByte() &&
                it != '\r'.code.toByte() &&
                it != '\t'.code.toByte()
        } ?: return emptyList()

        if (firstNonSpace == '{'.code.toByte() || firstNonSpace == '['.code.toByte()) {
            val text = String(effectivePayload, StandardCharsets.UTF_8)
            val jsonVehicles = parseMatoJsonRoot(topic, text, nowMillis)
            if (jsonVehicles.isNotEmpty()) return jsonVehicles
        }

        // Fallback 1: plain-text CSV/delimited position line (e.g. "9037,12U,45.0703,7.6869,180")
        if (isLikelyAsciiText(effectivePayload)) {
            val text = String(effectivePayload, StandardCharsets.UTF_8).trim()
            val csvVehicles = parseDelimitedTextPayload(topic, text, nowMillis)
            if (csvVehicles.isNotEmpty()) return csvVehicles
        }

        // Fallback 2: binary GTFS-RT protobuf (FeedMessage, bare FeedEntity, or bare VehiclePosition)
        val topicMeta = extractTopicMetadata(topic.trim('/').split('/').filter { it.isNotBlank() })
        return runCatching {
            GtfsRtProtobufParser.parseSingleVehicleMessage(
                bytes = effectivePayload,
                fallbackRouteId = topicMeta.routeId,
                fallbackVehicleId = topicMeta.vehicleId,
                sourceName = "MaTO Live",
                fetchedAtMillis = nowMillis,
            )
        }.getOrDefault(emptyList())
    }

    private fun isLikelyAsciiText(bytes: ByteArray): Boolean {
        val limit = bytes.size.coerceAtMost(96)
        for (i in 0 until limit) {
            val b = bytes[i].toInt() and 0xFF
            if (b != 9 && b != 10 && b != 13 && (b < 32 || b > 126)) return false
        }
        return true
    }

    private fun parseDelimitedTextPayload(
        topic: String,
        text: String,
        nowMillis: Long,
    ): List<BusVehicle> {
        if (text.length < 8) return emptyList()
        val topicMeta = extractTopicMetadata(topic.trim('/').split('/').filter { it.isNotBlank() })
        val out = mutableListOf<BusVehicle>()
        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val delim = when {
                line.contains(';') -> ';'
                line.contains('|') -> '|'
                line.contains(',') -> ','
                else -> continue
            }
            val tokens = line.split(delim).map { it.trim().trim('"', '[', ']') }
            if (tokens.size < 2) continue
            var lat: Double? = null
            var lon: Double? = null
            var latIdx = -1
            var lonIdx = -1
            tokens.forEachIndexed { idx, tok ->
                val d = tok.toDoubleOrNull() ?: return@forEachIndexed
                if (lat == null && d in 44.0..46.5) {
                    lat = d
                    latIdx = idx
                } else if (lon == null && d in 6.5..9.0) {
                    lon = d
                    lonIdx = idx
                }
            }
            val fLat = lat ?: continue
            val fLon = lon ?: continue
            val nonCoord = tokens.filterIndexed { idx, s ->
                idx != latIdx && idx != lonIdx && s.isNotBlank()
            }
            val route = topicMeta.routeId
                ?: nonCoord.firstOrNull { isPlausibleRouteToken(it) }
                ?: continue
            val normRoute = GtfsRtProtobufParser.normalizeGttLineCode(route)
            if (normRoute == "?" || normRoute.isBlank()) continue
            val rawVehId = topicMeta.vehicleId
                ?: nonCoord.firstOrNull { !it.equals(route, ignoreCase = true) && it.any(Char::isDigit) }
                ?: continue
            val vehId = GtfsRtProtobufParser.canonicalFleetId(rawVehId)
            if (vehId.isEmpty()) continue
            val normTripId = GtfsRtProtobufParser.normalizeTripId(topicMeta.tripId)
            val heading = nonCoord
                .mapNotNull { it.toFloatOrNull() }
                .firstOrNull { it in 0f..360f && it.toString() != vehId }
            out.add(
                BusVehicle(
                    entityId = "mato_${vehId}_$normRoute",
                    vehicleId = vehId,
                    label = vehId,
                    rawRouteId = route.trim().uppercase(),
                    lineCode = normRoute,
                    tripId = normTripId,
                    directionId = topicMeta.directionId,
                    latitude = fLat,
                    longitude = fLon,
                    bearing = heading,
                    speedKmh = null,
                    timestampSeconds = nowMillis / 1000L,
                    stopId = topicMeta.nextStopId,
                    status = VehicleStopStatus.IN_TRANSIT_TO,
                    sourceName = "MaTO Live",
                    contributingSources = setOf("MaTO Live"),
                    nextStopId = topicMeta.nextStopId,
                    fetchedAtMillis = nowMillis,
                    hasExplicitTimestamp = false,
                ),
            )
        }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseMatoJsonRoot(
        topic: String,
        jsonText: String,
        nowMillis: Long,
    ): List<BusVehicle> {
        val parsed = MatoSimpleJsonParser(jsonText).parseValue() ?: return emptyList()
        val topicMeta = extractTopicMetadata(topic.trim('/').split('/').filter { it.isNotBlank() })

        return when (parsed) {
            is List<*> -> parseJsonList(parsed, topicMeta, null, nowMillis)
            is Map<*, *> -> parseJsonMap(parsed as Map<String, Any?>, topicMeta, null, nowMillis)
            else -> emptyList()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseJsonList(
        list: List<*>,
        topicMeta: TopicMeta,
        routeHint: String?,
        nowMillis: Long,
    ): List<BusVehicle> {
        parse5tPositionalArray(
            list = list,
            topicMeta = topicMeta,
            keyedVehicleHint = null,
            routeHint = routeHint,
            nowMillis = nowMillis,
        )?.let { return listOf(it) }

        val out = mutableListOf<BusVehicle>()
        for (item in list) {
            when (item) {
                is Map<*, *> -> {
                    buildVehicleFromJsonMap(
                        root = item as Map<String, Any?>,
                        topicMeta = topicMeta,
                        keyedVehicleHint = null,
                        routeHint = routeHint,
                        nowMillis = nowMillis,
                    )?.let { out.add(it) }
                }
                is List<*> -> {
                    val posVehicle = parse5tPositionalArray(
                        list = item,
                        topicMeta = topicMeta,
                        keyedVehicleHint = null,
                        routeHint = routeHint,
                        nowMillis = nowMillis,
                    )
                    if (posVehicle != null) {
                        out.add(posVehicle)
                    } else {
                        val joined = item.joinToString(",") { it?.toString().orEmpty() }
                        out.addAll(parseDelimitedTextPayload("", joined, nowMillis))
                    }
                }
            }
        }
        return out
    }

    private fun parse5tPositionalArray(
        list: List<*>,
        topicMeta: TopicMeta,
        keyedVehicleHint: String?,
        routeHint: String?,
        nowMillis: Long,
    ): BusVehicle? {
        if (list.size < 2) return null
        if (list[0] is Map<*, *> || list[0] is List<*>) return null

        var coordStart = -1
        var lat = Double.NaN
        var lon = Double.NaN
        val maxStart = (list.size - 2).coerceAtMost(2)
        for (i in 0..maxStart) {
            val a = list[i]?.takeUnless { it is Boolean }?.toString()?.trim()?.toDoubleOrNull()
            val b = list[i + 1]?.takeUnless { it is Boolean }?.toString()?.trim()?.toDoubleOrNull()
            if (a == null || b == null || !a.isFinite() || !b.isFinite()) continue
            when {
                a in 44.0..46.5 && b in 6.5..9.0 -> {
                    lat = a
                    lon = b
                    coordStart = i
                    break
                }
                b in 44.0..46.5 && a in 6.5..9.0 -> {
                    lon = a
                    lat = b
                    coordStart = i
                    break
                }
            }
        }
        if (coordStart < 0) return null

        val leadingTokens = (0 until coordStart)
            .mapNotNull { list[it]?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() && !s.equals("null", ignoreCase = true) } }
        val leadingRoute = leadingTokens.firstOrNull { isPlausibleRouteToken(it) }
        val leadingVeh = leadingTokens.firstOrNull { !it.equals(leadingRoute, ignoreCase = true) && it.any(Char::isDigit) }

        fun doubleAt(offset: Int): Double? {
            val raw = list.getOrNull(coordStart + offset) ?: return null
            if (raw is Boolean || raw is Map<*, *> || raw is List<*>) return null
            return raw.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        }

        fun cleanStrAt(offset: Int): String? {
            val raw = list.getOrNull(coordStart + offset) ?: return null
            if (raw is Boolean || raw is Map<*, *> || raw is List<*>) return null
            val s = raw.toString().trim()
            if (s.isEmpty() || s.equals("null", ignoreCase = true) || s == "-1") return null
            return s
        }

        val heading = doubleAt(2)?.toFloat()?.takeIf { it in 0f..360f }
        val speedKmh = doubleAt(3)?.toFloat()?.takeIf { it in 0f..150f }
        val tripId = GtfsRtProtobufParser.normalizeTripId(cleanStrAt(4))
            ?: GtfsRtProtobufParser.normalizeTripId(topicMeta.tripId)

        val directRaw = list.getOrNull(coordStart + 5)
        val dirId = when (directRaw) {
            is Boolean -> if (directRaw) 1 else 0
            else -> doubleAt(5)?.toInt()?.let { raw ->
                when (raw) {
                    0, 1 -> raw
                    2 -> 1
                    else -> null
                }
            }
        } ?: topicMeta.directionId

        val nextStop = cleanStrAt(6)
            ?.substringAfterLast(":")
            ?.takeIf { it.isNotBlank() && it != "0" }
            ?: topicMeta.nextStopId

        val rawRoute = routeHint?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: topicMeta.routeId
            ?: leadingRoute?.substringAfterLast(":")
            ?: extractRouteFromTripId(tripId)
            ?: return null
        val normalizedLine = GtfsRtProtobufParser.normalizeGttLineCode(rawRoute)
        if (normalizedLine == "?" || normalizedLine.isBlank()) return null

        val rawVehId = keyedVehicleHint?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: topicMeta.vehicleId
            ?: leadingVeh?.substringAfterLast(":")
            ?: tripId?.takeIf { it.isNotBlank() }
            ?: return null
        val cleanVehId = GtfsRtProtobufParser.canonicalFleetId(rawVehId)
        if (cleanVehId.isEmpty()) return null

        val nowSec = nowMillis / 1000L
        val explicitTs = doubleAt(7)?.toLong()?.let { raw ->
            val sec = if (raw > 1_000_000_000_000L) raw / 1000L else raw
            sec.takeIf { it in 1_600_000_000L..(nowSec + 120L) }
        }

        return BusVehicle(
            entityId = "mato_${cleanVehId}_$normalizedLine",
            vehicleId = cleanVehId,
            label = cleanVehId,
            rawRouteId = rawRoute.trim().uppercase(),
            lineCode = normalizedLine,
            tripId = tripId,
            directionId = dirId,
            latitude = lat,
            longitude = lon,
            bearing = heading,
            speedKmh = speedKmh,
            timestampSeconds = explicitTs ?: nowSec,
            stopId = nextStop,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            nextStopId = nextStop,
            fetchedAtMillis = nowMillis,
            hasExplicitTimestamp = explicitTs != null,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseJsonMap(
        root: Map<String, Any?>,
        topicMeta: TopicMeta,
        routeHint: String?,
        nowMillis: Long,
    ): List<BusVehicle> {
        val listEnvelopeKeys = listOf("features", "vehicles", "positions", "buses", "entities", "data", "items", "list", "payload")
        for (envKey in listEnvelopeKeys) {
            val value = root[envKey] ?: continue
            when (value) {
                is List<*> -> {
                    val listRes = parseJsonList(value, topicMeta, routeHint, nowMillis)
                    if (listRes.isNotEmpty()) return listRes
                }
                is Map<*, *> -> {
                    val mapRes = parseJsonMap(value as Map<String, Any?>, topicMeta, routeHint, nowMillis)
                    if (mapRes.isNotEmpty()) return mapRes
                }
            }
        }

        buildVehicleFromJsonMap(root, topicMeta, null, routeHint, nowMillis)?.let { return listOf(it) }

        val keyedOut = mutableListOf<BusVehicle>()
        for ((k, v) in root) {
            when (v) {
                is Map<*, *> -> {
                    val subMap = v as Map<String, Any?>
                    val direct = buildVehicleFromJsonMap(subMap, topicMeta, k, routeHint, nowMillis)
                    if (direct != null) {
                        keyedOut.add(direct)
                    } else if (isPlausibleRouteToken(k)) {
                        for ((innerKey, innerVal) in subMap) {
                            when (innerVal) {
                                is Map<*, *> -> buildVehicleFromJsonMap(
                                    root = innerVal as Map<String, Any?>,
                                    topicMeta = topicMeta,
                                    keyedVehicleHint = innerKey,
                                    routeHint = k,
                                    nowMillis = nowMillis,
                                )?.let { keyedOut.add(it) }
                                is List<*> -> parse5tPositionalArray(
                                    list = innerVal,
                                    topicMeta = topicMeta,
                                    keyedVehicleHint = innerKey,
                                    routeHint = k,
                                    nowMillis = nowMillis,
                                )?.let { keyedOut.add(it) }
                            }
                        }
                    }
                }
                is List<*> -> {
                    val directPos = parse5tPositionalArray(
                        list = v,
                        topicMeta = topicMeta,
                        keyedVehicleHint = k,
                        routeHint = routeHint,
                        nowMillis = nowMillis,
                    )
                    if (directPos != null) {
                        keyedOut.add(directPos)
                    } else if (isPlausibleRouteToken(k)) {
                        keyedOut.addAll(parseJsonList(v, topicMeta, k, nowMillis))
                    }
                }
            }
        }
        return keyedOut
    }

    @Suppress("UNCHECKED_CAST")
    private fun buildVehicleFromJsonMap(
        root: Map<String, Any?>,
        topicMeta: TopicMeta,
        keyedVehicleHint: String?,
        routeHint: String?,
        nowMillis: Long,
    ): BusVehicle? {
        val fields = LinkedHashMap<String, String>()
        fun collect(map: Map<String, Any?>, allowOverwrite: Boolean = true) {
            for ((k, v) in map) {
                if (v != null && v !is Map<*, *> && v !is List<*>) {
                    val lower = k.lowercase(Locale.ROOT)
                    if (allowOverwrite || !fields.containsKey(lower)) {
                        fields[lower] = v.toString()
                    }
                }
            }
        }
        collect(root)
        for (nestedKey in listOf("properties", "VP", "vp", "vehicle", "position", "pos", "location", "loc", "coord", "coords", "data", "payload")) {
            (root[nestedKey] as? Map<String, Any?>)?.let { collect(it) }
        }
        val nestedTrip = root["trip"] as? Map<String, Any?>
        val nestedTripId = nestedTrip?.let {
            (it["gtfsId"] ?: it["tripId"] ?: it["trip_id"] ?: it["id"])?.toString()
        }
        val nestedRoute = root["route"] as? Map<String, Any?>
        val nestedRouteId = nestedRoute?.let {
            (it["shortName"] ?: it["short_name"] ?: it["gtfsId"] ?: it["id"] ?: it["name"])?.toString()
        }

        var geoLat: Double? = null
        var geoLon: Double? = null
        val coordArray = ((root["geometry"] as? Map<String, Any?>)?.get("coordinates") as? List<*>)
            ?: (root["coordinates"] as? List<*>)
            ?: (root["coords"] as? List<*>)
            ?: (root["position"] as? List<*>)
            ?: (root["pos"] as? List<*>)
            ?: (root["location"] as? List<*>)
        if (coordArray != null && coordArray.size >= 2) {
            val c0 = coordArray[0]?.toString()?.toDoubleOrNull()
            val c1 = coordArray[1]?.toString()?.toDoubleOrNull()
            if (c0 != null && c1 != null) {
                when {
                    c0 in 44.0..46.5 && c1 in 6.5..9.0 -> {
                        geoLat = c0
                        geoLon = c1
                    }
                    c1 in 44.0..46.5 && c0 in 6.5..9.0 -> {
                        geoLon = c0
                        geoLat = c1
                    }
                }
            }
        }

        val lat = MatoSimpleJsonParser.readDouble(fields, "latitude", "lat", "latitudine", "y") ?: geoLat ?: return null
        val lon = MatoSimpleJsonParser.readDouble(fields, "longitude", "lon", "long", "lng", "longitudine", "x") ?: geoLon ?: return null
        if (!lat.isFinite() || !lon.isFinite() || lat !in 44.0..46.5 || lon !in 6.5..9.0) return null

        val tripId = GtfsRtProtobufParser.normalizeTripId(
            MatoSimpleJsonParser.readString(fields, "tripid", "trip_id", "trip", "corsa", "journeyid")
                ?: nestedTripId
                ?: topicMeta.tripId,
        )

        val rawRoute = MatoSimpleJsonParser.readString(
            fields,
            "line",
            "linea",
            "linecode",
            "line_code",
            "lineid",
            "line_id",
            "codlinea",
            "codicelinea",
            "numlinea",
            "route",
            "routeid",
            "route_id",
            "routeshortname",
            "route_short_name",
            "routename",
            "desi",
            "shortname",
            "l",
        )?.substringAfterLast(":")
            ?: nestedRouteId?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: routeHint?.substringAfterLast(":")?.takeIf { it.isNotBlank() }
            ?: topicMeta.routeId
            ?: extractRouteFromTripId(tripId)
            ?: return null
        val normalizedLine = GtfsRtProtobufParser.normalizeGttLineCode(rawRoute)
        if (normalizedLine == "?" || normalizedLine.isBlank()) return null

        val rawVehId = MatoSimpleJsonParser.readString(
            fields,
            "veh",
            "vehicleid",
            "vehicle_id",
            "num",
            "id",
            "label",
            "vehicle",
            "matr",
            "matricola",
            "vid",
            "bus",
            "busid",
            "bus_id",
            "fleet",
            "fleetid",
            "code",
            "plate",
            "v",
        )?.substringAfterLast(":")
            ?: keyedVehicleHint?.substringAfterLast(":")
            ?: topicMeta.vehicleId
            ?: tripId?.takeIf { it.isNotBlank() }
            ?: return null
        val cleanVehId = GtfsRtProtobufParser.canonicalFleetId(rawVehId)
        if (cleanVehId.isEmpty()) return null

        val bearing = MatoSimpleJsonParser.readDouble(fields, "heading", "bearing", "hdg", "dir_deg", "angle", "course", "orientamento")
            ?.toFloat()
            ?.takeIf { it.isFinite() && it >= 0f && it <= 360f }

        val rawSpeed = MatoSimpleJsonParser.readDouble(fields, "speed", "spd", "velocita")
        val speedKmh = rawSpeed?.toFloat()?.takeIf { it.isFinite() && it >= 0f }?.let { s ->
            if (fields.containsKey("spd") && s <= 25f) s * 3.6f else s
        }

        val dirId = MatoSimpleJsonParser.readInt(fields, "direct", "directionid", "direction_id", "direction", "dir", "verso")
            ?.let { raw ->
                when (raw) {
                    0, 1 -> raw
                    2 -> 1
                    else -> null
                }
            }
            ?: topicMeta.directionId

        val nextStop = MatoSimpleJsonParser.readString(fields, "nextstop", "next_stop", "stop", "stopid", "stop_id", "fermata", "prossimafermata")
            ?.substringAfterLast(":")
            ?: topicMeta.nextStopId

        val explicitTs = MatoSimpleJsonParser.parseExplicitTimestampSeconds(fields, nowMillis)
        val tsSeconds = explicitTs ?: (nowMillis / 1000L)

        return BusVehicle(
            entityId = "mato_${cleanVehId}_$normalizedLine",
            vehicleId = cleanVehId,
            label = cleanVehId,
            rawRouteId = rawRoute.trim().uppercase(),
            lineCode = normalizedLine,
            tripId = tripId,
            directionId = dirId,
            latitude = lat,
            longitude = lon,
            bearing = bearing,
            speedKmh = speedKmh,
            timestampSeconds = tsSeconds,
            stopId = nextStop,
            status = VehicleStopStatus.IN_TRANSIT_TO,
            sourceName = "MaTO Live",
            contributingSources = setOf("MaTO Live"),
            nextStopId = nextStop,
            fetchedAtMillis = nowMillis,
            hasExplicitTimestamp = explicitTs != null,
        )
    }

    private fun isPlausibleRouteToken(raw: String): Boolean {
        val clean = raw.substringAfterLast(":").trim()
        if (clean.isEmpty() || clean.length > 8) return false
        val lower = clean.lowercase(Locale.ROOT)
        if (lower in TOPIC_NON_ROUTE_SEGMENTS) return false
        if (clean.uppercase(Locale.ROOT) in KNOWN_ALPHA_LINES) return true
        if (lower.startsWith("v") && lower.drop(1).all { it.isDigit() }) return false
        if (clean.length >= 4 && clean.all { it.isDigit() }) return false
        return clean.length in 1..6 && clean.any { it.isDigit() }
    }

    private fun extractRouteFromTripId(tripId: String?): String? {
        if (tripId.isNullOrBlank()) return null
        val clean = tripId.substringAfterLast(":").trim()
        val prefix = clean.substringBefore("_").substringBefore("-").trim()
        return prefix.takeIf { prefix != clean && isPlausibleRouteToken(it) }
    }

    private fun extractTopicMetadata(parts: List<String>): TopicMeta {
        if (parts.isEmpty()) return TopicMeta()
        if (parts.size >= 6 && parts[0].equals("gtfsrt", ignoreCase = true) && parts[1].equals("vp", ignoreCase = true)) {
            return TopicMeta(
                routeId = parts.getOrNull(5)?.substringAfterLast(":")?.takeIf { it.isNotBlank() && it != "+" },
                directionId = parts.getOrNull(6)?.toIntOrNull()?.takeIf { it == 0 || it == 1 },
                tripId = parts.getOrNull(8)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
                nextStopId = parts.getOrNull(9)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
                vehicleId = parts.getOrNull(11)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
            )
        }
        if (parts.size >= 10 && parts[0].equals("hfp", ignoreCase = true)) {
            val rawDir = parts.getOrNull(9)?.toIntOrNull()
            return TopicMeta(
                vehicleId = parts.getOrNull(7)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
                routeId = parts.getOrNull(8)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
                directionId = when (rawDir) {
                    0, 1 -> rawDir
                    2 -> 1
                    else -> null
                },
                nextStopId = parts.getOrNull(12)?.substringAfterLast(":")?.takeIf { it.isNotBlank() },
            )
        }
        val routeIdx = parts.indexOfFirst { seg -> isPlausibleRouteToken(seg) }
        if (routeIdx >= 0) {
            val routeId = parts[routeIdx].substringAfterLast(":")
            val tail = parts.subList(routeIdx + 1, parts.size)
            return when (tail.size) {
                0 -> {
                    val prevVeh = if (routeIdx > 0) {
                        val prev = parts[routeIdx - 1].substringAfterLast(":")
                        prev.takeIf {
                            it.lowercase(Locale.ROOT) !in TOPIC_NON_ROUTE_SEGMENTS && it.any(Char::isDigit)
                        }
                    } else {
                        null
                    }
                    TopicMeta(routeId = routeId, vehicleId = prevVeh)
                }
                1 -> TopicMeta(routeId = routeId, vehicleId = tail[0].substringAfterLast(":"))
                else -> {
                    val firstTailInt = tail[0].toIntOrNull()
                    if (firstTailInt != null && firstTailInt in 0..2) {
                        TopicMeta(
                            routeId = routeId,
                            directionId = if (firstTailInt == 2) 1 else firstTailInt,
                            vehicleId = tail[1].substringAfterLast(":"),
                        )
                    } else {
                        val vehSeg = tail.lastOrNull { seg ->
                            val c = seg.substringAfterLast(":")
                            c.length in 2..6 && c.any(Char::isDigit)
                        } ?: tail.last()
                        TopicMeta(
                            routeId = routeId,
                            vehicleId = vehSeg.substringAfterLast(":"),
                        )
                    }
                }
            }
        }
        val significant = parts.filter { seg ->
            seg.substringAfterLast(":").lowercase(Locale.ROOT) !in TOPIC_NON_ROUTE_SEGMENTS
        }
        if (significant.size >= 2) {
            return TopicMeta(
                routeId = significant[0].substringAfterLast(":"),
                vehicleId = significant[1].substringAfterLast(":"),
            )
        }
        return TopicMeta()
    }
}
