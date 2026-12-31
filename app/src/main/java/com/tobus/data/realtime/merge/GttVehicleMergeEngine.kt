package com.tobus.data.realtime.merge

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.diagnostics.compactSourceTag
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.data.model.transit.LineSummary
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.health.SourceHealthReport
import com.tobus.data.realtime.health.SourceHealthTracker

/**
 * Pure, stateless engine responsible for multi-source GTT vehicle merging, TripUpdates enrichment,
 * line catalog reconciliation, and incremental line-summary updates.
 *
 * Kept free of Android framework state so all merging, zombie-filtering, and catalog deduplication
 * rules remain deterministically unit-testable on the JVM.
 */
internal object GttVehicleMergeEngine {

    const val MAX_VEHICLE_ZOMBIE_AGE_SECONDS = 360L
    const val MATO_PRECEDENCE_WINDOW_SECONDS = 25L
    /** GTT repeats a fix every 20-60 s and MaTO every 5-20: past this no real source is following the vehicle. */
    const val REAL_GPS_SILENT_AFTER_SECONDS = 75L
    const val OVERLAY_HTTP_CACHE_TTL_MS = 120_000L
    const val MATO_UNCORROBORATED_SILENT_TTL_MS = 75_000L
    const val MATO_UNCORROBORATED_MAX_GPS_AGE_SECONDS = 120L
    const val VERIFIED_DROPOUT_GRACE_MS = 55_000L
    private const val MOVING_BEATS_STUCK_MAX_LAG_SECONDS = 30L
    private const val MIN_TRIPS_TO_JUDGE_COUNTS = 20
    private const val MIN_TRIPS_PER_LEFTOVER_VEHICLE = 20
    private const val SAME_LINE_CORROBORATION_MAX_DIST_METERS = 1_200.0
    private const val RETAINED_CORROBORATION_MAX_DIST_METERS = 500.0
    internal const val RETAINED_TRIP_UPDATE_MAX_AGE_SECONDS = 180L
    internal const val RETAINED_TRIP_UPDATE_MAX_CANDIDATE_GPS_AGE_SECONDS = 240L
    internal const val RETAINED_TRIP_UPDATE_MAX_STAGED_AGE_MS = 180_000L

    /** GTT keeps publishing the run of a vehicle that went silent (over 20 minutes seen on 25/12/2026): too old to trust. */
    private const val TRIP_LINK_MAX_AGE_SEC = 600L

    data class VehicleKinematicPose(
        val lineCode: String,
        val lat: Double,
        val lon: Double,
        val timestampSeconds: Long,
        val observedAtMillis: Long,
        val sourceName: String = "",
        val strikeCount: Int = 0,
        val lastOutlierAtMillis: Long = 0L,
        val lastOutlierLat: Double? = null,
        val lastOutlierLon: Double? = null,
        val lastOutlierTimestampSeconds: Long = 0L,
        val lastOutlierSourceName: String = "",
        val quarantinedUntilMillis: Long = 0L,
        val lastPacketFetchedAtMillis: Long = 0L,
        val calmConfirmCount: Int = 0,
        val busOneGap: BusOneGap = BusOneGap(),
    )

    /** BusOne filling the GPS gaps of one vehicle: the last real fix before it took over, and until when it is not to be believed. */
    data class BusOneGap(
        val lastRealLat: Double? = null,
        val lastRealLon: Double? = null,
        val lastRealTimestampSeconds: Long = 0L,
        val distrustedUntilMillis: Long = 0L,
    )

    data class VerifiedBusGraceEntry(
        val bus: BusVehicle,
        val confirmedAtMillis: Long,
    )

    fun isKinematicJumpImpossible(
        prev: VehicleKinematicPose,
        next: BusVehicle,
        nowMillis: Long,
    ): Boolean = GttVehicleMergeKinematics.isKinematicJumpImpossible(prev, next, nowMillis)

    private fun isRealGpsSource(sourceName: String): Boolean =
        sourceName == "MaTO Live" || sourceName == "GTT Ufficiale"

    val METRO_LINE_SUMMARY = LineSummary(
        lineCode = GtfsRtProtobufParser.LINE_CODE_METRO,
        rawRouteIds = setOf("METRO", "M1", "M1U"),
        activeVehicleCount = 0,
    )

    /**
     * Returns [rawVehicles] only while the cached HTTP poll snapshot is still within [ttlMillis],
     * preventing stale GTFS-RT snapshots from contaminating high-frequency MaTO MQTT overlays.
     */
    fun filterFreshOverlayVehicles(
        rawVehicles: List<BusVehicle>,
        fetchedAtMillis: Long,
        nowMillis: Long,
        ttlMillis: Long = OVERLAY_HTTP_CACHE_TTL_MS,
    ): List<BusVehicle> {
        if (rawVehicles.isEmpty() || fetchedAtMillis <= 0L) return emptyList()
        return if ((nowMillis - fetchedAtMillis) <= ttlMillis) rawVehicles else emptyList()
    }

