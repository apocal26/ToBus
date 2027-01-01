// Floating bottom action capsule showing the selected scheduled departure and quick live-alert CTA.
package com.tobus.ui.timetable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.transit.ScheduledStopDeparture
import com.tobus.data.model.transit.shortTurinPlaceName
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.ToBusThemeTokens

private val FloatingCapsuleShape = RoundedCornerShape(28.dp)

/**
 * Floating Dynamic-Island-inspired Liquid Glass action capsule detached from the sheet edges,
 * with concentric radii, soft ambient elevation, and odometer-smooth departure morphing.
 */
@Composable
internal fun TimetableFloatingAlertCapsule(
    departure: ScheduledStopDeparture,
    isToday: Boolean,
    primaryHeadsignNorm: String?,
    existingOneShotRule: StopArrivalAlertRule?,
    supportsQuickAlert: Boolean,
    accent: Color,
    onAccent: Color,
    onOpenQuickAlert: (ScheduledStopDeparture) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val colorScheme = MaterialTheme.colorScheme
    val capsuleSurface = remember(isExpressive, colorScheme) {
        if (isExpressive) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFA192030),
                    Color(0xFC131826),
                    Color(0xFA172030),
                ),
            )
        }
    }
    val capsuleAccentAura = remember(accent, isExpressive) {
        if (isExpressive) {
            null
        } else {
            Brush.horizontalGradient(
                colors = listOf(
                    accent.copy(alpha = 0.11f),
                    Color.Transparent,
                    accent.copy(alpha = 0.09f),
                ),
            )
        }
    }
    val capsuleBorder = remember(accent, isExpressive, colorScheme) {
        if (isExpressive) {
            null
        } else {
            liquidGlassTintedRimBrush(
                accent = accent,
                topWhiteAlpha = 0.60f,
                midAccentAlpha = 0.34f,
                bottomAccentAlpha = 0.28f,
            )
        }
    }
    val medallionRim = remember(accent) {
        liquidGlassTintedRimBrush(
            accent = accent,
            topWhiteAlpha = 0.52f,
            midAccentAlpha = 0.32f,
            bottomAccentAlpha = 0.42f,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isExpressive) 10.dp else 16.dp,
                shape = FloatingCapsuleShape,
                ambientColor = Color.Black,
                spotColor = if (isExpressive) Color.Black.copy(alpha = 0.18f) else accent.copy(alpha = 0.45f),
            )
            .clip(FloatingCapsuleShape)
            .then(
                if (isExpressive) {
                    Modifier
                        .background(colorScheme.surfaceContainerHigh, FloatingCapsuleShape)
                        .border(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.42f), FloatingCapsuleShape)
                } else {
                    Modifier
                        .background(capsuleSurface!!, FloatingCapsuleShape)
                        .background(capsuleAccentAura!!, FloatingCapsuleShape)
                        .background(LiquidGlassBrushes.CardTopSheenBrush, FloatingCapsuleShape)
                        .border(1.15.dp, capsuleBorder!!, FloatingCapsuleShape)
                },
            )
            .padding(start = 12.dp, end = 9.dp, top = 9.dp, bottom = 9.dp)
            .testTag("timetable_selected_departure_bar"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left clock medallion anchors the capsule visually
            Box(
                modifier = if (isExpressive) {
                    Modifier
                        .size(40.dp)
                        .background(colorScheme.primaryContainer, com.tobus.ui.expressive.ExpressiveSquircleShape)
                } else {
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f), CircleShape)
                        .background(LiquidGlassBrushes.PillSpecularSheenBrush, CircleShape)
                        .border(0.95.dp, medallionRim, CircleShape)
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ToBusIcons.Schedule,
                    contentDescription = null,
                    tint = if (isExpressive) colorScheme.onPrimaryContainer else accent,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedContent(
                targetState = departure,
                transitionSpec = {
                    if (isReducedMotion) {
                        fadeIn(snap()) togetherWith fadeOut(snap())
                    } else {
                        (fadeIn(tween(155)) + slideInVertically(tween(185, easing = FastOutSlowInEasing)) { it / 2 })
                            .togetherWith(
                                fadeOut(tween(95)) + slideOutVertically(tween(130, easing = LinearEasing)) { -it / 3 },
                            )
                            .using(SizeTransform(clip = false))
                    }
                },
                label = "timetable_capsule_departure_morph",
                modifier = Modifier.weight(1f),
            ) { dep ->
                val depDayLabel = if (isToday && !dep.isPostMidnight) {
                    tr("Oggi", "Today")
                } else if (isToday && dep.isPostMidnight) {
                    tr("Stanotte", "Tonight")
                } else if (dep.isPostMidnight) {
                    // On tomorrow's timetable, but it leaves the day after ("Sun 27"), as the alert then says
                    formatShortDayTag(dep.epochSeconds * 1000L, 0)
                } else {
                    tr("Domani", "Tomorrow")
                }
                val depShortHead = dep.headsign
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::shortTurinPlaceName)
                val showVariantDir = !depShortHead.isNullOrBlank() &&
                    !primaryHeadsignNorm.isNullOrBlank() &&
                    !depShortHead.equals(primaryHeadsignNorm, ignoreCase = true)

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = dep.clockTime,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = TextPrimary,
                            maxLines = 1,
                        )
                        Box(
                            modifier = Modifier
                                .background(accent.copy(alpha = 0.16f), JumpChipShape)
                                .padding(horizontal = 7.dp, vertical = 1.5.dp),
                        ) {
                            Text(
                                text = depDayLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1,
                            )
                        }
                    }
                    val detailText = buildString {
                        if (showVariantDir) {
                            append("→ $depShortHead")
                            if (supportsQuickAlert) append(" · ")
                        }
                        if (supportsQuickAlert) {
                            append(
                                if (existingOneShotRule != null) {
                                    tr("Avviso rapido già attivo", "Quick alert already active")
                                } else {
                                    tr("Avviso GPS live prima dell'arrivo", "Live GPS alert before arrival")
                                },
                            )
                        }
                    }
                    if (detailText.isNotEmpty()) {
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary.copy(alpha = 0.70f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (supportsQuickAlert) {
                val ctaInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(JumpChipShape)
                        .glassInteractive(ctaInt, hapticKind = LightHapticKind.TOGGLE_ON) {
                            onOpenQuickAlert(departure)
                        }
                        .liquidGlassSpecularPress(ctaInt, tint = accent)
                        .testTag("timetable_create_quick_alert_button"),
                    shape = JumpChipShape,
                    color = accent,
                    border = if (isExpressive) null else BorderStroke(0.95.dp, Color.White.copy(alpha = 0.42f)),
                ) {
                    Box(
                        modifier = if (isExpressive) Modifier else Modifier.background(LiquidGlassBrushes.PillSpecularSheenBrush),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = ToBusIcons.NotificationsActive,
                                contentDescription = null,
                                tint = onAccent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (existingOneShotRule != null) {
                                    tr("Gestisci", "Manage")
                                } else {
                                    tr("Avviso live", "Live alert")
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = onAccent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
