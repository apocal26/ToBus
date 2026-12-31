package com.tobus.ui.map.maplibre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.core.graphics.PathParser
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.map.readableInkOn
import kotlin.math.roundToInt
import org.maplibre.android.maps.Style

private const val MAX_LANDMARK_SPRITE_SETS = 2
private const val MAX_TRANSIT_SPRITE_SETS = 3

private val spriteCacheLock = Any()

private val landmarkSpriteCache = object : LinkedHashMap<String, Map<String, Bitmap>>(4, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, Bitmap>>?): Boolean =
        size > MAX_LANDMARK_SPRITE_SETS
}

private val transitSpriteCache = object : LinkedHashMap<String, Map<String, Bitmap>>(4, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, Bitmap>>?): Boolean =
        size > MAX_TRANSIT_SPRITE_SETS
}

/**
 * Clears cached sprite references under memory pressure without recycling bitmaps
 * that MapLibre's GL thread may still be uploading or referencing.
 */
internal fun clearMapLibreSpriteCaches() {
    synchronized(spriteCacheLock) {
        landmarkSpriteCache.clear()
        transitSpriteCache.clear()
    }
}

/** A place on the map: a 24x24 pictogram (Material Icons, or drawn here) on its own colour. */
private class LandmarkBadge(val id: String, val fill: String, val glyph: String, val isInverted: Boolean = false)

/**
 * Square, because round is what moves (vehicles) and where it stops (stops). And never gold or light blue: those are the two directions of
 * the line, and a gold museum next to a gold route looked like part of it.
 */
private val LANDMARK_BADGES = listOf(
    LandmarkBadge(
        MapLibreTransitIds.LM_RAIL,
        "#55647F",
        "M12,2c-4,0 -8,0.5 -8,4v9.5C4,17.43 5.57,19 7.5,19L6,20.5v0.5h2.23l2,-2L14,19l2,2h2v-0.5L16.5,19c1.93,0 3.5,-1.57 3.5,-3.5L20,6" +
            "c0,-3.5 -3.58,-4 -8,-4zM7.5,17c-0.83,0 -1.5,-0.67 -1.5,-1.5S6.67,14 7.5,14s1.5,0.67 1.5,1.5S8.33,17 7.5,17zM11,10L6,10L6,6h5v4z" +
            "M13,10L13,6h5v4h-5zM16.5,17c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z",
    ),
    LandmarkBadge(MapLibreTransitIds.LM_METRO, "#C8323C", "M3,20V4h4.4L12,12.6 16.6,4H21v16h-4.2v-8.4L13.4,18h-2.8L7.2,11.6V20z"),
    LandmarkBadge(MapLibreTransitIds.LM_HOSPITAL, "#C23B4A", "M9,3h6v6h6v6h-6v6H9v-6H3V9h6z", isInverted = true),
    LandmarkBadge(
        MapLibreTransitIds.LM_UNIVERSITY,
        "#7460AE",
        "M5,13.18v4L12,21l7,-3.82v-4L12,17l-7,-3.82zM12,3L1,9l11,6 9,-4.91V17h2V9L12,3z",
    ),
    LandmarkBadge(
        MapLibreTransitIds.LM_CULTURE,
        "#9A5B73",
        "M4,10v7h3v-7H4zM10,10v7h3v-7h-3zM2,22h19v-3H2v3zM16,10v7h3v-7h-3zM11.5,1L2,6v2h19V6l-9.5,-5z",
    ),
    // A cup: a ball at this size was only a dot, and a pitch looked like a banknote
    LandmarkBadge(
        MapLibreTransitIds.LM_STADIUM,
        "#3F7F78",
        "M19,5h-2V3H7v2H5C3.9,5 3,5.9 3,7v1c0,2.55 1.92,4.63 4.39,4.94 0.63,1.5 1.98,2.63 3.61,2.96V19H7v2h10v-2h-4v-3.1" +
            "c1.63,-0.33 2.98,-1.46 3.61,-2.96C19.08,12.63 21,10.55 21,8V7C21,5.9 20.1,5 19,5zM5,8V7h2v3.82C5.84,10.4 5,9.3 5,8z" +
            "M19,8c0,1.3 -0.84,2.4 -2,2.82V7h2V8z",
    ),
    LandmarkBadge(MapLibreTransitIds.LM_DEFAULT, "#5F6C80", "M12,6a6,6 0 1,0 0.01,0z"),
)

