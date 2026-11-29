package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.tr
import com.example.ui.glass.GlassModalDialog
import com.example.ui.glass.glassInteractive
import com.example.ui.theme.GlassPillBorder
import com.example.ui.theme.GlassPillFill
import com.example.ui.theme.GlassRowBorder
import com.example.ui.theme.GlassRowFill
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSubtitle
import com.example.ui.theme.ToBusThemeTokens
import kotlinx.coroutines.launch
import java.util.Locale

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
    val primaryAccent = ToBusThemeTokens.primaryAccent
    val secondaryAccent = ToBusThemeTokens.secondaryAccent
    val onPrimaryAccent = ToBusThemeTokens.onPrimaryAccent

    val clampedInit = initialMinuteOfDay.coerceIn(0, 1439)
    var selectedHour by remember(clampedInit) { mutableIntStateOf(clampedInit / 60) }
    var selectedMinute by remember(clampedInit) { mutableIntStateOf(clampedInit % 60) }

    val hourListState = rememberLazyListState(initialFirstVisibleItemIndex = selectedHour)
    val minuteListState = rememberLazyListState(initialFirstVisibleItemIndex = selectedMinute)
    val coroutineScope = rememberCoroutineScope()

    val currentHourIndex by remember {
        derivedStateOf {
            val idx = hourListState.firstVisibleItemIndex
            val offset = hourListState.firstVisibleItemScrollOffset
            (if (offset > 48) idx + 1 else idx).coerceIn(0, 23)
        }
    }
    val currentMinuteIndex by remember {
        derivedStateOf {
            val idx = minuteListState.firstVisibleItemIndex
            val offset = minuteListState.firstVisibleItemScrollOffset
            (if (offset > 48) idx + 1 else idx).coerceIn(0, 59)
        }
    }

    LaunchedEffect(currentHourIndex) { selectedHour = currentHourIndex }
    LaunchedEffect(currentMinuteIndex) { selectedMinute = currentMinuteIndex }

    GlassModalDialog(
        onDismissRequest = onDismiss,
        accentTint = secondaryAccent,
        maxWidth = 340.dp,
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
                WheelNumberColumn(
                    values = (0..23).toList(),
                    selectedValue = selectedHour,
                    listState = hourListState,
                    onClickValue = { target ->
                        selectedHour = target
                        coroutineScope.launch { hourListState.animateScrollToItem(target) }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("time_picker_hour_wheel"),
                )
                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = primaryAccent,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                WheelNumberColumn(
                    values = (0..59).toList(),
                    selectedValue = selectedMinute,
                    listState = minuteListState,
                    onClickValue = { target ->
                        selectedMinute = target
                        coroutineScope.launch { minuteListState.animateScrollToItem(target) }
                    },
                    modifier = Modifier
                        .weight(1f)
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
            listOf(0, 15, 30, 45).forEach { minPreset ->
                val isSelected = selectedMinute == minPreset
                val chipInt = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .glassInteractive(chipInt) {
                            selectedMinute = minPreset
                            coroutineScope.launch { minuteListState.animateScrollToItem(minPreset) }
                        }
                        .testTag("time_preset_min_$minPreset"),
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

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val cancelInt = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .glassInteractive(cancelInt, onClick = onDismiss)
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
                    .glassInteractive(confirmInt) {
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

@Composable
private fun WheelNumberColumn(
    values: List<Int>,
    selectedValue: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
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
            val scale by animateFloatAsState(
                targetValue = if (isCenter) 1.14f else 0.88f,
                animationSpec = tween(durationMillis = 140),
                label = "wheel_scale",
            )
            val alpha by animateFloatAsState(
                targetValue = if (isCenter) 1f else 0.42f,
                animationSpec = tween(durationMillis = 140),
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
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    },
                )
            }
        }
    }
}
