package com.tobus.map

import com.tobus.core.haversineMeters
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.CameraState
import com.tobus.data.model.settings.MapStyle
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.data.model.settings.WidgetCameraMode
import com.tobus.data.model.settings.WidgetDirectionFilter
import com.tobus.data.model.settings.WidgetFramingRadius
import com.tobus.data.model.settings.WidgetMapConfig
import com.tobus.data.model.settings.WidgetThemeMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.FavoriteStop
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Renders ultra-clean, uncluttered Dark Translucent Glass map bitmaps for Home Screen Widgets:
 * - Uses the background without words of [PlainMapPainter]
 * - Frames the ENTIRE route geometry cleanly so the line is never clipped
 * - Clean directional bus markers WITHOUT noisy fleet number pills
 * - Automatically hides or dims depot/stale ghost buses
 * - Marks user's favorite stops on the line with subtle golden stars
 */
object TransitMapBitmapRenderer {

    private const val COLOR_GOLD = 0xFFFBBF24.toInt()
    private const val COLOR_CYAN = 0xFF38BDF8.toInt()
    private const val COLOR_RED_STALE = 0xFFEF4444.toInt()
    private const val COLOR_INK_DARK = 0xFF0D0D12.toInt()
    private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
    private const val COLOR_DARK_RING = 0xFF14161F.toInt()

    suspend fun renderWidgetMap(
        context: Context,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        settings: UserWidgetSettings,
        vehicles: List<BusVehicle>,
        routePatterns: List<RoutePattern>,
        favoriteStops: List<FavoriteStop> = emptyList(),
        isCompactSquare: Boolean = false,
        cornerRadiusDp: Float = 26f,
        widgetConfig: WidgetMapConfig? = null,
        userLocation: GeoPoint? = null,
        detours: List<DrawnDetour> = emptyList(),
    ): Bitmap {
        val safeW = widthPx.coerceIn(280, 1280)
        val safeH = heightPx.coerceIn(220, 1080)
        val scale = density.coerceIn(1.5f, 3.0f)
        val nowMillis = System.currentTimeMillis()
        val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val effectiveMapStyle = settings.resolvedWidgetMapStyle(
            isSystemDark = isSystemDark,
            widgetTheme = widgetConfig?.themeMode ?: WidgetThemeMode.AUTO,
        )

        val effectiveDirection = widgetConfig?.directionFilter ?: WidgetDirectionFilter.BOTH
        val effectiveCameraMode = widgetConfig?.cameraMode ?: WidgetCameraMode.AUTO_FIT_BUSES
        val effectiveRadius = widgetConfig?.framingRadius ?: WidgetFramingRadius.BALANCED
        val effectiveAnchorStopId = widgetConfig?.anchorStopId

        val visibleVehicles = WidgetMapCameraAndScale.filterVehiclesForWidget(
            vehicles = vehicles,
            routePatterns = routePatterns,
            hideInactive = settings.hideInactiveInWidget,
            directionFilter = effectiveDirection,
            nowMillis = nowMillis,
        )
        val visiblePatterns = WidgetMapCameraAndScale.filterRoutePatternsForWidget(
            patterns = routePatterns,
            directionFilter = effectiveDirection,
        )

        val placedFavorites = WidgetMapCameraAndScale.markedOnLine(favoriteStops, settings.selectedLine, routePatterns)
        val anchorFavoriteStop = if (effectiveCameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP) {
            WidgetMapCameraAndScale.resolveAnchorFavoriteStop(
                lineCode = settings.selectedLine,
                preferredStopId = effectiveAnchorStopId,
                favoriteStops = placedFavorites,
                directionFilter = effectiveDirection,
            )?.takeIf { fav ->
                WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(fav.lat, fav.lon, routePatterns)
            }
        } else {
            null
        }

        val validUserAnchor = if (effectiveCameraMode == WidgetCameraMode.AROUND_ME && userLocation != null) {
            userLocation.takeIf { loc ->
                WidgetMapCameraAndScale.isAnchorNearRouteOrTurin(loc.lat, loc.lon, routePatterns)
            }
        } else {
            null
        }

        // Frame route/anchor cleanly inside the safe area between top & bottom glass pills
        val camera = when {
            effectiveCameraMode == WidgetCameraMode.AROUND_FAVORITE_STOP && anchorFavoriteStop != null -> {
                WidgetMapCameraAndScale.computeAnchorFramedCamera(
                    anchorLat = anchorFavoriteStop.lat,
                    anchorLon = anchorFavoriteStop.lon,
                    radiusMeters = effectiveRadius.radiusMeters,
                    patterns = visiblePatterns,
                    directionIdHint = effectiveDirection.directionId ?: anchorFavoriteStop.directionId,
                    viewportWidthPx = safeW,
                    viewportHeightPx = safeH,
                    isCompactSquare = isCompactSquare,
                )
            }

            effectiveCameraMode == WidgetCameraMode.AROUND_ME && validUserAnchor != null -> {
                WidgetMapCameraAndScale.computeAnchorFramedCamera(
                    anchorLat = validUserAnchor.lat,
                    anchorLon = validUserAnchor.lon,
                    radiusMeters = effectiveRadius.radiusMeters,
                    patterns = visiblePatterns,
                    directionIdHint = effectiveDirection.directionId,
                    viewportWidthPx = safeW,
                    viewportHeightPx = safeH,
                    isCompactSquare = isCompactSquare,
                )
            }

            effectiveCameraMode == WidgetCameraMode.FIXED_AREA -> settings.fixedCamera

            else -> computeWidgetAutoFitCamera(
                vehicles = visibleVehicles,
                patterns = if (settings.showRouteInWidget) visiblePatterns else emptyList(),
                widthPx = safeW,
                heightPx = safeH,
                densityScale = scale,
                isCompactSquare = isCompactSquare,
            )
        }

        // Pre-project on-screen vehicles once so dynamic density/zoom scaling & drawing share exact coordinates
        val projectedVehicles = visibleVehicles.mapNotNull { bus ->
            val (sx, sy) = WebMercator.latLonToScreenOffset(
                bus.latitude,
                bus.longitude,
                camera,
                safeW.toFloat(),
                safeH.toFloat(),
            )
            if (sx < -24f * scale || sx > safeW + 24f * scale ||
                sy < -24f * scale || sy > safeH + 24f * scale
            ) {
                null
            } else {
                Triple(bus, sx, sy)
            }
        }

        val markerMetrics = WidgetMapCameraAndScale.computeDynamicMarkerMetrics(
            zoom = camera.zoom,
            projectedPointsPx = projectedVehicles.map { it.second to it.third },
            densityScale = scale,
            isCompactSquare = isCompactSquare,
        )

        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        canvas.save()
        if (cornerRadiusDp > 0f) {
            val clipPath = Path().apply {
                val r = cornerRadiusDp * scale
                addRoundRect(RectF(0f, 0f, safeW.toFloat(), safeH.toFloat()), r, r, Path.Direction.CW)
            }
            canvas.clipPath(clipPath)
        }

        // 1. Minimalist base background
        drawBaseCanvas(canvas, safeW, safeH, effectiveMapStyle)

        // 2. Clean label-free architectural tiles
        drawCleanMapTiles(context, canvas, safeW, safeH, camera, effectiveMapStyle)

        val palette = settings.routeColorPalette

        // 3. Crisp glowing route polylines (narrowed to active direction when filtered)
        if (settings.showRouteInWidget && visiblePatterns.isNotEmpty()) {
            val shownDetours = DrawnDetours.fitting(detours, settings.selectedLine, visiblePatterns)
            drawRoutePolylines(
                canvas = canvas,
                widthPx = safeW,
                heightPx = safeH,
                camera = camera,
                patterns = visiblePatterns.map { DrawnDetours.withoutLeftOut(it, shownDetours) },
                isDark = effectiveMapStyle.isDark,
                colorByDirection = settings.colorByDirection,
                primaryArgb = palette.lineArgb(0, effectiveMapStyle.isDark),
                secondaryArgb = palette.lineArgb(1, effectiveMapStyle.isDark),
                routeGlowAlpha = markerMetrics.routeGlowAlpha,
                scale = scale,
            )
            drawDetours(
                patterns = visiblePatterns,
                canvas = canvas,
                widthPx = safeW,
                heightPx = safeH,
                camera = camera,
                detours = shownDetours,
                isDark = effectiveMapStyle.isDark,
                bothDirections = visiblePatterns.distinctBy { it.directionId }.size > 1,
                colorOf = { palette.lineArgb(if (settings.colorByDirection) it else 0, effectiveMapStyle.isDark) },
                scale = scale,
            )
        }

        // 4. Subtle favorite stop markers on the current line (plus emphasized anchor ring if framing on a stop)
        val lineFavs = if (settings.showFavoriteStopsInWidget) {
            placedFavorites.filter { fav ->
                fav.lineCode.equals(settings.selectedLine, ignoreCase = true) &&
                    (effectiveDirection.directionId == null || fav.directionId == effectiveDirection.directionId ||
                        fav.stopId.equals(anchorFavoriteStop?.stopId, ignoreCase = true))
            }
        } else {
            emptyList()
        }
        val favsToDraw = if (anchorFavoriteStop != null && lineFavs.none { it.stopId == anchorFavoriteStop.stopId }) {
            lineFavs + anchorFavoriteStop
        } else {
            lineFavs
        }
        if (favsToDraw.isNotEmpty()) {
            drawFavoriteStops(
                canvas = canvas,
                widthPx = safeW,
                heightPx = safeH,
                camera = camera,
                favorites = favsToDraw,
                anchorStopId = anchorFavoriteStop?.stopId,
                accentArgb = palette.lineArgb(0, effectiveMapStyle.isDark),
                secondaryAccentArgb = palette.lineArgb(1, effectiveMapStyle.isDark),
                colorByDirection = settings.colorByDirection,
                scale = scale,
            )
        }

        // 4b. Crisp user position beacon when "Around me" framing is active
        if (validUserAnchor != null) {
            drawUserLocationBeacon(
                canvas = canvas,
                widthPx = safeW,
                heightPx = safeH,
                camera = camera,
                location = validUserAnchor,
                scale = scale,
            )
        }

        // 5. Dynamically scaled directional bus markers (ZERO fleet label clutter on widget!)
        drawBusMarkers(
            canvas = canvas,
            projectedVehicles = projectedVehicles,
            routePatterns = routePatterns,
            settings = settings,
            isMapDark = effectiveMapStyle.isDark,
            nowMillis = nowMillis,
            isCompactSquare = isCompactSquare,
            metrics = markerMetrics,
            scale = scale,
            detours = DrawnDetours.fitting(detours, settings.selectedLine, visiblePatterns),
        )

        // 6. Subtle adaptive edge scrims so floating pills always stay legible on dark & light maps
        drawEdgeScrims(canvas, safeW, safeH, scale, isMapDark = effectiveMapStyle.isDark)

        canvas.restore()
        return bitmap
    }

