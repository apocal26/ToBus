package com.tobus.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tobus.MainActivity
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.core.turinClockFormat
import com.tobus.data.model.arrivalalerts.ActiveLiveTrackState
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.data.preferences.ToBusPreferences
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Builds and posts real-time Bus Arrival Live Updates:
 * - On Android 16+ (API 36+, including Android 17): native Promoted Live Update using
 *   [Notification.ProgressStyle] with a moving custom bus tracker icon, bus stop end icon,
 *   colored traveled/remaining route segments, status bar chip (`setShortCriticalText`),
 *   and unpin/dismiss handling.
 * - On Android <= 15: clean ongoing notification with real-time progress bar and identical
 *   deep-link / stop actions.
 */
object StopArrivalLiveNotifier {

    const val CHANNEL_ID = "tobus_arrival_live_updates"
    const val EXTRA_OPEN_ARRIVAL_LINE = "extra_open_arrival_line"
    const val EXTRA_OPEN_ARRIVAL_STOP_ID = "extra_open_arrival_stop_id"
    const val EXTRA_OPEN_ARRIVAL_STOP_CODE = "extra_open_arrival_stop_code"
    const val EXTRA_OPEN_ARRIVAL_STOP_NAME = "extra_open_arrival_stop_name"
    const val EXTRA_OPEN_ARRIVAL_STOP_LAT = "extra_open_arrival_stop_lat"
    const val EXTRA_OPEN_ARRIVAL_STOP_LON = "extra_open_arrival_stop_lon"
    const val EXTRA_OPEN_ARRIVAL_STOP_DIR = "extra_open_arrival_stop_dir"
    const val EXTRA_OPEN_ARRIVAL_VEHICLE_ID = "extra_open_arrival_vehicle_id"

    private const val NOTIFICATION_ID_BASE = 54_000
    private const val COLOR_TRAVELED_GOLD = 0xFFFBBF24.toInt()
    private const val COLOR_REMAINING_TRACK = 0x6694A3B8
    private const val COLOR_ARRIVED_EMERALD = 0xFF10B981.toInt()
    private const val COLOR_STOP_PIN_CYAN = 0xFF38BDF8.toInt()
    private const val ARRIVED_AUTO_TIMEOUT_MS = 90_000L
    private const val ONE_SHOT_ENDED_TIMEOUT_MS = 5L * 60L * 1000L
    private const val ARRIVED_MARKER_TTL_MS = 3L * 60L * 1000L

    data class RecentArrivedEntry(
        val rule: StopArrivalAlertRule,
        val vehicleLabel: String,
        val postedAtMillis: Long,
    )

    private val recentArrivedByRuleId = ConcurrentHashMap<String, RecentArrivedEntry>()
    private val pendingCancelRuleIds = ConcurrentHashMap<String, Long>()

    fun notificationIdForRule(ruleId: String): Int =
        NOTIFICATION_ID_BASE + (ruleId.hashCode() and 0x3FFF)

    fun markRuleCancelled(ruleId: String) {
        if (ruleId.isBlank()) return
        recentArrivedByRuleId.remove(ruleId)
        pendingCancelRuleIds[ruleId] = System.currentTimeMillis()
    }

    fun hasRecentArrivedNotification(ruleId: String, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val entry = recentArrivedByRuleId[ruleId] ?: return false
        return (nowMillis - entry.postedAtMillis) in 0L..ARRIVED_MARKER_TTL_MS
    }

    fun consumeArrivedEntry(ruleId: String, nowMillis: Long = System.currentTimeMillis()): RecentArrivedEntry? {
        val entry = recentArrivedByRuleId.remove(ruleId) ?: return null
        return entry.takeIf { (nowMillis - it.postedAtMillis) in 0L..ARRIVED_MARKER_TTL_MS }
    }

