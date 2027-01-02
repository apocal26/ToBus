package com.tobus.ui.map.maplibre

import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.fleet.VehicleHealthAssessment
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.core.isTurinMetroLine
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.linepicker.icon
import org.maplibre.android.style.expressions.Expression
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Geometry
import org.maplibre.geojson.LineString
import org.maplibre.geojson.MultiLineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

/**
 * Emits exact closed OpenStreetMap footprint polygons for Turin GTT bus & tram depots.
 * Safety invariant: ONLY depots with a real, verified OSM polygon ([GttDepot.hasVerifiedPolygon])
 * are rendered on the map — NEVER approximate guessed circles that could spill onto homes.
 */
internal fun buildGttDepotsPolygonCollection(
    depots: List<GttDepot> = GttFleetAnalyzer.TURIN_DEPOTS,
): FeatureCollection {
    val features = depots.mapNotNull { depot ->
        if (!depot.hasVerifiedPolygon) return@mapNotNull null
        val ring = ArrayList<Point>(depot.polygon.size + 1)
        for (pt in depot.polygon) {
            ring.add(Point.fromLngLat(pt.lon, pt.lat))
        }
        if (ring.size < 4) return@mapNotNull null
        val first = ring.first()
        val last = ring.last()
        if (first.latitude() != last.latitude() || first.longitude() != last.longitude()) {
            ring.add(first)
        }
        Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))).apply {
            addStringProperty("name", depot.name)
        }
    }
    return FeatureCollection.fromFeatures(features)
}

/**
 * Centroid point features for discreet zoom-gated GTT depot labels.
 * Emitted strictly for depots with verified real OSM polygons.
 */
internal fun buildGttDepotsLabelCollection(
    depots: List<GttDepot> = GttFleetAnalyzer.TURIN_DEPOTS,
): FeatureCollection {
    val features = depots.mapNotNull { depot ->
        if (!depot.hasVerifiedPolygon) return@mapNotNull null
        Feature.fromGeometry(Point.fromLngLat(depot.lon, depot.lat)).apply {
            addStringProperty("name", depot.name)
        }
    }
    return FeatureCollection.fromFeatures(features)
}

/**
 * The line to draw for a route. GTT routes are one piece; the OpenStreetMap ones used when GTT does not answer can have
 * holes, and joining the pieces drew straight lines across the city (line 35 on 25/12/2026, a hole of 2.9 km).
 */
private fun routeGeometry(pattern: RoutePattern): Geometry? {
    val pieces = pattern.segments
        .filter { it.size >= 2 }
        .map { piece -> piece.map { Point.fromLngLat(it.lon, it.lat) } }
    return when (pieces.size) {
        0 -> null
        1 -> LineString.fromLngLats(pieces.single())
        else -> MultiLineString.fromLngLats(pieces)
    }
}

private const val ROUTE_PART_SEEN = "seen"
private const val ROUTE_PART_TRACED = "traced"

/** For the layers of the line as it stays. */
internal fun isSeenRoute(): Expression = Expression.neq(Expression.get("part"), Expression.literal(ROUTE_PART_TRACED))

/** For the layers of the line while it traces itself. */
internal fun isTracedRoute(): Expression = Expression.neq(Expression.get("part"), Expression.literal(ROUTE_PART_SEEN))

internal fun buildRoutesFeatureCollection(
    routePatterns: List<RoutePattern>,
    colorByDirection: Boolean,
    highlightedDirectionId: Int? = null,
    dimAll: Boolean = false,
    detours: List<DrawnDetour> = emptyList(),
): FeatureCollection {
    if (routePatterns.isEmpty()) return FeatureCollection.fromFeatures(emptyArray())
    val hasBothDirs = routePatterns.map { it.directionId }.distinct().size > 1
    val orderedPatterns = routePatterns.sortedByDescending { pat ->
        dimAll || (highlightedDirectionId != null && pat.directionId != highlightedDirectionId)
    }
    // A line with a detour is there twice: cut, to be seen, and whole, because the tracing follows a line from end to end
    val drawn = orderedPatterns.flatMap { pattern ->
        val cut = DrawnDetours.withoutLeftOut(pattern, detours)
        if (cut === pattern) {
            listOf(Triple(pattern, pattern, null))
        } else {
            listOf(Triple(pattern, cut, ROUTE_PART_SEEN), Triple(pattern, pattern, ROUTE_PART_TRACED))
        }
    }
    val features = drawn.mapNotNull { (pattern, shape, part) ->
        val feature = Feature.fromGeometry(routeGeometry(shape) ?: return@mapNotNull null)
        if (part != null) feature.addStringProperty("part", part)
        val dir = if (colorByDirection) pattern.directionId else 0
        val dimmed = dimAll || (highlightedDirectionId != null && pattern.directionId != highlightedDirectionId)
        val highlighted = !dimAll && highlightedDirectionId != null && pattern.directionId == highlightedDirectionId
        // Each direction to its own right, like the vehicles. With opposite signs both moved to the same side of the street,
        // because they travel opposite ways: from afar the return hid the outbound
        val offsetSign = if (!hasBothDirs || highlighted) 0 else 1
        feature.addNumberProperty("dir", dir)
        feature.addNumberProperty("offsetSign", offsetSign)
        feature.addBooleanProperty("dimmed", dimmed)
        feature.addBooleanProperty("highlighted", highlighted)
        feature.addBooleanProperty("hasArrows", runsLikeItsStops(pattern))
        feature
    }
    return FeatureCollection.fromFeatures(features)
}

