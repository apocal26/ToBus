package com.tobus.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import com.tobus.data.model.DetourStop
import com.tobus.data.model.DrawnDetour
import com.tobus.data.model.GeoPoint
import com.tobus.data.model.RouteColorPalette
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import kotlin.math.roundToInt
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** The detours in force, of every line. Local and not a parameter: the map and three stop cards read it. */
internal val LocalDrawnDetours = compositionLocalOf<List<DrawnDetour>> { emptyList() }

/**
 * The edge that makes a detour. Inside it the line keeps the colour of its direction: all red, with two directions on the same street,
 * nobody could tell which was which (seen by the user on 26/12/2026). Arrows along the line say the way the bus goes.
 */
internal const val DETOUR_ON_DARK = "#FF5A3C"
internal const val DETOUR_ON_LIGHT = "#D9331A"

private const val KIND_PATH = "path"
private const val KIND_LABEL = "label"
private const val LABEL_OFFSET = 1.95f
private const val KIND_REPLACED = "replaced"
private const val KIND_STOP = "stop"
private const val ICON_ARROW = "tobus-detour-arrow"
private const val ICON_SKIPPED = "tobus-detour-stop-skipped"
private const val ICON_SERVED = "tobus-detour-stop-served"
private const val ICON_MAYBE = "tobus-detour-stop-maybe"

private fun isKind(kind: String) = Expression.eq(Expression.get("kind"), Expression.literal(kind))

private fun widthByZoom(far: Float, middle: Float, near: Float) = Expression.interpolate(
    Expression.linear(),
    Expression.zoom(),
    Expression.stop(10.0, far),
    Expression.stop(13.5, middle),
    Expression.stop(17.0, near),
)

/** Wider than the route, so the two directions stand further apart than there. */
private fun detourOffset(): Expression {
    val sign = Expression.toNumber(Expression.get("offsetSign"))
    return Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(10.0, Expression.product(sign, Expression.literal(2.5f))),
        Expression.stop(13.5, Expression.product(sign, Expression.literal(ARROW_OFFSET))),
        Expression.stop(17.0, Expression.product(sign, Expression.literal(7.4f))),
    )
}

private const val ARROW_OFFSET = 5.2f

private fun detourColor(isDarkBasemap: Boolean, palette: RouteColorPalette) = Expression.match(
    Expression.get("dir"),
    Expression.literal(palette.lineHex(0, isDarkBasemap)),
    Expression.stop(1, Expression.literal(palette.lineHex(1, isDarkBasemap))),
)

/** The palette can change without loading the map again. */
internal fun applyDetourPalette(style: Style, isDarkBasemap: Boolean, palette: RouteColorPalette) {
    style.getLayer(MapLibreTransitIds.DETOUR_LINE_LAYER)?.setProperties(PropertyFactory.lineColor(detourColor(isDarkBasemap, palette)))
}

/** Between the route and the stops. [routeOffset] is for the stretch left out, which lies on the route. */
internal fun installDetourLines(style: Style, isDarkBasemap: Boolean, routeOffset: Expression, palette: RouteColorPalette) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_REPLACED_LAYER) != null) return
    val dimmed = Expression.switchCase(
        Expression.eq(Expression.get("dimmed"), Expression.literal(true)),
        Expression.literal(0.18f),
        Expression.literal(1f),
    )
    fun line(id: String, kind: String, offset: Expression, width: Expression, cap: String = Property.LINE_CAP_ROUND) =
        LineLayer(id, MapLibreTransitIds.DETOUR_SOURCE).withFilter(isKind(kind)).withProperties(
            PropertyFactory.lineWidth(width),
            PropertyFactory.lineOffset(offset),
            PropertyFactory.lineCap(cap),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(dimmed),
        )
    // The stretch left out keeps its place but loses its colour
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_REPLACED_LAYER, KIND_REPLACED, routeOffset, widthByZoom(3.0f, 4.3f, 6.0f), Property.LINE_CAP_BUTT)
            .withProperties(PropertyFactory.lineColor(if (isDarkBasemap) "#475063" else "#B4BCC8")),
    )
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_CASING_LAYER, KIND_PATH, detourOffset(), widthByZoom(4.8f, 10.0f, 14.6f))
            .withProperties(PropertyFactory.lineColor(if (isDarkBasemap) "#0B0F17" else "#FFFFFF")),
    )
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_EDGE_LAYER, KIND_PATH, detourOffset(), widthByZoom(4.0f, 8.4f, 12.4f))
            .withProperties(PropertyFactory.lineColor(if (isDarkBasemap) DETOUR_ON_DARK else DETOUR_ON_LIGHT)),
    )
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_LINE_LAYER, KIND_PATH, detourOffset(), widthByZoom(2.2f, 5.0f, 7.6f))
            .withProperties(PropertyFactory.lineColor(detourColor(isDarkBasemap, palette))),
    )
}

