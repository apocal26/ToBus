package com.tobus.ui.map.maplibre

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.tobus.core.tr
import com.tobus.data.model.detours.DetourStop
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.model.transit.RoutePattern
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.linepicker.icon
import kotlin.math.roundToInt
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** The detours in force, of every line. Local and not a parameter: the map and three stop cards read it. */
internal val LocalDrawnDetours = compositionLocalOf<List<DrawnDetour>> { emptyList() }

/** The detours the map really draws for [line]: what is said of a vehicle must match what is seen, see [DrawnDetours.fitting]. */
@Composable
internal fun rememberDetoursOnMap(line: String, patterns: List<RoutePattern>): List<DrawnDetour> {
    val all = LocalDrawnDetours.current
    return remember(all, line, patterns) { DrawnDetours.fitting(all, line, patterns) }
}

/**
 * The edge that makes a detour. Inside it the line keeps the colour of its direction: all red, with two directions on the same street,
 * nobody could tell which was which (seen by the user on 26/12/2026). For the rest it is the same line as the route, as wide and in the
 * same place: twice as wide and further out, it looked laid on the map by mistake and never met the route (30/12/2026).
 */
internal const val DETOUR_ON_DARK = "#FF5A3C"
internal const val DETOUR_ON_LIGHT = "#D9331A"

private const val KIND_PATH = "path"
private const val KIND_LABEL = "label"
private const val LABEL_OFFSET = 1.95f
private const val KIND_REPLACED = "replaced"
private const val KIND_STOP = "stop"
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

private fun detourColor(isDarkBasemap: Boolean, palette: RouteColorPalette) = Expression.switchCase(
    Expression.eq(Expression.toNumber(Expression.get("dir")), Expression.literal(1)),
    orDimmed(palette.lineHex(1, isDarkBasemap)),
    orDimmed(palette.lineHex(0, isDarkBasemap)),
)

/**
 * The colour, faint where the other direction is chosen. In the colour and not in the opacity of the layer: that one follows the
 * animation, and when it was different for each detour the map built it again at every step and the line blinked at the end.
 */
private fun orDimmed(hex: String, alpha: Float = 1f): Expression {
    val c = AndroidColor.parseColor(hex)
    fun at(a: Float) = Expression.rgba(AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c), a)
    return Expression.switchCase(Expression.eq(Expression.get("dimmed"), Expression.literal(true)), at(0.18f * alpha), at(alpha))
}

/** The palette can change without loading the map again. */
internal fun applyDetourPalette(style: Style, isDarkBasemap: Boolean, palette: RouteColorPalette) {
    style.getLayer(MapLibreTransitIds.DETOUR_LINE_LAYER)?.setProperties(PropertyFactory.lineColor(detourColor(isDarkBasemap, palette)))
}

/** The map fades every change of opacity over 300 ms by itself: the detour lagged behind the line, and paled when the tracing ended. */
private val AT_ONCE = TransitionOptions(0, 0)

/** Between the route and the stops, on the same track as the route ([routeOffset]). */
internal fun installDetourLines(style: Style, isDarkBasemap: Boolean, routeOffset: Expression, palette: RouteColorPalette) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_REPLACED_LAYER) != null) return
    fun line(id: String, kind: String, width: Expression, cap: String = Property.LINE_CAP_ROUND, source: String = MapLibreTransitIds.DETOUR_SOURCE) =
        LineLayer(id, source).withFilter(isKind(kind)).withProperties(
            PropertyFactory.lineWidth(width),
            PropertyFactory.lineOffset(routeOffset),
            PropertyFactory.lineCap(cap),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(1f),
        ).apply { lineOpacityTransition = AT_ONCE }
    // The stretch left out is only a trace of where the line goes the other days. Wide and grey it was taken for a street (02/01/2027)
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_REPLACED_LAYER, KIND_REPLACED, widthByZoom(1.4f, 2.0f, 2.8f), Property.LINE_CAP_BUTT, MapLibreTransitIds.DETOUR_LEFT_OUT_SOURCE)
            .withProperties(
                PropertyFactory.lineColor(orDimmed(if (isDarkBasemap) "#A3AEC2" else "#6B7588")),
                PropertyFactory.lineDasharray(arrayOf(3.6f, 2.6f)),
                // One for both directions, so in the middle of the street
                PropertyFactory.lineOffset(0f),
            ),
    )
    // Casing and edge go under the route: the red thread comes out from below it, and no end of it is ever seen
    fun addBelowRoute(layer: LineLayer) = style.addLayerBelow(layer, MapLibreTransitIds.ROUTE_CORE_LAYER)
    addBelowRoute(
        line(MapLibreTransitIds.DETOUR_CASING_LAYER, KIND_PATH, widthByZoom(5.6f, 8.6f, 12.4f))
            .withProperties(PropertyFactory.lineColor(orDimmed(if (isDarkBasemap) "#070A11" else "#FFFFFF", alpha = 0.9f))),
    )
    addBelowRoute(
        line(MapLibreTransitIds.DETOUR_EDGE_LAYER, KIND_PATH, widthByZoom(4.4f, 6.7f, 9.4f))
            .withProperties(PropertyFactory.lineColor(orDimmed(if (isDarkBasemap) DETOUR_ON_DARK else DETOUR_ON_LIGHT))),
    )
    style.addBelowNames(
        line(MapLibreTransitIds.DETOUR_LINE_LAYER, KIND_PATH, widthByZoom(2.8f, 4.1f, 5.8f))
            .withProperties(PropertyFactory.lineColor(detourColor(isDarkBasemap, palette))),
    )
    // One for each detour: they leave the route at different moments, and a gradient is the same for its whole layer (installRouteTrace)
    for (slot in 0 until TRACED_DETOURS) {
        style.addBelowNames(
            line(traceLayerId(slot), KIND_PATH, widthByZoom(2.8f, 4.1f, 5.8f))
                .withFilter(Expression.all(isKind(KIND_PATH), Expression.eq(Expression.toNumber(Expression.get("slot")), Expression.literal(slot))))
                .withProperties(PropertyFactory.visibility(Property.NONE)),
        )
    }
}

