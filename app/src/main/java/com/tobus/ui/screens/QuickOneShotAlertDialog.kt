package com.tobus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.data.model.ArrivalScheduleCalculator
import com.tobus.data.model.StopArrival
import com.tobus.data.model.StopArrivalAlertRule
import com.tobus.data.model.TimeWindow
import com.tobus.data.model.TransitStop
import com.tobus.data.model.isTurinTramLine
import com.tobus.data.model.shortTurinPlaceName
import com.tobus.data.model.tr
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.AccentEmerald
import com.tobus.ui.theme.AccentGold
import com.tobus.ui.theme.AccentRed
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Calendar
import kotlin.math.roundToInt

private val QUICK_ALERT_LEAD_OPTIONS = listOf(5, 8, 10, 15)

/**
 * Ultra-fast Liquid Glass modal for creating (or cancelling) a one-shot ("una tantum")
 * Live GPS bus arrival alert directly from a stop arrivals card.
 *
 * Designed for 2-tap activation with transparent catchable-bus preview and automatic self-cleanup.
 */
@Composable
internal fun QuickOneShotAlertDialog(
    stop: TransitStop,
    lineCode: String,
    headsign: String?,
    lineArrivals: List<StopArrival>,
    existingOneShotRule: StopArrivalAlertRule?,
    isLiveActive: Boolean,
    nowMillis: Long,
    preselectedArrivalEpochSeconds: Long? = null,
    preselectedArrivalClockLabel: String? = null,
    onStartOneShot: (startNow: Boolean, startMinuteOfDay: Int?, leadMinutes: Int, explicitStartEpochMillis: Long?) -> Unit,
    onCancelExisting: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent
    val liveEmerald = ToBusThemeTokens.liveEmerald
    val redInk = ToBusThemeTokens.redInk
    val amberInk = ToBusThemeTokens.amberInk
    val stopShort = remember(stop.name) { shortTurinPlaceName(stop.name) }
    val cleanHeadsign = remember(headsign) {
        headsign?.trim()?.takeIf { it.isNotEmpty() }?.let(::shortTurinPlaceName)
    }

    val openedInCreateMode = remember(stop.stopId, lineCode) { existingOneShotRule == null }
    var hasSubmittedCreate by remember(stop.stopId, lineCode) { mutableStateOf(false) }

    if (!openedInCreateMode && existingOneShotRule != null) {
        val isWindowCurrentlyOpen = remember(existingOneShotRule, nowMillis) {
            ArrivalScheduleCalculator.findActiveWindow(existingOneShotRule, nowMillis) != null
        }
        val statusAccent = when {
            isLiveActive -> liveEmerald
            isWindowCurrentlyOpen -> primaryAccent
            else -> secondaryAccent
        }
        val statusLabel = when {
            isLiveActive -> tr("Live GPS attivo", "Live GPS active")
            isWindowCurrentlyOpen -> tr("In ricerca ora", "Searching now")
            else -> tr("Programmato", "Scheduled")
        }

        GlassModalDialog(
            onDismissRequest = onDismiss,
            accentTint = statusAccent,
            maxWidth = 396.dp,
            modifier = Modifier.testTag("quick_alert_existing_dialog"),
        ) {
            val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccentIconBadge(
                    icon = ToBusIcons.NotificationsActive,
                    accent = statusAccent,
                    size = 42.dp,
                    iconSize = 21.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = tr("Avviso rapido", "Quick alert"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusAccent.copy(alpha = 0.20f),
                            border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.60f)),
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = statusAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = tr("Linea $lineCode", "Line $lineCode") + " · $stopShort (#${stop.displayCode})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSubtitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = tr("Chiudi", "Close"),
                    onClick = dismissModal,
                    modifier = Modifier.testTag("quick_alert_existing_close_icon"),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GlassRowFill, RoundedCornerShape(16.dp))
                    .border(1.dp, GlassRowBorder, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val resolvedDir = existingOneShotRule.terminusName
                    ?.takeIf { it.isNotBlank() }
                    ?.let { shortTurinPlaceName(it) }
                    ?: cleanHeadsign
                if (!resolvedDir.isNullOrBlank()) {
                    Text(
                        text = "→ $resolvedDir",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = existingOneShotRule.scheduleSummary(nowMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextBody,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = secondaryAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, secondaryAccent.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            text = "≤ ${existingOneShotRule.leadMinutes} min",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = secondaryAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val isTramLine = isTurinTramLine(lineCode)
            Text(
                text = if (isTramLine) {
                    tr(
                        "Si cancella automaticamente dopo il passaggio del tram oppure se la linea risulta ferma.",
                        "Automatically cleans up after the tram arrives or if the line has no service.",
                    )
                } else {
                    tr(
                        "Si cancella automaticamente dopo il passaggio del bus oppure se la linea risulta ferma.",
                        "Automatically cleans up after the bus arrives or if the line has no service.",
                    )
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val closeInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .glassInteractive(closeInt, onClick = dismissModal)
                        .testTag("quick_alert_close_existing_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = GlassPillFill,
                    border = BorderStroke(1.dp, GlassPillBorder),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tr("Chiudi", "Close"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                        )
                    }
                }

                val cancelInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .glassInteractive(cancelInt) {
                            onCancelExisting(existingOneShotRule.id)
                            dismissModal()
                        }
                        .testTag("quick_alert_cancel_existing_button"),
                    shape = RoundedCornerShape(999.dp),
                    color = redInk.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, redInk.copy(alpha = 0.55f)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tr("Annulla avviso", "Cancel alert"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = redInk,
                        )
                    }
                }
            }
            }
        }
        return
    }

    // Creation mode: default start time is next 15-minute slot at least 10 minutes ahead,
    // or auto-derived from a tapped timetable departure when launched from the schedule modal.
    val initialLeadMinutes = 10
    val initialSuggestedEpoch = remember(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        preselectedArrivalEpochSeconds?.let { targetSec ->
            ArrivalScheduleCalculator.computeSuggestedOneShotStartEpochMillis(
                targetArrivalEpochSeconds = targetSec,
                leadMinutes = initialLeadMinutes,
                nowMillis = nowMillis,
            )
        }
    }
    val defaultScheduledMinute = remember(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        if (initialSuggestedEpoch != null) {
            val cal = Calendar.getInstance().apply { timeInMillis = initialSuggestedEpoch }
            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } else {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis + 10L * 60L * 1000L
            }
            val totalMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val roundedUp = ((totalMin + 14) / 15) * 15
            roundedUp % 1440
        }
    }

    var startNow by rememberSaveable(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        mutableStateOf(initialSuggestedEpoch == null)
    }
    var scheduledMinuteOfDay by rememberSaveable(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        mutableIntStateOf(defaultScheduledMinute)
    }
    var selectedLeadMinutes by rememberSaveable(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        mutableIntStateOf(initialLeadMinutes)
    }
    var hasManualTimeOverride by rememberSaveable(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        mutableStateOf(false)
    }
    var showTimePicker by rememberSaveable(stop.stopId, lineCode) { mutableStateOf(false) }

    val dynamicPreselectedStartEpoch = remember(
        preselectedArrivalEpochSeconds,
        selectedLeadMinutes,
        hasManualTimeOverride,
        nowMillis,
    ) {
        if (preselectedArrivalEpochSeconds != null && !hasManualTimeOverride) {
            ArrivalScheduleCalculator.computeSuggestedOneShotStartEpochMillis(
                targetArrivalEpochSeconds = preselectedArrivalEpochSeconds,
                leadMinutes = selectedLeadMinutes,
                nowMillis = nowMillis,
            )
        } else {
            null
        }
    }

    val effectiveScheduledMinute = remember(dynamicPreselectedStartEpoch, scheduledMinuteOfDay) {
        if (dynamicPreselectedStartEpoch != null) {
            val cal = Calendar.getInstance().apply { timeInMillis = dynamicPreselectedStartEpoch }
            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } else {
            scheduledMinuteOfDay
        }
    }

    val scheduledStartEpoch = remember(dynamicPreselectedStartEpoch, effectiveScheduledMinute, nowMillis) {
        dynamicPreselectedStartEpoch
            ?: ArrivalScheduleCalculator.computeOneShotStartEpochMillis(effectiveScheduledMinute, nowMillis)
    }
    val scheduledTimeStr = remember(effectiveScheduledMinute) {
        TimeWindow.formatMinuteOfDay(effectiveScheduledMinute)
    }
    val isScheduledTomorrow = remember(scheduledStartEpoch, nowMillis) {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetCal = Calendar.getInstance().apply { timeInMillis = scheduledStartEpoch }
        nowCal.get(Calendar.YEAR) != targetCal.get(Calendar.YEAR) ||
            nowCal.get(Calendar.DAY_OF_YEAR) != targetCal.get(Calendar.DAY_OF_YEAR)
    }
    val scheduledDayLabel = if (isScheduledTomorrow) tr("Domani", "Tomorrow") else tr("Oggi", "Today")

    val isTramLine = isTurinTramLine(lineCode)
    // Smart catchable-vehicle preview matching StopArrivalAlertEngine's exact floor logic
    val previewInfo = remember(
        startNow,
        selectedLeadMinutes,
        lineArrivals,
        nowMillis,
        scheduledTimeStr,
        scheduledDayLabel,
        isTramLine,
        preselectedArrivalClockLabel,
        hasManualTimeOverride,
        secondaryAccent,
        liveEmerald,
        amberInk,
    ) {
        if (!startNow) {
            val targetHint = preselectedArrivalClockLabel
                ?.takeIf { it.isNotBlank() && !hasManualTimeOverride }
            Triple(
                secondaryAccent,
                if (targetHint != null) {
                    tr(
                        "Per la corsa teorica delle $targetHint · ricerca GPS live dalle $scheduledTimeStr ($scheduledDayLabel), stop automatico dopo l'arrivo o 45 min.",
                        "For the $targetHint scheduled run · live GPS watch from $scheduledTimeStr ($scheduledDayLabel), auto-stops after arrival or 45 min.",
                    )
                } else {
                    tr(
                        "Controllo dalle $scheduledTimeStr ($scheduledDayLabel) · si spegne dopo l'arrivo o dopo 45 min (15 min se linea ferma).",
                        "Checks from $scheduledTimeStr ($scheduledDayLabel) · auto-stops after arrival or 45 min (15 min if line inactive).",
                    )
                },
                true,
            )
        } else {
            val nowSec = nowMillis / 1000L
            val minCatchableSec = ArrivalScheduleCalculator.computeOneShotMinInitialLockEtaSeconds(selectedLeadMinutes)
            val maxLeadSec = selectedLeadMinutes * 60L + ArrivalScheduleCalculator.LEAD_TIME_GRACE_SECONDS
            val sorted = lineArrivals
                .map { it to (it.arrivalEpochSeconds - nowSec) }
                .filter { it.second >= -15L }
                .sortedBy { it.second }

            val skippedTooClose = sorted.firstOrNull { it.second < minCatchableSec }
            val catchableNow = sorted.firstOrNull { it.first.isRealtime && it.second in minCatchableSec..maxLeadSec }
                ?: sorted.firstOrNull { it.second in minCatchableSec..maxLeadSec }
            val nextAfterLead = sorted.firstOrNull { it.second > maxLeadSec }

            fun formatEtaMins(etaSec: Long): String {
                val mins = (etaSec / 60.0).roundToInt().coerceAtLeast(0)
                return if (mins <= 0) tr("meno di 1 min", "< 1 min") else "$mins min"
            }

            val vehWordIt = if (isTramLine) "tram" else "bus"
            val vehWordEn = if (isTramLine) "tram" else "bus"

            when {
                catchableNow != null && skippedTooClose != null -> Triple(
                    liveEmerald,
                    tr(
                        "Salta il $vehWordIt tra ${formatEtaMins(skippedTooClose.second)} (troppo vicino) · aggancia subito quello tra ${formatEtaMins(catchableNow.second)}.",
                        "Skips $vehWordEn in ${formatEtaMins(skippedTooClose.second)} (too close) · locks onto the one in ${formatEtaMins(catchableNow.second)}.",
                    ),
                    false,
                )
                catchableNow != null -> Triple(
                    liveEmerald,
                    tr(
                        "Aggancia subito il $vehWordIt in arrivo tra ${formatEtaMins(catchableNow.second)}.",
                        "Locks immediately onto the $vehWordEn arriving in ${formatEtaMins(catchableNow.second)}.",
                    ),
                    false,
                )
                skippedTooClose != null && nextAfterLead != null -> Triple(
                    amberInk,
                    tr(
                        "Salta il $vehWordIt tra ${formatEtaMins(skippedTooClose.second)} (troppo vicino) · attende il prossimo (~${formatEtaMins(nextAfterLead.second)}).",
                        "Skips $vehWordEn in ${formatEtaMins(skippedTooClose.second)} (too close) · waits for the next one (~${formatEtaMins(nextAfterLead.second)}).",
                    ),
                    false,
                )
                skippedTooClose != null -> Triple(
                    amberInk,
                    tr(
                        "Salta il $vehWordIt tra ${formatEtaMins(skippedTooClose.second)} (troppo vicino) · attende il prossimo utile entro $selectedLeadMinutes min.",
                        "Skips $vehWordEn in ${formatEtaMins(skippedTooClose.second)} (too close) · waits for the next catchable $vehWordEn within $selectedLeadMinutes min.",
                    ),
                    false,
                )
                nextAfterLead != null -> Triple(
                    secondaryAccent,
                    tr(
                        "Ti avviserà quando il prossimo $vehWordIt (~${formatEtaMins(nextAfterLead.second)}) entra nei $selectedLeadMinutes min.",
                        "Will alert you when the next $vehWordEn (~${formatEtaMins(nextAfterLead.second)}) enters $selectedLeadMinutes min.",
                    ),
                    false,
                )
                else -> Triple(
                    secondaryAccent,
                    tr(
                        "Cerca il primo $vehWordIt GPS utile entro $selectedLeadMinutes min · si spegne da solo se la linea è ferma.",
                        "Watches for the first catchable live GPS $vehWordEn within $selectedLeadMinutes min · auto-stops if line is inactive.",
                    ),
                    false,
                )
            }
        }
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = primaryAccent,
        maxWidth = 396.dp,
        modifier = Modifier.testTag("quick_alert_create_dialog"),
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccentIconBadge(
                icon = ToBusIcons.NotificationsActive,
                accent = primaryAccent,
                size = 42.dp,
                iconSize = 21.dp,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr("Avviso rapido", "Quick alert"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = primaryAccent.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.50f)),
                    ) {
                        Text(
                            text = tr("Una volta", "One-shot"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = primaryAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = tr("Linea $lineCode", "Line $lineCode") + " · $stopShort (#${stop.displayCode})",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSubtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!cleanHeadsign.isNullOrBlank()) {
                    Text(
                        text = "→ $cleanHeadsign",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            GlassCircleIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = tr("Chiudi", "Close"),
                onClick = dismissModal,
                modifier = Modifier.testTag("quick_alert_close_button"),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Section 1: Start mode (Now vs From a specific time)
        Text(
            text = tr("Quando iniziare a cercare", "When to start watching"),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val nowInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassInteractive(nowInt) { startNow = true }
                    .testTag("quick_alert_mode_now"),
                shape = RoundedCornerShape(14.dp),
                color = if (startNow) primaryAccent.copy(alpha = 0.22f) else GlassRowFill,
                border = BorderStroke(
                    width = if (startNow) 1.3.dp else 1.dp,
                    color = if (startNow) primaryAccent.copy(alpha = 0.72f) else GlassRowBorder,
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tr("Adesso", "Now"),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (startNow) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (startNow) TextPrimary else TextSubtitle,
                    )
                }
            }

            val timeInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassInteractive(timeInt) { startNow = false }
                    .testTag("quick_alert_mode_time"),
                shape = RoundedCornerShape(14.dp),
                color = if (!startNow) secondaryAccent.copy(alpha = 0.22f) else GlassRowFill,
                border = BorderStroke(
                    width = if (!startNow) 1.3.dp else 1.dp,
                    color = if (!startNow) secondaryAccent.copy(alpha = 0.72f) else GlassRowBorder,
                ),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = tr("Da un'ora", "From a time"),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (!startNow) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (!startNow) TextPrimary else TextSubtitle,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !startNow,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                val pickInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .glassInteractive(pickInt) { showTimePicker = true }
                        .testTag("quick_alert_pick_time_button"),
                    shape = RoundedCornerShape(16.dp),
                    color = secondaryAccent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, secondaryAccent.copy(alpha = 0.50f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = ToBusIcons.Schedule,
                            contentDescription = null,
                            tint = secondaryAccent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = tr("Inizia alle $scheduledTimeStr", "Start at $scheduledTimeStr"),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = GlassPillFill,
                            border = BorderStroke(1.dp, GlassPillBorder),
                        ) {
                            Text(
                                text = scheduledDayLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = secondaryAccent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = tr("Cambia", "Change"),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = secondaryAccent,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Section 2: Lead minutes selector
        Text(
            text = if (isTramLine) {
                tr("Avvisami quando manca", "Alert me when tram is within")
            } else {
                tr("Avvisami quando manca", "Alert me when bus is within")
            },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextSubtitle,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QUICK_ALERT_LEAD_OPTIONS.forEach { mins ->
                val isSelected = selectedLeadMinutes == mins
                val chipInt = remember(mins) { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .glassInteractive(chipInt) {
                            selectedLeadMinutes = mins
                            if (preselectedArrivalEpochSeconds != null && !hasManualTimeOverride) {
                                val nextSuggested = ArrivalScheduleCalculator.computeSuggestedOneShotStartEpochMillis(
                                    targetArrivalEpochSeconds = preselectedArrivalEpochSeconds,
                                    leadMinutes = mins,
                                    nowMillis = nowMillis,
                                )
                                if (nextSuggested == null) {
                                    startNow = true
                                }
                            }
                        }
                        .testTag("quick_alert_lead_$mins"),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) primaryAccent.copy(alpha = 0.24f) else GlassRowFill,
                    border = BorderStroke(
                        width = if (isSelected) 1.3.dp else 1.dp,
                        color = if (isSelected) primaryAccent.copy(alpha = 0.72f) else GlassRowBorder,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "$mins min",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (isSelected) TextPrimary else TextSubtitle,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Dynamic smart preview strip
        val (previewDotColor, previewText, _) = previewInfo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(previewDotColor.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                .border(1.dp, previewDotColor.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("quick_alert_preview_strip"),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(8.dp)
                    .background(previewDotColor, CircleShape),
            )
            Text(
                text = previewText,
                style = MaterialTheme.typography.bodySmall,
                color = TextBody,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary confirm CTA
        val confirmInt = remember { MutableInteractionSource() }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .glassInteractive(confirmInt) {
                    if (!hasSubmittedCreate) {
                        hasSubmittedCreate = true
                        onStartOneShot(
                            startNow,
                            if (startNow) null else effectiveScheduledMinute,
                            selectedLeadMinutes,
                            if (startNow) null else scheduledStartEpoch,
                        )
                        dismissModal()
                    }
                }
                .testTag("quick_alert_confirm_button"),
            shape = RoundedCornerShape(999.dp),
            color = primaryAccent,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (startNow) {
                        tr("Avvia avviso ora", "Start alert now")
                    } else {
                        tr("Programma per le $scheduledTimeStr", "Schedule for $scheduledTimeStr")
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = onPrimaryAccent,
                )
            }
        }
        }
    }

    if (showTimePicker) {
        GlassTimePickerDialog(
            title = tr("Inizio ricerca", "Start watching at"),
            initialMinuteOfDay = effectiveScheduledMinute,
            onConfirm = { pickedMinute ->
                scheduledMinuteOfDay = pickedMinute
                hasManualTimeOverride = true
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
}