    internal val ONBOARDING_PREVIEW_CAMERA = CameraState(
        centerLat = 45.0676,
        centerLon = 7.6864,
        zoom = 14.25,
    )

    internal val ONBOARDING_PREVIEW_PRIMARY_AXIS = listOf(
        GeoPoint(45.0758, 7.6656), // Corso Francia / Piazza Statuto direction (off-screen NW)
        GeoPoint(45.0744, 7.6683), // Piazza XVIII Dicembre
        GeoPoint(45.0717, 7.6742), // Via Cernaia
        GeoPoint(45.0703, 7.6779), // Piazza Solferino / Corso Siccardi
        GeoPoint(45.0703, 7.6796), // Via Pietro Micca
        GeoPoint(45.0710, 7.6852), // Piazza Castello
        GeoPoint(45.0702, 7.6870), // Via Po start
        GeoPoint(45.0667, 7.6924), // Via Po mid
        GeoPoint(45.0648, 7.6955), // Piazza Vittorio Veneto
        GeoPoint(45.0634, 7.6975), // Ponte Vittorio Emanuele I
        GeoPoint(45.0604, 7.7023), // Gran Madre direction (off-screen SE)
    )

    internal val ONBOARDING_PREVIEW_SECONDARY_AXIS = listOf(
        GeoPoint(45.0725, 7.6522), // Corso Vittorio Emanuele II west (off-screen)
        GeoPoint(45.0680, 7.6646), // Corso Vinzaglio
        GeoPoint(45.0656, 7.6712), // Corso Re Umberto
        GeoPoint(45.0627, 7.6791), // Porta Nuova / Piazza Carlo Felice
        GeoPoint(45.0580, 7.6920), // Ponte Umberto I
        GeoPoint(45.0528, 7.7064), // Corso Moncalieri direction (off-screen SE)
    )

    internal val ONBOARDING_PREVIEW_PRIMARY_MARKER_POS = GeoPoint(45.0680, 7.6904)
    internal const val ONBOARDING_PREVIEW_PRIMARY_MARKER_BEARING = 132.1f

    internal val ONBOARDING_PREVIEW_SECONDARY_MARKER_POS = GeoPoint(45.0642, 7.6750)
    internal const val ONBOARDING_PREVIEW_SECONDARY_MARKER_BEARING = 117.5f

