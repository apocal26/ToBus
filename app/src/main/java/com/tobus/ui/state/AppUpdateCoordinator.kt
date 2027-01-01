package com.tobus.ui.state

import com.tobus.data.preferences.getGithubRepo
import com.tobus.data.preferences.setDismissedUpdateTag
import com.tobus.data.preferences.setGithubRepo
import com.tobus.data.preferences.setLastUpdateCheckMillis
import android.content.Context
import com.tobus.BuildConfig
import com.tobus.core.tr
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.update.AppUpdateChecker
import com.tobus.data.update.AppUpdateDownloader
import com.tobus.data.update.UpdateCheckResult
import com.tobus.data.update.UpdateInstallState
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private var cancellingDownloadJob: Job? = null
    private var cleanupJob: Job? = null
    private val installLaunchSeq = AtomicLong(0L)

    private fun scheduleCleanup(awaitJob: Job? = updateDownloadJob): Job {
        val prevCleanup = cleanupJob
        val job = scope.launch(Dispatchers.IO) {
            prevCleanup?.cancelAndJoin()
            awaitJob?.join()
            AppUpdateDownloader.cleanupOldUpdates(appContext)
        }
        cleanupJob = job
        return job
    }

    /**
     * Cleans up any previously downloaded update APKs and runs the throttled once-per-24h
     * GitHub Releases check after cold boot settles (suppressed during the first onboarding session).
     */
    fun scheduleStartupCheck() {
        if (BuildConfig.IS_PLAY_STORE) return
        scheduleCleanup(awaitJob = null)
        if (suppressAutoPromptThisSession) return
        scope.launch(Dispatchers.IO) {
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
        if (BuildConfig.IS_PLAY_STORE) return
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

        val previousJob = updateDownloadJob ?: cancellingDownloadJob
        val previousCleanup = cleanupJob
        cancellingDownloadJob = null
        uiState.update {
            it.copy(updateInstallState = UpdateInstallState.Downloading(bytesDownloaded = 0L, totalBytes = -1L))
        }
        updateDownloadJob = scope.launch {
            previousJob?.cancelAndJoin()
            previousCleanup?.cancelAndJoin()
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
                        val seq = installLaunchSeq.incrementAndGet()
                        UpdateInstallState.ReadyToInstall(
                            apkFilePath = apkFile.absolutePath,
                            launchSeq = seq,
                        )
                    } else {
                        UpdateInstallState.NeedsInstallPermission(apkFilePath = apkFile.absolutePath)
                    }
                    uiState.update { state ->
                        if (state.updateInstallState is UpdateInstallState.Downloading) {
                            state.copy(updateInstallState = nextState)
                        } else {
                            state
                        }
                    }
                },
                onFailure = { err ->
                    uiState.update { state ->
                        if (state.updateInstallState is UpdateInstallState.Downloading) {
                            state.copy(
                                updateInstallState = UpdateInstallState.Error(
                                    err.message ?: tr("Download non riuscito", "Download failed"),
                                ),
                            )
                        } else {
                            state
                        }
                    }
                },
            )
        }
    }

    fun cancelUpdateDownload() {
        val cancelledJob = updateDownloadJob
        cancelledJob?.cancel()
        cancellingDownloadJob = cancelledJob
        updateDownloadJob = null
        scheduleCleanup(awaitJob = cancelledJob)
        uiState.update { it.copy(updateInstallState = UpdateInstallState.Idle) }
    }

    private fun currentApkPath(state: UpdateInstallState): String? = when (state) {
        is UpdateInstallState.NeedsInstallPermission -> state.apkFilePath
        is UpdateInstallState.ReadyToInstall -> state.apkFilePath
        else -> null
    }

    fun onInstallPermissionReturned() {
        val path = currentApkPath(uiState.value.updateInstallState) ?: return
        scope.launch(Dispatchers.IO) {
            val exists = File(path).exists()
            if (!exists) {
                uiState.update { state ->
                    if (currentApkPath(state.updateInstallState) != path) {
                        state
                    } else {
                        state.copy(
                            updateInstallState = UpdateInstallState.Error(
                                tr("File APK non trovato, riprova il download", "APK file not found, retry download"),
                            ),
                        )
                    }
                }
                return@launch
            }
            if (AppUpdateDownloader.canInstallPackages(appContext)) {
                uiState.update { state ->
                    if (currentApkPath(state.updateInstallState) != path) {
                        state
                    } else {
                        val seq = installLaunchSeq.incrementAndGet()
                        state.copy(
                            updateInstallState = UpdateInstallState.ReadyToInstall(
                                apkFilePath = path,
                                launchSeq = seq,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun retriggerReadyApkInstall() {
        val path = currentApkPath(uiState.value.updateInstallState) ?: return
        scope.launch(Dispatchers.IO) {
            val exists = File(path).exists()
            if (!exists) {
                withContext(Dispatchers.Main.immediate) {
                    if (currentApkPath(uiState.value.updateInstallState) == path) {
                        startInAppUpdateDownload()
                    }
                }
                return@launch
            }
            if (AppUpdateDownloader.canInstallPackages(appContext)) {
                uiState.update { state ->
                    if (currentApkPath(state.updateInstallState) != path) {
                        state
                    } else {
                        val seq = installLaunchSeq.incrementAndGet()
                        state.copy(
                            updateInstallState = UpdateInstallState.ReadyToInstall(
                                apkFilePath = path,
                                launchSeq = seq,
                            ),
                        )
                    }
                }
            } else {
                uiState.update { state ->
                    if (currentApkPath(state.updateInstallState) != path) {
                        state
                    } else {
                        state.copy(updateInstallState = UpdateInstallState.NeedsInstallPermission(apkFilePath = path))
                    }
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
        val cancelledJob = updateDownloadJob
        cancelledJob?.cancel()
        updateDownloadJob = null
        val wasInstalling = uiState.value.updateInstallState is UpdateInstallState.ReadyToInstall
        if (!wasInstalling) {
            scheduleCleanup(awaitJob = cancelledJob)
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
        val cancelledJob = updateDownloadJob
        cancelledJob?.cancel()
        updateDownloadJob = null
        scheduleCleanup(awaitJob = cancelledJob)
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
