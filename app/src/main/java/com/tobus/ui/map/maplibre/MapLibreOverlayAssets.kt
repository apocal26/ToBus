package com.tobus.ui.map.maplibre

import android.content.res.Resources
import android.graphics.Bitmap
import com.tobus.data.model.fleet.GttDepot
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.RouteColorPalette
import com.tobus.ui.linepicker.icon
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

private const val STATION_NAMES_FROM_ZOOM = 13.0f

/**
 * A metro station is on the map twice: OpenStreetMap puts its sign at one place, GTT its stop a little further on. With the metro
 * line drawn only the stop stays, with the name the sign was giving; on every other line the sign says where the metro is.
 */
internal fun showStopsOnStyle(style: Style, isVisible: Boolean, isMetroDrawn: Boolean) {
    val stops = PropertyFactory.visibility(if (isVisible) Property.VISIBLE else Property.NONE)
    for (id in STOP_LAYERS) style.getLayer(id)?.setProperties(stops)
    style.getLayer(MapLibreTransitIds.METRO_STATIONS_LAYER)
        ?.setProperties(PropertyFactory.visibility(if (isMetroDrawn) Property.NONE else Property.VISIBLE))
}

private val STOP_LAYERS = listOf(
    MapLibreTransitIds.STOPS_HALO_LAYER,
    MapLibreTransitIds.STOPS_DOT_LAYER,
    MapLibreTransitIds.STOPS_FAV_STAR_LAYER,
    MapLibreTransitIds.STOPS_SELECTED_LABEL_LAYER,
    MapLibreTransitIds.STOPS_STATION_NAMES_LAYER,
)

internal object MapLibreTransitIds {
    const val CURATED_LANDMARKS_SOURCE = "tobus-curated-landmarks-source"
    const val CURATED_LANDMARKS_PRIMARY_LAYER = "tobus-curated-landmarks-primary"
    const val CURATED_LANDMARKS_NEAR_LAYER = "tobus-curated-landmarks-near"
    const val CURATED_LANDMARKS_SECONDARY_LAYER = "tobus-curated-landmarks-secondary"
    const val MAJOR_LANDMARKS_LAYER = "tobus-major-landmarks"
    const val METRO_STATIONS_LAYER = "tobus-metro-stations"
    const val MINOR_LANDMARKS_LAYER = "tobus-minor-landmarks"

    const val ROUTE_SOURCE = "tobus-routes-source"
    const val ROUTE_CASING_LAYER = "tobus-route-casing"
    const val ROUTE_GLOW_LAYER = "tobus-route-glow"
    const val ROUTE_CORE_LAYER = "tobus-route-core"
    const val ROUTE_ARROWS_LAYER = "tobus-route-arrows"
    const val ROUTE_LIGHT_LAYER = "tobus-route-light"

    const val DETOUR_SOURCE = "tobus-detour-source"
    /** Apart, without the measures of the lines: with those the map stretches the dashes with the length of the line. */
    const val DETOUR_LEFT_OUT_SOURCE = "tobus-detour-left-out-source"
    const val DETOUR_REPLACED_LAYER = "tobus-detour-replaced"
    const val DETOUR_CASING_LAYER = "tobus-detour-casing"
    const val DETOUR_LINE_LAYER = "tobus-detour-line"
    const val DETOUR_EDGE_LAYER = "tobus-detour-edge"
    const val DETOUR_ARROWS_LAYER = "tobus-detour-arrows"
    const val DETOUR_LABEL_LAYER = "tobus-detour-label"
    const val DETOUR_STOPS_LAYER = "tobus-detour-stops"
    const val DETOUR_TWIN_STOPS_LAYER = "tobus-detour-twin-stops"

    const val EXTERNAL_ROUTE_SOURCE = "tobus-external-route-source"
    const val EXTERNAL_ROUTE_CASING_LAYER = "tobus-external-route-casing"
    const val EXTERNAL_ROUTE_GLOW_LAYER = "tobus-external-route-glow"
    const val EXTERNAL_ROUTE_CORE_LAYER = "tobus-external-route-core"

    const val STOPS_SOURCE = "tobus-stops-source"
    const val STOPS_HALO_LAYER = "tobus-stops-halo"
    const val STOPS_DOT_LAYER = "tobus-stops-dot"
    const val STOPS_FAV_STAR_LAYER = "tobus-stops-fav-star"
    const val STOPS_SELECTED_LABEL_LAYER = "tobus-stops-selected-label"
    const val STOPS_STATION_NAMES_LAYER = "tobus-stops-station-names"
    const val STOPS_MIN_ML_ZOOM = 10.8f

    const val USER_SOURCE = "tobus-user-source"
    const val USER_PULSE_LAYER = "tobus-user-pulse"
    const val USER_HEADING_LAYER = "tobus-user-heading"
    const val USER_DOT_LAYER = "tobus-user-dot"

    const val TAP_RIPPLE_SOURCE = "tobus-tap-ripple-source"
    const val TAP_RIPPLE_LAYER = "tobus-tap-ripple"

    const val BUSES_SOURCE = "tobus-buses-source"
    const val BUSES_SELECTED_HALO_LAYER = "tobus-buses-selected-halo"
    const val BUSES_ICON_LAYER = "tobus-buses-icon"
    const val BUSES_CROWDED_BADGE_LAYER = "tobus-buses-crowded-badge"
    const val BUSES_LABEL_LAYER = "tobus-buses-label"

