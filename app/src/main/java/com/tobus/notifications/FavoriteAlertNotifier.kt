package com.tobus.notifications

import com.tobus.data.preferences.clearNextFavoriteAlertAlarmAtMillis
import com.tobus.data.preferences.getNextFavoriteAlertAlarmAtMillis
import com.tobus.data.preferences.getSeenAlertFingerprints
import com.tobus.data.preferences.isAlertBaselineSeeded
import com.tobus.data.preferences.markAlertFingerprintsSeen
import com.tobus.data.preferences.setAlertBaselineSeeded
import com.tobus.data.preferences.setNextFavoriteAlertAlarmAtMillis
import com.tobus.core.hasNotificationPermission

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.servicealerts.ServiceAlertCategory
import com.tobus.data.model.servicealerts.ServiceAlertInfo
import com.tobus.data.model.servicealerts.ServiceAlertOrganizer
import com.tobus.data.preferences.ToBusPreferences
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

data class MatchedFavoriteAlert(
    val alert: ServiceAlertInfo,
    val matchedLines: List<String>,
    val contentFingerprint: String,
    val allFingerprints: Set<String>,
)

/**
 * Deduplicated, battery-friendly notification engine for new GTT service alerts
 * affecting the user's favorite lines.
 *
 * Anti-repetition guarantees:
 * - Tracks BOTH a normalized content SHA-256 fingerprint (`c:<hash>`) AND the feed entity ID (`id:<id>`).
 * - If GTT regenerates alert IDs every morning, the content fingerprint still matches -> NEVER re-notifies.
 * - If GTT edits minor punctuation/typos while keeping the same ID, the ID fingerprint still matches -> NEVER re-notifies.
 * - Keeps seen fingerprints for 90 days in persistent SharedPreferences.
 * - Seeds already-active alerts on first opt-in so enabling notifications never floods the user with old notices.
 */
object FavoriteAlertNotifier {

    private const val TAG = "ToBusAlertNotifier"
    const val CHANNEL_ID = "tobus_favorite_alerts"
    const val EXTRA_OPEN_ALERTS_LINE = "extra_open_alerts_line"
    const val EXTRA_OPEN_ALERTS_DIALOG = "extra_open_alerts_dialog"
    private const val SUMMARY_NOTIFICATION_ID = 42_000
    private const val MAX_INDIVIDUAL_NOTIFICATIONS = 3
    internal const val NETWORK_WIDE_MATCH_TOKEN = "RETE_GTT"

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val SINGLE_VEHICLE_FLEET_NOTICE_REGEX = Regex(
        pattern = "\\b(?:sul|sulla|del|della|il|la)?\\s*(?:mezzo|vettura|matricola)\\s*(?:(?:n|nr|num|numero)\\s*)?\\d{3,5}\\b",
        option = RegexOption.IGNORE_CASE,
    )
    private val SINGLE_VEHICLE_TRANSIT_NOTICE_REGEX = Regex(
        pattern = "\\b(?:sul|sulla|del|della|il|la)?\\s*(?:bus|autobus|tram|treno)\\s*(?:(?:n|nr|num|numero)\\s*)?\\d{4,5}\\b",
        option = RegexOption.IGNORE_CASE,
    )
    private val SINGLE_VEHICLE_TRANSIT_SUPPRESS_KEYWORDS = listOf(
        "capacita",
        "capienza",
        "posti disponibili",
        "posti non garantit",
        "salita a bordo",
        "sovraffollament",
        "affollament",
        "guast",
        "avaria",
        "aria condizionata",
        "climatizz",
        "riscaldament",
        "pedana",
    )
    private val HARD_STRIKE_OR_NETWORK_KEYWORDS = listOf(
        "sciopero",
        "tutte le linee",
        "tutta la rete",
        "intera rete",
        "rete urbana",
        "rete di superficie",
        "trasporto pubblico",
        "servizio sospeso",
        "circolazione sospesa",
        "blocco della circolazione",
        "blocco circolazione",
    )
    private val LOW_VALUE_PUSH_PHRASES = listOf(
        "capacita",
        "capienza",
        "posti disponibili",
        "salita a bordo",
        "posti non garantit",
        "sovraffollament",
        "affollament",
        "pedana",
        "aria condizionata",
        "climatizzaz",
        "validatric",
        "obliteratric",
        "emettitric",
        "ascensor",
        "scala mobile",
        "scale mobili",
        "biglietteria",
    )
    private val processLock = Any()