    fun flushPendingCancellations(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val iterator = pendingCancelRuleIds.entries.iterator()
        while (iterator.hasNext()) {
            val (ruleId, addedAt) = iterator.next()
            iterator.remove()
            if (nowMillis - addedAt <= ARRIVED_MARKER_TTL_MS) {
                nm.cancel(notificationIdForRule(ruleId))
            }
        }
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            tr("Arrivi bus Live", "Live bus arrivals"),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = tr(
                "Aggiornamenti in diretta con barra GPS per i bus in avvicinamento alle tue fermate",
                "Real-time GPS progress updates for buses approaching your scheduled stops",
            )
            enableVibration(true)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun supportsNativeLiveUpdates(): Boolean = Build.VERSION.SDK_INT >= 36

    /**
     * On Android 16+ (API 36+), returns whether the system currently allows promoted Live Updates
     * (status bar chip + elevated lock-screen / top-of-shade card). Always returns `true` on older APIs.
     */
    fun canPostPromotedLiveUpdates(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return true
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return runCatching { nm.canPostPromotedNotifications() }.getOrDefault(false)
    }

    fun buildManagePromotedNotificationsIntent(context: Context): Intent {
        val fallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return if (Build.VERSION.SDK_INT >= 36) {
            val promotedIntent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (promotedIntent.resolveActivity(context.packageManager) != null) {
                promotedIntent
            } else {
                fallback
            }
        } else {
            fallback
        }
    }

    fun needsExactAlarmPermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent {
        val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val exactIntent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (exactIntent.resolveActivity(context.packageManager) != null) {
                exactIntent
            } else {
                fallback
            }
        } else {
            fallback
        }
    }

    fun buildTrackingLiveNotification(
        context: Context,
        rule: StopArrivalAlertRule,
        trackState: ActiveLiveTrackState,
        isArrivingNow: Boolean,
        isTrafficPaused: Boolean,
        alertSoundNow: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        isSignalLost: Boolean = false,
    ): Notification {
        ensureChannel(context)

        val stopLabel = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName.trim() }
        val isPreDeparture = trackState.isPreDepartureCapolinea && !isArrivingNow
        val nowSec = nowMillis / 1000L
        val isOverdueAtCapolinea = isPreDeparture &&
            trackState.scheduledArrivalEpochSeconds > 0L &&
            nowSec > trackState.scheduledArrivalEpochSeconds + 15L
        val etaSeconds = trackState.lastEtaSeconds.coerceAtLeast(0L)
        val etaMinutes = ((etaSeconds + 25L) / 60L).toInt().coerceAtLeast(1)
        val progress = if (isArrivingNow) {
            ArrivalScheduleCalculator.PROGRESS_MAX
        } else {
            trackState.maxProgressPermille.coerceIn(35, ArrivalScheduleCalculator.PROGRESS_MAX - 10)
        }

        val shortChipText = when {
            isArrivingNow -> tr("Ora", "Now")
            isOverdueAtCapolinea -> tr("Part.", "Soon")
            isPreDeparture && etaSeconds < 60L -> "~1m"
            etaSeconds < 60L -> "<1m"
            else -> "$etaMinutes min"
        }
        val title = when {
            isArrivingNow -> tr("In arrivo ora · $stopLabel", "Arriving now · $stopLabel")
            isOverdueAtCapolinea -> tr("In partenza · $stopLabel", "Departing soon · $stopLabel")
            isPreDeparture && etaSeconds < 60L -> tr("In partenza · $stopLabel", "Departing soon · $stopLabel")
            etaSeconds < 60L -> tr("< 1 min · $stopLabel", "< 1 min · $stopLabel")
            else -> tr("Tra $etaMinutes min · $stopLabel", "In $etaMinutes min · $stopLabel")
        }
        val subText = if (isPreDeparture) {
            tr("Linea ${lineDisplayName(rule.lineCode)} · Al capolinea", "Line ${lineDisplayName(rule.lineCode)} · At terminus")
        } else if (isSignalLost) {
            // The countdown goes on from the last position: an estimate must never be labelled as live
            tr("Linea ${lineDisplayName(rule.lineCode)} · Stima, GPS assente", "Line ${lineDisplayName(rule.lineCode)} · Estimate, no GPS")
        } else {
            tr("Linea ${lineDisplayName(rule.lineCode)} · Live GPS", "Line ${lineDisplayName(rule.lineCode)} · Live GPS")
        }
        val distanceText = formatDistanceCompact(trackState.lastRemainingMeters)
        val stopsText = when {
            isArrivingNow -> tr("Alla fermata", "At stop")
            trackState.lastIntermediateStops <= 0 -> tr("Prossima fermata", "Next stop")
            trackState.lastIntermediateStops == 1 -> tr("1 fermata", "1 stop")
            else -> tr("${trackState.lastIntermediateStops} fermate", "${trackState.lastIntermediateStops} stops")
        }
        val targetEtaMillis = if (isPreDeparture && trackState.scheduledArrivalEpochSeconds > nowSec) {
            trackState.scheduledArrivalEpochSeconds * 1000L
        } else {
            nowMillis + etaSeconds * 1000L
        }
        val etaClockText = if (!isArrivingNow) {
            turinClockFormat().format(Date(targetEtaMillis)) + " · "
        } else {
            ""
        }
        val trafficSuffix = if (isTrafficPaused && !isArrivingNow) {
            tr(" · Traffico", " · Traffic")
        } else {
            ""
        }
        val hasPhysicalVehicleLabel = trackState.vehicleLabel.isNotBlank() &&
            !trackState.vehicleLabel.startsWith(ArrivalScheduleCalculator.PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX) &&
            trackState.vehicleLabel != ArrivalScheduleCalculator.PRE_DEPARTURE_DISPLAY_LABEL
        val stopNotice = StopNoticeStore.saved(context, rule.stopCode, nowMillis)?.notificationPrefix.orEmpty()
        val contentText = stopNotice + if (isPreDeparture) {
            val busTag = if (hasPhysicalVehicleLabel) " · #${trackState.vehicleLabel}" else ""
            val phaseText = if (isOverdueAtCapolinea) {
                tr("In partenza dal capolinea", "Departing from terminus")
            } else {
                tr("Partenza dal capolinea", "Terminus departure")
            }
            "$etaClockText$phaseText · $distanceText$busTag"
        } else {
            "$etaClockText$distanceText · $stopsText · #${trackState.vehicleLabel}$trafficSuffix"
        }

