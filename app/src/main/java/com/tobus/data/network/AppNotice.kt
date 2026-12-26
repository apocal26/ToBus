package com.tobus.data.network

import com.tobus.BuildConfig
import com.tobus.data.model.AppLocale
import org.json.JSONObject

/** Title and paragraphs of a notice in one language. An empty line separates two paragraphs. */
data class AppNoticeText(val title: String, val lines: List<String>)

/**
 * A message from ToBus itself, for the few cases that matter to everyone: a source switched off, a long fault, a version not to be
 * used. It travels in the file that [SourceSwitch] already reads, so it costs no request. It is words only: whatever is in the file
 * can never open an address, show HTML or run anything (docs/DATA_SOURCES.md).
 */
data class AppNotice(
    val id: String,
    val untilEpochSeconds: Long,
    val minVersionCode: Int?,
    val maxVersionCode: Int?,
    val italian: AppNoticeText,
    val english: AppNoticeText,
) {
    val text: AppNoticeText get() = if (AppLocale.isItalian()) italian else english

    fun isCurrent(nowMillis: Long, versionCode: Int = BuildConfig.VERSION_CODE): Boolean =
        nowMillis / 1000L < untilEpochSeconds &&
            versionCode >= (minVersionCode ?: Int.MIN_VALUE) &&
            versionCode <= (maxVersionCode ?: Int.MAX_VALUE)

    companion object {
        internal const val MAX_TITLE = 100
        internal const val MAX_BODY = 1000
        private const val MAX_ID = 100

        // Year 2286. A date written by mistake in milliseconds would otherwise keep the notice on screen for ever
        private const val MAX_EPOCH_SECONDS = 10_000_000_000L

        /**
         * The notice in the file, or null when there is none or anything in it is wrong or too long: half a message could say the
         * opposite of the whole one. The list of sources is read apart, so a mistake here never touches it.
         */
        internal fun parse(fileText: String): AppNotice? = runCatching {
            val json = JSONObject(fileText).getJSONObject("notice")
            AppNotice(
                id = json.getString("id").trim().also { require(it.length in 1..MAX_ID) },
                untilEpochSeconds = json.getLong("until").also { require(it in 1 until MAX_EPOCH_SECONDS) },
                minVersionCode = if (json.has("minVersionCode")) json.getInt("minVersionCode") else null,
                maxVersionCode = if (json.has("maxVersionCode")) json.getInt("maxVersionCode") else null,
                italian = textOf(json.getJSONObject("it")),
                english = textOf(json.getJSONObject("en")),
            )
        }.getOrNull()

        private fun textOf(json: JSONObject): AppNoticeText {
            val title = json.getString("title").trim()
            val array = json.getJSONArray("lines")
            val lines = (0 until array.length()).map { array.getString(it).trim() }
            require(title.length in 1..MAX_TITLE && lines.any { it.isNotEmpty() })
            require(lines.sumOf { it.length + 1 } - 1 <= MAX_BODY)
            return AppNoticeText(title, lines)
        }
    }
}
