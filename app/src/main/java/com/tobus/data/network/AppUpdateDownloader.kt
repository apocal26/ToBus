package com.tobus.data.network

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.tobus.data.model.tr
import com.tobus.util.awaitResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

@androidx.compose.runtime.Immutable
sealed interface UpdateInstallState {
    data object Idle : UpdateInstallState

    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : UpdateInstallState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
    }

    data class ReadyToInstall(
        val apkFilePath: String,
        val launchSeq: Long,
    ) : UpdateInstallState

    data class NeedsInstallPermission(
        val apkFilePath: String,
    ) : UpdateInstallState

    data class Error(
        val message: String,
    ) : UpdateInstallState
}

/**
 * In-app streaming APK downloader & Android PackageInstaller launcher:
 * - Downloads verified GitHub release APKs directly into `cacheDir/apk_updates/` (zero storage permissions).
 * - Validates HTTPS GitHub/CDN host (including redirect targets), Content-Length, and ZIP/APK magic bytes (`PK\x03\x04`).
 * - Launches the standard Android system installer prompt via `FileProvider` with `FLAG_GRANT_READ_URI_PERMISSION`.
 * - Automatically deletes downloaded APK files on package replacement (`ACTION_MY_PACKAGE_REPLACED`), startup, cancel, or retry.
 */
object AppUpdateDownloader {
    private const val TAG = "AppUpdateDownloader"
    private const val UPDATES_DIR_NAME = "apk_updates"
    private const val MIN_VALID_APK_BYTES = 100L * 1024L
    private const val BUFFER_SIZE = 32 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 120L

    private val downloadClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    fun updatesDir(context: Context): File =
        File(context.applicationContext.cacheDir, UPDATES_DIR_NAME)

    /**
     * Deletes any cached `.apk` or partial `.part` update files so installed APKs never waste storage.
     */
    fun cleanupOldUpdates(context: Context): Int {
        val dir = updatesDir(context)
        if (!dir.exists() || !dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile && runCatching { file.delete() }.getOrDefault(false)) {
                removed++
            }
        }
        return removed
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun isAllowedDownloadHost(host: String?): Boolean {
        val lower = host?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (lower.isEmpty()) return false
        return lower == "github.com" ||
            lower == "objects.githubusercontent.com" ||
            lower == "release-assets.githubusercontent.com"
    }

    private fun isTrustedRedirectChain(response: Response): Boolean {
        var hop: Response? = response
        var hops = 0
        while (hop != null && hops < 22) {
            val url = hop.request.url
            if (!url.isHttps || !isAllowedDownloadHost(url.host)) {
                return false
            }
            hop = hop.priorResponse
            hops++
        }
        return hop == null && hops > 0
    }

