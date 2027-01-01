package com.tobus.ui.arrivalalerts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.core.turinCalendar
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.core.isTurinTramLine
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.AccentIconBadge
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.stopcard.StopArrivalHapticGuard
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
 * Ultra-fast modal for creating (or cancelling) a one-shot ("una tantum")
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
    onCheckLineWithoutLivePositions: suspend (String) -> Boolean = { false },
    onStartOneShot: (startNow: Boolean, startMinuteOfDay: Int?, leadMinutes: Int, explicitStartEpochMillis: Long?) -> Unit,
    onCancelExisting: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isExpressive = ToBusThemeTokens.isExpressive
    val isDarkSurface = ToBusThemeTokens.isDarkSurface
    val isReducedMotion = LocalToBusReducedMotion.current
    val cs = MaterialTheme.colorScheme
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
        val isRuleExpired = remember(existingOneShotRule, nowMillis) {
            ArrivalScheduleCalculator.isOneShotRuleExpired(existingOneShotRule, nowMillis)
        }
        val isWindowCurrentlyOpen = remember(existingOneShotRule, nowMillis, isRuleExpired) {
            !isRuleExpired && ArrivalScheduleCalculator.findActiveWindow(existingOneShotRule, nowMillis) != null
        }
        val statusAccent = when {
            isRuleExpired -> amberInk
            isLiveActive -> liveEmerald
            isWindowCurrentlyOpen -> primaryAccent
            else -> secondaryAccent
        }
        val statusLabel = when {
            isRuleExpired -> tr("Scaduto", "Expired")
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
                            val statusRimBrush = remember(statusAccent) {
                                liquidGlassTintedRimBrush(statusAccent, topWhiteAlpha = 0.56f, midAccentAlpha = 0.36f, bottomAccentAlpha = 0.48f)
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isExpressive) {
                                    when {
                                        isRuleExpired -> amberInk.copy(alpha = if (isDarkSurface) 0.22f else 0.14f)
                                        isLiveActive -> liveEmerald.copy(alpha = if (isDarkSurface) 0.24f else 0.16f)
                                        isWindowCurrentlyOpen -> cs.primaryContainer
                                        else -> cs.secondaryContainer
                                    }
                                } else {
                                    statusAccent.copy(alpha = 0.20f)
                                },
                                border = if (isExpressive) null else BorderStroke(1.dp, statusRimBrush),
                            ) {
                                Box(
                                    modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                                ) {
                                    Text(
                                        text = statusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isExpressive) {
                                            when {
                                                isRuleExpired -> amberInk
                                                isLiveActive -> liveEmerald
                                                isWindowCurrentlyOpen -> cs.onPrimaryContainer
                                                else -> cs.onSecondaryContainer
                                            }
                                        } else {
                                            statusAccent
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = tr("Linea ${lineDisplayName(lineCode)}", "Line ${lineDisplayName(lineCode)}") + " · $stopShort (#${stop.displayCode})",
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
                        .then(
                            if (isExpressive) {
                                Modifier.background(
                                    color = cs.surfaceContainerLow,
                                    shape = RoundedCornerShape(20.dp),
                                )
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(16.dp))
                                    .border(1.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(16.dp))
                            },
                        )
                        .padding(if (isExpressive) 14.dp else 12.dp),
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
                        val leadPillRim = remember(secondaryAccent) {
                            liquidGlassTintedRimBrush(secondaryAccent, topWhiteAlpha = 0.48f, midAccentAlpha = 0.30f, bottomAccentAlpha = 0.42f)
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isExpressive) cs.secondaryContainer else secondaryAccent.copy(alpha = 0.16f),
                            border = if (isExpressive) null else BorderStroke(1.dp, leadPillRim),
                        ) {
                            Box(
                                modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                            ) {
                                Text(
                                    text = "≤ ${existingOneShotRule.leadMinutes} min",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isExpressive) cs.onSecondaryContainer else secondaryAccent,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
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
                    val cancelRimBrush = remember(redInk) {
                        liquidGlassTintedRimBrush(redInk, topWhiteAlpha = 0.52f, midAccentAlpha = 0.34f, bottomAccentAlpha = 0.46f)
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .glassInteractive(closeInt, hapticKind = null, onClick = dismissModal)
                            .testTag("quick_alert_close_existing_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpressive) cs.secondaryContainer else GlassPillFill,
                        border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
                    ) {
                        Box(
                            modifier = Modifier
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                            .liquidGlassSpecularPress(closeInt)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Chiudi", "Close"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExpressive) cs.onSecondaryContainer else TextPrimary,
                            )
                        }
                    }

                    val cancelInt = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .glassInteractive(cancelInt, hapticKind = LightHapticKind.TOGGLE_OFF) {
                                onCancelExisting(existingOneShotRule.id)
                                dismissModal()
                            }
                            .testTag("quick_alert_cancel_existing_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpressive) cs.errorContainer else redInk.copy(alpha = 0.16f),
                        border = if (isExpressive) null else BorderStroke(1.dp, cancelRimBrush),
                    ) {
                        Box(
                            modifier = Modifier
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                            .liquidGlassSpecularPress(cancelInt, tint = redInk)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = tr("Annulla avviso", "Cancel alert"),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExpressive) cs.onErrorContainer else ToBusThemeTokens.redTextInk,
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
            val cal = turinCalendar(initialSuggestedEpoch)
            cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        } else {
            val cal = turinCalendar(nowMillis + 10L * 60L * 1000L)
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

    // The suggested start went by with the sheet open: search at once. Left on "at a time", the same minute could only
    // mean tomorrow, and the alert stayed silent for the run the user had chosen.
    val hasSuggestedStart = dynamicPreselectedStartEpoch != null
    var hadSuggestedStart by rememberSaveable(stop.stopId, lineCode, preselectedArrivalEpochSeconds) {
        mutableStateOf(hasSuggestedStart)
    }
    LaunchedEffect(hasSuggestedStart, hasManualTimeOverride) {
        if (hadSuggestedStart && !hasSuggestedStart && !hasManualTimeOverride) startNow = true
        hadSuggestedStart = hasSuggestedStart
    }

    val effectiveScheduledMinute = remember(dynamicPreselectedStartEpoch, scheduledMinuteOfDay) {
        if (dynamicPreselectedStartEpoch != null) {
            val cal = turinCalendar(dynamicPreselectedStartEpoch)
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
    val scheduledDayLabel = remember(scheduledStartEpoch, nowMillis) {
        ArrivalScheduleCalculator.turinDayName(scheduledStartEpoch, nowMillis)
    }

    val isTramLine = isTurinTramLine(lineCode)
    // Smart catchable-vehicle preview matching StopArrivalAlertEngine's exact floor logic
    // On these lines the engine finds no vehicle to follow, so "we'll alert you in N min" would be a false promise.
    var isLineWithoutLivePositions by remember(lineCode) { mutableStateOf(false) }
    LaunchedEffect(lineCode) { isLineWithoutLivePositions = onCheckLineWithoutLivePositions(lineCode) }
    val previewInfo = remember(
        isLineWithoutLivePositions,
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
        if (isLineWithoutLivePositions) {
            Triple(
                amberInk,
                tr(
                    "La linea ${lineDisplayName(lineCode)} non trasmette la posizione dei mezzi: l'avviso potrebbe non arrivare. Controlla gli orari della fermata.",
                    "Line ${lineDisplayName(lineCode)} does not share vehicle positions: the alert may never arrive. Check the stop timetable instead.",
                ),
                false,
            )
        } else if (!startNow) {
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
                        val oneShotRimBrush = remember(primaryAccent) {
                            liquidGlassTintedRimBrush(primaryAccent, topWhiteAlpha = 0.50f, midAccentAlpha = 0.34f, bottomAccentAlpha = 0.44f)
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isExpressive) cs.primaryContainer else primaryAccent.copy(alpha = 0.18f),
                            border = if (isExpressive) null else BorderStroke(1.dp, oneShotRimBrush),
                        ) {
                            Box(
                                modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                            ) {
                                Text(
                                    text = tr("Una volta", "One-shot"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isExpressive) cs.onPrimaryContainer else primaryAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = tr("Linea ${lineDisplayName(lineCode)}", "Line ${lineDisplayName(lineCode)}") + " · $stopShort (#${stop.displayCode})",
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

            val primaryRimBrush = remember(primaryAccent) {
                liquidGlassTintedRimBrush(primaryAccent, topWhiteAlpha = 0.60f, midAccentAlpha = 0.38f, bottomAccentAlpha = 0.50f)
            }
            val secondaryRimBrush = remember(secondaryAccent) {
                liquidGlassTintedRimBrush(secondaryAccent, topWhiteAlpha = 0.58f, midAccentAlpha = 0.36f, bottomAccentAlpha = 0.48f)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val nowInt = remember { MutableInteractionSource() }
                val nowCorner by animateDpAsState(
                    targetValue = if (isExpressive) (if (startNow) 22.dp else 14.dp) else 14.dp,
                    animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                    label = "qa_now_corner",
                )
                val nowBg by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (startNow) cs.primaryContainer else cs.surfaceContainerLow
                    } else {
                        if (startNow) primaryAccent.copy(alpha = 0.22f) else GlassRowFill
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> LiquidGlassMotion.silkyEffects(200)
                    },
                    label = "qa_now_bg",
                )
                val nowTextColor by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (startNow) cs.onPrimaryContainer else cs.onSurfaceVariant
                    } else {
                        if (startNow) TextPrimary else TextSubtitle
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> liquidGlassEffectsSpec(190)
                    },
                    label = "qa_now_text",
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .glassInteractive(nowInt, hapticKind = LightHapticKind.TOGGLE_ON) { startNow = true }
                        .testTag("quick_alert_mode_now"),
                    shape = RoundedCornerShape(nowCorner),
                    color = nowBg,
                    border = if (isExpressive) {
                        null
                    } else {
                        BorderStroke(
                            width = if (startNow) 1.2.dp else 0.95.dp,
                            brush = if (startNow) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                        )
                    },
                ) {
                    Box(
                        modifier = Modifier.then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .then(if (startNow) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                    .liquidGlassSpecularPress(nowInt, tint = primaryAccent)
                            },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr("Adesso", "Now"),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (startNow) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = nowTextColor,
                        )
                    }
                }

                val timeInt = remember { MutableInteractionSource() }
                val timeCorner by animateDpAsState(
                    targetValue = if (isExpressive) (if (!startNow) 22.dp else 14.dp) else 14.dp,
                    animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                    label = "qa_time_corner",
                )
                val timeBg by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (!startNow) cs.secondaryContainer else cs.surfaceContainerLow
                    } else {
                        if (!startNow) secondaryAccent.copy(alpha = 0.22f) else GlassRowFill
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> LiquidGlassMotion.silkyEffects(200)
                    },
                    label = "qa_time_bg",
                )
                val timeTextColor by animateColorAsState(
                    targetValue = if (isExpressive) {
                        if (!startNow) cs.onSecondaryContainer else cs.onSurfaceVariant
                    } else {
                        if (!startNow) TextPrimary else TextSubtitle
                    },
                    animationSpec = when {
                        isReducedMotion -> snap()
                        isExpressive -> expressiveDefaultEffects()
                        else -> liquidGlassEffectsSpec(190)
                    },
                    label = "qa_time_text",
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .glassInteractive(timeInt, hapticKind = LightHapticKind.TOGGLE_ON) { startNow = false }
                        .testTag("quick_alert_mode_time"),
                    shape = RoundedCornerShape(timeCorner),
                    color = timeBg,
                    border = if (isExpressive) {
                        null
                    } else {
                        BorderStroke(
                            width = if (!startNow) 1.2.dp else 0.95.dp,
                            brush = if (!startNow) secondaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                        )
                    },
                ) {
                    Box(
                        modifier = Modifier.then(
                            if (isExpressive) {
                                Modifier
                            } else {
                                Modifier
                                    .then(if (!startNow) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                    .liquidGlassSpecularPress(timeInt, tint = secondaryAccent)
                            },
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr("Da un'ora", "From a time"),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (!startNow) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = timeTextColor,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = !startNow,
                enter = when {
                    isReducedMotion -> EnterTransition.None
                    isExpressive -> fadeIn() + expandVertically()
                    else -> fadeIn(liquidGlassEffectsSpec(180)) + expandVertically(
                        animationSpec = LiquidGlassMotion.silkySpatial(),
                    )
                },
                exit = when {
                    isReducedMotion -> ExitTransition.None
                    isExpressive -> fadeOut() + shrinkVertically()
                    else -> fadeOut(liquidGlassEffectsSpec(140)) + shrinkVertically(
                        animationSpec = LiquidGlassMotion.silkySpatial(),
                    )
                },
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    val pickInt = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .glassInteractive(pickInt, hapticKind = LightHapticKind.SHEET_OPEN) { showTimePicker = true }
                            .testTag("quick_alert_pick_time_button"),
                        shape = RoundedCornerShape(if (isExpressive) 20.dp else 16.dp),
                        color = if (isExpressive) cs.secondaryContainer else secondaryAccent.copy(alpha = 0.14f),
                        border = if (isExpressive) null else BorderStroke(1.dp, secondaryRimBrush),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isExpressive) {
                                        Modifier
                                    } else {
                                        Modifier
                                            .background(LiquidGlassBrushes.CardTopSheenBrush)
                                            .liquidGlassSpecularPress(pickInt, tint = secondaryAccent)
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = ToBusIcons.Schedule,
                                contentDescription = null,
                                tint = if (isExpressive) cs.onSecondaryContainer else secondaryAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr("Inizia alle $scheduledTimeStr", "Start at $scheduledTimeStr"),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isExpressive) cs.onSecondaryContainer else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isExpressive) cs.surfaceContainerLowest else GlassPillFill,
                                    border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
                                ) {
                                    Text(
                                        text = scheduledDayLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isExpressive) cs.onSurface else secondaryAccent,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = tr("Cambia", "Change"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isExpressive) cs.onSecondaryContainer else secondaryAccent,
                                maxLines = 1,
                                softWrap = false,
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
                    val chipCorner by animateDpAsState(
                        targetValue = if (isExpressive) (if (isSelected) 22.dp else 14.dp) else 14.dp,
                        animationSpec = if (isReducedMotion) snap() else expressiveFastSpatial(),
                        label = "qa_lead_corner_$mins",
                    )
                    val chipBg by animateColorAsState(
                        targetValue = if (isExpressive) {
                            if (isSelected) cs.primaryContainer else cs.surfaceContainerLow
                        } else {
                            if (isSelected) primaryAccent.copy(alpha = 0.24f) else GlassRowFill
                        },
                        animationSpec = when {
                            isReducedMotion -> snap()
                            isExpressive -> expressiveDefaultEffects()
                            else -> LiquidGlassMotion.silkyEffects(200)
                        },
                        label = "qa_lead_bg_$mins",
                    )
                    val chipTextColor by animateColorAsState(
                        targetValue = if (isExpressive) {
                            if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant
                        } else {
                            if (isSelected) TextPrimary else TextSubtitle
                        },
                        animationSpec = when {
                            isReducedMotion -> snap()
                            isExpressive -> expressiveDefaultEffects()
                            else -> liquidGlassEffectsSpec(190)
                        },
                        label = "qa_lead_text_$mins",
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .glassInteractive(chipInt, hapticKind = LightHapticKind.SWITCH_STOP) {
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
                            .selectedForAccessibility(isSelected)
                            .testTag("quick_alert_lead_$mins"),
                        shape = RoundedCornerShape(chipCorner),
                        color = chipBg,
                        border = if (isExpressive) {
                            null
                        } else {
                            BorderStroke(
                                width = if (isSelected) 1.2.dp else 0.95.dp,
                                brush = if (isSelected) primaryRimBrush else LiquidGlassBrushes.SubtleRowRimBrush,
                            )
                        },
                    ) {
                        Box(
                            modifier = Modifier.then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .then(if (isSelected) Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush) else Modifier)
                                        .liquidGlassSpecularPress(chipInt, tint = primaryAccent)
                                },
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$mins min",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = chipTextColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dynamic smart preview strip
            val (previewDotColor, previewText, _) = previewInfo
            val previewBg = if (isExpressive) {
                previewDotColor.copy(alpha = if (isDarkSurface) 0.16f else 0.11f)
            } else {
                previewDotColor.copy(alpha = 0.12f)
            }
            val previewRimBrush = remember(previewDotColor) {
                liquidGlassTintedRimBrush(previewDotColor, topWhiteAlpha = 0.44f, midAccentAlpha = 0.28f, bottomAccentAlpha = 0.38f)
            }
            val previewShape = RoundedCornerShape(if (isExpressive) 18.dp else 14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(previewShape)
                    .background(previewBg, previewShape)
                    .then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.CardTopSheenBrush)
                                .border(1.dp, previewRimBrush, previewShape)
                        },
                    )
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

            Spacer(modifier = Modifier.height(8.dp))
            ExactAlarmHint()
            Spacer(modifier = Modifier.height(8.dp))

            // Primary confirm CTA
            val confirmInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(confirmInt, hapticKind = LightHapticKind.SUCCESS) {
                        if (!hasSubmittedCreate) {
                            hasSubmittedCreate = true
                            StopArrivalHapticGuard.markConfirmHaptic()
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
                border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.HighContrastCircleRimBrush),
            ) {
                Box(
                    modifier = Modifier.then(
                        if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(confirmInt, tint = Color.White, pressAlpha = 0.24f)
                        },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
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
