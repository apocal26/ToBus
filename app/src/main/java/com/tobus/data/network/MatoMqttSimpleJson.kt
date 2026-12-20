package com.tobus.data.network

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/**
 * Pure-Kotlin JSON parser and typed field readers used by [MatoMqttPayloadParser].
 * Zero Android dependencies so unit tests can run directly on the JVM (without relying on
 * Android `org.json` stubs).
 *
 * Kept intentionally distinct from [MinimalJsonParser] because [parseNumber] preserves raw
 * numeric tokens as [String] values for multi-format flattening of 5T MQTT payloads in
 * [MatoMqttPayloadParser].
 */
internal class MatoSimpleJsonParser(private val s: String) {
    private var pos = 0

    fun parseValue(depth: Int = 0): Any? {
        if (depth > MAX_DEPTH) return null
        skipWs()
        if (pos >= s.length) return null
        return when (s[pos]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> parseString()
            't', 'f' -> parseBoolean()
            'n' -> parseNull()
            else -> parseNumber()
        }
    }

    private fun parseObject(depth: Int): Map<String, Any?>? {
        if (depth > MAX_DEPTH || pos >= s.length || s[pos] != '{') return null
        pos++
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (pos < s.length && s[pos] == '}') {
            pos++
            return map
        }
        while (pos < s.length) {
            skipWs()
            val key = parseString() ?: return null
            skipWs()
            if (pos >= s.length || s[pos] != ':') return null
            pos++
            val value = parseValue(depth)
            map[key] = value
            skipWs()
            if (pos >= s.length) break
            when (s[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> return null
            }
        }
        return map
    }

    private fun parseArray(depth: Int): List<Any?>? {
        if (depth > MAX_DEPTH || pos >= s.length || s[pos] != '[') return null
        pos++
        val list = ArrayList<Any?>()
        skipWs()
        if (pos < s.length && s[pos] == ']') {
            pos++
            return list
        }
        while (pos < s.length) {
            list.add(parseValue(depth))
            skipWs()
            if (pos >= s.length) break
            when (s[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> return null
            }
        }
        return list
    }

    companion object {
        private const val MAX_DEPTH = 64
    }

    private fun parseString(): String? {
        if (pos >= s.length || s[pos] != '"') return null
        pos++
        val sb = StringBuilder()
        while (pos < s.length) {
            val ch = s[pos++]
            if (ch == '"') return sb.toString()
            if (ch == '\\' && pos < s.length) {
                when (val esc = s[pos++]) {
                    '"', '\\', '/' -> sb.append(esc)
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> if (pos + 4 <= s.length) {
                        val hex = s.substring(pos, pos + 4)
                        hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        pos += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return null
    }

    private fun parseBoolean(): Boolean? {
        return when {
            s.startsWith("true", pos) -> {
                pos += 4
                true
            }
            s.startsWith("false", pos) -> {
                pos += 5
                false
            }
            else -> null
        }
    }

    private fun parseNull(): Any? {
        if (s.startsWith("null", pos)) pos += 4
        return null
    }

    private fun parseNumber(): String? {
        val start = pos
        while (pos < s.length && s[pos] in "0123456789+-.eE") {
            pos++
        }
        return if (pos > start) s.substring(start, pos) else null
    }

    private fun skipWs() {
        while (pos < s.length && s[pos] <= ' ') pos++
    }

    companion object {
        fun readDouble(fields: Map<String, String>, vararg keys: String): Double? {
            for (k in keys) {
                fields[k]?.trim()?.toDoubleOrNull()?.let { return it }
            }
            return null
        }

        fun readInt(fields: Map<String, String>, vararg keys: String): Int? {
            for (k in keys) {
                val raw = fields[k]?.trim() ?: continue
                raw.toIntOrNull()?.let { return it }
                raw.toDoubleOrNull()?.toInt()?.let { return it }
            }
            return null
        }

        fun readString(fields: Map<String, String>, vararg keys: String): String? {
            for (k in keys) {
                val s = fields[k]?.trim()
                if (!s.isNullOrEmpty() && !s.equals("null", ignoreCase = true)) {
                    return s
                }
            }
            return null
        }

        fun parseExplicitTimestampSeconds(fields: Map<String, String>, nowMillis: Long): Long? {
            val nowSec = nowMillis / 1000L
            for (k in listOf("tsi", "timestamp", "ts", "lastupdated", "last_updated", "time", "t")) {
                val rawStr = fields[k]?.trim() ?: continue
                val raw = rawStr.toLongOrNull() ?: rawStr.toDoubleOrNull()?.toLong() ?: continue
                val sec = if (raw > 1_000_000_000_000L) raw / 1000L else raw
                if (sec in 1_600_000_000L..(nowSec + 120L)) return sec
            }
            val iso = readString(fields, "tst", "lastupdate", "last_update", "updatedat", "updated_at")
            if (iso != null) {
                parseIso8601EpochSeconds(iso)
                    ?.takeIf { it in 1_600_000_000L..(nowSec + 120L) }
                    ?.let { return it }
            }
            return null
        }

        private val ISO_8601_REGEX = Regex(
            "^(\\d{4})-(\\d{2})-(\\d{2})[T ](\\d{2}):(\\d{2}):(\\d{2})(?:\\.\\d+)?(?:(Z|z)|([+-])(\\d{2}):?(\\d{2}))$",
        )

        /**
         * API 24-compatible ISO-8601 offset timestamp parser (replaces API 26 `OffsetDateTime.parse`).
         */
        internal fun parseIso8601EpochSeconds(iso: String): Long? {
            val match = ISO_8601_REGEX.matchEntire(iso.trim()) ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            val hour = match.groupValues[4].toIntOrNull() ?: return null
            val minute = match.groupValues[5].toIntOrNull() ?: return null
            val second = match.groupValues[6].toIntOrNull() ?: return null
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..60) {
                return null
            }
            val offsetSec = if (match.groupValues[7].isNotEmpty()) {
                0L
            } else {
                val sign = if (match.groupValues[8] == "-") -1L else 1L
                val offH = match.groupValues[9].toLongOrNull() ?: return null
                val offM = match.groupValues[10].toLongOrNull() ?: return null
                if (offH > 18L || offM > 59L) return null
                sign * (offH * 3600L + offM * 60L)
            }
            val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                isLenient = false
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, second.coerceAtMost(59))
                set(Calendar.MILLISECOND, 0)
            }
            return runCatching { (cal.timeInMillis / 1000L) - offsetSec }.getOrNull()
        }
    }
}
