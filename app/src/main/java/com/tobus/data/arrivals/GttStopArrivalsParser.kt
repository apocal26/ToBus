package com.tobus.data.arrivals

import android.util.Log
import com.tobus.core.MinimalJsonParser
import com.tobus.core.awaitResponse
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.isTurinMetroLine
import com.tobus.data.model.transit.metroDestination
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.mato.MatoEndpointHealth
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Fetches, parses, and deduplicates stop arrival boards from GTT Official AVM Palina
 * (`palina.getTransitiOld`) and MaTO / 5T OpenTripPlanner GraphQL (`stoptimesForPatterns`).
 *
 * Parsing and deduplication helpers are pure Kotlin so JVM unit tests can exercise midnight
 * rollovers, GTT `*` realtime conventions, and delayed-bus slot collapsing without Android stubs.
 */
internal object GttStopArrivalsParser {

    private const val TAG = "GttStopArrivalsParser"
    const val STOP_ARRIVAL_HORIZON_SEC = 50L * 60L

    /** Label of runs read from GTT's own timetable (stop board or static GTFS): always an estimate, never live. */
    const val GTT_TIMETABLE_LABEL = "Orario GTT"

    // Limits of [timetableRunsAlreadyLive]; the lateness is the one deduplicateArrivals already used.
    private const val CLOSE_RUNS_SEC = 12L * 60L
    private const val MAX_EARLY_SEC = 14L * 60L
    private const val MAX_LATE_SEC = 7L * 60L
    private const val MATO_STOP_DOWN_COOLDOWN_MS = 3L * 60L * 1000L

    private val preferredMatoEndpointIdx = AtomicInteger(0)
    private val preferredMatoPrefixIdx = AtomicInteger(0)
    private val preferredMatoQueryIdx = AtomicInteger(0)

    /**
     * Number printed on the stop pole. Palina and MaTO (`gtt:<number>`) both use it, never the GTFS `stop_id`:
     * the same number as an id is another stop (id 253 is Pastrengo, code 253 is Porta Nuova).
     */
    internal fun publicStopNumber(stop: TransitStop): String =
        stop.stopCode.trim().substringAfterLast(":").ifEmpty { stop.stopId.trim().substringAfterLast(":") }

