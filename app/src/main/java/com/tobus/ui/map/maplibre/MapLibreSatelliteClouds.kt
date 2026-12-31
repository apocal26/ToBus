package com.tobus.ui.map.maplibre

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tobus.R
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngQuad
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.ImageSource

/**
 * Clouds where the photo of Regione Piemonte ends: instead of a hard edge on an empty background, the region comes out of a
 * bank of clouds. It is one still picture of 75 KB laid on the map under streets and names: nothing moves and nothing is
 * downloaded, so it costs as much as one more map tile. Its edge follows the real outline of the photo and thins out inside
 * it, always short of the GTT stops (the nearest is 3 km from the border).
 */
internal object SatelliteClouds {
    private const val SOURCE_ID = "tobus-satellite-clouds"
    const val LAYER_ID = "tobus-satellite-clouds-layer"

    /** Corners of the picture, which is drawn in the projection of the map. Wider than ServiceArea plus a tablet screen. */
    const val NORTH = 46.65
    const val SOUTH = 43.55
    const val WEST = 5.95
    const val EAST = 9.65

    /** Slow enough to be done off the main thread. Null when memory is short: the map does without. */
    fun decode(resources: Resources): Bitmap? = try {
        BitmapFactory.decodeResource(resources, R.drawable.satellite_clouds, BitmapFactory.Options().apply { inScaled = false })
    } catch (_: OutOfMemoryError) {
        null
    }

    fun install(style: Style, picture: Bitmap) {
        if (style.getSource(SOURCE_ID) != null) return
        val corners = LatLngQuad(LatLng(NORTH, WEST), LatLng(NORTH, EAST), LatLng(SOUTH, EAST), LatLng(SOUTH, WEST))
        style.addSource(ImageSource(SOURCE_ID, corners, picture))
        style.addLayerAbove(
            RasterLayer(LAYER_ID, SOURCE_ID).withProperties(PropertyFactory.rasterFadeDuration(0f)),
            TurinVectorStyleBuilder.SATELLITE_LAYER_ID,
        )
    }
}