    const val EXTERNAL_BUS_SOURCE = "tobus-external-bus-source"
    const val EXTERNAL_BUS_HALO_LAYER = "tobus-external-bus-halo"
    const val EXTERNAL_BUS_CORE_LAYER = "tobus-external-bus-core"
    const val EXTERNAL_BUS_ICON_LAYER = "tobus-external-bus-icon"
    const val EXTERNAL_BUS_CROWDED_BADGE_LAYER = "tobus-external-bus-crowded-badge"
    const val EXTERNAL_BUS_LABEL_LAYER = "tobus-external-bus-label"

    const val ICON_ROUTE_CHEVRON = "tobus-route-chevron"
    const val ICON_FAV_STOP_STAR = "tobus-fav-stop-star"
    const val ICON_CROWDED_BADGE = "tobus-bus-crowded-badge"

    const val ICON_GOLD = "tobus-bus-gold"
    const val ICON_GOLD_SEL = "tobus-bus-gold-sel"
    const val ICON_GOLD_NODIR = "tobus-bus-gold-nodir"
    const val ICON_GOLD_NODIR_SEL = "tobus-bus-gold-nodir-sel"
    const val ICON_TERMINUS_GOLD = "tobus-bus-terminus-gold"
    const val ICON_TERMINUS_GOLD_SEL = "tobus-bus-terminus-gold-sel"

    const val ICON_CYAN = "tobus-bus-cyan"
    const val ICON_CYAN_SEL = "tobus-bus-cyan-sel"
    const val ICON_CYAN_NODIR = "tobus-bus-cyan-nodir"
    const val ICON_CYAN_NODIR_SEL = "tobus-bus-cyan-nodir-sel"
    const val ICON_TERMINUS_CYAN = "tobus-bus-terminus-cyan"
    const val ICON_TERMINUS_CYAN_SEL = "tobus-bus-terminus-cyan-sel"

    const val ICON_EXT_ARROW = "tobus-bus-ext-arrow"
    const val ICON_EXT_NODIR = "tobus-bus-ext-nodir"

    const val ICON_DEPOT = "tobus-bus-depot"
    const val ICON_DEPOT_SEL = "tobus-bus-depot-sel"

    const val ICON_OFF_ROUTE = "tobus-bus-off-route"
    const val ICON_OFF_ROUTE_SEL = "tobus-bus-off-route-sel"

    const val ICON_STALE = "tobus-bus-stale"
    const val ICON_STALE_SEL = "tobus-bus-stale-sel"

    const val DEPOTS_SOURCE = "tobus-gtt-depots-source"
    const val DEPOTS_LABELS_SOURCE = "tobus-gtt-depots-labels-source"
    const val DEPOTS_FILL_LAYER = "tobus-gtt-depots-fill"
    const val DEPOTS_PATTERN_LAYER = "tobus-gtt-depots-pattern"
    const val DEPOTS_BORDER_LAYER = "tobus-gtt-depots-border"
    const val DEPOTS_LABEL_LAYER = "tobus-gtt-depots-label"
    const val ICON_DEPOT_PATTERN = "tobus-depot-hatch-pattern"

    const val LM_RAIL = "tobus-lm-rail"
    const val LM_METRO = "tobus-lm-metro"
    const val LM_CULTURE = "tobus-lm-culture"
    const val LM_UNIVERSITY = "tobus-lm-university"
    const val LM_HOSPITAL = "tobus-lm-hospital"
    const val LM_STADIUM = "tobus-lm-stadium"
    const val LM_DEFAULT = "tobus-lm-default"

    const val LM_MOLE = "tobus-lm-mole"
}

/**
 * Installs subtle, architectural GTT Bus Depot geofence overlays beneath street labels, landmarks,
 * transit routes, stops, and vehicle markers so users immediately understand when a bus is inside a depot.
 */
