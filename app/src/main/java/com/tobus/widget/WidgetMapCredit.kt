package com.tobus.widget

import android.widget.RemoteViews
import com.tobus.R
import com.tobus.data.model.settings.MapStyle

/**
 * Tiny map credit in the bottom-right corner of the map widgets.
 *
 * OpenStreetMap and Regione Piemonte (aerial photo, CC BY 4.0) ask for a readable credit next to the map.
 * It is plain text without pill or logo, on purpose: the map must stay the protagonist.
 * The label follows the tile sources in [com.tobus.map.MapTileManager]: update both together.
 */
internal object WidgetMapCredit {
    private const val INK_ON_DARK_MAP = 0x8CFFFFFF.toInt()
    private const val INK_ON_LIGHT_MAP = 0x990F172A.toInt()

    fun apply(views: RemoteViews, mapStyle: MapStyle) {
        views.setTextViewText(R.id.widget_map_credit, labelFor(mapStyle))
        views.setTextColor(R.id.widget_map_credit, if (mapStyle.isDark) INK_ON_DARK_MAP else INK_ON_LIGHT_MAP)
    }

    /** Streets come from OpenStreetMap in every style; the photo falls back to them when it cannot be read. */
    fun labelFor(mapStyle: MapStyle): String = when (mapStyle) {
        MapStyle.SATELLITE -> "© Regione Piemonte, OpenStreetMap"
        else -> "© OpenStreetMap"
    }
}