internal fun buildExternalRouteFeatureCollection(
    externalBus: BusVehicle?,
    externalRoutePatterns: List<RoutePattern>,
): FeatureCollection {
    if (externalBus == null || externalRoutePatterns.isEmpty()) {
        return FeatureCollection.fromFeatures(emptyArray())
    }
    val resolvedDir = GttFleetAnalyzer.resolveDirectionId(
        bus = externalBus,
        routePatterns = externalRoutePatterns,
    ) ?: externalBus.directionId
    val selectedPatterns = if (resolvedDir != null) {
        externalRoutePatterns.filter { it.directionId == resolvedDir }.ifEmpty { externalRoutePatterns }
    } else {
        externalRoutePatterns
    }
    val features = selectedPatterns.mapNotNull { pattern -> routeGeometry(pattern)?.let { Feature.fromGeometry(it) } }
    return FeatureCollection.fromFeatures(features)
}

/** The stations of the metro, when it is the line drawn. */
internal fun metroStationIds(selectedLine: String, routePatterns: List<RoutePattern>): Set<String> =
    if (isTurinMetroLine(selectedLine)) routePatterns.flatMapTo(HashSet()) { p -> p.stops.map { it.stopId } } else emptySet()

internal fun buildStopsFeatureCollection(
    stops: List<TransitStop>,
    routePatterns: List<RoutePattern> = emptyList(),
    favoriteStopIds: Set<String>,
    selectedStopId: String?,
    colorByDirection: Boolean,
    highlightedDirectionId: Int? = null,
    dimAll: Boolean = false,
    metroStationIds: Set<String> = emptySet(),
): FeatureCollection {
    if (stops.isEmpty()) return FeatureCollection.fromFeatures(emptyArray())
    val terminusIds = routePatterns
        .flatMap { pattern ->
            listOfNotNull(
                pattern.stops.firstOrNull()?.stopId,
                pattern.stops.lastOrNull()?.stopId,
            )
        }
        .toSet()

    val orderedStops = stops.sortedWith(
        compareBy<TransitStop> { it.stopId == selectedStopId }
            .thenBy { favoriteStopIds.contains(it.stopId) }
            .thenBy { terminusIds.contains(it.stopId) }
            .thenBy { !(dimAll || (highlightedDirectionId != null && it.directionId != highlightedDirectionId)) },
    )

    val named = HashSet<String>()
    val features = orderedStops.map { stop ->
        val feature = Feature.fromGeometry(Point.fromLngLat(stop.lon, stop.lat))
        val dir = if (colorByDirection) stop.directionId else 0
        val isFav = favoriteStopIds.contains(stop.stopId)
        val isSelected = stop.stopId == selectedStopId
        val isTerminus = terminusIds.contains(stop.stopId)
        val dimmed = !isSelected && (dimAll || (highlightedDirectionId != null && stop.directionId != highlightedDirectionId))
        feature.addStringProperty("stopId", stop.stopId)
        feature.addNumberProperty("dir", dir)
        feature.addBooleanProperty("isFav", isFav)
        feature.addBooleanProperty("isSelected", isSelected)
        feature.addBooleanProperty("isTerminus", isTerminus)
        feature.addBooleanProperty("dimmed", dimmed)
        val label = shortTurinPlaceName(stop.name)
        feature.addStringProperty("label", label)
        // On the metro line every stop is a station: "Metro" before each name would say nothing
        // Named once, though it is there once for each direction
        if (stop.stopId in metroStationIds && named.add(stop.stopId)) feature.addStringProperty("station", label.removePrefix("Metro ").trim())
        feature
    }
    return FeatureCollection.fromFeatures(features)
}

