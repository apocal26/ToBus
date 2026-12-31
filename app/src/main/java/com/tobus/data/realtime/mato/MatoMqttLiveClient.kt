package com.tobus.data.realtime.mato

import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.model.transit.BusVehicle
import com.tobus.data.realtime.gtfsrt.GtfsRtProtobufParser
import com.tobus.data.realtime.merge.GttVehicleMergeEngine
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okio.ByteString.Companion.toByteString

/**
 * Pure-Kotlin MQTT 3.1 / 3.1.1 over WebSocket client for 5T / Muoversi a Torino (MaTO) real-time
 * vehicle positions (`wss://mapi.5t.torino.it/scre`).
 *
 * Delegates MQTT wire encoding and topic group generation to [MatoMqttCodec], and multi-format
 * vehicle payload decoding to [MatoMqttPayloadParser].
 */
class MatoMqttLiveClient(
    internal val isDedicatedServiceClient: Boolean = false,
    private val baseClientProvider: () -> OkHttpClient,
) {
    internal val wsClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        baseClientProvider().newBuilder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // Long-lived streaming WebSocket
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val vehiclesById = ConcurrentHashMap<String, BusVehicle>()
    internal val retainedCandidatesById = ConcurrentHashMap<String, BusVehicle>()
    private val stationaryLiveFirstSeenById = ConcurrentHashMap<String, Long>()
    private val pendingTeleportById = ConcurrentHashMap<String, BusVehicle>()
    @Volatile
    internal var matoOnlyFallbackActive: Boolean = false
    internal val subscribedTopicsForConn = ConcurrentHashMap.newKeySet<String>()
    internal val subscribedTopicsByLine = ConcurrentHashMap<String, MutableSet<String>>()
    internal val broadFallbackTopicsForConn = ConcurrentHashMap.newKeySet<String>()
    internal val packetIdGen = AtomicInteger(1)
    internal val connectionGen = AtomicLong(0L)
    internal val isActiveDesired = AtomicBoolean(false)
    internal val isMqttConnected = AtomicBoolean(false)
    internal val lastMessageReceivedAtMillis = AtomicLong(0L)
    internal val lastParsedVehicleAtMillis = AtomicLong(0L)
    internal val lastLiveParsedVehicleAtMillis = AtomicLong(0L)
    internal val lastPingRespAtMillis = AtomicLong(0L)
    internal val connectedSinceMillis = AtomicLong(0L)
    internal val lastConnectAttemptAtMillis = AtomicLong(0L)
    internal val rawPublishCount = AtomicLong(0L)
    internal val livePublishCount = AtomicLong(0L)
    internal val retainedPublishCount = AtomicLong(0L)
    internal val parsedVehicleCount = AtomicLong(0L)
    internal val subAckAcceptedCount = AtomicInteger(0)
    internal val subAckRejectedCount = AtomicInteger(0)

    @Volatile
    internal var activeWebSocket: WebSocket? = null

    @Volatile
    internal var focusedLine: String = ""

    @Volatile
    internal var onFocusedLineUpdate: (() -> Unit)? = null

    @Volatile
    internal var lastNotifyMillis: Long = 0L

    @Volatile
    internal var lastErrorDetail: String? = null

    @Volatile
    internal var lastSampleTopic: String? = null

    @Volatile
    internal var lastPayloadPreview: String? = null

    @Volatile
    internal var workingProfileIdx: Int = -1

    @Volatile
    internal var rootWildcardDisallowed: Boolean = false

    @Volatile
    internal var rootWildcardSentAtMillis: Long = 0L

    @Volatile
    internal var hasPushedFocusedVehicle: Boolean = false

    internal val socketStateLock = Any()
    private val commandMutex = Mutex()

    @Volatile
    internal var reconnectAttempt = 0
    @Volatile
    internal var reconnectJob: Job? = null
    @Volatile
    internal var keepAliveJob: Job? = null
    @Volatile
    internal var silentFallbackJob: Job? = null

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

    fun setMatoOnlyFallbackActive(active: Boolean) {
        val previous = matoOnlyFallbackActive
        matoOnlyFallbackActive = active
        if (!active && previous) {
            stationaryLiveFirstSeenById.clear()
        }
    }

    fun isMatoOnlyFallbackActive(): Boolean = matoOnlyFallbackActive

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
            openSocketImpl()
        }
    }

    private fun pruneNonFocusedLineCaches(targetLine: String) {
        val key = targetLine.trim().uppercase()
        if (key.isEmpty()) return
        retainedCandidatesById.entries.removeIf { (k, v) ->
            val remove = !v.lineCode.equals(key, ignoreCase = true) && !v.rawRouteId.equals(key, ignoreCase = true)
            if (remove) stationaryLiveFirstSeenById.remove(k)
            remove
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
            synchronized(socketStateLock) {
                silentFallbackJob?.cancel()
                silentFallbackJob = null
            }
            pruneNonFocusedLineCaches(norm)
        }
        val wasActive = isActiveDesired.getAndSet(true)
        if (!wasActive || activeWebSocket == null) {
            lastConnectAttemptAtMillis.set(System.currentTimeMillis())
        }
        scope.launch {
            commandMutex.withLock {
                if (!isActiveDesired.get() || focusedLine != norm) return@withLock
                if (!wasActive || activeWebSocket == null) {
                    reconnectAttempt = 0
                    openSocketImpl()
                } else if (isMqttConnected.get()) {
                    val ws = activeWebSocket
                    val gen = connectionGen.get()
                    if (lineChanged) {
                        if (prevLine.isNotEmpty() && prevLine != norm) {
                            unsubscribeForLineImpl(ws, prevLine)
                        }
                        unsubscribeBroadFallbacks(ws, reason = "cambio linea → L.$norm")
                    }
                    if (focusedLine != norm) return@withLock
                    subscribeForLineImpl(ws, norm, includeSecondaryGroups = false)
                    if (ws != null && connectionGen.get() == gen && shouldAllowBroadFallbackForLine(norm)) {
                        val hasLineCached = vehiclesById.values.any {
                            it.lineCode.equals(norm, ignoreCase = true) ||
                                it.rawRouteId.equals(norm, ignoreCase = true)
                        }
                        if (!hasLineCached) {
                            scheduleSilentTopicFallbackImpl(ws, gen, norm, onlyIfNoParsedSince = System.currentTimeMillis())
                        }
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
        synchronized(socketStateLock) {
            silentFallbackJob?.cancel()
            silentFallbackJob = null
        }
        pruneNonFocusedLineCaches(norm)
        if (isMqttConnected.get()) {
            scope.launch {
                commandMutex.withLock {
                    if (!isActiveDesired.get() || !isMqttConnected.get() || focusedLine != norm) return@withLock
                    val ws = activeWebSocket
                    val gen = connectionGen.get()
                    if (prevLine.isNotEmpty() && prevLine != norm) {
                        unsubscribeForLineImpl(ws, prevLine)
                    }
                    unsubscribeBroadFallbacks(ws, reason = "cambio linea → L.$norm")
                    if (focusedLine != norm) return@withLock
                    subscribeForLineImpl(ws, norm, includeSecondaryGroups = false)
                    val hasLineCached = vehiclesById.values.any {
                        it.lineCode.equals(norm, ignoreCase = true) ||
                            it.rawRouteId.equals(norm, ignoreCase = true)
                    }
                    if (!hasLineCached && ws != null && isMqttConnected.get() && connectionGen.get() == gen &&
                        shouldAllowBroadFallbackForLine(norm)
                    ) {
                        scheduleSilentTopicFallbackImpl(ws, gen, norm, onlyIfNoParsedSince = System.currentTimeMillis())
                    }
                }
            }
        }
    }

    @Volatile
    private var lastNudgeMillis: Long = 0L

    fun ensureHealthyConnection(nowMillis: Long = System.currentTimeMillis()) {
        if (!isActiveDesired.get()) return
        if (SourceSwitch.isOff(RemoteSource.MATO)) {
            if (activeWebSocket != null) {
                scope.launch { openSocketImpl() }
            }
            return
        }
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
        val attemptAt = lastConnectAttemptAtMillis.get()
        val handshakeInFlight = ws == null &&
            attemptAt > 0L &&
            (nowMillis - attemptAt) in 0L until 3_000L
        if (handshakeInFlight) return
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
            lastConnectAttemptAtMillis.set(nowMillis)
            scope.launch {
                if (!isActiveDesired.get()) return@launch
                reconnectAttempt = 0
                openSocketImpl()
            }
        }
    }

    fun nudgeFocusedLineSubscription(
        lineCode: String?,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (!isActiveDesired.get() || SourceSwitch.isOff(RemoteSource.MATO)) return
        if (nowMillis - lastNudgeMillis < 30_000L) return
        lastNudgeMillis = nowMillis

        val targetLine = lineCode?.let { GtfsRtProtobufParser.normalizeGttLineCode(it) }
            ?.takeIf { it.isNotEmpty() && it != "?" }
            ?: focusedLine
        focusedLine = targetLine

        scope.launch {
            val ws: WebSocket?
            val connected: Boolean
            val connSince: Long
            val attemptAt: Long
            val shouldReconnect: Boolean
            val connectedAgeMs: Long
            synchronized(socketStateLock) {
                if (!isActiveDesired.get()) return@launch
                ws = activeWebSocket
                connected = isMqttConnected.get()
                connSince = connectedSinceMillis.get()
                attemptAt = lastConnectAttemptAtMillis.get()
                connectedAgeMs = if (connSince > 0L) nowMillis - connSince else 0L
                val lastActivity = maxOf(
                    lastParsedVehicleAtMillis.get(),
                    lastMessageReceivedAtMillis.get(),
                    lastPingRespAtMillis.get(),
                )
                val socketTrulyDead = connected && connectedAgeMs >= 95_000L &&
                    (lastActivity == 0L || (nowMillis - lastActivity) > 95_000L)
                val handshakeInProgress = ws != null && !connected &&
                    (attemptAt == 0L || (nowMillis - attemptAt) < 15_000L)
                val freshDialInFlight = ws == null && attemptAt > 0L && (nowMillis - attemptAt) in 0L until 3_000L
                shouldReconnect = when {
                    handshakeInProgress || freshDialInFlight -> false
                    socketTrulyDead -> {
                        reconnectAttempt = (reconnectAttempt + 1) % MatoMqttCodec.HANDSHAKE_PROFILES.size
                        true
                    }
                    ws == null || !connected -> {
                        reconnectAttempt = 0
                        true
                    }
                    else -> false
                }
            }
            if (!shouldReconnect && ws != null && connected) {
                if (shouldAllowBroadFallbackForLine(targetLine)) {
                    subscribeForLineImpl(ws, targetLine, includeSecondaryGroups = true)
                    if (connectedAgeMs >= 8_000L && lastParsedVehicleAtMillis.get() < connSince) {
                        sendBroadFallbackSubscriptions(ws)
                    }
                } else {
                    unsubscribeBroadFallbacks(ws, reason = "linea senza GPS (L.$targetLine)")
                    subscribeForLineImpl(ws, targetLine, includeSecondaryGroups = false)
                }
            } else if (shouldReconnect) {
                openSocketImpl()
            }
        }
    }

    fun stop() {
        val wsToClose: WebSocket?
        synchronized(socketStateLock) {
            isActiveDesired.set(false)
            isMqttConnected.set(false)
            connectedSinceMillis.set(0L)
            lastConnectAttemptAtMillis.set(0L)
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
            wsToClose = activeWebSocket
            activeWebSocket = null
        }
        if (wsToClose != null) {
            scope.launch {
                runCatching { wsToClose.send(encodeDisconnectPacket().toByteString()) }
                runCatching { wsToClose.close(1000, "App in background") }
                // Guarantee socket/ping timer release even when the peer stalls on readTimeout(0).
                delay(250L)
                runCatching { wsToClose.cancel() }
            }
        }
    }

    /**
     * Permanently tears down a dedicated service MQTT client, clearing callbacks, caches,
     * active socket, and its coroutine scope so no references leak after service stop.
     */
    fun destroy() {
        val wsToClose: WebSocket?
        synchronized(socketStateLock) {
            onFocusedLineUpdate = null
            isActiveDesired.set(false)
            isMqttConnected.set(false)
            connectedSinceMillis.set(0L)
            lastConnectAttemptAtMillis.set(0L)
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
            wsToClose = activeWebSocket
            activeWebSocket = null
        }
        runCatching { wsToClose?.send(encodeDisconnectPacket().toByteString()) }
        runCatching { wsToClose?.close(1000, "Service stopped") }
        runCatching { wsToClose?.cancel() }
        vehiclesById.clear()
        retainedCandidatesById.clear()
        stationaryLiveFirstSeenById.clear()
        pendingTeleportById.clear()
        scope.cancel()
    }

    fun snapshotFreshVehicles(nowMillis: Long = System.currentTimeMillis()): List<BusVehicle> {
        val activeTtlMillis = if (matoOnlyFallbackActive) LIVE_TTL_MATO_ONLY_FALLBACK_MILLIS else LIVE_TTL_MILLIS
        val cutoff = nowMillis - activeTtlMillis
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
                        detail = "silent=${silentSec}s>${activeTtlMillis / 1000L}s age=${ToBusDiagnosticsLog.formatDurationCompact(v.gpsAgeSeconds(nowMillis))} pos=${ToBusDiagnosticsLog.formatCoordPair(v.latitude, v.longitude)}",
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
                stationaryLiveFirstSeenById.remove(entry.key)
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
            var fallbackPromoteReason: String? = null
            if (deltaM <= 12.0 && !hasPositiveSpeed) {
                if (!matoOnlyFallbackActive) {
                    return
                }
                val busNowSec = normalizedBus.fetchedAtMillis / 1000L
                val isStaleExplicitTs = normalizedBus.hasExplicitTimestamp &&
                    normalizedBus.timestampSeconds > 0L &&
                    (busNowSec - normalizedBus.timestampSeconds) > STATIONARY_FALLBACK_MAX_EXPLICIT_AGE_SEC
                val isInsideDepot = com.tobus.data.model.fleet.GttFleetAnalyzer.resolveVehicleDepot(
                    normalizedBus,
                    nowMillis = normalizedBus.fetchedAtMillis,
                ) != null
                if (isStaleExplicitTs || isInsideDepot) {
                    return
                }
                val hasFreshAdvancingExplicitTs = normalizedBus.hasExplicitTimestamp &&
                    stagedRetained.hasExplicitTimestamp &&
                    normalizedBus.timestampSeconds > stagedRetained.timestampSeconds
                if (hasFreshAdvancingExplicitTs) {
                    val advSec = (normalizedBus.timestampSeconds - stagedRetained.timestampSeconds).coerceAtLeast(1L)
                    fallbackPromoteReason = "fallback_tsAdvance=+${advSec}s"
                } else {
                    val firstSeen = stationaryLiveFirstSeenById[canonId]
                    val spanMs = if (firstSeen != null) normalizedBus.fetchedAtMillis - firstSeen else -1L
                    if (firstSeen == null || spanMs < 0L || spanMs > LIVE_TTL_MATO_ONLY_FALLBACK_MILLIS) {
                        stationaryLiveFirstSeenById[canonId] = normalizedBus.fetchedAtMillis
                        if (!isDedicatedServiceClient && isFocused) {
                            ToBusDiagnosticsLog.record(
                                category = DiagCategory.VEHICLE,
                                message = "#$canonId L.${normalizedBus.lineCode} MQTT_LIVE_STATIONARY_ARMED",
                                detail = "from=retained delta=${deltaM.toInt()}m waiting>=${STATIONARY_FALLBACK_CONFIRM_SPAN_MS / 1000L}s_2nd_live",
                                severity = DiagSeverity.INFO,
                                timestampMillis = normalizedBus.fetchedAtMillis,
                            )
                        }
                        return
                    }
                    if (spanMs < STATIONARY_FALLBACK_CONFIRM_SPAN_MS) {
                        return
                    }
                    fallbackPromoteReason = "fallback_2live_span=${spanMs / 1000L}s"
                }
            }
            if (deltaM > 12.0) {
                verifiedMoveMillis = normalizedBus.fetchedAtMillis
            }
            retainedCandidatesById.remove(canonId)
            stationaryLiveFirstSeenById.remove(canonId)
            if (!isDedicatedServiceClient && isFocused) {
                val spdTag = normalizedBus.speedKmh?.let { "${it.toInt()}kmh" } ?: "-"
                val extraTag = fallbackPromoteReason?.let { " mode=$it" }.orEmpty()
                ToBusDiagnosticsLog.record(
                    category = DiagCategory.VEHICLE,
                    message = "#$canonId L.${normalizedBus.lineCode} MQTT_PROMOTED_LIVE",
                    detail = "from=retained delta=${deltaM.toInt()}m spd=$spdTag$extraTag age=${ToBusDiagnosticsLog.formatDurationCompact(normalizedBus.gpsAgeSeconds(normalizedBus.fetchedAtMillis))} pos=${ToBusDiagnosticsLog.formatCoordPair(normalizedBus.latitude, normalizedBus.longitude)}",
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


    internal fun activeBroadFallbackTopics(): Set<String> = broadFallbackTopicsForConn.toSet()

    internal fun unsubscribeBroadFallbacks(
        webSocket: WebSocket?,
        reason: String? = null,
    ): List<String> = unsubscribeBroadFallbacksImpl(webSocket, reason)

    internal fun sendBroadFallbackSubscriptions(webSocket: WebSocket) {
        sendBroadFallbackSubscriptionsImpl(webSocket)
    }

    internal fun sendRootWildcardSubscriptions(webSocket: WebSocket) {
        sendRootWildcardSubscriptionsImpl(webSocket)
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
            if (buffer.size + chunk.size > MAX_ACCUMULATOR_BUFFER_BYTES) {
                buffer = ByteArray(0)
                return emptyList()
            }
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
                var malformedVarint = false
                var idx = offset + 1
                while (idx < combined.size && lenBytes < 4) {
                    val b = combined[idx++].toInt() and 0xFF
                    remainingLength += (b and 0x7F) * multiplier
                    lenBytes++
                    if ((b and 0x80) == 0) {
                        completeLen = true
                        break
                    }
                    if (lenBytes == 4) {
                        malformedVarint = true
                        break
                    }
                    multiplier *= 128
                }
                if (malformedVarint || remainingLength < 0 || remainingLength > MAX_ACCUMULATOR_BUFFER_BYTES) {
                    buffer = ByteArray(0)
                    return packets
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
        internal const val TAG = "MatoMqttLive"
        internal const val MAX_ACCUMULATOR_BUFFER_BYTES = 256 * 1024
        private const val LIVE_TTL_MILLIS = 120_000L
        internal const val LIVE_TTL_MATO_ONLY_FALLBACK_MILLIS = 210_000L
        internal const val STATIONARY_FALLBACK_CONFIRM_SPAN_MS = 8_000L
        internal const val STATIONARY_FALLBACK_MAX_EXPLICIT_AGE_SEC = 120L
        private const val RETAINED_STAGING_TTL_MILLIS = 10 * 60_000L
        internal const val NOTIFY_DEBOUNCE_MS = 1_500L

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