/** Above the stops of the line, below the vehicles. */
internal fun installDetourStops(style: Style, isDarkBasemap: Boolean) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_STOPS_LAYER) != null) return
    for ((id, bitmap) in detourIcons(isDarkBasemap)) style.addImage(id, bitmap, false)
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.DETOUR_ARROWS_LAYER, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(Expression.all(isKind(KIND_PATH), Expression.eq(Expression.get("dimmed"), Expression.literal(false))))
            .withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                PropertyFactory.symbolSpacing(30f),
                PropertyFactory.iconImage(ICON_ARROW),
                PropertyFactory.iconSize(widthByZoom(0.48f, 1f, 1.42f)),
                // Scaled with the arrow, as the line's own offset is with the zoom: it stays on its line
                PropertyFactory.iconOffset(
                    Expression.switchCase(
                        Expression.eq(Expression.toNumber(Expression.get("offsetSign")), Expression.literal(1)),
                        Expression.literal(arrayOf<Any>(0f, ARROW_OFFSET)),
                        Expression.literal(arrayOf<Any>(0f, 0f)),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconPadding(0f),
            ),
    )
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.DETOUR_LABEL_LAYER, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(isKind(KIND_LABEL))
            .withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE_CENTER),
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textMaxAngle(20f),
                PropertyFactory.textOffset(
                    Expression.switchCase(
                        Expression.eq(Expression.get("below"), Expression.literal(true)),
                        Expression.literal(arrayOf<Any>(0f, LABEL_OFFSET)),
                        Expression.literal(arrayOf<Any>(0f, -LABEL_OFFSET)),
                    ),
                ),
                PropertyFactory.textColor(if (isDarkBasemap) "#FFB4A3" else "#A8240F"),
                PropertyFactory.textHaloColor(if (isDarkBasemap) "rgba(8, 11, 16, 0.92)" else "rgba(255, 255, 255, 0.95)"),
                PropertyFactory.textHaloWidth(1.8f),
            ),
    )
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.DETOUR_STOPS_LAYER, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(isKind(KIND_STOP))
            .withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconSize(widthByZoom(0.6f, 0.86f, 1.2f)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(
                    Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(12.4, 0f), Expression.stop(13.0, 1f)),
                ),
                // Names only from close, and only of the stops the line gains: "?" where nobody has confirmed them
                PropertyFactory.textField(
                    Expression.step(Expression.zoom(), Expression.literal(""), Expression.stop(14.5, Expression.get("label"))),
                ),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(11f),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT),
                PropertyFactory.textOffset(arrayOf(1.25f, 0f)),
                PropertyFactory.textOptional(true),
                PropertyFactory.textColor(if (isDarkBasemap) "#FFB4A3" else "#A8240F"),
                PropertyFactory.textHaloColor(if (isDarkBasemap) "rgba(8, 11, 16, 0.92)" else "rgba(255, 255, 255, 0.95)"),
                PropertyFactory.textHaloWidth(1.6f),
            ),
    )
}

