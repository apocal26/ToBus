package com.tobus.data.timetable

import java.io.InputStream

/**
 * Reads a big GTFS table picking its lines while they are still bytes.
 *
 * `stop_times.txt` is 170 MB (2.7 million lines on 24/12/2026) and a stop or a line needs a few thousand of them at most: making a
 * String of every line only to discard it was a good part of the wait for a timetable or for the first search.
 *
 * The tests here only spare work: they may let through lines that do not matter, never drop one that does. The caller still
 * checks the fields of what it receives.
 */
internal object GtfsLineScanner {
    private const val CHUNK_BYTES = 64 * 1024
    private const val NEW_LINE = '\n'.code.toByte()
    private const val CARRIAGE_RETURN = '\r'.code.toByte()
    private const val COMMA = ','.code.toByte()
    private const val QUOTE = '"'.code.toByte()
    private const val SPACE = ' '.code.toByte()

    /**
     * Gives [onHeader] the first line, which answers with the test for the others (null stops the reading), then [onLine] the
     * lines that pass it. The test gets the buffer and the line's bounds, end excluded.
     */
    inline fun scan(
        stream: InputStream,
        onHeader: (String) -> ((ByteArray, Int, Int) -> Boolean)?,
        onLine: (String) -> Unit,
    ) {
        var buffer = ByteArray(CHUNK_BYTES * 2)
        var filled = 0
        var isWanted: ((ByteArray, Int, Int) -> Boolean)? = null
        var isAtEnd = false
        while (!isAtEnd) {
            if (filled == buffer.size) buffer = buffer.copyOf(buffer.size * 2) // a line longer than the buffer
            val read = stream.read(buffer, filled, buffer.size - filled)
            isAtEnd = read < 0
            // The last line may have no line break
            if (isAtEnd) {
                if (filled == 0) break
                if (filled == buffer.size) buffer = buffer.copyOf(filled + 1)
                buffer[filled++] = NEW_LINE
            }
            var searchFrom = if (isAtEnd) 0 else filled
            if (!isAtEnd) filled += read
            var lineStart = 0
            while (searchFrom < filled) {
                if (buffer[searchFrom] == NEW_LINE) {
                    val lineEnd = if (searchFrom > lineStart && buffer[searchFrom - 1] == CARRIAGE_RETURN) searchFrom - 1 else searchFrom
                    val test = isWanted
                    if (test == null) {
                        isWanted = onHeader(String(buffer, lineStart, lineEnd - lineStart, Charsets.UTF_8)) ?: return
                    } else if (lineEnd > lineStart && test(buffer, lineStart, lineEnd)) {
                        onLine(String(buffer, lineStart, lineEnd - lineStart, Charsets.UTF_8))
                    }
                    lineStart = searchFrom + 1
                }
                searchFrom++
            }
            // Keep the piece of line still incomplete
            if (lineStart > 0) {
                buffer.copyInto(buffer, 0, lineStart, filled)
                filled -= lineStart
            }
        }
    }

    /** Lines whose field number [column] may be one of [values]: another value passes now and then, one of these always. */
    fun withFieldAmong(column: Int, values: Set<String>): (ByteArray, Int, Int) -> Boolean {
        val marks = BooleanArray(1 shl 16)
        for (value in values) {
            // Alone in its line the value is field 0; quoted, so that a comma inside it does not end it
            val bytes = "\"$value\"".toByteArray(Charsets.UTF_8)
            marks[fieldMark(bytes, 0, bytes.size, 0)] = true
        }
        return { bytes, start, end -> marks[fieldMark(bytes, start, end, column)] }
    }

    /** Quotes and spaces do not count: the same id may come with or without them. */
    private fun fieldMark(bytes: ByteArray, start: Int, end: Int, column: Int): Int {
        var at = start
        var commasLeft = column
        var isQuoted = false
        while (commasLeft > 0 && at < end) {
            val byte = bytes[at++]
            if (byte == QUOTE) isQuoted = !isQuoted else if (byte == COMMA && !isQuoted) commasLeft--
        }
        var hash = 0
        while (at < end) {
            val byte = bytes[at++]
            when {
                byte == QUOTE -> isQuoted = !isQuoted
                byte == COMMA && !isQuoted -> break
                byte != SPACE -> hash = hash * 31 + byte
            }
        }
        return (hash xor (hash ushr 16)) and 0xFFFF
    }
}