        val intentVehicleId = trackState.lockedVehicleId.takeUnless {
            it.startsWith(ArrivalScheduleCalculator.PRE_DEPARTURE_SYNTHETIC_VEHICLE_PREFIX)
        }
        val contentIntent = buildOpenStopPendingIntent(context, rule, intentVehicleId)
        val stopActionIntent = buildStopActionPendingIntent(context, rule.id)
        val deleteIntent = buildDismissPendingIntent(context, rule.id)
        val palette = ToBusPreferences.getInstance(context).currentSettings().routeColorPalette

        val isTramLine = isTurinTramLine(rule.lineCode)
        return if (Build.VERSION.SDK_INT >= 36) {
            buildApi36PromotedLiveNotification(
                context = context,
                title = title,
                contentText = contentText,
                subText = subText,
                shortChipText = shortChipText,
                progress = progress,
                isArrivingNow = isArrivingNow,
                isTram = isTramLine,
                alertSoundNow = alertSoundNow,
                primaryColorArgb = palette.primaryArgb,
                secondaryColorArgb = palette.secondaryArgb,
                contentIntent = contentIntent,
                stopActionIntent = stopActionIntent,
                deleteIntent = deleteIntent,
            )
        } else {
            buildLegacyOngoingNotification(
                context = context,
                title = title,
                contentText = contentText,
                subText = subText,
                progress = progress,
                alertSoundNow = alertSoundNow,
                primaryColorArgb = palette.primaryArgb,
                contentIntent = contentIntent,
                stopActionIntent = stopActionIntent,
                deleteIntent = deleteIntent,
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun postTrackingLiveUpdate(
        context: Context,
        rule: StopArrivalAlertRule,
        trackState: ActiveLiveTrackState,
        isArrivingNow: Boolean,
        isTrafficPaused: Boolean,
        alertSoundNow: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        isSignalLost: Boolean = false,
    ) {
        recentArrivedByRuleId.remove(rule.id)
        pendingCancelRuleIds.remove(rule.id)
        if (!hasNotificationPermission(context)) return
        val notification = buildTrackingLiveNotification(
            context = context,
            rule = rule,
            trackState = trackState,
            isArrivingNow = isArrivingNow,
            isTrafficPaused = isTrafficPaused,
            alertSoundNow = alertSoundNow,
            nowMillis = nowMillis,
            isSignalLost = isSignalLost,
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(notificationIdForRule(rule.id), notification)
    }

    /**
     * Posts the final non-ongoing "Arriving / Arrived at stop" notification and lets it auto-clear
     * after 90 seconds so the daily window ends cleanly without lingering.
     */
    @SuppressLint("MissingPermission")
    fun postArrivedNotification(
        context: Context,
        rule: StopArrivalAlertRule,
        vehicleLabel: String,
        recordRecentMarker: Boolean = true,
    ) {
        pendingCancelRuleIds.remove(rule.id)
        if (recordRecentMarker) {
            recentArrivedByRuleId[rule.id] = RecentArrivedEntry(
                rule = rule,
                vehicleLabel = vehicleLabel,
                postedAtMillis = System.currentTimeMillis(),
            )
        }
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)

        val isTramLine = isTurinTramLine(rule.lineCode)
        val stopLabel = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName.trim() }
        val title = tr("Linea ${lineDisplayName(rule.lineCode)} in arrivo · $stopLabel", "Line ${lineDisplayName(rule.lineCode)} arriving · $stopLabel")
        val stopNotice = StopNoticeStore.saved(context, rule.stopCode, System.currentTimeMillis())?.notificationPrefix.orEmpty()
        val contentText = stopNotice + when {
            rule.isOneShot -> if (isTramLine) {
                tr(
                    "Tram #$vehicleLabel in arrivo · Avviso rapido concluso",
                    "Tram #$vehicleLabel arriving · Quick alert completed",
                )
            } else {
                tr(
                    "Mezzo #$vehicleLabel in arrivo · Avviso rapido concluso",
                    "Bus #$vehicleLabel arriving · Quick alert completed",
                )
            }
            rule.notifyAllBusesInWindow -> if (isTramLine) {
                tr(
                    "Tram #$vehicleLabel in arrivo · Prossimi tram nella fascia monitorati",
                    "Tram #$vehicleLabel arriving · Next trams in window monitored",
                )
            } else {
                tr(
                    "Mezzo #$vehicleLabel in arrivo · Prossimi bus nella fascia monitorati",
                    "Bus #$vehicleLabel arriving · Next buses in window monitored",
                )
            }
            else -> if (isTramLine) {
                tr(
                    "Tram #$vehicleLabel in arrivo · Nessun altro avviso oggi",
                    "Tram #$vehicleLabel arriving · No more alerts today",
                )
            } else {
                tr(
                    "Mezzo #$vehicleLabel in arrivo · Nessun altro avviso oggi",
                    "Bus #$vehicleLabel arriving · No more alerts today",
                )
            }
        }
        val subText = tr("Linea ${lineDisplayName(rule.lineCode)} · Live GPS", "Line ${lineDisplayName(rule.lineCode)} · Live GPS")
        val contentIntent = buildOpenStopPendingIntent(context, rule, vehicleLabel)

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            buildApi36ArrivedNotification(
                context = context,
                title = title,
                contentText = contentText,
                subText = subText,
                isTram = isTramLine,
                contentIntent = contentIntent,
            )
        } else {
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tobus_alert)
                .setContentTitle(title)
                .setContentText(contentText)
                .setSubText(subText)
                .setColor(COLOR_ARRIVED_EMERALD)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setOngoing(false)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(ARRIVED_AUTO_TIMEOUT_MS)
                .setContentIntent(contentIntent)
                .build()
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(notificationIdForRule(rule.id), notification)
    }