private fun drawLandmarkBadge(badge: LandmarkBadge, isDark: Boolean, density: Float, dpi: Int): Bitmap {
    val sizePx = (19f * density).roundToInt().coerceAtLeast(24)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bmp.density = dpi
    val canvas = Canvas(bmp)
    val middle = sizePx / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun square(half: Float, radius: Float, color: Int) {
        paint.color = color
        val r = radius * density
        canvas.drawRoundRect(middle - half * density, middle - half * density, middle + half * density, middle + half * density, r, r, paint)
    }
    val fill = AndroidColor.parseColor(badge.fill)
    val paper = if (isDark) AndroidColor.parseColor("#E9EEF6") else AndroidColor.WHITE
    square(9f, 5.4f, if (isDark) AndroidColor.parseColor("#0F141E") else AndroidColor.WHITE)
    square(8f, 4.6f, if (badge.isInverted) paper else fill)
    if (badge.isInverted && !isDark) {
        // White on a light map: the edge holds it
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f * density
        square(7.6f, 4.3f, fill)
        paint.style = Paint.Style.FILL
    }
    paint.color = if (badge.isInverted) fill else paper
    val glyph = PathParser.createPathFromPathData(badge.glyph)
    glyph.fillType = AndroidPath.FillType.EVEN_ODD
    val scale = 11f * density / 24f
    canvas.translate(middle - 12f * scale, middle - 12f * scale)
    canvas.scale(scale, scale)
    canvas.drawPath(glyph, paint)
    return bmp
}

/**
 * Generates and caches landmark badge bitmaps off the main thread so MapLibre style setup
 * never stalls UI frames on low-end devices.
 */
internal fun getOrCreateLandmarkDotSprites(isDark: Boolean, density: Float): Map<String, Bitmap> {
    val dpi = (density * 160f).roundToInt().coerceAtLeast(160)
    val cacheKey = "${dpi}_${if (isDark) 1 else 0}"
    synchronized(spriteCacheLock) {
        landmarkSpriteCache[cacheKey]?.let { return it }
    }

    val out = LinkedHashMap<String, Bitmap>(8)
    for (badge in LANDMARK_BADGES) out[badge.id] = drawLandmarkBadge(badge, isDark, density, dpi)

    // Single iconic Turin signature mark: refined monochrome Mole Antonelliana silhouette
    val haloArgb = if (isDark) AndroidColor.parseColor("#D40A0E16") else AndroidColor.parseColor("#E0F6F8FC")
    val moleInk = if (isDark) AndroidColor.parseColor("#E3BFCB") else AndroidColor.parseColor("#7D3F56")

    run {
        val sizePx = (24f * density).roundToInt().coerceAtLeast(36)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bmp.density = dpi
        val canvas = Canvas(bmp)
        val scale = sizePx / 24f
        canvas.save()
        canvas.scale(scale, scale)

        val molePath = AndroidPath().apply {
            // Solid neoclassical square base & stepped cornice shoulder
            moveTo(6.2f, 21.2f)
            lineTo(17.8f, 21.2f)
            lineTo(17.8f, 17.6f)
            lineTo(18.2f, 17.6f)
            lineTo(18.2f, 16.9f)
            lineTo(17.1f, 16.9f)
            // Sweeping quadrangular dome (cupola a padiglione)
            cubicTo(16.6f, 13.6f, 14.5f, 11.6f, 13.4f, 10.4f)
            // Panoramic balcony cornice & two-tier tempietto lantern
            lineTo(13.8f, 10.4f)
            lineTo(13.8f, 9.7f)
            lineTo(13.15f, 9.7f)
            lineTo(13.15f, 7.7f)
            lineTo(13.5f, 7.7f)
            lineTo(13.5f, 7.2f)
            lineTo(12.5f, 7.2f)
            // Slender needle spire tapering to the tip
            lineTo(12.0f, 2.0f)
            lineTo(11.5f, 7.2f)
            lineTo(10.5f, 7.2f)
            lineTo(10.5f, 7.7f)
            lineTo(10.85f, 7.7f)
            lineTo(10.85f, 9.7f)
            lineTo(10.2f, 9.7f)
            lineTo(10.2f, 10.4f)
            lineTo(10.6f, 10.4f)
            // Left dome curve back to shoulder & base
            cubicTo(9.5f, 11.6f, 7.4f, 13.6f, 6.9f, 16.9f)
            lineTo(5.8f, 16.9f)
            lineTo(5.8f, 17.6f)
            lineTo(6.2f, 17.6f)
            close()
        }

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.8f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = haloArgb
        }
        canvas.drawPath(molePath, haloPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = moleInk
            alpha = if (isDark) 236 else 228
        }
        canvas.drawPath(molePath, fillPaint)

        canvas.restore()
        out[MapLibreTransitIds.LM_MOLE] = bmp
    }

    synchronized(spriteCacheLock) {
        landmarkSpriteCache[cacheKey] = out
    }
    return out
}

