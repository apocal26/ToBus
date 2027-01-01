// Nullable line-code normalization shared across preferences and configuration backup codecs.
package com.tobus.core

/**
 * Normalizes a persisted/backup line code using [GttIdentifiers.normalizeGttLineCode],
 * returning `null` for blank inputs and keeping the trimmed uppercase input if GTT normalization yields `"?"`.
 */
fun normalizePreferenceLineCode(rawLine: String): String? {
    val raw = rawLine.trim().uppercase()
    if (raw.isEmpty()) return null
    return GttIdentifiers.normalizeGttLineCode(raw)
        .takeIf { it.isNotBlank() && it != "?" } ?: raw
}
