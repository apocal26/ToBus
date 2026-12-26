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
 * Red with white stripes, like the barrier of the detour notices. No line palette has it, and the stripes tell it apart also for who
 * does not see the red.
 */
internal const val DETOUR_ON_DARK = "#FF5A3C"
internal const val DETOUR_ON_LIGHT = "#D9331A"

private const val KIND_PATH = "path"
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

/** Between the route and the stops. [offset] is the one of the route, so that a detour stays on the side of its direction. */
internal fun installDetourLines(style: Style, isDarkBasemap: Boolean, offset: Expression) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_REPLACED_LAYER) != null) return
    val dimmed = Expression.switchCase(
        Expression.eq(Expression.get("dimmed"), Expression.literal(true)),
        Expression.literal(0.18f),
        Expression.literal(1f),
    )
    fun line(id: String, kind: String, color: String, width: Expression, cap: String = Property.LINE_CAP_ROUND) =
        LineLayer(id, MapLibreTransitIds.DETOUR_SOURCE).withFilter(isKind(kind)).withProperties(
            PropertyFactory.lineColor(color),
            PropertyFactory.lineWidth(width),
            PropertyFactory.lineOffset(offset),
            PropertyFactory.lineCap(cap),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(dimmed),
        )
    // The stretch left out keeps its place but loses its colour
    style.addLayer(
        line(
            MapLibreTransitIds.DETOUR_REPLACED_LAYER, KIND_REPLACED,
            if (isDarkBasemap) "#475063" else "#B4BCC8", widthByZoom(3.0f, 4.3f, 6.0f), Property.LINE_CAP_BUTT,
        ),
    )
    style.addLayer(
        line(
            MapLibreTransitIds.DETOUR_CASING_LAYER, KIND_PATH,
            if (isDarkBasemap) "rgba(7, 10, 17, 0.90)" else "rgba(255, 255, 255, 0.95)", widthByZoom(5.6f, 7.8f, 11.4f),
        ),
    )
    style.addLayer(
        line(
            MapLibreTransitIds.DETOUR_LINE_LAYER, KIND_PATH,
            if (isDarkBasemap) DETOUR_ON_DARK else DETOUR_ON_LIGHT, widthByZoom(3.2f, 4.8f, 6.8f),
        ),
    )
    style.addLayer(
        line(MapLibreTransitIds.DETOUR_STRIPES_LAYER, KIND_PATH, "#FFFFFF", widthByZoom(1.5f, 2.3f, 3.3f), Property.LINE_CAP_BUTT)
            .withProperties(PropertyFactory.lineDasharray(arrayOf(2.2f, 2.6f))),
    )
}

/** Above the stops of the line, below the vehicles. */
internal fun installDetourStops(style: Style, isDarkBasemap: Boolean) {
    if (style.getLayer(MapLibreTransitIds.DETOUR_STOPS_LAYER) != null) return
    for ((id, bitmap) in detourStopIcons(isDarkBasemap)) style.addImage(id, bitmap, false)
    style.addLayer(
        SymbolLayer(MapLibreTransitIds.DETOUR_LABEL_LAYER, MapLibreTransitIds.DETOUR_SOURCE)
            .withFilter(isKind(KIND_PATH))
            .withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textOffset(arrayOf(0f, -1.15f)),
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
                PropertyFactory.iconSize(widthByZoom(0.55f, 0.8f, 1.15f)),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(
                    Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11.6, 0f), Expression.stop(12.4, 1f)),
                ),
                // Names only from close, and only of the stops the line gains: "?" where nobody has confirmed them
                PropertyFactory.textField(
                    Expression.step(Expression.zoom(), Expression.literal(""), Expression.stop(14.5, Expression.get("label"))),
                ),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(11f),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT),
                PropertyFactory.textOffset(arrayOf(1.0f, 0f)),
                PropertyFactory.textOptional(true),
                PropertyFactory.textColor(if (isDarkBasemap) "#FFB4A3" else "#A8240F"),
                PropertyFactory.textHaloColor(if (isDarkBasemap) "rgba(8, 11, 16, 0.92)" else "rgba(255, 255, 255, 0.95)"),
                PropertyFactory.textHaloWidth(1.6f),
            ),
    )
}

