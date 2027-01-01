package com.tobus.notifications

import com.tobus.data.preferences.getLastFavoriteAlertCheckMillis
import com.tobus.data.preferences.setLastFavoriteAlertCheckMillis
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.tobus.core.runSuspendCatching
import com.tobus.data.diagnostics.DiagCategory
import com.tobus.data.diagnostics.DiagSeverity
import com.tobus.data.diagnostics.ToBusDiagnosticsLog
import com.tobus.data.preferences.ToBusPreferences
import com.tobus.data.realtime.GttRealtimeRepository
import com.tobus.widget.FavoriteAlertsWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared, Mutex-guarded background alert check engine invoked by both:
 * - [FavoriteAlertsReceiver] (`AlarmManager.setAndAllowWhileIdle` primary engine for Pixel Doze/Standby)
 * - [FavoriteAlertsJobService] (`JobScheduler` periodic backup + network-recovery retry)
 */
internal object FavoriteAlertsBackgroundRunner {

    private const val TAG = "FavAlertsBgRunner"
    private val checkMutex = Mutex()

    /**
     * Checks whether the OS currently reports an active network interface.
     * Deliberately does NOT reject `PowerManager.isDeviceIdleMode` because during an
     * `AlarmManager.setAndAllowWhileIdle` wakeup Android grants a temporary ~10s Doze
     * network allowlist while `isDeviceIdleMode` still reports `true`.
     */
    private fun hasActiveNetwork(context: Context): Boolean {
        val cm = context.applicationContext
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    /**
     * Executes a single deduplicated background fetch of GTT service alerts.
     * Returns `true` if the check succeeded or was legitimately skipped (disabled / recently checked),
     * or `false` if offline / network fetch failed (caller should schedule retry / backoff).
     */
    suspend fun runBackgroundCheck(
        context: Context,
        triggerTag: String,
        bypassRecentDedup: Boolean = false,
        totalTimeoutMs: Long = 8_500L,
    ): Boolean = checkMutex.withLock {
        val appContext = context.applicationContext
        val prefs = ToBusPreferences.getInstance(appContext)
        val settings = prefs.currentSettings()
        val favorites = prefs.currentFavoriteLines()

        if (!settings.notifyFavoriteLineAlerts || favorites.isEmpty()) {
            FavoriteAlertsScheduler.syncSchedule(
                context = appContext,
                enabled = settings.notifyFavoriteLineAlerts,
                hasFavoriteLines = favorites.isNotEmpty(),
            )
            return@withLock true
        }

        val nowMillis = System.currentTimeMillis()
        if (!bypassRecentDedup && FavoriteAlertsScheduler.shouldSkipAsRecentlyChecked(
                lastCheckMillis = prefs.getLastFavoriteAlertCheckMillis(),
                nowMillis = nowMillis,
            )
        ) {
            return@withLock true
        }

        if (!hasActiveNetwork(appContext)) {
            FavoriteAlertsScheduler.scheduleNetworkRetry(appContext)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "Check avvisi BG [$triggerTag] rinviato (offline)",
                detail = "favs=${favorites.size} -> Job retry alla riconnessione",
                severity = DiagSeverity.INFO,
                timestampMillis = nowMillis,
            )
            return@withLock false
        }

        val repo = GttRealtimeRepository.getInstance(appContext)
        val startedElapsed = SystemClock.elapsedRealtime()
        val alerts = withTimeoutOrNull(totalTimeoutMs) {
            val first = runSuspendCatching { repo.fetchServiceAlertsNow() }.getOrNull()
            if (first != null) {
                first
            } else {
                // One fast cold-wake retry if the very first TLS handshake after Doze dropped
                val elapsed = SystemClock.elapsedRealtime() - startedElapsed
                if (totalTimeoutMs - elapsed >= 2_800L && hasActiveNetwork(appContext)) {
                    delay(700L)
                    runSuspendCatching { repo.fetchServiceAlertsNow() }.getOrNull()
                } else {
                    null
                }
            }
        }

        if (alerts == null) {
            FavoriteAlertsScheduler.scheduleNetworkRetry(appContext)
            ToBusDiagnosticsLog.record(
                category = DiagCategory.ALERTS,
                message = "Check avvisi BG [$triggerTag] fallito (rete/timeout)",
                detail = "${SystemClock.elapsedRealtime() - startedElapsed}ms -> Job retry",
                severity = DiagSeverity.WARN,
                timestampMillis = System.currentTimeMillis(),
            )
            return@withLock false
        }

        val completedAt = System.currentTimeMillis()
        prefs.setLastFavoriteAlertCheckMillis(completedAt)
        FavoriteAlertsScheduler.cancelNetworkRetry(appContext)

        val posted = FavoriteAlertNotifier.processFetchedAlerts(
            context = appContext,
            alerts = alerts,
            postNotifications = true,
            nowMillis = completedAt,
        )
        FavoriteAlertsWidgetProvider.syncWithAlerts(appContext, alerts)

        ToBusDiagnosticsLog.record(
            category = DiagCategory.ALERTS,
            message = "Check avvisi BG [$triggerTag]: ${alerts.size} avvisi → $posted notifiche",
            detail = "favs=${favorites.size} · ${SystemClock.elapsedRealtime() - startedElapsed}ms",
            severity = DiagSeverity.OK,
            timestampMillis = completedAt,
        )
        true
    }
}

/**
 * Primary Doze-resilient background receiver for favorite-line and GTT network service alerts.
 * Also re-arms both [AlarmManager] and [JobScheduler] after device reboot or APK updates.
 */
class FavoriteAlertsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> {
                FavoriteAlertsScheduler.syncScheduleFromPrefs(appContext, forceRearm = true)
            }

            FavoriteAlertsScheduler.ACTION_FAVORITE_ALERTS_CHECK -> {
                val prefs = ToBusPreferences.getInstance(appContext)
                val enabled = prefs.currentSettings().notifyFavoriteLineAlerts
                val hasFavs = prefs.currentFavoriteLines().isNotEmpty()
                if (!enabled || !hasFavs) {
                    FavoriteAlertsScheduler.syncSchedule(appContext, enabled = enabled, hasFavoriteLines = hasFavs)
                    return
                }

                // Re-arm next 30-minute alarm & ensure JobScheduler backup BEFORE doing network I/O
                // so the periodic chain can never break even if the process is reclaimed mid-fetch.
                FavoriteAlertsScheduler.scheduleNextAlarm(appContext)
                FavoriteAlertsScheduler.syncSchedule(appContext, enabled = true, hasFavoriteLines = true)

                val pendingResult = goAsync()
                receiverScope.launch {
                    try {
                        val finished = withTimeoutOrNull(RECEIVER_GO_ASYNC_TIMEOUT_MS) {
                            FavoriteAlertsBackgroundRunner.runBackgroundCheck(
                                context = appContext,
                                triggerTag = "ALARM",
                                bypassRecentDedup = false,
                                totalTimeoutMs = 6_800L,
                            )
                            true
                        } == true
                        if (!finished) {
                            Log.w(TAG, "Check avvisi alarm timed out after ${RECEIVER_GO_ASYNC_TIMEOUT_MS}ms")
                            FavoriteAlertsScheduler.scheduleNetworkRetry(appContext)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Check avvisi alarm fallito: ${e.message}")
                        FavoriteAlertsScheduler.scheduleNetworkRetry(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "FavoriteAlertsReceiver"
        private const val RECEIVER_GO_ASYNC_TIMEOUT_MS = 7_500L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
