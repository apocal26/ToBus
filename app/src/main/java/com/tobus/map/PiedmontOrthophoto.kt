package com.tobus.map

import java.util.Locale

/**
 * Aerial photo of the satellite style: the 2024 summer flight over the whole Piedmont, 30 cm per pixel, published by Regione
 * Piemonte. The catalogue record (r_piemon:ad786e89-4c44-4de7-8ea7-5c96aab65af2, read on 25/12/2026) gives it as CC BY 4.0.
 * Do not go back to an older year: the records of 2015, 2018 and 2021 say "all rights reserved".
 */
internal object PiedmontOrthophoto {
    const val CREDIT = "Regione Piemonte, AGEA 2024"
    const val RECORD_URL =
        "https://www.geoportale.piemonte.it/geonetwork/srv/api/records/r_piemon:ad786e89-4c44-4de7-8ea7-5c96aab65af2"

    /**
     * Edges of the photo: west, south, east, north, as MapLibre wants them. The region is not a rectangle: past its border the
     * service paints BGCOLOR, dark like the background of the style (it would be white), and streets and names stay readable.
     */
    val BOUNDS = doubleArrayOf(6.60, 44.05, 9.25, 46.47)

    private const val WMS = "https://opengis.csi.it/mp/regp_agea_2024?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap" +
        "&LAYERS=regp_agea_2024&STYLES=&SRS=EPSG:3857&FORMAT=image/jpeg&BGCOLOR=0x0B1218"

    /** For MapLibre, which writes the corners itself. */
    fun template(sizePx: Int): String = "$WMS&WIDTH=$sizePx&HEIGHT=$sizePx&BBOX={bbox-epsg-3857}"

    fun tileUrl(z: Int, x: Int, y: Int, sizePx: Int): String {
        val side = 2 * HALF_WORLD_M / (1 shl z)
        val west = x * side - HALF_WORLD_M
        val north = HALF_WORLD_M - y * side
        val box = String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f", west, north - side, west + side, north)
        return "$WMS&WIDTH=$sizePx&HEIGHT=$sizePx&BBOX=$box"
    }

    private const val HALF_WORLD_M = 20037508.342789244
}
