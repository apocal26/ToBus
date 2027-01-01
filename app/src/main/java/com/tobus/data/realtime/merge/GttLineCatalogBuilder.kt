// Builds and reconciles Turin line summaries, static catalog entries, and citywide empty-feed detection.
package com.tobus.data.realtime.merge

import com.tobus.core.GttIdentifiers
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser

internal object GttLineCatalogBuilder {

    private const val MIN_TRIPS_TO_JUDGE_COUNTS = 20
    private const val MIN_TRIPS_PER_LEFTOVER_VEHICLE = 20

    val METRO_LINE_SUMMARY = LineSummary(
        lineCode = GttIdentifiers.LINE_CODE_METRO,
        rawRouteIds = setOf("METRO", "M1", "M1U"),
        activeVehicleCount = 0,
    )

    /**
     * Incrementally updates ONLY the focused line's summary entry during high-frequency MaTO MQTT frames,
     * avoiding a full O(N log N) regrouping + sort over all ~400 citywide vehicles every ~2 seconds.
     */
    fun updateLineSummariesForFocusLine(
        baseSummaries: List<LineSummary>,
        vehicles: List<BusVehicle>,
        focusLine: String?,
    ): List<LineSummary> {
        val target = focusLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            ?: return GtfsRtProtobufParser.buildLineSummaries(vehicles)
        var count = 0
        val rawIds = HashSet<String>(4)
        for (v in vehicles) {
            if (v.lineCode.equals(target, ignoreCase = true) || v.rawRouteId.equals(target, ignoreCase = true)) {
                // Same rule as buildLineSummaries, or the count would change when the line is opened
                if (GttFleetAnalyzer.resolveVehicleDepot(v) != null) continue
                count++
                if (v.rawRouteId.isNotEmpty()) rawIds.add(v.rawRouteId)
            }
        }
        val existingIdx = baseSummaries.indexOfFirst { it.lineCode.equals(target, ignoreCase = true) }
        if (count == 0) {
            if (existingIdx < 0) return baseSummaries
            val existing = baseSummaries[existingIdx]
            if (existing.activeVehicleCount == 0) return baseSummaries
            val copy = ArrayList<LineSummary>(baseSummaries.size)
            copy.addAll(baseSummaries)
            copy[existingIdx] = existing.copy(activeVehicleCount = 0)
            return copy
        }
        if (existingIdx >= 0) {
            val existing = baseSummaries[existingIdx]
            if (existing.activeVehicleCount == count && (rawIds.isEmpty() || existing.rawRouteIds.containsAll(rawIds))) {
                return baseSummaries
            }
            val copy = ArrayList<LineSummary>(baseSummaries.size)
            copy.addAll(baseSummaries)
            copy[existingIdx] = existing.copy(
                rawRouteIds = if (rawIds.isNotEmpty()) existing.rawRouteIds + rawIds else existing.rawRouteIds,
                activeVehicleCount = count,
            )
            return copy
        }
        val added = LineSummary(
            lineCode = target,
            rawRouteIds = rawIds.ifEmpty { setOf(target) },
            activeVehicleCount = count,
        )
        val merged = ArrayList<LineSummary>(baseSummaries.size + 1)
        merged.addAll(baseSummaries)
        merged.add(added)
        merged.sortWith(GtfsRtProtobufParser.lineCodeComparator)
        return merged
    }

    /**
     * Merges live line summaries with a cached/fallback catalog, preserving non-zero counts from
     * the catalog when live data only covers a subset of lines (e.g. single-line MaTO mode).
     */
    fun mergeLineSummariesWithCatalog(
        liveSummaries: List<LineSummary>,
        catalogSummaries: List<LineSummary>,
    ): List<LineSummary> {
        return mergeCatalogAndLive(
            liveSummaries = liveSummaries,
            catalogSummaries = catalogSummaries,
            resetCatalogCountsToZero = false,
        )
    }

    /**
     * Combines authoritative citywide [liveSummaries] with the full [staticCatalog] so every
     * known Turin GTT line appears (including Turin's METRO), while lines with no live buses
     * right now accurately report `activeVehicleCount = 0` (never preserving stale counts).
     */
    fun mergeLiveSummariesWithStaticCatalog(
        liveSummaries: List<LineSummary>,
        staticCatalog: List<LineSummary>,
    ): List<LineSummary> {
        return mergeCatalogAndLive(
            liveSummaries = liveSummaries,
            catalogSummaries = staticCatalog,
            resetCatalogCountsToZero = true,
        )
    }

