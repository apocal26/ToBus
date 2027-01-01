// Italian numeric and written date parsers used to determine service alert validity windows.
package com.tobus.data.model.servicealerts

internal val FOUR_DIGIT_YEAR_REGEX = Regex("\\b(20\\d{2})\\b")
private val ITALIAN_NUMERIC_DATE_REGEX = Regex("\\b([0-3]?\\d)[/\\-.]([01]?\\d)[/\\-.](20\\d{2})\\b")
private val ITALIAN_MONTH_DATE_REGEX = Regex(
    "\\b([0-3]?\\d)(?:°|º)?\\s+(gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre)(?:\\s+(20\\d{2}))?\\b",
    RegexOption.IGNORE_CASE,
)

internal fun extractItalianDatesEpochSeconds(text: String): List<Long> {
    val matches = ITALIAN_NUMERIC_DATE_REGEX.findAll(text)
    val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
    val cal = java.util.Calendar.getInstance(romeTz).apply { isLenient = false }
    val out = mutableListOf<Long>()
    for (m in matches) {
        val day = m.groupValues[1].toIntOrNull() ?: continue
        val month = m.groupValues[2].toIntOrNull() ?: continue
        val year = m.groupValues[3].toIntOrNull() ?: continue
        if (day !in 1..31 || month !in 1..12 || year !in 2015..2040) continue
        runCatching {
            cal.clear()
            cal.set(year, month - 1, day, 0, 0, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            out.add(cal.timeInMillis / 1000L)
        }
    }
    return out
}

private val ITALIAN_MONTHS = mapOf(
    "gennaio" to 1,
    "febbraio" to 2,
    "marzo" to 3,
    "aprile" to 4,
    "maggio" to 5,
    "giugno" to 6,
    "luglio" to 7,
    "agosto" to 8,
    "settembre" to 9,
    "ottobre" to 10,
    "novembre" to 11,
    "dicembre" to 12,
)

/**
 * Extracts Italian written dates such as "10 luglio", "7 luglio 2026", "1° maggio".
 * When year is omitted, resolves to the nearest plausible year around [nowEpochSeconds]
 * (preferring the past year if the month is >3 months ahead of now, or next year for Dec -> Jan rollover).
 */
internal fun extractItalianMonthDatesEpochSeconds(text: String, nowEpochSeconds: Long): List<Long> {
    val romeTz = java.util.TimeZone.getTimeZone("Europe/Rome")
    val nowCal = java.util.Calendar.getInstance(romeTz).apply { timeInMillis = nowEpochSeconds * 1000L }
    val nowYear = nowCal.get(java.util.Calendar.YEAR)
    val nowMonth = nowCal.get(java.util.Calendar.MONTH) + 1
    val cal = java.util.Calendar.getInstance(romeTz).apply { isLenient = false }
    val out = mutableListOf<Long>()

    for (m in ITALIAN_MONTH_DATE_REGEX.findAll(text)) {
        val day = m.groupValues[1].toIntOrNull() ?: continue
        val month = ITALIAN_MONTHS[m.groupValues[2].lowercase(java.util.Locale.ITALY)] ?: continue
        if (day !in 1..31) continue
        val explicitYear = m.groupValues[3].toIntOrNull()
        val year = explicitYear ?: when {
            // Year rollover: e.g. now is December and alert says "5 gennaio" -> next year
            nowMonth >= 11 && month <= 2 -> nowYear + 1
            // e.g. now is January and alert says "10 novembre" -> previous year
            nowMonth <= 2 && month >= 10 -> nowYear - 1
            else -> nowYear
        }
        runCatching {
            cal.clear()
            cal.set(year, month - 1, day, 0, 0, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            out.add(cal.timeInMillis / 1000L)
        }
    }
    return out
}
