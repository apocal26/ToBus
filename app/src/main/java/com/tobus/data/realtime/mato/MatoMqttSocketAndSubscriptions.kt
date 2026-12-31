package com.tobus.data.realtime.mato

import android.util.Log
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.remote.RemoteSource
import com.tobus.data.remote.SourceSwitch
import com.tobus.data.remote.TOBUS_USER_AGENT
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

internal fun matoSocketRequest(profile: MatoMqttCodec.HandshakeProfile): Request = Request.Builder()
    .url(profile.url)
    .header("Host", "mapi.5t.torino.it")
    .header("User-Agent", TOBUS_USER_AGENT)
    .apply { profile.subProtocol?.let { header("Sec-WebSocket-Protocol", it) } }
    .build()

internal fun MatoMqttLiveClient.openSocketImpl() {
    val myGen: Long
    val previousSocket: WebSocket?
    val profileIdx: Int
    val profile: MatoMqttCodec.HandshakeProfile
    var switchedOff = false
    synchronized(socketStateLock) {
        if (!isActiveDesired.get()) return
        reconnectJob?.cancel()
        reconnectJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null
        silentFallbackJob?.cancel()
        silentFallbackJob = null
        myGen = connectionGen.incrementAndGet()
        isMqttConnected.set(false)
        connectedSinceMillis.set(0L)
        previousSocket = activeWebSocket
        activeWebSocket = null
        if (SourceSwitch.isOff(RemoteSource.MATO)) {
            lastConnectAttemptAtMillis.set(0L)
            lastErrorDetail = "Fonte MaTO disattivata"
            switchedOff = true
            profileIdx = 0
            profile = MatoMqttCodec.HANDSHAKE_PROFILES[0]
        } else {
            lastConnectAttemptAtMillis.set(System.currentTimeMillis())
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
            profileIdx = if (workingProfileIdx in profiles.indices && reconnectAttempt == 0) {
                workingProfileIdx
            } else {
                reconnectAttempt % profiles.size
            }
            profile = profiles[profileIdx]
        }
    }
    previousSocket?.cancel()
    if (switchedOff) return

    val request = matoSocketRequest(profile)

    val accumulator = MatoMqttLiveClient.MqttFrameAccumulator()
    var listenerTerminated = false
    val socket = wsClient.newWebSocket(
        request,
        object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val stillCurrent = synchronized(socketStateLock) {
                    if (!isActiveDesired.get() || connectionGen.get() != myGen) {
                        false
                    } else {
                        activeWebSocket = webSocket
                        lastErrorDetail = "Handshake MQTT…"
                        true
                    }
                }
                if (!stillCurrent) {
                    webSocket.close(1000, "Superseded")
                    return
                }
                val clientId = "tobus_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val connectBytes = MatoMqttLiveClient.encodeConnectPacket(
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
                        is MatoMqttLiveClient.MqttPacket.ConnAck -> {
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
                                subscribeForLineImpl(webSocket, focusedLine, includeSecondaryGroups = false)
                                startKeepAliveLoop(webSocket, myGen)
                                if (MatoMqttLiveClient.shouldAllowBroadFallbackForLine(focusedLine)) {
                                    scheduleSilentTopicFallbackImpl(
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
                        is MatoMqttLiveClient.MqttPacket.SubAck -> {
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
                        is MatoMqttLiveClient.MqttPacket.Publish -> {
                            if (pkt.qos == 1 && pkt.packetId != null) {
                                runCatching {
                                    webSocket.send(MatoMqttLiveClient.encodePubAckPacket(pkt.packetId).toByteString())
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
                            val parsed = MatoMqttLiveClient.parseMatoMessage(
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
                                Log.d(MatoMqttLiveClient.TAG, "MaTO unparsed frame #$count topic='${pkt.topic}' payload='$preview'")
                                if (count == 1L) {
                                    onFocusedLineUpdate?.invoke()
                                }
                            }
                        }
                        is MatoMqttLiveClient.MqttPacket.PingResp -> {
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
                    nowMillis - lastNotifyMillis >= MatoMqttLiveClient.NOTIFY_DEBOUNCE_MS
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
                val parsed = MatoMqttLiveClient.parseMatoMessage("", text.toByteArray(StandardCharsets.UTF_8), nowMillis)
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
                    if (touched && nowMillis - lastNotifyMillis >= MatoMqttLiveClient.NOTIFY_DEBOUNCE_MS) {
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
                val handled = synchronized(socketStateLock) {
                    listenerTerminated = true
                    if (connectionGen.get() != myGen) {
                        false
                    } else {
                        val now = System.currentTimeMillis()
                        if (rootWildcardSentAtMillis > 0L && (now - rootWildcardSentAtMillis) < 3_000L) {
                            rootWildcardDisallowed = true
                        }
                        isMqttConnected.set(false)
                        lastConnectAttemptAtMillis.set(0L)
                        if (activeWebSocket === webSocket) {
                            activeWebSocket = null
                        }
                        keepAliveJob?.cancel()
                        keepAliveJob = null
                        silentFallbackJob?.cancel()
                        silentFallbackJob = null
                        if (lastErrorDetail == null) {
                            lastErrorDetail = "Chiuso ($code)"
                        }
                        true
                    }
                }
                if (handled) {
                    val svcSuffix = if (isDedicatedServiceClient) " [svc]" else ""
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.MQTT,
                        message = "WS chiuso ($code) [${profile.label}]$svcSuffix",
                        detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()} subOk=${subAckAcceptedCount.get()}/rej=${subAckRejectedCount.get()}",
                        severity = DiagSeverity.WARN,
                    )
                    onFocusedLineUpdate?.invoke()
                    scheduleReconnect(myGen)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val handled = synchronized(socketStateLock) {
                    listenerTerminated = true
                    if (connectionGen.get() != myGen) {
                        false
                    } else {
                        val now = System.currentTimeMillis()
                        if (rootWildcardSentAtMillis > 0L && (now - rootWildcardSentAtMillis) < 3_000L) {
                            rootWildcardDisallowed = true
                        }
                        isMqttConnected.set(false)
                        lastConnectAttemptAtMillis.set(0L)
                        if (activeWebSocket === webSocket) {
                            activeWebSocket = null
                        }
                        keepAliveJob?.cancel()
                        keepAliveJob = null
                        silentFallbackJob?.cancel()
                        silentFallbackJob = null
                        val codePart = response?.code?.let { "HTTP $it · " }.orEmpty()
                        lastErrorDetail = (codePart + (t.message ?: "Errore WS")).take(44)
                        true
                    }
                }
                if (handled && !SourceSwitch.isOff(RemoteSource.MATO)) {
                    Log.d(MatoMqttLiveClient.TAG, "MaTO MQTT fail [${profile.label}]: $lastErrorDetail")
                    val svcSuffix = if (isDedicatedServiceClient) " [svc]" else ""
                    ToBusDiagnosticsLog.record(
                        category = DiagCategory.MQTT,
                        message = "Errore WS [${profile.label}]$svcSuffix: $lastErrorDetail",
                        detail = "attempt=$reconnectAttempt",
                        severity = DiagSeverity.ERROR,
                    )
                    onFocusedLineUpdate?.invoke()
                    scheduleReconnect(myGen)
                }
            }
        },
    )
    val shouldCancelNewSocket = synchronized(socketStateLock) {
        if (isActiveDesired.get() && connectionGen.get() == myGen && !listenerTerminated) {
            activeWebSocket = socket
            false
        } else {
            true
        }
    }
    if (shouldCancelNewSocket) {
        socket.cancel()
    }
}

private fun MatoMqttLiveClient.sendUniqueSubscriptions(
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
                webSocket.send(MatoMqttLiveClient.encodeSubscribePacket(packetId, listOf(singleTopic)).toByteString())
            }
        }
    } else {
        for (batch in fresh.chunked(4)) {
            val packetId = (packetIdGen.getAndIncrement() and 0x7FFF).coerceAtLeast(1)
            runCatching {
                webSocket.send(MatoMqttLiveClient.encodeSubscribePacket(packetId, batch).toByteString())
            }
        }
    }
}

internal fun MatoMqttLiveClient.unsubscribeBroadFallbacksImpl(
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
                ws.send(MatoMqttLiveClient.encodeUnsubscribePacket(packetId, batch).toByteString())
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

internal fun MatoMqttLiveClient.unsubscribeForLineImpl(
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
            ws.send(MatoMqttLiveClient.encodeUnsubscribePacket(packetId, batch).toByteString())
        }
    }
}

internal fun MatoMqttLiveClient.subscribeForLineImpl(
    webSocket: WebSocket?,
    lineCode: String,
    includeSecondaryGroups: Boolean = false,
) {
    val ws = webSocket ?: return
    if (lineCode.isBlank() || lineCode == "?") return
    val groups = MatoMqttLiveClient.buildLineSubscriptionGroups(lineCode)
    groups.getOrNull(0)?.let { sendUniqueSubscriptions(ws, it, onePerPacket = true, ownerLine = lineCode) }
    if (includeSecondaryGroups) {
        groups.getOrNull(1)?.let { sendUniqueSubscriptions(ws, it, onePerPacket = false, ownerLine = lineCode) }
        sendSecondaryLineGroups(ws, groups, ownerLine = lineCode)
    }
}

private fun MatoMqttLiveClient.sendSecondaryLineGroups(
    webSocket: WebSocket,
    groups: List<List<String>>,
    ownerLine: String? = null,
) {
    for (topics in groups.drop(1)) {
        if (topics.isEmpty()) continue
        sendUniqueSubscriptions(webSocket, topics, onePerPacket = false, ownerLine = ownerLine)
    }
}

internal fun MatoMqttLiveClient.sendBroadFallbackSubscriptionsImpl(webSocket: WebSocket) {
    sendUniqueSubscriptions(
        webSocket = webSocket,
        topics = MatoMqttLiveClient.BROAD_FALLBACK_TOPICS,
        onePerPacket = true,
        isBroadFallback = true,
    )
}

internal fun MatoMqttLiveClient.sendRootWildcardSubscriptionsImpl(webSocket: WebSocket) {
    sendUniqueSubscriptions(
        webSocket = webSocket,
        topics = MatoMqttLiveClient.ROOT_WILDCARD_TOPICS,
        onePerPacket = true,
        isBroadFallback = true,
    )
}

internal fun MatoMqttLiveClient.scheduleSilentTopicFallbackImpl(
    webSocket: WebSocket,
    myGen: Long,
    lineCode: String,
    onlyIfNoParsedSince: Long,
) {
    synchronized(socketStateLock) {
        silentFallbackJob?.cancel()
        if (!isActiveDesired.get() || !MatoMqttLiveClient.shouldAllowBroadFallbackForLine(lineCode) || connectionGen.get() != myGen) {
            silentFallbackJob = null
            return
        }
        silentFallbackJob = scope.launch {
            delay(2_000L)
            if (!isActive || connectionGen.get() != myGen || !isMqttConnected.get()) return@launch
            if (!focusedLine.equals(lineCode, ignoreCase = true)) return@launch
            if (lastParsedVehicleAtMillis.get() >= onlyIfNoParsedSince) return@launch

            sendSecondaryLineGroups(webSocket, MatoMqttLiveClient.buildLineSubscriptionGroups(lineCode), ownerLine = lineCode)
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

            sendBroadFallbackSubscriptionsImpl(webSocket)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.MQTT,
                message = "Escalation topic L.$lineCode: fallback ampio /ALL (+4s silenzio)",
                detail = "raw=${rawPublishCount.get()} parsed=${parsedVehicleCount.get()}",
                severity = DiagSeverity.INFO,
            )
        }
    }
}

internal fun MatoMqttLiveClient.startKeepAliveLoop(webSocket: WebSocket, myGen: Long) {
    synchronized(socketStateLock) {
        keepAliveJob?.cancel()
        if (!isActiveDesired.get() || connectionGen.get() != myGen) {
            keepAliveJob = null
            return
        }
        keepAliveJob = scope.launch {
            while (isActive && isActiveDesired.get() && connectionGen.get() == myGen) {
                delay(30_000L)
                if (!isActiveDesired.get() || connectionGen.get() != myGen) break
                val ok = runCatching { webSocket.send(MatoMqttLiveClient.encodePingReqPacket().toByteString()) }.getOrDefault(false)
                if (!ok) break
            }
        }
    }
}

private fun MatoMqttLiveClient.scheduleReconnect(expectedGen: Long) {
    synchronized(socketStateLock) {
        if (!isActiveDesired.get() || SourceSwitch.isOff(RemoteSource.MATO) || connectionGen.get() != expectedGen) return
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
            if (isActiveDesired.get() && connectionGen.get() == expectedGen) {
                openSocketImpl()
            }
        }
    }
}
