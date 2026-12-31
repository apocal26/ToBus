package com.tobus.data.depots

import com.tobus.core.MinimalJsonParser
import com.tobus.core.MinimalJsonParser.optArray
import com.tobus.core.MinimalJsonParser.optString
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.GeoPoint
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

    private const val MIN_DEPOT_AREA_SQM = 900.0
    private const val MAX_DEPOT_AREA_SQM = 250_000.0
    private const val CANONICAL_NAME_MAX_DIST_METERS = 2_500.0
    private const val UNNAMED_DEPOT_MAX_DIST_METERS = 1_200.0
    private const val POI_NODE_POLYGON_MARGIN_METERS = 20.0

    internal data class CanonicalDepotSeed(
        val displayName: String,
        val keywords: List<String>,
        val lat: Double,
        val lon: Double,
        val nominatimQueries: List<String> = listOf(displayName),
        val bboxLatHalfSpan: Double = 0.0075,
        val bboxLonHalfSpan: Double = 0.0095,
        val customBbox: String? = null,
    )

    internal val CANONICAL_SEEDS = listOf(
        CanonicalDepotSeed(
            displayName = "Deposito Gerbido",
            keywords = listOf("gerbido", "gorini"),
            lat = 45.0393,
            lon = 7.5882,
            nominatimQueries = listOf("Deposito Gerbido", "GTT Gerbido", "Via Paolo Gorini 26 Torino"),
            bboxLatHalfSpan = 0.0045,
            bboxLonHalfSpan = 0.0065,
        ),
        CanonicalDepotSeed(
            displayName = "Deposito San Paolo",
            keywords = listOf("san paolo", "s. paolo", "trapani", "monginevro"),
            lat = 45.063392,
            lon = 7.634581,
            nominatimQueries = listOf("Deposito San Paolo Torino", "GTT San Paolo Torino", "Corso Trapani 154 Torino"),
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Venaria",
            keywords = listOf("venaria", "amati", "altessano"),
            lat = 45.116444,
            lon = 7.651136,
            nominatimQueries = listOf("Deposito Venaria", "Stabilimento GTT Venaria", "Via Gaetano Amati Venaria Reale"),
            // Covers full Via Gaetano Amati / Rigola-Stadio / Strada Venaria depot corridor
            customBbox = "45.1130,7.6190,45.1370,7.6540",
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Tortona",
            keywords = listOf("tortona", "officina centrale", "officine centrali", "manin", "belgio"),
            lat = 45.073301,
            lon = 7.704282,
            nominatimQueries = listOf("Deposito Tortona", "GTT Officine Centrali", "Corso Tortona 55 Torino"),
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Nizza",
            keywords = listOf("nizza", "bramante", "genova", "biglieri"),
            lat = 45.042111,
            lon = 7.669171,
            nominatimQueries = listOf("Deposito Nizza Torino", "GTT Nizza Torino", "Corso Bramante 68 Torino"),
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Novara",
            keywords = listOf("novara", "regio parco"),
            lat = 45.0807,
            lon = 7.6990,
            nominatimQueries = listOf(
                "Deposito GTT Novara",
                "Deposito Novara",
                "Stabilimento GTT Tortona Deposito Novara",
                "Corso Novara 122 Torino",
                "Corso Novara 134 Torino",
            ),
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Fiochetto",
            keywords = listOf("fiochetto", "autostazione dora"),
            lat = 45.0761,
            lon = 7.6891,
            nominatimQueries = listOf("Deposito Fiochetto Torino", "Autostazione Fiochetto Torino", "Via Fiochetto 23 Torino"),
            bboxLatHalfSpan = 0.0065,
            bboxLonHalfSpan = 0.0085,
        ),
        CanonicalDepotSeed(
            displayName = "Deposito Sassi",
            keywords = listOf("sassi", "modena"),
            lat = 45.0789,
            lon = 7.7347,
            nominatimQueries = listOf("Deposito Sassi Torino", "Stazione Sassi Torino"),
            bboxLatHalfSpan = 0.0065,
            bboxLonHalfSpan = 0.0085,
        ),
    )

    // Standard explicit node/way/relation Overpass query (universally compatible across Overpass versions;
    // uses fast exact city-wide index lookups + lean per-depot bounding boxes with zero slow `around:` scans).
    internal val OVERPASS_DEPOTS_QL: String = buildString {
        append("[out:json][timeout:12];\n(\n")
        append("  way[\"landuse\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"landuse\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"building\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"building\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"public_transport\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"public_transport\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"industrial\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"industrial\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"railway\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"railway\"=\"depot\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  way[\"operator\"=\"GTT\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        append("  relation[\"operator\"=\"GTT\"]($MIN_LAT,$MIN_LON,$MAX_LAT,$MAX_LON);\n")
        for (seed in CANONICAL_SEEDS) {
            val bb = seed.customBbox ?: run {
                val s = String.format(Locale.US, "%.4f", seed.lat - seed.bboxLatHalfSpan)
                val w = String.format(Locale.US, "%.4f", seed.lon - seed.bboxLonHalfSpan)
                val n = String.format(Locale.US, "%.4f", seed.lat + seed.bboxLatHalfSpan)
                val e = String.format(Locale.US, "%.4f", seed.lon + seed.bboxLonHalfSpan)
                "$s,$w,$n,$e"
            }
            append("  way[\"landuse\"~\"^(depot|industrial|railway)$\"]($bb);\n")
            append("  relation[\"landuse\"~\"^(depot|industrial|railway)$\"]($bb);\n")
            append("  way[\"name\"~\"Deposito|Rimessa|Stabilimento|Autostazione|GTT\",i]($bb);\n")
            append("  node[\"name\"~\"Deposito|Rimessa|Stabilimento|Autostazione|GTT\",i]($bb);\n")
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
        "commercial", "parking", "garage", "garages", "roof",
    )

    private val PLAUSIBLE_POI_CONTAINER_BUILDINGS = setOf(
        "depot", "industrial", "warehouse", "transportation", "service",
        "roof", "garage", "garages", "yes",
    )

    private val PLAUSIBLE_POI_CONTAINER_LANDUSE = setOf(
        "depot", "industrial", "railway", "commercial",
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

    private val FORBIDDEN_POI_NODE_WORDS = listOf(
        "biglietteria", "rivendita", "edicola", "sportello", "tabacchi",
        "parcometro", "colonnina", "infopoint", "centro servizi clienti",
    )

    internal data class ParsedDepotCandidate(
        val canonicalName: String,
        val isOuterLanduse: Boolean,
        val hasExplicitGtt: Boolean,
        val areaSqm: Double,
        val depot: GttDepot,
    )

    private data class DepotPoiNode(
        val lat: Double,
        val lon: Double,
        val tags: Map<*, *>,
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

        // Pass 1: Collect verified GTT/Depot POI nodes so unnamed industrial/building polygons
        // enclosing a mapped GTT depot node inherit its depot identity cleanly.
        val depotPoiNodes = extractDepotPoiNodes(elements)
        val candidates = mutableListOf<ParsedDepotCandidate>()

        // Pass 2: Extract, validate, and classify closed way/relation depot polygons.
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

            val directCandidate = classifyAndValidateCandidate(tags, ring, geom)
            if (directCandidate != null) {
                candidates.add(directCandidate)
                continue
            }

            if (depotPoiNodes.isNotEmpty() && isPlausiblePoiContainerPolygon(tags)) {
                val matchingNode = depotPoiNodes.firstOrNull { node ->
                    GttFleetAnalyzer.isPointInOrNearPolygon(
                        lat = node.lat,
                        lon = node.lon,
                        polygon = ring,
                        marginMeters = POI_NODE_POLYGON_MARGIN_METERS,
                    )
                }
                if (matchingNode != null) {
                    val enrichedTags = mergePolygonAndPoiNodeTags(tags, matchingNode.tags)
                    classifyAndValidateCandidate(enrichedTags, ring, geom)?.let { candidates.add(it) }
                }
            }
        }

        return deduplicateCandidates(candidates)
    }

    private fun extractDepotPoiNodes(elements: List<Any?>): List<DepotPoiNode> {
        val out = mutableListOf<DepotPoiNode>()
        for (item in elements) {
            val el = item as? Map<*, *> ?: continue
            if (el.optString("type", "") != "node") continue
            val tags = el["tags"] as? Map<*, *> ?: continue
            val lat = el.optDouble("lat")
            val lon = el.optDouble("lon")
            if (!lat.isFinite() || !lon.isFinite()) continue
            if (lat !in MIN_LAT..MAX_LAT || lon !in MIN_LON..MAX_LON) continue

            val highway = tags.optString("highway", "").trim().lowercase(Locale.ROOT)
            val publicTransport = tags.optString("public_transport", "").trim().lowercase(Locale.ROOT)
            val railway = tags.optString("railway", "").trim().lowercase(Locale.ROOT)
            val shop = tags.optString("shop", "").trim().lowercase(Locale.ROOT)
            val amenity = tags.optString("amenity", "").trim().lowercase(Locale.ROOT)
            if (highway == "bus_stop" || publicTransport == "platform" || publicTransport == "stop_position") continue
            if (railway == "station" || railway == "halt" || railway == "tram_stop" || railway == "subway_entrance") continue
            if (shop.isNotEmpty() || amenity == "vending_machine" || amenity == "ticket_validator") continue

            val rawName = tags.optString("name", "").trim()
            val nameLower = rawName.lowercase(Locale.ROOT)
            val operatorBlob = listOf(
                tags.optString("operator", ""),
                tags.optString("brand", ""),
                tags.optString("network", ""),
            ).joinToString(" ").lowercase(Locale.ROOT)
            val fullTextBlob = "$nameLower $operatorBlob"

            if (FORBIDDEN_OPERATORS_OR_NAMES.any { fullTextBlob.contains(it) }) continue
            if (FORBIDDEN_POI_NODE_WORDS.any { fullTextBlob.contains(it) }) continue

            val hasGtt = isExplicitGttText(fullTextBlob)
            val hasDepotWord = hasDepotKeywordInName(nameLower)
            if (!hasGtt && !hasDepotWord) continue
            if ((nameLower.contains("stazione") || nameLower.contains("fermata")) && !hasDepotWord) continue
            if (nameLower.contains("stabilimento") && !hasGtt && !nameLower.contains("deposito")) continue

            out.add(DepotPoiNode(lat = lat, lon = lon, tags = tags))
        }
        return out
    }

    private fun isPlausiblePoiContainerPolygon(tags: Map<*, *>): Boolean {
        val building = tags.optString("building", "").trim().lowercase(Locale.ROOT)
        val landuse = tags.optString("landuse", "").trim().lowercase(Locale.ROOT)
        val amenity = tags.optString("amenity", "").trim().lowercase(Locale.ROOT)
        val railway = tags.optString("railway", "").trim().lowercase(Locale.ROOT)
        val industrial = tags.optString("industrial", "").trim().lowercase(Locale.ROOT)
        if (building in FORBIDDEN_BUILDINGS || landuse in FORBIDDEN_LANDUSE) return false
        return landuse in PLAUSIBLE_POI_CONTAINER_LANDUSE ||
            building in PLAUSIBLE_POI_CONTAINER_BUILDINGS ||
            amenity == "bus_station" ||
            amenity == "parking" ||
            railway == "depot" ||
            railway == "yard" ||
            industrial == "depot"
    }

    private fun mergePolygonAndPoiNodeTags(
        polygonTags: Map<*, *>,
        nodeTags: Map<*, *>,
    ): Map<String, Any?> {
        val merged = LinkedHashMap<String, Any?>()
        for ((k, v) in polygonTags) {
            val key = (k as? String)?.trim() ?: continue
            if (key.isNotEmpty() && v != null) merged[key] = v
        }
        val inheritableKeys = listOf("name", "operator", "brand", "network", "depot", "industrial", "public_transport")
        for (key in inheritableKeys) {
            val existing = (merged[key] as? String)?.trim().orEmpty()
            val fromNode = (nodeTags[key] as? String)?.trim().orEmpty()
            if (fromNode.isNotEmpty()) {
                merged[key] = if (existing.isEmpty()) {
                    fromNode
                } else if (!existing.contains(fromNode, ignoreCase = true)) {
                    "$existing $fromNode"
                } else {
                    existing
                }
            }
        }
        return merged
    }

    fun parseNominatimDepotsJson(
        jsonText: String,
        expectedSeed: CanonicalDepotSeed? = null,
    ): List<GttDepot> {
        val items = runCatching { MinimalJsonParser.parseArray(jsonText) }.getOrNull() ?: return emptyList()
        val candidates = mutableListOf<ParsedDepotCandidate>()
        for (item in items) {
            val obj = item as? Map<*, *> ?: continue
            parseNominatimSingleObject(
                obj = obj,
                expectedSeed = expectedSeed,
                allowUnnamedYardContainingSeed = false,
            )?.let { candidates.add(it) }
        }
        return deduplicateCandidates(candidates)
    }

    /**
     * Parses a single OSM Nominatim `/reverse` GeoJSON response for a verified depot yard coordinate.
     * Accepts only closed non-residential industrial/depot/parking polygons that strictly enclose
     * [expectedSeed] and pass all negative filters (residential, rail, non-GTT operators).
     */
    fun parseNominatimReverseDepotJson(
        jsonText: String,
        expectedSeed: CanonicalDepotSeed,
    ): GttDepot? {
        val obj = runCatching { MinimalJsonParser.parseObject(jsonText) }.getOrNull() ?: return null
        return parseNominatimSingleObject(
            obj = obj,
            expectedSeed = expectedSeed,
            allowUnnamedYardContainingSeed = true,
        )?.depot
    }

    private fun parseNominatimSingleObject(
        obj: Map<*, *>,
        expectedSeed: CanonicalDepotSeed?,
        allowUnnamedYardContainingSeed: Boolean,
    ): ParsedDepotCandidate? {
        val osmType = obj.optString("osm_type", "").trim().lowercase(Locale.ROOT)
        if (osmType != "way" && osmType != "relation") return null

        val category = obj.optString("category", "").trim().lowercase(Locale.ROOT)
        val osmTagType = obj.optString("type", "").trim().lowercase(Locale.ROOT)
        if (category in FORBIDDEN_NOMINATIM_CATEGORIES) return null

        val displayName = obj.optString("display_name", "").trim()
        val displayLower = displayName.lowercase(Locale.ROOT)
        val hasGttInDisplay = isExplicitGttText(displayLower)
        if (hasForbiddenOperatorOrName(displayLower, allowSharedBlockAmiat = hasGttInDisplay)) return null

        val geojson = obj["geojson"] as? Map<*, *> ?: return null
        val ring = extractGeoJsonOuterRing(geojson) ?: return null
        val geom = computePolygonMetrics(ring) ?: return null
        if (geom.areaSqm < MIN_DEPOT_AREA_SQM || geom.areaSqm > MAX_DEPOT_AREA_SQM) return null
        if (geom.centroidLat !in MIN_LAT..MAX_LAT || geom.centroidLon !in MIN_LON..MAX_LON) return null

        if (expectedSeed != null) {
            val distToSeed = GttFleetAnalyzer.haversineMeters(
                geom.centroidLat,
                geom.centroidLon,
                expectedSeed.lat,
                expectedSeed.lon,
            )
            if (distToSeed > CANONICAL_NAME_MAX_DIST_METERS) return null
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

        val candidate = classifyAndValidateCandidate(mergedTags, ring, geom)
        if (candidate != null) {
            if (expectedSeed != null && !candidate.canonicalName.equals(expectedSeed.displayName, ignoreCase = true)) {
                return null
            }
            return candidate
        }

        if (!allowUnnamedYardContainingSeed || expectedSeed == null) return null
        if (!isPlausiblePoiContainerPolygon(mergedTags)) return null

        val building = mergedTags.optString("building", "").trim().lowercase(Locale.ROOT)
        val landuse = mergedTags.optString("landuse", "").trim().lowercase(Locale.ROOT)
        val railway = mergedTags.optString("railway", "").trim().lowercase(Locale.ROOT)
        val station = mergedTags.optString("station", "").trim().lowercase(Locale.ROOT)
        val subway = mergedTags.optString("subway", "").trim().lowercase(Locale.ROOT)
        val depotTag = mergedTags.optString("depot", "").trim().lowercase(Locale.ROOT)
        val textBlob = listOf(
            mergedTags.optString("name", ""),
            mergedTags.optString("operator", ""),
            mergedTags.optString("brand", ""),
            mergedTags.optString("network", ""),
        ).joinToString(" ").lowercase(Locale.ROOT)
        if (building in FORBIDDEN_BUILDINGS || landuse in FORBIDDEN_LANDUSE) return null
        if (railway == "station" || railway == "halt" || railway == "subway_entrance") return null
        if (station == "subway" || subway == "yes") return null
        if (hasForbiddenOperatorOrName(textBlob, allowSharedBlockAmiat = isExplicitGttText(textBlob))) return null
        if (depotTag.isNotEmpty() && (
                depotTag.contains("train") || depotTag.contains("rail") || depotTag.contains("subway") ||
                    depotTag.contains("metro") || depotTag.contains("freight") || depotTag.contains("military")
                )
        ) {
            return null
        }

        // Only accept an unnamed reverse-geocoded industrial/parking yard if it literally encloses our verified seed point.
        val enclosesSeed = GttFleetAnalyzer.isPointInOrNearPolygon(
            lat = expectedSeed.lat,
            lon = expectedSeed.lon,
            polygon = ring,
            marginMeters = POI_NODE_POLYGON_MARGIN_METERS,
        )
        if (!enclosesSeed) return null

        val boundingRadius = ring.maxOf { pt ->
            GttFleetAnalyzer.haversineMeters(geom.centroidLat, geom.centroidLon, pt.lat, pt.lon)
        }.coerceIn(35.0, 480.0)

        return ParsedDepotCandidate(
            canonicalName = expectedSeed.displayName,
            isOuterLanduse = landuse.isNotEmpty() || building.isEmpty(),
            hasExplicitGtt = isExplicitGttText(textBlob),
            areaSqm = geom.areaSqm,
            depot = GttDepot(
                name = expectedSeed.displayName,
                lat = geom.centroidLat,
                lon = geom.centroidLon,
                radiusMeters = boundingRadius,
                polygon = ring,
            ),
        )
    }

    private fun hasForbiddenOperatorOrName(
        textLower: String,
        allowSharedBlockAmiat: Boolean,
    ): Boolean = FORBIDDEN_OPERATORS_OR_NAMES.any { forbidden ->
        textLower.contains(forbidden) && !(allowSharedBlockAmiat && forbidden == "amiat")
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

    private fun isExplicitGttText(textLower: String): Boolean =
        textLower.contains("gtt") ||
            textLower.contains("g.t.t.") ||
            textLower.contains("gruppo torinese trasporti") ||
            textLower.contains("atm torino")

    private fun hasDepotKeywordInName(nameLower: String): Boolean =
        nameLower.contains("deposito") ||
            nameLower.contains("stabilimento") ||
            nameLower.contains("rimessa") ||
            nameLower.contains("comprensorio") ||
            nameLower.contains("officina centrale") ||
            nameLower.contains("officine centrali") ||
            nameLower.contains("autoparco") ||
            nameLower.contains("autostazione")

    private fun classifyAndValidateCandidate(
        tags: Map<*, *>,
        ring: List<GeoPoint>,
        geom: PolygonMetrics,
    ): ParsedDepotCandidate? {
        val building = tags.optString("building", "").trim().lowercase(Locale.ROOT)
        val landuse = tags.optString("landuse", "").trim().lowercase(Locale.ROOT)
        val industrial = tags.optString("industrial", "").trim().lowercase(Locale.ROOT)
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
        val hasExplicitGttPrecheck = isExplicitGttText(fullTextBlob)
        if (hasForbiddenOperatorOrName(fullTextBlob, allowSharedBlockAmiat = hasExplicitGttPrecheck)) return null

        val isBusOrTramDepotTag = depotTag.contains("bus") ||
            depotTag.contains("tram") ||
            depotTag.contains("public_transport") ||
            depotTag.contains("trolleybus")
        val isGenericDepotYes = depotTag == "yes"
        val isForbiddenDepotType = depotTag.isNotEmpty() && !isBusOrTramDepotTag && !isGenericDepotYes && (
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

        val hasDepotWordInName = hasDepotKeywordInName(nameLower)

        if ((nameLower.contains("stazione") || nameLower.contains("fermata") || nameLower.contains("parcheggio")) &&
            !hasDepotWordInName &&
            !(isExplicitGttText(fullTextBlob) && (nameLower.contains("autobus") || nameLower.contains("bus") || nameLower.contains("tram")))
        ) {
            return null
        }

        // 2. Positive transit/depot verification
        val hasExplicitGtt = isExplicitGttText(fullTextBlob)
        val isExplicitDepotTag = landuse == "depot" ||
            building == "depot" ||
            publicTransport == "depot" ||
            industrial == "depot" ||
            railway == "depot" ||
            isBusOrTramDepotTag ||
            isGenericDepotYes
        if (building in SOFT_GARAGE_OR_COMMERCIAL_BUILDINGS && !(isExplicitDepotTag || hasExplicitGtt || hasDepotWordInName)) {
            return null
        }
        if (landuse == "commercial" && !(isExplicitDepotTag || hasExplicitGtt || hasDepotWordInName)) {
            return null
        }

        val hasDepotTag = isExplicitDepotTag ||
            amenity == "bus_station" ||
            publicTransport == "station" ||
            hasDepotWordInName ||
            (
                hasExplicitGtt && (
                    landuse == "industrial" ||
                        landuse == "railway" ||
                        landuse == "commercial" ||
                        railway == "yard" ||
                        amenity == "parking" ||
                        building == "industrial" ||
                        building == "warehouse" ||
                        building == "transportation" ||
                        building == "service" ||
                        building == "roof" ||
                        building == "garage" ||
                        building == "garages" ||
                        building == "yes" ||
                        barrier.isNotEmpty() ||
                        nameLower.contains("officin")
                    )
                )
        if (!hasDepotTag) return null

        // 3. Match to canonical Turin GTT depot (pick CLOSEST matching seed so compound names like
        // "Stabilimento GTT Tortona - Deposito Novara" resolve to Novara rather than Tortona).
        val matchedByName = CANONICAL_SEEDS
            .mapNotNull { seed ->
                if (!seed.keywords.any { kw -> nameLower.contains(kw) }) return@mapNotNull null
                val dist = GttFleetAnalyzer.haversineMeters(geom.centroidLat, geom.centroidLon, seed.lat, seed.lon)
                if (dist <= CANONICAL_NAME_MAX_DIST_METERS) seed to dist else null
            }
            .minByOrNull { it.second }
            ?.first

        val matchedByProximity = if (matchedByName == null && (hasExplicitGtt || isExplicitDepotTag || amenity == "bus_station")) {
            val maxDist = if (!hasExplicitGtt) 600.0 else UNNAMED_DEPOT_MAX_DIST_METERS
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
            hasExplicitGtt && (isExplicitDepotTag || hasDepotWordInName || landuse == "industrial" || landuse == "railway") -> {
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
                industrial == "depot" ||
                (building.isEmpty() && (isBusOrTramDepotTag || isGenericDepotYes || landuse == "industrial" || landuse == "railway" || amenity == "bus_station" || barrier.isNotEmpty())),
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
            if (role.isNotEmpty() && role != "outer" && role != "perimeter") continue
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
