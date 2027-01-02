package com.tobus.ui.map.maplibre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

internal const val ICON_ROUTE_ARROW = "tobus-route-arrow"

/** The first layer with names in it. The satellite has it too. */
private const val FIRST_NAMES_LAYER = "label-streets-major"

private const val STREET_HALO_OVER_LINE = 0.9f

/** From here on the line is wide enough to carry an arrow. */
internal const val ARROWS_FROM_ZOOM = 14.2f

/**
 * Below the names of the streets, as on a printed map: the line cut "Via dell'Arcivescovado" and the names of the districts in two.
 * Layers added one after the other keep their order.
 */
internal fun Style.addBelowNames(layer: Layer) {
    if (getLayer(FIRST_NAMES_LAYER) != null) addLayerBelow(layer, FIRST_NAMES_LAYER) else addLayer(layer)
}

/** The name of a street the line runs along lies on the line itself: with its full halo it wiped the colour out. */
internal fun thinStreetHalos(style: Style) {
    for (id in listOf(FIRST_NAMES_LAYER, "label-streets-minor")) {
        style.getLayer(id)?.setProperties(PropertyFactory.textHaloWidth(STREET_HALO_OVER_LINE))
    }
}

/** A thread of light on the coloured line. It falls from the top left whatever way the street runs, so it moves with the screen. */
internal fun installRouteLight(style: Style, routeOffset: Expression) {
    if (style.getLayer(MapLibreTransitIds.ROUTE_LIGHT_LAYER) == null) {
        style.addBelowNames(
            LineLayer(MapLibreTransitIds.ROUTE_LIGHT_LAYER, MapLibreTransitIds.ROUTE_SOURCE).withFilter(isSeenRoute()).withProperties(
                PropertyFactory.lineColor("#FFFFFF"),
                PropertyFactory.lineOpacity(buildRouteLightOpacityExpr(1f)),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                // Round joins of a line this thin came out as beads in the bends
                PropertyFactory.lineJoin(Property.LINE_JOIN_MITER),
                PropertyFactory.lineOffset(routeOffset),
                PropertyFactory.lineTranslate(arrayOf(-0.45f, -0.7f)),
                PropertyFactory.lineTranslateAnchor(Property.LINE_TRANSLATE_ANCHOR_VIEWPORT),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 0.8f),
                        Expression.stop(13.5, 1.15f),
                        Expression.stop(17.0, 1.7f),
                    ),
                ),
            ),
        )
    }
}

internal const val ROUTE_ARROW_OFFSET = 2.4f

/** The offset of the arrow is multiplied by this: 2.4 to 3.3, as the line (routeOffsetExpr). */
internal fun routeArrowSize(): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.zoom(),
    Expression.stop(13.5, 1f),
    Expression.stop(17.0, 1.375f),
)

/** Small arrows inside the line, close up: they say the way the vehicles go. */
internal fun installRouteArrows(style: Style, isDarkBasemap: Boolean) {
    if (style.getLayer(MapLibreTransitIds.ROUTE_ARROWS_LAYER) == null) {
        style.addImage(ICON_ROUTE_ARROW, routeArrow(isDarkBasemap), false)
        style.addBelowNames(
            SymbolLayer(MapLibreTransitIds.ROUTE_ARROWS_LAYER, MapLibreTransitIds.ROUTE_SOURCE)
                .withFilter(
                    Expression.all(
                        isSeenRoute(),
                        Expression.eq(Expression.get("hasArrows"), Expression.literal(true)),
                        Expression.eq(Expression.get("dimmed"), Expression.literal(false)),
                    ),
                )
                .withProperties(
                    PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                    PropertyFactory.symbolSpacing(72f),
                    PropertyFactory.iconImage(ICON_ROUTE_ARROW),
                    PropertyFactory.iconSize(routeArrowSize()),
                    PropertyFactory.iconOffset(
                        Expression.switchCase(
                            Expression.eq(Expression.toNumber(Expression.get("offsetSign")), Expression.literal(1)),
                            Expression.literal(arrayOf<Any>(0f, ROUTE_ARROW_OFFSET)),
                            Expression.literal(arrayOf<Any>(0f, 0f)),
                        ),
                    ),
                    PropertyFactory.iconOpacity(buildRouteArrowsOpacityExpr(1f)),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconPadding(0f),
                ).apply { minZoom = ARROWS_FROM_ZOOM },
        )
    }
}

internal fun buildRouteLightOpacityExpr(factor: Float): Expression = Expression.switchCase(
    Expression.eq(Expression.get("dimmed"), Expression.literal(true)),
    Expression.literal(0f),
    Expression.literal(0.40f * factor.coerceIn(0f, 1f)),
)

internal fun buildRouteArrowsOpacityExpr(factor: Float): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.zoom(),
    Expression.stop(ARROWS_FROM_ZOOM, 0f),
    Expression.stop(ARROWS_FROM_ZOOM + 0.3f, 1f * factor.coerceIn(0f, 1f)),
)

