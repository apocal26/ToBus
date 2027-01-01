// Catchable-vehicle preview computation and strip extracted from QuickOneShotAlertDialog.
package com.tobus.ui.arrivalalerts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.transit.StopArrival
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.theme.TextBody
import kotlin.math.roundToInt

internal fun buildQuickOneShotAlertPreview(
    lineCode: String,
    isLineWithoutLivePositions: Boolean,
    startNow: Boolean,
    selectedLeadMinutes: Int,
    lineArrivals: List<StopArrival>,
    nowMillis: Long,
    scheduledTimeStr: String,
    scheduledDayLabel: String,
    isTramLine: Boolean,
    preselectedArrivalClockLabel: String?,
    hasManualTimeOverride: Boolean,
    secondaryAccent: Color,
    liveEmerald: Color,
    amberInk: Color,
): Triple<Color, String, Boolean> {
    if (isLineWithoutLivePositions) {
        return Triple(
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
        return Triple(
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

        return when {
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

@NonRestartableComposable
@Composable
internal fun QuickOneShotPreviewStrip(
    previewDotColor: Color,
    previewText: String,
    isExpressive: Boolean,
    isDarkSurface: Boolean,
) {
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
}
