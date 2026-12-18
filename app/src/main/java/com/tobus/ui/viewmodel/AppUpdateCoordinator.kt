package com.tobus.ui.viewmodel

import android.content.Context
import com.tobus.data.model.tr
import com.tobus.data.network.AppUpdateChecker
import com.tobus.data.network.AppUpdateDownloader
import com.tobus.data.network.UpdateCheckResult
import com.tobus.data.network.UpdateInstallState
import com.tobus.data.preferences.ToBusPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates GitHub Releases update checks and the ABI-safe in-app APK download/install state
 * machine for [ToBusViewModel].
 */
internal class AppUpdateCoordinator(
    private val appContext: Context,
    private val preferences: ToBusPreferences,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ToBusUiState>,
    private val suppressAutoPromptThisSession: Boolean = false,
) {
    private var updateDownloadJob: Job? = null
    private var installLaunchSeq: Long = 0L

    /**
     * Cleans up any previously downloaded update APKs and runs the throttled once-per-24h
     * GitHub Releases check after cold boot settles (suppressed during the first onboarding session).
     */
    fun scheduleStartupCheck() {
        scope.launch(Dispatchers.IO) {
            AppUpdateDownloader.cleanupOldUpdates(appContext)
            if (suppressAutoPromptThisSession) return@launch
            delay(4_500L)
            val result = AppUpdateChecker.checkForUpdate(preferences = preferences, force = false)
            if (result is UpdateCheckResult.Available) {
                uiState.update { state ->
                    state.copy(
                        availableUpdate = result.info,
                        isUpdateDialogOpen = state.isUpdateDialogOpen,
                    )
                }
            }
        }
    }

    fun checkForUpdatesManually() {
        if (uiState.value.isCheckingUpdate) return
        scope.launch {
            uiState.update { it.copy(isCheckingUpdate = true) }
            try {
                val result = AppUpdateChecker.checkForUpdate(preferences = preferences, force = true)
                uiState.update { state ->
                    when (result) {
                        is UpdateCheckResult.Available -> state.copy(
                            isCheckingUpdate = false,
                            availableUpdate = result.info,
                            isUpdateDialogOpen = true,
                        )
                        UpdateCheckResult.UpToDate -> state.copy(
                            isCheckingUpdate = false,
                            statusToast = tr(
                                "ToBus è già aggiornata all'ultima versione",
                                "ToBus is already up to date",
                            ),
                        )
                        UpdateCheckResult.RepoNotConfigured -> state.copy(
                            isCheckingUpdate = false,
                            statusToast = tr(
                                "Imposta prima il repository GitHub",
                                "Set up the GitHub repository first",
                            ),
                        )
                        UpdateCheckResult.Throttled -> state.copy(isCheckingUpdate = false)
                        is UpdateCheckResult.Error -> state.copy(
                            isCheckingUpdate = false,
                            statusToast = tr(
                                "Controllo aggiornamenti non riuscito (${result.message})",
                                "Update check failed (${result.message})",
                            ),
                        )
                    }
                }
            } finally {
                if (uiState.value.isCheckingUpdate) {
                    uiState.update { it.copy(isCheckingUpdate = false) }
                }
            }
        }
    }

    fun startInAppUpdateDownload() {
        val update = uiState.value.availableUpdate ?: return
        if (update.apkDownloadUrl.isNullOrBlank()) return
        if (uiState.value.updateInstallState is UpdateInstallState.Downloading) return

        val previousJob = updateDownloadJob
        uiState.update {
            it.copy(updateInstallState = UpdateInstallState.Downloading(bytesDownloaded = 0L, totalBytes = -1L))
        }
        updateDownloadJob = scope.launch {
            previousJob?.cancelAndJoin()
            val result = AppUpdateDownloader.downloadApk(
                context = appContext,
                update = update,
                onProgress = { downloaded, total ->
                    uiState.update { state ->
                        if (state.updateInstallState is UpdateInstallState.Downloading) {
                            state.copy(
                                updateInstallState = UpdateInstallState.Downloading(
                                    bytesDownloaded = downloaded,
                                    totalBytes = total,
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
            result.fold(
                onSuccess = { apkFile ->
                    val nextState = if (AppUpdateDownloader.canInstallPackages(appContext)) {
                        installLaunchSeq++
                        UpdateInstallState.ReadyToInstall(
                            apkFilePath = apkFile.absolutePath,
                            launchSeq = installLaunchSeq,
                        )
                    } else {
                        UpdateInstallState.NeedsInstallPermission(apkFilePath = apkFile.absolutePath)
                    }
                    uiState.update { it.copy(updateInstallState = nextState) }
                },
                onFailure = { err ->
                    uiState.update {
                        it.copy(
                            updateInstallState = UpdateInstallState.Error(
                                err.message ?: tr("Download non riuscito", "Download failed"),
                            ),
                        )
                    }
                },
            )
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        scope.launch(Dispatchers.IO) {
            AppUpdateDownloader.cleanupOldUpdates(appContext)
        }
        uiState.update { it.copy(updateInstallState = UpdateInstallState.Idle) }
    }

    fun onInstallPermissionReturned() {
        val current = uiState.value.updateInstallState
        val path = when (current) {
            is UpdateInstallState.NeedsInstallPermission -> current.apkFilePath
            is UpdateInstallState.ReadyToInstall -> current.apkFilePath
            else -> return
        }
        scope.launch(Dispatchers.IO) {
            val exists = File(path).exists()
            if (!exists) {
                uiState.update {
                    it.copy(
                        updateInstallState = UpdateInstallState.Error(
                            tr("File APK non trovato, riprova il download", "APK file not found, retry download"),
                        ),
                    )
                }
                return@launch
            }
            if (AppUpdateDownloader.canInstallPackages(appContext)) {
                installLaunchSeq++
                uiState.update {
                    it.copy(
                        updateInstallState = UpdateInstallState.ReadyToInstall(
                            apkFilePath = path,
                            launchSeq = installLaunchSeq,
                        ),
                    )
                }
            }
        }
    }

    fun retriggerReadyApkInstall() {
        val current = uiState.value.updateInstallState
        val path = when (current) {
            is UpdateInstallState.ReadyToInstall -> current.apkFilePath
            is UpdateInstallState.NeedsInstallPermission -> current.apkFilePath
            else -> return
        }
        scope.launch(Dispatchers.IO) {
            val exists = File(path).exists()
            if (!exists) {
                withContext(Dispatchers.Main.immediate) {
                    startInAppUpdateDownload()
                }
                return@launch
            }
            if (AppUpdateDownloader.canInstallPackages(appContext)) {
                installLaunchSeq++
                uiState.update {
                    it.copy(
                        updateInstallState = UpdateInstallState.ReadyToInstall(
                            apkFilePath = path,
                            launchSeq = installLaunchSeq,
                        ),
                    )
                }
            } else {
                uiState.update {
                    it.copy(updateInstallState = UpdateInstallState.NeedsInstallPermission(apkFilePath = path))
                }
            }
        }
    }

    fun reportInstallLaunchError(message: String) {
        val clean = message.trim().ifEmpty {
            tr("Impossibile avviare l'installer APK", "Unable to launch APK installer")
        }
        uiState.update {
            it.copy(updateInstallState = UpdateInstallState.Error(clean))
        }
    }

    fun openUpdateDialog() {
        uiState.update { state ->
            if (state.availableUpdate != null) {
                state.copy(isUpdateDialogOpen = true)
            } else {
                state
            }
        }
    }

    fun dismissUpdateDialog() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        val wasInstalling = uiState.value.updateInstallState is UpdateInstallState.ReadyToInstall
        if (!wasInstalling) {
            scope.launch(Dispatchers.IO) {
                AppUpdateDownloader.cleanupOldUpdates(appContext)
            }
        }
        uiState.update {
            it.copy(
                availableUpdate = null,
                isUpdateDialogOpen = false,
                updateInstallState = UpdateInstallState.Idle,
            )
        }
    }

    fun ignoreCurrentUpdateVersion() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        scope.launch(Dispatchers.IO) {
            AppUpdateDownloader.cleanupOldUpdates(appContext)
        }
        val tag = uiState.value.availableUpdate?.tagName
        if (!tag.isNullOrBlank()) {
            preferences.setDismissedUpdateTag(tag)
        }
        uiState.update {
            it.copy(
                availableUpdate = null,
                isUpdateDialogOpen = false,
                updateInstallState = UpdateInstallState.Idle,
            )
        }
    }

    fun saveGithubRepoSlug(slug: String) {
        preferences.setGithubRepo(slug)
        preferences.setLastUpdateCheckMillis(0L)
        val effectiveRepo = preferences.getGithubRepo()
        uiState.update {
            it.copy(
                githubRepoSlug = effectiveRepo,
                statusToast = if (slug.isBlank()) {
                    tr("Repository ripristinato: $effectiveRepo", "Repository reset: $effectiveRepo")
                } else {
                    tr("Repository salvato: $effectiveRepo", "Repository saved: $effectiveRepo")
                },
            )
        }
        if (effectiveRepo.isNotBlank()) {
            checkForUpdatesManually()
        }
    }
}