internal fun registerLandmarkDotSprites(
    style: Style,
    isDark: Boolean,
    density: Float,
    preRendered: Map<String, Bitmap>? = null,
) {
    val sprites = preRendered ?: getOrCreateLandmarkDotSprites(isDark, density)
    for ((id, bmp) in sprites) {
        style.addImage(id, bmp, false)
    }
}

/**
 * Generates and caches all bus/status/chevron/star marker bitmaps off the main thread.
 */
internal fun getOrCreateTransitSprites(
    density: Float,
    palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    isDarkBasemap: Boolean = true,
): Map<String, Bitmap> {
    val dpi = (density * 160f).roundToInt().coerceAtLeast(160)
    val cacheKey = "${dpi}_${palette.id}_$isDarkBasemap"
    synchronized(spriteCacheLock) {
        transitSpriteCache[cacheKey]?.let { return it }
    }

    val primary = palette.lineArgb(0, isDarkBasemap)
    val secondary = palette.lineArgb(1, isDarkBasemap)
    val emerald = AndroidColor.parseColor("#10B981")
    val darkInk = AndroidColor.parseColor("#0B0F17")
    val out = LinkedHashMap<String, Bitmap>(20)

    fun add(id: String, fill: Int, hasArrow: Boolean, selected: Boolean) {
        out[id] = createBusMarkerBitmap(
            fillArgb = fill,
            inkArgb = darkInk,
            arrowArgb = readableInkOn(fill),
            hasArrow = hasArrow,
            selected = selected,
            density = density,
        )
    }

    add(MapLibreTransitIds.ICON_GOLD, primary, hasArrow = true, selected = false)
    add(MapLibreTransitIds.ICON_GOLD_SEL, primary, hasArrow = true, selected = true)
    add(MapLibreTransitIds.ICON_GOLD_NODIR, primary, hasArrow = false, selected = false)
    add(MapLibreTransitIds.ICON_GOLD_NODIR_SEL, primary, hasArrow = false, selected = true)

    add(MapLibreTransitIds.ICON_CYAN, secondary, hasArrow = true, selected = false)
    add(MapLibreTransitIds.ICON_CYAN_SEL, secondary, hasArrow = true, selected = true)
    add(MapLibreTransitIds.ICON_CYAN_NODIR, secondary, hasArrow = false, selected = false)
    add(MapLibreTransitIds.ICON_CYAN_NODIR_SEL, secondary, hasArrow = false, selected = true)

    add(MapLibreTransitIds.ICON_EXT_ARROW, emerald, hasArrow = true, selected = true)
    add(MapLibreTransitIds.ICON_EXT_NODIR, emerald, hasArrow = false, selected = true)

    out[MapLibreTransitIds.ICON_TERMINUS_GOLD] = createTerminusMarkerBitmap(primary, palette.primaryArgb, selected = false, density = density)
    out[MapLibreTransitIds.ICON_TERMINUS_GOLD_SEL] = createTerminusMarkerBitmap(primary, palette.primaryArgb, selected = true, density = density)
    out[MapLibreTransitIds.ICON_TERMINUS_CYAN] = createTerminusMarkerBitmap(secondary, palette.secondaryArgb, selected = false, density = density)
    out[MapLibreTransitIds.ICON_TERMINUS_CYAN_SEL] = createTerminusMarkerBitmap(secondary, palette.secondaryArgb, selected = true, density = density)

    out[MapLibreTransitIds.ICON_DEPOT] = createDepotMarkerBitmap(selected = false, density = density)
    out[MapLibreTransitIds.ICON_DEPOT_SEL] = createDepotMarkerBitmap(selected = true, density = density)

    out[MapLibreTransitIds.ICON_OFF_ROUTE] = createOffRouteMarkerBitmap(selected = false, density = density)
    out[MapLibreTransitIds.ICON_OFF_ROUTE_SEL] = createOffRouteMarkerBitmap(selected = true, density = density)

    out[MapLibreTransitIds.ICON_STALE] = createStaleAlertMarkerBitmap(selected = false, density = density)
    out[MapLibreTransitIds.ICON_STALE_SEL] = createStaleAlertMarkerBitmap(selected = true, density = density)
    out[MapLibreTransitIds.ICON_CROWDED_BADGE] = createCrowdedBadgeBitmap(density = density)

    out[MapLibreTransitIds.ICON_ROUTE_CHEVRON] = createRouteChevronBitmap(density = density)
    out[MapLibreTransitIds.ICON_FAV_STOP_STAR] = createFavoriteStarBitmap(density = density)

    synchronized(spriteCacheLock) {
        transitSpriteCache[cacheKey] = out
    }
    return out
}

