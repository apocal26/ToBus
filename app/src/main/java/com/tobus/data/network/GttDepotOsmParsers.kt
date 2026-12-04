package com.tobus.data.network

import com.tobus.data.model.GeoPoint
import com.tobus.data.model.GttDepot
import com.tobus.data.model.GttFleetAnalyzer
import com.tobus.data.network.MinimalJsonParser.optArray
import com.tobus.data.network.MinimalJsonParser.optString
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos

/**
 * Pure, unit-testable OpenStreetMap parsers & validators for Turin GTT depot compound polygons.
 *
 * Supports both Overpass JSON (`out tags geom;`) and OSM Nominatim GeoJSON (`format=jsonv2&polygon_geojson=1`)
 * while enforcing strict bounding, area, operator, and negative residential/rail filters.
 */
internal object GttDepotOsmParsers {

    internal const val MIN_LAT = 45.010
    internal const val MAX_LAT = 45.155
    internal const val MIN_LON = 7.560
    internal const val MAX_LON = 7.765

    private const val MIN_DEPOT_AREA_SQM = 1_500.0
    private const val MAX_DEPOT_AREA_SQM = 250_000.0
    private const val CANONICAL_NAME_MAX_DIST_METERS = 2_500.0
    private const val UNNAMED_DEPOT_MAX_DIST_METERS = 1_200.0

    internal data class CanonicalDepotSeed(
        val displayName: String,
        val keywords: List<String>,
        val lat: Double,
        val lon: Double,
        val nominatimQueries: List<String> = listOf(displayName),
    )

    internal val CANONICAL_SEEDS = listOf(
        CanonicalDepotSeed(
            displayName = "Deposito Gerbido",
            keywords = listOf("gerbido", "gorini"),
            lat = 45.0393,
            lon = 7.5882,
            nominatimQueries = listOf("Deposito Gerbido", "GTT Gerbido"),
        ),
        CanonicalDepotSeed("Deposito San Paolo", listOf("san paolo", "s. paolo", "trapani", "monginevro"), 45.0642, 7.6328),
        CanonicalDepotSeed("Deposito Venaria", listOf("venaria", "amati"), 45.1321, 7.6254),
        CanonicalDepotSeed(
            displayName = "Deposito Tortona",
            keywords = listOf("tortona", "officina centrale", "officine centrali", "manin"),
            lat = 45.0746,
            lon = 7.7047,
            nominatimQueries = listOf("Deposito Tortona", "GTT Officine Centrali"),
        ),
        CanonicalDepotSeed("Deposito Nizza", listOf("nizza", "bramante", "genova"), 45.0445, 7.6651),
        CanonicalDepotSeed("Deposito Novara", listOf("novara", "regio parco"), 45.0807, 7.6990),
        CanonicalDepotSeed("Deposito Fiochetto", listOf("fiochetto"), 45.0761, 7.6891),
        CanonicalDepotSeed("Deposito Sassi", listOf("sassi", "modena"), 45.0789, 7.7347),
    )

    // Standard explicit way/relation Overpass query (universally compatible across Overpass versions;
    // uses exact city-wide depot tags + tiny ~1km² per-depot bounding boxes with zero slow `around:` scans).
    internal val OVERPASS_DEPOTS_QL: String = buildString {
        append("[out:json][timeout:14];\n(\n")
        append("  way[\"landuse\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"landuse\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"building\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"building\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"public_transport\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"public_transport\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"operator\"=\"GTT\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"operator\"=\"GTT\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        for (seed in CANONICAL_SEEDS) {
            val s = String.format(Locale.US, "%.4f", seed.lat - 0.0045)
            val w = String.format(Locale.US, "%.4f", seed.lon - 0.0065)
            val n = String.format(Locale.US, "%.4f", seed.lat + 0.0045)
            val e = String.format(Locale.US, "%.4f", seed.lon + 0.0065)
            val bb = "$s,$w,$n,$e"
            append("  way[\"landuse\"~\"^(depot|industrial)$\"]($bb);\n")
            append("  relation[\"landuse\"~\"^(depot|industrial)$\"]($bb);\n")
            append("  way[\"name\"~\"Deposito|Rimessa|Stabilimento|Comprensorio|Officin|GTT\",i]($bb);\n")
            append("  relation[\"name\"~\"Deposito|Rimessa|Stabilimento|Comprensorio|Officin|GTT\",i]($bb);\n")
            append("  way[\"operator\"~\"GTT|Gruppo Torinese Trasporti\",i]($bb);\n")
            append("  relation[\"operator\"~\"GTT|Gruppo Torinese Trasporti\",i]($bb);\n")
        }
        append(");\nout tags geom;")
    }