/**
 * The longest stretch without a bend, where "estimated route" is written. Left to choose along the whole road, the map found only bends on the
 * real 68+ of 29/12/2026 and wrote it nowhere, at any zoom.
 */
internal fun longestStraight(path: List<GeoPoint>): List<GeoPoint> {
    if (path.size < 3) return path
    val east = kotlin.math.cos(Math.toRadians(path[0].lat))
    fun angle(i: Int) = Math.toDegrees(kotlin.math.atan2(path[i + 1].lat - path[i].lat, (path[i + 1].lon - path[i].lon) * east))
    fun length(i: Int) = kotlin.math.hypot(path[i + 1].lat - path[i].lat, (path[i + 1].lon - path[i].lon) * east)
    var best = 0..0
    var start = 0
    for (i in 1 until path.size - 1) {
        // Against the first of the stretch, not the one before: many small bends make a curve
        val turn = kotlin.math.abs((angle(i) - angle(start) + 540) % 360 - 180)
        if (turn > 15) start = i
        if ((start..i).sumOf(::length) > best.sumOf(::length)) best = start..i
    }
    return path.subList(best.first, best.last + 2)
}

internal fun buildDetourFeatureCollection(
    detours: List<DrawnDetour>,
    bothDirections: Boolean,
    highlightedDirectionId: Int?,
    dimAll: Boolean,
    showStops: Boolean,
    colorByDirection: Boolean = true,
    selectedStopId: String? = null,
): FeatureCollection {
    val features = detours.flatMap { detour ->
        val isOther = highlightedDirectionId != null && detour.directionId != highlightedDirectionId
        val isDimmed = dimAll || isOther
        val offsetSign = if (!bothDirections || (!dimAll && detour.directionId == highlightedDirectionId)) 0 else 1
        fun line(points: List<GeoPoint>, kind: String) =
            Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })).apply {
                addStringProperty("kind", kind)
                addNumberProperty("offsetSign", offsetSign)
                addNumberProperty("dir", if (colorByDirection) detour.directionId else 0)
                addBooleanProperty("dimmed", isDimmed)
                if (kind == KIND_LABEL) {
                    addStringProperty("label", tr("percorso stimato", "estimated route"))
                    // The names of the stops are to the right of their sign: on a road that goes down to the right they are above it
                    val (west, east) = listOf(points.first(), points.last()).sortedBy { it.lon }
                    addBooleanProperty("below", east.lat < west.lat)
                }
            }
        fun stop(it: DetourStop, icon: String, label: String) =
            Feature.fromGeometry(Point.fromLngLat(it.stop.lon, it.stop.lat)).apply {
                addStringProperty("kind", KIND_STOP)
                addStringProperty("icon", icon)
                addStringProperty("label", label)
            }
        buildList {
            if (detour.replaced.size >= 2) add(line(detour.replaced, KIND_REPLACED))
            add(line(detour.path, KIND_PATH))
            if (!isDimmed) add(line(longestStraight(detour.path), KIND_LABEL))
            if (showStops && !isDimmed) {
                detour.skippedStops.forEach { add(stop(it, ICON_SKIPPED, "")) }
                detour.extraStops.forEach {
                    // The open stop already has its name from the map: written twice, one over the other
                    val name = if (it.stop.stopId == selectedStopId) "" else shortTurinPlaceName(it.stop.name)
                    add(if (it.isDeclaredByGtt) stop(it, ICON_SERVED, name) else stop(it, ICON_MAYBE, if (name.isEmpty()) "" else "$name ?"))
                }
            }
        }
    }
    return FeatureCollection.fromFeatures(features)
}