internal fun registerTransitSprites(
    style: Style,
    density: Float,
    palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    isDarkBasemap: Boolean = true,
    preRendered: Map<String, Bitmap>? = null,
) {
    val sprites = preRendered ?: getOrCreateTransitSprites(density, palette, isDarkBasemap)
    for ((id, bmp) in sprites) {
        style.addImage(id, bmp, false)
    }
}

private fun createFavoriteStarBitmap(density: Float): Bitmap {
    val sizePx = (13f * density).roundToInt().coerceAtLeast(18)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val outerR = sizePx * 0.42f
    val innerR = outerR * 0.44f

    val path = AndroidPath()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outerR else innerR
        val angleRad = Math.toRadians(-90.0 + i * 36.0)
        val x = cx + (r * kotlin.math.cos(angleRad)).toFloat()
        val y = cy + (r * kotlin.math.sin(angleRad)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()

    val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        strokeJoin = Paint.Join.ROUND
        color = AndroidColor.argb(145, 131, 24, 67)
    }
    canvas.drawPath(path, edgePaint)

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = AndroidColor.WHITE
    }
    canvas.drawPath(path, fillPaint)

    return bitmap
}

private fun createRouteChevronBitmap(density: Float): Bitmap {
    val sizePx = (14f * density).roundToInt().coerceAtLeast(18)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val arm = sizePx * 0.25f

    val path = AndroidPath().apply {
        moveTo(cx - arm * 0.65f, cy - arm)
        lineTo(cx + arm * 0.65f, cy)
        lineTo(cx - arm * 0.65f, cy + arm)
    }

    val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.2f * density
        color = AndroidColor.argb(190, 8, 12, 20)
    }
    canvas.drawPath(path, outlinePaint)

    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.75f * density
        color = AndroidColor.WHITE
    }
    canvas.drawPath(path, corePaint)

    return bitmap
}