    internal fun isLowValueVehicleOrGenericPushNoise(
        alert: ServiceAlertInfo,
        category: ServiceAlertCategory = alert.classifyCategory(),
    ): Boolean {
        if (category == ServiceAlertCategory.CRITICAL) return false
        val normText = normalizeTextForFingerprint("${alert.headerText} ${alert.descriptionText}")
        if (normText.contains("sciopero")) return false
        if (alert.isSingleVehicleCapacityNotice()) return true
        if (SINGLE_VEHICLE_FLEET_NOTICE_REGEX.containsMatchIn(normText)) {
            return true
        }
        if (SINGLE_VEHICLE_TRANSIT_NOTICE_REGEX.containsMatchIn(normText) &&
            SINGLE_VEHICLE_TRANSIT_SUPPRESS_KEYWORDS.any { normText.contains(it) }
        ) {
            return true
        }
        return LOW_VALUE_PUSH_PHRASES.any { normText.contains(it) }
    }

    private fun isGenuineCitywideCritical(alert: ServiceAlertInfo): Boolean {
        if (alert.gtfsCause == 4) return true // GTFS-RT STRIKE (3 = TECHNICAL_PROBLEM)
        val normText = normalizeTextForFingerprint("${alert.headerText} ${alert.descriptionText}")
        return HARD_STRIKE_OR_NETWORK_KEYWORDS.any { normText.contains(it) }
    }