/** A line rarely has more than one for each direction. Those beyond this come up at the end, with the edges. */
private const val TRACED_DETOURS = 4

private fun traceLayerId(slot: Int) = "tobus-detour-trace-$slot"

/** When and in what colour a detour is traced; its place in the list is its slot. */
internal class DetourTrace(val window: ClosedFloatingPointRange<Float>?, val colorHex: String)

/** The detours while the line traces itself up to [share]; null takes the tracing away. */
internal fun setDetourTrace(style: Style, share: Float?, traces: List<DetourTrace>) {
    for (slot in 0 until TRACED_DETOURS) {
        val layer = style.getLayer(traceLayerId(slot)) ?: continue
        val trace = traces.getOrNull(slot)
        val window = trace?.window
        if (share == null || window == null) {
            layer.setProperties(PropertyFactory.visibility(Property.NONE))
            continue
        }
        val done = (share - window.start) / (window.endInclusive - window.start).coerceAtLeast(0.001f)
        // There from the start, only unseen: switched on at the fork, the map took some frames to prepare it and it came up whole
        layer.setProperties(
            PropertyFactory.visibility(Property.VISIBLE),
            PropertyFactory.lineOpacity(if (done > 0f) 1f else 0f),
            PropertyFactory.lineGradient(traceGradient(done, trace.colorHex)),
        )
    }
}

/** Everything of the detours fades with the edges of the route. Before, a detour was already whole on a line still to be drawn. */
internal fun setDetourOpacity(style: Style, factor: Float) {
    for (id in listOf(
        MapLibreTransitIds.DETOUR_REPLACED_LAYER,
        MapLibreTransitIds.DETOUR_CASING_LAYER,
        MapLibreTransitIds.DETOUR_EDGE_LAYER,
        MapLibreTransitIds.DETOUR_LINE_LAYER,
    )) style.getLayer(id)?.setProperties(PropertyFactory.lineOpacity(factor.coerceIn(0f, 1f)))
    style.getLayer(MapLibreTransitIds.DETOUR_ARROWS_LAYER)?.setProperties(PropertyFactory.iconOpacity(buildRouteArrowsOpacityExpr(factor)))
    style.getLayer(MapLibreTransitIds.DETOUR_LABEL_LAYER)?.setProperties(PropertyFactory.textOpacity(factor))
    for (id in listOf(MapLibreTransitIds.DETOUR_TWIN_STOPS_LAYER, MapLibreTransitIds.DETOUR_STOPS_LAYER)) {
        style.getLayer(id)?.setProperties(PropertyFactory.iconOpacity(detourStopsOpacity(factor)))
    }
}

private fun detourStopsOpacity(factor: Float): Expression = Expression.interpolate(
    Expression.linear(),
    Expression.zoom(),
    Expression.stop(12.4, 0f),
    Expression.stop(13.0, factor.coerceIn(0f, 1f)),
)

/**
 * From here on the [twinStops] are seen too. A layer of their own: an opacity that depends on the stop is worked out only at whole
 * zooms, and in between two crosses half faded were a smudge.
 */
private const val TWINS_FROM_ZOOM = 13.8f

/**
 * The stops that from far away would lie on another one with the same sign, mostly the two sides of a street: until the map is close
 * enough one cross stands for both (02/01/2027). Two different signs are never made one: a tick under a cross would be lost.
 */
internal fun twinStops(signs: List<Pair<GeoPoint, String>>): Set<Int> {
    val kept = ArrayList<Int>()
    val twins = HashSet<Int>()
    signs.forEachIndexed { i, (place, icon) ->
        val east = kotlin.math.cos(Math.toRadians(place.lat))
        val isTwin = kept.any { k ->
            val (other, otherIcon) = signs[k]
            otherIcon == icon && 111_195.0 * kotlin.math.hypot(other.lat - place.lat, (other.lon - place.lon) * east) < TWIN_METERS
        }
        if (isTwin) twins += i else kept += i
    }
    return twins
}

