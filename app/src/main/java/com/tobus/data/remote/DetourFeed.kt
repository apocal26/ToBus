package com.tobus.data.remote

import com.tobus.data.preferences.isDetourTrialEnabled
import android.content.Context
import com.tobus.BuildConfig
import com.tobus.core.awaitResponse
import com.tobus.core.runSuspendCatching
import com.tobus.data.model.detours.DrawnDetour
import com.tobus.data.model.detours.DrawnDetours
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.core.GttIdentifiers
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The detours drawn by `tools/detours`: one small file published by a scheduled job of the repository (docs/DEVIAZIONI.md).
 * If the file is missing, old or unreadable there are simply no drawings, and GTT's notice stays as before.
 */
object DetourFeed {
    /**
     * On since 1.2.0, after the checks of 27, 28 and 29/12/2026 (docs/DEVIAZIONI.md). With false here only the trial switch of the debug
     * menu turns them on ([ToBusPreferences.isDetourTrialEnabled]).
     */
    const val IS_ON = true

    private const val URL = "https://raw.githubusercontent.com/${BuildConfig.GITHUB_REPO}/detours-data/detours.json"
    /**
     * A few kB, asked only while the map or a widget is in use: the job publishes
     * about every quarter of an hour, and a detour just begun or just over must not wait here for longer than that.
     */
    private const val REFRESH_MS = 10L * 60L * 1000L
    private const val RETRY_MS = 10L * 60L * 1000L
    private const val MAX_BYTES = 512L * 1024L

    private val client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS).build()
    }
    private val lock = Mutex()
    private var lastTryMillis = 0L
    private var parsedFrom = 0L
    private var parsed: List<DrawnDetour> = emptyList()

    fun isEnabled(context: Context): Boolean = IS_ON || ToBusPreferences.getInstance(context).isDetourTrialEnabled()

    /** The detours of the last file, downloading a new one at most every ten minutes. [baseUrl] is for the tests. */
    suspend fun current(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        baseUrl: String = URL,
    ): List<DrawnDetour> = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = File(context.filesDir, "detours.json")
            // The clock may have been moved back: a file or a try "of the future" counts as old
            val fileIsFresh = file.exists() && nowMillis - file.lastModified() in 0 until REFRESH_MS
            if (!fileIsFresh && nowMillis - lastTryMillis !in 0 until RETRY_MS) {
                lastTryMillis = nowMillis
                download(baseUrl)?.let { text ->
                    val fresh = File(context.filesDir, "detours.json.new")
                    fresh.writeText(text)
                    fresh.setLastModified(nowMillis)
                    fresh.renameTo(file)
                }
            }
            if (!file.exists()) return@withLock emptyList()
            // Parsed again every few minutes too: a drawing also expires while the file stays the same
            val key = file.lastModified() + nowMillis / RETRY_MS
            if (key != parsedFrom) {
                parsed = runCatching {
                    DrawnDetours.parse(file.readText(), GttIdentifiers::normalizeGttLineCode, nowMillis / 1000L)
                }.getOrDefault(emptyList())
                parsedFrom = key
            }
            parsed
        }
    }

    private suspend fun download(url: String): String? = runSuspendCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", TOBUS_USER_AGENT).build())
            .awaitResponse().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null || body.contentLength() > MAX_BYTES) return@use null
                body.string().takeIf { it.trimStart().startsWith("{") }
            }
    }.getOrNull()

    internal fun resetForTest() {
        lastTryMillis = 0L
        parsedFrom = 0L
        parsed = emptyList()
    }
}
