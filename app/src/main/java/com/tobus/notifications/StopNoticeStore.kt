package com.tobus.notifications

import android.content.Context
import com.tobus.core.runSuspendCatching
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.data.model.servicealerts.stopNotices
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * What the stop widget and the arrival notifications say of a stop GTT has suspended or moved: there is room for a word or two.
 *
 * On 25/12/2026 stop 1276 was suspended and moved to another block, yet GTT's own board still gave line 46 live at 17:14: the
 * widget showed it as at any other stop, and so would have an arrival alert. The arrivals stay, as in the app's card (GTT may be
 * late in closing a notice), but the user is told, and a tap opens the card with the whole text.
 */
internal enum class StopNoticeKind {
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

    /** Opens the text of an arrival notification: its end gets cut when the notification is closed. */
    val notificationPrefix: String
        get() = when (this) {
            SUSPENDED -> tr("⚠\uFE0E Fermata sospesa · ", "⚠\uFE0E Stop suspended · ")
            MOVED -> tr("⚠\uFE0E Fermata spostata · ", "⚠\uFE0E Stop moved · ")
            OTHER -> tr("⚠\uFE0E Avviso GTT sulla fermata · ", "⚠\uFE0E GTT stop notice · ")
        }

    companion object {
        private val SOME_DAYS_REGEX = Regex("\\b(?:tutt[ei] (?:le|i|gli)|giornat[ae] d|nei giorni|ogni|nelle sole)\\b")
        private val MOVED_REGEX = Regex("\\b(?:spostat|avanzat|arretrat|trasferit)[ae]\\b")
        private val SUSPENDED_REGEX = Regex("\\b(?:sospes|soppress)[ae]\\b")

        /** [notices] are those of one stop, already in force: see [stopNotices]. Null when there are none. */
        fun of(notices: List<ServiceAlertInfo>): StopNoticeKind? = notices.map { notice ->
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

/** The notices of the stops followed by a widget or an alert, saved because most refreshes find the process just started. */
internal object StopNoticeStore {
    private const val PREFS_NAME = "tobus_stop_notices_v1"
    private const val KEY_READ_AT = "read_at"
    private const val KEY_NOTICES = "notices"

    /** The feed is 160 KB and these notices last days: not worth reading at every refresh. */
    private const val READ_AGAIN_AFTER_MILLIS = 30 * 60_000L

    /** Not confirmed for this long, a notice may have been closed: better the plain widget of always. */
    private const val FORGET_AFTER_MILLIS = 12 * 3_600_000L

    private const val READ_TIMEOUT_MILLIS = 4_000L

    /** An alert refreshes every few seconds: with GTT's server down it must not try each time. */
    private const val TRY_AGAIN_AFTER_MILLIS = 5 * 60_000L

    @Volatile
    private var lastTryMillis = 0L

    /** Reads GTT's notices when the saved ones are old. After a failure those stay. */
    suspend fun refreshIfOld(context: Context, stopNumbers: Collection<String>) {
        val now = System.currentTimeMillis()
        val saved = prefs(context)
        val isRecent = now - saved.getLong(KEY_READ_AT, 0L) in 0 until READ_AGAIN_AFTER_MILLIS
        // A stop chosen after the last reading has not been looked up yet
        val known = knownStops(context)
        if (isRecent && stopNumbers.all { known.has(it) }) return
        val repo = GttRealtimeRepository.getInstance(context)
        val inMemory = repo.lastKnownAlertsOrNull()?.takeIf { now - repo.lastAlertsFetchMillis in 0 until READ_AGAIN_AFTER_MILLIS }
        if (inMemory == null && now - lastTryMillis in 0 until TRY_AGAIN_AFTER_MILLIS) return
        lastTryMillis = now
        val alerts = inMemory ?: withTimeoutOrNull(READ_TIMEOUT_MILLIS) {
            runSuspendCatching { repo.fetchServiceAlertsNow() }.getOrNull()
        } ?: return
        save(context, stopNumbers, alerts, repo.longRunningAlertsFlow.value, now)
    }

    fun save(
        context: Context,
        stopNumbers: Collection<String>,
        alerts: List<ServiceAlertInfo>,
        older: List<ServiceAlertInfo>,
        nowMillis: Long,
    ) {
        val notices = JSONObject()
        // Widgets and alerts follow different stops: those of the other stay, brought up to date too
        for (number in knownStops(context).keys().asSequence().toSet() + stopNumbers) {
            notices.put(number, StopNoticeKind.of(stopNotices(alerts, older, number, nowMillis))?.name.orEmpty())
        }
        prefs(context).edit().putLong(KEY_READ_AT, nowMillis).putString(KEY_NOTICES, notices.toString()).apply()
    }

    fun saved(context: Context, stopNumber: String, nowMillis: Long): StopNoticeKind? {
        if (nowMillis - prefs(context).getLong(KEY_READ_AT, 0L) !in 0 until FORGET_AFTER_MILLIS) return null
        val name = knownStops(context).optString(stopNumber)
        return StopNoticeKind.entries.firstOrNull { it.name == name }
    }

    private fun knownStops(context: Context): JSONObject =
        runCatching { JSONObject(prefs(context).getString(KEY_NOTICES, null).orEmpty()) }.getOrDefault(JSONObject())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