private const val TWIN_METERS = 80.0

/** Above the stops of the line, below the vehicles. */
internal fun installDetourStops(style: Style, isDarkBasemap: Boolean) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_STOPS_LAYER) != null) return
    for ((id, bitmap) in detourIcons(isDarkBasemap)) style.addImage(id, bitmap, false)
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.DETOUR_ARROWS_LAYER, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(Expression.all(isKind(KIND_PATH), Expression.eq(Expression.get("dimmed"), Expression.literal(false))))
            .withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                // The arrows of the route, a little closer together: a detour is short and full of corners
                PropertyFactory.symbolSpacing(48f),
                PropertyFactory.iconImage(ICON_ROUTE_ARROW),
                PropertyFactory.iconSize(routeArrowSize()),
                PropertyFactory.iconOffset(
                    Expression.switchCase(
                        Expression.eq(Expression.toNumber(Expression.get("offsetSign")), Expression.literal(1)),
                        Expression.literal(arrayOf<Any>(0f, ROUTE_ARROW_OFFSET)),
                        Expression.literal(arrayOf<Any>(0f, 0f)),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconPadding(0f),
                PropertyFactory.iconOpacity(buildRouteArrowsOpacityExpr(1f)),
            ).apply { minZoom = ARROWS_FROM_ZOOM },
    )
    fun stops(id: String, areTwins: Boolean) =
        SymbolLayer(id, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(Expression.all(isKind(KIND_STOP), Expression.eq(Expression.get("twin"), Expression.literal(areTwins))))
            .withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconSize(widthByZoom(0.5f, 0.7f, 1.0f)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(detourStopsOpacity(1f)),
                // Only the sign, as for every other stop: the name is in the card that a tap opens
            )
    style.addLayer(stops(MapLibreTransitIds.DETOUR_TWIN_STOPS_LAYER, areTwins = true).apply { minZoom = TWINS_FROM_ZOOM })
    style.addLayer(stops(MapLibreTransitIds.DETOUR_STOPS_LAYER, areTwins = false))
    // Last, so it is placed first: from close the names of the stops took its place, and that it is an estimate must always be said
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
    routePatterns: List<RoutePattern> = emptyList(),
): FeatureCollection {
    // The direction in full colour first: where the two share a street, the trace that stays is the one not dimmed
    val leftOut = detours.indices.sortedBy { highlightedDirectionId != null && detours[it].directionId != highlightedDirectionId }.let { order ->
        DrawnDetours.leftOutOnce(order.map { detours[it] }, routePatterns).map { (place, road) -> order[place] to road }
    }
    val features = detours.flatMapIndexed { slot, detour ->
        val isOther = highlightedDirectionId != null && detour.directionId != highlightedDirectionId
        val isDimmed = dimAll || isOther
        val offsetSign = if (!bothDirections || (!dimAll && detour.directionId == highlightedDirectionId)) 0 else 1
        fun line(points: List<GeoPoint>, kind: String) =
            Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })).apply {
                addStringProperty("kind", kind)
                addNumberProperty("slot", slot)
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
            leftOut.filter { detours[it.first] === detour }.forEach { add(line(it.second, KIND_REPLACED)) }
            add(line(DrawnDetours.joinedToRoute(detour, routePatterns), KIND_PATH))
            if (!isDimmed) add(line(longestStraight(detour.path), KIND_LABEL))
            if (showStops && !isDimmed) {
                detour.skippedStops.forEach { add(stop(it, ICON_SKIPPED, "")) }
                detour.extraStops.forEach {
                    // The open stop already has its name from the map: written twice, one over the other
                    val name = if (it.stop.stopId == selectedStopId) "" else shortTurinPlaceName(it.stop.name)
                    add(if (it.isDeclaredByGtt) stop(it, ICON_SERVED, name) else stop(it, ICON_MAYBE, name))
                }
            }
        }
    }
    val stops = features.filter { it.getStringProperty("kind") == KIND_STOP }
    val twins = twinStops(stops.map { (it.geometry() as Point).let { p -> GeoPoint(p.latitude(), p.longitude()) } to it.getStringProperty("icon") })
    stops.forEachIndexed { i, feature -> feature.addBooleanProperty("twin", i in twins) }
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
    routePatterns: List<RoutePattern>,
    isMapAlive: () -> Boolean,
) {
    LaunchedEffect(activeStyle, styleReadyTick, detours, bothDirections, highlightedDirectionId, dimAll, showStops, colorByDirection, selectedStopId, routePatterns) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        runCatching {
            val all = buildDetourFeatureCollection(detours, bothDirections, highlightedDirectionId, dimAll, showStops, colorByDirection, selectedStopId, routePatterns)
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DETOUR_SOURCE)?.setGeoJson(all)
            val leftOut = all.features().orEmpty().filter { it.getStringProperty("kind") == KIND_REPLACED }
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DETOUR_LEFT_OUT_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(leftOut))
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