internal fun installGttDepotsLayer(
    style: Style,
    isDarkBasemap: Boolean,
    density: Float,
    depots: List<GttDepot> = GttFleetAnalyzer.TURIN_DEPOTS,
) {
    if (style.getSource(MapLibreTransitIds.DEPOTS_SOURCE) == null) {
        style.addSource(
            GeoJsonSource(
                MapLibreTransitIds.DEPOTS_SOURCE,
                buildGttDepotsPolygonCollection(depots),
            ),
        )
    }
    if (style.getSource(MapLibreTransitIds.DEPOTS_LABELS_SOURCE) == null) {
        style.addSource(
            GeoJsonSource(
                MapLibreTransitIds.DEPOTS_LABELS_SOURCE,
                buildGttDepotsLabelCollection(depots),
            ),
        )
    }

    val patternBmp = createDepotHatchPatternBitmap(isDarkBasemap = isDarkBasemap, density = density)
    style.addImage(MapLibreTransitIds.ICON_DEPOT_PATTERN, patternBmp)

    val streetLabelAnchorId = "label-streets-major".takeIf { style.getLayer(it) != null }

    if (style.getLayer(MapLibreTransitIds.DEPOTS_FILL_LAYER) == null) {
        val fillLayer = FillLayer(MapLibreTransitIds.DEPOTS_FILL_LAYER, MapLibreTransitIds.DEPOTS_SOURCE).withProperties(
            PropertyFactory.fillColor(if (isDarkBasemap) "#93A4BF" else "#64748B"),
            PropertyFactory.fillOpacity(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(9.8, 0.11f),
                    Expression.stop(11.8, if (isDarkBasemap) 0.16f else 0.15f),
                    Expression.stop(15.5, if (isDarkBasemap) 0.21f else 0.19f),
                ),
            ),
            PropertyFactory.fillAntialias(true),
        )
        if (streetLabelAnchorId != null) style.addLayerBelow(fillLayer, streetLabelAnchorId) else style.addLayer(fillLayer)
    }

    if (style.getLayer(MapLibreTransitIds.DEPOTS_PATTERN_LAYER) == null) {
        val patternLayer = FillLayer(MapLibreTransitIds.DEPOTS_PATTERN_LAYER, MapLibreTransitIds.DEPOTS_SOURCE).withProperties(
            PropertyFactory.fillPattern(MapLibreTransitIds.ICON_DEPOT_PATTERN),
            PropertyFactory.fillOpacity(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(10.0, 0.28f),
                    Expression.stop(11.8, 0.78f),
                    Expression.stop(15.0, 0.92f),
                ),
            ),
        )
        if (streetLabelAnchorId != null) style.addLayerBelow(patternLayer, streetLabelAnchorId) else style.addLayer(patternLayer)
    }

    if (style.getLayer(MapLibreTransitIds.DEPOTS_BORDER_LAYER) == null) {
        val borderLayer = LineLayer(MapLibreTransitIds.DEPOTS_BORDER_LAYER, MapLibreTransitIds.DEPOTS_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkBasemap) "#93A4BF" else "#64748B"),
            PropertyFactory.lineOpacity(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(9.8, 0.36f),
                    Expression.stop(12.0, if (isDarkBasemap) 0.56f else 0.60f),
                    Expression.stop(15.5, if (isDarkBasemap) 0.70f else 0.74f),
                ),
            ),
            PropertyFactory.lineWidth(
                Expression.interpolate(
                    Expression.linear(),
                    Expression.zoom(),
                    Expression.stop(10.0, 1.1f),
                    Expression.stop(13.5, 1.45f),
                    Expression.stop(16.5, 1.85f),
                ),
            ),
            PropertyFactory.lineDasharray(arrayOf(4.0f, 3.0f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        )
        if (streetLabelAnchorId != null) style.addLayerBelow(borderLayer, streetLabelAnchorId) else style.addLayer(borderLayer)
    }

    if (style.getLayer(MapLibreTransitIds.DEPOTS_LABEL_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.DEPOTS_LABEL_LAYER, MapLibreTransitIds.DEPOTS_LABELS_SOURCE).apply {
                minZoom = 12.8f
                setProperties(
                    PropertyFactory.textField(Expression.get("name")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(11.0, 9.4f),
                            Expression.stop(14.0, 10.8f),
                            Expression.stop(16.5, 11.8f),
                        ),
                    ),
                    PropertyFactory.textLetterSpacing(0.04f),
                    PropertyFactory.textColor(
                        // Not gold: it is the colour of the route
                        if (isDarkBasemap) "rgba(198, 209, 225, 0.80)" else "rgba(60, 73, 92, 0.88)",
                    ),
                    PropertyFactory.textHaloColor(
                        if (isDarkBasemap) "rgba(10, 14, 22, 0.92)" else "rgba(248, 250, 253, 0.95)",
                    ),
                    PropertyFactory.textHaloWidth(1.5f),
                    PropertyFactory.textMaxWidth(9.5f),
                    PropertyFactory.textAllowOverlap(false),
                    PropertyFactory.textIgnorePlacement(false),
                    PropertyFactory.textOptional(true),
                )
            },
        )
    }
}

internal fun setGttDepotsVisibility(style: Style, visible: Boolean) {
    val vis = if (visible) Property.VISIBLE else Property.NONE
    style.getLayer(MapLibreTransitIds.DEPOTS_FILL_LAYER)?.setProperties(PropertyFactory.visibility(vis))
    style.getLayer(MapLibreTransitIds.DEPOTS_PATTERN_LAYER)?.setProperties(PropertyFactory.visibility(vis))
    style.getLayer(MapLibreTransitIds.DEPOTS_BORDER_LAYER)?.setProperties(PropertyFactory.visibility(vis))
    style.getLayer(MapLibreTransitIds.DEPOTS_LABEL_LAYER)?.setProperties(PropertyFactory.visibility(vis))
}

