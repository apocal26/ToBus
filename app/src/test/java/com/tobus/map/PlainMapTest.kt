package com.tobus.map

import android.graphics.Color
import com.tobus.core.ServiceArea
import com.tobus.data.model.settings.MapStyle
import com.tobus.ui.map.maplibre.TurinVectorStyleBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** On a real tile of central Turin (OpenFreeMap, 20/12/2026) with one street out of six, to keep the file small. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlainMapTest {

    private val bytes = checkNotNull(javaClass.getResourceAsStream("/openfreemap_torino_13_4270_2944.pbf")).readBytes()
    private val tile = checkNotNull(VectorTile.parse(bytes, PlainMapPainter.LAYERS))

    @Test
    fun readsOnlyTheWantedLayers_withTheirClasses() {
        assertEquals(PlainMapPainter.LAYERS, tile.layers.keys) // "place", the names, is in the file but not asked for
        val roads = tile.layers.getValue("transportation")
        assertEquals(4096, roads.extent)
        assertTrue(roads.features.any { it.kind == "primary" })
        assertTrue(roads.features.any { it.kind == "minor" })
        assertTrue(tile.layers.getValue("water").features.all { it.isPolygon })
    }

    @Test
    fun outlinesStayAroundTheTile() {
        for (layer in tile.layers.values) for (feature in layer.features) {
            var points = 0
            val check = { x: Int, y: Int ->
                points++
                assertTrue("$x,$y", x in -4096..8192 && y in -4096..8192)
            }
            feature.forEachPart(move = check, line = check, close = {})
            assertTrue(points >= 2)
        }
    }

    @Test
    fun aBrokenAnswerIsNoTile() {
        assertNull(VectorTile.parse(ByteArray(0), PlainMapPainter.LAYERS))
        assertNull(VectorTile.parse("<html>503</html>".toByteArray(), PlainMapPainter.LAYERS))
        assertNull(VectorTile.parse(bytes.copyOf(bytes.size / 2 + 1), PlainMapPainter.LAYERS))
    }

    /** The four squares of the next zoom, side by side, must be the whole tile: no cut in the wrong place, no overlap. */
    @Test
    fun theFourSquaresTogetherAreTheWholeTile() {
        for (dark in listOf(true, false)) {
            val water = List(4) { i ->
                val bmp = PlainMapPainter.draw(tile, zoom = 14, x = 8540 + i % 2, y = 5888 + i / 2, isDark = dark)
                assertEquals(PlainMapPainter.TILE_PX, bmp.width)
                var blue = 0
                for (px in 0 until bmp.width) for (py in 0 until bmp.height) if (isWater(bmp.getPixel(px, py))) blue++
                blue
            }
            println("water per square, dark=$dark: $water")
            assertTrue("$water", water.toSet().size == 4 && water.max() > 1000)
        }
    }

    private fun isWater(c: Int) = Color.blue(c) - Color.red(c) > 40

    @Test
    fun noStyleAsksEsriForAnything() {
        for (style in MapStyle.entries) assertTrue("arcgis" !in TurinVectorStyleBuilder.buildStyleJson(style).lowercase())
    }

    /** 02/01/2027: via Garibaldi and via Lagrange were written as squares, upright and bold, and once more along the street. */
    @Test
    fun streetsClosedToCarsAreNotWrittenAsSquares_andNoSquareTwice() {
        val layers = org.json.JSONObject(TurinVectorStyleBuilder.buildStyleJson(MapStyle.DARK)).getJSONArray("layers")
        fun filterOf(id: String) = (0 until layers.length()).map { layers.getJSONObject(it) }.single { it.getString("id") == id }.getJSONArray("filter")
        val square = filterOf("label-piazze").getJSONArray(1)
        assertTrue("by name too, not only closed to cars", "\"piazz\"" in square.toString() && "\"largo \"" in square.toString())
        val left = filterOf("label-streets-minor").getJSONArray(2)
        assertEquals("!", left.getString(0))
        assertEquals(square.toString(), left.getJSONArray(1).toString())
    }

    @Test
    fun orthophotoSquaresFollowTheUsualTileGrid() {
        val box = PiedmontOrthophoto.tileUrl(1, 0, 0, 320).substringAfter("BBOX=").split(",").map { it.toDouble() }
        assertEquals(listOf(-20037508.343, 0.0, 0.0, 20037508.343), box)
    }

    /** First and last stops of the GTT timetable of 24/12/2026, in every direction. */
    @Test
    fun theMapHoldsEveryStopOfTheNetwork() {
        for ((lat, lon) in listOf(44.3852 to 7.83251, 45.55424 to 7.57528, 45.13569 to 7.14396, 45.134 to 8.45961)) {
            assertTrue(ServiceArea.contains(lat, lon))
        }
        assertTrue(!ServiceArea.contains(45.4642, 9.19)) // Milan
    }
}