private fun createBusMarkerBitmap(
    fillArgb: Int,
    inkArgb: Int,
    arrowArgb: Int,
    hasArrow: Boolean,
    selected: Boolean,
    density: Float,
): Bitmap {
    val sizeDp = if (selected) 56f else 44f
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val baseRadius = (if (selected) 15.8f else 12.8f) * density

    paint.style = Paint.Style.FILL
    paint.color = fillArgb
    paint.alpha = if (selected) 125 else 68
    canvas.drawCircle(cx, cy, baseRadius + (if (selected) 9.8f else 5.8f) * density, paint)

    if (selected) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * density
        paint.color = AndroidColor.WHITE
        paint.alpha = 248
        canvas.drawCircle(cx, cy, baseRadius + 4.6f * density, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = inkArgb
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius + 2.2f * density, paint)

    paint.color = fillArgb
    paint.alpha = 255
    canvas.drawCircle(cx, cy, baseRadius, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.2f * density
    paint.color = AndroidColor.WHITE
    paint.alpha = 135
    canvas.drawCircle(cx, cy, baseRadius - 0.8f * density, paint)

    if (hasArrow) {
        val arrowR = baseRadius * 0.66f
        val path = AndroidPath().apply {
            moveTo(cx, cy - arrowR)
            lineTo(cx + arrowR * 0.72f, cy + arrowR * 0.68f)
            lineTo(cx, cy + arrowR * 0.24f)
            lineTo(cx - arrowR * 0.72f, cy + arrowR * 0.68f)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = arrowArgb
        paint.alpha = 255
        canvas.drawPath(path, paint)
    } else {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.0f * density
        paint.color = arrowArgb
        paint.alpha = 230
        canvas.drawCircle(cx, cy, baseRadius * 0.48f, paint)

        paint.style = Paint.Style.FILL
        paint.alpha = 255
        canvas.drawCircle(cx, cy, baseRadius * 0.22f, paint)
    }

    return bitmap
}

/**
 * Always-upright badge for a live service bus waiting at its terminus ("Al capolinea").
 */
private fun createTerminusMarkerBitmap(
    directionAccentArgb: Int,
    /** The bars lie on a dark centre on every map: they keep the bright tone. */
    barsArgb: Int,
    selected: Boolean,
    density: Float,
): Bitmap {
    val sizeDp = if (selected) 56f else 44f
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val baseRadius = (if (selected) 15.6f else 12.6f) * density

    paint.style = Paint.Style.FILL
    paint.color = directionAccentArgb
    paint.alpha = if (selected) 118 else 64
    canvas.drawCircle(cx, cy, baseRadius + (if (selected) 9.4f else 5.4f) * density, paint)

    if (selected) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.4f * density
        paint.color = AndroidColor.WHITE
        paint.alpha = 248
        canvas.drawCircle(cx, cy, baseRadius + 4.4f * density, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#0B0F17")
    paint.alpha = 252
    canvas.drawCircle(cx, cy, baseRadius + 2.0f * density, paint)

    paint.color = directionAccentArgb
    paint.alpha = 255
    canvas.drawCircle(cx, cy, baseRadius, paint)

    paint.color = AndroidColor.parseColor("#111726")
    canvas.drawCircle(cx, cy, baseRadius - 2.9f * density, paint)

    val barW = baseRadius * 0.22f
    val barH = baseRadius * 0.78f
    val barGap = baseRadius * 0.16f
    val barCorner = barW * 0.45f
    paint.style = Paint.Style.FILL
    paint.color = barsArgb
    paint.alpha = 255
    canvas.drawRoundRect(
        RectF(cx - barGap - barW, cy - barH / 2f, cx - barGap, cy + barH / 2f),
        barCorner,
        barCorner,
        paint,
    )
    canvas.drawRoundRect(
        RectF(cx + barGap, cy - barH / 2f, cx + barGap + barW, cy + barH / 2f),
        barCorner,
        barCorner,
        paint,
    )

    return bitmap
}

/**
 * Always-upright badge for a bus inside a GTT depot or returning off-route toward a depot.
 */
private fun createDepotMarkerBitmap(
    selected: Boolean,
    density: Float,
): Bitmap {
    val sizeDp = if (selected) 56f else 44f
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val amberRim = AndroidColor.parseColor("#F59E0B")
    val slateFill = AndroidColor.parseColor("#1E293B")
    val glyphColor = AndroidColor.parseColor("#FEF3C7")

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val baseRadius = (if (selected) 15.2f else 12.2f) * density

    paint.style = Paint.Style.FILL
    paint.color = amberRim
    paint.alpha = if (selected) 96 else 44
    canvas.drawCircle(cx, cy, baseRadius + (if (selected) 8.6f else 4.8f) * density, paint)

    if (selected) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f * density
        paint.color = AndroidColor.WHITE
        paint.alpha = 245
        canvas.drawCircle(cx, cy, baseRadius + 4.2f * density, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#0B0F17")
    paint.alpha = 245
    canvas.drawCircle(cx, cy, baseRadius + 2.0f * density, paint)

    paint.color = slateFill
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.3f * density
    paint.color = amberRim
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius - 1.15f * density, paint)

    val roofHalfW = baseRadius * 0.54f
    val roofPeakY = cy - baseRadius * 0.50f
    val roofEaveY = cy - baseRadius * 0.14f
    val roofPath = AndroidPath().apply {
        moveTo(cx - roofHalfW, roofEaveY)
        lineTo(cx, roofPeakY)
        lineTo(cx + roofHalfW, roofEaveY)
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.0f * density
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    paint.color = amberRim
    paint.alpha = 255
    canvas.drawPath(roofPath, paint)

    val dTop = cy - baseRadius * 0.04f
    val dBot = cy + baseRadius * 0.46f
    val dLeft = cx - baseRadius * 0.24f
    val dMidX = cx + baseRadius * 0.02f
    val dRight = cx + baseRadius * 0.28f
    val dPath = AndroidPath().apply {
        moveTo(dLeft, dTop)
        lineTo(dLeft, dBot)
        lineTo(dMidX, dBot)
        quadTo(dRight, dBot, dRight, (dTop + dBot) * 0.5f)
        quadTo(dRight, dTop, dMidX, dTop)
        close()
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.95f * density
    paint.color = glyphColor
    canvas.drawPath(dPath, paint)

    return bitmap
}

/**
 * Always-upright badge for a bus/tram operating off its normal route outside a GTT depot.
 * Visually distinct from the GTT depot "D" house icon and red stalled/stale "!" icon.
 */
private fun createOffRouteMarkerBitmap(
    selected: Boolean,
    density: Float,
): Bitmap {
    val sizeDp = if (selected) 56f else 44f
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val amberRim = AndroidColor.parseColor("#F59E0B")
    val slateFill = AndroidColor.parseColor("#1E293B")
    val glyphColor = AndroidColor.parseColor("#FEF3C7")

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val baseRadius = (if (selected) 15.2f else 12.2f) * density

    paint.style = Paint.Style.FILL
    paint.color = amberRim
    paint.alpha = if (selected) 96 else 44
    canvas.drawCircle(cx, cy, baseRadius + (if (selected) 8.6f else 4.8f) * density, paint)

    if (selected) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f * density
        paint.color = AndroidColor.WHITE
        paint.alpha = 245
        canvas.drawCircle(cx, cy, baseRadius + 4.2f * density, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#0B0F17")
    paint.alpha = 245
    canvas.drawCircle(cx, cy, baseRadius + 2.0f * density, paint)

    paint.color = slateFill
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.3f * density
    paint.color = amberRim
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius - 1.15f * density, paint)

    // Detour arrow: vertical stem curving up-right to a crisp chevron + faint main-line dot
    val arrowPath = AndroidPath().apply {
        val stemX = cx - baseRadius * 0.16f
        moveTo(stemX, cy + baseRadius * 0.44f)
        lineTo(stemX, cy + baseRadius * 0.04f)
        quadTo(stemX, cy - baseRadius * 0.24f, cx + baseRadius * 0.34f, cy - baseRadius * 0.32f)
    }
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.0f * density
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    paint.color = glyphColor
    paint.alpha = 255
    canvas.drawPath(arrowPath, paint)

    val headPath = AndroidPath().apply {
        val tipX = cx + baseRadius * 0.38f
        val tipY = cy - baseRadius * 0.33f
        moveTo(tipX - baseRadius * 0.30f, tipY - baseRadius * 0.10f)
        lineTo(tipX, tipY)
        lineTo(tipX - baseRadius * 0.14f, tipY + baseRadius * 0.28f)
    }
    paint.color = amberRim
    canvas.drawPath(headPath, paint)

    // Subtle abandoned-route ghost dot on upper-left to communicate deviation
    paint.style = Paint.Style.FILL
    paint.color = glyphColor
    paint.alpha = 145
    canvas.drawCircle(cx - baseRadius * 0.16f, cy - baseRadius * 0.44f, 1.35f * density, paint)

    return bitmap
}

/**
 * Always-upright alert badge for stale GPS or mid-route stalled bus.
 */
private fun createStaleAlertMarkerBitmap(
    selected: Boolean,
    density: Float,
): Bitmap {
    val sizeDp = if (selected) 56f else 44f
    val sizePx = (sizeDp * density).roundToInt().coerceAtLeast(48)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f

    val coralRim = AndroidColor.parseColor("#F87171")
    val darkCore = AndroidColor.parseColor("#2A151D")
    val glyphColor = AndroidColor.parseColor("#FEE2E2")

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val baseRadius = (if (selected) 15.2f else 12.2f) * density

    paint.style = Paint.Style.FILL
    paint.color = coralRim
    paint.alpha = if (selected) 96 else 44
    canvas.drawCircle(cx, cy, baseRadius + (if (selected) 8.6f else 4.8f) * density, paint)

    if (selected) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f * density
        paint.color = AndroidColor.WHITE
        paint.alpha = 245
        canvas.drawCircle(cx, cy, baseRadius + 4.2f * density, paint)
    }

    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#0B0F17")
    paint.alpha = 245
    canvas.drawCircle(cx, cy, baseRadius + 2.0f * density, paint)

    paint.color = darkCore
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.3f * density
    paint.color = coralRim
    paint.alpha = 250
    canvas.drawCircle(cx, cy, baseRadius - 1.15f * density, paint)

    val stemW = baseRadius * 0.22f
    val stemTop = cy - baseRadius * 0.48f
    val stemBot = cy + baseRadius * 0.12f
    paint.style = Paint.Style.FILL
    paint.color = glyphColor
    paint.alpha = 255
    canvas.drawRoundRect(
        RectF(cx - stemW / 2f, stemTop, cx + stemW / 2f, stemBot),
        stemW * 0.5f,
        stemW * 0.5f,
        paint,
    )
    canvas.drawCircle(cx, cy + baseRadius * 0.36f, stemW * 0.58f, paint)

    return bitmap
}

/**
 * Compact upright two-person crowd badge displayed on the shoulder of buses with active
 * GTT capacity/crowding notices.
 */
private fun createCrowdedBadgeBitmap(density: Float): Bitmap {
    val sizePx = (20f * density).roundToInt().coerceAtLeast(24)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val r = sizePx * 0.41f

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#0B0F17")
    paint.alpha = 248
    canvas.drawCircle(cx, cy, r + 1.35f * density, paint)

    paint.color = AndroidColor.parseColor("#F97316")
    paint.alpha = 255
    canvas.drawCircle(cx, cy, r, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 1.0f * density
    paint.color = AndroidColor.parseColor("#FFF7ED")
    paint.alpha = 185
    canvas.drawCircle(cx, cy, r - 0.55f * density, paint)

    // Back-right secondary person silhouette (slightly softer white)
    paint.style = Paint.Style.FILL
    paint.color = AndroidColor.parseColor("#FFEDD5")
    paint.alpha = 245
    val backHeadX = cx + r * 0.25f
    val backHeadY = cy - r * 0.22f
    canvas.drawCircle(backHeadX, backHeadY, r * 0.19f, paint)
    val backBody = RectF(
        backHeadX - r * 0.30f,
        cy + r * 0.03f,
        backHeadX + r * 0.30f,
        cy + r * 0.56f,
    )
    canvas.drawArc(backBody, 180f, 180f, true, paint)

    // Front-left primary person silhouette (pure crisp white)
    paint.color = AndroidColor.WHITE
    paint.alpha = 255
    val frontHeadX = cx - r * 0.17f
    val frontHeadY = cy - r * 0.16f
    canvas.drawCircle(frontHeadX, frontHeadY, r * 0.22f, paint)
    val frontBody = RectF(
        frontHeadX - r * 0.36f,
        cy + r * 0.10f,
        frontHeadX + r * 0.36f,
        cy + r * 0.70f,
    )
    canvas.drawArc(frontBody, 180f, 180f, true, paint)

    return bitmap
}

/**
 * Creates a seamless, tileable 14dp diagonal 45° architectural micro-hatch tile for depot zones.
 */
internal fun createDepotHatchPatternBitmap(
    isDarkBasemap: Boolean,
    density: Float,
): Bitmap {
    val tilePx = 32
    val bitmap = Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888)
    bitmap.density = (density * 160f).roundToInt().coerceAtLeast(160)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.15f * density).coerceIn(1.2f, 2.8f)
        color = if (isDarkBasemap) {
            AndroidColor.argb(64, 147, 164, 191)
        } else {
            AndroidColor.argb(60, 100, 116, 139)
        }
    }
    val s = tilePx.toFloat()
    canvas.drawLine(-s, s, s, -s, paint)
    canvas.drawLine(0f, s, s, 0f, paint)
    canvas.drawLine(0f, 2f * s, 2f * s, 0f, paint)
    return bitmap
}
