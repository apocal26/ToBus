package com.tobus.map

import kotlin.math.pow
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.preferences.getLastKnownUserLocation
import com.tobus.core.haversineMeters
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.data.arrivals.GttStopArrivalsMatching
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.preferences.ToBusPreferences
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dynamically computed visual styling for Home Screen widget vehicle markers so high-frequency
 * lines (e.g. 18+ trams on Line 4 at wide zoom) stay crisp and readable without shrinking
 * markers to ugly microscopic dots.
 */
data class WidgetMarkerVisualMetrics(
    val radiusScale: Float,
    val ringScale: Float,
    val haloMultiplier: Float,
    val haloAlpha: Int,
    val routeGlowAlpha: Int,
)

/**
 * Pure geometry, filtering, framing, and marker-density helpers shared across
 * [TransitMapBitmapRenderer], [com.tobus.widget.BusMapWidgetProvider], and Studio previews.
 */
object WidgetMapCameraAndScale {

    private const val EARTH_EQUATOR_METERS_PER_PX_Z0 = 156_543.03392
    private const val MIN_ANCHOR_ZOOM = 11.8
    private const val MAX_ANCHOR_ZOOM = 14.6
    private const val MAX_USER_LOCATION_AGE_MS = 6L * 60L * 60L * 1_000L // 6 hours
    private const val TURIN_MIN_LAT = 44.85
    private const val TURIN_MAX_LAT = 45.30
    private const val TURIN_MIN_LON = 7.35
    private const val TURIN_MAX_LON = 8.05

    /**
     * Single source of truth for widget vehicle filtering: applies optional inactive/depot hiding
     * and single-direction filtering consistently across bitmap rendering and header counts.
     */
    fun filterVehiclesForWidget(
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        hideInactive: Boolean,
        directionFilter: WidgetDirectionFilter,
        nowMillis: Long,
    ): List<BusVehicle> {
        val afterInactive = if (hideInactive) {
            vehicles.filter { bus ->
                val health = GttFleetAnalyzer.assess(bus, routePatterns, nowMillis)
                !health.isInDepot && !health.showBlockedWarningOnMap
            }
        } else {
            vehicles
        }
        val targetDir = directionFilter.directionId ?: return afterInactive
        return afterInactive.filter { bus ->
            val resolved = GttFleetAnalyzer.resolveDirectionId(bus, routePatterns) ?: bus.directionId
            resolved == targetDir
        }
    }

    /**
     * How many of the vehicles drawn on the widget are really serving the line. Same rule as the
     * "N tram attivi" pill in the app: vehicles off the route stay on the map, dimmed, but usually
     * they are driving back to the depot (evening of 24/12, line 4: 11 in the feed, 3 of them
     * crossing other streets with no trip), so counting them would promise trams nobody can catch.
     */
    fun countActiveVehicles(
        shownVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        detours: List<DrawnDetour> = emptyList(),
    ): Int = shownVehicles.count { GttFleetAnalyzer.assess(it, routePatterns, nowMillis).seenOnDetours(it, detours).isReliableLive }

    /** Shown vehicles that are not serving the line, split as in the app's top bar: in depot, off the route. */
    fun countIdleVehicles(
        shownVehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        nowMillis: Long,
        detours: List<DrawnDetour> = emptyList(),
    ): Pair<Int, Int> {
        val health = shownVehicles.map { GttFleetAnalyzer.assess(it, routePatterns, nowMillis).seenOnDetours(it, detours) }
        return health.count { it.isInDepot } to health.count { !it.isInDepot && it.isOffRoute }
    }

    /** Below this width the status text would be cut ("11 tr…"), so only the number is shown. */
    const val MIN_WIDTH_FOR_STATUS_TEXT_DP = 215

    /** From here a word or two fit when there is no live dot before them. */
    const val MIN_WIDTH_FOR_SHORT_WORDS_DP = 165