    /**
     * Queries GTT Official AVM Palina API (`palina.getTransitiOld`).
     * Null when GTT did not answer (network, HTTP error, not a board): an empty list means no passages. See [LastPalinaBoards].
     */
    suspend fun queryGttPalinaStopArrivals(
        httpClient: OkHttpClient,
        userAgent: String,
        stop: TransitStop,
        nowMillis: Long,
    ): List<StopArrival>? {
        val code = publicStopNumber(stop)
        if (code.isNotEmpty() && code.all { it.isLetterOrDigit() }) {
            val url =
                "https://www.gtt.to.it/cms/index.php?option=com_gtt&task=palina.getTransitiOld&bacino=U&realtime=true&get_param=value&palina=$code"
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()
                currentCoroutineContext().ensureActive()
                httpClient.newCall(request).awaitResponse().use { resp ->
                    if (!resp.isSuccessful) return null
                    val body = resp.body?.string()?.trim().orEmpty()
                    if (!body.startsWith("[")) return null
                    return parseGttPalinaJson(body, nowMillis)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "GTT Palina skip ($code): ${e.message}")
                return null
            }
        }
        return emptyList()
    }

    /**
     * Queries MaTO / 5T OpenTripPlanner GraphQL stop boards with automatic OTP2 -> OTP1 -> flat fallback.
     * Null when no endpoint answered, or all are paused after a failure: an empty list means no passages, as for the palina.
     */
    suspend fun queryMatoStopArrivals(
        httpClient: OkHttpClient,
        userAgent: String,
        endpoints: List<String>,
        stop: TransitStop,
        nowMillis: Long,
    ): List<StopArrival>? {
        if (nowMillis < MatoEndpointHealth.stopBoardsDownUntilMillis.get()) return null
        val stopNumber = publicStopNumber(stop)
        if (stopNumber.isEmpty()) return emptyList()
        val prefixTemplates = listOf(
            { code: String -> "gtt:$code" },
            { code: String -> "1:$code" },
            { code: String -> "GTT:$code" },
            { code: String -> code },
        )
        val prefPrefix = preferredMatoPrefixIdx.get().coerceIn(0, prefixTemplates.lastIndex)
        val orderedPrefixes = listOf(prefPrefix) + prefixTemplates.indices.filter { it != prefPrefix }

        val candidatePairs = buildList {
            for (pIdx in orderedPrefixes) {
                add(pIdx to prefixTemplates[pIdx](stopNumber))
            }
        }.distinctBy { it.second }.take(4)

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val nowSec = nowMillis / 1000L
        val romeTz = TimeZone.getTimeZone("Europe/Rome")
        val todayStartSec = Calendar.getInstance(romeTz).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000L - 43_200L

        if (endpoints.isEmpty()) return null
        val prefEp = preferredMatoEndpointIdx.get().coerceIn(0, endpoints.lastIndex)
        val orderedEndpointIndices = listOf(prefEp) + endpoints.indices.filter { it != prefEp }
        var anyValidGraphQlResponse = false
        var anyEndpointAsked = false
        val failures = LinkedHashMap<String, String>()
        var anyConnectionError = false

        for (epIdx in orderedEndpointIndices) {
            val endpoint = endpoints[epIdx]
            // The host's first label tells them apart: plan.*, mato.*
            val host = endpoint.substringAfter("://").substringBefore('.')
            if (!MatoEndpointHealth.isAvailable(endpoint, nowMillis)) {
                failures.putIfAbsent(host, "in pausa")
                continue
            }
            anyEndpointAsked = true
            var endpointFailed = false
            for ((prefixIdx, gtfsStopId) in candidatePairs) {
                if (endpointFailed) break
                val escapedId = gtfsStopId.replace("\"", "")
                val queries = listOf(
                    """
                    {
                      stop(id: "$escapedId") {
                        stoptimesForPatterns(startTime: $nowSec, timeRange: 3000, numberOfDepartures: 4, omitNonPickups: true, omitCanceled: true) {
                          pattern {
                            headsign
                            route {
                              shortName
                            }
                          }
                          stoptimes {
                            scheduledArrival
                            realtimeArrival
                            scheduledDeparture
                            realtimeDeparture
                            arrivalDelay
                            realtime
                            realtimeState
                            pickupType
                            serviceDay
                            headsign
                            trip {
                              gtfsId
                              route {
                                shortName
                              }
                            }
                          }
                        }
                      }
                    }
                    """.trimIndent(),
                    """
                    {
                      stop(id: "$escapedId") {
                        stoptimesForPatterns(startTime: $nowSec, timeRange: 3000, numberOfDepartures: 4, omitNonPickups: true) {
                          pattern {
                            headsign
                            route {
                              shortName
                            }
                          }
                          stoptimes {
                            scheduledArrival
                            realtimeArrival
                            scheduledDeparture
                            realtimeDeparture
                            arrivalDelay
                            realtime
                            realtimeState
                            pickupType
                            serviceDay
                            headsign
                            trip {
                              gtfsId
                              route {
                                shortName
                              }
                            }
                          }
                        }
                      }
                    }
                    """.trimIndent(),
                    """
                    {
                      stop(id: "$escapedId") {
                        stoptimesWithoutPatterns(startTime: $nowSec, timeRange: 3000, numberOfDepartures: 28, omitNonPickups: true) {
                          scheduledArrival
                          realtimeArrival
                          scheduledDeparture
                          realtimeDeparture
                          arrivalDelay
                          realtime
                          realtimeState
                          pickupType
                          serviceDay
                          headsign
                          trip {
                            gtfsId
                            route {
                              shortName
                            }
                          }
                        }
                      }
                    }
                    """.trimIndent(),
                )

                val prefQ = preferredMatoQueryIdx.get().coerceIn(0, queries.lastIndex)
                val orderedQueryIndices = listOf(prefQ) + queries.indices.filter { it != prefQ }
                for (qIdx in orderedQueryIndices) {
                    if (endpointFailed) break
                    val query = queries[qIdx]
                    try {
                        val payload = JSONObject().put("query", query).toString()
                        val request = Request.Builder()
                            .url(endpoint)
                            .post(payload.toRequestBody(mediaType))
                            .header("User-Agent", userAgent)
                            .header("Accept", "application/json")
                            .build()

                        currentCoroutineContext().ensureActive()
                        httpClient.newCall(request).awaitResponse().use { resp ->
                            if (!resp.isSuccessful) {
                                MatoEndpointHealth.recordHttpFailure(endpoint, resp.code, nowMillis)
                                failures[host] = "HTTP ${resp.code}"
                                if (!MatoEndpointHealth.isAvailable(endpoint, nowMillis) || resp.code >= 500) {
                                    endpointFailed = true
                                }
                                continue
                            }
                            val body = resp.body?.string() ?: continue
                            val root = runCatching { JSONObject(body) }.getOrNull() ?: continue
                            val dataObj = root.optJSONObject("data")
                            if (dataObj != null) {
                                anyValidGraphQlResponse = true
                                MatoEndpointHealth.stopBoardsDownUntilMillis.set(0L)
                            }
                            if (dataObj != null && dataObj.isNull("stop")) {
                                // Stop ID prefix does not exist on this endpoint — skip remaining query shapes
                                break
                            }
                            val stopObj = dataObj?.optJSONObject("stop") ?: continue
                            val parsed = parseMatoStopTimes(stopObj, nowSec, todayStartSec)
                            if (parsed.isNotEmpty()) {
                                preferredMatoEndpointIdx.set(epIdx)
                                preferredMatoPrefixIdx.set(prefixIdx)
                                preferredMatoQueryIdx.set(qIdx)
                                MatoEndpointHealth.lastArrivals =
                                    MatoEndpointHealth.ArrivalsOutcome(nowMillis, parsed.size, failures, answered = true)
                                return parsed
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        endpointFailed = true
                        if (e is IOException) anyConnectionError = true
                        failures[host] = e.javaClass.simpleName
                        Log.d(TAG, "MATO stop arrivals skip ($endpoint, $gtfsStopId): ${e.message}")
                    }
                }
            }
        }
        // Not when every endpoint was already pausing: nobody was asked, and a new pause here outlived theirs (5 minutes became
        // 6 with a stop left open)
        if (anyEndpointAsked && !anyValidGraphQlResponse) {
            // A connection error is usually the phone briefly offline, not MaTO being down.
            val cooldownMs = if (anyConnectionError) MatoEndpointHealth.UNREACHABLE_PAUSE_MS else MATO_STOP_DOWN_COOLDOWN_MS
            MatoEndpointHealth.stopBoardsDownUntilMillis.set(nowMillis + cooldownMs)
        }
        MatoEndpointHealth.lastArrivals =
            MatoEndpointHealth.ArrivalsOutcome(nowMillis, arrivals = 0, failures, answered = anyValidGraphQlResponse)
        return if (anyValidGraphQlResponse) emptyList() else null
    }

    /**
     * Parses a MaTO GraphQL `stop` JSON object into upcoming [StopArrival] entries,
     * filtering out canceled, skipped, and drop-off-only (`pickupType = NONE`) trips.
     */
    fun parseMatoStopTimes(
        stopObj: JSONObject,
        nowSec: Long,
        todayStartSec: Long,
    ): List<StopArrival> {
        val out = mutableListOf<StopArrival>()

        fun consumeStopTimeObj(st: JSONObject, fallbackLine: String, fallbackHeadsign: String) {
            val realtimeState = st.optString("realtimeState", "").trim().uppercase()
            if (realtimeState == "CANCELED" || realtimeState == "CANCELLED" || realtimeState == "SKIPPED") return
            val pickupType = st.optString("pickupType", "").trim().uppercase()
            if (pickupType == "NONE" || pickupType == "1") return

            val rawRealtimeFlag = st.optBoolean("realtime", false)
            val isRt = rawRealtimeFlag && realtimeState != "SCHEDULED"

            val serviceDay = st.optLong("serviceDay", todayStartSec)
            val rtArr = st.optLong("realtimeArrival", -1L)
            val rtDep = st.optLong("realtimeDeparture", -1L)
            val schArr = st.optLong("scheduledArrival", -1L)
            val schDep = st.optLong("scheduledDeparture", -1L)

            val chosenSec = if (isRt) {
                when {
                    rtArr >= 0L -> rtArr
                    rtDep >= 0L -> rtDep
                    schArr >= 0L -> schArr
                    else -> schDep
                }
            } else {
                when {
                    schArr >= 0L -> schArr
                    schDep >= 0L -> schDep
                    rtArr >= 0L -> rtArr
                    else -> rtDep
                }
            }
            if (chosenSec < 0L) return

            val epoch = serviceDay + chosenSec
            if (epoch < nowSec - 60L || epoch > nowSec + STOP_ARRIVAL_HORIZON_SEC) return

            val tripObj = st.optJSONObject("trip")
            val rawLine = tripObj
                ?.optJSONObject("route")
                ?.optString("shortName", "")
                .orEmpty()
                .ifBlank { fallbackLine }
            if (rawLine.isBlank()) return

            val rawTripId = tripObj?.optString("gtfsId", "")
                ?.takeIf { it.isNotBlank() }
                ?.substringAfterLast(":")
            val lineCode = GtfsRtProtobufParser.normalizeGttLineCode(rawLine)
            val headsign = st.optString("headsign", "")
                .ifBlank { fallbackHeadsign }
                .ifBlank { "Linea $lineCode" }
            val delay = if (st.has("arrivalDelay") && !st.isNull("arrivalDelay")) st.optInt("arrivalDelay") else null

            out.add(
                StopArrival(
                    lineCode = lineCode,
                    headsign = headsign,
                    arrivalEpochSeconds = epoch,
                    isRealtime = isRt,
                    delaySeconds = delay,
                    tripId = rawTripId,
                    sourceLabel = if (isRt) "MATO Live" else "Orario MATO",
                ),
            )
        }

        val byPattern = stopObj.optJSONArray("stoptimesForPatterns")
        if (byPattern != null && byPattern.length() > 0) {
            for (i in 0 until byPattern.length()) {
                val pEntry = byPattern.optJSONObject(i) ?: continue
                val pObj = pEntry.optJSONObject("pattern")
                val pLine = pObj?.optJSONObject("route")?.optString("shortName", "").orEmpty()
                val pHeadsign = pObj?.optString("headsign", "").orEmpty()
                val stArr = pEntry.optJSONArray("stoptimes") ?: continue
                for (j in 0 until stArr.length()) {
                    val st = stArr.optJSONObject(j) ?: continue
                    consumeStopTimeObj(st, pLine, pHeadsign)
                }
            }
        }

        val flat = stopObj.optJSONArray("stoptimesWithoutPatterns")
        if (out.isEmpty() && flat != null && flat.length() > 0) {
            for (i in 0 until flat.length()) {
                val st = flat.optJSONObject(i) ?: continue
                consumeStopTimeObj(st, "", "")
            }
        }

        return out
    }

    /**
     * Pure-Kotlin parser for GTT Official AVM Palina JSON (`palina.getTransitiOld`),
     * with zero `org.json` runtime dependency so JVM unit tests can validate it directly.
     *
     * Handles both explicit `PassaggiRT` / `Passaggi` / `PassaggiPR` arrays and GTT's `*`
     * suffix convention (e.g. `"10:18*"` inside `Passaggi`), plus midnight rollover in Europe/Rome.
     */
    fun parseGttPalinaJson(
        jsonText: String,
        nowMillis: Long,
    ): List<StopArrival> {
        val trimmed = jsonText.trim()
        if (!trimmed.startsWith("[")) return emptyList()
        val nowSec = nowMillis / 1000L
        val romeTz = TimeZone.getTimeZone("Europe/Rome")
        val clockCal = Calendar.getInstance(romeTz)

        fun clockToEpoch(rawTime: String): Pair<Long, Boolean>? {
            val cleaned = rawTime.trim()
            if (cleaned.isEmpty()) return null
            val hasStar = cleaned.endsWith("*")
            val clock = cleaned.removeSuffix("*").trim()
            val colon = clock.indexOf(':')
            if (colon <= 0 || colon >= clock.lastIndex) return null
            val hh = clock.substring(0, colon).toIntOrNull() ?: return null
            val mm = clock.substring(colon + 1).take(2).toIntOrNull() ?: return null
            if (hh !in 0..27 || mm !in 0..59) return null
            val dayOffset = hh / 24
            val normHour = hh % 24
            clockCal.timeInMillis = nowMillis
            clockCal.set(Calendar.HOUR_OF_DAY, 12)
            clockCal.set(Calendar.MINUTE, 0)
            clockCal.set(Calendar.SECOND, 0)
            clockCal.set(Calendar.MILLISECOND, 0)
            if (dayOffset != 0) {
                clockCal.add(Calendar.DAY_OF_YEAR, dayOffset)
            }
            clockCal.set(Calendar.HOUR_OF_DAY, normHour)
            clockCal.set(Calendar.MINUTE, mm)
            var epoch = clockCal.timeInMillis / 1000L
            val diff = epoch - nowSec
            if (diff < -12L * 3600L) {
                clockCal.add(Calendar.DAY_OF_YEAR, 1)
                epoch = clockCal.timeInMillis / 1000L
            } else if (diff > 12L * 3600L) {
                clockCal.add(Calendar.DAY_OF_YEAR, -1)
                epoch = clockCal.timeInMillis / 1000L
            }
            return epoch to hasStar
        }

        /** Like [clockToEpoch], but only for passages worth showing: not gone yet and within the horizon. */
        fun resolveClockToEpoch(rawTime: String): Pair<Long, Boolean>? =
            clockToEpoch(rawTime)?.takeIf { (epoch, _) ->
                epoch in nowSec - 60L..nowSec + STOP_ARRIVAL_HORIZON_SEC
            }

        val rootList = MinimalJsonParser.parseArray(trimmed) ?: return emptyList()
        val out = mutableListOf<StopArrival>()

        for (rawEntry in rootList) {
            val obj = (rawEntry as? Map<*, *>) ?: continue
            val rawLine = (obj["Linea"] ?: obj["LineaAlias"] ?: obj["line"])?.toString()?.trim().orEmpty()
            if (rawLine.isEmpty()) continue
            val lineCode = GtfsRtProtobufParser.normalizeGttLineCode(rawLine)
            if (lineCode.isEmpty() || lineCode == "?") continue

            val headsign = (obj["Direzione"] ?: obj["DirezioneBreve"] ?: obj["headsign"])
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                ?: "Linea $lineCode"

            val rtFromExplicitArray = ArrayList<Long>()
            val rtRawList = (obj["PassaggiRT"] as? List<*>) ?: emptyList<Any?>()
            for (t in rtRawList) {
                val resolved = resolveClockToEpoch(t?.toString().orEmpty()) ?: continue
                rtFromExplicitArray.add(resolved.first)
                out.add(
                    StopArrival(
                        lineCode = lineCode,
                        headsign = headsign,
                        arrivalEpochSeconds = resolved.first,
                        isRealtime = true,
                        sourceLabel = "GTT Palina",
                    ),
                )
            }

            val starRtEpochs = HashSet<Long>()
            val schedRawList = buildList {
                (obj["Passaggi"] as? List<*>)?.let { addAll(it) }
                (obj["PassaggiPR"] as? List<*>)?.let { addAll(it) }
            }
            // Runs whose minute has gone count too: a late bus belongs to one of them, not to the next run. Real case,
            // 24/12/2026 15:19, stop 249, line 11: the 15:23 bus was the 15:16 run, and 15:34 had to stay.
            val runsAlreadyLive = timetableRunsAlreadyLive(
                live = rtFromExplicitArray,
                timetable = schedRawList
                    .mapNotNull { clockToEpoch(it?.toString().orEmpty()) }
                    .filter { (_, isStarRt) -> !isStarRt }
                    .map { (epoch, _) -> epoch },
            )
            for (t in schedRawList) {
                val (epoch, isStarRt) = resolveClockToEpoch(t?.toString().orEmpty()) ?: continue
                if (isStarRt) {
                    // Preserve bunched back-to-back star-RT buses (e.g. "15:30*", "15:31*"),
                    // skipping only PassaggiRT overlap or exact duplicate across Passaggi/PassaggiPR.
                    if (rtFromExplicitArray.any { abs(it - epoch) <= 120L } || !starRtEpochs.add(epoch)) continue
                    out.add(
                        StopArrival(
                            lineCode = lineCode,
                            headsign = headsign,
                            arrivalEpochSeconds = epoch,
                            isRealtime = true,
                            sourceLabel = "GTT Palina",
                        ),
                    )
                } else {
                    if (epoch in runsAlreadyLive) continue
                    if (rtFromExplicitArray.any { abs(it - epoch) <= 120L } ||
                        starRtEpochs.any { abs(it - epoch) <= 120L }
                    ) continue
                    out.add(
                        StopArrival(
                            lineCode = lineCode,
                            headsign = headsign,
                            arrivalEpochSeconds = epoch,
                            isRealtime = false,
                            sourceLabel = GTT_TIMETABLE_LABEL,
                        ),
                    )
                }
            }
        }

        return out.map { row -> row.copy(otherPossibleHeadsign = otherHeadsignOfSameLiveTime(row, out)) }
    }

    /**
     * At stops served both ways the board repeats every live time under both destinations (76 boards out of 76 on
     * 25/12/2026), so the one a time is read from proves nothing. Not for the metro, whose trains have their own rows.
     */
    private fun otherHeadsignOfSameLiveTime(row: StopArrival, board: List<StopArrival>): String? {
        if (!row.isRealtime || isTurinMetroLine(row.lineCode)) return null
        return board.firstOrNull {
            it.isRealtime && it.lineCode == row.lineCode && it.arrivalEpochSeconds == row.arrivalEpochSeconds &&
                it.headsign != row.headsign
        }?.headsign
    }

    /**
     * Timetable runs of one line that a live prediction of the same board already covers.
     *
     * The board lists predictions and timetable side by side without saying which belongs to which. In the evening
     * buses run far ahead: on 25/12/2026 the 00:27 run of line 56 at stop 476 was predicted at 00:18, and following
     * it along the route the lead grew steadily (3, 4, 9, 12, 13 minutes), so it was one bus, shown twice.
     *
     * Each vehicle takes at most one run, closest pairs first, and pairs never cross (vehicles keep their order).
     * Measured on the boards recorded on 24-25/12/2026, by looking for an extra vehicle in the later readings:
     * with runs more than 12 minutes apart the hidden run was a different bus 4 times out of 209 (up to 12 minutes
     * early) and 0 out of 16 (13-14 minutes); with closer runs about half the time, so those are left alone here.
     * When the run before had no vehicle either, the bus was still the nearer (next) run in 102 cases out of 103.
     */
    internal fun timetableRunsAlreadyLive(live: List<Long>, timetable: List<Long>): Set<Long> {
        val vehicles = live.distinct().sorted()
        val runs = timetable.distinct().sorted()
        if (runs.zipWithNext().any { (a, b) -> b - a <= CLOSE_RUNS_SEC }) return emptySet()

        val pairs = ArrayList<Pair<Long, Long>>()
        vehicles
            .flatMap { vehicle -> runs.map { run -> vehicle to run } }
            .filter { (vehicle, run) -> abs(vehicle - run) <= MAX_EARLY_SEC }
            .sortedBy { (vehicle, run) -> abs(vehicle - run) }
            .forEach { (vehicle, run) ->
                // Same sign on both sides: neither already taken, and in the same order as every other pair.
                val fits = pairs.all { (v, r) -> (vehicle > v && run > r) || (vehicle < v && run < r) }
                if (fits) pairs.add(vehicle to run)
            }
        // A bus nearer to the run before than to the next may be either one: it is taken, but nothing is hidden for it.
        return pairs.filter { (vehicle, run) -> vehicle - run <= MAX_LATE_SEC }.mapTo(HashSet()) { (_, run) -> run }
    }

    /**
     * Joins the two stop boards. MaTO predicts the same buses minutes apart from the Palina and without
     * vehicle numbers, so on lines the Palina tracks live its rows would show up as extra buses.
     *
     * On every other line its live rows are used, also when the Palina leaves the line out altogether: as service starts again
     * it lists a line only minutes before its first run, or after it. Never its timetable rows there. Measured on 25/12/2026
     * replaying 67 boards of 12 stops: 52 times a missing line had a bus on its way, live rows told 15 and were never wrong,
     * while with the timetable rows 23 estimates out of 85 never came.
     */
    fun combinePalinaAndMato(palina: List<StopArrival>, mato: List<StopArrival>): List<StopArrival> {
        if (palina.isEmpty()) return mato
        val palinaLiveLines = palina.filter { it.isRealtime }.map { it.lineCode.trim().uppercase() }.toHashSet()
        return palina + mato.filter { m ->
            val line = m.lineCode.trim().uppercase()
            m.isRealtime && line !in palinaLiveLines
        }
    }

    /**
     * Collapses duplicate stop arrivals across GTT Palina, MaTO Live, TripUpdates, and GPS estimates
     * while preserving the highest-priority realtime source and merging missing `vehicleId`/`tripId`/headsign.
     */
    fun deduplicateArrivals(list: List<StopArrival>): MutableList<StopArrival> {
        val out = mutableListOf<StopArrival>()
        val sorted = list.sortedWith(
            compareByDescending<StopArrival> { it.isRealtime }
                .thenByDescending {
                    it.sourceLabel == "GPS Live" ||
                        it.sourceLabel == "GTT Palina" ||
                        it.sourceLabel == "MATO Live" ||
                        it.sourceLabel == "GTT RT"
                }
                .thenBy { it.arrivalEpochSeconds },
        )
        for (item in sorted) {
            val itemTrip = GtfsRtProtobufParser.normalizeTripId(item.tripId)
            val itemVeh = GtfsRtProtobufParser.canonicalFleetId(item.vehicleId).ifBlank { null }
            val scheduledHeadwayIsShort = !item.isRealtime && sorted.any { other ->
                other !== item &&
                    !other.isRealtime &&
                    other.lineCode.equals(item.lineCode, ignoreCase = true) &&
                    abs(other.arrivalEpochSeconds - item.arrivalEpochSeconds) in 1L..360L
            }

            val existingIdx = out.indexOfFirst { existing ->
                val sameLine = existing.lineCode.equals(item.lineCode, ignoreCase = true)
                val existingTrip = GtfsRtProtobufParser.normalizeTripId(existing.tripId)
                val existingVeh = GtfsRtProtobufParser.canonicalFleetId(existing.vehicleId).ifBlank { null }

                val sameTrip = itemTrip != null && existingTrip != null &&
                    itemTrip.equals(existingTrip, ignoreCase = true)
                val bothHaveDistinctTrips = itemTrip != null && existingTrip != null &&
                    !itemTrip.equals(existingTrip, ignoreCase = true)
                val bothHaveDistinctVehicles = itemVeh != null && existingVeh != null &&
                    !itemVeh.equals(existingVeh, ignoreCase = true)
                val sameVehicleNearby = sameLine && itemVeh != null && existingVeh != null &&
                    itemVeh.equals(existingVeh, ignoreCase = true) &&
                    abs(existing.arrivalEpochSeconds - item.arrivalEpochSeconds) <= 15L * 60L
                // Two distinct live rows emitted by the SAME GTT Palina board at different minutes
                // (e.g. 15:30 and 15:31) represent real bunched buses — never collapse them blindly.
                val distinctBunchedPalinaLive = sameLine &&
                    existing.isRealtime &&
                    item.isRealtime &&
                    existing.sourceLabel == "GTT Palina" &&
                    item.sourceLabel == "GTT Palina" &&
                    existing.arrivalEpochSeconds != item.arrivalEpochSeconds
                // Two metro trains to Fermi and Bengasi 2 minutes apart are two trains. They were taken for one: on
                // 25/12/2026 Massaua showed none to Fermi (on 29/12, 5274 trains missing at 23 stations).
                val oppositeMetroTrains = sameLine &&
                    isTurinMetroLine(item.lineCode) &&
                    metroDestination(existing) != null &&
                    metroDestination(item) != null &&
                    metroDestination(existing) != metroDestination(item)
                val sameTimeSlot = sameLine &&
                    !oppositeMetroTrains &&
                    !bothHaveDistinctVehicles &&
                    !bothHaveDistinctTrips &&
                    !distinctBunchedPalinaLive &&
                    abs(existing.arrivalEpochSeconds - item.arrivalEpochSeconds) <= 120L
                // Collapse an unlinked scheduled entry into a delayed real-time bus (up to 7 min late or 3 min early),
                // except on ultra-frequent (<= 6 min) schedules where the next slot is a different real bus.
                val delayedScheduledOfSameLiveBus = sameLine &&
                    existing.isRealtime &&
                    !item.isRealtime &&
                    itemVeh == null &&
                    !oppositeMetroTrains &&
                    !bothHaveDistinctTrips &&
                    !scheduledHeadwayIsShort &&
                    (existing.arrivalEpochSeconds - item.arrivalEpochSeconds) in -180L..420L

                sameTrip || sameVehicleNearby || sameTimeSlot || delayedScheduledOfSameLiveBus
            }
            if (existingIdx < 0) {
                out.add(item)
            } else {
                val existing = out[existingIdx]
                val mergedVehicleId = existing.vehicleId ?: item.vehicleId
                val mergedTripId = existing.tripId ?: item.tripId
                val mergedHeadsign = if (
                    com.tobus.data.model.transit.isGenericDirectionLabel(existing.headsign) &&
                    !com.tobus.data.model.transit.isGenericDirectionLabel(item.headsign)
                ) {
                    item.headsign
                } else {
                    existing.headsign
                }
                if (mergedVehicleId != existing.vehicleId ||
                    mergedTripId != existing.tripId ||
                    mergedHeadsign != existing.headsign
                ) {
                    out[existingIdx] = existing.copy(
                        vehicleId = mergedVehicleId,
                        tripId = mergedTripId,
                        headsign = mergedHeadsign,
                    )
                }
            }
        }
        return out
    }
}