internal fun applyTransitPaletteToStyle(
    style: Style,
    density: Float,
    palette: RouteColorPalette,
    isDarkBasemap: Boolean = true,
    preRenderedSprites: Map<String, Bitmap>? = null,
) {
    registerTransitSprites(style, density, palette = palette, isDarkBasemap = isDarkBasemap, preRendered = preRenderedSprites)
    val routeColorExpr = Expression.match(
        Expression.get("dir"),
        Expression.literal(palette.lineHex(0, isDarkBasemap)),
        Expression.stop(1, Expression.literal(palette.lineHex(1, isDarkBasemap))),
    )
    val routeGlowExpr = Expression.match(
        Expression.get("dir"),
        Expression.literal(palette.primaryGlowRgba),
        Expression.stop(1, Expression.literal(palette.secondaryGlowRgba)),
    )
    val isStopSelected = Expression.eq(Expression.get("isSelected"), Expression.literal(true))
    val isStopFav = Expression.eq(Expression.get("isFav"), Expression.literal(true))
    style.getLayer(MapLibreTransitIds.ROUTE_CORE_LAYER)?.setProperties(PropertyFactory.lineColor(routeColorExpr))
    style.getLayer(MapLibreTransitIds.ROUTE_GLOW_LAYER)?.setProperties(PropertyFactory.lineColor(routeGlowExpr))
    applyDetourPalette(style, isDarkBasemap, palette)
    style.getLayer(MapLibreTransitIds.BUSES_SELECTED_HALO_LAYER)?.setProperties(
        PropertyFactory.circleColor(palette.primaryHex),
        PropertyFactory.circleStrokeColor(if (isDarkBasemap) "#FFFFFF" else "#0F172A"),
        PropertyFactory.circleStrokeOpacity(if (isDarkBasemap) 0.62f else 0.55f),
    )
    style.getLayer(MapLibreTransitIds.STOPS_HALO_LAYER)?.setProperties(
        PropertyFactory.circleColor(
            Expression.switchCase(
                isStopFav,
                Expression.literal("#EC4899"),
                Expression.literal(palette.primaryHex),
            ),
        ),
    )
    style.getLayer(MapLibreTransitIds.STOPS_DOT_LAYER)?.setProperties(
        PropertyFactory.circleStrokeColor(
            Expression.switchCase(
                Expression.all(isStopSelected, isStopFav),
                Expression.literal("#FFFFFF"),
                isStopFav,
                Expression.literal("#FFFFFF"),
                isStopSelected,
                Expression.literal(palette.primaryHex),
                routeColorExpr,
            ),
        ),
    )
}

