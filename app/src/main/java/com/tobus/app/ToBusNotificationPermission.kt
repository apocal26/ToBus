// Notification permission request launcher and helpers used by ToBusApp.
package com.tobus.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.core.content.ContextCompat

internal data class NotificationPermissionActions(
    val ensureNotificationPermissionThen: (() -> Unit) -> Unit,
    val handleToggleNotifyFavoriteAlerts: (Boolean) -> Unit,
)

@Composable
internal fun rememberNotificationPermissionActions(
    appContext: Context,
    pendingNotificationActionState: MutableState<(() -> Unit)?>,
    onSetNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onNotificationPermissionDenied: () -> Unit,
): NotificationPermissionActions {
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingNotificationActionState.value
        pendingNotificationActionState.value = null
        if (granted) {
            if (action != null) {
                action()
            } else {
                onSetNotifyFavoriteLineAlerts(true)
            }
        } else {
            onNotificationPermissionDenied()
        }
    }

    val ensureNotificationPermissionThen: (() -> Unit) -> Unit = { onGranted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationActionState.value = onGranted
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onGranted()
        }
    }

    val handleToggleNotifyFavoriteAlerts: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            onSetNotifyFavoriteLineAlerts(false)
        } else {
            ensureNotificationPermissionThen { onSetNotifyFavoriteLineAlerts(true) }
        }
    }

    return NotificationPermissionActions(
        ensureNotificationPermissionThen = ensureNotificationPermissionThen,
        handleToggleNotifyFavoriteAlerts = handleToggleNotifyFavoriteAlerts,
    )
}
