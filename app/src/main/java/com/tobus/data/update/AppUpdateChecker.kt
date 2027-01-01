package com.tobus.data.update

import com.tobus.data.preferences.getDismissedUpdateTag
import com.tobus.data.preferences.getGithubRepo
import com.tobus.data.preferences.getLastUpdateCheckMillis
import com.tobus.data.preferences.isIncludeBetaUpdatesEnabled
import com.tobus.data.preferences.setLastUpdateCheckMillis
import android.os.Build
import android.util.Log
import com.tobus.BuildConfig
import com.tobus.core.MinimalJsonParser
import com.tobus.core.MinimalJsonParser.optArray
import com.tobus.core.MinimalJsonParser.optBoolean
import com.tobus.core.MinimalJsonParser.optLong
import com.tobus.core.MinimalJsonParser.optString
import com.tobus.core.awaitResponse
import com.tobus.core.tr
import com.tobus.data.preferences.ToBusPreferences
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class AppUpdateInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val selectedApkAbi: String? = null,
    val selectedApkSizeBytes: Long? = null,
) {
    /** Direct APK asset link when available, otherwise the GitHub Release page. */
    val preferredOpenUrl: String
        get() = apkDownloadUrl ?: releasePageUrl
}

internal data class ReleaseAssetCandidate(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
)

internal data class SelectedApkAsset(
    val downloadUrl: String,
    val abiLabel: String?,
    val sizeBytes: Long?,
)

sealed interface UpdateCheckResult {
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data object Throttled : UpdateCheckResult
    data object RepoNotConfigured : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Feather-light GitHub Releases update checker designed for low-end devices:
 * - Zero background services, WorkManager, or periodic timers.
 * - Strict 24-hour throttle persisted in SharedPreferences (returns in < 0.1 ms when already checked today).
 * - Single tiny (~2 KB) GET to `api.github.com/repos/{owner}/{repo}/releases/latest` on `Dispatchers.IO`.
 * - Deterministic ABI-aware APK selection matching [Build.SUPPORTED_ABIS] with automatic fallback to
 *   a universal APK (and safe release-page fallback if no compatible APK exists for this CPU).
 * - Pairs with [AppUpdateDownloader] for verified HTTPS in-app APK download via `FileProvider`
 *   and system `PackageInstaller` confirmation.
 */
object AppUpdateChecker {
    private const val TAG = "AppUpdateChecker"
    internal const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

    private val client: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun checkForUpdate(
        preferences: ToBusPreferences,
        force: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        currentVersionName: String = BuildConfig.VERSION_NAME,
        httpClient: OkHttpClient = client,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(preferences.getGithubRepo())
            ?: return@withContext UpdateCheckResult.RepoNotConfigured

        if (!force) {
            val lastCheck = preferences.getLastUpdateCheckMillis()
            if (isThrottled(lastCheck, nowMillis, CHECK_INTERVAL_MS)) {
                return@withContext UpdateCheckResult.Throttled
            }
        }

        val includePrereleases = preferences.isIncludeBetaUpdatesEnabled()
        val url = "https://api.github.com/repos/$repoSlug/releases?per_page=20"
        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ToBusTorino/${currentVersionName}")
                .build()

            val info = httpClient.newCall(request).awaitResponse().use { resp ->
                if (resp.code == 404) {
                    // Repo has no published releases yet; record check so we don't retry until tomorrow
                    preferences.setLastUpdateCheckMillis(nowMillis)
                    return@withContext UpdateCheckResult.UpToDate
                }
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                if (!isValidJsonContainer(body)) {
                    return@withContext UpdateCheckResult.Error(
                        tr("risposta non valida da GitHub", "invalid response from GitHub"),
                    )
                }

                parseBestReleaseFromListJson(body, includePrereleases = includePrereleases)
                    ?: parseLatestReleaseJson(body, includePrereleases = includePrereleases)
            } ?: if (!includePrereleases) {
                // Fallback when the 20 most recent entries are all pre-releases: query /releases/latest
                val latestReq = Request.Builder()
                    .url("https://api.github.com/repos/$repoSlug/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "ToBusTorino/${currentVersionName}")
                    .build()
                httpClient.newCall(latestReq).awaitResponse().use { latestResp ->
                    if (latestResp.isSuccessful) {
                        val latestBody = latestResp.body?.string().orEmpty()
                        if (!isValidJsonContainer(latestBody)) {
                            return@withContext UpdateCheckResult.Error(
                                tr("risposta non valida da GitHub", "invalid response from GitHub"),
                            )
                        }
                        parseLatestReleaseJson(latestBody, includePrereleases = false)
                    } else if (latestResp.code == 404) {
                        null
                    } else {
                        return@withContext UpdateCheckResult.Error("GitHub HTTP ${latestResp.code}")
                    }
                }
            } else {
                null
            }
            preferences.setLastUpdateCheckMillis(nowMillis)
            if (info == null) return@withContext UpdateCheckResult.UpToDate

            if (!isRemoteNewer(currentVersionName, info.tagName)) {
                return@withContext UpdateCheckResult.UpToDate
            }
            if (!force) {
                val dismissed = preferences.getDismissedUpdateTag()
                if (!dismissed.isNullOrBlank() && dismissed.equals(info.tagName, ignoreCase = true)) {
                    return@withContext UpdateCheckResult.UpToDate
                }
            }
            UpdateCheckResult.Available(info)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.d(TAG, "Update check skipped: ${e.message}")
            // e.message is technical English from the system: it stays in the log, never on screen
            UpdateCheckResult.Error(tr("connessione non disponibile", "connection unavailable"))
        }
    }