    internal fun normalizeTextForFingerprint(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw.trim().lowercase(Locale.ITALY), Normalizer.Form.NFD)
        val noAccents = DIACRITICS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(noAccents, " ").trim()
    }

    internal fun computeContentFingerprint(alert: ServiceAlertInfo): String {
        val normHeader = normalizeTextForFingerprint(alert.headerText)
        val normDesc = normalizeTextForFingerprint(alert.descriptionText)
        val payload = if (normDesc.isNotEmpty()) {
            "$normHeader|$normDesc"
        } else {
            val sortedLines = alert.affectedLines
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .sorted()
                .joinToString(",")
            "$normHeader|lines:$sortedLines"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(24)
        for (i in 0 until 12) {
            val v = digest[i].toInt() and 0xFF
            hex.append(Character.forDigit(v ushr 4, 16))
            hex.append(Character.forDigit(v and 0x0F, 16))
        }
        return "c:$hex"
    }

    internal fun computeAlertFingerprints(alert: ServiceAlertInfo): Set<String> {
        val contentFp = computeContentFingerprint(alert)
        val cleanId = alert.id.trim().lowercase(Locale.ROOT)
        return if (cleanId.isNotEmpty()) {
            setOf(contentFp, "id:$cleanId")
        } else {
            setOf(contentFp)
        }
    }

    /**
     * Pure selection function: returns ONLY current/upcoming alerts that affect at least one
     * favorite line (or are genuine citywide strikes), match one of [allowedCategories],
     * exclude single-vehicle/crowding/equipment noise, and have NEVER been seen before.
     */
    fun findNewFavoriteLineAlerts(
        alerts: List<ServiceAlertInfo>,
        favoriteLines: List<String>,
        seenFingerprints: Set<String>,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
        allowedCategories: Set<ServiceAlertCategory> = ServiceAlertCategory.entries.toSet(),
    ): List<MatchedFavoriteAlert> {
        val favOrdered = favoriteLines
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()
        if (favOrdered.isEmpty() || alerts.isEmpty() || allowedCategories.isEmpty()) return emptyList()
        val favSet = favOrdered.toSet()

        val batchSeenContent = HashSet<String>()
        val matched = mutableListOf<MatchedFavoriteAlert>()

        for (alert in alerts) {
            if (!alert.isCurrentOrUpcoming(nowEpochSeconds = nowEpochSeconds, maxHorizonDays = 7)) {
                continue
            }
            val category = alert.classifyCategory()
            if (category !in allowedCategories) continue
            if (isLowValueVehicleOrGenericPushNoise(alert, category)) continue

            val affectedUpper = alert.affectedLines
                .map { it.trim().uppercase(Locale.ROOT) }
                .filter { it.isNotEmpty() && it != "?" }
                .toSet()
            val isNetworkWide = ServiceAlertOrganizer.isNetworkWide(alert)
            val matchingFavs = when {
                isNetworkWide -> {
                    // Network-wide / bulk (>=10 lines) alerts push ONLY if the text explicitly names
                    // a favorite line OR it is a genuine citywide CRITICAL notice (e.g. strike).
                    val textFavs = favOrdered.filter { ServiceAlertOrganizer.matchesLineText(alert, it) }
                    when {
                        textFavs.isNotEmpty() -> textFavs
                        category == ServiceAlertCategory.CRITICAL && isGenuineCitywideCritical(alert) ->
                            listOf(NETWORK_WIDE_MATCH_TOKEN)
                        else -> emptyList()
                    }
                }
                affectedUpper.isNotEmpty() -> favOrdered.filter { it in affectedUpper && it in favSet }
                else -> favOrdered.filter { ServiceAlertOrganizer.matchesLine(alert, it) }
            }
            if (matchingFavs.isEmpty()) continue

            val contentFp = computeContentFingerprint(alert)
            val allFps = computeAlertFingerprints(alert)
            if (allFps.any { it in seenFingerprints }) continue
            if (!batchSeenContent.add(contentFp)) continue

            matched.add(
                MatchedFavoriteAlert(
                    alert = alert,
                    matchedLines = matchingFavs,
                    contentFingerprint = contentFp,
                    allFingerprints = allFps,
                ),
            )
        }
        return matched
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_alerts_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_alerts_desc)
            enableVibration(true)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Marks all currently active alerts for the user's favorite lines as already seen without
     * posting any notifications (used on initial opt-in, when starring a line, or when opening
     * the in-app Alerts sheet).
     */
    fun markAlertsSeen(
        context: Context,
        alerts: List<ServiceAlertInfo>,
        favoriteLines: List<String>? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val prefs = ToBusPreferences.getInstance(context)
        val favSet = favoriteLines
            ?.map { it.trim().uppercase(Locale.ROOT) }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
        val fingerprints = HashSet<String>()
        for (alert in alerts) {
            if (favSet != null) {
                val hitsFav = alert.affectedLines.any { it.trim().uppercase(Locale.ROOT) in favSet } ||
                    favSet.any { ServiceAlertOrganizer.matchesLine(alert, it) } ||
                    (ServiceAlertOrganizer.isNetworkWide(alert) &&
                        alert.classifyCategory() == ServiceAlertCategory.CRITICAL &&
                        isGenuineCitywideCritical(alert))
                if (!hitsFav) continue
            }
            fingerprints.addAll(computeAlertFingerprints(alert))
        }
        if (fingerprints.isNotEmpty()) {
            prefs.markAlertFingerprintsSeen(fingerprints, nowMillis)
        }
        if (alerts.isNotEmpty() && !prefs.isAlertBaselineSeeded()) {
            prefs.setAlertBaselineSeeded(true)
        }
    }

    /**
     * Evaluates freshly fetched GTT alerts against persistent seen fingerprints and posts
     * notifications strictly for brand-new alerts on favorite lines.
     */
    fun processFetchedAlerts(
        context: Context,
        alerts: List<ServiceAlertInfo>,
        postNotifications: Boolean = true,
        nowMillis: Long = System.currentTimeMillis(),
    ): Int {
        val newMatches = synchronized(processLock) {
            val prefs = ToBusPreferences.getInstance(context)
            val settings = prefs.currentSettings()
            if (!settings.notifyFavoriteLineAlerts) return 0
            val favorites = prefs.currentFavoriteLines()
            if (favorites.isEmpty()) return 0

            // First-ever fetch after enabling notifications: establish baseline silently so old active
            // alerts never flood the notification shade.
            if (!prefs.isAlertBaselineSeeded()) {
                if (alerts.isNotEmpty()) {
                    markAlertsSeen(context, alerts, favorites, nowMillis)
                }
                prefs.setAlertBaselineSeeded(true)
                return 0
            }

            // Check notification permission BEFORE persisting seen fingerprints so alerts are not
            // permanently swallowed if the user temporarily revoked notifications in system settings.
            if (postNotifications && !hasNotificationPermission(context)) return 0

            val seenMap = prefs.getSeenAlertFingerprints(nowMillis)
            val matches = findNewFavoriteLineAlerts(
                alerts = alerts,
                favoriteLines = favorites,
                seenFingerprints = seenMap.keys,
                nowEpochSeconds = nowMillis / 1000L,
                allowedCategories = settings.notifyAlertCategories,
            )
            if (matches.isEmpty()) return 0

            // Persist seen fingerprints BEFORE posting so even an abrupt process kill or concurrent
            // poll can never trigger a duplicate notification.
            val toPersist = HashSet<String>(matches.size * 2)
            matches.forEach { toPersist.addAll(it.allFingerprints) }
            prefs.markAlertFingerprintsSeen(toPersist, nowMillis)
            matches
        }

        if (!postNotifications) return 0

        ensureChannel(context)
        return postMatchedNotifications(context, newMatches)
    }

    /**
     * Hidden debug utility: posts a realistic simulated GTT alert notification through the real
     * channel & PendingIntent without modifying production alert fingerprints.
     */
    fun sendDebugTestNotification(
        context: Context,
        lineCode: String,
    ): Pair<Boolean, String> {
        if (!hasNotificationPermission(context)) {
            return false to "Permesso notifiche Android non concesso (attiva prima il toggle o i permessi di sistema)."
        }
        val cleanLine = lineCode.trim().uppercase(Locale.ROOT).ifEmpty { "4" }
        ensureChannel(context)
        val synthetic = ServiceAlertInfo(
            id = "debug_test_${System.currentTimeMillis()}",
            headerText = "Deviazione temporanea di prova",
            descriptionText = "Test notifica ToBus per la linea $cleanLine. Tocca questa notifica per aprire direttamente il pannello avvisi.",
            affectedLines = setOf(cleanLine),
            activePeriods = listOf(
                com.tobus.data.model.servicealerts.AlertTimeRange(
                    startEpochSeconds = (System.currentTimeMillis() / 1000L) - 60L,
                    endEpochSeconds = (System.currentTimeMillis() / 1000L) + 3_600L,
                ),
            ),
        )
        val match = MatchedFavoriteAlert(
            alert = synthetic,
            matchedLines = listOf(cleanLine),
            contentFingerprint = "debug_test_${System.currentTimeMillis()}",
            allFingerprints = emptySet(),
        )
        val posted = postMatchedNotifications(context, listOf(match))
        return if (posted > 0) {
            true to "Notifica di prova inviata per linea $cleanLine. Controlla la tendina e toccala per testare l'apertura."
        } else {
            false to "Invio notifica fallito (verifica notifiche abilitate nelle impostazioni Android)."
        }
    }

    /**
     * Hidden debug utility: runs an isolated 3-step anti-repetition check (Day 1 fresh alert ->
     * Day 2 regenerated GTT ID with punctuation tweak -> Day 3 same ID with edited text) without
     * mutating real user preferences.
     */
    fun runDebugAntiRepeatSelfTest(lineCode: String): String {
        val cleanLine = lineCode.trim().uppercase(Locale.ROOT).ifEmpty { "4" }
        val nowSec = System.currentTimeMillis() / 1000L
        val day1 = ServiceAlertInfo(
            id = "gtt_daily_2026_01",
            headerText = "Deviazione in Corso Regina Margherita",
            descriptionText = "Cantiere stradale: deviazione temporanea fino a fine lavori.",
            affectedLines = setOf(cleanLine),
            activePeriods = listOf(
                com.tobus.data.model.servicealerts.AlertTimeRange(
                    startEpochSeconds = nowSec - 600L,
                    endEpochSeconds = nowSec + 86_400L * 3L,
                ),
            ),
        )
        val seen = HashSet<String>()
        val step1 = findNewFavoriteLineAlerts(listOf(day1), listOf(cleanLine), seen, nowSec)
        step1.forEach { seen.addAll(it.allFingerprints) }

        val day2RegeneratedId = day1.copy(
            id = "gtt_daily_2026_02_new_id",
            headerText = "  Deviazione in corso regina margherita! ",
            descriptionText = "Cantiere stradale — deviazione temporanea fino a fine lavori",
        )
        val step2 = findNewFavoriteLineAlerts(listOf(day2RegeneratedId), listOf(cleanLine), seen, nowSec + 86_400L)

        val day3TextEditSameId = day1.copy(
            descriptionText = "Cantiere stradale prorogato di 24 ore.",
        )
        val step3 = findNewFavoriteLineAlerts(listOf(day3TextEditSameId), listOf(cleanLine), seen, nowSec + 172_800L)

        val ok = step1.size == 1 && step2.isEmpty() && step3.isEmpty()
        val verdict = if (ok) "SUPERATO" else "ANOMALIA"
        return buildString {
            append("Anti-ripetizione $verdict (linea $cleanLine)\n")
            append("• Giorno 1 (nuovo): ${step1.size} notificato\n")
            append("• Giorno 2 (ID rigenerato + punteggiatura): ${step2.size} bloccato\n")
            append("• Giorno 3 (stesso ID + testo ritoccato): ${step3.size} bloccato")
        }
    }

    private fun postMatchedNotifications(
        context: Context,
        matches: List<MatchedFavoriteAlert>,
    ): Int {
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return 0
        }

        return try {
            if (matches.size > MAX_INDIVIDUAL_NOTIFICATIONS) {
                val allLines = matches
                    .flatMap { it.matchedLines }
                    .map { if (it == NETWORK_WIDE_MATCH_TOKEN) tr("Rete GTT", "GTT Network") else it }
                    .distinct()
                val primaryLine = matches
                    .flatMap { it.matchedLines }
                    .firstOrNull { it != NETWORK_WIDE_MATCH_TOKEN }
                    .orEmpty()
                val linesLabel = allLines.take(5).joinToString(", ") { lineDisplayName(it) } + if (allLines.size > 5) "…" else ""
                val title = "${matches.size} ${tr("nuovi avvisi GTT", "new GTT alerts")} · $linesLabel"
                val previewLines = matches.take(4).joinToString("\n") { m ->
                    val isNetwork = m.matchedLines.size == 1 && m.matchedLines.first() == NETWORK_WIDE_MATCH_TOKEN
                    val prefix = if (isNetwork) {
                        tr("Rete GTT", "GTT Network")
                    } else {
                        "${tr("Linea", "Line")} ${m.matchedLines.take(2).joinToString(", ") { lineDisplayName(it) }}"
                    }
                    val header = m.alert.headerText.ifBlank { m.alert.descriptionText }.trim()
                    "• $prefix: $header"
                }
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_tobus_alert)
                    .setContentTitle(title)
                    .setContentText(previewLines.lineSequence().firstOrNull().orEmpty())
                    .setStyle(NotificationCompat.BigTextStyle().bigText(previewLines))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setAutoCancel(true)
                    .setContentIntent(buildOpenAlertsPendingIntent(context, primaryLine, SUMMARY_NOTIFICATION_ID))
                    .build()
                manager.notify(SUMMARY_NOTIFICATION_ID, notification)
                1
            } else {
                var posted = 0
                for (match in matches) {
                    val isNetworkWide = match.matchedLines.size == 1 && match.matchedLines.first() == NETWORK_WIDE_MATCH_TOKEN
                    val linesPrefix = when {
                        isNetworkWide -> tr("Avviso Rete GTT", "GTT Network Alert")
                        match.matchedLines.size == 1 -> tr(
                            "Avviso Linea ${lineDisplayName(match.matchedLines.first())}",
                            "Line ${lineDisplayName(match.matchedLines.first())} Alert",
                        )
                        else -> tr(
                            "Avviso Linee ${match.matchedLines.take(4).joinToString(", ") { lineDisplayName(it) }}",
                            "Lines ${match.matchedLines.take(4).joinToString(", ") { lineDisplayName(it) }} Alert",
                        )
                    }
                    val header = match.alert.headerText.trim()
                    val body = match.alert.descriptionText.trim().ifBlank { header }
                    val contentTitle = if (header.isNotEmpty() && !header.equals(body, ignoreCase = true)) {
                        "$linesPrefix · $header"
                    } else {
                        linesPrefix
                    }
                    val notifId = 42_100 + (match.contentFingerprint.hashCode() and 0x7FFF)
                    val primaryLine = if (isNetworkWide) "" else match.matchedLines.first()
                    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_stat_tobus_alert)
                        .setContentTitle(contentTitle)
                        .setContentText(body)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .setCategory(NotificationCompat.CATEGORY_STATUS)
                        .setAutoCancel(true)
                        .setContentIntent(buildOpenAlertsPendingIntent(context, primaryLine, notifId))
                        .build()
                    manager.notify(notifId, notification)
                    posted++
                }
                posted
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Permesso notifiche mancante: ${e.message}")
            0
        } catch (e: Exception) {
            Log.w(TAG, "Invio notifica avvisi fallito: ${e.message}")
            0
        }
    }

    private fun buildOpenAlertsPendingIntent(
        context: Context,
        lineCode: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ALERTS_LINE, lineCode)
            putExtra(EXTRA_OPEN_ALERTS_DIALOG, true)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * Dual-engine, zero-extra-permission, Doze-resilient periodic background scheduler:
 * 1. Primary: Self-rescheduling [AlarmManager.setAndAllowWhileIdle] (`ELAPSED_REALTIME_WAKEUP`)
 *    every 30 minutes (60 min in Battery Saver) so Pixel / Android 12-16 Doze & App Standby
 *    buckets cannot defer favorite-line and GTT strike notifications for hours until app open.
 * 2. Secondary & Network Recovery: Native [JobScheduler] periodic backup (`JOB_ID`) + one-shot
 *    network-constrained retry (`RETRY_JOB_ID`) that fires the instant connectivity resumes if
 *    an alarm woke while offline.
 * Both engines share a persisted dedup timestamp (`MIN_BACKGROUND_CHECK_GAP_MS`) so they never
 * double-fetch or waste battery, and automatically survive reboots and app updates.
 */