/** Writes the detours into the map. Nothing to compute while they do not change: at rest it costs nothing. */
@Composable
internal fun DetourLayerEffect(
    activeStyle: Style?,
    styleReadyTick: Int,
    detours: List<DrawnDetour>,
    bothDirections: Boolean,
    highlightedDirectionId: Int?,
    dimAll: Boolean,
    showStops: Boolean,
    colorByDirection: Boolean,
    selectedStopId: String?,
    isMapAlive: () -> Boolean,
) {
    LaunchedEffect(activeStyle, styleReadyTick, detours, bothDirections, highlightedDirectionId, dimAll, showStops, colorByDirection, selectedStopId) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        runCatching {
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DETOUR_SOURCE)
                ?.setGeoJson(buildDetourFeatureCollection(detours, bothDirections, highlightedDirectionId, dimAll, showStops, colorByDirection, selectedStopId))
        }
    }
}

/**
 * Discs with a sign one can read: cross for a stop left out, tick for one GTT says is served, question mark for one the bus only passes.
 * Three signs, not only three colours. A white ring keeps them apart from the line under them.
 */
private fun detourIcons(isDarkBasemap: Boolean): Map<String, Bitmap> {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val ink = AndroidColor.parseColor("#0E131B")
    fun bitmap(sizeDp: Float, draw: (Canvas, Paint, Float) -> Unit): Bitmap {
        val size = (sizeDp * density).roundToInt().coerceAtLeast(8)
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            it.density = (density * 160f).roundToInt()
            draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }, size / 2f)
        }
    }
    fun disc(color: Int, onDisc: Int = AndroidColor.WHITE, sign: (Canvas, Paint, Float) -> Unit) = bitmap(23f) { canvas, paint, c ->
        paint.style = Paint.Style.FILL
        paint.color = AndroidColor.argb(70, 0, 0, 0)
        canvas.drawCircle(c, c * 1.04f, c * 0.95f, paint)
        paint.color = AndroidColor.WHITE
        canvas.drawCircle(c, c, c * 0.92f, paint)
        paint.color = color
        canvas.drawCircle(c, c, c * 0.75f, paint)
        paint.style = Paint.Style.STROKE
        if (onDisc != AndroidColor.WHITE) {
            paint.strokeWidth = c * 0.14f
            paint.color = onDisc
            canvas.drawCircle(c, c, c * 0.75f, paint)
        }
        paint.strokeWidth = c * 0.2f
        paint.color = onDisc
        sign(canvas, paint, c)
    }
    return mapOf(
        ICON_ARROW to bitmap(13.5f) { canvas, paint, c ->
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = c * 0.34f
            // White fades on the bright colours of the dark map
            paint.color = if (isDarkBasemap) ink else AndroidColor.WHITE
            val tip = android.graphics.Path().apply {
                moveTo(c * 0.72f, c * 0.5f)
                lineTo(c * 1.3f, c)
                lineTo(c * 0.72f, c * 1.5f)
            }
            canvas.drawPath(tip, paint)
        },
        ICON_SKIPPED to disc(AndroidColor.parseColor("#5B6475")) { canvas, paint, c ->
            val arm = c * 0.3f
            canvas.drawLine(c - arm, c - arm, c + arm, c + arm, paint)
            canvas.drawLine(c - arm, c + arm, c + arm, c - arm, paint)
        },
        ICON_SERVED to disc(AndroidColor.parseColor("#0A7F4F")) { canvas, paint, c ->
            canvas.drawPath(
                android.graphics.Path().apply {
                    moveTo(c * 0.64f, c * 1.03f)
                    lineTo(c * 0.9f, c * 1.28f)
                    lineTo(c * 1.37f, c * 0.74f)
                },
                paint,
            )
        },
        // Hollow: on the orange line a full orange one got lost
        ICON_MAYBE to disc(AndroidColor.WHITE, onDisc = ink) { canvas, paint, c ->
            paint.style = Paint.Style.FILL
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            paint.textSize = c * 1.16f
            canvas.drawText("?", c, c - (paint.ascent() + paint.descent()) / 2f, paint)
        },
    )
}
