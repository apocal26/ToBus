package com.tobus

import com.tobus.data.model.AppLocale
import com.tobus.data.model.BusVehicle
import com.tobus.data.model.CameraState
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.RoutePattern
import com.tobus.data.model.TransitStop
import com.tobus.data.model.VehicleStopStatus
import com.tobus.data.model.WidgetCameraMode
import com.tobus.data.model.WidgetDirectionFilter
import com.tobus.data.model.WidgetFramingRadius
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
}
