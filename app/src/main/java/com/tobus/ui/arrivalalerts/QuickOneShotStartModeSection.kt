// Start mode selector (now vs from a scheduled time) extracted from QuickOneShotAlertDialog.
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle

@NonRestartableComposable
@Composable
internal fun QuickOneShotStartModeSection(
    startNow: Boolean,
    scheduledTimeStr: String,
    scheduledDayLabel: String,
    isExpressive: Boolean,
    isReducedMotion: Boolean,
    cs: ColorScheme,
    primaryAccent: Color,
    secondaryAccent: Color,
    primaryRimBrush: Brush,
    onSelectNow: () -> Unit,
    onSelectScheduled: () -> Unit,
    onOpenTimePicker: () -> Unit,
) {
    val secondaryRimBrush = remember(secondaryAccent) {
        liquidGlassTintedRimBrush(secondaryAccent, topWhiteAlpha = 0.58f, midAccentAlpha = 0.36f, bottomAccentAlpha = 0.48f)
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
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
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .glassInteractive(nowInt, hapticKind = LightHapticKind.TOGGLE_ON, onClick = onSelectNow)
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
                .fillMaxHeight()
                .heightIn(min = 48.dp)
                .glassInteractive(timeInt, hapticKind = LightHapticKind.TOGGLE_ON, onClick = onSelectScheduled)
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
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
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
                    .glassInteractive(pickInt, hapticKind = LightHapticKind.SHEET_OPEN, onClick = onOpenTimePicker)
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
}
