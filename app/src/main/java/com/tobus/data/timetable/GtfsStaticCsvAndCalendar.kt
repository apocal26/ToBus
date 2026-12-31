package com.tobus.data.timetable

import com.tobus.data.model.transit.GeoPoint
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.zip.ZipFile

/**
 * Shared low-allocation CSV parsing, GTFS calendar resolution, polyline simplification,
 * and TSV field helpers for [GttStaticRouteStore] and its GTFS extractors.
 */
internal object GtfsStaticCsvAndCalendar {

    /**
     * Resolves the exact set of GTFS `service_id` values active on [yyyymmdd] according to
     * `calendar.txt` (date range + day-of-week flag) and `calendar_dates.txt` (`exception_type` 1 = add, 2 = remove).
     */
    fun resolveActiveServiceIds(
        zip: ZipFile,
        yyyymmdd: Int,
        dayColumnName: String,
    ): Set<String> {
        val active = HashSet<String>()

        zip.getEntry("calendar.txt")?.let { calEntry ->
            zip.getInputStream(calEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 16 * 1024).use { reader ->
                    val header = reader.readLine() ?: return@use
                    val cols = parseCsvHeader(header)
                    val idxService = cols["service_id"] ?: return@use
                    val idxDay = cols[dayColumnName] ?: return@use
                    val idxStart = cols["start_date"] ?: return@use
                    val idxEnd = cols["end_date"] ?: return@use

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = parseCsvLine(line)
                            val sid = fields.getOrNull(idxService)?.trim().orEmpty()
                            val runsToday = fields.getOrNull(idxDay)?.trim() == "1"
                            val start = fields.getOrNull(idxStart)?.trim()?.toIntOrNull()
                            val end = fields.getOrNull(idxEnd)?.trim()?.toIntOrNull()
                            if (sid.isNotEmpty() && runsToday && start != null && end != null && yyyymmdd in start..end) {
                                active.add(sid)
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
        }

        zip.getEntry("calendar_dates.txt")?.let { excEntry ->
            zip.getInputStream(excEntry).use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8), 32 * 1024).use { reader ->
                    val header = reader.readLine() ?: return@use
                    val cols = parseCsvHeader(header)
                    val idxService = cols["service_id"] ?: return@use
                    val idxDate = cols["date"] ?: return@use
                    val idxType = cols["exception_type"] ?: return@use

                    var line = reader.readLine()
                    while (line != null) {
                        if (line.isNotBlank()) {
                            val fields = parseCsvLine(line)
                            val dateInt = fields.getOrNull(idxDate)?.trim()?.toIntOrNull()
                            if (dateInt == yyyymmdd) {
                                val sid = fields.getOrNull(idxService)?.trim().orEmpty()
                                val excType = fields.getOrNull(idxType)?.trim()
                                if (sid.isNotEmpty()) {
                                    when (excType) {
                                        "1" -> active.add(sid)
                                        "2" -> active.remove(sid)
                                    }
                                }
                            }
                        }
                        line = reader.readLine()
                    }
                }
            }
        }

