package com.tobus.ui.arrivalalerts

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tobus.core.tr
import com.tobus.ui.expressive.expressiveDefaultEffects
import com.tobus.ui.expressive.expressiveFastSpatial
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.foundation.LightHapticKind
import com.tobus.ui.glass.LiquidGlassBrushes
import com.tobus.ui.foundation.LiquidGlassMotion
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalGlassModalDismissThen
import com.tobus.ui.foundation.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.liquidGlassEffectsSpec
import com.tobus.ui.glass.liquidGlassSpecularPress
import com.tobus.ui.glass.liquidGlassTintedRimBrush
import com.tobus.ui.foundation.performLightHaptic
import com.tobus.ui.glass.selectedForAccessibility
import com.tobus.ui.theme.GlassPillBorder
import com.tobus.ui.theme.GlassPillFill
import com.tobus.ui.theme.GlassRowBorder
import com.tobus.ui.theme.GlassRowFill
import com.tobus.ui.theme.TextPrimary
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens
import java.util.Locale

private val HOURS_RANGE = (0..23).toList()
private val MINUTES_RANGE = (0..59).toList()
private val MINUTE_PRESETS = listOf(0, 15, 30, 45)

/**
 * Animated scroll-wheel time picker dialog.
 * Supports smooth snap-scrolling hours (00..23) and minutes (00..59) with spring-like scale/alpha
 * attenuation away from the centered highlight lens and tactile wheel-tick detents.
 */
