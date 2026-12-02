package com.example.data.network

import android.util.Log
import com.example.data.model.BusVehicle
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * Pure-Kotlin MQTT 3.1 / 3.1.1 over WebSocket client for 5T / Muoversi a Torino (MaTO) real-time
 * vehicle positions (`wss://mapi.5t.torino.it/scre`).
 *
 * Delegates MQTT wire encoding and topic group generation to [MatoMqttCodec], and multi-format
 * vehicle payload decoding to [MatoMqttPayloadParser].
 */
class MatoMqttLiveClient(
    private val isDedicatedServiceClient: Boolean = false,
    private val baseClientProvider: () -> OkHttpClient,
) {
    private val wsClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        baseClientProvider().newBuilder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Long-lived streaming WebSocket
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val vehiclesById = ConcurrentHashMap<String, BusVehicle>()
    private val retainedCandidatesById = ConcurrentHashMap<String, BusVehicle>()
    private val pendingTeleportById = ConcurrentHashMap<String, BusVehicle>()
    private val subscribedTopicsForConn = ConcurrentHashMap.newKeySet<String>()
    private val subscribedTopicsByLine = ConcurrentHashMap<String, MutableSet<String>>()
    private val broadFallbackTopicsForConn = ConcurrentHashMap.newKeySet<String>()
    private val packetIdGen = AtomicInteger(1)
    private val connectionGen = AtomicLong(0L)
    private val isActiveDesired = AtomicBoolean(false)
    private val isMqttConnected = AtomicBoolean(false)
    private val lastMessageReceivedAtMillis = AtomicLong(0L)
    private val lastParsedVehicleAtMillis = AtomicLong(0L)
    private val lastLiveParsedVehicleAtMillis = AtomicLong(0L)
    private val lastPingRespAtMillis = AtomicLong(0L)
    private val connectedSinceMillis = AtomicLong(0L)
    private val rawPublishCount = AtomicLong(0L)
    private val livePublishCount = AtomicLong(0L)
    private val retainedPublishCount = AtomicLong(0L)
    private val parsedVehicleCount = AtomicLong(0L)
    private val subAckAcceptedCount = AtomicInteger(0)
    private val subAckRejectedCount = AtomicInteger(0)

    @Volatile
    private var activeWebSocket: WebSocket? = null

    @Volatile
    private var focusedLine: String = ""

    @Volatile
    private var onFocusedLineUpdate: (() -> Unit)? = null

    @Volatile
    private var lastNotifyMillis: Long = 0L

    @Volatile
    private var lastErrorDetail: String? = null

    @Volatile
    private var lastSampleTopic: String? = null

    @Volatile
    private var lastPayloadPreview: String? = null

    @Volatile
    private var workingProfileIdx: Int = -1

    @Volatile
    private var rootWildcardDisallowed: Boolean = false

    @Volatile
    private var rootWildcardSentAtMillis: Long = 0L

    @Volatile
    private var hasPushedFocusedVehicle: Boolean = false

    private var reconnectAttempt = 0
    private var reconnectJob: Job? = null
    private var keepAliveJob: Job? = null
    private var silentFallbackJob: Job? = null

    fun isConnected(): Boolean = isMqttConnected.get()

    fun isActiveOrConnecting(): Boolean = isActiveDesired.get()

    fun lastError(): String? = lastErrorDetail

    fun lastReceivedMillis(): Long = lastMessageReceivedAtMillis.get()

    fun lastParsedVehicleMillis(): Long = lastParsedVehicleAtMillis.get()

    fun connectedSinceMillis(): Long = connectedSinceMillis.get()

    fun rawPublishCount(): Long = rawPublishCount.get()

    fun livePublishCount(): Long = livePublishCount.get()

    fun retainedPublishCount(): Long = retainedPublishCount.get()

    fun stagedRetainedCount(): Int = retainedCandidatesById.size

    fun parsedVehicleCount(): Long = parsedVehicleCount.get()

    fun subAckAcceptedCount(): Int = subAckAcceptedCount.get()

    fun subAckRejectedCount(): Int = subAckRejectedCount.get()

    fun subAckRejectedAll(): Boolean =
        subAckRejectedCount.get() > 0 && subAckAcceptedCount.get() == 0

    fun totalCachedVehicles(): Int = vehiclesById.size

    fun lastSampleTopic(): String? = lastSampleTopic

    fun lastPayloadPreview(): String? = lastPayloadPreview

    fun focusedLineCode(): String = focusedLine

    fun reconnectAttemptCount(): Int = reconnectAttempt

    fun activeProfileLabel(): String {
        val profiles = MatoMqttCodec.HANDSHAKE_PROFILES
        val idx = if (workingProfileIdx in profiles.indices) {
            workingProfileIdx
        } else {
            reconnectAttempt % profiles.size
        }
        return profiles[idx].label
    }

    fun forceReconnect(lineCode: String? = null) {
        val target = lineCode?.let { GtfsRtProtobufParser.normalizeGttLineCode(it) }
            ?.takeIf { it.isNotEmpty() && it != "?" }
        if (target != null) {
            focusedLine = target
        }
        isActiveDesired.set(true)
        reconnectAttempt = 0
        rootWildcardDisallowed = false
        ToBusDiagnosticsLog.record(
            category = DiagCategory.MQTT,
            message = "Riconnessione forzata stream MaTO MQTT",
            detail = "linea=${focusedLine.ifBlank { "-" }} profilo=${activeProfileLabel()}",
            severity = DiagSeverity.INFO,
        )
        scope.launch {
            openSocket()
        }
    }

    private fun pruneNonFocusedLineCaches(targetLine: String) {
        val key = targetLine.trim().uppercase()
        if (key.isEmpty()) return
        retainedCandidatesById.entries.removeIf { (_, v) ->
            !v.lineCode.equals(key, ignoreCase = true) && !v.rawRouteId.equals(key, ignoreCase = true)
        }
        vehiclesById.entries.removeIf { (_, v) ->
            !v.lineCode.equals(key, ignoreCase = true) && !v.rawRouteId.equals(key, ignoreCase = true)
        }
    }

    fun start(lineCode: String, onFocusedUpdate: () -> Unit) {
        val norm = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (norm.isEmpty() || norm == "?") return
        val prevLine = focusedLine
        val lineChanged = norm != prevLine
        focusedLine = norm
        onFocusedLineUpdate = onFocusedUpdate
        if (lineChanged) {
            hasPushedFocusedVehicle = false
            silentFallbackJob?.cancel()
            silentFallbackJob = null
            pruneNonFocusedLineCaches(norm)
        }
        val wasActive = isActiveDesired.getAndSet(true)
        scope.launch {
            if (!wasActive || activeWebSocket == null) {
                reconnectAttempt = 0
                openSocket()
            } else if (isMqttConnected.get()) {
                val ws = activeWebSocket
                val gen = connectionGen.get()
                if (lineChanged) {
                    if (prevLine.isNotEmpty()) {
                        unsubscribeForLine(ws, prevLine)
                    }
                    unsubscribeBroadFallbacks(ws, reason = "cambio linea → L.$norm")
                }
                subscribeForLine(ws, focusedLine, includeSecondaryGroups = false)
                if (ws != null && connectionGen.get() == gen && shouldAllowBroadFallbackForLine(norm)) {
                    val hasLineCached = vehiclesById.values.any {
                        it.lineCode.equals(norm, ignoreCase = true) ||
                            it.rawRouteId.equals(norm, ignoreCase = true)
                    }
                    if (!hasLineCached) {
                        scheduleSilentTopicFallback(ws, gen, norm, onlyIfNoParsedSince = System.currentTimeMillis())
                    }
                }
            }
        }
    }

    fun setFocusedLine(lineCode: String) {
        val norm = GtfsRtProtobufParser.normalizeGttLineCode(lineCode)
        if (norm.isEmpty() || norm == "?" || norm == focusedLine) return
        val prevLine = focusedLine
        focusedLine = norm
        hasPushedFocusedVehicle = false
        silentFallbackJob?.cancel()
        silentFallbackJob = null
        pruneNonFocusedLineCaches(norm)
        if (isMqttConnected.get()) {
            val ws = activeWebSocket
            val gen = connectionGen.get()
            scope.launch {
                if (prevLine.isNotEmpty()) {
                    unsubscribeForLine(ws, prevLine)
                }
                unsubscribeBroadFallbacks(ws, reason = "cambio linea → L.$norm")
                subscribeForLine(ws, norm, includeSecondaryGroups = false)
                val hasLineCached = vehiclesById.values.any {
                    it.lineCode.equals(norm, ignoreCase = true) ||
                        it.rawRouteId.equals(norm, ignoreCase = true)
                }
                if (!hasLineCached && ws != null && isMqttConnected.get() && connectionGen.get() == gen &&
                    shouldAllowBroadFallbackForLine(norm)
                ) {
                    scheduleSilentTopicFallback(ws, gen, norm, onlyIfNoParsedSince = System.currentTimeMillis())
                }
            }
        }
    }

    @Volatile
    private var lastNudgeMillis: Long = 0L

    fun ensureHealthyConnection(nowMillis: Long = System.currentTimeMillis()) {
        if (!isActiveDesired.get()) return
        val ws = activeWebSocket
        val lastActivity = maxOf(
            lastParsedVehicleAtMillis.get(),
            lastMessageReceivedAtMillis.get(),
            lastPingRespAtMillis.get(),
        )
        val connSince = connectedSinceMillis.get()
        val stalled = isMqttConnected.get() &&
            connSince > 0L &&
            (nowMillis - connSince) > 95_000L &&
            (lastActivity == 0L || (nowMillis - lastActivity) > 95_000L)
        if (ws == null || stalled) {
            if (stalled) {
                val idleSec = if (lastActivity > 0L) (nowMillis - lastActivity) / 1000L else (nowMillis - connSince) / 1000L
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.MQTT,
                    message = "Socket MaTO MQTT bloccato (idle=${idleSec}s) → riconnessione",
                    detail = "linea=$focusedLine raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()}",
                    severity = DiagSeverity.WARN,
                    timestampMillis = nowMillis,
                )
            }
            scope.launch {
                if (!isActiveDesired.get()) return@launch
                reconnectAttempt = 0
                openSocket()
            }
        }
    }

    fun nudgeFocusedLineSubscription(
        lineCode: String?,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (!isActiveDesired.get()) return
        if (nowMillis - lastNudgeMillis < 30_000L) return
        lastNudgeMillis = nowMillis

        val targetLine = lineCode?.let { GtfsRtProtobufParser.normalizeGttLineCode(it) }
            ?.takeIf { it.isNotEmpty() && it != "?" }
            ?: focusedLine
        focusedLine = targetLine

        val ws = activeWebSocket
        val connSince = connectedSinceMillis.get()
        val connectedAgeMs = if (connSince > 0L) nowMillis - connSince else 0L
        val lastActivity = maxOf(
            lastParsedVehicleAtMillis.get(),
            lastMessageReceivedAtMillis.get(),
            lastPingRespAtMillis.get(),
        )
        val socketTrulyDead = connectedAgeMs >= 95_000L &&
            (lastActivity == 0L || (nowMillis - lastActivity) > 95_000L)

        scope.launch {
            if (!isActiveDesired.get()) return@launch
            if (ws != null && isMqttConnected.get() && !socketTrulyDead) {
                if (shouldAllowBroadFallbackForLine(targetLine)) {
                    subscribeForLine(ws, targetLine, includeSecondaryGroups = true)
                    if (connectedAgeMs >= 8_000L && lastParsedVehicleAtMillis.get() < connSince) {
                        sendBroadFallbackSubscriptions(ws)
                    }
                } else {
                    unsubscribeBroadFallbacks(ws, reason = "linea senza GPS (L.$targetLine)")
                    subscribeForLine(ws, targetLine, includeSecondaryGroups = false)
                }
            } else if (ws == null || !isMqttConnected.get() || socketTrulyDead) {
                if (socketTrulyDead) {
                    reconnectAttempt = (reconnectAttempt + 1) % MatoMqttCodec.HANDSHAKE_PROFILES.size
                } else {
                    reconnectAttempt = 0
                }
                openSocket()
            }
        }
    }

    fun stop() {
        isActiveDesired.set(false)
        isMqttConnected.set(false)
        connectionGen.incrementAndGet()
        reconnectJob?.cancel()
        reconnectJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        silentFallbackJob?.cancel()
        silentFallbackJob = null
        subscribedTopicsForConn.clear()
        subscribedTopicsByLine.clear()
        broadFallbackTopicsForConn.clear()
        val ws = activeWebSocket
        activeWebSocket = null
        if (ws != null) {
            scope.launch {
                runCatching { ws.send(encodeDisconnectPacket().toByteString()) }
                runCatching { ws.close(1000, "App in background") }
            }
        }
    }

    fun snapshotFreshVehicles(nowMillis: Long = System.currentTimeMillis()): List<BusVehicle> {
        val cutoff = nowMillis - LIVE_TTL_MILLIS
        val out = ArrayList<BusVehicle>(vehiclesById.size)
        val iterator = vehiclesById.entries.iterator()
        val focus = focusedLine
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val v = entry.value
            if (v.fetchedAtMillis < cutoff) {
                if (!isDedicatedServiceClient &&
                    focus.isNotEmpty() &&
                    (v.lineCode.equals(focus, ignoreCase = true) || v.rawRouteId.equals(focus, ignoreCase = true))
                ) {
                    val silentSec = ((nowMillis - v.fetchedAtMillis) / 1000L).coerceAtLeast(0L)
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.VEHICLE,
                        message = "#${v.vehicleId} L.${v.lineCode} MQTT_LIVE_EXPIRED",
                        detail = "silent=${silentSec}s>${LIVE_TTL_MILLIS / 1000L}s age=${ToBusDiagnosticsLog.formatDurationCompact(v.gpsAgeSeconds(nowMillis))} pos=${ToBusDiagnosticsLog.formatCoordPair(v.latitude, v.longitude)}",
                        severity = DiagSeverity.WARN,
                        timestampMillis = nowMillis,
                    )
                }
                iterator.remove()
            } else {
                out.add(v)
            }
        }
        return out
    }

    fun snapshotRetainedCandidates(nowMillis: Long = System.currentTimeMillis()): List<BusVehicle> {
        val cutoff = nowMillis - RETAINED_STAGING_TTL_MILLIS
        val out = ArrayList<BusVehicle>(retainedCandidatesById.size)
        val iterator = retainedCandidatesById.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val v = entry.value
            if (v.fetchedAtMillis < cutoff || vehiclesById.containsKey(entry.key)) {
                iterator.remove()
            } else {
                out.add(v)
            }
        }
        return out
    }

    internal fun upsertMqttVehicle(
        bus: BusVehicle,
        isRetained: Boolean = bus.isMqttRetained,
    ) {
        val normTrip = GtfsRtProtobufParser.normalizeTripId(bus.tripId)
        val canonId = GtfsRtProtobufParser.canonicalFleetId(bus.vehicleId).ifBlank { bus.vehicleId.trim() }
        if (canonId.isEmpty()) return
        val canonLabel = GtfsRtProtobufParser.canonicalFleetId(bus.label).ifBlank { canonId }
        val normalizedBus = bus.copy(
            vehicleId = canonId,
            label = canonLabel,
            tripId = normTrip,
            isMqttRetained = isRetained,
        )

        val focus = focusedLine
        val isFocused = focus.isNotEmpty() &&
            (normalizedBus.lineCode.equals(focus, ignoreCase = true) || normalizedBus.rawRouteId.equals(focus, ignoreCase = true))

        if (isRetained) {
            if (focus.isNotEmpty() && !isFocused) return
            if (vehiclesById.containsKey(canonId)) return
            val existingRetained = retainedCandidatesById[canonId]
            if (existingRetained != null &&
                existingRetained.lineCode.equals(normalizedBus.lineCode, ignoreCase = true)
            ) {
                val distM = GttVehicleMergeEngine.haversineMeters(
                    existingRetained.latitude,
                    existingRetained.longitude,
                    normalizedBus.latitude,
                    normalizedBus.longitude,
                )
                if (distM <= 5.0) return
            }
            retainedCandidatesById[canonId] = normalizedBus
            if (!isDedicatedServiceClient && isFocused && existingRetained == null) {
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.VEHICLE,
                    message = "#$canonId L.${normalizedBus.lineCode} MQTT_STAGED_RETAINED",
                    detail = "age=${ToBusDiagnosticsLog.formatDurationCompact(normalizedBus.gpsAgeSeconds(normalizedBus.fetchedAtMillis))} pos=${ToBusDiagnosticsLog.formatCoordPair(normalizedBus.latitude, normalizedBus.longitude)} waiting=GTT/BusOne_or_live",
                    severity = DiagSeverity.INFO,
                    timestampMillis = normalizedBus.fetchedAtMillis,
                )
            }
            return
        }

        var verifiedMoveMillis: Long? = normalizedBus.lastMovedAtMillis
        val stagedRetained = retainedCandidatesById[canonId]
        if (stagedRetained != null) {
            val deltaM = GttVehicleMergeEngine.haversineMeters(
                stagedRetained.latitude,
                stagedRetained.longitude,
                normalizedBus.latitude,
                normalizedBus.longitude,
            )
            val hasPositiveSpeed = (normalizedBus.speedKmh ?: 0f) >= 3f
            if (deltaM <= 12.0 && !hasPositiveSpeed) {
                return
            }
            if (deltaM > 12.0) {
                verifiedMoveMillis = normalizedBus.fetchedAtMillis
            }
            retainedCandidatesById.remove(canonId)
            if (!isDedicatedServiceClient && isFocused) {
                val spdTag = normalizedBus.speedKmh?.let { "${it.toInt()}kmh" } ?: "-"
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.VEHICLE,
                    message = "#$canonId L.${normalizedBus.lineCode} MQTT_PROMOTED_LIVE",
                    detail = "from=retained delta=${deltaM.toInt()}m spd=$spdTag age=${ToBusDiagnosticsLog.formatDurationCompact(normalizedBus.gpsAgeSeconds(normalizedBus.fetchedAtMillis))} pos=${ToBusDiagnosticsLog.formatCoordPair(normalizedBus.latitude, normalizedBus.longitude)}",
                    severity = DiagSeverity.OK,
                    timestampMillis = normalizedBus.fetchedAtMillis,
                )
            }
        }

        if (normTrip != null) {
            val isIncomingPhysical = GtfsRtProtobufParser.isPhysicalFleetId(canonId)
            retainedCandidatesById.entries.removeIf { (key, staged) ->
                key != canonId &&
                    !GtfsRtProtobufParser.isPhysicalFleetId(key) &&
                    staged.lineCode.equals(normalizedBus.lineCode, ignoreCase = true) &&
                    GtfsRtProtobufParser.normalizeTripId(staged.tripId)?.equals(normTrip, ignoreCase = true) == true
            }
            val matching = vehiclesById.entries.filter { (key, existing) ->
                key != canonId &&
                    existing.lineCode.equals(normalizedBus.lineCode, ignoreCase = true) &&
                    GtfsRtProtobufParser.normalizeTripId(existing.tripId)?.equals(normTrip, ignoreCase = true) == true
            }
            for ((oldKey, existing) in matching) {
                val isExistingPhysical = GtfsRtProtobufParser.isPhysicalFleetId(oldKey)
                if (isIncomingPhysical && !isExistingPhysical) {
                    vehiclesById.remove(oldKey)
                    pendingTeleportById.remove(oldKey)
                } else if (!isIncomingPhysical && isExistingPhysical) {
                    if (isRegressiveTimestamp(existing.timestampSeconds, normalizedBus.timestampSeconds)) {
                        if (isFocused) {
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.MQTT,
                                message = "#$oldKey L.${normalizedBus.lineCode} MQTT_TS_REGRESS (scartato)",
                                detail = "existingTs=${existing.timestampSeconds} incomingTs=${normalizedBus.timestampSeconds} delta=${existing.timestampSeconds - normalizedBus.timestampSeconds}s",
                                severity = DiagSeverity.INFO,
                            )
                        }
                        return
                    }
                    val stepDist = GttVehicleMergeEngine.haversineMeters(
                        existing.latitude,
                        existing.longitude,
                        normalizedBus.latitude,
                        normalizedBus.longitude,
                    )
                    val moveAt = if (stepDist > 12.0) normalizedBus.fetchedAtMillis else existing.lastMovedAtMillis
                    vehiclesById[oldKey] = existing.copy(
                        latitude = normalizedBus.latitude,
                        longitude = normalizedBus.longitude,
                        bearing = normalizedBus.bearing ?: existing.bearing,
                        speedKmh = normalizedBus.speedKmh ?: existing.speedKmh,
                        timestampSeconds = maxOf(existing.timestampSeconds, normalizedBus.timestampSeconds),
                        stopId = normalizedBus.stopId ?: existing.stopId,
                        nextStopId = normalizedBus.nextStopId ?: existing.nextStopId,
                        directionId = normalizedBus.directionId ?: existing.directionId,
                        fetchedAtMillis = maxOf(existing.fetchedAtMillis, normalizedBus.fetchedAtMillis),
                        lastMovedAtMillis = moveAt,
                        isMqttRetained = false,
                        hasExplicitTimestamp = existing.hasExplicitTimestamp || normalizedBus.hasExplicitTimestamp,
                    )
                    return
                }
            }
        }
        val existing = vehiclesById[canonId]
        if (existing != null) {
            if (isRegressiveTimestamp(existing.timestampSeconds, normalizedBus.timestampSeconds)) {
                if (isFocused) {
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.MQTT,
                        message = "#$canonId L.${normalizedBus.lineCode} MQTT_TS_REGRESS (scartato)",
                        detail = "existingTs=${existing.timestampSeconds} incomingTs=${normalizedBus.timestampSeconds} delta=${existing.timestampSeconds - normalizedBus.timestampSeconds}s",
                        severity = DiagSeverity.INFO,
                    )
                }
                return
            }
            val stepDist = GttVehicleMergeEngine.haversineMeters(
                existing.latitude,
                existing.longitude,
                normalizedBus.latitude,
                normalizedBus.longitude,
            )
            verifiedMoveMillis = if (stepDist > 12.0) normalizedBus.fetchedAtMillis else (verifiedMoveMillis ?: existing.lastMovedAtMillis)
        } else {
            pendingTeleportById.remove(canonId)
        }
        vehiclesById[canonId] = if (verifiedMoveMillis != normalizedBus.lastMovedAtMillis) {
            normalizedBus.copy(lastMovedAtMillis = verifiedMoveMillis)
        } else {
            normalizedBus
        }
    }

    private fun openSocket() {
        if (!isActiveDesired.get()) return
        reconnectJob?.cancel()
        keepAliveJob?.cancel()
        silentFallbackJob?.cancel()
        val myGen = connectionGen.incrementAndGet()
        activeWebSocket?.cancel()
        activeWebSocket = null
        subscribedTopicsForConn.clear()
        subscribedTopicsByLine.clear()
        broadFallbackTopicsForConn.clear()
        rawPublishCount.set(0L)
        livePublishCount.set(0L)
        retainedPublishCount.set(0L)
        parsedVehicleCount.set(0L)
        lastPingRespAtMillis.set(0L)
        subAckAcceptedCount.set(0)
        subAckRejectedCount.set(0)
        lastSampleTopic = null
        lastPayloadPreview = null
        rootWildcardSentAtMillis = 0L
        hasPushedFocusedVehicle = false

        val profiles = MatoMqttCodec.HANDSHAKE_PROFILES
        val profileIdx = if (workingProfileIdx in profiles.indices && reconnectAttempt == 0) {
            workingProfileIdx
        } else {
            reconnectAttempt % profiles.size
        }
        val profile = profiles[profileIdx]

        val reqBuilder = Request.Builder()
            .url(profile.url)
            .header("Origin", "https://mato.muoversiatorino.it")
            .header("Host", "mapi.5t.torino.it")
            .header("User-Agent", BROWSER_USER_AGENT)
        if (profile.subProtocol != null) {
            reqBuilder.header("Sec-WebSocket-Protocol", profile.subProtocol)
        }
        val request = reqBuilder.build()

        val accumulator = MqttFrameAccumulator()
        val socket = wsClient.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (connectionGen.get() != myGen) {
                        webSocket.close(1000, "Superseded")
                        return
                    }
                    activeWebSocket = webSocket
                    lastErrorDetail = "Handshake MQTT…"
                    val clientId = "mato_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    val connectBytes = encodeConnectPacket(
                        clientId = clientId,
                        keepAliveSec = 45,
                        useMqtt31 = profile.useMqtt31,
                    )
                    webSocket.send(connectBytes.toByteString())
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    if (connectionGen.get() != myGen) return
                    val packets = accumulator.appendAndDecode(bytes.toByteArray())
                    val nowMillis = System.currentTimeMillis()
                    var touchedFocusedLine = false
                    var parsedAnyNow = false
                    var justConnected = false

                    for (pkt in packets) {
                        when (pkt) {
                            is MqttPacket.ConnAck -> {
                                if (pkt.returnCode == 0) {
                                    isMqttConnected.set(true)
                                    connectedSinceMillis.set(nowMillis)
                                    workingProfileIdx = profileIdx
                                    reconnectAttempt = 0
                                    lastErrorDetail = null
                                    justConnected = true
                                    val svcSuffix = if (isDedicatedServiceClient) " [svc]" else ""
                                    ToBusDiagnosticsLog.record(
                                        category = DiagCategory.MQTT,
                                        message = "CONNACK OK [${profile.label}]$svcSuffix",
                                        detail = "linea=$focusedLine subProto=${profile.subProtocol ?: "none"}",
                                        severity = DiagSeverity.OK,
                                    )
                                    subscribeForLine(webSocket, focusedLine, includeSecondaryGroups = false)
                                    startKeepAliveLoop(webSocket, myGen)
                                    if (shouldAllowBroadFallbackForLine(focusedLine)) {
                                        scheduleSilentTopicFallback(
                                            webSocket = webSocket,
                                            myGen = myGen,
                                            lineCode = focusedLine,
                                            onlyIfNoParsedSince = nowMillis,
                                        )
                                    }
                                } else {
                                    lastErrorDetail = "CONNACK ${pkt.returnCode}"
                                    ToBusDiagnosticsLog.record(
                                        category = DiagCategory.MQTT,
                                        message = "CONNACK rifiutato (${pkt.returnCode}) [${profile.label}]",
                                        severity = DiagSeverity.WARN,
                                    )
                                    webSocket.close(1002, "CONNACK rejected")
                                }
                            }
                            is MqttPacket.SubAck -> {
                                val accepted = pkt.returnCodes.count { it in 0..2 }
                                val rejected = pkt.returnCodes.count { it == 0x80 }
                                if (accepted > 0) subAckAcceptedCount.addAndGet(accepted)
                                if (rejected > 0) subAckRejectedCount.addAndGet(rejected)
                                if (accepted == 0 && rejected > 0 && subAckAcceptedCount.get() == 0) {
                                    lastErrorDetail = "Topic rifiutati (SUBACK)"
                                    ToBusDiagnosticsLog.record(
                                        category = DiagCategory.MQTT,
                                        message = "SUBACK: tutti i topic rifiutati ($rejected)",
                                        detail = "linea=$focusedLine",
                                        severity = DiagSeverity.WARN,
                                    )
                                    onFocusedLineUpdate?.invoke()
                                } else if (accepted > 0 && lastErrorDetail == "Topic rifiutati (SUBACK)") {
                                    lastErrorDetail = null
                                    onFocusedLineUpdate?.invoke()
                                }
                            }
                            is MqttPacket.Publish -> {
                                if (pkt.qos == 1 && pkt.packetId != null) {
                                    runCatching {
                                        webSocket.send(encodePubAckPacket(pkt.packetId).toByteString())
                                    }
                                }
                                lastMessageReceivedAtMillis.set(nowMillis)
                                val count = rawPublishCount.incrementAndGet()
                                if (pkt.isRetained) {
                                    retainedPublishCount.incrementAndGet()
                                } else {
                                    livePublishCount.incrementAndGet()
                                }
                                if (pkt.topic.isNotBlank()) {
                                    lastSampleTopic = pkt.topic.take(64)
                                }
                                val parsed = parseMatoMessage(
                                    topic = pkt.topic,
                                    payload = pkt.payload,
                                    nowMillis = nowMillis,
                                    isRetained = pkt.isRetained,
                                )
                                if (parsed.isNotEmpty()) {
                                    lastParsedVehicleAtMillis.set(nowMillis)
                                    if (!pkt.isRetained) {
                                        lastLiveParsedVehicleAtMillis.set(nowMillis)
                                        parsedVehicleCount.addAndGet(parsed.size.toLong())
                                        parsedAnyNow = true
                                    }
                                    for (bus in parsed) {
                                        upsertMqttVehicle(bus, isRetained = pkt.isRetained)
                                        if (!pkt.isRetained && (
                                                bus.lineCode.equals(focusedLine, ignoreCase = true) ||
                                                    bus.rawRouteId.equals(focusedLine, ignoreCase = true)
                                                )
                                        ) {
                                            touchedFocusedLine = true
                                        }
                                    }
                                } else if (count <= 3L) {
                                    val preview = runCatching {
                                        String(pkt.payload.copyOfRange(0, pkt.payload.size.coerceAtMost(96)), StandardCharsets.UTF_8)
                                            .replace(Regex("[\\r\\n\\t]+"), " ")
                                            .trim()
                                    }.getOrDefault("<bin:${pkt.payload.size}B>")
                                    lastPayloadPreview = preview.take(48)
                                    Log.d(TAG, "MaTO unparsed frame #$count topic='${pkt.topic}' payload='$preview'")
                                    if (count == 1L) {
                                        onFocusedLineUpdate?.invoke()
                                    }
                                }
                            }
                            is MqttPacket.PingResp -> {
                                lastPingRespAtMillis.set(nowMillis)
                                lastMessageReceivedAtMillis.set(nowMillis)
                            }
                        }
                    }

                    val firstFocusedHit = touchedFocusedLine && !hasPushedFocusedVehicle
                    if (firstFocusedHit) {
                        hasPushedFocusedVehicle = true
                        lastNotifyMillis = nowMillis
                        onFocusedLineUpdate?.invoke()
                    } else if (justConnected) {
                        onFocusedLineUpdate?.invoke()
                    } else if ((touchedFocusedLine || (parsedAnyNow && parsedVehicleCount.get() <= 4L)) &&
                        nowMillis - lastNotifyMillis >= NOTIFY_DEBOUNCE_MS
                    ) {
                        lastNotifyMillis = nowMillis
                        onFocusedLineUpdate?.invoke()
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (connectionGen.get() != myGen) return
                    val nowMillis = System.currentTimeMillis()
                    lastMessageReceivedAtMillis.set(nowMillis)
                    rawPublishCount.incrementAndGet()
                    val parsed = parseMatoMessage("", text.toByteArray(StandardCharsets.UTF_8), nowMillis)
                    if (parsed.isNotEmpty()) {
                        isMqttConnected.set(true)
                        workingProfileIdx = profileIdx
                        lastParsedVehicleAtMillis.set(nowMillis)
                        lastLiveParsedVehicleAtMillis.set(nowMillis)
                        livePublishCount.incrementAndGet()
                        parsedVehicleCount.addAndGet(parsed.size.toLong())
                        var touched = false
                        for (bus in parsed) {
                            upsertMqttVehicle(bus)
                            if (bus.lineCode.equals(focusedLine, ignoreCase = true)) touched = true
                        }
                        if (touched && nowMillis - lastNotifyMillis >= NOTIFY_DEBOUNCE_MS) {
                            lastNotifyMillis = nowMillis
                            onFocusedLineUpdate?.invoke()
                        }
                    } else if (lastPayloadPreview == null) {
                        lastPayloadPreview = text.replace(Regex("[\\r\\n\\t]+"), " ").trim().take(48)
                        onFocusedLineUpdate?.invoke()
                    }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (connectionGen.get() == myGen) {
                        val now = System.currentTimeMillis()
                        if (rootWildcardSentAtMillis > 0L && (now - rootWildcardSentAtMillis) < 3_000L) {
                            rootWildcardDisallowed = true
                        }
                        isMqttConnected.set(false)
                        activeWebSocket = null
                        keepAliveJob?.cancel()
                        silentFallbackJob?.cancel()
                        if (lastErrorDetail == null) {
                            lastErrorDetail = "Chiuso ($code)"
                        }
                        val svcSuffix = if (isDedicatedServiceClient) " [svc]" else ""
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.MQTT,
                            message = "WS chiuso ($code) [${profile.label}]$svcSuffix",
                            detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()} subOk=${subAckAcceptedCount.get()}/rej=${subAckRejectedCount.get()}",
                            severity = DiagSeverity.WARN,
                        )
                        onFocusedLineUpdate?.invoke()
                        scheduleReconnect()
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (connectionGen.get() == myGen) {
                        val now = System.currentTimeMillis()
                        if (rootWildcardSentAtMillis > 0L && (now - rootWildcardSentAtMillis) < 3_000L) {
                            rootWildcardDisallowed = true
                        }
                        isMqttConnected.set(false)
                        activeWebSocket = null
                        keepAliveJob?.cancel()
                        silentFallbackJob?.cancel()
                        val codePart = response?.code?.let { "HTTP $it · " }.orEmpty()
                        lastErrorDetail = (codePart + (t.message ?: "Errore WS")).take(44)
                        Log.d(TAG, "MaTO MQTT fail [${profile.label}]: $lastErrorDetail")
                        val svcSuffix = if (isDedicatedServiceClient) " [svc]" else ""
                        ToBusDiagnosticsLog.record(
                            category = DiagCategory.MQTT,
                            message = "Errore WS [${profile.label}]$svcSuffix: $lastErrorDetail",
                            detail = "attempt=$reconnectAttempt",
                            severity = DiagSeverity.ERROR,
                        )
                        onFocusedLineUpdate?.invoke()
                        scheduleReconnect()
                    }
                }
            },
        )
        if (connectionGen.get() == myGen) {
            activeWebSocket = socket
        } else {
            socket.cancel()
        }
    }

    private fun sendUniqueSubscriptions(
        webSocket: WebSocket,
        topics: List<String>,
        onePerPacket: Boolean,
        ownerLine: String? = null,
        isBroadFallback: Boolean = false,
    ) {
        val fresh = topics.filter { topic -> subscribedTopicsForConn.add(topic) }
        if (fresh.isEmpty()) return
        if (!ownerLine.isNullOrBlank()) {
            subscribedTopicsByLine
                .computeIfAbsent(ownerLine.uppercase()) { ConcurrentHashMap.newKeySet() }
                .addAll(fresh)
        }
        if (isBroadFallback) {
            broadFallbackTopicsForConn.addAll(fresh)
        }
        if (onePerPacket) {
            for (singleTopic in fresh) {
                val packetId = (packetIdGen.getAndIncrement() and 0x7FFF).coerceAtLeast(1)
                runCatching {
                    webSocket.send(encodeSubscribePacket(packetId, listOf(singleTopic)).toByteString())
                }
            }
        } else {
            for (batch in fresh.chunked(4)) {
                val packetId = (packetIdGen.getAndIncrement() and 0x7FFF).coerceAtLeast(1)
                runCatching {
                    webSocket.send(encodeSubscribePacket(packetId, batch).toByteString())
                }
            }
        }
    }

    internal fun activeBroadFallbackTopics(): Set<String> = broadFallbackTopicsForConn.toSet()

    internal fun unsubscribeBroadFallbacks(
        webSocket: WebSocket?,
        reason: String? = null,
    ): List<String> {
        val topics = ArrayList<String>()
        val iter = broadFallbackTopicsForConn.iterator()
        while (iter.hasNext()) {
            val topic = iter.next()
            if (broadFallbackTopicsForConn.remove(topic)) {
                topics.add(topic)
            }
        }
        if (topics.isEmpty()) return emptyList()
        subscribedTopicsForConn.removeAll(topics.toSet())
        val ws = webSocket
        if (ws != null) {
            for (batch in topics.chunked(6)) {
                val packetId = (packetIdGen.getAndIncrement() and 0x7FFF).coerceAtLeast(1)
                runCatching {
                    ws.send(encodeUnsubscribePacket(packetId, batch).toByteString())
                }
            }
        }
        ToBusDiagnosticsLog.record(
            category = DiagCategory.MQTT,
            message = "Unsubscribe fallback ampio (${topics.size} topic)",
            detail = reason ?: "cleanup wildcard",
            severity = DiagSeverity.INFO,
        )
        return topics
    }

    private fun unsubscribeForLine(
        webSocket: WebSocket?,
        lineCode: String,
    ) {
        val key = lineCode.trim().uppercase()
        if (key.isEmpty()) return
        retainedCandidatesById.entries.removeIf { (_, v) ->
            v.lineCode.equals(key, ignoreCase = true) || v.rawRouteId.equals(key, ignoreCase = true)
        }
        vehiclesById.entries.removeIf { (_, v) ->
            v.lineCode.equals(key, ignoreCase = true) || v.rawRouteId.equals(key, ignoreCase = true)
        }
        val ws = webSocket ?: return
        val topics = subscribedTopicsByLine.remove(key)?.toList().orEmpty()
        if (topics.isEmpty()) return
        subscribedTopicsForConn.removeAll(topics.toSet())
        for (batch in topics.chunked(6)) {
            val packetId = (packetIdGen.getAndIncrement() and 0x7FFF).coerceAtLeast(1)
            runCatching {
                ws.send(encodeUnsubscribePacket(packetId, batch).toByteString())
            }
        }
    }

    private fun subscribeForLine(
        webSocket: WebSocket?,
        lineCode: String,
        includeSecondaryGroups: Boolean = false,
    ) {
        val ws = webSocket ?: return
        if (lineCode.isBlank() || lineCode == "?") return
        val groups = buildLineSubscriptionGroups(lineCode)
        groups.getOrNull(0)?.let { sendUniqueSubscriptions(ws, it, onePerPacket = true, ownerLine = lineCode) }
        if (includeSecondaryGroups) {
            groups.getOrNull(1)?.let { sendUniqueSubscriptions(ws, it, onePerPacket = false, ownerLine = lineCode) }
            sendSecondaryLineGroups(ws, groups, ownerLine = lineCode)
        }
    }

    private fun sendSecondaryLineGroups(
        webSocket: WebSocket,
        groups: List<List<String>>,
        ownerLine: String? = null,
    ) {
        for (topics in groups.drop(1)) {
            if (topics.isEmpty()) continue
            sendUniqueSubscriptions(webSocket, topics, onePerPacket = false, ownerLine = ownerLine)
        }
    }

    internal fun sendBroadFallbackSubscriptions(webSocket: WebSocket) {
        sendUniqueSubscriptions(
            webSocket = webSocket,
            topics = BROAD_FALLBACK_TOPICS,
            onePerPacket = true,
            isBroadFallback = true,
        )
    }

    internal fun sendRootWildcardSubscriptions(webSocket: WebSocket) {
        sendUniqueSubscriptions(
            webSocket = webSocket,
            topics = ROOT_WILDCARD_TOPICS,
            onePerPacket = true,
            isBroadFallback = true,
        )
    }

    private fun scheduleSilentTopicFallback(
        webSocket: WebSocket,
        myGen: Long,
        lineCode: String,
        onlyIfNoParsedSince: Long,
    ) {
        silentFallbackJob?.cancel()
        if (!shouldAllowBroadFallbackForLine(lineCode)) return
        silentFallbackJob = scope.launch {
            delay(2_000L)
            if (!isActive || connectionGen.get() != myGen || !isMqttConnected.get()) return@launch
            if (!focusedLine.equals(lineCode, ignoreCase = true)) return@launch
            if (lastParsedVehicleAtMillis.get() >= onlyIfNoParsedSince) return@launch

            sendSecondaryLineGroups(webSocket, buildLineSubscriptionGroups(lineCode), ownerLine = lineCode)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.MQTT,
                message = "Escalation topic L.$lineCode: gruppi secondari (+2s silenzio)",
                detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()}",
                severity = DiagSeverity.INFO,
            )

            delay(2_000L)
            if (!isActive || connectionGen.get() != myGen || !isMqttConnected.get()) return@launch
            if (!focusedLine.equals(lineCode, ignoreCase = true)) return@launch
            if (lastParsedVehicleAtMillis.get() >= onlyIfNoParsedSince) return@launch

            sendBroadFallbackSubscriptions(webSocket)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.MQTT,
                message = "Escalation topic L.$lineCode: fallback ampio /ALL (+4s silenzio)",
                detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()}",
                severity = DiagSeverity.INFO,
            )

            delay(3_000L)
            if (!isActive || connectionGen.get() != myGen || !isMqttConnected.get()) return@launch
            if (!focusedLine.equals(lineCode, ignoreCase = true)) return@launch
            if (lastParsedVehicleAtMillis.get() >= onlyIfNoParsedSince) return@launch
            if (rootWildcardDisallowed) return@launch

            rootWildcardSentAtMillis = System.currentTimeMillis()
            ToBusDiagnosticsLog.record(
                category = DiagCategory.MQTT,
                message = "Escalation topic L.$lineCode: wildcard /# (+7s silenzio)",
                detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()}",
                severity = DiagSeverity.WARN,
            )
            sendRootWildcardSubscriptions(webSocket)
        }
    }

    private fun startKeepAliveLoop(webSocket: WebSocket, myGen: Long) {
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch {
            while (isActive && isActiveDesired.get() && connectionGen.get() == myGen) {
                delay(30_000L)
                if (connectionGen.get() != myGen) break
                val ok = runCatching { webSocket.send(encodePingReqPacket().toByteString()) }.getOrDefault(false)
                if (!ok) break
            }
        }
    }

    private fun scheduleReconnect() {
        if (!isActiveDesired.get()) return
        reconnectJob?.cancel()
        val profilesCount = MatoMqttCodec.HANDSHAKE_PROFILES.size
        val backoffMs = when {
            reconnectAttempt < profilesCount -> 1_500L
            reconnectAttempt < profilesCount + 2 -> 6_000L
            else -> 18_000L
        }
        reconnectAttempt++
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (isActiveDesired.get()) {
                openSocket()
            }
        }
    }

    sealed class MqttPacket {
        data class ConnAck(val returnCode: Int) : MqttPacket()
        data class SubAck(val packetId: Int, val returnCodes: List<Int>) : MqttPacket()
        data class Publish(
            val topic: String,
            val payload: ByteArray,
            val qos: Int = 0,
            val packetId: Int? = null,
            val isRetained: Boolean = false,
        ) : MqttPacket()
        data object PingResp : MqttPacket()
    }

    /**
     * Streaming MQTT 3.1 / 3.1.1 frame decoder handling coalesced or fragmented binary WebSocket frames.
     */
    internal class MqttFrameAccumulator {
        private var buffer = ByteArray(0)

        fun appendAndDecode(chunk: ByteArray): List<MqttPacket> {
            if (chunk.isEmpty()) return emptyList()
            val combined = ByteArray(buffer.size + chunk.size)
            System.arraycopy(buffer, 0, combined, 0, buffer.size)
            System.arraycopy(chunk, 0, combined, buffer.size, chunk.size)

            val packets = mutableListOf<MqttPacket>()
            var offset = 0
            while (offset < combined.size) {
                if (offset + 2 > combined.size) break
                val header = combined[offset].toInt() and 0xFF
                val packetType = header ushr 4

                var multiplier = 1
                var remainingLength = 0
                var lenBytes = 0
                var completeLen = false
                var idx = offset + 1
                while (idx < combined.size && lenBytes < 4) {
                    val b = combined[idx++].toInt() and 0xFF
                    remainingLength += (b and 0x7F) * multiplier
                    lenBytes++
                    if ((b and 0x80) == 0) {
                        completeLen = true
                        break
                    }
                    multiplier *= 128
                }
                if (!completeLen) break
                val bodyStart = offset + 1 + lenBytes
                val packetEnd = bodyStart + remainingLength
                if (packetEnd > combined.size) break

                when (packetType) {
                    2 -> { // CONNACK
                        if (remainingLength >= 2) {
                            val rc = combined[bodyStart + 1].toInt() and 0xFF
                            packets.add(MqttPacket.ConnAck(rc))
                        }
                    }
                    3 -> { // PUBLISH (bit 0 = RETAIN, bits 1-2 = QoS, bit 3 = DUP)
                        val qos = (header and 0x06) ushr 1
                        val isRetained = (header and 0x01) != 0
                        if (remainingLength >= 2) {
                            val topicLen = ((combined[bodyStart].toInt() and 0xFF) shl 8) or
                                (combined[bodyStart + 1].toInt() and 0xFF)
                            val topicStart = bodyStart + 2
                            val topicEnd = (topicStart + topicLen).coerceAtMost(packetEnd)
                            val topic = String(combined, topicStart, topicEnd - topicStart, StandardCharsets.UTF_8)
                            val packetId = if (qos > 0 && topicEnd + 2 <= packetEnd) {
                                ((combined[topicEnd].toInt() and 0xFF) shl 8) or
                                    (combined[topicEnd + 1].toInt() and 0xFF)
                            } else {
                                null
                            }
                            val payloadStart = (topicEnd + if (qos > 0) 2 else 0).coerceAtMost(packetEnd)
                            val payload = combined.copyOfRange(payloadStart, packetEnd)
                            packets.add(MqttPacket.Publish(topic, payload, qos, packetId, isRetained))
                        }
                    }
                    9 -> { // SUBACK
                        if (remainingLength >= 2) {
                            val pid = ((combined[bodyStart].toInt() and 0xFF) shl 8) or
                                (combined[bodyStart + 1].toInt() and 0xFF)
                            val codes = (bodyStart + 2 until packetEnd).map { combined[it].toInt() and 0xFF }
                            packets.add(MqttPacket.SubAck(pid, codes))
                        }
                    }
                    13 -> packets.add(MqttPacket.PingResp)
                }

                offset = packetEnd
            }

            buffer = if (offset < combined.size) {
                combined.copyOfRange(offset, combined.size)
            } else {
                ByteArray(0)
            }
            return packets
        }
    }

    companion object {
        private const val TAG = "MatoMqttLive"
        private const val LIVE_TTL_MILLIS = 120_000L
        private const val RETAINED_STAGING_TTL_MILLIS = 10 * 60_000L
        private const val NOTIFY_DEBOUNCE_MS = 1_500L
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        internal val BROAD_FALLBACK_TOPICS = MatoMqttCodec.BROAD_FALLBACK_TOPICS
        internal val ROOT_WILDCARD_TOPICS = MatoMqttCodec.ROOT_WILDCARD_TOPICS

        internal fun shouldAllowBroadFallbackForLine(lineCode: String): Boolean =
            MatoMqttCodec.shouldAllowBroadFallbackForLine(lineCode)

        internal fun buildLineSubscriptionGroups(lineCode: String): List<List<String>> =
            MatoMqttCodec.buildLineSubscriptionGroups(lineCode)

        internal fun encodeConnectPacket(
            clientId: String,
            keepAliveSec: Int = 45,
            useMqtt31: Boolean = false,
        ): ByteArray = MatoMqttCodec.encodeConnectPacket(clientId, keepAliveSec, useMqtt31)

        internal fun encodeSubscribePacket(
            packetId: Int,
            topics: List<String>,
        ): ByteArray = MatoMqttCodec.encodeSubscribePacket(packetId, topics)

        internal fun encodeUnsubscribePacket(
            packetId: Int,
            topics: List<String>,
        ): ByteArray = MatoMqttCodec.encodeUnsubscribePacket(packetId, topics)

        internal fun encodePubAckPacket(packetId: Int): ByteArray =
            MatoMqttCodec.encodePubAckPacket(packetId)

        internal fun encodePingReqPacket(): ByteArray = MatoMqttCodec.encodePingReqPacket()

        internal fun encodeDisconnectPacket(): ByteArray = MatoMqttCodec.encodeDisconnectPacket()

        internal fun parseMatoMessage(
            topic: String,
            payload: ByteArray,
            nowMillis: Long = System.currentTimeMillis(),
            isRetained: Boolean = false,
        ): List<BusVehicle> = MatoMqttPayloadParser.parseMatoMessage(topic, payload, nowMillis, isRetained)

        internal fun isRegressiveTimestamp(existingTsSec: Long, incomingTsSec: Long): Boolean =
            MatoMqttCodec.isRegressiveTimestamp(existingTsSec, incomingTsSec)

        internal fun isRegressiveTimestamp(prev: BusVehicle, candidate: BusVehicle): Boolean =
            MatoMqttCodec.isRegressiveTimestamp(prev, candidate)

        internal fun isImplausibleKinematicJump(prev: BusVehicle, candidate: BusVehicle): Boolean =
            MatoMqttCodec.isImplausibleKinematicJump(prev, candidate)

        internal fun acceptsKinematicUpdate(
            prev: BusVehicle,
            candidate: BusVehicle,
            pendingOutlier: BusVehicle?,
        ): Boolean = MatoMqttCodec.acceptsKinematicUpdate(prev, candidate, pendingOutlier)
    }
}
