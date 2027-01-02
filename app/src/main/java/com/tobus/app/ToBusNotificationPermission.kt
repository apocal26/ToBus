// Notification permission request launcher and helpers used by ToBusApp.
package com.tobus.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import java.util.concurrent.atomic.AtomicReference

internal data class NotificationPermissionActions(
    val ensureNotificationPermissionThen: (() -> Unit) -> Unit,
    val handleToggleNotifyFavoriteAlerts: (Boolean) -> Unit,
)

/**
 * Does what the user had asked for before Android showed its question. Nothing left to do (the system closed the app
 * meanwhile) means nothing is done: it used to turn on the notices of the favourite lines, never asked for.
 */
internal fun onNotificationPermissionResult(
    granted: Boolean,
    pendingAction: AtomicReference<(() -> Unit)?>,
    onDenied: () -> Unit,
) {
    val action = pendingAction.getAndSet(null)
    if (granted) action?.invoke() else onDenied()
}

/** [pendingAction] belongs to the ViewModel, so it must use the ViewModel only and nothing of the screen. */
@Composable
internal fun rememberNotificationPermissionActions(
    appContext: Context,
    pendingAction: AtomicReference<(() -> Unit)?>,
    onSetNotifyFavoriteLineAlerts: (Boolean) -> Unit,
    onNotificationPermissionDenied: () -> Unit,
): NotificationPermissionActions {
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onNotificationPermissionResult(granted, pendingAction, onNotificationPermissionDenied)
    }

    val ensureNotificationPermissionThen: (() -> Unit) -> Unit = { onGranted ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingAction.set(onGranted)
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