internal fun buildDetourFeatureCollection(
    detours: List<DrawnDetour>,
    bothDirections: Boolean,
    highlightedDirectionId: Int?,
    dimAll: Boolean,
    showStops: Boolean,
): FeatureCollection {
    val features = detours.flatMap { detour ->
        val isOther = highlightedDirectionId != null && detour.directionId != highlightedDirectionId
        val isDimmed = dimAll || isOther
        val offsetSign = if (!bothDirections || (!dimAll && detour.directionId == highlightedDirectionId)) 0 else 1
        fun line(points: List<GeoPoint>, kind: String) =
            Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lon, it.lat) })).apply {
                addStringProperty("kind", kind)
                addNumberProperty("offsetSign", offsetSign)
                addBooleanProperty("dimmed", isDimmed)
                if (kind == KIND_PATH) addStringProperty("label", if (isDimmed) "" else tr("deviazione · percorso stimato", "detour · estimated route"))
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
            if (showStops && !isDimmed) {
                detour.skippedStops.forEach { add(stop(it, ICON_SKIPPED, "")) }
                detour.extraStops.forEach {
                    val name = shortTurinPlaceName(it.stop.name)
                    add(if (it.isDeclaredByGtt) stop(it, ICON_SERVED, name) else stop(it, ICON_MAYBE, "$name ?"))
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
    isMapAlive: () -> Boolean,
) {
    LaunchedEffect(activeStyle, styleReadyTick, detours, bothDirections, highlightedDirectionId, dimAll, showStops) {
        val style = activeStyle ?: return@LaunchedEffect
        if (!isMapAlive() || !style.isFullyLoaded) return@LaunchedEffect
        runCatching {
            style.getSourceAs<GeoJsonSource>(MapLibreTransitIds.DETOUR_SOURCE)
                ?.setGeoJson(buildDetourFeatureCollection(detours, bothDirections, highlightedDirectionId, dimAll, showStops))
        }
    }
}

/** Left out: grey with a cross. Served for now: full. Perhaps served: hollow with dashes. Three shapes, not only three colours. */
private fun detourStopIcons(isDarkBasemap: Boolean): Map<String, Bitmap> {
    val red = AndroidColor.parseColor(if (isDarkBasemap) DETOUR_ON_DARK else DETOUR_ON_LIGHT)
    val ground = if (isDarkBasemap) AndroidColor.parseColor("#0E131B") else AndroidColor.WHITE
    val grey = AndroidColor.parseColor(if (isDarkBasemap) "#9AA4B5" else "#6B7484")
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    fun icon(draw: (Canvas, Paint, Float) -> Unit): Bitmap {
        val size = (18f * density).roundToInt().coerceAtLeast(18)
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            it.density = (density * 160f).roundToInt()
            draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG), size / 2f)
        }
    }
    fun Canvas.disc(paint: Paint, c: Float, radius: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        drawCircle(c, c, radius, paint)
    }
    fun Paint.stroke(color: Int, width: Float) {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = width
        this.color = color
    }
    return mapOf(
        ICON_SKIPPED to icon { canvas, paint, c ->
            canvas.disc(paint, c, c * 0.92f, ground)
            paint.stroke(grey, c * 0.2f)
            canvas.drawCircle(c, c, c * 0.76f, paint)
            val arm = c * 0.3f
            canvas.drawLine(c - arm, c - arm, c + arm, c + arm, paint)
            canvas.drawLine(c - arm, c + arm, c + arm, c - arm, paint)
        },
        ICON_SERVED to icon { canvas, paint, c ->
            canvas.disc(paint, c, c * 0.92f, AndroidColor.WHITE)
            canvas.disc(paint, c, c * 0.72f, red)
            canvas.disc(paint, c, c * 0.26f, AndroidColor.WHITE)
        },
        ICON_MAYBE to icon { canvas, paint, c ->
            canvas.disc(paint, c, c * 0.92f, ground)
            paint.stroke(red, c * 0.24f)
            paint.strokeCap = Paint.Cap.BUTT
            val arc = (2.0 * Math.PI * c * 0.72f / 12.0).toFloat()
            paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(arc, arc), 0f)
            canvas.drawCircle(c, c, c * 0.72f, paint)
        },
    )
}