    /**
     * True when [lastMillis] is less than [intervalMillis] ago.
     *
     * A last attempt "in the future" does not count: it was saved while the phone clock was ahead.
     * Without this check, once the clock is corrected the automatic action would stay blocked until
     * the wrong date is reached (days or months).
     */
    internal fun isThrottled(lastMillis: Long, nowMillis: Long, intervalMillis: Long): Boolean =
        lastMillis > 0L && (nowMillis - lastMillis) in 0L until intervalMillis

    private fun isValidJsonContainer(body: String): Boolean {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return false
        return when (trimmed[0]) {
            '[' -> MinimalJsonParser.parseArray(trimmed) != null
            '{' -> MinimalJsonParser.parseObject(trimmed) != null
            else -> false
        }
    }

    /**
     * Normalizes user input such as `https://github.com/user/ToBus`, `github.com/user/ToBus.git`,
     * or `user/ToBus` into a safe `owner/repo` slug, or returns `null` if invalid.
     */
    internal fun normalizeRepoSlug(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleaned = trimmed
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("github.com/")
            .removeSuffix("/")
            .removeSuffix(".git")
        val parts = cleaned.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1]
        val validRegex = Regex("^[A-Za-z0-9._-]+$")
        if (!validRegex.matches(owner) || !validRegex.matches(repo)) return null
        return "$owner/$repo"
    }

    private data class ParsedVersion(
        val numericParts: List<Int>,
        val suffixTokens: List<String>,
    ) {
        val hasSuffix: Boolean get() = suffixTokens.isNotEmpty()
    }