internal fun buildBusesFeatureCollection(
    vehicles: List<BusVehicle>,
    poseForBus: (BusVehicle) -> Triple<Double, Double, Float?>,
    selectedVehicleId: String?,
    busHealthById: Map<String, VehicleHealthAssessment>,
    resolvedDirectionById: Map<String, Int?>,
    colorByDirection: Boolean,
    showVehicleLabels: Boolean,
    crowdedVehicleIds: Set<String> = emptySet(),
): FeatureCollection {
    if (vehicles.isEmpty()) return FeatureCollection.fromFeatures(emptyArray())
    val features = vehicles.mapNotNull { bus ->
        val (lat, lon, rawBearing) = poseForBus(bus)
        if (!lat.isFinite() || !lon.isFinite()) return@mapNotNull null
        val bearing = rawBearing?.takeIf { it.isFinite() }
        val isSelected = bus.vehicleId == selectedVehicleId
        val health = busHealthById[bus.vehicleId]
        val isInDepot = health?.isInDepot == true
        val isOffRoute = health != null && !isInDepot && health.isOffRoute
        val isDepotOrOffRoute = isInDepot || isOffRoute
        val isBlockedWarning = health != null && !isDepotOrOffRoute && health.showBlockedWarningOnMap
        val isAtTerminus = health != null && !isDepotOrOffRoute && !isBlockedWarning && health.isAtTerminus
        val resolvedDir = resolvedDirectionById[bus.vehicleId] ?: bus.directionId
        val isCyan = colorByDirection && resolvedDir == 1
        val isMovingArrow = bearing != null && !isDepotOrOffRoute && !isBlockedWarning && !isAtTerminus
        val isCrowded = !isDepotOrOffRoute &&
            (crowdedVehicleIds.contains(bus.vehicleId) || crowdedVehicleIds.contains(bus.label))

        val iconId = when {
            isInDepot -> if (isSelected) MapLibreTransitIds.ICON_DEPOT_SEL else MapLibreTransitIds.ICON_DEPOT
            isOffRoute -> if (isSelected) MapLibreTransitIds.ICON_OFF_ROUTE_SEL else MapLibreTransitIds.ICON_OFF_ROUTE
            isBlockedWarning -> if (isSelected) MapLibreTransitIds.ICON_STALE_SEL else MapLibreTransitIds.ICON_STALE
            isAtTerminus -> when {
                isCyan && isSelected -> MapLibreTransitIds.ICON_TERMINUS_CYAN_SEL
                isCyan -> MapLibreTransitIds.ICON_TERMINUS_CYAN
                isSelected -> MapLibreTransitIds.ICON_TERMINUS_GOLD_SEL
                else -> MapLibreTransitIds.ICON_TERMINUS_GOLD
            }
            isCyan -> when {
                isMovingArrow && isSelected -> MapLibreTransitIds.ICON_CYAN_SEL
                isMovingArrow -> MapLibreTransitIds.ICON_CYAN
                isSelected -> MapLibreTransitIds.ICON_CYAN_NODIR_SEL
                else -> MapLibreTransitIds.ICON_CYAN_NODIR
            }
            else -> when {
                isMovingArrow && isSelected -> MapLibreTransitIds.ICON_GOLD_SEL
                isMovingArrow -> MapLibreTransitIds.ICON_GOLD
                isSelected -> MapLibreTransitIds.ICON_GOLD_NODIR_SEL
                else -> MapLibreTransitIds.ICON_GOLD_NODIR
            }
        }

        val markerOpacity = when {
            isSelected && (isBlockedWarning || isDepotOrOffRoute) -> 0.92
            isSelected -> 1.0
            isBlockedWarning -> 0.68
            isDepotOrOffRoute -> 0.62
            else -> 1.0
        }

        val displayId = bus.label.ifBlank { bus.vehicleId }
        val label = if (showVehicleLabels) "#$displayId" else ""
        val sortKey = when {
            isSelected -> 100
            isDepotOrOffRoute || isBlockedWarning -> 1
            isAtTerminus -> 6
            else -> 10
        }

        val feature = Feature.fromGeometry(Point.fromLngLat(lon, lat))
        feature.addStringProperty("id", bus.vehicleId)
        feature.addStringProperty("icon", iconId)
        feature.addNumberProperty("bearing", if (isMovingArrow) (bearing ?: 0f).toDouble() else 0.0)
        feature.addStringProperty("label", label)
        feature.addNumberProperty("sortKey", sortKey)
        feature.addNumberProperty("opacity", markerOpacity)
        feature.addBooleanProperty("isSelected", isSelected)
        feature.addBooleanProperty("isCrowded", isCrowded)
        feature
    }
    return FeatureCollection.fromFeatures(features)
}

internal fun buildExternalBusFeatureCollection(
    bus: BusVehicle?,
    pose: Triple<Double, Double, Float?>? = null,
    isCrowded: Boolean = false,
): FeatureCollection {
    if (bus == null) return FeatureCollection.fromFeatures(emptyArray())
    val lat = pose?.first ?: bus.latitude
    val lon = pose?.second ?: bus.longitude
    val rawBearing = pose?.third ?: bus.bearing
    if (!lat.isFinite() || !lon.isFinite()) return FeatureCollection.fromFeatures(emptyArray())

    val bearing = rawBearing?.takeIf { it.isFinite() }
    val hasArrow = bearing != null
    val iconId = if (hasArrow) {
        MapLibreTransitIds.ICON_EXT_ARROW
    } else {
        MapLibreTransitIds.ICON_EXT_NODIR
    }
    val feature = Feature.fromGeometry(Point.fromLngLat(lon, lat))
    feature.addStringProperty("id", bus.vehicleId)
    feature.addStringProperty("icon", iconId)
    feature.addNumberProperty("bearing", if (hasArrow) (bearing ?: 0f).toDouble() else 0.0)
    feature.addStringProperty("label", "${tr("Linea", "Line")} ${lineDisplayName(bus.lineCode)} · #${bus.label}")
    feature.addBooleanProperty("isCrowded", isCrowded)
    return FeatureCollection.fromFeature(feature)
}