    private val FORBIDDEN_BUILDINGS = setOf(
        "apartments", "residential", "house", "terrace", "detached", "semidetached_house",
        "school", "university", "college", "kindergarten", "church", "cathedral", "chapel",
        "hospital", "clinic", "retail", "supermarket", "hotel", "hostel",
        "office", "stadium", "grandstand",
    )

    private val SOFT_GARAGE_OR_COMMERCIAL_BUILDINGS = setOf(
        "commercial", "parking", "garage", "garages",
    )

    private val FORBIDDEN_LANDUSE = setOf(
        "residential", "retail", "cemetery", "meadow", "grass", "forest",
        "farmland", "allotments", "recreation_ground", "construction", "quarry", "military",
    )

    private val FORBIDDEN_NOMINATIM_CATEGORIES = setOf(
        "highway", "place", "boundary", "waterway", "natural", "leisure", "tourism",
    )

    private val FORBIDDEN_OPERATORS_OR_NAMES = listOf(
        "trenitalia", "rfi", "rete ferroviaria", "ferrovie dello stato", "italo", "sncf",
        "dhl", "amazon", "brt", "bartolini", "gls", "sda", "ups", "fedex", "poste italiane",
        "amiat", "iren", "smat", "stellantis", "fiat", "metro collegno", "metropolitana",
        "smistamento", "scalo merci",
    )

    internal data class ParsedDepotCandidate(
        val canonicalName: String,
        val isOuterLanduse: Boolean,
        val hasExplicitGtt: Boolean,
        val areaSqm: Double,
        val depot: GttDepot,
    )

    private data class PolygonMetrics(
        val areaSqm: Double,
        val centroidLat: Double,
        val centroidLon: Double,
    )

    fun parseOverpassDepotsJson(jsonText: String): List<GttDepot> {
        val root = runCatching { MinimalJsonParser.parseObject(jsonText) }.getOrNull() ?: return emptyList()
        return parseOverpassDepotsRoot(root)
    }

    fun parseOverpassDepotsRoot(root: Map<String, Any?>): List<GttDepot> {
        val elements = root.optArray("elements") ?: return emptyList()
        val candidates = mutableListOf<ParsedDepotCandidate>()

        for (item in elements) {
            val el = item as? Map<*, *> ?: continue
            val type = el.optString("type", "")
            if (type != "way" && type != "relation") continue
            val tags = el["tags"] as? Map<*, *> ?: continue

            val ring = when (type) {
                "way" -> extractClosedWayRing(el.optArray("geometry"))
                "relation" -> extractClosedRelationOuterRing(el.optArray("members"))
                else -> null
            } ?: continue

            val geom = computePolygonMetrics(ring) ?: continue
            if (geom.areaSqm < MIN_DEPOT_AREA_SQM || geom.areaSqm > MAX_DEPOT_AREA_SQM) continue
            if (geom.centroidLat !in MIN_LAT..MAX_LAT || geom.centroidLon !in MIN_LON..MAX_LON) continue

            val candidate = classifyAndValidateCandidate(tags, ring, geom) ?: continue
            candidates.add(candidate)
        }

        return deduplicateCandidates(candidates)
    }