        return active
    }

    fun gtfsDayColumnName(calendarDayOfWeek: Int): String = when (calendarDayOfWeek) {
        Calendar.MONDAY -> "monday"
        Calendar.TUESDAY -> "tuesday"
        Calendar.WEDNESDAY -> "wednesday"
        Calendar.THURSDAY -> "thursday"
        Calendar.FRIDAY -> "friday"
        Calendar.SATURDAY -> "saturday"
        else -> "sunday"
    }

    fun parseGtfsTimeSeconds(raw: String): Int? {
        val parts = raw.split(':')
        if (parts.size < 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = parts.getOrNull(2)?.toIntOrNull() ?: 0
        return h * 3600 + m * 60 + s
    }

    fun matchesTargetLine(routeId: String, shortName: String, normalizedTarget: String): Boolean {
        val normShort = normalizeLineKey(shortName)
        if (normShort == normalizedTarget) return true
        val normShortGtt = normalizeLineKey(GtfsRtProtobufParser.normalizeGttLineCode(shortName))
        if (normShortGtt == normalizedTarget) return true
        val normRouteId = normalizeLineKey(GtfsRtProtobufParser.normalizeGttLineCode(routeId))
        return normRouteId == normalizedTarget
    }

    fun normalizeLineKey(raw: String): String {
        val norm = GtfsRtProtobufParser.normalizeGttLineCode(raw)
        val base = if (norm.isNotBlank() && norm != "?") norm else raw.trim().uppercase()
        return base.replace(" ", "")
    }

    fun parseCsvHeader(headerLine: String): Map<String, Int> {
        val cleaned = headerLine.removePrefix("\uFEFF")
        val cols = parseCsvLine(cleaned)
        val map = HashMap<String, Int>(cols.size)
        cols.forEachIndexed { index, name ->
            map[name.trim().lowercase()] = index
        }
        return map
    }

    fun parseCsvLine(line: String): List<String> {
        if (!line.contains('"')) {
            return line.split(',')
        }
        val out = ArrayList<String>(8)
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == ',' && !inQuotes -> {
                    out.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    /**
     * Zero-allocation check whether the first CSV column of [line] matches any target in [wanted].
     * Eliminates millions of temporary substring/trim allocations when scanning `stop_times.txt`
     * and `shapes.txt` inside the local GTFS zip.
     */
    fun matchesFirstCsvColumn(line: String, wanted: Array<String>): Boolean {
        val comma = line.indexOf(',')
        if (comma <= 0) return false
        var start = 0
        var end = comma
        while (start < end && line[start] <= ' ') start++
        while (end > start && line[end - 1] <= ' ') end--
        if (end - start >= 2 && line[start] == '"' && line[end - 1] == '"') {
            start++
            end--
            while (start < end && line[start] <= ' ') start++
            while (end > start && line[end - 1] <= ' ') end--
        }
        val len = end - start
        if (len <= 0) return false
        for (i in wanted.indices) {
            val w = wanted[i]
            if (w.length == len && line.regionMatches(start, w, 0, len)) {
                return true
            }
        }
        return false
    }

    private const val LF_BYTE: Byte = '\n'.code.toByte()
    private const val CR_BYTE: Byte = '\r'.code.toByte()
    private const val COMMA_BYTE: Byte = ','.code.toByte()
    private const val QUOTE_BYTE: Byte = '"'.code.toByte()

    /**
     * Zero-allocation raw UTF-8 byte-stream CSV scanner for massive GTFS files (`stop_times.txt`,
     * `shapes.txt`, `trips.txt`). When [targetColumnName] is column 0 (standard GTFS layout),
     * non-matching rows are rejected directly on raw UTF-8 bytes without allocating a [String]
     * or invoking UTF-8 char decoding. Falls back to standard full-line decoding if the target
     * column is at a non-zero index.
     */
    fun scanCsvMatchingFirstColumn(
        inputStream: InputStream,
        targetColumnName: String,
        wantedValues: Collection<String>,
        bufferSize: Int = 64 * 1024,
        onHeader: (Map<String, Int>) -> Boolean,
        onMatchingLine: (String) -> Unit,
    ) {
        var buf = ByteArray(bufferSize.coerceAtLeast(4096))
        var pos = 0
        var filled = 0
        var eof = false

        var headerParsed = false
        var filterCol0 = false
        var wantedBytes: Array<ByteArray> = emptyArray()
        var minWantedLen = Int.MAX_VALUE
        var maxWantedLen = 0
        val firstBytePresent = BooleanArray(256)

        fun processSlice(lineStart: Int, lineEnd: Int): Boolean {
            if (lineEnd <= lineStart) return true
            if (!headerParsed) {
                headerParsed = true
                val headerLine = String(buf, lineStart, lineEnd - lineStart, StandardCharsets.UTF_8)
                val cols = parseCsvHeader(headerLine)
                if (!onHeader(cols)) return false
                filterCol0 = cols[targetColumnName] == 0
                if (filterCol0) {
                    val encoded = ArrayList<ByteArray>(wantedValues.size)
                    for (v in wantedValues) {
                        val trimmed = v.trim()
                        if (trimmed.isNotEmpty()) {
                            val bytes = trimmed.toByteArray(StandardCharsets.UTF_8)
                            encoded.add(bytes)
                            if (bytes.size < minWantedLen) minWantedLen = bytes.size
                            if (bytes.size > maxWantedLen) maxWantedLen = bytes.size
                            firstBytePresent[bytes[0].toInt() and 0xFF] = true
                        }
                    }
                    if (encoded.isEmpty()) return false
                    wantedBytes = encoded.toTypedArray()
                }
                return true
            }

            if (!filterCol0) {
                onMatchingLine(String(buf, lineStart, lineEnd - lineStart, StandardCharsets.UTF_8))
                return true
            }

            var comma = -1
            var scan = lineStart
            while (scan < lineEnd) {
                if (buf[scan] == COMMA_BYTE) {
                    comma = scan
                    break
                }
                scan++
            }
            if (comma <= lineStart) return true

            var s = lineStart
            var e = comma
            while (s < e && (buf[s].toInt() and 0xFF) <= 0x20) s++
            while (e > s && (buf[e - 1].toInt() and 0xFF) <= 0x20) e--
            if (e - s >= 2 && buf[s] == QUOTE_BYTE && buf[e - 1] == QUOTE_BYTE) {
                s++
                e--
                while (s < e && (buf[s].toInt() and 0xFF) <= 0x20) s++
                while (e > s && (buf[e - 1].toInt() and 0xFF) <= 0x20) e--
            }
            val len = e - s
            if (len < minWantedLen || len > maxWantedLen) return true
            if (!firstBytePresent[buf[s].toInt() and 0xFF]) return true

            for (w in wantedBytes) {
                if (w.size == len && bytesMatch(buf, s, w)) {
                    onMatchingLine(String(buf, lineStart, lineEnd - lineStart, StandardCharsets.UTF_8))
                    return true
                }
            }
            return true
        }

        while (true) {
            var nl = -1
            var i = pos
            while (i < filled) {
                if (buf[i] == LF_BYTE) {
                    nl = i
                    break
                }
                i++
            }
            if (nl >= 0) {
                val lineStart = pos
                var lineEnd = nl
                if (lineEnd > lineStart && buf[lineEnd - 1] == CR_BYTE) {
                    lineEnd--
                }
                pos = nl + 1
                if (!processSlice(lineStart, lineEnd)) return
                continue
            }

            if (eof) {
                if (pos < filled) {
                    var lineEnd = filled
                    if (lineEnd > pos && buf[lineEnd - 1] == CR_BYTE) {
                        lineEnd--
                    }
                    processSlice(pos, lineEnd)
                }
                return
            }

            // Compact unconsumed tail to start of buffer and read next chunk
            if (pos > 0) {
                val remaining = filled - pos
                if (remaining > 0) {
                    System.arraycopy(buf, pos, buf, 0, remaining)
                }
                filled = remaining
                pos = 0
            }
            if (filled == buf.size) {
                buf = buf.copyOf(buf.size * 2)
            }
            val read = inputStream.read(buf, filled, buf.size - filled)
            if (read < 0) {
                eof = true
            } else if (read > 0) {
                filled += read
            }
        }
    }

    private fun bytesMatch(buf: ByteArray, offset: Int, target: ByteArray): Boolean {
        for (i in target.indices) {
            if (buf[offset + i] != target[i]) return false
        }
        return true
    }

    fun simplifyPoints(points: List<GeoPoint>, maxPts: Int): List<GeoPoint> {
        if (points.size <= maxPts) return points
        val step = (points.size / maxPts).coerceAtLeast(1)
        val out = ArrayList<GeoPoint>(points.size / step + 2)
        var i = 0
        while (i < points.size) {
            out.add(points[i])
            i += step
        }
        if (out.last() != points.last()) out.add(points.last())
        return out
    }

    fun splitPipeFast(raw: String): List<String> {
        if (raw.isEmpty()) return emptyList()
        val firstPipe = raw.indexOf('|')
        if (firstPipe < 0) return listOf(raw)
        val out = ArrayList<String>(4)
        var start = 0
        var idx = firstPipe
        while (idx >= 0) {
            out.add(raw.substring(start, idx))
            start = idx + 1
            idx = raw.indexOf('|', start)
        }
        out.add(raw.substring(start))
        return out
    }

    fun sanitizeTsvField(value: String): String =
        value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun sanitizePipeField(value: String): String =
        sanitizeTsvField(value).replace('|', '/')
}
