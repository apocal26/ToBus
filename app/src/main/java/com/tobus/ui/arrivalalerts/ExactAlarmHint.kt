package com.tobus.ui.arrivalalerts

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tobus.core.tr
import com.tobus.notifications.StopArrivalAlertScheduler
import com.tobus.notifications.StopArrivalLiveNotifier
import com.tobus.notifications.StopArrivalLiveTrackingService
import com.tobus.ui.glass.glassInteractive
import com.tobus.ui.icons.ToBusIcons
import com.tobus.ui.theme.TextSubtitle
import com.tobus.ui.theme.ToBusThemeTokens

/** Whether Android lets the app wake up on the minute. Read again on the way back from the system settings. */
@Composable
internal fun rememberCanScheduleExactAlarms(): State<Boolean> {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val canSchedule = remember { mutableStateOf(StopArrivalLiveNotifier.canScheduleExactAlarms(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = StopArrivalLiveNotifier.canScheduleExactAlarms(context)
                if (now != canSchedule.value) {
                    canSchedule.value = now
                    if (now) {
                        StopArrivalLiveTrackingService.resetBackgroundStartThrottle()
                        StopArrivalAlertScheduler.syncSchedule(context)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return canSchedule
}

/**
 * One line in the quick alert, only while the permission is missing. The introduction asked for it before anyone knew why
 * (until 31/12/2026); here it is about the alert being made. The alert works without it too, only less on time.
 */
@Composable
internal fun ExactAlarmHint(modifier: Modifier = Modifier) {
    val canSchedule by rememberCanScheduleExactAlarms()
    if (canSchedule || !StopArrivalLiveNotifier.needsExactAlarmPermission()) return
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .glassInteractive(interactionSource = interaction, enableHoverScale = false) {
                runCatching { context.startActivity(StopArrivalLiveNotifier.buildExactAlarmSettingsIntent(context)) }
            }
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag("quick_alert_exact_alarm_hint"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = ToBusIcons.Schedule,
            contentDescription = null,
            tint = ToBusThemeTokens.secondaryAccent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        // Side by side with large text the sentence was four words high and lost its end
        val isLargeText = LocalDensity.current.fontScale >= 1.4f
        val action = @Composable {
            Text(
                text = tr("Rendi puntuale", "Make it on time"),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ToBusThemeTokens.secondaryAccent,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tr("A schermo spento può arrivare in ritardo", "It may come late with the screen off"),
                style = MaterialTheme.typography.bodySmall,
                color = TextSubtitle,
            )
            if (isLargeText) action()
        }
        if (!isLargeText) {
            Spacer(modifier = Modifier.width(10.dp))
            action()
        }
    }
}