    /**
     * Renders a crisp, real-tile Turin city-center map preview (Porta Nuova · Piazza Castello · Via Po)
     * in the requested [mapStyle] with two real central transit corridors colored by [routePalette] and
     * two directional bus markers. Used in onboarding so users preview genuine ToBus map themes.
     */
    suspend fun renderOnboardingMapPreview(
        context: Context,
        widthPx: Int,
        heightPx: Int,
        density: Float,
        mapStyle: MapStyle,
        routePalette: RouteColorPalette,
        includeRouteOverlays: Boolean = true,
    ): Bitmap {
        val safeW = widthPx.coerceIn(320, 1280)
        val safeH = heightPx.coerceIn(220, 760)
        val scale = density.coerceIn(1.5f, 3.0f)
        val camera = ONBOARDING_PREVIEW_CAMERA

        val previewPatterns = listOf(
            RoutePattern(
                id = "onboarding_axis_primary",
                name = "Via Cernaia - Piazza Castello - Via Po",
                directionId = 0,
                segments = listOf(ONBOARDING_PREVIEW_PRIMARY_AXIS),
            ),
            RoutePattern(
                id = "onboarding_axis_secondary",
                name = "Corso Vittorio Emanuele II",
                directionId = 1,
                segments = listOf(ONBOARDING_PREVIEW_SECONDARY_AXIS),
            ),
        )

        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // 1. Real map base background + detailed Turin map tiles (fallback vector underlay only if offline / 0 tiles)
        drawBaseCanvas(canvas, safeW, safeH, mapStyle)
        val drewTiles = drawCleanMapTiles(
            context = context,
            canvas = canvas,
            widthPx = safeW,
            heightPx = safeH,
            camera = camera,
            style = mapStyle,
            preferDetailedStreetTiles = true,
        )
        if (!drewTiles) {
            drawTurinUnderlayLayers(canvas, safeW, safeH, mapStyle)
        }

        if (!includeRouteOverlays) {
            return bitmap
        }

        // 2. Real Turin transit polylines in user's selected route palette
        drawRoutePolylines(
            canvas = canvas,
            widthPx = safeW,
            heightPx = safeH,
            camera = camera,
            patterns = previewPatterns,
            isDark = mapStyle.isDark,
            colorByDirection = true,
            primaryArgb = routePalette.lineArgb(0, mapStyle.isDark),
            secondaryArgb = routePalette.lineArgb(1, mapStyle.isDark),
            routeGlowAlpha = if (mapStyle.isDark) 62 else 36,
            scale = scale,
        )

        // 3. Crisp directional bus markers matching MapLibreSprites (dark ink arrow on all palettes)
        drawOnboardingPreviewBusMarker(
            canvas = canvas,
            widthPx = safeW,
            heightPx = safeH,
            camera = camera,
            lat = ONBOARDING_PREVIEW_PRIMARY_MARKER_POS.lat,
            lon = ONBOARDING_PREVIEW_PRIMARY_MARKER_POS.lon,
            bearingDeg = ONBOARDING_PREVIEW_PRIMARY_MARKER_BEARING,
            accentArgb = routePalette.lineArgb(0, mapStyle.isDark),
            onAccentArgb = readableInkOn(routePalette.lineArgb(0, mapStyle.isDark)),
            isMapDark = mapStyle.isDark,
            scale = scale,
        )
        drawOnboardingPreviewBusMarker(
            canvas = canvas,
            widthPx = safeW,
            heightPx = safeH,
            camera = camera,
            lat = ONBOARDING_PREVIEW_SECONDARY_MARKER_POS.lat,
            lon = ONBOARDING_PREVIEW_SECONDARY_MARKER_POS.lon,
            bearingDeg = ONBOARDING_PREVIEW_SECONDARY_MARKER_BEARING,
            accentArgb = routePalette.lineArgb(1, mapStyle.isDark),
            onAccentArgb = readableInkOn(routePalette.lineArgb(1, mapStyle.isDark)),
            isMapDark = mapStyle.isDark,
            scale = scale,
        )

        return bitmap
    }