    internal fun sanitizeApkFileName(tagName: String): String {
        val safeTag = tagName.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "latest" }
        return "ToBus-$safeTag.apk"
    }

    /**
     * Staging filename used after download finishes and before promoting to the final APK path.
     * MUST end with lowercase `.apk`: Android's `PackageManager.getPackageArchiveInfo`
     * (`ApkLiteParseUtils.isApkPath`) rejects non-`.apk` paths (such as `.apk.part`) and returns `null`.
     */
    internal fun stagingApkFileName(finalApkName: String): String {
        val base = finalApkName.removeSuffix(".apk")
        return "$base.verify.apk"
    }

    internal fun hasValidApkHeader(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            val header = ByteArray(4)
            file.inputStream().use { input ->
                if (input.read(header) != 4) return false
            }
            header[0] == 0x50.toByte() && // 'P'
                header[1] == 0x4B.toByte() && // 'K'
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()
        }.getOrDefault(false)
    }

    internal fun matchesExpectedPackageName(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile || !apkFile.name.endsWith(".apk")) return false
        val pm = context.applicationContext.packageManager
        val sigFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(sigFlag.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, sigFlag)
            }
        }.getOrNull()
        if (archiveInfo == null) {
            Log.w(TAG, "getPackageArchiveInfo returned null for ${apkFile.name}")
            return false
        }
        if (archiveInfo.packageName != context.packageName) {
            Log.w(TAG, "Package mismatch: expected=${context.packageName}, got=${archiveInfo.packageName}")
            return false
        }

        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(sigFlag.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, sigFlag)
            }
        }.getOrNull() ?: return false

        val archiveVersionCode = extractLongVersionCode(archiveInfo)
        val installedVersionCode = extractLongVersionCode(installedInfo)
        if (archiveVersionCode < installedVersionCode) {
            Log.w(TAG, "Rejecting APK downgrade: archive=$archiveVersionCode < installed=$installedVersionCode")
            return false
        }

        val archiveSigners = extractSigningCertSha256(archiveInfo)
        val installedSigners = extractSigningCertSha256(installedInfo)
        if (archiveSigners.isEmpty() || installedSigners.isEmpty()) {
            Log.w(TAG, "Unable to verify APK signing certificates")
            return false
        }
        val archiveHistory = extractSigningHistorySha256(archiveInfo)
        val installedHistory = extractSigningHistorySha256(installedInfo)
        val signatureMatches = archiveSigners == installedSigners ||
            (archiveSigners.size == 1 && archiveSigners.first() in installedHistory) ||
            (installedSigners.size == 1 && installedSigners.first() in archiveHistory)
        if (!signatureMatches) {
            Log.w(TAG, "Rejecting APK with mismatched signing certificate")
            return false
        }
        return true
    }

    private fun extractLongVersionCode(info: android.content.pm.PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun extractSigningCertSha256(info: android.content.pm.PackageInfo): Set<String> {
        val rawCerts: Array<android.content.pm.Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return rawCerts.orEmpty().mapTo(LinkedHashSet()) { sig -> sha256Hex(sig.toByteArray()) }
    }

    private fun extractSigningHistorySha256(info: android.content.pm.PackageInfo): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return extractSigningCertSha256(info)
        val history = info.signingInfo?.signingCertificateHistory ?: return extractSigningCertSha256(info)
        return history.mapTo(LinkedHashSet()) { sig -> sha256Hex(sig.toByteArray()) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.ROOT, "%02x", b))
        }
        return sb.toString()
    }

    suspend fun downloadApk(
        context: Context,
        update: AppUpdateInfo,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val apkUrl = update.apkDownloadUrl?.trim()
        if (apkUrl.isNullOrEmpty() || !AppUpdateChecker.isTrustedGithubUrl(apkUrl)) {
            return@withContext Result.failure(IOException(tr("Link APK GitHub non valido", "Invalid GitHub APK link")))
        }

        val dir = updatesDir(context).apply { mkdirs() }
        // Remove any previous cached APK or partial file before downloading the new release
        cleanupOldUpdates(context)

        val finalFile = File(dir, sanitizeApkFileName(update.tagName))
        val attemptToken = java.util.UUID.randomUUID().toString().take(8)
        val partFile = File(dir, "${finalFile.name}-$attemptToken.part")
        val stagingApkFile = File(dir, stagingApkFileName("${finalFile.name}-$attemptToken"))

        val request = Request.Builder()
            .url(apkUrl)
            .header("Accept", "application/octet-stream, */*")
            .header("User-Agent", "ToBusTorino-Updater")
            .build()

        val call = downloadClient.newCall(request)
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { call.cancel() }
            }
        }
        try {
            call.awaitResponse().use { response ->
                currentCoroutineContext().ensureActive()

                if (!isTrustedRedirectChain(response)) {
                    return@withContext Result.failure(IOException(tr("Host di download non autorizzato", "Unauthorized download host")))
                }
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException(tr("Download non riuscito (HTTP ${response.code})", "Download failed (HTTP ${response.code})")),
                    )
                }

                val body = response.body
                    ?: return@withContext Result.failure(IOException(tr("Risposta vuota dal server", "Empty server response")))
                val totalBytes = body.contentLength()
                var downloaded = 0L
                var lastEmitMillis = 0L

                onProgress(0L, totalBytes)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read > 0) {
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitMillis >= PROGRESS_EMIT_INTERVAL_MS ||
                                    (totalBytes > 0L && downloaded >= totalBytes)
                                ) {
                                    lastEmitMillis = now
                                    onProgress(downloaded, totalBytes)
                                }
                            }
                        }
                        output.fd.sync()
                    }
                }

                if (totalBytes > 0L && downloaded != totalBytes) {
                    partFile.delete()
                    return@withContext Result.failure(IOException(tr("Download incompleto, riprova", "Incomplete download, please retry")))
                }
                val expectedSize = update.selectedApkSizeBytes
                if (expectedSize != null && expectedSize > 0L && partFile.length() != expectedSize) {
                    partFile.delete()
                    return@withContext Result.failure(
                        IOException(tr("Dimensione APK non corrispondente alla release", "APK size does not match release metadata")),
                    )
                }
                if (partFile.length() < MIN_VALID_APK_BYTES || !hasValidApkHeader(partFile)) {
                    partFile.delete()
                    return@withContext Result.failure(IOException(tr("File APK non valido o danneggiato", "Invalid or corrupted APK file")))
                }

                // Android's PackageManager.getPackageArchiveInfo requires a `.apk` suffix
                // (ApkLiteParseUtils.isApkPath) — move `.part` to `.verify.apk` before verifying.
                if (stagingApkFile.exists()) stagingApkFile.delete()
                if (!partFile.renameTo(stagingApkFile)) {
                    partFile.copyTo(stagingApkFile, overwrite = true)
                    partFile.delete()
                }
                if (!matchesExpectedPackageName(context, stagingApkFile)) {
                    stagingApkFile.delete()
                    return@withContext Result.failure(
                        IOException(tr("L'APK scaricato non corrisponde a questa app", "Downloaded APK does not match this app")),
                    )
                }

                if (finalFile.exists()) finalFile.delete()
                if (!stagingApkFile.renameTo(finalFile)) {
                    stagingApkFile.copyTo(finalFile, overwrite = true)
                    stagingApkFile.delete()
                }
                onProgress(finalFile.length(), finalFile.length())
                Result.success(finalFile)
            }
        } catch (e: CancellationException) {
            call.cancel()
            runCatching { partFile.delete() }
            runCatching { stagingApkFile.delete() }
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "APK download failed: ${e.message}")
            runCatching { partFile.delete() }
            runCatching { stagingApkFile.delete() }
            Result.failure(IOException(downloadErrorMessage(e), e))
        } finally {
            cancelHandle.dispose()
        }
    }

    /**
     * Message shown when the download stops halfway. System exceptions carry technical English text
     * ("Software caused connection abort"), so only the two cases the user can act on are told apart:
     * full storage and connection problems.
     */
    internal fun downloadErrorMessage(error: Throwable): String {
        val storageFull = generateSequence(error) { it.cause }.take(5).any {
            it.message?.contains("ENOSPC") == true || it.message?.contains("No space left") == true
        }
        return when {
            storageFull -> tr("Spazio insufficiente sul telefono", "Not enough storage on the phone")
            error is IOException -> tr("Connessione interrotta, riprova", "Connection lost, please retry")
            else -> tr("Errore durante il download", "Download error")
        }
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.ITALY, "%.0f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.ITALY, "%.1f MB", mb)
    }
}