    fun parseNominatimDepotsJson(
        jsonText: String,
        expectedSeed: CanonicalDepotSeed? = null,
    ): List<GttDepot> {
        val items = runCatching { MinimalJsonParser.parseArray(jsonText) }.getOrNull() ?: return emptyList()
        val candidates = mutableListOf<ParsedDepotCandidate>()

        for (item in items) {
            val obj = item as? Map<*, *> ?: continue
            val osmType = obj.optString("osm_type", "").trim().lowercase(Locale.ROOT)
            if (osmType != "way" && osmType != "relation") continue

            val category = obj.optString("category", "").trim().lowercase(Locale.ROOT)
            val osmTagType = obj.optString("type", "").trim().lowercase(Locale.ROOT)
            if (category in FORBIDDEN_NOMINATIM_CATEGORIES) continue

            val displayName = obj.optString("display_name", "").trim()
            val displayLower = displayName.lowercase(Locale.ROOT)
            if (FORBIDDEN_OPERATORS_OR_NAMES.any { displayLower.contains(it) }) continue

            val geojson = obj["geojson"] as? Map<*, *> ?: continue
            val ring = extractGeoJsonOuterRing(geojson) ?: continue
            val geom = computePolygonMetrics(ring) ?: continue
            if (geom.areaSqm < MIN_DEPOT_AREA_SQM || geom.areaSqm > MAX_DEPOT_AREA_SQM) continue
            if (geom.centroidLat !in MIN_LAT..MAX_LAT || geom.centroidLon !in MIN_LON..MAX_LON) continue

            if (expectedSeed != null) {
                val distToSeed = GttFleetAnalyzer.haversineMeters(
                    geom.centroidLat,
                    geom.centroidLon,
                    expectedSeed.lat,
                    expectedSeed.lon,
                )
                if (distToSeed > CANONICAL_NAME_MAX_DIST_METERS) continue
            }

            val mergedTags = LinkedHashMap<String, Any?>()
            val extraTags = obj["extratags"] as? Map<*, *>
            if (extraTags != null) {
                for ((k, v) in extraTags) {
                    val key = (k as? String)?.trim() ?: continue
                    if (key.isNotEmpty() && v != null) {
                        mergedTags[key] = v
                    }
                }
            }
            if (category.isNotEmpty() && osmTagType.isNotEmpty() && !mergedTags.containsKey(category)) {
                mergedTags[category] = osmTagType
            }
            val rawName = obj.optString("name", "").trim()
                .ifEmpty { displayName.substringBefore(',').trim() }
            if (rawName.isNotEmpty() && !mergedTags.containsKey("name")) {
                mergedTags["name"] = rawName
            }

            val candidate = classifyAndValidateCandidate(mergedTags, ring, geom) ?: continue
            if (expectedSeed != null && !candidate.canonicalName.equals(expectedSeed.displayName, ignoreCase = true)) {
                continue
            }
            candidates.add(candidate)
        }

        return deduplicateCandidates(candidates)
    }

    internal fun deduplicateCandidates(candidates: List<ParsedDepotCandidate>): List<GttDepot> {
        if (candidates.isEmpty()) return emptyList()

        // Prefer outer compound landuse polygons and larger enclosures first so inner sheds
        // inside an outer yard are cleanly subsumed.
        val sorted = candidates.sortedWith(
            compareByDescending<ParsedDepotCandidate> { it.isOuterLanduse }
                .thenByDescending { it.areaSqm },
        )

        val selectedByCanonical = LinkedHashMap<String, ParsedDepotCandidate>()
        for (cand in sorted) {
            val key = cand.canonicalName.lowercase(Locale.ROOT)
            if (selectedByCanonical.containsKey(key)) continue
            val nestedInsideExisting = selectedByCanonical.values.any { larger ->
                larger.areaSqm >= cand.areaSqm &&
                    GttFleetAnalyzer.isPointInOrNearPolygon(
                        lat = cand.depot.lat,
                        lon = cand.depot.lon,
                        polygon = larger.depot.polygon,
                        marginMeters = 25.0,
                    )
            }
            if (nestedInsideExisting) continue
            selectedByCanonical[key] = cand
        }

        return selectedByCanonical.values.map { it.depot }
    }