    private fun mergeCatalogAndLive(
        liveSummaries: List<LineSummary>,
        catalogSummaries: List<LineSummary>,
        resetCatalogCountsToZero: Boolean,
    ): List<LineSummary> {
        val byCode = LinkedHashMap<String, LineSummary>(catalogSummaries.size + liveSummaries.size + 1)
        byCode[GttIdentifiers.LINE_CODE_METRO] = METRO_LINE_SUMMARY

        for (entry in catalogSummaries) {
            val key = GttIdentifiers.normalizeGttLineCode(entry.lineCode)
            if (key.isEmpty() || key == "?") continue
            val existing = byCode[key]
            val count = if (resetCatalogCountsToZero) 0 else entry.activeVehicleCount
            byCode[key] = if (existing == null) {
                entry.copy(lineCode = key, activeVehicleCount = count)
            } else {
                existing.copy(
                    rawRouteIds = existing.rawRouteIds + entry.rawRouteIds,
                    activeVehicleCount = if (resetCatalogCountsToZero) 0 else maxOf(existing.activeVehicleCount, count),
                )
            }
        }

        // Cross-link any static catalog entry whose rawRouteIds (e.g. GTFS route_id = "13PU"
        // paired with route_short_name = "13+") normalize to a live lineCode so mismatched
        // route_id/shortName pairs in GTT feeds never spawn 0-vehicle duplicate entries.
        val aliasToCatalogKey = HashMap<String, String>(byCode.size * 2)
        for ((catalogKey, summary) in byCode) {
            for (rawId in summary.rawRouteIds) {
                val normAlias = GttIdentifiers.normalizeGttLineCode(rawId)
                if (normAlias.isNotEmpty() && normAlias != "?" && normAlias != catalogKey && !byCode.containsKey(normAlias)) {
                    aliasToCatalogKey.putIfAbsent(normAlias, catalogKey)
                }
            }
        }

        for (entry in liveSummaries) {
            val key = GttIdentifiers.normalizeGttLineCode(entry.lineCode)
            if (key.isEmpty() || key == "?") continue
            var existing = byCode[key]
            if (existing == null) {
                val aliasedKey = aliasToCatalogKey[key]
                    ?: entry.rawRouteIds.firstNotNullOfOrNull { raw ->
                        val normRaw = GttIdentifiers.normalizeGttLineCode(raw)
                        aliasToCatalogKey[normRaw]
                    }
                if (aliasedKey != null && aliasedKey != GttIdentifiers.LINE_CODE_METRO) {
                    val removed = byCode.remove(aliasedKey)
                    if (removed != null) {
                        existing = removed.copy(lineCode = key)
                    }
                }
            }
            byCode[key] = if (existing == null) {
                entry.copy(lineCode = key)
            } else {
                existing.copy(
                    rawRouteIds = existing.rawRouteIds + entry.rawRouteIds,
                    activeVehicleCount = if (resetCatalogCountsToZero) {
                        entry.activeVehicleCount
                    } else {
                        maxOf(existing.activeVehicleCount, entry.activeVehicleCount)
                    },
                )
            }
        }
        return byCode.values.sortedWith(GtfsRtProtobufParser.lineCodeComparator)
    }

    /**
     * Returns `true` ONLY when there is positive, corroborated proof that citywide line counts
     * are missing strictly because GTT/BusOne upstream `VehiclePositions` feeds returned empty, or nearly so
     * (never masking app, network, or parsing failures, user-locked MaTO mode, or 0-service night hours).
     */
    fun isGlobalLineCountsUpstreamEmpty(
        sourceStatuses: List<DataSourceStatus>,
        dataSourceMode: DataSourceMode,
    ): Boolean {
        if (dataSourceMode == DataSourceMode.MATO_LIVE) return false
        val gttStatus = sourceStatuses.firstOrNull { it.id == "gtt_official" }
        val busOneStatus = sourceStatuses.firstOrNull { it.id == "busone_proxy" }
        val requiredGlobalFeeds = when (dataSourceMode) {
            DataSourceMode.AUTO -> {
                if (gttStatus == null || busOneStatus == null) return false
                listOf(gttStatus, busOneStatus)
            }
            DataSourceMode.GTT_OFFICIAL -> listOfNotNull(gttStatus)
            DataSourceMode.BUSONE_PROXY -> listOfNotNull(busOneStatus)
            DataSourceMode.MATO_LIVE -> return false
        }
        if (requiredGlobalFeeds.isEmpty()) return false
        if (!requiredGlobalFeeds.all { it.isOnline }) return false
        val vehicles = requiredGlobalFeeds.maxOf { it.itemCount }
        if (vehicles > 0) {
            // A blackout can leave one vehicle behind: on 30/12 GTT sent a single bus of line 67, and the picker listed every other
            // line as "with no vehicles now" while line 4 had trams. Healthy feeds never fell below 0.6 vehicles per trip in 4820 reads.
            val trips = sourceStatuses.firstOrNull { it.id == "gtt_trip_updates" && it.isOnline }?.itemCount ?: 0
            return trips >= MIN_TRIPS_TO_JUDGE_COUNTS && vehicles * MIN_TRIPS_PER_LEFTOVER_VEHICLE <= trips
        }

        val tripUpdatesAlive = sourceStatuses.any {
            it.id == "gtt_trip_updates" && it.isOnline && it.itemCount > 0
        }
        val matoLiveAlive = sourceStatuses.any {
            it.id == "mato_live" && it.isOnline && it.itemCount > 0
        }
        return tripUpdatesAlive || matoLiveAlive
    }
}
