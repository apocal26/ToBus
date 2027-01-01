// Interactive next-departure summary, past-runs toggle, alert badge, and hairline divider for the timetable.
package com.tobus.ui.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.StopLineDayTimetable
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@NonRestartableComposable
@Composable
internal fun StopLineTimetableStatusStrip(
    currentTimetable: StopLineDayTimetable,
    isToday: Boolean,
    isShortWindow: Boolean,
    isExpressive: Boolean,
    expressivePillSurface: Color,
    expressiveOutlineVariant: Color,
    lineAccent: Color,
    ambientPulseProvider: () -> Float,
    nextUpcomingDeparture: ScheduledStopDeparture?,
    typicalHeadwayMin: Int?,
    pastCount: Int,
    upcomingCount: Int,
    showPastDepartures: Boolean,
    existingOneShotRule: StopArrivalAlertRule?,
    isExistingOneShotLive: Boolean,
    supportsQuickAlert: Boolean,
    onJumpToNextDeparture: () -> Unit,
    onTogglePast: () -> Unit,
    onOpenExistingAlert: () -> Unit,
) {
    val serviceSpanLabel = remember(currentTimetable) {
        formatTimetableServiceSpan(currentTimetable)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = if (isShortWindow) 2.dp else 12.dp,
                bottom = if (isShortWindow) 4.dp else 10.dp,
            )
            .heightIn(min = 30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (isToday && nextUpcomingDeparture != null) {
                val nextJumpInt = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .glassInteractive(nextJumpInt, hapticKind = LightHapticKind.TAP_SOFT) {
                            onJumpToNextDeparture()
                        }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier.size(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .drawBehind {
                                    drawCircle(color = lineAccent.copy(alpha = 0.24f * ambientPulseProvider()))
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(lineAccent, CircleShape),
                        )
                    }
                    val statusTextPrimary = TextPrimary
                    val statusTextSubtitle = TextSubtitle
                    val statusText = remember(nextUpcomingDeparture.clockTime, typicalHeadwayMin, statusTextPrimary, statusTextSubtitle) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = statusTextPrimary, fontWeight = FontWeight.SemiBold)) {
                                append(tr("Prossima", "Next"))
                                append(" ")
                                append(nextUpcomingDeparture.clockTime)
                            }
                            if (typicalHeadwayMin != null) {
                                withStyle(SpanStyle(color = statusTextSubtitle.copy(alpha = 0.90f), fontWeight = FontWeight.Normal)) {
                                    append(" · ")
                                    append(tr("ogni ~$typicalHeadwayMin min", "every ~$typicalHeadwayMin min"))
                                }
                            }
                        }
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                val depCount = currentTimetable.departures.size
                val summaryLabel = when {
                    isToday -> if (depCount == 1) {
                        tr("1 corsa terminata", "1 trip ended")
                    } else {
                        "$depCount " + tr("corse terminate", "trips ended")
                    }
                    else -> if (depCount == 1) {
                        tr("1 corsa programmata", "1 scheduled trip")
                    } else {
                        "$depCount " + tr("corse programmate", "scheduled trips")
                    }
                }
                Text(
                    text = summaryLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = TextPrimary.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (isToday && pastCount > 0 && upcomingCount > 0) {
                TimetablePastTogglePill(
                    pastCount = pastCount,
                    showPastDepartures = showPastDepartures,
                    onTogglePast = onTogglePast,
                )
            } else if (isToday && upcomingCount > 0) {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .then(
                            if (isExpressive) {
                                Modifier.background(expressivePillSurface, RoundedCornerShape(999.dp))
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                                    .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (upcomingCount == 1) {
                            tr("1 rimasta", "1 left")
                        } else {
                            "$upcomingCount " + tr("rimaste", "left")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TextPrimary.copy(alpha = 0.76f),
                        maxLines = 1,
                    )
                }
            } else if (!isToday && serviceSpanLabel != null) {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .then(
                            if (isExpressive) {
                                Modifier.background(expressivePillSurface, RoundedCornerShape(999.dp))
                            } else {
                                Modifier
                                    .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                                    .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                            },
                        )
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = serviceSpanLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = TextPrimary.copy(alpha = 0.74f),
                        maxLines = 1,
                    )
                }
            }
            if (existingOneShotRule != null && supportsQuickAlert) {
                val badgeColor = if (isExistingOneShotLive) ToBusThemeTokens.liveEmerald else lineAccent
                val activeInt = remember { MutableInteractionSource() }
                val alertBadgeRim = remember(badgeColor) {
                    liquidGlassTintedRimBrush(
                        accent = badgeColor,
                        topWhiteAlpha = 0.56f,
                        midAccentAlpha = 0.44f,
                        bottomAccentAlpha = 0.52f,
                    )
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .glassInteractive(activeInt) {
                            onOpenExistingAlert()
                        }
                        .testTag("timetable_existing_alert_badge"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .liquidGlassSpecularPress(activeInt, tint = badgeColor),
                        shape = RoundedCornerShape(999.dp),
                        color = badgeColor.copy(alpha = 0.18f),
                        border = if (isExpressive) {
                            BorderStroke(1.dp, badgeColor.copy(alpha = 0.54f))
                        } else {
                            BorderStroke(1.dp, alertBadgeRim)
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .then(if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = ToBusIcons.NotificationsActive,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = if (isExistingOneShotLive) "Live" else tr("Avviso", "Alert"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = badgeColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    // Crisp hairline separating sticky header chrome from the deeper timeline backdrop
    val headerDividerColors = if (isExpressive) {
        listOf(
            expressiveOutlineVariant.copy(alpha = 0.18f),
            expressiveOutlineVariant.copy(alpha = 0.60f),
            expressiveOutlineVariant.copy(alpha = 0.18f),
        )
    } else {
        listOf(
            Color(0x0CFFFFFF),
            Color(0x26FFFFFF),
            Color(0x0CFFFFFF),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(Brush.horizontalGradient(colors = headerDividerColors)),
    )
}