    /**
     * Posts a quiet, auto-clearing informational notice when a one-shot quick alert stops itself
     * automatically (empty line battery guard or 45-minute search timeout) so the user isn't left
     * wondering why no bus arrived.
     */
    @SuppressLint("MissingPermission")
    fun postOneShotAutoEndedNotification(
        context: Context,
        rule: StopArrivalAlertRule,
        reasonEmptyLine: Boolean,
        lineWithoutLivePositions: Boolean = false,
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannel(context)
        val isTramLine = isTurinTramLine(rule.lineCode)
        val stopLabel = shortTurinPlaceName(rule.stopName).ifBlank { rule.stopName.trim() }
        val title = if (lineWithoutLivePositions) {
            tr("Posizione non disponibile · Linea ${lineDisplayName(rule.lineCode)}", "No live position · Line ${lineDisplayName(rule.lineCode)}")
        } else if (reasonEmptyLine) {
            if (isTramLine) {
                tr("Nessun tram attivo · Linea ${lineDisplayName(rule.lineCode)}", "No active trams · Line ${lineDisplayName(rule.lineCode)}")
            } else {
                tr("Nessun bus attivo · Linea ${lineDisplayName(rule.lineCode)}", "No active buses · Line ${lineDisplayName(rule.lineCode)}")
            }
        } else {
            tr("Avviso rapido concluso · Linea ${lineDisplayName(rule.lineCode)}", "Quick alert ended · Line ${lineDisplayName(rule.lineCode)}")
        }
        // "No buses in service" would be false here: they may well be running, GTT just does not publish them.
        val contentText = if (lineWithoutLivePositions) {
            tr(
                "La linea non trasmette la posizione dei mezzi: controlla gli orari a $stopLabel · avviso rimosso",
                "This line does not share vehicle positions: check the timetable at $stopLabel · alert removed",
            )
        } else if (reasonEmptyLine) {
            if (isTramLine) {
                tr(
                    "Linea senza tram in servizio a $stopLabel · controllo fermato per risparmiare batteria",
                    "No trams in service at $stopLabel · stopped automatically to save battery",
                )
            } else {
                tr(
                    "Linea senza mezzi in servizio a $stopLabel · controllo fermato per risparmiare batteria",
                    "No buses in service at $stopLabel · stopped automatically to save battery",
                )
            }
        } else {
            if (isTramLine) {
                tr(
                    "Nessun tram utile rilevato a $stopLabel entro 45 min · avviso rimosso",
                    "No catchable tram detected at $stopLabel within 45 min · alert removed",
                )
            } else {
                tr(
                    "Nessun bus utile rilevato a $stopLabel entro 45 min · avviso rimosso",
                    "No catchable bus detected at $stopLabel within 45 min · alert removed",
                )
            }
        }
        val contentIntent = buildOpenStopPendingIntent(context, rule, vehicleId = null)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tobus_alert)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(tr("Avviso rapido · Una volta", "Quick alert · One-shot"))
            .setColor(COLOR_STOP_PIN_CYAN)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(ONE_SHOT_ENDED_TIMEOUT_MS)
            .setContentIntent(contentIntent)
            .build()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(notificationIdForRule(rule.id), notification)
    }

    fun cancelNotification(context: Context, ruleId: String) {
        markRuleCancelled(ruleId)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(notificationIdForRule(ruleId))
    }

    @RequiresApi(36)
    private fun buildApi36PromotedLiveNotification(
        context: Context,
        title: String,
        contentText: String,
        subText: String,
        shortChipText: String,
        progress: Int,
        isArrivingNow: Boolean,
        isTram: Boolean,
        alertSoundNow: Boolean,
        primaryColorArgb: Int,
        secondaryColorArgb: Int,
        contentIntent: PendingIntent,
        stopActionIntent: PendingIntent,
        deleteIntent: PendingIntent,
    ): Notification {
        val clampedProgress = progress.coerceIn(1, ArrivalScheduleCalculator.PROGRESS_MAX)
        val remainingSegment = (ArrivalScheduleCalculator.PROGRESS_MAX - clampedProgress).coerceAtLeast(0)
        val traveledColor = if (isArrivingNow) COLOR_ARRIVED_EMERALD else primaryColorArgb
        val trackerDrawableRes = if (isTram) R.drawable.ic_live_tram_tracker else R.drawable.ic_live_bus_tracker

        val segments = buildList {
            add(Notification.ProgressStyle.Segment(clampedProgress).setColor(traveledColor))
            if (remainingSegment > 0) {
                add(Notification.ProgressStyle.Segment(remainingSegment).setColor(COLOR_REMAINING_TRACK))
            }
        }

        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(false)
            .setProgress(clampedProgress)
            .setProgressTrackerIcon(Icon.createWithResource(context, trackerDrawableRes))
            .setProgressEndIcon(Icon.createWithResource(context, R.drawable.ic_live_stop_end))
            .setProgressSegments(segments)
            .setProgressPoints(
                listOf(
                    Notification.ProgressStyle.Point(ArrivalScheduleCalculator.PROGRESS_MAX)
                        .setColor(secondaryColorArgb),
                ),
            )

        val stopAction = Notification.Action.Builder(
            null,
            tr("Ferma", "Stop"),
            stopActionIntent,
        ).build()

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tobus_alert)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(subText)
            .setColor(traveledColor)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(!alertSoundNow)
            .setShowWhen(false)
            .setShortCriticalText(shortChipText)
            .setStyle(progressStyle)
            .setContentIntent(contentIntent)
            .setDeleteIntent(deleteIntent)
            .addAction(stopAction)

        if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
            builder.setRequestPromotedOngoing(true)
        } else {
            builder.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        }

        return builder.build()
    }

    @RequiresApi(36)
    private fun buildApi36ArrivedNotification(
        context: Context,
        title: String,
        contentText: String,
        subText: String,
        isTram: Boolean,
        contentIntent: PendingIntent,
    ): Notification {
        val trackerDrawableRes = if (isTram) R.drawable.ic_live_tram_tracker else R.drawable.ic_live_bus_tracker
        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(false)
            .setProgress(ArrivalScheduleCalculator.PROGRESS_MAX)
            .setProgressTrackerIcon(Icon.createWithResource(context, trackerDrawableRes))
            .setProgressEndIcon(Icon.createWithResource(context, R.drawable.ic_live_stop_end))
            .setProgressSegments(
                listOf(
                    Notification.ProgressStyle.Segment(ArrivalScheduleCalculator.PROGRESS_MAX)
                        .setColor(COLOR_ARRIVED_EMERALD),
                ),
            )

        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tobus_alert)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(subText)
            .setColor(COLOR_ARRIVED_EMERALD)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(ARRIVED_AUTO_TIMEOUT_MS)
            .setStyle(progressStyle)
            .setContentIntent(contentIntent)
            .build()
    }

    private fun buildLegacyOngoingNotification(
        context: Context,
        title: String,
        contentText: String,
        subText: String,
        progress: Int,
        alertSoundNow: Boolean,
        primaryColorArgb: Int,
        contentIntent: PendingIntent,
        stopActionIntent: PendingIntent,
        deleteIntent: PendingIntent,
    ): Notification {
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tobus_alert)
            .setContentTitle(title)
            .setContentText(contentText)
            .setSubText(subText)
            .setColor(primaryColorArgb)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(!alertSoundNow)
            .setProgress(ArrivalScheduleCalculator.PROGRESS_MAX, progress, false)
            .setContentIntent(contentIntent)
            .setDeleteIntent(deleteIntent)
            .addAction(0, tr("Ferma", "Stop"), stopActionIntent)
            .build()
    }

    private fun buildOpenStopPendingIntent(
        context: Context,
        rule: StopArrivalAlertRule,
        vehicleId: String?,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_ARRIVAL_LINE, rule.lineCode)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_ID, rule.stopId)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_CODE, rule.stopCode)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_NAME, rule.stopName)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_LAT, rule.lat)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_LON, rule.lon)
            putExtra(EXTRA_OPEN_ARRIVAL_STOP_DIR, rule.directionId)
            if (!vehicleId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_ARRIVAL_VEHICLE_ID, vehicleId)
            }
        }
        val reqCode = 61_000 + (rule.id.hashCode() and 0x1FFF)
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStopActionPendingIntent(context: Context, ruleId: String): PendingIntent {
        val intent = Intent(context, StopArrivalAlertReceiver::class.java).apply {
            action = StopArrivalAlertReceiver.ACTION_STOP_LIVE_ALERT
            putExtra(StopArrivalAlertReceiver.EXTRA_RULE_ID, ruleId)
        }
        val reqCode = 63_000 + (ruleId.hashCode() and 0x1FFF)
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildDismissPendingIntent(context: Context, ruleId: String): PendingIntent {
        val intent = Intent(context, StopArrivalAlertReceiver::class.java).apply {
            action = StopArrivalAlertReceiver.ACTION_DISMISS_LIVE_ALERT
            putExtra(StopArrivalAlertReceiver.EXTRA_RULE_ID, ruleId)
        }
        val reqCode = 65_000 + (ruleId.hashCode() and 0x1FFF)
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun formatDistanceCompact(meters: Double): String {
        val clamped = meters.coerceAtLeast(0.0)
        return if (clamped >= 1000.0) {
            val km = (clamped / 100.0).roundToInt() / 10.0
            String.format(java.util.Locale.ITALY, "%.1f km", km)
        } else {
            val rounded = ((clamped / 25.0).roundToInt() * 25).coerceAtLeast(25)
            "$rounded m"
        }
    }
}
