package com.tobus.data.network

import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers which MaTO GraphQL endpoints refused service, shared by every MaTO client, so a dead
 * host is not contacted again for each stop, line or query shape.
 *
 * Only explicit HTTP answers count: connection errors say more about the phone's network than about
 * the server, and HTTP 500 is how OTP reports a query its schema does not support.
 */
internal object MatoEndpointHealth {
    const val REFUSED_COOLDOWN_MS = 30L * 60L * 1000L
    const val OVERLOADED_COOLDOWN_MS = 5L * 60L * 1000L

    private val blockedUntilMillis = ConcurrentHashMap<String, Long>()

    fun isAvailable(endpoint: String, nowMillis: Long): Boolean =
        nowMillis >= (blockedUntilMillis[endpoint] ?: 0L)

    fun recordHttpFailure(endpoint: String, httpCode: Int, nowMillis: Long) {
        val cooldownMs = when (httpCode) {
            401, 403, 404, 405, 410 -> REFUSED_COOLDOWN_MS
            429, 502, 503, 504 -> OVERLOADED_COOLDOWN_MS
            else -> return
        }
        blockedUntilMillis[endpoint] = nowMillis + cooldownMs
    }

    fun reset() {
        blockedUntilMillis.clear()
    }
}
