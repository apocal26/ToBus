package com.tobus.data.realtime.mato

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Remembers which MaTO GraphQL endpoints refused service, shared by every MaTO client, so a dead
 * host is not contacted again for each stop, line or query shape.
 *
 * Only explicit HTTP answers count: connection errors say more about the phone's network than about
 * the server, and HTTP 500 is how OTP reports a query its schema does not support.
 */
internal object MatoEndpointHealth {
    const val REFUSED_COOLDOWN_MS = 30L * 60L * 1000L

    /**
     * Also for 404: a server that is restarting answers it for a moment, and today a single endpoint gives MaTO's
     * boards and line catalogue, so half an hour without it costs more than one request every five minutes.
     */
    const val OVERLOADED_COOLDOWN_MS = 5L * 60L * 1000L

    /** Pause of the stop boards when no endpoint could even be reached. */
    const val UNREACHABLE_PAUSE_MS = 15L * 1000L

    private val blockedUntilMillis = ConcurrentHashMap<String, Long>()

    /** Pause of MaTO's stop boards after a round in which no endpoint gave one. Kept here so [reset] ends it too. */
    val stopBoardsDownUntilMillis = AtomicLong(0L)

    fun isAvailable(endpoint: String, nowMillis: Long): Boolean =
        nowMillis >= (blockedUntilMillis[endpoint] ?: 0L)

    fun recordHttpFailure(endpoint: String, httpCode: Int, nowMillis: Long) {
        val cooldownMs = when (httpCode) {
            401, 403, 405, 410 -> REFUSED_COOLDOWN_MS
            404, 429, 502, 503, 504 -> OVERLOADED_COOLDOWN_MS
            else -> return
        }
        blockedUntilMillis[endpoint] = nowMillis + cooldownMs
    }

    /** Outcome of the last stop board asked to MaTO, for the debug menu. [failures] maps each host to its reason. */
    data class ArrivalsOutcome(val atMillis: Long, val arrivals: Int, val failures: Map<String, String>, val answered: Boolean) {
        fun describe(nowMillis: Long): String {
            val age = "${((nowMillis - atMillis) / 1000L).coerceAtLeast(0L)} s fa"
            if (answered) return "$arrivals arrivi · $age"
            return "Guasto · $age (" + failures.entries.joinToString { "${it.key} ${it.value}" }.ifEmpty { "in pausa" } + ")"
        }
    }

    /** `null` until a stop is opened. The positions (MQTT) have their own row and can work while the boards do not. */
    @Volatile
    var lastArrivals: ArrivalsOutcome? = null

    /** The network is back: a pause this short was given for being offline. The long ones protect MaTO's servers and stay. */
    fun forgetOfflinePause(nowMillis: Long) {
        stopBoardsDownUntilMillis.updateAndGet { until -> if (until - nowMillis <= UNREACHABLE_PAUSE_MS) 0L else until }
    }

    fun reset() {
        lastArrivals = null
        blockedUntilMillis.clear()
        stopBoardsDownUntilMillis.set(0L)
    }
}