    private fun classifyAndValidateCandidate(
        tags: Map<*, *>,
        ring: List<GeoPoint>,
        geom: PolygonMetrics,
    ): ParsedDepotCandidate? {
        val building = tags.optString("building", "").trim().lowercase(Locale.ROOT)
        val landuse = tags.optString("landuse", "").trim().lowercase(Locale.ROOT)
        val depotTag = tags.optString("depot", "").trim().lowercase(Locale.ROOT)
        val railway = tags.optString("railway", "").trim().lowercase(Locale.ROOT)
        val station = tags.optString("station", "").trim().lowercase(Locale.ROOT)
        val subway = tags.optString("subway", "").trim().lowercase(Locale.ROOT)
        val amenity = tags.optString("amenity", "").trim().lowercase(Locale.ROOT)
        val publicTransport = tags.optString("public_transport", "").trim().lowercase(Locale.ROOT)
        val barrier = tags.optString("barrier", "").trim().lowercase(Locale.ROOT)
        val operator = tags.optString("operator", "").trim()
        val brand = tags.optString("brand", "").trim()
        val network = tags.optString("network", "").trim()
        val rawName = tags.optString("name", "").trim()

        val nameLower = rawName.lowercase(Locale.ROOT)
        val operatorBlob = "$operator $brand $network".lowercase(Locale.ROOT)
        val fullTextBlob = "$nameLower $operatorBlob"

        // 1. Hard negative filters: never allow residential, non-transit, metro, or rail freight yards
        if (building in FORBIDDEN_BUILDINGS) return null
        if (landuse in FORBIDDEN_LANDUSE) return null
        if (railway == "station" || railway == "halt" || railway == "subway_entrance") return null
        if (station == "subway" || subway == "yes") return null
        if (FORBIDDEN_OPERATORS_OR_NAMES.any { fullTextBlob.contains(it) }) return null

        val isBusOrTramDepotTag = depotTag.contains("bus") ||
            depotTag.contains("tram") ||
            depotTag.contains("public_transport") ||
            depotTag.contains("trolleybus")
        val isForbiddenDepotType = depotTag.isNotEmpty() && !isBusOrTramDepotTag && (
            depotTag.contains("train") ||
                depotTag.contains("rail") ||
                depotTag.contains("subway") ||
                depotTag.contains("metro") ||
                depotTag.contains("freight") ||
                depotTag.contains("cargo") ||
                depotTag.contains("fuel") ||
                depotTag.contains("oil") ||
                depotTag.contains("military")
            )
        if (isForbiddenDepotType) return null

        val hasDepotWordInName = nameLower.contains("deposito") ||
            nameLower.contains("stabilimento") ||
            nameLower.contains("rimessa") ||
            nameLower.contains("comprensorio") ||
            nameLower.contains("officina centrale") ||
            nameLower.contains("officine centrali") ||
            nameLower.contains("autoparco") ||
            nameLower.contains("autostazione")

        if ((nameLower.contains("stazione") || nameLower.contains("fermata") || nameLower.contains("parcheggio")) &&
            !hasDepotWordInName
        ) {
            return null
        }

        // 2. Positive transit/depot verification
        val hasExplicitGtt = fullTextBlob.contains("gtt") ||
            fullTextBlob.contains("g.t.t.") ||
            fullTextBlob.contains("gruppo torinese trasporti") ||
            fullTextBlob.contains("atm torino")
        val isExplicitDepotTag = landuse == "depot" ||
            building == "depot" ||
            publicTransport == "depot" ||
            isBusOrTramDepotTag
        if (building in SOFT_GARAGE_OR_COMMERCIAL_BUILDINGS && !(isExplicitDepotTag || (hasExplicitGtt && hasDepotWordInName))) {
            return null
        }
        if (landuse == "commercial" && !(isExplicitDepotTag || (hasExplicitGtt && hasDepotWordInName))) {
            return null
        }

        val hasDepotTag = isExplicitDepotTag ||
            amenity == "bus_station" ||
            publicTransport == "station" ||
            hasDepotWordInName ||
            (
                hasExplicitGtt && (
                    landuse == "industrial" ||
                        building == "industrial" ||
                        building == "warehouse" ||
                        building == "transportation" ||
                        building == "service" ||
                        building == "yes" ||
                        barrier.isNotEmpty() ||
                        nameLower.contains("officin")
                    )
                )
        if (!hasDepotTag) return null

        // 3. Match to canonical Turin GTT depot
        val matchedByName = CANONICAL_SEEDS.firstOrNull { seed ->
            seed.keywords.any { kw -> nameLower.contains(kw) } &&
                GttFleetAnalyzer.haversineMeters(geom.centroidLat, geom.centroidLon, seed.lat, seed.lon) <=
                CANONICAL_NAME_MAX_DIST_METERS
        }

        val matchedByProximity = if (matchedByName == null && (hasExplicitGtt || isExplicitDepotTag)) {
            val maxDist = if (isExplicitDepotTag && !hasExplicitGtt) 600.0 else UNNAMED_DEPOT_MAX_DIST_METERS
            CANONICAL_SEEDS
                .map { seed ->
                    seed to GttFleetAnalyzer.haversineMeters(geom.centroidLat, geom.centroidLon, seed.lat, seed.lon)
                }
                .filter { (_, dist) -> dist <= maxDist }
                .minByOrNull { it.second }
                ?.first
        } else {
            null
        }

        if (nameLower.contains("stabilimento") && !hasExplicitGtt && !isExplicitDepotTag && !nameLower.contains("deposito")) {
            return null
        }

        val resolvedName = when {
            matchedByName != null -> matchedByName.displayName
            matchedByProximity != null -> matchedByProximity.displayName
            hasExplicitGtt && (isExplicitDepotTag || hasDepotWordInName || landuse == "industrial") -> {
                normalizeCustomDepotName(rawName) ?: return null
            }
            else -> return null
        }

        val boundingRadius = ring.maxOf { pt ->
            GttFleetAnalyzer.haversineMeters(geom.centroidLat, geom.centroidLon, pt.lat, pt.lon)
        }.coerceIn(35.0, 480.0)

        return ParsedDepotCandidate(
            canonicalName = resolvedName,
            isOuterLanduse = landuse == "depot" ||
                (building.isEmpty() && (isBusOrTramDepotTag || landuse == "industrial" || barrier.isNotEmpty())),
            hasExplicitGtt = hasExplicitGtt,
            areaSqm = geom.areaSqm,
            depot = GttDepot(
                name = resolvedName,
                lat = geom.centroidLat,
                lon = geom.centroidLon,
                radiusMeters = boundingRadius,
                polygon = ring,
            ),
        )
    }