internal fun installTransitLayers(
    style: Style,
    isDarkBasemap: Boolean,
    palette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
) {
    if (style.getSource(MapLibreTransitIds.ROUTE_SOURCE) == null) {
        // The metrics let the line trace itself (see installRouteTrace)
        style.addSource(GeoJsonSource(MapLibreTransitIds.ROUTE_SOURCE, GeoJsonOptions().withLineMetrics(true)))
    }
    if (style.getSource(MapLibreTransitIds.DETOUR_LEFT_OUT_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.DETOUR_LEFT_OUT_SOURCE))
    }
    if (style.getSource(MapLibreTransitIds.DETOUR_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.DETOUR_SOURCE, GeoJsonOptions().withLineMetrics(true)))
    }
    if (style.getSource(MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE))
    }
    if (style.getSource(MapLibreTransitIds.STOPS_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.STOPS_SOURCE))
    }
    if (style.getSource(MapLibreTransitIds.USER_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.USER_SOURCE))
    }
    if (style.getSource(MapLibreTransitIds.BUSES_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.BUSES_SOURCE))
    }
    if (style.getSource(MapLibreTransitIds.EXTERNAL_BUS_SOURCE) == null) {
        style.addSource(GeoJsonSource(MapLibreTransitIds.EXTERNAL_BUS_SOURCE))
    }

    val routeColorExpr = Expression.match(
        Expression.get("dir"),
        Expression.literal(palette.lineHex(0, isDarkBasemap)),
        Expression.stop(1, Expression.literal(palette.lineHex(1, isDarkBasemap))),
    )
    val routeGlowExpr = Expression.match(
        Expression.get("dir"),
        Expression.literal(palette.primaryGlowRgba),
        Expression.stop(1, Expression.literal(palette.secondaryGlowRgba)),
    )
    // Half the width of the coloured line plus a hair, at the same zooms: the two directions touch without overlapping
    val offsetSign = Expression.toNumber(Expression.get("offsetSign"))
    val routeOffsetExpr = Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(10.0, Expression.product(offsetSign, Expression.literal(1.7f))),
        Expression.stop(13.5, Expression.product(offsetSign, Expression.literal(2.4f))),
        Expression.stop(17.0, Expression.product(offsetSign, Expression.literal(3.3f))),
    )

    val isRouteDimmed = Expression.eq(Expression.get("dimmed"), Expression.literal(true))
    val isRouteHighlighted = Expression.eq(Expression.get("highlighted"), Expression.literal(true))
    val mainRouteOpacityExpr = Expression.switchCase(
        isRouteDimmed,
        Expression.literal(0.18f),
        Expression.literal(1.0f),
    )
    val mainRouteGlowOpacityExpr = Expression.switchCase(
        isRouteDimmed,
        Expression.literal(0.06f),
        isRouteHighlighted,
        Expression.literal(1.0f),
        Expression.literal(0.75f),
    )

    if (style.getLayer(MapLibreTransitIds.ROUTE_CASING_LAYER) == null) {
        style.addBelowNames(
            LineLayer(MapLibreTransitIds.ROUTE_CASING_LAYER, MapLibreTransitIds.ROUTE_SOURCE).withFilter(isSeenRoute()).withProperties(
                PropertyFactory.lineColor(
                    if (isDarkBasemap) "rgba(7, 10, 17, 0.90)" else "rgba(255, 255, 255, 0.92)",
                ),
                PropertyFactory.lineOpacity(mainRouteOpacityExpr),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineOffset(routeOffsetExpr),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 5.2f),
                        Expression.stop(13.5, 7.2f),
                        Expression.stop(17.0, 10.6f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.ROUTE_GLOW_LAYER) == null) {
        style.addBelowNames(
            LineLayer(MapLibreTransitIds.ROUTE_GLOW_LAYER, MapLibreTransitIds.ROUTE_SOURCE).withFilter(isSeenRoute()).withProperties(
                PropertyFactory.lineColor(routeGlowExpr),
                PropertyFactory.lineOpacity(mainRouteGlowOpacityExpr),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineOffset(routeOffsetExpr),
                PropertyFactory.lineBlur(3.2f),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 7.4f),
                        Expression.stop(13.5, 10.8f),
                        Expression.stop(17.0, 15.2f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.ROUTE_CORE_LAYER) == null) {
        style.addBelowNames(
            LineLayer(MapLibreTransitIds.ROUTE_CORE_LAYER, MapLibreTransitIds.ROUTE_SOURCE).withFilter(isSeenRoute()).withProperties(
                PropertyFactory.lineColor(routeColorExpr),
                PropertyFactory.lineOpacity(mainRouteOpacityExpr),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineOffset(routeOffsetExpr),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 2.8f),
                        Expression.stop(13.5, 4.1f),
                        Expression.stop(17.0, 5.8f),
                    ),
                ),
            ),
        )
    }

    installRouteTrace(
        style = style,
        routeOffset = routeOffsetExpr,
        width = Expression.interpolate(
            Expression.linear(),
            Expression.zoom(),
            Expression.stop(10.0, 2.8f),
            Expression.stop(13.5, 4.1f),
            Expression.stop(17.0, 5.8f),
        ),
    )
    // The detours come after, because they must cover all this
    installRouteLight(style, routeOffsetExpr)
    installRouteArrows(style, isDarkBasemap)
    thinStreetHalos(style)
    installDetourLines(style, isDarkBasemap, routeOffsetExpr, palette)

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CASING_LAYER) == null) {
        style.addBelowNames(
            LineLayer(
                MapLibreTransitIds.EXTERNAL_ROUTE_CASING_LAYER,
                MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE,
            ).withProperties(
                PropertyFactory.lineColor(
                    if (isDarkBasemap) "rgba(5, 8, 14, 0.94)" else "rgba(255, 255, 255, 0.94)",
                ),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 5.6f),
                        Expression.stop(13.5, 8.2f),
                        Expression.stop(17.0, 11.8f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_GLOW_LAYER) == null) {
        style.addBelowNames(
            LineLayer(
                MapLibreTransitIds.EXTERNAL_ROUTE_GLOW_LAYER,
                MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE,
            ).withProperties(
                PropertyFactory.lineColor("rgba(16, 185, 129, 0.34)"),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineBlur(4.5f),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 8.0f),
                        Expression.stop(13.5, 12.2f),
                        Expression.stop(17.0, 17.0f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_ROUTE_CORE_LAYER) == null) {
        style.addBelowNames(
            LineLayer(
                MapLibreTransitIds.EXTERNAL_ROUTE_CORE_LAYER,
                MapLibreTransitIds.EXTERNAL_ROUTE_SOURCE,
            ).withProperties(
                PropertyFactory.lineColor("#10B981"),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 3.0f),
                        Expression.stop(13.5, 4.4f),
                        Expression.stop(17.0, 6.2f),
                    ),
                ),
            ),
        )
    }

    val isStopSelected = Expression.eq(Expression.get("isSelected"), Expression.literal(true))
    val isStopFav = Expression.eq(Expression.get("isFav"), Expression.literal(true))
    val isStopTerminus = Expression.eq(Expression.get("isTerminus"), Expression.literal(true))
    val isStopDimmed = Expression.eq(Expression.get("dimmed"), Expression.literal(true))
    // The whole line on the screen (zoom about 12): the stops were a row of rings a few pixels apart that broke the line
    // and hid its colour. They come in when there is room for them; termini, favourites and the chosen stop are always there.
    // MapLibre works out these values only at whole zooms and blends in between: size and edge start from zero at 12 too, or
    // at 12.2 a faint row of dots is already there
    val stopDotOpacityExpr = Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(
            9.8,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 0.90f,
                terminusDimmedOpacity = 0.22f,
                normalOpacity = 0.0f,
                normalDimmedOpacity = 0.0f,
            ),
        ),
        Expression.stop(
            10.5,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 0.90f,
                terminusDimmedOpacity = 0.22f,
                normalOpacity = 0.0f,
                normalDimmedOpacity = 0.0f,
            ),
        ),
        Expression.stop(
            11.6,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 0.97f,
                terminusDimmedOpacity = 0.24f,
                normalOpacity = 0.0f,
                normalDimmedOpacity = 0.0f,
            ),
        ),
        Expression.stop(
            12.0,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 1.0f,
                terminusDimmedOpacity = 0.24f,
                normalOpacity = 0.0f,
                normalDimmedOpacity = 0.0f,
            ),
        ),
        Expression.stop(
            12.8,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 1.0f,
                terminusDimmedOpacity = 0.24f,
                normalOpacity = 0.80f,
                normalDimmedOpacity = 0.22f,
            ),
        ),
        Expression.stop(
            13.8,
            stopDotOpacityAtZoom(
                isStopSelected = isStopSelected,
                isStopFav = isStopFav,
                isStopTerminus = isStopTerminus,
                isStopDimmed = isStopDimmed,
                terminusOpacity = 1.0f,
                terminusDimmedOpacity = 0.24f,
                normalOpacity = 1.0f,
                normalDimmedOpacity = 0.24f,
            ),
        ),
    )
    val stopStrokeColor = Expression.match(
        Expression.get("dir"),
        Expression.literal(palette.lineHex(0, isDarkBasemap)),
        Expression.stop(1, Expression.literal(palette.lineHex(1, isDarkBasemap))),
    )

    if (style.getLayer(MapLibreTransitIds.STOPS_HALO_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.STOPS_HALO_LAYER, MapLibreTransitIds.STOPS_SOURCE).withProperties(
                PropertyFactory.circleColor(
                    Expression.switchCase(
                        isStopFav,
                        Expression.literal("#EC4899"),
                        Expression.literal(palette.primaryHex),
                    ),
                ),
                PropertyFactory.circleOpacity(
                    Expression.switchCase(
                        isStopSelected,
                        Expression.literal(0.36f),
                        Expression.all(isStopFav, isStopDimmed),
                        Expression.literal(0.18f),
                        isStopFav,
                        Expression.literal(0.34f),
                        Expression.literal(0f),
                    ),
                ),
                PropertyFactory.circleRadius(
                    Expression.switchCase(
                        isStopSelected,
                        Expression.literal(15.5f),
                        isStopFav,
                        Expression.literal(13.5f),
                        Expression.literal(0f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.STOPS_DOT_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.STOPS_DOT_LAYER, MapLibreTransitIds.STOPS_SOURCE).withProperties(
                PropertyFactory.circleColor(
                    Expression.switchCase(
                        isStopFav,
                        Expression.literal("#DB2777"),
                        isStopSelected,
                        Expression.literal("#FFFFFF"),
                        Expression.literal(if (isDarkBasemap) "#0E131B" else "#FFFFFF"),
                    ),
                ),
                PropertyFactory.circleOpacity(stopDotOpacityExpr),
                PropertyFactory.circleStrokeOpacity(stopDotOpacityExpr),
                PropertyFactory.circleStrokeColor(
                    Expression.switchCase(
                        Expression.all(isStopSelected, isStopFav),
                        Expression.literal("#FFFFFF"),
                        isStopFav,
                        Expression.literal("#FFFFFF"),
                        isStopSelected,
                        Expression.literal(palette.primaryHex),
                        stopStrokeColor,
                    ),
                ),
                PropertyFactory.circleStrokeWidth(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.4, stopDotStrokeWidthAtZoom(isStopSelected, isStopFav, isStopTerminus, 0f)),
                        Expression.stop(12.0, stopDotStrokeWidthAtZoom(isStopSelected, isStopFav, isStopTerminus, 0f)),
                        Expression.stop(13.5, stopDotStrokeWidthAtZoom(isStopSelected, isStopFav, isStopTerminus, 1.6f)),
                        Expression.stop(16.5, stopDotStrokeWidthAtZoom(isStopSelected, isStopFav, isStopTerminus, 1.95f)),
                    ),
                ),
                PropertyFactory.circleRadius(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.4, stopDotRadiusAtZoom(isStopSelected, isStopFav, isStopTerminus, 3.2f, 0f)),
                        Expression.stop(12.0, stopDotRadiusAtZoom(isStopSelected, isStopFav, isStopTerminus, 3.7f, 0f)),
                        Expression.stop(12.8, stopDotRadiusAtZoom(isStopSelected, isStopFav, isStopTerminus, 4.0f, 2.75f)),
                        Expression.stop(14.5, stopDotRadiusAtZoom(isStopSelected, isStopFav, isStopTerminus, 4.6f, 3.9f)),
                        Expression.stop(17.5, stopDotRadiusAtZoom(isStopSelected, isStopFav, isStopTerminus, 5.5f, 5.1f)),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.STOPS_FAV_STAR_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.STOPS_FAV_STAR_LAYER, MapLibreTransitIds.STOPS_SOURCE)
                .withFilter(isStopFav)
                .withProperties(
                    PropertyFactory.iconImage(MapLibreTransitIds.ICON_FAV_STOP_STAR),
                    PropertyFactory.iconSize(
                        Expression.switchCase(
                            isStopSelected,
                            Expression.literal(0.92f),
                            Expression.literal(0.78f),
                        ),
                    ),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconOpacity(Expression.literal(1.0f)),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.STOPS_SELECTED_LABEL_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.STOPS_SELECTED_LABEL_LAYER, MapLibreTransitIds.STOPS_SOURCE)
                .withFilter(isStopSelected)
                .withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(12.2f),
                    PropertyFactory.textOffset(arrayOf(0f, -1.65f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_BOTTOM),
                    PropertyFactory.textColor(
                        Expression.switchCase(
                            isStopFav,
                            Expression.literal(if (isDarkBasemap) "#F472B6" else "#BE185D"),
                            Expression.literal(if (isDarkBasemap) "#FFB300" else "#0F172A"),
                        ),
                    ),
                    // On a light map the bright colours needed a black halo that looked like a stain
                    PropertyFactory.textHaloColor(
                        if (isDarkBasemap) "rgba(8, 11, 16, 0.92)" else "rgba(255, 255, 255, 0.94)",
                    ),
                    PropertyFactory.textHaloWidth(2.0f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.STOPS_STATION_NAMES_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.STOPS_STATION_NAMES_LAYER, MapLibreTransitIds.STOPS_SOURCE)
                .withFilter(Expression.all(Expression.has("station"), Expression.not(isStopSelected)))
                .withProperties(
                    PropertyFactory.textField(Expression.get("station")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(11.5f),
                    PropertyFactory.textMaxWidth(8.5f),
                    PropertyFactory.textVariableAnchor(
                        arrayOf(
                            Property.TEXT_ANCHOR_BOTTOM,
                            Property.TEXT_ANCHOR_TOP,
                            Property.TEXT_ANCHOR_LEFT,
                            Property.TEXT_ANCHOR_RIGHT,
                        ),
                    ),
                    PropertyFactory.textJustify(Property.TEXT_JUSTIFY_AUTO),
                    PropertyFactory.textRadialOffset(1.05f),
                    PropertyFactory.textColor(if (isDarkBasemap) "#E6EEF8" else "#1F2C3D"),
                    PropertyFactory.textHaloColor(
                        if (isDarkBasemap) "rgba(8, 11, 16, 0.92)" else "rgba(255, 255, 255, 0.94)",
                    ),
                    PropertyFactory.textHaloWidth(1.8f),
                ).apply { minZoom = STATION_NAMES_FROM_ZOOM },
        )
    }

    installDetourStops(style, isDarkBasemap)

    if (style.getLayer(MapLibreTransitIds.USER_PULSE_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.USER_PULSE_LAYER, MapLibreTransitIds.USER_SOURCE).withProperties(
                PropertyFactory.circleColor("#38BDF8"),
                PropertyFactory.circleOpacity(0.24f),
                PropertyFactory.circleRadius(18f),
            ),
        )
    }
    installUserHeadingLayer(style, Resources.getSystem().displayMetrics.density, isDarkBasemap)
    if (style.getLayer(MapLibreTransitIds.USER_DOT_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.USER_DOT_LAYER, MapLibreTransitIds.USER_SOURCE).withProperties(
                PropertyFactory.circleColor("#38BDF8"),
                PropertyFactory.circleRadius(6.8f),
                PropertyFactory.circleStrokeColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(2.6f),
            ),
        )
    }

    installTapRippleLayer(style)

    if (style.getLayer(MapLibreTransitIds.BUSES_SELECTED_HALO_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.BUSES_SELECTED_HALO_LAYER, MapLibreTransitIds.BUSES_SOURCE)
                .withFilter(Expression.eq(Expression.get("isSelected"), Expression.literal(true)))
                .withProperties(
                    PropertyFactory.circleColor(palette.primaryHex),
                    PropertyFactory.circleOpacity(0.28f),
                    PropertyFactory.circleRadius(24f),
                    PropertyFactory.circleStrokeColor(if (isDarkBasemap) "#FFFFFF" else "#0F172A"),
                    PropertyFactory.circleStrokeOpacity(if (isDarkBasemap) 0.62f else 0.55f),
                    PropertyFactory.circleStrokeWidth(1.6f),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.BUSES_ICON_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.BUSES_ICON_LAYER, MapLibreTransitIds.BUSES_SOURCE).withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconRotate(Expression.toNumber(Expression.get("bearing"))),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(Expression.toNumber(Expression.get("opacity"))),
                PropertyFactory.symbolSortKey(Expression.toNumber(Expression.get("sortKey"))),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(10.0, 0.58f),
                        Expression.stop(11.6, 0.70f),
                        Expression.stop(13.5, 0.90f),
                        Expression.stop(16.5, 1.06f),
                    ),
                ),
            ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.BUSES_CROWDED_BADGE_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.BUSES_CROWDED_BADGE_LAYER, MapLibreTransitIds.BUSES_SOURCE)
                .withFilter(Expression.eq(Expression.get("isCrowded"), Expression.literal(true)))
                .withProperties(
                    PropertyFactory.iconImage(MapLibreTransitIds.ICON_CROWDED_BADGE),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconOpacity(Expression.toNumber(Expression.get("opacity"))),
                    PropertyFactory.symbolSortKey(
                        Expression.sum(Expression.toNumber(Expression.get("sortKey")), Expression.literal(0.5)),
                    ),
                    PropertyFactory.iconOffset(arrayOf(10.0f, -10.0f)),
                    PropertyFactory.iconSize(
                        Expression.interpolate(
                            Expression.linear(),
                            Expression.zoom(),
                            Expression.stop(10.0, 0.58f),
                            Expression.stop(11.6, 0.72f),
                            Expression.stop(13.5, 0.90f),
                            Expression.stop(16.5, 1.04f),
                        ),
                    ),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.BUSES_LABEL_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.BUSES_LABEL_LAYER, MapLibreTransitIds.BUSES_SOURCE)
                .withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(11f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.85f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkBasemap) "#F8FAFC" else "#0F172A"),
                    PropertyFactory.textHaloColor(
                        if (isDarkBasemap) "rgba(8, 11, 16, 0.90)" else "rgba(255, 255, 255, 0.92)",
                    ),
                    PropertyFactory.textHaloWidth(1.8f),
                    PropertyFactory.textOpacity(Expression.toNumber(Expression.get("opacity"))),
                    PropertyFactory.textAllowOverlap(false),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_BUS_HALO_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.EXTERNAL_BUS_HALO_LAYER, MapLibreTransitIds.EXTERNAL_BUS_SOURCE)
                .withProperties(
                    PropertyFactory.circleColor("#10B981"),
                    PropertyFactory.circleOpacity(0.28f),
                    PropertyFactory.circleRadius(27f),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeOpacity(0.75f),
                    PropertyFactory.circleStrokeWidth(1.8f),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_BUS_CORE_LAYER) == null) {
        style.addLayer(
            CircleLayer(MapLibreTransitIds.EXTERNAL_BUS_CORE_LAYER, MapLibreTransitIds.EXTERNAL_BUS_SOURCE)
                .withProperties(
                    PropertyFactory.circleColor("#10B981"),
                    PropertyFactory.circleRadius(13.5f),
                    PropertyFactory.circleStrokeColor("#0B0F17"),
                    PropertyFactory.circleStrokeWidth(2.4f),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_BUS_ICON_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.EXTERNAL_BUS_ICON_LAYER, MapLibreTransitIds.EXTERNAL_BUS_SOURCE)
                .withProperties(
                    PropertyFactory.iconImage(Expression.get("icon")),
                    PropertyFactory.iconRotate(Expression.toNumber(Expression.get("bearing"))),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconSize(1.06f),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_BUS_CROWDED_BADGE_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.EXTERNAL_BUS_CROWDED_BADGE_LAYER, MapLibreTransitIds.EXTERNAL_BUS_SOURCE)
                .withFilter(Expression.eq(Expression.get("isCrowded"), Expression.literal(true)))
                .withProperties(
                    PropertyFactory.iconImage(MapLibreTransitIds.ICON_CROWDED_BADGE),
                    PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                    PropertyFactory.iconAllowOverlap(true),
                    PropertyFactory.iconIgnorePlacement(true),
                    PropertyFactory.iconOffset(arrayOf(11.5f, -11.5f)),
                    PropertyFactory.iconSize(1.04f),
                ),
        )
    }

    if (style.getLayer(MapLibreTransitIds.EXTERNAL_BUS_LABEL_LAYER) == null) {
        style.addLayer(
            SymbolLayer(MapLibreTransitIds.EXTERNAL_BUS_LABEL_LAYER, MapLibreTransitIds.EXTERNAL_BUS_SOURCE)
                .withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(12.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 2.25f)),
                    PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
                    PropertyFactory.textColor(if (isDarkBasemap) "#34D399" else "#047857"),
                    PropertyFactory.textHaloColor(
                        if (isDarkBasemap) "rgba(8, 11, 16, 0.94)" else "rgba(255, 255, 255, 0.94)",
                    ),
                    PropertyFactory.textHaloWidth(2.2f),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                ),
        )
    }
}

