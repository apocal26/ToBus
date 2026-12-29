package com.tobus.ui.components

import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Layer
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
