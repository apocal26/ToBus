// Existing one-shot alert status and cancellation dialog extracted from QuickOneShotAlertDialog.
package com.tobus.ui.arrivalalerts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.isTurinTramLine
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.ArrivalScheduleCalculator
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.TransitStop
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.GlassCircleIconButton
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.stopcard.StopArrivalLineBadge
import com.tobus.data.model.transit.headsignBesideLineBadge
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.TextBody
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.TextTertiary
import com.tobus.ui.theme.ToBusThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@NonRestartableComposable
@Composable
internal fun QuickOneShotExistingAlertDialog(
    stop: TransitStop,
    lineCode: String,
    stopShort: String,
    cleanHeadsign: String?,
    existingOneShotRule: StopArrivalAlertRule,
    isLiveActive: Boolean,
    nowMillis: Long,
    isExpressive: Boolean,
    isDarkSurface: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    secondaryAccent: Color,
    liveEmerald: Color,
    redInk: Color,
    amberInk: Color,
    onCancelExisting: (String) -> Unit,
    onDismiss: () -> Unit,
) {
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
                // The line as everywhere else in the app; the title already says it is an alert
                StopArrivalLineBadge(
                    lineCode = lineCode,
                    isTrackedLine = true,
                    isExpressive = isExpressive,
                    colorScheme = cs,
                    badgeAccent = primaryAccent,
                    onBadgeAccent = ToBusThemeTokens.onPrimaryAccent,
                    isLarge = true,
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    // Where both do not fit the label goes below: cut short the title said "Avviso ra..." (Huawei, and large text)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = tr("Avviso rapido", "Quick alert"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        val statusRimBrush = remember(statusAccent) {
                            liquidGlassTintedRimBrush(statusAccent, topWhiteAlpha = 0.56f, midAccentAlpha = 0.36f, bottomAccentAlpha = 0.48f)
                        }
                        Surface(
                            modifier = Modifier.align(Alignment.CenterVertically),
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
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (cleanHeadsign.isNullOrBlank()) stopShort else "$stopShort → ${headsignBesideLineBadge(lineCode, cleanHeadsign)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSubtitle,
                        maxLines = 2,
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
}