/** The light belongs to glass. Expressive keeps its line flat and full. */
@Composable
internal fun RouteLightEffect(activeStyle: Style?, styleReadyTick: Int, isLit: Boolean, isMapAlive: () -> Boolean) {
    LaunchedEffect(activeStyle, styleReadyTick, isLit) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        runCatching {
            style.getLayer(MapLibreTransitIds.ROUTE_LIGHT_LAYER)
                ?.setProperties(PropertyFactory.visibility(if (isLit) Property.VISIBLE else Property.NONE))
        }
    }
}

/** The pointer of the vehicles, small. Dark on the bright colours of the dark map, white on the deep ones of the light map. */
private fun routeArrow(isDarkBasemap: Boolean): Bitmap {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val size = (10f * density).roundToInt().coerceAtLeast(8)
    return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        it.density = (density * 160f).roundToInt()
        val middle = size / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL_AND_STROKE
            strokeWidth = 0.5f * density
            strokeJoin = Paint.Join.ROUND
            color = if (isDarkBasemap) AndroidColor.parseColor("#0E131B") else AndroidColor.WHITE
        }
        val pointer = Path().apply {
            moveTo(middle + 2.5f * density, middle)
            lineTo(middle - 2.1f * density, middle - 1.6f * density)
            lineTo(middle - 1.1f * density, middle)
            lineTo(middle - 2.1f * density, middle + 1.6f * density)
            close()
        }
        Canvas(it).drawPath(pointer, paint)
    }
}

/**
 * Whether the points of the line follow the order of its stops. A wrong arrow is worse than none: the OpenStreetMap lines used when
 * GTT does not answer can come in pieces, or run backwards.
 */
internal fun runsLikeItsStops(pattern: RoutePattern): Boolean {
    val points = pattern.segments.filter { it.size >= 2 }.singleOrNull() ?: return false
    if (pattern.stops.size < 4) return false
    val early = pattern.stops[pattern.stops.size / 4]
    val late = pattern.stops[pattern.stops.size * 3 / 4]
    return nearestIndex(points, early.lat, early.lon) < nearestIndex(points, late.lat, late.lon)
}

private fun nearestIndex(points: List<GeoPoint>, lat: Double, lon: Double): Int {
    val lonScale = cos(Math.toRadians(lat))
    return points.indices.minBy { hypot(points[it].lat - lat, (points[it].lon - lon) * lonScale) }
}

/**
 * The line while it traces itself: one layer for each colour, because the colour of a gradient cannot depend on the direction.
 * The shape stays the same and only the gradient moves. Shorter shapes, one after the other, were tried first: the map
 * cuts them into tiles again each time and showed two steps out of twenty.
 */
internal fun installRouteTrace(style: Style, routeOffset: Expression, width: Expression) {
    for (dir in 0..1) {
        if (style.getLayer(traceLayerId(dir)) != null) continue
        style.addBelowNames(
            LineLayer(traceLayerId(dir), MapLibreTransitIds.ROUTE_SOURCE)
                .withFilter(Expression.all(isTracedRoute(), Expression.eq(Expression.toNumber(Expression.get("dir")), Expression.literal(dir))))
                .withProperties(
                    PropertyFactory.visibility(Property.NONE),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    PropertyFactory.lineOffset(routeOffset),
                    PropertyFactory.lineWidth(width),
                ),
        )
    }
}

private fun traceLayerId(dir: Int) = "tobus-route-trace-$dir"

/** Draws the first [share] of the line, but for the [gapsOf] its detours; null takes the tracing away. */
internal fun setRouteTrace(
    style: Style,
    share: Float?,
    gapsOf: (dir: Int) -> List<ClosedFloatingPointRange<Float>> = { emptyList() },
    colorOf: (dir: Int) -> String,
) {
    for (dir in 0..1) {
        val layer = style.getLayer(traceLayerId(dir)) ?: continue
        if (share == null) {
            layer.setProperties(PropertyFactory.visibility(Property.NONE))
            continue
        }
        layer.setProperties(PropertyFactory.visibility(Property.VISIBLE), PropertyFactory.lineGradient(traceGradient(share, colorOf(dir), gapsOf(dir))))
    }
}

/** The colour up to [share] of the line, nothing after and nothing in the [gaps]. */
internal fun traceGradient(share: Float, colorHex: String, gaps: List<ClosedFloatingPointRange<Float>> = emptyList()): Expression {
    val color = AndroidColor.parseColor(colorHex)
    val clear = Expression.rgba(AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color), 0f)
    val stops = traceStops(share, gaps).map { (at, isDrawn) -> Expression.stop(at, if (isDrawn) Expression.color(color) else clear) }
    return Expression.step(Expression.lineProgress(), Expression.color(color), *stops.toTypedArray())
}

/** Where the traced line changes, always going up as the map wants: from there on it is drawn (true) or not. */
internal fun traceStops(share: Float, gaps: List<ClosedFloatingPointRange<Float>>): List<Pair<Float, Boolean>> {
    val end = share.coerceIn(0.002f, 0.998f)
    val stops = ArrayList<Pair<Float, Boolean>>()
    for (gap in gaps) {
        val last = stops.lastOrNull()?.first ?: 0f
        if (gap.start <= last || gap.endInclusive <= gap.start || gap.start >= end) continue
        stops += gap.start to false
        if (gap.endInclusive >= end) return stops
        stops += gap.endInclusive to true
    }
    return stops + (end to false)
}
