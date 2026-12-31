package com.tobus.ui.stopsearch

import androidx.compose.runtime.Immutable
import com.tobus.core.AppLocale
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.StopSearchEntry
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.timetable.GtfsStaticCsvAndCalendar
import com.tobus.data.timetable.GtfsStaticScheduleAndSearch
import java.util.Locale
import kotlin.math.roundToInt

internal enum class StopLineChipTier {
    QUERY_MATCH,
    ACTIVE,
    FAVORITE,
    METRO,
    TRAM,
    REGULAR,
}

@Immutable
internal data class StopLineChipData(
    val code: String,
    val tier: StopLineChipTier,
)

@Immutable
internal data class StopPoleUiModel(
    val entry: StopSearchEntry,
    val distanceMeters: Int?,
    val distanceLabel: String?,
    val walkMinutesLabel: String?,
    val focusLineCode: String?,
    val focusLineTier: StopLineChipTier?,
    val primaryDirectionLabel: String?,
    val visibleLines: List<StopLineChipData>,
    val overflowLineCount: Int,
    val hasActiveLine: Boolean,
    val hasQueryLineMatch: Boolean,
    val hasFavoriteLine: Boolean,
    val isFavoriteStop: Boolean,
    val isCapolinea: Boolean,
)

@Immutable
internal data class StopHubUiModel(
    val groupKey: String,
    val displayName: String,
    val poles: List<StopPoleUiModel>,
    val minDistanceMeters: Int?,
    val distanceLabel: String?,
    val walkMinutesLabel: String?,
    val hasActiveLine: Boolean,
    val hasQueryLineMatch: Boolean,
    val hasFavoriteLine: Boolean,
    val hasFavoriteStop: Boolean,
    val previewLines: List<StopLineChipData>,
    val allLineChips: List<StopLineChipData>,
    val overflowLineCount: Int,
    val totalDistinctLines: Int,
) {
    val isMultiPole: Boolean get() = poles.size > 1
}

internal object StopSearchGrouping {

    private const val MAX_HUB_CLUSTER_METERS = 550.0
    private const val MAX_POLE_LINE_CHIPS = 7
    private const val MAX_HUB_PREVIEW_CHIPS = 7
    private const val MAX_HUB_FILTER_CHIPS = 16

    fun extractQueryTokens(query: String): List<String> {
        val trimmed = query.trim().lowercase(Locale.ITALY)
        if (trimmed.isEmpty()) return emptyList()
        val tokens = ArrayList<String>(4)
        var start = -1
        for (i in trimmed.indices) {
            val ch = trimmed[i]
            val isSep = ch == '#' || ch.isWhitespace()
            if (isSep) {
                if (start >= 0) {
                    tokens.add(trimmed.substring(start, i))
                    start = -1
                }
            } else if (start < 0) {
                start = i
            }
        }
        if (start >= 0) tokens.add(trimmed.substring(start))
        return tokens
    }

    private fun extractQueryLineTokens(query: String): List<String> {
        val trimmed = GtfsStaticScheduleAndSearch.joinStarLineName(query.trim().lowercase(Locale.ITALY))
        if (trimmed.isEmpty()) return emptyList()
        val tokens = ArrayList<String>(4)
        var i = 0
        while (i < trimmed.length) {
            while (i < trimmed.length && trimmed[i].isWhitespace()) i++
            if (i >= trimmed.length) break
            val isPolePrefixed = trimmed[i] == '#'
            if (isPolePrefixed) i++
            val start = i
            while (i < trimmed.length && !trimmed[i].isWhitespace() && trimmed[i] != '#') i++
            if (!isPolePrefixed && i > start) {
                tokens.add(trimmed.substring(start, i))
            }
        }
        return tokens
    }

    fun formatDistanceMeters(meters: Int): String {
        if (meters < 1000) return "$meters m"
        val km = "${(meters / 100) / 10.0} km"
        return if (AppLocale.isItalian()) km.replace('.', ',') else km
    }

    fun formatWalkMinutes(meters: Int): String? {
        if (meters !in 80..1_500) return null
        val mins = (meters / 75.0).roundToInt().coerceAtLeast(1)
        return "$mins min"
    }

    private fun normalizeHubName(displayName: String): String {
        val sb = StringBuilder(displayName.length)
        var prevSpace = true
        for (ch in displayName) {
            if (ch.isLetterOrDigit()) {
                sb.append(ch.lowercaseChar())
                prevSpace = false
            } else if (!prevSpace) {
                sb.append(' ')
                prevSpace = true
            }
        }
        return sb.toString().trim()
    }

    private fun isMetroLine(codeUpper: String): Boolean =
        codeUpper == "METRO" || codeUpper == "M1" || codeUpper == "M2"