private fun stopDotOpacityAtZoom(
    isStopSelected: Expression,
    isStopFav: Expression,
    isStopTerminus: Expression,
    isStopDimmed: Expression,
    terminusOpacity: Float,
    terminusDimmedOpacity: Float,
    normalOpacity: Float,
    normalDimmedOpacity: Float,
): Expression = Expression.switchCase(
    isStopSelected,
    Expression.literal(1.0f),
    isStopFav,
    Expression.literal(1.0f),
    Expression.all(isStopTerminus, isStopDimmed),
    Expression.literal(terminusDimmedOpacity),
    isStopTerminus,
    Expression.literal(terminusOpacity),
    isStopDimmed,
    Expression.literal(normalDimmedOpacity),
    Expression.literal(normalOpacity),
)

private fun stopDotStrokeWidthAtZoom(
    isStopSelected: Expression,
    isStopFav: Expression,
    isStopTerminus: Expression,
    normalStrokeWidth: Float,
): Expression = Expression.switchCase(
    Expression.all(isStopSelected, isStopFav),
    Expression.literal(2.8f),
    isStopSelected,
    Expression.literal(2.6f),
    isStopFav,
    Expression.literal(2.2f),
    isStopTerminus,
    Expression.literal(2.0f),
    Expression.literal(normalStrokeWidth),
)

private fun stopDotRadiusAtZoom(
    isStopSelected: Expression,
    isStopFav: Expression,
    isStopTerminus: Expression,
    terminusRadius: Float,
    normalRadius: Float,
): Expression = Expression.switchCase(
    Expression.all(isStopSelected, isStopFav),
    Expression.literal(8.4f),
    isStopFav,
    Expression.literal(7.2f),
    isStopSelected,
    Expression.literal(6.4f),
    isStopTerminus,
    Expression.literal(terminusRadius),
    Expression.literal(normalRadius),
)
