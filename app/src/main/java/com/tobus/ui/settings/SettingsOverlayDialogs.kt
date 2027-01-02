// Modal dialogs and full-screen overlays hosted by SettingsScreen.
package com.tobus.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import com.tobus.data.preferences.ToBusConfigBackup
import com.tobus.ui.debug.BugReportDialog
import com.tobus.ui.debug.HiddenDebugMenuDialog
import com.tobus.ui.onboarding.SettingsPassEasterEggOverlay
import com.tobus.ui.state.ToBusUiState

@Composable
@NonRestartableComposable
internal fun SettingsOverlayDialogs(
    uiState: ToBusUiState,
    showHiddenDebugDialog: Boolean,
    onDismissHiddenDebugDialog: () -> Unit,
    onDebugStateChanged: (Boolean) -> Unit,
    onSaveGithubRepo: (String) -> Unit,
    onBetaUpdatesToggled: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
    showBugReportDialog: Boolean,
    onDismissBugReportDialog: () -> Unit,
    showCreditsDialog: Boolean,
    onDismissCreditsDialog: () -> Unit,
    showPassEasterEgg: Boolean,
    onDismissPassEasterEgg: () -> Unit,
    pendingImportBackup: ToBusConfigBackup?,
    onConfirmImportBackup: (ToBusConfigBackup) -> Unit,
    onDismissImportBackup: () -> Unit,
) {
    if (showHiddenDebugDialog) {
        HiddenDebugMenuDialog(
            uiState = uiState,
            onDebugStateChanged = onDebugStateChanged,
            onSaveGithubRepo = onSaveGithubRepo,
            onBetaUpdatesToggled = onBetaUpdatesToggled,
            onReplayOnboarding = {
                onDismissHiddenDebugDialog()
                onReplayOnboarding()
            },
            onDismiss = onDismissHiddenDebugDialog,
        )
    }

    if (showBugReportDialog) {
        BugReportDialog(
            uiState = uiState,
            onDismiss = onDismissBugReportDialog,
        )
    }

    if (showCreditsDialog) {
        CreditsAndLicensesDialog(
            githubRepoSlug = uiState.githubRepoSlug,
            onDismiss = onDismissCreditsDialog,
        )
    }

    if (showPassEasterEgg) {
        SettingsPassEasterEggOverlay(
            uiState = uiState,
            onDismiss = onDismissPassEasterEgg,
        )
    }

    pendingImportBackup?.let { backupToRestore ->
        ConfigBackupImportDialog(
            summary = backupToRestore.summary,
            onConfirm = {
                onDismissImportBackup()
                onConfirmImportBackup(backupToRestore)
            },
            onDismiss = onDismissImportBackup,
        )
    }
}
