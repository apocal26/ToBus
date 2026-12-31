package com.tobus

import com.tobus.core.AppLocale
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.VehicleStopStatus
import com.tobus.map.TransitMapBitmapRenderer
import com.tobus.map.WidgetMapCameraAndScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFramingAndScalingTest {

    private fun sampleNorthSouthLine4Patterns(): List<RoutePattern> {
        // Straight north-south corridor in Turin (~10 km along Corso Unione Sovietica -> Falchera)
        val dir0Points = (0..40).map { i ->
            GeoPoint(lat = 45.020 + i * 0.0022, lon = 7.668 + i * 0.0005)
        }
        val dir1Points = dir0Points.reversed()
        return listOf(
            RoutePattern(
                id = "4_0",
                name = "Linea 4 → Falchera Cap",
                directionId = 0,
                segments = listOf(dir0Points),
                stops = listOf(
                    TransitStop("250", "250", "San Quintino", 45.064, 7.678, directionId = 0, sequence = 20),
                ),
            ),
            RoutePattern(
                id = "4_1",
                name = "Linea 4 → Strada del Drosso",
                directionId = 1,
                segments = listOf(dir1Points),
                stops = listOf(
                    TransitStop("251", "251", "San Quintino Sud", 45.064, 7.678, directionId = 1, sequence = 20),
                ),
            ),
        )
    }

    private fun sampleVehicle(
        id: String,
        directionId: Int?,
        lat: Double = 45.064,
        lon: Double = 7.678,
        nowMillis: Long = 1_750_000_000_000L,
    ): BusVehicle = BusVehicle(
        entityId = "v_$id",
        vehicleId = id,
        label = id,
        rawRouteId = "4",
        lineCode = "4",
        tripId = "t_$id",
        directionId = directionId,
        latitude = lat,
        longitude = lon,
        bearing = if (directionId == 1) 180f else 0f,
        speedKmh = 22f,
        timestampSeconds = (nowMillis / 1000L) - 10L,
        stopId = "250",
        status = VehicleStopStatus.IN_TRANSIT_TO,
        fetchedAtMillis = nowMillis,
    )

    @Test
    fun dynamicMarkerMetrics_staysFullSizeWhenUncrowdedAndZoomedIn() {
        val sparsePoints = listOf(
            120f to 140f,
            340f to 220f,
            560f to 310f,
        )
        val metrics = WidgetMapCameraAndScale.computeDynamicMarkerMetrics(
            zoom = 13.8,
            projectedPointsPx = sparsePoints,
            densityScale = 2.5f,
            isCompactSquare = false,
        )
        assertEquals(1.0f, metrics.radiusScale, 0.001f)
        assertEquals(1.0f, metrics.ringScale, 0.001f)
        assertTrue(metrics.haloMultiplier >= 1.85f)
        assertTrue(metrics.haloAlpha >= 60)
    }

    @Test
    fun dynamicMarkerMetrics_scalesCleanlyOnDense18TramLine4WithoutBecomingMicroscopic() {
        // 18 overlapping trams along a narrow vertical corridor at wide zoom (like Line 4 in 4x2 widget)
        val crowdedPoints = (0 until 18).map { i ->
            420f + (i % 2) * 8f to 160f + i * 16f
        }
        val metrics = WidgetMapCameraAndScale.computeDynamicMarkerMetrics(
            zoom = 11.4,
            projectedPointsPx = crowdedPoints,
            densityScale = 2.75f,
            isCompactSquare = false,
        )
        assertTrue("Radius scale should be reduced for readability, got ${metrics.radiusScale}", metrics.radiusScale in 0.68f..0.78f)
        assertTrue("Halo multiplier should tighten under density, got ${metrics.haloMultiplier}", metrics.haloMultiplier <= 1.40f)
        assertTrue("Halo alpha should attenuate under density, got ${metrics.haloAlpha}", metrics.haloAlpha <= 36)
        assertTrue("Route glow alpha should attenuate under density, got ${metrics.routeGlowAlpha}", metrics.routeGlowAlpha <= 36)
    }

    @Test
    fun anchorFramedCamera_neverOverZoomsAndOrdersCompactBalancedWideCleanly() {
        val patterns = sampleNorthSouthLine4Patterns()
        val compact = WidgetMapCameraAndScale.computeAnchorFramedCamera(
            anchorLat = 45.064,
            anchorLon = 7.678,
            radiusMeters = WidgetFramingRadius.COMPACT.radiusMeters,
            patterns = patterns,
            directionIdHint = 0,
            viewportWidthPx = 920,
            viewportHeightPx = 460,
            isCompactSquare = false,
        )
        val balanced = WidgetMapCameraAndScale.computeAnchorFramedCamera(
            anchorLat = 45.064,
            anchorLon = 7.678,
            radiusMeters = WidgetFramingRadius.BALANCED.radiusMeters,
            patterns = patterns,
            directionIdHint = 0,
            viewportWidthPx = 920,
            viewportHeightPx = 460,
            isCompactSquare = false,
        )
        val wide = WidgetMapCameraAndScale.computeAnchorFramedCamera(
            anchorLat = 45.064,
            anchorLon = 7.678,
            radiusMeters = WidgetFramingRadius.WIDE.radiusMeters,
            patterns = patterns,
            directionIdHint = 0,
            viewportWidthPx = 920,
            viewportHeightPx = 460,
            isCompactSquare = false,
        )

        // All zooms must remain in the safe corridor band [11.8, 14.6] (never ultra-zoomed to 10m!)
        assertTrue("Compact zoom ${compact.zoom} out of safe bounds", compact.zoom in 11.8..14.6)
        assertTrue("Balanced zoom ${balanced.zoom} out of safe bounds", balanced.zoom in 11.8..14.6)
        assertTrue("Wide zoom ${wide.zoom} out of safe bounds", wide.zoom in 11.8..14.6)

        // Strictly ordered: compact > balanced > wide
        assertTrue("Expected compact (${compact.zoom}) > balanced (${balanced.zoom})", compact.zoom > balanced.zoom)
        assertTrue("Expected balanced (${balanced.zoom}) > wide (${wide.zoom})", balanced.zoom > wide.zoom)
    }

    @Test
    fun upstreamLookahead_shiftsTowardApproachingVehiclesAlongDirection() {
        val patterns = sampleNorthSouthLine4Patterns()
        val anchorLat = 45.064
        val anchorLon = 7.678

        // Direction 0 runs South -> North, so upstream (approaching buses) is South (lower latitude)
        val biasedDir0 = WidgetMapCameraAndScale.computeUpstreamBiasedCenter(
            anchorLat = anchorLat,
            anchorLon = anchorLon,
            patterns = patterns,
            directionIdHint = 0,
            lookaheadMeters = 550.0,
        )
        assertTrue(
            "Dir 0 upstream center (${biasedDir0.lat}) should be south of anchor ($anchorLat)",
            biasedDir0.lat < anchorLat - 0.002,
        )

        // Direction 1 runs North -> South, so upstream (approaching buses) is North (higher latitude)
        val biasedDir1 = WidgetMapCameraAndScale.computeUpstreamBiasedCenter(
            anchorLat = anchorLat,
            anchorLon = anchorLon,
            patterns = patterns,
            directionIdHint = 1,
            lookaheadMeters = 550.0,
        )
        assertTrue(
            "Dir 1 upstream center (${biasedDir1.lat}) should be north of anchor ($anchorLat)",
            biasedDir1.lat > anchorLat + 0.002,
        )
    }

    @Test
    fun anchorNearRouteOrTurin_acceptsTurinAndRejectsOutOfAreaOrNaN() {
        val patterns = sampleNorthSouthLine4Patterns()
        assertTrue(WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(45.064, 7.678, patterns))
        assertFalse(WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(45.4642, 9.1900, patterns)) // Milan
        assertFalse(WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(0.0, 0.0, patterns))
        assertFalse(WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(Double.NaN, 7.678, patterns))
    }

    /** Real case, line 4 on 24/12 at 21:31: the widget said "11 tram" while the app said 8 active. */
    @Test
    fun widgetCount_leavesOutTramsDrivingBackToTheDepot() {
        val now = 1_750_000_000_000L
        val patterns = sampleNorthSouthLine4Patterns()
        val onRoute = sampleVehicle("8035", directionId = 0, nowMillis = now)
        // Tram 8029 as sent by the feed: line 4, no trip, in the street away from the route.
        val returning = sampleVehicle("8029", directionId = 0, nowMillis = now)
            .copy(latitude = 45.08091, longitude = 7.67134, tripId = null, directionId = null)

        val shown = WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = listOf(onRoute, returning),
            routePatterns = patterns,
            hideInactive = true,
            directionFilter = WidgetDirectionFilter.BOTH,
            nowMillis = now,
        )

        assertEquals("It stays on the map", listOf("8035", "8029"), shown.map { it.vehicleId })
        assertEquals(1, WidgetMapCameraAndScale.countActiveVehicles(shown, patterns, now))
        assertEquals(0 to 1, WidgetMapCameraAndScale.countIdleVehicles(shown, patterns, now))
    }

    @Test
    fun aTramWithAnOldPositionIsNeitherInDepotNorOffRoute() {
        val now = 1_750_000_000_000L
        val patterns = sampleNorthSouthLine4Patterns()
        val silent = sampleVehicle("8035", directionId = 0, nowMillis = now - 20 * 60_000L)

        assertEquals(0, WidgetMapCameraAndScale.countActiveVehicles(listOf(silent), patterns, now))
        assertEquals(0 to 0, WidgetMapCameraAndScale.countIdleVehicles(listOf(silent), patterns, now))
    }

    @Test
    fun widgetStatus_neverContradictsTheMapAndFitsNarrowWidgets() {
        // The CI server is not in Italian: fix the language and put it back.
        val previousLocale = AppLocale.getTestLocaleOverride()
        AppLocale.setTestLocaleOverride(true)
        try {
            fun label(active: Int, shown: Int, depot: Int = 0, offRoute: Int = 0, numberOnly: Boolean = false, nonLive: Boolean = false) =
                WidgetMapCameraAndScale.vehicleStatusLabel(active, shown, depot, offRoute, true, nonLive, numberOnly)

            assertEquals("8 tram", label(active = 8, shown = 11))
            assertEquals("8", label(active = 8, shown = 11, numberOnly = true))
            assertEquals("3 fuori linea", label(active = 0, shown = 3, offRoute = 3))
            assertEquals("Same words as the app", "2 in deposito", label(active = 0, shown = 3, depot = 2, offRoute = 1))
            assertEquals("An old position is not a detour", "0 attivi", label(active = 0, shown = 1))
            assertEquals("Nessun tram", label(active = 0, shown = 0))
            assertEquals("M1", label(active = 0, shown = 0, numberOnly = true, nonLive = true))

            fun short(active: Int, shown: Int, depot: Int = 0, offRoute: Int = 0, tram: Boolean = true, nonLive: Boolean = false) =
                WidgetMapCameraAndScale.vehicleStatusLabel(active, shown, depot, offRoute, tram, nonLive, true, hasRoomForShortWords = true)
            assertEquals("8", short(active = 8, shown = 11))
            assertEquals("2 fuori", short(active = 0, shown = 2, offRoute = 2))
            assertEquals("2 dep.", short(active = 0, shown = 3, depot = 2, offRoute = 1))
            assertEquals("0 attivi", short(active = 0, shown = 1))
            assertEquals("0 bus", short(active = 0, shown = 0, tram = false))
            assertEquals("M1", short(active = 0, shown = 0, nonLive = true))
        } finally {
            AppLocale.setTestLocaleOverride(previousLocale)
        }
    }

    @Test
    fun directionFilters_filterVehiclesAndPatternsConsistently() {
        val now = 1_750_000_000_000L
        val patterns = sampleNorthSouthLine4Patterns()
        val vehicles = listOf(
            sampleVehicle("8001", directionId = 0, nowMillis = now),
            sampleVehicle("8002", directionId = 0, nowMillis = now),
            sampleVehicle("8003", directionId = 1, nowMillis = now),
        )

        val both = WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = vehicles,
            routePatterns = patterns,
            hideInactive = false,
            directionFilter = WidgetDirectionFilter.BOTH,
            nowMillis = now,
        )
        assertEquals(3, both.size)

        val dir0 = WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = vehicles,
            routePatterns = patterns,
            hideInactive = false,
            directionFilter = WidgetDirectionFilter.DIR_0,
            nowMillis = now,
        )
        assertEquals(listOf("8001", "8002"), dir0.map { it.vehicleId })

        val dir1 = WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = vehicles,
            routePatterns = patterns,
            hideInactive = false,
            directionFilter = WidgetDirectionFilter.DIR_1,
            nowMillis = now,
        )
        assertEquals(listOf("8003"), dir1.map { it.vehicleId })

        val dir1Patterns = WidgetMapCameraAndScale.filterRoutePatternsForWidget(patterns, WidgetDirectionFilter.DIR_1)
        assertEquals(1, dir1Patterns.size)
        assertEquals(1, dir1Patterns.first().directionId)
    }

    @Test
    fun resolveAnchorFavoriteStop_prefersExplicitThenDirectionMatchThenSameLine() {
        val favs = listOf(
            FavoriteStop("100", "100", "Porta Nuova", 45.062, 7.678, lineCode = "15", directionId = 0),
            FavoriteStop("250", "250", "San Quintino", 45.064, 7.678, lineCode = "4", directionId = 0),
            FavoriteStop("251", "251", "San Quintino Sud", 45.064, 7.678, lineCode = "4", directionId = 1),
        )

        val explicit = WidgetMapCameraAndScale.resolveAnchorFavoriteStop(
            lineCode = "4",
            preferredStopId = "251",
            favoriteStops = favs,
            directionFilter = WidgetDirectionFilter.BOTH,
        )
        assertEquals("251", explicit?.stopId)

        val dirMatch = WidgetMapCameraAndScale.resolveAnchorFavoriteStop(
            lineCode = "4",
            preferredStopId = null,
            favoriteStops = favs,
            directionFilter = WidgetDirectionFilter.DIR_1,
        )
        assertEquals("251", dirMatch?.stopId)

        val noLineMatch = WidgetMapCameraAndScale.resolveAnchorFavoriteStop(
            lineCode = "55",
            preferredStopId = null,
            favoriteStops = favs,
            directionFilter = WidgetDirectionFilter.BOTH,
        )
        assertNull(noLineMatch)
    }

    /** Real pair on line 63/: the GTFS id of Giambone (152) is also the public code of Guala, 900 m away. */
    @Test
    fun resolveAnchorFavoriteStop_neverMistakesAnIdForTheCodeOfAnotherStop() {
        val guala = FavoriteStop("584", "152", "Guala", 45.02439, 7.64329, lineCode = "63/", directionId = 0)
        val giambone = FavoriteStop("152", "1128", "Giambone", 45.03068, 7.65174, lineCode = "63/", directionId = 1)
        fun anchor(saved: String, favorites: List<FavoriteStop>) = WidgetMapCameraAndScale.resolveAnchorFavoriteStop(
            lineCode = "63/",
            preferredStopId = saved,
            favoriteStops = favorites,
            directionFilter = WidgetDirectionFilter.BOTH,
        )?.name

        assertEquals("Giambone", anchor("152", listOf(guala, giambone)))
        assertEquals("Giambone", anchor("152", listOf(giambone, guala)))
        // A value that is nobody's id is still accepted as a public code.
        assertEquals("Guala", anchor("152", listOf(guala)))
    }

    @Test
    fun enumIds_roundTripCleanlyAndPreserveLegacyIds() {
        assertEquals(WidgetCameraMode.AUTO_FIT_BUSES, WidgetCameraMode.fromId("auto_fit"))
        assertEquals(WidgetCameraMode.AROUND_FAVORITE_STOP, WidgetCameraMode.fromId("around_stop"))
        assertEquals(WidgetCameraMode.AROUND_ME, WidgetCameraMode.fromId("around_me"))
        assertEquals(WidgetCameraMode.FIXED_AREA, WidgetCameraMode.fromId("fixed_area"))
        assertEquals(WidgetCameraMode.AUTO_FIT_BUSES, WidgetCameraMode.fromId("unknown"))

        WidgetFramingRadius.entries.forEach { radius ->
            assertEquals(radius, WidgetFramingRadius.fromId(radius.id))
        }
        assertEquals(WidgetFramingRadius.BALANCED, WidgetFramingRadius.fromId(null))

        WidgetDirectionFilter.entries.forEach { dir ->
            assertEquals(dir, WidgetDirectionFilter.fromId(dir.id))
        }
        assertNotNull(WidgetDirectionFilter.DIR_0.directionId)
        assertEquals(0, WidgetDirectionFilter.DIR_0.directionId)
        assertEquals(1, WidgetDirectionFilter.DIR_1.directionId)
        assertNull(WidgetDirectionFilter.BOTH.directionId)
    }

    @Test
    fun visibleTileGrid_coversFullWidgetEdgesWithoutOffByOneOrOverFetch() {
        // Exact Metro M1 4x2 widget scenario (where old +0.65 zoom & ceil() fetched 40+ tiles and starved the left edge)
        val camera = CameraState(centerLat = 45.051, centerLon = 7.648, zoom = 11.93)
        val widthPx = 947
        val heightPx = 437
        val grid = TransitMapBitmapRenderer.computeVisibleTileGrid(
            camera = camera,
            widthPx = widthPx,
            heightPx = heightPx,
        )

        val leftEdge = grid.minTileX * grid.drawnTileSize - grid.topLeftWorldX
        val rightEdge = (grid.maxTileX + 1) * grid.drawnTileSize - grid.topLeftWorldX
        val topEdge = grid.minTileY * grid.drawnTileSize - grid.topLeftWorldY
        val bottomEdge = (grid.maxTileY + 1) * grid.drawnTileSize - grid.topLeftWorldY

        // 100% edge-to-edge coverage (no uncovered border strips)
        assertTrue("Left edge not covered: $leftEdge", leftEdge <= 0.0)
        assertTrue("Right edge not covered: $rightEdge < $widthPx", rightEdge >= widthPx.toDouble())
        assertTrue("Top edge not covered: $topEdge", topEdge <= 0.0)
        assertTrue("Bottom edge not covered: $bottomEdge < $heightPx", bottomEdge >= heightPx.toDouble())

        // No wasted completely off-screen trailing column/row
        val lastColLeft = grid.maxTileX * grid.drawnTileSize - grid.topLeftWorldX
        val lastRowTop = grid.maxTileY * grid.drawnTileSize - grid.topLeftWorldY
        assertTrue("Extra off-screen right tile fetched (starts at $lastColLeft >= $widthPx)", lastColLeft < widthPx.toDouble())
        assertTrue("Extra off-screen bottom tile fetched (starts at $lastRowTop >= $heightPx)", lastRowTop < heightPx.toDouble())

        // Bounded concurrency: 4x2 widget must stay well under OkHttp's per-host pool (<= 20 tiles)
        assertTrue("Tile count ${grid.tileCount} too high for 4x2 widget", grid.tileCount in 6..20)
    }

    @Test
    fun widgetAutoFitPadding_keepsFullRouteAndMarkersInsideAllWidgetSizesWithTighterFraming() {
        val northSouthPatterns = sampleNorthSouthLine4Patterns()
        // East-west corridor (e.g. Metro M1 / Line 13)
        val eastWestPoints = (0..40).map { i ->
            GeoPoint(lat = 45.068 + i * 0.0003, lon = 7.590 + i * 0.0032)
        }
        val eastWestPatterns = listOf(
            RoutePattern(
                id = "EW_0",
                name = "Est-Ovest",
                directionId = 0,
                segments = listOf(eastWestPoints),
                stops = emptyList(),
            ),
        )

        val widgetSizes = listOf(
            // (widthPx, heightPx, densityScale, isCompactSquare)
            Triple(440, 440, 2.75f) to true,   // 2×2 square
            Triple(880, 300, 2.75f) to false,  // 4×1 short wide
            Triple(880, 455, 2.75f) to false,  // 4×2 standard wide
            Triple(880, 680, 2.75f) to false,  // 4×3 tall
            Triple(880, 880, 2.75f) to false,  // 4×4 large
        )

        for (patterns in listOf(northSouthPatterns, eastWestPatterns)) {
            val allPts = patterns.flatMap { it.points }
            for ((dims, isSquare) in widgetSizes) {
                val (w, h, scale) = dims
                val pad = TransitMapBitmapRenderer.computeWidgetAutoFitPadding(w, h, scale, isSquare)
                val cam = com.tobus.map.WebMercator.computeAutoFitCamera(
                    vehicles = emptyList(),
                    patterns = patterns,
                    viewportWidthPx = w,
                    viewportHeightPx = h,
                    paddingFraction = pad.horizontalFraction,
                    maxZoom = if (isSquare) 14.0 else 14.6,
                    topPaddingFraction = pad.topFraction,
                    bottomPaddingFraction = pad.bottomFraction,
                )

                // Every route vertex must keep at least 11dp (~marker ring radius + buffer) from every edge
                val minSafeEdgePx = 11f * scale
                for (pt in allPts) {
                    val (sx, sy) = com.tobus.map.WebMercator.latLonToScreenOffset(
                        pt.lat,
                        pt.lon,
                        cam,
                        w.toFloat(),
                        h.toFloat(),
                    )
                    assertTrue("Point clipped left ($sx < $minSafeEdgePx) in ${w}x$h", sx >= minSafeEdgePx)
                    assertTrue("Point clipped right ($sx > ${w - minSafeEdgePx}) in ${w}x$h", sx <= w - minSafeEdgePx)
                    assertTrue("Point clipped top ($sy < $minSafeEdgePx) in ${w}x$h", sy >= minSafeEdgePx)
                    assertTrue("Point clipped bottom ($sy > ${h - minSafeEdgePx}) in ${w}x$h", sy <= h - minSafeEdgePx)
                }
            }
        }

        // Verify 4×2 Line 4 zooms noticeably closer than the previous 0.24/0.17/0.14 padding
        val pad4x2 = TransitMapBitmapRenderer.computeWidgetAutoFitPadding(880, 455, 2.75f, false)
        val newCam = com.tobus.map.WebMercator.computeAutoFitCamera(
            vehicles = emptyList(),
            patterns = northSouthPatterns,
            viewportWidthPx = 880,
            viewportHeightPx = 455,
            paddingFraction = pad4x2.horizontalFraction,
            maxZoom = 14.6,
            topPaddingFraction = pad4x2.topFraction,
            bottomPaddingFraction = pad4x2.bottomFraction,
        )
        val oldCam = com.tobus.map.WebMercator.computeAutoFitCamera(
            vehicles = emptyList(),
            patterns = northSouthPatterns,
            viewportWidthPx = 880,
            viewportHeightPx = 455,
            paddingFraction = 0.14,
            maxZoom = 14.2,
            topPaddingFraction = 0.24,
            bottomPaddingFraction = 0.17,
        )
        assertTrue(
            "Expected tighter framing zoom (${newCam.zoom}) > old zoom (${oldCam.zoom})",
            newCam.zoom > oldCam.zoom + 0.15,
        )
    }

    private data class HudRect(val name: String, val left: Double, val top: Double, val right: Double, val bottom: Double) {
        fun contains(x: Double, y: Double): Boolean = x in left..right && y in top..bottom
    }

    private fun cornerHudRectsFor(widthDp: Double, heightDp: Double, isCompactSquare: Boolean): List<HudRect> =
        if (isCompactSquare) {
            val tlRight = minOf(widthDp - 50.0, if (widthDp >= 162.0) 96.0 else 84.0)
            val creditH = if (widthDp < 150.0) 24.0 else 16.0
            listOf(
                HudRect("header", 8.0, 8.0, tlRight, 42.0),
                HudRect("refresh", widthDp - 44.0, 8.0, widthDp - 8.0, 44.0),
                HudRect("time", 8.0, heightDp - 30.0, 56.0, heightDp - 8.0),
                HudRect("credit", maxOf(54.0, widthDp - 106.0), heightDp - creditH, widthDp - 12.0, heightDp - 5.0),
            )
        } else {
            // Measured from widget_bus_map.xml resized to 2x2 (172.2 x 224.0 dp) on Pixel Launcher emulator.
            val tlRight = minOf(widthDp - 56.0, 105.0)
            val creditH = if (widthDp < 155.0) 24.0 else 18.0
            listOf(
                HudRect("header", 9.9, 13.3, tlRight, 46.5),
                HudRect("refresh", widthDp - 50.0, 9.9, widthDp - 9.9, 49.9),
                HudRect("time", 9.9, heightDp - 33.1, 58.7, heightDp - 9.9),
                HudRect("credit", maxOf(62.0, widthDp - 110.0), heightDp - creditH, widthDp - 14.0, heightDp - 7.0),
            )
        }

    private fun realSimplifiedLine4Patterns(): List<RoutePattern> {
        val dir0 = listOf(
            GeoPoint(45.1252, 7.7176), // Falchera Cap
            GeoPoint(45.1060, 7.7055), // Stura / C.so Giulio Cesare
            GeoPoint(45.0920, 7.6970), // Barriera di Milano
            GeoPoint(45.0755, 7.6845), // Porta Palazzo
            GeoPoint(45.0706, 7.6845), // Piazza Castello
            GeoPoint(45.0627, 7.6788), // Porta Nuova
            GeoPoint(45.0550, 7.6710), // C.so Turati
            GeoPoint(45.0435, 7.6580), // C.so Unione Sovietica
            GeoPoint(45.0270, 7.6410), // Piazzale Caio Mario
            GeoPoint(45.0155, 7.6305), // Mirafiori Sud
            GeoPoint(45.0086, 7.6245), // Strada del Drosso Cap
        )
        return listOf(
            RoutePattern(id = "4_0", name = "Linea 4 → Strada del Drosso", directionId = 0, segments = listOf(dir0)),
            RoutePattern(id = "4_1", name = "Linea 4 → Falchera", directionId = 1, segments = listOf(dir0.reversed())),
        )
    }

    @Test
    fun compactSquareWidget_line4TerminiStayClearOfCornerOverlaysAt172x224() {
        val patterns = realSimplifiedLine4Patterns()
        val termini = listOf(
            "Falchera" to GeoPoint(45.1252, 7.7176),
            "Strada del Drosso" to GeoPoint(45.0086, 7.6245),
        )
        data class Case(val label: String, val screenW: Double, val screenH: Double, val bmpW: Int, val bmpH: Int, val density: Float, val isSquare: Boolean)
        val cases = listOf(
            Case("square_direct_172x224", 172.0, 224.0, 473, 616, 2.75f, true),
            Case("square_updater_172x224", 172.2, 224.0, 580, 755, 3.0f, true),
            Case("narrow_resized_172x224", 172.2, 224.0, 451, 588, 2.625f, false),
        )

        for (c in cases) {
            val cam = TransitMapBitmapRenderer.computeWidgetAutoFitCamera(
                vehicles = emptyList(),
                patterns = patterns,
                widthPx = c.bmpW,
                heightPx = c.bmpH,
                densityScale = c.density,
                isCompactSquare = c.isSquare,
            )
            val rects = cornerHudRectsFor(c.screenW, c.screenH, c.isSquare)
            for ((name, pt) in termini) {
                val (bx, by) = com.tobus.map.WebMercator.latLonToScreenOffset(
                    pt.lat,
                    pt.lon,
                    cam,
                    c.bmpW.toFloat(),
                    c.bmpH.toFloat(),
                )
                val sx = bx * (c.screenW / c.bmpW)
                val sy = by * (c.screenH / c.bmpH)
                val hit = rects.firstOrNull { it.contains(sx, sy) }
                assertNull(
                    "${c.label}: $name at (${"%.1f".format(sx)}, ${"%.1f".format(sy)}) dp falls under ${hit?.name} $hit",
                    hit,
                )
            }
        }
    }

    private fun compactSquareTestLines(): List<Pair<String, List<RoutePattern>>> {
        val line4 = realSimplifiedLine4Patterns()
        val line15Pts = listOf(
            GeoPoint(45.0793, 7.7347), // Sassi / Piazza Coriolano
            GeoPoint(45.0735, 7.7120), // Corso Belgio
            GeoPoint(45.0680, 7.6930), // Via Po
            GeoPoint(45.0708, 7.6860), // Piazza Castello
            GeoPoint(45.0655, 7.6790), // Via XX Settembre
            GeoPoint(45.0610, 7.6695), // Corso Re Umberto
            GeoPoint(45.0625, 7.6510), // Corso Racconigi
            GeoPoint(45.0615, 7.6350), // Pozzo Strada
            GeoPoint(45.0558, 7.6176), // Via Brissogne
        )
        val line13Pts = listOf(
            GeoPoint(45.0785, 7.6315), // Piazza Campanella
            GeoPoint(45.0760, 7.6480), // Corso Francia
            GeoPoint(45.0744, 7.6683), // Piazza XVIII Dicembre
            GeoPoint(45.0717, 7.6742), // Via Cernaia
            GeoPoint(45.0710, 7.6852), // Piazza Castello
            GeoPoint(45.0667, 7.6924), // Via Po
            GeoPoint(45.0625, 7.6990), // Gran Madre
        )
        val line16LoopPts = listOf(
            GeoPoint(45.0756, 7.6843), // Piazza Repubblica
            GeoPoint(45.0778, 7.6650),
            GeoPoint(45.0740, 7.6580),
            GeoPoint(45.0645, 7.6695),
            GeoPoint(45.0626, 7.6788),
            GeoPoint(45.0510, 7.6820),
            GeoPoint(45.0545, 7.6930),
            GeoPoint(45.0648, 7.6955),
            GeoPoint(45.0715, 7.6920),
            GeoPoint(45.0756, 7.6843),
        )
        val metroM1Pts = listOf(
            GeoPoint(45.0768, 7.5906), // Fermi
            GeoPoint(45.0752, 7.6064), // Paradiso
            GeoPoint(45.0755, 7.6177), // Marche
            GeoPoint(45.0748, 7.6480), // Rivoli
            GeoPoint(45.0719, 7.6666), // Porta Susa
            GeoPoint(45.0680, 7.6695), // Vinzaglio
            GeoPoint(45.0621, 7.6786), // Porta Nuova
            GeoPoint(45.0517, 7.6752), // Nizza
            GeoPoint(45.0309, 7.6673), // Lingotto
            GeoPoint(45.0156, 7.6620), // Bengasi
        )
        return listOf(
            "Line 4" to line4,
            "Line 15" to listOf(RoutePattern("15_0", "Linea 15", 0, listOf(line15Pts))),
            "Line 13 (horizontal)" to listOf(RoutePattern("13_0", "Linea 13", 0, listOf(line13Pts))),
            "Line 16 (circular)" to listOf(RoutePattern("16_0", "Linea 16", 0, listOf(line16LoopPts))),
            "Metro M1" to listOf(RoutePattern("M1_0", "Metro M1", 0, listOf(metroM1Pts))),
        )
    }

    /** Seen on 26/12/2026: the terminus was free, but the tram waiting there was half under the clock. */
    @Test
    fun compactSquareWidget_aTramWaitingAtTheTerminusIsWhole() {
        val cam = TransitMapBitmapRenderer.computeWidgetAutoFitCamera(
            vehicles = emptyList(),
            patterns = realSimplifiedLine4Patterns(),
            widthPx = 451,
            heightPx = 588,
            densityScale = 2.625f,
            isCompactSquare = false,
        )
        for (pt in listOf(GeoPoint(45.1252, 7.7176), GeoPoint(45.0086, 7.6245))) {
            val (x, y) = com.tobus.map.WebMercator.latLonToScreenOffset(pt.lat, pt.lon, cam, 451f, 588f)
            for (rect in cornerHudRectsFor(172.2, 224.0, isCompactSquare = false)) {
                val dx = maxOf(rect.left - x / 2.625, x / 2.625 - rect.right, 0.0)
                val dy = maxOf(rect.top - y / 2.625, y / 2.625 - rect.bottom, 0.0)
                assertTrue("${rect.name} is ${maxOf(dx, dy)} dp from the terminus", maxOf(dx, dy) >= 8.5)
            }
        }
    }

    @Test
    fun compactSquareWidget_allRouteShapesStayClearAcrossAllSquareSizes() {
        data class SizeCase(val label: String, val screenW: Double, val screenH: Double, val bmpW: Int, val bmpH: Int, val density: Float, val isSquare: Boolean)
        val sizes = listOf(
            SizeCase("sq_110x110_direct", 110.0, 110.0, 302, 302, 2.75f, true),
            SizeCase("sq_120x120_updater", 120.0, 120.0, 420, 420, 3.0f, true),
            SizeCase("sq_160x160_direct", 160.0, 160.0, 440, 440, 2.75f, true),
            SizeCase("sq_160x160_updater", 160.0, 160.0, 560, 560, 3.0f, true),
            SizeCase("sq_172x224_direct", 172.0, 224.0, 473, 616, 2.75f, true),
            SizeCase("sq_172x224_updater", 172.2, 224.0, 580, 755, 3.0f, true),
            SizeCase("wide_resized_172x224", 172.2, 224.0, 451, 588, 2.625f, false),
        )

        val line4 = realSimplifiedLine4Patterns()
        for ((lineName, patterns) in compactSquareTestLines()) {
            val allPts = patterns.flatMap { it.points }
            val termini = patterns.flatMap { listOf(it.points.first(), it.points.last()) }
            for (s in sizes) {
                val cam = TransitMapBitmapRenderer.computeWidgetAutoFitCamera(
                    vehicles = emptyList(),
                    patterns = patterns,
                    widthPx = s.bmpW,
                    heightPx = s.bmpH,
                    densityScale = s.density,
                    isCompactSquare = s.isSquare,
                )
                val rects = cornerHudRectsFor(s.screenW, s.screenH, s.isSquare)
                for (pt in termini) {
                    val (bx, by) = com.tobus.map.WebMercator.latLonToScreenOffset(
                        pt.lat,
                        pt.lon,
                        cam,
                        s.bmpW.toFloat(),
                        s.bmpH.toFloat(),
                    )
                    val sx = bx * (s.screenW / s.bmpW)
                    val sy = by * (s.screenH / s.bmpH)
                    val hit = rects.firstOrNull { it.contains(sx, sy) }
                    assertNull(
                        "$lineName in ${s.label}: terminus (${"%.1f".format(sx)}, ${"%.1f".format(sy)}) dp falls under ${hit?.name} $hit",
                        hit,
                    )
                }

                // All route vertices stay inside the widget with a safe outer edge margin.
                val minEdgeDp = if (s.bmpW.toDouble() / s.density > s.screenW * 1.05) 10.5 else 11.0
                for (pt in allPts) {
                    val (bx, by) = com.tobus.map.WebMercator.latLonToScreenOffset(
                        pt.lat,
                        pt.lon,
                        cam,
                        s.bmpW.toFloat(),
                        s.bmpH.toFloat(),
                    )
                    val sx = bx * (s.screenW / s.bmpW)
                    val sy = by * (s.screenH / s.bmpH)
                    assertTrue(
                        "$lineName in ${s.label}: vertex clipped (${"%.1f".format(sx)}, ${"%.1f".format(sy)}) in ${s.screenW}x${s.screenH}",
                        sx >= minEdgeDp && sx <= s.screenW - minEdgeDp && sy >= minEdgeDp && sy <= s.screenH - minEdgeDp,
                    )
                }
            }
        }

        // Line 4 at 172x224 must not zoom out meaningfully compared to the old uniform-padding camera.
        val newCam = TransitMapBitmapRenderer.computeWidgetAutoFitCamera(emptyList(), line4, 473, 616, 2.75f, true)
        val oldPad = TransitMapBitmapRenderer.computeWidgetAutoFitPadding(473, 616, 2.75f, true)
        val oldCam = com.tobus.map.WebMercator.computeAutoFitCamera(
            vehicles = emptyList(),
            patterns = line4,
            viewportWidthPx = 473,
            viewportHeightPx = 616,
            paddingFraction = oldPad.horizontalFraction,
            maxZoom = 14.0,
            topPaddingFraction = oldPad.topFraction,
            bottomPaddingFraction = oldPad.bottomFraction,
        )
        assertTrue(
            "Expected Line 4 zoom (${newCam.zoom}) to stay at least as close as old zoom (${oldCam.zoom})",
            newCam.zoom >= oldCam.zoom - 0.05,
        )
    }

    @Test
    fun wideWidgetAutoFitCamera_matchesLegacyPaddingFramingUnchanged() {
        val line4 = realSimplifiedLine4Patterns()
        for ((w, h) in listOf(880 to 455, 880 to 680)) {
            val pad = TransitMapBitmapRenderer.computeWidgetAutoFitPadding(w, h, 2.75f, false)
            val expected = com.tobus.map.WebMercator.computeAutoFitCamera(
                vehicles = emptyList(),
                patterns = line4,
                viewportWidthPx = w,
                viewportHeightPx = h,
                paddingFraction = pad.horizontalFraction,
                maxZoom = 14.6,
                topPaddingFraction = pad.topFraction,
                bottomPaddingFraction = pad.bottomFraction,
            )
            val actual = TransitMapBitmapRenderer.computeWidgetAutoFitCamera(
                vehicles = emptyList(),
                patterns = line4,
                widthPx = w,
                heightPx = h,
                densityScale = 2.75f,
                isCompactSquare = false,
            )
            assertEquals(expected, actual)
        }
    }
}
