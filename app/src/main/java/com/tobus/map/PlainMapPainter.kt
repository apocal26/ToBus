package com.tobus.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.pow

/**
 * Draws the quiet background of the map widgets: streets, green and water, without a single word, so that the line and its
 * vehicles stand out. It takes the place of Esri's gray canvas, whose terms for an app without an account are not clear.
 */
internal object PlainMapPainter {

    val LAYERS = setOf("landcover", "landuse", "park", "water", "waterway", "transportation")

    /** Side of a drawn tile. The widget shows it at 215-305 px, so it is never enlarged. */
    const val TILE_PX = 320

    /** The data of a zoom are made for tiles twice as large: one download serves four drawn tiles. */
    fun dataZoomFor(zoom: Int): Int = (zoom - 1).coerceIn(0, MAX_DATA_ZOOM)

    private const val MAX_DATA_ZOOM = 14

    private class Palette(
        val ground: Int,
        val green: Int,
        val water: Int,
        val rail: Int,
        val minor: Int,
        val middle: Int,
        val main: Int,
        val motorway: Int,
    )

    // The hues of the app's own map (TurinVectorStyleBuilder), quieter: here nothing but the line must catch the eye
    private val DARK = Palette(
        ground = 0xFF1B2029.toInt(),
        green = 0xFF1D2F2A.toInt(),
        water = 0xFF1B3A56.toInt(),
        rail = 0xFF2B323E.toInt(),
        minor = 0xFF282F3B.toInt(),
        middle = 0xFF333C4B.toInt(),
        main = 0xFF3E495B.toInt(),
        motorway = 0xFF4A576C.toInt(),
    )
    private val LIGHT = Palette(
        ground = 0xFFEBEEF3.toInt(),
        green = 0xFFD5E7D3.toInt(),
        water = 0xFFB4D6EF.toInt(),
        rail = 0xFFD3D9E2.toInt(),
        minor = 0xFFF8FAFC.toInt(),
        middle = 0xFFFFFFFF.toInt(),
        main = 0xFFFFFFFF.toInt(),
        motorway = 0xFFFCEBC6.toInt(),
    )

    private val GREEN_LANDCOVER = setOf("grass", "wood", "wetland")
    private val GREEN_LANDUSE = setOf("park", "cemetery", "pitch", "playground", "recreation_ground", "village_green")
    private val MINOR_ROADS = setOf("minor", "tertiary")
    private val MIDDLE_ROADS = setOf("secondary")
    private val MAIN_ROADS = setOf("primary", "trunk")

    /** The square ([x], [y]) of [zoom], cut out of [data], the tile of [dataZoomFor] that holds it. */
    fun draw(data: VectorTile, zoom: Int, x: Int, y: Int, isDark: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(TILE_PX, TILE_PX, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val colors = if (isDark) DARK else LIGHT
        canvas.drawColor(colors.ground)

        val parts = 1 shl (zoom - dataZoomFor(zoom))
        val cutX = Math.floorMod(x, parts) * TILE_PX.toFloat()
        val cutY = Math.floorMod(y, parts) * TILE_PX.toFloat()
        val dataPx = TILE_PX.toFloat() * parts
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun paintLayer(name: String, isFill: Boolean, isWanted: (String) -> Boolean) {
            val layer = data.layers[name] ?: return
            val scale = dataPx / layer.extent
            val path = Path()
            for (feature in layer.features) {
                if (feature.isPolygon != isFill || !isWanted(feature.kind)) continue
                // One outline at a time: a single path with every street would be very slow to draw
                path.rewind()
                path.fillType = Path.FillType.EVEN_ODD
                feature.forEachPart(
                    move = { px, py -> path.moveTo(px * scale - cutX, py * scale - cutY) },
                    line = { px, py -> path.lineTo(px * scale - cutX, py * scale - cutY) },
                    close = { path.close() },
                )
                canvas.drawPath(path, paint)
            }
        }

        fun fill(name: String, color: Int, isWanted: (String) -> Boolean = { true }) {
            paint.style = Paint.Style.FILL
            paint.color = color
            paintLayer(name, isFill = true, isWanted)
        }

        val growth = 2f.pow(0.45f * (zoom - 13)) * TILE_PX / 256f
        fun stroke(name: String, color: Int, width: Float, isWanted: (String) -> Boolean) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = color
            paint.strokeWidth = width * growth
            paintLayer(name, isFill = false, isWanted)
        }

        fill("landcover", colors.green) { it in GREEN_LANDCOVER }
        fill("landuse", colors.green) { it in GREEN_LANDUSE }
        fill("park", colors.green)
        fill("water", colors.water)
        stroke("waterway", colors.water, 1.6f) { it == "river" || it == "canal" }
        stroke("transportation", colors.rail, 1f) { it == "rail" }
        stroke("transportation", colors.minor, 1.3f) { it in MINOR_ROADS }
        stroke("transportation", colors.middle, 1.9f) { it in MIDDLE_ROADS }
        stroke("transportation", colors.main, 2.5f) { it in MAIN_ROADS }
        stroke("transportation", colors.motorway, 2.8f) { it == "motorway" }
        return bitmap
    }
}