object FavoriteAlertsScheduler {

    private const val TAG = "ToBusAlertScheduler"
    const val JOB_ID = 42_017
    const val RETRY_JOB_ID = 42_018
    private const val ALARM_REQUEST_CODE = 42_019
    const val ACTION_FAVORITE_ALERTS_CHECK = "com.tobus.ACTION_FAVORITE_ALERTS_CHECK"
    internal const val PERIODIC_INTERVAL_MS = 30L * 60L * 1_000L
    internal const val POWER_SAVE_INTERVAL_MS = 60L * 60L * 1_000L
    private const val FLEX_INTERVAL_MS = 10L * 60L * 1_000L
    internal const val MIN_BACKGROUND_CHECK_GAP_MS = 18L * 60L * 1_000L
    private const val ALARM_STALE_GRACE_MS = 5L * 60L * 1_000L

    fun isJobScheduled(context: Context): Boolean {
        val scheduler = context.applicationContext
            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return false
        return scheduler.getPendingJob(JOB_ID) != null
    }

    fun isAlarmScheduled(context: Context): Boolean {
        val appContext = context.applicationContext
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        val existing = PendingIntent.getBroadcast(
            appContext,
            ALARM_REQUEST_CODE,
            buildAlarmIntent(appContext),
            flags,
        ) ?: return false
        val nextAlarmAt = ToBusPreferences.getInstance(appContext).getNextFavoriteAlertAlarmAtMillis()
        val now = System.currentTimeMillis()
        return nextAlarmAt > now - ALARM_STALE_GRACE_MS
    }