    /**
     * Trims silent/stale MaTO-only records whenever healthy official GTFS-RT feeds (GTT Ufficiale
     * or BusOne Proxy) are online and actively tracking the network without reporting that bus.
     *
     * - When [healthyOfficialGtfsOnline] is `false` (official feeds offline/frozen or fixed MaTO mode),
     *   all [matoVehicles] are preserved at full TTL so MaTO fallback remains seamless.
     * - When [healthyOfficialGtfsOnline] is `true`, any MaTO vehicle corroborated by an active
     *   non-zombie GTT/BusOne entry is always kept; an uncorroborated MaTO-only vehicle is dropped
     *   if it has been silent for > 75s, has GPS age > 120s, or lacks an explicit timestamp in
     *   [isWidgetFastMode] (preventing stale GraphQL entries from causing widget count swings).
     */
    fun filterStaleUncorroboratedMato(
        matoVehicles: List<BusVehicle>,
        gttVehicles: List<BusVehicle>,
        busOneVehicles: List<BusVehicle>,
        healthyOfficialGtfsOnline: Boolean,
        nowMillis: Long,
        isWidgetFastMode: Boolean = false,
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
    ): List<BusVehicle> {
        if (matoVehicles.isEmpty() || !healthyOfficialGtfsOnline) return matoVehicles
        val nowSec = nowMillis / 1000L
        val activeOfficialIds = HashSet<String>(gttVehicles.size + busOneVehicles.size)
        for (v in gttVehicles) {
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            if (ts > 0L && (nowSec - ts) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
            val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
            if (cid.isNotEmpty()) activeOfficialIds.add(cid)
        }
        for (v in busOneVehicles) {
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            if (ts > 0L && (nowSec - ts) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
            val cid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
            if (cid.isNotEmpty()) activeOfficialIds.add(cid)
        }
        return matoVehicles.filter { bus ->
            val cid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            if (cid.isNotEmpty() && cid in activeOfficialIds) return@filter true
            if (isWidgetFastMode && !bus.hasExplicitTimestamp && !bus.hasRecentPhysicalMovement(nowMillis, 60L)) {
                onDecision?.invoke(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = bus.lineCode,
                        stage = "MATO_FILTER",
                        action = "DROPPED",
                        reason = "mato_widget_no_explicit_ts",
                        detail = "officialOnline=true widgetFast=true",
                    ),
                )
                return@filter false
            }
            val silentAgeMs = (nowMillis - bus.fetchedAtMillis).coerceAtLeast(0L)
            if (silentAgeMs > MATO_UNCORROBORATED_SILENT_TTL_MS) {
                onDecision?.invoke(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = bus.lineCode,
                        stage = "MATO_FILTER",
                        action = "DROPPED",
                        reason = "mato_uncorroborated_silent_ttl(${silentAgeMs / 1000L}s>${MATO_UNCORROBORATED_SILENT_TTL_MS / 1000L}s)",
                        detail = "officialOnline=true notInOfficialFeeds=true",
                    ),
                )
                return@filter false
            }
            val gpsAgeSec = bus.gpsAgeSeconds(nowMillis)
            if (gpsAgeSec != null && gpsAgeSec > MATO_UNCORROBORATED_MAX_GPS_AGE_SECONDS) {
                onDecision?.invoke(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = bus.lineCode,
                        stage = "MATO_FILTER",
                        action = "DROPPED",
                        reason = "mato_uncorroborated_gps_age(${gpsAgeSec}s>${MATO_UNCORROBORATED_MAX_GPS_AGE_SECONDS}s)",
                        detail = "officialOnline=true silent=${silentAgeMs / 1000L}s",
                    ),
                )
                return@filter false
            }
            true
        }
    }

    /**
     * Enriches live [vehicles] with real-time schedule delay and next-stop metadata from
     * GTFS-RT [activeTripUpdates], matching by normalized `tripId` first and canonical fleet ID second.
     */
    fun enrichWithTripUpdates(
        vehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
    ): List<BusVehicle> {
        if (vehicles.isEmpty() || activeTripUpdates.isEmpty()) return vehicles
        val tripByTripId = HashMap<String, TripDelayInfo>(activeTripUpdates.size)
        val tripByVehicleId = HashMap<String, TripDelayInfo>(activeTripUpdates.size)
        for (tu in activeTripUpdates) {
            GtfsRtProtobufParser.normalizeTripId(tu.tripId)?.let { tripByTripId[it] = tu }
            val rawVid = tu.vehicleId?.trim()?.takeIf { it.isNotEmpty() }
            if (rawVid != null) {
                tripByVehicleId[rawVid] = tu
                val canonVid = GtfsRtProtobufParser.canonicalFleetId(rawVid)
                if (canonVid.isNotEmpty()) {
                    tripByVehicleId[canonVid] = tu
                }
            }
        }
        return vehicles.map { bus ->
            val normTrip = GtfsRtProtobufParser.normalizeTripId(bus.tripId)
            val canonVid = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
            val tripMatch = normTrip?.let { tripByTripId[it] }?.takeIf { tu ->
                tu.routeId.isNullOrBlank() ||
                    GtfsRtProtobufParser.normalizeGttLineCode(tu.routeId).equals(bus.lineCode, ignoreCase = true)
            }
            val vehMatch = (tripByVehicleId[canonVid] ?: tripByVehicleId[bus.vehicleId.trim()])?.takeIf { tu ->
                val tuTrip = GtfsRtProtobufParser.normalizeTripId(tu.tripId)
                val tripConflicts = normTrip != null &&
                    tuTrip != null &&
                    !normTrip.equals(tuTrip, ignoreCase = true)
                !tripConflicts && (
                    tu.routeId.isNullOrBlank() ||
                        GtfsRtProtobufParser.normalizeGttLineCode(tu.routeId).equals(bus.lineCode, ignoreCase = true)
                    )
            }
            val tu = tripMatch ?: vehMatch
            if (tu == null) {
                bus
            } else {
                bus.copy(
                    contributingSources = bus.contributingSources + "TripUpdates",
                    directionId = bus.directionId ?: tu.directionId?.takeIf { it == 0 || it == 1 },
                    delaySeconds = tu.delaySeconds ?: bus.delaySeconds,
                    nextStopId = tu.nextStopId ?: bus.nextStopId ?: bus.stopId,
                )
            }
        }
    }

    /**
     * Fills missing `directionId` on vehicles of [targetLine] using explicit GTFS static
     * `tripId -> direction_id` mappings so cold-start vehicles display the right direction color
     * and track-aligned arrow immediately before their first physical movement update.
     *
     * GTT's positions carry no run: usually BusOne or MaTO add it. Until they answer (first seconds after opening the
     * app) the run comes from GTT's own [activeTripUpdates]. Without it the direction was guessed from the heading: on
     * 25/12/2026 at 11:39 tram 1364, leaving stop 1949, was announced there "in 10 min" as live. Only a run that has
     * already departed counts, because GTT ties the next one to the vehicle minutes before the turnaround. Measured on the
     * whole network (2,734 readings): vehicles taken for approaching while going the other way from 74 to 23, no new one.
     * Known limit: a vehicle leaving its terminus early keeps the finished run for a few minutes (4 right ones lost).
     *
     * Safety guards:
     * - Never overwrites an already-declared `bus.directionId`.
     * - Skips completely if [routePatterns] come from Overpass OSM (`osm_*`), whose 0/1 direction
     *   indices are assigned by relation size rather than GTT's GTFS `direction_id`.
     */
    fun enrichMissingDirectionsFromStaticTrips(
        vehicles: List<BusVehicle>,
        targetLine: String?,
        tripDirections: Map<String, Int>,
        routePatterns: List<com.tobus.data.model.transit.RoutePattern> = emptyList(),
        activeTripUpdates: List<TripDelayInfo> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): List<BusVehicle> {
        val normTarget = targetLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return vehicles
        if (vehicles.isEmpty() || tripDirections.isEmpty()) return vehicles
        if (routePatterns.any { it.id.startsWith("osm_", ignoreCase = true) }) return vehicles

        val nowSec = nowMillis / 1000L
        val departedRunByVehicle = activeTripUpdates
            .filter { tu ->
                tu.vehicleId != null &&
                    tu.startEpochSeconds != null && tu.startEpochSeconds <= nowSec &&
                    nowSec - tu.timestampSeconds <= TRIP_LINK_MAX_AGE_SEC
            }
            .sortedBy { it.startEpochSeconds }
            .associateBy { it.vehicleId } // the last one departed wins; of another line, it is not in [tripDirections]

        var anyChanged = false
        val out = ArrayList<BusVehicle>(vehicles.size)
        for (bus in vehicles) {
            if (bus.directionId == null && bus.lineCode.equals(normTarget, ignoreCase = true)) {
                fun directionOf(tripId: String?) =
                    GtfsRtProtobufParser.normalizeTripId(tripId)?.let { tripDirections[it] }?.takeIf { it == 0 || it == 1 }
                val staticDir = directionOf(bus.tripId)
                    ?: directionOf(departedRunByVehicle[GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId)]?.tripId)
                if (staticDir != null) {
                    out.add(bus.copy(directionId = staticDir))
                    anyChanged = true
                    continue
                }
            }
            out.add(bus)
        }
        return if (anyChanged) out else vehicles
    }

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
        byCode[GtfsRtProtobufParser.LINE_CODE_METRO] = METRO_LINE_SUMMARY

        for (entry in catalogSummaries) {
            val key = GtfsRtProtobufParser.normalizeGttLineCode(entry.lineCode)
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
                val normAlias = GtfsRtProtobufParser.normalizeGttLineCode(rawId)
                if (normAlias.isNotEmpty() && normAlias != "?" && normAlias != catalogKey && !byCode.containsKey(normAlias)) {
                    aliasToCatalogKey.putIfAbsent(normAlias, catalogKey)
                }
            }
        }

        for (entry in liveSummaries) {
            val key = GtfsRtProtobufParser.normalizeGttLineCode(entry.lineCode)
            if (key.isEmpty() || key == "?") continue
            var existing = byCode[key]
            if (existing == null) {
                val aliasedKey = aliasToCatalogKey[key]
                    ?: entry.rawRouteIds.firstNotNullOfOrNull { raw ->
                        val normRaw = GtfsRtProtobufParser.normalizeGttLineCode(raw)
                        aliasToCatalogKey[normRaw]
                    }
                if (aliasedKey != null && aliasedKey != GtfsRtProtobufParser.LINE_CODE_METRO) {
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
     * Merges live vehicles from MaTO Live, GTT Official GTFS-RT, and BusOne Proxy strictly
     * by physical `vehicleId`:
     * 1. Non-frozen sources ALWAYS defeat frozen sources (immune to fake-fresh timestamps from
     *    stalled VSGTT/GTFS-RT feeds!).
     * 2. Per-vehicle confirmed movement ALWAYS defeats a stuck competitor when coordinates diverge.
     * 3. Never drops unique vehicles from a frozen source when no healthier source reports them
     *    (zero bus loss during partial fallbacks).
     * 4. Prevents cross-line ghost vehicles when a physical bus switches line (e.g., 12 -> 14)
     *    and avoids copying stale heading/stop metadata from a frozen/diverged losing feed.
     */
    fun mergeMultiSourceVehicles(
        matoVehicles: List<BusVehicle>,
        gttVehicles: List<BusVehicle>,
        busOneVehicles: List<BusVehicle>,
        nowMillis: Long,
        focusLine: String? = null,
        sourceReports: Map<String, SourceHealthReport> = emptyMap(),
        previousPoses: Map<String, VehicleKinematicPose> = emptyMap(),
        matoRetainedCandidates: List<BusVehicle> = emptyList(),
        activeTripUpdates: List<TripDelayInfo> = emptyList(),
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
    ): List<BusVehicle> {
        val nowSec = nowMillis / 1000L
        val normFocus = focusLine?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        fun isFocusedLine(line: String): Boolean = normFocus != null && line.equals(normFocus, ignoreCase = true)

        // Retained MaTO candidates are NEVER injected standalone!
        // - Whenever GTT Ufficiale or BusOne Proxy has vehicles (normal daytime operation),
        //   promote ONLY those strictly corroborated by an active non-zombie GTT/BusOne vehicle
        //   on the same line within 500m, capping timestamp so official coordinates always win.
        // - Exclusively when BOTH GTT Ufficiale AND BusOne Proxy return zero vehicles (MaTO-only
        //   evening fallback), allow strict corroboration against fresh, actively-running GTFS-RT
        //   TripUpdates (same line, exact tripId or physical vehicleId+fresh explicit GPS, upcoming
        //   stop prediction right now, non-depot, zero duplicates against live MaTO).
        val corroboratedRetained = if (matoRetainedCandidates.isEmpty()) {
            emptyList()
        } else if (gttVehicles.isEmpty() && busOneVehicles.isEmpty()) {
            corroborateRetainedWithActiveTripUpdates(
                matoRetainedCandidates = matoRetainedCandidates,
                liveMatoVehicles = matoVehicles,
                activeTripUpdates = activeTripUpdates,
                nowMillis = nowMillis,
                nowSec = nowSec,
                isFocusedLine = ::isFocusedLine,
                onDecision = onDecision,
            )
        } else {
            val officialById = HashMap<String, BusVehicle>(gttVehicles.size + busOneVehicles.size)
            for (official in gttVehicles) {
                val ts = if (official.timestampSeconds > 1_000_000_000_000L) official.timestampSeconds / 1000L else official.timestampSeconds
                if (ts > 0L && (nowSec - ts) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
                val cid = GtfsRtProtobufParser.canonicalFleetId(official.vehicleId)
                if (cid.isNotEmpty()) officialById.putIfAbsent(cid, official)
            }
            for (official in busOneVehicles) {
                val ts = if (official.timestampSeconds > 1_000_000_000_000L) official.timestampSeconds / 1000L else official.timestampSeconds
                if (ts > 0L && (nowSec - ts) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
                val cid = GtfsRtProtobufParser.canonicalFleetId(official.vehicleId)
                if (cid.isNotEmpty()) officialById.putIfAbsent(cid, official)
            }
            matoRetainedCandidates.mapNotNull { candidate ->
                val cid = GtfsRtProtobufParser.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
                val match = officialById[cid]
                if (match == null) {
                    if (onDecision != null && isFocusedLine(candidate.lineCode)) {
                        onDecision(
                            PipelineBusDecision(
                                vehicleId = cid,
                                lineCode = candidate.lineCode,
                                stage = "RETAINED_STAGE",
                                action = "STAGED",
                                reason = "retained_no_official_match",
                                detail = "notInActiveGttOrBusOne",
                            ),
                        )
                    }
                    return@mapNotNull null
                }
                if (!match.lineCode.equals(candidate.lineCode, ignoreCase = true)) {
                    if (onDecision != null && (isFocusedLine(candidate.lineCode) || isFocusedLine(match.lineCode))) {
                        onDecision(
                            PipelineBusDecision(
                                vehicleId = cid,
                                lineCode = candidate.lineCode,
                                stage = "RETAINED_STAGE",
                                action = "STAGED",
                                reason = "retained_line_mismatch(ret=${candidate.lineCode},off=${match.lineCode})",
                                detail = "officialSrc=${match.sourceName}",
                            ),
                        )
                    }
                    return@mapNotNull null
                }
                val retDistMeters = SourceHealthTracker.haversineMeters(
                    candidate.latitude,
                    candidate.longitude,
                    match.latitude,
                    match.longitude,
                )
                if (retDistMeters > RETAINED_CORROBORATION_MAX_DIST_METERS) {
                    if (onDecision != null && isFocusedLine(candidate.lineCode)) {
                        onDecision(
                            PipelineBusDecision(
                                vehicleId = cid,
                                lineCode = candidate.lineCode,
                                stage = "RETAINED_STAGE",
                                action = "STAGED",
                                reason = "retained_spatial_mismatch(dist=${retDistMeters.toInt()}m)",
                                detail = "officialSrc=${compactSourceTag(match.sourceName)} maxDist=${RETAINED_CORROBORATION_MAX_DIST_METERS.toInt()}m",
                            ),
                        )
                    }
                    return@mapNotNull null
                }
                val matchTs = if (match.timestampSeconds > 1_000_000_000_000L) match.timestampSeconds / 1000L else match.timestampSeconds
                // Keep timestamp strictly older than official so official pose wins while enriching metadata
                val cappedTs = if (matchTs > 0L) (matchTs - MATO_PRECEDENCE_WINDOW_SECONDS - 1L).coerceAtLeast(1L) else candidate.timestampSeconds
                if (onDecision != null && isFocusedLine(candidate.lineCode)) {
                    onDecision(
                        PipelineBusDecision(
                            vehicleId = cid,
                            lineCode = candidate.lineCode,
                            stage = "RETAINED_STAGE",
                            action = "PROMOTED",
                            reason = "retained_corroborated_by_${compactSourceTag(match.sourceName)}",
                            detail = "dist=${retDistMeters.toInt()}m cappedTs=$cappedTs matchTs=$matchTs",
                        ),
                    )
                }
                candidate.copy(
                    timestampSeconds = cappedTs,
                    isMqttRetained = false,
                )
            }
        }
        val corroboratedRetainedKeys = corroboratedRetained
            .mapNotNullTo(HashSet()) { GtfsRtProtobufParser.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() }.takeIf { k -> k.isNotEmpty() } }

        val allRaw = buildList(matoVehicles.size + corroboratedRetained.size + gttVehicles.size + busOneVehicles.size) {
            addAll(matoVehicles.filterNot { it.isMqttRetained })
            addAll(corroboratedRetained)
            addAll(gttVehicles)
            addAll(busOneVehicles)
        }
        if (allRaw.isEmpty()) return emptyList()

        // Live MaTO MQTT frames arrive in real time without an explicit timestamp field in their JSON payload;
        // when GTT/BusOne stay frozen past 6 minutes while MaTO is streaming live, zombie filtering must stay active
        // so frozen HTTP vehicles cannot resurrect and yank a bus kilometres backwards (line 4 #6035, 30/12/2026).
        val hasFreshLiveMato = matoVehicles.any { v ->
            if (v.isMqttRetained || v.sourceName != "MaTO Live" || v.timestampSeconds <= 0L) return@any false
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            (nowSec - ts) in -120L..MAX_VEHICLE_ZOMBIE_AGE_SECONDS
        }
        val explicitTsVehicles = allRaw.filter { it.hasExplicitTimestamp && it.timestampSeconds > 0L }
        val freshExplicitCount = explicitTsVehicles.count { v ->
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            ts > 0L && (nowSec - ts) in -120L..MAX_VEHICLE_ZOMBIE_AGE_SECONDS
        }
        val minRequiredFresh = if (explicitTsVehicles.size >= 25) 3 else 1
        val hasAnyFreshTelemetry = hasFreshLiveMato || if (explicitTsVehicles.isNotEmpty()) {
            freshExplicitCount >= minRequiredFresh
        } else {
            allRaw.any { v ->
                val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
                ts > 0L && (nowSec - ts) in -120L..MAX_VEHICLE_ZOMBIE_AGE_SECONDS
            }
        }

        val mergedByVehicleId = LinkedHashMap<String, BusVehicle>()
        val keyByLineAndTrip = HashMap<String, String>()

        fun normalizeIncoming(v: BusVehicle): BusVehicle {
            val canonVid = GtfsRtProtobufParser.canonicalFleetId(v.vehicleId)
            val canonLabel = GtfsRtProtobufParser.canonicalFleetId(v.label).ifBlank { canonVid }
            val normTrip = GtfsRtProtobufParser.normalizeTripId(v.tripId)
            val tsRaw = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            val clampedTs = if (tsRaw > nowSec + 120L) nowSec else tsRaw
            return if (canonVid == v.vehicleId &&
                canonLabel == v.label &&
                normTrip == v.tripId &&
                clampedTs == v.timestampSeconds
            ) {
                v
            } else {
                v.copy(
                    vehicleId = canonVid,
                    label = canonLabel,
                    tripId = normTrip,
                    timestampSeconds = clampedTs,
                )
            }
        }

        fun lineTripKey(lineCode: String, tripId: String?): String? {
            val cleanTrip = GtfsRtProtobufParser.normalizeTripId(tripId) ?: return null
            val cleanLine = lineCode.trim().uppercase()
            if (cleanLine.isEmpty()) return null
            return "$cleanLine|${cleanTrip.uppercase()}"
        }

        for (rawV in allRaw) {
            val rawVidTrimmed = rawV.vehicleId.trim()
            val v = normalizeIncoming(rawV)
            val vid = v.vehicleId
            if (vid.isEmpty()) continue

            // Drop zombie vehicles older than 6 minutes across ALL sources (including MaTO GraphQL)
            // whenever fresher telemetry is present
            if (hasAnyFreshTelemetry && v.timestampSeconds > 0L &&
                (nowSec - v.timestampSeconds) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS
            ) {
                if (onDecision != null && isFocusedLine(v.lineCode)) {
                    val ageSec = nowSec - v.timestampSeconds
                    onDecision(
                        PipelineBusDecision(
                            vehicleId = vid,
                            lineCode = v.lineCode,
                            stage = "MERGE_ZOMBIE",
                            action = "DROPPED",
                            reason = "zombie_gps_age(${compactSourceTag(v.sourceName)}:${ageSec}s>${MAX_VEHICLE_ZOMBIE_AGE_SECONDS}s)",
                            detail = "pos=${ToBusDiagnosticsLog.formatCoordPair(v.latitude, v.longitude)}",
                        ),
                    )
                }
                continue
            }

            val isMato = v.sourceName == "MaTO Live"
            var existingKey: String? = if (mergedByVehicleId.containsKey(vid)) vid else null
            if (existingKey == null) {
                val ltKey = lineTripKey(v.lineCode, v.tripId)
                val candidateKey = ltKey?.let { keyByLineAndTrip[it] }
                if (candidateKey != null && mergedByVehicleId.containsKey(candidateKey)) {
                    // Only merge by (lineCode, tripId) when at least one record used a non-physical fallback ID
                    // (never collapse two distinct physical fleet buses like #9320 and #9321!)
                    val bothPhysical = GtfsRtProtobufParser.isPhysicalFleetId(candidateKey) &&
                        GtfsRtProtobufParser.isPhysicalFleetId(vid)
                    if (!bothPhysical) {
                        existingKey = candidateKey
                    }
                }
            }

            val existing = existingKey?.let { mergedByVehicleId[it] }
            if (existing == null) {
                mergedByVehicleId[vid] = v
                lineTripKey(v.lineCode, v.tripId)?.let { keyByLineAndTrip[it] = vid }
                continue
            }

            val vReport = sourceReports[v.sourceName]
            val existingReport = sourceReports[existing.sourceName]
            val vFrozen = vReport?.isFrozenForLine(v.lineCode, focusLine) == true
            val existingFrozen = existingReport?.isFrozenForLine(existing.lineCode, focusLine) == true

            val vMoving = vReport?.confirmedMovingVehicleIds?.let {
                vid in it || rawVidTrimmed in it
            } == true
            val existingMoving = existingReport?.confirmedMovingVehicleIds?.let {
                existingKey in it || existing.vehicleId in it
            } == true
            val vStuck = vReport?.stuckVehicleIds?.let {
                vid in it || rawVidTrimmed in it
            } == true
            val existingStuck = existingReport?.stuckVehicleIds?.let {
                existingKey in it || existing.vehicleId in it
            } == true

            val distMeters = SourceHealthTracker.haversineMeters(
                v.latitude,
                v.longitude,
                existing.latitude,
                existing.longitude,
            )
            val coordsDiverge = distMeters >= 40.0

            val prevPose = previousPoses[vid] ?: previousPoses[existingKey]
            val vImplausible = prevPose != null && isKinematicJumpImpossible(prevPose, v, nowMillis)
            val existingImplausible = prevPose != null && isKinematicJumpImpossible(prevPose, existing, nowMillis)

            val vNotStaleVsExisting = v.timestampSeconds <= 0L || existing.timestampSeconds <= 0L ||
                (existing.timestampSeconds - v.timestampSeconds) <= MOVING_BEATS_STUCK_MAX_LAG_SECONDS
            val existingNotStaleVsV = existing.timestampSeconds <= 0L || v.timestampSeconds <= 0L ||
                (v.timestampSeconds - existing.timestampSeconds) <= MOVING_BEATS_STUCK_MAX_LAG_SECONDS

            val vHasMatoCorroboration = "MaTO Live" in v.contributingSources && v.contributingSources.size >= 2
            val existingHasMatoCorroboration = "MaTO Live" in existing.contributingSources && existing.contributingSources.size >= 2
            val vIsRealGps = isRealGpsSource(v.sourceName)
            val existingIsRealGps = isRealGpsSource(existing.sourceName)
            val vIsSoloBusOne = v.sourceName == "BusOne Proxy" && v.contributingSources.none(::isRealGpsSource)
            val existingIsSoloBusOne = existing.sourceName == "BusOne Proxy" && existing.contributingSources.none(::isRealGpsSource)

            val vCanBeatExistingByKinematics = existingImplausible && !vImplausible &&
                !GttVehicleMergeKinematics.isOlderConsistentFallback(older = v, newer = existing, distMeters = distMeters) &&
                !(existingHasMatoCorroboration && vIsSoloBusOne) &&
                !(existingIsRealGps && !existingFrozen && vIsSoloBusOne && vStuck)
            val existingCanBeatVByKinematics = vImplausible && !existingImplausible &&
                !GttVehicleMergeKinematics.isOlderConsistentFallback(older = existing, newer = v, distMeters = distMeters) &&
                !(vHasMatoCorroboration && existingIsSoloBusOne) &&
                !(vIsRealGps && !vFrozen && existingIsSoloBusOne && existingStuck)

            val rawBearingsOppose = v.bearing != null && existing.bearing != null &&
                GttFleetAnalyzer.angleDiffDeg(v.bearing.toDouble(), existing.bearing.toDouble()) >= 110.0

            fun isRealGpsFreshAgainstBusOne(real: BusVehicle, busOne: BusVehicle): Boolean {
                if (real.timestampSeconds <= 0L) return true
                val isBusOneNewer = busOne.timestampSeconds > real.timestampSeconds + MATO_PRECEDENCE_WINDOW_SECONDS
                val isGpsSilent = nowSec - real.timestampSeconds > REAL_GPS_SILENT_AFTER_SECONDS
                val hasGtt = real.sourceName == "GTT Ufficiale" || "GTT Ufficiale" in real.contributingSources
                // The vehicle was travelling when every real GPS went silent: it is still going, and BusOne is nearer
                // than the last fix. Measured on 30/12/2026 over 108 gaps longer than 75 s of the whole network: BusOne
                // nearer 87 times, the old fix 17. For a vehicle that was standing still BusOne invents the motion
                // (bus 9710: 830 m away while it had not moved; tram 9488: 773 m after GTT dropped out), and a stuck
                // or distrusted BusOne (tram 8020, 31/12/2026: frozen 805 m behind) must not override the last real fix.
                val wasTravelling = if (real === existing) existingMoving else vMoving
                val busOneStuck = if (busOne === existing) existingStuck else vStuck
                val isBusOneAlreadyFillingTheGap = prevPose?.sourceName == "BusOne Proxy"
                val isBusOneTrusted = nowMillis >= (prevPose?.busOneGap?.distrustedUntilMillis ?: 0L)
                if (isGpsSilent && isBusOneNewer && isBusOneTrusted &&
                    ((wasTravelling && !busOneStuck) || isBusOneAlreadyFillingTheGap)
                ) {
                    return false
                }
                // Solo MaTO older than a real GTT fix we already displayed must not yank the bus back
                // (line 2 #9617 on 30/12/2026; line 4 #8021 on 31/12/2026).
                val prevRealTs = prevPose?.let {
                    when {
                        isRealGpsSource(it.sourceName) && it.timestampSeconds > 0L -> it.timestampSeconds
                        it.sourceName == "BusOne Proxy" && it.busOneGap.lastRealTimestampSeconds > 0L -> it.busOneGap.lastRealTimestampSeconds
                        else -> null
                    }
                }
                if (prevRealTs != null && !hasGtt &&
                    real.timestampSeconds < prevRealTs - 15L &&
                    (busOne.timestampSeconds <= 0L || busOne.timestampSeconds >= prevRealTs)
                ) {
                    return false
                }
                return true
            }

            val existingIsMato = existing.sourceName == "MaTO Live"
            var winRule = "tie_breaker"
            val incomingWins = when {
                // Priority 0: Kinematical plausibility against recent pose defeats a teleporting glitch source,
                // without letting a 50-80s stale feed pull a fast-moving vehicle backwards into the past,
                // and without letting a solo BusOne pose lock out a MaTO-corroborated pair or a real GPS
                // source recovering while BusOne is stuck at old coordinates.
                vCanBeatExistingByKinematics -> { winRule = "kinematic_plausibility"; true }
                existingCanBeatVByKinematics -> { winRule = "kinematic_plausibility"; false }
                // Priority 1: Any non-frozen source beats a frozen source regardless of fake timestamps
                existingFrozen && !vFrozen -> { winRule = "non_frozen_beats_frozen"; true }
                vFrozen && !existingFrozen -> { winRule = "non_frozen_beats_frozen"; false }
                // Priority 2: Confirmed real movement on this vehicle beats a stuck competitor ONLY if
                // the moving source is not dramatically older (> 30s stale) than the competitor.
                // BusOne Proxy synthesizes interpolated movement on stationary buses (94.3% ts==header.ts,
                // 30/12/2026), so solo BusOne must never beat a healthy real GPS source via moving_beats_stuck.
                vMoving && existingStuck && coordsDiverge && vNotStaleVsExisting &&
                    !(vIsSoloBusOne && existingIsRealGps) -> {
                    winRule = "moving_beats_stuck"
                    true
                }
                existingMoving && vStuck && coordsDiverge && existingNotStaleVsV &&
                    !(existingIsSoloBusOne && vIsRealGps) -> {
                    winRule = "moving_beats_stuck"
                    false
                }
                // Priority 3: Healthy real GPS sources (MaTO Live / GTT Ufficiale) beat solo BusOne Proxy,
                // except while they are silent on a vehicle that was travelling: see isRealGpsFreshAgainstBusOne.
                vIsRealGps && existingIsSoloBusOne && isRealGpsFreshAgainstBusOne(v, existing) -> {
                    winRule = "real_gps_beats_busone_proxy"
                    true
                }
                existingIsRealGps && vIsSoloBusOne && isRealGpsFreshAgainstBusOne(existing, v) -> {
                    winRule = "real_gps_beats_busone_proxy"
                    false
                }
                // Priority 4: Healthy MaTO Live precedence window over healthy GTT Ufficiale
                isMato && !existingIsMato -> {
                    winRule = "mato_precedence_window"
                    existing.timestampSeconds <= 0L ||
                        v.timestampSeconds >= existing.timestampSeconds - MATO_PRECEDENCE_WINDOW_SECONDS
                }
                existingIsMato && !isMato -> {
                    winRule = "mato_precedence_window"
                    v.timestampSeconds > existing.timestampSeconds + MATO_PRECEDENCE_WINDOW_SECONDS
                }
                v.timestampSeconds != existing.timestampSeconds -> {
                    winRule = "fresher_timestamp"
                    v.timestampSeconds > existing.timestampSeconds
                }
                existing.sourceName == "MaTO Live" -> false
                v.sourceName == "MaTO Live" -> true
                existing.sourceName == "GTT Ufficiale" -> false
                v.sourceName == "GTT Ufficiale" -> true
                else -> false
            }

            val winner = if (incomingWins) v else existing
            val loser = if (incomingWins) existing else v
            val loserFrozen = if (incomingWins) existingFrozen else vFrozen
            val winnerMoving = if (incomingWins) vMoving else existingMoving
            val loserStuck = if (incomingWins) existingStuck else vStuck
            val loserImplausible = if (incomingWins) existingImplausible else vImplausible
            val winnerImplausible = if (incomingWins) vImplausible else existingImplausible
            val movingBeatStuckHere = winRule == "moving_beats_stuck" && winnerMoving && loserStuck
            val loserStaleDiverged = (loserFrozen || movingBeatStuckHere || loserImplausible || winRule == "real_gps_beats_busone_proxy") && coordsDiverge

            val sameLine = winner.lineCode.equals(loser.lineCode, ignoreCase = true)
            val ageDeltaSec = if (winner.timestampSeconds > 0L && loser.timestampSeconds > 0L) {
                kotlin.math.abs(winner.timestampSeconds - loser.timestampSeconds)
            } else {
                0L
            }
            // Normal travel drift between a live feed (e.g. MaTO 2s) and a lagging HTTP feed
            // (e.g. BusOne 175s) can easily reach 500–1200m at urban bus speeds (~36 km/h).
            val expectedNormalDriftMeters = 350.0 + ageDeltaSec * 10.0
            val isSignificantConflict = !sameLine ||
                loserFrozen ||
                loserImplausible ||
                winRule == "kinematic_plausibility" ||
                winRule == "non_frozen_beats_frozen" ||
                (winRule == "real_gps_beats_busone_proxy" && distMeters >= 180.0) ||
                distMeters >= expectedNormalDriftMeters
            if (onDecision != null && (isFocusedLine(winner.lineCode) || isFocusedLine(loser.lineCode)) && isSignificantConflict) {
                val wAge = winner.gpsAgeSeconds(nowMillis)
                val lAge = loser.gpsAgeSeconds(nowMillis)
                onDecision(
                    PipelineBusDecision(
                        vehicleId = winner.vehicleId,
                        lineCode = winner.lineCode,
                        stage = "MERGE",
                        action = "MERGE_CONFLICT",
                        reason = "${compactSourceTag(winner.sourceName)}>${compactSourceTag(loser.sourceName)}($winRule)",
                        detail = "dist=${distMeters.toInt()}m winAge=${wAge ?: -1}s loseAge=${lAge ?: -1}s loserStale=$loserStaleDiverged${if (!sameLine) " lineSwitch=${loser.lineCode}->${winner.lineCode}" else ""}",
                    ),
                )
            }

            // Prefer the real physical fleet matricola over a tripId fallback whenever both describe one bus
            val preferredPhysicalId = when {
                GtfsRtProtobufParser.isPhysicalFleetId(winner.vehicleId) -> winner.vehicleId
                winner.lineCode.equals(loser.lineCode, ignoreCase = true) &&
                    GtfsRtProtobufParser.isPhysicalFleetId(loser.vehicleId) -> loser.vehicleId
                else -> winner.vehicleId
            }
            val preferredLabel = if (GtfsRtProtobufParser.isPhysicalFleetId(preferredPhysicalId)) {
                preferredPhysicalId
            } else {
                winner.label.ifBlank { preferredPhysicalId }
            }

            val loserFromRetained = loser.sourceName == "MaTO Live" &&
                preferredPhysicalId in corroboratedRetainedKeys &&
                (winner.timestampSeconds > 0L && loser.timestampSeconds > 0L &&
                    (winner.timestampSeconds - loser.timestampSeconds) >= MATO_PRECEDENCE_WINDOW_SECONDS)

            val winnerTrip = GtfsRtProtobufParser.normalizeTripId(winner.tripId)
            val loserTrip = GtfsRtProtobufParser.normalizeTripId(loser.tripId)
            val sameLineTripConflict = winnerTrip != null &&
                loserTrip != null &&
                !winnerTrip.equals(loserTrip, ignoreCase = true)

            // Two sources that agree with each other and not with the last pose prove that the pose was wrong: they still confirm each other.
            // Tram 8008, 29/12/2026: BusOne stood still for two minutes and, with GTT left out here, beat MaTO and GTT 1.3 km further on.
            val bothDisagreeWithLastPose = winnerImplausible && loserImplausible && winner.sourceName != loser.sourceName
            val loserCanCorroborateSameLine = !loserFrozen &&
                (!loserImplausible || bothDisagreeWithLastPose) &&
                (!rawBearingsOppose || distMeters < 250.0) &&
                distMeters <= SAME_LINE_CORROBORATION_MAX_DIST_METERS

            val mergedBus = if (winner.lineCode.equals(loser.lineCode, ignoreCase = true)) {
                if (sameLineTripConflict) {
                    // Same line, different tripId (e.g. bus rolled over to next departure at capolinea while
                    // GTT/BusOne still reports previous run): never bleed old trip's directionId, bearing,
                    // or stopIds, but preserve corroborating source membership so active termini vehicles
                    // are never falsely treated as uncorroborated MaTO-only phantoms.
                    winner.copy(
                        vehicleId = preferredPhysicalId,
                        label = preferredLabel,
                        contributingSources = if (loserCanCorroborateSameLine) {
                            winner.contributingSources + loser.contributingSources
                        } else {
                            winner.contributingSources
                        },
                    )
                } else if (loserStaleDiverged || (loserFromRetained && coordsDiverge)) {
                    val maxExpectedSameTripDriftMeters = (140.0 + ageDeltaSec * 12.0).coerceAtMost(450.0)
                    val allowTripBorrow = !loserFromRetained &&
                        !(winRule == "real_gps_beats_busone_proxy" && distMeters >= 180.0) &&
                        !rawBearingsOppose &&
                        distMeters <= maxExpectedSameTripDriftMeters
                    val keepCorroboration = loserFromRetained || loserCanCorroborateSameLine
                    winner.copy(
                        vehicleId = preferredPhysicalId,
                        label = preferredLabel,
                        contributingSources = if (keepCorroboration) {
                            winner.contributingSources + loser.contributingSources
                        } else {
                            winner.contributingSources
                        },
                        directionId = winner.directionId ?: if (allowTripBorrow) loser.directionId else null,
                        tripId = winner.tripId ?: if (allowTripBorrow) loser.tripId else null,
                    )
                } else {
                    val maxExpectedSameTripDriftMeters = (140.0 + ageDeltaSec * 12.0).coerceAtMost(450.0)
                    val allowBearingBorrow = !(
                        rawBearingsOppose ||
                            (coordsDiverge && ageDeltaSec >= 60L) ||
                            distMeters >= 240.0 ||
                            ageDeltaSec >= 180L
                        )
                    val allowMetadataBorrow = !(
                        rawBearingsOppose ||
                            distMeters > maxExpectedSameTripDriftMeters ||
                            ageDeltaSec >= 180L
                        )
                    val allowOccupancyBorrow = allowMetadataBorrow &&
                        !loserFromRetained &&
                        winner.occupancyStatus == null &&
                        loser.occupancyStatus != null &&
                        winner.sourceName != "GTT Ufficiale" &&
                        "GTT Ufficiale" !in winner.contributingSources &&
                        (loser.timestampSeconds <= 0L || (nowSec - loser.timestampSeconds) <= 120L)
                    val keepCorroboration = loserCanCorroborateSameLine
                    winner.copy(
                        vehicleId = preferredPhysicalId,
                        label = preferredLabel,
                        contributingSources = if (keepCorroboration) {
                            winner.contributingSources + loser.contributingSources
                        } else {
                            winner.contributingSources
                        },
                        directionId = winner.directionId ?: if (allowMetadataBorrow) loser.directionId else null,
                        bearing = winner.bearing ?: if (allowBearingBorrow) loser.bearing else null,
                        speedKmh = winner.speedKmh ?: if (allowMetadataBorrow) loser.speedKmh else null,
                        stopId = winner.stopId ?: if (allowMetadataBorrow) loser.stopId else null,
                        nextStopId = winner.nextStopId ?: if (allowMetadataBorrow) loser.nextStopId else null,
                        tripId = winner.tripId ?: if (allowMetadataBorrow) loser.tripId else null,
                        delaySeconds = winner.delaySeconds ?: loser.delaySeconds,
                        occupancyStatus = winner.occupancyStatus ?: if (allowOccupancyBorrow) loser.occupancyStatus else null,
                    )
                }
            } else {
                // Physical vehicle switched lines: keep ONLY the fresher/moving line record and never
                // bleed the old line's tripId, stopId, or directionId onto the new line!
                winner.copy(vehicleId = preferredPhysicalId, label = preferredLabel)
            }

            if (existingKey != preferredPhysicalId) {
                mergedByVehicleId.remove(existingKey)
            }
            mergedByVehicleId[preferredPhysicalId] = mergedBus
            lineTripKey(mergedBus.lineCode, mergedBus.tripId)?.let {
                keyByLineAndTrip[it] = preferredPhysicalId
            }
        }

        return mergedByVehicleId.values.toList()
    }

    fun evaluateKinematicAnomalies(
        vehicles: List<BusVehicle>,
        kinematicPoses: MutableMap<String, VehicleKinematicPose>,
        nowMillis: Long,
        stuckBusOneIds: Set<String> = emptySet(),
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
        onQuarantine: ((BusVehicle, String) -> Unit)? = null,
    ): List<BusVehicle> = GttVehicleMergeKinematics.evaluateKinematicAnomalies(
        vehicles = vehicles,
        kinematicPoses = kinematicPoses,
        nowMillis = nowMillis,
        stuckBusOneIds = stuckBusOneIds,
        onDecision = onDecision,
        onQuarantine = onQuarantine,
    )

    fun applyVerifiedDropoutGrace(
        freshVehicles: List<BusVehicle>,
        graceCache: MutableMap<String, VerifiedBusGraceEntry>,
        focusLine: String?,
        nowMillis: Long,
        graceWindowMillis: Long = VERIFIED_DROPOUT_GRACE_MS,
        quarantinedIds: Set<String> = emptySet(),
        onDecision: ((PipelineBusDecision) -> Unit)? = null,
    ): List<BusVehicle> = GttVehicleMergeKinematics.applyVerifiedDropoutGrace(
        freshVehicles = freshVehicles,
        graceCache = graceCache,
        focusLine = focusLine,
        nowMillis = nowMillis,
        graceWindowMillis = graceWindowMillis,
        quarantinedIds = quarantinedIds,
        onDecision = onDecision,
    )

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        GttVehicleMergeKinematics.haversineMeters(lat1, lon1, lat2, lon2)

    fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        GttVehicleMergeKinematics.initialBearingDeg(lat1, lon1, lat2, lon2)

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

    /**
     * Strictly-gated MaTO-only evening fallback corroborator: promotes a staged MQTT retained
     * candidate ONLY when BOTH GTT Ufficiale and BusOne Proxy have 0 vehicles AND an actively
     * running, fresh (< 3 min) GTFS-RT `TripUpdate` with upcoming stop predictions proves the exact
     * same trip (or physical bus with fresh explicit GPS) is currently in service on the same line.
     */
    private fun corroborateRetainedWithActiveTripUpdates(
        matoRetainedCandidates: List<BusVehicle>,
        liveMatoVehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
        nowMillis: Long,
        nowSec: Long,
        isFocusedLine: (String) -> Boolean,
        onDecision: ((PipelineBusDecision) -> Unit)?,
    ): List<BusVehicle> {
        fun recordStaged(candidate: BusVehicle, cid: String, reason: String, detail: String) {
            if (onDecision != null && isFocusedLine(candidate.lineCode)) {
                onDecision(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = candidate.lineCode,
                        stage = "RETAINED_STAGE",
                        action = "STAGED",
                        reason = reason,
                        detail = detail,
                    ),
                )
            }
        }

        if (activeTripUpdates.isEmpty()) {
            for (candidate in matoRetainedCandidates) {
                val cid = GtfsRtProtobufParser.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
                recordStaged(candidate, cid, "retained_waiting_official_feeds", "gtt=0 busOne=0 tu=0")
            }
            return emptyList()
        }

        data class FreshActiveTripUpdate(
            val raw: TripDelayInfo,
            val normTripId: String?,
            val normVehicleId: String?,
            val normLine: String?,
        )

        val freshByTrip = HashMap<String, FreshActiveTripUpdate>(activeTripUpdates.size)
        val freshByVehicle = HashMap<String, FreshActiveTripUpdate>(activeTripUpdates.size)
        for (tu in activeTripUpdates) {
            val tuTs = if (tu.timestampSeconds > 1_000_000_000_000L) tu.timestampSeconds / 1000L else tu.timestampSeconds
            if (tuTs <= 0L || (nowSec - tuTs) !in -120L..RETAINED_TRIP_UPDATE_MAX_AGE_SECONDS) continue
            val hasActiveUpcomingStop = tu.stopPredictions.any { pred ->
                val ep = pred.departureEpochSeconds ?: pred.arrivalEpochSeconds
                ep != null && ep in (nowSec - 90L)..(nowSec + 2_400L)
            }
            if (!hasActiveUpcomingStop) continue
            val normTrip = GtfsRtProtobufParser.normalizeTripId(tu.tripId)?.uppercase()
            val normVeh = tu.vehicleId?.let { GtfsRtProtobufParser.canonicalFleetId(it) }?.takeIf { it.isNotEmpty() }
            val normLine = tu.routeId?.takeIf { it.isNotBlank() }?.let {
                GtfsRtProtobufParser.normalizeGttLineCode(it).takeIf { code -> code.isNotBlank() && code != "?" }
            }
            if (normTrip == null && normVeh == null) continue
            val entry = FreshActiveTripUpdate(tu, normTrip, normVeh, normLine)
            if (normTrip != null) {
                val prev = freshByTrip[normTrip]
                if (prev == null || tuTs > prev.raw.timestampSeconds) {
                    freshByTrip[normTrip] = entry
                }
            }
            if (normVeh != null) {
                val prev = freshByVehicle[normVeh]
                if (prev == null || tuTs > prev.raw.timestampSeconds) {
                    freshByVehicle[normVeh] = entry
                }
            }
        }

        if (freshByTrip.isEmpty() && freshByVehicle.isEmpty()) {
            for (candidate in matoRetainedCandidates) {
                val cid = GtfsRtProtobufParser.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
                recordStaged(candidate, cid, "retained_waiting_official_feeds", "gtt=0 busOne=0 tuFresh=0")
            }
            return emptyList()
        }

        val liveIds = HashSet<String>(liveMatoVehicles.size * 2)
        val liveLineTrips = HashSet<String>(liveMatoVehicles.size * 2)
        for (live in liveMatoVehicles) {
            if (live.isMqttRetained) continue
            val lid = GtfsRtProtobufParser.canonicalFleetId(live.vehicleId).ifBlank { live.vehicleId.trim() }
            if (lid.isNotEmpty()) liveIds.add(lid)
            val lTrip = GtfsRtProtobufParser.normalizeTripId(live.tripId)?.uppercase()
            if (lTrip != null && live.lineCode.isNotBlank()) {
                liveLineTrips.add("${live.lineCode.trim().uppercase()}|$lTrip")
            }
        }

        // Prefer physical fleet IDs and freshest staged candidates first to prevent any trip collision
        val orderedCandidates = matoRetainedCandidates.sortedWith(
            compareByDescending<BusVehicle> {
                GtfsRtProtobufParser.isPhysicalFleetId(
                    GtfsRtProtobufParser.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() },
                )
            }.thenByDescending { it.hasExplicitTimestamp }
                .thenByDescending { it.fetchedAtMillis },
        )

        val promoted = ArrayList<BusVehicle>()
        val claimedIds = HashSet<String>()
        val claimedLineTrips = HashSet<String>()

        for (candidate in orderedCandidates) {
            val cid = GtfsRtProtobufParser.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
            if (cid.isEmpty() || cid in liveIds || cid in claimedIds) continue

            val candLine = candidate.lineCode.trim().uppercase()
            val candTrip = GtfsRtProtobufParser.normalizeTripId(candidate.tripId)?.uppercase()
            val candLineTrip = if (candTrip != null && candLine.isNotEmpty()) "$candLine|$candTrip" else null
            if (candLineTrip != null && (candLineTrip in liveLineTrips || candLineTrip in claimedLineTrips)) {
                recordStaged(candidate, cid, "retained_trip_already_live", "trip=$candTrip")
                continue
            }

            if (GttFleetAnalyzer.resolveVehicleDepot(candidate, nowMillis = nowMillis) != null) {
                recordStaged(candidate, cid, "retained_in_depot_blocked", "depot=true")
                continue
            }

            val candTs = if (candidate.timestampSeconds > 1_000_000_000_000L) candidate.timestampSeconds / 1000L else candidate.timestampSeconds
            val candidateFresh = if (candidate.hasExplicitTimestamp && candTs > 0L) {
                (nowSec - candTs) in -120L..RETAINED_TRIP_UPDATE_MAX_CANDIDATE_GPS_AGE_SECONDS
            } else {
                (nowMillis - candidate.fetchedAtMillis) in 0L..RETAINED_TRIP_UPDATE_MAX_STAGED_AGE_MS
            }
            if (!candidateFresh) {
                recordStaged(candidate, cid, "retained_too_old_for_tu_fallback", "explicitTs=${candidate.hasExplicitTimestamp}")
                continue
            }

            var matched: FreshActiveTripUpdate? = null
            var matchKind = ""

            // Path 1: Exact tripId match (unique per run; rejects any mismatching physical vehicleId)
            if (candTrip != null) {
                val tuByTrip = freshByTrip[candTrip]
                if (tuByTrip != null) {
                    val lineOk = tuByTrip.normLine == null || tuByTrip.normLine.equals(candLine, ignoreCase = true)
                    val vehOk = tuByTrip.normVehicleId == null || tuByTrip.normVehicleId.equals(cid, ignoreCase = true)
                    if (lineOk && vehOk) {
                        matched = tuByTrip
                        matchKind = "tripId"
                    }
                }
            }

            // Path 2: Exact physical vehicleId match ONLY with fresh explicit GPS timestamp and non-conflicting tripId
            if (matched == null &&
                candidate.hasExplicitTimestamp &&
                GtfsRtProtobufParser.isPhysicalFleetId(cid)
            ) {
                val tuByVeh = freshByVehicle[cid]
                if (tuByVeh != null) {
                    val lineOk = tuByVeh.normLine != null && tuByVeh.normLine.equals(candLine, ignoreCase = true)
                    val tripConsistent = candTrip == null || tuByVeh.normTripId == null || candTrip == tuByVeh.normTripId
                    if (lineOk && tripConsistent) {
                        matched = tuByVeh
                        matchKind = "vehicleId_explicitTs"
                    }
                }
            }

            if (matched == null) {
                recordStaged(candidate, cid, "retained_no_active_trip_update_match", "gtt=0 busOne=0 tuFresh=${freshByTrip.size}")
                continue
            }

            val finalTrip = candTrip ?: matched.normTripId
            val finalLineTrip = if (finalTrip != null && candLine.isNotEmpty()) "$candLine|$finalTrip" else null
            if (finalLineTrip != null && (finalLineTrip in liveLineTrips || finalLineTrip in claimedLineTrips)) {
                recordStaged(candidate, cid, "retained_trip_already_claimed", "trip=$finalTrip")
                continue
            }

            claimedIds.add(cid)
            if (finalLineTrip != null) claimedLineTrips.add(finalLineTrip)

            if (onDecision != null && isFocusedLine(candidate.lineCode)) {
                val tuAgeSec = (nowSec - matched.raw.timestampSeconds).coerceAtLeast(0L)
                onDecision(
                    PipelineBusDecision(
                        vehicleId = cid,
                        lineCode = candidate.lineCode,
                        stage = "RETAINED_STAGE",
                        action = "PROMOTED",
                        reason = "retained_corroborated_by_trip_updates_mato_only",
                        detail = "match=$matchKind tuAge=${tuAgeSec}s trip=${finalTrip ?: "-"}",
                    ),
                )
            }

            promoted.add(
                candidate.copy(
                    tripId = candidate.tripId ?: matched.raw.tripId,
                    directionId = candidate.directionId ?: matched.raw.directionId,
                    isMqttRetained = false,
                    sourceName = "MaTO Live",
                    contributingSources = candidate.contributingSources + setOf("MaTO Live", "TripUpdates"),
                ),
            )
        }
        return promoted
    }
}
