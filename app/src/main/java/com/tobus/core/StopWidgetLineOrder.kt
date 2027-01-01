package com.tobus.core

/**
 * Pure comparator sorting GTT line codes naturally (numeric ascending, then alphanumeric suffix).
 */
internal fun sortStopWidgetLineCodes(lines: Collection<String>): List<String> = lines
    .map { it.trim().uppercase() }
    .filter { it.isNotEmpty() }
    .distinct()
    .sortedWith(
        compareBy<String>(
            { code -> code.takeWhile { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE },
            { it },
        ),
    )