    private fun drawOnboardingPreviewBusMarker(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        lat: Double,
        lon: Double,
        bearingDeg: Float,
        accentArgb: Int,
        onAccentArgb: Int,
        isMapDark: Boolean,
        scale: Float,
    ) {
        val (sx, sy) = WebMercator.latLonToScreenOffset(
            lat,
            lon,
            camera,
            widthPx.toFloat(),
            heightPx.toFloat(),
        )
        val radius = 7.4f * scale
        val ringRadius = radius + 2.0f * scale
        val haloRadius = radius * 1.95f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = (accentArgb and 0x00FFFFFF) or (if (isMapDark) 0x42000000 else 0x30000000)
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isMapDark) COLOR_DARK_RING else COLOR_WHITE
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accentArgb
        }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = onAccentArgb
        }

        canvas.drawCircle(sx, sy, haloRadius, haloPaint)
        canvas.drawCircle(sx, sy, ringRadius, ringPaint)
        canvas.drawCircle(sx, sy, radius, fillPaint)
        drawDirectionalChevron(canvas, sx, sy, bearingDeg, radius * 0.62f, arrowPaint)
    }

    private fun drawBaseCanvas(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        style: MapStyle,
    ) {
        val bg = when (style) {
            // Close to the ground colour of PlainMapPainter composited at alpha 215,
            // so even total-offline rendering never shows a harsh black strip.
            MapStyle.DARK -> 0xFF22252A.toInt()
            MapStyle.POSITRON -> 0xFFECEFF3.toInt()
            MapStyle.VOYAGER -> 0xFFF2EFE9.toInt()
            MapStyle.SATELLITE -> 0xFF0B1218.toInt()
        }
        canvas.drawColor(bg)
    }

    private fun drawTurinUnderlayLayers(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        style: MapStyle,
    ) {

        val isDark = style.isDark
        val gridColor = when (style) {
            MapStyle.DARK -> 0xFF2F3440.toInt()
            MapStyle.POSITRON -> 0xFFD9DFE9.toInt()
            MapStyle.VOYAGER -> 0xFFE3DED4.toInt()
            MapStyle.SATELLITE -> 0xFF16242E.toInt()
        }
        val waterColor = if (isDark) 0xFF172738.toInt() else 0xFFBFD7EC.toInt()
        val parkColor = if (isDark) 0xFF1A2922.toInt() else 0xFFD7E6D5.toInt()

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = gridColor
            strokeWidth = (widthPx * 0.0045f).coerceAtLeast(1.4f)
        }
        val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = gridColor
            strokeWidth = (widthPx * 0.0095f).coerceAtLeast(2.4f)
        }

        // Po river diagonal ribbon on east edge
        val riverPath = Path().apply {
            moveTo(widthPx * 0.78f, heightPx * 1.05f)
            cubicTo(
                widthPx * 0.80f, heightPx * 0.70f,
                widthPx * 0.90f, heightPx * 0.35f,
                widthPx * 0.97f, -heightPx * 0.05f,
            )
        }
        val waterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            color = waterColor
            strokeWidth = widthPx * 0.075f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawPath(riverPath, waterPaint)

        // Parco del Valentino hint on SE bank
        val parkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = parkColor
        }
        canvas.drawOval(
            RectF(widthPx * 0.68f, heightPx * 0.56f, widthPx * 0.86f, heightPx * 0.96f),
            parkPaint,
        )

        // Characteristic Roman cardo-decumano grid of central Turin
        for (i in 1..6) {
            val f = i / 7f
            canvas.drawLine(0f, heightPx * (f + 0.06f), widthPx.toFloat(), heightPx * (f - 0.14f), gridPaint)
            canvas.drawLine(widthPx * (f - 0.05f), 0f, widthPx * (f + 0.12f), heightPx.toFloat(), gridPaint)
        }
        // Major axes (Via Roma / Corso Vittorio / Via Po)
        canvas.drawLine(widthPx * 0.24f, heightPx * 0.95f, widthPx * 0.52f, heightPx * 0.10f, majorPaint)
        canvas.drawLine(widthPx * 0.05f, heightPx * 0.78f, widthPx * 0.90f, heightPx * 0.42f, majorPaint)
        canvas.drawLine(widthPx * 0.46f, heightPx * 0.40f, widthPx * 0.88f, heightPx * 0.56f, majorPaint)
    }

    internal fun computeWidgetAutoFitCamera(
        vehicles: List<BusVehicle>,
        patterns: List<RoutePattern>,
        widthPx: Int,
        heightPx: Int,
        densityScale: Float,
        isCompactSquare: Boolean,
    ): CameraState {
        val safeScale = densityScale.coerceIn(1.5f, 3.5f).toDouble()
        val widthDp = widthPx / safeScale
        // Also cover a 4x2 map widget resized to a narrow 2x2 slot (e.g. 172x224 dp on Pixel Launcher),
        // where BusMapWidgetUpdater keeps isCompactSquare = false because height exceeds 210 dp.
        val useCornerAwareFraming = isCompactSquare || widthDp <= 210.0
        if (useCornerAwareFraming) {
            return computeCompactSquareAutoFitCamera(
                vehicles = vehicles,
                patterns = patterns,
                widthPx = widthPx,
                heightPx = heightPx,
                safeScale = safeScale,
                isCompactSquare = isCompactSquare,
            )
        }
        val pad = computeWidgetAutoFitPadding(
            widthPx = widthPx,
            heightPx = heightPx,
            densityScale = densityScale,
            isCompactSquare = false,
        )
        return WebMercator.computeAutoFitCamera(
            vehicles = vehicles,
            patterns = patterns,
            viewportWidthPx = widthPx,
            viewportHeightPx = heightPx,
            paddingFraction = pad.horizontalFraction,
            maxZoom = 14.6,
            topPaddingFraction = pad.topFraction,
            bottomPaddingFraction = pad.bottomFraction,
        )
    }

    private data class CornerRect(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        fun contains(x: Double, y: Double): Boolean = x in left..right && y in top..bottom

        fun penetrationDepth(x: Double, y: Double): Double =
            if (!contains(x, y)) 0.0 else min(min(x - left, right - x), min(y - top, bottom - y))
    }

    private fun GeoPoint.isValidWidgetCoord(): Boolean =
        lat.isFinite() &&
            lon.isFinite() &&
            lat in -85.0..85.0 &&
            lon in -180.0..180.0 &&
            (kotlin.math.abs(lat) > 0.05 || kotlin.math.abs(lon) > 0.05)

    private fun buildCompactCornerRects(
        widthDp: Double,
        heightDp: Double,
        oversample: Double,
        isCompactSquare: Boolean,
        clearanceDp: Double,
    ): List<CornerRect> {
        val effW = widthDp / oversample
        val c = clearanceDp * oversample
        return if (isCompactSquare) {
            // widget_bus_map_square.xml: at >=165dp the header pill can show short text ("0 tram").
            val tlBase = if (effW >= 162.0) 96.0 else 84.0
            val tlRight = min(effW - 50.0, tlBase) * oversample
            val trLeft = widthDp - 44.0 * oversample
            val topBottom = 44.0 * oversample
            val blRight = 56.0 * oversample
            val blTop = heightDp - 30.0 * oversample
            val creditH = (if (effW < 150.0) 24.0 else 16.0) * oversample
            val brLeft = max(54.0 * oversample, widthDp - 108.0 * oversample)
            listOf(
                CornerRect(0.0, 0.0, tlRight + c, topBottom + c),
                CornerRect(trLeft - c, 0.0, widthDp, topBottom + c),
                CornerRect(0.0, blTop - c, blRight + c, heightDp),
                CornerRect(brLeft - c, heightDp - creditH - c, widthDp, heightDp),
            )
        } else {
            // widget_bus_map.xml resized to a narrow 2x2 slot (measured on Pixel Launcher: 172.2 x 224 dp).
            val tlRight = min(effW - 56.0, 105.0) * oversample
            val trLeft = widthDp - 50.0 * oversample
            val topBottom = 50.0 * oversample
            val blRight = 60.0 * oversample
            val blTop = heightDp - 34.0 * oversample
            val creditH = (if (effW < 155.0) 24.0 else 18.0) * oversample
            val brLeft = max(62.0 * oversample, widthDp - 110.0 * oversample)
            listOf(
                CornerRect(0.0, 0.0, tlRight + c, topBottom + c),
                CornerRect(trLeft - c, 0.0, widthDp, topBottom + c),
                CornerRect(0.0, blTop - c, blRight + c, heightDp),
                CornerRect(brLeft - c, heightDp - creditH - c, widthDp, heightDp),
            )
        }
    }

    /**
     * Frames routes inside the open center of compact 2×2 widgets instead of applying uniform
     * top/bottom padding across the entire width. Tries horizontal/vertical camera shifts at the
     * highest fitting zoom so termini stay clear of the 4 corner overlays, reducing zoom only as
     * little as needed when shifts alone cannot clear the corners.
     */
    private fun computeCompactSquareAutoFitCamera(
        vehicles: List<BusVehicle>,
        patterns: List<RoutePattern>,
        widthPx: Int,
        heightPx: Int,
        safeScale: Double,
        isCompactSquare: Boolean,
    ): CameraState {
        val validPatterns = patterns.mapNotNull { pattern ->
            val pts = pattern.points.ifEmpty { pattern.stops.map { GeoPoint(it.lat, it.lon) } }
                .filter { it.isValidWidgetCoord() }
            if (pts.isEmpty()) null else pts
        }
        val routePoints = validPatterns.flatten()
        val nonDepotVehicles = vehicles.filter {
            GttFleetAnalyzer.resolveVehicleDepot(it) == null
        }
        val activeVehiclePoints = (nonDepotVehicles.ifEmpty { vehicles })
            .map { GeoPoint(it.latitude, it.longitude) }
            .filter { it.isValidWidgetCoord() }

        val framingPoints = when {
            routePoints.isNotEmpty() -> routePoints
            activeVehiclePoints.isNotEmpty() -> activeVehiclePoints
            else -> return CameraState()
        }

        if (framingPoints.size < 2) {
            val pad = computeWidgetAutoFitPadding(widthPx, heightPx, safeScale.toFloat(), isCompactSquare)
            return WebMercator.computeAutoFitCamera(
                vehicles = vehicles,
                patterns = patterns,
                viewportWidthPx = widthPx,
                viewportHeightPx = heightPx,
                paddingFraction = pad.horizontalFraction,
                maxZoom = if (isCompactSquare) 14.0 else 14.6,
                topPaddingFraction = pad.topFraction,
                bottomPaddingFraction = pad.bottomFraction,
            )
        }

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (p in framingPoints) {
            minLat = min(minLat, p.lat)
            maxLat = max(maxLat, p.lat)
            minLon = min(minLon, p.lon)
            maxLon = max(maxLon, p.lon)
        }
        if (routePoints.isNotEmpty() && activeVehiclePoints.isNotEmpty()) {
            val marginDeg = 0.008
            for (v in activeVehiclePoints) {
                if (v.lat in (minLat - marginDeg)..(maxLat + marginDeg) &&
                    v.lon in (minLon - marginDeg)..(maxLon + marginDeg)
                ) {
                    minLat = min(minLat, v.lat)
                    maxLat = max(maxLat, v.lat)
                    minLon = min(minLon, v.lon)
                    maxLon = max(maxLon, v.lon)
                }
            }
        }

        val rawAnchors = ArrayList<GeoPoint>()
        if (validPatterns.isNotEmpty()) {
            for (pts in validPatterns) {
                val first = pts.first()
                val last = pts.last()
                rawAnchors.add(first)
                rawAnchors.add(last)
                // For circular loops where start and end meet, protect top and bottom arcs too.
                if (pts.size >= 4 && haversineMeters(first.lat, first.lon, last.lat, last.lon) < 350.0) {
                    rawAnchors.add(pts.maxBy { it.lat })
                    rawAnchors.add(pts.minBy { it.lat })
                }
            }
        } else {
            val step = max(1, (activeVehiclePoints.size + 11) / 12)
            var idx = 0
            while (idx < activeVehiclePoints.size) {
                rawAnchors.add(activeVehiclePoints[idx])
                idx += step
            }
        }
        val anchorPoints = ArrayList<GeoPoint>(rawAnchors.size)
        for (pt in rawAnchors) {
            if (anchorPoints.none { haversineMeters(it.lat, it.lon, pt.lat, pt.lon) < 150.0 }) {
                anchorPoints.add(pt)
            }
        }

        val bodyPoints = if (framingPoints.size <= 36) {
            framingPoints
        } else {
            val step = max(1, framingPoints.size / 36)
            framingPoints.filterIndexed { idx, _ -> idx % step == 0 }
        }

        val (x1, y1) = WebMercator.latLonToWorldPixel(maxLat, minLon, 0.0)
        val (x2, y2) = WebMercator.latLonToWorldPixel(minLat, maxLon, 0.0)
        val midX0 = (x1 + x2) / 2.0
        val midY0 = (y1 + y2) / 2.0
        val spanX = max(x2 - x1, 0.0005)
        val spanY = max(y2 - y1, 0.0005)

        val anchorWorld0 = anchorPoints.map { WebMercator.latLonToWorldPixel(it.lat, it.lon, 0.0) }
        val bodyWorld0 = bodyPoints.map { WebMercator.latLonToWorldPixel(it.lat, it.lon, 0.0) }

        val widthDp = widthPx / safeScale
        val heightDp = heightPx / safeScale
        // BusMapWidgetUpdater oversamples compact square bitmaps up to 3.5x while capping densityScale
        // at 3.0f, making widthPx/scale ~1.12–1.17x larger than physical screen dp.
        val oversample = if (isCompactSquare && safeScale >= 2.95 && min(widthPx, heightPx) <= 580) 1.15 else 1.0
        val effMin = min(widthDp, heightDp) / oversample

        val edgeMarginDp = 12.0 * oversample
        val usableW = max(widthDp - 2.0 * edgeMarginDp, 32.0) * safeScale
        val usableH = max(heightDp - 2.0 * edgeMarginDp, 32.0) * safeScale
        val maxZoom = if (isCompactSquare) 14.0 else 14.6
        val zMax = min(log2(usableW / spanX), log2(usableH / spanY)).coerceIn(9.5, maxZoom)
        val zMin = max(9.2, zMax - 1.6)

        // A vehicle waits right at the terminus and its marker is about 9 dp wide on each side: with less room it was cut by the clock
        val desiredClearanceDp = when {
            effMin >= 145.0 -> 9.0
            effMin >= 125.0 -> 3.5
            else -> 2.5
        }

        data class Candidate(val zoom: Double, val dxDp: Double, val dyDp: Double)

        fun search(clearanceDp: Double): Candidate? {
            val rectsBuf = buildCompactCornerRects(widthDp, heightDp, oversample, isCompactSquare, clearanceDp)
            val rectsRaw = buildCompactCornerRects(widthDp, heightDp, oversample, isCompactSquare, 0.0)
            var z = zMax
            while (z >= zMin - 1e-9) {
                val pxPerWorld0 = 2.0.pow(z) / safeScale
                val routeW = spanX * pxPerWorld0
                val routeH = spanY * pxPerWorld0
                val maxDx = max(0.0, (widthDp - 2.0 * edgeMarginDp - routeW) / 2.0)
                val maxDy = max(0.0, (heightDp - 2.0 * edgeMarginDp - routeH) / 2.0)
                val stepsX = if (maxDx < 0.5) doubleArrayOf(0.0) else DoubleArray(11) { i -> -maxDx + (2.0 * maxDx * i) / 10.0 }
                val stepsY = if (maxDy < 0.5) doubleArrayOf(0.0) else DoubleArray(11) { i -> -maxDy + (2.0 * maxDy * i) / 10.0 }

                var bestHits = Int.MAX_VALUE
                var bestPen = Double.POSITIVE_INFINITY
                var bestShift = Double.POSITIVE_INFINITY
                var bestCandidate: Candidate? = null

                for (dx in stepsX) {
                    val baseX = widthDp / 2.0 + dx
                    for (dy in stepsY) {
                        val baseY = heightDp / 2.0 + dy
                        var anchorsClear = true
                        for ((ax0, ay0) in anchorWorld0) {
                            val px = baseX + (ax0 - midX0) * pxPerWorld0
                            val py = baseY + (ay0 - midY0) * pxPerWorld0
                            if (rectsBuf.any { it.contains(px, py) }) {
                                anchorsClear = false
                                break
                            }
                        }
                        if (!anchorsClear) continue

                        var bodyHits = 0
                        var bodyPen = 0.0
                        for ((bx0, by0) in bodyWorld0) {
                            val px = baseX + (bx0 - midX0) * pxPerWorld0
                            val py = baseY + (by0 - midY0) * pxPerWorld0
                            if (rectsRaw.any { it.contains(px, py) }) {
                                bodyHits++
                            }
                            var maxPointPen = 0.0
                            for (rect in rectsBuf) {
                                val pen = rect.penetrationDepth(px, py)
                                if (pen > maxPointPen) maxPointPen = pen
                            }
                            bodyPen += maxPointPen
                        }
                        val shiftCost = hypot(dx, dy)
                        val isBetter = bodyHits < bestHits ||
                            (bodyHits == bestHits && bodyPen < bestPen - 0.01) ||
                            (bodyHits == bestHits && kotlin.math.abs(bodyPen - bestPen) <= 0.01 && shiftCost < bestShift)
                        if (isBetter) {
                            bestHits = bodyHits
                            bestPen = bodyPen
                            bestShift = shiftCost
                            bestCandidate = Candidate(z, dx, dy)
                        }
                    }
                }
                if (bestCandidate != null) return bestCandidate
                z -= 0.04
            }
            return null
        }

        val chosen = search(desiredClearanceDp)
            ?: (if (desiredClearanceDp > 6.0) search(6.0) else null)
            ?: (if (desiredClearanceDp > 3.0) search(3.0) else null)
            ?: search(0.0)
        if (chosen == null) {
            val pad = computeWidgetAutoFitPadding(widthPx, heightPx, safeScale.toFloat(), isCompactSquare)
            return WebMercator.computeAutoFitCamera(
                vehicles = vehicles,
                patterns = patterns,
                viewportWidthPx = widthPx,
                viewportHeightPx = heightPx,
                paddingFraction = pad.horizontalFraction,
                maxZoom = maxZoom,
                topPaddingFraction = pad.topFraction,
                bottomPaddingFraction = pad.bottomFraction,
            )
        }

        val scaleFactor = 2.0.pow(chosen.zoom)
        val centerWorldX = midX0 * scaleFactor - chosen.dxDp * safeScale
        val centerWorldY = midY0 * scaleFactor - chosen.dyDp * safeScale
        val centerGeo = WebMercator.worldPixelToLatLon(centerWorldX, centerWorldY, chosen.zoom)
        return CameraState(
            centerLat = centerGeo.lat,
            centerLon = centerGeo.lon,
            zoom = chosen.zoom,
        )
    }

    internal data class WidgetAutoFitPadding(
        val horizontalFraction: Double,
        val topFraction: Double,
        val bottomFraction: Double,
    )

    /**
     * Computes dp-calibrated safe margins for full-route widget framing across every widget size
     * (2×2, 4×1, 4×2, 4×3, 4×4, tablets). Keeps a guaranteed marker + corner buffer on every edge
     * so routes are never clipped, while trimming excess empty space around long lines.
     */
    internal fun computeWidgetAutoFitPadding(
        widthPx: Int,
        heightPx: Int,
        densityScale: Float,
        isCompactSquare: Boolean,
    ): WidgetAutoFitPadding {
        val safeScale = densityScale.coerceIn(1.5f, 3.5f).toDouble()
        val widthDp = (widthPx / safeScale).coerceAtLeast(100.0)
        val heightDp = (heightPx / safeScale).coerceAtLeast(100.0)

        val sideDp = if (isCompactSquare) 17.0 else 22.0
        val topDp = if (isCompactSquare) 33.0 else 34.0
        val bottomDp = if (isCompactSquare) 18.0 else 19.0

        val horizontal = (sideDp / widthDp).coerceIn(
            if (isCompactSquare) 0.095 else 0.085,
            if (isCompactSquare) 0.135 else 0.12,
        )
        val top = (topDp / heightDp).coerceIn(
            if (isCompactSquare) 0.12 else 0.105,
            if (isCompactSquare) 0.22 else 0.21,
        )
        val bottom = (bottomDp / heightDp).coerceIn(
            if (isCompactSquare) 0.09 else 0.08,
            if (isCompactSquare) 0.14 else 0.13,
        )
        return WidgetAutoFitPadding(
            horizontalFraction = horizontal,
            topFraction = top,
            bottomFraction = bottom,
        )
    }

    internal data class TileGridSpec(
        val tileZoom: Int,
        val drawnTileSize: Double,
        val topLeftWorldX: Double,
        val topLeftWorldY: Double,
        val minTileX: Int,
        val maxTileX: Int,
        val minTileY: Int,
        val maxTileY: Int,
    ) {
        val tileCount: Int
            get() = (maxTileX - minTileX + 1).coerceAtLeast(0) * (maxTileY - minTileY + 1).coerceAtLeast(0)
    }

    internal fun computeVisibleTileGrid(
        camera: CameraState,
        widthPx: Int,
        heightPx: Int,
    ): TileGridSpec {
        // Slight HiDPI oversampling (+0.25) keeps tiles crisp without exploding into 35-45 HTTP requests
        val tileZoom = (camera.zoom + 0.25).roundToInt().coerceIn(11, 16)
        val zoomScale = 2.0.pow(camera.zoom - tileZoom)
        val drawnTileSize = WebMercator.TILE_SIZE * zoomScale

        val (centerWorldX, centerWorldY) = WebMercator.latLonToWorldPixel(
            camera.centerLat,
            camera.centerLon,
            camera.zoom,
        )
        val topLeftWorldX = centerWorldX - widthPx / 2.0
        val topLeftWorldY = centerWorldY - heightPx / 2.0

        val maxTileIndex = (1 shl tileZoom) - 1
        val minTileX = floor(topLeftWorldX / drawnTileSize).toInt()
        val maxTileX = floor((topLeftWorldX + widthPx - 0.01) / drawnTileSize).toInt()
        val minTileY = floor(topLeftWorldY / drawnTileSize).toInt().coerceIn(0, maxTileIndex)
        val maxTileY = floor((topLeftWorldY + heightPx - 0.01) / drawnTileSize).toInt().coerceIn(0, maxTileIndex)

        return TileGridSpec(
            tileZoom = tileZoom,
            drawnTileSize = drawnTileSize,
            topLeftWorldX = topLeftWorldX,
            topLeftWorldY = topLeftWorldY,
            minTileX = minTileX,
            maxTileX = maxTileX,
            minTileY = minTileY,
            maxTileY = maxTileY,
        )
    }

    private suspend fun drawCleanMapTiles(
        context: Context,
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        style: MapStyle,
        preferDetailedStreetTiles: Boolean = false,
    ): Boolean {
        val tileManager = MapTileManager.getInstance(context)
        val grid = computeVisibleTileGrid(camera = camera, widthPx = widthPx, heightPx = heightPx)
        val tileZoom = grid.tileZoom
        val drawnTileSize = grid.drawnTileSize
        val topLeftWorldX = grid.topLeftWorldX
        val topLeftWorldY = grid.topLeftWorldY

        val coords = ArrayList<Pair<Int, Int>>(grid.tileCount)
        for (ty in grid.minTileY..grid.maxTileY) {
            for (tx in grid.minTileX..grid.maxTileX) {
                coords.add(tx to ty)
            }
        }

        val tiles = coroutineScope {
            coords.map { (tx, ty) ->
                async {
                    val loaded = withTimeoutOrNull(2_800L) {
                        if (preferDetailedStreetTiles && style != MapStyle.SATELLITE) {
                            val osm = tileManager.loadTile(tileZoom, tx, ty)
                            if (osm != null) {
                                osm to (style != MapStyle.VOYAGER)
                            } else {
                                tileManager.loadCleanWidgetTile(tileZoom, tx, ty, style)
                            }
                        } else {
                            tileManager.loadCleanWidgetTile(tileZoom, tx, ty, style)
                        }
                    }
                    QuadTile(tx, ty, loaded?.first, loaded?.second ?: false)
                }
            }.awaitAll()
        }

        val nativePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            alpha = if (style.isDark) 215 else 245
        }
        val filteredPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            alpha = if (style.isDark) 195 else 235
            MapTileManager.colorMatrixForStyle(style)?.let { matrix ->
                colorFilter = ColorMatrixColorFilter(matrix)
            }
        }

        var drewAnyTile = false
        for (t in tiles) {
            val left = (t.tx * drawnTileSize - topLeftWorldX).toFloat()
            val top = (t.ty * drawnTileSize - topLeftWorldY).toFloat()
            val dst = RectF(
                left - 0.5f,
                top - 0.5f,
                (left + drawnTileSize).toFloat() + 0.5f,
                (top + drawnTileSize).toFloat() + 0.5f,
            )
            val bmp = t.bitmap
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, null, dst, if (t.needsFilter) filteredPaint else nativePaint)
                drewAnyTile = true
                continue
            }

            // Fallback: if an edge tile timed out on flaky mobile data, render the exact quadrant
            // from any cached parent-zoom tile so no vertical dark gap ever appears along widget edges.
            for (deltaZoom in 1..2) {
                val parentZoom = tileZoom - deltaZoom
                if (parentZoom < 10) break
                val div = 1 shl deltaZoom
                val parentX = Math.floorDiv(t.tx, div)
                val parentY = Math.floorDiv(t.ty, div)
                val cachedParent = tileManager.getCachedWidgetTile(parentZoom, parentX, parentY, style) ?: continue
                val (parentBmp, parentNeedsFilter) = cachedParent
                if (parentBmp.isRecycled) continue
                val subX = Math.floorMod(t.tx, div)
                val subY = Math.floorMod(t.ty, div)
                val srcW = parentBmp.width / div
                val srcH = parentBmp.height / div
                val src = Rect(
                    subX * srcW,
                    subY * srcH,
                    (subX + 1) * srcW,
                    (subY + 1) * srcH,
                )
                canvas.drawBitmap(
                    parentBmp,
                    src,
                    dst,
                    if (parentNeedsFilter) filteredPaint else nativePaint,
                )
                drewAnyTile = true
                break
            }
        }
        return drewAnyTile
    }

    private data class QuadTile(
        val tx: Int,
        val ty: Int,
        val bitmap: Bitmap?,
        val needsFilter: Boolean,
    )

    private fun drawRoutePolylines(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        patterns: List<RoutePattern>,
        isDark: Boolean,
        colorByDirection: Boolean,
        primaryArgb: Int,
        secondaryArgb: Int,
        routeGlowAlpha: Int,
        scale: Float,
    ) {
        val casingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 4.5f * scale
            color = if (isDark) 0xCC06080E.toInt() else 0xD9FFFFFF.toInt()
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 2.35f * scale
        }

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 7.4f * scale
        }

        val primaryRoute = (primaryArgb and 0x00FFFFFF) or 0xE6000000.toInt()
        val secondaryRoute = (secondaryArgb and 0x00FFFFFF) or 0xE6000000.toInt()
        val glowAlphaBits = (routeGlowAlpha.coerceIn(0, 255) shl 24)

        val sideShift = if (patterns.distinctBy { it.directionId }.size > 1) strokePaint.strokeWidth / 2f + 0.3f * scale else 0f

        val lines = patterns.flatMap { pattern ->
            val baseColor = when {
                !colorByDirection -> primaryRoute
                pattern.directionId == 1 -> secondaryRoute
                else -> primaryRoute
            }
            pattern.segments.filter { it.size >= 2 }.map { segment ->
                val xy = FloatArray(segment.size * 2)
                segment.forEachIndexed { idx, pt ->
                    val (sx, sy) = WebMercator.latLonToScreenOffset(
                        pt.lat,
                        pt.lon,
                        camera,
                        widthPx.toFloat(),
                        heightPx.toFloat(),
                    )
                    xy[2 * idx] = sx
                    xy[2 * idx + 1] = sy
                }
                val shifted = if (sideShift > 0f) shiftToTheRight(xy, sideShift) else xy
                val path = Path().apply {
                    moveTo(shifted[0], shifted[1])
                    for (i in 2 until shifted.size step 2) lineTo(shifted[i], shifted[i + 1])
                }
                path to baseColor
            }
        }
        // Edges first, colours after: the edge of the second direction must not eat the colour of the first
        for ((path, baseColor) in lines) {
            glowPaint.color = (baseColor and 0x00FFFFFF) or glowAlphaBits
            if (isDark) canvas.drawPath(path, glowPaint)
            canvas.drawPath(path, casingPaint)
        }
        for ((path, baseColor) in lines) {
            strokePaint.color = baseColor
            canvas.drawPath(path, strokePaint)
        }
    }

    /** As on the map of the app: the stretch left out is a thin dashed trace, the detour is the same line with a red edge. */
    private fun drawDetours(
        patterns: List<RoutePattern>,
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        detours: List<DrawnDetour>,
        isDark: Boolean,
        bothDirections: Boolean,
        colorOf: (Int) -> Int,
        scale: Float,
    ) {
        if (detours.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }
        fun pathOf(points: List<GeoPoint>, side: Float): Path {
            val xy = FloatArray(points.size * 2)
            points.forEachIndexed { i, p ->
                val (x, y) = WebMercator.latLonToScreenOffset(p.lat, p.lon, camera, widthPx.toFloat(), heightPx.toFloat())
                xy[2 * i] = x
                xy[2 * i + 1] = y
            }
            val placed = if (bothDirections) shiftToTheRight(xy, side * scale) else xy
            return Path().apply {
                moveTo(placed[0], placed[1])
                for (i in 2 until placed.size step 2) lineTo(placed[i], placed[i + 1])
            }
        }
        fun Path.draw(width: Float, argb: Int, cap: Paint.Cap = Paint.Cap.ROUND) {
            paint.strokeWidth = width * scale
            paint.color = argb
            paint.strokeCap = cap
            canvas.drawPath(this, paint)
        }
        paint.pathEffect = DashPathEffect(floatArrayOf(4.4f * scale, 3.2f * scale), 0f)
        for ((_, road) in DrawnDetours.leftOutOnce(detours, patterns)) {
            pathOf(road, 0f).draw(1.2f, if (isDark) 0xFFA3AEC2.toInt() else 0xFF6B7588.toInt(), Paint.Cap.BUTT)
        }
        paint.pathEffect = null
        for (detour in detours) {
            val path = pathOf(DrawnDetours.joinedToRoute(detour, patterns), 1.475f)
            // Flat ends for the edge: round ones would close the joint with a red dot
            path.draw(4.8f, if (isDark) 0xE606080E.toInt() else 0xF2FFFFFF.toInt(), Paint.Cap.BUTT)
            path.draw(3.75f, if (isDark) 0xFFFF5A3C.toInt() else 0xFFD9331A.toInt(), Paint.Cap.BUTT)
            path.draw(2.35f, colorOf(detour.directionId))
        }
    }

    private fun drawFavoriteStops(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        favorites: List<FavoriteStop>,
        anchorStopId: String?,
        accentArgb: Int,
        secondaryAccentArgb: Int,
        colorByDirection: Boolean,
        scale: Float,
    ) {
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_DARK_RING
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_WHITE
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        for (fav in favorites) {
            val (sx, sy) = WebMercator.latLonToScreenOffset(
                fav.lat,
                fav.lon,
                camera,
                widthPx.toFloat(),
                heightPx.toFloat(),
            )
            if (sx < -20f * scale || sx > widthPx + 20f * scale ||
                sy < -20f * scale || sy > heightPx + 20f * scale
            ) {
                continue
            }
            val isAnchor = anchorStopId != null && fav.stopId.equals(anchorStopId, ignoreCase = true)
            val stopAccent = if (colorByDirection && fav.directionId == 1) secondaryAccentArgb else accentArgb
            if (isAnchor) {
                haloPaint.color = (stopAccent and 0x00FFFFFF) or 0x3A000000
                canvas.drawCircle(sx, sy, 13.5f * scale, haloPaint)
                borderPaint.color = (stopAccent and 0x00FFFFFF) or 0xAA000000.toInt()
                borderPaint.strokeWidth = 1.3f * scale
                canvas.drawCircle(sx, sy, 9.5f * scale, borderPaint)
                canvas.drawCircle(sx, sy, 5.6f * scale, ringPaint)
                borderPaint.color = stopAccent
                borderPaint.strokeWidth = 1.8f * scale
                canvas.drawCircle(sx, sy, 4.4f * scale, borderPaint)
                canvas.drawCircle(sx, sy, 2.3f * scale, dotPaint)
            } else {
                haloPaint.color = (stopAccent and 0x00FFFFFF) or 0x44000000
                borderPaint.color = stopAccent
                borderPaint.strokeWidth = 1.4f * scale
                canvas.drawCircle(sx, sy, 7.6f * scale, haloPaint)
                canvas.drawCircle(sx, sy, 4.4f * scale, ringPaint)
                canvas.drawCircle(sx, sy, 3.4f * scale, borderPaint)
                canvas.drawCircle(sx, sy, 1.7f * scale, dotPaint)
            }
        }
    }

    private fun drawUserLocationBeacon(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        camera: CameraState,
        location: GeoPoint,
        scale: Float,
    ) {
        val (sx, sy) = WebMercator.latLonToScreenOffset(
            location.lat,
            location.lon,
            camera,
            widthPx.toFloat(),
            heightPx.toFloat(),
        )
        if (sx < -24f * scale || sx > widthPx + 24f * scale ||
            sy < -24f * scale || sy > heightPx + 24f * scale
        ) {
            return
        }
        val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x3838BDF8
        }
        val whiteRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_WHITE
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_CYAN
        }
        canvas.drawCircle(sx, sy, 13.0f * scale, pulsePaint)
        canvas.drawCircle(sx, sy, 5.4f * scale, whiteRingPaint)
        canvas.drawCircle(sx, sy, 3.6f * scale, corePaint)
    }

    private fun drawBusMarkers(
        canvas: Canvas,
        projectedVehicles: List<Triple<BusVehicle, Float, Float>>,
        routePatterns: List<RoutePattern>,
        settings: UserWidgetSettings,
        isMapDark: Boolean,
        nowMillis: Long,
        isCompactSquare: Boolean,
        metrics: WidgetMarkerVisualMetrics,
        scale: Float,
        detours: List<DrawnDetour>,
    ) {
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isMapDark) COLOR_DARK_RING else COLOR_WHITE
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val staleDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_RED_STALE
        }

        val baseRadius = (if (isCompactSquare) 6.4f else 7.2f) * scale
        val radius = baseRadius * metrics.radiusScale
        val ringRadius = radius + (1.8f * scale * metrics.ringScale)
        val haloRadius = radius * metrics.haloMultiplier
        val activeHaloAlphaBits = (metrics.haloAlpha shl 24)
        val inactiveHaloAlphaBits = ((metrics.haloAlpha / 2).coerceAtLeast(12) shl 24)

        // Draw inactive/terminus vehicles first so live moving vehicles always layer crisply on top
        val sortedToDraw = projectedVehicles
            .map { (bus, sx, sy) ->
                val health = GttFleetAnalyzer.assess(bus, routePatterns, nowMillis).seenOnDetours(bus, detours)
                Triple(bus, sx to sy, health)
            }
            .sortedBy { (_, _, health) ->
                when {
                    health.isInactiveOrSuspicious -> 0
                    health.isAtTerminus -> 1
                    else -> 2
                }
            }

        for ((bus, coords, health) in sortedToDraw) {
            val (sx, sy) = coords
            val resolvedDirection = GttFleetAnalyzer.resolveDirectionId(bus, routePatterns)
            val isAltDir = settings.colorByDirection && resolvedDirection == 1
            val accentColor = settings.routeColorPalette.lineArgb(if (isAltDir) 1 else 0, isMapDark)
            val alphaInt = if (health.isInactiveOrSuspicious) 150 else 255

            // Attenuated ambient halo (prevents glowing blob collisions on 18+ vehicle lines)
            haloPaint.color = (accentColor and 0x00FFFFFF) or
                (if (health.isInactiveOrSuspicious) inactiveHaloAlphaBits else activeHaloAlphaBits)
            canvas.drawCircle(sx, sy, haloRadius, haloPaint)

            // Crisp ring + fill (Terminus uses dark center + direction-colored upright pause bars)
            ringPaint.alpha = alphaInt
            canvas.drawCircle(sx, sy, ringRadius, ringPaint)

            if (health.isAtTerminus && !health.isInactiveOrSuspicious) {
                fillPaint.color = accentColor
                fillPaint.alpha = 255
                canvas.drawCircle(sx, sy, radius, fillPaint)
                fillPaint.color = COLOR_INK_DARK
                canvas.drawCircle(sx, sy, radius * 0.78f, fillPaint)

                // On a dark centre whatever the map: the bright tone
                arrowPaint.color = settings.routeColorPalette.lineArgb(if (isAltDir) 1 else 0, isDarkBasemap = true)
                arrowPaint.alpha = 255
                val bw = radius * 0.20f
                val bh = radius * 0.72f
                val gap = radius * 0.14f
                canvas.drawRoundRect(sx - gap - bw, sy - bh / 2f, sx - gap, sy + bh / 2f, bw * 0.4f, bw * 0.4f, arrowPaint)
                canvas.drawRoundRect(sx + gap, sy - bh / 2f, sx + gap + bw, sy + bh / 2f, bw * 0.4f, bw * 0.4f, arrowPaint)
            } else {
                fillPaint.color = accentColor
                fillPaint.alpha = alphaInt
                canvas.drawCircle(sx, sy, radius, fillPaint)

                // Direction chevron ONLY for moving active buses with valid/aligned heading; upright dot otherwise
                arrowPaint.color = readableInkOn(accentColor)
                arrowPaint.alpha = alphaInt
                val bearing = GttFleetAnalyzer.resolveDisplayBearing(
                    bus = bus,
                    routePatterns = routePatterns,
                    resolvedDirectionId = resolvedDirection,
                    rawBearing = bus.bearing,
                )
                if (bearing != null && !health.isInactiveOrSuspicious) {
                    drawDirectionalChevron(canvas, sx, sy, bearing, radius * 0.64f, arrowPaint)
                } else {
                    canvas.drawCircle(sx, sy, radius * 0.30f, arrowPaint)
                }
            }

            // Red corner dot ONLY if genuinely blocked (4+ min immobile), in depot, or off-route
            if (health.showBlockedWarningOnMap || health.isInDepot || health.isOffRoute) {
                val warnScale = metrics.radiusScale.coerceAtLeast(0.76f)
                canvas.drawCircle(sx + radius * 0.72f, sy - radius * 0.72f, 2.7f * scale * warnScale, ringPaint)
                canvas.drawCircle(sx + radius * 0.72f, sy - radius * 0.72f, 1.9f * scale * warnScale, staleDotPaint)
            }
        }
    }

    private fun drawEdgeScrims(
        canvas: Canvas,
        widthPx: Int,
        heightPx: Int,
        scale: Float,
        isMapDark: Boolean = true,
    ) {
        val edgeColor = if (isMapDark) 0x80000000.toInt() else 0x88F8FAFC.toInt()
        val transparent = if (isMapDark) 0x00000000 else 0x00F8FAFC
        val topH = (40f * scale).coerceAtMost(heightPx * 0.32f)
        val topPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, topH,
                edgeColor, transparent,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, widthPx.toFloat(), topH, topPaint)

        val botH = (30f * scale).coerceAtMost(heightPx * 0.26f)
        val botPaint = Paint().apply {
            shader = LinearGradient(
                0f, heightPx - botH, 0f, heightPx.toFloat(),
                transparent, edgeColor,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, heightPx - botH, widthPx.toFloat(), heightPx.toFloat(), botPaint)
    }

    private fun drawDirectionalChevron(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        bearingDeg: Float,
        size: Float,
        paint: Paint,
    ) {
        val rad = Math.toRadians(bearingDeg.toDouble())
        val sinA = sin(rad).toFloat()
        val cosA = cos(rad).toFloat()

        fun rotate(dx: Float, dy: Float): Pair<Float, Float> {
            val rx = dx * cosA - dy * sinA
            val ry = dx * sinA + dy * cosA
            return (cx + rx) to (cy + ry)
        }

        val tip = rotate(0f, -size)
        val right = rotate(size * 0.72f, size * 0.76f)
        val notch = rotate(0f, size * 0.25f)
        val left = rotate(-size * 0.72f, size * 0.76f)

        val path = Path().apply {
            moveTo(tip.first, tip.second)
            lineTo(right.first, right.second)
            lineTo(notch.first, notch.second)
            lineTo(left.first, left.second)
            close()
        }
        canvas.drawPath(path, paint)
    }
}