@Composable
internal fun GlassTimePickerDialog(
    title: String,
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val isReducedMotion = LocalToBusReducedMotion.current
    val isExpressive = ToBusThemeTokens.isExpressive
    val cs = MaterialTheme.colorScheme
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    val clampedInit = initialMinuteOfDay.coerceIn(0, 1439)
    var selectedHour by rememberSaveable(clampedInit) { mutableIntStateOf(clampedInit / 60) }
    var selectedMinute by rememberSaveable(clampedInit) { mutableIntStateOf(clampedInit % 60) }

    val hourListState = rememberLazyListState(initialFirstVisibleItemIndex = selectedHour)
    val minuteListState = rememberLazyListState(initialFirstVisibleItemIndex = selectedMinute)
    var hourScrollSeq by remember { mutableIntStateOf(0) }
    var pendingHourScroll by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var minuteScrollSeq by remember { mutableIntStateOf(0) }
    var pendingMinuteScroll by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    val halfItemPx = remember(density) { with(density) { 24.dp.toPx() } }

    val currentHourIndex by remember(halfItemPx) {
        derivedStateOf {
            val idx = hourListState.firstVisibleItemIndex
            val offset = hourListState.firstVisibleItemScrollOffset
            (if (offset > halfItemPx) idx + 1 else idx).coerceIn(0, 23)
        }
    }
    val currentMinuteIndex by remember(halfItemPx) {
        derivedStateOf {
            val idx = minuteListState.firstVisibleItemIndex
            val offset = minuteListState.firstVisibleItemScrollOffset
            (if (offset > halfItemPx) idx + 1 else idx).coerceIn(0, 59)
        }
    }

    LaunchedEffect(pendingHourScroll, isReducedMotion) {
        val req = pendingHourScroll ?: return@LaunchedEffect
        try {
            if (isReducedMotion) {
                hourListState.scrollToItem(req.second)
            } else {
                hourListState.animateScrollToItem(req.second)
            }
        } finally {
            if (pendingHourScroll?.first == req.first) {
                pendingHourScroll = null
            }
        }
    }

    LaunchedEffect(pendingMinuteScroll, isReducedMotion) {
        val req = pendingMinuteScroll ?: return@LaunchedEffect
        try {
            if (isReducedMotion) {
                minuteListState.scrollToItem(req.second)
            } else {
                minuteListState.animateScrollToItem(req.second)
            }
        } finally {
            if (pendingMinuteScroll?.first == req.first) {
                pendingMinuteScroll = null
            }
        }
    }

    LaunchedEffect(currentHourIndex) {
        if (pendingHourScroll == null && currentHourIndex != selectedHour) {
            selectedHour = currentHourIndex
            performLightHaptic(view, LightHapticKind.WHEEL_TICK)
        }
    }
    LaunchedEffect(currentMinuteIndex) {
        if (pendingMinuteScroll == null && currentMinuteIndex != selectedMinute) {
            selectedMinute = currentMinuteIndex
            performLightHaptic(view, LightHapticKind.WHEEL_TICK)
        }
    }

    fun snapHourTo(target: Int) {
        selectedHour = target
        pendingHourScroll = (++hourScrollSeq) to target
    }

    fun snapMinuteTo(target: Int) {
        selectedMinute = target
        pendingMinuteScroll = (++minuteScrollSeq) to target
    }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = if (isExpressive) cs.primary else secondaryAccent,
        maxWidth = 340.dp,
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
        val dismissThen = LocalGlassModalDismissThen.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = String.format(Locale.US, "%02d:%02d", selectedHour, selectedMinute),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                ),
                color = primaryAccent,
            )
            Spacer(modifier = Modifier.height(14.dp))

            // Dual snap-scrolling wheels with centered selection band
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isExpressive) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .background(
                                color = cs.secondaryContainer,
                                shape = RoundedCornerShape(18.dp),
                            ),
                    )
                } else {
                    val wheelLensRim = remember(secondaryAccent) {
                        liquidGlassTintedRimBrush(
                            accent = secondaryAccent,
                            topWhiteAlpha = 0.56f,
                            midAccentAlpha = 0.36f,
                            bottomAccentAlpha = 0.44f,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        secondaryAccent.copy(alpha = 0.12f),
                                        secondaryAccent.copy(alpha = 0.24f),
                                        primaryAccent.copy(alpha = 0.18f),
                                    ),
                                ),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .background(LiquidGlassBrushes.PillSpecularSheenBrush, RoundedCornerShape(14.dp))
                            .border(1.dp, wheelLensRim, RoundedCornerShape(14.dp)),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val hourLabel = tr("Ore", "Hours")
                    WheelNumberColumn(
                        values = HOURS_RANGE,
                        selectedValue = selectedHour,
                        listState = hourListState,
                        isReducedMotion = isReducedMotion,
                        isExpressive = isExpressive,
                        onClickValue = ::snapHourTo,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = hourLabel }
                            .testTag("time_picker_hour_wheel"),
                    )
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isExpressive) cs.onSecondaryContainer else primaryAccent,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    val minuteLabel = tr("Minuti", "Minutes")
                    WheelNumberColumn(
                        values = MINUTES_RANGE,
                        selectedValue = selectedMinute,
                        listState = minuteListState,
                        isReducedMotion = isReducedMotion,
                        isExpressive = isExpressive,
                        onClickValue = ::snapMinuteTo,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = minuteLabel }
                            .testTag("time_picker_minute_wheel"),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick minute presets for effortless 1-tap snapping
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val selectedPresetRim = remember(secondaryAccent) {
                    liquidGlassTintedRimBrush(
                        accent = secondaryAccent,
                        topWhiteAlpha = 0.62f,
                        midAccentAlpha = 0.46f,
                        bottomAccentAlpha = 0.54f,
                    )
                }
                MINUTE_PRESETS.forEach { minPreset ->
                    val isSelected = selectedMinute == minPreset
                    val chipInt = remember(minPreset) { MutableInteractionSource() }
                    val chipBg by animateColorAsState(
                        targetValue = if (isExpressive) {
                            if (isSelected) cs.primaryContainer else cs.surfaceContainerLow
                        } else {
                            if (isSelected) secondaryAccent.copy(alpha = 0.24f) else GlassRowFill
                        },
                        animationSpec = when {
                            isReducedMotion -> snap()
                            isExpressive -> expressiveDefaultEffects()
                            else -> liquidGlassEffectsSpec(180)
                        },
                        label = "time_preset_bg_$minPreset",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .glassInteractive(
                                interactionSource = chipInt,
                                hapticKind = LightHapticKind.WHEEL_TICK,
                            ) { snapMinuteTo(minPreset) }
                            .selectedForAccessibility(isSelected)
                            .testTag("time_preset_min_$minPreset"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            shape = RoundedCornerShape(999.dp),
                            color = chipBg,
                            border = if (isExpressive) {
                                null
                            } else {
                                BorderStroke(
                                    1.dp,
                                    if (isSelected) selectedPresetRim else LiquidGlassBrushes.SubtleRowRimBrush,
                                )
                            },
                        ) {
                            Box(
                                modifier = if (isExpressive) {
                                    Modifier
                                } else {
                                    Modifier
                                        .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                        .liquidGlassSpecularPress(chipInt, tint = if (isSelected) secondaryAccent else Color.White)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = String.format(Locale.US, ":%02d", minPreset),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isExpressive) {
                                        if (isSelected) cs.onPrimaryContainer else cs.onSurfaceVariant
                                    } else {
                                        if (isSelected) TextPrimary else TextSubtitle
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cancelInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .glassInteractive(
                            interactionSource = cancelInt,
                            hapticKind = null,
                            onClick = dismissModal,
                        )
                        .testTag("time_picker_cancel"),
                    shape = RoundedCornerShape(999.dp),
                    color = if (isExpressive) cs.secondaryContainer else GlassPillFill,
                    border = if (isExpressive) null else BorderStroke(1.dp, LiquidGlassBrushes.TrackRimBrush),
                ) {
                    Box(
                        modifier = if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(cancelInt)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr("Annulla", "Cancel"),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isExpressive) cs.onSecondaryContainer else TextSubtitle,
                        )
                    }
                }

                val confirmInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .glassInteractive(
                            interactionSource = confirmInt,
                            hapticKind = LightHapticKind.SUCCESS,
                        ) {
                            val pickedMinuteOfDay = selectedHour * 60 + selectedMinute
                            if (dismissThen != null) {
                                dismissThen { onConfirm(pickedMinuteOfDay) }
                            } else {
                                onConfirm(pickedMinuteOfDay)
                            }
                        }
                        .testTag("time_picker_confirm"),
                    shape = RoundedCornerShape(999.dp),
                    color = primaryAccent,
                    border = if (isExpressive) null else BorderStroke(0.95.dp, Color.White.copy(alpha = 0.40f)),
                ) {
                    Box(
                        modifier = if (isExpressive) {
                            Modifier
                        } else {
                            Modifier
                                .background(LiquidGlassBrushes.PillSpecularSheenBrush)
                                .liquidGlassSpecularPress(confirmInt, tint = primaryAccent)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr("Conferma", "Confirm"),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = onPrimaryAccent,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WheelNumberColumn(
    values: List<Int>,
    selectedValue: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    isReducedMotion: Boolean,
    isExpressive: Boolean,
    onClickValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val cs = MaterialTheme.colorScheme

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        contentPadding = PaddingValues(vertical = 60.dp),
        modifier = modifier.height(168.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(values.size, key = { values[it] }) { idx ->
            val v = values[idx]
            val isCenter = v == selectedValue
            val scaleState = animateFloatAsState(
                targetValue = if (isCenter) 1.14f else 0.88f,
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveFastSpatial()
                    else -> LiquidGlassMotion.silkyFast()
                },
                label = "wheel_scale",
            )
            val alphaState = animateFloatAsState(
                targetValue = if (isCenter) 1f else if (isExpressive) 0.50f else 0.42f,
                animationSpec = when {
                    isReducedMotion -> snap()
                    isExpressive -> expressiveDefaultEffects()
                    else -> LiquidGlassMotion.silkyEffects(160)
                },
                label = "wheel_alpha",
            )
            val itemInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .glassInteractive(
                        interactionSource = itemInt,
                        hapticKind = LightHapticKind.WHEEL_TICK,
                        enableHoverScale = false,
                    ) { onClickValue(v) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = String.format(Locale.US, "%02d", v),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isExpressive) {
                        if (isCenter) cs.onSecondaryContainer else cs.onSurfaceVariant
                    } else {
                        if (isCenter) TextPrimary else TextSubtitle
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                        this.alpha = alphaState.value
                    },
                )
            }
        }
    }
}
