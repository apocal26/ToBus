package com.tobus.data.network

import com.tobus.BuildConfig
import com.tobus.util.awaitResponse
import com.tobus.util.runSuspendCatching
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

/** A service the app reads from, with the name used for it in `config/sources.json`. */
enum class RemoteSource(val id: String) {
    /** The stop boards of GTT's website. The timetables come from the same host, so the path decides. */
    PALINA("palina"),

    /** Arrivals, routes and positions of 5T / MaTO, over HTTP and MQTT. */
    MATO("mato"),
    BUSONE("busone"),
    GTT_LIVE("gtt_live"),
    GTT_TIMETABLES("gtt_timetables"),
    ORTHOPHOTO("orthophoto"),
    OSM_TILES("osm_tiles"),
    ;

    companion object {
        fun of(url: HttpUrl): RemoteSource? = when {
            url.host.endsWith("muoversiatorino.it") || url.host.endsWith("5t.torino.it") -> MATO
            url.host == "www.gtt.to.it" -> if (url.encodedPath.startsWith("/open_data/")) GTT_TIMETABLES else PALINA
            url.host == "percorsieorari.gtt.to.it" -> GTT_LIVE
            url.host == "proxy.busone.app" -> BUSONE
            url.host == "opengis.csi.it" -> ORTHOPHOTO
            url.host.endsWith("tile.openstreetmap.org") || url.host.endsWith("tile.openstreetmap.fr") -> OSM_TILES
            else -> null
        }
    }
}

/**
 * Turns a source off on every phone without a new version of the app: some have no written licence (docs/DATA_SOURCES.md), and if
 * their owner objects a store review would take days. `config/sources.json` on the main branch holds only names: `{"off": ["mato"]}`.
 *
 * A source that is off behaves exactly like one that does not answer, a case every reader already handles. If the file cannot be
 * read, the last one read stays valid: a source switched off on request must not come back because of a network error.
 */
object SourceSwitch : Interceptor {
    private const val URL = "https://raw.githubusercontent.com/${BuildConfig.GITHUB_REPO}/main/config/sources.json"
    private const val FILE_NAME = "sources.json"
    internal const val REFRESH_MS = 6L * 3600L * 1000L
    private const val RETRY_MS = 30L * 60L * 1000L
    private const val MAX_BYTES = 16L * 1024L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isRefreshing = AtomicBoolean(false)
    private val client by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS).build()
    }

    @Volatile private var file: File? = null
    @Volatile private var off: Set<RemoteSource> = emptySet()
    @Volatile private var lastTryMillis = 0L

    /** Reads the last list. Called before any client is used, from the app as well as from widgets and alerts. */
    fun attach(filesDir: File) {
        if (file != null) return
        val stored = File(filesDir, FILE_NAME)
        off = runCatching { parse(stored.readText()) }.getOrNull().orEmpty()
        file = stored
    }

    fun isOff(source: RemoteSource): Boolean = source in off

    /** Refuses the calls to a source that is off, before they leave the phone. The first call also asks for a new list when it is old. */
    override fun intercept(chain: Interceptor.Chain): Response {
        refreshIfOld()
        val source = RemoteSource.of(chain.request().url)
        if (source != null && isOff(source)) throw IOException("Source ${source.id} is switched off")
        return chain.proceed(chain.request())
    }

    private fun refreshIfOld(nowMillis: Long = System.currentTimeMillis()) {
        val stored = file ?: return
        // The clock may have been moved back: a list or a try "of the future" counts as old
        val isFresh = nowMillis - stored.lastModified() in 0 until REFRESH_MS
        if (isFresh || nowMillis - lastTryMillis in 0 until RETRY_MS || !isRefreshing.compareAndSet(false, true)) return
        lastTryMillis = nowMillis
        scope.launch {
            try {
                refresh(stored, URL)
            } finally {
                isRefreshing.set(false)
            }
        }
    }

    internal suspend fun refresh(stored: File, url: String) {
        val text = runSuspendCatching {
            client.newCall(Request.Builder().url(url).header("User-Agent", TOBUS_USER_AGENT).build()).awaitResponse().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null || body.contentLength() > MAX_BYTES) null else body.string()
            }
        }.getOrNull() ?: return
        val fresh = parse(text) ?: return
        off = fresh
        runCatching {
            val new = File(stored.path + ".new")
            new.writeText(text)
            new.renameTo(stored)
        }
    }

    /** The sources named in the file; names this version does not know are ignored. Null when it is not the expected file. */
    internal fun parse(text: String): Set<RemoteSource>? = runCatching {
        val names = JSONObject(text).getJSONArray("off")
        (0 until names.length()).mapNotNull { i -> RemoteSource.entries.find { it.id == names.getString(i) } }.toSet()
    }.getOrNull()

    internal fun resetForTest(sources: Set<RemoteSource> = emptySet()) {
        file = null
        off = sources
        lastTryMillis = 0L
    }
}