    private fun normalizeCustomDepotName(rawName: String): String? {
        val cleaned = rawName.trim()
        if (cleaned.isEmpty()) return null
        val lower = cleaned.lowercase(Locale.ROOT)
        if (lower.startsWith("deposito ")) return cleaned
        if (lower.startsWith("stabilimento ")) {
            return "Deposito " + cleaned.removePrefix("Stabilimento ").removePrefix("stabilimento ").trim()
        }
        return cleaned
    }

    private fun extractGeoJsonOuterRing(geojson: Map<*, *>): List<GeoPoint>? {
        val geoType = geojson.optString("type", "")
        val coords = geojson.optArray("coordinates") ?: return null
        return when (geoType) {
            "Polygon" -> extractGeoJsonCoordRing(coords.firstOrNull() as? List<*>)
            "MultiPolygon" -> {
                val rings = coords.mapNotNull { polyAny ->
                    val polyRings = polyAny as? List<*> ?: return@mapNotNull null
                    extractGeoJsonCoordRing(polyRings.firstOrNull() as? List<*>)
                }
                rings.maxByOrNull { ring -> computePolygonMetrics(ring)?.areaSqm ?: 0.0 }
            }
            else -> null
        }
    }

    private fun extractGeoJsonCoordRing(coordList: List<*>?): List<GeoPoint>? {
        if (coordList == null || coordList.size < 4) return null
        val pts = ArrayList<GeoPoint>(coordList.size + 1)
        for (pairAny in coordList) {
            val pair = pairAny as? List<*> ?: continue
            if (pair.size < 2) continue
            // GeoJSON coordinates are [longitude, latitude]
            val lon = pair[0].toFiniteDouble()
            val lat = pair[1].toFiniteDouble()
            if (lat.isFinite() && lon.isFinite()) {
                pts.add(GeoPoint(lat, lon))
            }
        }
        return closeAndCleanRing(pts)
    }

