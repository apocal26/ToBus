package com.tobus.map

/**
 * The little of a Mapbox Vector Tile that a plain map background needs: outlines and the "class" of what they outline.
 * Written by hand like the GTFS-RT reader: a library would weigh more than the hundred lines below.
 */
internal class VectorTile(val layers: Map<String, Layer>) {

    class Layer(val extent: Int, val features: List<Feature>)

    /** [geometry] is still in the drawing commands of the format, see [forEachPart]. */
    class Feature(val isPolygon: Boolean, val kind: String, val geometry: IntArray)

    companion object {
        /** Null when [bytes] are not a readable tile: a broken answer must leave the map as it was. */
        fun parse(bytes: ByteArray, wantedLayers: Set<String>): VectorTile? = runCatching {
            val layers = HashMap<String, Layer>()
            val tile = Reader(bytes, 0, bytes.size)
            while (tile.hasMore()) {
                val tag = tile.varint().toInt()
                if (tag != TILE_LAYER) {
                    tile.skip(tag)
                    continue
                }
                val body = tile.message()
                val name = layerName(body.copy())
                if (name in wantedLayers) layers[name] = readLayer(body)
            }
            VectorTile(layers)
        }.getOrNull()?.takeIf { it.layers.isNotEmpty() }

        private fun layerName(layer: Reader): String {
            while (layer.hasMore()) {
                val tag = layer.varint().toInt()
                if (tag == LAYER_NAME) return layer.text()
                layer.skip(tag)
            }
            return ""
        }

        private fun readLayer(layer: Reader): Layer {
            val keys = ArrayList<String>()
            val values = ArrayList<String>()
            val bodies = ArrayList<Reader>()
            var extent = 4096
            while (layer.hasMore()) {
                when (val tag = layer.varint().toInt()) {
                    LAYER_FEATURE -> bodies += layer.message()
                    LAYER_KEY -> keys += layer.text()
                    LAYER_VALUE -> values += textValue(layer.message())
                    LAYER_EXTENT -> extent = layer.varint().toInt()
                    else -> layer.skip(tag)
                }
            }
            // Keys and values come after the features that point at them
            val classKey = keys.indexOf("class")
            return Layer(extent.coerceAtLeast(1), bodies.mapNotNull { readFeature(it, classKey, values) })
        }

        private fun readFeature(feature: Reader, classKey: Int, values: List<String>): Feature? {
            var type = 0
            var kind = ""
            var geometry = IntArray(0)
            while (feature.hasMore()) {
                when (val tag = feature.varint().toInt()) {
                    FEATURE_TAGS -> {
                        val tags = feature.packed()
                        for (i in 0 until tags.size - 1 step 2) if (tags[i] == classKey) kind = values.getOrElse(tags[i + 1]) { "" }
                    }
                    FEATURE_TYPE -> type = feature.varint().toInt()
                    FEATURE_GEOMETRY -> geometry = feature.packed()
                    else -> feature.skip(tag)
                }
            }
            return if (type == TYPE_LINE || type == TYPE_POLYGON) Feature(type == TYPE_POLYGON, kind, geometry) else null
        }

        /** Numbers and booleans become an empty text: only "class" is read, and it is always a word. */
        private fun textValue(value: Reader): String {
            while (value.hasMore()) {
                val tag = value.varint().toInt()
                if (tag == VALUE_TEXT) return value.text()
                value.skip(tag)
            }
            return ""
        }

        // Field number and wire type together, as they are written in the file
        private const val TILE_LAYER = 26
        private const val LAYER_NAME = 10
        private const val LAYER_FEATURE = 18
        private const val LAYER_KEY = 26
        private const val LAYER_VALUE = 34
        private const val LAYER_EXTENT = 40
        private const val FEATURE_TAGS = 18
        private const val FEATURE_TYPE = 24
        private const val FEATURE_GEOMETRY = 34
        private const val VALUE_TEXT = 10
        private const val TYPE_LINE = 2
        private const val TYPE_POLYGON = 3
    }

    private class Reader(private val bytes: ByteArray, private var at: Int, private val end: Int) {
        fun hasMore() = at < end
        fun copy() = Reader(bytes, at, end)

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                check(at < end && shift < 64) { "truncated tile" }
                val b = bytes[at++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b >= 0) return result
                shift += 7
            }
        }

        fun message(): Reader {
            val length = varint()
            check(length in 0..(end - at).toLong()) { "truncated tile" }
            return Reader(bytes, at, at + length.toInt()).also { at += length.toInt() }
        }

        fun text(): String = message().let { String(bytes, it.at, it.end - it.at, Charsets.UTF_8) }

        fun packed(): IntArray {
            val body = message()
            var out = IntArray(16)
            var n = 0
            while (body.hasMore()) {
                if (n == out.size) out = out.copyOf(n * 2)
                out[n++] = body.varint().toInt()
            }
            return out.copyOf(n)
        }

        fun skip(tag: Int) {
            when (tag and 7) {
                0 -> varint()
                1 -> at += 8
                2 -> message()
                5 -> at += 4
                else -> error("unknown field")
            }
            check(at <= end) { "truncated tile" }
        }
    }
}

/** Walks the outlines of a feature: [move] starts one, [line] goes on, [close] goes back to its start. In tile units. */
internal inline fun VectorTile.Feature.forEachPart(move: (Int, Int) -> Unit, line: (Int, Int) -> Unit, close: () -> Unit) {
    var x = 0
    var y = 0
    var i = 0
    while (i < geometry.size) {
        val command = geometry[i] and 7
        val count = geometry[i] ushr 3
        i++
        if (command == 7) {
            close()
            continue
        }
        repeat(count) {
            if (i + 1 >= geometry.size) return
            // Each step is relative to the last point, with the sign in the lowest bit
            x += (geometry[i] ushr 1) xor -(geometry[i] and 1)
            y += (geometry[i + 1] ushr 1) xor -(geometry[i + 1] and 1)
            i += 2
            if (command == 1) move(x, y) else line(x, y)
        }
    }
}