    fun syncScheduleFromPrefs(context: Context, forceRearm: Boolean = false) {
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        syncSchedule(
            context = appContext,
            enabled = prefs.currentSettings().notifyFavoriteLineAlerts,
            hasFavoriteLines = prefs.currentFavoriteLines().isNotEmpty(),
            forceRearm = forceRearm,
        )
    }

    fun syncSchedule(
        context: Context,
        enabled: Boolean,
        hasFavoriteLines: Boolean,
        forceRearm: Boolean = false,
    ) {
        val appContext = context.applicationContext
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
        val shouldSchedule = enabled && hasFavoriteLines
        if (!shouldSchedule) {
            scheduler?.cancel(JOB_ID)
            scheduler?.cancel(RETRY_JOB_ID)
            cancelAlarm(appContext)
            return
        }

        // 1. Keep AlarmManager chain armed (survives Pixel Adaptive Battery & Doze)
        ensureAlarmScheduled(appContext, forceRearm = forceRearm)

        // 2. Keep JobScheduler periodic job armed as network-aware backup & self-healer
        if (scheduler != null && scheduler.getPendingJob(JOB_ID) == null) {
            val component = ComponentName(appContext, FavoriteAlertsJobService::class.java)
            val jobInfo = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIODIC_INTERVAL_MS, FLEX_INTERVAL_MS)
                .setPersisted(true)
                .build()
            val result = runCatching { scheduler.schedule(jobInfo) }.getOrDefault(JobScheduler.RESULT_FAILURE)
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Scheduling FavoriteAlertsJobService non riuscito (code=$result)")
            }
        }
    }

    fun ensureAlarmScheduled(context: Context, forceRearm: Boolean = false) {
        val appContext = context.applicationContext
        if (forceRearm || !isAlarmScheduled(appContext)) {
            scheduleNextAlarm(appContext)
        }
    }

    fun scheduleNextAlarm(context: Context, delayMsOverride: Long? = null) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intervalMs = delayMsOverride ?: computeAlarmIntervalMs(appContext)
        val triggerAtElapsed = SystemClock.elapsedRealtime() + intervalMs
        val triggerAtWallMs = System.currentTimeMillis() + intervalMs
        val pi = buildAlarmPendingIntent(appContext)
        alarmManager.cancel(pi)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    pi,
                )
            } else {
                alarmManager.set(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    pi,
                )
            }
            ToBusPreferences.getInstance(appContext).setNextFavoriteAlertAlarmAtMillis(triggerAtWallMs)
        } catch (e: Exception) {
            Log.w(TAG, "Fallback AlarmManager.set per avvisi: ${e.message}")
            runCatching {
                alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pi)
                ToBusPreferences.getInstance(appContext).setNextFavoriteAlertAlarmAtMillis(triggerAtWallMs)
            }
        }
    }

    fun cancelAlarm(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        val existing = PendingIntent.getBroadcast(
            appContext,
            ALARM_REQUEST_CODE,
            buildAlarmIntent(appContext),
            flags,
        )
        if (existing != null) {
            alarmManager?.cancel(existing)
            existing.cancel()
        }
        ToBusPreferences.getInstance(appContext).clearNextFavoriteAlertAlarmAtMillis()
    }

    fun scheduleNetworkRetry(context: Context) {
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        if (!prefs.currentSettings().notifyFavoriteLineAlerts || prefs.currentFavoriteLines().isEmpty()) return
        val scheduler = appContext.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (scheduler.getPendingJob(RETRY_JOB_ID) != null) return
        val component = ComponentName(appContext, FavoriteAlertsJobService::class.java)
        val jobInfo = JobInfo.Builder(RETRY_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(5_000L)
            .setOverrideDeadline(20L * 60L * 1_000L)
            .build()
        runCatching { scheduler.schedule(jobInfo) }
    }

    fun cancelNetworkRetry(context: Context) {
        val scheduler = context.applicationContext
            .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        scheduler.cancel(RETRY_JOB_ID)
    }

    internal fun shouldSkipAsRecentlyChecked(
        lastCheckMillis: Long,
        nowMillis: Long,
        minGapMs: Long = MIN_BACKGROUND_CHECK_GAP_MS,
    ): Boolean {
        if (lastCheckMillis <= 0L) return false
        val elapsed = nowMillis - lastCheckMillis
        return elapsed in 0L until minGapMs
    }

    private fun computeAlarmIntervalMs(context: Context): Long {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return if (pm?.isPowerSaveMode == true) POWER_SAVE_INTERVAL_MS else PERIODIC_INTERVAL_MS
    }

    private fun buildAlarmIntent(context: Context): Intent =
        Intent(context, FavoriteAlertsReceiver::class.java).apply {
            action = ACTION_FAVORITE_ALERTS_CHECK
        }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            buildAlarmIntent(context),
            flags,
        )
    }
}
