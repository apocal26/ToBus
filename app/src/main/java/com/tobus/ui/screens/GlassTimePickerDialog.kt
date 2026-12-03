package com.tobus.ui.screens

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.tobus.data.model.tr
import com.tobus.ui.glass.GlassModalDialog
import com.tobus.ui.glass.LightHapticKind
import com.tobus.ui.glass.LocalGlassModalDismiss
import com.tobus.ui.glass.LocalToBusReducedMotion
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.glass.performLightHaptic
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
 * Animated Liquid Glass scroll-wheel time picker dialog.
 * Supports smooth snap-scrolling hours (00..23) and minutes (00..59) with spring-like scale/alpha
 * attenuation away from the centered glass highlight lens.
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
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    val clampedInit = initialMinuteOfDay.coerceIn(0, 1439)
    var selectedHour by remember(clampedInit) { mutableIntStateOf(clampedInit / 60) }
    var selectedMinute by remember(clampedInit) { mutableIntStateOf(clampedInit % 60) }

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
            performLightHaptic(view, LightHapticKind.TAP_SOFT)
        }
    }
    LaunchedEffect(currentMinuteIndex) {
        if (pendingMinuteScroll == null && currentMinuteIndex != selectedMinute) {
            selectedMinute = currentMinuteIndex
            performLightHaptic(view, LightHapticKind.TAP_SOFT)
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
        accentTint = secondaryAccent,
        maxWidth = 340.dp,
    ) {
        val dismissModal = LocalGlassModalDismiss.current ?: onDismiss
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

            // Dual snap-scrolling glass wheels with centered specular highlight band
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Centered specular selection lens
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    secondaryAccent.copy(alpha = 0.10f),
                                    secondaryAccent.copy(alpha = 0.22f),
                                    primaryAccent.copy(alpha = 0.16f),
                                ),
                            ),
                            shape = RoundedCornerShape(14.dp),
                        )
                        .border(1.dp, secondaryAccent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                )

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
                        onClickValue = ::snapHourTo,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = hourLabel }
                            .testTag("time_picker_hour_wheel"),
                    )
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = primaryAccent,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    val minuteLabel = tr("Minuti", "Minutes")
                    WheelNumberColumn(
                        values = MINUTES_RANGE,
                        selectedValue = selectedMinute,
                        listState = minuteListState,
                        isReducedMotion = isReducedMotion,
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
                MINUTE_PRESETS.forEach { minPreset ->
                    val isSelected = selectedMinute == minPreset
                    val chipInt = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .glassInteractive(
                                interactionSource = chipInt,
                                hapticKind = LightHapticKind.TAP_SOFT,
                            ) { snapMinuteTo(minPreset) }
                            .testTag("time_preset_min_$minPreset"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = if (isSelected) secondaryAccent.copy(alpha = 0.24f) else GlassRowFill,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) secondaryAccent.copy(alpha = 0.65f) else GlassRowBorder,
                            ),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = String.format(Locale.US, ":%02d", minPreset),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSelected) TextPrimary else TextSubtitle,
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
                        .height(48.dp)
                        .glassInteractive(
                            interactionSource = cancelInt,
                            hapticKind = LightHapticKind.SHEET_CLOSE,
                            onClick = dismissModal,
                        )
                        .testTag("time_picker_cancel"),
                    shape = RoundedCornerShape(999.dp),
                    color = GlassPillFill,
                    border = BorderStroke(1.dp, GlassPillBorder),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tr("Annulla", "Cancel"),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextSubtitle,
                        )
                    }
                }

                val confirmInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .glassInteractive(
                            interactionSource = confirmInt,
                            hapticKind = LightHapticKind.TOGGLE_ON,
                        ) {
                            onConfirm(selectedHour * 60 + selectedMinute)
                        }
                        .testTag("time_picker_confirm"),
                    shape = RoundedCornerShape(999.dp),
                    color = primaryAccent,
                ) {
                    Box(contentAlignment = Alignment.Center) {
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
    onClickValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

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
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 140),
                label = "wheel_scale",
            )
            val alphaState = animateFloatAsState(
                targetValue = if (isCenter) 1f else 0.42f,
                animationSpec = if (isReducedMotion) snap() else tween(durationMillis = 140),
                label = "wheel_alpha",
            )
            val itemInt = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .glassInteractive(itemInt, enableHoverScale = false) { onClickValue(v) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = String.format(Locale.US, "%02d", v),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isCenter) TextPrimary else TextSubtitle,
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
