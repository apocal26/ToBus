package com.tobus.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/** The first layer with names in it. The satellite has it too. */
private const val FIRST_NAMES_LAYER = "label-streets-major"

private const val STREET_HALO_OVER_LINE = 0.9f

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
            LineLayer(MapLibreTransitIds.ROUTE_LIGHT_LAYER, MapLibreTransitIds.ROUTE_SOURCE).withProperties(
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

internal fun buildRouteLightOpacityExpr(factor: Float): Expression = Expression.switchCase(
    Expression.eq(Expression.get("dimmed"), Expression.literal(true)),
    Expression.literal(0f),
    Expression.literal(0.40f * factor.coerceIn(0f, 1f)),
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