    /**
     * Text next to the line badge. [shownCount] is every vehicle on the map, [activeCount] only
     * those in service, [depotCount] and [offRouteCount] come from [countIdleVehicles]; [numberOnly] is for square and
     * narrow widgets, where a bare "0" over a map with vehicles explained nothing: with [hasRoomForShortWords] the reason
     * is there too, in the short words of the app's top bar.
     */
    fun vehicleStatusLabel(
        activeCount: Int,
        shownCount: Int,
        depotCount: Int,
        offRouteCount: Int,
        isTram: Boolean,
        isNonLiveLine: Boolean,
        numberOnly: Boolean,
        hasRoomForShortWords: Boolean = false,
    ): String = when {
        numberOnly && hasRoomForShortWords && activeCount == 0 && !isNonLiveLine -> when {
            depotCount > 0 -> tr("$depotCount dep.", "$depotCount depot")
            offRouteCount > 0 -> tr("$offRouteCount fuori", "$offRouteCount off")
            shownCount > 0 -> tr("0 attivi", "0 active")
            else -> if (isTram) tr("0 tram", "0 trams") else tr("0 bus", "0 buses")
        }
        numberOnly -> if (isNonLiveLine && shownCount == 0) "M1" else "$activeCount"
        isNonLiveLine && shownCount == 0 -> tr("Orari stimati", "Scheduled")
        // Vehicles are visible but none is in service: "Nessun tram" would contradict the map. The reason is the same
        // the app gives; when it is only an old position (a tram waiting at the terminus), nobody is "off-route".
        activeCount == 0 && depotCount > 0 -> tr("$depotCount in deposito", "$depotCount in depot")
        activeCount == 0 && offRouteCount > 0 -> tr("$offRouteCount fuori linea", "$offRouteCount off-route")
        activeCount == 0 && shownCount > 0 -> tr("0 attivi", "0 active")
        activeCount == 0 -> if (isTram) tr("Nessun tram", "No trams") else tr("Nessun mezzo", "No buses")
        activeCount == 1 -> if (isTram) "1 tram" else tr("1 mezzo", "1 bus")
        else -> "$activeCount ${if (isTram) tr("tram", "trams") else tr("mezzi", "buses")}"
    }

    /**
     * Narrows route polylines to the selected direction when a single-direction filter is active,
     * falling back to all patterns if no pattern matches the requested direction.
     */
    fun filterRoutePatternsForWidget(
        patterns: List<RoutePattern>,
        directionFilter: WidgetDirectionFilter,
    ): List<RoutePattern> {
        val targetDir = directionFilter.directionId ?: return patterns
        val matching = patterns.filter { it.directionId == targetDir }
        return matching.ifEmpty { patterns }
    }

    /**
     * [favoriteStops] with the direction the drawn paths of [lineCode] give to those saved on it. The saved one is a guess
     * when the stop was starred while looking at another line: with a direction filter the stop vanished from its own map.
     */
    fun withDirectionOnLine(
        favoriteStops: List<FavoriteStop>,
        lineCode: String,
        patterns: List<RoutePattern>,
    ): List<FavoriteStop> = favoriteStops.map { fav ->
        if (!fav.lineCode.equals(lineCode, ignoreCase = true)) return@map fav
        val direction = GttStopArrivalsMatching.resolveStopDirectionOnLinePatterns(fav.toTransitStop(), patterns)
        if (direction == null || direction == fav.directionId) fav else fav.copy(directionId = direction)
    }

    /**
     * [favoriteStops] with those [lineCode] calls at marked as its own, whatever line was being looked at when they were starred:
     * one saved from the search has none, and never appeared on a map. Only the same pole counts, never one nearby.
     */
    fun markedOnLine(favoriteStops: List<FavoriteStop>, lineCode: String, patterns: List<RoutePattern>): List<FavoriteStop> {
        val line = lineCode.trim()
        if (line.isEmpty()) return favoriteStops
        val marked = favoriteStops.map { fav ->
            val stop = fav.toTransitStop()
            val isOnLine = patterns.any { pattern -> pattern.stops.any { GttStopArrivalsMatching.isSamePole(it, stop) } }
            if (fav.lineCode.equals(line, ignoreCase = true) || !isOnLine) fav
            // The destination is that of the line it was saved with
            else fav.copy(lineCode = line, terminusName = null)
        }
        return withDirectionOnLine(marked, line, patterns)
    }