    /**
     * Compares semantic/dotted numeric versions and optional suffixes (e.g. `1.0.1` vs `v1.0.2`,
     * `1.0.1` vs `v1.0.2_beta_2`, `1.0.2_beta_1` vs `v1.0.2_beta_2`, `1.0.2_beta_2` vs `v1.0.2`).
     *
     * Note: GitHub pre-releases (`prerelease: true` / `draft: true`) are filtered out strictly
     * during release JSON parsing so this comparator only evaluates published releases.
     */
    internal fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
        return compareVersions(remoteTag, currentVersion) > 0
    }

    internal fun compareVersions(aRaw: String, bRaw: String): Int {
        val a = parseVersion(aRaw)
        val b = parseVersion(bRaw)
        if (a.numericParts.isEmpty() && b.numericParts.isEmpty()) return 0
        if (a.numericParts.isEmpty()) return -1
        if (b.numericParts.isEmpty()) return 1

        val maxLen = maxOf(a.numericParts.size, b.numericParts.size)
        for (i in 0 until maxLen) {
            val av = a.numericParts.getOrElse(i) { 0 }
            val bv = b.numericParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }

        // Same numeric core: stable (no suffix) is strictly newer than any suffixed build (e.g. 1.0.2 > 1.0.2_beta_2)
        if (!a.hasSuffix && !b.hasSuffix) return 0
        if (!a.hasSuffix && b.hasSuffix) return 1
        if (a.hasSuffix && !b.hasSuffix) return -1

        // Both have suffixes (e.g. beta_2 vs beta_10, alpha_1 vs beta_1, beta_2 vs rc_1)
        val maxTok = maxOf(a.suffixTokens.size, b.suffixTokens.size)
        for (i in 0 until maxTok) {
            val at = a.suffixTokens.getOrNull(i)
            val bt = b.suffixTokens.getOrNull(i)
            if (at == null && bt == null) return 0
            if (at == null) return -1
            if (bt == null) return 1
            val aNum = at.toIntOrNull()
            val bNum = bt.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> suffixLabelRank(at).compareTo(suffixLabelRank(bt)).takeIf { it != 0 }
                    ?: at.compareTo(bt)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun suffixLabelRank(token: String): Int = when (token) {
        "dev" -> 1
        "alpha", "a" -> 2
        "beta", "b" -> 3
        "rc", "pre" -> 4
        else -> 5
    }

    private fun parseVersion(raw: String): ParsedVersion {
        val withoutBuild = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('+')
            .trim()
        if (withoutBuild.isEmpty()) return ParsedVersion(emptyList(), emptyList())

        val sepIdx = withoutBuild.indexOfFirst { it == '-' || it == '_' }
        val coreRaw = if (sepIdx >= 0) withoutBuild.substring(0, sepIdx) else withoutBuild
        val trailingSuffix = if (sepIdx >= 0) withoutBuild.substring(sepIdx + 1).trim() else ""

        val inlineSuffixParts = mutableListOf<String>()
        val parts = mutableListOf<Int>()
        for (seg in coreRaw.split('.')) {
            val trimmedSeg = seg.trim()
            if (trimmedSeg.isEmpty()) continue
            val leadingDigits = trimmedSeg.takeWhile { it.isDigit() }
            leadingDigits.toIntOrNull()?.let { parts.add(it) }
            if (leadingDigits.length < trimmedSeg.length) {
                inlineSuffixParts.add(trimmedSeg.substring(leadingDigits.length))
                break
            }
        }

        val combinedSuffix = buildString {
            if (inlineSuffixParts.isNotEmpty()) append(inlineSuffixParts.joinToString("."))
            if (trailingSuffix.isNotEmpty()) {
                if (isNotEmpty()) append('.')
                append(trailingSuffix)
            }
        }
        val tokens = if (combinedSuffix.isEmpty()) {
            emptyList()
        } else {
            Regex("[A-Za-z]+|\\d+")
                .findAll(combinedSuffix.lowercase(Locale.ROOT))
                .map { it.value }
                .toList()
        }

        return ParsedVersion(
            numericParts = parts,
            suffixTokens = tokens,
        )
    }

    internal fun currentDeviceAbis(): List<String> = runCatching {
        Build.SUPPORTED_ABIS?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    }.getOrDefault(emptyList())

    /**
     * Extracts a canonical Android ABI identifier from a release APK filename,
     * `"universal"` when explicitly labeled universal, or `null` when untagged
     * (legacy single-APK releases).
     */
    internal fun detectApkAbiTag(fileName: String): String? {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.contains("arm64-v8a") || lower.contains("arm64_v8a") ||
                Regex("(^|[-_.])arm64([-_.]|$)").containsMatchIn(lower) -> "arm64-v8a"
            lower.contains("armeabi-v7a") || lower.contains("armeabi_v7a") ||
                Regex("(^|[-_.])armv7a?([-_.]|$)").containsMatchIn(lower) -> "armeabi-v7a"
            lower.contains("x86_64") || lower.contains("x86-64") -> "x86_64"
            Regex("(^|[-_.])x86([-_.]|$)").containsMatchIn(lower) -> "x86"
            lower.contains("universal") -> "universal"
            else -> null
        }
    }

    /**
     * Picks the best installable APK asset for [supportedAbis]:
     * 1. Exact ABI match following the device's ordered [Build.SUPPORTED_ABIS] preference.
     * 2. Explicit `universal` APK fallback.
     * 3. Legacy untagged `.apk` fallback (e.g. `ToBus-v1.1.0.apk`).
     * 4. `null` if only incompatible ABI-specific APKs exist (never downloads an un-installable APK).
     */
    internal fun selectBestApkAsset(
        assets: List<ReleaseAssetCandidate>,
        supportedAbis: List<String>,
    ): SelectedApkAsset? {
        val validApks = assets.filter { candidate ->
            candidate.name.endsWith(".apk", ignoreCase = true) &&
                isTrustedGithubUrl(candidate.downloadUrl)
        }
        if (validApks.isEmpty()) return null

        val tagged = validApks.map { candidate ->
            candidate to detectApkAbiTag(candidate.name)
        }

        // 1. Strict device-preferred ABI match (e.g. arm64-v8a before armeabi-v7a)
        for (deviceAbi in supportedAbis) {
            val normalizedAbi = deviceAbi.trim().lowercase(Locale.ROOT)
            val match = tagged.firstOrNull { (_, tag) -> tag == normalizedAbi }
            if (match != null) {
                return SelectedApkAsset(
                    downloadUrl = match.first.downloadUrl,
                    abiLabel = match.second,
                    sizeBytes = match.first.sizeBytes?.takeIf { it > 0L },
                )
            }
        }

        // 2. Explicit universal APK fallback
        val explicitUniversal = tagged.firstOrNull { (_, tag) -> tag == "universal" }
        if (explicitUniversal != null) {
            return SelectedApkAsset(
                downloadUrl = explicitUniversal.first.downloadUrl,
                abiLabel = "universal",
                sizeBytes = explicitUniversal.first.sizeBytes?.takeIf { it > 0L },
            )
        }

        // 3. Legacy untagged APK fallback (single-APK releases without ABI suffix)
        val legacyUntagged = tagged.firstOrNull { (_, tag) -> tag == null }
        if (legacyUntagged != null) {
            return SelectedApkAsset(
                downloadUrl = legacyUntagged.first.downloadUrl,
                abiLabel = null,
                sizeBytes = legacyUntagged.first.sizeBytes?.takeIf { it > 0L },
            )
        }

        // 4. Only incompatible ABI-specific APKs exist -> return null so UI falls back to GitHub page
        return null
    }

    internal fun parseBestReleaseFromListJson(
        jsonText: String,
        supportedAbis: List<String> = currentDeviceAbis(),
        includePrereleases: Boolean = false,
    ): AppUpdateInfo? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val list = MinimalJsonParser.parseArray(jsonText) ?: return null
            var best: AppUpdateInfo? = null
            for (raw in list) {
                val obj = raw as? Map<*, *> ?: continue
                val candidate = parseReleaseObject(obj, supportedAbis, includePrereleases) ?: continue
                if (best == null || compareVersions(candidate.tagName, best.tagName) > 0) {
                    best = candidate
                }
            }
            best
        }.getOrNull()
    }

    internal fun parseLatestReleaseJson(
        jsonText: String,
        supportedAbis: List<String> = currentDeviceAbis(),
        includePrereleases: Boolean = false,
    ): AppUpdateInfo? {
        if (jsonText.isBlank()) return null
        return runCatching {
            val obj = MinimalJsonParser.parseObject(jsonText) ?: return null
            parseReleaseObject(obj, supportedAbis, includePrereleases)
        }.getOrNull()
    }

    private fun parseReleaseObject(
        obj: Map<*, *>,
        supportedAbis: List<String>,
        includePrereleases: Boolean = false,
    ): AppUpdateInfo? {
        if (obj.optBoolean("draft", false)) {
            return null
        }
        if (!includePrereleases && obj.optBoolean("prerelease", false)) {
            return null
        }
        val tagName = obj.optString("tag_name", "").trim()
        val htmlUrl = obj.optString("html_url", "").trim()
        if (tagName.isEmpty() || !isTrustedGithubUrl(htmlUrl)) return null

        val title = obj.optString("name", "").trim().ifBlank { "ToBus $tagName" }
        val rawNotes = obj.optString("body", "").trim()
            .replace(Regex("\r\n"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
        val notes = if (rawNotes.length > 4000) rawNotes.take(3997).trimEnd() + "…" else rawNotes

        val candidates = mutableListOf<ReleaseAssetCandidate>()
        val assets = obj.optArray("assets")
        if (assets != null) {
            for (rawAsset in assets) {
                val asset = rawAsset as? Map<*, *> ?: continue
                val name = asset.optString("name", "").trim()
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                val size = asset.optLong("size", -1L).takeIf { it > 0L }
                if (name.isNotEmpty() && downloadUrl.isNotEmpty()) {
                    candidates.add(ReleaseAssetCandidate(name = name, downloadUrl = downloadUrl, sizeBytes = size))
                }
            }
        }

        val bestApk = selectBestApkAsset(candidates, supportedAbis)

        return AppUpdateInfo(
            tagName = tagName,
            title = title,
            releaseNotes = notes,
            releasePageUrl = htmlUrl,
            apkDownloadUrl = bestApk?.downloadUrl,
            selectedApkAbi = bestApk?.abiLabel,
            selectedApkSizeBytes = bestApk?.sizeBytes,
        )
    }

    internal fun isTrustedGithubUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://github.com/") ||
            trimmed.startsWith("https://objects.githubusercontent.com/") ||
            trimmed.startsWith("https://release-assets.githubusercontent.com/")
    }
}
