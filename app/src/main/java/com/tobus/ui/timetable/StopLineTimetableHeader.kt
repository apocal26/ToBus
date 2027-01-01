// Header and theoretical-timetable notice banner for the stop-line timetable panel.
package com.tobus.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.R
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalClosesFromHandle
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.StopHeaderGhostActionButton
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

@NonRestartableComposable
@Composable
internal fun StopLineTimetableHeader(
    lineCode: String,
    stopShort: String,
    stopDisplayCode: String,
    resolvedHeadsign: String?,
    lineAccent: Color,
    onLineAccent: Color,
    semanticDirectionColor: Color,
    isExpressive: Boolean,
    outlineColor: Color,
    expressiveNoticeSurface: Color,
    isInlineWidePanel: Boolean,
    isShortWindow: Boolean,
    onBackToStop: (() -> Unit)?,
    onClosePanel: () -> Unit,
    dragDismissModifier: Modifier,
    daySwitcher: @Composable (Modifier) -> Unit,
) {
    // 1. Refined Architectural Header (with inline Back navigation on wide tablet panel)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(dragDismissModifier)
            .padding(
                start = if (isInlineWidePanel) 8.dp else 18.dp,
                end = 8.dp,
                top = 4.dp,
                bottom = if (isShortWindow) 2.dp else 11.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (isShortWindow) 2.dp else 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isInlineWidePanel && onBackToStop != null) {
                StopHeaderGhostActionButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = tr("Torna agli arrivi della fermata", "Back to stop arrivals"),
                    tint = TextPrimary.copy(alpha = 0.92f),
                    iconSize = 18.dp,
                    buttonSize = 48.dp,
                    showSubtleBackdrop = true,
                    onClick = onBackToStop,
                    modifier = Modifier.testTag("timetable_back_button"),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    val linePillRim = remember(lineAccent) {
                        liquidGlassTintedRimBrush(
                            accent = lineAccent,
                            topWhiteAlpha = 0.68f,
                            midAccentAlpha = 0.28f,
                            bottomAccentAlpha = 0.34f,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(lineAccent)
                            .then(
                                if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .border(0.85.dp, linePillRim, RoundedCornerShape(999.dp))
                                },
                            )
                            .padding(horizontal = 11.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = lineDisplayName(lineCode),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = onLineAccent,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = stopShort,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }

                val headerTextPrimary = TextPrimary
                val headerTextSubtitle = TextSubtitle
                val subtitleAnnotated = remember(stopDisplayCode, resolvedHeadsign, headerTextPrimary, headerTextSubtitle) {
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = headerTextSubtitle.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)) {
                            append("#$stopDisplayCode")
                        }
                        if (!resolvedHeadsign.isNullOrBlank()) {
                            withStyle(SpanStyle(color = headerTextSubtitle.copy(alpha = 0.65f))) {
                                append("  ·  → ")
                            }
                            withStyle(SpanStyle(color = headerTextPrimary.copy(alpha = 0.80f), fontWeight = FontWeight.Medium)) {
                                append(resolvedHeadsign)
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isExpressive) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(semanticDirectionColor, CircleShape)
                                .then(
                                    if (!ToBusThemeTokens.isDarkSurface) {
                                        Modifier.border(0.75.dp, outlineColor.copy(alpha = 0.55f), CircleShape)
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                    Text(
                        text = subtitleAnnotated,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isShortWindow) daySwitcher(Modifier.padding(horizontal = 8.dp).width(300.dp))

            if (!LocalClosesFromHandle.current) {
                StopHeaderGhostActionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = TextPrimary.copy(alpha = 0.84f),
                    iconSize = 17.dp,
                    buttonSize = 48.dp,
                    showSubtleBackdrop = true,
                    hapticKind = if (isInlineWidePanel) LightHapticKind.SHEET_CLOSE else null,
                    onClick = onClosePanel,
                    modifier = Modifier.testTag("close_timetable_dialog_button"),
                )
            }
        }

        TimetableTheoreticalNotice(
            lineAccent = lineAccent,
            isInlineWidePanel = isInlineWidePanel,
            isExpressive = isExpressive,
            expressiveSurface = expressiveNoticeSurface,
        )
    }
}

@NonRestartableComposable
@Composable
internal fun TimetableTheoreticalNotice(
    lineAccent: Color,
    isInlineWidePanel: Boolean,
    isExpressive: Boolean,
    expressiveSurface: Color,
) {
    // Crisp, legible inline theoretical timetable notice
    Row(
        modifier = Modifier
            .padding(start = if (isInlineWidePanel) 10.dp else 0.dp, end = 10.dp)
            .then(
                if (isExpressive) {
                    Modifier.background(expressiveSurface, RoundedCornerShape(999.dp))
                } else {
                    Modifier
                        .background(LiquidGlassBrushes.SubtleRowSurfaceBrush, RoundedCornerShape(999.dp))
                        .border(0.75.dp, LiquidGlassBrushes.SubtleRowRimBrush, RoundedCornerShape(999.dp))
                },
            )
            .padding(horizontal = 9.dp, vertical = 4.dp)
            .testTag("timetable_theoretical_notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = ToBusIcons.Schedule,
            contentDescription = null,
            tint = lineAccent.copy(alpha = 0.80f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = if (isInlineWidePanel) {
                tr(
                    "Tabellone teorico GTT · non in tempo reale",
                    "Theoretical GTT timetable · not live-tracked",
                )
            } else {
                tr(
                    "Tabellone teorico GTT · non in tempo reale, possibili ritardi",
                    "Theoretical GTT timetable · not live-tracked, delays possible",
                )
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = TextPrimary.copy(alpha = 0.68f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