    /**
     * Resolves which favorite stop should anchor [com.tobus.data.model.settings.WidgetCameraMode.AROUND_FAVORITE_STOP].
     * Prefers an explicitly selected stop ID, then a favorite stop on the same line matching
     * the active direction filter, then any favorite stop on the same line.
     */
    fun resolveAnchorFavoriteStop(
        lineCode: String,
        preferredStopId: String?,
        favoriteStops: List<FavoriteStop>,
        directionFilter: WidgetDirectionFilter,
    ): FavoriteStop? {
        if (favoriteStops.isEmpty()) return null
        val cleanLine = lineCode.trim()
        val cleanPreferred = preferredStopId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPreferred != null) {
            // The saved value is an id. Half of the GTFS ids are also the public code of another stop, so the
            // code counts only when no favorite has that id.
            val anchor = favoriteStops.firstOrNull { it.stopId.equals(cleanPreferred, ignoreCase = true) }
                ?: favoriteStops.firstOrNull { it.stopCode.equals(cleanPreferred, ignoreCase = true) }
            if (anchor != null) return anchor
        }
        if (cleanLine.isEmpty()) return favoriteStops.firstOrNull()
        val lineFavs = favoriteStops.filter { it.lineCode.equals(cleanLine, ignoreCase = true) }
        if (lineFavs.isEmpty()) return null
        val targetDir = directionFilter.directionId
        if (targetDir != null) {
            lineFavs.firstOrNull { it.directionId == targetDir }?.let { return it }
        }
        return lineFavs.firstOrNull()
    }

    /**
     * Validates that an anchor point (user GPS or favorite stop) is inside the Turin metropolitan
     * area and reasonably close to the line's route so the widget never frames an empty void.
     */
    fun isAnchorNearRouteOrTurin(
        lat: Double,
        lon: Double,
        patterns: List<RoutePattern>,
        maxRouteDistanceMeters: Double = 10_000.0,
    ): Boolean {
        if (!lat.isFinite() || !lon.isFinite()) return false
        if (lat !in TURIN_MIN_LAT..TURIN_MAX_LAT || lon !in TURIN_MIN_LON..TURIN_MAX_LON) {
            return false
        }
        val routePoints = patterns.flatMap { pattern ->
            pattern.points.ifEmpty { pattern.stops.map { GeoPoint(it.lat, it.lon) } }
        }
        if (routePoints.isEmpty()) return true
        // Fast stride check across route points
        val step = (routePoints.size / 120).coerceAtLeast(1)
        var minDist = Double.POSITIVE_INFINITY
        var i = 0
        while (i < routePoints.size) {
            val pt = routePoints[i]
            val d = haversineMeters(lat, lon, pt.lat, pt.lon)
            if (d < minDist) {
                minDist = d
                if (minDist <= maxRouteDistanceMeters) return true
            }
            i += step
        }
        val last = routePoints.last()
        return haversineMeters(lat, lon, last.lat, last.lon) <= maxRouteDistanceMeters
    }

    /**
     * Computes a carefully calibrated camera centered around an anchor (favorite stop or user)
     * using a real-world target radius in meters (default 2.5 km -> ~5.6 km corridor, ~10–15 min
     * of bus travel) so approaching vehicles are clearly visible long before arrival.
     *
     * When a single direction is known (via filter or stop direction), gently shifts the camera
     * ~22% upstream along the route so approaching buses get extra screen real estate while
     * keeping the anchor prominently framed inside the safe area between glass pills.
     */
    fun computeAnchorFramedCamera(
        anchorLat: Double,
        anchorLon: Double,
        radiusMeters: Double,
        patterns: List<RoutePattern>,
        directionIdHint: Int?,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        isCompactSquare: Boolean,
    ): CameraState {
        val clampedLat = anchorLat.coerceIn(TURIN_MIN_LAT, TURIN_MAX_LAT)
        val clampedLon = anchorLon.coerceIn(TURIN_MIN_LON, TURIN_MAX_LON)
        val safeRadius = radiusMeters.coerceIn(1_200.0, 5_000.0)

        val minHalfSpanPx = max(min(viewportWidthPx, viewportHeightPx) * 0.44, 64.0)
        val metersPerPx = safeRadius / minHalfSpanPx
        val cosLat = cos(Math.toRadians(clampedLat)).coerceAtLeast(0.1)
        val computedZoom = log2((EARTH_EQUATOR_METERS_PER_PX_Z0 * cosLat) / metersPerPx)
            .coerceIn(MIN_ANCHOR_ZOOM, MAX_ANCHOR_ZOOM)

        // Optional gentle upstream lookahead (~22% of radius) when a single direction is known
        val targetGeo = computeUpstreamBiasedCenter(
            anchorLat = clampedLat,
            anchorLon = clampedLon,
            patterns = patterns,
            directionIdHint = directionIdHint,
            lookaheadMeters = safeRadius * 0.22,
        )

        // Shift slightly to center inside the safe glass area between top header pill and bottom timestamp pill
        val topPaddingFraction = if (isCompactSquare) 0.25 else 0.22
        val bottomPaddingFraction = if (isCompactSquare) 0.17 else 0.15
        val verticalShiftPx = ((topPaddingFraction - bottomPaddingFraction) / 2.0) * viewportHeightPx
        val (worldX, worldY) = WebMercator.latLonToWorldPixel(targetGeo.lat, targetGeo.lon, computedZoom)
        val shifted = WebMercator.worldPixelToLatLon(worldX, worldY - verticalShiftPx, computedZoom)

        return CameraState(
            centerLat = shifted.lat,
            centerLon = shifted.lon,
            zoom = computedZoom,
        )
    }

    /**
     * Walks upstream along the matching direction's route geometry from the anchor point so
     * approaching vehicles ahead of the stop occupy more of the widget viewport.
     */
    internal fun computeUpstreamBiasedCenter(
        anchorLat: Double,
        anchorLon: Double,
        patterns: List<RoutePattern>,
        directionIdHint: Int?,
        lookaheadMeters: Double,
    ): GeoPoint {
        if (directionIdHint == null || patterns.isEmpty() || lookaheadMeters <= 50.0) {
            return GeoPoint(anchorLat, anchorLon)
        }
        val dirPatterns = patterns.filter { it.directionId == directionIdHint }
        val chosenPattern = dirPatterns.maxByOrNull { it.points.size } ?: return GeoPoint(anchorLat, anchorLon)
        val pts = chosenPattern.points
        if (pts.size < 4) return GeoPoint(anchorLat, anchorLon)

        var closestIdx = -1
        var closestDist = Double.POSITIVE_INFINITY
        for (idx in pts.indices) {
            val d = haversineMeters(anchorLat, anchorLon, pts[idx].lat, pts[idx].lon)
            if (d < closestDist) {
                closestDist = d
                closestIdx = idx
            }
        }
        // Only bias if the anchor actually lies close to this route corridor (<= 800m)
        if (closestIdx <= 0 || closestDist > 800.0) {
            return GeoPoint(anchorLat, anchorLon)
        }

        // Walk backward along the polyline (upstream = toward approaching buses)
        var accumulated = 0.0
        var idx = closestIdx
        var upstreamPt = pts[closestIdx]
        while (idx > 0 && accumulated < lookaheadMeters) {
            val prev = pts[idx - 1]
            val curr = pts[idx]
            val seg = haversineMeters(curr.lat, curr.lon, prev.lat, prev.lon)
            if (seg > 0.5) {
                if (accumulated + seg >= lookaheadMeters) {
                    val frac = ((lookaheadMeters - accumulated) / seg).coerceIn(0.0, 1.0)
                    upstreamPt = GeoPoint(
                        lat = curr.lat + (prev.lat - curr.lat) * frac,
                        lon = curr.lon + (prev.lon - curr.lon) * frac,
                    )
                    accumulated = lookaheadMeters
                    break
                }
                accumulated += seg
                upstreamPt = prev
            }
            idx--
        }

        // Guard against loop/U-turn artifacts: never shift more than lookaheadMeters away from anchor
        val shiftDist = haversineMeters(anchorLat, anchorLon, upstreamPt.lat, upstreamPt.lon)
        return if (shiftDist in 40.0..(lookaheadMeters * 1.15)) {
            upstreamPt
        } else {
            GeoPoint(anchorLat, anchorLon)
        }
    }

    /**
     * Computes tasteful, bounded dynamic marker scaling based on BOTH effective zoom and actual
     * screen-space crowding of visible vehicles.
     *
     * Guarantees markers never become microscopic (minimum radius scale 0.68x) while attenuating
     * overlapping ambient halos so high-density lines (18+ vehicles) remain crisp and legible.
     */
    fun computeDynamicMarkerMetrics(
        zoom: Double,
        projectedPointsPx: List<Pair<Float, Float>>,
        densityScale: Float,
        isCompactSquare: Boolean,
    ): WidgetMarkerVisualMetrics {
        val safeDensity = densityScale.coerceAtLeast(1.0f)
        val count = projectedPointsPx.size

        // 1. Gentle zoom factor: full size at corridor zoom (>= 13.4), modestly slimmer at citywide zoom (<= 11.2)
        val zoomT = ((zoom - 11.2) / (13.4 - 11.2)).toFloat().coerceIn(0f, 1f)
        val zoomFactor = 0.78f + 0.22f * zoomT

        // 2. Screen-space crowding factor: looks at both count and how many markers actually collide in dp
        val countRelief = when {
            count <= 6 -> 1.0f
            count >= 20 -> 0.84f
            else -> 1.0f - ((count - 6).toFloat() / 14f) * 0.16f
        }

        val overlapThresholdDp = if (isCompactSquare) 18f else 21f
        var crowdedMarkers = 0
        if (count >= 2) {
            for (i in 0 until count) {
                val (x1, y1) = projectedPointsPx[i]
                var nearestDp = Float.POSITIVE_INFINITY
                for (j in 0 until count) {
                    if (i == j) continue
                    val (x2, y2) = projectedPointsPx[j]
                    val distDp = hypot(x2 - x1, y2 - y1) / safeDensity
                    if (distDp < nearestDp) nearestDp = distDp
                }
                if (nearestDp < overlapThresholdDp) {
                    crowdedMarkers++
                }
            }
        }
        val crowdedRatio = if (count >= 3) crowdedMarkers.toFloat() / count.toFloat() else 0f
        val proximityRelief = 1.0f - (crowdedRatio * 0.15f)
        val crowdingFactor = min(countRelief, proximityRelief).coerceIn(0.80f, 1.0f)

        val radiusScale = (zoomFactor * crowdingFactor).coerceIn(0.68f, 1.0f)
        // Normalized openness t in [0 = very crowded/zoomed out, 1 = spacious/zoomed in]
        val openness = ((radiusScale - 0.68f) / (1.0f - 0.68f)).coerceIn(0f, 1f)

        return WidgetMarkerVisualMetrics(
            radiusScale = radiusScale,
            ringScale = 0.78f + 0.22f * openness,
            haloMultiplier = 1.24f + 0.66f * openness,
            haloAlpha = (24 + (42f * openness).roundToInt()).coerceIn(22, 66),
            routeGlowAlpha = (26 + (28f * openness).roundToInt()).coerceIn(24, 54),
        )
    }

    /**
     * Play-policy-compliant best-effort last-known location resolver for "Around Me" widget framing.
     *
     * Never requests `ACCESS_BACKGROUND_LOCATION` and never wakes GPS radios from the background:
     * reads only the OS passive/last-known fix (if foreground location permission is already granted)
     * and falls back to the last foreground fix cached by the app in [ToBusPreferences].
     */
    @SuppressLint("MissingPermission")
    fun resolveBestLastKnownTurinLocation(
        context: Context,
        prefs: ToBusPreferences,
        nowMillis: Long = System.currentTimeMillis(),
    ): GeoPoint? {
        val appContext = context.applicationContext
        val hasPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

        var bestLat: Double? = null
        var bestLon: Double? = null
        var bestTime = 0L

        // A widget updates with the app closed. Google Play counts reading the position there as background use, so that version keeps
        // to the last position seen with the app open
        if (hasPerm && !BuildConfig.IS_PLAY_STORE) {
            val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm != null) {
                val providers = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
                    add(LocationManager.GPS_PROVIDER)
                    add(LocationManager.NETWORK_PROVIDER)
                    add(LocationManager.PASSIVE_PROVIDER)
                }
                for (provider in providers) {
                    val loc = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
                    val age = nowMillis - loc.time
                    if (age in 0L..MAX_USER_LOCATION_AGE_MS &&
                        loc.latitude in TURIN_MIN_LAT..TURIN_MAX_LAT &&
                        loc.longitude in TURIN_MIN_LON..TURIN_MAX_LON &&
                        loc.time > bestTime
                    ) {
                        bestLat = loc.latitude
                        bestLon = loc.longitude
                        bestTime = loc.time
                    }
                }
            }
        }

        prefs.getLastKnownUserLocation()?.let { (lat, lon, ts) ->
            val age = nowMillis - ts
            if (age in 0L..MAX_USER_LOCATION_AGE_MS &&
                lat in TURIN_MIN_LAT..TURIN_MAX_LAT &&
                lon in TURIN_MIN_LON..TURIN_MAX_LON &&
                ts > bestTime
            ) {
                bestLat = lat
                bestLon = lon
                bestTime = ts
            }
        }

        val lat = bestLat ?: return null
        val lon = bestLon ?: return null
        return GeoPoint(lat, lon)
    }
}