    private fun extractClosedWayRing(geometry: List<Any?>?): List<GeoPoint>? {
        if (geometry == null || geometry.size < 4) return null
        val pts = ArrayList<GeoPoint>(geometry.size + 1)
        for (item in geometry) {
            val node = item as? Map<*, *> ?: continue
            val lat = node.optDouble("lat")
            val lon = node.optDouble("lon")
            if (lat.isFinite() && lon.isFinite()) {
                pts.add(GeoPoint(lat, lon))
            }
        }
        return closeAndCleanRing(pts)
    }

    private fun extractClosedRelationOuterRing(members: List<Any?>?): List<GeoPoint>? {
        if (members == null || members.isEmpty()) return null
        val outerSegments = mutableListOf<List<GeoPoint>>()
        for (item in members) {
            val m = item as? Map<*, *> ?: continue
            if (m.optString("type", "") != "way") continue
            val role = m.optString("role", "")
            if (role.isNotEmpty() && role != "outer") continue
            val geom = m.optArray("geometry") ?: continue
            if (geom.size < 2) continue
            val seg = ArrayList<GeoPoint>(geom.size)
            for (nodeAny in geom) {
                val node = nodeAny as? Map<*, *> ?: continue
                val lat = node.optDouble("lat")
                val lon = node.optDouble("lon")
                if (lat.isFinite() && lon.isFinite()) {
                    seg.add(GeoPoint(lat, lon))
                }
            }
            if (seg.size >= 2) outerSegments.add(seg)
        }
        if (outerSegments.isEmpty()) return null
        if (outerSegments.size == 1) return closeAndCleanRing(outerSegments.first())

        val remaining = outerSegments.toMutableList()
        val closedRings = mutableListOf<List<GeoPoint>>()
        while (remaining.isNotEmpty()) {
            val chain = remaining.removeAt(0).toMutableList()
            var stitched = true
            while (stitched && remaining.isNotEmpty()) {
                stitched = false
                val tail = chain.last()
                var bestIdx = -1
                var bestReverse = false
                var bestDist = 35.0
                for (idx in remaining.indices) {
                    val seg = remaining[idx]
                    val dStart = GttFleetAnalyzer.haversineMeters(tail.lat, tail.lon, seg.first().lat, seg.first().lon)
                    if (dStart < bestDist) {
                        bestDist = dStart
                        bestIdx = idx
                        bestReverse = false
                    }
                    val dEnd = GttFleetAnalyzer.haversineMeters(tail.lat, tail.lon, seg.last().lat, seg.last().lon)
                    if (dEnd < bestDist) {
                        bestDist = dEnd
                        bestIdx = idx
                        bestReverse = true
                    }
                }
                if (bestIdx >= 0) {
                    val nextSeg = remaining.removeAt(bestIdx)
                    val ordered = if (bestReverse) nextSeg.asReversed() else nextSeg
                    chain.addAll(ordered.drop(1))
                    stitched = true
                }
            }
            closeAndCleanRing(chain)?.let { closedRings.add(it) }
        }

        return closedRings.maxByOrNull { ring -> computePolygonMetrics(ring)?.areaSqm ?: 0.0 }
    }