    private fun isCapolineaName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ITALY)
        return lower.endsWith(" cap") || lower.endsWith(" cap.") || lower.contains("capolinea")
    }

    private fun normUpper(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        var hasSpace = false
        for (i in trimmed.indices) {
            if (trimmed[i] == ' ') {
                hasSpace = true
                break
            }
        }
        val up = trimmed.uppercase(Locale.ROOT)
        return if (hasSpace) up.replace(" ", "") else up
    }

    private fun classifyLineTier(
        codeUpper: String,
        queryLineTokensUpper: Set<String>,
        selectedLineUpper: String,
        favoriteLinesUpper: Set<String>,
    ): StopLineChipTier = when {
        codeUpper in queryLineTokensUpper -> StopLineChipTier.QUERY_MATCH
        selectedLineUpper.isNotEmpty() && codeUpper == selectedLineUpper -> StopLineChipTier.ACTIVE
        codeUpper in favoriteLinesUpper -> StopLineChipTier.FAVORITE
        isMetroLine(codeUpper) -> StopLineChipTier.METRO
        isTurinTramLine(codeUpper) -> StopLineChipTier.TRAM
        else -> StopLineChipTier.REGULAR
    }

    private fun tierPriority(tier: StopLineChipTier): Int = when (tier) {
        StopLineChipTier.QUERY_MATCH -> 0
        StopLineChipTier.ACTIVE -> 1
        StopLineChipTier.FAVORITE -> 2
        StopLineChipTier.METRO -> 3
        StopLineChipTier.TRAM -> 4
        StopLineChipTier.REGULAR -> 5
    }

    private fun buildOrderedLineChips(
        lines: Collection<String>,
        queryLineTokensUpper: Set<String>,
        selectedLineUpper: String,
        favoriteLinesUpper: Set<String>,
        maxVisible: Int,
    ): Pair<List<StopLineChipData>, Int> {
        if (lines.isEmpty()) return emptyList<StopLineChipData>() to 0
        val seen = HashSet<String>(lines.size)
        val ranked = ArrayList<StopLineChipData>(lines.size)
        for (raw in lines) {
            val clean = raw.trim()
            val upper = normUpper(clean)
            if (upper.isEmpty() || !seen.add(upper)) continue
            ranked.add(
                StopLineChipData(
                    code = clean,
                    tier = classifyLineTier(upper, queryLineTokensUpper, selectedLineUpper, favoriteLinesUpper),
                ),
            )
        }
        ranked.sortWith(
            compareBy<StopLineChipData> { tierPriority(it.tier) }
                .thenBy { it.code.takeWhile { c -> c.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it.code },
        )
        val visible = if (ranked.size <= maxVisible) ranked else ranked.subList(0, maxVisible).toList()
        val overflow = (ranked.size - visible.size).coerceAtLeast(0)
        return visible to overflow
    }

    fun buildPoleUiModel(
        entry: StopSearchEntry,
        queryLineTokensUpper: Set<String>,
        selectedLineUpper: String,
        favoriteLinesUpper: Set<String>,
        favoriteStopIds: Set<String>,
        filterMode: GtfsStaticScheduleAndSearch.StopSearchFilterMode,
        userLat: Double?,
        userLon: Double?,
    ): StopPoleUiModel {
        val distMeters = if (userLat != null && userLon != null) {
            GttFleetAnalyzer.haversineMeters(userLat, userLon, entry.lat, entry.lon).roundToInt()
        } else {
            null
        }
        val queryMatchedLine = if (queryLineTokensUpper.isEmpty()) {
            null
        } else {
            entry.lines.firstOrNull { code -> normUpper(code) in queryLineTokensUpper }
        }
        val hasActive = selectedLineUpper.isNotEmpty() && selectedLineUpper in entry.searchLinesUpper
        val matchedFavoriteLine = if (favoriteLinesUpper.isEmpty()) {
            null
        } else {
            entry.lines.firstOrNull { code -> normUpper(code) in favoriteLinesUpper }
        }
        val hasFavorite = matchedFavoriteLine != null

        // Determine the single most helpful line whose exact destination we can spotlight for this pole
        val candidateFocusLine: Pair<String, StopLineChipTier>? = when {
            queryMatchedLine != null -> queryMatchedLine to StopLineChipTier.QUERY_MATCH
            (filterMode == GtfsStaticScheduleAndSearch.StopSearchFilterMode.ACTIVE_LINE || hasActive) &&
                hasActive -> {
                val exactCode = entry.lines.firstOrNull {
                    normUpper(it) == selectedLineUpper
                } ?: selectedLineUpper
                exactCode to StopLineChipTier.ACTIVE
            }
            matchedFavoriteLine != null && entry.lineHeadsigns.isNotEmpty() -> {
                matchedFavoriteLine to StopLineChipTier.FAVORITE
            }
            entry.lines.size == 1 -> {
                val only = entry.lines.first()
                only to classifyLineTier(normUpper(only), queryLineTokensUpper, selectedLineUpper, favoriteLinesUpper)
            }
            else -> null
        }

        val specificDir = candidateFocusLine?.first?.let { line ->
            val norm = normUpper(line)
            entry.lineHeadsigns.entries.firstOrNull {
                normUpper(it.key) == norm
            }?.value
        }

        val focusLineCode: String?
        val focusLineTier: StopLineChipTier?
        val primaryDirection: String?
        if (candidateFocusLine != null && !specificDir.isNullOrBlank()) {
            focusLineCode = candidateFocusLine.first
            focusLineTier = candidateFocusLine.second
            primaryDirection = specificDir
        } else {
            focusLineCode = null
            focusLineTier = null
            primaryDirection = entry.headsignSummary
        }

        val (visibleLines, overflow) = buildOrderedLineChips(
            lines = entry.lines,
            queryLineTokensUpper = queryLineTokensUpper,
            selectedLineUpper = selectedLineUpper,
            favoriteLinesUpper = favoriteLinesUpper,
            maxVisible = MAX_POLE_LINE_CHIPS,
        )

        return StopPoleUiModel(
            entry = entry,
            distanceMeters = distMeters,
            distanceLabel = distMeters?.let(::formatDistanceMeters),
            walkMinutesLabel = distMeters?.let(::formatWalkMinutes),
            focusLineCode = focusLineCode,
            focusLineTier = focusLineTier,
            primaryDirectionLabel = primaryDirection,
            visibleLines = visibleLines,
            overflowLineCount = overflow,
            hasActiveLine = hasActive,
            hasQueryLineMatch = queryMatchedLine != null,
            hasFavoriteLine = hasFavorite,
            isFavoriteStop = entry.stopId in favoriteStopIds,
            isCapolinea = isCapolineaName(entry.displayName) || isCapolineaName(entry.name),
        )
    }

    /**
     * Groups flat [StopSearchEntry] search results into spatial same-name [StopHubUiModel] hubs
     * while strictly preserving the top-level search ranking order.
     *
     * Poles with the same normalized display name within 550 m collapse into a single expandable hub
     * (eliminating repetitive identical-name rows like 8x "Porta Nuova"), while stops in different
     * districts with the same street name stay cleanly separate.
     */
    fun groupStopsIntoHubs(
        entries: List<StopSearchEntry>,
        query: String,
        selectedLine: String,
        favoriteLines: Set<String>,
        favoriteStopIds: Set<String>,
        filterMode: GtfsStaticScheduleAndSearch.StopSearchFilterMode =
            GtfsStaticScheduleAndSearch.StopSearchFilterMode.ALL,
        userLat: Double? = null,
        userLon: Double? = null,
    ): List<StopHubUiModel> {
        if (entries.isEmpty()) return emptyList()

        val selectedUpper = normUpper(selectedLine)
        val favLinesUpper = favoriteLines
            .mapNotNull { normUpper(it).takeIf { n -> n.isNotEmpty() } }
            .toHashSet()
        val queryLineCandidates = extractQueryLineTokens(query)
        val queryLineTokensUpper = if (queryLineCandidates.isEmpty()) {
            emptySet()
        } else {
            val allKnownLinesUpper = HashSet<String>(64)
            for (e in entries) {
                allKnownLinesUpper.addAll(e.searchLinesUpper)
            }
            queryLineCandidates
                .map { GtfsStaticCsvAndCalendar.normalizeLineKey(it) } // "13+" typed, "13B" indexed
                .filter { it in allKnownLinesUpper }
                .toHashSet()
        }

        class MutableHub(
            val normalizedName: String,
            val displayName: String,
            val anchorLat: Double,
            val anchorLon: Double,
            val poles: MutableList<StopPoleUiModel>,
        )

        val hubs = ArrayList<MutableHub>(entries.size)
        val hubsByName = HashMap<String, MutableList<MutableHub>>(entries.size)

        for (entry in entries) {
            val pole = buildPoleUiModel(
                entry = entry,
                queryLineTokensUpper = queryLineTokensUpper,
                selectedLineUpper = selectedUpper,
                favoriteLinesUpper = favLinesUpper,
                favoriteStopIds = favoriteStopIds,
                filterMode = filterMode,
                userLat = userLat,
                userLon = userLon,
            )
            val normName = normalizeHubName(entry.displayName)
            val candidates = hubsByName[normName]
            val targetHub = candidates?.firstOrNull { hub ->
                GttFleetAnalyzer.haversineMeters(hub.anchorLat, hub.anchorLon, entry.lat, entry.lon) <=
                    MAX_HUB_CLUSTER_METERS
            }
            if (targetHub != null) {
                targetHub.poles.add(pole)
            } else {
                val created = MutableHub(
                    normalizedName = normName,
                    displayName = entry.displayName,
                    anchorLat = entry.lat,
                    anchorLon = entry.lon,
                    poles = mutableListOf(pole),
                )
                hubs.add(created)
                hubsByName.getOrPut(normName) { ArrayList(2) }.add(created)
            }
        }

        return hubs.map { hub ->
            hub.poles.sortWith(
                compareByDescending<StopPoleUiModel> { it.hasQueryLineMatch }
                    .thenByDescending { it.isFavoriteStop }
                    .thenByDescending { it.hasActiveLine }
                    .thenByDescending { it.hasFavoriteLine }
                    .thenBy { it.distanceMeters ?: Int.MAX_VALUE }
                    .thenBy { it.entry.stopCode },
            )
            val unionLines = LinkedHashSet<String>(12)
            for (p in hub.poles) unionLines.addAll(p.entry.lines)
            val (previewLines, overflow) = buildOrderedLineChips(
                lines = unionLines,
                queryLineTokensUpper = queryLineTokensUpper,
                selectedLineUpper = selectedUpper,
                favoriteLinesUpper = favLinesUpper,
                maxVisible = MAX_HUB_PREVIEW_CHIPS,
            )
            val (allLineChips, _) = buildOrderedLineChips(
                lines = unionLines,
                queryLineTokensUpper = queryLineTokensUpper,
                selectedLineUpper = selectedUpper,
                favoriteLinesUpper = favLinesUpper,
                maxVisible = MAX_HUB_FILTER_CHIPS,
            )
            val minDist = hub.poles.mapNotNull { it.distanceMeters }.minOrNull()
            val anchorStopId = hub.poles.minOf { it.entry.stopId }
            val stableKey = if (hub.poles.size == 1) {
                "single_${hub.poles.first().entry.stopId}"
            } else {
                "hub_${hub.normalizedName}_$anchorStopId"
            }
            StopHubUiModel(
                groupKey = stableKey,
                displayName = hub.displayName,
                poles = hub.poles.toList(),
                minDistanceMeters = minDist,
                distanceLabel = minDist?.let(::formatDistanceMeters),
                walkMinutesLabel = minDist?.let(::formatWalkMinutes),
                hasActiveLine = hub.poles.any { it.hasActiveLine },
                hasQueryLineMatch = hub.poles.any { it.hasQueryLineMatch },
                hasFavoriteLine = hub.poles.any { it.hasFavoriteLine },
                hasFavoriteStop = hub.poles.any { it.isFavoriteStop },
                previewLines = previewLines,
                allLineChips = allLineChips,
                overflowLineCount = overflow,
                totalDistinctLines = unionLines.size,
            )
        }
    }

    /**
     * Filters a hub's physical poles to only those serving [lineCode] and dynamically spotlights
     * that exact line's headsign (`→ ...`) on each matching pole.
     * When [lineCode] is null/blank, returns all poles unchanged.
     */
    fun filterHubPolesForLine(
        hub: StopHubUiModel,
        lineCode: String?,
    ): List<StopPoleUiModel> {
        val clean = lineCode?.trim().orEmpty()
        if (clean.isEmpty()) return hub.poles
        val targetUpper = normUpper(clean)
        return hub.poles.mapNotNull { pole ->
            if (targetUpper !in pole.entry.searchLinesUpper) return@mapNotNull null
            val exactCode = pole.entry.lines.firstOrNull {
                normUpper(it) == targetUpper
            } ?: clean
            val specificDir = pole.entry.lineHeadsigns.entries.firstOrNull {
                normUpper(it.key) == targetUpper
            }?.value?.takeIf { it.isNotBlank() }
            val reorderedLines = pole.visibleLines.sortedByDescending {
                normUpper(it.code) == targetUpper
            }.map { chip ->
                if (normUpper(chip.code) == targetUpper) {
                    chip.copy(tier = StopLineChipTier.QUERY_MATCH)
                } else {
                    chip
                }
            }
            pole.copy(
                focusLineCode = exactCode,
                focusLineTier = StopLineChipTier.QUERY_MATCH,
                primaryDirectionLabel = specificDir ?: pole.primaryDirectionLabel,
                visibleLines = reorderedLines,
                hasQueryLineMatch = true,
            )
        }
    }

    /**
     * Returns [StopPoleUiModel.visibleLines] without duplicating the spotlighted focus line badge
     * when that focus line is already displayed inline next to the pole's direction (`→ ...`).
     */
    fun remainingLinesWithoutFocus(pole: StopPoleUiModel): List<StopLineChipData> {
        val focus = pole.focusLineCode
        if (focus.isNullOrBlank() || pole.primaryDirectionLabel.isNullOrBlank()) {
            return pole.visibleLines
        }
        return pole.visibleLines.filterNot { it.code.equals(focus, ignoreCase = true) }
    }
}
