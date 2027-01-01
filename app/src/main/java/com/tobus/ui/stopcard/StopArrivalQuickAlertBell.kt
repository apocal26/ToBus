// Quick one-shot alert bell button with morphing status capsule and ring/haptic choreography for StopArrivalLineCard.
package com.tobus.ui.stopcard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.tobus.core.lineDisplayName
import com.tobus.core.tr
import com.tobus.data.model.arrivalalerts.StopArrivalAlertRule
import com.tobus.data.model.arrivalalerts.TimeWindow
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
@NonRestartableComposable
internal fun StopArrivalQuickAlertBell(
    stop: TransitStop,
    lineCode: String,
    headsign: String?,
    lineArrivals: List<StopArrival>,
    activeOneShot: StopArrivalAlertRule?,
    isOneShotLive: Boolean,
    isExpressive: Boolean,
    colorScheme: ColorScheme,
    badgeAccent: Color,
    liveEmerald: Color,
    nowMillis: Long,
    highlightQuickAlertBell: Boolean,
    playHaptics: Boolean,
    onQuickAlertLineClick: (lineCode: String, headsign: String?, lineArrivals: List<StopArrival>) -> Unit,
) {
    val isReducedMotion = LocalToBusReducedMotion.current
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val bellAccent by animateColorAsState(
        targetValue = when {
            isOneShotLive -> liveEmerald
            activeOneShot != null -> primaryAccent
            else -> TextSubtitle
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_accent",
    )
    val bellStatusText = when {
        isOneShotLive -> tr("Attivo", "Active")
        activeOneShot != null -> {
            if (nowMillis < activeOneShot.oneShotStartEpochMillis) {
                val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Rome")).apply {
                    timeInMillis = activeOneShot.oneShotStartEpochMillis
                }
                TimeWindow.formatMinuteOfDay(
                    cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE),
                )
            } else {
                tr("Attivo", "Active")
            }
        }
        else -> null
    }
    val bellInteraction = remember(lineCode, stop.stopId) {
        MutableInteractionSource()
    }
    val bellContentDescription = if (activeOneShot != null) {
        tr(
            "Gestisci avviso rapido linea ${lineDisplayName(lineCode)}",
            "Manage quick alert for line ${lineDisplayName(lineCode)}",
        )
    } else {
        tr(
            "Avviso rapido per linea ${lineDisplayName(lineCode)}",
            "Quick alert for line ${lineDisplayName(lineCode)}",
        )
    }
    val view = LocalView.current
    val isOneShotActive = activeOneShot != null
    var wasOneShotActive by remember(stop.stopId, lineCode) { mutableStateOf(isOneShotActive) }
    val bellIconBounceScale = remember(stop.stopId, lineCode) { Animatable(1f) }
    val bellIconRingDeg = remember(stop.stopId, lineCode) { Animatable(0f) }
    LaunchedEffect(stop.stopId, lineCode, isOneShotActive, isReducedMotion) {
        if (!wasOneShotActive && isOneShotActive) {
            if (playHaptics && !StopArrivalHapticGuard.shouldSuppressToggleOnHaptic()) {
                performLightHaptic(view, LightHapticKind.TOGGLE_ON)
            }
            if (!isReducedMotion) {
                try {
                    delay(60)
                    bellIconBounceScale.snapTo(1f)
                    bellIconRingDeg.snapTo(0f)
                    coroutineScope {
                        launch {
                            bellIconBounceScale.animateTo(
                                targetValue = 1.26f,
                                animationSpec = tween(durationMillis = 95, easing = FastOutSlowInEasing),
                            )
                            bellIconBounceScale.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.45f, stiffness = 540f),
                            )
                        }
                        launch {
                            bellIconRingDeg.animateTo(
                                targetValue = 15f,
                                animationSpec = tween(durationMillis = 65, easing = FastOutSlowInEasing),
                            )
                            bellIconRingDeg.animateTo(
                                targetValue = -11f,
                                animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                            )
                            bellIconRingDeg.animateTo(
                                targetValue = 6f,
                                animationSpec = tween(durationMillis = 75, easing = FastOutSlowInEasing),
                            )
                            bellIconRingDeg.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 85, easing = FastOutSlowInEasing),
                            )
                        }
                    }
                } finally {
                    bellIconBounceScale.snapTo(1f)
                    bellIconRingDeg.snapTo(0f)
                }
            }
        } else if (!isOneShotActive) {
            bellIconBounceScale.snapTo(1f)
            bellIconRingDeg.snapTo(0f)
        }
        wasOneShotActive = isOneShotActive
    }

    val highlightAccent = if (isExpressive) colorScheme.primary else badgeAccent
    val showStatusLabel = isOneShotActive && bellStatusText != null
    var lastBellStatusText by remember(stop.stopId, lineCode) {
        mutableStateOf(bellStatusText.orEmpty())
    }
    if (bellStatusText != null) {
        lastBellStatusText = bellStatusText
    }

    val haloVisibility by animateFloatAsState(
        targetValue = if (highlightQuickAlertBell && !isOneShotActive && !isReducedMotion) 1f else 0f,
        animationSpec = if (isReducedMotion) {
            snap()
        } else if (isOneShotActive) {
            tween(durationMillis = 160)
        } else {
            tween(durationMillis = 220, delayMillis = 60)
        },
        label = "quick_bell_halo_visibility",
    )
    val ringProgressState: State<Float> = if (
        highlightQuickAlertBell &&
        !isReducedMotion &&
        (!isOneShotActive || haloVisibility > 0.01f)
    ) {
        val infinite = rememberInfiniteTransition(label = "highlight_bell_ring")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "highlight_bell_ring_progress",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    val pillBgColor by animateColorAsState(
        targetValue = when {
            isOneShotActive -> bellAccent.copy(alpha = 0.18f)
            highlightQuickAlertBell -> highlightAccent.copy(alpha = 0.18f)
            else -> Color.Transparent
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_pill_bg",
    )
    val pillBorderColor by animateColorAsState(
        targetValue = when {
            isOneShotActive -> bellAccent.copy(alpha = if (isExpressive) 0.58f else 0.54f)
            highlightQuickAlertBell -> highlightAccent.copy(alpha = 0.86f)
            else -> Color.Transparent
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_pill_border",
    )
    val pillBorderWidth by animateDpAsState(
        targetValue = when {
            isOneShotActive -> 1.dp
            highlightQuickAlertBell -> 1.25.dp
            else -> 0.dp
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_pill_border_w",
    )
    val activeGlassSheenAlpha by animateFloatAsState(
        targetValue = if (!isExpressive && isOneShotActive) 1f else 0f,
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_glass_sheen",
    )
    val bellIconTint by animateColorAsState(
        targetValue = when {
            isOneShotActive -> bellAccent
            highlightQuickAlertBell -> highlightAccent
            else -> TextSubtitle.copy(alpha = 0.68f)
        },
        animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 200),
        label = "quick_bell_icon_tint",
    )
    val pillPaddingStart by animateDpAsState(
        targetValue = if (showStatusLabel) 9.dp else 7.dp,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.84f, stiffness = 500f)
        },
        label = "quick_bell_pad_start",
    )
    val pillPaddingEnd by animateDpAsState(
        targetValue = if (showStatusLabel) 10.dp else 7.dp,
        animationSpec = if (isReducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.84f, stiffness = 500f)
        },
        label = "quick_bell_pad_end",
    )
    val activeBellRim = remember(bellAccent) {
        liquidGlassTintedRimBrush(
            accent = bellAccent,
            topWhiteAlpha = 0.56f,
            midAccentAlpha = 0.36f,
            bottomAccentAlpha = 0.58f,
        )
    }

    // Single unified 30.dp-tall morphing capsule anchored to CenterEnd:
    // zero height jump, zero TopStart snap, and crisp unclipped vector halo behind the pill.
    Box(
        modifier = Modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .glassInteractive(
                bellInteraction,
                hapticKind = if (playHaptics) LightHapticKind.SELECT_BUS else null,
            ) {
                onQuickAlertLineClick(lineCode, headsign, lineArrivals)
            }
            .testTag("quick_alert_line_${lineCode}_button"),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Row(
            modifier = Modifier
                .padding(end = 4.dp)
                .height(30.dp)
                .drawBehind {
                    val cornerR = size.height * 0.5f
                    val cornerRadius = CornerRadius(cornerR, cornerR)

                    // Unclipped vector ripple ring centered on the stationary right circle
                    if (haloVisibility > 0.01f && !isReducedMotion) {
                        val p = ringProgressState.value
                        val haloCenter = Offset(size.width - cornerR, cornerR)
                        val ringRadius = cornerR + p * 5.dp.toPx()
                        val fadeIn = (p / 0.18f).coerceIn(0f, 1f)
                        val fadeOut = (1f - ((p - 0.18f) / 0.82f).coerceIn(0f, 1f))
                        val ringAlpha = fadeIn * fadeOut * fadeOut * 0.72f * haloVisibility
                        if (ringAlpha > 0.005f) {
                            val strokePx = (1.45f - p * 0.5f).dp.toPx()
                            drawCircle(
                                color = highlightAccent.copy(alpha = ringAlpha),
                                radius = ringRadius,
                                center = haloCenter,
                                style = Stroke(width = strokePx),
                            )
                        }
                    }

                    // Unified capsule fill
                    if (pillBgColor.alpha > 0.005f) {
                        drawRoundRect(
                            color = pillBgColor,
                            cornerRadius = cornerRadius,
                        )
                    }
                    // Liquid Glass top specular sheen (fades smoothly with active state)
                    if (activeGlassSheenAlpha > 0.005f) {
                        drawRoundRect(
                            brush = LiquidGlassBrushes.PillSpecularSheenBrush,
                            alpha = activeGlassSheenAlpha,
                            cornerRadius = cornerRadius,
                        )
                    }
                    // Crisp inset border (blends tinted glass rim cleanly in Liquid Glass mode)
                    val borderPx = pillBorderWidth.toPx()
                    if (borderPx > 0.1f && pillBorderColor.alpha > 0.005f) {
                        val half = borderPx * 0.5f
                        val insetCorner = (cornerR - half).coerceAtLeast(0f)
                        val insetSize = Size(
                            width = (size.width - borderPx).coerceAtLeast(0f),
                            height = (size.height - borderPx).coerceAtLeast(0f),
                        )
                        if (activeGlassSheenAlpha > 0.005f) {
                            if (activeGlassSheenAlpha < 0.995f) {
                                drawRoundRect(
                                    color = pillBorderColor,
                                    topLeft = Offset(half, half),
                                    size = insetSize,
                                    cornerRadius = CornerRadius(insetCorner, insetCorner),
                                    alpha = 1f - activeGlassSheenAlpha,
                                    style = Stroke(width = borderPx),
                                )
                            }
                            drawRoundRect(
                                brush = activeBellRim,
                                topLeft = Offset(half, half),
                                size = insetSize,
                                cornerRadius = CornerRadius(insetCorner, insetCorner),
                                alpha = activeGlassSheenAlpha,
                                style = Stroke(width = borderPx),
                            )
                        } else {
                            drawRoundRect(
                                color = pillBorderColor,
                                topLeft = Offset(half, half),
                                size = insetSize,
                                cornerRadius = CornerRadius(insetCorner, insetCorner),
                                style = Stroke(width = borderPx),
                            )
                        }
                    }
                }
                .padding(start = pillPaddingStart, end = pillPaddingEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (isOneShotActive) {
                    ToBusIcons.NotificationsActive
                } else {
                    ToBusIcons.NotificationsNone
                },
                contentDescription = bellContentDescription,
                tint = bellIconTint,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                        val s = if (isOneShotActive) bellIconBounceScale.value else 1f
                        scaleX = s
                        scaleY = s
                        rotationZ = if (isOneShotActive) {
                            bellIconRingDeg.value
                        } else if (haloVisibility > 0.01f && !isReducedMotion) {
                            val p = ringProgressState.value
                            val swingDeg = when {
                                p < 0.08f -> (p / 0.08f) * 9f
                                p < 0.16f -> 9f - ((p - 0.08f) / 0.08f) * 16f
                                p < 0.24f -> -7f + ((p - 0.16f) / 0.08f) * 10f
                                p < 0.31f -> 3f - ((p - 0.24f) / 0.07f) * 3f
                                else -> 0f
                            }
                            swingDeg * haloVisibility
                        } else {
                            0f
                        }
                        transformOrigin = TransformOrigin(0.5f, 0.14f)
                    },
            )
            AnimatedVisibility(
                visible = showStatusLabel,
                enter = if (isReducedMotion) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(durationMillis = 150, delayMillis = 45)) +
                        expandHorizontally(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 500f),
                            expandFrom = Alignment.Start,
                        )
                },
                exit = if (isReducedMotion) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(durationMillis = 95)) +
                        shrinkHorizontally(
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 540f),
                            shrinkTowards = Alignment.Start,
                        )
                },
            ) {
                Text(
                    text = lastBellStatusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = bellAccent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}