    private fun closeAndCleanRing(raw: List<GeoPoint>): List<GeoPoint>? {
        if (raw.size < 4) return null
        val cleaned = ArrayList<GeoPoint>(raw.size + 1)
        for (pt in raw) {
            val prev = cleaned.lastOrNull()
            if (prev == null ||
                abs(prev.lat - pt.lat) > 1e-7 ||
                abs(prev.lon - pt.lon) > 1e-7
            ) {
                cleaned.add(pt)
            }
        }
        if (cleaned.size < 3) return null
        val first = cleaned.first()
        val last = cleaned.last()
        val closingGap = GttFleetAnalyzer.haversineMeters(first.lat, first.lon, last.lat, last.lon)
        if (closingGap > 40.0) return null
        if (closingGap > 0.2) {
            cleaned.add(first)
        } else {
            cleaned[cleaned.lastIndex] = first
        }
        return if (cleaned.size >= 4) cleaned else null
    }

    private fun computePolygonMetrics(ring: List<GeoPoint>): PolygonMetrics? {
        if (ring.size < 4) return null
        val refLat = ring[0].lat
        val refLon = ring[0].lon
        val mPerDegLat = 110_540.0
        val mPerDegLon = 111_320.0 * cos(Math.toRadians(refLat)).coerceAtLeast(0.2)

        var twiceSignedArea = 0.0
        var cxAcc = 0.0
        var cyAcc = 0.0
        val count = ring.size - 1
        for (i in 0 until count) {
            val p1 = ring[i]
            val p2 = ring[i + 1]
            val x1 = (p1.lon - refLon) * mPerDegLon
            val y1 = (p1.lat - refLat) * mPerDegLat
            val x2 = (p2.lon - refLon) * mPerDegLon
            val y2 = (p2.lat - refLat) * mPerDegLat
            val cross = x1 * y2 - x2 * y1
            twiceSignedArea += cross
            cxAcc += (x1 + x2) * cross
            cyAcc += (y1 + y2) * cross
        }
        val areaSqm = abs(twiceSignedArea) * 0.5
        if (!areaSqm.isFinite() || areaSqm < 1.0) return null

        val (cLat, cLon) = if (abs(twiceSignedArea) > 1e-3) {
            val cx = cxAcc / (3.0 * twiceSignedArea)
            val cy = cyAcc / (3.0 * twiceSignedArea)
            val candLat = refLat + (cy / mPerDegLat)
            val candLon = refLon + (cx / mPerDegLon)
            if (candLat.isFinite() && candLon.isFinite()) {
                candLat to candLon
            } else {
                ring.take(count).map { it.lat }.average() to ring.take(count).map { it.lon }.average()
            }
        } else {
            ring.take(count).map { it.lat }.average() to ring.take(count).map { it.lon }.average()
        }

        return PolygonMetrics(
            areaSqm = areaSqm,
            centroidLat = cLat,
            centroidLon = cLon,
        )
    }

    internal fun Map<*, *>.optDouble(key: String): Double = this[key].toFiniteDouble()

    internal fun Any?.toFiniteDouble(): Double = when (this) {
        is Number -> this.toDouble().takeIf { it.isFinite() } ?: Double.NaN
        is String -> this.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: Double.NaN
        else -> Double.NaN
    }
}
