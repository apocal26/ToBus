// Post-crash banner and diagnostics dialog host shown above ToBusApp content after an unread crash.
package com.tobus.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tobus.core.tr
import com.tobus.data.diagnostics.CrashDiagnosticsStore
import com.tobus.data.diagnostics.CrashRecord
import com.tobus.ui.debug.CrashDiagnosticsDialog
import com.tobus.ui.debug.PostCrashAlertBanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BoxScope.ToBusPostCrashHost(
    unreadCrash: CrashRecord?,
    showCrashDiagnosticsDialog: Boolean,
    isReducedMotion: Boolean,
    appContext: Context,
    appScope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
    onOpenCrashDialog: () -> Unit,
    onDismissCrashDialog: () -> Unit,
) {
    // Non-blocking top banner on reopen right after a real uncaught JVM, native, ANR, or OOM crash
    val activeUnreadCrash = unreadCrash
    AnimatedVisibility(
        visible = activeUnreadCrash != null && !showCrashDiagnosticsDialog,
        enter = if (isReducedMotion) EnterTransition.None else fadeIn(tween(220)) + slideInVertically(tween(240)) { -it },
        exit = if (isReducedMotion) ExitTransition.None else fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it },
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (activeUnreadCrash != null) {
            PostCrashAlertBanner(
                record = activeUnreadCrash,
                onCopy = {
                    val reportText = CrashDiagnosticsStore.formatSingleCrashReport(activeUnreadCrash)
                    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("ToBus Crash Report", reportText))
                    appScope.launch {
                        withContext(Dispatchers.IO) {
                            CrashDiagnosticsStore.markAllRead(appContext)
                        }
                        snackbarHostState.showSnackbar(
                            tr(
                                "Report crash copiato negli appunti",
                                "Crash report copied to clipboard",
                            ),
                        )
                    }
                },
                onOpenDetails = {
                    onOpenCrashDialog()
                    appScope.launch(Dispatchers.IO) {
                        CrashDiagnosticsStore.markAllRead(appContext)
                    }
                },
                onDismiss = {
                    appScope.launch(Dispatchers.IO) {
                        CrashDiagnosticsStore.markAllRead(appContext)
                    }
                },
            )
        }
    }

    if (showCrashDiagnosticsDialog) {
        CrashDiagnosticsDialog(
            onDismiss = onDismissCrashDialog,
        )
    }
}
