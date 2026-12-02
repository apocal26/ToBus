package com.example.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

enum class VehicleStopStatus(
    private val itLabel: String,
    private val enLabel: String,
) {
    INCOMING_AT("In arrivo alla fermata", "Arriving at stop"),
    STOPPED_AT("Fermo alla fermata", "At stop"),
    IN_TRANSIT_TO("In transito", "In transit"),
    UNKNOWN("In servizio", "In service");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

enum class VehicleFreshness(
    private val itLabel: String,
    private val enLabel: String,
) {
    LIVE("Segnale live", "Live signal"),
    SLOW("Aggiornamento lento", "Slow update"),
    STALE("Segnale fermo / datato", "Outdated signal");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

@Immutable
data class StopTimePrediction(
    val stopId: String,
    val arrivalEpochSeconds: Long?,
    val departureEpochSeconds: Long?,
    val delaySeconds: Int?,
)

@Immutable
data class TripDelayInfo(
    val tripId: String?,
    val vehicleId: String?,
    val routeId: String?,
    val delaySeconds: Int?,
    val nextStopId: String?,
    val timestampSeconds: Long,
    val stopPredictions: List<StopTimePrediction> = emptyList(),
)

@Immutable
data class AlertTimeRange(
    val startEpochSeconds: Long?,
    val endEpochSeconds: Long?,
)

@Immutable
enum class ServiceAlertCategory(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itFilterLabel: String,
    private val enFilterLabel: String,
    val priority: Int,
) {
    CRITICAL(
        id = "critical",
        itLabel = "Disservizio",
        enLabel = "Disruption",
        itFilterLabel = "Disservizi e scioperi",
        enFilterLabel = "Outages & strikes",
        priority = 5,
    ),
    DISRUPTION(
        id = "disruption",
        itLabel = "Deviazione",
        enLabel = "Detour",
        itFilterLabel = "Deviazioni e lavori",
        enFilterLabel = "Detours & works",
        priority = 4,
    ),
    NOTICE(
        id = "notice",
        itLabel = "Avviso",
        enLabel = "Notice",
        itFilterLabel = "Avvisi e impianti",
        enFilterLabel = "Notices & facilities",
        priority = 3,
    ),
    POSITIVE(
        id = "positive",
        itLabel = "Potenziamento",
        enLabel = "Extra service",
        itFilterLabel = "Potenziamenti",
        enFilterLabel = "Extra service",
        priority = 2,
    ),
    INFO(
        id = "info",
        itLabel = "Info",
        enLabel = "Info",
        itFilterLabel = "Informazioni generali",
        enFilterLabel = "General info",
        priority = 1,
    );

    val label: String
        get() = tr(itLabel, enLabel)

    val filterLabelIt: String
        get() = tr(itFilterLabel, enFilterLabel)

    companion object {
        /**
         * Default categories enabled for favorite-line push notifications:
         * excludes low-urgency general info announcements so users only receive actionable alerts.
         */
        val DEFAULT_NOTIFY_CATEGORIES: Set<ServiceAlertCategory> = setOf(
            CRITICAL,
            DISRUPTION,
            NOTICE,
            POSITIVE,
        )

        fun fromId(id: String?): ServiceAlertCategory =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: INFO
    }
}

fun Collection<ServiceAlertInfo>.highestAlertCategory(): ServiceAlertCategory? =
    maxByOrNull { it.classifyCategory().priority }?.classifyCategory()

@Immutable
data class ServiceAlertInfo(
    val id: String,
    val headerText: String,
    val descriptionText: String,
    val affectedLines: Set<String>,
    val activePeriods: List<AlertTimeRange> = emptyList(),
    val gtfsCause: Int? = null,
    val gtfsEffect: Int? = null,
) {
    /**
     * Keeps ONLY immediate, temporary, or upcoming GTT alerts (roadworks, temporary deviations,
     * matches, events, service boosts, recent changes) starting within [maxHorizonDays] days.
     * Filters out expired alerts and old permanent/standing notices ("sino a nuove comunicazioni",
     * "ripristino percorso", or alerts started weeks/months ago with a lazy 31/12 end date).
     */
    fun isCurrentOrUpcoming(
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        maxHorizonDays: Int = 7,
    ): Boolean {
        val daySec = 86_400L
        val maxStartSec = nowEpochSeconds + maxHorizonDays * daySec
        val maxRecentStartAgeSec = 14L * daySec
        val maxStandingNoticeStartAgeSec = 10L * daySec
        val maxTemporaryDurationSec = 35L * daySec

        val fullText = "$headerText $descriptionText"
        val lowerText = fullText.lowercase(java.util.Locale.ITALY)
        val isIndefiniteOrStandingNotice =
            lowerText.contains("nuove comunicazioni") ||
                lowerText.contains("ripristino percorso") ||
                lowerText.contains("ripristino capolinea") ||
                lowerText.contains("fino al termine") ||
                lowerText.contains("sino al termine") ||
                lowerText.contains("a tempo indeterminato") ||
                lowerText.contains("modifica definitiva")

        if (activePeriods.isNotEmpty()) {
            val matchesPeriod = activePeriods.any { period ->
                val start = period.startEpochSeconds?.takeIf { it > 0L }
                val end = period.endEpochSeconds?.takeIf { it > 0L }

                // 1. Reject already expired periods
                if (end != null && end < nowEpochSeconds) return@any false
                // 2. Reject future events starting more than maxHorizonDays from now
                if (start != null && start > maxStartSec) return@any false

                // 3. Reject old standing/long-term alerts that started long ago
                if (start != null && start < nowEpochSeconds) {
                    val ageSinceStart = nowEpochSeconds - start
                    if (isIndefiniteOrStandingNotice && ageSinceStart > maxStandingNoticeStartAgeSec) {
                        return@any false
                    }
                    if (end == null) {
                        // Open-ended alert: keep only if started very recently (<= 14 days)
                        if (ageSinceStart > maxRecentStartAgeSec) return@any false
                    } else {
                        val totalDuration = end - start
                        // Long-term or end-of-year placeholder (>35 days total): keep only if newly started (<= 10 days)
                        if (totalDuration > maxTemporaryDurationSec && ageSinceStart > maxStandingNoticeStartAgeSec) {
                            return@any false
                        }
                        // Even medium-term works: reject if started >14 days ago unless ending within 5 days
                        if (ageSinceStart > maxRecentStartAgeSec && (end - nowEpochSeconds) > 5L * daySec) {
                            return@any false
                        }
                    }
                }
                true
            }
            if (!matchesPeriod) return false
        }

        // 4. Secondary Italian text-date guard (handles numeric dd/MM/yyyy AND "10 luglio", "7 luglio", etc.)
        val numericDates = extractItalianDatesEpochSeconds(fullText)
        val monthDates = extractItalianMonthDatesEpochSeconds(fullText, nowEpochSeconds)
        val allTextDates = (numericDates + monthDates)

        if (allTextDates.isNotEmpty()) {
            val latestDateEndOfDay = allTextDates.max() + 86_399L
            val earliestDate = allTextDates.min()

            // Every mentioned date is strictly in the past (>1 day ago) and NOT an ongoing short event
            if (latestDateEndOfDay < nowEpochSeconds - daySec) {
                // If it's a "Da 10 luglio e sino a nuove comunicazioni" or >14 days old, drop it!
                if (isIndefiniteOrStandingNotice || latestDateEndOfDay < nowEpochSeconds - maxRecentStartAgeSec) {
                    return false
                }
                if (numericDates.isNotEmpty() && activePeriods.isEmpty()) {
                    return false
                }
            }
            // No active_period and earliest date is beyond our 7-day horizon
            if (activePeriods.isEmpty() && earliestDate > maxStartSec) {
                return false
            }
            // Indefinite notice with an old starting date (>10 days ago) and no recent/upcoming date
            val hasRecentOrUpcomingDate = allTextDates.any { d ->
                d >= nowEpochSeconds - maxStandingNoticeStartAgeSec && d <= maxStartSec
            }
            if (isIndefiniteOrStandingNotice && !hasRecentOrUpcomingDate) {
                return false
            }
        } else if (activePeriods.isEmpty()) {
            // No active_period and no parseable date: reject old past years or undated standing notices
            if (isIndefiniteOrStandingNotice) return false
            val calYear = java.util.Calendar.getInstance().apply {
                timeInMillis = nowEpochSeconds * 1000L
            }.get(java.util.Calendar.YEAR)
            val years = FOUR_DIGIT_YEAR_REGEX
                .findAll(fullText)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toList()
            if (years.isNotEmpty() && years.max() < calYear) return false
        }
        return true
    }

    fun isActiveNow(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): Boolean {
        if (activePeriods.isEmpty()) return true
        return activePeriods.any { p ->
            val s = p.startEpochSeconds?.takeIf { it > 0L }
            val e = p.endEpochSeconds?.takeIf { it > 0L }
            (s == null || s <= nowEpochSeconds) && (e == null || e >= nowEpochSeconds)
        }
    }

    fun earliestRelevantStartSeconds(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): Long {
        if (isActiveNow(nowEpochSeconds)) {
            // Among active alerts, rank most recently started first (smaller negative value = more recent)
            val activeStart = activePeriods
                .mapNotNull { it.startEpochSeconds?.takeIf { s -> s in 1L..nowEpochSeconds } }
                .maxOrNull() ?: 0L
            return -activeStart
        }
        return activePeriods
            .mapNotNull { it.startEpochSeconds?.takeIf { s -> s > nowEpochSeconds } }
            .minOrNull() ?: Long.MAX_VALUE
    }

    fun validityLabel(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): String? {
        if (activePeriods.isEmpty()) return tr("Attivo ora", "Active now")
        val fmt = java.text.SimpleDateFormat("dd/MM", AppLocale.currentLocale())
        val activeNowPeriod = activePeriods.firstOrNull { p ->
            val s = p.startEpochSeconds?.takeIf { it > 0L }
            val e = p.endEpochSeconds?.takeIf { it > 0L }
            (s == null || s <= nowEpochSeconds) && (e == null || e >= nowEpochSeconds)
        }
        if (activeNowPeriod != null) {
            val end = activeNowPeriod.endEpochSeconds?.takeIf { it > 0L }
            return if (end != null && end - nowEpochSeconds <= 21L * 86_400L) {
                val dateStr = fmt.format(java.util.Date(end * 1000L))
                tr("Attivo · fino al $dateStr", "Active · until $dateStr")
            } else {
                tr("Attivo ora", "Active now")
            }
        }
        val nextStart = activePeriods
            .mapNotNull { it.startEpochSeconds?.takeIf { s -> s > nowEpochSeconds } }
            .minOrNull()
        return if (nextStart != null) {
            val dateStr = fmt.format(java.util.Date(nextStart * 1000L))
            tr("Dal $dateStr", "From $dateStr")
        } else {
            null
        }
    }

    /**
     * Classifies a GTT service alert into a clear semantic severity/positivity tier using both
     * GTFS-RT cause/effect metadata (when present) and Italian GTT notice phrasing:
     * - [ServiceAlertCategory.CRITICAL]: strikes, full line/service suspensions, station closures
     * - [ServiceAlertCategory.DISRUPTION]: detours, roadworks, suppressed/moved stops, delays, replacement buses
     * - [ServiceAlertCategory.NOTICE]: facility/accessibility issues (elevators, escalators, ticket machines, minor warnings)
     * - [ServiceAlertCategory.POSITIVE]: extra buses/trains, service boosts, extended hours, reopenings
     * - [ServiceAlertCategory.INFO]: general announcements, timetables, fares, informational notices
     */
    fun classifyCategory(): ServiceAlertCategory {
        val text = "$headerText $descriptionText".lowercase(java.util.Locale.ITALY)

        val isFacilityOrAccessibility = FACILITY_KEYWORDS.any { text.contains(it) }
        val hasHardCritical = gtfsCause == GTFS_CAUSE_STRIKE ||
            CRITICAL_KEYWORDS.any { text.contains(it) }
        val isSingleVehicleOrCrowding = isSingleVehicleOrCrowdingNotice(text)
        val hasDisruption = DISRUPTION_KEYWORDS.any { text.contains(it) }
        val hasPositiveBoost = gtfsEffect == GTFS_EFFECT_ADDITIONAL_SERVICE ||
            POSITIVE_BOOST_KEYWORDS.any { text.contains(it) }
        val hasPositiveRestore = POSITIVE_RESTORE_KEYWORDS.any { text.contains(it) }
        val hasNegativeFacilityPhrase = NEGATIVE_FACILITY_KEYWORDS.any { text.contains(it) }

        // 1. Elevators, escalators, ticket machines, parking: highlight warmly in Amber (or Green on reopening),
        //    never as a red line-outage alarm unless there is also an actual strike/line suspension.
        if (isFacilityOrAccessibility && !hasHardCritical) {
            return if (hasPositiveRestore && !hasNegativeFacilityPhrase) {
                ServiceAlertCategory.POSITIVE
            } else {
                ServiceAlertCategory.NOTICE
            }
        }

        // 2. Single-vehicle capacity/crowding notices (even when GTFS-RT sets NO_SERVICE) are general info,
        //    never red line suspensions/strikes.
        if (isSingleVehicleOrCrowding && !hasHardCritical) {
            return ServiceAlertCategory.INFO
        }

        // 3. Strikes, full line/station suspensions, severe service halts -> Red
        if (hasHardCritical || (gtfsEffect == GTFS_EFFECT_NO_SERVICE && !hasPositiveBoost)) {
            return ServiceAlertCategory.CRITICAL
        }

        // 4. Service boosts, extra buses/trains, extended hours (when not paired with a diversion/closure) -> Emerald
        if (hasPositiveBoost && !hasDisruption) {
            return ServiceAlertCategory.POSITIVE
        }

        // 5. Diversions, roadworks, moved/suppressed stops, replacement buses, delays -> Orange
        if (hasDisruption ||
            gtfsEffect == GTFS_EFFECT_DETOUR ||
            gtfsEffect == GTFS_EFFECT_REDUCED_SERVICE ||
            gtfsEffect == GTFS_EFFECT_SIGNIFICANT_DELAYS ||
            gtfsEffect == GTFS_EFFECT_STOP_MOVED ||
            gtfsEffect == GTFS_EFFECT_MODIFIED_SERVICE
        ) {
            return ServiceAlertCategory.DISRUPTION
        }

        // 6. Reopenings and restorations to normal service -> Emerald
        if (hasPositiveRestore) {
            return ServiceAlertCategory.POSITIVE
        }

        // 7. Accessibility issues or minor operational notices -> Amber
        if (gtfsEffect == GTFS_EFFECT_ACCESSIBILITY_ISSUE ||
            NOTICE_KEYWORDS.any { text.contains(it) }
        ) {
            return ServiceAlertCategory.NOTICE
        }

        // 8. General informational communications -> Cyan
        return ServiceAlertCategory.INFO
    }

    companion object {
        private const val GTFS_CAUSE_STRIKE = 3
        private const val GTFS_EFFECT_NO_SERVICE = 1
        private const val GTFS_EFFECT_REDUCED_SERVICE = 2
        private const val GTFS_EFFECT_SIGNIFICANT_DELAYS = 3
        private const val GTFS_EFFECT_DETOUR = 4
        private const val GTFS_EFFECT_ADDITIONAL_SERVICE = 5
        private const val GTFS_EFFECT_MODIFIED_SERVICE = 6
        private const val GTFS_EFFECT_STOP_MOVED = 9
        private const val GTFS_EFFECT_ACCESSIBILITY_ISSUE = 11

        private val SINGLE_VEHICLE_REF_REGEX = Regex(
            pattern = "\\b(?:sul|sulla|del|della|il|la)?\\s*(?:mezzo|vettura|bus|autobus|tram|treno)\\s*(?:n\\.?\\s*)?#?\\d{2,5}\\b",
            option = RegexOption.IGNORE_CASE,
        )

        private val CROWDING_CAPACITY_KEYWORDS = listOf(
            "capacità",
            "capacita",
            "capienza",
            "posti disponibili",
            "salita a bordo",
            "sovraffollament",
            "affollament",
        )

        private fun isSingleVehicleOrCrowdingNotice(lowerText: String): Boolean {
            if (CROWDING_CAPACITY_KEYWORDS.any { lowerText.contains(it) }) return true
            return SINGLE_VEHICLE_REF_REGEX.containsMatchIn(lowerText)
        }

        private val FACILITY_KEYWORDS = listOf(
            "ascensor",
            "scala mobile",
            "scale mobili",
            "montascale",
            "accessibilit",
            "emettitric",
            "biglietteria",
            "parcheggio",
            "validatric",
            "obliteratric",
            "tornell",
            "pedana",
        )

        private val NEGATIVE_FACILITY_KEYWORDS = listOf(
            "fuori servizio",
            "non funzionant",
            "non disponibil",
            "guast",
            "chius",
            "sospes",
            "interrott",
            "manutenzione",
        )

        private val CRITICAL_KEYWORDS = listOf(
            "sciopero",
            "interruzione del servizio",
            "interruzione servizio",
            "servizio interrotto",
            "servizio sospeso",
            "linea sospesa",
            "linee sospese",
            "circolazione sospesa",
            "sospensione del servizio",
            "sospensione servizio",
            "sospensione linea",
            "tratta interrotta",
            "interruzione linea",
            "blocco della circolazione",
            "blocco circolazione",
            "non circola",
            "non effettua servizio",
            "chiusura totale",
            "stazione chiusa",
            "stazioni chiuse",
            "chiusura stazione",
            "chiusura della stazione",
            "chiusura anticipata della metro",
            "chiusura anticipata metropolitana",
        )

        private val DISRUPTION_KEYWORDS = listOf(
            "deviazion",
            "deviat",
            "percorso deviato",
            "variazione di percorso",
            "variazione percorso",
            "modifica di percorso",
            "modifica percorso",
            "lavori",
            "cantiere",
            "cantieri",
            "chiusura al traffico",
            "chiusura stradale",
            "strada chiusa",
            "via chiusa",
            "corso chiuso",
            "piazza chiusa",
            "fermata soppressa",
            "fermate soppresse",
            "fermata sospesa",
            "fermate sospese",
            "fermata spostata",
            "fermate spostate",
            "spostamento fermata",
            "spostamento capolinea",
            "capolinea spostato",
            "soppressione fermata",
            "servizio sostitutivo",
            "bus sostitutiv",
            "riduzione del servizio",
            "rallentament",
            "ritard",
            "percorso limitato",
            "limitata a ",
            "limitato a ",
            "non effettua la fermata",
            "non effettua le fermate",
            "salta la fermata",
        )

        private val POSITIVE_BOOST_KEYWORDS = listOf(
            "potenziament",
            "potenziat",
            "intensificazion",
            "intensificat",
            "aumento delle corse",
            "aumento corse",
            "aumento dei mezzi",
            "aumento dei bus",
            "aumento dei pullman",
            "più corse",
            "piu corse",
            "più bus",
            "piu bus",
            "più mezzi",
            "piu mezzi",
            "più pullman",
            "piu pullman",
            "più treni",
            "piu treni",
            "corse aggiuntive",
            "corse straordinarie",
            "corse supplementari",
            "servizio potenziato",
            "servizio straordinario",
            "servizio rafforzato",
            "rafforzamento",
            "prolungamento orario",
            "prolungamento dell'orario",
            "orario prolungato",
            "apertura straordinaria",
            "navetta gratuita",
            "navetta dedicata",
            "nuova fermata",
            "nuove fermate",
            "nuovo collegamento",
            "trasporto gratuito",
            "viaggiare gratis",
        )

        private val POSITIVE_RESTORE_KEYWORDS = listOf(
            "riapertura",
            "riattivazione",
            "riattivato",
            "riattivata",
            "torna regolare",
            "torna in funzione",
            "tornato in funzione",
            "servizio regolare",
            "ripristino del servizio",
            "nuovamente attiva",
            "nuovamente attivo",
            "nuovamente funzionante",
        )

        private val NOTICE_KEYWORDS = listOf(
            "fuori servizio",
            "temporaneamente non disponibil",
            "non funzionant",
            "guast",
            "manutenzione",
            "uscita chiusa",
            "ingresso chiuso",
            "accesso chiuso",
            "variazione orario",
            "modifica orario",
            "orario ridotto",
        )
    }
}

private val FOUR_DIGIT_YEAR_REGEX = Regex("\\b(20\\d{2})\\b")
private val ITALIAN_NUMERIC_DATE_REGEX = Regex("\\b([0-3]?\\d)[/\\-.]([01]?\\d)[/\\-.](20\\d{2})\\b")
private val ITALIAN_MONTH_DATE_REGEX = Regex(
    "\\b([0-3]?\\d)(?:°|º)?\\s+(gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre)(?:\\s+(20\\d{2}))?\\b",
    RegexOption.IGNORE_CASE,
)
private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")
private val TAIL_TO_PARENS_REGEX = Regex("\\s*\\(TO\\)\\s*$", RegexOption.IGNORE_CASE)
private val FERMATA_PREFIX_REGEX = Regex("^Fermata\\s+\\d+\\s*[-–:]\\s*", RegexOption.IGNORE_CASE)
private val NUMERIC_PREFIX_REGEX = Regex("^#?\\d{2,5}\\s*[-–:]\\s*")
private val LINEA_ARROW_PREFIX_REGEX = Regex("^Linea\\s+[A-Za-z0-9/]+\\s*(?:->|→)\\s*", RegexOption.IGNORE_CASE)

private fun extractItalianDatesEpochSeconds(text: String): List<Long> {
    val matches = ITALIAN_NUMERIC_DATE_REGEX.findAll(text)
    val cal = java.util.Calendar.getInstance()
    val out = mutableListOf<Long>()
    for (m in matches) {
        val day = m.groupValues[1].toIntOrNull() ?: continue
        val month = m.groupValues[2].toIntOrNull() ?: continue
        val year = m.groupValues[3].toIntOrNull() ?: continue
        if (day !in 1..31 || month !in 1..12 || year !in 2015..2040) continue
        cal.set(year, month - 1, day, 0, 0, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        out.add(cal.timeInMillis / 1000L)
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
private fun extractItalianMonthDatesEpochSeconds(text: String, nowEpochSeconds: Long): List<Long> {
    val nowCal = java.util.Calendar.getInstance().apply { timeInMillis = nowEpochSeconds * 1000L }
    val nowYear = nowCal.get(java.util.Calendar.YEAR)
    val nowMonth = nowCal.get(java.util.Calendar.MONTH) + 1
    val cal = java.util.Calendar.getInstance()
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
        cal.set(year, month - 1, day, 0, 0, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        out.add(cal.timeInMillis / 1000L)
    }
    return out
}

@Immutable
data class DataSourceStatus(
    val id: String,
    val name: String,
    val isOnline: Boolean,
    val latencyMs: Long,
    val itemCount: Int,
    val detail: String,
)

@Immutable
data class BusVehicle(
    val entityId: String,
    val vehicleId: String,
    val label: String,
    val rawRouteId: String,
    val lineCode: String,
    val tripId: String?,
    val directionId: Int?,
    val latitude: Double,
    val longitude: Double,
    val bearing: Float?,
    val speedKmh: Float?,
    val timestampSeconds: Long,
    val stopId: String?,
    val status: VehicleStopStatus,
    val sourceName: String = "GTT GTFS-RT",
    val contributingSources: Set<String> = setOf("GTT GTFS-RT"),
    val delaySeconds: Int? = null,
    val nextStopId: String? = null,
    val lastMovedAtMillis: Long? = null,
    val stationarySinceMillis: Long? = null,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
    val isMqttRetained: Boolean = false,
    val hasExplicitTimestamp: Boolean = true,
    val isHoldover: Boolean = false,
) {
    /**
     * Exact age in seconds since the bus's onboard GPS last emitted this position.
     * Falls back to null if GPS timestamp is missing (0).
     */
    fun gpsAgeSeconds(nowMillis: Long): Long? {
        if (timestampSeconds <= 0L) return null
        return ((nowMillis / 1000L) - timestampSeconds).coerceAtLeast(0L)
    }

    /**
     * Returns only genuine GPS position feed names (excluding schedule/delay enrichers such as
     * `TripUpdates` or disk-cache tags so non-GPS metadata can never mask a single-source phantom).
     */
    fun gpsSourceNames(): Set<String> {
        val raw = if (contributingSources.isNotEmpty()) contributingSources else setOf(sourceName)
        return raw.filterTo(LinkedHashSet(raw.size)) { src ->
            !src.equals("TripUpdates", ignoreCase = true) &&
                !src.equals("Cache", ignoreCase = true)
        }
    }

    /**
     * True when at least one official GTFS-RT vehicle position feed (`GTT Ufficiale` or
     * `BusOne Proxy`) corroborated this vehicle on its current line.
     */
    fun hasOfficialGtfsCorroboration(): Boolean {
        val sources = gpsSourceNames()
        if (sources.any {
                it.equals("GTT Ufficiale", ignoreCase = true) ||
                    it.equals("BusOne Proxy", ignoreCase = true)
            }
        ) {
            return true
        }
        return sourceName.equals("GTT Ufficiale", ignoreCase = true) ||
            sourceName.equals("BusOne Proxy", ignoreCase = true)
    }

    /**
     * True when coordinates have genuinely progressed between distinct observations within
     * [windowSeconds] and the vehicle is not currently parked at a stationary anchor.
     */
    fun hasRecentPhysicalMovement(nowMillis: Long, windowSeconds: Long = 240L): Boolean {
        if (stationarySinceMillis != null) return false
        val movedAt = lastMovedAtMillis ?: return false
        val sinceMoveSec = ((nowMillis - movedAt) / 1000L).coerceAtLeast(0L)
        return sinceMoveSec < windowSeconds
    }

    fun freshness(nowMillis: Long): VehicleFreshness {
        val age = gpsAgeSeconds(nowMillis) ?: return VehicleFreshness.SLOW
        if (hasRecentPhysicalMovement(nowMillis) && age > 45L) {
            return VehicleFreshness.SLOW
        }
        return when {
            age <= 45L -> VehicleFreshness.LIVE
            age <= 240L -> VehicleFreshness.SLOW
            else -> VehicleFreshness.STALE
        }
    }

    /**
     * True when this vehicle operates on a Turin GTT tramway line or carries a tram fleet serial.
     */
    fun isTram(): Boolean =
        isTurinTramLine(lineCode) || GttFleetAnalyzer.isTramFleetNumber(label)
}

@Immutable
data class TransitStop(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val directionId: Int,
    val sequence: Int = 0,
) {
    val displayCode: String
        get() = stopCode.ifBlank { stopId }
}

@Immutable
data class FavoriteStop(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val lineCode: String,
    val directionId: Int,
    val terminusName: String? = null,
) {
    val displayCode: String
        get() = stopCode.ifBlank { stopId }

    fun toTransitStop(): TransitStop = TransitStop(
        stopId = stopId,
        stopCode = stopCode,
        name = name,
        lat = lat,
        lon = lon,
        directionId = directionId,
    )
}

@Immutable
data class StopArrival(
    val lineCode: String,
    val headsign: String,
    val arrivalEpochSeconds: Long,
    val isRealtime: Boolean,
    val delaySeconds: Int? = null,
    val vehicleId: String? = null,
    val tripId: String? = null,
    val sourceLabel: String = "GTT Live",
) {
    fun minutesUntil(nowMillis: Long): Int {
        val diffMs = (arrivalEpochSeconds * 1000L) - nowMillis
        return (diffMs / 60_000L).toInt()
    }
}

@Immutable
data class RoutePattern(
    val id: String,
    val name: String,
    val directionId: Int,
    val segments: List<List<GeoPoint>>,
    val stops: List<TransitStop> = emptyList(),
) {
    val points: List<GeoPoint>
        get() = segments.flatten()

    /**
     * Returns the real human-readable terminus (capolinea) stop name for this direction.
     * Prefers the actual final stop name of the route (e.g. "Siccardi Cap", "Allamano Cap")
     * whenever the pattern has its ordered stop sequence, avoiding overly generic zone headsigns
     * like "Centro" or "Torino".
     */
    fun terminusName(): String? {
        val lastStop = if (stops.size >= 2) {
            stops.lastOrNull()?.name?.trim()
                ?.takeIf { it.isNotBlank() && !it.all { ch -> ch.isDigit() || ch == '#' } }
        } else {
            null
        }
        if (lastStop != null) {
            return shortTurinPlaceName(lastStop)
        }

        val rawName = name.trim()
        val cleanedHeadsign = rawName
            .substringAfter(" to ", rawName)
            .substringAfter(" -> ", rawName)
            .replace(TAIL_TO_PARENS_REGEX, "")
            .trim()
        val isGeneric = cleanedHeadsign.isBlank() ||
            cleanedHeadsign.startsWith("Linea ", ignoreCase = true) ||
            cleanedHeadsign.contains(" - ") ||
            cleanedHeadsign.length <= 2
        val chosen = if (!isGeneric) {
            cleanedHeadsign
        } else {
            stops.lastOrNull()?.name?.trim().orEmpty()
        }
        return chosen.takeIf { it.isNotBlank() }?.let(::shortTurinPlaceName)
    }
}

/**
 * Returns true when a direction/headsign label is too generic (e.g. "Centro", "Torino", "Linea 5")
 * to tell a commuter the actual terminus stop name (such as "Siccardi Cap").
 */
private val GENERIC_DIRECTION_ZONES = setOf(
    "centro",
    "torino",
    "torino centro",
    "nord",
    "sud",
    "est",
    "ovest",
    "andata",
    "ritorno",
    "circolare",
    "mirafiori",
    "mirafiori nord",
    "mirafiori sud",
    "grugliasco",
    "collegno",
    "orbassano",
    "moncalieri",
    "nichelino",
    "venaria",
    "settimo",
    "rivoli",
    "beinasco",
    "san mauro",
)

fun isGenericDirectionLabel(raw: String?): Boolean {
    val cleaned = raw?.trim()?.replace(WHITESPACE_COLLAPSE_REGEX, " ")?.lowercase(java.util.Locale.ITALY)
        ?: return true
    if (cleaned.isEmpty() || cleaned == "?" || cleaned.startsWith("linea ")) return true
    return cleaned in GENERIC_DIRECTION_ZONES
}

enum class TransitLineMode {
    BUS,
    TRAM,
    METRO,
}

/**
 * Canonical Turin GTT tramway lines (regular and barrata routes).
 * Note: night/bus variants like 10N, 13+ and 13N are intentionally excluded because operated by bus.
 */
val TURIN_TRAM_LINE_CODES: Set<String> = setOf(
    "3", "3B",
    "4", "4B",
    "7",
    "9", "9B",
    "10", "10B",
    "13", "13B",
    "15", "15B",
    "16", "16CS", "16CD",
)

fun isTurinTramLine(lineCode: String?): Boolean {
    val raw = lineCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val normalized = com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw)
    return normalized in TURIN_TRAM_LINE_CODES
}

fun isTurinMetroLine(lineCode: String?): Boolean {
    val raw = lineCode?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return com.example.data.network.GtfsRtProtobufParser.normalizeGttLineCode(raw) ==
        com.example.data.network.GtfsRtProtobufParser.LINE_CODE_METRO
}

fun transitLineMode(lineCode: String?): TransitLineMode = when {
    isTurinMetroLine(lineCode) -> TransitLineMode.METRO
    isTurinTramLine(lineCode) -> TransitLineMode.TRAM
    else -> TransitLineMode.BUS
}

/**
 * Formats ALL-CAPS Turin GTT stop/terminus labels into clean readable Title Case
 * while preserving abbreviations like FS, GTT, M1 and already mixed-case names.
 */
private val TURIN_KEEP_UPPER = setOf(
    "FS", "GTT", "M1", "TO",
    "II", "III", "IV", "VI", "VII", "VIII", "IX",
    "XI", "XII", "XIV", "XV", "XVI", "XVII", "XVIII", "XIX",
    "XX", "XXI", "XXII", "XXIII", "XXIV", "XXV",
)
private val TURIN_SMALL_WORDS = setOf("di", "da", "del", "della", "delle", "dei", "degli", "dello", "in", "su", "per", "a", "e", "al", "alla", "alle", "ai")
private val TURIN_ITALIAN_ABBR = mapOf(
    "p.za" to "P.za",
    "c.so" to "C.so",
    "l.go" to "L.go",
    "v.le" to "V.le",
    "s.ta" to "S.ta",
)

fun formatTurinLabel(raw: String): String {
    val trimmed = raw.trim().replace(WHITESPACE_COLLAPSE_REGEX, " ")
    if (trimmed.isEmpty()) return trimmed
    if (trimmed.contains(',')) {
        val formattedParts = trimmed.split(",")
            .map { formatTurinLabel(it) }
            .filter { it.isNotEmpty() }
        if (formattedParts.isNotEmpty()) {
            return formattedParts.joinToString(", ")
        }
    }
    val hasLower = trimmed.any { it.isLowerCase() }
    if (hasLower) return trimmed

    return trimmed.split(" ").mapIndexed { idx, token ->
        val lower = token.lowercase()
        when {
            lower in TURIN_ITALIAN_ABBR -> TURIN_ITALIAN_ABBR.getValue(lower)
            token in TURIN_KEEP_UPPER -> token
            idx > 0 && lower in TURIN_SMALL_WORDS -> lower
            else -> {
                // Handle apostrophes (e.g., D'AZEGLIO -> D'Azeglio, L'UNIONE -> L'Unione) and slashes/hyphens
                val sb = StringBuilder(lower.length)
                var capNext = true
                for (ch in lower) {
                    if (capNext && ch.isLetter()) {
                        sb.append(ch.titlecaseChar())
                        capNext = false
                    } else {
                        sb.append(ch)
                        if (ch == '\'' || ch == '-' || ch == '/' || ch == '.') {
                            capNext = true
                        }
                    }
                }
                sb.toString()
            }
        }
    }.joinToString(" ")
}

/**
 * Cleans non-essential boilerplate from Turin GTT stop/terminus names while ALWAYS preserving
 * the exact recognizable stop/capolinea name:
 * - "SICCARDI CAP" -> "Siccardi Cap" (keeps "Cap"!)
 * - "Fermata 3284 - POLITECNICO" -> "Politecnico"
 * - "CENTRO, Via Siccardi" -> "Via Siccardi" (never discards the street to show generic "Centro")
 * - "TORINO, Piazza Arbarello" -> "Piazza Arbarello"
 * - "MIRAFIORI NORD, Via Allason" -> "Mirafiori Nord, Via Allason"
 */
fun shortTurinPlaceName(raw: String): String {
    val stripped = raw.trim()
        .replace(FERMATA_PREFIX_REGEX, "")
        .replace(NUMERIC_PREFIX_REGEX, "")
        .replace(LINEA_ARROW_PREFIX_REGEX, "")
        .replace(TAIL_TO_PARENS_REGEX, "")
        .trim()
    val formatted = formatTurinLabel(stripped)
    val commaIdx = formatted.indexOf(',')
    if (commaIdx > 0) {
        val left = formatted.substring(0, commaIdx).trim()
        val right = formatted.substring(commaIdx + 1).trim()
        val leftLower = left.lowercase(java.util.Locale.ITALY)
        if (right.length >= 3 && (leftLower == "torino" || leftLower == "centro" || leftLower == "torino centro")) {
            return right
        }
    }
    return formatted
}

@Immutable
data class LineSummary(
    val lineCode: String,
    val rawRouteIds: Set<String>,
    val activeVehicleCount: Int,
)

@Immutable
data class StopSearchEntry(
    val stopId: String,
    val stopCode: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val lines: List<String> = emptyList(),
    val headsigns: List<String> = emptyList(),
) {
    // Pre-computed display & lowercase search fields (allocated once on background thread
    // when the stop index loads -> zero regexes & zero string allocations during scroll/search).
    val displayName: String = shortTurinPlaceName(name)
    val headsignSummary: String? = headsigns.take(2).joinToString(" · ").takeIf { it.isNotBlank() }
    internal val searchCodeLower: String = stopCode.lowercase(java.util.Locale.ITALY)
    internal val searchIdLower: String = stopId.lowercase(java.util.Locale.ITALY)
    internal val searchNameLower: String = name.lowercase(java.util.Locale.ITALY)
    internal val searchHeadLower: String = headsigns.joinToString(" ").lowercase(java.util.Locale.ITALY)
    internal val searchLinesLower: List<String> = lines.map { it.lowercase(java.util.Locale.ITALY) }
    internal val searchLinesUpper: List<String> = lines.map { it.trim().uppercase().replace(" ", "") }

    fun toTransitStop(directionId: Int = 0): TransitStop = TransitStop(
        stopId = stopId,
        stopCode = stopCode.ifBlank { stopId },
        name = name,
        lat = lat,
        lon = lon,
        directionId = directionId,
        sequence = 0,
    )
}

enum class GttOutageKind(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
) {
    SERVERS_UNREACHABLE("servers_unreachable", "Server GTT irraggiungibili", "GTT servers unreachable"),
    CITYWIDE_STALE_FEED("citywide_stale_feed", "Dati GTT non aggiornati", "Outdated GTT feed"),
    CITYWIDE_FROZEN_FLEET("citywide_frozen_fleet", "GPS fermi su tutta la rete", "Network-wide frozen GPS");

    val labelIt: String
        get() = tr(itLabel, enLabel)
}

@Immutable
data class GttDataOutageReport(
    val kind: GttOutageKind,
    val title: String,
    val detail: String,
    val detectedAtMillis: Long,
    val isSimulated: Boolean = false,
) {
    val stableKey: String
        get() = "${kind.id}:${if (isSimulated) "sim" else "live"}"
}

data class LiveFeedSnapshot(
    val feedTimestampSeconds: Long,
    val fetchedAtMillis: Long,
    val allVehicles: List<BusVehicle>,
    val availableLines: List<LineSummary>,
    val sourceStatuses: List<DataSourceStatus> = emptyList(),
    val alerts: List<ServiceAlertInfo> = emptyList(),
    val outageReport: GttDataOutageReport? = null,
    val healthyOfficialGtfsOnline: Boolean = false,
)

enum class MapStyle(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itSubtitle: String,
    private val enSubtitle: String,
    val isDark: Boolean,
) {
    DARK(
        id = "dark",
        itLabel = "Scuro",
        enLabel = "Dark",
        itSubtitle = "Contrasto scuro OLED",
        enSubtitle = "OLED dark contrast",
        isDark = true,
    ),
    POSITRON(
        id = "positron",
        itLabel = "Chiaro",
        enLabel = "Light",
        itSubtitle = "Minimalista morbido",
        enSubtitle = "Soft minimal",
        isDark = false,
    ),
    VOYAGER(
        id = "voyager",
        itLabel = "Classico",
        enLabel = "Classic",
        itSubtitle = "Vettoriale a colori",
        enSubtitle = "Full-color vector",
        isDark = false,
    ),
    SATELLITE(
        id = "satellite",
        itLabel = "Satellite",
        enLabel = "Satellite",
        itSubtitle = "Vista aerea ibrida HD",
        enSubtitle = "HD hybrid aerial view",
        isDark = true,
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val subtitleIt: String
        get() = tr(itSubtitle, enSubtitle)

    companion object {
        fun fromId(id: String?): MapStyle = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class WidgetCameraMode(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itDescription: String,
    private val enDescription: String,
) {
    AUTO_FIT_BUSES(
        id = "auto_fit",
        itLabel = "Tutta la linea",
        enLabel = "Whole line",
        itDescription = "Inquadra l'intero percorso e tutti i mezzi attivi",
        enDescription = "Frames the entire route and all active vehicles",
    ),
    AROUND_FAVORITE_STOP(
        id = "around_stop",
        itLabel = "Intorno alla mia fermata",
        enLabel = "Around my stop",
        itDescription = "Centra sulla tua fermata preferita mostrando i mezzi in arrivo",
        enDescription = "Centers on your favorite stop showing approaching vehicles",
    ),
    AROUND_ME(
        id = "around_me",
        itLabel = "Intorno a me",
        enLabel = "Around me",
        itDescription = "Segue la tua zona a Torino con ampio raggio di avvicinamento",
        enDescription = "Centers on your area in Turin with a wide approach range",
    ),
    FIXED_AREA(
        id = "fixed_area",
        itLabel = "Area fissa personalizzata",
        enLabel = "Custom fixed area",
        itDescription = "Usa l'inquadratura salvata manualmente dalla mappa",
        enDescription = "Uses the framing manually saved from the map",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val descriptionIt: String
        get() = tr(itDescription, enDescription)

    val supportsFramingRadius: Boolean
        get() = this == AROUND_FAVORITE_STOP || this == AROUND_ME

    companion object {
        fun fromId(id: String?): WidgetCameraMode =
            entries.firstOrNull { it.id == id } ?: AUTO_FIT_BUSES
    }
}

enum class WidgetFramingRadius(
    val id: String,
    val radiusMeters: Double,
    private val itLabel: String,
    private val enLabel: String,
    private val itHint: String,
    private val enHint: String,
) {
    COMPACT(
        id = "compact",
        radiusMeters = 1_500.0,
        itLabel = "1,5 km",
        enLabel = "1.5 km",
        itHint = "Quartiere · mezzi a ~5–9 min",
        enHint = "Neighborhood · vehicles ~5–9 min away",
    ),
    BALANCED(
        id = "balanced",
        radiusMeters = 2_500.0,
        itLabel = "2,5 km",
        enLabel = "2.5 km",
        itHint = "Equilibrato · mezzi a ~8–15 min",
        enHint = "Balanced · vehicles ~8–15 min away",
    ),
    WIDE(
        id = "wide",
        radiusMeters = 4_000.0,
        itLabel = "4 km",
        enLabel = "4 km",
        itHint = "Ampio · tratta estesa ~14–22 min",
        enHint = "Wide · extended corridor ~14–22 min",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val hintIt: String
        get() = tr(itHint, enHint)

    companion object {
        fun fromId(id: String?): WidgetFramingRadius =
            entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class WidgetDirectionFilter(
    val id: String,
    val directionId: Int?,
    private val itLabel: String,
    private val enLabel: String,
) {
    BOTH(
        id = "both",
        directionId = null,
        itLabel = "Entrambe",
        enLabel = "Both",
    ),
    DIR_0(
        id = "dir_0",
        directionId = 0,
        itLabel = "Direzione 1",
        enLabel = "Direction 1",
    ),
    DIR_1(
        id = "dir_1",
        directionId = 1,
        itLabel = "Direzione 2",
        enLabel = "Direction 2",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromId(id: String?): WidgetDirectionFilter =
            entries.firstOrNull { it.id == id } ?: BOTH

        fun fromDirectionId(directionId: Int?): WidgetDirectionFilter = when (directionId) {
            0 -> DIR_0
            1 -> DIR_1
            else -> BOTH
        }
    }
}

@Immutable
data class WidgetMapConfig(
    val lineCode: String = "",
    val directionFilter: WidgetDirectionFilter = WidgetDirectionFilter.BOTH,
    val cameraMode: WidgetCameraMode? = null,
    val framingRadius: WidgetFramingRadius? = null,
    val anchorStopId: String? = null,
)

enum class RefreshInterval(
    val minutes: Int,
    private val itLabel: String,
    private val enLabel: String,
) {
    MANUAL(0, "Manuale", "Manual"),
    MIN_2(2, "2 min", "2 min"),
    MIN_5(5, "5 min", "5 min"),
    MIN_15(15, "15 min", "15 min");

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromMinutes(minutes: Int): RefreshInterval =
            entries.firstOrNull { it.minutes == minutes } ?: MIN_5
    }
}

enum class DataSourceMode(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    private val itShortLabel: String,
    private val enShortLabel: String,
    private val itDescription: String,
    private val enDescription: String,
) {
    AUTO(
        id = "auto",
        itLabel = "Automatico",
        enLabel = "Automatic",
        itShortLabel = "Auto",
        enShortLabel = "Auto",
        itDescription = "Combina MaTO Live, GTT e BusOne con fallback automatico se i GPS si bloccano",
        enDescription = "Merges MaTO Live, GTT, and BusOne with automatic fallback if GPS stalls",
    ),
    MATO_LIVE(
        id = "mato_live",
        itLabel = "MaTO Live",
        enLabel = "MaTO Live",
        itShortLabel = "MaTO",
        enShortLabel = "MaTO",
        itDescription = "Usa solo Muoversi a Torino (MQTT + GraphQL in tempo reale)",
        enDescription = "Uses only Muoversi a Torino (real-time MQTT + GraphQL)",
    ),
    GTT_OFFICIAL(
        id = "gtt_official",
        itLabel = "GTT Ufficiale",
        enLabel = "GTT Official",
        itShortLabel = "GTT",
        enShortLabel = "GTT",
        itDescription = "Usa solo il feed GTFS-RT ufficiale GTT senza fallback",
        enDescription = "Uses only the official GTT GTFS-RT feed without fallback",
    ),
    BUSONE_PROXY(
        id = "busone_proxy",
        itLabel = "BusOne Proxy",
        enLabel = "BusOne Proxy",
        itShortLabel = "BusOne",
        enShortLabel = "BusOne",
        itDescription = "Usa solo il proxy GTFS-RT BusOne normalizzato",
        enDescription = "Uses only the normalized BusOne GTFS-RT proxy",
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    val shortLabelIt: String
        get() = tr(itShortLabel, enShortLabel)

    val descriptionIt: String
        get() = tr(itDescription, enDescription)

    val isFixed: Boolean
        get() = this != AUTO

    companion object {
        fun fromId(id: String?): DataSourceMode =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class LivePollInterval(
    val seconds: Int,
    val labelIt: String,
) {
    SEC_15(15, "15 s"),
    SEC_25(25, "25 s"),
    SEC_45(45, "45 s");

    val millis: Long
        get() = seconds * 1_000L

    companion object {
        fun fromSeconds(seconds: Int): LivePollInterval =
            entries.firstOrNull { it.seconds == seconds } ?: SEC_25
    }
}

@Immutable
data class CameraState(
    val centerLat: Double = TURIN_CENTER_LAT,
    val centerLon: Double = TURIN_CENTER_LON,
    val zoom: Double = 13.2,
) {
    companion object {
        const val TURIN_CENTER_LAT = 45.0703
        const val TURIN_CENTER_LON = 7.6869
        const val MIN_ZOOM = 10.5
        const val MAX_ZOOM = 18.8
    }
}

enum class RouteColorPalette(
    val id: String,
    private val itLabel: String,
    private val enLabel: String,
    val primaryHex: String,
    val secondaryHex: String,
    val primaryGlowRgba: String,
    val secondaryGlowRgba: String,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val onPrimaryArgb: Int = 0xFF0B0D12.toInt(),
    val onSecondaryArgb: Int = 0xFF0B0D12.toInt(),
) {
    TURIN_GOLD(
        id = "turin_gold",
        itLabel = "Classico",
        enLabel = "Classic",
        primaryHex = "#FFB300",
        secondaryHex = "#38BDF8",
        primaryGlowRgba = "rgba(255, 179, 0, 0.24)",
        secondaryGlowRgba = "rgba(56, 189, 248, 0.24)",
        primaryArgb = 0xFFFFB300.toInt(),
        secondaryArgb = 0xFF38BDF8.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    EMERALD_VIOLET(
        id = "emerald_violet",
        itLabel = "Smeraldo",
        enLabel = "Emerald",
        primaryHex = "#10B981",
        secondaryHex = "#A78BFA",
        primaryGlowRgba = "rgba(16, 185, 129, 0.24)",
        secondaryGlowRgba = "rgba(167, 139, 250, 0.24)",
        primaryArgb = 0xFF10B981.toInt(),
        secondaryArgb = 0xFFA78BFA.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    CORAL_TEAL(
        id = "coral_teal",
        itLabel = "Corallo",
        enLabel = "Coral",
        primaryHex = "#FB7185",
        secondaryHex = "#2DD4BF",
        primaryGlowRgba = "rgba(251, 113, 133, 0.24)",
        secondaryGlowRgba = "rgba(45, 212, 191, 0.24)",
        primaryArgb = 0xFFFB7185.toInt(),
        secondaryArgb = 0xFF2DD4BF.toInt(),
        onPrimaryArgb = 0xFF0B0D12.toInt(),
        onSecondaryArgb = 0xFF0B0D12.toInt(),
    ),
    COBALT_MAGENTA(
        id = "cobalt_magenta",
        itLabel = "Cobalto",
        enLabel = "Cobalt",
        primaryHex = "#3B82F6",
        secondaryHex = "#EC4899",
        primaryGlowRgba = "rgba(59, 130, 246, 0.24)",
        secondaryGlowRgba = "rgba(236, 72, 153, 0.24)",
        primaryArgb = 0xFF3B82F6.toInt(),
        secondaryArgb = 0xFFEC4899.toInt(),
        onPrimaryArgb = 0xFFFFFFFF.toInt(),
        onSecondaryArgb = 0xFFFFFFFF.toInt(),
    );

    val labelIt: String
        get() = tr(itLabel, enLabel)

    companion object {
        fun fromId(id: String?): RouteColorPalette {
            if (id.equals("cobalt_amber", ignoreCase = true)) return COBALT_MAGENTA
            return entries.firstOrNull { it.id == id } ?: TURIN_GOLD
        }
    }
}

@Immutable
data class UserWidgetSettings(
    val selectedLine: String = "",
    val mapStyle: MapStyle = MapStyle.DARK,
    val cameraMode: WidgetCameraMode = WidgetCameraMode.AUTO_FIT_BUSES,
    val fixedCamera: CameraState = CameraState(),
    val showVehicleLabels: Boolean = false,
    val showRouteLine: Boolean = true,
    val showStopsOnMap: Boolean = true,
    val showDepotsOnMap: Boolean = true,
    val colorByDirection: Boolean = true,
    val routeColorPalette: RouteColorPalette = RouteColorPalette.TURIN_GOLD,
    val showRouteInWidget: Boolean = true,
    val showFavoriteStopsInWidget: Boolean = true,
    val hideInactiveInWidget: Boolean = true,
    val refreshInterval: RefreshInterval = RefreshInterval.MIN_5,
    val dataSourceMode: DataSourceMode = DataSourceMode.AUTO,
    val livePollInterval: LivePollInterval = LivePollInterval.SEC_25,
    val keepScreenOn: Boolean = false,
    val showServiceAlerts: Boolean = true,
    val notifyFavoriteLineAlerts: Boolean = false,
    val notifyAlertCategories: Set<ServiceAlertCategory> = ServiceAlertCategory.DEFAULT_NOTIFY_CATEGORIES,
    val hideInactiveOnMap: Boolean = false,
    val widgetFramingRadius: WidgetFramingRadius = WidgetFramingRadius.BALANCED,
    val widgetDirectionFilter: WidgetDirectionFilter = WidgetDirectionFilter.BOTH,
    val widgetAnchorStopId: String? = null,
) {
    val hasSelectedLine: Boolean
        get() = selectedLine.isNotBlank()
}
