package com.tobus.widget

import android.content.Context
import com.tobus.data.model.FavoriteStop
import com.tobus.data.model.ServiceAlertInfo
import com.tobus.data.model.tr
import com.tobus.data.network.GttRealtimeRepository
import com.tobus.ui.screens.stopNotices
import com.tobus.util.runSuspendCatching
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * What the stop widget says of a stop GTT has suspended or moved, in the one word it has room for.
 *
 * On 25/12/2026 stop 1276 was suspended and moved to another block, yet GTT's own board still gave line 46 live at 17:14: the
 * widget showed it as at any other stop. The arrivals stay, as in the app's card (GTT may be late in closing a notice), but the
 * user is told, and a tap opens the card with the whole text.
 */
internal enum class StopWidgetNotice {
    SUSPENDED,
    MOVED,

    /** The word alone would say too much: works at the stop, or a suspension valid only on some days ("tutti i sabati"). */
    OTHER,
    ;

    val word: String
        get() = when (this) {
            SUSPENDED -> tr("sospesa", "suspended")
            MOVED -> tr("spostata", "moved")
            OTHER -> tr("avviso GTT", "GTT notice")
        }

    val emptyMessage: String
        get() = when (this) {
            SUSPENDED -> tr("Fermata sospesa secondo GTT. Tocca per i dettagli.", "GTT says this stop is suspended. Tap for details.")
            MOVED -> tr("Fermata spostata secondo GTT. Tocca per sapere dove.", "GTT says this stop has moved. Tap to see where.")
            OTHER -> tr(
                "Nessun passaggio imminente. C'è un avviso GTT su questa fermata: tocca per leggerlo.",
                "No upcoming departures. GTT has a notice about this stop: tap to read it.",
            )
        }

    companion object {
        private val SOME_DAYS_REGEX = Regex("\\b(?:tutt[ei] (?:le|i|gli)|giornat[ae] d|nei giorni|ogni|nelle sole)\\b")
        private val MOVED_REGEX = Regex("\\b(?:spostat|avanzat|arretrat|trasferit)[ae]\\b")
        private val SUSPENDED_REGEX = Regex("\\b(?:sospes|soppress)[ae]\\b")

        /** [notices] are those of one stop, already in force: see [stopNotices]. Null when there are none. */
        fun of(notices: List<ServiceAlertInfo>): StopWidgetNotice? = notices.map { notice ->
            val text = "${notice.headerText} ${notice.descriptionText}".lowercase()
            when {
                SOME_DAYS_REGEX.containsMatchIn(text) -> OTHER
                // "Sospesa e avanzata in via Ivrea": people have to know that there is another place to wait
                MOVED_REGEX.containsMatchIn(text) -> MOVED
                SUSPENDED_REGEX.containsMatchIn(text) -> SUSPENDED
                else -> OTHER
            }
        }.minOrNull()
    }
}

/** Second line of the widget. In the narrow one the notice takes all the room: the time after it was cut to "·…". */
internal fun stopWidgetSubtitle(stopCode: String, lines: String, time: String, notice: StopWidgetNotice?, isNarrow: Boolean): String = when {
    notice != null && isNarrow -> "⚠\uFE0E ${notice.word}"
    notice != null -> "#$stopCode · ⚠\uFE0E ${notice.word} · $time"
    isNarrow -> "#$stopCode · $time"
    else -> "#$stopCode · $lines · $time"
}

/** The notices of the favourite stops, saved because most refreshes find the process just started, or no network. */
internal object StopWidgetNotices {
    private const val PREFS_NAME = "tobus_stop_widget_notices_v1"
    private const val KEY_READ_AT = "read_at"
    private const val KEY_NOTICES = "notices"

    /** The feed is 160 KB and these notices last days: not worth reading at every refresh. */
    private const val READ_AGAIN_AFTER_MILLIS = 30 * 60_000L

    /** Not confirmed for this long, a notice may have been closed: better the plain widget of always. */
    private const val FORGET_AFTER_MILLIS = 12 * 3_600_000L

    private const val READ_TIMEOUT_MILLIS = 4_000L

    /** Reads GTT's notices when the saved ones are old. After a failure those stay. */
    suspend fun refreshIfOld(context: Context, favorites: List<FavoriteStop>) {
        val now = System.currentTimeMillis()
        val saved = prefs(context)
        val isRecent = now - saved.getLong(KEY_READ_AT, 0L) in 0 until READ_AGAIN_AFTER_MILLIS
        // A stop made favourite after the last reading has not been looked up yet
        if (isRecent && favorites.all { knownStops(context).has(it.displayCode) }) return
        val repo = GttRealtimeRepository.getInstance(context)
        val inMemory = repo.lastKnownAlertsOrNull()?.takeIf { now - repo.lastAlertsFetchMillis in 0 until READ_AGAIN_AFTER_MILLIS }
        val alerts = inMemory ?: withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
            runSuspendCatching { repo.fetchServiceAlertsNow() }.getOrNull()
        } ?: return
        save(context, favorites, alerts, repo.longRunningAlertsFlow.value, now)
    }

    fun save(
        context: Context,
        favorites: List<FavoriteStop>,
        alerts: List<ServiceAlertInfo>,
        older: List<ServiceAlertInfo>,
        nowMillis: Long,
    ) {
        val notices = JSONObject()
        for (stop in favorites) {
            notices.put(stop.displayCode, StopWidgetNotice.of(stopNotices(alerts, older, stop.displayCode, nowMillis))?.name.orEmpty())
        }
        prefs(context).edit().putLong(KEY_READ_AT, nowMillis).putString(KEY_NOTICES, notices.toString()).apply()
    }

    fun saved(context: Context, stopCode: String, nowMillis: Long): StopWidgetNotice? {
        if (nowMillis - prefs(context).getLong(KEY_READ_AT, 0L) !in 0 until FORGET_AFTER_MILLIS) return null
        val name = knownStops(context).optString(stopCode)
        return StopWidgetNotice.entries.firstOrNull { it.name == name }
    }

    private fun knownStops(context: Context): JSONObject =
        runCatching { JSONObject(prefs(context).getString(KEY_NOTICES, null).orEmpty()) }.getOrDefault(JSONObject())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
