package com.tobus.data.realtime.merge

import com.tobus.data.diagnostics.PipelineBusDecision
import com.tobus.data.model.fleet.GttFleetAnalyzer
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.model.transit.TripDelayInfo
import com.tobus.core.GttIdentifiers
import com.tobus.data.realtime.health.SourceHealthReport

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
    internal const val RETAINED_TRIP_UPDATE_MAX_AGE_SECONDS = 180L
    internal const val RETAINED_TRIP_UPDATE_MAX_CANDIDATE_GPS_AGE_SECONDS = 240L
    internal const val RETAINED_TRIP_UPDATE_MAX_STAGED_AGE_MS = 180_000L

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

    internal fun isRealGpsSource(sourceName: String): Boolean =
        sourceName == "MaTO Live" || sourceName == "GTT Ufficiale"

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
            val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
            if (cid.isNotEmpty()) activeOfficialIds.add(cid)
        }
        for (v in busOneVehicles) {
            val ts = if (v.timestampSeconds > 1_000_000_000_000L) v.timestampSeconds / 1000L else v.timestampSeconds
            if (ts > 0L && (nowSec - ts) > MAX_VEHICLE_ZOMBIE_AGE_SECONDS) continue
            val cid = GttIdentifiers.canonicalFleetId(v.vehicleId)
            if (cid.isNotEmpty()) activeOfficialIds.add(cid)
        }
        return matoVehicles.filter { bus ->
            val cid = GttIdentifiers.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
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

    /** Forwarding stub kept for `ToBus-Tools` `SondaTabelloniTest`. */
    fun enrichMissingDirectionsFromStaticTrips(
        vehicles: List<BusVehicle>,
        targetLine: String?,
        tripDirections: Map<String, Int>,
        routePatterns: List<com.tobus.data.model.transit.RoutePattern> = emptyList(),
        activeTripUpdates: List<TripDelayInfo> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): List<BusVehicle> = GttStaticDirectionEnricher.enrichMissingDirectionsFromStaticTrips(
        vehicles = vehicles,
        targetLine = targetLine,
        tripDirections = tripDirections,
        routePatterns = routePatterns,
        activeTripUpdates = activeTripUpdates,
        nowMillis = nowMillis,
    )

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

        // Step 1: Retained MaTO candidates are NEVER injected standalone!
        // - Whenever GTT Ufficiale or BusOne Proxy has vehicles (normal daytime operation),
        //   promote ONLY those strictly corroborated by an active non-zombie GTT/BusOne vehicle
        //   on the same line within 500m, capping timestamp so official coordinates always win.
        // - Exclusively when BOTH GTT Ufficiale AND BusOne Proxy return zero vehicles (MaTO-only
        //   evening fallback), allow strict corroboration against fresh, actively-running GTFS-RT
        //   TripUpdates (same line, exact tripId or physical vehicleId+fresh explicit GPS, upcoming
        //   stop prediction right now, non-depot, zero duplicates against live MaTO).
        val corroboratedRetained = resolveCorroboratedRetainedCandidates(
            matoRetainedCandidates = matoRetainedCandidates,
            matoVehicles = matoVehicles,
            gttVehicles = gttVehicles,
            busOneVehicles = busOneVehicles,
            activeTripUpdates = activeTripUpdates,
            nowMillis = nowMillis,
            nowSec = nowSec,
            normFocus = normFocus,
            onDecision = onDecision,
        )
        val corroboratedRetainedKeys = corroboratedRetained
            .mapNotNullTo(HashSet()) { GttIdentifiers.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() }.takeIf { k -> k.isNotEmpty() } }

        // Step 2: Combine lists in precedence order (MaTO, retained, GTT, BusOne)
        val allRaw = combineRawVehiclesInPrecedenceOrder(
            matoVehicles = matoVehicles,
            corroboratedRetained = corroboratedRetained,
            gttVehicles = gttVehicles,
            busOneVehicles = busOneVehicles,
        )
        if (allRaw.isEmpty()) return emptyList()

        // Step 3: Determine whether any source has fresh telemetry to keep zombie filtering active
        val hasAnyFreshTelemetry = hasFreshTelemetryForZombieFilter(
            matoVehicles = matoVehicles,
            allRaw = allRaw,
            nowSec = nowSec,
        )

        // Step 4: Merge vehicles strictly by physical vehicleId preserving LinkedHashMap output order
        val mergedByVehicleId = LinkedHashMap<String, BusVehicle>()
        val keyByLineAndTrip = HashMap<String, String>()

        for (rawV in allRaw) {
            val rawVidTrimmed = rawV.vehicleId.trim()
            val v = normalizeIncomingVehicle(rawV, nowSec)
            val vid = v.vehicleId
            if (vid.isEmpty()) continue

            if (isZombieVehicleAndLog(v, vid, hasAnyFreshTelemetry, nowSec, normFocus, onDecision)) {
                continue
            }

            val isMato = v.sourceName == "MaTO Live"
            val existingKey = findExistingMergeKey(v, vid, mergedByVehicleId, keyByLineAndTrip)
            val existing = existingKey?.let { mergedByVehicleId[it] }
            if (existing == null) {
                mergedByVehicleId[vid] = v
                lineTripKey(v.lineCode, v.tripId)?.let { keyByLineAndTrip[it] = vid }
                continue
            }

            val signals = computeMergePairSignals(
                v = v,
                vid = vid,
                rawVidTrimmed = rawVidTrimmed,
                existing = existing,
                existingKey = existingKey,
                focusLine = focusLine,
                sourceReports = sourceReports,
                previousPoses = previousPoses,
                nowMillis = nowMillis,
            )
            val winDecision = decideMergeWinner(
                v = v,
                existing = existing,
                isMato = isMato,
                signals = signals,
                nowSec = nowSec,
                nowMillis = nowMillis,
            )
            val outcome = resolveMergeOutcome(
                v = v,
                existing = existing,
                signals = signals,
                winDecision = winDecision,
            )
            recordSignificantMergeConflictIfNeeded(
                outcome = outcome,
                winRule = winDecision.winRule,
                distMeters = signals.distMeters,
                nowMillis = nowMillis,
                normFocus = normFocus,
                onDecision = onDecision,
            )

            val identity = resolvePreferredPhysicalIdentity(outcome)
            val preferredPhysicalId = identity.vehicleId
            val mergedBus = buildMergedVehicle(
                outcome = outcome,
                winRule = winDecision.winRule,
                signals = signals,
                identity = identity,
                corroboratedRetainedKeys = corroboratedRetainedKeys,
                nowSec = nowSec,
            )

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

    private fun resolveCorroboratedRetainedCandidates(
        matoRetainedCandidates: List<BusVehicle>,
        matoVehicles: List<BusVehicle>,
        gttVehicles: List<BusVehicle>,
        busOneVehicles: List<BusVehicle>,
        activeTripUpdates: List<TripDelayInfo>,
        nowMillis: Long,
        nowSec: Long,
        normFocus: String?,
        onDecision: ((PipelineBusDecision) -> Unit)?,
    ): List<BusVehicle> = if (matoRetainedCandidates.isEmpty()) {
        emptyList()
    } else if (gttVehicles.isEmpty() && busOneVehicles.isEmpty()) {
        corroborateRetainedWithActiveTripUpdates(
            matoRetainedCandidates = matoRetainedCandidates,
            liveMatoVehicles = matoVehicles,
            activeTripUpdates = activeTripUpdates,
            nowMillis = nowMillis,
            nowSec = nowSec,
            isFocusedLine = { line -> isFocusedLine(line, normFocus) },
            onDecision = onDecision,
        )
    } else {
        corroborateRetainedWithOfficialFeeds(
            matoRetainedCandidates = matoRetainedCandidates,
            gttVehicles = gttVehicles,
            busOneVehicles = busOneVehicles,
            nowSec = nowSec,
            normFocus = normFocus,
            onDecision = onDecision,
        )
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
    ): List<BusVehicle> = GttVehicleDropoutGrace.applyVerifiedDropoutGrace(
        freshVehicles = freshVehicles,
        graceCache = graceCache,
        focusLine = focusLine,
        nowMillis = nowMillis,
        graceWindowMillis = graceWindowMillis,
        quarantinedIds = quarantinedIds,
        onDecision = onDecision,
    )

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
                val cid = GttIdentifiers.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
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
            val normTrip = GttIdentifiers.normalizeTripId(tu.tripId)?.uppercase()
            val normVeh = tu.vehicleId?.let { GttIdentifiers.canonicalFleetId(it) }?.takeIf { it.isNotEmpty() }
            val normLine = tu.routeId?.takeIf { it.isNotBlank() }?.let {
                GttIdentifiers.normalizeGttLineCode(it).takeIf { code -> code.isNotBlank() && code != "?" }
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
                val cid = GttIdentifiers.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
                recordStaged(candidate, cid, "retained_waiting_official_feeds", "gtt=0 busOne=0 tuFresh=0")
            }
            return emptyList()
        }

        val liveIds = HashSet<String>(liveMatoVehicles.size * 2)
        val liveLineTrips = HashSet<String>(liveMatoVehicles.size * 2)
        for (live in liveMatoVehicles) {
            if (live.isMqttRetained) continue
            val lid = GttIdentifiers.canonicalFleetId(live.vehicleId).ifBlank { live.vehicleId.trim() }
            if (lid.isNotEmpty()) liveIds.add(lid)
            val lTrip = GttIdentifiers.normalizeTripId(live.tripId)?.uppercase()
            if (lTrip != null && live.lineCode.isNotBlank()) {
                liveLineTrips.add("${live.lineCode.trim().uppercase()}|$lTrip")
            }
        }

        // Prefer physical fleet IDs and freshest staged candidates first to prevent any trip collision
        val orderedCandidates = matoRetainedCandidates.sortedWith(
            compareByDescending<BusVehicle> {
                GttIdentifiers.isPhysicalFleetId(
                    GttIdentifiers.canonicalFleetId(it.vehicleId).ifBlank { it.vehicleId.trim() },
                )
            }.thenByDescending { it.hasExplicitTimestamp }
                .thenByDescending { it.fetchedAtMillis },
        )

        val promoted = ArrayList<BusVehicle>()
        val claimedIds = HashSet<String>()
        val claimedLineTrips = HashSet<String>()

        for (candidate in orderedCandidates) {
            val cid = GttIdentifiers.canonicalFleetId(candidate.vehicleId).ifBlank { candidate.vehicleId.trim() }
            if (cid.isEmpty() || cid in liveIds || cid in claimedIds) continue

            val candLine = candidate.lineCode.trim().uppercase()
            val candTrip = GttIdentifiers.normalizeTripId(candidate.tripId)?.uppercase()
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
                GttIdentifiers.isPhysicalFleetId(cid)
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
