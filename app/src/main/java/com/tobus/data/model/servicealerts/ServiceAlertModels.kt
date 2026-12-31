package com.tobus.data.model.servicealerts

import androidx.compose.runtime.Immutable
import com.tobus.core.AppLocale
import com.tobus.core.TurinTimeZone
import com.tobus.core.tr
import com.tobus.core.turinCalendar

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
    /** Set only when the notice is about single stops ("Fermata n. 3244 sospesa"), never for a detour listing its whole route. */
    val affectedStopIds: Set<String> = emptySet(),
) {
    val isAboutSingleStops: Boolean
        get() = affectedStopIds.isNotEmpty()

    /**
     * True for a notice about the stop with this public number. The number is read in the title: GTT writes it in all 22
     * stop notices of 25/12/2026, while the ids of the feed are not the ones every source of the app gives to a stop.
     */
    fun isAboutStop(publicNumber: String): Boolean {
        if (!isAboutSingleStops) return false
        val number = publicNumber.trim().trimStart('0')
        return number.isNotEmpty() && STOP_NUMBER_IN_TITLE_REGEX.findAll(headerText).any { it.groupValues[1] == number }
    }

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
                // A standing notice mentions only its start date: drop it once that is >10 days old, others after 14.
                val maxDateAgeSec = if (isIndefiniteOrStandingNotice) maxStandingNoticeStartAgeSec else maxRecentStartAgeSec
                if (latestDateEndOfDay < nowEpochSeconds - maxDateAgeSec) return false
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
            val calYear = turinCalendar(nowEpochSeconds * 1000L).get(java.util.Calendar.YEAR)
            val years = FOUR_DIGIT_YEAR_REGEX
                .findAll(fullText)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toList()
            if (years.isNotEmpty() && years.max() < calYear) return false
        }
        return true
    }

    /**
     * Notice that [isCurrentOrUpcoming] hides because it started long ago, but that GTT still publishes as in force
     * and whose text backs it up: its last date has not passed yet, or it is a detour valid "sino a nuove
     * comunicazioni". GTT forgets to close some of these, so notices older than a year are left out and the rest must
     * only be shown as "may no longer apply", never as fresh alerts, badges, notifications or widget rows.
     */
    fun isLongRunning(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): Boolean {
        val start = activeStartSeconds(nowEpochSeconds) ?: return false
        if (affectedLines.isEmpty() && !isAboutSingleStops) return false
        if (nowEpochSeconds - start > 365L * 86_400L) return false
        if (isSingleVehicleCapacityNotice() || isCurrentOrUpcoming(nowEpochSeconds)) return false

        val fullText = "$headerText $descriptionText"
        val lowerText = fullText.lowercase(java.util.Locale.ITALY)
        if (CLOSED_NOTICE_PHRASES.any { it in lowerText }) return false
        if (OPEN_ENDED_NOTICE_REGEX.containsMatchIn(lowerText)) {
            val category = classifyCategory()
            return category == ServiceAlertCategory.DISRUPTION || category == ServiceAlertCategory.CRITICAL
        }
        val lastTextDate = (
            extractItalianDatesEpochSeconds(fullText) +
                extractItalianMonthDatesEpochSeconds(fullText, nowEpochSeconds)
            ).maxOrNull() ?: return false
        return lastTextDate + 86_399L >= nowEpochSeconds
    }

    /** "Dal 16/09/2026": tells how old a long-running notice is, so readers can judge it. */
    fun activeSinceLabel(nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): String? {
        // GTT often sets the period start to the publication time: prefer the start date written in the text.
        val fullText = "$headerText $descriptionText"
        val textStart = (
            extractItalianDatesEpochSeconds(fullText) +
                extractItalianMonthDatesEpochSeconds(fullText, nowEpochSeconds)
            ).minOrNull()?.takeIf { it <= nowEpochSeconds }
        val start = textStart ?: activeStartSeconds(nowEpochSeconds) ?: return null
        val fmt = java.text.SimpleDateFormat("dd/MM/yyyy", AppLocale.currentLocale()).apply {
            timeZone = java.util.TimeZone.getTimeZone("Europe/Rome")
        }
        val dateStr = fmt.format(java.util.Date(start * 1000L))
        return tr("Dal $dateStr", "Since $dateStr")
    }

    private fun activeStartSeconds(nowEpochSeconds: Long): Long? = activePeriods
        .filter { p ->
            val end = p.endEpochSeconds?.takeIf { it > 0L }
            end == null || end >= nowEpochSeconds
        }
        .mapNotNull { it.startEpochSeconds?.takeIf { s -> s in 1L..nowEpochSeconds } }
        .maxOrNull()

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
        val fmt = java.text.SimpleDateFormat("dd/MM", AppLocale.currentLocale()).apply { timeZone = TurinTimeZone }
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
    fun classifyCategory(): ServiceAlertCategory = category

    // Asked several times per notice (sorting, counters, colours) and depends only on fields that never change.
    private val category: ServiceAlertCategory by lazy(LazyThreadSafetyMode.PUBLICATION) { computeCategory() }

    private fun computeCategory(): ServiceAlertCategory {
        val text = "$headerText $descriptionText".lowercase(java.util.Locale.ITALY)

        val header = headerText.trim().lowercase(java.util.Locale.ITALY)

        // A detour may turn at a "parcheggio" (36N, 5145): it is about streets, not about a facility.
        val isFacilityOrAccessibility = DETOUR_TITLE_KEYWORDS.none { header.contains(it) } &&
            FACILITY_KEYWORDS.any { text.contains(it) }
        val hasHardCritical = gtfsCause == GTFS_CAUSE_STRIKE ||
            LINE_SUSPENDED_TITLE_REGEX.containsMatchIn(header) ||
            CRITICAL_KEYWORDS.any { text.contains(it) }
        val isSingleVehicleOrCrowding = isSingleVehicleOrCrowdingNotice(text)
        val hasDisruption = DISRUPTION_KEYWORDS.any { text.contains(it) } ||
            RUN_OR_STOP_SUSPENDED_TITLE_REGEX.containsMatchIn(header)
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

    /**
     * Extracts canonical GTT fleet numbers (e.g. `"2430"`, `"8008"`) when this notice is a
     * single-vehicle crowding/capacity alert (e.g. `"Capacità posti disponibili non garantita sul mezzo 2430"`).
     * Returns an empty set for strikes, line detours, or notices without an explicit vehicle ID.
     */
    fun extractSingleVehicleCapacityIds(): Set<String> {
        val text = "$headerText $descriptionText".lowercase(java.util.Locale.ITALY)
        if (gtfsCause == GTFS_CAUSE_STRIKE || CRITICAL_KEYWORDS.any { text.contains(it) }) {
            return emptySet()
        }
        val hasCrowdingKeyword = CROWDING_CAPACITY_KEYWORDS.any { text.contains(it) }
        if (!hasCrowdingKeyword) {
            return emptySet()
        }
        val ids = LinkedHashSet<String>(2)
        for (regex in listOf(SINGLE_VEHICLE_FLEET_NOUN_REGEX, SINGLE_TRANSIT_VEHICLE_REF_REGEX)) {
            for (match in regex.findAll(text)) {
                val rawId = match.groupValues.getOrNull(1)?.trim().orEmpty()
                val canonical = com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.canonicalFleetId(rawId)
                val numericVal = canonical.toIntOrNull()
                if (canonical.isNotEmpty() &&
                    canonical != "?" &&
                    canonical.any { it.isDigit() } &&
                    (numericVal == null || numericVal !in 2020..2035)
                ) {
                    ids.add(canonical)
                }
            }
        }
        if (ids.isEmpty() && affectedLines.isEmpty() && STRONG_CAPACITY_PHRASES.any { text.contains(it) }) {
            // Fallback for capacity alerts that mention a bare 3..5 digit fleet number without "mezzo"
            for (match in STANDALONE_FLEET_ID_REGEX.findAll(text)) {
                val rawId = match.groupValues.getOrNull(1)?.trim().orEmpty()
                val canonical = com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser.canonicalFleetId(rawId)
                val numericVal = canonical.toIntOrNull()
                if (canonical.length in 3..5 &&
                    canonical.all { it.isDigit() } &&
                    (numericVal == null || numericVal !in 2020..2035)
                ) {
                    ids.add(canonical)
                }
            }
        }
        return ids
    }

    /**
     * True when this alert is an automated single-vehicle capacity/crowding alert that should be
     * surfaced directly on the affected bus and excluded from the general GTT alerts list.
     */
    fun isSingleVehicleCapacityNotice(): Boolean {
        val text = "$headerText $descriptionText".lowercase(java.util.Locale.ITALY)
        if (gtfsCause == GTFS_CAUSE_STRIKE || CRITICAL_KEYWORDS.any { text.contains(it) }) {
            return false
        }
        if (extractSingleVehicleCapacityIds().isNotEmpty()) {
            return true
        }
        return CROWDING_CAPACITY_KEYWORDS.any { text.contains(it) } &&
            SINGLE_VEHICLE_NOUN_REGEX.containsMatchIn(text)
    }

    companion object {
        // GTFS-RT Alert.Cause enum: 3 = TECHNICAL_PROBLEM, 4 = STRIKE
        private const val GTFS_CAUSE_STRIKE = 4
        private const val GTFS_EFFECT_NO_SERVICE = 1
        private const val GTFS_EFFECT_REDUCED_SERVICE = 2
        private const val GTFS_EFFECT_SIGNIFICANT_DELAYS = 3
        private const val GTFS_EFFECT_DETOUR = 4
        private const val GTFS_EFFECT_ADDITIONAL_SERVICE = 5
        private const val GTFS_EFFECT_MODIFIED_SERVICE = 6
        private const val GTFS_EFFECT_STOP_MOVED = 9
        private const val GTFS_EFFECT_ACCESSIBILITY_ISSUE = 11

        private val SINGLE_VEHICLE_FLEET_NOUN_REGEX = Regex(
            pattern = "\\b(?:sul|sulla|del|della|il|la)?\\s*(?:mezzo|vettura|matricola)\\b(?:\\s*(?:n\\.?|nr\\.?|num\\.?|numero|[:#°\\-]))*\\s*#?((?:3[0-9]|4[0-9]|5[0-7])E|[a-z]{0,2}\\d{3,5}[a-z]{0,2})\\b",
            option = RegexOption.IGNORE_CASE,
        )

        private val SINGLE_TRANSIT_VEHICLE_REF_REGEX = Regex(
            pattern = "\\b(?:sul|sulla|del|della|il|la)?\\s*(?:bus|autobus|tram|treno)\\b(?:\\s*(?:n\\.?|nr\\.?|num\\.?|numero|[:#°\\-]))*\\s*#?([a-z]{0,2}\\d{4,5}[a-z]{0,2})\\b",
            option = RegexOption.IGNORE_CASE,
        )

        private val STANDALONE_FLEET_ID_REGEX = Regex(
            pattern = "\\b(\\d{3,5}[a-z]{0,2})\\b",
            option = RegexOption.IGNORE_CASE,
        )

        private val SINGLE_VEHICLE_NOUN_REGEX = Regex(
            pattern = "\\b(?:sul|sulla|del|della)\\s+(?:mezzo|vettura|bus|autobus|tram|treno)\\b",
            option = RegexOption.IGNORE_CASE,
        )

        private val STRONG_CAPACITY_PHRASES = listOf(
            "capacità posti",
            "capacita posti",
            "posti disponibili",
            "posti non garantit",
            "salita a bordo",
            "capienza massima",
            "capienza raggiunta",
        )

        private val CROWDING_CAPACITY_KEYWORDS = listOf(
            "capacità",
            "capacita",
            "capienza",
            "posti disponibili",
            "posti non garantit",
            "salita a bordo",
            "sovraffollament",
            "affollament",
        )

        private val ONBOARD_VEHICLE_FAULT_KEYWORDS = listOf(
            "guast",
            "avaria",
            "aria condizionata",
            "climatizz",
            "riscaldament",
            "pedana",
        )

        private fun isSingleVehicleOrCrowdingNotice(lowerText: String): Boolean {
            if (CROWDING_CAPACITY_KEYWORDS.any { lowerText.contains(it) }) return true
            if (SINGLE_VEHICLE_FLEET_NOUN_REGEX.containsMatchIn(lowerText)) return true
            return SINGLE_TRANSIT_VEHICLE_REF_REGEX.containsMatchIn(lowerText) &&
                ONBOARD_VEHICLE_FAULT_KEYWORDS.any { lowerText.contains(it) }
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

/** Tolerates GTT typos such as "fino a nuove a comunicazioni". */
private val OPEN_ENDED_NOTICE_REGEX =
    Regex("nuov[ae] (?:a )?comunicazion[ei]|[fs]ino al termine|tempo indeterminato|cessate esigenze")

/** Back to normal, or a permanent change that is now the regular route: not a detour any more. */
private val CLOSED_NOTICE_PHRASES = listOf(
    "ripristino percorso",
    "ripristino capolinea",
    "modifica definitiva",
)

private val DETOUR_TITLE_KEYWORDS = listOf("deviat", "deviazion")

/**
 * "Linea 4154 temporaneamente sospesa": GTT publishes these with effect "other", so only the title tells. The whole
 * line must be the subject: "Linea 2014 corse sospese" is about some runs, see [RUN_OR_STOP_SUSPENDED_TITLE_REGEX].
 */
private val LINE_SUSPENDED_TITLE_REGEX =
    Regex("^line[ae]\\b(?!.*\\b(?:cors[ae]|fermat[ae]|capolinea)\\b).*\\bsospes[ae]\\b")

private val RUN_OR_STOP_SUSPENDED_TITLE_REGEX =
    Regex("\\b(?:cors[ae]|fermat[ae])\\b.*\\b(?:sospes|soppress)[ae]\\b")

/** "Fermata n. 1276 ...", "Fermata 750 ...", "Fermata sospesa n. 25460 ...", "Fermata n.1120 denominata ...". */
private val STOP_NUMBER_IN_TITLE_REGEX = Regex("\\bfermat[ae]\\b\\D{0,20}0*(\\d+)", RegexOption.IGNORE_CASE)

private val FOUR_DIGIT_YEAR_REGEX = Regex("\\b(20\\d{2})\\b")
private val ITALIAN_NUMERIC_DATE_REGEX = Regex("\\b([0-3]?\\d)[/\\-.]([01]?\\d)[/\\-.](20\\d{2})\\b")
private val ITALIAN_MONTH_DATE_REGEX = Regex(
    "\\b([0-3]?\\d)(?:°|º)?\\s+(gennaio|febbraio|marzo|aprile|maggio|giugno|luglio|agosto|settembre|ottobre|novembre|dicembre)(?:\\s+(20\\d{2}))?\\b",
    RegexOption.IGNORE_CASE,
)

private fun extractItalianDatesEpochSeconds(text: String): List<Long> {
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
private fun extractItalianMonthDatesEpochSeconds(text: String, nowEpochSeconds: Long): List<Long> {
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
